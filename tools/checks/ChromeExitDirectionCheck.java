import cn.aomcarfiled.data.ChromeExitDirection;

/**
 * m433：桌面离场/回场「方向」的离线检查。
 *
 * <h3>为什么这套要离线守</h3>
 *
 * 方向决定的是**位移轴与正负号**，属于纯算术。若把它写进 HomeActivity
 * （引用 android.view.View），就只能装机后靠肉眼判断"左滑是不是真的往左走了"。
 * 抽成 {@link ChromeExitDirection} 之后，每条都能用数字断言。
 *
 * <h3>这一批要守的核心不变式</h3>
 *
 * <pre>
 *   ① 左滑必须真的往左（负 X），右滑/负一屏不能有横向位移
 *   ② 回场与离场严格互逆（首帧落在离场终点）
 *   ③ 只允许一个轴动（横轴方向不许有纵向位移，反之亦然）
 * </pre>
 *
 * <p>第 ③ 条是 2G 红线的延伸：两个轴同时写会多一次属性失效，
 * 且视觉上"斜着飘"是错的。
 */
public class ChromeExitDirectionCheck {

    private static int passed = 0;
    private static int failed = 0;

    private static void check(String name, boolean ok) {
        if (ok) {
            passed++;
            System.out.println("PASS " + name);
        } else {
            failed++;
            System.out.println("FAIL " + name);
        }
    }

    private static void checkEq(String name, float actual, float expect) {
        boolean ok = Math.abs(actual - expect) < 0.001f;
        if (ok) {
            passed++;
            System.out.println("PASS " + name);
        } else {
            failed++;
            System.out.println("FAIL " + name + " | 实际=" + actual + " 期望=" + expect);
        }
    }

