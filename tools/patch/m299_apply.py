# -*- coding: utf-8 -*-
"""
m299（2026-11-30）：删掉导航卡「当前时间 + 预计到达」下段，把腾出的高度还给上两段。

用户原话：「先优化导航卡片，因为有时间卡片了删除导航卡片上的时间和预计到达时间一行，放大剩余内容」

几何依据（不猜）：
  旧：topPad=0.052h | head 0.052→0.500 (0.448h) | mid 0.500→0.738 (0.238h) | foot 0.738→0.958 (0.220h)
  新：topPad=0.052h | head+mid 0.052→0.958 = 0.906h
  上段:中段原比例 = 0.448:0.238 = 0.653:0.347，按 0.906h 重分 → head 0.592h / mid 0.314h
  两段各放大约 32%，字号/箭头/读秒圈/胶囊全部随之变大。

数据层不动：NavCardStore 仍收 ETA_TEXT / ROUTE_REMAIN_TIME_AUTO，只是不再绘制。
删数据会连带改变「有没有导航内容」的判据（hasNavPayload），那是另一件事。

跑法：python tools/patch/m299_apply.py
幂等：每处替换都校验「旧串唯一存在」或「新串已存在则跳过」。
"""
import io
import os
import sys

ROOT = r"F:\AI开发\DSH\傲桌面-CarFileD"

EDITS = []


def add(path, why, old, new):
    EDITS.append((path, why, old, new))


BANDS = r"app\src\main\java\cn\wayecai\leghome\data\NavCardBands.java"

# ---------------------------------------------------------------- 一、NavCardBands 改两段
add(BANDS, "文件头注释改为两段并说明为何删下段",
    u'''/**
 * m123：导航卡分段几何（纯函数，离线可断言；不依赖 Android）。
 *
 * 导航卡在表盘档是三段：上段箭头 / 距离 / 下一道路名 / 读秒圈，
 * 中段「当前道路胶囊（非机动车道）+ 全程剩余 + 还有 N 个」，下段时间 / 预计到达。
 * 小卡（数字档）可用高度有限，中段一塞就挤成一团 —— 用户要求「小卡模式下隐藏
 * 非机动车道一行」。现在两档共用一套分段口径：
 *
 * <ul>
 *   <li>表盘档 {@code compact=false}：head → mid → foot 三段，两条分隔细线；</li>
 *   <li>小卡档 {@code compact=true}：mid 与 head 重合，中段整体不画，只留
 *       head 与 foot 之间一条分隔线；下段从 headBottom 起算，把撤掉的中段高度
 *       还给它，时间 / 预计到达在剩余空间里重新居中，不在卡上留一个空洞。</li>
 * </ul>
 *
 * 「当前道路」文字来自高德广播的 {@code CUR_ROAD_NAME}（见 NavCardStore），
 * 不是我们写死的标签；这里隐藏的是整条中段，不是替换其中某个字符串。
 */''',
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
 */''')

add(BANDS, "常量：HEAD_SHARE 取代三段常量",
    u'''    /** 上段底线（两档一致，隐藏中段不改上段排版）。 */
    public static final float HEAD_BOTTOM_RATIO = 0.50f;
    /** 表盘档中段底线；小卡档不使用。 */
    public static final float MID_BOTTOM_RATIO = 0.738f;
    /** 下段底部内缩：取 dp 与卡高比例两者较大，避免小卡贴边。 */
    public static final float FOOT_INSET_DP = 5f;
    public static final float FOOT_INSET_RATIO = 0.042f;''',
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
    public static final float BOTTOM_INSET_RATIO = 0.042f;''')

add(BANDS, "Result 字段：midBottom → bottom，删 footBottom",
    u'''    /** 复用实例，绘制帧零分配。 */
    public static final class Result {
        public float topPad, headBottom, midBottom, footBottom;
        public boolean middle;

        private void clear() {
            topPad = headBottom = midBottom = footBottom = 0f;
            middle = false;
        }
    }''',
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
    }''')

add(BANDS, "compute 主体改两段",
    u'''        out.topPad = Math.max(TOP_PAD_DP * density, h * 0.052f);
        out.headBottom = h * HEAD_BOTTOM_RATIO;
        // 小卡档把 mid 抬到 head：绘制侧据此跳过整条中段及其下分隔线。
        out.midBottom = compact ? out.headBottom : h * MID_BOTTOM_RATIO;
        float inset = Math.max(FOOT_INSET_DP * density, h * FOOT_INSET_RATIO);
        out.footBottom = Math.max(out.midBottom, h - inset);
        out.middle = !compact;
        return out;''',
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
        return out;''')

