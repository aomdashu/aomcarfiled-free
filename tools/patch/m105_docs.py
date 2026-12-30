# -*- coding: utf-8 -*-
"""
m105 文档三件套。严格「原文 + 新增」，不做覆盖式写入（m102 覆盖事故红线）。
CHANGELOG 头条前置且无 BOM；README / DEV-SUMMARY 尾部追加且带 BOM；全 CRLF。
"""
import io

P = r"C:/Users/AOMMASTER/Downloads/哈佛h6远峰车机/legacy_home"

CHANGELOG = '''## 2026-11-15（应用页翻页落位过量回弹修复 · m105 发布）

- 需求原话：「应用页图标翻页动画，图标翻页后会过量位移后回弹」。定位为**宽度口径不一致**，不是插值曲线过冲：`AppGridView.onDraw` 的邻页画在 `pageOffset ± grid.getWidth()`，跟手 `clamp` 也按图标格宽；但 `AppDrawerActivity.ACTION_UP` 的翻页目标却拿 `pageContent`（壁纸层）的整屏宽。
- 实机取证：`uiautomator dump` 得 `pageContent = [0,0][1280,720]`（1280px）、`AppGridView = [28,119][1252,719]`（1224px）；`root` 左右各 16dp × density 1.75 = 28px padding，差 **56px**。旧日志 `settle from=-637 to=-1280 dur=121ms`，而 `121 = round(230×643/1224)` 反证 duration 用的确实是 1224 —— 同一个方法里两套宽度。
- 后果：收尾动画多走 56px，终点时邻页仍在 -56px 没落位；`done` 回调 `applyPage()` 把 `pageOffset` 归零、邻页摘掉，画面反向跳 56px，读作「滑过头再弹回来」。
- 改法：`PageMotionPolicy` 新增纯函数 `pageTurnTarget(gridWidth, dir)` 与 `companionLanding(pageOffset, gridWidth)`；`AppGridView.onDraw` 的邻页 `shift` 与 `ACTION_UP` 的收尾目标共用这两个函数。`ACTION_UP` 把宽度拆成 `screenWidth`（退出阈值 18% 仍用整屏，行为不变）与 `gridWidth`（翻页落位）。
- 顺手修 `animatePageOffset` 里两个 `onAnimationEnd` 监听：第一个把 `pageSlide` 置 null 后第二个守卫恒 false，`arrive at=` 日志从未打出来过；合并为一个，少一次对象分配，并新增 `land=` 落位残差字段供实机取证。插值曲线、m102 淡化机制、m104 手感参数、分页数据模型一概不动。
- 验证：离线 14 套 **409/0**（新增 6 项）、装机自检 **112/0**（新增 2 项）、crash 零新增。正反翻页日志 `settle to=-1224 land=0px` / `arrive at=-1224 real=129ms land=0px`、`to=+1224 land=0px`，双向落位残差均为 0。
- 取证边界：MuMu 的 `animator_duration_scale` 对 ValueAnimator 生效（40x 下 `real=4418ms`），但 `screencap` 单帧约 591ms，且 56px 跳变发生在动画结束的**同一帧内**，帧采样无法稳定隔离；因此精确定量以「控件树宽度差 + land 日志 + 纯函数断言」三者互证，A/B 连拍只作收敛过程的定性参考（`shots/m105_evidence.png`、`shots/m105_landing_ab.png`）。
- 交付 `dist/legacy-home-m105-release.apk` 493810 B / `4963a9e28d0ac8e71eab` / code 97 / `0.4.0-m105`；补丁 `tools/patch/m105_apply.py`（幂等复跑 0/0 applied）、文档 `m105_docs.py`。
'''

