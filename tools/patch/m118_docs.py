# -*- coding: utf-8 -*-
"""m118 文档：CHANGELOG 头条 + README 4.204 + DEV-SUMMARY 3ej67。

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
## 2026-11-16（表盘刻度改为解析布点 · m118 发布）

- 需求：「表盘刻度需要对称」。
- 根因是两条，都出在 `ensureDialTicks` 的 PathMeasure 布点上：
  - **12 点被排在两根齿之间**。旧代码假设 `Path.addRoundRect` 的起点在顶边左端，于是取 `s0 = halfW - cr` 当 12 点。实测该 Path 的起点落在**左侧直边**，12 点在路径上的真实位置差一个 `π·cr/2`，整圈相位跟着偏。像素扫描顶边 `y=26` 一行坐实：旧序列 912…1217.5 关于 1064.75 对称，但 1064.75 处**没有**齿，最近两根在 1053 / 1076.5（各偏 11.75px，正好半格）。
  - **长齿靠距离阈值判**。旧代码用 `dxn/dyn` 判断「贴近某边中点 / 在圆角上」，命中的格点数随盘形和相位变化，四角常态是「某角 2 根、某角 1 根、某角 0 根」—— 即使整圈均布也读得出不齐。
- 改法：几何从 Android Path 里拿出来，做成纯函数 `data/DialTicks`。圆角矩形按 12 段（4 直边各拆左右半 + 4 段 90° 弧）解析参数化，从 12 点顺时针等弧长取点，法线由段几何直接给出；齿数 `round(total/step/4)*4` 强制 **4 的倍数**（3/6/9 必落点）；长齿改**按索引**给 —— 每四分之一圈第 0 格（12/3/6/9）+ 第 `ci` 格（角弧中点所在格），`ci` 由几何算出且四角共用，共 8 根，四向镜像由构造保证。
- `ClockWidget` 删掉 `dialRing` / `dialMeasure` / `dialPosition` 三个字段与 `Path`、`PathMeasure` 两个 import，`ensureDialTicks` 只剩「算齿数 → 布点」两行调用；仍是尺寸/密度变化时才重算，绘制帧只读数组，零分配不变。
- 验证：离线 **19 套 610/0**（新增第 19 套 `dialticks` 83 项：五种盘形 × 「齿数 4 倍数 / 12·3·6·9 四点精确 / 左右上下严格镜像 / 全部齿贴在轮廓上 / 全部朝盘心 / 8 根长齿 / 四象限各 2 根 / 角长齿同相位」，外加周长与圆角夹取的兜底）；装机自检 **158/0**（+3）；crash 空。像素复测 `y=26`：新序列 934…1206 中心 **1070 有齿**、逐对镜像、间距 22.7 一致。
- 交付 `dist/legacy-home-m118-release.apk` 546996 B / `647bf1b04200727980e2` / code 110 / `0.4.0-m118`，单 dex + V1/V2；m117 及更早包哈希未变。
""".lstrip("\n")

README_SEC = """
### 4.204 m118（2026-11-16，表盘刻度改为解析布点）

**需求**：「表盘刻度需要对称」。

**根因**

旧的 `ensureDialTicks` 用 `Path.addRoundRect` + `PathMeasure` 按周长均布，错在前提：

| 问题 | 具体表现 |
|---|---|
| 起点假设错 | 代码取 `s0 = halfW - cr` 当 12 点，前提是路径起点在顶边左端。实测起点在**左侧直边**，12 点在路径上差 `π·cr/2` → 整圈相位偏移，顶边正中落在两根齿**之间** |
| 长齿靠阈值 | `dxn/dyn` 归一化距离判「贴近中点 / 在圆角上」，命中格数随盘形相位变化 → 四角常出现「2 根 / 1 根 / 0 根」 |

像素扫描顶边 `y = 26` 一行即可复现：旧序列 `912 … 1217.5` 关于 `1064.75` 对称，但该点**没有齿**，最近两根在 `1053 / 1076.5`，各偏 11.75px（正好半格）。

**改法**

几何从 Android Path 里拿出来，做成纯函数 `data/DialTicks`：

- 圆角矩形按 **12 段**解析参数化（4 直边各拆左右半 + 4 段 90° 弧），从 12 点顺时针**等弧长**取点，法线由段几何直接给出；
- 齿数 `round(total / step / 4) * 4`，**强制 4 的倍数** → 3 / 6 / 9 必然落点；实机仍是 48 根，齿距不变；
- 长齿改**按索引**给：每四分之一圈的第 0 格（12/3/6/9）+ 第 `ci` 格（角弧中点所在格）。`ci` 由几何算出、四角共用，所以「四角都有、且都在同一相对位置」是构造保证。合计 8 根。

`ClockWidget` 删掉 `dialRing`/`dialMeasure`/`dialPosition` 与两个 import，`ensureDialTicks` 只剩两行调用；缓存键（宽/高/密度）不变，绘制帧零分配不变。

**验证**

- 离线 **19 套 610/0**，新增第 19 套 `dialticks` **83 项**：五种盘形（实机扁盘 / 正方盘 / 竖窄盘 / 直角盘 / 胶囊盘）× 「齿数 4 倍数 / 四点精确 / 左右镜像 / 上下镜像 / 全部齿在轮廓上 / 全部朝盘心 / 8 根长齿 / 四象限各 2 根 / 角长齿同相位」，外加周长、圆角夹取、非法输入的兜底。
- 装机自检 **158/0**（+3：齿数 4 倍数且四点落准、左右严格镜像 < 0.6px、长齿 8 根四象限各 2）；crash 空。
- 像素复测 `y = 26`：新序列 `934 … 1206`，中心 **`1070` 有齿**，左右逐对镜像，间距 22.7 一致（旧 23.5）。对比图 `shots/m118/m118_evidence.png`、12 点高倍局部 `shots/m118/m118_top12.png`。

**边界**：齿数上限仍是 120，盘更扁时先撞上限再加密度；角长齿取的是「离角弧中点最近的那个格点」，与理论中点最多差半格（实机 < 0.5 slot ≈ 11px，肉眼在弧上读不出）。`DialTicks` 不依赖 Android，日后调盘形可以直接离线验。

**交付**：`dist/legacy-home-m118-release.apk` 546996 B / `647bf1b04200727980e2` / code 110 / `0.4.0-m118`，单 dex + V1/V2；m117 及更早包哈希未变。
""".lstrip("\n")

