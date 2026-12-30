# -*- coding: utf-8 -*-
"""
m105：修复应用页图标翻页「过量位移后回弹」。

根因：ACTION_UP 的翻页目标拿 pageContent（壁纸层，1280px）的整屏宽，
而 AppGridView 的邻页落位、跟手 clamp 用的是图标格自身宽度（1224px，
root 左右各 16dp × 1.75 = 28px padding）。收尾多走 56px，邻页落位时
仍偏左 56px；done 回调 applyPage() 把 pageOffset 归零 → 反向跳 56px。

修法：把「目标偏移」与「邻页落位残差」收成 PageMotionPolicy 的两个纯函数，
绘制与收尾共用同一口径；ACTION_UP 拆分 screenWidth（退出阈值）与
gridWidth（翻页落位）。顺手合并 animatePageOffset 里两个 onAnimationEnd
监听（第二个因 pageSlide 已被置 null 而永远不执行，arrive 日志是死的），
并在日志里打 land= 落位残差，便于实机取证。
"""
import io
import os

ROOT = r"C:/Users/AOMMASTER/Downloads/哈佛h6远峰车机/legacy_home"

FILES = {
    'POLICY': ('app/src/main/java/cn/wayecai/leghome/data/PageMotionPolicy.java', 'crlf'),
    'GRID':   ('app/src/main/java/cn/wayecai/leghome/ui/AppGridView.java', 'crlf'),
    'DRAWER': ('app/src/main/java/cn/wayecai/leghome/AppDrawerActivity.java', 'crlf'),
    'SELF':   ('app/src/main/java/cn/wayecai/leghome/SelfCheckActivity.java', 'crlf'),
    'CHECK':  ('tools/checks/PageMotionPolicyCheck.java', 'crlf'),
    'GRADLE': ('app/build.gradle', 'lf'),
}

SUBS = []


def sub(key, old, new):
    SUBS.append((key, old, new))


# ---------------------------------------------------------------- 1. 纯函数
sub('POLICY',
'''    public static float fadeProgress(float p) {
        if (Float.isNaN(p) || p <= PAGE_FADE_HOLD) return 0f;
        float q = (p - PAGE_FADE_HOLD) / (1f - PAGE_FADE_HOLD);
        return easeInOut(q);
    }

    public static final int ENTRY_DURATION_MS = 120;''',
'''    public static float fadeProgress(float p) {
        if (Float.isNaN(p) || p <= PAGE_FADE_HOLD) return 0f;
        float q = (p - PAGE_FADE_HOLD) / (1f - PAGE_FADE_HOLD);
        return easeInOut(q);
    }

    /**
     * m105（用户：「图标翻页后会过量位移后回弹」）：翻页收尾的目标偏移。
     *
     * 邻页在 AppGridView.onDraw 里画在 pageOffset ± gridWidth 处，要让终点
     * 那一帧邻页正好落在 0 位，|target| 必须严格等于「图标格自身宽度」。
     * 旧代码拿外层壁纸容器 pageContent 的整屏宽（1280）当目标，而图标格
     * 因 root 左右各 16dp padding 只有 1224 —— 多走 56px，邻页落位时还
     * 偏左 56px；done 回调 applyPage() 把偏移归零，画面就反向跳 56px 回弹。
     * 非法/未测量宽度保底 1px，不给动画喂 0 或 NaN。
     */
    public static float pageTurnTarget(float gridWidth, int dir) {
        float w = validExtent(gridWidth) ? gridWidth : 1f;
        return dir < 0 ? -w : w;
    }

    /**
     * m105：邻页在给定偏移下的落位残差（px）。0 = 新旧两页在终点那一帧
     * 逐像素重合；非 0 就是收尾越过/没到落位点，换数据时必有一次跳变。
     * 绘制与收尾共用这一条，杜绝两处各算一次宽度再次分叉。
     */
    public static float companionLanding(float pageOffset, float gridWidth) {
        float w = validExtent(gridWidth) ? gridWidth : 1f;
        float p = finite(pageOffset) ? pageOffset : 0f;
        if (p == 0f) return 0f;   // 静止态没有邻页，也就没有残差
        return p + (p < 0f ? w : -w);
    }

    public static final int ENTRY_DURATION_MS = 120;''')


