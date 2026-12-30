# -*- coding: utf-8 -*-
"""m307 文档三段：CHANGELOG 头 + README 第 2 行 + DEV-SUMMARY 3ej215 节。

为什么用脚本而不是直接编辑：
  三份文件的 BOM / 换行口径各不相同（见 AGENTS.md §3.6），
  CHANGELOG 无 BOM + CRLF，另两份有 BOM + CRLF。
  用 Python 按字节写回才不会把行尾搞混（PowerShell 的 -replace 在本机对裸 LF 无效）。
"""
import io
import os

ROOT = r"F:\AI开发\DSH\傲桌面-CarFileD"

CHANGELOG_ENTRY = """## 2026-12-01（导航态下自检恒红 + 导航白条点击复位 + 透明度日夜双档 · m307 开发版）

### 起点：自检 300/6，而这 6 条与环境相关

用户报「导航状态下，点击时间和音乐小卡之间的小白条会恢复布局」。修完那条之后
顺带发现一个更麻烦的事实：**同一份代码，自检有时 306/0、有时 300/6**。

上一轮我把它归给"环境变量"，但没能定位。这次定位到了，方法很简单：
把高德停掉再跑一次。

| 条件 | 自检结果 |
| --- | --- |
| 高德正在导航 | **300 通过 / 6 失败** |
| `am force-stop com.autonavi.amapauto` 后 | **306 通过 / 0 失败** |

六条失败项全部相同：`竖屏 地图在上·双卡横排`、`竖屏三卡极端权重(0/1/2)`、
`竖屏多卡白条跟手且落盘不跳`、`拖动地图白条先藏高德、松手恢复`。

### 根因：frame() 里藏着导航态分支

`LayoutPreset.frame()` 第一段就判 `NavCardStore.active(c)`，为真则算完几何后调
`applyNav()`：把宿主那一格的上沿下移「导航卡高 + 缝」、再多算一条专用白条
（`navGripArea`）。上面六条断言描述的是**没有导航卡时**的版式，于是只要车在导航，
它们必然红 —— 而代码一行没错。

这也解释了上一轮的对照实验为什么"看起来矛盾"：我当时用纯净 m306 包跑也是 300/6，
于是判断"与我改动无关"是对的，但结论停在"环境导致"，没有继续问**哪个环境变量**。

### 修法：把两件事分开量，而不是放宽断言

`NavCardStore` 新增计数式闸门 `beginCheckSuppress()` / `endCheckSuppress()`，
`active()` 在闸门内直接返回 false；`SelfCheckActivity` 用 try/finally 把
**基础几何那一段**包起来，出去立刻释放。

为什么是"分区段"而不是"整页压掉"：导航几何另有自己的断言（时间卡导航带、
`m247` 状态新鲜度、`m303` 白条、`m305` 实时比例），它们本来就要造导航态来验，
整页压掉会把它们一起废掉。

为什么计数而不是布尔：将来若有别处嵌套调用，布尔会让内层 `end` 提前解除抑制。

### 另一条：点击导航白条会翻掉布局

根因在 `LayoutPreset.isMainDivider()` 的 `return index < 0 || ...`：本意是认
竖屏主分隔的 `-1`，而导航白条的哨兵值 `NAV_GRIP_INDEX = -2` **也小于 0**，
于是导航白条被当成主分隔 —— 点一下走「单击翻转比例」分支，比例被翻过来，
用户看到的就是"布局被恢复"。

修法：开头把 `NAV_GRIP_INDEX` 排掉。排掉后点击既不进 `canFlip` 也不进
`swapRows`，什么都不会发生，只保留拖拽调整导航卡高度的功能。

### 第三批：组件透明度改昼夜双档（上一轮遗留，本批收口）

用户前两轮连着提了两次（「日间和夜间透明度使用昼夜里的切换，2 个太占」→
「不提示；组件增加一个日夜滑条」）。本批落成：

- `data/WidgetAlpha`：纯函数三件套（`effective` / `nightOverridden` / `nightDisplay`）
- `Prefs`：新增 `widget_alpha_night`，`NIGHT_UNSET=-1` 表示跟随日间
- `settings/Pages`：一条透明度滑条 + 一条日夜切换滑条；日夜滑条只切换**正在编辑哪一档**，
  不写透明度值

向后兼容口径：老键 `widget_alpha` 里的值保留为日间值，夜间标记 `-1`（回落日间），
升级后观感逐像素不变。

### 顺带的四处（同日同一批）

| 文件 | 改动 |
| --- | --- |
| `AppDrawerActivity` | 顶栏四块底片改读 `GardenTone.card/cardHi` 实时求值（原读 `Ui.CARD` 静态字段，昼夜翻转后停在旧色 → 四个按钮深浅不一） |
| `SlotGrid` | 视频壁纸上下划手势允许在**卡片上**起手（旧实现只在格缝 `blankDown` 时判定，而桌面被卡片铺满、缝只有几像素，功能实际按不出来） |
| `SlotGrid` | 拖分隔条时 `videoGestureDir()` 直接返回 0，避免视频切换抢走拖白条手势 |
| `VideoWallpaper` / `VideoWallpaperDiag` / `WallpaperController` | 视频壁纸恢复链路 T0~T6 诊断日志（**只读**，不改变行为） |

### 改动文件

| 文件 | 改动 |
| --- | --- |
| `data/NavCardStore.java` | 新增 `beginCheckSuppress` / `endCheckSuppress` 计数闸门 |
| `SelfCheckActivity.java` | 基础几何段包进抑制区段（try/finally） |
| `widget/LayoutPreset.java` | `isMainDivider` 排除 `NAV_GRIP_INDEX` |
| `data/WidgetAlpha.java` | 新增（昼夜双档纯函数） |
| `data/Prefs.java` | 新增 `widget_alpha_night` 读写 |
| `settings/Pages.java` | 透明度区改"一条滑条 + 日夜切换滑条" |
| `AppDrawerActivity.java` | 顶栏底片改读 `GardenTone` |
| `widget/SlotGrid.java` | 视频手势允许卡片上起手 + 拖白条时不抢手势 |
| `ui/VideoWallpaper.java` 等 | 恢复链路诊断日志 |

### 验证

- 已编译：`BUILD SUCCESSFUL`（`versionCode 243` / `0.4.0-m307`）
- 离线检查通过：**30 套 / 686 条，0 失败**
- 装机自检：
  - 高德导航中（注入 `EXTRA_STATE=8` + 路线分片，日志确认 `navigating=true`）→ **306 / 0**
  - 高德未导航 → **306 / 0**
- 装机截图：`shots/m307/home.png`（非导航）、`nav_on.png`（导航中，导航卡 + 白条 + 时间卡同时在场）
- `logcat` 无 `FATAL EXCEPTION` / `ANR in` / `has died`

### 边界（如实记录）

- 抑制闸门只影响 `NavCardStore.active()` 的返回值，不改任何状态字段；
  线上路径计数恒为 0，行为逐字节不变。
- 导航白条点击"什么都不发生"是**有意**的：它没有单击语义，只有拖拽。
- 视频壁纸手势现可在卡片上起手，可能与卡片自身的点击产生竞争 —— 本批只在
  纵向滑动超过阈值时才拦截，纯点击不受影响；真车手感待验证。
- 诊断日志只用于定位，不是功能；验收后可择机降级为开关控制。

"""

