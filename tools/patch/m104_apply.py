# -*- coding: utf-8 -*-
"""m104：仿氢桌面应用页翻页手感（用户选定「保留淡化，只调手感」）。

淡化机制原样保留，只调整两处节奏：
  1. 淡化进度前 18% 行程保持满清晰（氢桌面那种整排纯平移的观感），
     剩余行程重新归一化后照旧走 m102 的 easeInOut 缓入缓出。
  2. 收尾 300/120/Decelerate(1.3) → 230/95/Decelerate(1.6)：短促、减速利落。
另补离线与装机自检断言。全部按 CRLF 原格式写回，禁止覆盖式写入。
"""
import io

FILES = {
    'POLICY': 'app/src/main/java/cn/wayecai/leghome/data/PageMotionPolicy.java',
    'GRID': 'app/src/main/java/cn/wayecai/leghome/ui/AppGridView.java',
    'DRAWER': 'app/src/main/java/cn/wayecai/leghome/AppDrawerActivity.java',
    'SELF': 'app/src/main/java/cn/wayecai/leghome/SelfCheckActivity.java',
    'SELF2': 'app/src/main/java/cn/wayecai/leghome/SelfCheckActivity.java',
    'CHECK': 'tools/checks/PageMotionPolicyCheck.java',
}

