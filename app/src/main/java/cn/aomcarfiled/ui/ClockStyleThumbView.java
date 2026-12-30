package cn.aomcarfiled.ui;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import cn.aomcarfiled.data.ClockCenteredLayout;
import cn.aomcarfiled.data.ClockStyle;
import cn.aomcarfiled.data.ClockStyleThumb;
import cn.aomcarfiled.data.TimeCardSizing;
import cn.aomcarfiled.widget.ClockWidget;

/**
 * m443：时间卡样式的**缩略图**（用户「时间卡样式改为缩略图，不用文字」）。
 *
 * <h4>做法：按真实尺寸算，再把画布等比缩小</h4>
 *
 * 这是本工程已经验证过的口径（见 {@code PresetPicker.Preview} 的长注释）：
 *
 * <pre>
 *   错：拿缩略图的 90dp 尺寸直接喂给 TimeCardSizing.compute()
 *       → DIAL_MIN_DP=80 / MINI_MAX_HEIGHT_DP=106 / CALENDAR_HIDE_HEIGHT_DP=134
 *         三档门槛全部误判，"表盘时钟"掉进小卡档、"数字时间"掉进收起档，
 *         三张图长得一模一样 —— 缩略图对用户说谎。
 *
 *   对：按 231×200dp（真实卡）算全部几何，再 cv.scale(s, s) 整体缩。
 *       门槛全部按真实值判，图形再缩——图里画的就是选完会看到的。
 * </pre>
 *
 * <h4>为什么时钟用真的 ClockWidget，而不是手画一个表盘</h4>
 *
 * 表盘里有刻度长短、指针粗细、盘心半透明数字、日/夜两套透明度共十几处经验值
 * （{@code drawBigDial} 近百行）。在这里重写一份，第一次调就开始漂移 —— 用户
 * 迟早会遇到"缩略图是盘、点进去是另一副样子"。直接持有一个 {@link ClockWidget}
 * 实例，量它、画它，那套参数就只有一份。
 *
 * <p>代价说清楚：每个缩略图会多一个 ClockWidget（约 10 个 Paint + 几个字符串），
 * 面板一次只建三张、关掉即丢，不常驻、不进桌面绘制路径 —— 不违 2G 红线。
 *
 * <h4>onDraw 零分配</h4>
 *
 * 所有 Paint / RectF 提成字段；时间文本固定 "09:22" 常量字符串，每帧不格式化。
 */
public final class ClockStyleThumbView extends View {

    /**
     * 缩略图里的示例时间。
     *
     * <p>固定不取当前时间：三张图要能**并排比较画法**，时间各不相同反而干扰；
     * 而且固定值让「表盘大数字」与「数字时间」的字形差异一眼看得出。
     */
    private static final String SAMPLE_TIME = "09:22";

    /** 示例日期。真卡是「12月1日 周二」这种，取一个常见长度。 */
    private static final String SAMPLE_DATE = "12月9日 周二";
    private static final String SAMPLE_WEATHER = "晴 5°";

    private final int style;
    private final ClockWidget clock;
    private final Paint pDate = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pWeather = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pCard = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pEdge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tmp = new RectF();
    /** onDraw 零分配：FontMetrics 必须复用字段，getFontMetrics() 每次都会 new 一个。 */
    private final Paint.FontMetrics fm = new Paint.FontMetrics();
    private final WeatherGlyph glyph = new WeatherGlyph();

    /** 缓存的几何结果，尺寸变化时重算（onDraw 里不 new）。 */
    private final TimeCardSizing.Result geometry = new TimeCardSizing.Result();

    public ClockStyleThumbView(android.content.Context c, int style) {
        super(c);
        this.style = ClockStyle.sanitize(style);
        clock = new ClockWidget(c);
        // 与 TimeCard 构造器同口径：日期由摘要行画，时钟自己不画日期。
        clock.setShowDate(false);
        clock.setCenterTime(true);
        pDate.setTypeface(Ui.typeface(1));
        pWeather.setTypeface(Ui.typeface(1));
    }

