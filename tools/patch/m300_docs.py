# -*- coding: utf-8 -*-
"""m300 文档 + 版本。CHANGELOG 无 BOM/CRLF；README 与 DEV-SUMMARY 有 BOM/CRLF。"""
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
    u"## 2026-11-30（导航卡改单行三列：左大箭头 / 中三行文本 / 右放大红绿灯 · m300 开发版）\r\n"
    u"\r\n"
    u"### 需求\r\n"
    u"用户：「删除导航卡片箭头下的胶囊地点和分隔线，将红路灯下的距离提示移动到\r\n"
    u"路标文本下排成三段式，左边大箭头，适当放大红绿灯」。\r\n"
    u"\r\n"
    u"### 版式\r\n"
    u"\r\n"
    u"```\r\n"
    u"旧（两行两带）\r\n"
    u"  上段  [箭头] [39米 / 锡拉胡同]           [读秒圈]\r\n"
    u"  ─────── 分隔线 ───────\r\n"
    u"  中段  [◦ 锡拉胡同胶囊] ............... [2.5公里]\r\n"
    u"\r\n"
    u"新（单行三列）\r\n"
    u"  [ 大箭头 ]  [ 39米 锡拉胡同 ]  [ 红绿灯读秒圈（放大）]\r\n"
    u"              [ 2.5公里       ]\r\n"
    u"```\r\n"
    u"\r\n"
    u"删除：分隔线、当前道路胶囊（连同左侧圆点）。\r\n"
    u"把 `2.5公里` 从「读秒圈那一行的右端」移到中间列第三行。\r\n"
    u"\r\n"
    u"### 为什么 `2.5公里` 该跟路名在一起\r\n"
    u"它和「下一道路名」是同一类信息（这条路还要走多远），竖排贴在一起读起来是一条句子。\r\n"
    u"旧版把它放在读秒圈下面的右端，等于让它与「红绿灯还剩几秒」共用一行 —— 那是两件\r\n"
    u"完全不相干的事。\r\n"
    u"\r\n"
    u"### 几何\r\n"
    u"\r\n"
    u"| | 旧 | 新 |\r\n"
    u"|---|---|---|\r\n"
    u"| 分段 | head / mid 两段 + 一条分隔线 | 单带，无分隔 |\r\n"
    u"| `Result` 字段 | topPad / headBottom / bottom | topPad / bottom |\r\n"
    u"| `compute` 签名 | `(h, density, compact, out)` | `(h, density, out)` |\r\n"
    u"| 读秒圈半径 | 0.30·contentH | **0.40·contentH** |\r\n"
    u"| 距离大字 | min(0.34·contentH, 0.088w) | **min(0.46·contentH, 0.105w)** |\r\n"
    u"| 行距 | 0.042 / 0.030·contentH | **0.055 / 0.045·contentH** |\r\n"
    u"\r\n"
    u"`HEAD_SHARE` 整个删掉：m299 用它把下段高度还给上中两段，m300 又把中段删了，\r\n"
    u"「段间比例」这个概念本身失去对象，留着只会让下一个人以为还有个切分点。\r\n"
    u"\r\n"
    u"### 修掉一个从 m250 就存在的静默失效\r\n"
    u"\r\n"
    u"改动过程中发现箭头画不出来。根因：`NavTurnArrows.install()` 全工程**只有自检页**\r\n"
    u"调用过，`NavPanelView` 从未安装图集 —— 于是 `draw()` 在 `atlas == null` 时静默\r\n"
    u"`return`。导航卡从 m250 独立成 View 那天起就没画过贴图箭头。\r\n"
    u"\r\n"
    u"旧版看起来「有箭头」，是因为它在时间卡里由 `ClockWidget` 画，那条路径装了图集。\r\n"
    u"搬到独立 View 后没有人接这一步，而失败是完全静默的：卡片其余部分都正常，\r\n"
    u"只有左侧空一块，看起来像版式算错而不是素材没装。\r\n"
    u"\r\n"
    u"已在 `ensurePaints` 里补上 `NavTurnArrows.install(c)`（幂等、构造期调用，代价为零）。\r\n"
    u"\r\n"
    u"### 另外修掉箭头越界\r\n"
    u"`NavTurnArrows.draw()` 画的是以 (cx,cy) 为中心、宽 `CELL_U*size`（=0.9·size）的\r\n"
    u"**整格位图**，而旧代码按 `arrowInk = size*0.70` 定中心与左边距 —— 实际宽度比预估\r\n"
    u"宽约 29%，箭头左半边画到卡片外被裁。现按图集格宽 `arrowBox = 0.90·size` 定占位，\r\n"
    u"并从 `pad` 内缘起算，整格落在卡内。\r\n"
    u"\r\n"
    u"### 车道条保留\r\n"
    u"有车道数据时缩到中间列底部一条窄带（`min(0.30·contentH, 30dp)`）；无数据时完全不占位。\r\n"
    u"车道引导是行车安全信息，版式换了一版不该把它静默丢掉。\r\n"
    u"\r\n"
    u"### 中间列为什么贴左而不是居中\r\n"
    u"试过整块居中，实测更差：文字浮到卡片中间、与左边箭头隔着一大片空白，像三段互不\r\n"
    u"相干的元素。三列的阅读顺序是「箭头 → 文字 → 灯」，文字必须紧挨箭头；右缘留白反而\r\n"
    u"让这一列和圆圈各自成形。三行共用同一条左缘，不参差。\r\n"
    u"\r\n"
    u"### 验证\r\n"
    u"- 编译 BUILD SUCCESSFUL；装机 Success。\r\n"
    u"- 自检 **301 通过 / 0 失败**；离线 **30 套 / 679 条全绿**（`nav_card_bands` 重写为 10 条）。\r\n"
    u"- FATAL/ANR 0。\r\n"
    u"- 模拟器上高德正在发真实导航广播，逐版截图核对：箭头完整落在卡内、三行不再贴字、\r\n"
    u"  读秒圈明显放大。\r\n"
    u"\r\n"
    u"### 边界\r\n"
    u"横向三列分配依赖 Paint 量字宽，纯 Java 跑不了，离线只能验竖向夹取与贴边口径，\r\n"
    u"横向留给装机截图。已按 1280×720 / 模拟器实测核对。\r\n"
    u"\r\n"
)

