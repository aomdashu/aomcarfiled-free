# -*- coding: utf-8 -*-
"""m91 文档：CHANGELOG 置顶、README §4.178、DEV-SUMMARY 3ej41。

CHANGELOG 无 BOM；README / DEV-SUMMARY 带 BOM；三份全 CRLF。
"""
import io

CHANGELOG_HEAD = """## 2026-11-14（通知胶囊不再常驻音量，改音量加减时短暂显示档位 · m91 发布）

- 需求原话：「通知胶囊不常驻通知音量功能，只在音量加减时显示当前音量档位，尽量减少无用通知项目」。
- **现状**：m52 把胶囊改成「常驻音量图标 + 歌词当前行」，没歌词时退化成一颗只有喇叭的小药丸。音量不变时图标永远一个样，信息量为零，却常年占着桌面顶部一条 —— 正是用户说的「无用通知项目」。
- **改法**：常驻内容只剩歌词；音量改成「变了才出」的临时态 —— 一次加减 / 静音切换后显示 `音量 12` / `已静音`，`VOL_HINT_MS = 1800` 后退场。正文为空（没歌词、提示也过期）时整条 `GONE`，不占位、不挡触摸。
- **发现途径两条**：动态注册的 `android.media.VOLUME_CHANGED_ACTION`（按键到出字无心跳延迟）+ `Ticker` 1s 心跳兜底与到期判定，两条路都收敛到同一个 `onTick`，只有一份状态机。`AudioManager.VOLUME_CHANGED_ACTION` 是 `@hide` 常量、SDK 编译不到，源码里写字面量。
- **首次取样只记基准**（`volReady`）：回桌面 / 设置页改完重载时不会把当前音量当成一次「加减」弹提示。
- **删掉常驻音量绘制**：`pVolIcon` / `volShell` / `volArc` / `drawVolumeIcon()` 整块移除，`onMeasure` 布局从 `[pad][图标 14dp][gap][歌词][pad]` 简化成 `[pad][正文][pad]`；无内容时宽高都测成 0。
- **纯函数抽出**：`volumeHint(level, muted)` 生成提示文案，`pickBody(hint, hintUntil, lyric, now)` 决定「提示优先 / 过期回歌词 / 都没有则收起」，自检直接断言这三条边界。
- **文案同步**：设置页开关副标题改「常驻只显示音乐歌词当前行；音量加减时短暂显示当前档位，无内容自动隐藏」；「最近通知」面板副标题从「桌面胶囊只显示最新一条」改为「桌面胶囊不再显示通知文本」（m52 后就不成立了）。
- **自检**：新增「音量提示文案（档位 / 静音）」「音量提示优先于歌词、过期即收起」两项，**95 → 97 项**。
- **设备实测**：音量 75 → 40 / 55 / 30 各自弹出对应档位、约 2 秒后整条消失（`docs/m91_capsule_states.png` 四格对照：改前常驻喇叭 / 音量 55 / 已静音 / 消失）；`cmd media_session volume --stream 3 --set 0` 后 `dumpsys audio` 为 `Muted: true`，胶囊显示「已静音」。
- **踩坑**：胶囊挂在 `chromeOverlay`（Activity 视图层），**系统悬浮窗层级更高** —— 高德悬浮地图开着时正好盖住顶部中间，第一次取图误以为胶囊没出来，`am force-stop com.autonavi.amapauto` 后才看清。这是 m52 起的既有层级事实，与本次改动无关，记入边界。
- **版本**：`app/build.gradle` 84→85 / `0.4.0-m90`→`0.4.0-m91`。
- **回归**：离线 14 套 **397 / 0**（含编译）、装机自检 **97 / 0**、crash 缓冲为空。
- **体积**：release 448761 → **449033 B**（+272 B：广播接收器与两个纯函数，删掉的图标绘制基本抵平）。
- **设备还原**：媒体音量 75、`layout_preset_l = split`、`capture_car_notifications = true`、`night_mode=1`、前台 `HomeActivity`、1280×720。

"""

