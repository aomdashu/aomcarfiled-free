param(
    [string]$Adb = 'C:\Users\AOMMASTER\WorkBuddy\2026-10-20-22-26-27\build_env\android-sdk\platform-tools\adb.exe',
    [string]$Serial = '127.0.0.1:7555',
    [string]$RunTag = '3bv'
)
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path (Split-Path $PSScriptRoot -Parent) -Parent
Set-Location -LiteralPath $projectRoot
$pkg = 'cn.aomcarfiled'
$utf8 = New-Object Text.UTF8Encoding($false)
function Adb-Run([string[]]$Arguments) {
    $result = & $Adb -s $Serial @Arguments
    if ($LASTEXITCODE -ne 0) { throw "adb 操作失败：$($Arguments -join ' ')" }
    return $result
}
function Set-Preference($doc, $type, $key, $value) {
    $old = $doc.map.SelectSingleNode("*[@name='$key']")
    if ($old) { [void]$doc.map.RemoveChild($old) }
    $node = $doc.CreateElement($type)
    $node.SetAttribute('name', $key)
    if ($type -eq 'string') { $node.InnerText = $value }
    else { $node.SetAttribute('value', $value) }
    [void]$doc.map.AppendChild($node)
}
function Restart-Home {
    Adb-Run @('shell','am','start','-W','-n',"$pkg/.HomeActivity") | Out-Null
    Start-Sleep -Milliseconds 900
}
function Write-Preferences($text) {
    Adb-Run @('shell','am','force-stop',$pkg) | Out-Null
    [IO.File]::WriteAllText((Join-Path $projectRoot 'build/device-layout-prefs.xml'), $text, $utf8)
    Adb-Run @('push','build/device-layout-prefs.xml','/data/local/tmp/device-layout-prefs.xml') | Out-Null
    Adb-Run @('shell','run-as',$pkg,'sh','-c',"'cat /data/local/tmp/device-layout-prefs.xml > shared_prefs/legacy_home.xml'") | Out-Null
    Restart-Home
}
function Read-Geometry {
    $tree = (Adb-Run @('shell','dumpsys','activity','top')) -join "`n"
    for($attempt=0; $attempt -lt 8 -and $tree -notmatch '\.widget\.SlotGrid\{'; $attempt++) {
        Start-Sleep -Milliseconds 300
        $tree = (Adb-Run @('shell','dumpsys','activity','top')) -join "`n"
    }
    $rects = @()
    foreach($line in ($tree -split "`n")) {
        if ($line -match 'cn\.wayecai\.leghome\.widget\.(MapSlotView|WidgetHost)\{.*? (-?\d+),(-?\d+)-(-?\d+),(-?\d+)\}') {
            $rects += [pscustomobject]@{
                kind=$Matches[1]; left=[int]$Matches[2]; top=[int]$Matches[3]
                right=[int]$Matches[4]; bottom=[int]$Matches[5]
            }
        }
    }
    return [pscustomobject]@{ tree=$tree; rects=$rects }
}
function Save-Shot($label) {
    Adb-Run @('shell','screencap','-p','/sdcard/device-layout.png') | Out-Null
    Adb-Run @('pull','/sdcard/device-layout.png',"shots/$RunTag-$label.png") | Out-Null
}

# 3ce 修复：时间卡净高下限由密度换算，不再硬编码 105px。
# App 侧 TimeCard.java:289 用 Math.max(1.75f, density) 钳位，与这里同口径；
# m354 下限 44→64dp（删除极矮卡），本机 240dpi 钳到 1.75 后 64dp = 112px。
# 历史 105px 阈值会把合法的简档位误判为“净高不足”。
$densityLine = (Adb-Run @('shell','wm','density')) -join ' '
$effDensity = 1.75
if ($densityLine -match 'Override density:\s*(\d+)') { $effDensity = [double]$Matches[1] / 160.0 }
elseif ($densityLine -match 'Physical density:\s*(\d+)') { $effDensity = [double]$Matches[1] / 160.0 }
$effDensity = [Math]::Max(1.75, $effDensity)  # 与 TimeCard.java:289 钳位同口径
# 与 TimeCardSizing.compute 的门槛同式（height < MIN_HEIGHT_DP * density 判非法）；显示值取整仅用于报告。
$timeMinPx = [int][Math]::Floor(64.0 * $effDensity) # TimeCardSizing.MIN_HEIGHT_DP = 64dp（m354 删除极矮卡）

