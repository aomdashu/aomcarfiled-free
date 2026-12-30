# -*- coding: utf-8 -*-
"""m87：README 追加 §4.173（m86 补记）与 §4.174（m87）。README 带 BOM、全 CRLF。"""
import io

P = r"C:/Users/AOMMASTER/Downloads/哈佛h6远峰车机/legacy_home/README.md"
d = io.open(P, "rb").read()
assert d.startswith(b"\xef\xbb\xbf"), "README 应带 BOM"
assert d.count(b"\n") == d.count(b"\r\n"), "README 应为全 CRLF"

TAIL = u"""
### 4.173 红绿灯灯态切换 400ms 交叉淡化（2026-11-14，m86 · 补记）

需求：「红绿灯切换增加渐变效果」。m86 发布后直接进入 m87 改动，条目当时未落文档，本节与 4.174 同批补齐；`dist/legacy-home-m86-release.apk` 本身未改动、未覆盖。

| 项 | 结论 / 改法 |
|---|---|
| 时长曲线 | `NAV_FADE_MS = 400L`（Material 3 `--duration-long2`），`fadeP = 1-(1-t)³` 近似 `decelerate(0,0,0.2,1)` |
| 三层交叉 | 旧态（盘 / 发光 / 环）按 `1-p` 淡出、新态按 `p` 淡入；`navLayerColor(state, layer, night)` 把「红 / 黄 / 绿 / 无读秒」统一成 4 种视觉状态 |
| 零分配 | 两组过渡 Paint 只复用三种 style（FILL / 9dp STROKE / 2.5dp STROKE），构造期定型；onDraw 只 `setColor` + `setAlpha` |
| 不造假态 | 数字不在渐变内，灯态语义即时更新；首次绘制不渐变；连续快速切换从上一次目标态续接 |
| 节奏 | 过渡期 `postInvalidateDelayed(32L)`，结束后回到 250 ms 读秒自刷新 |
| 版本 | `app/build.gradle` 79→80 / `0.4.0-m85`→`0.4.0-m86` |

**验收**：连拍序列 `docs/m86_fade_seq.png` —— t=0 红 30 → t=0.12 / 0.24 s 出现红绿叠加中间色 → t=0.36 s 起稳定为绿，全段 400 ms 内完成；稳态帧与 m85 像素一致（`docs/m86_steady_ab.png`）。离线 14 套 397/0、装机自检 109/0、crash 缓冲为空。

**边界**：渐变只作用于颜色层，数字与灯态语义即时；仅 MuMu 验证，真车未测。

**交付**：`dist/legacy-home-m86-release.apk` —— 455405 B，SHA256 前 20 位 `62ded67cd3de4db3ce91`，单 dex、V1+V2，versionCode 80 / 0.4.0-m86。m75～m85 包未覆盖。

### 4.174 导航卡三段式对齐参考图 + 卡/盘场景过渡 + 收起时机（2026-11-14，m87）

需求三条：「参考图片优化导航卡片」；「导航卡片和时间表盘切换增加过渡动画」；「结束导航后，时间卡片需要较多时间才关闭导航卡片」。

| 项 | 结论 / 改法 |
|---|---|
| 三段式 | `headBottom = h*0.500f` / `midBottom = h*0.738f` 两条 `pNavHair`（0.10 alpha）分带；上段「箭头 + 距离 + 下一道路名 + 读秒圈」，中段「胶囊 + 全程剩余」，下段「时间 + 预计到达」。除细线外不恢复任何底框（m83 删掉的整块信息板不复现） |
| 箭头 | 回到上段左侧、保持放大：`arrowSize = min(headH*0.96, w*0.26)`，占位按墨迹 `arrowInk = arrowSize*0.70`（轮廓归一化 ±0.343） |
| 距离分级 | 按 `[0-9.]` 前缀把 `segRemain` 切成数字 + 单位：`bigSize = min(headH*0.52, w*0.118)`、`unitSize = bigSize*0.52`，单位基线只抬 `numInk*0.05`；量宽先扣单位宽再 ellipsize |
| 路名居中 | 下一道路名在「数字 + 单位」整组上取中，再 clamp 到 `[pad, ringLeft]`，长名先 ellipsize 不压红圈 |
| 读秒圈 | 「0.20 半透明盘」→「0.94 实心色盘 + 0.88 白描边」，`navLayerColor` 三层同步；无读秒仍回落中性细环 + 限速（m83 口径） |
| 中段胶囊 | `pillH = min(midH*0.66, h*0.152)`、`dotR = pillH*0.19f`；胶囊最大宽度 = 卡宽 − 右侧剩余 −「还有 N 个」，右侧 `还有3个` 用 `pNavUnit`、`1.5公里` 用 `pNavBig`，同一 `midCy` 基线 |
| 底段 | 时间 `timeSize = min(footH*0.44, w*0.078)`、`lineCy = midBottom + footH*0.52f`；`eta` 非空才右对齐绘制；日期行不自绘（`TimeSummary` 已有唯一一行「日期 · 天气」） |
| 墨色 | `pNavBig / pNavMid / pNavDim / pNavUnit` 改为 `NightMode.isNight(c) ? 0xFFFFFFFF : 0xFF14161A`；圈内数字恒白 |
| 场景过渡 | `SCENE_MS = 300L`：切换帧把退场场景渲染进 `Bitmap`（`captureScene`），新场景全量落屏、退场位图按 `1-p` 叠上（`p = 1-(1-t)²`），`postInvalidateDelayed(32L)` 推进；不用 `saveLayer`、onDraw 零分配。`drawDialScene` 抽出，退场帧 `ghostPass` 期间不推进灯态渐变、不排队自刷新 |
| 收起时机 | `FRESH_MS` 12000 → **5000**（`EXPIRE_PING = FRESH_MS + 250ms`），最迟 5.25 s 收起（原 12.25 s） |
| 过期再导航 | 心跳内容一字不变时 `sameContent` 早退，导致「过期 → 再导航」停在表盘：加 `wasExpired`，过期态重新拿到导航载荷强制 `notifyUi()` |
| ETA 语义 | `ROUTE_REMAIN_TIME_AUTO` 是剩余秒数，旧实现当钟点拼成「预计16:00到达」。新增 `formatArrival()`（当前时刻 + 剩余时长，静态 `Calendar` 复用），22:24 + 960 s → 「预计22:40到达」；删掉失效的 `formatClock()` |
| 版本 | `app/build.gradle` 80→81 / `0.4.0-m86`→`0.4.0-m87` |

**验收**：同机 m86 ↔ m87 对照（`docs/m87_before_after.png`）—— 箭头回上段左侧、`16`/`米` 分级、胶囊 + 圆点包住「非机动车道」、「还有3个 1.5公里」靠右、读秒盘实心 + 白环、底部多出「预计…到达」。过渡靠设备端连拍回放捞到双场景叠加帧（`docs/m87_fade_mid.png`：表盘大字/指针/刻度与导航卡箭头/16米/红圈同时可见；`docs/m87_open_fade.png` 为进入导航三帧）。收起时机日志实测 `nav at=3069201` → `dial at=3074517`，四次取值 5217 / 5266 / 5269 / 5316 ms。红灯读秒 12→11 逐秒递减（`docs/m87_card_zoom.png`）；无灯态回落中性细环 + 限速 60（`docs/m87_card_speed.png`）。自检 109/0（`docs/m87_selfcheck.png`）、离线 14 套 397/0、crash 空。

**边界**：三段式仍是纯 Canvas 相对布局；`eta` 为空时右列空态不画（不造假值）。**日间深墨分支未取得可判读的像素证据** —— 终包上 `night_mode=0` 冷启动后卡面与壁纸仍为深色、箭头仍为白（`isNight()` 仍为真），疑为既有昼夜外观链路（`AppDisplay` recreate / 壁纸选片）在冷启动后与偏好不同步，与本轮改动无关，列为待复核。过渡仅 300 ms，`screencap` 单帧 0.49～0.79 s，未做逐帧时序量化。仅 MuMu 模拟器验证，真车未测。

**交付**：`dist/legacy-home-m87-release.apk` —— 456986 B，SHA256 前 20 位 `c1335c1287d40bf38422`，单 dex、V1+V2，versionCode 81 / 0.4.0-m87。m75～m86 包未覆盖，未提交 git（HEAD 仍 `e6f76ce`）。

**设备还原**：昼夜取证临时改 `night_mode`，取图后原始字节整文件写回，`legacy_home.xml` 3417 B / SHA256 前 20 `519e86d8861084f689db` 与取证前字节一致，属主 `u0_a59`；夜间 `night_mode=1`、前台 `HomeActivity`、`animator_duration_scale=1`、最终装机 `0.4.0-m87`。
"""

new = d + TAIL.replace("\n", "\r\n").encode("utf-8")
io.open(P, "wb").write(new)
print("README", len(d), "->", len(new), "bytes")
print("BOM", new.startswith(b"\xef\xbb\xbf"), "bareLF", new.count(b"\n") - new.count(b"\r\n"))
