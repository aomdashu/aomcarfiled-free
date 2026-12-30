package cn.aomcarfiled.data;

import android.os.Handler;
import android.os.Looper;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;

/**
 * 坐标 → 城市名（m601）。
 *
 * <h3>为什么需要它</h3>
 * {@link Cities#nearest} 只在**内置城市表**里找最近项（150km）。原车桌面用的是百度定位
 * SDK，它自带逆地理编码，所以永远能报出"XX市"；我们没有 SDK，跨省/县级就留空——
 * 界面上表现为"温度对、城市名空着"。这里补的正是这一段。
 *
 * <h3>为什么是 Nominatim</h3>
 * 免 key、返回 `address.city/town/county/state` 中文名、实测 0.7s。
 * 百度/高德的逆地理要 ak（那正是本轮要避开的依赖）。失败就留空——城市名是
 * 展示信息，不能因为它把天气拖住。
 *
 * <h3>线程约定</h3>
 * {@link #lookup} 在主线程调用、立即返回；网络在后台线程；回调回主线程。
 * 5s 超时：车机网络差时宁可没有城市名。
 */
public final class ReverseGeo {

    public interface Callback {
        /** 主线程回调；拿不到给 null。 */
        void onCity(String city);
    }

    private static final long CONNECT_MS = 4000L;
    private static final long READ_MS = 5000L;
    private static final int MAX_BYTES = 64 * 1024;

    /** 上一次查询的坐标（0.01° ≈ 1km）：同一片区域不重复请求。 */
    private static float lastLat = Float.NaN, lastLon = Float.NaN;
    private static String lastCity;

    private ReverseGeo() {}

    /** 主线程调用。同一片区域第二次直接回上次结果（可能为 null：上次也没查到）。 */
    public static void lookup(final float lat, final float lon, final Callback cb) {
        if (Float.isNaN(lat) || Float.isNaN(lon)) {
            if (cb != null) cb.onCity(null);
            return;
        }
        if (!Float.isNaN(lastLat) && Math.abs(lat - lastLat) < 0.01f
                && Math.abs(lon - lastLon) < 0.01f) {
            if (cb != null) cb.onCity(lastCity);
            return;
        }
        final Handler main = new Handler(Looper.getMainLooper());
        new Thread(new Runnable() {
            @Override
            public void run() {
                String city = null;
                try {
                    city = cityFromJson(get(url(lat, lon)));
                } catch (Throwable ignore) {
                    // 断网/超时/解析失败一律走"没有城市名"，不打扰正在开车的人。
                }
                lastLat = lat;
                lastLon = lon;
                lastCity = city;
                final String out = city;
                if (cb != null) {
                    main.post(new Runnable() {
                        @Override public void run() { cb.onCity(out); }
                    });
                }
            }
        }, "reverse-geo").start();
    }

    private static String url(float lat, float lon) throws Exception {
        return "https://nominatim.openstreetmap.org/reverse?format=jsonv2"
                + "&lat=" + URLEncoder.encode(Float.toString(lat), "UTF-8")
                + "&lon=" + URLEncoder.encode(Float.toString(lon), "UTF-8")
                + "&zoom=10&accept-language=zh";
    }

    private static String get(String u) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(u).openConnection();
        conn.setConnectTimeout((int) CONNECT_MS);
        conn.setReadTimeout((int) READ_MS);
        conn.setRequestProperty("User-Agent", "leghome/1.0");
        try {
            if (conn.getResponseCode() != 200) return null;
            InputStream in = conn.getInputStream();
            ByteArrayOutputStream bos = new ByteArrayOutputStream(4096);
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) {
                bos.write(buf, 0, n);
                if (bos.size() > MAX_BYTES) return null;
            }
            in.close();
            return new String(bos.toByteArray(), "UTF-8");
        } finally {
            conn.disconnect();
        }
    }

    /** 解析逻辑在纯 Java 的 {@link ReverseGeoParser} 里：离线套件要能直接跑。 */
    public static String cityFromJson(String json) {
        return ReverseGeoParser.cityFromJson(json);
    }
}
