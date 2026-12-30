# 离线检查跑批（PowerShell 版，等价于 tools/checks/run.sh）
# 本机没有 bash/cygpath，所以这里用 PowerShell 重写；断言与套件清单完全一致。
# 用法：powershell -ExecutionPolicy Bypass -File tools/checks/run.ps1
#
# 路径全部自动探测，不写死任何一台机器的绝对路径（m347 修）：
#   工程根   = 本脚本上两级目录（tools/checks → 工程根），可用 -Root 覆盖
#   JDK      = -JdkBin 参数 > $env:JDK_BIN > $env:JAVA_HOME\bin > 常见 build_env 目录 > PATH
#   android.jar = -AndroidJar 参数 > $env:ANDROID_JAR
#                 > $env:ANDROID_HOME\platforms\android-*\android.jar > 常见 build_env 目录
# 为什么不再写死：原来第 9 行是 $root = "F:\AI开发\DSH\傲桌面-CarFileD"、第 12/13 行是
# AOMMASTER 的 build_env 路径，整包搬到别的机器上连"找不到目录"都要先改脚本，
# 而这份脚本是每批必跑的门禁，门禁跑不起来等于没门禁。

param(
  [string]$Root,
  [string]$JdkBin,
  [string]$AndroidJar
)

$ErrorActionPreference = "Continue"

# ---- 工程根 ----
if (-not $Root) {
  if ($PSScriptRoot) {
    $Root = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
  } else {
    # 以 Get-Content xxx | Invoke-Expression 内联执行时 $PSScriptRoot 是空的，
    # 这时按调用方的当前目录判定（约定：在工程根下执行）。
    $Root = (Get-Location).Path
  }
}
Set-Location $Root

# ---- JDK ----
function Find-JdkBin {
  param([string]$Explicit)
  if ($Explicit -and (Test-Path (Join-Path $Explicit 'javac.exe'))) { return $Explicit }
  if ($Explicit -and (Test-Path (Join-Path $Explicit 'bin\javac.exe'))) { return (Join-Path $Explicit 'bin') }
  if ($env:JDK_BIN -and (Test-Path (Join-Path $env:JDK_BIN 'javac.exe'))) { return $env:JDK_BIN }
  if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME 'bin\javac.exe'))) { return (Join-Path $env:JAVA_HOME 'bin') }
  # 常见 build_env 布局：<某处>/build_env/jdk-*。只探测一层，避免全盘扫描拖慢门禁。
  foreach ($base in @("$env:USERPROFILE\WorkBuddy", "C:\Users\AOMMASTER\WorkBuddy", "C:\build_env")) {
    if (-not (Test-Path $base)) { continue }
    foreach ($be in (Get-ChildItem $base -Directory -ErrorAction SilentlyContinue)) {
      $j = Join-Path $be.FullName 'build_env'
      if (-not (Test-Path $j)) { continue }
      foreach ($d in (Get-ChildItem $j -Directory -Filter 'jdk*' -ErrorAction SilentlyContinue)) {
        if (Test-Path (Join-Path $d.FullName 'bin\javac.exe')) { return (Join-Path $d.FullName 'bin') }
      }
    }
  }
  $cmd = Get-Command javac.exe -ErrorAction SilentlyContinue
  if ($cmd) { return (Split-Path $cmd.Source) }
  return $null
}

# ---- android.jar ----
function Find-AndroidJar {
  param([string]$Explicit)
  if ($Explicit -and (Test-Path $Explicit)) { return $Explicit }
  if ($env:ANDROID_JAR -and (Test-Path $env:ANDROID_JAR)) { return $env:ANDROID_JAR }
  $sdkRoots = @()
  if ($env:ANDROID_HOME) { $sdkRoots += $env:ANDROID_HOME }
  if ($env:ANDROID_SDK_ROOT) { $sdkRoots += $env:ANDROID_SDK_ROOT }
  # 同 JDK：只在 build_env 一层里找 android-sdk
  foreach ($base in @("$env:USERPROFILE\WorkBuddy", "C:\Users\AOMMASTER\WorkBuddy", "C:\build_env")) {
    if (-not (Test-Path $base)) { continue }
    foreach ($be in (Get-ChildItem $base -Directory -ErrorAction SilentlyContinue)) {
      $s = Join-Path $be.FullName 'build_env\android-sdk'
      if (Test-Path $s) { $sdkRoots += $s }
    }
  }
  foreach ($s in $sdkRoots) {
    # 优先 android-33（脚本按 33 写的断言口径），没有就取任意最高版本
    $p33 = Join-Path $s 'platforms\android-33\android.jar'
    if (Test-Path $p33) { return $p33 }
    $plats = Get-ChildItem (Join-Path $s 'platforms') -Directory -ErrorAction SilentlyContinue |
      Sort-Object Name -Descending
    foreach ($p in $plats) {
      $jar = Join-Path $p.FullName 'android.jar'
      if (Test-Path $jar) { return $jar }
    }
  }
  return $null
}

