# -*- coding: utf-8 -*-
"""
m298 文档三件套：CHANGELOG 新条 + README 第 2 行滚动摘要 + DEV-SUMMARY 新节 + build.gradle 版本。
按 AGENTS.md §3.6 的编码口径写：CHANGELOG 无 BOM/CRLF，README 有 BOM/CRLF，DEV-SUMMARY 有 BOM/CRLF。
"""
import io
import os
import sys

ROOT = r"F:\AI开发\DSH\傲桌面-CarFileD"


def read(rel, bom):
    p = os.path.join(ROOT, rel)
    with io.open(p, "rb") as f:
        raw = f.read()
    has_bom = raw.startswith(b"\xef\xbb\xbf")
    if has_bom:
        raw = raw[3:]
    text = raw.decode("utf-8")
    return p, text, has_bom


def write(p, text, bom):
    data = text.encode("utf-8")
    if bom:
        data = b"\xef\xbb\xbf" + data
    with io.open(p, "wb") as f:
        f.write(data)


CHANGELOG_ENTRY = u"""## 2026-11-30（视频指针同源 + 车况服务重绑与诊断 · m298 开发版）

### 一、视频壁纸 index / file 双源漂移（笔记本侧实车遗留问题，已解）

m296 那条「笔记本侧记录但未解决」第 2 项：实车抓到一次 `wall_video_index=0` 但
`wall_video_file` 指向第 2 个视频。

**根因**：两个字段各写各的，必然漂移——`setVideoIndex` 只动 index、`importVideo`
只动 file、`removeVideoAt` 两个都动但用**删前**的列表长度收敛下标。

**改法**：`wall_video_file` 降级为 `wall_video_index` 的**投影**（`videoList()[videoIndex()]`）。
唯一事实源 = 列表 + 下标。另新增 `repairVideoPointers()` 幂等收敛历史漂移。

顺带修掉 `removeVideoAt` 的下标算法：旧代码用删后的 `list` 却又调 `videoIndex(c)`
读**删前**的 prefs 来 clamp，删「当前条之前」的条目时下标不前移，表现为
「删掉第 1 条后自动跳到第 2 条」。

| 文件 | 改动 |
| --- | --- |
| `data/WallpaperStore.java` | `videoFile()` 改投影；新增 `rawVideoFile()`（防递归）与 `repairVideoPointers()`；`setVideoIndex` 同笔事务写 file 快照并收敛越界；`removeVideoAt` 用删后列表收敛下标、删空时 index 归零 |
| `CheckSettings.java` | 新增 `checkVideoPointers()`，5 条断言（投影 / 回写 / 修复幂等 / 越界收敛 / 现场还原） |

### 二、车况服务「绑不上」与「回调不来」不可区分（真车排查卡点）

m297 把事务号改对之后，剩下的失败模式再也无法从日志里分辨：

- `bindService` 返回 true 只代表「请求已交给 AMS」，**服务起不来它照样返回 true**
  ——旧实现此处一句话都不打，日志里干净得像成功了
- 真车开机时序里桌面往往比 `CarInfoService` 起得早，绑一次失败就永久无信号
- 服务被低内存杀掉再拉起时同样不会再绑

**改法**：

1. **指数退避重绑**：1s 起、每次翻倍、封顶 30s、最多 8 次（覆盖约 121 秒，够跨过开机冷启窗口）。
   包不存在时不重试（非哈弗车型，重试纯属空转）。
2. **连接超时**：`bindService` 返回 true 后 4 秒仍未 `onServiceConnected` 即判超时重排。
3. **诊断三计数**：连接状态、重试次数、查询读到几个值、回调来过几发，
   直接拼进 `statusText()`，设置页「大灯信号」那一行原文可见。

现在上车看一眼设置页就能定位：
- `车况服务包不存在` → 这台车没有德赛西威服务
- `绑定失败 / 连接超时(已重试N次)` → 服务没起，看日志有 `carinfo rebind #N`
- `已连接 · 查询0个值 · 回调0次` → 绑上了但协议不通（剩下的排查面就很窄了）

| 文件 | 改动 |
| --- | --- |
| `data/DayNightPolicy.java` | 新增纯函数 `serviceRetryDelayMs(attempt)` 与 30s 封顶常量 |
| `compat/HavalHeadlights.java` | 重绑状态机（`BIND_TIMEOUT` / `REBIND` / `scheduleRebind`）、诊断计数、`diagnoseSuffix()` |
| `tools/checks/DayNightPolicyCheck.java` | 新增 4 条退避断言（翻倍 / 封顶 / 非法输入 / 全程单调） |

### 验证
- 编译 BUILD SUCCESSFUL；装机 Success。
- 自检 **300 通过 / 0 失败**（m297 的 295 + 新增 5 条视频指针断言）。
- 离线 **30 套 / 681 条全绿**（677 + 新增 4 条退避断言）。
- 灯光广播链路实测通：`am broadcast -a xy.xygala.lamplet --ei lamplet_state 1`
  → `headlights=ON src=灯光广播 xy.xygala.lamplet=1`。
- 模拟器无 `com.desay.svcarinfo`，日志如实打 `carinfo package absent` 并**不重试**
  （按设计：包不存在不是可恢复失败），诊断串显示 `车况服务包不存在`。

### 边界
重绑与超时逻辑的**实际效果仍需真车验**——模拟器上服务压根不存在，走的是"不重试"分支。
退避参数的数学行为已被离线断言锁死，真车只剩"服务起没起"这一个未知量。

"""

