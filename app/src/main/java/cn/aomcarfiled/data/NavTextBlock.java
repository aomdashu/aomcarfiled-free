package cn.aomcarfiled.data;

/**
 * 导航卡「文本块」的竖直排版纯函数（m350 三行版 / m373 两行版）。
 *
 * <h3>m373 版式调整</h3>
 *
 * 用户：「把导航卡片的公里一行移动到红绿灯下方，左边由导航箭头+米数和道路
 * 名称优化排版」。于是中间列从三行降到**两行**（距离 / 路名），「全程剩余」
 * 那行移到红绿灯圆圈正下方，与圆圈组成一个右侧单元。
 *
 * 因此本类的 {@code compute} 现在只算两行；右侧单元的几何由
 * {@link #ringUnitTop} 单独给出。
 *
 * <h3>为什么把它抽出来</h3>
 * 用户「导航箭头与三行文本应作为一组互相关联的元素，三行文本的整体高度应与导航
 * 箭头上下平齐，三行文本之间应保留一致且适当的垂直间距」—— 这三条都是**竖直
 * 几何**，原来全埋在 {@code NavPanelView.onDraw} 里，只能靠装机截图目视。
 *
 * 抽成纯函数后，「块高是否等于箭头高」「两道行距是否相等」可以在离线检查里
 * 直接断言，不必每改一次就装一次机。
 *
 * <h3>三条不变量</h3>
 * <ol>
 *   <li><b>居中</b>：{@code (blockTop + blockBottom) / 2 == infoCy}，上下余量相等
 *       —— m699 起按块自身高度居中，不再把块顶钉在箭头顶（两行版块高只有箭头带的
 *       三分之二，钉顶就是偏上 10px，用户一眼看出"没垂直居中"）</li>
 *   <li><b>等距</b>：{@code gap1 == gap2 == vGap}（两道缝完全一样宽）</li>
 *   <li><b>不溢出</b>：块高超过箭头带时整体收字号（{@code scale < 1}），
 *       调用方按收小后的字号重算块高再调一次，块心仍在 {@code infoCy}</li>
 * </ol>
 *
 * <h3>行距为什么用固定值而不是按行高比例</h3>
 * 旧口径 {@code (lineH_a + lineH_b)/2 * 0.18} 看似"字大间距也大"，但三行字号是
 * 递减的（大数 0.46·effH → 路名 0.205 → 全程 0.175），相邻均值不同，两道缝就
 * 天然不等 —— 实测 {@code gap2/gap1} 恒为 0.571，第二道比第一道窄 43%。
 * 用户看到的"间距不一致"正是这个。固定值才能保证两道缝相等。
 */
public final class NavTextBlock {

    /** 统一行距占 effH 的比例（约合行高的 20%，与旧的第一道缝接近）。 */
    public static final float GAP_RATIO = 0.035f;

    /*
     * 导航箭头图集格的几何（与 widget/NavTurnArrows 的 CELL_W/CELL_H/UNIT_PX
     * 同一口径，值必须一致）。
     *
     * 为什么在这里重写一份而不是直接引用 NavTurnArrows：那个类是 android
     * View 层的绘制类，静态初始化里就 `new Rect()`，纯 javac 下挂 android.jar
     * 编译能过、**运行必然 `Stub!`** —— 离线断言一跑就崩，整套检查会被
     * run.sh 当成"编译失败"静默跳过（套数少一套，输出却是干净的）。
     *
     * 所以把这两个数字放在这个不依赖 android 的纯函数类里，由 NavTurnArrows
     * 反向引用，保证只有一份真值。
     */
    /** 图集格宽 / 单位像素（126/140）。 */
    public static final float ARROW_CELL_U = 126f / 140f;
    /** 图集格高 / 单位像素（136/140）—— 箭头实际占高 = 本值 × size。 */
    public static final float ARROW_CELL_V = 136f / 140f;

