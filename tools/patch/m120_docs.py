# -*- coding: utf-8 -*-
"""m120 文档：CHANGELOG 头条 + README 4.206 + DEV-SUMMARY 3ej69。

红线：只在原文后追加。CHANGELOG 无 BOM，README / DEV 带 BOM，全 CRLF。
"""
import io
import os

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
CL = os.path.join(ROOT, "CHANGELOG.md")
RM = os.path.join(ROOT, "README.md")
DV = os.path.join(ROOT, "docs", "DEV-SUMMARY.md")


def load(path):
    with io.open(path, "rb") as f:
        raw = f.read()
    bom = raw.startswith(b"\xef\xbb\xbf")
    if bom:
        raw = raw[3:]
    return raw.decode("utf-8"), bom


def save(path, s, bom):
    data = s.encode("utf-8")
    if bom:
        data = b"\xef\xbb\xbf" + data
    with io.open(path, "wb") as f:
        f.write(data)


def crlf(s):
    return s.replace("\r\n", "\n").replace("\n", "\r\n")


CHANGELOG_HEAD = """
## 2026-11-16（未在播放时点播放键能真的响 · m120 发布）

- 需求：「音乐卡片点击播放没有反应，图标也无变化」。
- 实测根因是**三段兜底全空**（模拟器 09:05，卡片显示「未在播放」）：点击确实进到了 `MediaControls.ACTION_UP`（日志可见 `transport` 补的那次轮询），但
  - `MediaBridge.transport()` 没有 controller（当时全机没有任何活跃会话）→ 返回 false；
  - 兜底只认 `Prefs.musicPackage`，未关联（`music_package` 为空）→ 直接 false；
  - `MediaWidget` 里那条 `com.android.music` 兜底 —— 车机上通常没这个包。
  三步全空 = 点了等于没点；同时因为压根没有会话，`st.available` 恒 false，图标也就永远是播放三角、不会翻面。
- 改法：
  - 新增纯函数 `data/MusicLaunchPolicy`：上次播放来源 → 已知车机音乐名单（酷我 / 网易云 / QQ / 酷狗 / 系统音乐）顺序 → NONE；
  - `Prefs` 加 `last_music_package`，`MediaBridge.rememberLast()` 在拿到会话时记一次（**变化才写**，不跟 2s 轮询刷盘）；
  - `MediaWidget.launchMusic()` 统一兜底：关联优先 → 上次来源 → 名单 → 都没有就 Toast（静默无反馈是最差的结果），`MediaControls` 与卡片点击同走这一条；
  - 有会话但下发失败（对方不给 transport controls）仍按原样直接拉起来源应用。
- 追加 m120b：实测应用被拉起后是 `STATE_STOPPED`（网易云车机版 state=1），**只打开应用仍然不响**。改成拉起时记一个 6s 待办窗口，窗口内第一次拿到会话且没在播就补一条 `play`；应用自己已经在播则直接撤销。图标同时乐观翻面，下一轮轮询按真实状态校正。
- 验证：无会话点播放 → 3s 内拉起网易云并 `state=3` 播放，卡片从「等待播放」变为歌名 + 歌词 + 进度 + 暂停图标（`shots/m120/m120_evidence.png`）；设关联为网易云 → 拉起的也是网易云；离线 **19 套 541/0**（新增第 19 套 `musiclaunch` 14 项）；装机自检 **159/0**（+4）；crash 空。
- 交付 `dist/legacy-home-m120-release.apk` 546886 B / `3885c411097ec75aac1a` / code 112 / `0.4.0-m120`。
""".lstrip("\n")

README_SEC = """
### 4.206 m120（2026-11-16，未在播放时点播放键能真的响）

**需求**：「音乐卡片点击播放没有反应，图标也无变化」。

**复现与根因**

模拟器上卡片显示「未在播放」，点播放键后 `logcat` 只多出一条 `pick bound= auto=none` —— 说明点击**进来了**，只是三段落空：

| 环节 | 当时的实际结果 |
|---|---|
| `MediaBridge.transport()` | 全机没有活跃会话 → `sCtl == null` → 返回 false |
| `MediaControls` 兜底 | 只认 `Prefs.musicPackage`，未关联 → `launchAssociatedMusic` 直接 false |
| `MediaWidget` 最后兜底 | `com.android.music` —— 车机上通常没有这个包，`launchPackage` 返回 false |

所以「点了没反应」。而「图标也无变化」不是刷新问题：没有会话时 `st.available == false`，中间键一直是播放三角 + 弱化色，本来就没有可翻面的状态。

**改法**

- 新增 `data/MusicLaunchPolicy`（纯 Java）：`choose(lastOk, knownOk)` 返回 `LAST` / 名单下标 / `NONE`；`KNOWN` 为酷我 → 网易云 → QQ 音乐 → 酷狗 → 系统音乐。
- `Prefs.last_music_package` + `MediaBridge.rememberLast()`：拿到会话时记下来源包，**变化才写**（2s 轮询不刷盘）。
- `MediaWidget.launchMusic()`：关联优先（设了就只认它，失效会 Toast 提醒重设）→ 上次播放来源 → 已知名单首个已装 → 都没有则 Toast「没找到可用的音乐应用」。`MediaControls` 与封面点击共用这一条。
- 有会话却下发失败（对方不给 transport controls）时，仍直接拉起会话来源应用，不再走名单。
- **m120b**：应用被拉起后多数处于 `STATE_STOPPED`（实测网易云车机版 `state=1`），打开应用≠开始播放。`launchMusic` 成功后登记 6s 待办窗口（`requestPlayWhenReady`），窗口内第一次拿到会话且没在播就补一条 `play`，并乐观把 `playing` 置 true 让图标当场翻面；应用自己已开播则直接撤销。窗口过期作废，不会在之后莫名去播别的应用。

**验证**

- 清场（杀掉两个音乐应用与桌面、确认 `dumpsys media_session` 为空）后点播放键：3s 内拉起网易云，`state=3`（PLAYING），卡片变成歌名 + 歌词 + 进度条 + 暂停双竖条（`shots/m120/m120_evidence.png` 上=点击前，下=点击后）。
- 关联优先：`music_package=com.netease.cloudmusic.iot` 时点播放拉起网易云；`music_package` 清空后按「上次来源 → 名单」走，拉起酷我（`cn.kuwo.kwmusiccar`）。
- 关联已设但应用没会话时仍按 m111 口径**不回落**（日志 `pick bound=… no-session, no-fallback`），显示「未在播放」—— 这条没动。
- 离线 **19 套 541/0**，新增第 19 套 `musiclaunch` **14 项**（三级优先级 / 下标越界 / 名单无重复无空项 / `choose` 无内部状态）。
- 装机自检 **159/0**（+4：上次来源优先、都装不上给 NONE、名单顺序、待办窗口开关）。
- crash 空。

**边界**：车机上的音乐应用若既不在 `KNOWN` 里、又没设关联，点播放只会弹一句 Toast —— 把它加进 `MusicLaunchPolicy.KNOWN` 或在组件设置里关联即可。自动补播放只在「点了播放键拉起应用」这条路径上触发，不会在用户没点的时候替任何人开播。

**交付**：`dist/legacy-home-m120-release.apk` 546886 B / `3885c411097ec75aac1a` / code 112 / `0.4.0-m120`，单 dex + V1/V2。
""".lstrip("\n")

