# -*- coding: utf-8 -*-
"""m104 文档三件套。严格「原文 + 新增」，禁止覆盖式写入。

CHANGELOG 无 BOM，README / DEV-SUMMARY 带 BOM，三者全 CRLF。
"""
import io

CHANGELOG = '''## 2026-11-15（仿氢桌面应用页翻页手感 · m104 发布）

- 需求原话：「仿造氢桌面的的应用页图标翻页效果」。先把设备上原车桌面 `com.mcar.auto/.activity.IndexActivity`（label「氢桌面」）拉起来实测：应用页是 5 列 × 3 行的**横向连续网格**，按住拖到半页（`shots/qing_half.png`）与五帧连拍（`shots/qing_frames.png`）都显示图标**纯平移、全程清晰、不淡化、不缩放、不旋转、不错峰**；APK dex 里虽有 `PageTransformer`/`Camera` 字样，实际画面无透视变形。取证素材 `shots/qing_apps.png`、`qing_home.png`、`qing_ui.xml`。
- 方向确认：给出三个选项后用户选「**保留淡化只调手感**」——不撤销 m102 的交叉淡化，只把缓动节奏与收尾调成氢桌面那种短促利落。
- 改法（两处节奏，淡化机制原样保留）：
  1. `PageMotionPolicy` 新增 `PAGE_FADE_HOLD=0.18f` 与纯函数 `fadeProgress(p)`：前 18% 行程两页都满不透明（读起来是氢桌面那种整排平移），剩余行程重新归一化后照旧走 m102 的 `easeInOut` 缓入缓出；`AppGridView.onDraw` 改消费 `fadeProgress(pr)`。
  2. 收尾 `PAGE_SETTLE_MAX_MS` 300→**230**、`MIN_MS` 120→**95**、`PAGE_SETTLE_DECEL` 1.3→**1.6**：起步更跟手、尾巴收得更利落，无过冲无回弹。`AppDrawerActivity` 已引用这三个常量，只改口径不动调用点。
- **验证**：装机自检 **110/0**（新增「前段保持清晰后段缓入缓出」「收尾短促减速」两项；m96 时代硬编码的 300/144/120 断言同步改成 230/177/95）；离线 14 套 **403/0**（新增 6 项 `fadeProgress`/收尾断言）；crash 零新增。实机 `logcat leghome.PageSlide`：`settle from=-652 to=-1280 v0=-2800px/s dur=118ms`；按住手指按四个进度连拍 `shots/m104_fade_seq.png`（pr=0.16 图标满清晰 → 0.31 → 0.47 → 0.63 逐渐交叉淡化，邻页从右侧跟进）。
- **取证说明**：曾尝试降级装 m103 做同机位 A/B，但降级安装触发 HOME 切换、前台被原车桌面抢占，两幅机位不一致（`shots/m104_ab.png` 作废），改以「同包内多进度序列 + 纯函数断言 + 收尾日志」三者互证，不拿无效对照充数。
- **交付**：`dist/legacy-home-m104-release.apk` —— 493103 B，SHA256 前 20 位 `38c3476c1722edfbabdafa`，单 dex、V1+V2，versionCode 95→96 / `0.4.0-m103`→`0.4.0-m104`。本轮自检断言修正后重建过一次，覆盖的是**本轮尚未交付的同名包**；m100/m102/m103 及更早包均未覆盖，未提交 git（HEAD 仍 `e6f76ce`）。
'''

README = '''### 4.190 仿氢桌面应用页翻页手感（2026-11-15，m104）

**需求**：仿造氢桌面的应用页图标翻页效果。这里的「氢桌面」是本机原车桌面 `com.mcar.auto`，不是一加氢 OS；工程 `docs/DEVICE.md` 早已把它标为当前原车桌面。

**实机取证**（不靠猜）：`am start -n com.mcar.auto/.activity.IndexActivity` → 点左下角九宫格进应用页 → `input motionevent DOWN/MOVE` 按住拖到半页、以及 `input swipe` 五帧连拍。结论：图标是 5 列 × 3 行的横向连续网格，翻页时**整排纯平移**，全程清晰、不淡化、不缩放、不旋转、不逐个错峰；两页内容在边缘连续接上。证据 `shots/qing_half.png`、`shots/qing_frames.png`、`shots/qing_apps.png`。APK 里 `PageTransformer`/`Camera` 的字符串存在，但画面没有透视变形，不能按「立体翻转」实现。

**方向**：三个候选里用户选「保留淡化只调手感」——m102 的交叉淡化不撤销，只调节奏。这既保住上一轮成果，又让跟手前半程贴近氢桌面。

**改动**（`data/PageMotionPolicy.java`、`ui/AppGridView.java`）：

| 项 | m102/m103 | m104 |
|---|---|---|
| 淡化进度 | `easeInOut(pr)` 全程铺开 | `fadeProgress(pr)`：前 `PAGE_FADE_HOLD=0.18` 恒 0（满清晰），剩余行程归一化后照旧 `easeInOut` |
| 收尾封顶 | 300ms | **230ms** |
| 收尾兜底 | 120ms | **95ms** |
| 减速指数 | `Decelerate(1.3)` | **`Decelerate(1.6)`** |

`fadeProgress` 是纯函数，NaN 与越界输入分别回 0 / 1；两端仍严格 0/1、全程单调有界。`AppDrawerActivity` 的收尾动画本来就引用这三个常量，只改口径不动调用点；`onDraw` 零分配、不 saveLayer、静止态 `pageOffset==0` 时 alpha 恒 1 的老口径全部不变。

**回归**：装机自检 **110/0**（+2 项；m96 硬编码断言 300/144/120 同步改为 230/177/95）、离线 14 套 **403/0**（+6 项）、crash 空。实机 `logcat leghome.PageSlide` 抓到 `dur=118ms`；四进度连拍 `shots/m104_fade_seq.png` 显示 pr=0.16 图标满清晰、0.31 起才逐渐交叉淡化、邻页从右侧跟进。

**取证边界**：降级装 m103 做同机位 A/B 时，HOME 被切回原车桌面导致机位不一致（该对比图作废），改用「同包多进度序列 + 纯函数断言 + 收尾日志」互证。

**交付**：`dist/legacy-home-m104-release.apk` 493103 B / `38c3476c1722edfbabdafa` / code 96 / `0.4.0-m104`。取证用 `animator_duration_scale` 已恢复 1，设备最终装机 m104。
'''

