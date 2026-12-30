import cn.aomcarfiled.data.WeatherIconSizing;

public final class WeatherIconSizingCheck {
    private static int passed, failed;
    private static void check(String name, boolean ok) {
        if (ok) { passed++; System.out.println("PASS " + name); }
        else { failed++; System.out.println("FAIL " + name); }
    }

    public static void main(String[] args) {
        float r = WeatherIconSizing.ICON_ONLY_RATIO;
        check("旧 0.54 系数本身就是越界的", 2f * 0.54f > 1f);
        check("新系数严格小于 0.5", r > 0f && r < 0.5f);
        check("图标边长恰为短边 0.84（每边留 8%）",
                Math.abs(2f * r - 0.84f) < 0.001f);
        check("常见短边均完整落在方格内",
                WeatherIconSizing.fits(40f) && WeatherIconSizing.fits(60f)
                        && WeatherIconSizing.fits(120f) && WeatherIconSizing.fits(260f));
        check("半径与短边严格成正比",
                Math.abs(WeatherIconSizing.iconOnlyRadius(100f)
                        / WeatherIconSizing.iconOnlyRadius(50f) - 2f) < 0.001f);
        check("短边与半径的比值恒定",
                Math.abs(WeatherIconSizing.iconOnlyRadius(180f) / 180f - r) < 0.001f);
        check("非正短边返回 0 且不算放进",
                WeatherIconSizing.iconOnlyRadius(0f) == 0f
                        && WeatherIconSizing.iconOnlyRadius(-4f) == 0f
                        && !WeatherIconSizing.fits(0f) && !WeatherIconSizing.fits(-4f));
        check("最小可见尺寸也留得出边距",
                WeatherIconSizing.fits(20f)
                        && 20f - 2f * WeatherIconSizing.iconOnlyRadius(20f) >= 3f);

        System.out.println("SUMMARY weather_icon_sizing " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }
}
