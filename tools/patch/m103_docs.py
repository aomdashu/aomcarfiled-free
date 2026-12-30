# -*- coding: utf-8 -*-
"""m103 文档三件套：CHANGELOG 头条 / README §4.189 / DEV-SUMMARY 3ej52。

红线：一律「原文 + 新增」，禁止 s = add 式的覆盖写入；
CHANGELOG 无 BOM，README / DEV-SUMMARY 带 BOM，三者全 CRLF。
"""
import io

CHANGELOG = '''## 2026-11-15（地图卡片删除「地图位」文字 · m103 发布）

- 需求原话：「地图卡片删除"地图位"」。字面量排查：作为**卡片上可见文字**的「地图位」只有 `MapSlotView.onDraw` 的 `cv.drawText("地图位", cx, ty, title)` 一处；设置页、菜单、注释里的「地图位」是概念说明，不动。
- 改法：删掉标题行及它独占的 `title` Paint（`Ui.paint(c, 13, Ui.TEXT_DIM, 2)`）与 Align 恢复逻辑；「点一下打开 XX」从 `ty+19dp` 上移到 `ty`（`cy+40dp`），悬浮窗未授权提示从 `ty+38dp` 收到 `ty+19dp`。背景、虚线边、m94 纸飞机、点击/长按、贴位广播、三卡可换位（m99）全部不动，onDraw 仍零分配。
- 理由：高德浮窗收起时那行字像没做完的占位符；用户真正要的只是「点一下打开谁」。
- **验证**：A/B 同机位 `shots/m103_before.png` ↔ `shots/m103_after.png` / `shots/m103_cmp.png`（取证前 `am force-stop com.autonavi.amapauto`，否则浮窗盖住占位得到假阴性）；装机自检 **108/0**（纯删除，项数不变）、离线 14 套 **397/0**、crash 零新增。
- **交付**：`dist/legacy-home-m103-release.apk` —— 492671 B，SHA256 前 20 位 `4e49c29a58ed65e16efa`，单 dex、V1+V2，versionCode 94→95 / `0.4.0-m102`→`0.4.0-m103`；m100/m102 及更早包未覆盖，未提交 git（HEAD 仍 `e6f76ce`）。
'''

README = '''### 4.189 地图卡片删除「地图位」文字（2026-11-15，m103）

**需求**：地图卡片删除「地图位」。全仓字面量排查后确认，卡片上真正画出来的「地图位」只有 `widget/MapSlotView.java` 的 `onDraw` 一处；设置页与菜单里同名词是功能说明，不在本次范围内。

**改动**：删 `cv.drawText("地图位", cx, ty, title)`，连带摘掉只服务这一行的 `title` Paint 与 `Ui.TEXT_DIM` 引用，Align 恢复改挂在 `hint` 上；「点一下打开 XX」从 `ty+19dp` 上移到 `ty`（`cy+40dp`），琥珀色「悬浮窗未授权」提示从 `ty+38dp` 收到 `ty+19dp`。删字后不留一块空白，两行仍保持 19dp 行距；矮卡（≤140dp）本来就不画文字，现在只剩纸飞机。零分配口径不变。

**保留**：卡片底色 + 虚线描边、m94 高德纸飞机、点击拉起地图、长按地图菜单、悬浮窗未授权提示、开机贴位广播、m99 三卡地图位可换位，全部不动。

**回归**：同机位 A/B `shots/m103_before.png` ↔ `shots/m103_after.png`，对比图 `shots/m103_cmp.png`；取证前先 `am force-stop com.autonavi.amapauto`，否则高德悬浮窗盖住占位会得到「没显示」的假阴性。装机自检 **108/0**（纯删除，未增项）、离线 14 套 **397/0**、crash 空；最终装机 m103。

**交付**：`dist/legacy-home-m103-release.apk` —— 492671 B，SHA256 前 20 位 `4e49c29a58ed65e16efa`，versionCode 95 / `0.4.0-m103`。未提交 git（HEAD 仍 `e6f76ce`）。
'''

DEV = '''## 3ej52 m103（2026-11-15，地图卡片删除「地图位」文字）

### 1. 需求与定位

用户「地图卡片删除"地图位"」。先做全仓字面量排查：作为卡片上**可见文字**的「地图位」只有 `MapSlotView.onDraw` 的 `cv.drawText("地图位", cx, ty, title)`；其余出现在设置页开关说明、地图菜单提示、注释里，是概念名不是卡片渲染，不动。取证 `shots/m103_before.png`：左侧卡片自上而下是蓝色纸飞机 +「地图位」+「点一下打开 高德地图」。

### 2. 实现

- 删标题行 + 它独占的 `title` Paint / `Ui.TEXT_DIM`，`Paint.Align old` 与恢复改挂在 `hint` 上，避免留下死字段。
- 提示行从 `ty+19dp` 上移到 `ty`，未授权提示从 `ty+38dp` 收到 `ty+19dp`：删字后构图不塌，两行继续 19dp 行距。
- 背景 / 虚线边 / 纸飞机 / 点击与长按 / 贴位广播全不动；onDraw 零分配，无新增对象。

### 3. 验证

- A/B 同机位截图（先 `am force-stop com.autonavi.amapauto`，否则浮窗盖住占位得到假阴性）：after 里「地图位」消失、纸飞机与提示行仍在且上移；对比图 `shots/m103_cmp.png`。
- 装机自检 **108/0**（纯删除，项数不变）、离线 14 套 **397/0**、crash 零新增。
- 交付 `dist/legacy-home-m103-release.apk` 492671B / `4e49c29a58ed65e16efa` / code 95 / `0.4.0-m103`。

### 4. 边界

矮卡（高度 ≤140dp）本就不画文字，现在只剩纸飞机；设置页与菜单里的「地图位」措辞是功能说明，保留。高德浮窗正常显示时整块卡片被覆盖，本次改动只影响浮窗收起 / 未装地图时的占位态。
'''


def read(path):
    return io.open(path, 'rb').read().decode('utf-8-sig').replace('\r\n', '\n')


def write(path, text, bom):
    text = text.replace('\r\n', '\n').replace('\n', '\r\n')
    data = (b'\xef\xbb\xbf' if bom else b'') + text.encode('utf-8')
    io.open(path, 'wb').write(data)
    return len(data)


# 1) CHANGELOG：头条插到文件最前（原文明文保留）
p = 'CHANGELOG.md'
old = read(p)
assert old.startswith('## 2026-11-15（应用页翻页图标缓入缓出 · m102 发布）')
assert 'm103 发布' not in old
write(p, CHANGELOG.strip('\n') + '\n\n' + old.lstrip('\n'), False)
print('CHANGELOG', len(read(p).split('\n')), 'lines')

# 2) README：§4.189 追加到文件尾
p = 'README.md'
old = read(p)
assert '### 4.189' not in old and '### 4.188' in old
write(p, old.rstrip('\n') + '\n\n\n' + README.strip('\n') + '\n', True)
print('README', len(read(p).split('\n')), 'lines')

# 3) DEV-SUMMARY：3ej52 追加到文件尾
p = 'docs/DEV-SUMMARY.md'
old = read(p)
assert '## 3ej52' not in old and '## 3ej51' in old
write(p, old.rstrip('\n') + '\n\n\n' + DEV.strip('\n') + '\n', True)
print('DEV-SUMMARY', len(read(p).split('\n')), 'lines')
