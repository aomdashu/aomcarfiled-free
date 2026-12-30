# -*- coding: utf-8 -*-
"""m126：负一屏音乐组件与桌面音乐卡共用同一条播放下发兜底链。"""
import io


def load(p):
    return io.open(p, encoding="utf-8", newline="").read()


def save(p, s):
    io.open(p, "w", encoding="utf-8", newline="").write(s)


def crlf(x):
    return x.replace("\r\n", "\n").replace("\n", "\r\n")


report = []

# 1) MediaWidget：共享 dispatcher，三处入口统一调用
p = "app/src/main/java/cn/wayecai/leghome/widget/MediaWidget.java"
s = load(p)
if "transportOrLaunch" in s:
    report.append((p, "skip"))
else:
    a = crlf('''import cn.wayecai.leghome.data.MediaBridge;
''')
    assert s.count(a) == 1, ("mediawidget import", s.count(a))
    s = s.replace(a, crlf('''import cn.wayecai.leghome.data.AppRepository;
import cn.wayecai.leghome.data.MediaBridge;
'''), 1)

    anchor = crlf('''    /** 有启动入口才算可用：装了但被停用的应用 getLaunchIntentForPackage 返回 null。 */
    private static boolean launchable(Context c, String pkg) {
''')
    add = crlf('''    /**
     * m126：一次播放控制下发的统一入口。桌面音乐卡（MediaControls）与负一屏
     * 音乐组件（GardenMusicCard / GardenView 歌词轻点）都走这里，两处行为同步 ——
     * 不再各自复制一份兜底逻辑而慢慢漂移。
     *
     * ① transport 下发成功就结束；
     * ② 有会话却下发失败 → 拉来源应用到前台；
     * ③ 真没会话 → {@link #launchMusic(Context)} 的关联/上次来源/白名单三级兜底，
     *    其中登记了 6s 待办窗口，应用起来后自动补一条 play。
     *
     * @return 是否真的做了事（下发成功或成功拉起应用）
     */
    public static boolean transportOrLaunch(Context context, int action) {
        boolean sent = MediaBridge.transport(context, action);
        MediaBridge.State st = MediaBridge.state();
        int what = cn.wayecai.leghome.data.MediaTransportPolicy.fallback(
                sent, st.available, st.pkg);
        if (what == cn.wayecai.leghome.data.MediaTransportPolicy.HANDLED) return true;
        if (what == cn.wayecai.leghome.data.MediaTransportPolicy.LAUNCH_SOURCE) {
            return AppRepository.launchPackage(context, st.pkg);
        }
        return launchMusic(context);
    }

''')
    assert s.count(anchor) == 1, ("mediawidget anchor", s.count(anchor))
    s = s.replace(anchor, add + anchor, 1)
    save(p, s)
    report.append((p, "+transportOrLaunch"))

# 2) MediaControls：删掉本地兜底副本，改走共享 dispatcher
p = "app/src/main/java/cn/wayecai/leghome/widget/MediaControls.java"
s = load(p)
if "transportOrLaunch(getContext(), action)" in s:
    report.append((p, "skip"))
else:
    old = crlf('''                    /*
                     * 源锁定派发：下发失败（来源不给 transport controls / 会话刚死）
                     * 控制指令始终发给锁定会话；只有下发失败才考虑打开应用。
                     * 显式关联优先用于这个启动兜底，未关联时保持原来源启动规则。
                     */
                    if (!MediaBridge.transport(getContext(), action)) {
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
''')
    new = crlf('''                    /*
                     * m126：与负一屏音乐组件共用同一条下发兜底链（见
                     * MediaWidget.transportOrLaunch）—— 两处读同一份 MediaBridge
                     * 状态、走同一套「下发 → 拉来源 → 三级兜底」，不再各写一份。
                     */
                    MediaWidget.transportOrLaunch(getContext(), action);
''')
    assert s.count(old) == 1, ("controls old", s.count(old))
    s = s.replace(old, new, 1)
    imp = crlf('''import cn.wayecai.leghome.data.AppRepository;
''')
    if s.count(imp) == 1:
        s = s.replace(imp, "", 1)
    save(p, s)
    report.append((p, "共用 dispatcher"))

# 3) GardenMusicCard：三键与封面都接入同一条链
p = "app/src/main/java/cn/wayecai/leghome/garden/GardenMusicCard.java"
s = load(p)
if "transportOrLaunch(c, action)" in s:
    report.append((p, "skip"))
