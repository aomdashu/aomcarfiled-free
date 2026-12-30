package cn.aomcarfiled.data;

/** 大小两种歌词按实际字框排布；结果复用，绘制时不为每行创建布局对象。 */
public final class LyricLineLayout {
    public int before, after;
    public float top, bottom;
    private float currentAscent, currentHeight, sideAscent, sideHeight, gap;

    /**
     * 既有口径（完整卡 / 横排 / 歌词模式）：在给定高度里**尽量多塞几行**，整块垂直居中。
     *
     * <p>这两种形态里词是"配菜"，多塞一行就多一行、挤不进就少一行，
     * 没有层次要求，所以由高度自算。
     */
    /** m372：fixed() 判定结果 —— 当前句都装不下时为 false，绘制层整个跳过歌词区。 */
    private boolean visible = true;

    /**
     * m376：单侧行数上限（前后各最多几行）。
     *
     * <h4>为什么要把原来硬编码的 2 换成一个常量</h4>
     *
     * 旧实现直接写 {@code int side = 2}，于是无论给多少高度，最多只排
     * "当前句 + 前2 + 后2" = 5 行。这个 2 是**普通大卡**时代定的 ——
     * 那时歌词区只有 58dp，5 行足够塞满。
     *
     * 现在歌词模式的歌词区能到 236dp（312dp 卡减去底行 42dp 与进度行 14dp），
     * 按 18sp 字高能放约 9 行，却仍被卡在 5 行 —— 用户看到的就是
     * 「高度明明够，歌词却只显示几行、下面一片空白」。
     *
     * <p>真值在 {@link LyricLayoutPolicy#MAX_SIDE_LINES}，这里只是同源转发：
     * 那边是纯口径类，断言套件只需编它，不必把本类（带绘制逻辑）拉进编译。
     */
    private static final int MAX_SIDE_LINES = LyricLayoutPolicy.MAX_SIDE_LINES;

    public void fit(float height, float currentAscent, float currentDescent,
                    float sideAscent, float sideDescent, float gap,
                    int availableBefore, int availableAfter) {
        this.currentAscent = currentAscent;
        this.currentHeight = currentDescent - currentAscent;
        this.sideAscent = sideAscent;
        this.sideHeight = sideDescent - sideAscent;
        this.gap = Math.max(0, gap);
        /*
         * m376：单侧上限不再写死 2，而是**按可用高度自算**（再受 MAX_SIDE_LINES 封顶）。
         *
         * 先算"纯粹按高度能塞下几行副行"：每行占 sideHeight + gap。
         * 再取 min(可行数, 该侧实际剩余行数, MAX_SIDE_LINES)。
         *
         * 用从大到小的循环而不是直接赋值，是为了让"整块必须完整装下"
         * 这个约束仍然生效 —— 字框测量有小数，直接算出来的行数偶尔会
         * 因为 1px 误差导致最后一行溢出被裁（m372 修过一次同类问题）。
         */
        int roomForSide = this.sideHeight + this.gap <= 0f
                ? MAX_SIDE_LINES
                : (int) ((height - currentHeight) / (this.sideHeight + this.gap));
        int maxSide = Math.max(0, Math.min(MAX_SIDE_LINES, roomForSide));
        int side = maxSide;
        float block;
        do {
            before = Math.min(side, availableBefore);
            after = Math.min(side, availableAfter);
            block = currentHeight + (before + after) * (sideHeight + this.gap);
            if (block <= height || side == 0) break;
            side--;
        } while (true);
        top = (height - block) / 2f;
        bottom = top + block;
        visible = true;
    }

    /**
     * m310：按**固定配额**排布（歌词模式用），不走「尽量塞满高度」。
     *
     * <h4>为什么要这个</h4>
     *
     * {@link #fit} 的目标是「在给定高度里尽量多塞几行」，于是同一句词在卡高
     * 变化时前后行数会跳 —— 用户拖一下白条，当前句的位置就挪了。
     * 歌词模式（设计稿形态 3）要的是**稳定层次**：当前句放大为主标题，
     * 后面固定跟两句弱化副行。行数是结构，不是余量。
     *
     * <h4>排布口径</h4>
     *
     * 整块从顶往下排、不垂直居中 —— 歌词模式里当前句该偏上，
     * 读者视线才不会被底部按钮区打断。
     */
    public void fixed(float currentAscent, float currentDescent,
                      float sideAscent, float sideDescent, float gap,
                      int wantBefore, int wantAfter) {
        fixed(currentAscent, currentDescent, sideAscent, sideDescent, gap,
                wantBefore, wantAfter, Float.POSITIVE_INFINITY);
    }

