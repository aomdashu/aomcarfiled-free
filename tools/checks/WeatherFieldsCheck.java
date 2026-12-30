/**
 * m602：天气数据字段补齐（用户选 A：只补数据不扩 UI）。
 *
 * <p>纯逻辑（{@link cn.aomcarfiled.data.WeatherFormat}）+ 源码接线断言：
 * 新字段必须真的进了请求 URL，否则"补了字段但没取"是自欺。
 */
public final class WeatherFieldsCheck {

    private static int passed, failed;

    public static void main(String[] args) {
        String f = "cn.aomcarfiled.data.WeatherFormat";

        check("八方位：0°=北风", "\u5317\u98ce".equals(dirName(0)));
        check("八方位：45°=东北风", "\u4e1c\u5317\u98ce".equals(dirName(45)));
        check("八方位：337.5° 归北风（跨 360 的边界）", "\u5317\u98ce".equals(dirName(337.5)));
        check("八方位：360°=北风而不是越界", "\u5317\u98ce".equals(dirName(360)));
        check("八方位：NaN 给空串", "".equals(dirName(Double.NaN)));
        check("八方位：越界给空串", "".equals(dirName(-1)));

        check("蒲福：0.5km/h=0级", beaufort(0.5) == 0);
        check("蒲福：12km/h=3级", beaufort(12) == 3);
        check("蒲福：40km/h=6级", beaufort(40) == 6);
        check("蒲福：200km/h 夹到 12级", beaufort(200) == 12);
        check("蒲福：NaN=-1（未知）", beaufort(Double.NaN) == -1);

        check("文案：东南风 3级", "\u4e1c\u5357\u98ce 3\u7ea7".equals(windText(12, 135)));
        check("文案：风速缺 → 只给风向", "\u5317\u98ce".equals(windText(Double.NaN, 0)));
        check("文案：风向缺 → 只给风级", "3\u7ea7".equals(windText(12, Double.NaN)));
        check("湿度：62%", "\u6e7f\u5ea6 62%".equals(humidityText(62.4)));
        check("湿度：缺省空串", "".equals(humidityText(Double.NaN)));
        check("湿度：越界空串", "".equals(humidityText(120)));

        String src = src("app/src/main/java/cn/aomcarfiled/data/OpenMeteoSource.java");
        check("接线：请求里带了湿度/风速/风向/降水",
                src.contains("relative_humidity_2m") && src.contains("wind_speed_10m")
                        && src.contains("wind_direction_10m") && src.contains("precipitation"));
        check("接线：daily 里带了 sunrise/sunset",
                src.contains("sunrise,sunset"));
        check("接线：缺字段不废整次取数（opt/optTime 兜 NaN/-1）",
                src.contains("private static double opt(") && src.contains("private static int optTime("));

        System.out.println("SUMMARY weather_fields " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }

    private static String dirName(double d) { return cn.aomcarfiled.data.WeatherFormat.dirName(d); }
    private static int beaufort(double k) { return cn.aomcarfiled.data.WeatherFormat.beaufort(k); }
    private static String windText(double k, double d) { return cn.aomcarfiled.data.WeatherFormat.windText(k, d); }
    private static String humidityText(double p) { return cn.aomcarfiled.data.WeatherFormat.humidityText(p); }

    private static String src(String rel) {
        try {
            return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(rel)),
                    java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) { return ""; }
    }

    private static void check(String n, boolean ok) {
        if (ok) { passed++; System.out.println("PASS " + n); }
        else { failed++; System.out.println("FAIL " + n); }
    }
}
