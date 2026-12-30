# 任务书：傲桌面免费版（基于 `0.4.0-m777` 独立副本精简与压缩打包）

## 0. 背景与硬约束
- **工作目录（唯一允许修改）**：`f:\AI开发\DSH\傲桌面-CarFileD-free`
  - 该目录已通过 `git archive` 从 `e1780a1`（`0.4.0-m777` / `versionCode 693`）干净导出，含 246 个 Java 文件与 `local.properties`。
- **禁止改动**：`f:\AI开发\DSH\傲桌面-CarFileD`（主仓库及其中未提交的 `0.4.0-m793` 改动）必须保持零修改。
- **目标**：在不破坏基础桌面核心体验（主页卡片、地图位、音乐/歌词、天气、图片壁纸、悬浮球、旧版负一屏）的前提下，删除指定 8 类高级/冗余功能，修复所有调用点与自检项，通过 R8 裁剪与资源收缩打包签名输出精简 APK。

---

## 1. 需要删除的 8 类功能清单

### 1.1 网盘模块（NetDisk，删 9 个文件）
- `app/src/main/java/cn/aomcarfiled/data/NetDiskAccountPolicy.java`
- `app/src/main/java/cn/aomcarfiled/data/NetDiskDownloadProgress.java`
- `app/src/main/java/cn/aomcarfiled/data/NetDiskFilePolicy.java`
- `app/src/main/java/cn/aomcarfiled/data/NetDiskPathPolicy.java`
- `app/src/main/java/cn/aomcarfiled/data/NetDiskProviderClient.java`
- `app/src/main/java/cn/aomcarfiled/data/NetDiskProviderPolicy.java`
- `app/src/main/java/cn/aomcarfiled/data/NetDiskStore.java`
- `app/src/main/java/cn/aomcarfiled/ui/NetDiskAccountView.java`
- `app/src/main/java/cn/aomcarfiled/ui/NetDiskFileManagerView.java`

### 1.2 Root / 特权执行（删 3 个文件）
- `app/src/main/java/cn/aomcarfiled/data/RootGate.java`
- `app/src/main/java/cn/aomcarfiled/data/SuExec.java`
- `app/src/main/java/cn/aomcarfiled/data/PrivilegePolicy.java`

### 1.3 方控按键映射 / 无障碍导航服务（删 7 个文件）
- `app/src/main/java/cn/aomcarfiled/data/KeyMapPolicy.java`
- `app/src/main/java/cn/aomcarfiled/svc/KeyInjector.java`
- `app/src/main/java/cn/aomcarfiled/svc/KeyMapEngine.java`
- `app/src/main/java/cn/aomcarfiled/svc/NavAccessibilityService.java`
- `app/src/main/java/cn/aomcarfiled/svc/AccessibilityHeal.java`
- `app/src/main/java/cn/aomcarfiled/data/AccessibilityHealPolicy.java`
- `app/src/main/res/xml/accessibility_nav.xml`

### 1.4 自动化任务 / 自启动列表（删 5 个文件）
- `app/src/main/java/cn/aomcarfiled/data/AutoTaskPolicy.java`
- `app/src/main/java/cn/aomcarfiled/svc/AutoTaskEngine.java`
- `app/src/main/java/cn/aomcarfiled/data/BootListPolicy.java`
- `app/src/main/java/cn/aomcarfiled/svc/BootTaskRunner.java`
- `app/src/main/java/cn/aomcarfiled/ui/BootTaskSettings.java`
- （以及 `app/src/main/java/cn/aomcarfiled/svc/BootListRunner.java`）

### 1.5 辅助死代码
- `app/src/main/java/cn/aomcarfiled/ui/ThumbDecode.java`（如仅服务于已删视频/网盘缩略图则删除；若图片壁纸缩略图仍引用，改为保留或用轻量 `BitmapFactory` 解码替代）