$JDK_BIN = Find-JdkBin -Explicit $JdkBin
$ANDROID_JAR = Find-AndroidJar -Explicit $AndroidJar

if (-not $JDK_BIN) {
  Write-Host "[错误] 找不到 JDK（需要 JDK 17 的 javac）。用 -JdkBin 或环境变量 JDK_BIN / JAVA_HOME 指定。"
  exit 2
}
if (-not $ANDROID_JAR) {
  Write-Host "[错误] 找不到 android.jar。用 -AndroidJar 或环境变量 ANDROID_JAR / ANDROID_HOME 指定。"
  exit 2
}
Write-Host "工程根     = $Root"
Write-Host "JDK        = $JDK_BIN"
Write-Host "android.jar= $ANDROID_JAR"

$OUT = "build/checks"
New-Item -ItemType Directory -Force -Path $OUT, "docs" | Out-Null

# 与 run.sh 的 for SUITE 清单逐项一致
$SUITES = @(
  "LunarCheck","GuardPolicyCheck","RegistryMigrateCheck","LrcCheck","LyricMetaPolicyCheck","AppInfoCheck","PageSwitchOverlapCheck",
  "CardPairSizingCheck","SegmentSizingCheck","WeatherCacheCheck","SpeedFixPolicyCheck",
  "MediaLyricsCheck","LyricLineLayoutCheck","TimeCardSizingCheck","PageMotionPolicyCheck",
  "DayNightPolicyCheck","RuntimeLogCoreCheck","NavLightPolicyCheck","MusicFxCheck",
  "LaunchCoverCheck","MusicStripCheck","MediaSourcePolicyCheck","WeatherIconCodeCheck",
  "MusicLaunchCheck","MediaTransportPolicyCheck","WeatherIconSizingCheck","NavCardBandsCheck",
  "GardenDockAlphaCheck","BigTimeAlphaCheck","MapResizePolicyCheck","WeatherTextPolicyCheck",
  "WeatherHeaderPolicyCheck","GardenBarPolicyCheck","MediaShapeCheck","NavTextBlockCheck",
  "MediaControlsGeometryCheck","NotificationTextPolicyCheck","LyricTimePolicyCheck",
  "NavProtocolP7Check","LocalLrcPolicyCheck","LyricTimelineP3Check","KuwoProtocolCheck",
  "NightSceneCheck",
  "NotificationProgressCheck","PlayButtonCheck","LyricLayoutCheck","MediaRowCoverCheck","BitmapFitCheck","NavColumnReflowCheck","GripSizingCheck","ChromeExitDirectionCheck","ClockStyleCheck","ClockStyleThumbCheck","ClockCenteredLayoutCheck","WeatherFitCheck","KeyMapPolicyCheck","KeyMapInjectCheck","Api23GuardCheck","MediaNarrowCheck","GesturePolicyCheck","StripPolicyCheck","ImmersivePolicyCheck","PrivilegePolicyCheck","RootGateCheck","AutoTaskPolicyCheck","BootListPolicyCheck","NetDiskAccountPolicyCheck","NetDiskProviderPolicyCheck","NetDiskFilePolicyCheck","WallpaperDecodePolicyCheck","WallpaperFolderPolicyCheck","NetDiskPathPolicyCheck","NetDiskDownloadProgressCheck","DockSettingsSplitCheck","ReverseGeoCheck","WeatherFieldsCheck","LyricInkCheck","ButtonTokensCheck","IconGridCheck","SettingsIconsCheck","SettingsTransitionCheck","SceneFrameRateCheck","WallpaperRotateCheck","AccessibilityHealCheck","GardenCruiseCheck","NavReturnHomeCheck","CameraLightCheck","SceneClockCheck","HomeRebuildCheck","ShellTimeoutCheck"
)
# 这几套的被测类 import 了 android.*，编译要挂 android.jar（运行期不碰 Context）。
# GardenBarPolicyCheck 是 m263 之后才需要的：它的被测类 DockMetrics 为了共用
# itemSidePx(Context, float) 新增了 android.content.Context 与 ui.Ui 的 import，
# 纯 javac 不挂 jar 会直接编译失败（不是断言红，是整套跑不起来）。
$NEED_JAR = @("RegistryMigrateCheck", "LrcCheck", "LyricMetaPolicyCheck", "MediaLyricsCheck", "GardenBarPolicyCheck",
              "NavCardBandsCheck", "MediaShapeCheck")

$cpBase = (Resolve-Path $OUT).Path
$rcTotal = 0
$records = New-Object System.Collections.Generic.List[object]

