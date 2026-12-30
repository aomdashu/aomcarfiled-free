param(
    [ValidateSet('debug', 'release')][string]$Mode = 'debug',
    # 2026-11-09 拍板（方案一）：构建默认不再自动覆盖 dist；需要旧行为时显式加 -CopyDist。
    # 定批产物由维护者核对哈希后手动归档进 dist（红壤：dist 不静默覆盖）。
    [switch]$CopyDist
)
$ErrorActionPreference = 'Stop'
$sourceRoot = Split-Path $PSScriptRoot -Parent
# aapt/AGP 不支持中文工程路径；源码留在工作区，只在英文临时目录打包。
$stagingRoot = Join-Path $env:TEMP ('carfiled-' + [guid]::NewGuid().ToString('N'))
if ($stagingRoot -match '[^\x00-\x7F]') { throw 'TEMP 路径含非 ASCII 字符，请使用英文 TEMP 路径' }
New-Item -ItemType Directory -Path $stagingRoot | Out-Null
& robocopy $sourceRoot $stagingRoot /E /XD .git .gradle build shots .shot .font /XF 'build_*.png' /NFL /NDL /NJH /NJS /NP
if ($LASTEXITCODE -ge 8) { throw '构建目录复制失败' }
Push-Location $stagingRoot
try {
    & 'C:\Program Files\Git\bin\bash.exe' -c "bash build_apk.sh $Mode"
    if ($LASTEXITCODE -ne 0) { throw 'APK 构建失败' }
    $apkName = if ($Mode -eq 'release') { 'aomcarfiled-v3.apk' } else { 'aomcarfiled-v3-debug.apk' }
    $distName = if ($Mode -eq 'release') { 'aomcarfiled-v3.apk' } else { 'aomcarfiled-v3-debug.apk' }
    $apkPath = Join-Path $stagingRoot "app\build\outputs\apk\$Mode\$apkName"
    $outputDir = Join-Path $sourceRoot "app\build\outputs\apk\$Mode"
    New-Item -ItemType Directory -Path $outputDir -Force | Out-Null
    Copy-Item -LiteralPath $apkPath -Destination (Join-Path $outputDir $apkName)
    Write-Host "产物: app\build\outputs\apk\$Mode\$apkName"
    Get-FileHash -LiteralPath (Join-Path $outputDir $apkName) -Algorithm SHA256
    if ($CopyDist) {
        New-Item -ItemType Directory -Path (Join-Path $sourceRoot 'dist') -Force | Out-Null
        Copy-Item -LiteralPath $apkPath -Destination (Join-Path $sourceRoot "dist\$distName")
        Write-Host "已拷入 dist\$distName"
    } else {
        Write-Host '未拷入 dist（默认；加 -CopyDist 可恢复自动归档）'
    }
} finally { Pop-Location }
