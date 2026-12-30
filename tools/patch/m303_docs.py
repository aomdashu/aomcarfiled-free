# -*- coding: utf-8 -*-
"""m303 文档 + 版本。CHANGELOG 无 BOM/CRLF；README 与 DEV-SUMMARY 有 BOM/CRLF。"""
import io
import os
import sys

ROOT = r"F:\AI开发\DSH\傲桌面-CarFileD"


def load(rel):
    p = os.path.join(ROOT, rel)
    with io.open(p, "rb") as f:
        raw = f.read()
    bom = raw.startswith(b"\xef\xbb\xbf")
    if bom:
        raw = raw[3:]
    return p, raw.decode("utf-8"), bom


def save(p, text, bom):
    data = text.encode("utf-8")
    if bom:
        data = b"\xef\xbb\xbf" + data
    with io.open(p, "wb") as f:
        f.write(data)


CHANGELOG_ENTRY = (
    u"## 2026-11-30（导航卡与时间卡之间加可拖白条 · m303 开发版）\r\n"
    u"\r\n"
    u"### 需求\r\n"
    u"用户：「导航卡片和时间卡片直接没有小白条可以调整布局」。\r\n"
    u"追问确认：要**新增一条白条**，拖动改两者的高度比例。\r\n"
    u"\r\n"
    u"### 为什么原来没有\r\n"
    u"\r\n"
    u"m250 把导航卡从时间卡内部搬成独立 View 时，**主动丢弃**了宿主与上一格之间那条横缝：\r\n"
    u"导航卡把宿主上沿切走之后，那条缝会横穿导航卡，拖它等于拖一张被盖住的卡。\r\n"
    u"于是从 m250 起，导航卡高度恒为 `NAV_STD_DP=96dp`，没有任何调整入口。\r\n"
    u"\r\n"
    u"### 这次不是把旧缝放回去\r\n"
    u"\r\n"
    u"旧缝语义错乱（它属于行权重体系，跨在两张卡之间）；这次是**新增一条专用白条**，\r\n"
    u"位置在导航卡下沿与时间卡上沿那条真正的视觉缝上，语义是「导航卡占主体高度的比例」。\r\n"
    u"\r\n"
    u"| 项 | 值 |\r\n"
    u"| --- | --- |\r\n"
    u"| prefs 键 | `nav_ratio`（默认 0.34 = 旧版 96dp ÷ 282dp，**升级后观感不变**） |\r\n"
    u"| 取值范围 | 0.20 ~ 0.60 |\r\n"
    u"| grip 哨兵 | `NAV_GRIP_INDEX = -2`（-1 已被竖屏主分隔占用，>=0 是行列缝） |\r\n"
    u"| 命中区 | 标准 `GRIP_REACH_DP`；白条本身 5dp×40dp（比其它缝更显眼，见下） |\r\n"
    u"\r\n"
    u"### 为什么存比例而不是存 dp\r\n"
    u"同一套配置要跨版式用：split 右栏、dash 通高列、portrait 双卡行，宿主那格高度差一倍以上。\r\n"
    u"存 dp 会让「在 split 上刚好的 96dp」到了 dashboard 变成一条缝。\r\n"
    u"\r\n"
    u"### 为什么这条白条**允许**在导航期落盘\r\n"
    u"m250 立的规矩是「导航期间临时几何一律不写回用户配置」。这条白条是例外，理由明确：\r\n"
    u"它**只在导航期间存在**，不落盘等于拖了白拖；而且它改的是「导航卡自身高度」，\r\n"
    u"不是 m250 要保护的那个「底层行权重」。已写进 `Callback.onNavRatioChanged` 注释。\r\n"
    u"\r\n"
    u"### 拖通这条链路上踩的三个坑（都不是猜的，是日志/像素实测）\r\n"
    u"\r\n"
    u"1. **松手不落盘**：`resetGrip()` 之后才去读 `activeGrip`，而 `gripRects` 可能已重建。\r\n"
    u"   改成在 `resetGrip()` **之前**把 `endVertical` / `endIndex` 取成局部变量。\r\n"
    u"2. **命中判定差 36px**：`navGripArea` 用 `r.nav.bottom` 直接算，但那条缝在导航卡\r\n"
    u"   下沿之外。日志实测 `navGrip=[714,241][1270,247]` 而用户点 211 —— 差 30px 打不中。\r\n"
    u"3. **拖高后文字被截**：字号按 `contentH` 长大，但卡宽没变，`39米` 变成 `...米`。\r\n"
    u"   这是 m302「彻底不缩放」在竖向被打破后的副作用，见下节。\r\n"
    u"\r\n"
    u"### m302 副作用修补：字号按实测收缩\r\n"
    u"第一版用系数反推（`colW/2.4/0.62`），实测仍被截 —— 中英混排的实际字宽跟字符数\r\n"
    u"不是线性关系。改成**实测缩放**：按 contentH 设初值 → `measureText` 量真实宽度 →\r\n"
    u"超了就按比例收到刚好放下。代价是每帧多一次 measureText（本 View 本来就要量三次字号）。\r\n"
    u"\r\n"
    u"同时给读秒圈补回一个按宽上限（半径 ≤ 可用宽的 13%）：m302 把宽度钳制全删了，\r\n"
    u"当时导航卡高度恒定看不出来；能拖高之后 `contentH` 可以从 99px 涨到 300px+，\r\n"
    u"圆圈跟着涨到横向吃穿文字列（实测压在「39米」上）。上限只在「又高又窄」时生效。\r\n"
    u"\r\n"
    u"### 验证\r\n"
    u"- 编译 BUILD SUCCESSFUL；装机 Success。\r\n"
    u"- 自检 **301 通过 / 0 失败**；离线 **30 套 / 682 条全绿**（`nav_card_bands` 10→13 条）。\r\n"
    u"- FATAL/ANR 0。\r\n"
    u"- **端到端实测**：拖白条 → 日志 `gi=1 endIndex=-2 moved=true navRatioDrag=0.459` →\r\n"
    u"  prefs 落盘 `nav_ratio=0.45893446` → 重启后仍保持该比例。\r\n"
    u"\r\n"
    u"### 边界\r\n"
    u"白条只在导航卡在场时出现（没导航就没有这张卡，也就没有可调的比例）。\r\n"
    u"拖到上下限会夹住，不会让卡片消失 —— 用户拖到头应该是「到头了」，不是「卡没了」。\r\n"
    u"\r\n"
)

