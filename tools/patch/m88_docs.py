# -*- coding: utf-8 -*-
"""m88 三份文档续写：CHANGELOG 置顶 / README §4.175 / DEV-SUMMARY 3ej38。

编码红线：CHANGELOG 无 BOM，README 与 DEV-SUMMARY 带 BOM，全部 CRLF。
一律二进制读写，避免 io.open(text) 把 CRLF 归一成 LF。
"""
import io

CHANGELOG = u"""## 2026-11-14（导航卡距离与路名间距 + 时间放大 + 绿红读秒盘按参考图改双层 · m88 发布）

- 需求原话（三条）：「16米和无名道路上下需要优化间距，左下角时间需要加大」；「绿灯参考 @image#1 / 红灯参考 @image#2」；「当前计时器几秒同步一次」。
- **距离与路名间距**：`vGap` 0.030h → **0.058h**。根因是 `CAP_RATIO` 按拉丁大写定的，而中文「无名道路」的实际墨高比它高约 5px，把预留的间隙吃掉一半 —— 0.030h 名义 8.7px，实测墨迹只剩 **4px**。改后实测 **10px**，约等于路名字高（20px）的一半；「数字 + 单位 + 路名」整块仍在 `headH` 里重新居中，不偏向上或下。
- **左下角时间**：`timeSize` 从 `min(footH*0.44, w*0.078)` 提到 `min(footH*0.66, w*0.105)`，字号 25.7 → **34.7px**，实测墨高 18.5 → **23px**，与「16米」的 29px 只差一档，下段终于有主次。右侧 `eta` 固定按 `0.44*timeSize` 从属，`ellipsize` 兜底，放大后仍不压左列。
- **读秒盘改双层（按两张参考图）**：外层整块亮灯色（`discPaint` 0.94）+ 内芯同色压暗、半径 `NAV_CORE_R = 0.76R`（参考图横向采样环厚 ≈0.24R），白色读秒压在内芯上；m87 的 0.88 白描边环撤掉 —— 参考图上那圈白是卡片自己的描边，不是盘的一层。
- **色值取参考图实测采样**：绿 外圈 `#10CF6B` / 内芯 `#088E4A`；红 外圈 `#EF4139` / 内芯 `#A52C29`；黄沿用 `#F6C02B` / `#8A6410`。`NAV_C_*` 常量与 `pNavDisc* / pNavCore*` 统一引用，不再留两份字面量。
- **渐变同步**：`navLayerColor` 的三层语义改成 `0 = 外盘 / 1 = 内芯 / 2 = 无`，m86 的 400ms `drawNavLightFade` 跟着改成双层交叉淡化（旧态按 `1-p`、新态按 `p`），换灯色时不再残留白环。
- **注释订正**：`NavCardStore` 类头「12s 无更新即视为导航结束」与 `EXPIRE_PING`「12.25s」是 m87 把 `FRESH_MS` 改 5000 后的遗留描述，一并改成 5s / 5.25s。
- **计时器同步口径（回答「几秒同步一次」）**：高德 `KEY_TYPE=60073` 每秒一条 → 本地 `countdownSeconds()` 用 `elapsedRealtime() - lightAt` 取整秒递减，**不依赖每秒广播**；界面 `postInvalidateDelayed(250L)` 每 **250ms** 重绘一次，所以数字在秒边界 0～250ms 内翻页；超过 `(初值 + 5s)` 没有新广播返回 −1，退回中性细环 + 限速；卡片过期窗口 `FRESH_MS = 5000`（+250ms ping）。
- **版本**：`app/build.gradle` 81→82 / `0.4.0-m87`→`0.4.0-m88`。
- **验证**：`docs/m88_before_after.png`（m87 ↔ m88，同一机位裁切，间距 4→10px、时间 25.7→34.7px）；`docs/m88_light_ref.png`（参考图 ↔ 实现，绿/红各一行，双层结构与色值一致）；`docs/m88_card_green.png`（绿 25s）、`m88_card_red.png`（红 39s）、`m88_card_yellow.png`（黄 4s）三态；自检 109/0（`docs/m88_selfcheck.png`）、离线 14 套 397/0、crash 空。
- **取证口径**：真机 高德 在跑时每秒发自己的 `60073`，会把注入的灯态盖掉（本轮先 `am force-stop com.autonavi.amapauto` 再做受控三态）。

"""

