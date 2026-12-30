package cn.aomcarfiled.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.os.SystemClock;

import cn.aomcarfiled.data.ScenePalette;

/**
 * 夜景/日景动画壁纸的渲染器。
 *
 * <p>参考 usehallmark.com/themes/ribbon 的 {@code night.js}：那块 canvas 画的是一幅
 * 「凌晨两点的旷野」——天空压到近黑、两层被雾吞掉一半的山脊、山后两团城镇暖光、
 * 贴着地平线的湿雾、远处一列亮着车窗的车横穿过去，全画面下着三层景深的细雨。
 * 这里按同一套几何与配色在 Android 上重画，去掉了站点里那条「风线」
 * （它要逐点双正弦、是仅次于雨的 CPU 大户，用户已确认不要）。
 *
 * <h4>为什么分「烘焙期」和「绘制期」</h4>
 *
 * 2G 车机的红线是 onDraw 里不许分配对象。所以：
 * <ul>
 *   <li><b>烘焙期</b>（尺寸或昼夜变化时各一次）：天空、两层山脊、平原、城镇光、
 *       雾带全部画进一张<b>半分辨率</b>位图；列车单独烘一张小图。这期间用
 *       LinearGradient / RadialGradient / Path 随便分配。</li>
 *   <li><b>绘制期</b>（每帧）：<b>一次</b>半分辨率贴图 +（列车在途时）一次小图贴图
 *       + 三条复用的 {@link Path} 描边。全部字段复用，零 new。</li>
 * </ul>
 *
 * <h4>为什么静态层用半分辨率</h4>
 *
 * 整屏 1280×720 ARGB 是 3.52MB，半分辨率 640×360 只有 0.88MB——省 2.6MB，而对这幅
 * 画面没有任何代价：它全是柔化渐变，双线性放大看不出差别。贴图带宽也从每帧
 * 3.69MB 降到 0.92MB（30fps 下 110.6MB/s → 27.6MB/s）。
 *
 * <h4>为什么不逐颗 drawLine</h4>
 *
 * 站点把雨按三层景深各自攒成一条 Path 再描边（tail/head 两遍）。照搬到 Android
 * 就是三条 Path 描一遍，每帧 3 次 drawPath，而不是 141 次 drawLine。
 */
public final class NightSceneWallpaper {

    /**
     * 地平线在屏幕高度的 **42%**。
     *
     * <p>m586：这是拿参考帧量出来的，不是估的 —— 用无头浏览器在 1280×720 视口抓
     * usehallmark.com/themes/ribbon 的整屏（8 秒虚拟时间），再用「行亮度最大阶跃」
     * 定位天地交界：参考 y=303/720 = **42%**。m580 当初按 night.js 里
     * `.night__land` 的 offsetTop 估成 62%，比真值低了 139px —— 天空占比少 19 个
     * 百分点，整个构图的比例都是错的，这才是「背景比不上」的第一号原因。
     */
    private static final float HORIZON = 0.42f;

    /**
     * 静态层相对屏幕的采样倍率。
     *
     * <p>m584（用户「背景效果比不上」）：这里是 m580 做错的一处取舍 —— 当时为了省
     * 2.6MB 把静态层做成半分辨率（640×360）再放大，山脊 1px 的脊线与雾带边缘
     * 一放大全糊，而站点的 canvas 是按 dpr 逐像素画的。现在改回 1f（全分辨率，
     * 1280×720 ARGB ≈ 3.52MB），换回锐利的山脊与雾。
     *
     * <p>留成常量而不是写死：真机若是内存吃紧，把它改成 0.75f 即降一档，
     * 别的地方都不用动。
     */
    /**
     * 静态层烘焙比例（m617：1f → 0.5f）。
     *
     * <p>静态层是"天空渐变 + 山脊 + 平原 + 城镇光 + 雾带"烘出来的整幅位图，每帧
     * 通过一次 {@code drawBitmap} 贴到全屏。它的读带宽与这个比例平方成正比：
     * 1280×720 满分辨率 = 3.69MB/帧，12fps = **44MB/s**；降到 0.5 = 640×360
     * = 0.92MB/帧，**11MB/s**。夜景是柔和渐变，放大由 FILTER_BITMAP 双线性做，
     * 2 倍放大在车机上看不出差别。
     *
     * <p>真正该改的是"每帧重画整窗"这个路径（视频壁纸靠硬件解码器出纹理，
     * 见 SceneBackdropView 类注释），但在结构不动的前提下，这一项是最大的单项收益。
     */
    /**
     * m772：恢复静态层全分辨率（0.5f → 1.0f，1280×720）。
     * m617 当初降到 0.5f 是因为地形层每帧随动画重画（44MB/s）；m654 已拆分为三层
     * （terrainLayer 仅在尺寸或昼夜变化时重画一次），恢复 1.0f 无逐帧带宽开销，
     * 山脊、雾带与城镇光直接按原生分辨率渲染，消除 2 倍放大发糊。
     */
    private static final float TERRAIN_SCALE = 1.0f;

