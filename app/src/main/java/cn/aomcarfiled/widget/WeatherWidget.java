package cn.aomcarfiled.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

import cn.aomcarfiled.data.Prefs;
import cn.aomcarfiled.data.WeatherCache;
import cn.aomcarfiled.data.WeatherRepository;
import cn.aomcarfiled.data.WeatherSource;
import cn.aomcarfiled.data.WeatherHeaderPolicy;
import cn.aomcarfiled.data.WeatherTextPolicy;
import cn.aomcarfiled.data.NightMode;
import cn.aomcarfiled.data.WeatherIconCode;
import cn.aomcarfiled.ui.Ui;
import cn.aomcarfiled.ui.WeatherIcons;
import cn.aomcarfiled.ui.WeatherGlyph;

/**
 * 天气块：天气现象文字 + 温度（m128 起不再画天气图标）。
 *
 * 三条铁律来自 M4 验收：断网显示"未获取"、绝不崩、绝不卡主线程。
 * 实现上：网络只在后台线程，回调回主线程才 invalidate；结果缓存 30 分钟，
 * 车机点火到熄火之间刷三四次足够，省流量也省电。
 *
 * 时间卡右上角那一格自 m132 起画单行「阴/19°」（m130 的两行已合并），其余排法按块高自动选：
 *   ≥88dp：现象文字与"天气"标签同排、温度按可用高度放大到 22–34sp、现象贴底；
 *   <88dp：紧凑一行（现象文字 / 温度），温度 18sp。
 * 现象文字的取文和字号统一走 {@link WeatherTextPolicy}；原来那套和风位图
 * （ui/WeatherIcons + assets/weather）已不再绘制，只作历史资源留在包里。
 */
public class WeatherWidget extends WidgetView {

    private final Paint pLabel;
    private final Paint pBig;
    private final Paint pUnit;
    private final Paint pSub;
    private final Paint pSolid;  // 实心小图形（城市行的定位标 pin 还在用）
    private final Paint pMid;
    /**
     * m156：天气图标绘制器回归——m128 撤下的和风位图绘制恢复（用户「提取天气图标
     * 加入 carfiled」；自闭Z桌面 v16.8 的天气图形是 drawPath 代码绘制、无位图资源
     * 可提取，改用包内既有的和风官方图标库 assets/weather/<码>.webp，m113 引入、
     * m128 停用但全套资源留在包里）。只在「正常排法」与「小卡面板」两档绘制；
     * 时间卡右上角 conditionOnly 小格与紧凑档空间不足，维持文字。
     */
    private final WeatherIcons weatherIcons = new WeatherIcons();
    /** 当前 WMO 天气码（syncWeather 时快照，-1 = 没拿到）。 */
    private int wmoCode = -1;
    /** m128：天气现象文字专用画笔，和温度/摘要分开，避免互相改字号串色。 */
    private final Paint pCondition;
    private final Path tmpPath = new Path();

    /** 温度的两种颜色：有数据用主色、没数据用弱化色（都由 Ui.paint 映射过用户配色）。 */
    private final int tempColorOn;
    private final int tempColorOff;
    /** 城市定位标 pin 的基色（天气图形已撤，只剩这一处小图形）。 */
    private final int pinColor;

    private String tempText = "--";
    private String condText = "未获取";
    private boolean fetching;
    private final WeatherCache.Listener weatherListener = new WeatherCache.Listener() {
        @Override
        public void onWeatherChanged() { syncWeather(); }
    };

    /** 保留旧快照接口；卡片与底栏现在都从共享天气入口同步成功或失败状态。 */
    public static volatile String sSnapTemp = "--";
    public static volatile String sSnapText = "";
    public static volatile int sSnapCode = -1;
    /**
     * 右侧窄栏排法（2026-11-04 三改）：图标 / 温度 / 现象三行**紧凑居中**。
     *
     * 为什么不能沿用按高度自适应的那套：时间卡把小卡改成「左时间右天气」之后，
     * 天气块的高度等于整张卡（~137dp ≥ 88dp 阈值），就落进了"正常排法"——
     * 图标贴顶、温度居中、现象贴底，三段被拉满一张卡，看着是三块散件而不是
     * 一组天气信息。窄栏排法把三行当成一个整体垂直居中，块多高都一样整。
     */
    private boolean compact;

