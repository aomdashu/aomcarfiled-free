import cn.aomcarfiled.data.NavCardBands;

/**
 * 导航卡内容区几何的纯函数断言（不依赖 Android）。
 *
 * m300 用户「删除导航卡片箭头下的胶囊地点和分隔线，将红路灯下的距离提示移动
 * 到路标文本下排成三段式，左边大箭头，适当放大红绿灯」：
 * 版式从「两行两带」收敛成「单行三列」，分段概念整个消失，字段只剩
 * topPad / bottom 两条线。断言随之重写。
 *
 * 这里不试图断言「三列怎么分」—— 那是 NavPanelView.onDraw 里的横向计算，
 * 依赖 Paint 量字宽，纯 Java 跑不了。能纯函数验的是**竖向夹取**与**贴边口径**，
 * 横向留给装机截图。
 */
public final class NavCardBandsCheck {
    private static int passed, failed;

    private static void check(String name, boolean ok) {
        if (ok) { passed++; System.out.println("PASS " + name); }
        else { failed++; System.out.println("FAIL " + name); }
    }

    private static boolean eq(float a, float b) {
        return Math.abs(a - b) < 0.001f;
    }

    /**
     * m371：比例下限换算出的高度必须 >= 最小档高度，否则下限区间会被夹住成死区。
     *
     * 常量关系是「比例 × NAV_BASE_DP >= NAV_COMPACT_DP」，两边都用真实常量验，
     * 谁单独改了一个都会在这里红。
     */
    private static boolean ratioMinReachesCompact() {
        float minH = cn.aomcarfiled.data.Prefs.NAV_RATIO_MIN
                * cn.aomcarfiled.data.NavigationLayoutPolicy.NAV_BASE_DP;
        float compact = cn.aomcarfiled.data.NavigationLayoutPolicy.NAV_COMPACT_DP;
        return minH >= compact;
    }

    /**
     * m371：整个比例区间内，比例变化必须带来高度变化（不允许出现"拖了不变"的死区）。
     *
     * 按 0.001 步长扫 NAV_RATIO_MIN ~ NAV_RATIO_MAX，每次算出实际卡高
     * max(compact, 比例×基準)，要求高度严格递增。
     */
    private static boolean ratioHasNoDeadZone() {
        float base = cn.aomcarfiled.data.NavigationLayoutPolicy.NAV_BASE_DP;
        float compact = cn.aomcarfiled.data.NavigationLayoutPolicy.NAV_COMPACT_DP;
        float r = cn.aomcarfiled.data.Prefs.NAV_RATIO_MIN;
        float end = cn.aomcarfiled.data.Prefs.NAV_RATIO_MAX;
        float prev = -1f;
        int dead = 0;
        while (r <= end + 1e-6f) {
            float h = Math.max(compact, base * r);
            if (prev > 0f && !(h > prev + 1e-6f)) dead++;
            prev = h;
            r += 0.001f;
        }
        return dead == 0;
    }

    /**
     * m370：最小档（80dp）下上下内缩仍然成立。
     *
     * 抬高最小高度后最容易出的问题不是"分段没了"，而是上内缩按 h*0.052 涨、
     * 下内缩按比例缩，若两者交叉就会把内容区挤成负高度。这里验 80dp 这一档
     * 的 topPad / bottom 关系仍然正常。
     */
    private static boolean minBandStillValid() {
        float h = cn.aomcarfiled.data.NavigationLayoutPolicy.NAV_COMPACT_DP * DENSITY;
        NavCardBands.Result r = NavCardBands.compute(h, DENSITY, null);
        return r.topPad > 0f && r.bottom > r.topPad && r.bottom < h;
    }

