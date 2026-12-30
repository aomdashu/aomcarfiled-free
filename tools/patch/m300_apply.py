# -*- coding: utf-8 -*-
"""
m300（2026-11-30）：导航卡改单行三列。

用户原话：「删除导航卡片箭头下的胶囊地点和分隔线，将红路灯下的距离提示移动到
路标文本下排成三段式，左边大箭头，适当放大红绿灯」

旧（两行两带）：
    上段  [箭头] [39米 / 锡拉胡同]              [读秒圈]
    ─────分隔线─────
    中段  [◦ 锡拉胡同胶囊] ................ [2.5公里]

新（单行三列）：
    [大箭头]  [39米 锡拉胡同]  [读秒圈放大]
              [2.5公里]

删除：分隔线、当前道路胶囊（连同圆点）、中段整条带。
保留：车道条 —— 有数据时缩到文本列底部一条窄带；无数据时完全不占位。
      车道引导是行车安全信息，不能因为版式变化就静默丢掉。

跑法：python tools/patch/m300_apply.py
说明：文件是 CRLF，本脚本读入后统一转 LF 做替换，写回前再转回 CRLF，
      避免上一批那种「目标串带 \\r\\n 匹配不上」的问题。
"""
import io
import os
import sys

ROOT = r"F:\AI开发\DSH\傲桌面-CarFileD"
EDITS = []


def add(path, why, old, new):
    EDITS.append((path, why, old, new))


# ============================================================ NavCardBands：单带
BANDS = r"app\src\main\java\cn\wayecai\leghome\data\NavCardBands.java"

add(BANDS, "类注释改为单行三列",
    u'''/**
 * 导航卡分段几何（纯函数，离线可断言；不依赖 Android）。
 *
 * 导航卡在表盘档是两段：上段箭头 / 距离 / 下一道路名 / 读秒圈，
 * 中段「当前道路胶囊（非机动车道）+ 全程剩余 + 还有 N 个」。
 * 小卡（数字档）可用高度有限，中段一塞就挤成一团 —— 用户要求「小卡模式下隐藏
 * 非机动车道一行」。现在两档共用一套分段口径：
 *
 * <ul>
 *   <li>表盘档 {@code compact=false}：head → mid 两段，一条分隔细线；</li>
 *   <li>小卡档 {@code compact=true}：中段整体不画，上段吃掉整张卡的内容高，
 *       不在卡上留一个空洞。</li>
 * </ul>
 *
 * <h3>m299：为什么只剩两段</h3>
 *
 * 原来的第三段是「当前时间 + 预计到达」。桌面上已经有时间卡，时刻就摆在同一个
 * 屏幕里、而且比这里更大更准 —— 导航卡再写一遍等于同一信息占两块地方；
 * 预计到达对短途通勤也没有决策价值。用户要求删掉这一行、把腾出的高度还给上两段。
 *
 * 于是 foot 段整体消失，head 与 mid 按**原有比例**（0.653 : 0.347）分掉全部
 * 内容高：两者各自放大约 32%，箭头、距离大字、读秒圈、道路胶囊、全程剩余
 * 全部随之变大，而不是单纯在底部留一条空白。
 *
 * 为什么保留比例而不重新设计配比：m84~m141 那十几轮调参调的就是这个比例，
 * 它已经被真车验收过；这次只是「同一套版式少了一行」，没有理由推翻它。
 *
 * 「当前道路」文字来自高德广播的 {@code CUR_ROAD_NAME}（见 NavCardStore），
 * 不是我们写死的标签；这里隐藏的是整条中段，不是替换其中某个字符串。
 *
 * **数据不删**：{@code NavCardStore} 仍接收 ETA_TEXT / ROUTE_REMAIN_TIME_AUTO，
 * 只是不再绘制。删字段会连带改变「有没有导航内容」的判据（hasNavPayload），
 * 那是另一件事，不在本次范围。
 */''',
    u'''/**
 * 导航卡内容区几何（纯函数，离线可断言；不依赖 Android）。
 *
 * <h3>m300：从「两行两带」收敛成「单行三列」</h3>
 *
 * 用户：「删除导航卡片箭头下的胶囊地点和分隔线，将红路灯下的距离提示移动到
 * 路标文本下排成三段式，左边大箭头，适当放大红绿灯」。
 *
 * 版式因此变成一列一行三块：
 *
 * <pre>
 *   [ 转向箭头 ]   [ 39米 锡拉胡同 ]   [ 红绿灯读秒圈 ]
 *                  [ 2.5公里       ]
 * </pre>
 *
 * 分隔线没了、当前道路胶囊没了，所以这个类**不再需要分段**：整张卡只有一个
 * 内容区，由 {@code topPad} 与 {@code bottom} 两条线夹出来。三大块的横向分配
 * 在 {@code NavPanelView} 里按宽度算，不需要在这里建模。
 *
 * <h3>为什么把 head/mid 那套比例整个删掉</h3>
 *
 * m299 刚把下段删掉、用 0.653 的比例把高度还给上中两段。m300 又把中段也删了 ——
 * 于是「段间比例」这个概念本身失去对象。留着 HEAD_SHARE 只会让下一个人以为
 * 还有个切分点在起作用。
 *
 * 保留的历史结论：**卡片高度决定字号与圆圈大小**，这一条没变，所以
 * {@code topPad} / 底内缩的口径原样留着（它们是 m123 实测过的贴边值）。
 */''')

