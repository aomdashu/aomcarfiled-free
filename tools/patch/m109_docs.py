# -*- coding: utf-8 -*-
"""
m109 文档三件套。严格「原文 + 新增」，不做覆盖式写入（m102 覆盖事故红线）。
CHANGELOG 头条前置且无 BOM；README / DEV-SUMMARY 尾部追加且带 BOM；全 CRLF。
marker 必须与写入标题逐字一致（m107 曾因差两字复跑重复插入头条）。
"""
import io

P = r"C:/Users/AOMMASTER/Downloads/哈佛h6远峰车机/legacy_home"

CHANGELOG = '''## 2026-11-15（音乐播放特效：频谱带与漂飞粒子 · m109 发布）

- 需求脉络：先要「推荐低开销的音乐播放特效」，初始方案（3 根律动条 + 进度条端点脉冲，8fps）被判定**特效不明显**；随后提出参考 GitHub 开源频谱实现，又补充「或者和自闭桌面类似的粒子漂飞特效」。两轮取证后确认这两条其实是同一套东西，一次落地。
- 开源调研（本次实时查询）：`gauravk95/audio-visualizer-android` 899★ Java/Apache-2.0（Bar/Wave/Blob/Blast/CircleLine/HiFi）、`GautamChibde/android-audio-visualizer` 724★ Java/Apache-2.0、`bogerchan/Nier-Visualizer` 597★ Kotlin/Apache-2.0（独立渲染线程 + 可注入数据源）、`GitHubZJY/AudioVisualizeView` 236★ Java（圆形/水平/波浪/网状/粒子）、`michael007js/SpectrumForAndroid` 117★ Java（ExoPlayer `AudioProcessor` 直取 PCM 自算 FFT）。**一个都不能直接依赖**：这些库全部是「自己播音频 → 拿 PCM/FFT → 画」，而桌面是别人（酷我/网易云/高德）在播，拿不到播放器的 `audioSessionId`；加上本工程手写 aapt/javac/d8、纯 Java、零依赖、单 dex，JitPack AAR 与 Kotlin 库一律出局。
- 自闭桌面取证：模拟器上 `com.cartech.desktop` 已卸载，但工作区留有 `ct-update-806.apk`（`9.99-ac606-r806`）。`aapt dump badging/resources` + `dexdump` 只读取证，定位 `com.cartech.desktop.ParticleView`、`lyric_mode_on_particle`、`topLyricParticles`、`particleAmountPercent`、`StarBar/StarPick/StarSetup`。**它的字段就是 `int count` + `float[] px/py/vx/vy/radius/alpha` + `Random` + `Handler/Runnable` + 三支 `Paint`（`bandPaint/dotPaint/glowPaint`）+ `drawCircle`，并有 `setPlaying(boolean)/setHeavy(boolean)`** —— 即「底部频谱带」与「漂浮光点」本来就在同一个 View 里，且由播放态驱动。 这个结构与本工程「纯 Canvas 自绘、onDraw 零分配」完全同构，故按此复刻，不复制任何源码或资源。
- 真 FFT 为何不做：系统 `android.media.audiofx.Visualizer`（API 9+，零依赖）可用 `getFft(byte[])`，但官方明确要 `RECORD_AUDIO`，session 0（output mix）额外要 `MODIFY_AUDIO_SETTINGS`；社区实测部分 ROM 直接 `AudioFlinger could not create effect, status -1` / `initCheck failed -3`，第三方播放器即使创建成功也可能返回全 0。当前 `AndroidManifest.xml` 两个权限都没有，车机 ROM 更未验。**因此默认走确定性 LUT 仿真源，零新增权限、零 ROM 风险、100% 可用**；`MusicFxPolicy.targetBand(...)` 是唯一取数点，真车验证后换实现即可，平滑/峰值帽/粒子口径不用动。
- 实现一（`data/MusicFxPolicy.java`，纯 Java 可离线断言）：`BANDS=20 / PARTICLES=24 / FRAME_MS=50(20fps) / ATTACK=0.62 / DECAY=0.16 / PEAK_FALL=0.010`；静态初始化算好 64×20 的 `float[] LUT`（低频高、高频低），`targetBand(band, frame, playing)` 暂停与越界一律 0、`smooth` 上升快下降慢、`peakAt` 峰值帽只升或缓降且不低于柱高、`driftX/driftY` 越界回绕、`running(playing, shown, focused)` 三重启停门槛。**「跳动感」来自 attack-decay + 峰值帽，不是 FFT 数据本身**，这是开源库观感的共同来源。
- 实现二（`widget/MusicFxView.java`）：独立子 View，6 个 `float[]` + 4 支 `Paint` + 1 个 `RectF` 全部字段预分配，`onDraw` 只调 `drawRoundRect`（20 柱 + 峰值帽）与 `drawCircle`（24 光点 × glow/dot 两遍），**零 saveLayer / BlurMaskFilter / RadialGradient / clipPath / 属性动画 / 每帧 new**；半径在构造时用 `Ui.dpf` 预算好。`MediaBridge.Listener` 接 `playing`，`onAttached/onDetached`、`onWindowFocusChanged`、`onVisibilityChanged` 三处成对启停，暂停即清空 band/peak、`removeCallbacks` 并只画一帧静止（光点 alpha 降到 0.35）。每帧约 40 次 drawRoundRect + 48 次 drawCircle，20fps。
- 实现三（`card/MediaCard.java`）：`WidgetView` 是 FrameLayout，特效 View 以 `MATCH_PARENT × 26dp`、`Gravity.BOTTOM`、`bottomMargin=42dp` **叠在 FrameLayout 上而不进 `col` 的三段权重**——这是低开销的关键：脏区只有这条 26dp 窄带，不会卷进 `MediaWidget.fitTitle()` 的 `measureText` 循环、`Ui.ellipsize()` 与封面重绘。紧凑档（`segments==0`）在 `applySegments` 里整块 `GONE`。`GardenMusicCard`（负一屏底排小卡）保持原进度条不动。`app/build.gradle`：code 100→101、`0.4.0-m108`→`0.4.0-m109`。
- 验证：离线 **16 套 468/0**（新增 `musicfx` 17 项：常量、暂停/越界归零、LUT 值域与起伏、低频倾斜、负帧号回绕、attack/decay、峰值帽三条、粒子回绕、三重门槛）；装机自检 **131/0**（+6 项）；`logcat -b crash` 空；APK 仅 `classes.dex` + V1/V2。
- 实机 A/B（MuMu 1280x720、`HomeActivity` 前台、酷我 `cn.kuwo.kwmusiccar` 用 `input keyevent 126/127` 起停，`dumpsys media_session` 确认 `state=3` 播放 / `state=2` 暂停，`shots/m109/m109_evidence.png` 为 2×4 裁切放大拼图）：A 未播放 → 无柱带（bars=0）；B 播放《成都(Live)》→ 20 柱频谱带 + 峰值帽 + 漂浮光点清晰可见（bars=805）；C/D/E/F 连拍四帧柱高各异（bars=502/998/764/760），**波动成立**；G 暂停 → 柱状带完全消失、播放键回到三角（bars=0）。取证后 `am force-stop cn.kuwo.kwmusiccar`、前台回 `HomeActivity`、prefs 全程只读未改、crash 空。
- 取证边界：仿真频谱是**确定性视觉节奏，不是真实音频分析**，不声称「随音乐实时变化」；真车 `Visualizer(0)` 是否可用、`com.desay.svcarinfo` 大灯链路仍待实车验收；仅 MuMu 验证。自闭桌面 APK 仅只读反汇编取证，未复制代码、资源或引入依赖。
- 交付 `dist/legacy-home-m109-release.apk` **504594 B** / SHA256 前 20 位 `49c6b6c6cec067c26103` / 完整 `49c6b6c6cec067c2610358910f071a5b1b703e53fbff838452f208035f631ab2` / code 101 / `0.4.0-m109`，单 dex + V1/V2；m108 及更早包哈希未变。脚本 `tools/patch/m109_apply.py`、`m109_docs.py` 均幂等。
'''

