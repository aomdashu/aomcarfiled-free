package cn.aomcarfiled.data;

import android.os.Handler;
import android.os.Looper;

import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;

/**
 * 天气城市表。
 *
 * 为什么内置一张表而不是"自动定位"：目标车机常年停在同一个城市，
 * 定位权限在 6.0 上要弹窗、冷启动还要等 GNSS 收敛，为了一个温度值把首屏
 * 拖住十几秒不划算。内置表点一下就定，代价只是用户要选一次。
 *
 * 为什么还留手动输入：表再长也装不下县级市（车机很可能就停在某个县城）。
 * 手动输入走 Open-Meteo 的 geocoding 接口，和取天气是同一家、同样免 key，
 * 不为这一个功能引入新的服务依赖。
 */
public final class Cities {

    /** 一个城市。lat/lon 是地理坐标，精确到小数点后四位（约 10m，对天气足够）。 */
    public static final class City {
        public final String name;
        public final float lat;
        public final float lon;

        City(String name, float lat, float lon) {
            this.name = name;
            this.lat = lat;
            this.lon = lon;
        }
    }

    private Cities() {}

    /**
     * 常用城市：省会和车机保有量高的地级市。
     *
     * 顺序按用户实际碰到的概率排，不按行政区划 —— Sheet 里第一屏能点到的
     * 就应该是大概率要点的那些。
     */
    public static final City[] COMMON = {
            new City("北京", 39.9042f, 116.4074f),
            new City("上海", 31.2304f, 121.4737f),
            new City("广州", 23.1291f, 113.2644f),
            new City("深圳", 22.5431f, 114.0579f),
            new City("杭州", 30.2741f, 120.1551f),
            new City("南京", 32.0603f, 118.7969f),
            new City("苏州", 31.2989f, 120.5853f),
            new City("成都", 30.5728f, 104.0668f),
            new City("重庆", 29.5630f, 106.5516f),
            new City("武汉", 30.5928f, 114.3055f),
            new City("西安", 34.3416f, 108.9398f),
            new City("天津", 39.3434f, 117.3616f),
            new City("长沙", 28.2282f, 112.9388f),
            new City("郑州", 34.7466f, 113.6254f),
            new City("青岛", 36.0671f, 120.3826f),
            new City("济南", 36.6512f, 117.1201f),
            new City("沈阳", 41.8057f, 123.4315f),
            new City("大连", 38.9140f, 121.6147f),
            new City("合肥", 31.8206f, 117.2272f),
            new City("福州", 26.0745f, 119.2965f),
            new City("厦门", 24.4798f, 118.0894f),
            new City("昆明", 25.0389f, 102.7183f),
            new City("宁波", 29.8683f, 121.5440f),
            new City("东莞", 23.0207f, 113.7518f),
            new City("佛山", 23.0219f, 113.1214f),
            new City("无锡", 31.4912f, 120.3119f),
            new City("温州", 27.9938f, 120.6994f),
            new City("哈尔滨", 45.8038f, 126.5349f),
            new City("长春", 43.8171f, 125.3235f),
            new City("石家庄", 38.0428f, 114.5149f),
            new City("太原", 37.8706f, 112.5489f),
            new City("南昌", 28.6820f, 115.8579f),
            new City("贵阳", 26.6470f, 106.6302f),
            new City("南宁", 22.8170f, 108.3665f),
            new City("兰州", 36.0611f, 103.8343f),
            new City("呼和浩特", 40.8424f, 111.7490f),
            new City("乌鲁木齐", 43.8256f, 87.6168f),
            new City("银川", 38.4872f, 106.2309f),
            new City("西宁", 36.6171f, 101.7782f),
            new City("拉萨", 29.6520f, 91.1721f),
            new City("海口", 20.0442f, 110.1999f),
            new City("泉州", 24.8741f, 118.6757f),
            new City("烟台", 37.4638f, 121.4479f),
            new City("珠海", 22.2707f, 113.5767f),
            new City("中山", 22.5170f, 113.3927f),
            new City("嘉兴", 30.7522f, 120.7550f),
            new City("绍兴", 30.0303f, 120.5802f),
            new City("金华", 29.0792f, 119.6474f),
            new City("台州", 28.6564f, 121.4208f),
            new City("惠州", 23.1115f, 114.4160f),
    };

    /** 按名字查内置表，没有返回 null。 */
    public static City find(String name) {
        if (name == null) return null;
        for (City c : COMMON) {
            if (c.name.equals(name)) return c;
        }
        return null;
    }

    /**
     * 按坐标反查城市名，查不到返回空串。
     *
     * 存在的理由：早先的配置只存了经纬度、没存名字，直接显示"未命名"会让老用户
     * 以为配置坏了。0.05 度（约 5km）足够容忍四舍五入，又不会把相邻城市认错。
     */
    public static String nameOf(float lat, float lon) {
        if (Float.isNaN(lat) || Float.isNaN(lon)) return "";
        for (City c : COMMON) {
            if (Math.abs(c.lat - lat) < 0.05f && Math.abs(c.lon - lon) < 0.05f) return c.name;
        }
        return "";
    }

