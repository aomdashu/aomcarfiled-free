# AGENTS.md — 傲哈桌面-CarFileD · 接手必读

> 给任何 AI agent（zcode / workbuddy / codex / claude / dsh）看的项目说明书。
> 读它之前先知道三件事：目标机是 2G 内存的老车机、这是独立产品不是补丁、改完必须装机验证。

---

## 1. 项目是什么

| 项 | 值 |
|---|---|
| 产品名（对外显示） | **傲哈桌面-CarFileD**（m161 由「傲桌面-CarFileD」改名） |
| 应用包名 / `applicationId` | `cn.aomcarfiled`（**不要改**，改了就变成另一个应用，用户桌面数据全丢） |
| 包名与 namespace | m587 从 `cn.wayecai.leghome` 整体改成 `cn.aomcarfiled`；两者必须是同一个值——Manifest 组件名全是相对写法（`.HomeActivity`），相对名按 manifest package(=applicationId) 展开，两者不一致时 HOME 入口会指向不存在的类，桌面起不来 |
| 单段包名不可用 | `aomcarfiled` 这种只有一个分段的 applicationId 会被 AGP manifest merger 直接拒：`should contain at least one '.' (dot) character`，所以必须是 `cn.aomcarfiled` |
| 自检 logcat tag | `aomcarfiled.SelfCheck`（m587 随包名改；`tools/verify.sh` 的 `logcat -s` 与之对应），房间内其它日志 tag 仍是 `leghome.*`（未在本批范围内改名） |
| 工程根 | `F:\AI开发\DSH\傲桌面-CarFileD`（2026-11-19 从 `C:\Users\AOMMASTER\Downloads\哈佛h6远峰车机\legacy_home` 迁移过来） |
| minSdk / targetSdk | **23 / 33**（目标机 Android 6.0.1，哈弗 H6 远峰 j6headunit，1280×720 @ 160dpi） |
| 语言 / 依赖 | Java，**零 androidx、零第三方库、单 dex** |
| 当前版本 | 以 `app/build.gradle` 的 `versionName`/`versionCode` 为准，见 §1.1（历史交接中的 m156/145、m202 均为旧快照，不得据此判定当前版本） |
| 当前批次 | 以 `CHANGELOG.md` 头条 + `DEV-SUMMARY.md` 最新节为准，见 §1.1 |
| 自检基线 | 按批次记录（历史 196/0、303/0 等为各自时点数字，不汇总成当前值），见 §1.4 |

**它是什么**：一个从零写的 Android 桌面（launcher），参照物是原版「野菜桌面 2.1.7」，
但不复用其任何代码。

**文档分工（改动必须落到对应文档，否则视为没做完）**：

- `README.md` —— 设计决策与踩坑记录，第 2 行是滚动摘要（最新一条在最前），正文按 `§4.x` 递增
- `docs/DEV-SUMMARY.md` —— 按开发批次归档，章节号 `3ej1NN` 递增，写「之前 → 现在」对照
- `docs/PLAN.md` —— 排期、验收口径、三条铁律（章节不减 / 入口位置不换 / 文案沿用原词）
- `docs/DEVICE.md` —— 目标机与调试环境
- `docs/CODEMAP.md` —— 包与类的职责索引（改代码前先查这里）
- `CHANGELOG.md` —— 按 mNNN 版本流水，最新在最上面

### 1.1 版本信息的唯一判定规则

版本号不得从历史交接文字、聊天记录或旧 APK 文件名推断。每次开始开发前，依次核对：

1. `app/build.gradle` 中的 `versionName`、`versionCode`（改动时同步更新 `data/AppInfo.java` 的 `UPDATE_DATE`）。
2. 本次实际构建 APK 的包信息。
3. `DEV-SUMMARY.md` 最新批次记录。
4. `CHANGELOG.md` 对应变更记录。

若以上信息不一致：先记录差异，不自行选择一个版本覆盖其他记录；以当前工作区配置和实际构建产物为准，确认后再更新文档；历史 APK、历史批次和旧交接文档只作历史证据，不代表当前工作区状态。

