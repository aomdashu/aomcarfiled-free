package cn.aomcarfiled.data;

/**
 * m393：音乐卡封面边长的**唯一真源**，中卡与大卡共用一条连续曲线。
 *
 * <h3>要解决的问题（用户「音乐卡片再调整高度时，封面缩放动画需要保持连续不会弹」）</h3>
 *
 * 改之前是两套独立算法：
 *
 * <pre>
 *   中卡（112~131dp）：封面 = 行高 − 8dp        → 131dp 时 123dp
 *   大卡（≥132dp）   ：封面 = 剩余空间里再扣歌名 → 132dp 时 54dp
 * </pre>
 *
 * 132dp 跨档那一刻封面从 123dp 掉到 54dp，**跳 69dp（56%）**—— 用户看到的
 * 就是"弹"。根因是两档的封面吃着不同预算：中卡封面独占右列整行高度，
 * 大卡封面却要与歌名、进度条、控件行分同一竖列。
 *
 * <h3>做法：一条曲线，两档共用</h3>
 *
 * 封面边长只由**卡片高度**决定，档位不再参与：
 *
 * <pre>
 *   edge = clamp(行高 − 边距, MIN_EDGE_DP, MAX_EDGE_DP)
 * </pre>
 *
 * 中卡拿去当"封面列宽 + 高度"，大卡拿去当"media 块高度"（不再参与
 * 权重竞争）。同一高度下两档算出同一个数，跨档自然连续。
 *
 * <p>大卡封面不再被歌词/控件挤压 —— 这是"独立块"的含义：media 拿固定高，
 * 歌词吃剩下的。卡片太矮时先保封面（封面的让位优先级最高），歌词区先缩。
 */
public final class MediaCoverEdge {

    private MediaCoverEdge() {}

    /** 封面与卡片边缘的呼吸（dp），中卡上下各 4dp、大卡同源。 */
    public static final int PAD_DP = 8;

    /** 封面边长下限（dp）：再小就认不出封面内容，交给更矮的档位处理。 */
    public static final int MIN_EDGE_DP = 48;

    /**
     * 封面边长上限（dp）。
     *
     * <h4>m406：140dp → 64dp（用户「音乐封面最大如截图」）</h4>
     *
     * 144dp 是 m393 为「填平跨档跳变」抬上去的，只算了"别弹"，没算"多大"。
     * 实测用户给的参考图（422×270px，密度 1.75 即 241×154dp 的中卡）：
     *
     * <pre>
     *   封面 112×111 px = 64dp
     *   占卡宽 112/422 = 26.5%
     *   占卡高 111/270 = 41.1%
     * </pre>
     *
     * 而 140dp 上限在同样宽度下给出：
     *
     * <pre>
     *   200dp 卡 → 136dp 封面 → 占卡宽 62.4%（基准 26.5%，超 36%）
     *   300dp 卡 → 140dp 封面 → 占卡宽 64.2%（超 38%）
     * </pre>
     *
     * 卡片一拖高，封面就涨到盖住大半个卡面 —— 这正是用户说的"太大"。
     *
     * <h4>改成 64 之后连续吗</h4>
     *
     * 连续。曲线仍然单调：小卡 114dp 给 48dp，中卡 128dp 起给 64dp 封顶，
     * 之后恒定。跨档那 1dp 两侧都算出 64，**零跳变**，比 140 版本更稳
     * （140 版本在中卡/大卡交界还在变，反而多一层风险）。
     *
     * 小卡不封顶的那点差别也符合参考图：114dp 的 48dp 占高 42.1%，
     * 与截图的 41.1% 几乎一致。
     */
    public static final int MAX_EDGE_DP = 64;

    /**
     * 按卡片净高算封面边长（dp）。**中卡与大卡必须都调它**，否则跨档会弹。
     *
     * @param heightDp 卡片净高（dp）
     * @return 封面正方形边长（dp），已做上下限夹取
     */
    public static int edgeDp(int heightDp) {
        int want = Math.max(0, heightDp - PAD_DP);
        if (want <= 0) return 0;
        return Math.min(MAX_EDGE_DP, Math.max(MIN_EDGE_DP, want));
    }

