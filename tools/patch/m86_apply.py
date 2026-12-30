# -*- coding: utf-8 -*-
"""m86：红绿灯灯态切换 400ms 交叉淡化（Material 3 long2 + decelerate）。
只改 ClockWidget.java 与 app/build.gradle；读二进制、按原行尾写回。
"""
import os
import sys

ROOT = sys.argv[1] if len(sys.argv) > 1 else os.path.dirname(os.path.abspath(__file__))


def rewrite(rel, pairs, crlf):
    p = os.path.join(ROOT, rel)
    raw = open(p, 'rb').read()
    bom = raw[:3] == b'\xef\xbb\xbf'
    body = raw[3:] if bom else raw
    t = body.decode('utf-8').replace('\r\n', '\n')
    for old, new in pairs:
        n = t.count(old)
        if n != 1:
            raise SystemExit('ANCHOR FAIL %s count=%d :: %s' % (rel, n, old[:70].replace('\n', '|')))
        t = t.replace(old, new, 1)
    if crlf:
        t = t.replace('\n', '\r\n')
    out = (b'\xef\xbb\xbf' if bom else b'') + t.encode('utf-8')
    open(p, 'wb').write(out)
    print('OK', rel, len(out), 'bytes')


# ---------------- ClockWidget.java（全 CRLF） ----------------
java_pairs = []

java_pairs.append((
    "import android.graphics.PathMeasure;\n\nimport java.util.Calendar;",
    "import android.graphics.PathMeasure;\nimport android.os.SystemClock;\n\nimport java.util.Calendar;"
))

java_pairs.append((
    '    private static final String[] WEEK = {"周日", "周一", "周二", "周三", "周四", "周五", "周六"};\n',
    '    private static final String[] WEEK = {"周日", "周一", "周二", "周三", "周四", "周五", "周六"};\n'
    '    /** m86：Material 3 --duration-long2 400ms + decelerate(0,0,0.2,1) 近似。 */\n'
    '    private static final long NAV_FADE_MS = 400L;\n'
    '    private static final int NAV_C_RED = 0xFFFF3B30;\n'
    '    private static final int NAV_C_GREEN = 0xFF34C759;\n'
    '    private static final int NAV_C_YELLOW = 0xFFF6C02B;\n'
))

java_pairs.append((
    "    private int navNumValue = Integer.MIN_VALUE;\n"
    "    private String navNumText = \"\";\n"
    "    private int navMinuteKey = -1;\n"
    "    private String navTimeText = \"\";\n",
    "    private int navNumValue = Integer.MIN_VALUE;\n"
    "    private String navNumText = \"\";\n"
    "    private int navMinuteKey = -1;\n"
    "    private String navTimeText = \"\";\n"
    "\n"
    "    // m86：灯态切换交叉淡化。两组 Paint 只借用 disc/glow/ring 的 style，\n"
    "    // 颜色与 alpha 在 400ms 过渡期按状态覆盖；稳态仍走构造期定型 Paint。\n"
    "    private final Paint[] navFadeFrom = new Paint[3];\n"
    "    private final Paint[] navFadeTo = new Paint[3];\n"
    "    private int navFadeFromState = -1;\n"
    "    private int navFadeToState = -1;\n"
    "    private long navFadeAt = 0L;\n"
))

