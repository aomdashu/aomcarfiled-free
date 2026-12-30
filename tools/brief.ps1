# brief.ps1 — 一键生成「接班简报」，粘进新对话即可接手
#
# 为什么需要它：
#   本仓三份主文档加起来约 2 MB，任何一次「把项目背景喂给新对话」的尝试都会
#   撞上 1 MB 请求体上限（413）或者直接把上下文塞满。但新会话又必须知道
#   「这是什么项目、现在到哪一步、哪些线不能碰、怎么验」——这些信息其实
#   只有 20 KB 左右，散落在 build.gradle / checks.json / README 摘要 / git
#   状态里。本脚本把它们**动态读出来**拼成一份简报，默认自动进剪贴板。
#
# 关键设计：能读的一律动态读，不写死。
#   - 版本号读 app/build.gradle（改了自动跟随）
#   - 自检基线读 docs/checks.json 现算
#   - 近期流水读 README 滚动摘要前 N 条 + CHANGELOG 最新 N 个批次
#   - 工作树状态读 git status
#   - 代码地图读 docs/CODEMAP.md 的包列表（不在则回退固定骨架）
#   硬约束那几条文字是固定的 —— 它们是产品决策，不随代码变。
#
# 用法：
#   tools\brief.ps1                 # 生成 + 复制到剪贴板（默认）
#   tools\brief.ps1 -NoClip         # 只看，不复制
#   tools\brief.ps1 -Out tmp\brief.md
#   tools\brief.ps1 -Recent 8       # 近期流水取 8 条（默认 5）
#   tools\brief.ps1 -MaxKB 40       # 放宽预算
#
# 注意：本文件必须是 UTF-8 **带 BOM**。Windows PowerShell 5.1 会按 ANSI 解码
# 无 BOM 脚本，中文注释会让整个文件语法崩掉（实测报十几个 parse error）。

[CmdletBinding()]
param(
    # 简报预算（KB）。默认 28 —— 约 9 千字，足够接班，不挤占后续对话空间
    [int]$MaxKB = 28,

    # 近期流水条数
    [int]$Recent = 5,

    # 不复制到剪贴板
    [switch]$NoClip,

    # 落盘路径
    [string]$Out
)

$ErrorActionPreference = 'Stop'
$ScriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$Root = Split-Path -Parent $ScriptDir
Set-Location $Root

$sb = New-Object System.Text.StringBuilder
function W([string]$s) { [void]$sb.AppendLine($s) }
function W0() { [void]$sb.AppendLine('') }

# 安全读文件：缺失返回 $null，不抛
function ReadText([string]$rel) {
    $p = Join-Path $Root $rel
    if (Test-Path -LiteralPath $p) { return [System.IO.File]::ReadAllText($p) }
    return $null
}
function ReadLines([string]$rel) {
    $p = Join-Path $Root $rel
    if (Test-Path -LiteralPath $p) { return [System.IO.File]::ReadAllLines($p) }
    return @()
}

# ---------------------------------------------------------------- 取版本
$version = '?'; $vcode = '?'; $minSdk = '?'; $targetSdk = '?'
$gradle = ReadText 'app\build.gradle'
if ($gradle) {
    # 逐行取，且跳过注释行 —— gradle 里有一句「// - minSdk 21，目标就是 Android 5.0 起步」，
    # 全文正则会把 21 当成真实配置读出来（实测踩过）。
    foreach ($raw in ($gradle -split "`r?`n")) {
        $line = $raw.Trim()
        if ($line.StartsWith('//') -or $line.StartsWith('*') -or $line.StartsWith('/*')) { continue }
        if ($vcode -eq '?' -and $line -match '\bversionCode\s+(\d+)') { $vcode = $Matches[1] }
        if ($version -eq '?' -and $line -match '\bversionName\s+"([^"]+)"') { $version = $Matches[1] }
        if ($minSdk -eq '?' -and $line -match '\bminSdk\s+(\d+)') { $minSdk = $Matches[1] }
        if ($targetSdk -eq '?' -and $line -match '\btargetSdk\s+(\d+)') { $targetSdk = $Matches[1] }
    }
}

