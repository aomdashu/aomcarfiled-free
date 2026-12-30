# -*- coding: utf-8 -*-
"""m305 文档 + 版本。CHANGELOG 无 BOM/CRLF；README 与 DEV-SUMMARY 有 BOM/CRLF。"""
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
    u"## 2026-11-30（导航白条拖动跟手 · m305 开发版）\r\n"
    u"\r\n"
    u"### 需求\r\n"
    u"用户：「导航卡片和时间卡片之间的小白条不显示拖动动画，只显示拖动结果」。\r\n"
    u"\r\n"
    u"### 两个独立原因，都得修\r\n"
    u"\r\n"
    u"**① 几何层读的是 prefs，不是实时值**\r\n"
    u"\r\n"
    u"`dragNavRatio` 每帧算出了新比例、也确实 `requestLayout()` 了，但\r\n"
    u"`LayoutPreset.applyNav` 读的是 `Prefs.navRatio(c)` —— 而 prefs 只在**松手时**写。\r\n"
    u"于是画面一格不动，松手才「啪」地跳到位。\r\n"
    u"\r\n"
    u"修法：新增 `LayoutPreset.sLiveNavRatio` 静态字段 + `setLiveNavRatio/clearLiveNavRatio`，\r\n"
    u"`applyNav` 优先读它。为什么用静态字段而不是给 `frame()` 加参数：`frame()` 有四个\r\n"
    u"重载、被 SlotGrid 两处调用，加参数要穿透四层签名；而「正在拖谁」本来就是全局单例\r\n"
    u"状态（同一时刻只可能拖一条白条）。\r\n"
    u"\r\n"
    u"**② 导航卡是独立 View，它的位置不随 SlotGrid bounds 变化**\r\n"
    u"\r\n"
    u"这是更隐蔽的一条。`syncNavPanelBounds()` 挂在 `grid.addOnLayoutChangeListener` 上，\r\n"
    u"触发条件是 **SlotGrid 自身 bounds 变化**。拖这条白条时 SlotGrid 一直铺满全屏、\r\n"
    u"bounds 一次都不变 —— 那个监听器**一次都不回调**，NavPanelView 停在旧位置。\r\n"
    u"所以只修 ① 还是看不到动画。\r\n"
    u"\r\n"
    u"修法：新增 `Callback.onNavRatioDragging(float)`，每次 MOVE 主动调\r\n"
    u"`grid.syncNavigationGeometry()` + `syncNavPanelBounds()`。后者是「只算不摆」的\r\n"
    u"既有入口，正好用于拖动中同步取真值。\r\n"
    u"\r\n"
    u"### 为什么没有合并成一个 callback\r\n"
    u"\r\n"
    u"`onRatioDragging`（主分隔）在宿主里做的是「收起悬浮高德」这类地图侧的事；\r\n"
    u"导航白条需要的是「立刻重摆 NavPanelView」。两者动作完全不同，合并会让宿主那头\r\n"
    u"无法区分，等于把两个语义塞进一个布尔。\r\n"
    u"\r\n"
    u"### 清理顺序（踩过一次）\r\n"
    u"\r\n"
    u"松手时 `clearLiveNavRatio()` 必须在 `onNavRatioChanged()` **之后**：那个回调负责把\r\n"
    u"实时值写进 prefs，先清的话中间有一帧读到旧 prefs 值，卡片会闪一下。\r\n"
    u"ACTION_CANCEL 分支也要清，否则下一次非拖动的重排沿用旧值。\r\n"
    u"\r\n"
    u"### 验证\r\n"
    u"- 编译 BUILD SUCCESSFUL；装机 Success。\r\n"
    u"- 自检 **303 通过 / 0 失败**；离线 **30 套 / 682 条全绿**。\r\n"
    u"- FATAL/ANR 0。\r\n"
    u"- **跟手实测（logcat 逐帧）**：一次 1.2 秒的拖动中，导航卡高度连续变化：\r\n"
    u"  `navH=124 → 122 → 122 → 121 → 120 → 120 → 119 → 118 → 117 → 117 → 116 → 115`，\r\n"
    u"  比例 `r` 同步从 0.397 平滑降到 0.370。修前同一手势只有松手后一次跳变。\r\n"
    u"\r\n"
    u"### 调试过程留档（两次误判）\r\n"
    u"\r\n"
    u"1. 先用 `input motionevent DOWN/MOVE/UP` 分步模拟，五帧全无变化 —— 那不是真手势，\r\n"
    u"   View 收不到完整触摸流。\r\n"
    u"2. 改用拖动中 `screencap` 抓帧，两帧都一样 —— **`screencap` 本身会打断正在进行的\r\n"
    u"   触摸**（它是同步的、耗 1 秒级），抓到的是拖动被打断后的画面。\r\n"
    u"\r\n"
    u"最后靠 logcat 打 `navH` 才拿到可信证据：日志不打断触摸，且能给出逐帧序列。\r\n"
    u"\r\n"
    u"### 边界\r\n"
    u"拖动中 `syncNavPanelBounds()` 每帧跑一次 measure+layout（NavPanelView 无子 View，\r\n"
    u"几十微秒量级），不影响拖动帧率 —— 实测 1.2 秒内 12 帧回调，节奏正常。\r\n"
    u"\r\n"
)

