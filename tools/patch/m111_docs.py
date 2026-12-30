# -*- coding: utf-8 -*-
"""m111 文档三件套：CHANGELOG 头条、README §4.197、DEV-SUMMARY 3ej60。

红线：只做「原文 + 新增」，绝不覆盖式写入；marker 用实际标题，复跑必须 SKIP。
行尾 CRLF；CHANGELOG 无 BOM，README / DEV-SUMMARY 带 BOM。
"""
import io
import re

P = r"C:/Users/AOMMASTER/Downloads/哈佛h6远峰车机/legacy_home"

CHANGELOG = '''## 2026-11-16（音乐卡关联参与会话挑选 + 粒子开关 · m111 发布）

- 需求：「音乐卡片播放和音乐卡片绑定并没有形成合理关联，粒子特效增加开关」。澄清后确认具体表现是**设置里把音乐卡关联成酷我，桌面卡却仍显示/控制网易云**；开关按用户选择放「设置 → 音乐设置」。
- 根因：`Prefs.musicPackage` 此前**只**用于 `MediaWidget.launchAssociatedMusic`（点卡片打开哪个 App），`MediaBridge` 挑会话时只看「源锁定 `S.pkg` → 正在播放优先 → 枚举序第一个」，关联从未参与。实机取证（MuMu / `0.4.0-m110`）：关联网易云、酷我在后台播《搀扶(重低音版)》，卡片显示的就是酷我（`shots/m111/before_fix_bind_netease.png`）。
- 新增 `data/MediaSourcePolicy.java`（纯 Java，可离线断言）。`boundIndex(bound, pkgs, installed)` 返回「命中下标 / `NO_SESSION` 不回落 / `AUTO` 按未关联处理」；`autoIndex(playing)` 与迁移前 `pick()` 逐行等价 —— **都不播时取枚举序第一个**（不是最后一个，注释已按实际口径写明）。三条判据：关联有会话就只认它（暂停也认，不被别家正在播抢走）；关联装着但当前无会话不回落（卡片显示「未在播放」，点卡片去拉起它）；未关联或关联应用已卸载走自动挑选（卸载不能把卡片钉死在未在播放）。
- `MediaBridge.pollNow` 接入关联优先，每轮建一次小 `String[]` / `boolean[]`（会话数通常 1~3、2s 一次）换取可断言的判据，`onDraw` 零分配红线不受影响；新增 `rebind(Context)`：清 `sLastPoll` 与 `S.pkg` 后立刻重挑，切关联不用等下一次轮询、也清掉旧包的源锁定；新增 `installed()` 用 `PackageManager` 判卸载；删掉旧 `pick()` 不留死代码。日志 `leghome.MediaBridge: pick bound=… hit=… / no-session / auto=…` 供验收。
- 设置页两处都接 `rebind`：`onAssociationResult`（选完应用）与「取消关联」。粒子开关：`Prefs.mediaFxEnabled / setMediaFxEnabled`（键 `media_fx`，默认 `true`）；设置 → 音乐设置首组一行「播放特效（卡内粒子）」；`MusicFxView.apply` 每次乘上开关并新增 `refreshEnabled()`；`MediaCard.applySegments` 按开关决定 `VISIBLE/GONE`，`onWindowVisibilityChanged` 回到桌面补刷一次（改完设置后卡片尺寸没变，`applySegments` 不会重跑）。
- 验证：离线 **17 套 503/0**（新增 `media_source` 35 项，含关联优先、不回落、卸载回自动、自动口径、包名归一与 5 条源码门禁）；装机自检 **138/0**（+7）；crash 空；`aapt dump badging` code 103 / `0.4.0-m111`、仅 `classes.dex`。实机 A/B（`shots/m111/m111_evidence.png` 2×2）：绑定网易云时卡片显示《风和日丽》、后台酷我《搀扶》不再抢卡（修复前同一绑定显示《搀扶》）；切关联到酷我后卡片立刻变《负我不负她》且粒子出现；关掉开关后**同一首歌同一刻**绿色粒子像素 **1147 → 0**。
- 交付 `dist/legacy-home-m111-release.apk` 505406 B / `f4802ddf1758fd04dffd` / code 103 / `0.4.0-m111`，单 dex + V1/V2；m110 及更早包哈希未变。

'''

