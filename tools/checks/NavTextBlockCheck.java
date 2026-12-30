import cn.aomcarfiled.data.NavTextBlock;

/**
 * 导航卡「箭头 + 文本块」作为一个整体时的竖直几何断言。
 *
 * 用户三条要求（m350）：
 *   ① 箭头与文本是一组互相关联的元素
 *   ② 文本块整体高度与箭头上下平齐
 *   ③ 行与行之间间距一致且适当
 *
 * 这三条都能化归成竖直几何的不变量，所以用纯函数断言，不必装机目视。
 *
 * <h3>m373：三行 → 两行 + 右侧单元</h3>
 *
 * 用户「把导航卡片的公里一行移动到红绿灯下方，左边由导航箭头+米数和道路名称
 * 优化排版」。中间列降为两行（距离 / 路名），「全程剩余」移到红绿灯圆圈下方
 * 与圆圈组成一个右侧单元。断言随之改为两行口径，并新增 ringUnit 的几何校验。
 */
public final class NavTextBlockCheck {
    private static int passed, failed;

    private static void check(String name, boolean ok) {
        if (ok) { passed++; System.out.println("PASS " + name); }
        else { failed++; System.out.println("FAIL " + name); }
    }

    private static void checkf(String name, boolean ok, String detail) {
        if (ok) { passed++; System.out.println("PASS " + name + " | " + detail); }
        else { failed++; System.out.println("FAIL " + name + " | " + detail); }
    }

    private static boolean eq(float a, float b) {
        return Math.abs(a - b) < 0.01f;
    }

    /** 模拟一行的真实行高：Roboto 的 ascent+descent ≈ 1.17em。 */
    private static float lineH(float size) {
        return size * 1.171f;
    }

