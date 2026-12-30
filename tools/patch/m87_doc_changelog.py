# -*- coding: utf-8 -*-
"""m87：CHANGELOG 置顶（m87 正式条目 + m86 补记）。CHANGELOG 无 BOM、全 CRLF。"""
import io
import os

P = r"C:/Users/AOMMASTER/Downloads/哈佛h6远峰车机/legacy_home/CHANGELOG.md"
d = io.open(P, "rb").read()
assert not d.startswith(b"\xef\xbb\xbf"), "CHANGELOG 不应带 BOM"
assert d.count(b"\n") == d.count(b"\r\n"), "CHANGELOG 应为全 CRLF"

HEAD = u"""## 2026-11-14（导航卡三段式对齐参考图 + 卡/盘场景过渡 + 结束导航 5.3s 收起 · m87 发布）

- 需求原话（三条）：「@skill:ui-design-system @image#1:Clipboard_Screenshot.png 参考图片优化导航卡片」；「导航卡片和时间表盘切换增加过渡动画，结束导航后，时间卡片需要较多时间才关闭导航卡片」。
- **版式（对齐参考图）**：`drawNavCard` 从 m85 的「上部文本 + 下部箭头」改成参考图的三段式，两条 `pNavHair`（0.10 alpha）分隔细线分带，除此之外不恢复任何底框：上段「转向箭头（左、放大）+ 距离（大数字 + 小单位）+ 下一道路名 + 右上读秒圈」，中段「当前道路胶囊（圆点 + 路名）+ 全程剩余（右）」，下段「当前时间（左）+ 预计到达（右）」。关键参数：`headBottom = h*0.500f`、`midBottom = h*0.738f`、`arrowSize = min(headH*0.96, w*0.26)`、`arrowInk = arrowSize*0.70`、`bigSize = min(headH*0.52, w*0.118)`、`unitSize = bigSize*0.52`、`pillH = min(midH*0.66, h*0.152)`、`lineCy = midBottom + footH*0.52f`。
- **「16米」拆数字 + 单位**：按 `[0-9.]` 前缀切分 `segRemain`，数字用 `pNavBig`、单位用 `pNavUnit`（`bigSize*0.52`，基线只抬 `numInk*0.05`），量宽时先扣单位宽再 ellipsize，单位不会把数字挤出卡外；下一道路名在「数字 + 单位」整组上取中，再 clamp 到 `[pad, ringLeft]`。
- **读秒圈**：从 m83 的「0.20 半透明盘 + 彩环」改成参考图的「0.94 实心色盘 + 0.88 白描边」，`navLayerColor` 三层同步（盘 0.94 / 发光 0.32 / 环 `0xFFFFFFFF@0.88`）；无读秒态仍是中性细环 + 限速数字，不造假值（m83 口径不变）。
- **中段胶囊**：`cv.drawRoundRect(navRect, pillH*0.5, …)` 画 `pNavPillFill` / `pNavPillStroke`，圆点 `dotR = pillH*0.19f`；胶囊最大宽度 = 卡宽 − 右侧剩余 − 「还有 N 个」，长路名先截断再量宽、绝不压过去；右侧「还有3个」用 `pNavUnit`、「1.5公里」用 `pNavBig`，同一 `midCy` 基线。
- **底段**：时间 `timeSize = min(footH*0.44, w*0.078)`；`eta` 仅在非空时右对齐绘制（空态不画，不造假值）；**日期行不自绘** —— `TimeCard` 的 `TimeSummary` 已经画了唯一一行「日期 · 天气」，再画一遍屏幕上就是两行同样的日期（本轮实测踩到并删掉 `navDateLine()` 及其键值缓存）。
- **墨色跟随主题**：`pNavBig / pNavMid / pNavDim / pNavUnit` 从写死白改成 `NightMode.isNight(c) ? 0xFFFFFFFF : 0xFF14161A`，圈内数字仍恒白（压在彩色盘上）。
- **场景过渡（卡 ↔ 表盘）**：新增场景机 `SCENE_MS = 300L`。切换那一帧把退场场景渲染进 `Bitmap`（`captureScene`，复用 `Canvas`，尺寸不变则 `eraseColor(0)`），随后新场景全量落屏、退场位图按 `1 - p` 的 alpha 叠上（`p = 1-(1-t)²` 平方缓出），`postInvalidateDelayed(32L)` 推进；不用 `saveLayer`、onDraw 不分配。`onDraw` 表盘主体抽出为 `drawDialScene`，退场帧用 `ghostPass` 标记，期间不推进灯态渐变状态机、不排队 250ms 读秒自刷新。切换时打 `Log.i("leghome.ClockScene", "nav|dial at=…")` 便于实测收起时机。
- **收起时机**：`NavCardStore.FRESH_MS` 12000 → **5000**（`EXPIRE_PING = FRESH_MS + 250ms`），结束导航后最迟 **5.25 s** 收起，原为 12.25 s。
- **过期后重新导航不出卡**（本轮实测发现的连带缺陷）：高德心跳内容常常一字不变，`sameContent` 早退导致「过期 → 再次导航」停在表盘。加 `wasExpired = now - old.at >= FRESH_MS`，过期态重新拿到导航载荷时强制 `notifyUi()`。
- **ETA 语义修正**：`ROUTE_REMAIN_TIME_AUTO` 是**剩余秒数**，旧实现直接当钟点拼成「预计16:00到达」（剩余 16 分钟被读成下午四点）。新增 `formatArrival()` 按「当前时刻 + 剩余时长」取整到分（静态 `Calendar` 复用），实测 22:24 + 960 s → 「预计22:40到达」；随之删掉失效的 `formatClock()`。
- **验证**：同机 m86 ↔ m87 对照（`docs/m87_before_after.png`）—— 箭头回到上段左侧、`16` 与 `米` 分级、胶囊 + 圆点包住「非机动车道」、「还有3个 1.5公里」靠右、读秒盘变实心 + 白环、底部多出「预计…到达」。过渡用设备端连拍回放捞到双场景叠加帧（`docs/m87_fade_mid.png` 表盘大字/指针/刻度与导航卡箭头/16米/红圈同时可见；`docs/m87_open_fade.png` 为进入导航的三帧序列）。收起时机日志实测 `nav at=3069201` → `dial at=3074517`，四次取值为 **5217 / 5266 / 5269 / 5316 ms**；红灯读秒 12→11 逐秒递减（`docs/m87_card_zoom.png`），无灯态回落中性细环 + 限速 60（`docs/m87_card_speed.png`）。回归：离线 **14 套 397/0**、装机自检 **109/0**、crash 缓冲为空。
- **设备还原**：昼夜取证临时改 `night_mode`，取图后按原始字节整文件写回，最终 `legacy_home.xml` 3417 B / SHA256 前 20 `519e86d8861084f689db` 与取证前**完全一致**，属主 `u0_a59`；夜间 `night_mode=1`、前台 `HomeActivity`、`animator_duration_scale=1`、最终装机 `0.4.0-m87`。
- **交付**：`dist/legacy-home-m87-release.apk` —— 456986 B，SHA256 前 20 位 `c1335c1287d40bf38422`，单 dex、V1+V2（apksigner 实测），versionCode 80→81 / `0.4.0-m86`→`0.4.0-m87`。m75～m86 包未覆盖，未提交 git（HEAD 仍 `e6f76ce`）。
- **边界**：三段式仍是纯 Canvas 相对布局，`eta` 为空时右列空态不画；**日间深墨分支未取得可判读的像素证据** —— 终包上把 `night_mode` 改成 0 冷启动后，卡面与壁纸仍为深色、箭头仍为白（`isNight()` 仍为真），疑为既有昼夜外观链路（`AppDisplay` recreate / 壁纸选片）在冷启动后与偏好不同步，与本轮改动无关，列为待复核项。过渡仅 300 ms，而 `screencap` 单帧 0.49～0.79 s，中间帧靠连拍回放才捞到，未做逐帧时序量化。仅 MuMu 模拟器验证，真车未测。

## 2026-11-14（红绿灯灯态切换 400ms 交叉淡化 · m86 发布 · 本节为补记）

- 需求原话：「@skill:ui-design-system 红绿灯切换增加渐变效果」。
- **做法**（`widget/ClockWidget.java`）：灯态（红 / 黄 / 绿 / 无读秒）切换时，旧态三层（盘 / 发光 / 环）按 `1-p` 淡出、新态按 `p` 淡入；`NAV_FADE_MS = 400L`（Material 3 `--duration-long2`），`fadeP = 1-(1-t)³` 近似 `decelerate(0,0,0.2,1)`；两组过渡 Paint 只复用三种 style（FILL / 9dp STROKE / 2.5dp STROKE），构造期定型，onDraw 只 `setColor` + `setAlpha`。数字不在渐变内，语义信息始终即时更新，不制造「还没变」的假状态；过渡期间 `postInvalidateDelayed(32L)`，结束后回到 250 ms 读秒节奏；首次绘制不渐变，连续快速切换从上一次目标态续接。
- **验证**：连拍序列 `docs/m86_fade_seq.png` —— t=0 红 30，t=0.12 / 0.24 s 出现红绿叠加的中间色，t=0.36 s 起稳定为绿，全段 400 ms 内完成；稳态帧与 m85 像素一致（`docs/m86_steady_ab.png`）。离线 14 套 397/0、装机自检 109/0、crash 缓冲为空。
- **交付**：`dist/legacy-home-m86-release.apk` —— 455405 B，SHA256 前 20 位 `62ded67cd3de4db3ce91`，单 dex、V1+V2，versionCode 80 / `0.4.0-m86`。m75～m85 包未覆盖。
- **补记说明**：m86 发布后直接进入 m87 改动，条目当时未落文档，本节与 m87 同批补齐；m86 包本身未改动、未覆盖。
- **边界**：渐变只作用于颜色层，数字与灯态语义即时；`byte[] PNG` 图标与真车灯态分布仍未实车核对。仅 MuMu 模拟器验证，真车未测。

"""

new = HEAD.replace("\n", "\r\n").encode("utf-8") + d
io.open(P, "wb").write(new)
print("CHANGELOG", len(d), "->", len(new), "bytes")
print("BOM", new.startswith(b"\xef\xbb\xbf"), "bareLF", new.count(b"\n") - new.count(b"\r\n"))
