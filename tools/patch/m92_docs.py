# -*- coding: utf-8 -*-
"""m92 文档：CHANGELOG 置顶、README §4.179、DEV-SUMMARY 3ej42。"""
import io

CHANGELOG_HEAD = """## 2026-11-15（应用页图标翻页改双页连续渲染 · m92 发布）

- 需求原话：「应用页图标翻页动画不流畅需要优化」。
- **取证**：`animator_duration_scale=10` + 设备端连拍 20 帧（`shots/m92_seq/`）。f01–f04 旧页向左滑出并淡出 → **f05–f08 整屏只剩壁纸（4 帧空白）** → f09 起新页才出现，而且是从**左侧**淡入（左滑翻下一页却从左边进来）→ f13 稳定。空白段折算真实时长 40~50ms，相当于 2~3 个 60fps 帧完全没有内容。
- **根因**：只有一张 `AppGridView`，翻页被拆成两段串行 —— `PageMotion.exit()` 把当前页滑到屏外并 `alpha→0`，`withEndAction` 里才换数据，再 `enterFrom(dir)` 从 0.18 屏外、`alpha=0` 淡入。两段之间屏上没有任何内容；`enterFrom` 传的方向又与滑出方向相同，于是「滑出去、空一下、再从反方向飘回来」。
- **改法**：把「移动 View」换成「在同一块画布里并排画两页」——
  - `AppGridView` 新增 `pageOffset`（翻页渲染偏移）与 `companion`（邻页数据）。当前页画在 `offset`，邻页画在 `offset ± 整屏`；View 自身 `translationX` 恒为 0，两页都在画布内，不会被父容器裁掉。
  - 拖动时两页一起跟手，右侧不再是空壁纸；松手后偏移量动画到 ±整屏，**终点那一帧邻页正好落在 0 位**，此刻换数据并把偏移清零 —— 新旧两页画面完全重合，没有空白段，也没有反向淡入。
  - 时长走 `PageMotionPolicy.pageSlideDuration(剩余比例)`：满屏 200ms、按比例缩短、60ms 兜底；Decelerate(1.3) 收尾。
  - 到头阻尼改成偏移 6dp 回弹；按下时若上一段还没滑完，直接把动画 `end()` 推到终点再起新手势，避免半屏残留。
- **结构清理**：`AppDrawerActivity` 删掉 `gridMotion`（`PageMotion` 的水平翻页职责整体退役），`pageMotion` 保留 —— 应用页整页的进出场/右滑退出仍走它。新增 `pageCapacity()` / `fillCompanion()` / `animatePageOffset()` / `settlePage()`。
- **绘制**：`onDraw` 抽成 `drawPage(canvas, list, names, companionPage)`。邻页不画按下底、不走滚动栅格缓存（`raster` 只覆盖当前页），图标直接 `draw` —— 翻页只有几百毫秒，不为邻页再造位图（2G 红线）。省略文字在 `onMeasure` 统一预算，`onDraw` 仍零分配。
- **几何**：`itemTop` / `itemCol` 改按两页中较长的那页铺，否则「从满页退回半页」时邻页会取到越界行；`drawPage` 里再加一层 `i < itemTop.size()` 保护，覆盖「数据刚换、measure 还没跑完」的那一帧。
- **自检**：新增「翻页滑行时长（满屏 / 半步 / 静止）」与「翻页偏移可设可读且能归零」，**97 → 99 项**。
- **设备实测**（MuMu，两页：10 + 8 个应用）：慢放连拍 20 帧**无空白帧**，第 2 帧起右侧就有目标页内容；`docs/m92_page_compare.png` 新旧各 6 帧对照。右滑回上一页、有下一页时小幅滑动回弹、第二页到头阻尼、点击图标正常打开应用、首页右滑退出回桌面，均正常。
- **版本**：`app/build.gradle` 85→86 / `0.4.0-m91`→`0.4.0-m92`。
- **回归**：离线 14 套 **397 / 0**（含编译）、装机自检 **99 / 0**、crash 缓冲为空。
- **体积**：release 449033 → **450675 B**（+1642 B：双页绘制路径与偏移动画）。
- **设备还原**：每页行数恢复默认（删 `app_rows` 测试键）、`animator_duration_scale=1`、`layout_preset_l=split`、前台 `HomeActivity`。

"""

