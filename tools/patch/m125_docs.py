# -*- coding: utf-8 -*-
"""m125 文档：CHANGELOG 头条 + README 4.211 + DEV-SUMMARY 3ej74。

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
## 2026-11-16（时间卡片大时间透明度同步 + 可调 · m125 发布）

- 需求：「时间卡片，修改数字大时间同步表盘大时间透明度，增加透明度调节」。
- 口径：数字大时间（默认样式）与表盘大时间（刻度 + 指针）从此共用**同一档透明度**。新增偏好 `big_time_alpha`，默认 **-1 = 跟随昼夜**（日 0.70 / 夜 0.40，与 m117 表盘口径逐像素一致）；0~100 是用户明确指定的不透明度，昼夜同值。压缩档最简数字（microMode）仍用实色保可读，不吃这个值。
- 入口：设置 → 组件设置 → 时间卡片 → 新增「大时间透明度」行，面板四项一屏可见：更透明 −10% / 更实 +10% / 100% 不透明 / 跟随昼夜（默认）。每步即时写偏好、即时重绘，并留在本面板连调。
- 改法：新增纯函数 `data/BigTimeAlpha`（clamp / alpha / display / step）；`ClockWidget.bigTimeColor()` 读偏好后统一给两档大时间上色，`dialTimeColor()` 改为委托纯函数的 FOLLOW 档（自检口径不变）。
- 验证：实机面板（shots/m125/panel_s.png）四项可见、+10% 连调写 80%、100% 与「跟随昼夜」复位 -1 均实测；数字档 A/B（shots/m125/ab_alpha.png，70% 灰 → 100% 纯黑）与表盘档 A/B（shots/m125/ab_dial.png） confirms 两档同步。离线 **23 套 586/0**（新增第 23 套 `big_time_alpha` 12 项）；装机自检 **164/0**（+1）；crash 空。
- 交付 `dist/legacy-home-m125-release.apk` 550627 B / `365c85da32aea42a170c` / code 117 / `0.4.0-m125`。
""".lstrip("\n")

README_SEC = """
### 4.211 m125（2026-11-16，时间卡片大时间透明度同步 + 可调）

**需求**：「时间卡片，修改数字大时间同步表盘大时间透明度，增加透明度调节」。

**两档共用一档透明度**

时间样式原有两档：数字大时间（默认，细体大数字）与表盘时钟（刻度 + 指针 + 盘心数字）。改前两档的深浅各写各的：表盘走 `dialTimeColor`（日 0.70 / 夜 0.40），数字大时间是满不透明 `Ui.TEXT`。现在两档统一走 `ClockWidget.bigTimeColor()`，共用同一个偏好。

新增偏好 `big_time_alpha`：

| 值 | 含义 |
|---|---|
| `-1`（默认） | 跟随昼夜：日 70% / 夜 40%，与 m117 表盘口径逐像素一致，**老用户观感不变** |
| `0~100` | 用户明确指定的不透明度，昼夜同值 |

压缩档最简数字（卡片被压到只够放一行时）仍用满不透明实色 —— 它是辅助信息，不能被调到看不见。

**入口与交互**

设置 → 组件设置 → 时间卡片 → **大时间透明度**（值行实时显示「跟随昼夜（日 70% / 夜 40%）」或「独立覆盖 · N%」）。点开面板，四项一屏可见：

- 更透明 −10% / 更实 +10%（从跟随档步进时先落到当前昼夜档的默认值再加减）
- 100% 不透明（两档大时间都实心）
- 跟随昼夜（默认）（撤销覆盖，回到 -1）

每次点击立即写偏好、立即重绘，并留在面板里连调（当前百分比实时更新）。切换时间样式（数字 ↔ 表盘）不需要重设，两档共享同一值。

**实现**

新增纯函数 `data/BigTimeAlpha`（`clamp` / `alpha` / `display` / `step`，不依赖 Android）：`FOLLOW=-1`，日默认 0.70、夜默认 0.40，覆盖值昼夜同值。`Prefs.bigTimeAlpha()` 读写偏好；`ClockWidget.bigTimeColor(c, day)` 读偏好上色，数字大时间与表盘大时间两处绘制都改走它；`dialTimeColor(day)` 变成委托纯函数 FOLLOW 档，自检断言口径不变。

**验证**

- 设置行与面板实机可见（`shots/m125/panel_s.png`），四项无裁剪；+10% 连调写 80%、100% 写 100%、「跟随昼夜」复位 -1 均实测。
- 数字档 A/B（`shots/m125/ab_alpha.png`，上=默认 70% 灰 / 下=100% 纯黑）；表盘档 A/B（`shots/m125/ab_dial.png`，上=默认 70% / 下=100%），两档刻度、指针、日期都在，只有大数字深浅变化 —— 证明同步生效。
- 离线 **23 套 586/0**（新增第 23 套 `big_time_alpha` 12 项）；装机自检 **164/0**（+1）；crash 空。
- 取证后 `big_time_alpha=-1`、`clock_flip_style=true`（数字大时间）恢复默认，设备回前台桌面。

**交付**：`dist/legacy-home-m125-release.apk` 550627 B / `365c85da32aea42a170c` / code 117 / `0.4.0-m125`，单 dex + V1/V2。
""".lstrip("\n")

