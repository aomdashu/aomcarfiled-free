package cn.aomcarfiled.data;

/**
 * m375：歌词模式的**底部三段版式口径**（纯函数/常量，不依赖 Android，离线可断言）。
 *
 * <h3>用户的设计稿（2026-12-03）</h3>
 *
 * <pre>
 *   ┌──────────────────────────┐
 *   │        lyric（歌词）      │  ← 吃满剩余高度
 *   ├──────────────────────────┤
 *   │    progress（进度条）     │  ← 横跨整宽
 *   ├──────────────────────────┤
 *   │ [迷你封面] 歌名歌手 三键  │  ← 同一行
 *   └──────────────────────────┘
 * </pre>
 *
 * <h3>为什么要把这套口径抽成纯 Java</h3>
 *
 * 版式对不对，装机后只能靠肉眼看截图 —— 而这台机器的目标环境（2G 车机）
 * 恰恰是最难反复装机验证的。把「底行几段、进度条是否独立、歌词区是否吃满」
 * 这些**结构性事实**抽成常量与纯函数，就能在 1 秒内离线断言，
 * 而不是每次改一行都去装一次机。
 *
 * <p>注意这里只描述**口径**，不描述像素位置 —— 真实位置仍由 LinearLayout
 * 的权重与固定高决定，本类只回答"应该是什么结构"。
 */
public final class LyricLayoutPolicy {

    private LyricLayoutPolicy() {
    }

    // ------------------------------------------------------------ 底行结构

    /**
     * 底行的段数：迷你封面 | 三键。
     *
     * <h4>m376（用户「底栏封面右边删除歌名，优化布局」）：从 3 段改回 2 段</h4>
     *
     * m375 按设计稿做成三段 `[封面][歌名歌手][三键]`，但实测底行被劈成
     * 89px + 385px，其中 title 白占 46dp、三键只剩 43dp 高 —— 三键挤在
     * 右半段里既不好按、也没换来信息价值。
     *
     * 用户的判断：进歌词模式就是来看词的，底行歌名不重要。删掉之后
     * 385px 全给三键，键位在整卡宽度里居中，比挤在右半段好按得多。
     */
    public static final int BOTTOM_SEGMENTS = 2;

    /**
     * 歌词模式是否使用**独立的**进度条（横跨整宽的一行）。
     *
     * <h4>为什么必须是 true</h4>
     *
     * 旧口径（m351~m374）歌词模式把进度条塞在 MediaControls 内部：
     *
     * <pre>
     *   strip = [media 42dp][controls（内部含进度条 + 三键）]
     * </pre>
     *
     * 但 MediaControls 的进度条是画在**自己 View 内部**的，宽只有控件组那一段，
     * 不可能横跨卡片整宽。用户要求「进度条独立一行、横跨整宽」，只能关掉
     * 内部那条、改用外面的 MediaSeekBar。
     */
    public static final boolean USES_STANDALONE_SEEK = true;

    /**
     * 歌词模式下 MediaControls 是否要关掉内部进度条。
     *
     * <p>与 {@link #USES_STANDALONE_SEEK} 是同一件事的两面：既然外面已经有
     * 一条横跨整宽的进度，内部再画一条就重复了（用户设计稿第八条第 8 点
     * 明确禁止）。
     */
    public static boolean controlsShowsInternalProg(boolean lyricMode) {
        return !lyricMode;
    }

    /**
     * 歌词模式是否把歌名交给 {@code MediaTitleView}。
     *
     * <h4>m376 起是 false</h4>
     *
     * m375 曾为 true（复刻中卡的 `[封面][title][三键]`）。m376 用户要求
     * 删掉底行歌名，于是 title 不再挂进底行 —— 这个常量留在这里是为了
     * 让"底行到底有没有歌名"变成可断言的事实，而不是散落在 applyLyric 的注释里。
     */
    public static final boolean USES_TITLE_VIEW = false;

    /**
     * 单侧歌词行数上限（前后各最多几行）。
     *
     * <h4>m376：从硬编码 2 放开到 6</h4>
     *
     * {@code LyricLineLayout.fit} 原来写死 {@code int side = 2}，最多排
     * "当前句 + 前2 + 后2" = 5 行。那是**普通大卡**时代的口径（歌词区只有 58dp）。
     *
     * 歌词模式现在有 236dp，按 18sp 字高能放约 9 行，却仍被卡在 5 行 ——
     * 用户看到的就是「高度够、歌词却只显示几行」。放开到 6 之后最多 13 行，
     * 但仍保留上限：完全不封顶的话卡拖到 400dp+ 会变成一堵纯文字墙，
     * 反而读不出"当前唱到哪"。
     */
    public static final int MAX_SIDE_LINES = 6;

