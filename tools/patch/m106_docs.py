# -*- coding: utf-8 -*-
"""
m106 文档三件套。严格「原文 + 新增」，不做覆盖式写入（m102 覆盖事故红线）。
CHANGELOG 头条前置且无 BOM；README / DEV-SUMMARY 尾部追加且带 BOM；全 CRLF。
"""
import io

P = r"C:/Users/AOMMASTER/Downloads/哈佛h6远峰车机/legacy_home"

CHANGELOG = '''## 2026-11-15（红绿灯读秒相位补偿与 2s 主动重取 · m106 发布）

- 需求原话：「导航卡片红绿灯计时实际存在延迟，需要补充，和2s重新获取一次」。用户截图：状态栏 17:47，桌面导航卡红圈 `16`、左下高德红绿灯浮窗 `15` /「下轮 29」。两项口径当场澄清：①「需要补充」= **只补读秒滞后、不新增「下轮」显示**；②「2s 重新获取一次」= **主动向高德请求重发**，不是本地侧定时校准。
- 取证链：高德 `60073` 严格 1Hz 推送（`17:52:17.006→51`、`18.007→50`、`19.009→49`），慢的不是广播频率。先按「补 1 秒」装机做 8 帧连拍，桌面 `19/19/18/18/17/17/16/16` 对高德浮窗 `18/18/17/17/16/16/15/15` **仍恒差 1**；同帧日志 `light=1/20 cd=19` 证明广播值 20、桌面 19、浮窗 18 —— 真实链路滞后 **2 秒**，补 1 秒只走完一半。故用户选的「只补滞后」是范围口径（不新增显示项），补偿量由实测定为 2s。
- RECV 协议逐条实测：`12404` → 高德立刻回 `10001`；`10061` → 回 `10019`；`10062` / `13030` / `60073` / `60021` / `10001` / `13012` 都不额外触发 `60073`。**没有发现能让高德重发 `60073` 红绿灯分片的 RECV 命令**（60073 是新版扩展，由高德自己 1Hz 推送），如实记录，不编造命令号。
- 改法一（新 `data/NavLightPolicy.java`，纯 Java 不依赖 Android，离线检查 / 装机自检 / 绘制三方共用）：`LAG_MS=2000` 把「收到广播」当作「拿到 2 秒前的权威值」，所有读秒先 `effectiveElapsed = elapsed + 2000` 再按秒取整（广播 20 到桌面即显示 18，与浮窗同拍）；沿用 m100 的 `GRACE_MS=1500` 读完回落、`REFRESH_MS=2000` 重取周期；`countdownAt / nextTickAt / refreshDue` 全为纯函数，**废止 m100 的 900ms 权威窗口**。`NavCardStore` 的 `countdownSeconds / countdownAt / nextTickMs / nextTickAt` 四个入口全部委托策略类，`NavCard` 日志加 `cd=`。
- 改法二（新 `compat/AmapNavRefresh.java`）：复用 m75 昼夜同步的 `AUTONAVI_STANDARD_BROADCAST_RECV` 通道，按包投递 `KEY_TYPE=12404` + `EXTRA_REQUEST_AUTO_STATE=1` + `SOURCE_APP` + `FLAG_INCLUDE_STOPPED_PACKAGES` 到 `com.autonavi.amapauto` / `com.autonavi.amapautolite`，用于唤醒/保活导航状态推送链路。`NavCardStore.LIGHT_REFRESH` 每 2s 触发一次请求并 `notifyUi()` 强制本地校准；`register/unregister` 保存与清理 `sApp`、移除回调，读秒结束自动停发，不在无读秒时空转。红绿灯权威读数始终只来自 `60073`，不外推、不伪造。
- 验证：离线 **15 套 423/0**（新增 `NavLightPolicyCheck` 14 项）、装机自检 **113/0**（把 m100 那组换成 5 项：2s 相位、全时间线单调不跳变、读完 +1.5s 回落、整秒边界重绘、2s 周期与命令号）、crash 缓冲为空。实机 `leghome.AmapNavRefresh` 抓到 `18:17:21.205 / 23.206 / 25.221 / 27.225` 约 2s 一次；`leghome.NavCard` `light=1/40 cd=38` → `1/33 cd=31` 逐秒对齐。
- 最终 8 帧复测：桌面 `35/34/34/33/33/33/32/32` 对高德浮窗 `34/34/33/33/32/32/32/31` —— 从「恒定慢一拍」收敛为「3 帧同拍、5 帧秒边界瞬时差 1」。数值中心已对齐，剩余是双方跳秒边界的相位差，属协议侧固有边界：不改 60073 频率、不伪造读秒就无法再锁死瞬时相位，如实记录不粉饰。
- 交付 `dist/legacy-home-m106-release.apk` 495011 B / `eb4f9e19985de87e6433` / code 98 / `0.4.0-m105`→`0.4.0-m106`；首版 1s 补偿候选 495023 B / `171479c447122e86f0f0` 未交付。补丁 `tools/patch/m106_apply.py`（15 处幂等）、`m106_lag2.py`（1s→2s 二调，10 处幂等）、`m106_docs.py`；`tools/checks/run.sh` 加挂第 15 套。历史包哈希未变。证据在工作区 `WorkBuddy/2026-11-11-08-22-42/shots/m106_seq/`：`grid2_1_4.png` / `grid2_5_8.png`、`navlog3.txt`、`refreshlog.txt`。
'''

