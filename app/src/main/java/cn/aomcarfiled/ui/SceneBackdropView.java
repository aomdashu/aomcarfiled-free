package cn.aomcarfiled.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.view.Choreographer;
import android.view.View;
import android.widget.FrameLayout;

/**
 * 动画壁纸的独立承载层：只管画场景、只管自己的帧节奏。
 *
 * <h4>为什么必须是独立 View（m580 教训）</h4>
 *
 * 第一版把场景画进 {@code GardenView.drawBase}，每帧 invalidate 的是整个 GardenView ——
 * 那一页还要画时间、歌词、天气、底栏。实测负一屏 10 秒只画了 19 帧（≈2fps），
 * 而单帧耗时只有 5ms：不是画得慢，是**帧循环根本没跑起来**（见下），
 * 场景只能搭着别的 invalidate 顺带重画，看起来就是幻灯片。
 *
 * <h4>帧循环为什么这么写</h4>
 *
 * 关键两条：
 * <ol>
 *   <li><b>先排下一帧、再让本帧失效</b>——顺序反过来，一旦 invalidate 被系统合并/跳过，
 *       链就断了，且没有第二次机会（这正是旧版把 {@code return} 放在 postDelayed 之前
 *       造成「越来越卡」的原因：页面刚创建时窗口还不可见，第一次 run 直接 return，
 *       整条链死掉）。</li>
 *   <li><b>状态变化时永远重新武装</b>——不看「是不是已经从开变成开」，只保证
 *       「可见 + 需要」时链一定在跑。</li>
 * </ol>
 *
 * <h4>帧率（m616 按真车反馈下调）</h4>
 * 用户实测真车"动画壁纸比视频还卡"，比视频明显。根因不在画法，在**路径**：
 * 视频壁纸是 MediaPlayer → SurfaceView overlay，由 SurfaceFlinger 直接叠加，几乎零成本；
 * 而这条链是每帧把整张桌面窗口重绘一遍 —— 1280×720 RGBA 就是 3.69MB/帧，
 * 30fps 等于 **110.6MB/s 的写入**（另加静态层 27.6MB/s 读），2G 车机的 GPU 填充率撑不住。
 *
 * <p>所以从 30fps 降到 12fps：雨/列车都是慢动画（雨滴每帧位移 2~4px、列车 30s 走完全程），
 * 12fps 肉眼几乎无差，带宽直接落到 **44MB/s**。8fps 会更省，但列车横移能看出顿；12fps 是分界。
 *
 * <p>没做"局部重绘"：雨滴的横向范围是 {@code -0.3w ~ 1.0w}、纵向铺满全高，
 * 脏区等于整屏，{@code invalidate(rect)} 省不下东西。
 *
 * <h4>m654：静态/动态分层</h4>
 *
 * 原来这一层自己每帧把地形位图（整屏放大）+ 雨 + 列车 + 两次全屏 drawColor（罩子/压暗）
 * 全部重画一遍。现在拆成三个子层：
 * <ul>
 *   <li>{@link #terrainLayer}：地形位图，只在尺寸/昼夜变化时重画；</li>
 *   <li>{@link #dynamicLayer}：雨 + 列车，透明底，只有它按 12fps 每帧 invalidate；</li>
 *   <li>{@link #shadeLayer}：罩子 + 压暗，只在 setShade / 昼夜变化时重画。</li>
 * </ul>
 * 每帧只剩「雨丝 + 列车」，整屏地形贴图和两次全屏色块不再进入帧循环。
 * 全进程仍只保留一份 {@link NightSceneWallpaper}（尺寸/位图都只有一份）。
 */
public final class SceneBackdropView extends FrameLayout {

    /**
     * m657：目标 30fps（vsync 跳帧）。m616 的 12fps 是为「整窗重画」定的；
     * m654 拆层 + 本批雨改预烘瓦片后，每帧只剩 3 次雨纹 drawRect + 火车贴图，
     * 12fps 反而让慢速火车每帧跳 5~6px。改由 Choreographer 按 vsync 回调、
     * 每 33.3ms 最多画一帧：60Hz 屏隔一帧、30Hz 屏每帧，帧间隔不再受
     * Handler.postDelayed 的主线程排队抖动影响。
     */
    private static final long FRAME_INTERVAL_NS = 1_000_000_000L / 30L;

