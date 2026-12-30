# -*- coding: utf-8 -*-
"""m302 文档 + 版本。CHANGELOG 无 BOM/CRLF；README 与 DEV-SUMMARY 有 BOM/CRLF。"""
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
    u"## 2026-11-30（拖白条时时间卡/导航卡不再缩放 · m302 开发版）\r\n"
    u"\r\n"
    u"### 需求\r\n"
    u"用户：「左右移动小白条调整地图和组件的比例时，时间小卡片和导航卡片会有布局改变」。\r\n"
    u"追问后确认要**彻底不缩放**：卡片只变宽窄，字号和内部布局完全不动；范围只这两张卡。\r\n"
    u"\r\n"
    u"### 根因：所有字号上限都是「取宽与高的较小者」\r\n"
    u"\r\n"
    u"拖白条只改卡片**宽度**，卡高不变。但旧代码里字号、箭头、读秒圈、天气图标列的尺寸\r\n"
    u"全都有一支「按宽度算」的上限：\r\n"
    u"\r\n"
    u"```\r\n"
    u"min(按高算的值, 按宽算的值)\r\n"
    u"```\r\n"
    u"\r\n"
    u"只要「按宽」那一支是瓶颈，拖白条就会让整张卡连续缩放 —— 用户看到的正是这个。\r\n"
    u"\r\n"
    u"### 逐处改法\r\n"
    u"\r\n"
    u"| 位置 | 旧 | 新 |\r\n"
    u"| --- | --- | --- |\r\n"
    u"| `ClockWidget` 数字大时间 | `max(48sp, min(byW, byH))` | `max(48sp, byH)` |\r\n"
    u"| `ClockWidget.fitDiscreteSize` 挑档 | `needW <= nw && …` | 只按高度 |\r\n"
    u"| `ClockWidget.fitDiscreteSize` 兜底 | `min(base, byH, byW)` | `min(base, byH)` |\r\n"
    u"| `ClockWidget` 盘心大数字 | `min(hh*1.55, innerW/(unit+0.18))` | 只按 `hh`，仅在真的溢出盘外时收 |\r\n"
    u"| `NavPanelView` 描述大字 | `min(0.46·contentH, 0.105·w)` | `0.46·contentH` |\r\n"
    u"| `NavPanelView` 路名/全程 | `min(…, 0.072·w)` / `min(…, 0.070·w)` | 只按 contentH |\r\n"
    u"| `NavPanelView` 读秒圈 | `min(0.40·contentH, 0.135·w, …)` | `0.40·contentH` |\r\n"
    u"| `NavPanelView` 箭头 | `min(0.78·contentH, 0.20·w)` | `0.78·contentH` |\r\n"
    u"\r\n"
    u"### 两处硬阈值跳变\r\n"
    u"\r\n"
    u"1. **导航卡窄列降档**（`LayoutPreset.applyNav`）：宽度低于 300dp 时整张卡从 96dp\r\n"
    u"   压到 68dp、字号全变。拖到临界点来回抖两下能明显看到卡片忽大忽小。\r\n"
    u"   **取消降档** —— 降档原是为「三段式」设的，m300 改成单行三列后 200dp 就能排，\r\n"
    u"   再窄只是文字截断。导航卡高度现在恒为 `NAV_STD_DP`，与宽度彻底解耦。\r\n"
    u"\r\n"
    u"2. **天气图标列消失**（`TimeCardSizing.navLane`）：`width - icon - gap < 190dp` 时\r\n"
    u"   图标列**整块消失**、导航卡瞬间吃满整宽。现在图标列总是保留（只要还画得出来，\r\n"
    u"   下限 6dp），宽度随卡片自然收窄。\r\n"
    u"\r\n"
    u"### 断言\r\n"
    u"\r\n"
    u"有两条旧断言锁的正是被取消的旧行为，按新语义改写（不是放宽，是反过来验）：\r\n"
    u"\r\n"
    u"- `CheckTimeMedia`：「200dp 窄卡必须整宽让给导航卡」→「窄卡**仍保留**图标列」\r\n"
    u"- `TimeCardSizingCheck`：「241px 窄 1dp 就整宽让给」→「241/242px 跨临界点图标列**不翻转**」\r\n"
    u"  并新增「跨临界点导航卡宽度连续（差 <2px，不是整宽突变）」\r\n"
    u"\r\n"
    u"### 验证\r\n"
    u"- 编译 BUILD SUCCESSFUL；装机 Success。\r\n"
    u"- 自检 **301 通过 / 0 失败**；离线 **30 套 / 679 条全绿**。\r\n"
    u"- FATAL/ANR 0。\r\n"
    u"- **像素实测**：白条拖到 620 / 670 两个位置，时钟墨迹高度都是 **150px**（完全一致），\r\n"
    u"  只有卡片宽度不同。改前同一操作字高会从 89px 变到 109px 量级。\r\n"
    u"\r\n"
    u"### 取舍（明确记下来）\r\n"
    u"卡被拖到**很窄**时，「00:00」可能超出可用宽度、两端被裁。用户明确选择了「字号稳定」\r\n"
    u"优先于「窄卡显示完整」—— 字号忽大忽小比窄卡上数字被裁更难受。\r\n"
    u"\r\n"
)