else:
    old = crlf('''        if (action == ACT_COVER) {
            if (MediaWidget.launchAssociatedMusic(c)) return;
            MediaBridge.State st = MediaBridge.state();
            if (st.pkg.length() > 0) AppRepository.launchPackage(c, st.pkg);
            return;
        }
        MediaBridge.transport(c, action);
''')
    new = crlf('''        if (action == ACT_COVER) {
            // m126：与桌面音乐卡封面同一条链（关联 → 上次来源 → 已知名单），
            // 没设关联且没会话时也不再静默无事发生。
            MediaWidget.launchMusic(c);
            return;
        }
        // m126：与桌面 MediaControls 共用下发兜底，两卡状态与行为同步。
        MediaWidget.transportOrLaunch(c, action);
''')
    assert s.count(old) == 1, ("garden card old", s.count(old))
    s = s.replace(old, new, 1)
    imp = crlf('''import cn.wayecai.leghome.data.AppRepository;
''')
    if s.count(imp) == 1:
        s = s.replace(imp, "", 1)
    save(p, s)
    report.append((p, "三键+封面接共享链"))

# 4) GardenView：歌词区轻点暂停也走同一条链
p = "app/src/main/java/cn/wayecai/leghome/garden/GardenView.java"
s = load(p)
old = crlf('''                        MediaBridge.transport(getContext(), MediaBridge.TOGGLE);
''')
new = crlf('''                        // m126：与桌面音乐卡、负一屏底侧卡共用下发兜底
                        cn.wayecai.leghome.widget.MediaWidget.transportOrLaunch(
                                getContext(), MediaBridge.TOGGLE);
''')
if new in s:
    report.append((p, "skip"))
else:
    assert s.count(old) == 1, ("garden view old", s.count(old))
    s = s.replace(old, new, 1)
    save(p, s)
    report.append((p, "歌词轻点接共享链"))

# 5) 自检 +1
p = "app/src/main/java/cn/wayecai/leghome/SelfCheckActivity.java"
s = load(p)
probe = "负一屏与音乐卡共用下发兜底"
if probe in s:
    report.append((p, "skip"))
else:
    anchor = crlf('''        ok("拉起应用后会自动补一次播放", "登记→窗口开启，撤销→关闭", idle && armed && cleared, null);
''')
    add = crlf('''
        boolean dispatch = cn.wayecai.leghome.data.MediaTransportPolicy.fallback(
                true, false, "") == cn.wayecai.leghome.data.MediaTransportPolicy.HANDLED
                && cn.wayecai.leghome.data.MediaTransportPolicy.fallback(
                        false, true, "com.netease.cloudmusic.iot")
                        == cn.wayecai.leghome.data.MediaTransportPolicy.LAUNCH_SOURCE
                && cn.wayecai.leghome.data.MediaTransportPolicy.fallback(
                        false, false, "") == cn.wayecai.leghome.data.MediaTransportPolicy.LAUNCH_MUSIC;
        ok("负一屏与音乐卡共用下发兜底", "下发/拉来源/三级兜底三分支", dispatch, null);
''')
    assert s.count(anchor) == 1, ("selfcheck anchor", s.count(anchor))
    s = s.replace(anchor, anchor + add, 1)
    save(p, s)
    report.append((p, "+1 下发兜底断言"))

# 6) run.sh 新增第 24 套
p = "tools/checks/run.sh"
s = load(p)
if "MediaTransportPolicyCheck" in s:
    report.append((p, "skip"))
else:
    old = crlf("MusicLaunchCheck WeatherIconSizingCheck")
    new = crlf("MusicLaunchCheck MediaTransportPolicyCheck WeatherIconSizingCheck")
    assert s.count(old) == 1, ("run.sh anchor", s.count(old))
    s = s.replace(old, new, 1)
    save(p, s)
    report.append((p, "+第 24 套 mediatransportpolicy"))

# 7) 版本号
p = "app/build.gradle"
s = load(p)
old = crlf('''        versionCode 117
        versionName "0.4.0-m125"
''')
new = crlf('''        versionCode 118
        versionName "0.4.0-m126"
''')
if new in s:
    report.append((p, "skip"))
else:
    assert s.count(old) == 1, ("gradle anchor", s.count(old))
    s = s.replace(old, new, 1)
    save(p, s)
    report.append((p, "118 / m126"))

for p, what in report:
    print("%-70s %s" % (p, what))
