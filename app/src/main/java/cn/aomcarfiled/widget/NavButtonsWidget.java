package cn.aomcarfiled.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.ViewConfiguration;

import cn.aomcarfiled.garden.GardenTone;
import cn.aomcarfiled.ui.Ui;

/**
 * 时间卡里的「回家 / 上班」两个快捷键（2026-11-04）。
 *
 * 为什么是一块自绘组件、而不是两个 Button：卡片全是 Canvas 直绘，插两个真
 * Button 要带原生 ripple/背景/最小高度，5.x 上还会多出两套 focus 态；这块
 * 只是两个圆角矩形 + 两个图标，自绘一共不到两百行，2G 内存下也不新增任何
 * 布局层级以外的对象。
 *
 * 两种形态（由高度档位下发，见 TimeCard）：
 * <pre>
 *   PILL  [🏠 回家] [💼 上班]   卡够高时带文字
 *   ICON  [🏠]      [💼]        卡矮时只留图标，间距不变
 * </pre>
 * 图标按 Lucide 语言手绘：24×24 网格、圆头描边、线宽约为图标边长的 9%，
 * 不用位图 —— 车机 ROM 换密度时位图会糊，短划不会。
 *
 * 绘制全部走 drawLine / drawRoundRect，复用实例级 RectF，onDraw 不分配对象。
 *
 * 2026-11-12 用户「优化 2 个导航按钮」：胶囊态图标 15→19dp 并改吃主题色
 * （操作图形口径，与媒体卡控制键一致），底色/描边/按下态各加深一档。
 */
public class NavButtonsWidget extends WidgetView {

    public interface Listener {
        /** home=true 是「回家」，false 是「上班」。 */
        void onGo(boolean home);
    }

    public static final int MODE_ICON = 0;
    public static final int MODE_PILL = 1;

    /** 等比基准行高（dp）——与 GardenSystemToggles 的 BASE_ROW_DP 同口径。 */
    private static final float BASE_ROW_DP = 64f;
    /** 2026-11-18 用户「优化导航按钮尺寸」：方钮边长 48dp 等比缩放——
     *  略大于系统方钮 40dp、又比原来的整行高 64dp 收敛。
     *  m189 用户「导航按钮和控制中心按钮对比应用图标按钮上下高度，保持 dock 栏 UI
     *  设计一致性」：宿主的行高现在直接传「负一屏应用图标的实际边长」，方钮就必须
     *  铺满这个行高；再按 48dp·scale 缩一次会变成 27dp，比旁边的应用图标小一圈。 */
    private static final float CELL_SIDE_DP = 48f;
    /** 两枚导航方钮之间的缝（dp），随档位等比。 */
    private static final float CELL_GAP_DP = 6f;

    private static float gardenScale(Context c, int rowHeightPx) {
        float rh = rowHeightPx > 0 ? rowHeightPx : Ui.dpf(c, BASE_ROW_DP);
        return rh / Math.max(1f, Ui.dpf(c, BASE_ROW_DP));
    }

    /**
     * 紧凑双图标组的整行宽度（px）——给负一屏底排排布用（2026-11-18）。
     *
     * 每枚方钮边长 48dp·等比（略大于系统方钮 40dp），两枚 + 中间一道 6dp·等比缝。
     * 宿主按这个宽度给 View 明确像素宽（WidgetView 继承 FrameLayout，没有子 View，
     * WRAP_CONTENT 会量成 0，必须给确定宽）。返回的是外框宽，内部两钮怎么分由
     * {@link #gapPx} / {@link #btnW} 负责，不影响外框。
     */
    public static int contentWidth(Context c, int rowHeightPx) {
        float s = gardenScale(c, rowHeightPx);
        float side = rowHeightPx > 0 ? rowHeightPx : Ui.dpf(c, CELL_SIDE_DP) * s;
        return Math.round(2f * side + Ui.dpf(c, CELL_GAP_DP) * s);
    }

    private final Paint pFill;
    private final Paint pFillDown;
    private final Paint pEdge;
    private final Paint pIcon;
    private final Paint pIconFill;
    private final Paint pText;
    /** 按钮底、图标框各用一块，避免互相覆盖。 */
    private final RectF btnRect = new RectF();
    private final RectF iconRect = new RectF();
    /** 2026-11-18 实心图标：实例级 Path 复用，onDraw 不分配对象。 */
    private final Path housePath = new Path();
    private final Path bagPath = new Path();

