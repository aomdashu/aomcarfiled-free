package cn.aomcarfiled.data;

/**
 * 天气数值 → 中文文案（纯 Java，离线可测）。
 *
 * <p>m602（用户选 A「只补数据不扩 UI」）：这批字段先只进 {@link WeatherSource.Result}，
 * 界面暂不画。但"风力几级""什么风向"的换算不能等 UI 再说 —— 它是数据语义的一部分，
 * 先定死、先可验证，UI 接上时直接用。
 */
public final class WeatherFormat {

    private WeatherFormat() {}

    /** 风向八方位（正北顺时针，每 45° 一档）。未知（NaN/越界）返回空串。 */
    public static String dirName(double deg) {
        if (Double.isNaN(deg) || deg < 0 || deg > 360) return "";
        // +22.5 再整除 45：让每档以正方位为中心，而不是以北偏东 22.5° 为中点。
        int idx = (int) Math.floor((deg + 22.5) / 45.0) % 8;
        return new String[]{"北风", "东北风", "东风", "东南风", "南风", "西南风", "西风", "西北风"}[idx];
    }

    /**
     * 风速 → 蒲福风级（0~12）。
     *
     * <p>用 10 分钟平均风速的国标分档；超过 12 级直接归 12（台风的数字对车机没有意义，
     * 显示"12 级"已经足够表达"别出门"）。
     */
    public static int beaufort(double kmh) {
        if (Double.isNaN(kmh) || kmh < 0) return -1;
        double[] limits = {1, 5, 11, 19, 28, 38, 49, 61, 74, 88, 102, 117};
        for (int i = 0; i < limits.length; i++) {
            if (kmh < limits[i]) return i;
        }
        return 12;
    }

    /** 组合文案：「东南风 3级」；风级未知时只给风向，两者都未知给空串。 */
    public static String windText(double kmh, double deg) {
        String dir = dirName(deg);
        int level = beaufort(kmh);
        if (level < 0) return dir;
        String lv = level + "级";
        return dir.length() == 0 ? lv : dir + " " + lv;
    }

    /** 湿度文案：未知（NaN/越界）给空串，界面据此决定画不画。 */
    public static String humidityText(double pct) {
        if (Double.isNaN(pct) || pct < 0 || pct > 100) return "";
        return "湿度 " + Math.round(pct) + "%";
    }
}