README = '''### 4.191 m105（2026-11-15，翻页落位过量位移回弹）

**现象**：应用页翻页后图标先滑过落位点、再反向弹回来。用户原话「应用页图标翻页动画，图标翻页后会过量位移后回弹」。

**根因是两套宽度，不是曲线过冲**。`AppGridView.onDraw` 把邻页画在 `pageOffset ± getWidth()`，跟手 `PageMotionPolicy.clamp` 也按图标格宽；但 `AppDrawerActivity.ACTION_UP` 的翻页目标取 `pageContent`（壁纸层）的整屏宽。实机 `uiautomator dump`：壁纸层 `[0,0][1280,720]` = 1280px，图标格 `[28,119][1252,719]` = 1224px（`root` 左右各 16dp × 1.75 = 28px padding），差 **56px**。旧日志 `settle from=-637 to=-1280 dur=121ms`，而 `121 = round(230×643/1224)` 恰好反证时长用的 width 是 1224 —— 同一次收尾里两个口径并存。收尾多走 56px，终点时邻页还偏左 56px；`done` 里 `applyPage()` 归零偏移并摘邻页，画面反向跳 56px，就是用户看到的回弹。

**修法**：把口径收进 `PageMotionPolicy` 的两个纯函数 —— `pageTurnTarget(gridWidth, dir)` 生成收尾目标（严格 ±图标格宽，非法/未测量宽度保底 1px），`companionLanding(pageOffset, gridWidth)` 算邻页落位残差（0 = 新旧两页在终点帧逐像素重合；`pageOffset==0` 静止态直接回 0）。`AppGridView.onDraw` 的 `shift` 与 `ACTION_UP` 的 target 都消费它们，杜绝两处各算一次宽度再次分叉。`ACTION_UP` 另把 `screenWidth`（`shouldDismiss` 的 18% 退出阈值，行为不变）与 `gridWidth`（翻页落位）拆开。m102 交叉淡化、m104 的 `fadeProgress`/230-95-1.6、双页并排、零分配与分页模型全部不动。

**取证日志**：`animatePageOffset` 原先挂了两个 `onAnimationEnd`，第一个把 `pageSlide` 置 null 后第二个的守卫恒 false，`arrive at=` 从未打出来过；合并为一个并在两行日志里加 `land=`。改后正反两向：`settle from=-637 to=-1224 v0=-3500px/s dur=108ms land=0px` / `arrive at=-1224 real=129ms land=0px`，以及 `to=+1224 land=0px`；改前 m104 是 `to=-1280`（隐含 `land=-56px`）。

**验证**：离线 14 套 **409/0**（+6 项：目标取网格宽、终点零残差、复现旧口径 -56px、全程不过量单调、双向反对称、NaN/∞ 安全）；装机自检 **112/0**（+2 项：落位目标与零残差、残差全程不过量）；crash 缓冲为空。40x 慢放 A/B 连拍里，彩色图标重心曲线显示改后（F8 起 ≈0）比改前（F9 才 ≈0）更早落位，但 56px 跳变发生在动画结束的同一帧内、`screencap` 单帧约 591ms 抓不稳 —— 精确定量仍以上述宽度实测 + 日志 + 纯函数断言为准，不拿模糊对照充数。证据 `shots/m105_apps_ui.xml`、`shots/m105_evidence.png`、`shots/m105_landing_ab.png`、`shots/m105_after_page1.png` / `m105_after_page2.png`、`shots/m105_selfcheck.txt`。

**交付**：`dist/legacy-home-m105-release.apk` 493810 B / `4963a9e28d0ac8e71eab` / code 97 / `0.4.0-m105`，单 dex + V1/V2；m104 及更早包哈希未变。补丁 `tools/patch/m105_apply.py` 可幂等复跑。
'''

