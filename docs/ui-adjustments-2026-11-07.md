# 用户-directed UI 调整批次 · 2026-11-07

> 状态：七项全部实现并在 MuMu（Android12L/API32）实测通过；294 项离线检查与 95 项装机自检全过，crash 缓冲零记录。**未定批次号/版本号，未入 dist**（dist 仍是被交接文档引用的 3ca 候选包，见文末待定项）。

用户在本批一次性提出七项调整，均为桌面与负一屏的交互/视觉修正：

## 改动清单

1. **音乐卡删除"来源·播放状态"行**（`widget/MediaWidget.java`）
   删除 sourceLine/compactSourceLine/updateSource 及 PackageManager 应用名查询；在播时第二行不再绘制，封面尺寸计算收回该行高度。空态（无权限/无播放）的引导语保留不受影响。桌面媒体卡与负一屏同源生效。

2. **负一屏车速/天气贴边对齐**（`garden/GardenView.java#drawRight`）
   天气从右列左端改为镜像贴右缘：图标在温度左侧、整组右对齐列右缘；温度大字与车速数字同基线（h*0.135），现象行与 GPS 行同基线（h*0.168）。

3. **负一屏歌词缩小/降透明度/换行**（`GardenView#drawLyrics`、`ui/Ui.java#wrap`）
   当前行 18sp→15sp、透明度 0.88；后三行 13sp→11sp、透明度递减 0.62/0.46/0.32；长句由省略号截断改为折行（当前句与后句各最多两行，排到迷你进度条上缘为止）。`Ui.wrap` 增加英文词边界回退（实测原实现把 "the" 劈成 "t|he"），中文行为不变。

4+5. **左侧双卡合并为单卡槽 + 上下滑动切换**（`GardenView`）
   空调控制/车辆状态两张竖排占位卡合并为一个卡槽：卡壳固定、页内容随 sidePos 平移并裁剪，松手后指数回弹（postInvalidateOnAnimation 驱动，onDraw 不分配）；右下双点页指示。手势：DOWN 落在卡槽内、竖向位移 > 横向 1.2 倍才判定翻页拖动（先于左滑退出判定），超过 35% 页高或同向快甩（±1400px/s）翻页，否则弹回；CANCEL/多指/退出前全部复位。几何：卡底边与右列音乐封面底边对齐（h*0.235+sideW*0.60），上缘保持开关排之下（h*0.30），高度 156px vs 封面 203px。

6. **删除横屏/竖屏布局选项，单套记忆**（`ui/PresetPicker.java`、`data/Prefs.java`、`SettingsActivity.java`）
   选择器删除"横屏布局/竖屏布局"与"跟横屏/单独选"两组按钮，副文案改"横竖屏共用一套；拖出来的小白条位置会记住"；`Prefs.keyOf` 固定落 `_l` 键（预设/比例/翻边/卡数偏移/行权重全部单套），删除 portraitFollow 与四个 ForDirection 函数；历史 "_p" 键不读不写，migrateDualLayout 保留（幂等，保证升级后 "_l" 有值）。选择预设后清除小白条旧几何与卡数偏移（与原选择语义一致）。设置页"桌面布局"卡副标题同步改为"（横竖屏共用一套）"。

7. **"三格 + 组件条"固定三格**（`widget/LayoutPreset.java#bar_grid`）
   原 `n = min(3, slotCount)` 在组件只有两个时整格只画两格，缩略图与名字对不上（用户报的图标错误）；改为固定 3 格，组件不足时空槽留白，真实布局与缩略图自动一致（缩略图本就按真实几何绘制）。

8. **负一屏删除迷你音乐进度条**（`GardenView#drawLyrics`，同日追加）
   进度显示由桌面媒体卡承担；歌词后句的下缘上限从 h*0.565 放宽到暗化罩下缘 h*0.60，腾出的空间多排一行。

9. **负一屏删除"已运行时长"**（`GardenView#drawFooter`，同日追加）
   页脚只留居中操作提示；`garden/GardenSystem.java` 整文件删除（唯一职责就是产该字符串），字段与 tick 调用一并清除。

10. **时间卡：表盘再缩一档 + 数字档日期行回归**（`data/TimeCardSizing.java`、`card/TimeCard.java`，同日追加）
    用户报"数字时钟模式空白太多同时丢失了日历"，参考野菜时间卡调整：
    - `DIAL_MIN_DP` 96→80（表盘/数字分界 122→106dp）：刻度表盘多缩小一档才切数字。
    - 数字档日期行回归：固定槽位贴底区（顶=净高-30dp，全显时行底离卡底 8dp），只放日期星期；64dp 起用 6dp 淡入（60~64dp 极限卡不放）。槽位不随 alpha 缩，拖动连续性可守（summaryTop 斜率 1）。
    - 数字档天气图标改贴卡右缘、与数字同排（半尺寸垂直居中于墨迹），不再紧跟数字墨迹——顶部"时间在左、天气在右"两端对齐。
    - 时钟盒在数字档不因日期行缩水（墨迹贴顶定位，盒下部本来就是空），字号不会被挤档。
    - 导航渐入带改挂"日历完整显示点"（148+34=182dp 起）而非切盘边界，保持"先日历完整、再导航滑入"的次序，避免降档后两渐变带在 140-148dp 打架。
    - 同步重写 `tools/checks/TimeCardSizingCheck.java`（72 项断言：105/106 边界、数字档贴底、导航带 182/196/210、盘档数字连续性按模式翻转豁免）与 `SelfCheckActivity` 时间卡段（新边界与新几何断言，±1px 舍入容差）。

11. **临时应用图标 + 应用页隐藏本体 + 桌面设置入口**（同日追加）
    - 临时启动图标：JDK java.awt 程序化绘制（深色圆角底 + 2×2 桌面格子母题 + 青绿强调块），
      192px PNG 落 `res/mipmap-xxxhdpi/ic_launcher.png`，清单补 `android:icon`（此前无 icon，
      系统给的是默认机器人图）。aapt badging 确认 `application-icon` 已指向该资源。
    - 应用页隐藏本体：`AppRepository.all()` 对本包所有入口跳过（原只挡"全部应用"防套娃），
      carfiled 不再出现在任何标签。
    - 「桌面设置」虚拟入口：原位置补一个 original=false 的伪应用（label=桌面设置，
      图标复用启动图标），点击进 `SettingsActivity`；抽屉长按菜单对本包入口直接忽略，
      杜绝对本体发起"应用信息/卸载"。
    - **ROM 坑（重要）**：`MAIN/LAUNCHER + NEW_TASK` 的显式启动对本体未导出页在 MuMu 上
      被 ROM 静默吞掉——ActivityTaskManager 受理 START 并打 "[KeepAlive] disabled"，
      但 Activity 永不 Displayed、无异常无崩溃。`AppRepository.launch` 对本包入口改走
      与应用页"桌面设置"标签相同的普通 Intent 路径后恢复。目标真机若复现同类问题，
      同一条修法已就位。

12. **应用页入口圆钮同步组件透明度**（`ui/DotButton.java`，同日追加）
    用户指出九点圆钮没跟上全局透明度设计。与 `DockView#applyPlateAlpha` 完全同口径：
    `max(0.15, alpha%)` 作用于圆底（CARD）与描边（EDGE），构造时初始化、onDraw 读一次
    全局值（同 Dock 的"设置页改完回来跟着变"机制，有同值短路不做每帧重绘）。九点保持
    原色——等同 Dock 图标不随底板变淡。实测 40%↔90% 切换圆钮底板与 Dock/卡片同步变化。

13. **桌面卡片采用野菜同款配色**（`ui/Ui.java`、`widget/WidgetHost.java`，同日追加）
    用户要求桌面卡片先采用野菜桌面配色。直接启动模拟器上的野菜本体
    （cn.wayecai.launcher）截屏采样其暗色模式的精确色值：
    - 卡底为微渐变：顶 `#162223` → 中段 `#1C2825` → 下部 `#25342B`（非单调，
      下中部最亮）；主文字 `#E8EEE2`（灰绿白）、日期等次要文字 `#93A08F`。
    - `WidgetHost` 卡壳由平铺色改为两段 TOP_BOTTOM 渐变（`#17231F→#233228`），
      圆角 20dp 与描边不变；`Ui.CARD/CARD_HI/EDGE` 全族转灰绿（Dock 底板、
      九点圆钮、抽屉/设置面板经全局引用自动跟随）。
    - `TEXT→#E8EEE2`、`TEXT_DIM→#93A08F`、`TEXT_FAINT→#5E6B5E`、`BG_SOFT`
      微调绿黑；`ACCENT/ACCENT_2` 仍走用户主题档不受影响。
    - 取样复核：空白区卡底与我们 `#213232` vs 野菜 `#25342B`，同族吻合。

14. **条三套布局补上组件条上方的横向小白条**（`widget/LayoutPreset.java`、
    `widget/SlotGrid.java`、`data/Prefs.java`，同日追加）
    用户指出条三套（单画+条 / 主副+条 / 三格+条）在组件条上方缺少横向小白条。
    - `frame()` 三个条分支各追加一条横向把手（条上缘缝隙带，全宽）；
      `bar_grid` 的把手追加在列缝之后，保持既有竖缝的列表下标不变
      （`checkStripGesture` 按下标取把手，自检兼容）。
    - 把手有实职：新增 `Prefs.barDp`（默认 96dp，与旧公式 h/4 在目标车机上的
      落点一致，夹 96~220dp），拖动按 dp 1:1 写入并即时重排；把手是条的上缘，
      手指向上=条变高、向下=条变矮（首版符号写反，实测后修正）。
    - `SlotGrid` 拖动分流：条上把手不走行权重/主分隔路径；长按复位任务
      （onRatioReset 复位的是主分隔比例）对条上把手不排。
    - **离线检查兼容**：`AppRepository` 曾引 `R.mipmap` 导致
      `RegistryMigrateCheck` 的源码编译图找不到 R 类（run.sh 用 -sourcepath
      对 android.jar 编译、无生成 R），改为运行时经 PackageManager 解析本体
      图标（日后换正式图标入口自动跟随）。
    - 实测：单画+条布局下把手拖动条高 96↔129dp 双向跟手并落盘；验证后已
      恢复用户原预设（split）与默认条高。

15. **删除设置"组件"页的六个组件开关**（`SettingsActivity.java`，同日追加）
    用户要求删除组件页里的组件开关。增删组件的既有路径（桌面长按菜单
    「添加组件 / 收起一张」）不受影响——卡片之间的缝与边缘留白永远够长按
    呼出菜单，设置页不再维护第二份组件清单，免得两处状态对不上。
    - `pageWidgets()` 只留样式区（组件样式 + 歌词样式）；
    - 导航副标题同步改为"组件样式与歌词样式"。
    - `Prefs.addWidget/removeWidget/normalizeOrder` 保留（桌面菜单在用）。

16. **负一屏开关排并入车辆状态页 + 侧卡与封面垂直居中 + 数字档日期行带天气**
    （`garden/GardenView.java`、`card/TimeCard.java`，同日追加）
    - 左列开关排（WiFi/蓝牙/热点/音量）从车速下方移入车辆状态页（页1）底部
      一行：`tgCy/tgCx/tgHit` 改为卡内几何，`pillHit` 加 `sidePage==1` 守卫
      （页0/其他位置不命中），`drawToggleRow` 由 `drawCarContent` 调用；
      音量 Sheet、点按切换逻辑原样保留。
    - 侧卡几何改为与右列音乐封面**垂直居中**（卡中心 = 封面中心），
      高度按合并后内容需要 150dp，上缘不越过车速块说明行（h*0.19）；
      空调页间距随加高适配。
    - 车辆状态页布局压缩：车身图缩小左置（34,48），门列表行距收窄，
      底部让位给开关行。
    - 时间卡数字档日期行加回天气（用户要求）：`updateSplitText` 恢复
      "日期在左、天气在右"与逐级降级链，右上天气图标保留。
    - 实测：车辆状态页四颗开关钮渲染、音量钮点按弹 Sheet；卡与封面居中；
      数字档日期行"11月7日 周六 · 阴/17°"两端对齐。

17. **时间卡吸附消失区域缩小**（`data/TimeCardSizing.java`、`widget/SlotGrid.java`，
    同日追加）
    用户要求小时间卡"吸附消失区域减小、还能再缩小一段"：
    - `MIN_HEIGHT_DP` 60→44dp：数字主行（贴顶8dp+半尺寸墨迹23dp+余量）39dp
      即成立，44dp 留呼吸空间；日期行 64dp 起淡入不变。
    - `snapPair` 吸附半径 30→12dp：中间高度松手不再被大半径吸到底，
      卡片能停在 44~84dp 的中间档。
    - `TimeCardSizingCheck` 收起断言 59/60→43/44 同步。
    - 实测：拖过旧 84dp 消失线后卡片仍以紧凑数字档可见（约66dp净高），
      媒体卡相应伸展。

18. **组件收敛为时间大卡+音乐卡，删除"恢复组件排列"，新增仪表盘布局**
    （`widget/WidgetRegistry.java`、`widget/LayoutPreset.java`、
    `data/Prefs.java`、`SettingsActivity.java`、`SelfCheckActivity.java`，同日追加）
    - 目录收敛：`WidgetRegistry.catalog()` 只保留 时间 + 媒体 两张（系统/
      小型音乐/歌词/导航/常用应用不再作为独立桌面组件；WidgetView 类保留，
      媒体卡内部的歌词/控件子块不受影响）；默认组件表同步收敛。
    - 「恢复组件排列」按钮删除（组件收敛后排列由小白条与预设承载）。
    - 新增 `dash` 仪表盘预设：时间大卡与媒体卡左右并排、无地图位，两列通高；
      中缝是主分隔（`isMainDivider` 认 dash），拖动走 split 比例口径，
      列宽对称夹 140dp 下限；`slotIds` 固定 time→media 编排，
      `slotCountFor/capacity/visibleSlotCount` 各补 dash 分支。
    - 自检目录断言 7→2 张；"添加组件"菜单随之只含未上桌的时间/媒体。
    - 实测：选择器 7 个预设含仪表盘（缩略图两列并排）；切换后时间大卡
      （表盘+日期天气+导航胶囊）与媒体卡左右铺满，中缝拖动两列跟手。

19. **组件条三修：下拉受限 / 左侧避让应用钮 / 三格+组件条补悬浮高德**
    （`data/Prefs.java`、`widget/BottomBarView.java`、`HomeActivity.java`、
    `widget/LayoutPreset.java`，同日追加）
    - 下拉受限：`clampBarDp` 下限 96→72dp——96 顶死时把手往下没有行程；
      72dp 仍容得下条内容。实测下拉 96→74 落盘。
    - 左侧避让：`BottomBarView` 新增 `setLeftDodge(px)`，时间块左缘 =
      16dp + 让位宽；宿主在圆钮尺寸变化处同步传入
      `dot.sizePx() + 10dp`（圆钮压在条上，时间文字不能被盖住）。
      实测条内时间文字从应用钮右侧起排。
    - 三格+组件条补悬浮高德：`bar_grid` 改 `hasMap=true`，frame() 格0 =
      地图位（AMap 悬浮窗贴位），格1/格2 = 媒体/时间卡；`slotCountFor`
      收敛为 2 卡、`capacity` 2；描述文案更新为"地图 + 两卡，下方组件"。
      地图与卡的边界缝照旧可拖（SegmentSizing 权重）。

20. **组件条改三段式：应用格 · 音乐控件 · 时间控件**（`widget/BottomBarView.java`
    整体重写，同日追加）
    用户要求底部组件条改为：左 3 个应用空格 · 中音乐控件 · 右时间控件。
    - 应用格镜像 `Prefs.dock` 前 3 格（含 `__dial` 等内置项，图标/启动/菜单
      与 Dock 同一套解析口径）；空格画虚线圆加号，点按走
      `DockMenu.openPickerForAdd`，长按走 `DockMenu.showItemMenu`
      （更换/移除与 Dock 完全同源）；图标按键缓存，键没变不重解析。
    - 内置项在本机解析不到应用时（模拟器无拨号器）按空格处理——虚线加号
      + 点按出"更换/移除"菜单给出修复路径，不留"应"字残块。
    - 音乐控件在剩余空间里水平居中（封面+歌名/艺人+三键），时间天气块
      右对齐（大数字+日期天气两行）；三键命中区随新位置更新。
    - 触摸重写：DOWN 记录命中格+按压反馈+长按任务，MOVE 超出 slop 取消，
      UP 分流媒体三键/应用格点按/长按已消费；九点圆钮让位宽度照旧生效。
    - 实测：三段渲染正确（2 个虚线空格 + 浏览器图标 | 尚未播放占位 | 
      08:22 右对齐）；点应用格弹出 Dock 同款菜单。

21. **应用页：删除返回按钮，顶部三钮均分，透出壁纸 + 推荐遮罩**
    （`AppDrawerActivity.java`，同日追加）
    - 返回按钮删除（含选择模式头部的同一颗）：退出靠系统返回/物理键；
      `IconButton` 引用与 backSize 一并清理。
    - 顶部三钮（原车应用/个人应用/桌面设置）等分一行：桌面设置由
      WRAP_CONTENT 改 weight=1，三块各占三分之一，8dp 间隙只做呼吸。
    - 抽屉透出壁纸：根背景由实色 `Ui.BG` 改为 PageBg——壁纸（与花园页
      同一条通道：wall_mode=2 照片优先，退系统壁纸）居中裁切铺满 +
      **推荐遮罩 55% 黑（`0x8C000000`，PageBg.MASK 常量，调透明度改这里）**；
      壁纸拿不到退纯底色，抽屉不会黑屏。选择模式头部同底。
    - 实测：壁纸山脉透出、图标与文字在遮罩上可读；三钮等分一行；
      原车/个人标签切换正常。

22. **设置页改三段式：一级左栏 · 二级中栏 · 开关/调值行**（`SettingsActivity.java`
    重构，同日追加）
    用户要求设置界面参考野菜三段式布局，行内有开关和调节按钮。
    - 新增中栏 `mid`（二级分类，148dp）与 `SUBS` 分组表：
      桌面布局→版式/主题壁纸/Dock 栏；组件→样式；导航→返回键/悬浮条；
      数据与权限→权限/天气/显示与备份；关于→关于。
      `subSel[tab]` 会话内记忆，`rebuildMid()` 重建选中态。
    - 右栏标题改为二级名，副标题 = 一级名 · 原副标题。
    - 新行型：`switchRow`（标签+说明左、自绘 `PillSwitch` 右，点行/点开关
      均翻转）与 `valueRow`（标签左、值+› 右，点行打开原面板）。
    - 行型替换：WiFi/蓝牙/保持亮屏/悬浮条 → 开关行；全局字号/天气城市/
      桌面布局/主题色/壁纸/Dock 栏/Dock 应用数量/桌面体检/通知/定位/
      悬浮窗/自动化任务/导出导入恢复出厂 → 调值行。
    - 实测：三栏渲染与二级切换正确；"显示与备份"页 WiFi(pill ON)/蓝牙(OFF)/
      保持亮屏(ON) 开关行 + 全局字号等调值行；WiFi 点按翻转往返正常。

