# 媒体 seek 端到端验证 · 2026-11-10

> 回应合并版交接 P1「媒体 seek 端到端」。对象：3cd debug 包（342297B），
> 播放器 = 酷我车机版 cn.kuwo.kwmusiccar（真实流媒体播放，青花瓷/周杰伦 03:59），
> MuMu 127.0.0.1:7555。

## 前置

- 重装后通知使用权丢失导致桌面媒体卡空态（无法测 seek）——
  `cmd notification allow_listener cn.wayecai.leghome/.svc.LyricNotificationListener` 授予后恢复。
  该命令是重装后权限恢复的可脚本化路径（桌面体检 4 项之一），已记录备用。
- 会话确认：`dumpsys media_session` 有活跃会话，state=3（playing）、speed=1.0。

## 结果

| 用例 | 操作 | 播放器实际表现 | 判定 |
|---|---|---|---|
| 正向 seek | 点桌面媒体卡轨道 80% 位（x≈1152, y≈637） | 酷我进度 00:54 → **03:18**（198s/239s≈83%，与点击位吻合），播放不中断 | ✅ |
| 反向 seek | 自然切歌后（奢香夫人 04:19）点轨道 15% 位（x≈871） | 位置 **00:44**（44s/259s≈17%，扣除播放偏移与点击位吻合） | ✅ |
| 桌面回显 | 切曲后回桌面 | 曲名/封面占位/歌词行/进度条全部同步到新曲（圆点 17% 与真实位置一致） | ✅ |

证据截图：tmp-reset/after-seek-kuwo.png（03:18）、seek-back-kuwo.png（奢香夫人 00:44）、
final-home.png（桌面同步）、after-seek-home.png（回显缺陷现场）。

## 新发现缺陷（记录，不阻塞）

**同曲内 seek 后酷我不广播新 PlaybackState**：`dumpsys` 中 position 恒 0、updated 时间戳
不变；桌面媒体卡进度条只能按最后已知位置继续投影，seek 后圆点短时不回显新位置
（截图中歌词行已到 80% 段落而圆点仍在旧投影位）。切曲/切歌时新 PlaybackState 到达，
回显即恢复准确（final-home.png）。

- 定性：播放器会话协议问题（酷我 seek 后不发 onPlaybackStateChanged），
  桌面侧数据消费已按现有口径尽力（歌词走通知流故同步）。
- 候选改进（P2，未实施）：MediaBridge.seekTo 成功下发后做乐观投影
  （以目标 posMs 为投影基线，直到会话上报新状态）；需先在「seek 被拒」类播放器上
  验证退避显示，避免乐观值误导。遵循红线：不引入假值，宁可保守。
- 本轮不动媒体管线（核心管道，谨慎变更）。

## 结论

媒体 seek 端到端（桌面进度条 → MediaBridge.seekTo → MediaController → 酷我跳转）
双向打通，P1 遗留项结案；回显缺陷单独立项跟踪。