    private NightSceneWallpaper scene;
    private final Rect bounds = new Rect();
    private boolean running;
    private boolean sharedByHost;
    private float overlay, dim;
    private int paletteKey = Integer.MIN_VALUE;
    private Choreographer choreographer;
    private boolean frameScheduled;
    private long lastFrameNanos;
    /** m671：本 view 是否已持有共享时钟计数（start/stop 严格配对，避免重复加减速）。 */
    private boolean clockHeld;

    /** 静态地形层（m654）。 */
    private final View terrainLayer;
    /** 动态层（m654）：只画雨与列车，透明底，每帧 invalidate 的是它。 */
    private final View dynamicLayer;
    /** 罩子/压暗层（m654）：只在 setShade 或昼夜变化时重画。 */
    private final View shadeLayer;

    private final Choreographer.FrameCallback frameCallback = new Choreographer.FrameCallback() {
        @Override public void doFrame(long frameTimeNanos) {
            if (!running) { frameScheduled = false; return; }
            frameScheduled = false;
            // 目标帧率节流：距上一帧不足 1/30s 就跳过这个 vsync，下一 vsync 再试。
            // 用时间戳而不是固定计数，30Hz/60Hz 屏都能落在同一目标帧率上。
            if (lastFrameNanos != 0L
                    && frameTimeNanos - lastFrameNanos < FRAME_INTERVAL_NS - 2_000_000L) {
                scheduleFrame();
                return;
            }
            lastFrameNanos = frameTimeNanos;
            scheduleFrame();   // 先续下一帧，再让本帧失效；即使本帧被合并也不会断链
            syncPalette();
            dynamicLayer.invalidate();
        }
    };

    private void scheduleFrame() {
        if (!running || frameScheduled) return;
        if (choreographer == null) choreographer = Choreographer.getInstance();
        frameScheduled = true;
        choreographer.postFrameCallback(frameCallback);
    }

    public SceneBackdropView(Context c) {
        super(c);
        scene = new NightSceneWallpaper(c);
        terrainLayer = new View(c) {
            @Override protected void onDraw(Canvas canvas) {
                if (scene == null) return;
                bounds.set(0, 0, getWidth(), getHeight());
                scene.drawTerrain(canvas, bounds);
            }
        };
        terrainLayer.setWillNotDraw(false);
        dynamicLayer = new View(c) {
            @Override protected void onDraw(Canvas canvas) {
                if (scene == null) return;
                bounds.set(0, 0, getWidth(), getHeight());
                scene.drawDynamic(canvas, bounds);
            }
        };
        dynamicLayer.setWillNotDraw(false);
        shadeLayer = new View(c) {
            @Override protected void onDraw(Canvas canvas) {
                if (overlay > 0f) {
                    int mask = cn.aomcarfiled.data.NightMode.isNight(getContext())
                            ? 0xFF000000 : 0xFFFFFFFF;
                    canvas.drawColor(cn.aomcarfiled.ui.Ui.alpha(mask, overlay));
                }
                if (dim > 0f) canvas.drawColor(Math.round(255f * dim * 0.5f) << 24);
            }
        };
        shadeLayer.setWillNotDraw(false);
        addView(terrainLayer, new LayoutParams(-1, -1));
        addView(dynamicLayer, new LayoutParams(-1, -1));
        addView(shadeLayer, new LayoutParams(-1, -1));
    }

    /**
     * m591：换成宿主已有的场景实例。
     *
     * 桌面那层壁纸本来由 {@code WallpaperController.Background} 画在一次窗口背景里，
     * 帧率只能跟着窗口背景走（实测 1 帧/秒、最长 45 秒不重画）。要让桌面也有 30fps，
     * 就得像负一屏一样单独开一层 View；但**不能**再 new 一份
     * {@link NightSceneWallpaper}——半分辨率静态层 0.88MB 是 2G 车机上不该翻倍的东西。
     * 所以这里让桌面把控制器里那份场景交过来，全进程仍只有一份地形位图。
     *
     * <p>m654：负一屏也改成共享这一份，不再每次进入都新建 + 主线程重烘。
     */
    public void setScene(NightSceneWallpaper shared) {
        if (shared == null || shared == scene) return;
        if (!sharedByHost && scene != null) scene.release();      // 自己烘的那份没人用了，放掉
        scene = shared;
        sharedByHost = true;
        paletteKey = Integer.MIN_VALUE;
        invalidateAllLayers();
    }

