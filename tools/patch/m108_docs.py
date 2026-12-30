# -*- coding: utf-8 -*-
"""
m108 文档三件套。严格「原文 + 新增」，不做覆盖式写入（m102 覆盖事故红线）。
CHANGELOG 头条前置且无 BOM；README / DEV-SUMMARY 尾部追加且带 BOM；全 CRLF。
marker 必须与写入标题逐字一致（m107 曾因差两字复跑重复插入头条）。
"""
import io

P = r"C:/Users/AOMMASTER/Downloads/哈佛h6远峰车机/legacy_home"

CHANGELOG = '''## 2026-11-15（导航卡黄灯保底不丢失 · m108 发布）

- 需求原话：「导航卡片增加黄灯，避免丢失」。先不改码，在 `0.4.0-m107` 上做受控注入取证：MuMu 1280x720、`HomeActivity` 前台、先 `am force-stop com.autonavi.amapauto`（高德 1Hz 的 60073 会盖掉注入值）、每个场景先灌一条 10001 让导航卡 active，再逐条注入 `KEY_TYPE=60073` 的不同形态，同帧抓 `logcat leghome.NavCard` + `screencap`。**取证前必须确认前台是 HomeActivity**：本轮第一次停在负一屏 `GardenActivity`，日志明明切了 `leghome.ClockScene: nav`，画面却还是表盘时钟，白跑一轮。
- 三条吞黄灯路径全部复现（m107 实测）：

| 场景 | m107 日志 | m107 画面 |
|---|---|---|
| 黄 3s 带读秒 | `light=2/3 cd=1` | 黄盘只显示 **1**（m106 的 2s 相位补偿削掉大半） |
| 黄灯不带读秒 | `light=2/-1 cd=-1` | **中性细环 + 限速 60**，黄灯丢失 |
| 黄灯 + 明确无读秒 `-1` | `light=0/-1 cd=-1` | **灯态被清 0**，黄灯丢失 |
| 黄 4s 后 3.6s | `light=2/4 cd=2` | 已回落中性环，整段黄灯只活约 2s |

  另有第四条代码路径：灯态切换时若本条广播不带自己的读秒，`lightSec` 会沿用上一盏灯的初值（绿 30 → 黄会显示 28 这种假数字），装机后用 g 序列验证修复后不再出现。
- 根因：① `NavCardStore.apply()` 的「明确无读秒」分支按 m84 口径把 `lightStatus` 一并清 0；② `ClockWidget` 用 `counting = light > 0 && cd >= 0` 决定画不画彩盘，黄灯没有读秒就只能回落中性限速环；③ m106 的 2s 相位补偿对 3s 黄灯是「先扣 2 秒」，读完 0 再 1.5s 宽限即过期。**绘制侧 m84 的三色盘本来就支持黄灯，丢的全在「数据层清灯态 / 绘制层只认读秒」这两处。**
- 改法一（`data/NavLightPolicy.java`，纯 Java）：新增 `LIGHT_RED=1 / LIGHT_YELLOW=2 / LIGHT_GREEN=3`、`YELLOW_HOLD_MS=3000L`，以及 `isYellow / yellowHoldRemaining / lightVisible / visibleStatus / statusOnNoCountdown / dropStaleCountdown` 六个纯函数。`lightVisible` 的红/绿沿用原口径（读秒有效才画），黄灯额外吃 3s 保底窗口；`statusOnNoCountdown` 明确「无读秒时只留黄灯态，红/绿/无灯清 0」；`dropStaleCountdown` 挡住换灯沿用旧初值。**m106 的 `LAG_MS / GRACE_MS / REFRESH_MS / QUERY_TYPE` 一字未动，保底只管「灯态在不在」，不管「数字是几」。**
- 改法二（`data/NavCardStore.java`）：「明确无读秒」分支改为只清 `lightSec`、`lightStatus` 走 `statusOnNoCountdown(...)`；新增 `else if (dropStaleCountdown(...))` 在换灯且无新读秒时丢掉旧基准；新增 `visibleLightStatus()` / `visibleLightAt()` / `lightHoldMs()` 供绘制侧与自检共用。`sameContent` / `notifyUi` / `LIGHT_MAX_SAME=3` 续命口径不动，高德持续同值心跳仍会刷新 `lightAt`，保底不会无限挂着。
- 改法三（`widget/ClockWidget.java`）：`light` 改读 `visibleLightStatus()`，`hasLight` 决定画不画彩盘、`hasCd` 决定画不画数字；**没有权威读秒时圈内留空，绝不把限速 60 塞进黄盘冒充倒计时**（红线：无真实数据不造假值）。`visual` 渐变状态机继续用 0/1/2/3；`nextLightFrameMs()` 在 `nextTickMs()<0` 时改排「黄灯保底剩余」那一帧到期回落，不做 16ms 空转轮询。`app/build.gradle`：code 99→100、`0.4.0-m107`→`0.4.0-m108`。
- 验证：离线 **15 套 451/0**（`navlightpolicy` 14→23，新增 9 项：常量与保底窗口、无读秒留灯态、换灯丢旧基准、保底窗口边界、读秒耗尽续命、红绿不保底、保底剩余单调、不改 2s 相位补偿）；装机自检 **125/0**（+6 项）；`logcat -b crash` 空；APK 仅 `classes.dex` + `META-INF/CERT.SF/RSA`（V1+V2）。
- 实机七场景 A/B（`shots/m108/m108_evidence.png`，2×4 圈放大拼图）：A 红 12→红盘 10（回归正常）；B 黄 3→黄盘 1；C 黄无读秒→**黄盘留空**（m107 是中性环 60）；D 黄 + `-1`→**黄盘留空**（m107 是 `light=0`）；E 黄 4s @2.4s→黄盘保底；F 黄 4s @3.6s→中性环 60（3s 保底到期正确回落）；G 绿 30→黄无读秒→黄盘留空、无 28。七张原图与逐场景 `.log` 同在工作区，截图按红线不入库。
- 取证边界：真车 60073 至今只观测到 1 红 / 4 绿（m84 已记录），**黄灯全部为受控注入取证，真车黄灯形态待实车验收**；3s 是从最近一条黄灯广播起算的**显示窗口**，不延长高德权威读秒、不外推不编数字；仅 MuMu 验证。取证后偏好未改（`prefs_orig.xml` 仅只读比对）、前台回 `HomeActivity`、高德已重新拉起、crash 缓冲为空。
- 交付 `dist/legacy-home-m108-release.apk` 501474 B / `6847d0ee83086aee1ee2` / code 100 / `0.4.0-m108`，单 dex + V1/V2；m107 及更早包哈希未变。文档脚本 `tools/patch/m108_apply.py`、`m108_docs.py`（均幂等）。
'''

