# -*- coding: utf-8 -*-
"""m112 文档：CHANGELOG 头条 + README §4.198 + DEV 3ej61。

红线：只做「原文 + 新增」，绝不覆盖式写入（m102 事故原因）；README/DEV 带 BOM，
CHANGELOG 不带；全 CRLF。已存在同名小节时 SKIP。
"""
import os
import sys

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))


def load(rel):
    b = open(os.path.join(ROOT, rel), "rb").read()
    bom = b.startswith(b"\xef\xbb\xbf")
    if bom:
        b = b[3:]
    return b.decode("utf-8"), bom


def save(rel, s, bom):
    data = ("\ufeff" if bom else "") + s.replace("\r\n", "\n").replace("\n", "\r\n")
    open(os.path.join(ROOT, rel), "wb").write(data.encode("utf-8"))


CHANGELOG_ENTRY = """## 2026-11-16（昼夜模式瘦身：删固定时间 / 改名 / 分组重排 · m112 发布）

- 需求：「昼夜切换删除无用选项，模式删除固定时间，总是日间改名日间模式，夜间模式，优化分组设置」。上一轮同题需求被 429 拦下过，当时还点名要删「固定时间+屏幕亮度」与「跟随高德车机」。
- 删掉的：模式 `TIME`（固定时间）与 `TIME_BRIGHTNESS`（固定时间+屏幕亮度）整族 —— `timeNight()` / `usesClock()` / `setSchedule()` / `dayStart()` / `nightStart()` 与设置页两条起止时间行一并下线；「跟随高德车机 · 暂不可用」这条只声明不工作的占位行；手动模式下那张「当前模式无需额外参数」空卡。9 个模式 → **7 个**。
- 改名：`总是日间`→`日间模式`、`总是夜间`→`夜间模式`、`跟随安卓系统`→`跟随系统`。分组从「一坨 10 行」重排成 **手动指定（日间/夜间）/ 自动判断（跟随系统、跟随系统亮度、日出日落、哈弗 H6 大灯、日出日落+屏幕亮度）/ 当前模式参数（需要才出现）/ 切换设置（延迟 + 同步昼夜至高德）** 四组。
- 编号前移 + 迁移：`DAY0 NIGHT1 SYSTEM2 BRIGHTNESS3 SUN4 HEADLIGHTS5 SUN_BRIGHTNESS6`、`MODE_MAX=6`；历史 prefs 的 `night_mode` 经 `DayNightPolicy.migratedMode()` 一次性迁移（旧 3 固定时间→日出日落、旧 7 固定时间+亮度→日出日落+亮度、旧 8→组合、越界→夜间），用独立标记 `night_mode_v2` 落盘 —— 新旧在 3~6 段语义不同，没标记直接 clamp 会把「跟随系统亮度」读成「日出日落」。`desiredNight()` 同步去掉分钟/起止三个参数。
- 验证：离线 **17 套 491/0**（`day_night_policy` 53 项，删 12 条时间窗用例、新增编号表与迁移表用例）；装机自检 **140/0**（+2，含「在真 prefs 上写旧值 3 → `mode()` 返回日出日落并落标记」的端到端迁移断言）；crash 空；`0.4.0-m112` / code 104。实机 2×2（`shots/m112/m112_evidence.png`）：A 改前 9 模式含固定时间；B 改后「手动指定」只剩日间/夜间模式且夜间模式勾选；C 自动判断 5 项 + 切换设置；D 切到「跟随系统亮度」后参数组只展开亮度阈值，桌面同时按阈值翻成浅色（模式真的生效）。
- 交付 `dist/legacy-home-m112-release.apk` 504941 B / `468944722b1f4b233d5e` / code 104 / `0.4.0-m112`，单 dex + V1/V2；m111 及更早包哈希未变。

"""

