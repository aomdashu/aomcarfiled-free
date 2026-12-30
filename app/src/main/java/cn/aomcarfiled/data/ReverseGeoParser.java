package cn.aomcarfiled.data;

/**
 * Nominatim jsonv2 → 城市名（纯 Java，无 android 依赖）。
 *
 * <p>单独成类是为了**能被离线套件直接编译验证**（tools/checks 只编纯类，
 * 碰到 android.os 就编不过）；{@link ReverseGeo} 负责网络与线程，这里只管摘字段。
 */
public final class ReverseGeoParser {

    private ReverseGeoParser() {}

    /**
     * 从 Nominatim 的 jsonv2 里取城市名。
     *
     * <p>取值顺序 **city → town → county → state**：中国境内 `city` 是地级市，
     * 县级市/镇会落在 `town`，更偏的地方只剩 `county`；再不行拿省名也比空白强
     * （原车也是"就近给个行政区名"这个粒度）。取不到返回 null。
     *
     * <p>纯字符串处理而不是引 JSON 库：与 {@link OpenMeteoSource} 同一套取舍——
     * 只为几个字段引一套解析器，在单 dex 车机上不划算，摘错也只是名字不对。
     */
    public static String cityFromJson(String json) {
        if (json == null) return null;
        int a = json.indexOf("\"address\"");
        if (a < 0) return null;
        int open = json.indexOf('{', a);
        int close = json.indexOf('}', open);
        if (open < 0 || close < 0) return null;
        String addr = json.substring(open, close);
        for (String key : new String[]{"city", "town", "county", "state"}) {
            String v = value(addr, key);
            if (v != null && v.length() > 0) return v;
        }
        return null;
    }

    /** 取 `"key":"值"` 的值；没有、空串、纯数字都算没有。 */
    private static String value(String json, String key) {
        String tag = "\"" + key + "\"";
        int i = json.indexOf(tag);
        if (i < 0) return null;
        int colon = json.indexOf(':', i + tag.length());
        if (colon < 0) return null;
        int q1 = json.indexOf('"', colon + 1);
        if (q1 < 0) return null;
        int q2 = json.indexOf('"', q1 + 1);
        if (q2 < 0) return null;
        String v = json.substring(q1 + 1, q2).trim();
        return v.length() == 0 ? null : v;
    }
}
