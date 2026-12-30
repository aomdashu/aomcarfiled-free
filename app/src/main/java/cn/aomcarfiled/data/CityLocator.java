package cn.aomcarfiled.data;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

/**
 * 天气城市自动定位（m202）。
 *
 * 为什么现在才做：早先 {@link Cities} 的注释写过「目标车机常年停在同一个城市，
 * 为了一个温度值把首屏拖住十几秒不划算」，所以只做内置表 + 手动输入。但车机
 * 是会跑的——用户开着车跨城，手动选的城市就一直是错的。这里补上自动定位，
 * 但把「不拖首屏」这条守死：只在 {@link WeatherRepository#refresh} 里顺手触发，
 * 定位结果是异步写回 Prefs，下次取数自然跟着变，任何界面都不等它。
 *
 * 为什么先网络后 GPS：NETWORK_PROVIDER 通常秒回，GPS 冷启动要等 GNSS 收敛
 * 十几秒甚至更久。车机不一定有网络定位，所以网络失败再退 GPS，两头都堵。
 *
 * 为什么拿到一次就摘监听：车速（{@code GardenView}/{@code SpeedWidget}）需要
 * 500ms 常驻，但天气只需要「现在在哪个城市」这一个事实。常驻监听在 2G 车机上
 * 是纯耗电，拿完立刻 {@code removeUpdates}。
 *
 * 为什么手动选择会关掉自动定位：否则用户刚在设置里选了杭州，下一轮定位又把它
 * 改回当前位置，等于选择无效。控制权归用户（见 {@code Pages.applyCity}）。
 */
public final class CityLocator {

    /** 定位成功后多久才再定位。与天气缓存同周期，避免两套节流互相打架。 */
    private static final long THROTTLE_MS = 30 * 60_000L;

    /** 缓存位置的新鲜度门槛；超过这个时间就不能当当前位置用（可能已跨城）。 */
    private static final long LAST_KNOWN_FRESH_MS = 30 * 60_000L;

    /** 单次定位的两个超时：网络快、GPS 慢，分开给。 */
    private static final long NET_TIMEOUT_MS = 6_000L;
    private static final long GPS_TIMEOUT_MS = 20_000L;

    /** 就近匹配半径。超出这个范围宁可城市名留空（天气照样准），也不硬套一个远城。 */
    private static final float NEAREST_KM = 150f;

    /**
     * 正在定位。静态而非实例字段：天气有三处入口（时间卡/天气组件/负一屏）
     * 会同时 refresh，没有这个闸门会并发起三路定位。
     */
    private static boolean locating;

    /**
     * 两轮请求都拿不到 fix 时的兜底坐标（m601）。
     *
     * <p>以前陈旧缓存被直接丢掉：车停在地下车库，30 分钟前的点会被判"不新鲜"，
     * 于是这轮定位失败 → 城市留空、天气按上一次坐标凑合。原车那边百度定位
     * 永远能返回一个（哪怕旧）位置，界面不会出现"温度对、城市名突然没了"。
     * 这里把陈旧点记住，**只在最终失败时**用它写一次城市名——比全空更接近原车行为。
     */
    private static Location staleFallback;

    /** settle 兜底写 Prefs 需要 Context；ensure 时记下 application context。 */
    private static Context pendingCtx;

    /**
     * 定位进行中时后来的等待者。闸门关着（locating=true）期间到来的调用者把回调
     * 排进这里，等本轮真正落定再与原回调一起通知——避免回调早于结果写回 Prefs，
     * 让设置页重建出旧城市（实测「自动定位·上海」而实际已定位到金华）。
     * 全部在主线程读写：ensure 主线程调用、监听器与 timeout 都跑在主线程 Looper。
     */
    private static final java.util.ArrayList<Runnable> pending =
            new java.util.ArrayList<Runnable>();

    private CityLocator() {}

    /**
     * 需要时发起一次定位。主线程调用，立即返回，结果异步写回 Prefs。
     *
     * 静默失败——没有权限、没有定位服务、超时都只是「这次没定成」，
     * 不能弹任何提示打扰正在开车的人；设置页有独立的定位权限入口。
     */
    public static void ensure(Context ctx) {
        ensure(ctx, null);
    }

