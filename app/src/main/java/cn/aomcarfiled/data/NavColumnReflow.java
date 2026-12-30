package cn.aomcarfiled.data;

/**
 * m420：导航卡占位后「整列重新分配高度」的纯算术。
 *
 * <h4>为什么单独成类</h4>
 *
 * {@link NavigationLayoutPolicy} 依赖 {@code android.graphics.Rect}，而纯 javac
 * 环境下的 Rect 是抛 {@code RuntimeException: Stub!} 的桩 —— 只要碰到它就
 * 跑不了离线断言。把几何算术抽成不碰 Android 的纯函数，才能进
 * tools/checks 做数值回归（与 {@code data/NavTextBlock} 同一手法）。
 *
 * <h4>要解决的几何问题</h4>
 *
 * 导航卡实体占列顶端 {@code navH + gap}。这段必须从整列扣掉，扣完的空间
 * 在卡之间重新分配。`NavigationLayoutPolicy` 里前两版都想用「移动某张卡」
 * 表达，结果必然重叠：位移不减少占用，只会让卡盖在一起。
 *
 * <h4>分配优先级（用户 2026-12-07 选定）</h4>
 *
 * ① 同列非宿主卡（音乐卡）先让，各自夹到结构下限（56dp 净高，掉到小卡档）；
 * ② 伙伴都到下限还有缺口，才由宿主承担，同样夹到结构下限。
 *
 * 时间卡的结构下限与内容下限重合（88dp 净高，日历仍在），所以「先让音乐卡」
 * 在时间卡作宿主时天然满足用户「时间小卡保留内容」。
 */
public final class NavColumnReflow {

    private NavColumnReflow() {
    }

    /**
     * 重新分配整列高度。
     *
     * @param origH    各卡原始高度（px），**第 0 位必须是宿主**，其余按列内顺序
     * @param floorH   各卡结构下限（px），与 origH 同序
     * @param colTop   列上沿
     * @param colBottom 列下沿
     * @param navNeed  导航卡占用（navH + gap）
     * @param gap      卡间缝（px）
     * @return 各卡新高度（px），与输入同序；总高严格等于可分配空间
     */
    public static int[] reflow(int[] origH, int[] floorH,
                               int colTop, int colBottom, int navNeed, int gap) {
        if (origH == null || floorH == null || origH.length == 0
                || origH.length != floorH.length) {
            return new int[0];
        }
        int k = origH.length;
        int[] out = new int[k];
        System.arraycopy(origH, 0, out, 0, k);

        int colH = colBottom - colTop;
        /*
         * 缝数 = k。布局是 nav | gap | card0 | gap | card1 …，k 张卡加 1 张
         * 导航卡一共 k 条缝。少算一条会让可分配空间多出 gap，表现为最后一
         * 张卡越过列底（实测 7px 溢出）。
         */
        int avail = colH - navNeed - gap * k;
        if (avail <= 0) return new int[0];

        int totalOrig = 0;
        for (int i = 0; i < k; i++) totalOrig += origH[i];
        int deficit = totalOrig - avail;
        if (deficit <= 0) return out;

        // ① 伙伴卡（下标 1..k-1）先让，按各自可让量比例分摊。
        int partnerGiveable = 0;
        for (int i = 1; i < k; i++) {
            partnerGiveable += Math.max(0, origH[i] - floorH[i]);
        }
        int partnerTake = Math.min(deficit, partnerGiveable);
        if (partnerTake > 0 && partnerGiveable > 0) {
            int given = 0;
            int last = -1;
            for (int i = 1; i < k; i++) {
                int giveable = Math.max(0, origH[i] - floorH[i]);
                int take = (int) ((long) partnerTake * giveable / partnerGiveable);
                out[i] = origH[i] - take;
                given += take;
                last = i;
            }
            /*
             * 整除余数补给最后一张伙伴卡：按比例取整会少分 1~2px，不补的话
             * 总量与 avail 对不上，列底会留一条看不见的缝（下次测量又变成
             * 「卡片莫名变矮」）。
             */
            if (last >= 0) out[last] -= (partnerTake - given);
        }

        // ② 剩余缺口宿主承担，夹到结构下限。
        int rest = deficit - partnerTake;
        if (rest > 0) {
            int hostGiveable = Math.max(0, origH[0] - floorH[0]);
            out[0] = origH[0] - Math.min(rest, hostGiveable);
        }

        /*
         * ③ 收敛：若下限之和本身就撑不进 avail（导航卡太大），前两步夹到下限
         * 之后总高仍会超出。这时按比例把超出量再压回去 —— 宁可所有卡一起变扁，
         * 也不能让最后一卡越过列底（越界会跟下一列/地图重叠）。
         *
         * 调用方（NavigationLayoutPolicy）已用 columnRoom 保证 navH 不超过
         * 「列高 − Σ下限 − 缝」，正常情况下进不到这个分支；这里是防御层，
         * 因为 Rect 落位一旦传错，屏幕上表现为卡叠卡，比整卡不出更难查。
         */
        int total = 0;
        for (int i = 0; i < k; i++) total += out[i];
        if (total > avail && total > 0) {
            int over = total - avail;
            int given = 0;
            int last = -1;
            for (int i = 0; i < k; i++) {
                int take = (int) ((long) over * out[i] / total);
                if (take > out[i]) take = out[i];
                out[i] -= take;
                given += take;
                last = i;
            }
            if (last >= 0 && over - given > 0) out[last] -= (over - given);
            if (out[last] < 0) out[last] = 0;
        }

        // 防御：任何负高都收成 0（宁可少显示，也不传负值给 layout）。
        for (int i = 0; i < k; i++) {
            if (out[i] < 0) out[i] = 0;
        }
        return out;
    }

