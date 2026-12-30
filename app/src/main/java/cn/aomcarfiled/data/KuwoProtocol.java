package cn.aomcarfiled.data;

import java.util.Locale;

/**
 * 酷我私有协议规则（m366，移植参考件 P6 的纯逻辑部分）。
 *
 * 为什么要拆纯 Java：控制键映射（尤其上一首是 MEDIA_PRE 不是 MEDIA_PREVIOUS）、
 * 状态枚举、版本画像（同包名不同版本行为差异大）全是字符串/整数判断，
 * 不碰 android.jar。车机上分支错了会乱跳，靠断言锁住比靠真机试更可靠。
 * 2G 红线：这些只在控制下发/广播到达时跑，不在 onDraw 路径上。
 */
public final class KuwoProtocol {

    /** 酷我私有控制广播。 */
    public static final String ACTION_MEDIA_BUTTON =
            "cn.kuwo.kwmusicauto.action.MEDIA_BUTTON";
    public static final String ACTION_PLAYER_STATUS =
            "cn.kuwo.kwmusicauto.action.PLAYER_STATUS";
    /** 私有广播的固定 extra 值。 */
    public static final String EXTRA_KEY = "floatmusic";

    /** 我方控制码（与 MediaBridge 的 PREV/TOGGLE/NEXT 对齐）。 */
    public static final int CMD_PREV = 0, CMD_PLAY_PAUSE = 1, CMD_NEXT = 2;

    /** AIDL 身份与 transact 编号。 */
    public static final String AIDL_TOKEN = "cn.kuwo.autosdk.IAutoSdkAidlInterface";
    public static final String AIDL_SERVICE = "cn.kuwo.autosdk.AutoSdkService";
    public static final int TRANSACT_STATE = 3, TRANSACT_POS = 4, TRANSACT_DUR = 5,
            TRANSACT_SEEK = 13;

    /** 状态广播 PLAYERSTATUS 枚举。 */
    public static final int ST_INIT = 0, ST_PLAYING = 1, ST_BUFFERING = 2,
            ST_PAUSE = 3, ST_STOP = 4;

    private KuwoProtocol() {}

    /** 是不是酷我的包（车机版/手机版/概念版/旧版）。 */
    public static boolean isKuwoPkg(String pkg) {
        if (pkg == null) return false;
        String p = pkg.toLowerCase(Locale.US);
        return p.startsWith("cn.kuwo.")
                || p.equals("com.kuwo.autosdk")
                || p.contains("kwmusic");
    }

    /**
     * legacy 版本才用私有协议：kwmusiccas / kwmusicauto / player 等旧包。
     * kwmusiccar（6.0 干净版）走标准 MediaSession，不碰私有 AIDL。
     */
    public static boolean isLegacyKuwo(String pkg) {
        if (pkg == null) return false;
        String p = pkg.toLowerCase(Locale.US);
        if (p.contains("kwmusiccar")) return false;
        return isKuwoPkg(pkg);
    }

    /**
     * 我方控制码 → 酷我广播 EXTRA 值。
     * 关键坑：上一首是 MEDIA_PRE，不是 MEDIA_PREVIOUS（照抄标准名收不到）。
     * play/pause 是同一个键，按当前播放态决定发哪个，由调用方传 playing。
     */
    public static String extraFor(int cmd, boolean playing) {
        if (cmd == CMD_NEXT) return "MEDIA_NEXT";
        if (cmd == CMD_PREV) return "MEDIA_PRE";
        if (cmd == CMD_PLAY_PAUSE) return playing ? "MEDIA_PAUSE" : "MEDIA_PLAY";
        return null;
    }

    /** 状态广播值 → 是否在播；未知值按不在播（宁可少动，别乱跳）。 */
    public static boolean playingFromStatus(int status) {
        return status == ST_PLAYING || status == ST_BUFFERING;
    }

    /** 60009（6.0.0.9）拖进度后歌词需显式对齐。 */
    public static boolean seekNeedsLyricAlign(int versionCode) {
        return versionCode == 60009;
    }

    /** 6010（6.0.1.0）私有广播/AIDL 的 playing 不可靠，必须忽略。 */
    public static boolean ignorePrivatePlaying(int versionCode) {
        return versionCode == 6010;
    }

    /** AIDL transact(4)/(5) 读到的位置/时长 sanity 检查，挡住 rid 污染的野值。 */
    public static boolean sanePosDur(long posMs, long durMs) {
        if (posMs < 0 || durMs <= 0) return false;
        if (posMs > durMs + 5000L) return false;   // 位置超时长太多 = 读到假值
        return durMs <= 12L * 60L * 60L * 1000L;  // 12 小时以上不可能是歌曲
    }
}
