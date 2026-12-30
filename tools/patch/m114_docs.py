# -*- coding: utf-8 -*-
"""m114 文档：CHANGELOG 头条 + README §4.200 + DEV-SUMMARY 3ej63。

文档一律「原文 + 新增」，不做覆盖式重写（m102 事故）。
"""
import os

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))


def load(rel):
    p = os.path.join(ROOT, rel)
    b = open(p, 'rb').read()
    bom = b.startswith(b'\xef\xbb\xbf')
    if bom:
        b = b[3:]
    return p, b.decode('utf-8').replace('\r\n', '\n'), bom


def save(p, s, bom):
    open(p, 'wb').write((('\ufeff' if bom else '') + s.replace('\n', '\r\n')).encode('utf-8'))


CHANGELOG = """## 2026-11-16（日间模式改用黑字 · m114 发布）

- 需求：「日间模式使用黑色字体，保证可见性」。
- 日间三档文字从「近黑 / 中灰 / 灰」收到纯黑 + 两级深灰：`DAY_TEXT #000000`、`DAY_TEXT_DIM #2A2A2A`、`DAY_TEXT_FAINT #444444`（原 `#181818` / `#555555` / `#777777`）。根因不是色值选浅了，而是**卡片本身是半透明白雾**：组件透明度 40% 时卡片压不住浅壁纸，`#181818 + alpha` 叠出来就是中灰，日期行、歌词下一句、地图位提示最先化开，时钟大数字也只剩灰。
- 新增 `Ui.ink(color, nightAlpha, dayAlpha)`：日间不吃 alpha 洗淡，直接给实色档；夜间原样保留调用方的 alpha（黑底白话的原比例成立）。接入 7 处：表盘大数字 `0.70→1.0`、表盘日期 `0.62→0.88`、micro 日期 `0.86→1.0`、歌词前后句 `0.45→0.78`、时间卡加号 `0.34→0.55`、空位加号 `0.70→0.85`、播放键禁用态 `0.55→0.80`。
- 新增 `Ui.nightPalette()`（`applyNightPalette` 落标记）与 `DAY_TEXT*` 三个常量，自检可断言；`Ui.paint` 的「用户自选文字颜色」加日间兜底 `ensureDayInk()`：亮度 > 140 的浅色在日间回到纯黑 —— 白字压浅卡等于没字，其余（深色 / 强调色）原样保留。
- 顺带修一处旧账：`garden/GardenView` 的时间、日期、歌词、右列小字原本取 `Ui.TEXT`，日间等于「近黑压暗壁纸」，负一屏整页发黑看不清；改取 `GardenTone` 的固定亮色（与负一屏卡片同一口径），昼夜都不再翻，与「白天也保持深色卡片」的既定设计一致。
- 验证：离线 **18 套 517/0**（本轮没有新增离线套件 —— 颜色计算依赖 `Color.argb`，android.jar 桩跑不了，改由装机自检覆盖）；装机自检 **147/0**（+3：日间主文字是纯黑、三档亮度递减且弱化 < `#808080`、`ink()` 日间给纯黑而不是 40% 灰）；crash 空。像素取证（`shots/m114/m114_evidence.png`、`m114_zoom.png`）：同一机位日间「区域最暗墨色」时钟 **66→0**、日期 **85→42**、地图提示 **119→68**、歌词侧句 **70→32**、歌词主句 **24→0**；夜间截图与 m113 观感一致（三档夜间色值未动）。
- 边界：应用抽屉里的图标名仍是「墙上的亮字 + 暗柔边」（`AppGridView.NAME_ON_WALL`），不跟日间黑字 —— 那一页的背景是壁纸原图、没有浅色卡片承托，改成黑字在暗壁纸上会反向隐形；抽屉顶部四个页签因为走 `Ui.TEXT` 已自动变成深色字。
- 交付 `dist/legacy-home-m114-release.apk` 543410 B / `795efc5be8c828d1c081` / code 106 / `0.4.0-m114`，单 dex + V1/V2；m113 及更早包哈希未变。

"""