README_LINE = (
    u"2026-11-30 m302：拖白条时时间卡/导航卡彻底不缩放——用户「左右移动小白条调整地图和组件的比例时，"
    u"时间小卡片和导航卡片会有布局改变」，选定「卡片只变宽窄，字号和内部布局完全不动」，范围只这两张卡。"
    u"根因：所有字号/箭头/读秒圈上限都是 min(按高, 按宽)，白条只改宽度、卡高不变，于是只要按宽那支是瓶颈就连续缩放。"
    u"逐处去掉宽度支：数字大时间 max(48sp,byH)、fitDiscreteSize 挑档只按高、盘心大数字只按 hh、"
    u"导航卡三行字/读秒圈/箭头全改 contentH。另取消两处硬阈值跳变：导航卡窄列降档（<300dp 整卡 96→68dp）整个取消、"
    u"天气图标列不再在 190dp 处整块消失（改 6dp 下限）。两条旧断言按新语义反过来验。"
    u"像素实测白条拖到 620/670 两处时钟墨迹都是 150px。自检 301/0、离线 30 套 679 条全绿、crash 0。"
)

DEV_SUMMARY = (
    u"## 3ej210 · m302 拖白条时时间卡/导航卡彻底不缩放\r\n"
    u"\r\n"
    u"**用户原话**：「左右移动小白条调整地图和组件的比例时，时间小卡片和导航卡片会有布局改变」。\r\n"
    u"追问确认：**彻底不缩放**（卡片只变宽窄，字号与内部布局完全不动），范围只这两张卡。\r\n"
    u"\r\n"
    u"### 根因只有一句\r\n"
    u"\r\n"
    u"拖白条只改卡片**宽度**，卡高不变。而旧代码里几乎所有尺寸上限都写成：\r\n"
    u"\r\n"
    u"```java\r\n"
    u"Math.min(按高算的值, 按宽算的值)\r\n"
    u"```\r\n"
    u"\r\n"
    u"只要「按宽」那一支是瓶颈，拖白条就等于在给整张卡做连续缩放。\r\n"
    u"\r\n"
    u"### 改动一览\r\n"
    u"\r\n"
    u"| 位置 | 旧 | 新 |\r\n"
    u"| --- | --- | --- |\r\n"
    u"| 数字大时间 | `max(48sp, min(byW, byH))` | `max(48sp, byH)` |\r\n"
    u"| `fitDiscreteSize` 挑档 | `needW <= nw && …` | 只按高度 |\r\n"
    u"| `fitDiscreteSize` 兜底 | `min(base, byH, byW)` | `min(base, byH)` |\r\n"
    u"| 盘心大数字 | `min(hh*1.55, innerW/(unit+0.18))` | 只按 `hh`（仅真溢出时收） |\r\n"
    u"| 导航卡描述大字 | `min(0.46·contentH, 0.105·w)` | `0.46·contentH` |\r\n"
    u"| 导航卡路名/全程 | `min(…, 0.072·w / 0.070·w)` | 只按 contentH |\r\n"
    u"| 读秒圈 | `min(0.40·contentH, 0.135·w, …)` | `0.40·contentH` |\r\n"
    u"| 转向箭头 | `min(0.78·contentH, 0.20·w)` | `0.78·contentH` |\r\n"
    u"\r\n"
    u"### 两处硬阈值跳变（比连续缩放更刺眼）\r\n"
    u"\r\n"
    u"**① 导航卡窄列降档**：宽度 < 300dp 时整张卡从 96dp 压到 68dp。拖到临界点来回抖，\r\n"
    u"卡片\"啪\"地变矮一截。取消它 —— 降档原是为三段式设的（那时窄列真排不下），\r\n"
    u"m300 改单行三列后 200dp 就能排，再窄只是文字截断。导航卡高度现在恒为 `NAV_STD_DP`。\r\n"
    u"\r\n"
    u"**② 天气图标列消失**：`width - icon - gap < 190dp` 时整块图标列消失、导航卡吃满整宽。\r\n"
    u"现在图标列总是保留（下限 6dp，低于它就真画不出来了），宽度随卡片自然收窄。\r\n"
    u"\r\n"
    u"### 断言必须跟着反过来\r\n"
    u"\r\n"
    u"改完立刻有 2 条断言红：\r\n"
    u"\r\n"
    u"```\r\n"
    u"FAIL 窄卡整宽让给导航卡 | 200dp 卡宽导航卡=156dp\r\n"
    u"FAIL 窄 1dp 就整宽让给导航卡，不留半截图标位\r\n"
    u"```\r\n"
    u"\r\n"
    u"这两条锁的**正是被取消的旧行为**。它们不是\"放宽\"，而是按新语义反过来验：\r\n"
    u"\r\n"
    u"- 「200dp 窄卡必须整宽让」→「窄卡**仍保留**图标列」\r\n"
    u"- 「241px 窄 1dp 就整宽让」→「241/242px 跨临界点图标列**不翻转**」+「宽度连续（差<2px）」\r\n"
    u"\r\n"
    u"第二条新增的那个「连续」断言才是本次改动的核心验收点 —— 它直接防止有人日后\r\n"
    u"把阈值加回来。\r\n"
    u"\r\n"
    u"### 验证\r\n"
    u"\r\n"
    u"- 编译 BUILD SUCCESSFUL；装机 Success。\r\n"
    u"- 自检 **301 / 0**；离线 **30 套 / 679 条全绿**；FATAL/ANR 0。\r\n"
    u"- 像素实测：白条拖到 620 / 670 两处，时钟墨迹高度都是 **150px**（完全一致），\r\n"
    u"  只有卡片宽度不同。改前同一操作字高在 89~109px 间变动。\r\n"
    u"\r\n"
    u"### 取舍\r\n"
    u"\r\n"
    u"卡被拖到很窄时，「00:00」可能两端被裁。这是用户明确选择的：**字号稳定**优先于\r\n"
    u"窄卡显示完整。已写进注释，避免以后有人把它当 bug\"修\"回去。\r\n"
    u"\r\n"
    u"### 教训\r\n"
    u"\r\n"
    u"**「布局会变」通常不是布局代码的问题，是尺寸公式里混进了不该有的维度。**\r\n"
    u"\r\n"
    u"这批改动里没有一处是\"重新排版\"—— 全部是把 `min(按高, 按宽)` 里的「按宽」删掉。\r\n"
    u"一旦某个视觉属性同时吃两个维度，用户拖动其中一个维度时就必然会看到变化，\r\n"
    u"而且这种变化会被描述成\"布局变了\"而不是\"字号变了\"，因为用户看到的是整块视觉重心在动。\r\n"
    u"\r\n"
    u"排查方法：不去读排版代码，而是问\"白条拖动改变的是哪个维度\"（答案是宽度），\r\n"
    u"然后全局搜这个维度参与的所有尺寸计算。这次搜出来的是 8 处。\r\n"
    u"\r\n"
    u"另一个值得记的点：**硬阈值（<300dp 降档、<190dp 隐藏）比连续缩放更刺眼**。\r\n"
    u"连续缩放至少是渐变，用户拖到哪儿看到哪儿；硬阈值会在一个点上突变，\r\n"
    u"在临界点附近来回抖时尤其明显。这次两处硬阈值都改成了连续过渡。\r\n"
    u"\r\n"
)


