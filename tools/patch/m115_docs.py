# -*- coding: utf-8 -*-
"""m115 文档：CHANGELOG 头条 + README §4.201 + DEV-SUMMARY 3ej64。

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


CHANGELOG = """## 2026-11-16（导航卡接管最小模式时间卡 · m115 发布）

- 需求：「导航卡片和最小模式时间卡片冲突 @image，最小模式左边尽可能保留导航卡片，右边看情况保留天气图标」。
- 冲突有两层，都只在数字档（净高 < 106dp 的最小模式）成立：① **几何层** —— 时间卡不论有没有导航都按「时钟 0.68 宽 + 整体缩到 0.5」测量，导航卡被塞进左侧三分之一再缩一半，转向 / 当前道路 / 时间·预计到达三段糊成一坨小字，右侧还硬占着天气图标位；② **叠字层** —— 摘要行（日期 · 天气）是贴卡底画的固定槽位，导航卡按整卡高度排，两者落在同一片像素上。
- 新口径：导航进行中且是数字档 → `navCompact`。时钟盒吃满整卡（`height - navSpace`）、按真实像素绘制（不再 0.5 缩放）；宽度交给新的纯函数 `TimeCardSizing.navLane()` 分配 —— 只有「卡宽 − 图标列 ≥ 190dp」时才在右侧留 48dp 图标列（+8dp 缝），否则整宽给导航卡；同一状态下摘要行 alpha 归零（导航下段本来就有时间与预计到达）。
- 190dp 是导航卡的可读下限：中段「当前道路胶囊 + 全程剩余」、下段「时间 + 预计到达」都是左右两端撑开的排法，再窄就互相截断。图标列上限 48dp、比例 0.18，都是 720p 车机上量出来的观感值。
- 进出导航要重排：广播每秒一条，`TimeStage` 订阅 `NavCardStore.addListener`，只在 `active()` 与上次采用的 `navCompact` 不一致时 `requestLayout()`；导航结束靠 `EXPIRE_PING`（5.25s）那条补通知把几何切回来。
- 验证：离线 **18 套 524/0**（`timecardsizing` +7：最小档整宽让位 / 宽卡 56dp 图标列 / 两段正好铺满 / 242dp 压线 / 241dp 让位 / 零宽 / 密度非法兜底）；装机自检 **151/0**（+4：最小档导航优先占宽、宽卡才留图标列、320dp 留图标且导航卡达 190dp、200dp 整宽让位）；crash 空。实机 2×2（`shots/m115/m115_evidence.png`，同一张 396×124 的最小卡同机位）：A m114 导航卡缩在左上、大云图标占右、日期行压底；B m115 导航卡占满整卡、三段清楚；C 把地图缝拖小让右栏到 777px 后导航在左、天气图标保留在右；D 导航结束 7s 后恢复「数字时钟 + 天气图标 + 日期行」。
- 边界：卡高低于 44dp 时整卡本来就收起（`MIN_HEIGHT_DP`），本轮不动；底端导航胶囊 / 应用格子的高度已含在 `navSpace` 里，从导航卡高度中扣除，两者不重叠。盘档（净高 ≥ 106dp）本来就是全宽不缩放，几何未改。
- 交付 `dist/legacy-home-m115-release.apk` 544707 B / `c244a4b1a6384148a770` / code 107 / `0.4.0-m115`，单 dex + V1/V2；m114 及更早包哈希未变。

"""

README = """
### 4.201 m115（2026-11-16，导航卡接管最小模式时间卡）

**需求**：「导航卡片和最小模式时间卡片冲突，最小模式左边尽可能保留导航卡片，右边看情况保留天气图标」。

**冲突长什么样**

最小模式（净高 64~105dp 的数字档）本来是「左数字时钟 + 右天气图标 + 卡底一行日期」的排法。导航一来，这张卡的 `ClockWidget` 整块换成导航卡，但几何还是数字档那套：时钟只占 0.68 卡宽、再整体缩到 0.5 —— 导航卡于是被塞进左侧三分之一、字号砍半，转向箭头 / 16 米 / 无名道路 / 限速圈 / 时间 / 预计到达挤成一小坨糊字；右边 32% 还固定留给天气图标。

同时，摘要行是**贴卡底的固定槽位**（`summaryTop = height - 30dp`），导航卡却按整卡高度分三段（`0.5h / 0.238h / 0.262h`），两者直接叠字 —— 截图里日期行就压在「预计到达」那一行上。

**怎么改**

| 位置 | 数字档 · 无导航 | 数字档 · 导航中（现在） |
|---|---|---|
| 时钟宽度 | `0.68 × 卡宽` | `navLane()`：留得出图标列就 `卡宽 − 图标列`，留不出就整宽 |
| 时钟高度 | `min(0.64×卡宽, 卡高 − 底端带)` | `卡高 − 底端带`（吃满） |
| 时钟缩放 | `0.5` | `1.0` |
| 天气图标 | 固定占右 32% | 仅当图标列留得出时显示 |
| 摘要行（日期 · 天气） | 贴卡底显示 | alpha 归零（导航下段已有时间 / 预计到达） |

