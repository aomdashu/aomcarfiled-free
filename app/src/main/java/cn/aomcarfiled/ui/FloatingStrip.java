package cn.aomcarfiled.ui;

import android.content.ComponentCallbacks;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Toast;

import cn.aomcarfiled.compat.GlobalActions;
import cn.aomcarfiled.compat.Overlay;
import cn.aomcarfiled.data.Prefs;

/**
 * 悬浮导航条 —— 降级分支里"多任务"的替代品，也是老车机唯一能回桌面的手段。
 *
 * 2026-11-12 用户反馈「实车无法贴边」：纵条的贴边定位依赖窗口 x 取屏幕右缘，
 * 定制 ROM 的 overlay 层对 x 限制了范围，条子悬在半空既不贴边也不好看。改为
 * **横向导航条**（三键横排、46dp 高），默认落在屏幕底部居中（y 占比 0.92），
 * 可整条拖动，松手按中心点比例记忆位置——不再依赖任何"贴边"几何。
 *
 * m515：用户「三键导航可以自由移动，不是强制吸边」——竖向也放开 x 轴，
 * 横竖都按拖动后的真实窗口位置记忆，不再用 Gravity.RIGHT/写死 x 吸到右缘。
 *
 * 为什么在自家桌面上不显示：桌面上没有"返回"可去，摆一根条只会压住卡片。
 * 所以生命周期是反的 —— 桌面 onResume 隐藏、onPause 显示。上一版把它写成
 * onPause 隐藏，结果用户一旦进入别的应用就再也回不来，这是踩过的坑。
 *
 * 静置 3.5 秒图标变暗到 55%，触摸即恢复。
 *
 * 这里不做"整条变半透明"，只降图标的 alpha。原因是在浅色应用上量出来的：
 * 药丸背景半透明时，底下的专辑封面会透上来 —— 同一根条左半深右半浅，
 * 看起来像"没擦干净的色斑"。而且越是浅底应用（车机音乐/地图基本都是白底）
 * 越明显。把药丸做成不透明、只让图标退到背景里，视觉上就统一了：
 * 条子始终是同一块深色，只是"睡着"的时候笔画不那么跳。
 */
public final class FloatingStrip {

    private static final int BTN_DP = 46;
    private static final int PAD_DP = 5;
    /** m744：右侧保留手势规避区（dp），防止点靠右导航条时误触系统侧滑手势。 */
    private static final int RIGHT_GESTURE_GAP_DP = 24;
    private static final long FADE_DELAY_MS = 3500L;
    /** 静置时图标的透明度。再低在日光下的车机屏就看不见了。 */
    private static final float IDLE_ICON_ALPHA = 0.55f;
    /** 桌面 onPause 后延迟这么久才出现，给"切换到自家另一个 Activity"留出取消窗口。 */
    private static final long SHOW_DELAY_MS = 260L;

    /** 图标常态色。 */
    private static final int ICON = 0xFFEDF1F7;
    /** 返回通道不可用时的警示色（琥珀）。 */
    private static final int WARN = 0xFFFFB020;

    private static FloatingStrip instance;

    private final Context ctx;
    private final WindowManager wm;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private StripView strip;
    private WindowManager.LayoutParams lp;
    private boolean attached;

    private float xPos = 0.5f;             // 条中心横向位置，占屏宽比例（仅横向用）
    private float yPos = 0.92f;            // 条中心纵向位置，占屏高比例（横向默认近底、竖向默认居中）
    /** m509：方向。竖向三键竖排。m515 起横竖向都允许 x/y 自由拖动，不再贴右锁定。 */
    private boolean vertical;

    private final Runnable fade = new Runnable() {
        @Override
        public void run() {
            if (strip != null) strip.setIdle(true);
        }
    };

    private final Runnable attachTask = new Runnable() {
        @Override
        public void run() {
            attach();
        }
    };

