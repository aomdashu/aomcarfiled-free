package cn.aomcarfiled.card;

import android.content.Context;
import android.content.Intent;
import cn.aomcarfiled.SettingsActivity;
import cn.aomcarfiled.data.ClockStyle;
import cn.aomcarfiled.data.Prefs;
import cn.aomcarfiled.data.AppRepository;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.Toast;

import java.util.Calendar;

import cn.aomcarfiled.compat.AmapShortcut;
import cn.aomcarfiled.compat.NavReturnHome;
import cn.aomcarfiled.data.TimeCardSizing;
import cn.aomcarfiled.data.WeatherCache;
import cn.aomcarfiled.data.WeatherHeaderPolicy;
import cn.aomcarfiled.data.WeatherRepository;
import cn.aomcarfiled.ui.Ui;
import cn.aomcarfiled.ui.WeatherGlyph;
import cn.aomcarfiled.widget.ClockWidget;
import cn.aomcarfiled.widget.NavButtonsWidget;
import cn.aomcarfiled.widget.WeatherWidget;

/**
 * 白条改变尺寸时直接测量和摆放固定子块，不搬日期壳、不延迟切换整套排法，
 * 避免连续手势中旧布局追着新尺寸跑。表盘下一行居中显示日期和天气，导航固定卡底。
 */
public class TimeCard extends CardView {
    /**
     * m444：小卡档时钟盒占卡宽的比例 —— 右侧剩下的一列留给右上角天气图标。
     *
     * <p>数值沿用 m134 定下、m443 曾一度从数字档撤掉的那个 0.68：当时它是
     * 「数字在左、天气图标在右」两端排法的产物，现在只有小卡档还用这套排法，
     * 所以比例跟着搬到这里，不再散落在分支里。
     */
    private static final float MINI_CLOCK_W_RATIO = 0.68f;
    /**
     * m462：小卡档顶部天气行的高度。
     *
     * <p>22dp 与摘要行同量级，是"一行小字 + 小图标"的合理高度；再高会让
     * WeatherWidget 落进它自己的"正常排法"（按块高分段），把图标/温度/现象
     * 拉成三块散件。22dp 下它走紧凑一行排法，整组垂直居中。
     */
    /** m465：与 TimeCardSizing 共用同一真源，避免日期定位与天气行高各算一套。 */
    private static final float MINI_WEATHER_ROW_DP = TimeCardSizing.MINI_WEATHER_ROW_DP;

    /**
     * m482（用户「天气图标透明度60」）：小卡档天气角标的不透明度。
     *
     * <p>m481 把图标放大到墨迹的 1.3 倍（112px 卡上 70.6px）后，满不透明的大色块
     * 压过时间数字。0.6 让它退回「辅助信息」层级，但仍清晰可辨。
     */
    private static final float MINI_WEATHER_ALPHA = 0.6f;

    /** 当前 density，供 MINI_WEATHER_ROW_DP 换算（避免每处都写 getResources）。 */
    private float densityPx() {
        return Math.max(1.75f, getResources().getDisplayMetrics().density);
    }

    /**
     * m486（用户「天气图标好好修」）：小卡档天气角标的**目标直径**（px）。
     *
     * <h4>为什么要有这个真源</h4>
     * 此前图标尺寸藏在两个地方：WeatherWidget 里 `half = min(w,h)/2` 决定
     * "画多大"，TimeCard 里 `weatherScale` 决定"缩到多大"，位置又要靠
     * `viewW×scale` 反推。三个地方各算一次，每批次改一个就会带歪另外两个
     * （m483 垂直偏 71px、m484 水平溢出 137.7px、m485 矮卡压字，都是这么来的）。
     *
     * 现在统一为：**这个直径就是天气 View 的布局边长**，View 不再缩放。
     * 于是图标尺寸只有这一处真源，位置就是纯布局坐标。
     *
     * <h4>数值</h4>
     * 沿用 m481 用户拍板的 C 档「墨迹 × 1.3」。墨迹高由 ClockWidget 按盒高
     * 挑字号后实测得出（真实字体度量，不是近似公式），所以直径随卡高连续变化，
     * 但在任何一张卡上是确定的单值 —— 拖动时不会再抖。
     *
     * @param inkHeightPx ClockWidget 实测的墨迹高（px）
     */
    private float weatherDiameterPx(float inkHeightPx) {
        return Math.max(0f, inkHeightPx * WEATHER_INK_RATIO);
    }

    /**
     * m489（用户「天气图标缩小一点」）：小卡档图标直径 = 时钟墨迹高 × 这个比例。
     *
     * <p>m481 用户拍板的是 1.3，m489 用户明确「缩小一点」，降到 1.1（约缩 15%）。
     * 放在这里而不是散在测量代码里，是为了让"图标多大"只有一个可改的数字。
     */
    private static final float WEATHER_INK_RATIO = 1.1f;

    /**
     * m486：图标与时间/温度之间的最小间距（dp）。
     *
     * <p>6dp 在 1.75 密度下约 10.5px，肉眼能看出"两个东西"而不是"挤在一起"；
     * 再大（8dp+）在矮卡上会把图标挤出卡外。
     */
    private static final float WEATHER_GAP_DP = 6f;

    /**
     * m486：图标到卡边的最小留白（dp），保证不贴边、不被圆角裁。
     */
    private static final float WEATHER_EDGE_DP = 8f;

    private static final String[] WEEKS = {"周日", "周一", "周二", "周三", "周四", "周五", "周六"};
    private final ClockWidget clock;
    private final int tapSlop;
    private float tapDownX, tapDownY;
    private boolean tapMoved;
    private final TimeSummary summary;
    private final WeatherWidget weather;
    private final NavButtonsWidget nav;
    private final cn.aomcarfiled.widget.TimeAppSlots apps;
    private final TimeStage stage;
    private final Calendar calendar = Calendar.getInstance();
    /**
     * m494：量日期墨迹用的复用矩形。
     *
     * <p>onLayout 里每帧都会调 getTextBounds，若在此新建 Rect 就是每帧一个对象，
     * 撞 2G 车机的分配红线；提成字段只分配一次。
     */
    private final android.graphics.Rect dateInk = new android.graphics.Rect();
    private int dateKey = -1;
    private String fullDate = "", shortDate = "", tinyDate = "";
    /** m470：小卡档单行摘要用的「2026/12/12」带年份串（零填充，宽度稳定）。 */
    private String yearDate = "";
    /** m462：小卡档右侧第二行的星期（如「周三」），与日期同一轮 refreshDate 更新。 */
    private String weekLine = "";
    /** m130：摘要行右侧改显示定位城市名（原为"阴/19°"天气串）。 */
    private String locationLine = "";
    private String lastSummary = "";
    private int summaryWidth = -1;
    /** m157：当前档位（TimeStage 测量时同步），供天气数据回调判断是否由摘要行接管。 */
    private boolean cardDial;
    private final WeatherCache.Listener weatherListener = new WeatherCache.Listener() {
        @Override public void onWeatherChanged() { refreshWeather(); }
    };

    public TimeCard(Context context) {
        super(context);
        tapSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        setContentDescription("时间卡片，单击打开关联应用");
        setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openAssociatedApp(); }
        });
        clock = new ClockWidget(context);
        // 日期由唯一的摘要行绘制，任何尺寸都不能同时再画一份。
        clock.setShowDate(false);
        clock.setCenterTime(true);
        summary = new TimeSummary(context);
        weather = new WeatherWidget(context);
        weather.setConditionOnly(true);
        // m157：天气数据刷新后由 WeatherWidget 主动回调（避免与自己的监听器抢回调顺序），
        // 同步摘要行的天气串并决定右上角是否停画。
        weather.setSummaryWeatherListener(new WeatherWidget.SummaryWeatherListener() {
            @Override public void onSummaryWeatherChanged() { refreshSummaryWeather(); }
        });
        nav = new NavButtonsWidget(context);
        nav.setMode(NavButtonsWidget.MODE_PILL);
        nav.setListener(new NavButtonsWidget.Listener() {
            @Override public void onGo(boolean home) { go(home); }
        });
        apps = new cn.aomcarfiled.widget.TimeAppSlots(context,
                new cn.aomcarfiled.widget.TimeAppSlots.Host() {
                    @Override public void onTimeAppPick(int index, String title) {
                        // 栏自己起不了 Activity 结果回传，宿主（HomeActivity）代起，
                        // 结果走 TimeApps.applyPick 分流后 reload 刷新格子。
                        if (getContext() instanceof android.app.Activity) {
                            cn.aomcarfiled.data.TimeApps.openPicker(
                                    (android.app.Activity) getContext(), index, title);
                        }
                    }
                });
        stage = new TimeStage(context);
        addWeighted(col, stage, 1f);
        refreshDate();
        refreshWeather();
    }

    @Override public String id() { return "time"; }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        WeatherRepository.addListener(weatherListener);
        // m115：导航进出会改变时间卡的几何（数字档要让位给导航卡），
        // 广播每秒一条，只在状态翻转时才重排。
        clock.setAlpha(1f);
        WeatherRepository.refresh(getContext(), false);
        refreshDate();
        refreshWeather();
    }

    @Override protected void onDetachedFromWindow() {
        WeatherRepository.removeListener(weatherListener);
        clock.animate().cancel();
        super.onDetachedFromWindow();
    }

    @Override public void onTick(long nowElapsed) {
        refreshDate();
        WeatherRepository.refresh(getContext(), false);
    }

