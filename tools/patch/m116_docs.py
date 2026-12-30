# -*- coding: utf-8 -*-
"""m116 文档：CHANGELOG 头条 + README §4.202 + DEV-SUMMARY 3ej65。

文档一律「原文 + 新增」，不做覆盖式重写（m102 事故）。
"""
import os

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))


def load(rel):
    p = os.path.join(ROOT, rel)
    b = open(p, 'rb').read()
    bom = b.startswith(b'\xef\xbb\xbf')
    if bom:
        b = b[3:]
    return p, b.decode('utf-8').replace('\r\n', '\n'), bom


def save(p, s, bom):
    open(p, 'wb').write((('\ufeff' if bom else '') + s.replace('\n', '\r\n')).encode('utf-8'))


CHANGELOG = """## 2026-11-16（红绿灯切换不再留白 · m116 发布）

- 需求：「导航卡片在红绿灯切换过程中空白，不显示黄灯」。
- 实机注入复现出三件事，全是同一个圈：① **黄灯圆盘中间是空的** —— 高德多数版本对黄灯不发读秒，`lightSec=-1` 让圈内数字算成 -1，被 `if (num > 0)` 挡掉，黄盘上什么都不画；② **黄盘 3s 就被收走** —— 黄灯的 1Hz 心跳同样因为 `lightSec<0` 进不了续约分支，本地计时停在第一条上，`YELLOW_HOLD_MS` 一到就回落成中性环 + 限速 60，用户看到的是「黄灯闪一下就没了」；③ **黄灯读秒被吃两秒** —— m106 的 2s 相位补偿是为红/绿追平高德浮窗定的，黄灯本身只有 3~5s，补偿后只剩一闪。
- 圈内内容收口到一个纯函数 `NavLightPolicy.ringNumber(status, cd, limit)`，四态：有灯有读秒 → 秒数（0 也画）；有灯无读秒 → `RING_DASH(-1)`；无灯 → 限速；什么都没有 → `RING_BLANK(-2)`。黄灯无读秒时圈内画两道圆头短横（项目惯例「没有真实数据就写 --」），既不空白也不编造秒数。
- 黄灯改「黏住」：同值心跳也续 `lightAt`，配额 `YELLOW_MAX_SAME=8` 条（≈8s）。黄灯没有数字可钉，不存在 m100「数据卡住数字定格」的风险，所以给足配额，让灯态跟着高德走到改灯那一帧。
- 黄灯不吃相位补偿：新增 `lagFor(status)`，黄灯 0ms、红/绿仍 `LAG_MS=2000`。黄灯短且提前提醒无害（减速本来就该早），宁可早、不能晚；红/绿口径一字未动。
- 圈位恒定：去掉 `if (hasLight || num > 0)` 这个「没灯又没数字就整块不画」的门槛。切换空档最差也画一圈中性细环，卡片上不再出现一个洞。
- 验证：离线 **18 套 527/0**（`navlightpolicy` 24 → 26：黄灯不吃补偿、红绿仍补 2s、`ringNumber` 四态、配额区间）；装机自检 **154/0**（+3：圈内四态、黄灯原值 + 红绿 18、黏住与到点回落）；crash 空。实机 2×2（`shots/m116/m116_evidence.png`，同一张导航卡、同一壁纸、同一组注入）：A m115 黄盘空白；B m116 黄盘 + 两道短横；C 黄灯心跳连发 7s 仍保持黄盘；D 黄灯带读秒 5 直接显示 5（不再被吃成 3）。
- 交付 `dist/legacy-home-m116-release.apk` 545484 B / `2acb11acde4380d152bc` / code 108 / `0.4.0-m116`，单 dex + V1/V2；m115 及更早包哈希未变。

"""