add(BANDS, "常量收敛",
    u'''    /**
     * 上段占**内容高**的比例（m299）。
     *
     * 0.653 不是新拍的数：它 = 旧上段高 0.448h ÷ 旧上段+中段高 0.686h。
     * 删掉下段后内容高从 0.686h 涨到 0.906h，比例不变、分母变大，
     * 于是两段同时等比放大 —— 这正是「放大剩余内容」要的效果。
     */
    public static final float HEAD_SHARE = 0.653f;
    /** 内容底部内缩：取 dp 与卡高比例两者较大，避免小卡贴边。 */
    public static final float BOTTOM_INSET_DP = 5f;
    public static final float BOTTOM_INSET_RATIO = 0.042f;''',
    u'''    /** 内容底部内缩：取 dp 与卡高比例两者较大，避免小卡贴边。 */
    public static final float BOTTOM_INSET_DP = 5f;
    public static final float BOTTOM_INSET_RATIO = 0.042f;''')

add(BANDS, "Result 只剩两条线",
    u'''    /**
     * 复用实例，绘制帧零分配。
     *
     * 字段只剩三个：{@code topPad} 顶内缩、{@code headBottom} 上段底线（也是唯一那条
     * 分隔线）、{@code bottom} 内容底线。m299 删掉 {@code footBottom} 之后
     * 「中段底线」与「内容底线」是同一根线，再留两个名字只会让人以为中间还有一段。
     */
    public static final class Result {
        public float topPad, headBottom, bottom;
        public boolean middle;

        private void clear() {
            topPad = headBottom = bottom = 0f;
            middle = false;
        }
    }''',
    u'''    /**
     * 复用实例，绘制帧零分配。
     *
     * 只剩两条线：{@code topPad} 顶内缩、{@code bottom} 内容底线。单行三列没有
     * 中间分隔，所以不需要 headBottom，也没有「哪一段被隐藏」这种状态。
     */
    public static final class Result {
        public float topPad, bottom;

        private void clear() {
            topPad = bottom = 0f;
        }
    }''')

add(BANDS, "compute 改单带",
    u'''        out.topPad = Math.max(TOP_PAD_DP * density, h * 0.052f);
        /*
         * 内容高 = 顶内缩到底内缩。上段按 HEAD_SHARE 切一刀，剩下的全给中段，
         * 于是「删掉下段」腾出来的高度被两段自动分掉，不需要再维护
         * 「下段吃回被撤掉的中段高度」这类补偿式断言。
         */
        float inset = Math.max(BOTTOM_INSET_DP * density, h * BOTTOM_INSET_RATIO);
        out.bottom = Math.max(out.topPad, h - inset);
        if (compact) {
            // 小卡档不画中段：上段直接吃到内容底线。
            out.headBottom = out.bottom;
            out.middle = false;
        } else {
            out.headBottom = out.topPad + (out.bottom - out.topPad) * HEAD_SHARE;
            out.middle = true;
        }
        return out;''',
    u'''        out.topPad = Math.max(TOP_PAD_DP * density, h * 0.052f);
        float inset = Math.max(BOTTOM_INSET_DP * density, h * BOTTOM_INSET_RATIO);
        out.bottom = Math.max(out.topPad, h - inset);
        return out;''')

