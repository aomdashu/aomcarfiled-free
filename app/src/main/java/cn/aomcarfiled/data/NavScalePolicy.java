package cn.aomcarfiled.data;

/**
 * m316：导航卡内部元素的**缩放封顶**口径（纯函数，不依赖 Android，离线可断言）。
 *
 * <h3>为什么需要它</h3>
 *
 * 用户：「导航卡片上下拉伸时不能过渡放大组件元素，当前导航文字信息比歌名都大了，
 * 红绿灯也超大了，且看不到路标一行，虽然当前没有道路信息，也需要保留空行」。
 *
 * 根因：原实现里所有元素（字号 / 红绿灯圈 / 箭头）都按内容高 {@code infoH} 线性缩放，
 * 且**没有上限**。卡高从默认 96dp 拖到 168dp（navRatio 0.34→0.60），{@code infoH}
 * 涨约 76%，于是：
 *
 * <ul>
 *   <li>距离数字从约 39px 涨到近 70px，比旁边音乐卡的歌名还大；</li>
 *   <li>红绿灯圈半径按 0.40·infoH 涨到按宽上限（≈148px 直径），"超大"；</li>
 *   <li>箭头按 0.78·infoH 同步膨胀。</li>
 * </ul>
 *
 * <h3>口径：只截上限，不截下限</h3>
 *
 * <pre>
 *   effH = min(infoH, 基准高 × 1.15)
 * </pre>
 *
 * 基准高取默认导航卡（96dp，见 {@link NavigationLayoutPolicy#NAV_STD_DP}）的
 * 内容净高 ≈ 96 − 11.5 = 84.5dp（上内缩 7dp + 下内缩 4.5dp）。
 *
 * <ul>
 *   <li><b>默认档</b>：infoH ≈ 基准高 → effH = infoH，观感逐像素不变；</li>
 *   <li><b>拖高</b>：infoH > 基准×1.15 → effH 封顶，元素最多放大 15%，多出的高度
 *       变成上下留白（三行仍垂直居中）；</li>
 *   <li><b>拖矮</b>：infoH < 基准 → effH = infoH，元素照旧等比收缩，矮卡不溢出
 *       —— 这条必须保留，否则卡被压矮时文字会盖住车道条。</li>
 * </ul>
 *
 * <h3>为什么封顶倍数是 1.15 而不是 1.0</h3>
 *
 * m302 用户对<b>卡宽</b>选了「彻底不缩放」；这次用户对<b>卡高</b>选的是
 * 「允许小幅放大但封顶」。卡变大时内容跟着变大一点是自然的，只是不能无节制。
 * 1.15 是"看得出变大了，但绝不会压过旁边卡片"的量级。
 *
 * <h3>空行占位</h3>
 *
 * 路名（下一道路）没有数据时，那一行的高度仍按当前字号的行高计入块高，
 * 第三行（全程剩余）的基线也照旧把它算进去 —— 即"只留高度空白，不画任何东西"。
 * 这里不把这个语义写进本类：它属于绘制布局，见 {@code NavPanelView} 里
 * {@code roadLineH} 参与 {@code blockH} / {@code routeBase} 的地方。本类只守缩放封顶。
 */
public final class NavScalePolicy {

    /**
     * 元素相对默认高度基准的最大放大倍数。
     *
     * <h4>m397：从 1.15 收到 1.0（用户「导航卡片固定尺寸不再缩放」）</h4>
     *
     * m316 当初定 1.15 是「允许小幅放大但封顶」。但 15% 的放大在真实观感上
     * 仍是「拖一下整张卡都在动」—— 字号、箭头、圆圈三者一起颤，正是用户不想要的。
     *
     * 改成 1.0 后元素**锁死在 96dp 基准档的绝对尺寸**：无论卡被拖到 80 还是
     * 168dp，字号与圆圈大小逐像素不变。多出来的高度不再分给元素，而是变成
     * 上下留白、让整块内容继续垂直居中（绘制侧 infoCy 本来就按整卡中心算，
     * 不需要额外改动）。
     *
     * <h4>为什么保留下限而不改成完全固定的 float</h4>
     *
     * effectiveH 仍然返回 min(infoH, 基准高) —— 卡被压到 80dp 时元素要跟着缩，
     * 否则三行文字会盖住卡片边缘。用户要的是「放大时别变」，不是「压扁了也别变」。
     */
    public static final float SCALE_MAX = 1.0f;

    /**
     * 标准导航卡的内容净高（dp）：卡高（m655 起 80dp）减去上下内缩约 11.5dp。
     *
     * <p>用固定 dp 常量而不是"第一次绘制时的高度"当基准：后者会让不同设备、
     * 不同初始比例算出不同的封顶线，行为不可复现。
     */
    public static final float BASE_CONTENT_DP = NavigationLayoutPolicy.NAV_STD_DP - 11.5f;

    /** 低密度设备的密度地板，与 Ui.CAL_DENSITY 同口径（不能 import android 的 Ui）。 */
    private static final float DENSITY_FLOOR = 1.75f;

    private NavScalePolicy() {
    }

    /**
     * 元素缩放用的有效内容高。
     *
     * @param infoH   真实内容高（px）
     * @param density DisplayMetrics.density，内部过一次 1.75 地板
     * @return 封顶后的高度（px），永远 ∈ (0, infoH]
     */
    public static float effectiveH(float infoH, float density) {
        if (Float.isNaN(infoH) || Float.isInfinite(infoH) || infoH <= 0f) return 0f;
        if (Float.isNaN(density) || Float.isInfinite(density) || density < DENSITY_FLOOR) {
            density = DENSITY_FLOOR;
        }
        float basePx = BASE_CONTENT_DP * density;
        return Math.min(infoH, basePx * SCALE_MAX);
    }
}