# ---------------------------------------------------------------- 2. 绘制共用口径
sub('GRID',
'''        if (comp != null && !comp.isEmpty() && pageOffset != 0f) {
            float shift = pageOffset + (pageOffset < 0 ? getWidth() : -getWidth());''',
'''        if (comp != null && !comp.isEmpty() && pageOffset != 0f) {
            // m105：落位口径与收尾目标共用同一个纯函数，杜绝宽度再次分叉。
            float shift = cn.wayecai.leghome.data.PageMotionPolicy
                    .companionLanding(pageOffset, getWidth());''')


# ---------------------------------------------------------------- 3. 收尾目标拆宽度
sub('DRAWER',
'''                float width = pageContent == null ? 0 : pageContent.getWidth();
                if (width <= 0) width = getResources().getDisplayMetrics().widthPixels;
                if (!swipeBlocked && !Sheet.isShowing()
                        && PageMotionPolicy.shouldDismiss(pageTurning ? pageDx : dx, vx,
                        width, edgeDensity())) {''',
'''                // m105：两个宽度口径分开。退出阈值沿用整屏（壁纸层），
                // 翻页落位必须用图标格自身宽度（少左右 padding），否则收尾
                // 会越过邻页落位点、done 归零时反向跳一下（过量位移后回弹）。
                float screenWidth = pageContent == null ? 0 : pageContent.getWidth();
                if (screenWidth <= 0) screenWidth = getResources().getDisplayMetrics().widthPixels;
                float gridWidth = grid == null ? 0 : grid.getWidth();
                if (gridWidth <= 0) gridWidth = screenWidth;
                if (!swipeBlocked && !Sheet.isShowing()
                        && PageMotionPolicy.shouldDismiss(pageTurning ? pageDx : dx, vx,
                        screenWidth, edgeDensity())) {''')

sub('DRAWER',
'''                        animatePageOffset(dir < 0 ? -width : width, vx / 1000f, new Runnable() {''',
'''                        animatePageOffset(PageMotionPolicy.pageTurnTarget(gridWidth, dir),
                                vx / 1000f, new Runnable() {''')


# ---------------------------------------------------------------- 4. 注释 + 收尾日志
sub('POLICY',
'''     * m104（仿氢桌面手感，用户选定「保留淡化、只调手感」）：原车氢桌面应用页
     * 翻页是整排图标纯平移、松手后短促减速收住。这里把封顶 300→230、兜底
     * 120→95、减速指数 1.3→1.6：起步更跟手、尾巴收得更利落，无过冲无回弹。
     */''',
'''     * m104（仿氢桌面手感，用户选定「保留淡化、只调手感」）：原车氢桌面应用页
     * 翻页是整排图标纯平移、松手后短促减速收住。这里把封顶 300→230、兜底
     * 120→95、减速指数 1.3→1.6：起步更跟手、尾巴收得更利落。
     *
     * m105：「无回弹」只对插值曲线成立；真正让画面回弹的是翻页目标用了
     * 整屏宽而非图标格宽，见 pageTurnTarget / companionLanding。
     */''')

sub('DRAWER',
'''     * m104：时长按剩余路程等比给，整屏 230ms 封顶 / 95ms 兜底；
     * Decelerate(1.6) 让起步更跟手、尾部收得更利落（仿氢桌面短促减速）。
     * 取消时先摘监听，避免 cancel 同步回调把 done 也跑一遍（历史坑）。
     */''',
'''     * m104：时长按剩余路程等比给，整屏 230ms 封顶 / 95ms 兜底；
     * Decelerate(1.6) 让起步更跟手、尾部收得更利落（仿氢桌面短促减速）。
     * 取消时先摘监听，避免 cancel 同步回调把 done 也跑一遍（历史坑）。
     *
     * m105：target 的绝对值必须等于图标格宽（±getWidth()），不能用整屏宽；
     * 日志里的 land= 是终点邻页落位残差，恒为 0 才不会在换数据时回弹。
     */''')