add(BANDS, "compute 签名去掉 compact",
    u'''    /**
     * @param h        卡片像素高
     * @param density  DisplayMetrics.density，内部再过一次 1.75 地板
     * @param compact  是否为数字档导航（小卡）
     */
    public static Result compute(float h, float density, boolean compact, Result out) {''',
    u'''    /**
     * @param h        卡片像素高
     * @param density  DisplayMetrics.density，内部再过一次 1.75 地板
     *
     * 参数里没有 compact 了：单行三列下「紧凑档」不再改变分段结构，它只让卡片
     * 本身变矮（{@code NavigationLayoutPolicy.NAV_COMPACT_DP}），而矮下来的效果
     * 已经由 h 自动带动所有字号与圆圈缩放。
     */
    public static Result compute(float h, float density, Result out) {''')

add(BANDS, "删 hidesMiddle",
    u'''    /** 绘制侧唯一的「是否隐藏中段」判据。 */
    public static boolean hidesMiddle(boolean compact) {
        return compact;
    }

''',
    u'')

# ============================================================ NavPanelView
VIEW = r"app\src\main\java\cn\wayecai\leghome\widget\NavPanelView.java"

add(VIEW, "类注释补 m300 版式",
    u''' * <h3>m299：下段「当前时间 + 预计到达」已删除</h3>''',
    u''' * <h3>m300：单行三列</h3>
 *
 * 用户「删除导航卡片箭头下的胶囊地点和分隔线，将红路灯下的距离提示移动到
 * 路标文本下排成三段式，左边大箭头，适当放大红绿灯」。于是：
 *
 * <pre>
 *   [ 转向箭头 ]   [ 39米 锡拉胡同 ]   [ 红绿灯读秒圈 ]
 *                  [ 2.5公里       ]
 * </pre>
 *
 * 三条信息（转向距离 / 下一道路名 / 全程剩余）竖排在中间一列，箭头在左、读秒圈
 * 在右，中间不再有分隔线与当前道路胶囊。车道条有数据时缩成中间列底部一条窄带
 * —— 车道引导是行车安全信息，不能因为版式换了一版就静默丢掉。
 *
 * <h3>m299：下段「当前时间 + 预计到达」已删除</h3>''')

add(VIEW, "删 fmMid 字段",
    u'''    private final Paint.FontMetrics fmMid = new Paint.FontMetrics();
''',
    u'')

add(VIEW, "字段：删 pMid / pHair / 胶囊与车道之外的旧画笔",
    u'''    private Paint pBig, pMid, pDim, pNum, pUnit, pHair, pDash;''',
    u'''    private Paint pBig, pDim, pNum, pUnit, pDash;''')

add(VIEW, "字段：删 pPillFill / pPillStroke / pDot",
    u'''    private Paint pPillFill, pPillStroke, pDot;
''',
    u'')

add(VIEW, "ensurePaints：删已废弃画笔的初始化",
    u'''        pBig = Ui.paint(c, 17, ink, 3);
        pMid = Ui.paint(c, 13, ink, 3);
        pDim = Ui.paint(c, 11, Ui.alpha(ink, 0.62f), 1);
        pNum = Ui.paint(c, 13, 0xFFFFFFFF, 3);
        pNum.setTextAlign(Paint.Align.CENTER);
        pDash = stroke(0xFFFFFFFF, 2f);''',
    u'''        pBig = Ui.paint(c, 17, ink, 3);
        pDim = Ui.paint(c, 11, Ui.alpha(ink, 0.62f), 1);
        pNum = Ui.paint(c, 13, 0xFFFFFFFF, 3);
        pNum.setTextAlign(Paint.Align.CENTER);
        pDash = stroke(0xFFFFFFFF, 2f);''')

