package cn.aomcarfiled.data;

/**
 * m124：负一屏 dock 底板透明度口径（纯函数，离线可断言；不依赖 Android）。
 *
 * 全局「组件透明度」本来就已经管着负一屏 dock 底板的颜色（GardenTone.plate），
 * 但用户要的是「长按 dock 栏就能改」，而且只改这一条底板、不动图标与文字。
 * 所以这里加一层独立覆盖：
 *
 * <ul>
 *   <li>{@link #FOLLOW}（-1）= 跟随全局组件透明度，旧用户观感逐像素不变；</li>
 *   <li>0~100 = 用户长按面板明确给的值，<b>白天也不再抬 62% 可读性地板</b> ——
 *       用户既然亲手选了 20%，就该立刻看到 20%，不能出现「调了没反应」；</li>
 *   <li>无论哪一档，都只返回底板的不透明度；文字、图标、开关仍用原来的固定亮色。</li>
 * </ul>
 */
public final class GardenDockAlpha {

    /** -1 = 跟随全局组件透明度（Prefs.widgetAlpha）。 */
    public static final int FOLLOW = -1;
    public static final int MIN = 0;
    public static final int MAX = 100;

    private GardenDockAlpha() { }

    /** 覆盖值钳到 0~100；-1 保留为 FOLLOW。 */
    public static int clampOverride(int value) {
        if (value < 0) return FOLLOW;
        return value > MAX ? MAX : value;
    }

    /** 全局值钳到 0~100（恰好等于没有覆盖时面板上显示的数）。 */
    public static int clampGlobal(int value) {
        if (value < MIN) return MIN;
        return value > MAX ? MAX : value;
    }

    /** 面板与日志显示的当前百分比：-1 时显示全局值。 */
    public static int effective(int global, int dockOverride) {
        return dockOverride >= 0 ? clampOverride(dockOverride) : clampGlobal(global);
    }

    /**
     * 底板实际使用的不透明度（0~1）。
     *
     * @param night    夜间模式（跟随全局时白天仍要有 62% 地板托住亮字）
     * @param dayFloor 白天的可读性下限，由 Ui.WALL_PLATE_MIN 传入（0.62f）
     */
    public static float plate(int global, int dockOverride, boolean night, float dayFloor) {
        if (dockOverride >= 0) return clampOverride(dockOverride) / (float) MAX;
        float a = clampGlobal(global) / (float) MAX;
        if (night) return a;
        float floor = dayFloor < 0f ? 0f : (dayFloor > 1f ? 1f : dayFloor);
        return Math.max(floor, a);
    }
}
