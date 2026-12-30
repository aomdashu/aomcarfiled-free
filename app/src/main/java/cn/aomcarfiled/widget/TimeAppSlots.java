package cn.aomcarfiled.widget;

import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewParent;
import android.view.ViewConfiguration;

import java.util.HashMap;

import cn.aomcarfiled.data.AppRepository;
import cn.aomcarfiled.data.TimeApps;
import cn.aomcarfiled.data.TimeCardSizing;
import cn.aomcarfiled.ui.Sheet;
import cn.aomcarfiled.ui.Ui;

/**
 * 时间大卡底端的应用格子行（2026-11-10 用户要求；同日 UI79 改为 Dock 同款）。
 *
 * 空格画虚线加号占位（点一下挑应用填进来，样式与 Dock 的空格同族——
 * 路径描边圆 + DashPathEffect，drawCircle 上挂 dash 在部分 ROM 不生效）；
 * 实格只画应用图标本身、铺满整个格位，与 Dock 实格同一口径，不额外画圆底。
 * 原实现给实格垫了 8% 白圆，又用 pPlate.setAlpha(getAlpha()*255) 想让它跟随淡入，
 * 但 setAlpha 会把 8% 覆盖成 255，实格变成实心白圆套小图标（720p 上很扎眼）；
 * 淡入本来就该交给宿主的 View.setAlpha 统一合成，Canvas 里再刷一层既多余又错。
 * 点击实格直接启动应用，长按弹「更换/清空」；触摸只认格子圆内，落点在缝上
 * 交给父级（父卡单击 = 打开关联时间应用）。
 *
 * 长按还有一处父级冲突：SlotGrid 在 DOWN 落到任意 WidgetHost 时也会排一个整卡
 * 拾起计时器，与本类的格子长按同刻到点，结果整张时间卡被抬起、组件菜单把格子
 * 菜单顶掉。命中格子时沿父链调 cancelPendingPickup() 只撤整卡那一支，卡片主体
 * 长按与拖动全部照旧。
 *
 * 位置与可见度由 TimeCardSizing 的底端带几何决定（宿主 setAlpha/setEnabled），
 * 本类只管画与命中。图标经 PackageManager 解析并按包名缓存，onDraw 零分配。
 */
public class TimeAppSlots extends View {

    /** 宿主回调：空格/更换需要起 Activity 结果回传，栏自己起不了。 */
    public interface Host {
        void onTimeAppPick(int index, String title);
    }

    private final Host host;
    /* 几何挪进 TimeCardSizing 的纯计算：卡变窄时直径与缝一起等比缩，
     * 4 格始终完整落在卡内；绘制与 hitSlot 必须取同一份结果，否则缩小后
     * 看到的格子和点中的格子会错位。Slot 复用，onDraw/命中零分配。 */
    private final TimeCardSizing.Slot slot = new TimeCardSizing.Slot();
    private final Paint pPlus = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path plusPath = new Path();
    private android.graphics.DashPathEffect plusDash;
    private final HashMap<String, Drawable> icons = new HashMap<>();

    private float downX, downY;
    private int downIndex = -1;
    private boolean longFired;
    private final Runnable longTask = new Runnable() {
        @Override public void run() {
            longFired = true;
            showMenu(downIndex);
        }
    };

    public TimeAppSlots(Context context, Host host) {
        super(context);
        this.host = host;
        pPlus.setColor(Ui.ink(Ui.TEXT, 0.34f, 0.55f));
        pPlus.setStyle(Paint.Style.STROKE);
        pPlus.setStrokeCap(Paint.Cap.ROUND);
        setClickable(true);
        setLongClickable(true);
    }

    /** 与 TimeCardSizing 的 dp 口径同源，低于校准密度的设备按 1.75 渲染。 */
    private float density() {
        return Math.max(Ui.CAL_DENSITY, getResources().getDisplayMetrics().density);
    }

    private TimeCardSizing.Slot geometry() {
        return TimeCardSizing.slotGeometry(getWidth(), getHeight(),
                TimeApps.count(getContext()), density(), slot);
    }

    /** 第 index 格圆心；返回 false = 落点不在任何格内。 */
    private boolean hitSlot(float x, float y, int[] out) {
        TimeCardSizing.Slot g = geometry();
        // 容差不得超过半个缝：48dp 直径时写死 6dp 不明显，格子等比缩到
        // 30dp 后相邻命中圆就会互相盖住，点第 2 格会判成第 1 格。
        float slack = g.count > 1
                ? Math.min(Ui.dpf(getContext(), 6), g.gap * 0.5f)
                : Ui.dpf(getContext(), 6);
        float r = g.diameter / 2f + slack;
        for (int i = 0; i < g.count; i++) {
            float cx = g.left + g.diameter / 2f + i * (g.diameter + g.gap);
            float dx = x - cx, dy = y - g.cy;
            if (dx * dx + dy * dy <= r * r) {
                out[0] = i;
                return true;
            }
        }
        out[0] = -1;
        return false;
    }