23. **删除备份功能（导出/导入）**（`SettingsActivity.java`、`data/Prefs.java`，
    2026-11-09 用户要求）
    - 设置"其他设置→显示与备份"二级删除 导出备份/导入备份 两行；
      一键恢复初始保留，文案去掉备份引导。
    - `Prefs.snapshot/restore`（JSON 全量序列化/恢复，约 65 行）与
      SettingsActivity 的 `startExport/startImport/readUri/writeUri`、
      `REQ_EXPORT/REQ_IMPORT`、onActivityResult 备份分支一并删除。
    - 恢复出厂（factoryReset）保留（是重置不是备份）。
    - 注意：本轮删除曾只删 Prefs 半边即报完成，SettingsActivity 仍调用已删
      方法导致编译断——已补完并构建验证。备份/恢复端到端的 P1 验收项
      随功能删除作废（媒体 seek 端到端仍有效）。

24. **负一屏按钮方形化 + 布局优化**（`garden/GardenView.java`，2026-11-09 用户要求）
    - 车辆状态页底部四颗系统开关钮：圆形 → 圆角方形（r=12dp，圆角 30%），
      按压反馈与描边不变；命中区改为方形判定。
    - 空调页三颗功能钮（AC/净化/循环）同步方形化，并改为按卡宽等距分布
      （0.25/0.50/0.75）。

25. **控制模块可见性提升**（`garden/GardenView.java`，2026-11-09 用户要求）
    用户反馈侧卡控制模块在亮壁纸上可见性太低。
    - 卡底板由"白 6%"改为**深色半透明垫 58%**（`0xFF0A120E`）：内容对比
      大幅提升，仍保留少量壁纸透感；描边 10%→20%。
    - 门状态点、图标对比度同步提亮（0.30→0.45）。
    - 旧口径（白 6%）在雪景等亮部上几乎不可见，为本轮可见性问题的主因。
    - 实测：两页内容（门列表/开关排/AC 功能钮）在亮壁纸上清晰可辨。

26. **歌词暗化罩改椭圆径向渐变**（`garden/GardenView.java`，2026-11-09 用户要求）
    用户反馈歌词区方形蒙版边界太明显。`drawLyrics` 的暗化罩由纵向线性
    渐变矩形改为**椭圆径向渐变**：中心 (w/2, h*0.47)，半轴 0.30w × 0.17h
    （单位圆经画布缩放成椭圆，shader 仅在尺寸变化时重建，onDraw 零分配），
    透明→35% 黑（0.55 处平台）→透明平滑过渡，四周自然衰减无边界；
    亮度峰值较旧 40% 略降（椭圆覆盖外沿更柔）。
    - 实测：歌词周围暗化呈椭圆晕开，山体轮廓透过渐变可见，无方形切边。

27. **车辆状态页重绘：左右分区 + 汽车仿真图标**（`garden/GardenView.java`，2026-11-09 用户要求
    「车辆状态控件需要重新绘制，左右分开显示，汽车仿真图标」）
    `drawCarContent` 由「左侧简笔线框车身 + 右侧五行」改为**左右分区**：
    - **左区 = 汽车仿真俯视图**（车头朝上，占卡宽 46%）：四轮外露深色胶囊、
      后视镜小耳（压在车身下）、胶囊车身淡填充+描边、前/后风挡深色横带、
      座舱微亮带、引盖/尾箱浅横线、前白后红车灯各一对（图标细节非状态）。
      四门状态点贴门缝位置（±0.78 半宽，前门 -0.04L / 后门 +0.10L），
      尾门点在车尾外；灰=未知，数据接入后开=红关=绿，不显示假状态。
    - **右区 = 门锁状态列表**：「门锁状态」表头 + 五行（左前/右前/左后/右后/
      尾门），行左门名 + 右"--"；中缝 12% alpha 细分隔线。
    - 底部系统开关行（WiFi/蓝牙/热点/音量，方形钮）保留。
    - 门名/表头提为 `DOOR_NAMES`/`DOOR_HEADER` 静态常量，onDraw 零分配。
    - 实测（截图 `shots/car-page1-redraw.png`）：仿真俯视图层次清晰
      （风挡/座舱/车灯/门点各司其职），门点不再压后风挡带；右列表对齐。

28. **「一键恢复初始」确认文案去备份引导**（`SettingsActivity.java`，2026-11-09）
    备份功能删除后的残留文案修正：确认弹窗说明由
    「清空后不可找回（除非先导出过备份）」改为「将清空全部设置并恢复默认布局，
    不可找回」——不再引用已删除的导出备份能力。至此外份删除残留清零
    （startExport/startImport/readUri/writeUri、REQ_EXPORT/REQ_IMPORT、
    Prefs.snapshot/restore 与 org.json 导入此前均已删）。

29. **负一屏色系与桌面（导航页）同步**（`garden/GardenView.java`，2026-11-09 用户要求
    「负一屏色系需要和导航页同步」）
    负一屏侧卡壳此前是**硬编码绿黑垫 `0xFF0A120E`@58%**，游离在运行时调色板外：
    桌面组件卡是实底野菜绿（`Ui.CARD`+`Ui.EDGE`，昼=浅卡/夜=暗绿），负一屏卡是
    半透明黑绿，同屏两族色；昼夜切换也只有硬编码色不能跟随。现与桌面组件卡
    **同一套材质**：
    - 填充 `Ui.alpha(Ui.CARD, plateA)`、描边 `Ui.alpha(Ui.EDGE, plateA)`；
      `plateA` = 设置「组件透明度」按 `HomeActivity.styleAlphaFor` /
      `DockView.applyPlateAlpha` 同口径夹取（0.15 下限防呆），用户拉透明度时
      桌面卡与负一屏卡一起变。
    - **连带修复共享画笔污染**：车辆状态重绘时车身淡填充借用了 `pPanel`
      （卡壳底色画笔），下一帧起卡壳被染成车身残留的 TEXT 7%——第一版装机
      截图看似半透明垫实为此污染所致。车身填充改用本方法内逐段设色的
      `pGlyph`，`pPanel` 现在仅构造器设色一处。
    - 实测（`shots/palette-sync-night.png` / `shots/palette-sync-day.png`）：
      夜态卡壳=实底暗绿与桌面卡同族；强设 `night_mode=0`（白天）后卡壳自动
      转浅卡+深字，与桌面日态一致，验证后偏好已还原（原文件无 night_mode 键
      =默认夜间）。

30. **负一屏图标和封面占位精简**（`garden/GardenView.java`，2026-11-09）
    - 按用户最后修正，天气图标固定白色；系统/空调控制图标保持蓝色，关闭或占位态降低透明度。
    - 天气使用独立画笔，不再继承车辆图形对共享 pGlyph 的颜色；绘制前显式恢复填充样式。
    - 删除歌词上方蓝色强调横条及其画笔。
    - 无音乐封面时改为透明底、蓝色矩形描边，无音符和底色；真实封面仍正常显示。
    - 最终 debug 构建并安装 MuMu，装机自检97通过/0失败；截图 `shots/ui30-garden.png` 已实看，天气白色、无蓝条、矩形内壁纸透出。crash缓冲为空，测试前后偏好逐键差异0。
    - debug 316138字节，SHA256 `82B806D104C23455616733799E0A74FBB5C603AB3D5CBE5A2F0C4B846C187507`，证据 `docs/ui30-validation.json`。本轮未重跑无关纯策略和完整页面矩阵，release未重建。

31. **空封面白色圆角占位**（2026-11-09）
    - 空封面增加约15%白色半透明填充、80%白色高亮描边，描边2dp、圆角12dp，使用专用画笔；覆盖30号的蓝色直角描边方案。

32. **负一屏左下角深色应用入口**（2026-11-09）
    - 复用DotButton，新增深色材质构造选项，原桌面默认样式不变；尺寸沿用DockMetrics标准70dp/窄档56dp，左下14dp并避让系统insets。
    - 点击打开AppDrawerActivity，返回回到负一屏。GardenActivity增加FrameLayout承载内容与按钮，PageMotion作用于整个容器，按钮随页面进入退出与拖动。

33. **删除自动化任务**（2026-11-09）
    - 删除高级功能“计划任务”分类、其他设置“自动化任务”入口及配置面板。
    - 删除AutomationReceiver源码和清单注册，删除Prefs对应读写方法；旧auto_bt_home/auto_screen_home键不再读取或触发，开机守护独立保留。

34. **删除显示与备份并重新分组**（2026-11-09）
    - 其他设置二级为：显示控制、检查权限、天气、连接设置、维护与重置。
    - 全局字号移入显示控制；常亮只留一处；WiFi和蓝牙归连接设置；清除缓存和一键恢复初始归维护与重置；权限与天气原功能保留。
    - 最终debug315091字节，SHA256 `F6554CBA6B2CE7DE4CBB37AD02E0D8BA2BDB382913A619413E06A009730919B4`；已构建安装MuMu，97项自检全过，10项针对性交互检查全过。
    - 截图 `shots/ui34-garden.png`、`ui34-display.png`、`ui34-connections.png`、`ui34-maintenance.png`、`ui34-advanced.png` 均已实看；空封面样式、天气白色、深色入口正确。应用按钮→应用页→返回负一屏、左滑退出、短拖回弹及CANCEL通过。
    - crash缓冲为空；测试仅改settings_tab选中项，已恢复，最终偏好逐键差异0。证据 `docs/ui34-validation.json`、`ui34-interactions.json`、`shots/ui34-selfcheck.txt`、`ui34-crash.txt`。
    - 本轮无关纯策略未重跑，release未重建；未声称覆盖旧7+4全矩阵或Android6真车验收。

35. **Dock拆分位置与宽度**（2026-11-09）
    - 设置Dock栏分为Dock位置、Dock宽度、Dock应用数量三行。位置面板只选左侧/右侧/隐藏；宽度面板明确选标准/窄档；数量保持独立3至6格。
    - DockMenu新增showPositionSheet/showWidthSheet，桌面外观入口只链接位置与宽度；选数量后不再跳到综合外观面板。尺寸继续取DockMetrics，测试不改变应用数量。

36. **版式改名及默认桌面入口去重**（2026-11-09）
    - 桌面布局二级“版式”改为“桌面布局”，副标题同步；删除该页“设为默认桌面”，保留其他设置→显示控制→设置默认桌面。
    - 最终debug315404字节，SHA256 `B25BA3BB1131B2E5B49D473C3350C4FFBDC9E3EBC1A455885A6A50510BDB281E`；已构建安装，97项自检通过，crash缓冲为空。
    - 实测位置改右侧仅改dock_side，宽度改标准仅改dock_size，应用数量及Dock列表不变；数量面板仅打开未选减量，避免移除用户应用。三个面板和两处默认桌面入口去重截图已实看，见shots/ui36-*.png。
    - 测试前后差异仅dock_side/dock_size/settings_tab，已逐键恢复，最终差异0；docs/ui36-validation.json为验收台账。release未重建，本轮未跑无关离线策略和整页矩阵。

37. **昼夜切换延迟选项调整**（2026-11-09）
    - NightSettings的选项改为：立即切换、1、2、3、4、5、6、10、15、30秒；去掉60/120/300秒菜单项。手动昼夜选择仍立即生效，自动来源沿用原防抖策略；未改旧保存值兼容读取。
    - debug315413字节，SHA256 `F1E3E3B0DEFEB1CA360D565956F165525798BFFD5AAE50C261C254EB8356C895`，构建安装MuMu后自检97/0。
    - 实看列表顶部和滚动到底截图，30秒可完整显示并点击；实际选择1秒、30秒、立即切换均正确保存。测试后偏好恢复差异0，crash为空。证据docs/ui37-validation.json及shots/ui37-delay-*.png、ui37-selfcheck.txt、ui37-crash.txt。
    - 本轮仅菜单与保存验证，未新增或重跑无关纯策略测试，也未重建release。

38. **无障碍权限集中到检查权限**（2026-11-09）
    - 无障碍系统设置入口移到其他设置→检查权限，显示未开启、已开启未连接、已连接的实际状态；未就绪橙点随入口移到其他设置。
    - 高级功能原返回键分类只有权限入口，迁移后删掉空分类；保留小白点、悬浮条及实际无障碍返回服务，不改变授权状态。移除旧重复黄色提示条实现。

39. **第三列直接显示桌面布局选项**（2026-11-09）
    - 设置→桌面布局→桌面布局第三列直接内嵌全部预设缩略图，按可用宽度自动排列，点击保存并更新选中态；无需再点行打开浮层。
    - PresetPicker.inline复用原item缩略图和selectPreset统一保存，桌面长按入口仍可使用原浮层。保留比例、翻边与已有迁移，切预设仍清卡数偏移和旧行权重。
    - 首版装机发现ScrollView子项首次高度0导致空白，已改为onMeasure按宽度生成内容后测量，只有宽度变化重建；最终截图确认首次显示、点击选中和滚动到底仪表盘正常。
    - 最终debug315872字节，SHA256 `7A7358DCFB293657EDCD76A028C7885E5096AC22CE94C6C048DBE60E65E5AA0F`，构建安装后97项自检通过，7项针对性交互通过。
    - 无障碍行实际打开系统设置，未改授权；测完恢复预设、行权重与设置tab，逐键差异0，crash缓冲为空。证据docs/ui39-validation.json、ui39-interactions.json及shots/ui39-*.png、自检和crash日志。release未重建，未宣称完成真车或整页全矩阵。

40. **删除桌面布局内的重复壁纸入口**（2026-11-09）
    - 删除桌面布局→主题壁纸→壁纸行；组件设置→主题壁纸中的壁纸模式、导入与轮播入口保留，未更改壁纸偏好或图片。

41. **主题色改名并在第三列直接展开**（2026-11-09）
    - 桌面布局下二级“主题壁纸”改为“主题色”，第三列直接显示9套预设配色和8个自定义常用色，以两列色点卡片展示，点击保存并更新选中态，不再弹主题选择器。
    - 选择预设仍保存原主题索引；自定义常用色仍用索引9和theme_accent_hex，不改变旧存储语义；组件设置的“主题壁纸”分类不改名。
    - debug315770字节，SHA256 `3A7F319FA8978034DF036231EB17AE939B0DE686CA32C98E19BAEF6D81132D6D`，构建安装后自检97/0；7项针对性验证通过。
    - 实际点选橙/红索引2、自定义青碧索引9及色值3526856，均正确保存、未出现浮层；滚动及选中态截图已实看。组件壁纸入口仍在；未改壁纸或导入图片。
    - 测试后theme_accent/theme_accent_hex/settings_tab已恢复，逐键差异0，crash缓冲为空。证据docs/ui41-validation.json、ui41-interactions.json及shots/ui41-*.png/自检/crash日志。release未重建，无关离线策略与整页矩阵未重跑。

42. **歌词样式入口移至音乐设置**（2026-11-09）
    - 组件设置→音乐设置在关联音乐应用下新增歌词样式，原样式页移除对应卡片，仅留组件样式；继续打开原有颜色、字号、对齐和对时面板，存储与行为不变。
    - debug315771字节，SHA256 `951F23B7669701E3AD54FF8197193EF9200D7D8E7597AA17FEC31B739B902A70`；构建安装后97项自检通过。
    - 音乐设置新行、打开原歌词面板、样式页无重复、地图页不混入歌词入口均已截图核对；未修改歌词样式参数，偏好恢复差异0，crash缓冲为空。证据docs/ui42-validation.json及shots/ui42-*.png、自检/crash日志；release未重建。

43. **昼夜模式与切换延迟移至地图设置**（2026-11-09）
    - NightSettings拆分populateModeSettings与populateWallpaperSettings。地图设置在关联地图应用下显示昼夜模式、当前来源相关参数及切换延迟；主题壁纸只保留夜间壁纸更暗和壁纸配置。
    - 六来源、时间段、亮度阈值、日出日落位置及0/1/2/3/4/5/6/10/15/30秒延迟沿用原逻辑与偏好，不改变地图或系统主题同步边界。
    - debug315966字节，SHA256 `0D274A87247959474FD4804DF72A44E865E35777EF7E3D2884C20A2B84DD67C4`；构建安装后97项自检通过。
    - 地图设置三入口及两个面板已截图实看，主题壁纸无重复昼夜项且保留夜间加暗，音乐设置歌词样式仍在；共7项针对性检查通过。未改变昼夜或壁纸配置，已恢复本轮设置页选中项；比对另有strip_on变化，来源未确认，保留当前值不覆盖无关设置。crash缓冲为空。
    - 证据docs/ui43-validation.json、ui43-interactions.json及shots/ui43-*.png、自检/crash日志。release未重建；本轮只验入口迁移，未重跑自动来源长时段及全页面矩阵。

44. **负一屏音乐卡按参考图调整**（2026-11-09）
    - 新增GardenMusicPanel，使用Canvas绘制圆角半透明卡、大封面、曲目/歌手、进度和上一首/播放暂停/下一首；卡片与封面描边、进度、播放按钮跟随桌面Ui.ACCENT，天气仍为白色。
    - 复用MediaBridge和已有音乐关联入口，无新增轮询、整页位图或依赖。空封面为半透明底，不伪造歌曲时长；已知时长才允许拖动进度。拖动抬手提交，取消/多指不提交，切歌后不把旧拖动应用到新歌曲；封面区域仍可左滑退出。
    - 已安装无声MediaSession测试应用验证播放/暂停、切歌、seek及取消；空状态、媒体状态、橙色主题和恢复青色主题截图均已实看。测试应用现已卸载，未操作用户播放器播放。
    - UI44中间包319471字节；最终交付以UI45包为准。交互证据docs/ui44-interactions.json、shots/ui44-fixture-log.txt及ui44/ui45截图；首次直接启动页面的返回栈测试已用Home在下方的正确栈复验通过。

