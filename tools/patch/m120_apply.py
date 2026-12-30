# -*- coding: utf-8 -*-
"""m120：修「音乐卡片点击播放没有反应，图标也无变化」。

实测根因（模拟器，09:05）：卡片显示「未在播放」，点播放键确实进到了
MediaControls.ACTION_UP，但
  ① MediaBridge.transport() 没有 controller（这台机当时没有任何活跃会话）→ false；
  ② 兜底只看 Prefs.musicPackage，未关联（`music_package` 为空）→ 直接 false；
  ③ MediaWidget 里那条 `com.android.music` 兜底 —— 车机上基本没有这个包。
三步全空 = 点了等于没点；没有会话可挑，图标自然也不会翻面。

改法：
  ① 新增纯函数 `data/MusicLaunchPolicy`（关联 → 上次播放来源 → 已知车机音乐名单）；
  ② `Prefs` 加 `last_music_package`，`MediaBridge` 在拿到会话时记一次（变化才写）；
  ③ `MediaWidget.launchMusic()` 统一兜底：关联优先，其次上次来源，再次已知名单，
     都没有就 Toast —— 静默无反馈是最差的结果；
  ④ `MediaControls` 与卡片点击都走它。
"""
import io
import os

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
J = os.path.join(ROOT, "app", "src", "main", "java", "cn", "wayecai", "leghome")
PR = os.path.join(J, "data", "Prefs.java")
MB = os.path.join(J, "data", "MediaBridge.java")
MW = os.path.join(J, "widget", "MediaWidget.java")
MC = os.path.join(J, "widget", "MediaControls.java")
GR = os.path.join(ROOT, "app", "build.gradle")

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


# ---------------------------------------------------------------------- Prefs
p = load(PR)
p = sub(
    p,
    """    public static void setMusicPackage(Context c, String pkg) {
        sp(c).edit().putString("music_package", pkg == null ? "" : pkg.trim()).apply();
    }
""",
    """    public static void setMusicPackage(Context c, String pkg) {
        sp(c).edit().putString("music_package", pkg == null ? "" : pkg.trim()).apply();
    }

    /**
     * m120：「未在播放」时点播放键优先打开谁 —— 最近一次真正拿到会话的音乐包。
     *
     * 只在包名变化时写（见 MediaBridge.rememberLast），不跟着 2s 轮询刷盘。
     */
    public static String lastMusicPackage(Context c) {
        return sp(c).getString("last_music_package", "");
    }

    public static void setLastMusicPackage(Context c, String pkg) {
        sp(c).edit().putString("last_music_package", pkg == null ? "" : pkg.trim()).apply();
    }
""",
    "Prefs last_music_package",
    probe="last_music_package",
)
save(PR, p)

# --------------------------------------------------------------- MediaBridge
b = load(MB)
b = sub(
    b,
    """                    next.available = true;
                    next.pkg = best.getPackageName();
""",
    """                    next.available = true;
                    next.pkg = best.getPackageName();
                    rememberLast(app, next.pkg);
""",
    "MB 记上次来源",
    probe="rememberLast(app,",
)

b = sub(
    b,
    """    /** 关联包是否还装着：卸载后不能把「关联」解释成「永久未在播放」。 */""",
    """    /**
     * m120：记住最近一次拿到会话的音乐包，供「未在播放」时点播放键决定打开谁。
     *
     * 只在变化时写：轮询 2s 一次，不判等就是每轮一次 apply()。
     */
    private static void rememberLast(Context app, String pkg) {
        if (pkg == null || pkg.length() == 0) return;
        if (pkg.equals(Prefs.lastMusicPackage(app))) return;
        Prefs.setLastMusicPackage(app, pkg);
    }

    /** 关联包是否还装着：卸载后不能把「关联」解释成「永久未在播放」。 */""",
    "MB rememberLast 定义",
    probe="private static void rememberLast",
)
save(MB, b)

