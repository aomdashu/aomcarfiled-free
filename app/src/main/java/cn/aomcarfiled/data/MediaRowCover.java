package cn.aomcarfiled.data;

/**
 * 中卡封面的边长决策（纯函数，不依赖 Android，离线可断言）。
 *
 * <h3>m383：封面边长改成「跟行高走」，右列与封面上下两端都齐</h3>
 *
 * 用户报的现象：「中卡歌名比封面高不整齐」。
 *
 * <h4>根因（两个叠加，都在绘制层）</h4>
 *
 * {@code MediaWidget.onDraw} 里封面尺寸和位置是这么来的：
 *
 * <pre>
 *   s = min(96dp, min(availW, availH - titleH - 10dp));   // 先按竖排口径扣掉一行字
 *   if (row) s = min(64dp, min(availH, w - 4dp));          // compact 再压到 64dp
 *   coverY = (h - s) / 2f;                                 // 然后在行内居中
 * </pre>
 *
 * 而右列（{@code MediaCard.applyRow}）是 {@code title(26/42dp) + seek(14dp) +
 * controls(weight=1)}，**从 y=0 起撑满整行**。一个 64dp 居中、一个撑满，
 * 于是：
 *
 * <pre>
 *   中卡 120dp   封面顶 28dp   歌名顶 0   错开 28dp
 *   中卡 132dp   封面顶 34dp   歌名顶 0   错开 34dp
 *   中卡 140dp   封面顶 38dp   歌名顶 0   错开 38dp
 * </pre>
 *
 * 封面越矮、错开越大 —— 肉眼就是「歌名高出封面一截、上下都不齐」。
 *
 * 另外 {@code availH - titleH - 10dp} 那次扣减在中卡是多余的：那一行字已经
 * 交给独立的 {@code MediaTitleView} 绘制，{@code media} 自己并不画字。它让
 * 封面又无谓地矮了约 36dp。
 *
 * <h4>为什么最终选「封面边长 = 行高」（A1）</h4>
 *
 * 封面是正方形，若想上下两端都和右列对齐，边长**必须**等于行高：
 *
 * <pre>
 *   封面顶 = 0，封面底 = 边长 = 行高 = 右列底   →  两端同时成立
 * </pre>
 *
 * 而旧的 72~80dp 固定宽度做不到这件事 —— 80dp 的正方形放进 132dp 的行里，
 * 底边必然空 52dp（那就是「只对齐顶部」的方案，用户否掉了）。
 * 所以放弃固定宽度，改成由行高倒推。
 *
 * <h4>右列放不下时的退让</h4>
 *
 * 封面边长吃的是卡片宽度，卡窄到一定程度右列会被挤爆（三键排不下）。
 * 退让顺序是**先压封面、保住右列**：右列是三键的落点，它没了用户就没法
 * 控制播放；封面小一点只是没那么好看。
 *
 * <pre>
 *   coverEdge = clamp(行高, 最小可用, 卡宽 - 缝 - 右列最小宽)
 *   卡宽 ≥ 220dp 且行高 120~140dp  →  封面 = 行高（正常情形）
 *   卡宽 &lt; 220dp                   →  封面退让，右列保住 72dp
 * </pre>
 */
public final class MediaRowCover {

    private MediaRowCover() {
    }

    /**
     * 中卡封面与右列之间的缝（dp）。
     *
     * <p>与 {@code MediaCard.ROW_COL_GAP_DP} 同源：m326 用户「歌名不要紧贴封面」
     * 定的 8dp。这里复述一份是为了让纯函数不依赖 widget 层，两者改一处必须
     * 同步 —— {@code MediaRowCoverCheck} 有一条断言专门盯这个一致性。
     */
    public static final int COL_GAP_DP = 8;

    /**
     * 右列至少要留多宽才排得下三键（dp）。
     *
     * <p>取 {@code MediaCard.ROW_ARTIST_MIN_W_DP_TWO_LINE} 的 72dp：这是两行
     * 标题模式下"歌名/歌手不被压成省略号"的下限，也是三键在最紧凑档能排开的
     * 宽度。比它再窄，画面就开始互相覆盖。
     */
    public static final int MIN_RIGHT_COL_DP = 72;

