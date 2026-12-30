package cn.aomcarfiled.garden;

import android.content.Context;

import cn.aomcarfiled.data.WeatherCache;
import cn.aomcarfiled.data.WeatherRepository;
import cn.aomcarfiled.data.WeatherSource;

/**
 * 负一屏的天气数据源。
 *
 * 只负责"取数 + 缓存 + 通知重绘"，不画东西 —— 负一屏改成一页之后，天气不再是
 * 一整页，而是底部信息带里的一格。绘制统一由 GardenView 做，四格同字号、同基线，
 * 各画各的就会一行高一行低。
 *
 * 三条硬约束沿用 M4 的验收口径：断网显示"未获取"、绝不崩、绝不卡主线程。
 */
public final class GardenWeather {

    /** 只观察共享结果，页面重建不能重置桌面已取得的天气。 */
    private final WeatherCache.Listener listener = new WeatherCache.Listener() {
        @Override public void onWeatherChanged() { fire(); }
    };
    private Runnable onChange;
    private long lastCheck = -1;

    public void setOnChange(Runnable r) { onChange = r; }

    public void attach(Context c) {
        WeatherRepository.addListener(listener);
        WeatherRepository.refresh(c, false);
        fire();
    }

    public void detach() {
        // 共享仓库比 Activity 活得久，退出必须解除对页面回调的引用。
        WeatherRepository.removeListener(listener);
    }

    /** 沿用宿主心跳，不增加后台轮询；取数和失败重试由共享仓库节流。 */
    public void tick(Context c, long nowElapsed) {
        if (lastCheck >= 0 && nowElapsed >= lastCheck && nowElapsed - lastCheck < 5000L) return;
        lastCheck = nowElapsed;
        WeatherRepository.refresh(c, false);
    }

    private void fire() {
        if (onChange != null) onChange.run();
    }

    // ------------------------------------------------------------ 给绘制层读的状态

    public boolean has() {
        return WeatherRepository.result() != null;
    }

    /** 是否已有一次成功的天气结果（无结果时日期行不追加天气）。 */
    public boolean hasResult() {
        return WeatherRepository.result() != null;
    }

    /** 取整后的纯数字温度（不带度号），与 WeatherHeaderPolicy 的入参口径一致。 */
    public String tempText() {
        WeatherSource.Result result = WeatherRepository.result();
        return result != null ? String.valueOf(Math.round(result.tempC)) : "--";
    }

    /** 当前 WMO 天气码；没拿到返回 -1（图标层据此落官方「未知」字形）。 */
    public int condCode() {
        WeatherSource.Result result = WeatherRepository.result();
        return result != null ? result.code : -1;
    }

    /** 当前现象文字（WMO 码译好的「晴」「小雨」）。 */
    public String condText() {
        WeatherSource.Result result = WeatherRepository.result();
        return result != null ? result.text : WeatherRepository.fetching() ? "获取中…" : "未获取";
    }

}
