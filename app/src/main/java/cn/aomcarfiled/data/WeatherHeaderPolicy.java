package cn.aomcarfiled.data;

/**
 * m130：天气标题口径；m132：时间卡单行「阴/19°」；m133：负一屏天气并入日期行、不再显示城市；
 * m134：小卡（半尺寸档）天气按 em 宽度定字号；m136：数字档天气列再加宽、字号上限同步抬高
 * （纯 Java，可离线断言）。
 *
 * 用户「上面天气增加气温，下面替换为定位」：
 *   - 天气框大字区现在是两行——上排中文现象（阴/晴…），下排气温（19°）；
 *   - 卡片底部摘要行右侧不再重复"阴/19°"，改成定位城市名（杭州）。
 *
 * 这里只做三件可断言的事：温度/定位取文、两行字号、方框是否放得下。
 * 不依赖 Android、不持有 Context；绘制侧只拿返回值去 setTextSize/drawText。
 */
public final class WeatherHeaderPolicy {

    /** 无温度的占位（红线：无真实数据用 --，不拿晴/阴顶替）。 */
    public static final String NO_TEMP = "--";

    /**
     * m136：数字档天气列左缘往时钟盒里吃进的卡宽比例（用户「天气列加宽」）。
     *
     * m134 给的是 0.10——列变宽了，但字号上限留在 20sp，实机上「阴/19°」只有
     * 17px 高、比下方定位城市（12sp）还小，加宽出的那点宽度全被上限吃掉。这次把
     * 比例提到 0.26（列宽 0.42W → 0.58W），并让上限跟着抬（见 {@link #CARD_LINE_MAX_SP}），
     * 加宽出来的横向空间才真的换成可见的字面宽度。
     */
    public static final float CARD_WIDEN_RATIO = 0.26f;

    /**
     * m136：数字档天气字号上限（sp）。数字档整块按半尺寸绘制，26sp 落在屏上约 23px，
     * 与下方定位城市同一量级略大一档；上限若仍留 20sp，加宽列宽在视觉上是零变化
     * （文字中心由列右缘与方形内容区决定，与列左缘无关）。
     */
    public static final float CARD_LINE_MAX_SP = 26f;

    private WeatherHeaderPolicy() {}

    /**
     * m136：数字档天气列左缘（卡片本地 x）。列宽 = 卡宽 - 左缘，右缘始终贴卡右缘。
     * 时钟盒只占卡宽 68%，列最多吃到时钟盒左端；卡窄到算不出来就退回贴时钟盒。
     */
    public static int cardWeatherLeft(int clockWidth, int cardWidth) {
        if (clockWidth <= 0 || cardWidth <= 0) return Math.max(0, clockWidth);
        return Math.max(0, clockWidth - Math.round(cardWidth * CARD_WIDEN_RATIO));
    }


    /**
     * 气温文本：有数据显示"19°"；无数据显示"--"。
     * tempText 约定为已经取整、不带度号的纯数字（见 WeatherWidget.syncWeather）。
     */
    public static String temperature(String tempText, boolean has) {
        if (!has) return NO_TEMP;
        if (tempText == null || tempText.length() == 0) return NO_TEMP;
        return tempText + "°";
    }

    /**
     * 定位文本：有城市名用城市名，没有就空串。
     * 不造"定位中/未知位置"——没配过城市就是没数据，摘要行自己会降级到日期。
     */
    public static String location(String city) {
        return city == null ? "" : city.trim();
    }

    /**
     * m133：负一屏天气并入大时钟下方的日期行，不再另画天气块和城市定位。
     * 有天气结果才在日期后追加「 · 阴/19°」；没结果/关开关就只返回原日期，
     * 不写死城市、也不往日期里塞 "--" 占位。
     */
    public static String gardenDateLine(String date, String cond, String tempText,
                                        boolean hasWeather) {
        if (date == null || date.length() == 0) return "";
        if (!hasWeather) return date;
        String weather = headerLine(cond, tempText, true);
        if (NO_TEMP.equals(weather)) return date;
        return date + "  ·  " + weather;
    }

    /**
     * m132：时间卡天气格改成单行「阴/19°」。有数据才拼现象与气温；
     * 没数据只给 "--"，不拿"未获取"当天气现象造一个假串。
     */
    public static String headerLine(String cond, String tempText, boolean has) {
        if (!has) return NO_TEMP;
        String c = cond == null || cond.length() == 0 ? WeatherTextPolicy.NO_DATA : cond;
        return c + "/" + temperature(tempText, true);
    }

