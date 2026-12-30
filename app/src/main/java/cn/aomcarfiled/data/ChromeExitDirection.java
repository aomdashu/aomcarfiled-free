package cn.aomcarfiled.data;

/**
 * m433：桌面整组组件离场/回场的**方向**。
 *
 * <h4>为什么从 boolean 换成枚举</h4>
 *
 * 原来只有一个 {@code sChromeReenterDown} 布尔，表达"是否下沉"。它只够服务
 * 三类入口里的一种：
 *
 * <pre>
 *   菜单/圆钮 → 应用页   下沉（moveDown=true）
 *   右滑      → 负一屏   纯缩放（false）
 *   m433 左滑 → 应用页   横向左移（需要新维度）
 * </pre>
 *
 * 加第三条路时，boolean 装不下"左移"这个方向 —— 硬塞的话会出现
 * "左滑也用下沉位移"的错向。所以换成四值枚举，每个值自带位移轴与正负号。
 *
 * <h4>为什么放在 data 包且不引用 Android 类</h4>
 *
 * 离线断言用纯 javac 跑，一旦类里出现 {@code android.view.View} 之类就会
 * 在运行时抛 {@code Stub!}，整套检查静默失败（这个坑本工程踩过：
 * 表现为套数少一套却"全绿"）。所以"方向 → 位移量"这件纯算术必须放在这里，
 * 由绘制/动画层去调 {@link #translationXPx} / {@link #translationYPx}。
 */
public final class ChromeExitDirection {

    private ChromeExitDirection() {
    }

    /** 无位移（跟手时用）：只缩放着色，不动位置。 */
    public static final int NONE = 0;
    /** 往左推：桌面横向左移，应用页从右侧进来。m433 左滑打开应用页。 */
    public static final int LEFT = 1;
    /** 往右推：m38 右滑打开负一屏，只有缩放淡出、没有横向位移。 */
    public static final int RIGHT = 2;
    /** 往下沉：菜单/圆钮打开应用页的旧路径（m53），补偿绕中心缩放带来的上飘。 */
    public static final int DOWN = 3;

    /**
     * 离场位移比例：整组组件沿方向移动多少个 {@code baseDp}。
     *
     * <p>LEFT 取满（1.0）—— 横向切页就该把当前页整块推走；
     * DOWN 取 1.0 但基准是 {@code CHROME_SINK_DP}（72dp，只补偿上飘，不是整屏）；
     * RIGHT 与 NONE 都是 0 —— 右滑打开负一屏历来只有缩放淡出，加位移会
     * 改变既有手感，且负一屏本身就是覆盖式页面，没有"横向推走"的语义。
     */
    public static float outRatio(int dir) {
        switch (dir) {
            case LEFT:
            case DOWN:
                return 1f;
            case RIGHT:
            case NONE:
            default:
                return 0f;
        }
    }

    /** 该方向是否用横轴位移（否则用纵轴）。 */
    public static boolean isHorizontal(int dir) {
        return dir == LEFT || dir == RIGHT;
    }

    /** 位移的正负号：左移为负、下移为正，其余为 0。 */
    public static int sign(int dir) {
        switch (dir) {
            case LEFT:
                return -1;
            case DOWN:
                return 1;
            case RIGHT:
            case NONE:
            default:
                return 0;
        }
    }

    /**
     * 按进度算出 X 方向位移（px）。
     *
     * @param dir      方向（{@link #LEFT} 等）
     * @param progress 0 = 原位，1 = 完全离场
     * @param basePx   该方向的基准距离（px）
     */
    public static float translationXPx(int dir, float progress, float basePx) {
        if (!isHorizontal(dir)) return 0f;
        return sign(dir) * basePx * outRatio(dir) * clamp01(progress);
    }

    /** 按进度算出 Y 方向位移（px）。 */
    public static float translationYPx(int dir, float progress, float basePx) {
        if (isHorizontal(dir)) return 0f;
        return sign(dir) * basePx * outRatio(dir) * clamp01(progress);
    }