    /** 结果容器（复用，不在 onDraw 里 new）。 */
    public static final class Result {
        /** 统一行距（两行之间那一道）。 */
        public float gap;
        /** 块高 = 两行行高 + 一道行距。 */
        public float blockH;
        /** 块顶 y。 */
        public float blockTop;
        /** 块底 y。 */
        public float blockBottom;
        /** 收字号系数 k（1 = 未收）。 */
        public float scale;
        public void clear() {
            gap = blockH = blockTop = blockBottom = 0f;
            scale = 1f;
        }
    }

    private NavTextBlock() {
    }

    /**
     * 按"块高锁定为箭头高"的口径求**两行**排版（m373）。
     *
     * <h4>为什么行距仍用同一个 GAP_RATIO</h4>
     *
     * 行数从三行变两行，但「文字块要与箭头上下平齐」这条不变量没变：块高依然
     * 被 arrowH 锁住，两行若装不下仍然整体等比收字号（scale）。行距绝对值和
     * 三行版一致（effH × GAP_RATIO），这样两行版的两行会比三行版时更"松"，
     * 正好填满箭头高度，不会缩成挤在中间的一小坨。
     *
     * @param infoCy   内容区中心 y（箭头中心同时也是文本块中心）
     * @param arrowH   箭头实际占高（矢量分支 = CELL_V*size）
     * @param effH     元素缩放基准高（行距按它定比例）
     * @param numLineH 第一行（距离）的真实行高（ascent..descent）
     * @param roadLineH 第二行（路名）真实行高
     * @param out      结果容器
     */
    public static Result compute(float infoCy, float arrowH, float effH,
                                 float numLineH, float roadLineH,
                                 Result out) {
        if (out == null) out = new Result();
        out.clear();
        if (arrowH <= 0f) return out;

        float gap = effH * GAP_RATIO;
        float blockH = numLineH + gap + roadLineH;

        /*
         * 三行装不进箭头高就整体等比收字号。
         *
         * k 只作用在字号上（调用方拿它乘 big/road/route 三个 size），**不作用于
         * 行距** —— 行距跟着 effH 走而不是跟着字号走，这样收了字号之后三行之间
         * 仍然是一模一样的间距，不会因为"大数字被收得最多、路名收得少"而重新
         * 变得不等。
         */
        float scale = 1f;
        if (blockH > arrowH) {
            scale = arrowH / blockH;
        }

        /*
         * m699（用户「导航卡片的道路参数一列没有垂直居中」）：块顶按**块自身高度**
         * 居中，不再钉在箭头顶。
         *
         * <h4>根因</h4>
         *
         * m350 定的 `top = infoCy - arrowH/2` 只在「块高 == 箭头高」时等于居中，
         * 而它能成立的唯一理由是当时中间列有三行、块高恰好撑满箭头带。m373 把
         * 中间列降到两行后块高掉了三分之一：80dp 卡（density 1）实测
         * numLineH≈27.3 + gap≈2.4 + roadLineH≈13.6 = 43.3px，而箭头带
         * arrowH = 0.9714 × (effH×0.95) ≈ 63.2px。块仍顶着箭头顶起排，
         * 于是整块偏上 (63.2−43.3)/2 ≈ 10px —— 用户看到的就是"这一列没居中"。
         *
         * <h4>为什么直接写 blockH/2 是安全的</h4>
         *
         * 旧注释担心的是 blockH > arrowH 时块上下各溢出一截。现在那条由 scale 兜底：
         * 装不下就整体收字号，调用方按收小后的字号重算 blockH 并再调一次本函数，
         * 块高于是回到箭头带以内。所以两种情形（未收 / 已收）块心都落在 infoCy。
         */
        float top = infoCy - blockH * 0.5f;

        out.gap = gap;
        out.blockH = blockH;
        out.scale = scale;
        out.blockTop = top;
        out.blockBottom = top + blockH;
        return out;
    }