README_LINE = (
    "2026-12-01 m307：修「导航态下自检恒红」——同一份代码有时 306/0、有时 300/6，"
    "根因是 `LayoutPreset.frame()` 里的 `NavCardStore.active()` 分支：高德在导航时算完几何会调 "
    "`applyNav()` 把宿主上沿下移、多插一条导航白条，而 `竖屏 地图在上`/`竖屏三卡极端权重`/"
    "`竖屏多卡白条跟手`/`拖动地图白条先藏高德` 这 6 条描述的是**没有导航卡时**的版式，于是必然红"
    "（实测：高德导航中 300/6，`am force-stop com.autonavi.amapauto` 后 306/0，用纯净 m306 包对照同结果）。"
    "修法不是放宽断言，是**把两件事分开量**：`NavCardStore` 加计数式闸门 `beginCheckSuppress/endCheckSuppress`，"
    "`SelfCheckActivity` 用 try/finally 只包住基础几何那一段，出去立刻释放，导航几何那几条（时间卡导航带、m247 状态新鲜度、"
    "m303 白条、m305 实时比例）照旧自己造导航态来验。同批还修：①导航白条点击会翻布局——`isMainDivider()` 的 "
    "`return index < 0` 本意认竖屏主分隔 -1，而 `NAV_GRIP_INDEX=-2` 也小于 0，于是点击走「单击翻转比例」分支；"
    "②组件透明度改昼夜双档（一条滑条 + 一条日夜切换滑条，`widget_alpha_night` + `NIGHT_UNSET=-1` 跟随日间，升级观感不变）；"
    "③应用页顶栏底片改读 `GardenTone` 实时求值（原读 `Ui.CARD` 静态字段，昼夜翻转后四个按钮深浅不一）；"
    "④视频壁纸上下划允许在卡片上起手（旧实现只在格缝起手，而桌面被卡片铺满、缝只有几像素，功能按不出来）+ 拖白条时手势不抢。"
    "离线 30 套 686 条全绿；自检**导航中与未导航都是 306/0**；crash 0。"
)

