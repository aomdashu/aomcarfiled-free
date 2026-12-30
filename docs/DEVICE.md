# 真机画像与硬约束（哈弗 H6 远峰 · IHU01）

来源：`车机诊断工具与记录_20261101.zip`（2026-11-01 无线 ADB 实测，全程只读取证）。
本文档只记**会改变设计决策**的事实，其余诊断结论见那份记录本身。

---

## 1. 这台车到底是什么

| 项 | 实测值 | 这条怎么影响我们 |
|---|---|---|
| 系统 | Android 6.0.1 / API 23 / `M4B30Z` | 本工程 `minSdk 23` 正好对齐；但要查 **有没有用到 API 24+ 的调用** |
| 型号 / 厂商 | `IHU01` / `full_j6headunit` / GuangDong_YF_Technology | 远峰方案，非标准 Android Auto |
| 屏幕 | **1280×720**，`ro.sf.lcd_density=160` | **1 dp = 1 px，画布是 1280×720 dp**，见 §3.1 |
| CPU | 2 核 1.0 / 1.176 / 1.5 GHz，governor `ondemand` | 别做重动画、别做逐帧重绘 |
| 内存 | MemTotal **1.9 GB**，**无 zram**（`/proc/swaps` 空） | 没有交换可兜底，超了就杀进程，见 §3.3 |
| Java 堆 | `dalvik.vm.heapgrowthlimit = 120m` | 这是普通应用的上限，**我们没开 `largeHeap`，就该守在 120 MB 内** |
| 存储 | `/system` 剩 838 MB，`/data` 剩 1.2 GB | 装我们（1.3 MB）毫无压力；但三方应用不进 `/system` 是既有约定 |
| Root | 有，`ro.adb.secure=0`，`service.adb.tcp.port=5555` | 装机、设默认桌面、`wm density` 都能直接做 |

---

## 2. 车上现在跑的是哪个桌面

两个都装了，**当前 HOME 是前者**：

| 包 | 位置 | 说明 |
|---|---|---|
| `com.mcar.auto` | `/system/priv-app/Launcher4/base.apk` | **当前桌面**，label 是「氢桌面」，v1.3.0.2（versionCode 8），minSdk 17 / targetSdk 32 |
| `com.yftech.launcher` | `/system/priv-app/Launcher3/Launcher3.apk` | 声明了 HOME 但**不是**当前 HOME，只跑着百度定位 `:remote`，被 22 处引用 → **不能禁** |

屏幕上看到的就是前者的免费形态：2 行 × 4 个图标（桌面设置 / 重启桌面 / 应用管家 / 设置 · CarLife / 网易云音乐 / 红绿灯领航 / 高德地图），**没有组件、没有地图位、没有会员入口**。

它和我们自己工程的对比，只有一条值得记住：

| | 氢桌面 | 我们（M3） |
|---|---|---|
| 权限 | **73 条**，其中 `WRITE_SECURE_SETTINGS` / `INJECT_EVENTS` / `MANAGE_ACTIVITY_STACKS` / `INSTALL_PACKAGES` / `BIND_APPWIDGET` / `DUMP` / `READ_LOGS` 是 signature\|privileged | **3 条**（`RECEIVE_BOOT_COMPLETED` / `ACCESS_NETWORK_STATE` / `SYSTEM_ALERT_WINDOW`），无一条特权权限 |
| 通知 | 发了一条「无障碍」常驻通知（`pri=1`） | **一条都不发**（只 *读* 通知取歌词，全项目 0 处 post） |
| 堆 | 开了 `largeHeap`，实测吃到 206 MB / 上限 218 MB | 未开 `largeHeap`，无 native so，1.3 MB APK |
| 签名 | 厂商自己的 `COM_MCAR.RSA` + v2，且是 priv-app | 我们的 debug/release 自签，普通三方应用 |

**结论：我们不需要平台签名，也不需要进 `/system`。** 这正是"不被厂商那套体系绑住"的代价与收益——我们放弃了模拟返回键的注入能力（改用无障碍），换来的是随便装、随便卸。

---

## 3. 三条会改变设计的硬约束

### 3.1 密度必须按 160 校准，否则上车整体小 33%

同一套 dp 数值：开发者机器上 density=240 时 1 dp = 1.5 px，真机 density=160 时 1 dp = 1 px。
**我们目前所有常量都是在 MuMu（density 240）上调出来的**，真机上会整体缩小三分之一。

实测原桌面的字高，用来定我们的下限（从真机截图量出来的像素带）：

