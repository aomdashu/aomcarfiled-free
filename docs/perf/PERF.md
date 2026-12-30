# m146 性能基线与优化档案（2026-11-17）

测试环境：MuMu 12 模拟器（1280×720 / 真机代理），release 构建装机。
基线版本 0.4.0-m145（code 135，R8 前）；优化版本 0.4.0-m146（code 136，R8 后）。

## 一、基线（m145，R8 前）

| 指标 | 数值 | 采集方式 | 台账 |
|---|---|---|---|
| 冷启动 | 387 / 376 / 364 ms（均 376；`am start -W` TotalTime 377/371） | force-stop → am start，logcat `Displayed` | docs/perf/baseline_coldstart.txt |
| 卡顿 | 815 帧：**janky 0%（现代口径）**、legacy 7.48%；p50 5ms / p90 16ms / p95 18ms / p99 40ms | gfxinfo reset → 应用页开合×4 + 翻页×4 → gfxinfo | docs/perf/baseline_gfxinfo.txt |
| 内存 | PSS 74.4 MB、RSS 161.5 MB、Views 33 / Activities 1 / WebView 0 | dumpsys meminfo | docs/perf/baseline_meminfo.txt |
| 包体 | 563,297 B（单 dex + V1/V2） | APK 文件 | dist/legacy-home-m145-release.apk |

## 二、审计结论（代码审计 + 运行证据）

1. **壁纸首解码不阻塞启动**：WallpaperController 三处解码全在后台 Thread（267/308/354），主线程只贴已有帧——「异步化壁纸」这条常见建议在此仓不成立，无动作。
2. **卡顿已达标**：现代口径 janky 0%、p95 18ms——绘制节奏（粒子 20fps、读秒整秒对齐、分钟级 Ticker）此前的批次治理已到位，无再优化空间（p99 40ms 来自应用页首次构建，属一次性 warmup，二次打开消失）。
3. **内存健康**：PSS 74MB 中壁纸 LRU（RGB565 ~1.8MB×3）+ 组件位图为主，无泄漏迹象（Activities 1 / Views 33）。
4. **包体是唯一未治理项**：release `minifyEnabled false`——dex 里带着自检/文档性代码与未用资源；全仓 Java 零 R 引用、无 getIdentifier，唯一反射（SelfCheck 对 GardenWeather 的 Class.forName 负向断言）走 GardenView 直接引用，类必然保留——**R8 只裁剪（-dontobfuscate -dontoptimize）可行且可验证**。

## 三、优化项与 A/B 复测

### 项 1：release 开 R8 裁剪（m146-1，已实施）

- 改法：release `minifyEnabled true` + `shrinkResources true` + `proguard-rules.pro`（`-dontobfuscate` + `-dontoptimize`——只删未用代码/资源，不改名不重排，崩溃栈可读、行为零变化）。
- 包体 A/B：**563,297 → 545,375 B（-17,922 B / -3.2%）**；m146 定版 545,363 B（含版本号变更）。
- 启动 A/B：405 / 339 / 375 ms（均 ~373ms，与基线 376ms 持平，dex 略小无显著变化）。
- 回归：离线 29 套 653/0；装机自检 **183/0**（含 GardenWeather 反射负向断言，裁剪后仍通过）；关于页/桌面冒烟截图（shots/m146/about_minified.png）；aapt badging label/icon 完好；crash 0。

### 未采纳项（记录留档）

- 「粒子降帧省电」：m142 用户刚要求萤火虫式飞舞，视觉优先，不动。
- 「启动延迟 populate 分片」：376ms 已达标且无同步解码热点，收益不确定、回归面大，不动。
- 「混淆 + 优化」：崩溃栈改名影响真车排障，与可验证性冲突，明确排除。

## 四、复测锚点

下次复测直接跑本档案的采集命令：冷启动（Displayed ×3）、gfxinfo reset→交互→dump、meminfo、APK 字节。指标劣化 >10% 即回归。

## 五、车机内存预估（2026-11-17，应用户「预估当前车机内存占用」）

实测基准（m146 正式版，MuMu 720p）：静置 PSS **77.8MB** / RSS 150.3MB；应用页×3 翻页 + 负一屏进出后 PSS **89.6MB** / RSS 162.3MB（docs/perf/mem_est_idle.txt / mem_est_peak.txt）。构成：Java 堆活跃 10-12MB（含壁纸 LRU RGB565 1.8MB×≤3、封面/图标位图——Android 8 前位图像素数据在 Java 堆）+ Native 堆 23.6→41.4MB（随交互涨落，主因绘制缓冲与位图临时分配）+ Code ~15-20MB（多为 zygote/系统共享页）。

车机修正因子（Android 5.1 ART / 1280×720 / density 160 校准）：位图像素尺寸与 MuMu 相同（同为 720p、Ui 校准密度只影响绘制字号不影响位图内存）；ART 5.1 堆策略与新版差异对本负载不敏感；真车 HWUI 会有 GPU 侧纹理/表面内存（5.1 meminfo 不单列，落 native，估 +5~10MB）；ROM 库差异 ±10%。

**预估**：

| 场景 | 车机 PSS | 说明 |
|---|---|---|
| 冷启动静置 | **~70-80MB** | 以 MuMu 77.8MB 为基准 |
| 全功能走一圈后 | **~85-95MB** | 以 MuMu 89.6MB 为基准 |
| RSS 口径 | ~150-165MB | 大头是与 zygote/系统共享的 Code 页，非独占 |

系统占比：2GB RAM 车机常驻约 4-5%（PSS 口径）；1GB 车机约 8-10%。真车实值以 UI108 内存心跳（30 分钟 PSS）为准——「导出运行记录」即可对表，偏差 >20% 回来复测。
