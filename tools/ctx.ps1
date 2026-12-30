# ctx.ps1 — 文档上下文切片器（治 413 / 上下文爆量）
#
# 为什么需要它：
#   本仓 README(531KB) / CHANGELOG(686KB) / DEV-SUMMARY(828KB) 三份加起来约 2 MB。
#   任何 AI IDE（Trae / Cursor / Cline）把其中一份挂进上下文，请求体就超过多数
#   反代的 client_max_body_size 默认值 1 MB，网关回 413 + HTML 错误页，客户端按
#   JSON 解析 HTML 就报 `invalid character 'R' looking for beginning of value`。
#   根治不是调大限额（那只是往后挪墙），而是「按需切片」：要哪节给哪节，
#   单次输出默认 ≤60 KB，几十轮对话也不会累积到爆。
#
# 用法（在工程根执行，pwsh 7 或 Windows PowerShell 5.1 均可）：
#   tools\ctx.ps1 -List                          # 列出可切片文档与体积
#   tools\ctx.ps1 readme -Toc                    # 目录（章节号 + 行号 + 该节字节数）
#   tools\ctx.ps1 readme -Toc -MinLevel 2        # 只看大章
#   tools\ctx.ps1 readme -Section 4.145          # 取一整节（到下一个同级标题）
#   tools\ctx.ps1 dev -Section 3ej6,3ej7         # 一次取多节
#   tools\ctx.ps1 changelog -Pattern m258        # 命中行 ± 上下文
#   tools\ctx.ps1 changelog -Pattern m25[0-8] -Context 8
#   tools\ctx.ps1 readme -Start 2976 -End 3020   # 按行号区间
#   tools\ctx.ps1 -Search "413,卡死"             # 跨全部文档搜，按节取回
#   tools\ctx.ps1 readme -Section 4.6 -Out tmp\ctx_readme_46.txt   # 落盘再挂
#   tools\ctx.ps1 readme -Section 4.6 -LineNumbers                # 带行号，便于追问
#
# 约定：
#   1. 不加选择器时，只有「文件本身 ≤ MaxKB」才整份输出；超限一律报错并提示用
#      选择器。这是为了防止有人手滑 `ctx.ps1 readme` 把 531KB 直接灌进对话。
#   2. 输出超预算就截断并写明「还剩多少行」，可按提示用 -Start 续取。
#   3. -Out 落盘用 UTF-8 无 BOM，方便直接粘贴；不落盘则打 stdout。

[CmdletBinding()]
param(
    # 文档别名或路径：readme / changelog / dev / plan / codemap / device / agents / checklist
    [Parameter(Position = 0)]
    [string[]]$File,

    # 章节选择器，按标题文本做字面匹配（4.145 / 3ej6 / m258 均可）
    [string[]]$Section,

    # 关键字正则，取命中行前后 -Context 行
    [string[]]$Pattern,

    # -Pattern 的上下文行数
    [int]$Context = 4,

    # 行号区间（1 基，含两端）
    [int]$Start = 0,
    [int]$End = 0,

    # 单次输出预算（KB）。超过就截断 —— 这是防 413 的硬闸
    [int]$MaxKB = 60,

    # 落盘路径；不填则打 stdout
    [string]$Out,

    # 同时复制到剪贴板（切片→粘贴进 IDE 这条链路最省事）
    [switch]$Clip,

    # 只列目录（章节号 + 行号 + 该节字节数）
    [switch]$Toc,
    [int]$MinLevel = 2,
    [int]$MaxLevel = 4,

    # 跨全部文档按关键字搜，按「命中所在节」取回
    [switch]$Search,

    # 列出可切片文档
    [switch]$List,

    # 输出带行号
    [switch]$LineNumbers
)

$ErrorActionPreference = 'Stop'
$ScriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$RepoRoot = Split-Path -Parent $ScriptDir

# 逗号归一：`-File` 方式调用时（IDE/批处理/命令行都这么调）"a,b" 是**一个**字符串，
# 不会被拆成数组，于是 -Section "m258,m257" 会去找标题里含逗号的节、必然落空。
# 这里把每个元素再按逗号/分号拆一遍，两种写法都成立。
function Split-Multi {
    param([string[]]$Values)
    if (-not $Values) { return @() }
    $out = New-Object System.Collections.Generic.List[string]
    foreach ($v in $Values) {
        if ($null -eq $v) { continue }
        foreach ($piece in ($v -split '[,;]')) {
            $t = $piece.Trim()
            if ($t.Length -gt 0) { [void]$out.Add($t) }
        }
    }
    return $out.ToArray()
}