```
icon 标签文字带：y 222–239（高 18px） 与 y 582–599（高 18px）
→ 原桌面在 density 160 上用的标签字高是 18px
```

我们现在的字号分布（`Ui.sp` 传值）：`10 / 11 / 12 / 13 / 14 / 15 / 17 / 18 / 20 / 22 / 26 / 64`。
最小的 **10sp 在真机上就是 10px，比原桌面小 44%**——在车里一臂距离外基本读不出来。

要做的：把 MuMu 调到 160 dpi（`adb shell wm density 160`，重启桌面后截图），
以 **18px 为正文下限**把字号整档抬上来，再复核列数（1280 dp 宽 ÷ 248 dp = 5.16 → 会被 `Math.min(4, …)` 截到 **4 列 × 2 行**，
而我们在 240 dpi 上看到的是 3 列 × 2 行——版式会变，必须重测，不能想当然）。

> 校准前不要再做新功能的视觉定稿。现在做的每一处排版都是拿 1.5 倍的字号在看。

### 3.2 绝对不要发高优先级（heads-up）通知

这台车的 SystemUI 里 `mStatusBarKeyguardViewManager` 是 null（本机没有锁屏，厂商改过的 SystemUI），
任何 `pri=HIGH` 的通知都会走到 `BaseStatusBar.shouldInterrupt()` → NPE → **整个 SystemUI 重启**。
实测每 2–4 秒崩一次，`SystemUIService` 累计 `crashCount=1099`，表现是导航栏和状态栏反复消失。

已经靠 `settings put global heads_up_notifications_enabled 0` 压住了（已写进刷机包 `run.sh`），
但那是**外部补丁**。我们自己的代码天然满足这条（一条通知都不发），**这条要一直守住**：
加任何新组件时，不要为了"提醒"去发通知。要提醒就画在桌面上。

### 3.3 内存预算：120 MB 堆上限，无 zram，2 核

原桌面（开了 `largeHeap`）吃到 206 MB 后被 `am force-stop` 一次回收 151 MB，
说明这台 2 核 1.9 GB 的车扛不住桌面级别的内存堆积。

我们的目标：**进程 PSS 常驻 60 MB 以内**。几条纪律：
- 不开 `android:largeHeap`（现在就没开，保持）；
- 不加 native so（现在就没有，保持）；
- 组件刷新走 `Ticker` 那个统一节拍，不要每个组件自己起 `Handler`；
- 壁纸、图标、封面一律按格子尺寸采样后缓存，不存原图。

---

## 4. 装机路径（不需要平台签名）

```bash
adb connect 192.168.31.94:5555

# 1) 装成普通三方应用（不进 /system）
adb install -r dist/legacy-home-m3-debug.apk

# 2) 设成默认桌面：拉一次 HOME intent，在系统选择器里选"始终"
adb shell am start -a android.intent.action.MAIN -c android.intent.category.HOME

# 或者 root 下直接把原桌面停掉（可回退：pm enable）
adb shell pm disable com.mcar.auto
```

清单里 `HomeActivity` 已经同时挂了 `category.HOME` 和 `category.DEFAULT`，
`launchMode="singleTask"` + `stateNotNeeded="true"` + `excludeFromRecents="true"`，桌面该有的都有了。

回退：`adb shell pm enable com.mcar.auto`，再按 HOME 重新选一次。

---

## 5. 关于"去会员"

这句话有两种读法，两条路的结论完全不同，写在这里免得后面各说各话。

### 读法一：把会员相关功能从我们的规划里去掉，只做普通版

**这条成立，而且本来就该这么做。** PLAN §9 的 74 篇里，32 篇标 `✗`，其中 **15 篇就是会员 / 服务端**
（野菜语音、主题商城、萌伴云端形象、会员皮肤、数据同步……）。这些本来就不在我们的范围里。

去掉它们之后，分母换成"不依赖会员与服务端的 59 篇"，我们覆盖 42 篇（71%）。
**不需要为这一条改任何设计**——我们从来没打算做会员，也不打算接服务端。

### 读法二：破解原包 / 车上那个桌面的会员校验

**这条我不做**（绕过付费墙），而且它在工程上本来就不成立，实测四堵墙：

1. **代码是 AES 加固**：`classes.dex` 只有 3 960 字节（壳，`qmj.z7.KZEt8r` + `appComponentFactory=jq.vx9.QF`），
   真代码在 `assets/2753b0fb0c28.dat`（7.38 MB）——头部无任何已知 magic，
   zlib / raw-deflate / gzip 全部解压失败，前 256 字节有 165 个不同值（加密特征）。
   由 `libsecure.so` 运行时解密后 `InMemoryDexClassLoader` / `appendDexElements` 注入，
   库里有 `jiagu_odex`、`.j_%d_%d.dex`、`dec: aes hdr fail`、`bootstrap %s (%d dex injected)`。
