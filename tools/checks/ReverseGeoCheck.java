import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * m601：坐标→城市名的取值优先级，以及定位兜底链路是否真的接上。
 *
 * <p>网络不测（离线套件不碰网），测的是**解析与接线**：
 * Nominatim 的 address 里 city/town/county/state 的优先级、脏输入不炸、
 * 以及 CityLocator 里 PASSIVE 与陈旧兜底确实写进了代码。
 */
public final class ReverseGeoCheck {

    private static int passed, failed;

    public static void main(String[] args) {
        // 地级市
        eq("地级市取 city",
                "\u676d\u5dde\u5e02", city("{\"address\":{\"city\":\"\u676d\u5dde\u5e02\",\"state\":\"\u6d59\u6c5f\u7701\"}}"));
        // 县级市/镇只有 town
        eq("县级市回退 town", "\u957f\u5174\u53bf",
                city("{\"address\":{\"town\":\"\u957f\u5174\u53bf\",\"county\":\"\u6e56\u5dde\u5e02\"}}"));
        // 只有 county
        eq("再回退 county", "\u5b89\u5409\u53bf",
                city("{\"address\":{\"county\":\"\u5b89\u5409\u53bf\",\"state\":\"\u6d59\u6c5f\u7701\"}}"));
        // 只有省
        eq("最后回退 state", "\u6d59\u6c5f\u7701", city("{\"address\":{\"state\":\"\u6d59\u6c5f\u7701\"}}"));
        // 空串当没有
        eq("city 空串要跳过", "\u5b89\u5409\u53bf",
                city("{\"address\":{\"city\":\"\",\"county\":\"\u5b89\u5409\u53bf\"}}"));
        // 无关键不误取
        eq("不把 country 当城市", null, city("{\"address\":{\"country\":\"\u4e2d\u56fd\"}}"));
        // 没有 address / 坏输入
        eq("没有 address", null, city("{\"display_name\":\"x\"}"));
        eq("null 输入", null, city(null));
        eq("截断的 json 不炸", null, city("{\"address\":{\"city\""));

        String locator = src("app/src/main/java/cn/aomcarfiled/data/CityLocator.java");
        check("m601 · 缓存位置把 PASSIVE 一起看（原车百度定位融合点的等价物）",
                locator.contains("LocationManager.PASSIVE_PROVIDER"));
        check("m601 · 两轮都失败时用陈旧点兜底（不再出现\u201c城市名突然空掉\u201d）",
                locator.contains("staleFallback"));
        check("m601 · 内置表匹配不到时补一次逆地理，且坐标对不上不覆盖",
                locator.contains("ReverseGeo.lookup(")
                        && locator.contains("Math.abs(Prefs.weatherLat(app) - lat)"));

        System.out.println("SUMMARY reverse_geo " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }

    private static String city(String json) {
        return cn.aomcarfiled.data.ReverseGeoParser.cityFromJson(json);
    }

    private static void eq(String name, String want, String got) {
        boolean ok = want == null ? got == null : want.equals(got);
        check(name + (ok ? "" : "  (want=" + want + ", got=" + got + ")"), ok);
    }

    private static String src(String rel) {
        try {
            return new String(Files.readAllBytes(Paths.get(rel)),
                    java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    private static void check(String name, boolean ok) {
        if (ok) { passed++; System.out.println("PASS " + name); }
        else { failed++; System.out.println("FAIL " + name); }
    }
}
