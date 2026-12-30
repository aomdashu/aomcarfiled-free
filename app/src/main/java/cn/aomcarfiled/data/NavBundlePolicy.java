package cn.aomcarfiled.data;

import java.util.ArrayList;
import java.util.List;

/**
 * 高德广播字段的多形态取值（m363，移植参考件 P7 的解析工具）。
 *
 * 为什么要抽象出取值接口：高德同一个字段在不同车机/版本上可能是 int、String、
 * boolean，车道编号数组可能是 int[] 也可能是 "1,2,3" 字符串。NavCardStore 原本
 * 每个字段写一遍 anyInt/intOr 的兼容分支，又散又难测。这里把"怎么取值"做成
 * 纯 Java 的 Source 接口，取值规则能离线断言，NavCardStore 只负责把 Intent 包装成
 * Source（未包装前不碰 android.jar）。
 *
 * 2G 红线：这些方法只在广播到达时（1Hz）跑，不在 onDraw 路径上。
 */
public final class NavBundlePolicy {

    /** 把广播/JSON 抽象成"按 key 取值"，未知类型统一返回 null。 */
    public interface Source {
        Object get(String key);
    }

    private NavBundlePolicy() {}

    /** 多候选键：返回第一个"有值"的 key 的结果。 */
    public static Object first(Source s, String... keys) {
        if (s == null) return null;
        for (int i = 0; i < keys.length; i++) {
            Object v = s.get(keys[i]);
            if (v != null) return v;
        }
        return null;
    }

    /** int 兼容：Integer / Number / 可解析字符串；失败返回 fallback。 */
    public static int gInt(Source s, int fallback, String... keys) {
        Object v = first(s, keys);
        if (v == null) return fallback;
        if (v instanceof Number) return ((Number) v).intValue();
        if (v instanceof Boolean) return ((Boolean) v) ? 1 : 0;
        String t = v.toString().trim();
        if (t.length() == 0) return fallback;
        try {
            // 有的车机发 "16米" 这类带单位的串，取开头数字
            int end = 0;
            while (end < t.length() && ((t.charAt(end) >= '0' && t.charAt(end) <= '9')
                    || (end == 0 && t.charAt(end) == '-'))) end++;
            if (end == 0) return fallback;
            return Integer.parseInt(t.substring(0, end));
        } catch (Throwable t2) {
            return fallback;
        }
    }

    /** double 兼容：Number / 可解析字符串。 */
    public static double gDouble(Source s, double fallback, String... keys) {
        Object v = first(s, keys);
        if (v == null) return fallback;
        if (v instanceof Number) return ((Number) v).doubleValue();
        try {
            return Double.parseDouble(v.toString().trim());
        } catch (Throwable t) {
            return fallback;
        }
    }

    /** boolean 兼容：Boolean / 0/1 数字 / "true"/"false"/"1"/"0"。 */
    public static boolean gBool(Source s, boolean fallback, String... keys) {
        Object v = first(s, keys);
        if (v == null) return fallback;
        if (v instanceof Boolean) return (Boolean) v;
        if (v instanceof Number) return ((Number) v).intValue() != 0;
        String t = v.toString().trim().toLowerCase();
        if ("true".equals(t) || "1".equals(t)) return true;
        if ("false".equals(t) || "0".equals(t)) return false;
        return fallback;
    }

    /** 字符串：任意值 toString，空白视为无值。 */
    public static String gStr(Source s, String fallback, String... keys) {
        Object v = first(s, keys);
        if (v == null) return fallback;
        String t = v.toString().trim();
        return t.length() == 0 ? fallback : t;
    }

    /**
     * int[] 兼容：int[] / Integer[] / List / "1,2,3" 逗号串。
     * 高德车道编号（P7 m354 曾删、本批覆盖 m221 一并恢复时会用到）。
     */
    public static int[] intArray(Source s, int[] fallback, String... keys) {
        Object v = first(s, keys);
        if (v == null) return fallback;
        List<Integer> out = new ArrayList<Integer>();
        if (v instanceof int[]) {
            int[] a = (int[]) v;
            for (int i = 0; i < a.length; i++) out.add(Integer.valueOf(a[i]));
        } else if (v instanceof Integer[]) {
            Integer[] a = (Integer[]) v;
            for (int i = 0; i < a.length; i++) if (a[i] != null) out.add(a[i]);
        } else if (v instanceof List) {
            List<?> a = (List<?>) v;
            for (int i = 0; i < a.size(); i++) {
                Integer n = toIntOrNull(a.get(i));
                if (n != null) out.add(n);
            }
        } else {
            String t = v.toString().trim();
            if (t.length() == 0) return fallback;
            String[] parts = t.split("[,，\\s]+");
            for (int i = 0; i < parts.length; i++) {
                Integer n = toIntOrNull(parts[i]);
                if (n != null) out.add(n);
            }
        }
        if (out.isEmpty()) return fallback;
        int[] r = new int[out.size()];
        for (int i = 0; i < r.length; i++) r[i] = out.get(i).intValue();
        return r;
    }

    private static Integer toIntOrNull(Object v) {
        if (v == null) return null;
        if (v instanceof Number) return Integer.valueOf(((Number) v).intValue());
        try {
            return Integer.valueOf(v.toString().trim());
        } catch (Throwable t) {
            return null;
        }
    }
}