DEV_SEC = """
## 3ej74 m125（2026-11-16，时间卡片大时间透明度同步 + 可调）

**背景**：用户「时间卡片，修改数字大时间同步表盘大时间透明度，增加透明度调节」。改前两档大时间各算各的颜色：表盘走 `dialTimeColor(day)`（m114 满黑 → m117 回退日 0.70 / 夜 0.40），数字大时间直接 `Ui.TEXT` 满不透明。用户要的是同一档可调值。

**改动**

- 新增 `data/BigTimeAlpha.java`（纯函数，不依赖 Android）：`FOLLOW=-1`、`DAY_DEFAULT=0.70`、`NIGHT_DEFAULT=0.40`、`clamp/alpha/display/step`。显式覆盖昼夜同值，与 m124 dock 覆盖同一套约定。
- `Prefs` 新增 `bigTimeAlpha/setBigTimeAlpha`（`big_time_alpha`，默认 -1）。
- `ClockWidget`：新增 `bigTimeColor(Context, boolean day)` 读偏好；`applyMetrics` 两处分支（表盘 `bigMode && !digitalTime`、数字大时间 `else` 里的 `bigMode`）改走它，压缩档小字仍 `Ui.TEXT`；`dialTimeColor(day)` 改为委托纯函数 FOLLOW 档，自检 m117 断言不变。
- `settings/Pages`：「时间卡片」组加「大时间透明度」值行；新增 `showBigTimeAlphaSheet` / `bigAlphaStep` / `bigTimeAlphaLabel`，四项面板与 m124 dock 同构。
- `SelfCheckActivity` +1 条（大时间透明度两档共用）；`tools/checks/BigTimeAlphaCheck.java` 12 项挂进 `run.sh` 第 23 套。
- `app/build.gradle`：code 116 → 117，`0.4.0-m124` → `0.4.0-m125`。

**判据**

- 「同步两档」要落在**同一个上色函数**上，不是在两处分别读偏好各算一遍 —— 后者会在某一档漏改时读成「没同步」。本轮两处绘制统一走 `bigTimeColor()`，A/B 两张图分别证数字档与表盘档。
- 默认必须是 FOLLOW（-1）而不是写死的 0.70：前者给老用户逐像素不变的观感，还留了可回退状态；后者一旦用户调过就回不去原来的口径。
- 压缩档小字不跟大时间透明度走：大数字是主视觉可以退后，小字是辅助信息退到 0.40 就看不见了 —— 同一卡内的层级要按角色分，不能一刀切。

**验证**：离线 23 套 586/0；自检 164/0；crash 空。面板、连调、复位与数字/表盘两档 A/B 截图见 `shots/m125/`。

**交付**：`dist/legacy-home-m125-release.apk` 550627 B / `365c85da32aea42a170c` / code 117。
""".lstrip("\n")

s, bom = load(CL)
if "m125 发布" in s[:2000]:
    print("CHANGELOG: skip")
else:
    assert s.startswith("## "), "CHANGELOG 首行不是二级标题"
    save(CL, crlf(CHANGELOG_HEAD) + "\r\n" + s, False)
    print("CHANGELOG: ok")

s, bom = load(RM)
if "### 4.211 m125" in s:
    print("README: skip")
else:
    seg = s.rstrip("\r\n")
    s2 = seg + "\r\n\r\n" + crlf(README_SEC.rstrip("\n")) + "\r\n"
    assert s2.startswith(seg[:200])
    save(RM, s2, True)
    print("README: ok")

s, bom = load(DV)
if "## 3ej74 m125" in s:
    print("DEV: skip")
else:
    seg = s.rstrip("\r\n")
    s2 = seg + "\r\n\r\n" + crlf(DEV_SEC.rstrip("\n")) + "\r\n"
    assert s2.startswith(seg[:200])
    save(DV, s2, True)
    print("DEV: ok")