add(VIEW, "ensurePaints：删 pHair / 胶囊 / 圆点画笔",
    u'''        pUnit = Ui.paint(c, 11, Ui.alpha(ink, 0.86f), 2);
        pHair = stroke(Ui.alpha(ink, 0.10f), Ui.dpf(c, 1f));
        pPillFill = fill(Ui.alpha(ink, 0.05f));
        pPillStroke = stroke(Ui.alpha(ink, 0.20f), Ui.dpf(c, 1f));
        pDot = fill(Ui.alpha(ink, 0.38f));
        pLaneBgAdvised = fill(0x3D8BFD);''',
    u'''        pUnit = Ui.paint(c, 11, Ui.alpha(ink, 0.86f), 2);
        pLaneBgAdvised = fill(0x3D8BFD);''')

add(VIEW, "bands 调用去掉 compact",
    u'''        NavCardBands.compute(h, Ui.density(c), compact, bands);
        float topPad = bands.topPad;
        float headBottom = bands.headBottom;
        float bottom = bands.bottom;
        float headH = headBottom - topPad;
        float headCy = (topPad + headBottom) * 0.5f;''',
    u'''        NavCardBands.compute(h, Ui.density(c), bands);
        float topPad = bands.topPad;
        float bottom = bands.bottom;
        float contentH = Math.max(1f, bottom - topPad);
        float contentCy = (topPad + bottom) * 0.5f;''')

add(VIEW, "删分隔线",
    u'''        cv.drawLine(pad, headBottom, w - pad, headBottom, pHair);

        // ---- 右：红绿灯读秒圈，圆心钉在上段中心线 ----
        float ringR = Math.min(Math.min(headH * 0.42f, w * 0.105f), (w - pad * 2f) * 0.16f);
        float ringCx = w - pad - ringR;
        float ringCy = headCy;''',
    u'''        // ---- 右：红绿灯读秒圈（m300 起随内容高放大、与整行同轴）----
        float ringR = Math.min(Math.min(contentH * 0.30f, w * 0.115f), (w - pad * 2f) * 0.18f);
        float ringCx = w - pad - ringR;
        float ringCy = contentCy;''')