    /**
     * m373：右侧单元（红绿灯圆圈 + 下方「全程剩余」一行）的整体竖直定位。
     *
     * <h4>为什么要算这个</h4>
     *
     * 用户要求把「2.5公里」从中间列移到红绿灯下方。圆圈原本以 infoCy 为心，
     * 直接在下沿挂一行会整体偏下、和左侧两行文字对不齐。现在把「圆圈 + 公里行」
     * 当成一个整体，**该整体的中心仍然落在 infoCy**，于是它在视觉上仍是居中的
     * 一列，左右两列仍然共轴。
     *
     * <h4>为什么单独一个函数</h4>
     *
     * 这段是纯算术（圆圈半径、行高、行距），埋回 onDraw 就只能装机目视。
     * 放这里可以离线断言「圆圈不被画到卡片外」「公里行不与圆圈重叠」。
     *
     * @param infoCy   内容区中心 y
     * @param ringR    圆圈半径
     * @param ringLblH 公里行的真实行高（0 = 没有这行，退回圆圈单独居中）
     * @param gapPx    圆圈下沿到公里行上沿的缝
     * @param out      结果容器（复用 ringUnit）
     */
    public static RingUnit ringUnit(float infoCy, float ringR, float ringLblH, float gapPx,
                                    RingUnit out) {
        return ringUnitIn(infoCy, ringR, ringLblH, gapPx, Float.MAX_VALUE, out);
    }

    /**
     * m373：带**可用高约束**的版本 —— 圆圈半径会按需收窄，保证整个单元装得下。
     *
     * <h4>为什么必须收窄</h4>
     *
     * 圆圈原半径是 {@code effH × 0.40}（直径占 80%）。把公里行挂到它下方之后，
     * 单元总高 = 直径 + 缝 + 行高 ≈ {@code effH × 1.09} —— **溢出 9%**，
     * 圆圈顶会画到卡片外被裁。这条是离线断言当场抓到的（m373 首版）。
     *
     * <h4>收窄口径</h4>
     *
     * 解 {@code 2R + gapRatio·R + labelH <= availH}（缝按半径比例给），
     * 得 {@code R = (availH - labelH) / (2 + gapRatio)}，再与传入半径取小。
     * 只在"挂上公里行之后装不下"时生效；没有公里行时原半径原样保留，
     * 所以不带该行的高度档（或数据缺失时）与改动前逐像素一致。
     *
     * @param availH 单元可用的竖直空间（通常是内容区净高 effH）
     */
    public static RingUnit ringUnitIn(float infoCy, float ringR, float ringLblH,
                                      float gapPx, float availH, RingUnit out) {
        if (out == null) out = new RingUnit();
        out.clear();
        if (ringR <= 0f) return out;
        float labelH = Math.max(0f, ringLblH);
        boolean hasLabel = labelH > 0f;
        // 缝与半径保持固定比例，收窄半径时缝同比缩，观感不变
        float gapRatio = hasLabel && ringR > 0f ? Math.max(0f, gapPx) / ringR : 0f;

        float r = ringR;
        if (hasLabel && availH > labelH) {
            float fitR = (availH - labelH) / (2f + gapRatio);
            if (fitR > 0f && fitR < r) r = fitR;
        }
        float gap = r * gapRatio;
        // 单元总高：圆圈直径 + 缝 + 公里行
        float unitH = r * 2f + gap + labelH;
        float top = infoCy - unitH * 0.5f;
        out.ringR = r;
        out.ringCy = top + r;
        out.labelTop = out.ringCy + r + gap;
        out.labelBase = out.labelTop; // 由调用方按自身 ascent 再减
        out.unitH = unitH;
        return out;
    }

    /** 右侧单元几何（复用，不在 onDraw 里 new）。 */
    public static final class RingUnit {
        /** 实际采用的圆圈半径（可能被 availH 收窄）。 */
        public float ringR;
        /** 圆圈中心 y。 */
        public float ringCy;
        /** 公里行行顶 y。 */
        public float labelTop;
        /** 预留：公里行基线（调用方按自己的 ascent 再减）。 */
        public float labelBase;
        /** 整个单元的高度。 */
        public float unitH;
        public void clear() {
            ringR = ringCy = labelTop = labelBase = unitH = 0f;
        }
    }
}
