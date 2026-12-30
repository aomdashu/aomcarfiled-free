package cn.aomcarfiled.widget;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.net.Uri;
import android.view.MotionEvent;

import java.util.List;

import cn.aomcarfiled.compat.MapLauncher;
import cn.aomcarfiled.data.Prefs;
import cn.aomcarfiled.ui.Ui;

/**
 * 常用目的地卡（1x1）：家 / 公司，一行一个，点一下导航。
 *
 * 数据只有两个名称字符串——不做 POI 搜索、不存经纬度，查询词直接喂给地图应用
 * （geo: URI，PLAN §dest 的约定）。存名称而不是坐标的好处：换城市不用重新设置，
 * 坏处是重名地点可能导航错——车机上"家"和"公司"这种高频目的地几乎不会重名，值得。
 *
 * 没设置时点行直接进编辑（宿主弹输入框），不让用户点了个寂寞。
 * 跨进程拉起优先喂给 resolved 的地图应用，它不吃 geo: 时回落系统分发。
 */
public class DestWidget extends WidgetView {

    public interface Listener {
        /** home=true 编辑「家」，false 编辑「公司」。 */
        void onEditDest(boolean home);
    }

    private final Paint pTag;
    private final Paint pName;
    private final Paint pEmpty;
    private final Paint pDiv;
    private final RectF rect = new RectF();

    private int pressed = -1;
    private Listener listener;

    public DestWidget(Context c) {
        super(c);
        pTag = Ui.paint(c, 15, Ui.TEXT, 2);
        pName = Ui.paint(c, 12, Ui.TEXT_DIM, 1);
        pEmpty = Ui.paint(c, 11, Ui.TEXT_FAINT, 1);
        pDiv = new Paint(Paint.ANTI_ALIAS_FLAG);
        pDiv.setColor(Ui.alpha(Ui.TEXT, 0.10f));
    }

    @Override
    public String id() {
        return "dest";
    }

    public void setListener(Listener l) {
        listener = l;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                pressed = hit(y);
                invalidate();
                return pressed >= 0;
            case MotionEvent.ACTION_UP: {
                int i = hit(y);
                int old = pressed;
                pressed = -1;
                invalidate();
                if (i >= 0 && i == old) act(i == 0);
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                pressed = -1;
                invalidate();
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }

    private int hit(float y) {
        if (y < 0 || y > h) return -1;
        return y < h / 2f ? 0 : 1;
    }

    private void act(boolean home) {
        String name = home ? Prefs.destHome(getContext()) : Prefs.destWork(getContext());
        if (name.length() == 0) {
            if (listener != null) listener.onEditDest(home);
            return;
        }
        if (!navigate(getContext(), name)) {
            android.widget.Toast.makeText(getContext(),
                    "关联的地图应用无法导航，请到组件设置重新关联",
                    android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    private static boolean navigate(Context c, String name) {
        boolean associated = !Prefs.mapPackage(c).isEmpty();
        String pkg = MapLauncher.resolve(c);
        if (pkg != null && tryGeo(c, name, pkg)) return true;
        // 明确关联即限定导航目标，失效或不支持 geo 时不能悄悄交给另一张地图。
        if (associated) return false;
        return tryGeo(c, name, null);
    }

    private static boolean tryGeo(Context c, String name, String pkg) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW,
                    Uri.parse("geo:0,0?q=" + Uri.encode(name)));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (pkg != null) {
                // 地图应用不吃 geo: 时会抛 ActivityNotFoundException，回落系统分发
                if (!handlesGeo(c, pkg)) return false;
                i.setPackage(pkg);
            }
            c.startActivity(i);
            return true;
        } catch (Throwable t) {
            return pkg == null;
        }
    }

    private static boolean handlesGeo(Context c, String pkg) {
        try {
            PackageManager pm = c.getPackageManager();
            Intent probe = new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=test"));
            probe.setPackage(pkg);
            List<ResolveInfo> l = pm.queryIntentActivities(probe, 0);
            if (l != null && !l.isEmpty()) return true;
            // 没注册 geo: 也别一票否决：车机定制包常常只声明主入口，给 MAIN 能拉起就放行
            Intent main = new Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg);
            List<ResolveInfo> m = pm.queryIntentActivities(main, 0);
            return m != null && !m.isEmpty();
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    protected void onDraw(Canvas cv) {
        if (w <= 0 || h <= 0) return;
        float r = Ui.dpf(getContext(), 8);
        Context c = getContext();

        for (int i = 0; i < 2; i++) {
            float top = i * h / 2f;
            float rowH = h / 2f;
            if (i == pressed) {
                rect.set(0, top + Ui.dpf(c, 2), w, top + rowH - Ui.dpf(c, 2));
                cv.drawRoundRect(rect, r, r, pDiv);
            }
            if (i == 1) {
                cv.drawLine(Ui.dpf(c, 8), top, w - Ui.dpf(c, 8), top, pDiv);
            }
            boolean home = i == 0;
            String tag = home ? "家" : "公司";
            String name = home ? Prefs.destHome(c) : Prefs.destWork(c);

            float midY = top + rowH / 2f;
            float tagAscent = pTag.ascent(), tagDescent = pTag.descent();
            float tagBase = midY - (tagAscent + tagDescent) / 2f;
            cv.drawText(tag, Ui.dpf(c, 2), tagBase, pTag);

            float nameX = Ui.dpf(c, 2) + pTag.measureText(tag) + Ui.dpf(c, 12);
            if (name.length() == 0) {
                cv.drawText("点按设置", nameX, tagBase
                        - (pEmpty.ascent() + pEmpty.descent()) / 2f
                        + (tagAscent + tagDescent) / 2f, pEmpty);
            } else {
                Paint p = pName;
                float avail = w - nameX - Ui.dpf(c, 4);
                p.setTextSize(Ui.sp(c, 12));
                float size = p.measureText(name);
                if (size > avail) {
                    p.setTextSize(Math.max(Ui.sp(c, 9),
                            p.getTextSize() * avail / size));
                }
                float nb = midY - (p.ascent() + p.descent()) / 2f;
                cv.drawText(name, nameX, nb, p);
            }
        }
    }
}
