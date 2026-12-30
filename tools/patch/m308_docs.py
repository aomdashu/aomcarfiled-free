# -*- coding: utf-8 -*-
"""m308 文档三段：CHANGELOG 头 + README 第 2 行 + DEV-SUMMARY 3ej216 节。"""
import io
import os

ROOT = r"F:\AI开发\DSH\傲桌面-CarFileD"

CHANGELOG_ENTRY = """## 2026-12-01（导航卡 12 秒后自己消失 + 点地图位不回桌面 + 删定位城市 · m308 开发版）

### 需求（用户三条，同一轮）

1. 「高德发起导航时不会拉起导航卡片，需要重启桌面才有导航卡片」
2. 「地图没开启时，点击地图后需要补一个自动返回桌面的」
3. 「删除时间卡片的定位城市」

### 一、导航卡不是「不拉起」，是**拉起后又消失**

用户描述是「需要重启桌面才有」，实测复现出来更准确：卡片会出来，**12 秒后自己消失**。

复现（模拟器，注入 10019 状态 + 10001 路线分片）：

```
00:31:33 syncNavCard active=true  navShown=false → 卡片出现
00:31:42 nav state=4 navigating=true        ← 高德切后台，只发 4
00:31:46 syncNavCard active=false navShown=true → 卡片消失
```

`navigating` 一直是 `true`，卡片却收了 —— 说明问题在**新鲜度**不在状态值。

**根因**：`applyNavState()` 把 3/4（前台/后台）一律当「与导航无关」丢进 else 分支，
既不更新 `sNavStateAt` 也不续期；而 `activeBy()` 对「已收到过 10019」只认状态新鲜度，
12 秒一到就判非导航。

高德的实际行为是：**前台发 3，切到后台开始导航后改发 4**。所以只要用户点完导航
就切走（或者桌面本来就在后台），收到的全是 4，卡片必死。

**为什么不能直接把 4 当心跳**：m239 的注释是对的 —— 高德在**未开导航的巡航态**
里同样 1Hz 发 3/4，无条件续期会让导航卡在巡航时永久挂着，那正是 m239 当初修掉的 bug。

**修法**：判据改成三条同时成立才续命 ——

```java
} else if (state == 4 && sNavigating && routeContentFresh()) {
    sNavStateAt = SystemClock.elapsedRealtime();
}
```

新增 `routeContentFresh()`：路线内容仍在 12 秒窗口内。为什么不能直接用
`hasRouteContentNow()`：那个只看字段有没有值，而字段在导航结束后**不会被清空**
（m247 只清瞬时量，留着路线字段是为了「8 到达后几十 ms 还没收到 10001」时不误收）。
必须同时确认「这些字段不是上一次导航的残影」。

三类情形各自安全：

| 情形 | 结果 |
| --- | --- |
| 真在导航、后台只发 4 | 三条全成立 → 续命，卡片不消失 |
| 巡航态（未开导航）1Hz 发 4 | `sNavigating=false` → 第二条不成立，不续命 |
| 导航中途崩了、残留分片也过期 | 第三条不成立 → 12 秒照旧收起 |

### 二、点地图位后自动回桌面

原实现 `openDirect` → `MapLauncher.open()`：拉起高德后高德的前台 Activity 顶到最前，
桌面整屏让位。而地图位这块区域的用途是「**显示**地图」，不是「跳到地图里去操作」。

修法不用新写延时 —— `svc/BootMapLaunch` 的开机自启链路已经有一模一样的动作
（拉起 → 延时 → `ACTION_MAIN+CATEGORY_HOME` 带回 → onResume 里 post 一次 mapSync 贴位），
而且踩过「onPause 里无条件 closemap 把刚贴好的浮窗收掉」这个坑（m279 的 sLaunching 窗口）。

新增 `BootMapLaunch.onClickMapLaunch(activity)`（静态，借 `foreground` 取到同一个
`restoreHome`），`MapLauncher.openWithReturnHome(activity)` 包一层，`MapMenu.openDirect`
改调它。

为什么复用而不是复制一段：带回桌面只有一处实现，复制意味着以后改延时/标志顺序要改两处。

### 三、删除时间卡片的定位城市

`TimeCard.refreshWeather()` 不再读 `WeatherHeaderPolicy.location(Prefs.weatherCityName(...))`，
`locationLine` 恒为空串。

为什么只置空不删字段：摘要行两处绘制（表盘档居中行 / 数字档底行）都有
「weatherText 为空则只画日期」的分支，置空即自然回到「只有日期」口径，
绘制代码一行不用动，也不会有空串被 `join()` 拼成「12月1日 周二 ·」这种尾巴。

城市数据仍在 `Prefs.weatherCityName` 里（天气取数要用它），只是不再画到卡上 ——
这是显示层改动，不动数据层。

### 改动文件

| 文件 | 改动 |
| --- | --- |
| `data/NavCardStore.java` | 新增 `routeContentFresh()`；4 在「导航中 + 路线新鲜」时续 sNavStateAt |
| `svc/BootMapLaunch.java` | 新增静态 `onClickMapLaunch(activity)` |
| `compat/MapLauncher.java` | 新增 `openWithReturnHome(activity)` |
| `menu/MapMenu.java` | `openDirect` 改走 `openWithReturnHome` |
| `card/TimeCard.java` | `refreshWeather` 不再取城市，`locationLine` 恒空 |
| `tools/checks/WeatherHeaderPolicyCheck.java` | 断言按新语义反转 + 新增 `code()` 剥离注释 |

### 顺带修的一处断言陷阱

改完城市后离线检查红了一条 `摘要行接入定位城市而非天气串`（m130 的断言）。
反向改写后仍然红 —— 原因是我在注释里为了解释「城市数据仍在 `Prefs.weatherCityName` 里」
写了那个串，`contains` 把它当成了「还在读城市」。

新增 `code(src)` 剥掉块注释与行注释再判断。**源码扫描断言最容易踩的就是注释误伤**。

### 验证

- 已编译：`BUILD SUCCESSFUL`（`versionCode 244` / `0.4.0-m308`）
- 离线检查通过：**30 套 / 686 条，0 失败**
- 装机自检：导航态（注入 `EXTRA_STATE=8`，日志确认 `navigating=true`）→ **306 / 0**
- 导航卡不消失：注入 8 + 路线分片后，**只发状态 4 心跳 20 秒**，卡片仍在
  （`shots/m308/fix_check.png`；修改前 12 秒即消失）
- 点地图位回桌面：日志打出 `map slot tap: home restore scheduled` →
  `mResumedActivity` 变高德 → 延时后 `home restored` 且桌面回前台，
  高德悬浮窗贴在原位（`shots/m308/map_returned.png`）
- 定位城市已撤：时间卡底行只剩「12月1日 周二 晴/7°」
- `logcat` 无 `FATAL EXCEPTION` / `ANR in` / `has died`

### 边界（如实记录）

- 状态 4 续命依赖「路线内容仍新鲜」；若某版本高德在导航中**完全停止**发路线分片，
  卡片仍会在 12 秒后收起 —— 这是有意保留的兜底（宁可收掉也不挂一张旧距离的卡）。
- 点地图位回桌面依赖 `bootMapRestoreDelayMs` 的延时（与开机自启同一参数）。
  高德冷启动慢于该延时的话，桌面会先回、地图随后浮出，中间有一瞬空白。
- 地图**已经**以悬浮窗贴在地图位上时，点击会被浮窗自己吃掉（系统层行为，
  不是本应用能拦截的），此时不会重复拉起。
- 视频壁纸手势「卡片上起手」的真车手感仍待验证（上一批遗留）。
"""