README_SECTION = """
### 4.198 m112（2026-11-16，昼夜模式瘦身：删固定时间、改名、分组重排）

**需求**：「昼夜切换删除无用选项，模式删除固定时间，总是日间改名日间模式，夜间模式，优化分组设置」。上一轮同题需求被 429 拦下过，当时还点名要删「固定时间+屏幕亮度」与「跟随高德车机」。

**删了什么**

| 项 | 为什么删 |
|---|---|
| 模式「固定时间」`TIME` | 要手填日间/夜间两个时刻才可用，语义与「日出日落」重复，把「几点算晚上」的维护推给用户 |
| 模式「固定时间+屏幕亮度」`TIME_BRIGHTNESS` | 同上；组合的另一半已删，留着是无主组合 |
| 「跟随高德车机 · 暂不可用」 | 只是一个「声明自己不工作」的占位行：没有协议、点了没有任何效果 |
| 「当前模式无需额外参数」 | 手动模式下参数组本来就没有行，这句只为填满一张空卡 |

连带下线的死代码：`DayNightPolicy.timeNight()`、`usesClock()`、`NightMode.setSchedule()` / `dayStart()` / `nightStart()`、设置页两条起止时间行与 `clock()` 格式化。9 个模式 → **7 个**。

**改名与分组**

| 旧 | 新 |
|---|---|
| 总是日间 | 日间模式 |
| 总是夜间 | 夜间模式 |
| 跟随安卓系统 | 跟随系统 |
| 固定时间 / 固定时间+屏幕亮度 | ——（删除） |

页面从「标题 + 10 行平铺 + 参数 + 策略」重排为四组：

1. **手动指定**：日间模式、夜间模式（点了就把配色定死）；
2. **自动判断**：跟随系统、跟随系统亮度、日出日落、哈弗 H6 大灯、日出日落+屏幕亮度；
3. **当前模式参数**：只在选中模式真需要时出现（亮度阈值 / 日出日落位置 / 大灯信号状态），手动模式不再出空卡；
4. **切换设置**：昼夜切换延迟、同步昼夜至高德。

**编号前移与迁移**

`DAY=0 NIGHT=1 SYSTEM=2 BRIGHTNESS=3 SUN=4 HEADLIGHTS=5 SUN_BRIGHTNESS=6`、`MODE_MAX=6`。新旧编号在 3~6 段语义不同（旧 4 = 跟随系统亮度，新 4 = 日出日落），所以不能靠 clamp 猜：`NightMode.mode()` 用独立标记 `night_mode_v2` 判断「这份 prefs 是否已迁移」，迁移与标记在同一次 `edit()` 落盘，监听重入时读到的已是新值。迁移表 `DayNightPolicy.migratedMode(int)`：

| 旧值 | 含义 | 新值 |
|---|---|---|
| 0 / 1 / 2 | 日间 / 夜间 / 跟随系统 | 0 / 1 / 2 |
| 3 | 固定时间 | 4 日出日落 |
| 4 | 跟随系统亮度 | 3 |
| 5 | 日出日落 | 4 |
| 6 | 哈弗 H6 大灯 | 5 |
| 7 | 固定时间+屏幕亮度 | 6 日出日落+屏幕亮度 |
| 8 | 日出日落+屏幕亮度 | 6 |
| 其它 | 越界 | 1 夜间 |

`desiredNight()` 同时去掉 `minute / dayStart / nightStart` 三个参数（已经没有模式用本地分钟），`combinedNight()` 只对 `SUN_BRIGHTNESS` 生效。

**验证**：离线 **17 套 491/0**（`day_night_policy` 53 项，删 12 条时间窗用例，新增编号表与迁移表用例）；装机自检 **140/0**（+2，含端到端迁移：在真 prefs 写旧值 3 → `mode()` 返回日出日落并落 `night_mode_v2`，随后还原）；crash 空。实机 2×2（`shots/m112/m112_evidence.png`）：A 改前 9 模式含固定时间；B 改后「手动指定」只剩两条且夜间模式带 ✓；C 自动判断 5 项与切换设置；D 切「跟随系统亮度」后参数组只展开亮度阈值，桌面同时按阈值翻浅（模式真实生效）。

**边界**：迁移是惰性的 —— 升级后首次读 `night_mode` 就完成，不必先打开设置页；迁到「日出日落」的模式需要天气城市坐标，未配置时按 `modeHint` 的说明回退跟随系统。卸载重装不涉及迁移。

**交付**：`dist/legacy-home-m112-release.apk` 504941 B / `468944722b1f4b233d5e` / code 104 / `0.4.0-m112`，单 dex + V1/V2；m111 及更早包哈希未变。

"""