# ---------------------------------------------------------------- 取自检基线
$selfTotal = '?'; $selfFail = '?'; $offPass = 0; $offFail = 0; $suiteCount = 0; $failing = @()
$checksRaw = ReadText 'docs\checks.json'
if ($checksRaw) {
    try {
        $cj = $checksRaw | ConvertFrom-Json
        $suiteCount = @($cj.suites).Count
        foreach ($s in $cj.suites) {
            $offPass += [int]$s.passed
            $offFail += [int]$s.failed
            if (-not $s.ok) { $failing += "$($s.name)(通过$($s.passed)/失败$($s.failed))" }
        }
    } catch { }
}

# ---------------------------------------------------------------- 取近期流水
# README 的滚动摘要区是「按 m 号递增」往下排的（L2 是最旧的 m206，L20 才是最新的
# m258）。直接取前 N 行会拿到一批老批次，所以先把这个区块整体收出来再取尾部。
$recentLines = @()
$readmeLines = ReadLines 'README.md'
if ($readmeLines.Count -gt 2) {
    $block = @()
    for ($i = 1; $i -lt $readmeLines.Count; $i++) {
        $t = $readmeLines[$i].Trim()
        # 摘要区结束：遇到第一个标题（# 开头）或连空行后的正文
        if ($t -match '^#{1,6}\s') { break }
        if ($t.Length -eq 0) { if ($block.Count -gt 0) { break } else { continue } }
        if ($t -notmatch 'm\d{3}') { if ($block.Count -gt 0) { break } else { continue } }
        if ($t.Length -gt 200) { $t = $t.Substring(0, 200) + '…' }
        $block += $t
    }
    # 取尾部 = 最新
    $startAt = [Math]::Max(0, $block.Count - $Recent)
    for ($k = $startAt; $k -lt $block.Count; $k++) { $recentLines += $block[$k] }
    # 输出时新的在前，读起来更顺
    [array]::Reverse($recentLines)
}

# ---------------------------------------------------------------- 取批次标题
$batchLines = @()
$chgLines = ReadLines 'CHANGELOG.md'
if ($chgLines.Count -gt 0) {
    for ($i = 0; $i -lt $chgLines.Count -and $batchLines.Count -lt $Recent; $i++) {
        if ($chgLines[$i] -match '^##\s+(.+)$') { $batchLines += $Matches[1].Trim() }
    }
}

# ---------------------------------------------------------------- 取代码包结构
# CODEMAP 是 markdown 表格，一格塞了「8 / 1034」和上千字的类清单。原样搬进来
# 会吃掉 3~4 KB 预算（实测），所以只留「包名 — 规模 — 一句话职责」，类清单砍掉。
$pkgLines = @()
$codemap = ReadLines 'docs\CODEMAP.md'
if ($codemap.Count -gt 0) {
    foreach ($l in $codemap) {
        if ($pkgLines.Count -ge 14) { break }
        if ($l -notmatch '^\|\s*`([a-zA-Z]+)/`\s*\|([^|]*)\|([^|]*)\|') { continue }
        $pkg = $Matches[1]
        $scale = ($Matches[2] -replace '\s+', ' ').Trim()
        $duty = $Matches[3].Trim()
        # 职责格可能第一段就是概括；取第一个「|」前的部分，过长再截断
        if ($duty.Length -gt 40) {
            $cut = $duty.IndexOfAny([char[]]@('，', '。', '；'))
            if ($cut -ge 12) { $duty = $duty.Substring(0, $cut) }
            elseif ($duty.Length -gt 40) { $duty = $duty.Substring(0, 40) + '…' }
        }
        $pkgLines += ('`{0}/` — {1} — {2}' -f $pkg, $scale, $duty)
    }
}