    /**
     * 极限压缩档（2026-11-04）：卡矮到放不下一行日期时，只留**图标 + 温度**。
     *
     * 用户要求「最小尺寸保留时间和天气图标，温度缩小」—— 这一档把「天气」标签、
     * 天气现象、以及竖排三行全部撤掉，图标和温度并排居中，温度字号按块宽反推
     * （上限 18sp）。信息少了，但"现在多少度"这个最要紧的事还在。
     */
    private boolean micro;

    /**
     * 小卡面板排法（2026-11-04 照荣耀参考图）：整块自绘一块**浮起的圆角面板**，
     * 里面「温度 / 现象 / 城市 / 大图标」四段 —— 参考图右侧那块浅色小板。
     *
     * 现有 compact 排法是"三行散件铺在卡片上"，参考图的关键差异就是那块
     * 底色：它把天气收拢成一个视觉整体。自绘一块圆角矩形，零新增 View。
     */
    private boolean panel;
    /** 只画天气现象文字（时间卡右上角那一格，见 {@link #setConditionOnly}）。 */
    private boolean conditionOnly;
    /**
     * m157（用户「晴/8°移到城市右边排版」）：数字档天气串已由 TimeSummary 画进
     * 底部摘要行，右上角这一格不能再画一遍，否则同屏两份。由 TimeStage 在
     * onLayout 按档位下发；View 的几何/scale/alpha 一律不动（自检按几何断言）。
     */
    private boolean summaryHostsWeather;
    /** m158（用户「天气图标移回右上角并放大」）：右上角只画放大的实心矢量图标。 */
    private final WeatherGlyph weatherGlyph = new WeatherGlyph();
    private String city = "";
    /*
     * m360：城市名三级降级的缓存。city 或可用宽度变了才重算一次，
     * onDraw 只读缓存字段，不在每帧做决策/分配（2G 红线）。
     */
    private String cityLayoutKeyCity = "";
    private float cityLayoutKeyW = -1f;
    private String cityLayoutText = "";
    private float cityLayoutScale = 1f;
    /** 拿到的温度，负值标记"没拿到"。 */
    private double temp = -999;

    public WeatherWidget(Context c) {
        super(c);
        pLabel = Ui.paint(c, 11, Ui.TEXT_FAINT, 1);
        pBig = Ui.paint(c, 30, Ui.TEXT, 0);
        pUnit = Ui.paint(c, 12, Ui.TEXT_DIM, 1);
        pSub = Ui.paint(c, 10, Ui.TEXT_FAINT, 1);
        pMid = Ui.paint(c, 17, Ui.TEXT, 2);
        pCondition = Ui.paint(c, 28, Ui.TEXT_FAINT, 1);

        pSolid = Ui.paint(c, 10, Ui.TEXT, 1);
        pSolid.setStyle(Paint.Style.FILL);

        tempColorOn = pBig.getColor();
        tempColorOff = pLabel.getColor();
        pinColor = pSolid.getColor();
    }

    @Override
    public String id() {
        return "weather";
    }

    /** 右侧窄栏排法开关，由时间卡按大小卡下发。 */
    public void setCompact(boolean on) {
        if (compact == on) return;
        compact = on;
        invalidate();
    }

    /** 极限压缩档开关（见 {@link #micro}）。 */
    public void setMicro(boolean on) {
        if (micro == on) return;
        micro = on;
        invalidate();
    }

    /**
     * 只画现象文字（m128：用户「删除天气图标，改用文字」）。
     *
     * 时间卡右上角过去是"半个卡高的大云"位图，现在同样大的方框里直接写
     * 「多云」「晴」—— 数据源本来就有中文现象，不再让一张图替它说话。
     * 温度、城市仍由卡片底部摘要行承担，这里不重复。
     */
    public void setConditionOnly(boolean on) {
        if (conditionOnly == on) return;
        conditionOnly = on;
        invalidate();
    }

