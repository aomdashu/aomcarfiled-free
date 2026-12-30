package cn.aomcarfiled.data;

/**
 * m443：时间卡样式**缩略图**的纯几何与决策。
 *
 * <h4>用户原话</h4>
 *
 * 「时间卡样式改为缩略图，不用文字」—— 面板里原来每档是「名字 + 副标题」
 * 两行字（「数字大时间」/「细体大数字按卡高撑满，绘制最省」），用户要靠读文字
 * 才知道选完长什么样。改成直接画一张小卡。
 *
 * <h4>为什么这些数要单独放一个纯 Java 类</h4>
 *
 * 缩略图最容易犯的错是「用缩略图的尺寸去算几何」。本工程有先例：
 * {@code PresetPicker.Preview} 的注释记着，桌面布局预设缩略图若按 261px 直接
 * 算几何，{@code frame()} 里「组件列不窄于 150dp」这类门槛会当场触发，地图位
 * 被撑到 69%（真机 56%）—— 缩略图对用户说谎了。
 *
 * 时间卡的门槛更密集：{@code TimeCardSizing.compute} 里有
 * {@code DIAL_MIN_DP=80}、{@code MINI_MAX_HEIGHT_DP=106}、
 * {@code CALENDAR_HIDE_HEIGHT_DP=134} 三档判据。拿 90dp 高的缩略图去算，
 * 「表盘时钟」会掉进 MINI 档、"小卡"会掉进 64dp 收起档，三张图会变成
 * 一模一样的空白。所以必须**先按真实卡尺寸算，再把画布等比缩小**。
 *
 * 这些数一旦写在 View 的 onDraw 里，javac 离线断言就够不着了（要看真 View
 * 的测量结果，未 attach 的 View 量不出几何 —— m434 踩过）。所以落在这里。
 *
 * <h4>为什么固定「参考卡尺寸」而不是取当前卡</h4>
 *
 * 面板里要同时摆三档，而屏幕上只有一张卡、尺寸由用户拖着变。若缩略图跟着
 * 当前卡走，用户在 64dp 矮卡上打开面板会看到三张压扁到几乎一样的图 ——
 * 但"选它会长什么样"这件事不该取决于此刻的卡高。
 *
 * 取 +200dp 这个**有代表性的中大卡**：它高于全部门槛（表盘 80 / 小卡 106 /
 * 日历 134 / 148），三档的画法差异能完整展开。用户选完把卡拉到别的尺寸时，
 * 看到的是同一套画法的缩放（m434 定的口径），与缩略图一致。
 */
public final class ClockStyleThumb {

    private ClockStyleThumb() {
    }

    /**
     * 缩略图用来计算几何的**真实卡高**（dp）。
     *
     * <p>200dp 是 {@code ClockWidget} 通高大样式（bigMode）的门槛值，
     * 也是本工程实测里「大卡」的典型高度。低于 148dp 会掉进日历隐藏档，
     * 三档差异就只剩时间本身了。
     */
    public static final float REF_HEIGHT_DP = 200f;

    /**
     * 缩略图用来计算几何的**真实卡宽**（dp）。
     *
     * <p>实测真机时间卡是 231dp 宽（347px @ density 1.5）。缩略图沿用这个
     * 比例（231:200 ≈ 1.16），图形不会被拉成另一张卡的形状。
     */
    public static final float REF_WIDTH_DP = 231f;

    /** 缩略图卡片之间的横向间隔（dp）。太窄会把三张挤成一块色块。 */
    public static final float GAP_DP = 12f;

    /**
     * 缩略图面板的总宽（dp）。
     *
     * <p>通用 {@code Sheet} 写死 320dp，三列并排每列只剩 88dp —— 按 231:200
     * 的比例，高度只有 76dp，表盘刻度与指针在这个尺寸下糊成一团，三档分不出来。
     * 所以本面板单独开一个宽度，与 {@code showBigTimeAlphaSheet} 同类做法。
     *
     * <p>560（不是 600+）：720p 车机横屏下 560dp 占屏宽约 78%，右侧仍留出
     * 桌面可见的边，用户不会以为进了另一个页面。
     */
    public static final float PANEL_WIDTH_DP = 560f;

    /** 面板左右内边距（dp），与 Sheet 的 20dp 同源。 */
    public static final float PANEL_PAD_DP = 20f;

