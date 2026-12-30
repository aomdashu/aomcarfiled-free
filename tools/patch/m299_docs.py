# -*- coding: utf-8 -*-
"""
m299 文档：删导航卡下段（时间 + 预计到达），放大剩余内容。
CHANGELOG 无 BOM/CRLF；README 与 DEV-SUMMARY 有 BOM/CRLF。
"""
import io
import os
import sys

ROOT = r"F:\AI开发\DSH\傲桌面-CarFileD"


def load(rel):
    p = os.path.join(ROOT, rel)
    with io.open(p, "rb") as f:
        raw = f.read()
    has_bom = raw.startswith(b"\xef\xbb\xbf")
    if has_bom:
        raw = raw[3:]
    return p, raw.decode("utf-8"), has_bom


def save(p, text, bom):
    data = text.encode("utf-8")
    if bom:
        data = b"\xef\xbb\xbf" + data
    with io.open(p, "wb") as f:
        f.write(data)


CHANGELOG_ENTRY = (
    u"## 2026-11-30（删导航卡「时间 + 预计到达」下段，放大剩余内容 · m299 开发版）\r\n"
    u"\r\n"
    u"### 需求\r\n"
    u"用户：「先优化导航卡片，因为有时间卡片了删除导航卡片上的时间和预计到达时间一行，放大剩余内容」。\r\n"
    u"\r\n"
    u"### 改了什么\r\n"
    u"\r\n"
    u"导航卡原本三段：上段「转向箭头 + 距离 + 下一道路名 + 读秒圈」、中段「车道条 +\r\n"
    u"当前道路胶囊 + 全程剩余 + 还有 N 个」、下段「当前时间 + 预计到达」。下段整体删除。\r\n"
    u"\r\n"
    u"**为什么删而不是缩小**：桌面上本来就有时间卡，时刻就在同一屏里、字更大也更准 ——\r\n"
    u"导航卡再写一遍是同一信息占两块地方。预计到达对短途通勤也没有决策价值。\r\n"
    u"\r\n"
    u"**腾出的高度怎么分**（这是本批唯一需要算的东西）：\r\n"
    u"\r\n"
    u"```\r\n"
    u"旧  topPad 0.052h | head 0.052→0.500 (0.448h) | mid 0.500→0.738 (0.238h) | foot 0.738→0.958\r\n"
    u"新  topPad 0.052h | head+mid 0.052→0.958 = 0.906h，按原比例 0.653 : 0.347 重分\r\n"
    u"    → head 0.592h / mid 0.314h，两段各放大约 32%\r\n"
    u"```\r\n"
    u"\r\n"
    u"比例为 0.653 = 0.448 ÷ 0.686，**不是新拍的数** —— m84~m141 那十几轮调参调的就是它，\r\n"
    u"已被真车验收过。这次只是「同一套版式少了一行」，没有理由推翻。\r\n"
    u"\r\n"
    u"### 顺带删掉的死代码\r\n"
    u"`clockText()` 与它的 `Calendar` / `minuteKey` / `timeTextCache` 每分钟缓存 ——\r\n"
    u"时间不再绘制，这套缓存就没有读者。`fmDim` 也一并删（只被下段用过）。\r\n"
    u"\r\n"
    u"### 数据层没动\r\n"
    u"`NavCardStore` 仍收 `ETA_TEXT` / `ROUTE_REMAIN_TIME_AUTO`，只是不再绘制。\r\n"
    u"删字段会连带改变「有没有导航内容」的判据（`hasNavPayload`），那是另一件事，不在本次范围。\r\n"
    u"\r\n"
    u"| 文件 | 改动 |\r\n"
    u"| --- | --- |\r\n"
    u"| `data/NavCardBands.java` | `Result` 字段 `midBottom`/`footBottom` → `bottom`；新增 `HEAD_SHARE=0.653` 取代三段常量；`compute` 改两段 |\r\n"
    u"| `widget/NavPanelView.java` | 删整段下段绘制、`clockText()`、`Calendar`/`minuteKey`/`timeTextCache`/`fmDim`；第二条分隔线去掉 |\r\n"
    u"| `CheckTimeMedia.java` | 自检断言改两段口径 |\r\n"
    u"| `tools/checks/NavCardBandsCheck.java` | 重写为 15 条，新增三条「放大 32%」钉子 |\r\n"
    u"\r\n"
    u"### 验证\r\n"
    u"- 编译 BUILD SUCCESSFUL；装机 Success。\r\n"
    u"- 自检 **301 通过 / 0 失败**；离线 **30 套 / 684 条全绿**（`nav_card_bands` 12→15 条）。\r\n"
    u"- FATAL/ANR 0。\r\n"
    u"- **截图实测**（模拟器上高德正在发真实导航广播）：删前 `08:56` + `预计09:07到达`\r\n"
    u"  一行占 220px 卡里的 33px 高带；删后该行消失，`39米` 大字、转向箭头、读秒圈、\r\n"
    u"  道路胶囊、`2.5公里` 全部等比放大。像素量得内容高 95.8px → 126px，+31.5%，\r\n"
    u"  与设计值 32% 吻合。\r\n"
    u"\r\n"
    u"### 边界\r\n"
    u"导航卡高度没变（`NavigationLayoutPolicy.NAV_STD_DP` 仍 96dp）—— 本批只改卡内分配，\r\n"
    u"不动卡片在版式里占的位置。若要整体变矮让时间卡更大，那是另一个决定。\r\n"
    u"\r\n"
)

