# -*- coding: utf-8 -*-
"""m311 文档三段：CHANGELOG 头 + README 第 2 行 + DEV-SUMMARY 3ej219 节。"""
import io
import os

ROOT = r"F:\AI开发\DSH\傲桌面-CarFileD"

CHANGELOG_ENTRY = """## 2026-12-01（删昼夜页「高德昼夜状态 · 点击重查」行 · m311 开发版）

### 需求

用户贴了一张截图（昼夜切换页里那一条）：

```
高德昼夜状态 · 点击重查                    重查 ›
已接入：系统推断（高德未回报 · uiMode=日 亮度=日）· 高德日间
```

一句话：「删除」。

### 为什么这一格该删

它显示的是**诊断信息**，不是用户能用来做选择的参数：

| 字段 | 用户能做什么 |
| --- | --- |
| `已接入 / 未接入` | 只能看 |
| `uiMode=日` | 内部字段名，看不懂 |
| `亮度=日` | 内部推导过程 |
| `高德日间` | 结论（但页首状态卡已经说了） |

用户看到的是一串内部字段名，既不能改、也不能据此做任何操作。这与 m291 删
「正在生效：…」、m294 删「联动方向」是同一条线：**设置页只留能改的东西**。

### 改动

`ui/NightSettings.java`：删掉 `rows.add(valueRow(a, "高德昼夜状态 · 点击重查", ...))`，
AMAP 分支因此变空，整个 `if (selected == DayNightPolicy.AMAP)` 一并去掉
（留空分支只会让人以为"这里少了什么"——同 m294 的处理）。

`CheckGardenNight.java`：原断言要求「AMAP 档仍保留该行」，现在改成**两档都不许出现**。
`hasAmapStatusRow` 计数保留，用途从"验证存在"变成"验证不存在（兜住手滑加回来）"。

### 排查能力没有丢

| 能力 | 保留处 |
| --- | --- |
| 状态串 | `AmapDayNightState.statusText()`（自检与 RuntimeLog 仍在用） |
| 手动重查 | `AmapDayNightState.requestNow(Activity)` |
| 自检断言 | `CheckGardenNight` 的高德三态那几条 |

删掉的只是"把诊断字段摆在用户设置页上"这一处展示。

### 改动文件

| 文件 | 改动 |
| --- | --- |
| `ui/NightSettings.java` | 删状态行 + 整个 AMAP 分支（附注释说明为什么删） |
| `CheckGardenNight.java` | 断言反转：两档都不许出现该行；detail 补「残留高德状态行」 |

### 验证

- 已编译：`BUILD SUCCESSFUL`（`versionCode 247` / `0.4.0-m311`）
- 装机自检：**306 / 0**
- 定向断言实测（自检轮询三档模式后的原始输出）：

  ```
  PASS m286 · 8 个模式名一次性全部铺出
       | 模式名 8 / 残留联动方向行 false / 残留高德状态行 false / 状态卡 true / 参数区合法 true
  PASS m294/m311 · 昼夜页不再残留「联动方向」「高德昼夜状态」两行
  ```

  `残留高德状态行 false` 就是这一行已消失的证据（轮询覆盖了 AMAP 档）。
- `logcat` 无 `FATAL EXCEPTION` / `ANR in` / `has died`

### 边界

- 设置页 `SettingsActivity` 未导出，无法用 adb 直接拉起做截图；本次用自检的
  「设置页文本扫描」作为证据（它构造真实页面并遍历所有 TextView）。
- `buildParams(Activity, int, Runnable)` 的 `onChanged` 参数现在在这个方法里没有
  消费点（原来唯一用它的是被删那行）。**没有删参数**：它对调用方是"改完要刷新"
  的契约，签名保留，将来加参数行还要用。
"""

README_LINE = (
    "2026-12-01 m311：删昼夜页「高德昼夜状态 · 点击重查」行（用户贴图 + 一句「删除」）。"
    "它显示的是**诊断信息**（`已接入：系统推断（高德未回报 · uiMode=日 亮度=日）· 高德日间`），"
    "—— `uiMode`/亮度是内部字段名，用户既不能改也不能据此操作，与 m291 删「正在生效：…」、m294 删「联动方向」同一条线："
    "**设置页只留能改的东西**。`NightSettings` 删该行后 AMAP 分支变空，整个 if 一并去掉（留空分支会让人以为少了什么，同 m294）。"
    "排查能力没丢：`AmapDayNightState.statusText()` / `requestNow()` 都保留，自检与 RuntimeLog 照常可用；"
    "`CheckGardenNight` 的断言反转成「两档都不许出现」，`hasAmapStatusRow` 从「验证存在」变成「验证不存在（兜手滑加回）」。"
    "实测自检轮询三档模式后输出 `残留高德状态行 false`；自检 306/0；crash 0。"
)