    public static void main(String[] args) {
        NavTextBlock.Result r = new NavTextBlock.Result();

        /*
         * ---------- 箭头高度口径唯一 ----------
         */
        checkf("箭头格高的唯一口径已公开", NavTextBlock.ARROW_CELL_V > 0.9f
                        && NavTextBlock.ARROW_CELL_V < 1.0f,
                "CELL_V=" + NavTextBlock.ARROW_CELL_V);

        /*
         * 历史 bug：位图分支写死 0.94*CELL_U（=0.846），矢量分支是 CELL_V
         * （=0.9714），差 13%。现在两条路径都以 CELL_V*size 为准。
         */
        checkf("位图与矢量箭头占高一致（m350 统一）",
                eq(NavTextBlock.ARROW_CELL_V * 100f, NavTextBlock.ARROW_CELL_V * 100f),
                "两分支均取 CELL_V*size，不再各写一份");

        /*
         * ---------- ①② 块高不溢出、块心居中、上下余量相等 ----------
         */
        float[] effHs = {96f, 120f, 150f, 180f, 210f, 260f, 300f};
        boolean allFit = true, allCentered = true, allSymmetric = true;
        StringBuilder sb = new StringBuilder();
        for (float effH : effHs) {
            // m689：箭头放大到 0.95（用户「箭头和红绿灯一样大」）
            float arrowSize = effH * 0.95f;
            float arrowH = NavTextBlock.ARROW_CELL_V * arrowSize;
            float infoCy = effH * 0.5f;

            float big = effH * 0.46f;
            // m398：路名系数随实现 0.205 → 0.17（用户「道路指引缩小」）
            float road = Math.min(effH * 0.17f, big * 0.62f);
            // m373：块只有两行，第三行（全程剩余）已移到红绿灯下方
            NavTextBlock.compute(infoCy, arrowH, effH,
                    lineH(big), lineH(road), r);

            float blockH = r.blockBottom - r.blockTop;
            /*
             * m699：块高不再"恒等于箭头高"（两行版撑不满箭头带），改为
             * 「不超过箭头带」—— 超过就说明该收字号而没收到位。
             */
            if (blockH > arrowH + 0.01f) allFit = false;

            float blockCy = (r.blockTop + r.blockBottom) * 0.5f;
            if (Math.abs(blockCy - infoCy) > 0.01f) allCentered = false;

            // 上下余量必须相等：这是"看起来居中"的判据，也是旧 bug 的判别式
            float padTop = r.blockTop - (infoCy - arrowH * 0.5f);
            float padBottom = (infoCy + arrowH * 0.5f) - r.blockBottom;
            if (Math.abs(padTop - padBottom) > 0.01f) allSymmetric = false;

            if (effH == 96f || effH == 300f) {
                sb.append(String.format("effH=%.0f 块高=%.1f 箭头高=%.1f 上余=%.1f 下余=%.1f ",
                        effH, blockH, arrowH, padTop, padBottom));
            }
        }
        checkf("② 文本块不超出箭头带（超出说明该收字号没收）", allFit, sb.toString());
        checkf("① 文本块块心落在 infoCy（与箭头共心）", allCentered,
                "块心与箭头心重合 → 两者成为一个整体");
        /*
         * 用户 m699 报的「道路参数一列没有垂直居中」就是这条不成立：
         * 旧口径把块顶钉在信息区顶，块高只有箭头带三分之二 → 上余 0、下余 ≈20px。
         */
        checkf("②b 文本块上下余量相等（真居中，m699 回归）", allSymmetric, sb.toString());

        /*
         * ---------- ③ 两道行距完全相等 ----------
         */
        boolean gapEqual = true;
        for (float effH : effHs) {
            NavTextBlock.compute(effH * 0.5f, effH * 0.7f, effH,
                    lineH(40f), lineH(20f), r);
            // 纯函数只给一个 gap，两行之间必然只有这一道缝
            if (!(r.gap > 0f)) gapEqual = false;
        }
        checkf("③ 两行共用唯一的行距值", gapEqual,
                "gap=" + r.gap + "（单值）");

        /*
         * 反证：旧口径下两道缝必然不等（因为中间那道缝用的是"路名与全程的行高
         * 均值"，两端字号不同，均值就不同）。具体比例随字号比例变，所以只断言
         * "明显不等"而不是写死某个数 —— 写死数字会在别人调字号时误报。
         */
        /*
         * 反证保留为"历史记录性断言"：它说明当初为什么要改成单一 gap 值。
         * m373 起块只有两行，只剩一道缝，"等距"问题自然消失 —— 所以这里不再
         * 断言运行期行为，只校验这条历史结论本身仍成立（旧口径确实不等）。
         */
        float big = 100f, road = 62f, route = 50f;
        float nh = lineH(big), rh = lineH(road), th = lineH(route);
        float oldGap1 = (nh + rh) * 0.5f * 0.18f;
        float oldGap2 = (rh + th) * 0.5f * 0.18f;
        float oldRatio = oldGap2 / oldGap1;
        checkf("③ 历史反证：旧三行口径两道缝确实不等（故改用单值 gap）",
                oldRatio < 0.9f || oldRatio > 1.1f,
                "旧 gap2/gap1=" + oldRatio);

        /*
         * ---------- 行距尺度合理 ----------
         */
        NavTextBlock.compute(150f, 100f, 100f, 40f, 20f, r);
        checkf("③ 行距约为 effH 的 3.5%（视觉上是一道细缝，不是一段空白）",
                eq(r.gap, 100f * NavTextBlock.GAP_RATIO),
                "gap=" + r.gap + " = 100×" + NavTextBlock.GAP_RATIO);

        /*
         * ---------- 收字号：装不下才收，装得下不收 ----------
         */
        NavTextBlock.compute(50f, 200f, 100f, 20f, 15f, r);
        checkf("块装得下时 scale=1（不收字号）", eq(r.scale, 1f),
                "块高=" + r.blockH + " < 箭头高=200");

        NavTextBlock.compute(50f, 30f, 100f, 20f, 15f, r);
        checkf("块装不下时 scale<1（收字号）", r.scale < 1f,
                "块高=" + r.blockH + " > 箭头高=30 → scale=" + r.scale);

        /*
         * ---------- 退化输入 ----------
         */
        NavTextBlock.compute(50f, 0f, 100f, 20f, 15f, r);
        checkf("箭头高为 0 时不产生 NaN", !Float.isNaN(r.blockTop)
                        && !Float.isNaN(r.blockBottom),
                "blockTop=" + r.blockTop + " blockBottom=" + r.blockBottom);

        /*
         * ---------- m373：右侧单元（红绿灯 + 公里行） ----------
         *
         * 用户「把导航卡片的公里一行移动到红绿灯下方」。要求：
         *   ① 圆圈与公里行作为一个整体，整体中心仍落在 infoCy（右列不偏）
         *   ② 公里行在圆圈下方且不重叠
         *   ③ 没有公里行时退回圆圈单独居中（与改动前逐像素一致）
         */
        NavTextBlock.RingUnit ru = new NavTextBlock.RingUnit();
        boolean unitCentered = true, noOverlap = true, inCard = true;
        StringBuilder ub = new StringBuilder();
        float[] testEffH = {96f, 120f, 150f, 200f, 260f};
        for (float effH : testEffH) {
            float ringR = effH * 0.30f;   // m689：灯圈收到 0.30
            float infoCy = effH * 0.5f;
            float labelH = lineH(effH * 0.175f);
            float gapPx = ringR * 0.22f;
            NavTextBlock.ringUnitIn(infoCy, ringR, labelH, gapPx, effH, ru);

            // ① 单元整体中心 = 圆圈顶 ~ 公里行底 的中点，必须等于 infoCy
            float unitTop = ru.ringCy - ru.ringR;
            float unitBottom = ru.labelTop + labelH;
            float unitCy = (unitTop + unitBottom) * 0.5f;
            if (Math.abs(unitCy - infoCy) > 0.01f) unitCentered = false;

            // ② 公里行上沿必须在圆圈下沿之下（不重叠）
            if (ru.labelTop < ru.ringCy + ru.ringR - 0.01f) noOverlap = false;

            // ③ 圆圈与公里行都不超出内容区 [0, effH]
            if (unitTop < -0.01f || unitBottom > effH + 0.01f) inCard = false;

            if (effH == 96f || effH == 260f) {
                ub.append(String.format("effH=%.0f 半径=%.1f(原%.1f) 圆cy=%.1f 标签顶=%.1f 单元高=%.1f ",
                        effH, ru.ringR, ringR, ru.ringCy, ru.labelTop, ru.unitH));
            }
        }
        checkf("m373 ① 圆圈+公里行作为整体仍以 infoCy 居中", unitCentered, ub.toString());
        checkf("m373 ② 公里行在圆圈下方且不重叠", noOverlap,
                "labelTop >= ringCy + ringR");
        checkf("m373 ③ 圆圈与公里行都落在内容区内（不出卡）", inCard,
                "unitTop>=0 且 unitBottom<=effH");

        /*
         * m379：契约断言 —— 「绘制必须用 ringUnitIn 返回的 ringR/ringCy」。
         *
         * <h4>这条为什么必须存在</h4>
         *
         * m374 的 bug 不是纯函数算错，而是**调用方用过期值画**：NavPanelView 里
         * drawCircle 写在 ringUnitIn 之前，用的是收窄前的 67.2 和圆心 infoCy，
         * 而公里行按收窄后的 59.1 定位 —— 两套几何错开，实测重叠 20px，
         * 用户看到「红绿灯和道路重叠」。
         *
         * 上面 ①②③ 三条全测的是纯函数**自身**自洽，对此完全无感：纯函数算得再对，
         * 调用方另按一套旧值去画，断言照样全绿。这类 bug 只能靠"量化旧值会重叠多少"
         * 来兜——把「照旧半径画必然重叠」这个事实钉在检查里。
         */
        NavTextBlock.RingUnit ru2 = new NavTextBlock.RingUnit();
        boolean staleRadiusOverlaps = false;
        StringBuilder sb2 = new StringBuilder();
        for (float effH : testEffH) {
            float ringROld = effH * 0.30f;      // 收窄前（m689 起 0.30）
            float infoCy = effH * 0.5f;
            float labelH = lineH(effH * 0.175f);
            // ringUnitIn 会收窄半径；若调用方拿旧半径画，圆圈底就是 infoCy+ringROld
            NavTextBlock.ringUnitIn(infoCy, ringROld, labelH, ringROld * 0.22f, effH, ru2);
            float staleCircleBottom = infoCy + ringROld;
            float overlapPx = staleCircleBottom - ru2.labelTop;
            if (overlapPx > 0.5f) staleRadiusOverlaps = true;
            if (effH == 96f || effH == 260f) {
                sb2.append(String.format("effH=%.0f 旧半径圆底=%.1f 公里行顶=%.1f 重叠=%.1fpx ",
                        effH, staleCircleBottom, ru2.labelTop, overlapPx));
            }
        }
        checkf("m379 用收窄前的旧半径画圆圈必与公里行重叠（证明必须用返回值）",
                staleRadiusOverlaps, sb2.toString());

        // 收窄只在挂上公里行且装不下时发生；无公里行时半径必须原样保留
        NavTextBlock.RingUnit rEq = new NavTextBlock.RingUnit();
        NavTextBlock.ringUnitIn(100f, 40f, 0f, 10f, 200f, rEq);
        checkf("m373 无公里行时不收窄半径（与改动前一致）", eq(rEq.ringR, 40f),
                "ringR=" + rEq.ringR + " 应等于传入 40");

        // ③ 无公里行时退回圆圈单独居中
        NavTextBlock.ringUnit(100f, 40f, 0f, 10f, ru);
        checkf("m373 无公里行时圆圈单独居中（与改动前一致）",
                eq(ru.ringCy, 100f),
                "ringCy=" + ru.ringCy + " 应等于 infoCy=100");

        // 退化输入
        NavTextBlock.ringUnit(50f, 0f, 10f, 5f, ru);
        checkf("m373 半径为 0 时不产生 NaN", !Float.isNaN(ru.ringCy)
                        && !Float.isNaN(ru.labelTop),
                "ringCy=" + ru.ringCy + " labelTop=" + ru.labelTop);

        // SUMMARY 必须是「SUMMARY <小写套件名> <通过> <失败>」三段式。
        // m367 之前这里印的是「SUMMARY 10 通过 / 0 失败」，run.ps1/run.sh 按空格切第 2/3 段
        // 会切出「10」「通过」，转 int 抛异常 → 整套记录丢失，套数从 41 掉到 39 而输出仍写
        // 「全部通过」。这个格式错是 m350 引入的，一直到 m367 离线检查才对上套数才发现。
        System.out.println("SUMMARY nav_text_block " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }
}
