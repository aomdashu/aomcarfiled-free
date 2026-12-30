# -*- coding: utf-8 -*-
"""m85 文档续编：CHANGELOG 置顶 / README §4.172 / DEV-SUMMARY 3ej35。

编码红线：CHANGELOG 无 BOM、README 与 DEV-SUMMARY 带 BOM，全部 CRLF；
一律 Python 二进制读写，不经过文本模式（避免 CRLF 被归一）。
"""
import os

ROOT = os.path.dirname(os.path.abspath(__file__))

CHANGELOG = """## 2026-11-14（导航卡布局重排：箭头放大下移 / 路名居中 / 时间加大 · m85 发布）

- 需求原话：「非机动车道向右移动和无名道路居中；放大导航图标到下面，时间加大」。四项分别对应 `drawNavCard` 的 `curRoad`（行 A 左「非机动车道」）、`nextRoad`（上部暗字「无名道路」）、转向箭头（`NavTurnArrows`）、`navClockText()`（行 B 左当前时间）。
- **布局方案**：箭头从上半部左侧移到**下半部左侧并放大**，上半部腾空后「距离 + 下一道路名」两行改为水平居中，下半部两行文字统一右移到箭头右侧让位，行 B 时间单独加大。红绿灯读秒圈仍钉在 `headCy`，`colL` / `colR` 列基准与「同一行同基线」口径不变，零分配 / 单 dex 不变。
- **改动**（`widget/ClockWidget.java` 的 `drawNavCard` 整体重排 + 注释）：① 上部不再画箭头，`bigLine` / `roadLine` 各自 `measureText` 后以 `headCenter = w*0.5f` 取中，并 clamp 到 `[pad, ringLeft]`，长路名先 ellipsize 再居中，绝不压到右上红圈；② 箭头尺寸 `arrowBig = min(boardH*0.93, w*0.30)`，占位按轮廓墨迹宽 `arrowInk = arrowBig*0.70`（`NavTurnArrows` 路径归一化在 ±0.343，墨迹约 0.686×size）而不是 size 全宽，省出 30% 宽度给文字；③ `colL` 由 `pad+inner` 改为 `pad+arrowBigW+gap`，行 A / 行 B 左列统一右移；④ 行 B 时间由 `lowSize` 改为 `clockSize = min(h*0.120, w*0.078)`（约 +26%），`eta` 降一档并扣掉 `clockW+gap` 限宽，不覆盖时间数字；⑤ 行 A `midSize` 略降、`road` / `rem` 限宽比例改 0.58 / 0.44，`byte[] PNG` 分支同步按墨迹宽占位。`app/build.gradle` 78→79 / `0.4.0-m84`→`0.4.0-m85`。
- **验证**（同机 m84 ↔ m85 像素量化，原始像素包围盒）：箭头墨迹 `(957,72)-(986,103)` 30×32 → 下半部 `(945,169)-(985,210)` 41×42；上部两行墨迹中心偏差 **4.0 px → 0.5 px**（16米 1068.5 / 无名道路 1072.5 → 1091.5 / 1091.0，即整卡居中）；行 A 左界 **968 → 1031**（右移 63 px），行 B 左界同为 1031、两者差 **0**（列基准一致）；时间 **49×15 → 65×19**（宽 +33% / 高 +27%）；右列「1.5公里」「预计到达」仍完整显示，无重叠、无省略号、无越界。昼夜两态取证：日间黑箭头 / 夜间白箭头，配色逻辑沿用 m79 未改。装机自检 **109/0**、纯 Java **14 套 397/0**、crash 缓冲为空；`docs/m85_before_after.png`、`m85_card_zoom.png`、`m85_day_night.png`、`m85_selfcheck.png`。
- **设备还原**：昼夜取证临时把 `night_mode` 从 1 改为 0，取图后用原始字节整文件写回，最终 `legacy_home.xml` 3417 B / SHA256 前 20 `988e53c6d651c8b81d1f` 与取证前**完全一致**，属主 `u0_a59` 未变；前台 `HomeActivity`、`animator_duration_scale=1`、最终装机 `0.4.0-m85`。
- **交付**：`dist/legacy-home-m85-release.apk` —— 454712 B，SHA256 前 20 位 `4e059ee7e8f5389ce5a59e61`，单 dex、V1+V2，versionCode 79 / 0.4.0-m85。m75～m84 包未覆盖，未提交 git。
- **边界**：四项均为本工程 `drawNavCard` 的相对布局调整，未改高德协议字段、未改读秒逻辑；仅 MuMu 模拟器验证，真车未测。本轮未复用参考 APK 的代码或资源。补钉后右列字号略降一档以容纳放大的箭头与加大的时间，长路名 / 长 ETA 仍由 `Ui.ellipsize` 兜底。

"""