    /** m157：交给 TimeStage 下发——天气串已移到摘要行时右上角停画，避免同屏两份。 */
    public void setSummaryHostsWeather(boolean on) {
        if (summaryHostsWeather == on) return;
        summaryHostsWeather = on;
        invalidate();
    }

    /**
     * m157：给 TimeSummary 用的当前天气串（现象/8°）。没有真数据时返回空串，
     * 让摘要行退回纯日期 + 城市的旧布局（自检在无天气的离线环境按旧几何断言）。
     */
    public String conditionLineForSummary() {
        if (!hasData()) return "";
        String cond = WeatherTextPolicy.condition(condText, true, fetching);
        return WeatherHeaderPolicy.headerLine(cond, tempText, true);
    }

    /** m157：给 TimeSummary 用的天气槽位（09 自绘实心图标）。 */
    public int weatherSlot() {
        return WeatherIconCode.slotOfWmo(wmoCode, NightMode.isNight(getContext()));
    }

    /** 有没有拿到真数据。时间卡据此决定天气文字和摘要行要不要占位。 */
    public boolean hasData() {
        return temp > -900;
    }

    /**
     * m157：天气串改由时间卡摘要行绘制，数据刷新后必须回调宿主同步摘要行——
     * 不能靠 TimeCard 自己的 WeatherRepository 监听器抢先后，因为两者的回调
     * 顺序不保证，抢早了会拿到上一拍的旧天气串。
     */
    public interface SummaryWeatherListener {
        void onSummaryWeatherChanged();
    }

    private SummaryWeatherListener summaryWeatherListener;

    public void setSummaryWeatherListener(SummaryWeatherListener listener) {
        summaryWeatherListener = listener;
    }

    @Override
    public void onTick(long nowElapsed) {
        WeatherRepository.refresh(getContext(), false);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        WeatherRepository.addListener(weatherListener);
        WeatherRepository.refresh(getContext(), false);
        syncWeather();
    }

    @Override
    protected void onDetachedFromWindow() {
        WeatherRepository.removeListener(weatherListener);
        super.onDetachedFromWindow();
    }

    @Override
    public void refresh() {
        super.refresh();
        WeatherRepository.refresh(getContext(), true);
        syncWeather();
    }

    private void syncWeather() {
        WeatherSource.Result result = WeatherRepository.result();
        fetching = WeatherRepository.fetching();
        city = Prefs.weatherCityName(getContext());
        temp = result == null ? -999 : result.tempC;
        tempText = result == null ? "--" : String.valueOf(Math.round(result.tempC));
        condText = WeatherTextPolicy.condition(result == null ? null : result.text,
                result != null, fetching);
        wmoCode = result == null ? -1 : result.code;
        syncSnapshot(result);
        if (summaryWeatherListener != null) summaryWeatherListener.onSummaryWeatherChanged();
        invalidate();
    }

    static void syncSnapshot(WeatherSource.Result result) {
        sSnapTemp = result == null ? "--" : String.valueOf(Math.round(result.tempC));
        sSnapText = result == null ? "" : result.text;
        sSnapCode = result == null ? -1 : result.code;
    }

