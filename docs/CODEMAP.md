# 傲哈桌面-CarFileD 代码地图（m200 · 2026-11-22 重写）

> 给后期更新（以及任何接手的 AI 会话）的入口地图。批次变更史看 CHANGELOG / DEV-SUMMARY，
> 本文只讲「东西在哪、约定是什么」。工程根：`F:\AI开发\DSH\傲桌面-CarFileD`。
> 规模：154 个 Java 文件 / 41,858 行。
>
> **快照声明**：以下包职责、规模与关键类行数均为 **m200 时点快照**，不代表当前批次。
> 当前版本/批次按根 `AGENTS.md` §1.1 现查 `app/build.gradle`、`CHANGELOG.md` 头条与 `DEV-SUMMARY.md` 最新节；
> m200 之后的新增类（如 m202 的 `data/CityLocator`）见文末「m202 新增」等增量节。改代码前先核对实际源码。

## 包职责（m200 快照）

| 包 | 文件/行 | 职责 | 关键类（行数） |
|---|---|---|---|
| `<root>` | 11 / 7331 | 五大 Activity + Application + **自检分域** | HomeActivity（1670，桌面壳）、SelfCheckActivity（591，自检骨架）、CheckDomain（81，分域基类）、CheckTimeMedia（767）、CheckGardenNight（591）、CheckLayout（393）、CheckSettings（192）、GardenActivity（941，负一屏）、AppDrawerActivity（1298）、SettingsActivity（715）、AppDisplay（Application） |
| `card/` | 8 / 1034 | 时间大卡内部卡片 | TimeCard（546，时钟/日期/天气/媒体宿主）、MediaCard（201）、MiniMediaCard（72）、CardView（55）、NavCard（51）、SystemCard（40）、LyricCard（35）、AppsCard（34） |
| `compat/` | 8 / 1021 | 与第三方（高德/嘟嘟/哈弗大灯协议）的兼容桥 | HavalHeadlights（252，远峰大灯降级跟随系统）、MapLauncher（195）、MapFloat（142，悬浮贴位协议）、AmapShortcut（109）、AmapDayNight（98）、GlobalActions（88）、AmapNavRefresh（82）、Overlay（55） |
| `data/` | 43 / 7950 | 偏好、数据与**纯策略层**（可离线断言） | Prefs（1164，全部偏好键唯一入口，布局键走 `_l` 后缀见 keyOf）、LyricsRepo（698）、NavCardStore（677）、WallpaperStore（617）、MediaBridge（602，PREV/TOGGLE/NEXT + transport）、TimeCardSizing（244）、RuntimeLog（242）、NightMode（235）、DayNightPolicy（219）、Cities（215）、Lunar（212）、AppRepository（203）、NavLightPolicy（185）、PageMotionPolicy（178）、WeatherHeaderPolicy（174）、AppIcons（154）、GardenBarPolicy（140）、OpenMeteoSource（129）、GardenDockStore（127）、MusicStripPolicy（114）、WeatherIconCode（112）、TimeApps（108）、WeatherCache（96）、GardenDockAlpha（56）等 43 个 |
| `dock/` | 4 / 1588 | Dock 栏 | DockView（1034，横/竖双排布 + `__grid/__dial` 内置项）、DockMenu（265，三档宽度面板）、DockMetrics（157，**尺寸口径唯一出口**）、DockStore（132） |
| `garden/` | 8 / 2914 | 负一屏自绘组件 | GardenView（797）、GardenSystemToggles（471，控制中心长条钮）、ControlCenterMenu（444，2×2 宫格菜单）、GardenMusicCard（437，封面 + 歌名歌手 + 三键自适应）、GardenDockSlots（359）、GardenVolumePopup（207）、GardenTone（119，**昼夜配色唯一出口**）、GardenWeather（80） |
| `menu/` | 3 / 573 | 桌面菜单区（m151/m153 自 HomeActivity 外迁） | HomeMenu（250，空白长按菜单 + 版式/添加/Dock/清理面板）、MapMenu（172，地图位轻点/长按菜单 + 偏移补偿）、WidgetMenu（151，组件长按菜单 + 透明度 + 目的地编辑） |
| `settings/` | 1 / 1446 | 设置页二级页构建 | Pages（1446，所有 populateXxx，m31 自 SettingsActivity 外迁） |
| `svc/` | 7 / 986 | 后台服务 | LyricNotificationListener（216，歌词源）、BootMapLaunch（178）、BootTaskRunner（160）、BootGuardService（149）、NavAccessibilityService（146）、GuardPolicy（85）、BootReceiver（52） |
| `ui/` | 34 / 7882 | 共享 UI 与浮层 | FilePickerActivity（640，应用内文件选择器）、FloatingStrip（553，三键导航）、WallpaperController（532）、Ui（491，调色板/绘制/密度换算）、WallpaperSettings（481）、AppGridView（473）、PresetPicker（415）、VideoWallpaper（354）、Sheet（347）、StatusBarView（342）、FloatingBall（316）、NotificationCapsule（300）、WeatherGlyph（217，**实心矢量天气图标**）、BallSettings（184）、NightSettings（171）、DotButton（154）、NavModeButton（147，导航模式切换钮）、**ImagePicker（104，文件选择统一入口）**、WeatherIcons（103）等 34 个 |
| `widget/` | 27 / 9133 | 桌面组件与版式引擎 | SlotGrid（1735，格子网格 + 全部手势语义）、ClockWidget（1653，翻页/表盘/导航卡）、LayoutPreset（901，预设几何引擎）、WeatherWidget（592）、MediaWidget（388）、NavButtonsWidget（378，回家/上班）、MediaControls（354）、QuickTogglesWidget（346）、TimeAppSlots（251）、LyricWidget（231）、MusicFxView（183）、WidgetRegistry（177）、NavTurnArrows（159）、LaunchCoverView（103）、MapSlotView（94）、MapMark（85）、TransportGlyph（56）等 27 个 |