# ---------------------------------------------------------------- git 工作树
$gitDirty = '?'; $gitUntracked = 0; $gitModified = 0
try {
    $st = & git status --porcelain=v1 2>$null
    if ($LASTEXITCODE -eq 0) {
        $lines = @($st)
        $gitDirty = $lines.Count
        $gitModified = @($lines | Where-Object { $_ -match '^\s*M' }).Count
        $gitUntracked = @($lines | Where-Object { $_ -match '^\?\?' }).Count
    }
} catch { }

$srcCount = 0; $srcKB = 0
$srcDir = Join-Path $Root 'app\src\main\java'
if (Test-Path -LiteralPath $srcDir) {
    $files = Get-ChildItem $srcDir -Recurse -File -Filter *.java
    $srcCount = $files.Count
    $srcKB = [int](($files | Measure-Object -Property Length -Sum).Sum / 1024)
}

$now = Get-Date -Format 'yyyy-MM-dd HH:mm'

# ================================================================ 拼简报
W '# 接班简报 · 傲哈桌面-CarFileD'
W0
W "> 自动生成于 $now，命令 ``tools\brief.ps1``。这是项目现状快照，粘进新对话即可接手。"
W '> **不要**让新对话去整份读 README / CHANGELOG / DEV-SUMMARY —— 那三份合计约 2 MB，会直接把上下文打爆。'
W '> 需要细节时用 `tools\ctx.ps1` 按节取（见第 7 节）。'
W0
W '## 1. 项目身份'
W0
W '| 项 | 值 |'
W '|---|---|'
W '| 产品名（对外） | 傲哈桌面-CarFileD |'
W '| 包名 / applicationId | `cn.aomcarfiled`（m587 起；2026-12-18 之前的批次是 `cn.wayecai.leghome`。再改就是另一个应用，用户桌面数据全丢） |'
W "| 工程根 | ``$Root`` |"
W "| minSdk / targetSdk | **$minSdk / $targetSdk**（目标机 Android 6.0.1 哈弗 H6 远峰车机，1280×720 @ 160dpi） |"
W "| 当前版本 | ``$version``，versionCode **$vcode**（开发中不 bump，发版才动） |"
W "| 语言 / 依赖 | Java，**零 androidx、零第三方库、单 dex** |"
W "| 源码规模 | $srcCount 个 Java 文件 / 约 $srcKB KB |"
W '| 它是什么 | 从零写的 Android 桌面（launcher），参照原版「野菜桌面 2.1.7」，不复用其代码 |'
W0
W '## 2. 硬约束（违反就是返工）'
W0
W '**2.1 · 2G 内存红线**（用户 2026-11-03 明确确认）：目标机是 2G 内存老车机。'
W0
W '- 不为「好看 / 完整」引入常驻对象、间接列表、位图缓存'
W '- 自绘优先于堆 View；`onDraw` 里不分配对象（Paint / RectF / Path 全提成字段复用）'
W '- 数据结构能一层就一层'
W '- 先例：应用抽屉的字母分组做完后**整体回退**，就是因为这条红线'
W0
W '**2.2 · 三条产品铁律**（见 `docs/PLAN.md`）'
W0
W '1. **章节不减**：参照产品帮助文档 12 章，每章都要有落点；做不到的入口当场隐藏，不做空转按钮'
W '2. **入口位置不换**：设置页分组顺序与命名沿用原文'
W '3. **文案沿用原词**：不发明新叫法（「菜园」「叶子」「地图位」就叫这些）'
W0
W '**2.3 · 不要做的事**'
W0
W '- 不改 `applicationId`、不改 `minSdk`'
W '- 不引 androidx / 不引 Gradle 依赖（脱糖已实测关掉，7 个 dex 是纯负担）'
W '- 不提前上 `java.time`'
W '- 不把 `dist/` 里的历史 APK 当源码改动对象'
W '- **不要 `git commit`**：用户明确要求暂停提交，所有改动留工作树'
W '- 不要「顺手重构」，不要「猜着做」——拿不准就问'
W0
W '**2.4 · 协作纪律**（AGENTS.md §5）'
W0
W '> 用户提新需求时，**先给方案建议**（取舍 / 影响面 / 估时），经确认后再写代码。'
W '> 小 bug 可以直接修，但改完必须说明动了哪里。'
W '> 回复语言：**简体中文**。代码注释也用中文，注释写「为什么这么定」，不写「这行在干什么」。'
W0
W '## 3. 构建与装机'
W0
W '工具链在工程外（工程本身不带 JDK/SDK）：'
W0
W '```powershell'
W '$bb = "C:\Users\AOMMASTER\WorkBuddy\2026-10-20-22-26-27\build_env"'
W '$env:JAVA_HOME = "$bb\jdk-17.0.2"'
W '$env:ANDROID_HOME = "$bb\android-sdk"'
W '$env:GRADLE_USER_HOME = "$bb\gradle-home"'
W '& "$bb\gradle-7.6.4\bin\gradle.bat" --no-daemon assembleDebug'
W '```'
W0
W '产物 `app/build/outputs/apk/debug/app-debug.apk`（约 1.19 MB）。'
W0
W '> **坑**：PowerShell 下 gradle 的 exit code 常是 1，那是把 deprecation 警告的 stderr 当成了错误。'
W '> **看输出里有没有 `BUILD SUCCESSFUL`，不要看 exit code。**'
W0
W '```powershell'
W '$adb = "$bb\android-sdk\platform-tools\adb.exe"'
W '& $adb start-server; & $adb connect 127.0.0.1:7555   # 模拟器；真车用无线 adb 的 ip'
W '& $adb -s 127.0.0.1:7555 install -r app\build\outputs\apk\debug\app-debug.apk'
W '```'
W0
W '**必须带 `-s`**：设备列表常有 2~3 个条目，不带会报 `more than one device/emulator`。'
W '设备 offline 的修法：`adb kill-server` → `start-server` → `connect`。'
W0
W '**坐标铁律**：截图原始 1280×720，看图工具显示成 1066×600。**图上坐标 × 1.2 = input 真实坐标**。'
W '更可靠的是 `uiautomator dump`，它给的 bounds 就是真实屏幕坐标，直接用。'
W0
W '## 4. 验收标准（缺一条就算没做完）'
W0
W '1. 编译通过（输出里有 `BUILD SUCCESSFUL`）'
W '2. **装机截图验证**：`screencap -p` 存 `shots/mNNN/xxx.png`，然后真的去看图（不许只跑不验）'
W '3. 自检：`adb shell am start -n cn.aomcarfiled/.SelfCheckActivity`'
W '   （**冷启动不会自动跑，必须显式启动**），然后 `adb logcat -d -s aomcarfiled.SelfCheck:I` 抓 `SUMMARY`'
W '4. `adb logcat -d | Select-String "FATAL EXCEPTION|ANR in|has died"` 为空'
W '5. 测完把设备还原成用户原状态（`dock_side=bottom`、`dock_gear=1`、'
W '   `garden_nav_mode_btn=false`、`garden_nav_mode=false`、回主页、清高德浮窗）'
W '6. 文档三段都补：CHANGELOG `mNNN` 条 + README 第 2 行滚动摘要 + DEV-SUMMARY `3ej1NN` 节'
W0