README_LINE = (
    "2026-12-01 m308：①导航卡「高德发起导航时不出现、要重启桌面」——实测复现是更准确的一条："
    "**卡片会出来，12 秒后自己消失**，而 `navigating` 一直是 true（00:31:33 active=true 出现 → "
    "00:31:42 nav state=4 → 00:31:46 active=false 消失）。根因：`applyNavState()` 把 3/4（前台/后台）"
    "一律当「与导航无关」丢进 else，不续 `sNavStateAt`；而 `activeBy()` 对「收到过 10019」只认状态新鲜度。"
    "高德前台发 3、切后台开始导航后改发 4 —— 用户点完导航就切走，收到的全是 4，卡片必死。"
    "不能直接把 4 当心跳（m239 修过：巡航态也 1Hz 发 4，会永久挂卡），判据改成三条同时成立："
    "`state==4 && sNavigating && routeContentFresh()`，其中 `routeContentFresh()` 是新加的纯判据"
    "（路线字段在导航结束后不会清空，不能用 `hasRouteContentNow()` 只看有没有值，否则上一次的残影也算新鲜）。"
    "②点地图位自动回桌面——地图位的用途是「显示地图」不是「跳进地图应用」；不新写延时，复用 BootMapLaunch "
    "自启链路那套（拉起→延时→ACTION_MAIN+CATEGORY_HOME 带回→onResume 的 mapSync 贴位，含 m279 的 sLaunching "
    "窗口防「onPause 把刚贴好的浮窗收掉」），新增 `BootMapLaunch.onClickMapLaunch` + `MapLauncher.openWithReturnHome`。"
    "③删除时间卡定位城市——`locationLine` 恒空，绘制层两处「空则不画」分支自然回到只显示日期；城市数据仍留在 Prefs 供取数。"
    "顺带修一处断言陷阱：源码扫描被注释里的 `Prefs.weatherCityName` 误伤，新增 `code()` 剥离注释。"
    "离线 30 套 686 条全绿；自检 306/0；导航卡在只发状态 4 心跳下 20 秒不消失；点地图位日志实证 `map slot tap` → `home restored`；crash 0。"
)

