package cn.aomcarfiled.widget;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;

import java.util.ArrayList;
import java.util.List;

import cn.aomcarfiled.ui.Ui;
import cn.aomcarfiled.data.MediaShape;
import cn.aomcarfiled.data.NavigationLayoutPolicy;
import cn.aomcarfiled.data.TimeCardSizing;

/**
 * 格子版式的承载层。取代 M2 的流式墙。
 *
 * 为什么必须换：原桌面是「格子绑定」的——地图固定在左半屏、换预设时格子里放的东西
 * 跟着保留、分隔条拖的是格子之间的比例。流式墙这三件都做不到，它只知道"把卡片排一排"。
 *
 * 这一层只干四件事：算格子矩形、把子 View 摆进去、处理分隔条、处理"长按拾起 → 拖到
 * 另一格 → 交换"。格子里放什么、放不下时怎么缩，仍然是 WidgetView 自己的事——
 * 组件绘制层一行没改，这是这次重构刻意留的接缝。
 *
 * 子 View 约定（顺序即坐标）：
 *   有地图位：child 0 = 地图位，child 1..n = 格子 0..n-1
 *   无地图位：child 0..n-1 = 格子 0..n-1
 * 每个格子一定有子 View：放了组件就是 WidgetHost，没放就是 EmptySlotView。
 * 这样命中测试就是"rect 包含点"，不需要再维护一张映射表。
 */
public class SlotGrid extends ViewGroup {

    public interface Callback {
        /** 长按组件没拖动就松手：出这个组件的菜单。 */
        void onWidgetMenu(WidgetView wv, int slot);

        /** 拖到另一格：交换两格内容。 */
        void onSwap(int from, int to);

        /** 点了空格子。 */
        void onEmptySlot(int slot);

        /** 点了地图位。 */
        void onMapSlot();

        /** 长按桌面空白。 */
        void onBlankMenu();

        /**
         * 桌面任意处右滑（手指从左向右）：打开负一屏。
         *
         * 方向按页面方位定：桌面是第 0 页，负一屏挂在它的右边，右推就是"把桌面
         * 往左推、露出右边那一页"；回来的动作自然是负一屏里往左推。进出互为镜像，
         * 不出现"进去一个方向、出来还是那个方向"的拧巴感。
         */
        void onBlankSwipeRight();

        /**
         * m433（用户「主页增加左滑手势打开应用页」）：桌面任意处左滑
         * （手指从右向左）：打开应用页。
         *
         * <p>与 {@link #onBlankSwipeRight()} 是镜像关系：右推露出右边的负一屏，
         * 左推露出左边的应用页。两个方向都走同一套跟手机制（{@link SwipeProgressListener}），
         * 进度语义一致 —— 手指拖到一半就收一半，不会"一个方向跟手、另一个不跟手"。
         */
        void onBlankSwipeLeft();

        /**
         * m433：跟手**开始时**上报方向（true = 右滑，false = 左滑）。
         *
         * <p>需要它是因为跟手期间每帧都要按方向决定位移轴，而
         * {@link #onBlankSwipeRight()} / {@link #onBlankSwipeLeft()} 只在
         * **到达阈值**时才回调 —— 等那时才定方向，前半程已经画错了。
         */
        void onSwipeDirection(boolean towardRight);

        /** 分隔条拖动结束，新的比例。 */
        void onRatioChanged(float ratio);

        /**
         * m303：导航卡白条拖动结束，新的「导航卡占宿主高度」比例。
         *
         * 与 onRatioChanged 分开的理由：那个改的是「地图 : 组件」的主分隔比例
         * （写 layout_ratio），这个改的是导航卡自己的高度（写 nav_ratio）。
         * 两者作用对象、持久化键、默认值都不同，合并会让宿主那头无法区分。
         *
         * 也不需要在这里做 navTransient 保护 —— 这条白条只在导航期间存在，
         * 不落盘等于白拖。
         */
        void onNavRatioChanged(float navRatio);

        /**
         * m305：导航白条**拖动中**（每次 MOVE）的实时比例。
         *
         * 与 onRatioDragging 分开：那个服务的是主分隔（地图 : 组件），
         * 宿主在它里面做的是"收起悬浮地图"这类事；导航白条需要的是
         * 「立刻重摆 NavPanelView」，因为它的位置不随 SlotGrid bounds 变化。
         */
        void onNavRatioDragging(float navRatio);

        /**
         * 分隔条拖动中（每次 MOVE）。
         *
         * 原本用来让悬浮地图跟手，但每帧重排高德窗口太贵；m127 起有地图位时
         * 宿主在 onRatioDragBegin() 先藏起它，这里只做稀疏补收，松手才贴回。
         * 没有地图位的版式仍按旧语义跟手。
         */
        void onRatioDragging(float ratio);

        /**
         * 主分隔条（地图 : 组件）真正开始拖动（越过 slop 的第一帧）。
         * m127：宿主据此先收起悬浮高德，拖动期间不再重发 showmap。
         */
        void onRatioDragBegin();

        /** 主分隔条松手或手势被取消：宿主恢复一次悬浮地图贴位。 */
        void onRatioDragEnd();

        /**
         * m501：导航卡下沿那条白条点一下 —— 导航卡与列顶第一张卡上下对调。
         * default 空实现，避免自检桩（CheckLayout）被迫跟着实现；只有桌面
         * 宿主（HomeActivity）需要响应。
         */
        default void onNavGripClick() { }

        /** 分隔条点一下：两侧对调。 */
        void onFlip();

        /** 长按分隔条：恢复默认比例 / 默认权重。 */
        void onRatioReset();

        /** 右栏行高拖动中：行权重变了。 */
        void onGridDragging(float[] weights);

        /** 右栏行高拖动结束：权重落盘。 */
        void onGridChanged(float[] weights);

        /** 非编排版式（三卡布局）缝上点一下：对调第 index 与 index+1 张卡。 */
        void onSwapRows(int index);

        /** 视频壁纸手势切换（空白处单指上下划）：+1 下一个、-1 上一个。 */
        void onVideoSwitch(int direction);
    }

    /**
     * m38：右滑去负一屏的跟手进度。拖到触发阈值之前逐帧上报 0..1，宿主据此
     * 实时缩放/淡出桌面组件；达到阈值时仍走 onBlankSwipeRight()，松手未达标
     * 或手势转向则 onSwipeCancel() 回弹。接口独立，不动 Callback 的既有实现。
     */
    public interface SwipeProgressListener {
        void onSwipeProgress(float progress);
        void onSwipeCancel();
    }

    public void setSwipeProgressListener(SwipeProgressListener l) { swipeProgress = l; }

    /**
     * m101：拖卡 / 拖分隔条进行中。宿主在这段时间绝不重建卡片
     * （主副格跟导航态换卡时会查这一位），否则长按手势直接断掉。
     */
    public boolean isDragBusy() {
        return picked || moving || pickedChild >= 0 || dividerMode;
    }

    public static final int GAP_DP = 4;
    private static final int DIVIDER_TOUCH_DP = 14;
    /** 沿边界方向，离小白条多远还算"抓住它"（见 inDivider）。 */
    private static final int GRIP_REACH_DP = 120;
    /** 时间卡收起态：屏幕边缘的小标签（2026-11-05 野菜参照"屏幕边上留个小标签"）。 */
    private final android.graphics.RectF timeTab = new android.graphics.RectF();
    private boolean hasTimeTab;
    private int timeRowIdx = -1;
    private boolean tabGrabbed;
    private final Paint pTab = new Paint(Paint.ANTI_ALIAS_FLAG);
    private LayoutPreset preset = LayoutPreset.byId(LayoutPreset.DEFAULT);
    private int slotCount;
    /** 三卡布局里地图位所在格（0..2）；其他版式恒 0，不读。 */
    private int mapSlot;
    private float ratio = 0.56f;
    private boolean flip;
    /** 上一轮测量里分栏方向的可用尺寸，拖动限位用（与 frame() 完全对齐）。 */
    private int spanW;
    private int spanH;

    private final List<Rect> slotRects = new ArrayList<>();
    private final Rect mapRect = new Rect();
    /**
     * m250：导航卡落位（内容区坐标）。它不是子 View —— 宿主另挂一个 NavPanelView，
     * layout 时按这个矩形摆。非导航态 {@link #navVisible} 为 false，其余字段无效。
     */
    private final Rect navRect = new Rect();

    /** 上一轮应用的导航几何（m720：变化后补排一次，见 navRect 赋值处的注释）。 */
    private boolean lastNavVisible;
    private final Rect lastNavRect = new Rect();

    private final Runnable relayoutOnce = new Runnable() {
        @Override public void run() {
            requestLayout();
        }
    };
    private boolean navVisible;
    private boolean navCompact;
    /** 被导航卡盖住的那条横缝的中心 y（-1 = 无）。 */
    private int navBottomForGrip = -1;
    /** m303：导航卡下沿那条专用白条（内容区坐标）；空 = 导航卡不在场。 */
    private final Rect navGripRect = new Rect();
    /** m502：换位档导航卡上沿那条专用白条；默认档为空。 */
    private final Rect navGripTopRect = new Rect();
    /** m303：导航卡的宿主槽位下标（拖白条时分母取它那一格的高度）。 */
    private int navHostSlotIndex = -1;
    /**
     * 导航态临时几何标记：true 时**禁止**把行权重写回 Prefs。
     *
     * 分隔条照旧能拖（画面跟手、实时重排），但拖动结果只活在这次测量里 ——
     * 导航结束宿主重新 applyLayout() 读持久化权重，几何自己回原位。这是需求
     * 里「导航期间临时尺寸调整不写回用户原配置」的唯一实现点，别在别处再加
     * 写盘路径。
     */
    private boolean navTransient;
    /** 每一条可拖动边界：可视矩形 + 方向 + 它是第几条缝。 */
    private final List<Rect> gripRects = new ArrayList<>();
    private final List<Boolean> gripVertical = new ArrayList<>();
    private final List<Integer> gripIndex = new ArrayList<>();
    /** 右栏的行高权重。拖动时改的就是这个数组。 */
    private float[] rowWeights;   // split=行高权重；三卡布局横屏=列宽、竖屏=行高（键按方向分存）
    /** 每个格位放的是哪张卡。 */
    private java.util.List<String> slotIds;
    /** split 的槽位 → 卡 id 编排（frame 产生）；null = 槽位顺序即卡列表顺序。 */
    private String[] slotOrder;

    /** 小白条：分隔条上那根可以抓的短条，比轨道粗、比轨道亮。 */
    private final Paint gripPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final int GRIP_IDLE_ALPHA = 110;
    private static final int GRIP_ACTIVE_ALPHA = 235;
    private final RectF tmp = new RectF();

    private Callback callback;

    // ---- 手势：拾起拖动 ----
    private final int touchSlop;
    private final Runnable pickupTask = new Runnable() {
        @Override
        public void run() {
            pickUp();
        }
    };
    private final Runnable blankTask = new Runnable() {
        @Override
        public void run() {
            blankFired = true;
            if (callback != null) callback.onBlankMenu();
        }
    };
    private boolean picked;
    private boolean moving;
    /** 拖卡进行中，卡片中心悬停的目标格下标；-1 = 无。画一圈高亮提示落点。 */
    private int hoverSlot = -1;
    private final Paint hoverPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean blankFired;
    /** DOWN 落在空白上：后续手势由本类的 onTouchEvent 接管（判定右滑 / 长按）。 */
    private boolean blankDown;
    private boolean blankSwiped;
    /** m38：右滑跟手中（未达触发阈值），用于松手回弹。 */
    private boolean swipeTracking;
    private SwipeProgressListener swipeProgress;
    private int pickedChild = -1;
    private float downX;
    private float downY;
    /**
     * m435：本次横扫的**方向**，进入跟手那一帧就锁定，此后不再改判。
     *
     * <h4>为什么必须锁（真机 + 模拟器双重证据）</h4>
     *
     * 旧实现用「达阈值那一帧的 dx 符号」定方向。实测日志：
     *
     * <pre>
     *   trackSweep dx=-34.0      ← 左滑，方向明确
     *   trackSweep dx=+521.7263  ← 收尾伪事件，curX=1530 已超出 1280 屏宽
     *   FIRED → onBlankSwipeRight(负一屏)   ← 左滑开成了负一屏
     * </pre>
     *
     * 手指一帧不可能横移 500px 并越过屏幕边界，这类事件来自触摸驱动的收尾
     * 伪事件（LDPlayer 的 input swipe 会稳定复现，真机上同样出现）。
     *
     * 更根本的问题不是"伪事件"本身，而是**判据选错了变量**：手势方向在用户
     * 起手后的头几十毫秒就确定了，用最后一帧去定方向，等于把整条手势的
     * 结论交给最不可靠的那一帧。所以这里改成锁定语义 —— 进入跟手时定一次，
     * 之后无论来什么噪声都不再改判。
     *
     * 用 0 表示"尚未定"，与 ChromeExitDirection.NONE 的语义一致。
     */
    private int swipeDirSign;

    // ---- 手势：分隔条 ----
    private boolean dividerMode;
    private boolean dividerMoved;
    private boolean dividerReset;
    /**
     * m127：主分隔条（地图宽高）本轮是否真的拖过。只在越过 slop 后立，
     * 松手 / CANCEL / 新一轮 DOWN 时清；普通点击和长按复位不会触发隐藏。
     */
    private boolean ratioDragActive;
    private float dividerBaseRatio;
    /** 正在拖的那条边界在 gripRects 里的下标。 */
    private int activeGrip = -1;
    /** 按下那一刻的权重副本：拖动一律基于它算，不是每帧在上一帧结果上叠。 */
    private float[] baseRowW;
    private int dividerBaseFirstHeight;
    private int[] dividerBaseSegments = new int[0];
    /** 右栏列数 / 桌面卡总数，来自最近一次测量。 */
    private int gridCols;
    private int gridRows;

    // ---- 跨列数过渡（2026-11-04）----
    /*
     * 右栏从「一列上下」切到「左右两列」时，几何是硬跳的：一帧之内时间卡从
     * 顶部小卡变成整列大卡、音乐卡从满宽变成窄列。眼睛看到的是"眨眼换版"。
     *
     * 卡片只有一份 View，没法同时以小卡和大卡两种形态存在，所以做法是
     * **旧画面快照 + 新布局**叠一起：变之前先存一张位图，新布局画完盖在上面
     * 淡出，同时以顶边为锚点往上收。视觉上就是"小卡往上收着淡出、第二列
     * 渐渐浮出来"，代价只有一张半分辨率位图，用完立刻回收。
     */
    /** 过渡时长：短到不挡手，长到眼睛能接住。 */
    private static final int FADE_MS = 200;
    /** 位图缩放：右栏 460×690 全分辨率要 1.2MB，半分辨率 + RGB_565 只要 ~150KB。 */
    private static final float FADE_SCALE = 0.5f;
    /** 收起幅度：整块压到 9 成高。再多就像被折叠，不像"往上收"。 */
    private static final float FADE_SHRINK = 0.10f;
    private Bitmap fadeBmp;
    private long fadeStart;
    /** 快照对应的目标矩形（旧右栏的并集），也当绘制位置用。 */
    private final Rect fadeDst = new Rect();
    private final Paint fadePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    /** 抓快照期间要停掉淡出层的绘制，否则快照会把"正在淡的旧旧画面"也拍进去。 */
    private boolean capturingFade;
    /**
     * 已废弃（2026-11-18）：原为「长按小白条恢复默认布局」的定时器任务，DOWN 抓到白条
     * 后 postDelayed，按住约 500ms 未越过 slop 就触发 onRatioReset，把比例/行高/卡数
     * 全量恢复默认。用户反馈「按住小白条停顿一下再拖」会被误判成长按、布局被重置，
     * 而期望小白条只调大小、绝不重置。现已删除两处 postDelayed 预约，此任务永不触发；
     * 保留空壳只为不改动大量 removeCallbacks/dividerReset 引用。onRatioReset 接口与宿主
     * 实现保留但不再被调用。
     */
    private final Runnable dividerHoldTask = new Runnable() {
        @Override
        public void run() {
            // 长按复位已取消：小白条只调整大小，不恢复默认布局。
        }
    };