    private int mode = MODE_PILL;
    /** 负一屏方钮风格（2026-11-18）：只给负一屏那枚开，画成与系统快捷开关同款
     *  小圆角方钮（GardenTone 深色三态）；主屏时间卡保持原药丸风格不受影响。 */
    private boolean gardenStyle = false;
    private int pressed = -1;
    private int downButton = -1;
    private float downX, downY;
    private final int touchSlop;
    private Listener listener;

    public NavButtonsWidget(Context c) {
        super(c);
        touchSlop = ViewConfiguration.get(c).getScaledTouchSlop();
        pFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        // 2026-11-12 优化（用户「优化 2 个导航按钮」）：0.08→0.10，跟负一屏
        // 系统开关排同档；按下态同步加深一档。
        pFill.setColor(Ui.alpha(Ui.TEXT, 0.10f));
        pFillDown = new Paint(Paint.ANTI_ALIAS_FLAG);
        // 按下态只改填充：不加描边、不加缩放，车机上"亮一下"就够，动画反而拖帧
        pFillDown.setColor(Ui.alpha(Ui.TEXT, 0.24f));
        pEdge = new Paint(Paint.ANTI_ALIAS_FLAG);
        pEdge.setStyle(Paint.Style.STROKE);
        pEdge.setStrokeWidth(Ui.dpf(c, 1f));
        pEdge.setColor(Ui.alpha(Ui.TEXT, 0.18f));
        pIcon = new Paint(Paint.ANTI_ALIAS_FLAG);
        pIcon.setStyle(Paint.Style.STROKE);
        pIcon.setStrokeCap(Paint.Cap.ROUND);
        pIcon.setStrokeJoin(Paint.Join.ROUND);
        pIcon.setColor(Ui.TEXT);
        // 2026-11-18 实心图标：填充画笔，颜色每帧在 drawButton 里吃 Ui.ACCENT。
        pIconFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        pIconFill.setStyle(Paint.Style.FILL);
        pIconFill.setColor(Ui.ACCENT);
        pText = Ui.paint(c, 13, Ui.TEXT, 2);
        pText.setTextAlign(Paint.Align.LEFT);
    }

    @Override
    public String id() {
        return "navgo";
    }

    public void setListener(Listener l) {
        listener = l;
    }

    public void setMode(int m) {
        if (mode == m) return;
        mode = m;
        invalidate();
    }

    /** 负一屏方钮风格开关：画成与系统快捷开关同款小圆角方钮 + 深色三态。 */
    public void setGardenStyle(boolean on) {
        if (gardenStyle == on) return;
        gardenStyle = on;
        // 底色/描边 paint 的颜色随风格切换，切主题过时也由 onDraw 每帧兜底。
        applyTone(getContext());
        invalidate();
    }

    private void applyTone(Context c) {
        if (gardenStyle) {
            // 与 GardenSystemToggles 同口径：卡面材质 + 描边 + 文字色全部走 GardenTone。
            // m168 用户「按钮需要增加填充」：负一屏底栏两颗淡底钮的底板从 0.06
            // 提到 0.20（按下态 0.32），仍透壁纸但轮廓清楚，与控制中心长条同档。
            // m184：叠加墨色随昼夜换边——夜间叠白、日间叠黑，浅灰卡上白墨不可见。
            // 仍只改 gardenStyle 分支，主屏时间卡的药丸风格不受影响。
            /*
             * m641（用户「负一屏的控制中心和导航按钮颜色不一致」）：
             * 底板与控制中心统一到同一个来源，不再自己叠墨。
             *
             * 原来这里叠的是 ink(0.20/0.10) —— 日间=黑 20%、夜间=白 10%，
             * 出的是「半透明暗块」；而控制中心那颗长条是
             * {@code Ui.alpha(GardenTone.card(c), a)} 的**实体材质色**（日间浅灰 #F5F7FA）。
             * 同一屏上一边浅灰板、一边暗玻璃，两套体系并排放，就是用户看到的"颜色不一致"。
             *
             * 直接取控制中心那对公开取色（dockPlateColor / dockPlateEdge），
             * 连透明度档位（gardenDockAlpha）也跟着走 —— 同屏元素不该各调各的。
             * 按下态仍比常态略深一档，保持原有按压反馈强度。
             */
            pFill.setColor(cn.aomcarfiled.garden.GardenSystemToggles.dockPlateColor(c));
            pFillDown.setColor(Ui.alpha(GardenTone.cardHi(c), Ui.WALL_PLATE_MIN));
            pEdge.setColor(cn.aomcarfiled.garden.GardenSystemToggles.dockPlateEdge(c));
        } else {
            pFill.setColor(Ui.alpha(Ui.TEXT, 0.10f));
            pFillDown.setColor(Ui.alpha(Ui.TEXT, 0.24f));
            pEdge.setColor(Ui.alpha(Ui.TEXT, 0.18f));
        }
    }