README_LINE = (
    u"2026-11-30 m303：导航卡与时间卡之间新增可拖白条——用户「导航卡片和时间卡片直接没有小白条可以调整布局」。"
    u"m250 当初主动丢弃了那条横缝（会横穿导航卡、语义错乱），这次不是放回旧缝而是**新增专用白条**："
    u"prefs `nav_ratio`（默认 0.34 = 旧 96dp÷282dp，升级后观感不变）、范围 0.20~0.60、grip 哨兵 `NAV_GRIP_INDEX=-2`。"
    u"存比例不存 dp（跨版式宿主高度差一倍以上）。这条白条**允许**在导航期落盘：它只在导航期存在，不落盘等于白拖。"
    u"踩的三个坑都实测过：松手不落盘（resetGrip 后读 activeGrip）、命中差 36px（navGripArea 算错）、"
    u"拖高后文字被截（m302 不缩放的副作用，改成 measureText 实测收缩 + 读秒圈补回按宽上限）。"
    u"端到端实测 gi=1/endIndex=-2/nav_ratio=0.459 落盘且重启保持。自检 301/0、离线 30 套 682 条全绿、crash 0。"
)

DEV_SUMMARY = (
    u"## 3ej211 · m303 导航卡与时间卡之间新增可拖白条\r\n"
    u"\r\n"
    u"**用户原话**：「导航卡片和时间卡片直接没有小白条可以调整布局」。\r\n"
    u"追问确认：新增一条白条，拖动改两者高度比例。\r\n"
    u"\r\n"
    u"### 为什么原来完全没有入口\r\n"
    u"\r\n"
    u"m250 把导航卡从时间卡内部搬成独立 View 时，**主动丢弃**了宿主与上一格之间那条横缝：\r\n"
    u"导航卡把宿主上沿切走之后，那条缝会横穿导航卡，拖它等于拖一张被盖住的卡。\r\n"
    u"从那时起导航卡高度恒为 `NAV_STD_DP=96dp`，用户没有任何调整入口。\r\n"
    u"\r\n"
    u"### 设计要点\r\n"
    u"\r\n"
    u"| 项 | 值 | 理由 |\r\n"
    u"| --- | --- | --- |\r\n"
    u"| prefs 键 | `nav_ratio` 默认 0.34 | = 旧版 96dp ÷ 282dp，**升级后观感不变** |\r\n"
    u"| 范围 | 0.20 ~ 0.60 | 低于 0.20 三行字挤成一团；高于 0.60 时间卡被压没 |\r\n"
    u"| grip 哨兵 | `NAV_GRIP_INDEX = -2` | -1 已被竖屏主分隔占用，>=0 是行列缝 |\r\n"
    u"| 白条尺寸 | 5dp × 40dp | 比其它缝（3dp×29dp）显眼 —— 它是唯一的新操作入口 |\r\n"
    u"\r\n"
    u"**为什么存比例不存 dp**：同一套配置要跨版式用，split 右栏 / dash 通高列 / portrait\r\n"
    u"双卡行的宿主高度差一倍以上。存 dp 会让「在 split 上刚好的 96dp」在 dashboard 变成一条缝。\r\n"
    u"\r\n"
    u"**为什么这条白条允许在导航期落盘**：m250 的规矩是「导航期间临时几何一律不写回」。\r\n"
    u"这条是例外 —— 它**只在导航期间存在**，不落盘等于拖了白拖；而且它改的是导航卡自身\r\n"
    u"高度，不是 m250 要保护的那个「底层行权重」。\r\n"
    u"\r\n"
    u"### 三个坑，全是实测出来的\r\n"
    u"\r\n"
    u"**① 松手不落盘**\r\n"
    u"`resetGrip()` 之后才去读 `activeGrip`，而 `gripRects` 可能已重建，判据失效。\r\n"
    u"改成在 `resetGrip()` 之前把 `endVertical` / `endIndex` 取成局部变量。\r\n"
    u"\r\n"
    u"**② 命中判定差 36px**\r\n"
    u"`navGripArea` 用 `r.nav.bottom` 直接算缝的位置，但那条缝在导航卡下沿**之外**。\r\n"
    u"第一次点屏幕上看到的缝，日志是 `gi=-1`（没命中）：`navGrip=[714,241][1270,247]`\r\n"
    u"而手指在 211，差 30px。修好后同一动作日志变成 `gi=1 endIndex=-2 moved=true`。\r\n"
    u"\r\n"
    u"**③ 拖高之后文字被截**\r\n"
    u"字号按 `contentH` 长大，但卡宽没变，`39米` 变成 `...米`。这是 m302「彻底不缩放」\r\n"
    u"在竖向被打破后的副作用 —— 当时导航卡高度恒定，`contentH` 是个小常数，看不出来。\r\n"
    u"\r\n"
    u"修法第一版用系数反推（`colW/2.4/0.62`），实测仍被截：中英混排的实际字宽跟字符数\r\n"
    u"不是线性关系（`39米` 里 `米` 全角、`39` 半角）。改成**实测缩放**后准确：\r\n"
    u"按 contentH 设初值 → `measureText` 量真实宽度 → 超了就按比例收到刚好放下。\r\n"
    u"\r\n"
    u"同时给读秒圈补回一个按宽上限（半径 ≤ 可用宽 13%）：m302 把宽度钳制全删了，\r\n"
    u"能拖高之后 `contentH` 从 99px 涨到 300px+，圆圈横向吃穿文字列（实测压在 `39米` 上）。\r\n"
    u"上限只在「又高又窄」时生效，不是常态缩放。\r\n"
    u"\r\n"
    u"### 验证\r\n"
    u"\r\n"
    u"- 编译 BUILD SUCCESSFUL；装机 Success。\r\n"
    u"- 自检 **301 / 0**；离线 **30 套 / 682 条全绿**（`nav_card_bands` 10→13 条）；FATAL/ANR 0。\r\n"
    u"- 端到端：拖白条 → `gi=1 endIndex=-2 moved=true navRatioDrag=0.459` →\r\n"
    u"  prefs `nav_ratio=0.45893446` → 重启后保持该比例。\r\n"
    u"\r\n"
    u"### 教训\r\n"
    u"\r\n"
    u"**「加一条白条」听起来是 UI 活，实际是一次几何贯通。**\r\n"
    u"\r\n"
    u"这条链路是：白条位置（LayoutPreset 算）→ 命中判定（SlotGrid 的 inDivider）→\r\n"
    u"拖动换算（分母要用宿主高度，不能用整屏）→ 松手落盘（要绕开 navTransient）→\r\n"
    u"重算高度（NavigationLayoutPolicy）→ 卡片内部重排（NavPanelView）。\r\n"
    u"六段任何一段错，表现都是「拖了没反应」—— 而这六种\"没反应\"长得一模一样。\r\n"
    u"\r\n"
    u"这次是靠**逐段打日志**定位的：DOWN 打 `gi` 看有没有命中，UP 打 `endIndex` 看\n"
    u"分流对不对，最后 `run-as cat shared_prefs` 看有没有落盘。三段日志一次就分清了\r\n"
    u"三种失败 —— 光看屏幕根本分不出是没命中、没分流、还是没落盘。\r\n"
    u"\r\n"
    u"另外一个值得记的：**m302 的「彻底不缩放」在竖向维度被打破后，反过来把内容挤坏了。**\r\n"
    u"任何\"某维度不参与计算\"的决定，都隐含\"另一个维度也不会突然大变\"的假设。\r\n"
    u"m303 让高度可变，那个假设就没了 —— 于是得把宽度重新请回来，但只作为**上限**、\r\n"
    u"不作常态缩放。这种\"看起来在撤销上一版\"的修补，其实是在补上一版漏掉的约束。\r\n"
    u"\r\n"
)


