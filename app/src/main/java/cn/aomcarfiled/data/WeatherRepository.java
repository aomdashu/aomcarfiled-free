package cn.aomcarfiled.data;

import android.content.Context;
import android.os.SystemClock;

/** 主线程上的共享天气入口；单画布局没有天气卡，也可由底栏自行驱动。 */
public final class WeatherRepository {
    private static final WeatherCache CACHE = new WeatherCache(new OpenMeteoSource());

    private WeatherRepository() {}

    public static void addListener(WeatherCache.Listener listener) { CACHE.addListener(listener); }
    public static void removeListener(WeatherCache.Listener listener) { CACHE.removeListener(listener); }
    public static WeatherSource.Result result() { return CACHE.result(); }
    public static boolean fetching() { return CACHE.fetching(); }

    /** 与订阅/刷新相同，由主线程调用，确保视图同步收到空结果。 */
    public static void clear() { CACHE.clear(); }

    public static void refresh(Context context, boolean force) {
        // m202：自动定位在这里顺手触发。放在取数之前，是因为定位结果异步写回 Prefs
        // 后，WeatherCache 会因坐标变化自己作废旧结果并重取——这样最坏情况只是
        // 「这次用旧城市」，不会让任何界面等定位。三处入口（时间卡/天气组件/负一屏）
        // 都会走到这里，CityLocator 内部有并发闸门和 30 分钟节流，重复调用无副作用。
        CityLocator.ensure(context);
        CACHE.refresh(Prefs.weatherLat(context), Prefs.weatherLon(context),
                SystemClock.elapsedRealtime(), force);
    }
}
