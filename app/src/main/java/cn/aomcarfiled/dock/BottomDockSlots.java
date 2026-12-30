package cn.aomcarfiled.dock;

import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.Toast;

import java.util.HashMap;

import cn.aomcarfiled.data.AppRepository;
import cn.aomcarfiled.data.BottomDockStore;
import cn.aomcarfiled.ui.Sheet;
import cn.aomcarfiled.ui.Ui;

/**
 * 底部 Dock 栏的格子行（m229）：从 DockView 拆分出来，仿照负一屏
 * {@code GardenDockSlots} 重构——只画应用图标，空格画虚线环 + 加号占位，
 * 长按弹菜单（更换 / 清空 / 应用数量），不铺胶囊底板、不带音乐区。
 *
 * 与负一屏同样：墨色固定近白（画在壁纸上，不跟昼夜调色板走），绘制与命中同源，
 * 空格 / 应用卸载的格位回退「+ 添加」语义。尺寸独立用 dp 算（底部栏不是负一屏
 * 音乐卡封面，故不引用 garden 包的 artSizePx）。
 */
public final class BottomDockSlots extends View {
    public interface Host {
        void onPick(int index, String title);
        void onCount();
    }

    private static final float GAP_DP = 8f;
    /** 加号墨色：固定近白（画在壁纸上，不跟昼夜调色板走）。 */
    private static final int PLUS_INK = 0x46F0F0F0;
    /** 虚线圆环墨色：比加号淡一档。 */
    private static final int RING_INK = 0x39F0F0F0;

    private final Host host;
    private final Paint pPlus = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pRing = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path plusPath = new Path();
    private final Path ringPath = new Path();
    private DashPathEffect ringDash;
    private float ringDashLen = -1f;
    private final HashMap<String, Drawable> icons = new HashMap<>();

    /** 整行高（px），由宿主按 Dock 宽度档位传入。 */
    private int slotSizePx;

    private float downX, downY;
    private int downIndex = -1;
    private boolean longFired;
    private final Runnable longTask = new Runnable() {
        @Override public void run() {
            longFired = true;
            showMenu(downIndex);
        }
    };

    public BottomDockSlots(Context context, Host host) {
        super(context);
        this.host = host;
        pPlus.setColor(PLUS_INK);
        pPlus.setStyle(Paint.Style.STROKE);
        pPlus.setStrokeCap(Paint.Cap.ROUND);
        pRing.setColor(RING_INK);
        pRing.setStyle(Paint.Style.STROKE);
        pRing.setStrokeCap(Paint.Cap.ROUND);
        setClickable(true);
        setLongClickable(true);
    }

    public void setSlotSizePx(int pixels) {
        int v = Math.max(0, pixels);
        if (slotSizePx == v) return;
        slotSizePx = v;
        requestLayout();
        invalidate();
    }

    private float rowHeight() {
        return slotSizePx > 0 ? slotSizePx : Math.max(0f, getHeight());
    }

    /**
     * 格位实际绘制直径（px）—— m263 起改吃 {@link DockMetrics#itemSidePx}，
     * 与负一屏同一真源。
     *
     * 改之前这里算的是 min(rowH − 6dp, 52dp)，比负一屏那套多 10dp：同一档位下
     * 主页图标 81px、负一屏 63px，用户一眼看出两页"按钮不一样大"。更糟的是
     * 主页自己内部也不齐——音乐卡封面走的是 rowH − 16dp，于是同一排里
     * 应用图标比它右边那颗封面高 18px。
     *
     * 现在统一到 itemSidePx（rowH − 16dp）：底排所有可见物件同高同中线。
     * ICON_MAX_DP 那个上限不再需要——rowH 最大 64dp，扣完 16dp 是 48dp，
     * 本来就在合理区间内；留着上限只会在小档位又把两页拉开。
     */
    private static float slotDiameter(Context c, float rowHeightPx) {
        return cn.aomcarfiled.dock.DockMetrics.itemSidePx(c, rowHeightPx);
    }

    /**
     * 格位实际绘制直径（px），口径与 {@link #onDraw} 完全同源。
     *
     * m259：主页底栏要往里塞一颗「控制中心」长条钮，它必须与旁边的应用图标
     * 视觉等高、沿同一条水平中线——而这颗图标的边长不是行高（要扣 6dp 再被
     * 52dp 上限夹住），宿主自己按行高算必然差一截（标准档差 6dp，窄档更多）。
     * 所以把这里的私有口径开一个只读出口，宿主的 plateH 直接取它，
     * 而不是在 HomeActivity 里再写一遍 min/max。写两遍就会漂。
     */
    public static float slotDiameterPx(Context c, float rowHeightPx) {
        return slotDiameter(c, rowHeightPx);
    }

    private float slotDiameter() {
        return slotDiameter(getContext(), rowHeight());
    }

    @Override protected void onMeasure(int wSpec, int hSpec) {
        /*
         * m270：关掉「显示应用格子」时宽度量成 0。
         *
         * 只靠 GONE 不够——本 View 是 WRAP_CONTENT 挂在 LinearLayout 里，
         * 高度仍会按 rowHeight 撑开，底栏右侧那段空档还在（视觉上"格子没了
         * 但位置还占着"）。量成 0 宽 + GONE 才真正让内容行左移补位。
         */
        if (!BottomDockStore.enabled(getContext())) {
            setMeasuredDimension(0, 0);
            return;
        }
        int wantW = Math.round(contentWidth(getContext(),
                BottomDockStore.count(getContext()), rowHeight()));
        int wantH = Math.round(rowHeight());
        setMeasuredDimension(resolveSize(wantW, wSpec), resolveSize(wantH, hSpec));
    }