    /**
     * 找最近的内置城市，超出 {@code maxKm} 返回 null（m202 自动定位用）。
     *
     * 与 {@link #nameOf} 的分工：nameOf 是「这个坐标是不是正好某个城市」的严格反查，
     * 给老配置补名字用；nearest 是「离我最近的城市是哪座」，给定位用——定位精度
     * 可能几十米也可能几公里，且在两个城市之间时总得选一个。
     *
     * 为什么要有上限：车开到没有内置城市的地区（比如县城/乡道）时，最近的省会可能
     * 在两百公里外，把那个名字显示出来是错的。宁可返回 null 让界面不写城市名——
     * 天气本身按真实坐标取，照样是准的。
     *
     * 距离按等距圆柱近似算：纬度方向 111km/度，经度方向乘 cos(纬度)。在这个尺度
     * （判断是否 <150km）和这个用途下，不做球面大圆距离也够，还省了三角函数调用。
     */
    public static City nearest(float lat, float lon, float maxKm) {
        if (Float.isNaN(lat) || Float.isNaN(lon)) return null;
        if (lat < -90f || lat > 90f || lon < -180f || lon > 180f) return null;
        City best = null;
        double bestD2 = Double.MAX_VALUE;
        double cosLat = Math.cos(Math.toRadians(lat));
        for (City c : COMMON) {
            double dy = (c.lat - lat) * 111.0;
            double dx = (c.lon - lon) * 111.0 * cosLat;
            double d2 = dx * dx + dy * dy;
            if (d2 < bestD2) {
                bestD2 = d2;
                best = c;
            }
        }
        if (best == null) return null;
        return bestD2 <= (double) maxKm * maxKm ? best : null;
    }

    /**
     * 手动输入的城市名 → 坐标。
     *
     * 走 geocoding 接口；只在用户主动输入时发生一次，不做缓存表 ——
     * 查到的坐标已经写进 Prefs，下次启动不需要再问网络。
     * 回调一定在主线程；查不到给 null。
     */
    public static void resolve(final String name, final Callback cb) {
        final Handler main = new Handler(Looper.getMainLooper());
        final String q = name == null ? "" : name.trim();
        if (q.length() == 0) {
            main.post(new Runnable() {
                @Override
                public void run() {
                    cb.onResult(null);
                }
            });
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                City found = null;
                try {
                    String u = "https://geocoding-api.open-meteo.com/v1/search?name="
                            + URLEncoder.encode(q, "UTF-8")
                            + "&count=1&language=zh&format=json";
                    HttpURLConnection conn = (HttpURLConnection) new URL(u).openConnection();
                    conn.setConnectTimeout(5000);
                    conn.setReadTimeout(5000);
                    conn.setRequestProperty("User-Agent", "leghome/1.0");
                    if (conn.getResponseCode() == 200) {
                        // m243：geocoding 正常响应 1~3KB，256KB 上限纯属防御。
                        // 超限抛异常走外层 catch 收敛为 found=null —— 不能在这里 return，
                        // 否则会跳过方法末尾的 main.post，调用方永远等不到回调。
                        if (HttpBody.oversized(conn, 256 * 1024)) {
                            throw new java.io.IOException("geocoding body too large");
                        }
                        String body;
                        try (java.io.InputStream in = conn.getInputStream()) {
                            body = HttpBody.readText(in, 256 * 1024);
                        }
                        if (body.contains("\"results\"")) {
                            float lat = (float) num(body, "latitude");
                            float lon = (float) num(body, "longitude");
                            if (!Float.isNaN(lat) && !Float.isNaN(lon)) {
                                found = new City(q, lat, lon);
                            }
                        }
                    }
                    conn.disconnect();
                } catch (Throwable ignore) {
                    found = null;
                }
                final City fc = found;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        cb.onResult(fc);
                    }
                });
            }
        }, "city-resolve").start();
    }

    public interface Callback {
        /** 主线程回调；查不到为 null。 */
        void onResult(City city);
    }

    /**
     * 摘 "key":数值。
     *
     * 与 OpenMeteoSource 里那份同源：geocoding 的响应里 latitude 只出现一次，
     * 但仍要跳过非数字命中 —— 换个 query 时服务端会带回 country_code 之类的字符串块，
     * 写死"第一次命中就是数"迟早会在某个城市上炸。
     */
    private static double num(String json, String key) {
        String needle = "\"" + key + "\":";
        int i = json.indexOf(needle);
        if (i < 0) return Double.NaN;
        int v = i + needle.length();
        while (v < json.length() && json.charAt(v) == ' ') v++;
        int e = v;
        while (e < json.length() && "-0123456789.eE".indexOf(json.charAt(e)) >= 0) e++;
        try {
            return Double.parseDouble(json.substring(v, e));
        } catch (Throwable t) {
            return Double.NaN;
        }
    }
}
