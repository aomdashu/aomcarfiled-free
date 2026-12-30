import cn.aomcarfiled.data.NavColumnReflow;

/**
 * m420：导航卡占位后整列重排的几何回归。
 *
 * <p>用户需求「导航卡出现时，时间小卡保留内容，减少音乐卡高度」。
 * 断言锚在需求上，不锚当前实现常数：
 *   ① 空间守恒（总高严格等于可分配空间，不溢出列底）
 *   ② 时间卡作宿主时日历不丢（净高 ≥ 88dp）
 *   ③ 音乐卡承担主要缩减（时间卡缩减量 < 音乐卡缩减量）
 *   ④ 任何卡不被压成负高
 */
public class NavColumnReflowCheck {
    private static int passed, failed;

    private static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (ok) passed++; else failed++;
    }

    // 实测口径（模拟器 1.75 密度）：PAD 8dp=14px、缝 4dp=7px
    private static final int PAD = 14;
    private static final int GAP = 7;
    private static final int MINI_DATE_MIN = 154;      // 88dp
    private static final int TIME_FLOOR = MINI_DATE_MIN + PAD * 2;   // 182
    private static final int MEDIA_SQUEEZE = 98 + PAD * 2;           // 56dp + PAD*2 = 126

    private static int sum(int[] a) {
        int s = 0;
        for (int v : a) s += v;
        return s;
    }

    public static void main(String[] args) {
        // 实测 split 右栏：577px，时间 350 + 音乐 220
        int top = 0, bottom = 577;
        int navH = 168;                       // 96dp
        int need = navH + GAP;

        // ---------- ① 时间卡作宿主、音乐卡让位 ----------
        int[] orig = {350, 220};
        int[] floor = {TIME_FLOOR, MEDIA_SQUEEZE};
        int[] out = NavColumnReflow.reflow(orig, floor, top, bottom, need, GAP);

        check("两卡列返回两卡", out.length == 2);
        check("空间守恒：新总高 = 列高 − 导航卡 − 两缝",
                sum(out) == (bottom - top) - need - GAP * 2);
        check("时间卡净高不低于 88dp（日历不丢）", out[0] - PAD * 2 >= MINI_DATE_MIN);
        check("音乐卡掉到小卡档但未收起", out[1] >= MEDIA_SQUEEZE);
        check("音乐卡缩减量 ≤ 时间卡缩减量（音乐卡承担主要缩减）",
                (orig[1] - out[1]) >= (orig[0] - out[0]));
        check("无负高", out[0] > 0 && out[1] > 0);

        // ---------- ② 导航卡拖到最大：两侧都到结构下限 ----------
        int room = NavColumnReflow.columnRoom(orig, floor, top, bottom, GAP);
        /*
         * columnRoom 的语义是「导航卡**净高**上限」：它已经按 k 条缝扣过。
         * 所以拖到最大时 navH = room，reflow 的 need = room + 一条缝（导航卡
         * 与首卡之间那条），可分配空间随之定死。守恒式直接照 reflow 的定义写。
         */
        int maxNavH = room;
        int maxNeed = maxNavH + GAP;
        int[] outMax = NavColumnReflow.reflow(orig, floor, top, bottom, maxNeed, GAP);
        int maxAvail = (bottom - top) - maxNeed - GAP * 2;
        check("拖到最大也守恒（两卡吃满可分配空间）", sum(outMax) == maxAvail);
        check("拖到最大时时间卡仍 ≥ 88dp 净高", outMax[0] - PAD * 2 >= MINI_DATE_MIN);
        check("拖到最大时音乐卡仍在结构下限", outMax[1] >= MEDIA_SQUEEZE);
        // columnRoom 返回导航卡净高上限，扣 (k+1) 条缝
        check("可让量 = 列高 − 各卡下限 − (k+1) 条缝",
                room == (bottom - top) - sum(floor) - GAP * 3);

        // ---------- ③ 三个边界：零缺口、刚好够、缺口超量 ----------
        int[] noDeficit = NavColumnReflow.reflow(new int[]{100, 100}, new int[]{80, 80},
                0, 300, 20, 7);
        check("列宽敞时原高不动", noDeficit[0] == 100 || noDeficit.length == 0);

        // 列高恰好 = 各卡下限 + 导航卡 + 两缝 → 无需任何缩减
        int tightCol = 182 + 126 + 175 + GAP * 2;
        int[] exactly = NavColumnReflow.reflow(new int[]{182, 126}, new int[]{182, 126},
                0, tightCol, 175, GAP);
        check("刚好到下限时无缩减", exactly.length == 2
                && exactly[0] == 182 && exactly[1] == 126);

        // 可分配空间 ≤ 0（列高不够导航卡 + k 条缝）→ 返回空，调用方整卡不出
        int tinyCol = need + GAP * 2;          // 恰好 avail == 0
        int[] over = NavColumnReflow.reflow(new int[]{350, 220}, new int[]{TIME_FLOOR, MEDIA_SQUEEZE},
                0, tinyCol, need, GAP);
        check("装不下时返回空（调用方整卡不出）", over.length == 0);

        // ---------- ④ 单卡列（map_time）：无伙伴卡 ----------
        int[] solo = NavColumnReflow.reflow(new int[]{577}, new int[]{TIME_FLOOR},
                0, 577, need, GAP);
        check("单卡列守恒", solo.length == 1
                && solo[0] == 577 - need - GAP);
        check("单卡列时间卡远高于 88dp", solo.length == 1 && solo[0] - PAD * 2 > MINI_DATE_MIN);

        // ---------- ⑤ 入参防御 ----------
        check("空入参返回空", NavColumnReflow.reflow(null, null, 0, 100, 10, 7).length == 0);
        check("长度不一致返回空",
                NavColumnReflow.reflow(new int[]{100, 100}, new int[]{80}, 0, 300, 20, 7).length == 0);
        check("负缺口不产生负高",
                NavColumnReflow.reflow(new int[]{10, 10}, new int[]{0, 0}, 0, 30, 50, 7).length == 0);

        // ---------- ⑥ m500：导航态「下限之上按权重分配」----------
        int[] wOrigA = {350, 220};
        int[] wFloor = {TIME_FLOOR, MEDIA_SQUEEZE};
        int[] wA = NavColumnReflow.reflowWeighted(wOrigA, wFloor, top, bottom, need, GAP);
        check("m500 加权重排空间守恒",
                wA.length == 2 && sum(wA) == (bottom - top) - need - GAP * 2);
        check("m500 加权重排两卡都不低于下限",
                wA.length == 2 && wA[0] >= TIME_FLOOR && wA[1] >= MEDIA_SQUEEZE);
        // 拖动让时间卡 orig 变高、音乐卡变矮，加权结果应跟着变（旧 reflow 恒定）。
        int[] wOrigB = {280, 290};
        int[] wB = NavColumnReflow.reflowWeighted(wOrigB, wFloor, top, bottom, need, GAP);
        check("m500 权重改变时结果跟着变（不再是常数）",
                wB.length == 2 && wB[0] != wA[0] && wB[1] != wA[1]);
        check("m500 orig 时间更高则结果时间也更高",
                wB.length == 2 && wA[0] > wB[0]);
        // 余量不够时退回旧策略，仍保两卡。
        int[] wTight = NavColumnReflow.reflowWeighted(new int[]{100, 100}, new int[]{80, 80},
                0, 120, 20, 7);
        check("m500 无余量时不产生负高",
                wTight.length == 2 && wTight[0] > 0 && wTight[1] > 0);

        /*
         * m687（用户「导航模式下，音乐卡默认足够显示一行歌词」）：
         * 未拖过两卡权重时，导航默认权重必须让音乐卡净高 ≥172dp（一行 16sp 歌词），
         * 时间卡仍保住表盘门槛（净高 ≥106dp）。按实测列高 710px、导航占位 147px、
         * 两卡两缝 14px、PAD 8dp=14px 模拟。
         */
        check("m687 默认导航权重与卡序一致",
                NavColumnReflow.defaultNavWeights(new String[]{"time", "media"}) != null
                        && NavColumnReflow.defaultNavWeights(new String[]{"time", "media"})[0] == 0.395f
                        && NavColumnReflow.defaultNavWeights(new String[]{"time", "media"})[1] == 0.605f
                        && NavColumnReflow.defaultNavWeights(new String[]{"media", "time"})[0] == 0.605f
                        && NavColumnReflow.defaultNavWeights(new String[]{"time", "sys"}) == null);
        // 实测导航态列：列 710px（5..715 实测）、导航占位 147px（80dp nav + 4dp 缝）、
        // 两卡间两缝 14px；可分配 = 710-147-14 = 549px。默认权重 0.395/0.605：
        // 时间槽 217px、音乐槽 332px，扣掉各自上下 PAD 14px 后净高 = 音乐 173.7dp（≥172）、
        // 时间 108dp（保住表盘档）。
        int[] flW = {140, 231};
        int[] weightedW = {Math.round(549 * 0.395f), Math.round(549 * 0.605f)};
        int[] outW = NavColumnReflow.reflowWeighted(weightedW, flW, 0, 710, 147, 7);
        check("m687 导航默认两卡：音乐净高 ≥172dp 且时间净高 ≥106dp",
                outW.length == 2
                        && outW[1] - 28 >= Math.round(172f * 1.75f)
                        && outW[0] - 28 >= Math.round(106f * 1.75f));

        System.out.println("SUMMARY navcolumnreflow " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }
}