$File = Split-Multi $File
$Section = Split-Multi $Section
$Pattern = Split-Multi $Pattern
if ($Search -and $Pattern.Count -eq 0) { throw '-Search 需要 -Pattern（可逗号分隔多个正则）' }

# 别名表：这才是「日常真正要读的东西」。其余交接文档按路径传。
$Known = [ordered]@{
    'readme'    = 'README.md'
    'changelog' = 'CHANGELOG.md'
    'dev'       = 'docs\DEV-SUMMARY.md'
    'plan'      = 'docs\PLAN.md'
    'codemap'   = 'docs\CODEMAP.md'
    'device'    = 'docs\DEVICE.md'
    'agents'    = 'AGENTS.md'
    'checklist' = 'docs\真车复验清单-m206.md'
    'perf'      = 'docs\perf\PERF.md'
}

function Get-DocPath {
    param([string]$Name)
    if ([string]::IsNullOrWhiteSpace($Name)) { throw '文档名为空' }
    $key = $Name.ToLowerInvariant()
    if ($Known.Contains($key)) { return (Join-Path $RepoRoot $Known[$key]) }
    if (Test-Path -LiteralPath $Name) { return (Resolve-Path -LiteralPath $Name).ProviderPath }
    $candidate = Join-Path $RepoRoot $Name
    if (Test-Path -LiteralPath $candidate) { return (Resolve-Path -LiteralPath $candidate).ProviderPath }
    throw "找不到文档：$Name（可用别名：$($Known.Keys -join ' / ')）"
}

# 标题层级：0 = 不是标题。行首 1~6 个 # 加空白才算，代码块里的 # 注释不会误判
# （本仓 md 代码块内的 # 都在反引号围栏里，行首就是 # 的情况没有出现过）。
function Get-HeadingLevel {
    param([string]$Line)
    if ($Line -notmatch '^(#{1,6})\s') { return 0 }
    return $Matches[1].Length
}

function Get-HeadingText {
    param([string]$Line)
    return ($Line -replace '^#{1,6}\s+', '').Trim()
}

# 单节字节数：按 UTF-8 计，中文一字 3 字节。只有算对了才知道「这一节挂不挂得起」。
function Get-SectionBytes {
    param([string[]]$Lines, [int]$From, [int]$To)
    $bytes = 0
    for ($i = $From; $i -le $To; $i++) { $bytes += [Text.Encoding]::UTF8.GetByteCount($Lines[$i]) + 2 }
    return $bytes
}

# 每行字节的前缀和：prefix[i] = 第 0..i-1 行的字节合计。
# 目录模式要算几百节的体积，逐节 Get-SectionBytes 是 O(n²)（实测 README 一节就要
# 扫 4643 行 ×301 次，直接把命令拖到两分钟以上）。有了前缀和，任一区间 O(1)。
function Get-BytePrefix {
    param([string[]]$Lines)
    $prefix = New-Object int[] ($Lines.Count + 1)
    $acc = 0
    for ($i = 0; $i -lt $Lines.Count; $i++) {
        $prefix[$i] = $acc
        $acc += [Text.Encoding]::UTF8.GetByteCount($Lines[$i]) + 2
    }
    $prefix[$Lines.Count] = $acc
    return $prefix
}

function Get-RangeBytes {
    param([int[]]$Prefix, [int]$From, [int]$To)
    if ($To -lt $From) { return 0 }
    return $Prefix[$To + 1] - $Prefix[$From]
}

# 一次扫出全部标题及其「下一同级或更高级标题」的终点。
# 单调栈：从下往上一旦遇到层级 ≤ 自己，就是自己的终点；栈里比自己深的节点全部结账。
function Get-HeadingIndex {
    param([string[]]$Lines)
    $list = New-Object System.Collections.ArrayList
    for ($i = 0; $i -lt $Lines.Count; $i++) {
        $lvl = Get-HeadingLevel $Lines[$i]
        if ($lvl -gt 0) {
            [void]$list.Add([pscustomobject]@{ Index = $i; Level = $lvl; Text = (Get-HeadingText $Lines[$i]); End = ($Lines.Count - 1) })
        }
    }
    $stack = New-Object System.Collections.ArrayList
    for ($k = 0; $k -lt $list.Count; $k++) {
        $cur = $list[$k]
        # 必须 >= 而不是 >：同级标题也是「本节到此为止」。写成 > 时同级标题不结账，
        # 该节终点会一直拖到文件末尾（README §4.145 就这样算出 237.7 KB）。
        while ($stack.Count -gt 0) {
            $top = $stack[$stack.Count - 1]
            if ($list[$top].Level -ge $cur.Level) {
                $list[$top].End = $cur.Index - 1
                [void]$stack.RemoveAt($stack.Count - 1)
            } else { break }
        }
        [void]$stack.Add($k)
    }
    return $list
}

