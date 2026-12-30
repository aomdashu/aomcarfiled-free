# UI73 后包整体回归记录 · 2026-11-09 晚

> 回应《项目交接文档_2026-11-09-合并版.docx》第九节立即项二：
> 在最新 UI 包上补三层回归。对象 = dist/legacy-home-m3-debug.apk，
> 342297 字节，SHA256 `f96f6329e0bc9b341f4778d9d07686d7700b58d320367ccf7a338ca36ddef471`
> （UI73 后构建，含 ZCode UI1-29 + Codex UI30-73 全部改动；`adb install -r` Success）。

## 结果

| 层 | 结果 |
|---|---|
| 纯 Java 台账（tools/checks/run.sh） | **13 套全绿**（回归前按当前树重跑，台账 docs/checks.json 刷新） |
| 装机自检（SelfCheckActivity，force-stop 后启动） | **97 项 PASS / 0 FAIL** |
| 手势矩阵（build/check-3ca-gestures.ps1） | **7/7 通过**（drawer-reverse-short/cancel/left-exit/right-exit、garden-reverse-short/cancel/left-exit） |
| 整页矩阵（build/check-3ca-pages.ps1） | **4/4 通过**（drawer-system-back、drawer-swipe、garden-swipe、garden-system-back），脚本 exit 0 |
| crash 缓冲 | 0 条本应用记录 |
| 动画倍率 | 矩阵前后均为 null（未污染） |
| 高德悬浮窗 | 矩阵前已 `am force-stop com.autonavi.amapauto`（11-09 已证实的遮挡坑预防） |

## 证据文件

- 矩阵原始结果：`shots/3ca-gestures-regression.json`、`shots/3ca-pages-regression.json`
  （本轮新写入；上一轮 3ca 证据已先归档为 `shots/*-3ca-archive.json`，未覆盖历史）。
- 自检输出：logcat leghome.SelfCheck `SUMMARY 97 通过 / 0 失败`（23:47:33，设备时钟未校时）。

## 口径说明

- 3cc 旧包（317081B）的 7/7+4/4+97/0 结论仍以 `docs/3cc-validation.md` 为准；
  本记录属于 UI73 后新包，两者按包哈希区分，互不替代。
- UI66-73 批次此前仅有针对性交互证据（ui68/ui73 json），本记录补齐其整机三层回归。
- 偏好零改动：矩阵与自检流程不改偏好；开机任务自检项显示 `SKIPPED · boot auto-start disabled`
  属当前配置下的预期空态。

## 定批与发布基线（2026-11-10，拍板项 1、2 执行结果）

- 批次定名 **3cd** = ZCode UI1-29 + Codex UI30-73 + 台账 66-73 补录 + 本回归；versionCode/versionName 暂不递增，待真车发布策略。
- **dist 方案一落地**：tools/build_windows.ps1 默认不再自动覆盖 dist，`-CopyDist` 开关恢复旧行为；定批产物人工核哈希后手动归档。
- **release 重建**：276674 字节，SHA256 `369101CAF73698D83C6D7AE19E2C4DC1F089F9DA2CDE5E3409B56DE2C11EBD1A`，
  v1+v2 双签验证通过、单 classes.dex，装机自检 97/0（adb root 后启动未导出页——重装后 MuMu 对 shell uid 的放行会失效，root 是受支持的调试路径）；已手动归档进 `dist/legacy-home-m7-release.apk`。
- 旧 3cc release（256424B）双底可回滚：`$HOME/3cc-release-archive-m7.apk` 与 `legacy_home_snapshot_2026-11-09`。
- 测试机已恢复 debug 包（342297B）为开发基线。

## 遗留（移交）

- 批次号 / dist 机制 / release 重建：仍待用户拍板（合并版交接第五、八节）。
- Android 6 真车与性能基线、媒体 seek 端到端、恢复出厂真实执行：P1，需实车/真实数据。