README = """### 4.172 导航卡布局重排：箭头下移放大 / 路名居中 / 时间加大（2026-11-14，m85）

需求：「非机动车道向右移动和无名道路居中；放大导航图标到下面，时间加大」。

| 项 | 结论 / 改法 |
|---|---|
| 箭头 | 从上半部左侧移到**下半部左侧并放大**：`arrowBig = min(boardH*0.93, w*0.30)`，墨迹 30×32 → 41×42；占位按 `arrowInk = arrowBig*0.70`（轮廓归一化 ±0.343）而非 size 全宽，省 30% 宽度给文字 |
| 无名道路居中 | 上部不再画箭头，`bigLine` / `roadLine` 分别 `measureText` 后按 `headCenter = w*0.5f` 取中，clamp 到 `[pad, ringLeft]`，长名先 ellipsize 再居中，不压右上红圈 |
| 非机动车道右移 | `colL` 由 `pad+inner` 改为 `pad+arrowBigW+gap`，行 A / 行 B 左列统一从 968 右移到 1031（+63 px），两者左界差仍为 0 |
| 时间加大 | 行 B 由 `lowSize` 改 `clockSize = min(h*0.120, w*0.078)`（约 +26%）；`eta` 降一档且限宽扣 `clockW+gap`，不覆盖时间 |
| 配套 | 行 A `midSize` 略降、`road` / `rem` 限宽比例 0.58 / 0.44；`byte[] PNG` 分支同步按墨迹宽占位；红圈仍钉 `headCy`，同基线口径与零分配不变 |
| 版本 | `app/build.gradle` 78→79 / `0.4.0-m84`→`0.4.0-m85` |

**验收**：同机 m84↔m85 像素量化 —— 上部两行墨迹中心偏差 4.0→0.5 px（严格居中）；时间 49×15→65×19（宽 +33% / 高 +27%）；右列「1.5公里」「预计到达」完整、无重叠 / 无省略号 / 无越界。昼夜两态：日间黑箭头 / 夜间白箭头。自检 109/0、离线 14 套 397/0、crash 空。昼夜取证后偏好整文件还原，3417 B / `988e53c6d651c8b81d1f` 与取证前字节一致；前台 HomeActivity、动画倍率 1、最终装机 m85。证据 `docs/m85_before_after.png`、`m85_card_zoom.png`、`m85_day_night.png`、`m85_selfcheck.png`。

**边界**：纯 `drawNavCard` 相对布局调整，未动高德协议字段与 m84 读秒逻辑；仅 MuMu 验证，真车未测。右列字号略降一档以容纳放大箭头与加大时间，长文本仍由 `Ui.ellipsize` 兜底。

**交付**：`dist/legacy-home-m85-release.apk` —— 454712 B，SHA256 前 20 位 `4e059ee7e8f5389ce5a59e61`，单 dex、V1+V2，versionCode 79 / 0.4.0-m85。m75～m84 包未覆盖，未提交 git。
"""

