# -*- coding: utf-8 -*-
"""m119 文档：CHANGELOG 头条 + README 4.205 + DEV-SUMMARY 3ej68。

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
## 2026-11-16（回退 m118 刻度重写 · m119 发布）

- 需求：「回退」。
- 撤掉 m118 的表盘刻度解析布点，恢复 m117 的 `Path + PathMeasure` 实现：
  - `ClockWidget`：恢复 `dialRing` / `dialMeasure` / `dialPosition` 三个字段与 `Path`、`PathMeasure` 两个 import，`ensureDialTicks` 换回 m117 原实现（`addRoundRect` 取周长、`s0 = halfW - cr` 当起点、按 `dxn/dyn` 归一化距离判长齿）；
  - 删 `data/DialTicks.java` 与 `tools/checks/DialTicksCheck.java`，`run.sh` 摘掉第 19 套；
  - `SelfCheckActivity` 删 `checkDialTicks()` 与其 3 条断言；
  - `docs/checks.json` 回到 18 套台账。
- 验证：离线 **18 套 527/0**（与 m117 同口径）；装机自检 **155/0**；crash 空。**同会话 A/B**（同一台模拟器先装 m117 再装 m119）顶边 `y=26` 刻度序列逐字一致：15 段、`928 … 1223`、中心位形完全相同；对比图 `shots/m119/cmp.png`。
- 交付 `dist/legacy-home-m119-release.apk` 545597 B / `aa706434700683f8898f` / code 111 / `0.4.0-m119`，单 dex 696576 B（与 m117 同大小，字节差异仅版本串与少量调试行号）；m118 包保留在 `dist` 未覆盖，可随时回装。
""".lstrip("\n")

README_SEC = """
### 4.205 m119（2026-11-16，回退 m118 刻度重写）

**需求**：「回退」。

**回退范围**

m118 把刻度几何搬到纯函数 `data/DialTicks`（解析参数化、`i = 0` 锁 12 点、齿数强制 4 的倍数、长齿按索引给 8 根）。数值上四向对称可断言，但实机观感与 m117 不同，本轮整块撤回：

| 文件 | 处理 |
|---|---|
| `widget/ClockWidget.java` | 恢复 `dialRing` / `dialMeasure` / `dialPosition` 字段与 `Path`、`PathMeasure` 两个 import；`ensureDialTicks` 换回 m117 原实现 |
| `data/DialTicks.java` | 删除 |
| `tools/checks/DialTicksCheck.java` | 删除，`run.sh` 摘掉第 19 套 |
| `SelfCheckActivity.java` | 删 `checkDialTicks()` 与 3 条断言、删调用 |
| `docs/checks.json` | 回到 18 套台账 |

回退后的 `ensureDialTicks`：`addRoundRect` → `PathMeasure.getLength()` → 按 `halfH * 0.22` 取齿距 → `s0 = halfW - cr` 起算、顺时针逐点 `getPosTan` → 端点朝盘心延伸 `baseLen` / `majorLen` → 长齿按 `dxn > 0.74 && dyn > 0.74 || dxn < 0.09 || dyn < 0.09` 判。即 m117 的原始行为，未作任何修补。

**验证**

- 离线 **18 套 527/0**（与 m117 完全同口径，`dialticks` 套已撤）。
- 装机自检 **155/0**（158 − 3，随断言一起撤）。
- **同会话 A/B**：同一台模拟器、同一布局偏好，先装 `m117` 截图、再装 `m119` 截图，顶边 `y = 26` 一行刻度序列逐字一致 —— 15 段，`928 / 952 / 974.5 / 997 / 1019 / 1042 / 1064.5 / 1086.5 / 1109 / 1132 / 1154 / 1171.5 / 1176.5 / 1199 / 1221`，中心位形、间距、段宽全同。
- dex 与 m117 同为 696576 B，字节差异只有 `0.4.0-m117` → `0.4.0-m119` 与少量调试行号；行为等价。
- crash 空；设备停在日间桌面。

**边界**：m118 的包 `dist/legacy-home-m118-release.apk`（`647bf1b04200727980e2`）保留未覆盖，若想再看那一版可直接回装。若后续仍要修「对称」，建议在 m117 的实现上只做最小改动（把起点改成实测起点，不动长齿判据），避免整盘重排带来的观感跳变。

**交付**：`dist/legacy-home-m119-release.apk` 545597 B / `aa706434700683f8898f` / code 111 / `0.4.0-m119`，单 dex + V1/V2。
""".lstrip("\n")

DEV_SEC = """
## 3ej68 m119（2026-11-16，回退 m118 刻度重写）

**背景**：用户「回退」。m118 的解析布点在数值上满足对称，但实机观感与 m117 不一致，整体撤回。

**改动**

- `ClockWidget.java`
  - 恢复字段 `dialRing` / `dialMeasure` / `dialPosition` 与 `import android.graphics.Path`、`PathMeasure`；
  - `ensureDialTicks` 换回 m117 原实现（`addRoundRect` + `PathMeasure.getPosTan` + 归一化距离判长齿）。
- 删除 `data/DialTicks.java`、`tools/checks/DialTicksCheck.java`，`run.sh` 摘掉第 19 套。
- `SelfCheckActivity`：删 `checkDialTicks()`、`checkDialTicks();` 调用（−3 条）。
- `docs/checks.json`：回到 18 套。
- `app/build.gradle`：code 110 → 111，`0.4.0-m118` → `0.4.0-m119`。

**判据**

- 回退也要给证据，不能只说「改回去了」：同会话 A/B（先装旧包截图、再装新包截图）比**顶边一行刻度序列**，逐字一致才算回退干净 —— 跨会话比截图会被壁纸轮播、卡片内容（有无日期行）带偏，几何会跟着变，容易误判成「没回退」。
- 回退后先比 `classes.dex` 大小与差异分布：同大小 + 差异只剩版本串与调试行号，说明源码确实回到了原状；差异在方法体里就说明还有残留。
- 补丁脚本回退方向同样要「原文 + 新增」且幂等：本次未在脚本里直接写回退 body，而是从会话记录里取回 m117 原文重放，避免手敲出偏差。

**验证**：离线 18 套 527/0；自检 155/0；crash 空；A/B 顶边序列 15 段逐字一致。

**交付**：`dist/legacy-home-m119-release.apk` 545597 B / `aa706434700683f8898f` / code 111。
""".lstrip("\n")

s, bom = load(CL)
if "m119 发布" in s[:2000]:
    print("CHANGELOG: skip")
else:
    assert s.startswith("## "), "CHANGELOG 首行不是二级标题"
    save(CL, crlf(CHANGELOG_HEAD) + "\r\n" + s, False)
    print("CHANGELOG: ok")

s, bom = load(RM)
if "### 4.205 m119" in s:
    print("README: skip")
else:
    seg = s.rstrip("\r\n")
    s2 = seg + "\r\n\r\n" + crlf(README_SEC.rstrip("\n")) + "\r\n"
    assert s2.startswith(seg[:200])
    save(RM, s2, True)
    print("README: ok")

s, bom = load(DV)
if "## 3ej68 m119" in s:
    print("DEV: skip")
else:
    seg = s.rstrip("\r\n")
    s2 = seg + "\r\n\r\n" + crlf(DEV_SEC.rstrip("\n")) + "\r\n"
    save(DV, s2, True)
    print("DEV: ok")
