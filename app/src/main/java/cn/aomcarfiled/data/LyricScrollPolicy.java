package cn.aomcarfiled.data;

/**
 * m594：逐行滚动歌词的纯口径（对齐嘟嘟 MusicLrcView）。
 *
 * <h3>参考件实测（com.dudu.autoui…minimalism.item.music.MusicLrcView）</h3>
 *
 * 嘟嘟的歌词不是"当前句放大 + 前后弱化"的三行块，而是一条**竖列歌词流**：
 *
 * <pre>
 *   相邻两句中心距 = (上一句高 + 本句高) / 2 + 行缝
 *   当前句  → 只换颜色（同字号）          dims: fr = 16sp
 *   普通句  → 常态色                       colors: 日 #7D333333 / 夜 #7DFFFFFF
 *   每句折行 → 最多 2 行                   attr 8 默认 2
 *   切句滚动 → 线性补间 500ms              integer j = 500
 * </pre>
 *
 * 唯一不照抄的是**行缝**：嘟嘟 dimen fp = 16dp，但它的卡比我们高得多；我们的歌词区
 * 约 120px，16dp 会只剩两行可见。这里按"一屏三行"反算，保住"歌词流"的观感。
 *
 * <p>本类只放常量与纯算术，绘制在 LyricWidget（不参与离线编译）。
 */
public final class LyricScrollPolicy {

    private LyricScrollPolicy() {}

    /**
     * m595：歌词自己的重绘心跳（ms）。
     *
     * <p>旧路径靠 {@code onTick}（每秒一次）驱动 —— 换句最多晚 1s，正是用户报的
     * "比歌慢 1s"。200ms 与逐帧无关（不触发整帧重绘，只 invalidate 歌词这一块），
     * 1280×720 上这块的绘制成本约 3~4 行文字，2G 红线内。
     */
    public static final long TICK_MS = 200L;

    /** 切句滚动时长（嘟嘟 integer j = 500，LinearInterpolator）。 */
    public static final long SCROLL_MS = 500L;

    /** m736：普通句相对当前句的透明度（0.49→0.58，抬高日间反光可读性）。 */
    public static final float NORMAL_ALPHA = 0.58f;

    /** 歌词区目标可见行数 —— 行缝由它反算。 */
    public static final int VISIBLE_ROWS = 3;

    /** 行缝下限（dp）：再小两行会黏在一起。 */
    public static final float GAP_MIN_DP = 4f;
    /** m752/m759：行缝上限（dp），大歌词卡保持紧凑阅读节奏（16dp）。 */
    public static final float GAP_MAX_DP = 16f;

    /**
     * 行缝（dp）：让「三行歌词」正好铺满可用高度。
     *
     * <pre>
     *   3 行时整列高 ≈ 1.5×行高 + 1.5×行高 + 2×gap = 3×行高 − 行高/2 + 2gap
     *   取 gap = (availH / VISIBLE_ROWS − 行高)  （不足则用下限）
     * </pre>
     *
     * @param availHpx 歌词可用高度（px）
     * @param lineHpx  单行字高（px，= 字号 × LyricLayoutPolicy.LINE_RATIO）
     * @param dpPx     1dp 对应多少 px
     */
    public static float gapDp(float availHpx, float lineHpx, float dpPx) {
        return gapDp(availHpx, lineHpx, dpPx, VISIBLE_ROWS);
    }

    /**
     * m599（用户「负一屏歌词太少，改回去」）：按**宿主自己的可见行数**反算行缝。
     *
     * <p>桌面歌词卡只有 ~120px，3 行最合适；负一屏那块有 366px 高，按 3 行反算出来的
     * 行缝将近 22dp，一屏只剩 3 句 —— 改版前它是"上一句 + 当前句 + 后 3 句"共 5 行，
     * 现在明显变少。行缝是"铺满这块高度"的结果，可见行数就该跟着宿主走，而不是全局一个常量。
     */
    public static float gapDp(float availHpx, float lineHpx, float dpPx, int rows) {
        if (dpPx <= 0f) return GAP_MIN_DP;
        float per = availHpx / Math.max(1, rows) - lineHpx;
        return Math.min(GAP_MAX_DP, Math.max(GAP_MIN_DP, per / dpPx));
    }

    /** 负一屏的可见行数（改版前是 5 行：上一句 + 当前句 + 后 3 句）。 */
    public static final int GARDEN_ROWS = 5;

    /**
     * m700（用户「音乐卡歌词优化」B）：当前句相对上下文句的放大倍数。
     *
     * <p>为什么是 8%：嘟嘟是「同字号只换色」，远看要靠颜色猜"唱到哪"；放大太多会
     * 让整列行距在切句瞬间跳一下。8% 在 18sp 上只有 1.4sp（≈2px @密度1），
     * 字号差一眼可见，句距变化却不到半个像素级的抖动。
     */
    public static final float CURRENT_SCALE = 1.08f;

    /**
     * m700（C）：视口上下边缘的渐隐高度（dp）。
     *
     * <p>整句完整进出（m656）会带来"半行突然出现/消失"的跳变，10dp 的渐变把这
     * 一跳变成淡入淡出。取值不超过一行高的 40%，再高会吃掉可见行。
     */
    public static final float FADE_DP = 10f;

    /**
     * m700（A）：一句歌词折行后超过视口高时，字号要缩到多少。
     *
     * <p>返回的是**字号倍数**（1 = 不用缩）。旧行为（m656）是整块不画，于是遇到
     * 一句折五行以上的长英文/说唱，整块歌词区会突然空白 —— 看着像"没词了"。
     * 先缩字号把整句塞进视口，缩到最小字号仍放不下才放弃绘制。
     *
     * @param rowHpx   正常字号下这句折行后的高度（px）
     * @param availHpx 视口高度（px）
     * @param spPx     1sp 对应多少 px（密度）
     * @param wantSp   正常字号（sp）
     * @param minSp    允许缩到的最小字号（sp，见 LyricLayoutPolicy.MIN_TEXT_SP）
     */
    public static float shrinkScale(float rowHpx, float availHpx, float spPx,
                                    int wantSp, int minSp) {
        if (rowHpx <= 0f || availHpx <= 0f || spPx <= 0f || wantSp <= 0) return 1f;
        if (rowHpx <= availHpx) return 1f;
        float k = availHpx / rowHpx;
        float floorK = Math.max(1, minSp) * spPx / (wantSp * spPx);
        return Math.max(k, floorK);
    }

    /** 相邻两句的中心距（px）。 */
    public static float pitch(float prevH, float curH, float gapPx) {
        return (prevH + curH) / 2f + gapPx;
    }

    /** 让某一句的中心落在视图中心所需的滚动位移。 */
    public static float targetScroll(float viewH, float rowCenterY) {
        return viewH / 2f - rowCenterY;
    }
}
