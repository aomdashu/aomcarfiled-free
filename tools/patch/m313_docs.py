# -*- coding: utf-8 -*-
"""m313 文档三段：CHANGELOG 头 + README 第 2 行 + DEV-SUMMARY 3ej221 节。"""
import io
import os

ROOT = r"F:\AI开发\DSH\傲桌面-CarFileD"

CHANGELOG_ENTRY = """## 2026-12-01（修小卡时间被裁剪：48sp 兜底改为按可用高度夹 · m313 开发版）

### 需求

用户：「时间小卡的时间存在裁剪问题」。

### 复现

把时间卡压成小卡（`split_row_w_l` 调到 0.16 / 0.22 档），数字「08:41」的上下
被卡片边缘切掉，顶部直接贴住卡上沿。量像素确认：

| 档位 | 现象 |
| --- | --- |
| 0.16（时间卡最矮） | 数字顶部被切、下沿溢出 |
| 0.22 | 上下都贴边，像被压扁裁掉 |
| 0.42 及以上（大卡） | 正常 |

### 根因：48sp 是个**无条件**兜底

`ClockWidget.applyMetrics` 的数字大时间分支：

```java
float byH = nh * 0.45f / CAP_RATIO;   // 按卡高算理想字号
size = Math.max(Ui.sp(c, 48f), byH);  // ← 48sp 兜底，卡再矮也不低于它
```

48sp 在密度 1.5 下整行约 135px，而小卡可供组件用的内高可能只有 119px（68dp 档）。
数字比容器还高，而 `drawBigTime` 只做**平移**（`cv.translate(0, ty)`）不做**缩放** ——
平移只能把溢出从一边挪到两边，画布 clipping 就把上下切了。

原注释写的「装不下再小交给 drawBigTime 的居中裁切」是个**错误预期**：
裁切是"切掉"，不是"缩小"。

### 修法

兜底下限跟可用高度挂钩，装不下就等比缩到刚好装下：

```java
float probe = Math.max(Ui.sp(c, 22f), byH);
pTime.setTextSize(probe);
pTime.getFontMetrics(timeMetrics);
float lineH = timeMetrics.descent - timeMetrics.ascent;   // 真实行高
float fitLimit = Math.max(0f, nh - Ui.dpf(c, 4f));        // 留 2dp 上下呼吸
if (lineH > fitLimit && lineH > 0f) probe *= fitLimit / lineH;
size = Math.max(Ui.sp(c, 22f), probe);
```

关键两点：

1. **判据用行高（ascent..descent）而不是墨迹高（cap）**：字体自带的上下留白
   同样会被 clipping 切掉，只看墨迹会漏。
2. **下限仍是 22sp**（与压缩档最小可读字号一致）：这一档只在卡片被拖得极矮时
   出现，"略小但完整"远好于"够大但被切"。

### 顺手加的断言（含一段弯路）

新增自检 `checkSmallCardClockFits`：68/76/85/105dp 四档，验行高 ≤ 卡净高。

**第一版走错了路**：建 TimeCard → measure/layout → 找 ClockWidget → 量行高。
实测**四档全部量出同一个字号 112px** —— 因为：

- `ClockWidget.onSizeChanged` 由 ViewRootImpl 的 traversal 驱动，**脱离窗口的
  View 拿不到**；显式调 `remeasure()` 也没用，因为子块的高度还停在 0（TimeCard
  的分档本身靠 `post()`，未挂窗口同样不执行）。

于是那条断言在"没有真实复现"的前提下报了红 —— 比没测更糟，因为它看起来在验什么。

**改为直接验字号的决定式**：用真实 Paint 量一次「行高/字号」比例（实测 1.17），
再按 `applyMetrics` 同一条式子在四档高度上复算。这个口径不依赖 View 生命周期，
测的也正是要防的那个回归。

修后实测：`68dp:行高87/盒高119✓ 76dp:97/133✓ 85dp:109/149✓ 105dp:135/184✓`。

**反向验证**（用修前的 48sp 兜底式子复算同一组数据）：

| 档位 | 盒高 | 修前行高 | 修后行高 |
| --- | --- | --- | --- |
| 68dp | 119px | **135px → 裁剪** | 87px ✓ |
| 76dp | 133px | **135px → 裁剪** | 97px ✓ |
| 85dp | 149px | 135px（勉强） | 109px ✓ |
| 105dp | 184px | 135px ✓ | 135px ✓ |

说明这条断言确实能抓住原 bug，不是"改完就绿"的摆设。

### 改动文件

| 文件 | 改动 |
| --- | --- |
| `widget/ClockWidget.java` | bigMode 字号改为「按可用高度夹」；`CAP_RATIO` 提为 public；新增 `remeasure()` / `timeLineHeight()` / `timeTextSize()` |
| `CheckTimeMedia.java` | 新增 `checkSmallCardClockFits`（按决定式复算四档） |
| `SelfCheckActivity.java` | 注册新断言 |

### 验证

- 已编译：`BUILD SUCCESSFUL`（`versionCode 249` / `0.4.0-m313`）
- 装机自检：**307 / 0**（新增 1 条）
- 装机截图逐个确认：
  - `shots/m313/fix_0_16.png`（0.16 档，数字完整）
  - `shots/m313/fx_0_22_0_78.png`（0.22 档，完整）
  - `shots/m313/fx_0_42_0_58.png`（大卡，观感未变）
  - 对照：`shots/m313/t_0_16_0_84.png` / `t_0_22_0_78.png`（修前，被裁）
- `logcat` 无 `FATAL EXCEPTION` / `ANR in` / `has died`

### 边界（如实记录）

- 极矮档（`split_row_w_l` 到 0.10）时间卡会**整卡收起**（44dp 以下的设计行为），
  不是裁剪，本次未改。
- 22sp 下限下若卡再矮（需求上已接近收起阈值），文字会很小但仍完整 ——
  这一档只在用户主动拖到极限时出现。
- 表盘档（`bigMode && !digitalTime`）走 `drawBigDial` 自带构图，不受本次影响。
"""