DEV_SECTION = """## 3ej216 · m308 导航卡 12 秒后消失 + 点地图位回桌面 + 删定位城市

| 项 | 之前 | 现在 |
| --- | --- | --- |
| 导航卡（后台/切走场景） | 出现后 **12 秒自己消失** | 保持显示（真在导航时状态 4 也续命） |
| 巡航态 | 不挂卡（m239 修的） | 不变，仍是判据第二条挡住 |
| 点地图位 | 拉到高德前台，桌面让位 | 拉起后延时自动回桌面，地图浮在原位 |
| 时间卡定位城市 | 摘要行/底行显示「北京」 | 不再显示，只留日期 |

### 一、用户说「需要重启桌面才有」，实际是「出来又消失」

用户原话是「高德发起导航时不会拉起导航卡片，需要重启桌面才有导航卡片」。
按字面查了很久都没复现——桌面在前台时注入导航，卡片老老实实出来了。

改成**把高德切到前台、桌面退到后台**再注入，一眼就出来了：卡片出现，然后 12 秒后消失。
日志把整条链路钉死：

```
00:31:33 syncNavCard active=true  navShown=false → 卡片出现
00:31:42 nav state=4 navigating=true         ← 高德切后台，只发 4
00:31:46 syncNavCard active=false navShown=true → 卡片消失
```

**用户看到的「没有卡片」，和我复现出的「卡片消失」是同一件事** —— 用户点完开始导航
就切去导航画面了，12 秒足够他再看回桌面时卡片已经不在。他说「重启桌面才有」，
是因为重启后桌面在前台、高德在前台发送 3**之前**那张卡还在。

**教训：用户描述的现象和代码里的事实之间，差的是一个"操作时序"。**
按字面找「为什么不显示」永远找不到，因为代码没做错什么——它只是把「12 秒没收到新鲜状态」
当成了「导航结束」。

### 二、为什么 else 分支当初是对的，现在必须例外

m239 修过一个真 bug：高德在**未开导航的巡航态**同样 1Hz 发 3/4，旧实现拿它们续命，
桌面就一直挂着导航卡。所以 else 分支的注释写得没错：

```java
// 3 前台 / 4 后台 / 其它：既不改 sNavigating，也不续 sNavStateAt。
```

但「巡航时发 4」和「导航中切后台发 4」**是同一个 4**，区别不在消息，在上下文。
所以判据必须是组合：

```java
} else if (state == 4 && sNavigating && routeContentFresh()) {
    sNavStateAt = SystemClock.elapsedRealtime();
}
```

三条缺一不可，对应三类情形：

| 情形 | state==4 | sNavigating | 路线新鲜 | 结果 |
| --- | --- | --- | --- | --- |
| 真在导航、切后台 | ✓ | ✓ | ✓ | 续命，卡片留着 |
| 巡航态（未开导航） | ✓ | ✗ | — | 不续命 |
| 导航崩了、残影过期 | ✓ | ✓ | ✗ | 不续命，12 秒收起 |

### 三、为什么新写 `routeContentFresh()` 而不是复用现成的

`hasRouteContentNow()` 只看字段有没有值。而 `NavState` 的路线字段在导航结束后
**不会被清空** —— m247 有意如此：清掉的话，「8 到达后几十毫秒还没收到第一条 10001」
那段时间 `hasRouteContent()` 立刻 false，卡片会被自己的第三道闸拦住（用户看到的就是
「点了开始导航，卡片反而消失了」）。

于是「字段有值」不等于「这是本次导航的值」。必须再叠一层时间判据：

```java
private static boolean routeContentFresh() {
    NavState s = sState;
    long age = SystemClock.elapsedRealtime() - s.at;
    return age >= 0L && age < FRESH_MS && hasRouteContent(s);
}
```

### 四、点地图位自动回桌面：复用而不是新写

`BootMapLaunch` 的开机自启链路已经有完整的一套：拉起 → 延时 → `ACTION_MAIN +
CATEGORY_HOME` 带回 → onResume 里 post 一次 mapSync 贴位。而且它踩过一个坑
（m279）：桌面的 `onPause` 里有一句无条件 `MapFloat.close`，于是「浮窗刚贴上就被收掉」，
实测观感是地图闪一下。解法是 `sLaunching` 窗口。

点击路径需要的恰好是同三件事。所以：

- 新增 `BootMapLaunch.onClickMapLaunch(activity)`（静态）：置 `sLaunching`、
  借 `foreground` 取到**同一个** `restoreHome`、按 `bootMapRestoreDelayMs` 排程
- `MapLauncher.openWithReturnHome(activity)` 包一层
- `MapMenu.openDirect` 改调它

**为什么借 `foreground` 而不是复制一份 restoreHome**：带回桌面只有一处实现，
复制意味着以后改延时或标志顺序要改两处 —— 这正是 AGENTS.md「唯一出口」原则要防的。
没有实例在岗时（极端时序）退到一份等价的本地动作，保证「点了就回得来」。

长按菜单里的「打开 XX」**保持原样**：那是用户明确说「我要去地图应用里」，
不该把他拽回来。

### 五、删定位城市：只动显示层

`locationLine` 恒空串。摘要行两处绘制都有「weatherText 为空则只画日期」的分支，
所以绘制代码一行没动，也不会出现「12月1日 周二 · 」这种被 `join()` 拼出来的尾巴。

城市数据仍在 `Prefs.weatherCityName`（天气取数要用它）。

### 六、一个断言陷阱：注释把断言骗红了

改完城市，离线检查红了一条 `摘要行接入定位城市而非天气串`。这是 m130 的断言，
按新语义反向改写后**仍然红**。

原因：我在注释里为了说明「城市数据仍在 `Prefs.weatherCityName` 里」，
把这个字符串写进了注释。`time.contains("Prefs.weatherCityName")` 就命中了注释。

新增 `code(src)` 剥掉 `/* */` 与 `//` 后再判断。**源码扫描断言最容易踩的就是注释误伤** ——
`contains` 是纯文本匹配，它不知道哪部分是说明、哪部分是代码。

### 验证

| 项 | 结果 |
| --- | --- |
| 编译 | `BUILD SUCCESSFUL`（versionCode 244 / 0.4.0-m308） |
| 离线检查 | **30 套 / 686 条，0 失败** |
| 自检（导航态） | **306 / 0** |
| 导航卡抗过期 | 只发状态 4 心跳 **20 秒**，卡片仍在（改前 12 秒消失） |
| 点地图位 | 日志 `map slot tap` → 高德到前台 → `home restored` → 桌面回前台 |
| 定位城市 | 时间卡底行只剩「12月1日 周二 晴/7°」 |
| crash / ANR | 空 |

### 教训

**用户的现象描述和代码里的事实之间，往往差一个「操作时序」。**

「需要重启桌面才有导航卡」按字面去查「为什么不拉起」，找不到 —— 代码每次都正确拉起了。
真相是「拉起后 12 秒被自己收掉」，而用户的操作恰好让他总是看到后一半。

第二次才复现出来，是因为第一次我让桌面保持前台（那是"不正确"的测试条件）。
**复现用户问题时，操作顺序本身就是问题定义的一部分**，不能随便简化。
"""