java_pairs.append((
    "        pNavRingSpeedNight = ringPaint(c, Ui.alpha(0xFFFFFFFF, 0.55f));\n"
    "        pNavRingSpeedDay = ringPaint(c, Ui.alpha(0xFF000000, 0.55f));\n"
    "    }\n",
    "        pNavRingSpeedNight = ringPaint(c, Ui.alpha(0xFFFFFFFF, 0.55f));\n"
    "        pNavRingSpeedDay = ringPaint(c, Ui.alpha(0xFF000000, 0.55f));\n"
    "\n"
    "        // m86：两组过渡 Paint 只复用三种 style（盘 FILL / 发光 9dp STROKE /\n"
    "        // 彩环 2.5dp STROKE），颜色与 alpha 运行期覆盖，onDraw 不分配对象。\n"
    "        navFadeFrom[0] = discPaint(c, NAV_C_RED);\n"
    "        navFadeFrom[1] = glowPaint(c, NAV_C_RED);\n"
    "        navFadeFrom[2] = ringPaint(c, NAV_C_RED);\n"
    "        navFadeTo[0] = discPaint(c, NAV_C_RED);\n"
    "        navFadeTo[1] = glowPaint(c, NAV_C_RED);\n"
    "        navFadeTo[2] = ringPaint(c, NAV_C_RED);\n"
    "    }\n"
))

# 在 m76 布局注释之前插入两个新方法
java_pairs.append((
    "    /**\n     * m76：导航卡布局规整化（用户参考图）。\n",
    "    /** m86：状态 × 层 → 颜色。layer 0=盘(0.20) / 1=发光(0.32) / 2=环(1.0)；\n"
    "     *  state 0=无读秒(只中性细环) / 1 红 / 2 黄 / 3 绿。纯 int 计算、零分配。 */\n"
    "    private static int navLayerColor(int state, int layer, boolean night) {\n"
    "        if (state == 0) {\n"
    "            if (layer != 2) return 0;\n"
    "            return Ui.alpha(night ? 0xFFFFFFFF : 0xFF000000, 0.55f);\n"
    "        }\n"
    "        int base = state == 3 ? NAV_C_GREEN : (state == 2 ? NAV_C_YELLOW : NAV_C_RED);\n"
    "        if (layer == 0) return Ui.alpha(base, 0.20f);\n"
    "        if (layer == 1) return Ui.alpha(base, 0.32f);\n"
    "        return base;\n"
    "    }\n"
    "\n"
    "    /** m86：旧态淡出 + 新态淡入。p 已过 decelerate 曲线；数字不在本方法内，\n"
    "     *  语义信息始终即时更新，渐变只作用于颜色层，不制造「还没变」的假状态。 */\n"
    "    private void drawNavLightFade(Canvas cv, float cx, float cy, float r,\n"
    "                                 float p, boolean night) {\n"
    "        int aFrom = Math.round(255f * (1f - p));\n"
    "        int aTo = Math.round(255f * p);\n"
    "        for (int i = 0; i < 3; i++) {\n"
    "            float rr = (i == 1) ? r * 0.88f : r;\n"
    "            int cf = navLayerColor(navFadeFromState, i, night);\n"
    "            if (cf != 0 && aFrom > 0) {\n"
    "                Paint pf = navFadeFrom[i];\n"
    "                pf.setColor(cf);\n"
    "                pf.setAlpha(((cf >>> 24) * aFrom) / 255);\n"
    "                cv.drawCircle(cx, cy, rr, pf);\n"
    "            }\n"
    "            int ct = navLayerColor(navFadeToState, i, night);\n"
    "            if (ct != 0 && aTo > 0) {\n"
    "                Paint pt = navFadeTo[i];\n"
    "                pt.setColor(ct);\n"
    "                pt.setAlpha(((ct >>> 24) * aTo) / 255);\n"
    "                cv.drawCircle(cx, cy, rr, pt);\n"
    "            }\n"
    "        }\n"
    "    }\n"
    "\n"
    "    /**\n     * m76：导航卡布局规整化（用户参考图）。\n"
))

java_pairs.append((
    "     * 仍钉在 headCy，列基准 colL / colR 与「同一行同基线」口径不变。\n"
    "     */\n",
    "     * 仍钉在 headCy，列基准 colL / colR 与「同一行同基线」口径不变。\n"
    "     *\n"
    "     * m86：灯态切换（红/黄/绿/无读秒）走 400ms 交叉淡化：旧态三层\n"
    "     * （盘 / 发光 / 环）淡出、新态三层淡入，避免色相直插出现脏色。\n"
    "     * 数字始终即时更新，渐变只作用于颜色层；稳态与 m85 像素完全一致。\n"
    "     */\n"
))

