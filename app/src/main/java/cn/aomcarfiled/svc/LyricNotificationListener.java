package cn.aomcarfiled.svc;

import android.app.Notification;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import cn.aomcarfiled.data.LyricPolicy;
import cn.aomcarfiled.data.NotificationTextPolicy;

/**
 * 通知监听 —— 两件事：从音乐类通知里捞出"正在唱的那句"；
 * 以及给桌面通知胶囊提供原车通知的文本（2026-11-12 UI109 改造）。
 *
 * 为什么不做自己的播放器：这是桌面，不是播放器。歌词的唯一来源是
 * 第三方音乐 App 已经发出来的通知，这也是原产品同样的取数方式。
 * 不同 App 放歌词的字段不一样（有的 EXTRA_TEXT、有的 EXTRA_SUB_TEXT、
 * 老一点的还在 tickerText），所以三个都看，取"最不像歌名/歌手"的那条。
 *
 * 胶囊不显示图标：原车通知那颗大图标放进桌面太抢眼，桌面只取应用名 +
 * 一行文字自己画小药丸。这里也只存文本，不碰 Icon/Bitmap，避免把别的
 * 应用的 Parcelable 图像常驻内存。
 *
 * 隐私边界：不读屏幕；除「同时收起原车通知」开关显式开启外，不取消任何通知。
 */
public class LyricNotificationListener extends NotificationListenerService {

    // 元数据晚于通知到达时也要能重筛；缓存原文而不是过早把歌手名认成歌词。
    private static volatile TextSnapshot sText;
    private static volatile boolean sConnected;

    // ---- 桌面通知胶囊的数据源（2026-11-12 UI109 改造）----
    /** 开关开着时，非本应用的通知都进这张环形表（最新在前，最多 8 张）。 */
    private static final java.util.ArrayDeque<Card> sCards = new java.util.ArrayDeque<>();
    private static final int CARD_MAX = 8;
    private static final java.util.HashMap<String, String> sAppLabels = new java.util.HashMap<>();
    /**
     * 采集/清空自增的版本号。胶囊视图不持有通知服务引用：在 Ticker 秒级心跳里
     * 比对它即可知道「来新通知了」，既不轮询列表也不把 View 泄漏给系统。
     */
    private static volatile long sCardVersion;

    /** 一条通知：包名 / 应用名 / 标题 / 内容 / 通知 key / 三套时间。 */
    public static final class Card {
        public final String pkg, app, title, text, key;
        /** sbn.getPostTime()，保留原口径。 */
        public final long when;
        /** 墙上时钟，给「最近通知」列表显示 HH:mm。 */
        public final long wall;
        /** SystemClock.elapsedRealtime()，给胶囊判新旧与停留时长，改系统时间不受影响。 */
        public final long postedElapsed;
        Card(String pkg, String app, String title, String text, String key,
             long when, long wall, long postedElapsed) {
            this.pkg = pkg; this.app = app; this.title = title; this.text = text;
            this.key = key; this.when = when; this.wall = wall;
            this.postedElapsed = postedElapsed;
        }
    }

    /** 已截取的通知快照（最新在前），调用方只读。 */
    public static java.util.ArrayList<Card> cards() {
        synchronized (sCards) {
            return new java.util.ArrayList<>(sCards);
        }
    }

    /** 最新一条；没有则 null。桌面胶囊只显示这一条。 */
    public static Card latest() {
        synchronized (sCards) {
            return sCards.isEmpty() ? null : sCards.peekFirst();
        }
    }

    public static long cardVersion() {
        return sCardVersion;
    }

    public static void clearCards() {
        synchronized (sCards) {
            sCards.clear();
        }
        sCardVersion++;
    }