    /**
     * 把 ClockWidget 配成该样式的样子。
     *
     * <p>调用顺序照抄 {@code TimeCard.TimeStage.onMeasure} —— 那几行里有隐含依赖
     * （setDialMode 会触发 applyMetrics，必须早于 measure；setFillBox 与
     * setMiniCard 互斥）。顺序错了字号的最终值就会不同。
     */
    private void configureClock(TimeCardSizing.Result g) {
        clock.setDialMode(g.dial);
        /*
         * m443：恒 true，与 TimeCard.TimeStage.onMeasure 同口径。
         *
         * 这里原来是 g.dial —— 只有表盘档居中，数字档左对齐。用户要的正是
         * "数字时间居中"，漏了这一行的话缩略图会继续画成左对齐，与真卡不一致
         * （而面板恰恰是用户用来判断"选完长什么样"的地方，说谎代价最大）。
         */
        clock.setCenterTime(true);
        clock.setLockFullSize(false);
        clock.setFillBox(!g.dial);
        clock.setMiniCard(g.mini);
        clock.setDigitalTime(!ClockStyle.isDial(style));
    }

    @Override
    protected void onDraw(Canvas cv) {
        int vw = getWidth();
        int vh = getHeight();
        if (vw <= 0 || vh <= 0) return;
        android.content.Context c = getContext();
        /*
         * 校准密度（含 CAL_DENSITY 地板），与菜单里摆缩略图的密度同源。
         * 用物理密度会让图比格子小/大一截（两套口径），实测过。
         */
        float density = ClockStyleThumb.density(
                getResources().getDisplayMetrics().density);

        float s = ClockStyleThumb.scale(vw, density);
        if (s <= 0f) return;

        int save = cv.save();
        // 缩略图本身居中：卡宽高比与 View 的宽高比不完全一致时，宁可留边也不拉伸。
        float realW = ClockStyleThumb.REF_WIDTH_DP * density;
        float realH = ClockStyleThumb.REF_HEIGHT_DP * density;
        cv.translate((vw - realW * s) / 2f, (vh - realH * s) / 2f);
        cv.scale(s, s);

        // ---- 卡底 ----
        float radius = Ui.dpf(c, Ui.RADIUS_DP);
        tmp.set(0f, 0f, realW, realH);
        pCard.setColor(cn.aomcarfiled.garden.GardenTone.card(c));
        cv.drawRoundRect(tmp, radius, radius, pCard);
        pEdge.setStyle(Paint.Style.STROKE);
        pEdge.setStrokeWidth(Math.max(1f, Ui.dpf(c, 1f)) / s);
        pEdge.setColor(cn.aomcarfiled.garden.GardenTone.edge(c));
        cv.drawRoundRect(tmp, radius, radius, pEdge);

        // ---- 几何：与真卡完全同一个函数 ----
        TimeCardSizing.compute(realW, realH, density, false, false, style, geometry);
        configureClock(geometry);

        // ---- 时钟 ----
        // m443：数字档也整卡宽（居中前提），与 TimeCard.TimeStage.onMeasure 同口径。
        float clockW = realW;
        float clockH = geometry.clockHeight;
        int cw = Math.round(clockW), ch = Math.round(clockH);
        if (cw > 0 && ch > 0) {
            clock.measure(MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(ch, MeasureSpec.EXACTLY));
            clock.layout(0, 0, cw, ch);
            /*
             * 必须走 sizeOffscreen 而不是 remeasure()：ClockWidget 的绘制入口是
             * `if (w <= 0 || h <= 0) return;`，而 w/h 只在 onSizeChanged 里写、
             * 离屏 View 收不到那个回调 —— 只调 remeasure 的话时钟一个像素都不画
             * （实测过：格子里只剩日期行，probe 把背景噪点量成了"小字号"）。
             */
            clock.sizeOffscreen(cw, ch);
            /*
             * 位置靠 View 自己的 translationY 表达，**不要**再 cv.translate 一次。
             *
             * View.draw() 内部会把 translationY 算进最终的平移量；外层若再 translate
             * 一遍就是叠加两次 —— 实测数字档的上移量被放大到两倍，时钟被推出缩略图上沿，
             * 只剩下半截落在格里（probe 看到"墨迹只有格高 29%"就是这个原因，而不是字号小）。
             */
            if (geometry.dial) {
                clock.setTranslationY(0f);
            } else {
                // m443：与真卡同一套居中式子（ClockCenteredLayout），缩略图不能另算一份。
                float bandH = clockH - geometry.navSpace - geometry.summaryHeight
                        - Ui.dpf(c, TimeCardSizing.DATE_FOLLOW_GAP_DP);
                clock.setTranslationY(ClockCenteredLayout.clockTranslationY(
                        clock.timeInkTop(), clock.timeInkHeight(), bandH));
            }
            clock.draw(cv);
        }

        // ---- 日期 + 天气 ----
        drawSummary(cv, density, realW);

        cv.restoreToCount(save);
    }

