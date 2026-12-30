# -*- coding: utf-8 -*-
"""m113 文档：CHANGELOG 头条 / README §4.199 / DEV 3ej62。

规矩照旧：CHANGELOG 无 BOM，README 与 DEV-SUMMARY 带 BOM，全部 CRLF；
只做「原文 + 新增」，不覆盖。幂等：已存在的整段直接跳过。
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


CHANGELOG = '''## 2026-11-16（天气图标改用和风官方字库 · m113 发布）

- 需求：「天气图标放弃绘制，直接下载使用和风天气图标」。
- 删：`ui/WeatherGlyph.java` 整文件（286 行 Canvas 手绘 —— 太阳/月亮/云/雨丝/雪点/闪电/雾线/风线八种形状、一套七色调色板、`kindOf()` 从中文现象猜图形的分类器）、`WeatherWidget` 的 `pIcon` 描边画笔与各排法的 `kind` 参数、`GardenView` 里的 `WeatherGlyph` 引用。
- 加：`assets/weather/<码>.webp` 19 张 —— 和风天气官方 Icons（MIT，`github.com/qwd/Icons`），取 `icons/*.svg` 的 16×16 视框、把 `fill="currentColor"` 换成白色后栅格化成 192×192 无损 WebP，合计 32.7 KB；来源、许可与取用码写进 `assets/weather/LICENSE.txt`。码表：`100 150 101 151 104 309 305 306 307 300 302 304 313 400 401 402 407 501 999`。
- 图标是**单色**字形（官方 SVG 就是 `currentColor`），运行期用 `PorterDuff.SRC_IN` 着主题文字色：一套资源吃昼夜两套配色，也顺手解决了手绘版「浅蓝雨丝压在浅色卡上发糊」的老问题。
- 新增纯函数 `data/WeatherIconCode.java`：WMO 码 → 和风码（0→100/150、1/2→101/151、3→104、45/48→501、51~57→309、61/63/65→305/306/307、66/67→313、71/77→400、73→401、75→402、80~82→300、85/86→407、95→302、96/99→304，其余 999）。夜间档只给晴/多云（和风官方划分），雨雪雾阴不分昼夜；没收录的码落 999，不拿「晴」或「阴」顶替 —— 图与文字对不上比没图更糟。
- 新增 `ui/WeatherIcons.java`：按槽位惰性解码 + 进程内静态缓存（单张 192×192 约 147 KB，实际只解当前那一两张），`onDraw` 零分配（复用 `RectF`、按颜色缓存 `ColorFilter`）；负一屏直接压在壁纸上时多垫一层半透明暗影副本（位图不吃 `shadowLayer`）。
- `WeatherWidget`：改存 WMO `code`，图形只认码不认中文；没有数据时画官方「未知」字形（999）并压到 55% 透明度，与旁边那句「未获取」说同一件事。`iconOnly` 的尺寸口径从「约 1.85r 宽的描边字形」变成「2r 见方的位图」。`GardenWeather.condCode()` 把码透给负一屏。
- 验证：离线 **18 套 517/0**（新增 `weather_icon_code` 26 项：换算表全覆盖、槽位与码表自洽、19 个资源存在 / 非空 / 真是 WebP、目录里没有码表之外的多余文件）；装机自检 **144/0**（+4：换算表、19 个资源解码为 192×192、着色采样比对 `#CC3300`（证明确实着色而非白块）、999 槽位有墨迹）；crash 空。实机 2×2（`shots/m113/m113_evidence.png`）：A m112 手绘实心灰蓝云；B m113 官方「阴」双云字形；C 负一屏整体（图标 + 14° + 阴 · 杭州）；D 自检 144/0。
- 交付 `dist/legacy-home-m113-release.apk` 542818 B / `a6f7745a15924a611e56` / code 105 / `0.4.0-m113`，单 dex + V1/V2；m112 及更早包哈希未变。包体 +37.8 KB = 图标 32.7 KB + 许可 1.4 KB + 代码。

'''

README = '''### 4.199 m113（2026-11-16，天气图标改用和风官方字库）

**需求**：「天气图标放弃绘制，直接下载使用和风天气图标」。上一版（2026-11-12）虽然按和风配色手绘得挺像，但云/雨丝的细节在车机 40dp 以下会糊成一片，且配色是抄来的、不是官方字形。

**换了什么**

| 项 | 之前（m112） | 现在（m113） |
|---|---|---|
| 图形来源 | `ui/WeatherGlyph` 用 Canvas Path 手绘 8 种形状 | 和风官方 `icons/*.svg` → 192×192 无损 WebP，19 张随包 |
| 颜色 | 写死七色（橙黄太阳 / 蓝灰云 / 浅蓝雨 …） | 单色位图 + `PorterDuff.SRC_IN` 着主题文字色（日间深、夜间浅） |
| 选择依据 | `kindOf(String)` 从中文现象猜，信息已被压缩过一轮 | `WeatherIconCode` 直读 WMO 码，毛毛雨/中雨/冻雨/阵雪互不混淆 |
| 无数据 | 画一朵半透明云（怕误导成「晴」） | 画官方「未知」字形 999，55% 透明度 |
| 代码量 | 286 行绘制 + 调用方 `kind` 分发 | `WeatherIconCode`（纯函数）+ `WeatherIcons`（位图）+ 32.7 KB 资源 |

**为什么栅格化而不是引 SVG / 图标字体**

Android 原生不认 SVG，引 `androidsvg` 会破「零依赖 + 单 dex」；走图标字体则要 `drawText`，字形回退、行距基线全是坑（本工程已在中文行距上踩过两次）。位图是唯一「所见即所得且不带运行时依赖」的形态；192px 是按最大用例反推的 —— 时间卡 `iconOnly` 的图标边长 = 卡片短边 ×1.08，车机最大到约 180px。

**取用码（19 个）**

`100 晴 / 150 晴夜 / 101 多云 / 151 多云夜 / 104 阴 / 309 毛毛雨 / 305 小雨 / 306 中雨 / 307 大雨 / 300 阵雨 / 302 雷阵雨 / 304 雷阵雨伴冰雹 / 313 冻雨 / 400 小雪 / 401 中雪 / 402 大雪 / 407 阵雪 / 501 雾 / 999 未知`。夜间档只给晴/多云（和风官方就是这么分的），雨雪雾阴不分昼夜 —— 不发明「夜雨」字形。

**边界**

- `iconOnly` 从「约 1.85r 宽的描边字形」变成「2r 见方的位图」，同一 `r` 视觉上略大一点；时间卡的定位数学（贴右缘、与数字墨迹垂直居中）没有改。
- 位图在首次绘制时惰性解码，单张 192×192 约 147 KB，进程内常驻、不再回收；实际只解当前天气那一两张。
- 负一屏直接压在壁纸上的那一份多垫一层半透明暗影（位图不吃 `shadowLayer`），桌面卡片里不垫。
- 换图标不动数据源：仍是 Open-Meteo（免 key），`Result.code` 就是 WMO 码。

**验证**：离线 **18 套 517/0**（新增 `weather_icon_code` 26 项，含「19 个文件都在且真是 WebP」「目录里没有码表之外的多余文件」这类防打错码/漏打包的断言）；装机自检 **144/0**（+4：换算表、19 个资源解码为 192×192、把图标画进位图后采样比对 `#CC3300` 确认着色生效而不是白块、999 槽位确实有墨迹）；crash 空。实机 2×2（`shots/m113/m113_evidence.png`）：A m112 手绘实心灰蓝云；B m113 官方「阴」双云字形；C 负一屏整体；D 自检 144/0。

**交付**：`dist/legacy-home-m113-release.apk` 542818 B / `a6f7745a15924a611e56` / code 105 / `0.4.0-m113`，单 dex + V1/V2；m112 及更早包哈希未变。

'''

DEV = '''## 3ej62 m113（2026-11-16，天气图标改用和风官方字库）

### 1. 需求

「天气图标放弃绘制，直接下载使用和风天气图标」。m112 之前的版本是照和风配色用 Canvas 手绘（`ui/WeatherGlyph`，286 行），形状对得上但细节经不起放大；这次要求直接上官方图标资源。

### 2. 资源怎么来的

- 源：`github.com/qwd/Icons`（MIT，`LICENSE` 随包进 `assets/weather/LICENSE.txt`）。官方只发 SVG 与图标字体，Android 端没有零依赖的 SVG 解码器，所以栅格化。
- 取 19 个码：`100 150 101 151 104 309 305 306 307 300 302 304 313 400 401 402 407 501 999`；`icons/<码>.svg` 的 `fill="currentColor"` 换成白色，用 `@resvg/resvg-js` 渲成 192×192，再转无损 WebP（PIL，`lossless=True`）。19 张合计 **32752 B**。
- 为什么 192：时间卡 `iconOnly` 的图标边长 = `min(w,h) × 1.08`，车机（1280×720 @1.75）最大约 180px；再大只会占内存（每张 147 KB）。
- 为什么 WebP：同尺寸 PNG 是 103.7 KB，无损 WebP 32.7 KB，解码器 API 18+ 就有，minSdk 23 没负担。
- 生成脚本留在 `tools/icons/fetch_qweather_icons.js`（不进构建，只作溯源）。

### 3. 代码改动

**`data/WeatherIconCode.java`（新增，纯 Java）**：`CODES[19]` 是随包码表（下标即资源槽位）；`codeOf(wmo, night)` 做 WMO → 和风码（晴/多云分昼夜，其余不分）；`slotOf(code)` 反查、`slotOfWmo()` 越界直接落 999 槽；`fileName()` 拼 `assets/weather/<码>.webp`。选 WMO 码而不是中文现象：`describe()` 已把 22 个 WMO 码压成 10 个词，从词反推一定丢档（61/63/65 都是「雨」）。

**`ui/WeatherIcons.java`（新增）**：`Bitmap[] CACHE` 按槽位惰性解码 + 常驻；`draw()` 用复用的 `RectF` + `drawBitmap(bmp, null, dst, paint)`，着色走 `PorterDuffColorFilter(color, SRC_IN)`，仅在颜色变化时重建（主题切换时才发生）；`onWallpaper=true` 时先画一层暗色偏移副本（位图不吃 `shadowLayer`）。

**`widget/WeatherWidget.java`**：删 `pIcon` 描边画笔、`kindOf()` 调用与四个排法方法的 `kind` 参数；新增 `code` 字段，`syncWeather()` 从 `Result.code` 取；`drawCondIcon()` 改签名，有数据按码取槽着 `iconColor`、没数据取 999 槽着 `alpha(iconColor, 0.55f)`。

**`garden/GardenView.java` + `garden/GardenWeather.java`**：负一屏改用同一套 `WeatherIcons`（压在壁纸上，开暗影），`GardenWeather.condCode()` 暴露 WMO 码。

**删除 `ui/WeatherGlyph.java`**：整文件下线，`kindOf`、七色调色板、八种形状、`drawImpl` 的两档渲染一并消失。

### 4. 验证

- 离线 **18 套 517/0**：新套件 `weather_icon_code` 26 项 —— 换算表逐档（含 42/1000/-1 落 999、103 未收录给 -1）、槽位自洽（`slotOf(CODES[i])==i`）、19 个文件存在且前 4 字节 `RIFF` 后 4 字节 `WEBP`、目录里 webp 数量正好 19（防漏打包/多打包）。
- 装机自检 **144/0**（m112 的 140 + 4）：换算表；19 个资源用 `getAssets()` 解码且都是 192×192；把「晴」画进 64×64 位图后采样，不透明像素 133 个、颜色等于 `#CC3300`（±6 容差，抗预乘取整）—— 这条是为了抓「图标是白块」：单看有没有墨迹是抓不到的；999 槽有墨迹。
- 实机：`shots/m113/m113_evidence.png` 2×2 —— A m112 手绘实心灰蓝云、B m113 官方「阴」双云字形（放大 5×）、C 负一屏整体（`14°` + `阴 · 杭州`）、D 自检 144/0。
- 自检期间踩的坑：第一版着色断言要求 RGB 严格相等，边缘抗锯齿像素在预乘/反预乘往返里差 1~2，直接判红；改成按通道容差和 6 后全绿。

### 5. 交付与状态

`dist/legacy-home-m113-release.apk` 542818 B / `a6f7745a15924a611e56`（SHA256 `a6f7745a15924a611e565b169dd58dba38b50afde996c2b1b538c67791df647b`）/ code 105 / `0.4.0-m113`。包体比 m112 增加 37.8 KB（图标 32.7 + 许可 1.4 + 代码）。

取证时为了看清图标动过两个设置，已还原：桌面布局「仪表盘」→ 回「一主2卡」；时间样式「数字大时间」→ 回「表盘时钟」。负一屏（`GardenActivity` 那一页）本来就是能看到天气图标的位置，日常观察用负一屏即可；时间卡 `iconOnly` 的位置在「一主2卡 / 三卡布局」里被 `TimeCardSizing` 判为不可见（`visible=false` 时 alpha 归零），所以那两套布局下看不到图标 —— 这是既有行为，不是本次改出来的。

'''

# ---- CHANGELOG：头条插到最前 ----
p, s, bom = load("CHANGELOG.md")
if "m113 发布" in s:
    print("SKIP CHANGELOG")
else:
    save(p, CHANGELOG + s, bom)
    print("APPLY CHANGELOG")

# ---- README：末尾追加 ----
p, s, bom = load("README.md")
if "### 4.199 m113" in s:
    print("SKIP README")
else:
    if not s.endswith("\n"):
        s += "\n"
    save(p, s + "\n" + README, bom)
    print("APPLY README")

# ---- DEV-SUMMARY：末尾追加 ----
p, s, bom = load("docs/DEV-SUMMARY.md")
if "## 3ej62 m113" in s:
    print("SKIP DEV")
else:
    if not s.endswith("\n"):
        s += "\n"
    save(p, s + DEV, bom)
    print("APPLY DEV")