    /**
     * 同 {@link #ensure(Context)}，但定位落定（成功/失败/被节流拦下）后回调一次。
     *
     * 为什么需要回调：设置页「天气城市」那一行是重建时一次性读 Prefs 画出来的，
     * 而定位结果是在这之后异步写回的——点了「自动定位」立刻 rebuild，画出来的
     * 还是旧城市名（实测出现过"自动定位 · 上海"而实际已定位到金华）。回调让调用方
     * 在真正落定后再重建一次。
     *
     * 回调一定在主线程、且**恰好一次**：所有提前返回的分支都会 finish。
     */
    public static void ensure(Context ctx, Runnable done) {
        if (ctx == null) {
            finish(done);
            return;
        }
        final Context c = ctx.getApplicationContext();
        pendingCtx = c;
        if (!Prefs.weatherAutoLocate(c)) {
            finish(done);
            return;
        }
        if (locating) {
            // 本轮定位还在飞，后来的等待者入队：等结果真正写回 Prefs 后统一通知，
            // 不能现在就回调让设置页重建出旧城市（见 pending 字段说明）。
            if (done != null) pending.add(done);
            return;
        }
        // 节流里的时间戳存在 SharedPreferences、但用的是 elapsedRealtime——车机断电
        // 重启后时钟归零，存下来的旧值会比"现在"还大。不特判的话差值变负数、恒小于
        // 阈值，自动定位就永久失效了。负差值一律当作已过期。
        long since = SystemClock.elapsedRealtime() - Prefs.weatherLocateAt(c);
        if (since >= 0 && since < THROTTLE_MS) {
            finish(done);
            return;
        }
        final LocationManager lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
        if (lm == null || !permitted(c)) {
            finish(done);
            return;
        }

        // 先看缓存位置：够新就直接用，省掉一次完整的定位等待。
        Location cached = bestLastKnown(lm);
        if (cached != null && fresh(cached)) {
            staleFallback = null;
            apply(c, cached);
            finish(done);
            return;
        }
        // m601：不够新也留着，最终失败时兜底（见 staleFallback 字段说明）。
        staleFallback = cached;

        locating = true;
        // 在发起前就落节流时间戳，而不是等定位成功才落。否则「有 provider 但一直
        // 拿不到 fix」（地下车库、室内）会让每次心跳都重开一轮 20s 的 GPS 监听，
        // 在 2G 车机上是纯耗电。失败也按 30 分钟重试，对天气够用。
        markAttempt(c);
        // 网络定位优先：秒回，且不依赖 GNSS 收敛。
        if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
            requestOnce(c, lm, LocationManager.NETWORK_PROVIDER, NET_TIMEOUT_MS, true, done);
        } else {
            requestOnce(c, lm, LocationManager.GPS_PROVIDER, GPS_TIMEOUT_MS, false, done);
        }
    }

    /**
     * 本轮定位真正落定时调用（拿到 fix / 最终失败 / 最终异常），不是每个中间分支。
     * 先开闸门再通知排队者：这样排队者收到回调后若再次触发 ensure，不会被旧闸门
     * 挡回去、也不会误入 pending；每个回调只通知一次，通知完立即清空。
     * 网络超时转 GPS 的中间态不调用它——那一步 locating 只是短暂重开，结果还没落定。
     */
    private static void settle(Runnable done) {
        locating = false;
        // m601：最终失败（两轮都没 fix）时用陈旧点兜底，写一次城市名；
        // 成功路径已在 apply 里写过，此时 staleFallback 已被清空。
        if (staleFallback != null && pendingCtx != null) {
            Location fb = staleFallback;
            staleFallback = null;
            try {
                apply(pendingCtx, fb);
            } catch (Throwable ignore) {
                // 兜底失败不影响主流程
            }
        }
        finish(done);
        for (int i = 0; i < pending.size(); i++) {
            finish(pending.get(i));
        }
        pending.clear();
    }

    /** 回调统一从这里走：保证主线程、且调用方不用关心是哪个分支结束的。 */
    private static void finish(Runnable done) {
        if (done == null) return;
        new Handler(Looper.getMainLooper()).post(done);
    }

    /** 允许自动定位时，标记「刚定位过」，让节流窗立刻生效。 */
    public static void markAttempt(Context c) {
        Prefs.setWeatherLocateAt(c, SystemClock.elapsedRealtime());
    }

    private static boolean permitted(Context c) {
        return c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
                || c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private static Location bestLastKnown(LocationManager lm) {
        Location best = null;
        /*
         * m601（用户「天气源和定位参考原车桌面」）：加 PASSIVE。
         *
         * 原车用百度定位 SDK，走的是 WiFi/基站/离线库融合，冷启动不必等 GNSS 收敛。
         * 我们没有那个 SDK，但 PASSIVE 缓存的就是"别的应用刚融合出来的那个点"——
         * 导航/车速组件已经在跑，PASSIVE 里通常就有一个新鲜 fix，比自己等 GPS 快得多。
         */
        for (String p : new String[]{LocationManager.PASSIVE_PROVIDER,
                LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER}) {
            try {
                Location l = lm.getLastKnownLocation(p);
                if (l == null) continue;
                if (best == null || l.getElapsedRealtimeNanos() > best.getElapsedRealtimeNanos()) best = l;
            } catch (Throwable ignore) {
                // 权限被撤或 provider 不存在都会抛；逐个跳过即可。
            }
        }
        return best;
    }

    private static boolean fresh(Location l) {
        long ageMs = (SystemClock.elapsedRealtimeNanos() - l.getElapsedRealtimeNanos()) / 1_000_000L;
        return ageMs >= 0 && ageMs <= LAST_KNOWN_FRESH_MS;
    }

    /**
     * 请求一次定位，拿到即摘监听。
     *
     * {@code fallbackToGps} 只在网络这一轮用：网络超时说明这台车机没有网络定位，
     * 立刻退 GPS，不让用户干等两轮超时。
     */
    private static void requestOnce(final Context c, final LocationManager lm,
                                    final String provider, final long timeoutMs,
                                    final boolean fallbackToGps, final Runnable done) {
        final Handler main = new Handler(Looper.getMainLooper());
        final LocationListener[] holder = new LocationListener[1];

        final Runnable timeout = new Runnable() {
            @Override
            public void run() {
                stop(lm, holder);
                if (fallbackToGps) {
                    // 网络这轮没成，改试 GPS：闸门全程保持关闭（locating 不置 false），
                    // 既不并发也不通知排队者——结果还没落定，通知早了还是旧城市。
                    requestOnce(c, lm, LocationManager.GPS_PROVIDER, GPS_TIMEOUT_MS, false, done);
                } else {
                    // 两轮都失败，这次定位真正结束：通知原回调 + 所有排队者。
                    settle(done);
                }
            }
        };

        LocationListener listener = new LocationListener() {
            @Override
            public void onLocationChanged(Location location) {
                main.removeCallbacks(timeout);
                stop(lm, holder);
                staleFallback = null;
                // 先把结果写回 Prefs，再 settle 通知排队者重建——顺序反了又读到旧城市。
                apply(c, location);
                settle(done);
            }

            @Override
            public void onStatusChanged(String p, int status, Bundle extras) { }

            @Override
            public void onProviderEnabled(String p) { }

            @Override
            public void onProviderDisabled(String p) { }
        };
        holder[0] = listener;

        try {
            lm.requestLocationUpdates(provider, 0L, 0f, listener, Looper.getMainLooper());
            main.postDelayed(timeout, timeoutMs);
        } catch (Throwable t) {
            // 权限刚被撤、provider 刚被关都会抛；不要留下 locating=true 卡死后续定位。
            stop(lm, holder);
            if (fallbackToGps) {
                // 同 timeout：转 GPS 保持闸门关闭，不通知排队者。
                requestOnce(c, lm, LocationManager.GPS_PROVIDER, GPS_TIMEOUT_MS, false, done);
            } else {
                // 最终异常，定位结束：统一收口，避免 locating=true 永久卡死 + 排队者永不到达。
                settle(done);
            }
        }
    }

    private static void stop(LocationManager lm, LocationListener[] holder) {
        if (lm == null || holder[0] == null) return;
        try {
            lm.removeUpdates(holder[0]);
        } catch (Throwable ignore) {
            // 已经摘过或权限丢了，无所谓。
        }
        holder[0] = null;
    }

    /**
     * 把定位结果写进天气城市配置。
     *
     * 存的是**真实坐标**而不是城市中心：天气按实际位置取才准，城市名只用于展示
     * （{@link Prefs#weatherCityName} 的注释说明了这个分工）。匹配不到附近城市时
     * 名字留空，界面自然不会写城市名，但温度照样对。
     */
    private static void apply(Context c, Location location) {
        if (location == null) return;
        float lat = (float) location.getLatitude();
        float lon = (float) location.getLongitude();
        if (Float.isNaN(lat) || Float.isNaN(lon)) return;
        if (lat < -90f || lat > 90f || lon < -180f || lon > 180f) return;

        Cities.City near = Cities.nearest(lat, lon, NEAREST_KM);
        final String name = near == null ? "" : near.name;

        float oldLat = Prefs.weatherLat(c);
        float oldLon = Prefs.weatherLon(c);
        String oldName = Prefs.weatherCityName(c);

        markAttempt(c);
        // 坐标和名字都没变就别写：写 Prefs 会触发天气重取，白耗一次网络。
        boolean sameSpot = Math.abs(oldLat - lat) < 0.01f && Math.abs(oldLon - lon) < 0.01f
                && name.equals(oldName);
        if (sameSpot) return;

        Prefs.setWeatherCity(c, name, lat, lon);
        // 坐标变了 WeatherCache 会自己作废旧结果并立即重取；这里显式 force 一次，
        // 让界面在本次心跳内就拿到新城市的天气，不用等下一轮。
        WeatherRepository.refresh(c, true);

        /*
         * m601：内置城市表按 150km 就近匹配不上时，城市名原先直接留空
         * （"温度对、名字空"）。原车靠百度定位 SDK 的逆地理永远能给出地名，
         * 这里补一次免 key 的逆地理查询，回来只补名字、不动坐标。
         * 异步 + 失败留空：城市名是展示信息，不能拖住天气。
         */
        if (name.length() == 0) {
            final Context app = c;
            ReverseGeo.lookup(lat, lon, new ReverseGeo.Callback() {
                @Override
                public void onCity(String city) {
                    if (city == null || city.length() == 0) return;
                    // 这期间可能又定位到别处了，坐标对不上就别覆盖（宁可空也别写错名字）。
                    if (Math.abs(Prefs.weatherLat(app) - lat) > 0.01f
                            || Math.abs(Prefs.weatherLon(app) - lon) > 0.01f) return;
                    Prefs.setWeatherCity(app, city, lat, lon);
                    WeatherRepository.refresh(app, false);
                }
            });
        }
    }
}