DEV_SECTION = """## 3ej215 · m307 导航态下自检恒红（300/6）+ 导航白条点击复位

| 项 | 之前 | 现在 |
| --- | --- | --- |
| 自检结果 | 高德导航中 300/6、停掉高德 306/0，同一份代码两种结论 | **两种条件都是 306/0** |
| 基础几何断言 | 随「车在不在导航」漂移 | 显式压成非导航态求值 |
| 点击导航白条 | 走「单击翻转比例」，布局被翻掉 | 什么都不发生，只保留拖拽 |
| 组件透明度 | 一条滑条按当前昼夜隐式切换（上一轮版） | 一条透明度滑条 + 一条日夜切换滑条，两档独立落盘 |

### 上一轮为什么没解开

上一轮已经有正确的一半证据：用**纯净 m306 交付包**跑也是 300/6，因此判断
「与本轮改动无关」是对的。但结论停在「环境变量导致」就收工了，没有继续问
**到底是哪个环境变量**。

这次的办法朴素得多：既然怀疑环境，就把环境拆开逐个试。第一个试的是高德 ——
`am force-stop com.autonavi.amapauto` 之后立刻 306/0。

```
高德在导航 → 300/6
停掉高德   → 306/0
```

**教训：把"环境相关"当成终点，就等于放弃定位。**环境变量是可枚举的，
停一个跑一次只需要十几秒。

### 根因

`LayoutPreset.frame()` 开头就判导航态，为真则走 `applyNav()`：

```java
boolean navOn = NavCardStore.active(c);
...
if (navOn) applyNav(c, f);   // 宿主上沿下移「导航卡高 + 缝」，再算一条专用白条
```

六条失败断言（`竖屏 地图在上·双卡横排`、`竖屏三卡极端权重(0/1/2)`、
`竖屏多卡白条跟手且落盘不跳`、`拖动地图白条先藏高德、松手恢复`）描述的都是
**没有导航卡时**的版式。

### 为什么修法是"分区段"而不是"放宽断言"

三条路都不行：

| 方案 | 问题 |
| --- | --- |
| 改断言容忍导航态 | 导航几何会把两条断言揉成一条，说不清坏在哪 |
| 整页压成非导航 | 导航几何那几条（时间卡导航带、m247 状态新鲜度、m303 白条、m305 实时比例）自己就要造导航态，压着就验不出来 |
| **分区段抑制（本批）** | 基础几何压住、导航几何放行，各测各的 |

实现是一个**计数式**闸门而不是布尔：

```java
private static int sCheckSuppress = 0;
public static void beginCheckSuppress() { sCheckSuppress++; }
public static void endCheckSuppress() { if (sCheckSuppress > 0) sCheckSuppress--; }
```

计数而非布尔的理由：将来若有别处嵌套调用，布尔会让内层 `end` 提前解除抑制。

线上路径计数恒为 0，`active()` 的字节行为与改动前完全一致。

### 另一半：点击导航白条会翻布局

用户原话：「导航状态下，点击时间和音乐直接的小白条会恢复布局」。

`LayoutPreset.isMainDivider()`：

```java
return index < 0 || ...   // 本意：认竖屏主分隔的 -1
```

而导航白条的哨兵值 `NAV_GRIP_INDEX = -2` **也小于 0**。于是点击它 →
`canFlip = true` → `callback.onFlip()` → 比例 0.459:0.541 翻成 0.541:0.459，
用户看到的就是"布局被恢复"。

修法：开头 `if (index == NAV_GRIP_INDEX) return false;`。

排掉后点击既不进 `canFlip` 也不进 `swapRows`（`gi >= 0` 对 -2 也不成立），
什么都不发生 —— 这正是想要的：这条白条只有拖拽语义，没有单击语义。

### 验证

| 项 | 结果 |
| --- | --- |
| 编译 | `BUILD SUCCESSFUL`（versionCode 243 / 0.4.0-m307） |
| 离线检查 | **30 套 / 686 条，0 失败** |
| 自检 · 高德导航中 | **306 / 0**（注入 `EXTRA_STATE=8`，日志确认 `navigating=true`） |
| 自检 · 未导航 | **306 / 0** |
| 点击导航白条 | `split_row_w_l` 与 `nav_ratio` 均保持不变 |
| 截图 | `shots/m307/home.png` / `nav_on.png`（导航卡 + 白条 + 时间卡同框） |
| crash / ANR | 空 |

### 教训

**两条，都是关于"怎么判断一件事已经查清了"。**

① **同一份代码在不同环境下给出不同结论，说明测的不是代码。**
   基线必须是可复现的，否则它既不能证明改对了，也不能证明改坏了。

② **修一个 bug 时顺手发现的"环境问题"，优先级不低。**
   它会在每一次真车验收时挡在前面 —— 一台正在导航的车永远跑不出 306/0，
   而人会误以为是自己刚改坏了。

另外一个工程细节：这次的闸门放在**数据层**（`NavCardStore.active()`）而不是
**几何层**（`LayoutPreset.frame()` 加个参数）。理由是几何层有四个 `frame()`
重载、被 `SlotGrid` 两处调用，加参数要穿透四层签名；而"这次求值要不要认导航态"
本来就是一个全局单例问题（同一时刻只有一个自检在跑），数据层一个计数正好。
"""


