# -*- coding: utf-8 -*-
"""
m107 文档三件套。严格「原文 + 新增」，不做覆盖式写入（m102 覆盖事故红线）。
CHANGELOG 头条前置且无 BOM；README / DEV-SUMMARY 尾部追加且带 BOM；全 CRLF。
"""
import io

P = r"C:/Users/AOMMASTER/Downloads/哈佛h6远峰车机/legacy_home"

CHANGELOG = '''## 2026-11-15（昼夜组合模式与嘟嘟哈弗大灯接口 · m107 发布）

- 需求原话：「昼夜模式增加组合模式：固定时间+屏幕亮度；日出日落+屏幕亮度，固定时间+屏幕亮度；选项展开方便选择，哈弗大灯使用嘟嘟哈弗接口数据」。四项口径当场澄清：① 组合判据 = **任一满足即夜间（OR）**；② 重复出现的第三个「固定时间+屏幕亮度」是笔误，**只做两个组合**；③ 选项 = **九个模式全部直接铺在页内**、点一下即切换，不再弹 Sheet；④ 大灯数据 = **还原嘟嘟哈弗专享协议**，本桌面自己直连读取。
- 协议取证：反编译 `Downloads/参考桌面/嘟嘟桌面PRO-哈弗专享.apk`（35.6 MB，jadx 1.5.1 出 7875 个 Java 文件）。`com/dudu/autoui/manage/console/impl/havalDsxw/`（**havalDsxw = 哈弗 + 德赛西威**）绑定 `com.desay.svcarinfo/com.desay.svcarinfo.CarInfoService`，AIDL token `com.desay.libsvcarinfo.ICarInfo`：`transact 1` 注册 `ICarInfoCallBack`、`transact 5` 是 `int[] f(funcId, cmdId)` 查初值；`CmdModuleId` 把原始 funcID **254 映射成下标 21**；`i/h/h/h/h0.java` 用 `a(21, cb, []) + f(21, 1)`，回调 `onChangeEvent` 里 **cmdID=1 的 value=1 即大灯开**。另一条真实来源是 `i/h/n/d.java` 的广播 `xy.xygala.lamplet` + int extra `lamplet_state`。昼夜模型 `k/c.java` 的 ID 表：3=车辆灯光、5=系统亮度、6=固定时间、7=Luma Blend（夜间固定、白天按亮度）、8=Light Blend（夜间固定、白天按大灯）、2=日出日落 —— **模式 7 的「夜间固定 + 白天按亮度」正好等价于用户选的 OR**，作为协议侧旁证。
- 改法一（`data/DayNightPolicy.java`，纯 Java）：新增 `TIME_BRIGHTNESS=7` / `SUN_BRIGHTNESS=8` / `MODE_MAX=8`；`combinedNight(mode, primary, brightness, threshold, system)` 走 **OR**，亮度读失败（<0 或 >255）时**不参与合成、只按主来源**，不把「无数据」当夜间、也不拿 systemNight 补位；新增 `usesBrightness/usesClock` 让组合模式也能读到亮度与本地分钟；把 `moduleIndex(254)→21`、`headlightFromValue(1/0/其他)→TRUE/FALSE/null` 及全部 AIDL/广播常量收进纯类，离线断言与装机自检共用同一份口径。`desiredNight` 的两个组合分支分别复用 `timeNight` / `solarNight`。
- 改法二（新 `compat/HavalHeadlights.java`）：零依赖、不反射隐藏 API，直接 `IBinder/Parcel` 复刻上述 AIDL 契约 —— 按包检查 → `bindService` → `transact 5` 取 `[0]` 初值 → `transact 1` 注册 `LightCallback`（`onTransact(1)` 读 func/cmd/value）；同时动态注册 `xy.xygala.lamplet` 广播接收器。三态 `get()` 返回 `null`（无信号）/ `TRUE`（开）/ `FALSE`（关），`NightMode` 只在 `HEADLIGHTS` 模式消费，无信号降级跟随系统，**绝不伪造大灯状态**。服务断开即清空读数；Activity 切换时保留最近一次真实读数避免主题闪跳。
- 改法三（`data/NightMode.java` + `ui/NightSettings.java`）：`MODE_NAMES` 扩到 9 项、`mode()/setMode()` 夹取改按数组长度；`evaluate` 的亮度/分钟读取改走 `usesBrightness/usesClock`，亮度 ContentObserver 同步放宽到组合模式；`start/stop` 成对启停大灯数据源，新增 `vehicleSignalChanged()` 让 AIDL 回调/广播触发重算。设置页**去掉「昼夜模式」那一行 Sheet 弹层**，九个模式逐行铺开、选中行 `✓ ` 前缀 + 强调色、点一下即切换；「当前模式参数」单独成组，组合模式**同时**展开时间/日出日落行与亮度阈值行，大灯模式显示实时接入状态。
- 验证：离线 **15 套 442/0**（`day_night_policy` 46→65，新增 19 项：OR/读失败降级/两个组合全分支/阈值边界/CmdModuleId 映射/AIDL 事务号/广播名/三态解析）；装机自检 **119/0**（新增 6 项：OR 与读失败、九模式与谓词、desiredNight 组合分支、协议常量、大灯三态、页内九行且单选高亮）；crash 缓冲为空。实机 `leghome.HavalHeadlights` 抓到 `headlights=ON/OFF src=灯光广播 xy.xygala.lamplet=1/0`，以及 `carinfo package absent: com.desay.svcarinfo`（模拟器无车况服务，如实降级）。
- 实机 A/B 量化（整屏平均亮度，0—255）：大灯广播 `ON → 46.59（夜）` / `OFF → 179.11（日）`；`固定时间+亮度` 在全天日间时段下 `亮度20 → 46.69（夜）` / `亮度200 → 179.91（日）`；`日出日落+亮度` 在赤道正午坐标下 `20 → 46.82` / `200 → 179.08`。设置页滚动截图实证两个新组合行与副文本都在页内可见。证据在工作区 `WorkBuddy/2026-11-11-08-22-42/shots/m107/`（`m107_evidence.png`、`settings_night_scroll.png`、`headlight_*.png`、`combo_*.png`、`sun_combo_*.png`），截图按红线不入库。
- 取证边界：MuMu 上没有 `com.desay.svcarinfo`，**真车 AIDL 链路仍待实车验收**；模拟器用 `am broadcast -a xy.xygala.lamplet --ei lamplet_state 1/0` 注入同一条嘟嘟广播验证整条判定链路。`havalDsxw` 是嘟嘟针对德赛西威车机的实现，哈弗远峰车机是否暴露同名服务需真车确认；无服务/无广播时一律降级，不猜测亮灭。设备取证后偏好已还原（`night_mode=1`、亮度 150、天气城市杭州坐标）。
- 交付 `dist/legacy-home-m107-release.apk` 500452 B / `06dcecea668a92702258` / code 99 / `0.4.0-m106`→`0.4.0-m107`，单 dex + V1/V2；m106 及更早包哈希未变。文档脚本 `tools/patch/m107_docs.py`（幂等）。
'''