    /** 行内容宽（px）：count 格直径 + (count-1) 间距。 */
    public static float contentWidth(Context c, int count, float rowHeightPx) {
        if (count <= 0) return 0f;
        float d = slotDiameter(c, rowHeightPx);
        return count * d + (count - 1) * Ui.dpf(c, GAP_DP);
    }

    private boolean hitSlot(float x, float y, int[] out) {
        Context c = getContext();
        int n = BottomDockStore.count(c);
        float d = slotDiameter();
        float gap = Ui.dpf(c, GAP_DP);
        float cy = getHeight() / 2f;
        float hitR = Math.min(d / 2f + Ui.dpf(c, 6f), (d + gap) / 2f);
        for (int i = 0; i < n; i++) {
            float cx = d / 2f + i * (d + gap);
            float dx = x - cx, dy = y - cy;
            if (dx * dx + dy * dy <= hitR * hitR) {
                out[0] = i;
                return true;
            }
        }
        out[0] = -1;
        return false;
    }

    @Override protected void onDraw(Canvas cv) {
        Context c = getContext();
        // m270：整行开关关掉时不画（宽度已量 0，这里是双保险，防父容器强塞宽度）。
        if (!BottomDockStore.enabled(c)) return;
        int n = BottomDockStore.count(c);
        if (n <= 0) return;
        float d = slotDiameter();
        float gap = Ui.dpf(c, GAP_DP);
        float cy = getHeight() / 2f;
        for (int i = 0; i < n; i++) {
            float cx = d / 2f + i * (d + gap);
            String pkg = BottomDockStore.pkgAt(c, i);
            Drawable icon = slotUsable(pkg) ? iconOf(c, pkg) : null;
            if (icon == null) {
                drawPlusGlyph(cv, cx, cy, d);
                continue;
            }
            int side = Math.round(d);
            int l = Math.round(cx - side / 2f), t = Math.round(cy - side / 2f);
            icon.setBounds(l, t, l + side, t + side);
            icon.draw(cv);
        }
    }

    private void drawPlusGlyph(Canvas cv, float cx, float cy, float size) {
        Context c = getContext();
        float ringR = size * 0.5f;
        float ringStroke = Math.max(Ui.dpf(c, 1.2f), size * 0.035f);
        float plusStroke = Math.max(Ui.dpf(c, 1.3f), size * 0.045f);
        float arm = size * 0.275f;
        float dash = Math.max(Ui.dpf(c, 2.6f), size * 0.082f);
        if (ringDash == null || Math.abs(dash - ringDashLen) > 0.25f) {
            ringDash = new DashPathEffect(new float[]{dash, dash}, 0);
            ringDashLen = dash;
        }
        ringPath.reset();
        ringPath.addCircle(cx, cy, ringR, Path.Direction.CW);
        pRing.setPathEffect(ringDash);
        pRing.setStrokeWidth(ringStroke);
        cv.drawPath(ringPath, pRing);
        plusPath.reset();
        plusPath.moveTo(cx - arm, cy);
        plusPath.lineTo(cx + arm, cy);
        plusPath.moveTo(cx, cy - arm);
        plusPath.lineTo(cx, cy + arm);
        pPlus.setStrokeWidth(plusStroke);
        cv.drawPath(plusPath, pPlus);
    }

    private boolean slotUsable(String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        return iconOf(getContext(), pkg) != null;
    }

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

    @Override public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        int[] hit = new int[1];
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX(); downY = event.getY();
                longFired = false;
                downIndex = hitSlot(downX, downY, hit) ? hit[0] : -1;
                if (downIndex >= 0) {
                    postDelayed(longTask, ViewConfiguration.getLongPressTimeout());
                    return true;
                }
                return false;
            case MotionEvent.ACTION_MOVE:
                if (downIndex >= 0 && (Math.abs(event.getX() - downX) > ViewConfiguration
                        .get(getContext()).getScaledTouchSlop()
                        || Math.abs(event.getY() - downY) > ViewConfiguration
                        .get(getContext()).getScaledTouchSlop())) {
                    removeCallbacks(longTask);
                    downIndex = -1;
                }
                return downIndex >= 0;
            case MotionEvent.ACTION_UP:
                removeCallbacks(longTask);
                if (longFired || downIndex < 0) return true;
                if (!hitSlot(event.getX(), event.getY(), hit) || hit[0] != downIndex) return true;
                String pkg = BottomDockStore.pkgAt(getContext(), downIndex);
                if (!slotUsable(pkg)) {
                    host.onPick(downIndex, "底部栏 " + (downIndex + 1));
                } else if (!AppRepository.launchPackage(getContext(), pkg)) {
                    Toast.makeText(getContext(), "应用无法打开，长按这一格可更换", Toast.LENGTH_SHORT).show();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(longTask);
                downIndex = -1;
                return true;
            default:
                return downIndex >= 0;
        }
    }

    private void showMenu(final int index) {
        if (index < 0) return;
        Context c = getContext();
        if (!(c instanceof Activity)) return;
        String pkg = BottomDockStore.pkgAt(c, index);
        String title = "底部栏 " + (index + 1);
        if (pkg.isEmpty()) {
            host.onPick(index, title);
            return;
        }
        Sheet.show((Activity) c, title, "底部应用格子",
                new Sheet.Item("更换应用", "另选一个应用放进这一格", Ui.ACCENT, new Runnable() {
                    @Override public void run() { host.onPick(index, title); }
                }),
                new Sheet.Item("清空这一格", "恢复加号占位", Ui.WARN, new Runnable() {
                    @Override public void run() {
                        BottomDockStore.setAt(getContext(), index, "");
                        invalidate();
                    }
                }),
                new Sheet.Item("应用数量", "调整底部栏格数", Ui.TEXT, new Runnable() {
                    @Override public void run() { host.onCount(); }
                }));
    }
}
