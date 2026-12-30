package cn.aomcarfiled.garden;

import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import java.util.HashMap;

import cn.aomcarfiled.data.AppRepository;
import cn.aomcarfiled.data.GardenDockStore;
import cn.aomcarfiled.ui.Sheet;
import cn.aomcarfiled.ui.Ui;

/**
 * 负一屏左下、应用页按钮右边的应用格子行（2026-11-11 用户要求，数量可调）。
 *
 * 2026-11-12 用户要求：一律只显示图标、不铺圆形填充——空格只画加号图形
 * （不再画虚线圈），实格只画应用图标（不再画圆底）。绘制与命中同源；
 * 九点钮本身是 GardenActivity 的 DotButton。
 *
 * 2026-11-12「应用格子间距紧缩」：格位（隐形命中框）不再吃整行高 / 按钮
 * 直径，节距 = 格位直径 + 8dp 缝；View 高度仍取宿主给的行高，底线与九点
 * 钮 / 系统开关 / 音乐卡齐平；hitSlot 半径上限取半个节距，避免相邻命中圆
 * 重叠串格。格子组与左右邻居仍留 10dp 组间距。
 *
 * 2026-11-12「应用格子图标和封面图标一样大」：格位直径与图标边长统一改吃
 * GardenMusicCard.artSizePx（行高扣上下各 8dp，即音乐卡封面边长），不再是
 * DockMetrics.iconDp —— 原先两边各写一份 dp，标准档差 4dp、窄档差 8dp，
 * 只有最宽档碰巧相等。现在共用封面这一个真源，各 Dock 档位、各密度下
 * 严格等大；加号按格位直径画，跟着图标同尺度缩放。
 *
 * 2026-11-12「白色主题负一屏应用格子缺失 + 号占位」：加号原先取
 * {@code Ui.alpha(Ui.TEXT, 0.55f)}，白色主题下 Ui.TEXT 是近黑 #181818，
 * 55% 压在深色壁纸（亮度 0-20）上合成只有 (13,20,23)，像素量化能测出
 * 中性笔画、肉眼却完全看不见——等于空格。根因是取错了色源：加号画在
 * <b>壁纸</b>上，不是画在卡片上，不能跟昼夜调色板走。改法同负一屏入口
 * DotButton 的点阵（那颗钮同样在壁纸上，注释写明「日间调色板下也能在
 * 壁纸上辨认」，固定近白 0xE8EEE2）：加号墨色固定为近白 55%，昼夜一致；
 * 深壁纸靠白笔画本身可读，近白墨色在亮壁纸上也能辨认（m167/m169 已去掉
 * 加号与圆环各自的深色柔边，不再垫暗影）。
 *
 * 2026-11-12「负一屏应用格子和时间卡应用格子机制一致」：空格占位由「纯加号」
 * 改为<b>虚线圆环 + 加号</b>，与时间卡底端快捷应用格（{@code TimeAppSlots}）
 * 同一套占位机制——空位＝虚线环＋加号，实位＝应用图标，两者都不铺圆形底。
     * 几何照时间卡的比值搬：时间卡里图标占槽位 0.75、环占 0.80——环是「圈住
     * 图标落位」的那一圈；负一屏的图标占满格位（与音乐卡封面等大），所以环
     * 也按满格位画（半径 0.5 × 格位直径）。线宽/加号按环直径同比缩：
     * 环线 0.035、虚线划长 0.082、加号臂 0.275、加号线 0.045（系数均对环直径）。
     * 墨色仍用壁纸固定色（环比加号淡一档），不跟昼夜调色板走——理由同上。
     */
public final class GardenDockSlots extends View {
    public interface Host {
        void onGardenDockPick(int index, String title);

        /** m124：从格子长按菜单进入 dock 底板透明度面板。 */
        void onDockAlpha();
    }

    /**
     * 组内缝（dp）：2026-11-12 由 12dp 收到 8dp，按格位直径（= 封面边长）
     * 起算，与桌面 Dock 标准档的缝同口径。
     */
    private static final float GAP_DP = 8f;

    /*
     * m675：加号/环墨色改为主页左侧/顶部档 DockView 同款口径——
     * Ui.alpha(Ui.TEXT, 0.34f) 主题色（日间近黑、夜间近白），不再用固定近白 0x46/0x39。
     * 在 onDraw 里每帧取，随昼夜翻转。加号与虚线环同色（与 DockView 的 pPlus 画两者一致）。
     */

    private final Host host;
    private final Paint pPlus = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** 虚线圆环：与加号同为近白笔画，笔画更细、墨色更淡（m169 去柔边）。 */
    private final Paint pRing = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path plusPath = new Path();
    private final Path ringPath = new Path();
    /** 虚线节距随格位直径缩放：直径变了就得重算（DashPathEffect 的间隔是像素）。 */
    private android.graphics.DashPathEffect ringDash;
    private float ringDashLen = -1f;
    private final HashMap<String, Drawable> icons = new HashMap<>();

