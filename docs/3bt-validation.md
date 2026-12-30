# 3bt 验证记录 · 2026-11-06

工程：当前 Downloads 工作区的 `legacy_home/`。基线为 WorkBuddy 原仓库
`e524cf5` 的完整续作副本；原仓库未修改，本轮改动保留为副本中的工作区变更。

## 检查结果

| 检查 | 结果 |
|---|---|
| 离线检查 | 5 套件 69 项通过，0 失败；台账 `checks.json` |
| 最终 debug 装机自检 | 43 项通过，0 失败；日志 `../shots/3bt-selfcheck.txt` |
| debug / release 构建 | 均成功，release 含 lintVital 检查 |
| 两包签名 | apksigner `verify --verbose --min-sdk-version 23` 均 Verifies，v1/v2=true |
| 应用标识 / minSdk | cn.wayecai.leghome / 23，均未改变 |
| dex | 两包均只有 classes.dex |
| 自检页导出 | debug=true，release=false，已直接检查 APK 清单 |
| 最终 crash 缓冲 | 空，`../shots/3bt-crash.txt` |
| 模拟器恢复 | 验证前 prefs 已恢复；原配置逐键比较无差异，左侧 Dock 默认 4 格 |
| 真车 / Android 6 实机 / 多 ROM | 未验 |

签名及 APK 元数据原始记录：`3bt-apk-verification.json`。

## 装机画面与操作

- 三卡布局表盘：旧包启动时已经正常（`3bt-before.png`），本轮最终画面仍正常
  （`3bt-final-restored.png`）。没有据交接假设修改 thirds 的高度分配。
- 大档保留封面、曲目来源和独立三键条；高卡保留歌词。
  横排且歌名截断时来源仍显示（`3bt-full-source-final.png`）。
- 紧凑档封面、曲目来源、播放、下一首同行；`3bt-compact-final.png`。
- 实点紧凑档播放键后会话转为播放，再点恢复暂停；
  `3bt-compact-playing.png` / `3bt-compact-paused.png`。
- 下拖收起音乐：独显时间、内部底边白条；重启仍保持；
  `3bt-time-only.png` / `3bt-time-only-restart.png`。
- 白条上拖恢复两卡；再上拖收起时间：独显音乐、内部顶边白条；
  `3bt-restored.png` / `3bt-music-only.png`。点顶边白条恢复并落盘 0.5/0.5。
- 用户确认的缩略图问题：一主2卡只画两格，主副右格通高；
  `3bt-picker-landscape-final.png`。面板内容可滚动，六个预设均保留。
- 横屏内选择竖屏“三卡布局”后，_l 仍为 split、_p 为 thirds、portrait_follow=false；
  `3bt-portrait-selection-keeps-landscape.png`。
- 切回“跟横屏”后 portrait_follow=true，_p 的独立选择仍保存；再选横屏主副后
  _l=duo、_p=thirds，确认双向不会写错键；`3bt-picker-follow.png`。
- 竖屏两卡收起/恢复的几何与编排已由装机自检覆盖；真实旋转后的交互未验。
  横竖都覆盖反序列表 `[media,time]`、多卡列表只显示两卡 `[time,media,sys]`，
  确认共用权重始终对应时间首格，并且裁切后仍能进入两卡收起路径。
- 时间卡原有档位吸附已保留：装机拖动后槽高分别落在 268px（净高约 129dp）
  和 191px（净高约 85dp），`3bt-snap-full.png` / `3bt-snap-simple.png`。

以上 PNG 都保存在 `../shots/`；测试结束恢复原配置及暂停状态，未更改默认桌面。

两名智能体分别只读审查布局与兼容/交付；布局审查发现并复核了上述编排边界修复，
兼容/交付审查未发现明确问题。

## 交付 APK

| 包 | 字节数 | SHA-256 |
|---|---:|---|
| dist/legacy-home-m3-debug.apk | 239127 | 670E8674A807FCAD1B2EBE54E8498335CF174672231B844EA0EFC103C5E7EBD4 |
| dist/legacy-home-m7-release.apk | 195233 | FC65F4CD4612A72D6784434D4D60C7E1D0D470282750FEEBDAD7483BCDA9D8AB |

中文工作区构建：`powershell -File tools/build_windows.ps1`；release 加 `-Mode release`。
模拟器当前安装的是本轮 debug 包，release 包已构建并核验签名，未覆盖安装。
