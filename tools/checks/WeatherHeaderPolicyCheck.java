import cn.aomcarfiled.data.WeatherHeaderPolicy;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/** m130：天气标题加气温；m132：时间卡单行阴/19°；m133：负一屏天气并入日期行；m134：小卡字号按 em 放大。 */
public final class WeatherHeaderPolicyCheck {
    private static int passed, failed;

    private static void check(String name, boolean ok) {
        if (ok) { passed++; System.out.println("PASS " + name); }
        else { failed++; System.out.println("FAIL " + name); }
    }

    private static boolean near(float a, float b) {
        return Math.abs(a - b) < 0.0001f;
    }

    private static String src(String rel) {
        try {
            Path p = Paths.get(rel);
            return new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
        } catch (Throwable t) {
            return "";
        }
    }

    /**
     * m308：剥掉注释后的源码，用于「某标识符必须/不得出现」这类扫描断言。
     *
     * <p>为什么需要：源码扫描断言最容易踩的坑是**注释里提到过**那个标识符。
     * m308 把定位城市从时间卡上撤掉时，注释里为了解释"城市数据仍在
     * Prefs.weatherCityName 里"所以写了这个串，结果 {@code contains} 判成
     * "还在读城市" —— 断言红了，但代码其实是对的。
     *
     * <p>只做最小剥离：块注释 {@code /* *\/} 与行注释 {@code //}。不追求
     * 完整词法分析（字符串里的 "//" 会被误当注释，但本工程的路径串不会
     * 出现在这两种判据里）。
     */
    private static String code(String src) {
        StringBuilder out = new StringBuilder(src.length());
        int i = 0;
        int n = src.length();
        while (i < n) {
            char c = src.charAt(i);
            if (c == '/' && i + 1 < n && src.charAt(i + 1) == '*') {
                int end = src.indexOf("*/", i + 2);
                i = end < 0 ? n : end + 2;
            } else if (c == '/' && i + 1 < n && src.charAt(i + 1) == '/') {
                int end = src.indexOf('\n', i + 2);
                i = end < 0 ? n : end;
            } else {
                out.append(c);
                i++;
            }
        }
        return out.toString();
    }

