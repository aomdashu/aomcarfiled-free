package cn.aomcarfiled.ui;

import android.content.ComponentCallbacks;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.PixelFormat;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Toast;

import cn.aomcarfiled.compat.GlobalActions;
import cn.aomcarfiled.compat.Overlay;
import cn.aomcarfiled.data.GesturePolicy;
import cn.aomcarfiled.data.Prefs;

/**
 * 全屏手势的边缘触摸条（m507）。
 *
 * 参考嘟嘟哈弗「虚拟导航手势」与应用管家「侧边手势」：两者本质都是
 * 无障碍服务的边缘悬浮触摸条 + performGlobalAction。本工程这两块底座都已存在
 * （NavAccessibilityService / FloatingStrip），所以这里只新增三条贴边透明 View，
 * 采集到位移后交给纯规则 {@link GesturePolicy} 判定，不重复造无障碍服务。
 *
 * 为什么做成三条独立贴边条而不是一个全屏透明层：
 *  · 全屏层会吃掉整个屏幕的触摸，第三方应用直接失灵；三条窄条只占边缘。
 *  · 每条只认自己那一个方向的滑动，无需在全屏层里做复杂的区域仲裁。
 *
 * 生命周期与三键条一致，由 AppDisplay 统一收口：自家界面可见时收起，
 * 进入第三方应用才亮出。与三键导航/小白点**不互斥**（用户 m507 明确要求）——
 * 两套并存时，底缘手势区与三键横条位置可能重叠，实测观察后再决定是否避让。
 *
 * 2G 内存红线：三条 View + 三个 LayoutParams 是最小常驻集合；onDraw 只画一条
 * 极淡的边缘提示线，Paint 提成字段、宽度构造时算好，onDraw 零分配。
 */
public final class FullGestureBar {

    /*
     * m511：感应区厚度不再写死。旧实现恒等于短边比例的 48dp，用户无法调；
     * 现由 GesturePolicy.EDGE_THICKNESS_OPTIONS 提供 24/32/48/64 四档，默认 48。
     * 这里删除原先的 MIN/MAX_BAR_DP 夹取——档位本身就是合法边界。
     */
    /** 离开自家桌面后延迟亮出，与三键条同节奏，避免切换瞬间闪一下。 */
    private static final long SHOW_DELAY_MS = 260L;

    private static FullGestureBar instance;

    private final Context ctx;
    private final WindowManager wm;
    private WindowManager activeWm;
    private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final GestureView[] bars = new GestureView[3];
    private final WindowManager.LayoutParams[] lps = new WindowManager.LayoutParams[3];
    private int edgePx;
    /** m511：左右感应区宽度档位（dp），attach/refresh/设置页改档时同步。 */
    private int edgeDp;
    /** 底部感应区高度档位（dp），独立于左右缘宽度。 */
    private int bottomEdgeDp;
    private int bottomEdgePx;
    private boolean attached;
    /** m513：当前三条窗口是否可触摸。桌面提示态为 false（FLAG_NOT_TOUCHABLE，纯展示不吃桌面触摸）。 */
    private boolean attachedTouchable = true;
    /** m508：区域示意当前是否显示；由 setHint 在 attach/refresh 时同步，onDraw 只读。 */
    private boolean hintOn;

    private final Runnable attachTask = new Runnable() {
        @Override public void run() { attach(true); }
    };
    /** m513：桌面上的「仅示意」窗口，延迟与全功能条一致，避免切页瞬间闪一下。 */
    private final Runnable hintOnHomeTask = new Runnable() {
        @Override public void run() { attach(false); }
    };

    private final ComponentCallbacks resizeWatch = new ComponentCallbacks() {
        @Override public void onConfigurationChanged(Configuration newConfig) {
            if (!attached) return;
            edgePx = computeEdgePx(edgeDp);
            bottomEdgePx = computeEdgePx(bottomEdgeDp);
            applySize();
            updateArrowStroke();
            for (int i = 0; i < 3; i++) safeUpdate(i);
        }
        @Override public void onLowMemory() { }
    };