    @Override
    public void setEnabled(boolean enabled) {
        if (!enabled) cancelPress();
        super.setEnabled(enabled);
    }

    /** 两枚按钮之间的缝（px）。负一屏方钮风格与 contentWidth 同口径（6dp·等比），
     *  主屏时间卡沿用原逻辑（窄卡 6dp / 宽卡 9dp）。 */
    private float gapPx(Context c) {
        if (gardenStyle) return Ui.dpf(c, CELL_GAP_DP) * gardenScale(c, h);
        return Ui.dpf(c, w < Ui.dp(c, 150) ? 6f : 9f);
    }

    private float btnW(Context c) {
        return (w - gapPx(c)) / 2f;
    }

    private float btnLeft(Context c, int i) {
        float bw = btnW(c);
        return i == 0 ? 0f : bw + gapPx(c);
    }

    @Override
    protected void onDraw(Canvas cv) {
        if (w <= 0 || h <= 0) return;
        Context c = getContext();
        float bw = btnW(c);
        if (bw <= 0) return;
        // 胶囊圆角取半高，但不超过半宽（极窄卡上会变成一颗药丸而不是圆角矩形）。
        // 负一屏方钮风格改小圆角方钮（与 GardenSystemToggles 的 corner=r*0.30 同口径，
        // 即边长*0.15），看起来像同一家族的控件。
        float side = Math.min(h, bw);
        /*
         * m606（用户「负一屏的导航按钮…没有设计感」）：圆角与控制中心长条统一到
         * ButtonTokens.RADIUS_DP(14dp)。改前这里取 side*0.15 = 7.2dp，控制中心是
         * min(h,w)*0.30 = 14.4dp —— 并排两枚控件圆角差一倍，像两个不同的人画的。
         * 主屏药丸分支仍是半高（side/2f），不跟着改。
         */
        float r = gardenStyle
                ? Math.min(Ui.dpf(c, cn.aomcarfiled.ui.ButtonTokens.RADIUS_DP), side / 2f)
                : side / 2f;
        // 负一屏方钮风格：方钮铺满宿主给的行高（m189 起宿主传的就是应用图标边长），
        // 不再按 48dp·等比另缩一次——否则它会比同一排的控制中心长条/应用图标都小一圈。
        // 主屏 MODE_PILL 仍是整行高，行为不变。
        float boxTop = 0f;
        float boxH = h;
        for (int i = 0; i < 2; i++) {
            float l = btnLeft(c, i);
            btnRect.set(l, boxTop, l + bw, boxTop + boxH);
            /*
             * 按下收缩只做在负一屏方钮上（m606）：它和控制中心同排，两者一个缩一个不缩
             * 会显得手感不一致；主屏药丸维持原口径，不动桌面观感。
             */
            float ps = gardenStyle ? cn.aomcarfiled.ui.ButtonTokens.pressScale(i == pressed) : 1f;
            cv.save();
            cv.scale(ps, ps, l + bw / 2f, boxTop + boxH / 2f);
            cv.drawRoundRect(btnRect, r, r, i == pressed ? pFillDown : pFill);
            cv.drawRoundRect(btnRect, r, r, pEdge);
            drawButton(cv, c, i == 0, l, bw, boxTop, boxH);
            cv.restore();
        }
    }

