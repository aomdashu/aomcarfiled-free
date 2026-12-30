package cn.aomcarfiled.data;

import java.util.ArrayList;
import java.util.List;

/**
 * m656：歌词源里混进来的「歌名 / 歌手」文本过滤。
 *
 * <p>用户「封面一行组件需要保留，但是歌词源里会歌名文本占据空间」：
 * 顶部封面+歌名行不动，歌词区只放真正的歌词。部分歌词源（尤其是车机
 * 播放器通知和部分 LRC）会在开头塞一条带时间的「歌名 - 歌手」行，
 * 它和正文一样占一行高度，按空间算行数时会把真正的歌词挤掉。
 *
 * <p>口径只做**整行匹配**，不做包含匹配：歌词里出现歌手名字（例如
 * 「我想念歌手唱过的歌」）不能误删。只去掉开头连续的元数据行，
 * 正文里恰好与歌名相同的一句保留，避免误伤副歌。
 */
public final class LyricMetaPolicy {

    private LyricMetaPolicy() {
    }

    /** 去掉空白、标点、括号、连接符，只保留字母/数字并转小写。 */
    public static String normalize(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char ch = Character.toLowerCase(s.charAt(i));
            if (Character.isLetterOrDigit(ch)) sb.append(ch);
        }
        return sb.toString();
    }

    /** 元数据文本去掉括号内的附加说明后的归一化候选（「歌名 (Live)」也认作歌名）。 */
    private static String base(String s) {
        if (s == null) return "";
        String t = s;
        int a = t.indexOf('(');
        int b = t.indexOf('（');
        int cut = -1;
        if (a >= 0) cut = a;
        if (b >= 0 && (cut < 0 || b < cut)) cut = b;
        if (cut >= 0) t = t.substring(0, cut);
        return normalize(t);
    }

    /**
     * 这一整行是否只是歌名 / 歌手 / 「歌名 - 歌手」元数据。
     *
     * <p>归一化会把「歌名 - 歌手」变成「歌名歌手」，正好等于
     * title 归一化 + artist 归一化（两种顺序都认）。
     */
    public static boolean isSongMeta(String line, String title, String artist) {
        String n = normalize(line);
        if (n.length() == 0) return false;
        String t = normalize(title);
        String a = normalize(artist);
        String tb = base(title);
        String ab = base(artist);
        if (t.length() > 0 && n.equals(t)) return true;
        if (a.length() > 0 && n.equals(a)) return true;
        if (tb.length() > 0 && n.equals(tb)) return true;
        if (ab.length() > 0 && n.equals(ab)) return true;
        if (t.length() > 0 && a.length() > 0) {
            if (n.equals(t + a) || n.equals(a + t)) return true;
        }
        if (tb.length() > 0 && ab.length() > 0) {
            if (n.equals(tb + ab) || n.equals(ab + tb)) return true;
        }
        return false;
    }

    /**
     * 去掉歌词开头连续的歌名/歌手元数据行；遇到第一句真正歌词就停。
     *
     * <p>只处理开头：有些歌的副歌句恰好就是歌名，不能整首删掉。
     * 返回新列表（或原列表，未删时），不修改入参。
     */
    public static List<LyricsRepo.Line> stripLeadingMeta(List<LyricsRepo.Line> lines,
                                                         String title, String artist) {
        if (lines == null || lines.isEmpty()) return lines;
        int i = 0;
        while (i < lines.size() && isSongMeta(lines.get(i).s, title, artist)) i++;
        if (i == 0) return lines;
        return new ArrayList<>(lines.subList(i, lines.size()));
    }
}
