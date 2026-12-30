package cn.aomcarfiled.data;

/**
 * 导航卡内容区几何（纯函数，离线可断言；不依赖 Android）。
 *
 * <h3>m300：从「两行两带」收敛成「单行三列」</h3>
 *
 * 用户：「删除导航卡片箭头下的胶囊地点和分隔线，将红路灯下的距离提示移动到
 * 路标文本下排成三段式，左边大箭头，适当放大红绿灯」。
 *
 * 版式因此变成一列一行三块：
 *
 * <pre>
 *   [ 转向箭头 ]   [ 39米 锡拉胡同 ]   [ 红绿灯读秒圈 ]
 *                  [ 2.5公里       ]
 * </pre>
 *
 * 分隔线没了、当前道路胶囊没了，所以这个类**不再需要分段**：整张卡只有一个
 * 内容区，由 {@code topPad} 与 {@code bottom} 两条线夹出来。三大块的横向分配
 * 在 {@code NavPanelView} 里按宽度算，不需要在这里建模。
 *
 * <h3>为什么把 head/mid 那套比例整个删掉</h3>
 *
 * m299 刚把下段删掉、用 0.653 的比例把高度还给上中两段。m300 又把中段也删了 ——
 * 于是「段间比例」这个概念本身失去对象。留着 HEAD_SHARE 只会让下一个人以为
 * 还有个切分点在起作用。
 *
 * 保留的历史结论：**卡片高度决定字号与圆圈大小**，这一条没变，所以
 * {@code topPad} / 底内缩的口径原样留着（它们是 m123 实测过的贴边值）。
 */
public final class NavCardBands {

    /** 内容底部内缩：取 dp 与卡高比例两者较大，避免小卡贴边。 */
    public static final float BOTTOM_INSET_DP = 5f;
    public static final float BOTTOM_INSET_RATIO = 0.042f;
    /** 上段顶部内缩（与 Ui.dpf(c, 7f) 同口径）。 */
    public static final float TOP_PAD_DP = 7f;
    /** Ui.CAL_DENSITY：低密度真机按校准密度排版，这里不能 import android 的 Ui。 */
    private static final float DENSITY_FLOOR = 1.75f;

    /**
     * 复用实例，绘制帧零分配。
     *
     * 只剩两条线：{@code topPad} 顶内缩、{@code bottom} 内容底线。单行三列没有
     * 中间分隔，所以不需要 headBottom，也没有「哪一段被隐藏」这种状态。
     */
    public static final class Result {
        public float topPad, bottom;

        private void clear() {
            topPad = bottom = 0f;
        }
    }

    /**
     * @param h        卡片像素高
     * @param density  DisplayMetrics.density，内部再过一次 1.75 地板
     *
     * 参数里没有 compact 了：单行三列下「紧凑档」不再改变分段结构，它只让卡片
     * 本身变矮（{@code NavigationLayoutPolicy.NAV_COMPACT_DP}），而矮下来的效果
     * 已经由 h 自动带动所有字号与圆圈缩放。
     */
    public static Result compute(float h, float density, Result out) {
        if (out == null) out = new Result();
        out.clear();
        if (Float.isNaN(h) || Float.isInfinite(h) || h <= 0f) return out;
        if (Float.isNaN(density) || Float.isInfinite(density) || density < DENSITY_FLOOR) {
            density = DENSITY_FLOOR;
        }
        out.topPad = Math.max(TOP_PAD_DP * density, h * 0.052f);
        float inset = Math.max(BOTTOM_INSET_DP * density, h * BOTTOM_INSET_RATIO);
        out.bottom = Math.max(out.topPad, h - inset);
        return out;
    }

    private NavCardBands() { }
}