DEV_SECTION = """
## 3ej61 m112（2026-11-16，昼夜模式瘦身：删固定时间、改名、分组重排）

### 1. 需求

「昼夜切换删除无用选项，模式删除固定时间，总是日间改名日间模式，夜间模式，优化分组设置」；上一轮被 429 拦下的同题里还点名删「固定时间+屏幕亮度」「跟随高德车机」。执行时按「宁删占位、不删真数据源」取舍：`日出日落`（有杭州坐标，实测可用）、`跟随系统亮度`、`哈弗 H6 大灯`（m107 接入的嘟嘟/德赛西威协议）全部保留，`固定时间`两兄弟与占位行删除。

### 2. 代码改动

**`data/DayNightPolicy.java`**：删 `TIME` / `TIME_BRIGHTNESS` 常量与 `timeNight()`、`usesClock()`；编号前移为 `DAY0 NIGHT1 SYSTEM2 BRIGHTNESS3 SUN4 HEADLIGHTS5 SUN_BRIGHTNESS6`，`MODE_MAX=6`；`usesBrightness` 只剩 `BRIGHTNESS | SUN_BRIGHTNESS`；`desiredNight` 两个重载去掉 `minute/dayStart/nightStart`（旧的 10 参重载删除，19 处调用点同步改）；`combinedNight` 只认 `SUN_BRIGHTNESS`；新增纯函数 `migratedMode(int legacy)` 承载迁移表。

**`data/NightMode.java`**：`MODE_NAMES` 7 项并按新序命名；`mode()` 加一次性迁移：`night_mode_v2` 未置位时按 `migratedMode()` 改写并置位（同一次 `edit()` 落盘，`PREFERENCE` 监听重入时读到的是新值）；`setMode()` 同步置位，避免首装点第一下时被当成旧值迁移一次；删 `dayStart/nightStart/setSchedule` 与 `evaluate` 里的本地分钟计算、`java.util.Calendar` 导入。

**`ui/NightSettings.java`**：整页重排 —— 循环 `MODE_NAMES` 建行，按 `mode <= DayNightPolicy.NIGHT` 分到「手动指定」，其余进「自动判断」；参数组只在非空时 `SettingsGroup.group`；删「跟随高德车机 · 暂不可用」行、时间起止行、空卡行与 `clock()`；`modeHint` 去掉 `TIME` / `TIME_BRIGHTNESS` 分支。

### 3. 迁移为什么必须带标记

旧 4 = 跟随系统亮度，新 4 = 日出日落；旧 3 = 固定时间，新 3 = 跟随系统亮度。只做 `clamp(raw, 0, 6)` 会把「跟随系统亮度」的用户静默改成「日出日落」，反之亦然。`night_mode_v2` 把「这是新编号」这件事单独记一笔，读写两侧都认为「没标记 = 旧值」，避免任何猜测。

### 4. 验证

离线 `bash tools/checks/run.sh`：**17 套 491/0**，其中 `day_night_policy` 53 项 —— 删除 12 条时间窗/usesClock 用例，新增「m112 模式编号与上限」「旧编号迁移表」（含 -1 与 9 越界）。装机 `SelfCheckActivity`：**140/0**，新增两条 —— `旧编号一次性迁移不张冠李戴`（纯函数）、`旧值 3 在真 prefs 上迁到日出日落`（写 prefs → `mode()` → 断言 4 与标记 → 还原原值，`finally` 兜底）。crash 空。

### 5. 实机取证

`shots/m112/m112_evidence.png`：A 改前页（9 模式 + 固定时间）；B 改后顶部（手动指定两行、夜间模式 ✓）；C 自动判断 5 行 + 切换设置；D 切「跟随系统亮度」后「当前模式参数」只展开亮度阈值，桌面同时由阈值翻成浅色 —— 说明模式真的在生效，不是只有 UI 变了。取证后已切回「夜间模式」（迁移前的原状态），前台回 `HomeActivity`。

**交付**：`dist/legacy-home-m112-release.apk` 504941 B / `468944722b1f4b233d5e`（SHA256 `468944722b1f4b233d5e3d95939757504387c321c87cd6ff781a07e766946179`）/ code 104 / `0.4.0-m112`。
"""


def patch_tail(rel, block, marker, head=False):
    s, bom = load(rel)
    if marker in s:
        print("SKIP  %s  %s" % (rel, marker))
        return
    s = block + s if head else s + block
    save(rel, s, bom)
    print("APPLY %s  +%d chars" % (rel, len(block)))


patch_tail("CHANGELOG.md", CHANGELOG_ENTRY, "m112 发布", head=True)
patch_tail("README.md", README_SECTION, "### 4.198 m112")
patch_tail("docs/DEV-SUMMARY.md", DEV_SECTION, "## 3ej61 m112")
print("done")