README_SEC = """### 4.179 应用页翻页改双页连续渲染（2026-11-15，m92）

需求原话：「应用页图标翻页动画不流畅需要优化」。

先把「不流畅」量化。`animator_duration_scale=10` 慢放 + 设备端连拍 20 帧，结果很直白：

| 帧段 | 画面 |
|---|---|
| f01–f04 | 旧页向左滑出，同时淡出 |
| **f05–f08** | **整屏只剩壁纸，一个图标都没有** |
| f09–f12 | 新页从**左侧**淡入（左滑翻下一页却从左边进来） |
| f13+ | 稳定在新页 |

空白段折算真实时长 40~50ms。根因是只有一张网格视图，翻页被拆成两段串行：`exit()` 把当前页滑到屏外并 `alpha→0`，动画结束回调里才换数据，再 `enterFrom(dir)` 从 0.18 屏外、`alpha=0` 淡入。两段之间屏上没有内容；`enterFrom` 的方向参数又与滑出方向相同，于是像「滑出去、空一下、从反方向飘回来」。

改法不做「更快地淡入淡出」，而是换成连续滑动：让网格在**同一块画布**里并排画两页。

- `AppGridView` 新增 `pageOffset`（偏移）与 `companion`（邻页数据）。当前页画在 `offset`，邻页画在 `offset ± 整屏`；View 自身的 `translationX` 恒为 0，所以两页都在画布范围内，不会被 ScrollView 裁掉。
- 拖动时两页一起跟手；松手后偏移动画到 ±整屏，终点那一帧邻页正好落在 0 位，此时换数据并清零偏移 —— 新旧两页在画面上重合，**没有空白帧，也没有反向淡入**。
- 时长 `pageSlideDuration(剩余比例)`：满屏 200ms、等比缩短、60ms 兜底。与旧口径（滑出 60–120ms + 滑入 120ms）总时长相当，但中途不间断。
- 到头阻尼（没有下一页时）仍只给 6dp 回弹；按下瞬间若上一段还没滑完，直接 `end()` 推到终点，避免半屏残留。

**为什么不为邻页做位图缓存**：翻页只有几百毫秒，`raster` 滚动缓存只覆盖当前页；邻页直接 `draw` 图标，不额外分配位图（2G 红线）。省略文字仍在 `onMeasure` 里统一预算，`onDraw` 保持零分配。

**验证**：`docs/m92_page_compare.png` —— 上排 m91 六帧（中间两帧整屏空白），下排 m92 六帧（每帧都有图标，右侧逐帧进入）。另外逐项回归：右滑回上一页、有下一页时小幅滑动回弹、第二页到头阻尼、点击图标打开应用（打开的是 MuMu 应用分身）、首页右滑退出回桌面。离线 14 套 **397 / 0**、装机自检 **99 / 0**（新增两条翻页断言）、crash 缓冲为空。

**边界**：双页绘制只在翻页期间存在，静止态没有额外绘制开销；选择模式（从桌面改 dock 图标那条链路）容量是整张单页，不会触发翻页；竖屏未单独实机拖拽；仅 MuMu 模拟器验证，真车未测。

**交付**：`dist/legacy-home-m92-release.apk` —— 450675 B，SHA256 前 20 位 `54c6f256094d9127c7ce`，单 dex、V1+V2，versionCode 86 / `0.4.0-m92`；比 m91 大 1642 B。未提交 git（HEAD 仍 `e6f76ce`）。
"""