README = '''### 4.195 m109（2026-11-15，音乐播放特效：频谱带与漂飞粒子）

**需求**：要「低开销的音乐播放特效」，初始的三根律动条被判定不明显；随后提出参考 GitHub 开源频谱实现，又补充「或者和自闭桌面类似的粒子漂飞特效」。取证后发现两者在参考实现里本就是同一个 View。

**开源调研**（本次实时查询，均不能直接依赖）：

| 项目 | ★ | 语言 / 许可 | 不能直接用的原因 |
|---|---|---|---|
| `gauravk95/audio-visualizer-android` | 899 | Java / Apache-2.0 | 需 `setAudioSessionId(mediaPlayer.getAudioSessionId())` 或 `setRawAudioBytes` |
| `GautamChibde/android-audio-visualizer` | 724 | Java / Apache-2.0 | 绑定自己的 MediaPlayer |
| `bogerchan/Nier-Visualizer` | 597 | Kotlin / Apache-2.0 | Kotlin + JitPack AAR，破坏零依赖/单 dex |
| `GitHubZJY/AudioVisualizeView` | 236 | Java | 读本地文件 / URL / raw 音频 |
| `michael007js/SpectrumForAndroid` | 117 | Java | 依赖 ExoPlayer + TarsosDSP，桌面没有播放管线 |

共性：都是「自己播音频 → 拿 PCM/FFT → 画」，而桌面是**别人在播**，只有 `MediaBridge.State.playing` 这个布尔值。

**自闭桌面取证**：`com.cartech.desktop` `ct-update-806.apk`（`9.99-ac606-r806`）只读取证（`aapt` + `dexdump`），定位 `com.cartech.desktop.ParticleView` 与 `lyric_mode_on_particle` / `topLyricParticles` / `particleAmountPercent`。它的结构是 `int count` + `float[] px/py/vx/vy/radius/alpha` + `Random` + `Handler/Runnable` + `bandPaint/dotPaint/glowPaint` + `drawCircle`，并有 `setPlaying(boolean)/setHeavy(boolean)` —— **「底部频谱带」与「漂浮光点」本来就在同一个 View 里**，且由播放态驱动。这与本工程「纯 Canvas 自绘、onDraw 零分配」完全同构，按此复刻，不复制源码或资源。

**为什么不做真 FFT**：系统 `android.media.audiofx.Visualizer`（API 9+）虽零依赖，但官方要求 `RECORD_AUDIO`，session 0（output mix）额外要 `MODIFY_AUDIO_SETTINGS`；社区实测部分 ROM `AudioFlinger could not create effect, status -1` / `initCheck failed -3`，第三方播放器可能返回全 0。车机 ROM 未验，故**默认确定性 LUT 仿真源，零新增权限、零 ROM 风险**；`MusicFxPolicy.targetBand(...)` 是唯一取数点，真车验证后换实现即可。

**口径**（`data/MusicFxPolicy.java`，纯 Java）：

| 常量 / 函数 | 值 / 语义 |
|---|---|
| `BANDS / PARTICLES / FRAME_MS` | 20 柱 / 24 光点 / 50ms（20fps） |
| `ATTACK / DECAY / PEAK_FALL` | 0.62 / 0.16 / 0.010 |
| `targetBand(band, frame, playing)` | 64×20 静态 LUT（低频高、高频低）；暂停与越界一律 0，不编造数据 |
| `smooth(current, target)` | 上升快、下降慢 —— 频谱「跳动感」的关键 |
| `peakAt(peak, value)` | 峰值帽只升或缓降，且不低于当前柱高 |
| `driftX / driftY` | 粒子横摆/上浮，越界回绕，不调用 sin |
| `running(playing, shown, focused)` | 三重启停门槛，任一不满足即停排帧 |

**低开销的关键不在少画几根柱，而在不让特效触发父卡重绘**：`WidgetView` 是 FrameLayout，`MusicFxView` 以 `MATCH_PARENT × 26dp` / `Gravity.BOTTOM` / `bottomMargin=42dp` 叠在 FrameLayout 上，**不进 `col` 的三段权重**；脏区只有这条 26dp 窄带，卷不进 `MediaWidget.fitTitle()` 的 `measureText` 循环、`Ui.ellipsize()` 与封面重绘。所有数组/Paint/RectF 字段预分配，半径构造时算好，`onDraw` 只有 `drawRoundRect` + `drawCircle`，零 `saveLayer` / 模糊 / `clipPath` / 属性动画 / 每帧 new；暂停、不可见、失焦即刻 `removeCallbacks` 并只画一帧静止。紧凑档整块 `GONE`，负一屏 `GardenMusicCard` 保持原进度条不动。

**验证**：离线 **16 套 468/0**（新增 `musicfx` 17 项）、装机自检 **131/0**（+6）、crash 空、单 dex + V1/V2。实机 A/B（`shots/m109/m109_evidence.png`，2×4 裁切放大拼图）：未播放 bars=0；播放《成都(Live)》bars=805，20 柱 + 峰值帽 + 漂浮光点清晰可见；连拍四帧 bars=502/998/764/760 柱高各异；暂停 bars=0 且柱状带完全消失。

**边界**：仿真频谱是确定性视觉节奏，**不是真实音频分析**；真车 `Visualizer(0)` 可用性与大灯链路仍待实车验收；仅 MuMu 验证。

**交付**：`dist/legacy-home-m109-release.apk` 504594 B / `49c6b6c6cec067c26103` / code 101 / `0.4.0-m109`，单 dex + V1/V2；m108 及更早包哈希未变。
'''