def main():
    p, text, _ = load("CHANGELOG.md")
    if u"m302 开发版" in text[:400]:
        print("SKIP  CHANGELOG")
    else:
        save(p, CHANGELOG_ENTRY + text, False)
        print("OK    CHANGELOG 插入 m302")

    p, text, _ = load("README.md")
    lines = text.split("\r\n")
    if len(lines) > 1 and lines[1].startswith(u"2026-11-30 m302"):
        print("SKIP  README")
    else:
        lines.insert(1, README_LINE)
        save(p, "\r\n".join(lines), True)
        print("OK    README 第 2 行")

    p, text, _ = load("docs\\DEV-SUMMARY.md")
    if u"3ej210 · m302" in text:
        print("SKIP  DEV-SUMMARY")
    else:
        if not text.endswith("\r\n"):
            text += "\r\n"
        save(p, text + "\r\n" + DEV_SUMMARY, True)
        print("OK    DEV-SUMMARY 追加 3ej210")

    p, text, bom = load("app\\build.gradle")
    old = u'        versionCode 237\r\n        versionName "0.4.0-m301"\r\n'
    new = u'        versionCode 238\r\n        versionName "0.4.0-m302"\r\n'
    if new in text:
        print("SKIP  build.gradle")
    elif old in text:
        save(p, text.replace(old, new, 1), bom)
        print("OK    build.gradle 237/m301 → 238/m302")
    else:
        print("FAIL  build.gradle 版本串未找到")
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