    private final ComponentCallbacks resizeWatch = new ComponentCallbacks() {
        @Override
        public void onConfigurationChanged(Configuration newConfig) {
            // 车机偶尔会切分辨率/旋转。overlay 的 x 是绝对像素，不重算就会跑到屏幕外。
            if (!attached || lp == null) return;
            applyPosition();
            safeUpdate();
        }

        @Override
        public void onLowMemory() {
        }
    };

    private FloatingStrip(Context c) {
        this.ctx = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        this.wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
        float[] pos = Prefs.stripPos(ctx);
        this.xPos = pos[0];
        this.yPos = pos[1];
        this.vertical = Prefs.stripVertical(ctx);
        if (vertical) {
            // 竖向有自己的位置记忆（strip_vx/strip_vy）：横条默认 y=0.92，竖条沿用会顶到
            // 车机导航条，所以竖向默认居中 0.5；x 默认 0.97 仍落在右侧，但可拖到任意位置。
            float[] vp = Prefs.stripVerticalPos(ctx);
            this.xPos = vp[0];
            this.yPos = vp[1];
        }
    }

    public static FloatingStrip get(Context c) {
        if (instance == null) instance = new FloatingStrip(c);
        return instance;
    }

    // ------------------------------------------------------------ 生命周期

    /** 离开自家桌面时调用。延迟出现，避免"桌面→自家抽屉"时闪一下。 */
    public void show() {
        if (!enabled()) return;
        handler.removeCallbacks(attachTask);
        handler.postDelayed(attachTask, SHOW_DELAY_MS);
    }

    /** 自家界面可见时调用。会取消尚未执行的 show()。 */
    public void hide() {
        handler.removeCallbacks(attachTask);
        detach();
    }

    /** 设置页改开关/方向后调用。方向变了要重建窗口：尺寸和 gravity 都不同。 */
    public void refresh() {
        boolean newVertical = Prefs.stripVertical(ctx);
        if (newVertical != vertical) {
            vertical = newVertical;
            // 重新读对应方向的位置记忆，不然横条 y=0.92 会套到竖条上顶到导航条。
            if (vertical) {
                float[] vp = Prefs.stripVerticalPos(ctx);
                xPos = vp[0];
                yPos = vp[1];
            } else {
                float[] pos = Prefs.stripPos(ctx);
                xPos = pos[0];
                yPos = pos[1];
            }
            if (attached) {
                detach();
                strip = null;   // 尺寸结构性变化，重建 StripView 最稳
            }
        }
        if (!enabled()) {
            hide();
        }
        // 需要显示的场景由 Activity 的 onPause 触发，这里不主动 attach
    }

    private boolean enabled() {
        return Prefs.stripEnabled(ctx) && Overlay.canDraw(ctx) && wm != null;
    }

    private void attach() {
        if (!enabled()) return;
        if (strip == null) strip = new StripView(ctx);
        /*
         * 进别的应用那一刻就按"能不能真按返回"着色，而不是等用户点了才报错。
         * 三态里的 ENABLED_NOT_CONNECTED 也是不可用，这里用 ready() 而不是 isEnabledInSettings。
         *
         * 这一行要放在 attached 判断之前：条子一旦挂上就跨应用常驻，不会重复 attach，
         * 而用户很可能在别的应用里才去开无障碍。放在后面的话颜色永远停在第一次的值。
         */
        strip.setWarnBack(true);
        strip.clearPressed();
        if (attached) {
            strip.invalidate();
            return;
        }
        lp = layoutParams();
        try {
            wm.addView(strip, lp);
            attached = true;
            ctx.registerComponentCallbacks(resizeWatch);
            scheduleFade();
        } catch (Throwable t) {
            attached = false;
            strip = null;
        }
    }

    private void detach() {
        handler.removeCallbacks(fade);
        if (!attached) return;
        try {
            ctx.unregisterComponentCallbacks(resizeWatch);
        } catch (Throwable ignore) {
        }
        try {
            wm.removeView(strip);
        } catch (Throwable ignore) {
        }
        attached = false;
    }