    @Override
    protected void onDraw(Canvas cv) {
        if (w <= 0 || h <= 0) return;
        Context c = getContext();

        String sub = fetching && temp <= -900 ? "获取中…" : condText;
        boolean has = temp > -900;

        // ---------- 时间卡右上角那一格 ----------
        // m157：天气串已归 TimeSummary 画进摘要行；m158：按用户要求图标单独回到这一格并放大。
        if (conditionOnly && summaryHostsWeather) {
            // 文字留摘要行，这里只画一枚放大的实心矢量图标。
            // m190 用户「天气图标绘制有问题」：数字档整块被宿主按 0.5 缩放（pivot 在左上），
            // 这个 View 真正露出来的只有左上四分之一，图标半径若按 w/h 全尺寸算就会超出可视区
            // 一倍多、压到左边的时钟数字上。这里改以「缩放后的可视边长」为基准。
            /*
             * m301 用户「时间小卡片，放大天气图标和时间上下对齐」。
             *
             * 实测（1280×720 / 数字档）：时钟 `09:22` 墨迹高 40px，而太阳图标只有
             * 28×27px —— 垂直中心其实早就是对齐的（203 vs 202.5），看起来"没对齐"
             * 是因为图标只有时钟墨迹的 70%，右边一小块压不住左边的视觉重量。
             *
             * 换算关系（实测反推，两次采样取到的同一个式子）：
             *
             *     visual_d = min(w, h) · 0.5 · k      // 0.5 = 宿主的 contentScale
             *
             * 0.40 → 28px、0.50 → 35px，与实测逐像素吻合。要让它等于时钟墨迹的 40px，
             * k 需要 0.57。取 0.56 留 1px 余量，避免在别的卡高上刚好压线。
             */
            int slot = WeatherIconCode.slotOfWmo(wmoCode, NightMode.isNight(c));
            /*
             * m345（用户「放大天气图标一些」）：这里改成「画满 View」。
             *
             * 之前的写法是 `vis = min(w,h) × 0.5` 再 `half = vis × 0.56`，
             * 实际直径只有 min(w,h) × 0.28 —— 那个 0.5 是照着「宿主 contentScale=0.5」
             * 凑的经验系数，等于把缩放比在这一层又算了一遍。
             *
             * View 的 w/h 是**布局尺寸**（未经缩放），画在里面的图形会连宿主的
             * contentScale 一起被缩放。所以"最终显示多大"该由宿主的缩放比决定，
             * 本文件只该负责"在这块画布里画多大"——画满即可：
             *
             *   half = min(w,h)/2  →  直径 = min(w,h)
             *   宿主比例 weatherScale →  显示直径 = min(w,h) × weatherScale
             *
             * TimeCard 里设 weatherScale = 0.34，配合 m301 实测的 min(w,h)=100px，
             * 显示直径 = 34px ≈ 时钟墨迹（40px）的 85%，正好是用户要的档位。
             */
            float half = Math.min(w, h) * 0.5f;
            /*
             * m345：圆心改成 View 中心。
             *
             * 原来的算法是「可视区正方形」的中心 —— 那个正方形边长 vis =
             * min(w,h)×0.5，靠左上角摆；所以 View 扁的时候圆心会偏。
             *
             * 现在图形画满整块 View（half = min(w,h)/2），圆心自然就是 View
             * 中心：短边方向正好内切，长边方向多余的部分是空白。
             * 宿主负责把这块画布摆到卡上（TimeCard 的 weatherX / weatherY）。
             */
            float cx = w / 2f;
            float cy = h / 2f;
            /*
             * 图标取色跟随**本行文本色**：有天气大字号时用温度字色，否则用说明字色。
             * 与 TimeCard 同一口径（那边 weatherColor 也取自该行文字的画笔），
             * 不是"用温度色画图标"的临时做法 —— 原来那句像素测量期的临时标记
             * 早就还原了，注释留着只会让人误判这里有 bug（m704 已删）。
             */
            weatherGlyph.draw(cv, cx, cy, half, slot,
                    has ? tempColorOn : tempColorOff);
            return;
        }
        if (conditionOnly) {
            /*
             * m132：用户「天气格式改为 阴/19°，和下面的定位城市保持水平居中」。
             * 两行（现象 / 气温）合成一行「阴/19°」，在天气列里水平居中；
             * 定位城市由 TimeSummary 按同一个列中心画，两行共用一条竖轴。
             */
            String cond = WeatherTextPolicy.condition(condText, has, fetching);
            String line = WeatherHeaderPolicy.headerLine(cond, tempText, has);
            /*
             * m134：用户「加大时间小卡片模式下的天气」。数字档整块按半尺寸绘制，
             * 字号若再沿用"每字符一 em"的保守估宽就会被腰斩两次（实机只有 10px 高）。
             * 改按 lineEm 折算真实占宽（阴/19° ≈ 3em 而非 5em），配合时间卡把天气
             * 列向左加宽，字号能到 20sp（半尺寸后≈17px，与下方定位城市「杭州」齐平）；
             * 宽度仍是硬约束，长串（雷阵雨/19°）自动缩到列内，不越界。
             *
             * m136：用户「天气列加宽」。列宽从 0.42W 加到 0.58W，上限同步抬到 26sp
             * （半尺寸后≈23px）——只加宽列而不抬上限的话，绘制宽仍卡在 20sp，
             * 屏上不会有任何变化；抬高上限后多出来的横向空间才换成字面宽度。
             */
            float size = WeatherHeaderPolicy.cardLineSize(w * 0.96f, h, line,
                    Ui.sp(c, 10), Ui.sp(c, WeatherHeaderPolicy.CARD_LINE_MAX_SP));
            pCondition.setTextSize(size);
            pCondition.setColor(has ? tempColorOn : tempColorOff);
            float base = (h - pCondition.ascent() - pCondition.descent()) / 2f;
            /*
             * m156：文字行左侧补小图标（对齐自闭Z桌面的图标位置——时间大卡右上角）。
             * 和风官方字形（WeatherIconCode.slotOfWmo），half 随现象字号缩放，
             * 「图标 + 文字」整组在天气列里水平居中；无数据画「未知」字形置灰。
             */
            // Paint.ascent() 是负值（Android 约定）：取 -ascent 当「上缘距基线」。
            float iconHalf = Math.min(-pCondition.ascent() * 0.58f, h * 0.32f);
            float gapIc = Ui.dpf(c, 5f);
            float lineW = pCondition.measureText(line);
            float groupW = lineW + (iconHalf >= Ui.dpf(c, 7f)
                    ? iconHalf * 2f + gapIc : 0f);
            float x0 = (w - groupW) / 2f;
            cv.drawText(line, x0 + groupW - lineW, base, pCondition);
            if (iconHalf >= Ui.dpf(c, 7f)) {
                int slot = WeatherIconCode.slotOfWmo(wmoCode, NightMode.isNight(c));
                weatherIcons.draw(cv, c, x0 + iconHalf, base
                        + (pCondition.ascent() + pCondition.descent()) / 2f, iconHalf, slot,
                        has ? tempColorOn : tempColorOff, false);
            }
            return;
        }

        float labelBase = -pLabel.ascent();

        // ---------- 小卡面板档：浮起圆角块 + 四段 ----------
        if (panel) {
            drawPanel(cv, c, has, sub);
            return;
        }

        // ---------- 极限压缩档：现象文字 + 温度并排，其它全撤 ----------
        if (micro) {
            drawMicro(cv, c, has, sub);
            return;
        }

        // ---------- 右侧窄栏：温度 / 现象 两行整体居中 ----------
        if (compact) {
            drawStack(cv, c, has, sub);
            return;
        }

        /*
         * ---------- 盘档盘下那行（块高 < 88dp）：现象文字 + 温度，单行右对齐 ----------
         *
         * m128 起不再画天气图标，原来图标那一小格直接写现象文字（阴/多云）。
         * 单行垂直居中、整组**右对齐**：日期在卡左，天气文字和温度收在卡右，
         * 中间留呼吸位；组居中的话会在中间挤成一坨。
         */
        if (h < Ui.dp(c, 88)) {
            String cond = WeatherTextPolicy.condition(condText, has, fetching);
            float condAvail = Math.max(Ui.dpf(c, 24f), w * 0.36f);
            float condSize = WeatherTextPolicy.inlineTextSize(condAvail, cond,
                    Ui.sp(c, 10), Ui.sp(c, 14));
            pCondition.setTextSize(condSize);
            pCondition.setColor(tempColorOff);
            float condW = pCondition.measureText(cond);
            float gapIc = Ui.dpf(c, 4);
            String num = has ? tempText : "--";
            float size = Ui.sp(c, 18);
            pMid.setTextSize(size);

            // 单位只留「°」：度号足够表意，「°C」在窄列里会被挤掉。
            String unit = has ? "°" : "";
            float unitW = has ? pUnit.measureText(unit) + Ui.dpf(c, 0.5f) : 0f;
            float avail = Math.max(Ui.dpf(c, 14f), w - condW - gapIc);
            float need = pMid.measureText(num) + unitW;
            if (need > avail && need > 0) {
                pMid.setTextSize(Math.max(Ui.sp(c, 13), size * avail / need));
                need = pMid.measureText(num) + unitW;
            }

            float total = condW + gapIc + need;
            float x = Math.max(0f, w - total);
            float mid = h / 2f;
            float condBase = mid - (pCondition.ascent() + pCondition.descent()) / 2f;
            cv.drawText(cond, x, condBase, pCondition);

            float tx = x + condW + gapIc;
            float base = mid - (pMid.ascent() + pMid.descent()) / 2f;
            pMid.setColor(has ? tempColorOn : tempColorOff);
            cv.drawText(num, tx, base, pMid);
            if (has) {
                cv.drawText(unit, tx + pMid.measureText(num) + Ui.dpf(c, 1),
                        base - Ui.dpf(c, 1), pUnit);
            }
            return;
        }

        // ---------- 正常排法：现象文字 / 温度大字 / 现象贴底 ----------
        String cond = WeatherTextPolicy.condition(condText, has, fetching);
        float condSize = WeatherTextPolicy.inlineTextSize(Math.max(Ui.dpf(c, 30f), w * 0.62f),
                cond, Ui.sp(c, 11), Ui.sp(c, 16));
        pCondition.setTextSize(condSize);
        pCondition.setColor(tempColorOff);
        cv.drawText(Ui.ellipsize(pCondition, cond, w), 0, labelBase, pCondition);

        // m156：现象行右端画天气图标（和风官方字形，单色随昼夜）——
        // 与现象文字同基线，不占额外高度；无数据画「未知」字形置灰。
        float iconHalf = Math.min(-pCondition.ascent() * 0.52f, w * 0.16f);
        if (iconHalf >= Ui.dpf(c, 8f)) {
            int slot = WeatherIconCode.slotOfWmo(wmoCode, NightMode.isNight(c));
            weatherIcons.draw(cv, c, w - iconHalf - Ui.dpf(c, 2),
                    labelBase - pCondition.ascent() * 0.42f, iconHalf, slot,
                    has ? tempColorOn : tempColorOff, false);
        }

        float subBase = h - Ui.dpf(c, 2) - pSub.descent();
        float zoneTop = labelBase + Ui.dpf(c, 4);
        float zoneBot = subBase + pSub.ascent() - Ui.dpf(c, 6);
        float zh = Math.max(Ui.dpf(c, 18), zoneBot - zoneTop);

        /*
         * 温度字号跟着可用高度走：22sp 起步、34sp 封顶，行高按字号的 1.05 倍估。
         * 再按宽度反推一次上限 —— 侧栏只有 1/3 卡宽，"34°C" 在窄栏里会顶到边。
         */
        String num = has ? tempText : "--";
        float size = Math.min(Ui.sp(c, 34), Math.max(Ui.sp(c, 22), zh / 1.05f));
        pBig.setTextSize(size);
        float unitW = pUnit.measureText("°C") + Ui.dpf(c, 2);
        float needW = pBig.measureText(num) + unitW;
        if (needW > w && needW > 0) {
            pBig.setTextSize(Math.max(Ui.sp(c, 16), size * w / needW));
        }

        pBig.setColor(has ? tempColorOn : tempColorOff);
        float numW = pBig.measureText(num);
        float base = zoneTop + (zh - (pBig.descent() - pBig.ascent())) / 2f
                - pBig.ascent();
        cv.drawText(num, 0, base, pBig);
        cv.drawText("°C", numW + Ui.dpf(c, 2), base - Ui.dpf(c, 1), pUnit);
        cv.drawText(Ui.ellipsize(pSub, sub, w), 0, subBase, pSub);
    }