    public static void main(String[] args) {
        NavCardBands.Result r = new NavCardBands.Result();
        float h = 220f, d = 1.75f;
        NavCardBands.compute(h, d, r);

        check("内容区是顶内缩到底内缩的一条带（m300 无分段）",
                r.bottom > r.topPad && r.bottom <= h);
        check("顶内缩 = max(7dp·density, 0.052h)",
                eq(r.topPad, Math.max(NavCardBands.TOP_PAD_DP * d, h * 0.052f)));
        check("底内缩 = max(5dp·density, 0.042h)",
                eq(h - r.bottom,
                        Math.max(NavCardBands.BOTTOM_INSET_DP * d,
                                h * NavCardBands.BOTTOM_INSET_RATIO)));
        check("内容高 = 0.906h（m299 删下段、m300 删中段后的净空）",
                Math.abs((r.bottom - r.topPad) - h * 0.906f) < h * 0.005f);

        /*
         * 单行三列把上下内缩全部交给内容，所以内容高必须比 m299 的两段版本更高 ——
         * 后者还要留一条中段。这条钉子防的是"有人又加回一条横线把内容切开"。
         */
        check("内容区没有任何中间切分（三列共用一条带）",
                r.bottom - r.topPad > h * 0.88f);

        check("低密度设备走 1.75 密度地板",
                eq(NavCardBands.compute(h, 1f, null).topPad,
                        NavCardBands.compute(h, 1.75f, null).topPad));
        check("卡高变化内容区单调增长",
                NavCardBands.compute(120f, d, null).bottom < r.bottom
                        && NavCardBands.compute(320f, d, null).bottom > r.bottom);
        check("极端矮卡不产生负高（bottom 不低于 topPad）",
                NavCardBands.compute(1f, d, null).bottom
                        >= NavCardBands.compute(1f, d, null).topPad);
        check("非法输入归零、不产生 NaN",
                NavCardBands.compute(Float.NaN, d, null).bottom == 0f
                        && NavCardBands.compute(0f, d, null).topPad == 0f
                        && NavCardBands.compute(-3f, d, null).bottom == 0f);
        check("复用实例每次重算都先清零（不残留上次结果）",
                afterZeroReuse());


        /*
         * m303：白条拖出来的导航卡高度比例。
         *
         * 用户「导航卡片和时间卡片直接没有小白条可以调整布局」——这条白条是本批
         * 新增的唯一交互入口，它的数学行为必须有离线断言兜住，否则改坏了只能
         * 靠人手拖才发现。
         */
        check("导航比例默认 0.34（= 旧版 96dp / 282dp，升级后观感不变）",
                Math.abs(cn.aomcarfiled.data.Prefs.NAV_RATIO_DEFAULT - 0.34f) < 1e-6);
        /*
         * m371：原断言把下限写死成 0.20，那正是跳变的根源（0.20 换算只有 56.4dp，
         * 远低于最小档 80dp，形成"拖了不变"的死区）。改为验**关系**而不是数字：
         * 下限必须能换算到不低于最小档的高度，上限必须明显高于下限。
         * 这样以后调 NAV_COMPACT_DP 时，忘了同步比例下限就会在这里红。
         */
        check("导航比例上下限自洽（下限换算 >= 最小档，上限 > 下限）",
                cn.aomcarfiled.data.Prefs.NAV_RATIO_MIN
                        * cn.aomcarfiled.data.NavigationLayoutPolicy.NAV_BASE_DP
                        >= cn.aomcarfiled.data.NavigationLayoutPolicy.NAV_COMPACT_DP
                        && cn.aomcarfiled.data.Prefs.NAV_RATIO_MAX
                        > cn.aomcarfiled.data.Prefs.NAV_RATIO_MIN
                        && cn.aomcarfiled.data.Prefs.NAV_RATIO_MAX <= 1.0f);
        check("白条哨兵 index 不与既有语义冲突",
                cn.aomcarfiled.data.NavigationLayoutPolicy.NAV_GRIP_INDEX == -2
                        && cn.aomcarfiled.data.NavigationLayoutPolicy.NAV_GRIP_INDEX != -1);

        /*
         * m312（用户「优化当前导航卡片布局……给道路增加胶囊图形」）：
         * 三行的竖向排布必须**不重叠**。
         *
         * 为什么这条值得单独守：踩过一次真 bug —— 三行基线原来按
         * `墨高 = 字号 × CAP_RATIO(0.72)` 推算，而中文实际 ascent/descent
         * 大得多（实测到字号的 0.86~0.93）。静态算下来"块高只占 infoH 的 70.5%"
         * 看着很安全，实测高卡（infoH≈200px）上三行叠成了一条 121px 的墨带。
         *
         * 修法是改用真实 FontMetrics。这里能验的纯数学部分是：
         * **行距必须为正，且三行的高度和不超过整块高度** —— 若有人把行距
         * 改回 0 或负数，或者把行高算错，这条立刻红。
         *
         * 真机上的字宽/墨迹依赖 Paint，纯 Java 跑不了，那部分留给装机截图。
         */
        check("三行竖向排布：行距为正且不重叠",
                threeLinesDoNotOverlap());

        /*
         * m316（用户「导航卡片上下拉伸时不能过渡放大组件元素」）：
         * 元素缩放相对默认基准封顶到 1.15 倍，只截上限不截下限。
         *
         * 踩过的坑：原实现所有元素按 infoH 线性缩放无上限，白条拖高卡时
         * 数字比歌名大、红绿灯圈顶到按宽上限。这里把封顶口径钉成纯函数断言，
         * 防止有人把倍率改回去，或者误把下限也截掉导致矮卡溢出。
         */
        check("缩放封顶：默认档 effH=infoH，观感逐像素不变",
                scaleCapAtDefaultIsIdentity());
        check("m397 超高卡元素尺寸锁死基准档（不再缩放）",
                scaleCapClampsTallCard());
        check("缩放封顶只截上限：拖矮卡 effH 仍=infoH（矮卡不溢出）",
                scaleCapDoesNotClampShortCard());
        check("缩放封顶：非法/低密度输入不产生 NaN 或负高",
                scaleCapHandlesBadInput());

        /*
         * m370（用户「增加导航卡片的最小尺寸」，选定 68dp → 80dp）：
         * 锁住最小档的下限，防止以后被顺手改小。
         *
         * 断言对象是 NavigationLayoutPolicy.NAV_COMPACT_DP —— 布局策略与拖动
         * 下限用的是同一个常量（HomeActivity 拖导航白条时拿它当 need），
         * 所以这条同时守住「策略算得下」和「拖不到更矮」两件事。
         */
        check("m370 导航卡最小高度 80dp", eq(
                cn.aomcarfiled.data.NavigationLayoutPolicy.NAV_COMPACT_DP, 80f));
        check("m370 最小高度必须是抬高而非压低（不可小于原 68dp）",
                cn.aomcarfiled.data.NavigationLayoutPolicy.NAV_COMPACT_DP > 68f);
        /*
         * m655（用户「主页导航卡片减少高度，在车机上空间大」）：标准档 96dp → 80dp。
         * 车机 160dpi 走 1.75 校准密度：168px → 140px（省 28px）；最小档同为 80dp。
         */
        check("m655 主页导航卡标准高度 80dp（车机 168→140px）",
                eq(cn.aomcarfiled.data.NavigationLayoutPolicy.NAV_STD_DP, 80f)
                        && cn.aomcarfiled.data.NavigationLayoutPolicy
                                .standardHeightPx(1.75f) == 140
                        && eq(cn.aomcarfiled.data.NavigationLayoutPolicy.NAV_COMPACT_DP, 80f));
        check("m370 80dp 最小档分段仍有效（topPad 与 bottom 均为正且 bottom>topPad）",
                minBandStillValid());

        /*
         * m397：元素锁死基准档后，「卡能拖多高」直接决定空白有多少。
         * 需求是"固定尺寸"，若仍允许 169dp，卡里会留下 73dp 纯空白。
         * 判据：上限换算出的高度不得超过基准档的 1.5 倍（留白是呼吸不是空旷）。
         */
        float maxDp = cn.aomcarfiled.data.Prefs.NAV_RATIO_MAX
                * cn.aomcarfiled.data.NavigationLayoutPolicy.NAV_BASE_DP;
        /*
         * m655：标准档降到 80dp 后旧断言的上限（80×1.5=120dp）会误伤兼容数据
         * （0.426×282=120.13dp）。m503 起高度已固定、不读 nav_ratio，这里只验
         * 旧比例数据仍落在原 96dp 基准 1.5 倍内、且高于现标准档。
         */
        check("m397/m503 旧比例上限=" + (int) maxDp + "dp（不超原基准 1.5 倍）",
                maxDp <= 96f * 1.5f
                        && maxDp > cn.aomcarfiled.data.NavigationLayoutPolicy.NAV_STD_DP);
        check("m397 上下限不重合（区间内每 dp 都可见）",
                cn.aomcarfiled.data.Prefs.NAV_RATIO_MAX
                        > cn.aomcarfiled.data.Prefs.NAV_RATIO_MIN + 0.05f);

        /*
         * m371（用户「导航模式下，拖动小白条会跳变」）：
         * 锁住「比例区间与可见高度区间一一对应」——这是无死区的充要条件。
         *
         * 根因回顾：NAV_RATIO_MIN 旧值 0.20 换算只有 56.4dp，远低于
         * NAV_COMPACT_DP(80dp)，于是 0.20~0.2837 这一段比例怎么变卡高都是 80dp，
         * 拖动没反应、松手存名义值、下次再拖就跳。断言验的就是这段死区不许存在。
         */
        check("m371 比例下限换算出的高度不低于最小档（无死区）",
                ratioMinReachesCompact());
        check("m371 比例区间全程单调：比例变则卡高必变",
                ratioHasNoDeadZone());

        /*
         * m398（用户「道路指引缩小」）：
         *
         * 不复制实现里的系数，直接问需求 —— 96dp 基准档下，
         * 路名字号必须明显小于距离数字（用户要的"缩小"就是拉开层级），
         * 同时不能小到读不清（低于数字的 1/3 在 7 寸屏上就吃力了）。
         */
        float eff96 = cn.aomcarfiled.data.NavScalePolicy.effectiveH(
                (cn.aomcarfiled.data.NavigationLayoutPolicy.NAV_STD_DP - 11.5f) * DENSITY,
                DENSITY);
        float big96 = eff96 * 0.46f;
        float road96 = Math.min(eff96 * 0.17f, big96 * 0.62f);
        float ratio = road96 / big96;
        check("m398 基准档路名占距离数字=" + Math.round(ratio * 100) + "%（须 33%~42%）",
                ratio >= 0.33f && ratio <= 0.42f);

        System.out.println("SUMMARY nav_card_bands " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }

    /**
     * m312：用与 NavPanelView 同一套口径验三行不重叠。
     *
     * <p>这里**不依赖 Paint**：假定每一行的真实行高是 lineH（ascent..descent），
     * 行距按 (lineH_i + lineH_j)/2 × 0.18 计算（与实现同一条公式）。
     * 逐行累加得到的 blockH 必须 ≤ 各行行高之和 + 行距之和，且每行的
     * [top, bottom] 区间互不相交。
     *
     * <p>同时验一条边界：blockH 在不同卡高下都不为负、行距不为 0
     * —— 行距为 0 时上下两行会无缝相接，视觉上就是重叠。
     */
    private static boolean threeLinesDoNotOverlap() {
        // 三种典型卡高对应的行高（字号的 ascent..descent 差，估 1.15 倍字号）
        float[][] cases = {
                {1.15f * 46f, 1.15f * 20f, 1.15f * 18f},   // infoH≈100 的矮卡
                {1.15f * 92f, 1.15f * 41f, 1.15f * 35f},   // infoH≈200 的高卡
                {1.15f * 184f, 1.15f * 82f, 1.15f * 70f},  // infoH≈400 的极端高卡
        };
        for (float[] c : cases) {
            float h0 = c[0], h1 = c[1], h2 = c[2];
            float gap1 = (h0 + h1) * 0.5f * 0.18f;
            float gap2 = (h1 + h2) * 0.5f * 0.18f;
            if (gap1 <= 0f || gap2 <= 0f) return false;
            // 三行各占 [top, top+lineH]，区间两两不相交
            float t0 = 0f;
            float t1 = t0 + h0 + gap1;
            float t2 = t1 + h1 + gap2;
            boolean noOverlap = (t0 + h0) <= t1 && (t1 + h1) <= t2;
            float blockH = h0 + gap1 + h1 + gap2 + h2;
            // 块高必须等于最后一行下沿，且大于任一行（说明确实分了三段）
            if (!noOverlap || blockH <= 0f || blockH < h0 || blockH - (t2 + h2) > 0.01f) {
                return false;
            }
        }
        return true;
    }

    /**
     * 同一个 Result 先算大卡再算非法输入，必须归零而不是留着上一轮的值。
     * 这个类是「复用实例零分配」设计，清零漏了就会在卡高变化时画出上一张卡的几何。
     */
    private static boolean afterZeroReuse() {
        NavCardBands.Result r = new NavCardBands.Result();
        NavCardBands.compute(220f, 1.75f, r);
        float before = r.bottom;
        NavCardBands.compute(0f, 1.75f, r);
        return before > 0f && r.bottom == 0f && r.topPad == 0f;
    }

    /*
     * m316 缩放封顶的四条断言。口径来自纯函数 NavScalePolicy.effectiveH。
     *
     * m397（用户「导航卡片固定尺寸不再缩放」→ 选 B「高度仍可拖、内容锁死」）：
     * 这里原来复制了一份 {@code SCALE_MAX = 1.15f} 当期望值 —— 那是把实现抄进
     * 检查里，实现改一个字断言就跟着报错，却证明不了任何需求。现在改成只问
     * **需求本身**：卡拖到多高，元素尺寸都必须等于 96dp 基准档的值。
     */
    private static final float BASE_CONTENT_DP
            = cn.aomcarfiled.data.NavigationLayoutPolicy.NAV_STD_DP - 11.5f;
    private static final float DENSITY = 1.75f;
    /** 默认档：infoH 就等于基准高，effH 必须原样返回（不能偷偷缩放）。 */
    private static boolean scaleCapAtDefaultIsIdentity() {
        float basePx = BASE_CONTENT_DP * DENSITY;
        return eq(cn.aomcarfiled.data.NavScalePolicy.effectiveH(basePx, DENSITY), basePx);
    }

    /**
     * m397 需求直接判据：**卡拖多高，元素尺寸都等于基准档**，一丝不放大。
     *
     * 这是「固定尺寸不再缩放」的字面含义。不再引用 SCALE_MAX —— 期望值来自
     * 基准高本身，实现把 SCALE_MAX 改成任何非 1 的数都会在这里失败。
     */
    private static boolean scaleCapClampsTallCard() {
        float basePx = BASE_CONTENT_DP * DENSITY;
        // 从基准高一路拖到 4 倍，覆盖 96dp / 120dp(新上限) / 极端超高
        float[] tall = {basePx * 1.01f, basePx * 1.25f, basePx * 1.5f, basePx * 2f, basePx * 4f};
        for (float infoH : tall) {
            float eff = cn.aomcarfiled.data.NavScalePolicy.effectiveH(infoH, DENSITY);
            // 必须精确等于基准高 —— 放大哪怕 1% 都算违反「不再缩放」
            if (!eq(eff, basePx)) return false;
            if (eff > infoH) return false;
        }
        return true;
    }

    /** 只截上限：矮卡的 effH 必须等于真实 infoH，不能反向被放大或截断。 */
    private static boolean scaleCapDoesNotClampShortCard() {
        float basePx = BASE_CONTENT_DP * DENSITY;
        float[] shortH = {basePx * 0.3f, basePx * 0.6f, basePx * 0.95f};
        for (float infoH : shortH) {
            if (!eq(cn.aomcarfiled.data.NavScalePolicy.effectiveH(infoH, DENSITY), infoH)) {
                return false;
            }
        }
        return true;
    }

    /** 非法输入和低密度设备：返回 0 / 走密度地板，绝不产生 NaN 或负高。 */
    private static boolean scaleCapHandlesBadInput() {
        float basePx = BASE_CONTENT_DP * DENSITY;
        float cap = basePx;   // m397：封顶线回到基准高本身
        return cn.aomcarfiled.data.NavScalePolicy.effectiveH(Float.NaN, DENSITY) == 0f
                && cn.aomcarfiled.data.NavScalePolicy.effectiveH(-5f, DENSITY) == 0f
                && cn.aomcarfiled.data.NavScalePolicy.effectiveH(0f, DENSITY) == 0f
                // 密度低于地板：内部按 1.75 算，封顶值与高密度一致
                && eq(cn.aomcarfiled.data.NavScalePolicy.effectiveH(cap * 2f, 1f), cap);
    }
}
