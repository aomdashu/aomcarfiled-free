# -*- coding: utf-8 -*-
"""m124 文档：CHANGELOG 头条 + README 4.210 + DEV-SUMMARY 3ej73。

红线：只在原文前/后追加。CHANGELOG 无 BOM，README / DEV 带 BOM，全 CRLF。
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
## 2026-11-16（负一屏 dock 栏长按改透明度 · m124 发布）

- 需求：「负一屏长按dock栏可以修改透明度」。
- 入口：长按 dock 底板（应用页按钮右侧那条圆角栏）的空白处直接弹面板；长按已有应用的格子，菜单里也加了「Dock 透明度」一项。面板四项一屏可见：更透明 −10% / 更实 +10% / 100% 不透明 / 跟随全局。每一步都即时落盘、即时重刷底板，并留在本面板连调。
- 口径：新增偏好 `garden_dock_alpha`，默认 **-1 = 跟随全局组件透明度**（旧用户逐像素不变）；0~100 是用户明确给的独立覆盖，**白天也不再抬 62% 可读性地板** —— 亲手选了 30% 就必须立刻看到 30%，不能出现「调了没反应」。只改底板填充色，描边、圆角、图标、文字、开关和其它负一屏卡片全部不动。
- 改法：新增纯函数 `data/GardenDockAlpha`（clamp / effective / plate），`GardenSystemToggles.dockPlateColor` 与 `GardenActivity.applyDockPlateAlpha` 共用；`GardenDockSlots` 的 Host 加 `onDockAlpha()`。
- 验证：实机长按弹面板（`shots/m124/panel2.png`）、格子菜单入口、−10% 连调与「跟随全局」复位均实测；底板 A/B（`shots/m124/ab.png`）调前深实、调后透出壁纸，图标文字清晰不变。离线 **22 套 574/0**（新增第 22 套 `garden_dock_alpha` 13 项）；装机自检 **163/0**（+1）；crash 空。
- 交付 `dist/legacy-home-m124-release.apk` 549315 B / `a5b4350efe30d942d67e` / code 116 / `0.4.0-m124`。
""".lstrip("\n")

README_SEC = """
### 4.210 m124（2026-11-16，负一屏 dock 栏长按改透明度）

**需求**：「负一屏长按dock栏可以修改透明度」。

**入口与交互**

| 入口 | 行为 |
|---|---|
| 长按 dock 底板的空白处（如格子行与开关胶囊之间、音乐卡文字外的底板） | 直接弹「Dock 透明度」面板 |
| 长按已有应用的格子 | 原菜单加一项「Dock 透明度」，点它进同一面板 |

面板四项一屏可见：**更透明 −10% / 更实 +10% / 100% 不透明 / 跟随全局**。每次点击立即写偏好、立即重刷底板，并重新打开面板（当前百分比实时更新），不用反复长按。「跟随全局」撤销覆盖，回到桌面「组件透明度」的口径。

**口径**

新增独立偏好 `garden_dock_alpha`：

- `-1`（默认）= 跟随全局组件透明度。夜间照旧用全局值；白天仍保留 62% 可读性地板（深色卡压亮壁纸时托住亮字），**旧用户观感逐像素不变**。
- `0~100` = 用户长按面板明确指定的底板不透明度，白天也不再抬那个 62% 地板。理由很直接：用户亲手选了 30%，界面却因为地板仍显示 62%，会被读成「调了没反应」。
- 作用域只有 **dock 底板的填充色**。描边、圆角、几何、格子图标、加号、系统开关、音乐卡文字都不动；全局「组件透明度」和其它负一屏卡片也不动。

**实现**

新增纯函数 `data/GardenDockAlpha`（`clampOverride` / `clampGlobal` / `effective` / `plate`），`Prefs.gardenDockAlpha()` 读写偏好；`GardenSystemToggles.dockPlateColor()` 与 `GardenActivity.applyDockPlateAlpha()` 共用同一个 `plate()` 口径，后者在每次调档和 `onResume` 时给底板 `GradientDrawable.setColor()`。`GardenDockSlots.Host` 增加 `onDockAlpha()`，让格子长按菜单复用同一面板。

**验证**

- 实机长按底板弹出面板（`shots/m124/panel2.png`），四项与取消一屏可见；长按应用格子，菜单读到「更换应用 / 清空这一格 / Dock 透明度」。
- 从 50% 连点两次「更透明 −10%」，面板当前值 50→40→30、偏好写入 30；点「跟随全局」后偏好回到 -1、面板恢复「跟随组件透明度 50%」。
- 底板 A/B（`shots/m124/ab.png`，上=改前 / 下=30%）：底板明显透出壁纸细节，图标与文字保持清晰。
- 离线 **22 套 574/0**（新增第 22 套 `garden_dock_alpha` 13 项）；装机自检 **163/0**（+1）；crash 空。
- 取证后偏好已复位为 -1，全局 `widget_alpha=50` 未动，设备回到前台桌面。

**交付**：`dist/legacy-home-m124-release.apk` 549315 B / `a5b4350efe30d942d67e` / code 116 / `0.4.0-m124`，单 dex + V1/V2。
""".lstrip("\n")

