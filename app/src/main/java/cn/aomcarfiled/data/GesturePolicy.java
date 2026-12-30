package cn.aomcarfiled.data;

/**
 * 全屏手势的纯判定规则（m507）。
 *
 * 为什么单独抽一个不碰 Android 的类：边缘滑动的方向/阈值判定是这批功能唯一的
 * "真值"，必须能被离线 javac 断言直接跑。工程早先踩过坑——把判据写在绘制类里，
 * 而绘制类静态初始化就 new Rect()，挂 android.jar 能编译但一运行就抛 Stub!，
 * 整套检查因拿不到 SUMMARY 被 run.sh 静默跳过（表现为套数少一套却全绿）。
 * 所以这里只留纯算术，overlay 类（FullGestureBar）只负责采集坐标再调用本类。
 *
 * 手势语义：
 *  · 左缘向内横滑       → 返回桌面；
 *  · 右缘向内横滑       → 返回；
 *  · 底部向上滑         → 按 bottomMode（默认短滑回桌面 · 停顿最近任务）。
 */
public final class GesturePolicy {

    /** 三个动作码，与 GlobalActions 的三个入口一一对应。 */
    public static final int ACT_BACK = 1;
    public static final int ACT_HOME = 2;
    public static final int ACT_RECENTS = 3;
    public static final int ACT_NONE = 0;

    /** 起手必须落在屏幕边缘的这个宽度比例内（占对应边长）。 */
    public static final float EDGE_ZONE = 0.12f;
    /** m737：左右缘判定为"滑动"的最小位移（0.06→0.075，720p 下约 54px），减少颠簸路段误触。 */
    public static final float SWIPE_MIN_RATIO = 0.075f;
    /** 底部上滑的最小位移（720p 下约 30px），实车从底缘短滑即可触发最近任务。 */
    public static final float BOTTOM_SWIPE_MIN_RATIO = 0.042f;
    /** 横滑要成立，横向位移必须显著大于纵向（1.2 倍）。 */
    public static final float AXIS_DOMINANCE = 1.2f;
    /** 底部上滑的方向优势比：略放宽容忍斜滑，避免车机手指斜拉不触发。 */
    public static final float BOTTOM_AXIS_DOMINANCE = 0.9f;

    /** 底部上滑模式：0=短滑回桌面·停顿最近任务（默认） 1=仅最近任务 2=仅返回桌面。 */
    public static final int BOTTOM_MODE_HYBRID = 0;
    public static final int BOTTOM_MODE_RECENTS = 1;
    public static final int BOTTOM_MODE_HOME = 2;

    /** 底部感应区宽度档位（占屏幕宽度的百分比）。 */
    public static final int[] BOTTOM_WIDTH_PCT_OPTIONS = {45, 60, 100};
    public static final int BOTTOM_WIDTH_PCT_DEFAULT = 60;

    /** 滑动灵敏度档位（像素阈值：灵敏/标准/防误触，720p 下即 24/32/48px）。 */
    public static final int[] SENSITIVITY_PX_OPTIONS = {24, 32, 48};
    public static final int SENSITIVITY_PX_DEFAULT = 32;

    public static int normalizeBottomMode(int mode) {
        if (mode == BOTTOM_MODE_RECENTS || mode == BOTTOM_MODE_HOME) return mode;
        return BOTTOM_MODE_HYBRID;
    }

    public static int normalizeBottomWidthPct(int pct) {
        int best = BOTTOM_WIDTH_PCT_DEFAULT;
        int bestDiff = Integer.MAX_VALUE;
        for (int opt : BOTTOM_WIDTH_PCT_OPTIONS) {
            int diff = Math.abs(pct - opt);
            if (diff < bestDiff) {
                bestDiff = diff;
                best = opt;
            }
        }
        return best;
    }

    public static String bottomWidthLabel(int pct) {
        int norm = normalizeBottomWidthPct(pct);
        return norm >= 100 ? "全宽" : ("居中 " + norm + "%");
    }