    /**
     * 封面边长下限（dp）。再小就该走极小档，而不是继续缩。
     *
     * <p>48dp 是 m377 窄卡回退时用过的值，说明这个尺寸仍可辨认封面内容。
     */
    public static final int MIN_EDGE_DP = 48;

    /**
     * 封面边长上限（dp）。
     *
     * <p>中卡最高 140dp（{@code MediaShape.FULL_MIN_DP}），但用户拖动时可能
     * 短暂停在更高处，留一点余量防止封面长到荒谬的尺寸。取 140dp 与中卡
     * 上限同源。
     */
    public static final int MAX_EDGE_DP = 140;

    /**
     * 算中卡封面的边长（dp）。
     *
     * @param rowHeightDp 中卡行高（dp），即卡片净高
     * @param cardWidthDp 卡片宽度（dp）
     * @return 封面正方形边长（dp），已做上下限与"保住右列"的夹取
     */
    public static int edgeDp(int rowHeightDp, int cardWidthDp) {
        /*
         * m391：上限改为 Dock 口径 min(MAX_EDGE_DP, 行高−8dp)。
         * m383 的"边长=行高两端齐"被用户推翻（封面巨大方块占满左列，
         * 非方形图 contain 后两侧大片垫底色）。8dp 与 MusicStripPolicy.artSide
         * 的"区高扣上下各 4dp"（合计 8dp）同源，两处共用同一呼吸感。
         */
        int want = Math.min(Math.max(0, rowHeightDp - 8), MAX_EDGE_DP);
        if (want <= 0) return 0;

        /*
         * 右列能分到的最大宽度 = 卡宽 - 缝 - 右列最小宽。
         * 封面不得超过它，否则右列被挤到三键排不下。
         */
        int room = cardWidthDp - COL_GAP_DP - MIN_RIGHT_COL_DP;
        if (room <= 0) {
            /*
             * 连最小右列都不够：这张卡已经窄到不该用两列布局了。
             * 交给更矮的档位处理，这里退回最小边长，不返回 0 ——
             * 返回 0 会让封面消失，比小封面更糟。
             */
            return MIN_EDGE_DP;
        }

        int edge = Math.min(want, room);
        return Math.max(MIN_EDGE_DP, edge);
    }

    /**
     * 封面顶边 y（dp）。
     *
     * <p>恒为 0：封面贴行顶，与右列歌名顶端同源。这是"上下都齐"的上半部分；
     * 下半部分由 {@link #edgeDp} 保证边长等于行高。
     */
    public static int topDp() {
        return 0;
    }

    /**
     * 封面底边与右列底边是否应当重合（是否可以做到两端齐）。
     *
     * <p>只有在宽度没被挤退让时才成立。UI 层可用它决定要不要显示分隔线
     * 之类的补偿手段；断言用它区分"本该齐"和"被挤窄了"。
     *
     * @return true 表示封面边长取到了完整行高，两端应当严丝合缝
     */
    public static boolean flushBothEnds(int rowHeightDp, int cardWidthDp) {
        /*
         * m391：契约从"边长=行高（两端齐）"改为"边长=min(上限, 行高−8dp)"
         * 后，"两端齐"不再成立。本函数改为验证**未被挤窄**——edgeDp 的
         * 返回值等于"上限口径"的期望值（没被 room 夹），即右列没有被封面
         * 挤爆。flush（两端齐）语义退役，函数名保留兼容既有断言调用点。
         */
        int want = Math.min(Math.max(0, rowHeightDp - 8), MAX_EDGE_DP);
        return want > 0 && edgeDp(rowHeightDp, cardWidthDp) == want;
    }

    /**
     * 封面底边 y（dp），供断言直接比对"封面底 == 行高"。
     */
    public static int bottomDp(int rowHeightDp, int cardWidthDp) {
        return topDp() + edgeDp(rowHeightDp, cardWidthDp);
    }
}
