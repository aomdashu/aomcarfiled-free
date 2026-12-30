package cn.aomcarfiled.data;

/**
 * 图标几何网格（m607）：按 Apple HIG 的重绘基准。
 *
 * <h3>依据</h3>
 * {@code apple-design} 技能里 `icons.md › Best practices` 的四条：
 * <ol>
 *   <li>"Create a recognizable, highly simplified design" —— 细节越少越远看得清；</li>
 *   <li>"Maintain visual consistency… consistent size, level of detail, stroke thickness,
 *       and perspective" —— 同一界面里所有图标同网格、同线宽、同视角；</li>
 *   <li>"match the weights of interface icons and adjacent text" —— 线宽与旁边文字重量匹配；</li>
 *   <li>"add padding… to achieve optical alignment" —— 非对称图标要按视觉重心微调，不能几何居中。</li>
 * </ol>
 * `sf-symbols.md › Weights and scales` 补充：符号有三个 scale（small/medium/large），
 * 相对文字 cap height 定义 —— 我们的图标是 16dp，对应 12~13sp 文字的 medium 档，
 * 所以线宽取网格 2/24（≈1.33dp @16dp），不用更粗的 2.4。
 *
 * <h3>网格</h3>
 * 统一 24×24 网格、内容区 20×20（四边各留 2 的安全区）。所有坐标都写在这套网格里，
 * 绘制端只做 {@code k = size / GRID} 的等比缩放 —— 这样"同一视觉语言"是算出来的，
 * 不是靠手调每一处 dp 值凑出来的。
 *
 * <h3>为什么单独一个纯 Java 类</h3>
 * 离线套件不许引用 android.*，几何常量放这里才能被 javac 断言（{@code tools/checks}）。
 */
public final class IconGrid {

    private IconGrid() {}

    /** 网格边长（所有图标按这个比例描述）。 */
    public static final float GRID = 24f;
    /** 内容安全区：四边各留 2，内容 20×20。 */
    public static final float SAFE = 2f;
    /** 线宽（网格单位）：2/24，配 12~13sp 文字是 medium 档。 */
    public static final float STROKE = 2f;

    // ---- WiFi（三段同心弧 + 底点）----
    /** 三段弧半径（外→内）。 */
    public static final float[] WIFI_ARC_R = {9.0f, 6.0f, 3.0f};
    /** 弧跨度：每段 96°，比 90° 略宽，端点才不显得"被切断"。 */
    public static final float WIFI_SWEEP = 96f;
    /** 弧圆心相对图标中心的纵向位置（弧挂在底部点上）。 */
    public static final float WIFI_ORIGIN_Y = 5.4f;
    public static final float WIFI_DOT_R = 1.3f;

    // ---- 蓝牙（竖线 + 两个折三角）----
    public static final float BT_HALF_W = 6f;
    public static final float BT_TOP_Y = -9f;
    public static final float BT_BOTTOM_Y = 9f;
    public static final float BT_WAIST_Y = 4.6f;

    // ---- 热点（中心点 + 左右两段辐射弧）----
    public static final float HOT_DOT_R = 1.6f;
    /** 左右两侧弧半径（近→远）。 */
    public static final float[] HOT_ARC_R = {5.2f, 8.4f};
    /** 每侧弧跨度。 */
    public static final float HOT_SWEEP = 58f;

    // ---- 音量（喇叭 + 两段声波 / 静音斜杠）----
    public static final float VOL_BOX_LEFT = -9.2f;
    public static final float VOL_BOX_RIGHT = -4.4f;
    public static final float VOL_BOX_HALF_H = 2.6f;
    public static final float VOL_CONE_X = -0.6f;
    public static final float VOL_CONE_HALF_H = 6.2f;
    public static final float[] VOL_ARC_R = {3.6f, 6.8f};
    public static final float VOL_ARC_SWEEP = 92f;
    public static final float VOL_MUTE_DX = 4.2f;
    public static final float VOL_MUTE_HALF_H = 4.4f;

    // ---- 房子（实心：屋顶 + 墙体 + 门洞挖空）----
    public static final float HOUSE_HALF_W = 8.4f;
    public static final float HOUSE_APEX_Y = -9.2f;
    public static final float HOUSE_EAVE_Y = -2.2f;
    public static final float HOUSE_BASE_Y = 9.0f;
    public static final float HOUSE_DOOR_HALF_W = 2.4f;
    public static final float HOUSE_DOOR_TOP_Y = 2.4f;

    // ---- 公文包（实心：主体 + 提手 + 中缝）----
    public static final float BAG_HALF_W = 7.6f;
    public static final float BAG_TOP_Y = -3.0f;
    public static final float BAG_BOTTOM_Y = 8.6f;
    public static final float BAG_RADIUS = 1.6f;
    public static final float BAG_HANDLE_HALF_W = 4.0f;
    public static final float BAG_HANDLE_TOP_Y = -7.4f;
    public static final float BAG_SEAM_Y = 2.2f;

    /*
     * 光学居中偏移（网格单位）：`icons.md` 要求的"视觉重心微调"。
     *
     * 四个都是很小的数（±0.4），但正是这一档差别让一排图标看起来"在一条线上"。
     * 规则：视觉重心偏上的图标往下补，偏下的往上补，左右不对称的往轻的一侧补。
     */
    public static final float OPTICAL_DY_WIFI = 0.4f;
    public static final float OPTICAL_DX_VOLUME = 0.4f;
    public static final float OPTICAL_DY_HOUSE = -0.3f;
    public static final float OPTICAL_DY_BAG = -0.3f;

    /** 绘制端用的缩放系数：网格单位 → px。 */
    public static float scale(float sizePx) {
        return sizePx / GRID;
    }

    /** 线宽 px：网格线宽等比缩放，并兜一个下限（极小图标上不消失）。 */
    public static float strokePx(float sizePx, float minPx) {
        return Math.max(minPx, STROKE * scale(sizePx));
    }
}