    private void capture(StatusBarNotification sbn, Bundle ex) {
        if (!cn.aomcarfiled.data.Prefs.captureCarNotifications(this)) return;
        String pkg = sbn.getPackageName();
        if (pkg == null || pkg.equals(getPackageName())) return;   // 自己发的歌词通知不算原车卡片
        String title = str(ex.getCharSequence(Notification.EXTRA_TITLE));
        String text = str(ex.getCharSequence(Notification.EXTRA_TEXT));
        if ((title == null || title.length() == 0)
                && (text == null || text.length() == 0)) return;   // 空卡不截
        String key = "";
        try { key = sbn.getKey(); } catch (Throwable ignore) {}
        long wall = System.currentTimeMillis();
        long elapsed = android.os.SystemClock.elapsedRealtime();
        synchronized (sCards) {
            // 同内容重发（进度类通知）原地更新，不挤占环形表
            for (Card c : sCards) {
                if (c.title.equals(title) && c.text.equals(text)) {
                    sCards.remove(c);
                    break;
                }
            }
            sCards.addFirst(new Card(pkg, appLabel(pkg), title, text, key,
                    sbn.getPostTime(), wall, elapsed));
            while (sCards.size() > CARD_MAX) sCards.removeLast();
        }
        sCardVersion++;   // 哪怕同内容重发也要刷新胶囊的停留计时

        // 可选「真正取代」：撤掉原车那条系统通知，桌面胶囊接管展示。
        // 持续型（导航/倒车/媒体）与媒体会话通知一律不动；失败静默降级为两者并存。
        if (cn.aomcarfiled.data.Prefs.capsuleHideOem(this)
                && !sbn.isOngoing() && !ex.containsKey(Notification.EXTRA_MEDIA_SESSION)) {
            try { cancelNotification(key); } catch (Throwable ignore) {}
        }
    }

    private String appLabel(String pkg) {
        String cached = sAppLabels.get(pkg);
        if (cached != null) return cached;
        String label = pkg;
        try {
            CharSequence cs = getPackageManager().getApplicationLabel(
                    getPackageManager().getApplicationInfo(pkg, 0));
            if (cs != null && cs.length() > 0) label = cs.toString();
        } catch (Throwable ignore) {
        }
        sAppLabels.put(pkg, label);
        return label;
    }

    private static final class TextSnapshot {
        final String pkg, key, title, text, sub, ticker;
        /** m361：从通知文本拆出的歌名/歌手，仅供 MediaMetadata 缺失时兜底。 */
        final String songTitle, songArtist;
        /** m367：通知里读到的播放位置（ms）与读取时刻。 */
        final long posMs, posAt;

        TextSnapshot(StatusBarNotification sbn, String title, String text, String sub, String ticker,
                     String songTitle, String songArtist, long posMs, long posAt) {
            pkg = sbn.getPackageName();
            key = sbn.getKey();
            this.title = title;
            this.text = text;
            this.sub = sub;
            this.ticker = ticker;
            this.songTitle = songTitle;
            this.songArtist = songArtist;
            this.posMs = posMs;
            this.posAt = posAt;
        }
    }

    @Override
    public void onListenerConnected() {
        super.onListenerConnected();
        sConnected = true;
        // m361「先放歌、后开权限」：系统只在通知新到达时回调 onNotificationPosted，
        // 服务刚绑上时正在播的那条早就发过了。补读已经存在的通知。
        // 两轮：普通通知先过，category=transport（播放器带真歌名那条）最后过，
        // 让它盖住前台服务的占位通知；解析仍走 onNotificationPosted，不另起一套。
        try {
            StatusBarNotification[] all = getActiveNotifications();
            if (all == null) return;
            for (int pass = 0; pass < 2; pass++) {
                for (int i = 0; i < all.length; i++) {
                    try {
                        StatusBarNotification sbn = all[i];
                        if (sbn == null) continue;
                        boolean transport = sbn.getNotification() != null
                                && "transport".equals(sbn.getNotification().category);
                        if (transport != (pass == 1)) continue;
                        onNotificationPosted(sbn);
                    } catch (Throwable ignore) {
                        // 单条通知解析失败不能挡住其余通知
                    }
                }
            }
        } catch (Throwable ignore) {
            // 通知使用权被系统回收时 getActiveNotifications 会抛，静默降级
        }
    }

    @Override
    public void onListenerDisconnected() {
        super.onListenerDisconnected();
        sConnected = false;
        sText = null;
    }