README = '''### 4.197 m111（2026-11-16，音乐卡关联参与会话挑选 + 粒子开关）

**需求**：「音乐卡片播放和音乐卡片绑定并没有形成合理关联，粒子特效增加开关」。澄清后确认具体表现是 **设置里把音乐卡关联成酷我，桌面卡却仍显示/控制网易云**。

**根因**：`Prefs.musicPackage` 此前只用于 `MediaWidget.launchAssociatedMusic`（点卡片打开哪个 App）；`MediaBridge` 挑会话时只看「源锁定 `S.pkg` → 正在播放优先 → 枚举序第一个」，**关联从未参与**。所以「关联」只影响点开谁，不影响看谁、控谁。

**判据**（`data/MediaSourcePolicy.java`，纯 Java 可离线断言）：

| 函数 | 语义 |
|---|---|
| `boundIndex(bound, pkgs, installed)` | 返回命中下标；`NO_SESSION`（关联装着但无会话，**不回落**）；`AUTO`（未关联或已卸载，按未关联处理） |
| `autoIndex(playing)` | 与迁移前 `pick()` 逐行等价：有正在播的取最后一个，**都不播取枚举序第一个** |
| `normalize(bound)` | 去两侧空白，空串视为未关联 |
| `waitingForBound(r)` | 把 `NO_SESSION` 与自动挑选区分开 |

**三条口径**：

1. 关联有效且该应用有会话 → **只认它**，哪怕它暂停、别家正在播（这是修复的核心：不让「正在播放」抢走显示与控制）；
2. 关联有效但当前无会话 → **不回落**，卡片显示「未在播放」，点卡片去拉起它；
3. 未关联 / 关联应用已卸载 → 走自动挑选，保持桌面原来的行为（卸载不能把卡片钉死在未在播放）。

**接入**：`MediaBridge.pollNow` 每轮建一次小 `String[]` / `boolean[]`（会话数通常 1~3、2s 一次），换取判据可离线断言；`onDraw` 零分配红线不受影响。新增 `rebind(Context)` 清 `sLastPoll` 与 `S.pkg` 后立刻重挑，切关联不必等下一次轮询、也清掉旧包的源锁定；新增 `installed()` 用 `PackageManager` 判卸载；旧 `pick()` 删除。日志 `leghome.MediaBridge: pick bound=… hit=… / no-session / auto=…`。

**开关**：`Prefs.mediaFxEnabled / setMediaFxEnabled`（键 `media_fx`，默认 `true`，老用户升级行为不变）。设置 → 音乐设置首组一行「播放特效（卡内粒子）」。`MusicFxView.apply` 每次都乘上开关（覆盖 attach / 焦点 / 可见性多个入口），新增 `refreshEnabled()`；`MediaCard.applySegments` 按开关决定 `VISIBLE/GONE`，`onWindowVisibilityChanged` 回到桌面补刷一次 —— 改完设置后卡片尺寸没变，`applySegments` 本来不会重跑。

**验证**：离线 **17 套 503/0**（新增 `media_source` 35 项）；装机自检 **138/0**（+7）；crash 空。实机 A/B（`shots/m111/m111_evidence.png`）：A 修复前绑定网易云却显示酷我《搀扶(重低音版)》；B 修复后同一绑定显示网易云《风和日丽》，后台酷我不再抢卡；C 关联切到酷我 + 特效开，《负我不负她》卡内粒子 1147 像素（上 266 / 中 295 / 下 586）；D 同一首歌同一刻、关掉开关，粒子像素 **0**。点卡片播放键作用于关联来源（酷我前台播放不受影响）。

**边界**：真车多会话行为（部分车机播放器后台会话不暴露 `MediaSession`）仍待实车验收；关联应用若自身不上报会话，卡片会一直显示「未在播放」——这是「不回落」的代价，已在设置项说明。

**交付**：`dist/legacy-home-m111-release.apk` 505406 B / `f4802ddf1758fd04dffd` / code 103 / `0.4.0-m111`，单 dex + V1/V2；m110 及更早包哈希未变。

'''

