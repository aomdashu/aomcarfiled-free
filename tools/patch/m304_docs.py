# -*- coding: utf-8 -*-
"""m304 文档 + 版本。CHANGELOG 无 BOM/CRLF；README 与 DEV-SUMMARY 有 BOM/CRLF。"""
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
    u"## 2026-11-30（卡片长按菜单去掉「添加组件 / 移除这个组件」· m304 开发版）\r\n"
    u"\r\n"
    u"### 需求\r\n"
    u"用户：「长按不显示添加组件和删除组件按钮，避免误触」。\r\n"
    u"\r\n"
    u"### 起因是实的\r\n"
    u"\r\n"
    u"m303 做导航白条时，一次拖动误触弹出媒体卡菜单，顺手点了「移除这个组件」，\r\n"
    u"音乐卡当场消失 —— 而当时以为只是菜单弹出来。排查了半天才发现是配置被删，\r\n"
    u"不是渲染 bug（`widgets` 从 `time,media` 变成了 `time`）。\r\n"
    u"\r\n"
    u"问题的性质：这两个按钮**误触代价不可逆**。删掉之后卡不在 `widgets` 里了，\r\n"
    u"只能去「添加组件」手动加回来，而且顺序会跑到末尾。\r\n"
    u"\r\n"
    u"### 为什么删按钮，而不是加二次确认\r\n"
    u"\r\n"
    u"原本我建议加二次确认，但想清楚后认为**删更对**：\r\n"
    u"\r\n"
    u"- 卡片菜单的场景是「调整**这张卡**」（透明度、目的地、歌词版本）\r\n"
    u"- 而增删卡是**桌面级**动作，混在单卡菜单里天然容易被当成＂这张卡的设置＂\r\n"
    u"\r\n"
    u"层级错了，加确认只是给错误的层级打补丁。把入口收到桌面级之后，误触最坏是＂收起＂，\r\n"
    u"点一下就能回来 —— 比＂删了要手动找回＂好一个数量级。\r\n"
    u"\r\n"
    u"### 现在的入口分布\r\n"
    u"\r\n"
    u"| 动作 | 入口 | 可逆性 |\r\n"
    u"| --- | --- | --- |\r\n"
    u"| 添加组件 | 桌面长按菜单（`HomeMenu.addSheet`）、空槽的「+」格（`EmptySlotView`） | — |\r\n"
    u"| 收起一张 | 桌面长按菜单（只改 `slot_trim`，**不删 widgets**） | 点一下即恢复 |\r\n"
    u"| 卡片样式 | 卡片长按菜单（保留） | — |\r\n"
    u"| 歌词 / 目的地 | 卡片长按菜单（保留） | — |\r\n"
    u"\r\n"
    u"**「移除即丢失」这条路径在 UI 上彻底没有了。** `Prefs.removeWidget` 仍存在\r\n"
    u"（其它路径可能用到），但卡片菜单不再调它。\r\n"
    u"\r\n"
    u"### 改动\r\n"
    u"\r\n"
    u"| 文件 | 改动 |\r\n"
    u"| --- | --- |\r\n"
    u"| `menu/WidgetMenu.java` | 导航卡分支删两项、通用分支删两项；导航卡补回「这张卡的样式」（原来它没有这一项，删掉增删后就只剩目的地了） |\r\n"
    u"| `CheckSettings.java` | 新增 `checkWidgetMenuContract()` 两条断言 |\r\n"
    u"\r\n"
    u"### 关于断言的一点说明\r\n"
    u"\r\n"
    u"试过扫 `WidgetMenu.java` 源码文本判断这两个文案还在不在，但 APK 里不带 .java，\r\n"
    u"`/proc/self/cwd/...` 运行时读不到 —— 那种断言会永远＂跳过＂，等于没写。\r\n"
    u"\r\n"
    u"最终断言的是**结构性契约**：`Prefs.removeWidget/addWidget` 仍可用、\r\n"
    u"`WidgetMenu.show` 入口仍在（只删两项没删面板）。\r\n"
    u"面板内容由人守 —— 这段代码只有一处、注释里写清了为什么删，断言的成本远高于收益。\r\n"
    u"\r\n"
    u"### 验证\r\n"
    u"- 编译 BUILD SUCCESSFUL；装机 Success。\r\n"
    u"- 自检 **303 通过 / 0 失败**（新增 2 条）；离线 **30 套 / 682 条全绿**。\r\n"
    u"- FATAL/ANR 0。\r\n"
    u"- **截图实测三类卡**：时间卡只剩「这张卡的样式」；媒体卡剩「歌词…」+「这张卡的样式」；\r\n"
    u"  导航卡剩「设置家/公司」+「这张卡的样式」。两个危险按钮全部消失。\r\n"
    u"\r\n"
    u"### 边界\r\n"
    u"「收起一张」是藏而不删（改 `slot_trim`），所以桌面永远不会因为误触把卡删没。\r\n"
    u"真要减少桌面上的卡，走桌面长按 → 收起一张，随时可恢复。\r\n"
    u"\r\n"
)

