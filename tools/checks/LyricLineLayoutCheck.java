import cn.aomcarfiled.data.LyricLineLayout;

/** 使用实际字框边界检查混合字号歌词，不依赖 Android 字体或截图比例。 */
public final class LyricLineLayoutCheck {
    private static int passed, failed;
    private static final float EPS = 0.001f;

    public static void main(String[] args) {
        scenario("只放得下当前句", 28, -22, 6, -14, 4, 4, 5, 5, 0, 0);
        scenario("距一侧一行阈值还差一点", 71.9f, -22, 6, -14, 4, 4, 5, 5, 0, 0);
        scenario("恰好放下前后各一行", 72, -22, 6, -14, 4, 4, 5, 5, 1, 1);
        scenario("前后两行居中且不重叠", 150, -22, 6, -14, 4, 4, 5, 5, 2, 2);
        scenario("第一句不为不存在的前文留空行", 72, -22, 6, -14, 4, 4, 0, 8, 0, 2);
        scenario("最后一句不为不存在的后文留空行", 72, -22, 6, -14, 4, 4, 8, 0, 2, 0);
        scenario("整首只有一句", 150, -22, 6, -14, 4, 4, 0, 0, 0, 0);
        scenario("大字体仍按完整ascent/descent留间隔", 130, -38, 12, -24, 8, 6,
                9, 9, 1, 1);
        scenario("极矮窗口也不强行加入弱化句", 12, -22, 6, -14, 4, 4, 5, 5, 0, 0);

        LyricLineLayout layout = new LyricLineLayout();
        float height = 60, sourceHeight = 12, sourcePad = 4, gap = 4;
        layout.fit(height - sourceHeight - sourcePad - gap, -22, 6, -14, 4, gap, 5, 5);
        float sourceTop = height - sourcePad - sourceHeight;
        check(layout.bottom + gap <= sourceTop + EPS,
                "词源预留独立字框后与歌词至少保留固定间距");

        fixedScenarios();

        System.out.println("SUMMARY lyriclinelayout " + passed + " " + failed);
        if (failed != 0) System.exit(1);
    }

    private static void scenario(String label, float height, float currentAscent, float currentDescent,
                                  float sideAscent, float sideDescent, float gap,
                                  int availableBefore, int availableAfter, int wantBefore, int wantAfter) {
        LyricLineLayout layout = new LyricLineLayout();
        layout.fit(height, currentAscent, currentDescent, sideAscent, sideDescent, gap,
                availableBefore, availableAfter);
        boolean ok = layout.before == wantBefore && layout.after == wantAfter;
        float previousBottom = Float.NEGATIVE_INFINITY;
        for (int relative = -layout.before; relative <= layout.after; relative++) {
            float baseline = layout.baseline(relative);
            float top = baseline + (relative == 0 ? currentAscent : sideAscent);
            float bottom = baseline + (relative == 0 ? currentDescent : sideDescent);
            ok &= top + EPS >= previousBottom + gap;
            previousBottom = bottom;
            if (currentDescent - currentAscent <= height) ok &= top >= -EPS && bottom <= height + EPS;
        }
        ok &= Math.abs(layout.top + layout.bottom - height) <= EPS;
        check(ok, label);
    }

    /**
     * m372（用户「当前音乐卡片存在歌词裁剪，歌词可以因为空间不够不显示，不要裁剪」）：
     * fixed() 必须尊重可用高度 —— 放不下就整行减少，绝不让行溢出被裁。
     *
     * 参数统一用「当前句雷阵 28（ascent -22 / descent 6）、弱化句 20（-14 / 4）、gap 4」，
     * 于是：一行弱化句占 20+4 = 24。
     *
     *   height=28  → 只放当前句（before=0, after=0）
     *   height=52  → 当前句 + 一行（28+24=52 恰好）
     *   height=51  → 仍然只放当前句（差 1 就不加，不许裁）
     *   height=76  → 当前句 + 两行（28+48=76 恰好）
     */
    private static void fixedScenarios() {
        LyricLineLayout L = new LyricLineLayout();

        /*
         * 预算按实际字框推导，不手算硬编码：
         *   currentHeight = 6 - (-22) = 28
         *   sideHeight    = 4 - (-14) = 18
         *   一行弱化句占  sideHeight + gap = 22
         * 于是：1 行 = 28 / 2 行 = 50 / 3 行 = 72 / 5 行 = 116
         */
        float curH = 6f - (-22f);          // 28
        float sideH = 4f - (-14f);         // 18
        float stride = sideH + 4f;         // 22

        // 只放得下当前句
        L.fixed(-22, 6, -14, 4, 4, 2, 2, curH);
        check(L.visible() && L.before == 0 && L.after == 0,
                "m372 高度仅够当前句：前后行都为 0（不裁半行）");
        check(L.bottom <= curH + EPS, "m372 只放当前句时块高不超可用高度");

        // 恰好放下后一行（28 + 22 = 50）
        L.fixed(-22, 6, -14, 4, 4, 2, 2, curH + stride);
        check(L.visible() && L.after == 1 && L.before == 0,
                "m372 恰好放下后一句：after=1、before=0（当前句优先、后句次之）");
        check(L.bottom <= curH + stride + EPS, "m372 后句一行时块高不超可用高度");

        // 差 1px 就不加（49 < 50）
        L.fixed(-22, 6, -14, 4, 4, 2, 2, curH + stride - 1f);
        check(L.after == 0, "m372 差 1px 也不加半行（不足 50 仍只有当前句）");

        // 全部放下：当前句 + 前后各 2 = 28 + 4×22 = 116
        L.fixed(-22, 6, -14, 4, 4, 2, 2, curH + 4f * stride);
        check(L.visible() && L.before == 2 && L.after == 2,
                "m372 高度足够时保留完整配额（前后各 2）");

        // 当前句都放不下 → 整块不可见
        L.fixed(-22, 6, -14, 4, 4, 2, 2, 20);
        check(!L.visible(), "m372 连当前句都放不下：整个歌词区不显示（而非裁剪）");

        // 关键不变量：任何高度下块高都不超可用高度
        boolean allFit = true;
        for (float h = 0; h <= 200; h += 1f) {
            LyricLineLayout x = new LyricLineLayout();
            x.fixed(-22, 6, -14, 4, 4, 2, 2, h);
            if (x.visible() && x.bottom > h + EPS) allFit = false;
        }
        check(allFit, "m372 0~200px 全程：可见时块高必不超可用高度（无裁剪）");
    }

    private static void check(boolean ok, String label) {
        if (ok) passed++; else failed++;
        System.out.println((ok ? "PASS " : "FAIL ") + label);
    }
}