    /** 摘要行（日期 + 天气图标 + 天气串），照 TimeSummary 的两种排法。 */
    private void drawSummary(Canvas cv, float density, float realW) {
        float sumH = geometry.summaryHeight;
        if (sumH <= 0.5f || geometry.summaryAlpha <= 0.5f) return;

        int alpha = Math.round(255 * Math.min(1f, geometry.summaryAlpha));
        float textSize = Ui.sp(getContext(), 12f);
        pDate.setTextSize(textSize);
        pDate.setColor(cn.aomcarfiled.garden.GardenTone.textDim(getContext()));
        pDate.setAlpha(alpha);
        pWeather.setTextSize(textSize);
        pWeather.setColor(cn.aomcarfiled.garden.GardenTone.textDim(getContext()));
        pWeather.setAlpha(alpha);

        // 复用字段而不是 getFontMetrics()：后者每次调用都 new 一个对象（2G 红线）。
        pDate.getFontMetrics(fm);
        float baseline = geometry.summaryTop + (sumH - fm.ascent - fm.descent) / 2f;
        /*
         * m443：三档摘要行都走**居中**排法，不再按 geometry.dial 分两端。
         *
         * 数字时间是用户要的"时间居中、日历天气居中在下面"；时间小卡本来就不画
         * 日期行；表盘档一直是居中。三档统一后，缩略图里不必再为两种排法写两份算式 ——
         * 而 splitMode 的两端排法（日期贴左、天气贴右）已经没有使用者了。
         */
        {
            float dateW = pDate.measureText(SAMPLE_DATE);
            float wxW = pWeather.measureText(SAMPLE_WEATHER);
            float gapC = Ui.dpf(getContext(), 8f);
            float gapI = Ui.dpf(getContext(), 4f);
            float iconHalf = Math.min(textSize * 0.58f, sumH * 0.40f);
            float groupW = dateW + gapC + iconHalf * 2f + gapI + wxW;
            float startX = (realW - groupW) / 2f;
            cv.drawText(SAMPLE_DATE, startX, baseline, pDate);
            float iconCx = startX + dateW + gapC + iconHalf;
            float iconCy = baseline + (fm.ascent + fm.descent) / 2f;
            glyph.draw(cv, iconCx, iconCy, iconHalf, 18, pDate.getColor());
            cv.drawText(SAMPLE_WEATHER,
                    startX + dateW + gapC + iconHalf * 2f + gapI, baseline, pWeather);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        // 三张图关掉即弃；ClockWidget 自己没有外部监听器，这里只需停掉可能存在的动画。
        clock.animate().cancel();
        super.onDetachedFromWindow();
    }
}