README_LINE = (
    u"2026-11-30 m305：导航白条拖动跟手——用户「不显示拖动动画，只显示拖动结果」。两个独立原因："
    u"①几何层 `applyNav` 读 `Prefs.navRatio()` 而 prefs 只在松手时写，于是每帧算出新值却复算回旧值；"
    u"修法加 `LayoutPreset.sLiveNavRatio` 静态实时值（用静态而非给 frame() 加参数：frame 四个重载、两处调用，"
    u"而「正在拖谁」本就是全局单例）。②更隐蔽：`syncNavPanelBounds()` 挂在 `grid.addOnLayoutChangeListener` 上，"
    u"触发条件是 SlotGrid 自身 bounds 变化——拖白条时 SlotGrid 一直全屏、bounds 不变，监听器一次都不回调，"
    u"NavPanelView 停在旧位置；修法加 `Callback.onNavRatioDragging` 每次 MOVE 主动 sync。"
    u"清理顺序：松手时 clear 必须在 onNavRatioChanged 之后（否则闪一帧旧值），CANCEL 也要清。"
    u"跟手实测 navH 124→115 逐帧连续。自检 303/0、离线 30 套 682 条全绿、crash 0。"
)

DEV_SUMMARY = (
    u"## 3ej213 · m305 导航白条拖动跟手\r\n"
    u"\r\n"
    u"**用户原话**：「导航卡片和时间卡片之间的小白条不显示拖动动画，只显示拖动结果」。\r\n"
    u"\r\n"
    u"### 两个独立原因\r\n"
    u"\r\n"
    u"**① 几何层读的是 prefs**\r\n"
    u"\r\n"
    u"```\r\n"
    u"dragNavRatio()  每帧算出新值 → requestLayout()\r\n"
    u"LayoutPreset.applyNav()  读 Prefs.navRatio(c)   ← prefs 只在松手时写\r\n"
    u"→ 画面不动，松手「啪」地跳到位\r\n"
    u"```\r\n"
    u"\r\n"
    u"修法：加 `sLiveNavRatio` 静态字段，`applyNav` 优先读它。\r\n"
    u"\r\n"
    u"**为什么用静态字段而不是给 `frame()` 加参数**：`frame()` 有四个重载、被 SlotGrid 两处\r\n"
    u"调用，加参数要穿透四层签名；而「正在拖哪条白条」本来就是全局单例状态（同一时刻只可能\r\n"
    u"拖一条），静态字段语义正好，也不影响任何持久化路径。\r\n"
    u"\r\n"
    u"**② 导航卡是独立 View，位置不随 SlotGrid bounds 变化**\r\n"
    u"\r\n"
    u"这条更隐蔽。`syncNavPanelBounds()` 挂在 `grid.addOnLayoutChangeListener` 上：\r\n"
    u"\r\n"
    u"```\r\n"
    u"private void syncNavPanelBounds()   ← 负责把 navRect 套到 NavPanelView 上\r\n"
    u"注册在 grid.addOnLayoutChangeListener\r\n"
    u"触发条件：SlotGrid 自身 bounds 变化\r\n"
    u"拖白条时：SlotGrid 一直铺满全屏 → bounds 不变 → 一次都不回调\r\n"
    u"```\r\n"
    u"\r\n"
    u"所以**只修 ① 还是看不到动画**。必须加 `Callback.onNavRatioDragging`，每次 MOVE 主动调\r\n"
    u"`grid.syncNavigationGeometry()`（只算不摆的既有入口）+ `syncNavPanelBounds()`。\r\n"
    u"\r\n"
    u"### 为什么没有合并成一个 callback\r\n"
    u"\r\n"
    u"`onRatioDragging`（主分隔）在宿主里做的是「收起悬浮高德」这类地图侧的事；导航白条\r\n"
    u"需要的是「立刻重摆 NavPanelView」。合并会让宿主无法区分，等于把两个语义塞进一个布尔。\r\n"
    u"\r\n"
    u"### 清理顺序\r\n"
    u"\r\n"
    u"松手时 `clearLiveNavRatio()` 必须在 `onNavRatioChanged()` **之后** —— 那个回调负责写\r\n"
    u"prefs，先清的话中间有一帧读到旧值，卡片闪一下。ACTION_CANCEL 也要清，否则下一次\r\n"
    u"非拖动的重排沿用旧值。\r\n"
    u"\r\n"
    u"### 两次误判（值得记）\r\n"
    u"\r\n"
    u"**误判一**：用 `input motionevent DOWN/MOVE/UP` 分步模拟拖动，抓到五帧全无变化，\r\n"
    u"差点以为代码没生效。实际上那不是真手势 —— View 收不到完整触摸流。\r\n"
    u"\r\n"
    u"**误判二**：改用「拖动中 `screencap` 抓帧」，两帧还是一样。原因是 **`screencap` 本身\r\n"
    u"会打断正在进行的触摸**（同步执行、1 秒级），抓到的是拖动被打断后的画面。\r\n"
    u"\r\n"
    u"最后靠 logcat 打 `navH` 才拿到可信证据。**日志不打断触摸，还能给逐帧序列** ——\r\n"
    u"这比截图强得多，而我一直到最后才想到。\r\n"
    u"\r\n"
    u"### 验证\r\n"
    u"\r\n"
    u"- 编译 BUILD SUCCESSFUL；装机 Success。\r\n"
    u"- 自检 **303 / 0**；离线 **30 套 / 682 条全绿**；FATAL/ANR 0。\r\n"
    u"- 逐帧实测（1.2 秒拖动）：\r\n"
    u"  ```\r\n"
    u"  navH=124 → 122 → 122 → 121 → 120 → 120 → 119 → 118 → 117 → 117 → 116 → 115\r\n"
    u"  r  =0.397 → ... → 0.370\r\n"
    u"  ```\r\n"
    u"  修前同一手势只有松手后一次跳变。\r\n"
    u"\r\n"
    u"### 教训\r\n"
    u"\r\n"
    u"**「没有动画」有两种完全不同的成因：算得不对，和摆得不对。**\r\n"
    u"\r\n"
    u"这次两个都占了。① 是算了没被读（几何层读 prefs）；② 是算了也被读了、但消费结果的\r\n"
    u"那个 View 没被通知（它挂在别人的 bounds 监听上）。\r\n"
    u"\r\n"
    u"如果只查到 ① 就收工，用户看到的仍然是「没有动画」—— 而代码看起来已经对了。\r\n"
    u"判断依据不能是「代码逻辑通了」，必须是「画面动了」。\r\n"
    u"\r\n"
    u"另一个：**验证动态行为时，截图往往是最差的工具。** 它要么慢到打断被测行为，要么\r\n"
    u"抓不到时间点。logcat 打关键几何值反而是最快的 —— 一行一行数字，能看出单调性、\r\n"
    u"能看出卡顿、能看出有没有真的逐帧更新。\r\n"
    u"\r\n"
)