def main():
    p, text, _ = load("CHANGELOG.md")
    if u"m303 开发版" in text[:400]:
        print("SKIP  CHANGELOG")
    else:
        save(p, CHANGELOG_ENTRY + text, False)
        print("OK    CHANGELOG 插入 m303")

    p, text, _ = load("README.md")
    lines = text.split("\r\n")
    if len(lines) > 1 and lines[1].startswith(u"2026-11-30 m303"):
        print("SKIP  README")
    else:
        lines.insert(1, README_LINE)
        save(p, "\r\n".join(lines), True)
        print("OK    README 第 2 行")

    p, text, _ = load("docs\\DEV-SUMMARY.md")
    if u"3ej211 · m303" in text:
        print("SKIP  DEV-SUMMARY")
    else:
        if not text.endswith("\r\n"):
            text += "\r\n"
        save(p, text + "\r\n" + DEV_SUMMARY, True)
        print("OK    DEV-SUMMARY 追加 3ej211")

    p, text, bom = load("app\\build.gradle")
    old = u'        versionCode 238\r\n        versionName "0.4.0-m302"\r\n'
    new = u'        versionCode 239\r\n        versionName "0.4.0-m303"\r\n'
    if new in text:
        print("SKIP  build.gradle")
    elif old in text:
        save(p, text.replace(old, new, 1), bom)
        print("OK    build.gradle 238/m302 → 239/m303")
    else:
        print("FAIL  build.gradle 版本串未找到")
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
