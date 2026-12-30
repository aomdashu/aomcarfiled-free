# -*- coding: utf-8 -*-
"""m84 文档续编：CHANGELOG 置顶 / README §4.171 / DEV-SUMMARY 3ej34。"""
import os

ROOT = os.path.dirname(os.path.abspath(__file__))

CHANGELOG = """## 2026-11-14（红绿灯读秒恢复计数：参考格律桌面 v0.34 协议 + 本地时钟递减 · m84 发布）

- 需求原话：「参考他的红绿灯导航卡片，当前红绿灯不会计数」，附参考包 `格律桌面_v0.34_075.apk`（com.zx.carlauncher，v0.34）。
- **参考包静态反查**（仅取协议键名与设计思路，不复制其代码 / 资源 / 图标；实现仍全 Canvas 自绘）：`gelv-probe/dexdump.txt` 显示 `Yb.onReceive` 按 KEY_TYPE 分流 —— **10001** 导航总览（ICON / 道路 / 距离 / ETA / 限速 / 摄像头，顶层直发 `routeRemainTrafficLightNum`）、**60073（0xeaa9）** 红绿灯分片（`trafficLightStatus`、`redLightCountDownSeconds`、`greenLightLastSecond`、`dir`、`waitRound`）、13011/13012 车道与 TMC。红绿灯 View `Wb.a(II)V` 把原始灯态归一成 0 无 / 1 红 / 2 黄 / 3 绿（4→绿），只在「灯态或初值变化」时记 `SystemClock.uptimeMillis()` 基准；`Wb.onDraw` 用 `sec - (now-base)/1000` 本地递减、超过 `(sec+5)s` 无新广播就不画数字，末尾 `postInvalidateDelayed(250)` 自刷新。配色红 0xFFFF3B30 / 黄 0xFFF6C02B / 绿 0xFF33D15C。包内 `clkSec` 是桌面时钟「带秒」开关（1s / 15s 刷新周期），与红绿灯协议无关，未误用。
- **本机实证**：MuMu 上 `com.autonavi.amapauto` 持续每秒发 `KEY_TYPE=60073`，日志 `light=1/23 → 1/22 → … → 1/9`；`trafficLightStatus=1` 红灯、`redLightCountDownSeconds` 逐秒递减。说明真车协议本身就带读秒，问题在桌面侧吞数据。
- **四处根因**（`data/NavCardStore.java` / `widget/ClockWidget.java`）：① m71 的顶层读秒只在 `redSec < 0` 时读一次，第一次拿到 23 之后所有 22/21/20… 全被吞，数字恒定 —— 这就是「不会计数」的直接原因；② 完全没解析 `trafficLightStatus`，`hasNavPayload` 也不认 60073 分片（旧注释还把 60073 列为 GPS 无关分片），纯读秒广播既不续命也不触发重绘；③ `routeRemainTrafficLightNum` 只在 `EXTRA_TMC_SEGMENT` JSON 里找，10001 分片的顶层直读缺失；④ 没有本地计时基准，`ClockWidget.onTick` 是分钟级、导航卡模式下不重绘，即使数据变了画面也不动。
- **改动**：`NavCardStore` 新增 `lightStatus` / `lightSec` / `lightAt` 三个不可变字段与 `lightStatus()` / `countdownSeconds()`；60073 顶层 extra 每条都读（-2 未带 / -1 明确无读秒 / ≥0 有效初值），灯态按 1 红 / 4→绿 / 其它正数黄归一，`redLightCountDownSeconds` 为统一倒计时初值（绿灯回退 `greenLightLastSecond`），明确无读秒时清掉旧基准；只在灯态或初值变化时重置基准，心跳同值广播不重置；`hasNavPayload` 纳入红绿灯字段、`sameContent` 纳入灯态与初值、日志补 `light=状态/初值`。`ClockWidget` 圈改读 `countdownSeconds()`，补黄灯三件套 Paint（构造期定型），读秒期间 `postInvalidateDelayed(250L)` 自刷新；无读秒 / 数据过期仍回落 m83 的中性细环 + 限速数字，不造假值。`app/build.gradle` 77→78 / `0.4.0-m83`→`0.4.0-m84`。onDraw 零分配不变。
- **验证**：同机 A/B —— 降级装 m83，`t=0` 与 `t=+3s` 圈内都是 **34**（恒定不动）；装回 m84 后 **24 → 20**（约 3～4 秒递减 4）。连续 6 帧绿圈 **15→13→12→10→9→7**（抓帧采样跳过个别值）。四态取证：红 30 / 黄 18 / 绿 12 / 无读秒中性细环 + 限速 60；`docs/m84_light_states.png` 里黄灯 18 与中性 60 是连发注入取证。装机自检 **109/0**、纯 Java **14 套 397/0**、crash 缓冲为空。本轮未改设备偏好：前台 `HomeActivity`、`animator_duration_scale=1`、最终装机 `0.4.0-m84`。证据 `docs/m84_ab_compare.png`、`m84_countdown_seq.png`、`m84_light_states.png`、`m84_selfcheck.png`。
- **交付**：`dist/legacy-home-m84-release.apk` —— 454471 B，SHA256 前 20 位 `4b870639d677d3f0723a`，单 dex、V1+V2，versionCode 78 / 0.4.0-m84。m75～m83 包未覆盖，未提交 git。
- **边界**：本机高德每秒下发递减值，主路径是「逐条解析广播」；本地基准与 250ms 自刷新用于广播间隔拉长 / 短暂丢包时的连续计数，未单独隔离「完全无新广播」场景做像素取证（静态口径与参考包 Wb 一致）。黄灯与无读秒态为注入取证，真车 60073 只观测到 1 红 / 4 绿。参考包仅做静态反查，未安装、未复用其代码或资源。仅 MuMu 模拟器验证，真车未测。

"""