    @Override protected void onDraw(Canvas cv) {
        Context c = getContext();
        TimeCardSizing.Slot g = geometry();
        float d = g.diameter;
        if (d <= 0) return;
        for (int i = 0; i < g.count; i++) {
            float cx = g.left + d / 2f + i * (d + g.gap);
            float cy = g.cy;
            String pkg = TimeApps.pkgAt(c, i);
            if (pkg.isEmpty()) {
                drawPlusGlyph(cv, cx, cy, d);
                continue;
            }
            Drawable icon = iconOf(c, pkg);
            if (icon == null) {
                drawPlusGlyph(cv, cx, cy, d);
                continue;
            }
            int side = Math.round(d);   // 与 Dock 实格同口径：图标铺满格位
            int l = Math.round(cx - side / 2f), t = Math.round(cy - side / 2f);
            icon.setBounds(l, t, l + side, t + side);
            icon.draw(cv);
        }
    }

    private void drawPlusGlyph(Canvas cv, float cx, float cy, float size) {
        if (plusDash == null) {
            float dash = Math.max(2.5f, Ui.dpf(getContext(), 4.2f));
            plusDash = new android.graphics.DashPathEffect(new float[]{dash, dash}, 0);
        }
        float r = size * 0.5f;
        plusPath.reset();
        plusPath.addCircle(cx, cy, r, Path.Direction.CW);
        pPlus.setStrokeWidth(Math.max(Ui.dpf(getContext(), 1.2f), size * 0.045f));
        pPlus.setPathEffect(plusDash);
        cv.drawPath(plusPath, pPlus);

        float arm = size * 0.26f;
        plusPath.reset();
        plusPath.moveTo(cx - arm, cy);
        plusPath.lineTo(cx + arm, cy);
        plusPath.moveTo(cx, cy - arm);
        plusPath.lineTo(cx, cy + arm);
        pPlus.setPathEffect(null);
        cv.drawPath(plusPath, pPlus);
    }

    /** 图标按包名缓存；应用不存在/被卸载返回 null（画回虚线占位）。 */
    private Drawable iconOf(Context c, String pkg) {
        Drawable cached = icons.get(pkg);
        if (cached != null) return cached;
        try {
            Drawable d = c.getPackageManager().getApplicationIcon(pkg);
            icons.put(pkg, d);
            return d;
        } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {
            return null;
        }
    }

    @Override public boolean onTouchEvent(android.view.MotionEvent event) {
        int action = event.getActionMasked();
        int[] hit = new int[1];
        switch (action) {
            case android.view.MotionEvent.ACTION_DOWN:
                downX = event.getX();
                downY = event.getY();
                longFired = false;
                downIndex = hitSlot(downX, downY, hit) ? hit[0] : -1;
                if (downIndex >= 0) {
                    cancelGridPickup();
                    postDelayed(longTask, ViewConfiguration.getLongPressTimeout());
                    return true;
                }
                return false;   // 缝上/带外：父卡处理（单击 = 打开关联应用）
            case android.view.MotionEvent.ACTION_MOVE:
                if (downIndex >= 0 && (Math.abs(event.getX() - downX) > ViewConfiguration.get(getContext())
                        .getScaledTouchSlop() || Math.abs(event.getY() - downY) > ViewConfiguration
                        .get(getContext()).getScaledTouchSlop())) {
                    removeCallbacks(longTask);
                    downIndex = -1;
                }
                return downIndex >= 0;
            case android.view.MotionEvent.ACTION_UP:
                removeCallbacks(longTask);
                if (longFired || downIndex < 0) return true;
                if (!hitSlot(event.getX(), event.getY(), hit) || hit[0] != downIndex) return true;
                String pkg = TimeApps.pkgAt(getContext(), downIndex);
                if (pkg.isEmpty()) {
                    host.onTimeAppPick(downIndex, "时间卡格子 " + (downIndex + 1));
                } else if (!AppRepository.launchPackage(getContext(), pkg)) {
                    android.widget.Toast.makeText(getContext(),
                            "应用无法打开，长按这一格可更换", android.widget.Toast.LENGTH_SHORT).show();
                }
                return true;
            case android.view.MotionEvent.ACTION_CANCEL:
                removeCallbacks(longTask);
                downIndex = -1;
                return true;
            default:
                return downIndex >= 0;
        }
    }

    /**
     * 撤掉整卡拾起计时器：SlotGrid 在 DOWN 落在 WidgetHost 上就会排一个，
     * 与本类的格子长按同刻到点。只撤这一支，不碰空白长按、拖动与父级拦截，
     * 卡片主体长按照样弹组件菜单。同包可见，沿父链找到网格即可。
     */
    private void cancelGridPickup() {
        ViewParent p = getParent();
        while (p != null) {
            if (p instanceof SlotGrid) {
                ((SlotGrid) p).cancelPendingPickup();
                return;
            }
            p = p.getParent();
        }
    }

    private void showMenu(final int index) {
        if (index < 0) return;
        Context c = getContext();
        if (!(c instanceof Activity)) return;
        String pkg = TimeApps.pkgAt(c, index);
        String title = "时间卡格子 " + (index + 1);
        if (pkg.isEmpty()) {
            host.onTimeAppPick(index, title);
            return;
        }
        Sheet.show((Activity) c, title, "底端应用格子",
                new Sheet.Item("更换应用", "另选一个应用放进这一格", Ui.ACCENT, new Runnable() {
                    @Override public void run() { host.onTimeAppPick(index, title); }
                }),
                new Sheet.Item("清空这一格", "恢复虚线加号占位", Ui.WARN, new Runnable() {
                    @Override public void run() {
                        TimeApps.setAt(getContext(), index, "");
                        invalidate();
                    }
                }));
    }
}
