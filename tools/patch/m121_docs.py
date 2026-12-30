# -*- coding: utf-8 -*-
"""m121 文档：CHANGELOG 头条 + README 4.207 + DEV-SUMMARY 3ej70。

红线：只在原文后追加。CHANGELOG 无 BOM，README / DEV 带 BOM，全 CRLF。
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
## 2026-11-16（跟随系统亮度改名跟随屏幕亮度 · m121 发布）

- 需求：「昼夜模式跟随系统亮度改为跟随屏幕亮度」。
- 纯文案改名，不动判夜逻辑：`NightMode.MODE_NAMES[3]` 由「跟随系统亮度」改为「跟随屏幕亮度」；设置页参数行由「系统亮度 ≤ N / 255」改为「屏幕亮度 ≤ N / 255」；模式说明保持「屏幕亮度低于阈值时使用夜间模式」。
- 编号与迁移口径**不变**：仍是 `BRIGHTNESS=3`，`DayNightPolicy.migratedMode(4) == 3`；历史注释里「旧 4 = 跟随系统亮度」是迁移当时的名称，原样保留。
- 数据来源也不变：读 `Settings.System.SCREEN_BRIGHTNESS`（系统屏幕亮度设置值），自动亮度下具体背光由 ROM 决定 —— 改名只让措辞与「日出日落+屏幕亮度」一致，不声称能读到环境光或实际背光。
- 验证：设置页实机 `uiautomator dump` 读到「跟随屏幕亮度 / 屏幕亮度低于阈值时使用夜间模式」（`shots/m121/m121_evidence.png`）；离线 **19 套 541/0**；装机自检 **160/0**（+1 名称断言）；crash 空。
- 交付 `dist/legacy-home-m121-release.apk` 546983 B / `451bd610d4437995e256` / code 113 / `0.4.0-m121`。
""".lstrip("\n")

README_SEC = """
### 4.207 m121（2026-11-16，跟随系统亮度改名跟随屏幕亮度）

**需求**：「昼夜模式跟随系统亮度改为跟随屏幕亮度」。

**改动范围（只改名，不改行为）**

| 位置 | 改前 | 改后 |
|---|---|---|
| 设置页模式行 `NightMode.MODE_NAMES[3]` | 跟随系统亮度 | **跟随屏幕亮度** |
| 当前模式参数行 | 系统亮度 ≤ N / 255 时该条件成立 | **屏幕亮度** ≤ N / 255 时该条件成立 |
| 模式说明 `modeHint(BRIGHTNESS)` | 屏幕亮度低于阈值时使用夜间模式 | 不变（本来就是屏幕亮度） |

编号 `BRIGHTNESS=3`、阈值 `night_brightness`（默认 60）、ContentObserver 监听 `SCREEN_BRIGHTNESS`、组合模式 `SUN_BRIGHTNESS=6` 的 OR 判据，全部未动。`DayNightPolicy.migratedMode()` 与 `night_mode_v2` 迁移表也保持原样 —— 历史 prefs 里的「旧 4」在迁移当时确实叫「跟随系统亮度」，注释不作回溯改写。

**为什么只是改名**

本模式读的是 `Settings.System.SCREEN_BRIGHTNESS`（系统屏幕亮度设置值）。开启自动亮度后，系统如何把它映射到实际背光由 ROM 决定，本应用读不到环境光传感器，也不申请 `WRITE_SETTINGS`。因此新名称只是和组合模式「日出日落+屏幕亮度」统一措辞，不构成「改为读实际背光」的语义升级。

**验证**

- 实机设置页（`shots/m121/m121_evidence.png`）：自动判断组读到「跟随屏幕亮度 / 屏幕亮度低于阈值时使用夜间模式」，勾选态仍为「日间模式」，偏好未被取证过程改动。
- 离线 **19 套 541/0**（纯文案改动，用例数不变）。
- 装机自检 **160/0**（+1：`MODE_NAMES[BRIGHTNESS]` 必须等于「跟随屏幕亮度」，防止日后回退成旧名）。
- crash 空。

**交付**：`dist/legacy-home-m121-release.apk` 546983 B / `451bd610d4437995e256` / code 113 / `0.4.0-m121`，单 dex + V1/V2。
""".lstrip("\n")

DEV_SEC = """
## 3ej70 m121（2026-11-16，跟随系统亮度改名跟随屏幕亮度）

**背景**：用户「昼夜模式跟随系统亮度改为跟随屏幕亮度」。按 m112「总是日间改名日间模式」的同类口径处理为文案改名，不改判夜模型。

**改动**

- `data/NightMode.java`：`MODE_NAMES[3]` → 「跟随屏幕亮度」。
- `ui/NightSettings.java`：模式清单注释同步新名并标注 m121；亮度阈值参数行文案「系统亮度 ≤ 」→「屏幕亮度 ≤ 」。
- `SelfCheckActivity`：`checkDayNightModes` 组 +1 条名称断言（160/0）。
- `app/build.gradle`：code 112 → 113，`0.4.0-m120` → `0.4.0-m121`。

**判据**

- 改名不能碰编号：`BRIGHTNESS=3`、`migratedMode(4)=3` 有历史 prefs 兼容含义，动一个就会把老用户的「日出日落」读成亮度模式。
- 不要把历史注释里的旧名一起改掉：`NightMode.mode()` 与 `DayNightPolicyCheck` 里「旧 4 = 跟随系统亮度」描述的是迁移当时的 UI，改了反而丢失迁移依据。
- 这条名字断言**不能放进 `DayNightPolicyCheck`**：该套的编译路径不接 android.jar，`NightMode` 依赖 `android.app.Activity` 等类会整套编译失败（实测 18/19 套静默消失、台账写「存在失败」）。名字断言放装机自检即可。

**验证**：设置页 dump 见新名；离线 19 套 541/0；自检 160/0；crash 空。

**交付**：`dist/legacy-home-m121-release.apk` 546983 B / `451bd610d4437995e256` / code 113。
""".lstrip("\n")

s, bom = load(CL)
if "m121 发布" in s[:2000]:
    print("CHANGELOG: skip")
else:
    assert s.startswith("## "), "CHANGELOG 首行不是二级标题"
    save(CL, crlf(CHANGELOG_HEAD) + "\r\n" + s, False)
    print("CHANGELOG: ok")

s, bom = load(RM)
if "### 4.207 m121" in s:
    print("README: skip")
else:
    seg = s.rstrip("\r\n")
    s2 = seg + "\r\n\r\n" + crlf(README_SEC.rstrip("\n")) + "\r\n"
    assert s2.startswith(seg[:200])
    save(RM, s2, True)
    print("README: ok")

s, bom = load(DV)
if "## 3ej70 m121" in s:
    print("DEV: skip")
else:
    seg = s.rstrip("\r\n")
    s2 = seg + "\r\n\r\n" + crlf(DEV_SEC.rstrip("\n")) + "\r\n"
    assert s2.startswith(seg[:200])
    save(DV, s2, True)
    print("DEV: ok")
