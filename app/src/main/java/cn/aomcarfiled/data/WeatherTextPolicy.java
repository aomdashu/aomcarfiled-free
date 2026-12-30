package cn.aomcarfiled.data;

/**
 * m128：天气图标撤掉后，天气文字的取文与字号口径（纯 Java，可离线断言）。
 *
 * 原来「晴/多云」靠和风位图表达，字号由图标半径反推；现在统一用中文现象本身
 * 当主视觉。这里只做两件事：
 *   1. 取文：有数据就用数据源的中文现象，没数据按「获取中/未获取」分流；
 *   2. 定字号：给定方框边长和字数，算一个既不越框也不虚胖的字号。
 *
 * 不依赖 Android、不持有 Context，绘制侧只拿返回值去 setTextSize/drawText。
 */
public final class WeatherTextPolicy {

    public static final String NO_DATA = "未获取";
    public static final String FETCHING = "获取中…";

    /** 方框文字默认上下限，调用方可按档位覆盖。 */
    public static final float DEFAULT_MIN = 12f;
    public static final float DEFAULT_MAX = 42f;

    /** 宽度占方框的比例：留出两侧呼吸位，别让文字贴边。 */
    private static final float WIDTH_RATIO = 0.86f;
    /** 高度占方框的比例：CJK 字形近似一个 em，过大就会顶到格子边。 */
    private static final float HEIGHT_RATIO = 0.40f;

    private WeatherTextPolicy() {}

    /**
     * 有数据优先用数据源文字；空串按无数据处理。
     * 取数中与「没配城市/失败」要分开：前者告诉用户在等，后者不骗人。
     */
    public static String condition(String raw, boolean has, boolean fetching) {
        if (has) {
            return raw == null || raw.length() == 0 ? NO_DATA : raw;
        }
        return fetching ? FETCHING : NO_DATA;
    }

    /** 方框档字号：宽度按字数摊，高度封顶，再夹到调用方给的区间。 */
    public static float slotTextSize(float side, String text, float min, float max) {
        if (side <= 0f || text == null || text.length() == 0) return min;
        float byWidth = side * WIDTH_RATIO / text.length();
        float byHeight = side * HEIGHT_RATIO;
        return clamp(min, max, Math.min(byWidth, byHeight));
    }

    /** 行内字号：只受可用宽约束，长度用 CJK 的「一字约一 em」上界估。 */
    public static float inlineTextSize(float available, String text, float min, float max) {
        if (available <= 0f || text == null || text.length() == 0) return min;
        return clamp(min, max, available / text.length() * 0.94f);
    }

    /** 供离线断言用的几何判据：字宽不越框，字高也不顶格。 */
    public static boolean fits(float side, String text, float size) {
        if (side <= 0f || text == null || text.length() == 0 || size <= 0f) return false;
        return size * text.length() <= side * WIDTH_RATIO
                && size <= side * HEIGHT_RATIO + 0.01f;
    }

    public static float clamp(float min, float max, float value) {
        float lo = Math.min(min, max);
        float hi = Math.max(min, max);
        return value < lo ? lo : value > hi ? hi : value;
    }

    // ------------------------------------------------------------------
    // m360：城市名三级降级（移植参考件 Painter 的地名策略，按本项目单行布局适配）。
    //
    // 参考件把地名缩字号后折成两行，但本项目城市行只有一行空间（上面紧贴现象行，
    // 两行会撞进现象文字）。所以适配成：
    //   ① 原字号放得下 → 原样；
    //   ② 放不下 → 缩字号，但不低于基准的 72%（再小看不清）；
    //   ③ 缩到下限仍放不下 → 在行政区后缀（市/县/区/州/盟/旗/乡/镇）处智能截断，
    //      保留可辨识的前半段 + 省略号，而不是一刀切尾部。
    // 宽度用 CJK「一字约一 em」上界估（城市名几乎全中文，误差可接受），
    // 纯 Java 无 Android 依赖、可离线断言；最后绘制侧仍叠一层 Ui.ellipsize 用真实
    // Paint 测量兜底（latin/全角混排时测量更准）。
    // ------------------------------------------------------------------

    /** 缩字号下限占基准的比例（参考件 v67.5 的 72%）。 */
    public static final float CITY_MIN_SCALE = 0.72f;
    /** 智能截断时省略号占的字数。 */
    private static final int ELLIPSIS_CHARS = 1;

    /** 城市名布局决策结果（纯值对象，绘制侧读字段，不反算）。 */
    public static final class CityLayout {
        public final String text;
        public final float sizeScale;   // 相对基准字号的比例，1.0=未缩
        public final int tier;          // 1=原样 2=缩字号 3=后缀截断

        CityLayout(String text, float sizeScale, int tier) {
            this.text = text;
            this.sizeScale = sizeScale;
            this.tier = tier;
        }
    }

    /** 按 CJK 一字一 em 估算文本宽度。 */
    private static float estWidth(String s, float size) {
        return s == null ? 0f : s.length() * size;
    }

    /**
     * 城市名三级降级。返回可直接绘制的结果；调用方用 {@code baseSize * sizeScale}
     * 作为真实字号，并再叠一次真实 Paint 的 ellipsize 兜底。
     *
     * @param city     城市名，可含/too长；null 或空返回 tier=1 空串
     * @param baseSize 基准字号（px）
     * @param maxW     可用宽度（px）
     */
    public static CityLayout cityLayout(String city, float baseSize, float maxW) {
        if (city == null || city.length() == 0 || baseSize <= 0f || maxW <= 0f) {
            return new CityLayout(city == null ? "" : city, 1f, 1);
        }
        if (estWidth(city, baseSize) <= maxW) {
            return new CityLayout(city, 1f, 1);       // ① 原样
        }
        float minSize = baseSize * CITY_MIN_SCALE;
        if (estWidth(city, minSize) <= maxW) {
            // ② 缩字号：按宽度反推比例，夹在下限与 1 之间。
            float scale = clamp(CITY_MIN_SCALE, 1f, maxW / estWidth(city, baseSize));
            return new CityLayout(city, scale, 2);
        }
        // ③ 缩到下限仍放不下：在行政区后缀处智能截断 + 省略号。
        // 后缀断行读起来比一刀切更自然（"昆明市盘龙区…"优于"昆明市盘龙…"）。
        int charsFit = Math.max(1, (int) (maxW / minSize) - ELLIPSIS_CHARS);
        int cut = citySuffixCut(city, charsFit);
        String head = city.substring(0, cut);
        return new CityLayout(head + "…", CITY_MIN_SCALE, 3);
    }

    /**
     * 在不超过 maxChars 的前提下，优先落在行政区后缀（市/县/区/州/盟/旗/乡/镇）
     * 之后；找不到就按 maxChars 硬截断。返回的下标是子串长度（含后缀字）。
     */
    private static int citySuffixCut(String city, int maxChars) {
        int n = city.length();
        if (maxChars >= n) return n;
        if (maxChars < 1) maxChars = 1;
        for (int i = maxChars; i >= 1; i--) {
            char c = city.charAt(i - 1);
            if (c == '市' || c == '县' || c == '区' || c == '州'
                    || c == '盟' || c == '旗' || c == '乡' || c == '镇') {
                return i;
            }
        }
        return maxChars;
    }
}