    /**
     * 小卡面板档：温度 + 现象 + 城市三行浮在卡片上（m128 撤掉右下大图标）。
     *
     * 高度不够时撤城市行；温度和现象是底线。城市文字用 ellipsize 管住。
     */
    private void drawPanel(Canvas cv, Context c, boolean has, String sub) {
        /*
         * 不再画面板底色（2026-11-04 用户拍板"删除小时间卡内的方块底图"）：
         * 内容排布照旧，只是浮在卡片上，不再有那块圆角底。
         */
        float inset = Ui.dpf(c, 3f);
        float pw = w - inset;
        float ph = h - inset;

        float padX = Ui.dpf(c, 9f);
        float padTop = Ui.dpf(c, 8f);
        float padBot = Ui.dpf(c, 8f);
        float innerW = pw - padX * 2f;

        // ---- 温度：左上，"17°" ----
        String num = has ? tempText : "--";
        float size = Math.min(Ui.sp(c, 32), Math.max(Ui.sp(c, 15),
                Math.min(pw * 0.26f, ph * 0.22f)));
        pBig.setTextSize(size);
        float numW = pBig.measureText(num);
        float degW = pUnit.measureText("\u00B0");
        if (numW + degW > innerW && numW > 0) {
            size = Math.max(Ui.sp(c, 12), size * innerW / (numW + degW));
            pBig.setTextSize(size);
            numW = pBig.measureText(num);
        }
        float bigAscent = pBig.ascent(), bigDescent = pBig.descent();
        float tBase = padTop - bigAscent;
        pBig.setColor(has ? tempColorOn : tempColorOff);
        cv.drawText(num, padX, tBase, pBig);
        cv.drawText("\u00B0", padX + numW + Ui.dpf(c, 1),
                tBase - size * 0.34f, pUnit);

        // m156：右上角小图标（温度右侧空白区，现象行以上的三角地带）
        float panelHalf = Math.min((tBase - padTop) * 0.5f,
                (innerW - numW - degW) * 0.5f - Ui.dpf(c, 2f));
        if (panelHalf >= Ui.dpf(c, 7f)) {
            int slot = WeatherIconCode.slotOfWmo(wmoCode, NightMode.isNight(c));
            weatherIcons.draw(cv, c, pw - padX - panelHalf, padTop + (tBase - padTop) / 2f,
                    panelHalf, slot, has ? tempColorOn : tempColorOff, false);
        }

        // ---- 现象：温度正下方 ----
        float subAscent = pSub.ascent(), subDescent = pSub.descent();
        float sBase = tBase + bigDescent + Ui.dpf(c, 2.5f) - subAscent;
        String cond = Ui.ellipsize(pSub, sub, innerW);
        cv.drawText(cond, padX, sBase, pSub);

        // 高度低于 108dp 撤城市行；温度和现象是底线。
        boolean full = ph >= Ui.dp(c, 108);
        boolean cityRow = full && city != null && city.length() > 0;
        float pinR = Math.min(Ui.dpf(c, 4.5f), ph * 0.035f);

        // ---- 城市 + 定位标：底部整行 ----
        if (cityRow) {
            float cityX = padX + pinR * 1.7f;
            float cityAvail = pw - cityX - padX - Ui.dpf(c, 3f);
            if (cityAvail > pSub.measureText("\u5317")) {
                float cBase = ph - padBot - subDescent;
                drawPin(cv, padX + pinR, cBase - pinR * 1.9f, pinR, has);
                // m360：城市名三级降级。基准字号取 pSub 当前值，
                // city/宽度没变时直接读缓存，onDraw 零分配。
                float baseSize = pSub.getTextSize();
                if (!city.equals(cityLayoutKeyCity) || cityAvail != cityLayoutKeyW) {
                    WeatherTextPolicy.CityLayout lay =
                            WeatherTextPolicy.cityLayout(city, baseSize, cityAvail);
                    cityLayoutKeyCity = city;
                    cityLayoutKeyW = cityAvail;
                    cityLayoutText = lay.text;
                    cityLayoutScale = lay.sizeScale;
                }
                pSub.setTextSize(baseSize * cityLayoutScale);
                // 再用真实 Paint 测量兜底（latin/全角混排时估算偏差由它收住）。
                String name = Ui.ellipsize(pSub, cityLayoutText, cityAvail);
                cv.drawText(name, cityX, cBase, pSub);
                pSub.setTextSize(baseSize);
            }
        }
    }