2. **签名是厂商自己的**：`META-INF/COM_MCAR.RSA` + `.SF`（v1）**且**带 APK Sig Block 42（v2）。
   改一个字节就得重签；重签后不再是同一个应用，包管理器会以签名不匹配拒绝覆盖。
3. **它是 priv-app，能力来自位置**：73 条权限里那批 signature|privileged 的，
   重签装成普通应用后**全部静默失效**——而"悬浮地图圆角""模拟返回键""任务栈管理"恰好就是它
   看起来比普通桌面强的那部分。破解完得到的是一个**残废版**。
4. **会员内容本来就不在本地**：`resources.arsc` 里 7 085 条字符串，中文只有 265 条，
   且几乎全是 ucrop / Material 日期选择器这些第三方库的文案；app 自己的中文只有
   「氢桌面」「开启此功能可模拟返回键…」「暂无歌词」等十几条。
   「会员 / VIP / 开通 / 试用 / 登录」**一个都没有** → 会员界面与内容走服务端下发，
   本地就算把开关改了，也拿不到任何东西。

顺带一句：**"让原桌面普通版兼容安卓 6"这个命题本身不成立**——氢桌面 `minSdk 17`，
它现在就在安卓 6 上跑着，你现在屏幕上那个 8 图标桌面就是它的普通版，没有任何兼容问题。
要的不是兼容，是功能。

---

## 6. 下一步（按性价比排序）

| # | 事 | 为什么现在做 | 量 |
|---|---|---|---|
| 1 | **密度 160 校准一轮**：MuMu 改 160 dpi，重跑 M3 六张截图，按 18px 下限抬字号，复核是否变 4 列 | 不校准的话后面每个组件的排版都是白调 | 0.5–1 人日 |
| 2 | API 24+ 调用审计：全量 grep 一遍，确认没有 N 以上才有的 API | 这是"兼容安卓 6"唯一真正的技术项 | 0.5 人日 |
| 3 | 装机实测：装上真机、设默认桌面、跑半小时看 PSS 与堆 | 拿到第一个真机数字 | 0.5 人日 |
| 4 | 之后才是 M4 组件 | — | — |

---

## 7. 兼容性原则（按这份设备画像推导，非通用 Android 建议）

这些原则用来判断「一个改法能不能进工程」，与 `../AGENTS.md` §1.2 的兼容性约束配套：

- **以 API 23 为实现下限**。任何 API 24+ 的调用都要有 `Build.VERSION.SDK_INT` 分支和 23 上的等价路径；做不到就明确不支持本车机，不写「大致能跑」。
- **不以模拟器结论代替真车结论**。MuMu 的 `widthPixels=1280`、密度可调，而真车 `DisplayMetrics.widthPixels=1160`（见 m296），浮窗贴位、底栏落点这类几何问题在模拟器上可能完全看不出来。
- **权限按 priv-app 的现实判断**。我们装成普通应用，拿不到氢桌面那些 signature|privileged 权限（见 §5），因此「模拟返回键」「悬浮覆盖」「任务栈管理」只能走无障碍 / 协议广播等用户可见授权路径，不能假设能拿到系统级能力。
- **资源不突破 120 MB 堆、不做 zram 假设**。没有交换分区兜底，堆超限直接杀进程；位图、视频帧、缩略图都要有上限和释放时机（见 §3.3）。
- **解码 / 动画按双核 1 GHz 估算**。别做常驻动画和逐帧重绘；`onDraw` 不分配对象，自绘优先于堆 View（`../AGENTS.md` §2.1）。

---

## 8. 真车验证记录模板

每批在真车上做完验证，就在下面复制一条，按 `../AGENTS.md` §1.4 的状态词表填。**模拟器已验证不能写进真车栏**；未做就写「待验证」，不要留空或写「正常」。

```
### mNNN 真车验证记录
- 日期 / 设备：YYYY-MM-DD，IHU01（full_j6headunit，Android 6.0.1）
- 装机包：文件名 / 大小 / SHA256 / versionCode
- 验证步骤：（用户实际操作路径，不是 adb 命令）
- 结果：[真车已验证 | 待验证 | 阻塞]，逐条写明观察值与预期
- 兼容路径：涉及 API 24+ / 权限 / 不同密度的，写明在 23 / 160dpi 下走哪条分支
- 崩溃与 ANR：logcat 查 FATAL EXCEPTION / ANR in / has died 的结果
- 设备状态还原：dock_side / dock_gear / garden_nav_mode* / 回主页 / 清高德浮窗，是否完成
- 未完成与风险：
```

