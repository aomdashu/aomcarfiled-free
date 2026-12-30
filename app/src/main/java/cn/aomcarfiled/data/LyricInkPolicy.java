package cn.aomcarfiled.data;

/**
 * 歌词墨色策略（纯 Java，离线可测）：**墨色跟"承载面"走**，不是跟昼夜一刀切。
 *
 * <h3>为什么（m603，用户「白天模式下歌词的显示问题，当时描边投影影响显示」）</h3>
 * m478 把默认档定成 `NIGHT_TEXT`（近白），理由是歌词**直接压在壁纸上**，
 * 深色壁纸会吃掉黑字 —— 这条对「负一屏」成立。
 *
 * 但桌面歌词是画在**音乐卡卡面**（日间 `#F5F7FA`）上的：白字 49% 压近白卡，
 * 混合出来约 `#FBFCFD`，对比度 1.02:1，等于不可见；靠 `1.6dp/3dp` 的模糊投影
 * 硬撑，投影在浅底上不是"托字"而是**给字刷一圈灰**，于是又脏又糊。
 *
 * 所以分两类承载面：
 *  · **卡内**（有卡面托底）：日间深墨 `#2A2A2A`（对 `#F5F7FA` 约 11.6:1），夜间近白；
 *  · **压壁纸**（负一屏）：始终近白 + **1px 实描边**（替代模糊投影），深浅壁纸都可读。
 */
public final class LyricInkPolicy {

    /** 卡面（日间 `Ui.CARD`）。断言里按这个底色算对比度。 */
    public static final int CARD_DAY_BG = 0xFFF5F7FA;
    /** 卡面（夜间 `Ui.NIGHT_CARD`）。 */
    public static final int CARD_NIGHT_BG = 0xFF1B2136;

    public static final int NIGHT_INK = 0xFFF0F0F0;
    /** 日间卡内墨色：不用纯黑 —— 纯黑在 OLED 车机上偏硬，且与正文 `#000000` 撞色。 */
    public static final int CARD_DAY_INK = 0xFF2A2A2A;

    /** 压壁纸墨色（昼夜都是近白，靠描边保可读性）。 */
    public static final int WALL_INK = NIGHT_INK;

    /** 描边颜色/宽度（px 由宿主按 dp 换）：半透明黑，压深色壁纸时不会变成"黑框"。 */
    public static final int OUTLINE_COLOR = 0x66000000;
    public static final float OUTLINE_DP = 1f;

    private LyricInkPolicy() {}

    /** 卡内墨色（桌面歌词卡）。 */
    public static int onCard(boolean night) {
        return night ? NIGHT_INK : CARD_DAY_INK;
    }

    /** 压壁纸墨色（负一屏）。 */
    public static int onWall(boolean night) {
        return WALL_INK;
    }

    /** 相对亮度（WCAG）。 */
    public static double luminance(int color) {
        double r = channel((color >> 16) & 0xFF);
        double g = channel((color >> 8) & 0xFF);
        double b = channel(color & 0xFF);
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }

    private static double channel(int c) {
        double s = c / 255.0;
        return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
    }

    /** 对比度（1~21）。 */
    public static double contrast(int fg, int bg) {
        double a = luminance(fg), b = luminance(bg);
        double hi = Math.max(a, b), lo = Math.min(a, b);
        return (hi + 0.05) / (lo + 0.05);
    }

    /** 把 fg 以 alpha（0~1）合成到 bg 上，得到实际看到的那一层颜色。 */
    public static int blend(int fg, double alpha, int bg) {
        int a = (int) Math.round(Math.max(0, Math.min(1, alpha)) * 255);
        int r = ((fg >> 16) & 0xFF) * a / 255 + ((bg >> 16) & 0xFF) * (255 - a) / 255;
        int g = ((fg >> 8) & 0xFF) * a / 255 + ((bg >> 8) & 0xFF) * (255 - a) / 255;
        int b = (fg & 0xFF) * a / 255 + (bg & 0xFF) * (255 - a) / 255;
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }
}
