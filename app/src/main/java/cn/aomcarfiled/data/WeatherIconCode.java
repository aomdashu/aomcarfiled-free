package cn.aomcarfiled.data;

/**
 * m113：天气码 → 和风天气图标码（纯 Java，可离线断言）。
 *
 * 用户「天气图标放弃绘制，直接下载使用和风天气图标」：这里只做码的换算，
 * 位图由 {@code ui.WeatherIcons} 从 {@code assets/weather/<码>.webp} 读。
 *
 * 为什么从 WMO 码换算、不再按中文现象猜：Open-Meteo 给的是 WMO weather_code，
 * 比中文现象细一档（毛毛雨/中雨/冻雨/阵雪互不相同），而中文现象是它的再压缩，
 * 从文字反推必然丢信息。文字只用于界面显示，图形只认码。
 *
 * 夜间档只有晴/多云有独立字形（150/151 月亮版），雨雪雾阴一律复用白天字形 ——
 * 这也是和风官方图标集的划分方式，不额外发明「夜雨」。
 *
 * {@link #CODES} 的顺序就是资源槽位，运行期靠 {@link #slotOf} 定位；
 * 随包只带这 19 个码，没映射到的码统一落到 {@link #UNKNOWN}（问号），
 * 不拿「晴」或「阴」顶替 —— 图与文字对不上比没有图更糟。
 */
public final class WeatherIconCode {

    /** 和风「未知」码：既表示数据源没给，也表示我们没收录该码。 */
    public static final int UNKNOWN = 999;

    /**
     * 随包携带的和风图标码，下标即 assets/weather 下的文件名（不含扩展名）。
     * 顺序固定：改动要同步 tools/checks/WeatherIconCodeCheck.java 的台账断言。
     */
    public static final int[] CODES = {
            100, 150,            // 晴 / 晴（夜）
            101, 151,            // 多云 / 多云（夜）
            104,                 // 阴
            309,                 // 毛毛雨
            305, 306, 307,       // 小雨 / 中雨 / 大雨
            300, 302, 304,       // 阵雨 / 雷阵雨 / 雷阵雨伴冰雹
            313,                 // 冻雨
            400, 401, 402, 407,  // 小雪 / 中雪 / 大雪 / 阵雪
            501,                 // 雾
            UNKNOWN
    };

    private WeatherIconCode() {}

    /**
     * WMO weather_code → 和风图标码。
     *
     * @param wmo   Open-Meteo 的 weather_code；-1/越界一律当未知
     * @param night 桌面当前是否夜间（只影响晴/多云两个字形）
     */
    public static int codeOf(int wmo, boolean night) {
        switch (wmo) {
            case 0:                     // 晴
                return night ? 150 : 100;
            case 1:                     // 少云
            case 2:                     // 多云
                return night ? 151 : 101;
            case 3:                     // 阴
                return 104;
            case 45:                    // 雾
            case 48:                    // 霜雾
                return 501;
            case 51: case 53: case 55:  // 毛毛雨（弱/中/强）
            case 56: case 57:           // 冻毛毛雨
                return 309;
            case 61:                    // 小雨
                return 305;
            case 63:                    // 中雨
                return 306;
            case 65:                    // 大雨
                return 307;
            case 66: case 67:           // 冻雨
                return 313;
            case 71:                    // 小雪
            case 77:                    // 雪粒（按小雪画，不单列字形）
                return 400;
            case 73:                    // 中雪
                return 401;
            case 75:                    // 大雪
                return 402;
            case 80: case 81: case 82:  // 阵雨（弱/中/强）
                return 300;
            case 85: case 86:           // 阵雪
                return 407;
            case 95:                    // 雷阵雨
                return 302;
            case 96: case 99:           // 雷阵雨伴冰雹
                return 304;
            default:
                return UNKNOWN;
        }
    }

    /** 图标码 → 槽位；不在随包集合里返回 -1（调用方按未知处理）。 */
    public static int slotOf(int code) {
        int[] all = CODES;
        for (int i = 0; i < all.length; i++) {
            if (all[i] == code) return i;
        }
        return -1;
    }

    /** 直接给槽位：没收录的码落到未知，onDraw 不必再判 -1。 */
    public static int slotOfWmo(int wmo, boolean night) {
        int slot = slotOf(codeOf(wmo, night));
        return slot >= 0 ? slot : slotOf(UNKNOWN);
    }

    /** assets/weather 下的文件名。 */
    public static String fileName(int code) {
        return code + ".webp";
    }
}
