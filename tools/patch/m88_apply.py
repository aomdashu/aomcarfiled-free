# -*- coding: utf-8 -*-
"""m88：导航卡上段行距 / 左下时间字号 / 读秒盘双层（参考图）。

三条用户指令：
  1. 「16米和无名道路上下需要优化间距」
  2. 「左下角时间需要加大」
  3. 「绿灯参考图1、红灯参考图2」—— 读秒盘改成双层结构
     （外层亮灯色整圆 + 内层同色压暗深芯 + 白色读秒），撤掉 m87 的白描边环。

红线：ClockWidget.java 是 CRLF，这里全程二进制读写、按 \\r\\n 组织。
"""
import io
import sys

P = "app/src/main/java/cn/wayecai/leghome/widget/ClockWidget.java"
raw = io.open(P, "rb").read()
text = raw.decode("utf-8")
assert "\r\n" in text, "ClockWidget 不是 CRLF，停手"

crlf = text.count("\r\n")
bare = text.count("\n") - crlf
assert bare == 0, "存在裸 LF：%d" % bare


def rep(old, new, tag):
    global text
    old = old.replace("\n", "\r\n")
    new = new.replace("\n", "\r\n")
    n = text.count(old)
    if n != 1:
        sys.exit("锚点[%s]命中 %d 次，停手" % (tag, n))
    text = text.replace(old, new)
    print("ok", tag)


# ---- 1. 深芯色常量 ----
rep(
    """    private static final int NAV_C_RED = 0xFFFF3B30;
    private static final int NAV_C_GREEN = 0xFF34C759;
    private static final int NAV_C_YELLOW = 0xFFF6C02B;
""",
    """    private static final int NAV_C_RED = 0xFFFF3B30;
    private static final int NAV_C_GREEN = 0xFF34C759;
    private static final int NAV_C_YELLOW = 0xFFF6C02B;
    /*
     * m88：读秒盘按用户给的绿灯 / 红灯参考图改成双层结构 —— 外层是整块亮
     * 灯色，内层是同色压暗的实心芯（半径 0.74R），白色读秒压在内芯上。
     * 参考图那一圈白边属于卡片描边、不是圆盘自身的环，所以 m87 加的白描边
     * 环撤掉；深芯另给三个常量，避免运行期做颜色运算。
     */
    private static final int NAV_CORE_RED = 0xFF8C1D16;
    private static final int NAV_CORE_GREEN = 0xFF136B31;
    private static final int NAV_CORE_YELLOW = 0xFF8A6410;
    private static final float NAV_CORE_R = 0.74f;
""",
    "常量",
)

# ---- 2. 字段声明：glow/ring 换成 core ----
rep(
    """            pNavRingRed, pNavRingGreen, pNavRingYellow,
            pNavGlowRed, pNavGlowGreen, pNavGlowYellow,
            pNavDiscRed, pNavDiscGreen, pNavDiscYellow,
""",
    """            pNavCoreRed, pNavCoreGreen, pNavCoreYellow,
            pNavDiscRed, pNavDiscGreen, pNavDiscYellow,
""",
    "字段",
)

# ---- 3. 构造：红绿 ----
rep(
    """        pNavRingRed = ringPaint(c, Ui.alpha(0xFFFFFFFF, 0.88f));
        pNavRingGreen = ringPaint(c, Ui.alpha(0xFFFFFFFF, 0.88f));
        pNavGlowRed = glowPaint(c, 0xFFFF3B30);
        pNavGlowGreen = glowPaint(c, 0xFF34C759);
        pNavDiscRed = discPaint(c, 0xFFFF3B30);
        pNavDiscGreen = discPaint(c, 0xFF34C759);
""",
    """        pNavDiscRed = discPaint(c, 0xFFFF3B30);
        pNavDiscGreen = discPaint(c, 0xFF34C759);
        pNavCoreRed = navFill(NAV_CORE_RED);
        pNavCoreGreen = navFill(NAV_CORE_GREEN);
""",
    "构造红绿",
)