> 归档中出现过 `m156`/`m202`/`m305` 与 `145`/`241` 等不同记录，属于不同时间或不同文件片段，不能拼接成同一个版本基线。本表「当前版本/当前批次/自检基线」因而不写死数字，一律按本节规则现查。

### 1.2 不可突破的工程约束

以下约束优先于「把代码写整齐」的诉求；与 §2 硬约束冲突时，以更严格的一条为准。

**兼容性约束**

- 不擅自提高 `minSdk`；Android 6.0.1 / API 23 是首要兼容目标。
- 不引入 AndroidX、第三方依赖或额外运行时框架，除非用户明确批准。
- 新 API 必须提供兼容路径，或明确说明不支持的设备范围；不提前使用目标环境不支持的 Java / Android API（如 `java.time`）。
- 不以模拟器通过代替目标车机通过（ROM 差异见 `docs/DEVICE.md` 的兼容性原则）。

**性能约束（2G 内存车机，稳定性优先于视觉特效）**

- `View.onDraw()` 中避免创建任何对象、集合、临时数组、格式化字符串和位图；Paint / Rect / Path 提成字段复用（见 §2.1）。
- 图片必须先读 bounds，再算采样率，显式初始化 `inSampleSize`，并校验解码宽高有效。
- 视频帧、壁纸、封面、缩略图必须有尺寸上限、缓存策略和释放时机。
- 后台任务必须有明确线程归属、取消条件和页面销毁后的回调保护。
- Handler、监听器、Executor、MediaPlayer、Surface、Bitmap 等资源必须有配对的启停或释放路径。
- 不为「代码更整齐」增加常驻对象、重复缓存或不必要的数据层。

**产品行为约束**

- 不减少现有设置章节；不随意更换既有入口位置；不擅自改写用户已确认的文案。
- 不改变已确认的布局规则、数据迁移规则和兼容行为。
- 不顺手重构与当前需求无关的代码。

### 1.3 修改流程

**新功能或较大调整**——开始编码前先给出方案，等用户确认后再实施：

1. 现状与问题。
2. 建议方案及备选方案。
3. 涉及文件和影响范围。
4. 对布局、设置、持久化、兼容性和性能的影响。
5. 验收方法及预计工作量。

**小范围缺陷修复**——根因明确、影响面小、易回滚时可直接修，但必须说明：根因、修改文件、修改内容、可能影响、验证结果。根因不明确时先补证据，不猜测修改。

### 1.4 每批交付闭环与验收状态词表

每个开发批次至少记录：需求与批次编号、修改文件、关键实现与设计取舍、编译结果、离线检查结果、模拟器结果、真车结果、`logcat` crash / ANR 检查、用户偏好与设备状态是否恢复、APK 文件名/大小/校验值（若本批产出 APK）、未完成事项与后续风险。文档落点见§3.4 第 6 条。

验收状态必须使用明确词语，禁止用「全部完成」「完全正常」等模糊结论替代证据：

| 状态 | 含义 |
|---|---|
| 已实现 | 代码已写入，不代表构建或运行通过 |
| 已编译 | 指定构建任务成功（如 `BUILD SUCCESSFUL`） |
| 离线检查通过 | 指定检查集通过，必须写明套数和数量 |
| 模拟器已验证 | 指定模拟器、系统版本和步骤已通过 |
| 真车已验证 | 指定目标设备实际操作通过 |
| 待验证 | 尚未执行对应验证 |
| 阻塞 | 因设备、权限、凭据或外部条件无法继续 |

---

## 2. 硬约束（违反就是返工）

### 2.1 2G 性能红线（用户 2026-11-03 明确确认）

目标机是 **2G 内存**的老车机。每个新特性先过一遍内存/CPU 代价：

- 不为「好看 / 完整」引入常驻对象、间接列表、位图缓存
- 自绘优先于堆 View；`onDraw` 里不分配对象（Paint / RectF / Path 全部提成字段复用）
- 数据结构能一层就一层
- 先例：应用抽屉的字母分组做完后**整体回退**（`AppRepository` 的 labelKey/sortKey/pinyinInitial 全删），就是因为这条红线

### 2.2 三条产品铁律（见 `docs/PLAN.md`）

