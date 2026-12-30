# -*- coding: utf-8 -*-
"""
m110 文档三件套。严格「原文 + 新增」，不做覆盖式写入（m102 覆盖事故红线）。
CHANGELOG 头条前置且无 BOM；README / DEV-SUMMARY 尾部追加且带 BOM；全 CRLF。
marker 必须与写入标题逐字一致（m107 曾因差两字复跑重复插入头条）。
"""
import io

P = r"C:/Users/AOMMASTER/Downloads/哈佛h6远峰车机/legacy_home"

CHANGELOG = '''## 2026-11-16（音乐卡漂飞粒子铺满整卡 · m110 发布）

- 需求：「只保留飘飞粒子估计，粒子在音乐卡片内部飞」。按取证口径理解为**撤掉 m109 的 20 柱仿真频谱带与峰值帽，只留光点**，并把活动范围从「卡底 26dp 窄带」放大到**整张音乐卡内部**；「估计」按笔误处理，不新增轨迹预测或音频采样，也不反复追问。
- 策略收敛（`data/MusicFxPolicy.java`）：整类删掉 `BANDS / ATTACK / DECAY / PEAK_FALL / 64×20 LUT / targetBand / smooth / peakAt`（按整仓判定无引用，不留死代码）；保留 `PARTICLES / FRAME_MS / driftX / driftY / running`，新增 `INSET_DP=10`、`SWAY_PERIOD=40`、`SWAY_AMPLITUDE=0.0024`、`sway(frame, phase)` 确定性三角波横摆、以及 **`inside(n, insetPx, size)` 卡内硬边界映射**（返回值恒在 `[insetPx, size-insetPx]`，尺寸不足时退化到中心）。`PARTICLES` 24→28：区域从 26dp 窄带扩到整卡后 24 个太稀。
- 绘制收敛（`widget/MusicFxView.java`）：删 `pBand / pPeak / RectF / band[] / peak[]`，只剩 2 支 `Paint` + 6 个 `float[]`；`onDraw` 只调 `drawCircle`（28 光点 × glow/dot 两遍 = 56 次），无 `drawRoundRect`。粒子一半上浮一半下沉，横移叠加三角波；**暂停 / 无会话时 `if (!playing) return` 一个光点都不画**（m109 暂停还留一帧 ×0.35 的静止光点）。构造里显式 `setClickable(false)`，整卡覆盖也不吃掉控件行点击。三处生命周期与 `running(playing, shown, focused)` 三重启停门槛不变。
- 接入（`card/MediaCard.java`）：`FrameLayout.LayoutParams` 从 `MATCH_PARENT × 26dp + Gravity.BOTTOM + bottomMargin=42dp` 改为 **`MATCH_PARENT × MATCH_PARENT`**，仍叠在 FrameLayout 上、不进 `col` 三段权重；粒子经 `inside()` 内缩到卡片内部，不贴边、不越界。紧凑档 `segments==0` 仍整块 `GONE`。负一屏 `GardenMusicCard` 不动。`app/build.gradle`：code 101→102、`0.4.0-m109`→`0.4.0-m110`。
- **开销口径变化**（承接上一轮性能实测）：每帧绘制调用从 m109 典型约 78 次降到**固定 56 次**，删掉静态 LUT 约省 5 KB，Paint 4→2、数组 8→6；排帧仍 20fps、仍零分配 / 零 sin / 零 Random / 零 saveLayer。代价是脏区从「26dp 窄带」变成**整张卡片**——但卷进去的仍只是这一个透明子 View 的 56 个圆，父卡 `MediaWidget.fitTitle()` 的 `measureText` 循环与 `Ui.ellipsize()` 不被触发。
- 验证：离线 **16 套 468/0**（`musicfx` 仍 17 项但内容全换：常量、卡内映射端点/中点/越界/全区间/小卡退化、横摆有界/相位/周期/负帧、双向漂飞回绕、三重门槛，外加 **4 条源码门禁**断言策略类无 `BANDS/ATTACK/LUT/targetBand`、绘制层无 `drawRoundRect/RectF/pBand`、`MediaCard` 不再有 26dp 窄带）；装机自检 **131/0**（6 项同样换成粒子口径）；`logcat -b crash` 空；APK 仅 `classes.dex` + V1/V2；设备 code 102 / `0.4.0-m110`。
- 实机 A/B（MuMu 1280×720、`HomeActivity` 前台、酷我 `cn.kuwo.kwmusiccar`，`shots/m110/m110_evidence.png` 为整卡 `[865,320,410,390]` ×2 的 2×4 拼图）：A 未播放 / G 暂停（`state=2`）**完全没有光点**；B 播放《我的歌声里》（`state=3`，中间键变暂停双条）卡片上／中／下三段均散布淡绿小圆点、**无任何绿色竖柱频谱带**；C~F 连拍四帧光点位置各异。`CardFxGrid.java` 以「相对暂停帧的绿色增量」统计卡片主体 `y=320..630`（排除进度条与三键行）：A 0 / B 1531（上 230、中 419、下 882）/ C-F 1542、1826、1614、1467 / G 0；相邻连拍帧绿色差分 1506、1766、1646、1391，**证明粒子铺满整卡且确实在动**。
- 性能补测（4 个 10s 窗口，`shots/m110/perf_m110.py` / `perf_m110.json`）：**janky 全 0、GC 全 0、`gfxinfo` 90 分位恒 5ms**；`DrawStart→SyncQueued` mean **0.061–0.069ms**、RenderThread `IssueDrawCommandsStart→FrameCompleted` p90 **1.076–1.885ms**、总帧 p90 **3.543–5.332ms**。播放/暂停两态的净增落在噪声内（draw mean 0.000ms、issue p90 +0.085ms、total p90 −0.617ms），**不编造净增值**；PSS 75–110MB 单调漂移属系统/封面 bitmap，不可归因特效；`am start` 重建界面时 `Views` 会跳到 65/102，稳定态恒 33。
- 踩坑：① 酷我冷启动时 `input keyevent 126` 会被吞，必须先让进程与 active session 就绪再发键，并**显式校验 `dumpsys media_session` 中 `cn.kuwo.kwmusiccar` 的 `state=3`** 才抓帧（首轮七张截图全是暂停态即栽在这里）；② 多会话下取首个 `state=PlaybackState` 不可靠，按包名解析；③ 全 Canvas 自绘使 `uiautomator dump` 只有 `android:id/content` 一个节点，卡片边界靠截图确定；④ 统计窗口必须排除进度条与绿色播放键，否则「整卡分布」的证据会被底部一条绿带污染。
- 边界：确定性视觉节奏，**不是真实音频分析、不随音乐变化**；仅 MuMu 验证，真车 `Visualizer(0)` 可用性与 `com.desay.svcarinfo` 大灯链路仍待实车验收。取证后按 `keyevent 127` 暂停、`am force-stop cn.kuwo.kwmusiccar`、前台回 `HomeActivity`、prefs 全程只读未改、crash 空。
- 交付 `dist/legacy-home-m110-release.apk` **503989 B** / SHA256 前 20 位 `055e93174ee59ba4a744` / 完整 `055e93174ee59ba4a74401096f78e43c031ca9c25dbf54ef2aae087fbe604e65` / code 102 / `0.4.0-m110`，单 dex + V1/V2，dist 与构建产物字节一致，m109 及更早包哈希未变。脚本 `tools/patch/m110_apply.py`、`m110_docs.py` 均幂等。
'''