    public SlotGrid(Context c) {
        super(c);
        setClipToPadding(false);
        setWillNotDraw(false);
        /*
         * 必须消费 DOWN。
         *
         * View 只有在消费了 ACTION_DOWN 之后才会继续收到同一手势的 MOVE/UP。
         * 长按判定在本类里，若没有一个"可点击"的兜底，DOWN 会变成无人处理，
         * 长按计时器照样触发、松手时的 UP 却再也送不到这里 —— 菜单永远不出现。
         * M2 在流式墙上踩过这个坑，这里同样一行不能少。
         */
        setClickable(true);
        touchSlop = ViewConfiguration.get(c).getScaledTouchSlop();
        gripPaint.setColor(Ui.TEXT);
        gripPaint.setAlpha(GRIP_IDLE_ALPHA);
        hoverPaint.setStyle(Paint.Style.STROKE);
        hoverPaint.setStrokeWidth(Ui.dpf(getContext(), 3));
        hoverPaint.setColor(Ui.ACCENT);
    }

    public void setCallback(Callback cb) {
        this.callback = cb;
    }

    /** 松手后小白条恢复常态。只在真的亮着时重绘，避免多余的 invalidate。 */
    private void resetGrip() {
        if (gripPaint.getAlpha() != GRIP_IDLE_ALPHA) {
            gripPaint.setAlpha(GRIP_IDLE_ALPHA);
            invalidate();
        }
    }

    /** 主分隔拖动的统一收尾：UP / CANCEL / 下一次 DOWN 都走这里，保证只通知一次。 */
    private void endRatioDrag() {
        if (!ratioDragActive) return;
        ratioDragActive = false;
        if (callback != null) callback.onRatioDragEnd();
    }

    public void setLayout(LayoutPreset p, int slots, float ratio, boolean flip) {
        setLayout(p, slots, ratio, flip, null, null);
    }

    /**
     * @param rowW 右栏行高权重，null = 按卡型默认
     * @param ids  每个格位放的是哪张卡（编排配对 + 默认行高按卡型取值）
     */
    public void setLayout(LayoutPreset p, int slots, float ratio, boolean flip,
                          float[] rowW, java.util.List<String> ids) {
        setLayout(p, slots, ratio, flip, rowW, ids, 0);
    }

    /**
     * @param mapSlot 三卡布局的地图位格序号（0..2）。其余版式忽略 —— 它们的地图位
     *                几何由 frame() 自己定，没有"第几格"这个自由度。
     */
    public void setLayout(LayoutPreset p, int slots, float ratio, boolean flip,
                          float[] rowW, java.util.List<String> ids, int mapSlot) {
        this.preset = p == null ? LayoutPreset.byId(LayoutPreset.DEFAULT) : p;
        // m148：竖屏布局传 -1（地图不在双卡横排链里），其余版式仍钳 0..2
        this.mapSlot = "portrait".equals(preset.id)
                ? -1 : Math.max(0, Math.min(2, mapSlot));
        this.slotCount = Math.max(0, slots);
        this.ratio = ratio;
        this.flip = flip;
        this.rowWeights = rowW == null ? null : rowW.clone();
        this.slotIds = ids;
        requestLayout();
        invalidate();
    }

    private int gap() {
        return Ui.dp(getContext(), GAP_DP);
    }

    /**
     * m250：导航卡落位（内容区坐标）。宿主据此摆放自己挂的 NavPanelView。
     *
     * <p>返回的是**内部矩形本身**，调用方只读不改 —— 每帧都会被 onMeasure 重写。
     */
    public Rect navBounds() {
        return navRect;
    }

    public boolean navCardVisible() {
        return navVisible;
    }

    /**
     * m251：按当前参数**同步**重算一次几何（只为让导航卡判定/测验拿到新值）。
     *
     * <p>为什么要它：{@link #setLayout} 只是记住参数并 requestLayout，真正的几何
     * 要等下一次 onMeasure 才写进 navRect/navVisible。宿主在 setLayout 之后立刻问
     * 「这次摆得下吗」，拿到的还是**上一轮**的答案 —— 实测就因此把可见的导航卡
     * 判成 NAV_DEGRADED_TO_HIDDEN，调试面板记下一条假事件。
     *
     * <p>只算、不摆子 View、不发布局请求：测量与摆放仍由 onMeasure/onLayout 干，
     * 这里把 frame() 的结果按同样的口径抄进字段。代价是导航进出时多算一次 frame
     * （几微秒级），换来宿主拿到的是「这一轮」的真值。
     */
    public void syncNavigationGeometry() {
        if (getWidth() <= 0 && getHeight() <= 0) return;
        int availW = getWidth() - getPaddingLeft() - getPaddingRight();
        int availH = getHeight() - getPaddingTop() - getPaddingBottom();
        if (availH <= 0) {
            availH = getResources().getDisplayMetrics().heightPixels
                    - getPaddingTop() - getPaddingBottom();
        }
        if (availW <= 0 || availH <= 0) return;
        LayoutPreset.Frame f = preset.frame(getContext(), availW, availH,
                gap(), slotCount, ratio, flip, null, rowWeights,
                slotIds == null ? null : slotIds.toArray(new String[0]), mapSlot);
        navVisible = f.hasNav();
        navRect.set(f.navArea);
        navCompact = f.navCompact;
        navBottomForGrip = f.navBottomForGrip;
    }

    /** 导航卡是否吃紧凑档（只留转向图标 + 距离 + 关键道路）。 */
    public boolean navCardCompact() {
        return navCompact;    }

    /** 导航态临时几何：true 时行权重的拖动结果不落盘。自检断言用。 */
    public boolean navGeometryTransient() {
        return navTransient;
    }

    /** 内容区坐标 → 本 View 坐标（导航卡在父容器里的位置）。 */
    public void navBoundsInView(Rect out) {
        out.set(navRect);
        out.offset(getPaddingLeft(), getPaddingTop());
    }

    private boolean hasMapChild() {
        return preset.hasMap;
    }

    private int slotOfChild(int childIndex) {
        return childIndex - (hasMapChild() ? 1 : 0);
    }

    private int childOfSlot(int slot) {
        int first = hasMapChild() ? 1 : 0;
        /*
         * split 多列时槽位顺序 ≠ 卡列表顺序（时间卡挪到了末列），按 frame 给的
         * 编排用卡 id 找子 View —— 子 View 的创建顺序不变（宿主按卡列表建），
         * 摆放时才配对。临界宽度上几何和宿主各算一遍会错位，所以编排只出自
         * frame 这一处。卡数 ≤ 6，线性扫一遍的开销可以忽略。
         */
        if (slotOrder != null && slot < slotOrder.length) {
            String want = slotOrder[slot];
            if (want != null && want.length() > 0) {
                for (int ci = first; ci < getChildCount(); ci++) {
                    View v = getChildAt(ci);
                    if (v instanceof WidgetHost && want.equals(((WidgetHost) v).content().id())) {
                        return ci;
                    }
                }
                // 固定槽位缺卡时只能留空，不能把另一张已占槽的 View 再摆一次。
                return getChildCount();
            }
        }
        return slot + first;
    }

    // ------------------------------------------------------------ 测量与布局

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int width = MeasureSpec.getSize(wSpec);
        int height = MeasureSpec.getSize(hSpec);
        int availW = width - getPaddingLeft() - getPaddingRight();
        int availH = height - getPaddingTop() - getPaddingBottom();
        if (availH <= 0) {
            // 兜底：放在 WRAP_CONTENT 容器里时用整屏高度
            availH = getResources().getDisplayMetrics().heightPixels
                    - getPaddingTop() - getPaddingBottom();
        }
        if (availW <= 0 || availH <= 0) {
            setMeasuredDimension(width, Math.max(0, height));
            return;
        }

        LayoutPreset.Frame f = preset.frame(getContext(), availW, availH,
                gap(), slotCount, ratio, flip, null, rowWeights,
                slotIds == null ? null : slotIds.toArray(new String[0]), mapSlot);
        // frame 里会按格数 clamp（slotCount 只有 1 时 mapSlot 只能是 0），以它为准。
        mapSlot = f.mapSlot;

        /*
         * 列数变了 = 右栏换了一档版式（一列上下 ↔ 左右两列），先留下旧的那一眼。
         * 时机是关键：此刻 slotRects 还是旧的、子 View 还停在旧几何上，draw 出来
         * 才是旧版式；等下面 clear 掉就来不及了。
         */
        if (gridCols > 0 && f.cols != gridCols) captureTransition();

        slotRects.clear();
        slotRects.addAll(f.slots);
        mapRect.set(f.map);
        slotOrder = f.order;   // split 的槽位→卡编排，childOfSlot 按 id 配对用
        {
        }
        /*
         * m250：导航卡落位。它不是子 View —— 由宿主（HomeActivity）单独挂一个
         * NavPanelView，layout 时按 navRect 摆。这里只保存几何 + 档位，并让
         * 宿主知道「导航卡盖住了哪条横缝」（那条缝导航期间不画也不响应）。
         */
        navVisible = f.hasNav();
        navRect.set(f.navArea);
        navCompact = f.navCompact;
        navBottomForGrip = f.navBottomForGrip;
        navGripRect.set(f.navGripArea);
        navGripTopRect.set(f.navGripTopArea);
        navHostSlotIndex = f.navHostSlot;
        /*
         * m720（用户「首页导航卡片和其他卡片有重叠」）：导航区一变就补排一次。
         *
         * <h4>根因</h4>
         *
         * 冷启动首帧里 navVisible/navRect 还是空（NavCardStore 的导航状态要等
         * 一次数据回调才就绪），于是这一次测量按「没有导航卡」分配槽位 ——
         * 时间卡拿到列顶 [0,357]；第二帧导航卡就绪，NavPanelView 被摆到 [0,140]，
         * 但槽位**没有跟着重新分配**，两张卡就叠在一起（实测时间卡背景从 y=100
         * 起、导航卡占到 133，重叠 33px）。
         *
         * 诊断打印证实：同一次会话里 onMeasure 的 slotRects 是收缩后的
         * [147,357]，而屏幕上画的是未收缩的旧矩形 —— 差的就是这一轮重排。
         *
         * 判据用「几何是否变化」而不是「首帧」：拖白条、换版式同样会改 navRect，
         * 一次判据两处都能兜住；几何稳定后本条件不再成立，不会反复重排。
         */
        if (navVisible != lastNavVisible || !navRect.equals(lastNavRect)) {
            lastNavVisible = navVisible;
            lastNavRect.set(navRect);
            post(relayoutOnce);
        }
        gripRects.clear();
        gripVertical.clear();
        gripIndex.clear();
        /*
         * 竖直方向的缝只留一条（取居中那条）。
         *
         * 仪表盘 3 列时有两条竖缝，再乘上原来"上下两段"的画法，屏幕上就是四根
         * 竖条，看着像一堆把手，还分不清拖哪根。现在竖条全屏一根，拖它就是
         * "左侧整块 : 右侧整块"的分栏比例；横条不限，每列行间各一根。
         *
         * 其余竖缝不只是不画 —— 直接从 gripRects 里去掉。留着命中但不显示，
         * 用户在没条子的地方拖着拖着画面就变了，比拖不动更莫名其妙。
         */
        int vCount = 0;
        for (LayoutPreset.Grip g : f.grips) if (g.vertical) vCount++;
        int keepV = -1;
        // 只留一条竖缝是 split 家族的规则（主分隔条唯一）；三卡布局/条三套
        // 的多列竖缝每条都要可拖可点（2026-11-06 用户反馈"锁死"根因之一）
        if (vCount > 0 && preset.isSplitLike()) {
            int want = (vCount - 1) / 2;
            int seen = 0;
            for (int k = 0; k < f.grips.size(); k++) {
                if (!f.grips.get(k).vertical) continue;
                if (seen++ == want) {
                    keepV = k;
                    break;
                }
            }
        }
        for (int k = 0; k < f.grips.size(); k++) {
            LayoutPreset.Grip g = f.grips.get(k);
            // 单竖缝过滤只属于 split 家族（keepV）；多列版式竖缝全保留
            if (g.vertical && preset.isSplitLike() && k != keepV) continue;
            /*
             * m250：被导航卡盖住的那条横缝直接丢掉。
             *
             * 导航卡把宿主上沿切走了，原来「宿主与上一格之间」那 4dp 缝在屏幕上
             * 正好落在导航卡身上 —— 留着就是一根细白条横穿导航卡，既难看又会让
             * 用户拖到「一张被盖住的卡」的分隔条。导航期间这条缝的存在意义已经
             * 消失（宿主高度由导航卡 + 余下空间决定），所以连同命中区一起去掉。
             */
            if (!g.vertical && navVisible && navBottomForGrip > 0) {
                /*
                 * m502：换位档导航卡在两卡中间，删缝判据不能沿用默认档的
                 * [navRect.top, navBottomForGrip] —— 那会把导航卡**下方**那条
                 * 真横缝（导航卡↔卡1）一起误删，表现为「换位后上方缺白条、
                 * 拖动异常占用」。换位档只删横穿导航卡本体的缝。
                 */
                boolean belowFirst = cn.aomcarfiled.data.Prefs.navBelowFirst(getContext());
                int lo = navRect.top;
                int hi = belowFirst ? navRect.bottom : navBottomForGrip;
                if (g.rect.centerY() <= hi && g.rect.centerY() >= lo) continue;
            }
            gripRects.add(new Rect(g.rect));
            gripVertical.add(g.vertical);
            gripIndex.add(g.index);
        }
        /*
         * m303：导航卡在场时，追加一条**专用白条**在导航卡下沿。
         *
         * 为什么不在上面那个 for 里一起做：它不属于 Frame.grips（那些是行列缝，
         * 拖动改权重/比例），这条改的是 nav_ratio，落盘出口也不同。混进去会让
         * 「第几条缝」的语义彻底乱掉。用 NAV_GRIP_INDEX 哨兵单列。
         *
         * 为什么导航期间也允许它落盘（不像别的缝那样 navTransient 封掉）：
         * 这条白条**只在导航期间存在**，不落盘就等于拖了白拖。它是"导航卡自身
         * 的高度"，不是"底层的行权重"，与 m250 那条约束不冲突。
         */
        if (navVisible && !navGripRect.isEmpty()) {
            gripRects.add(new Rect(navGripRect));
            gripVertical.add(false);
            gripIndex.add(NavigationLayoutPolicy.NAV_GRIP_INDEX);
        }
        /*
         * m502：换位档导航卡上沿那条白条。两条都标 NAV_GRIP_INDEX —— 拖任一条
         * 都调导航卡高度、点任一条都与首卡换位，行为一致；只是位置一上一下。
         */
        if (navVisible && !navGripTopRect.isEmpty()) {
            gripRects.add(new Rect(navGripTopRect));
            gripVertical.add(false);
            gripIndex.add(NavigationLayoutPolicy.NAV_GRIP_INDEX);
        }
        gridCols = f.cols;
        gridRows = f.rows;
        /*
         * m250：导航卡在场时，几何是「临时」的 —— 行权重、行高、分隔条限位都是
         * 为导航让位重算出来的，**一律不许落盘**（需求「导航期间临时尺寸调整不
         * 写回用户原配置」）。通道只有一个：把 onGridChanged 的出口封掉。
         * 拖动本身照旧可用（回调 onGridDragging 正常触发、画面上跟手），只是
         * 松手不写 Prefs；导航结束宿主重新 applyLayout() 读回持久化权重，画面
         * 自己回到原位。
         */
        navTransient = navVisible;
        /*
         * 记下这一轮真正用于分栏的尺寸。拖动限位要按它算，不能按 getWidth() 现推 ——
         * 内边距/宿主让位过的部分不在份内，少减这一块，限位就会比实际几何宽出一截，
         * 于是又出现"手指在动、画面不动"的那段死行程。
         */
        spanW = availW;
        spanH = availH;