1. **章节不减**：参照产品帮助文档 12 章，每章都要有落点；做不到的入口当场隐藏，不做空转按钮
2. **入口位置不换**：设置页分组顺序与命名沿用原文
3. **文案沿用原词**：不发明新叫法（「菜园」「叶子」「地图位」就叫这些）

### 2.3 不要做的事

- 不改 `applicationId`、不改 `minSdk`
- 不引 androidx / 不引 Gradle 依赖（脱糖已实测关掉，7 个 dex 是纯负担）
- 不提前上 `java.time`
- 不把 `dist/` 里的历史 APK 当源码改动对象
- **不要 `git commit`**：用户明确要求暂停提交，所有改动留工作树（m28 之后 160+ 项改动都在工作树里）

---

## 3. 怎么构建、怎么验

### 3.1 构建

工程外的 build_env 提供工具链（工程本身不带 JDK/SDK）：

```powershell
$bb = "C:\Users\AOMMASTER\WorkBuddy\2026-10-20-22-26-27\build_env"
$env:JAVA_HOME = "$bb\jdk-17.0.2"
$env:ANDROID_HOME = "$bb\android-sdk"
$env:GRADLE_USER_HOME = "$bb\gradle-home"
& "$bb\gradle-7.6.4\bin\gradle.bat" --no-daemon assembleDebug
```

产物 `app/build/outputs/apk/debug/aomcarfiled-v3-debug.apk`（约 1.1 MB）。
本机已装 Git Bash（`C:\Program Files\Git\bin\bash.exe`），日常推荐走 `bash tools/verify.sh`；PowerShell 下也可直接调 `gradle.bat`。

> **坑**：PowerShell 下 gradle 的 exit code 常是 1，那是把 deprecation 警告的 stderr
> 当成了错误。**看输出里有没有 `BUILD SUCCESSFUL`，不要看 exit code。**

**减少重复打包（m554 流程优化，务必遵守）**：

1. **缓存只有一处**：`GRADLE_USER_HOME` 一律用 `$bb\gradle-home`（上面脚本里的值），
   verify.sh / build_apk.sh / 手动编译共用。历史上 verify.sh 曾用
   `F:\AI开发\DSH\_build_cache\gradle-home`，与手动编译的 C 盘缓存分裂，同一份源码
   各编一遍、每批白编一次；该旧目录保留但不再使用。
2. **编码中间只编译、不打包**：想早发现编译错用
   `gradle.bat --no-daemon compileDebugJavaWithJavac`（约 5s，不含资源/打包/dex），
   不要在中间步骤就 assemble。全部改完再跑一次 `bash tools/verify.sh`（内部 assemble 一次）。
3. **日常只编 debug**：verify.sh 默认只 `assembleDebug`；`--release` 才编 release
   （R8 会改资源，仅发布批次用）。release 与 debug 同源码，无需每批双编。
4. **纯函数改动的内循环**：只改 `data/` 纯规则类时，先跑单套离线断言
   （`bash tools/checks/run.sh <SuiteName>`，约 3s），全量收尾再编译。
5. **更节省的迭代流程（默认规则）**：
   - 中间验证优先 `bash tools/verify.sh --suites <SuiteA,SuiteB>` 或 `--skip-checks`，收尾批次再跑一次全量。
   - 自检默认走 `--ez quiet true`（只输出 `FAIL` 与 `SUMMARY`，省 logcat 与上下文 token），需要全量明细再传 `--verbose`。
   - **避免无效重试**：若 `SelfCheckActivity` 被 CarLife 等抢前台，先记录状态后 `am force-stop com.baidu.carlifevehicle` 再跑，测完按需拉起。

### 3.2 装机（本地雷电模拟器 9）