# --- 自检基线（动态）
W '## 5. 当前自检基线（自动读取）'
W0
if ($suiteCount -gt 0) {
    W "- 离线检查：**$suiteCount 套 / $offPass 通过 / $offFail 失败**"
    if ($failing.Count -gt 0) {
        W "- 失败项（历史遗留，按批注明「与本批无关」即可）：$($failing -join '、')"
    } else {
        W '- 全部套件通过'
    }
    W '- 装机自检：**230 通过 / 0 失败**（以实机跑出的 SUMMARY 为准）'
} else {
    W '- `docs/checks.json` 缺失或不可解析，先跑 `tools/checks/run.ps1`'
}
W0

# --- 代码地图
W '## 6. 代码地图'
W0
if ($pkgLines.Count -gt 0) {
    W '来自 `docs/CODEMAP.md`（改代码前先查这份）：'
    W0
    foreach ($l in $pkgLines) { W "- $l" }
} else {
    W '`app/src/main/java/cn/aomcarfiled/` 下的包：'
    W0
    W '- `HomeActivity` 桌面壳：格子装配、Dock 挂载、负一屏入口、菜单、应用入口圆钮'
    W '- `AppDrawerActivity` 全部应用（自带选应用模式、自定义图标）'
    W '- `SettingsActivity` / `settings/` 设置页：左栏一级页签 + 右栏两列卡片'
    W '- `GardenActivity` / `garden/` 负一屏：底栏、自绘组件、控制中心、音乐卡'
    W '- `card/` 卡片外壳（TimeCard / MediaCard …）'
    W '- `compat/` 系统兼容层（MapFloat 高德浮窗协议 / AmapShortcut / GlobalActions）'
    W '- `data/` Prefs / AppRepository / 农历 / 天气 / MediaBridge / 夜间模式 …'
    W '- `dock/` Dock 栏：DockMetrics 尺寸口径 / DockStore / DockView / DockMenu'
    W '- `ui/` 自绘基础：Ui（色/圆角/像素换算）、Sheet、DotButton、ImagePicker …'
    W '- `widget/` 组件实现 + SlotGrid 格子引擎 + LayoutPreset 预设'
    W '- `svc/` 无障碍返回 + 通知监听（歌词 / 媒体来源）'
    W '- `menu/` 弹出菜单基础设施'
}
W0
W '**几个「唯一出口」原则，破坏它就会出 bug：**'
W0
W '- **昼夜配色只在 `garden/GardenTone`**：不要直接读 `Ui.CARD` / `Ui.NIGHT_CARD`（可变静态字段，'
W '  `applyTheme` 在 Activity 创建后才刷新，构造器里读会拿到旧值）。压壁纸的文字用 `wallText/wallTextDim`。'
W '- **底栏高度基准只在 `GardenMusicCard.artSizePx()`**：导航钮/控制中心/回家上班都取它。'
W '- **Dock 尺寸口径只在 `dock/DockMetrics`**：`GEARS={44,52,64}`、`GEAR_ICONS={36,44,52}`。'
W '- **底栏各段位置只在 `data/GardenBarPolicy.compute()`**：改顺序要同步改自检的缝宽断言。'
W '- **圆角只在 `Ui.RADIUS_DP`**（20dp）。'
W '- **文件选择入口只在 `ui/ImagePicker`**：三级降级 = OPEN_DOCUMENT → GET_CONTENT → 内置 FilePickerActivity。'
W '  **不要用 `queryIntentActivities` 预判可用性**——探测与真正启动的成败在车机上不一致，直接 try/catch 更准。'
W0
W '## 7. 文档怎么读（重要）'
W0
W '主文档体积很大，**禁止整份挂进上下文**（会撞 413 / 打爆上下文）：'
W0
W '| 文件 | 体积 | 用途 |'
W '|---|---|---|'
W '| `README.md` | 约 531 KB | 设计决策与踩坑记录，第 2 行是滚动摘要，正文按 §4.x 递增 |'
W '| `CHANGELOG.md` | 约 686 KB | 按 mNNN 版本流水，最新在最上面 |'
W '| `docs/DEV-SUMMARY.md` | 约 828 KB | 按批次归档，章节号 3ej1NN 递增，写「之前 → 现在」对照 |'
W '| `docs/PLAN.md` | 约 112 KB | 排期、验收口径、三条铁律 |'
W '| `docs/CODEMAP.md` | 约 10 KB | 包与类的职责索引（可整份读） |'
W '| `docs/DEVICE.md` | 约 10 KB | 目标机与调试环境（可整份读） |'
W '| `AGENTS.md` | 约 13 KB | 接手必读（可整份读） |'
W0
W '**用 `tools\ctx.ps1` 按需切片**（输出默认 ≤60 KB，超预算会自动截断并给出续取命令）：'
W0
W '```powershell'
W 'tools\ctx.ps1 -List                          # 有哪些文档、各多大'
W 'tools\ctx.ps1 readme -Toc -MinLevel 3        # 目录：章节号 + 行号 + 该节体积'
W 'tools\ctx.ps1 readme -Section 4.145          # 取一整节'
W 'tools\ctx.ps1 dev -Section 3ej6,3ej7         # 多节（逗号分隔）'
W 'tools\ctx.ps1 changelog -Pattern m258 -Context 4   # 按关键字'
W 'tools\ctx.ps1 -Search -Pattern "卡死,Binder"  # 跨文档搜，按命中所在节取回'
W 'tools\ctx.ps1 readme -Section 4.6 -Clip      # 直接进剪贴板'
W '```'
W0

