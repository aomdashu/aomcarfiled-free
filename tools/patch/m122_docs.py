# -*- coding: utf-8 -*-
"""m122 文档：CHANGELOG 头条 + README 4.208 + DEV-SUMMARY 3ej71。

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
## 2026-11-16（缩小天气图标，修掉越界裁剪 · m122 发布）

- 需求：「缩小天气图标，当前存在图标裁剪」。
- 根因是**算术错误**，不是位图资源或刷新问题：时间卡右上角 `WeatherWidget.iconOnly` 写的是 `rr = side * 0.54f`，位图边长 `2r = 1.08 × side`，每边越出方格 4%，父容器 clip 后就是被切边的图标。旧注释「0.54 正好占满方格」不成立 —— 占满方格的系数只能是 0.5，要留可见边距还得更小。
- 改法：新增纯函数 `data/WeatherIconSizing`（`ICON_ONLY_RATIO = 0.42`、`iconOnlyRadius(side)`、`fits(side)`），`iconOnly` 分支改走它。边长降为 `0.84 × side`，四周各留 8% 边距；相对旧尺寸缩小约 22%。其它排法（compact / micro / panel / stack）与负一屏 `GardenView` 的图标尺寸未动。
- 验证：同机位 A/B（`shots/m122/ab.png`）图标区暗像素 909 → 583（−36%，面积随边长平方降），下方「多云/17°」文字区 215 → 214 不变，说明变化只来自图标。离线 **20 套 549/0**（新增第 20 套 `weather_icon_sizing` 8 项）；装机自检 **161/0**（+1）；crash 空。
- 交付 `dist/legacy-home-m122-release.apk` 547202 B / `7a39ff8a93833f2a7ae0` / code 114 / `0.4.0-m122`。
""".lstrip("\n")

README_SEC = """
### 4.208 m122（2026-11-16，缩小天气图标，修掉越界裁剪）

**需求**：「缩小天气图标，当前存在图标裁剪」。

**根因**

时间卡右上角那一格用的是 `WeatherWidget` 的 `iconOnly` 模式。原实现：

```java
float side = Math.min(w, h);
float rr = side * 0.54f;      // 位图边长 2r
drawCondIcon(cv, w / 2f, h / 2f, rr, has);
```

位图边长是 `2 × 0.54 × side = 1.08 × side`，**比方格本身还大 8%**，上下左右各越出 4%。旧注释说「0.54 时正好占满方格」，但占满方格的系数只能是 `0.5`；`0.54` 必然被父容器裁掉一圈。这与位图资源无关，也不是刷新时序问题。

**改法**

新增 `data/WeatherIconSizing.java`（纯 Java、无 Android 依赖）：

| 成员 | 值 / 作用 |
|---|---|
| `ICON_ONLY_RATIO` | `0.42f`，严格小于 0.5 |
| `iconOnlyRadius(side)` | 半径 = `side × 0.42`，非正短边返回 0 |
| `fits(side)` | `2r ≤ side` 的诊断判据 |

`WeatherWidget.onDraw` 的 `iconOnly` 分支改走 `iconOnlyRadius(side)`。新边长 `0.84 × side`，四周各留 8% 边距，相对旧尺寸缩小约 22%，192×192 的官方字形缩到 40dp 仍可辨雨丝。

其它天气排法（`compact` / `micro` / `panel` / `stack`）的半径本来就小于各自容器一半，本次未动；负一屏 `GardenView` 的天气图标也保持原尺寸。

**验证**

- 同机位 A/B（`shots/m122/ab.png`，上=改前、下=改后）：图标区暗像素 **909 → 583**（−36%，边长缩 22% → 面积缩约 39%，与抗锯齿误差并存）；下方「多云/17°」文字区 **215 → 214**，证明采样对齐、变化只来自图标。
- 离线 **20 套 549/0**，新增第 20 套 `weather_icon_sizing` **8 项**（旧系数越界、新系数 <0.5、边长 0.84、四种短边全 fits、半径正比、非正短边、最小尺寸留边）。
- 装机自检 **161/0**（+1：`ICON_ONLY_RATIO < 0.5` 且 60/260px 方格均 fits）。
- crash 空。

**判据**：这类「图标被切」先算 `2r` 与容器短边的比值，别先看图 —— 比值 > 1 就是数学上必然裁剪，改资源或加 padding 都治不了。

**交付**：`dist/legacy-home-m122-release.apk` 547202 B / `7a39ff8a93833f2a7ae0` / code 114 / `0.4.0-m122`，单 dex + V1/V2。
""".lstrip("\n")

DEV_SEC = """
## 3ej71 m122（2026-11-16，缩小天气图标，修掉越界裁剪）

**背景**：用户「缩小天气图标，当前存在图标裁剪」。裁的是时间卡右上角 `iconOnly` 那格大云。

**根因**：`rr = side * 0.54f` → 边长 `2r = 1.08 × side`，每边越出 4%，父容器 clip 即切边。旧注释误以为 0.54 能「占满方格」；占满的系数是 0.5。

**改动**

- 新增 `data/WeatherIconSizing.java`（纯函数）：`ICON_ONLY_RATIO=0.42`、`iconOnlyRadius(side)`、`fits(side)`。
- `widget/WeatherWidget.java`：`onDraw` 的 `iconOnly` 分支改走纯函数，同步注释。
- `SelfCheckActivity.checkWeatherIcons()` +1 条；`tools/checks/WeatherIconSizingCheck.java` 8 项挂进 `run.sh` 第 20 套。
- `app/build.gradle`：code 113 → 114，`0.4.0-m121` → `0.4.0-m122`。

**判据**

- 「图标被切」先做算术：`2r / side > 1` 就是必然裁剪，改资源/加 padding 无效；把「完整落在方格内」写成 `fits()` 断言，避免下次又被调回 0.54。
- 尺寸类改动要做**同区域墨迹量对照**：本次图标区 909→583、文字区 215→214，后者不变才证明采样对齐、变化不是天气数据或壁纸轮播造成的。

**验证**：离线 20 套 549/0；自检 161/0；crash 空。

**交付**：`dist/legacy-home-m122-release.apk` 547202 B / `7a39ff8a93833f2a7ae0` / code 114。
""".lstrip("\n")

s, bom = load(CL)
if "m122 发布" in s[:2000]:
    print("CHANGELOG: skip")
else:
    assert s.startswith("## "), "CHANGELOG 首行不是二级标题"
    save(CL, crlf(CHANGELOG_HEAD) + "\r\n" + s, False)
    print("CHANGELOG: ok")

s, bom = load(RM)
if "### 4.208 m122" in s:
    print("README: skip")
else:
    seg = s.rstrip("\r\n")
    s2 = seg + "\r\n\r\n" + crlf(README_SEC.rstrip("\n")) + "\r\n"
    assert s2.startswith(seg[:200])
    save(RM, s2, True)
    print("README: ok")

s, bom = load(DV)
if "## 3ej71 m122" in s:
    print("DEV: skip")
else:
    seg = s.rstrip("\r\n")
    s2 = seg + "\r\n\r\n" + crlf(DEV_SEC.rstrip("\n")) + "\r\n"
    assert s2.startswith(seg[:200])
    save(DV, s2, True)
    print("DEV: ok")