README_LINE = (u"2026-11-30 m298：①视频壁纸 index/file 双源漂移（笔记本侧实车遗留）——"
               u"wall_video_file 降级为 wall_video_index 的**投影**（videoList()[videoIndex()]），"
               u"唯一事实源=列表+下标；附 repairVideoPointers() 幂等收敛历史漂移。"
               u"顺带修 removeVideoAt 用删前列表 clamp 导致「删第1条跳到第2条」。"
               u"②车况服务「绑不上」「回调不来」不可区分（m297 改对事务号后的新卡点）——"
               u"bindService 返回 true 只代表请求已交 AMS，服务起不来它照样 true 且旧实现一句不打；"
               u"加指数退避重绑（1s 起翻倍封顶 30s、8 次≈121 秒）+ 4 秒连接超时 + 诊断三计数"
               u"（连接状态/重试次数/查询值数/回调次数）直接拼进 statusText()，设置页可见。"
               u"自检 300/0、离线 30 套 681 条全绿、crash 0；重绑效果需真车验。")

DEV_SUMMARY = u"""## 3ej206 · m298 视频指针同源 + 车况服务重绑与诊断

### 视频壁纸 index / file 双源漂移

**之前**：`wall_video_file` 与 `wall_video_index` 是两个独立字段。`setVideoIndex` 只写
index，`importVideo` 只写 file，`removeVideoAt` 两个都写但下标用删前的列表长度收敛。
实车抓到过 `index=0` 而 `file` 指向第 2 条 —— 因为所有显示路径都走 index，这个漂移在
UI 上**完全看不见**，只有备份恢复 / 老数据升级时才暴露成「播的不是我选的那条」。

**现在**：`videoFile()` 是 `videoIndex()` 的投影，返回 `videoList()[videoIndex()]`；
列表为空时才回落 legacy 单文件字段。`setVideoIndex` 在同一笔事务里写 file 快照，
并把越界下标收敛进 `[0, size-1]`。`removeVideoAt` 改用**删后**列表收敛，删空时
index 归零。新增 `repairVideoPointers()` 幂等收敛历史漂移（只修指向关系，不动列表本身
——用户选了哪条视频这个事实必须保留）。

同时修掉一个真实的跳条 bug：`removeVideoAt` 旧代码 `list.remove(index)` 之后又调
`videoIndex(c)`，而后者去 prefs 读的是**删前**的列表来 clamp，删「当前条之前」的条目时
下标不前移，用户看到的是「删掉第 1 条，当前播放自动跳到第 2 条」。

### 车况服务重绑与诊断

**之前**：m297 把 AIDL 事务号改对（7=注册、3=查询）之后，剩下的失败模式从日志里分不出来。
三个盲点叠在一起：

1. `bindService` 返回 true **不代表绑上了** —— 它只代表请求已交给 AMS。服务没启动时
   它照样返回 true，而旧实现只在返回 false 时打一行日志，于是「服务起不来」在日志里
   干净得像成功了。
2. 真车开机时序里桌面往往比 `CarInfoService` 起得早，绑一次失败就永久无信号。
3. 服务被低内存杀掉再拉起，同样不会再绑。

**现在**：

| 机制 | 参数 | 为什么是这个值 |
| --- | --- | --- |
| 指数退避重绑 | 1s 起，翻倍，封顶 30s，最多 8 次 | 8 次累计约 121 秒，覆盖开机冷启窗口；30s 封顶保证非哈弗车型不持续拿 Binder 打扰 system_server |
| 连接超时 | 4 秒 | CarInfoService 是常驻系统服务，正常 AMD 拉起在百毫秒级；4 秒未到说明它没在跑 |
| 包不存在 | 不重试 | 这是终态，不是可恢复失败；重试纯空转 |

诊断串直接拼进 `statusText()`（设置页「大灯信号」行原文）：
`车况服务<状态>(已重试N次) · 查询N个值 · 回调N次`。三种失败模式一眼可分：

| 显示 | 含义 | 下一步 |
| --- | --- | --- |
| `车况服务包不存在` | 这台车没有德赛西威服务 | 该车型不支持，不需要再查 |
| `车况服务绑定失败/连接超时(已重试N次)` | 服务没起 | logcat 看 `carinfo rebind #N` 是否推进 |
| `车况服务已连接 · 查询0个值 · 回调0次` | 绑上了但协议不通 | 排查面已收窄到事务参数/权限 |

`serviceRetryDelayMs()` 做成 `DayNightPolicy` 里的纯函数，离线套件锁死它的数学行为
（翻倍 / 封顶 / 非法输入 / 全程单调）。这样退避参数被误改成常量或某个大数时，
CI 立刻红，不必等上车。

### 教训

**「绑上了」和「调用成功了」是两件事，而 `bindService` 的返回值两者都不表达。**
它只表达「请求已入队」。凡是要靠系统服务提供信号的链路，都必须额外准备一个
「约定时间内没到就算失败」的超时判据，否则失败会静默成"没有日志"——而"没有日志"
在车机上和"功能正常但没触发"长得一模一样。

"""


