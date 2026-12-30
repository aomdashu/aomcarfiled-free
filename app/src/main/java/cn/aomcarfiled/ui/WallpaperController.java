package cn.aomcarfiled.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;

import cn.aomcarfiled.data.Prefs;
import cn.aomcarfiled.data.WallpaperStore;
import java.io.File;

/** 三页同源，只持有当前图片；仅轮播在前台定时，静态壁纸没有轮询。 */
public final class WallpaperController {
    /** m78：图片/视频渐入统一时长与曲线（缓入缓出，起步不跳、收尾不拖）。 */
    static final int WALL_FADE_MS = 360;

    /**
     * m78：图片位图 LRU（最多 3 张）。decodeScaled 走 RGB565，1280×720 约 1.8MB/张，
     * 三张合计约 5.5MB。轮播/手势切换命中缓存即刻启动渐变，不用等那次后台解码。
     * 只淘汰引用、绝不 recycle —— 同一张可能同时被 bitmap / fading / 窗口背景引用。
     */
    private static final java.util.LinkedHashMap<String, Bitmap> sWallCache =
            new java.util.LinkedHashMap<String, Bitmap>(4, 0.75f, true);
    private static final int WALL_CACHE_MAX = 3;
    private static final java.util.HashSet<String> sWarming = new java.util.HashSet<String>();
    /**
     * m244：壁纸预热的单线程执行器（进程级）。
     *
     * 为什么要单线程：预热是「视频取帧 + FileOutputStream 写盘」和「图片 decodeScaled」，
     * 老车机（2 核 / 2G）同时开两三个线程做这类活，会和当前视频的 TextureView 解码、
     * 以及主线程的绘制抢 CPU 和 IO，表现就是切页掉帧、视频起播慢。串成一条队列后
     * 任意时刻最多只有一路预热在跑，抢不动别的活。
     *
     * 为什么不跟「当前首帧」「当前图片解码」共用：那两件事是用户已经等着的（首帧垫图
     * 上屏、点切换后出图），扔进同一个单线程队列会被预热任务堵在后面，等于把「先黑
     * 后壁纸」或「点一下没反应」放大。所以这里只管可以迟到、迟到也无害的预热。
     *
     * 线程常驻 daemon，进程结束自动消失，不需要显式 shutdown。
     */
    private static final java.util.concurrent.ExecutorService WARM_POOL =
            java.util.concurrent.Executors.newSingleThreadExecutor(new java.util.concurrent.ThreadFactory() {
                @Override
                public Thread newThread(Runnable r) {
                    Thread t = new Thread(r, "wallpaper-warm");
                    t.setDaemon(true);
                    return t;
                }
            });
    /**
     * m244：整张列表预热是否已在队列里/正在跑。
     * warmAllVideoThumbs 由 ensureVideoThumb 每次调用，切换视频时会被连打多次；
     * 没有这道闸就是「每调一次排一个任务」，队列里堆一长串跑同一份工作的副本。
     */
    private static boolean sWarmAllQueued;

    private static Bitmap cachedWall(String name) {        synchronized (sWallCache) {
            Bitmap b = sWallCache.get(name);
            return b != null && !b.isRecycled() ? b : null;
        }
    }
    private static void cacheWall(String name, Bitmap b) {
        synchronized (sWallCache) {
            sWallCache.put(name, b);
            while (sWallCache.size() > WALL_CACHE_MAX) {
                java.util.Iterator<String> it = sWallCache.keySet().iterator();
                if (!it.hasNext()) break;
                it.next();
                it.remove();
            }
        }
    }

    /** m775：删除单张图片壁纸后清理对应内存缓存与兜底槽（不 recycle，交由 GC 安全回收）。 */
    public static void evictImageCache(String name) {
        Bitmap removed;
        synchronized (sWallCache) {
            removed = name == null ? null : sWallCache.remove(name);
        }
        if (removed != null && sFallbackStill == removed) sFallbackStill = null;
        WallpaperController p = sPrimary;
        if (p != null && !p.destroyed && name != null && name.equals(p.loaded)) {
            if (sFallbackStill == p.bitmap) sFallbackStill = null;
            p.loaded = "";
            p.bitmap = null;
            p.background.invalidateSelf();
        }
    }

    /** m775：删除单个视频壁纸后清理对应首帧内存缓存。 */
    public static void evictVideoCache(String videoFileName) {
        if (videoFileName == null || videoFileName.length() == 0
                || videoFileName.equals(sVideoThumbFor)) {
            if (sFallbackStill == sVideoThumb) sFallbackStill = null;
            sVideoThumb = null;
            sVideoThumbFor = "";
        }
    }

    /** m775：清空全部壁纸后释放全部内存壁纸缓存与兜底帧（不 recycle，避免跨页 Drawn 崩溃）。 */
    public static void clearAllCaches() {
        synchronized (sWallCache) {
            sWallCache.clear();
        }
        sVideoThumb = null;
        sVideoThumbFor = "";
        sFallbackStill = null;
        WallpaperController p = sPrimary;
        if (p != null && !p.destroyed) {
            p.loaded = "";
            p.loading = "";
            p.bitmap = null;
            p.background.invalidateSelf();
        }
    }

    /** m233：页面计数/延迟暂停用的主线程 Handler（静态，与具体实例无关）。 */
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private final Activity activity;
    private final android.widget.FrameLayout videoHost;
    private Object video;
    /**
     * m580：程序化动画壁纸（夜景/日景跟随昼夜）。
     *
     * 与 video 互斥：它没有文件、没有解码器、没有 Surface，只是每帧画三张贴图/Path，
     * 所以只在 SCENE 模式里活；退出该模式立刻 release 掉那两张位图（约 0.93MB）。
     */
    /**
     * m654：全进程唯一的场景实例（Home/Garden 共享）。负一屏原来每次 new 自己的一份，
     * 既多占 0.92MB 地形位图，又在进入时于 UI 线程重新烘焙造成切页掉帧。
     */
    private static NightSceneWallpaper sSharedScene;

    /** m654：取共享场景（惰性创建；进程只烘一份地形）。 */
    public static NightSceneWallpaper sharedScene(Context c) {
        if (sSharedScene == null) {
            sSharedScene = new NightSceneWallpaper(c.getApplicationContext());
        }
        return sSharedScene;
    }

    private boolean sceneInView;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Background background = new Background();