        // 两种独显态共用原 timeTab 的命中/拖回通道；矩形始终使用内容区坐标。
        hasTimeTab = false;
        timeRowIdx = -1;
        if (isMediaTimePair() && slotRects.size() == 2) {
            for (int si = 0; si < 2; si++) {
                if (slotRects.get(si).height() != 0) continue;
                timeRowIdx = si;
                for (int gi = 0; gi < gripIndex.size(); gi++) {
                    if (gripVertical.get(gi) || gripIndex.get(gi) != 0) continue;
                    Rect grip = gripRects.get(gi);
                    timeTab.set(grip.centerX() - Ui.dp(getContext(), 32),
                            grip.centerY() - Ui.dp(getContext(), 14),
                            grip.centerX() + Ui.dp(getContext(), 32),
                            grip.centerY() + Ui.dp(getContext(), 14));
                    hasTimeTab = true;
                }
            }
        }

        int i = 0;
        for (Rect r : slotRects) {
            int ci = childOfSlot(i);
            // 收起卡也要测成零高，TimeCard 才会退出盘档并清掉可见态。
            if (ci < getChildCount()) getChildAt(ci).setVisibility(r.isEmpty() ? INVISIBLE : VISIBLE);
            if (ci < getChildCount()) {
                getChildAt(ci).measure(
                        MeasureSpec.makeMeasureSpec(Math.max(0, r.width()), MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(Math.max(0, r.height()), MeasureSpec.EXACTLY));
            }
            i++;
        }
        if (hasMapChild() && getChildCount() > 0) {
            getChildAt(0).measure(
                    MeasureSpec.makeMeasureSpec(Math.max(1, mapRect.width()), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(Math.max(1, mapRect.height()), MeasureSpec.EXACTLY));
        }

        setMeasuredDimension(width, Math.max(0, height));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int pl = getPaddingLeft();
        int pt = getPaddingTop();

        if (hasMapChild() && getChildCount() > 0) {
            View v = getChildAt(0);
            v.layout(pl + mapRect.left, pt + mapRect.top,
                    pl + mapRect.right, pt + mapRect.bottom);
        }
        for (int i = 0; i < slotRects.size(); i++) {
            int ci = childOfSlot(i);
            if (ci >= getChildCount()) break;
            Rect rc = slotRects.get(i);
            View v = getChildAt(ci);
            String cid = (v instanceof WidgetHost && ((WidgetHost) v).content() != null)
                    ? ((WidgetHost) v).content().id() : "?";
            v.layout(pl + rc.left, pt + rc.top, pl + rc.right, pt + rc.bottom);
        }
        /*
         * 多出来的子 View 收成 0 尺寸。
         *
         * 正常不会发生（宿主按 slotCount 建子 View），但"可用高度"是宿主估的，
         * 估大了就会多出格子。让它们叠在同一个格子上比收起来更糟：两张卡片
         * 互相盖住，看起来像渲染坏了。收成 0 尺寸至少是"少显示"，不是"显示错的"。
         */
        for (int i = slotRects.size(); i < slotCount; i++) {
            int ci = childOfSlot(i);
            if (ci >= getChildCount()) break;
            getChildAt(ci).layout(0, 0, 0, 0);
        }
    }

    // ------------------------------------------------------------ 跨列数过渡

    /**
     * 把"变之前的那一眼"存成一张半分辨率位图。
     *
     * 调用点必须在 onMeasure 里、改 slotRects **之前**——那时子 View 还停在旧几何上，
     * draw 出来才是旧版式；再晚一帧拍到的就是新版式，过渡等于没做。
     */
    private void captureTransition() {
        releaseFade();
        if (slotRects.isEmpty() || getWidth() <= 0 || getHeight() <= 0) return;

        // 旧右栏的并集：快照只框这一块，地图那块不用存（也存不到，地图是别的窗口）
        fadeDst.setEmpty();
        for (int i = 0; i < slotRects.size(); i++) {
            Rect r = slotRects.get(i);
            if (r.width() <= 0 || r.height() <= 0) continue;
            if (fadeDst.isEmpty()) fadeDst.set(r);
            else fadeDst.union(r);
        }
        if (fadeDst.width() < 8 || fadeDst.height() < 8) return;

        int bw = Math.max(1, (int) (fadeDst.width() * FADE_SCALE));
        int bh = Math.max(1, (int) (fadeDst.height() * FADE_SCALE));
        try {
            fadeBmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.RGB_565);
        } catch (Throwable t) {
            // 分配失败就不做过场：装饰性动效不值得让桌面掉帧
            fadeBmp = null;
            return;
        }
        Canvas cv = new Canvas(fadeBmp);
        cv.scale(FADE_SCALE, FADE_SCALE);
        cv.translate(-fadeDst.left, -fadeDst.top);
        capturingFade = true;
        try {
            draw(cv);
        } catch (Throwable ignore) {
            releaseFade();
            return;
        } finally {
            capturingFade = false;
        }
        fadeStart = SystemClock.uptimeMillis();
    }

    private void releaseFade() {
        if (fadeBmp != null) {
            try {
                fadeBmp.recycle();
            } catch (Throwable ignore) {
            }
            fadeBmp = null;
        }
    }

    /**
     * 盖在子 View 之上画旧画面：透明度 1→0、高度 1→0.9（顶边为锚点）。
     *
     * 必须走 dispatchDraw 的 super 之后。放 onDraw 会被子 View 盖住——onDraw 是
     * 先画的，卡片后画，过渡层等于白画。
     */
    private void drawFade(Canvas cv) {
        if (fadeBmp == null || capturingFade) return;
        long t = SystemClock.uptimeMillis() - fadeStart;
        if (t >= FADE_MS || fadeBmp.isRecycled()) {
            releaseFade();
            return;
        }
        float p = t / (float) FADE_MS;
        float e = 1f - (1f - p) * (1f - p);   // 减速曲线：先快后慢，尾巴留得住
        fadePaint.setAlpha((int) (255 * (1f - e)));

        cv.save();
        cv.translate(getPaddingLeft(), getPaddingTop());
        tmp.set(fadeDst.left, fadeDst.top, fadeDst.right,
                fadeDst.top + fadeDst.height() * (1f - FADE_SHRINK * e));
        cv.drawBitmap(fadeBmp, null, tmp, fadePaint);
        cv.restore();

        postInvalidateOnAnimation();
    }

    @Override
    protected void dispatchDraw(Canvas cv) {
        super.dispatchDraw(cv);
        drawFade(cv);
        if (hasTimeTab) {
            int save = cv.save();
            cv.translate(getPaddingLeft(), getPaddingTop());
            float half = Ui.dpf(getContext(), 1.5f);
            tmp.set(timeTab.centerX() - Ui.dp(getContext(), 15), timeTab.centerY() - half,
                    timeTab.centerX() + Ui.dp(getContext(), 15), timeTab.centerY() + half);
            pTab.setColor(0xDDFFFFFF);
            cv.drawRoundRect(tmp, half, half, pTab);
            cv.restoreToCount(save);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        releaseFade();
        super.onDetachedFromWindow();
    }

    /**
     * 缝两侧到最近卡片边缘的可画长度（px）—— 小白条不许越过的真实空隙（m415）。
     *
     * <p>算法：沿缝方向（横缝看 y、竖缝看 x），从缝中线向两侧各找最近的
     * slotRect 边界，取「中线到最近边界」的**两倍**作为可用长度。
     *
     * <p>为什么取两倍：小白条以中线为心对称绘制，两侧各占一半。中线到最近
     * 卡片边缘的距离 d，就决定了整条最多 2d 长才不会越过那张卡。
     *
     * <p>为什么要找"最近"而不是"本缝两侧各是哪张卡"：缝的矩形本身已经
     * 界定了 location（{@code f.grips} 给出的就是两卡之间那道 GAP），直接
     * 用中线到 slotRect 的距离更稳 —— 收起态、导航卡占位这些特殊几何下
     * "哪张卡在哪侧"会变，而"最近的卡片边缘"永远是对的。
     *
     * <p>找不到任何卡片（异常几何）时返回期望长度，让调用方的 min() 拿到
     * 原值，保持旧行为而不至于画出 0 长度的条子。
     */
    /**
     * m425：条子**长度方向**上到最近卡片的可用空隙（px）。对称绘制，整条最长 2d。
     *
     * <h4>方向必须跟条子的长边一致</h4>
     *
     * 条子的长边在哪个轴，就量哪个轴到卡片的距离：
     *
     * <pre>
     *   横条（vert=false）—— 长边横向 → 量 cx 到卡片 left/right
     *   竖条（vert=true） —— 长边竖向 → 量 cy 到卡片 top/bottom
     * </pre>
     *
     * <h4>m424 的错</h4>
     *
     * 原来两种缝都拿 {@code cy} 去比 {@code top/bottom}，等于永远量的是
     * **垂直方向**的距离。横缝高只有 4dp(7px)，于是 freeLen 恒等于 7px，
     * 条长被压到 7−2=5px 再保底成 10.5px —— 用户看到的就是「小白点好短」。
     *
     * <p>实测日志（缝 Rect(769,423-1179,430)，宽 410 高 7）：
     * {@code vert=false want=50.75 freeLen=7.0 -> gl=10.5}。
     * 而横向明明有 410px 可用，两端到卡片边界的距离远大于 7px。
     */
    private float gripFreeLength(int gripIdx, float cx, float cy) {
        boolean vertical = gripIdx >= 0 && gripIdx < gripVertical.size()
                && gripVertical.get(gripIdx);
        float best = Float.MAX_VALUE;
        for (int si = 0; si < slotRects.size(); si++) {
            Rect r = slotRects.get(si);
            if (r.width() <= 0 || r.height() <= 0) continue;   // 收起态不参与
            float d;
            if (vertical) {
                /* 竖条：长边在竖向 → 量 cy 到卡片上下边界 */
                d = Math.min(Math.abs(cy - r.top), Math.abs(cy - r.bottom));
            } else {
                /* 横条：长边在横向 → 量 cx 到卡片左右边界 */
                d = Math.min(Math.abs(cx - r.left), Math.abs(cx - r.right));
            }
            if (d < best) best = d;
        }
        if (best == Float.MAX_VALUE) return Float.MAX_VALUE;
        return best * 2f;   // 对称绘制，整条最长 2d
    }

    @Override
    protected void onDraw(Canvas cv) {
        int save = cv.save();
        /*
         * dividerRect 是内容区坐标，画之前要补上内边距，否则这根短条会整体
         * 偏左上 24px —— 偏出去之后它就不再对准格子之间的缝，看起来像浮在卡片角上。
         */
        cv.translate(getPaddingLeft(), getPaddingTop());

        // 时间卡收起态：屏幕边上留个小标签（野菜参照"屏幕边上留个小标签，
        // 点一下或往回拖就展开"）。ACCENT 色小胶囊，贴内容区右缘。
        if (!isMediaTimePair() && slotIds != null && preset.isSplitLike()) {
            hasTimeTab = false;
            timeRowIdx = -1;
            for (int i = 0; i < slotIds.size(); i++) {
                if ("time".equals(slotIds.get(i))) { timeRowIdx = i; break; }
            }
            if (timeRowIdx >= 0 && timeRowIdx < slotRects.size()) {
                Rect r = slotRects.get(timeRowIdx);
                if (r.height() < Ui.dp(getContext(), 20) && r.width() > 0) {
                    timeTab.set(spanW - Ui.dpf(getContext(), 6),
                            r.centerY() - Ui.dpf(getContext(), 22),
                            spanW - Ui.dpf(getContext(), 1),
                            r.centerY() + Ui.dpf(getContext(), 22));
                    tmp.set(timeTab);
                    pTab.setColor(Ui.alpha(Ui.ACCENT, 0.75f));
                    cv.drawRoundRect(tmp, Ui.dpf(getContext(), 3), Ui.dpf(getContext(), 3), pTab);
                    hasTimeTab = true;
                }
            }
        }

        if (!gripRects.isEmpty()) {
            /*
             * m309（用户「颜色不一致」）：小白条颜色必须**每次绘制实时求值**，
             * 不能靠构造时 setColor 那一次。
             *
             * 根因：`gripPaint.setColor(Ui.TEXT)` 在构造器里执行，而 `Ui.TEXT`
             * 是 `applyTheme` 改写的**可变静态字段**。桌面从设置页改完昼夜/主题
             * 返回时 HomeActivity 是常驻实例、不重建，SlotGrid 也不重建 ——
             * 已建好的这支 Paint 停在旧色，与新昼夜下其它 UI 元素不一致。
             *
             * 与 m307 修的「应用页顶栏四块底片」是同一类问题（同一份教训：
             * 构造期读可变静态色 = 昼夜翻转后不更新）。
             *
             * 只改颜色通道，alpha 由 resetGrip / 拖动高亮单独管，不能在这里覆盖。
             */
            gripPaint.setColor(Ui.TEXT);
            /*
             * 只有小白条，不画贯穿的轨道线。
             *
             * 这根条子是有实职的：拖它就改区域大小，松手就落盘。所以它得长得像
             * 一个能抓的把手，而不是一条分割线。之前那条 10%~90% 的浅蓝轨道反而
             * 像装饰，抢视线。
             *
             * 每条缝一根：仪表盘有 2 根竖的（列间）+ 1 根横的（行间，且只在
             * 没有卡片跨行的那些列上）；左图右栏只有 1 根竖的。
             */
            float gripW = Ui.dpf(getContext(), 3);   // 2026-11-05 用户要求更细
            float gripLen = Ui.dpf(getContext(), 29);
            /*
             * 竖直方向全屏只留一根，横向可以有多根（见 onMeasure 的 grip 过滤）。
             *
             * 既然竖条只剩一条，"多条竖条错开成上下两段避免画成十字"那套处理
             * 就没用了 —— 一根就是一根，横条各自横在行缝上，两者不打架。
             * 尺寸按用户要求整体缩掉一半：粗 7→4dp、长 58→29dp。命中区没跟着
             * 缩（见 inDivider），所以条子小了但照样好抓。
             */
            for (int i = 0; i < gripRects.size(); i++) {
                Rect r = gripRects.get(i);
                /*
                 * m309：同 inDivider —— 收起态那条缝高度为 0，`isEmpty()` 会把它
                 * 当成"没有几何"跳过，于是用户看到的是「底部空着、没有白条」。
                 * 宽或高任一为 0 的缝仍然要在它的中线上画一根，否则没有可抓的靶子。
                 */
                if (r.width() <= 0 || r.height() < 0) continue;
                float cx = r.exactCenterX();
                float cy = r.exactCenterY();
                /*
                 * m303：导航卡那条白条单独加粗。
                 *
                 * 它夹在导航卡与时间卡之间那条 4dp 的深色缝里，用 3dp×29dp 的
                 * 标准尺寸实测几乎看不见（用户的原话就是「没有小白条」）。
                 * 这条白条是新功能里唯一的新操作入口，必须一眼能发现，
                 * 所以给它 5dp 粗、40dp 长，比其它缝更显眼。
                 */
                boolean navGrip = i < gripIndex.size()
                        && gripIndex.get(i) == NavigationLayoutPolicy.NAV_GRIP_INDEX;
                float gw = Ui.dpf(getContext(), navGrip ? 5f : 3f);
                /*
                 * ============================================================
                 * m415（用户「小白条中卡片间隙跑到音乐卡内」）：
                 * 小白条长度必须**夹在缝两侧卡片的真实边界内**。
                 *
                 * <h4>原来的错在哪</h4>
                 *
                 * 旧代码是固定长度 {@code gl = 29dp}，直接以缝中线为心上下各画
                 * 一半。可是缝本身只有 {@code GAP_DP = 4dp} 宽，29dp 的条子
                 * 两头各外溢 12.5dp —— 也就是**各扎进上下两张卡 12.5dp**。
                 *
                 * <pre>
                 *   时间卡 0..388
                 *   ├──────────── 缝 388..395（中线 391.5）
                 *   音乐卡 395..710
                 *
                 *   旧：白条 366.1..416.9  →  压进时间卡 21.9px、音乐卡 21.9px
                 * </pre>
                 *
                 * 用户看到的就是「小白条跑到音乐卡里面去了」。
                 *
                 * <h4>为什么以前不明显</h4>
                 *
                 * 卡片之间的视觉留白原来靠 {@code WidgetHost.PAD = 8dp}，两张卡
                 * 各让 8dp 出来，缝周围一共 16dp 的空白，把 12.5dp 的外溢盖住了。
                 * 高度被压小以后 {@code WidgetHost} 会把 PAD 压到 4dp（见
                 * WidgetHost.onSizeChanged 的 keep 保底），只剩 8dp，外溢就露出来。
                 *
                 * <h4>新口径：取「可用空隙」与「期望长度」的较小者</h4>
                 *
                 * 「可用空隙」= 缝两侧到最近卡片边缘的距离。这样：
                 *   · 空间充足时（大卡）条子仍是 29dp，观感不变；
                 *   · 空间被压缩时条子自动缩短，**永不越过卡片边界**；
                 *   · 收起态（一侧高度 0）时按另一侧算，仍能画出可抓的靶子。
                 *
                 * 最小值兜到 10dp：再短就细成一点，用户抓不住（命中区虽然在
                 * inDivider 里没跟着缩，但视觉上必须能看见）。
                 */
                /*
                 * m425（用户「小白点好短」）：长度不再写死 29dp，改为按可用长度
                 * 取三成（夹 28~56dp）。29dp 在 410px 的列里只占 12%，宽列里
                 * 看着就是根线头；按比例才能让不同列宽的观感一致。
                 */
                float density = getResources().getDisplayMetrics().density;
                /*
                 * m424（用户「小白条现在变成点了」）：长度与粗细分两维算，
                 * 规则收在 data/GripSizing（纯函数、可离线断言）。
                 *
                 * <h4>m423 错在哪</h4>
                 *
                 * 它拿缝的**窄边**去限制条子的**长边**：横缝高只有 4dp(7px)，
                 * 于是 min(29dp, freeLen, 7px−1dp) = 5px —— 横向条子被压成一个点。
                 *
                 * <h4>正解</h4>
                 *
                 * 长度只受「到两侧卡片的距离」约束；粗细才受「缝的窄边」约束。
                 * 详见 GripSizing 的类注释 —— 那里把两次踩坑记全了。
                 */
                float breath = Ui.dpf(getContext(), 2f);
                float gl = cn.aomcarfiled.data.GripSizing.lengthByRatio(
                        gripFreeLength(i, cx, cy), density, breath);
                float seamThk = gripVertical.get(i) ? r.width() : r.height();
                float gwSoft = cn.aomcarfiled.data.GripSizing.thickness(gw, seamThk, breath);
                if (gripVertical.get(i)) {
                    tmp.set(cx - gwSoft / 2f, cy - gl / 2f, cx + gwSoft / 2f, cy + gl / 2f);
                } else {
                    tmp.set(cx - gl / 2f, cy - gwSoft / 2f, cx + gl / 2f, cy + gwSoft / 2f);
                }
                cv.drawRoundRect(tmp, gwSoft / 2f, gwSoft / 2f, gripPaint);
            }
        }

        // 拖卡进行中：目标格描一圈强调色，告诉用户松手会落在哪
        if (picked && moving && hoverSlot >= 0 && hoverSlot < slotRects.size()) {
            Rect r = slotRects.get(hoverSlot);
            float pad = Ui.dpf(getContext(), 5);
            hoverPaint.setAlpha(200);
            tmp.set(r.left - pad, r.top - pad, r.right + pad, r.bottom + pad);
            cv.drawRoundRect(tmp, Ui.dpf(getContext(), 20), Ui.dpf(getContext(), 20),
                    hoverPaint);
        }

        cv.restoreToCount(save);
    }


    // ------------------------------------------------------------ 手势

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                resetDrag();
                blankFired = false;
                blankDown = false;
                blankSwiped = false;
                dividerReset = false;
                dividerMoved = false;
                downX = e.getX();
                downY = e.getY();
                swipeDirSign = 0;          // m435：新手势重新定方向

                dividerBaseFirstHeight = slotRects.isEmpty() ? 0
                        : Math.min(slotRects.get(0).height(), pairHeight());
                if (preset.hasSegmentDividers()) {
                    /*
                     * 三卡布局的分段基数是**按物理格序**拼的：地图位不再恒为段 0
                     * （m99 起可以被白条换到中间/末格），所以要把地图尺寸插回它
                     * 实际所在的那个位置。拼错一位的后果是拖那条缝时基数里少了
                     * 地图、两段和小于实际宽度，白条拖到头画面也只动一半。
                     */
                    boolean columns = spanW >= spanH;
                    // m148：竖屏布局的地图不在双卡横排链里（mapSlot=-1），分段基数
                    // 只有双卡两段；三卡布局的地图仍占一段。
                    int count = slotRects.size() + (mapSlot >= 0 ? 1 : 0);
                    if (dividerBaseSegments.length != count) dividerBaseSegments = new int[count];
                    int si = 0;
                    for (int i = 0; i < count; i++) {
                        if (i == mapSlot) {
                            dividerBaseSegments[i] = columns ? mapRect.width() : mapRect.height();
                        } else if (si < slotRects.size()) {
                            Rect sr = slotRects.get(si++);
                            dividerBaseSegments[i] = columns ? sr.width() : sr.height();
                        } else {
                            dividerBaseSegments[i] = 0;
                        }
                    }
                } else if (preset.isSplitLike()) {
                    if (dividerBaseSegments.length != slotRects.size()) {
                        dividerBaseSegments = new int[slotRects.size()];
                    }
                    for (int si = 0; si < slotRects.size(); si++) {
                        dividerBaseSegments[si] = slotRects.get(si).height();
                    }
                }

                /*
                 * 触摸坐标必须先减掉内边距再去做命中测试。
                 *
                 * slotRects / mapRect / dividerRect 存的都是**内容区坐标**（不含 padding），
                 * onLayout 给子 View 摆位置时补了 padding，但命中测试一直拿屏幕坐标去比 ——
                 * 于是整片命中区相对卡片偏了 (paddingLeft, paddingTop) = 24px。
                 *
                 * 表现很难自己发现：卡片有 400px 宽，手指点在中间永远是对的；
                 * 只有点在卡片左上角 24px 以内才会错，而那是"长按卡片边缘"这种动作。
                 * 实测就是点屏幕最左边（x=8）却说命中了左边那列的第一张卡片。
                 */
                float px = e.getX() - getPaddingLeft();
                float py = e.getY() - getPaddingTop();

                // 时间卡收起态：小标签被点中 = 直接抓住时间行那条缝。
                // downX/downY 在本 case 开头已赋值，拖动换算直接可用。
                if (hasTimeTab && timeRowIdx >= 0
                        && timeTab.contains(px, py)) {
                    int tg = gripForRow(timeRowIdx);
                    if (tg >= 0) {
                        dividerMode = true;
                        activeGrip = tg;
                        tabGrabbed = true;
                        dividerBaseRatio = ratio;
                        baseRowW = rowWeights == null ? null : rowWeights.clone();
                        gripPaint.setAlpha(GRIP_ACTIVE_ALPHA);
                        invalidate();
                        // 不再预约长按复位：用户反馈"按住小白条停顿一下再拖"会被判成
                        // 长按，把比例/行高/卡数全量恢复默认（误触）。小白条只调大小。
                        return true;      // 标签上没有子 View，直接接管
                    }
                }

                int gi = inDivider(px, py);
                if (gi >= 0) {
                    dividerMode = true;
                    activeGrip = gi;
                    dividerBaseRatio = ratio;
                    /*
                     * m303：抓到的是导航卡那条白条时，基准换成 nav_ratio ——
                     * dragNavRatio 用 dividerBaseRatio 做起点，若仍是主分隔的
                     * ratio（0.56），第一帧就会把 nav_ratio 从 0.34 跳到 0.56，
                     * 卡片凭空变高一截。
                     */
                    baseRowW = rowWeights == null ? null : rowWeights.clone();
                    gripPaint.setAlpha(GRIP_ACTIVE_ALPHA);   // 小白条亮起来：证明"抓到了"
                    invalidate();
                    // 不再预约长按复位：按住小白条停顿后会被误判成长按、全量恢复布局，
                    // 用户要的是"只调大小不重置"。点一下对调/翻转仍走 UP 分支，不受影响。
                    return true;      // 分隔条上没有子 View，直接接管
                }

                int child = childAt(px, py);
                if (child >= 0 && getChildAt(child) instanceof WidgetHost) {
                    pickedChild = child;
                    postDelayed(pickupTask, ViewConfiguration.getLongPressTimeout());
                } else if (child < 0) {
                    // 真正落在格子之外的空白（格子之间的缝、边缘留白）
                    blankDown = true;
                    postDelayed(blankTask, ViewConfiguration.getLongPressTimeout());
                }
                // 空格子/地图位自己处理点击，这里不排计时器
                return false;
            }