README = """### 4.171 红绿灯读秒恢复计数（2026-11-14，m84）

需求：附 `格律桌面_v0.34_075.apk` 作参考，「当前红绿灯不会计数」。

| 项 | 结论 / 改法 |
|---|---|
| 参考包静态反查 | `KEY_TYPE=60073` 专发红绿灯（`trafficLightStatus` / `redLightCountDownSeconds` / `greenLightLastSecond` / `dir` / `waitRound`）；10001 分片顶层直发 `routeRemainTrafficLightNum`；`Wb` 用「一次初值 + uptime 基准本地递减 + 250ms 自刷新 + 初值+5s 过期不显示」实现计数。只取协议与设计思路，不复制代码 / 资源 |
| 本机实证 | MuMu 高德每秒发 60073，日志 `light=1/23 → 1/22 → … → 1/9`，读秒字段本来就逐秒递减 |
| 根因① | m71 顶层读秒只在 `redSec < 0` 时读一次，首次 23 之后 22/21/20… 全被吞 → 数字恒定 |
| 根因② | 未解析 `trafficLightStatus`，`hasNavPayload` 不认 60073（旧注释误列为 GPS 分片），纯读秒广播不续命、不重绘 |
| 根因③ | `routeRemainTrafficLightNum` 只读 TMC JSON，漏了 10001 顶层直发 |
| 根因④ | 无本地计时基准，`ClockWidget.onTick` 分钟级，导航卡模式无每秒重绘 |
| 改动 | `NavCardStore` 加 `lightStatus/lightSec/lightAt` 与 `lightStatus()` / `countdownSeconds()`；60073 每条都读、灯态归一 1 红 / 4→绿 / 其它黄、红绿共用 `redLightCountDownSeconds`、明确无读秒清基准、心跳同值不重置；`hasNavPayload` / `sameContent` / 日志同步补齐。`ClockWidget` 改读本地倒计时、补黄灯三 Paint、读秒期 `postInvalidateDelayed(250L)`；无读秒仍回落中性细环 + 限速 |
| 版本 | `app/build.gradle` 77→78 / `0.4.0-m83`→`0.4.0-m84` |

**验收**：同机 A/B m83 `34 → 34`（不动）vs m84 `24 → 20`（3～4 秒减 4）；连续 6 帧绿圈 15→13→12→10→9→7；红 30 / 黄 18 / 绿 12 / 无读秒中性环+限速 60 四态齐全；自检 109/0、离线 14 套 397/0、crash 空；前台 HomeActivity、动画倍率 1、最终装机 m84。证据 `docs/m84_ab_compare.png`、`m84_countdown_seq.png`、`m84_light_states.png`、`m84_selfcheck.png`。

**边界**：本机广播每秒下发递减值，主路径为逐条解析；本地基准用于间隔拉长 / 丢包兜底，未单独隔离「完全无新广播」像素取证。黄灯 / 无读秒为注入取证，真车只观测到 1 红 / 4 绿。参考包只做静态反查未安装；仅 MuMu 验证，真车未测。

**交付**：`dist/legacy-home-m84-release.apk` —— 454471 B，SHA256 前 20 位 `4b870639d677d3f0723a`，单 dex、V1+V2，versionCode 78 / 0.4.0-m84。m75～m83 包未覆盖，未提交 git。
"""