sub('DRAWER',
'''        android.animation.ValueAnimator a =
                android.animation.ValueAnimator.ofFloat(from, target);
        a.setDuration(duration);
        a.setInterpolator(new android.view.animation.DecelerateInterpolator(
                PageMotionPolicy.PAGE_SETTLE_DECEL));
        a.addUpdateListener(animation ->
                grid.setPageOffset((float) animation.getAnimatedValue()));
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                if (pageSlide != animation) return;   // 已被新动画接管
                pageSlide = null;
                if (done != null) done.run();
            }
        });
        pageSlide = a;
        // m96：把「从哪到哪、松手多快、给了多久、实际用了多久」打成一行。
        // 收尾时长现在由速度与路程共同决定，没有这行就只能靠肉眼看。
        final long t0 = android.os.SystemClock.uptimeMillis();
        final float fFrom = from;
        final float fTo = target;
        final long fDur = duration;
        final float fV0 = v0PxPerMs;
        android.util.Log.i("leghome.PageSlide", "settle from=" + Math.round(fFrom)
                + " to=" + Math.round(fTo) + " v0=" + Math.round(fV0 * 1000f) + "px/s dur="
                + fDur + "ms");
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                if (pageSlide != animation) return;
                android.util.Log.i("leghome.PageSlide", "arrive at="
                        + (grid == null ? "null" : Math.round(grid.pageOffset()))
                        + " real=" + (android.os.SystemClock.uptimeMillis() - t0) + "ms");
            }
        });
        a.start();''',
'''        final long t0 = android.os.SystemClock.uptimeMillis();
        final float fFrom = from;
        final float fTo = target;
        final long fDur = duration;
        final float fV0 = v0PxPerMs;
        android.animation.ValueAnimator a =
                android.animation.ValueAnimator.ofFloat(from, target);
        a.setDuration(duration);
        a.setInterpolator(new android.view.animation.DecelerateInterpolator(
                PageMotionPolicy.PAGE_SETTLE_DECEL));
        a.addUpdateListener(animation ->
                grid.setPageOffset((float) animation.getAnimatedValue()));
        // m105：原先挂了两个 onAnimationEnd 监听，第一个把 pageSlide 置 null 后
        // 第二个的守卫必然 false —— arrive 日志从来没打出来过。合并成一个，
        // 少一次对象分配，并把落位残差一并打进来给实机取证。
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                if (pageSlide != animation) return;   // 已被新动画接管
                android.util.Log.i("leghome.PageSlide", "arrive at="
                        + (grid == null ? "null" : Math.round(grid.pageOffset()))
                        + " real=" + (android.os.SystemClock.uptimeMillis() - t0) + "ms"
                        + " land=" + Math.round(PageMotionPolicy.companionLanding(fTo, width))
                        + "px");
                pageSlide = null;
                if (done != null) done.run();
            }
        });
        pageSlide = a;
        // m96：把「从哪到哪、松手多快、给了多久」打成一行；m105 额外打 land=
        // 落位残差，非 0 即收尾越过/没到落位点，换数据时会看到回弹。
        android.util.Log.i("leghome.PageSlide", "settle from=" + Math.round(fFrom)
                + " to=" + Math.round(fTo) + " v0=" + Math.round(fV0 * 1000f) + "px/s dur="
                + fDur + "ms land=" + Math.round(
                        PageMotionPolicy.companionLanding(fTo, width)) + "px");
        a.start();''')


# ---------------------------------------------------------------- 5. 装机自检 +2
sub('SELF',
'''        ok("翻页收尾短促减速", "230ms 封顶 / 95ms 兜底 / Decelerate(1.6)", brisk, null);
    }''',
'''        ok("翻页收尾短促减速", "230ms 封顶 / 95ms 兜底 / Decelerate(1.6)", brisk, null);

        // ⑤ m105：翻页落位目标必须等于图标格自身宽度，终点邻页残差为 0
        float gw = 1224f;
        float tNext = cn.wayecai.leghome.data.PageMotionPolicy.pageTurnTarget(gw, -1);
        float tPrev = cn.wayecai.leghome.data.PageMotionPolicy.pageTurnTarget(gw, 1);
        boolean landing = Math.abs(tNext + gw) < 1e-4f
                && Math.abs(tPrev - gw) < 1e-4f
                && Math.abs(cn.wayecai.leghome.data.PageMotionPolicy
                        .companionLanding(tNext, gw)) < 1e-4f
                && Math.abs(cn.wayecai.leghome.data.PageMotionPolicy
                        .companionLanding(tPrev, gw)) < 1e-4f
                && Math.abs(cn.wayecai.leghome.data.PageMotionPolicy
                        .companionLanding(-1280f, gw) + 56f) < 1e-4f;
        ok("翻页落位目标等于图标格宽、终点零残差", String.format(Locale.US,
                "网格 %.0fpx → 目标 ±%.0f，land=0（旧整屏 1280 → land=-56px 回弹）",
                gw, Math.abs(tNext)), landing, null);

        // ⑥ m105：非法输入与全程不过量
        boolean landSafe = cn.wayecai.leghome.data.PageMotionPolicy
                    .pageTurnTarget(0f, -1) == -1f
                && cn.wayecai.leghome.data.PageMotionPolicy
                    .pageTurnTarget(Float.NaN, 1) == 1f
                && cn.wayecai.leghome.data.PageMotionPolicy
                    .companionLanding(Float.NaN, gw) == 0f
                && cn.wayecai.leghome.data.PageMotionPolicy
                    .companionLanding(Float.POSITIVE_INFINITY, gw) == 0f;
        boolean landMono = true;
        float prevLand = gw + 1f;
        for (int i = 1; i <= 20; i++) {
            float p = -gw * i / 20f;
            float r = cn.wayecai.leghome.data.PageMotionPolicy.companionLanding(p, gw);
            if (r < 0f || r > gw || r > prevLand + 1e-4f) landMono = false;
            prevLand = r;
        }
        ok("落位残差全程不过量且非法输入安全", "0 ≤ land ≤ 网格宽 · 单调 · NaN/∞ 回零位", landSafe && landMono, null);
    }''')