            case MotionEvent.ACTION_MOVE:
                if (dividerMode) return true;
                if (picked) {
                    if (!moving && beyondSlop(e)) {
                        moving = true;
                        disallowParentIntercept(true);
                        lift(getChildAt(pickedChild));   // m644：真正拖动才抬起
                    }
                    return true;
                }
                if (blankFired) return true;   // 菜单已弹，后续事件吃掉，别让子 View 再点一次
                if (pickedChild >= 0 && beyondSlop(e)) {
                    // 长按还没成立就滑开了：那是在划屏幕，不是要拖卡片
                    cancelPickup();
                }

                /*
                 * m307：视频壁纸手势必须能在**卡片上**起手。
                 *
                 * 旧实现只在 `blankDown`（= 手指落在格子之间的缝）时判定上下划，
                 * 而桌面被卡片铺满、缝只有几像素宽 —— 这个功能实际上按不出来，
                 * 用户报的「壁纸切换手势失效」就是它。
                 *
                 * 为什么必须写在 onInterceptTouchEvent 这里（实测证据）：
                 * 卡片上的组件是 FrameLayout，会消费 DOWN，于是整条手势走 intercept、
                 * onTouchEvent 一次都不进（日志实测：只有 INTERCEPT 有输出）。
                 * 想把判定放 onTouchEvent 是行不通的。
                 *
                 * 接管时必须返回 true —— ViewGroup 会把后续事件从子 View 抢过来并给
                 * 子 View 发 CANCEL，这样长按菜单、点击都不会被误触发。
                 */
                if (!blankSwiped) {
                    int vdir = videoGestureDir(e);
                    if (vdir != 0) {
                        removeCallbacks(blankTask);
                        cancelPickup();
                        abortSwipe();
                        blankSwiped = true;
                        if (callback != null) callback.onVideoSwitch(vdir);
                        return true;
                    }
                }

                // 有子 View 接管了手势（地图位等）时走这条：横向拖开照样切页
                if (trackSweep(e)) return true;   // 拦截：子 View 收到 CANCEL，不会同时被点到
                return false;

            case MotionEvent.ACTION_UP:
                abortSwipe();
                if (dividerMode) return true;
                if (blankFired) {
                    cancelPickup();
                    return true;
                }
                if (!picked) {
                    cancelPickup();
                    return false;
                }
                if (moving) return true;
                /*
                 * 按住没动就松手：子 View 仍然持有手势。
                 * ViewGroup 在 intercepted=true 的 UP 上只给子 View 发 CANCEL，
                 * 不会再转给 onTouchEvent —— 所以这条路径必须在这里收尾。
                 */
                onHoldReleased();
                return true;

            case MotionEvent.ACTION_CANCEL:
                abortSwipe();
                if (dividerMode) {
                    endRatioDrag();
                    dividerMode = false;
                    tabGrabbed = false;
                    return true;
                }
                if (picked) {
                    drop(getChildAt(pickedChild));
                    return true;
                }
                cancelPickup();
                return false;