- `TimeCardSizing.navLane(width, density, out)`：纯函数，`icon = min(48dp, 0.18 × 卡宽)`、`gap = 8dp`；`卡宽 − icon − gap ≥ 190dp` 才留图标列，否则 `clockWidth = 卡宽`。返回的 `Lane` 是复用实例，测量期零分配。
- 为什么门槛是 190dp：导航卡中段是「当前道路胶囊（左）+ 全程剩余（右）」、下段是「时间（左）+ 预计到达（右）」,都是两端撑开的排法；低于 190dp 时胶囊先被截断，再低就是两个数字打架。720p 上一主2卡右栏 215dp 刚好够导航卡、不够「导航 + 图标」，所以那一档图标主动让位 —— 这正是用户说的「左边尽可能保留导航卡片」。
- 重排时机：`TimeStage` 订阅 `NavCardStore.addListener(stage.navPing)`，`navPing` 只比较 `active()` 与上次测量采用的 `navCompact`，翻转才 `requestLayout()`。广播每秒一条，但每秒都会 `notifyUi`，不比较就会变成「导航期间每秒重排一次」。导航结束没有新广播，靠 `NavCardStore` 的 `EXPIRE_PING`（最后一条广播 + 5.25s）补一次通知把几何切回去。
- 目标高度从 `geometry.clockHeight` 换成 `height - navSpace`：底端导航胶囊 / 应用格子仍然占着卡底那一条，导航卡不能画到它们身上。`navSpace` 是 `TimeCardSizing` 已经算好的量，直接复用。

**验证**：离线 **18 套 524/0**（`timecardsizing` 从 84 涨到 91，新增 7 条 `navLane` 用例：396px 最小档整宽让位、800px 留 56dp 图标列、两段相加正好铺满、242dp 压线留出 190dp 导航卡、241dp 差 1dp 让位、零宽不出负值、密度传 0 按 1 兜底）；装机自检 **151/0**（+4：最小档导航优先占宽 ≥ 55% 卡宽、宽卡才留图标列、320dp 留图标且导航卡仍 ≥ 190dp、200dp 整宽让位）；crash 空。

实机 2×2（`shots/m115/m115_evidence.png`，A/B 是同一张 396×124 的最小卡、同一壁纸、同一注入数据）：

- **A（m114）**：导航卡缩在左上角，16 米 / 无名道路 / 02:07 / 预计 02:15 到达全挤成小字；右侧一个大天气云图标；底部日期行压在导航区域上。
- **B（m115）**：导航卡占满整卡宽度，三段清楚（16 米 / 无名道路、机动车道 / 还有 3 个 · 1.8 公里、02:08 / 预计 02:16 到达）；图标与日期行主动让位。
- **C（拖宽右栏到 777px）**：导航卡在左、天气云图标保留在最右，两者不重叠 —— 「看情况保留」的正例。
- **D（导航结束 7s）**：恢复 02:10 数字时钟 + 天气云 + 「11月16日 周一 / 阴 · 13°」日期行，没有留下导航几何。

**边界**：卡高低于 44dp 时整卡本来就收起（`TimeCardSizing.MIN_HEIGHT_DP`），导航卡也无从显示，本轮不动这条；盘档（净高 ≥ 106dp）本来就是全宽不缩放、摘要行在时钟盒下方，不存在冲突，几何一行未改。

**交付**：`dist/legacy-home-m115-release.apk` 544707 B / `c244a4b1a6384148a770` / code 107 / `0.4.0-m115`，单 dex + V1/V2；m114 及更早包哈希未变。

"""

DEV = """## 3ej64 m115（2026-11-16，导航卡与最小模式时间卡冲突）

### 1. 需求与现场

「导航卡片和最小模式时间卡片冲突，最小模式左边尽可能保留导航卡片，右边看情况保留天气图标」。用户给的截图里，一张 396×124 的最小卡上同时出现三样东西：左上角缩成一小坨的导航卡、右侧的大天气云、底部的日期行。

先复现：`TimeCard` 在数字档把 `clock` 量成 `0.68 × 卡宽`、缩放 `0.5`，而 `ClockWidget` 的导航场景按自己的 `getWidth()/getHeight()` 画三段式 —— 于是导航卡是在一块 256×124 的画布上排完再缩一半，视觉上只有 128px 宽。右边那块 `weather` 固定拿 32% 宽、`iconOnly` 画满方形；摘要行则是 `TimeCardSizing` 给的贴底槽位（`height − 30dp`），与导航卡的下段落在同一片像素。

### 2. 改动