# 圈绘制段：状态检测 + fading 分支
java_pairs.append((
    "        int light = NavCardStore.lightStatus();\n"
    "        int cd = NavCardStore.countdownSeconds();\n"
    "        boolean counting = light > 0 && cd >= 0;\n"
    "        int limit = s.limitSpeed > 0 ? s.limitSpeed : s.curSpeed;\n"
    "        int num = counting ? cd : limit;\n"
    "        if (counting || num > 0) {\n"
    "            if (counting) {\n",
    "        int light = NavCardStore.lightStatus();\n"
    "        int cd = NavCardStore.countdownSeconds();\n"
    "        boolean counting = light > 0 && cd >= 0;\n"
    "        int limit = s.limitSpeed > 0 ? s.limitSpeed : s.curSpeed;\n"
    "        int num = counting ? cd : limit;\n"
    "\n"
    "        // m86：把「彩色灯态」与「中性限速」统一成 4 种视觉状态。灯态真的\n"
    "        // 变了才启动渐变；同一灯态下读秒逐秒递减不会重复触发。首次绘制\n"
    "        // 不渐变（避免开机闪一下），连续快速切换时从上一次目标态续接。\n"
    "        long now = SystemClock.elapsedRealtime();\n"
    "        int visual = counting ? light : 0;\n"
    "        if (navFadeToState != visual) {\n"
    "            navFadeFromState = (navFadeToState < 0) ? visual : navFadeToState;\n"
    "            navFadeToState = visual;\n"
    "            navFadeAt = (navFadeFromState == navFadeToState) ? 0L : now;\n"
    "        }\n"
    "        long d = navFadeAt > 0L ? now - navFadeAt : Long.MAX_VALUE;\n"
    "        boolean fading = d >= 0L && d < NAV_FADE_MS;\n"
    "        float t = fading ? (float) d / (float) NAV_FADE_MS : 1f;\n"
    "        float u = 1f - t;\n"
    "        float fadeP = 1f - u * u * u;   // decelerate(0,0,0.2,1) 的三次近似\n"
    "\n"
    "        if (counting || num > 0) {\n"
    "            if (fading) {\n"
    "                drawNavLightFade(cv, ringCx, ringCy, ringR, fadeP, night);\n"
    "            } else if (counting) {\n"
))

# 末尾刷新节奏
java_pairs.append((
    "        // m84：读秒期间自刷新（格律 Wb 用 250ms）。ClockWidget 的 onTick\n"
    "        // 是分钟级，导航卡模式下不会重绘，本地倒计时再准也看不见。\n"
    "        // 只在有效读秒时排队，超时后 countdownSeconds() 返回 -1 自动停。\n"
    "        if (counting) postInvalidateDelayed(250L);\n",
    "        // m84：读秒期间自刷新（格律 Wb 用 250ms）。ClockWidget 的 onTick\n"
    "        // 是分钟级，导航卡模式下不会重绘，本地倒计时再准也看不见。\n"
    "        // 只在有效读秒时排队，超时后 countdownSeconds() 返回 -1 自动停。\n"
    "        // m86：400ms 过渡期改成 ~32ms 一帧，结束后自动回到 250ms 读秒节奏；\n"
    "        // 末帧仍会排队一次，保证渐变收尾那一帧重绘成稳态 Paint。\n"
    "        if (fading) postInvalidateDelayed(32L);\n"
    "        else if (counting) postInvalidateDelayed(250L);\n"
))

rewrite('app/src/main/java/cn/wayecai/leghome/widget/ClockWidget.java', java_pairs, True)

# ---------------- app/build.gradle（全 LF） ----------------
rewrite('app/build.gradle', [
    ('        versionCode 79\n        versionName "0.4.0-m85"',
     '        versionCode 80\n        versionName "0.4.0-m86"'),
], False)

print('m86 apply done')