    public static boolean isConnected() {
        return sConnected;
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn == null) return;
        try {
            Notification n = sbn.getNotification();
            if (n == null || n.extras == null) return;
            Bundle ex = n.extras;

            // 桌面通知胶囊采集（2026-11-12）：必须在媒体判定 early-return 之前——
            // 非媒体通知（原车系统弹的提示）恰恰是胶囊要显示的对象。
            capture(sbn, ex);

            // 只处理媒体通知：API 21 的 EXTRA_MEDIA_SESSION 有值就说明是播放器发的
            boolean isMedia = ex.containsKey(Notification.EXTRA_MEDIA_SESSION);
            if (!isMedia) return;

            String title = str(ex.getCharSequence(Notification.EXTRA_TITLE));
            String text = str(ex.getCharSequence(Notification.EXTRA_TEXT));
            String sub = str(ex.getCharSequence(Notification.EXTRA_SUB_TEXT));
            String ticker = n.tickerText == null ? "" : str(n.tickerText);

            // m361：网易云等会同时发 transport（真歌名）和常驻前台服务
            //（标题是「网易云音乐正在播放」）。占位那条别写进快照盖掉真歌名。
            if (NotificationTextPolicy.isPlaceholder(title)) return;
            // 车机版常把「歌手 - 歌名」塞在一行，拆开对账后才是歌词源要的歌名。
            // 拆出的歌手放独立字段，绝不塞回 text/sub——那是歌词候选位。
            String second = NotificationTextPolicy.isPlaceholder(text) ? sub : text;
            if (NotificationTextPolicy.isPlaceholder(second)) second = ticker;
            String[] pair = NotificationTextPolicy.reconcile(title, second, sbn.getPackageName());
            String songTitle = pair != null ? pair[0] : title;
            String songArtist = pair != null ? pair[1] : "";
            // m367：通知自带进度时读出来，供 MediaSession 没给位置时兜底。
            long posMs = -1, posAt = 0;
            try {
                Object pv = ex.get("android.progress"), mv = ex.get("android.progressMax");
                if (pv instanceof Integer && mv instanceof Integer) {
                    long[] ms = cn.aomcarfiled.data.NotificationProgressPolicy.toMillis(
                            ((Integer) pv).longValue(), ((Integer) mv).longValue(), -1);
                    if (cn.aomcarfiled.data.NotificationProgressPolicy.sane(ms)) {
                        posMs = ms[0];
                        posAt = System.currentTimeMillis();
                    }
                }
            } catch (Throwable ignore) {
            }

            sText = new TextSnapshot(sbn, title, text, sub, ticker, songTitle, songArtist,
                    posMs, posAt);
        } catch (Throwable ignore) {
            // 通知解析不能抛回系统，否则这个 listener 会被系统禁掉
        }
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        if (sbn == null) return;
        try {
            TextSnapshot text = sText;
            if (text != null && text.key.equals(sbn.getKey())) sText = null;
        } catch (Throwable ignore) {
        }
    }

    /** m361：通知里拆出的歌名，供 MediaMetadata 没给 title 时兜底；只认当前媒体来源。 */
    public static String notificationSongTitle(String pkg) {
        TextSnapshot text = sText;
        if (text == null || pkg == null || pkg.length() == 0 || !pkg.equals(text.pkg)) return "";
        return text.songTitle == null ? "" : text.songTitle;
    }

    /** m361：通知里拆出的歌手，供 MediaMetadata 没给 artist 时兜底。 */
    public static String notificationSongArtist(String pkg) {
        TextSnapshot text = sText;
        if (text == null || pkg == null || pkg.length() == 0 || !pkg.equals(text.pkg)) return "";
        return text.songArtist == null ? "" : text.songArtist;
    }

    /** m367：通知里读到的位置（含新鲜度），仅供 MediaSession 没给位置时兜底。 */
    public static long notificationPosition(String pkg) {
        TextSnapshot text = sText;
        if (text == null || pkg == null || !pkg.equals(text.pkg)) return -1;
        if (!cn.aomcarfiled.data.NotificationProgressPolicy.fresh(
                text.posAt, System.currentTimeMillis())) return -1;
        return text.posMs;
    }

    /** 只接受当前媒体来源的文本；普通歌名/歌手通知应当让在线歌词接管。 */
    public static String currentLyric(String pkg, String title, String artist, String album) {
        TextSnapshot text = sText;
        if (text == null || pkg == null || pkg.length() == 0 || !pkg.equals(text.pkg)) return "";
        return LyricPolicy.pick(title, artist, album, text.title, text.text, text.sub, text.ticker);
    }

    @Override
    public void onDestroy() {
        sConnected = false;
        sText = null;
        super.onDestroy();
    }

    private static String str(CharSequence cs) {
        return cs == null ? "" : cs.toString();
    }
}