README = '''### 4.192 m106（2026-11-15，红绿灯读秒相位补偿与 2s 主动重取）

**现象**：用户截图里状态栏 17:47，桌面导航卡红圈 `16`，左下高德红绿灯浮窗 `15` /「下轮 29」，桌面读数比高德慢一拍。原话「导航卡片红绿灯计时实际存在延迟，需要补充，和2s重新获取一次」。两项口径当场确认：**只补读秒滞后、不新增「下轮」显示**；2s 重取采用**主动向高德请求重发**，不是本地侧定时校准。

**根因不是广播慢，是相位差**。高德 `60073` 严格 1Hz 推送（`17:52:17.006→51`、`18.007→50`、`19.009→49`），但广播里的数值比高德自己的浮窗早生成。先按「补 1 秒」装机做 8 帧连拍：桌面 `19/19/18/18/17/17/16/16`、高德浮窗 `18/18/17/17/16/16/15/15`，仍恒差 1；同帧日志 `light=1/20 cd=19` 坐实「广播 20 / 桌面 19 / 浮窗 18」——链路实为**滞后 2 秒**，补 1 秒只走完一半。所以最终补偿量是 2s；用户选的「只补滞后」是范围口径（不新增显示项），不是把补偿量钉死在 1s。

**统一口径**（新 `data/NavLightPolicy.java`，纯 Java、不依赖 Android，离线检查 / 装机自检 / 绘制三方共用）：

| 常量 / 函数 | 值 | 语义 |
|---|---|---|
| `LAG_MS` | **2000ms** | 相位补偿：`effectiveElapsed = elapsed + 2000` 再按秒取整；广播 20 到桌面即显示 18 |
| `GRACE_MS` | 1500ms | 沿用 m100：读完 0 后 1.5s 回落中性环 |
| `REFRESH_MS` | 2000ms | 每 2s 主动重取一次 |
| `QUERY_TYPE` / `QUERY_STATE` | 12404 / 1 | RECV 查询地图状态，取导航状态 |
| `countdownAt / nextTickAt / refreshDue` | 纯函数 | 剩余读秒 / 整秒边界等待 / 重取到期判定（提前唤醒不许超频） |

`NavCardStore` 的 `countdownSeconds / countdownAt / nextTickMs / nextTickAt` 四个入口全部委托策略类，**m100 的 900ms 权威窗口废止**；`ClockWidget` 的重绘节拍（`nextLightFrameMs` clamp 16–250ms）与 m86 灯态 400ms 交叉淡化一字未动，日志加 `cd=` 便于实机读出补偿后的数字。

**2s 主动重取**（新 `compat/AmapNavRefresh.java`）：复用 m75 昼夜同步的 `AUTONAVI_STANDARD_BROADCAST_RECV` 通道，按包投递到 `com.autonavi.amapauto` / `com.autonavi.amapautolite`，带 `KEY_TYPE=12404`、`EXTRA_REQUEST_AUTO_STATE=1`、`SOURCE_APP`、`FLAG_INCLUDE_STOPPED_PACKAGES`。`NavCardStore.LIGHT_REFRESH` 每 2s 发一次并 `notifyUi()` 强制本地校准；`register/unregister` 成对清理 `sApp` 与回调，读秒结束自动停发。

**协议边界（如实记录）**：逐条实测 `12404→回 10001`、`10061→回 10019`，`10062 / 13030 / 60073 / 60021 / 10001 / 13012` 均不额外触发 `60073`。**没有发现能让高德重发 60073 的 RECV 命令** —— 该分片是新版扩展、由高德自己 1Hz 推送。所以 2s 请求的定位是唤醒/保活导航状态链路 + 本地强制校准，红绿灯权威读数仍只认 `60073`，绝不外推或编造数字。

**验证**：离线 **15 套 423/0**（新增 `NavLightPolicyCheck` 14 项）、装机自检 **113/0**（m100 那组换成 5 项：2s 相位、全时间线单调不跳变、读完 +1.5s 回落、整秒边界重绘、2s 周期与命令号）、crash 缓冲为空。实机请求日志 `18:17:21.205 / 23.206 / 25.221 / 27.225` 约 2s 一次；`NavCard` 日志 `light=1/40 cd=38` → `1/33 cd=31` 逐秒对齐。最终 8 帧拼图：桌面 `35/34/34/33/33/33/32/32` 对高德 `34/34/33/33/32/32/32/31`，从「恒定慢一拍」收敛为「3 帧同拍、5 帧秒边界瞬时差 1」；剩余是双方跳秒边界的相位差，不改广播频率、不伪造读秒就无法再锁死瞬时相位。

**交付**：`dist/legacy-home-m106-release.apk` 495011 B / `eb4f9e19985de87e6433` / code 98 / `0.4.0-m106`，单 dex + V1/V2；m105 及更早包哈希未变。补丁 `tools/patch/m106_apply.py`、`m106_lag2.py`、`m106_docs.py` 均可幂等复跑。证据 `shots/m106_seq/grid2_1_4.png`、`grid2_5_8.png`、`navlog3.txt`、`refreshlog.txt`（工作区，截图按红线不入库）。
'''