README_LINE = (
    u"2026-11-30 m299：删导航卡「当前时间 + 预计到达」下段并放大剩余内容——用户「因为有时间卡片了」。"
    u"原三段（上段箭头/距离/路名/读秒圈 + 中段车道胶囊/全程剩余 + 下段时间/ETA）改为两段；"
    u"腾出的高度按**原比例** 0.653:0.347 重分（0.653=0.448÷0.686，是 m84~m141 调参的结果，不是新拍的），"
    u"内容高 0.686h→0.906h，上段与中段各放大约 32%。顺带删 clockText()/Calendar/minuteKey/timeTextCache/fmDim 死代码；"
    u"数据层不动（NavCardStore 仍收 ETA_TEXT，只是不画）。"
    u"自检 301/0、离线 30 套 684 条全绿（nav_card_bands 12→15 条，新增三条「放大 32%」钉子）、crash 0。"
)

DEV_SUMMARY = (
    u"## 3ej207 · m299 删导航卡下段（时间 + 预计到达）并放大剩余内容\r\n"
    u"\r\n"
    u"**用户原话**：「先优化导航卡片，因为有时间卡片了删除导航卡片上的时间和预计到达时间一行，放大剩余内容」。\r\n"
    u"\r\n"
    u"### 之前 → 现在\r\n"
    u"\r\n"
    u"| | 之前 | 现在 |\r\n"
    u"| --- | --- | --- |\r\n"
    u"| 段数 | 三段（上段/中段/下段） | 两段（上段/中段） |\r\n"
    u"| 下段内容 | 当前时间 + 预计到达 | 已删除 |\r\n"
    u"| 内容高 | 0.052h→0.738h = 0.686h | 0.052h→0.958h = 0.906h |\r\n"
    u"| 上段高 | 0.448h | 0.592h（+32%） |\r\n"
    u"| 中段高 | 0.238h | 0.314h（+32%） |\r\n"
    u"| 分隔细线 | 两条 | 一条 |\r\n"
    u"| `Result` 字段 | topPad/headBottom/midBottom/footBottom | topPad/headBottom/bottom |\r\n"
    u"\r\n"
    u"### 为什么删而不是缩小\r\n"
    u"\r\n"
    u"桌面上本来就有时间卡，时刻就在同一屏、字更大也更准。导航卡再写一遍是**同一信息占两块地方**，\r\n"
    u"而且用户得先判断该看哪个。预计到达对短途通勤没有决策价值 —— 车机上真正需要的是\r\n"
    u"「下一个路口怎么走」和「还有多远」，这两样都在上段和中段里。\r\n"
    u"\r\n"
    u"### 比例 0.653 是怎么来的\r\n"
    u"\r\n"
    u"```\r\n"
    u"0.448 ÷ (0.448 + 0.238) = 0.448 ÷ 0.686 = 0.653\r\n"
    u"```\r\n"
    u"\r\n"
    u"这是旧版上段占**内容高**的比例。删掉下段后分母从 0.686h 变成 0.906h，比例不变，\r\n"
    u"于是两段同时等比放大 —— 这正是「放大剩余内容」要的效果，而且不需要重新设计配比。\r\n"
    u"\r\n"
    u"m84~m141 那十几轮调参调的就是这个比例，它已经被真车验收过。这次只是「同一套版式少了一行」，\r\n"
    u"没有任何理由推翻它。\r\n"
    u"\r\n"
    u"### 实测验证\r\n"
    u"\r\n"
    u"模拟器上高德正在发真实导航广播（`AUTONAVI_STANDARD_BROADCAST_SEND`，type=10001），\r\n"
    u"所以可以边改边看，不用等真车。\r\n"
    u"\r\n"
    u"截图像素测量（220px 高的卡）：\r\n"
    u"\r\n"
    u"| | 删前 | 删后 |\r\n"
    u"| --- | --- | --- |\r\n"
    u"| 内容区高 | 95.8px | 126px |\r\n"
    u"| 下段时间行 | 占 33px 高带 | 无 |\r\n"
    u"| `39米` 大字 | 基准 | 明显变大 |\r\n"
    u"| 读秒圈 | 基准 | 明显变大 |\r\n"
    u"\r\n"
    u"126 ÷ 95.8 = 1.315，即 **+31.5%**，与设计值 32% 吻合。\r\n"
    u"\r\n"
    u"### 断言\r\n"
    u"\r\n"
    u"`NavCardBandsCheck` 从 12 条重写为 15 条，其中三条是这次新增的「放大」钉子：\r\n"
    u"\r\n"
    u"- 内容高从 0.686h 涨到 0.906h（下段高度真的还回来了）\r\n"
    u"- 上段放大约 32%（0.448h → 0.592h）\r\n"
    u"- 中段放大约 32%（0.238h → 0.314h）\r\n"
    u"\r\n"
    u"为什么要这三条：如果没有它们，将来有人把 `HEAD_SHARE` 调回 0.5、或者让 `bottom`\r\n"
    u"不再吃满（把下段的高度悄悄留在卡底当空白），编译照样过、其它断言照样绿，\r\n"
    u"只有肉眼能发现「怎么没变大」。这三种失败模式都恰好是本次改动要防的。\r\n"
    u"\r\n"
    u"### 顺带删掉的死代码\r\n"
    u"\r\n"
    u"`clockText()` + `Calendar` + `minuteKey` + `timeTextCache`（每分钟缓存一次时间串）\r\n"
    u"与 `fmDim`（只被下段的 ETA 文本用过）。时间不再绘制，这套缓存就没有读者了。\r\n"
    u"\r\n"
    u"### 数据层没动\r\n"
    u"\r\n"
    u"`NavCardStore` 仍接收 `ETA_TEXT` / `ROUTE_REMAIN_TIME_AUTO` 并做合并，只是不再绘制。\r\n"
    u"删字段会连带改变 `hasNavPayload`（「有没有导航内容」的判据），可能让只有 ETA 的\r\n"
    u"广播被误判成「无导航」而让卡片退场 —— 那是另一件事，不在本次范围。\r\n"
    u"\r\n"
    u"### 边界\r\n"
    u"\r\n"
    u"导航卡高度没变（`NavigationLayoutPolicy.NAV_STD_DP` 仍 96dp）。本批只改**卡内分配**，\r\n"
    u"不动卡片在版式里占的位置。如果希望导航卡整体变矮、把空间还给时间卡，那是另一个决定。\r\n"
    u"\r\n"
    u"### 教训\r\n"
    u"\r\n"
    u"**删掉一块内容时，真正的工作不是删那几行绘制，而是决定腾出来的空间去哪。**\r\n"
    u"这次如果只是删掉下段的 `drawText`，卡底会空出 0.22h 的空白 —— 那比不删更难看。\r\n"
    u"把「空间怎么分」写成一个常量（`HEAD_SHARE`）并用断言钉住，比在绘制代码里\r\n"
    u"调几个魔数可靠得多。\r\n"
    u"\r\n"
)