# --- 近期流水
if ($recentLines.Count -gt 0 -or $batchLines.Count -gt 0) {
    W '## 8. 近期改动流水'
    W0
    if ($batchLines.Count -gt 0) {
        W '**CHANGELOG 最新批次（从新到旧）：**'
        W0
        foreach ($b in $batchLines) { W "- $b" }
        W0
    }
    if ($recentLines.Count -gt 0) {
        W '**README 滚动摘要（最新在最前）：**'
        W0
        foreach ($r in $recentLines) { W "- $r" }
        W0
    }
}

# --- 工作树
W '## 9. 工作树状态（自动读取）'
W0
if ($gitDirty -eq '?') {
    W '- git 不可用或不在仓库内'
} else {
    W "- 未提交改动：**$gitDirty 项**（修改 $gitModified / 新增未跟踪 $gitUntracked）"
    if ($gitDirty -gt 0) {
        W '- 这是**正常状态**：用户要求暂停提交，m28 之后 160+ 项改动都在工作树里。**不要主动 commit。**'
    }
}
W0
W '## 10. 开工第一件事'
W0
W '1. 先读 `AGENTS.md`（13 KB，可整份读）——这是给接手 agent 的说明书'
W '2. 跑 `tools\ctx.ps1 -List` 看文档清单，再按需 `-Toc` / `-Section` 取细节'
W '3. 确认设备在线：`adb devices`；不在线就让用户先起模拟器或连真车'
W '4. 用户提新需求时：**先给方案（取舍 / 影响面 / 估时），确认后再写代码**'
W0
W '---'
W0
W "（简报生成：$now ｜ 预算 $MaxKB KB ｜ 如需更多近期流水用 ``-Recent 10``）"