    /**
     * 恢复时的方向是否还需要"自下方上浮"。
     *
     * <p>只有 DOWN 需要：它离场时下沉，回场自然从下方回来。LEFT 从右侧回来
     * （横向），RIGHT/NONE 只有缩放。旧代码用 {@code sChromeReenterDown}
     * 一个布尔判它，换成方向后语义更清楚。
     */
    public static boolean reenterFromBelow(int dir) {
        return dir == DOWN;
    }

    /**
     * m449（用户「应用页返回桌面的动画复制给负一屏」）：**回场**该用哪个方向。
     *
     * <h4>为什么离场和回场要分开定方向</h4>
     *
     * 离场方向是"页面往哪儿走"，回场方向是"页面从哪儿回来"，两者不必是镜像。
     * 负一屏就是这种情况：
     *
     * <pre>
     *   离场  RIGHT  纯缩放淡出（m38 定的手感，横移会破坏"覆盖式页面"的语义）
     *   回场  需要带位移 —— 与 DOWN 一致
     * </pre>
     *
     * 为什么要带位移：整组是绕**屏幕中心**缩放的（`View.setScaleX` 的默认轴心）。
     * 缩到 0.86 时，底部圆钮（y≈654）会向上飘约 32px（离中心 654-360=294，
     * 294×0.14≈41px 实际内收，观感是"上飘"）。m53 当初给应用页加 72dp 下沉，
     * 就是为了把这个上飘盖成净向下；负一屏有**同一个几何问题**，之前没盖，
     * 所以两条路径回桌面的观感不一样。
     *
     * <h4>为什么不是直接改 outRatio(RIGHT)</h4>
     *
     * 那会连**离场**一起改 —— 进负一屏时桌面整组横移一屏，与 m38 定下的
     * "覆盖式页面只缩放"冲突，用户没要求改进入负一屏的手感。所以只在这里
     * 给回场单独映射，离场保持零位移。
     *
     * @param exitDir 该次跳转用的离场方向
     * @return 回场时用于计算位移的方向
     */
    public static int reenterDir(int exitDir) {
        // RIGHT 本身横轴且比例为 0，直接拿来算位移会得到"有横轴、零幅度"，回场没位移。
        // 映射到 DOWN 才能拿到 72dp 的纵向下沉基准。
        if (exitDir == RIGHT) return DOWN;
        return exitDir;
    }

    /** 名字，只给日志/断言用，不要拿去做分支。 */
    public static String nameOf(int dir) {
        switch (dir) {
            case LEFT:
                return "左移";
            case RIGHT:
                return "右滑";
            case DOWN:
                return "下沉";
            case NONE:
            default:
                return "无";
        }
    }

    /**
     * m435：横扫方向锁 —— 纯算术，离线可测。
     *
     * <h4>为什么需要"锁"而不是每帧重算</h4>
     *
     * 旧实现用「达阈值那一帧的 dx 符号」定方向。实测日志（左滑 1100→700）：
     *
     * <pre>
     *   trackSweep dx=-40.0       ← 起手，方向明确向左
     *   trackSweep dx=+620.56     ← 收尾伪事件，curX=1629 已超出 1280 屏宽
     *   FIRED → onBlankSwipeRight(负一屏)   ← 左滑开成了负一屏
     * </pre>
     *
     * 手指一帧不可能横移 500px 且越过屏幕边界；这类事件来自触摸驱动的收尾
     * 伪事件。但根子不在"伪事件"，在**判据选错了变量**：手势方向在起手几十
     * 毫秒内就定了，拿最后一帧去定，等于把结论交给最不可靠的那一帧。
     *
     * <h4>规则</h4>
     *
     * <pre>
     *   首次调用（locked == 0）且 dx != 0  → 按 dx 符号锁定
     *   已锁定                              → 原样返回，无视当前 dx
     *   dx == 0 且未锁定                    → 仍返回 0，留给下一帧
     * </pre>
     *
     * @param locked 已锁定的方向（1 右 / -1 左 / 0 未定）
     * @param dx     当前帧相对起点的横向位移
     * @return 锁定后的方向
     */
    public static int lockSweepSign(int locked, float dx) {
        if (locked != 0) return locked;
        if (dx > 0f) return 1;
        if (dx < 0f) return -1;
        return 0;
    }

