package cn.aomcarfiled.data;

/**
 * 按钮的纯算术层（m606）：尺寸档、按下缩放、accent 叠加合成。
 *
 * <p>为什么单独一个类：这些东西**不碰 Context、不碰 Paint**，所以离线套件能直接
 * javac 编译并断言（{@code tools/checks/*.java} 不许引用 android.*）。带 Context 的
 * 语义色（随昼夜翻转）留在 {@code ui/ButtonTokens}，那里只是这层的门面。
 */
public final class ButtonMetrics {

    private ButtonMetrics() {}

    /** 列表/设置行、底排按钮的统一行高：48dp（≥44dp 触控下限）。 */
    public static final int ROW_DP = 48;
    /** 方形按钮边长。 */
    public static final int SQUARE_DP = 48;
    /** 行按钮 / 方钮圆角。 */
    public static final int RADIUS_DP = 14;
    /** 大卡片圆角（只给卡片用，不与按钮混）。 */
    public static final int CARD_RADIUS_DP = 20;
    /** 按钮内图标边长。 */
    public static final int ICON_DP = 22;
    /** 按下缩放（瞬时，不做动画）。 */
    public static final float PRESS_SCALE = 0.97f;
    /** 主操作圆键（音乐播放）直径。 */
    public static final int PRIMARY_DIAMETER_DP = 54;
    /** 次级圆键（上一曲/下一曲）直径。 */
    public static final int SECONDARY_DIAMETER_DP = 44;

    /** 按下时的缩放系数（瞬时）。 */
    public static float pressScale(boolean pressed) {
        return pressed ? PRESS_SCALE : 1f;
    }

    /**
     * 把 over 以 alpha 叠在 base 上，结果沿用 base 的 alpha（按钮仍是半透卡）。
     *
     * <p>手算而不是 {@code ColorUtils}：零三方库，这里只要 8 个分量运算。
     */
    public static int compose(int base, int over, float alpha) {
        int ba = (base >>> 24) & 0xFF, br = (base >>> 16) & 0xFF,
                bg = (base >>> 8) & 0xFF, bb = base & 0xFF;
        int oa = (over >>> 24) & 0xFF, or = (over >>> 16) & 0xFF,
                og = (over >>> 8) & 0xFF, ob = over & 0xFF;
        float a = oa / 255f * alpha;
        int r = Math.round(br * (1 - a) + or * a);
        int g = Math.round(bg * (1 - a) + og * a);
        int b = Math.round(bb * (1 - a) + ob * a);
        return (ba << 24) | (r << 16) | (g << 8) | b;
    }
}