README = '''### 4.196 m110（2026-11-16，音乐卡漂飞粒子铺满整卡）

**需求**：「只保留飘飞粒子估计，粒子在音乐卡片内部飞」。撤掉 m109 的 20 柱仿真频谱带与峰值帽，只留光点；活动范围从卡底 26dp 窄带放大到整张音乐卡内部。「估计」按笔误处理，不引入轨迹预测、不新增音频采样。

**口径**（`data/MusicFxPolicy.java`，纯 Java 可离线断言）：

| 常量 / 函数 | 值 / 语义 |
|---|---|
| `PARTICLES / FRAME_MS / INSET_DP` | 28 光点 / 50ms（20fps）/ 四边内缩 10dp |
| `SWAY_PERIOD / SWAY_AMPLITUDE` | 40 帧三角波 / 单帧最大横移 0.0024（归一化） |
| `inside(n, insetPx, size)` | 把 0..1 映射到 `[insetPx, size-insetPx]`，**粒子永不越出卡片**；尺寸不足退化到中心 |
| `sway(frame, phase)` | 确定性横摆，零 sin / 零 Random / 零分配 |
| `driftX / driftY / running` | 双向漂飞越界回绕 / 三重启停门槛（沿用 m109） |

整类删掉 `BANDS / ATTACK / DECAY / PEAK_FALL / 64×20 LUT / targetBand / smooth / peakAt`：按整仓判定无引用，不留死代码。`PARTICLES` 24→28 是因为区域放大后 24 个太稀。

**绘制**（`widget/MusicFxView.java`）：删 `pBand / pPeak / RectF / band[] / peak[]`，只剩 2 支 `Paint` + 6 个 `float[]`；`onDraw` 只调 `drawCircle`（28 光点 × glow/dot 两遍 = **56 次**），暂停 / 无会话时 `if (!playing) return` **一个光点都不画**。粒子一半上浮一半下沉、横移叠加三角波，位置和颜色都由字段预分配，零每帧 new。

**接入**（`card/MediaCard.java`）：`FrameLayout.LayoutParams` 从 `MATCH_PARENT × 26dp + Gravity.BOTTOM + bottomMargin=42dp` 改为 **`MATCH_PARENT × MATCH_PARENT`**，仍叠在 FrameLayout 上、不进 `col` 三段权重。View 覆盖整卡但 `setClickable(false)`，不消费触摸，控件行照常可点；粒子经 `inside()` 内缩，不贴边不越界。紧凑档仍整块 `GONE`，负一屏 `GardenMusicCard` 不动。

**开销变化**：每帧绘制调用 m109 典型约 78 次 → **固定 56 次**，删静态 LUT 约省 5 KB，Paint 4→2、数组 8→6；排帧仍 20fps，仍零分配 / 零 sin / 零 Random / 零 `saveLayer`。代价是脏区从 26dp 窄带变成整张卡片，但卷进去的仍只是这一个透明子 View 的 56 个圆，父卡 `fitTitle()` 的 `measureText` 循环与 `ellipsize()` 不被触发。补测 4 个 10s 窗口：**janky 0 / GC 0 / `gfxinfo` 90 分位恒 5ms**，UI draw mean **0.061–0.069ms**、RenderThread issue p90 **1.076–1.885ms**、总帧 p90 **3.543–5.332ms**；两态净增落在噪声内，不给可信净增值。

**验证**：离线 **16 套 468/0**（`musicfx` 17 项全换，含 4 条「已无频谱带」源码门禁）、装机自检 **131/0**、crash 空、单 dex + V1/V2。实机整卡拼图 `shots/m110/m110_evidence.png`：A 未播放 0 / G 暂停 0；B 播放《我的歌声里》绿色粒子像素 **1531**（上 230 / 中 419 / 下 882）；C~F 连拍 1542 / 1826 / 1614 / 1467，相邻帧差分 1391–1766 —— **铺满整卡且在动，无任何竖柱频谱带**。统计窗口 `y=320..630` 排除了进度条与绿色播放键。

**边界**：确定性视觉节奏，不是真实音频分析；仅 MuMu 验证，真车 `Visualizer(0)` 与大灯链路仍待实车验收。取证踩坑：酷我冷启动会吞掉 `keyevent 126`，必须校验 `cn.kuwo.kwmusiccar` 会话 `state=3` 后才抓帧。

**交付**：`dist/legacy-home-m110-release.apk` 503989 B / `055e93174ee59ba4a744` / code 102 / `0.4.0-m110`，单 dex + V1/V2；m109 及更早包哈希未变。
'''

