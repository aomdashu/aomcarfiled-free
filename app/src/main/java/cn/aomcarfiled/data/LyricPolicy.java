package cn.aomcarfiled.data;

import java.util.regex.Pattern;

/** 通知里的文本不一定是歌词；过滤口径与 Android 解耦，便于回归普通媒体通知。 */
public final class LyricPolicy {
    private static final Pattern PROGRESS =
            Pattern.compile("^\\d{1,2}:\\d{2}\\s*[/\\-]\\s*\\d{1,2}:\\d{2}$");

    private LyricPolicy() {}

    /** 通知字段的优先级不变，但媒体元数据不能压住已经取到的在线歌词。 */
    public static String pick(String title, String artist, String album, String notificationTitle,
                              String text, String sub, String ticker) {
        String line = candidate(ticker, title, artist, album, notificationTitle);
        if (line.length() > 0) return line;
        line = candidate(text, title, artist, album, notificationTitle);
        if (line.length() > 0) return line;
        return candidate(sub, title, artist, album, notificationTitle);
    }

    private static String candidate(String raw, String title, String artist,
                                    String album, String notificationTitle) {
        if (raw == null) return "";
        String t = raw.trim();
        if (t.length() == 0 || t.length() > 48) return "";
        if (same(t, title) || same(t, artist) || same(t, album) || same(t, notificationTitle)) {
            return "";
        }
        // m656：通知歌词里「歌名 - 歌手」「《歌名》」等组合也按元数据处理，
        // 只做整行匹配，包含歌手名的正常歌词保留。
        if (LyricMetaPolicy.isSongMeta(t, title, artist)) return "";
        if (t.startsWith("正在播放") || t.contains("点击返回") || PROGRESS.matcher(t).matches()) {
            return "";
        }
        return t;
    }

    private static boolean same(String line, String metadata) {
        return metadata != null && metadata.trim().length() > 0
                && line.equalsIgnoreCase(metadata.trim());
    }
}