    // ------------------------------------------------------------ 窗口

    private int dp(float v) {
        return Ui.dp(ctx, v);   // 走 Ui 的密度地板，别自算（真机 160dpi 上窗口会缩水）
    }

    private WindowManager.LayoutParams layoutParams() {
        int type = Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                dp(vertical ? BTN_DP : BTN_DP * 3 + PAD_DP * 2),
                dp(vertical ? BTN_DP * 3 + PAD_DP * 2 : BTN_DP),
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        // m515：横竖都用 Gravity.LEFT + 绝对 x（与横向导航条已验证的路径一致）。
        // 竖条若用 Gravity.RIGHT 会把 x 锁死在右缘，无法自由拖动。
        p.gravity = Gravity.TOP | Gravity.LEFT;
        int[] xy = position();
        p.x = xy[0];
        p.y = xy[1];
        return p;
    }

    private DisplayMetrics screenMetrics() {
        DisplayMetrics dm = new DisplayMetrics();
        try {
            if (wm != null && wm.getDefaultDisplay() != null) {
                wm.getDefaultDisplay().getRealMetrics(dm);
                if (dm.widthPixels > 0 && dm.heightPixels > 0) return dm;
            }
        } catch (Throwable ignore) {
        }
        return ctx.getResources().getDisplayMetrics();
    }

    private int[] position() {
        DisplayMetrics dm = screenMetrics();
        int w = dp(vertical ? BTN_DP : BTN_DP * 3 + PAD_DP * 2);
        int h = dp(vertical ? BTN_DP * 3 + PAD_DP * 2 : BTN_DP);
        int maxX = Math.max(0, dm.widthPixels - w - dp(RIGHT_GESTURE_GAP_DP));
        int maxY = Math.max(0, dm.heightPixels - h);
        // m743/m744：左/上/下支持 0px 贴齐；右侧保留 24dp 规避系统手势。
        int x = clamp(Math.round(dm.widthPixels * xPos) - w / 2, 0, maxX);
        int y = clamp(Math.round(dm.heightPixels * yPos) - h / 2, 0, maxY);
        return new int[]{x, y};
    }

    private void applyPosition() {
        if (lp == null) return;
        int[] xy = position();
        lp.x = xy[0];
        lp.y = xy[1];
    }

    private void safeUpdate() {
        if (!attached || strip == null || lp == null) return;
        try {
            wm.updateViewLayout(strip, lp);
        } catch (Throwable ignore) {
        }
    }

    private void scheduleFade() {
        handler.removeCallbacks(fade);
        if (strip != null) strip.setIdle(false);
        handler.postDelayed(fade, FADE_DELAY_MS);
    }

    private static int clamp(int v, int min, int max) {
        return v < min ? min : (v > max ? max : v);
    }

    // ------------------------------------------------------------ 视图

    /**
     * 横排三个键（返回 / 主页 / 最近任务）。全部 Canvas 自绘，和桌面的绘制
     * 语言保持一致 —— 混用系统字体图标会在不同 ROM 上缺字形（⌂、▤ 尤其常见）。
     */
    private final class StripView extends View {

        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pressPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint railPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF tmp = new RectF();

        /** 返回通道不可用：图标转琥珀色，点它去设置，而不是弹一句没用的话。 */
        private boolean warnBack;

        private int pressed = -1;

        /**
         * 按下态的兜底复位。
         *
         * 手指按在这条 overlay 上时，一旦有别的窗口抢走输入（系统弹窗、新 Activity、
         * 输入法），我们可能收不到这一次的 ACTION_UP，pressed 就永久停在某一格上 ——
         * 表现是那颗键一直带着亮块，看起来像"卡住了"。不能指望每个手势都有始有终，
         * 所以给按下态加个超时：超过这个时间没收到松手就自己清掉。
         */
        private final Runnable pressTimeout = new Runnable() {
            @Override
            public void run() {
                clearPressed();
            }
        };
        /** 静置：只把图标压暗，药丸本身不透明、不变形。 */
        private boolean idle;