    /** 整排行高 = 应用页按钮直径，由 GardenActivity 显式传入；0 表示尚未传入。 */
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

    public GardenDockSlots(Context context, Host host) {
        super(context);
        this.host = host;
        // 空格＝虚线圆环 + 加号（与时间卡快捷应用格同机制）；实位＝应用图标。
        // 墨色固定近白，与昼夜调色板解耦（见 PLUS_INK 注释）；m167/m169 后不再有深色柔边。
        pPlus.setColor(Ui.alpha(Ui.TEXT, 0.34f)); // 实际颜色 onDraw 每帧按昼夜取
        pPlus.setStyle(Paint.Style.STROKE);
        pPlus.setStrokeCap(Paint.Cap.ROUND);
        pRing.setColor(Ui.alpha(Ui.TEXT, 0.34f)); // 实际颜色 onDraw 每帧按昼夜取
        pRing.setStyle(Paint.Style.STROKE);
        pRing.setStrokeCap(Paint.Cap.ROUND);
        setClickable(true);
        setLongClickable(true);
    }

    /**
     * 宿主把应用页按钮（DotButton）的直径传进来作整排行高：垂直对齐吃它，
     * 横向节距另按封面边长算（切 Dock 档位时宿主会重传一次）。
     */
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

    /** 格位直径 = 图标边长 = 音乐卡封面边长；节距 = 直径 + 组内缝。 */
    private static float slotDiameter(Context c, float rowHeightPx) {
        return Math.min(rowHeightPx, GardenMusicCard.artSizePx(c, rowHeightPx));
    }

    private float slotDiameter() {
        return slotDiameter(getContext(), rowHeight());
    }

    @Override protected void onMeasure(int wSpec, int hSpec) {
        // WRAP_CONTENT 在 FrameLayout 下会被撑到父宽，命中区与视觉格位会脱节；
        // 这里按「count 格 + 间距」精确给出宽度，宿主排音乐卡用的是同一公式。
        int wantW = Math.round(contentWidth(getContext(),
                GardenDockStore.count(getContext()), rowHeight()));
        int wantH = Math.round(rowHeight());
        setMeasuredDimension(resolveSize(wantW, wSpec), resolveSize(wantH, hSpec));
    }

    /**
     * 行内容宽（px）：count 格直径 + (count-1) 间距。宿主（GardenActivity）
     * 排底侧音乐小卡左边距时用同一套公式，保证卡片贴着格子行末尾；
     * 直径按封面边长算（与 slotDiameter/onDraw 同口径，改档位两处一起生效）。
     */
    public static float contentWidth(Context c, int count, float rowHeightPx) {
        if (count <= 0) return 0f;
        float d = slotDiameter(c, rowHeightPx);
        return count * d + (count - 1) * Ui.dpf(c, GAP_DP);
    }

