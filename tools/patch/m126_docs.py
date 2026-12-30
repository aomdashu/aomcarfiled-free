# -*- coding: utf-8 -*-
"""m126 文档：CHANGELOG 头条 + README 4.212 + DEV-SUMMARY 3ej75。

红线：只在原文前/后追加。CHANGELOG 无 BOM，README / DEV 带 BOM，全 CRLF。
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
## 2026-11-16（负一屏音乐组件与音乐卡共用播放兜底 · m126 发布）

- 需求：「负一屏点击音乐播放组件不播放音乐，负一屏音乐组件和音乐卡同步」。
- 根因：桌面音乐卡在 m120 给播放键补过「下发 → 拉来源 → 三级兜底」，但负一屏底侧卡的三颗键、封面点击、中列歌词轻点三处仍直接调 `MediaBridge.transport()`；无会话时它返回 false，调用方什么都不做。实机复现：点击链路是通的（`transport()` 里的 `pollNow` 日志随点击多出一条），缺的是兜底分支。
- 改法：新增纯函数 `data/MediaTransportPolicy`（HANDLED / LAUNCH_SOURCE / LAUNCH_MUSIC），`MediaWidget.transportOrLaunch()` 作为统一入口。桌面 `MediaControls`、负一屏 `GardenMusicCard`（三键 + 封面）、`GardenView` 歌词轻点全部改走这一条链；封面点按也统一进 `launchMusic()` 的「关联 → 上次来源 → 已知名单」三级兜底。两处读同一份 `MediaBridge.State`，同一套降级规则，状态与行为同步。
- 验证：实机临时撤销通知权制造无会话，点负一屏播放键直接拉起网易云车机版；恢复权限后两卡显示同一首歌、同一播放状态，在负一屏点暂停后桌面卡图标同步翻成播放三角。离线 **24 套 598/0**（新增第 24 套 `mediatransportpolicy` 12 项）；装机自检 **165/0**（+1）；crash 空。
- 交付 `dist/legacy-home-m126-release.apk` 550851 B / `324ddb8698d7c2516e3d` / code 118 / `0.4.0-m126`。
""".lstrip("\n")

README_SEC = """
### 4.212 m126（2026-11-16，负一屏音乐组件与音乐卡共用播放兜底）

**需求**：「负一屏点击音乐播放组件不播放音乐，负一屏音乐组件和音乐卡同步」。

**问题定位**

桌面音乐卡的播放键在 m120 已经修过「点了没反应」，但负一屏的三处入口仍在直接调 `MediaBridge.transport()`：底侧音乐卡的上一首 / 播放 / 下一首、封面点击、中列歌词区轻点。没有会话时 `transport()` 返回 false，这三处都没有后续动作 —— 屏幕上什么也不发生。实机日志确认点击已经送达（`transport()` 内部的 `pollNow` 随点击多出一条 `pick …`），所以缺的不是触摸命中，而是兜底分支。

**改法：一条链，四处入口**

新增纯函数 `data/MediaTransportPolicy`，把下发失败后的动作收成三种互斥结果：

| 结果 | 条件 | 动作 |
|---|---|---|
| `HANDLED` | transport 下发成功 | 到此为止，不越权拉起应用 |
| `LAUNCH_SOURCE` | 有会话但下发失败 | 把来源应用拉到前台 |
| `LAUNCH_MUSIC` | 真没有会话 | m120 的「关联 → 上次来源 → 已知名单」三级兜底 |

`MediaWidget.transportOrLaunch()` 负责执行；桌面 `MediaControls`、负一屏 `GardenMusicCard` 三键、`GardenView` 歌词轻点全部调用它。封面点击统一进 `MediaWidget.launchMusic()`，没设关联时不再静默无事发生。桌面卡和负一屏卡本来就共用同一份 `MediaBridge.State`，现在连降级规则也共用一份，不会各写各的而慢慢漂移。

**验证**

- 实机临时清空 `enabled_notification_listeners` 制造无会话状态，在负一屏点播放键 → 直接拉起网易云车机版（取证后权限已原样恢复）。
- 恢复权限后，桌面音乐卡与负一屏底侧卡显示同一首歌、同为播放中；在负一屏点暂停（`shots/m126/garden_pause_zoom.png`），回到桌面后音乐卡图标也同步翻成播放三角（`shots/m126/home_pause_zoom2.png`）。
- 离线 **24 套 598/0**（新增第 24 套 `mediatransportpolicy` 12 项）；装机自检 **165/0**（+1）；crash 空。
- 取证未改动任何偏好（`last_music_package` 保持网易云、`music_package` 保持空）。

**交付**：`dist/legacy-home-m126-release.apk` 550851 B / `324ddb8698d7c2516e3d` / code 118 / `0.4.0-m126`，单 dex + V1/V2。
""".lstrip("\n")

