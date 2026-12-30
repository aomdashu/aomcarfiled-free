package cn.aomcarfiled.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.view.View;

import cn.aomcarfiled.data.Prefs;
import cn.aomcarfiled.garden.GardenTone;

/**
 * 兜底圆钮。
 *
 * 对应原桌面帮助里的那一句：「不显示 Dock 时，叶子退化为悬浮圆钮」。
 *
 * 为什么必须有它：它是桌面上去「全部应用」的常驻入口。Dock 藏起来之后，
 * 用户能长按空白处叫出菜单，但那个菜单里没有「全部应用」—— 桌面就变成一座孤岛，
 * 装了的应用一个都打不开。这不是"少一个入口"，是把人关在外面。
 *
 * 位置（2026-11-03 起常驻，两个落点）：
 * - Dock 在侧边：交给宿主挂到栏下方、在栏宽里居中；
 * - Dock 在底部或隐藏：贴格子区左下角。右下角那一格在常见版式里是时间卡，
 *   卡片底部正好是天气/车速两组小字，圆钮压上去会把最后一行盖掉一半。
 *
 * 入口直径与Dock厚度同源：宿主传入标准70dp或窄档56dp，两个落点始终使用同一尺寸。
 * 测量尊重父级约束，不能再用组件内部默认值覆盖宿主给定的栏宽。
 *
 * 不做拖动或手势缩放：桌面上已经有格子拖拽和分隔条拖比例两套手势，
 * 再加一个可以拖来拖去的圆钮，用户分不清"我现在拖的是谁"。
 */
public class DotButton extends View {

    private static final int SIZE_DP = 46;   // 尚未接收宿主Dock尺寸时的构造兜底。

    /*
     * 这个类只有两个实例：桌面兜底圆钮（darkPlate=false，HomeActivity.applyDot）
     * 和负一屏应用入口（darkPlate=true，GardenActivity 的 appsButton）。
     *
     * m204 用户「负一屏的应用按钮绘制不统一」：此前这两颗钮的「材质」被分别维护，
     * 到 m203 之后分裂成三处肉眼可见的差异——
     *   九点墨色：主页 62% 半透明 / 负一屏 GardenTone.text 满不透明（夜纯白、日纯黑）；
     *   描边：主页 Ui.EDGE / 负一屏 GardenTone.edge（m170 起的 50%，m184 起的日间 10% 黑）；
     *   白天地板：主页没有 / 负一屏抬到 WALL_PLATE_MIN 62%。
     * 并排看就是「一个发灰一个发亮、边框一亮一暗、一个更实一个更虚」。
     *
     * 现在统一到桌面那颗的口径：九点 62% 半透明墨、描边 {@link Ui#EDGE}、
     * 不设白天地板。理由——九点钮是同一件东西，两页的位置不同不该改变笔画浓度；
     * 而材质（卡面深浅）的昼夜差异仍由 darkPlate 分支决定，见 bgPlate.setColor。
     *
     * 卡面本身两边也不冲突：{@code GardenTone.card} 与 {@code Ui.CARD} 的日夜取值
     * 逐值相同（夜 NIGHT_CARD、日 #EDEDED），只是取法不同——前者直接问 NightMode、
     * 后者由 applyTheme 写静态字段。负一屏那颗在 onCreate 里建，那时 applyTheme
     * 可能还没跑过，所以走 GardenTone；桌面那颗建得晚，走 Ui.CARD 没问题。
     */
    private final Paint pDot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final GradientDrawable bgPlate;
    private final boolean darkPlate;
    private int sizePx;
    private int plateAlpha = -1;

    public DotButton(Context c) {
        this(c, false);
    }

