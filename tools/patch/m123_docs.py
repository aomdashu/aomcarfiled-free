# -*- coding: utf-8 -*-
"""m123 文档：CHANGELOG 头条 + README 4.209 + DEV-SUMMARY 3ej72。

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
## 2026-11-16（导航小卡隐藏中段路名行 · m123 发布）

- 需求：「导航卡片在小卡模式下隐藏非机动车道一行，并告诉我非机动车道标签是固定标签还是导航数据」。
- 答：是**导航数据**，不是固定标签。字段 `NavCardStore.NavState.curRoad` 来自高德广播 `AUTONAVI_STANDARD_BROADCAST_SEND` 的 `CUR_ROAD_NAME`（兼容键 `CUR_ROAD`）；取证脚本里反复出现的「非机动车道」只是注入样例值，真车显示的是高德当前道路名。
- 改法：新增纯函数 `data/NavCardBands`，两档共用一套分段口径。表盘档 `compact=false` 仍是 head / mid / foot 三段；数字档（小卡）`compact=true` 把 `midBottom` 抬到 `headBottom`，`drawNavCard` 跳过整条中段（路名胶囊、全程剩余、还有 N 个）及其下分隔线，下段从 headBottom 起算吃回中段高度并重新居中。`TimeCard` 在测量时下发 `clock.setNavCompact()`，退场帧用 `sceneCompact` 快照，淡出中的卡不会中途换版。
- 验证：同机位小卡 A/B（`shots/m123/ab_small.png`、`ab_small_text.png`）上格有「非机动车道 / 2.7公里」、下格无，上段「16米 / 无名道路」与下段「时间 / 预计到达」都保留；表盘档（`shots/m123/dial_after2.png`）三段不变。离线 **21 套 561/0**（新增第 21 套 `nav_card_bands` 12 项）；装机自检 **162/0**（+1）；crash 空。
- 交付 `dist/legacy-home-m123-release.apk` 548021 B / `92a5b68c4745c263cf01` / code 115 / `0.4.0-m123`。
""".lstrip("\n")

README_SEC = """
### 4.209 m123（2026-11-16，导航小卡隐藏中段路名行）

**需求**：「导航卡片在小卡模式下隐藏非机动车道一行，并告诉我非机动车道标签是固定标签还是导航数据」。

**先回答数据来源**

「非机动车道」不是写死的标签。它是 `NavCardStore.NavState.curRoad`，解析自高德标准广播 `AUTONAVI_STANDARD_BROADCAST_SEND` 的 `CUR_ROAD_NAME` 键（兼容 `CUR_ROAD`），`NavCardStore.update()` 里与 `ROUTE_REMAIN_DIS_AUTO` 等字段同批读取。项目内的导航注入脚本把它写成「非机动车道」只是**样例值**，真车上显示的是高德上报的当前道路名；字段缺失时是空串，绘制侧 `Ui.ellipsize` 只会得到空胶囊，不会伪造一个默认标签。

**小卡档为什么要收起中段**

导航卡在表盘档是三段：上段箭头 / 距离 / 下一道路名 / 读秒圈，中段当前道路胶囊 + 全程剩余 + 还有 N 个，下段时间 + 预计到达。数字档（小卡）净高不足 106dp 时，三段各占三分之一，中段被压成一行小字并与上下段抢空间。现在小卡档只保留两段。

**改法**

| 位置 | 改动 |
|---|---|
| `data/NavCardBands.java`（新增） | 纯函数：常量 `HEAD_BOTTOM_RATIO=0.50` / `MID_BOTTOM_RATIO=0.738` / `FOOT_INSET_DP=5`；`compute(h, density, compact, out)` 输出 `topPad / headBottom / midBottom / footBottom / middle`，`hidesMiddle(compact)` 作绘制侧唯一判据 |
| `widget/ClockWidget.java` | `drawNavCard` 改读 `NavCardBands`；`compact` 时第二条分隔线与整条中段都不画；`setNavCompact()` 接收外层档位 |
| `card/TimeCard.java` | 测量时 `navCompact = navOn && !geometry.dial`，下发 `clock.setNavCompact()` |
| 场景机 | 新增 `sceneCompact` 快照：切换那一帧先按旧档位抓退场位图，再提交新档位 |

关键几何不变式：两档的 `headBottom`、`topPad`、`footBottom` **完全相同**；小卡档只是把 `midBottom` 从 `0.738h` 抬到 `headBottom`，下段高度因此增加 `0.238h`，时间 / 预计到达在剩余空间里重新居中，不在卡底留空洞。表盘档所有比例与 m122 逐像素一致。

**验证**

- 同机位小卡 A/B（`shots/m123/ab_small.png`、`ab_small_text.png`，上=改前、下=改后）：上格四行「16米 / 无名道路 / 非机动车道·剩余公里 / 时间·预计到达」，下格三行，只少中段；时间行上移且仍在卡内。
- 表盘档（`shots/m123/dial_after2.png`）仍为三段，「非机动车道 / 还有3个 / 1.5公里」照常显示。
- 离线 **21 套 561/0**（新增第 21 套 `nav_card_bands` 12 项）；装机自检 **162/0**（+1：`小卡两带 / 表盘档三段不变`）；crash 空。
- 取证用的行高权重已恢复为 `0.31,0.69`，设备回到前台桌面。

**判据**：「隐藏某一行」必须落成可断言的分段几何（两档共用同一套上下边界、中段标志单独一个布尔），否则绘制侧容易在 `if` 里漏掉分隔线或把下段留在原处形成空洞；同时把「标签是数据还是常量」追到解析键，避免日后有人把样例值误当固定文案。

**交付**：`dist/legacy-home-m123-release.apk` 548021 B / `92a5b68c4745c263cf01` / code 115 / `0.4.0-m123`，单 dex + V1/V2。
""".lstrip("\n")