README = '''### 4.193 m107（2026-11-15，昼夜组合模式与嘟嘟哈弗大灯接口）

**需求**：「昼夜模式增加组合模式：固定时间+屏幕亮度；日出日落+屏幕亮度，固定时间+屏幕亮度；选项展开方便选择，哈弗大灯使用嘟嘟哈弗接口数据」。四项口径当场确认：**OR 合成**（任一满足即夜间）、**只做两个组合**（第三处是笔误）、**九个模式全部铺在页内**、**还原嘟嘟哈弗专享协议**自己读大灯。

**协议取证**（反编译 `嘟嘟桌面PRO-哈弗专享.apk`，jadx 1.5.1）：`havalDsxw` = 哈弗 + 德赛西威，`com/dudu/autoui/manage/console/impl/havalDsxw/dsxw/car/` 绑定 `com.desay.svcarinfo.CarInfoService`；AIDL `com.desay.libsvcarinfo.ICarInfo` 的 `transact 1` 注册回调、`transact 5` 是 `int[] f(funcId, cmdId)`；`CmdModuleId` 把原始 funcID **254 → 下标 21**；`i/h/h/h/h0.java` 用 `a(21, cb, []) + f(21, 1)`，`onChangeEvent` 里 **cmdID=1、value=1 = 大灯开**。另一路是广播 `xy.xygala.lamplet` + `lamplet_state`。嘟嘟昼夜模型 `k/c.java` 里 3=车辆灯光、5=亮度、6=固定时间、7=Luma Blend（夜间固定 + 白天按亮度）、8=Light Blend、2=日出日落 —— **模式 7 与用户选的 OR 完全同构**，协议侧旁证成立。

**判定口径**（`data/DayNightPolicy.java`，纯 Java）：

| 常量 / 函数 | 值 / 语义 |
|---|---|
| `TIME_BRIGHTNESS` / `SUN_BRIGHTNESS` | 7 / 8，`MODE_MAX=8` |
| `combinedNight(...)` | `primaryNight \\|\\| (brightness ≤ threshold)`；亮度读失败（<0 / >255）时**只按主来源**，不把无数据当夜间 |
| `usesBrightness` / `usesClock` | 4/7/8 需要读 `SCREEN_BRIGHTNESS`；3/7 需要算本地分钟 |
| `moduleIndex` / `headlightFromValue` | 254→21；1→TRUE / 0→FALSE / 其他→null（三态，不猜亮灭） |

`NightMode` 扩到 9 个模式、夹取按数组长度；`evaluate` 只在组合/亮度模式读亮度、只在时间/组合模式算分钟；亮度 `ContentObserver` 也放宽到组合模式；`start/stop` 成对启停大灯数据源，`vehicleSignalChanged()` 让 AIDL 回调与灯光广播触发重算。

**哈弗大灯数据**（新 `compat/HavalHeadlights.java`）：零依赖、不反射，用 `IBinder/Parcel` 直接复刻 AIDL —— 按包检查、`bindService`、`transact 5` 取初值、`transact 1` 注册 `LightCallback`；同时动态收 `xy.xygala.lamplet`。`get()` 三态：`null` = 无信号 → `headlightsNight` 降级跟随系统，`TRUE` = 夜间，`FALSE` = 日间。服务断开清空读数；Activity 切换保留最近一次真实读数防闪跳。**红线不变：无真实数据一律不造假值。**

**设置页**：删掉「昼夜模式」那一行 Sheet 弹层，九个模式逐行铺开、选中行 `✓` + 强调色、点一下即切换；「当前模式参数」单独成组，组合模式同时显示时间/日出日落行与亮度阈值行，大灯模式显示实时接入状态（含「无信号」明示）。

**验证**：离线 **15 套 442/0**（昼夜 46→65）、装机自检 **119/0**（+6）、crash 空。实机 A/B 整屏均值：大灯 `ON 46.59 / OFF 179.11`；`固定时间+亮度` 白天时段 `亮度20 → 46.69 / 亮度200 → 179.91`；`日出日落+亮度` 赤道正午 `20 → 46.82 / 200 → 179.08`。

**取证边界**：MuMu 无 `com.desay.svcarinfo`，真车 AIDL 链路待实车验收；模拟器用 `am broadcast -a xy.xygala.lamplet --ei lamplet_state 1/0` 注入嘟嘟同款广播验证整条链路。哈弗远峰是否暴露同名服务需真车确认，无服务即降级。取证后偏好已还原。

**交付**：`dist/legacy-home-m107-release.apk` 500452 B / `06dcecea668a92702258` / code 99 / `0.4.0-m107`，单 dex + V1/V2；m106 及更早包哈希未变。证据 `shots/m107/`（工作区，不入库）。
'''