def main():
    # CHANGELOG
    p, text, bom = load("CHANGELOG.md")
    if u"m299 开发版" in text[:400]:
        print("SKIP  CHANGELOG 已有 m299")
    else:
        save(p, CHANGELOG_ENTRY + text, False)
        print("OK    CHANGELOG 插入 m299")

    # README 第 2 行
    p, text, bom = load("README.md")
    lines = text.split("\r\n")
    if len(lines) > 1 and lines[1].startswith(u"2026-11-30 m299"):
        print("SKIP  README 第 2 行已是 m299")
    else:
        lines.insert(1, README_LINE)
        save(p, "\r\n".join(lines), True)
        print("OK    README 第 2 行插入")

    # DEV-SUMMARY
    p, text, bom = load("docs\\DEV-SUMMARY.md")
    if u"3ej207 · m299" in text:
        print("SKIP  DEV-SUMMARY 已有 3ej207")
    else:
        if not text.endswith("\r\n"):
            text += "\r\n"
        save(p, text + "\r\n" + DEV_SUMMARY, True)
        print("OK    DEV-SUMMARY 追加 3ej207")

    # build.gradle
    p, text, bom = load("app\\build.gradle")
    old = u'        versionCode 234\r\n        versionName "0.4.0-m298"\r\n'
    new = u'        versionCode 235\r\n        versionName "0.4.0-m299"\r\n'
    if new in text:
        print("SKIP  build.gradle 已是 m299")
    elif old in text:
        save(p, text.replace(old, new, 1), bom)
        print("OK    build.gradle 234/m298 → 235/m299")
    else:
        print("FAIL  build.gradle 版本串未找到")
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