# ---- 4. 构造：黄 ----
rep(
    """        pNavRingYellow = ringPaint(c, Ui.alpha(0xFFFFFFFF, 0.88f));
        pNavGlowYellow = glowPaint(c, 0xFFF6C02B);
        pNavDiscYellow = discPaint(c, 0xFFF6C02B);
""",
    """        pNavDiscYellow = discPaint(c, 0xFFF6C02B);
        pNavCoreYellow = navFill(NAV_CORE_YELLOW);
""",
    "构造黄",
)

# ---- 5. 过渡 Paint：layer0/layer1 都是 FILL，layer2 仍是中性环 ----
rep(
    """        navFadeFrom[0] = discPaint(c, NAV_C_RED);
        navFadeFrom[1] = glowPaint(c, NAV_C_RED);
        navFadeFrom[2] = ringPaint(c, NAV_C_RED);
        navFadeTo[0] = discPaint(c, NAV_C_RED);
        navFadeTo[1] = glowPaint(c, NAV_C_RED);
        navFadeTo[2] = ringPaint(c, NAV_C_RED);
""",
    """        navFadeFrom[0] = discPaint(c, NAV_C_RED);
        navFadeFrom[1] = navFill(NAV_C_RED);
        navFadeFrom[2] = ringPaint(c, NAV_C_RED);
        navFadeTo[0] = discPaint(c, NAV_C_RED);
        navFadeTo[1] = navFill(NAV_C_RED);
        navFadeTo[2] = ringPaint(c, NAV_C_RED);
""",
    "过渡Paint",
)

# ---- 6. 删掉不再使用的 glowPaint ----
rep(
    """    private static Paint glowPaint(Context c, int color) {
        Paint p = Ui.paint(c, 1, Ui.alpha(color, 0.32f), 1);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Ui.dpf(c, 9f));
        return p;
    }

""",
    "",
    "删glowPaint",
)

# ---- 7. navLayerColor 改双层 ----
rep(
    """    private static int navLayerColor(int state, int layer, boolean night) {
        if (state == 0) {
            if (layer != 2) return 0;
            return Ui.alpha(night ? 0xFFFFFFFF : 0xFF000000, 0.55f);
        }
        int base = state == 3 ? NAV_C_GREEN : (state == 2 ? NAV_C_YELLOW : NAV_C_RED);
        if (layer == 0) return Ui.alpha(base, 0.94f);
        if (layer == 1) return Ui.alpha(base, 0.32f);
        return Ui.alpha(0xFFFFFFFF, 0.88f);
    }
""",
    """    private static int navLayerColor(int state, int layer, boolean night) {
        if (state == 0) {
            if (layer != 2) return 0;
            return Ui.alpha(night ? 0xFFFFFFFF : 0xFF000000, 0.55f);
        }
        // m88：layer 0 = 外层亮灯色整圆 / layer 1 = 内层压暗深芯 / layer 2 = 无。
        if (layer == 0) return Ui.alpha(navBaseColor(state), 0.96f);
        if (layer == 1) return navCoreColor(state);
        return 0;
    }

    /** m88：灯态 → 外层亮色（state 1 红 / 2 黄 / 3 绿）。纯三元、零分配。 */
    private static int navBaseColor(int state) {
        return state == 3 ? NAV_C_GREEN : (state == 2 ? NAV_C_YELLOW : NAV_C_RED);
    }

    /** m88：灯态 → 内层深芯色。 */
    private static int navCoreColor(int state) {
        return state == 3 ? NAV_CORE_GREEN : (state == 2 ? NAV_CORE_YELLOW : NAV_CORE_RED);
    }
""",
    "navLayerColor",
)

# ---- 8. 过渡半径 ----
rep(
    """        for (int i = 0; i < 3; i++) {
            float rr = (i == 1) ? r * 0.88f : r;
""",
    """        for (int i = 0; i < 3; i++) {
            float rr = (i == 1) ? r * NAV_CORE_R : r;
""",
    "过渡半径",
)