def write_crlf(path, text, bom):
    data = text.replace("\r\n", "\n").replace("\n", "\r\n")
    enc = "utf-8-sig" if bom else "utf-8"
    with io.open(path, "w", encoding=enc, newline="") as f:
        f.write(data)


def main():
    # ---------- CHANGELOG：插到文件最前面（无 BOM / CRLF） ----------
    p = os.path.join(ROOT, "CHANGELOG.md")
    with io.open(p, "r", encoding="utf-8", newline="") as f:
        old = f.read()
    write_crlf(p, CHANGELOG_ENTRY + old, bom=False)
    print("CHANGELOG ok")

    # ---------- README：插成第 2 行（有 BOM / CRLF） ----------
    p = os.path.join(ROOT, "README.md")
    with io.open(p, "r", encoding="utf-8-sig", newline="") as f:
        lines = f.read().replace("\r\n", "\n").split("\n")
    assert lines[0].startswith("# 傲哈桌面"), lines[0][:40]
    lines.insert(1, README_LINE)
    write_crlf(p, "\n".join(lines), bom=True)
    print("README ok, line2 =", lines[1][:40])

    # ---------- DEV-SUMMARY：追加到文件末尾（有 BOM / CRLF） ----------
    p = os.path.join(ROOT, "docs", "DEV-SUMMARY.md")
    with io.open(p, "r", encoding="utf-8-sig", newline="") as f:
        old = f.read().replace("\r\n", "\n")
    write_crlf(p, old.rstrip("\n") + "\n\n" + DEV_SECTION, bom=True)
    print("DEV-SUMMARY ok")


if __name__ == "__main__":
    main()