DEV = '''## 3ej53 m104（2026-11-15，仿氢桌面应用页翻页手感）

### 1. 需求与取证

用户「仿造氢桌面的的应用页图标翻页效果」。先确认「氢桌面」= 本机原车桌面 `com.mcar.auto`（`docs/DEVICE.md` 有登记），主 Activity `com.mcar.auto/.activity.IndexActivity`；左下角 `[0,640][100,720]` 的 `ll_change_button` 是应用页入口。取证手法：`uiautomator dump` 拿控件坐标、`input motionevent DOWN/MOVE` 按住停在半页、`input swipe ... & screencap` 五帧连拍，另把 `/data/app/.../base.apk` 拉回统计 dex 动画 API。

结论：5 列 × 3 行横向连续网格，翻页**纯平移**；图标全程清晰、不淡化、不缩放、不旋转、不错峰；dex 里虽有 `PageTransformer`/`Camera`，画面无透视，不能按立体翻转做。我们现状是 m92 双页并排 + m102 交叉淡化，差别主要在「一开始图标就变淡」。

### 2. 方向选择

给出三选项（纯平移不淡化 / 连续滚动不分页 / 保留淡化只调手感），用户选**第三项**：淡化机制原样保留，只把缓动节奏与收尾调成氢桌面那种短促利落。因此不删 `easeInOut`，也不改分页数据模型。

### 3. 实现

- `PageMotionPolicy` 新增 `PAGE_FADE_HOLD = 0.18f` 与 `fadeProgress(p)`：`p <= HOLD` 返回 0（两页满不透明），否则 `q=(p-HOLD)/(1-HOLD)` 再走 `easeInOut(q)`；NaN 安全、越界归 1、全程单调有界。
- `AppGridView.onDraw` 的淡化进度由 `easeInOut(pr)` 换成 `fadeProgress(pr)`。前半程读起来是氢桌面式整排平移，后半程仍是 m102 的缓入缓出交叉淡化。
- 收尾常量 `PAGE_SETTLE_MAX_MS` 300→230、`MIN_MS` 120→95、`PAGE_SETTLE_DECEL` 1.3→1.6。`AppDrawerActivity.animatePageOffset` 同时把这三个值喂给 `pageSettleDuration` 与 `DecelerateInterpolator`，调用点零改动；无过冲、无回弹。
- 断言同步：装机 `checkMotionPolicies()` 加 2 项，m96 硬编码的「静止/快甩/短程/终点」断言由 300/144/120 改为 230/177/95/0；离线 `PageMotionPolicyCheck` 加 6 项。

### 4. 验证

- 装机自检 **110/0**、离线 14 套 **403/0**、crash 零新增。
- `logcat leghome.PageSlide`：`settle from=-652 to=-1280 v0=-2800px/s dur=118ms`（快甩按速度口径收紧，比旧口径短）。
- 按住手指按 pr=0.16/0.31/0.47/0.63 四个进度连拍：`shots/m104_fade_seq.png` —— 前段图标满清晰、随进度增大才逐渐淡化，邻页从右侧跟进；`animator_duration_scale` 验证后恢复 1。
- A/B 尝试作废说明：降级装 m103 触发 HOME 切换，前台被原车桌面抢占，两幅机位不一致，不拿无效对照充数。

### 5. 边界与交付

淡化机制、双页并排渲染、零分配/不 saveLayer、静止态 alpha 恒 1、分页数据模型全部未动；本次只调节奏。`dist/legacy-home-m104-release.apk` 493103B / `38c3476c1722edfbabdafa` / code 96 / `0.4.0-m104`。本轮断言修正后重建过一次，覆盖的是本轮尚未交付的同名包，历史包未动。
'''


def read(path):
    return io.open(path, 'rb').read().decode('utf-8-sig').replace('\r\n', '\n')


def write(path, text, bom):
    text = text.replace('\r\n', '\n').replace('\n', '\r\n')
    data = (b'\xef\xbb\xbf' if bom else b'') + text.encode('utf-8')
    io.open(path, 'wb').write(data)


p = 'CHANGELOG.md'
old = read(p)
assert old.startswith('## 2026-11-15（地图卡片删除「地图位」文字 · m103 发布）')
assert 'm104 发布' not in old
write(p, CHANGELOG.strip('\n') + '\n\n' + old.lstrip('\n'), False)
print('CHANGELOG', len(read(p).split('\n')), 'lines')

p = 'README.md'
old = read(p)
assert '### 4.190' not in old and '### 4.189' in old
write(p, old.rstrip('\n') + '\n\n\n' + README.strip('\n') + '\n', True)
print('README', len(read(p).split('\n')), 'lines')

p = 'docs/DEV-SUMMARY.md'
old = read(p)
assert '## 3ej53' not in old and '## 3ej52' in old
write(p, old.rstrip('\n') + '\n\n\n' + DEV.strip('\n') + '\n', True)
print('DEV-SUMMARY', len(read(p).split('\n')), 'lines')
