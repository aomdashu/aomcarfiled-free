package cn.aomcarfiled.data;

/**
 * 天气数据源接口。
 *
 * 换源不动组件：Widget 只认这个接口和 Result，默认实现走 Open-Meteo（免 key）。
 * 约定：fetch 必须在后台线程跑网络，回调必须回主线程 —— 车机单核，
 * "不卡主线程"是 M4 的硬验收项，不是建议。
 */
public interface WeatherSource {

    interface Callback {
        /** 主线程回调。失败时 result 为 null。 */
        void onResult(Result result);
    }

    final class Result {
        public final double tempC;
        public final int code;       // WMO weather code
        public final String text;    // 已译好的中文现象
        /** 今日最低/最高。NaN = 这个源没给（负一屏天气页据此决定画不画这一行）。 */
        public final double minC;
        public final double maxC;

        /*
         * m602（用户选 A「只补数据不扩 UI」）：把原车 WeatherItem/WeatherSuggest 里
         * 我们缺的观测值补齐。约定与 minC/maxC 一致 —— **NaN / -1 = 这个源没给**，
         * 界面据此省略，绝不猜一个默认值出来冒充真实观测。
         */
        /** 相对湿度 %。 */
        public final double humidityPct;
        /** 风速 km/h。 */
        public final double windKmh;
        /** 风向角度（正北顺时针 0~360）。 */
        public final double windDeg;
        /** 当前降水量 mm。 */
        public final double precipMm;
        /** 今日日出/日落（当天分钟数 0~1439）。-1 = 没算出来。 */
        public final int sunriseMin;
        public final int sunsetMin;

        /** 只要当前温度的源走这个：高低温留 NaN，界面自动省略。 */
        public Result(double tempC, int code, String text) {
            this(tempC, code, text, Double.NaN, Double.NaN);
        }

        public Result(double tempC, int code, String text, double minC, double maxC) {
            this(tempC, code, text, minC, maxC, Double.NaN, Double.NaN, Double.NaN, Double.NaN, -1, -1);
        }

        public Result(double tempC, int code, String text, double minC, double maxC,
                      double humidityPct, double windKmh, double windDeg, double precipMm,
                      int sunriseMin, int sunsetMin) {
            this.tempC = tempC;
            this.code = code;
            this.text = text;
            this.minC = minC;
            this.maxC = maxC;
            this.humidityPct = humidityPct;
            this.windKmh = windKmh;
            this.windDeg = windDeg;
            this.precipMm = precipMm;
            this.sunriseMin = sunriseMin;
            this.sunsetMin = sunsetMin;
        }
    }

    void fetch(double lat, double lon, Callback cb);
}