    /**
     * <h4>m395：过渡段（132~200dp）封面淡显淡隐 —— 用「显隐」替代「缩放」</h4>
     *
     * <p>用户：「中卡变大卡，封面使用显隐过渡」。
     *
     * <p>为什么必须换手段：中卡是**左右分栏**（封面与右列各自吃满卡高），
     * 132dp 能给出 110dp 封面；大卡是**上下竖排**（封面+歌名+控件分享同一高度），
     * 同样 132dp 里封面最多 52dp（= 132 − 歌名预留38 − 控件行51，且已无余量）。
     * 跨档瞬间 110 → 52，**跳 58dp**。这不是公式错，是两个结构在争同一份高度。
     *
     * <p>m393 想靠"一条连续曲线"填平它，但那条曲线只在**同一结构内**成立。
     * 跨结构时无论怎么调斜率，竖排都拿不出分栏那么大的封面 —— 所以 m395
     * 不再徒劳地对齐尺寸，而是把**尺寸差本身藏进一次淡入淡出**：
     * 用户看到的是封面渐隐、版面重排、再渐显，而不会看到一个方块「啪」地缩小。
     *
     * <p>阈值取 200dp（= {@code LYRIC_MIN_DP}）：过渡段的终点正是歌词区出现处，
     * 在那之后封面恢复按卡高正常增长，不再有显隐。
     */
    public static final int TRANSITION_FADE_END_DP =
            cn.aomcarfiled.data.MediaShape.LYRIC_MIN_DP;

    /**
     * 过渡段封面的**绘制透明度**（0..1），用于淡显淡隐。
     *
     * <p>132dp 进档即 0（封面隐藏，让位给版面重排），到 200dp 为 1（完全显示）。
     * 中间线性 —— 拖动时封面是"浮现"而不是"长大"，跨档那一刻没有可感知的突变。
     *
     * <p>区间外返回 1（始终显示），中卡与 ≥200dp 的大卡都走这条。
     */
    public static float transitionAlpha(int heightDp) {
        /*
         * 中卡（< 132dp）恒为 1：分栏结构里封面本来就该完整显示，
         * 让它淡出会显得"卡片坏了"而不是"在过渡"。
         *
         * 跨档那 1dp（131 → 132）因此是一次**阶跃**：1 → 0。这是显隐过渡的
         * 固有代价，也是它成立的前提 —— 跨档同时发生整块版面重排（分栏转竖排），
         * 封面此刻淡出反而把重排的突兀一并盖住。若改成从中卡就开始淡出，
         * 用户在分栏状态就会看到封面莫名其妙变淡，那是更糟的观感。
         */
        if (heightDp < cn.aomcarfiled.data.MediaShape.FULL_MIN_DP) return 1f;
        if (heightDp >= TRANSITION_FADE_END_DP) return 1f;
        return (heightDp - cn.aomcarfiled.data.MediaShape.FULL_MIN_DP)
                / (float) (TRANSITION_FADE_END_DP - cn.aomcarfiled.data.MediaShape.FULL_MIN_DP);
    }

    /**
     * 中卡底部进度条行高（dp）。
     *
     * <p>与 {@code MediaCard.SEEK_ROW_DP} 同源：中卡结构是
     * {@code col(竖) = [strip(weight 1) | seek(14dp)]}，封面画在 strip 里，
     * 所以 strip 可用高 = 卡高 − 这个数。两处改一处必须同步。
     */
    public static final int SEEK_ROW_DP = 14;

