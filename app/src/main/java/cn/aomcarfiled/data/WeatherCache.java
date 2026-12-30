package cn.aomcarfiled.data;

import java.util.ArrayList;

/**
 * 卡片与底栏共用一次取数；只存一份结果，不保留 View 或 Activity。
 *
 * <p>m547：同城取数失败保留上一次成功结果（不清空），切城市/坐标变化才清——
 * 对齐乐酷「失败用缓存」，避免车机网络抖动时天气卡闪空白。
 */
public final class WeatherCache {
    public interface Listener {
        void onWeatherChanged();
    }

    private static final long CACHE_MS = 30 * 60_000L;
    private static final long RETRY_MS = 60_000L;
    private final WeatherSource source;
    private final ArrayList<Listener> listeners = new ArrayList<>();
    private float latitude = Float.NaN;
    private float longitude = Float.NaN;
    private long lastAttempt = -1;
    private long generation;
    private boolean fetching;
    private WeatherSource.Result result;
    /** m547：上次取数是否失败。保留缓存后不能再拿 result==null 当失败判据，
     *  否则失败会走 30min 正常缓存周期、1min 重试失效。 */
    private boolean lastFailed;

    public WeatherCache(WeatherSource source) {
        this.source = source;
    }

    public WeatherSource.Result result() { return result; }
    public boolean fetching() { return fetching; }

    /** 清缓存不是清城市配置；丢弃在途代次，下一次刷新允许立即重新取数。 */
    public void clear() {
        generation++;
        result = null;
        fetching = false;
        lastAttempt = -1;
        lastFailed = false;
        notifyListeners();
    }

    public void addListener(Listener listener) {
        if (!listeners.contains(listener)) listeners.add(listener);
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    /** now 为单调时钟；强制刷新也保留一分钟防连点，失败则一分钟后重试。 */
    public void refresh(float lat, float lon, long now, boolean force) {
        boolean changed = Float.compare(lat, latitude) != 0 || Float.compare(lon, longitude) != 0;
        if (changed) {
            latitude = lat;
            longitude = lon;
            generation++;
            fetching = false;
            result = null;
            lastAttempt = -1;
            lastFailed = false;
        }
        if (!validCoordinates(lat, lon)) {
            if (changed) notifyListeners();
            return;
        }
        long wait = force || lastFailed ? RETRY_MS : CACHE_MS;
        if (fetching || (lastAttempt >= 0 && now >= lastAttempt && now - lastAttempt < wait)) return;
        fetching = true;
        lastAttempt = now;
        final long requestGeneration = ++generation;
        notifyListeners();
        try {
            source.fetch(lat, lon, new WeatherSource.Callback() {
                @Override
                public void onResult(WeatherSource.Result value) {
                    // 切城市之后，旧网络请求回来也不能把旧城温度写到新城名下。
                    if (requestGeneration != generation) return;
                    fetching = false;
                    // m547：同城失败/无效回包保留上一次成功结果——车机网络抖动时
                    // 宁可显示几分钟前的温度，也别让天气卡突然空白（乐酷「失败用缓存」）。
                    // 切城市/坐标变化时 result 已在 refresh 开头清空，不会串城。
                    if (value != null && value.text != null && !Double.isNaN(value.tempC)
                            && !Double.isInfinite(value.tempC)) {
                        result = value;
                        lastFailed = false;
                    } else {
                        lastFailed = true;
                    }
                    notifyListeners();
                }
            });
        } catch (RuntimeException ignored) {
            // m547：同回调分支——异常也保留上次成功结果，但标记为失败走短重试。
            fetching = false;
            lastFailed = true;
            notifyListeners();
        }
    }

    private static boolean validCoordinates(float lat, float lon) {
        return !Float.isNaN(lat) && !Float.isNaN(lon)
                && lat >= -90f && lat <= 90f && lon >= -180f && lon <= 180f;
    }

    private void notifyListeners() {
        // 取数才分配快照，允许回调里卸载视图，不在逐秒心跳里复制列表。
        Listener[] current = listeners.toArray(new Listener[0]);
        for (Listener listener : current) listener.onWeatherChanged();
    }
}