DEV = '''

## 3ej55 m106（2026-11-15，红绿灯读秒相位补偿与 2s 主动重取）

### 1. 需求、截图与两项澄清

用户：「导航卡片红绿灯计时实际存在延迟，需要补充，和2s重新获取一次」，附截图。截图放大（`shots/m106_user_shot_crop.png`）读到：状态栏 `17:47`，桌面导航卡红圈 `16`，左下高德浮窗大数字 `15`、「下轮 29」、绿色箭头与红色直行箭头。

`AskUserQuestion` 两项定向澄清：①「需要补充」→ **只补 1 秒滞后（推荐）**，即不新增「下轮」显示、只修读秒延迟；②「2s 重新获取一次」→ **主动向高德请求重发**，而不是本地侧 2s 强制校准或只修相位。注意①定的是**范围**（不新增显示项），补偿量本身由后续实测决定 —— 这是本轮最终从 1s 改到 2s 的合法性来源。

### 2. 取证：链路滞后 2 秒，不是广播慢

- `logcat leghome.NavCard`：高德 `60073` 严格 1Hz，`17:52:17.006 light=1/51`、`18.007 /50`、`19.009 /49`，广播频率与递减节奏都正常。
- 首版按 `LAG_MS=1000` 装机，8 帧同屏连拍（每帧同时裁出桌面红圈与高德浮窗）：桌面 `19/19/18/18/17/17/16/16`，高德 `18/18/17/17/16/16/15/15`，**仍恒定差 1**。
- 同帧日志 `type=60073 ... light=1/20 cd=19`：广播值 20、桌面显示 19、浮窗 18。三者关系坐实「广播数值比浮窗早 2 拍」，补 1s 只走完一半。
- 最终版 8 帧：`35/34/34/33/33/33/32/32` 对 `34/34/33/33/32/32/32/31`，3 帧完全同拍、5 帧在跳秒边界瞬时差 1；数值中心已对齐。

### 3. RECV 协议探测与边界

按包向 `com.autonavi.amapauto` 发 `AUTONAVI_STANDARD_BROADCAST_RECV` 逐条试探，看是否额外回 `60073`：

| KEY_TYPE | 实测响应 |
|---|---|
| `12404`（2.5.1 请求查询地图状态） | 立刻回 `10001` 引导信息透出 |
| `10061`（请求最后一次地图状态） | 回 `10019` 地图状态 |
| `10062` / `13030` / `60073` / `60021` / `10001` / `13012` | 均无额外 `60073` |

**结论**：没有发现能让高德重发 `60073` 红绿灯分片的 RECV 命令。60073 是新版扩展，由高德自己 1Hz 推送。因此「2s 重新获取一次」落地为 `12404` 主动查询（唤醒/保活导航状态链路）+ `NavCardStore` 每 2s 的本地强制校准；权威读数仍只来自 `60073`，高德不响应时不外推、不编造数字。取证前照例 `am force-stop com.autonavi.amapauto` 并用 `dumpsys window windows` 确认浮窗不遮挡。

### 4. 实现

- 新 `data/NavLightPolicy.java`：纯 Java、不依赖 Android。`LAG_MS=2000`、`GRACE_MS=1500`、`REFRESH_MS=2000`、`QUERY_TYPE=12404`、`QUERY_STATE=1`；`effectiveElapsed(ms)` 负输入归零后恒加 2s；`countdownAt` 先补偿再按秒取整（`status<=0 || sec<0` 或补偿后超过 `sec*1000+GRACE` 返回 -1）；`nextTickAt` 返回 `1000-(e%1000)` 对齐整秒；`refreshDue(since)` 防定时器提前唤醒超频。
- `data/NavCardStore.java`：`LIGHT_LAG_MS / LIGHT_REFRESH_MS / LIGHT_GRACE_MS` 三个常量改取策略类；`countdownSeconds / countdownAt / nextTickMs / nextTickAt` 四个静态入口全部委托；m100 的 900ms 权威窗口口径废止。新增 `sApp`（`register` 存 applicationContext，`unregister` 清空）、`sRefreshScheduled` / `sLastRefreshAt`、`LIGHT_REFRESH` Runnable 与 `ensureRefresh()`：仅在 `countdownAt(...) >= 0` 的读秒期内每 2s 发一次请求 + `notifyUi()`，读秒结束自动摘回调；`apply()` 收到 `lightPayload && lightSec>=0` 时启动。`NavCard` 日志加 `cd=`。m100 的 `LIGHT_MAX_SAME=3` 同值续命、`wasExpired` 强制 notify 等合并逻辑不动。
- 新 `compat/AmapNavRefresh.java`：与 m75 `AmapDayNight` 同口径按包投递 RECV，`installed()` 先判包在不在、`request()` 对 `amapauto` / `amapautolite` 分别发 `12404 + EXTRA_REQUEST_AUTO_STATE=1 + SOURCE_APP + FLAG_INCLUDE_STOPPED_PACKAGES`；逐包 try/catch，失败只记 `Log.w` 不影响另一个包。
- `widget/ClockWidget.java`：只补注释，绘制仍 `lightStatus()` + `countdownSeconds()`，`counting` 时 `postInvalidateDelayed(nextLightFrameMs())`；重绘节拍与 m86 灯态渐变一字未动。
- 检查：`SelfCheckActivity.checkNavLightSync()` 整组换成 5 项（2s 相位「广播 20 → 0/900/1000ms 得 18/18/17」、全时间线 250ms 采样单调不跳变、29.5s→0 / 29.501s→-1、整秒边界等待、周期与命令号）；新增 `tools/checks/NavLightPolicyCheck.java` 14 项并挂进 `tools/checks/run.sh` 第 15 套。`app/build.gradle` code 97→98、`0.4.0-m105`→`0.4.0-m106`。
- **不动**：零依赖 / 单 dex / minSdk23 / 全 Canvas 自绘 / onDraw 零分配、m100 的 1.5s 宽限与 3 次同值续命、m101 布局接续、m102–m105 翻页全部口径。

### 5. 验证、边界与交付

- 离线 **15 套 423/0**（`navlightpolicy` 14/0）；装机自检 **113/0**；`logcat -b crash` 空。
- 实机 `leghome.AmapNavRefresh`：`18:17:21.205 / 23.206 / 25.221 / 27.225`，约 2s 一次；`leghome.NavCard`：`light=1/40 cd=38` → `1/39 cd=37` → … → `1/33 cd=31`，逐秒对齐。设备装机 `versionCode=98 / 0.4.0-m106`。
- **取证边界（如实记录）**：最终 8 帧仍有 5 帧在跳秒边界瞬时差 1，是「高德浮窗跳秒时刻」与「广播到达 + 本地整秒重绘」两条相位的固有错位。`screencap` 单帧约 591ms，无法把瞬时相位差与真实滞后分开；在不改 60073 频率、不伪造读秒的前提下无法再锁死瞬时相位，因此只声称「数值中心同拍」，不声称「逐帧完全一致」。
- 首版 1s 补偿候选 `495023 B / 171479c447122e86f0f0` 只用于取证、未交付；二调脚本 `tools/patch/m106_lag2.py` 把 `LAG_MS` 改 2000L、同步改注释 / 离线断言 / 装机断言后重建。
- 交付 `dist/legacy-home-m106-release.apk` **495011 B** / SHA256 前 20 位 `eb4f9e19985de87e6433`（完整 `eb4f9e19985de87e6433103b19c9c0d73b6d929cd20451b1efef784cf35cd858`）/ code 98 / `0.4.0-m106`，单 dex + V1/V2；构建产物与 dist 包字节一致；m105 及更早包哈希复核未变。文档：CHANGELOG 头条、本节 README §4.192（共 **180** 个 §4 小节）、DEV 3ej55；下一节 §4.193 / 3ej56。补丁 `m106_apply.py`（15 处幂等复跑 0 applied）、`m106_lag2.py`（10 处幂等）、`m106_docs.py`。证据在工作区 `shots/m106_seq/`（`grid2_1_4.png` / `grid2_5_8.png` / `navlog3.txt` / `refreshlog.txt`），截图按红线不入库。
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
      '红绿灯读秒相位补偿与 2s 主动重取 · m106 发布')
write(P + '/README.md', README, 'append', True, '### 4.192 m106')
write(P + '/docs/DEV-SUMMARY.md', DEV, 'append', True, '## 3ej55 m106')