DEV = '''

## 3ej56 m107（2026-11-15，昼夜组合模式与嘟嘟哈弗大灯接口）

### 1. 需求与四项澄清

用户：「昼夜模式增加组合模式：固定时间+屏幕亮度；日出日落+屏幕亮度，固定时间+屏幕亮度；选项展开方便选择，哈弗大灯使用嘟嘟哈弗接口数据」。第三处「固定时间+屏幕亮度」与首项重复，先用 `AskUserQuestion` 定死四个口径，避免按猜法返工：

| 问题 | 用户选择 |
|---|---|
| 两个条件怎么合成 | **任一满足即夜间（OR）** |
| 第三个组合是什么 | **只要两个组合**（重复项系笔误） |
| 「选项展开」形态 | **全部模式直接铺在页内**，去掉弹层 |
| 大灯数据接入方式 | **还原嘟嘟哈弗专享协议**，本桌面自己直连读取 |

### 2. 现状与参考 APK 取证

现状（探查结论）：已有 7 种互斥模式 `DAY/NIGHT/SYSTEM/TIME/BRIGHTNESS/SUN/HEADLIGHTS(6)`，其中 `HEADLIGHTS` 是 m91(UI91) 留的占位，`NightMode.evaluate` 恒传 `null`，副文本明写「信号尚未接入」；亮度只在 `mode==BRIGHTNESS` 时读 `SCREEN_BRIGHTNESS`；设置页主模式走 `Sheet.show(...)` 弹层；离线 `DayNightPolicyCheck` 46 项。

参考 APK：`C:/Users/AOMMASTER/Downloads/参考桌面/嘟嘟桌面PRO-哈弗专享.apk`（35567640 B，2 个 dex）。用 `WorkBuddy/2026-10-13-21-20-58/libs/jadx-*-1.5.1.jar` + JDK17 `jadx.cli.JadxCLI --no-res -j 4` 反编译到工作区 `dudu_dec`（7875 个 `.java`，5134 个类，19 个反编译错误不影响目标类）。资源用 `aapt dump --values resources` 解出模式文案（中文路径会炸 `Illegal byte sequence`，先复制到 ASCII 文件名）。

关键链路（全部为只读反查，未复制其代码或资源）：

| 反编译位置 | 结论 |
|---|---|
| `manage/console/impl/havalDsxw/dsxw/car/c.java:339,346` | 绑定 `com.desay.svcarinfo.CarInfoService` 与 `CarSenorService`；`havalDsxw` = 哈弗 + 德赛西威 |
| `.../car/ICarInfo.java:26-199` | AIDL token `com.desay.libsvcarinfo.ICarInfo`；`transact 1` = `a(func, ICarInfoCallBack, int[])`，`transact 5` = `int[] f(func, cmd)` |
| `.../car/ICarInfoCallBack.java` | token `com.desay.libsvcarinfo.ICarInfoCallBack`，`onTransact(1)` 读 `(func, cmd, value)` |
| `.../car/b.java`（CmdModuleId） | 数组 `{0..15,17,18,251..257}`，原始 **254 → 下标 21** |
| `manage/i/h/h/h/h0.java:41-95, 318-325` | `a(func=21, cb, [])` 注册 + `f(21, 1)` 查初值；回调 **cmdID=1** 的 `i3==1` 转成 `i.g.g` 大灯事件 |
| `manage/i/h/n/d.java:45,46,93` | 广播 `xy.xygala.lamplet` + int extra `lamplet_state`（1=开），带 `SDATA_DAY_NIGHT_DENGGUANG_DELAY_TIME` 防抖 |
| `manage/k/c.java:132-220` | 昼夜模型 `g()`：2=日出日落、3=车辆灯光 `this.j`、5=亮度、6=固定时间、**7=Luma Blend（夜间固定、白天按亮度）**、8=Light Blend（夜间固定、白天按大灯）、9=跟随安卓 |
| `manage/k/d.java:35,47-90` | 模式 ID→名称资源：3=Vehicle Light Switch、5=Follow system brightness、6=Fixed Time、7=Luma Blend Mode、8=Light Blend Mode、2=Sunrise and Sunset |

**模型 7 的「夜间时段固定夜间、白天时段按屏幕亮度」在真值表上等价于用户选的 OR**，这是本轮判据的协议侧旁证；本工程仍按用户口径独立实现，不复用嘟嘟代码。

### 3. 实现

- **纯策略** `data/DayNightPolicy.java`：新增 `TIME_BRIGHTNESS=7`、`SUN_BRIGHTNESS=8`、`MODE_MAX=8`；`combinedNight(mode, primaryNight, brightness, threshold, systemNight)` 对两个组合返回 `primary || brightnessNight(...)`，其余模式原样回 `primary`；亮度 `<0 || >255` 直接回 `primary`（读失败不参与合成，不拿 `systemNight` 补位）。`usesBrightness(4/7/8)`、`usesClock(3/7)` 两个谓词供协调器复用。协议常量与 `moduleIndex(int rawId)`、`headlightFromValue(int value)` 也放纯类，离线/装机断言共用。`desiredNight(..., Boolean headlights)` 的 `switch` 增两个分支，分别复用 `timeNight` / `solarNight`。
- **大灯数据源** 新 `compat/HavalHeadlights.java`：`start/stop` 成对（由 `NightMode.start/stopObserving` 调用）；动态注册 `xy.xygala.lamplet` 接收器；`getPackageManager().getApplicationInfo("com.desay.svcarinfo",0)` 判包在不在，在则 `bindService`，`onServiceConnected` 里 `transact 5` 取初值、`transact 1` 注册 `LightCallback`（`Binder.onTransact(1)` 用 `enforceInterface` + 三个 `readInt`）；`onServiceDisconnected` 清空读数。`apply(Boolean, String)` 写三态 + 时间戳 + 来源，并调 `NightMode.vehicleSignalChanged()` 主线程重算。未知 value（非 0/1）只记日志、不改状态。
- **协调器** `data/NightMode.java`：`MODE_NAMES` 扩为 9 项（新增「固定时间+屏幕亮度」「日出日落+屏幕亮度」），`clampMode()` 按 `MODE_NAMES.length-1` 夹取，`mode()/setMode()` 都走它；`evaluate` 用 `usesBrightness/usesClock` 决定读亮度、算分钟，`HEADLIGHTS` 时从 `HavalHeadlights.get()` 取三态；`BRIGHTNESS` ContentObserver 条件放宽到 `usesBrightness(...)`；新增 `vehicleSignalChanged()`（`MAIN.post(CHECK)`，可在 Binder 线程调用）。
- **设置页** `ui/NightSettings.java`：删除主模式行与 `Sheet.Item[8]` 弹层，改为 for 循环逐行 `row(...)` 画九个模式（选中加 `✓ ` 且标题用 `Ui.ACCENT`），一次点击即 `setMode + refresh`；参数行改「需要什么就展开什么」，`usesClock` 画起止时间、`usesBrightness` 画阈值、`SUN/SUN_BRIGHTNESS` 画坐标、`HEADLIGHTS` 画 `HavalHeadlights.statusText()`，组合模式两类参数同时出现；单独成组「当前模式参数」。`modeHint` 补两个组合与新的大灯接入说明。「跟随高德车机 · 暂不可用」保留为末位只读行。
- **断言**：`SelfCheckActivity.checkDayNightCombo()` 6 项（OR/读失败、九模式与谓词、`desiredNight` 组合分支、协议常量、三态降级、页内九行且单选高亮 —— 用 `collectTextViews` 递归数 `TextView`）；`tools/checks/DayNightPolicyCheck.java` 新增 19 项，含 `combo()` helper 覆盖两个组合的白天暗/白天亮/夜间亮/读失败四象限、阈值等号边界、`moduleIndex(254)==21`、AIDL 事务号、`xy.xygala.lamplet`、三态解析。
- **版本** `app/build.gradle`：code 98→99、`0.4.0-m106`→`0.4.0-m107`。
- **不动**：零依赖 / 单 dex / minSdk23 / 全 Canvas 自绘 / onDraw 零分配、m100 `Debouncer` 与切换延迟、m102–m105 翻页全部口径、m106 红绿灯相位补偿、m75 高德昼夜同步通道。

### 4. 验证

- 离线 **15 套 442/0**（`day_night_policy` 46→65 / +19）；装机自检 **119/0**（113→119 / +6）；`logcat -b crash` 空；`aapt dump badging` 确认 `versionCode=99 / 0.4.0-m107`，APK 仅 `classes.dex`。
- 设备包 `dist/legacy-home-m107-release.apk` **500452 B**，SHA256 `06dcecea668a92702258698d8a67a167a23bdcd86beec5a924e11224e64761de`（前 20 位 `06dcecea668a92702258`），构建产物与 dist 字节一致，m106 及更早包哈希未变。
- 设置页 `uiautomator dump` 实证九行页内展开：滚动后读到「固定时间+屏幕亮度 / 固定时间判夜 或 屏幕亮度 ≤ 阈值，任一成立即夜间；亮度读不到时只按时间」与「日出日落+屏幕亮度 / 杭州 · 日出日落判夜 或 亮度 ≤ 阈值，任一成立即夜间」；页首四行（总是日间 / ✓ 总是夜间 / 跟随安卓系统 / 固定时间）同屏可见。
- 大灯链路：prefs 整文件 push 切 `night_mode=6`，`am broadcast -a xy.xygala.lamplet --ei lamplet_state 1/0`。日志 `headlights=ON/OFF src=灯光广播 xy.xygala.lamplet=1/0`，整屏平均亮度 **46.59（夜）→ 179.11（日）**。
- 组合链路：`night_mode=7`、`night_day_start=0/night_night_start=1439`（构造全天日间），`settings put system screen_brightness 20/200` → **46.69（夜）/ 179.91（日）**；`night_mode=8` 并把坐标改赤道 `(0,0)` 构造正午 → **46.82 / 179.08**。亮度 `ContentObserver` 在不重启 Activity 的情况下即触发重算，证明组合模式确实挂上了亮度观察。
- **取证边界（如实记录）**：MuMu 上 `pm list packages` 无 `com.desay.svcarinfo`、`service list` 无车况服务，日志为 `carinfo package absent: com.desay.svcarinfo` —— **真车 AIDL 链路待实车验收**。模拟器验证的是嘟嘟同款 `xy.xygala.lamplet` 广播路径；`havalDsxw` 属嘟嘟对德赛西威车机的实现，哈弗远峰是否暴露同名服务必须真车确认。无服务 / 无广播 / 未知 value 一律三态 `null` 降级跟随系统，不猜测亮灭。
- 设备还原：取证后整文件 push 回原始 `prefs_orig.xml`（`night_mode=1`、`night_wall_darker=true`、杭州坐标 `30.2741/120.1551`），亮度回 150，重启 `HomeActivity`；crash 缓冲为空。

### 5. 边界与交付

只在昼夜判定与昼夜设置页改动；页面重建、`Ui.applyTheme` + `recreate()`、壁纸压暗、高德同步开关、切换延迟全部沿用原口径。`HavalHeadlights` 绑定的是第三方车况服务，按包存在性检查 + 全链路 try/catch，服务缺失/断开不会崩、不会写假值；`stop()` 解绑接收器与服务但保留最近一次真实读数，避免 Activity 切换时主题闪跳。

交付 `dist/legacy-home-m107-release.apk` 500452 B / SHA256 前 20 位 `06dcecea668a92702258` / code 99 / `0.4.0-m107`，单 dex + V1/V2。文档：CHANGELOG 头条、本节 README §4.193（共 **181** 个 §4 小节）、DEV 3ej56；下一节 §4.194 / 3ej57。文档脚本 `tools/patch/m107_docs.py`（幂等复跑三处 SKIP）。证据在工作区 `WorkBuddy/2026-11-11-08-22-42/shots/m107/`：`m107_evidence.png`（2×2 拼图）、`settings_night.png` / `settings_night_scroll.png`、`headlight_on/off.png`、`combo_dim/bright.png`、`sun_combo_dim/bright.png`、`prefs_orig.xml`，截图按红线不入库。反编译产物在同工作区 `dudu_dec/`、`dudu_res.txt`、`dudu.apk`，同样不入库。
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
      '昼夜组合模式与嘟嘟哈弗大灯接口 · m107 发布')
write(P + '/README.md', README, 'append', True, '### 4.193 m107')
write(P + '/docs/DEV-SUMMARY.md', DEV, 'append', True, '## 3ej56 m107')