    /**
     * 一枚按钮的内容：图标（+ 文字），整体在钮内水平居中、垂直居中。
     *
     * 为什么整组居中而不是"图标贴左、文字居中"：两枚钮在 202dp 的卡上各只有
     * 90dp 上下，贴左排会让右半边空出一大块，看着像没画完。
     */
    private void drawButton(Canvas cv, Context c, boolean home, float l, float bw,
                            float boxTop, float boxH) {
        boolean withText = mode == MODE_PILL;
        // 图标尺寸以方钮框高 boxH 为基准（不是整行高 h），负一屏方形钮才不会把图标
        // 画得过大；主屏胶囊框 boxH==h，行为不变。
        float icon = withText
                ? Math.min(boxH * 0.58f, Ui.dpf(c, 19f))
                : Math.min(boxH * 0.58f, bw * 0.46f);
        /*
         * m645（用户选方案 1）：线宽统一走 IconGrid.strokePx —— 原来这里是
         * clamp(icon*0.105, 1.1dp, 2.4dp) 自成一套，与控制中心/音乐卡三个值互不相干。
         */
        pIcon.setStrokeWidth(cn.aomcarfiled.data.IconGrid.strokePx(icon, Ui.dpf(c, 1.2f)));
        // m171：负一屏 dock 栏功能图标默认白色（不用主题色）；回家/上班无激活态，恒白。
        // 主屏时间卡药丸分支仍用主题色，保持原样。
        // m184：日间卡面是浅灰，白图标看不见——负一屏分支改走 GardenTone 文字色。
        int glyphColor = gardenStyle ? GardenTone.text(c) : Ui.ACCENT;
        pIcon.setColor(glyphColor);
        pIconFill.setColor(glyphColor);

        float textW = 0f;
        if (withText) {
            pText.setTextSize(Ui.sp(c, 13));
            textW = pText.measureText(home ? "回家" : "上班");
        }
        float space = withText ? Ui.dpf(c, 5f) : 0f;
        float total = icon + space + textW;
        float x = l + (bw - total) / 2f;
        float cy = boxTop + boxH / 2f;
        if (home) {
            drawHouse(cv, x + icon / 2f, cy, icon);
        } else {
            drawBag(cv, x + icon / 2f, cy, icon);
        }
        if (withText) {
            float base = cy - (pText.ascent() + pText.descent()) / 2f;
            cv.drawText(home ? "回家" : "上班", x + icon + space, base, pText);
        }
    }

    /**
     * 房子：实心三角屋顶 + 实心墙体 + 门洞镂空（2026-11-18 用户「绘制实心导航图标」，
     * 参考图是白色实心 house）。用 Path + NON_ZERO 绕向：墙体顺时针、门洞逆时针即挖空。
     * 屋顶底边与墙体顶边同为 y=0.50 精确对接，不留描边缝隙。
     */
    private void drawHouse(Canvas cv, float cx, float cy, float s) {
        /*
         * m607：按 data/IconGrid 的 24 网格重绘（Apple `icons.md`：同一界面内 size /
         * detail / stroke / perspective 必须一致，非对称图标要做光学居中）。
         * 改前是"按 s 的百分比手搓"（0.50 / 0.06 / 0.95…），四个绝对值之间没有共同基准，
         * 和其它三个控制中心图标并排时屋顶会显得偏小。现在屋顶/墙体/门洞全部落在
         * 网格坐标上，并整体上移 0.3 网格（视觉重心在墙体，不下沉就会显低）。
         */
        float k = cn.aomcarfiled.data.IconGrid.scale(s);
        float dy = cn.aomcarfiled.data.IconGrid.OPTICAL_DY_HOUSE * k;
        float ox = cx, oy = cy + dy;
        float hw = cn.aomcarfiled.data.IconGrid.HOUSE_HALF_W * k;
        float apex = oy + cn.aomcarfiled.data.IconGrid.HOUSE_APEX_Y * k;
        float eave = oy + cn.aomcarfiled.data.IconGrid.HOUSE_EAVE_Y * k;
        float base = oy + cn.aomcarfiled.data.IconGrid.HOUSE_BASE_Y * k;
        float doorHw = cn.aomcarfiled.data.IconGrid.HOUSE_DOOR_HALF_W * k;
        float doorTop = oy + cn.aomcarfiled.data.IconGrid.HOUSE_DOOR_TOP_Y * k;

        housePath.reset();
        // 屋顶 + 墙体一体（顺时针），再逆时针挖门洞 —— 实心图标靠 NON_ZERO 绕向镂空。
        housePath.moveTo(ox, apex);
        housePath.lineTo(ox + hw, eave);
        housePath.lineTo(ox + hw, base);
        housePath.lineTo(ox - hw, base);
        housePath.lineTo(ox - hw, eave);
        housePath.close();
        housePath.moveTo(ox - doorHw, base);
        housePath.lineTo(ox - doorHw, doorTop);
        housePath.lineTo(ox + doorHw, doorTop);
        housePath.lineTo(ox + doorHw, base);
        housePath.close();
        cv.drawPath(housePath, pIconFill);
    }

