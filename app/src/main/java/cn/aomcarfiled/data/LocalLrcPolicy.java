package cn.aomcarfiled.data;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 本地歌词缓存的纯策略（m364，移植参考件 P4）。
 *
 * 为什么拆出纯 Java 层：歌名归一化、[ti:]/[ar:] 标签提取、三轮匹配判据、
 * 酷我时间戳清洗、编码探测、XOR 都是字符串/字节运算，不碰 android.jar。
 * 2G 车机上扫描只在在线歌词失败/换歌时跑一次，不在 onDraw 路径上；
 * 规则集中在这里可离线断言，避免"肉眼像对、逻辑错"。
 */
public final class LocalLrcPolicy {

    /** 酷我增强时间戳：[1234,567] / [<[1234,567>]] → [mm:ss.xx]。 */
    private static final Pattern TS = Pattern.compile("\\[<?\\[?(\\d+),(-?\\d+)\\]?>?\\]");

    private LocalLrcPolicy() {}

    /** 归一化：小写、去空格/连字符/下划线、全角括号转半角。 */
    public static String norm(String s) {
        if (s == null) return "";
        return s.toLowerCase(Locale.US)
                .replace(" ", "").replace("-", "").replace("_", "")
                .replace("（", "(").replace("）", ")");
    }

    /** 取 [ti:xxx] / [ar:xxx] 标签值；没有返回空串。 */
    public static String tag(String text, String key) {
        if (text == null) return "";
        int i = text.indexOf(key);
        if (i < 0) return "";
        int e = text.indexOf(']', i);
        if (e < 0) return "";
        return text.substring(i + key.length(), e).trim();
    }

    /**
     * 第一轮：文件名归一化后含歌名就算命中（老的 .lrc 布局）。
     * 歌名为空永不命中。
     */
    public static boolean nameMatches(String fileName, String title) {
        String t = norm(title);
        return t.length() > 0 && norm(fileName).contains(t);
    }

    /**
     * 第二轮：文件内容 [ti:] 命中歌名、且 [ar:]（若有）命中歌手。
     * 歌名互相包含即可（hash 缓存里标签常带后缀）；歌手给了就必须匹配。
     */
    public static boolean tagMatches(String text, String title, String artist) {
        String t = norm(title);
        if (t.length() == 0) return false;
        String ti = norm(tag(text, "[ti:"));
        if (ti.length() == 0 || (!ti.contains(t) && !t.contains(ti))) return false;
        String a = norm(artist);
        if (a.length() == 0) return true;
        String ar = norm(tag(text, "[ar:"));
        return ar.length() == 0 || ar.contains(a);
    }

    /**
     * m560：自定义歌词目录的候选文件名（乐酷命名规则）——歌名.lrc / 歌名-歌手.lrc。
     *
     * <p>为什么单独给精确候选而非只靠 nameMatches 包含匹配：用户手动放的歌词
     * 文件名规整，精确命中可优先于遍历整个缓存树；歌名为空不产出候选，
     * 歌手为空时只留「歌名.lrc」，避免生成「歌名-.lrc」这种脏名。
     */
    public static String[] candidateNames(String title, String artist) {
        String t = title == null ? "" : title.trim();
        if (t.length() == 0) return new String[0];
        String a = artist == null ? "" : artist.trim();
        if (a.length() == 0) return new String[]{t + ".lrc"};
        return new String[]{t + ".lrc", t + "-" + a + ".lrc"};
    }

    /** 歌词正文最短长度，低于它不像歌词（避免命中随机小文件）。 */
    public static final int MIN_LYRIC_LEN = 20;
    /** 超过它跳过（hash 缓存里混着大文件，读了也是浪费）。 */
    public static final int MAX_FILE_BYTES = 512 * 1024;

    public static boolean usableText(String s) {
        return s != null && s.length() > MIN_LYRIC_LEN;
    }

    /** 酷我时间戳清洗；非歌词文本原样返回。 */
    public static String clean(String s) {
        if (s == null) return null;
        String t = s.replace("\r\n", "\n").replace('\r', '\n');
        Matcher m = TS.matcher(t);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            try {
                long ms = Long.parseLong(m.group(1));
                String tag = String.format(Locale.US, "[%02d:%02d.%02d]",
                        ms / 60000, (ms / 1000) % 60, (ms % 1000) / 10);
                m.appendReplacement(sb, Matcher.quoteReplacement(tag));
            } catch (Throwable ignore) {
                // 单个时间戳坏了不影响整首
            }
        }
        m.appendTail(sb);
        return sb.toString();
    }

    /**
     * 编码探测：BOM(UTF-8/UTF-16LE) → UTF-8 合法性 → GBK 兜底。
     * 纯 Java 实现（java.nio charset，不依赖 android）。
     */
    public static String decodeCharset(byte[] b) {
        if (b == null) return null;
        try {
            if (b.length >= 3 && (b[0] & 0xff) == 0xef && (b[1] & 0xff) == 0xbb
                    && (b[2] & 0xff) == 0xbf) {
                return new String(b, 3, b.length - 3, "UTF-8");
            }
            if (b.length >= 2 && (b[0] & 0xff) == 0xff && (b[1] & 0xff) == 0xfe) {
                return new String(b, 2, b.length - 2, "UTF-16LE");
            }
            String u = new String(b, "UTF-8");
            if (u.indexOf('\ufffd') < 0) return u;
            return new String(b, "GBK");
        } catch (Throwable t) {
            try { return new String(b, "GBK"); } catch (Throwable t2) { return null; }
        }
    }

    /** .lrcx 的 XOR 解码：key 循环异或。 */
    public static byte[] xor(byte[] data, byte[] key) {
        if (data == null || key == null || key.length == 0) return data;
        byte[] out = new byte[data.length];
        for (int i = 0; i < data.length; i++) out[i] = (byte) (data[i] ^ key[i % key.length]);
        return out;
    }
}
