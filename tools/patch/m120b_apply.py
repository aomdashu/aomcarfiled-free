# -*- coding: utf-8 -*-
"""m120b：点播放键拉起应用后，会话一出现就自动补一次 play。

实测（09:15）：修好兜底启动后，点播放键能把网易云拉起来，但它 launch 后是
STATE_STOPPED（state=1），卡片变成「有歌名 + 播放三角」—— 用户还是得再点一次
才真的响。「点播放」的意图很明确，所以：拉起应用时记一个 6s 的待办窗口，
窗口内第一次拿到会话且没在播就补一条 play；应用自己已经在播则直接撤销。
"""
import io
import os

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
J = os.path.join(ROOT, "app", "src", "main", "java", "cn", "wayecai", "leghome")
MB = os.path.join(J, "data", "MediaBridge.java")
MW = os.path.join(J, "widget", "MediaWidget.java")

report = []


def load(p):
    with io.open(p, "r", encoding="utf-8", newline="") as f:
        return f.read()


def save(p, s):
    with io.open(p, "w", encoding="utf-8", newline="") as f:
        f.write(s)


def crlf(s):
    return s.replace("\r\n", "\n").replace("\n", "\r\n")


def sub(s, old, new, tag, probe=None):
    o, n = crlf(old), crlf(new)
    if probe is not None:
        if probe in s:
            report.append((tag, "SKIP(已改)"))
            return s
        if o not in s:
            report.append((tag, "MISS(锚点不存在)"))
            return s
        return s.replace(o, n, 1)
    if o not in s:
        report.append((tag, "SKIP(已替换)" if n in s else "MISS(锚点不存在)"))
        return s
    return s.replace(o, n, 1)


b = load(MB)

# 1) 字段
b = sub(
    b,
    """    private static MediaController sCtl;
""",
    """    private static MediaController sCtl;

    /**
     * 「点了播放键、应用刚被拉起」的待办窗口（elapsedRealtime 截止时刻，0 = 无）。
     *
     * 车机音乐应用 launch 后多数是 STOPPED（实测网易云车机版 state=1），只把应用
     * 拉到前台并不解决「点了不响」。窗口内第一次拿到会话且没在播时补一条 play；
     * 6s 还等不到会话就作废 —— 不能让它在以后莫名其妙去播别的应用。
     */
    private static long sPlayAt;
    private static final long PLAY_WAIT_MS = 6000L;
""",
    "MB 待办字段",
    probe="PLAY_WAIT_MS",
)

# 2) 公开 API
b = sub(
    b,
    """    /**
     * m111：设置里改了「音乐卡片关联」后调用 —— 立刻重挑一次。""",
    """    /**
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
     * m111：设置里改了「音乐卡片关联」后调用 —— 立刻重挑一次。""",
    "MB 待办 API",
    probe="requestPlayWhenReady",
)

# 3) 轮询里兑现
b = sub(
    b,
    """                    PlaybackState ps = best.getPlaybackState();
                    if (ps != null) {
                        next.playing = ps.getState() == PlaybackState.STATE_PLAYING;
                        next.position = ps.getPosition();
""",
    """                    PlaybackState ps = best.getPlaybackState();
                    if (ps != null) {
                        next.playing = ps.getState() == PlaybackState.STATE_PLAYING;
                        next.position = ps.getPosition();
                        next.playing = honorPendingPlay(best, ps, next.playing);
""",
    "MB 兑现待办",
    probe="honorPendingPlay(",
)

# 4) 兑现函数
b = sub(
    b,
    """    /** 关联包是否还装着：卸载后不能把「关联」解释成「永久未在播放」。 */""",
    """    /**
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

    /** 关联包是否还装着：卸载后不能把「关联」解释成「永久未在播放」。 */""",
    "MB honorPendingPlay 定义",
    probe="private static boolean honorPendingPlay",
)
save(MB, b)

# 5) 拉起成功后登记待办
w = load(MW)
w = sub(
    w,
    """        if (at == cn.wayecai.leghome.data.MusicLaunchPolicy.LAST) {
            if (launchApp(context, last)) return true;
        } else {
            String pkg = cn.wayecai.leghome.data.MusicLaunchPolicy.packageAt(at);
            if (pkg.length() > 0 && launchApp(context, pkg)) return true;
        }
""",
    """        if (at == cn.wayecai.leghome.data.MusicLaunchPolicy.LAST) {
            if (launchApp(context, last)) {
                MediaBridge.requestPlayWhenReady();
                return true;
            }
        } else {
            String pkg = cn.wayecai.leghome.data.MusicLaunchPolicy.packageAt(at);
            if (pkg.length() > 0 && launchApp(context, pkg)) {
                MediaBridge.requestPlayWhenReady();
                return true;
            }
        }
""",
    "MW 拉起后登记待办",
    probe="requestPlayWhenReady()",
)
save(MW, w)

for tag, st in report:
    print("%-26s %s" % (tag, st))