DEV = '''

## 3ej58 m109（2026-11-15，音乐播放特效：频谱带与漂飞粒子）

### 1. 需求收敛过程

1. 「推荐低开销的音乐播放特效」→ 初版方案是 3 根律动条 + 进度条端点脉冲（独立子 View / 8fps / LUT / 零分配），开销极低。
2. 用户反馈「特效不明显，有没有 git 开源的特效，频谱波动这种」→ 查 GitHub 开源实现，给出放大版 20 柱 + 峰值帽示意。
3. 用户补一句「或者和自闭桌面类似的粒子漂飞特效」→ 取证 `com.cartech.desktop` 后发现**频谱带与漂飞光点在参考实现里是同一个 `ParticleView`**，于是两个方向合并，一次落地。

两次澄清问题均被跳过，按取证得到的默认口径直接实施：仿真数据源 + 卡底 20 柱带状 + 24 光点。

### 2. 只读取证

工作区 `sdcard/Android/data/com.cartech.desktop/files/ct-update-806.apk`（`9.99-ac606-r806`，4.3MB，3 个 dex）。工具：`aapt dump badging` / `aapt dump --values resources` / `build-tools/33.0.2/dexdump.exe -d`（无 jadx，dex 内类名是明文，可直接用 Python 正则扫 ASCII 串定位）。

命中：`Lcom/cartech/desktop/ParticleView;`、`lyric_mode_on_particle`、`topLyricParticles`、`previousLyricParticles`、`particleAmountPercent`、`setTopLyricParticleAmount`、`StarBar/StarPick/StarSetup`、`id/floatLayer`、`ic_wx_snow`。

`ParticleView` 类段字段：`int count`、`float[] alpha/band?/px/py/radius/vx/vy`、三支 `Paint`（`bandPaint / dotPaint / glowPaint`）、`boolean heavy`、`Random`、`Handler`、`Runnable`、`long`；方法含 `start / setPlaying(boolean) / setHeavy(boolean) / isHeavy() / onDraw(Canvas) / (I)V`；绘制调用统计 `drawCircle ×2`、`setColor ×3`、`invalidate ×3`、`Random ×20`；常量含 `96 / 90 / 70 / 38 / 255 / 190 / 1000.0f / 0.5f / 0.25f / 6.0f / 4.0f`。**结论：纯 Canvas 粒子系统，零 OpenGL、零 saveLayer，靠 `float[]` + `Handler` 排帧 + `setPlaying` 开关**，与本工程红线同构。

### 3. 实现

`data/MusicFxPolicy.java` — 纯 Java，静态初始化 64×20 `float[] LUT`；`targetBand / smooth / peakAt / driftX / driftY / running` 六个纯函数。运行期零分配、零 sin、零 Android 依赖。

`widget/MusicFxView.java` — `View` 子类，6 个 `float[]`（band/peak/px/py/vx/vy/pa/radPx）、4 支 `Paint`、1 个 `RectF` 全部字段预分配；`onDraw` 画 20 柱 + 峰值帽（`drawRoundRect`）与 24 光点（glow + dot 两遍 `drawCircle`）；`tick` Runnable 每 50ms 调 `advance()` 后 `invalidate()`；`MediaBridge.Listener` 接 `playing`，三处生命周期成对启停。暂停时 `Arrays.fill(band,0)` + `Arrays.fill(peak,0)` + `removeCallbacks` + 只画一帧静止（光点 alpha ×0.35）。

`card/MediaCard.java` — 构造里 `addView(fx, FrameLayout.LayoutParams(MATCH_PARENT, 26dp) + Gravity.BOTTOM + bottomMargin=42dp)`；`applySegments` 里 `segments==0 → GONE`。**不进 `col`**，三段权重与 `onSizeChanged` 的 post 重排逻辑完全不动。

版本 code 101 / `0.4.0-m109`。零新增权限、零新增依赖、单 dex。

### 4. 验证

离线 `bash tools/checks/run.sh` → **16 套 468/0**，`musicfx` 17 项全绿（LUT 值域/起伏/低频倾斜/负帧回绕、attack-decay、峰值帽三条、粒子回绕、三重门槛）。装机 `SelfCheckActivity` → **131/0**，crash 缓冲空，`aapt dump badging` code 101 / `0.4.0-m109`，仅 `classes.dex`。

实机：`monkey -p cn.kuwo.kwmusiccar 1` + `input keyevent 126`，`dumpsys media_session` 见 `state=3`；回 `HomeActivity` 等 2s 轮询后截图。`shots/m109/m109_evidence.png` 为 2×4 裁切放大拼图（每格裁 `[860,575,420,140]` ×2），`FxGrid.java` 同时统计频谱带窗口内的强调色柱像素：

| 格 | 状态 | bars |
|---|---|---|
| A | 未播放 | 0 |
| B | 播放《成都(Live)》 | 805 |
| C/D/E/F | 连拍四帧 | 502 / 998 / 764 / 760 |
| G | `keyevent 127` 暂停（`state=2`） | 0 |

C~F 数值各异证明柱高确实在波动；A/G 为 0 证明无会话与暂停时柱状带完全不画。统计窗口收窄到频谱带自身（Y..Y+42），避开下方进度条，否则暂停帧会混入进度条像素。

### 5. 边界与交付

**如实记录**：仿真频谱是确定性视觉节奏，不声称随真实音频变化；真车 `Visualizer(0)` 能否创建、是否返回全 0，以及 `com.desay.svcarinfo` 大灯链路仍待实车验收；仅 MuMu 验证。自闭桌面 APK 只做只读反汇编取证，未复制代码/资源、未引入依赖。取证后 `am force-stop cn.kuwo.kwmusiccar`、前台回 `HomeActivity`、prefs 全程只读未改、crash 空。

交付 `dist/legacy-home-m109-release.apk` **504594 B**，SHA256 `49c6b6c6cec067c2610358910f071a5b1b703e53fbff838452f208035f631ab2`（前 20 位 `49c6b6c6cec067c26103`），dist 与构建产物字节一致，m108 及更早包哈希未变。文档：CHANGELOG 头条、本节 README §4.195（共 **183** 个 §4 小节）、DEV 3ej58；下一节 §4.196 / 3ej59。脚本 `tools/patch/m109_apply.py`（复跑 0 applied）、`m109_docs.py`（三处 SKIP）均幂等。证据在工作区 `shots/m109/`：`m109_evidence.png`、`a_idle.png` … `e_paused.png`、`final_home.png`、`FxGrid.java`，截图按红线不入库；反编译中间产物 `ct_dec/` 同在工作区。
'''


def write(path, text, mode, expect_bom, marker):
    raw = io.open(path, 'rb').read()
    s = raw.decode('utf-8-sig').replace('\r\n', '\n')
    if marker in s:
        print('SKIP (already present):', path.split('/')[-1])
        return
    if mode == 'prepend':
        out = text.strip('\n') + '\n\n' + s.lstrip('\n')
    else:
        out = s.rstrip('\n') + '\n\n' + text.strip('\n') + '\n'
    out = out.replace('\r\n', '\n').replace('\n', '\r\n')
    data = (b'\xef\xbb\xbf' if expect_bom else b'') + out.encode('utf-8')
    io.open(path, 'wb').write(data)
    print('WROTE', path.split('/')[-1], 'lines', out.count('\n'),
          'BOM', data[:3] == b'\xef\xbb\xbf', 'bytes', len(data))


write(P + '/CHANGELOG.md', CHANGELOG, 'prepend', False,
      '音乐播放特效：频谱带与漂飞粒子 · m109 发布')
write(P + '/README.md', README, 'append', True, '### 4.195 m109')
write(P + '/docs/DEV-SUMMARY.md', DEV, 'append', True, '## 3ej58 m109')