DEV_SEC = """## 3ej42 m92（2026-11-15，应用页翻页改双页连续渲染）

### 1. 取证：空白段是主因

`animator_duration_scale=10` 把整段翻页拉到约 2 秒，再用设备端连续 `screencap`（raw，119ms/张）拍 20 帧。`shots/m92_seq/` 的结果：

- f01–f04：旧页左移、`alpha` 下滑；
- f05–f08：**整屏只剩壁纸**；
- f09–f13：新页从左侧淡入；
- f14+：稳定。

折算到真实时长，空白约 40~50ms，等于 2~3 帧 60fps 完全没有内容 —— 人眼对这种「整屏闪空」极其敏感，观感就是「卡了一下」。

### 2. 根因：两段串行 + 方向写反

```java
gridMotion.exit(dir < 0 ? -1f : 1f, () -> {   // ① 滑到屏外 + alpha 0
    pageIndex = target;
    applyPage();                               // ② 换数据（此时屏上是空的）
    gridMotion.enterFrom(dir);                 // ③ 从 0.18 屏外、alpha 0 淡入
});
```

`enterFrom(dir)` 的方向与滑出方向相同：左滑 `dir=-1` 时旧页滑向 −W，新页却也从 −0.18W 冒出来，方向正好反了。

只有一个 `grid` 时，② 必须等 ① 结束才能做，否则旧页会突然变成新页内容；所以「空白」不是时长问题，是结构问题。

### 3. 改法：同一画布并排两页

`AppGridView` 增加：

```java
private float pageOffset;                 // 翻页渲染偏移
private List<AppRepository.App> companion; // 邻页数据（只存引用）
```

`onDraw` 画两遍：

```java
cv.save(); cv.translate(pageOffset, 0f);
drawPage(cv, apps, labels, false); cv.restore();
if (companion != null && pageOffset != 0f) {
    cv.save();
    cv.translate(pageOffset + (pageOffset < 0 ? getWidth() : -getWidth()), 0f);
    drawPage(cv, companion, companionLabels, true); cv.restore();
}
```

关键点：**不平移 View**，只平移画布。View 的 `translationX` 保持 0，两页都在 View 的 bounds 内，不会被 `ScrollView` 的 clip 裁掉 —— 如果按老办法移动 View，邻页永远画不出来。

### 4. 收尾：终点即换页点

松手后 `animatePageOffset(target)` 把偏移滑到 `±width`。终点那一帧：当前页在 −W（屏外），邻页在 `pageOffset + W = 0`（正好完整显示）。此时换数据：

```java
pageIndex = target;
applyPage();               // setApps 内部把 pageOffset 清零
grid.setCompanion(null);
```

换完的第一帧：`apps` 是原来的邻页、偏移 0 —— 与上一帧画面逐像素重合，所以看不到切换。这比「双 View + 交叉淡入」省一种结构，也比「单 View 快滑 + 瞬换」稳。

### 5. 几个容易踩的点

- `itemTop/itemCol` 必须按两页里较长的那页铺。从满页（10）退回半页（8）时，邻页比当前页长，几何表不够会 `IndexOutOfBounds`。
- `setApps` 里必须 `pageOffset = 0f`：任何换数据路径都意味着画面已到终点，否则新页会被画到屏外。
- `ValueAnimator.cancel()` 会同步回调 `onAnimationEnd`（历史坑）：`cancelPageSlide()` 先 `removeAllListeners()` 再 `cancel()`，回调里再用 `pageSlide != animation` 二次挡。
- 按下时若上一段还在滑：`end()` 而非 `cancel()`，把它推到终点完成换页，新手势从稳定态起算；否则偏移停在半屏，下一次拖动会跳。
- 邻页不走 `raster`：滚动缓存只覆盖当前页，为邻页再造一块位图会碰 2G 红线，而翻页只有几百毫秒。
- `drawPage` 里保留 `i >= itemTop.size()` 保护：`setApps` 与下一帧 measure 之间，列表可能已经比几何表长。

### 6. 验证

- 慢放连拍 20 帧：**无空白帧**，第 2 帧起右侧就有目标页内容（`shots/m92_seq2_sheet.png`）。
- 新旧对照 `docs/m92_page_compare.png`：上排 m91 中间两帧整屏空白、新页从左侧入；下排 m92 每帧都有内容、新页从右侧入。
- 交互回归：右滑回上一页（第 1 页归位）、有下一页时小幅滑动回弹（仍第 1 页、无残留）、第 2 页再左滑只阻尼 6dp、点击图标打开应用（命中 MuMu 应用分身）、首页右滑退出回上一个应用。
- 自检 97 → 99（时长纯函数三档 + 偏移可设可读）；离线 14 套 397/0；crash 缓冲为空。
"""


def append_with_bom(path, text):
    raw = io.open(path, "rb").read()
    assert raw[:3] == b"\xef\xbb\xbf", path + " 应带 BOM"
    body = raw[3:].decode("utf-8")
    if not body.endswith("\r\n"):
        body += "\r\n"
    merged = body + text.replace("\r\n", "\n").replace("\n", "\r\n")
    io.open(path, "wb").write(b"\xef\xbb\xbf" + merged.encode("utf-8"))


def prepend_no_bom(path, text):
    raw = io.open(path, "rb").read()
    assert raw[:3] != b"\xef\xbb\xbf", path + " 不应带 BOM"
    body = raw.decode("utf-8")
    merged = text.replace("\r\n", "\n").replace("\n", "\r\n") + body
    io.open(path, "wb").write(merged.encode("utf-8"))


prepend_no_bom("CHANGELOG.md", CHANGELOG_HEAD)
append_with_bom("README.md", README_SEC)
append_with_bom("docs/DEV-SUMMARY.md", DEV_SEC)

for p in ["CHANGELOG.md", "README.md", "docs/DEV-SUMMARY.md"]:
    b = io.open(p, "rb").read()
    print(p, "BOM", b[:3] == b"\xef\xbb\xbf",
          "CRLF", b.count(b"\r\n"), "bareLF", b.count(b"\n") - b.count(b"\r\n"))