    private FullGestureBar(Context c) {
        this.ctx = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        this.wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
        this.edgeDp = Prefs.fullGestureEdgeDp(ctx);
        this.edgePx = computeEdgePx(edgeDp);
        this.bottomEdgeDp = Prefs.fullGestureBottomEdgeDp(ctx);
        this.bottomEdgePx = computeEdgePx(bottomEdgeDp);
    }

    public static FullGestureBar get(Context c) {
        if (instance == null) instance = new FullGestureBar(c);
        return instance;
    }

    // ------------------------------------------------------------ 生命周期

    /** 离开自家桌面时调用，延迟亮出（可触摸的三条手势条）。 */
    public void show() {
        if (!enabled()) return;
        handler.removeCallbacks(hintOnHomeTask);
        handler.removeCallbacks(attachTask);
        handler.postDelayed(attachTask, SHOW_DELAY_MS);
    }

    /**
     * m513/m514：所有自家页面（桌面、设置、抽屉、负一屏等）只显示纯示意的感应区。
     * 为什么自家页面只给 FLAG_NOT_TOUCHABLE 的展示态：桌面底排/组件、设置行
     * 都贴屏幕边缘，可触摸的 48dp 手势区会抢走点击；自家页面也不需要「返回上一
     * 个应用 / 上滑回桌面」。用户 m514 明确要求设置内也能看见示意，因此由
     * AppDisplay 对所有 Activity resume 统一调用本方法；进入第三方应用后仍由
     * AppDisplay.onPause 的 show() 切回可触摸手势条。
     */
    public void showHintOverlay() {
        hintOn = Prefs.fullGestureHint(ctx);
        if (!enabled() || !hintOn) {
            hide();
            return;
        }
        handler.removeCallbacks(attachTask);
        handler.removeCallbacks(hintOnHomeTask);
        handler.postDelayed(hintOnHomeTask, SHOW_DELAY_MS);
    }

    /** 自家界面可见时调用，取消尚未执行的 show()。 */
    public void hide() {
        handler.removeCallbacks(attachTask);
        handler.removeCallbacks(hintOnHomeTask);
        detach();
    }

    /** 设置页改开关后调用。 */
    public void refresh() {
        hintOn = Prefs.fullGestureHint(ctx);
        syncThickness();
        for (int i = 0; i < 3; i++) {
            if (bars[i] != null) bars[i].setHint(hintOn);
        }
        if (!enabled()) {
            hide();
        } else if (hintOn && !attached) {
            // m514：在设置页重新打开全屏手势时，若示意已开启则立刻挂展示窗。
            attach(false);
        }
    }

    /**
     * m511：设置页改「感应区厚度」后调用——更新三条悬浮窗的宽高并立即重画。
     * 为什么单独一个入口而不是让设置页写 Prefs 后等 attach：浮层此刻可能已经
     * 挂在第三方应用上（用户从设置页切过去还要重新触发），改档必须即时可见。
     */
    public void setEdgeThicknessDp(int dp) {
        int norm = GesturePolicy.normalizeThicknessDp(dp);
        edgeDp = norm;
        int px = computeEdgePx(edgeDp);
        if (px != edgePx) {
            edgePx = px;
            applySize();
            updateArrowStroke();
            for (int i = 0; i < 3; i++) safeUpdate(i);
        }
    }

    /** 单独调整底部感应区高度档位（dp），不影响左右缘宽度。 */
    public void setBottomEdgeThicknessDp(int dp) {
        int norm = GesturePolicy.normalizeThicknessDp(dp);
        bottomEdgeDp = norm;
        int px = computeEdgePx(bottomEdgeDp);
        if (px != bottomEdgePx) {
            bottomEdgePx = px;
            applySize();
            updateArrowStroke();
            safeUpdate(GesturePolicy.EDGE_BOTTOM);
        }
    }