def main():
    # ---- CHANGELOG（无 BOM） ----
    p, text, bom = read("CHANGELOG.md", False)
    if "m298 开发版" in text[:400]:
        print("SKIP  CHANGELOG 已有 m298 条目")
    else:
        text = CHANGELOG_ENTRY + text
        write(p, text, False)
        print("OK    CHANGELOG 插入 m298 条目（BOM=%s）" % bom)

    # ---- README 第 2 行 ----
    p, text, bom = read("README.md", True)
    lines = text.split("\r\n")
    if len(lines) > 1 and lines[1].startswith("2026-11-30 m298"):
        print("SKIP  README 第 2 行已是 m298")
    else:
        if len(lines) < 2:
            print("FAIL  README 行数异常")
            return 1
        lines.insert(1, README_LINE)
        write(p, "\r\n".join(lines), True)
        print("OK    README 第 2 行插入滚动摘要（BOM=%s）" % bom)

    # ---- DEV-SUMMARY 追加 ----
    p, text, bom = read("docs\\DEV-SUMMARY.md", True)
    if "3ej206 · m298" in text:
        print("SKIP  DEV-SUMMARY 已有 3ej206")
    else:
        if not text.endswith("\r\n"):
            text += "\r\n"
        text += "\r\n" + DEV_SUMMARY
        write(p, text, True)
        print("OK    DEV-SUMMARY 追加 3ej206（BOM=%s）" % bom)

    # ---- build.gradle 版本 ----
    p, text, bom = read("app\\build.gradle", False)
    if 'versionName "0.4.0-m298"' in text:
        print("SKIP  build.gradle 已是 m298")
    else:
        old_code = "        versionCode 233\r\n        versionName \"0.4.0-m297\"\r\n"
        new_code = "        versionCode 234\r\n        versionName \"0.4.0-m298\"\r\n"
        if old_code not in text:
            print("FAIL  build.gradle 版本串未找到")
            return 1
        text = text.replace(old_code, new_code, 1)
        write(p, text, bom)
        print("OK    build.gradle 版本 233/m297 → 234/m298")
    return 0


if __name__ == "__main__":
    sys.exit(main())