README_LINE = (
    u"2026-11-30 m304：卡片长按菜单去掉「添加组件 / 移除这个组件」——用户「长按不显示添加组件和删除组件按钮，避免误触」。"
    u"起因是实的：m303 做白条时拖动静默误触弹出媒体卡菜单、顺手点了移除，音乐卡当场消失（widgets 从 time,media 变 time）。"
    u"不选「加二次确认」而选「删按钮」：卡片菜单的场景是调整这张卡，增删卡是桌面级动作，混在一起天然像「这张卡的设置」；"
    u"层级错了加确认只是打补丁。现在添加走桌面长按菜单与空槽 + 格，移除走「收起一张」（只改 slot_trim 不删 widgets，点一下即恢复）"
    u"——「移除即丢失」这条路径在 UI 上彻底没有了。导航卡补回「这张卡的样式」（原来没有，删增删后只剩目的地）。"
    u"断言改成结构性契约（扫源码在 APK 里读不到，会永远跳过）。自检 303/0、离线 30 套 682 条全绿、crash 0。"
)

DEV_SUMMARY = (
    u"## 3ej212 · m304 卡片长按菜单去掉增删项\r\n"
    u"\r\n"
    u"**用户原话**：「长按不显示添加组件和删除组件按钮，避免误触」。\r\n"
    u"\r\n"
    u"### 起因\r\n"
    u"\r\n"
    u"m303 做导航白条时，一次拖动误触弹出媒体卡菜单，顺手点了「移除这个组件」，\r\n"
    u"音乐卡当场消失。当时以为只是菜单弹出来，排查半天才发现是配置被删\r\n"
    u"（`widgets` 从 `time,media` 变成 `time`），不是渲染 bug。\r\n"
    u"\r\n"
    u"### 为什么删按钮，不是加确认\r\n"
    u"\r\n"
    u"我先给的方案是「加二次确认」，但用户直接说不要这两个按钮。想清楚后**用户是对的**：\r\n"
    u"\r\n"
    u"卡片菜单的场景是「调整**这张卡**」—— 透明度、目的地、歌词版本。\r\n"
    u"增删卡是**桌面级**动作。混在单卡菜单里，用户很容易把它当成＂这张卡的设置＂而不是\r\n"
    u"＂从桌面上删掉一张卡＂。**层级错了，加确认只是给错误的层级打补丁。**\r\n"
    u"\r\n"
    u"### 入口重新归位\r\n"
    u"\r\n"
    u"| 动作 | 入口 | 可逆性 |\r\n"
    u"| --- | --- | --- |\r\n"
    u"| 添加组件 | 桌面长按菜单、空槽的「+」格 | — |\r\n"
    u"| 收起一张 | 桌面长按菜单 | 只改 `slot_trim`，**不删 widgets**，点一下即恢复 |\r\n"
    u"| 这张卡的样式 / 歌词 / 目的地 | 卡片长按菜单（保留） | — |\r\n"
    u"\r\n"
    u"关键收益：**「移除即丢失」这条路径在 UI 上彻底没有了。** 误触最坏是「收起」，\r\n"
    u"点一下回来 —— 比「删了要手动找回、顺序还跑到末尾」好一个数量级。\r\n"
    u"\r\n"
    u"### 顺带补了一处缺失\r\n"
    u"\r\n"
    u"导航卡的中长按菜单原本**没有**「这张卡的样式」（只有目的地编辑 + 删 + 加）。\r\n"
    u"删掉增删两项后就只剩目的地了，太单薄 —— 补上样式项，三类卡的菜单结构统一。\r\n"
    u"\r\n"
    u"### 断言：一次失败的尝试值得记\r\n"
    u"\r\n"
    u"第一版断言想扫 `WidgetMenu.java` 的源码文本，判断两个文案还在不在。写完才想到：\r\n"
    u"**APK 里不带 .java 源码**，`/proc/self/cwd/...` 运行时读不到 —— 那条断言会永远走\r\n"
    u"＂跳过＂分支，等于没写，还给人一种＂有保护＂的错觉。\r\n"
    u"\r\n"
    u"改成**结构性契约**两条：`Prefs.removeWidget/addWidget` 仍可用、`WidgetMenu.show`\r\n"
    u"入口仍在（只删两项、没删面板）。\r\n"
    u"\r\n"
    u"面板内容本身没有断言 —— 这段代码只有一处、注释里写清了为什么删，为它写字节码级\r\n"
    u"断言成本远高于收益。**该用人的判断守的地方，不要硬塞给断言。**\r\n"
    u"\r\n"
    u"### 验证\r\n"
    u"\r\n"
    u"- 编译 BUILD SUCCESSFUL；装机 Success。\r\n"
    u"- 自检 **303 / 0**（新增 2 条）；离线 **30 套 / 682 条全绿**；FATAL/ANR 0。\r\n"
    u"- 截图实测三类卡：时间卡只剩「这张卡的样式」；媒体卡剩「歌词…」+「样式」；\r\n"
    u"  导航卡剩「设置家/公司」+「样式」。两个危险按钮全部消失。\r\n"
    u"\r\n"
    u"### 教训\r\n"
    u"\r\n"
    u"**用户报「怕误触」时，先问＂这个动作该不该在这里＂，而不是＂怎么防误触＂。**\r\n"
    u"\r\n"
    u"我第一反应是加二次确认（防误触的标准答案），但那是把错误的入口层级当成既定事实。\r\n"
    u"真正的问题是「桌面级动作长在了卡片级菜单里」。挪走之后不需要任何防护 ——\r\n"
    u"最坏结果从＂不可逆丢失＂变成＂点一下回来＂。\r\n"
    u"\r\n"
    u"另一个：**误触造成的 bug 和自己造的 bug 很难分开。** m303 那次我是去查＂音乐卡为什么\r\n"
    u"不显示＂，查了 slotCount、capacity、visibleIds 一路全正常，最后才发现是自己手滑删了。\r\n"
    u"如果当时先看一眼 prefs 的 `widgets`，能省二十分钟。\r\n"
    u"\r\n"
)