DEV = '''## 3ej60 m111（2026-11-16，音乐卡关联参与会话挑选 + 粒子开关）

### 1. 需求与澄清

用户原话：「音乐卡片播放和 音乐卡片绑定并没有形成合理关联，粒子特效增加开关」。

第一句语义不明，按惯例先取证再澄清。取证得到两个事实：`MusicFxView` 只读全局 `MediaBridge.State.playing`、铺满整卡压在歌名/歌词之上；`Prefs.musicPackage` 只被 `MediaWidget.launchAssociatedMusic` 引用，`MediaBridge` 完全没读它。用 `AskUserQuestion` 问「关联指哪一层」，用户答：**「卡片绑定了酷我音乐，但是默认播放依旧是网易云」**；开关选择 **「设置 → 音乐设置」**。于是本轮只做两件事：让关联真正参与会话挑选，并给粒子加总开关；粒子形态不动。

### 2. 复现（0.4.0-m110）

MuMu 上同时装有 `cn.kuwo.kwmusiccar` 与 `com.netease.cloudmusic.iot`。走真实 UI 把「组件设置 → 组件关联 → 音乐卡片关联」设为网易云，此时酷我在后台播《搀扶(重低音版)》、网易云暂停。回到桌面：**卡片显示的是酷我《搀扶》，封面对应、按键为暂停双条**（`shots/m111/before_fix_bind_netease.png`）。与用户描述完全同构 —— 关联被无视，挑会话只看谁在播。

### 3. 根因

`MediaBridge.pollNow` 的挑选顺序是「`S.pkg` 源锁定 → `pick()`（正在播放优先）→ 枚举序第一个」。`Prefs.musicPackage` 从未出现在这条链上，它只在 `MediaWidget.onClicked` 里决定「点卡片打开哪个 App」。所以「关联」只影响点开谁，不影响看谁、控谁。

### 4. 实现

**`data/MediaSourcePolicy.java`（新增，纯 Java）**

```java
public static int boundIndex(String bound, String[] pkgs, boolean installed) {
    String b = normalize(bound);
    if (b.length() == 0 || !installed) return AUTO;
    if (pkgs != null) {
        for (int i = pkgs.length - 1; i >= 0; i--) if (b.equals(pkgs[i])) return i;
    }
    return NO_SESSION;
}

public static int autoIndex(boolean[] playing) {
    if (playing == null || playing.length == 0) return -1;
    int best = -1;
    for (int i = 0; i < playing.length; i++) if (best == -1 || playing[i]) best = i;
    return best;
}
```

`AUTO = -1`、`NO_SESSION = -2`。写这条时踩了一次自己的注释坑：原 `pick()` 的注释写着「都不播时取枚举序最后一个」，实际是**第一个**（`best` 初值 null，首个会话先占位，之后只被 playing 覆盖）。离线断言把它抓出来了，注释与断言都按实测口径改正。

**`MediaBridge`**：每轮把 `getActiveSessions` 摊平成 `String[] pkgs` + `boolean[] playingAt`（会话数 1~3、2s 一次，可忽略），先问 `boundIndex`；命中就 `best = all.get(boundAt)`，`NO_SESSION` 就让 `best` 保持 null（不回落），`AUTO` 才走原来的「锁定 → `autoIndex`」。新增：

```java
public static void rebind(Context c) {
    sLastPoll = 0L;
    S.pkg = "";              // 清源锁定，否则旧包会被继续顶在前面
    pollNow(c.getApplicationContext());
}
```

`installed()` 用 `PackageManager.getPackageInfo` 判卸载 —— 卸载后走 `AUTO`，否则卡片会永远停在「未在播放」。旧 `pick()` 删除。日志三条分支各打一条，便于实机验收。

**设置页**：`onAssociationResult`（选完）与「取消关联」两处都在 `Prefs.setMusicPackage` 之后 `MediaBridge.rebind(a)`，切关联立即生效。

**粒子开关**：`Prefs.mediaFxEnabled / setMediaFxEnabled`（`media_fx`，默认 `true`）。`MusicFxView.apply` 改成 `boolean want = on && Prefs.mediaFxEnabled(getContext())` —— 覆盖 attach / 焦点 / 可见性多个入口，不会出现「卡片隐藏了但 tick 还在排」；新增 `refreshEnabled()`。`MediaCard.applySegments` 里 `show = Prefs.mediaFxEnabled(c) && segments != 0`，并新增 `onWindowVisibilityChanged` 在回到桌面时 `post(resize)` —— 改完设置卡片尺寸没变，`applySegments` 本来不会重跑。

### 5. 验证

- 离线 **17 套 503/0**（新增 `media_source` 35 项、装机自检 **138/0**）。
- 离线里 5 条源码门禁防回潮：`MediaBridge` 必须含 `MediaSourcePolicy.boundIndex` + `Prefs.musicPackage(app)`、不得再有 `private static MediaController pick(`、必须有 `rebind` 与 `installed`；`MusicFxView` 必须乘开关；`Pages` 必须有两处 `rebind`。
- 实机 A/B（`shots/m111/m111_evidence.png`，卡片裁 `[865,320,410,390]` 2×2）：A 修复前显示《搀扶》+ 粒子 1227；B 修复后同一绑定显示《风和日丽》，粒子 47（顶部残留差分，非粒子）；C 关联切酷我 + 特效开，《负我不负她》1147（上 266 / 中 295 / 下 586）；D **同歌同刻**特效关 **0**。D 是基准，C/D 之差即开关效果。

### 6. 边界与还原

关联应用若自身不上报 `MediaSession`，卡片会一直显示「未在播放」—— 这是「不回落」的代价，设置项说明里已写清。真车多会话行为仍待实车验收。取证后把关联恢复「未关联 · 使用自动选择」、开关恢复开（`media_fx=true`）、前台回 `HomeActivity`、crash 空。

**交付**：`dist/legacy-home-m111-release.apk` 505406 B / `f4802ddf1758fd04dffd` / code 103 / `0.4.0-m111`；完整 SHA256 `f4802ddf1758fd04dffdd9831285c1d917173d7bd30146e69d2e7d9e2ff42aaf`。
'''


def head_add(path, text, marker, where):
    b = io.open(path, "rb").read()
    bom = b"\xef\xbb\xbf" if b[:3] == b"\xef\xbb\xbf" else b""
    body = b[3:] if bom else b
    s = body.decode("utf-8").replace("\r\n", "\n")
    if marker in s:
        print("  SKIP  ", path.split("/")[-1], "(already present)")
        return
    add = text.replace("\n", "\r\n")
    if where == "prepend":
        s2 = add + s
    else:  # append
        s2 = s + ("\r\n" if not s.endswith("\n") else "\n") + add
    io.open(path, "wb").write(bom + s2.replace("\r\n", "\n").replace("\n", "\r\n").encode("utf-8"))
    print("  wrote ", path.split("/")[-1], where, len(add), "chars")


head_add(P + "/CHANGELOG.md", CHANGELOG,
         "## 2026-11-16（音乐卡关联参与会话挑选 + 粒子开关 · m111 发布）", "prepend")
head_add(P + "/README.md", README, "### 4.197 m111", "append")
head_add(P + "/docs/DEV-SUMMARY.md", DEV, "## 3ej60 m111", "append")