    /** 宿主设一层「承托文字的罩子 + 夜间压暗」，语义与 WallpaperController 那段一致。 */
    public void setShade(float overlayAlpha, float dimAlpha) {
        float o = Math.max(0f, Math.min(1f, overlayAlpha));
        float d = Math.max(0f, Math.min(1f, dimAlpha));
        if (o == overlay && d == dim) return;
        this.overlay = o;
        this.dim = d;
        shadeLayer.invalidate();
    }

    /**
     * m660：切页过渡用——只停 30fps 帧循环，保持当前可见、保留最后一帧画面。
     *
     * 原来切页调 setActive(false) 会顺带 setVisibility(GONE)：半透明组件卡片失去
     * 背后的壁纸，直接叠在纯色窗口背景上，看起来像「半透明卡片变成实心组件」。
     * 过渡期间壁纸应静止垫在卡片后面，等回场/落定后再恢复帧循环。
     */
    public void pauseFrames() {
        /*
         * m679：过渡期只停帧循环、不动时钟持有（用户「负一屏快速返回主页，火车
         * 倒退一大步」）。实测 m668/m671 的冻结时钟在手势切页时 holders 从 1 掉到
         * 0（Android 生命周期先 pause 旧页、再 resume 新页，过渡期无重叠持有），
         * 时钟被冻结 82~245ms，火车原地停顿再走，观感就是"倒退/顿一下"。
         * 过渡只有 240ms，让火车继续走毫无违和，所以这里只停帧、不 pauseClock。
         * 真正的页面不可见（setActive(false)/onDetached）仍走 stop() 冻结时钟。
         */
        running = false;
        if (choreographer != null) choreographer.removeFrameCallback(frameCallback);
        frameScheduled = false;
        lastFrameNanos = 0L;
    }

    /** m660：恢复 pauseFrames 停掉的帧循环（不改变可见性；不可见时不启动）。 */
    public void resumeFrames() {
        if (getVisibility() == VISIBLE) start();
    }

    /** 由宿主按当前壁纸模式调用：可见就开，不可见就停（停时状态保留，随时可再开）。 */
    public void setActive(boolean on) {
        int vis = on ? VISIBLE : GONE;
        if (getVisibility() != vis) setVisibility(vis);
        if (on) {
            // m654：已处于运行态时不重复 invalidate（跟手进度回调会高频调用本方法）。
            if (running) return;
            paletteKey = Integer.MIN_VALUE;
            invalidateAllLayers();
            start();
        } else {
            stop();
        }
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (getVisibility() == VISIBLE) start();
    }

    @Override protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE && getVisibility() == VISIBLE) start(); else stop();
    }

    @Override protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE) start(); else stop();
    }

    /** m654：昼夜切换时 Palette.key 变了，静态地形与遮罩各重画一次（动态层照常每帧）。 */
    private void syncPalette() {
        int key = cn.aomcarfiled.data.ScenePalette.pick(getContext()).key;
        if (key == paletteKey) return;
        paletteKey = key;
        terrainLayer.invalidate();
        shadeLayer.invalidate();
    }

    private void invalidateAllLayers() {
        if (terrainLayer != null) terrainLayer.invalidate();
        if (dynamicLayer != null) dynamicLayer.invalidate();
        if (shadeLayer != null) shadeLayer.invalidate();
    }

    private void start() {
        if (running) return;
        running = true;
        // m668/m671：共享场景由多个 view 使用，时钟用持有者计数；本 view 只持一份，
        // 最后一个持有者停才冻结，切页时 start/stop 交错也不会误冻结正在跑的那一页。
        if (scene != null && !clockHeld) { scene.resumeClock(); clockHeld = true; }
        frameScheduled = false;
        lastFrameNanos = 0L;
        scheduleFrame();
    }

    private void stop() {
        if (clockHeld && scene != null) { scene.pauseClock(); clockHeld = false; }
        running = false;
        if (choreographer != null) choreographer.removeFrameCallback(frameCallback);
        frameScheduled = false;
        lastFrameNanos = 0L;
    }

    /** 页面销毁时放掉两张位图（半分辨率静态层 0.88MB + 列车小图）。 */
    public void release() {
        stop();
        if (!sharedByHost && scene != null) scene.release();
        scene = null;
    }
}