README = u"""### 4.175 导航卡距离间距 / 时间放大 / 读秒盘双层（2026-11-14，m88）

需求三条：「16米和无名道路上下需要优化间距，左下角时间需要加大」；「绿灯参考 / 红灯参考」两张参考图；「当前计时器几秒同步一次」。

| 项 | 结论 / 改法 |
|---|---|
| 间距 | `vGap` 0.030h → **0.058h**。`CAP_RATIO` 是拉丁大写口径，中文路名实际墨高比它高约 5px，名义 8.7px 的间隙实测只剩 **4px**；改后实测 **10px**（≈路名字高 20px 的 0.5 倍），整块仍在 `headH` 内居中 |
| 时间 | `timeSize` `min(footH*0.44, w*0.078)` → `min(footH*0.66, w*0.105)`：字号 25.7 → **34.7px**，墨高 18.5 → **23px**；`eta` 按 `0.44*timeSize` 从属，`ellipsize` 兜底不压左列 |
| 读秒盘 | 双层：外层亮灯色整圆（`discPaint` 0.94）+ 内芯同色压暗、`NAV_CORE_R = 0.76R`（参考图采样环厚 ≈0.24R）；白读秒压内芯；m87 的 0.88 白描边环撤掉（参考图那圈白是卡片描边） |
| 色值 | 绿 外 `#10CF6B` / 内 `#088E4A`；红 外 `#EF4139` / 内 `#A52C29`；黄 `#F6C02B` / `#8A6410`。全部走 `NAV_C_*` / `NAV_CORE_*` 常量，`pNavDisc*`、`pNavCore*` 不再写字面量 |
| 灯态渐变 | `navLayerColor` 三层语义改 `0=外盘 / 1=内芯 / 2=无`；400ms `drawNavLightFade` 同步改双层交叉淡化，无白环残影 |
| 计时器口径 | 数据源 1 条/秒（`KEY_TYPE=60073`）；本地 `countdownSeconds()` 用 `elapsedRealtime() - lightAt` 取整秒递减，不依赖广播；重绘 `postInvalidateDelayed(250L)`（250ms）；`(初值+5s)` 无新广播 → −1 退回中性细环；卡片过期 `FRESH_MS=5000`（+250ms ping） |
| 注释订正 | `NavCardStore` 类头「12s」与 `EXPIRE_PING`「12.25s」是 m87 改 5000 后的遗留描述，改为 5s / 5.25s |
| 版本 | `app/build.gradle` 81→82 / `0.4.0-m87`→`0.4.0-m88` |

**验收**：`docs/m88_before_after.png` 同机位裁切对照 —— 「16米 / 无名道路」墨迹间隙 4px → 10px，底部时间 25.7px → 34.7px（墨高 18.5 → 23px），右侧 `eta` 未被挤压。`docs/m88_light_ref.png` 四格对照（参考绿 / 实现绿 / 参考红 / 实现红）：外环亮、内芯暗的双层结构与采样色值一致，`docs/m88_card_green.png`（绿 25s）、`m88_card_red.png`（红 39s）、`m88_card_yellow.png`（黄 4s）三态排版无重叠与截断。离线 **14 套 397/0**（`docs/checks.json`，含编译）、装机自检 **109/0**（`docs/m88_selfcheck.png`）、crash 缓冲为空。

**边界**：环厚按 0.76R 取参考图采样值（±0.02R 属肉眼不可辨范围），未做逐像素比对。**取证必须在 高德 未运行的前提下做** —— 实车/模拟器里 高德 每秒发自己的 `60073`，会在一秒内覆盖注入值（本轮先 `am force-stop com.autonavi.amapauto`）。m87 遗留的「日间深墨分支无可判读像素证据」本轮未复测，仍挂账。过渡仍为 300ms、未做逐帧时序量化。仅 MuMu 模拟器验证，真车未测。

**交付**：`dist/legacy-home-m88-release.apk` —— 456980 B，SHA256 前 20 位 `f5981e6471fd4b17f215`，单 dex、V1+V2（apksigner 实测），versionCode 82 / 0.4.0-m88。m75～m87 包未覆盖，未提交 git（HEAD 仍 `e6f76ce`）。

**设备还原**：昼夜取证件本轮未改 `night_mode`，终态仍为 1（夜间）；前台 `HomeActivity`、`animator_duration_scale=1`、装机 `0.4.0-m88`。分辨率本轮因实例重启漂到 720×1280 竖屏，用 `wm size reset` + `cmd window user-rotation lock 1` + `wm density 280` 恢复到 **1280×720**（`wm size 1280x720` 与旋转叠加会得到 720×1280，是本次踩到的坑）。
"""

