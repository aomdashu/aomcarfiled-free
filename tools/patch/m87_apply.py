# -*- coding: utf-8 -*-
"""m87：导航卡按参考图重排 + 导航卡/表盘切换过渡 + 结束导航快速收起。

红线：零依赖 / 单 dex / onDraw 不分配 / 不造假值 / 文档编码与行尾。
三个改动：
  A. ClockWidget.drawNavCard 按参考图改成三段式（上：箭头 + 距离 + 路名 + 读秒圈；
     中：当前道路胶囊 + 全程剩余；下：时间 + 预计到达 + 日期），读秒圈改「实心色盘 + 白描边」。
  B. ClockWidget.onDraw 拆成场景机：导航卡 ↔ 表盘 300ms 交叉淡化（退场帧缓存位图）。
  C. NavCardStore 新鲜窗口 12s → 5s（结束导航后卡片 5.25s 内收起）。
"""
import io
import os
import sys

ROOT = sys.argv[1] if len(sys.argv) > 1 else os.getcwd()
CW = os.path.join(ROOT, 'app/src/main/java/cn/wayecai/leghome/widget/ClockWidget.java')
NS = os.path.join(ROOT, 'app/src/main/java/cn/wayecai/leghome/data/NavCardStore.java')
GR = os.path.join(ROOT, 'app/build.gradle')


def read(path):
    b = open(path, 'rb').read()
    crlf = b.count(b'\r\n') > (b.count(b'\n') - b.count(b'\r\n'))
    t = b.decode('utf-8')
    if crlf:
        t = t.replace('\r\n', '\n')
    return t, crlf


def write(path, text, crlf):
    if crlf:
        text = text.replace('\n', '\r\n')
    open(path, 'wb').write(text.encode('utf-8'))


def rep(t, old, new, tag):
    assert t.count(old) == 1, 'anchor not unique: %s count=%d' % (tag, t.count(old))
    return t.replace(old, new, 1)


# ---------------------------------------------------------------- ClockWidget
t, crlf = read(CW)

# 1) 字段：场景切换缓存 + 新画笔
old_fields = """    private int navFadeFromState = -1;
    private int navFadeToState = -1;
    private long navFadeAt = 0L;
"""
new_fields = """    private int navFadeFromState = -1;
    private int navFadeToState = -1;
    private long navFadeAt = 0L;

    /*
     * m87：导航卡 ↔ 表盘 场景切换（用户：「导航卡片和时间表盘切换增加过渡动画」）。
     *
     * 两个场景都是本 View 自绘，切换原来是硬切。切换发生的那一帧把「正要退场
     * 的场景」渲染进一张缓存位图（整次切换只渲染一帧，尺寸不变就复用），随后
     * 300ms 内先画新场景全量、再叠这张位图并逐帧降 alpha —— 视觉上旧卡淡出、
     * 新卡淡入。不用 saveLayer，不产生逐帧离屏缓冲，尺寸变动才重建位图。
     */
    private static final long SCENE_MS = 300L;
    private boolean sceneReady, sceneNav;
    private long sceneAt = 0L;
    private Bitmap sceneBmp;
    private Canvas sceneCanvas;
    private final Paint pSceneGhost = new Paint(Paint.FILTER_BITMAP_FLAG);
    /** 退场帧渲染中：导航空状态机与读秒自刷新这一帧不推进。 */
    private boolean ghostPass;

    /** m87：日期行缓存（导航卡自己的底部日期，不依赖表盘那套字段）。 */
    private int navDayKey = -1;
    private String navDayLine = "";
"""
t = rep(t, old_fields, new_fields, 'fields')

# 2) 导航卡新画笔字段
old_paintfields = """            pNavDiscRed, pNavDiscGreen, pNavDiscYellow,
            pNavRingSpeedNight, pNavRingSpeedDay;
"""
new_paintfields = """            pNavDiscRed, pNavDiscGreen, pNavDiscYellow,
            pNavRingSpeedNight, pNavRingSpeedDay,
            pNavUnit, pNavHair, pNavPillFill, pNavPillStroke, pNavDot;
"""
t = rep(t, old_paintfields, new_paintfields, 'paint fields')

