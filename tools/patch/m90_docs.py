# -*- coding: utf-8 -*-
"""m90 文档：CHANGELOG（无 BOM）+ README / DEV-SUMMARY（带 BOM）。

三者都是纯 CRLF；README / DEV-SUMMARY 保留原 BOM。
"""
import io

CL = "CHANGELOG.md"
RD = "README.md"
DV = "docs/DEV-SUMMARY.md"


def read(p):
    raw = io.open(p, "rb").read()
    bom = raw[:3] == b"\xef\xbb\xbf"
    if bom:
        raw = raw[3:]
    text = raw.decode("utf-8")
    crlf = text.count("\r\n")
    bare = text.count("\n") - crlf
    assert bare == 0, p + " 有裸 LF %d" % bare
    return text, bom


def write(p, text, bom):
    data = text.replace("\r\n", "\n").replace("\n", "\r\n").encode("utf-8")
    if bom:
        data = b"\xef\xbb\xbf" + data
    io.open(p, "wb").write(data)


CHANGELOG_ENTRY = """## 2026-11-14（三卡布局格间白条单击换位修好 · m90 发布）

- 需求原话：「三卡布局单击小白条切换组件位置功能失效」。
- **复现**：MuMu 1280×720 横屏、`layout_preset_l=thirds`、`widgets=time,media`。点「音乐 | 时间」之间的白条，磁盘上偏好确实变成 `widgets=media,time`（`swapSlots` 写成功），**屏幕上纹丝不动**，仍是「地图 | 音乐 | 时钟」。
- **根因**：`LayoutPreset#slotIds` 的 `thirds` 分支把顺序写死成 `{"media","time"}`。`swapSlots` 改的是 `Prefs.widgets` 的列表顺序，`populate` / `applyLayout` 再调 `slotIds` 时又被固定顺序盖回原位 —— 交换等于白做。
- **修法**：新增 `LayoutPreset#pairOrder()`，`thirds`（媒体、时间）与 `dash`（时间、媒体）共用：两张卡都在时**先后跟随组件列表**；缺一张时回固定位、缺的那格留空（与「删除固定卡保留空位」同口径）。默认外观不变 —— `widgets=time,media` 下 `thirds` 仍是「音乐 | 时间」。
- **同源缺陷**：`dash` 的 `slotIds` 同样写死 `{time,media}`，长按把卡拖到另一格也会被盖回去（它没有格间白条，用户还没撞上）。语义与 `thirds` 一致，一并收进 `pairOrder`。
- **注释订正**：`HomeActivity#onSwapRows` 原注释说「三卡的段号含地图」；实际 `layoutThirds` 里 `Grip(land, i)` 的 `i=0` 就是地图缝，`index--` 后落成 −1 自然跳过。逻辑没错、理由写错，改成直说「格0 是地图位，它的缝减 1 后为 −1，地图不参与换位，只换右边那两张卡」。
- **自检**：口径从「三卡固定媒体在前」改为「按列表顺序取媒体和时间」（`[time, media]`），并新增「三卡白条换位后编排跟随列表」（`[media, time]`）。**94 → 95 项**；「删除固定卡保留空位」（`["", "time"]`）不变 —— 缺卡时仍占固定格。
- **设备实测**：点卡间白条 `widgets` `media,time → time,media → media,time`，界面同步「地图|音乐|时钟 → 地图|时钟|音乐 → 还原」（`docs/m90_swap_before_after.png`，同机位左右对照）；点地图侧那条缝顺序不变；`am force-stop` 冷启动后顺序保持；长按把时钟卡拖到音乐格同样生效（`time,media → media,time`）。
- **版本**：`app/build.gradle` 83→84 / `0.4.0-m89`→`0.4.0-m90`。
- **回归**：离线 14 套 **397 / 0**（含编译）、装机自检 **95 / 0**、crash 缓冲为空。
- **体积**：release 448615 → **448761 B**（+146 B：`pairOrder` + 自检一条断言）。
- **设备还原**：`layout_preset_l = split`、`widgets = time,media`、`night_mode=1`、前台 `HomeActivity`、分辨率 1280×720、`animator_duration_scale=1`。

"""

text, bom = read(CL)
assert not bom
text = CHANGELOG_ENTRY.replace("\n", "\r\n") + text
write(CL, text, False)
print("ok changelog")

