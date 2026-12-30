package cn.aomcarfiled.data;

/**
 * 歌词时间轴稳定策略（m362，移植参考件 P3 的 b/c 两块）。
 *
 * 为什么单独抽成纯 Java 类：两个函数都是纯计算，不碰 android.jar。
 * 2G 车机红线是「每帧零分配」—— stretchRatio 在换歌/歌词到达时算一次，
 * 不在 onDraw 路径上；decodePos 只在冷启动读一次。无 android 依赖，
 * javac 离线断言能直跑。
 */
public final class LyricTimePolicy {

    /** 时长短于 30s 不可信（片头/广告/残谱），不做拉伸。 */
    private static final long MIN_DUR_MS = 30000L;
    /** 差异小于 1% 不值得动，免得把误差放大。 */
    private static final double MIN_DELTA = 0.01;
    /** 只接受 ±18%：真实变速版很少超过，超了说明时长数据本身不可信。 */
    private static final double RATIO_LO = 0.82;
    private static final double RATIO_HI = 1.18;

    private LyricTimePolicy() {}

    /**
     * 歌词总长 vs 歌曲总长的对齐比例。很多播放器不给播放位置，
     * 歌词从换歌那刻按真实时间走；渐变词的时间轴未必和音频一样长
     *（变速版/DJ版按原曲时间轴给），整首会越走越偏。
     * 用两个终点对齐：歌词时刻 × 本比例 ≈ 音频时刻。
     * 拿不到可信数据时返回 1.0（不变）。
     */
    public static double stretchRatio(long lyricDurMs, long songDurMs) {
        if (lyricDurMs <= 0 || songDurMs <= 0) return 1.0;
        if (songDurMs < MIN_DUR_MS || lyricDurMs < MIN_DUR_MS) return 1.0;
        double r = (double) songDurMs / (double) lyricDurMs;
        if (Math.abs(r - 1.0) < MIN_DELTA) return 1.0;
        if (r < RATIO_LO || r > RATIO_HI) return 1.0;
        return r;
    }

    /**
     * 定位歌词用的位置。播放器给了真实位置就原样用；没给（position==0，
     * nowPosition 只能按真实流逝外推）才乘拉伸比例对齐两个终点。
     * 提取成纯函数让「什么时候该拉伸」也能离线断言。
     */
    public static long effectivePosition(boolean hasRealPosition, long nowPosition,
                                         long lyricDurMs, long songDurMs) {
        if (hasRealPosition || nowPosition <= 0) return nowPosition;
        double r = stretchRatio(lyricDurMs, songDurMs);
        if (r == 1.0) return nowPosition;
        return Math.round(nowPosition * r);
    }

    /** 位置快照：歌名 + 歌手 + 位置 + 记录时刻 + 当时在不在播。 */
    public static final class Pos {
        public final String key;
        public final long position, at;
        public final boolean wasPlaying;

        public Pos(String key, long position, long at, boolean wasPlaying) {
            this.key = key;
            this.position = position;
            this.at = at;
            this.wasPlaying = wasPlaying;
        }
    }

    /**
     * 编码成偏好值。用 \u0001 分隔（歌名/歌手里几乎不可能出现），
     * 不用 "|" 是因为歌名常带 "|"；key 本身用 "|" 连接与 LyricsRepo.songKey 一致。
     */
    /*
     * m592：分隔符从 '\u0001' 换成 '\u2063'（INVISIBLE SEPARATOR）。
     *
     * <h4>为什么必须换（这条是踩出来的，不是理论）</h4>
     *
     * 偏好落在 XML 里：SharedPreferences 把 '\u0001' 写成 &#1; —— 而 XML 1.0
     * **不允许** 0x00~0x08/0x0B/0x0C/0x0E~0x1F 这些控制字符，连转义引用都不合法。
     * 于是 legacy_home.xml 下一次被解析时直接抛 XmlPullParserException，
     * SharedPreferences 当成"文件坏了"重新建一份空表 —— 用户所有设置（歌词字号、
     * 全局字号、昼夜、壁纸模式、卡片布局…）**整份回默认**。
     *
     * 实测：播一首歌后重启桌面，偏好键从 40+ 掉到 8（`lyric_pos_v2` 里能看到 &#1;）。
     * 用户看到的"歌词字号总是偏大"就是字号被重置回默认 18sp 的表象之一。
     */
    public static final char SEP = '\u2063';
    /** 旧格式分隔符，只用于兼容读取。 */
    private static final char LEGACY_SEP = '\u0001';

    public static String encodePos(String key, long position, long at, boolean playing) {
        if (key == null || key.length() == 0) return "";
        return xmlSafe(key) + SEP + position + SEP + at + SEP + (playing ? '1' : '0');
    }