### 1.6 负一屏导航巡航卡片
- **范围边界**：**只删除负一屏挂载的导航/巡航卡片**，保留主页桌面已有的 `NavPanelView` / `NavCardStore` / 导航态逻辑（除非另有指令）。
- **主要修改文件**：
  - `app/src/main/java/cn/aomcarfiled/GardenActivity.java`：移除 `navPanel` 字段、`navPanelSync` 监听、`syncGardenNavPanel()` 方法、布局挂载与 `NavCardStore.addListener/removeListener` 调用；
  - `app/src/main/java/cn/aomcarfiled/garden/GardenView.java`：清理仅服务负一屏巡航卡的 `navMode` / `bottomBarTopForNav` 死分支（如确认无其他调用）；
  - `app/src/main/java/cn/aomcarfiled/settings/Pages.java` / `Prefs.java`：移除负一屏导航/巡航卡片显隐开关入口与死配置读取（若有）。

### 1.7 视频壁纸功能
- **删除文件**：
  - `app/src/main/java/cn/aomcarfiled/ui/VideoWallpaper.java`
  - `app/src/main/java/cn/aomcarfiled/ui/VideoWallpaperDiag.java`
- **清理调用点**（保留图片壁纸与默认静态/动画壁纸）：
  - `app/src/main/java/cn/aomcarfiled/ui/WallpaperSettings.java`：移除「启用视频壁纸」、视频列表/添加视频、视频缩略图与轮播描述中视频相关文案；
  - `app/src/main/java/cn/aomcarfiled/ui/WallpaperController.java`
  - `app/src/main/java/cn/aomcarfiled/ui/SceneBackdropView.java`
  - `app/src/main/java/cn/aomcarfiled/data/WallpaperStore.java` / `WallpaperFolderPolicy.java`
  - `app/src/main/java/cn/aomcarfiled/HomeActivity.java` / `GardenActivity.java` / `AppDrawerActivity.java`
  - `app/src/main/java/cn/aomcarfiled/widget/SlotGrid.java`（如引用视频壁纸 Surface）

### 1.8 沉浸模式
- **删除文件**：
  - `app/src/main/java/cn/aomcarfiled/data/ImmersiveController.java`
  - `app/src/main/java/cn/aomcarfiled/data/ImmersivePolicy.java`
  - `app/src/main/java/cn/aomcarfiled/ui/ImmersivePage.java`
- **清理调用点**：
  - `app/src/main/java/cn/aomcarfiled/HomeActivity.java`
  - `app/src/main/java/cn/aomcarfiled/GardenActivity.java`
  - `app/src/main/java/cn/aomcarfiled/SettingsActivity.java`
  - `app/src/main/java/cn/aomcarfiled/settings/Pages.java`
  - `app/src/main/java/cn/aomcarfiled/data/Prefs.java`
  - `app/src/main/java/cn/aomcarfiled/data/AppRepository.java`
  - `app/src/main/java/cn/aomcarfiled/garden/GardenView.java`
  - `app/src/main/AndroidManifest.xml`、`app/proguard-rules.pro`
  - `tools/checks/ImmersivePolicyCheck.java`（从检查集合移除或删除）

### 1.9 删除后三个桌面布局
- **保留前 3 套**：
  1. `map_media`（地图+音乐卡）
  2. `map_time`（地图+时间卡）
  3. `split`（一主二卡，`DEFAULT`）
- **删除后 3 套**：
  4. `thirds`（三卡布局）
  5. `dash`（仪表盘）
  6. `portrait`（竖屏）
- **修改文件**：
  - `app/src/main/java/cn/aomcarfiled/widget/LayoutPreset.java`：从 `all()` 及各分支（`isMainDivider`、`hasSegmentDividers`、`slotCountFor`、`visibleSlotCount`、`slotIds`、`capacity`、`frame` 等）移除 `thirds`、`dash`、`portrait`（含不再使用的 `layoutThirds`、`layoutPortraitDeck` 等私有方法）；保留 `byId()` 对未知 id 自动回落 `split` 的兜底行为；
  - `app/src/main/java/cn/aomcarfiled/ui/PresetPicker.java`：移除 `thirds` / `dash` / `portrait` 缩略图格模型分支与选 `portrait` 自动切 Dock 底栏的逻辑（第 228 行附近）；
  - 全仓扫描 `thirds|dash|portrait`（排除无关英文词），同步清理 `SlotGrid.java` 等调用点及对应注释/文案。