    /** 单独调整底部感应区宽度百分比（45/60/100），立即更新底栏布局。 */
    public void setBottomWidthPct(int pct) {
        int norm = GesturePolicy.normalizeBottomWidthPct(pct);
        if (lps[GesturePolicy.EDGE_BOTTOM] != null) {
            DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
            lps[GesturePolicy.EDGE_BOTTOM].width = computeBottomWidthPx(dm.widthPixels, norm);
            safeUpdate(GesturePolicy.EDGE_BOTTOM);
        }
    }

    private int computeBottomWidthPx(int screenW, int pct) {
        int norm = GesturePolicy.normalizeBottomWidthPct(pct);
        if (norm >= 100 || screenW <= 0) return WindowManager.LayoutParams.MATCH_PARENT;
        return Math.max(bottomEdgePx * 2, Math.round(screenW * (norm / 100f)));
    }

    /** 按当前 Prefs 同步 thickness（refresh 入口用，避免设置页直接读 Prefs 两次口径不同）。 */
    private void syncThickness() {
        setEdgeThicknessDp(Prefs.fullGestureEdgeDp(ctx));
        setBottomEdgeThicknessDp(Prefs.fullGestureBottomEdgeDp(ctx));
    }

    /** m508：区域示意开关即时生效，不重启浮层。 */
    public void setHint(boolean on) {
        hintOn = on;
        for (int i = 0; i < 3; i++) {
            if (bars[i] != null) bars[i].setHint(on);
        }
        // m514：在设置页刚打开「区域示意」时浮层还没挂（AppDisplay 在 resume 时
        // hint 还是 false 被 hide 了），这里必须立即挂展示窗，否则用户看不到反馈。
        if (on && enabled() && !attached) {
            attach(false);
        }
        // 展示态完全依赖示意开关；关掉后没有可见内容，直接收起三条展示窗。
        if (!on && attached && !attachedTouchable) hide();
    }

    private boolean enabled() {
        return Prefs.fullGestureEnabled(ctx) && Overlay.canDraw(ctx) && wm != null;
    }

    /**
     * 感应区像素厚度 = 用户选定的 dp 档位 × density。
     * 为什么不取短边比例：用户明确要「厚度调节」，档位才是唯一事实源；
     * 90% 车机竖屏/横屏的 density 都是 1.5~2，dp 换算已能跨分辨率一致。
     */
    private int computeEdgePx(int targetDp) {
        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        float density = dm.density > 0 ? dm.density : 1f;
        int dp = GesturePolicy.normalizeThicknessDp(targetDp);
        return Math.max(1, Math.round(dp * density));
    }

    /** m511：箭头线宽跟 density 走，改厚度时不需要重建 View，只重算画笔宽度。 */
    private void updateArrowStroke() {
        for (int i = 0; i < 3; i++) {
            if (bars[i] != null) bars[i].applyDensityStroke();
        }
    }

    private void attach(boolean touchable) {
        if (!enabled()) return;
        if (attached) {
            // 切展示态/手势态必须重建窗口：WindowManager 对运行中窗口的 type/flags 变更不稳，
            // 且 addView 失败的两条要能按新 flags 重挂。
            if (attachedTouchable == touchable) return;
            detach();
        }
        hintOn = Prefs.fullGestureHint(ctx);
        edgeDp = Prefs.fullGestureEdgeDp(ctx);
        edgePx = computeEdgePx(edgeDp);
        bottomEdgeDp = Prefs.fullGestureBottomEdgeDp(ctx);
        bottomEdgePx = computeEdgePx(bottomEdgeDp);
        WindowManager a11yWm = null;
        boolean useA11yOverlay = a11yWm != null;
        activeWm = useA11yOverlay ? a11yWm : wm;
        int added = 0;
        for (int i = 0; i < 3; i++) {
            if (bars[i] == null) bars[i] = new GestureView(ctx, i);
            bars[i].setHint(hintOn);
            bars[i].setClickable(touchable);
            lps[i] = layoutParams(i, touchable, useA11yOverlay);
            try {
                activeWm.addView(bars[i], lps[i]);
                added++;
            } catch (Throwable t) {
                if (useA11yOverlay && wm != null) {
                    // 回退普通悬浮窗，防止某些 ROM 拒绝无障碍浮层
                    lps[i] = layoutParams(i, touchable, false);
                    try {
                        activeWm = wm;
                        wm.addView(bars[i], lps[i]);
                        added++;
                    } catch (Throwable ignore) {
                        lps[i] = null;
                    }
                } else {
                    lps[i] = null;
                }
            }
        }
        attachedTouchable = touchable;
        attached = added > 0;
        // 展示态只在自家页使用：把三条窗的触摸事件也彻底关掉（FLAG_NOT_TOUCHABLE 已保证
        // 系统不派发，但部分 ROM 的 overlay 层仍会先走 View 的 onTouch 自检，置 clickable=false 兜底）。
        if (!touchable) {
            for (int i = 0; i < 3; i++) if (bars[i] != null) bars[i].setEnabled(false);
        } else {
            for (int i = 0; i < 3; i++) if (bars[i] != null) bars[i].setEnabled(true);
        }
        if (attached) {
            try {
                ctx.registerComponentCallbacks(resizeWatch);
            } catch (Throwable ignore) {
            }
        }
    }

