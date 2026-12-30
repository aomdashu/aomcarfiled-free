package cn.aomcarfiled.data;

import android.content.ComponentName;
import android.content.Context;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.List;

import cn.aomcarfiled.svc.LyricNotificationListener;

/**
 * 媒体与歌词的取数桥。
 *
 * 取数路径刻意选了"轮询 MediaSessionManager"而不是"注册 MediaController.Callback"：
 * 车机上第三方音乐 App 的 session 会反复重建（切歌、被杀重启），Callback 需要重新绑，
 * 轮询 2s 一次的成本是一个 Binder 调用，换来的是一直能自愈。
 *
 * 没有通知使用权时 getActiveSessions 会抛 SecurityException —— 这不是错误，
 * 是 Android 的设计：只有被授权的监听者才能枚举其他应用的会话。
 */
public final class MediaBridge {

    public static final class State {
        public boolean permitted;       // 有通知使用权
        public boolean available;       // 有活跃会话
        public boolean playing;
        public String title = "";
        public String artist = "";
        public String pkg = "";
        public String lyric = "";
        public long position;
        public long duration;
        /** 专辑封面。只在换歌时更新 —— 每 2s 重新取一次 Bitmap 会白白制造垃圾。 */
        public android.graphics.Bitmap art;

        boolean sameAs(State o) {
            return o != null
                    && permitted == o.permitted && available == o.available && playing == o.playing
                    && eq(title, o.title) && eq(artist, o.artist)
                    && eq(lyric, o.lyric) && eq(pkg, o.pkg)
                    // 播放器可能先报曲名，再补时长和内嵌封面；两项也属于有效变化。
                    && duration == o.duration && art == o.art;
        }

        private static boolean eq(String a, String b) {
            return a == null ? b == null : a.equals(b);
        }
    }

    public interface Listener {
        void onMediaChanged(State s);
    }

    private static final State S = new State();
    private static final List<Listener> LS = new ArrayList<>();
    private static long sLastPoll;
    private static final long POLL_MS = 2000L;
    /** S 的字段最后一次被真实刷新的时刻；nowPosition() 用它外推播放进度。 */
    private static long sStateAt;

    /**
     * 最近一次轮询拿到的会话。
     *
     * 只为了"能发控制指令"而留的：轮询每次重新枚举会话，拿到的 MediaController
     * 是临时对象，不存下来的话点暂停时就没有可以下发的对象。API 21 的
     * MediaController 没有 release()，只持有引用不会泄漏 binder。
     * 会话消失（切后台被杀）时这里必须跟着置空，否则按钮会往一个死会话发指令。
     */
    private static MediaController sCtl;

    /**
     * 「点了播放键、应用刚被拉起」的待办窗口（elapsedRealtime 截止时刻，0 = 无）。
     *
     * 车机音乐应用 launch 后多数是 STOPPED（实测网易云车机版 state=1），只把应用
     * 拉到前台并不解决「点了不响」。窗口内第一次拿到会话且没在播时补一条 play；
     * 6s 还等不到会话就作废 —— 不能让它在以后莫名其妙去播别的应用。
     */
    private static long sPlayAt;
    private static final long PLAY_WAIT_MS = 6000L;

    // ---- 封面下载（2026-11-04）----
    /** 当前正在处理/已处理过的封面 key（来源 + 歌名 + 地址）。同一首不重复下载。 */
    private static String sArtKey = "";
    private static long sArtTriedAt;
    private static volatile boolean sArtBusy;
    /**
     * m275：当前 S.art 属于哪首歌（"pkg\u0001title"）。
     *
     * 换歌时不再把 S.art 清成 null（那会在下载失败时留下永久的灰方块），
     * 改为保留旧图当占位，并把归属记在这里。UI 通过
     * {@link #artOwnerMatches()} 判断手里这张图是不是当前歌的：
     *  · true  → 正常显示；
     *  · false → 说明是上一首的占位图，UI 可以选择淡化/不画。
     *
     * 为什么要这么一层：直接保留旧图会让用户在两首歌之间短暂看到
     * 上一首的封面，误以为封面错了。有了归属判断，UI 能做到
     * "有就淡化显示，没有就留空"，两种糟糕观感都能避开。
     */
    private static String sArtOwner = "";
    /** 失败后 30s 才允许重试：每 2s 轮询都撞一次网络会把车机的弱网拖死。 */
    private static final long ART_RETRY_MS = 30000L;
    /**
     * m275：同一封面连续失败次数，用于退避（2s/4s/8s/16s，上限 ART_RETRY_MS）。
     * 成功即清零；换歌/换地址也清零。
     */
    private static int sArtFailCount;
    /** 解码目标边长。卡片封面最大 120dp，280 密度下 260px 已过采样，再大纯属占内存。 */
    private static final int ART_MAX_PX = 260;
    private static final android.os.Handler UI =
            new android.os.Handler(android.os.Looper.getMainLooper());