        private float downRawX, downRawY;
        private int startX, startY;
        private boolean dragging;
        private int cellH;
        private int pad;

        StripView(Context c) {
            super(c);
            setClickable(true);
            /*
             * 完全不透明。
             *
             * 之前用 90%、95% 半透明，本意是"别糊成一块黑"，实际在浅色应用上
             * 透出的是底下的专辑封面/图片，同一根条左半深右半浅，像没擦干净的色斑。
             * 浮层要让人相信它是一层 UI，就不能跟着背后内容的明暗变形。
             */
            bgPaint.setColor(0xFF1A1E28);
            pressPaint.setColor(0x22FFFFFF);
            iconPaint.setColor(ICON);
            iconPaint.setStyle(Paint.Style.STROKE);
            iconPaint.setStrokeCap(Paint.Cap.ROUND);
            iconPaint.setStrokeJoin(Paint.Join.ROUND);
        }

        void setIdle(boolean v) {
            if (idle == v) return;
            idle = v;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas cv) {
            pad = dp(PAD_DP);
            cellH = dp(BTN_DP);   // 单键边长（横排为宽、竖排为高）
            float r = Math.min(getWidth(), getHeight()) / 2f;

            // 药丸底。不透明，任何背景上都一样
            tmp.set(0, 0, getWidth(), getHeight());
            cv.drawRoundRect(tmp, r, r, bgPaint);

            float iconAlpha = idle ? IDLE_ICON_ALPHA : 1f;
            float railW = Math.max(dp(1), Math.min(getWidth(), getHeight()) * 0.02f);
            for (int i = 0; i < 3; i++) {
                float cx, cy, cellStart;
                if (vertical) {
                    cellStart = pad + cellH * i;      // 竖排：从顶往下
                    cx = getWidth() / 2f;
                    cy = cellStart + cellH / 2f;
                } else {
                    cellStart = pad + cellH * i;      // 横排：从左往右
                    cx = cellStart + cellH / 2f;
                    cy = getHeight() / 2f;
                }

                if (i == pressed) {
                    if (vertical) {
                        tmp.set(dp(2), cellStart + dp(2), getWidth() - dp(2), cellStart + cellH - dp(2));
                    } else {
                        tmp.set(cellStart + dp(2), dp(2), cellStart + cellH - dp(2), getHeight() - dp(2));
                    }
                    cv.drawRoundRect(tmp, dp(20), dp(20), pressPaint);
                }

                iconPaint.setStrokeWidth(dp(2));
                float s = cellH * 0.40f;
                if (i == 0) {
                    /*
                     * 不可用要看得出来。之前 warnBack 只被赋值、绘制这边从来没读过，
                     * 结果"返回键失效"在界面上和"返回键正常"长得一模一样 ——
                     * 用户点下去才发现被送到设置页，等于把提示藏在了动作里。
                     * 现在返回到不了系统时图标就是琥珀色，进应用的第一眼就能看到。
                     */
                    iconPaint.setColor(dim(warnBack ? WARN : ICON, iconAlpha));
                    drawBack(cv, cx, cy, s);
                } else if (i == 1) {
                    iconPaint.setColor(dim(ICON, iconAlpha));
                    drawHome(cv, cx, cy, s);
                } else {
                    iconPaint.setColor(dim(ICON, iconAlpha));
                    drawRecents(cv, cx, cy, s);
                }
            }

            // 一条极淡的指示线提示可拖动：横条在底缘、竖条在右缘（都是贴边/可拖的那侧）。
            // 必须用独立 Paint：直接改 bgPaint 的颜色会污染下一次绘制的底色。
            railPaint.setColor(0x1AFFFFFF);
            if (vertical) {
                cv.drawRect(getWidth() - railW, getHeight() * 0.3f,
                        getWidth(), getHeight() * 0.7f, railPaint);
            } else {
                cv.drawRect(getWidth() * 0.3f, getHeight() - railW,
                        getWidth() * 0.7f, getHeight(), railPaint);
            }
        }