# ---------------------------------------------------------------- 6. 离线检查 +6
sub('CHECK',
'''        System.out.println("SUMMARY page_motion_policy " + passed + " " + failed);''',
'''        // m105：翻页落位口径（整屏宽 → 图标格宽）
        check("m105 翻页目标取图标格宽", PageMotionPolicy.pageTurnTarget(1224, -1) == -1224
                && PageMotionPolicy.pageTurnTarget(1224, 1) == 1224);
        check("m105 终点邻页零残差", near(PageMotionPolicy.companionLanding(-1224, 1224), 0)
                && near(PageMotionPolicy.companionLanding(1224, 1224), 0));
        check("m105 旧整屏口径复现56px过量", near(PageMotionPolicy.companionLanding(-1280, 1224), -56)
                && near(PageMotionPolicy.companionLanding(1280, 1224), 56));
        boolean landMono = true;
        float prevLand = 1225f;
        for (int i = 1; i <= 100; i++) {
            float p = -1224f * i / 100f;
            float r = PageMotionPolicy.companionLanding(p, 1224);
            landMono &= r <= prevLand && r >= 0f && r <= 1224f;
            prevLand = r;
        }
        check("m105 收尾全程不过量且单调", landMono);
        check("m105 双向落位反对称", near(PageMotionPolicy.companionLanding(-612, 1224), 612)
                && near(PageMotionPolicy.companionLanding(612, 1224), -612));
        check("m105 非法宽度与偏移安全", PageMotionPolicy.pageTurnTarget(0, -1) == -1
                && PageMotionPolicy.pageTurnTarget(-1, 1) == 1
                && PageMotionPolicy.pageTurnTarget(Float.NaN, -1) == -1
                && PageMotionPolicy.pageTurnTarget(Float.POSITIVE_INFINITY, 1) == 1
                && PageMotionPolicy.companionLanding(Float.NaN, 1224) == 0
                && PageMotionPolicy.companionLanding(Float.POSITIVE_INFINITY, 1224) == 0
                && PageMotionPolicy.companionLanding(0, 0) == 0);
        System.out.println("SUMMARY page_motion_policy " + passed + " " + failed);''')


# ---------------------------------------------------------------- 7. 版本号
sub('GRADLE',
'''        versionCode 96
        versionName "0.4.0-m104"''',
'''        versionCode 97
        versionName "0.4.0-m105"''')


def main():
    by_key = {}
    for key, old, new in SUBS:
        by_key.setdefault(key, []).append((old, new))

    for key, items in by_key.items():
        rel, eol = FILES[key]
        path = os.path.join(ROOT, rel)
        raw = io.open(path, 'rb').read()
        bom = raw.startswith(b'\xef\xbb\xbf')
        s = raw.decode('utf-8-sig').replace('\r\n', '\n')
        changed = 0
        for old, new in items:
            if new in s:
                continue  # 幂等：new 整体已出现就当上一轮已应用（new 含 old 时也成立）
            n = s.count(old)
            assert n == 1, '%s: anchor count %d for %r' % (rel, n, old[:70])
            s = s.replace(old, new, 1)
            changed += 1
        nl = '\r\n' if eol == 'crlf' else '\n'
        out = s.replace('\r\n', '\n').replace('\n', nl)
        data = out.encode('utf-8')
        if bom:
            data = b'\xef\xbb\xbf' + data
        io.open(path, 'wb').write(data)
        print('%-42s applied %d/%d subs, %d lines, %s' %
              (rel.split('/')[-1], changed, len(items), out.count('\n'), eol))


if __name__ == '__main__':
    main()