SUBS = {
'POLICY': [
(
'''    /**
     * m96 翻页收尾滑行：整屏 300ms 封顶、120ms 兜底，实际时长再由松手速度收紧。
     *
     * m92 是纯路程口径（200ms/60ms）——慢拖到 20% 松手，剩下 80% 也得在 200ms 内
     * 走完，手指速度 0.2px/ms、画面却是 4px/ms 起步，衔接处就是「顿一下再窜出去」。
     * m96 让收尾起点速度等于松手速度：减速曲线的起点速度是 k·d/T，反解 T 即可。
     */
    public static final int PAGE_SETTLE_MAX_MS = 300;
    public static final int PAGE_SETTLE_MIN_MS = 120;
    /** 收尾减速指数（DecelerateInterpolator 的 factor，实际幂次为 2×factor）。 */
    public static final float PAGE_SETTLE_DECEL = 1.3f;
''',
'''    /**
     * m96 翻页收尾滑行：整屏 300ms 封顶、120ms 兜底，实际时长再由松手速度收紧。
     *
     * m92 是纯路程口径（200ms/60ms）——慢拖到 20% 松手，剩下 80% 也得在 200ms 内
     * 走完，手指速度 0.2px/ms、画面却是 4px/ms 起步，衔接处就是「顿一下再窜出去」。
     * m96 让收尾起点速度等于松手速度：减速曲线的起点速度是 k·d/T，反解 T 即可。
     *
     * m104（仿氢桌面手感，用户选定「保留淡化、只调手感」）：原车氢桌面应用页
     * 翻页是整排图标纯平移、松手后短促减速收住。这里把封顶 300→230、兜底
     * 120→95、减速指数 1.3→1.6：起步更跟手、尾巴收得更利落，无过冲无回弹。
     */
    public static final int PAGE_SETTLE_MAX_MS = 230;
    public static final int PAGE_SETTLE_MIN_MS = 95;
    /** 收尾减速指数（DecelerateInterpolator 的 factor，实际幂次为 2×factor）。 */
    public static final float PAGE_SETTLE_DECEL = 1.6f;
'''
),
(
'''    public static float easeInOut(float p) {
        if (p <= 0f) return 0f;
        if (p >= 1f) return 1f;
        return p * p * (3f - 2f * p);
    }
    public static final int ENTRY_DURATION_MS = 120;
''',
'''    public static float easeInOut(float p) {
        if (p <= 0f) return 0f;
        if (p >= 1f) return 1f;
        return p * p * (3f - 2f * p);
    }

    /**
     * m104：交叉淡化的进度再映射。氢桌面翻页前段图标全程清晰，我们保留 m102
     * 的缓入缓出淡化，但把起步推迟到 PAGE_FADE_HOLD 之后：前 18% 行程两页
     * 都满不透明（读起来是「整排平移」），剩下的行程重新归一化后照旧走
     * easeInOut（两端严格 0/1、对称、单调）。返回的是「淡化掉的比例」。
     */
    public static final float PAGE_FADE_HOLD = 0.18f;
    public static float fadeProgress(float p) {
        if (Float.isNaN(p) || p <= PAGE_FADE_HOLD) return 0f;
        float q = (p - PAGE_FADE_HOLD) / (1f - PAGE_FADE_HOLD);
        return easeInOut(q);
    }

    public static final int ENTRY_DURATION_MS = 120;
'''
),
],
'GRID': [
(
'''         * 1，与 m96 的稳态逐像素一致。
         */
        float pw = Math.max(1f, getWidth());
        float pr = Math.min(1f, Math.abs(pageOffset) / pw);
        float ease = cn.wayecai.leghome.data.PageMotionPolicy.easeInOut(pr);
''',
'''     * 1，与 m96 的稳态逐像素一致。
     *
     * m104（仿氢桌面手感）：淡化机制原样保留，只把进度改成 fadeProgress(pr)
     * —— 前 18% 行程保持满清晰（氢桌面那种整排平移的观感），之后才在剩余
     * 行程里走缓入缓出；配合收尾 230ms/Decelerate(1.6) 收得短促利落。
     */
        float pw = Math.max(1f, getWidth());
        float pr = Math.min(1f, Math.abs(pageOffset) / pw);
        float ease = cn.wayecai.leghome.data.PageMotionPolicy.fadeProgress(pr);
'''
),
],
'DRAWER': [
(
'''     * 时长按剩余路程等比给，一整屏 200ms；Decelerate 让尾部收得干净。
''',
'''     * m104：时长按剩余路程等比给，整屏 230ms 封顶 / 95ms 兜底；
     * Decelerate(1.6) 让起步更跟手、尾部收得更利落（仿氢桌面短促减速）。
'''
),
],
'SELF': [
(
'''        ok("翻页交叉淡化缓入缓出曲线", String.format(Locale.US,
                "0.25=%.2f 0.5=%.2f 0.75=%.2f（对称+单调）", e25, e50, e75), alpha, null);
    }
''',
'''        ok("翻页交叉淡化缓入缓出曲线", String.format(Locale.US,
                "0.25=%.2f 0.5=%.2f 0.75=%.2f（对称+单调）", e25, e50, e75), alpha, null);

        // ③ m104 仿氢桌面手感：淡化前段保持清晰，后段仍走缓入缓出
        float hold = cn.wayecai.leghome.data.PageMotionPolicy.PAGE_FADE_HOLD;
        boolean holdOk = cn.wayecai.leghome.data.PageMotionPolicy.fadeProgress(0f) == 0f
                && cn.wayecai.leghome.data.PageMotionPolicy.fadeProgress(hold) == 0f
                && cn.wayecai.leghome.data.PageMotionPolicy.fadeProgress(Float.NaN) == 0f
                && cn.wayecai.leghome.data.PageMotionPolicy.fadeProgress(1f) == 1f;
        boolean holdMono = true;
        float prevFade = 0f;
        for (int i = 1; i <= 20; i++) {
            float v = cn.wayecai.leghome.data.PageMotionPolicy.fadeProgress(i / 20f);
            if (v < prevFade) holdMono = false;
            prevFade = v;
        }
        ok("翻页淡化前段保持清晰、后段缓入缓出", String.format(Locale.US,
                "hold=%.2f · 前段恒0 · 末端=%.2f", hold,
                cn.wayecai.leghome.data.PageMotionPolicy.fadeProgress(1f)),
                holdOk && holdMono, null);

        // ④ m104 收尾短促减速口径
        boolean brisk = cn.wayecai.leghome.data.PageMotionPolicy.PAGE_SETTLE_MAX_MS == 230
                && cn.wayecai.leghome.data.PageMotionPolicy.PAGE_SETTLE_MIN_MS == 95
                && Math.abs(cn.wayecai.leghome.data.PageMotionPolicy.PAGE_SETTLE_DECEL - 1.6f) < 1e-4f
                && cn.wayecai.leghome.data.PageMotionPolicy.pageSettleDuration(1280f, 0f, 1280f,
                        cn.wayecai.leghome.data.PageMotionPolicy.PAGE_SETTLE_DECEL) == 230;
        ok("翻页收尾短促减速", "230ms 封顶 / 95ms 兜底 / Decelerate(1.6)", brisk, null);
    }
'''
),
],
'SELF2': [
(
'''        // m96：收尾时长改成「路程 + 松手速度」双口径，四个端点各验一次：
        // 满屏静止松手走满 300ms、快甩按 k·d/v0 收到 144ms、短程兜底 120ms、
        // 已经贴住终点给 0（不补空动画）。
''',
'''        // m96：收尾时长改成「路程 + 松手速度」双口径，四个端点各验一次。
        // m104（仿氢桌面短促手感）：封顶 230ms、快甩按 k·d/v0 收到 177ms、
        // 短程兜底 95ms、已经贴住终点给 0（不补空动画）。
'''
),
(
'''                settleStill == 300 && settleFlick == 144 && settleShort == 120
                        && settleNone == 0 && settleFlick < settleStill, null);
''',
'''                settleStill == 230 && settleFlick == 177 && settleShort == 95
                        && settleNone == 0 && settleFlick < settleStill, null);
'''
),
],
'CHECK': [
(
'''        System.out.println("SUMMARY page_motion_policy " + passed + " " + failed);
''',
'''        // m104：仿氢桌面手感（淡化保留，只调节奏）
        check("m104 收尾 230/95/Decelerate1.6", PageMotionPolicy.PAGE_SETTLE_MAX_MS == 230
                && PageMotionPolicy.PAGE_SETTLE_MIN_MS == 95
                && near(PageMotionPolicy.PAGE_SETTLE_DECEL, 1.6f));
        check("m104 整屏收尾230ms", PageMotionPolicy.pageSettleDuration(1280, 0, 1280, 1.6f) == 230);
        check("m104 短程收尾不低于95ms", PageMotionPolicy.pageSettleDuration(1, 0, 1280, 1.6f) == 95);
        check("m104 淡化前18%保持清晰", PageMotionPolicy.fadeProgress(0) == 0
                && PageMotionPolicy.fadeProgress(.1f) == 0
                && near(PageMotionPolicy.fadeProgress(.18f), 0));
        check("m104 淡化末端归一且NaN安全", near(PageMotionPolicy.fadeProgress(1), 1)
                && near(PageMotionPolicy.fadeProgress(2), 1)
                && PageMotionPolicy.fadeProgress(Float.NaN) == 0);
        boolean fadeMono = true;
        float prevF = 0;
        for (int i = 0; i <= 100; i++) {
            float v = PageMotionPolicy.fadeProgress(i / 100f);
            fadeMono &= v >= prevF && v >= 0 && v <= 1;
            prevF = v;
        }
        check("m104 淡化全程单调有界", fadeMono);
        System.out.println("SUMMARY page_motion_policy " + passed + " " + failed);
'''
),
],
}


def patch(path, subs):
    b = io.open(path, 'rb').read()
    s = b.decode('utf-8').replace('\r\n', '\n')
    for old, new in subs:
        n = s.count(old)
        if s.count(new) >= 1:
            continue  # new 已整体出现 = 上一轮已应用（new 含 old 时也成立）
        assert n == 1, '%s: anchor count %d for %r' % (path, n, old[:60])
        s = s.replace(old, new, 1)
    io.open(path, 'wb').write(s.replace('\n', '\r\n').encode('utf-8'))
    print('patched', path, 'lines', s.count('\n') + 1)


for key, subs in SUBS.items():
    patch(FILES[key], subs)