        /** 只改 alpha 通道，色相不动 —— 静置时白色还是白，只是退到背景里。 */
        private int dim(int color, float f) {
            if (f >= 1f) return color;
            int a = Math.round(Color.alpha(color) * f);
            return (a << 24) | (color & 0x00FFFFFF);
        }

        private void drawBack(Canvas cv, float cx, float cy, float s) {
            path.reset();
            path.moveTo(cx + s * 0.30f, cy - s * 0.36f);
            path.lineTo(cx - s * 0.16f, cy);
            path.lineTo(cx + s * 0.30f, cy + s * 0.36f);
            path.moveTo(cx - s * 0.16f, cy);
            path.lineTo(cx + s * 0.44f, cy);
            cv.drawPath(path, iconPaint);
        }

        private void drawHome(Canvas cv, float cx, float cy, float s) {
            path.reset();
            path.moveTo(cx - s * 0.42f, cy - s * 0.02f);
            path.lineTo(cx, cy - s * 0.40f);
            path.lineTo(cx + s * 0.42f, cy - s * 0.02f);
            path.moveTo(cx - s * 0.30f, cy - s * 0.06f);
            path.lineTo(cx - s * 0.30f, cy + s * 0.40f);
            path.lineTo(cx + s * 0.30f, cy + s * 0.40f);
            path.lineTo(cx + s * 0.30f, cy - s * 0.06f);
            cv.drawPath(path, iconPaint);
        }

        /** 两张叠起来的卡，比"三条横线"更能表达"最近用过的窗口"。 */
        private void drawRecents(Canvas cv, float cx, float cy, float s) {
            iconPaint.setStrokeWidth(dp(1.6f));
            tmp.set(cx - s * 0.16f, cy - s * 0.42f, cx + s * 0.44f, cy + s * 0.14f);
            cv.drawRoundRect(tmp, dp(3), dp(3), iconPaint);
            iconPaint.setStyle(Paint.Style.FILL);
            tmp.set(cx - s * 0.44f, cy - s * 0.14f, cx + s * 0.16f, cy + s * 0.42f);
            cv.drawRoundRect(tmp, dp(3), dp(3), iconPaint);
            iconPaint.setStyle(Paint.Style.STROKE);
            iconPaint.setStrokeWidth(dp(2));
        }

        private int hitTest(float px) {
            if (cellH <= 0) return -1;
            int i = (int) ((px - pad) / cellH);
            return (i >= 0 && i < 3) ? i : -1;
        }

        /** 触摸命中：横排量 x、竖排量 y（其余逻辑共用）。 */
        private int hit(MotionEvent e) {
            return hitTest(vertical ? e.getY() : e.getX());
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    pressed = hit(e);
                    downRawX = e.getRawX();
                    downRawY = e.getRawY();
                    if (lp != null) {
                        startX = lp.x;
                        startY = lp.y;
                    }
                    dragging = false;
                    scheduleFade();
                    removeCallbacks(pressTimeout);
                    postDelayed(pressTimeout, 2600);
                    invalidate();
                    return true;

                case MotionEvent.ACTION_MOVE: {
                    float dx = e.getRawX() - downRawX;
                    float dy = e.getRawY() - downRawY;
                    if (!dragging && (Math.abs(dx) > dp(6) || Math.abs(dy) > dp(6))) {
                        dragging = true;
                        pressed = -1;
                        invalidate();
                    }
                    if (dragging && lp != null) {
                        // m515：横竖都允许整条拖动，不再对竖向锁死 x。
                        lp.x = startX + (int) dx;
                        lp.y = startY + (int) dy;
                        safeUpdate();
                    }
                    return true;
                }

                case MotionEvent.ACTION_UP: {
                    int i = hit(e);
                    int hit = pressed;
                    pressed = -1;
                    removeCallbacks(pressTimeout);
                    invalidate();
                    if (dragging) {
                        snap();
                    } else if (i >= 0 && i == hit) {
                        fire(i);
                    }
                    scheduleFade();
                    return true;
                }

                case MotionEvent.ACTION_CANCEL:
                    pressed = -1;
                    removeCallbacks(pressTimeout);
                    invalidate();
                    if (dragging) snap();
                    return true;

                default:
                    return super.onTouchEvent(e);
            }
        }