    /**
     * 雨的三层景深。数值取自站点 DEPTH 表（9/18/32 长、48/84/138 速、线宽 .55/.75/1.05、
     * alpha .07/.12/.20），m583 按「设定大、别做装饰性噪点」调了一轮：
     * 颗数 141 → 92（1280×720 按 面积/10000），线段加长 1.35 倍、alpha ×1.25。
     * 理由：141 颗 0.07 alpha 的短线在 1dp 车机屏上读不出「雨」，只读成噪点；
     * 少而长的雨丝更像雨，还顺带省 CPU。
     */
    private static final float[] LEN = {12f, 24f, 43f};
    private static final float[] SPEED = {48f, 84f, 138f};
    /*
     * m586：线宽从站点的 0.55/0.75/1.05 提到 0.8/1.05/1.35。
     * 站点那三个值是逻辑像素，它的 canvas 按 dpr 2 渲染 —— 换算到 1x 车机屏
     * 实际是 1.1/1.5/2.1。照搬 0.55 的结果是雨丝在 1x 屏上直接消失：
     * 参考帧天空段边缘条带有 2222 个可测亮点，我们只有 1612 且梯度仅 0.06。
     */
    private static final float[] WIDTH = {0.8f, 1.05f, 1.35f};
    private static final float[] ALPHA = {0.09f, 0.15f, 0.24f};

    /**
     * 无风版的固定倾角。站点是 {@code 0.05 + 0.22 × 风量}；风线砍掉之后风量恒为 0，
     * 只留一点点自然斜度，否则直上直下的雨看着像噪点。
     */
    private static final float SLANT = 0.10f;

    /**
     * m657：雨纹无缝滚动瓦片边长（px）。
     *
     * <p>用户选定「预烘雨纹滚动」：不再每帧重建 6 条全屏 Path 描边，而是每层预烘一张
     * 384×384 的无缝瓦片，用 BitmapShader REPEAT 一次 drawRect 铺满。三张 ARGB
     * 共约 1.69MB（2G 红线内用 GPU 纹理换掉每帧 Path 光栅化 + 抗锯齿描边）。
     * 瓦片内雨丝按屏幕密度折算颗数，384 的周期在 1280 屏上重复 3.3 次，
     * 低透明度下肉眼不易看出网格；不再用 256（近层长雨丝会呈明显重复阵列）。
     */
    private static final int RAIN_TILE = 384;

    /**
     * 列车：30 秒一个周期，匀速走满全程（m681 起无空档，见下方常量注释）。
     *
     * <p>m584 曾把横穿从 12s 减半到 24s、周期 26s→38s 保留 14s 空档；m589 压到
     * 30s 周期 / 24s 行程 / 6s 空档。m681 为根治切页换班跳变，把行程拉满整个
     * 周期（30s），空档归零，靠两端 fade 衔接。历史速度口径见下方常量注释。
     */
    /*
     * m589（用户「火车头尾循环间隔缩短」）：周期 38s → 30s，横穿 24s、空档 6s。
     *
     * m681（用户「负一屏翻页火车后撤一步」，实测定位）：空档 6s 是祸根。
     * 行程 24s 时车尾在 life≈23868 只露在屏幕最右 10px，随后 return 消失 6s，
     * 下一班 life=0 又从最左露出 138px —— 周期边界处「右端一点 → 左端一截」的
     * 可见跳变，切页那 240ms 恰好把它放大成「火车往左后撤一步」。
     *
     * 根治：让行程覆盖整个周期（TRAIN_TRAVEL_MS = TRAIN_PERIOD_MS = 30s），
     * 空档归零。车匀速走满整周期，靠两端 12% 的 fade 淡入淡出；life→30000 时
     * 车左边缘恰好到屏幕右（完全出屏）且 alpha→0，life=0 时从左端 alpha=0
     * 淡入 —— 周期边界两侧车都不可见，「换班」不再有可见跳变。
     *
     * 代价：车速比 m584 的 24s 慢 20%（30s 走完）—— 这是消除空档跳变的必要
     * 取舍，换来的是任何时刻切页都不再看到「后撤」。列车那圈暖光仍只在车在途时亮。
     */
    private static final int TRAIN_PERIOD_MS = 30000, TRAIN_TRAVEL_MS = 30000;
    /** 列车尺寸照站点：车长 170、两侧各留 18 的空图，总高 = 18×2+20。 */
    private static final float TRAIN_LEN_DP = 170f, TRAIN_PAD_DP = 18f, TRAIN_H_DP = 56f;
    /**
     * m580 实测修正：站点那列 170px 长是画在 1440 宽的网页里、前面没有任何遮挡。
     * 搬到车机上它只有屏宽的 20%（255/1280），车窗 4.5px 宽，再垫在卡片和半档压暗之下，
     * 连拍 10 帧只剩 1~3 个暖像素 —— 等于看不见。整列放大 1.6 倍并提亮，
     * 让「一列亮着窗的车横穿过去」这件主事件真的看得见。
     */
    private static final float SPRITE_SCALE = 1.6f;