foreach ($suite in $SUITES) {
  Write-Host "== $suite =="
  $log = Join-Path $OUT "$suite.txt"
  # 变量名不能用 $args：那是 PowerShell 的自动变量（当前命令的参数数组），赋值会报
  # 「输入到赋值运算符的对象必须能接受赋值」。原脚本用的就是 $args，靠 Invoke-Expression
  # 内联执行时侥幸没炸，改成脚本文件执行立刻暴露。
  $javacArgs = @("-encoding", "UTF-8", "-d", $OUT, "-sourcepath", "app/src/main/java")
  if ($NEED_JAR -contains $suite) { $javacArgs += @("-classpath", $ANDROID_JAR) }
  $javacArgs += "tools/checks/$suite.java"

  # 编译必须用 cmd 重定向而非 PowerShell 管道，否则 stderr 会混进 stdout 判错
  & "$JDK_BIN/javac.exe" @javacArgs 2>&1 | Out-File -Encoding utf8 $log
  $rc = $LASTEXITCODE

  if ($rc -eq 0) {
    $cp = $cpBase
    if ($NEED_JAR -contains $suite) { $cp = "$cpBase;$ANDROID_JAR" }
    & "$JDK_BIN/java.exe" "-Dfile.encoding=UTF-8" "-cp" $cp $suite 2>&1 |
      Out-File -Encoding utf8 -Append $log
    $rc = $LASTEXITCODE
  }

  Get-Content $log -Encoding utf8 | ForEach-Object { Write-Host $_ }

  $line = (Get-Content $log -Encoding utf8 | Where-Object { $_ -match "^SUMMARY" } | Select-Object -Last 1)
  $key = ($suite -replace "Check$", "").ToLower()
  if (-not $line) {
    $line = "SUMMARY $key 0 1"
    if ($rc -eq 0) { $rc = 1 }
  } elseif ($line -notmatch '^SUMMARY\s+[a-z0-9_]+\s+\d+\s+\d+\s*$') {
    # 格式门禁（m367）：历史上两套检查印成「SUMMARY 10 通过 / 0 失败」，
    # 下面切片转 int 失败 → 整套记录被静默吞掉，台账留下脏记录。
    Write-Host "!! SUMMARY 格式不合法，已记失败: $line"
    $line = "SUMMARY $key 0 1"
    if ($rc -eq 0) { $rc = 1 }
  }
  $p = $line -split "\s+"
  $records.Add([pscustomobject]@{ name = $p[1]; passed = [int]$p[2]; failed = [int]$p[3] })
  if ($rc -ne 0) { $rcTotal = 1 }
}

# ---- 汇总 docs/checks.json ----
$now = (Get-Date).ToString("yyyy-MM-ddTHH:mm:ssK")
$sb = New-Object System.Text.StringBuilder
[void]$sb.AppendLine("{")
[void]$sb.AppendLine('  "generated_at": "' + $now + '",')
[void]$sb.AppendLine('  "suites": [')
$i = 0
foreach ($r in $records) {
  $ok = if ($r.failed -eq 0) { "true" } else { "false" }
  $sep = if ($i -lt $records.Count - 1) { "," } else { "" }
  [void]$sb.AppendLine('    {"name": "' + $r.name + '", "passed": ' + $r.passed + ', "failed": ' + $r.failed + ', "ok": ' + $ok + '}' + $sep)
  $i++
}
[void]$sb.AppendLine("  ],")
$allGreen = if ($rcTotal -eq 0) { "true" } else { "false" }
[void]$sb.AppendLine('  "all_green": ' + $allGreen)
[void]$sb.AppendLine("}")
[System.IO.File]::WriteAllText((Join-Path $Root "docs/checks.json"), $sb.ToString(), (New-Object System.Text.UTF8Encoding($false)))

$totalPassed = ($records | Measure-Object -Property passed -Sum).Sum
$totalFailed = ($records | Measure-Object -Property failed -Sum).Sum
# 套数是比 FAIL 更早的报警信号：编译失败的套会被静默跳过，输出仍然"看起来全绿"。
Write-Host ""
Write-Host ("套数 = {0}（必须等于 {1}，少于它就是有套被跳过）" -f $records.Count, $SUITES.Count)
if ($rcTotal -eq 0) {
  Write-Host ("== 全部通过 ==（{0} 套 / {1} 条，台账已写 docs/checks.json）" -f $records.Count, $totalPassed)
} else {
  Write-Host ("== 存在失败用例 ==（{0} 套 / {1} 通过 {2} 失败）" -f $records.Count, $totalPassed, $totalFailed)
}
if ($records.Count -ne $SUITES.Count) { exit 3 }
exit $rcTotal