    private void detach() {
        WindowManager targetWm = activeWm != null ? activeWm : wm;
        for (int i = 0; i < 3; i++) {
            if (lps[i] != null && bars[i] != null) {
                try {
                    targetWm.removeView(bars[i]);
                } catch (Throwable ignore) {
                }
            }
            lps[i] = null;
        }
        activeWm = null;
        if (!attached) return;
        try {
            ctx.unregisterComponentCallbacks(resizeWatch);
        } catch (Throwable ignore) {
        }
        attached = false;
    }

    // ------------------------------------------------------------ 窗口

    private WindowManager.LayoutParams layoutParams(int edge, boolean touchable, boolean a11yOverlay) {
        int type = a11yOverlay
                ? WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
                : (Build.VERSION.SDK_INT >= 26
                        ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE);
        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
        if (!touchable) flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        int w, h, gravity;
        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        // m737：左右返回热区避让顶部与底部边角按钮（仅覆盖垂直居中 70%），减少误吞高德/底栏点击。
        int sideH = Math.max(edgePx * 2, Math.round(dm.heightPixels * 0.70f));
        if (edge == GesturePolicy.EDGE_LEFT) {
            w = edgePx; h = sideH;
            gravity = Gravity.CENTER_VERTICAL | Gravity.LEFT;
        } else if (edge == GesturePolicy.EDGE_RIGHT) {
            w = edgePx; h = sideH;
            gravity = Gravity.CENTER_VERTICAL | Gravity.RIGHT;
        } else {
            w = computeBottomWidthPx(dm.widthPixels, Prefs.fullGestureBottomWidthPct(ctx));
            h = bottomEdgePx;
            gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        }
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(w, h, type, flags,
                PixelFormat.TRANSLUCENT);
        p.gravity = gravity;
        p.x = 0;
        p.y = 0;
        return p;
    }

    private void applySize() {
        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        int sideH = Math.max(edgePx * 2, Math.round(dm.heightPixels * 0.70f));
        for (int i = 0; i < 3; i++) {
            if (lps[i] == null) continue;
            if (i == GesturePolicy.EDGE_BOTTOM) {
                lps[i].width = computeBottomWidthPx(dm.widthPixels, Prefs.fullGestureBottomWidthPct(ctx));
                lps[i].height = bottomEdgePx;
            } else {
                lps[i].width = edgePx;
                lps[i].height = sideH;
            }
        }
    }

    private void safeUpdate(int i) {
        if (!attached || lps[i] == null || bars[i] == null) return;
        WindowManager targetWm = activeWm != null ? activeWm : wm;
        try {
            targetWm.updateViewLayout(bars[i], lps[i]);
        } catch (Throwable ignore) {
        }
    }

    // ------------------------------------------------------------ 视图