README_LINE = (
    "2026-12-01 m313：修「时间小卡的时间存在裁剪问题」。根因是 `ClockWidget.applyMetrics` 的数字大时间分支"
    "`size = Math.max(48sp, byH)` —— **48sp 是无条件兜底**，卡再矮也不低于它；48sp 在密度 1.5 下整行约 135px，"
    "而 68dp 小卡可用的内高只有 119px，数字比容器还高。而 `drawBigTime` 只做**平移**不做**缩放**，"
    "平移只能把溢出从一边挪到两边，画布 clipping 就把上下切了（原注释写的「装不下交给居中裁切」是错误预期："
    "裁切是切掉，不是缩小）。修法：兜底下限跟可用高度挂钩 —— 先按 byH 算理想字号，再用真实行高（ascent..descent，"
    "不是墨迹 cap，字体留白也会被切）去夹，装不下等比缩到刚好装下，下限保留 22sp。"
    "新增自检 `checkSmallCardClockFits` 验 68/76/85/105dp 四档行高 ≤ 卡净高；"
    "**值得注意的是这条断言的第一版走错了路**：建 TimeCard→measure/layout→量 ClockWidget 行高，四档全部量出同一个 "
    "112px —— 因为 onSizeChanged 由 ViewRootImpl traversal 驱动、脱离窗口的 View 拿不到（TimeCard 分档本身也靠 post），"
    "于是它在没有真实复现的前提下报红，比没测更糟。改为验**字号的决定式**（真实 Paint 量行高/字号比 1.17，再按同一式子复算四档）。"
    "反向验证：用修前式子复算 68dp 得 135px>119px、76dp 得 135px>133px，确实会裁 —— 断言真能抓住原 bug。"
    "装机自检 307/0（新增 1 条）；四档截图逐个确认；大卡观感未变；crash 0。"
)