README_LINE = (
    u"2026-11-30 m300：导航卡改单行三列——用户「删除箭头下的胶囊地点和分隔线，把红绿灯下的距离提示"
    u"移到路标文本下排成三段式，左边大箭头，适当放大红绿灯」。删掉分隔线与当前道路胶囊；`2.5公里`"
    u"从读秒圈那行右端移到中间列第三行（跟路名同类：都是「这条路还剩多远」）；"
    u"`Result` 只剩 topPad/bottom 两条线、`compute` 去掉 compact 参数、HEAD_SHARE 整个删除。"
    u"读秒圈 0.30→0.40·contentH、距离字 0.088w→0.105w、行距 0.042/0.030→0.055/0.045。"
    u"**顺带查出并修掉一个从 m250 就静默失效的 bug**：NavTurnArrows.install() 全工程只有自检页调过，"
    u"NavPanelView 从未安装图集，draw() 在 atlas==null 时静默 return——导航卡独立成 View 起就没画过贴图箭头。"
    u"另修箭头越界（实际画整格 0.9·size，旧码按 0.7·size 定占位，左半边被裁）。"
    u"自检 301/0、离线 30 套 679 条全绿、crash 0。"
)

DEV_SUMMARY = (
    u"## 3ej208 · m300 导航卡改单行三列\r\n"
    u"\r\n"
    u"**用户原话**：「删除导航卡片箭头下的胶囊地点和分隔线，将红路灯下的距离提示移动到\r\n"
    u"路标文本下排成三段式，左边大箭头，适当放大红绿灯」。\r\n"
    u"\r\n"
    u"### 之前 → 现在\r\n"
    u"\r\n"
    u"```\r\n"
    u"旧（两行两带）\r\n"
    u"  上段  [箭头] [39米 / 锡拉胡同]           [读秒圈]\r\n"
    u"  ─────── 分隔线 ───────\r\n"
    u"  中段  [◦ 锡拉胡同胶囊] ............... [2.5公里]\r\n"
    u"\r\n"
    u"新（单行三列）\r\n"
    u"  [ 大箭头 ]  [ 39米 锡拉胡同 ]  [ 红绿灯读秒圈（放大）]\r\n"
    u"              [ 2.5公里       ]\r\n"
    u"```\r\n"
    u"\r\n"
    u"删：分隔线、当前道路胶囊（含圆点）。移：`2.5公里` 从「读秒圈那行右端」→ 中间列第三行。\r\n"
    u"\r\n"
    u"### 为什么 `2.5公里` 该跟路名在一起\r\n"
    u"\r\n"
    u"它和「下一道路名」是同类信息 —— 都是「这条路还要走多远」。竖排贴在一起读起来是一条\r\n"
    u"句子。旧版把它放在读秒圈下面的右端，等于让它和「红绿灯还剩几秒」共用一行，那两件事\r\n"
    u"毫无关系。\r\n"
    u"\r\n"
    u"### 几何变化\r\n"
    u"\r\n"
    u"| 项 | 旧 | 新 |\r\n"
    u"|---|---|---|\r\n"
    u"| 分段 | head / mid + 一条分隔线 | 单带，无分隔 |\r\n"
    u"| `Result` | topPad / headBottom / bottom | topPad / bottom |\r\n"
    u"| `compute` | `(h, density, compact, out)` | `(h, density, out)` |\r\n"
    u"| 读秒圈半径 | 0.30·contentH | **0.40·contentH** |\r\n"
    u"| 距离大字 | min(0.34·contentH, 0.088w) | **min(0.46·contentH, 0.105w)** |\r\n"
    u"| 行距 | 0.042 / 0.030 | **0.055 / 0.045** |\r\n"
    u"| `HEAD_SHARE` | 0.653 | **删除** |\r\n"
    u"\r\n"
    u"`HEAD_SHARE` 为什么删：m299 用它把下段高度还给上中两段；m300 又把中段删了，\r\n"
    u"「段间比例」这个概念本身失去对象。留着它只会让下一个维护者以为还有个切分点在起作用。\r\n"
    u"\r\n"
    u"### 顺带修掉一个从 m250 就静默失效的 bug\r\n"
    u"\r\n"
    u"改完第一版截图，发现**左边完全没有箭头**。查下来：\r\n"
    u"\r\n"
    u"```\r\n"
    u"NavTurnArrows.install() 的调用点：全工程只有 CheckGardenNight（自检页）\r\n"
    u"NavPanelView.ensurePaints() 里只装了 LaneIcons，没装 NavTurnArrows\r\n"
    u"→ NavTurnArrows.draw() 在 atlas == null 时直接 return（静默）\r\n"
    u"```\r\n"
    u"\r\n"
    u"也就是说，导航卡从 m250 独立成 View 那天起，**贴图箭头一次都没画过**。\r\n"
    u"\r\n"
    u"旧版之所以「看起来有箭头」，是因为它在时间卡内部由 `ClockWidget` 画 —— 那条路径装了\r\n"
    u"图集。搬到独立 View 之后没有人接这一步。\r\n"
    u"\r\n"
    u"这类失败特别难查，因为它**完全静默**：卡片其余部分都正常，只有左侧空一块，\r\n"
    u"看起来像版式算错，而不是素材没装。已补 `NavTurnArrows.install(c)`（幂等 + 构造期，代价为零）。\r\n"
    u"\r\n"
    u"### 另修箭头越界\r\n"
    u"\r\n"
    u"`NavTurnArrows.draw()` 画的是以 (cx,cy) 为中心、宽 `CELL_U*size`（=0.9·size）的**整格位图**。\r\n"
    u"旧代码按 `arrowInk = size*0.70` 定中心与左边距 —— 实际宽度比预估宽约 29%，箭头左半边\r\n"
    u"画到卡片外被裁。现按 `arrowBox = 0.90·size` 定占位并从 `pad` 内缘起算。\r\n"
    u"\r\n"
    u"### 中间列为什么贴左，不居中\r\n"
    u"\r\n"
    u"先做了居中版，实测更差：文字浮到卡片中间、与左边箭头隔着一大片空白，读起来像三段\r\n"
    u"互不相干的东西 —— 它既不属于箭头也不属于读秒圈。三列的阅读顺序是「箭头 → 文字 → 灯」，\r\n"
    u"文字必须紧挨箭头。右缘留白反而让这一列和圆圈各自成形。\r\n"
    u"\r\n"
    u"三行共用同一条左缘（不各自居中），否则左缘参差会像三段不相干的字。\r\n"
    u"\r\n"
    u"### 字号为什么从「按卡宽」改成「按内容高」\r\n"
    u"\r\n"
    u"旧上限 `w*0.088` 是给三段式算的 —— 那时上段只占 0.448h，字再大就顶破窄带。\r\n"
    u"现在整卡只有一条内容带（0.906h），继续用卡宽当上限会让字明显偏小：实测 1160 车机 /\r\n"
    u"96dp 卡上，`39米` 只有约 110px 宽，而中间列有 310px 可用，右侧空一大片像没画完。\r\n"
    u"\r\n"
    u"### 车条保留\r\n"
    u"\r\n"
    u"有车道数据时缩到中间列底部一条窄带（`min(0.30·contentH, 30dp)`），无数据时完全不占位。\r\n"
    u"车道引导是行车安全信息，不因版式变化静默丢掉。\r\n"
    u"\r\n"
    u"### 验证\r\n"
    u"\r\n"
    u"- 编译 BUILD SUCCESSFUL；装机 Success。\r\n"
    u"- 自检 **301 / 0**；离线 **30 套 / 679 条全绿**（`nav_card_bands` 重写为 10 条）。\r\n"
    u"- FATAL / ANR 0。\r\n"
    u"- 模拟器上高德正在发真实导航广播，逐版截图核对：箭头完整落在卡内、三行不再贴字、\r\n"
    u"  读秒圈明显放大。\r\n"
    u"\r\n"
    u"### 教训\r\n"
    u"\r\n"
    u"**一个静默 return 可以让功能死掉一百多个版本而没人发现。**\r\n"
    u"`NavTurnArrows.draw()` 在素材未就绪时直接返回 —— 这个设计本身没错（不该为缺素材崩卡），\r\n"
    u"但它把「素材没装」和「版式算错」变成了同一个视觉症状：左边空一块。\r\n"
    u"\r\n"
    u"如果当初在 `ensurePaints` 里写的是 `LaneIcons.install(c); NavTurnArrows.install(c);`\r\n"
    u"两行并排，这个 bug 不会存在。**同一个 View 里所有素材的安装应该写在一起**，\r\n"
    u"而不是散在「谁记得谁调」。\r\n"
    u"\r\n"
    u"横向三列分配依赖 Paint 量字宽，纯 Java 跑不了，离线只能验竖向夹取与贴边口径。\r\n"
    u"这类「必须看图才知道对不对」的改动，只能靠模拟器上有真实数据时逐版截图核对\r\n"
    u"——这次高德正好在发导航广播，省了等真车。\r\n"
    u"\r\n"
)