    /** 定位标（水滴 pin）：小圆头 + 下尖，城市行前的那个小图标。 */
    private void drawPin(Canvas cv, float cx, float cy, float rr, boolean has) {
        pSolid.setColor(has ? pinColor : Ui.alpha(pinColor, 0.5f));
        cv.drawCircle(cx, cy - rr * 0.14f, rr * 0.85f, pSolid);
        tmpPath.reset();
        tmpPath.moveTo(cx - rr * 0.52f, cy + rr * 0.34f);
        tmpPath.lineTo(cx, cy + rr * 1.32f);
        tmpPath.lineTo(cx + rr * 0.52f, cy + rr * 0.34f);
        tmpPath.close();
        cv.drawPath(tmpPath, pSolid);
    }

    /** 极限压缩档：现象文字 + 温度横向一组、垂直居中（m128 撤图标）。 */
    private void drawMicro(Canvas cv, Context c, boolean has, String sub) {
        String cond = WeatherTextPolicy.condition(condText, has, fetching);
        float condAvail = Math.min(w * 0.34f, h * 0.42f);
        float condSize = WeatherTextPolicy.inlineTextSize(condAvail, cond,
                Ui.sp(c, 10), Ui.sp(c, 16));
        pCondition.setTextSize(condSize);
        pCondition.setColor(tempColorOff);
        float condW = pCondition.measureText(cond);
        float gap = Ui.dpf(c, 3f);

        String num = has ? tempText : "--";
        float size = Math.min(Ui.sp(c, 18f),
                Math.max(Ui.sp(c, 12f), Math.min(w - condW - gap, h * 0.42f)));
        pBig.setTextSize(size);
        float numW = pBig.measureText(num);
        float degW = pUnit.measureText("°");
        float total = condW + gap + numW + degW;
        if (total > w && total > 0) {
            size = Math.max(Ui.sp(c, 11f), size * (w / total) * 0.96f);
            pBig.setTextSize(size);
            numW = pBig.measureText(num);
            total = condW + gap + numW + degW;
        }

        float x = Math.max(0f, (w - total) / 2f);
        float mid = h / 2f;
        float condBase = mid - (pCondition.ascent() + pCondition.descent()) / 2f;
        cv.drawText(cond, x, condBase, pCondition);

        float base = mid - (pBig.ascent() + pBig.descent()) / 2f;
        pBig.setColor(has ? tempColorOn : tempColorOff);
        float tx = x + condW + gap;
        cv.drawText(num, tx, base, pBig);
        cv.drawText("°", tx + numW, base - size * 0.30f, pUnit);
    }

