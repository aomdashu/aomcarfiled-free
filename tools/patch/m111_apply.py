# -*- coding: utf-8 -*-
"""m111：音乐卡关联真正参与会话挑选 + 粒子特效总开关。

红线：只做「原文 + 新增」式精确替换；每处替换前先判「新内容是否已存在」，
重复执行必须 0 applied。各文件行尾按原样保留（CRLF / LF 混用是既有现状）。
"""
import io
import os
import sys

P = r"C:/Users/AOMMASTER/Downloads/哈佛h6远峰车机/legacy_home"
J = P + "/app/src/main/java/cn/wayecai/leghome"

applied = 0
skipped = 0


def read(p):
    return io.open(p, "rb").read().decode("utf-8")


def write(p, s):
    b = io.open(p, "rb").read()
    nl = b"\r\n" if b.count(b"\r\n") > b.count(b"\n") - b.count(b"\r\n") else b"\n"
    bom = b"\xef\xbb\xbf" if b[:3] == b"\xef\xbb\xbf" else b""
    io.open(p, "wb").write(bom + s.replace("\r\n", "\n").replace("\n", nl.decode()).encode("utf-8"))


def patch(path, old, new, label):
    """按 LF 归一比较与替换，写回时还原该文件原本的行尾（CRLF / LF 混用是现状）。"""
    global applied, skipped
    b = io.open(path, "rb").read()
    crlf = b.count(b"\r\n")
    bare = b.count(b"\n") - crlf
    nl = b"\r\n" if crlf > bare else b"\n"
    bom = b"\xef\xbb\xbf" if b[:3] == b"\xef\xbb\xbf" else b""
    s = (b[3:] if bom else b).decode("utf-8").replace("\r\n", "\n")
    if new in s:
        skipped += 1
        print("  SKIP  ", label)
        return
    if old not in s:
        raise SystemExit("ANCHOR MISSING: " + label + "\n---\n" + old[:400])
    s = s.replace(old, new, 1)
    io.open(path, "wb").write(bom + s.replace("\n", nl.decode()).encode("utf-8"))
    applied += 1
    print("  applied", label)


def create(path, text, label):
    global applied, skipped
    if os.path.exists(path):
        cur = io.open(path, "rb").read().decode("utf-8").replace("\r\n", "\n")
        if cur == text:
            skipped += 1
            print("  SKIP  ", label)
            return
    io.open(path, "wb").write(text.replace("\n", "\r\n").encode("utf-8"))
    applied += 1
    print("  created", label)


print("== m111 apply ==")

# ---------------------------------------------------------------- 1. 纯策略类
SRC = '''package cn.wayecai.leghome.data;

/**
 * m111：音乐卡「关联应用」与会话挑选的判据（纯 Java，可离线断言）。
 *
 * 用户报的问题：设置里把音乐卡关联成酷我，桌面卡却仍在显示/控制网易云。
 * 根因是关联值此前只用于「点卡片打开哪个 App」，MediaBridge 挑会话时
 * 只看「源锁定 → 正在播放优先 → 枚举序最后一个」，关联从未参与。
 *
 * 这里把口径定死成三条，运行期零分配：
 *   1) 关联有效且该应用有会话 —— 只认它，哪怕它在暂停、别家正在播；
 *   2) 关联有效但当前没有会话 —— 不回落（卡片显示「未在播放」，点卡片去拉起它）；
 *   3) 没关联 / 关联的应用已卸载 —— 走自动挑选，保持桌面原来的行为。
 *
 * 第 3 条为什么把「已卸载」也算进来：否则用户卸掉那个播放器之后，卡片会
 * 永远停在「未在播放」，且没有任何提示能让他意识到是关联在挡路。
 */
public final class MediaSourcePolicy {

    /** 自动挑选：正在播的优先，都不播时取枚举序最后一个（与历史口径一致）。 */
    public static final int AUTO = -1;
    /** 已关联、应用也装着，但当前没有活跃会话：不回落。 */
    public static final int NO_SESSION = -2;

    private MediaSourcePolicy() {}

    /** 关联值归一：两侧空白不算有效关联（设置页可能回传带空格的包名）。 */
    public static String normalize(String bound) {
        return bound == null ? "" : bound.trim();
    }

    /**
     * 按关联挑会话下标。
     *
     * @param bound     设置里保存的关联包名
     * @param pkgs      当前枚举到的会话包名
     * @param installed 关联包是否仍安装
     * @return &gt;=0 命中下标；{@link #NO_SESSION} 不回落；{@link #AUTO} 按未关联处理
     */
    public static int boundIndex(String bound, String[] pkgs, boolean installed) {
        String b = normalize(bound);
        if (b.length() == 0 || !installed) return AUTO;
        if (pkgs != null) {
            // 包名唯一，倒序遍历只是让「同一包多个会话」时取最后注册的那个
            for (int i = pkgs.length - 1; i >= 0; i--) {
                if (b.equals(pkgs[i])) return i;
            }
        }
        return NO_SESSION;
    }

    /**
     * 自动挑选：有正在播的取其中最后一个，否则取最后一个。
     * 与迁移前的 pick() 逐行等价，抽出来只是为了能离线断言。
     */
    public static int autoIndex(boolean[] playing) {
        if (playing == null || playing.length == 0) return -1;
        int best = -1;
        for (int i = 0; i < playing.length; i++) {
            if (best == -1 || playing[i]) best = i;
        }
        return best;
    }

    /** 是否应该把「未在播放」解释成「关联的应用没启动」，而不是「真的没有会话」。 */
    public static boolean waitingForBound(int boundResult) {
        return boundResult == NO_SESSION;
    }
}
'''
create(J + "/data/MediaSourcePolicy.java", SRC, "data/MediaSourcePolicy.java")