README_SECTION = """### 4.177 三卡布局格间白条单击换位（2026-11-14，m90）

需求原话：「三卡布局单击小白条切换组件位置功能失效」。

先说现象的关键一步：**偏好其实改成功了**。点「音乐 | 时间」之间的白条后，磁盘上 `widgets` 立刻从 `time,media` 变成 `media,time`，`swapSlots` 没报错、`populate` 也重建了卡片 —— 但屏幕上三格的顺序一点没变。所以问题不在手势、不在落盘，而在「摆哪张卡」这一步读的不是列表顺序。

`LayoutPreset#slotIds` 里 `thirds` 分支写死返回 `{"media","time"}`：它假设三卡布局的两张卡位置固定，于是每次重建都把列表顺序盖回去。`split` 家族没有这个问题（它照列表顺序排），只有 `thirds` 与 `dash` 这两个「固定双卡」版式中招。

| 层 | 改动 |
|---|---|
| 编排 | 新增 `pairOrder(order, count, available, first, second)`：两张都在 → 先后跟随列表顺序；缺一张 → 回固定位、缺的格留空 |
| thirds | `slotIds` 改调 `pairOrder(…, "media", "time")`；默认 `widgets=time,media` 下外观与之前一致 |
| dash | 同源缺陷一并收口：`pairOrder(…, "time", "media")`。`dash` 没有格间白条，但长按拖卡换位走的是同一条 `swapSlots` → 同样会被写死顺序盖回去 |
| 注释 | `HomeActivity#onSwapRows` 的「三卡的段号含地图」改成实际机制：格0 是地图位、它的缝 `index=0` 减 1 为 −1 被跳过 |
| 自检 | 「三卡固定媒体在前」改为「按列表顺序取媒体和时间」；新增「三卡白条换位后编排跟随列表」；94 → **95** 项 |

**地图那一格仍然不换**：格0 是地图位，它的缝 `gripIndex=0`，`index--` 后落成 −1 被跳过。三格布局里点这条缝什么都不发生是设计如此（把地图换到中间，等于把「地图 + 两卡」的版式结构改掉），不是又一个失效点。

**验收**（同机位实测）：`docs/m90_swap_before_after.png` —— 左 `widgets=media,time`（地图|音乐|时钟），右点击后 `widgets=time,media`（地图|时钟|音乐）。点击往返三次顺序正确；点地图侧缝顺序不变；`am force-stop` 冷启动后顺序保持；长按把时钟卡拖到音乐格同样换位。离线 14 套 **397 / 0**（含编译）、装机自检 **95 / 0**、crash 缓冲为空。

**边界**：只改了「两张卡都在」时的先后；缺卡仍占固定格（媒体被删 → 第一格空、时间在第二格），这条是既有口径，本轮没动。竖屏方向未单独实机点按（换位走的是槽位索引，与方向无关，离线自检覆盖横竖两套几何）。仪表盘的拖卡换位只做了逻辑收口，未实机取图。仅 MuMu 模拟器验证，真车未测。

**交付**：`dist/legacy-home-m90-release.apk` —— 448761 B，SHA256 前 20 位 `0cabb54b7a701020c515`，单 dex、V1+V2（apksigner 实测），versionCode 84 / `0.4.0-m90`；比 m89 大 146 B。m75～m89 包未覆盖，未提交 git（HEAD 仍 `e6f76ce`）。

**设备还原**：`layout_preset_l = split`、`widgets = time,media`、`night_mode=1`、前台 `HomeActivity`、`animator_duration_scale=1`、分辨率 1280×720。

"""

text, bom = read(RD)
assert bom
if not text.endswith("\r\n"):
    text += "\r\n"
text += README_SECTION.replace("\n", "\r\n")
write(RD, text, True)
print("ok readme")