DEV = """## 3ej34 m84（2026-11-14，红绿灯读秒恢复计数）

### 1. 需求与参考包反查

用户原话「参考他的红绿灯导航卡片，当前红绿灯不会计数」，附 `格律桌面_v0.34_075.apk`（`com.zx.carlauncher`，v0.34，136642 B）。合规边界：只做本地静态反查取协议键名与设计思路，**未安装、未复制其代码 / 资源 / 图标**，实现仍走本工程全 Canvas 自绘。

反查路径：解压 → Python 解析 dex 字符串池（MUTF-8 长度是 UTF-16 code unit，必须读到 `\\0` 才能取全中文）→ `dexdump.exe -d` 反汇编 → 按字符串引用定位类与方法。产物在 `gelv-probe/`（`dex_strings_all.txt` / `dexdump.txt` / `ref.apk`）。

| 分片 | KEY_TYPE | 关键字段 |
|---|---|---|
| 导航总览 | 10001 | `ICON` / `NEW_ICON`(int 编号)、`NEXT_ROAD_NAME`、`SEG_REMAIN_DIS_AUTO`、`CUR_ROAD_NAME`、`ETA_TEXT`、`ROUTE_REMAIN_DIS_AUTO`、`ROUTE_REMAIN_TIME_AUTO`、`CUR_SPEED`、`LIMITED_SPEED`、`CAMERA_*`、**顶层** `routeRemainTrafficLightNum` |
| 红绿灯 | **60073**（0xeaa9） | `trafficLightStatus`、`redLightCountDownSeconds`、`greenLightLastSecond`、`dir`、`waitRound` |
| 车道 / TMC | 13011 / 13012 | `EXTRA_DRIVE_WAY`（`drive_way_info` / `trafficLaneAdvised`）、`EXTRA_TMC_SEGMENT`（`tmc_info` / `total_distance`） |

`Wb.a(II)V`（灯态、秒数）：4→3 绿 / 1→1 红 / 其它正数→2 黄 / ≤0→0 无；状态或秒数变化才记 `SystemClock.uptimeMillis()` 到字段 `c`，同值心跳不重置。`Wb.onDraw`：`secNow = b - (uptime - c)/1000`，clamp ≥0，`uptime-c > (b+5)*1000` 则不画数字；末尾 `postInvalidateDelayed(250)` 自刷新。颜色 `0xFFFF3B30` 红 / `0xFFF6C02B` 黄 / `0xFF33D15C` 绿。`Qb.a(Tb)` 只把 `Tb.o`(灯态) 与 `Tb.p`(redLightCountDownSeconds) 传给 Wb —— **红绿灯共用一个倒计时字段**，`greenLightLastSecond` 解析但不参与计数显示。包内 `clkSec` 是桌面时钟「带秒」开关（`ac.N()` 返回 1000 / 15000ms 刷新周期），与红绿灯协议无关。

### 2. 本机实证与四处根因

MuMu 上 `com.autonavi.amapauto` 每秒发一条 60073，`logcat leghome.NavCard` 实测：`type=60073 … light=1/23 → 1/22 → … → 1/9`（19:49:18～19:49:32，间隔 1.000s）。真车协议本来就带逐秒递减的读秒，问题在桌面侧。

1. `NavCardStore.apply()` 的 m71 分支 `if (redSec < 0) redSec = anyInt(...)` —— 第一次读到 23 后 `redSec` 不再 <0，之后所有 22/21/20… 全被吞，圈里数字恒定。**这是「不会计数」的直接代码根因。**
2. 从未解析 `trafficLightStatus`；`hasNavPayload` 不含红绿灯字段（m79 旧注释还把 60073 与 10019 / 12205 一起列为 GPS 无关分片），纯读秒广播既不续 `at` 也不触发 `notifyUi`。
3. `routeRemainTrafficLightNum` 只在 `EXTRA_TMC_SEGMENT` JSON 里 `optInt`，漏掉 10001 分片顶层直发。
4. 没有本地计时基准；`ClockWidget.onTick` 只在分钟变化 `invalidate()`，导航卡模式下 `drawNavCard` 之后直接 return，读秒数据再准画面也不刷新。

### 3. 改动清单

| 文件 | 改动 |
|---|---|
| `data/NavCardStore.java` | `NavState` 新增 `lightStatus` / `lightSec` / `lightAt`；新增 `lightStatus()` 与 `countdownSeconds()`（`elapsedRealtime - lightAt`，超过 `(sec+5)s` 返回 -1）；新增 `normalizeLightStatus()`（≤0 无 / 1 红 / 4→3 绿 / 其它→2 黄） |
| 同上 | `apply()` 顶层 60073 字段**每条都读**：-2 未带 / -1 明确无读秒（清 `lightSec` 与灯态）/ ≥0 有效初值；红绿共用 `redLightCountDownSeconds`、`greenLightLastSecond` 回填；10001 顶层 `routeRemainTrafficLightNum` 直读；TMC JSON 仍兼容且只在 `has("trafficLightStatus")` 时归一；只在灯态或初值变化时重置 `lightAt` |
| 同上 | `hasNavPayload` / `sameContent` 纳入灯态与初值；日志补 `light=状态/初值`；旧注释纠正 60073 语义 |
| `widget/ClockWidget.java` | 右上角圈改读 `NavCardStore.lightStatus()` + `countdownSeconds()`；补黄灯 ring/glow/disc 三 Paint（构造期定型）；`counting` 时末尾 `postInvalidateDelayed(250L)`；无读秒 / 过期仍回落 m83 中性细环 + 限速数字 |
| `app/build.gradle` | versionCode 77→78、versionName `0.4.0-m83`→`0.4.0-m84` |

不变：m79 int 编号解析与活跃护栏、m82 官方轮廓箭头与昼夜 Paint、m76 `headCy` 中心线 / `colL`-`colR` 列基准、m83「无读秒不伪装红绿灯」、onDraw 零分配、无数据显示空态、单 dex / 零依赖。

### 4. 验证

| 判据 | 结果 |
|---|---|
| 同机 A/B | `adb install -r -d` 降级 m83：`t=0` / `t=+3s` 圈内均 **34**；装回 m84：**24 → 20**。`docs/m84_ab_compare.png` |
| 连续读秒 | 6 帧绿圈 **15→13→12→10→9→7**（约 1s/帧，`screencap` 延迟会跳过个别值），`docs/m84_countdown_seq.png` |
| 四态 | 红 30 / 黄 18 / 绿 12 / 无读秒中性灰白细环 + 限速 60；`docs/m84_light_states.png`（黄 18 与中性 60 为连发注入取证，避开高德每秒覆盖） |
| 协议日志 | `type=60073 … light=1/23…1/9`，灯态与初值逐秒被正确解析 |
| 回归 | 装机自检 **109/0**（`docs/m84_selfcheck.png`）、纯 Java **14 套 397/0**（`docs/checks.json`）、crash 缓冲为空 |
| 设备状态 | 本轮未改 prefs；前台 `HomeActivity`、`animator_duration_scale=1`、最终 `versionName=0.4.0-m84` |

### 5. 交付与边界

`dist/legacy-home-m84-release.apk` —— 454471 B，SHA256 前 20 位 `4b870639d677d3f0723a`，单 dex、V1+V2（apksigner 实测），versionCode 77→78 / `0.4.0-m83`→`0.4.0-m84`；m75～m83 包未覆盖，未提交 git（HEAD 仍 e6f76ce）。

边界：本机高德每秒下发递减值，实测主路径是「逐条解析广播」；本地基准 + 250ms 自刷新用于广播间隔拉长 / 短暂丢包时续跳，未单独隔离「完全无新广播」场景做像素取证（口径与参考包 Wb 静态一致）。黄灯 / 无读秒态为注入取证，真车 60073 只观测到 1 红 / 4 绿。参考包仅静态反查未安装；仅 MuMu 模拟器验证，真车未测。
"""


def rw(rel, mode, block):
    p = os.path.join(ROOT, rel)
    raw = open(p, 'rb').read()
    bom = raw.startswith(b'\xef\xbb\xbf')
    body = raw[3:] if bom else raw
    text = body.decode('utf-8').replace('\r\n', '\n')
    if mode == 'top':
        text = block + text
    else:
        if not text.endswith('\n'):
            text += '\n'
        text = text + '\n' + block
        if not text.endswith('\n'):
            text += '\n'
    out = text.replace('\n', '\r\n').encode('utf-8')
    if bom:
        out = b'\xef\xbb\xbf' + out
    open(p, 'wb').write(out)
    print(rel, 'bom=', bom, 'crlf=', b'\r\n' in out,
          'bareLF=', out.count(b'\n') - out.count(b'\r\n'), 'bytes=', len(out))


rw('CHANGELOG.md', 'top', CHANGELOG)
rw('README.md', 'append', README)
rw('docs/DEV-SUMMARY.md', 'append', DEV)
print('m84 docs done')