    /**
     * m134：一行文字的 em 宽度。CJK 一字约一 em，数字/斜杠/度号都窄得多。
     *
     * 旧口径把「阴/19°」当 5 个全角字符估宽，可用宽 113px 只能算到 21px 字号；
     * 小卡还要再缩一半，落到 10px 上下——用户「加大时间小卡片模式下的天气」正是
     * 这个原因。按字宽类别折算真实占位（阴/19° ≈ 3.0em），同样的列宽就能放大。
     */
    public static float lineEm(String text) {
        if (text == null) return 0f;
        float sum = 0f;
        for (int i = 0; i < text.length(); i++) {
            sum += charEm(text.charAt(i));
        }
        return sum;
    }

    /** 单字宽度（em）：空白最窄，斜杠/点/冒号半角偏窄，数字半角，其余按全角。 */
    private static float charEm(char ch) {
        if (ch == ' ') return 0.3f;
        if (ch == '°') return 0.45f;
        if (ch == '/' || ch == '.' || ch == ',' || ch == ':') return 0.35f;
        if (ch < 0x2E80) return 0.6f;
        return 1f;
    }

    /**
     * m134：时间卡天气列（数字档整体半尺寸）的字号。
     *
     * 按 {@link #lineEm} 折算的整行占宽反推，可用高只留 52% 呼吸位，再夹调用方区间。
     * 纯函数，绘制侧只拿返回值 setTextSize，不在这里碰 Paint。
     */
    public static float cardLineSize(float availWidth, float availHeight,
                                     String text, float min, float max) {
        if (availWidth <= 0f || availHeight <= 0f || text == null || text.length() == 0) return min;
        float em = lineEm(text);
        if (em <= 0f) return min;
        float byWidth = availWidth * 0.94f / em;
        return WeatherTextPolicy.clamp(min, max, Math.min(byWidth, availHeight * 0.52f));
    }

    /**
     * 单行字号：按可用宽摊到整串（不只按现象字数），再按可用高留一半呼吸位。
     * 天气列比方形内容区宽，用 w 而不是 min(w,h) 才能把「阴/19°」写清楚。
     */
    public static float inlineSize(float availWidth, float availHeight,
                                   String text, float min, float max) {
        if (availWidth <= 0f || availHeight <= 0f || text == null || text.length() == 0) return min;
        float byWidth = WeatherTextPolicy.inlineTextSize(availWidth, text, min, max);
        return WeatherTextPolicy.clamp(min, max, Math.min(byWidth, availHeight * 0.52f));
    }

    /** 单行判据：字宽不越可用宽的 94%，字高不越可用高的一半（含浮点余量）。 */
    public static boolean inlineFits(float availWidth, float availHeight, String text, float size) {
        if (availWidth <= 0f || availHeight <= 0f || text == null || text.length() == 0
                || size <= 0f) return false;
        return size * text.length() <= availWidth * 0.94f + 0.01f
                && size <= availHeight * 0.52f + 0.01f;
    }

    /**
     * 两行布局的大字字号：现象沿方框口径取，再按"大字 + 缝 + 温度行"总高
     * 是否超过方框的 92% 收敛。留 8% 呼吸位，避免第二行顶到格子底。
     */
    public static float headlineSize(float side, String cond, float min, float max, float gap) {
        float head = WeatherTextPolicy.slotTextSize(side, cond, min, max);
        float temp = tempSize(head, min, max);
        float block = head + Math.max(0f, gap) + temp;
        if (block > side * 0.92f && block > 0f) {
            head = Math.max(min, head * (side * 0.92f / block));
        }
        return WeatherTextPolicy.clamp(min, max, head);
    }

    /** 温度行字号：大字的固定比例，再夹到调用方区间。 */
    public static float tempSize(float headline, float min, float max) {
        return WeatherTextPolicy.clamp(min, max, headline * 0.42f);
    }

    /** 两行总高判据，供离线断言：不越方框（含 0.01 浮点余量）。 */
    public static boolean fits(float side, float headline, float temp, float gap) {
        if (side <= 0f || headline <= 0f || temp <= 0f) return false;
        return headline + Math.max(0f, gap) + temp <= side * 0.92f + 0.01f;
    }
}