    /**
     * 单张缩略图**单元格**的外宽（px）—— 不含格内边距。
     *
     * <p>命名容易踩坑，所以说清楚：这是三列等分后每一列的外框宽，不是里面那张
     * 图的宽。图还要去掉 {@link #CELL_INSET_DP} 的内边距（见 {@link #viewWidth}）。
     * 首版把这里的值直接当 View 宽用，结果 View 比格内容区大 20px，被
     * FrameLayout 裁掉 —— 高度跟着被裁，宽高比就歪了，而截图里几乎看不出来。
     *
     * @param panelWidthPx 面板总宽（px）
     * @param density      校准密度（{@link #density}）
     */
    public static float cellWidth(float panelWidthPx, float density) {
        float pad = PANEL_PAD_DP * density;
        float gap = GAP_DP * density;
        float usable = panelWidthPx - pad * 2f - gap * 2f;
        if (usable <= 0f) return 0f;
        return usable / 3f;
    }

    /** 格内边距（dp）：图与选中描边之间留一点，描边才不会压在图边上。 */
    public static final float CELL_INSET_DP = 6f;

    /**
     * 缩略图 View 的实际宽度（px）= 单元格外宽 − 两侧内边距。
     *
     * <p>必须减掉内边距：FrameLayout 的内容区就是外面减去 padding，
     * 不减的话 View 会被裁，而裁剪是从右/下切 —— 宽高比悄悄变成另一个值。
     */
    public static float viewWidth(float cellWidthPx, float density) {
        float inset = CELL_INSET_DP * density * 2f;
        return Math.max(0f, cellWidthPx - inset);
    }

    /**
     * 单张缩略图的高度（px）—— 按**真实卡的宽高比**反推。
     *
     * <p>不能给个固定高度了事：比例一旦与真卡不同，画出来的时钟就被拉伸，
     * 而"选完长什么样"正是这张图唯一要回答的问题。
     */
    public static float thumbHeight(float thumbWidthPx) {
        if (thumbWidthPx <= 0f) return 0f;
        return thumbWidthPx * (REF_HEIGHT_DP / REF_WIDTH_DP);
    }

    /**
     * 缩略图内容相对真实尺寸的缩放比。
     *
     * <p>绘制时按 {@code REF_WIDTH_DP × density} 算全部几何，再把这个比例交给
     * Canvas —— 门槛全部按真实值判断，图形再整体缩小。这是缩略图不说谎的
     * 唯一做法。
     */
    /**
     * 缩略图内所有几何使用的**校准密度**。
     *
     * <h4>为什么不是 getDisplayMetrics().density</h4>
     *
     * 本工程的几何单位一律走 {@code Ui.dp()}，而它用的是
     * {@code max(物理密度, CAL_DENSITY=1.75)} —— 低密度真机（160dpi / 1.0）
     * 上按 1.75 渲染，为的是让调版时的物理大小不被缩小。
     * {@code TimeCardSizing.compute} 也自带同样的地板
     * （{@code Math.max(1.75f, density)}）。
     *
     * 缩略图若用物理密度反算，就会出现两套口径：面板按 1.75 摆（980px），
     * 里面的图按 1.5 算（271px），三列加起来 870px 铺不满 980px 的行 ——
     * 实测正是这样：[185,243][1095,500] 的行里，内容只到 x=774 就断了，
     * 右边空出一大块。改用校准密度后两边同源。
     */
    public static float density(float physicalDensity) {
        return Math.max(physicalDensity, 1.75f);
    }

    /**
     * 缩略图内容相对真实尺寸的缩放比。
     *
     * <p>绘制时按 {@code REF_WIDTH_DP × density} 算全部几何，再把这个比例交给
     * Canvas —— 门槛全部按真实值判断，图形再整体缩小。这是缩略图不说谎的
     * 唯一做法。
     */
    public static float scale(float thumbWidthPx, float density) {
        float realW = REF_WIDTH_DP * density;
        if (realW <= 0f || thumbWidthPx <= 0f) return 0f;
        return thumbWidthPx / realW;
    }

    /**
     * 缩略图里是否画**日期行**。
     *
     * <p>直接问 {@code TimeCardSizing} 在参考尺寸下的结论，而不是在这里重新
     * 写一遍「大于 148dp 才有日历」—— 阈值改一次就会有两处漂移，这正是
     * m434 当初把档位判定收进 {@code TimeCardSizing} 的原因。
     */
    public static boolean showsSummary(int style, float density) {
        TimeCardSizing.Result out = new TimeCardSizing.Result();
        TimeCardSizing.compute(REF_WIDTH_DP * density, REF_HEIGHT_DP * density,
                density, false, false, style, out);
        return out.summaryHeight > 0.5f && out.summaryAlpha > 0.5f;
    }
}