;

    @Override
    protected void dispatchDraw(android.graphics.Canvas cv) {
        super.dispatchDraw(cv);
    }

    @Override public void reload() {
        refreshDate();
        WeatherRepository.refresh(getContext(), true);
        refreshWeather();
        apps.invalidate();   // 格子配置（数量/内容）可能在设置里变过
        super.reload();
    }

    /** 应用选择页回传后重画格子（HomeActivity 的 onActivityResult 分流调用）。 */
    public void refreshApps() {
        apps.invalidate();
    }

    /** m470：月/日补零到两位，保证日期串宽度逐日稳定（不抖动右列）。 */
    private static String two(int v) { return v < 10 ? "0" + v : String.valueOf(v); }

    private void refreshDate() {
        calendar.setTimeInMillis(System.currentTimeMillis());
        int key = calendar.get(Calendar.YEAR) * 400 + calendar.get(Calendar.DAY_OF_YEAR);
        if (key == dateKey) return;
        dateKey = key;
        int month = calendar.get(Calendar.MONTH) + 1, day = calendar.get(Calendar.DAY_OF_MONTH);
        String week = WEEKS[calendar.get(Calendar.DAY_OF_WEEK) - 1];
        weekLine = week;
        fullDate = month + "月" + day + "日 " + week;
        shortDate = month + "/" + day + " " + week;
        tinyDate = month + "/" + day;
        /*
         * m470（用户「日历和星期排一行，缩小文字，显示年份」）：
         * 小卡档摘要改成「年/月/日 星期」单行，需要带年份的完整串。
         * 用 4 位年 + 零填充月日（2026/12/12），固定 10 字符宽 ——
         * 不填充时 9 月会变成 "2026/9/5"，宽度逐日跳动、右列天气跟着抖。
         */
        yearDate = calendar.get(Calendar.YEAR) + "/"
                + two(month) + "/" + two(day);
        updateSummary();
    }

    private void refreshWeather() {
        /*
         * m130（用户「下面替换为定位」）：摘要行右侧不再重复天气，改显示定位城市名。
         * 城市是偏好，不随天气结果变化；没配过就是空串（不造假"未获取"位置）。
         *
         * m308（用户「删除时间卡片的定位城市」）：城市不再上卡。
         *
         * 为什么保留 locationLine 这个字段、只置空不删：摘要行的两处绘制
         * （表盘档居中行 / 数字档底行）都有 "weatherText 为空则只画日期" 的分支，
         * 置空即自然回到「只有日期」的口径，绘制代码一行不用动、也不会有
         * 空串被 join() 拼成「12月1日 周二 · 」这种尾巴。
         *
         * 城市数据本身仍在 Prefs.weatherCityName 里（天气取数要用它），
         * 只是不再画到卡上 —— 所以这是显示层改动，不动数据层。
         */
        if (locationLine.length() != 0) {
            locationLine = "";
            updateSummary();
        }
    }

    /** 只在日期、天气或宽度变化时选文字，逐帧纵向拖动不创建候选字符串。 */
    private void updateSummary() {
        int available = summaryWidth;
        String text = join(fullDate, locationLine);
        if (available > 0 && summary.getPaint().measureText(text) > available) {
            text = join(shortDate, locationLine);
            if (summary.getPaint().measureText(text) > available) text = tinyDate;
        }
        if (!lastSummary.equals(text)) {
            lastSummary = text;
            summary.setText(text);
        }
        // 数字档底部日期行（m130/m132）：日期在左、定位居中对齐右上角天气列。定位很短，无需二级降级。
        summary.updateSplitText(fullDate, shortDate, tinyDate, locationLine);
    }

    private static String join(String date, String weather) {
        return weather.length() == 0 ? date : date + "  ·  " + weather;
    }

    /**
     * m157：把天气串下发给摘要行；无导航且真有天气数据时摘要行才接管，
     * 右上角同时停画避免同屏两份。
     *
     * m205（用户「表盘时间下方增加天气」）：表盘档也下发。之前这里排掉了 cardDial，
     * 于是表盘档底行只有日期+城市、右上角图标又按 m158 要求隐藏，天气整块消失。
     * 表盘档的底行是单行居中，画法见 TimeSummary.onDraw 的 !splitMode 分支；
     * 右上角图标仍按 geometry.dial 隐零（同一份天气不同屏出现两次只会更乱）。
     */
    private void refreshSummaryWeather() {
        boolean hosted = weather.hasData();
        String line = hosted ? weather.conditionLineForSummary() : "";
        summary.updateWeather(line, weather.weatherSlot(), summary.getPaint().getColor());
        weather.setSummaryHostsWeather(hosted && line.length() > 0);
        /*
         * m489：天气串更新后必须**重新布局**。
         *
         * <h4>为什么只 invalidate 不够</h4>
         * 图标水平位置依赖天气串宽度（`textCx = 卡宽 − wxTextW/2`），
         * 这个值在 onLayout 里算好写进布局矩形。天气数据是异步到的：
         * 首次 measure 时 wxLine 还是空串，算出的 iconD 与位置都按"无天气"走；
         * 数据到了如果只 invalidate，重绘用的还是旧矩形 ——
         * 实测图标停在 304（无天气时的位置），而天气文字已在 1213~1259，
         * 两者错开 35px。requestLayout 才会让 onMeasure/onLayout 重算一遍。
         */
        requestLayout();
    }

    /** 数字档底行日期在左、定位与天气同竖轴；表盘档沿用单行居中摘要（现为日期 + 定位）。 */
    private final class TimeSummary extends View {
        private boolean splitMode;
        /**
         * m462：小卡档的摘要行改「右侧竖排两行」（日期上 / 星期下）。
         *
         * <p>与 {@link #splitMode} 分开成一个布尔，是因为 splitMode 同时被
         * 数字档（横排「日期 … 城市」）复用；两行排法只属于 mini 档。
         */
        private boolean twoLineDate;
        /** m462：第二行内容（星期，如「周三」），只在 {@link #twoLineDate} 时画。 */
        private String weekText = "";
        private String dateText = "", weatherText = "";
        private final Paint.FontMetrics metrics = new Paint.FontMetrics();
        private final Paint splitPaint;

        private String centeredText = "";
        /** m132：定位城市与右上角天气共用的竖轴（卡片本地坐标），-1 = 尚未算。 */
        private float locationCenterX = -1f;
        /**
         * m157（用户「晴/8°移到城市右边排版」）：天气串从右上角挪进这条摘要行、
         * 画在城市右侧，图标换成自闭Z桌面那种实心扁平矢量风（WeatherGlyph）。
         * line 为空表示没拿到天气数据——此时完全退回旧布局（自检离线按旧几何断言）。
         */
        private final WeatherGlyph weatherGlyph = new WeatherGlyph();
        private String weatherLine = "";
        private int weatherSlot = -1;
        private int weatherColor;

        TimeSummary(Context context) {
            super(context);
            splitPaint = Ui.paint(context, 12, Ui.TEXT_DIM, 1);
            splitPaint.setTextSize(Math.min(Ui.sp(context, 12), Ui.dp(context, 16)));
            weatherColor = splitPaint.getColor();
        }

        /** 天气数据刷新回调：line 为空撤回天气串，图标随主文字着色。 */
        void updateWeather(String line, int slot, int color) {
            if (line == null) line = "";
            if (line.equals(weatherLine) && slot == weatherSlot && color == weatherColor) return;
            weatherLine = line;
            weatherSlot = slot;
            weatherColor = color;
            invalidate();
        }

        Paint getPaint() { return splitPaint; }

        /**
         * m496（用户「天气图标也没居中」）：天气串右缘从卡宽**内收**多少 px。
         *
         * <h4>为什么必须内收</h4>
         *
         * 天气图标要与天气串同心，而图标本身有直径 D。若文字右缘贴死卡宽，
         * 图标对中它时右缘必然越过卡宽（实测超 6px，被卡片裁掉一条边）；
         * 强行把图标夹进卡内，两者中心又差 5.5px，看起来就是没居中。
         *
         * 让文字右缘内收 D/2 后：图标中心 = 文字中心，且图标右缘恰好 = 卡宽，
         * 既不越卡又完全同心。D 由 TimeCard 按墨迹算出并下发，摘要行不自己猜。
         */
        private float weatherRightInset;

        void setWeatherRightInset(float px) {
            if (weatherRightInset == px) return;
            weatherRightInset = px;
            invalidate();
        }

        void setText(String text) {
            centeredText = text;
            invalidate();
        }

        /**
         * 数字档底行：日期在左、定位在右；宽度不够时日期逐级缩短，定位保持原样。
         *
         * <p>m465：mini 档（twoLineDate）**必须跳过** —— 它和 setTwoLineDate
         * 共用 dateText 字段，而这个方法是数字档横排用的。updateSummary() 在
         * 每次日期/天气/宽度变化时都会调它，若不跳过，mini 档刚由
         * setTwoLineDate 写好的 "12/12" 会被这里用 fullDate "12月12日 周六"
         * 覆盖 —— 真机实测 date=[12月12日 周六]，第一行超长顶到数字上。
         * mini 档的 dateText/weekText 只归 setTwoLineDate 管。
         */
        void updateSplitText(String full, String shorter, String tiny, String location) {
            if (twoLineDate) return;
            float available = summaryWidth - Ui.dp(getContext(), 8);
            Paint paint = splitPaint;
            String date = full;
            if (paint.measureText(date) + paint.measureText(location) > available) date = shorter;
            if (paint.measureText(date) + paint.measureText(location) > available) date = tiny;
            if (paint.measureText(date) + paint.measureText(location) > available) date = "";
            if (!date.equals(dateText) || !location.equals(weatherText)) {
                dateText = date;
                weatherText = location;
                invalidate();
            }
        }

        void setSplitMode(boolean value) {
            if (splitMode == value) return;
            splitMode = value;
            invalidate();
        }

        /**
         * m470（用户「日历和星期排一行，缩小文字，显示年份」）：
         * 小卡档摘要行改成**单行**「2026/12/12 周六」，字号与其它两档对齐为 12sp。
         *
         * <p>为什么仍叫 setTwoLineDate：调用方与开关语义（mini 档接管摘要行）
         * 没变，只是行数与字号变了。改名会让 6 处调用与 3 个离线断言一起动，
         * 收益只有名字更准 —— 保留原名，用注释交代现状。
         *
         * <p>为什么保留 width 降级：带年份后串更长（10 字符 + 星期），窄卡上
         * 仍可能放不下；降级顺序 = 带年份 → 不带年份（tinyDate）→ 空着，
         * 绝不画半截。
         */
        void setTwoLineDate(boolean value, String week, String shortDate, String mDay) {
            boolean changed = twoLineDate != value;
            twoLineDate = value;
            if (value) {
                String d = shortDate == null ? "" : shortDate;
                Paint p = splitPaint;
                float avail = getWidth() - Ui.dp(getContext(), 8);
                if (avail > 0 && p.measureText(d) > avail) d = mDay == null ? "" : mDay;
                if (avail > 0 && p.measureText(d) > avail) d = "";
                if (!d.equals(dateText) || !week.equals(weekText)) {
                    dateText = d;
                    weekText = week;
                    changed = true;
                }
            }
            if (changed) invalidate();
        }

        /** m132：天气列中心由 TimeStage 测量后下发，城市行按它居中而不是贴卡右缘。 */
        void setLocationCenterX(float x) {
            if (locationCenterX == x) return;
            locationCenterX = x;
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            Paint paint = splitPaint;
            paint.getFontMetrics(metrics);
            float baseline = (getHeight() - metrics.ascent - metrics.descent) / 2f;
            if (!splitMode) {
                /*
                 * m205（用户「表盘时间下方增加天气」）：表盘档底行原本只居中画日期+城市。
                 * 现在把天气串与实心图标一起接在城市后面、整组居中，与数字档「城市 晴/x°」
                 * 同一口径；宽度不够整组放不下时退回只画日期城市，避免被裁半截。
                 * 图标半边长按行高与字号双重夹取——摘要行只有 22dp，跟着字号走才不会顶出卡边。
                 */
                boolean hasWx = weatherLine.length() > 0;
                float textW = paint.measureText(centeredText);
                if (hasWx) {
                    float wxW = paint.measureText(weatherLine);
                    float gapC = Ui.dpf(getContext(), 8f);
                    float gapI = Ui.dpf(getContext(), 4f);
                    float iconHalf = Math.min(paint.getTextSize() * 0.58f, getHeight() * 0.40f);
                    float groupW = textW + gapC + iconHalf * 2f + gapI + wxW;
                    if (groupW <= getWidth() - Ui.dpf(getContext(), 12f)) {
                        float startX = (getWidth() - groupW) / 2f;
                        canvas.drawText(centeredText, startX, baseline, paint);
                        float iconCx = startX + textW + gapC + iconHalf;
                        float iconCy = baseline + (metrics.ascent + metrics.descent) / 2f;
                        weatherGlyph.draw(canvas, iconCx, iconCy, iconHalf,
                                weatherSlot < 0 ? 18 : weatherSlot, weatherColor);
                        canvas.drawText(weatherLine,
                                startX + textW + gapC + iconHalf * 2f + gapI, baseline, paint);
                        return;
                    }
                }
                canvas.drawText(centeredText, (getWidth() - textW) / 2f, baseline, paint);
                return;
            }
            /*
             * m462（用户给了参考图「样式三改为如图，天气合理放置」）：
             * 小卡档的摘要行改成**右侧竖排两行**——日期在上、星期在下，
             * 右对齐、整组垂直居中于本 View（本 View 的位置已由
             * TimeCardSizing 按时间墨迹中线给出）。
             *
             * <h4>为什么不再画城市/天气串</h4>
             *
             * 参考图右侧只有「05/28 / 周三」，天气在顶部那一行（WeatherWidget）。
             * 原来的 split 分支画的是「日期 … 城市 晴/5°」横排一行，与参考图
             * 完全不同；小卡档的天气改由顶部行负责后，这里再画一遍就是同屏两份。
             *
             * <h4>两行的字号与基线</h4>
             *
             * 两行都用 splitPaint（12sp）；行距取字号的 1.55 倍，这是参考图
             * 实测的比例（不是 2 倍行高，否则两行会被拉开）。整块垂直居中：
             * 两行墨迹总高 = 行距 + cap，起点让它在 View 里居中。
             */
            if (twoLineDate) {
                /*
                 * m470（用户「日历和星期排一行，缩小文字，显示年份」）：
                 * 摘要区改成**单行**——左列「2026/12/12 周六」，右列天气串。
                 *
                 * <h4>为什么合成一行后不再需要两行/单行降级</h4>
                 * m469 的两行块要 22dp 才装得下，矮卡只能降级成单行日期。
                 * m470 只有一行，块高需求从 22dp 降到约 10dp，原来那套
                 * 「两行 → 单行日期 → 让位」的三档降级全部作废，直接单行居中。
                 *
                 * <h4>为什么字号 12sp（与其它两档同一口径）</h4>
                 * m470 曾降到 11sp，但用户反馈「缩小样式和其他不一致」——
                 * 数字档摘要行（splitPaint）与表盘档日期行（ClockWidget.pDate）
                 * 都是 12sp / Ui.TEXT_DIM / weight=1，样式三单独用 11sp 且
                 * 主色 TEXT，同一张卡上日期行的字号与颜色都与别处不同。
                 * m471 直接复用 splitPaint：12sp、灰色次要色、medium 字重，
                 * 三档日期行从此同源。实测单行宽 149.1px，占卡宽 39%。
                 */
                /* m471：日期行与其它两档同一口径，直接用 splitPaint。 */
                Paint dateP = splitPaint;
                Paint wxP = paint;
                float dateSize = dateP.getTextSize();
                float capDate = dateSize * TimeCardSizing.CAP_RATIO;
                /* 日期与星期间距取 0.4em，比空格宽、比整字窄，读起来是一组。 */
                float dateW = dateP.measureText(dateText);
                float weekW = dateP.measureText(weekText);
                float dateGap = weekW > 0f ? dateSize * 0.4f : 0f;
                float groupW = dateW + dateGap + weekW;
                float wxW = weatherLine.length() > 0 ? wxP.measureText(weatherLine) : 0f;
                /*
                 * m493（用户「日历也需要修，而且没有和时间水平居中」）：
                 * 日期组从**贴卡左缘**改成**与时间墨迹同竖轴居中**。
                 *
                 * <h4>之前为什么贴左</h4>
                 *
                 * m475 的口径是「样式三左时间右天气」，认为时间贴左、日期也该贴左
                 * 才能连成一条竖线。但实际绘制里时间并不贴左 ——
                 * ClockWidget 在 `centerTime && !showDate` 下是**整宽居中**画的，
                 * 左缘 = (w − tw)/2。于是"贴左的日期"落在时间左缘的左边一大截，
                 * 两者根本不是一条竖线，用户看到的就是「没和时间水平居中」。
                 *
                 * <h4>现在怎么对</h4>
                 *
                 * 直接问时钟要 `timeCenterXPx()`，把日期组整体以它为轴居中：
                 * <pre>
                 *   dateLeft = timeCenter − groupW/2
                 * </pre>
                 * 日期与星期作为一组（含 dateGap）一起居中，而不是各自居中 ——
                 * 两者是一句话「2026/12/12 周六」，拆开居中会散。
                 */
                float dateLeft = clock.timeCenterXPx() - groupW / 2f;
                /*
                 * m494：再按**日期墨迹自身的 left bearing** 修正一次。
                 *
                 * <h4>为什么框对框还不够</h4>
                 *
                 * 上面按框算出的 dateLeft 能让"日期框中心 = 时间墨迹中心"，
                 * 但 measureText 给的是推进宽度，不含左右 bearing；实测
                 * 日期墨迹比框偏左约 8px，眼睛看到的仍是没对齐。
                 * getTextBounds 的 (left+right)/2 是墨迹相对原点的真实中心，
                 * 减掉它就能让可见墨迹落在目标轴上。
                 */
                dateP.getTextBounds(dateText, 0, dateText.length(), dateInk);
                dateLeft -= (dateInk.left + dateInk.right) / 2f - dateW / 2f;
                if (dateLeft < 0f) dateLeft = 0f;
                float dateMaxLeft = getWidth() - groupW;
                if (dateLeft > dateMaxLeft) dateLeft = Math.max(0f, dateMaxLeft);
                float centerBase = dateLeft;
                /* 整行垂直居中于块内。 */
                float base1 = (getHeight() - capDate) / 2f + capDate;
                canvas.drawText(dateText, centerBase, base1, dateP);
                if (weekW > 0f) {
                    canvas.drawText(weekText, centerBase + dateW + dateGap, base1, dateP);
                }
                if (weatherLine.length() > 0) {
                    /*
                     * m475（用户「样式三是左时间右天气」）：天气回到**右对齐贴卡右缘**。
                     *
                     * <h4>为什么不能居中</h4>
                     * m473 曾把天气改成独立居中，但样式三的构图是
                     * 「左时间、右天气」横向两端 —— 天气一居中，左侧时间贴左、
                     * 天气却在中间，右半边空着，两端关系就断了。
                     * 贴右后与左侧时间构成完整的左右两段。
                     */
                    int saved = wxP.getColor();
                    wxP.setColor(weatherColor);
                    /*
                     * m496：右缘内收 weatherRightInset（= 图标直径/2），
                     * 让天气图标能完整落在卡内并与这串文字同心（见该字段注释）。
                     */
                    canvas.drawText(weatherLine, getWidth() - weatherRightInset - wxW, base1, wxP);
                    wxP.setColor(saved);
                }
                return;
            }
            canvas.drawText(dateText, 0, baseline, paint);
            float cityW = paint.measureText(weatherText);  // 12sp 下测城市宽
            /*
             * m157/m158（用户「晴/8°移到城市右边排版，图标移回右上角放大」）：
             * 有真实天气时城市与天气串一起右对齐——「杭州 晴/5°」，整组右缘留 8dp；
             * 天气图标已按用户要求单独回到右上角（WeatherWidget 放大绘制），这一行只留文字。
             * 没数据时走旧的 locationCenterX 居中口径（自检离线断言看到的就是它）。
             */
            boolean hasWeather = weatherLine.length() > 0;
            if (hasWeather) {
                float wxW = paint.measureText(weatherLine);
                float gap = Ui.dpf(getContext(), 6f);
                float wxX = getWidth() - Ui.dpf(getContext(), 8f) - wxW;
                float dateRight = paint.measureText(dateText);
                float cityX = Math.max(dateRight + Ui.dpf(getContext(), 8f),
                        wxX - gap - cityW);
                canvas.drawText(weatherText, cityX, baseline, paint);
                canvas.drawText(weatherLine, wxX, baseline, paint);
            } else {
                float cityX = locationCenterX >= 0f
                        ? locationCenterX - cityW / 2f
                        : getWidth() - cityW;   // 未测量时退回旧口径（贴右缘）
                canvas.drawText(weatherText, cityX, baseline, paint);
            }
        }
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            tapDownX = event.getX();
            tapDownY = event.getY();
            tapMoved = false;
        } else if (action == MotionEvent.ACTION_POINTER_DOWN
                || (action == MotionEvent.ACTION_MOVE && (Math.abs(event.getX() - tapDownX) > tapSlop
                || Math.abs(event.getY() - tapDownY) > tapSlop))) {
            tapMoved = true;
        }
        // 只有单击触发关联；短拖、纵拖和多指不能在抬手时误开应用。
        if (action == MotionEvent.ACTION_UP && tapMoved) {
            MotionEvent cancel = MotionEvent.obtain(event);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.onTouchEvent(cancel);
            cancel.recycle();
            return true;
        }
        return super.onTouchEvent(event);
    }

    private void openAssociatedApp() {
        Context context = getContext();
        String pkg = Prefs.timePackage(context);
        if (!pkg.isEmpty()) {
            if (!AppRepository.launchPackage(context, pkg)) {
                Toast.makeText(context, "关联的时间应用无法打开，请到组件设置→时间设置重新关联", Toast.LENGTH_SHORT).show();
            }
            return;
        }
        try {
            SettingsActivity.open(context);
        } catch (Exception ignored) {
            Toast.makeText(context, "无法打开桌面设置", Toast.LENGTH_SHORT).show();
        }
    }

    private void go(boolean home) {
        Context context = getContext();
        // m650：点导航按钮启动导航后延迟回桌面（与点地图位同节奏）。
        // 没真正拉起导航（没设地址/没地图）时返回 false，才走下面的提示，且不回桌面。
        if (NavReturnHome.goThenHome(context, home)) return;
        Toast.makeText(context, home ? "未设置「家」，也没有可用地图" : "未设置「公司」，也没有可用地图",
                Toast.LENGTH_SHORT).show();
    }

    private final class TimeStage extends ViewGroup {
        private final TimeCardSizing.Result geometry = new TimeCardSizing.Result();
        private boolean wasVisible, wasDial;
        /** 本次测量给出的时钟盒，-1 = 尚未测量。 */
        private int clockBoxW = -1, clockBoxH = -1;
        /** m134：数字档天气列的左缘（比时钟盒更靠左，吃掉时钟右侧的空白），-1 = 未加宽。 */
        private int weatherBoxLeft = -1;
        /*
         * m482：小卡档天气图标「跟随摘要行」的延后落地标记。
         *
         * <h4>为什么要延后</h4>
         * 图标垂直位置要对齐摘要行中线，而摘要行的实算位置在 onLayout 后半段
         * 才求出。原来直接用 compute 的近似值 → 拖动时图标与温度串各跑一套，
         * 用户看到「天气图标在乱滑」。改成先记标记、算完再落地即可同源。
         *
         * <h4>为什么存这几个标量而不是对象</h4>
         * onDraw/onLayout 每帧都会走到这里，2G 红线要求零分配。
         * 四个 float 是基本类型字段，赋值不产生任何对象。
         */
        private boolean pendingWeatherFollowRow;
        /*
         * m483：三个 pending 标量已删 —— 图标垂直位置改成
         * `rowMid − weather.getHeight()/2`，只用 View 自身高度即可，
         * 不再需要 iconTop/iconSide/weatherScale（那是"按左上角算"留下的）。
         */
        /*
         * m250：这里删掉了三样东西 —— TimeCardSizing.Lane lane（m115 导航态横向
         * 分配）、boolean navCompact（数字档 + 导航的小卡档标记）、Runnable navPing
         * （导航进出触发 requestLayout）。它们全部服务于「导航卡画在时间卡内部」，
         * 导航搬进独立 NavPanelView 后时间卡不再随导航态变几何，留着就是永远不动的
         * 死状态。上面 clockBoxW 的注释也顺手改准了（它不再是"导航卡按它排"）。
         */

        TimeStage(Context context) {
            super(context);
            setClipChildren(true);
            addView(clock, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            addView(summary, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            addView(nav, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            addView(weather, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            addView(apps, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec), height = MeasureSpec.getSize(heightSpec);
            float density = Math.max(1.75f, getResources().getDisplayMetrics().density);
            /*
             * m434：样式取自 Prefs（三档自选），不再由卡高自动决定。
             * dial / mini 两个档位字段现在由 TimeCardSizing 按 style 填，
             * 下面所有 setXxx(geometry.xxx) 的调用因此不用改。
             */
            TimeCardSizing.compute(width, height, density,
                    Prefs.timeAppsEnabled(getContext()), Prefs.timeNavEnabled(getContext()),
                    Prefs.clockStyle(getContext()), geometry);
            clock.setDialMode(geometry.dial);
            /*
             * m443（用户「第一个样式我需要居中数字时间」）：数字档也走居中。
             *
             * ClockWidget 的 timeX 逻辑是 `centerTime && !showDate ? 居中 : 0`，
             * 而本卡一直 setShowDate(false)（日期由摘要行画），所以这一个布尔
             * 就是数字档水平居中的开关。原来传 geometry.dial，等于只有表盘档居中，
             * 数字资恒左对齐 —— 用户看到的就是"数字贴在左边"。
             *
             * m444：小卡档不居中 —— 用户要「左上角时间」。
             *
             * m475（用户「样式三是左时间右天气，现在时间居中了不对」）：
             * **恢复 m444 的口径**，小卡档时间贴左。
             *
             * <h4>m473 为什么错</h4>
             * m473 依据「日期搬到数字下方后没有并排对象」推断时间也该居中，
             * 但样式三的版式一直是「**左时间、右天气**」—— 时间与天气是横向
             * 两端的关系（与 m444 的「左上角时间、右上角天气」同一构图），
             * m469 只是把日期从右侧挪到了下方，时间与天气的两端构图没变。
             * 时间一居中，右上的天气还在贴右，左半边就空了出来 —— 用户看到的
             * 就是"时间居中了不对"。
             */
            clock.setCenterTime(!geometry.mini);
            /*
             * m353（用户「时间小卡把日历一行加回」，选定「放弃锁字号，小卡
             * 全档显示日期」）：**关闭小卡档的字号锁**。
             *
             * m349 这里传的是 geometry.mini，理由是小卡已把日期行让出去、
             * 省下的空间正好保住 64sp。现在日期行加回来了，小卡档里
             * "64sp 时间 + 22dp 日期 + 6dp 缝" 共需 102.9dp，而这一档的下限是
             * 44dp —— 锁字号就等于让日期永远没有位置。
             *
             * 所以传 false：字号回到"按可用盒高挑档"的旧口径
             * （ClockWidget.fitDiscreteSize 的 64/56/48 三档），矮卡自动降档，
             * 日期行始终有位置。信息的完整性优先于字号固定。
             *
             * 注意：clockHeight 已在 TimeCardSizing 里扣掉摘要行与缝，
             * 绘制层拿到的就是真实可用高度，降档不会压到日期上。
             */
            clock.setLockFullSize(false);
            /*
             * m356（用户「时间行不再缩小 / 间距过大 / 紧贴后仍不缩小」）：
             * 数字档字号按时钟盒高连续填满，不再只在 64/56/48sp 三档跳。
             * 表盘档走自己的 drawBigDial 字号口径，不受此影响。
             */
            clock.setFillBox(!geometry.dial);
            /*
             * m368（用户「时间小卡时间数字过大，缩小一半且后续不再缩放，
             * 小卡只剩位移动画」）：小卡档字号折半并恒定，只有内容位移。
             *
             * 必须传 geometry.mini 而不是在这里再判 height < 106dp：mini 是
             * TimeCardSizing 算出来的同一份判据，重算一遍等于埋第二个真相源，
             * 改阈值时忘一处就会错位。
             */
            clock.setMiniCard(geometry.mini);
            /*
             * m434：ClockWidget 只认"画不画表盘"这一个布尔。
             * 三档里只有 DIAL_DIGITS 要画盘，DIGITAL 与 MINI 都走数字绘制路径
             * （MINI 与 DIGITAL 的差别在排版与字号，由 geometry.mini 单独控制）。
             */
            clock.setDigitalTime(!ClockStyle.isDial(Prefs.clockStyle(getContext())));
            /*
             * m444：摘要行的排法也按档分。
             *
             *  · 数字时间 / 表盘档：居中排（日期 · 图标 · 晴/5°）。
             *  · 时间小卡：**两端排**（日期贴左）。用户要的是「左下角日期」，
             *    而小卡的天气已经在右上角，居中行里再放一枚图标 + 天气串
             *    就是同屏两份，版式也不再是"左上时间 / 右上天气 / 左下日期"。
             */
            summary.setSplitMode(geometry.mini);
            /*
             * m465：小卡档摘要行 = 右侧竖排两行（日期上、星期下）。
             *
             * 与 setSplitMode 并存不冲突：splitMode 决定「不走居中单行」，
             * twoLineDate 决定「走两行竖排」。数字档只开 splitMode（横排
             * 日期+城市），mini 档两个都开、由 twoLineDate 优先接管绘制。
             *
             * 第一行必须传 tinyDate（"12/12"）而不是 shortDate（"12/12 周六"）：
             * 第二行 weekText 已经单独画了星期，第一行再带一遍就成了
             * "12/12 周六 / 周六" 的重复，且第一行过长顶到时间上。
             * 参考图是第一行纯日期、第二行纯星期，二者不重叠。
             * setTwoLineDate 内部的宽度降级仍以 mDay=tinyDate 为末级兜底。
             */
            /* m470：小卡档传带年份串「2026/12/12」；降级兜底仍是 tinyDate。 */
            summary.setTwoLineDate(geometry.mini, weekLine, yearDate, tinyDate);
            // 三卡末列可缩到120dp外框；宽度不足时保留方向图形，不能让两组文字挤出胶囊。
            float labelWidth = Math.max(Ui.dp(getContext(), 132),
                    Ui.sp(getContext(), 13) * 4f + Ui.dp(getContext(), 44));
            nav.setMode(width >= labelWidth ? NavButtonsWidget.MODE_PILL : NavButtonsWidget.MODE_ICON);
            if (summaryWidth != width) {
                summaryWidth = width;
                updateSummary();
            }
            /*
             * m115（用户：「导航卡片和最小模式时间卡片冲突」）：数字档一进导航，
             * 这张卡的主角就是导航卡，「左时钟 0.68 宽 + 右天气图标」的排法必须
             * 让位。旧口径在这里恒按 0.68 宽量时钟、再整体缩到 0.5 —— 导航卡
             * 被塞进左侧三分之一还缩成小字，右边白占着天气文字位，摘要行又贴在卡底
             * 与导航下段叠成一团。现在：宽度按 navLane 分配（留得出图标列才留），
             * 高度吃满整卡（navSpace 之外），绘制按真实像素不缩。
             */
            /*
             * m250：导航态让位整段撤掉。
             *
             * 这里原来有：navOn = NavCardStore.active()、navCompact = navOn && !dial、
             * clock.setNavCompact(navCompact)、导航态走 TimeCardSizing.navLane() 把时钟
             * 压到 190dp 下限并在右侧留图标列、整卡高度吃满 navSpace。那是"导航卡画在
             * 时间卡内部"时代的让位逻辑 —— 导航卡已经是独立的 NavPanelView，由父布局
             * 在时间卡上方开一块自己的区域，时间卡这侧不该再为它改任何几何。
             *
             * 用户明确要求「时间卡保留原有时钟/日期/天气」「时间卡被缩小时导航卡保持
             * 独立显示，不许为显示导航卡强行恢复或扩大时间卡」—— 现在导航在不在，
             * 时间卡的几何完全一样。
             */
            cardDial = geometry.dial;
            refreshSummaryWeather();
            int clockWidth, clockHeight;
            if (geometry.dial) {
                clockWidth = width;
                clockHeight = Math.round(geometry.clockHeight);
            } else if (geometry.mini) {
                /*
                 * m462（用户给了参考图「样式三改为如图」）：小卡档时钟盒改成
                 * **整卡宽**，时间左对齐。
                 *
                 * <h4>为什么不再是 0.68</h4>
                 *
                 * 0.68（MINI_CLOCK_W_RATIO）是 m444「左上时间 / 右上天气 /
                 * 左下日期」三件套定的 —— 那时右边一列要留给天气图标。
                 * 参考图里天气移到**顶部**、日期移到**右侧下方**，中间那条
                 * 横带整条都属于时间，再留 32% 只会把大数字挤小。
                 *
                 * <h4>为什么不需要怕和右侧日期重叠</h4>
                 *
                 * 时间是左对齐（centerTime=false），墨迹从 x=0 起往右画、
                 * 「21:07」在 12sp 那儿量的宽度远不到卡宽 60%；右侧日期贴右缘
                 * 右对齐。两者在横向上不争同一片区域（见 setTwoLineDate 的
                 * 宽度降级：真放不下时日期自己退成空串，不会盖到时间上）。
                 */
                clockWidth = width;
                /*
                 * m495（用户「日历一行不应该随着卡高乱走」）：盒高钉在
                 * **idealClockHeight**（= clamp(卡宽×0.6, 80dp, 224dp)，
                 * 只由卡宽决定），不用 `geometry.clockHeight`。
                 *
                 * <h4>为什么必须是 ideal 而不是 clockHeight</h4>
                 *
                 * clockHeight = min(ideal, 可用高度)，可用高度随卡高涨，
                 * 盒子就跟着长；盒内居中的墨迹与它下方的日期块一起下移。
                 * 实测卡高 297→446（+149px），摘要行从 155 漂到 180。
                 * ideal 与卡高完全无关，是唯一真正的不变量。
                 *
                 * <h4>矮卡靠谁兜底</h4>
                 * onLayout 里的 `hi` 钳制已经会在装不下时把日期块让位
                 * （m485 那条），不需要盒子先缩。时钟盒保持 ideal，
                 * 超出卡底的部分被 Canvas 裁掉 —— 用户要的是日期稳定。
                 */
                clockHeight = Math.round(Math.max(0f, geometry.clockHeight));
            } else {
                /*
                 * m443（用户「第一个样式我需要居中数字时间」）：数字档时钟盒从
                 * 「卡宽 ×0.68」改成**整卡宽**。
                 *
                 * 0.68 是 m134 为「左边数字、右边天气图标」两端排法定下的：
                 * 时钟盒只要装得下数字，右边剩下的 32% 全给天气列。现在用户要
                 * 时间居中，这个前提就反了 —— 盒子只占左边 68%，即使 ClockWidget
                 * 在盒内居中，视觉中心也落在卡宽的 34% 处，不是 50%。
                 *
                 * 字号不受影响：ClockWidget 的字号只按**盒高**算（m302 明确
                 * "把宽度从字号计算里彻底摘出去"），改宽不变字，只改水平位置。
                 */
                clockWidth = width;
                clockHeight = Math.round(geometry.clockHeight);
            }
            clockBoxW = clockWidth;
            clockBoxH = clockHeight;
            /*
             * m134（用户「加大时间小卡片模式下的天气」）：数字档整块按半尺寸绘制，
             * 天气列又只剩卡宽 32%，「阴/19°」这种 5~6 字串算下来只有 20sp 上下、
             * 落到屏幕上约 10px 高。大时间数字的墨迹只占时钟盒左侧一小半，右边
             * 大片是空的，所以让天气列左缘往时钟盒里吃一截卡宽——列变宽才能把
             * 字号抬起来。右缘仍贴卡右缘，天气与下方定位城市继续共用同一条竖轴；
             * 表盘档（整宽时钟、天气不可见）与导航态（要按 navLane 让位）不加宽。
             * m136（用户「天气列加宽」）：比例 0.10 → 0.26，且字号上限跟着抬到
             * 26sp（见 WeatherHeaderPolicy.CARD_LINE_MAX_SP）。只加宽不抬上限是零变化：
             * 文字中心由列右缘与方形内容区反推，和列左缘无关，实机上只会白挪。
             */
            int weatherLeft = clockWidth;
            if (!geometry.dial) {
                /*
                 * m462：小卡档天气改到**顶部整行、左对齐**（参考图）。
                 *
                 * 原来 cardWeatherLeft 把小卡天气列顶到右侧 0.42W 处，那是
                 * 「右上角天气」三件套的排法。参考图里天气在时间**上方**单独
                 * 一行、靠左，所以左缘归 0、宽度吃满整卡 —— 位置由 onLayout
                 * 的 top 而不是 left 决定。
                 */
                weatherLeft = geometry.mini
                        ? 0
                        : WeatherHeaderPolicy.cardWeatherLeft(clockWidth, width);
            }
            weatherBoxLeft = weatherLeft;
            int exactWidth = MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY);
            clock.measure(MeasureSpec.makeMeasureSpec(clockWidth, MeasureSpec.EXACTLY), exact(clockHeight));
            /*
             * m486（用户「天气图标好好修」）：天气 View 的测量尺寸按档分两种语义，
             * 不再"整卡宽 + 缩放"一刀切。
             *
             * <h4>小卡档：View 就是图标本身</h4>
             * 测成边长 {@code D = weatherDiameterPx(clock.timeInkHeight())} 的正方形，
             * 缩放恒为 1。于是图标占据的矩形就是布局矩形，位置不再需要
             * {@code viewW×scale} 反推 —— 这是 m483~m485 反复算错的根源。
             *
             * <p><b>为什么必须放在 {@code clock.measure()} 之后</b>：
             * {@code timeInkHeight()} 由 ClockWidget.applyMetrics() 在
             * onSizeChanged 里按最终盒高挑完字号后才确定。放到前面会拿到上一帧
             * 的字号，图标尺寸与时间墨迹对不上（正是"拖动时乱飞"的机理）。
             *
             * <h4>数字档/表盘档：保持原语义</h4>
             * 它们用 {@code weatherScale}（0.68 / 1）与温度串并排，View 宽 = 剩余列宽。
             * 那条路径没有报告过问题，不动它，避免牵连已稳定的版式。
             */
            if (geometry.mini) {
                float inkH = clock.timeInkHeight();
                int weatherSide = Math.max(0, Math.round(weatherDiameterPx(inkH)));
                weather.measure(MeasureSpec.makeMeasureSpec(weatherSide, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(weatherSide, MeasureSpec.EXACTLY));
            } else {
                weather.measure(MeasureSpec.makeMeasureSpec(width - weatherLeft, MeasureSpec.EXACTLY),
                        exact(clockHeight));
            }
            summary.measure(exactWidth, exact(geometry.summaryHeight));
            nav.measure(exactWidth, exact(geometry.navHeight));
            apps.measure(exactWidth, exact(geometry.appsHeight));
            setMeasuredDimension(width, height);
        }

        @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            int width = right - left;
            /*
             * m482：摘要行顶**提前声明**在 onLayout 开头。
             *
             * <h4>为什么必须提前</h4>
             * 天气图标的垂直位置要跟摘要行中线对齐（用户报的「天气图标在乱滑」
             * 就是因为它追的是 compute 的近似值），而摘要行的实算位置在本方法
             * 后面的分支里才求出。把声明提到开头，后面的天气段就能读到刚算好的
             * 真值，两处共用同一份位置，不会再各跑一套。
             *
             * 初值 -1 表示「尚未算出」：天气段据此判断要不要跟（-1 时退回旧口径）。
             */
            int summaryTop = -1;
            int clockWidth = clockBoxW >= 0 ? clockBoxW : width;
            /*
             * m496（用户「时间会被裁剪了」）：盒高回到 m492 的口径 ——
             * `clockHeight = min(idealClockHeight, 可用高度)`。
             *
             * <h4>m495 错在哪</h4>
             *
             * m495 为了「日历不随卡高乱走」，把盒高一律钉成 `idealClockHeight`。
             * 卡高 112 时盒子仍是 229，时钟画在 0..229 而卡片只到 112 ——
             * **下 117px 被直接裁掉**，时间只剩上半截。
             *
             * <h4>为什么 clockHeight 同时解决两件事</h4>
             *
             * <pre>
             *   clockHeight = min(idealClockHeight, 可用高度)
             * </pre>
             * 卡高够大时 = ideal（日期稳），卡矮时变小（时钟不被裁）。
             * min 本身已经覆盖两种情形，不需要二选一。
             *
             * <h4>那 m495 之前"日期乱走"的真凶是谁</h4>
             *
             * 不是 clockHeight，是盒高用了 `miniAnchorBoxPx`：
             * <pre>
             *   miniAnchorBoxPx = min(ideal, cardH − navSpace)
             * </pre>
             * 卡高每涨 1px 它涨 1px、连 ideal 都不认，所以卡高 218→446 时
             * 盒子 218→446，日期跟着漂。换回 clockHeight 后卡高 ≥ ideal 就锁死，
             * 漂移消失。
             */
            int clockHeight = clockBoxH >= 0 ? clockBoxH
                    : Math.round(Math.max(0f, geometry.clockHeight));
            clock.layout(0, 0, clockWidth, clockHeight);
            int weatherLeft = weatherBoxLeft >= 0 ? weatherBoxLeft : clockWidth;
            /*
             * m462：小卡档天气排在**顶部**、高度只占天气行而不是整卡。
             *
             * 参考图里天气是时间上方的一条，不是与时间同高的一列。给整卡高
             * 会让 WeatherWidget 落进"正常排法"（图标贴顶/温度居中/现象贴底），
             * 三块散件被拉到整卡高度上 —— 正是它类注释里 m156 那段踩过的坑。
             * 按 MINI_WEATHER_ROW_DP 给一条，它会走紧凑排法、整组居中。
             */
            int weatherTop = 0;
            /*
             * m486（用户「天气图标好好修」）：小卡档的天气 View 是
             * **边长 = 图标直径的正方形**（在 onMeasure 里定死），这里只需
             * 给它一个布局矩形；真实位置在该分支的 onLayout 末尾按
             * 「时间右缘 / 摘要行中线」一次性 layout 到位。
             *
             * <p>数字档/表盘档仍是「整列 × clockHeight」，保持原语义。
             */
            int weatherBottom = geometry.mini
                    ? weather.getMeasuredHeight()
                    : clockHeight;
            weather.layout(weatherLeft, weatherTop,
                    geometry.mini ? weatherLeft + weather.getMeasuredWidth() : width,
                    weatherBottom);
            /*
             * m356（用户「时间行不再缩小 / 间距过大 / 紧贴后仍不缩小」）：
             * 数字档取消 0.5 整块缩放，改 1:1 真实绘制。
             *
             * 旧口径 scale=0.5 时，时钟盒布局高 H，墨迹只画到 0.5H，而日期行
             * 按整盒 H 摆位 —— 中间多出 0.5H 的死空气，就是「间距过大」；字号
             * 又被 64sp 钳住，视觉恒定 40px，就是「时间不缩小」。
             *
             * 改成 1:1 后，字号按盒高连续填满（ClockWidget.fillBox），墨迹底
             * 正好压在盒底，日期 gap 才是真实值。天气比例另按盒高重算（见下）。
             */
            /*
             * m486（用户「天气图标好好修」）：**把图标尺寸落到布局尺寸上，
             * 彻底取消 setScaleX/Y**。
             *
             * <h4>为什么这是根因，而不是又一次调系数</h4>
             * 这条链路上连续三个批次都栽在同一件事：天气 View 被设成
             * 「整卡宽 × clockHeight」再用 setScale 缩到目标直径，于是
             * 「View 宽 ≠ 图标宽」，每次定位都要反推缩放量：
             *
             * <pre>
             *   m484 误以为缩放围绕中心 → 算出 translationX=256，可见右缘 519.69
             *        （卡宽仅 382）→ 图标整个跑到卡外；
             *   m485 又按中心换算位置 → 日期行补 ty、图标按时间右缘错开，
             *        但可见区始终要靠 viewW×scale 反推 → 矮卡上仍压字。
             * </pre>
             *
             * 真正的事实是：{@code weather.setPivotX(0f); setPivotY(0f);}
             * —— **缩放支点在左上角**，可见区是
             * {@code [tx, tx + viewW×scale] × [ty, ty + viewH×scale]}。
             * 只要还在缩放，位置换算就永远多一层，且 scale 随卡高变
             * （{@code scale = 墨迹×1.3 / min(w,h)}），拖动时必然抖。
             *
             * <h4>新口径：View 就是图标</h4>
             * 直接把天气 View 的**测量/布局尺寸**设成目标直径 {@link #weatherDiameterPx()}，
             * 缩放恒为 1。于是：
             * <pre>
             *   图标占据 [weatherLeft, weatherLeft + D] × [weatherTop, weatherTop + D]
             *   位置 = 纯布局坐标，零换算、零反推
             * </pre>
             * WeatherWidget 的 conditionOnly 分支本来就是「画满 View」
             * （{@code half = min(w,h)/2}、圆心在 (w/2, h/2)），所以 D×D 的
             * 方形画布下图标直径恰好等于 D —— 尺寸语义从此只有一处真源。
             */
            float contentScale = 1f;
            /*
             * m345（用户「放大天气图标一些」）：天气块的缩放比与时钟**分开**。
             *
             * 为什么不能只改 WeatherWidget 里的系数：宿主给它的可视区就是
             * `min(w,h) × contentScale`，而 TimeCard 是 `setClipChildren(true)`
             * —— 图标一旦比可视区大就被切掉。m301 的写法（half = min(w,h)×0.28）
             * 直径只有可视区的 56%，所以看着小。
             *
             * 现在 WeatherWidget 改成「画满 View」（直径 = min(w,h)），于是
             * 最终显示直径 = min(w,h) × 本比例。要让显示直径达到目标，
             * 只需把本比例设成目标值与 min(w,h) 的比。
             *
             * 数值来源（m301 实测，1280×720 数字档）：
             *   时钟 "09:22" 墨迹高 40px；m301 图标显示直径 28px（= 70%）
             *   反推 WeatherView 的 min(w,h) = 28 / 0.28 = 100px
             *
             * 用户要「图标 ≈ 时钟墨迹的 85%」→ 目标直径 34px
             *   → 本比例 = 34 / 100 = 0.34
             *
             * 同时 0.34 让图标直径（34px）正好等于可视区（100 × 0.34 = 34px）：
             * 填满、零溢出、不被 setClipChildren 裁。
             */
            /*
             * m356：数字档 contentScale 从 0.5 改 1:1 后，时钟墨迹从约 40px 长到
             * ~80px（盒高连续填满）。天气 View 的 min(w,h) 没变（仍 = clockHeight），
             * 旧 0.34 的显示直径 ~32px 只占新墨迹的 40%；按原设计「≈时钟墨迹 85%」
             * 反推，新比例约 0.68（94×0.68≈64px ≈ 80×0.8）。表盘档不受影响。
             */
            /*
             * m476（用户「天气图显示很小」）：小卡档的 weatherScale 改成**按时间
             * 墨迹反推**，不再写死 0.68。
             *
             * <h4>为什么写死 0.68 会小</h4>
             * WeatherWidget 的显示直径 = `min(w,h) × weatherScale`。
             * 旧实现把天气 View 压成 22dp 条带（39px），于是
             * min(382, 39) = 39，直径只有 39×0.68 = 26.5px ——
             * 系数没错，是 min() 被条带高度锁死了。
             *
             * 条带去掉后 min() 变成卡宽（382px），再乘 0.68 会变成 260px 的
             * 巨型图标。所以比例必须跟着「实际画布短边」重算，让最终直径
             * 落在 m301/m356 定下的「≈时钟墨迹 85%」这个档位上。
             *
             * <pre>
             *   目标直径 = timeInkHeight × 0.85
             *   weatherScale = 目标直径 / min(viewW, viewH)
             * </pre>
             *
             * 表盘档不受影响（仍是 1f，图标直径由盘面构图决定）。
             */
            /*
             * m486（用户「天气图标好好修」）：小卡档 **weatherScale 恒为 1**。
             *
             * <h4>为什么彻底不缩</h4>
             * 图标的目标直径已经在 onMeasure 里落成天气 View 的布局边长
             * （{@link #weatherDiameterPx(float)}），View 本身就是图标。
             * 再叠一层 setScale 只会让「View 矩形」与「可见图标矩形」不重合，
             * 逼着后面所有定位代码去反推 {@code viewW×scale} ——
             * m483/m484/m485 三次错位全部源于这层多余的换算。
             *
             * <h4>数字档/表盘档为什么还是 0.68 / 1</h4>
             * 那两档的天气是「与温度串并排的一列」，View 宽 = 剩余列宽，
             * 图标要在这个列宽里缩到合适大小，语义不同、也从未报过错。
             * 不动它，避免牵连已稳定的版式。
             */
            float weatherScale = geometry.mini ? 1f : (geometry.dial ? 1f : 0.68f);
            // m132：数字档天气列中心（卡片本地坐标），摘要行定位城市按它居中。
            float weatherCenterX = -1f;
            clock.setPivotX(0f);
            clock.setPivotY(0f);
            clock.setScaleX(contentScale);
            clock.setScaleY(contentScale);
            weather.setPivotX(0f);
            weather.setPivotY(0f);
            // m345：天气用自己的 weatherScale，不跟时钟的 contentScale
            weather.setScaleX(weatherScale);
            weather.setScaleY(weatherScale);
            if (geometry.dial) {
                clock.setTranslationY(0f);
                weather.setTranslationX(0f);
                weather.setTranslationY(0f);
            } else {
                /*
                 * m443（用户「第一个样式我需要居中数字时间」）：数字档垂直居中，
                 * 不再贴卡顶。
                 *
                 * 原来这里传的是 `topInset(8dp) - inkTop`，即"墨迹顶对齐到离卡顶
                 * 8dp 处"。用户要的是居中，可用区间是**日期行以上那一带**：
                 *
                 *   bandH = 卡片净高 − 底端带（apps/nav）− 日期行高 − 间距
                 *
                 * 为什么不是整卡居中：下方还有日期行，按整卡居中会让整组内容
                 * 整体下移、上半截空出一大块，看起来仍像时间偏上。
                 *
                 * 区间比墨迹还小时（卡被压得极狠）由 clockTranslationY 兜底成贴顶 ——
                 * 时间优先完整，日期行自己走 alpha 让位。
                 *
                 * m444：**小卡档回到贴左上**。用户要「左上角时间右上角天气
                 * 左下角日期」，时间必须在左上角而不是垂直居中 —— 这本来就是
                 * m301/m368 小卡档的口径（墨迹顶对齐到离卡顶 8dp）。
                 */
                float ty;
                if (geometry.mini) {
                    /*
                     * m476（用户「但是时间不是垂直居中」）：小卡档时间改为
                     * **在可用带里垂直居中**，与数字档同一口径。
                     *
                     * <h4>原来为什么偏</h4>
                     * m462 把墨迹顶对齐到「8dp + MINI_WEATHER_ROW_DP(22dp)」，
                     * 那 22dp 是给**顶部独立一行的天气**让的位。m475 起天气已
                     * 改成右对齐、与时间同一横排（用户「左时间右天气」），
                     * 顶部那 22dp 变成纯空白，等于把时间凭空下推 22dp。
                     * 实测 112px 卡：墨迹顶 52.5px、底 106.83px、下方只剩 5.17px，
                     * 时间被压到卡底；而真正居中的顶应是 (112−54.33)/2 = 28.84px。
                     *
                     * <h4>现在用哪个真值</h4>
                     * 用 TimeCardSizing 一次算好的 geometry.digitalTy ——
                     * 它与 summaryTop（日期块贴墨迹下方）出自**同一次计算**，
                     * 两处不可能各算一套（m463 就是两套口径差出 36px）。
                     */
                    ty = geometry.digitalTy;
                } else {
                    /*
                     * m463（用户「以样式二表盘尺寸盒子为准，样式一让日历紧贴
                     * 数字时间下方，而且在盒子中居中」）。
                     *
                     * 平移量直接用 TimeCardSizing 算好的 geometry.digitalTy ——
                     * 它与 summaryTop 是**同一次计算**里的一对值：
                     *
                     * <pre>
                     *   digitalTy  = 把数字从"盒内居中"移到"数字+日历整块居中"
                     *   summaryTop = 墨迹底（含 digitalTy）+ 间距
                     * </pre>
                     *
                     * 以前这里自己调 ClockCenteredLayout.clockTranslationY 算，
                     * 而 summaryTop 在 TimeCardSizing 里另算一套 —— 两套口径
                     * 一个按连续字号（103px）、一个按离散满档（80.6px），
                     * 数字上提了日历却没跟，缝被拉开约 36px。
                     * 现在两处共用 digitalTy，缝与居中同时成立。
                     */
                    ty = geometry.digitalTy;
                }
                clock.setTranslationY(ty);
                float viewW = weather.getWidth();
                float iconSide = Math.min(viewW, weather.getHeight());
                // 天气文字按自己的方形内容区定位，不能把容器里的留白算作可见间距。
                float iconLeft = (viewW - iconSide) / 2f;
                float iconTop = (weather.getHeight() - iconSide) / 2f;
                /*
                 * 2026-11-07 参考野菜时间卡：天气块贴卡右缘、与数字同排（半尺寸垂直
                 * 居中于墨迹），不再紧跟数字墨迹——日期行回归卡底后顶部一排
                 * "时间在左、天气在右"才是工整的两端。
                 * m134：列左缘改由 weatherLeft 决定（数字档向左加宽 10% 卡宽），
                 * 平移量同样按列左缘推，右缘仍停在卡右缘内 8dp。
                 *
                 * m484：小卡档要按**可见右缘**反推（见下方 mini 分支）。这里
                 * 的默认值只服务数字档/表盘档 —— 它们 weatherScale=0.68/1 且
                 * View 宽就是图标列宽，老公式在那里成立，不动。
                 */
                float weatherX;
                if (!geometry.mini) {
                    // 数字档/表盘档：沿用原口径（View 宽就是图标列宽）。
                    weatherX = width - Ui.dp(getContext(), 8) - weatherLeft
                            - (iconLeft + iconSide) * weatherScale;
                } else {
                    /*
                     * m485：小卡档的 weatherX **一律**在下方统一按"时间右缘 + 间距"
                     * 重算（见 wxLine 之后那段）。这里给 0 占位，避免两处各写
                     * 一套口径 —— 之前正是这里先按"可见右缘"算一次、下面又按
                     * "时间右缘"算一次，才会出现首帧/次帧位置不同的"乱飞"。
                     */
                    weatherX = 0f;
                }
                /*
                 * m476（用户「温度与图标同一排（右侧）」）：小卡档图标要排在
                 * 温度串**左侧**，与它组成「🌤 阴/-3°」一组、整组贴右。
                 *
                 * <h4>为什么不能各自贴右</h4>
                 * 温度串由 TimeSummary 右对齐贴卡右缘画，图标若也贴右，
                 * 两者必然重叠在同一处 —— 那正是用户报的「没有显示温度」。
                 * 把图标让到温度左侧，两者才拼成一组。
                 *
                 * <h4>宽度从哪来</h4>
                 * 温度串是 splitPaint 12sp 画的，这里用同一个画笔实测宽度，
                 * 不猜字符数（中文/符号宽度差异大）。
                 */
                String wxLine = weather.conditionLineForSummary();
                if (geometry.mini) {
                    /*
                     * m486（用户「天气图标好好修」）：小卡档图标位置 = **纯布局坐标**。
                     *
                     * <h4>与前三版的根本区别</h4>
                     * 之前（m483/m484/m485）图标是「整卡宽的 View 缩到 D」，
                     * 可见区要靠 {@code viewW×scale} 和 pivot 反推。而 pivot 实际
                     * 是左上角（{@code setPivotX(0f)}），那些"中心缩放"的公式
                     * 从根上就错，于是：
                     *
                     * <pre>
                     *   m483 垂直按中心算 → 实测偏下 71.19px；
                     *   m484 水平按中心算 → 可见右缘 519.69，溢出卡宽 137.7px；
                     *   m485 半修：位置对了，但 scale 仍随卡高变（矮卡 0.65 / 高卡 0.38）
                     *        → 图标尺寸与位置相互牵制。
                     * </pre>
                     *
                     * 现在天气 View 的测量边长就是图标直径 D（onMeasure 里定死）、
                     * 缩放恒 1，所以可见区 ≡ View 矩形，位置直接写：
                     * <pre>
                     *   左缘 x = timeRight + gap            ← 与时间数字水平错开
                     *   上缘 y = 摘要行中线 − D/2           ← 与温度串同一行
                     * </pre>
                     * 没有任何 ×scale / ÷2 的换算，也就不再有反推错误。
                     *
                     * <h4>放不下怎么办</h4>
                     * 先保证右缘不出卡（`卡宽 − 8dp`）；若卡窄到连「时间 + 图标」
                     * 都装不下，则让图标压在时间上而不是跑出卡外 —— 用户 m485
                     * 已明确「不缩，允许压字」。真正的出界（画到邻居卡片上）才是硬错误。
                     */
                    int iconD = weather.getMeasuredWidth();
                    float gapPx = Ui.dpf(getContext(), WEATHER_GAP_DP);
                    float edgePx = Ui.dp(getContext(), WEATHER_EDGE_DP);
                    /*
                     * m488（用户确认版式「图标在上、温度在下」）：小卡档天气改成
                     * **上下排**——图标在温度串正上方，两者共用一条右对齐竖轴。
                     *
                     * <h4>前一版错在哪（用户「图标压在温度文字上」）</h4>
                     * m487 把图标与温度排成同一横排，左缘按「温度左缘 − 间隙 − 图标」
                     * 反推。但摘要行右对齐画温度串用的是 `卡宽 − 文字宽`，
                     * 而图标插进那段区间后温度串仍按原右缘画 —— 像素实测
                     * 图标 1172..1210、温度残留 1213..1224，图标直接压住了文字，
                     * 并把文字挤出卡片右缘。
                     *
                     * <h4>上下排后为什么不会互相压</h4>
                     * 两者 y 区间彻底分离：图标占温度行**上方**，
                     * 用墨迹底到摘要行顶之间的空白带（本卡实测 74.8px），
                     * 温度仍在摘要行里画。x 方向只共用右缘，无需再算间隙。
                     *
                     * <h4>水平怎么定</h4>
                     * 右对齐到温度串右缘（= 卡宽 − 8dp），图标整体落在右段，
                     * 与「日期在左、天气在右」的既有构图一致。
                     */
                    Paint rowP = summary.getPaint();
                    float wxTextW = wxLine.length() > 0 ? rowP.measureText(wxLine) : 0f;
                    /*
                     * m489（用户「天气图标和天气文字水平居中」）：图标中心 =
                     * 天气串中心，两者竖轴重合。
                     *
                     * <h4>为什么右缘不能减 8dp</h4>
                     * 天气串由 TimeSummary 自己画，那行是
                     * <pre>
                     *   canvas.drawText(weatherLine, getWidth() − wxW, base1, wxP);
                     * </pre>
                     * 即右缘**恰好等于卡宽**，没有留 8dp 边距。我先前按
                     * 「卡宽 − 8dp − 文字宽/2」算中心，比实际右缘偏左 24.5px，
                     * 像素实测图标中心 1201 vs 天气文字中心 1236，正好差这个量级。
                     *
                     * 现在直接按同一支画笔的实测宽度、同一个右缘算：
                     * <pre>
                     *   文字中心 = 卡宽 − wxTextW/2
                     *   图标左缘 = 文字中心 − iconD/2
                     * </pre>
                     * 两个 measureText 用的是同一支 splitPaint（12sp），
                     * 与 TimeSummary 绘制时完全同源，不会各算一套。
                     */
                    float textCx = wxTextW > 0f
                            ? width - wxTextW / 2f
                            : width - iconD / 2f;
                    int wxLeftPx = Math.round(textCx - iconD / 2f);
                    /*
                     * 只保证图标不溢出卡右缘：天气串本身已贴到卡宽，
                     * 图标居中后可能略微越过，夹回来比画到邻居卡片上好。
                     */
                    int maxLeft = Math.round(width - iconD);
                    if (wxLeftPx > maxLeft) wxLeftPx = maxLeft;
                    if (wxLeftPx < 0) wxLeftPx = 0;
                    // 垂直：等摘要行算出后统一落地（见下方 pendingWeatherFollowRow）。
                    weather.layout(wxLeftPx, weather.getTop(),
                            wxLeftPx + iconD, weather.getTop() + iconD);
                    weatherX = 0f;   // 已用 layout，不再需要平移
                } else {
                    // 数字档/表盘档：沿用温度串左侧的排法（wxLine 非空时才有意义）。
                    Paint rowPaint = summary.getPaint();
                    float wxTextW = rowPaint.measureText(wxLine);
                    float iconGap = Ui.dpf(getContext(), 4f);
                    float visW = viewW * weatherScale;
                    float visShift = viewW * (1f - weatherScale) / 2f;
                    float targetRight = width - Ui.dp(getContext(), 8)
                            - wxTextW - iconGap;
                    weatherX = targetRight - visW - visShift;
                }
                weather.setTranslationX(weatherX);
                /*
                 * m484：可见图标的水平中心 = 平移后 View 中心。
                 *
                 * <h4>为什么不再乘 weatherScale 的一半</h4>
                 * View 缩放围绕**自身中心**，所以可见区的中心与未缩放 View 的
                 * 中心是同一点：`translationX + viewW/2`。
                 * 旧式写成 `weatherLeft + weatherX + viewW×scale/2` ——
                 * 既多加了半宽的一半，又把 weatherLeft（mini 档为 0）算进去，
                 * 结果偏左。
                 *
                 * 这个值只用于 summary.setLocationCenterX（给 TimeSummary 一个
                 * 列中心参考），不影响图标自身位置，但同样要准。
                 */
                weatherCenterX = weatherLeft + weatherX + viewW / 2f;
                /*
                 * m345：垂直居中仍以**时钟墨迹**为基准（inkH 用 contentScale 算），
                 * 但天气自身的高度用 weatherScale —— 图标放大了，要重新居中对齐
                 * 才会和 "09:22" 上下平齐，而不是被顶到卡顶或沉到卡底。
                 *
                 * m443：基准从"离卡顶 8dp"改成"时钟墨迹当前实际所在的位置"。
                 * 时钟改居中后，若这里仍按 topInset 算，图标会留在旧位置、
                 * 与数字错开一整段。
                 */
                float inkH = clock.timeInkHeight() * contentScale;
                /*
                 * m476（用户「温度与图标同一排（右侧）」）：小卡档图标不再跟
                 * 时间墨迹垂直居中，改成**跟随摘要行**（那里画温度串），
                 * 与温度同一排、上下居中对齐。
                 *
                 * <h4>为什么原来对齐墨迹</h4>
                 * m345/m443 时期天气是时间右上角的一格里孤零零一枚图标，
                 * 对齐墨迹中线才显得与数字同高。m470 起温度串画进摘要行
                 * （在数字下方），图标若还贴墨迹中线，就会与温度**上下错开
                 * 一整行** —— 用户看到的「没有显示温度」，其实是温度被压到
                 * 图标下方、两者叠在一起看不清。
                 *
                 * <h4>位置怎么算</h4>
                 * 摘要行的文字基线由 TimeSummary 自己决定（行内垂直居中），
                 * 这里只需要把图标中心落到同一个高度：摘要行中线。
                 * summaryTop 此时已由 onLayout 算出，直接用它的中线。
                 */
                if (geometry.mini && geometry.summaryHeight > 0f) {
                    /*
                     * m486：延后落地标记保留 —— 摘要行的实算位置（summaryTop）
                     * 在本方法后半段才求出，这里读不到，必须等它算完再对齐。
                     *
                     * 与 m483 的区别只在于落地公式：那时天气 View 是「整卡宽缩放」，
                     * 要把 viewH/2 与 pivot 一起算；现在 View 就是图标，
                     * 落地就是 `top = rowMid − iconD/2`，一步到位（见下方）。
                     */
                    pendingWeatherFollowRow = true;
                } else {
                    pendingWeatherFollowRow = false;
                    weather.setTranslationY(clock.getTranslationY()
                            + (inkH - iconSide * weatherScale) / 2f
                            - iconTop * weatherScale);
                }
            }
            /*
             * m444：右上角天气图标的显隐，按**样式**分，不再一刀切。
             *
             * 用户「第三个样式还是原来那样……左上角时间右上角天气左下角日期，
             * 改时间前的版式」——「时间小卡」这套版式在 m355 里写得很清楚：
             * 「时间小卡是由数字时间、天气图标、日历组成」。上一轮（m443）
             * 为了实现数字时间居中，把这一格对所有样式 `setAlpha(0f)`，
             * 顺手也把小卡的天气图标抹掉了 —— 版式因此散架，用户看到的就是
             * 「还是原来那样」（指版式没回到他要的样子）。
             *
             * 现在按档分：
             *  · 表盘档：不画。它下方有自己的居中天气行（日期 · 图标 · 晴/5°）。
             *  · 数字时间（居中版式）：不画。理由同表盘档 —— 上半部只留一个
             *    居中的大数字，否则视觉重心右偏。
             *  · 时间小卡：**画**。这就是「右上角天气」，与小卡的时间/日期
             *    共同构成 m355 定下的三件套。
             */
            /*
             * m482（用户「天气图标透明度60」）：小卡档天气图标不透明度 0.6。
             *
             * <h4>为什么是 60% 而不是 100%</h4>
             * 图标在 m481 已放大到墨迹的 1.3 倍（112px 卡上 70.6px），满不透明的
             * 大色块压在浅色卡面上太抢眼、压过时间数字。用户要 60% —— 让它退回
             * 「辅助信息」层级，但仍清晰可辨。
             *
             * <h4>为什么只作用于 mini 档</h4>
             * 这条要求来自由时间小卡（样式三）的版式；表盘档与数字档的天气
             * 本来就不画这个角标（cornerWeather 只对 mini 为真），
             * 保持 1f 不影响其它档位。
             */
            boolean cornerWeather = geometry.mini;
            weather.setAlpha(cornerWeather && geometry.visible && weatherLeft < width
                    ? MINI_WEATHER_ALPHA : 0f);
            summary.setLocationCenterX(weatherCenterX);
            /*
             * m469（用户「重叠了」+ 确认方案 A）：mini 档日期块改成**贴在数字
             * 墨迹下方**，不再居中于墨迹。
             *
             * <h4>为什么不再用「墨迹中心 − 块高/2」</h4>
             * m462/m465 的并排版式里日期在数字右侧，居中才与数字齐平；m469 把
             * 日期搬到数字下方后，居中会让块顶压在数字上（真机实测摘要块
             * 20~74.3dp 与数字墨迹 30~64.6dp 重叠 34.56dp，正是用户报的「重叠」）。
             *
             * <h4>为什么用 clock 实测平移量而不是 geometry.summaryTop</h4>
             * 沿用 m465 的做法：墨迹底 = clock.getTranslationY() + 墨迹高，其中
             * 平移量是运行层真实值，比 compute 里的字体近似更准。块的语义与
             * compute 一致（都贴墨迹底），只是精度不同。
             */
            /*
             * m476：摘要块位置直接取 compute 的结果。
             *
             * <h4>为什么不再在这里复算</h4>
             * 这里原来对小卡档用满值 DATE_FOLLOW_GAP_DP 复算 wantedTop，
             * 而 compute 用的是按卡高渐变的 gapPx（64dp 档为 0）—— 两套间距
             * 让 onLayout 的位置比 compute 高 5.44px（实测 sumTop=63.72
             * vs 应为 69.16），日期块压进数字、温度串被顶到卡顶与图标重叠。
             *
             * compute 里 summaryTop 已按同一条 gap 曲线、同一个可用带算好，
             * 且 m476 起 mini 档不再被导航让位改写，直接用是对齐两处口径
             * 的唯一做法（m463 踩过「两套口径差 36px」的坑）。
             */
            /*
             * m476（用户「天气图显示很小，也没有显示温度」）：小卡档的摘要块
             * 与时钟位置**都在这一层按真实墨迹定**，不再信 compute 的近似。
             *
             * <h4>为什么必须在这一层算</h4>
             * 墨迹高在 compute（纯 Java、离线可断言）里只能用近似公式
             * 「反解字号 × CAP_RATIO」，真实墨迹却来自 ClockWidget 的字体度量
             * （{@code need = -pTime.ascent()}）。实测 112px 卡上两者差 20%：
             * 近似 43.45px、真实 54.33px。用近似摆块，块顶会比真实墨迹底
             * 低 10.88px —— 日期压进数字、温度串被顶到卡顶与图标重叠，
             * 这正是用户看到的「没有显示温度」。
             *
             * 这一层拿得到 clock.timeInkHeight() 的真值，所以：
             *
             * <pre>
             *   inkH     = 真实墨迹高
             *   整组高    = inkH + gap + 块高
             *   组顶      = (带高 − 整组高)/2          ← 整组在带里居中
             *   块顶      = 组顶 + inkH + gap
             *   clock.ty  = 组顶 − clock.timeInkTop()  ← 墨迹顶对齐组顶
             * </pre>
             *
             * 组内间距恒为 gap，与墨迹高无关 —— 两者永不重叠。
             */
            if (geometry.mini && geometry.summaryAlpha > 0f) {
                float inkHReal = clock.timeInkHeight();
                float inkTopIn = clock.timeInkTop();
                float gapPx = TimeCardSizing.DATE_FOLLOW_GAP_DP * densityPx();
                float blockH = geometry.summaryHeight;
                /*
                 * m482（用户「拖动卡片高度，时间在上下滑」+「时间样式二为盒子尺寸，
                 * 以这个盒子为标准垂直居中」）：时间改成锚定**样式二的时钟盒**。
                 *
                 * <h4>原来为什么滑</h4>
                 * m476 用 `bandH = 卡高 − navSpace`、`groupTop = (bandH − groupH)/2`，
                 * 两者都随卡高变。实测卡高 112→333px 时墨迹顶从 9.59 滑到 120.09px
                 * （滑了 110px），拖动过程中时间肉眼可见地上下跑。
                 *
                 * <h4>为什么盒子是稳定的</h4>
                 * 样式二的盒子 idealClockHeight = clamp(卡宽×0.60, 80dp, 224dp)
                 * —— **只由卡宽决定，与卡高无关**。用户要的就是这个基准：
                 * 拖动高度时时间在同一个盒子里居中，位置纹丝不动。
                 *
                 * <h4>为什么盒顶钉卡顶、而不是盒子在卡内居中</h4>
                 * 盒子在卡内居中同样随卡高滑（卡越高中心越低）。只有盒顶钉死卡顶、
                 * 时间在盒内居中，才做到「卡高怎么变时间都不动」。
                 */
                /*
                 * m495（用户「日历一行不应该随着卡高乱走」）：盒高改取
                 * `geometry.clockHeight`，不再用 miniAnchorBoxPx。
                 *
                 * <h4>miniAnchorBoxPx 错在哪</h4>
                 *
                 * 它的算法是 `min(idealClockHeight, cardH − navSpace)` ——
                 * 卡高小于 ideal 时**直接返回卡高**。于是卡高每涨一像素，
                 * 盒子就跟着涨一像素：
                 * <pre>
                 *   卡高 218 → boxPx=218 → inkTopInBox=(218−60.48)/2=78.76
                 *   卡高 240 → boxPx=240 → inkTopInBox=(240−60.48)/2=89.76
                 * </pre>
                 * 墨迹在盒内居中，盒一高，墨迹和它下面的日期块一起下移 ——
                 * 这就是「日历随卡高乱走」。
                 *
                 * <h4>为什么 clockHeight 还不够稳</h4>
                 *
                 * clockHeight = min(idealClockHeight, 可用高度)，卡高中等时
                 * "可用高度"仍小于 ideal，盒子会随卡高一起长：
                 * <pre>
                 *   卡高 218 → clockHeight=179.5 → 摘要行 130
                 *   卡高 446 → clockHeight=229.5 → 摘要行 155   ← 还是漂了 25px
                 * </pre>
                 * 实测拉了 228px 卡高，日期仍下移 25px。
                 *
                 * <h4>所以盒高取 idealClockHeight</h4>
                 *
                 * 它 = clamp(卡宽×0.6, 80dp, 224dp)，**只由卡宽决定**，
                 * 与卡高完全无关 —— 这是唯一真正的"不变量"。
                 * 卡矮到装不下时，由下面的 `hi` 钳制让日期块让位（已有逻辑），
                 * 不需要盒子先缩。
                 *
                 * <p>直接复用上面已算好的 `clockHeight`（同为 ideal 口径），
                 * 保证"盒子几何"与"clock 的布局矩形"永远同一个数。
                 */
                float boxPx = Math.max(0f, clockHeight);
                float inkTopInBox = TimeCardSizing.miniInkTopInBoxPx(boxPx, inkHReal);
                /*
                 * m485（用户「天气都跑到时间里了」）：日期块顶必须补上时钟的平移量。
                 *
                 * <h4>根因：盒内坐标 vs 卡片坐标，差了整整一个 ty</h4>
                 * `miniStackedTopPx(inkTopInBox, ...)` 给出的是**盒内**坐标 ——
                 * 它从盒顶算起。而 `summaryTop` 要的是**卡片**坐标。
                 * 时钟被 `setTranslationY(ty)` 整体下移了 ty，日期块必须跟着走。
                 *
                 * 实测（卡高 295、box=207、inkH=60.48、ty=65.5）：
                 * <pre>
                 *   盒内块顶 = (207−60.48)/2 + 60.48 + 10.5 = 144.24
                 *   漏加 ty → summaryTop=155（还被 hi 夹住）
                 *   正确     = 144.24 + 65.5 = 209.74
                 *   数字墨迹在 138.76..199.24 → 原位置把日期压进数字 44.2px
                 * </pre>
                 * 这就是"天气/日期跑到时间里"的直接原因。
                 *
                 * <h4>为什么补的是同一个 ty</h4>
                 * ty = inkTopInBox − inkTopIn，作用是把"盒内墨迹顶"搬到
                 * "卡片上的墨迹顶"。日期块顶在盒内是 inkTopInBox+inkH+gap，
                 * 加上同一个 ty 就换算到卡片坐标，两者相对关系保持不变。
                 */
                float boxStackedTop = TimeCardSizing.miniStackedTopPx(
                        inkTopInBox, inkHReal, gapPx);
                float tyPx = inkTopInBox - inkTopIn;
                float wantedTop = boxStackedTop + tyPx;
                /*
                 * m485：卡底钳制时**保证至少留出 gap**，留不够就让日期块让位。
                 *
                 * <h4>为什么不能直接 min(wantedTop, hi)</h4>
                 * 直接夹会让日期块紧贴数字：实测 173px 卡上 wantedTop=170.24、
                 * hi=145，夹完日期块顶只比墨迹底高 2.26px —— 正常间距是 10.5px，
                 * 2px 的缝几乎看不出，读起来像日期粘在数字上。
                 *
                 * 宁可让位：若可用空间连「墨迹底 + 最小间距」都放不下，
                 * 就把块高按 0 处理（让位语义已经贯穿 summaryHeight/summaryAlpha），
                 * 而不是让它挤在数字边上。
                 */
                float inkBotCard = inkTopInBox + inkHReal + tyPx;
                float minTop = inkBotCard + gapPx;
                float hi = (bottom - top) - geometry.navSpace - blockH;
                if (hi < minTop) {
                    summaryTop = Math.round(Math.max(0f, hi));
                    geometry.summaryHeight = 0f;
                    geometry.summaryAlpha = 0f;
                } else {
                    summaryTop = Math.round(Math.max(0f, Math.min(wantedTop, hi)));
                }
                // 墨迹顶对齐盒内墨迹顶：盒内墨迹顶是 inkTopIn，平移量补掉这段差。
                clock.setTranslationY(tyPx);
            } else {
                summaryTop = Math.round(geometry.summaryTop);
            }
            /*
             * m482（用户「天气图标在乱滑」）：小卡档图标在此刻落地 —— 用**刚算出的**
             * summaryTop 求摘要行中线，与日期块位置同源。
             *
             * <h4>为什么放在这里而不是天气自己的那段</h4>
             * 天气段的代码在 summaryTop 求出之前执行，那时只能拿到 compute 的
             * 近似值。挪到这里后，图标中心恒等于"摘要行 top + 半高"，
             * 拖动卡片高度时与温度串一起进退，不再各跑一套。
             *
             * <h4>为什么只处理 mini</h4>
             * 数字档/表盘档的天气角标本来就不画（cornerWeather 只对 mini 为真），
             * 它们的位置已在天气段里就地设好，这里不碰。
             */
            if (pendingWeatherFollowRow) {
                pendingWeatherFollowRow = false;
                /*
                 * m486（用户「天气图标好好修」）：垂直落地 = **布局坐标**，
                 * 不再用 translationY 反推缩放。
                 *
                 * <h4>为什么这一版不会错</h4>
                 * 天气 View 的测量边长就是图标直径 D（onMeasure 定死）、
                 * 缩放恒 1，所以「View 的矩形」≡「图标的矩形」。
                 * 让图标中心落在摘要行中线，只需：
                 * <pre>
                 *   top = 摘要行中线 − D/2
                 * </pre>
                 * 一次减法，没有 scale、没有 pivot、没有 viewH/2 的歧义。
                 *
                 * <h4>前几版错在哪（留档，避免再走回头路）</h4>
                 * 之前 View 是「整卡宽 × clockHeight」再缩放，而
                 * {@code setPivotX(0f)/setPivotY(0f)} 把支点定在**左上角**：
                 * <pre>
                 *   m483 按"围绕中心缩放"写 ty = rowMid − viewH/2
                 *        → 实测可见中心偏下 71.19px；
                 *   m485 又补 ty 与右缘换算，位置勉强对上，但 scale 仍随卡高变
                 *        （矮卡 0.65 / 高卡 0.38），尺寸与位置互相牵制。
                 * </pre>
                 * 根因是"View 尺寸 ≠ 图标尺寸"这层多余映射，去掉它一切归位。
                 */
                float rowMid = summaryTop + geometry.summaryHeight / 2f;
                int cardH = bottom - top;
                /*
                 * 原直径取测量值（onMeasure 里按 墨迹×1.3 定死）。
                 * 这里**必须用局部变量**：上面天气段那个同名的 iconD 在另一个
                 * 作用域里（那是水平定位用的），这里改它不会影响那一处，
                 * 反之亦然 —— 两者分别负责「宽」和「高」，收缩后都以本值为准。
                 */
                int iconD = weather.getMeasuredHeight();
                /*
                 * m487（用户「天气图还是没在天气上面」，方案 A 已确认）：
                 * 图标直径按**卡内可行空间**收缩，让中心精确落在温度行中线上。
                 *
                 * <h4>根因（真机探针实测）</h4>
                 * <pre>
                 *   rowMid=200  iconD=75  theoryTop=163  maxTop=148  cardH=223
                 *   → 被"不出卡底"钳到 148，图标中心 185.5，比温度中线 200 高 15px
                 * </pre>
                 * 卡高 223 里时钟盒已占 156、摘要行占 28，图标 75px 居中需要
                 * 162.5~237.5，底部必然溢出 14.5px。这不是系数问题 ——
                 * 位置与尺寸在给定卡高下无解，只能二选一。
                 *
                 * <h4>为什么缩尺寸而不是允许出卡</h4>
                 * 用户 m485 已明确「不缩、允许压字」，但那是**水平**方向压时间数字；
                 * 垂直方向出卡会画到邻居卡片上，是硬错误。而且图标错位看着"永远不对"，
                 * 缩小后至少中心精确对齐、不出界、不动日期行。
                 *
                 * <h4>可用空间从哪来</h4>
                 * 图标中心要落在 rowMid，上下各留 iconD/2。能同时满足的最大直径是
                 * <pre>
                 *   D_max = 2 × min(rowMid, cardH − rowMid)
                 * </pre>
                 * 本例 = 2 × min(200, 23) = 46px。此时 top=177、bottom=223，
                 * 恰好贴卡底，图标中心 200 与温度中线重合，偏差 0。
                 *
                 * <h4>只在真的放不下时才缩</h4>
                 * 卡够高时 D_max ≥ 原 D（墨迹×1.3），不缩，保持 m481 用户拍板的观感，
                 * 避免高卡上图标无端变小。
                 */
                /*
                 * m489（用户「天气图标和时间垂直居中」）：垂直改为**与时钟墨迹同中线**。
                 *
                 * <h4>为什么改回与时间对齐</h4>
                 * m488 按用户前一版要求做成「图标底边贴摘要行顶」（上下排），
                 * 但用户这次明确：图标要与**时间**垂直居中。两者是不同的锚点 ——
                 * 摘要行在时钟下方，贴它的顶会让图标整体偏下（实测中心 69.5，
                 * 而时间墨迹中心 47.5，差 22px）。
                 *
                 * <h4>时间墨迹中心的真值</h4>
                 * 时钟盒内墨迹居中，所以墨迹中心 = clock.getHeight()/2。
                 * 不能用 clock.timeInkTop() + inkH/2 再手动加平移：
                 * clock 有 translationY，但图标也要跟它一起走，
                 * 这里直接用布局坐标算盒内中心，与 clock 的平移无关。
                 */
                int clockBoxH = clock.getHeight() > 0 ? clock.getHeight() : clockHeight;
                float timeMid = clockBoxH / 2f;
                /*
                 * m489：直径按用户「缩小一点」降到墨迹×1.1（原 1.3，缩约 15%）。
                 * 只影响 mini 档；数字档/表盘档的 weatherScale 不动。
                 */
                int maxFit = Math.max(0, Math.round(summaryTop > 0 ? summaryTop + iconD : cardH));
                if (iconD > maxFit) {
                    iconD = Math.max(0, maxFit);
                }
                int iconTopPx = Math.round(timeMid - iconD / 2f);
                if (iconTopPx < 0) iconTopPx = 0;
                int maxTopPx = cardH - iconD;
                if (iconTopPx > maxTopPx) iconTopPx = Math.max(0, maxTopPx);
                /*
                 * m487：布局矩形的**边**必须跟着收缩后的 iconD 走。
                 * 这里原来用 getMeasuredWidth()（测量值 = 原 D），
                 * 收缩后仍按原宽布局，图标就会居中铺回去、白缩一场 ——
                 * WeatherWidget 内部 `half = min(w,h)/2` 取的是**实际布局尺寸**，
                 * 所以宽高都要显式写成 iconD。
                 *
                 * <h4>左缘也要按收缩后的宽重新夹一次</h4>
                 * 水平左缘在天气段已按原 D 夹过（`卡宽−8dp−D`），D 缩小后
                 * 那个上限变松，但原值仍合法（图标只会更靠左），不会出卡；
                 * 这里再夹一次是为了让「右缘贴卡内 8dp」的观感在缩小时也成立，
                 * 避免缩完图标悬在卡片中间。
                 */
                /*
                 * m489：水平位置在这里**重算一次**，不再沿用 getLeft()。
                 *
                 * <h4>为什么不能沿用</h4>
                 * onLayout 开头有一段统一 layout（weather.layout(weatherLeft,...)），
                 * 会把天气段先算好的左缘覆盖掉；如果这里只读 getLeft()，
                 * 拿到的就是这个被覆盖的值 —— 实测 wxLeftPx 算的是 322，
                 * 但最终矩形停在 304（= weatherLeft 系列的老位置），
                 * 图标于是与天气文字错开。这里用同一套公式重算，天然免疫覆盖顺序。
                 */
                Paint rowP2 = summary.getPaint();
                String wxLine2 = weather.conditionLineForSummary();
                float wxTextW2 = wxLine2.length() > 0 ? rowP2.measureText(wxLine2) : 0f;
                /*
                 * m496（用户「天气图标也没居中」）：改为「文字内收 D/2、图标对中」。
                 *
                 * <h4>为什么不再夹图标</h4>
                 *
                 * 文字右缘贴死卡宽时，图标对中它必然越卡；夹进卡内则中心差 5.5px。
                 * 两个都错。正确做法是**把文字右缘内收 D/2**：
                 * <pre>
                 *   文字中心 = 卡宽 − D/2 − wxW/2
                 *   图标左缘 = 文字中心 − D/2 = 卡宽 − D − wxW/2
                 *   图标右缘 = 卡宽 − wxW/2 ≤ 卡宽     ← 不越卡
                 *   图标中心 ≡ 文字中心                 ← 真同心
                 * </pre>
                 * 内收量下发到 TimeSummary，由它同一次 drawText 使用，
                 * 两处共用同一个数，不会再各算一套。
                 */
                float inset = iconD / 2f;
                summary.setWeatherRightInset(inset);
                float textCx2 = wxTextW2 > 0f
                        ? width - inset - wxTextW2 / 2f
                        : width - inset - iconD / 2f;
                int wxLeft = Math.round(textCx2 - iconD / 2f);
                int wxMaxLeft = Math.round(width - iconD);
                if (wxLeft > wxMaxLeft) wxLeft = Math.max(0, wxMaxLeft);
                if (wxLeft < 0) wxLeft = 0;
                /*
                 * m496（用户「天气图标也没居中」）：夹持上界改回「卡宽 − iconD」，
                 * 并且**超出时优先缩直径**而不是硬夹。
                 *
                 * <h4>m489 那个上限错在哪</h4>
                 *
                 * m489 把上限放宽到 `width − iconD/2`，理由是"天气串右缘贴卡宽，
                 * 图标要对中文字必然微越卡"。但实测（卡宽 382、iconD=67）：
                 * <pre>
                 *   wxMaxLeft = 382 − 33.5 = 348.5
                 *   图标布局 321..388  → 右缘超出卡 6px
                 * </pre>
                 * 图标被卡片裁掉一条边，视觉上既不在卡内居中、也不完整 ——
                 * 用户就是报了「没居中」。
                 *
                 * <h4>现在为什么既不越卡又真同心</h4>
                 *
                 * 上面已把天气串右缘内收 iconD/2（`summary.setWeatherRightInset`），
                 * 于是图标对中文字后右缘恰好落在卡宽上。这里的夹持只是防御性兜底
                 * （文字为空、或极端字号下），不再承担定位职责。
                 */
                weather.layout(wxLeft, iconTopPx,
                        wxLeft + iconD,
                        iconTopPx + iconD);
                weather.setTranslationY(0f);
            }
            summary.layout(0, summaryTop, width,
                    summaryTop + Math.round(geometry.summaryHeight));
            nav.layout(0, Math.round(geometry.navTop), width,
                    Math.round(geometry.navTop + geometry.navHeight));
            /*
             * m250：这一行原来会写 0 —— 那是「导航卡吃满整卡高度、摘要行压在导航
             * 下段上」的遮羞布。导航搬走后没有谁再压摘要行，日期与天气恢复常显，
             * 这也正是用户要求的「时间卡保留原有时钟/日期/天气」。
             */
            summary.setAlpha(geometry.summaryAlpha);
            nav.setAlpha(geometry.navAlpha);
            nav.setEnabled(geometry.navTouchable);
            // 应用格子行：alpha 与触摸随底端带；高度为 0 时隐藏（半滑入也裁在带内）。
            if (geometry.appsHeight > 0) {
                apps.layout(0, Math.round(geometry.appsTop), width,
                        Math.round(geometry.appsTop + geometry.appsHeight));
                apps.setAlpha(geometry.appsAlpha);
                apps.setEnabled(geometry.appsTouchable);
            } else if (apps.getVisibility() != GONE) {
                apps.layout(0, 0, 0, 0);
            }
            if (!geometry.visible) {
                clock.animate().cancel();
                clock.setAlpha(0f);
            } else if (!wasVisible) {
                clock.setAlpha(1f);
            } else if (wasDial != geometry.dial) {
                // 仅盘/简档真正切换时淡入，连续MOVE不反复启动动画、不滞后于指针。
                clock.animate().cancel();
                clock.setAlpha(0.55f);
                clock.animate().alpha(1f).setDuration(110).start();
            }
            wasVisible = geometry.visible;
            wasDial = geometry.dial;
        }

        private int exact(float height) {
            return MeasureSpec.makeMeasureSpec(Math.max(0, Math.round(height)), MeasureSpec.EXACTLY);
        }
    }
}
