package cn.aomcarfiled.data;

/**
 * 时间卡片「大时间」透明度的唯一口径（纯函数，不依赖 Android，离线可断言）。
 *
 * <h3>m335：从「单值 + 跟随昼夜」改为「日/夜双档」</h3>
 *
 * 旧模型只有一个覆盖值：`FOLLOW`(-1) 表示按昼夜取默认（日 0.70 / 夜 0.40），
 * 一旦用户手动调过，就变成 0~100 的**昼夜同值**。问题是手动那一档会同时把
 * 另一档也改掉 —— 用户只想调夜间，日间也跟着变了。
 *
 * 这与「组件透明度」的模型也不一致：那个页面一直是日/夜各存一份。用户要求
 * 两边对齐，所以这里改成同一套口径：
 *
 * <ul>
 *   <li>{@link #UNSET}（-1）= 该档还没单独设过，回落到默认值；</li>
 *   <li>0~100 = 用户明确给的值。</li>
 * </ul>
 *
 * 两档的默认值仍沿用 m117 的表盘口径（日 0.70 / 夜 0.40），所以**升级后观感
 * 逐像素不变** —— 老用户的 `big_time_alpha` 迁移到日间档，夜间档保持未设置，
 * 读出来还是 0.40。
 *
 * <h3>数字大时间与表盘大时间</h3>
 *
 * 仍共用一个值（m125 定的）。小卡最简数字（microMode）不吃这个值：它是压缩档的
 * 辅助信息，用实色保证可读。
 */
public final class BigTimeAlpha {

    /** -1 = 该档还没单独设置，回落默认值。 */
    public static final int UNSET = -1;
    /** 兼容旧名：m125 起这个常量表示「跟随昼夜」。m335 后语义变为「该档未设置」。 */
    public static final int FOLLOW = UNSET;

    public static final int DAY_DEFAULT = 70;
    public static final int NIGHT_DEFAULT = 40;

    public static final int MIN = 0;
    public static final int MAX = 100;

    private BigTimeAlpha() { }

    /** 钳到 0~100；负数保留为 {@link #UNSET}。 */
    public static int clamp(int value) {
        if (value < 0) return UNSET;
        return value > MAX ? MAX : value;
    }

    /** 该档的默认百分比。 */
    public static int defaultFor(boolean night) {
        return night ? NIGHT_DEFAULT : DAY_DEFAULT;
    }

    /** 某档实际生效的百分比：已设置就用自己的，否则回落默认。 */
    public static int effective(int day, int night, boolean isNight) {
        int raw = isNight ? night : day;
        /*
         * 先归一再判断是否未设置。直接拿 raw 和 UNSET 比是错的：
         * -9 之类"任意负数"并不等于 -1，会被当成"已设置"，随后
         * alphaOf 算出 -0.01 这种负透明度。离线检查抓到过这一条。
         */
        int v = clamp(raw);
        return v == UNSET ? defaultFor(isNight) : v;
    }

    /**
     * 实际不透明度（0~1）。
     *
     * <p>保留旧的 (override, night) 两参形状吗？不保留 —— 旧签名表达的是
     * "一个值套两档"，正是本次要废掉的东西。所有调用点都改成
     * {@link #effective} 的三参形式，漏改会在编译期暴露，不会留隐患。
     */
    public static float alphaOf(int day, int night, boolean isNight) {
        return effective(day, night, isNight) / (float) MAX;
    }

    /** 该档在面板上显示的百分比（未设置时显示回落值）。 */
    public static int display(int value, boolean night) {
        // 同样要先归一：-9 不等于 -1，直接比会漏掉"任意负数=未设置"。
        int v = clamp(value);
        return v == UNSET ? defaultFor(night) : v;
    }

    /** 步进：从未设置出发时先落到该档默认值再加减，钳到 0~100。 */
    public static int step(int value, int delta, boolean night) {
        int base = display(value, night);
        int next = base + delta;
        if (next < MIN) return MIN;
        if (next > MAX) return MAX;
        return next;
    }
}