    private final Context context;
    private final float density;

    // ---- 烘焙产物 ----
    private Bitmap terrain;          // 静态层（TERRAIN_SCALE 比例，m617 起为 0.5）
    private Bitmap sprite;           // 列车小图
    private int terrainW = -1, terrainH = -1, paletteKey = -1;

    // ---- 绘制期复用（零分配红线） ----
    private final Paint pImage = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint pTrain = new Paint(Paint.FILTER_BITMAP_FLAG);
    /** m657：雨纹瓦片画笔（BitmapShader REPEAT），每层一次 drawRect 铺满。 */
    private final Paint pRainTile = new Paint(Paint.FILTER_BITMAP_FLAG);
    /** m583：列车经过时地平线那点暖光呼吸（每帧 1 次 drawRect）。 */
    private final Paint pLight = new Paint();
    private final Rect dst = new Rect();

    /** 湿平原倒影（烘焙一次的小图，绘制期 1 次 drawBitmap，不建 shader）。 */
    private Bitmap trainRefl;

    // ---- m657：三层雨纹瓦片（每层一张 Bitmap + 一个 REPEAT shader，烘焙期建） ----
    private final Bitmap[] rainTiles = {null, null, null};
    private final BitmapShader[] rainShaders = {null, null, null};
    /** 烘焙期复用随机数（只用于瓦片内雨丝布局；运行期不再生成随机数）。 */
    private int rnd = 0x2F6E2B1;
    private long lastMs;

    /** m668：可暂停的逻辑时钟——列车/雨都读它，换页停帧期间时间冻结。 */
    private final cn.aomcarfiled.data.SceneClockPolicy clock =
            new cn.aomcarfiled.data.SceneClockPolicy();

    /** 停帧时冻结时钟（SceneBackdropView.stop 调用）。 */
    public void pauseClock() {
        clock.pause(SystemClock.uptimeMillis());
        android.util.Log.i("leghome.SceneClock", "pause holders=" + clock.holders()
                + " paused=" + clock.isPaused() + " closed=" + clock.closedMs());
    }

    /** 恢复帧循环时接续时钟（SceneBackdropView.start 调用）。 */
    public void resumeClock() {
        clock.resume(SystemClock.uptimeMillis());
        android.util.Log.i("leghome.SceneClock", "resume holders=" + clock.holders()
                + " paused=" + clock.isPaused() + " closed=" + clock.closedMs());
    }

    /**
     * m680：全场唯一的动画时间源，**直接用绝对时间**（单调 uptimeMillis）。
     *
     * <h4>为什么去掉可暂停逻辑时钟（m668/m671 两轮都没根治）</h4>
     *
     * 火车/雨的位置本来就是 {@code wallNow() % 周期}，是绝对时间的纯函数。m668 引入
     * SceneClockPolicy 想用"暂停期间冻结"消除换页后的位置跳变，m671 又加持有者计数修
     * 双 view 交错。但真机"负一屏→主页"仍后撤：桌面窗口在负一屏覆盖时变 INVISIBLE，
     * 触发 onWindowVisibilityChanged→stop()→pauseClock() 冻结；负一屏是半透明窗口、其
     * view 未必及时 start，holders 短暂归零 → 时钟冻结，两份 view 相位分叉。
     *
     * 关键事实：切页冻结最多 240ms，火车周期 30s、行程 24s，240ms 内绝无可能跨周期
     * 回绕。m668 担心的"跨 30s 回绕成倒退"在切页场景根本不成立 —— 冻结时钟是过度设计，
     * 反而制造了真机双窗口时序分叉。
     *
     * 改用绝对时间后，两份 view 只要同一时刻取 uptimeMillis，相位天然一致、单调前进，
     * 从根上不可能"后撤"。停帧期间（省 GPU）不画，但时间照走，回来接在当前位置 ——
     * 前进一小步（240ms ≈ 13px）是"继续走"，不是"后撤一大步"，观感自然。
     */
    private long wallNow() { return SystemClock.uptimeMillis(); }