DEV_SEC = """
## 3ej67 m118（2026-11-16，表盘刻度解析布点）

**背景**：用户「表盘刻度需要对称」。旧 `ensureDialTicks` 走 PathMeasure，12 点相位偏半格（起点假设错）、四角长齿数量随盘形随机（距离阈值判）。

**改动**

- 新增 `data/DialTicks.java`（纯 Java，零 Android 依赖）
  - `clampR / perimeter / count / cornerSlot / fill`；
  - 12 段解析参数化（A,P,B,B,P,A,A,P,B,B,P,A），i = 0 在 12 点，顺时针等弧长；
  - `count()` 强制 4 的倍数并夹 [48,120]；`fill()` 按索引给长齿（四中点 + 角相位 `ci`，共 8 根），法线直接取段几何。
- `ClockWidget.java`
  - 删 `dialRing` / `dialMeasure` / `dialPosition` 字段与 `import android.graphics.Path`、`PathMeasure`；
  - `ensureDialTicks` 改为 `DialTicks.perimeter → count → fill` 两步调用。
- `SelfCheckActivity.checkDialTicks()`（+3 条）：齿数 4 倍数且四点落准、左右镜像 < 0.6px、长齿 8 根四象限各 2。
- `tools/checks/DialTicksCheck.java`（83 项）+ 挂进 `run.sh` 第 19 套。
- `app/build.gradle`：code 109 → 110，`0.4.0-m117` → `0.4.0-m118`。

**判据**

- 「对称」这类视觉要求必须落到可断言的数学性质上，否则只能靠截图目测：`n % 4 == 0`（中点落点）、镜像偏差 < 0.6px、长齿四象限计数相等。
- 不要用「距离阈值」给长齿：阈值命中的格点数随盘形与相位漂移。用**索引 + 相位**（`i % q == 0` 与 `i % q == ci`）才能四角一致。
- Android 的 `Path` 起点不可假设：要么用 `getPosTan(0)` 校准，要么干脆自己参数化。本次选后者 —— 顺带把几何变成可离线测的纯函数。

**验证**：离线 19 套 610/0（+83）；自检 158/0（+3）；crash 空；像素 `y=26` 旧中心无齿 → 新中心有齿，间距 22.7 逐对镜像。

**交付**：`dist/legacy-home-m118-release.apk` 546996 B / `647bf1b04200727980e2` / code 110。
""".lstrip("\n")

s, bom = load(CL)
if "m118 发布" in s[:2000]:
    print("CHANGELOG: skip")
else:
    assert s.startswith("## "), "CHANGELOG 首行不是二级标题"
    save(CL, crlf(CHANGELOG_HEAD) + "\r\n" + s, False)
    print("CHANGELOG: ok")

s, bom = load(RM)
if "### 4.204 m118" in s:
    print("README: skip")
else:
    seg = s.rstrip("\r\n")
    s2 = seg + "\r\n\r\n" + crlf(README_SEC.rstrip("\n")) + "\r\n"
    assert s2.startswith(seg[:200])
    save(RM, s2, True)
    print("README: ok")

s, bom = load(DV)
if "## 3ej67 m118" in s:
    print("DEV: skip")
else:
    seg = s.rstrip("\r\n")
    s2 = seg + "\r\n\r\n" + crlf(DEV_SEC.rstrip("\n")) + "\r\n"
    save(DV, s2, True)
    print("DEV: ok")