DEV = """## 3ej35 m85（2026-11-14，导航卡布局重排：箭头下移放大 / 路名居中 / 时间加大）

### 1. 需求与元素定位

用户原话「非机动车道向右移动和无名道路居中；放大导航图标到下面，时间加大」。先抓当前装机 m84 的导航卡截图并放大 2 倍逐项定位，四项都能对到 `ClockWidget.drawNavCard` 的具体字段：

| 用户措辞 | 代码元素 | m84 位置（原始像素包围盒） |
|---|---|---|
| 非机动车道 | `s.curRoad`，行 A 左 | `(968,136)-(1076,158)` |
| 无名道路 | `s.nextRoad`，上部暗字 | `(1036,83)-(1109,100)`，与「16米」同为左对齐 `textX` |
| 导航图标 | `NavTurnArrows.draw` / `s.icon` bitmap，上半部左侧 | `(957,72)-(986,103)` 30×32 |
| 时间 | `navClockText()`，行 B 左，字号 `lowSize` | `(968,195)-(1016,209)` 49×15 |

四项相互关联：箭头要放大并下移，下半部左侧就被占用，行 A / 行 B 左列必须整体右移让位；上半部腾空后「距离 + 下一道路名」才谈得上居中。所以按一套连贯布局实现，而不是四处孤立偏移。

### 2. 几何设计

```
上部（headTop..boardTop）
  右上红圈：ringCx / headCy 不变
  bigLine「16米」+ roadLine「无名道路」：各自 measureText，
      x = clamp(headCenter - w/2, [pad, ringLeft - w])，headCenter = w*0.5
      → 两行共中心、整卡居中，长名先 ellipsize 再居中
下部（boardTop..boardBottom）
  左：arrowBig = min(boardH*0.93, w*0.30)，cy = (boardTop+boardBottom)/2
      arrowInk = arrowBig*0.70   // NavTurnArrows 路径 ±0.343，墨迹 ≈0.686*size
      cx = pad + arrowInk*0.5   // 墨迹左沿正好贴 pad
  右：colL = pad + arrowBigW + gap, colR = w - pad - inner（不变）
      行 A：curRoad / routeRemain 共用 baseA、colL / colR
      行 B：clockSize 时间 / eta 共用 baseB、colL / colR
```

关键取舍：**占位按墨迹宽而不是 size 全宽**。`NavTurnArrows.draw` 内部 `cv.scale(size,size)`，路径顶点归一化在 ±0.343，实际墨迹只占 `0.686*size`；m84 旧代码把 `arrowW = arrowH` 当占位，白留 31% 宽度。放大箭头后若仍按 size 占位，下半部两行必然被挤成省略号。改成 `arrowInk` 后省出足够宽度，只把行 A `midSize` 从 `min(h*0.105,w*0.070)` 略降到 `min(h*0.090,w*0.058)`、`road/rem` 限宽比例从 0.50/0.34 调成 0.58/0.44 即可容纳。

时间加大与 ETA 的冲突单独处理：行 B 时间改 `clockSize = min(h*0.120, w*0.078)`（m84 的 `lowSize` 约 22.8 → 28.7，+26%），`pNavDim` 降一档到 `lowSize*0.70`，且 `etaMax = colR - colL - clockW - gap`，`eta` 右对齐前按 `etaMax` 做 ellipsize —— 时间变大后不会盖住 ETA，ETA 也不会反向压到时间数字上。两条 Paint 都只在绘制帧 `setTextSize`，不分配对象。

### 3. 改动清单

| 文件 | 改动 |
|---|---|
| `widget/ClockWidget.java` | `drawNavCard` 方法体整体重排：上部箭头移除、两行文字居中（新增 `ringLeft` / `headCenter` / `bigW` / `roadLineW` / `bigX` / `roadX`）；下部新增 `boardH` / `arrowBig` / `arrowInk` / `arrowBigW` / `arrowBigCy`，矢量箭头与 bitmap 分支都按墨迹宽占位；`colL` 改为 `pad+arrowBigW+gap`；新增 `clockSize`，行 B 时间加大、eta 降档并按 `clockW` 限宽；`midSize` 略降、`road/rem` 限宽比例调整 |
| 同上 | Javadoc 追加 m85 段落；`postInvalidateDelayed(250L)` 读秒自刷新、灯态圈绘制、m83 中性环回落逻辑原样保留 |
| `app/build.gradle` | versionCode 78→79、versionName `0.4.0-m84`→`0.4.0-m85` |

未改：`NavCardStore`（协议 / 读秒）、`NavTurnArrows`（轮廓表）、`ensureNavPaints`（Paint 构造期定型）、`Ui`、`AndroidManifest`。onDraw 零分配、单 dex、minSdk23 / target33、零依赖红线全部不变。

### 4. 验证

| 判据 | 结果 |
|---|---|
| 箭头放大下移 | `(957,72)-(986,103)` 30×32 → `(945,169)-(985,210)` 41×42，纵向从上部移到下半部 |
| 无名道路居中 | 16米 / 无名道路墨迹中心 `1068.5 / 1072.5`（偏差 4.0 px）→ `1091.5 / 1091.0`（偏差 **0.5 px**） |
| 非机动车道右移 | 行 A 左界 968→1031（+63 px）；行 B 左界同为 1031，两者差 **0**（列基准一致） |
| 时间加大 | 49×15 → 65×19（宽 +33% / 高 +27%） |
| 无重叠 / 无截断 | 「1.5公里」`(1151,1214)`、「预计20:46到达」仍完整；放大图逐项目视无省略号、无越界 |
| 昼夜两态 | `night_mode=0` 日间黑箭头、`night_mode=1` 夜间白箭头，`docs/m85_day_night.png` |
| 回归 | 装机自检 **109/0**（`docs/m85_selfcheck.png`）、纯 Java **14 套 397/0**（`docs/checks.json`）、crash 缓冲为空 |
| 偏好还原 | 昼夜取证临时改 `night_mode`，取图后原始字节整文件写回；最终 `legacy_home.xml` 3417 B / SHA256 前 20 `988e53c6d651c8b81d1f` 与取证前一致，属主 `u0_a59` 未变；前台 `HomeActivity`、动画倍率 1、最终 `0.4.0-m85` |

过程中一次编译失败（`roadW` 在上部与行 A 两处重名，`registrymigrate` 套件报 0/1），把上部变量改名 `roadLineW` 并整份备份重跑补丁后恢复 14 套 397/0。另有一次 `m85_apply.py` 默认取会话目录而非工程目录、Javadoc 缩进写成 1 空格（实际 5 空格）导致精确替换失败，均已按二进制探测的原文本修正；未用 `git reset/clean`，旧包未覆盖。

### 5. 交付与边界

`dist/legacy-home-m85-release.apk` —— 454712 B，SHA256 前 20 位 `4e059ee7e8f5389ce5a59e61`，单 dex、V1+V2（apksigner 实测），versionCode 78→79 / `0.4.0-m84`→`0.4.0-m85`；m75～m84 包未覆盖，未提交 git（HEAD 仍 e6f76ce）。证据 `docs/m85_before_after.png`、`m85_card_zoom.png`、`m85_day_night.png`、`m85_selfcheck.png`。

边界：纯 `drawNavCard` 相对布局调整，未改高德协议字段 / 未改 m84 读秒逻辑；仅 MuMu 模拟器验证，真车未测，本轮未复用参考 APK 代码或资源。右列字号略降一档以容纳放大箭头与加大时间，长路名 / 长 ETA 仍由 `Ui.ellipsize` 兜底；`byte[] PNG` 图标分支按等比宽占位，真车该路径仍未实车核对。
"""


def rw(rel, mode, block):
    p = os.path.join(ROOT, rel)
    raw = open(p, 'rb').read()
    bom = raw.startswith(b'\xef\xbb\xbf')
    body = raw[3:] if bom else raw
    text = body.decode('utf-8').replace('\r\n', '\n')
    if mode == 'top':
        text = block + text
    else:
        if not text.endswith('\n'):
            text += '\n'
        text = text + '\n' + block
        if not text.endswith('\n'):
            text += '\n'
    out = text.replace('\n', '\r\n').encode('utf-8')
    if bom:
        out = b'\xef\xbb\xbf' + out
    open(p, 'wb').write(out)
    print(rel, 'bom=', bom, 'crlf=', b'\r\n' in out,
          'bareLF=', out.count(b'\n') - out.count(b'\r\n'), 'bytes=', len(out))


rw('CHANGELOG.md', 'top', CHANGELOG)
rw('README.md', 'append', README)
rw('docs/DEV-SUMMARY.md', 'append', DEV)
print('m85 docs done')