# 3) FontMetrics: 单位行 / 日期行要独立一份
old_fm = """    private final Paint.FontMetrics navNumFm = new Paint.FontMetrics();
"""
new_fm = """    private final Paint.FontMetrics navNumFm = new Paint.FontMetrics();
    private final Paint.FontMetrics navUnitFm = new Paint.FontMetrics();
"""
t = rep(t, old_fm, new_fm, 'fm fields')

# 4) onDraw → 场景机；表盘本体抽成 drawDialScene
old_head = """    @Override
    protected void onDraw(Canvas cv) {
        if (w <= 0 || h <= 0) return;
        // m60：导航进行中（高德车机广播 12s 内 + 设置开关开）替换表盘时钟
        if (NavCardStore.active(getContext())) {
            drawNavCard(cv);
            return;
        }
        Context c = getContext();
"""
new_head = """    @Override
    protected void onDraw(Canvas cv) {
        if (w <= 0 || h <= 0) return;
        // m87：场景切换。首帧只记状态不过渡（避免开机闪一下），之后每次
        // 导航卡/表盘互切都走 300ms 交叉淡化。
        boolean navNow = NavCardStore.active(getContext());
        long now = SystemClock.elapsedRealtime();
        if (!sceneReady) {
            sceneReady = true;
            sceneNav = navNow;
        } else if (navNow != sceneNav) {
            captureScene(sceneNav);
            sceneNav = navNow;
            sceneAt = now;
        }
        float t = sceneAt > 0L ? (now - sceneAt) / (float) SCENE_MS : 1f;
        if (t < 1f && sceneBmp != null) {
            // 新场景全量先落屏，退场位图压在上面按 decelerate 曲线收 alpha。
            drawScene(cv, sceneNav);
            float p = 1f - (1f - t) * (1f - t);
            pSceneGhost.setAlpha((int) (255f * (1f - p)));
            cv.drawBitmap(sceneBmp, 0f, 0f, pSceneGhost);
            postInvalidateDelayed(32L);
            return;
        }
        sceneAt = 0L;
        drawScene(cv, sceneNav);
    }

    private void drawScene(Canvas cv, boolean nav) {
        if (nav) drawNavCard(cv);
        else drawDialScene(cv);
    }

    /** 把「正要退场的场景」渲染进缓存位图（一次切换只做一帧）。 */
    private void captureScene(boolean nav) {
        if (sceneBmp == null || sceneBmp.getWidth() != w || sceneBmp.getHeight() != h) {
            if (sceneBmp != null) sceneBmp.recycle();
            sceneBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            sceneCanvas = new Canvas(sceneBmp);
        } else {
            sceneBmp.eraseColor(0);
        }
        ghostPass = true;
        try {
            drawScene(sceneCanvas, nav);
        } finally {
            ghostPass = false;
        }
    }

    /** 表盘场景（导航未进行时的稳态画面）。m87 从 onDraw 抽出，供退场帧离线重绘。 */
    private void drawDialScene(Canvas cv) {
        if (w <= 0 || h <= 0) return;
        Context c = getContext();
"""
t = rep(t, old_head, new_head, 'onDraw')

# 5) 读秒圈配色：实心色盘 + 白描边（对齐参考图）
old_ring = """        // 红 / 绿两套灯态在构造期定型，运行期只选对象，不改 Paint 颜色。
        pNavRingRed = ringPaint(c, 0xFFFF3B30);
        pNavRingGreen = ringPaint(c, 0xFF34C759);
        pNavGlowRed = glowPaint(c, 0xFFFF3B30);
        pNavGlowGreen = glowPaint(c, 0xFF34C759);
        pNavDiscRed = discPaint(c, 0xFFFF3B30);
        pNavDiscGreen = discPaint(c, 0xFF34C759);
        // m84：黄灯态（格律 0xFFF6C02B）。三色盘 Paint 全部构造期定型，
        // 运行期只按灯态选对象，不改颜色、不分配。
        pNavRingYellow = ringPaint(c, 0xFFF6C02B);
        pNavGlowYellow = glowPaint(c, 0xFFF6C02B);
        pNavDiscYellow = discPaint(c, 0xFFF6C02B);
"""
new_ring = """        // 红 / 绿两套灯态在构造期定型，运行期只选对象，不改 Paint 颜色。
        // m87：环改白色描边（参考图是「实心色盘 + 白圈」），色相由盘与发光给。
        pNavRingRed = ringPaint(c, Ui.alpha(0xFFFFFFFF, 0.88f));
        pNavRingGreen = ringPaint(c, Ui.alpha(0xFFFFFFFF, 0.88f));
        pNavGlowRed = glowPaint(c, 0xFFFF3B30);
        pNavGlowGreen = glowPaint(c, 0xFF34C759);
        pNavDiscRed = discPaint(c, 0xFFFF3B30);
        pNavDiscGreen = discPaint(c, 0xFF34C759);
        // m84：黄灯态（格律 0xFFF6C02B）。三色盘 Paint 全部构造期定型，
        // 运行期只按灯态选对象，不改颜色、不分配。
        pNavRingYellow = ringPaint(c, Ui.alpha(0xFFFFFFFF, 0.88f));
        pNavGlowYellow = glowPaint(c, 0xFFF6C02B);
        pNavDiscYellow = discPaint(c, 0xFFF6C02B);
"""
t = rep(t, old_ring, new_ring, 'ring paints')

