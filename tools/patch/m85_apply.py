# -*- coding: utf-8 -*-
"""m85 导航卡布局重排：箭头放大下移 / 路名居中 / 时间加大。

只改 ClockWidget.drawNavCard 与应用版本号。
Java 源为全 CRLF，读二进制 -> 归一 LF -> 精确替换 -> 还原 CRLF 写回；
build.gradle 是 LF，单独按 LF 处理。禁止 .format（Java 花括号会炸）。
"""
import io
import os
import sys

ROOT = sys.argv[1] if len(sys.argv) > 1 else os.getcwd()
CW = os.path.join(ROOT, 'app', 'src', 'main', 'java', 'cn', 'wayecai',
                  'leghome', 'widget', 'ClockWidget.java')
GRADLE = os.path.join(ROOT, 'app', 'build.gradle')


def read_lf(path):
    with open(path, 'rb') as f:
        b = f.read()
    return b.decode('utf-8').replace('\r\n', '\n'), b[:3] == b'\xef\xbb\xbf'


def write_crlf(path, text, bom):
    data = text.replace('\n', '\r\n').encode('utf-8')
    if bom:
        data = b'\xef\xbb\xbf' + data
    with open(path, 'wb') as f:
        f.write(data)


def rep(text, old, new, tag):
    n = text.count(old)
    if n != 1:
        raise SystemExit('PATCH FAIL [%s]: matched %d times (want 1)' % (tag, n))
    print('ok  %s' % tag)
    return text.replace(old, new, 1)


src, bom = read_lf(CW)
assert not bom, 'ClockWidget.java should not carry BOM'

# ---------------------------------------------------------------- 1) Javadoc
old_doc = """     * 红绿灯读秒优先占据右上角大圈；m84 起读的是 NavCardStore 的
     * 「一次初值 + 本地时钟递减」countdownSeconds()，并在读秒期间 250ms
     * 自刷新，数字会逐秒跳动（对齐格律桌面 v0.34 的 Wb）。无读秒 / 数据
     * 过期时仍回落到中性细环 + 限速数字（m83 口径），不造假值。
     */"""
new_doc = """     * 红绿灯读秒优先占据右上角大圈；m84 起读的是 NavCardStore 的
     * 「一次初值 + 本地时钟递减」countdownSeconds()，并在读秒期间 250ms
     * 自刷新，数字会逐秒跳动（对齐格律桌面 v0.34 的 Wb）。无读秒 / 数据
     * 过期时仍回落到中性细环 + 限速数字（m83 口径），不造假值。
     *
     * m85：转向箭头从上半部左侧移到下半部左侧并放大（board 区高度的
     * 0.93 倍 / 卡宽 0.30 倍取小）；上半部腾空后「距离 + 下一道路名」
     * 两行改为水平居中（无名道路居中），下半部两行文字统一右移到箭头
     * 右侧（非机动车道右移），行 B 当前时间改用更大的 clockSize。红圈
     * 仍钉在 headCy，列基准 colL / colR 与「同一行同基线」口径不变。
     */"""
src = rep(src, old_doc, new_doc, 'javadoc m85')

# ---------------------------------------------------------------- 2) 方法体
start = src.find('    private void drawNavCard(Canvas cv) {')
end = src.find('\n    /** 圈内数字', start)
if start < 0 or end < 0:
    raise SystemExit('PATCH FAIL: cannot locate drawNavCard body')
old_body = src[start:end]