# ---- 9. 稳态灯态绘制 ----
rep(
    """            } else if (counting) {
                boolean green = light == 3;
                boolean yellow = light == 2;
                // 只有真拿到灯态 + 有效读秒才画彩色圆盘、发光与彩环。
                cv.drawCircle(ringCx, ringCy, ringR,
                        green ? pNavDiscGreen : (yellow ? pNavDiscYellow : pNavDiscRed));
                cv.drawCircle(ringCx, ringCy, ringR * 0.88f,
                        green ? pNavGlowGreen : (yellow ? pNavGlowYellow : pNavGlowRed));
                cv.drawCircle(ringCx, ringCy, ringR,
                        green ? pNavRingGreen : (yellow ? pNavRingYellow : pNavRingRed));
            } else {
""",
    """            } else if (counting) {
                boolean green = light == 3;
                boolean yellow = light == 2;
                // 只有真拿到灯态 + 有效读秒才画彩色圆盘。
                // m88：按参考图改双层 —— 外层亮灯色整圆，内层同色压暗深芯，
                // 白色读秒落在深芯上（比压在亮色盘上对比度高得多）。
                cv.drawCircle(ringCx, ringCy, ringR,
                        green ? pNavDiscGreen : (yellow ? pNavDiscYellow : pNavDiscRed));
                cv.drawCircle(ringCx, ringCy, ringR * NAV_CORE_R,
                        green ? pNavCoreGreen : (yellow ? pNavCoreYellow : pNavCoreRed));
            } else {
""",
    "稳态灯态",
)

# ---- 10. 上段行距 ----
rep(
    """        float vGap = h * 0.012f;
        float blockTop = headCy - (numInk + vGap + roadInk) * 0.53f;
""",
    """        // m88：用户「16米和无名道路上下需要优化间距」—— 原来 0.012h（≈8.6px）
        // 太贴，路名的 cap 顶几乎顶到数字基线；放到 0.030h（≈21.6px），并让
        // 「数字 + 单位 + 路名」整块在 headH 里真正居中（原来 0.53 是偏心的）。
        float vGap = h * 0.030f;
        float blockTop = headCy - (numInk + vGap + roadInk) * 0.5f;
""",
    "上段行距",
)

# ---- 11. 左下时间字号 ----
rep(
    """        float timeSize = Math.min(footH * 0.44f, w * 0.078f);
""",
    """        // m88：用户「左下角时间需要加大」—— 0.44 的 footH 还不到「16米」的
        // 一半；提到 0.60 并放宽卡宽上限，让时间成为下段的视觉主体。
        float timeSize = Math.min(footH * 0.60f, w * 0.092f);
""",
    "时间字号",
)

# ---- 12. eta 从属字号 ----
rep(
    """        pNavDim.setTextSize(Math.max(Ui.sp(c, 10f), timeSize * 0.76f));
""",
    """        // m88：时间放大后 eta 若等比放大就会挤掉左列，改成固定的从属比例，
        // 保持「时间是主体、预计到达是注解」的层级。
        pNavDim.setTextSize(Math.max(Ui.sp(c, 10f), timeSize * 0.50f));
""",
    "eta字号",
)

# ---- 13. javadoc 追加 m88 ----
rep(
    """     * 「0.20 半透明盘」改成参考图的「0.94 实心色盘 + 白描边」。箭头随之
     * 从上段的左下角回到上段左侧（参考图位置），放大量级保持。
     */
""",
    """     * 「0.20 半透明盘」改成参考图的「0.94 实心色盘 + 白描边」。箭头随之
     * 从上段的左下角回到上段左侧（参考图位置），放大量级保持。
     *
     * m88：用户给了绿灯 / 红灯两张参考图，要求「16米和无名道路上下需要
     * 优化间距」「左下角时间需要加大」。三处：① 上段行距 0.012h → 0.030h
     * 并把整块居中（0.53 → 0.5）；② 下段时间 0.44·footH → 0.60·footH、
     * 卡宽上限 0.078 → 0.092，eta 从 0.76 降到 0.50 保持主次层级；
     * ③ 读秒盘改成参考图的双层：外层亮灯色整圆 + 内层同色压暗深芯
     * （0.74R），白色读秒压在深芯上，m87 的白描边环撤掉（参考图那圈白
     * 边是卡片描边，不是圆盘自己的环）。三层灯态渐变同步改为双层。
     */
""",
    "javadoc",
)

out = text.encode("utf-8")
assert out.count(b"\r\n") == out.count(b"\n"), "写回前出现裸 LF"
io.open(P, "wb").write(out)
print("bytes %d -> %d, CRLF %d" % (len(raw), len(out), out.count(b"\r\n")))
