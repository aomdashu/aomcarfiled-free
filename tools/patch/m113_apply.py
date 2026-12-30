# -*- coding: utf-8 -*-
"""m113：天气图标改为和风官方位图（删 Canvas 手绘）。

幂等：每处替换前先判「目标文本已存在就跳过」，未命中则要求恰好命中一次。
"""
import io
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


def patch(rel, pairs):
    p, s, bom = load(rel)
    for old, new in pairs:
        # 幂等判据只能是「原文还在不在」：new 是 old 的子串时（删一行、new 只是前缀），
        # 用 `new in s` 会把没改过的文件误判成已改（m112 踩过）。
        if old not in s:
            print("SKIP  %s  %s" % (rel, (new or old).splitlines()[0][:44]))
            continue
        n = s.count(old)
        if n != 1:
            raise SystemExit("ABORT %s count=%d %r" % (rel, n, old[:70]))
        s = s.replace(old, new)
        print("APPLY %s  %s" % (rel, (new or old).splitlines()[0][:44]))
    save(p, s, bom)


W = "app/src/main/java/cn/wayecai/leghome/widget/WeatherWidget.java"
G = "app/src/main/java/cn/wayecai/leghome/garden/GardenView.java"
GW = "app/src/main/java/cn/wayecai/leghome/garden/GardenWeather.java"

patch(W, [
    # ---- 导入 ----
    # 锚点带上下邻行：新文本里仍含这两行本身，只用一行的 old 复跑会重复插入
    ("import cn.wayecai.leghome.data.WeatherCache;\n"
     "import cn.wayecai.leghome.data.WeatherRepository;\n",
     "import cn.wayecai.leghome.data.WeatherCache;\n"
     "import cn.wayecai.leghome.data.WeatherIconCode;\n"
     "import cn.wayecai.leghome.data.WeatherRepository;\n"),
    ("import cn.wayecai.leghome.ui.WeatherGlyph;\n",
     "import cn.wayecai.leghome.ui.WeatherIcons;\n"),
    # ---- 类注释 ----
    (" * 图标全部 Canvas 手绘 —— 车机 ROM 缺字形，用字体符号会画成豆腐块。\n",
     " * 天气图标是和风天气官方字形（assets/weather 位图，见 ui/WeatherIcons），\n"
     " * 不再手绘 —— 手绘版在 40dp 以下云/雨丝细节会糊成一片。\n"),
    # ---- 字段 ----
    ("    private final Paint pIcon;   // 天气图标描边画笔（颜色/透明度这里管，形状归 WeatherGlyph）\n",
     ""),
    ("    /** 天气现象图形：桌面各排法与负一屏共用同一套 lucide 形状（2026-11-12 重绘）。 */\n"
     "    private final WeatherGlyph weatherGlyph = new WeatherGlyph();\n",
     "    /** 天气图标：和风官方字形位图，桌面各排法与负一屏共用（见 ui/WeatherIcons）。 */\n"
     "    private final WeatherIcons weatherIcons = new WeatherIcons();\n"),
    ("    private String condText = \"未获取\";\n"
     "    private boolean fetching;\n",
     "    private String condText = \"未获取\";\n"
     "    /** WMO 天气码；-1 = 没数据（图标落到官方的「未知」字形）。 */\n"
     "    private int code = -1;\n"
     "    private boolean fetching;\n"),
    # ---- 构造器里删 pIcon 初始化 ----
    ("        pIcon = Ui.paint(c, 10, Ui.TEXT, 1);\n"
     "        pIcon.setStyle(Paint.Style.STROKE);\n"
     "        pIcon.setStrokeCap(Paint.Cap.ROUND);\n"
     "        pIcon.setStrokeJoin(Paint.Join.ROUND);\n\n",
     ""),
    # ---- 取数带上码 ----
    ("        condText = result == null ? \"未获取\" : result.text;\n"
     "        syncSnapshot(result);\n",
     "        condText = result == null ? \"未获取\" : result.text;\n"
     "        code = result == null ? -1 : result.code;\n"
     "        syncSnapshot(result);\n"),
    # ---- onDraw 不再按文字猜图形种类 ----
    ("        boolean has = temp > -900;\n"
     "        int kind = WeatherGlyph.kindOf(condText);\n",
     "        boolean has = temp > -900;\n"),
    # ---- 各排法的签名去掉 kind ----
    ("            drawPanel(cv, c, has, sub, kind);\n",
     "            drawPanel(cv, c, has, sub);\n"),
    ("            drawMicro(cv, c, has, kind);\n",
     "            drawMicro(cv, c, has);\n"),
    ("            drawStack(cv, c, has, sub, kind);\n",
     "            drawStack(cv, c, has, sub);\n"),
    ("    private void drawPanel(Canvas cv, Context c, boolean has, String sub, int kind) {\n",
     "    private void drawPanel(Canvas cv, Context c, boolean has, String sub) {\n"),
    ("    private void drawMicro(Canvas cv, Context c, boolean has, int kind) {\n",
     "    private void drawMicro(Canvas cv, Context c, boolean has) {\n"),
    ("    private void drawStack(Canvas cv, Context c, boolean has, String sub, int kind) {\n",
     "    private void drawStack(Canvas cv, Context c, boolean has, String sub) {\n"),
    # ---- 五处调用点 ----
    ("            drawCondIcon(cv, w / 2f, h / 2f, rr, kind, has);\n",
     "            drawCondIcon(cv, w / 2f, h / 2f, rr, has);\n"),
    ("            drawCondIcon(cv, x + ir, mid, ir, kind, has);\n",
     "            drawCondIcon(cv, x + ir, mid, ir, has);\n"),
    ("        drawCondIcon(cv, ir + Ui.dpf(c, 1),\n"
     "                labelBase - pLabel.getTextSize() * 0.55f, ir, kind, has);\n",
     "        drawCondIcon(cv, ir + Ui.dpf(c, 1),\n"
     "                labelBase - pLabel.getTextSize() * 0.55f, ir, has);\n"),
    ("            drawCondIcon(cv, icx, icy, ir, kind, has);\n",
     "            drawCondIcon(cv, icx, icy, ir, has);\n"),
    ("        drawCondIcon(cv, x + ir, mid, ir, kind, has);\n",
     "        drawCondIcon(cv, x + ir, mid, ir, has);\n"),
    ("        drawCondIcon(cv, w / 2f, top + ir, ir, kind, has);\n",
     "        drawCondIcon(cv, w / 2f, top + ir, ir, has);\n"),
    # ---- 图标绘制本体 ----
    ("    /**\n"
     "     * 以 (cx, cy) 为几何中心、r 为半径基准画一个小天气图标。\n"
     "     *\n"
     "     * 2026-11-12(晚) 改为和风天气风格（用户「天气图标使用和风天气图标」）：\n"
     "     * 有数据走 WeatherGlyph.drawQWeather 多色档（太阳/月亮按昼夜切换）；\n"
     "     * 没数据统一画一朵淡云占位（单色档，用基色的半透明），不给\"晴\"的误导。\n"
     "     */\n"
     "    private void drawCondIcon(Canvas cv, float cx, float cy, float r, int kind, boolean has) {\n"
     "        if (has) {\n"
     "            weatherGlyph.drawQWeather(cv, cx, cy, r, kind, NightMode.isNight(getContext()));\n"
     "        } else {\n"
     "            pIcon.setColor(Ui.alpha(iconColor, 0.5f));\n"
     "            weatherGlyph.draw(cv, cx, cy, r, WeatherGlyph.CLOUD, pIcon);\n"
     "        }\n"
     "    }\n",
     "    /**\n"
     "     * 以 (cx, cy) 为中心、边长 2r 画一个天气图标（m113 起用和风官方位图）。\n"
     "     *\n"
     "     * 有数据：按 WMO 码取字形（晴/多云在夜间用月亮版 150/151），着主题文字色；\n"
     "     * 没数据：官方「未知」字形（999）压到 55% 透明度 —— 不拿云或晴顶替，\n"
     "     * 图标与旁边那句「未获取」说的是同一件事。\n"
     "     */\n"
     "    private void drawCondIcon(Canvas cv, float cx, float cy, float r, boolean has) {\n"
     "        int slot;\n"
     "        int color;\n"
     "        if (has) {\n"
     "            slot = WeatherIconCode.slotOfWmo(code, NightMode.isNight(getContext()));\n"
     "            color = iconColor;\n"
     "        } else {\n"
     "            slot = WeatherIconCode.slotOf(WeatherIconCode.UNKNOWN);\n"
     "            color = Ui.alpha(iconColor, 0.55f);\n"
     "        }\n"
     "        weatherIcons.draw(cv, getContext(), cx, cy, r, slot, color, false);\n"
     "    }\n"),
])

