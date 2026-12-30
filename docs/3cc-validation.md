# 3cc 整体回归补跑记录 · 2026-11-09

> 回应 2026-11-09 交接文档 P0「在当前 3cc 或重建包上补整体回归」。
> 本次为 11-09 交接后的补跑：装机包与 dist 调试包**字节级一致**（317081B，
> SHA256 `8AA34E26C49F77B2...`，`pm path` 拉取比对），回归即跑在录得的
> 3cc 产物上，无重装、无重建。

## 结果

| 项 | 结果 |
|---|---|
| 手势矩阵（build/check-3ca-gestures.ps1） | **7/7 通过**（drawer-reverse-short/cancel/left-exit/right-exit、garden-reverse-short/cancel/left-exit） |
| 整页矩阵（build/check-3ca-pages.ps1） | **4/4 通过**（drawer-system-back、drawer-swipe、garden-swipe、garden-system-back） |
| 装机自检（SelfCheckActivity） | **97 项 PASS / 0 FAIL**，与交接文档声明一致 |
| crash 缓冲 | 0 条本应用记录 |
| 动画倍率 | 矩阵前后均为 null（未污染） |
| 偏好恢复 | 与回归前差异仅 `guard_at` 时间戳（守护正常运行痕迹），布局/预设/倍率零漂移 |

产物：`shots/3cc-gestures-regression.json`、`shots/3cc-pages-regression.json`、
`shots/3cc-selfcheck.txt`、`shots/3cc-crash.txt`；偏好备份
`../legacy_home_snapshot_2026-11-09/prefs_backup_2026-11-09.xml`。

## 用例口径变化（相对 3ca 矩阵）

- **drawer-button 用例移除**：应用页返回按钮已按用户要求删除（2026-11-07 第 21 项），
  用例测的是已不存在的 UI；抽屉退出路径由 drawer-system-back 与 drawer-swipe
  两个用例覆盖。
- bar_grid 分段基数修正：格0 地图位计入段0（权重段 = 卡数 + 1），
  自检 checkStripGesture 断言同步——该回归在 11-09 自检中曾抓到
  「白条移动=0 指针移动=42」，已修。

## 新发现的流程坑（重要）

**跑矩阵/固定坐标脚本前必须确认高德悬浮窗状态**：本次首轮全部 FAIL 的根因是
AMap 悬浮窗在模拟器冷启动后自行恢复、展开盖住桌面左 2/3——脚本对
(49,653) 的 tap/长按全部落在地图窗上（抽屉/负一屏菜单均未触发），
证据 `shots/3ca-fail-open-AppDrawerActivity.png`（注意其中状态栏时钟 04:48
为设备未校时的时间，文件 mtime 同样被设备侧时间污染）。`am force-stop
com.autonavi.amapauto` 后重跑立即 7/7。后续矩阵脚本可考虑在 Open 前
自动发 `com.autonavi.plus.closemap` 广播。

## 遗留（移交下一批）

- 设备时钟未同步（快boot后慢约4小时）：影响证据时间戳判读，不影响功能；
  联网 NTP 同步或手动校时后消失。
- 恢复出厂仍未对真实用户数据执行过（维持 11-09 交接 §四口径）。
- Android 6 真机验收与性能基线：仍无设备证据（P1 顺延）。