README = '''### 4.194 m108（2026-11-15，导航卡黄灯保底不丢失）

**需求**：「导航卡片增加黄灯，避免丢失」。m84 起绘制侧就有黄灯三色盘（`NAV_C_YELLOW=0xFFF6C02B`），但真机上黄灯几乎看不到 —— 先在 `0.4.0-m107` 做受控注入取证，四条丢失路径全部复现。

**取证**（MuMu 1280x720 / `HomeActivity` 前台 / 先 `am force-stop com.autonavi.amapauto`；先灌 10001 让导航卡 active，再逐条注入 `KEY_TYPE=60073`）：

| 场景 | m107 日志 | m107 画面 |
|---|---|---|
| 黄 3s 带读秒 | `light=2/3 cd=1` | 黄盘只剩 1 秒 |
| 黄灯不带读秒 | `light=2/-1 cd=-1` | 中性细环 + 限速 60 |
| 黄灯 + 明确 `-1` | `light=0/-1 cd=-1` | 灯态被清 0 |
| 黄 4s 后 3.6s | `light=2/4 cd=2` | 已回落中性环 |

根因三条：① `apply()` 的「明确无读秒」把 `lightStatus` 一并清 0；② `ClockWidget` 的 `counting = light > 0 && cd >= 0` 让无读秒黄灯回落中性限速环；③ m106 的 2s 相位补偿对 3s 黄灯先扣 2 秒。另有「换灯沿用上一盏灯初值」会造出假数字。

**口径**（`data/NavLightPolicy.java`，纯 Java）：

| 常量 / 函数 | 值 / 语义 |
|---|---|
| `LIGHT_RED / LIGHT_YELLOW / LIGHT_GREEN` | 1 / 2 / 3 |
| `YELLOW_HOLD_MS` | 3000ms，从最近一条黄灯广播起算的**显示保底窗口** |
| `lightVisible(status, sec, elapsed)` | 红/绿沿用「读秒有效才画」；黄灯额外吃保底，无读秒/读秒读完仍画黄盘 |
| `statusOnNoCountdown(status)` | 明确无读秒时**只留黄灯态**，红/绿/无灯清 0 |
| `dropStaleCountdown(status, old, hasNew)` | 换灯且本条无新读秒时丢掉旧初值，杜绝「绿 30 → 黄显示 28」 |

**不动 m106**：`LAG_MS=2000 / GRACE_MS=1500 / REFRESH_MS=2000 / QUERY_TYPE=12404` 一字未改。保底只管「灯态在不在」，权威读秒该怎么算还怎么算；`LIGHT_MAX_SAME=3` 续命与 `notifyUi` 口径也不动。

**改法**：`NavCardStore` 明确无读秒只清 `lightSec`、换灯无新读秒丢旧基准，新增 `visibleLightStatus() / visibleLightAt() / lightHoldMs()`；`ClockWidget` 用 `hasLight` 决定画不画彩盘、`hasCd` 决定画不画数字，**无权威读秒时圈内留空，不拿限速数字冒充黄灯倒计时**；`nextLightFrameMs()` 在 `nextTickMs()<0` 时改排保底剩余那一帧到期回落，不做 16ms 空转轮询。渐变状态机、三色盘配色、m83 中性限速环、m87 场景切换全部沿用。

**验证**：离线 **15 套 451/0**（黄灯 +9）、装机自检 **125/0**（+6）、crash 空。实机七场景 A/B：红 12→红盘 10；黄 3→黄盘 1；黄无读秒 / 黄 `-1` / 黄 4s@2.4s / 绿 30→黄 均**黄盘留空**（改前是中性环 60 或假数字）；黄 4s@3.6s 正确回落中性环 60。证据 `shots/m108/m108_evidence.png`（工作区，不入库）。

**取证边界**：真车 60073 至今只观测到 1 红 / 4 绿，黄灯均为注入取证，真车黄灯形态待实车验收；保底是显示窗口、不外推不编数字；仅 MuMu 验证。

**交付**：`dist/legacy-home-m108-release.apk` 501474 B / `6847d0ee83086aee1ee2` / code 100 / `0.4.0-m108`，单 dex + V1/V2；m107 及更早包哈希未变。
'''