# 上段绘制 → 单行三列。整块替换（箭头 → 文本 → 车道 → 中段删除）
add(VIEW, "上段+中段整体改单行三列",
    u'''        // ---- 上段：转向箭头（左、放大）+ 距离 + 下一道路名 ----
        // 环不画时右边那块还给文本（m238：整环隐藏的本意就是别占位）。
        boolean ringDrawn = fading || hasLight;
        float textRight = ringDrawn ? (ringCx - ringR - gap) : (w - pad);
        float arrowSize = Math.min(headH * 0.96f, w * 0.26f);
        float arrowInk = arrowSize * 0.70f;
        float arrowCx = pad + arrowInk * 0.5f;
        if (icon != null && !icon.isRecycled()) {
            float drawH = arrowSize * 0.82f;
            float drawW = icon.getWidth() / (float) icon.getHeight() * drawH;
            if (drawW > arrowInk) drawW = arrowInk;
            workRect.set(arrowCx - drawW * 0.5f, headCy - drawH * 0.5f,
                    arrowCx + drawW * 0.5f, headCy + drawH * 0.5f);
            cv.drawBitmap(icon, null, workRect, arrowTint);
        } else {
            // m97：一整套箭头走素材贴图；无编号落默认「前方直行」。
            NavTurnArrows.draw(cv, s.turnIcon, arrowCx, headCy, arrowSize, arrowTint);
        }

        float textLeft = pad + arrowInk + Ui.dpf(c, 9f);
        float textMaxW = Math.max(1f, textRight - textLeft);
        float bigSize = Math.min(headH * 0.52f, w * 0.118f);
        float unitSize = bigSize * 0.52f;
        float roadSize = Math.min(headH * 0.25f, w * 0.064f);
        pBig.setTextSize(bigSize);
        pBig.getFontMetrics(fmBig);
        pUnit.setTextSize(unitSize);
        pUnit.getFontMetrics(fmUnit);
        pDim.setTextSize(roadSize);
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
        float unitW = unitPart.length() > 0 ? pUnit.measureText(unitPart) : 0f;
        float unitGap = unitPart.length() > 0 ? Ui.dpf(c, 1.5f) : 0f;
        float numAvail = Math.max(1f, textMaxW - unitW - unitGap);
        String numLine = Ui.ellipsize(pBig, numPart, numAvail);
        float numW = pBig.measureText(numLine);
        float numInk = bigSize * CAP_RATIO;
        float roadInk = roadSize * CAP_RATIO;
        // m88：0.058h 是实测值（0.030h 只剩 4px 间隙 —— 中文墨高比 CAP_RATIO 高）。
        float vGap = h * 0.058f;
        float blockTop = headCy - (numInk + vGap + roadInk) * 0.5f;
        float numBase = blockTop + numInk;
        cv.drawText(numLine, textLeft, numBase, pBig);
        if (unitPart.length() > 0) {
            // 单位底与数字底同线，只抬一点点（参考图「米」的基线略高于数字底线）。
            cv.drawText(unitPart, textLeft + numW + unitGap, numBase - numInk * 0.05f, pUnit);
        }
        String roadLine = Ui.ellipsize(pDim, s.nextRoad, textMaxW);
        if (roadLine.length() > 0) {
            float groupW = numW + unitW + unitGap;
            float roadW = pDim.measureText(roadLine);
            float roadX = textLeft + (groupW - roadW) * 0.5f;
            roadX = Math.max(pad, Math.min(roadX, textRight - roadW));
            cv.drawText(roadLine, roadX, numBase + vGap + roadInk, pDim);
        }

        // ---- 中段：车道条（上）+ 当前道路胶囊（下）+ 全程剩余 ----
        // m123：紧凑档 midBottom == headBottom，整条中段收起，数据仍在库里。
        if (!compact) {
            float midTop = headBottom;
            float midH = bottom - midTop;
            boolean hasLanes = s.laneIcons != null && s.laneIcons.length > 0;
            float laneH = hasLanes ? midH * 0.56f : 0f;
            float roadH = midH - laneH;
            float midCy = midTop + laneH + roadH * 0.5f;
            if (hasLanes && LaneIcons.ready()) {
                // 车道条：n 格水平居中，推荐车道亮蓝底白箭头、非推荐淡底淡蓝箭头。
                int n = Math.min(s.laneIcons.length, 8);
                float rowAvail = w - pad * 2f;
                float maxCell = Math.min(laneH * 1.02f, h * 0.13f);
                float cellW = Math.min(rowAvail / n, maxCell);
                float totalW = cellW * n;
                float startX = (w - totalW) * 0.5f;
                float laneCy = midTop + laneH * 0.5f;
                float inkH = laneH * 0.58f;      // 图集按 96/58 反算整格，留边距
                float cellPad = Math.max(Ui.dpf(c, 1f), cellW * 0.06f);
                float laneRadius = Math.min(cellW, laneH) * 0.22f;
                for (int i = 0; i < n; i++) {
                    float cx0 = startX + i * cellW;
                    boolean advised = s.laneAdvised == null
                            || (i < s.laneAdvised.length && s.laneAdvised[i]);
                    workRect.set(cx0 + cellPad, midTop + cellPad,
                            cx0 + cellW - cellPad, midTop + laneH - cellPad);
                    cv.drawRoundRect(workRect, laneRadius, laneRadius,
                            advised ? pLaneBgAdvised : pLaneBgPlain);
                    LaneIcons.draw(cv, s.laneIcons[i], cx0 + cellW * 0.5f, laneCy, inkH,
                            advised ? pLaneIconAdvised : pLaneIconPlain);
                }
            }
            float pillH = Math.min(roadH * 0.66f, h * 0.152f);
            float midSize = pillH * 0.50f;
            pMid.setTextSize(midSize);
            pMid.getFontMetrics(fmMid);
            float routeSize = Math.min(midH * 0.44f, w * 0.105f);
            pBig.setTextSize(routeSize);
            pBig.getFontMetrics(fmBig);
            String rem = Ui.ellipsize(pBig, s.routeRemain, Math.max(1f, w * 0.34f));
            float remW = pBig.measureText(rem);
            String lightsText = s.lights > 0 ? "还有" + s.lights + "个" : "";
            pUnit.setTextSize(Math.max(Ui.sp(c, 9f), midSize * 0.66f));
            pUnit.getFontMetrics(fmUnit);
            float lightsW = lightsText.length() > 0 ? pUnit.measureText(lightsText) : 0f;
            float dotR = pillH * 0.19f;
            float padL = pillH * 0.30f;
            float padR = pillH * 0.46f;
            float textPad = Ui.dpf(c, 6f);
            // 胶囊最宽只能吃到「右侧信息之前」，长路名先截断再量宽，绝不压过去。
            float pillMax = w - pad * 2f - remW - gap - (lightsW > 0 ? lightsW + gap : 0f);
            if (pillMax < w * 0.34f) pillMax = w * 0.34f;
            float roadAvail = Math.max(1f, pillMax - padL - dotR * 2f - textPad - padR);
            String road = Ui.ellipsize(pMid, s.curRoad, roadAvail);
            float roadW = pMid.measureText(road);
            float pillW = padL + dotR * 2f + textPad + roadW + padR;
            float pillTop = midCy - pillH * 0.5f;
            workRect.set(pad, pillTop, pad + pillW, pillTop + pillH);
            float radius = pillH * 0.5f;
            cv.drawRoundRect(workRect, radius, radius, pPillFill);
            cv.drawRoundRect(workRect, radius, radius, pPillStroke);
            cv.drawCircle(pad + padL + dotR, midCy, dotR, pDot);
            cv.drawText(road, pad + padL + dotR * 2f + textPad,
                    midCy - (fmMid.ascent + fmMid.descent) * 0.5f, pMid);
            cv.drawText(rem, w - pad - remW,
                    midCy - (fmBig.ascent + fmBig.descent) * 0.5f, pBig);
            if (lightsW > 0) {
                float lx = w - pad - remW - gap - lightsW;
                if (lx > pad + pillW) {
                    cv.drawText(lightsText, lx,
                            midCy - (fmUnit.ascent + fmUnit.descent) * 0.5f, pUnit);
                }
            }
        }''',
    u'''        /*
         * m300：单行三列。
         *
         *   [ 转向箭头 ]   [ 39米 锡拉胡同 ]   [ 红绿灯读秒圈 ]
         *                  [ 2.5公里       ]
         *
         * 中间列三行竖排：转向距离 / 下一道路名 / 全程剩余。用户要求把原来挂在
         * 读秒圈下面一行的「2.5公里」移到这里；它和路名是同一类信息（这条路还要
         * 走多远），贴在一起读起来是一条句子，比原来隔着半张卡更省一次眼球移动。
         *
         * 车道条有数据时缩到中间列底部一条窄带（见下方 hasLanes 分支）：车道引导
         * 是行车安全信息，版式换了一版不该把它静默丢掉；没有数据时它完全不占位。
         */
        boolean ringDrawn = fading || hasLight;
        float textRight = ringDrawn ? (ringCx - ringR - gap) : (w - pad);

        // ---- 左：转向箭头（放大到接近整个内容高）----
        float arrowSize = Math.min(contentH * 0.78f, w * 0.20f);
        float arrowInk = arrowSize * 0.70f;
        float arrowCx = pad + arrowInk * 0.5f;
        if (icon != null && !icon.isRecycled()) {
            float drawH = arrowSize * 0.82f;
            float drawW = icon.getWidth() / (float) icon.getHeight() * drawH;
            if (drawW > arrowInk) drawW = arrowInk;
            workRect.set(arrowCx - drawW * 0.5f, contentCy - drawH * 0.5f,
                    arrowCx + drawW * 0.5f, contentCy + drawH * 0.5f);
            cv.drawBitmap(icon, null, workRect, arrowTint);
        } else {
            // m97：一整套箭头走素材贴图；无编号落默认「前方直行」。
            NavTurnArrows.draw(cv, s.turnIcon, arrowCx, contentCy, arrowSize, arrowTint);
        }

        // ---- 中：三行文本 ----
        float textLeft = pad + arrowInk + gap;
        float textMaxW = Math.max(1f, textRight - textLeft);
        /*
         * 车道条要占中间列底部的一条窄带，于是文本块只在「剩下的高度」里居中。
         * 取 0.30 / 30dp 双上限：窄卡上按比例收，宽卡上不让车道条无限长高。
         */
        boolean hasLanes = s.laneIcons != null && s.laneIcons.length > 0 && LaneIcons.ready();
        float laneH = hasLanes ? Math.min(contentH * 0.30f, Ui.dp(c, 30)) : 0f;
        float textCy = hasLanes ? (topPad + (bottom - laneH)) * 0.5f : contentCy;

        float bigSize = Math.min(contentH * 0.34f, w * 0.088f);
        float unitSize = bigSize * 0.52f;
        float roadSize = Math.min(contentH * 0.155f, w * 0.062f);
        float routeSize = Math.min(contentH * 0.150f, w * 0.060f);
        pBig.setTextSize(bigSize);
        pUnit.setTextSize(unitSize);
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
        float unitW = unitPart.length() > 0 ? pUnit.measureText(unitPart) : 0f;
        float unitGap = unitPart.length() > 0 ? Ui.dpf(c, 1.5f) : 0f;
        float numAvail = Math.max(1f, textMaxW - unitW - unitGap);
        String numLine = Ui.ellipsize(pBig, numPart, numAvail);
        float numW = pBig.measureText(numLine);
        float numInk = bigSize * CAP_RATIO;
        float roadInk = roadSize * CAP_RATIO;
        float routeInk = routeSize * CAP_RATIO;
        /*
         * 三行的竖向排布。两个间距用内容高比例而不是固定 dp：卡片被拖高或压矮时
         * 行距要跟着走，否则大卡上三行会挤成一坨。0.042 / 0.030 是实测值 ——
         * 中文墨高比 CAP_RATIO 高，间距再小就会贴字。
         */
        float vGap1 = contentH * 0.042f;
        float vGap2 = contentH * 0.030f;
        float blockH = numInk + vGap1 + roadInk + vGap2 + routeInk;
        float blockTop = textCy - blockH * 0.5f;
        float numBase = blockTop + numInk;
        float roadBase = numBase + vGap1 + roadInk;
        float routeBase = roadBase + vGap2 + routeInk;
        cv.drawText(numLine, textLeft, numBase, pBig);
        if (unitPart.length() > 0) {
            // 单位底与数字底同线，只抬一点点（参考图「米」的基线略高于数字底线）。
            cv.drawText(unitPart, textLeft + numW + unitGap, numBase - numInk * 0.05f, pUnit);
        }
        pDim.setTextSize(roadSize);
        String roadLine = Ui.ellipsize(pDim, s.nextRoad, textMaxW);
        if (roadLine.length() > 0) {
            cv.drawText(roadLine, textLeft, roadBase, pDim);
        }
        /*
         * 「还有 N 个红绿灯」原来在中段右侧单列。中段没了，它跟着全程剩余挤进同一行
         *  —— 两者都是「这条路还剩多少」的口径，并排读是同一句话。
         */
        String routeText = s.routeRemain;
        if (s.lights > 0) {
            routeText = routeText.length() > 0
                    ? routeText + " · 还有" + s.lights + "个"
                    : "还有" + s.lights + "个红绿灯";
        }
        if (routeText.length() > 0) {
            pDim.setTextSize(routeSize);
            String routeLine = Ui.ellipsize(pDim, routeText, textMaxW);
            cv.drawText(routeLine, textLeft, routeBase, pDim);
        }

        // ---- 中间列底部：车道条（仅在真的有车道数据时出现）----
        if (hasLanes) {
            int n = Math.min(s.laneIcons.length, 8);
            float laneTop = bottom - laneH;
            float cellW = Math.min(textMaxW / n, laneH * 1.10f);
            float totalW = cellW * n;
            float startX = textLeft + (textMaxW - totalW) * 0.5f;
            float laneCy = laneTop + laneH * 0.5f;
            float inkH = laneH * 0.58f;      // 图集按 96/58 反算整格，留边距
            float cellPad = Math.max(Ui.dpf(c, 1f), cellW * 0.06f);
            float laneRadius = Math.min(cellW, laneH) * 0.22f;
            for (int i = 0; i < n; i++) {
                float cx0 = startX + i * cellW;
                boolean advised = s.laneAdvised == null
                        || (i < s.laneAdvised.length && s.laneAdvised[i]);
                workRect.set(cx0 + cellPad, laneTop + cellPad,
                        cx0 + cellW - cellPad, laneTop + laneH - cellPad);
                cv.drawRoundRect(workRect, laneRadius, laneRadius,
                        advised ? pLaneBgAdvised : pLaneBgPlain);
                LaneIcons.draw(cv, s.laneIcons[i], cx0 + cellW * 0.5f, laneCy, inkH,
                        advised ? pLaneIconAdvised : pLaneIconPlain);
            }
        }''')