    private MediaBridge() {}

    public static State state() {
        return S;
    }

    /**
     * 当前播放进度的"现在时"。轮询是 2s 一次，直接用 S.position 会卡在
     * 上次轮询值上，歌词按它滚动等于每 2s 跳一帧。播放中按已流逝时间外推
     * （speed 恒取 1：车机播放器极少变速播，外推误差远小于 2s 的台阶）。
     */
    public static long nowPosition() {
        State s = state();
        if (!s.playing) return s.position;   // m365：暂停冻结在真实位置，不外推
        long pos;
        if (sFreeRun) {
            // m365：播放器报的位置不可信（连续同值），用自己的时钟走。
            pos = sFreeRunBase + (SystemClock.elapsedRealtime() - sFreeRunAt);
        } else {
            pos = s.position + (SystemClock.elapsedRealtime() - sStateAt);
        }
        return cn.aomcarfiled.data.LyricTimePolicy.clampPosition(pos, s.duration);
    }

    // ---- m365：歌词位置可信度（seek 保护 / 骗人检测 / 自由计时）----
    private static long sSeekGuardUntil;
    private static long sSeekTarget = -1;
    private static long sLastReportedPos = -1;
    private static int sSamePosCount;
    private static volatile boolean sFreeRun;
    private static long sFreeRunBase, sFreeRunAt;
    private static final int STALE_POS_THRESHOLD = 4;

    /** 轮询拿到位置后：seek 保护 + 连续同值检测，结果写回 next.position。 */
    private static void guardLyricPosition(State next) {
        long reported = next.position;
        long now = System.currentTimeMillis();
        if (cn.aomcarfiled.data.LyricTimePolicy.ignoreSeekStale(
                now, sSeekGuardUntil, reported, sSeekTarget)) {
            // seek 后播放器还在报旧位置：保留上一次的位置，别被拽回去。
            next.position = state().position;
            return;
        }
        if (sSeekGuardUntil > 0 && now >= sSeekGuardUntil) {
            sSeekGuardUntil = 0; sSeekTarget = -1;
        }
        if (!next.playing || reported <= 0) { sSamePosCount = 0; return; }
        sSamePosCount = cn.aomcarfiled.data.LyricTimePolicy.stalePosCount(
                reported, sLastReportedPos, sSamePosCount, STALE_POS_THRESHOLD);
        sLastReportedPos = reported;
        if (cn.aomcarfiled.data.LyricTimePolicy.shouldEnterFreeRun(
                sSamePosCount, STALE_POS_THRESHOLD) && !sFreeRun) {
            sFreeRun = true;
            sFreeRunBase = reported;
            sFreeRunAt = SystemClock.elapsedRealtime();
        } else if (sSamePosCount == 0 && sFreeRun) {
            sFreeRun = false;   // 位置又开始动了，回到真实位置
        }
    }

    public static void addListener(Listener l) {
        synchronized (LS) {
            if (!LS.contains(l)) LS.add(l);
        }
    }

    public static void removeListener(Listener l) {
        synchronized (LS) {
            LS.remove(l);
        }
    }

    /** 组件 tick 时调用；内部节流到 2s。 */
    public static void poll(Context c) {
        long now = SystemClock.elapsedRealtime();
        if (now - sLastPoll < POLL_MS) return;
        sLastPoll = now;
        pollNow(c);
    }