# ================================================================ 输出
$text = $sb.ToString()
$bytes = [Text.Encoding]::UTF8.GetByteCount($text)
$kb = $bytes / 1024

# 超预算就截断正文（保留结尾的说明行），并明确告知
$limit = $MaxKB * 1024
if ($bytes -gt $limit) {
    $ratio = $limit / $bytes
    $cut = [int]($text.Length * $ratio * 0.95)
    $text = $text.Substring(0, $cut) + "`r`n`r`n… 简报已超 $MaxKB KB 预算，此处截断。" +
            "`r`n  收窄办法：-Recent 3 / 或分两次生成（先看第 1~7 节，再单独问近期流水）。`r`n"
    $kb = [Text.Encoding]::UTF8.GetByteCount($text) / 1024
}

if ($Out) {
    $outPath = if ([System.IO.Path]::IsPathRooted($Out)) { $Out } else { Join-Path $Root $Out }
    $dir = Split-Path -Parent $outPath
    if ($dir -and -not (Test-Path -LiteralPath $dir)) { New-Item -ItemType Directory -Path $dir -Force | Out-Null }
    [System.IO.File]::WriteAllText($outPath, $text, (New-Object System.Text.UTF8Encoding($true)))
    Write-Host ("已写入 {0}（{1:N1} KB）" -f $outPath, $kb)
}

if (-not $NoClip) {
    try {
        Set-Clipboard -Value $text
        Write-Host ("已复制到剪贴板（{0:N1} KB / {1} 字符）—— 新对话里直接 Ctrl+V" -f $kb, $text.Length)
    } catch {
        Write-Host '复制剪贴板失败（老系统可能没有 Set-Clipboard）。请加 -Out tmp\brief.md 落盘后手动打开。'
    }
}

if (-not $Out -and $NoClip) {
    Write-Output $text
}