    /** 负一屏入口：带 darkPlate 标记，卡面取 GardenTone（与 Ui.CARD 日夜同值，见类头注释）。 */
    public DotButton(Context c, boolean darkPlate) {
        super(c);
        this.darkPlate = darkPlate;
        sizePx = Ui.dp(c, SIZE_DP);

        // m204：两颗圆钮统一到同一套画法（用户「负一屏的应用按钮绘制不统一」）。
        // m184 曾把负一屏这颗的九点改成 GardenTone.text(c) 实色，于是主页是
        // 62% 半透明的墨、负一屏是满不透明纯白/纯黑，并排看一个发灰一个发亮。
        // 九点就是九点，材质差异不该落到笔画的浓度上——统一回 62% 半透明，
        // 让「九点比描边略淡」这个层级关系两边一致。
        pDot.setColor(Ui.alpha(Ui.TEXT, 0.62f));

        bgPlate = new GradientDrawable();
        bgPlate.setShape(GradientDrawable.OVAL);
        // 填充压到和 Dock 胶囊同一个量级（都是深底 + 一圈描边）：圆钮变成"胶囊下面
        // 的另一块"，而不是一块更亮的贴片。填充用 CARD_HI 的话，它比旁边的卡片还亮，
        // 在一屏深色里成了最亮的东西 —— 一个"备用入口"不该抢这个位置。
        bgPlate.setColor(darkPlate ? GardenTone.card(c) : Ui.CARD);
        bgPlate.setStroke(Ui.dp(c, 1), plateEdge());
        GradientDrawable mask = new GradientDrawable();
        mask.setShape(GradientDrawable.OVAL);
        mask.setColor(0xFFFFFFFF);
        setBackground(new RippleDrawable(
                ColorStateList.valueOf(Ui.alpha(Ui.TEXT, 0.14f)), bgPlate, mask));
        setClickable(true);
        applyPlateAlpha(Prefs.widgetAlpha(c));
    }

    /**
     * 背景随全局组件透明度走（2026-11-07 用户指出圆钮没同步这套设计）。
     * 与 DockView#applyPlateAlpha 完全同口径：0–100%范围防呆，只透底板，九点保持
     * 原色（等同 Dock 图标不随底板变淡）。
     */
    public void applyPlateAlpha(int pct) {
        if (pct == plateAlpha) return;
        plateAlpha = pct;
        Context c = getContext();
        float a = Math.max(0f, Math.min(1f, pct / 100f));
        // m204：去掉负一屏那颗的白天托底（原先把 40% 抬到 WALL_PLATE_MIN 62%）。
        // 用户要求两颗钮统一，主页那颗从来没有这道地板；留着就变成「同一颗钮，
        // 在负一屏比在桌面更实」。底板色另有一层与卡片同源的处理见下方 setColor。
        bgPlate.setColor(Ui.alpha(darkPlate ? GardenTone.card(c) : Ui.CARD, a));
        bgPlate.setStroke(Ui.dp(c, 1), plateEdge());
        invalidate();
    }

    /** 描边色：两颗钮同源，统一走 {@link Ui#EDGE}（m204）。 */
    private int plateEdge() {
        // m204：此前负一屏那颗走 GardenTone.edge（夜 50% #303030 / 日 10% 黑），
        // 桌面那颗走 Ui.EDGE，并排看两种边。九点钮是同一件东西，描边也统一。
        return Ui.EDGE;
    }

    /** 直径，宿主摆位置时要用。 */
    public int sizePx() {
        return sizePx;
    }

    /** 与宿主Dock共用厚度，切换标准/窄档时同步更新入口直径。 */
    public void setSizePx(int pixels) {
        int value = Math.max(1, pixels);
        if (sizePx == value) return;
        sizePx = value;
        requestLayout();
        invalidate();
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        setMeasuredDimension(resolveSize(sizePx, wSpec), resolveSize(sizePx, hSpec));
    }

    @Override
    protected void onDraw(Canvas cv) {
        // 设置页改完透明度回来，圆钮底板与 Dock 胶囊同帧跟进（同 DockView 的读一次 int 口径）
        applyPlateAlpha(Prefs.widgetAlpha(getContext()));
        // 九宫格圆点：抽屉里的应用是网格，这个符号就是"所有格子的总和"。
        // 长按菜单里的「全部应用」是同一件事的文字版，图形和文字对得上，人才敢点。
        // 点阵随最终入口直径按比例缩放，切标准/窄档时不能停留在旧固定尺寸。
        float size = Math.min(getWidth(), getHeight()) * 0.42f;
        float cell = size / 3.4f;
        float gap = cell * 0.55f;
        float total = cell * 3 + gap * 2;
        float x0 = getWidth() / 2f - total / 2f + cell / 2f;
        float y0 = getHeight() / 2f - total / 2f + cell / 2f;
        for (int r = 0; r < 3; r++) {
            for (int col = 0; col < 3; col++) {
                cv.drawCircle(x0 + col * (cell + gap), y0 + r * (cell + gap),
                        cell / 2f, pDot);
            }
        }
    }
}