# 6) 新增 m87 画笔（胶囊 / 分隔线 / 圆点 / 单位字）
old_fade_init = """        navFadeTo[0] = discPaint(c, NAV_C_RED);
        navFadeTo[1] = glowPaint(c, NAV_C_RED);
        navFadeTo[2] = ringPaint(c, NAV_C_RED);
    }
"""
new_fade_init = """        navFadeTo[0] = discPaint(c, NAV_C_RED);
        navFadeTo[1] = glowPaint(c, NAV_C_RED);
        navFadeTo[2] = ringPaint(c, NAV_C_RED);

        // m87：单位字（「米 / 公里」只占数字一半高）、分隔细线、当前道路胶囊、
        // 胶囊里那颗定位圆点。全部构造期定型，绘制期不改状态。
        pNavUnit = Ui.paint(c, 11, Ui.alpha(0xFFFFFFFF, 0.86f), 2);
        pNavHair = navStroke(Ui.alpha(0xFFFFFFFF, 0.10f), Ui.dpf(c, 1f));
        pNavPillFill = navFill(Ui.alpha(0xFFFFFFFF, 0.05f));
        pNavPillStroke = navStroke(Ui.alpha(0xFFFFFFFF, 0.20f), Ui.dpf(c, 1f));
        pNavDot = navFill(Ui.alpha(0xFFFFFFFF, 0.38f));
    }

    private static Paint navStroke(int color, float widthPx) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(color);
        p.setStrokeWidth(widthPx);
        return p;
    }

    private static Paint navFill(int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        return p;
    }
"""
t = rep(t, old_fade_init, new_fade_init, 'paints init')

# 7) 盘改实心
t = rep(t,
        """    private static Paint discPaint(Context c, int color) {
        Paint p = Ui.paint(c, 1, Ui.alpha(color, 0.20f), 1);""",
        """    private static Paint discPaint(Context c, int color) {
        Paint p = Ui.paint(c, 1, Ui.alpha(color, 0.94f), 1);""",
        'disc alpha')

# 8) 渐变的层颜色与稳态一致（盘 0.94 / 环白）
old_layer = """        int base = state == 3 ? NAV_C_GREEN : (state == 2 ? NAV_C_YELLOW : NAV_C_RED);
        if (layer == 0) return Ui.alpha(base, 0.20f);
        if (layer == 1) return Ui.alpha(base, 0.32f);
        return base;
"""
new_layer = """        int base = state == 3 ? NAV_C_GREEN : (state == 2 ? NAV_C_YELLOW : NAV_C_RED);
        if (layer == 0) return Ui.alpha(base, 0.94f);
        if (layer == 1) return Ui.alpha(base, 0.32f);
        return Ui.alpha(0xFFFFFFFF, 0.88f);
"""
t = rep(t, old_layer, new_layer, 'layer color')

# 9) 导航卡本体：整段重排
start = t.index('    private void drawNavCard(Canvas cv) {')
end = t.index('    /** 圈内数字：秒数/限速只在值变化时拼串，绘制帧零分配。 */')

