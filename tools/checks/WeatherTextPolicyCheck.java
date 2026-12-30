import cn.aomcarfiled.data.WeatherTextPolicy;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/** m128：天气从位图改文字后的取文/字号口径，以及图标绘制链路确实被拔掉。 */
public final class WeatherTextPolicyCheck {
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

    public static void main(String[] args) {
        check("有数据直接用数据源现象文字",
                "多云".equals(WeatherTextPolicy.condition("多云", true, false))
                        && "晴".equals(WeatherTextPolicy.condition("晴", true, true)));
        check("无数据区分取数中与未获取",
                WeatherTextPolicy.FETCHING.equals(
                        WeatherTextPolicy.condition(null, false, true))
                        && WeatherTextPolicy.NO_DATA.equals(
                        WeatherTextPolicy.condition(null, false, false)));
        check("有数据但空串按未获取兜底",
                WeatherTextPolicy.NO_DATA.equals(WeatherTextPolicy.condition("", true, false)));
        check("方框字号按字数收敛且留边",
                near(WeatherTextPolicy.slotTextSize(100f, "晴", 12f, 42f), 40f)
                        && near(WeatherTextPolicy.slotTextSize(100f, "多云", 12f, 42f), 40f)
                        && near(WeatherTextPolicy.slotTextSize(100f, "未获取", 12f, 42f),
                        100f * 0.86f / 3f));
        check("方框字号钳位且不顶格",
                WeatherTextPolicy.slotTextSize(0f, "晴", 12f, 42f) == 12f
                        && near(WeatherTextPolicy.slotTextSize(1000f, "晴", 12f, 42f), 42f)
                        && WeatherTextPolicy.fits(100f, "多云", 40f)
                        && !WeatherTextPolicy.fits(100f, "多云", 50f));
        check("行内字号只按可用宽缩放并钳位",
                near(WeatherTextPolicy.inlineTextSize(60f, "晴", 12f, 18f), 18f)
                        && WeatherTextPolicy.inlineTextSize(30f, "毛毛雨", 12f, 18f) == 12f
                        && WeatherTextPolicy.inlineTextSize(-1f, "晴", 12f, 18f) == 12f);

        // m360：城市名三级降级（原样 → 缩字号 → 行政区后缀截断）
        WeatherTextPolicy.CityLayout c1 = WeatherTextPolicy.cityLayout("北京", 20f, 100f);
        check("城市名①放得下原样不缩", c1.tier == 1 && near(c1.sizeScale, 1f)
                && "北京".equals(c1.text));
        WeatherTextPolicy.CityLayout c2 = WeatherTextPolicy.cityLayout("哈尔滨市", 20f, 60f);
        check("城市名②放不下缩字号但不破72%下限",
                c2.tier == 2 && c2.sizeScale >= WeatherTextPolicy.CITY_MIN_SCALE - 0.0001f
                        && c2.sizeScale < 1f && "哈尔滨市".equals(c2.text));
        // "昆明市盘龙区" 6 字，20*0.72=14.4px/字，maxW=40px → 只能放 2 字+省略号；
        // 后缀截断应落在"盘龙区"？不——charsFit=40/14.4-1≈1，取前 1 字，无后缀→硬截 1 字。
        WeatherTextPolicy.CityLayout c3 = WeatherTextPolicy.cityLayout("西双版纳傣族自治州", 20f, 44f);
        check("城市名③缩到下限仍超则后缀截断带省略号",
                c3.tier == 3 && near(c3.sizeScale, WeatherTextPolicy.CITY_MIN_SCALE)
                        && c3.text.endsWith("…") && c3.text.length() < 9);
        // 后缀优先：在能放下的字数内若有行政区后缀，断在后缀之后
        WeatherTextPolicy.CityLayout c4 = WeatherTextPolicy.cityLayout("昆明市盘龙区", 20f, 58f);
        check("城市名③后缀断行优先于硬截（读起来自然）",
                c4.tier == 3 && c4.text.startsWith("昆明市") && c4.text.endsWith("…"));
        check("城市名空值安全", WeatherTextPolicy.cityLayout(null, 20f, 100f).tier == 1
                && "".equals(WeatherTextPolicy.cityLayout("", 20f, 100f).text));
        // 绘制侧确实接了三级降级缓存且 onDraw 不再一刀切省略号
        String wsrc = src("app/src/main/java/cn/aomcarfiled/widget/WeatherWidget.java");
        check("WeatherWidget 城市行接入三级降级缓存",
                wsrc.contains("cityLayout(city, baseSize, cityAvail)")
                        && wsrc.contains("cityLayoutKeyW")
                        && !wsrc.contains("Ui.ellipsize(pSub, city, cityAvail)"));

        String widget = src("app/src/main/java/cn/aomcarfiled/widget/WeatherWidget.java");
        String garden = src("app/src/main/java/cn/aomcarfiled/garden/GardenView.java");
        String time = src("app/src/main/java/cn/aomcarfiled/card/TimeCard.java");
        // m156：天气图标回归——桌面 WeatherWidget 重新接入和风位图绘制器
        //（m128 的撤除断言反转；负一屏维持无图标口径不变）。
        check("桌面天气组件恢复位图图标（条件模式纯文字保留）",
                widget.contains("setConditionOnly")
                        && widget.contains("import cn.aomcarfiled.ui.WeatherIcons")
                        && widget.contains("weatherIcons.draw")
                        && widget.contains("WeatherIconCode"));
        check("负一屏天气不再持有/绘制位图图标",
                (garden.contains("WeatherTextPolicy") || garden.contains("WeatherHeaderPolicy"))
                        && !garden.contains("import cn.aomcarfiled.ui.WeatherIcons")
                        && !garden.contains("WeatherIcons weatherIcons")
                        && !garden.contains("weatherIcons.draw"));
        check("时间卡右上角切到纯文字模式",
                time.contains("weather.setConditionOnly(true)")
                        && !time.contains("setIconOnly"));

        System.out.println("SUMMARY weather_text_policy " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }
}