    public static void pollNow(Context c) {
        Context app = c.getApplicationContext();
        sApp = app;   // m362：位置落盘用，pollNow 是唯一稳定拿到 Context 的入口
        State next = new State();
        String album = "";
        next.permitted = hasNotificationAccess(app);
        // 没有权限时整个枚举块会跳过，这里必须先清空，否则控制按钮会攥着上一次的会话
        sCtl = null;

        if (next.permitted) {
            MediaController best = null;
            try {
                MediaSessionManager msm =
                        (MediaSessionManager) app.getSystemService(Context.MEDIA_SESSION_SERVICE);
                if (msm != null) {
                    List<MediaController> all = msm.getActiveSessions(
                            new ComponentName(app, LyricNotificationListener.class));
                    if (all != null) {
                        /*
                         * 源锁定：桌面正在显示谁的歌，按钮就只发给谁。不锁定的话
                         * "playing 优先"会让别家一开播就抢走显示和派发目标——用户
                         * 看着 A 的歌点"下一首"，结果切的是 B 的歌。换歌不清锁
                         * （锁的是包不是歌），锁定的来源会话消失才解锁重新选。
                         */
                        /*
                         * m111（用户：「卡片绑定了酷我音乐，但是默认播放依旧是网易云」）：
                         * 关联应用此前只用于「点卡片打开哪个 App」，完全没参与会话挑选，
                         * 这里按 MediaSourcePolicy 的三条口径把它接进来。
                         *
                         * pkgs / playing 每轮建一次小数组（会话数通常 1~3，2s 一次），
                         * 换来的是挑选判据能被离线断言；onDraw 的零分配红线不受影响。
                         */
                        String bound = Prefs.musicPackage(app);
                        int n = all.size();
                        String[] pkgs = new String[n];
                        boolean[] playingAt = new boolean[n];
                        for (int k = 0; k < n; k++) {
                            MediaController mc = all.get(k);
                            pkgs[k] = mc.getPackageName();
                            PlaybackState ps = mc.getPlaybackState();
                            playingAt[k] = ps != null
                                    && ps.getState() == PlaybackState.STATE_PLAYING;
                        }
                        int boundAt = MediaSourcePolicy.boundIndex(bound, pkgs,
                                installed(app, bound));
                        if (boundAt >= 0) {
                            // 关联优先：暂停也认，不让别家正在播的会话把显示和控制抢走
                            best = all.get(boundAt);
                            android.util.Log.i("leghome.MediaBridge", "pick bound=" + bound
                                    + " hit=" + boundAt + " playing=" + playingAt[boundAt]);
                        } else if (MediaSourcePolicy.waitingForBound(boundAt)) {
                            // 关联的应用装着却没会话：不回落，卡片显示「未在播放」
                            android.util.Log.i("leghome.MediaBridge",
                                    "pick bound=" + bound + " no-session, no-fallback");
                        } else {
                            String locked = S.pkg;
                            if (locked != null && locked.length() > 0) {
                                for (MediaController mc : all) {
                                    if (locked.equals(mc.getPackageName())) {
                                        PlaybackState ps = mc.getPlaybackState();
                                        boolean playing = ps != null
                                                && ps.getState() == PlaybackState.STATE_PLAYING;
                                        if (best == null || playing) best = mc;
                                    }
                                }
                            }
                            if (best == null) {
                                int at = MediaSourcePolicy.autoIndex(playingAt);
                                best = at < 0 ? null : all.get(at);
                            }
                            android.util.Log.i("leghome.MediaBridge", "pick bound=" + bound
                                    + " auto=" + (best == null ? "none" : best.getPackageName()));
                        }
                    }
                }
            } catch (SecurityException se) {
                // 授权状态在系统里刚被撤销，但 Settings 还是旧值 —— 下一轮会自愈
                next.permitted = false;
            } catch (Throwable ignore) {
            }

            // 会话对象交给控制按钮用（见 transport）；没有会话时必须清空
            sCtl = best;

            if (best != null) {
                try {
                    next.available = true;
                    next.pkg = best.getPackageName();
                    rememberLast(app, next.pkg);
                    MediaMetadata md = best.getMetadata();
                    if (md != null) {
                        next.title = nn(md.getString(MediaMetadata.METADATA_KEY_TITLE));
                        next.artist = nn(md.getString(MediaMetadata.METADATA_KEY_ARTIST));
                        if (next.artist.length() == 0) {
                            next.artist = nn(md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST));
                        }
                        next.duration = md.getLong(MediaMetadata.METADATA_KEY_DURATION);
                        album = nn(md.getString(MediaMetadata.METADATA_KEY_ALBUM));
                        // m361：车机版播放器常在 MediaMetadata 里不给 title/artist，
                        // 但通知里是一行「歌手 - 歌名」。拆出的兜底值只在元数据缺失时用，
                        // 绝不覆盖 MediaMetadata 已经给准的歌名歌手。
                        if (next.title.length() == 0) {
                            next.title = LyricNotificationListener.notificationSongTitle(next.pkg);
                        }
                        if (next.artist.length() == 0) {
                            next.artist = LyricNotificationListener.notificationSongArtist(next.pkg);
                        }
                        // m366：酷我私有状态广播兜底——只补缺失字段，不抢标准会话
                        if (next.pkg != null
                                && cn.aomcarfiled.data.KuwoProtocol.isKuwoPkg(next.pkg)) {
                            try {
                                cn.aomcarfiled.svc.KuwoDirect.attach(app);
                                if (next.title.length() == 0) {
                                    next.title = cn.aomcarfiled.svc.KuwoDirect.title();
                                }
                                if (next.artist.length() == 0) {
                                    next.artist = cn.aomcarfiled.svc.KuwoDirect.artist();
                                }
                            } catch (Throwable ignore) {
                            }
                        }
                        /*
                         * 封面三态（2026-11-04 修「封面不读取」）：
                         *
                         * 1) 元数据里直接带 bitmap —— 少数播放器给，直接用。
                         * 2) 只给地址 —— QQ音乐车机版实测就是这种：keys 里只有
                         *    ALBUM_ART_URI=http://y.gtimg.cn/... ，没有 ART。
                         *    原代码只查 METADATA_KEY_ALBUM_ART，永远拿到 null，
                         *    封面就一直是灰方块。这类必须异步下载。
                         * 3) 换歌时先清空，别挂着上一首的图；下载完再填。
                         *
                         * 保留 S.art 兜底是另一个 bug 的修法：next 是新建 State，
                         * art 字段默认 null，直接赋给 S.art 等于每次轮询都清一次封面。
                         */
                        next.art = pickArtBitmap(md);
                        boolean changed = !next.title.equals(S.title) || !next.pkg.equals(S.pkg);
                        if (next.art == null) {
                            /*
                             * m275 用户「音乐封面会丢失」。
                             *
                             * 原来这里是 `next.art = changed ? null : S.art;` ——
                             * 换歌时把封面立刻清成 null，等异步下载回来再填。
                             * 于是只要下载失败/超时/被 ART_RETRY_MS 挡住，封面就
                             * **一直空着**（灰方块），而且下一轮轮询也不会再补
                             * （因为 changed 已经为 false，走的是 S.art 分支，
                             * 但 S.art 此刻正是 null）。
                             *
                             * 现在：换歌时保留旧封面作为占位，同时把「这张图属于哪首歌」
                             * 记下来（sArtOwnerPkg/Title）。UI 侧据此判断——旧图不会
                             * 被当成新歌的封面显示超过一小段时间，而下载失败时至少不是
                             * 灰方块。真正的解法是让 UI 知道自己拿到的是"上一首的图"，
                             * 见 artOwnerMatches()。
                             */
                            next.art = S.art;
                            String uri = md.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI);
                            if (uri == null || uri.length() == 0) {
                                uri = md.getString(MediaMetadata.METADATA_KEY_ART_URI);
                            }
                            if (uri == null || uri.length() == 0) {
                                uri = md.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI);
                            }
                            /*
                             * 失败也要能重试：ensureArtAsync 内部有 30s 节流，
                             * 这里额外允许"换歌"时绕过它——新歌的 key 必然不同，
                             * 天然不会被旧 key 挡住；真正会挡住的是同一首歌
                             * 反复失败的情形，那是节流该做的事。
                             */
                            ensureArtAsync(next.pkg, next.title, uri);
                        }
                    }
                    PlaybackState ps = best.getPlaybackState();
                    if (ps != null) {
                        next.playing = ps.getState() == PlaybackState.STATE_PLAYING;
                        next.position = ps.getPosition();
                        // m367：MediaSession 没给位置时，用通知自带进度兜底。
                        if (next.position <= 0 && next.playing && next.pkg != null) {
                            long np = LyricNotificationListener.notificationPosition(next.pkg);
                            if (np >= 0) next.position = np;
                        }
                        next.playing = honorPendingPlay(best, ps, next.playing);
                        // 缓冲到的位置不是总时长；未知时长保留 0，避免直播冒出进度条、
                        // 以及缓冲推进不断改变歌词请求键。
                    }
                } catch (Throwable ignore) {
                }
            }

            // MediaController 在 API 21 没有 release()，它只在注册 Callback 时持有
            // binder 引用；我们只用 getMetadata/getPlaybackState，对象直接交给 GC。

        }

        next.lyric = LyricNotificationListener.currentLyric(
                next.pkg, next.title, next.artist, album);

        synchronized (S) {
            guardLyricPosition(next);   // m365：seek 保护 + 骗人检测
            if (S.sameAs(next)) {
                // 播放位置变了也要刷进度
                S.position = next.position;
                S.playing = next.playing;
                sStateAt = SystemClock.elapsedRealtime();
                maybeSaveLyricPosition(next);
                return;
            }
            S.permitted = next.permitted;
            S.available = next.available;
            S.playing = next.playing;
            S.title = next.title;
            S.artist = next.artist;
            S.pkg = next.pkg;
            S.lyric = next.lyric;
            S.position = next.position;
            S.duration = next.duration;
            S.art = next.art;
            /*
             * m275：记录这张封面属于哪首歌。
             *
             * 换歌时 art 现在保留的是上一首的图（占位），必须让 UI 知道
             * "这不是当前歌的封面"。异步下载成功后 sArtOwner 会被改成本歌，
             * 那之后 artOwnerMatches() 才返回 true。
             */
            if (next.art == null) {
                sArtOwner = "";
            } else if (sArtOwner.length() == 0) {
                // 首次拿到图（元数据直给 bitmap 的情形），归属即当前歌
                sArtOwner = next.pkg + '\u0001' + next.title;
            }
        }
        sStateAt = SystemClock.elapsedRealtime();
        maybeSaveLyricPosition(next);
        fire();
    }

    /**
     * m362：把真实播放位置存进偏好，供冷启动 MediaSession 还没连上时接着唱。
     * 5s 节流：轮询 2s 一次，每次 apply() 都写 flash 太频繁；位置差不到 5s
     * 对「落在哪一句」没有影响。只在播放器给了真实位置（>0）且在播时写。
     */
    private static long sLastLyricPosSave;
    private static Context sApp;
    private static void maybeSaveLyricPosition(State s) {
        if (sApp == null || !s.playing || s.position <= 0 || s.title.length() == 0) return;
        long now = SystemClock.elapsedRealtime();
        if (now - sLastLyricPosSave < 5000L) return;
        sLastLyricPosSave = now;
        try {
            String key = s.title + "|" + s.artist + "|" + s.duration;
            String v = cn.aomcarfiled.data.LyricTimePolicy.encodePos(
                    key, s.position, System.currentTimeMillis(), true);
            Prefs.setLyricPosition(sApp, v);
        } catch (Throwable ignore) {
        }
    }

    /**
     * m275：当前 S.art 是否属于正在播的这首歌。
     *
     * UI 用它区分「真封面」与「换歌期间的上一首占位图」：
     *  · true  → 正常画；
     *  · false → 只在没有更好选择时画（淡化），或干脆留空。
     *
     * 返回 false 的两种正常情形：刚换歌还没下载回来、封面下载失败。
     */
    public static boolean artOwnerMatches() {
        synchronized (S) {
            if (S.art == null) return false;
            return sArtOwner.equals(S.pkg + '\u0001' + S.title);
        }
    }

    /** 把当前 State 推给所有监听者。封面异步到货时也要走这里。 */
    private static void fire() {
        Listener[] ls;
        synchronized (LS) {
            ls = LS.toArray(new Listener[0]);
        }
        for (Listener l : ls) {
            try {
                l.onMediaChanged(S);
            } catch (Throwable ignore) {
            }
        }
    }

    /**
     * 元数据里**直接带**的封面位图。取不到返回 null（多数国产车机音乐只给地址）。
     *
     * 先查 ALBUM_ART，再查 MediaDescription 的 icon —— 后者是 Android 5 之后
     * 推荐位置，部分播放器只填这一个。
     */
    private static android.graphics.Bitmap pickArtBitmap(MediaMetadata md) {
        try {
            android.graphics.Bitmap b = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
            if (b != null) return b;
        } catch (Throwable ignore) {
        }
        // m731：网易云 3.5（com.netease.cloudmusic.iot）同时写入 ALBUM_ART / ART / DISPLAY_ICON，
        // 部分曲目只填 ART 时兜底读取。
        try {
            android.graphics.Bitmap b = md.getBitmap(MediaMetadata.METADATA_KEY_ART);
            if (b != null) return b;
        } catch (Throwable ignore) {
        }
        try {
            android.media.MediaDescription d = md.getDescription();
            if (d != null) return d.getIconBitmap();
        } catch (Throwable ignore) {
        }
        return null;
    }

    /**
     * 按地址异步取封面。单一并发 + 结果回主线程写 S.art。
     *
     * 为什么必须异步：轮询跑在主线程（组件 onTick），在 2G 车机上同步下一个
     * 500×500 的图能卡出整整一帧黑。为什么只允许一个并发：拖动缩放桌面时
     * 轮询照跑，放开了就是一连串线程抢带宽。
     */
    private static void ensureArtAsync(final String pkg, final String title, final String uri) {
        if (uri == null || uri.length() == 0) return;
        if (sArtBusy) return;
        final String key = pkg + '\u0001' + title + '\u0001' + uri;
        long now = SystemClock.elapsedRealtime();
        /*
         * m275：按「连续失败次数」做退避，而不是按固定 30s 死挡。
         *
         * 原逻辑 `key 相同 && 30s 内` 直接 return，对一个**失败了**的 key
         * 意味着 30 秒后才允许再试一次；而轮询是 2s 一跳，用户听到的画面是
         * 「这首歌一直没有封面」——他要切歌再切回来才可能好。
         *
         * 现在：同一 key 首次失败后按 2s / 4s / 8s … 退避（上限 30s），
         * 成功则重置计数。弱网下能自愈，正常网络下也不会变成每 2s 撞一次。
         */
        if (key.equals(sArtKey)) {
            long wait = Math.min(ART_RETRY_MS, 2000L << Math.min(4, sArtFailCount));
            if (now - sArtTriedAt < wait) return;
        } else {
            sArtFailCount = 0;   // 换了地址/歌，退避重新开始
        }
        sArtKey = key;
        sArtTriedAt = now;
        sArtBusy = true;
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                final android.graphics.Bitmap bmp = fetchArt(uri);
                sArtBusy = false;
                if (bmp == null) {
                    // m275：记一次失败，让下一次重试按退避间隔执行。
                    sArtFailCount++;
                    return;
                }
                sArtFailCount = 0;
                UI.post(new Runnable() {
                    @Override
                    public void run() {
                        boolean hit;
                        synchronized (S) {
                            hit = pkg != null && pkg.equals(S.pkg)
                                    && title != null && title.equals(S.title);
                            if (hit) {
                                S.art = bmp;
                                // m275：下载成功才把归属改成这首歌——
                                // 在那之前 artOwnerMatches() 一直返回 false。
                                sArtOwner = pkg + '\u0001' + title;
                            }
                        }
                        if (hit) fire();
                    }
                });
            }
        }, "leghome-art");
        t.setDaemon(true);
        t.start();
    }

    /** 下载或读取本地 URI + 按目标边长降采样解码。RGB_565：封面用不到透明度，2G 机器省一半内存。 */
    private static android.graphics.Bitmap fetchArt(String url) {
        // m731：兼容 file:// 与 content:// 本地封面 URI（网易云等播放器可能只传本地 URI）。
        if (url != null && (url.startsWith("content://") || url.startsWith("file://"))) {
            java.io.InputStream in = null;
            try {
                if (url.startsWith("content://")) {
                    if (sApp == null) return null;
                    in = sApp.getContentResolver().openInputStream(android.net.Uri.parse(url));
                } else {
                    String path = android.net.Uri.parse(url).getPath();
                    if (path == null || path.length() == 0) return null;
                    java.io.File f = new java.io.File(path);
                    if (!f.exists() || !f.isFile() || f.length() > 3 * 1024 * 1024) return null;
                    in = new java.io.FileInputStream(f);
                }
                if (in == null) return null;
                byte[] data = HttpBody.readBytes(in, 3 * 1024 * 1024);
                return decodeSampledArt(data);
            } catch (Throwable t) {
                return null;
            } finally {
                if (in != null) try { in.close(); } catch (Throwable ignore) {}
            }
        }
        java.net.HttpURLConnection conn = null;
        try {
            conn = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(6000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent",
                    "Mozilla/5.0 (Linux; Android 6) carfiled-cover");
            if (conn.getResponseCode() != 200) return null;
            // m243：封面下载沿用 3MB 上限，收口到 HttpBody。超限抛 IO 异常，
            // 由本方法外层 catch 收敛为 null（与原先"超限 return null"语义一致）。
            if (HttpBody.oversized(conn, 3 * 1024 * 1024)) return null;
            byte[] data;
            try (java.io.InputStream in = conn.getInputStream()) {
                data = HttpBody.readBytes(in, 3 * 1024 * 1024);
            }
            return decodeSampledArt(data);
        } catch (Throwable t) {
            return null;
        } finally {
            if (conn != null) try {
                conn.disconnect();
            } catch (Throwable ignore) {
            }
        }
    }

    private static android.graphics.Bitmap decodeSampledArt(byte[] data) {
        if (data == null || data.length == 0) return null;
        android.graphics.BitmapFactory.Options o =
                new android.graphics.BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        android.graphics.BitmapFactory.decodeByteArray(data, 0, data.length, o);
        if (o.outWidth <= 0) return null;
        int sample = 1;
        while (o.outWidth / (sample * 2) >= ART_MAX_PX) sample *= 2;
        o.inJustDecodeBounds = false;
        o.inSampleSize = sample;
        o.inPreferredConfig = android.graphics.Bitmap.Config.RGB_565;
        return android.graphics.BitmapFactory.decodeByteArray(data, 0, data.length, o);
    }

    /**
     * 跳到指定位置（2026-11-04 加：进度条点击跳转）。
     *
     * 与 transport 同一套口径：controller 为空 / 对方不给 transport controls /
     * 下发抛异常都返回 false，调用方自己决定是否拉起来源应用。
     * seekTo 是 API 21+ 公开 API，minSdk 23 无需分支。
     */
    public static boolean seekTo(Context c, long posMs) {
        MediaController mc = sCtl;
        if (mc == null) {
            pollNow(c);
            mc = sCtl;
        }
        if (mc == null) return false;
        try {
            MediaController.TransportControls tc = mc.getTransportControls();
            if (tc == null) return false;
            // m365：seek 后 10s 忽略播放器上报的旧位置，防歌词被拽回。
            sSeekGuardUntil = System.currentTimeMillis()
                    + cn.aomcarfiled.data.LyricTimePolicy.SEEK_GUARD_MS;
            sSeekTarget = posMs;
            sFreeRun = false;
            sSamePosCount = 0;
            tc.seekTo(posMs);
            return true;
        } catch (Throwable ignore) {
            return false;
        }
    }

    public static final int PREV = 0;
    public static final int TOGGLE = 1;
    public static final int NEXT = 2;
    public static final int PLAY = 3;

    /**
     * 下发一次播放控制。
     *
     * 三种情况都要能优雅收场：没授权（sCtl 为空）、会话刚死（下发抛异常）、
     * 下发成功但状态还没回读。所以下发完立刻强制重读一次，让按钮图标当场翻面——
     * 否则用户点了暂停，图标要等下一次 2s 轮询才变成播放，看起来像没点上。
     *
     * 返回是否真的下发了：sCtl 为空 / 对方不给 transport controls / 下发抛异常
     * 都返回 false，由调用方决定降级（拉起来源应用）。这里不假装成功——
     * transport 是 fire-and-forget，"调用不抛异常"已经是能拿到的最强信号。
     */
    public static boolean transport(Context c, int action) {
        MediaController mc = sCtl;
        if (mc == null) {
            pollNow(c);
            mc = sCtl;
        }
        if (mc == null) {
            // m366：标准会话不可用，源是酷我 legacy 时发私有广播兜底。
            return sendKuwoFallback(c, action);
        }
        boolean sent;
        try {
            MediaController.TransportControls tc = mc.getTransportControls();
            if (tc == null) return false;
            switch (action) {
                case PREV:
                    tc.skipToPrevious();
                    sent = true;
                    break;
                case NEXT:
                    tc.skipToNext();
                    sent = true;
                    break;
                case PLAY:
                    tc.play();
                    sent = true;
                    break;
                default: {
                    PlaybackState ps = mc.getPlaybackState();
                    boolean playing = ps != null && ps.getState() == PlaybackState.STATE_PLAYING;
                    if (playing) tc.pause();
                    else tc.play();
                    sent = true;
                }
            }
        } catch (Throwable ignore) {
            // 会话已经死了：下一轮轮询会重新枚举，这里不能把异常抛到点击回调上
            sent = false;
        }
        if (!sent && sendKuwoFallback(c, action)) sent = true;
        android.util.Log.i("leghome.MediaBridge", "transport action=" + action
                + " pkg=" + S.pkg + " sent=" + sent);
        sLastPoll = 0;
        pollNow(c);
        return sent;
    }

    /**
     * m366：酷我 legacy 私有广播兜底。只在标准通道失败 + 当前源是酷我旧包时发，
     * 绝不无条件群发——参考件踩过「后台酷我被顶到前台、吞掉别家歌词」的坑。
     */
    private static boolean sendKuwoFallback(Context c, int action) {
        String pkg = S.pkg;
        if (pkg == null || !cn.aomcarfiled.data.KuwoProtocol.isLegacyKuwo(pkg)) return false;
        int cmd = action == PREV ? cn.aomcarfiled.data.KuwoProtocol.CMD_PREV
                : action == NEXT ? cn.aomcarfiled.data.KuwoProtocol.CMD_NEXT
                : cn.aomcarfiled.data.KuwoProtocol.CMD_PLAY_PAUSE;
        try {
            return cn.aomcarfiled.svc.KuwoDirect.sendControl(c, cmd, S.playing);
        } catch (Throwable ignore) {
            return false;
        }
    }

    /**
     * 离开首页时由 HomeActivity.onPause 调用：丢掉 controller 引用。
     * 只释放"能发指令的对象"，State（歌名/封面/歌词）保留——回桌面后下一轮
     * 轮询会重新枚举，transport() 里也有 sCtl 为空先补一轮轮询的自愈，
     * 按钮不需要为此做任何事。日志一条供验收"退出桌面已释放"用。
     */
    public static void release() {
        if (sCtl != null) {
            sCtl = null;
            android.util.Log.i("leghome.MediaBridge", "release");
        }
    }

    /**
     * m120：点了播放键、应用刚拉起 —— 会话一出现就补一次 play（见 sPlayAt）。
     */
    public static void requestPlayWhenReady() {
        sPlayAt = SystemClock.elapsedRealtime() + PLAY_WAIT_MS;
    }

    /** 待办窗口是否还开着（自检与排查用）。 */
    public static boolean awaitingPlay() {
        return sPlayAt != 0 && SystemClock.elapsedRealtime() <= sPlayAt;
    }

    public static void clearPendingPlay() {
        sPlayAt = 0L;
    }

    /**
     * m111：设置里改了「音乐卡片关联」后调用 —— 立刻重挑一次。
     *
     * 不清 sLastPoll 要等下一次 2s 轮询；不清 S.pkg 的话源锁定还会把旧包顶在
     * 前面（刚切到新关联时旧包仍在播，画面会继续显示旧包，看起来像没生效）。
     */
    public static void rebind(Context c) {
        sLastPoll = 0L;
        S.pkg = "";
        pollNow(c.getApplicationContext());
    }

    /**
     * m120：记住最近一次拿到会话的音乐包，供「未在播放」时点播放键决定打开谁。
     *
     * 只在变化时写：轮询 2s 一次，不判等就是每轮一次 apply()。
     */
    private static void rememberLast(Context app, String pkg) {
        if (pkg == null || pkg.length() == 0) return;
        if (pkg.equals(Prefs.lastMusicPackage(app))) return;
        Prefs.setLastMusicPackage(app, pkg);
    }

    /**
     * m120：兑现「点了播放键、应用刚拉起」的待办。
     *
     * 三种收场：应用自己已经开播（或正在缓冲）→ 撤销待办；还没播 → 补一条 play
     * 并乐观返回 true（图标当场翻面，下一轮轮询按真实状态校正）；窗口过期 → 撤销。
     */
    private static boolean honorPendingPlay(MediaController mc, PlaybackState ps, boolean playing) {
        if (sPlayAt == 0) return playing;
        if (SystemClock.elapsedRealtime() > sPlayAt) {
            sPlayAt = 0;
            return playing;
        }
        if (playing || ps.getState() == PlaybackState.STATE_BUFFERING) {
            sPlayAt = 0;
            return playing;
        }
        sPlayAt = 0;
        try {
            MediaController.TransportControls tc = mc.getTransportControls();
            if (tc == null) return playing;
            tc.play();
            return true;
        } catch (Throwable ignore) {
            return playing;
        }
    }

    /** 关联包是否还装着：卸载后不能把「关联」解释成「永久未在播放」。 */
    private static boolean installed(Context c, String pkg) {
        if (pkg == null || pkg.length() == 0) return false;
        try {
            c.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean hasNotificationAccess(Context c) {
        try {
            String flat = Settings.Secure.getString(c.getContentResolver(),
                    "enabled_notification_listeners");
            if (TextUtils.isEmpty(flat)) return false;
            String mine = new ComponentName(c, LyricNotificationListener.class).flattenToString();
            String mine2 = new ComponentName(c, LyricNotificationListener.class).flattenToShortString();
            return flat.contains(mine) || flat.contains(mine2);
        } catch (Throwable t) {
            return false;
        }
    }

    private static String nn(String s) {
        return s == null ? "" : s;
    }
}