## 巨型类分段地图

- **HomeActivity（1670）**：`buildUi`（chromeOverlay→root[信息栏+body]，applyChrome 按 dockSide
  重排 left/right/bottom/hidden）→ `populate/applyLayout`（预设几何→SlotGrid）→
  `placeDot/applyDot`（应用入口圆钮定位，**m183 起 applyDot 已挂载分支会回写 LayoutParams
  尺寸，否则换 Dock 档位时圆钮停在挂载那一刻的直径**）→ `refreshMapFloat/mapSync`
  （悬浮地图贴位唯一出口）→ `sheetObserver`（避让高德浮窗）。菜单区已外迁 `menu/`。
- **SlotGrid（1735）**：版式几何消费 + 全部手势——主分隔（isMainDivider：横屏竖条/竖屏横条）
  拖比例、分段缝（hasSegmentDividers：thirds/portrait）拖 SegmentSizing 权重 + 单击对调相邻卡；
  dividerBaseSegments 按物理格序拼（地图位按 mapSlot 插回）。
- **ClockWidget（1653）**：翻页样式（drawFlipClock）+ 表盘样式（drawDial）+ drawNavCard（导航中替换表盘）。
- **Prefs（1164）**：全部偏好键唯一读写入口。**布局键走 `_l` 后缀（keyOf）**——
  plain 键不读，真机 prefs 注入要写 `layout_preset_l` 这类键。
- **settings/Pages（1446）**：设置全部二级页构建（populateXxx），宿主壳 SettingsActivity 只留骨架。
- **DockView（1034）**：横/竖双排布 + `__grid/__dial` 内置项 + `plateBounds()`
  （绘制与命中的唯一矩形）+ 底栏音乐区 `drawMusicTransport`。

## 自检分域（m200 新增的结构）

自检 193 条断言按业务域拆成 4 个 `CheckDomain` 子类，`SelfCheckActivity` 只剩骨架
（结果收集 Sink + 渲染 SelfView + 失败排前的排序）：

| 文件 | 域 | 检查方法数 |
|---|---|---|
| `CheckSettings.java` | 开关控件 / 通知胶囊 / 壁纸设置页 / 设置分组顺序 | 4 |
| `CheckLayout.java` | 负一屏底栏几何 / 控制中心 / 分隔条手势 / 地图缩放隐藏 | 7（+ 内部 GridProbe 探针） |
| `CheckTimeMedia.java` | 时间卡几何/导航接管/表盘、音乐卡宽度、媒体源与元数据 | 11 |
| `CheckGardenNight.java` | 导航箭头/地图标记/夜间灯光、天气图标、昼夜配色 | 10 |

约定：子类里的检查方法都是**包内可见**（`void checkXxx()`，不带 private），
由 `SelfCheckActivity.collectRows()` 按原有顺序逐个调用——**顺序就是页面上的分组顺序，
改动它等于改 UI，别乱动**。断言体里 `this` 一律写成 `a()`（= `sink.activity()`）。
改自检断言要同步 `tools/checks/` 离线套件口径（30 套）。

## 硬约定（踩过的坑，动相关代码前先读）

1. **行尾/编码**：三文档与大部分 Java 为 CRLF（`bareLF=0` 是自检口径）；新生成的文件要用
   `io.open(..., newline="")` + 显式 `"\r\n".join()` 写，否则会混出裸 LF。
   **不要信 MSYS grep 的行尾输出**（会做文本翻译），按字节探测。