    public static void main(String[] args) {
        check("有数据显示带度号的气温",
                "19°".equals(WeatherHeaderPolicy.temperature("19", true))
                        && "-3°".equals(WeatherHeaderPolicy.temperature("-3", true)));
        check("无数据/空串落 -- 占位",
                WeatherHeaderPolicy.NO_TEMP.equals(WeatherHeaderPolicy.temperature("19", false))
                        && WeatherHeaderPolicy.NO_TEMP.equals(
                        WeatherHeaderPolicy.temperature("", true))
                        && WeatherHeaderPolicy.NO_TEMP.equals(
                        WeatherHeaderPolicy.temperature(null, true)));
        check("定位取城市名并去空格",
                "杭州".equals(WeatherHeaderPolicy.location("杭州"))
                        && "杭州".equals(WeatherHeaderPolicy.location("  杭州  "))
                        && "".equals(WeatherHeaderPolicy.location(null))
                        && "".equals(WeatherHeaderPolicy.location("")));
        // m133：负一屏右上角天气块整撤，天气并进日期行；没天气就只留日期，不写城市
        check("负一屏天气并入日期行且不造城市",
                "11月16日 周一  ·  阴/19°".equals(WeatherHeaderPolicy.gardenDateLine(
                        "11月16日 周一", "阴", "19", true))
                        && "11月16日 周一".equals(WeatherHeaderPolicy.gardenDateLine(
                        "11月16日 周一", "阴", "19", false))
                        && "".equals(WeatherHeaderPolicy.gardenDateLine("", "阴", "19", true)));
        // m132：时间卡天气从两行合成一行「阴/19°」，无数据只给 --
        check("天气标题单行取文阴/19°",
                "阴/19°".equals(WeatherHeaderPolicy.headerLine("阴", "19", true))
                        && "晴/-3°".equals(WeatherHeaderPolicy.headerLine("晴", "-3", true))
                        && WeatherHeaderPolicy.NO_TEMP.equals(
                        WeatherHeaderPolicy.headerLine("阴", "19", false))
                        && "未获取/19°".equals(WeatherHeaderPolicy.headerLine("", "19", true)));
        check("温度字号是大字固定比例且钳位",
                near(WeatherHeaderPolicy.tempSize(40f, 11f, 20f), 16.8f)
                        && WeatherHeaderPolicy.tempSize(10f, 11f, 20f) == 11f
                        && WeatherHeaderPolicy.tempSize(100f, 11f, 20f) == 20f);
        // 天气列比方形内容区宽：单行按整串摊宽，不能再用 min(w,h) 把 5 字挤成蝇头
        float oneLine = WeatherHeaderPolicy.inlineSize(110f, 96f, "阴/19°", 10f, 20f);
        check("单行字号按整串宽度收敛且放得下",
                oneLine > 10f && oneLine <= 20f
                        && WeatherHeaderPolicy.inlineFits(110f, 96f, "阴/19°", oneLine)
                        && !WeatherHeaderPolicy.inlineFits(40f, 96f, "阴/19°", oneLine)
                        && WeatherHeaderPolicy.inlineSize(0f, 96f, "阴/19°", 10f, 20f) == 10f);

        // 两行叠起来必须留在方框里：大字 40 + 缝 2 + 温度 16.8 = 58.8 < 100*0.92
        check("两行总高不越方框",
                WeatherHeaderPolicy.fits(100f, 40f, 16.8f, 2f)
                        && !WeatherHeaderPolicy.fits(100f, 80f, 20f, 2f)
                        && !WeatherHeaderPolicy.fits(0f, 40f, 16f, 2f));
        // 极窄方框要按总高收敛大字；大字不能保持满值把第二行顶出去
        float tightHead = WeatherHeaderPolicy.headlineSize(60f, "阴", 14f, 42f, 2f);
        check("窄方框按总高收敛大字",
                tightHead < 42f
                        && WeatherHeaderPolicy.fits(60f, tightHead,
                        WeatherHeaderPolicy.tempSize(tightHead, 14f, 42f), 2f));
        check("宽方框大字不被多余收敛",
                near(WeatherHeaderPolicy.headlineSize(200f, "阴", 14f, 42f, 2f), 42f));

        String widget = src("app/src/main/java/cn/aomcarfiled/widget/WeatherWidget.java");
        String time = src("app/src/main/java/cn/aomcarfiled/card/TimeCard.java");
        check("天气大字区改成单行阴/19°",
                widget.contains("WeatherHeaderPolicy.headerLine(cond, tempText, has)")
                        && widget.contains("WeatherHeaderPolicy.cardLineSize")
                        && widget.contains("cv.drawText(line,")
                        && !widget.contains("WeatherHeaderPolicy.headlineSize")
                        && !widget.contains("WeatherHeaderPolicy.tempSize(headSize"));
        // m134：小卡天气字号要按字宽类别摊（阴/19° ≈ 3em），不再当 5 个全角字
        check("单行 em 宽度按字宽类别折算",
                near(WeatherHeaderPolicy.lineEm("阴/19°"), 3.0f)
                        && near(WeatherHeaderPolicy.lineEm("晴/19°"), 3.0f)
                        && near(WeatherHeaderPolicy.lineEm("多云/19°"), 4.0f)
                        && WeatherHeaderPolicy.lineEm("") == 0f
                        && WeatherHeaderPolicy.lineEm(null) == 0f);
        float card = WeatherHeaderPolicy.cardLineSize(113f, 124f, "阴/19°", 10f, 31.5f);
        check("小卡天气字号按 em 放大且不超上限",
                near(card, 31.5f)
                        && card > WeatherHeaderPolicy.inlineSize(113f, 124f, "阴/19°", 10f, 31.5f)
                        && near(WeatherHeaderPolicy.cardLineSize(113f, 124f, "晴/19°", 10f, 31.5f), 31.5f)
                        && WeatherHeaderPolicy.cardLineSize(113f, 124f, "雷阵雨/19°", 10f, 31.5f) < 31.5f
                        && WeatherHeaderPolicy.cardLineSize(0f, 124f, "阴/19°", 10f, 31.5f) == 10f);
        /*
         * m308（用户「删除时间卡片的定位城市」）：这条断言原来是 m130 的
         * 「摘要行接入定位城市而非天气串」——强校验 TimeCard 源码里出现
         * WeatherHeaderPolicy.location / Prefs.weatherCityName。
         *
         * 需求反过来了：城市不再上卡。断言改成验**新**语义，仍是源码扫描：
         *   · refreshWeather() 仍存在（它是唯一的挂点，不能悄悄消失）
         *   · 但不再读 location(...) / weatherCityName（城市不许回到卡上）
         *   · locationLine 仍是空串（绘制层靠这个走"只画日期"分支）
         *
         * 为什么用 code() 而不是直接 contains：本文件的注释里为了解释
         * "城市数据仍在 Prefs.weatherCityName 里"写了那个串，直接扫会被
         * 注释误判成"还在读城市"。见 code() 的注释。
         */
        String tcode = code(time);
        check("摘要行不再显示定位城市（m308 删除）",
                tcode.contains("refreshWeather")
                        && !tcode.contains("WeatherHeaderPolicy.location(")
                        && !tcode.contains("Prefs.weatherCityName")
                        && tcode.contains("locationLine = \"\"")
                        && tcode.contains("summary.updateSplitText(fullDate, shortDate, tinyDate, locationLine)"));
        // m132：定位城市必须按天气列中心画，不能再贴卡右缘（两者中心不齐）
        // m134：列中心改由「列左缘 + 平移 + 半宽」推，加宽后仍共用竖轴
        /*
         * m484（用户「天气图还在随卡片高度乱飞」）：列中心的表达换了。
         *
         * <h4>为什么改</h4>
         * 旧式 `viewW × weatherScale / 2f` 把缩放后的半宽再折半一次，
         * 而 View 缩放**围绕自身中心** —— 可见区的中心与未缩放 View 的中心
         * 是同一点 `translationX + viewW/2`。
         * 旧式实测偏左，且 mini 档 View 宽是**整卡宽**（382px）而可见只有 145px，
         * 混着算会让天气列中心偏出去一截。
         *
         * 断言仍守原意：「列中心按平移 + 半宽推，且不贴卡右缘」。
         */
        check("定位城市与天气列共用竖轴",
                time.contains("summary.setLocationCenterX(weatherCenterX)")
                        && time.contains("weatherCenterX = weatherLeft + weatherX + viewW / 2f")
                        && time.contains("locationCenterX - cityW / 2f")
                        && !time.contains("getWidth() - paint.measureText(weatherText), baseline, paint"));
        // m136：用户「天气列加宽」——列左缘吃进 26% 卡宽，字号上限同步抬到 26sp
        /*
         * m462（用户给了参考图「样式三改为如图，天气合理放置」）：
         * 小卡档天气从「右上角一列」改成「顶部一整行、左缘归 0」。
         *
         * 这条断言原来锁的是 `weather.layout(weatherLeft, 0, width, clockHeight)`
         * —— 四个参数的左上/右下写法。新版式里小卡档还要把**高度**收成天气行
         * （MINI_WEATHER_ROW_DP），否则 WeatherWidget 落进"正常排法"把三块
         * 散件拉满整卡。所以断言改成验"两个分支都在 + 小卡走行高"。
         */
        /*
         * m486：布局表达式按档分了。
         *
         * <h4>为什么改断言</h4>
         * 原断言的 `weather.layout(weatherLeft, weatherTop, width, weatherBottom)`
         * 是"一整块铺满"的单一写法。m486 把小卡档改成"View 就是图标"（方形、
         * 边长 = 图标直径），数字档仍是整列 —— 两种语义必须分开表达，
         * 单一字符串匹配已经不成立。
         *
         * 断言的**原意**不变：数字档天气列仍按 cardWeatherLeft 加宽、
         * 字号上限仍抬高。这里改验"两个分支都在 + 数字档仍用整列测量"。
         */
        check("数字档天气列加宽并抬高字号上限",
                time.contains("WeatherHeaderPolicy.cardWeatherLeft(clockWidth, width)")
                        && time.contains("weather.measure(MeasureSpec.makeMeasureSpec(width - weatherLeft")
                        && (time.contains("weather.layout(weatherLeft, weatherTop, width, weatherBottom)")
                            || time.contains("weather.layout(weatherLeft, weatherTop,"))
                        && time.contains("MINI_WEATHER_ROW_DP")
                        && widget.contains("Ui.sp(c, WeatherHeaderPolicy.CARD_LINE_MAX_SP)")
                        && WeatherHeaderPolicy.CARD_WIDEN_RATIO > 0.10f
                        && WeatherHeaderPolicy.CARD_LINE_MAX_SP > 20f);
        check("天气列左缘按卡宽比例算且不越左界",
                WeatherHeaderPolicy.cardWeatherLeft(269, 395) == 166
                        && WeatherHeaderPolicy.cardWeatherLeft(269, 500) < 166
                        && WeatherHeaderPolicy.cardWeatherLeft(100, 400) == 0
                        && WeatherHeaderPolicy.cardWeatherLeft(0, 0) == 0);
        String gardenWeather = src("app/src/main/java/cn/aomcarfiled/garden/GardenWeather.java");
        String gardenView = src("app/src/main/java/cn/aomcarfiled/garden/GardenView.java");
        check("负一屏右上角天气块与城市定位已撤",
                gardenWeather.contains("public String tempText()")
                        && !gardenWeather.contains("subText(")
                        && !gardenWeather.contains("cityName(")
                        && !gardenWeather.contains("WeatherHeaderPolicy.gardenSubtitle")
                        && gardenView.contains("WeatherHeaderPolicy.gardenDateLine")
                        && !gardenView.contains("drawRight(")
                        && !gardenView.contains("cityLine")
                        && !gardenView.contains("pWeatherCond"));

        System.out.println("SUMMARY weather_header_policy " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }
}