    private final class GestureView extends View {
        private final int edge;
        /** 极淡提示线（示意关闭时用），常驻。 */
        private final android.graphics.Paint linePaint = new android.graphics.Paint();
        /** m508：示意色块填充与描边/箭头，构造时配好色，onDraw 不新建对象。 */
        private final android.graphics.Paint fillPaint = new android.graphics.Paint();
        private final android.graphics.Paint arrowPaint = new android.graphics.Paint();
        private final android.graphics.Path arrow = new android.graphics.Path();
        // 跟手特效画笔与复用几何对象（严格保持 onDraw 零分配）
        private final android.graphics.Paint fxFillPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint fxStrokePaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path fxPath = new android.graphics.Path();
        private final android.graphics.RectF fxRect = new android.graphics.RectF();
        private final float density;
        private final float lineW;
        /** m511：示意内缘描边宽度（px），随 density 在构造/改档时算好。 */
        private float edgeW;
        /** m508：示意是否显示，由外部 setHint 驱动；onDraw 只读它，不查 Prefs。 */
        private boolean hintOn;

        private boolean active;
        private boolean armed;
        private boolean holdRecents;
        private float downX, downY;
        private float curY;
        private float fxProgress;
        private android.animation.ValueAnimator retractAnim;
        private final Runnable holdCheck = new Runnable() {
            @Override public void run() {
                if (!active || !armed || edge != GesturePolicy.EDGE_BOTTOM) return;
                if (Prefs.fullGestureBottomMode(ctx) == GesturePolicy.BOTTOM_MODE_HYBRID) {
                    holdRecents = true;
                    performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                    invalidate();
                }
            }
        };
        /** 最后一次 MOVE 的时间戳；松手时用它算"上滑后停顿"的时长。 */
        private long lastMoveT;

        GestureView(Context c, int e) {
            super(c);
            this.edge = e;
            linePaint.setColor(0x14FFFFFF);
            linePaint.setStyle(android.graphics.Paint.Style.FILL);
            fillPaint.setColor(GesturePolicy.HINT_FILL_COLOR);
            fillPaint.setStyle(android.graphics.Paint.Style.FILL);
            arrowPaint.setColor(GesturePolicy.HINT_STROKE_COLOR);
            arrowPaint.setStyle(android.graphics.Paint.Style.STROKE);
            arrowPaint.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            arrowPaint.setStrokeJoin(android.graphics.Paint.Join.ROUND);
            fxFillPaint.setStyle(android.graphics.Paint.Style.FILL);
            fxStrokePaint.setStyle(android.graphics.Paint.Style.STROKE);
            fxStrokePaint.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            fxStrokePaint.setStrokeJoin(android.graphics.Paint.Join.ROUND);
            DisplayMetrics dm = c.getResources().getDisplayMetrics();
            density = dm.density > 0 ? dm.density : 1f;
            lineW = Math.max(1f, density);
            arrowPaint.setStrokeWidth(Math.max(2f, GesturePolicy.HINT_ARROW_STROKE_DP * density));
            fxStrokePaint.setStrokeWidth(Math.max(2.2f, 2.8f * density));
            edgeW = Math.max(1f, GesturePolicy.HINT_EDGE_LINE_DP * density);
        }

        /** m511：改档/转屏后按当前 density 刷新箭头线宽（View 已存在，不重建）。 */
        void applyDensityStroke() {
            DisplayMetrics dm = getResources().getDisplayMetrics();
            float d = dm.density > 0 ? dm.density : 1f;
            arrowPaint.setStrokeWidth(Math.max(2f, GesturePolicy.HINT_ARROW_STROKE_DP * d));
            edgeW = Math.max(1f, GesturePolicy.HINT_EDGE_LINE_DP * d);
            invalidate();
        }

        void setHint(boolean on) {
            if (hintOn == on) return;
            hintOn = on;
            invalidate();
        }

