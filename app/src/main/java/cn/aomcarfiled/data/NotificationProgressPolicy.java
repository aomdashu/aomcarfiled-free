package cn.aomcarfiled.data;

/**
 * 通知里的播放进度换算（m367，移植参考件 P2 ⑤）。
 *
 * 为什么纯 Java：单位猜测（通知 progress 单位可能是毫秒/秒/百分比）是整数运算，
 * 不碰 android.jar，可离线断言。车机上猜错单位会让歌词定位完全错乱，
 * 所以规则必须能测。2G 红线：只在通知到达时（低频）算一次。
 */
public final class NotificationProgressPolicy {

    /** 通知进度超过这个时长（ms）才算新鲜，旧通知不能拿来定位。 */
    public static final long FRESH_MS = 15000L;

    private NotificationProgressPolicy() {}

    /**
     * 把通知的 progress/progressMax 换成毫秒位置。
     *
     * @param pos       通知报的当前进度
     * @param max       通知报的总量
     * @param knownDur  已知的整首时长（ms）；百分比档需要它换算，未知传 <=0
     * @return 换算后的 {位置ms, 时长ms}；不可信返回 null
     */
    public static long[] toMillis(long pos, long max, long knownDur) {
        if (pos < 0 || max <= 0) return null;
        if (max >= 3000) {
            // 几千以上基本是毫秒
            return new long[]{pos, max};
        }
        if (max >= 60) {
            // 撑到 60 以上基本是秒
            return new long[]{pos * 1000L, max * 1000L};
        }
        if (max <= 100 && knownDur > 30000) {
            // 正好 100 多半是百分比：有整首时长才能换算
            return new long[]{knownDur * pos / max, knownDur};
        }
        return null;   // 实在换算不了
    }

    /** 通知进度是否新鲜（按读取时刻判断，防旧通知把歌词拽回去）。 */
    public static boolean fresh(long readAtMs, long nowMs) {
        if (readAtMs <= 0) return false;
        long age = nowMs - readAtMs;
        return age >= 0 && age < FRESH_MS;
    }

    /** 换算结果 sanity：位置不能超时长太多，时长不能离谱。 */
    public static boolean sane(long[] ms) {
        if (ms == null || ms.length < 2 || ms[0] < 0 || ms[1] <= 0) return false;
        if (ms[0] > ms[1] + 5000L) return false;
        return ms[1] <= 12L * 60L * 60L * 1000L;
    }
}