    /** 副行字号相对当前行的比例（m376：0.62 → 0.72）。 */
    public static final float SIDE_TEXT_SCALE = 0.72f;

    /** 副行字号的绝对下限（sp），防正文字号调小后副行跟着糊掉。 */
    public static final int SIDE_MIN_SP = 12;

    // ------------------------------------------------------------ 高度分配

    /** 底行高度（dp）：与 MediaControls 的行高口径一致，迷你封面边长取它。 */
    public static final int BOTTOM_ROW_DP = 42;

    /** 独立进度条行高（dp），沿用既有 seek 行口径。 */
    public static final int SEEK_ROW_DP = 14;

    /**
     * 歌词区在给定卡片净高下能拿到多少高度（dp）。
     *
     * <h4>与普通大卡的区别（这是本批的核心诉求）</h4>
     *
     * 普通大卡：歌词区 = {@code min(58dp, (h - 200) / 2)} —— 封顶 58dp，
     * 是"预览"，最多两行左右。
     *
     * 歌词模式：歌词区 = {@code h - 底行 - 进度行} —— **不封顶**，卡越高
     * 能显示的行越多。用户要求「歌词模式的歌词显示空间必须明显大于普通
     * 音乐卡片中的歌词预览空间」，这条差异就是它的全部实现。
     *
     * <p>减到负数时返回 0：极矮的卡不该出现负高度（LinearLayout 会把它当
     * WRAP_CONTENT 处理，出现不可预期的排布）。
     */
    public static int lyricHeightDp(int cardHeightDp) {
        int rest = cardHeightDp - BOTTOM_ROW_DP - SEEK_ROW_DP;
        return Math.max(0, rest);
    }

    /**
     * 歌词模式是否比普通大卡能显示更多歌词（按可用高度口径）。
     *
     * <p>用于把「用户的这条硬要求」写成可断言的事实，而不是靠截图判断。
     * 普通大卡的预览高度封顶 58dp（见 MediaCard 的 LYRIC_H_DP）。
     */
    public static boolean showsMoreLyricThanPreview(int cardHeightDp) {
        return lyricHeightDp(cardHeightDp) > FULL_PREVIEW_MAX_DP;
    }

    // ------------------------------------------------------------ 歌词块尺寸口径（m593）

    /**
     * 行高 = 字号 × 这个比例。**唯一真源**：绘制（LyricWidget）与卡片预留（MediaCard）
     * 都从这里取，谁也不许再写 1.38 这个魔法数。
     */
    public static final float LINE_RATIO = 1.38f;

    /** 歌词最小字号（sp）。再小在 1.75 校准密度下只有 21px，笔画读不出来。 */
    public static final int MIN_TEXT_SP = 12;

    /** 除当前句外希望同时看到的行数：前 1 + 后 1。 */
    public static final int LOOKAROUND_LINES = 2;

    /** 歌词块内部的呼吸（dp），与绘制里的 gap 同源。 */
    public static final float BLOCK_GAP_DP = 4f;

    /**
     * 给定可用高度，当前句最多能开到多大（px）。
     *
     * <pre>
     *   block = cur + sideLines × (cur × SIDE_TEXT_SCALE + gap)   ≤ availH
     *   ⇒ cur ≤ (availH − sideLines × gap) / (1 + sideLines × SIDE_TEXT_SCALE)
     * </pre>
     *
     * 高度不够时返回 0 = 连一行都放不下。
     */
    public static float maxCurrentPx(float availH, float gapPx, int sideLines) {
        if (availH <= 0f || sideLines < 0) return 0f;
        float need = sideLines * gapPx;
        if (availH <= need) return 0f;
        return (availH - need) / (1f + sideLines * SIDE_TEXT_SCALE);
    }