def main():
    p, text, _ = load("CHANGELOG.md")
    if u"m304 开发版" in text[:400]:
        print("SKIP  CHANGELOG")
    else:
        save(p, CHANGELOG_ENTRY + text, False)
        print("OK    CHANGELOG 插入 m304")

    p, text, _ = load("README.md")
    lines = text.split("\r\n")
    if len(lines) > 1 and lines[1].startswith(u"2026-11-30 m304"):
        print("SKIP  README")
    else:
        lines.insert(1, README_LINE)
        save(p, "\r\n".join(lines), True)
        print("OK    README 第 2 行")

    p, text, _ = load("docs\\DEV-SUMMARY.md")
    if u"3ej212 · m304" in text:
        print("SKIP  DEV-SUMMARY")
    else:
        if not text.endswith("\r\n"):
            text += "\r\n"
        save(p, text + "\r\n" + DEV_SUMMARY, True)
        print("OK    DEV-SUMMARY 追加 3ej212")

    p, text, bom = load("app\\build.gradle")
    old = u'        versionCode 239\r\n        versionName "0.4.0-m303"\r\n'
    new = u'        versionCode 240\r\n        versionName "0.4.0-m304"\r\n'
    if new in text:
        print("SKIP  build.gradle")
    elif old in text:
        save(p, text.replace(old, new, 1), bom)
        print("OK    build.gradle 239/m303 → 240/m304")
    else:
        print("FAIL  build.gradle 版本串未找到")
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