DEV = '''

## 3ej57 m108（2026-11-15，导航卡黄灯保底不丢失）

### 1. 需求与取证口径

用户：「导航卡片增加黄灯，避免丢失」。先做只读探查：`widget/ClockWidget.java` 自 m84 起就有 `pNavDiscYellow / pNavCoreYellow`（`NAV_C_YELLOW=0xFFF6C02B`、`NAV_CORE_YELLOW=0xFF8A6410`），m86 的 `navBaseColor/navCoreColor` 也认 `state==2`，m88 甚至留过 `m88_card_yellow.png` 注入图 —— **绘制侧从来不缺黄灯，缺的是「让它出现在真机链路上」**。

取证环境：`0.4.0-m107` / MuMu 1280x720 / `HomeActivity` 前台 / `am force-stop com.autonavi.amapauto`（高德 1Hz 的 60073 会盖掉注入值）。每个场景先灌一条 10001（`SEG_REMAIN_DIS_AUTO / NEXT_ROAD_NAME / CUR_SPEED / LIMITED_SPEED / routeRemainTrafficLightNum` 等）让 `NavCardStore.active()` 成立，再注入目标 60073，同帧抓 `logcat -s leghome.NavCard:I` 与 `exec-out screencap -p`。

**踩坑（本轮新增）**：第一次取证停在负一屏 `GardenActivity`，`leghome.ClockScene: nav at=...` 明明切了场景，截图却还是大表盘时钟 —— 导航卡挂在 `HomeActivity` 的 `ClockWidget`，必须先 `am start -n cn.wayecai.leghome/.HomeActivity` 并用 `dumpsys activity activities` 确认 `topResumedActivity`。另：adb daemon 每次沙箱命令重启后 `emulator-5554` 会先 `offline`，还会冒出 `127.0.0.1:16384 / :5555` 幽灵端点；取证脚本改为**按「装了 `cn.wayecai.leghome` 包」挑真实设备** + `adb shell true` 预热重试。

### 2. 四条丢失路径（m107 实测 / 代码路径）

| # | 场景 | m107 日志 | m107 画面 | 根因 |
|---|---|---|---|---|
| ① | 黄 3s 带读秒 | `light=2/3 cd=1` | 黄盘只显示 1 | m106 `LAG_MS=2000` 先扣 2 秒，3s 黄灯只剩 1s |
| ② | 黄灯不带读秒 | `light=2/-1 cd=-1` | 中性细环 + 限速 60 | `ClockWidget` 的 `counting = light > 0 && cd >= 0` 不成立 |
| ③ | 黄灯 + 明确 `-1` | `light=0/-1 cd=-1` | 中性细环 + 60 | `apply()` 的 `else if (hasRed || hasGreen)` 把 `lightStatus` 一并清 0 |
| ④ | 换灯不带新读秒 | 代码路径 | 会沿用上一盏灯初值 | `lightSec` 初值来自 `old.lightSec`，绿 30 → 黄会显示 28 这种假数字 |

另有「黄 4s 后 3.6s」：`countdownAt(2,4,3600)` 已返回 -1，画面回落中性环，整段黄灯只活约 2 秒 —— 与 ① 叠加后用户基本看不到黄灯。

### 3. 实现

- **纯策略** `data/NavLightPolicy.java`：新增 `LIGHT_RED=1 / LIGHT_YELLOW=2 / LIGHT_GREEN=3`、`YELLOW_HOLD_MS=3000L`，六个纯函数 `isYellow / yellowHoldRemaining / lightVisible / visibleStatus / statusOnNoCountdown / dropStaleCountdown`。`lightVisible` 先按原口径判 `countdownAt >= 0`，否则仅黄灯且 `yellowHoldRemaining > 0` 时续命；`visibleStatus` 不可见归 0，与渐变状态机共用口径。`statusOnNoCountdown` 只留黄灯，红/绿/无灯清 0（m84 口径不扩权）。**m106 的 `LAG_MS / GRACE_MS / REFRESH_MS / QUERY_TYPE / QUERY_STATE` 与 `effectiveElapsed / countdownAt / nextTickAt / refreshDue` 一行未改** —— 保底只管灯态显隐，权威读秒该怎么算还怎么算。
- **数据层** `data/NavCardStore.java`：明确无读秒分支改为 `lightSec = -1; lightStatus = NavLightPolicy.statusOnNoCountdown(lightStatus)`；新增 `else if (dropStaleCountdown(lightStatus, old.lightStatus, false)) lightSec = -1`（该分支天然代表本条无读秒）；新增 `visibleLightStatus()`（读 `sState` + `elapsedRealtime - lightAt`）、`visibleLightAt(...)` 纯函数委托、`lightHoldMs()`（仅黄灯返回保底剩余）。`sameContent / notifyUi / LIGHT_MAX_SAME=3 / LIGHT_REFRESH / ensureRefresh` 全部不动：高德 1Hz 同值心跳仍刷新 `lightAt`，保底不会无限挂着；广播停止后由绘制侧排帧到期回落。
- **绘制层** `widget/ClockWidget.java`：`light` 改读 `visibleLightStatus()`；拆出 `hasLight`（画不画彩盘）与 `hasCd`（画不画数字），`num = hasLight ? (hasCd ? cd : -1) : limit`。**无权威读秒时圈内留空，绝不把限速 60 塞进黄盘冒充倒计时**（红线：无真实数据一律空态，不造假值）。`visual = hasLight ? light : 0` 继续驱动 m86 的 240ms 渐变；排帧从 `counting` 改 `hasLight`，`nextLightFrameMs()` 在 `nextTickMs() < 0` 时返回 `max(16, lightHoldMs())`，一次排到保底结束那帧，不做 16ms 空转轮询。三色盘 Paint、m83 中性限速环、m87 场景切换、onDraw 零分配全部不变。
- **断言**：`tools/checks/NavLightPolicyCheck.java` 新增 9 项（14→23）：常量与 3s 窗口、无读秒只留黄灯、换灯丢旧基准、保底窗口 0/2999/3000ms 边界、读秒耗尽 2501ms 续命、红绿不保底、保底剩余单调不回升、不改 m106 的 2s 补偿。`SelfCheckActivity.checkYellowHold()` 新增 6 项并挂进 `collectRows()`，全部走纯函数，不读全局快照、不发广播、不写偏好。
- **版本** `app/build.gradle`：code 99→100、`0.4.0-m107`→`0.4.0-m108`。
- **不动**：零依赖 / 单 dex / minSdk23 / 全 Canvas 自绘、m100 同值续命、m102–m105 翻页、m106 相位补偿与 2s 主动重取、m107 昼夜九模式与哈弗大灯。

### 4. 验证

- 离线 **15 套 451/0**（`docs/checks.json all_green=true`，`navlightpolicy 23/0`）；装机 `SelfCheckActivity` **125/0**（119→125）；`logcat -b crash` 空；设备 `versionCode=100 / 0.4.0-m108`；APK 仅 `classes.dex`，`META-INF/CERT.SF + CERT.RSA`（V1+V2）。
- `dist/legacy-home-m108-release.apk` **501474 B**，SHA256 `6847d0ee83086aee1ee22e5a080bf74f2d88da31bc5fb3c2df7c8a7ea14ea164`（前 20 位 `6847d0ee83086aee1ee2`），构建产物与 dist 字节一致，m107 及更早包哈希未变。
- 实机七场景（同机位、同注入序列，`shots/m108/m108_evidence.png` 为 2×4 圈放大拼图）：

| 场景 | m108 日志 | m108 画面 | m107 对照 |
|---|---|---|---|
| A 红 12 | `light=1/12 cd=10` | 红盘 10 | 红盘 10（回归正常） |
| B 黄 3s | `light=2/3 cd=1` | 黄盘 1 | 黄盘 1（m106 口径保留） |
| C 黄无读秒 | `light=2/-1 cd=-1` | **黄盘留空** | 中性环 + 60 |
| D 黄 + `-1` | `light=2/-1 cd=-1` | **黄盘留空** | `light=0/-1` 中性环 + 60 |
| E 黄 4s @2.4s | `light=2/4 cd=2` | **黄盘留空（保底）** | 中性环 |
| F 黄 4s @3.6s | `light=2/4 cd=2` | 中性环 + 60（到期回落） | 中性环 + 60 |
| G 绿 30 → 黄无读秒 | `light=3/30 cd=28` → `light=2/-1 cd=-1` | **黄盘留空，无 28** | 会显示上一盏绿灯的假数字 |

  D 场景的日志从 m107 的 `light=0/-1` 变为 `light=2/-1`，是「明确无读秒不再清灯态」最直接的证据；C/D/E/G 四张黄盘留空，证明**保住灯态的同时没有伪造任何读秒**。
- 设备还原：偏好全程只读比对未改（`shots/m108/prefs_orig.xml`），前台回 `HomeActivity`，高德重新拉起，crash 缓冲为空。

### 5. 边界与交付

**取证边界（如实记录）**：m84 起真车 60073 只观测到 1 红 / 4 绿，本轮黄灯全部是受控注入，**真车黄灯形态（是否带读秒、持续几秒、是否用 `-1` 表示无读秒）仍待实车验收**。3s 保底是「从最近一条黄灯广播起算的显示窗口」，不延长高德权威读秒、不外推、不编数字；红/绿不享受保底，避免把旧灯态吊住。仅 MuMu 模拟器验证。

只在红绿灯判定与导航卡右上角圈改动；`NavCardStore.active()` 的 5s 新鲜窗口、场景交叉淡化、壁纸压暗、昼夜模式全部沿用原口径。保底窗口内若高德改报红/绿，下一条权威广播立刻覆盖灯态，不会出现「黄灯卡住不放」。

交付 `dist/legacy-home-m108-release.apk` 501474 B / SHA256 前 20 位 `6847d0ee83086aee1ee2` / code 100 / `0.4.0-m108`，单 dex + V1/V2。文档：CHANGELOG 头条、本节 README §4.194（共 **182** 个 §4 小节）、DEV 3ej57；下一节 §4.195 / 3ej58。脚本 `tools/patch/m108_apply.py`（幂等复跑 0 applied）、`m108_docs.py`（幂等复跑三处 SKIP）。证据在工作区 `WorkBuddy/2026-11-11-08-22-42/shots/m108/`：`m108_evidence.png`、`a_red12.png` … `g_green30_to_yellow.png` 与同名 `.log`、`prefs_orig.xml`、`probe.py`、`RingGrid.java`，截图按红线不入库。
'''


def write(path, text, mode, expect_bom, marker):
    raw = io.open(path, 'rb').read()
    s = raw.decode('utf-8-sig').replace('\r\n', '\n')
    if marker in s:
        print('SKIP (already present):', path.split('/')[-1])
        return
    if mode == 'prepend':
        out = text.strip('\n') + '\n\n' + s.lstrip('\n')
    else:
        out = s.rstrip('\n') + '\n\n' + text.strip('\n') + '\n'
    out = out.replace('\r\n', '\n').replace('\n', '\r\n')
    data = (b'\xef\xbb\xbf' if expect_bom else b'') + out.encode('utf-8')
    io.open(path, 'wb').write(data)
    print('WROTE', path.split('/')[-1], 'lines', out.count('\n'),
          'BOM', data[:3] == b'\xef\xbb\xbf', 'bytes', len(data))


write(P + '/CHANGELOG.md', CHANGELOG, 'prepend', False,
      '导航卡黄灯保底不丢失 · m108 发布')
write(P + '/README.md', README, 'append', True, '### 4.194 m108')
write(P + '/docs/DEV-SUMMARY.md', DEV, 'append', True, '## 3ej57 m108')