DEV_SECTION = """## 3ej40 m90（2026-11-14，三卡布局格间白条单击换位）

### 1. 现象与第一步定位

用户一句：「三卡布局单击小白条切换组件位置功能失效」。

先按「有没有触发、有没有落盘、有没有重绘」三段拆：

1. 手势有没有命中？命中 —— 点卡间那条缝（屏幕 x≈890，缝宽 21px）后 `Prefs` 立刻变化，说明 `onSwapRows` → `swapSlots` 整条链跑到了。
2. 落盘对不对？对 —— 文件里 `widgets` 从 `time,media` 变成 `media,time`。
3. 界面为什么不变？`populate()` 读的就是 `preset.slotIds(slotCount, ids)`，它在 `thirds` 分支里写死返回 `{"media","time"}`，与列表顺序无关。

第三段是根因。留档一个操作细节：**只改偏好不重启，界面不会刷新**，所以第一轮验证必须点白条（走 `populate`），不能只 grep 文件 —— 否则会误判成「已经修好」。

另外要注意缝的精确位置：三卡布局的内容区从 dock 右侧起算，两段 387px、缝宽 21px，靠目测的坐标差 30px 就会落到卡片上（卡片不消费触摸，点击什么都不会发生，看起来也像「失效」）。用像素扫白条亮度定位到 x=503 / 890 才稳定复现。

### 2. 修法：编排跟着列表走

`slotIds` 是「这一版式当前该摆哪几张卡」的唯一来源，`populate`、`applyLayout`（`grid.setLayout` 的 slotOrder）、`swapSlots`、`layoutThirds` 的 `f.order` 全部读它。让 `thirds` 跟着列表顺序，交换才落得下去：

```java
pairOrder(order, count, available, "media", "time");
```

`pairOrder` 的规则只有两条：

- 两张卡都在 → 按它们在 `available` 里的出现顺序依次填空，`thirds` 就是「列表里先出现的那张在左（上）」；
- 缺一张 → 回固定位，缺的那格留空。这条是既有口径（自检「删除固定卡保留空位」断言 `["", "time"]`），本轮原样保留 —— 只剩时间卡时它仍然待在第二格，不会突然跳到第一格让用户以为布局坏了。

### 3. 为什么顺手改 dash

`dash` 的 `slotIds` 是同一段代码结构：写死 `{time, media}`。它没有格间白条（`frame()` 的 dash 分支不建 `Grip`），所以单击这条路径用户碰不到；但长按把卡拖到另一格走的是同一个 `swapSlots` → 同样会被盖回去。两处语义完全一致，收进同一个 `pairOrder` 比复制两遍更不容易再分叉。

默认外观零变化：初始 `widgets=time,media` 下 `dash` 仍是「时间 | 媒体」，`thirds` 仍是「音乐 | 时间」。

### 4. 注释订正

`HomeActivity#onSwapRows` 里原有这句：「三卡的段号含地图，不能拿它直接交换全局组件列表中的其他卡」。代码是对的，理由写错了 —— `layoutThirds` 建的是 `Grip(land, i)`，`i` 从 0 起，**0 就是地图|卡片那条缝**，`index--` 后成 −1 被 `if (index >= 0)` 拦住。所以正确说法是「格0 是地图位，它的缝减 1 后为 −1 自然跳过」。改注释不改逻辑，免得下一个人按错误的理由去「修」那段减法。

### 5. 自检口径

- 改：「默认列表三卡创建媒体和时间」→「默认列表三卡按列表顺序取媒体和时间」，期望 `[time, media]`（`defaultIds = {time, sys, media, nav, apps}`）。
- 加：「三卡白条换位后编排跟随列表」—— 传 `{media, time, sys}` 期望 `[media, time]`，直接钉住这次的修法。
- 不动：「删除固定卡保留空位」`["", "time"]`，缺卡仍占固定格。

94 → **95** 项，装机实测 95 / 0。

### 6. 验证、体积与边界

同机位实测：`docs/m90_swap_before_after.png`（左 `media,time` = 地图|音乐|时钟，右 `time,media` = 地图|时钟|音乐）；点击往返三次、点地图侧缝顺序不变、`am force-stop` 冷启动保持、长按拖卡换位生效。

离线 14 套 397 / 0（含编译）、装机自检 95 / 0、crash 缓冲为空。release 448615 → **448761 B**（+146 B）。

边界：竖屏未单独实机点按（`swapSlots` 用槽位索引，与方向无关；离线自检覆盖横竖两套几何）；`dash` 的拖卡换位只做了逻辑收口、未取图；缺卡回固定格的语义没有重新设计。仅 MuMu 模拟器验证，真车未测。
"""

text, bom = read(DV)
assert bom
if not text.endswith("\r\n"):
    text += "\r\n"
text += "\r\n" + DEV_SECTION.replace("\n", "\r\n")
write(DV, text, True)
print("ok devsummary")