本机固定使用**本地雷电模拟器 9**（`C:\leidian\LDPlayer9\`，默认 `1280×720 @ 240dpi`，ADB 标识为 `emulator-5554`）：

```powershell
$ld  = "C:\leidian\LDPlayer9\ldconsole.exe"
$adb = "C:\leidian\LDPlayer9\adb.exe"   # 或 "$bb\android-sdk\platform-tools\adb.exe"
& $ld list2                             # 查看实例状态（running/PID/分辨率）
& $adb -s emulator-5554 get-state       # 确认 online
& $adb -s emulator-5554 install -r app\build\outputs\apk\debug\aomcarfiled-v3-debug.apk
```

**必须带 `-s emulator-5554`**：避免多设备时报错。
- 模拟器未启动：`& $ld launch --index 0`
- 模拟器卡死/掉线：`& $adb kill-server; & $adb start-server`，仍无效则 `& $ld reboot --index 0`
- 不再使用 MuMu（`127.0.0.1:7555` / `NemuShell.exe`）。

### 3.3 坐标铁律（踩过的坑，别再来一次）

截图原始分辨率是 **1280×720**，但看图工具显示成 **1066×600**。
**在图上看出来的坐标 × 1.2 = `adb shell input` 要用的真实坐标。**
更可靠的做法：`uiautomator dump` 拿到的 bounds 是**真实屏幕坐标**，直接用不用换算。

长按：`input swipe x y x y 800`。
进负一屏：左→右滑，起点 x≈250-300 / y≈300-420，时长 600ms。

### 3.4 验收标准（缺一条就算没做完）

1. 编译通过（`BUILD SUCCESSFUL`）
2. **装机截图验证**：`screencap -p` 存 `shots/mNNN/xxx.png`，然后真的去看图（不许只跑不验）
   - 读不了图的 agent 用 `python tools/shot.py` 量化替代（见 §3.4.1），
     但**必须在交付记录里写明「像素级目视：待验证」**，不能拿量化结果冒充看过图
3. 自检本批目标套数/数量（历史 196/0、303/0 等只代表各自批次，不得当作当前基线）：
   `adb -s emulator-5554 shell am start -n cn.aomcarfiled/.SelfCheckActivity --ez quiet true`
   （**冷启动不会自动跑，必须显式启动**；日常用 `quiet=true` 只打 `FAIL` 和 `SUMMARY`，需全量行去掉该参数，或传 `--es filter <关键词>` 只打匹配项），
   然后 `adb -s emulator-5554 logcat -d -s aomcarfiled.SelfCheck:I` 抓 `SUMMARY`；
   结果按§1.4 状态词表记录，写明本批实际套数与通过数
4. `adb logcat -d | Select-String "FATAL EXCEPTION|ANR in|has died"` 为空
5. 测完把设备还原成用户原状态（`dock_side=bottom`、`dock_gear=1`、
   `garden_nav_mode_btn=false`、`garden_nav_mode=false`、回主页、清高德浮窗）
6. 文档三段都补：CHANGELOG `mNNN` 条 + README 第 2 行滚动摘要 + DEV-SUMMARY `3ej1NN` 节

### 3.4.1 读不了图时怎么验（`tools/shot.py`）

AI agent 常常读不了图（`read_image` 报模型不支持图像输入、modlens 没有
vision provider）。这时**不要**跳过视觉验证，用 `tools/shot.py` 把截图变成
数字和字符图：

```bash
python tools/shot.py grab shots/mNNN/home.png     # 现抓一张（也可手动 screencap）
python tools/shot.py grid  shots/mNNN/home.png    # 亮度 + 边缘强度的字符网格
python tools/shot.py probe shots/mNNN/home.png --x 773 --y 612 --w 488 --h 89
python tools/shot.py diff  shots/before.png shots/after.png
```

`probe` 是最有用的：给出区域内**每个文字块的 x/y 区间、宽高 dp 值、块间空隙**。
配合 `uiautomator dump` 拿到的真实 bounds，就能断言「控件行高 58.7dp」
「进度条距三键 4.7dp」这类以前只能肉眼看的东西。

**已知边界（实测得出，不要重踩）**：

- 桌面卡片是半透明的，壁纸纹理透过卡片 → **`cards` 自动探测卡片基本不可用**
  （整图平坦率最高只有 57%）。要先从 `uiautomator dump` 取坐标再 `probe`。
- 不能用「相邻像素梯度」找文字：壁纸纹理会被算成墨迹（控件行 89px 全判为墨迹）。
  工具用的是「像素与 9×9 中值的亮度差」（`INK_DIFF=22`），对纹理和透明度都稳。
- 中文输出乱码时加 `export PYTHONIOENCODING=utf-8`。
- 坐标是截图原始像素（1280×720 @ density 240，**1dp = 1.5px**）。

**但它替代不了看图**：形状好不好看、文字有没有被裁、颜色搭配对不对，这些
量化不了。用了这个工具，交付记录里仍要写「像素级目视：待验证」。

### 3.5 改 prefs 做实验（本轮踩了好几次坑）

```powershell
# 读（二进制安全写法，直接 > 重定向会损坏文件）
cmd /c "`"$adb`" -s 127.0.0.1:7555 exec-out run-as cn.aomcarfiled cat /data/data/cn.aomcarfiled/shared_prefs/legacy_home.xml > local.xml"
# 本地改（PowerShell 字符串 -replace），再回写
& $adb -s 127.0.0.1:7555 push local.xml /data/local/tmp/lp.xml
& $adb -s 127.0.0.1:7555 shell "run-as cn.aomcarfiled cp /data/local/tmp/lp.xml /data/data/cn.aomcarfiled/shared_prefs/legacy_home.xml"
```