    /**
     * m394：中卡封面的实际边长 —— 按 **strip 可用高**算，不是整卡高。
     *
     * <h4>为什么（用户「中卡封面被裁剪」）</h4>
     *
     * {@link #edgeDp(int)} 输入是卡片总高，但中卡封面画在 media 里，而 media
     * 填满 strip；strip 高 = 卡高 − 底部进度行。按总高算出来的正方形比 strip
     * 高一截，底部就被 {@code strip.setClipChildren(true)} 切掉：
     *
     * <pre>
     *   130dp 卡：按总高 edgeDp(130)=122dp=214px
     *            strip 实际 207px  →  底部被裁 7px
     * </pre>
     *
     * 所以中卡必须用「卡高 − SEEK_ROW_DP」再走同一条曲线。这样算出来的封面
     * 天然落在 strip 内，既不被裁，又与大卡共用同一条曲线的斜率。
     *
     * @param cardHeightDp 卡片净高（dp）
     */
    public static int rowEdgeDp(int cardHeightDp) {
        return edgeDp(Math.max(0, cardHeightDp - SEEK_ROW_DP));
    }

    /**
     * m394：把边长夹到「容器实际能给你的高度」内，一旦超出就会被裁。
     *
     * <h4>为什么必须夹（用户「中卡封面被裁剪」）</h4>
     *
     * {@link #edgeDp(int)} 按**卡片总高**算，但封面画在更小的容器里：
     *
     * <pre>
     *   中卡：media 填 strip，而 strip = 卡高 − seek(14dp)
     *         130dp 卡 → 按总高算 122dp(214px)，strip 只有 207px → 底部被裁 7px
     *   大卡：media 固定高 = min(封面+歌名预留, 卡高−控件行)
     *         132dp 卡 → 算 124dp，media 只有 90dp → 裁掉 34dp
     * </pre>
     *
     * 两个档位同一个病根：**先按总高定边长，再看容器装不装得下**。
     * 这里补一道夹取：边长不得超过容器高度，宁可小一点也不能被切。
     *
     * @param edgeDp        按卡高算出的期望边长
     * @param containerHpx  绘制容器（media 视图）的实际高度 px
     * @param densityScale  dp→px 的换算系数（Ui.cal）
     * @return 夹取后的边长 dp，保证 * densityScale <= containerHpx
     */
    public static int clampToContainer(int edgeDp, float containerHpx, float densityScale) {
        if (containerHpx <= 0f || densityScale <= 0f) return edgeDp;
        int fit = (int) Math.floor(containerHpx / densityScale);
        return Math.min(edgeDp, Math.max(0, fit));
    }

    /**
     * m403：**三档统一的封面边长入口** —— 小卡/中卡/大卡都调它。
     *
     * <h4>为什么需要这个入口（用户「封面页不统一」「拖动卡片 UI 一直在跳动」）</h4>
     *
     * m402 之后三档各用一套算法，同一个封面在不同档位的来源完全不同：
     *
     * <pre>
     *   小卡（&lt;112dp）  ：setRowCoverEdgeDp(0) → 绘制层自算 min(64dp, 可用高)
     *   中卡（112~131dp）：rowEdgeDp(卡高) = 卡高 − 22dp
     *   大卡（≥132dp）   ：卡宽 × 32%（m402 引入，与卡高完全无关）
     * </pre>
     *
     * 拖动时跨 112dp 封面跳一次、跨 132dp 再跳一次，而大卡区间里卡高怎么变
     * 封面都不动 —— 用户看到的就是「封面在跳、且和卡片比例对不上」。
     *
     * <h4>做法：只认卡高，一条曲线</h4>
     *
     * <pre>
     *   edge = clamp(卡高 − 8dp, 48dp, 112dp)   → 按 COVER_STEP_DP 量化
     * </pre>
     *
     * 三档共用，跨档零跳变。上限 112dp 是权衡：参考图封面占卡宽 32%（382px 宽
     * 的卡约 122dp），但封面再大就会在 132dp 的大卡里把歌名挤掉，112dp 是
     * 「大卡下界仍放得下歌名」的临界值。
     *
     * <h4>为什么量化到 4dp</h4>
     *
     * 拖动时卡高每像素都在变，封面跟着每帧重算会让整行文字反复重排（字宽、
     * 省略号位置都在变），观感是"抖"。量化到 4dp 后，同一档内要拖 4dp
     * 才让封面变一次，中间是稳定的；4dp 的粒度在 1.75 倍密度下约 7px，
     * 肉眼是一格一格地长，而不是抖动。
     *
     * @param cardHeightDp 卡片净高（dp）
     * @return 封面正方形边长（dp），已量化并夹取
     */
    /**
     * m403：封面边长的量化步长（dp）。
     *
     * <p>拖动时卡高每像素都在变，封面跟着每帧重算会让整行文字反复重排
     * （字宽、省略号位置都在变），观感是"抖"。量化到 4dp 后，同档内要拖
     * 4dp 才让封面变一次，中间是稳定的；4dp 在 1.75 倍密度下约 7px，
     * 肉眼是一格一格地长，而不是抖动。
     */
    public static final int COVER_STEP_DP = 4;