README = """
### 4.202 m116（2026-11-16，红绿灯切换不再留白）

**需求**：「导航卡片在红绿灯切换过程中空白，不显示黄灯」。

**现场**

在 720p 上注入 `60073 trafficLightStatus=4 greenLightLastSecond=15` 建绿，再注入 `status=2`（不带读秒）切黄，m115 的画面是：**黄盘出来了，但盘心是空的**；再过 3 秒，黄盘直接变成中性细环 + 限速 60。日志同时给出 `light=2/-1 cd=-1`。

三件事叠在一起：

| 现象 | 代码根因 |
|---|---|
| 黄盘中间空白 | 无读秒时 `num=-1`，绘制只判 `if (num > 0)` |
| 黄盘 3s 被收走 | 黄灯心跳 `lightSec=-1` 进不了 `lightPayload && lightSec >= 0` 的续约分支，`lightAt` 停在第一条 |
| 黄灯读秒一闪而过 | m106 的 2s 相位补偿对黄灯照样生效：广播 3 → 显示 1 |

**改法**

- **圈内内容收口**：新增 `NavLightPolicy.ringNumber(status, cd, limit)`，返回四种语义值 —— `>= 0` 画秒数（0 也要画，读完那一秒不能留白）、`RING_DASH(-1)` 画两道短横、无灯给限速、什么都没有给 `RING_BLANK(-2)`。`NavCardStore` 同名转发，绘制侧不再各算一套。
- **黄灯「黏住」**：`yellowSticky = isYellow(lightStatus) && lightSec < 0`，这条心跳也续 `lightAt`，配额走 `YELLOW_MAX_SAME = 8`。黄灯没有数字可定格，m100 那条「同值最多续 3 条」的限制对它没有意义。
- **黄灯不吃补偿**：`lagFor(status)` 黄灯返回 0，`effectiveElapsedFor()` 按灯态取。红 / 绿仍是 `LAG_MS = 2000`（8 帧连拍实证），断言里专门留了一条「红 20 → 18」守这条线。
- **圈位恒定**：删掉 `if (hasLight || num > 0)` 这层门槛。既无灯态又无限速时画中性细环 —— 圈的位置永远在，不会在切换空档突然少一块。

**为什么是「--」而不是数字**

黄灯的时长由路口决定（常见 3s，长路口 5~6s），高德不发就不存在权威值。硬套一个「3→2→1」等于编造秒数，正好违反本工程「没有真实数据就写 --」的红线；留白又会被当成「这块坏了」。两道短横落在中间：用户看得出这是「黄灯，等新灯态」，也知道没有倒计时可读。

**验证**

- 离线 **18 套 527/0**（`navlightpolicy` 24 → 26）。新增：黄灯 `countdownAt(2,3,0)=3`、黄 4s 广播显示 4、红 20 仍显示 18、`ringNumber` 四态、配额区间 5~12。
- 装机自检 **154/0**（+3）：圈内四态、黄灯读秒用原值 + 红绿仍补 2s、黄灯无读秒黏住且到点回落。
- 实机 2×2（`shots/m116/m116_evidence.png`，同一张导航卡、同一壁纸、同一组注入）：

| 格 | 内容 |
|---|---|
| A（m115） | 黄盘中间空白，只剩一圈黄 |
| B（m116） | 黄盘 + 两道短横 |
| C（m116） | 黄灯心跳连发 7 秒后仍是黄盘，没有回落成 60 |
| D（m116） | 黄灯带读秒 5 直接显示 5 |

**边界**：黄灯最多黏 8 条心跳（≈8s），之后仍按 3s 保底回落 —— 高德如果卡住一直报黄，不能无限留着。红 / 绿的无读秒行为没变（仍然立刻回落中性环），因为这两种灯本来就有读秒，缺了就是数据异常。

"""