README_SEC = """### 4.178 通知胶囊去掉常驻音量，改「加减时短暂显示档位」（2026-11-14，m91）

需求原话：「通知胶囊不常驻通知音量功能，只在音量加减时显示当前音量档位，尽量减少无用通知项目」。

m52 把胶囊主体改成了「音量图标 + 歌词当前行」，没歌词时退化成一颗只有喇叭的小药丸。这颗图标的问题不是难看，而是**没有信息量**：音量不变时它永远一个样，却常驻占着桌面顶部一条。本轮按用户的「减少无用通知项目」收口。

| 项 | 改前（m90） | 改后（m91） |
|---|---|---|
| 常驻内容 | 音量图标 + 歌词 | 只有歌词 |
| 无歌词时 | 只剩一颗喇叭小药丸 | 整条 `GONE`，0×0 不占位 |
| 音量反馈 | 无（图标恒定） | 加减 / 静音后显示 `音量 12` / `已静音`，约 2 秒退场 |
| 布局 | `[pad][图标 14dp][gap][正文][pad]` | `[pad][正文][pad]` |

**怎么知道音量变了**：系统音量广播 `android.media.VOLUME_CHANGED_ACTION`（`AudioManager.VOLUME_CHANGED_ACTION` 是 `@hide`，SDK 编译不到，源码里写字面量）+ `Ticker` 的 1 秒心跳。广播负责「按键到出字」无延迟，心跳负责兜底（个别 ROM 不发广播、拖滑条时广播可能被节流）和**到期收场**——没有再起第二个定时器。两条路都进同一个 `onTick`，比对读数、写提示、决定显隐只有一份逻辑。

**首次取样只记基准**：`volReady` 为 false 时读到的是当前音量，存进基准、不出提示。否则每次回桌面、每次设置页改完 `reload()` 都会弹一次「音量 75」，比常驻更烦。

**可断言的边界**：文案生成 `volumeHint(level, muted)` 与正文选择 `pickBody(hint, hintUntil, lyric, now)` 都是纯函数 —— 提示未过期时优先、过期回歌词、两者都空则空串（整条收起）。自检三项直接断言，不靠截图猜。

**验收**：`docs/m91_capsule_states.png` 四格 —— 改前常驻喇叭 / `音量 55` / `已静音` / 约 2 秒后消失。实测 75 → 40 / 55 / 30 各自弹对应档位；`cmd media_session volume --stream 3 --set 0` 后 `dumpsys audio` 为 `Muted: true`，胶囊显示「已静音」。离线 14 套 **397 / 0**（含编译）、装机自检 **97 / 0**、crash 缓冲为空。

**层级提醒（不是本轮引入）**：胶囊挂在 `chromeOverlay`，属于 Activity 视图层，**低于系统悬浮窗**。高德悬浮地图开着时，它的顶栏正好压在胶囊位置，第一次取图会以为没显示 —— 本轮验证先 `am force-stop com.autonavi.amapauto` 才取到图。真车若把悬浮地图放在屏幕正中，胶囊同样会被盖；要彻底解决得把胶囊提到窗口层（新增悬浮窗使用点），不在本次范围。

**交付**：`dist/legacy-home-m91-release.apk` —— 449033 B，SHA256 前 20 位 `4e5e52ab68e398026d6d`，单 dex、V1+V2，versionCode 85 / `0.4.0-m91`；比 m90 大 272 B。未提交 git（HEAD 仍 `e6f76ce`）。
"""