DEV_SEC = """
## 3ej72 m123（2026-11-16，导航小卡隐藏中段路名行）

**背景**：用户要求「导航卡片在小卡模式下隐藏非机动车道一行」，并追问该标签是固定标签还是导航数据。追到 `NavCardStore.update()`：`curRoad` 读 `CUR_ROAD_NAME`（兼容 `CUR_ROAD`），是**高德广播数据**；注入脚本里的「非机动车道」只是样例值。

**改动**

- 新增 `data/NavCardBands.java`（纯 Java，无 Android 依赖）：`compute(h, density, compact, out)` 统一两档分段；小卡档 `midBottom = headBottom`、`middle = false`。
- `widget/ClockWidget.java`：`drawNavCard` 改读纯函数结果；`if (!compact)` 包住整条中段（胶囊 + 路名 + 全程剩余 + 还有 N 个）与其下细线；`setNavCompact()` 由外层下发；场景机新增 `sceneCompact` 快照。
- `card/TimeCard.java`：测量时下发小卡标志（m115 已算出 `navOn && !dial`，这次只是把它传给绘制层）。
- `SelfCheckActivity` +1 条；`tools/checks/NavCardBandsCheck.java` 12 项挂进 `run.sh` 第 21 套。
- `app/build.gradle`：code 114 → 115，`0.4.0-m122` → `0.4.0-m123`。

**判据**

- 「隐藏一行」不是把某段文字设为空，而是分段几何问题：两档上下边界必须一致，只让中段边界塌缩到下段起点；下段高度随之增加并在其中重新居中，避免卡片上留下空白带。
- 场景切换要抓旧档位快照：导航进出那一帧先按旧状态渲染退场位图，再提交新档位，否则 300ms 淡出中卡面会突然少一段。
- 数据来源要追到解析键：`CUR_ROAD_NAME` 是广播数据，取证脚本里的固定字符串只是注入样例；文档里不能把样例写成常量。

**验证**：离线 21 套 561/0；自检 162/0；crash 空。小卡 A/B 与表盘档未受影响截图见 `shots/m123/`。

**交付**：`dist/legacy-home-m123-release.apk` 548021 B / `92a5b68c4745c263cf01` / code 115。
""".lstrip("\n")

s, bom = load(CL)
if "m123 发布" in s[:2000]:
    print("CHANGELOG: skip")
else:
    assert s.startswith("## "), "CHANGELOG 首行不是二级标题"
    save(CL, crlf(CHANGELOG_HEAD) + "\r\n" + s, False)
    print("CHANGELOG: ok")

s, bom = load(RM)
if "### 4.209 m123" in s:
    print("README: skip")
else:
    seg = s.rstrip("\r\n")
    s2 = seg + "\r\n\r\n" + crlf(README_SEC.rstrip("\n")) + "\r\n"
    assert s2.startswith(seg[:200])
    save(RM, s2, True)
    print("README: ok")

s, bom = load(DV)
if "## 3ej72 m123" in s:
    print("DEV: skip")
else:
    seg = s.rstrip("\r\n")
    s2 = seg + "\r\n\r\n" + crlf(DEV_SEC.rstrip("\n")) + "\r\n"
    assert s2.startswith(seg[:200])
    save(DV, s2, True)
    print("DEV: ok")