def main():
    p, text, _ = load("CHANGELOG.md")
    if u"m305 开发版" in text[:400]:
        print("SKIP  CHANGELOG")
    else:
        save(p, CHANGELOG_ENTRY + text, False)
        print("OK    CHANGELOG 插入 m305")

    p, text, _ = load("README.md")
    lines = text.split("\r\n")
    if len(lines) > 1 and lines[1].startswith(u"2026-11-30 m305"):
        print("SKIP  README")
    else:
        lines.insert(1, README_LINE)
        save(p, "\r\n".join(lines), True)
        print("OK    README 第 2 行")

    p, text, _ = load("docs\\DEV-SUMMARY.md")
    if u"3ej213 · m305" in text:
        print("SKIP  DEV-SUMMARY")
    else:
        if not text.endswith("\r\n"):
            text += "\r\n"
        save(p, text + "\r\n" + DEV_SUMMARY, True)
        print("OK    DEV-SUMMARY 追加 3ej213")

    p, text, bom = load("app\\build.gradle")
    old = u'        versionCode 240\r\n        versionName "0.4.0-m304"\r\n'
    new = u'        versionCode 241\r\n        versionName "0.4.0-m305"\r\n'
    if new in text:
        print("SKIP  build.gradle")
    elif old in text:
        save(p, text.replace(old, new, 1), bom)
        print("OK    build.gradle 240/m304 → 241/m305")
    else:
        print("FAIL  build.gradle 版本串未找到")
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