DEV_SEC = """
## 3ej75 m126（2026-11-16，负一屏音乐组件与音乐卡共用播放兜底）

**背景**：用户「负一屏点击音乐播放组件不播放音乐，负一屏音乐组件和音乐卡同步」。m120 只在桌面 `MediaControls` 补了兜底；负一屏 `GardenMusicCard.act()` 与 `GardenView` 歌词轻点仍是裸调 `MediaBridge.transport()`。实机复现确认点击已送达（随点击多出一条 `pick …`），失败点在「无 controller → 静默返回」。

**改动**

- 新增 `data/MediaTransportPolicy.java`（纯函数，不依赖 Android）：`HANDLED=0 / LAUNCH_SOURCE=1 / LAUNCH_MUSIC=2`、`fallback(sent, available, pkg)`。
- `MediaWidget.transportOrLaunch(Context, int)`：先 `MediaBridge.transport()`，再按纯函数分支拉来源应用或走 `launchMusic()` 三级兜底；同时引入 `AppRepository`。
- `MediaControls`：删掉本地兜底副本（连同不再使用的 `AppRepository` import），改调统一入口。
- `GardenMusicCard`：三颗控制键调统一入口；封面点击从「关联 → st.pkg」改为 `MediaWidget.launchMusic()`，去掉 `AppRepository` import。
- `GardenView`：歌词区轻点调统一入口（全限定名，避免新增 import）。
- `SelfCheckActivity` +1 条（三分支断言）；`tools/checks/MediaTransportPolicyCheck.java` 12 项挂进 `run.sh` 第 24 套。
- `app/build.gradle`：code 117 → 118，`0.4.0-m125` → `0.4.0-m126`。

**判据**

- 「两处同步」不能靠复制两份相同的 if：桌面修过一次、负一屏漏掉一次正是本次事故的成因。分支判定收进纯函数、执行收进单一入口，四处调用同一条链。
- 无会话时只给一条明确出路（拉起应用 + 6s 待办补播），不要留「用户先设过关联才有效」这种隐含前提；静默返回是最差结果。
- 下发成功时即使 `available` 为假也不能顺手拉起应用 —— 会话刚死的瞬间状态可能滞后，越权拉起会变成「莫名开播」。

**验证**：离线 24 套 598/0；自检 165/0；crash 空。无会话拉起与两卡状态同步 A/B 见 `shots/m126/`。

**交付**：`dist/legacy-home-m126-release.apk` 550851 B / `324ddb8698d7c2516e3d` / code 118。
""".lstrip("\n")

s, bom = load(CL)
if "m126 发布" in s[:2000]:
    print("CHANGELOG: skip")
else:
    assert s.startswith("## "), "CHANGELOG 首行不是二级标题"
    save(CL, crlf(CHANGELOG_HEAD) + "\r\n" + s, False)
    print("CHANGELOG: ok")

s, bom = load(RM)
if "### 4.212 m126" in s:
    print("README: skip")
else:
    seg = s.rstrip("\r\n")
    s2 = seg + "\r\n\r\n" + crlf(README_SEC.rstrip("\n")) + "\r\n"
    assert s2.startswith(seg[:200])
    save(RM, s2, True)
    print("README: ok")

s, bom = load(DV)
if "## 3ej75 m126" in s:
    print("DEV: skip")
else:
    seg = s.rstrip("\r\n")
    s2 = seg + "\r\n\r\n" + crlf(DEV_SEC.rstrip("\n")) + "\r\n"
    assert s2.startswith(seg[:200])
    save(DV, s2, True)
    print("DEV: ok")