DEV = '''

## 3ej54 m105（2026-11-15，应用页翻页落位过量回弹）

### 1. 现象与定位

用户：「应用页图标翻页动画，图标翻页后会过量位移后回弹」。先排除插值曲线：`DecelerateInterpolator(1.6)` 的值域严格 [0,1]，`ValueAnimator.ofFloat(from,target)` 不会过冲；m104 注释里「无过冲无回弹」只对曲线成立。真正的问题在**目标点**。

实机 `uiautomator dump`（MuMu 1280×720 / density 280）：

| 对象 | bounds | 宽度 | 用途 |
|---|---|---|---|
| `pageContent`（壁纸层 FrameLayout） | `[0,0][1280,720]` | 1280px | 旧代码拿它当翻页收尾目标 |
| `AppGridView`（ScrollView 内） | `[28,119][1252,719]` | 1224px | 邻页绘制 `shift`、跟手 `clamp`、时长 extent |

`root.setPadding(pad, pad, pad, 0)`，pad = `Ui.dp(16)` × 1.75 = 28px，左右共 56px。旧日志 `settle from=-637 to=-1280 v0=-3500px/s dur=121ms`；而 `pageSettleDuration` 里 `byDist = 230 × d/extent`，`d = 643`，`round(230×643/1224) = 121`、`round(230×643/1280) = 116` —— 121ms 反证 extent 用的是 1224。同一次收尾，目标算 1280、时长算 1224，两套口径并存。

### 2. 后果链

1. 收尾动画把 `pageOffset` 推到 **-1280**（超过跟手阶段的 clamp 上限 1224 共 56px）——「过量位移」；
2. 邻页 `shift = pageOffset + gridWidth = -1280 + 1224 = -56`，终点那一帧邻页仍偏左 56px，没落在 0 位；
3. `done` 回调 `applyPage()` → `grid.setPage()` 把 `pageOffset` 归零、邻页摘掉，新页画在 0 位 —— 画面反向跳 56px，即「回弹」；
4. 淡化进度 `pr = |pageOffset|/gridWidth = 1280/1224 > 1` 被 clamp 到 1，末段两页 alpha 已到终值，跳变完全没有过渡遮掩，格外明显。

### 3. 实现

- `PageMotionPolicy.pageTurnTarget(gridWidth, dir)`：目标严格取 ±图标格自身宽度；`validExtent` 判非法/未测量，保底 1px，不给动画喂 0 或 NaN。
- `PageMotionPolicy.companionLanding(pageOffset, gridWidth)`：邻页落位残差，0 = 终点帧逐像素重合；`pageOffset==0` 静止态直接返回 0（没有邻页也没有残差），NaN/∞ 归零。
- `AppGridView.onDraw` 的 `shift` 改消费 `companionLanding`；`AppDrawerActivity.ACTION_UP` 的 `animatePageOffset` target 改消费 `pageTurnTarget`。绘制与收尾共用同一函数，杜绝再次分叉。
- `ACTION_UP` 拆 `screenWidth`（`shouldDismiss` 的 18% 退出阈值仍用整屏，退出行为不变）与 `gridWidth`（翻页落位，测量未完成时回退 screenWidth）。
- `animatePageOffset`：合并两个 `onAnimationEnd` 监听（原先第二个因 `pageSlide` 已被置 null 恒不执行，`arrive at=` 是死日志），少一次对象分配；`settle` / `arrive` 两行都加 `land=` 落位残差字段，实机可直接读出是否过量。
- **不动**：m102 交叉淡化、m104 `fadeProgress` 前 18% 保持段、230/95/Decelerate(1.6)、双页并排渲染、onDraw 零分配、分页数据模型、退出阈值口径。

### 4. 验证

- 离线 14 套 **409/0**（m104 403 + 6）：目标取网格宽、终点零残差、旧整屏口径复现 -56px、收尾全程不过量且单调收敛、双向反对称、NaN/∞ 与零宽度安全。
- 装机自检 **112/0**（m104 110 + 2）：落位目标与零残差、残差全程不过量；crash 缓冲为空。
- 正反翻页实机日志：
  - `settle from=-637 to=-1224 v0=-3500px/s dur=108ms land=0px` / `arrive at=-1224 real=129ms land=0px`
  - `settle from=669 to=1224 v0=3500px/s dur=104ms land=0px` / `arrive at=1224 real=133ms land=0px`
  - 改前 m104 对照：`to=-1280`（`companionLanding(-1280,1224) = -56`）。
- 40x 慢放（`animator_duration_scale=40`，`real=4418ms` 证明确实生效）双版同手势连拍，`shots/m105_landing_ab.png`；彩色图标重心相对落位帧的偏移显示改后 F8 起 ≈0、改前 F9 才 ≈0（`shots/m105_evidence.png`）。
- **取证边界（如实记录）**：`screencap` 单帧约 591ms，且 56px 跳变发生在动画结束的同一帧内（animator 末帧 → `done` → `applyPage`），帧采样无法稳定隔离该瞬间；收尾段又是两页淡化混合，不是纯平移，单一 shift 互相关会失效。因此精确定量以「控件树宽度差 + `land=` 日志 + 纯函数断言」三者互证，A/B 连拍只作定性参考，不声称量出 56px。倍率已恢复 1。

### 5. 边界与交付

只在「确认翻页」分支改目标点；未达阈值回位（`settlePage(0f)`）、到头阻尼、首页右滑退出、`pickMode` 单页、入场/离场补间全部保持原样。`pageTurnTarget` 对零宽度/NaN/∞ 保底 1px，`companionLanding` 对 NaN/∞ 归零，静止态不画邻页也不产生残差。

交付 `dist/legacy-home-m105-release.apk` 493810 B / SHA256 前 20 位 `4963a9e28d0ac8e71eab` / code 97 / `0.4.0-m105`，单 dex + V1/V2；构建产物与 dist 包 SHA 一致；m100/m102/m103/m104 及更早包哈希复核未变。文档：CHANGELOG 头条、本节 README §4.191（共 179 个 §4 小节）、DEV 3ej54；下一节 §4.192 / 3ej55。补丁脚本 `tools/patch/m105_apply.py`（幂等复跑 6 个文件全 0 applied）、`m105_docs.py`。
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
      '应用页翻页落位过量回弹修复 · m105 发布')
write(P + '/README.md', README, 'append', True, '### 4.191 m105')
write(P + '/docs/DEV-SUMMARY.md', DEV, 'append', True, '## 3ej54 m105')