        @Override protected void onDraw(Canvas cv) {
            int w = getWidth();
            int h = getHeight();
            if (hintOn) {
                // 示意开：整条感应区画成半透明强调色块 + 一条擦边线，再叠方向箭头。
                // m511：填充 + 内缘强调色实线描边。旧版示意只在最外缘叠 1px 的 #14FFFFFF
                // 极淡线，在亮底上完全看不见边界，所以现在内缘改用 HINT_STROKE_COLOR 的实线。
                if (edge == GesturePolicy.EDGE_LEFT) {
                    cv.drawRect(0, 0, w, h, fillPaint);
                    cv.drawRect(w - edgeW, 0, w, h, arrowPaint);
                    cv.drawRect(0, 0, lineW, h, linePaint);
                } else if (edge == GesturePolicy.EDGE_RIGHT) {
                    cv.drawRect(0, 0, w, h, fillPaint);
                    cv.drawRect(0, 0, edgeW, h, arrowPaint);
                    cv.drawRect(w - lineW, 0, w, h, linePaint);
                } else {
                    cv.drawRect(0, 0, w, h, fillPaint);
                    cv.drawRect(0, 0, w, edgeW, arrowPaint);
                    cv.drawRect(0, h - lineW, w, h, linePaint);
                }
                drawHintArrow(cv, w, h);
                if (fxProgress > 0.01f) drawDragEffect(cv, w, h);
                return;
            }
            // 示意关：只画一条贴外缘的极淡提示线；手势是盲操，存在感越低越好。
            if (edge == GesturePolicy.EDGE_LEFT) {
                cv.drawRect(0, 0, lineW, h, linePaint);
            } else if (edge == GesturePolicy.EDGE_RIGHT) {
                cv.drawRect(w - lineW, 0, w, h, linePaint);
            } else {
                cv.drawRect(0, h - lineW, w, h, linePaint);
            }
            if (fxProgress > 0.01f) drawDragEffect(cv, w, h);
        }

        /** 跟手特效：左右缘绘制贝塞尔弧形气泡 + 箭头，底缘绘制上浮发光药丸横条（零分配）。 */
        private void drawDragEffect(Canvas cv, int w, int h) {
            float p = fxProgress;
            int bgColor = armed ? 0xE63B74E6 : 0xB818202E;
            if (edge == GesturePolicy.EDGE_BOTTOM && holdRecents) {
                bgColor = 0xF02F80ED;
            }
            fxFillPaint.setColor(bgColor);
            if (edge == GesturePolicy.EDGE_LEFT || edge == GesturePolicy.EDGE_RIGHT) {
                float cy = Math.max(h * 0.2f, Math.min(h * 0.8f, curY));
                float maxDepth = w * (armed ? 0.94f : 0.78f);
                float depth = Math.max(6f, maxDepth * p);
                float halfH = Math.min(h * 0.42f, (56f + 24f * p) * density);
                fxPath.reset();
                if (edge == GesturePolicy.EDGE_LEFT) {
                    fxPath.moveTo(0f, cy - halfH);
                    fxPath.cubicTo(0f, cy - halfH * 0.55f, depth, cy - halfH * 0.36f, depth, cy);
                    fxPath.cubicTo(depth, cy + halfH * 0.36f, 0f, cy + halfH * 0.55f, 0f, cy + halfH);
                    fxPath.close();
                    cv.drawPath(fxPath, fxFillPaint);
                    // 左缘为「返回桌面」：气泡内画简洁房子轮廓
                    float ax = depth * 0.44f;
                    float sz = Math.max(4f, (armed ? 7.5f : 6f) * density * p);
                    fxStrokePaint.setColor(armed ? 0xFFFFFFFF : 0xCCFFFFFF);
                    fxPath.reset();
                    fxPath.moveTo(ax - sz, cy - sz * 0.05f);
                    fxPath.lineTo(ax, cy - sz * 0.95f);
                    fxPath.lineTo(ax + sz, cy - sz * 0.05f);
                    fxPath.moveTo(ax - sz * 0.68f, cy + sz * 0.05f);
                    fxPath.lineTo(ax - sz * 0.68f, cy + sz * 0.85f);
                    fxPath.lineTo(ax + sz * 0.68f, cy + sz * 0.85f);
                    fxPath.lineTo(ax + sz * 0.68f, cy + sz * 0.05f);
                    cv.drawPath(fxPath, fxStrokePaint);
                } else {
                    fxPath.moveTo(w, cy - halfH);
                    fxPath.cubicTo(w, cy - halfH * 0.55f, w - depth, cy - halfH * 0.36f, w - depth, cy);
                    fxPath.cubicTo(w - depth, cy + halfH * 0.36f, w, cy + halfH * 0.55f, w, cy + halfH);
                    fxPath.close();
                    cv.drawPath(fxPath, fxFillPaint);
                    float ax = w - depth * 0.46f;
                    float sz = Math.max(4f, (armed ? 7.5f : 6f) * density * p);
                    fxStrokePaint.setColor(armed ? 0xFFFFFFFF : 0xCCFFFFFF);
                    fxPath.reset();
                    fxPath.moveTo(ax - sz * 0.55f, cy - sz);
                    fxPath.lineTo(ax + sz * 0.55f, cy);
                    fxPath.lineTo(ax - sz * 0.55f, cy + sz);
                    cv.drawPath(fxPath, fxStrokePaint);
                }
            } else {
                float pillW = (holdRecents ? 148f : (armed ? 116f : 86f + 24f * p)) * density;
                pillW = Math.min(w - 16f * density, pillW);
                float pillH = (holdRecents ? 10f : (armed ? 8f : 6f)) * density;
                float rise = (h - pillH - 10f * density) * p * 0.72f;
                float bottom = h - 8f * density - rise;
                float left = (w - pillW) * 0.5f;
                fxRect.set(left, bottom - pillH, left + pillW, bottom);
                cv.drawRoundRect(fxRect, pillH * 0.5f, pillH * 0.5f, fxFillPaint);
                // 停顿切换最近任务时加一条外环高亮提示
                if (holdRecents) {
                    fxStrokePaint.setColor(0x99FFFFFF);
                    fxRect.inset(-3f * density, -3f * density);
                    cv.drawRoundRect(fxRect, (pillH + 6f * density) * 0.5f, (pillH + 6f * density) * 0.5f, fxStrokePaint);
                }
            }
        }