    private boolean hitSlot(float x, float y, int[] out) {
        Context c = getContext();
        int n = GardenDockStore.count(c);
        float d = slotDiameter();
        float gap = Ui.dpf(c, GAP_DP);
        float left = 0f;
        float cy = getHeight() / 2f;
        // 节距收窄后，原来「半径 = 格位半径 + 6dp」会让相邻命中圆互相盖住：
        // 点右格却被左格抢走。半径上限取半个节距，两圆只相切不重叠；
        // 格位直径已等于图标边长，整张图标仍在命中圆内。
        float hitR = Math.min(d / 2f + Ui.dpf(c, 6f), (d + gap) / 2f);
        for (int i = 0; i < n; i++) {
            float cx = left + d / 2f + i * (d + gap);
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
        int n = GardenDockStore.count(c);
        if (n <= 0) return;
        float d = slotDiameter();
        float gap = Ui.dpf(c, GAP_DP);
        float cy = getHeight() / 2f;
        // 图标边长 = 格位直径 = 音乐卡封面边长（GardenMusicCard.artSizePx
        // 是唯一真源），不再按 Dock 档位另算一份 iconDp，保证两者严格等大。
        float iconSide = d;
        for (int i = 0; i < n; i++) {
            float cx = d / 2f + i * (d + gap);
            String pkg = GardenDockStore.pkgAt(c, i);
            // m68：空格与「应用已卸载」（图标取不到）都画 + 占位——格位回退
            // 「添加」语义，卸载残留不再画成一块空白（用户读作空格却点不出添加）。
            Drawable icon = slotUsable(pkg) ? iconOf(c, pkg) : null;
            if (icon == null) {
                // 加号按格位直径画，跟着图标同尺度缩放。
                drawPlusGlyph(cv, cx, cy, d);
                continue;
            }
            // 只画图标本身：不铺圆形填充，与桌面应用按钮/时间卡应用格子同款。
            int side = Math.round(iconSide);
            int l = Math.round(cx - side / 2f), t = Math.round(cy - side / 2f);
            icon.setBounds(l, t, l + side, t + side);
            icon.draw(cv);
        }
    }

    /**
     * 空格占位：虚线圆环 + 加号，与时间卡底端快捷应用格同一套机制。
     *
     * 几何照 {@code TimeAppSlots} 的关系：那边图标占槽位 0.75、环占
     * 0.80，环是在「圈住图标落位」；这边图标占满格位，环就按满格位画（半径
     * 0.5 × 格位直径）。线宽与加号按环直径同比缩，观感与时间卡一致：
     * 环线 0.035、虚线划长 0.082、加号臂 0.275、加号线 0.045。环与加号都不
     * 铺底，实位也照旧只画图标——空位与实位同一个落位。
     *
     * 环与加号都只画近白笔画（墨色固定，与昼夜调色板解耦）：深壁纸上白笔画
     * 直接可读，亮壁纸靠固定近白墨色也能辨认。m167 去掉加号柔边、m169 去掉
     * 圆环柔边，两处深色描边都已移除，不再有暗影。
     */
    private void drawPlusGlyph(Canvas cv, float cx, float cy, float size) {
        Context c = getContext();
        // m675/m725：统一走 GardenTone.text(c) 取昼夜主题墨色，避免直读静态 Ui.TEXT 脱节。
        int slotInk = Ui.alpha(GardenTone.text(c), 0.34f);
        pPlus.setColor(slotInk);
        pRing.setColor(slotInk);
        float ringR = size * 0.5f;                               // 环半径 = 图标落位半径
        float ringStroke = Math.max(Ui.dpf(c, 1.2f), size * 0.035f);
        float plusStroke = Math.max(Ui.dpf(c, 1.3f), size * 0.045f);
        float arm = size * 0.275f;

        float dash = Math.max(Ui.dpf(c, 2.6f), size * 0.082f);
        if (ringDash == null || Math.abs(dash - ringDashLen) > 0.25f) {
            // 短划 + 等长间隙；直径上约 18 段，与时间卡占位的疏密同观感。
            ringDash = new android.graphics.DashPathEffect(new float[]{dash, dash}, 0);
            ringDashLen = dash;
        }
        ringPath.reset();
        ringPath.addCircle(cx, cy, ringR, Path.Direction.CW);

        // m169：按用户要求去掉虚线圆环的深色柔边（那圈黑影），环与加号都只留
        // 近白笔画；深壁纸上白笔画直接可读，亮壁纸靠底板托住仍能辨认。
        pRing.setPathEffect(ringDash);
        pRing.setStrokeWidth(ringStroke);
        cv.drawPath(ringPath, pRing);

        plusPath.reset();
        plusPath.moveTo(cx - arm, cy);
        plusPath.lineTo(cx + arm, cy);
        plusPath.moveTo(cx, cy - arm);
        plusPath.lineTo(cx, cy + arm);

        // m167：加号只留近白本体；m169：上面的圆环柔边也已去掉，环与加号
        // 现在都无暗影，仅近白笔画。
        pPlus.setStrokeWidth(plusStroke);
        cv.drawPath(plusPath, pPlus);
    }

    /** m68：格位可用 = pkg 非空且应用图标可取（未卸载）——卸载残留的格位
     *  回退「+ 添加」语义（绘制与点击同源判定，iconOf 失败即不可用）。 */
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
                return false;   // 格外：交回负一屏（左滑退出/手势）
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
                String pkg = GardenDockStore.pkgAt(getContext(), downIndex);
                // m68：空格 / 应用已卸载的格位 → 添加/替换（原卸载残留格位点击
                // 走「启动失败」提示，用户读作「+号不能添加应用」）
                if (!slotUsable(pkg)) {
                    host.onGardenDockPick(downIndex, "负一屏格子 " + (downIndex + 1));
                } else if (!AppRepository.launchPackage(getContext(), pkg)) {
                    android.widget.Toast.makeText(getContext(),
                            "应用无法打开，长按这一格可更换", android.widget.Toast.LENGTH_SHORT).show();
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
        String pkg = GardenDockStore.pkgAt(c, index);
        String title = "负一屏格子 " + (index + 1);
        if (pkg.isEmpty()) {
            host.onGardenDockPick(index, title);
            return;
        }
        Sheet.show((Activity) c, title, "负一屏应用格子",
                new Sheet.Item("更换应用", "另选一个应用放进这一格", Ui.ACCENT, new Runnable() {
                    @Override public void run() { host.onGardenDockPick(index, title); }
                }),
                new Sheet.Item("清空这一格", "恢复加号占位", Ui.WARN, new Runnable() {
                    @Override public void run() {
                        GardenDockStore.setAt(getContext(), index, "");
                        invalidate();
                    }
                }),
                new Sheet.Item("Dock 透明度", "长按 dock 栏可单独调底板", Ui.TEXT,
                        new Runnable() {
                            @Override public void run() { host.onDockAlpha(); }
                        }));
    }
}