def main():
    p, text, _ = load("CHANGELOG.md")
    if u"m300 开发版" in text[:400]:
        print("SKIP  CHANGELOG")
    else:
        save(p, CHANGELOG_ENTRY + text, False)
        print("OK    CHANGELOG 插入 m300")

    p, text, _ = load("README.md")
    lines = text.split("\r\n")
    if len(lines) > 1 and lines[1].startswith(u"2026-11-30 m300"):
        print("SKIP  README")
    else:
        lines.insert(1, README_LINE)
        save(p, "\r\n".join(lines), True)
        print("OK    README 第 2 行")

    p, text, _ = load("docs\\DEV-SUMMARY.md")
    if u"3ej208 · m300" in text:
        print("SKIP  DEV-SUMMARY")
    else:
        if not text.endswith("\r\n"):
            text += "\r\n"
        save(p, text + "\r\n" + DEV_SUMMARY, True)
        print("OK    DEV-SUMMARY 追加 3ej208")

    p, text, bom = load("app\\build.gradle")
    old = u'        versionCode 235\r\n        versionName "0.4.0-m299"\r\n'
    new = u'        versionCode 236\r\n        versionName "0.4.0-m300"\r\n'
    if new in text:
        print("SKIP  build.gradle")
    elif old in text:
        save(p, text.replace(old, new, 1), bom)
        print("OK    build.gradle 235/m299 → 236/m300")
    else:
        print("FAIL  build.gradle 版本串未找到")
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
