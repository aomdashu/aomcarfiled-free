# 3ca 页面跟手位移与快速进退 · 2026-11-06

> 接续状态（2026-11-07接手复核更新）：3ca候选在模拟器上的真实手势验收已完成——加固后的 `check-3ca-gestures.ps1` 七项7/7通过、`check-3ca-pages.ps1` 五项5/5通过，均含此前失败的首例短反拖回位。原"首例失败"经复核未能复现（同日6次执行0失败），定性为测试链路瞬时故障（原失败发生于23:21模拟器崩溃重启前的劣化窗口）；应用代码与dist候选包未改动。95项装机自检当日重跑95/0；偏好文件MD5与交接时快照一致（零漂移）；crash缓冲无本应用记录；animator倍率已恢复。真车Android6运行和手势性能仍未验。复核与测试链路加固明细见文末[接手复核(2026-11-07)](#接手复核2026-11-07)。最新接续入口见[项目接续交接](项目接续交接_2026-11-06.md)。

用户要求负一屏和应用页进入、退出按手势方向移动，并加快渐变。两页改用共享PageMotion，
MOVE直接更新translation与alpha，不逐帧启动动画；松手后才回位或完成退出。

- 负一屏从左侧短距离进入，左滑按原始屏幕坐标1:1跟手，返回键也向左退出。
- 应用页从底部短距离进入，返回按钮/系统返回向下退出，横扫按左/右方向退出。
- 入场120ms，回位100ms，退出按剩余位移计算为60—120ms；遵从系统动画倍率。
- 18%距离退出，或满足同向900dp/s且超过24dp的快速甩动；使用项目1.75密度地板。
  未达门槛、回拖和CANCEL回弹；菜单、纵向滚动、多指与应用点击分流。
- 关闭旧窗口淡变，保留透明窗口与桌面底图；退出防重入，CANCEL原子控件触摸后再关闭。
  不新增位图缓存、依赖或常驻轮询。卡片、分类与卸载规则沿用3bz。

## 验证

离线12套294项通过、0失败（新增31项PageMotionPolicy边界检查），台账 `checks.json`。
最终真实View及装机自检见 `../shots/3ca-selfcheck.txt`，包含直接横拖、反拖、cancel保留位置、
竖拖与缩放不变检查。页面实际退出路径记录 `../shots/3ca-pages-regression.json`；
持续按下的位移、反向拖回、取消及左右退出见 `../shots/3ca-gestures-regression.json`。

APK的签名、min23/target33、单dex、SHA-256和大小见 `3ca-apk-verification.json`。
偏好与系统倍率恢复结果见 `../shots/3ca-restored-state.json`，crash缓冲见 `../shots/3ca-crash.txt`。
设备为MuMu Android12L/API32，1280×720；真车Android6运行和手势性能仍未验。

## 接手复核(2026-11-07)

接手第一轮按 `项目交接文档_2026-11-06.docx` 执行完毕：路径与Git核对一致（HEAD `e524cf5`，35改动+43未跟踪）、工作树完整备份至工程同级 `legacy_home_backup_2026-11-06`（1839文件/188MB，与源逐一致）、dist两APK SHA-256与交接文档逐字一致、MuMu恢复在线并补采交接时不可确认的状态（前台Home、装机即3ca候选包、偏好完整）。

原首例失败复核：同日6次执行（增强证据手动复现1次、原逻辑脚本1次、循环4次）全部通过，未能复现。原失败伴随23:04/23:21 system_server wtf与23:21:15崩溃、23:21:36重启，倾向判定为测试链路瞬时故障；未据此改动应用代码或阈值。

测试链路加固（`build/check-3ca-gestures.ps1`与`build/check-3ca-pages.ps1`，用例动作未改动）：两脚本原为无BOM UTF-8且含中文字符串，GBK代码页(936)机器上Windows PowerShell 5.1直接解析失败，已加BOM；adb输出按UTF8解码（修uiautomator dump中文XML转换失败）；Open打开页面后验证顶栈并重试；CheckTop兼容mResumedActivity与topResumedActivity；失败立即存证截图；负一屏菜单dump重试3次。原脚本的6项缺陷明细见接手记录。

证据文件（均已生成，2026-11-07）：手势矩阵7/7见 `../shots/3ca-gestures-regression.json`；整页矩阵5/5见 `../shots/3ca-pages-regression.json`；自检刷新95/0见 `../shots/3ca-selfcheck.txt`；crash缓冲历史无本应用记录见 `../shots/3ca-crash.txt`；偏好与倍率恢复、偏好MD5零漂移（`e3acfdbfcb545e50cb4a6dcd5eb3fc22`，与交接快照一致）见 `../shots/3ca-restored-state.json`。

仍未完成（与交接文档一致）：Android6真车验收与性能基线、备份/照片导入/媒体seek端到端、其他ROM兼容、原车接口第一批只读探测。本批复核不改变dist候选包状态，仍是待真车验收的3ca包。