DEV_SEC = """
## 3ej69 m120（2026-11-16，未在播放时点播放键能真的响）

**背景**：用户「音乐卡片点击播放没有反应，图标也无变化」。实测三段兜底全空：无会话 → `transport` 返回 false；未关联 → `launchAssociatedMusic` 返回 false；`com.android.music` 该机没有这个包。没有会话时 `available=false`，图标本来就没有可翻面的状态。

**改动**

- 新增 `data/MusicLaunchPolicy.java`（纯函数）：`KNOWN` 五款车机音乐、`choose(lastOk, knownOk)` → `LAST` / 下标 / `NONE`、`packageAt(int)`。
- `data/Prefs.java`：`lastMusicPackage` / `setLastMusicPackage`（`last_music_package`）。
- `data/MediaBridge.java`：`rememberLast()`（会话来源变化才写）、`requestPlayWhenReady()` / `awaitingPlay()` / `clearPendingPlay()`、`honorPendingPlay()`（6s 窗口内补一次 `play`，已在播则撤销）。
- `widget/MediaWidget.java`：新增 `launchMusic()`（关联 → 上次来源 → 名单 → Toast）与 `launchable()` / `launchApp()`；`onClicked` 改成「没授权又没关联先去开权限，其余交给 launchMusic」。
- `widget/MediaControls.java`：`transport` 失败后先试「拉起来源应用」，再走 `launchMusic`。
- `SelfCheckActivity.checkMusicLaunch()`（+4）、`tools/checks/MusicLaunchCheck.java`（14 项）挂进 `run.sh` 第 19 套。
- `app/build.gradle`：code 111 → 112，`0.4.0-m119` → `0.4.0-m120`。

**判据**

- 「点了没反应」先分清是**没收到点击**还是**收到了但无事可做**：本例日志里 `transport` 触发的那次 `pick` 就是证据，点击链路是通的，缺的是兜底。
- 打开应用 ≠ 开始播放：`launch` 后会话常见是 `STATE_STOPPED`，必须补一条 `play` 才算兑现「点播放」。补播放要有窗口（6s）且只补一次，否则会变成「以后莫名开播」。
- 兜底到「已知名单」时，`KNOWN` 的顺序就是优先级，必须能离线断言；`getLaunchIntentForPackage` 返回 null（装了但被停用）也算不可用，否则会拉起一个空壳。

**验证**：清场后点播放 3s 内拉起并 `state=3`；关联态拉起关联应用；离线 19 套 541/0；自检 159/0；crash 空。

**交付**：`dist/legacy-home-m120-release.apk` 546886 B / `3885c411097ec75aac1a` / code 112。
""".lstrip("\n")

s, bom = load(CL)
if "m120 发布" in s[:2000]:
    print("CHANGELOG: skip")
else:
    assert s.startswith("## "), "CHANGELOG 首行不是二级标题"
    save(CL, crlf(CHANGELOG_HEAD) + "\r\n" + s, False)
    print("CHANGELOG: ok")

s, bom = load(RM)
if "### 4.206 m120" in s:
    print("README: skip")
else:
    seg = s.rstrip("\r\n")
    s2 = seg + "\r\n\r\n" + crlf(README_SEC.rstrip("\n")) + "\r\n"
    assert s2.startswith(seg[:200])
    save(RM, s2, True)
    print("README: ok")

s, bom = load(DV)
if "## 3ej69 m120" in s:
    print("DEV: skip")
else:
    seg = s.rstrip("\r\n")
    s2 = seg + "\r\n\r\n" + crlf(DEV_SEC.rstrip("\n")) + "\r\n"
    save(DV, s2, True)
    print("DEV: ok")