# ---------------------------------------------------------------- 二、NavPanelView 删下段绘制
VIEW = r"app\src\main\java\cn\wayecai\leghome\widget\NavPanelView.java"

add(VIEW, "类注释里的三段描述改两段",
    u''' * 三段式版式连同 m84~m141 十几轮调参，全部从 {@code ClockWidget.drawNavCard} 原样
 * 迁来：上段「转向箭头 + 距离 + 下一道路名 + 读秒圈」，中段「车道条 + 当前道路
 * 胶囊 + 全程剩余 + 还有 N 个」，下段「当前时间 + 预计到达」。像素口径一个字没改，
 * 只把「读 ClockWidget 字段」换成「读本类字段」。''',
    u''' * 版式连同 m84~m141 十几轮调参，全部从 {@code ClockWidget.drawNavCard} 原样
 * 迁来：上段「转向箭头 + 距离 + 下一道路名 + 读秒圈」，中段「车道条 + 当前道路
 * 胶囊 + 全程剩余 + 还有 N 个」。像素口径一个字没改，只把「读 ClockWidget 字段」
 * 换成「读本类字段」。
 *
 * <h3>m299：下段「当前时间 + 预计到达」已删除</h3>
 *
 * 桌面上本来就有时间卡，时刻就在同一屏里、字更大也更准；导航卡再写一遍是同一
 * 信息占两块地方，预计到达对短途通勤也没有决策价值。删掉之后腾出的高度按原比例
 * 还给上段与中段（见 {@code NavCardBands.HEAD_SHARE}），两段各自放大约 32%。
 *
 * 同时删掉 {@code clockText()} 与它的 {@code Calendar}/{@code minuteKey} 缓存 ——
 * 时间不再绘制，这套每分钟刷一次的缓存就是纯死代码。''')

add(VIEW, "删 Calendar import",
    u'''import android.view.View;\r
\r
import java.util.Calendar;\r
\r
import cn.wayecai.leghome.data.NavCardBands;''',
    u'''import android.view.View;\r
\r
import cn.wayecai.leghome.data.NavCardBands;''')

add(VIEW, "删 fmDim 字段（下段删除后无人读）",
    u'''    private final Paint.FontMetrics fmMid = new Paint.FontMetrics();
    private final Paint.FontMetrics fmDim = new Paint.FontMetrics();
    private final Paint.FontMetrics fmUnit = new Paint.FontMetrics();''',
    u'''    private final Paint.FontMetrics fmMid = new Paint.FontMetrics();
    private final Paint.FontMetrics fmUnit = new Paint.FontMetrics();''')

add(VIEW, "删 cal / minuteKey / timeTextCache 字段",
    u'''    private final Calendar cal = Calendar.getInstance();
\r
''',
    u'')

add(VIEW, "删 cal / minuteKey / timeTextCache 字段（实际位置）",
    u'''    private final NavCardBands.Result bands = new NavCardBands.Result();
    private final Calendar cal = Calendar.getInstance();''',
    u'''    private final NavCardBands.Result bands = new NavCardBands.Result();''')

add(VIEW, "删 minuteKey / timeTextCache 字段",
    u'''    private int minuteKey = Integer.MIN_VALUE;
    private String timeTextCache = "";
''',
    u'')

add(VIEW, "读 bands 改新字段名",
    u'''        float midBottom = bands.midBottom;
        float footBottom = bands.footBottom;''',
    u'''        float bottom = bands.bottom;''')

add(VIEW, "中段不再画第二条分隔线",
    u'''        cv.drawLine(pad, headBottom, w - pad, headBottom, pHair);
        if (!compact) cv.drawLine(pad, midBottom, w - pad, midBottom, pHair);''',
    u'''        cv.drawLine(pad, headBottom, w - pad, headBottom, pHair);''')

add(VIEW, "pDim 不再需要取 FontMetrics（下段已删）",
    u'''        pDim.setTextSize(roadSize);
        pDim.getFontMetrics(fmDim);''',
    u'''        pDim.setTextSize(roadSize);''')

add(VIEW, "中段上界改用 headBottom、下界改用 bottom",
    u'''        if (!compact) {
            float midTop = headBottom;
            float midH = midBottom - midTop;''',
    u'''        if (!compact) {
            float midTop = headBottom;
            float midH = bottom - midTop;''')