# --------------------------------------------------------------- MediaWidget
w = load(MW)
w = sub(
    w,
    """    private void onClicked() {
        if (launchAssociatedMusic(getContext())) return;
        MediaBridge.State st = MediaBridge.state();
        if (!st.permitted) {
            try {
                Intent i = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                getContext().startActivity(i);
            } catch (Throwable ignore) {
            }
        } else if (!st.available) {
            cn.wayecai.leghome.data.AppRepository.launchPackage(getContext(), "com.android.music");
        }
    }
""",
    """    /**
     * 点卡片（封面区）：没授权又没设关联时先去开权限，否则开哪个播放器都读不到会话；
     * 其余情况一律交给 {@link #launchMusic(Context)} 决定打开谁。
     */
    private void onClicked() {
        Context c = getContext();
        MediaBridge.State st = MediaBridge.state();
        if (!st.permitted && Prefs.musicPackage(c).length() == 0) {
            try {
                Intent i = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                c.startActivity(i);
            } catch (Throwable ignore) {
            }
            return;
        }
        launchMusic(c);
    }

    /**
     * m120：卡片处于「未在播放」时，点播放键到底该发生什么。
     *
     * 以前只有一条路 —— 关联包；没设关联就什么都不做（原来那条
     * `com.android.music` 兜底在车机上通常没有这个包），用户看到的就是
     * 「点了没反应、图标也不变」。现在按 关联 → 上次播放来源 → 已知车机音乐
     * 三级兜底；一个都没有时给一句 Toast，因为「静默无反馈」本身就是最差的结果。
     *
     * @return 是否已经打开某个应用（Toast 分支返回 false）
     */
    public static boolean launchMusic(Context context) {
        if (Prefs.musicPackage(context).length() > 0) return launchAssociatedMusic(context);
        String last = Prefs.lastMusicPackage(context);
        boolean lastOk = last.length() > 0 && launchable(context, last);
        boolean[] known = new boolean[cn.wayecai.leghome.data.MusicLaunchPolicy.KNOWN.length];
        for (int i = 0; i < known.length; i++) {
            known[i] = launchable(context, cn.wayecai.leghome.data.MusicLaunchPolicy.KNOWN[i]);
        }
        int at = cn.wayecai.leghome.data.MusicLaunchPolicy.choose(lastOk, known);
        if (at == cn.wayecai.leghome.data.MusicLaunchPolicy.LAST) {
            if (launchApp(context, last)) return true;
        } else {
            String pkg = cn.wayecai.leghome.data.MusicLaunchPolicy.packageAt(at);
            if (pkg.length() > 0 && launchApp(context, pkg)) return true;
        }
        Toast.makeText(context, "没找到可用的音乐应用，请到组件设置里关联一个",
                Toast.LENGTH_SHORT).show();
        return false;
    }

    /** 有启动入口才算可用：装了但被停用的应用 getLaunchIntentForPackage 返回 null。 */
    private static boolean launchable(Context c, String pkg) {
        try {
            return c.getPackageManager().getLaunchIntentForPackage(pkg) != null;
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean launchApp(Context c, String pkg) {
        try {
            Intent intent = c.getPackageManager().getLaunchIntentForPackage(pkg);
            if (intent == null) return false;
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            c.startActivity(intent);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
""",
    "MW onClicked+launchMusic",
    probe="public static boolean launchMusic(",
)
save(MW, w)

# ------------------------------------------------------------- MediaControls
m = load(MC)
m = sub(
    m,
    """                    if (!MediaBridge.transport(getContext(), action)) {
                        if (MediaWidget.launchAssociatedMusic(getContext())) return true;
                        MediaBridge.State st = MediaBridge.state();
                        if (st.available && st.pkg.length() > 0) {
                            AppRepository.launchPackage(getContext(), st.pkg);
                        }
                    }
""",
    """                    if (!MediaBridge.transport(getContext(), action)) {
                        MediaBridge.State st = MediaBridge.state();
                        /*
                         * m120：有会话却下发失败（对方不给 transport controls）时，
                         * 直接把来源应用拉到前台；真·没有会话才走 launchMusic 的
                         * 「关联 → 上次来源 → 已知名单」三级兜底。
                         */
                        if (!(st.available && st.pkg.length() > 0
                                && AppRepository.launchPackage(getContext(), st.pkg))) {
                            MediaWidget.launchMusic(getContext());
                        }
                    }
""",
    "MC 兜底改 launchMusic",
    probe="MediaWidget.launchMusic(getContext());",
)
save(MC, m)

# --------------------------------------------------------------------- 版本
g = load(GR)
g = sub(g, "        versionCode 111\n", "        versionCode 112\n", "gradle code")
g = sub(g, '        versionName "0.4.0-m119"\n', '        versionName "0.4.0-m120"\n',
         "gradle name")
save(GR, g)

for tag, st in report:
    print("%-26s %s" % (tag, st))