def write_crlf(path, text, bom):
    data = text.replace("\r\n", "\n").replace("\n", "\r\n")
    enc = "utf-8-sig" if bom else "utf-8"
    with io.open(path, "w", encoding=enc, newline="") as f:
        f.write(data)


def main():
    p = os.path.join(ROOT, "CHANGELOG.md")
    with io.open(p, "r", encoding="utf-8", newline="") as f:
        old = f.read()
    write_crlf(p, CHANGELOG_ENTRY + old, bom=False)
    print("CHANGELOG ok")

    p = os.path.join(ROOT, "README.md")
    with io.open(p, "r", encoding="utf-8-sig", newline="") as f:
        lines = f.read().replace("\r\n", "\n").split("\n")
    assert lines[0].startswith("# 傲哈桌面"), lines[0][:40]
    lines.insert(1, README_LINE)
    write_crlf(p, "\n".join(lines), bom=True)
    print("README ok, line2 starts:", lines[1][:30])

    p = os.path.join(ROOT, "docs", "DEV-SUMMARY.md")
    with io.open(p, "r", encoding="utf-8-sig", newline="") as f:
        old = f.read().replace("\r\n", "\n")
    write_crlf(p, old.rstrip("\n") + "\n\n" + DEV_SECTION, bom=True)
    print("DEV-SUMMARY ok")


if __name__ == "__main__":
    main()