# ---------------------------------------------------------------- 2. MediaBridge
MB = J + "/data/MediaBridge.java"

patch(
    MB,
    '''                        String locked = S.pkg;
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
                        if (best == null) best = pick(all);''',
    '''                        /*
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
                        }''',
    "MediaBridge 关联优先挑选",
)

patch(
    MB,
    '''    /** 无锁定时的会话挑选：正播的优先，都不播时取枚举序最后一个（历史口径）。 */
    private static MediaController pick(List<MediaController> all) {
        MediaController best = null;
        for (MediaController mc : all) {
            PlaybackState ps = mc.getPlaybackState();
            boolean playing = ps != null && ps.getState() == PlaybackState.STATE_PLAYING;
            if (best == null || playing) best = mc;
        }
        return best;
    }''',
    '''    /**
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

    /** 关联包是否还装着：卸载后不能把「关联」解释成「永久未在播放」。 */
    private static boolean installed(Context c, String pkg) {
        if (pkg == null || pkg.length() == 0) return false;
        try {
            c.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }''',
    "MediaBridge rebind + installed",
)

# ---------------------------------------------------------------- 3. Prefs
patch(
    J + "/data/Prefs.java",
    '''    public static String musicPackage(Context c) { return sp(c).getString("music_package", ""); }
    public static void setMusicPackage(Context c, String pkg) {
        sp(c).edit().putString("music_package", pkg == null ? "" : pkg.trim()).apply();
    }''',
    '''    public static String musicPackage(Context c) { return sp(c).getString("music_package", ""); }
    public static void setMusicPackage(Context c, String pkg) {
        sp(c).edit().putString("music_package", pkg == null ? "" : pkg.trim()).apply();
    }

    /**
     * m111：音乐卡播放特效（卡内漂飞粒子）总开关。
     *
     * 默认开 —— 老用户升上来行为不变；关掉后 MusicFxView 不排帧、不绘制，
     * 连 View 都是 GONE，等于完全不存在。
     */
    public static boolean mediaFxEnabled(Context c) { return sp(c).getBoolean("media_fx", true); }
    public static void setMediaFxEnabled(Context c, boolean on) {
        sp(c).edit().putBoolean("media_fx", on).apply();
    }''',
    "Prefs.mediaFxEnabled",
)

# ---------------------------------------------------------------- 4. MusicFxView
patch(
    J + "/widget/MusicFxView.java",
    '''import cn.wayecai.leghome.data.MediaBridge;
import cn.wayecai.leghome.data.MusicFxPolicy;''',
    '''import cn.wayecai.leghome.data.MediaBridge;
import cn.wayecai.leghome.data.MusicFxPolicy;
import cn.wayecai.leghome.data.Prefs;''',
    "MusicFxView import Prefs",
)

patch(
    J + "/widget/MusicFxView.java",
    '''    private void apply(boolean on) {
        if (playing == on) return;
        playing = on;''',
    '''    /**
     * m111：设置里的「播放特效」总开关在这里兜底。
     *
     * 不只靠 MediaCard 设 GONE —— apply() 会在 attach / 焦点 / 可见性多种时机被调用，
     * 每次都乘上开关，才不会出现「卡片隐藏了但 tick 还在排」的窗口。
     */
    private void apply(boolean on) {
        boolean want = on && Prefs.mediaFxEnabled(getContext());
        if (playing == want) return;
        playing = want;''',
    "MusicFxView apply 乘开关",
)

patch(
    J + "/widget/MusicFxView.java",
    '''    private void stop() {
        playing = false;
        removeCallbacks(tick);
        invalidate();
    }''',
    '''    private void stop() {
        playing = false;
        removeCallbacks(tick);
        invalidate();
    }

    /** m111：设置里改了总开关后调用，不必重建卡片，立即停/启。 */
    public void refreshEnabled() {
        apply(MediaBridge.state().playing);
    }''',
    "MusicFxView refreshEnabled",
)

