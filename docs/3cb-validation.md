# 3cb 天气缓存与设置扩充验收

日期 2026年11月7日。源码位置 legacy_home；本批不代替3ca完整手势矩阵和Android6真车验收。

## 当前结果

- debug和release构建通过；API23最低版本签名验证通过，v1/v2有效，单classes.dex。大小和SHA256见3cb-apk-verification.json。
- 13套340项离线检查通过，其中天气23项、昼夜策略42项。
- 最终安装debug包后，97项装机自检通过，0失败。新增3项真实View点击检查覆盖设置开关的整行触发、直接点击和禁用。
- 装机发现旧PillSwitch.toggle再次performClick造成递归及StackOverflow；已删除递归调用。修复前crash保存在build/3cb-crash-before-fixed-validation.txt；清空该历史缓冲后，重测横屏/常亮/自启各两次、缓存清理和恢复确认，未有新crash。shots/3cb-crash.txt为修复后记录。
- 测试偏好与原壁纸已恢复，逐键差异0；新导入测试图片及公共目录测试文件已清除。见3cb-restored-state.json。

## 实际界面验证

| 内容 | 证据与结果 |
|---|---|
| 五项一级目录 | shots/3cb-settings.png，名称和顺序正确 |
| 音乐关联 | 文件选择式应用页返回酷我包名cn.kuwo.kwmusiccar；shots/3cb-music-associated.png |
| 地图关联 | 返回com.autonavi.amapauto；shots/3cb-map-associated.png |
| 昼夜 | 模式列表及切到日间，重建后保留二级目录；shots/3cb-night-modes.png、3cb-day-settings.png |
| 日间应用页遮罩 | 浅色遮罩承托深色文字，shots/3cb-day-drawer.png |
| 小白点 | 启用、拖动、回到Home隐藏；shots/3cb-ball-enabled.png、3cb-ball-drag.png、3cb-day-home.png |
| 静态图片 | 真实DocumentsUI选图并保存私有JPEG后显示，shots/3cb-static-wallpaper.png |
| 两图轮播 | DocumentsUI多选ClipData实际回传2张、设15秒；shots/3cb-rotate-a.png与3cb-rotate-b.png根背景像素由(181,28,41)变(24,73,189) |
| 动态选择取消 | 打开后返回，模式前后均为3，原轮播保留；shots/3cb-dynamic-cancel-preserves-mode.png |
| 横屏/常亮/自启开关 | 修复后各开关往返两次，无递归或崩溃；shots/3cb-switches-fixed.png |
| 清除缓存 | cache中写入专用探针文件，点击后文件不存在；shots/3cb-cache-cleared.png |
| 恢复初始 | 仅检查确认面板并取消，没有执行用户数据重置；shots/3cb-reset-confirmation.png |
| 天气缓存 | 改动初版装机两次进入均立即显示杭州15度，3cb-garden-first.png及3cb-garden-reopen.png；离线检查验证共享消费者重建、30分钟期限、60秒失败重试、切城市及清缓存代次隔离 |

## 功能边界与未验项

1. 天气为进程内共享缓存；首次启动或进程被杀后重新获取，不宣称跨重启离线缓存。
2. 音乐关联决定打开应用，实际显示与播放控制仍使用当前媒体会话。地图关联失效不静默切换其它地图；指定地图必须自己支持对应geo或车机协议。
3. 六种昼夜模式参照用户提供嘟嘟APK的可见资源名称独立实现。日出日落按天气城市位置估算，缺坐标明确回退系统。默认仍为夜间。未从参考APK复制代码或资源。
4. 跟随高德、向高德/腾讯/系统双向同步尚未接入协议，不显示假开关。主题影响本应用，不修改其它应用主题。
5. 视频/动态壁纸通过系统壁纸服务选择器及当前系统壁纸实现；不支持直接播放任意MP4。选择器取消已实测，实际动态提供器持续渲染仍需目标设备验证。
6. 计划任务分类本批承接既有蓝牙/亮屏回桌面触发器，未实现定时启动应用调度。
7. 网络时间打开系统日期时间页；常亮和横屏仅本应用内生效。新系统WiFi/蓝牙提供系统入口。Android8透明Activity横屏已作继承方向保护，未在API26设备实测。
8. 小白点自定义图片、各绑定动作和旋转边界、所有自动昼夜来源的长时段、损坏/超大图片导入、导入中杀进程、实际开机/唤醒及真车性能仍需补验。

下一步优先完成目标Android6装机及3ca实际手势矩阵，再接原车/地图昼夜接口。请保留完整未提交工作树及证据，不以旧HEAD或旧APK哈希作回滚承诺。