DEV = '''

## 3ej59 m110（2026-11-16，音乐卡漂飞粒子铺满整卡）

### 1. 需求与理解

用户原话「只保留飘飞粒子估计，粒子在音乐卡片内部飞」。承接 m109（20 柱仿真频谱带 + 24 光点，特效 View 只有 26dp 高、贴在卡底）与紧接其后的「性能开销如何」。按取证口径收敛为两件事：

1. **只留粒子**：撤掉 20 柱频谱带、峰值帽、LUT 与 attack-decay 全套；
2. **在卡片内部飞**：特效 View 从底部窄带改为覆盖整张音乐卡，粒子坐标硬约束在卡片内缩区域内。

「估计」按笔误处理 —— 不引入轨迹预测、不新增 `RECORD_AUDIO` / `Visualizer`，也不重复发澄清问题（m109 两次 `AskUserQuestion` 均被跳过）。

### 2. 实现

`data/MusicFxPolicy.java` — 整类重写为粒子专用。删 `BANDS / ATTACK / DECAY / PEAK_FALL / LUT / targetBand / smooth / peakAt`（Grep 全仓确认只有 `MusicFxView`、`MusicFxCheck`、`SelfCheckActivity` 三处引用，可整块摘除）。新增：

```java
public static float inside(float n, float insetPx, float size) {
    if (size <= insetPx * 2f) return size * 0.5f;
    float v = n < 0f ? 0f : (n > 1f ? 1f : n);
    return insetPx + v * (size - insetPx * 2f);
}
public static float sway(long frame, int phase) {
    long n = (frame + (long) phase * 5L) % SWAY_PERIOD;
    if (n < 0L) n += SWAY_PERIOD;
    float half = (SWAY_PERIOD - 1) * 0.5f;
    return ((float) n - half) / half * SWAY_AMPLITUDE;
}
```

`inside` 是「粒子只在卡片内部」的硬边界，`sway` 让匀速直线漂移变成交错漂飞，两者都是可离线断言的纯函数。`PARTICLES` 24→28，`INSET_DP=10`，`FRAME_MS=50` 不变。

`widget/MusicFxView.java` — 删 `pBand / pPeak / RectF / band[] / peak[]`，字段只剩 2 支 Paint + 6 个 float[] + 构造时算好的 `insetPx`。`advance()` 每帧 `driftX(px, vx + sway(frame, i))` 与 `driftY(py, vy)`；`vy` 按 `i % 2` 取正负，一半上浮一半下沉。`onDraw` 开头 `if (!playing) return`，暂停 / 无会话完全不画；其余用 `inside()` 映射 x/y 后画 glow + dot 两个 `drawCircle`。

`card/MediaCard.java` — `FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)`，去掉 `Gravity.BOTTOM` 与 `bottomMargin=42dp`。**仍不进 `col`**，三段权重、`onSizeChanged` 的 post 重排、`applySegments` 里 `segments==0 → GONE` 全不动。`setClickable(false)` 保证覆盖整卡不吃控件点击。

版本 code 102 / `0.4.0-m110`。零新增权限、零新增依赖、单 dex。

### 3. 断言与门禁

`tools/checks/MusicFxCheck.java` 仍是 17 项但内容全换，其中 4 条是**源码门禁**（`java.nio.file.Files` 读源码字符串）：策略类不含 `BANDS/ATTACK/LUT/targetBand`、绘制层不含 `drawRoundRect/RectF/targetBand/pBand`、`MediaCard` 不含 `Ui.dp(c, 26)` 与 `Gravity.BOTTOM`。这比「只测纯函数」更硬 —— 防止柱状频谱带悄悄回潮。其余覆盖 `inside` 端点/中点/越界/全区间扫描/小卡退化、`sway` 有界/相位/周期/负帧、双向漂飞回绕、三重门槛。

`SelfCheckActivity.checkMusicFx()` 同样换成 6 项粒子口径，装机自检总数维持 **131/0**。

### 4. 实机取证

工具 `shots/m110/capture.py` + `CardFxGrid.java`。第一版取证七张图全是暂停态 —— **酷我冷启动时 `input keyevent 126` 被吞**；修正为「不 force-stop 酷我、进程与 active session 就绪后发 126、显式校验 `cn.kuwo.kwmusiccar` 的 `state=3` 才抓帧」，并按包名解析（多会话下首个 `state=PlaybackState` 读数不可靠）。

整卡裁切 `[865,320,410,390]` ×2 拼 2×4。统计口径「相对暂停帧的绿色增量 + 像素本身偏绿」，窗口 `y=320..630` 排除下方进度条与绿色三键：

| 格 | 状态 | 粒子像素 | 上 / 中 / 下 |
|---|---|---|---|
| A | 未播放 | 0 | 0 / 0 / 0 |
| B | 播放《我的歌声里》 | 1531 | 230 / 419 / 882 |
| C / D / E / F | 连拍四帧 | 1542 / 1826 / 1614 / 1467 | 三段均非零且逐帧变化 |
| G | 暂停 `state=2` | 0 | 0 / 0 / 0 |

相邻连拍帧绿色差分 1506 / 1766 / 1646 / 1391。截图同时可见 B–F 中间键为暂停双条、全卡无竖柱频谱带。

### 5. 性能与边界

静态：绘制调用 78→56 次/帧，删静态 LUT 约省 5 KB，Paint 4→2、数组 8→6；20fps、零分配 / 零 sin / 零 Random / 零 `saveLayer` 不变。脏区由 26dp 窄带变成整卡是唯一代价，父卡文字测量仍不卷入。

`perf_m110.py` 4 个 10s 窗口（`perf_m110.json`）：janky **0**、GC **0**、`gfxinfo` 90 分位恒 **5ms**；UI draw mean **0.061–0.069ms**、RenderThread issue p90 **1.076–1.885ms**、总帧 p90 **3.543–5.332ms**。播放/暂停净增落在噪声内（draw mean 0.000ms / issue p90 +0.085ms / total p90 −0.617ms），**不编造净增值**；PSS 75–110MB 单调漂移不可归因特效；`am start` 重建界面时 `Views` 跳到 65/102，稳定态恒 33。

边界：确定性视觉节奏，**不是真实音频分析**；仅 MuMu 验证，真车 `Visualizer(0)` 与 `com.desay.svcarinfo` 大灯链路待实车验收。取证后 `keyevent 127` 暂停、`am force-stop cn.kuwo.kwmusiccar`、前台回 `HomeActivity`、prefs 只读未改、crash 空。

交付 `dist/legacy-home-m110-release.apk` **503989 B**，SHA256 `055e93174ee59ba4a74401096f78e43c031ca9c25dbf54ef2aae087fbe604e65`（前 20 位 `055e93174ee59ba4a744`），dist 与构建产物字节一致，m109 及更早包哈希未变。文档：CHANGELOG 头条、本节 README §4.196（共 **184** 个 §4 小节）、DEV 3ej59；下一节 §4.197 / 3ej60。脚本 `tools/patch/m110_apply.py`（复跑 0 applied）、`m110_docs.py`（三处 SKIP）均幂等。证据在工作区 `shots/m110/`：`m110_evidence.png`、`a_idle.png` … `e_paused.png`、`final_home.png`、`capture.py`、`CardFxGrid.java`、`perf_m110.py` / `.json`，截图按红线不入库。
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
      '音乐卡漂飞粒子铺满整卡 · m110 发布')
write(P + '/README.md', README, 'append', True, '### 4.196 m110')
write(P + '/docs/DEV-SUMMARY.md', DEV, 'append', True, '## 3ej59 m110')