    /**
     * m372（用户「当前音乐卡片存在歌词裁剪，歌词可以因为空间不够不显示，不要裁剪」）：
     * 按固定配额排布，但**必须尊重可用高度** —— 放不下就整行减少，绝不让行溢出被裁。
     *
     * <h4>原实现的问题</h4>
     *
     * 上一版不管 {@code height}，{@code wantBefore/wantAfter} 给几行就排几行、
     * {@code top=0}、{@code bottom} 按行数直接累加。歌词模式固定「当前句 + 后两句」，
     * 于是卡一矮，后两句就有半截跑到 View 外面被 clip 掉 —— 用户看到的是
     * 「歌词被裁成半行」，比没有词更难看。
     *
     * <h4>现在的口径</h4>
     *
     * 优先级：**当前句必保**（放不下它才整个不显示）→ 后句 → 前句。
     * 每加一行都要求「整块仍能完整装进 height」，装不下就不加，绝不放半行。
     *
     * <pre>
     *   block = currentHeight + (before + after) × (sideHeight + gap)
     *   只接受 block <= height 的组合
     * </pre>
     *
     * 先加 after（后句）再加 before（前句）：歌词模式的视觉重心是「当前句 + 往下看」，
     * 往前加行会把当前句往下推，反而破坏"当前句偏上"的排布意图。
     *
     * @param height 可用高度；传 {@link Float#POSITIVE_INFINITY} 等价于"不管高度"
     *               （保留旧行为，供仍有固定布局的场景使用）
     */
    public void fixed(float currentAscent, float currentDescent,
                      float sideAscent, float sideDescent, float gap,
                      int wantBefore, int wantAfter, float height) {
        this.currentAscent = currentAscent;
        this.currentHeight = currentDescent - currentAscent;
        this.sideAscent = sideAscent;
        this.sideHeight = sideDescent - sideAscent;
        this.gap = Math.max(0, gap);
        int maxBefore = Math.max(0, wantBefore);
        int maxAfter = Math.max(0, wantAfter);

        /*
         * 连当前句都放不下：整个歌词区不显示（before/after 归 0 也不画当前句）。
         * 这里把 before/after 都置 0 且 blockH 记 0，由绘制层据此跳过 —— 
         * 调用方能在 fixed 之后读 blockVisible 判断。
         */
        if (this.currentHeight > height) {
            this.before = 0;
            this.after = 0;
            this.top = 0f;
            this.bottom = 0f;
            this.visible = false;
            return;
        }

        int before = 0, after = 0;
        // 先加后句（视觉重心向下），再加前句；每步都要求整块完整装下
        while (after < maxAfter) {
            float next = this.currentHeight + (before + after + 1) * (this.sideHeight + this.gap);
            if (next > height) break;
            after++;
        }
        while (before < maxBefore) {
            float next = this.currentHeight + (before + after + 1) * (this.sideHeight + this.gap);
            if (next > height) break;
            before++;
        }

        this.before = before;
        this.after = after;
        this.top = 0f;
        this.bottom = this.currentHeight + (this.before + this.after) * (this.sideHeight + this.gap);
        this.visible = true;
    }

    /** m372：本次排布是否可见（当前句都放不下时为 false，绘制层据此整个跳过）。 */
    public boolean visible() {
        return visible;
    }

    /** relative=0 为当前句，其余为前后弱化句；相邻字框之间始终留完整 gap。 */
    public float baseline(int relative) {
        float currentTop = top + before * (sideHeight + gap);
        if (relative == 0) return currentTop - currentAscent;
        if (relative < 0) return top + (before + relative) * (sideHeight + gap) - sideAscent;
        return currentTop + currentHeight + gap
                + (relative - 1) * (sideHeight + gap) - sideAscent;
    }
}