DEV_SECTION = """## 3ej221 · m313 小卡时间被裁剪（48sp 无条件兜底）

| 项 | 之前 | 现在 |
| --- | --- | --- |
| 小卡字号下限 | `max(48sp, byH)`（卡再矮也不低于 48sp） | `max(22sp, 按可用高度夹过的值)` |
| 判据 | 墨迹高（`字号 × 0.72`） | **真实行高**（ascent..descent） |
| 68dp 档行高 | 135px（盒高 119px，**被裁**） | 87px ✓ |
| 76dp 档行高 | 135px（盒高 133px，**被裁**） | 97px ✓ |

### 一、现象与复现

用户只说「时间小卡的时间存在裁剪问题」。把 `split_row_w_l` 调到 0.16 / 0.22
（时间卡被压成小卡）后复现：数字上下被卡边切掉，顶部直接贴住卡上沿。

关键是**只在矮档出现**：0.42 及以上（大卡）完全正常。这说明不是"字体画错了"，
而是"某个下限在矮档会超标"。

### 二、根因：一个无条件兜底

```java
float byH = nh * 0.45f / CAP_RATIO;   // 按卡高算理想字号
size = Math.max(Ui.sp(c, 48f), byH);  // ← 48sp 兜底，卡再矮也不低于它
```

48sp 在密度 1.5 下整行约 135px；68dp 小卡可供组件用的内高只有 119px。
**数字比容器还高。**

而 `drawBigTime` 做的是：

```java
cv.translate(0, ty);   // 只平移，不缩放
cv.drawText(time, timeX, timeBase, pTime);
```

平移只能把溢出从"全在下面"挪成"上下各一半"，画布 clipping 一视同仁地切掉。

**原注释写着「装不下再小交给 drawBigTime 的居中裁切」—— 这个预期是错的。**
裁切是"切掉"，不是"缩小"。写注释时把"能居中"当成了"能装下"。

### 三、修法：下限要跟容器挂钩

```java
float probe = Math.max(Ui.sp(c, 22f), byH);
pTime.setTextSize(probe);
pTime.getFontMetrics(timeMetrics);
float lineH = timeMetrics.descent - timeMetrics.ascent;
float fitLimit = Math.max(0f, nh - Ui.dpf(c, 4f));
if (lineH > fitLimit && lineH > 0f) probe *= fitLimit / lineH;
size = Math.max(Ui.sp(c, 22f), probe);
```

两个细节值得记：

**① 判据必须是行高，不是墨迹高。** 墨迹高是 `字号 × 0.72`（cap 口径），而字体
上下还有 summit/descent 两截留白 —— 那两截**同样会被 clipping 切掉**。
m312 在导航卡上刚踩过同一个坑（用 0.72 估汉字墨高、结果三行叠在一起），
这次是同一个"估算 vs 真实"的问题。

**② 下限保留 22sp。** 不能为了"绝不裁剪"无限缩 —— 22sp 是本工程压缩档的
最小可读字号。这一档只在卡片被拖到极矮时出现，"略小但完整"远好于
"够大但被切"。

### 四、加断言时走的一段弯路（比 bug 本身更值得记）

新断言 `checkSmallCardClockFits` 第一版是这么写的：

```
建 TimeCard → measure + layout（两遍）→ 找到 ClockWidget → 量行高 → 比卡高
```

跑出来四档**全部是同一个字号 112px**，68dp 档报红、其余三档"绿"。

原因：

- `ClockWidget.onSizeChanged` 由 ViewRootImpl 的一次完整 traversal 触发，
  **脱离窗口的 View 拿不到**；
- 我加了个 `remeasure()` 显式触发，仍然 112px —— 因为 TimeCard 自己的分档
  是靠 `post()` 做的，未挂窗口时 post 不执行，子块高度还停在 0。

**那条断言在"没有真实复现"的前提下报了红** —— 比没写更糟：它看起来在验什么，
实际四条数据都是同一个初值。

改法是**不碰 View 树，直接验字号的决定式**：

```java
// 用真实 Paint 量一次行高/字号比（实测 1.17）
p.setTypeface(Ui.clockDigits());
p.setTextSize(100f);
float ratio = (p.getFontMetrics().descent - p.getFontMetrics().ascent) / 100f;

// 再按 applyMetrics 同一条式子在四档高度上复算
```

这个口径不依赖 View 生命周期，测的也正是要防的那个回归（"字号 × 行高比 > 盒高"）。

**反向验证**（拿修前的 48sp 式子套同一组盒高）：

| 档位 | 盒高 | 修前行高 | 修后行高 |
| --- | --- | --- | --- |
| 68dp | 119px | **135px → 裁** | 87px ✓ |
| 76dp | 133px | **135px → 裁** | 97px ✓ |
| 85dp | 149px | 135px | 109px ✓ |
| 105dp | 184px | 135px | 135px ✓ |

前两档正是用户看到裁剪的档位。**断言能抓住原 bug，不是"改完就绿"的摆设。**

### 验证

| 项 | 结果 |
| --- | --- |
| 编译 | `BUILD SUCCESSFUL`（versionCode 249 / 0.4.0-m313） |
| 自检 | **307 / 0**（新增 1 条） |
| 68/76/85/105dp 行高 | 87/97/109/135 vs 盒高 119/133/149/184，全部 ✓ |
| 0.16 档截图 | 数字完整（对照修前被裁） |
| 大卡观感 | 未变 |
| crash / ANR | 空 |

### 教训

**"兜底下限"是最容易藏 bug 的地方，因为它在正常尺寸下永远不生效。**

48sp 这个值在大卡上毫无问题（byH 比它大，`max` 取的是 byH）。只有把卡压到
某个阈值以下，它才突然变成"超标的那一个"。这类 bug 的共同特征是
**只在极限档出现**，而极限档恰恰是自动化测试最少覆盖的地方。

第二个，也是这次更贵的：**写了一条"看起来在测"的断言。**
四条数据全一样的时候就应该警觉 —— 那不是"四档都通过"，而是"根本没测到四档"。
判据是：**如果断言对输入不敏感，它就是假的。** 我后来特意用修前的式子反算，
确认它会红，才敢相信这条断言。
"""