    private final float overlay;
    private Bitmap bitmap;
    private boolean active, destroyed;
    private int generation, mode = -1, color;
    /** m38：构造期就确定「本页能不能用静态真实画面垫首帧」，不受 mode 初始态影响。 */
    private static boolean isStillMode(int m) {
        return m == WallpaperStore.VIDEO || m == WallpaperStore.PHOTO
                || m == WallpaperStore.ROTATE;
    }
    private String loaded = "", loading = "";
    private float dim;
    /** m24：视频首帧垫图——TextureView 首帧前透明，垫图消除「先黑后视频」。
     *  静态跨实例共享：桌面/负一屏/应用列表三个 controller 各一份实例，但同一个
     *  视频只解一次码——桌面在播时已就位的垫图，负一屏 onResume 首帧直接命中，
     *  右滑进入零黑帧。换视频时覆盖旧值交给 GC，不主动 recycle（另一实例可能
     *  还在下一帧绘制里引用它）。 */
    private static Bitmap sVideoThumb;
    private static String sVideoThumbFor = "";

    /** m307 诊断：Background.draw 上一次选中的兜底来源串（只在变化时打日志）。 */
    private static String sLastStillSrc = "";

    /**
     * m307 诊断用：只读暴露当前首帧垫图槽。
     *
     * 不复制、不解码、不改状态 —— 诊断日志要靠它回答"回桌面那一刻
     * sVideoThumb 有没有内容、是不是旧视频的"。业务代码不要用它做判断。
     */
    static Bitmap peekVideoThumb() {
        return sVideoThumb;
    }

    /** m307 诊断用：首帧槽当前对应的视频文件名（空 = 未装）。 */
    static String peekVideoThumbFor() {
        return sVideoThumbFor;
    }
    /**
     * m37：进程级「最后一张确认有效的真实壁纸画面」。视频页每次 reattach 都会把
     * TextureView 透明化等首帧，这一窗口只靠垫图顶住；若当帧垫图恰好缺失/被回收，
     * 旧逻辑直接画 wallColor（近黑）= 用户看到的整屏闪黑。这里缓存上一张真实画面
     * 作为兜底，且永不主动 recycle（换文件才清引用，交给 GC）。
     */
    private static Bitmap sFallbackStill;
    /**
     * m78：新视频渐入完成 —— 旧过渡垫图退场，兜底画面切到新视频首帧。
     * 换文件瞬间不清垫图，是为了让 texture（alpha 0→1）期间底下一直是旧画面，
     * 构成真正的交叉溶解；收口放到这里，切页黑帧治理（m37/m38）链路不变。
     */
    static void settleVideoSwitch(boolean fileChanged) {
        // m81：普通切页 reattach 不清「最后一帧」、也不把兜底换成首帧。
        // applyWindowStill 会把 sFallbackStill 装到新 Activity 的窗口背景上，
        // 若这里是视频首帧，新页首帧就显示视频开头 —— 用户反馈的
        // 「每次切换页面，视频壁纸都是重新播放」正是这一帧。换视频文件时
        // 才按 m78 口径把兜底切到新视频首帧，交叉溶解语义不变。
        if (!fileChanged) {
            android.util.Log.i("leghome.WallpaperVideo",
                    "SETTLE skip page-switch (keep current frame)");
            return;
        }
        // video wallpaper removed
        Bitmap t = sVideoThumb;
        if (t != null && !t.isRecycled()) sFallbackStill = t;
        android.util.Log.i("leghome.WallpaperVideo", "SETTLE file-switch (thumb fallback)");
    }

    /**
     * m38：窗口背景垫真实画面。旧实现把窗口背景一律设成 ColorDrawable(0)（透明），
     * 桌面是任务根窗口，DecorView 首帧绘制前透明窗口透出的就是黑 —— 从负一屏
     * 返回时那 1~2 帧「黑一下」。这里在冷启动无缓存时保留主题底色，有真实画面后
     * 直接垫到窗口上；SYSTEM 模式仍必须透明，让系统壁纸露出来。
     *
     * m282 用户「视频壁纸首次加成会出现一段时间的黑背景…能否先用首帧图」。
     *
     * 实测复现：冷启动到视频壁纸模式，第一帧**全屏平均亮度 0.0**（纯黑，
     * 连组件都没画），而静态图片模式同一时刻是 51.4（有画面、只是偏暗）。
     * 差别就在这个方法的返回值——静态模式 sFallbackStill 有图，视频模式
     * 冷启动时它还是 null（只有 onSurfaceTextureUpdated 首次落帧后才赋值，
     * 见 SETTLE 分支），于是窗口背景没设，透出系统默认黑。
     *
     * 修法：视频模式下**首帧图（.vthumb）也可以当窗口垫图**。它本来就是
     * "这个视频长什么样"的代表画面，贴在窗口上让 DecorView 首帧就有内容，
     * 等真实视频帧落地后 sFallbackStill 会自然接管（settleVideoSwitch）。
     *
     * 只在 VIDEO 模式走这条兜底：静态/轮播模式的 sFallbackStill 本身就是
     * 当前壁纸，用缩略图反而会把画面换成别的东西。
     */
    private static android.graphics.drawable.Drawable windowStill(Activity a) {
        if (sFallbackStill != null && !sFallbackStill.isRecycled()) {
            return new android.graphics.drawable.BitmapDrawable(a.getResources(), sFallbackStill);
        }
        /*
         * m282：兜底 1 —— 视频模式下用当前视频的首帧图。
         * 读的是 .vthumb 缓存（导入时已预生成，见 WallpaperStore.writeVideoThumbIfAbsent），
         * 同步解码一张 640×360 的 JPEG 在车机上约 6ms，可以接受。
         */
        try {
            if (WallpaperStore.mode(a) == WallpaperStore.VIDEO) {
                java.util.List<String> videos = WallpaperStore.videoList(a);
                if (!videos.isEmpty()) {
                    int idx = WallpaperStore.videoIndex(a);
                    if (idx < 0 || idx >= videos.size()) idx = 0;
                    java.io.File src = WallpaperStore.resolveForDisplay(a, videos.get(idx));
                    if (src != null) {
                        java.io.File thumb = WallpaperStore.existingVideoThumbFile(
                                a.getApplicationContext(), src.getName());
                        if (thumb != null && thumb.isFile() && thumb.length() > 0) {
                            // 与 decodeThumb() 同源（它只是 Ui.decodeScaled 的一行包装）；
                            // windowStill 是 static，取不到实例方法，这里直接调底层。
                            Bitmap img = Ui.decodeScaled(thumb.getPath(), THUMB_EDGE);
                            if (img != null && !img.isRecycled()) {
                                sFallbackStill = img;   // 记住，后续调用不必重复解
                                return new android.graphics.drawable.BitmapDrawable(
                                        a.getResources(), img);
                            }
                        }
                    }
                }
            }
        } catch (Throwable t) {
            android.util.Log.w("leghome.WallpaperVideo", "windowStill thumb fallback failed: " + t);
        }
        /*
         * m282：兜底 2 —— 连首帧图都没有（新装/视频刚删）时，垫主题底色而不是透明。
         * 主题底色是"这块应该是壁纸区"的语义色，比纯黑可接受；
         * SYSTEM 模式不走到这里（那条分支自带透明处理）。
         */
        try {
            int bg = Ui.BG;
            return new ColorDrawable(bg);
        } catch (Throwable ignore) {
            return null;
        }
    }

