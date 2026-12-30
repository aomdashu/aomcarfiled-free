package cn.aomcarfiled.data;

/**
 * 全局组件透明度的昼夜双档口径（纯函数，不依赖 Android，离线可断言）。
 *
 * <h3>为什么要分昼夜</h3>
 *
 * 同一个不透明度在浅色卡与深色卡上的观感差得很远：日间卡面本来就亮，
 * 40% 已经能把壁纸透出来；夜间卡面近黑，同样 40% 会糊成一片、分不清卡片边界。
 * 用户要的是「日间一套、夜间一套」，而不是一个值硬套两种底色。
 *
 * <h3>为什么保留单一读取入口</h3>
 *
 * 全工程有 15 处读 `Prefs.widgetAlpha()`（桌面卡片、Dock、圆钮、导航钮、地图位、
 * 负一屏、应用页顶栏……）。如果改成「调用方自己传昼夜」，每一处都要改、而且
 * 任何一处漏改就是新的不一致。所以 {@link #effective} 吃 (day, night, isNight)
 * 三参，由 `Prefs.widgetAlpha(Context)` 内部补上当前昼夜 —— 调用点一句不动。
 *
 * <h3>向后兼容</h3>
 *
 * 老版本只存了一个 `widget_alpha`。迁移口径：日间沿用老值，夜间也先沿用老值
 * （{@link #NIGHT_UNSET} 表示「夜间还没单独设过」），用户一旦在夜间调过滑条，
 * 夜间值才独立。这样升级后观感逐像素不变，不会出现「一升级夜间就变样」。
 */
public final class WidgetAlpha {

    /** 夜间尚未单独设置：读取时回落到日间值。 */
    public static final int NIGHT_UNSET = -1;
    public static final int MIN = 0;
    public static final int MAX = 100;
    /** 日间默认。2026-11-12 Bencho 要求由 100 改 40，沿用至今。 */
    public static final int DAY_DEFAULT = 40;

    private WidgetAlpha() { }

    /** 钳到 0~100。 */
    public static int clamp(int value) {
        if (value < MIN) return MIN;
        return value > MAX ? MAX : value;
    }

    /**
     * 当前生效的百分比。
     *
     * @param day     日间值（0~100）
     * @param night   夜间值；{@link #NIGHT_UNSET} 表示跟随日间
     * @param isNight 当前是否夜间
     */
    public static int effective(int day, int night, boolean isNight) {
        int d = clamp(day);
        if (!isNight) return d;
        return night == NIGHT_UNSET ? d : clamp(night);
    }

    /** 是否已为夜间单独设过值（设置页据此决定要不要把夜间滑条标为"跟随日间"）。 */
    public static boolean nightOverridden(int night) {
        return night != NIGHT_UNSET;
    }

    /** 设置页展示用的夜间值：未单独设置时显示跟随日间的那个数。 */
    public static int nightDisplay(int day, int night) {
        return night == NIGHT_UNSET ? clamp(day) : clamp(night);
    }
}