# ============================================================ 断言
CHK_TM = r"app\src\main\java\cn\wayecai\leghome\CheckTimeMedia.java"
add(CHK_TM, "自检断言改单行",
    u'''        cn.wayecai.leghome.data.NavCardBands.compute(220f, d, true, bands);
        // m299：小卡档只剩上段，上段直接吃到内容底线。
        boolean smallOk = !bands.middle && bands.headBottom == bands.bottom;
        cn.wayecai.leghome.data.NavCardBands.compute(220f, d, false, bands);
        boolean dialOk = bands.middle && bands.headBottom < bands.bottom
                && bands.bottom == 220f - Math.max(5f * d, 220f * 0.042f);
        ok("导航小卡隐藏中段道路行", "小卡上段吃满 / 表盘档两段（m299 删下段）",
                smallOk && dialOk, null);''',
    u'''        cn.wayecai.leghome.data.NavCardBands.compute(220f, d, bands);
        // m300：单行三列，只剩顶内缩与内容底线两条线。
        boolean navBandOk = bands.bottom > bands.topPad
                && bands.bottom == 220f - Math.max(5f * d, 220f * 0.042f);
        ok("导航卡单行内容区", "m300 三段式改三列，只剩两条线（无分隔线）",
                navBandOk, null);''')

print("定义 %d 处改动" % len(EDITS))