DEV = """## 3ej65 m116（2026-11-16，红绿灯切换不再留白）

### 1. 现场与根因

注入 `10001`（转向 / 距离 / 道路 / 剩余）+ `60073`（灯态）后，把「绿 → 黄（不带读秒）」走一遍，m115 的画面是黄盘里空着，3 秒后整盘变回中性细环 + 限速 60。日志 `light=2/-1 cd=-1` 说明灯态在、读秒没有。

三处独立缺陷：

1. `ClockWidget` 的 `num` 是 `hasLight ? (hasCd ? cd : -1) : limit`，黄灯无读秒 → `-1`，绘制侧只判 `if (num > 0)`，于是盘心什么都不画。
2. `NavCardStore` 的续约分支门槛是 `lightPayload && lightSec >= 0`。黄灯 `lightSec=-1` 永远进不去，`lightAt` 停在第一条心跳上，`YELLOW_HOLD_MS` 一到就 `visibleStatus → 0`。
3. `NavLightPolicy.countdownAt` 对一切灯态都加 `LAG_MS=2000`。黄灯 3s 的广播直接显示 1。

### 2. 改动

- `NavLightPolicy`
  - `lagFor(status)` / `effectiveElapsedFor(status, elapsed)`：黄灯 0ms，红 / 绿 `LAG_MS`。`countdownAt` / `nextTickAt` 改走按灯态取补偿。
  - `YELLOW_MAX_SAME = 8`：黄灯无读秒的心跳配额。
  - `ringNumber(status, cd, limit)` + `RING_DASH(-1)` / `RING_BLANK(-2)`：圈内内容四态，绘制与自检共用同一份。
- `NavCardStore`
  - `yellowSticky` 判据；续约分支门槛改成 `lightSec >= 0 || yellowSticky`，配额按灯态取；`notifyUi` 同步放行。
  - 转发 `ringNumber()` / `ringNumberNow()` 与两个哨兵常量。
- `ClockWidget`
  - `num = NavCardStore.ringNumber(light, cd, limit)`。
  - 去掉 `if (hasLight || num > 0)` 门槛，圈位恒定。
  - `num >= 0` 画数字；`RING_DASH` 走新增的 `drawNavDash()`（两道圆头短横，线宽随圈半径，零分配）。
- 断言同步：`navlightpolicy` 里「黄灯读秒耗尽后保底续命」原来是 `countdownAt(2,3,0)==1`（吃 2s 补偿的口径），改成 `==3`，到期点从 3000ms 推到 4500ms；装机自检 `c5` 同步。

### 3. 两个容易踩的点

**补偿是给红/绿定的，不是给所有灯定的**。m106 的 2s 来自 8 帧连拍「广播 20 / 浮窗 18」，样本全是长读秒的红灯。黄灯只有 3~5s，同样的 2s 补偿在比例上就是「砍掉三分之二」。判据：任何「固定时长很短」的状态都不该套用按长时段标定的相位偏移。

**「有灯态没读秒」不是异常，是黄灯的常态**。m84/m100 的门槛都写成 `lightSec >= 0`，隐含假设「有灯就有读秒」，黄灯打破了这个假设。现在把「灯态」与「读秒」彻底解耦：灯态决定画什么盘，读秒只决定圈里写什么。

### 4. 验证

- 离线：**18 套 527/0**，`navlightpolicy` 24 → 26。
- 装机自检：**154/0**（m115 是 151），+3 条。
- 实机 2×2（`shots/m116/m116_evidence.png`）：A m115 黄盘空白 / B m116 两道短横 / C 黄灯心跳连发 7s 仍黄 / D 黄灯带读秒 5 显示 5。
- 反向验证（不截图，命令行确认）：红 20 仍显示 18（补偿没被误伤）；`status=0` 且限速 0 时画中性细环而不是空白。

### 5. 交付与状态

`dist/legacy-home-m116-release.apk` 545484 B / `2acb11acde4380d152bc81047d853922c87080d59d0b7b43a6979313a74437dd` / code 108 / `0.4.0-m116`，单 dex + V1/V2。包体 +781 B（相对 m115），全是代码。

设备停在夜间模式、前台桌面，布局与导航注入前的状态一致（本轮只做广播注入，没动 prefs）。`tools/patch/m116_apply.py` 复跑 21 处全 skip（插入类带 probe，替换类判 old）。

"""

# ---- CHANGELOG：头条插入（文件无 BOM）----
p, s, bom = load("CHANGELOG.md")
if "红绿灯切换不再留白 · m116" in s:
    print("SKIP  CHANGELOG.md")
else:
    s = CHANGELOG + s
    save(p, s, bom)
    print("APPLY CHANGELOG.md")

# ---- README：追加 §4.202（带 BOM）----
p, s, bom = load("README.md")
if "### 4.202 m116" in s:
    print("SKIP  README.md")
else:
    if not s.endswith("\n"):
        s += "\n"
    s = s + README
    save(p, s, bom)
    print("APPLY README.md")

# ---- DEV-SUMMARY：追加 3ej65（带 BOM）----
p, s, bom = load("docs/DEV-SUMMARY.md")
if "## 3ej65 m116" in s:
    print("SKIP  docs/DEV-SUMMARY.md")
else:
    if not s.endswith("\n"):
        s += "\n"
    s = s + DEV
    save(p, s, bom)
    print("APPLY docs/DEV-SUMMARY.md")

print("done")