    /**
     * 把 XML 1.0 不允许的控制字符剔掉（tab/LF/CR 合法，保留）。
     * 歌名/歌手理论上不该有控制字符，但歌名来自第三方播放器，不能假设它干净。
     */
    static String xmlSafe(String s) {
        if (s == null) return "";
        StringBuilder sb = null;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            boolean bad = (ch < 0x20 && ch != '\t' && ch != '\n' && ch != '\r') || ch == SEP;
            if (bad && sb == null) sb = new StringBuilder(s.length()).append(s, 0, i);
            if (sb != null && !bad) sb.append(ch);
        }
        return sb == null ? s : sb.toString();
    }

    /** 解码；格式不对返回 null。字段数用 -1 limit 保留尾部空串。 */
    public static Pos decodePos(String saved) {
        if (saved == null || saved.length() == 0) return null;
        String[] f = saved.split("[\u2063\u0001]", -1);   // m592：新旧分隔符都认
        if (f.length < 4) return null;
        try {
            long p = Long.parseLong(f[1]);
            long ts = Long.parseLong(f[2]);
            return new Pos(f[0], p, ts, "1".equals(f[3]));
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * 从快照推算「现在」的歌词位置。当时在播就把关机 durations 补上，
     * 但超过半小时不推（推出来没意义），推过头（超过歌长+15s）也不推。
     * 返回 -1 表示这条快照不可用（歌不对/太老/推过头）。
     */
    public static long restorePos(Pos snapshot, String currentKey, long nowMs, long songDurMs) {
        if (snapshot == null || currentKey == null || !currentKey.equals(snapshot.key)) return -1;
        if (snapshot.position <= 0 || snapshot.at <= 0) return -1;
        long age = nowMs - snapshot.at;
        if (age < 0 || age >= 30L * 60L * 1000L) return -1;
        long est = snapshot.wasPlaying ? snapshot.position + age : snapshot.position;
        if (songDurMs > 0 && est > songDurMs + 15000L) return snapshot.position; // 推过头就别推
        return est;
    }

    // ------------------------------------------------ P3 原文剩余 5 项（m365）

    /** seek 后保护期：播放器还会上报旧位置，这段时间忽略它的上报（10s）。 */
    public static final long SEEK_GUARD_MS = 10000L;

    /**
     * seek 保护判据：保护期内且上报值离目标还差很多 → 判为旧位置，忽略。
     * 用户实测「只有暂停再播放才对齐」就是被这个旧位置拽回去的。
     */
    public static boolean ignoreSeekStale(long nowMs, long guardUntil, long reported,
                                          long target) {
        if (guardUntil <= 0 || nowMs >= guardUntil) return false;
        return Math.abs(reported - target) > 3000L;
    }

    /**
     * 连续报同一位置检测（酷我实测永远报 0）：达到阈值就判播放器位置不可信，
     * 转自由计时。返回新的连续计数；调用方据此切模式。
     */
    public static int stalePosCount(long reported, long lastVal, int count, int threshold) {
        if (reported >= 0 && reported == lastVal) return count + 1;
        return 0;
    }

    public static boolean shouldEnterFreeRun(int count, int threshold) {
        return count >= threshold;
    }

    /** 外推位置钳制：不能超过歌长（防止被污染的假时长把歌词一路冲到歌尾）。 */
    public static long clampPosition(long pos, long songDurMs) {
        if (pos < 0) return 0;
        if (songDurMs > 0 && pos > songDurMs) return songDurMs;
        return pos;
    }

    /**
     * 行切换滞回判据：相邻行切换间隔 <1.2s 时保持上一句，防边界反复跳。
     * 返回 true=应保持上一行。
     */
    public static boolean keepPreviousLine(boolean hasPrevious, long nowMs, long changedAt,
                                           long minSwitchMs) {
        return hasPrevious && changedAt > 0 && (nowMs - changedAt) < minSwitchMs;
    }
    /**
     * m595（用户「歌词存在延迟，比歌慢了 1s」）：换句滞回 **1200ms → 250ms**。
     *
     * <p>1.2s 的本意是压住 LRC 里两个时间戳贴得很近的抖行，代价却是
     * "每次换句都要等上上一次换句满 1.2s" —— 密集段落里每句都被按住，
     * 屏幕上就恒定落后一句，正好是用户看到的那 1s。
     * 250ms 仍能压掉同一句被反复命中的抖动（抖动间隔通常 < 100ms），
     * 但不再把正常换句挡在门外。
     */
    public static final long LINE_SWITCH_MIN_MS = 250L;
}