    public static int normalizeSensitivityPx(int px) {
        int best = SENSITIVITY_PX_DEFAULT;
        int bestDiff = Integer.MAX_VALUE;
        for (int opt : SENSITIVITY_PX_OPTIONS) {
            int diff = Math.abs(px - opt);
            if (diff < bestDiff) {
                bestDiff = diff;
                best = opt;
            }
        }
        return best;
    }

    public static String sensitivityLabel(int px) {
        int norm = normalizeSensitivityPx(px);
        if (norm <= 24) return "灵敏（24px）";
        if (norm >= 48) return "防误触（48px）";
        return "标准（32px）";
    }

    public static String bottomModeLabel(int mode) {
        int norm = normalizeBottomMode(mode);
        if (norm == BOTTOM_MODE_RECENTS) return "仅最近任务";
        if (norm == BOTTOM_MODE_HOME) return "仅返回桌面";
        return "短滑桌面 · 停顿最近任务";
    }

    /** "上滑后停顿"的停顿阈值：松手前手指停住超过这个时长即判最近任务。 */
    public static final long HOLD_MS = 320L;

    /*
     * m508 区域示意的固定视觉参数。
     * 为什么放这里：示意只是把 GesturePolicy 已经判定的三条边可视化，几何/透明度
     * 必须与判定同源；同时作为纯常量便于离线断言锚定"示意不改判定、默认不显示"。
     */
    /*
     * m511：示意色块可见度修正。
     * 旧值 0x2B（16.9%）叠在白色背景上只得到 rgb(218,228,247)，对比度约 1.22:1，
     * 车机屏上肉眼等同“不显示”。现在 alpha 提到 0x6B（42%），仍半透明不挡内容；
     * 同时内缘画实线描边、箭头加粗加长，让亮底/暗底都能一眼看出感应区边界。
     */
    /** 示意色块透明度（ARGB）——42%，足够看清区域，又不至于完全挡住应用内容。 */
    public static final int HINT_FILL_COLOR = 0x6B3B74E6;
    /** 示意描边/箭头颜色——强调色，与工程全局 #3B74E6 一致（alpha 80% 让实线边界更清晰）。 */
    public static final int HINT_STROKE_COLOR = 0xCC3B74E6;
    /** 箭头相对边长的比例：太长会戳进屏幕中间，太短看不清（m508 的0.18太细太短）。 */
    public static final float HINT_ARROW_RATIO = 0.30f;
    /** 示意内缘描边线宽（dp）——整条线的边界靠它勾勒。 */
    public static final float HINT_EDGE_LINE_DP = 1.5f;
    /** 箭头线宽（dp）——旧值 2dp 太细，在亮底上和背景混在一起。 */
    public static final float HINT_ARROW_STROKE_DP = 3.5f;

    /*
     * m511：感应区厚度可调（全屏手势 → 感应区厚度）。
     * 为什么做成固定几档而不是连续滑条：车机上是点选操作，滑条既难点又不稳定；
     * 档位覆盖“窄（少挡内容）→ 宽（好触发）”四种常见诉求，默认保持 48dp 不改老用户现状。
     * 厚度只影响悬浮窗的实际像素宽高，不影响 classify 的位移/停顿判定。
     */
    public static final int[] EDGE_THICKNESS_OPTIONS = {24, 32, 48, 64};
    public static final int EDGE_THICKNESS_DEFAULT_DP = 48;

    /** 档位归一：合法档位原样返回，非法值取最近档位（并列时取较窄档），保证永远落在合法集合内。 */
    public static int normalizeThicknessDp(int dp) {
        int best = EDGE_THICKNESS_DEFAULT_DP;
        int bestDiff = Integer.MAX_VALUE;
        for (int opt : EDGE_THICKNESS_OPTIONS) {
            int diff = Math.abs(dp - opt);
            if (diff < bestDiff) {
                bestDiff = diff;
                best = opt;
            }
        }
        return best;
    }

    /** 当前档位在选项表中的下标；非法值返回默认档下标。设置页高亮用。 */
    public static int thicknessIndex(int dp) {
        int norm = normalizeThicknessDp(dp);
        for (int i = 0; i < EDGE_THICKNESS_OPTIONS.length; i++) {
            if (EDGE_THICKNESS_OPTIONS[i] == norm) return i;
        }
        return 2;
    }