45. **设置增加显示负一屏开关**（2026-11-09）
    - 设置→桌面布局→桌面布局在预设列表上方新增“显示负一屏”，默认开启；保存为garden_enabled。关闭后隐藏桌面长按菜单入口，桌面右滑共用入口直接拦截；GardenActivity恢复时同样检查开关。重新开启即可恢复入口，保留原页面设置。
    - 最终debug319853字节，SHA256 `8BB28DBD54A71872564CE35BF7FC17BF11BFA0A18E19581441B7613E184FA032`，已覆盖dist并安装MuMu；97项自检通过、0失败。
    - 开关两态保存、默认开启、关闭菜单入口、关闭右滑、关闭直接恢复、开启菜单、开启直接进入、开启右滑、封面左滑退出共10项针对性检查全部通过；设置及音乐卡截图已实看。
    - 已恢复测试涉及主题色、设置选中项及负一屏开关（移除测试写入的新键以保持默认）；按exec-out读取原始XML比对，偏好差异0；测试MediaSession包已卸载，crash缓冲为空，最后返回桌面。
    - 证据docs/ui45-validation.json、ui45-interactions.json、shots/ui45-*.png及自检/crash日志。仅验证MuMu Android 12L针对性交互，未替代Android 6实车与完整布局矩阵验收。release未重建，Word交接仍为旧快照。

46. **野菜参考的中性亮边卡片与底色透明度**（2026-11-09）
    - Ui统一中性色：日间白色卡底、夜间黑色卡底，亮边固定半透明白色。主题色继续用于按钮图形、选中文字和进度，移除音乐卡外框/封面描边与卡片选中底片的主题染色；设置预设和应用页标签使用中性选中底片。
    - WidgetHost新增setPlateAlpha，只改变底板颜色的alpha；Home不再对整张WidgetHost调用setAlpha，保留文字、封面和控件的原透明度。全局widget_alpha、perWidgetAlpha优先级及15%下限沿用，SlotGrid/PageMotion的既有动画不变。
    - Dock、桌面圆钮、地图占位和负一屏卡壳共用中性底/亮边。GardenMusicPanel移除固定86%底色，改跟随全局组件透明度；播放圆底改为中性，播放/切歌图形使用主题色；无封面保留白色半透明底及高亮白框，天气仍白色。
    - 构建安装最终debug319668字节，SHA256 `B5C081C5D6FD193CC6B7F634A362802D1B9D9CACED16DEB41C54C21DA0DB2FA9`。MuMu装机自检97通过/0失败。
    - 昼/夜×绿/橙60%，夜绿20%/90%共6状态，每态桌面与负一屏均已截图实看；卡片中性采样、按钮跟随主题、底色透明度变化及封面/按钮保持清晰共15项检查通过。夜间桌面两次顺序截图的背景采样RGB最大差4，明确以5容差记录；负一屏中性区域主题对比为逐像素相同。未发送音乐控制命令，未改变用户播放器状态。
    - 测试后仅恢复night_mode、theme_accent、widget_alpha到本轮基线，完整偏好值比较差异0，返回桌面。crash缓冲含15:12已有SystemUI和应用管理器崩溃，前后字节相同，无本应用进程记录。
    - 证据docs/ui46-validation.json、shots/ui46-selfcheck.txt、ui46-crash.txt、ui46-home-matrix.png、ui46-garden-matrix.png及原始截图。本轮为外观与底色透明度验证，未重跑媒体传输/全布局矩阵或Android 6实车；release未重建，Word未重生成。

47. **切歌按钮使用中性色**（2026-11-09）
    - MediaControls为上一首/下一首独立使用复用画笔，日间纯黑、夜间浅白；按下时不再回到主题色。GardenMusicPanel同样区分切歌与播放颜色，无会话时仍降低可用态亮度，播放/暂停继续使用主题色。
    - 最终UI48包已核验桌面与负一屏昼夜截图，切歌图形采样为日间RGB(0,0,0)、夜间RGB(240,240,240)，播放图形仍为绿色主题；本轮未发送用户播放器播放或切歌命令。

48. **第三列直接调节组件透明度**（2026-11-09）
    - 组件设置二级“样式”改为“组件透明度”，第三列删除原组件样式卡片及文字颜色选择，直接显示当前百分比、原生SeekBar和快捷档位15/30/50/70/90/100%。旧文字偏好不主动覆盖，音乐设置中的歌词样式保留。
    - 滑块范围15%–100%、每1%可调，按键步进同为1%；触屏抬手后保存，按键/无障碍变更也保存。继续复用widget_alpha，单组件覆盖优先级不变。同步移除桌面单卡透明度面板中已失效的文字设置引导。
    - 最终debug320095字节，SHA256 `6AB17983A9BA0C231980BC61FF422AA79890E12CAF49894F7DEEB88303DE2783`，已构建安装并覆盖dist，97项自检通过/0失败。
    - 改名、无文字颜色入口、滑块和6快捷档位、15%/100%保存、滑动40%保存及最终包复验，加上桌面/负一屏昼夜控件颜色共20项检查通过；最终设置页及昼夜截图已实看。按键/无障碍保存分支完成代码检查，未另跑无障碍读屏端到端。
    - 早期偏好快照为70%，首次实际交互前设置页已是30%，恢复更新的测试前30%（见shots/ui48-opacity-before.png）；night_mode与settings_tab恢复早期值，其余当前偏好保留。与早期快照仅widget_alpha有此已说明差异。crash缓冲与测试前相同，只有系统/其他应用历史记录，无本应用崩溃。
    - 证据docs/ui48-validation.json、ui48-interactions.json、shots/ui48-selfcheck.txt、ui48-crash.txt、ui48-final-opacity.png及ui47-day/night-home/garden.png。未重建release、未重生成Word，仍需Android 6实车验收。

49. **提高时间表盘可读性**（2026-11-09）
    - 表盘大数字alpha由30%提高到82%，主/次刻度由34%/22%提高到86%/62%，12/3/6/9数字改88%中等字重。数字与指针增加细反差轮廓，日间浅色轮廓、夜间黑色轮廓，保持盘面几何与收缩档位。
    - 复用单个Paint，增加3次简单绘制，无阴影/离屏层/位图缓存。日夜15%/90%卡底四状态截图已实看（shots/ui49-dial-matrix.png）；UI53最终包再次核对表盘，夜间卡壳边缘按后续UI53要求改暗。

50. **时间卡单击关联应用，默认本桌面设置**（2026-11-09）
    - TimeCard单击打开关联应用，Prefs.time_package空值默认显式打开本应用SettingsActivity。组件设置末尾新增时间设置，不变更原有四个二级索引；第三列关联时间应用可选择其他已安装可启动应用或恢复默认（桌面设置）。
    - 复用已有AppDrawer关联选择，不允许关联本应用包造成循环。明确选择后失效只提示重新关联，不偷偷跳默认设置。时间卡增加移动距离判定，短拖/纵拖/多指不误开，原导航子按钮及父布局长按/右滑继续使用既有路径。
    - 默认进入桌面设置、取消选择保留默认、选择系统设置应用并打开、恢复默认后回到桌面设置、短拖/纵拖不打开、右滑进入负一屏、失效关联不回退均已验证。docs/ui50-validation.json保存UI50中间包321213字节证据；最终UI53包再次确认默认进入本桌面设置。
    - 本轮早期快照到UI50结束另有dock、night_delay、widget_alpha变化，保留当时最新设置；测试只恢复自己的配置，未覆盖无关值。crash含其他应用记录，无本应用进程崩溃。默认项以用户澄清的桌面设置为准。

51. **GPS卫星图标与无信号车速隐藏**（2026-11-09）
    - 新增共用Canvas GpsGlyph，桌面SpeedWidget与负一屏车速复用；无有效定位只显示带斜杠卫星，无权限用警示色，删去车速标题、GPS文字和“--”速度占位。有有效速度才显示数值与km/h，真实静止仍为0。
    - 定位监听、十秒时效、速度换算和停用时停止定位策略不变；SpeedWidget用内容描述保留无权限/搜星/无信号语义。未新增定位服务、轮询、图片资源；GPS图形绘制无临时对象。
    - 负一屏真实无定位截图已实看，既有SpeedFixPolicyCheck 11项通过；真实GPS行驶、权限切换及桌面导航卡的多尺寸实机表现仍需设备验收，不将模拟器图标验证等同真实速度验证。

52. **仅删除负一屏底部颜色渐变遮罩**（2026-11-09）
    - 按用户澄清删除pGradBottom及对应LinearGradient绘制，顶部遮罩、歌词局部暗化和卡片透明度继续保留；底部应用按钮和操作提示未删除。
    - 修正前后同为日间50%卡底，空白壁纸区RGB均值由约(158,162,165)降为(23,35,44)，底部不再叠82%浅色罩。shots/ui52-bottom-mask-before.png与ui53-day-garden.png均断言实际GardenActivity在前台后采集。

53. **夜间不使用白色描边**（2026-11-09）
    - Ui.EDGE日间仍为半透明白色，夜间为#303030暗边；桌面卡、Dock、地图占位、圆钮、设置及负一屏卡壳统一读此值。音乐封面边缘移除硬编码白色，同样随昼夜切换；天气图标和表盘刻度文字仍按自身可读性规则。
    - 最终debug321605字节，SHA256 `5F5CEFCD1DD26402DA8225D839C3145A232429CF5C79E196D50B8A7989D4A2B7`，已构建覆盖dist并装机，自检97通过/0失败，速度策略11通过/0失败。
    - 昼夜桌面与负一屏截图已实看；最终包默认时间卡进入桌面设置也复验通过。恢复本轮night_mode、widget_alpha和后续地图拖动的layout_ratio；相对UI53基线仅map_rect_mode从1改0（用户要求的尺寸修复，保留）。crash前后不变，无本应用记录。
    - 证据docs/ui53-validation.json、shots/ui53-*.png、自检/crash/速度策略日志。release未重建，Word未更新，Android 6实车及全布局矩阵仍待验收。

54. **悬浮高德当前设备尺寸修复**（2026-11-09）
    - 根因是当前设备map_rect_mode=1（宽高兼容），而安装版本按右/下边界解释w/h，导致地图槽[112,14][785,706]只显示约560px宽。MapFloat代码默认本已是精确模式，布局变化回调也正确，无需改协议或增加补偿比例。
    - 已将当前设备切回0（精确贴位），系统窗口属性实测(112,14)(673x692)，与地图卡槽完全一致；白条横向拖动后地图槽[112,14][841,706]，窗口同步为729×692。测试后恢复原布局比例，保留正确模式0。
    - 兼容模式仍保留给真正按宽高解释的其他版本；本次是设备配置修复，不强制覆盖其他车机模式。证据docs/ui54-map-validation.json、shots/ui54-map-fixed.png、ui54-map-resize.png与窗口/广播日志。

55. **收紧组件、小白条与Dock间距，应用按钮固定左下角**（2026-11-09）
    - SlotGrid.GAP_DP由本轮源码基线6收至4，LayoutPreset容量计算共用该值；桌面外侧留白4收至3dp，最终WidgetHost内边距8dp。可视小白条仍3dp宽，触摸扩展区域沿用，不能把缝缩小等同把命中也缩小。
    - Dock图标尺寸保留52/44dp，首尾留白4收至3dp，图标节距为图标+8/6dp；内部继续等距，六格标准宽度受屏高限制时统一缩放。标题区、时间基线和分隔线距离收紧，分隔线距边8dp；侧栏独立下移8dp，底栏旧绘制分支底片也收紧边距（当前产品已将底部位置归一为左侧，未重新开放底栏入口）。
    - 按用户澄清，应用按钮从Dock列独立到桌面FrameLayout覆盖层，固定屏幕左下，仍与Dock厚度同步尺寸；Dock保留底部安全空间。新增层不铺底色，不影响壁纸；Insets仍避让系统导航区。构建时补齐已有DockMetrics引用缺失的import。
    - 最终debug322105字节，SHA256 `3F5981B6D463C1179119A6D2A3F5017FAD444FAF242DFE9CE8F784BAACA2B38B`，已覆盖dist并安装，自检97通过/0失败。
    - 左窄3/4/6格、左标准6格、右标准4格、右窄6格六组截图已实看；每组第二格桌面设置命中与固定左下角应用按钮打开共12项真实点击通过。图标均分间隔和六格末项无裁切已目视核对。按钮测试时先收起外部地图浮窗，右Dock加外部浮窗遮挡组合不在本轮覆盖范围。
    - 在原左窄4格与高德浮窗同时显示时，地图槽[96,5][893,715]与窗口797×710匹配；白条左拖后槽[96,5][836,715]与740×710匹配，左下按钮也可打开应用页。首次向右拖起于0.68上限未变化，改用向左拖复验通过，未误判为拖动失效。
    - 已恢复dock_side/dock_size/dock_count/settings_tab及layout_ratio_l，本轮完整偏好值差异0；无本应用crash，最后返回原桌面。证据docs/ui55-validation.json、ui55-interactions.json、ui55-map-interaction.json、shots/ui55-*.png及自检/crash日志；Android6与完整布局矩阵未重跑，release及Word未更新。

56. **Dock拉长自适应**（2026-11-09）
    - 取消按应用数量限制侧栏高度，随可用区域拉长。保留顶部8dp；左侧预留独立应用按钮及安全间距，右侧延伸至底部4dp留白。图标按剩余区域均分，绘制与命中共用口径；应用按钮继续固定屏幕左下角。
    - MuMu1280×720：左窄3/4/6格高度均601px，左标准6格580px，右标准4格/右窄6格均699px。六组截图已实看，第二格设置与左下应用按钮共12项真实点击通过；测试时收起外部地图浮窗，未重测右Dock与外部浮窗组合。证据docs/ui56-interactions.json、shots/ui56-dock-matrix.png。

57. **组件透明度补齐0至100档位**（2026-11-09）
    - 快捷档位改为0/10/20/30/40/50/60/70/80/90/100%，分两行显示；滑条范围同步0–100、每1%精调。桌面卡壳、地图位、Dock、应用按钮及负一屏卡片均取消15%底限，0%仅清空底片，文字/控件/描边保持可见。
    - 单卡长按菜单同步每10%一档并保留跟随全局；当前值改用精确比较，避免10误选100。原有非整十值不强行迁移。单卡菜单未逐档点击，全局档位11项逐一保存通过，0/10/100桌面截图已核对，选项截图shots/ui57-opacity-options.png。

58. **时间设置改为组件关联**（2026-11-09）
    - 组件设置中原“时间设置”在原索引4改名“组件关联”，第三列直接显示时间卡片关联、音乐卡片关联、地图卡片关联；音乐/地图原分类内的重复关联行移到这里，歌词样式和昼夜设置仍在各自分类。
    - 沿用time_package/music_package/map_package，无数据迁移；时间空值默认桌面设置，音乐/地图空值继续自动选择。三个关联面板及其应用选择页共6项检查通过，进入后取消未改原关联值；实际选择落盘/恢复默认沿用既有实现，本轮未重复全流程。
    - 三项合并最终debug322180字节，SHA256 `15C8255520F495520516AA66272F43E9F762882D320926FFFE7619F5D07B9399`，dist已同步并装机。97项自检通过，29项针对性交互通过；测试前最新透明度为30%，已恢复该值及左窄4格，完整偏好差异0。crash缓冲与基线完全相同、无本应用记录。报告docs/ui58-validation.json、docs/ui57-58-interactions.json及shots/ui58-*.png。Android6真机/完整布局矩阵、右Dock外部地图组合未覆盖；release与Word未重建。

59. **删除纯色底和关闭壁纸入口**（2026-11-09）
    - 按设置项精简理解，删除“纯色底”“关闭壁纸”两行；不更改用户当前壁纸，不删除已有图片。历史OFF/COLOR模式继续兼容，避免升级时改动旧配置。