    // ---- 天气文字 ----

    /**
     * 右侧窄栏：温度 / 现象两行当成一组整体垂直居中（m128 撤掉图标行）。
     *
     * 不画「天气」标签 —— 这一栏只有天气，标签是纯噪声。温度字号按宽度反推，
     * 时间卡的右栏只有卡宽的三成多，34sp 会顶穿。
     */
    private void drawStack(Canvas cv, Context c, boolean has, String sub) {
        float gap = Ui.dpf(c, 3f);

        String num = has ? tempText : "--";
        float size = Math.min(Ui.sp(c, 30), Math.max(Ui.sp(c, 16), w * 0.36f));
        pBig.setTextSize(size);
        float unitW = pUnit.measureText("°C") + Ui.dpf(c, 1);
        float needW = pBig.measureText(num) + unitW;
        if (needW > w && needW > 0) {
            pBig.setTextSize(Math.max(Ui.sp(c, 12), size * w / needW));
            needW = pBig.measureText(num) + unitW;
        }

        float bigAscent = pBig.ascent(), bigDescent = pBig.descent();
        float tempH = bigDescent - bigAscent;
        float subAscent = pSub.ascent(), subDescent = pSub.descent();
        float subH = subDescent - subAscent;

        float total = tempH + gap + subH;
        float top = Math.max(0f, (h - total) / 2f);

        float base = top - bigAscent;
        pBig.setColor(has ? tempColorOn : tempColorOff);
        float numW = pBig.measureText(num);
        float tx = (w - needW) / 2f;
        cv.drawText(num, tx, base, pBig);
        cv.drawText("°C", tx + numW + Ui.dpf(c, 1), base - Ui.dpf(c, 1), pUnit);

        String cond = Ui.ellipsize(pSub, sub, w);
        cv.drawText(cond, (w - pSub.measureText(cond)) / 2f,
                top + tempH + gap - subAscent, pSub);
    }
}
