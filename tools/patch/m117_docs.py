# -*- coding: utf-8 -*-
"""m117 文档：CHANGELOG 头条 + README 4.203 + DEV-SUMMARY 3ej66。

红线（m102 事故）：只在原文后追加，绝不 s = 归一化(新增)。CHANGELOG 无 BOM，
README / DEV-SUMMARY 带 BOM，三者全 CRLF。幂等靠标题逐字比对。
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
## 2026-11-16（日间表盘大时间回退为半透明 · m117 发布）

- 需求：「白天模式，表盘内的时间改回去」。
- 这是 m114 的一次定点回退。m114 为「日间黑字」把盘心四位数字从 `Ui.alpha(Ui.TEXT, dayTheme ? 0.70f : 0.40f)` 改成了满不透明黑（`Ui.ink(Ui.TEXT, 0.40f, 1f)`），本意是让数字在浅卡上也看得清；实机上出现了**盘面层级倒挂** —— 数字字号大、笔画粗，满黑之后比时针分针更抢眼，而这块盘原本的设计是「指针第一视觉、时间退到第二层」。日间读数时先看见时间、再去找指针，与看表习惯相反。
- 改法：新增纯函数 `ClockWidget.dialTimeColor(boolean day)`（日 0.70 / 夜 0.40），`pTime` 改走它；日间回到 0.70 半透明近黑，夜间仍是 0.40 一字未动。
- 表盘日期同步回退到 m114 前的不分昼夜 `Ui.alpha(Ui.TEXT, 0.62f)`。若只退时间不退日期，日间会出现「日期实色比时间还黑」的同盘倒挂 —— 上下两行必须共用一套层级。m114 其余 5 处（micro 日期 `1.0`、歌词侧句 `0.78`、时间卡加号 `0.55`、空位加号 `0.85`、播放键禁用 `0.80`）全部保留：那几处没有「同盘比层级」的问题，黑字带来的可见性收益更大。
- 验证：离线 **18 套 527/0**（本轮不动纯逻辑，没有新增套件 —— 颜色计算依赖 `Color.argb`，android.jar 桩跑不了）；装机自检 **155/0**（+1：`dialTimeColor` 日 0.70 / 夜 0.40 且两档 alpha 都 < `0xFF`）；crash 空。像素取证（`shots/m117/m117_evidence.png`，同一机位、日间、数字左半区 `905,70-1000,185` 取最暗 250 像素）：m116 `(0,0,0)` lum **0**、`<40` 像素 3643；m117 `(50,51,58)` lum **52**、`<40` 只剩 2 个（基本是齿带）。夜间对照：灰白数字 + 纯白指针，与 m116 一致。
- 边界：0.70 在日间落成中灰，读不读得清**跟着卡片透明度走** —— 用户把组件透明度再往下拖，数字会继续被底色吃掉；需要更黑可直接把 `dialTimeColor` 的日间值提到 0.85，不必回到满黑。
- 交付 `dist/legacy-home-m117-release.apk` 545597 B / `b174cb932211b6e79a2c` / code 109 / `0.4.0-m117`，单 dex + V1/V2；m116 及更早包哈希未变。
""".lstrip("\n")

README_SEC = """
### 4.203 m117（2026-11-16，日间表盘大时间回退为半透明）

**需求**：「白天模式，表盘内的时间改回去」。

**根因**

m114 为「日间黑字」把盘心四位数字改成满不透明黑。数字本身确实清楚了，但盘面出现**层级倒挂**：这块表盘的设计是「指针第一视觉（日间 `0xE6000000`）、时间第二层」，而四位数字字号大、笔画粗，满黑之后比时针分针更压眼 —— 日间读数时的顺序变成「先看时间，再找指针」，和看表习惯反了。

**改法**

| 位置 | m116（改前） | m117（改后） |
|---|---|---|
| 盘心大时间 | `Ui.ink(Ui.TEXT, 0.40f, 1f)`（日间满黑） | `dialTimeColor(day)`：日 **0.70** / 夜 0.40 |
| 盘内日期 | `Ui.ink(Ui.TEXT, 0.62f, 0.88f)` | `Ui.alpha(Ui.TEXT, 0.62f)`（不分昼夜） |

- 新增 `ClockWidget.dialTimeColor(boolean day)` 纯函数，把「日 0.70 / 夜 0.40」收成一处，绘制侧只读一个来源。
- 日期必须跟着退：只退时间不退日期，日间会变成「实色日期比半透明时间更黑」，同盘内再次倒挂。
- m114 的其余 5 处不动 —— micro 日期 `1.0`、歌词侧句 `0.78`、时间卡加号 `0.55`、空位加号 `0.85`、播放键禁用 `0.80`。它们各自躺在独立区域，不存在「同一块盘内比层级」的问题。

**验证**

- 离线 **18 套 527/0**；装机自检 **155/0**（+1：`dialTimeColor` 日 0.70 / 夜 0.40、两档 alpha 都 < `0xFF`）。
- 像素取证（`shots/m117/m117_evidence.png`）：同一机位日间，数字左半区 `905,70-1000,185` 取最暗 250 像素 —— m116 `(0,0,0)` lum **0**、`<40` 像素 **3643**；m117 `(50,51,58)` lum **52**、`<40` 只剩 **2** 个。夜间 `0.40` 未动，灰白数字 + 纯白指针，与 m116 一致。

**边界**：0.70 在日间是中灰，可读性跟着**卡片透明度**走 —— 组件透明度调得更低，数字会继续被底色吃掉；要更黑就把日间值提到 0.85，不必回到满黑。

**交付**：`dist/legacy-home-m117-release.apk` 545597 B / `b174cb932211b6e79a2c` / code 109 / `0.4.0-m117`，单 dex + V1/V2；m116 及更早包哈希未变。
""".lstrip("\n")