def write_crlf(path, text, bom):
    data = text.replace("\r\n", "\n").replace("\n", "\r\n")
    enc = "utf-8-sig" if bom else "utf-8"
    with io.open(path, "w", encoding=enc, newline="") as f:
        f.write(data)


def main():
    p = os.path.join(ROOT, "CHANGELOG.md")
    with io.open(p, "r", encoding="utf-8", newline="") as f:
        old = f.read()
    write_crlf(p, CHANGELOG_ENTRY + old, bom=False)
    print("CHANGELOG ok")

    p = os.path.join(ROOT, "README.md")
    with io.open(p, "r", encoding="utf-8-sig", newline="") as f:
        lines = f.read().replace("\r\n", "\n").split("\n")
    assert lines[0].startswith("# 傲哈桌面"), lines[0][:40]
    lines.insert(1, README_LINE)
    write_crlf(p, "\n".join(lines), bom=True)
    print("README ok, line2 starts:", lines[1][:30])

    p = os.path.join(ROOT, "docs", "DEV-SUMMARY.md")
    with io.open(p, "r", encoding="utf-8-sig", newline="") as f:
        old = f.read().replace("\r\n", "\n")
    write_crlf(p, old.rstrip("\n") + "\n\n" + DEV_SECTION, bom=True)
    print("DEV-SUMMARY ok")


if __name__ == "__main__":
    main()