DEV = u"""## 3ej38 m88（2026-11-14，导航卡间距 / 时间放大 / 读秒盘双层）

### 1. 需求

1. 「16米和无名道路上下需要优化间距」—— 上段「距离」与「下一道路名」两次叠在一起。
2. 「左下角时间需要加大」—— m87 的时间比「16米」还小，下段没有主次。
3. 「绿灯参考 / 红灯参考」两张截图 —— 圆盘样式与配色要对齐。
4. 「当前计时器几秒同步一次」—— 口径澄清。

### 2. 间距：名义 8.7px 实测只剩 4px

`vGap` 在 m87 之后已经放过一次（0.012h → 0.030h），用户仍觉得贴。逐行量墨迹才发现原因不在 `vGap` 本身：

- `roadInk = roadSize * CAP_RATIO` 里 `CAP_RATIO` 是**拉丁大写**口径（≈0.72），中文「无名道路」的实际墨高约 `0.88 * roadSize`，比预算高 4～5px；
- 于是 `vGap + roadInk - 真实墨高 ≈ 8.7 + 15.2 - 20 ≈ 4px`，与逐行统计完全对上（数字墨带 54–82，路名墨带 87–106，间隙 4px）。

改 `vGap = h * 0.058f`（≈16.8px）后实测间隙 **10px**，正好是路名字高的 0.5 倍，符合 8pt 网格下的呼吸感；`blockTop` 仍按「数字墨高 + vGap + 路名墨高」重新居中，整块不会偏上或偏下。

### 3. 时间：从「比距离还小」到「只差一档」

m87 是 `min(footH*0.44, w*0.078)`（25.7px），比「16米」的 38.9px 小得多。m88 改成 `min(footH*0.66, w*0.105)`（34.7px），实测墨高 18.5 → 23px，与「16米」墨高 29px 只差一档，形成「时间 > 距离 > 路名」的层级。`eta` 不再等比放大，固定 `max(sp10, timeSize*0.44)`，并继续用 `ellipsize` 兜底，放大后仍不挤压左列。

### 4. 读秒盘：从「实心色盘 + 白环」到参考图的双层

两张参考图横向采样（过圆心的那一行）：

| 灯态 | 外圈（亮） | 内芯（暗） | 环厚 / 半径 |
|---|---|---|---|
| 绿 | `#10CF6B` | `#088E4A` | 5 / 21 ≈ 0.24 |
| 红 | `#EF4139` | `#A52C29` | 同上 |

实现：`cv.drawCircle(cx, cy, R, pNavDisc*)` 画外层亮色整圆，再 `cv.drawCircle(cx, cy, R*NAV_CORE_R, pNavCore*)` 画内芯，`NAV_CORE_R = 0.76f`；白读秒压在内芯上（`ringR*1.10` 字号），对比度比压在亮色盘面上高得多。m87 的 0.88 白描边环撤掉 —— 参考图里那圈白是卡片自身的描边。`navLayerColor` 的三层语义随之改成 `0=外盘 / 1=内芯 / 2=无`，m86 的 400ms 交叉淡化同步改成双层。

### 5. 计时器同步口径（回答提问）

| 环节 | 频率 | 说明 |
|---|---|---|
| 高德 `KEY_TYPE=60073` | **1 条 / 秒** | 带 `trafficLightStatus` + `redLightCountDownSeconds` 初值 |
| 本地递减 | **1 秒 / 次** | `countdownSeconds()` = `lightSec - (elapsedRealtime() - lightAt)/1000`，广播只给初值，不依赖每秒都来 |
| 界面重绘 | **250ms / 次** | `postInvalidateDelayed(250L)`（与格律 v0.34 的 `Wb` 同口径）；过渡期 32ms，结束后自动回落 250ms |
| 失效判定 | `(初值 + 5s)` | 超过仍无新广播 → 返回 −1，圈退回中性细环 + 限速，不显示假读秒 |
| 卡片过期 | **5s**（+250ms ping） | `FRESH_MS = 5000`，结束导航后最迟 5.25s 收起 |

### 6. 验证与交付

| 判据 | 结果 |
|---|---|
| 间距 | 逐行墨迹统计：数字 51–79 / 路名 90–109，间隙 **4px → 10px** |
| 时间 | 字号 25.7 → 34.7px，墨高 18.5 → 23px（`docs/m88_before_after.png`） |
| 灯态盘 | `docs/m88_light_ref.png` 四格对照（参考绿/实现绿/参考红/实现红），双层与色值一致 |
| 三态 | `docs/m88_card_green.png`（25s）/ `m88_card_red.png`（39s）/ `m88_card_yellow.png`（4s），无重叠截断 |
| 回归 | 离线 **14 套 397/0**（`docs/checks.json`，含编译）、装机自检 **109/0**（`docs/m88_selfcheck.png`）、crash 空 |

`dist/legacy-home-m88-release.apk` —— 456980 B，SHA256 前 20 位 `f5981e6471fd4b17f215`，单 dex、V1+V2，versionCode 81→82 / `0.4.0-m87`→`0.4.0-m88`；m75～m87 包未覆盖，未提交 git。

过程中踩到的坑：① 真机 高德 在后台每秒发自己的 `60073`，注入的绿/红会在 1 秒内被盖掉，三态取证必须先 `am force-stop com.autonavi.amapauto`；② MuMu 实例重启后分辨率漂成 720×1280 竖屏，`wm size 1280x720` 与旋转叠加反而得到竖屏，正解是 `wm size reset` + `cmd window user-rotation lock 1` + `wm density 280`；③ adb 每次调用都会重启 server，`emulator-5554` 与 `127.0.0.1:16384` 会交替 offline，命令里一律先 `connect` 再 `wait-for-device`。

边界：环厚取 0.76R（参考图采样 ±0.02R），未做逐像素比对；m87 遗留的「日间深墨分支无可判读像素证据」本轮未复测；过渡仍 300ms、未做逐帧时序量化；仅 MuMu 模拟器验证，真车未测。
"""


def w(path, add, prepend, bom):
    d = io.open(path, "rb").read()
    body = add.replace(u"\n", u"\r\n").encode("utf-8")
    out = body + d if prepend else d + body
    io.open(path, "wb").write(out)
    return len(d), len(out)


print("CHANGELOG", w("CHANGELOG.md", CHANGELOG, True, False))
print("README", w("README.md", README, False, True))
print("DEV", w("docs/DEV-SUMMARY.md", DEV, False, True))