    /**
     * m403：三档统一后的封面边长上限 —— **全档 140dp，不分段**。
     *
     * <h4>为什么不按卡高分档</h4>
     *
     * 试过 180→112 / 240→128 / 300→144 三段上限，结果在 240dp 和 300dp
     * 各制造一次 16dp / 12dp 的跳变 —— 比原来的问题更明显。**任何分段
     * 上限都会在分段处跳**，这与"一条曲线"的初衷相悖。
     *
     * <h4>大卡装不下怎么办</h4>
     *
     * 大卡（180dp+）的封面画在 media 里，而 media 的高度由布局层按
     * `组高 = 卡高 − 歌词 − 进度 − 三键` 下发，绘制层再按视图实际高度
     * 夹一次（见 MediaWidget 的 m394 clamp）。所以 180dp 卡算出 172dp
     * 的封面，会被自动夹到 strip 装得下的尺寸，**不会溢出**。
     *
     * 也就是说：曲线负责"想要的尺寸"，布局负责"能给的尺寸"。
     * 两件事分开，曲线才能保持连续。
     */
    public static final int MAX_UNIFIED_EDGE_DP_HARD = MAX_EDGE_DP;

    public static int unifiedEdgeDp(int cardHeightDp) {
        int raw = edgeDp(cardHeightDp);
        // 量化：向下取到 COVER_STEP_DP 的整数倍
        int q = (raw / COVER_STEP_DP) * COVER_STEP_DP;
        return Math.max(MIN_EDGE_DP, Math.min(MAX_UNIFIED_EDGE_DP_HARD, q));
    }

    /**
     * m403：大卡结构固定占用的纵向预算（dp）= 进度 14 + 三键 42。
     *
     * <p>大卡的封面只能拿到 `卡高 − 歌词 − 这两项`，中卡/小卡却能用满卡高。
     * 这个差就是跨档跳变的根源 —— 见 {@link #tierEdgeDp}。
     */
    public static final int FULL_FIXED_OVERHEAD_DP = 14 + 42;

