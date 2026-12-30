package cn.aomcarfiled.data;

/**
 * m442：时间卡**居中排法**（数字时间档）的纯几何。
 *
 * <h4>为什么要有这个类</h4>
 *
 * 用户「数字大时间改名数字时间，时间居中日历天气居中位于时间下面」——
 * 这套排法原来是表盘档独有的（`TimeSummary.onDraw` 的 `!splitMode` 分支 +
 * 时钟整宽）。数字档要复用它，就必须把「时钟画在哪、画多大、日期行贴在哪」
 * 这几个数从 `TimeCard.TimeStage.onLayout` 里拿出来。
 *
 * 直接写在 onLayout 里会有两个后果（本工程都踩过）：
 *
 * <ul>
 *   <li>javac 离线断言够不着 —— onLayout 要看真 View 的测量结果，未 attach
 *       的 View 量不出几何（m434 记录过一模一样的问题）；</li>
 *   <li>下次调间距/字号时会变成「只有装机才看得见的改坏」。</li>
 * </ul>
 *
 * 所以几何全部落在这里，`TimeCard` 只负责把算出来的数原样套到 View 上。
 *
 * <h4>为什么单元是「px」而不是「dp」</h4>
 *
 * 输入全是已经乘过密度、准备直接 setTranslationY 的像素值。中间不换单位，
 * 就不会出现「一处按 dp 一处按 px」这类最难查的错位。密度的换算交给调用方
 * （那一层本来就有 {@code Ui.dp()}）。
 */
public final class ClockCenteredLayout {

    private ClockCenteredLayout() {
    }

    /**
     * 数字时间档：时钟盒的垂直位置。
     *
     * <p>用户的「时间居中」不是**相对整张卡**居中，而是相对「时间该占的那块」
     * 居中 —— 下方还有日期行，若按整卡居中，日期行会把整组往下挤、上半截
     * 空出一大块，看起来像时间偏上。
     *
     * <p>所以可用区间是 {@code [0, bandHeight]}，其中
     * {@code bandHeight = 净高 − 日期行高 − 间距}（都已扣过底端带，由调用方给），
     * 时钟墨迹在这个区间里垂直居中。
     *
     * @param inkTop  时钟 View 内墨迹顶端（{@code ClockWidget.timeInkTop()}）
     * @param inkH    墨迹高度（{@code ClockWidget.timeInkHeight()}）
     * @param bandH   可用区间高度（px），已扣日期行与底端带
     * @return 时钟 View 需要平移的 Y（px）；墨迹顶端最终落在 {@code (bandH−inkH)/2}
     */
    public static float clockTranslationY(float inkTop, float inkH, float bandH) {
        if (inkH < 0f) inkH = 0f;
        if (bandH < inkH) {
            // 区间比墨迹还小（卡被压得极狠）：不居中，贴顶，让溢出的部分落到
            // 日期行那一侧 —— 与"宁可整块不显示也不要半截被裁"的口径一致，
            // 时间永远优先完整，日期行自己会走 alpha 让位。
            return -inkTop;
        }
        return (bandH - inkH) / 2f - inkTop;
    }

    /**
     * 数字时间档时钟盒的宽度。
     *
     * <p>表盘档一直是整宽；用户要数字档也「时间居中」，而居中的前提是盒子
     * 与卡片同宽 —— 只占 68% 宽的盒子即使内部居中，视觉中心也偏左。
     *
     * <p>留 2dp 边距与表盘档的 {@code DIAL_MARGIN_X_DP} 同源：数字撑满整宽时
     * 两端笔画会顶到卡片圆角边缘，留一线呼吸才不像被裁。
     */
    public static float clockWidth(int cardWidthPx, float sidePadPx) {
        return Math.max(0f, cardWidthPx - sidePadPx * 2f);
    }

    /**
     * 数字时间档时钟盒的左边距（与 {@link #clockWidth} 配对）。
     */
    public static float clockLeft(float sidePadPx) {
        return Math.max(0f, sidePadPx);
    }

    /**
     * 数字时间档「日期行 + 天气」这一整组是否该显示。
     *
     * <p>与表盘档同一条件：日期行有高度且不透明。数字档历史上有过额外门槛
     * （小卡档整条不画），这里只表达本档的判断，不掺样式分支 ——
     * 样式分支在 {@code TimeCardSizing} 里已经分完了。
     */
    public static boolean showCenteredSummary(float summaryHeight, float summaryAlpha) {
        return summaryHeight > 0.5f && summaryAlpha > 0.5f;
    }
}
