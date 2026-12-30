package cn.aomcarfiled.data;

/** 两个全屏页面共用手势口径；纯计算不持有页面，也不依赖 Android。 */
public final class PageMotionPolicy {

    /**
     * m102（用户：「应用页第一页划到第二页和第二页划到第一页，图标使用缓入
     * 缓出动画」）：交叉淡化的映射曲线。smoothstep p²(3-2p) —— 起步缓、中段
     * 快、收尾缓，两端严格 0/1，0.25 与 0.75 关于 0.5 对称。跟手段与收尾动画
     * 段共用这一条：进度都来自 pageOffset，手感天然连续。
     */
    public static float easeInOut(float p) {
        if (p <= 0f) return 0f;
        if (p >= 1f) return 1f;
        return p * p * (3f - 2f * p);
    }

    /**
     * m104：交叉淡化的进度再映射。氢桌面翻页前段图标全程清晰，我们保留 m102
     * 的缓入缓出淡化，但把起步推迟到 PAGE_FADE_HOLD 之后：前 18% 行程两页
     * 都满不透明（读起来是「整排平移」），剩下的行程重新归一化后照旧走
     * easeInOut（两端严格 0/1、对称、单调）。返回的是「淡化掉的比例」。
     */
    public static final float PAGE_FADE_HOLD = 0.18f;
    public static float fadeProgress(float p) {
        if (Float.isNaN(p) || p <= PAGE_FADE_HOLD) return 0f;
        float q = (p - PAGE_FADE_HOLD) / (1f - PAGE_FADE_HOLD);
        return easeInOut(q);
    }

    /**
     * m105（用户：「图标翻页后会过量位移后回弹」）：翻页收尾的目标偏移。
     *
     * 邻页在 AppGridView.onDraw 里画在 pageOffset ± gridWidth 处，要让终点
     * 那一帧邻页正好落在 0 位，|target| 必须严格等于「图标格自身宽度」。
     * 旧代码拿外层壁纸容器 pageContent 的整屏宽（1280）当目标，而图标格
     * 因 root 左右各 16dp padding 只有 1224 —— 多走 56px，邻页落位时还
     * 偏左 56px；done 回调 applyPage() 把偏移归零，画面就反向跳 56px 回弹。
     * 非法/未测量宽度保底 1px，不给动画喂 0 或 NaN。
     */
    public static float pageTurnTarget(float gridWidth, int dir) {
        float w = validExtent(gridWidth) ? gridWidth : 1f;
        return dir < 0 ? -w : w;
    }

    /**
     * m105：邻页在给定偏移下的落位残差（px）。0 = 新旧两页在终点那一帧
     * 逐像素重合；非 0 就是收尾越过/没到落位点，换数据时必有一次跳变。
     * 绘制与收尾共用这一条，杜绝两处各算一次宽度再次分叉。
     */
    public static float companionLanding(float pageOffset, float gridWidth) {
        float w = validExtent(gridWidth) ? gridWidth : 1f;
        float p = finite(pageOffset) ? pageOffset : 0f;
        if (p == 0f) return 0f;   // 静止态没有邻页，也就没有残差
        return p + (p < 0f ? w : -w);
    }

    /**
     * m437：入场时长统一到负一屏口径（用户「参考负一屏的动画取消，全局统一」）。
     *
     * <h4>为什么是 260</h4>
     *
     * 负一屏入场是 {@code GardenActivity.ROW_IN_MS = 260}，配合
     * {@code DecelerateInterpolator(1.5f)} 与 {@code ROW_SLIDE_DP = 320}。
     * 应用页原来 120ms —— 同样的 320dp 位移只给 120ms，速度是负一屏的两倍多，
     * 读起来是"闪一下"而不是"滑进来"，这正是用户觉得"没有进入动画"的体感来源。
     *
     * 统一后用同一组数字，两个页面的出入场手感才会一致。
     */
    public static final int ENTRY_DURATION_MS = 260;

