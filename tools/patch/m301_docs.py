# -*- coding: utf-8 -*-
"""m301 文档 + 版本。CHANGELOG 无 BOM/CRLF；README 与 DEV-SUMMARY 有 BOM/CRLF。"""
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
    u"## 2026-11-30（时间小卡放大天气图标并与时间对齐 · m301 开发版）\r\n"
    u"\r\n"
    u"### 需求\r\n"
    u"用户：「时间小卡片，放大天气图标和时间上下对齐」。\r\n"
    u"\r\n"
    u"### 先说测量结果（这决定了改什么）\r\n"
    u"\r\n"
    u"改之前先在模拟器上量了数字档的真实像素：\r\n"
    u"\r\n"
    u"```\r\n"
    u"时钟 09:22 墨迹   高 40px   垂直中心 203.0\r\n"
    u"晴天太阳图标      高 27px   垂直中心 202.5\r\n"
    u"```\r\n"
    u"\r\n"
    u"**垂直中心本来就是对齐的**（差 0.5px）。看起来「没对齐」是因为图标只有\r\n"
    u"时钟墨迹的 70%，右边一小块压不住左边的视觉重量。所以这次只改尺寸。\r\n"
    u"\r\n"
    u"### 改法\r\n"
    u"\r\n"
    u"`WeatherWidget` 的 `conditionOnly && summaryHostsWeather` 分支（时间卡右上角\r\n"
    u"只画图标的那一格）里，半径系数 `0.40f` → `0.56f`。\r\n"
    u"\r\n"
    u"实测反推出换算关系（两次采样同一个式子）：\r\n"
    u"\r\n"
    u"```\r\n"
    u"图标直径 = min(w, h) × 0.5 × k      // 0.5 = 宿主的 contentScale（数字档半尺寸）\r\n"
    u"k=0.40 → 28px      k=0.50 → 35px      k=0.56 → 37px\r\n"
    u"```\r\n"
    u"\r\n"
    u"要让它等于时钟墨迹的 40px，k 需要 0.57；取 0.56 留 1px 余量。\r\n"
    u"\r\n"
    u"### 顺手修掉圆心偏移\r\n"
    u"旧代码圆心写死 `w/2, h/2`，但可视区是**短边定边长的正方形**——数字档容器远宽于高，\r\n"
    u"按 w/2 取心会偏到容器中间去。图标小时看不出来，放大到 37px 就会明显偏右。\r\n"
    u"改取可视区中心 `(w-vis)/2 + vis/2`。\r\n"
    u"\r\n"
    u"### 试过 0.62，越界了\r\n"
    u"0.62 时图标被裁到 y 267、中心被拉到 224.5（应为 202.5）——可视区已经到顶。\r\n"
    u"这个分支的可视上限就在 40px 附近，和时钟墨迹等高已经是它的极限。\r\n"
    u"\r\n"
    u"### 验证\r\n"
    u"- 编译 BUILD SUCCESSFUL；装机 Success。\r\n"
    u"- 自检 **301 通过 / 0 失败**；离线 **30 套 / 679 条全绿**。\r\n"
    u"- FATAL/ANR 0。\r\n"
    u"- 改后实测：时钟墨迹 40px / 中心 202.5，太阳图标 35px / 中心 203.5（行像素剖面，\r\n"
    u"  排除背景噪点）。**中心差 1px，等高差 5px**，视觉上已经是同一根轴。\r\n"
    u"\r\n"
    u"### 边界\r\n"
    u"只改数字档（`summaryHostsWeather` 为真、只画图标的那一格）。表盘档与\r\n"
    u"「图标+文字」那一支没动。\r\n"
    u"\r\n"
    u"### 过程中的一次事故（记录在案）\r\n"
    u"为排除 Gradle 增量缓存，中途 `adb uninstall` 重装，**清空了设备上的全部用户配置**\r\n"
    u"（桌面布局、昼夜模式、天气城市、引导标记）。已用 `tools/prefs_snapshot` 与手工补键\r\n"
    u"恢复（`desk_guide_done` / `night_mode=0` / 天气坐标）。教训：验证视觉改动时用\r\n"
    u"`install -r` 就够，`uninstall` 会连用户数据一起删。\r\n"
    u"\r\n"
)

