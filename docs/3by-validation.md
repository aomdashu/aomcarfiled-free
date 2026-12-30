# 3by 音乐与时间小卡适配 · 2026-11-06

本批合并用户两项要求：音乐小卡优先隐藏歌名、保留完整控件；时间小卡数字与天气图标
缩至原来一半。沿用3bx的日期渐隐和整卡收起顺序。

- 音乐净高低于120dp时不绘歌名与来源文字，左侧保留44dp封面区域，控件使用余宽。
  卡宽不足168dp时封面也隐藏，完整控件占全宽；放大后恢复封面和歌名。
- 紧凑控件恢复上一首、播放/暂停、下一首及有时长时的进度条，按钮按宽度均分。
  图形半径与命中半径按可用宽限幅，避免裁切或命中区域相互覆盖；沿用原媒体动作派发。
- 时间数字档对时钟与天气图标分别应用0.5倍视觉缩放；表盘档为1倍。
  日期字号、60dp整卡收起与77—85dp日期行显隐规则保持。
- 不引入依赖、常驻位图或额外轮询；固定子View继续复用。

## 验证与证据

11套260项离线检查全部通过，见 `checks.json`。最终装机自检87项通过、0失败，见
`../shots/3by-selfcheck.txt`，包括三键边界、窄卡封面退场、普通档恢复及时间档位缩放。
实际拖动截图/录屏与恢复结果见 `../shots/3by-time-regression.json`、
`../shots/3by-music-time-regression.json`，演示分别为 `3by-adjustment.mp4` 和
`3by-music-adjustment.mp4`（均在shots目录）。

最终APK签名、清单、单dex和SHA-256见 `3by-apk-verification.json`；偏好与系统设置
恢复核对见 `../shots/3by-restored-state.json`，崩溃缓冲见 `../shots/3by-crash.txt`。
测试设备为MuMu Android12L/API32，1280×720；Android6真车运行与实际播放路测未验。

截图均已实际打开复核：`3by-height-110.png`和`3by-height-76.png`显示半尺寸数字/天气；
`3by-music-height-250.png`与`3by-music-height-279.png`显示净高约86/57dp的音乐小卡，
三键与进度完整，歌名隐藏。音乐脚本的高度标签是上方时间卡净高，固定编排仍时间在上，
并不是音乐卡净高。普通档恢复也在拖动录屏和真实View自检中覆盖。
横屏主副布局到列宽限制时音乐卡净宽321px，仍能保留封面；更窄120dp封面退场由
真实View自检覆盖，未声称该截图已到120dp。原配置恢复差异0，crash缓冲为空，
旋转/动画倍率保持测试前状态。

debug/release构建成功，release lintVital通过。API23 v1/v2签名通过、minSdk23/target33、单dex。

| 包 | 字节数 | SHA-256 |
|---|---:|---|
| debug | 263469 | F325A342157653BBB60E42C03EF3C8ABBC093D8FC5E555C4ABDA9BBBA159AF38 |
| release | 213820 | BC108E98AF8622BD9D93E33429BEC70BAF5FE00009CE3B77446ACF48903DD85F |