---

## 2. 联动清理与配置调整
1. **调用侧统一清理**：
   - `app/src/main/AndroidManifest.xml`：删除 `NavAccessibilityService` 声明，检查并移除仅服务于已删功能的高敏权限（如不再需要则移除 `WRITE_SECURE_SETTINGS` 等，确认不误伤保留功能）；
   - `app/src/main/res/values/strings.xml`：移除已删功能的字符串与无障碍说明；
   - `app/src/main/java/cn/aomcarfiled/settings/Pages.java`、`SettingsActivity.java`、`HomeActivity.java`、`GardenActivity.java`、`Prefs.java`、`compat/GlobalActions.java`、`svc/BootReceiver.java`、`svc/BootGuardService.java`、`ui/FloatingBall.java`、`ui/FloatingStrip.java`、`ui/FullGestureBar.java`、`ui/GuideSheet.java`、`ui/BackgroundAppsPanel.java`、`data/AppCacheCleaner.java`、`AppDisplay.java`、`AppDrawerActivity.java`；
   - **自检与离线检查**（避免重复上次 `CheckSettings` 报 192 错的事故）：
     - `app/src/debug/java/cn/aomcarfiled/CheckSettings.java`
     - `app/src/debug/java/cn/aomcarfiled/SelfCheckActivity.java`
     - `tools/checks/` 中涉及已删模块的检查与 `docs/checks.json`（按需更新或剔除）。
2. **包名 / 版本 / 产物配置（`app/build.gradle`）**：
   - 默认建议：
     - `applicationId`：`cn.aomcarfiled.free`（同步修改 `namespace` 保持一致或按 Manifest 相对名核验，避免与正式版冲突）
     - 应用名（`strings.xml`）：`傲桌面-免费版`
     - `versionName`：`0.4.0-free-m777`
     - `versionCode`：`693`
     - `outputFileName`：release 为 `aomcarfiled-free.apk`，debug 为 `aomcarfiled-free-debug.apk`
   - 保持 `minifyEnabled true`、`shrinkResources true`、R8 裁剪、`coreLibraryDesugaringEnabled false` 及 `keystore/legacy.jks` v1+v2 双签不变。

---

## 3. 执行与验收步骤
1. 按 1.1–1.9 逐模块删除文件并清理全部引用（建议分批执行、每批 `rg`/检索确认零残留引用）。
2. 更新 `app/build.gradle` 与 `strings.xml`（免费版标识与版本）。
3. 清理 `CheckSettings.java` / `SelfCheckActivity.java` 中对应已删功能断言。
4. 运行构建验证（使用 `F:\AI开发\DSH\android-toolchain`）：
   - `assembleDebug`（确认 debug 与自检代码零编译错误）
   - `assembleRelease`（启用 R8 + `shrinkResources` 压缩打包）
5. 用 `aapt dump badging` 校验最终 `aomcarfiled-free.apk` 的：
   - 包名、应用名、`versionName`、`versionCode`
   - 文件大小（对比原 `m744` APK `779,498` bytes / `0.74 MB` 应明显更小）
   - 已无 `NavAccessibilityService` 等被删组件声明。
6. 确认主仓库 `f:\AI开发\DSH\傲桌面-CarFileD` 状态未受任何影响。

---

## 4. 交付物
- 精简后的独立工程：`f:\AI开发\DSH\傲桌面-CarFileD-free`
- 签名压缩 Release 包：`f:\AI开发\DSH\傲桌面-CarFileD-free\app\build\outputs\apk\release\aomcarfiled-free.apk`
- 一份简短验收报告：列出实删文件数、体积变化（对比 `0.74 MB`）、`aapt` 基本信息与编译结果。