function Format-KB {
    param([int]$Bytes)
    return ('{0,7:N1} KB' -f ($Bytes / 1024))
}

# 找一节：标题含 Selector 的第一处，终点取标题索引里已算好的 End（同级或更高级为止）。
# 传入标题索引则 O(log n)，不传就现扫一遍（-Section 单次调用代价可忽略）。
function Get-SectionRange {
    param([string[]]$Lines, [string]$Selector, $HeadingIndex)
    if (-not $HeadingIndex) { $HeadingIndex = Get-HeadingIndex -Lines $Lines }
    foreach ($h in $HeadingIndex) {
        if ($h.Text -like "*$Selector*") {
            return [pscustomobject]@{ Start = $h.Index; End = $h.End; Heading = $Lines[$h.Index] }
        }
    }
    return $null
}

# 关键字命中区间，相邻/重叠合并，避免同一段被切碎成十几块。
function Get-PatternRanges {
    param([string[]]$Lines, [string]$Pattern, [int]$Context)
    $ranges = New-Object System.Collections.ArrayList
    for ($i = 0; $i -lt $Lines.Count; $i++) {
        if ($Lines[$i] -notmatch $Pattern) { continue }
        $s = [Math]::Max(0, $i - $Context)
        $e = [Math]::Min($Lines.Count - 1, $i + $Context)
        if ($ranges.Count -gt 0) {
            $prev = $ranges[$ranges.Count - 1]
            if ($s -le ($prev.end + 1)) {
                if ($e -gt $prev.end) { $prev.end = $e }
                continue
            }
        }
        [void]$ranges.Add([pscustomobject]@{ start = $s; end = $e })
    }
    return $ranges
}

# 把若干区间渲染成文本，并按字节预算截断。截断点必须说清「还剩多少行、怎么续」，
# 否则下一个人还得重新 -Toc 摸一遍。
$Builder = New-Object System.Text.StringBuilder
$BudgetBytes = $MaxKB * 1024
$UsedBytes = 0
$Truncated = $false
$TruncatedHint = ''
$Emitted = 0

function Add-Block {
    param([string]$Text, [switch]$Force)
    if ($Truncated -and -not $Force) { return }
    $bytes = [Text.Encoding]::UTF8.GetByteCount($Text) + 2
    if (-not $Force -and ($UsedBytes + $bytes -gt $BudgetBytes)) {
        $Truncated = $true
        $script:Truncated = $true
        return
    }
    [void]$Builder.AppendLine($Text)
    $script:UsedBytes += $bytes
}