        private void startRetract() {
            if (retractAnim != null) retractAnim.cancel();
            final float start = fxProgress;
            if (start <= 0.01f) {
                fxProgress = 0f;
                armed = false;
                holdRecents = false;
                invalidate();
                return;
            }
            if (retractAnim == null) {
                retractAnim = android.animation.ValueAnimator.ofFloat(1f, 0f);
                retractAnim.setDuration(160L);
                retractAnim.setInterpolator(new android.view.animation.DecelerateInterpolator());
                retractAnim.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
                    @Override public void onAnimationUpdate(android.animation.ValueAnimator animation) {
                        fxProgress = ((Float) animation.getAnimatedValue()).floatValue();
                        invalidate();
                    }
                });
                retractAnim.addListener(new android.animation.AnimatorListenerAdapter() {
                    @Override public void onAnimationEnd(android.animation.Animator animation) {
                        fxProgress = 0f;
                        armed = false;
                        holdRecents = false;
                        invalidate();
                    }
                });
            }
            retractAnim.setFloatValues(start, 0f);
            retractAnim.start();
        }

        /** 在感应区中央画一个指向"内侧"的箭头：左缘→、右缘←、底缘↑。 */
        private void drawHintArrow(Canvas cv, int w, int h) {
            float cx, cy, len, head;
            arrow.reset();
            if (edge == GesturePolicy.EDGE_LEFT) {
                cx = w * 0.42f; cy = h / 2f;
                len = w * GesturePolicy.HINT_ARROW_RATIO;
                head = len * 0.42f;
                arrow.moveTo(cx - len / 2f, cy);
                arrow.lineTo(cx + len / 2f, cy);       // 横线朝右（内）
                arrow.moveTo(cx + len / 2f - head, cy - head);
                arrow.lineTo(cx + len / 2f, cy);
                arrow.lineTo(cx + len / 2f - head, cy + head);
            } else if (edge == GesturePolicy.EDGE_RIGHT) {
                cx = w * 0.58f; cy = h / 2f;
                len = w * GesturePolicy.HINT_ARROW_RATIO;
                head = len * 0.42f;
                arrow.moveTo(cx + len / 2f, cy);
                arrow.lineTo(cx - len / 2f, cy);       // 横线朝左（内）
                arrow.moveTo(cx - len / 2f + head, cy - head);
                arrow.lineTo(cx - len / 2f, cy);
                arrow.lineTo(cx - len / 2f + head, cy + head);
            } else {
                cx = w / 2f; cy = h * 0.58f;
                len = h * GesturePolicy.HINT_ARROW_RATIO;
                head = len * 0.42f;
                arrow.moveTo(cx, cy + len / 2f);
                arrow.lineTo(cx, cy - len / 2f);       // 竖线朝上（内）
                arrow.moveTo(cx - head, cy - len / 2f + head);
                arrow.lineTo(cx, cy - len / 2f);
                arrow.lineTo(cx + head, cy - len / 2f + head);
            }
            cv.drawPath(arrow, arrowPaint);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            float minPx = Prefs.fullGestureSensitivityPx(ctx);
            int bottomMode = Prefs.fullGestureBottomMode(ctx);
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (retractAnim != null) retractAnim.cancel();
                    removeCallbacks(holdCheck);
                    active = true;
                    armed = false;
                    holdRecents = false;
                    downX = e.getRawX();
                    downY = e.getRawY();
                    curY = e.getY();
                    fxProgress = 0.08f;
                    lastMoveT = e.getEventTime();
                    invalidate();
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    if (!active) return true;
                    float dx = e.getRawX() - downX;
                    float dy = e.getRawY() - downY;
                    curY = e.getY();
                    lastMoveT = e.getEventTime();
                    float p = GesturePolicy.dragProgress(edge, dx, dy, minPx);
                    boolean nowArmed = p >= 1f;
                    if (nowArmed && !armed) {
                        performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                        if (edge == GesturePolicy.EDGE_BOTTOM
                                && bottomMode == GesturePolicy.BOTTOM_MODE_HYBRID) {
                            removeCallbacks(holdCheck);
                            postDelayed(holdCheck, GesturePolicy.HOLD_MS);
                        }
                    } else if (!nowArmed && armed) {
                        removeCallbacks(holdCheck);
                        holdRecents = false;
                    }
                    armed = nowArmed;
                    fxProgress = Math.max(0.08f, p);
                    invalidate();
                    return true;
                }
                case MotionEvent.ACTION_UP: {
                    if (!active) return true;
                    active = false;
                    removeCallbacks(holdCheck);
                    long held = Math.max(0L, e.getEventTime() - lastMoveT);
                    if (holdRecents) held = Math.max(held, GesturePolicy.HOLD_MS);
                    DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
                    int act = GesturePolicy.classify(edge,
                            e.getRawX() - downX, e.getRawY() - downY,
                            Math.min(dm.widthPixels, dm.heightPixels), held,
                            bottomMode, minPx);
                    if (act != GesturePolicy.ACT_NONE) {
                        performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                    }
                    fire(act);
                    startRetract();
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    active = false;
                    removeCallbacks(holdCheck);
                    startRetract();
                    return true;
                default:
                    return super.onTouchEvent(e);
            }
        }

        private void fire(int act) {
            if (act == GesturePolicy.ACT_BACK) {
                if (!GlobalActions.back()) {
                    Toast.makeText(ctx, "返回没成功，请检查无障碍服务是否开启", Toast.LENGTH_LONG).show();
                }
            } else if (act == GesturePolicy.ACT_HOME) {
                GlobalActions.home(ctx);
            } else if (act == GesturePolicy.ACT_RECENTS) {
                if (!GlobalActions.recents()) {
                    Toast.makeText(ctx, "最近任务没成功，请检查无障碍服务是否开启", Toast.LENGTH_LONG).show();
                }
            }
        }
    }
}