# 真实事件回归必须还原用户配置，失败也走 finally；不通过清应用数据获得“干净状态”。
$original = (Adb-Run @('shell','run-as',$pkg,'cat','shared_prefs/legacy_home.xml')) -join "`n"
[void][xml]$original
[IO.File]::WriteAllText((Join-Path $projectRoot 'build/device-layout-original.xml'),$original,$utf8)
$records = @()
try {
    foreach($id in @('duo','split','thirds','dash')) {
        [xml]$doc = $original
        Set-Preference $doc 'string' 'widgets' 'time,sys,media,nav,apps'
        Set-Preference $doc 'string' 'layout_preset_l' $id
        Set-Preference $doc 'boolean' 'portrait_follow' 'true'
        Set-Preference $doc 'boolean' 'layout_flip_l' 'false'
        Set-Preference $doc 'float' 'layout_ratio_l' '0.56'
        Set-Preference $doc 'string' 'dock_side' 'left'
        foreach($key in @('split_row_w_l','slot_trim_l')) {
            $old = $doc.map.SelectSingleNode("*[@name='$key']")
            if($old) { [void]$doc.map.RemoveChild($old) }
        }
        Write-Preferences $doc.OuterXml
        $before = Read-Geometry
        [IO.File]::WriteAllText((Join-Path $projectRoot "shots/$RunTag-$id-tree.txt"),$before.tree,$utf8)
        # m89：只剩四套版式，其中 dash（仪表盘）没有地图位。
        $hasMap = if ($id -eq 'dash') { 0 } else { 1 }
        if (@($before.rects | Where-Object kind -eq 'MapSlotView').Count -ne [int]$hasMap) { throw "$id 地图数量错误" }
        $hosts = @($before.rects | Where-Object kind -eq 'WidgetHost')
        foreach($r in $before.rects) {
            if($r.right -le $r.left -or $r.bottom -le $r.top) { throw "$id 存在未布局卡片" }
        }
        $keys = @($hosts | ForEach-Object { "$($_.left),$($_.top),$($_.right),$($_.bottom)" })
        if(@($keys | Select-Object -Unique).Count -ne $hosts.Count) { throw "$id 卡片槽位重复" }
        if($id -in @('duo','split','thirds','dash')) {
            if($before.tree -notmatch '\.card\.MediaCard\{') { throw "$id 缺少音乐卡" }
        }
        if($before.tree -match '\.card\.TimeCard\{[^\r\n]*? \d+,(\d+)-\d+,(\d+)\}') {
            $timeHeight=[int]$Matches[2]-[int]$Matches[1]
            if($timeHeight -gt 0 -and $timeHeight -lt $timeMinPx) { throw "$id 时间卡净高不足简档：$timeHeight px（下限 $($timeMinPx) px @ density $($effDensity)）" }
        }
        Save-Shot "$id-default"
        [IO.File]::WriteAllText((Join-Path $projectRoot "shots/$RunTag-$id-tree.txt"),$before.tree,$utf8)
        $drag = $null
        if($id -eq 'duo') {
            $ordered = @($before.rects | Sort-Object left)
            # 固定左侧 Dock；从实际 View 边界求白条中心，避免把手势落在卡片内。
            if($before.tree -notmatch '\.widget\.SlotGrid\{[^\r\n]*? \d+,\d+-(\d+),\d+\}') { throw '无法确定格子区域宽度' }
            $originX = 1280 - [int]$Matches[1]
            $x = $originX + [int](($ordered[0].right + $ordered[1].left) / 2)
            $y = [int](($ordered[0].top + $ordered[0].bottom) / 2)
            Adb-Run @('shell','input','swipe',"$x","$y","$($x+70)","$y",'180') | Out-Null
            Start-Sleep -Milliseconds 300
            $after = Read-Geometry
            if($after.tree -notmatch '\.HomeActivity') { throw "$id 拖动后桌面退出" }
            if($after.rects.Count -ne $before.rects.Count) { throw "$id 拖动后卡片数量改变" }
            if($after.rects[0].right -eq $before.rects[0].right) { throw "$id 白条未改变几何" }
            $drag = $after.rects
            Save-Shot "$id-dragged"
        }
        $records += [pscustomobject]@{ preset=$id; passed=$true; before=$before.rects; dragged=$drag }
    }
} finally {
    Write-Preferences $original
    $restored = (Adb-Run @('shell','run-as',$pkg,'cat','shared_prefs/legacy_home.xml')) -join "`n"
    [xml]$a=$original; [xml]$b=$restored
    # 3ce 修复：生命周期键（开机任务事件）在重启 Home 时会被 BootTaskRunner 按当前
    # boot_id 重建，属运行时字段而非静态用户配置，参与还原核对会产生非零差异误报。
    $lcKeys = @('boot_tasks_event_json')
    $left=@($a.map.ChildNodes | Where-Object { $lcKeys -notcontains $_.name } | ForEach-Object { "$($_.name)|$($_.OuterXml)" } | Sort-Object)
    $right=@($b.map.ChildNodes | Where-Object { $lcKeys -notcontains $_.name } | ForEach-Object { "$($_.name)|$($_.OuterXml)" } | Sort-Object)
    $diff=@(Compare-Object $left $right)
    $records += [pscustomobject]@{ restored=($diff.Count -eq 0); differences=$diff.Count }
    [IO.File]::WriteAllText((Join-Path $projectRoot "shots/$RunTag-layout-regression.json"),($records | ConvertTo-Json -Depth 6),$utf8)
    Adb-Run @('shell','rm','-f','/data/local/tmp/device-layout-prefs.xml','/sdcard/device-layout.png') | Out-Null
    Remove-Item -LiteralPath (Join-Path $projectRoot 'build/device-layout-prefs.xml') -ErrorAction SilentlyContinue
    if($diff.Count -gt 0) { throw '设备配置未完整还原，请检查 build/device-layout-original.xml' }
}
$records | ConvertTo-Json -Depth 6