DEV_SEC = """
## 3ej66 m117（2026-11-16，日间表盘大时间回退）

**背景**：m114 用 `Ui.ink()` 把日间 7 处文字改实色，其中盘心大时间从 `alpha(day .70 / night .40)` 变成满黑。实机可见数字压过指针，违反该盘「指针第一视觉」的既有设计。

**改动**

- `ClockWidget.java`
  - 新增 `public static int dialTimeColor(boolean day)` → `Ui.alpha(Ui.TEXT, day ? 0.70f : 0.40f)`。
  - 盘心 `pTime.setColor(dialTimeColor(dayTheme))`（原 `Ui.ink(Ui.TEXT, 0.40f, 1f)`）。
  - 盘内 `pDate.setColor(Ui.alpha(Ui.TEXT, 0.62f))`（原 `Ui.ink(Ui.TEXT, 0.62f, 0.88f)`）。
- `SelfCheckActivity.checkDayInk()` 新增 `dial` 断言：日 0.70 / 夜 0.40、两档 alpha 都 < `0xFF`。
- `app/build.gradle`：code 108 → 109，`0.4.0-m116` → `0.4.0-m117`。
- 未动：`Ui.ink()` 本身、`DAY_TEXT*` 三档、m114 其余 5 处接入点、夜间整条配色。

**判据**

- 同一块盘内，**文字之间是一个层级序列**（时间 > 日期），跨区域的「可见性」不能单独调其中一个 —— 只退时间会立刻出现「日期比时间黑」。
- 日间半透明值不是固定安全值：它的实际对比度 ≈ `alpha × 卡片底板`，卡片透明度由用户可调，所以判据是「数字明显浅于指针」，而不是某个固定 lum。

**验证**：离线 18 套 527/0；自检 155/0；像素取证见 `shots/m117/m117_evidence.png`（日间数字 lum 0 → 52，`<40` 像素 3643 → 2；夜间无变化）；crash 空。

**交付**：`dist/legacy-home-m117-release.apk` 545597 B / `b174cb932211b6e79a2c` / code 109。
""".lstrip("\n")

# ---------------- CHANGELOG（无 BOM，头条前插）----------------
s, bom = load(CL)
if "m117" in s[:2000]:
    print("CHANGELOG 已有 m117 头条，跳过")
else:
    first = s.split("\r\n", 1)[0] if s.startswith("## ") else None
    assert first is not None, "CHANGELOG 首行不是二级标题，拒绝前插"
    s = crlf(CHANGELOG_HEAD) + "\r\n" + s
    save(CL, s, False)
    print("CHANGELOG 头条已插入")

# ---------------- README（带 BOM，尾部追加）----------------
s, bom = load(RM)
if "### 4.203 m117" in s:
    print("README 已有 4.203，跳过")
else:
    seg = s.rstrip("\r\n")
    s2 = seg + "\r\n\r\n" + crlf(README_SEC.rstrip("\n")) + "\r\n"
    assert s2.startswith(seg[:200])
    save(RM, s2, True)
    print("README 4.203 已追加")

# ---------------- DEV-SUMMARY（带 BOM，尾部追加）----------------
s, bom = load(DV)
if "## 3ej66 m117" in s:
    print("DEV-SUMMARY 已有 3ej66，跳过")
else:
    seg = s.rstrip("\r\n")
    s2 = seg + "\r\n\r\n" + crlf(DEV_SEC.rstrip("\n")) + "\r\n"
    save(DV, s2, True)
    print("DEV-SUMMARY 3ej66 已追加")