DEV_SECTION = """## 3ej219 · m311 删昼夜页「高德昼夜状态 · 点击重查」

| 项 | 之前 | 现在 |
| --- | --- | --- |
| 昼夜页 AMAP 档 | 有一行状态 + 重查入口 | **没有这一行** |
| 自检断言 | 「AMAP 档仍保留该行」 | 「两档都不许出现」 |
| 排查能力 | 设置页可见 + 手动重查 | 自检 / RuntimeLog / 代码可调，仅 UI 不再展示 |

### 用户给的证据

这次用户只贴了一张截图和两个字：「删除」。截图里那一行是：

```
高德昼夜状态 · 点击重查                    重查 ›
已接入：系统推断（高德未回报 · uiMode=日 亮度=日）· 高德日间
```

### 为什么删是对的

看那一行里有什么：

| 内容 | 用户能做什么 |
| --- | --- |
| `已接入 / 未接入` | 只能看 |
| `uiMode=日` | 内部字段名 |
| `亮度=日` | 内部推导过程 |
| `高德日间` | 结论 —— 但页首状态卡已经显示「日间」了 |

**四个字段里没有一个是用户能改的**，而且第二、三个字段是"我们内部怎么算的"，
对用户不是信息，是噪音。

这与之前两次删除是同一条线：

- m291 删「正在生效：…」（用户："选完不会变"）
- m294 删「联动方向」（用户："不需要"）
- m311 删状态行（用户："删除"）

三次都是同一个判断：**设置页只留用户能动的东西**。
诊断字段归自检与日志，不归设置页。

### 实现上的两个细节

**① 空分支要连 if 一起删**

删掉那行 `rows.add(...)` 之后，`if (selected == DayNightPolicy.AMAP) { }` 成了空壳。
留着的坏处是同 m294 那次的教训：空分支会让下一个读代码的人以为"这里少了什么"，
然后去补点什么。高德档本来就没有可配项（推送是默认行为），整个分支去掉最干净。

**② 断言要跟着反转，不能顺手删掉**

原断言（m294 时写的）是「AMAP 档**仍保留**『高德昼夜状态』行」—— 那条断言在当时是
对的（它保护"删联动方向时别把唯一有信息量的部分也删了"）。

现在需求反过来了。两种处理：

- 删掉这条断言 —— 以后谁把这行加回来，没人发现
- **反转它** —— 变成"任何档位都不许出现"

选了反转，并保留 `hasAmapStatusRow` 计数：它的用途从"验证存在"变成"验证不存在"。
这样下次有人手滑加回来，自检会红。

### 验证

`SettingsActivity` 未导出，adb 拉不起来，所以没法用截图直接看。改走自检的
「设置页文本扫描」：它构造真实页面、遍历所有 TextView、轮询三档模式。

```
PASS m286 · 8 个模式名一次性全部铺出（手动 2 分段 + 自动 6 行）
     | 模式名 8 / 残留联动方向行 false / 残留高德状态行 false / 状态卡 true / 参数区合法 true
PASS m294/m311 · 昼夜页不再残留「联动方向」「高德昼夜状态」两行
```

`残留高德状态行 false` 就是证据 —— 而且它是**轮询了三档模式之后**的结论，
所以非 AMAP 档和 AMAP 档都验过了。

| 项 | 结果 |
| --- | --- |
| 编译 | `BUILD SUCCESSFUL`（versionCode 247 / 0.4.0-m311） |
| 自检 | **306 / 0** |
| 定向断言 | `残留高德状态行 false`（三档轮询后） |
| crash / ANR | 空 |

### 教训

**"删一行 UI"这类需求，真正的判断不在删，在于删完断言改成什么。**

这次如果只是删掉那行 `rows.add(...)`，自检那条「AMAP 档仍保留该行」会立刻变红 ——
而红的原因不是功能坏了，是需求变了。处理这种红有两种方式：删断言（丢保护）
或反转断言（换个方向保护）。**选后者。**

另外：`NightSettings.buildParams(..., Runnable onChanged)` 的 `onChanged`
现在没有消费点了（唯一用它的是被删那行）。我没有删这个参数 ——
它对调用方是「改完要刷新」的契约，签名保留，将来加参数行还要用。
**"现在没人用"不等于"该删"**，尤其是接口签名。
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