**三条必须记住的坑**：

1. `adb shell sed -i 's/.../.../'` 在本机因引号转义报 `sed: bad pattern` / `no closing quote`，**不可用**
2. `am force-stop` 后 launcher 会**立刻拉起新进程**，该进程读到的是 cp 之前的旧值并缓存到内存；
   必须把 `force-stop → cp → am start` **串成同一条 adb shell 命令**才能压过竞态
3. 测完删临时文件（`tmp_*` / `shots/_build*.txt` 之类），`shots/` 只留成果图

### 3.6 文档换行/编码口径（跟文档打交道必看）

| 文件 | BOM | 换行 |
|---|---|---|
| `CHANGELOG.md` | **无** | CRLF |
| `README.md` | 有 | CRLF |
| `docs/DEV-SUMMARY.md` | 有 | CRLF |

**修裸 LF 只能用字节遍历**，本环境 `[regex]::Replace($s,"(?<!\r)\n","\r\n")` 不生效：

```powershell
$b = [System.IO.File]::ReadAllBytes($p)
$out = New-Object System.Collections.Generic.List[byte]; $prev = 0
foreach ($x in $b) { if ($x -eq 10 -and $prev -ne 13) { $out.Add(13) }; $out.Add($x); $prev = $x }
[System.IO.File]::WriteAllBytes($p, $out.ToArray())
```

写回时用 `UTF8Encoding($true/$false)` 控制 BOM；`byte[]` **没有** `.Concat` 实例方法。

---

## 4. 代码地图（照着改，别自己另起一套）

155 个 Java 文件 / 约 42,300 行（m202 起含 `data/CityLocator`）。

```
app/src/main/java/cn/aomcarfiled/
├── HomeActivity.java        桌面壳：格子装配、Dock 挂载、负一屏入口、菜单、应用入口圆钮
├── AppDrawerActivity.java   全部应用（自带「给 Dock 选应用」模式 REQ_PICK、自定义图标）
├── SettingsActivity.java    设置页：左栏一级页签 + 右栏两列卡片
├── GardenActivity.java      负一屏：底栏（应用格/导航钮/控制中心/回家上班/音乐卡）装配
├── SelfCheckActivity.java   自检页（m200 拆分后只剩骨架：结果收集 + 渲染 + 列表）
├── CheckDomain.java         自检分域基类（m200 新增）：Sink 接口 + a()/group()/ok()/info()
├── CheckSettings.java       自检·设置域（m200 新增）
├── CheckLayout.java         自检·布局域（m200 新增）
├── CheckTimeMedia.java      自检·时间卡与媒体域（m200 新增）
├── CheckGardenNight.java    自检·负一屏与昼夜域（m200 新增）
├── card/                    卡片外壳（TimeCard / MediaCard …）
├── compat/                  系统兼容层（MapFloat 高德浮窗协议 / AmapShortcut / GlobalActions）
├── data/                    Prefs / AppRepository / 农历 / 天气 / MediaBridge / 夜间模式 …
├── dock/                    Dock 栏：DockMetrics 尺寸口径 / DockStore / DockView / DockMenu
├── garden/                  负一屏自绘组件：GardenView / GardenTone / 控制中心 / 音乐卡 …
├── menu/                    弹出菜单基础设施
├── settings/                Pages（设置页内容分页，1446 行）
├── svc/                     无障碍返回 + 通知监听（歌词 / 媒体来源）
├── ui/                      自绘基础：Ui（色/圆角/像素换算）、Sheet、DotButton、ImagePicker …
└── widget/                  组件实现 + SlotGrid 格子引擎 + LayoutPreset 预设
```