    /** 三条边：0=左 1=右 2=底。与 FullGestureBar 的三条触摸条一一对应。 */
    public static final int EDGE_LEFT = 0;
    public static final int EDGE_RIGHT = 1;
    public static final int EDGE_BOTTOM = 2;

    private GesturePolicy() {}

    /**
     * 判定一次边缘手势。
     *
     * @param edge     起手所在边（EDGE_*）
     * @param dx       松手相对起手的横向位移（像素，向右为正）
     * @param dy       松手相对起手的纵向位移（像素，向下为正）
     * @param shortSide 屏幕短边像素，用于把阈值归一到不同分辨率
     * @param heldMs   松手前手指在终点附近停留的时长
     * @return ACT_* 之一
     *
     * 为什么横滑只看"向内"：从右缘往左划（dx<0）才是返回，往外划是手指滑出
     * 屏幕的误触，不该触发。底边上滑 dy<0 为桌面；停顿够久改判最近任务。
     */
    public static int classify(int edge, float dx, float dy, int shortSide, long heldMs) {
        return classify(edge, dx, dy, shortSide, heldMs, BOTTOM_MODE_RECENTS, 0f);
    }

    /**
     * 完整判定入口：支持底部上滑模式与用户自定义灵敏度阈值（px）。
     * minPx <= 0 时沿用默认比例（左右 SWIPE_MIN_RATIO、底部 BOTTOM_SWIPE_MIN_RATIO）。
     */
    public static int classify(int edge, float dx, float dy, int shortSide, long heldMs,
                               int bottomMode, float minPx) {
        if (shortSide <= 0) return ACT_NONE;
        float sideMin = minPx > 0f ? minPx : shortSide * SWIPE_MIN_RATIO;
        if (edge == EDGE_LEFT) {
            // 左缘向右内滑：返回桌面
            if (dx >= sideMin && dx > Math.abs(dy) * AXIS_DOMINANCE) return ACT_HOME;
            return ACT_NONE;
        }
        if (edge == EDGE_RIGHT) {
            // 右缘向左内滑：返回
            if (-dx >= sideMin && -dx > Math.abs(dy) * AXIS_DOMINANCE) return ACT_BACK;
            return ACT_NONE;
        }
        if (edge == EDGE_BOTTOM) {
            float bottomMin = minPx > 0f ? minPx : shortSide * BOTTOM_SWIPE_MIN_RATIO;
            if (-dy >= bottomMin && -dy > Math.abs(dx) * BOTTOM_AXIS_DOMINANCE) {
                int mode = normalizeBottomMode(bottomMode);
                if (mode == BOTTOM_MODE_HOME) return ACT_HOME;
                if (mode == BOTTOM_MODE_RECENTS) return ACT_RECENTS;
                return heldMs >= HOLD_MS ? ACT_RECENTS : ACT_HOME;
            }
            return ACT_NONE;
        }
        return ACT_NONE;
    }

    /** 计算当前拖拽进度 [0, 1]，供跟手贝塞尔气泡 / 药丸横条动画使用。 */
    public static float dragProgress(int edge, float dx, float dy, float minPx) {
        float threshold = Math.max(12f, minPx);
        float raw = 0f;
        if (edge == EDGE_LEFT) raw = dx;
        else if (edge == EDGE_RIGHT) raw = -dx;
        else if (edge == EDGE_BOTTOM) raw = -dy;
        if (raw <= 0f) return 0f;
        float p = raw / threshold;
        return p > 1f ? 1f : p;
    }

    /** 起手点是否落在某条边的感应区内。x/y 为屏幕绝对像素。 */
    public static boolean inEdge(int edge, float x, float y, int width, int height) {
        if (width <= 0 || height <= 0) return false;
        if (edge == EDGE_LEFT) return x <= width * EDGE_ZONE;
        if (edge == EDGE_RIGHT) return x >= width * (1f - EDGE_ZONE);
        if (edge == EDGE_BOTTOM) return y >= height * (1f - EDGE_ZONE);
        return false;
    }
}