    /**
     * m437：入场缓动指数，与负一屏 {@code DecelerateInterpolator(1.5f)} 一致。
     *
     * <p>Android 的 {@code DecelerateInterpolator()} 无参构造默认 factor = 1.0，
     * 实际幂次是 2×factor = 2；负一屏显式传 1.5f，幂次 3 —— 尾部收得更缓，
     * 长位移读起来更"沉"。统一取 1.5f。
     */
    public static final float ENTER_DECEL = 1.5f;

    /**
     * m438：**纵向**入场时长（圆钮下移淡入）。
     *
     * <h4>为什么不与横向共用 260</h4>
     *
     * 260ms 是配 320dp（约 560px）横向位移调的。纵向位移只有 0.18 屏
     * （约 230px），不到横向的一半 —— 用同一时长，速度只有横向的 40%，
     * 读起来会"飘"。m58 当年给它定的是 120ms。
     *
     * 但 120ms 也太短：那是 m437 统一前的横向值，当时两个页面节奏都对不上。
     * 这里取 180ms —— 介于两者之间，位移短、收得利落，又不至于一闪而过。
     *
     * 用户确认口径：**左右的滑动统一**，圆钮保留下移淡入（节奏可独立）。
     */
    public static final int ENTER_DURATION_VERTICAL_MS = 180;

    /**
     * m438：按轴向取入场时长。横向 = 与负一屏统一值，纵向 = 圆钮专用值。
     *
     * @param horizontal 是否横向入场
     */
    public static int enterDurationMs(boolean horizontal) {
        return horizontal ? ENTRY_DURATION_MS : ENTER_DURATION_VERTICAL_MS;
    }
    public static final int RETURN_DURATION_MS = 100;
    public static final int EXIT_MIN_DURATION_MS = 60;
    public static final int EXIT_MAX_DURATION_MS = 120;
    /** 右滑回主页的消失补间：固定时长，淡出是主效果。 */
    public static final int EXIT_FADE_DURATION_MS = 150;
    /**
     * m691：三个全屏子页（负一屏 / 应用页 / 设置页）共用的横向滑入滑出幅度（dp）。
     * 与负一屏 ROW_SLIDE_DP、应用页 APP_OUT_SLIDE_DP 同值 320dp，设置页按同一口径。
     */
    public static final int PAGE_SLIDE_DP = 320;
    /**
     * m96 翻页收尾滑行：整屏 300ms 封顶、120ms 兜底，实际时长再由松手速度收紧。
     *
     * m92 是纯路程口径（200ms/60ms）——慢拖到 20% 松手，剩下 80% 也得在 200ms 内
     * 走完，手指速度 0.2px/ms、画面却是 4px/ms 起步，衔接处就是「顿一下再窜出去」。
     * m96 让收尾起点速度等于松手速度：减速曲线的起点速度是 k·d/T，反解 T 即可。
     *
     * m104（仿氢桌面手感，用户选定「保留淡化、只调手感」）：原车氢桌面应用页
     * 翻页是整排图标纯平移、松手后短促减速收住。这里把封顶 300→230、兜底
     * 120→95、减速指数 1.3→1.6：起步更跟手、尾巴收得更利落。
     *
     * m105：「无回弹」只对插值曲线成立；真正让画面回弹的是翻页目标用了
     * 整屏宽而非图标格宽，见 pageTurnTarget / companionLanding。
     */
    public static final int PAGE_SETTLE_MAX_MS = 230;
    public static final int PAGE_SETTLE_MIN_MS = 95;
    /** 收尾减速指数（DecelerateInterpolator 的 factor，实际幂次为 2×factor）。 */
    public static final float PAGE_SETTLE_DECEL = 1.6f;