    /**
     * 把锁定方向翻译成离场方向。
     *
     * @param sign    1 右滑 / -1 左滑
     * @param unknown 未定（sign==0）时的兜底方向
     */
    public static int fromSweepSign(int sign, int unknown) {
        if (sign > 0) return RIGHT;
        if (sign < 0) return LEFT;
        return unknown;
    }

    private static float clamp01(float p) {
        if (p < 0f) return 0f;
        if (p > 1f) return 1f;
        return p;
    }

    /**
     * m450（用户「应该是参考手势方向的缩放」）：回场位移的**幅度**，单位 dp。
     *
     * <h4>为什么回场要单独定一个量，而不是复用离场的 {@link #outRatio}</h4>
     *
     * 负一屏的离场与回场不是镜像：
     *
     * <pre>
     *   离场  RIGHT  纯缩放零位移（m38 定的"覆盖式页面"手感，不改）
     *   回场       要横向位移 —— 因为手势是横向的
     * </pre>
     *
     * 复用 {@code outRatio(RIGHT)=0} 会让回场也没位移；上次（m449）改成纵向下沉
     * 又错在**轴**上：右滑是横向手势，给它加纵向位移，观感与手势方向拧着。
     *
     * <h4>为什么是 320dp</h4>
     *
     * 与负一屏底栏自身的滑出量同源（{@code GardenActivity.ROW_SLIDE_DP = 320}）。
     * 取整屏宽（1280px）会让桌面组件"从屏幕外飞入"，动作太大；320dp≈560px
     * 是一段温和的横向偏移，既看得出方向，又不喧宾夺主。
     */
    public static final int REENTER_SLIDE_DP = 320;

    /**
     * m450：回场沿 X 轴的位移（px）—— 按**手势方向**取轴与符号。
     *
     * <h4>符号为什么这样定</h4>
     *
     * 手势方向即页面方位（见 {@code SlotGrid} 的说明）：负一屏挂在桌面右边，
     * 右推就是把桌面往左推、露出右边那一页。所以回场时桌面从**右侧**滑回，
     * 起始 translationX 为正。
     *
     * <pre>
     *   LEFT  左滑进应用页  → 起始 −fullWidth（自左侧滑回，现状不变）
     *   RIGHT 右滑进负一屏  → 起始 +slide（自右侧滑回，m450 新增）
     *   DOWN  圆钮（纵向）  → 本函数返回 0，纵向量见 reenterYPx
     * </pre>
     *
     * @param dir          回场方向（离场方向，不经过任何映射）
     * @param progress     1 = 首帧（完全偏移），0 = 终态（回到原位）
     * @param fullWidthPx  整屏宽（LEFT 用）
     * @param slidePx      {@link #REENTER_SLIDE_DP} 换算成 px（RIGHT 用）
     */
    public static float reenterXPx(int dir, float progress, float fullWidthPx, float slidePx) {
        if (dir == LEFT) return -fullWidthPx * clamp01(progress);
        if (dir == RIGHT) return slidePx * clamp01(progress);
        return 0f;
    }

    /**
     * m450：回场沿 Y 轴的位移（px）。
     *
     * <p>只有 DOWN 需要：它是**纵向**手势（圆钮点按后整组下沉），回场自下方上浮，
     * 补偿绕中心缩放造成的圆钮上飘。横向手势（LEFT/RIGHT）一律返回 0 ——
     * 这正是 m449 的错误所在：给横向手势的 RIGHT 硬塞了纵向 126px。
     *
     * @param dir       回场方向
     * @param progress  1 = 首帧，0 = 终态
     * @param sinkPx    下沉基准（{@code CHROME_SINK_DP} 换算成 px）
     */
    public static float reenterYPx(int dir, float progress, float sinkPx) {
        if (dir == DOWN) return sinkPx * clamp01(progress);
        return 0f;
    }
}