    // ---- 仅烘焙期使用的画笔 ----
    private final Paint bFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path bPath = new Path();

    /** 跨包使用（负一屏 garden/GardenView 也要铺这层），所以是 public。 */
    public NightSceneWallpaper(Context c) {
        this.context = c.getApplicationContext();
        this.density = c.getResources().getDisplayMetrics().density;
        bStroke.setStyle(Paint.Style.STROKE);
        bStroke.setStrokeWidth(1f);
    }

    /**
     * 画一帧。bounds 就是壁纸层当前的可绘区域（全屏）。
     *
     * <p>这个方法每帧都进，所以里面只允许做「比较 + 贴图 + 描边」，
     * 尺寸/昼夜不变时连烘焙分支都不会进。
     */
    public void draw(Canvas cv, Rect bounds) {
        if (!drawTerrain(cv, bounds)) return;
        drawDynamic(cv, bounds);
    }

    /**
     * m654：只画静态地形层（天空/山脊/平原/城镇光），尺寸与昼夜不变时内容恒定。
     * 单独暴露给 {@link SceneBackdropView} 的底层 View，避免与雨/列车一起每帧重画。
     *
     * @return false 表示尺寸无效或地形尚未烘焙
     */
    public boolean drawTerrain(Canvas cv, Rect bounds) {
        int w = bounds.width(), h = bounds.height();
        if (w <= 0 || h <= 0) return false;
        ScenePalette pal = ScenePalette.pick(context);
        ensure(w, h, pal);
        if (terrain == null) return false;
        // ① 静态层：整幅贴到 bounds。半分辨率放大由 FILTER_BITMAP 做，一次调用。
        dst.set(bounds);
        cv.drawBitmap(terrain, null, dst, pImage);
        return true;
    }

    /**
     * m654：只画会动的部分（列车 + 雨），背景透明 —— 供动态层每帧 invalidate。
     * 尺寸/昼夜变化时 ensure 会重烘地形（与静态层共用同一份位图，不翻倍）。
     */
    public void drawDynamic(Canvas cv, Rect bounds) {
        int w = bounds.width(), h = bounds.height();
        if (w <= 0 || h <= 0) return;
        ScenePalette pal = ScenePalette.pick(context);
        ensure(w, h, pal);
        if (terrain == null) return;

        long now = wallNow();
        float dt = lastMs == 0L ? 0f : Math.min(0.05f, (now - lastMs) / 1000f);
        lastMs = now;

        // ② 列车（含湿平原倒影）：只在「在走」的那 24 秒里出现
        drawTrain(cv, bounds, pal, w, h);

        // ④ 雨：三层，每层「尾」一遍「头」一遍
        drawRain(cv, bounds, pal, w, h, dt);
    }

    /** 释放位图。控制器在 destroy 时调用；同一实例之后还能再 draw（会重新烘）。 */
    public void release() {
        if (terrain != null) { terrain.recycle(); terrain = null; }
        if (sprite != null) { sprite.recycle(); sprite = null; }
        if (trainRefl != null) { trainRefl.recycle(); trainRefl = null; }
        for (int d = 0; d < 3; d++) {
            rainShaders[d] = null;
            if (rainTiles[d] != null) { rainTiles[d].recycle(); rainTiles[d] = null; }
        }
        terrainW = -1; terrainH = -1; paletteKey = -1;
    }

    // ------------------------------------------------------------------
    // 尺寸 / 昼夜变化：重新烘焙
    // ------------------------------------------------------------------
    private void ensure(int w, int h, ScenePalette pal) {
        if (terrain != null && terrainW == w && terrainH == h && paletteKey == pal.key) return;
        bakeTerrain(w, h, pal);
        bakeSprite(pal);
        bakeRain(w, h, pal);
        terrainW = w; terrainH = h; paletteKey = pal.key;
        lastMs = 0L;
    }

    private float nextRand() {
        rnd = rnd * 1664525 + 1013904223;
        return ((rnd >>> 8) & 0xFFFFFF) / (float) 0x1000000;
    }