    /**
     * 公文包：实心包体 + 拱形提手 + 一条中缝（m607 按 24 网格重绘）。
     *
     * <p>提手内孔逆时针挖空（NON_ZERO），孔底探入包体顶沿露出"一体拱门"；
     * 中缝用背景色横线切开，让实心块在 16dp 下仍能认出是 briefcase 而不是方块。
     */
    private void drawBag(Canvas cv, float cx, float cy, float s) {
        float k = cn.aomcarfiled.data.IconGrid.scale(s);
        float dy = cn.aomcarfiled.data.IconGrid.OPTICAL_DY_BAG * k;
        float ox = cx, oy = cy + dy;
        float hw = cn.aomcarfiled.data.IconGrid.BAG_HALF_W * k;
        float top = oy + cn.aomcarfiled.data.IconGrid.BAG_TOP_Y * k;
        float bot = oy + cn.aomcarfiled.data.IconGrid.BAG_BOTTOM_Y * k;
        float rr = cn.aomcarfiled.data.IconGrid.BAG_RADIUS * k;
        float hhw = cn.aomcarfiled.data.IconGrid.BAG_HANDLE_HALF_W * k;
        float htop = oy + cn.aomcarfiled.data.IconGrid.BAG_HANDLE_TOP_Y * k;

        bagPath.reset();
        bagPath.addRoundRect(ox - hw, top, ox + hw, bot, rr, rr, Path.Direction.CW);
        bagPath.addRoundRect(ox - hhw, htop, ox + hhw, top + rr * 2f, rr, rr, Path.Direction.CW);
        bagPath.addRoundRect(ox - hhw + rr, htop + rr, ox + hhw - rr, top + rr * 2f,
                rr * 0.6f, rr * 0.6f, Path.Direction.CCW);
        cv.drawPath(bagPath, pIconFill);

        // 中缝：用与卡面同色的细横线切开包体（实心图标在 16dp 下靠它区分"箱子"和"盒子"）。
        float seamY = oy + cn.aomcarfiled.data.IconGrid.BAG_SEAM_Y * k;
        pIcon.setStyle(Paint.Style.STROKE);
        // m645：包体中缝也走同一支（原为 STROKE*0.75，比标准细 25%）
        pIcon.setStrokeWidth(cn.aomcarfiled.data.IconGrid.strokePx(
                hw * 2f, Ui.dpf(getContext(), 1.2f)));
        // 复用 bagPath（onDraw 不许 new）：包体已经画完，reset 后再当中缝路径。
        bagPath.reset();
        bagPath.moveTo(ox - hw, seamY);
        bagPath.lineTo(ox + hw, seamY);
        cv.drawPath(bagPath, pIcon);
    }

    /** 触点落在哪一枚上：缝里返回 -1（宁可没反应，不要点左出右）。 */
    private int hit(float x, float y) {
        if (x < 0 || x >= w || y < 0 || y >= h) return -1;
        Context c = getContext();
        float bw = btnW(c);
        if (bw <= 0) return -1;
        float gap = gapPx(c);
        if (x < bw) return 0;
        if (x > bw + gap) return 1;
        return -1;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) {
            cancelPress();
            return false;
        }
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                downX = e.getX();
                downY = e.getY();
                downButton = hit(downX, downY);
                pressed = downButton;
                invalidate();
                return pressed >= 0;
            }
            case MotionEvent.ACTION_MOVE: {
                // 一旦成为拖动就永久取消本次点击，不能滑出后滑回来又触发导航。
                if (downButton >= 0 && (hit(e.getX(), e.getY()) != downButton || moved(e))) cancelPress();
                return true;
            }
            case MotionEvent.ACTION_UP: {
                int i = hit(e.getX(), e.getY());
                int original = downButton;
                boolean click = original >= 0 && i == original && !moved(e);
                cancelPress();
                if (click && listener != null) {
                    performClick();
                    listener.onGo(original == 0);
                }
                return true;
            }
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
                cancelPress();
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }

    private boolean moved(MotionEvent event) {
        float dx = event.getX() - downX;
        float dy = event.getY() - downY;
        return dx * dx + dy * dy > touchSlop * touchSlop;
    }

    private void cancelPress() {
        downButton = -1;
        if (pressed < 0) return;
        pressed = -1;
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelPress();
        super.onDetachedFromWindow();
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