DEV_SEC = """## 3ej41 m91（2026-11-14，通知胶囊去掉常驻音量）

### 1. 需求与现状

「通知胶囊不常驻通知音量功能，只在音量加减时显示当前音量档位，尽量减少无用通知项目」。

m52 的胶囊是「音量图标 + 歌词当前行」，无歌词时退化成只有喇叭的小药丸。它在音量不变时永远是同一帧，属于典型的常驻无用项 —— 用户这次要求把音量从「常驻状态」改成「事件反馈」。

### 2. 状态机

`onTick(now)` 一次跑完三件事：

1. **读音量**：`getStreamVolume / isStreamMute(STREAM_MUSIC)`。`volReady == false` 时只写基准（回桌面不误弹）；读数与基准不同时写 `hintText = volumeHint(level, muted)`、`hintUntil = now + 1800`，并清掉 `userHidden`。
2. **读歌词**：沿用 `LyricsRepo` + `MediaBridge.nowPosition()`。
3. **选正文**：`pickBody(hintText, hintUntil, lyric, now)` —— 提示未过期取提示，否则取歌词，都空返回空串。正文变化才 `requestLayout`；正文为空或用户长按藏起时 `dismiss()`；有正文时置 `VISIBLE` 并 `invalidate`。

`VOL_HINT_MS = 1800`，心跳 1s 粒度，实际停留 1.8～2.8s。没有另起 `postDelayed`：`Ticker` 存在的意义就是不让每个组件各养一个定时器。

### 3. 为什么用广播

只靠 1s 心跳，按音量键到出字最多差一拍，提示又只有两秒，观感像「延迟弹一下」。动态注册 `VOLUME_CHANGED_ACTION` 后，系统 `setStreamVolume` 一返回就能取样。

注意两点：

- `AudioManager.VOLUME_CHANGED_ACTION` 没进 SDK（`@hide`），直接引用编译报「找不到符号」。源码里写字面量 `"android.media.VOLUME_CHANGED_ACTION"` —— 值多年稳定，且它是受保护广播，只有系统能发。
- 注册失败（个别 ROM 限制）不抛给调用方，`rxOn` 记 false，心跳兜底仍在。`onAttachedToWindow` / `onDetachedFromWindow` 成对注册注销。

### 4. 删除与简化

- `pVolIcon` / `volShell` / `volArc` / `drawVolumeIcon()` 整块删除，`AudioManager` 的引用只剩读数。
- `onMeasure` 布局 `[pad][图标 14dp][gap][正文][pad]` → `[pad][正文][pad]`；正文实测宽度为 0 时 `setMeasuredDimension(0, h)` 之外还要走 `onMeasure` 顶部的 `if (!showing) 0×0`，两条都要留 —— 前者是「内容被省略成空」，后者是「整条不显示」。
- `onDraw` 去掉图标绘制与图标占位偏移，正文基线仍是 `h/2 - textOffset`（`rebuildPaints` 预算，onDraw 不碰 FontMetrics）。

### 5. 取证踩坑：被悬浮地图盖住

胶囊在 `chromeOverlay` 里，是 Activity 的 View；高德悬浮地图是 `SYSTEM_ALERT_WINDOW` 窗口，层级更高。桌面顶部中间正好被地图顶栏覆盖时，胶囊即使 `VISIBLE` 也看不见 —— 第一轮 set 音量后连拍两帧都是空的，差点误判成广播没触发。

排查顺序留档：`dumpsys window windows | grep amapauto` 确认存在 `appop=SYSTEM_ALERT_WINDOW` 的窗口 → `am force-stop com.autonavi.amapauto` → 再 set 音量，胶囊立刻出现。**以后验证顶部 overlay 上的组件，先把悬浮窗收掉**，否则像素法会给出假的「没显示」。

### 6. 验证

- 音量 75 → 40 / 55 / 30：每次都是 0.4s 内出字，档位与人读一致；
- `set 0` 后 `dumpsys audio` 为 `Muted: true`，文案是「已静音」；
- 等待约 3s 再截，顶部无胶囊（`m91_vol_gone2.png`）；
- 自检 95 → 97 项，新增文案与「过期即收起」两组断言；离线 14 套 397/0；crash 缓冲为空。
"""


def append_with_bom(path, text):
    raw = io.open(path, "rb").read()
    assert raw[:3] == b"\xef\xbb\xbf", path + " 应带 BOM"
    body = raw[3:].decode("utf-8")
    if not body.endswith("\r\n"):
        body += "\r\n"
    merged = body + text.replace("\r\n", "\n").replace("\n", "\r\n")
    io.open(path, "wb").write(b"\xef\xbb\xbf" + merged.encode("utf-8"))


def prepend_no_bom(path, text):
    raw = io.open(path, "rb").read()
    assert raw[:3] != b"\xef\xbb\xbf", path + " 不应带 BOM"
    body = raw.decode("utf-8")
    merged = text.replace("\r\n", "\n").replace("\n", "\r\n") + body
    io.open(path, "wb").write(merged.encode("utf-8"))


prepend_no_bom("CHANGELOG.md", CHANGELOG_HEAD)
append_with_bom("README.md", README_SEC)
append_with_bom("docs/DEV-SUMMARY.md", DEV_SEC)

for p in ["CHANGELOG.md", "README.md", "docs/DEV-SUMMARY.md"]:
    b = io.open(p, "rb").read()
    print(p, "BOM", b[:3] == b"\xef\xbb\xbf",
          "CRLF", b.count(b"\r\n"), "bareLF", b.count(b"\n") - b.count(b"\r\n"))