new_card = '''    private void drawNavCard(Canvas cv) {
        Context c = getContext();
        ensureNavPaints(c);
        NavCardStore.NavState s = NavCardStore.state();
        float w = getWidth(), h = getHeight();
        float pad = Ui.dp(c, 14);
        float gap = Ui.dp(c, 8);

        /*
         * m87：按用户参考图改成三段式（上 / 中 / 下），两条 0.10 alpha 的
         * 分隔细线分带，除此之外不再有任何底框（m83 删掉的整块信息板不复现）：
         *   上段 转向箭头（左、放大） + 距离（大数字 + 小单位） + 下一道路名 + 读秒圈
         *   中段 当前道路胶囊（定位圆点 + 路名） + 全程剩余（右）
         *   下段 当前时间 + 预计到达 · 日期
         */
        float topPad = Math.max(Ui.dpf(c, 7f), h * 0.052f);
        float headBottom = h * 0.500f;
        float midBottom = h * 0.738f;
        float footBottom = h - Math.max(Ui.dpf(c, 5f), h * 0.042f);
        float headH = headBottom - topPad;
        float headCy = (topPad + headBottom) * 0.5f;

        // m79：夜间白 / 白天黑；运行期只读一次 isNight，选构造期 Paint，
        // 不写 Paint 状态、不分配对象。
        boolean night = cn.wayecai.leghome.data.NightMode.isNight(getContext());
        Paint arrowMinor = night ? pNavMinorNight : pNavMinorDay;
        Paint arrowFill = night ? pNavArrowFillNight : pNavArrowFillDay;
        Bitmap icon = s.icon;

        // 分带细线：先画，后面所有内容压在它上面。
        cv.drawLine(pad, headBottom, w - pad, headBottom, pNavHair);
        cv.drawLine(pad, midBottom, w - pad, midBottom, pNavHair);

        // ---- 右：红绿灯读秒圈，圆心钉在上段中心线 ----
        float ringR = Math.min(Math.min(headH * 0.42f, w * 0.105f),
                (w - pad * 2f) * 0.16f);
        float ringCx = w - pad - ringR;
        float ringCy = headCy;
        // m84：灯态 + 本地倒计时（高德给一次初值，本地逐秒递减；
        // 初值 + 5s 内没有新广播就返回 -1，不显示假读秒）。
        int light = NavCardStore.lightStatus();
        int cd = NavCardStore.countdownSeconds();
        boolean counting = light > 0 && cd >= 0;
        int limit = s.limitSpeed > 0 ? s.limitSpeed : s.curSpeed;
        int num = counting ? cd : limit;

        // m86：把「彩色灯态」与「中性限速」统一成 4 种视觉状态。灯态真的
        // 变了才启动渐变；同一灯态下读秒逐秒递减不会重复触发。首次绘制
        // 不渐变（避免开机闪一下），连续快速切换时从上一次目标态续接。
        // m87：退场帧（ghostPass）不推进状态机，否则淡出中的卡片会自己重置基准。
        long now = SystemClock.elapsedRealtime();
        int visual = counting ? light : 0;
        if (!ghostPass && navFadeToState != visual) {
            navFadeFromState = (navFadeToState < 0) ? visual : navFadeToState;
            navFadeToState = visual;
            navFadeAt = (navFadeFromState == navFadeToState) ? 0L : now;
        }
        long d = navFadeAt > 0L ? now - navFadeAt : Long.MAX_VALUE;
        boolean fading = d >= 0L && d < NAV_FADE_MS;
        float t = fading ? (float) d / (float) NAV_FADE_MS : 1f;
        float u = 1f - t;
        float fadeP = 1f - u * u * u;   // decelerate(0,0,0.2,1) 的三次近似

        if (counting || num > 0) {
            if (fading) {
                drawNavLightFade(cv, ringCx, ringCy, ringR, fadeP, night);
            } else if (counting) {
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
                // m83：无读秒 = 限速 / 车速，只留一圈中性细环，不伪装成红绿灯。
                cv.drawCircle(ringCx, ringCy, ringR,
                        night ? pNavRingSpeedNight : pNavRingSpeedDay);
            }
            if (num > 0) drawNavNumber(cv, num, ringCx, ringCy, ringR * 1.10f);
        }

        // ---- 上段：转向箭头（左、放大）+ 距离 + 下一道路名 ----
        // NavTurnArrows 轮廓归一化在 ±0.343，墨迹宽约 0.686×size，占位按墨迹算。
        float ringLeft = ringCx - ringR - gap;
        float arrowSize = Math.min(headH * 0.96f, w * 0.26f);
        float arrowInk = arrowSize * 0.70f;
        float arrowCx = pad + arrowInk * 0.5f;
        if (icon != null && !icon.isRecycled()) {
            float drawH = arrowSize * 0.82f;
            float drawW = icon.getWidth() / (float) icon.getHeight() * drawH;
            if (drawW > arrowInk) drawW = arrowInk;
            navRect.set(arrowCx - drawW * 0.5f, headCy - drawH * 0.5f,
                    arrowCx + drawW * 0.5f, headCy + drawH * 0.5f);
            cv.drawBitmap(icon, null, navRect, night ? pNavIconNight : pNavIconDay);
        } else {
            // m82：一整套按高德解包轮廓绘制；无编号落默认「前方直行」。
            NavTurnArrows.draw(cv, s.turnIcon, arrowCx, headCy, arrowSize,
                    arrowMinor, arrowFill);
        }

        float textLeft = pad + arrowInk + Ui.dpf(c, 9f);
        float textMaxW = Math.max(1f, ringLeft - textLeft);
        float bigSize = Math.min(headH * 0.52f, w * 0.118f);
        float unitSize = bigSize * 0.52f;
        float roadSize = Math.min(headH * 0.25f, w * 0.064f);
        pNavBig.setTextSize(bigSize);
        pNavBig.getFontMetrics(navBigFm);
        pNavUnit.setTextSize(unitSize);
        pNavUnit.getFontMetrics(navUnitFm);
        pNavDim.setTextSize(roadSize);
        pNavDim.getFontMetrics(navDimFm);
        // 「16米 / 1.5公里」拆成数字 + 单位：参考图里单位只占数字一半高。
        String segText = s.segRemain.length() > 0 ? s.segRemain : "导航中";
        int cut = 0;
        while (cut < segText.length()) {
            char ch = segText.charAt(cut);
            if ((ch >= '0' && ch <= '9') || ch == '.' || ch == ' ') cut++;
            else break;
        }
        String numPart = segText, unitPart = "";
        if (cut > 0 && cut < segText.length()) {
            numPart = segText.substring(0, cut);
            unitPart = segText.substring(cut);
        }
        float unitW = unitPart.length() > 0 ? pNavUnit.measureText(unitPart) : 0f;
        float unitGap = unitPart.length() > 0 ? Ui.dpf(c, 1.5f) : 0f;
        float numAvail = Math.max(1f, textMaxW - unitW - unitGap);
        String numText = Ui.ellipsize(pNavBig, numPart, numAvail);
        float numW = pNavBig.measureText(numText);
        float numInk = bigSize * CAP_RATIO;
        float roadInk = roadSize * CAP_RATIO;
        float vGap = h * 0.012f;
        float blockTop = headCy - (numInk + vGap + roadInk) * 0.53f;
        float numBase = blockTop + numInk;
        cv.drawText(numText, textLeft, numBase, pNavBig);
        if (unitPart.length() > 0) {
            // 单位底与数字底同线，只抬一点点（参考图 米 的基线略高于数字底线）。
            cv.drawText(unitPart, textLeft + numW + unitGap,
                    numBase - numInk * 0.05f, pNavUnit);
        }
        String roadLine = Ui.ellipsize(pNavDim, s.nextRoad, textMaxW);
        if (roadLine.length() > 0) {
            float groupW = numW + unitW + unitGap;
            float roadW = pNavDim.measureText(roadLine);
            float roadX = textLeft + (groupW - roadW) * 0.5f;
            roadX = Math.max(pad, Math.min(roadX, ringLeft - roadW));
            cv.drawText(roadLine, roadX, numBase + vGap + roadInk, pNavDim);
        }

        // ---- 中段：当前道路胶囊（左）+ 全程剩余（右）----
        float midTop = headBottom;
        float midH = midBottom - midTop;
        float midCy = (midTop + midBottom) * 0.5f;
        float pillH = Math.min(midH * 0.66f, h * 0.152f);
        float midSize = pillH * 0.50f;
        pNavMid.setTextSize(midSize);
        pNavMid.getFontMetrics(navMidFm);
        float routeSize = Math.min(midH * 0.44f, w * 0.105f);
        pNavBig.setTextSize(routeSize);
        pNavBig.getFontMetrics(navBigFm);
        String rem = Ui.ellipsize(pNavBig, s.routeRemain, Math.max(1f, w * 0.34f));
        float remW = pNavBig.measureText(rem);
        String lightsText = s.lights > 0 ? "还有" + s.lights + "个" : "";
        pNavUnit.setTextSize(Math.max(Ui.sp(c, 9f), midSize * 0.66f));
        pNavUnit.getFontMetrics(navUnitFm);
        float lightsW = lightsText.length() > 0 ? pNavUnit.measureText(lightsText) : 0f;
        float dotR = pillH * 0.19f;
        float padL = pillH * 0.30f;
        float padR = pillH * 0.46f;
        float textPad = Ui.dpf(c, 6f);
        // 胶囊最宽只能吃到「右侧信息之前」，长路名先截断再量宽，绝不压过去。
        float pillMax = w - pad * 2f - remW - gap - (lightsW > 0 ? lightsW + gap : 0f);
        if (pillMax < w * 0.34f) pillMax = w * 0.34f;
        float roadAvail = Math.max(1f, pillMax - padL - dotR * 2f - textPad - padR);
        String road = Ui.ellipsize(pNavMid, s.curRoad, roadAvail);
        float roadW = pNavMid.measureText(road);
        float pillW = padL + dotR * 2f + textPad + roadW + padR;
        float pillTop = midCy - pillH * 0.5f;
        navRect.set(pad, pillTop, pad + pillW, pillTop + pillH);
        float radius = pillH * 0.5f;
        cv.drawRoundRect(navRect, radius, radius, pNavPillFill);
        cv.drawRoundRect(navRect, radius, radius, pNavPillStroke);
        cv.drawCircle(pad + padL + dotR, midCy, dotR, pNavDot);
        cv.drawText(road, pad + padL + dotR * 2f + textPad,
                midCy - (navMidFm.ascent + navMidFm.descent) * 0.5f, pNavMid);
        cv.drawText(rem, w - pad - remW,
                midCy - (navBigFm.ascent + navBigFm.descent) * 0.5f, pNavBig);
        if (lightsW > 0) {
            float lx = w - pad - remW - gap - lightsW;
            if (lx > pad + pillW) {
                cv.drawText(lightsText, lx,
                        midCy - (navUnitFm.ascent + navUnitFm.descent) * 0.5f, pNavUnit);
            }
        }

        // ---- 下段：当前时间（左）+ 预计到达（右）· 日期 ----
        float footH = footBottom - midBottom;
        float timeSize = Math.min(footH * 0.44f, w * 0.078f);
        float lineCy = midBottom + footH * 0.36f;
        pNavBig.setTextSize(timeSize);
        pNavBig.getFontMetrics(navBigFm);
        String clock = navClockText();
        float clockW = pNavBig.measureText(clock);
        cv.drawText(clock, pad, lineCy - (navBigFm.ascent + navBigFm.descent) * 0.5f, pNavBig);
        pNavDim.setTextSize(Math.max(Ui.sp(c, 10f), timeSize * 0.76f));
        pNavDim.getFontMetrics(navDimFm);
        String eta = s.eta;
        if (eta.length() > 0) {
            float etaMax = Math.max(1f, w - pad * 2f - clockW - gap);
            String etaLine = Ui.ellipsize(pNavDim, eta, etaMax);
            float etaW = pNavDim.measureText(etaLine);
            cv.drawText(etaLine, w - pad - etaW,
                    lineCy - (navDimFm.ascent + navDimFm.descent) * 0.5f, pNavDim);
        }
        // 日期行：参考图底部那行小字；只有日期与星期，没有天气数据就不拼天气。
        String day = navDateLine();
        if (day.length() > 0) {
            pNavUnit.setTextSize(Math.max(Ui.sp(c, 9f), timeSize * 0.60f));
            pNavUnit.getFontMetrics(navUnitFm);
            float dayW = pNavUnit.measureText(day);
            float dayX = (w - dayW) * 0.5f;
            dayX = Math.max(pad, Math.min(dayX, w - pad - dayW));
            float dayCy = midBottom + footH * 0.80f;
            cv.drawText(day, dayX,
                    dayCy - (navUnitFm.ascent + navUnitFm.descent) * 0.5f, pNavUnit);
        }

        // m84：读秒期间自刷新（格律 Wb 用 250ms）。ClockWidget 的 onTick
        // 是分钟级，导航卡模式下不会重绘，本地倒计时再准也看不见。
        // 只在有效读秒时排队，超时后 countdownSeconds() 返回 -1 自动停。
        // m86：400ms 过渡期改成 ~32ms 一帧，结束后自动回到 250ms 读秒节奏。
        // m87：退场帧不排队，交给场景机自己的 32ms 节奏。
        if (ghostPass) return;
        if (fading) postInvalidateDelayed(32L);
        else if (counting) postInvalidateDelayed(250L);
    }

    /** m87：导航卡底部日期（「11月14日 周六」），按天缓存，绘制帧零分配。 */
    private String navDateLine() {
        cal.setTimeInMillis(System.currentTimeMillis());
        int key = (cal.get(Calendar.MONTH) + 1) * 100 + cal.get(Calendar.DAY_OF_MONTH);
        if (key != navDayKey) {
            navDayKey = key;
            int wd = cal.get(Calendar.DAY_OF_WEEK) - 1;
            navDayLine = (key / 100) + "月" + (key % 100) + "日 " + WEEK[wd];
        }
        return navDayLine;
    }

'''
t = t[:start] + new_card + t[end:]