function Add-Lines {
    param([string[]]$Lines, [int]$From, [int]$To, [string]$Source, [switch]$WithNumbers)
    for ($i = $From; $i -le $To; $i++) {
        if ($script:Truncated) {
            $remain = $To - $i + 1
            $script:TruncatedHint = "$Source 第 $($i + 1) 行起还有 $remain 行未输出；续取：tools\ctx.ps1 `"$Source`" -Start $($i + 1) -End $($To + 1)"
            return
        }
        $text = if ($WithNumbers) { '{0,5}: {1}' -f ($i + 1), $Lines[$i] } else { $Lines[$i] }
        Add-Block $text
        $script:Emitted++
    }
}

# ---------------------------------------------------------------- -List
if ($List) {
    Add-Block '可切片文档（别名 / 路径 / 体积）：'
    foreach ($k in $Known.Keys) {
        $full = Join-Path $RepoRoot $Known[$k]
        if (Test-Path -LiteralPath $full) {
            $len = (Get-Item -LiteralPath $full).Length
            $badge = if ($len -gt 300KB) { ' <== 禁止整份挂进上下文' } else { '' }
            Add-Block ('  {0,-10} {1,-34} {2}{3}' -f $k, $Known[$k], (Format-KB $len), $badge)
        }
    }
    Add-Block ''
    Add-Block '先看目录：tools\ctx.ps1 readme -Toc -MinLevel 2'
}

# ---------------------------------------------------------------- -Search
elseif ($Search) {
    if (-not $Pattern -or $Pattern.Count -eq 0) { throw '-Search 需要 -Pattern（可逗号分隔多个正则）' }
    $targets = @()
    if ($File -and $File.Count -gt 0) { $targets = $File } else { $targets = @('readme', 'changelog', 'dev') }
    Add-Block "跨文档搜索：$($Pattern -join ' | ')  （预算 $MaxKB KB）"
    foreach ($t in ($targets -join ',' ).Split(',')) {
        if ([string]::IsNullOrWhiteSpace($t)) { continue }
        $path = Get-DocPath $t.Trim()
        $lines = [System.IO.File]::ReadAllLines($path)
        $seen = @{}
        foreach ($p in $Pattern) {
            foreach ($r in (Get-PatternRanges -Lines $lines -Pattern $p -Context $Context)) {
                # 命中所在节：往上找最近的标题
                $head = -1
                for ($i = $r.start; $i -ge 0; $i--) {
                    if ((Get-HeadingLevel $lines[$i]) -gt 0) { $head = $i; break }
                }
                $from = if ($head -ge 0) { $head } else { $r.start }
                $key = "$path|$from"
                if ($seen.ContainsKey($key)) { continue }
                $seen[$key] = $true
                $sec = Get-SectionRange -Lines $lines -Selector (Get-HeadingText $lines[$from])
                $to = if ($sec) { $sec.End } else { $r.end }
                Add-Block ''
                Add-Block ("===== {0}  L{1}  {2}  [{3}]" -f (Split-Path -Leaf $path), ($from + 1), (Get-HeadingText $lines[$from]), $p)
                Add-Lines -Lines $lines -From $from -To $to -Source $t.Trim()
                if ($Truncated) { break }
            }
            if ($Truncated) { break }
        }
        if ($Truncated) { break }
    }
}

# ---------------------------------------------------------------- 单文档模式
else {
    if (-not $File -or $File.Count -eq 0) {
        Add-Block '用法：tools\ctx.ps1 <别名|路径> [-Toc | -Section <标题> | -Pattern <正则> | -Start N -End M]'
        Add-Block '先跑 tools\ctx.ps1 -List 看有哪些文档。'
    }
    foreach ($f in $File) {
        if ([string]::IsNullOrWhiteSpace($f)) { continue }
        $path = Get-DocPath $f
        $lines = [System.IO.File]::ReadAllLines($path)
        $leaf = Split-Path -Leaf $path
        $totalBytes = (Get-Item -LiteralPath $path).Length

        # --- 目录
        if ($Toc) {
            Add-Block ("===== {0}  共 {1} 行 / {2}" -f $leaf, $lines.Count, (Format-KB $totalBytes))
            $idx = Get-HeadingIndex -Lines $lines
            $prefix = Get-BytePrefix -Lines $lines
            foreach ($h in $idx) {
                if ($h.Level -lt $MinLevel -or $h.Level -gt $MaxLevel) { continue }
                $bytes = Get-RangeBytes -Prefix $prefix -From $h.Index -To $h.End
                $indent = ' ' * (($h.Level - $MinLevel) * 2)
                Add-Block ('  L{0,-5} {1}{2} {3} {4}' -f ($h.Index + 1), $indent, ('#' * $h.Level), (Format-KB $bytes), $h.Text)
                if ($Truncated) { break }
            }
            continue
        }

        # --- 章节
        if ($Section -and $Section.Count -gt 0) {
            $idx = Get-HeadingIndex -Lines $lines
            $prefix = Get-BytePrefix -Lines $lines
            foreach ($s in $Section) {
                if ([string]::IsNullOrWhiteSpace($s)) { continue }
                $sec = Get-SectionRange -Lines $lines -Selector $s -HeadingIndex $idx
                if (-not $sec) {
                    Add-Block ("===== {0}  未找到标题包含 `"{1}`" 的节；先跑 -Toc 查章节号" -f $leaf, $s)
                    continue
                }
                Add-Block ''
                Add-Block ("===== {0}  L{1}-{2}  {3}  ({4})" -f $leaf, ($sec.Start + 1), ($sec.End + 1), (Get-HeadingText $lines[$sec.Start]), (Format-KB (Get-RangeBytes -Prefix $prefix -From $sec.Start -To $sec.End)))
                Add-Lines -Lines $lines -From $sec.Start -To $sec.End -Source $f -WithNumbers:$LineNumbers
                if ($Truncated) { break }
            }
            continue
        }

        # --- 关键字
        if ($Pattern -and $Pattern.Count -gt 0) {
            Add-Block ("===== {0}  关键字：{1}" -f $leaf, ($Pattern -join ' | '))
            foreach ($p in $Pattern) {
                $ranges = Get-PatternRanges -Lines $lines -Pattern $p -Context $Context
                if ($ranges.Count -eq 0) {
                    Add-Block ("  （无命中：{0}）" -f $p)
                    continue
                }
                foreach ($r in $ranges) {
                    Add-Block ''
                    Add-Block ('--- 命中 {0}  L{1}-{2}' -f $p, ($r.start + 1), ($r.end + 1))
                    Add-Lines -Lines $lines -From $r.start -To $r.end -Source $f -WithNumbers:$LineNumbers
                    if ($Truncated) { break }
                }
                if ($Truncated) { break }
            }
            continue
        }

        # --- 行号区间
        if ($Start -gt 0) {
            $from = $Start - 1
            $to = if ($End -gt 0) { [Math]::Min($End - 1, $lines.Count - 1) } else { [Math]::Min($from + 200, $lines.Count - 1) }
            Add-Block ("===== {0}  L{1}-{2} / 共 {3} 行" -f $leaf, ($from + 1), ($to + 1), $lines.Count)
            Add-Lines -Lines $lines -From $from -To $to -Source $f -WithNumbers:$LineNumbers
            continue
        }

        # --- 无选择器：小文件才允许整份
        if ($totalBytes -gt $BudgetBytes) {
            Add-Block ("===== {0}  {1} 超过预算 {2}，拒绝整份输出。" -f $leaf, (Format-KB $totalBytes), $MaxKB)
            Add-Block ("  先看目录：tools\ctx.ps1 {0} -Toc -MinLevel 2" -f $f)
            Add-Block ("  或按关键字：tools\ctx.ps1 {0} -Pattern <正则>" -f $f)
            continue
        }
        Add-Block ("===== {0}  L1-{1}（整份，{2}）" -f $leaf, $lines.Count, (Format-KB $totalBytes))
        Add-Lines -Lines $lines -From 0 -To ($lines.Count - 1) -Source $f -WithNumbers:$LineNumbers
    }
}