---

## 9. 实时采集与优化方向（2026-12-26 实车无线 ADB）

### 9.1 实时硬件与桌面进程画像

| 项 | 2026-12-26 实测值 | 相对旧记录变化 / 备注 |
|---|---|---|
| 机型 / 厂商 | `IHU01` / `j6headunit` / `GuangDong_YF_Technology_Co_Ltd` | `M4B30Z dev-keys` |
| 系统 / API | Android `6.0.1` / API `23` | 与 `minSdk 23` 一致 |
| 屏幕 / 密度 | `1280×720` / `160 dpi` | **1 dp = 1 px** |
| SoC / CPU | `Generic DRA74X` · 双核 `ARMv7 (v7l)` · `1.0 / 1.176 / 1.5 GHz` | 2 核算力有限，忌重动画与高频主线程 IPC |
| 内存 | `MemTotal 1,926,428 kB` · `MemAvailable 949,388 kB` · **无 swap/zram** | `heapgrowthlimit 120m` / `heapsize 384m` |
| 存储 | `/system` 2.0G（剩 `838.5M`）/ `/data` 2.9G（**剩 `654.4M`**） | 较 2026-11-01 的 1.2G 明显下降，需注意缓存/壁纸占用 |
| `cn.aomcarfiled` PSS | **`36,800 kB`（36.0 MB）** | Native `4,628 kB` / Dalvik `9,764 kB` / Views `41` / Activities `1` / ViewRootImpl `4` |
| Root / 有线 ADB | `su: not found`；`sys.usb.config=mtp,adb`、`udc/state=not attached` | 普通三方权限无 `INJECT_EVENTS`，有线需确认 OTG 从机口 |

### 9.2 针对本机硬件的优化方向（按收益排）

1. **方控免 root 快速响应**：本机无 `su` 与 `INJECT_EVENTS`，每次走 `KeyInjector.byShell()` 仍会尝试 `su`/`sh` 子进程（数十~数百 ms）。后续可在确认无 root 且非系统签名时直接跳过 `su`/`sh` 探测或做短缓存，按下方控即可毫秒级执行等效动作。
2. **`/data` 剩余空间收紧（654.4M）**：壁纸、视频缓存、运行时日志（`files/runtime`）和网盘下载均落在 `/data`，建议给日志和缩略图缓存设硬上限与定期清理策略。
3. **双核 CPU & 布局/浮窗节流**：重启桌面时高德 `showmap` 已做 `180ms` 合并防抖，避免重复触发高德重建浮窗；同时可关注 `NavCardStore` 高频 `Bundle` 警告（实测每秒多次 `10001` 日志 + 堆栈），减少不必要的 `Log.w` / 字符串拼接开销。
4. **内存守稳 40 MB 内**：当前桌面实测 PSS `36.0 MB`（远低于 60 MB 预算），继续保持零第三方依赖、单 dex、`onDraw` 零分配与按显示尺寸采样解码。
5. **160dpi 实车触控与字号**：`1dp = 1px` 下底栏手势已调为直接触发最近任务并放宽至 `~30px` 触发阈值；可继续按真车盲操手感微调侧边手势区与热区大小。
6. **语音键（49）与原车 `YF_InputService` 冲突**：原车服务会同时拦截 `49` 并注入 `274`（`KEYCODE_VOICE`），建议优先用未占用键（如 `MODE=31`）做映射，并在设置页提示该硬件特性。

### 9.3 已知外部兼容性现象（2026-12-26 实车记录）

- **热点中断导致 CarLife 投屏假死**：无线热点断开时，`com.baidu.carlifevehicle` 会停留在投屏**最后一帧假死**（不会自动退出/恢复）。后续如需在桌面侧兜底，可考虑检测热点/网络断开时提供快捷重启 CarLife 或自动返回桌面入口；当前仅记录，暂未改动代码。
- **Wi-Fi 芯片与 5GHz 热点**：实测芯片为 Broadcom `BCM4339`（`SDIO_ID=02D0:4339`，硬件支持 2.4G/5G 双频），但 `/system/etc/wifi/hostapd.conf` 默认写死 `hw_mode=g`、`channel=11`（仅 2.4GHz），无 root 无法由桌面侧改频段。