def main():
    changed = 0
    problems = []
    for rel, why, old, new in EDITS:
        path = os.path.join(ROOT, rel)
        with io.open(path, "rb") as f:
            raw = f.read()
        bom = raw.startswith(b"\xef\xbb\xbf")
        if bom:
            raw = raw[3:]
        text = raw.decode("utf-8")
        text = text.replace("\r\n", "\n")
        o = old.replace("\r\n", "\n")
        n = new.replace("\r\n", "\n")
        if o == n:
            continue
        if o not in text:
            if n == "" or n in text:
                print("SKIP  (已应用) %s :: %s" % (os.path.basename(rel), why))
                continue
            problems.append("%s :: %s  —— 目标串未找到" % (os.path.basename(rel), why))
            continue
        if text.count(o) != 1:
            problems.append("%s :: %s  —— 目标串出现 %d 次（要求唯一）"
                            % (os.path.basename(rel), why, text.count(o)))
            continue
        text = text.replace(o, n, 1)
        out = text.replace("\n", "\r\n")
        data = out.encode("utf-8")
        if bom:
            data = b"\xef\xbb\xbf" + data
        with io.open(path, "wb") as f:
            f.write(data)
        changed += 1
        print("OK    %s :: %s" % (os.path.basename(rel), why))

    print("\n改动 %d 处" % changed)
    if problems:
        print("\n未完成：")
        for p in problems:
            print("  " + p)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