# ---------------------------------------------------------------- 5. MediaCard
MC = J + "/card/MediaCard.java"

patch(
    MC,
    '''import cn.wayecai.leghome.ui.Ui;''',
    '''import cn.wayecai.leghome.data.Prefs;
import cn.wayecai.leghome.ui.Ui;''',
    "MediaCard import Prefs",
)

patch(
    MC,
    '''        if (fx != null) fx.setVisibility(segments == 0
                ? android.view.View.GONE : android.view.View.VISIBLE);''',
    '''        // m111：设置里的总开关优先于分段 —— 关掉后 View 直接 GONE，零绘制零排帧。
        if (fx != null) {
            boolean show = Prefs.mediaFxEnabled(c) && segments != 0;
            fx.setVisibility(show ? android.view.View.VISIBLE : android.view.View.GONE);
            fx.refreshEnabled();
        }''',
    "MediaCard 开关控制可见性",
)

patch(
    MC,
    '''    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {''',
    '''    /**
     * m111：从设置页改完「播放特效」回到桌面时卡片尺寸没变，applySegments 不会重跑，
     * 这里补一次让开关立即生效（setVisibility 同值直接 return，成本可忽略）。
     */
    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == android.view.View.VISIBLE) {
            removeCallbacks(resize);
            post(resize);
        }
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {''',
    "MediaCard 回到桌面刷新开关",
)

# ---------------------------------------------------------------- 6. Pages
PG = J + "/settings/Pages.java"

patch(
    PG,
    '''import cn.wayecai.leghome.data.Cities;
import cn.wayecai.leghome.data.Prefs;''',
    '''import cn.wayecai.leghome.data.Cities;
import cn.wayecai.leghome.data.MediaBridge;
import cn.wayecai.leghome.data.Prefs;''',
    "Pages import MediaBridge",
)

patch(
    PG,
    '''                        if (music) Prefs.setMusicPackage(a, "");
                        else Prefs.setMapPackage(a, "");
                        rebuild.run();''',
    '''                        if (music) {
                            Prefs.setMusicPackage(a, "");
                            // m111：解除关联要立刻回到自动挑选，否则源锁定还停在旧包
                            MediaBridge.rebind(a);
                        } else {
                            Prefs.setMapPackage(a, "");
                        }
                        rebuild.run();''',
    "Pages 取消关联后 rebind",
)

patch(
    PG,
    '''        if (req == SettingsActivity.REQ_MUSIC_APP) Prefs.setMusicPackage(a, pkg);
        else if (req == SettingsActivity.REQ_MAP_APP) Prefs.setMapPackage(a, pkg);''',
    '''        if (req == SettingsActivity.REQ_MUSIC_APP) {
            Prefs.setMusicPackage(a, pkg);
            // m111：关联改了要立刻按新来源重挑会话，不能等下一次 2s 轮询
            MediaBridge.rebind(a);
        } else if (req == SettingsActivity.REQ_MAP_APP) {
            Prefs.setMapPackage(a, pkg);
        }''',
    "Pages 关联回传后 rebind",
)

patch(
    PG,
    '''public static void populateLyricSettings(SettingsActivity a, LinearLayout list, Runnable rebuild) {''',
    '''public static void populateLyricSettings(SettingsActivity a, LinearLayout list, Runnable rebuild) {
        // m111：播放特效总开关。放「音乐设置」首组，和歌词分开 —— 它是音乐卡
        // 的装饰开关，不属于歌词排版。
        View rFx = a.switchRow("播放特效（卡内粒子）",
                "音乐卡正在播放时，卡片内部飘飞的光点；关闭后不绘制、不排帧",
                Prefs.mediaFxEnabled(a), true, v -> {
                    Prefs.setMediaFxEnabled(a, !Prefs.mediaFxEnabled(a));
                    rebuild.run();
                });
        cn.wayecai.leghome.ui.SettingsGroup.group(list, "播放特效", rFx);''',
    "Pages 播放特效开关行",
)

# ---------------------------------------------------------------- 7. 版本号
patch(
    P + "/app/build.gradle",
    "versionCode 102",
    "versionCode 103",
    "build.gradle versionCode",
)
patch(
    P + "/app/build.gradle",
    'versionName "0.4.0-m110"',
    'versionName "0.4.0-m111"',
    "build.gradle versionName",
)

print("\napplied = %d, skipped = %d" % (applied, skipped))
if applied == 0:
    print("(幂等：重复执行没有产生任何写入)")
sys.exit(0)