            default:
                return false;
        }
    }

    /**
     * m307：这次移动是否构成「视频壁纸切换」的纵向滑动。
     *
     * @return +1 = 上划（下一个）/ -1 = 下划（上一个）/ 0 = 不构成
     *
     * <p>三个条件缺一不可，与旧 blankDown 分支的判据保持同一口径：
     * 视频模式、手势开关开、纵向明显占优（1.6 倍）。差别只在**不再要求起手落在格缝**。
     *
     * <p>为什么用 1.6 而不是 1.2：桌面横向手势（进负一屏）已经很灵敏，
     * 阈值放低会让「稍微斜着往右一划」变成切视频、而不是翻页，两个功能互相抢。
     */
    private int videoGestureDir(MotionEvent e) {
        /*
         * m381：主页**不再支持**上下划切换视频壁纸（用户「主页去除手势切换壁纸效果」）。
         *
         * <h4>为什么在这里返回 0，而不是把回调置空</h4>
         *
         * 调用方拿到非 0 之后会 `return true` 抢走手势，并给子 View 发 CANCEL。
         * 若只把 HomeActivity.onVideoSwitch 置空，手势照样被吞掉 —— 用户在卡片上
         * 上下划就成了「划了没反应」，卡片反而更不能操作了。
         *
         * 用户要的是「不生效手势」：这一划应当根本不被认作视频手势，原样漏给
         * 卡片/滚动去处理。所以判定入口直接返回 0，整条通道自然失效。
         *
         * <h4>为什么只删主页这条，不动负一屏</h4>
         *
         * SlotGrid 只被 HomeActivity 实例化（负一屏的手势走 GardenActivity 自己的
         * touch 处理 + WallpaperController.switchVideoGlobal），所以这里回归零值
         * 不影响负一屏的上下划。
         *
         * 下面原有的判定逻辑与注释一并保留，说明这条通道曾经怎么工作、踩过哪些坑
         * （m307 拖白条被误抢那次），将来若要恢复可直接去掉本行 return。
         */

        /*
         * m307：拖动分隔条时绝不能吃掉手势。
         *
         * 实测踩到的坑：自检里那 6 条「竖屏白条跟手 / 拖地图白条落盘」的断言，
         * 是用合成 MotionEvent 直接派发给 SlotGrid 的；只要设备当时恰好是
         * 视频壁纸模式且手势开关开着，这段判定就会把**拖白条**的垂直手势
         * 当成「切视频」抢走，于是 onRatioChanged 永远收不到，断言集体变红
         * —— 而代码本身没错，是这条判定越界了。
         *
         * 拖白条语义优先：dividerMode 已经把这个手势认定为调布局。
         */
        return 0;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        /*
         * 横扫手势：DOWN 落在空白、或中途被 onInterceptTouchEvent 判定为
         * "横向拖开"时，整条手势走这里。
         * 长按仍由 blankTask 兜着；一旦发生横向明显占优的右滑，就取消长按、
         * 打开负一屏，并把这条手势吃到松手 —— 不能再当成点击漏给子 View。
         */
        if (blankDown) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_MOVE: {
                    if (!blankFired && !blankSwiped) {
                        float dx = e.getX() - downX;
                        float dy = e.getY() - downY;
                        if (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop) {
                            removeCallbacks(blankTask);
                            // m38：横向占优时进入跟手（未达阈值上报进度，达阈值才翻页），
                            // 不再"一过 slop 就开页"，桌面组件才有实时缩放的行程。
                            //
                            // m433：判据从 dx > 0 改成 |dx| > 0 —— 左滑也要能进跟手。
                            // 若仍要求 dx > 0，左滑会一路落进最后的 else 分支被 abortSwipe()
                            // 挡掉，表现为"左滑完全没反应"。
                            if (Math.abs(dx) > 0f && Math.abs(dx) > Math.abs(dy) * 1.6f) {
                                trackSweep(e);
                            } else if (videoGestureDir(e) != 0) {
                                /*
                                 * m307：上下划切视频。旧实现这里还留着一条同样的判定，
                                 * 而 onInterceptTouchEvent 已经统一接管（含卡片上起手），
                                 * 两条并存会出现一次手势触发两遍（切两个视频）。保留这一条
                                 * 只为了「起手确实在格缝上」的那一小片区域仍走老路径，
                                 * 触发逻辑与拦截层共用 videoGestureDir，口径不会分叉。
                                 */
                                abortSwipe();
                                blankSwiped = true;
                                if (callback != null) callback.onVideoSwitch(videoGestureDir(e));
                            } else {
                                abortSwipe();   // 斜划/反向：组件回弹
                            }
                        }
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    abortSwipe();
                    blankDown = false;
                    removeCallbacks(blankTask);
                    return true;   // 滑动不算点击
                default:
                    return true;
            }
        }

        if (dividerMode) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_MOVE: {
                    // 长按已经复位过：剩下的行程不再改比例，否则会按旧基准把它顶回去
                    if (dividerReset) return true;
                    if (beyondSlop(e)) {
                        dividerMoved = true;
                        removeCallbacks(dividerHoldTask);
                    }
                    if (activeGrip < 0 || activeGrip >= gripRects.size()) return true;
                    boolean vertical = gripVertical.get(activeGrip);
                    int index = gripIndex.get(activeGrip);

                    /*
                     * 按缝分流：index >= 0 的缝在 split 家族里横条=行缝、竖条=主
                     * 分隔（走比例）；三卡布局的竖缝=列宽、横缝=行高，都走权重；
                     * index=-1 是竖屏主分隔（比例）。
                     * 教训留档：上一版把整个 split 路由进权重路径，地图宽度拖不动。
                     */
                    /*
                     * m504：用户「小白条要继续拖动，调节时间卡片和歌词卡片的比例」。
                     *
                     * 换位档导航卡夹在时间卡与音乐（歌词）卡之间，导航卡**下方**
                     * 那条白条正好落在这两卡之间 —— 拖它就是调两卡高度比，
                     * 走与默认档完全相同的 dragPair 像素路径（1:1 跟手）。
                     * 导航卡自身高度仍固定 96dp，不受影响。
                     *
                     * 导航卡**上方**那条白条没有比例语义（上面只有一张首卡），
                     * 拖它继续什么都不做；两条都仍可点按换位（UP 分支）。
                     */
                    if (index == NavigationLayoutPolicy.NAV_GRIP_INDEX) {
                        if (isNavGripBottom(activeGrip) && isMediaTimePair()) {
                            dragPair(0, e);
                        }
                        return true;
                    }
                    if (!preset.isMainDivider(vertical, index)) {
                        dragRows(index, e, vertical);
                        return true;
                    }

                    // 主分隔条第一次真正改变几何就先让宿主收起悬浮高德。
                    // 不能等 dividerMoved（slop）：slop 之前 ratio 已经逐帧在变，
                    // 旧路径会在那几帧里连发 showmap，正是要省掉的开销。
                    if (!ratioDragActive) {
                        ratioDragActive = true;
                        if (callback != null) callback.onRatioDragBegin();
                    }

                    /*
                     * 分母用 spanW/spanH（测量时真正用于分栏的尺寸），不是 getWidth()。
                     * 纵向分栏时组件条让位掉的 58px 就在这里面；少减它，手指走 100px
                     * 画面只挪 94px，拖得越远越"打滑"。
                     */
                    int span = vertical ? spanW : spanH;
                    if (span <= 0) {
                        span = vertical
                                ? getWidth() - getPaddingLeft() - getPaddingRight()
                                : getHeight() - getPaddingTop() - getPaddingBottom();
                    }
                    float free = Math.max(1f, span - gap());
                    float delta = vertical
                            ? (e.getX() - downX) / free
                            : (e.getY() - downY) / free;
                    if (flip) delta = -delta;
                    /*
                     * 限位，且只有限位。
                     *
                     * 上一版这里还有第二种结局：推过 0.74 就把组件侧收成边缘标签、
                     * 地图铺满整屏。原桌面确实这么设计，但在 720p 车机上它更像一次
                     * 误操作——用户只是想把地图调大点，手指一过线整列组件就没了，
                     * 想退回来还得去点边缘那条细标签。现在拖到头就停住，半径之内
                     * 全是"调大小"这一件事。
                     *
                     * 上下限由 LayoutPreset 统一给出，和 frame() 用的是同一组数字，
                     * 所以不会出现"还在拖、画面不动"的空档。split 再分一手：组件
                     * ≥2 张时右栏拉宽就变成两列，地图可以缩到 120dp（判据从 3 张
                     * 放宽到 2 张，2026-11-04 三等分布局：地图 1/3 时时间、音乐各占
                     * 一列通高）；只有 1 张卡时没有第二列兜底，下限抬高把卡片宽度
                     * 封在 460dp。
                     */
                    float lo;
                    if (vertical && preset.isSplitLike()) {
                        lo = LayoutPreset.splitRatioMin(getContext(), span, gap(), false);
                    } else {
                        lo = LayoutPreset.ratioMin(getContext(), span, gap(), vertical);
                    }
                    // m148：竖屏布局的主分隔上限要保住双卡行的卡下限（比例拖到头
                    // 双卡行也不能矮过媒体/时间卡的最小高度）。
                    float hi = "portrait".equals(preset.id)
                            ? LayoutPreset.ratioMaxDeck(getContext(), span, gap())
                            : LayoutPreset.ratioMax(getContext(), span, gap(), vertical);
                    /*
                     * m386：dash 的存储语义是"媒体卡占比"（几何在 LayoutPreset
                     * 取反成"时间卡占比"），拖动 delta 按屏幕方向算的是"左列宽度
                     * 变化"。屏幕上左列 = 时间卡 = 1−ratio，所以 delta 与起点在
                     * ratio 语义里都要取反：屏幕往右拖（左列变宽）→ 存储值变小。
                     */
                    boolean dashInv = "dash".equals(preset.id);
                    float base = dashInv ? 1f - dividerBaseRatio : dividerBaseRatio;
                    float nextRatio = LayoutPreset.clamp(base + (dashInv ? -delta : delta),
                            Math.min(lo, Math.max(0.01f, hi - 0.001f)), hi);
                    if (dashInv) nextRatio = 1f - nextRatio;   // 翻回存储语义
                    if (nextRatio == ratio) return true;
                    ratio = nextRatio;
                    requestLayout();
                    invalidate();
                    if (callback != null) callback.onRatioDragging(ratio);
                    return true;
                }
                case MotionEvent.ACTION_UP: {
                    removeCallbacks(dividerHoldTask);
                    // UP 往往比最后一帧 MOVE 多几像素，松手也要应用最终指针位置。
                    if (dividerMoved && !dividerReset && activeGrip >= 0 && activeGrip < gripRects.size()) {
                        int finalIndex = gripIndex.get(activeGrip);
                        boolean finalVertical = gripVertical.get(activeGrip);
                        if (!preset.isMainDivider(finalVertical, finalIndex)) {
                            dragRows(finalIndex, e, finalVertical);
                        }
                    }
                    // 时间行档位吸附（野菜参照）：松手时高度落在档位半径内就落档。
                    // index 在 resetGrip 之前取走，读取顺序最稳。
                    int snapIdx = dividerMoved && activeGrip >= 0 && activeGrip < gripRects.size()
                            ? gripIndex.get(activeGrip) : -1;
                    boolean snapVertical = activeGrip >= 0 && activeGrip < gripVertical.size()
                            ? gripVertical.get(activeGrip) : true;
                    boolean snapIsTime = snapIdx >= 0 && slotIds != null
                            && ((snapIdx < slotIds.size() && "time".equals(slotIds.get(snapIdx)))
                            || (snapIdx + 1 < slotIds.size() && "time".equals(slotIds.get(snapIdx + 1))));
                    /*
                     * m303：grip 的垂直标志与 index 必须在 resetGrip() **之前**取。
                     *
                     * resetGrip() 只把画笔 alpha 复位，不清 gripRects；但下面
                     * `activeGrip >= 0 && activeGrip < gripRects.size()` 这种判据
                     * 在下一次测量后可能失效（gripRects 会重建）。这里一次性取出，
                     * 后面只用局部变量 —— 也避免"拖动有效果、松手不落盘"这类
                     * 只在特定时机出现的 bug。
                     */
                    boolean endVertical = activeGrip >= 0 && activeGrip < gripVertical.size()
                            && gripVertical.get(activeGrip);
                    int endIndex = activeGrip >= 0 && activeGrip < gripIndex.size()
                            ? gripIndex.get(activeGrip) : 0;
                    /*
                     * m504：resetGrip() 会把 activeGrip 清成 -1，命中判定必须
                     * 在它之前算完 —— 之前写在后面，复活了上面注释警告过的
                     * "拖动有效果、松手不落盘" 那类 bug。
                     */
                    boolean endIsNavBottom = isNavGripBottom(activeGrip);
                    resetGrip();
                    if (dividerMoved) {
                        if (!snapVertical && snapIdx >= 0 && isMediaTimePair()) {
                            snapPair();
                        } else if (preset.isSplitLike() && !snapVertical && snapIdx >= 0 && snapIsTime) {
                            snapRowTiers(snapIdx);
                        }
                        if (callback != null) {
                            boolean gv = endVertical;
                            int gi = endIndex;
                            // 主分隔（横屏竖条 gi==0 / 竖屏横条 gi==-1）走比例；
                            // 三卡布局/条三套的竖缝（gv && !split）也落格权重
                            /*
                             * m504：导航卡下方那条白条拖的是两卡比例，松手要落盘
                             * （rowWeights → Prefs.gridWeights）；上方那条没有比例
                             * 语义，松手什么都不做（点按换位已在别处处理）。
                             */
                            if (gi == NavigationLayoutPolicy.NAV_GRIP_INDEX) {
                                if (endIsNavBottom && rowWeights != null) {
                                    callback.onGridChanged(rowWeights);
                                }
                            } else if (preset.isMainDivider(gv, gi)) {
                                /*
                                 * m497（用户「导航态所有白条都放开、永久生效」）：
                                 * 删掉 m250 的 navTransient 拦截。
                                 *
                                 * setLayout 传入的 ratio/rowW 是 Prefs 持久化值，
                                 * 导航挤压只在 applyNav 的 frame 里算、不写回
                                 * SlotGrid 字段。这里落盘的是用户拖出来的干净值。
                                 */
                                callback.onRatioChanged(ratio);
                            } else {
                                /*
                                 * m497：行权重分支同样放开 navTransient。
                                 * rowWeights 是用户拖动后的值，不是导航临时值。
                                 */
                                callback.onGridChanged(rowWeights);
                            }
                        }
                    } else if (tabGrabbed && !dividerReset) {
                        // 点一下小标签（没拖动）：时间卡直接回到简档
                        // （野菜参照"点一下或往回拖就展开"）。
                        expandTimeRow();
                    } else if (!dividerReset) {
                        // 点一下：两侧对调（原桌面「点一下两边交换」）。
                        // split 家族只有主分隔条有"两侧"（横屏竖条 gi==0 / 竖屏
                        // 横条 gi==-1）；三等分与条三套的格间缝点一下 =
                        // 对调相邻两卡（野菜语义）。
                        boolean canFlip = false;
                        boolean swapRows = false;
                        int swapIdx = -1;
                        if (activeGrip >= 0 && activeGrip < gripRects.size()) {
                            int gi = gripIndex.get(activeGrip);
                            boolean gv = gripVertical.get(activeGrip);
                            if (preset.isMainDivider(gv, gi)) {
                                canFlip = true;
                            } else if (gi >= 0) {
                                swapRows = true;
                                swapIdx = gi;
                            }
                        }
                        boolean navGripClick = false;
                        if (activeGrip >= 0 && activeGrip < gripIndex.size()
                                && gripIndex.get(activeGrip) == NavigationLayoutPolicy.NAV_GRIP_INDEX) {
                            navGripClick = true;
                        }
                        if (navGripClick && callback != null) callback.onNavGripClick();
                        else if (swapRows && callback != null) callback.onSwapRows(swapIdx);
                        else if (canFlip && callback != null) callback.onFlip();
                    }
                    /*
                     * m504：松手后清掉实时两卡权重 —— 落盘已在上面
                     * onGridChanged 完成，几何回到「读 pref」的常态。
                     */
                    LayoutPreset.clearLiveRowWeights();
                    // 放在比例落盘 / 卡数重排之后：宿主这时才拿得到最终矩形。
                    // 不能放进 dividerMoved 分支：slop 之前 ratio 也可能已经动过，
                    // 那条路径同样需要在松手时结束隐藏态。
                    endRatioDrag();
                    dividerMode = false;
                    dividerMoved = false;
                    activeGrip = -1;
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    removeCallbacks(dividerHoldTask);
                    // 被系统取消也要恢复，否则高德会一直藏着
                    endRatioDrag();
                    // m305：手势被取消时 realtime 值必须一起丢，否则下一次重排沿用旧值
                    LayoutPreset.clearLiveNavRatio();
                    LayoutPreset.clearLiveRowWeights();
                    dividerMode = false;
                    dividerMoved = false;
                    activeGrip = -1;
                    resetGrip();
                    return true;
                default:
                    return true;
            }
        }

        if (!picked) {
            /*
             * 走到这里说明没有子 View 接管这条手势 —— 桌面上的卡片本身不消费触摸
             * （WidgetHost 没有点击行为），地图位才消费。
             *
             * 关键：DOWN 必须返回 true。返回 false 的话 ViewGroup 认为整条手势
             * 没人处理，之后的 MOVE 只走 onTouchEvent、且**不再派发**，
             * onInterceptTouchEvent 里的横扫判定一次也收不到 —— 表现就是
             * "在卡片上横着拖，什么都没发生"。实测起点落在右列卡片上时正是如此。
             */
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                // m307：复位「本次手势已切过视频」，否则标志一旦置 true 就再也不会清，
                // 表现为「只有第一次滑动能用」。
                blankSwiped = false;
            }
            if (e.getActionMasked() == MotionEvent.ACTION_MOVE) trackSweep(e);
            return true;
        }

        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_MOVE: {
                View v = getChildAt(pickedChild);
                if (v == null) return true;
                /*
                 * moving 必须在这里也置位，不能只在 onInterceptTouchEvent 里置。
                 *
                 * ViewGroup 只有在"有子 View 消费了 DOWN"时才会继续回调 intercept；
                 * 桌面上的卡片是不消费触摸的（WidgetHost 没有点击行为），DOWN 直接落到
                 * 本类的 onTouchEvent，之后整条手势都不再经过 intercept —— 于是 moving
                 * 永远是 false，松手时被当成"按住没动"，弹出菜单而不是换位。
                 */
                if (!moving && beyondSlop(e)) {
                    moving = true;
                    disallowParentIntercept(true);
                    lift(getChildAt(pickedChild));   // m644：真正拖动才抬起
                }
                v.setTranslationX(e.getX() - downX);
                v.setTranslationY(e.getY() - downY);
                // 卡片中心落在哪一格，就高亮哪一格。
                float cx = v.getLeft() + v.getTranslationX() + v.getWidth() / 2f
                        - getPaddingLeft();
                float cy = v.getTop() + v.getTranslationY() + v.getHeight() / 2f
                        - getPaddingTop();
                int from = slotOfChild(pickedChild);
                int t = slotAt(cx, cy, from);
                if (t != hoverSlot) {
                    hoverSlot = t;
                    invalidate();
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                /*
                 * 下标必须在 drop() 之前取走。
                 *
                 * drop() 会走 resetDrag()，把 pickedChild 清成 -1；之后再 widgetAt(...)
                 * 拿到的是 null，表现就是"长按有震动、卡片也抬起来了，松手却什么都不弹"。
                 * 这个顺序在 M2 的 onHoldReleased 里是对的，搬到这里时漏掉了。
                 */
                final int child = pickedChild;
                View v = getChildAt(child);
                int from = slotOfChild(child);
                boolean wasMoving = moving;
                float cx = 0, cy = 0;
                if (v != null) {
                    cx = v.getLeft() + v.getTranslationX() + v.getWidth() / 2f;
                    cy = v.getTop() + v.getTranslationY() + v.getHeight() / 2f;
                }
                drop(v);
                if (!wasMoving) {
                    WidgetView wv = widgetAt(child);
                    if (wv != null && callback != null) callback.onWidgetMenu(wv, from);
                } else {
                    int to = slotAt(cx - getPaddingLeft(), cy - getPaddingTop(), from);
                    if (to >= 0 && to != from && callback != null) callback.onSwap(from, to);
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                drop(getChildAt(pickedChild));
                return true;
            default:
                return true;
        }
    }

    /**
     * 整屏横扫进负一屏：起点落在图标、卡片还是缝里都算。
     *
     * 上一版只在"DOWN 落在格子之外"时才认横扫，可格子铺满整屏，真正的空白只剩
     * 几条缝和边缘几像素 —— 想切页得先精准戳中缝，等于没有入口。
     * 手指从图标上横向拖开本来就不是"点这个图标"的动作，拦下来切页比让它
     * 变成一次空划有用。阈值 48dp（且不短于 4 倍 touchSlop）：短划和竖向拖都不触发。
     *
     * 方向 = 手指往右推。桌面是"第 0 页"，负一屏按惯例挂在它的右边：往右推是
     * "把左边的桌面推开、露出右边那一页"，回来的动作自然就是往左推。之前做反了
     * （右推打开、左推退出都写成了左推打开），手感和图标方向对不上，用一次就记错。
     *
     * 两条路径都要调：子 View 消费了 DOWN 时走 onInterceptTouchEvent，
     * 没有子 View 消费时走 onTouchEvent（见那边的注释）。
     */
    /** m38：右滑触发距离；跟手进度按它线性映射，两条手势路径共用同一口径。 */
    private float sweepTrigger() {
        return Math.max(touchSlop * 4f, Ui.dpf(getContext(), 48));
    }


    /**
     * m38：右滑跟手。原实现只认"越过阈值就立刻开页"，用户拖的时候桌面毫无反馈
     * （空白区更夸张，超过 slop 就翻页）；现在 0..1 逐帧上报给宿主编排组件，
     * 达到阈值仍按老语义 onBlankSwipeRight()，不达阈值由宿主回弹。
     * 返回 true = 已提交开页，调用方应拦截手势。
     */
    private boolean trackSweep(MotionEvent e) {
        if (blankSwiped) return true;
        float dx = e.getX() - downX;
        float dy = e.getY() - downY;
        float trigger = sweepTrigger();
        /*
         * m433：横向占优就进入跟手，**方向由 dx 的符号决定**。
         *
         * 原来只认 dx > 0（右滑开负一屏），dx < 0 会落到下面的 abortSwipe()。
         * 现在两个方向都要：
         *
         *   dx > 0 → 右滑 → 负一屏（onBlankSwipeRight）
         *   dx < 0 → 左滑 → 应用页（onBlankSwipeLeft）
         *
         * 判据用 |dx| 而不是 dx，这样"横向占优"这一条对两个方向是同一个标准；
         * 阈值也用 |dx| 比，否则左滑要拖 48dp、右滑要拖 48dp 但符号相反会永远不达标。
         */
        float adx = Math.abs(dx);
        /*
         * m433：跳变保护 —— 单次 MOVE 位移超过半屏判为异常，丢弃。
         *
         * <h4>为什么需要它（实测证据）</h4>
         *
         * 模拟器 `input swipe 1000 400 600 400 200`（明显左滑）的事件序列：
         *
         * <pre>
         *   MOVE dx=-64.0        ← 正常
         *   MOVE dx=+1024.968    ← 跳变！最终判定成了右滑、打开了负一屏
         * </pre>
         *
         * 真实手指一帧移动不可能有 1000px。这类事件来自注入工具的收尾伪事件
         * 或触摸板残留。若不做保护，方向会被最后一帧的噪声推翻 ——
         * 用户看到的就是"明明往左滑，却打开了负一屏"。
         *
         * <p>半屏作为门限：正常快速横扫一帧最多也就一两百 px，半屏留足了余量。
         */
        /*
         * m433 说明：这里**没有**做"跳变过滤"。
         *
         * 排查过程中一度想加（LDPlayer 的 input swipe 会把坐标放大到屏幕外，
         * 实测 dx 到 700~840，导致左滑被判成右滑）。但那是**注入工具的缺陷**，
         * 不是产品真实输入：手指一帧不可能横移 700px。
         *
         * 为工具的假事件写生产代码，代价是真实场景里快速横扫可能被误判丢弃 ——
         * 这是拿真实用户体验补测试工具的洞，方向错了。所以最终没加。
         * 模拟器上请用 tap 或真车验证方向，不要用 input swipe 判左右。
         */
        if (adx > 0f && adx > Math.abs(dy) * 1.6f) {
            if (adx >= trigger) {
                blankSwiped = true;
                blankDown = true;          // 交给 onTouchEvent 收尾：吃掉 UP，别漏成点击
                swipeTracking = false;
                removeCallbacks(blankTask);
                cancelPickup();
                /*
                 * m435：方向取**锁定值**，不看当前帧的 dx。
                 *
                 * 旧代码这里的注释写着"方向在这里一锤定音"，但它实际是拿达阈值
                 * 那一帧的 dx 符号现算 —— 恰恰是最容易混入触摸驱动收尾伪事件的
                 * 那一帧。实测日志：左滑起手 dx=-34（方向明确），收尾帧却变成
                 * dx=+521、curX=1530（超出 1280 屏宽），于是左滑开成了负一屏。
                 *
                 * 现在方向在进入跟手那一帧就锁进 swipeDirSign，这里只读不算。
                 * 锁定值为 0（起手第一帧 dx 恰为 0、后续没再更新）时才回退。
                 */
                int sign = swipeDirSign != 0 ? swipeDirSign
                        : cn.aomcarfiled.data.ChromeExitDirection.lockSweepSign(0, dx);
                android.util.Log.i("leghome.SWEEP", "FIRED sign=" + sign
                        + " dx=" + dx + " downX=" + downX + " curX=" + e.getX()
                        + " -> " + (sign > 0 ? "onBlankSwipeRight(负一屏)" : "onBlankSwipeLeft(应用页)"));
                if (sign > 0) {
                    if (callback != null) callback.onBlankSwipeRight();
                } else {
                    if (callback != null) callback.onBlankSwipeLeft();
                }
                return true;
            }
            if (!swipeTracking) {
                swipeTracking = true;
                removeCallbacks(blankTask);
                cancelPickup();             // 跟手期间别让长按弹菜单/抬卡片
                /*
                 * m435：方向在**进入跟手这一帧**锁定，此后不再改判。
                 *
                 * 手势方向在起手几十毫秒内就确定了，锁在最早那帧既符合用户意图，
                 * 也天然免疫尾部的驱动噪声。判 0 时不锁（起手第一帧 dx 可能恰为 0），
                 * 留给下一帧。
                 */
                swipeDirSign = cn.aomcarfiled.data.ChromeExitDirection
                        .lockSweepSign(swipeDirSign, dx);
                /*
                 * m433：跟手一开始就把方向告诉宿主，让它按方向选位移轴。
                 *
                 * 为什么要在**进入跟手时**而不是到达阈值时通知：跟手期间
                 * 每帧都在调 onSwipeProgress，宿主必须知道"这一帧该往左移还是
                 * 只缩放"。等阈值再通知就晚了 —— 那时前半程已经画错方向。
                 */
                if (callback != null) callback.onSwipeDirection(dx > 0);
            }
            /*
             * 进度一律上报正值 0..1（视口只做缩放淡出 + 按方向位移），
             * 方向不通过进度传给宿主 —— 宿主在 openSubPage 时就知道了。
             * 这样 SwipeProgressListener 的契约与方向解耦，将来加第三个方向
             * 也不需要改它的签名。
             */
            if (swipeProgress != null) swipeProgress.onSwipeProgress(adx / trigger);
        } else if (swipeTracking) {
            abortSwipe();
        }
        return false;
    }

    /** 未达阈值松手、手势转向、被 CANCEL：通知宿主把组件回弹到原位。 */
    private void abortSwipe() {
        if (!swipeTracking) return;
        swipeTracking = false;
        if (swipeProgress != null) swipeProgress.onSwipeCancel();
    }

    private boolean beyondSlop(MotionEvent e) {
        return Math.abs(e.getX() - downX) > touchSlop || Math.abs(e.getY() - downY) > touchSlop;
    }

    private void pickUp() {
        if (pickedChild < 0 || pickedChild >= getChildCount()) return;
        View v = getChildAt(pickedChild);
        if (v == null) return;
        picked = true;
        moving = false;
        /*
         * 拾起的一刻就封住父级拦截，而不是等看到 MOVE 再封。
         *
         * M2 的外层是 ScrollView，它只要竖向位移超过 slop 就无条件抢手势，
         * 等子 View 反应过来已经收到 CANCEL 了。本版把桌面改成了不滚动的固定版式，
         * 外层没有 ScrollView 了，但这条顺序仍然是正确的写法——以后要嵌进任何
         * 可滚动容器都不必再改一遍。
         */
        disallowParentIntercept(true);
        /*
         * m644（用户「长按音乐卡片会让卡片错误放大」）：长按本身**不再放大**。
         *
         * 原来 pickUp() 里就把整卡抬起来（scale 1.03 + 14dp 投影 + alpha 0.94）。
         * 但长按有两个出口：①松手弹菜单 ②继续拖动换位 —— 只有②需要"抓起来了"的
         * 视觉反馈。①的放大纯属误导：菜单弹出来的同时卡片胖一圈，看着像误触。
         *
         * 放大挪到 moving=true（第一次超过 slop、真正开始拖）那一刻，见 lift()。
         * 长按这一下只留震动 —— 触觉反馈已经说明"按住了"。
         */
        v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
    }

    /** m644：拖起来那一刻的视觉反馈（原 pickUp 里的三项，见那里的注释）。 */
    private void lift(View v) {
        if (v == null) return;
        v.setElevation(Ui.dpf(getContext(), 14));
        v.setScaleX(1.03f);
        v.setScaleY(1.03f);
        v.animate().alpha(0.94f).setDuration(90).start();
    }

    private void onHoldReleased() {
        int child = pickedChild;
        int slot = slotOfChild(child);
        drop(getChildAt(child));
        WidgetView wv = widgetAt(child);
        if (wv != null && callback != null) callback.onWidgetMenu(wv, slot);
    }

    private void drop(View v) {
        if (v != null) {
            v.animate().alpha(1f).setDuration(90).start();
            v.setScaleX(1f);
            v.setScaleY(1f);
            v.setElevation(0f);
            v.setTranslationX(0f);
            v.setTranslationY(0f);
        }
        if (hoverSlot != -1) {
            hoverSlot = -1;
            invalidate();
        }
        resetDrag();
    }

    /**
     * 只撤整卡拾起计时器（供 TimeAppSlots 这类自带长按的子 View 在 DOWN 时调用）。
     * 不复用 cancelPickup()：那支还会清掉空白长按、拖动状态和父级拦截标记，
     * 在子 View 刚开始接管手势时清它们是多余的。卡片主体长按不受影响。
     */
    void cancelPendingPickup() {
        removeCallbacks(pickupTask);
        pickedChild = -1;
    }

    /**
     * m598：给"自己接管按下"的子 View 用 —— 沿父链撤掉整卡长按拾起计时器。
     *
     * <p>现状（用户报的现象）：按住音乐卡上的进度条拖 seek 超过 0.5s，
     * {@link #onInterceptTouchEvent} 在 DOWN 里排的 `pickupTask` 照样会响，
     * 卡片被拾起（scale 1.03 + 14dp 投影 + alpha 0.94）；松手时 UP 被进度条消费，
     * 宿主收不到 UP，`drop()` 不执行 —— 放大态就一直挂着。
     *
     * <p>为什么不能靠"子 View 消费 DOWN 就自动撤"：桌面卡身本身也会消费事件，
     * 那样会把**整卡长按拾起**一起废掉（实测：加了全局撤销后卡身长按不再拾起）。
     * 所以只在真正"接管手势"的控件里显式调用。
     */
    static void cancelPickupFor(android.view.View child) {
        android.view.ViewParent p = child == null ? null : child.getParent();
        while (p != null) {
            if (p instanceof SlotGrid) {
                ((SlotGrid) p).cancelPendingPickup();
                return;
            }
            p = p.getParent();
        }
    }

    private void cancelPickup() {
        removeCallbacks(pickupTask);
        removeCallbacks(blankTask);
        picked = false;
        pickedChild = -1;
        moving = false;
        disallowParentIntercept(false);
    }

    private void resetDrag() {
        abortSwipe();
        cancelPickup();
        removeCallbacks(dividerHoldTask);
        // 上一轮手势若没走到 UP/CANCEL（例如被父容器吃掉），在这里兜底恢复
        endRatioDrag();
        dividerMode = false;
        baseRowW = null;
        tabGrabbed = false;
    }

    private void disallowParentIntercept(boolean disallow) {
        ViewParent p = getParent();
        if (p != null) p.requestDisallowInterceptTouchEvent(disallow);
    }

    // ------------------------------------------------------------ 命中测试

    /**
     * 命中哪一条可拖动边界，返回下标，没有则 -1。
     *
     * 命中区不能按整条来：仪表盘的横条横跨两列、正好压在屏幕中线上，
     * 按整条 ±14dp 收手势的话，屏幕中部会横着一条 30dp 高的"死区"——
     * 在那儿右滑进负一屏、拖卡片全都不响应，用户只会觉得桌面卡住了。
     * 所以沿条方向再限一段：只有靠近那根小白条（各方向 120dp 内）才算抓到。
     */
    private int inDivider(float x, float y) {
        if (gripRects.isEmpty()) return -1;
        Context c = getContext();
        int pad = Ui.dp(c, DIVIDER_TOUCH_DP);
        int reach = Ui.dp(c, GRIP_REACH_DP);
        for (int i = 0; i < gripRects.size(); i++) {
            Rect r = gripRects.get(i);
            /*
             * m309（用户「音乐卡片被完全收起后的底部小白条不会跟随手指拖动」）：
             * 这里**不能**再判 `r.isEmpty()`。
             *
             * 一条缝的矩形是「两张卡之间那道 4dp 空隙」，宽或高本来就是几十像素。
             * 但**收起态**那张卡高度是 0，缝矩形于是被压成 0 高 ——
             * `Rect.isEmpty()` 对 0 高返回 true，于是这条缝被整个跳过：
             * 看得见（onDraw 按 centerY 画了一根）、摸不到（命中被跳过）。
             * 用户在收起态拖底部白条，手势穿透到底下的音乐卡，直接把酷我拉起来了。
             *
             * 正确判据是「有没有面积可拖」，即宽高都 > 0；收起态那条缝
             * 高度为 0 但宽度是满屏，仍然要能抓住。真正的空矩形（宽高都为 0，
             * 相当于没有几何）才该跳过。
             */
            if (r.width() <= 0 || r.height() < 0) continue;
            if (gripVertical.get(i)) {
                if (x >= r.left - pad && x <= r.right + pad
                        && Math.abs(y - r.exactCenterY()) <= reach) return i;
            } else {
                if (y >= r.top - pad && y <= r.bottom + pad
                        && Math.abs(x - r.exactCenterX()) <= reach) return i;
            }
        }
        return -1;
    }

    /**
     * 右栏行高拖动（dragRows）：拖一条横缝，改它所在那一列两侧两行的行高，
     * 别列不动 —— 手指走多少画面动多少，1:1 跟手。
     *
     * 直接以**像素**为目标（见下），松手后按"高度 − 下限"反推权重落盘，
     * 和 LayoutPreset.allocSplitRows 用同一套下限与公式，拖到的位置能被
     * 精确还原。有界重写注：仪表盘的纯权重拖动路径已随预设收敛删除，
     * 横缝现在只此一条语义。
     */
    private void dragRows(int index, MotionEvent e, boolean vertical) {        if (preset.hasSegmentDividers()) {
            if (rowWeights == null || rowWeights.length != dividerBaseSegments.length) {
                rowWeights = new float[dividerBaseSegments.length];
            }
            float old0 = rowWeights.length > 0 ? rowWeights[0] : 0;
            float old1 = rowWeights.length > 1 ? rowWeights[1] : 0;
            float old2 = rowWeights.length > 2 ? rowWeights[2] : 0;
            int delta = Math.round(vertical ? e.getX() - downX : e.getY() - downY);
            cn.aomcarfiled.data.SegmentSizing.drag(rowWeights, dividerBaseSegments,
                    index, delta, Ui.dp(getContext(), 120));
            if ((rowWeights.length < 1 || rowWeights[0] == old0)
                    && (rowWeights.length < 2 || rowWeights[1] == old1)
                    && (rowWeights.length < 3 || rowWeights[2] == old2)) return;
            requestLayout();
            invalidate();
            if (callback != null) callback.onGridDragging(rowWeights);
            return;
        }
        if (!vertical && index == 0 && isMediaTimePair()) {
            dragPair(index, e);
            return;
        }
        int n = vertical ? gridCols : gridRows;
        if (n < 2 || index < 0 || index + 1 >= n) return;
        dragRowWeights(index, vertical, e);
    }

    /**
     * m504：时间卡 ↔ 音乐（歌词）卡两卡比例拖动。
     *
     * 从 {@link #dragRows} 里抽出来是为了让换位档导航卡下方那条白条也能走
     * 同一条像素路径 —— 那条白条位置正好在两卡之间（导航卡夹在中间），
     * 用户要「小白条继续拖动、调节时间卡和歌词卡比例」就是拖它改两卡高度。
     */
    private void dragPair(int index, MotionEvent e) {
        {
            /*
             * m504：换位档导航卡夹在两卡中间，pairHeight() 会把导航卡和两条缝
             * 一起算进"总高"—— 比例基数虚高，手指走 74px、时间卡只动 16px
             * （实测就是这个数）。这里按两卡自身高度之和取总高，1:1 跟手。
             */
            /*
             * m504：换位档 total 取「两卡实际占据的高度之和」——导航卡与缝
             * 都不算。这样 share=first/total 与几何层「两卡按权重分剩余空间」
             * 是同一个口径，拖出来的比例才能落到画面。
             */
            float total = navVisible ? pairCardsHeight() : pairHeight();

            float raw = LayoutPreset.clamp(dividerBaseFirstHeight + e.getY() - downY, 0, total);
            /*
             * m409：min0/min1 改调 pairCardMinPx —— 与 snapPair 用同一个出口。
             *
             * 这两个值原来在这里内联算一遍、snapPair 里又内联算一遍，
             * 上次 m369 只改了一处就出现了"拖动按 A 算、松手按 B 吸"的错位。
             */
            float min0 = pairCardMinPx(slotOrder[0]);
            float min1 = pairCardMinPx(slotOrder[1]);
            /*
             * m504：换位档不能沿用非导航态的下限 —— 非导航态 min1 是音乐卡的
             * 内容下限（131dp），导航卡占位后两卡可分配空间本就变小，用内容
             * 下限会把拖动区间压到只剩二十几像素（实测 first 只能 268→292，
             * 用户手感就是"拖了几乎不动"）。导航态只保证两张卡都活着。
             */
            if (navVisible) {
                /*
                 * 导航态下限改用几何层的**结构下限**（squeezeFloorPx）：
                 * 音乐卡的内容下限 131dp=229px 在非导航态是对的（保歌名），
                 * 但导航卡占位后两卡可分配空间本就变小，继续用它当拖动下限，
                 * 时间卡永远只能 268→292（实测就这 24px，用户报"拖不动"）。
                 * 导航态只需保证两张卡都活着 —— 这正是 squeezeFloorPx 的语义。
                 */
                float d = Ui.calDensity(getContext());
                min0 = NavigationLayoutPolicy.squeezeFloorPx(slotOrder, 0, d);
                min1 = NavigationLayoutPolicy.squeezeFloorPx(slotOrder, 1, d);
            }
            /*
             * m309（用户「向上拖动显示音乐小卡不是最小布局」）：
             * 拖动过程**不再**用 collapseFirst 把「小于下限」一律归零。
             *
             * <h4>原来的行为</h4>
             *
             * `collapseFirst(first, total, min0, min1)` 的语义是「低于下限就整个
             * 收起」，它服务的是**松手吸附**（snapPair）。但这段代码把它用在了
             * 每一帧 MOVE 上，于是从收起态往回拖时：
             *
             * <pre>
             *   手指上移 20/40/60px…  first = 20/40/60 → 仍 &lt; min → 一律返回 0
             *   手指上移越过 min     first 突然跳到 min   ← 中间几十像素全被吞掉
             * </pre>
             *
             * 用户看到的是「拖了半天不动，然后卡片突然弹出来」，而且弹出来时
             * 已经是正常档而不是小卡 —— 正是他报的「不是最小布局」。
             *
             * <h4>现在</h4>
             *
             * 拖动中只做**边界钳制**（不允许把对面那张压到它自己的下限以下），
             * 不强行归零；连续的量就让它连续地长，卡片按真实高度渲染
             * （时间卡自己有计划地落档，媒体卡也有紧凑档），手指走多少、卡长多少。
             *
             * 真正的「收起」交给两个出口，它们才该决定端点：
             *   · 松手吸附 {@link #snapPair()}（阈值 12dp，用户要求过缩小吸附区）
             *   · 手指拖到真的 0 / total（用户明确要收起）
             */
            /*
             * m369（用户「最小尺寸直接空白了」）：
             *
             * min0/min1 已经是「内容下限 64dp + 上下 PAD 各 8dp」= 80dp 外框，
             * 但 m309 为了消掉"拖动半天不动然后突然弹出"改成「raw 在 (0, min) 之间
             * 只做钳制、不归零」，于是留下一个真空白区间：
             *
             *   first = 0        → 收起（正常）
             *   first = 1..79dp  → 内容区 = first-16dp = 0..63dp
             *                      → TimeCardSizing 判 height < 64dp，visible=false
             *                      → **整张卡空白**（时间、日期、图标全没有）
             *   first >= 80dp    → 正常小卡
             *
             * 用户看到的"最小尺寸直接空白"就是中间那 79dp。m309 的本意是消除
             * 卡顿感，代价是留下一个什么都画不出来的高度带，这不可接受。
             *
             * 现在把这段吸附到 min：一旦离开 0 就直接是**完整的小卡**，
             * 不再经过空白带。0 仍然保留（用户明确拖到底就是要收起）。
             * m309 防的"拖半天突然弹出"也随之消失 —— 因为中间不再有空白，
             * 一离开 0 就是内容齐全的最小卡，视觉上是"卡片随即出现"而非"空白后弹出"。
             */
            /*
             * ============================================================
             * m410（用户「一主2卡，上下拖动不再隐藏卡片，可以确保小卡可用性」）：
             * 拖动过程**直接钳在两张卡的下限之间**，raw=0 也拉回最小档。
             *
             * <h4>与 m409 的区别</h4>
             *
             * 之前的写法是 `if (raw > 0f && raw < min0)` —— 特意放过 raw==0，
             * 因为 m409 要支持"拖到底就隐藏"。现在隐藏这条路被撤回，
             * 0 这个端点也就不该存在：手指拖到 0 时卡片立刻塌成一条缝，
             * 松手前的那几帧用户已经在看一张消失的卡了，比松手才隐藏更突兀。
             *
             * <h4>为什么两端都要钳</h4>
             *
             * 只有 `first` 一侧不够：拖到底部时 `total − first` 会小于 min1，
             * 对面那张同样被压穿。两端同时夹住，两张卡任何时刻都不低于自己的
             * 最小可显示档 —— 这正是"确保小卡可用性"的字面含义。
             * ============================================================
             */
            float lo = Math.min(min0, Math.max(0f, total - min1));
            float hi = Math.max(total - min1, Math.min(total, min0));
            /*
             * m504：导航态把拖动行程映射放大。
             *
             * <h4>为什么需要放大</h4>
             *
             * 三卡同存约束下音乐卡不能低于 COMPACT_MIN_DP(116dp) —— 那是
             * 「封面+歌名+三键」的物理下限，再矮整卡消失（用户 m422 明令禁止）。
             * 于是两卡可活动区间只有 (hi−lo) ≈ 78px，用户拖 100px 只能动 24px，
             * 手感像"拖不动"。
             *
             * <h4>做法</h4>
             *
             * 手指走满 SENS 像素就覆盖整个可用区间：位移线性放大到 (hi−lo)/SENS。
             * 位移与结果仍是一一对应、可逆，只是不再 1:1 —— 在窄区间里，
             * "拖得动"比"拖 100px 动 100px"更重要。非导航态区间足够大，保持 1:1。
             */
            float navSpan = hi - lo;
            float rawAdj = raw;
            if (navVisible && navSpan > 0f) {
                float dens = Math.max(1f, Ui.density(getContext()));
                float sens = 40f * dens;
                float base = LayoutPreset.clamp(dividerBaseFirstHeight, lo, hi);
                rawAdj = base + (raw - dividerBaseFirstHeight) * (navSpan / sens);
            }
            float first = LayoutPreset.clamp(rawAdj, Math.min(lo, hi), Math.max(lo, hi));
            float share = Math.max(0f, Math.min(1f, first / Math.max(1f, total)));
            if (rowWeights != null && rowWeights.length == 2
                    && rowWeights[0] == Math.max(0.001f, share)
                    && rowWeights[1] == Math.max(0.001f, 1f - share)) return;
            rowWeights = cn.aomcarfiled.data.CardPairSizing.weights(first, total);
            /*
             * m504：把实时权重交给几何层（换位档两卡高度按权重分配）。
             * 不设的话拖动中几何仍读 pref 旧值，画面只在松手时跳一下。
             */
            LayoutPreset.setLiveRowWeights(rowWeights);
            requestLayout();
            invalidate();
            if (callback != null) callback.onGridDragging(rowWeights);
        }
    }

    /**
     * m504：两卡自身高度之和（不含导航卡与缝）。
     *
     * 换位档导航卡插在两卡之间时，{@link #pairHeight()} 量的是「上面卡顶到
     * 下面卡底」整段，把导航卡和两条缝都算进去了 —— 拖白条换算比例时基数
     * 虚高，手感变成"手指走 74px 卡只动 16px"。调两卡比例要用这个。
     */
    private float pairCardsHeight() {
        if (slotRects.size() != 2) return pairHeight();
        float h0 = Math.max(0, slotRects.get(0).height());
        float h1 = Math.max(0, slotRects.get(1).height());
        if (h0 + h1 <= 0) return pairHeight();
        return h0 + h1;
    }

    /**
     * m504：当前白条是不是导航卡**下方**那条（两卡之间那条）。
     *
     * 上/下两条都标 NAV_GRIP_INDEX，位置一上一下，只能靠矩形中心区分：
     * 下方那条的中心与 navGripRect 重合，上方那条与 navGripTopRect 重合。
     */
    private boolean isNavGripBottom(int gi) {
        if (!navVisible || gi < 0 || gi >= gripRects.size()) return false;
        Rect gr = gripRects.get(gi);
        if (navGripRect.isEmpty()) return false;
        return Math.abs(gr.exactCenterY() - navGripRect.exactCenterY()) < 1f;
    }

    /** m504：按行权重拖（多行版式），从 {@link #dragRows} 抽出。 */
    private void dragRowWeights(int index, boolean vertical, MotionEvent e) {
        int n = vertical ? gridCols : gridRows;
        if (n < 2 || index < 0 || index + 1 >= n) return;
        float[] cur = rowWeights;
        boolean rebuilt = cur == null || cur.length != n;
        if (rebuilt) {
            /*
             * 没拖过（或卡数变过、旧权重被宿主弃用）就按默认权重起步，别全填 1：
             * 首次拖动时画面会从"默认特护布局"跳到等分布局，媒体卡突然变矮，
             * 像抖了一下。行权重按卡型给默认值（媒体 1.5 最高的那套）。
             */
            cur = new float[n];
            for (int i = 0; i < n; i++) {
                cur[i] = !vertical && slotIds != null && i < slotIds.size()
                        ? LayoutPreset.defaultSplitRowWeight(slotIds.get(i)) : 1f;
            }
            rowWeights = cur;
        }
        float[] base = baseRowW;
        if (base == null || base.length != n) {
            /*
             * 起点快照缺了就取当前权重。cur 刚重建过的话必须跟着取重建值 ——
             * 快照落在全 1、实际布局落在默认权重上，第一根 MOVE 的换算基准
             * 就和画面差开了，手指一动整列跳变。
             */
            base = cur.clone();
            baseRowW = base;
        }

        int span = spanH;
        if (span <= 0) {
            span = getHeight() - getPaddingTop() - getPaddingBottom();
        }

        if (vertical) {
            /*
             * 竖缝拖列宽（三卡布局）：相邻两列按像素重分配，每列至少
             * 120dp（地图/卡的最小可读宽）。权重与行高同存一个数组——键按
             * 方向分存，横屏这条是"列宽"、竖屏是"行高"，互不干扰。
             */
            float free = Math.max(1f, spanW - gap() * (n - 1));
            float sumAll = 0f;
            for (float v : base) sumAll += v;
            float pxPair = base[index] / Math.max(0.01f, sumAll) * free;
            float minPx = Ui.dp(getContext(), 120);
            float wantL = pxPair * base[index] / Math.max(0.01f, base[index] + base[index + 1])
                    + (e.getX() - downX);
            wantL = LayoutPreset.clamp(wantL, minPx, pxPair - minPx);
            float k = wantL / Math.max(1f, pxPair * base[index]
                    / Math.max(0.01f, base[index] + base[index + 1]));
            cur[index] = base[index] * k;
            cur[index + 1] = base[index] + base[index + 1] - cur[index];
            requestLayout();
            invalidate();
            if (callback != null) callback.onGridDragging(cur);
            return;
        }

        /*
         * 左图右栏：直接以**像素**为目标拖。
         *
         * 行高在布局端不是纯权重比例，而是"下限 + 剩余按权重分"
         * （见 LayoutPreset.allocSplitRows）。如果在这里按权重比例换算，
         * 两套数学对不上：手指走 100px 画面挪的不是 100px，且永远拖不到
         * 半屏上限（实测 time 卡钳在 236px，上限 321px 够不着）。
         *
         * 做法：目标高度（像素）由手指直接决定，写回时按"高度 - 下限"
         * 反推权重 —— allocSplitRows 用同一组下限、同一套公式，就能精确
         * 还原拖到的位置，1:1 跟手。上拉缩小时间卡、放大媒体卡自然成立。
         *
         * 找出这条缝所在列：槽矩形 left 相同即同列（多列时各自归一化，
         * 只写回本列的权重，别列不动）。
         */
        int c0 = index;
        int c1 = index + 1;
        if (slotRects.size() > c1 && slotRects.size() > index) {
            int left = slotRects.get(index).left;
            while (c0 > 0 && slotRects.get(c0 - 1).left == left) c0--;
            while (c1 + 1 < slotRects.size() && slotRects.get(c1 + 1).left == left) c1++;
        } else {
            c0 = 0;
            c1 = n - 1;
        }
        // 竖屏列只占地图之外的区域，不能拿整块 spanH 当作卡片列高。
        float freeCol = columnFreeHeight(c0, c1);
        float rem = freeCol;
        for (int i = c0; i <= c1; i++) rem -= rowMinPx(i);
        // 超装已经耗尽可分配空间，不能保存一组布局端无法兑现的拖动权重。
        if (rem <= 0 || dividerBaseSegments.length != n) return;

        float min0 = rowMinPx(index);
        float min1 = rowMinPx(index + 1);
        float halfPx = freeCol / 2f;
        float p0Hi = rowMaxPx(index, halfPx, freeCol);
        float p1Max = rowMaxPx(index + 1, halfPx, freeCol);
        float pair = dividerBaseSegments[index] + dividerBaseSegments[index + 1];
        float lo = Math.max(min0, pair - p1Max);
        float hi = Math.min(p0Hi, pair - min1);
        if (lo > hi) return;
        float p0 = LayoutPreset.clamp(dividerBaseSegments[index] + e.getY() - downY, lo, hi);

        boolean changed = false;
        for (int i = c0; i <= c1 && i < cur.length; i++) {
            float h = dividerBaseSegments[i];
            if (i == index) h = p0;
            else if (i == index + 1) h = pair - p0;
            float next = Math.max(0.001f, n * (h - rowMinPx(i)) / rem);
            changed |= next != cur[i];
            cur[i] = next;
        }
        if (!changed) return;
        requestLayout();
        invalidate();
        if (callback != null) callback.onGridDragging(cur);
    }

    private float columnFreeHeight(int first, int last) {
        int total = 0;
        for (int i = first; i <= last && i < slotRects.size(); i++) total += slotRects.get(i).height();
        return Math.max(1, total);
    }


    /** 与 allocSplitRows 使用同一外框下限，避免拖动目标落入时间卡的隐藏档。 */
    private float rowMinPx(int idx) {
        float m = Ui.dp(getContext(), 84);
        if (slotIds != null && idx >= 0 && idx < slotIds.size()) {
            String cid = slotIds.get(idx);
            if ("media".equals(cid)) {
                boolean lyric = cn.aomcarfiled.data.MediaBridge.state().lyric.length() > 0;
                m = Math.max(m, Ui.dp(getContext(), lyric ? 182 : 150));
            } else if ("time".equals(cid)) {
                // 两卡收起走专用通道；普通多卡的比例换算必须与布局端简档底线一致。
                m = Ui.dp(getContext(), TimeCardSizing.MIN_HEIGHT_DP) + Ui.dp(getContext(), WidgetHost.PAD) * 2f;
            }
        }
        return m;
    }

    /**
     * 某一行能占的最大像素高度：普通卡是可用高度的一半，媒体/歌词卡是全高。
     *
     * 和 LayoutPreset.allocSplitRows 的 maxPx 是同一套规则（2026-11-03
     * 用户需求：卡片高度不超过半屏，只有音乐歌词大卡和歌词大卡允许全屏）。
     */
    private float rowMaxPx(int idx, float halfPx, float freePx) {
        if (slotIds != null && idx >= 0 && idx < slotIds.size()) {
            String cid = slotIds.get(idx);
            if ("media".equals(cid) || "lyric".equals(cid)) return freePx;
        }
        return halfPx;
    }


    /** 返回包含该点的子 View 下标，没有则 -1。坐标是 View 坐标系。 */
    private int childAt(float x, float y) {
        if (hasMapChild() && getChildCount() > 0 && mapRect.contains((int) x, (int) y)) {
            return 0;
        }
        for (int i = 0; i < slotRects.size(); i++) {
            int ci = childOfSlot(i);
            if (ci >= getChildCount()) break;
            if (slotRects.get(i).contains((int) x, (int) y)) return ci;
        }
        return -1;
    }

    /** 拖动落点对应哪一格；落在缝隙里就取中心最近的一格。 */
    private int slotAt(float x, float y, int exclude) {
        for (int i = 0; i < slotRects.size(); i++) {
            if (slotRects.get(i).contains((int) x, (int) y)) return i;
        }
        int best = -1;
        float bestD = Float.MAX_VALUE;
        for (int i = 0; i < slotRects.size(); i++) {
            if (i == exclude) continue;
            Rect r = slotRects.get(i);
            float cx = r.exactCenterX();
            float cy = r.exactCenterY();
            float d = (cx - x) * (cx - x) + (cy - y) * (cy - y);
            if (d < bestD) {
                bestD = d;
                best = i;
            }
        }
        return best;
    }

    private WidgetView widgetAt(int child) {
        if (child < 0 || child >= getChildCount()) return null;
        View v = getChildAt(child);
        return v instanceof WidgetHost ? ((WidgetHost) v).content() : null;
    }

/**
 * 时间行档位吸附（2026-11-05 用户需求"边缘具有吸附性，然后关闭组件"，参照野菜）：
 * 横向小白条松手时，时间行高度落在某档吸附半径内就直接落到那一档——
 * 关闭（≈0） / 最小可读档；导航连续显隐，没有独立的129dp全档。
 * 仅 split 行权重路径有效；写入 rowWeights 后由调用方 onGridChanged 落盘。
 */
private boolean snapRowTiers(int index) {
    int n = gridRows;
    if (n < 2 || index < 0 || index + 1 >= slotRects.size() || slotRects.isEmpty()) return false;
    String id0 = slotIds != null && index < slotIds.size() ? slotIds.get(index) : "";
    String id1 = slotIds != null && index + 1 < slotIds.size() ? slotIds.get(index + 1) : "";
    int timeRow = "time".equals(id0) ? index : "time".equals(id1) ? index + 1 : -1;
    if (timeRow < 0) return false;
    float[] cur = rowWeights;
    if (cur == null || cur.length < n) return false;   // 从没拖过就没落盘，先不吸

    Context c = getContext();
    float curPx = Math.max(1f, slotRects.get(timeRow).height());
    float free = columnFreeHeight(0, slotRects.size() - 1);
    float extra = free;
    float weightSum = 0;
    for (int i = 0; i < n; i++) { extra -= rowMinPx(i); weightSum += cur[i]; }
    if (extra > 0 && weightSum > 0) curPx = rowMinPx(timeRow) + extra * cur[timeRow] / weightSum;
    float pad2 = Ui.dp(c, WidgetHost.PAD) * 2f;
    float tSimple = Ui.dp(c, TimeCardSizing.MIN_HEIGHT_DP) + pad2;
    float target;
    if (curPx < tSimple) {
        // 已经矮于简档：这一段没有任何内容可显示，继续上拉就直接关死——
        // 吸到关闭而不是停在"空壳"半路上（2026-11-05 用户需求"直到关闭组件"）。
        target = Ui.dpf(c, 1f);
    } else {
        target = tSimple;
        if (Math.abs(curPx - target) > Ui.dpf(c, 30f)) return false;
    }
    if (!writeTimeRow(index, timeRow, target)) return false;
    requestLayout();
    invalidate();
    return true;
}

/**
 * 把时间行精确写到目标槽高（px，含 PAD）。
 *
 * 权重语义是 h_i = min_i + rem × w_i / Σw，所以不能只改时间行的权重——
 * 那只会得到"按比例的近似值"。目标先扣时间简档下限，再重分配各行的剩余权重，
 * 总权重保持约等于行数，三位小数落盘后仍能还原，而非写入大于20的像素量。
 *
 * rem = freeCol - Σmin；整列没有余量时保持可读档，不保存无法兑现的目标。
 */
private boolean writeTimeRow(int index, int timeRow, float targetPx) {
    int n = gridRows;
    if (n < 2 || index < 0 || index + 1 >= slotRects.size() || slotRects.isEmpty()) return false;
    float[] cur = rowWeights;
    if (cur == null || cur.length < n) return false;

    int c0 = index, c1 = index + 1;
    if (slotRects.size() > c1) {
        int left = slotRects.get(index).left;
        while (c0 > 0 && slotRects.get(c0 - 1).left == left) c0--;
        while (c1 + 1 < slotRects.size() && slotRects.get(c1 + 1).left == left) c1++;
    } else {
        c0 = 0;
        c1 = n - 1;
    }
    float freeCol = columnFreeHeight(c0, c1);
    float minSum = 0f;
    float sumOthers = 0f;
    for (int i = c0; i <= c1; i++) {
        minSum += rowMinPx(i);
        if (i != timeRow) sumOthers += Math.max(0.001f, cur[i]);
    }
    float rem = freeCol - minSum;
    if (rem <= 0 || sumOthers <= 0f) return false;
    float targetExtra = LayoutPreset.clamp(targetPx - rowMinPx(timeRow), 0, rem);

    float s = n * (rem - targetExtra) / (rem * sumOthers);
    cur[timeRow] = Math.max(0.001f, n * targetExtra / rem);
    for (int i = c0; i <= c1 && i < cur.length; i++) {
        if (i != timeRow) cur[i] = Math.max(0.001f, cur[i] * s);
    }
    return true;
}

/** 点一下屏幕边缘的小标签：时间卡直接回到简档高度（野菜参照"点一下就展开"）。 */
private void expandTimeRow() {
    /*
     * m497（用户「导航态所有白条都放开、永久生效」）：删掉 m250 的导航拦截。
     * 点小标签把 rowWeights 改成 {0.5,0.5} 并落盘，是用户主动的复位操作，
     * 写的是干净的等分值，不是导航挤压的临时几何。
     */
    if (isMediaTimePair()) {
        rowWeights = new float[]{0.5f, 0.5f};
        requestLayout();
        invalidate();
        // 点击恢复也要落盘，否则下次重排还会读到收起端点。
        if (callback != null) callback.onGridChanged(rowWeights);
        return;
    }
    if (timeRowIdx < 0 || timeRowIdx >= slotRects.size()) return;
    Context c = getContext();
    float target = Ui.dp(c, TimeCardSizing.MIN_HEIGHT_DP) + Ui.dp(c, WidgetHost.PAD) * 2f;
    if (writeTimeRow(timeRowIdx, timeRowIdx, target)) {
        requestLayout();
        invalidate();
    }
}

/** 找到时间行下方那条横向缝对应的 grip 序号；没有返回 -1。 */
private int gripForRow(int row) {
    if (isMediaTimePair()) row = 0;
    for (int i = 0; i < gripIndex.size(); i++) {
        if (!gripVertical.get(i) && gripIndex.get(i) == row) return i;
    }
    return -1;
}

private boolean isMediaTimePair() {
    return "split".equals(preset.id)
            && cn.aomcarfiled.data.CardPairSizing.matches(slotOrder);
}

private int pairHeight() {
    if (slotRects.size() != 2) return 1;
    return Math.max(1, Math.max(slotRects.get(0).bottom, slotRects.get(1).bottom)
            - Math.min(slotRects.get(0).top, slotRects.get(1).top) - gap());
}

/**
 * 双卡（时间 / 音乐）松手吸附 —— **唯一出口**，两个结果二选一：
 *
 * <pre>
 *   收起到 0（彻底隐藏）  或  最小可显示档
 * </pre>
 *
 * <h4>m409（用户「一主二卡删除拖动小白条可以彻底隐藏卡片」）</h4>
 *
 * 改动前这段有三个出口，其中最后一个把「0 &lt; h &lt; 最小档」一律抬到最小档：
 *
 * <pre>
 *   if (timeH &gt; 0f &amp;&amp; timeH &lt; target) first = ... target;
 * </pre>
 *
 * 那条是 m369 为「最小尺寸直接空白了」加的 —— 它消灭了空白带，代价是
 * **用户再也拖不出"隐藏"这个结果**：手指拖到只剩 3dp，松手又弹回最小卡。
 * 用户这次明确要"彻底隐藏"，所以：
 *
 * <pre>
 *   h &lt;= COLLAPSE_DP（8dp） → 0     ← 拖到底就是隐藏
 *   h &lt;  最小档             → 最小档
 *   其它                     → 12dp 内吸附到最小档（m307 用户要求缩小吸附区）
 * </pre>
 *
 * 空白带仍然不存在：8dp 以下是 0、8dp 到最小档之间直接跳到最小档，
 * 没有任何一个区间会画出"有高度但没内容"的卡。
 *
 * <h4>为什么用 8dp 而不是 0</h4>
 *
 * 手指不可能精确停在 0。松手位置往往是 2~10px，取 8dp 让"拖到底"的手感
 * 有容差；超过 8dp 就认为用户是想缩小而不是想藏。
 */
private void snapPair() {
    if (slotRects.size() != 2) return;
    float total = pairHeight();
    if (total <= 0) return;

    // UP 的最终权重尚未进入下一次测量，不能再拿旧矩形把最后几像素覆盖回去。
    float first = cn.aomcarfiled.data.CardPairSizing.first(
            (int) total, 0, 0, 1, 1, rowWeights);

    /*
     * ============================================================
     * m410（用户「一主2卡，上下拖动不再隐藏卡片，可以确保小卡可用性」）：
     * **取消"拖到底 = 隐藏"这条出口**，最小档就是下限。
     *
     * <h4>为什么撤回 m409 的"彻底隐藏"</h4>
     *
     * m409 我按「删除拖动小白条可以彻底隐藏卡片」实现了 h ≤ 8dp → 0。
     * 用户实测后明确：上下拖动**不该能隐藏卡片**，要保证小卡始终可用。
     *
     * 这个判断是对的 —— 隐藏之后那张卡只剩屏幕边缘一条缝，用户在桌面上
     * 看不到任何"这里还能放卡"的提示，想找回来得先想起去点边缘标签；
     * 而小卡档（时间 80dp / 音乐 72dp）已经把内容压到最小可读，再往下
     * 省下的空间也只够多铺一丁点壁纸，收益远小于"卡片消失"的困惑。
     *
     * <h4>现在只剩两个结果</h4>
     *
     * <pre>
     *   h &lt; 最小档            → 最小档（不再归零）
     *   最小档 ±12dp          → 吸附到最小档（m307 用户要求的吸附区）
     *   其它                   → 保持原样
     * </pre>
     *
     * 空白带（有高度但画不出内容的 1~79dp）依然不存在：它们全部被抬到最小档，
     * 与 m369 修「最小尺寸直接空白了」的口径一致。
     */
    for (int i = 0; i < 2; i++) {
        float h = (i == 0) ? first : total - first;
        float min = pairCardMinPx(slotOrder[i]);
        float snapped;
        if (h < min) {
            snapped = min;                // 低于最小档一律抬上来（含 h=0）
        } else if (Math.abs(h - min) <= Ui.dpf(getContext(), 12)) {
            snapped = min;                // 最小档吸附（m307：半径 30→12dp）
        } else {
            snapped = h;                  // 保持原样
        }
        if (snapped == h) continue;
        first = (i == 0) ? snapped : total - snapped;
        break;                            // 一次只动一张：另一张由 first 反算，自动让位
    }

    rowWeights = cn.aomcarfiled.data.CardPairSizing.weights(first, total);
    requestLayout();
    invalidate();
}

/**
 * 单张卡的最小可显示外框高度（含上下 PAD）。
 *
 * <p>时间卡用 {@link TimeCardSizing#MIN_HEIGHT_DP}（它有自己的分档阈值，
 * 低于 64dp 会整卡收起），其余卡用 56dp。
 *
 * <h4>m409：从 snapPair / dragRows / snapRowTiers 三处重复的内联表达式收成一处</h4>
 *
 * 这三处原来各写一遍 `"time".equals(id) ? MIN_HEIGHT_DP : 56 + PAD*2`，
 * 改一个数要同步三个地方 —— 上次 m369 就是因为只在 snapPair 里改了、
 * dragRows 里留着旧口径，出现"拖动时按 A 算、松手按 B 吸"的错位。
 */
private float pairCardMinPx(String cardId) {
    // MIN_HEIGHT_DP 是 float（TimeCardSizing 用它做淡入阈值），这里保持 float 链
    float content;
    if ("time".equals(cardId)) {
        content = TimeCardSizing.MIN_HEIGHT_DP;
    } else {
        /*
         * m421（用户「放弃小卡，直接使用大卡」，选定 B：拖动止于大卡门槛）：
         * 音乐卡拖动下限 56 → FULL_MIN_DP(140dp)。
         *
         * <h4>为什么必须跟着抬</h4>
         *
         * 小卡档取消后，矮于 140dp 的卡不再有自己的样式，而是**整卡收起**。
         * 若拖动下限还停在 56dp，用户往下拖时卡片会在 140dp 处突然消失 ——
         * 不是"变小"，是"没了"，比原先的小卡更难理解。下限抬到 140dp 后，
         * 拖动止于此，用户永远拖不出收起态。
         *
         * <h4>与「布局算出更矮槽位」的关系</h4>
         *
         * m430（用户「封面下移隐藏进度条与三键形成排列，为音乐卡最小高度」）：
         * 下限 140 → COMPACT_MIN_DP(116dp)。
         *
         * 140 那个值问的是「进度条还塞不塞得下」，而拖动下限该问的是
         * 「这张卡还成不成立」。去掉进度条后大卡结构仍完整（封面 + 歌名 +
         * 三键），物理下限降到 116dp —— 用户那句「为音乐卡最小高度」就是
         * 要求拖动能真的到这儿，而不是停在 140dp 看着还有 24dp 没用上。
         *
         * 本方法只管**拖动**的钳制。若版式比例算出的槽位本身矮于 116dp
         * （例如竖屏三等分、一主二卡被地图挤压），那是布局而非拖动的结果，
         * 由 MediaCard.applyShape 的 NONE 分支整卡收起兜底。
         */
        content = MediaShape.COMPACT_MIN_DP;
    }
    float contentPx = Ui.dp(getContext(), content);
    float padPx = Ui.dp(getContext(), WidgetHost.PAD) * 2f;
    return contentPx + padPx;
}
}