add(VIEW, "删除整段「下段：当前时间 + 预计到达」",
    u'''        // ---- 下段：当前时间（左）+ 预计到达（右）----
        float footH = footBottom - midBottom;
        // m88：时间提到 0.66·footH / 0.105·w，形成「时间 > 距离 > 路名」的层级。
        float timeSize = Math.min(footH * 0.66f, w * 0.105f);
        float lineCy = midBottom + footH * 0.52f;
        pBig.setTextSize(timeSize);
        pBig.getFontMetrics(fmBig);
        String clock = clockText();
        float clockW = pBig.measureText(clock);
        cv.drawText(clock, pad, lineCy - (fmBig.ascent + fmBig.descent) * 0.5f, pBig);
        // m141：预计到达从属比例 0.50 → 0.60，仍比时间低一整档。
        pDim.setTextSize(Math.max(Ui.sp(c, 10f), timeSize * 0.60f));
        pDim.getFontMetrics(fmDim);
        String eta = s.eta;
        if (eta.length() > 0) {
            float etaMax = Math.max(1f, w - pad * 2f - clockW - gap);
            String etaLine = Ui.ellipsize(pDim, eta, etaMax);
            float etaW = pDim.measureText(etaLine);
            cv.drawText(etaLine, w - pad - etaW,
                    lineCy - (fmDim.ascent + fmDim.descent) * 0.5f, pDim);
        }
''',
    u'''        /*
         * m299：这里原来画「下段：当前时间（左）+ 预计到达（右）」。
         *
         * 已按用户要求删除 —— 桌面已有时间卡，同一屏里时刻出现两次既占地方又
         * 让人分不清该看哪个。腾出的高度由 NavCardBands 按原比例还给上段与中段，
         * 所以这里不需要任何「补位」绘制：删掉就是放大。
         */''')

add(VIEW, "删 clockText() 方法",
    u'''    /** 当前时间每分钟缓存一次，不在 onDraw 里造 Calendar。 */
    private String clockText() {
        cal.setTimeInMillis(System.currentTimeMillis());
        int key = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
        if (key != minuteKey) {
            minuteKey = key;
            int hh = key / 60, mm = key % 60;
            timeTextCache = (hh < 10 ? "0" : "") + hh + ":" + (mm < 10 ? "0" : "") + mm;
        }
        return timeTextCache;
    }

''',
    u'')

# ---------------------------------------------------------------- 三、断言
CHK_TM = r"app\src\main\java\cn\wayecai\leghome\CheckTimeMedia.java"
add(CHK_TM, "自检断言改两段",
    u'''        cn.wayecai.leghome.data.NavCardBands.Result bands =
                new cn.wayecai.leghome.data.NavCardBands.Result();
        cn.wayecai.leghome.data.NavCardBands.compute(220f, d, true, bands);
        boolean smallOk = !bands.middle && bands.midBottom == bands.headBottom;
        cn.wayecai.leghome.data.NavCardBands.compute(220f, d, false, bands);
        boolean dialOk = bands.middle && bands.midBottom > bands.headBottom
                && bands.footBottom == 220f - Math.max(5f * d, 220f * 0.042f);
        ok("导航小卡隐藏中段道路行", "小卡两带 / 表盘档三段不变",
                smallOk && dialOk, null);''',
    u'''        cn.wayecai.leghome.data.NavCardBands.Result bands =
                new cn.wayecai.leghome.data.NavCardBands.Result();
        cn.wayecai.leghome.data.NavCardBands.compute(220f, d, true, bands);
        // m299：小卡档只剩上段，上段直接吃到内容底线。
        boolean smallOk = !bands.middle && bands.headBottom == bands.bottom;
        cn.wayecai.leghome.data.NavCardBands.compute(220f, d, false, bands);
        boolean dialOk = bands.middle && bands.headBottom < bands.bottom
                && bands.bottom == 220f - Math.max(5f * d, 220f * 0.042f);
        ok("导航小卡隐藏中段道路行", "小卡上段吃满 / 表盘档两段（m299 删下段）",
                smallOk && dialOk, null);''')

print("定义 %d 处改动" % len(EDITS))


def main():
    changed = 0
    problems = []
    for rel, why, old, new in EDITS:
        path = os.path.join(ROOT, rel)
        with io.open(path, "r", encoding="utf-8", newline="") as f:
            text = f.read()
        if old == new:
            continue
        if old not in text:
            if new == u"" or new in text:
                print("SKIP  (已应用) %s :: %s" % (os.path.basename(rel), why))
                continue
            problems.append("%s :: %s  —— 目标串未找到" % (os.path.basename(rel), why))
            continue
        if text.count(old) != 1:
            problems.append("%s :: %s  —— 目标串出现 %d 次（要求唯一）"
                            % (os.path.basename(rel), why, text.count(old)))
            continue
        text = text.replace(old, new, 1)
        with io.open(path, "w", encoding="utf-8", newline="") as f:
            f.write(text)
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