    /**
     * m403：**能跨档连续的封面边长** —— 中卡/小卡/大卡都调它，不要直接调
     * {@link #unifiedEdgeDp}。
     *
     * <h4>为什么中卡要"预先收小"</h4>
     *
     * 大卡是堆叠结构，封面只能拿 `卡高 − 歌词 − 进度 − 三键`；中卡是并排，
     * 能吃满卡高。若两边都用卡高当输入，跨大卡门槛那一刻必然掉一大截：
     *
     * <pre>
     *   178dp 中卡：封面 140dp（= 178−8，撞上限）
     *   186dp 大卡：strip 只有 130dp → 封面 120dp     掉 20dp
     * </pre>
     *
     * 用户看到的就是「拖动时封面一直在跳」。m395 曾用淡入淡出盖住这个差，
     * 但那是掩盖 —— 本次要求"封面统一"，就必须让**两侧算出同一个数**。
     *
     * <h4>做法：中卡也按"大卡能拿到的预算"算</h4>
     *
     * 中卡的曲线输入改成 `卡高 − FULL_FIXED_OVERHEAD_DP`，即假装自己也要
     * 交出进度与三键的高度。于是：
     *
     * <pre>
     *   178dp 中卡：输入 178−56=122 → 封面 112dp
     *   186dp 大卡：输入 130       → 封面 120dp     差 8dp（量化一格，可接受）
     * </pre>
     *
     * 跨档差从 20dp 压到 8dp（一格量化），肉眼是"继续长"而不是"跳"。
     *
     * <h4>代价</h4>
     *
     * 中卡封面比原来小一圈（140 → 112dp）。这是几何必然：只要大卡是堆叠、
     * 中卡是并排，两边想连续就只能让并排那边让步。
     *
     * @param cardHeightDp 卡片净高（dp）
     * @param hasOverhead  该档是否已有"进度+三键"占用纵向空间。
     *                     大卡传 true（它本来就扣过了，不要再扣一次）；
     *                     中卡/小卡传 false（扣掉预留，与未来大卡对齐）。
     */
    public static int tierEdgeDp(int cardHeightDp, boolean hasOverhead) {
        /*
         * m408（用户「大卡封面不再变大」）：封面尺寸与卡高**解耦**，恒为上限。
         *
         * 在此之前曲线是 clamp(卡高 − 扣减, 48, 64) —— 卡越高封面越大，直到
         * 撞 64dp 上限。用户这次明确「继续拉高变成大卡…大卡封面不再变大」，
         * 即封面在小→大的**跨档瞬间**就要到最终大小，之后全程不动。
         *
         * 于是直接返回统一上限；保留参数签名是为了既有调用点与断言不必改。
         * 小卡（<140dp）仍要变小，那由 separateMiniEdgeDp 处理 —— 小卡封面
         * 必须塞进"卡高 − 三键"的高度里，不能也吃 64dp 上限。
         */
        if (hasOverhead) return MAX_UNIFIED_EDGE_DP_HARD;
        return unifiedEdgeDp(
                Math.max(0, cardHeightDp - FULL_FIXED_OVERHEAD_DP));
    }

    /**
     * m408：小卡封面边长 —— 吃「卡高 − 三键 42dp」这条预算。
     *
     * <p>小卡结构是 `[封面 | 三键]` 单行，封面与三键**同高**，所以封面
     * 边长 = 卡高 − 上下呼吸，而不是恒定 64dp —— 114dp 的卡里 64dp 封面
     * 加 42dp 三键就竖着放不下了（它们并排，高度取二者较大值，64 &gt; 42 可行，
     * 但要留呼吸）。
     *
     * <p>下限 40dp：再小就认不出封面内容，交给更矮档处理（整卡收起）。
     */
    public static int miniEdgeDp(int cardHeightDp) {
        int room = cardHeightDp - PAD_DP;          // 上下各 4dp 呼吸
        return Math.max(40, Math.min(MAX_EDGE_DP, room));
    }

    /**
     * m403：中卡/小卡口径的便捷版 —— 等价于 {@code tierEdgeDp(h, false)}。
     *
     * <p>断言的期望值用它，避免每处都写两个参数。大卡不能用这个
     * （大卡要传 strip 高 + hasOverhead=true）。
     */
    public static int tierEdgeDp2(int cardHeightDp) {
        return tierEdgeDp(cardHeightDp, false);
    }

    /**
     * 中卡是否还够宽放下"封面 + 右列"。
     *
     * <p>封面边长现在跟高度走，高卡的中卡封面可能宽到把右列挤没（三键排不下）。
     * 卡宽不足时压封面、保右列 —— 三键是用户控制播放的唯一入口，封面只是观感。
     */
    public static int fitWidth(int cardWidthDp, int edgeDp) {
        int room = cardWidthDp - MediaRowCover.COL_GAP_DP - MediaRowCover.MIN_RIGHT_COL_DP;
        if (room <= 0) return MIN_EDGE_DP;
        return Math.max(MIN_EDGE_DP, Math.min(edgeDp, room));
    }
}