    /**
     * 自适应字号：只要**一整行**（字号 × {@link #LINE_RATIO}）能完整放下就保留用户字号；
     * 放不下才往下退，退到 {@link #MIN_TEXT_SP} 仍放不下返回 0（绘制层整块不画）。
     *
     * <h4>m656：从「三行块」改成「一行」口径</h4>
     *
     * 用户「歌词显示不裁剪，空间够显示一句就显示一句，不够不显示」。
     * 旧口径按「当前句 + 前后各一行」算字号，47px 高的歌词区会把 18sp 压到
     * 12sp，结果当前行虽然放得下，上下相邻句却只露出半截。现在字号只保证
     * 当前这一行完整可读；相邻句由绘制层按「整句完整才画」过滤，不再为了
     * 凑三行牺牲字号。
     *
     * @param availHpx 歌词可用高度（px）
     * @param spPx     1sp 等于多少 px（{@code Ui.sp(c, 1f)}，已含校准密度与全局字号）
     * @param gapPx    保留参数（兼容旧调用点；一行口径不参与计算）
     */
    public static int fitTextSp(int wantSp, float availHpx, float spPx, float gapPx) {
        if (wantSp <= 0 || spPx <= 0f || availHpx <= 0f) return 0;
        float linePx = spPx * LINE_RATIO;
        if (linePx <= 0f) return 0;
        int maxSp = (int) Math.floor((availHpx + 0.5f) / linePx);
        if (wantSp <= maxSp) return wantSp;
        if (maxSp < MIN_TEXT_SP) return 0;
        return maxSp;
    }

    /**
     * 卡内该给歌词区多高（dp）—— 与 {@link #fitTextSp} 同一套口径。
     *
     * <p>旧的 21dp 是按"15sp 一行"写的（15 × 1.38 ≈ 20.7dp），而歌词默认字号是 18sp
     * （行高 24.8dp）：预留先天矮 4dp，字就压到歌名/进度条上 —— 用户读作"比卡里
     * 其它内容大一圈、字叠在一起"。现在按**实际字号**算，并直接备出"当前句 + 前后各一行"。
     */
    public static int bandDp(int textSp) {
        float oneLine = textSp * LINE_RATIO;
        float look = textSp * LINE_RATIO * (1f + LOOKAROUND_LINES * SIDE_TEXT_SCALE)
                + LOOKAROUND_LINES * BLOCK_GAP_DP;
        return Math.max(1, Math.round(Math.max(oneLine, look)));
    }

    /** 普通大卡里歌词预览区的封顶高度（dp），与 MediaCard.LYRIC_H_DP 同源。 */
    public static final int FULL_PREVIEW_MAX_DP = 58;

    /**
     * m478（用户「白天模式歌词看不清」→ 确认「默认加细描边」）：
     * 歌词文字描边宽度 = 字号 × 这个比例，另设 {@link #STROKE_MIN_DP} 下限。
     *
     * <h4>为什么歌词要描边</h4>
     * 歌词**没有卡面托底**，直接压在用户壁纸上。任何单一颜色都可能在某种
     * 壁纸上糊掉：日间默认档曾是纯黑（#000000），压深色壁纸直接消失；
     * 强调色档在浅壁纸上对比不足。同色描边把笔画轮廓加厚一圈，
     * 两种壁纸上都更立得住 —— 思路同 ClockWidget.applyInkWeight。
     *
     * <h4>为什么是 0.006 而不是时钟那个 0.0055</h4>
     * 时钟数字 64sp、笔画本就粗，0.0055 足够；歌词默认 20sp，
     * 同比例下描边绝对宽度只有约 0.2px，几乎看不见。所以比例略抬，
     * 再靠 {@link #STROKE_MIN_DP} 兜住小字号档。
     */
    public static final float STROKE_RATIO = 0.006f;

    /** 描边宽度下限（dp）：保证小字号档也有一道实边，而不是亚像素虚影。 */
    public static final float STROKE_MIN_DP = 0.6f;

    /**
     * m480（用户「歌词加深使用同色更深的颜色，能看清就行」）：描边色 = 字色 × 这个系数。
     *
     * <h4>为什么是"同色加深"而不是异色</h4>
     * 异色描边（白字配黑边）会变成"双层字"，在浅壁纸上尤其像重影。
     * 同色压深一档，视觉效果是「字更沉、边缘更实」，与 ClockWidget 的
     * 补墨思路同源，只是把"加粗"换成"加深"。
     *
     * <h4>0.70 的依据</h4>
     * 白字 #F0F0F0 → #A8A8A8（中灰，亮底上仍看得见、暗底上比纯白沉一档）；
     * 蓝字 #448AFF → #3061B2（同色系深蓝，色相不丢）。
     * 再深（0.5）白字会掉到 #787878 发灰；再浅（0.85）几乎看不出边。
     */
    public static final float STROKE_DARKEN = 0.70f;

    /**
     * 歌词描边宽度（px）。绘制层与离线断言共用这一个真值，不各写一套。
     *
     * @param textSizePx 歌词字号（px，已乘密度）
     * @param minPx      下限宽度（px，= STROKE_MIN_DP × density）
     */
    public static float strokeWidthPx(float textSizePx, float minPx) {
        return Math.max(minPx, textSizePx * STROKE_RATIO);
    }
}