    // ------------------------------------------------------------------
    // 烘焙：天空 / 山脊 / 平原 / 城镇光 / 雾带
    // ------------------------------------------------------------------
    private void bakeTerrain(int w, int h, ScenePalette pal) {
        int bw = Math.max(1, Math.round(w * TERRAIN_SCALE));
        int bh = Math.max(1, Math.round(h * TERRAIN_SCALE));
        if (terrain != null) terrain.recycle();
        terrain = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        Canvas g = new Canvas(terrain);
        float s = bw / (float) w;
        g.scale(s, s);

        final float W = w, H = h, hz = H * HORIZON;

        /*
         * m588（用户「整体显黑，只有山峰区域有点亮度」）：天空由**两档线性渐变**改成
         * **四层天幕**——天顶 / 上中天 / 中天 / 贴地平线霞带 / 地平线，五个停靠点。
         *
         * 为什么两档不行：实测边缘条带剖面 5.0→15.8 是一条斜率恒定的直线（相邻采样
         * 差 1~1.6），人眼看到的是"一块平的黑"，只剩山脊和雾带两处亮。拆档之后每层
         * ΔL 5.5~7，天空有了可读的层次，山脊也不再是唯一的亮处。
         */
        bFill.setShader(new LinearGradient(0f, 0f, 0f, hz,
                new int[]{pal.skyTop, pal.skyUpper, pal.skyMid, pal.skyNear, pal.skyLow},
                new float[]{0f, 0.34f, 0.64f, 0.87f, 1f}, Shader.TileMode.CLAMP));
        g.drawRect(0f, 0f, W, hz + 2f, bFill);
        bFill.setShader(null);

        /*
         * m589：白天的日晕。站点没有日景，这是按"天光从哪来"补的一层方向感——
         * 地平线偏右一团极淡暖白（0.62W），左边再压一层更弱的做空气透视。
         * 夜间 pal.sun = 0，glow() 第一行就 return，一次 shader 都不建。
         */
        glow(g, 0.62f * W, hz, 0.46f * W, 110f * density, pal.sun);
        glow(g, 0.34f * W, hz, 0.30f * W, 74f * density,
                (pal.sun & 0x00FFFFFF) | (((pal.sun >>> 24) / 2) << 24));

        // 城镇暖光：先画在山脊之前，脊线压上去才有「光从山后透出来」的层次
        glow(g, 0.36f * W, hz, 0.30f * W, 84f * density, pal.townGlow);
        glow(g, 0.85f * W, hz, 0.15f * W, 52f * density, pal.townGlowSoft);

        /*
         * m584：第三层「远山」。站点只有两层脊，但它的天更暗、对比更硬，两层就够；
         * 我们把夜色调亮一档之后层次被压平了，所以要一层更远、更淡、几乎融进天光的
         * 山影来撑空气透视。顶色用远脊底、底色直接用天底 —— 让它自然化进天空，
         * 只在脊线那一条留一点亮边。
         */
        ridge(g, noise(7), 520f, 6f, 40f, hz, W,
                pal.ridgeFarBot, pal.skyLow, (pal.ridgeFarRim & 0x00FFFFFF) | 0x0B000000);

        // 远脊（更淡、更高、脊线更弱）
        ridge(g, noise(11), 320f, 4f, 58f, hz, W,
                pal.ridgeFarTop, pal.ridgeFarBot, pal.ridgeFarRim);
        // 山脊上再压一层淡光：站点在这里重复了一次 glow，雾气被照亮的感觉靠它
        glow(g, 0.36f * W, hz, 0.24f * W, 50f * density, pal.townGlowSoft);
        // 近脊（更暗、更矮、脊线更实）
        ridge(g, noise(29), 190f, 1f, 22f, hz, W,
                pal.ridgeNearTop, pal.ridgeNearBot, pal.ridgeNearRim);

        /*
         * m588：平原 3 段 → 4 段。加一层贴地平线的「湿霾」（受天光，L≈26），
         * 再 0.10 → 0.42 → 1.0 一路压到近景 L≈9；第一段不再直接掉到 13，
         * 地面因此有三层明暗，而不是"一块黑 + 一条雾带"。
         */
        bFill.setShader(new LinearGradient(0f, hz, 0f, H,
                new int[]{pal.plainHaze, pal.plainTop, pal.plainMid, pal.plainBot},
                new float[]{0f, 0.33f, 0.66f, 1f}, Shader.TileMode.CLAMP));
        g.drawRect(0f, hz, W, H, bFill);
        bFill.setShader(null);

        /*
         * m585（用户「空中的雾拉，效果更差」）：m584 的贴脊雾带撤掉。
         *
         * 那一版沿山脊上下各偏半截围成多边形，本意让雾跟着山走；叠加 5 条风线后
         * 整片空中都是横向拉丝，比一条干净的水平雾带更糟。现在只在地平线上压一条
         * **很窄**的湿雾（上下各几 dp），风线整组删除。
         */
        bFill.setShader(new LinearGradient(0f, hz - 3f * density, 0f, hz + 9f * density,
                new int[]{pal.mist & 0x00FFFFFF, pal.mist, pal.mist & 0x00FFFFFF},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        g.drawRect(0f, hz - 3f * density, W, hz + 9f * density, bFill);
        bFill.setShader(null);

        /*
         * m583：地平线 1px 亮线。天空与平原原来是两块色直接叠在一起，
         * 加一条极淡的接缝，「天与地"这件事才成立（站点截图里也有这道亮边）。
         */
        bStroke.setColor((pal.mist & 0x00FFFFFF) | 0x2E000000);
        bStroke.setStrokeWidth(1f);
        g.drawLine(0f, hz, W, hz, bStroke);
    }

    /** 一团椭圆径向光。日景城镇灯关掉时 alpha=0，这里直接返回，不建 shader。 */
    private void glow(Canvas g, float cx, float cy, float rx, float ry, int color) {
        if ((color >>> 24) == 0) return;
        float r = Math.max(1f, rx);
        int save = g.save();
        g.translate(cx, cy);
        g.scale(1f, Math.max(0.01f, ry / rx));
        bGlow.setShader(new RadialGradient(0f, 0f, r, color, color & 0x00FFFFFF,
                Shader.TileMode.CLAMP));
        g.drawCircle(0f, 0f, r, bGlow);
        g.restoreToCount(save);
        bGlow.setShader(null);
    }

    /** 一层山脊：噪声轮廓填充成渐变，再单独描一条 1px 脊线（雾里能看见轮廓就靠它）。 */
    private void ridge(Canvas g, float[] n, float scale, float base, float amp, float hz,
                       float W, int top, int bottom, int rim) {
        // m584：全分辨率下 3px 步长的折角看得出来，收到 2px；描边同时加粗到 1.5，
        // 站点那条 1px 脊线是画在 dpr 2 的画布上，换算过来就是这个粗细。
        final float step = 2f;
        bPath.reset();
        bPath.moveTo(0f, hz + 2f);
        for (float x = 0f; x <= W + step; x += step) {
            bPath.lineTo(x, hz - base - amp * fbm(n, x / scale));
        }
        bPath.lineTo(W, hz + 2f);
        bPath.close();
        bFill.setShader(new LinearGradient(0f, hz - base - amp, 0f, hz, top, bottom,
                Shader.TileMode.CLAMP));
        g.drawPath(bPath, bFill);
        bFill.setShader(null);

        bPath.reset();
        boolean first = true;
        for (float x = 0f; x <= W + step; x += step) {
            float y = hz - base - amp * fbm(n, x / scale);
            if (first) { bPath.moveTo(x, y); first = false; } else bPath.lineTo(x, y);
        }
        bStroke.setColor(rim);
        bStroke.setStrokeWidth(1.5f);
        g.drawPath(bPath, bStroke);
    }

    /**
     * 种子噪声表。站点用 LCG 生成 512 个定值保证「每次访问山脉形状一致」；
     * 这里同理——壁纸不能每次开机换一座山。
     */
    private static float[] noise(int seed) {
        float[] v = new float[512];
        int x = seed >>> 0;
        if (x == 0) x = 1;
        for (int i = 0; i < 512; i++) {
            x = x * 1664525 + 1013904223;
            v[i] = ((x >>> 8) & 0xFFFFFF) / (float) 0x1000000;
        }
        return v;
    }

    /** 三倍频噪声，权重 0.6/0.28/0.12，站点原式。 */
    private static float fbm(float[] n, float t) {
        return at(n, t) * 0.6f + at(n, t * 2.1f + 17f) * 0.28f + at(n, t * 4.3f + 41f) * 0.12f;
    }

    private static float at(float[] n, float t) {
        int i = (int) Math.floor(t);
        float fr = t - i;
        float u = fr * fr * (3f - 2f * fr);          // smoothstep，避免脊线出现折角
        float a = n[i & 511], b = n[(i + 1) & 511];
        return a + (b - a) * u;
    }

    // ------------------------------------------------------------------
    // 烘焙：列车小图（6 节车厢 × 5 扇窗 = 30 扇，照站点窗位算法）
    // ------------------------------------------------------------------
    private void bakeSprite(ScenePalette pal) {
        if (sprite != null) sprite.recycle();
        int pad = Math.round(TRAIN_PAD_DP * density * SPRITE_SCALE);
        int len = Math.round(TRAIN_LEN_DP * density * SPRITE_SCALE);
        int hgt = Math.round(TRAIN_H_DP * density * SPRITE_SCALE);
        sprite = Bitmap.createBitmap(Math.max(1, len + pad * 2), Math.max(1, hgt),
                Bitmap.Config.ARGB_8888);
        Canvas g = new Canvas(sprite);

        // 车顶光晕：远处车灯被雾气散开的样子
        glow(g, pad + len / 2f, pad + 5f * density * SPRITE_SCALE,
                len * 0.75f, 18f * density * SPRITE_SCALE, pal.trainGlow);

        // 车体：一条压得很低的暗带，宽 5
        bFill.setShader(null);
        bFill.setColor(pal.trainBody);
        g.drawRect(pad - 2f * density * SPRITE_SCALE, pad - density * SPRITE_SCALE,
                pad + len + 2f * density * SPRITE_SCALE, pad + 4f * density * SPRITE_SCALE, bFill);

        /*
         * m584：列车在湿平原上的倒影。站点把「车灯映在湿地面」当成列车的第二半，
         * 少了它车就像贴在纸上。这里烘一张 24dp 高的暖光图（一次），绘制期只是
         * 跟着车位移 drawBitmap，不建 shader、不分配。
         */
        int rw = Math.max(1, Math.round(len * 0.92f));
        int rh = Math.max(1, Math.round(24f * density));
        if (trainRefl != null) trainRefl.recycle();
        trainRefl = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888);
        Canvas rg = new Canvas(trainRefl);
        bGlow.setShader(new RadialGradient(rw * 0.5f, 0f,
                Math.max(rw * 0.45f, rh * 2.4f), pal.trainGlow,
                pal.trainGlow & 0x00FFFFFF, Shader.TileMode.CLAMP));
        rg.drawRect(0f, 0f, rw, rh, bGlow);
        bGlow.setShader(null);

        for (int car = 0; car < 6; car++) {
            for (int k = 0; k < 5; k++) {
                int idx = car * 5 + k;
                // 站点窗位：car×29 + k×5，亮灭按 %9/%13 打散（9 和 13 互质，分布看不出周期），
                // 颜色按 %4 分出深浅两种暖光 —— 抄这三个模数是为了让车窗"像有人住"。
                float wx = pad + (car * 29f + k * 5f) * density * SPRITE_SCALE;
                float wy = pad;
                float ww = 3f * density * SPRITE_SCALE, wh = 2f * density * SPRITE_SCALE;
                boolean lit = idx % 9 != 4 && idx % 13 != 7;
                bFill.setColor(lit ? (idx % 4 == 1 ? pal.trainWinWarm : pal.trainWinLit) : pal.trainWinDead);
                g.drawRect(wx, wy, wx + ww, wy + wh, bFill);
            }
        }
    }

    // ------------------------------------------------------------------
    // 每帧：列车
    // ------------------------------------------------------------------
    private void drawTrain(Canvas cv, Rect bounds, ScenePalette pal, int w, int h) {
        if (sprite == null || sprite.isRecycled()) return;
        long life = wallNow() % TRAIN_PERIOD_MS;
        // m681：行程覆盖整个周期，不再有空档 return —— 周期边界两侧靠 fade 归零衔接。

        float p = life / (float) TRAIN_TRAVEL_MS;
        float lenPx = TRAIN_LEN_DP * density * SPRITE_SCALE;
        float padPx = TRAIN_PAD_DP * density * SPRITE_SCALE;
        float x = -lenPx + p * (w + lenPx);
        // 两端各 12% 行程淡入淡出：不然车会凭空出现在画面边上
        float fade = Math.min(1f, Math.min(p * 12f, (1f - p) * 12f));
        /*
         * m583：列车是这一幕的签名，经过时让地平线那圈暖光跟着亮一度（end 淡出时回落）。
         * 只在列车在途时画 1 次 drawRect，空档期一次都不进。
         */
        pLight.setColor(pal.trainGlow);
        pLight.setAlpha((int) (255f * 0.055f * fade));
        cv.drawRect(bounds.left, bounds.top + h * HORIZON - 34f * density,
                bounds.right, bounds.top + h * HORIZON + 14f * density, pLight);

        float top = h * HORIZON - 4f * density * SPRITE_SCALE - padPx;
        /*
         * m657：火车不流畅的根因之一是 Math.round 把每帧位置取整成整数像素
         * （12fps 下每帧本来只走 5~6px，取整后变成 5/6px 交替的台阶）。
         * 改成 canvas.translate 浮点平移 + FILTER_BITMAP，车体与倒影都按子像素走，
         * 配合 SceneBackdropView 的 vsync 帧回调，慢速横移不再一格一格跳。
         */
        float l = bounds.left + x - padPx;
        float t = bounds.top + top;
        if (trainRefl != null && !trainRefl.isRecycled()) {
            float rl = l + padPx;
            float rt = t + sprite.getHeight() - padPx * 0.55f;
            pTrain.setAlpha((int) (255f * 0.42f * fade));
            cv.save();
            cv.translate(rl, rt);
            cv.drawBitmap(trainRefl, 0f, 0f, pTrain);
            cv.restore();
        }
        pTrain.setAlpha((int) (255f * (0.90f + 0.10f * fade)));
        cv.save();
        cv.translate(l, t);
        cv.drawBitmap(sprite, 0f, 0f, pTrain);
        cv.restore();
        pTrain.setAlpha(255);
    }

    // ------------------------------------------------------------------
    // m657：预烘三层无缝雨纹瓦片（烘焙期一次，绘制期每层一次 drawRect）
    // ------------------------------------------------------------------

    /**
     * 烘焙雨纹瓦片：把原来的逐颗雨丝按屏幕颗数折算到 384×384 瓦片里，
     * 每条雨丝在九宫格偏移各画一遍，保证 REPEAT 平铺时跨边界连续。
     *
     * <p>烘焙期允许分配 Paint/Canvas/Shader；运行期 drawRain 不再建 Path、
     * 不再逐颗更新，也不产生新对象。
     */
    private void bakeRain(int w, int h, ScenePalette pal) {
        int total = Math.max(56, Math.min(320, w * h / 10000));
        int c0 = Math.round(total * 0.50f);
        int c1 = Math.round(total * 0.32f);
        int c2 = Math.max(1, total - c0 - c1);
        int[] perDepth = {c0, c1, c2};
        float areaRatio = (RAIN_TILE * (float) RAIN_TILE) / Math.max(1f, w * (float) h);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        for (int d = 0; d < 3; d++) {
            if (rainTiles[d] != null) rainTiles[d].recycle();
            rainTiles[d] = Bitmap.createBitmap(RAIN_TILE, RAIN_TILE, Bitmap.Config.ARGB_8888);
            Canvas g = new Canvas(rainTiles[d]);
            int cnt = Math.max(1, Math.round(perDepth[d] * areaRatio));
            float len = LEN[d];
            int baseColor = pal.rain;
            int headAlpha = Math.round(255f * Math.min(1f, ALPHA[d] * 1.15f));
            int tailAlpha = Math.round(headAlpha * 0.45f / 1.15f);
            p.setStrokeWidth(WIDTH[d]);
            for (int i = 0; i < cnt; i++) {
                float x = nextRand() * RAIN_TILE;
                float y = nextRand() * RAIN_TILE;
                float mx = x - SLANT * len * 0.45f, my = y - len * 0.45f;
                float ex = x - SLANT * len, ey = y - len;
                // 九宫格平铺，保证雨丝跨瓦片边界时无缝衔接
                for (int oy = -1; oy <= 1; oy++) {
                    for (int ox = -1; ox <= 1; ox++) {
                        float sx = ox * RAIN_TILE, sy = oy * RAIN_TILE;
                        p.setColor((baseColor & 0x00FFFFFF) | (tailAlpha << 24));
                        g.drawLine(x + sx, y + sy, mx + sx, my + sy, p);
                        p.setColor((baseColor & 0x00FFFFFF) | (headAlpha << 24));
                        g.drawLine(mx + sx, my + sy, ex + sx, ey + sy, p);
                    }
                }
            }
            rainShaders[d] = new BitmapShader(rainTiles[d], Shader.TileMode.REPEAT,
                    Shader.TileMode.REPEAT);
        }
    }

    // ------------------------------------------------------------------
    // 每帧：雨（三层无缝瓦片，各一次 drawRect；BitmapShader REPEAT）
    // ------------------------------------------------------------------
    private void drawRain(Canvas cv, Rect bounds, ScenePalette pal, int w, int h, float dt) {
        long now = wallNow();
        for (int d = 0; d < 3; d++) {
            BitmapShader sh = rainShaders[d];
            if (sh == null || rainTiles[d] == null || rainTiles[d].isRecycled()) continue;
            /*
             * m657：用绝对时间算相位，掉帧不会让雨忽快忽慢（旧 dt 钳 0.05s 会在
             * 主线程卡顿时把雨整体拖慢）。y 与 x 分别按各自周期取模，数值始终在
             * 瓦片尺寸内，避免 float 长时间累积误差。
             */
            long periodY = Math.max(1L, Math.round(RAIN_TILE * 1000f / SPEED[d]));
            long periodX = Math.max(1L, Math.round(RAIN_TILE * 1000f / (SPEED[d] * SLANT)));
            float ty = ((now % periodY) / (float) periodY) * RAIN_TILE;
            float tx = ((now % periodX) / (float) periodX) * RAIN_TILE;
            pRainTile.setShader(sh);
            pRainTile.setAlpha((int) (255f * Math.min(1f, ALPHA[d] * 1.15f * pal.rainScale)));
            cv.save();
            cv.translate(tx, ty);
            cv.drawRect(bounds.left - tx, bounds.top - ty,
                    bounds.right - tx, bounds.bottom - ty, pRainTile);
            cv.restore();
        }
        pRainTile.setAlpha(255);
    }

}