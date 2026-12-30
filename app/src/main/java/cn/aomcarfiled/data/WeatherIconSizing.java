package cn.aomcarfiled.data;

/**
 * m122：天气图标尺寸口径（纯函数，离线可断言）。
 *
 * 时间卡右上角那格 {@code WeatherWidget.iconOnly} 原先写的是
 * {@code rr = side * 0.54f}，位图边长 {@code 2r = 1.08 × side} —— 每边越出方格 4%，
 * 父容器 clip 后就是用户看到的「图标裁剪」。旧注释里「0.54 正好占满方格」的算法
 * 本身就不成立：占满方格的系数只能是 0.5，要留出可见边距还得更小。
 *
 * 新口径 0.42：边长 0.84 × side，四周各留 8% 边距，既不会被裁，也不会缩成墨点。
 * 位图是 192×192 的官方单色字形，缩到 40dp 左右细节仍清楚（m113 已验证雨丝可辨）。
 */
public final class WeatherIconSizing {

    /** 半径 / 方格短边。严格小于 0.5，保证 2r < side。 */
    public static final float ICON_ONLY_RATIO = 0.42f;

    private WeatherIconSizing() { }

    /** 给定方格短边，返回图标半径；非正数返回 0（绘制层本来就跳过）。 */
    public static float iconOnlyRadius(float side) {
        return side > 0f ? side * ICON_ONLY_RATIO : 0f;
    }

    /** 诊断用：图标是否完整落在自己的方格内。 */
    public static boolean fits(float side) {
        return side > 0f && 2f * iconOnlyRadius(side) <= side;
    }
}