**几个「唯一出口」原则**，破坏它就会出 bug：

- **昼夜配色只在 `garden/GardenTone`**（m184 起）：`card/cardHi/edge/text/textDim/wallText/ink/plate`
  全部按 `Context` 求值，负一屏所有绘制都从这里取色。**不要直接读 `Ui.CARD`/`Ui.NIGHT_CARD`**——
  那是可变静态字段，`applyTheme` 在 Activity 创建之后才刷新，构造器里读会拿到旧值。
  压壁纸的文字用 `wallText/wallTextDim`（不随昼夜，日间改黑会在深色壁纸上消失）。
- **底栏高度基准只在 `GardenMusicCard.artSizePx()`**（m189 起）：导航钮/控制中心/回家上班
  三者的高度都取它（= 行高 − `ART_PAD_DP`×2），保证与左侧应用图标等高。
- **Dock 尺寸口径只在 `dock/DockMetrics`**：`GEARS={44,52,64}`、`GEAR_ICONS={36,44,52}`、
  `thickDp/iconDp/pitchDp`；绘制、设置页文案、面板副标题三处共用。
- **底栏各段位置只在 `data/GardenBarPolicy.compute()`**：顺序 slots→mapBtn→toggles→nav→music，
  返回 Boxes（plateLeft/plateRight/mapBtnLeft/slotsLeft/togglesLeft/navLeft/musicLeft/musicRight）。
  改顺序要同步改 `SelfCheckActivity` 里 `checkGardenBarLayout()` 的缝宽断言。
- **圆角只在 `Ui.RADIUS_DP`**（20dp）。
- **文件选择入口只在 `ui/ImagePicker`**（m200 起）：`pick(activity, kind, multiple, limit, code)`
  三级降级 = `ACTION_OPEN_DOCUMENT` → `ACTION_GET_CONTENT` → 内置 `FilePickerActivity`。
  **不要再用 `queryIntentActivities` 预判可用性**——探测与真正 startActivityForResult 的成败
  在车机上不一致，直接 try/catch 更准。

---

## 5. 协作纪律（用户明确要求）

> **用户提新需求时，先给方案建议（取舍 / 影响面 / 估时），经确认后再写代码。**
> 小 bug 可以直接修，但改完必须说明动了哪里。
> 不要「顺手重构」，不要「猜着做」——拿不准就问。

回复语言：**简体中文**。代码注释也用中文，且注释要写「为什么这么定」，不写「这行在干什么」——
本工程已有注释全是这种风格（例如 `DockMetrics` 里解释为什么图标缩到 36dp 就糊）。

---

## 6. 当前进度与下一步

> 本节是历史归档快照，不代表当前批次。当前版本/批次按§1.1 现查 `app/build.gradle`、`CHANGELOG.md` 头条与 `DEV-SUMMARY.md` 最新节；下方 m148~m202 等区间均为历史记录，不作为当前基线。

- **已完成**：M1~M4 全量；M5.5 HOME 常驻；M5 歌词；M6 外观；M7 发布准备
- **m148~m202 主要工作**：负一屏重构（控制中心长条钮 + 4 格宫格菜单、导航模式切换钮、
  底栏顺序与等高对齐、音乐卡封面/歌名歌手/三键自适应）、昼夜跟随、天气实心矢量图标、
  Dock 三档（小/中/大）、ImagePicker 统一兜底、自检拆域、安装包无损瘦身（WebP）、天气城市自动定位
- **真车待复验**：切主题浮窗完整贴位 / 宽窄档落点 / 负一屏导航真车点击 /
  隐藏态贴地图 / Dock 真车点击手感 / 高德浮窗实挂
- **下一步**：等用户真车测完给新需求
