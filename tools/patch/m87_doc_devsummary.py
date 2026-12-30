# -*- coding: utf-8 -*-
"""m87：DEV-SUMMARY 追加 3ej36（m86 补记）与 3ej37（m87）。带 BOM、全 CRLF。"""
import io

P = r"C:/Users/AOMMASTER/Downloads/哈佛h6远峰车机/legacy_home/docs/DEV-SUMMARY.md"
d = io.open(P, "rb").read()
assert d.startswith(b"\xef\xbb\xbf"), "DEV-SUMMARY 应带 BOM"
assert d.count(b"\n") == d.count(b"\r\n"), "DEV-SUMMARY 应为全 CRLF"

TAIL = u"""
## 3ej36 m86（2026-11-14，红绿灯灯态切换 400ms 交叉淡化 · 补记）

### 1. 需求与问题

用户原话「红绿灯切换增加渐变效果」。m84 恢复读秒后，灯态从红切绿是**一帧直插**：盘、发光、环三层的色相同时跳变，中间没有任何过渡，观感是闪一下。m86 要的是 Material 式的**交叉淡化**：旧态淡出、新态淡入同时进行，颜色层平滑过渡，但**数字与灯态语义必须即时**——不能出现「还在显示红灯但已经绿灯」的假状态。

### 2. 做法

```
NAV_FADE_MS = 400L                    // Material 3 --duration-long2
fadeP = 1 - (1-t)^3                   // decelerate(0,0,0.2,1) 三次近似
每层 i ∈ {0 盘, 1 发光, 2 环}：
    旧态色 navLayerColor(navFadeFromState, i, night) × (1-fadeP)
    新态色 navLayerColor(navFadeToState,   i, night) × fadeP
数字：不在渐变内，drawNavNumber 照常即时更新
```

状态机只在 `visual = counting ? light : 0` 变化时启动（同灯态下读秒递减不触发）；首次绘制 `navFadeFromState < 0` 时不渐变，避免开机闪一下；连续快速切换时把上一次的目标态作为新的起始态续接，不跳色。两组过渡 Paint 只复用三种 style（FILL / 9dp STROKE / 2.5dp STROKE），构造期定型，onDraw 里仅 `setColor` + `setAlpha`，零分配红线不变。

### 3. 验证

连拍序列 `docs/m86_fade_seq.png`：t=0 红 30；t=0.12 s、0.24 s 出现红绿叠加的中间色（盘仍是红底但环已偏绿）；t=0.36 s 起稳定为绿；全段 400 ms 内完成，之后回到 250 ms 读秒自刷新节奏。稳态帧与 m85 逐像素一致（`docs/m86_steady_ab.png`），说明渐变不影响稳态外观。离线 14 套 397/0、装机自检 109/0、crash 缓冲为空。

### 4. 交付与边界

`dist/legacy-home-m86-release.apk` —— 455405 B，SHA256 前 20 位 `62ded67cd3de4db3ce91`，单 dex、V1+V2，versionCode 80 / `0.4.0-m86`；m75～m85 包未覆盖，未提交 git。边界：渐变只作用于颜色层，数字与灯态语义即时；仅 MuMu 验证，真车未测。本节为补记——m86 发布后直接进入 m87 改动，条目当时未落文档，与 3ej37 同批补齐，m86 包本身未改动、未覆盖。

## 3ej37 m87（2026-11-14，导航卡三段式 + 卡/盘场景过渡 + 结束导航 5.3s 收起）

### 1. 需求拆解

三条需求各自对应一处机制：

| 用户措辞 | 落地对象 |
|---|---|
| 「参考图片优化导航卡片」 | `ClockWidget.drawNavCard` 整体重排为参考图的三段式 |
| 「导航卡片和时间表盘切换增加过渡动画」 | `ClockWidget.onDraw` 的场景机（新增 `captureScene` / `drawDialScene`） |
| 「结束导航后，时间卡片需要较多时间才关闭导航卡片」 | `NavCardStore.FRESH_MS` 与 `EXPIRE_PING` |

### 2. 版式：三段式

```
topPad      = max(7dp, h*0.052)      headBottom = h*0.500      midBottom = h*0.738
上段：箭头（左、放大）+ 距离（大数字 + 小单位）+ 下一道路名 + 右上读秒圈
中段：当前道路胶囊（圆点 + 路名）+「还有 N 个」+ 全程剩余
下段：当前时间（左）+ 预计到达（右）
两条 pNavHair（0.10 alpha）落在 headBottom / midBottom 分带，除细线外无任何底框
```

- 箭头 `arrowSize = min(headH*0.96, w*0.26)`，占位按墨迹 `arrowInk = arrowSize*0.70`（`NavTurnArrows` 路径归一化 ±0.343）——沿用 m85 的墨迹占位判据，否则放大后的箭头必然把文字挤成省略号。
- 距离分级：按 `[0-9.]` 前缀切 `segRemain`，`bigSize = min(headH*0.52, w*0.118)`、`unitSize = bigSize*0.52`，单位基线只抬 `numInk*0.05`；量宽时先扣单位宽再 ellipsize。
- 读秒圈：盘 0.20 → **0.94 实心**、环改 **0.88 白描边**，`navLayerColor` 三层同步（m86 的 400ms 交叉淡化继续生效）。
- 胶囊：`pillH = min(midH*0.66, h*0.152)`、`dotR = pillH*0.19f`；胶囊最大宽度 = 卡宽 − 右侧剩余 −「还有 N 个」，长路名先截断再量宽。
- 底段：`timeSize = min(footH*0.44, w*0.078)`、`lineCy = midBottom + footH*0.52f`；日期行不自绘，交给 `TimeCard` 的 `TimeSummary`（唯一一行「日期 · 天气」），否则屏幕上出现两行同样的日期——本轮实测踩到并删掉 `navDateLine()`。
- 墨色：`pNavBig / pNavMid / pNavDim / pNavUnit` 从写死白改为跟随 `NightMode.isNight()`；圈内数字恒白。

### 3. 过渡：退场位图叠加

```
切换那一帧：
    captureScene(旧场景) → Bitmap（复用 Canvas；尺寸不变则 eraseColor(0)）
    ghostPass = true（期间不推进灯态渐变、不排队 250ms 自刷新）
之后每帧：
    drawScene(新场景) 全量落屏
    ghost alpha = 255*(1-p)，p = 1-(1-t)^2（平方缓出），叠旧场景位图
    postInvalidateDelayed(32L)
```

不用 `saveLayer`（省一次全屏离屏缓冲），onDraw 不分配新对象（Bitmap 只在尺寸变化时重建）。切换时打 `Log.i("leghome.ClockScene", "nav|dial at=…")`，把「何时进卡 / 何时收卡」变成可实测的时间戳。

### 4. 收起时机与两个连带缺陷

| 项 | 改法 |
|---|---|
| 收起太慢 | `FRESH_MS` 12000 → **5000**，`EXPIRE_PING = FRESH_MS + 250ms`，最迟 5.25 s 收起（原 12.25 s） |
| 过期后再导航不出卡 | 心跳内容一字不变时 `sameContent` 早退：加 `wasExpired = now - old.at >= FRESH_MS`，过期态重新拿到导航载荷强制 `notifyUi()` |
| ETA 语义错 | `ROUTE_REMAIN_TIME_AUTO` 是剩余秒数，旧实现当钟点拼成「预计16:00到达」：新增 `formatArrival()`（当前时刻 + 剩余时长，静态 `Calendar` 复用），22:24 + 960 s → 「预计22:40到达」；删掉失效的 `formatClock()` |

### 5. 验证与交付

| 判据 | 结果 |
|---|---|
| 版式 A/B | `docs/m87_before_after.png`：箭头回上段左侧、`16`/`米` 分级、胶囊 + 圆点包住「非机动车道」、「还有3个 1.5公里」靠右、读秒盘实心 + 白环、底部多出「预计…到达」 |
| 场景过渡 | `docs/m87_fade_mid.png` 双场景叠加帧（表盘大字/指针/刻度 + 导航卡箭头/16米/红圈同时可见）；`docs/m87_open_fade.png` 为进入导航三帧序列 |
| 收起时机 | 日志 `nav at=3069201` → `dial at=3074517`（**5316 ms**），四次取值 5217 / 5266 / 5269 / 5316 ms；像素法对照 m86 约 15.1 s → m87 约 8.1 s |
| 灯态 | 红灯读秒 12→11 逐秒递减（`docs/m87_card_zoom.png`）；无灯态回落中性细环 + 限速 60（`docs/m87_card_speed.png`） |
| 回归 | 离线 **14 套 397/0**（`docs/checks.json`，含编译）、装机自检 **109/0**（`docs/m87_selfcheck.png`）、crash 缓冲为空 |
| 偏好还原 | 昼夜取证临时改 `night_mode`，取图后原始字节整文件写回；`legacy_home.xml` 3417 B / SHA256 前 20 `519e86d8861084f689db` 与取证前一致，属主 `u0_a59`；夜间 `night_mode=1`、前台 `HomeActivity`、动画倍率 1、最终装机 `0.4.0-m87` |

`dist/legacy-home-m87-release.apk` —— 456986 B，SHA256 前 20 位 `c1335c1287d40bf38422`，单 dex、V1+V2（apksigner 实测），versionCode 80→81 / `0.4.0-m86`→`0.4.0-m87`；m75～m86 包未覆盖，未提交 git（HEAD 仍 `e6f76ce`）。

边界：三段式仍是纯 Canvas 相对布局；`eta` 为空时右列空态不画。**日间深墨分支未取得可判读的像素证据**——终包上 `night_mode=0` 冷启动后卡面与壁纸仍为深色、箭头仍为白（`isNight()` 仍为真），疑为既有昼夜外观链路（`AppDisplay` recreate / 壁纸选片）在冷启动后与偏好不同步，与本轮改动无关，列为待复核。过渡仅 300 ms，`screencap` 单帧 0.49～0.79 s，中间帧靠连拍回放才捞到，未做逐帧时序量化；`byte[] PNG` 图标路径仍未实车核对。仅 MuMu 模拟器验证，真车未测。

过程中两次返工：① `drawNavCard` 自绘日期行与 `TimeSummary` 重复，删掉自绘行并把 `lineCy` 从 0.36 调到 0.52；② 首版注入广播后导航卡不出现，定位为「内容不变的心跳分片走 `sameContent` 早退」——加 `wasExpired` 后 `ClockScene: nav` 正常打出。另有一次 `m87_apply.py` 因 `drawNavCard` 注释缩进（1 空格 vs 5 空格）精确替换失败，按实际文本修正后通过；未用 `git reset/clean`，旧包未覆盖。
"""

new = d + TAIL.replace("\n", "\r\n").encode("utf-8")
io.open(P, "wb").write(new)
print("DEV-SUMMARY", len(d), "->", len(new), "bytes")
print("BOM", new.startswith(b"\xef\xbb\xbf"), "bareLF", new.count(b"\n") - new.count(b"\r\n"))
