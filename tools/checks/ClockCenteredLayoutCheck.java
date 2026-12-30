import cn.aomcarfiled.data.ClockCenteredLayout;
import cn.aomcarfiled.data.TimeCardSizing;

/**
 * m443：数字时间档**居中排法**的离线断言（纯 Java，不挂 android.jar）。
 *
 * <h4>这一套在守什么</h4>
 *
 * 用户「第一个样式我需要居中数字时间」。居中本身简单，但它依赖三个数：
 * 墨迹高、可用带高、以及"带里还剩多少给日期"。这三个数一旦错位，
 * 失效方式都是**看着差不多、其实偏了几像素到几十像素**：
 *
 * <ul>
 *   <li>按整卡居中（而不是按"日期行以上那一带"）→ 整组往下沉，上半截空一块，
 *       看着仍像时间偏上；</li>
 *   <li>区间比墨迹还小时不兜底 → 墨迹被推到卡外，时间整块看不见；</li>
 *   <li>用字体框（ascent/descent）而不是墨迹（cap）居中 → 偏下，这是本工程
 *       反复踩过的坑（m313/m345 都记着）。</li>
 * </ul>
 *
 * 这些在装机截图里靠肉眼几乎判断不了"到底居中没居中"，所以按数值断言。
 */
public class ClockCenteredLayoutCheck {

    private static int failed = 0;
    private static int passed = 0;

    private static void check(String name, boolean ok) {
        if (ok) {
            passed++;
            System.out.println("PASS " + name);
        } else {
            failed++;
            System.out.println("FAIL " + name);
        }
    }

    private static boolean near(float a, float b) {
        return Math.abs(a - b) < 0.01f;
    }