new_body = '''    private void drawNavCard(Canvas cv) {
        Context c = getContext();
        ensureNavPaints(c);
        NavCardStore.NavState s = NavCardStore.state();
        float w = getWidth(), h = getHeight();
        float pad = Ui.dp(c, 14);
        float inner = Ui.dp(c, 12);
        float gap = Ui.dp(c, 8);

        // ---- 几何：上部主视觉区 / 下部信息板 ----
        float headTop = pad * 0.55f;
        float boardTop = h * 0.47f;
        float boardBottom = Math.max(boardTop + Ui.dp(c, 40), h - pad * 0.30f);
        float headH = boardTop - headTop;
        float headCy = headTop + headH * 0.5f;          // ★ 唯一垂直中心线

        // m79：夜间白 / 白天黑；运行期只读一次 isNight，选构造期 Paint，
        // 不写 Paint 状态、不分配对象。
        boolean night = cn.wayecai.leghome.data.NightMode.isNight(getContext());
        Paint arrowMinor = night ? pNavMinorNight : pNavMinorDay;
        Paint arrowFill = night ? pNavArrowFillNight : pNavArrowFillDay;
        Bitmap icon = s.icon;

        // ---- 右：红绿灯读秒圈，圆心钉在 headCy ----
        float ringR = Math.min(Math.min(headH * 0.40f, w * 0.105f),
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
        if (counting || num > 0) {
            if (counting) {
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
            if (num > 0) drawNavNumber(cv, num, ringCx, ringCy, ringR * 1.05f);
        }

        // ---- 上：m85 箭头已下移，距离（大）+ 下一道路名（暗）两行
        // 水平居中于整个卡宽；右侧给红圈留出 ringLeft 之前的余量。
        // 两行各自量宽后单独取中，clamp 到 [pad, ringLeft]，长路名
        // 先 ellipsize 再居中，不会压到红圈。 ----
        float ringLeft = ringCx - ringR - gap;
        float textMaxW = Math.max(1f, ringLeft - pad);
        float bigSize = Math.min(h * 0.145f, w * 0.10f);
        pNavBig.setTextSize(bigSize);
        pNavDim.setTextSize(bigSize * 0.62f);
        pNavBig.getFontMetrics(navBigFm);
        pNavDim.getFontMetrics(navDimFm);
        float lineBig = navBigFm.descent - navBigFm.ascent;
        float lineDim = navDimFm.descent - navDimFm.ascent;
        float blockH = lineBig + gap * 0.5f + lineDim;
        // 行盒含 descent 留白，墨迹视觉中心略低于盒心；上移 0.10 个行盒
        // 后，两行文字才真正与红圈共用 headCy 这条中心线。
        float blockTop = headCy - blockH * 0.60f;
        float headCenter = w * 0.5f;
        String segText = s.segRemain.length() > 0 ? s.segRemain : "导航中";
        String bigLine = Ui.ellipsize(pNavBig, segText, textMaxW);
        String roadLine = Ui.ellipsize(pNavDim, s.nextRoad, textMaxW);
        float bigW = pNavBig.measureText(bigLine);
        float roadLineW = pNavDim.measureText(roadLine);
        float bigX = Math.max(pad, Math.min(headCenter - bigW * 0.5f, ringLeft - bigW));
        float roadX = Math.max(pad,
                Math.min(headCenter - roadLineW * 0.5f, ringLeft - roadLineW));
        cv.drawText(bigLine, bigX, blockTop - navBigFm.ascent, pNavBig);
        cv.drawText(roadLine, roadX,
                blockTop + lineBig + gap * 0.5f - navDimFm.ascent, pNavDim);

        // ---- 下：m85 转向箭头放大并移到下半部左侧 ----
        // NavTurnArrows 的轮廓坐标归一化在 ±0.343 区间，墨迹宽约 0.686×size；
        // 占位按墨迹算（不按 size 全宽），省出的 30% 宽度留给两行文字。
        float boardH = boardBottom - boardTop;
        float arrowBig = Math.min(boardH * 0.93f, w * 0.30f);
        float arrowInk = arrowBig * 0.70f;
        float arrowBigW = arrowInk;
        float arrowBigCy = (boardTop + boardBottom) * 0.5f;
        if (icon != null && !icon.isRecycled()) {
            arrowBigW = Math.max(arrowInk,
                    icon.getWidth() / (float) icon.getHeight() * arrowBig);
            navRect.set(pad, arrowBigCy - arrowBig * 0.5f,
                    pad + arrowBig * icon.getWidth() / (float) icon.getHeight(),
                    arrowBigCy + arrowBig * 0.5f);
            cv.drawBitmap(icon, null, navRect, night ? pNavIconNight : pNavIconDay);
        } else {
            // m82：一整套按高德解包轮廓绘制；无编号落默认「前方直行」。
            NavTurnArrows.draw(cv, s.turnIcon, pad + arrowInk * 0.5f, arrowBigCy,
                    arrowBig, arrowMinor, arrowFill);
        }

        // ---- 下：两行文字（m83 无圆角信息板，直接落在卡面上）。
        // m85：左列 colL 从 pad+inner 右移到箭头右沿 + gap —— 「非机动车道」
        // 与「时间」统一右移，仍共用 colL / colR 两条列基准。 ----
        float colL = pad + arrowBigW + gap;
        float colR = w - pad - inner;
        float rowH = boardH * 0.5f;
        float divY = boardTop + rowH;

        float midSize = Math.min(h * 0.090f, w * 0.058f);
        float lowSize = Math.min(h * 0.095f, w * 0.062f);
        // m85：时间加大（原 lowSize 22.8 -> clockSize 28.7，约 +26%），
        // 仍是行 B 的视觉主信息；eta 同步降一档让出宽度，不被截断。
        float clockSize = Math.min(h * 0.120f, w * 0.078f);
        pNavMid.setTextSize(midSize);
        pNavMid.getFontMetrics(navMidFm);
        // 同一行所有字号共用这一条基线 —— 视觉上就是「整齐」。
        float baseA = (boardTop + divY) * 0.5f
                - (navMidFm.ascent + navMidFm.descent) * 0.5f;

        // 行 A：左「当前道路」、右「全程剩余」；中间余量足够才画红绿灯数。
        // m85：colW 变窄，road / rem 的限宽比例改为 0.66 / 0.36，
        // 保证「非机动车道」「1.5公里」不被截成省略号。
        float colW = colR - colL;
        String rem = Ui.ellipsize(pNavMid, s.routeRemain,
                Math.max(1f, colW * 0.44f));
        float remW = pNavMid.measureText(rem);
        String road = Ui.ellipsize(pNavMid, s.curRoad,
                Math.max(1f, colW * 0.58f));
        float roadW = pNavMid.measureText(road);
        float labelRight = colL + roadW + gap;
        cv.drawText(road, colL, baseA, pNavMid);
        cv.drawText(rem, colR - remW, baseA, pNavMid);

        String lightsText = s.lights > 0 ? "还有" + s.lights + "个" : "";
        if (lightsText.length() > 0) {
            pNavDim.setTextSize(lowSize * 0.80f);
            float lightsW = pNavDim.measureText(lightsText);
            float midL = labelRight + gap, midR = colR - remW - gap;
            if (midR - midL >= lightsW) {
                cv.drawText(lightsText, midR - lightsW, baseA, pNavDim);
            }
        }

        // 行 B：当前时间（m85 加大，左）/ 预计到达（右），同基线、同列基准。
        // eta 的可用宽扣掉加大的 clockW + gap，绝不覆盖时间数字。
        pNavMid.setTextSize(clockSize);
        pNavDim.setTextSize(lowSize * 0.70f);
        pNavMid.getFontMetrics(navMidFm);
        float baseB = (divY + boardBottom) * 0.5f
                - (navMidFm.ascent + navMidFm.descent) * 0.5f;
        String clock = navClockText();
        float clockW = pNavMid.measureText(clock);
        cv.drawText(clock, colL, baseB, pNavMid);
        String eta = s.eta;
        if (eta.length() > 0) {
            float etaMax = Math.max(1f, colR - colL - clockW - gap);
            String etaLine = Ui.ellipsize(pNavDim, eta, etaMax);
            float etaW = pNavDim.measureText(etaLine);
            cv.drawText(etaLine, colR - etaW, baseB, pNavDim);
        }

        // m84：读秒期间自刷新（格律 Wb 用 250ms）。ClockWidget 的 onTick
        // 是分钟级，导航卡模式下不会重绘，本地倒计时再准也看不见。
        // 只在有效读秒时排队，超时后 countdownSeconds() 返回 -1 自动停。
        if (counting) postInvalidateDelayed(250L);
    }
'''
src = rep(src, old_body, new_body, 'drawNavCard body')
write_crlf(CW, src, bom)

# ---------------------------------------------------------------- 3) 版本号
with open(GRADLE, 'rb') as f:
    g = f.read().decode('utf-8')
g = rep(g, '        versionCode 78\n        versionName "0.4.0-m84"',
        '        versionCode 79\n        versionName "0.4.0-m85"', 'gradle version')
with open(GRADLE, 'wb') as f:
    f.write(g.encode('utf-8'))

print('m85 patch applied.')
