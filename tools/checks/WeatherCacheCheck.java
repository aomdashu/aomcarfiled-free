import cn.aomcarfiled.data.WeatherCache;
import cn.aomcarfiled.data.WeatherSource;
import java.util.ArrayList;

/** 同一共享入口必须覆盖单画布局，并防止旧城市回包与失败快照复活。 */
public class WeatherCacheCheck {
    private static int passed, failed;
    private static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (ok) passed++; else failed++;
    }
    private static final class Source implements WeatherSource {
        final ArrayList<Callback> callbacks = new ArrayList<>();
        @Override public void fetch(double lat, double lon, Callback callback) { callbacks.add(callback); }
        void finish(int index, Result result) { callbacks.get(index).onResult(result); }
        int count() { return callbacks.size(); }
    }
    private static WeatherSource.Result weather(double temp) {
        return new WeatherSource.Result(temp, 1, "多云");
    }
    public static void main(String[] args) {
        Source source = new Source();
        WeatherCache cache = new WeatherCache(source);
        final int[] calls = {0};
        WeatherCache.Listener listener = () -> calls[0]++;
        cache.addListener(listener);
        cache.refresh(31, 121, 1000, false);
        check("单个底栏消费者可发起首请求", source.count() == 1 && cache.fetching());
        cache.refresh(31, 121, 2000, true);
        check("卡片底栏同时刷新仅发一个请求", source.count() == 1);
        source.finish(0, weather(23.4));
        check("成功结果与结束状态一致", cache.result().tempC == 23.4 && !cache.fetching());
        final int[] pageCalls = {0};
        WeatherCache.Listener page = () -> pageCalls[0]++;
        cache.addListener(page);
        cache.refresh(31, 121, 3000, false);
        check("负一屏新消费者立即复用桌面结果且不重复请求",
                cache.result().tempC == 23.4 && source.count() == 1);
        cache.removeListener(page);
        WeatherCache.Listener reopenedPage = () -> pageCalls[0]++;
        cache.addListener(reopenedPage);
        cache.refresh(31, 121, 4000, false);
        check("关闭再开页面仍保留共享结果与请求时间",
                cache.result().tempC == 23.4 && source.count() == 1 && pageCalls[0] == 0);
        cache.removeListener(reopenedPage);
        cache.refresh(31, 121, 1_800_999, false);
        check("三十分钟内使用同一缓存", source.count() == 1);
        cache.refresh(31, 121, 1_801_000, false);
        check("三十分钟到期刷新", source.count() == 2 && cache.fetching());
        source.finish(1, null);
        // m547：同城失败保留上次成功温度（乐酷「失败用缓存」），不再闪空白。
        check("m547 同城失败保留上次有效温度", cache.result() != null
                && cache.result().tempC == 23.4 && !cache.fetching());
        cache.refresh(31, 121, 1_860_999, false);
        check("失败后一分钟内不重试", source.count() == 2);
        cache.refresh(31, 121, 1_861_000, false);
        check("失败一分钟后自动重试", source.count() == 3);
        cache.refresh(39, 116, 1_862_000, false);
        check("切城市立刻发新请求", source.count() == 4 && cache.result() == null);
        source.finish(2, weather(99));
        check("旧城市回包不能结束新请求", cache.fetching() && cache.result() == null);
        source.finish(3, weather(12));
        check("新城市温度可正常落地", cache.result().tempC == 12 && !cache.fetching());
        cache.refresh(39, 116, 1_921_999, true);
        check("强制刷新仍有一分钟防连点", source.count() == 4);
        cache.refresh(39, 116, 1_922_000, true);
        check("一分钟后允许手动刷新", source.count() == 5);
        cache.refresh(Float.NaN, Float.NaN, 1_923_000, false);
        source.finish(4, weather(30));
        check("清城市同时清结果并忽略在途旧回包", cache.result() == null && !cache.fetching());
        cache.refresh(Float.NaN, Float.NaN, 1_924_000, false);
        check("未配置城市不会反复取数", source.count() == 5);
        cache.refresh(91, 121, 1_925_000, false);
        check("越界坐标不能发请求", source.count() == 5);
        int detachedCalls = calls[0];
        cache.removeListener(listener);
        cache.refresh(31, 121, 1_926_000, false);
        source.finish(5, weather(18));
        check("移除消费者后不再收到通知", calls[0] == detachedCalls);
        cache.addListener(listener);
        cache.addListener(listener);
        cache.refresh(31, 121, 1_986_000, true);
        check("重新订阅恢复且重复订阅不叠加", calls[0] == detachedCalls + 1);
        source.finish(6, weather(Double.NaN));
        // m547：无效温度同样按失败处理——保留上一次有效结果（上一步 finish(5) 的 18℃）。
        check("m547 无效温度保留上次有效结果", cache.result() != null
                && cache.result().tempC == 18 && !cache.fetching());
        cache.refresh(31, 121, 2_046_000, true);
        int beforeClearCalls = calls[0];
        cache.clear();
        source.finish(7, weather(99));
        check("清缓存通知消费者且在途旧回包不能复活",
                cache.result() == null && !cache.fetching() && calls[0] == beforeClearCalls + 1);
        cache.refresh(31, 121, 2_046_001, false);
        source.finish(7, weather(99));
        boolean newRequestUnaffected = cache.fetching() && cache.result() == null;
        source.finish(8, weather(26));
        check("清后同城市立即重新取数且旧回包不能结束新请求",
                source.count() == 9 && newRequestUnaffected
                        && cache.result() != null && cache.result().tempC == 26 && !cache.fetching());
        System.out.println("SUMMARY weather_cache " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }
}