    /**
     * m436：应用页入场轴向 —— 由打开它的入口方向决定，纯算术，离线可测。
     *
     * <h4>为什么入场轴要跟着入口方向</h4>
     *
     * 同一个应用页有两条入口，桌面离场方向不同：
     *
     * <pre>
     *   圆钮/菜单 → 应用页   整组下沉（DOWN）      → 入场纵向：自上方滑落（m58）
     *   左滑      → 应用页   整组横向左移（LEFT）  → 入场横向：自右侧滑入
     * </pre>
     *
     * 入场必须与离场互逆，否则方向感是拧的。用户报「应用页能加个进入动画」，
     * 实际本页**一直有**入场（m58 的下移淡入），只是左滑入口下方向拧着，
     * 120ms × 0.18 屏的纵向下落落在横向书页语境里读不出来，像没有动画。
     *
     * @param enterDir {@code ChromeExitDirection} 的编号
     * @return true = 横向入场（自右侧滑入），false = 纵向入场（自上方滑落）
     */
    public static boolean enterHorizontal(int enterDir) {
        /*
         * m438：只认 LEFT —— 左滑进应用页走横向，圆钮保留下移淡入（纵向）。
         *
         * <h4>统一的范围是"左右滑动"，不是"所有入口"</h4>
         *
         * 用户原话：「圆钮还是该保留下移淡入，左右的滑动动画效果全局统一」。
         *
         * 所以：
         * <pre>
         *   左滑 → 应用页   横向滑入，参数 = 负一屏（320dp / 260ms / Decelerate(1.5f)）
         *   右滑 → 负一屏   横向滑入，同一组参数（本来就是）
         *   圆钮 → 应用页   纵向「下移淡入」，m58 原样保留
         * </pre>
         *
         * 左右两个方向的滑动参数因此完全一致，这是"全局统一"的真实含义；
         * 圆钮是点按不是横扫，纵向落下更贴点按语义（m53 当初就这么定的），
         * 不参与这条统一。
         *
         * m437 曾把它改成恒 true（连圆钮也横向），方向对了但把手感统一的
         * 范围扩过头了 —— 统一的是**滑动**，不是所有入口。
         */
        return enterDir == 1;   // ChromeExitDirection.LEFT
    }

    /**
     * m436：入场位移幅度（px）。
     *
     * <h4>为什么横向要覆盖默认幅度</h4>
     *
     * 默认口径是 {@code extent × 0.18}，给纵向定的：720p 上约 130px，配 120ms
     * 读作"轻推一下"。但横向**离场**是 {@code APP_OUT_SLIDE_DP=320dp}（约 560px），
     * 入场若仍走 130px，一去一回差 4 倍 —— 回场只看到屏幕边缘一小段抖动。
     *
     * 所以横向入场用离场同量级，两个方向才互逆。纵向不覆盖，保持 m58。
     *
     * @param horizontal 是否横向入场
     * @param outSlidePx 离场滑动量（px），横向时作为入场幅度
     * @param extentPx   屏幕尺寸（横向取宽、纵向取高）
     * @return 入场位移幅度（px）
     */
    public static float enterOffsetPx(boolean horizontal, float outSlidePx, float extentPx) {
        if (horizontal) {
            // 离场量非法时退回过默认口径，别把入场做成 0（那样等于没有动画）
            return outSlidePx > 0f ? outSlidePx : extentPx * ENTER_OFFSET_RATIO;
        }
        return extentPx * ENTER_OFFSET_RATIO;
    }

    /** m436：默认入场位移比例（占屏幕短边），m58 定下的纵向口径。 */
    public static final float ENTER_OFFSET_RATIO = 0.18f;

    private PageMotionPolicy() {}

    /**
     * 翻页收尾时长（ms）：剩余路程 remainPx、松手速度 v0PxPerMs（px/ms）。
     *
     * - 路程口径：整屏按比例给，300ms 封顶、120ms 兜底；
     * - 速度口径：二次减速曲线起点速度 = k·d/T，令其等于 v0 得 T = k·d/v0；
     * - 两者取小：快甩更快收，慢拖退回路程口径（不会拖成慢镜头）；
     * - 速度与目标方向相反时不用速度口径——那是「往回甩」，交给路程。
     */
    public static int pageSettleDuration(float remainPx, float v0PxPerMs, float extent,
                                         float decelFactor) {
        float d = Math.abs(remainPx);
        if (!(d > 0.5f) || !validExtent(extent)) return 0;
        int byDist = Math.max(PAGE_SETTLE_MIN_MS,
                Math.round(PAGE_SETTLE_MAX_MS * Math.min(1f, d / extent)));
        if (!finite(v0PxPerMs) || !finite(decelFactor)) return byDist;
        float v = Math.abs(v0PxPerMs);
        boolean toward = (remainPx > 0f) == (v0PxPerMs > 0f);
        if (v < 0.08f || !toward) return byDist;
        float k = 2f * Math.max(0.1f, decelFactor);
        int byVel = Math.round(k * d / v);
        return Math.max(PAGE_SETTLE_MIN_MS, Math.min(byDist, byVel));
    }