60. **本地视频壁纸替换系统动态壁纸选择器**（2026-11-09）
    - “选择系统动态壁纸”改为“选择视频壁纸”，通过video/*系统文件选择器选择一段本地视频，不再跳转系统动态壁纸应用列表。后台复制到内部files/wallpapers/video_UUID.mp4，128MB及1080P总像素限制；校验尺寸和时长，不提取帧、不引依赖，失败删除本次文件并保留旧选择。成功提交wall_mode=5及wall_video_file，仅清理受控旧视频，不修改静态/轮播图配置。
    - 三页WallpaperController复用VideoWallpaper，TextureView+单MediaPlayer静音循环、按中心裁切填满；onPause释放解码器和Surface，onDestroy移除视频层。视频与昼夜/抽屉遮罩在同一页面容器内，跟随原PageMotion手势。视频不可用时隐藏视频层，显示原图片兜底，不自动改偏好。
    - AppDrawer用FrameLayout包装原LinearLayout以容纳背景视频；Garden壁纸改为父page承载，并给GardenView显式透明背景，防止原无背景实色兜底覆盖壁纸。导入设置回调由当前container强持有，避免后台导入期间GC导致完成刷新丢失。
    - 204323字节、640×360 H264录屏样本经真实文件选择器导入，内部复制SHA与原样本一致；桌面不同时刻视频帧变化、应用页、负一屏视频已目视核对，超过片长仍播放，负一屏左滑退出正确。日志显示页面切换PLAY/RELEASE配对，设置页无本应用播放器活动；样本为验收临时录屏，并非交付壁纸。
    - 取消选择与无效MP4导入均完整偏好不变，失败无残留新视频；模拟文件丢失可回退原图。最终debug327202字节，SHA256 `BADB7527BAE317BCAFE99539AB53CA83EF7A3941D84751F24B021048E9536424`，已同步dist并安装；97项自检及10项针对性检查通过。报告docs/ui60-validation.json，视频生命周期shots/ui60-video-lifecycle-final.txt，截图shots/ui60-final-*.png。Android6真机解码器/温升与长时运行、不同视频编码/分辨率矩阵、128MB边界尚待验证，不保证任意视频都能解码。

61. **删除使用当前系统壁纸入口**（2026-11-09）
    - 主题壁纸保留静态图片、轮播图片/间隔和选择视频壁纸；移除“使用当前系统壁纸”一行，历史SYSTEM模式及控制器兼容仍保留，不强制迁移旧用户。
    - 最终设置页四个旧入口不存在、video/*选择器可用已实测。本轮测试前wall_mode=2静态图，测试后已完整恢复，偏好差异0，生成视频与外部测试文件已清理。crash缓冲与测试前相同，无本应用记录。release与Word未重建。

62. **天气移入连接设置**（2026-11-09）
    - 删除其他设置下独立“天气”二级分类，天气城市及共用城市说明移到连接设置的WiFi、蓝牙之后。原城市选择/缓存代码不变，不迁移偏好；维护与重置分支同步前移，避免旧数字索引串页。日出日落来源缺位置提示同步新路径。
    - 连接设置存在天气城市/WiFi/蓝牙、独立天气分类不存在、城市面板打开后取消不改配置、维护路由正确，装机已验；截图shots/ui65-connections.png、ui65-city-sheet.png。

63. **开关类统一为参考图灰轨白钮样式**（2026-11-09）
    - 新增共享ToggleRow：关闭夜间#292929轨道、白色圆钮在左；开启主题色轨道、圆钮在右，日间灰轨适配浅色背景。夜间壁纸更暗不再显示独立“已开启/已关闭”文字；小白点显示/始终显示、原SettingsActivity开关行共用该组件。
    - 原内嵌PillSwitch移除；整行/右侧圆钮均为同一点击目标，Checkable与无障碍Switch状态同步，禁用不回调。保留功能说明；权限状态与现代Android只能跳转系统的WiFi/蓝牙等项目仍为状态/导航行，不伪装可直接切换。绘制复用Paint/RectF，昼夜值在创建时读取，onDraw不查偏好、不分配对象。
    - SelfCheck旧PillSwitch断言已改为真实ToggleRow点击，首次编译暴露旧引用后已修正并成功构建；最终97项自检通过，包含单次回调、无递归和禁用断言。真实夜间壁纸及小白点始终显示开/关保存与整行恢复已验，截图shots/ui65-toggle-off/on.png、ui65-ball-switches.png、ui65-display.png。日间完整截图矩阵和Android6真机未重跑。

64. **无障碍返回服务改名**（2026-11-09）
    - strings.xml的a11y_label由“桌面返回键”改为“carfiled桌面返回”，FloatingBall缺服务提示同步。包名、服务组件名、权限与行为不变；系统无障碍列表真实截图已显示新名字，未自动打开系统授权。证据shots/ui65-accessibility.png。

65. **系统设置从关于移到其他设置**（2026-11-09）
    - 关于页删除“系统设置”卡，仅保留版本/桌面说明；同一ACTION_SETTINGS入口移到其他设置→显示控制第一行。实际打开系统设置、返回及关于页无重复入口检查通过，截图shots/ui65-about.png、ui65-display.png。
    - 合并最终debug327501字节，SHA256 `EB27D0822CB4C7A854851B12B35D1A5C4E2D316EF3729038AE49AB8626E2B3DF`，已同步dist并安装。97项自检、11项针对性交互检查通过，无本应用crash且缓冲与基线一致。
    - 已恢复本轮settings_tab/night_wall_darker/stay_on/ball_always；完整偏好对比仅多出无关lyric_color=1，测试没有修改歌词颜色，因此保留现值，未用旧快照覆盖。最终返回桌面。报告docs/ui65-validation.json及ui65-interactions.json；release、Word未重建，Android6与完整昼夜矩阵未覆盖。

66. **全局字号并入桌面布局**（2026-11-09，Codex 批次补录）
    字号设置（`Prefs.font_scale_pct`，80–200）归入「桌面布局」页；取消操作不改当前值
    （fontCancelUnchanged）；原「显示控制」中的字体入口移除（fontRemovedFromDisplay）。
    证据 `docs/ui68-interactions.json`：fontAtDesktopLayout/fontOptionsRetained/
    fontCancelUnchanged/fontRemovedFromDisplay 均 true。
    （本段 66-73 为 Codex 批次补录，编号按主题归组，逐项断言以证据 json 为准。）

67. **负一屏歌词四行结构确认与旧合并行删除**（2026-11-09，Codex 批次补录）
    歌词维持「当前行 + 后三行」四行结构，旧合并行删除（fourLyricRows/
    oldCombinedRowRemoved 均 true）。同 json 中 lyricColorSaved=false：颜色落盘
    一次未通过，后续 69-73 批修复（ui73 中 lyricColorSaved=true）。

68-70. **歌词样式细化**（2026-11-09，Codex 批次补录）
    歌词颜色、字号、对齐、延迟（lyric_delay）、提前（lyric_advance）与重置六项
    全部落盘验证通过（ui73-interactions.json 六项均 true）。

71. **昼夜设置项改名**（2026-11-09，Codex 批次补录）
    昼夜相关设置项文案重命名（dayNightRenamed=true），功能逻辑不变。

72. **开机任务设置页**（2026-11-09，Codex 批次补录）
    新增 `ui/BootTaskSettings` 与 `svc/BootTaskRunner`（`boot_tasks_json`，15 分钟
    窗口，桌面真正获焦后才安排一次性回调）；禁用的任务不入队
    （disabledTaskNotQueued=true）。注意：这是开机任务链（UI73 重构），
    与 UI31-34 已整链删除的应用内自动化（AutomationReceiver 等）不是同一条链。

73. **开机延迟启动地图**（2026-11-09，Codex 批次补录）
    `svc/BootMapLaunch`：开机事件只登记一次，延迟到期后请求启动关联地图
    （bootMapLaunchRequested=true，延迟执行 quickBootTaskDelayExecuted=true），
    同一开机事件去重不重复入队（duplicateBootNotRequeued=true）；系统可能限制
    后台启动，证据 json 标注「已请求启动（系统可能限制后台启动）」。
    证据 `docs/ui73-boot-event.json`。

74. **删除时间卡车速区块**（2026-11-10，用户要求）
    TimeCard 移除 SpeedWidget 子块及全部接线（字段/测量/摆放/alpha/激活）；
    TimeCardSizing 删 speedTop/speedHeight/speedAlpha 与 SPEED_* 常量（原 296dp
    起利用剩余空白渐显车速的逻辑整体退场）。断言同步：
    TimeCardSizingCheck 车速用例改为高卡时钟盒不随高度增长、导航贴底
    几何断言（72→70项）；装机自检时间卡段改四子块
    （clock/summary/nav/weather）并新增「车速区块已删除且未挂载无残留」
    断言。负一屏车速块与 SpeedFixPolicy 不受影响。

75. **split 预设底部挂组件条（应用栏格子）**（2026-11-10，用户要求）
    一主2卡（split）横屏底部挂载底部组件条（应用格三格镜像 Dock |
    音乐控件 | 时间天气）；主区高度先让出条高（barDp，默认
    96dp）与条把手区，条上小白条拖条高口径与条三套一致。实现：
    LayoutPreset.hasStrip 加 split，frame 横屏分支出口 addStrip 统一补条几何
    （把手追加在列表末尾，get(0) 仍是主分隔）；缩略图走 frame()
    自动跟随。竖屏不挂条（车机主形态为横屏，竖屏独显卡断言保持
    原语义）。**连带修复**：条把手原用 `!vertical && hasStrip()` 判定，
    split 的横向行把手被误劫持成条高拖动（自检抓到「未产生有效
    权重」）——改为 Grip.stripGrip 类型标记（四处条把手标 true），
    SlotGrid 三处判定改用把手自身标记。自检独显断言同步（显示卡底
    =主区底、行把手取倒数第二）。

    **75 追记（同日用户报「一主2卡布局错误」修复）**：挂条后右列可用高变短，
    默认权重把时间大卡压成 130dp 小表盘、媒体行反超——主次颠倒。修法：
    split+条时默认分配按时间大卡完整档保底（表盘+日期 148dp + 导航渐显带
    62dp = 210dp，slot 口径再加宿主 8dp×2，否则净高不足、导航带半滑入
    被裁）；媒体行放不下时保持紧凑档（封面占位+三键），音乐信息
    由条中段同步承载；拖动钳制（collapseFirst）保持原物理下限，
    行权重自由度不变。装机复验：时间大卡完整（表盘+日期+
    回家/上班贴底）、媒体紧凐档在下、底部条就位；自检 98/0、
    13 套纯 Java 全绿、crash 0。

76. **回退 split 底部组件条**（2026-11-10，用户要求「不再底栏增加应用栏」）
    第 75 项及其布局错误修复整体回退：hasStrip 移出 split、frame 的 split
    分支与 allocSplitRows 的 210dp 保底、addStrip helper 全部撤除，底部不再
    出现应用栏。保留：第 74 项车速删除；Grip.stripGrip 类型标记与
    SlotGrid 把手自身标记判定（对条三套行为等价、更明确）；自检
    泛化断言（strip==null 时与原断言等价）。装机复验：split 恢复
    时间大卡+完整媒体空态、无底栏；自检 97/0、13 套纯 Java 全绿、
    crash 0。流程教训补记：装机自检的把手拖动模拟会落盘
    split_row_w 等偏好键——自检前后必须备份/清理偏好（Codex
    交接早已写明，本轮补执行），本轮已清理残留并验证零漂移。

77. **时间大卡底端应用格子 + 双开关 + 数量调节**（2026-11-10，用户要求）
    时间大卡内部底端新增应用格子行（新组件 widget/TimeAppSlots）：
    空格画虚线圆加号占位（与 Dock 空格同族画法：路径描边圆+
    DashPathEffect，附图样式），点击弹应用选择页回填；实格画
    圆底+图标，点击启动、长按弹更换/清空。格子受时间卡约束：
    与导航带合为一条「底端带」整体滑入（TimeCardSizing 带高按开关
    拼装：格子 70dp+/导航 34dp，日历完整点之后才滑入，净高不够
    不显示）。设置：组件设置新增二级「时间卡片」（显示导航
    按钮/显示应用格子两开关 + 应用格子数量 1–4 面板）；「组件
    透明度」入口与读回改名「组件透明」。存储：data/TimeApps
    （time_apps_count/time_apps_json，与 Dock 独立），选择回传走独立请求
    码、HomeActivity.onActivityResult 分流刷新。几何保留旧签名重载：
    compute 新增 appsOn/navOn 参数，旧签名=格子关/导航开逐项一致（断言
    在案）；装机自检跑前临时关格子开关、finally 恢复用户值
    （测试零漂移）。验证：格子行显示/选择页回填/设置页
    三行截图全对；自检 97/0、13 套纯 Java 全绿（timecardsizing
    70→76 项）、修复后 crash 0。修复过程中两个自伤：
    TimeCard 构造顺序（stage 先于 apps 导致 addView(null) 启动崩溃，
    已换序）；带几何滑入模型首版将 apps 行定位在 nav 上方
    固定贴底 8dp，与带滑入不同步——终版改为带内贴底
    （appsTop = 带顶 + bandH - appsH）。

78. **顶缘对齐：侧栏 Dock 板顶 8dp→3dp**（2026-11-10，用户要求）
    - 根因：组件壳顶 = SlotGrid 外侧留白 3dp（HomeActivity:176 的 pad、:220 的 grid.setPadding(pad,pad,pad,pad)）；Dock 板顶 = HomeActivity:459 的 dockCol.setPadding(0, Ui.dp(SIDE_TOP_DP), 0, 0)，原 8dp 使板顶低 5dp。Ui.dp 用 max(density,1.75) 地板，MuMu 上 8dp=14px、3dp=5px，差 9px —— 会话「低 9px」是像素口径，「低 5dp」是 dp 口径，一致不矛盾。
    - 改动：dock/DockMetrics.SIDE_TOP_DP 8→3，注释改为解释「为什么」（对齐口径、推翻 55/56 项、DIVIDER_INSET_DP 不随之改）。文件为纯 CRLF，按字节替换保留行尾，改后 grep=3、bare LF=0、除该块外字节未变。
    - 影响面：全工程仅定义与 HomeActivity:459 两处引用，只在左右侧栏 vertical 分支生效；竖栏 plateBounds 取 (0,0,width,height) 且与命中同源，胶囊顶上移约 9px、DockView 可用高度 +9px、图标均分节距微增，无需改命中测试；底栏/hidden 分支、13 套纯 Java 与装机自检断言均不涉及该常量。
    - 验证：debug 347291B（SHA256 dba29193…），MuMu 三组截图（左标准4格 / 左窄 / 右标准）实看顶缘齐平，像素量化三处顶缘同在 y=4→5；自检 97/0、13 套全绿、crash 清空冷重启后 0 条、偏好零漂移、设备还原。
    - 推翻旧结论：第 55 项「侧栏独立下移 8dp」、第 56 项「保留顶部 8dp」自此不再适用，后续按 3dp 口径；第 55/56 项历史验证记录保留不改。
    - 流程教训（本笔实测）：注入 shared_prefs 时 run-as sh -c 'cat src > dst' 在 src 缺失时会先截断 dst，须先 push 成功并加 test -f 保护；adb push 用 Windows 路径 C:/...（Git Bash 的 /c/... 会 cannot stat）。本次偏好曾被截断，已按会话基线 1729B/27 键原样回灌并逐字节校验 MATCH。
    - 证据：shots/ui78-01-left-default.png、ui78-02-left-narrow.png、ui78-03-right-standard.png、ui78-04-restored.png（偏好恢复态）、ui78-05-final.png；docs/checks.json。

79. **时间卡应用格子改 Dock 同款 + 长按不再抬整卡**（2026-11-10，用户要求；UI79）
    - 根因①（圆底）：`TimeAppSlots:110-111` 用 `pPlate.setAlpha(Math.round(getAlpha()*255))` 把 `Ui.alpha(Ui.TEXT,0.08f)` 的 8% 覆盖成 255，实格变成实心纯白圆套小图标；Dock 实格是 `it.icon.draw(cv)` 直接铺满 iconSize、没有额外底板（`DockView.java:527-531`）。放大截图两边比对确认。
    - 根因②（同时触发）：`SlotGrid.onInterceptTouchEvent:767-770` 在 DOWN 落到任意 WidgetHost（含时间卡）时无条件 `postDelayed(pickupTask)`；`TimeAppSlots:169` 又排 `longTask`，两者同刻到点 → `pickUp()` 抬卡+震动，UP 走 `onHoldReleased()→callback.onWidgetMenu()` 弹组件菜单，`Sheet.show` 不移除旧浮层（`Sheet.java:248`）直接叠第二层，组件菜单盖住格子菜单。设备复现：长按格子 1 (982,465) 800ms 弹的是「移除这个组件/添加组件/这张卡的样式」。请求码 Dock `0x0D0C` / 时间卡 `0x0D0E` 不冲突，已排除「替换结果写两边」。
    - 改动：删 `pPlate` 字段/构造初始化/`drawCircle`/`setAlpha`；实格 side 由 `d*0.56f` 改 `Math.round(d)`（48dp，与空格虚线圆同径、与 Dock 铺满同口径）；ACTION_DOWN 命中格子时沿 `ViewParent` 父链找 `SlotGrid` 调新增的包内 `cancelPendingPickup()`；`SlotGrid` 新增该方法只 `removeCallbacks(pickupTask)` + `pickedChild=-1`，不复用 `private cancelPickup()`（那支还会清 blankTask/picked/moving/disallowParentIntercept）。卡片主体长按、拖动、短按、右滑进出负一屏全部照旧。`TimeCardSizing` 仅第 30 行注释同步，`APPS_HEIGHT_DP` 等数值不动。
    - 类注释改写「为什么」：8% 被 setAlpha 覆盖成纯白、淡入应由 `View.setAlpha` 统一合成、父级拾起计时器冲突。`TimeAppSlots/SlotGrid/TimeCardSizing` 三个文件是纯 LF，按字节替换保留行尾。
    - 验证：装机截图实看两实格无白圆底、图标铺满、空格虚线加号保留；长按格子只出「时间卡格子 1 / 更换应用 / 清空这一格」且卡不被抬起（`ui79-02`）；长按卡片主体仍出「时间」组件菜单（`ui79-03`）；短按空格进 `AppDrawerActivity`（`ui79-04`）；Dock 长按出「浏览器 / 更换应用 / 从 Dock 栏移除」无叠加（`ui79-05`）；UI78 顶缘齐平无回归（`ui79-01/06`）；自检 97/0、13 套全绿、crash 0、偏好零漂移。
    - 推翻旧结论：第 77 项「填了应用画圆底 + 图标」自此不再适用，后续按「实格只画图标铺满 d」口径；第 77 项历史验证记录保留不改。
    - 证据：`shots/ui79-01..06`、`docs/checks.json`。

80. **负一屏删除车辆状态页 + 四颗系统开关先并入空调卡**（2026-11-10，用户要求；UI80）
    - 现状：左列原是一张两页卡槽（页0 空调控制 / 页1 车辆状态，上下滑动翻页），`drawToggleRow`（WiFi/蓝牙/热点/音量四颗圆角方钮）由 `drawCarContent` 调用、挂在页1底部 `card.bottom-24dp`；`tgHit/pillHit` 都有 `sidePage!=1` 守卫，页0 点不到。卡高 150dp、卡中心=右列音乐封面中心、上缘不越 `h*0.19`。
    - 改动：删 `drawCarContent` 整段（6854B）、`DOOR_HEADER/DOOR_NAMES`、页指示点、两页平移/裁剪/回弹动画，以及 `sidePage/sidePos/sideAnimating/sideTouch/sideDrag/sideLastY/sideLastMoveAt/sideVy` 全部字段与 DOWN/MOVE/UP/CANCEL/`prepareForExit` 里的翻页分支；`drawToggleRow` 改由 `drawSideCard` 在 `cv.clipRect(card)` 内调用；`tgHit` 去掉页码守卫改 `sideCard(w,h).contains(x,y)` 兜底、`pillHit` 同步去守卫。AC 三颗占位小钮 `chipCy 106→88dp`，与开关行（圆心 126dp）留 18dp 间隙，卡高/居中/上缘一个数都不动。类注释写明删页理由（2G 红线不养死代码）与「先」的含义（日后有独立归宿只需挪 `drawToggleRow` 与 `tgCy/tgCx`）。
    - 不动：四钮读态 `pollToggles`/`actToggle`/音量 Sheet、GPS 车速、天气、歌词、音乐卡、左滑退出、长按歌词菜单、桌面 Dock、dist 两包、release。
    - 编码：`GardenView.java` 是纯 CRLF（与 UI79 三个文件的纯 LF、四份文档的 BOM+CRLF 都不同），按 CRLF 字节级替换；改后 bare LF=0、11 个死代码标识全部清零，文件 68711B→58410B。
    - 验证：装机负一屏只剩空调控制单页、无页指示点、四钮在卡底部与 AC 小钮有明显间距不重叠、无汽车俯视图/门锁状态（`ui80-01`）；卡内上滑不再翻页（`ui80-02`）；音量 Sheet「媒体音量 0/25/50/75/100%」正常（`ui80-03`）；WiFi 点按在 Android 12 打开系统「互联网」面板（WLAN 已连接 ASUS_a4419bd5a17c，未改设备开关态，`ui80-04`）；左滑退出回 `HomeActivity`；自检 97/0、13 套全绿、crash 0、偏好零漂移。
    - 推翻旧结论：第 16 项「开关排并入车辆状态页（页1）底部」、第 24 项「车辆状态页底部四颗系统开关钮」、第 27 项「车辆状态页重绘：左右分区」自此不再适用，后续按「单张空调卡 + 底部开关行」口径；三项历史验证记录保留不改。README §4.40 曾写「两张占位卡」，见 §4.60 更正。
    - 证据：`shots/ui80-01..04`、`shots/ui79-01..06`、`docs/checks.json`。

81. **应用页左滑改翻页不再退出 + 无第二页不拖动 + 到头边缘微光**（2026-11-10，用户要求；UI81）
    - 现状：`AppDrawerActivity.dispatchTouchEvent:516-524` 只要横向占优过 slop 就 `pageDragging=true` + `PageMotion.drag(dx,0)`；松手 `:557-565` 交给 `PageMotionPolicy.shouldDismiss(dx,vx,width,...)`，该方法只比绝对位移不分左右，于是左滑右滑都 `exit(HORIZONTAL,±1)` 退出（3bf/3bg 特意做成「左右滑都退出」，3ca 沿用「横扫按方向退出」）。抽屉本身是单个 ScrollView + 单个自绘 `AppGridView`，只有原车/个人两个筛选 tab，没有「页」。
    - 用户拍板三项口径：① 按容量自动分页（每页 = 列数×行数，两个 tab 各自可有多页）；② 首页右滑退出、次页起右滑回上一页；③ 到头特效选「边缘微光 + ≤6dp 阻尼回弹」，明确「没有第二页则不拖动」指不整页跟手、不换页、不退出。
    - 改动：`filter()` 的 visible 提为字段并新增 `applyPage()/hasNextPage()/edgeDensity()/finishEdge()`；容量取 `Prefs.appColumns(this)×Prefs.appRows(this)`（与 `AppGridView.configure` 的 `cellH=viewportHeight/rows` 同源，一页正好铺满视口），`pageSlice` 复用同一个 List 换数据，切 tab 重置 `pageIndex=0`。MOVE 判定横滑后先定 `swipeDir`：左滑有下一页→整页跟手，左滑无下一页→`edgeDragging` 走 `PageMotionPolicy.edgePull` 的 ≤6dp 阻尼 + 前景 `GradientDrawable` 右缘微光，右滑 `pageIndex>0`→回退、首页→退出；UP 达门槛时 `pageTurning` 只 `pageIndex±1 + applyPage() + settleBack()`，不再设 `closing`。POINTER_DOWN/CANCEL/finish/onStop 全部同步复位微光与阻尼。
    - 纯计算：`PageMotionPolicy.edgePull(distance,density)` 按 0.12 倍衰减、6dp 封顶，`edgeGlow` 24dp 满程、非法输入熄火；`PageMotionPolicyCheck` 加 7 项断言（零位移、密度换算、封顶、非法输入、单调有界），套数仍 13、项数 344→351。`PageMotionPolicy` 既有 `clamp/alpha/duration/shouldDismiss` 一行未动，负一屏不受影响。
    - 不动：`AppGridView` 绘制与命中、两个 tab、隐藏应用、卸载刷新、长按菜单、Dock 选应用回传（选择模式容量 = 整张列表，单页）、`PageMotion`、`dist` 两包、release。零新增 View / Bitmap / 常驻轮询，微光只用一块系统 `GradientDrawable` 前景。
    - 验证：debug 345695B；MuMu 默认 5列×2行 时两类各 10 个恰好一页，左滑按住只出右缘微光（`ui81-02`）、松手续留应用页不退出；临时 `app_cols=3`（每页 6 个，验收后原样还原）实看原车第一页「浏览器/设置/图库/文件/相机/虚拟身份管理」→左滑第二页「应用分身/游戏中心/Lawnchair/…」（`ui81-10/11`）、最后一页继续左滑只出微光（`ui81-12`）、次页右滑回第一页不退出（`ui81-14`）、首页右滑退出回桌面（`ui81-15`）、个人 tab 同样两页（`ui81-16/17`）、选择模式「更换『浏览器』」单页左滑后画面字节级不变（`ui81-18/19`）。自检在导航偏好基线下 97/0（设备当前 `time_nav_enabled=false` 时为 95/2，两项均为 `checkTimeCardViews` 的 196/210 净高导航用例，自检基线写死「导航开」、只临时关应用格子；只改这一键的对照实验 97/0，已还原）；13 套 351 项全绿、crash 清空后冷重启 0 条、偏好 1779B 逐字节 MATCH、前台还原 `HomeActivity`。
    - 推翻旧结论：3bf/3bg「左右滑都退出」、3ca「横扫按左/右方向退出」、交接文档「应用页横扫按方向退出」自此不再适用，后续按「左滑翻页 / 首页右滑退出 / 次页右滑回退」口径；历史验证记录保留不改，历史手势脚本 `build/check-3ca-gestures.ps1` 的 `drawer-left-exit` 用例已作废，勿用它判定回归。
    - 证据：`shots/ui81-01..21`、`docs/checks.json`、README §4.61、DEV-SUMMARY 3cl。

82. **应用页顶部增加「全部应用」按钮**（2026-11-10，用户要求；UI82）
    - 现状：`AppDrawerActivity:56` 只有 `boolean originalCategory` 两态；`:215-223` 顶部三钮（原车/个人/桌面设置）均分；`:344` 按 `app.original == originalCategory` 过滤。加「全部」若再叠一个布尔会拼出并不存在的第四态。
    - 用户拍板：四钮均分一行、默认选中「全部应用」；选择模式仍单页。
    - 改动：三态常量 `CAT_ALL/CAT_ORIGINAL/CAT_PERSONAL` + `int category`；四类按钮等权、后三个各留 8dp 缝；`categoryTab` 换分类时把 `pageIndex` 归零（否则会停在不存在的页号上）；`filter()` 三态过滤与 `empty` 文案；`onSaveInstanceState` 由布尔键改 `app_category` 整数键。
    - 不动：`AppGridView` 绘制与命中、隐藏应用/关联选择排除、卸载刷新、长按菜单、Dock 选应用回传、UI81 的分页与到头微光。
    - 副作用（正向）：MuMu 默认 5列×2行 下两类合计 18 个应用，「全部」自然成两页，不用再临时注入 `app_cols=3` 就能看到左滑翻页。
    - 验证：`shots/ui82-01`（四钮、全部首页 10 个）、`02`（第二页 8 个，内容完全不同）、`03`（次页右滑回第一页，与 01 字节级相同）、`04/05`（原车/个人各 9 个、各自高亮）、`06`（点回全部回第一页）、`10/12`（选择模式与格子选择页也有四钮）。
    - 推翻旧结论：类注释「两个筛选入口」、README §4.61 与 3cl 里的「两个 tab」、`:213` 「顶部三钮均分」自本项起按「四钮三分类、默认全部」；`build/check-3ca-gestures.ps1` 的 `drawer-left-exit` 用例仍作废。
    - 证据：`shots/ui82-01..14`、`docs/checks.json`、README §4.62、DEV-SUMMARY 3cm。

83. **时间卡应用格子等比自适应缩小**（2026-11-10，用户要求；UI83）
    - 根因：`TimeAppSlots:48-49` 写死 `SLOT_DP=48 / GAP_DP=14`；`:78-80` `slotDiameter()` 只看高度不看宽度，恒 48dp。4 格总宽 `4×48+3×14=234dp`，而三卡末列时间卡净宽只有 340px÷1.75≈194dp，两侧各溢出约 20dp → 第 4 格被卡片右缘裁掉；缝 14dp 相对直径也偏大。
    - 用户拍板：等比缩直径 + 间距，4 格始终全在卡内，格子数上限仍 1–4。
    - 改动：`TimeCardSizing.slotGeometry(width,height,count,density,out)` 纯计算（放纯计算类是为让 13 套纯 Java 能直接断言），直径取三重上限最小值、缝 = 直径×0.16、单格 gap=0（只有 n-1 条缝）、两侧各留 4dp；`TimeAppSlots` 新增复用的 `Slot` 实例，`onDraw` 与 `hitSlot` 取同一份几何，命中容差 `min(6dp, 缝/2)`（单格仍保留 6dp），避免缩小后相邻命中圆互相盖住。
    - 不动：空格虚线加号、实格图标铺满格位（UI79 口径）、长按撤 `SlotGrid` 拾起计时器、Dock 同款样式、底端带高度 64dp+6dp。
    - 验证：视图层级实测格子行 `[921,409][1261,521]`（340×112px），按新几何 4 格圆心 x=964/1049/1133/1218、y=465；`shots/ui82-07/09` 4 格完整、第 4 个虚线加号不再被裁、缝明显收窄；点第 3 格进「更换『时间卡格子 3』」(`12`)、长按第 1 格只出格子菜单 (`13`)，UI79 不回归。离线断言 +5（宽卡设计值/窄卡等比缩/单格无缝/高度上限/80~800px 单调不出卡）。
    - 推翻旧结论：第 77 项与 3cj 的「48dp 直径 + 14dp 固定缝」口径自此不再适用；后续按 `slotGeometry` 单一出口。
    - 证据：`shots/ui82-07/09/12/13`、`docs/checks.json`、DEV-SUMMARY 3cn。

84. **显示应用格子时不再错误显示导航按钮 + 自检基线修正**（2026-11-10，用户要求；UI84）
    - 根因：`TimeCardSizing:87-90` 把整条底端带的渐显 alpha 直接存进 `navAlpha`；`:120` `navHeight` 恒 34dp 不看 `navOn`；`:126` `appsAlpha` 又绑在 `navAlpha` 上。于是「格子开/导航关」时 `bandH=70>0 → navAlpha>0`，`TimeCard:354-358` 照样把「回家/上班」胶囊画在带顶，而 `appsTop=navTop+6dp` 与 34dp 高的导航重叠 —— 设备偏好正是 `time_apps_enabled=true / time_nav_enabled=false / count=4`。
    - 用户拍板：严格按开关（关掉就完全不画、不占位），并顺手修自检基线。
    - 改动：拆出 `Result.bandAlpha` 只管带滑入；`navAlpha = navOn ? bandAlpha : 0`、`navHeight = navOn ? 34dp : 0`、`navTouchable` 同理；`appsAlpha = appsOn ? bandAlpha : 0`（关键：不能继续绑 `navAlpha`，否则关导航会把格子一起关掉）；`navSpace/navTop` 改用 `bandAlpha`。旧签名 `(appsOff,navOn)` 逐项退化为原口径，71 项连续拖动断言一项未改数值。
    - 自检基线：`SelfCheckActivity.checkTimeCardViews` 的 196/210 净高两条断言写死「格子关/导航开」，但旧版只临时关格子、**没打开导航**，用户关掉导航就稳定 95/2（UI81 踩坑三）。现改为临时「关格子 + 开导航」、finally 双恢复；实测设备导航关着也 **97/0**，且偏好 md5 前后一致无漂移。
    - 验证：`shots/ui82-07/09`（导航关：无胶囊、4 格完整）、`08`（临时注入 `time_nav_enabled=true`：胶囊在格子上方另起一行、6dp 缝、互不重叠、4 格仍完整）；注入按开工前快照原样回灌。离线断言 +3（导航关零高零 alpha / 双关归零 / 双开 6dp 缝）。
    - 推翻旧结论：第 77 项「apps/nav 双开关共用一条带 alpha」的几何结论、README §4.61「踩坑三 · 自检 95/2 不是回归」的处理办法（临时开导航做对照实验）自本项起作废；历史记录保留。
    - 证据：`shots/ui82-07/08/09`、`docs/checks.json`、DEV-SUMMARY 3co。

78. **负一屏完全淡入 + 应用页首页右滑整页跟手淡出**（2026-11-10，用户要求）
    ① 右滑进入负一屏增加淡入效果：PageMotion 新增 enterAlpha 参数
    （旧 4 参构造=0.82f 旧行为），GardenActivity 传 0f——入场透明度
    从 0 起步完全淡入（位移仍 0.18 屏，120ms）。② 应用页第一页
    右滑退出从「移动图标格」改「移动整页+淡出」：新增
    pageFullDrag 状态（首页右滑时置位），跟手分流 pageMotion.drag
    （整页位移+透明度随手衰减，与负一屏同款），松手达标
    exitFade(1f) 沿手势继续漂移淡出（替换 3ce 的 exitFadePure 零
    位移纯淡出）；不达标/取消/blocked 收尾均分流 settleBack。
    翻页（次页起）与到头阻尼仍只动图标格。手势矩阵 6/6
    （删作废用例 drawer-left-exit：左滑自 UI86 起只翻页不退出）；
    5 倍慢放中间帧实拍两处新动效（tmp-reset/fade-in-mid.png、
    fade-out-mid.png）；13 套纯 Java 全绿、本应用 crash 0。

79. **应用页图标翻页两段式动效（流畅度优化）**（2026-11-10，用户要求「翻页优化流畅度」）
    旧翻页 = 瞬间换数据 + 原位回弹，且拖动中图标格随位移变半透明
    （发虚、廉价感）。改为两段式：松手达标→ 旧页沿手势方向
    整格滑出并淡出（PageMotion.exit(sign, onFinish) 新重载，完成时
    先解锁 exiting 再跑回调）→ 回调内换页数据 + 新页从另一侧
    0.18 屏反向滑入淡入（PageMotion.enterFrom(sign) 新方法）——旧页
    出、新页进两段连续。配套：PageMotion 新增 setDragFade 开关
    （gridMotion=false：翻页跟手/回弹全程不透明，只有位移；
    整页跟手 pageMotion 保持随手衰减）；cancel() 解除 exiting，
    允许滑出 100ms 内新手势接管。慢放帧实拍：旧页左滑出中
    、新页右滑入中两帧（tmp-reset/page-out-mid.png、page-in-mid.png）；
    手势矩阵 6/6、13 套纯 Java 全绿、本应用 crash 0。

80. **设置界面四项优化**（2026-11-11，用户要求+三张参考图）
    ① 背景黑白分层：左栏 rail = BG_SOFT（亮一档），中/右内容区 = BG
    （暗态最黑/日态灰绿），行卡浮于内容区上——三层各归各位。
    ② 选中效果照参考图改主题色：左栏项 = 左缘 3dp ACCENT
    竖条 + 图标/文字 ACCENT + ACCENT 10% 淡底（替换 CARD_HI+EDGE 描边）；
    中栏项同构（compound 左竖条 + ACCENT 文字 + 淡底，替换 CARD 底）。
    ③ 功能行统一间隔：list 加透明中缝 divider（InsetDrawable 上下
    各 4dp = 行间固定 8dp），各页不再忽密忽疏。④ 桌面布局预设卡
    选中描边 EDGE → ACCENT（PresetPicker.item）。装机日态实拍：分层/
    双竖条/行距全对（tmp-reset/settings-new.png、daynight2.png）；暗态为
    同代码换 palette 值。注意：LinearLayout 的方法名是 setDividerDrawable
    （不是 setDivider，首次编译错已修）。

81. **音乐卡封面限尺 + 横排组居中**（2026-11-11，用户要求「限制最大尺寸，有进度条时保持封面居中」+附图）
    MediaWidget 两处：① 竖排封面上限 120dp → 96dp（高卡封面不再过大）；
    ② 横排（带控件行与进度条的中矮卡形态）改「封面+文字组整体
    水平居中」：组宽 = 封面 + 缝 + 文字实际宽（省略号按同一限宽
    截断），不再贴左缘留右大空豁；绘制 x 经 rowTextX。装机实拍：
    竖排 96dp 居中（tmp-reset/media-centered.png）、横排紧凑档组居中
    （media-compact.png，空态同几何）。注：验证拖行把手时两次
    误触启动关联音乐（行缝位置随权重变化）；拖动落盘的
    split_row_w 残留因 run-as 写入已被拒无法清理，好在其值即用户
    可见的布局状态，可拖回或恢复出厂复位。

82. **昼夜模式新增「哈弗 H6 大灯」来源**（2026-11-11，用户要求+两张参考图）
    DayNightPolicy 新增 HEADLIGHTS(6)：原车大灯开 = 夜间、关 = 日间。
    信号读取属原车接口（P2 只读探测，协议未接入）——evaluate 传
    null，desiredNight 重载带 Boolean headlights 参数，null 时降级跟随系统
    （明示降级，不伪造大灯状态；接入点=NightMode.evaluate 注释处）。
    设置页模式面板新增「哈弗 H6 大灯」项（副文本写明降级口
    径），「跟随高德车机·暂不可用」占位移末位；**长安大灯 /
    方易通 7862 不做**（目标车哈弗，用户 2026-11-11 确认「没有…
    则删除」）。MODE_NAMES/mode 夹取 0..6。装机实拍模式面板新项
    与副文本（tmp-reset/mode-sheet-scroll.png）；day_night_policy 42→46 项
    （大灯开/关/null 降级/旧签名同口径四用例）；13 套全绿、crash 0。

83. **壁纸页照参考图扩展视频壁纸组**（2026-11-11，用户要求+参考图）
    【2026-11-11 UI98 更正，历史保留不改：本批引入的 `addVideoRow` 重复挂载
    使「组件设置→主题壁纸」100% 闪退，下面记的「装机实拍设置页 / crash 0」
    并不成立——当时的实拍与自检都没真正打开这个子页。修复与防回归见第 90 项。】
    壁纸设置页（组件设置→主题壁纸）照参考图重排视频组：
    启用视频壁纸（总开关，关=回图片壁纸）、轮播播放、
    **播放视频声音**（新键 wall_video_sound，原静音循环改为可切声音）、
    **手势切换视频**（新键 wall_video_gesture；桌面空白处单指上下划
    切换视频，SlotGrid blank 手势新增纵向分支→ onVideoSwitch 回调→
    WallpaperController.switchVideo；双指/三指左右滑暂不支持，文案如实）、
    夜间壁纸自动变暗（复用 darkenWallpaper）、视频列表面板
    （逐项显示/点击移除/当前标记，上限 6 个）+添加视频
    （长按走 GET_CONTENT 兜底，对应参考图长按提示）+一键清空
    壁纸（确认 Sheet，清图片+视频+文件，模式回关闭）。
    数据层：WallpaperStore 新增 wall_video_files（JSON 列表，旧单文件
    自动并入）/wall_video_index/wall_video_sound/wall_video_rotate/wall_video_gesture、
    importVideo 改追加列表（上限 6 个）、removeVideoAt/clearAll。
    VideoWallpaper：声音开关运行时切音量、列表轮播（复用
    轮播间隔设置）与手势切换 switchBy。坑：LinearLayout 方法名
    setDividerDrawable；WallpaperSettings 缺 Ui 同包无需 import。自检 97/0、
    13 套纯 Java 全绿、crash 0。

84. **自动任务：返回桌面动作 + 长按删除**（2026-11-11，用户要求+两张参考图）
    ① 添加开机任务改为动作选择 Sheet（照参考图「执行操作」两类）：
    启动App（原应用选择链） / **返回桌面（推荐）**——新动作
    类型 type=home（BootTaskRunner.execute 分支：HomeActivity + NEW_TASK|CLEAR_TOP，
    开机后确保回到本桌面）。② 任务行（ToggleRow）**长按直接
    删除**（确认 Sheet），与「管理任务」里的删除双通道——多余
    任务不再需要进管理页。任务模型加 type 字段（旧数据无
    type=launch 兼容）；列表文本与状态适配 home 动作。装机实拍：
    添加 Sheet（启动App/返回桌面（推荐））、任务行文本（tmp-reset/
    boot-add2.png、boot-tasks.png）；自检 97/0、13 套纯 Java 全绿、crash 0。

85. **表盘时间主次优化 + 翻页卡样式**（2026-11-11，用户要求+附翻页钟参考图）
    ① 表盘主次（夜间/日间对称）：指针更亮——夜间纯白
    0xFFFFFFFF、日间纯黑 0xFF000000（比主题文字色更极端一档）；
    大数字退后——表盘中心数字 0.82→0.40，不再压住指针；
    刻度继续弱化——major 0.55→0.38、minor 0.35→0.22、盘上 12/9/3/6
    淡数字 0.80→0.50，只承担背景识别。装机实拍（tmp-reset/
    dial-opt.png）：指针纯黑前置、大数字 0117 浅灰退后。
    ② 数字档翻页卡样式（照附图）：时/分各一块圆角卡
    （夜=黑卡 #141414、日=浅卡 #F2F5F2）、数字分半居中、卡中线
    一条翻页缝；开关=组件设置→时间卡片「翻顶卡时间样式」
    （Prefs.clock_flip_style，默认关；ClockWidget.setFlipStyle 由 TimeCard
    每次测量传入）。**视觉验证受限**：翻页卡只在数字档
    （净高<150dp）生效，模拟器拖行把手四次未命中（缝 4dp
    过窄），留待实机拖矮时间卡查看；代码路径已由
    日态表盘主次同批改动佐证。自检 97/0、13 套纯 Java 全绿、
    crash 0。
    【UI97 更正（2026-11-11，历史保留不改）】本条②「数字档翻页卡」
    实为**死代码**：盘档在 `ClockWidget.onDraw` 提前 return，翻页卡分支
    挂在它后面永远到不了；「净高<150dp」也是误记，真实门槛是
    `TimeCardSizing.CORE_HEIGHT_DP = 106dp × density`；`cardTop` 用了
    `-pTime.ascent()` 反推，卡实际画在数字基线下方。UI97 已删该分支、
    把翻页卡搬到盘档做成并列主样式并设为默认，见第 89 项。

86. **音乐卡整卡不再触发跳转，点击封面才跳**（2026-11-11，用户要求）
    MediaWidget 原整块 setOnClickListener → 启动关联音乐；改为触摸区域
    判定：自管 onTouchEvent，未超 touchSlop 且落点在封面矩形 artR
    内才触发 onClicked()（通知权引导/系统音乐兜底语义保留，只
    收敛到封面区）。卡内其余区域（歌名/歌词/控件行）不再
    因误触跳走音乐。自检 97/0、13 套纯 Java 全绿、crash 0。

87. **负一屏显示内容开关组 + 无数据隐藏**（2026-11-11，用户要求+参考图「显示的内容」）
    ① 桌面布局 tab 新增二级「负一屏」（SUBS[0] 末位）：六项开关
    （时间/日期/导航提示/天气/歌词/正在播放，照参考图「显示哪
    几行」，Prefs garden_show_* 六键默认全开）。② GardenView 各块接
    开关：drawHead 时钟/日期行、drawLyrics 整段、drawFooter 提示行、
    drawRight musicPanel。③ **天气无数据隐藏**：GardenWeather.hasResult()
    （WeatherRepository.result()!=null）为假时天气块整块不画，不再
    显示「未获取/获取中」占位（无数据不显示假值红线的延伸：
    无值可显则隐藏组件）。装机实拍负一屏设置页六开关
    （tmp-reset/garden-page.png）；自检 97/0、13 套纯 Java 全绿、crash 0。

88. **时间大卡萌伴（照野菜参考图）**（2026-11-11，用户要求+两张参考图）
    新组件链：data/MengbanStore（形象=files/mengban.png，导入/解码/偏好：
    mengban_enabled/bubble/elsewhere/motion）+ widget/TimeCard dispatchDraw 追加绘制
    （立绘浮在卡右下，高=min(净高×0.42, 120dp)，头顶气泡（带尾巴）
    显示当前歌词行（LyricsRepo.state+lineAt））。设置（组件设置→时间
    卡片）：萌伴开关、萌伴形象导入（REQUEST_PICK 9495，
    SettingsActivity.onActivityResult 分支）、**AI 生成萌伴提示**（Sheet 三个
    提示词模板+要点：Q版二头身全身站姿 透明PNG 无投影，
    头顶留空给气泡）、头顶唱歌词开关、别处有歌词时（萌伴不唱/
    照样唱，判据=负一屏歌词开关）、跟着音乐动（关/轻/欢快，
    dispatchDraw 内正弦浮动，动画循环 30fps 仅萌伴开+图存在时）。
    装机实拍：测试立绘显示在表盘右下（tmp-reset/mengban-final.png）；
    自检 97/0、13 套纯 Java 全绿、crash 0。**新坑：重装后 app uid 变化
    （a58→a59），root push 的文件须 chown 新 uid + chcon 带 category 的
    app_data_file label，否则 DAC/SELinux 双拒（decode null 排查一小时）。

89. **时间卡双主样式：翻页卡（默认）↔ 表盘**（2026-11-11，用户要求「想和表盘
    时钟切换使用」+「因为性能，默认使用翻页卡」；UI97 / 3d1）
    - **需求转向**：上一轮排查曾建议「放弃翻页卡」，用户给参考图后改为
      「与表盘并列切换」，并明确**默认翻页卡**（表盘每帧最多 120 根刻度 +
      4 盘号 + 4 条指针线 + 一轮 PathMeasure；翻页卡只要 2 圆角矩形 + 2 缝 +
      2 次 drawText，2G 车机上更省）。
    - **根因（第 85 项被推翻）**：UI94 把翻页卡画在数字档分支，而
      `ClockWidget.onDraw` 在 `if (bigMode) { drawBigDial(); return; }` 处
      提前返回 —— 默认大卡永远走表盘，开关点了没反应。次级缺陷：
      `cardTop = timeBase - pTime.ascent() - 8dp` 等价于把卡画到数字基线
      **下方**；数字档还有 `setScaleX/Y(0.5)` 与 `TimeStage.setClipChildren(true)`，
      两块卡即使画出来也会被裁到可见区外。13 套离线断言与 97 项装机自检
      **零 flip 断言**，所以失效能一路全绿。
    - **改动**：新增 `data/FlipClockGeometry.java`（纯 Java：`DEFAULT_FLIP=true`、
      `useFlip(flipStyle,dial)` 只在盘档分流、双卡几何 / 缝位 / 数字基线，
      无效尺寸清空复用实例）；`ClockWidget` 在 bigMode **之前**分流
      `drawFlipClock()` 并 return，删除旧数字档错位分支；数字改用独立
      `pFlipDigit`（不复用盘档 pTime，切回表盘零残留）；卡色/缝色/数字色
      按 `NightMode` 当前态按需刷新，不再构造期定死（3d0 记过这个缺口）；
      `Prefs.clockFlipStyle` 沿用旧键但默认值读纯类常量；`SettingsActivity`
      开关行改「时间样式」valueRow + 二选一 Sheet；`TimeCard` 注释同步。
      压缩档（净高 <106dp×density）仍保持最简数字，不与「组件要缩着活」冲突。
    - **几何口径**：左右留白 2dp、卡间缝 6dp、圆角 12dp，卡高 = min(可用高,
      卡宽×0.78)，数字按可见墨迹 0.72em 居中（不按字体框），画前再用
      `measureText("88")` 收一次宽度，绝不溢出卡宽。极窄/极矮放不下两块卡时
      退回表盘，不留空白时钟卡。
    - **验证兜底**：新增 `tools/checks/FlipClockGeometryCheck.java` 34 项
      （默认态、四象限分流真值表、非法输入、复用实例清空、5 档密度
      × 80–800px × 60–420px 边界/对称/不重叠/基线在内、宽高各 1px 连续
      扫描无突跳），14 套 **415 项全绿**（checks.json 09:02:30）；
      `SelfCheckActivity` 新增 3 项（偏好→测量传参→字段闭环、仅盘档分流、
      几何有效），自检 **100/0 全绿**。这里踩到一个新坑：第二次测量若用
      完全相同的 width/heightSpec，`View.measure` 命中测量缓存不重跑
      `TimeStage.onMeasure`，开关翻转传不进 ClockWidget（首跑 98/2），
      改为 220→221dp 净高强制重测后修好。
    - **装机实拍**（MuMu 127.0.0.1:7555，debug 367902B）：
      `shots/ui97-01-dial-day.png` / `ui97-02-flip-day.png` /
      `ui97-03-dial-night.png` / `ui97-04-flip-night.png`（关=表盘、开=翻页卡
      × 日/夜四组）、`ui97-05-default-flip-night.png`（**删掉
      clock_flip_style 键后仍默认翻页卡**）、`ui97-06-clock-style-sheet.png`
      （二选一面板 ✓ 翻页卡）、`ui97-07-settings-after-switch.png` +
      `ui97-08-ui-switch-dial.png`（面板切表盘 → 回桌面立刻生效）。
      夜间黑卡白字 / 日间浅卡黑字、翻页缝与「11月11日 周三」摘要行均正常。
    - **还原与边界**：偏好按开工前快照逐字节 MATCH（`clock_flip_style=false`
      是开工前旧值，按项目规则保留；新默认只对**无该键**的安装生效，
      本机要切翻页卡需在「时间样式」点一下）；`adb root`（为拉起未导出的
      SelfCheckActivity）已 `unroot` 回 shell；前台还原 HomeActivity；
      本轮 09:00 后 crash 缓冲 0（缓冲内 08:12–08:15 的
      `WallpaperSettings.populate:108` 崩溃属开工前既有，另案）；
      `/data/local/tmp/legacy_home.xml` 与 `tmp-flip-*`、`shots/tmp-ui97-*`
      零残留；**未拷 dist、release 未重建**。
    - **证据**：`shots/ui97-01..08`、`docs/checks.json`、README §4.68、
      DEV-SUMMARY 3d1、CHANGELOG UI97。

90. **主题壁纸页闪退修复**（2026-11-11，用户报「打开主题壁纸会闪退」；UI98 / 3d2）
    - **复现**：09:20:55 现场点「组件设置 → 主题壁纸」，栈顶被踢回
      `HomeActivity`、crash 计数 4→5；crash 缓冲里本就有 08:14 的
      四条同栈记录，确认 100% 必现、与 UI97 无关。
    - **堆栈 / 根因**：`IllegalStateException: The specified child already
      has a parent` → `WallpaperSettings.populate:108` →
      `SettingsActivity.pageWidgets:618` → `rebuild:302`。
      `addVideoRow()` 内部已 `container.addView(text, params)`，却仍返回
      `TextView`；调用方拿到返回值又 `container.addView(add)` 挂同一个
      View 第二次。`row()` 是 void 且内部挂载，只有这一处契约不一致。
      UI92 壁纸页重排引入，当时的 13 套纯 Java + 97 项自检都不碰设置子页
      的真实 `populate`，所以必现崩溃一路全绿（与第 85 项翻页卡「零 flip
      断言」是同一类验证缺口）。
    - **改动（最小三处）**：`addVideoRow` 返回值 `TextView`→`void`、
      删 `return text`；调用方改为直接调用并写明「为什么不能再挂一次」。
      不动 `WallpaperStore` / `VideoWallpaper` / 任何偏好键，不重构其余行。
    - **防回归**：`SelfCheckActivity.checkWallpaperSettings()` 用真实
      `populate(this, box, null)` 断言 ①不抛异常 ②每行 parent 唯一且
      指向容器；自检 **100/0 → 102/0**。这类 View 层级错误纯 Java 检查
      测不到，只能装机自检兜。
    - **装机实拍**（MuMu 127.0.0.1:7555，debug 711291B / 09:22）：
      `shots/ui98-01-wallpaper-page.png`（页面正常、右栏完整）、
      `ui98-02-wallpaper-bottom.png`（视频组 + 「添加视频」**只出现一次**
      + 长按提示 + 一键清空 + 静态图片行）、`ui98-03-selfcheck.png`
      （102/0 全绿）。修复后同路径点击栈顶仍是 `SettingsActivity`、
      **crash 计数 5→5 零新增**；14 套纯 Java 415 项仍全绿。
    - **还原与边界**：偏好按开工前快照逐字节 MATCH；`adb root`（拉起
      未导出的 SelfCheckActivity）已 unroot 回 shell；前台还原
      HomeActivity；`/sdcard/win.xml` 与 `tmp-wall-*` 零残留；
      **未拷 dist、release 未重建**。
    - **证据**：`shots/ui98-01..03`、`docs/checks.json`、README §4.69、
      DEV-SUMMARY 3d2、CHANGELOG UI98、PLAN UI98 段。

91. **设置页分组卡片化 + 主题色合并 + 壁纸页精简**（2026-11-11，用户截图 + 拍板；UI99 / 3d3）
    - 需求链：用户给「组件关联」「昼夜切换」两张截图，反馈连续白卡像叠在一起、分类不清；并要求「将主题色的自定义强调色直接合并」。按 §5 先只读盘点出方案（A 分组卡片化 / B 拉开间距加标题），用户拍板 A，并同意并入上一轮挂起的壁纸页内容精简（删 1 项 / 隐藏 3 行 / 归位 2 行 / 合并提示）。
    - 根因：`SettingsActivity.java:232` 透明 divider 上下各 4dp（共 8dp），而行圆角 `Ui.dpf(12)` = 12dp —— 间隙小于圆角，相邻卡弧互相咬出凹口；`NightSettings.row` 10dp / `WallpaperSettings.row` 8dp 等自带 bottomMargin 叠加后间距忽大忽小（组件关联三卡、壁纸三开关几乎无缝，昼夜两卡反而更宽）。四页零分组标题。
    - 改动：新增 `ui/SettingsGroup.java`（`head` / `card` / `group`：一组一卡、剥行背景、组内 1dp 细线、统一标题）；`SettingsActivity` divider 8→16dp、`section()` 委托 `head()`、组件关联三行收一卡、sub==3 只调 `WallpaperSettings.populate`；`NightSettings.populateModeSettings` 分「昼夜来源 / 切换策略」两组、`row()` 改返回 View、删 `populateWallpaperSettings`；`WallpaperSettings` 分四组、`row()` / `addVideoRow()` 改返回 View、隐藏不生效开关、清空归通用并 WARN；`populateThemeColors` 合并为 12 档连续网格；新增 `scrollToTop()` 只在切页签时复位右栏滚动。
    - 不砍功能：未启用视频时只是隐藏 3 个开关，偏好值保留、启用后原样展开；`WallpaperStore` / `VideoWallpaper` / `NightMode` / `Prefs` 与所有偏好键未改；主题色 `themeAccent=9` + `themeAccentHex` 写入与歌词颜色面板同源不变，无数据迁移。
    - 防回归：`SelfCheckActivity.checkSettingsGroups()` 两条——分组卡剥掉各行独立圆角底且组内只剩细线（3 行 + 2 线）、主题色合并 12 档且自定义色不与预设重复；自检 **102/0 → 104/0**。
    - 装机实拍（MuMu 127.0.0.1:7555，debug 709036B / 10:36）：改前对照 `shots/ui99-00-before-{assoc,night,theme,wall}.png`；改后 `ui99-01-assoc.png`（三行一卡 + 「卡片关联」）、`ui99-02-night.png`（两组）、`ui99-03-wall-top.png` / `ui99-04-wall-bottom.png`（四组、隐藏生效、清空红字）、`ui99-05-theme.png`（12 档连续、单一标题）、`ui99-06-selfcheck.png`（104/0）。14 套纯 Java 415 项全绿。
    - 还原与边界：10:20 后 crash 零新增（计数 5→5）；偏好按开工前快照逐字节 MATCH —— 切页实测写入的 `settings_tab` 1→0 已用 run-as 写回 1 并复核；`adb root` 已 unroot 回 shell；前台还原 HomeActivity；`/sdcard/win.xml` 与设备/本地临时文件零残留；**未拷 dist、release 未重建**。
    - 范围说明：其余一级页（高级功能 / 其他设置）只吃到 divider 16dp 的统一间距，本批未逐页分组。
    - 证据：`shots/ui99-00-before-*`、`ui99-01..06`、`docs/checks.json`、README §4.70、DEV-SUMMARY 3d3、CHANGELOG UI99、PLAN UI99 段。

92. **真车两项：Dock 时间自适应 + 开机高德链路埋点**（2026-11-11，真车回传截图/报告；ZCode UI97）
    ① **Dock 栏顶部时间溢出**（真车截图反馈）：定制 ROM 字体
    metrics 偏大，固定字号下 ascent 顶出板顶、"17:22" 宽度顶满板宽。
    drawHead 改双道自适应缩放：宽度超板内宽、或 ascent 超
    「6dp 顶距+分隔线以上空间」时按比例缩字号；基线下限
    同步保护。模拟器/标准字体不触发，观感不变。
    ② **开机不启动悬浮高德排障埋点**：用户回传真车运行
    报告（IHU01 真机 0.4.0-mce 运行 28 分钟，PSS 41MB，无异常）——
    开机高德链路的关键节点（boot 事件/launch 资格判定/地图
    启动/home restore/showmap 补发）全部写入 RuntimeLog.event，真车
    复现后导出报告即可定位断点（开关未开/窗口超时/ROM
    拒启动）。装机自检 106/0（Codex 扩断言）、16 套纯 Java 全绿、
    crash 0。

93. **真车三项：选择入口隐藏 + 名称底色对比度 + 删歌词蒙版**（2026-11-11，真车回传截图/反馈；ZCode UI98）
    ① **壁纸/视频选择入口隐藏**：真车 ROM 缺 DocumentsUI，OPEN_DOCUMENT
    无可解析的 Activity——populate 时 probe pickerAvailable()，缺失则「静态
    图片/轮播图片/添加视频」三行传 null（SettingsGroup.card 自过滤）
    并显示提示行「本机缺少文件选择器…」；已导入内容的显
    示开关与一键清空保留。可读媒体库直选（需
    READ_EXTERNAL_STORAGE 运行权）记 P2 候选。② **应用名称底色/文字
    对比度**：名称底开启时标签由 TEXT_DIM 改 Ui.TEXT（底 0x66000000
    上灰字同色阶无法读，真车截图反馈）。③ **删负一屏歌词
    背景蒙版**：椭圆径向渐变暗化罩整段删除（pScrim/scrimW/H
    字段同删），歌词直接浮在壁纸上；0.60f 下输出边界保留
    防溢出。装机自检 106/0、16 套纯 Java 全绿、crash 0。

94. **负一屏应用格子行 + 高斯模糊封面背景**（2026-11-11，用户要求；ZCode UI99）
    ① **九点钮右边 dock 格子行**：data/GardenDockStore（count 0–4 默认 2、
    apps JSON，与 Dock/TimeApps 独立）+ garden/GardenDockSlots（虚线加号占
    位/图标，点击启动、空格挑选、长按更换清空；格外触摸
    交回负一屏手势）。GardenActivity：slots 挂 page（九点钮右侧、
    bottom 22dp）、onActivityResult 分支 applyPick。设置：负一屏二级页
    加「应用格子数量」（0–4 循环，0=隐藏整行）。② **高斯
    模糊封面背景**：drawBase 新分支（Prefs.garden_blur_art 开且有封面
    时）：封面 1/16 采样 createScaledBitmap 后拉满全屏（双线性放大
    =廉价高斯近似，换封面才重建一次）+压 46% 黑罩保文字可
    读；无封面/开关关时走壁纸。设置页加「高斯模糊封面
    背景」开关。装机实拍：格子行显示（虚线加号两枚，
    tmp-reset/garden-dock-zoom.png）、负一屏天气无数据隐藏生效。
    自检 106/0、16 套纯 Java 全绿、crash 0。

95. **负一屏空调/车速开关 + 底侧音乐小卡**（2026-11-12，
    用户要求；ZCode UI100，附参考图）
    ① **空调控制面板/车速开关**：prefs garden_show_ac/garden_show_speed
    （gardenShow 同款，默认开）；GardenView：drawSpeed 开关 gate（关时
    连 GPS 图标一起藏，不留占位）；空调卡关时不是整卡消失而是
    留一张贴原卡底缘的 48dp 矮卡只装四颗系统开关（WiFi/蓝牙/
    热点/音量没有其它归宿，tgCy 以卡 bottom 为锚，钮位置/命中区
    不变）。设置→桌面布局→负一屏→显示内容组新增两行。
    ② **底侧音乐小卡**：参考图形状（封面+上一首/暂停/下
    一首）；新组件 garden/GardenMusicCard（View，MediaBridge 监听刷
    新），挂 GardenActivity page，MATCH_PARENT 高 44dp 底 22dp 与格子
    行同排；左边距由 applyMusicCardMargins 按「九点钮+格子行实宽
    （GardenDockSlots.contentWidth 与 onDraw 同口径）+缝隙」自适应，
    剩余宽度全给卡片；中段曲目/歌手一行省略号（无曲目显
    示状态说明不编假值）；三钮 ACCENT（无会话 0.55 减弱），
    封面点击开关联音乐，空白处触摸交回负一屏手势；insets
    顶开右下导航栏。③ **原右列大音乐面板整删**：GardenMusicPanel
    删文件，GardenView 触摸链路清 musicAction/musicSeeking（中列轻
    点暂停保留）；「正在播放」开关改管底侧小卡。装机实拍：
    音乐卡封面/曲目/歌手/三钮齐全（真媒体会话）、空调关→
    矮卡、车速关→左上角整块隐藏、设置页两行入镜
    （tmp-reset/ui100-*.png）；自检 106/0、16 套纯 Java 全绿、偏好
    开工前快照还原逐字节 MATCH、crash 0。

96. **天气图标重绔 lucide 描边风格**（2026-11-12，用户报
    「天气图标太难看」；ZCode UI101）
    用户给了「下载免费图标或重绘」两条路，选重绘：下载位图
    贯了零第三方资源/位图费内存的红线，且是描边形状换色
    才能跟昼夜/主题。新建 **ui/WeatherGlyph**（与 GpsGlyph 同构）：
    lucide.dev 形状语言（与系统开关钮同出处），24 网格/2px 圆头
    描边，8 种图形（晴/多云/云/雨/雪/雷/雾/风）；云一朵多
    处复用（SVG 源路径手算成 arcTo 圆心角：左大弧 r7 93.2°/241.4°
    +右半圆 r4.5）；多云的太阳可见弧 190°扫 224.1°，两端点恰收
    进云描边线宽内不露断头。收编两处旧手绔：**WeatherWidget**
    删 K_* 常量/iconKindOf/drawCondIcon 咎风拼接的 drawCloud（实心
    圆角矩形+三圆，小尺寸糊成墨点），iconOnly 统一 0.54×side；
    **GardenView** 删 drawWeatherIcon/weatherKind，pWeatherIcon 改描边画笔
    +加阴影（壁纸亮部不吃细线）。装机实拍真数据：北京晴→
    太阳、广州阴→描边云，轮廓清晰（tmp-reset/ui101-*.png）；
    被测机当前布局时间卡不露天气图格（盘档占满卡宽，
    weather 区 0 宽），iconOnly 大图形视觉待三卡/小卡布局复核。
    自检 106/0、16 套纯 Java 全绿、偏好还原 MATCH、crash 0。

97. **负一屏底排三元素统一高度**（2026-11-12，用户截图
    报「尺寸统一高度」；ZCode UI102）九点钮（thickDp）、格子
    行（44dp 带 22dp 底距，圆直径还被 8dp 内缩到 36dp）、音乐小
    卡（44dp/22dp）三者高度底线各不相同。改为整排同高同底
    线：新方法 GardenActivity.applyBottomRowLayout（onCreate/onResume
    调用）——三者高度都取 Dock 竖栏厚度 thickDp（与九点钮
    同源，窄栏开关改过 onResume 重算）、底距统一 14dp；
    GardenDockSlots 删 44dp 上限与 8dp 内缩，直径=行高，contentWidth
    同步（音乐卡左边距公式不变自动跟上）。装机实拍整排
    齐平（tmp-reset/ui102-row.png）；自检 106/0、偏好还原 MATCH、
    crash 0。

98. **删翻页时间效果改数字大时间 + 优化两个导航按钮**
    （2026-11-12，用户要求；ZCode UI103）
    ① **翻页卡整删**：ClockWidget 删 drawFlipClock/applyFlipPalette/
    applyFlipMaterial 与全部翻页字段（卡底/缝/铲空/渐变/动画
    状态机，1168→914 行），data/FlipClockGeometry、data/
    FlipClockPalette 两个纯类与 FlipClockGeometryCheck、
    FlipClockPaletteCheck 两套工具断言删文件（套件 16→14）。
    时间样式改为两档：**数字大时间（默认，新 drawBigTime：
    盘档几何上细体大数字，墨迹≈盒高 55%、按宽收口、
    墨迹居中）** / 表盘（刻度+指针，不动）。偏好键沿用
    clock_flip_style 不改名，true=数字大时间：原翻页卡用户自动
    落到大数字，选过表盘的不动；访问器改名
    clockDigitalTime/setClockDigitalTime，ClockWidget.setFlipStyle→
    setDigitalTime。设置页样式项/选项板文案同步。自检
    checkClockStyle 重写（传参闭环/分流不串/墨迹 40–68% 且
    不溢宽三断言）、checkFlipPalette 整组退场（106→104）。
    ② **导航按钮优化**：胶囊态图标 15→19dp（原图标比
    文字还小）并改吃主题色（操作图形口径，与媒体卡
    控制键一致，每帧赋值防主题切换残留），底色
    0.08→0.10、描边 0.14→0.18、按下 0.22→0.24、线宽上限
    2.2→2.4dp。装机实拍：单组件高卡（widgets=time 临时注
    入）与一主2卡两种布局的数字大时间+新导航钮均入镜
    （tmp-reset/ui103-*.png）；自检 104/0、14 套纯 Java 全绿、
    偏好还原 MATCH、crash 0。

99. **应用页壁纸遮罩 55%→20%**（2026-11-12，用户要求
    「白色遮罩降低为 20%，黑色同理」；ZCode UI104）遮罩
    在 WallpaperController.Background：日间白罩承托深色文字、
    夜间黑罩承托白字，昼夜同一 overlay 参数——全工程
    只有应用页用它（桌面/负一屏 0），AppDrawerActivity
    构造参数 .55f→.20f 一处改动白黑两态同时生效。
    视频壁纸「夜间变暗」是另一条用户开关控制的
    dim 通道，不在本次范围。装机实拍：抽屉壁纸明显
    透出（tmp-reset/ui104-drawer-mask.png），crash 0。

100. **Dock 宽度档位化：可调档位 + 快捷档位**（2026-11-12，
    用户要求；ZCode UI105）布尔两档（标准 64/窄 52）升级为 **5 档
    梯** DockMetrics.GEARS = {44, 52, 64, 76, 88}dp，图标 GEAR_ICONS =
    {36, 44, 52, 62, 72}（≈0.82 比例，档 1/2 沿用旧实测值）；
    **快捷档位** 窄档/标准/宽档 = 档 1/2/4 的名字
    （gearLabel）。全链迁移：DockMetrics 全部方法 boolean→int
    gear（head/icon/pitch/vertical/divider 等派生值自动跟档），
    Prefs 新键 dock_gear（**旧 dock_size 0→档2 / 1→档1 读时迁移，
    旧键保留不写**），dockNarrow/setDockNarrow 删除，DockView
    narrow 字段/setVertical 签名、Home/Garden/Settings/DockMenu
    全部调用点迁移。**宽度面板两层**：快捷档位（窄/标
    准/宻d 一击直达 + 全部档位…）→ 全部档位（档 1–5
    逐项，当前 ACCENT 高亮），选完留在本面板连调；设置
    行值改 gearLabel · dp。自检圆钮断言改标准→宽→窄
    →标准四跳。装机实拍：档 2/档 4/档 0 三档栏宽与图
    标随档变化、两层面板入镜（tmp-reset/ui105-*.png）；
    自检 104/0、14 套纯 Java 全绿、偏好还原 MATCH、crash 0。

101. **悬浮条改横向导航条，默认靠近底部**（2026-11-12，用户报
    「实车无法贴边」；ZCode UI106）纵条的贴边定位依赖窗口 x
    取屏幕边缘，定制 ROM 的 overlay 层对 x/y 限制范围时条子
    悬在半空。改为**横向导航条**：三键（返回/主页/最近
    任务）横排 148×46dp，默认中心 y 占比 0.92（底缘离
    屏幕约 12dp）、x 居中；整条可拖，松手按**中心点双
    比例**（strip_x/strip_y）记忆位置，不再依赖任何贴边几
    何；拖动提示线从贴边竖线改到底缘横线。偏好迁
    移：新键 strip_x；旧纵条用户 strip_y 沿用、strip_right 转
    x 侧位，两键都无时新装默认底部居中。抽屉 hitTest
    /按下高亮/命中区改横向分格。**验证受限说明**：MuMu
    ROM 全局强隐第三方 overlay（dumpsys mForceHideNonSystem
    OverlayWindow=true，授权/重启后仍然），横条无法在模
    拟器入镜；窗口本身已证正确挂载定位（dumpsys
    mAttrs=(511,618)(259x81) = 底部居中 148×46dp，attach 日志一
    致）；实车 overlay 本来可显示（只是贴边失败），
    效果待用户回传。自检 104/0、14 套纯 Java 全绿、偏好
    还原 MATCH、crash 0。

102. **昼夜新增「同步昼夜至高德」开关**（2026-11-12，用户要求
    ，附高德自己的昼夜模式列表截图；ZCode UI107）
    **协议考古**（拆 MuMu 上这版高德车机版 base.apk 134MB）：清单
    接收器挂 AUTONAVI_STANDARD_BROADCAST_RECV（标准广播协议
    入口）+ android.mcuhw.MCUHW_PROTOCOL_2F_DAYNIGHTMODE（原车 MCU 2F
    ，桌面发不了）；dex 字符串池 TYPE_DAY_NIGHT 与 TYPE_10019
    两个相邻字段名（标准协议昼夜切换命令=10019）+ EXTRA_
    DAY_NIGHT_MODE / gaei.action.DAY_NIGHT_ACTION / fly.android.navi.
    daynightmode；MuMu 实测 KEY_TYPE=10019 五种载荷均未让地
    图翻色（可能这版模式被锁或字段名不对）。**实现**：新组
    件 compat/AmapDayNight（一次同步并发五变体：10019 + is_day
    布尔/day_night_mode 整形/EXTRA_DAY_NIGHT_MODE 整形三种载
    荷 + gaei/fly 两独立动作，全部 setPackage+FLAG_INCLUDE_
    STOPPED_PACKAGES，显式组件失败退回 setPackage）；NightMode
    在 refresh()与 settingsChanged() 的**真翻转点**接 syncAmap（开关
    sync_amap_night 开时）；设置→组件设置→昼夜切换页
    切换策略组新增 ToggleRow（打开先立即同步一次当前模
    式）。**实证**：dumpsys activity broadcasts 历史里我们的三
    条 AUTONAVI_STANDARD_BROADCAST_RECV（caller=cn.wayecai.leghome
    ，02:43:00.763-.784）已入队派发到高德接收器列表；另发
    现原版喝径桌面（com.dudu.autoui / cn.wayecai.launcher）也在
    发同样的昼夜同步广播且监听 SEND——通道方向正确；
    高德端有无反应待实车回传（实车定制版字段名可能不
    同，只需改 AmapDayNight 一类）。自检 104/0、偏好
    还原 MATCH、crash 0。

103. **连接设置新增热点行**（2026-11-12，用户要求；ZCode
    UI108）连接与天气卡在蓝牙之后、天气城市之前插
    入「热点」行——与负一屏系统开关排同一套读写：
    读态 wifi_ap_state（12/13=开，与 GardenView.TG_AP 同口径）；
    **API26 前** setWifiApEnabled 反射直切（目标车机 6.0.1 公开
    API，失败降级 TetherSettings → 无线设置两级）；**API26+**
    与 WiFi/蓝牙行同形态的 valueRow 前往系统页（避免显
    示成功却没生效）。装机实拍：热点行入卡（MuMu
    API32 走前往系统页形态，ui108-conn-page.png），点击
    直达系统「热点和网络共享」页实拍（ui108-tether.png
    ）；自检 104/0、偏好还原 MATCH、crash 0。

104. **高级功能新增「原车兼容、页：隐藏原车顶部
    条 + 截取原车通知卡片**（2026-11-12，用户要求；ZCode
    UI109）① **隐藏原车顶部栏**：原车 ROM 顶部信息栏
    是别人应用的 overlay 窗口，普通应用无权移除——能做
    的是用自己的不透明窗口盖上去。新组件 ui/
    TopBarCover（与 FloatingStrip 同构）：满宽×30dp 贴顶
    遮挡条（近黑 0xFF070B12），生命周期与悬洎条同极
    性（自家界面 onResume 藏 / onPause 显，四个 Activity 的
    FloatingStrip 钩子各加一行）；开关 hide_oem_topbar 默
    认关。**实车预期效果：遮挡条会把原车栏盖住，
    但原车栏若重挂/提层会露出一截，这是无系统权限
    下的物理上限**。② **截取原车通知卡片**：
    LyricNotificationListener 在媒体判定 **之前**插 capture（非
    媒体通知才是采集对象，首轮插在 early-return 后
    永远收不到，已修）：非本应用+标题/文本非空即
    入环，同卡原地更新、最多 8 张、内存存储（进程
    重启清空，设置行描述标明）；开关 capture_car_
    notifications 默认关。设置→高级功能新二级「原车
    兼容」：两开关 + 「查看已截取的卡片」（Sheet 列表
    应用名·标题 / 文本·HH:mm，带清空；监听器未连
    接时提示去检查权限页）。**验证受限说明**：
    设置页/开关/查看入镜（ui109-oem-page.png）；遮挡条
    窗口挂载实证（dumpsys mAttrs=(0,0)(fillx53) APPLICATION_
    OVERLAY ，wm-dump6.txt）；通知采集在 MuMu 无法端到
    端验证——cmd notification post 的测试通知不进公告
    栏、AMap 前台通知更新也不派发给已绑定的第三
    方监听器（ROM 限制，与悬浮条 overlay 强隐同类）
    ；监听器绑定/授权链路已验（allow_listener 后 proxy
    存在），实车通知投递正常（歌词功能同链路）
    即可用。自检 104/0、偏好还原 MATCH、crash 0。

105. **关于页删除版本标题行**（2026-11-12，用户指图「野菜桌
    面 legacy 0.4.0-mce」要求删除；ZCode UI110）aboutCard 删掉
    rowTitle(versionLine()) 标题行及已无引用的 versionLine()
    方法，卡片直接以介绍文字开头（装机实拍 ui110-
    about.png）；自检 104/0、偏好还原 MATCH、crash 0。

106. **主题壁纸与视频增加小图 UI**（2026-11-12，用户要求附
    缩略图参考；ZCode UI111）壁纸设置页的导入内容从文本
    行改缩略图卡：**图片小图条**（图片壁纸组，
    无选择器环境也能看到已导入内容）与**视频小
    图条**（替换原「视频列表 · N个」文本行+Sheet 两级
    流程）——每张 128×72dp 圆角卡：图片降采样解码 /
    视频 MediaMetadataRetriever 取首帧，单线程队列加载回主
    线程按 tag 刷；居中红圆 × 删除钮（照参考图）；选
    中描 ACCENT 边（静态壁纸/当前播放）；点卡设为静
    态壁纸/切当前视频，横向可滞动。新增 **Wallpaper
    Store.removeImageAt**（同步列表+删文件+静态图指向被
    删时回退相邻+轮播删空回 OFF）。装机实拍：雪山
    缩略卡+红 × 入镜（ui111-wallpage2.png，与参考图一致
    ）；点 × 实测删除：wall_files 清空+文件删除+静态
    模式保留（ui111 序列），壁纸文件/偏好已备份还
    原（chown+chcon）；自检 104/0、偏好还原 MATCH、crash 0。

81. **应用页左滑改翻页不再退出 + 无第二页不拖动 + 到头边缘微光**（2026-11-10，用户要求；UI81）
    - 现状：`AppDrawerActivity.dispatchTouchEvent:516-524` 只要横向占优过 slop 就 `pageDragging=true` + `PageMotion.drag(dx,0)`；松手 `:557-565` 交给 `PageMotionPolicy.shouldDismiss(dx,vx,width,...)`，该方法只比绝对位移不分左右，于是左滑右滑都 `exit(HORIZONTAL,±1)` 退出（3bf/3bg 特意做成「左右滑都退出」，3ca 沿用「横扫按方向退出」）。抽屉本身是单个 ScrollView + 单个自绘 `AppGridView`，只有原车/个人两个筛选 tab，没有「页」。
    - 用户拍板三项口径：① 按容量自动分页（每页 = 列数×行数，两个 tab 各自可有多页）；② 首页右滑退出、次页起右滑回上一页；③ 到头特效选「边缘微光 + ≤6dp 阻尼回弹」，明确「没有第二页则不拖动」指不整页跟手、不换页、不退出。
    - 改动：`filter()` 的 visible 提为字段并新增 `applyPage()/hasNextPage()/edgeDensity()/finishEdge()`；容量取 `Prefs.appColumns(this)×Prefs.appRows(this)`（与 `AppGridView.configure` 的 `cellH=viewportHeight/rows` 同源，一页正好铺满视口），`pageSlice` 复用同一个 List 换数据，切 tab 重置 `pageIndex=0`。MOVE 判定横滑后先定 `swipeDir`：左滑有下一页→整页跟手，左滑无下一页→`edgeDragging` 走 `PageMotionPolicy.edgePull` 的 ≤6dp 阻尼 + 前景 `GradientDrawable` 右缘微光，右滑 `pageIndex>0`→回退、首页→退出；UP 达门槛时 `pageTurning` 只 `pageIndex±1 + applyPage() + settleBack()`，不再设 `closing`。POINTER_DOWN/CANCEL/finish/onStop 全部同步复位微光与阻尼。
    - 纯计算：`PageMotionPolicy.edgePull(distance,density)` 按 0.12 倍衰减、6dp 封顶，`edgeGlow` 24dp 满程、非法输入熄火；`PageMotionPolicyCheck` 加 7 项断言（零位移、密度换算、封顶、非法输入、单调有界），套数仍 13、项数 344→351。`PageMotionPolicy` 既有 `clamp/alpha/duration/shouldDismiss` 一行未动，负一屏不受影响。
    - 不动：`AppGridView` 绘制与命中、两个 tab、隐藏应用、卸载刷新、长按菜单、Dock 选应用回传（选择模式容量 = 整张列表，单页）、`PageMotion`、`dist` 两包、release。零新增 View / Bitmap / 常驻轮询，微光只用一块系统 `GradientDrawable` 前景。
    - 验证：debug 345695B；MuMu 默认 5列×2行 时两类各 10 个恰好一页，左滑按住只出右缘微光（`ui81-02`）、松手续留应用页不退出；临时 `app_cols=3`（每页 6 个，验收后原样还原）实看原车第一页「浏览器/设置/图库/文件/相机/虚拟身份管理」→左滑第二页「应用分身/游戏中心/Lawnchair/…」（`ui81-10/11`）、最后一页继续左滑只出微光（`ui81-12`）、次页右滑回第一页不退出（`ui81-14`）、首页右滑退出回桌面（`ui81-15`）、个人 tab 同样两页（`ui81-16/17`）、选择模式「更换『浏览器』」单页左滑后画面字节级不变（`ui81-18/19`）。自检在导航偏好基线下 97/0（设备当前 `time_nav_enabled=false` 时为 95/2，两项均为 `checkTimeCardViews` 的 196/210 净高导航用例，自检基线写死「导航开」、只临时关应用格子；只改这一键的对照实验 97/0，已还原）；13 套 351 项全绿、crash 清空后冷重启 0 条、偏好 1779B 逐字节 MATCH、前台还原 `HomeActivity`。
    - 推翻旧结论：3bf/3bg「左右滑都退出」、3ca「横扫按左/右方向退出」、交接文档「应用页横扫按方向退出」自此不再适用，后续按「左滑翻页 / 首页右滑退出 / 次页右滑回退」口径；历史验证记录保留不改，历史手势脚本 `build/check-3ca-gestures.ps1` 的 `drawer-left-exit` 用例已作废，勿用它判定回归。
    - 证据：`shots/ui81-01..21`、`docs/checks.json`、README §4.61、DEV-SUMMARY 3cl。

81. **应用页左滑改翻页不再退出 + 无第二页不拖动 + 到头边缘微光**（2026-11-10，用户要求；UI81）
    - 现状：`AppDrawerActivity.dispatchTouchEvent:516-524` 只要横向占优过 slop 就 `pageDragging=true` + `PageMotion.drag(dx,0)`；松手 `:557-565` 交给 `PageMotionPolicy.shouldDismiss(dx,vx,width,...)`，该方法只比绝对位移不分左右，于是左滑右滑都 `exit(HORIZONTAL,±1)` 退出（3bf/3bg 特意做成「左右滑都退出」，3ca 沿用「横扫按方向退出」）。抽屉本身是单个 ScrollView + 单个自绘 `AppGridView`，只有原车/个人两个筛选 tab，没有「页」。
    - 用户拍板三项口径：① 按容量自动分页（每页 = 列数×行数，两个 tab 各自可有多页）；② 首页右滑退出、次页起右滑回上一页；③ 到头特效选「边缘微光 + ≤6dp 阻尼回弹」，明确「没有第二页则不拖动」指不整页跟手、不换页、不退出。
    - 改动：`filter()` 的 visible 提为字段并新增 `applyPage()/hasNextPage()/edgeDensity()/finishEdge()`；容量取 `Prefs.appColumns(this)×Prefs.appRows(this)`（与 `AppGridView.configure` 的 `cellH=viewportHeight/rows` 同源，一页正好铺满视口），`pageSlice` 复用同一个 List 换数据，切 tab 重置 `pageIndex=0`。MOVE 判定横滑后先定 `swipeDir`：左滑有下一页→整页跟手，左滑无下一页→`edgeDragging` 走 `PageMotionPolicy.edgePull` 的 ≤6dp 阻尼 + 前景 `GradientDrawable` 右缘微光，右滑 `pageIndex>0`→回退、首页→退出；UP 达门槛时 `pageTurning` 只 `pageIndex±1 + applyPage() + settleBack()`，不再设 `closing`。POINTER_DOWN/CANCEL/finish/onStop 全部同步复位微光与阻尼。
    - 纯计算：`PageMotionPolicy.edgePull(distance,density)` 按 0.12 倍衰减、6dp 封顶，`edgeGlow` 24dp 满程、非法输入熄火；`PageMotionPolicyCheck` 加 7 项断言（零位移、密度换算、封顶、非法输入、单调有界），套数仍 13、项数 344→351。`PageMotionPolicy` 既有 `clamp/alpha/duration/shouldDismiss` 一行未动，负一屏不受影响。
    - 不动：`AppGridView` 绘制与命中、两个 tab、隐藏应用、卸载刷新、长按菜单、Dock 选应用回传（选择模式容量 = 整张列表，单页）、`PageMotion`、`dist` 两包、release。零新增 View / Bitmap / 常驻轮询，微光只用一块系统 `GradientDrawable` 前景。
    - 验证：debug 345695B；MuMu 默认 5列×2行 时两类各 10 个恰好一页，左滑按住只出右缘微光（`ui81-02`）、松手续留应用页不退出；临时 `app_cols=3`（每页 6 个，验收后原样还原）实看原车第一页「浏览器/设置/图库/文件/相机/虚拟身份管理」→左滑第二页「应用分身/游戏中心/Lawnchair/…」（`ui81-10/11`）、最后一页继续左滑只出微光（`ui81-12`）、次页右滑回第一页不退出（`ui81-14`）、首页右滑退出回桌面（`ui81-15`）、个人 tab 同样两页（`ui81-16/17`）、选择模式「更换『浏览器』」单页左滑后画面字节级不变（`ui81-18/19`）。自检在导航偏好基线下 97/0（设备当前 `time_nav_enabled=false` 时为 95/2，两项均为 `checkTimeCardViews` 的 196/210 净高导航用例，自检基线写死「导航开」、只临时关应用格子；只改这一键的对照实验 97/0，已还原）；13 套 351 项全绿、crash 清空后冷重启 0 条、偏好 1779B 逐字节 MATCH、前台还原 `HomeActivity`。
    - 推翻旧结论：3bf/3bg「左右滑都退出」、3ca「横扫按左/右方向退出」、交接文档「应用页横扫按方向退出」自此不再适用，后续按「左滑翻页 / 首页右滑退出 / 次页右滑回退」口径；历史验证记录保留不改，历史手势脚本 `build/check-3ca-gestures.ps1` 的 `drawer-left-exit` 用例已作废，勿用它判定回归。
    - 证据：`shots/ui81-01..21`、`docs/checks.json`、README §4.61、DEV-SUMMARY 3cl。

## 验证（2026-11-07 凌晨，MuMu 127.0.0.1:7555）
85. **开机启动高德改为「桌面恒在前台 · 地图贴位」**（2026-11-10，用户要求；UI85）
    - 用户拍板：目标形态是桌面在前台 + 高德浮在地图位；MuMu 环境；三项全修（主地图直连 / 启动期间不被抢占清 pending / 统一 boot_id 口径）。
    - 只读复核的反转：开机日志已完整证明启动生效（12:36:21 `BootMapLaunch: foreground launch requested`、12:36:35 `MainMapActivity` Displayed、进程 pid 2881 存活），12:36:37 才被 `moveTaskToBackFromShell` 压后台；所以「没有生效」是可见性问题，不是没启动。
    - 根因一：`MapLauncher.launchIntent` 取 `ACTION_MAIN+LAUNCHER` 的第一个 ResolveInfo，实测 `cmd package resolve-activity --brief` 唯一返回 `com.autonavi.auto.remote.fill.UsbFillActivity`（U 盘填充页），开机要赌它内部自跳主地图。
    - 根因二：`BootMapLaunch.pause()` 无条件清 pending；开机时地图一起来桌面就 onPause，或真车 OEM 抢占桌面，都会把本轮唯一一次机会抹掉。`bootId()` 又优先 `Settings.Global boot_count`，与 `BootTaskRunner` 的内核 boot_id 口径不一致，快启/快照恢复时 boot_count 不变会误判同一轮开机。
    - 根因三（实测新增）：`query-receivers -a com.autonavi.plus.showmap` 返回 No receivers **不等于**不支持悬浮。杀掉高德进程后只发 showmap，广播确实拉起了进程但地图位恒为占位；同帧抢回桌面则高德只到 `pre-top-activity`、连 resume 都没有。必须让 `MainMapActivity` 真正 resume，再把桌面带回前台、补发贴位。
    - 改动：`GuardPolicy` 新增纯计算 `bootId/keepBootMapPending/preferMainMap`；`BootMapLaunch` 改为 `MapLauncher.open()` → `postDelayed(restoreHome,1600)` → `postDelayed(showmapAgain,2600)`，`pause(boolean userLeft)` 由 `HomeActivity.onPause` 传 `userLeaveHinted`；`MapLauncher` 主地图直连 + 默认 LAUNCHER 回退；`MapFloat.send` 加 `FLAG_INCLUDE_STOPPED_PACKAGES`；`HomeActivity` 新增 `postBootMapFloat()`；`SettingsActivity` 开关文案改「让关联地图贴到地图位；需悬浮版」。
    - 验证：`shots/ui85-08-final-chain.png`（冷杀高德进程后重跑，浮窗精确铺满地图位、桌面时间卡/音乐卡/Dock 完整）、`ui85-03`（只发广播时地图位占位，反证）、`ui85-05`（开关关闭时 `BootMapLaunch` 零日志）、`ui85-09`（最终还原）；日志 `START u0 …cmp=.MainMapActivity` → `MainMapActivity resumed` → `home restore requested` → 两次 `showmap`，无 `Abort background activity starts`。
    - 推翻旧结论：README §4.6 与踩坑第 7 条「普通版高德没有这个接收器，广播静默忽略」需按「贴位能力要主地图 Activity 初始化后才就绪」修正；第 73 项「开机延迟启动地图」的全屏语义自此改为贴位；「开机启动高德没生效」的误判不再作为待办。
    - 证据：`shots/ui85-01..09`、`docs/checks.json`、DEV-SUMMARY 3cp。

86. **左滑翻页只位移图标格 + 右滑回主页消失效果**（2026-11-10，用户要求；UI86）
    - 用户要求：左滑翻页不使用整页位移动画、只对应用图标位移；右滑返回主页增加消失效果。
    - 改动一：`AppDrawerActivity` 新增 `gridMotion`（绑定 `AppGridView` 的 `PageMotion`），翻页拖动、到头
      ≤6dp 阻尼、右滑跟手全部只位移图标格，筛选条/标题钉住；`pageMotion` 只保留进场、退出收尾与
      `finish()` 纵向退出；`finishEdge`/翻页回弹/UP 未过阈回弹改走 `gridMotion.settleBack()`。
    - 改动二：`PageMotion.exitFade`（`PageMotionPolicy` 新增 `EXIT_FADE_DURATION_MS=150`、
      `EXIT_DRIFT_FRACTION=0.12`、`exitDrift` 纯计算）：整页沿手势方向继续一成宽度漂移并 150ms 淡出，
      替代原先的横扫出屏；`GardenActivity` 等旧调用方不受影响。
    - 验证：`shots/ui86-02-flip-mid.png`（翻页中途帧：四钮与首帧位置一致，图标为第一页 3/4/5 列整体左移
      约 390px）、`ui86-12-exitdrag-mid.png`（右滑跟手中段：四钮不动、图标右移约 200px 且渐透明）、
      `ui86-03`（第二页 8 个应用与第一页完全不同）、`ui86-05` 与首帧字节级相同、`ui86-08-edge-mid.png
      （到头图标几乎不动）。150ms 淡出中途帧因 screencap 启动延迟约 300ms 抓不到，由 page_motion_policy
      纯计算断言锁死。
    - 离线断言 +4（page_motion_policy 38→42，13 套 370→374）；自检 97/0；crash 0；两份偏好（legacy_home
      2452B + boot_map_launch 259B）按开工前快照逐字节 MATCH；UI81 第 81 项「整页跟手」的口径由本项推翻
      （历史保留）。
    - 证据：`shots/ui86-01..13`、`docs/checks.json`、DEV-SUMMARY 3cq、README §4.64。
87. **表盘指针描边收敛为浅灰 1px 淡勾边（最终冻结）**（2026-11-10，用户要求；3d0）
    - 需求链：3cf 本轮收尾后，用户对指针描边一天内三轮反馈——「取消指针的描边效果」→「用浅灰色1px描边」→「太明显了」。本条就是该三轮收敛的终态并冻结。
    - 术语：指针"描边"指 `pDialOutline`（pHandHour 的 Paint 克隆）在指针本体下方先画一圈反差轮廓，再覆指针；与 3cf 删除的大数字轮廓 pass 不冲突（那是数字文字的轮廓对比）。
    - 终态方案：宽度上反差轮廓 = 指针宽+2dp → 固定 1dp（Ui.dpf(c,1f)，时针、分针各一遍）；色 = 日白/夜黑主题反压 → 固定浅灰 `0x33D8D8D8`（alpha 0xEE→0x33 约 20%）；描边色从此不随主题变化，ROUND 不变。
    - 改动：仅 `ClockWidget.java` 三处——构造器 `dialOutlineColor` 赋值（+注释）、drawBigDial 时针/分针两处 `pDialOutline.setStrokeWidth`；其余 paint 手件未动，无新依赖、无新资源。
    - 验证：debug 350973B（20:03 构建）装机；MuMu 无 root、run-as 私有区只读、push shared_prefs 被拒 → 夜间注入链路失败，截到日态 `shots/3d1-day-dial.png`（最终态）与首版 `shots/3d0-day-dial.png`；夜侧 `shots/3d2/3d3-night-dial.png` 为 MuMu 默认态直拍。描边色固定浅灰不随主题……此缺口不害结论。
    - 附注：出图与预览均为日态；描边色固定浅灰、Ui 不随主题 → 日/夜视觉一致，后续若需纯夜间验收需 root 或可写私有区设备。
    - 证据：`shots/3d1-day-dial.png`、`shots/3d0-day-dial.png`、`shots/3d2-night-dial.png`、`shots/3d3-night-dial.png`；README §4.67、DEV-SUMMARY 3d0、工作日志 `memory/2026-11-10.md`。
- 说明：3d0 出图的夜间图都是 MuMu 默认态直拍——因无 root、run-as 私有区只读、push 被拒；如将来需要纯夜间验证，则要 root 化或换真车/可写私有区设备（或带 root 的模拟器）。




- 离线 12 套 294 项通过 0 失败（timecardsizing 由 31 项扩到 72 项，台账 `checks.json` 已更新）。
- 装机自检 95 项通过 0 失败（每轮构建后复跑；时间卡段断言随新档位重写）。
- 逐项截图核验：音乐卡无来源行；天气贴右缘与车速镜像同基线；歌词折行单词完整（"…glow of / the lights"）；卡槽底边与封面底边齐平；上滑切到车辆状态页、指示点同步；选择器无方向按钮、"三格 + 组件条"缩略图三格；数字档"时间+右缘天气+贴底日期"两排布局；九点圆钮 40%↔90% 透明度跟随；卡片绿调与野菜同族（截图并排比对 + 采样复核）。
- crash 缓冲改动前后均 0 条本应用记录；装机前后偏好文件 MD5 不变（透明度对照实验的临时改动已还原）。
- 2026-11-09 追加（第 27-28 项）：离线 13 套全绿（新增 day_night_policy 42 项，台账 `checks.json`）；
  debug 构建通过装机复验（316224B，车辆状态页截图 `shots/car-page1-redraw.png`）；crash 缓冲 0 条。
- 2026-11-09 追加（第 29 项）：13 套全绿；debug 316246B 装机，夜/日两态装机截图
  `shots/palette-sync-night.png`、`shots/palette-sync-day.png`（日态经 run-as 注入
  night_mode=0 验证后已还原）；crash 缓冲 0 条。

- 2026-11-11 追加（UI100 / 3d4，翻页卡昼夜配色反转）：用户要求「白天翻页卡片使用80%黑，
  晚上用白」，并给出纯黑 / 纯白替代、暗色模式、边框色与层级原则；先确认颜色作用在
  **卡片底色**再开工。白天卡改 `#333333`（80%黑）+ `#F7F7F7` 近白字、夜间卡改
  `#FAFAFA` 近白 + `#1F1F1F` 近黑字，中缝分别 `#1A1A1A` / `#E5E5E5`（比卡底暗一档，
  不用默认纯黑细线）；六支色收进 `data/FlipClockPalette`，自定义文字色与卡底撞色时
  按 0.35 感知亮度差回退默认。验收：15 套 458/0、自检 106/0、debug 710180B 装机
  MuMu 昼夜两态实拍 `shots/ui100-01..03`，crash 零新增、偏好逐字节还原。

## 产物与待定项

- 本批 APK（含第 8-26 项追加改动的最终构建）：`app/build/outputs/apk/debug/app-debug.apk`，315128 字节，
  SHA256 `B239D93F2A79BBB1...`（装机验证的就是此包；bar_grid含地图位为当前预设）。
- **待定**：批次号（如 3cb）与 versionName/versionCode 是否递增、是否覆盖 dist——dist 现存两份 APK 是交接文档引用的 3ca 候选包（哈希已记录），不能静默覆盖。
- 车速/天气/空调/车辆四块仍是既有数据管道：空调与门状态依旧占位 "--"（等原车接口，见交接文档 P2），本批未新增数据源。