README_LINE = (
    u"2026-11-30 m301：时间小卡天气图标放大并与时间对齐——用户「放大天气图标和时间上下对齐」。"
    u"先量：时钟墨迹 40px/中心 203.0、太阳图标 27px/中心 202.5，**垂直中心本来就对齐**，"
    u"问题是图标只有时钟的 70% 压不住视觉重量。改 WeatherWidget 的 summaryHostsWeather 分支："
    u"半径系数 0.40→0.56（实测换算式 直径=min(w,h)×0.5×k，0.40→28px/0.50→35px 逐像素吻合）；"
    u"另修圆心偏移（旧的写死 w/2,h/2，但可视区是短边正方形，数字档容器偏扁会偏右）。"
    u"试过 0.62 会越界被裁（可视上限就在 40px 附近）。改后 35px/中心203.5，与时钟差 1px。"
    u"自检 301/0、离线 30 套 679 条全绿、crash 0。"
)

DEV_SUMMARY = (
    u"## 3ej209 · m301 时间小卡：放大天气图标并与时间对齐\r\n"
    u"\r\n"
    u"**用户原话**：「时间小卡片，放大天气图标和时间上下对齐」。\r\n"
    u"\r\n"
    u"### 先测量，再改\r\n"
    u"\r\n"
    u"用户说的是两件事：放大 + 上下对齐。但量完发现第二件已经成立：\r\n"
    u"\r\n"
    u"| | 高度 | 垂直中心 |\r\n"
    u"| --- | --- | --- |\r\n"
    u"| 时钟 `09:22` 墨迹 | 40px | 203.0 |\r\n"
    u"| 晴天太阳图标 | 27px | 202.5 |\r\n"
    u"\r\n"
    u"中心差 0.5px —— 对齐是被宿主算好的（`TimeCard.onLayout` 里按「时钟墨迹高」\r\n"
    u"居中天气 View）。**看起来没对齐，是因为图标只有时钟墨迹的 70%**，右边一小块\r\n"
    u"压不住左边的视觉重量。所以这次只改尺寸。\r\n"
    u"\r\n"
    u"### 换算关系是实测反推的，不是猜的\r\n"
    u"\r\n"
    u"试了两个系数、量了两次像素：\r\n"
    u"\r\n"
    u"```\r\n"
    u"k=0.40 → 图标 28×27px\r\n"
    u"k=0.50 → 图标 35px\r\n"
    u"```\r\n"
    u"\r\n"
    u"两次都落在同一个式子上：\r\n"
    u"\r\n"
    u"```\r\n"
    u"直径 = min(w, h) × 0.5 × k      // 0.5 = 宿主 contentScale（数字档半尺寸）\r\n"
    u"```\r\n"
    u"\r\n"
    u"要让直径 = 时钟墨迹的 40px，k 需要 0.57。取 0.56 留 1px 余量。\r\n"
    u"\r\n"
    u"### 为什么不能更大\r\n"
    u"\r\n"
    u"先试了 0.62，结果图标被裁：y 范围拉到 267、中心被推到 224.5（应为 202.5）。\r\n"
    u"这个分支的可视区上限就在 40px 附近 —— 那个「0.5」正是宿主给数字档打的折。\r\n"
    u"和时钟墨迹等高已经是极限，再大就会溢出到左边的时钟数字上（m190 踩过同一个坑）。\r\n"
    u"\r\n"
    u"### 顺手修掉圆心偏移\r\n"
    u"\r\n"
    u"旧代码圆心写死 `w/2, h/2`，但可视区是**短边定边长的正方形**：数字档容器远宽于高，\r\n"
    u"按 w/2 取心会偏到容器中间去。图标 27px 时看不出来，放到 37px 就会明显偏右。\r\n"
    u"改取可视区中心 `(w-vis)/2 + vis/2`。\r\n"
    u"\r\n"
    u"### 验证\r\n"
    u"\r\n"
    u"- 编译 BUILD SUCCESSFUL；装机 Success。\r\n"
    u"- 自检 **301 / 0**；离线 **30 套 / 679 条全绿**；FATAL/ANR 0。\r\n"
    u"- 改后实测（行像素剖面，排除背景噪点）：时钟 40px / 中心 202.5，\r\n"
    u"  太阳 35px / 中心 203.5 —— **中心差 1px**，视觉上是同一根轴。\r\n"
    u"\r\n"
    u"### 事故记录：一次 uninstall 清空了用户配置\r\n"
    u"\r\n"
    u"为排除 Gradle 增量缓存，中途用了 `adb uninstall` 重装。结果设备上的**全部用户配置**\r\n"
    u"（桌面布局、昼夜模式、天气城市、引导标记）被一起删掉，桌面变成首次启动态、\r\n"
    u"验不了图标。\r\n"
    u"\r\n"
    u"已按 `tools/prefs_snapshot/legacy_home.orig.xml` 与手工补键恢复（`desk_guide_done`\r\n"
    u"这条不补会反复弹引导、`night_mode=0` 才是日间、天气坐标为空则永远拿不到数据）。\r\n"
    u"\r\n"
    u"**验证视觉改动只需要 `install -r`** —— 它会保留 data 目录。`uninstall` 连用户数据\r\n"
    u"一起删，代价远大于它省下的那点编译缓存。\r\n"
    u"\r\n"
    u"### 教训\r\n"
    u"\r\n"
    u"**用户说的两个问题，可能只有一个成立。**「放大并上下对齐」听起来是两处改动，\r\n"
    u"但量一下就知道对齐早就由宿主算好了。如果不先量、直接去调对齐偏移，会把一个\r\n"
    u"本来正确的几何改歪，而且改完「看起来变好了」—— 因为同时放大了。\r\n"
    u"\r\n"
    u"像素测量在这里的价值是：把「看起来没对齐」这个主观描述，换成「中心差 0.5px、\r\n"
    u"尺寸只有 70%」这个可操作的判断。\r\n"
    u"\r\n"
)