# 截断提示必须 -Force：此时 $Truncated 已为真，普通 Add-Block 会自己 early-return，
# 那样「还剩多少行 / 怎么续取」这句最关键的话就永远打不出来（第一版就栽在这）。
if ($Truncated) {
    Add-Block '' -Force
    Add-Block "… 已达 -MaxKB $MaxKB 预算，输出截断。" -Force
    if ($TruncatedHint) { Add-Block "  $TruncatedHint" -Force }
    Add-Block "  放不下就再切：加 -Section / 收窄 -Pattern / 用 -Start N -End M；确实要更多可调 -MaxKB（别超过 300）。" -Force
}

$text = $Builder.ToString()
$sizeKB = [Text.Encoding]::UTF8.GetByteCount($text) / 1024

if ($Out) {
    $outPath = if ([System.IO.Path]::IsPathRooted($Out)) { $Out } else { Join-Path $RepoRoot $Out }
    $dir = Split-Path -Parent $outPath
    if ($dir -and -not (Test-Path -LiteralPath $dir)) { New-Item -ItemType Directory -Path $dir -Force | Out-Null }
    # 带 BOM：Windows 侧编辑器/IDE 默认按 ANSI 猜，无 BOM 的中文切片贴出去容易变乱码。
    [System.IO.File]::WriteAllText($outPath, $text, (New-Object System.Text.UTF8Encoding($true)))
    Write-Host ("已写入 {0}（{1:N1} KB / 预算 {2} KB）" -f $outPath, $sizeKB, $MaxKB)
} else {
    Write-Output $text
}

if ($Clip) {
    try {
        Set-Clipboard -Value $text
        Write-Host ("已复制到剪贴板（{0:N1} KB / 预算 {1} KB）" -f $sizeKB, $MaxKB)
    } catch {
        Write-Host "复制剪贴板失败（老系统可能没有 Set-Clipboard），请直接用 -Out 落盘"
    }
}
