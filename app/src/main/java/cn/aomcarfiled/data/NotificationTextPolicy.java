package cn.aomcarfiled.data;

/**
 * 通知里的文本 → 歌名/歌手对账（m361，参考嘟嘟桌面通知解析工程 P2 ①~④）。
 *
 * 为什么单独抽成纯 Java 类：这一层全是字符串判断，不碰 android.jar。
 * 2G 车机上的红线是「每帧零分配」——这里只在**通知到达时**跑一次，
 * 不在 onDraw 路径上，但仍然保持无正则、无集合、无 lambda，
 * 让 javac 离线断言能直跑（挂 android.jar 的类在 checks 里会 Stub!）。
 */
public final class NotificationTextPolicy {

    /** 占位文案：不是歌名。网易云会同时发 transport（真歌名）和常驻前台服务（占位）。 */
    private static final String[] PLACEHOLDER = {
            "正在播放", "点击进入", "点此进入", "点击打开", "点击查看", "点此打开",
            "暂无歌曲", "未在播放", "没有播放", "无歌曲", "等待播放",
            "音乐播放器", "正在运行", "后台运行"};

    /** App 名本身出现在标题里说明没拿到歌名。整条相等才算（" QQ音乐-夜曲 " 不是）。 */
    private static final String[] APP_NAMES = {
            "网易云音乐", "酷狗音乐", "酷我音乐", "QQ音乐", "咪咕音乐", "汽水音乐",
            "酷狗概念版", "蓝牙音乐", "USB音乐", "本地音乐", "在线音乐"};

    private NotificationTextPolicy() {}

    /**
     * 这条文本只是「正在播放/点击进入/App 名」这类占位吗？
     * 空串/null 也算占位（调用方据此跳过）。
     */
    public static boolean isPlaceholder(String s) {
        if (s == null) return true;
        String t = s.trim();
        if (t.length() == 0) return true;
        for (int i = 0; i < APP_NAMES.length; i++) {
            if (t.equals(APP_NAMES[i])) return true;
        }
        for (int i = 0; i < PLACEHOLDER.length; i++) {
            if (t.contains(PLACEHOLDER[i])) return true;
        }
        return false;
    }

    /**
     * 把「歌手 - 歌名」拆成 {歌手, 歌名}；拆不出来返回 null。
     * 先试带空格的规范分隔符（不会误伤歌名自身），再试无空格 "-"
     * ——无空格时只在右边带括号备注、或左边像歌手串时才拆，
     * 避免把本身带连字符的英文歌名（如 "Shoot-Out"）拆坏。
     */
    public static String[] splitSong(String s) {
        if (s == null) return null;
        String[] seps = {" - ", "\u2013 ", "\u2014 ", "\uff5c", "\u2223", " | "};
        for (int i = 0; i < seps.length; i++) {
            String sep = seps[i];
            int k = s.indexOf(sep);
            if (k > 0 && k < s.length() - sep.length()) {
                String a = s.substring(0, k).trim();
                String b = s.substring(k + sep.length()).trim();
                if (a.length() > 0 && b.length() > 0 && b.length() <= 40) {
                    return new String[]{a, b};
                }
            }
        }
        int k = s.indexOf('-');
        if (k > 0 && k < s.length() - 1) {
            String a = s.substring(0, k).trim();
            String b = s.substring(k + 1).trim();
            boolean rightHasNote = b.indexOf('(') >= 0 || b.indexOf('\uff08') >= 0;
            boolean leftLikeArtist = a.length() <= 24
                    && (a.indexOf('&') >= 0 || a.indexOf('\u3001') >= 0
                        || a.indexOf('/') >= 0 || a.indexOf(',') >= 0
                        || a.indexOf('\u548c') >= 0);
            if (a.length() > 0 && b.length() > 0 && b.length() <= 40
                    && (rightHasNote || leftLikeArtist)) {
                return new String[]{a, b};
            }
        }
        return null;
    }

    /** 车机版播放器的通知习惯把歌手写在前面（"歌手 - 歌名"），这些包要倒过来读。 */
    public static boolean artistFirst(String pkg) {
        if (pkg == null) return false;
        return pkg.endsWith(".auto") || pkg.indexOf(".car") > 0
                || pkg.equals("com.kugou.android.auto");
    }

    /**
     * 对账结果：分离出的 {歌名, 歌手}。任何一步拿不到就返回 null，
     * 调用方保留原样，不让猜测破坏已经从 MediaMetadata 拿准的歌名。
     *
     * @param first  通知第一行（通常是标题）
     * @param second 通知第二行（text/sub/ticker 里挑一条，可为 null）
     * @param pkg    发通知的包名，用来判车机倒装
     */
    public static String[] reconcile(String first, String second, String pkg) {
        if (first == null || first.trim().length() == 0) return null;
        if (isPlaceholder(first)) return null;
        String[] sp = splitSong(first.trim());
        if (sp == null) return null;
        String secondTrim = second == null ? "" : second.trim();
        if (secondTrim.length() > 0 && secondTrim.equals(sp[1])) {
            // 「歌手-歌名」：第二行正好等于右半边，说明顺序反了
            return new String[]{sp[1], sp[0]};
        }
        // 只有一行文本时没有第二行可以对账：车机版是一行「歌手 - 歌名」，
        // 不反过来就变成歌名=周杰伦，每个歌词源都拿歌手名去搜
        if (secondTrim.length() == 0 && artistFirst(pkg)) {
            return new String[]{sp[1], sp[0]};
        }
        return new String[]{sp[0], sp[1]};
    }
}