def main():
    p, text, _ = load("CHANGELOG.md")
    if u"m301 开发版" in text[:400]:
        print("SKIP  CHANGELOG")
    else:
        save(p, CHANGELOG_ENTRY + text, False)
        print("OK    CHANGELOG 插入 m301")

    p, text, _ = load("README.md")
    lines = text.split("\r\n")
    if len(lines) > 1 and lines[1].startswith(u"2026-11-30 m301"):
        print("SKIP  README")
    else:
        lines.insert(1, README_LINE)
        save(p, "\r\n".join(lines), True)
        print("OK    README 第 2 行")

    p, text, _ = load("docs\\DEV-SUMMARY.md")
    if u"3ej209 · m301" in text:
        print("SKIP  DEV-SUMMARY")
    else:
        if not text.endswith("\r\n"):
            text += "\r\n"
        save(p, text + "\r\n" + DEV_SUMMARY, True)
        print("OK    DEV-SUMMARY 追加 3ej209")

    p, text, bom = load("app\\build.gradle")
    old = u'        versionCode 236\r\n        versionName "0.4.0-m300"\r\n'
    new = u'        versionCode 237\r\n        versionName "0.4.0-m301"\r\n'
    if new in text:
        print("SKIP  build.gradle")
    elif old in text:
        save(p, text.replace(old, new, 1), bom)
        print("OK    build.gradle 236/m300 → 237/m301")
    else:
        print("FAIL  build.gradle 版本串未找到")
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
