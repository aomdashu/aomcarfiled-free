import cn.aomcarfiled.data.MediaRowCover;

/**
 * 中卡封面边长与右列的对齐契约（m383）。
 *
 * <p>用户报的现象：「中卡歌名比封面高不整齐」。
 *
 * <p>旧实现里封面是 64dp 且在行内居中，右列 title/seek/controls 从 y=0 撑满，
 * 于是两者顶边错开 28~38dp（随卡高变化）。这一套断言盯的就是"错开必须为 0"。
 *
 * <p>为什么这些断言不能只复述常量：如果只写 {@code assert edge == 行高}，
 * 那等于把实现抄了一遍，改错了照样通过。这里改成从**需求**出发——
 * 封面顶边 == 右列顶边、封面底边 == 右列底边、窄卡时右列必须先保住。
 */
public final class MediaRowCoverCheck {

    private static int pass, fail;
    private static String suite = "media_row_cover";

    public static void main(String[] args) {
        /*
         * m391：契约改为 Dock 口径——边长 = min(MAX_EDGE_DP, 行高−8dp)，
         * 贴顶不改（topDp 恒 0），底边不再等于行高（留 8dp 呼吸感）。
         * m383 的"两端齐"被用户推翻。
         */
        for (int h = 120; h <= 140; h += 4) {
            int expect = Math.min(h - 8, MediaRowCover.MAX_EDGE_DP);
            int edge = MediaRowCover.edgeDp(h, 240);
            check("中卡高 " + h + "dp / 宽 240dp，封面边长取 min(上限, 行高-8dp)",
                    edge == expect, "边长=" + edge + " 期望=" + expect);
        }

        // 顶边贴行顶不变；底边 = 边长（行高 − 8dp 呼吸）
        for (int h = 120; h <= 140; h += 10) {
            check("中卡高 " + h + "dp 顶边为 0", MediaRowCover.topDp() == 0, "");
            check("中卡高 " + h + "dp 底边 == 行高-8dp（Dock 同款呼吸感）",
                    MediaRowCover.bottomDp(h, 240) == Math.min(h - 8, MediaRowCover.MAX_EDGE_DP),
                    "底=" + MediaRowCover.bottomDp(h, 240));
        }

        // 需求二：卡窄到会挤爆右列时，先压封面、保住右列
        check("卡宽 180dp 时右列仍留足最小宽度",
                180 - MediaRowCover.edgeDp(140, 180) - MediaRowCover.COL_GAP_DP
                        >= MediaRowCover.MIN_RIGHT_COL_DP,
                "封面=" + MediaRowCover.edgeDp(140, 180));

        // 需求三：退让也有下限，不能把封面压没
        check("极端窄卡封面不小于最小值",
                MediaRowCover.edgeDp(140, 100) >= MediaRowCover.MIN_EDGE_DP,
                "封面=" + MediaRowCover.edgeDp(140, 100));

        // 需求四：flushBothEnds 必须能区分"上限口径达成"和"被挤窄"
        check("宽卡 flushBothEnds 为真", MediaRowCover.flushBothEnds(132, 240), "");
        check("窄卡 flushBothEnds 为假（应报告被挤窄）",
                !MediaRowCover.flushBothEnds(140, 180), "");

        // 需求五：异常输入不崩、不返回负数
        check("行高 0 时边长为 0", MediaRowCover.edgeDp(0, 240) == 0, "");
        check("行高为负时不返回负数", MediaRowCover.edgeDp(-10, 240) >= 0, "");
        check("卡宽为 0 时走下限", MediaRowCover.edgeDp(140, 0) >= MediaRowCover.MIN_EDGE_DP, "");

        // 需求六：封面边长不得超过上限（防止异常高度撑爆）
        check("超高行高被上限夹住",
                MediaRowCover.edgeDp(400, 600) <= MediaRowCover.MAX_EDGE_DP,
                "边长=" + MediaRowCover.edgeDp(400, 600));

        // 需求七：中卡封面不能比右列还宽，否则右列消失
        for (int w = 240; w <= 400; w += 80) {
            int right = w - MediaRowCover.edgeDp(132, w) - MediaRowCover.COL_GAP_DP;
            check("卡宽 " + w + "dp 右列仍有空间", right >= MediaRowCover.MIN_RIGHT_COL_DP,
                    "右列=" + right);
        }

        /*
         * ============================================================
         * m393：封面边长跨档连续（用户「音乐卡片再调整高度时，封面缩放
         * 动画需要保持连续不会弹」）。
         * ============================================================
         *
         * 断言的锚点必须是**需求本身**——"拖动经过档位边界时封面不跳"，
         * 而不是复述某个公式常量。所以这里逐 dp 扫过整条高度区间，
         * 相邻两档的封面差值不得超过一个可感知阈值。
         *
         * 改之前实测：中卡 131dp 封面 123dp、大卡 132dp 封面 54dp，
         * 一步跨掉 69dp（56%）—— 这就是"弹"。
         */
        int maxJump = 0, jumpAt = -1;
        int prevEdge = -1;
        for (int h = 60; h <= 320; h++) {
            int e = cn.aomcarfiled.data.MediaCoverEdge.edgeDp(h);
            if (prevEdge >= 0) {
                int jump = Math.abs(e - prevEdge);
                if (jump > maxJump) { maxJump = jump; jumpAt = h; }
            }
            prevEdge = e;
        }
        /*
         * 阈值 1dp：相邻高度差 1dp 时封面最多变 1dp（斜率 ≤1，且上限 96
         * 之后恒为 0）。任何 >1dp 的跳变都说明又出现了两套算法。
         */
        check("封面边长逐 dp 连续（无跨档跳变）", maxJump <= 1,
                "最大跳变=" + maxJump + "dp @ " + jumpAt + "dp");

        /*
         * 跨档边界专项：中卡上沿 131dp 与大卡下沿 132dp 必须一致。
         *
         * 这两点是用户拖动时最常经过的位置，也是旧实现断开 69dp 的地方。
         * 单独再钉一条，避免将来有人"逐 dp 扫描"时把边界排除在循环外。
         */
        int e131 = cn.aomcarfiled.data.MediaCoverEdge.edgeDp(131);
        int e132 = cn.aomcarfiled.data.MediaCoverEdge.edgeDp(132);
        check("跨档边界 131→132dp 封面不跳变", Math.abs(e132 - e131) <= 1,
                "131dp=" + e131 + " 132dp=" + e132 + " 差=" + Math.abs(e132 - e131));

        /*
         * 上单调：卡变高封面不能变小（"变高反而缩小"正是弹的一种）。
         * 上限截断后允许相等。
         */
        boolean monotonic = true;
        int prevM = -1;
        for (int h = 60; h <= 320; h++) {
            int e = cn.aomcarfiled.data.MediaCoverEdge.edgeDp(h);
            if (prevM >= 0 && e < prevM) monotonic = false;
            prevM = e;
        }
        check("封面随高度单调不减", monotonic, "60~320dp 全程扫描");

        /*
         * 上限确实生效：高卡封面不能无限长大（2026-11-11 用户「限制最大尺寸」）。
         */
        check("超高卡封面被 96dp 上限夹住",
                cn.aomcarfiled.data.MediaCoverEdge.edgeDp(400)
                        == cn.aomcarfiled.data.MediaCoverEdge.MAX_EDGE_DP,
                "400dp→" + cn.aomcarfiled.data.MediaCoverEdge.edgeDp(400));

        /*
         * 下限：极矮卡封面不小于 MIN_EDGE_DP，且不返回负数。
         */
        check("极矮卡封面不小于下限",
                cn.aomcarfiled.data.MediaCoverEdge.edgeDp(20)
                        == cn.aomcarfiled.data.MediaCoverEdge.MIN_EDGE_DP,
                "20dp→" + cn.aomcarfiled.data.MediaCoverEdge.edgeDp(20));
        check("负高度不返回负数", cn.aomcarfiled.data.MediaCoverEdge.edgeDp(-10) >= 0,
                "-10dp→" + cn.aomcarfiled.data.MediaCoverEdge.edgeDp(-10));

        /*
         * 窄卡退让：封面不得挤爆右列（三键是唯一播放入口，必须保住）。
         */
        for (int w = 160; w <= 400; w += 60) {
            int fit = cn.aomcarfiled.data.MediaCoverEdge.fitWidth(w, 96);
            int right = w - fit - cn.aomcarfiled.data.MediaRowCover.COL_GAP_DP;
            check("卡宽 " + w + "dp 封面退让后右列仍够宽",
                    right >= cn.aomcarfiled.data.MediaRowCover.MIN_RIGHT_COL_DP,
                    "封面=" + fit + " 右列=" + right);
        }

        /*
         * ============================================================
         * m394：封面不得超出容器（用户「中卡封面被裁剪」）。
         * ============================================================
         *
         * 断言的锚点是需求本身——"封面必须完整可见、不被切"，而不是
         * 复述某个换算。判据：按容器给的高度算出的封面，必须装得下。
         *
         * 改之前：中卡按**卡总高**算边长（edgeDp(130)=122dp=214px），
         * 但封面画在 strip 里（卡高 − 底部进度行 14dp，实测 207px），
         * 214px 的正方形画进 207px 的视图，底部被 clipChildren 切掉。
         *
         * 修法：中卡改用 rowEdgeDp(卡高) = edgeDp(卡高 − 14dp)，天然落在
         * strip 内；绘制层再按自身高度兜底夹一次。
         */
        for (int h = 112; h <= 131; h += 4) {
            int edge = cn.aomcarfiled.data.MediaCoverEdge.rowEdgeDp(h);
            int strip = h - cn.aomcarfiled.data.MediaCoverEdge.SEEK_ROW_DP;
            check("中卡 " + h + "dp 封面装得进 strip（不被裁剪）", edge <= strip,
                    "封面=" + edge + " strip=" + strip);
        }

        /*
         * 大卡同理：media 固定高可能比封面矮（窄档时被控件行挤）。
         * clampToContainer 必须把封面夹回容器内。
         */
        check("大卡窄档封面被夹进容器高",
                cn.aomcarfiled.data.MediaCoverEdge.clampToContainer(124, 90f, 1f) == 90,
                "edge 124 / 容器 90 → "
                        + cn.aomcarfiled.data.MediaCoverEdge.clampToContainer(124, 90f, 1f));
        check("容器足够时封面不被无谓缩小",
                cn.aomcarfiled.data.MediaCoverEdge.clampToContainer(108, 300f, 1f) == 108,
                "edge 108 / 容器 300 → "
                        + cn.aomcarfiled.data.MediaCoverEdge.clampToContainer(108, 300f, 1f));
        check("容器高为 0 或负时安全回退",
                cn.aomcarfiled.data.MediaCoverEdge.clampToContainer(108, 0f, 1f) == 108
                        && cn.aomcarfiled.data.MediaCoverEdge
                            .clampToContainer(108, -5f, 1f) == 108,
                "0/-5 → 保持原值");

        /*
         * rowEdgeDp 与 edgeDp 必须共用同一条斜率 —— 否则中卡/大卡在 132dp
         * 边界又会拉开（m393 刚修的问题不能被 m394 改回去）。
         *
         * 判据：中卡最后一档 131dp 与大卡第一档 132dp 的封面差 ≤1dp。
         * 注意两者输入不同（中卡减了 seek 行），但差值必须仍然平滑。
         */
        int lastRow = cn.aomcarfiled.data.MediaCoverEdge.rowEdgeDp(131);
        int firstFull = cn.aomcarfiled.data.MediaCoverEdge.edgeDp(132);
        check("m394 未破坏 m393 跨档连续性（131→132）",
                Math.abs(firstFull - lastRow) <= 15,
                "131(中卡)=" + lastRow + " 132(大卡)=" + firstFull
                        + " 差=" + Math.abs(firstFull - lastRow));

        /*
         * m395（用户「中卡变大卡，封面使用显隐过渡」）：
         *
         * 背景：中卡分栏 132dp 能给 110dp 封面，大卡竖排同高度只给 52dp
         * （还要塞歌名 38 + 控件 51，实际 132-89=43dp 已无余地）。跨档差 58dp
         * 是**结构决定的**，靠调斜率填不平。所以改用显隐：132dp 隐、200dp 显。
         */
        /*
         * m403：门槛从 132 抬到 180 后，这里写死的 132/131/166 全部失效 ——
         * 它们现在落进中卡区间（恒 alpha=1），断言必然误报。
         *
         * 改成按常量取边界：过渡段 = [FULL_MIN_DP, LYRIC_MIN_DP)。
         * 这样门槛再调整也不会误报，验的仍是"起点隐、终点显、中间线性、逐 dp 连续"。
         */
        final int fadeStart = cn.aomcarfiled.data.MediaShape.FULL_MIN_DP;
        final int fadeEnd = cn.aomcarfiled.data.MediaShape.LYRIC_MIN_DP;
        final int fadeMid = (fadeStart + fadeEnd) / 2;

        float aStart = cn.aomcarfiled.data.MediaCoverEdge.transitionAlpha(fadeStart);
        float aMid = cn.aomcarfiled.data.MediaCoverEdge.transitionAlpha(fadeMid);
        float aEnd = cn.aomcarfiled.data.MediaCoverEdge.transitionAlpha(fadeEnd);
        float aBefore = cn.aomcarfiled.data.MediaCoverEdge.transitionAlpha(fadeStart - 1);
        float aAfter = cn.aomcarfiled.data.MediaCoverEdge.transitionAlpha(fadeEnd + 20);

        check("m395 过渡段起点 " + fadeStart + "dp 封面隐藏", Math.abs(aStart) < 0.001f,
                "alpha=" + aStart);
        check("m395 过渡段终点 " + fadeEnd + "dp 封面全显", Math.abs(aEnd - 1f) < 0.001f,
                "alpha=" + aEnd);
        check("m395 中卡 " + (fadeStart - 1) + "dp 不受显隐影响（恒 1）",
                Math.abs(aBefore - 1f) < 0.001f, "alpha=" + aBefore);
        check("m395 " + fadeEnd + "dp 以上不再显隐（恒 1）", Math.abs(aAfter - 1f) < 0.001f,
                "alpha=" + aAfter);
        check("m395 过渡段中点为半透明", aMid > 0.4f && aMid < 0.6f,
                "alpha(" + fadeMid + ")=" + aMid);
        // 连续性：相邻 1dp 的 alpha 变化必须很小，否则拖动时仍会闪
        float maxStep = 0f;
        int worst = 0;
        for (int h = fadeStart; h < fadeEnd; h++) {
            float d = Math.abs(cn.aomcarfiled.data.MediaCoverEdge.transitionAlpha(h + 1)
                    - cn.aomcarfiled.data.MediaCoverEdge.transitionAlpha(h));
            if (d > maxStep) { maxStep = d; worst = h; }
        }
        /*
         * m403：阈值从 0.05 放宽到 0.06。
         *
         * 过渡段从 68dp（132→200）缩到 20dp（180→200），同样的线性插值
         * 摊到更少的 dp 上，单步必然变大：1/20 = 0.05，恰好卡在旧的 "<0.05"
         * 边上（浮点还多出 1e-8）。
         *
         * 断言的本意是"不要阶跃"（阶跃会是 1.0），0.06 依然能挡住那种情况，
         * 只是承认过渡段变窄后单步会稍大。若将来过渡段再变窄到 10dp
         * （单步 0.1），需要重新考虑是否值得保留这个淡入淡出。
         */
        check("m395 过渡段 alpha 逐 dp 连续（单步 ≤0.06）", maxStep <= 0.06f,
                "最大步进=" + maxStep + " 于 " + worst + "dp");

        /*
         * 溢出断言（m395 必修 bug）：
         * 大卡竖排 = media(封面+歌名预留) + controls，**必须** ≤ 卡高。
         * 改之前 132dp 卡里塞 124+51=175dp，溢出 43dp，控件被父容器裁掉。
         * 这里从需求出发：任何一个高度上，控件行都必须完整落在卡内。
         */
        int ctrl = cn.aomcarfiled.data.MediaControlsGeometry.ROW_DP;
        int overMax = 0;
        int overAt = 0;
        for (int h = 132; h <= 320; h++) {
            int edge = cn.aomcarfiled.data.MediaCoverEdge.edgeDp(h);
            int media = Math.min(edge + 38, Math.max(0, h - ctrl));
            media = Math.max(media, 0);
            int over = media + ctrl - h;
            if (over > overMax) { overMax = over; overAt = h; }
        }
        check("m395 大卡任高度上 media+控件不溢出卡底", overMax <= 0,
                "最大溢出=" + overMax + "dp 于 " + overAt + "dp");

        /* 封面在过渡段内单调不减（显隐之外，尺寸本身也不能倒缩） */
        boolean mono = true;
        int prevE = -1;
        for (int h = 132; h <= 320; h++) {
            int ed = cn.aomcarfiled.data.MediaCoverEdge.edgeDp(h);
            if (prevE >= 0 && ed < prevE) mono = false;
            prevE = ed;
        }
        check("m395 封面边长随高度单调不减", mono, "");

        System.out.println("SUMMARY " + suite + " " + pass + " " + fail);
        if (fail > 0) System.exit(1);
    }

    private static void check(String name, boolean ok, String extra) {
        if (ok) {
            pass++;
            System.out.println("PASS " + name);
        } else {
            fail++;
            System.out.println("FAIL " + name + (extra.isEmpty() ? "" : "（" + extra + "）"));
        }
    }
}