- `data/TimeCardSizing.java`：新增 `NAV_MIN_CLOCK_DP=190 / NAV_ICON_MAX_DP=48 / NAV_ICON_RATIO=0.18 / NAV_ICON_GAP_DP=8`、`Lane` 结果类与纯函数 `navLane(width, density, out)`。
- `card/TimeCard.java`：
  - `TimeStage` 新增 `lane`、`navCompact`、`clockBoxW/H`、`navPing` 字段；
  - `onMeasure` 里 `navCompact = NavCardStore.active(ctx) && !geometry.dial`，随后 `clockWidth/clockHeight` 三分支（盘档全宽 / 导航态 `navLane` + 吃满高度 / 数字档 0.68 缩半），并把结果存进 `clockBoxW/H`；
  - `onLayout` 改用 `clockBoxW/H`（原来在 onLayout 里按 0.68 重算一遍，等于两处口径），`contentScale` 对导航态取 1；
  - `weather` 的 alpha 增加 `clockWidth < width` 条件（导航卡把整宽占掉时图标位宽度为 0）；`summary` 在导航态 alpha 归零；
  - `onAttachedToWindow / onDetachedFromWindow` 注册与注销 `NavCardStore.addListener(stage.navPing)`。
- `tools/checks/TimeCardSizingCheck.java`：+7 条 `navLane` 断言。
- `SelfCheckActivity`：新增 `checkTimeCardNavLane()` 4 条断言，在 `checkTimeCardViews()` 之后调用。

### 3. 两个容易踩的点

**重排时机**：只在 `ClockWidget` 里重绘是不够的 —— 导航开始/结束时卡尺寸没变，`TimeStage` 不会重新 `onMeasure`，几何就停在原来的 0.68/0.5 上。这正是「冲突」表现得那么明显的原因：导航卡是在数字档几何里被画出来的。所以必须让容器自己感知导航态翻转。`navPing` 只比 `active()` 与上次采用的 `navCompact`，避免每秒广播都触发一次整卡重排（广播 `notifyUi()` 是每秒一次的）。

**摘要行**：`summaryTop` 在数字档是 `height − (8 + 22)dp` 的贴底槽位，跟导航卡下段天然重合。导航态直接 alpha 归零，而不是把摘要往上挪 —— 卡就那么高，挪到哪儿都还是和导航卡抢同一片像素；导航下段自带「当前时间 + 预计到达」，日期与天气在这张卡上已经不是首要信息。

### 4. 验证

- 离线：**18 套 524/0**，`timecardsizing` 84 → 91。用例含 242dp / 241dp 那一对压线断言（差 1dp 就从「留图标列」翻成「整宽让位」），以及零宽、密度非法两个兜底。
- 装机自检：**151/0**（m114 是 147），新增 4 条全部与 `navLane` 走同一个函数；自检环境没有真实导航广播，所以这一组不构造 `TimeCard`，避免写「伪导航态」的假断言。
- 实机 2×2（`shots/m115/m115_evidence.png`）：同一张 396×124 的最小卡、同一壁纸、同一组注入数据。A 是 m114（导航卡缩在左上 + 大云图标 + 日期行压底），B 是 m115（导航卡占满、三段清楚）。C 是把地图缝拖到 0.36 让右栏到 777px，导航卡在左、天气图标保留在右。D 是导航结束 7s 后的恢复态（数字时钟 + 天气 + 日期行）。
- 注入方式照旧：`am broadcast -a AUTONAVI_STANDARD_BROADCAST_SEND`，10001 给转向/距离/道路/剩余，60073 给灯态；取证前 `am force-stop com.autonavi.amapauto`，否则高德自己的广播会盖掉注入值。

### 5. 交付与状态

`dist/legacy-home-m115-release.apk` 544707 B / `c244a4b1a6384148a770`（SHA256 `c244a4b1a6384148a77053181cc91d27134714867b0460b001e642506cf8031a`）/ code 107 / `0.4.0-m115`，单 dex + V1/V2。包体 +1297 B（相对 m114），全是代码。

取证期间为了做出「最小模式」把时间卡行高拖到 124px、把地图缝拖到 0.36/0.68，跑完已还原：`split_row_w_l` 整键删除（回到时间 1.6 / 媒体 1.0 的默认权重）、`layout_ratio_l` 回 0.68，桌面停在夜间模式、前台。`tools/patch/m115_apply.py` 复跑 0 applied（插入类改用 probe 判据，替换类判 old —— 上一轮把「new 里含 old 的锚点」写进脚本，导致重复插入）。

"""

# ---- CHANGELOG：头条插入（文件无 BOM）----
p, s, bom = load("CHANGELOG.md")
if "导航卡接管最小模式时间卡 · m115" in s:
    print("SKIP  CHANGELOG.md")
else:
    s = CHANGELOG + s
    save(p, s, bom)
    print("APPLY CHANGELOG.md")

# ---- README：追加 §4.201（带 BOM）----
p, s, bom = load("README.md")
if "### 4.201 m115" in s:
    print("SKIP  README.md")
else:
    if not s.endswith("\n"):
        s += "\n"
    s = s + README
    save(p, s, bom)
    print("APPLY README.md")

# ---- DEV-SUMMARY：追加 3ej64（带 BOM）----
p, s, bom = load("docs/DEV-SUMMARY.md")
if "## 3ej64 m115" in s:
    print("SKIP  docs/DEV-SUMMARY.md")
else:
    if not s.endswith("\n"):
        s += "\n"
    s = s + DEV
    save(p, s, bom)
    print("APPLY docs/DEV-SUMMARY.md")

print("done")
