package cn.aomcarfiled.data;

/**
 * m424：小白条（拖动缝把手）的**长度/粗细**计算，纯算术、不碰 Android。
 *
 * <h4>为什么单独成类</h4>
 *
 * 这段逻辑连着踩了两次同类的坑，却一直埋在 {@code SlotGrid.onDraw} 里，
 * 进不了 tools/checks 的离线断言（那里是纯 javac，new Rect 就抛 Stub!）：
 *
 * <ol>
 *   <li>m415：长度写死 29dp，缝只有 4dp 时两头各溢出 12.5dp 压进卡片；</li>
 *   <li>m423：为修"越界"把缝高当成长度上限，横向条子的长度被压到 5px，
 *       用户看到的是「小白条变成一个点」。</li>
 * </ol>
 *
 * 两次都是"长度"与"粗细"两维混用。把规则抽到这里，用断言把两维的
 * 职责钉死，就不会再有第三次。
 *
 * <h4>两维的职责</h4>
 *
 * <pre>
 *   长度 glen —— 条子**长边**：只想"别压到卡片上"，故受「到两侧卡片的距离」约束
 *   粗细 gthk —— 条子**短边**：只想"别胖出缝外"，故受「缝的窄边长度」约束
 * </pre>
 *
 * 横缝是"矮而宽"（高 4dp、宽一列）：长度取横向、粗细取竖向；
 * 竖缝反之。**绝不能拿缝的窄边去限制长边** —— 那正是 m423 的病。
 */
public final class GripSizing {

    private GripSizing() {}

    /** 条子最短可见长度：再短就细成一点，用户看不到有东西可拖。 */
    public static final float MIN_LEN_DP = 6f;

    /**
     * m425：把手长度占「可用长度」的比例。
     *
     * <h4>为什么不再用固定 dp</h4>
     *
     * 原来写死 29dp（导航条 40dp）。在 410px 宽的列里 29dp = 51px，
     * 只占 12% —— 用户看到的就是「小白点好短」。固定 dp 的问题在于：
     * 同一套 UI 在不同宽度的列里观感完全不同，宽列显得像根线头。
     *
     * 改成按比例后，把手始终是列宽的三成左右，任何列宽下观感一致。
     * 30% 是 iOS/Android 常见拖拽把手的视觉比例（约 1/3）。
     */
    public static final float LEN_RATIO = 0.30f;

    /** 把手长度的上下限（dp）：太短抓不住，太长像条分割线。 */
    public static final float LEN_MIN_DP = 28f;
    public static final float LEN_MAX_DP = 56f;

    /**
     * 条子长度（长边，px）。
     *
     * @param want      期望长度（px）：普通 29dp / 导航条 40dp
     * @param freeLen   到两侧卡片的可用空隙（px），{@code Float.MAX_VALUE} 表示无约束
     * @param breathPx  两端各留的视觉呼吸（px）
     */
    /**
     * m425：按「可用长度」按比例算出把手长度。
     *
     * <p>可用长度足够时取 {@link #LEN_RATIO} 的比例并以 {@link #LEN_MIN_DP}/
     * {@link #LEN_MAX_DP} 夹住；可用长度不足时退回「空隙以内」。
     *
     * @param freeLen 到两侧卡片的可用空隙（px），{@code Float.MAX_VALUE} 表示无约束
     * @param density 屏幕密度（1dp = density px）
     * @param breathPx 两端各留的视觉呼吸（px）
     */
    public static float lengthByRatio(float freeLen, float density, float breathPx) {
        float minPx = LEN_MIN_DP * density;
        float maxPx = LEN_MAX_DP * density;
        float v;
        if (freeLen == Float.MAX_VALUE) {
            v = maxPx;
        } else {
            // 按「可用空隙」的三成算，再夹到上下限
            v = Math.min(maxPx, Math.max(minPx, freeLen * LEN_RATIO));
            // 但不能超出可用空隙
            v = Math.min(v, freeLen - breathPx);
        }
        return Math.max(Math.max(1f, breathPx * 3f), v);
    }

    public static float length(float want, float freeLen, float breathPx) {
        float v = want;
        if (freeLen != Float.MAX_VALUE) v = Math.min(v, freeLen - breathPx);
        float min = Math.max(1f, breathPx * 3f);
        return Math.max(min, v);
    }

    /**
     * 条子粗细（短边，px）。
     *
     * @param wantThk    期望粗细（px），通常 3dp
     * @param seamThk    缝的窄边长度（px）：横缝给高、竖缝给宽
     * @param breathPx   与缝边留的呼吸（px）
     */
    public static float thickness(float wantThk, float seamThk, float breathPx) {
        float v = Math.min(wantThk, seamThk - breathPx);
        return Math.max(1f, v);
    }
}