    /** 每次 resume 都刷新窗口垫图：桌面 Activity 常驻不重建，只在构造期设一次不够。 */
    private void applyWindowStill(Activity a, int m) {
        if (m == WallpaperStore.SYSTEM) {
            a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
            a.getWindow().setBackgroundDrawable(new ColorDrawable(0));
        } else {
            a.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
            if (isStillMode(m)) {
                android.graphics.drawable.Drawable d = windowStill(a);
                // 冷启动还没有真实画面时保留主题底色，别改成透明闪白/闪黑。
                if (d != null) a.getWindow().setBackgroundDrawable(d);
            }
        }
    }
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!active || destroyed) return;
            update();
            // m554：文件夹轮换开时判 rotationFiles（含外部目录），否则回落已导入图。
            if (mode == WallpaperStore.ROTATE && WallpaperStore.rotationFiles(activity).length > 1) {
                // m618：间隔 0 时 nextDelayMillis 返回 0 = 不续命（图片不按时间切）
                long delay = WallpaperStore.nextDelayMillis(activity);
                if (delay > 0L) main.postDelayed(this, delay);
            }
        }
    };

    public WallpaperController(Activity activity, View target, float overlay) {
        this.activity = activity;
        this.videoHost = target instanceof android.widget.FrameLayout
                ? (android.widget.FrameLayout) target : null;
        this.overlay = Math.max(0, Math.min(1, overlay));
        /*
         * m38：切页首帧不再画黑。控制器是在 setContentView 之后、onResume 之前构造的，
         * 旧实现首帧 mode=-1 / color=0 —— Background.draw 直接 drawColor(0) 一层近黑，
         * 连 m37 的进程级垫图兜底都被「wallpaperOn」判成 false 挡住。子页窗口又是
         * translucent，这一帧会透过桌面组件淡出后的空窗被看到 = 用户说的「黑一下」。
         * 这里构造期同步真实模式/底色/压暗量，首帧就能命中跨页缓存的真实画面。
         */
        mode = WallpaperStore.mode(activity);
        color = mode == WallpaperStore.OFF ? Ui.BG : Prefs.wallColor(activity);
        dim = Math.max(0, Math.min(1,
                cn.aomcarfiled.data.NightMode.wallpaperDim(activity)));
        /*
         * m283 用户「黑背景是壁纸画得晚」。
         *
         * 上一版（m282）改的是 windowStill() —— 给 DecorView 设背景。但
         * `target.setBackground(background)` 里 target 是 android.R.id.content，
         * **content 铺满整个窗口**，DecorView 那层垫底永远被它盖住，所以那个修复
         * 对首帧没有作用（模拟器上看起来好了，是因为解码快、测量点撞在 update 之后）。
         *
         * 真正的问题在这条时序：
         *   构造期 draw() → still = lastFrameOrThumb(sVideoThumb) → 两个都是 null
         *   → 只画 drawColor(wallColor) 一层近黑 → 这就是"壁纸画得晚"的那一帧
         *
         * 修法：**构造期就把当前视频的首帧图同步装进 sVideoThumb**。
         * 之后 content 的第一帧 draw() 就有画面可画，不必等 onResume 的 update()。
         *
         * 代价：同步解码一张 .vthumb（约 640×360 JPEG，实测 6ms；真车慢几倍也就
         * 几十 ms）。换来的是首帧不黑 —— 这个交换在"看起来有没有壁纸"这件事上
         * 显然值得。只在 VIDEO 模式且内存槽为空时做，非视频模式零开销。
         */
        if (mode == WallpaperStore.VIDEO) primeVideoThumbBlocking(activity);
        target.setBackground(background);
        // 子页 onCreate 到首帧绘制之间也别露黑；onResume 的 update 会再刷新一次。
        applyWindowStill(activity, mode);
        /*
         * m233：桌面是任务根、一定先于负一屏/应用抽屉创建，所以第一个建出来的
         * 实例就是「全局壁纸层」的持有者。子页不再 new 控制器（它们改成半透明
         * 浮层，直接透出这一层），因此这里不会被顶掉。
         */
        if (sPrimary == null || sPrimary.destroyed) sPrimary = this;
    }
    /**
     * m283：构造期同步把当前视频的首帧装进 sVideoThumb。
     *
     * 为什么必须同步：Background.draw() 可能在任何一帧被调用（content 背景设上之后
     * 立刻就会绘制）。异步塞进去就还是有一帧空窗=黑，与"壁纸画得晚"是同一个症状。
     *
     * 为什么只在 sVideoThumb 为空时做：它是静态单槽，跨实例共享。已经有值（比如
     * 从负一屏返回、或同一进程内换了页）就不必重复解码，省掉这几毫秒。
     *
     * 失败静默：拿不到首帧就维持原样（draw 会落到底色兜底），不抛、不重试——
     * 真正的兜底路径在 ensureVideoThumb() 的异步分支里。
     */
    private static void primeVideoThumbBlocking(Activity a) {
        if (sVideoThumb != null && !sVideoThumb.isRecycled()) return;
        try {
            java.util.List<String> videos = WallpaperStore.videoList(a);
            if (videos.isEmpty()) return;
            int idx = WallpaperStore.videoIndex(a);
            if (idx < 0 || idx >= videos.size()) idx = 0;
            java.io.File src = WallpaperStore.resolveForDisplay(a, videos.get(idx));
            if (src == null) return;
            java.io.File thumb = WallpaperStore.existingVideoThumbFile(
                    a.getApplicationContext(), src.getName());
            if (thumb == null || !thumb.isFile() || thumb.length() == 0) return;
            Bitmap img = Ui.decodeScaled(thumb.getPath(), THUMB_EDGE);
            if (img != null && !img.isRecycled()) {
                sVideoThumb = img;
                sVideoThumbFor = src.getName();
                android.util.Log.i("leghome.WallpaperVideo",
                        "PRIME thumb loaded (first frame ready before draw)");
            }
        } catch (Throwable t) {
            android.util.Log.w("leghome.WallpaperVideo", "prime thumb failed: " + t);
        }
    }

    /**
     * m283：绘制期就地取首帧图。
     *
     * 与 {@link #primeVideoThumbBlocking} 的区别：那个在构造期跑一次，这个在
     * **每一次"没有画面可画"的绘制**时兜底。两者都调同一个解码路径。
     *
     * 节流：同一张图读失败（文件不存在/损坏）时不能每帧都重试 —— 绘制是每秒
     * 几十次的路径。用 sThumbMissFor 记住"这张图刚试过且失败"，同一文件名在
     * MISS_BACKOFF_MS 内不再碰磁盘。
     */
    private Bitmap loadThumbOnDemand() {
        try {
            java.util.List<String> videos = WallpaperStore.videoList(activity);
            if (videos.isEmpty()) return null;
            int idx = WallpaperStore.videoIndex(activity);
            if (idx < 0 || idx >= videos.size()) idx = 0;
            java.io.File src = WallpaperStore.resolveForDisplay(activity, videos.get(idx));
            if (src == null) return null;
            final String name = src.getName();
            long now = android.os.SystemClock.elapsedRealtime();
            if (name.equals(sThumbMissFor) && now - sThumbMissAt < MISS_BACKOFF_MS) {
                return null;   // 刚试过且失败，这一轮别再碰磁盘
            }
            java.io.File thumb = WallpaperStore.existingVideoThumbFile(
                    activity.getApplicationContext(), name);
            if (thumb == null || !thumb.isFile() || thumb.length() == 0) {
                sThumbMissFor = name; sThumbMissAt = now;
                return null;
            }
            Bitmap img = Ui.decodeScaled(thumb.getPath(), THUMB_EDGE);
            if (img != null && !img.isRecycled()) {
                sVideoThumb = img;
                sVideoThumbFor = name;
                android.util.Log.i("leghome.WallpaperVideo",
                        "DRAW-ONDEMAND thumb loaded (" + name + ")");
                return img;
            }
            sThumbMissFor = name; sThumbMissAt = now;
        } catch (Throwable t) {
            android.util.Log.w("leghome.WallpaperVideo", "loadThumbOnDemand failed: " + t);
        }
        return null;
    }

    /** m283：绘制期取图失败的退避（同一文件名）。 */
    /**
     * 上一次真正喂给播放器的视频路径（m296，2026-11-29）。
     * 用于 resume() 判断「用户是不是在设置页换了视频」，见那里的注释。
     */
    private static String sAppliedVideoPath = "";

    private static String sThumbMissFor = "";
    private static long sThumbMissAt = 0L;
    private static final long MISS_BACKOFF_MS = 3000L;

    public void resume() {
        if (destroyed) return;
        if (active) return;
        active = true;
        sAppliedVideoPath = null;
        main.removeCallbacks(tick);
        tick.run();
    }

    /**
     * 当前应播的视频文件绝对路径；非视频模式或列表为空时返回 null。
     * 与 {@link #update()} 取文件的口径完全一致（同一个 videoList + videoIndex）。
     */
    private String currentVideoPathOrNull() {
        if (activity == null) return null;
        if (WallpaperStore.mode(activity) != WallpaperStore.VIDEO) return null;
        try {
            java.util.List<String> videos = WallpaperStore.videoList(activity);
            if (videos == null || videos.isEmpty()) return null;
            int idx = WallpaperStore.videoIndex(activity);
            if (idx < 0 || idx >= videos.size()) return null;
            File f = WallpaperStore.resolveForDisplay(activity, videos.get(idx));
            return f == null ? null : f.getPath();
        } catch (Throwable t) {
            return null;
        }
    }

    /** m34：手动切壁纸后立即重载当前壁纸（不等下一个 tick）。 */
    public void refreshNow() {
        if (destroyed) return;
        main.removeCallbacks(tick);
        tick.run();
    }
    /*
     * m233：全局壁纸层的前台页计数。
     *
     * 桌面→负一屏→应用抽屉是我们自己的三个 Activity，用户要的是「背景不动，
     * 只换前景组件」。旧实现三页各挂一个控制器，切页必经 pause()（摘 Surface）
     * 与 resume()（重贴 Surface），这是「视频壁纸重新加载」的源头。
     *
     * 现在壁纸只由桌面那一层持有，子页用半透明主题透出它；切页时本计数先把
     * 子页 +1、桌面 -1，净变化为 0 —— 一次 pause 都不会发生。真正离开本应用
     * （去高德/设置）时计数归零，才延迟确认并暂停解码，省电的语义没丢。
     *
     * 用延迟确认而不是立即归零，是因为 Activity 切换时 A.onPause 一定早于
     * B.onResume（实测两个回调之间隔着 B 的 onCreate/onStart）：立即判零会
     * 白白 pause/resume 一轮，Surface 又白摘一次。
     */
    private static int sForegroundPages = 0;
    private static WallpaperController sPrimary;
    private static final Runnable IDLE_PAUSE = new Runnable() {
        @Override public void run() {
            if (sForegroundPages > 0) return;
            WallpaperController p = sPrimary;
            if (p != null && !p.destroyed && p.active) p.pause();
        }
    };

    /** 本应用任一页进入前台：+1，并清掉待执行的暂停。 */
    public static void pageEnter() {
        sForegroundPages++;
        MAIN.removeCallbacks(IDLE_PAUSE);
    }

    /** 本应用任一页离开前台：-1；归零后延迟一帧确认，确实没人了才暂停解码。 */
    public static void pageLeave() {
        if (sForegroundPages > 0) sForegroundPages--;
        MAIN.removeCallbacks(IDLE_PAUSE);
        MAIN.postDelayed(IDLE_PAUSE, 120);
    }

    /** 子页的手势切壁纸（负一屏上下滑）转交给唯一持有者执行。 */
    public static void switchVideoGlobal(int delta) {
        WallpaperController p = sPrimary;
        // video wallpaper removed in free edition
        /*
         * m337：没有存活持有者时**不能静默返回**。
         *
         * 用户报「负一屏切换壁纸手势失效」，根因是切换壁纸模式后 sPrimary 被让空
         * 却没人接手（HomeActivity.onDestroy 不断引用，applyWallpaper 就不重建）。
         * 修复在 HomeActivity 那边；这里再加一层保险 —— 万一以后又出现"没有持有者"
         * 的状态，至少让用户知道是"现在换不了"而不是手势坏了。
         *
         * 不用 Log 而用持久化标记：2G 车上不常插 logcat，用户报障时能把状态导出来。
         */
        android.util.Log.w("leghome.Wallpaper",
                "switchVideoGlobal 无存活控制器，跳过（sPrimary=" + (p == null ? "null" : "destroyed")
                        + "），请检查 WallpaperController 的持有权交接");
    }

    /** 子页的立即重载（轮播偏移后刷新）转交给唯一持有者执行。 */
    public static void refreshGlobal() {
        WallpaperController p = sPrimary;
        if (p != null && !p.destroyed) p.refreshNow();
    }


    /**
     * m580：停动画壁纸并释放位图。
     *
     * 半分辨率静态层 0.88MB + 列车小图 45KB，退出这个模式就该还回去——
     * 2G 车机上没人愿意让一张用不到的壁纸常驻。
     */
    /**
     * m591：把场景实例交给桌面的独立动画层（{@code SceneBackdropView}）共用。
     *
     * 桌面那张壁纸原先画在窗口背景里，只有窗口背景失效才重画 —— 实测空闲约 1 帧/秒、
     * 最长 45 秒不动。交给独立 View 之后由它按 33ms 驱动；这里仍然持有同一个实例
     * （位图不翻倍），只是不再自己画。
     */
    public cn.aomcarfiled.ui.NightSceneWallpaper sceneForView() {
        return sharedScene(activity);
    }

    /** 宿主有独立动画层时置 true：窗口背景那一路不再画场景（否则一帧画两遍）。 */
    public void setSceneInView(boolean inView) {
        if (sceneInView == inView) return;
        sceneInView = inView;
        background.invalidateSelf();
    }

    private void stopScene() {
        if (sSharedScene != null) { sSharedScene.release(); sSharedScene = null; }
    }

    public void pause() {
        active = false;
        // video wallpaper removed in free edition
        generation++;
        loading = "";
        main.removeCallbacks(tick);
    }

    /** 视频手势/轮播切换入口（SlotGrid 空白处单指上下划回调）。 */
    public void switchVideo(int direction) {
        // video wallpaper removed in free edition
    }
    public void destroy() {
        pause(); destroyed = true;
        // m580：动画壁纸的两张位图是纯本类私有产物（没有跨实例引用），
        // 所以这里可以放心 release —— 与上面 releaseBitmap 那条「不 recycle」的
        // 处境不同，那两个位图只有 Background.draw 自己用。
        stopScene();
        // m233：桌面被重建时让出「全局壁纸层」持有权，新实例在构造里接手。
        if (sPrimary == this) sPrimary = null;
        background.stopCrossfade();      // m56：渐变动画别再空转 invalidate
        releaseBitmap();
        // m24 垫图是静态跨实例缓存，这里不 recycle——别的页的控制器还在引用。
        video = null; // video wallpaper removed in free edition
    }
    private void releaseBitmap() {
        // m52 附修：不再主动 recycle。垫图位图有三处跨实例引用——本类 bitmap、
        // 各页 Background drawable、以及 m38 装到窗口背景上的 BitmapDrawable；
        // 后两者不知道这张图已被换下（sFallbackStill 早已指去新画面），守卫护
        // 不住，一 recycle 就在 DecorView.drawBackground 炸「recycled bitmap」
        // （11-14 crash 缓冲 7 条同一签名）。引用清零后交给 GC，与 m37 视频旧帧同口径。
        bitmap = null;
    }
    private void update() {
        int nextMode = WallpaperStore.mode(activity);
        int nextColor = nextMode == WallpaperStore.OFF ? Ui.BG : Prefs.wallColor(activity);
        float nextDim = cn.aomcarfiled.data.NightMode.wallpaperDim(activity);
        // m38：窗口垫图每次 resume 都刷新（桌面常驻不重建），冷启动保留主题底色。
        mode = nextMode;
        applyWindowStill(activity, mode);
        color = nextColor; dim = Math.max(0, Math.min(1, nextDim));
        if (mode == WallpaperStore.SCENE) {
            /*
             * m580：动画壁纸。
             *
             * 进来的第一件事是把视频那条重链路彻底停掉：VideoWallpaper 有共享播放器、
             * TextureView、首帧垫图三件套，SCENE 一个都用不到，留着就是白占内存和 Surface。
             * 然后 releaseBitmap()：静态图片位图（约 0.9MB）在这里同样没用了，动画壁纸
             * 自己的静态层只有它的一半。
             */
            video = null;
            generation++;
            loading = "";
            loaded = "";
            releaseBitmap();
            active = true;
            background.invalidateSelf();
            return;
        }
        // 退出 SCENE：把动画壁纸那两张位图放掉，别跟着进程常驻
        if (mode != WallpaperStore.SCENE) stopScene();
        if (mode == WallpaperStore.VIDEO) {
            // video wallpaper removed in free edition
            mode = WallpaperStore.SCENE;
        }
        video = null;   // m33：退出视频模式释放共享播放器
        String name = mode == WallpaperStore.PHOTO || mode == WallpaperStore.ROTATE
                ? WallpaperStore.currentFile(activity) : "";
        if (name.length() == 0) {
            generation++; loading = ""; loaded = ""; releaseBitmap();
        } else if (!name.equals(loaded) && !name.equals(loading)) load(name);
        background.invalidateSelf();
    }
    /** m24：确保当前视频的首帧垫图就位（内存/文件缓存命中即同步，未命中异步取帧）。 */
    private void ensureVideoThumbForCurrent() {
        if (mode != WallpaperStore.VIDEO || videoHost == null) return;
        File file = null;
        try {
            java.util.List<String> videos = WallpaperStore.videoList(activity);
            file = WallpaperStore.resolveForDisplay(activity,
                    videos.get(WallpaperStore.videoIndex(activity)));
        } catch (Exception ignored) {}
        ensureVideoThumb(file);
    }

    private void ensureVideoThumb(final File file) {
        if (file == null || !file.isFile()) return;
        final String name = file.getName();
        if (sVideoThumbFor.equals(name)) return;   // 已就绪或在途（静态口径，跨实例去重）
        sVideoThumbFor = name;
        final android.content.Context app = activity.getApplicationContext();
        final File thumb = WallpaperStore.videoThumbFile(app, name);
        if (thumb != null && thumb.isFile() && thumb.length() > 0) {
            // 文件缓存命中：同步解码垫图——首帧绘制就带画面，不给「先黑后视频」留窗口。
            // m246 把解码边长从 1920 收到 THUMB_EDGE(720)，缩略图 1280×720 吃上
            // inSampleSize=2，解出 640×360。雷电模拟器实测（3 次取均值）：
            // edge=1920 解 1280×720 用 12.2ms，edge=720 解 640×360 用 6.3ms，
            // 内存从约 1.8MB 降到约 0.45MB。模拟器跑在 PC CPU 上，真车机的绝对值
            // 会是数倍，但比例关系成立——像素量降到四分之一，慢机器上收益更明显。
            // 之所以仍然同步而不丢后台：sVideoThumb 是静态单槽，切视频时里面还是
            // 上一个视频的首帧，异步化会让新视频开播前先闪一下上一个视频的画面。
            Bitmap image = decodeThumb(thumb);
            if (image != null) {
                sVideoThumb = image;
                background.invalidateSelf();
                return;
            }
        }
        // 未命中（首次使用该视频）：后台取首帧写缓存，完成后任何页的下一次绘制都用它。
        /*
         * m244：这里也走 WARM_POOL，不再每次 new Thread。
         * 它和整表预热是同一件事（取帧写盘），共用一条队列就不会出现「用户在切视频，
         * 同时有两三个取帧任务在抢解码器」。代价是它要排在已排队的预热后面 ——
         * 可接受：这条路径本身就是异步兜底，文件缓存未命中时首帧本来就要等。
         */
        WARM_POOL.execute(new Runnable() {
            @Override
            public void run() {
                Bitmap ready = null;
                try {
                    if (thumb == null) throw new IllegalStateException("thumb path unavailable");
                    if (!thumb.isFile() || thumb.length() == 0) {
                        warmOneVideoThumb(app, name);
                    }
                    ready = decodeThumb(thumb);
                } catch (Throwable ignored) {
                }
                final Bitmap done = ready;
                if (done != null) {
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            sVideoThumb = done;
                            background.invalidateSelf();
                        }
                    });
                } else {
                    // 生成/解码失败：放行后续重试（下次 ensure 不再被在途标记挡住）
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            sVideoThumbFor = "";
                        }
                    });
                }
                warmAllVideoThumbs();
            }
        });
    }

    /**
     * m24：预热视频列表里其余视频的首帧垫图（后台逐个生成 JPEG，不占内存）。
     * 视频轮播/手势切换是常态——只垫当前这一个，切到下一个照样先黑一帧；
     * 列表通常两三个视频，逐个补齐后无论切到哪个，垫图永远在缓存里。
     *
     * m244：去掉没人用的 currentName 参数（原来传进来一次都没读过）。
     */
    private void warmAllVideoThumbs() {
        /*
         * m244：去重 —— 已经在队列里/正在跑就不再排第二个。
         * 这个方法由 ensureVideoThumb 尾部调用，切视频时可能连着来好几次，
         * 以前每次都起一个新线程跑同一份列表，纯属重复烧 CPU 和 IO。
         */
        synchronized (WARM_POOL) {
            if (sWarmAllQueued) return;
            sWarmAllQueued = true;
        }
        final android.content.Context app = activity.getApplicationContext();
        WARM_POOL.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    java.util.List<String> videos = WallpaperStore.videoList(app);
                    for (String relative : videos) {
                        /*
                         * m244：逐个视频独立 try-catch。
                         *
                         * 旧实现整个 for 只包一层 try，列表里只要有一个视频取帧抛异常
                         * （文件损坏、编码不支持、存储 IO 出错），后面还没预热的视频
                         * 就全部跳过 —— 用户切到它们照样先黑一帧。现在单个失败只跳过
                         * 这一个，其余继续。
                         */
                        try {
                            warmOneVideoThumb(app, relative);
                        } catch (Throwable ignored) {
                            // 单个视频失败不影响后续：这里刻意吞掉，继续下一个
                        }
                    }
                } catch (Throwable ignored) {
                    // videoList 本身失败（prefs 损坏等）：整批放弃，但闸门必须放行
                } finally {
                    synchronized (WARM_POOL) {
                        sWarmAllQueued = false;
                    }
                }
            }
        });
    }

    /**
     * m244：为单个视频生成首帧垫图（已在后台线程上调用）。
     * 抽出来是因为「当前视频首帧」与「列表预热」用的是同一段取帧写盘代码，
     * 两处各写一遍迟早改漏一处（m243 的网络读取也是这么统一收口的）。
     */
    private static void warmOneVideoThumb(final android.content.Context app, final String relative) {
        /*
         * m244：整个方法体兜一层 IOException。
         *
         * 两处会抛它：`WallpaperStore.resolve`（getCanonicalPath）和 FileOutputStream
         * 的写入/flush/sync/close。对「给某个视频垫首帧」这件事来说，两者都等价于
         * 「这个视频这次没垫上，下次再试」，不该往外冒——调用方是预热循环里的单个
         * 迭代，一次失败只应跳过这一个视频。
         */
        try {
            warmOneVideoThumbUnsafe(app, relative);
        } catch (java.io.IOException ignored) {
        }
    }

    /** 真正的取帧写盘；IO 异常交给 warmOneVideoThumb 统一收敛。 */
    private static void warmOneVideoThumbUnsafe(final android.content.Context app, final String relative)
            throws java.io.IOException {
        // m282：实现挪到 WallpaperStore —— 导入视频时也要用它（见 importVideo）。
        // 留在两处会漂：截帧尺寸、压缩质量、缓存命中判据都在这段里。
        WallpaperStore.writeVideoThumbIfAbsent(app, relative);
    }

    /**
     * 首帧垫图的解码边长上限（m246 从 1920 收紧到 720）。
     *
     * 这个数和 {@link #decodeEdge()} 刻意不同源，因为两者的用途差得远：
     *
     * - 图片壁纸要铺满整个窗口，解小了会糊，所以按屏幕长边算（1280×720 屏给 1280）；
     * - 首帧垫图只在 texture 首帧到达前顶一两帧，之后整块被视频画面盖住。
     *
     * 而缩略图本身就是 {@code compress(JPEG, 85)} 生成的 1280×720 小图。
     * 原来按 1920 限档时，1280 长边永远除不尽 2，`inSampleSize` 恒等于 1——
     * 等于每次都把一张 1280×720 的图全尺寸解成 RGB_565（约 1.8MB），
     * 再交给 BitmapDrawable 放大到窗口上。主线程那 30~60ms 的大头就在这里：
     * 不是逻辑慢，是白白在一个用不上的分辨率上做解码与内存分配。
     *
     * 改到 720 后 1280 长边吃到 inSampleSize=2 → 解出 640×360，
     * 像素量与内存都降到四分之一（1.8MB → 0.45MB）。
     * 垫图只活一两帧，640 宽放大到 1920 屏上肉眼分辨不出；
     * 而真正的视频画面随后由解码器按原分辨率接管，画质不受影响。
     */
    private static final int THUMB_EDGE = 720;

    /** 按屏幕长边限档解码垫图（RGB565）——m28 起收敛到 Ui.decodeScaled 公共入口。 */
    private Bitmap decodeThumb(File thumb) {
        return Ui.decodeScaled(thumb.getPath(), THUMB_EDGE);
    }

    private int decodeEdge() {
        return Math.max(720, Math.min(1920, Math.max(
                activity.getResources().getDisplayMetrics().widthPixels,
                activity.getResources().getDisplayMetrics().heightPixels)));
    }

    private void load(final String name) {
        final int request = ++generation;
        loading = name;
        // m78：命中缓存 = 零解码等待，切图请求当帧就能启动渐变。
        // 以前要等后台 decodeScaled 完成才 beginCrossfade，切换动作与画面反馈
        // 之间空着几十到上百毫秒，读作「点了一下没反应，然后突变」。
        Bitmap hit = cachedWall(name);
        if (hit != null) { applyLoaded(name, hit, request); return; }
        final android.content.Context app = activity.getApplicationContext();
        final int edge = decodeEdge();
        new Thread(() -> {
            Bitmap decoded = null;
            try {
                // m554：图片文件夹轮换的 @ext: 绝对路径走白名单校验；已导入图仍走原 resolve。
                File file = WallpaperStore.resolveForDisplay(app, name);
                if (file != null) {
                    decoded = Ui.decodeScaled(file.getPath(), edge);   // m28：公共安全解码器
                }
            } catch (Exception | OutOfMemoryError ignored) {}
            final Bitmap image = decoded;
            main.post(() -> applyLoaded(name, image, request));
        }, "wallpaper-decode").start();
    }

    /** m78：换图收口（缓存命中走主线程同步路径，解码完成走 post）。 */
    private void applyLoaded(String name, Bitmap image, int request) {
        if (destroyed || !active || request != generation || image == null) return;
        // 过期位图不 recycle：可能已被 cacheWall 共享给其它页面/窗口背景。
        loading = ""; loaded = name;
        cacheWall(name, image);
        // m52 附修：旧壁纸位图不 recycle——m38 窗口背景可能仍装着它。
        // m56/m78：旧图交给渐变层垫底，播完失去引用交给 GC，全程不 recycle。
        if (bitmap != null && bitmap != image) background.beginCrossfade(bitmap);
        bitmap = image;
        background.invalidateSelf();
        warmNeighbors(name);
    }

    /** m78：轮播模式下后台预热相邻两张，下一次切换必定命中缓存（零等待）。 */
    private void warmNeighbors(final String current) {
        if (mode != WallpaperStore.ROTATE) return;
        // m554：与 currentFile 同源取 rotationFiles，文件夹模式下预热的是外部路径的相邻项。
        final String[] files = WallpaperStore.rotationFiles(activity);
        if (files.length < 2) return;
        int idx = -1;
        for (int i = 0; i < files.length; i++) {
            if (files[i].equals(current)) { idx = i; break; }
        }
        if (idx < 0) return;
        final android.content.Context app = activity.getApplicationContext();
        final int edge = decodeEdge();
        for (int step = -1; step <= 1; step += 2) {
            final String n = files[(idx + step + files.length) % files.length];
            if (n.equals(current) || cachedWall(n) != null) continue;
            synchronized (sWarming) { if (!sWarming.add(n)) continue; }
            /*
             * m244：相邻预热改走 WARM_POOL（原来是每次 new Thread）。
             * 它和视频首帧预热同属「迟到也无害」的后台活，串在同一条队列里
             * 就不会出现「邻居图和视频取帧同时抢占 CPU/IO」——老车机 2 核，
             * 两路解码并行时切页掉帧、视频起播变慢都出在这。
             * 注意别把它学成 load() 那条路：那条是用户已经等着出图的，
             * 留在独立线程上才不会被这里的排队拖慢。
             */
            WARM_POOL.execute(new Runnable() {
                @Override
                public void run() {
                    try {
                        File f = WallpaperStore.resolveForDisplay(app, n);
                        Bitmap b = f != null ? Ui.decodeScaled(f.getPath(), edge) : null;
                        if (b != null) cacheWall(n, b);
                    } catch (Throwable ignored) {
                    } finally {
                        synchronized (sWarming) { sWarming.remove(n); }
                    }
                }
            });
        }
    }
    private final class Background extends Drawable {
        private final Rect destination = new Rect();
        private final Rect fadeRect = new Rect();     // m56：渐变层旧图的目标框
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        /** m56：切换渐变——被换下的上一张 + 进度（1 = 完成）；字段缓存守零分配红线。 */
        private Bitmap fading;
        private android.animation.ValueAnimator fadeAnim;
        private float fadeP = 1f;
        /** m78：旧图 cover 框按 bounds 缓存，渐变每帧省掉一次 cover 计算。 */
        private int fadeBoundsL = Integer.MIN_VALUE, fadeBoundsT = Integer.MIN_VALUE;
        private int fadeBoundsW = -1, fadeBoundsH = -1;

        /** m56：换图时由解码回调调用——旧图垫底全画，新图 alpha 渐入压上。 */
        void beginCrossfade(Bitmap old) {
            if (old == null || old.isRecycled()) return;
            // m78b：连续快切时 cancel() 会**同步**回调上一条动画的 onAnimationEnd，
            // 那里把 fading 置 null、fadeP 置 1。若先赋值再 cancel，本次刚设好的
            // 旧图会被清掉，第二次切换就只剩新图全画 = 硬切（慢放实测第二次切换
            // 单帧跳变占 68%）。先摘干净旧动画的监听器再取消，然后才设本次状态。
            if (fadeAnim != null) {
                fadeAnim.removeAllListeners();
                fadeAnim.removeAllUpdateListeners();
                fadeAnim.cancel();
            }
            fading = old;
            fadeP = 0f;
            fadeBoundsW = -1;                 // 换图时强制按当前 bounds 重算一次
            fadeAnim = android.animation.ValueAnimator.ofFloat(0f, 1f);
            fadeAnim.setDuration(WALL_FADE_MS);
            // m78：缓入缓出替代减速曲线。Decelerate(1) 起步速度是匀速的两倍，
            // 前 50ms 就推掉三成进度（读作「啪一下」），后 200ms 又几乎不动。
            fadeAnim.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
            fadeAnim.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(android.animation.ValueAnimator an) {
                    fadeP = (Float) an.getAnimatedValue();
                    invalidateSelf();
                }
            });
            fadeAnim.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(android.animation.Animator an) {
                    fading = null;
                    fadeP = 1f;
                    invalidateSelf();
                }
            });
            fadeAnim.start();
        }

        /** m56：页面销毁时停掉渐变动画，别再空转 invalidate。 */
        void stopCrossfade() {
            if (fadeAnim != null) { fadeAnim.cancel(); fadeAnim = null; }
            fading = null;
            fadeP = 1f;
        }

        @Override public void draw(Canvas canvas) {
            Rect bounds = getBounds();
            if (mode == WallpaperStore.SCENE) {
                /*
                 * m580：动画壁纸独占这一帧。
                 *
                 * 不走下面那条 drawColor + 垫图 + crossfade 的链：那条链是为「一张静止
                 * 位图怎么平滑换」设计的，动画画面自己每帧都是新的，垫图和渐变只会
                 * 白花一次全屏贴图。遮罩与压暗在这里就地补上，口径与下面分支末尾一致——
                 * 日间用浅罩承托深色文字、夜间用黑罩，夜间变暗仍取 NightMode.wallpaperDim。
                 */
                if (sceneInView) return;   // m591：场景已交给桌面的独立动画层
                sharedScene(activity).draw(canvas, bounds);
                if (overlay > 0) {
                    int mask = cn.aomcarfiled.data.NightMode.isNight(activity)
                            ? 0xFF000000 : 0xFFFFFFFF;
                    canvas.drawColor(Ui.alpha(mask, overlay));
                }
                /*
                 * 压暗只走一半：场景本身已经是夜色（色板就是按夜晚调的），再叠满
                 * 「夜间壁纸变暗」实测把 skyTop 从 (3,5,12) 压到 (2,3,8)，
                 * 整屏 92% 的像素看不出来 —— 那等于把壁纸抹掉。留一半，用户的
                 * 开关仍然有意义（还想更暗可继续调），但画面不会消失。
                 */
                if (dim > 0) canvas.drawColor(Math.round(255 * dim * 0.5f) << 24);
                return;
            }
            if (mode != WallpaperStore.SYSTEM) {
                canvas.drawColor(color);
                // m24：视频模式垫首帧图——TextureView（opaque=false）首帧前透明，
                // 透出的不再是纯色底而是视频第一帧；图片模式仍用 bitmap。
                // m35：优先取跨页最后一帧（VideoWallpaper.pause 抓帧）——共享播放器
                // 已播到中段，首帧垫图与当前画面内容对不上会「闪一下」；最后一帧
                // 与新页 attach 后续播的画面几乎相同，壁纸视觉完全连续。
                // m38：用构造期判定的 stillCapable，而不是运行期 mode —— 首帧
                // （mode 可能还没走到 update）也必须允许进程级真实画面垫底。
                boolean wallpaperOn = isStillMode(mode);
                Bitmap still = mode == WallpaperStore.VIDEO
                        ? sVideoThumb : bitmap;
                /*
                 * m307 诊断：记下 still 的**来源**，而不只是有没有。
                 *
                 * 用户要求区分「设置页缩略图 / 桌面首帧缓存 / 最后一帧 / 进程兜底」。
                 * 这里用局部变量 mark 标出实际选中的那一级，下面每一级分支都改写它。
                 */
                String stillSrc;
                if (still != null && !still.isRecycled()) {
                    stillSrc = mode == WallpaperStore.VIDEO
                            ? "sVideoThumb"
                            : "imageBitmap";
                } else {
                    stillSrc = "none";
                }
                // m37/m38：垫图缺失/已回收时先取跨页缓存的真实画面，而不是直接露
                // wallColor（近黑）——这是「页面切换闪黑」的最后一道兜底。
                if (wallpaperOn && (still == null || still.isRecycled())
                        && sFallbackStill != null && !sFallbackStill.isRecycled()) {
                    still = sFallbackStill;
                    stillSrc = "sFallbackStill";
                }
                /*
                 * m283 用户「黑背景是壁纸画得晚」——**最后一道防线**。
                 *
                 * 前面的 primeVideoThumbBlocking() 在构造期同步装图，正常情况下
                 * 走到这里 still 已经有值。但首次绘制可能发生在任何时机：
                 * 构造期 prime 失败（.vthumb 还没生成）、静态槽被别的实例换掉、
                 * 或者 video 换了文件但新首帧还没写完。
                 *
                 * 所以这里再加一层"就地取图"：视频模式下 still 仍为空时，
                 * 直接读一次当前视频的 .vthumb。这比信赖某个初始化时序可靠 ——
                 * 绘制是唯一的真相时刻，它自己要能为"画什么"负责。
                 *
                 * 成本受控：只在 still 为空时进（正常路径一次都不进），
                 * 且解码的是 640×360 JPEG。每帧最多撞一次，撞到就填进静态槽。
                 */
                if (wallpaperOn && mode == WallpaperStore.VIDEO
                        && (still == null || still.isRecycled())) {
                    still = loadThumbOnDemand();
                    stillSrc = still != null ? "loadThumbOnDemand(就地解码)" : "none";
                }
                if (!wallpaperOn) {
                    still = null;   // 壁纸关闭时不能拿旧画面冒充
                    stillSrc = "off";
                }
                /*
                 * m307 诊断：T-still = Background 每帧选中的兜底来源。
                 *
                 * 这一条会**高频**出现（每次 invalidate 都打），所以只在来源变化时
                 * 打一条，避免日志把 logcat 冲爆、也避免自己成为掉帧原因。
                 * 判断用 sLastStillSrc 记住上一次的来源串。
                 */
                if (!stillSrc.equals(sLastStillSrc)) {
                    sLastStillSrc = stillSrc;
                    
                }
                // m56：切换渐变——旧图按它自己的 cover 框垫底全画，新图按进度
                // alpha 渐入压上；新图还在解码时旧图继续顶住，顺带消掉切图空窗。
                if (fading != null && !fading.isRecycled() && fadeP < 1f) {
                    if (fadeBoundsL != bounds.left || fadeBoundsT != bounds.top
                            || fadeBoundsW != bounds.width() || fadeBoundsH != bounds.height()) {
                        float fscale = Math.max(bounds.width() / (float) fading.getWidth(),
                                bounds.height() / (float) fading.getHeight());
                        int fw = Math.round(fading.getWidth() * fscale), fh = Math.round(fading.getHeight() * fscale);
                        int fl = bounds.left + (bounds.width() - fw) / 2;
                        int ft = bounds.top + (bounds.height() - fh) / 2;
                        fadeRect.set(fl, ft, fl + fw, ft + fh);
                        fadeBoundsL = bounds.left; fadeBoundsT = bounds.top;
                        fadeBoundsW = bounds.width(); fadeBoundsH = bounds.height();
                    }
                    canvas.drawBitmap(fading, null, fadeRect, paint);
                    paint.setAlpha(Math.round(255f * fadeP));
                }
                if (still != null && !still.isRecycled()) {
                    float scale = Math.max(bounds.width() / (float) still.getWidth(),
                            bounds.height() / (float) still.getHeight());
                    int width = Math.round(still.getWidth() * scale), height = Math.round(still.getHeight() * scale);
                    int left = bounds.left + (bounds.width() - width) / 2;
                    int top = bounds.top + (bounds.height() - height) / 2;
                    destination.set(left, top, left + width, top + height);
                    canvas.drawBitmap(still, null, destination, paint);
                    sFallbackStill = still;      // 记住最近一张确认能画的真实画面
                }
                paint.setAlpha(255);             // m56：恢复画笔不透明度
            }
            if (overlay > 0) {
                // 日间使用浅色遮罩承托深色文字，不能沿用夜间黑罩把文字一起吞掉。
                int mask = cn.aomcarfiled.data.NightMode.isNight(activity) ? 0xFF000000 : 0xFFFFFFFF;
                canvas.drawColor(Ui.alpha(mask, overlay));
            }
            /*
             * m38：视频模式的压暗由 VideoWallpaper.nightShade 独占。过去这里也叠一层
             * dim，TextureView 显形前（垫图窗口）就是「Background dim + nightShade」
             * 双层黑罩、显形后只剩一层，切页瞬间亮度凭空差 35% —— 正是肉眼看到的
             * 「黑一下」。图片模式没有 nightShade，仍由这里承担压暗。
             */
            if (dim > 0 && mode != WallpaperStore.VIDEO)
                canvas.drawColor(Math.round(255 * dim) << 24);
        }
        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter filter) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