    /** fraction 是剩余路程占整屏的比例，已拖过的路程不再重复计时。 */
    public static int duration(float fraction) {
        if (Float.isNaN(fraction)) fraction = 0;
        float remaining = Math.max(0, Math.min(1, fraction));
        return Math.max(EXIT_MIN_DURATION_MS, Math.round(EXIT_MAX_DURATION_MS * remaining));
    }

    /** 测量尚未完成时原地待命；无限位移可饱和，但不能传给 View 的 translation。 */
    public static float clamp(float distance, float extent) {
        if (!validExtent(extent) || Float.isNaN(distance)) return 0;
        return Math.max(-extent, Math.min(extent, distance));
    }

    /** 拖动末端留三成可见，真正退出的最后一帧由页面统一置零。 */
    public static float alpha(float distance, float extent) {
        if (!validExtent(extent)) return 1;
        return 1 - .7f * Math.min(1, Math.abs(clamp(distance, extent)) / extent);
    }

    public static boolean shouldDismiss(float distance, float velocity, float extent, float density) {
        if (!validExtent(extent) || !finite(distance)) return false;
        float travel = Math.abs(distance);
        if (travel >= extent * .18f) return true;
        // 速度仅作为短程快甩补充；方向相反或单位无效时不能误关页面。
        if (!finite(velocity) || !finite(density) || density <= 0) return false;
        boolean sameDirection = (distance > 0 && velocity > 0) || (distance < 0 && velocity < 0);
        return sameDirection && Math.abs(velocity) / density >= 900 && travel / density > 24;
    }

    /**
     * 到头阻尼：位移按 0.12 倍衰减并在 6dp 封顶，返回已换算好的像素。
     * 只用来表示「没有下一页」，绝不能跟着整页平移，那会变成假翻页。
     */
    public static float edgePull(float distance, float density) {
        if (!finite(distance) || !finite(density) || density <= 0) return 0;
        float dp = Math.max(0, distance) / density;
        return Math.min(6f, dp * .12f) * density;
    }

    /** 右缘微光强度 0~1；24dp 拖满即到上限，非法输入一律熄火。 */
    public static float edgeGlow(float distance, float density) {
        if (!finite(distance) || !finite(density) || density <= 0) return 0;
        return Math.min(1f, Math.max(0, distance / density) / 24f);
    }

    /** 消失漂移占整宽一成：沿手势方向继续走一点，但不横扫出屏。 */
    public static final float EXIT_DRIFT_FRACTION = 0.12f;

    /** 消失漂移像素：方向随 sign 归一（0 视作正向），非法测量回零不漂移。 */
    public static float exitDrift(float extent, float sign) {
        if (!validExtent(extent)) return 0;
        return (sign < 0 ? -1f : 1f) * extent * EXIT_DRIFT_FRACTION;
    }

    /**
     * 淡出漂移口径（3ce）：第三参标记首页右滑回主页——首页只做整页纯淡出，
     * 漂移恒为 0；非首页沿用 UI86 的一成漂移。非法测量一律回零。
     */
    public static float fadeDrift(float extent, float sign, boolean pure) {
        if (pure || !validExtent(extent)) return 0;
        return exitDrift(extent, sign);
    }

    private static boolean validExtent(float extent) {
        return finite(extent) && extent > 0;
    }

    private static boolean finite(float value) {
        return !Float.isNaN(value) && !Float.isInfinite(value);
    }
}