2. **Java 零 R 引用**（m145 红线）：离线检查对 app 源裸 javac（无 android.jar 的 R），
   资源在 Java 侧只能走 assets 流解码或 `resources.getIdentifier`。
3. **兄弟包限定引用必须 import + 简单名**（m151 新坑）：AGP 编译不传 `-sourcepath`，
   `menu.X` 这类包限定形式按文件进入顺序解析，会报「程序包不存在」。跨包一律 import 单类型。
4. **每批必跑离线检查**（30 套）：改码不跑检查 = 断言失步。
5. **prefs 真机注入**：整文件 push + **双 force-stop**（HOME 被杀会自动重启占住旧 SP 内存态，
   单杀会被覆写回）；布局键写 `_l` 后缀。
   更稳的做法是把 `force-stop → cp → am start` 串成同一条 adb shell 命令。
6. **MuMu**：adb 在 `build_env\android-sdk\platform-tools\adb.exe`，端口 7555（16384 备选），
   多设备时必须 `-s 127.0.0.1:7555`。
7. **Sheet 观察者静态单槽**：地图避让（closemap/showmap）靠它；onResume 约定接管/归还，
   onDestroy 不清槽。
8. **每批闭环**：根因 → 改码 → debug 实拍 → 装机自检（套数/数量按当批目标，历史 193/0 等只代表各自批次） → crash 空 →
   CHANGELOG 头条 / README 第2行 / DEV-SUMMARY 3ej → **不提交 git**（2026-11-13 起策略）。

## 提交与文档

- CHANGELOG：`## 日期（标题 · mNNN 开发版）` 头条（**无 BOM**）；
  README 第 2 行滚动摘要（**有 BOM**）；DEV-SUMMARY 尾部 `## 3ej1NN` 详述节（**有 BOM**）。
  三份均 CRLF、裸 LF=0。
- 修裸 LF 只能用字节遍历（regex 替换在本环境不生效），写回用 `UTF8Encoding($true/$false)` 控 BOM。
- `dist/` 存每批上车 release 包（`legacy-home-mNNN-release.apk`），不删旧包。
- 性能基线与优化档案：`docs/perf/PERF.md`（m146 起，冷启动/janky/PSS/包体四指标 + 复测锚点）。

### m202 新增

- data/CityLocator：天气城市自动定位。ensure(Context[,Runnable]) 单次定位，先 NETWORK 后 GPS，**拿到即 removeUpdates**（常驻监听只属于车速）；静态 locating 闸门；30 分钟节流用 elapsedRealtime 存 Prefs（跨断电重启要做负差值兜底）。Cities.nearest(lat,lon,maxKm) 就近匹配内置表，超半径返 null。ImagePicker（m200）是文件选择唯一出口。

---

## 5. 代码审查约定（改动前检查 + 资源与绘制性能）

以下约定与 `../AGENTS.md` §1.2 工程约束、§2.1 性能红线配套；上文各「唯一出口」原则仍然优先。

### 5.1 改动前检查

- 先搜索是否已有同职责工具类或唯一出口。
- 先读目标类对应分段说明，再读调用方和被调用方。
- 检查是否存在 Prefs 持久化、备份恢复或旧值迁移约定。
- 检查 Activity / View 生命周期及后台回调。
- 检查是否影响横竖屏、不同布局预设和负一屏。
- 检查是否影响 Android 6.0.1 API 23。
- 检查是否引入新的常驻对象、线程、缓存或权限。

### 5.2 图片与视频资源约定

- bounds 探测与正式解码必须使用正确的尺寸数据。
- 新建 `BitmapFactory.Options` 后，必须显式初始化 `inSampleSize`。
- 解码目标应以实际显示尺寸为依据，避免无意义地解码原图。
- 视频缩略图应有最大尺寸、缓存策略和失败降级。
- `MediaMetadataRetriever`、`MediaPlayer`、`Surface` / `SurfaceTexture` 必须有清晰释放路径。
- 异步缩略图回调必须验证目标 View 仍对应同一资源，避免旧任务覆盖新内容。
- 页面退出或设置页销毁后，不应持有 Activity 的强引用继续执行 UI 回调。

### 5.3 绘制与性能约定

- `onDraw()` 只消费预先准备的数据，不承担文件 IO、JSON 解析和对象创建。
- Paint、Rect、Path、数组等可复用对象优先作为字段持有。
- 动画停止时移除回调；不可见页面不应继续无意义刷新。
- 缓存必须说明上限、淘汰规则和释放时机。
- 性能优化必须用目标操作和数据证明，不能仅以「代码看起来更轻」作为结论。