    public static void main(String[] args) {
        /*
         * ---- ① 核心语义：墨迹顶端落在可用带的中轴上 ----
         *
         * 定义：给定可用带高 bandH、墨迹高 inkH、以及 View 内墨迹顶端 inkTop，
         * 返回的平移量应让墨迹顶端最终位于 (bandH - inkH) / 2。
         * 断言直接换算成"墨迹顶端的落点"，而不是断言公式本身 —— 公式一改就得重算，
         * 落点才是真正要守的视觉结果。
         */
        float inkTop = 40f, inkH = 100f, bandH = 300f;
        float ty = ClockCenteredLayout.clockTranslationY(inkTop, inkH, bandH);
        float inkTopAfter = inkTop + ty;
        check("墨迹顶端落在可用带中轴（300 带 / 100 墨迹 → 100）",
                near(inkTopAfter, (bandH - inkH) / 2f));
        check("居中后墨迹底端也对称留白",
                near((bandH - (inkTopAfter + inkH)), inkTopAfter));

        // 换一组不成整数的值，防止实现里藏着"只对偶数成立"的取整
        ty = ClockCenteredLayout.clockTranslationY(37f, 91f, 253f);
        check("非整数值也严格居中（37/91/253）",
                near(37f + ty, (253f - 91f) / 2f));

        /*
         * ---- ② 区间比墨迹还小时必须贴顶兜底 ----
         *
         * 卡被压得极狠时出现过 bandH < inkH。此时若仍套居中公式，
         * (bandH - inkH)/2 是负数，墨迹会被往上推、顶端跑出卡外 ——
         * 时间整块看不见，比"不居中"严重得多。
         *
         * 兜底口径是本工程一贯的「宁可整块不显示也不要半截被裁」的反面：
         * 时间优先完整，所以贴顶（墨迹顶对齐到 0），溢出的部分落到日期行那一侧。
         */
        float tiny = ClockCenteredLayout.clockTranslationY(40f, 200f, 120f);
        check("区间小于墨迹时贴顶（墨迹顶落在 0，不往上推）", near(40f + tiny, 0f));
        // 刚相等时仍走居中（居中结果恰好也是贴顶），不能出现跳变
        float exact = ClockCenteredLayout.clockTranslationY(20f, 100f, 100f);
        check("区间恰好等于墨迹时居中与贴顶重合（无跳变）", near(20f + exact, 0f));

        /*
         * ---- ③ 退化输入不得产生 NaN / 负高度 ----
         *
         * 墨迹高传负值（画笔尚未测量时会有）→ 当成 0，不能让整块 NaN 传进
         * setTranslationY（View 会静默按 0 处理，看起来像"没生效"）。
         */
        float neg = ClockCenteredLayout.clockTranslationY(10f, -50f, 100f);
        check("墨迹高为负时按 0 处理（不产生 NaN/Infinity）",
                !Float.isNaN(neg) && !Float.isInfinite(neg) && near(10f + neg, 50f));

        /*
         * ---- ④ 宽度口径：居中必须以"盒宽 = 卡宽"为前提 ----
         *
         * 数字档原来是卡宽 ×0.68（为右侧天气列让位）。盒子若只占左边 68%，
         * 即使 ClockWidget 在盒内居中，视觉中心也落在卡宽的 34% 处，不是 50%。
         */
        int cardW = 400;
        float sidePad = 3.5f;
        float w = ClockCenteredLayout.clockWidth(cardW, sidePad);
        check("时钟盒宽 = 卡宽 − 两侧留白", near(w, cardW - sidePad * 2f));
        check("时钟盒左边距 = 侧留白（与宽度配对，居中点才在卡中轴）",
                near(ClockCenteredLayout.clockLeft(sidePad) + w / 2f, cardW / 2f));
        check("卡宽过窄时盒宽不小于 0（不产生负 LayoutParams）",
                ClockCenteredLayout.clockWidth(4, 3.5f) == 0f);
        check("侧留白为负时按 0 处理",
                near(ClockCenteredLayout.clockLeft(-10f), 0f));

        /*
         * ---- ⑤ 与真实几何对齐：可用带必须真的给得出位置 ----
         *
         * 用 TimeCardSizing 在目标机典型尺寸（231dp 宽 / 校准密度 1.75）现算，
         * 断言「净高 − 日期行 − 间距」这个带在标准卡上足够放下墨迹。
         * 若哪天门槛调整导致带变负，居中会退化成贴顶 —— 这条会提前变红。
         */
        float d = 1.75f;
        float[] heights = {64f, 100f, 148f, 200f, 260f};
        boolean allBandsSane = true;
        for (float hd : heights) {
            TimeCardSizing.Result r = new TimeCardSizing.Result();
            TimeCardSizing.compute(231f * d, hd * d, d, false, false,
                    cn.aomcarfiled.data.ClockStyle.DIGITAL, r);
            float band = r.clockHeight - r.navSpace - r.summaryHeight
                    - TimeCardSizing.DATE_FOLLOW_GAP_DP * d;
            // 带必须为正（否则任何居中都是贴顶），且不超过时钟盒本身
            if (band <= 0f || band > r.clockHeight + 0.5f) allBandsSane = false;
        }
        check("64~260dp 各档的可用带都为正且不超过时钟盒（居中不会退化为贴顶）",
                allBandsSane);

        /*
         * ---- ⑥ 摘要行同一条件：日期行有高度且不透明 ----
         *
         * 数字档现在也画居中摘要。判据不能在这里另写一遍阈值，
         * 否则与 TimeCardSizing 的 alpha/height 计算漂移。
         */
        check("摘要行有高且不透明时才画", ClockCenteredLayout.showCenteredSummary(38f, 1f));
        check("高度为 0 时不画", !ClockCenteredLayout.showCenteredSummary(0f, 1f));
        check("alpha 为 0 时不画", !ClockCenteredLayout.showCenteredSummary(38f, 0f));

        System.out.println("SUMMARY clock_centered_layout " + passed + " " + failed);
        if (failed != 0) System.exit(1);
    }
}
