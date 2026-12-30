package cn.aomcarfiled.svc;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.SystemClock;

import cn.aomcarfiled.data.KuwoProtocol;
import cn.aomcarfiled.data.MediaBridge;

/**
 * 酷我私有协议（m366，移植参考件 P6）。
 *
 * 边界（很重要）：目标机远峰 IHU01 上酷我走标准 MediaSession 已正常，
 * 这里只在「酷我 legacy 包 + 标准通道没位置/控制失败」时兜底，
 * 绝不无条件抢 MediaBridge 的歌名/播放态——参考件实测过无条件写会把
 * 后台酷我顶到前台、把别的播放器歌词吞掉。规则集中在 KuwoProtocol。
 *
 * 2G 红线：广播只在按键/状态变化时发，AIDL 读取带节流，不在 onDraw 路径。
 */
public final class KuwoDirect {

    private KuwoDirect() {}

    /** 已装的酷我包（车机版 + 旧版全集），每个都 setPackage 定向群发。 */
    private static final String[] PACKAGES = {
            "cn.kuwo.kwmusiccar", "cn.kuwo.kwmusiccas", "cn.kuwo.kwmusicauto",
            "cn.kuwo.player", "com.kuwo.autosdk",
    };

    /** 发一次私有控制广播；返回是否至少发给了一个已装酷我包。 */
    public static boolean sendControl(Context c, int cmd, boolean playing) {
        String extra = KuwoProtocol.extraFor(cmd, playing);
        if (extra == null || c == null) return false;
        boolean sent = false;
        for (int i = 0; i < PACKAGES.length; i++) {
            if (!installed(c, PACKAGES[i])) continue;
            try {
                Intent it = new Intent(KuwoProtocol.ACTION_MEDIA_BUTTON);
                it.setPackage(PACKAGES[i]);
                it.putExtra(KuwoProtocol.EXTRA_KEY, extra);
                it.addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
                c.sendBroadcast(it);
                sent = true;
            } catch (Throwable ignore) {
            }
        }
        return sent;
    }

    private static boolean installed(Context c, String pkg) {
        try {
            c.getPackageManager().getApplicationInfo(pkg, 0);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    // ---- 状态广播：PLAYER_STATUS(0 INIT/1 PLAY/2 BUFFER/3 PAUSE/4 STOP) ----
    private static volatile String sTitle = "", sArtist = "";
    private static volatile boolean sPlaying;
    private static volatile long sAt;

    /** 注册状态监听；与 unregister 成对。 */
    public static synchronized void register(Context c) {
        if (c == null || sReceiver != null) return;
        sReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context ctx, Intent it) {
                if (it == null || !KuwoProtocol.ACTION_PLAYER_STATUS.equals(it.getAction())) return;
                try {
                    int st = it.getIntExtra("PLAYERSTATUS", -1);
                    String title = it.getStringExtra("play_music_name");
                    String artist = it.getStringExtra("play_music_artist");
                    if (title != null) sTitle = title;
                    if (artist != null) sArtist = artist;
                    sPlaying = KuwoProtocol.playingFromStatus(st);
                    sAt = SystemClock.elapsedRealtime();
                } catch (Throwable ignore) {
                }
            }
        };
        try {
            c.getApplicationContext().registerReceiver(sReceiver,
                    new IntentFilter(KuwoProtocol.ACTION_PLAYER_STATUS));
        } catch (Throwable t) {
            sReceiver = null;
        }
    }

    public static synchronized void unregister(Context c) {
        if (sReceiver == null || c == null) return;
        try { c.getApplicationContext().unregisterReceiver(sReceiver); } catch (Throwable ignore) {}
        sReceiver = null;
    }

    private static BroadcastReceiver sReceiver;

    /** 状态缓存 10 分钟内有效（参考件 kwFresh）。 */
    public static boolean fresh() {
        return sAt > 0 && SystemClock.elapsedRealtime() - sAt < 10L * 60L * 1000L;
    }

    /** 标准 MediaSession 缺歌名时才用私有广播缓存兜底。 */
    public static String title() { return fresh() ? sTitle : ""; }
    public static String artist() { return fresh() ? sArtist : ""; }

    /**
     * 6010 版本的私有 playing 不可靠，必须忽略（参考件版本画像）——
     * 本方法只给「非 6010 的 legacy 包」用，且调用方仅在没有标准播放态时取。
     */
    public static boolean playingIfReliable(String pkg) {
        int v = versionCodeOf(pkg);
        if (KuwoProtocol.ignorePrivatePlaying(v)) return false;
        return fresh() && sPlaying;
    }

    public static int versionCodeOf(String pkg) {
        if (sApp == null || pkg == null) return -1;
        try {
            return sApp.getPackageManager().getPackageInfo(pkg, 0).versionCode;
        } catch (Throwable t) {
            return -1;
        }
    }

    private static Context sApp;
    public static void attach(Context c) {
        if (c != null) sApp = c.getApplicationContext();
    }
}