    /** m687：导航态默认两卡权重 —— 音乐 0.605 / 时间 0.395，保证音乐卡放得下一行歌词。 */
    public static final float NAV_DEFAULT_TIME_SHARE = 0.395f;
    public static final float NAV_DEFAULT_MEDIA_SHARE = 0.605f;

    /**
     * m687：返回导航态默认两卡权重（只处理同列恰好是 time + media 两卡，顺序任意）。
     * 其余情况返回 null，调用方维持原分配。
     */
    public static float[] defaultNavWeights(String[] ids) {
        if (ids == null || ids.length != 2) return null;
        if ("time".equals(ids[0]) && "media".equals(ids[1])) {
            return new float[]{NAV_DEFAULT_TIME_SHARE, NAV_DEFAULT_MEDIA_SHARE};
        }
        if ("media".equals(ids[0]) && "time".equals(ids[1])) {
            return new float[]{NAV_DEFAULT_MEDIA_SHARE, NAV_DEFAULT_TIME_SHARE};
        }
        return null;
    }

    /**
     * m500：导航态「下限之上按权重分配」的重排。
     *
     * <p>与旧 {@link #reflow} 的区别：旧策略把伙伴卡（音乐）死压到下限、宿主
     * （时间）独吞余量，于是用户拖两卡权重时结果恒定，画面纹丝不动。新策略先给
     * 每卡结构下限，再把剩下的空间按各卡「超出下限的原高」比例分回去 —— origH
     * 由 allocSplitRows 按用户权重算得，天然携带权重信息。
     *
     * <h4>为什么不改 reflow 本身</h4>
     * 旧 reflow 的「音乐卡承担主要缩减」是 m420 用户明确选的保内容策略，且被
     * NavColumnReflowCheck 十余条断言锁定。这里单开方法，只让导航态 shrinkHost
     * 调用，旧断言与 columnRoom 上限口径一字不动，风险收敛在一处。
     *
     * <p>空间不够（avail ≤ Σfloor）时退回旧 reflow —— 那种情况下并无余量可按
     * 权重分，仍要按旧策略保住两张卡，不能因为改了算法就压穿下限。
     */
    public static int[] reflowWeighted(int[] origH, int[] floorH,
                                       int colTop, int colBottom, int navNeed, int gap) {
        if (origH == null || floorH == null || origH.length == 0
                || origH.length != floorH.length) return new int[0];
        int k = origH.length;
        int avail = (colBottom - colTop) - navNeed - gap * k;
        if (avail <= 0) return new int[0];
        int floors = 0;
        for (int i = 0; i < k; i++) floors += floorH[i];
        int extra = avail - floors;
        if (extra <= 0) return reflow(origH, floorH, colTop, colBottom, navNeed, gap);

        int[] out = new int[k];
        long share = 0;
        for (int i = 0; i < k; i++) share += Math.max(0, origH[i] - floorH[i]);
        int given = 0;
        int last = -1;
        for (int i = 0; i < k; i++) {
            if (share > 0) {
                out[i] = floorH[i] + (int) ((long) extra * Math.max(0, origH[i] - floorH[i]) / share);
            } else {
                // 所有卡都卡在下限：按 floor 比例分，避免全堆到最后一卡。
                out[i] = floorH[i] + (int) ((long) extra * floorH[i] / floors);
            }
            given += out[i];
            last = i;
        }
        // 整除余数补给最后一卡，保证总高严格等于 avail（列底不留缝）。
        if (last >= 0) out[last] += avail - given;
        for (int i = 0; i < k; i++) if (out[i] < 0) out[i] = 0;
        return out;
    }

    /**
     * 一列在**卡全部压到结构下限**时，留给导航卡的净高度上限。
     *
     * <pre>
     *   列总高 − Σ(各卡结构下限) − 缝数×gap − 一条缝
     * </pre>
     *
     * <h4>为什么末尾要再减一条 gap</h4>
     *
     * 布局是 {@code nav | gap | card0 | gap | card1 …}：k 张卡之间有 k−1 条缝，
     * 导航卡与首卡之间还有 1 条，共 k 条。而「导航卡净高」本身不含它下面那条缝，
     * 所以净高上限 = 列总高 − Σ下限 − k×gap − 1×gap。
     *
     * <h4>与 {@link #reflow} 的口径关系</h4>
     *
     * reflow 的入参 {@code navNeed = navH + gap} 是**含缝**的占用量，
     * 可得 {@code avail = 列高 − navNeed − k×gap}。
     * 令 navH 取本方法返回值 R，则
     * {@code avail = 列高 − (R+gap) − k×gap = 列高 − R − (k+1)×gap}
     * 而 R 的定义是 {@code 列高 − Σ下限 − (k+1)×gap}，两式相减得
     * {@code avail = Σ下限} —— 正好是「各卡都卡在下限」的临界状态，
     * 不会再往下压穿。这就是两个方法必须这样配套的原因：
     * 差一条 gap 就会出现「明明到上限了，收敛层还要再压 7px」。
     */
    public static int columnRoom(int[] origH, int[] floorH,
                                 int colTop, int colBottom, int gap) {
        if (origH == null || floorH == null || origH.length == 0) return 0;
        int k = origH.length;
        int floors = 0;
        for (int i = 0; i < k; i++) floors += floorH[i];
        return (colBottom - colTop) - floors - gap * (k + 1);
    }
}