DEV_SEC = """
## 3ej73 m124（2026-11-16，负一屏 dock 栏长按改透明度）

**背景**：用户「负一屏长按dock栏可以修改透明度」。全局「组件透明度」本来就已经透过 `GardenTone.plate()` 管着 dock 底板，但入口在设置页里，且改它会连桌面卡片一起变 —— 需要就地入口与独立作用域。

**改动**

- 新增 `data/GardenDockAlpha.java`（纯函数）：`FOLLOW=-1`、`clampOverride/clampGlobal/effective/plate`。关键取舍：跟随全局时保留白天 62% 地板；显式覆盖时不再抬地板，避免「调了没反应」。
- `Prefs` 新增 `gardenDockAlpha/setGardenDockAlpha`（`garden_dock_alpha`，默认 -1）。
- `garden/GardenSystemToggles.dockPlateColor()` 改走纯函数；`GardenActivity` 新增 `applyDockPlateAlpha()`（只改底板 GradientDrawable 的 fill）、`showDockAlphaSheet()`、`dockAlphaStep()`，底板挂长按监听，`onResume` 重刷。
- `garden/GardenDockSlots.Host` 加 `onDockAlpha()`，已占用格子的长按菜单加「Dock 透明度」入口；空格保持原来的直接挑应用，不改 m68 行为。
- `SelfCheckActivity` +1 条；`tools/checks/GardenDockAlphaCheck.java` 13 项挂进 `run.sh` 第 22 套。
- `app/build.gradle`：code 115 → 116，`0.4.0-m123` → `0.4.0-m124`。

**判据**

- 「长按就能改」的入口要同时覆盖底板的空白区和带图标的格子：底板是子 View 之下的那层，只在空白处收到触摸；格子已有自己的长按菜单，就在菜单里加同一入口，不要抢掉原有的更换/清空动作。
- 独立覆盖要有「跟随全局」这个可回退状态（-1），否则用户只能靠记住原来的百分比来还原；默认 -1 同时保证老用户逐像素不变。
- 可读性地板只该护住「没人明确指定」的情况。用户显式给定数值后仍抬地板，等于把他的输入吞掉 —— 这类「调了没反应」比没有功能更糟。

**验证**：离线 22 套 574/0；自检 163/0；crash 空。面板、格子菜单、连调、复位与底板 A/B 截图见 `shots/m124/`。

**交付**：`dist/legacy-home-m124-release.apk` 549315 B / `a5b4350efe30d942d67e` / code 116。
""".lstrip("\n")

s, bom = load(CL)
if "m124 发布" in s[:2000]:
    print("CHANGELOG: skip")
else:
    assert s.startswith("## "), "CHANGELOG 首行不是二级标题"
    save(CL, crlf(CHANGELOG_HEAD) + "\r\n" + s, False)
    print("CHANGELOG: ok")

s, bom = load(RM)
if "### 4.210 m124" in s:
    print("README: skip")
else:
    seg = s.rstrip("\r\n")
    s2 = seg + "\r\n\r\n" + crlf(README_SEC.rstrip("\n")) + "\r\n"
    assert s2.startswith(seg[:200])
    save(RM, s2, True)
    print("README: ok")

s, bom = load(DV)
if "## 3ej73 m124" in s:
    print("DEV: skip")
else:
    seg = s.rstrip("\r\n")
    s2 = seg + "\r\n\r\n" + crlf(DEV_SEC.rstrip("\n")) + "\r\n"
    assert s2.startswith(seg[:200])
    save(DV, s2, True)
    print("DEV: ok")