        /**
         * 松手后先把窗口夹回屏内（m743/m744：左/上/下支持 0px 贴齐，右侧留 24dp 规避手势；
         * 拖进边界 12dp 内轻吸贴边，离开边界则保留自由停放位置），再按真实中心记录比例。
         */
        private void snap() {
            if (lp == null) return;
            DisplayMetrics dm = screenMetrics();
            int w = dp(vertical ? BTN_DP : BTN_DP * 3 + PAD_DP * 2);
            int h = dp(vertical ? BTN_DP * 3 + PAD_DP * 2 : BTN_DP);
            int maxX = Math.max(0, dm.widthPixels - w - dp(RIGHT_GESTURE_GAP_DP));
            int maxY = Math.max(0, dm.heightPixels - h);
            int snapEdge = dp(12);
            int x = clamp(lp.x, 0, maxX);
            int y = clamp(lp.y, 0, maxY);
            if (x <= snapEdge) x = 0;
            else if (maxX - x <= snapEdge) x = maxX;
            if (y <= snapEdge) y = 0;
            else if (maxY - y <= snapEdge) y = maxY;
            lp.x = x;
            lp.y = y;
            xPos = (lp.x + w / 2f) / (float) dm.widthPixels;
            yPos = (lp.y + h / 2f) / (float) dm.heightPixels;
            if (vertical) {
                // 竖向位置独立记忆，不污染横向键。
                Prefs.setStripVerticalPos(ctx, xPos, yPos);
            } else {
                Prefs.setStripPos(ctx, xPos, yPos);
            }
            applyPosition();
            safeUpdate();
        }

        void setWarnBack(boolean v) {
            if (warnBack == v) return;
            warnBack = v;
            invalidate();
        }

        /**
         * 清掉按下态。
         *
         * 按返回键会直接起一个新的 Activity，这条 overlay 往往收不到这一次的
         * ACTION_UP —— 于是 pressed 停在 0，等下次挂上来时那颗键一直带着高亮，
         * 看起来像"卡住了"。每次重新出现前清一遍最省事。
         */
        void clearPressed() {
            removeCallbacks(pressTimeout);
            if (pressed != -1) {
                pressed = -1;
                invalidate();
            }
        }

        private void fire(int i) {
            switch (i) {
                case 0:
                    // m254：返回键的语义就是"模拟系统返回"，不再因为无障碍未连上就跳
                    // 桌面设置页——用户点返回是想退回上一屏，不是想去改设置。
                    // warnBack 只保留"图标转琥珀"的视觉预警（进应用第一眼就知道返回可能失效），
                    // 不改变点击行为：无论预警与否都照常尝试返回。
                    if (!GlobalActions.back()) {
                        Toast.makeText(ctx, "返回没成功，请检查无障碍服务是否开启",
                                Toast.LENGTH_LONG).show();
                    }
                    break;
                case 1:
                    GlobalActions.home(ctx);
                    break;
                default:
                    // m254：第三键从「系统最近任务」改为「打开后台应用管理」——
                    // 车机 ROM 普遍裁掉了 GLOBAL_ACTION_RECENTS，点了只弹"没有最近任务"，
                    // 是根废键。换成自绘浮层列出正在运行的用户应用，点一项即可关闭。
                    cn.aomcarfiled.ui.BackgroundAppsPanel.show(ctx);
                    break;
            }
        }
    }

}
