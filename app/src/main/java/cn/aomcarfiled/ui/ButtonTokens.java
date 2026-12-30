package cn.aomcarfiled.ui;

import android.content.Context;

/**
 * 全项目按钮的唯一 token 源（m606）。
 *
 * <h3>为什么要有这个类</h3>
 * 改前同一个"按钮"在项目里有 7 种圆角（8/10/12/13/14/16/20dp）、251 处硬编码色值、
 * 9 个按钮类里只有 3 个有按下反馈 —— 用户看到的直接后果是"负一屏三组按钮没有设计感"：
 * 不是某一个丑，而是**它们不像同一个人画的**。
 *
 * <p>本类只放三件事：**尺寸档**、**语义色**、**状态换算**。任何按钮画之前先来这里取，
 * 不许再就地写 dp/色值。三层结构照 design-system 的口径：
 * primitive（具体数值/色值，本类常量）→ semantic（{@link #surface}/{@link #fg}…，
 * 随昼夜翻转）→ component（调用方按档位组合，如 {@link #ROW_DP} + {@link #RADIUS_DP}）。
 *
 * <h3>四态矩阵（每个按钮都必须齐全）</h3>
 * <pre>
 *           底色                    文字/图标        描边            缩放
 * default   surface                 fg               1dp outline     1.00
 * pressed   surface + accent 8%     fg               无              0.97
 * selected  accent                  onAccent         无              1.00
 * disabled  surface@40%             fg@38%           1dp outline@38% 不响应
 * </pre>
 *
 * <h3>为什么反馈是瞬时、不做动画</h3>
 * 2G 车机红线：{@code ValueAnimator} 是常驻对象，且 120ms 的缓动在触摸反馈尺度上
 * 和"立刻到 0.97"肉眼几乎无差。jemand 想改动画，请先量 gfxinfo 再决定。
 */
public final class ButtonTokens {

    private ButtonTokens() {}

    // ---- 尺寸档（只有这四档，别再加第五种圆角）----

    // 数值唯一定义在 data/ButtonMetrics（纯 Java，离线套件可断言），这里只做转发。
    public static final int ROW_DP = cn.aomcarfiled.data.ButtonMetrics.ROW_DP;
    public static final int SQUARE_DP = cn.aomcarfiled.data.ButtonMetrics.SQUARE_DP;
    public static final int RADIUS_DP = cn.aomcarfiled.data.ButtonMetrics.RADIUS_DP;
    public static final int CARD_RADIUS_DP = cn.aomcarfiled.data.ButtonMetrics.CARD_RADIUS_DP;
    public static final int ICON_DP = cn.aomcarfiled.data.ButtonMetrics.ICON_DP;
    public static final float PRESS_SCALE = cn.aomcarfiled.data.ButtonMetrics.PRESS_SCALE;
    public static final int PRIMARY_DIAMETER_DP = cn.aomcarfiled.data.ButtonMetrics.PRIMARY_DIAMETER_DP;
    public static final int SECONDARY_DIAMETER_DP = cn.aomcarfiled.data.ButtonMetrics.SECONDARY_DIAMETER_DP;

    // ---- 语义色（随昼夜翻转）----

    /** 按钮底：日间白卡、夜间深卡，都透一点壁纸。 */
    public static int surface(Context c) {
        return cn.aomcarfiled.garden.GardenTone.card(c);
    }

    /** 按下底：底 + accent 8%。 */
    public static int pressed(Context c) {
        return compose(surface(c), cn.aomcarfiled.ui.Ui.ACCENT, 0.08f);
    }

    /** 描边：日间黑 4%、夜间白 8%。 */
    public static int outline(Context c) {
        return cn.aomcarfiled.garden.GardenTone.edge(c);
    }

    /** 文字/图标墨色。 */
    public static int fg(Context c) {
        return cn.aomcarfiled.garden.GardenTone.text(c);
    }

    /** 禁用墨色（38%）。 */
    public static int fgDisabled(Context c) {
        return cn.aomcarfiled.ui.Ui.alpha(fg(c), 0.38f);
    }

    /** 选中态底：唯一强调色。 */
    public static int accent() {
        return cn.aomcarfiled.ui.Ui.ACCENT;
    }

    /** 选中态前景：白。 */
    public static int onAccent() {
        return 0xFFFFFFFF;
    }

    /** 按下时的缩放系数（瞬时，不带动画）。 */
    public static float pressScale(boolean pressed) {
        return cn.aomcarfiled.data.ButtonMetrics.pressScale(pressed);
    }

    /** 圆形主键半径 px。 */
    public static float primaryRadiusPx(Context c) {
        return cn.aomcarfiled.ui.Ui.dpf(c, PRIMARY_DIAMETER_DP * 0.5f);
    }

    /** 圆形次级键半径 px。 */
    public static float secondaryRadiusPx(Context c) {
        return cn.aomcarfiled.ui.Ui.dpf(c, SECONDARY_DIAMETER_DP * 0.5f);
    }

    /**
     * 把 accent 以 alpha 叠在底色上（不做整色替换，保证夜间也透壁纸）。
     * 实现在 data/ButtonMetrics.compose，那里是纯算术、可被离线套件复核。
     */
    public static int compose(int base, int over, float alpha) {
        return cn.aomcarfiled.data.ButtonMetrics.compose(base, over, alpha);
    }
}