# 10) 文档注释补 m87 说明（接在 m86 段之后）
t = rep(t,
        """     * m86：灯态切换（红/黄/绿/无读秒）走 400ms 交叉淡化：旧态三层
     * （盘 / 发光 / 环）淡出、新态三层淡入，避免色相直插出现脏色。
     * 数字始终即时更新，渐变只作用于颜色层；稳态与 m85 像素完全一致。
     */""",
        """     * m86：灯态切换（红/黄/绿/无读秒）走 400ms 交叉淡化：旧态三层
     * （盘 / 发光 / 环）淡出、新态三层淡入，避免色相直插出现脏色。
     * 数字始终即时更新，渐变只作用于颜色层；稳态与 m85 像素完全一致。
     *
     * m87：用户第二次给同一张参考图「参考图片优化导航卡片」—— 卡片改成
     * 参考图的三段式：上段「箭头（左、放大）+ 距离（大数字 + 小单位）+
     * 下一道路名 + 读秒圈」，中段「当前道路胶囊 + 全程剩余」，下段「当前
     * 时间 + 预计到达 · 日期」，带两条 0.10 alpha 的分隔细线。读秒圈从
     * 「0.20 半透明盘」改成参考图的「0.94 实心色盘 + 白描边」。箭头随之
     * 从上段的左下角回到上段左侧（参考图位置），放大量级保持。
     */""",
        'doc comment')

write(CW, t, crlf)

# --------------------------------------------------------------- NavCardStore
n, ncrlf = read(NS)
n = rep(n,
        """    private static final long FRESH_MS = 12000L;""",
        """    /**
     * m87：新鲜窗口 12s → 5s（用户：「结束导航后，时间卡片需要较多时间才
     * 关闭导航卡片」）。高德导航中 10001 分片约 1s 一条，5s 足够容忍抖动；
     * 结束导航后卡片最迟 5.25s（+ 250ms 过期 ping）收起，不再等 12.25s。
     */
    private static final long FRESH_MS = 5000L;""",
        'fresh ms')
write(NS, n, ncrlf)

# ------------------------------------------------------------------ build.gradle
g, gcrlf = read(GR)
g = rep(g, 'versionCode 80', 'versionCode 81', 'code')
g = rep(g, 'versionName "0.4.0-m86"', 'versionName "0.4.0-m87"', 'name')
write(GR, g, gcrlf)

print('m87 patch applied')
print('ClockWidget bytes', os.path.getsize(CW))
print('NavCardStore bytes', os.path.getsize(NS))
