package cn.aomcarfiled.data;

/**
 * 音乐控件行的**内部竖直几何**（m352，纯函数，不依赖 Android，离线可断言）。
 *
 * <h3>为什么要有这个类</h3>
 *
 * 用户「把音乐进度条移动到三键控件上方，并优化内部间隔，使视觉上更均匀紧凑」。
 * 这套几何原来只有一条派生值 {@code progPad = PROG_DP + 4 = 7dp}，同时决定
 * 轨道位置与键区高度 —— 三处间距互相牵连，调一处必然带偏另一处。
 *
 * 拆成四段独立常量后，几何逻辑本身是纯算术（加减乘），没有理由留在
 * {@code MediaControls.onDraw} 里。抽出来之后：
 *
 * <ol>
 *   <li>「进度条是否在三键上方」可以离线断言，不必装机截图；</li>
 *   <li>「上下留白是否对称」「轨道到键的缝是否够宽」也能量化；</li>
 *   <li>将来若做"进度条可上可下"，镜像逻辑有唯一落脚点。</li>
 * </ol>
 *
 * <h3>控件行的四段（自上而下）</h3>
 *
 * <pre>
 *   ┌──────────────────────────┐  行顶
 *   │  topGap        4dp       │
 *   │  ── 轨道 3dp ──          │  轨道中心 = 4 + 1.5 = 5.5dp
 *   │  toKeyGap      6dp       │  含轨道半厚，净视觉缝约 4.5dp
 *   │  键区 35dp               │  键心 = 13 + 17.5 = 30.5dp
 *   │  bottomGap     3dp       │  键底→键区底 1.4dp（键区内居中余量）
 *   └──────────────────────────┘  行底（共 51dp）
 * </pre>
 *
 * <h3>取值依据</h3>
 *
 * <table border="1">
 *   <tr><th>段</th><th>值</th><th>依据</th></tr>
 *   <tr><td>topGap</td><td>4dp</td>
 *       <td>与**实际**下留白（3 + 1.4 = 4.4dp）接近。不能取 3 与 BOTTOM 相等 ——
 *           那样上 3、下 4.4，视觉上进度条会显得贴顶</td></tr>
 *   <tr><td>轨道</td><td>3dp</td>
 *       <td>沿用既有厚度，不动（用户只要求挪位置与调间距）</td></tr>
 *   <tr><td>toKeyGap</td><td>6dp</td>
 *       <td>比上下留白宽。3dp 细线紧贴 32dp 实心圆时等宽间距看着是粘住，
 *           多给呼吸才分得开；含半厚 1.5dp → 净缝约 4.5dp</td></tr>
 *   <tr><td>键区</td><td>35dp</td>
 *       <td><b>硬约束</b>：与旧口径相同，保证按钮半径 16.1dp 不变</td></tr>
 * </table>
 *
 * <h3>为什么控件行是 51dp</h3>
 *
 * 用户要求**保住按钮尺寸**，即 keyArea 必须维持 35dp。新间距占
 * {@code 4 + 3 + 6 + 3 = 16dp}，所以行高 = 35 + 16 = 51dp。
 *
 * <pre>
 *   旧：42dp = progPad 7 + keyArea 35           （进度条贴行底，距边 2.5dp）
 *   新：51dp = progPad 13 + keyArea 35 + 底留 3 （进度条在顶部，上下留白对称）
 * </pre>
 *
 * 多出的 9dp 全部用于"进度条从底部移到顶部且两端都留白"这件事本身 ——
 * 旧布局的轨道是贴着行底画的，根本不需要上留白。**这不是为了好看加高**，
 * 而是位置改变带来的必然成本。
 */
public final class MediaControlsGeometry {

    /**
     * 轨道上沿到控件行顶。
     *
     * <p>取 4dp：按钮直径 2r = 32.2dp，而键区 35dp 由 centerY 居中，键底距
     * 键区底 1.4dp → 下留白实际是 {@code BOTTOM_GAP_DP + 1.4 = 4.4dp}。
     * 上留白取 4dp 与之几乎相等（差 0.4dp，肉眼不可辨），上下才对称。
     *
     * <p>若按"上下两个常量相等"来取（都取 3），上留白 3、下留白 4.4，
     * 差 1.4dp 会让进度条看起来贴顶 —— **常量相等 ≠ 视觉相等**，
     * 因为键区里还有一段居中余量。
     */
    public static final int TOP_GAP_DP = 4;
    /** 键底到键区底的距离（行底 = 键区底）。 */
    public static final int BOTTOM_GAP_DP = 3;
    /** 轨道厚度（沿用既有值）。 */
    public static final int PROG_DP = 3;
    /**
     * 轨道下沿到键区顶（含轨道半厚）。
     *
     * <p>比上下留白宽（6 vs 3）：一条 3dp 细线紧贴 32dp 实心圆按钮时，
     * 等宽间距看起来是"粘在一起"；多给一倍呼吸才分得开。
     */
    public static final int TO_KEY_GAP_DP = 6;
    /**
     * 三键控件行总高。
     *
     * <h4>为什么是 51 而不是 42</h4>
     *
     * 硬约束：用户要求**保住按钮尺寸**，即 {@code keyArea} 必须维持原来的 35dp
     * （半径 35×0.46 = 16.1dp 不变）。而新间距占
     * {@code 4 + 3 + 6 + 3 = 16dp}，所以行高 = 35 + 16 = <b>51dp</b>。
     *
     * <pre>
     *   旧：42dp = progPad 7 + keyArea 35           （进度条贴行底，距边 2.5dp）
     *   新：51dp = progPad 13 + keyArea 35 + 底留 3 （进度条在顶部，上下留白对称）
     * </pre>
     *
     * 多出的 9dp 全部用于"进度条从底部移到顶部且两端都留白"这件事本身 ——
     * 旧布局的轨道是贴着行底画的，根本不需要上留白。
     */
    public static final int ROW_DP = 51;

    private MediaControlsGeometry() {
    }

    /** 进度条区总高 = 上留白 + 轨道 + 到键的缝。 */
    public static float progPadPx(float density) {
        return (TOP_GAP_DP + PROG_DP + TO_KEY_GAP_DP) * density;
    }

    /** 键区高 = 行高 - 进度区 - 底留白。 */
    public static float keyAreaPx(float rowH, float density) {
        return Math.max(1f, rowH - progPadPx(density) - BOTTOM_GAP_DP * density);
    }

    /** 轨道中心 y = 上留白 + 半个轨道厚。 */
    public static float trackYPx(float density) {
        return TOP_GAP_DP * density + PROG_DP * density / 2f;
    }

    /** 三键圆心 y = 进度区高 + 键区高的一半。 */
    public static float centerYPx(float rowH, float density) {
        return progPadPx(density) + keyAreaPx(rowH, density) / 2f;
    }

    /** 键的绘制半径（与 MediaControls.keyRadius 同公式）。 */
    public static float keyRadiusPx(float rowH, float density) {
        return Math.min(20f * density, keyAreaPx(rowH, density) * 0.46f);
    }
}