README = """
### 4.200 m114（2026-11-16，日间模式改用黑字）

**需求**：「日间模式使用黑色字体，保证可见性」。

**为什么原来会看不清**

日间三档文字原本是 `#181818 / #555555 / #777777`，看上去已经是「深色字」，但卡片不是实色白卡：组件透明度默认 40%，`0xFFEDEDED` 以 40% 压在浅壁纸上得到的是一层「半透明白雾」，再往上叠 `#181818` 配 0.4~0.7 的 alpha，出来就是中灰。车机一米视距下，日期行、歌词下一句、地图位那行「点一下打开 …」最先糊掉，表盘大数字也只剩灰。

| 位置 | 之前 | 现在（日间） |
|---|---|---|
| 主文字 `Ui.TEXT` | `#181818` | **`#000000`** |
| 次级 `Ui.TEXT_DIM` | `#555555` | `#2A2A2A` |
| 弱化 `Ui.TEXT_FAINT` | `#777777` | `#444444` |
| 表盘大数字 | `TEXT × 0.70` | `TEXT × 1.0` |
| 表盘日期 | `TEXT × 0.62` | `TEXT × 0.88` |
| 歌词前后句 | 歌词色 × 0.45 | 歌词色 × 0.78 |

**怎么做的**

- 调色板层：`Ui.applyNightPalette` 的日间分支改用 `DAY_TEXT / DAY_TEXT_DIM / DAY_TEXT_FAINT` 三个常量，并落 `nightPalette` 标记（`Ui.nightPalette()`）。
- 绘制层：新增 `Ui.ink(color, nightAlpha, dayAlpha)` —— 夜间保持调用方原来的 alpha，日间换成实色档。接入 7 处（表盘数字/两处日期/歌词侧句/两处加号/播放键禁用态）。这样「夜间观感逐像素不变」是结构保证，不是逐个核对出来的。
- 用户自选色：`Ui.paint` 的 `applyTextOverride` 加 `ensureDayInk()` —— 用户把「组件样式 → 文字颜色」调成白色后切日间，白字压浅卡等于没字，亮度 > 140 的一律回黑；深色与强调色照旧。

**顺带修的旧账：负一屏**

`garden/GardenView` 的时间、日期、歌词、右列小字原本取 `Ui.TEXT`。负一屏是「永远深色」的一页（卡片恒取 `GardenTone` 夜间材质，用户 2026-11-12 要求「白天也保持深色卡片」），内容直接压在壁纸上 —— 日间取 `Ui.TEXT` 就是**近黑压暗壁纸**，整页时间/歌词几乎看不见。这一轮把这些画笔改到 `GardenTone.TEXT / TEXT_DIM`，与卡片同一口径，昼夜都不再翻。之前没人报，是因为验收截图都在夜间模式拍的。

**验证**：离线 **18 套 517/0**（无新增套件：颜色计算依赖 `Color.argb`，android.jar 是抛 `Stub!` 的桩，离线跑不了，这一层交给装机自检）；装机自检 **147/0**（+3：日间主文字纯黑、三档亮度递减且弱化 < `#808080`、`ink()` 日间返回纯黑而非 40% 灰）；crash 空。像素取证 `shots/m114/m114_evidence.png`（2×2：改前日间 / 改后日间 / 夜间 / 自检 147/0）与 `m114_zoom.png`（右列 1:1 三档对照）：同一机位「区域最暗墨色」时钟 **66→0**、日期 **85→42**、地图提示 **119→68**、歌词侧句 **70→32**、歌词主句 **24→0**。

**边界**：应用抽屉的图标名（`AppGridView.NAME_ON_WALL`）仍是亮字 + 暗柔边 —— 那一页没有浅色卡片承托，背景是壁纸原图，改成黑字在暗壁纸上会反向隐形；抽屉顶部四个页签走 `Ui.TEXT`，已随之变成深色字。负一屏因此**不参与**日间黑字（它是常暗页）。

**交付**：`dist/legacy-home-m114-release.apk` 543410 B / `795efc5be8c828d1c081` / code 106 / `0.4.0-m114`，单 dex + V1/V2；m113 及更早包哈希未变。

"""