patch(G, [
    ("import cn.wayecai.leghome.ui.WeatherGlyph;\n",
     "import cn.wayecai.leghome.ui.WeatherIcons;\n"),
    ("    /** 天气现象图形：与桌面 WeatherWidget 共用同一套和风天气风格形状（2026-11-12 重绘）。 */\n"
     "    private final WeatherGlyph weatherGlyph = new WeatherGlyph();\n",
     "    /** 天气图标：与桌面 WeatherWidget 共用同一套和风官方字形（见 ui/WeatherIcons）。 */\n"
     "    private final WeatherIcons weatherIcons = new WeatherIcons();\n"),
    ("            String cond = weather.condText();\n"
     "            int kind = WeatherGlyph.kindOf(cond);\n"
     "            String temp = weather.tempText();\n",
     "            String temp = weather.tempText();\n"),
    ("            weatherGlyph.drawQWeather(cv, right - tempW - Ui.dpf(c, 10) - ir,\n"
     "                    tempBase - pTemp.getTextSize() * 0.30f, ir, kind, NightMode.isNight(c));\n",
     "            weatherIcons.draw(cv, c, right - tempW - Ui.dpf(c, 10) - ir,\n"
     "                    tempBase - pTemp.getTextSize() * 0.30f, ir,\n"
     "                    cn.wayecai.leghome.data.WeatherIconCode.slotOfWmo(\n"
     "                            weather.condCode(), NightMode.isNight(c)),\n"
     "                    pTemp.getColor(), true);\n"),
])

patch(GW, [
    ("    /** WMO 码译好的中文现象：「晴」「小雨」。 */\n"
     "    public String condText() {\n",
     "    /** 当前 WMO 天气码；没拿到返回 -1（图标层据此落官方「未知」字形）。 */\n"
     "    public int condCode() {\n"
     "        WeatherSource.Result result = WeatherRepository.result();\n"
     "        return result != null ? result.code : -1;\n"
     "    }\n"
     "\n"
     "    /** 当前现象文字（WMO 码译好的「晴」「小雨」）。 */\n"
     "    public String condText() {\n"),
])

# 手绘字形整体下线
glyph = os.path.join(ROOT, "app/src/main/java/cn/wayecai/leghome/ui/WeatherGlyph.java")
if os.path.exists(glyph):
    os.remove(glyph)
    print("DELETE ui/WeatherGlyph.java")
else:
    print("SKIP   ui/WeatherGlyph.java（已删除）")