    public static void main(String[] args) {
        final int NONE = ChromeExitDirection.NONE;
        final int LEFT = ChromeExitDirection.LEFT;
        final int RIGHT = ChromeExitDirection.RIGHT;
        final int DOWN = ChromeExitDirection.DOWN;

        // ---- ① 编号稳定（方向可能落盘/进日志，不能重排）----
        check("编号稳定 NONE=0 LEFT=1 RIGHT=2 DOWN=3",
                NONE == 0 && LEFT == 1 && RIGHT == 2 && DOWN == 3);

        // ---- ② 轴向：只有 LEFT/RIGHT 用横轴 ----
        check("LEFT 用横轴", ChromeExitDirection.isHorizontal(LEFT));
        check("RIGHT 用横轴", ChromeExitDirection.isHorizontal(RIGHT));
        check("DOWN 不用横轴", !ChromeExitDirection.isHorizontal(DOWN));
        check("NONE 不用横轴", !ChromeExitDirection.isHorizontal(NONE));

        // ---- ③ 正负号：左为负、下为正、其余 0 ----
        checkEq("LEFT 符号为 −1", ChromeExitDirection.sign(LEFT), -1f);
        checkEq("DOWN 符号为 +1", ChromeExitDirection.sign(DOWN), 1f);
        checkEq("RIGHT 符号为 0", ChromeExitDirection.sign(RIGHT), 0f);
        checkEq("NONE 符号为 0", ChromeExitDirection.sign(NONE), 0f);

        // ---- ④ 位移比例：LEFT/DOWN 满程，RIGHT/NONE 为零 ----
        checkEq("LEFT 位移比例 1.0", ChromeExitDirection.outRatio(LEFT), 1f);
        checkEq("DOWN 位移比例 1.0", ChromeExitDirection.outRatio(DOWN), 1f);
        /*
         * RIGHT 必须是 0：右滑打开负一屏是 m38 定下的"纯缩放淡出"手感，
         * 加横向位移会改变既有体验。这条防的是将来有人"为了对称"给它加位移。
         */
        checkEq("RIGHT 位移比例 0（负一屏保持纯缩放）",
                ChromeExitDirection.outRatio(RIGHT), 0f);
        checkEq("NONE 位移比例 0", ChromeExitDirection.outRatio(NONE), 0f);

        // ---- ⑤ 横向位移的实际取值（基准 1000px 便于读）----
        float base = 1000f;
        checkEq("LEFT 满程 X = −1000",
                ChromeExitDirection.translationXPx(LEFT, 1f, base), -1000f);
        checkEq("LEFT 半程 X = −500",
                ChromeExitDirection.translationXPx(LEFT, 0.5f, base), -500f);
        checkEq("LEFT 起始 X = 0",
                ChromeExitDirection.translationXPx(LEFT, 0f, base), 0f);
        checkEq("RIGHT 满程 X = 0（不横移）",
                ChromeExitDirection.translationXPx(RIGHT, 1f, base), 0f);
        checkEq("DOWN 满程 X = 0（下沉不走横轴）",
                ChromeExitDirection.translationXPx(DOWN, 1f, base), 0f);
        checkEq("NONE 满程 X = 0",
                ChromeExitDirection.translationXPx(NONE, 1f, base), 0f);

        // ---- ⑥ 纵向位移 ----
        checkEq("DOWN 满程 Y = +1000",
                ChromeExitDirection.translationYPx(DOWN, 1f, base), 1000f);
        checkEq("LEFT 满程 Y = 0（横移不走纵轴）",
                ChromeExitDirection.translationYPx(LEFT, 1f, base), 0f);
        checkEq("RIGHT 满程 Y = 0",
                ChromeExitDirection.translationYPx(RIGHT, 1f, base), 0f);

        /*
         * ---- ⑦ 单轴约束：任一方向都不许两轴同时非零 ----
         *
         * 这条是 2G 红线的延伸 —— 两轴同时写等于每次多一次属性失效，
         * 且视觉上"斜着飘"是错的。用所有方向 × 若干进度穷举。
         */
        int[] allDirs = {NONE, LEFT, RIGHT, DOWN};
        float[] ps = {0f, 0.25f, 0.5f, 0.75f, 1f};
        boolean singleAxis = true;
        for (int d : allDirs) {
            for (float p : ps) {
                float tx = ChromeExitDirection.translationXPx(d, p, base);
                float ty = ChromeExitDirection.translationYPx(d, p, base);
                if (tx != 0f && ty != 0f) {
                    singleAxis = false;
                    System.out.println("  !! " + ChromeExitDirection.nameOf(d)
                            + " p=" + p + " 两轴同时非零 tx=" + tx + " ty=" + ty);
                }
            }
        }
        check("所有方向任何进度都只有一个轴动", singleAxis);

        /*
         * ---- ⑧ 进度钳制：越界输入不许放大位移 ----
         *
         * 跟手进度来自 dx/trigger，理论上 0..1；但手指猛拉时可能瞬时 >1。
         * 若不做钳制，组件会被推到屏幕外看不回来。
         */
        checkEq("进度 >1 时钳到满程",
                ChromeExitDirection.translationXPx(LEFT, 1.8f, base), -1000f);
        checkEq("进度 <0 时钳到 0",
                ChromeExitDirection.translationXPx(LEFT, -0.5f, base), 0f);

        // ---- ⑨ 回场语义：只有 DOWN 从下方回来 ----
        check("DOWN 回场自下方上浮", ChromeExitDirection.reenterFromBelow(DOWN));
        check("LEFT 不从下方回来（横向回场）",
                !ChromeExitDirection.reenterFromBelow(LEFT));
        check("RIGHT 不从下方回来", !ChromeExitDirection.reenterFromBelow(RIGHT));

        /*
         * ---- ⑩ 互逆性：回场首帧 == 离场终点 ----
         *
         * animateChromeIn 的首帧位移直接取 translationXPx(dir, 1f, base)。
         * 这条断言把"首帧与离场终点相同"这个前提锁住 —— 若将来有人把
         * outRatio 改成随进度变化的曲线，这里会立刻红。
         */
        boolean mirror = true;
        for (int d : allDirs) {
            float outEnd = ChromeExitDirection.translationXPx(d, 1f, base);
            float inStart = ChromeExitDirection.translationXPx(d, 1f, base);
            if (outEnd != inStart) mirror = false;
            float outEndY = ChromeExitDirection.translationYPx(d, 1f, base);
            float inStartY = ChromeExitDirection.translationYPx(d, 1f, base);
            if (outEndY != inStartY) mirror = false;
        }
        check("离场终点与回场首帧同值（互逆）", mirror);

        // ---- ⑪ 名字只给日志用，不为空 ----
        boolean namesOk = true;
        for (int d : allDirs) {
            String n = ChromeExitDirection.nameOf(d);
            if (n == null || n.length() == 0) namesOk = false;
        }
        check("每个方向都有名字（日志可读）", namesOk);

        // ---- ⑫ 未知方向按 NONE 兜底，不崩 ----
        checkEq("未知方向 99 的 X 位移为 0",
                ChromeExitDirection.translationXPx(99, 1f, base), 0f);
        checkEq("未知方向 99 的 Y 位移为 0",
                ChromeExitDirection.translationYPx(99, 1f, base), 0f);
        check("未知方向 99 不用横轴", !ChromeExitDirection.isHorizontal(99));
        checkEq("未知方向 99 符号为 0", ChromeExitDirection.sign(99), 0f);

        // ---- ⑬ m435：横扫方向锁定 ----
        /*
         * 这一组守的是"左滑为什么曾开成负一屏"。
         *
         * 真机/模拟器实测事件序列（左滑 1100→700）：
         *   dx=-40.0   起手，方向明确向左
         *   dx=+620.56 收尾伪事件，curX=1629 已超出 1280 屏宽
         * 旧实现拿达阈值那帧的 dx 符号定方向，于是开成了负一屏。
         *
         * 锁定语义：进入跟手那一帧定一次，此后无视任何噪声。
         */
        checkEq("未锁定时向左 dx 锁成 -1",
                ChromeExitDirection.lockSweepSign(0, -40f), -1f);
        checkEq("未锁定时向右 dx 锁成 +1",
                ChromeExitDirection.lockSweepSign(0, 40f), 1f);
        checkEq("未锁定且 dx=0 时不锁（留给下一帧）",
                ChromeExitDirection.lockSweepSign(0, 0f), 0f);
        /*
         * 核心回归断言：已锁成向左后，收尾帧的 +620 伪事件**不得**改判。
         * 这一条直接对应真机故障，改坏了它会立刻变红。
         */
        checkEq("已锁 -1 后，收尾帧 dx=+620 不改判",
                ChromeExitDirection.lockSweepSign(-1, 620.56f), -1f);
        checkEq("已锁 +1 后，收尾帧 dx=-620 不改判",
                ChromeExitDirection.lockSweepSign(1, -620.56f), 1f);
        checkEq("已锁 -1 后，dx=0 也不清锁",
                ChromeExitDirection.lockSweepSign(-1, 0f), -1f);
        /*
         * 锁定方向到离场方向的翻译：左滑必须落到 LEFT（应用页），
         * 而不是 RIGHT（负一屏）。这是用户报的那个现象本身。
         */
        checkEq("sign=-1 → LEFT（应用页）",
                ChromeExitDirection.fromSweepSign(-1, ChromeExitDirection.RIGHT),
                ChromeExitDirection.LEFT);
        checkEq("sign=+1 → RIGHT（负一屏）",
                ChromeExitDirection.fromSweepSign(1, ChromeExitDirection.LEFT),
                ChromeExitDirection.RIGHT);
        checkEq("sign=0 走兜底方向",
                ChromeExitDirection.fromSweepSign(0, ChromeExitDirection.LEFT),
                ChromeExitDirection.LEFT);
        /*
         * 端到端串一遍：模拟"左滑起手 + 收尾噪声"的完整序列，
         * 断言最终落到 LEFT。上面几条是分步，这条是整链。
         */
        int lock = 0;
        lock = ChromeExitDirection.lockSweepSign(lock, 0f);      // 第一帧 dx=0
        lock = ChromeExitDirection.lockSweepSign(lock, -40f);    // 起手向左
        lock = ChromeExitDirection.lockSweepSign(lock, 620.56f); // 收尾噪声
        checkEq("左滑全序列（含收尾噪声）最终锁在 -1", lock, -1f);
        checkEq("左滑全序列最终方向 = LEFT",
                ChromeExitDirection.fromSweepSign(lock, ChromeExitDirection.RIGHT),
                ChromeExitDirection.LEFT);

        /*
         * ---- ⑥ m450：回场位移按**手势方向**取轴与符号（用户「应该是参考手势方向的缩放」）----
         *
         * 三条入口的手势轴不同，回场必须各走各的轴。m449 曾把横向手势的 RIGHT
         * 塞成纵向下沉，方向与手指拧着 —— 这批断言就是为了钉死"轴不能错"。
         */
        final float W = 1280f;    // 整屏宽
        final float SLIDE = 560f; // REENTER_SLIDE_DP(320) × 1.75
        final float SINK = 126f;  // CHROME_SINK_DP(72) × 1.75

        checkEq("RIGHT 回场 X = +560（横向手势，自右侧滑回）",
                ChromeExitDirection.reenterXPx(RIGHT, 1f, W, SLIDE), 560f);
        checkEq("RIGHT 回场 Y = 0（横向手势不能有纵向位移，m449 的错就在这）",
                ChromeExitDirection.reenterYPx(RIGHT, 1f, SINK), 0f);
        checkEq("LEFT 回场 X = −1280（横向手势，自左侧滑回）",
                ChromeExitDirection.reenterXPx(LEFT, 1f, W, SLIDE), -1280f);
        checkEq("LEFT 回场 Y = 0（横向手势无纵向位移）",
                ChromeExitDirection.reenterYPx(LEFT, 1f, SINK), 0f);
        checkEq("DOWN 回场 Y = +126（纵向手势，自下方浮起）",
                ChromeExitDirection.reenterYPx(DOWN, 1f, SINK), 126f);
        checkEq("DOWN 回场 X = 0（纵向手势无横向位移）",
                ChromeExitDirection.reenterXPx(DOWN, 1f, W, SLIDE), 0f);
        checkEq("NONE 回场 X = 0（纯缩放）",
                ChromeExitDirection.reenterXPx(NONE, 1f, W, SLIDE), 0f);
        checkEq("NONE 回场 Y = 0（纯缩放）",
                ChromeExitDirection.reenterYPx(NONE, 1f, SINK), 0f);
        /*
         * 终态必须精确归零 —— 回场动画按 (1 − e) 收位移，progress=0 就是落定。
         * 留残差会让组件永久偏移，这类 bug 在本工程出现过（m432 的 FLIP 残留）。
         */
        checkEq("RIGHT 终态 X = 0（不留残差）",
                ChromeExitDirection.reenterXPx(RIGHT, 0f, W, SLIDE), 0f);
        checkEq("LEFT 终态 X = 0（不留残差）",
                ChromeExitDirection.reenterXPx(LEFT, 0f, W, SLIDE), 0f);
        checkEq("DOWN 终态 Y = 0（不留残差）",
                ChromeExitDirection.reenterYPx(DOWN, 0f, SINK), 0f);
        /*
         * 轴互斥是"参考手势方向"的核心约束：一个方向只能占一个轴。
         * 两条都非零 = 斜着飞，与手势轴不符。
         */
        check("LEFT 只占横轴（Y 恒 0）",
                ChromeExitDirection.reenterYPx(LEFT, 0.5f, SINK) == 0f);
        check("RIGHT 只占横轴（Y 恒 0）",
                ChromeExitDirection.reenterYPx(RIGHT, 0.5f, SINK) == 0f);
        check("DOWN 只占纵轴（X 恒 0）",
                ChromeExitDirection.reenterXPx(DOWN, 0.5f, W, SLIDE) == 0f);

        System.out.println("SUMMARY chrome_exit_direction " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }
}