DEV = """## 3ej63 m114（2026-11-16，日间模式改用黑字）

### 1. 需求与判断

「日间模式使用黑色字体，保证可见性」。先取证再改：`shots/m114/a_before_day.png` 是 m113 的日间桌面（相同机位、相同壁纸），时钟大数字 `#181818×0.70`、日期 `#555555`、歌词侧句 `歌词色×0.45`，压在 40% 透明卡片上全是灰。

关键判断：**这不是「色值选浅了」，是「卡片是半透明白雾」**。组件透明度默认 40%，浅色卡片压不住浅壁纸，任何「近黑 + alpha」都会退化成灰。所以只调三档基色不够，还得把「文字专用的 alpha」在日间换成实色 —— 否则同一个 `#000000` 配 0.45 仍然是 45% 的黑。

### 2. 改动

- `ui/Ui.java`：新增 `DAY_TEXT (#000000) / DAY_TEXT_DIM (#2A2A2A) / DAY_TEXT_FAINT (#444444)` 与 `nightPalette` 标记、`Ui.nightPalette()`、`Ui.ink(color, nightAlpha, dayAlpha)`；`applyNightPalette` 日间分支改用常量；`applyTextOverride` 加 `ensureDayInk()`（亮度 > 140 的浅色在日间回黑）。
- `widget/ClockWidget.java`：表盘大数字 `0.70→1.0`、表盘日期 `0.62→0.88`、micro 日期 `0.86→1.0`。
- `widget/LyricWidget.java`：前后句 `0.45→0.78`。
- `widget/TimeAppSlots.java`、`widget/EmptySlotView.java`、`widget/MediaControls.java`：三处「弱化图形/禁用态」按同一口径抬到 0.55 / 0.85 / 0.80。
- `garden/GardenView.java`：时间/日期/歌词/右列小字从 `Ui.TEXT` 改到 `GardenTone.TEXT / TEXT_DIM`（负一屏常暗，见下）。
- `SelfCheckActivity`：新增 `checkDayInk()` 三条断言。

### 3. 为什么负一屏要反向改

`garden/GardenView` 原来取 `Ui.TEXT`：**夜间**那恰好是亮字（`#F0F0F0`），压在暗壁纸上看得很清楚，所以历次验收截图（都在夜间模式拍的）都没问题；**日间** `Ui.TEXT` 是 `#181818`，同一句歌词就变成「近黑压暗壁纸」。负一屏的设计口径是「永远深色」（卡片材质 `GardenTone` 恒取夜间色，用户 2026-11-12 明确要求白天也保持深色卡），壁纸上的文字本来就该跟卡片一样取固定亮色，`garden/GardenDockSlots` 的注释里甚至已经写过「白色主题下用 `Ui.TEXT`（近黑）会隐形」。这一轮把它改到 `GardenTone`，昼夜都不再翻，顺便把这条旧账清掉。

### 4. 验证

- 离线 **18 套 517/0**：本轮没有新增套件。颜色计算的出口是 `Color.argb`，`android.jar` 里是抛 `Stub!` 的桩，离线跑不了；不为了凑数写一条「扫描源码文本里有 #000000」的假断言。
- 装机自检 **147/0**（+3）：`checkDayInk()` 先把模式真的切到日间、走一遍 `Ui.applyTheme`，断言 ① `Ui.TEXT == DAY_TEXT == #000000`；② `DIM < FAINT < #808080`；③ `Ui.ink(TEXT, 0.40, 1.0) == #000000` 且不等于 `alpha(TEXT, 0.40)`（证明日间不洗淡），跑完把模式原样还原（截图里出来仍是原模式）。
- 像素取证：`InkGrid` 量「区域最暗像素」（文字只占区域一小部分，平均值会被背景吃掉，最暗像素才是墨色本身）。同一机位日间：时钟 66→0、日期 85→42、地图提示 119→68、歌词侧句 70→32、歌词主句 24→0。
- 夜间回归：同一套灯光与壁纸下，m114 夜间截图与 m113 观感一致 —— 三档夜间色值与所有 `nightAlpha` 分支都没动，`ink()` 在夜间返回的就是原来的 `alpha(color, nightAlpha)`。

### 5. 交付与状态

`dist/legacy-home-m114-release.apk` 543410 B / `795efc5be8c828d1c081`（SHA256 `795efc5be8c828d1c081fb1d7e9d682f95e6fbdca2a9dc8ae022e187f3a825dd`）/ code 106 / `0.4.0-m114`，单 dex + V1/V2。包体 +592 B（相对 m113），全是代码。

取证期间切过昼夜模式（自检 `checkDayInk` 也会切），跑完都还原到原来的夜间模式；桌面布局、壁纸、字体设置均未改动。

"""

# ---- CHANGELOG：头条插入（文件无 BOM）----
p, s, bom = load("CHANGELOG.md")
if "日间模式改用黑字 · m114" in s:
    print("SKIP  CHANGELOG.md")
else:
    s = CHANGELOG + s
    save(p, s, bom)
    print("APPLY CHANGELOG.md")

# ---- README：追加 §4.200（带 BOM）----
p, s, bom = load("README.md")
if "### 4.200 m114" in s:
    print("SKIP  README.md")
else:
    if not s.endswith("\n"):
        s += "\n"
    s = s + README
    save(p, s, bom)
    print("APPLY README.md")

# ---- DEV-SUMMARY：追加 3ej63（带 BOM）----
p, s, bom = load("docs/DEV-SUMMARY.md")
if "## 3ej63 m114" in s:
    print("SKIP  docs/DEV-SUMMARY.md")
else:
    if not s.endswith("\n"):
        s += "\n"
    s = s + DEV
    save(p, s, bom)
    print("APPLY docs/DEV-SUMMARY.md")

print("done")
