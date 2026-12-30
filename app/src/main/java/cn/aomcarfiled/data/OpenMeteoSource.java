package cn.aomcarfiled.data;

import android.os.Handler;
import android.os.Looper;

import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Open-Meteo 免 key 数据源。
 *
 * 两个硬约束：
 *  · 5s 超时 —— 车机在网络差的地方等不起，宁可显示"未获取"也不能让格子卡住；
 *  · JSON 手摘 —— 只取 temperature_2m 和 weather_code 两个字段，值得为它引一整套
 *    JSON 解析器的只有传感器厂，不值得。取子串出错的后果也只是显示错误，可接受。
 */
public final class OpenMeteoSource implements WeatherSource {

    private final Handler main = new Handler(Looper.getMainLooper());

    @Override
    public void fetch(final double lat, final double lon, final Callback cb) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                Result r = null;
                try {
                    String u = "https://api.open-meteo.com/v1/forecast?latitude=" + lat
                            + "&longitude=" + lon
                            + "&current=temperature_2m,weather_code,relative_humidity_2m,"
                            + "wind_speed_10m,wind_direction_10m,precipitation"
                            + "&daily=temperature_2m_max,temperature_2m_min,sunrise,sunset"
                            + "&forecast_days=1&timezone=auto";
                    HttpURLConnection conn = (HttpURLConnection) new URL(u).openConnection();
                    conn.setConnectTimeout(5000);
                    conn.setReadTimeout(5000);
                    conn.setRequestProperty("User-Agent", "leghome/1.0");
                    int code = conn.getResponseCode();
                    if (code == 200) {
                        // m243：天气正常响应 1~3KB，256KB 上限纯属防御。
                        // 超限抛异常走外层 catch 收敛为 r=null —— 不能 return，
                        // 否则跳过方法末尾的 main.post，调用方永远等不到回调。
                        if (HttpBody.oversized(conn, 256 * 1024)) {
                            throw new java.io.IOException("weather body too large");
                        }
                        String body;
                        try (java.io.InputStream in = conn.getInputStream()) {
                            body = HttpBody.readText(in, 256 * 1024);
                        }
                        double temp = Double.parseDouble(extract(body, "temperature_2m"));
                        int wmo = (int) Double.parseDouble(extract(body, "weather_code"));
                        /*
                         * 高低温是"锦上添花"字段：老版本接口没有 daily 块，
                         * 或者服务端改了字段名，都不该让整次请求作废 —— 拿不到就给 NaN，
                         * 天气页少画一行，温度照常显示。
                         */
                        double min = Double.NaN, max = Double.NaN;
                        try {
                            max = Double.parseDouble(extract(body, "temperature_2m_max"));
                            min = Double.parseDouble(extract(body, "temperature_2m_min"));
                        } catch (Throwable ignore) {
                        }
                        /*
                         * m602：以下都是"锦上添花"字段，任何一个解析失败都只让那一项
                         * 变成 NaN/-1，不能把整次取数作废（同 daily 高低温的老做法）。
                         */
                        double hum = opt(body, "relative_humidity_2m");
                        double wind = opt(body, "wind_speed_10m");
                        double deg = opt(body, "wind_direction_10m");
                        double prec = opt(body, "precipitation");
                        int sunrise = optTime(body, "sunrise");
                        int sunset = optTime(body, "sunset");
                        r = new Result(temp, wmo, describe(wmo), min, max,
                                hum, wind, deg, prec, sunrise, sunset);
                    }
                    conn.disconnect();
                } catch (Throwable ignore) {
                    r = null;   // 任何失败都收敛为"没拿到"，调用方显示未获取
                }
                final Result fr = r;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        cb.onResult(fr);
                    }
                });
            }
        }, "weather-fetch").start();
    }

    /**
     * 摘 "key":数值。响应里同一个键名会出现两次 —— current_units 块里是单位字符串
     * （"temperature_2m":"°C"），current 块里才是数值；取第一个命中会拿到 "°C"
     * 直接抛异常，所以必须跳过非数字的命中，取第一个数值型值。
     *
     * daily 块的字段是数组（"temperature_2m_max":[16.4]），值以 '[' 开头。
     * 早先这里只认数字和 '-'，于是 daily 的高低温永远解析失败、天气页少一行 ——
     * 现在多认一个 '['，跳过后取数组第一个元素（forecast_days=1，就只有今天）。
     */
    /** 取不到就 NaN（不抛）：m602 新增字段全部按"缺省即未知"处理。 */
    private static double opt(String json, String key) {
        try {
            return Double.parseDouble(extract(json, key));
        } catch (Throwable ignore) {
            return Double.NaN;
        }
    }

    /**
     * daily.sunrise/sunset 是 ISO 秒字符串（`"2026-12-19T06:52"`），且 units 块里
     * 同名字段是 `"iso8601"`。所以要求被测串里带 ':' 且能切出 HH:mm，否则继续往后找。
     *
     * @return 当天分钟数；没有/-1
     */
    private static int optTime(String json, String key) {
        String needle = "\"" + key + "\"";
        int i = 0;
        while ((i = json.indexOf(needle, i)) >= 0) {
            int c = json.indexOf(':', i + needle.length());
            if (c < 0) break;
            int q1 = json.indexOf('"', c + 1);
            if (q1 < 0) break;
            int q2 = json.indexOf('"', q1 + 1);
            if (q2 < 0) break;
            String v = json.substring(q1 + 1, q2);
            int t = v.indexOf('T');
            if (t >= 0 && v.length() >= t + 6) {
                String hhmm = v.substring(t + 1, t + 6);
                try {
                    int hh = Integer.parseInt(hhmm.substring(0, 2));
                    int mm = Integer.parseInt(hhmm.substring(3, 5));
                    return hh * 60 + mm;
                } catch (Throwable ignore) {
                    // 下一条候选
                }
            }
            i = q2;
        }
        return -1;
    }

    private static String extract(String json, String key) {
        String needle = "\"" + key + "\"";
        int i = 0;
        while ((i = json.indexOf(needle, i)) >= 0) {
            int c = json.indexOf(':', i + needle.length());
            if (c < 0) break;
            int v = c + 1;
            while (v < json.length() && json.charAt(v) == ' ') v++;
            if (v < json.length() && json.charAt(v) == '[') {
                v++;
                while (v < json.length() && json.charAt(v) == ' ') v++;
            }
            if (v < json.length()
                    && (Character.isDigit(json.charAt(v)) || json.charAt(v) == '-')) {
                int e = v + 1;
                while (e < json.length() && "-0123456789.eE".indexOf(json.charAt(e)) >= 0) e++;
                return json.substring(v, e).trim();
            }
            i = c;   // 这次命中是单位串，往后找
        }
        throw new IllegalStateException("no numeric key " + key);
    }

    /** WMO 天气现象代码 → 中文。覆盖常见档，未知的显示"阴"。 */
    static String describe(int code) {
        if (code == 0) return "晴";
        if (code <= 2) return "多云";
        if (code == 3) return "阴";
        if (code == 45 || code == 48) return "雾";
        if (code >= 51 && code <= 57) return "毛毛雨";
        if (code >= 61 && code <= 67) return "雨";
        if (code >= 71 && code <= 77) return "雪";
        if (code >= 80 && code <= 82) return "阵雨";
        if (code == 85 || code == 86) return "阵雪";
        if (code >= 95) return "雷雨";
        return "阴";
    }
}
