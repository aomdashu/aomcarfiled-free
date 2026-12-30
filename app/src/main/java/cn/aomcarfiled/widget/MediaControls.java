package cn.aomcarfiled.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.MotionEvent;

import cn.aomcarfiled.data.MediaBridge;
import cn.aomcarfiled.ui.Ui;

/**
 * 播放控件：上一首 / 播放暂停 / 下一首 + 顶部进度条。
 *
 * 进度条在控件行顶部（2026-11-04 用户要求）：轨道 2dp 淡色 + 亮色已播段，
 * 点轨道任意位置跳到对应位置。按钮整体沉到进度条下方 —— 三个键是触摸目标，
 * 不能被进度条挤。
 *
 * 进度用 nowPosition() 外推而不是轮询值：轮询 2s 一次，直接读会每 2s 跳一格。
 * 播放中每秒重绘一次（Ticker 1s 心跳，只在 duration>0 时 invalidate），
 * 和歌词滚动同一个技巧。暂停时不动。
 *
 * 只画三个键而不画"音量""循环""随机"：车机上音量有方向盘和实体旋钮，
 * 循环随机是播放器自己的事。多画的每一个键都要占 40dp 的命中面积，
 * 在 230dp 宽的卡上，三个键已经是手指能分清的极限。
 *
 * 图标全部 Canvas 手绘（项目约定：车机 ROM 常缺字形，用字体符号会画成豆腐块）。
 */
public class MediaControls extends WidgetView {

    private static final int PREV = 0;
    private static final int MID = 1;
    private static final int NEXT = 2;

    private final Paint pIcon;
    private final Paint pSkip;
    private final Paint pIconDim;
    private final Paint pIconOff;
    private final Paint pMidBg;
    /** m331：画在主题色实心底上的图标（前景色，按亮度自动选）。 */
    private final Paint pIconOnAccent;
    /*
     * m342：三键图标改用 vector 资源渲染的位图。
     *
     * 用户反馈「使用图形吧」—— 之前手算圆角的几何调了两次都不对（m340 太圆、
     * m341 才勉强对），直接用原 vector 就不会有这个问题。
     *
     * 用懒加载：首次绘制时解析资源，之后走 MediaIconCache 的位图缓存。
     * 拿不到资源（null）时回退到自绘几何，保证不会画不出东西。
     */
    private android.graphics.Bitmap[] iconRes;
    private int iconResSize;
    private int iconResColor;

    /** m331：播放键那颗的主题色实心底。 */
    private final Paint pMidAccent;
    /**
     * m336：播放键的渐变底（用户给的原型是 135° 线性渐变，从主题色提亮到压暗）。
     *
     * <p>用 {@link LinearGradient} 而不是每帧算颜色：Shader 建一次、换主题时重建，
     * 绘制期零分配（2G 机红线）。
     */
    private final Paint pMidGrad;
    /**
     * m336：播放键顶部那圈 1dp 微高光描边（原型 `#4DFFFFFF`），用来消掉纯色圆的塑料感。
     */
    private final Paint pMidRim;
    /** m336：渐变用的 Shader 缓存；主题色/尺寸变了才重建。 */
    private android.graphics.Shader midShader;
    private int midShaderColor = 0;
    private float midShaderR = -1f;
    private final Paint pTrack;
    private final Paint pBar;
    private final Path path = new Path();

    /** 进度条厚度（顶部那条，2026-11-04 恢复）。 */
    private static final int PROG_DP = 3;

    /** 进度条左右留白。画和点用同一个数，否则点得到的位置和看到的轨道对不上。 */
    private static final int PROG_INSET_DP = 14;

    /*
     * ---------------------------------------------------------------- m352
     * 控件行内部四段间距（dp），全部**显式定义**，不再由 progPad 派生。
     *
     * <h4>为什么要重做这套几何</h4>
     *
     * 旧口径只有一条 `progPad = PROG_DP + 4 = 7dp`，进度条要么在顶部、要么在
     * 底部，键区拿剩下的 h - 7。三处间距都不是独立可控的：
     *
     *   顶部档  轨道落点 y = 7 - 1.5 = 5.5，距上沿只有 5.5dp；
     *           键顶 8.4 → 轨道到键顶仅 2.9dp（和上留白几乎相等，看着挤）
     *   底部档  轨道贴底：距容器底边 2.5dp，距键底 5.9dp
     *
     * 用户「进度条移到三键上方，优化内部间隔使视觉上更均匀紧凑」——
     * 位置好改，难的是"均匀"：一条派生值同时决定三处，怎么调都会有一处偏。
     * 所以拆成四个独立常量，顺序即自上而下：
     *
     * <pre>
     *   ┌──────────────────────┐
     *   │  PROG_TOP_GAP   4dp  │  ← 轨道上留白
     *   │  ─── 轨道 3dp ───    │
     *   │  PROG_KEY_GAP  11dp  │  ← 轨道下沿到键顶（含轨道半厚）
     *   │  三键区（键区高）     │
     *   │  KEY_BOTTOM_GAP 4dp  │  ← 键底到行底
     *   └──────────────────────┘
     * </pre>
     *
     * <h4>为什么控件行要加高到 46dp</h4>
     *
     * 42dp 里塞进"上留白4 + 轨道3 + 轨道到键11 + 键区 + 下留白4"后，
     * 键区只剩 20dp、半径 9.2dp（原来 16.1），按钮肉眼可见地缩小。
     * 用户选择「保住按钮尺寸，控件行加高」，于是行高 42 → 46dp：
     * 多出的 4dp 正好补回键区，半径维持 16.1dp 不变。
     *
     * 代价是大卡/歌词模式的控件行多占 4dp —— 由 applyFull / applyLyric 的
     * 布局参数同步给出（CONTROLS_ROW_DP），不从封面或歌词里硬挤。
     */
    /*
     * 四段间距的**真值**在 data/MediaControlsGeometry（纯 Java，可离线断言）。
     * 这里只做转发，不重复定义数字 —— 否则文档说的和代码写的会漂移。
     */
    private static final int PROG_TOP_GAP_DP =
            cn.aomcarfiled.data.MediaControlsGeometry.TOP_GAP_DP;
    private static final int KEY_BOTTOM_GAP_DP =
            cn.aomcarfiled.data.MediaControlsGeometry.BOTTOM_GAP_DP;
    private static final int PROG_TO_KEY_GAP_DP =
            cn.aomcarfiled.data.MediaControlsGeometry.TO_KEY_GAP_DP;

    private int pressed = -1;
    private boolean compact;
    private boolean coverPriority;
    /**
     * m319 遗留开关：曾经用来把进度条画在三键**下方**。
     *
     * <h4>m352 起它不再改变几何</h4>
     *
     * 用户「将音乐进度条移动到三键控件的上方」——进度条现在恒在键上方，
     * 这个开关已无第二种形态可切。保留 setter 只是为了不动调用方
     * （{@code MediaCard} 的 applyFull / applyLyric 仍在调），
     * 内部仅清一次按下态，避免切换瞬间残留高亮。
     *
     * <p>如果将来还要"上下可切"，正确做法是把 m352 那套四段间距
     * （PROG_TOP_GAP / PROG_TO_KEY_GAP / KEY_BOTTOM_GAP）做成镜像，
     * 而不是回到旧的 {@code h - half - 1} 单点定位 —— 那条式子没法保证
     * 底部留白与顶部对称。
     */
    private boolean progAtBottom;

    public void setProgAtBottom(boolean on) {
        if (progAtBottom == on) return;
        progAtBottom = on;
        pressed = -1;
        invalidate();
    }

    /**
     * m375（用户「歌词模式底部进度条横跨整宽，且不能与内部进度条重复」）：
     * 关掉控件组自己的那条进度，把进度条完全交给外部独立的 {@code MediaSeekBar}。
     *
     * <h4>为什么不能复用 compact</h4>
     *
     * {@code compact} 确实能让 {@link #progPad()} 返回 0（进度不占位），
     * 但它同时会把 {@link #keyX(int)} 改成"三键三等分铺满整宽"：
     *
     * <pre>
     *   compact = true   → keyX(i) = w * (i*2+1) / 6   // 铺开
     *   compact = false  → keyX(i) = w/2 ± keyGap()    // 居中固定间隔
     * </pre>
     *
     * 而歌词模式要的是「进度条横跨整宽」+「三键仍收在最右」——一个要
     * compact 的效果（无内部进度），另一个要非 compact 的效果（键位算法）。
     * 两个诉求正交，必须拆成独立开关。
     *
     * <p>默认 true：普通大卡仍然用内部那条进度，行为不变。
     */
    private boolean showProg = true;

    /** 是否绘制/响应控件组内部的进度条。歌词模式需要关掉，交给外部 seek。 */
    public void setShowProg(boolean on) {
        if (showProg == on) return;
        showProg = on;
        pressed = -1;
        invalidate();
    }

    /** 紧凑档先让进度退场，按可用宽度均分按键，绘制与命中一起限幅。 */
    public void setCompact(boolean on) {
        if (compact == on) return;
        compact = on;
        pressed = -1;
        invalidate();
    }

    /** 极窄紧凑卡用封面占上一首的位置，控件区只负责播放与下一首。 */
    public void setCoverPriority(boolean on) {
        if (coverPriority == on) return;
        coverPriority = on;
        pressed = -1;
        invalidate();
    }

    private final MediaBridge.Listener listener = new MediaBridge.Listener() {
        @Override
        public void onMediaChanged(MediaBridge.State s) {
            invalidate();
        }
    };

    public MediaControls(Context c) {
        super(c);
        /*
         * m343：把 Context 登记给 MediaIconCache，供静态工具 TransportGlyph
         * （负一屏音乐卡 / Dock 底栏共用）取图标资源。内部只保留 Application 级
         * 引用，不会因为 Activity 销毁而泄漏。
         *
         * 放这里是因为 MediaControls 是本包内第一个被创建的媒体视图，
         * 早于负一屏与 Dock 的绘制。
         */
        MediaIconCache.attach(c);
        /*
         * m327：构造器只建 Paint 与样式，**不设颜色**。
         *
         * Ui.ACCENT / Ui.TEXT / Ui.TEXT_FAINT / Ui.nightPalette 全是可变静态，
         * Ui.applyTheme 在 Activity 创建之后才刷新。原来在这里 setColor 一次，
         * 用户换主题或切昼夜后，三键与进度条全部停在旧色上 —— 这正是
         * 「昼夜模式下的组件效果不跟随」的核心原因。颜色统一在
         * {@link #applyColors()} 里逐帧取当前值（只读静态 int，无分配）。
         */
        pIcon = new Paint(Paint.ANTI_ALIAS_FLAG);
        pIcon.setStyle(Paint.Style.FILL);
        pSkip = new Paint(pIcon);
        pIconDim = new Paint(pIcon);
        pIconOff = new Paint(pIcon);
        pMidBg = new Paint(Paint.ANTI_ALIAS_FLAG);
        pIconOnAccent = new Paint(Paint.ANTI_ALIAS_FLAG);
        pIconOnAccent.setStyle(Paint.Style.FILL);
        pMidAccent = new Paint(Paint.ANTI_ALIAS_FLAG);
        pMidAccent.setStyle(Paint.Style.FILL);
        pMidGrad = new Paint(Paint.ANTI_ALIAS_FLAG);
        pMidGrad.setStyle(Paint.Style.FILL);
        pMidRim = new Paint(Paint.ANTI_ALIAS_FLAG);
        pMidRim.setStyle(Paint.Style.STROKE);
        pTrack = new Paint(Paint.ANTI_ALIAS_FLAG);
        pTrack.setStyle(Paint.Style.STROKE);
        pTrack.setStrokeCap(Paint.Cap.ROUND);
        pBar = new Paint(Paint.ANTI_ALIAS_FLAG);
        pBar.setStyle(Paint.Style.STROKE);
        pBar.setStrokeCap(Paint.Cap.ROUND);
        applyColors();
    }

    /**
     * m327：把当前主题色贴到各支 Paint 上（onDraw 每帧调用）。
     *
     * <p>集中一处而不是散在各绘制分支里：颜色一旦分散，新增一支 Paint 时
     * 很容易漏掉「跟随主题」这件事 —— 本批修的就是这个漏。
     */
    private void applyColors() {
        /*
         * m331：播放键改为「主题色实心底 + 自动前景色」（用户选定，对齐原型
         * play-blob-btn）。此前是无底色 + 主题色图标，选琥珀黄/纯白时图标在
         * 浅卡上几乎看不见。前景色由 Ui.onAccent() 按亮度推，自定义色也覆盖。
         */
        pIcon.setColor(Ui.ACCENT);          // 通用主题色图标（切歌键等仍未加底板）
        pIconOnAccent.setColor(Ui.onAccent());  // 画在实心底上的图标
        // 切歌键用中性色，播放键继续保留主题色。
        pSkip.setColor(Ui.nightPalette() ? 0xFFF0F0F0 : 0xFF000000);
        pIconDim.setColor(Ui.alpha(Ui.ACCENT, 0.75f));
        pIconOff.setColor(Ui.ink(Ui.TEXT_FAINT, 0.55f, 0.80f));
        pMidBg.setColor(Ui.alpha(Ui.TEXT, 0.08f));
        pTrack.setColor(Ui.alpha(Ui.TEXT_FAINT, 0.50f));
        pBar.setColor(Ui.ACCENT);
    }

    @Override
    public String id() {
        return "media_ctl";
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        MediaBridge.addListener(listener);
    }

    @Override
    protected void onDetachedFromWindow() {
        MediaBridge.removeListener(listener);
        super.onDetachedFromWindow();
    }

    @Override
    public void onTick(long nowElapsed) {
        MediaBridge.poll(getContext());
        // 进度条要跟播放走：有曲目时长时每秒重画，暂停时不动
        MediaBridge.State st = MediaBridge.state();
        if (st.available && st.duration > 0) invalidate();
    }

    // ---- 几何 ----

    /**
     * 进度条占位（顶部 3dp 轨道 + 上下各 2dp 留白 = 7dp）。
     *
     * 无条件占位（只要行高够）：有曲目时轨道画在这条里，没曲目时是空的。
     * 不占位的话按钮会在"有音乐/没音乐"两种状态之间上下跳 —— 同一张卡
     * 拖动时按钮跳来跳去比一条空轨道更糟。超小行（<36dp，tiny 档）不占位：
     * 30dp 里再让 7dp 给一条看不见的轨道，三个键就太小了。
     */
    private float progPad() {
        /*
         * m375：showProg 关掉时**不占位**，理由与 compact 那句相同 ——
         * 歌词模式里进度条由外部独立的 MediaSeekBar 承担，控件组若还留着
         * 15dp 的空轨道，三键就会被顶窄，白白浪费底行高度。
         */
        if (compact || !showProg) return 0;
        Context c = getContext();
        /*
         * m352：进度条区高度 = 上留白 + 轨道 + 到键的缝。
         *
         * 旧口径是 PROG_DP + 4 = 7dp 一条派生值。现在三段各自独立，
         * 这里只是把它们加起来，供 keyArea()/trackY() 共用 —— 仍是"一个来源"，
         * 但每一段都可单独调，不会动一个牵连另外两个。
         *
         * 行高 < 36dp（tiny 档）不占位：那种高度里再让 15dp 给轨道，
         * 三个键会小到按不中。
         */
        if (h < Ui.dpf(c, 36)) return 0f;
        return Ui.dpf(c, PROG_TOP_GAP_DP + PROG_DP + PROG_TO_KEY_GAP_DP);
    }

    /**
     * 按钮区高度 = 控件行高 - 进度条区 - 底部留白。
     *
     * 按钮半径必须按它算，不能按整行 h 算：46dp 的控件行让出 18dp 进度区
     * 和 4dp 底留白后只剩 24dp，仍按 h*0.46 取半径的话圆心在下半、半径 21，
     * 下缘会超出控件行底。
     */
    /**
     * 按钮区高度 = 控件行高 − 进度条区 − 底部留白。
     *
     * <h4>compact 为什么省掉底部留白</h4>
     *
     * 中卡/小卡（compact）里进度条走外部独立 seek、不在控件组内部，
     * 那一行高度本来就紧张，再扣 4dp 会把按键压小、按不中。
     */
    private float keyArea() {
        /*
         * m418：compact 仍扣 0 —— 这个值的职责是"给按键多大画布"，
         * 小卡丢了底部留白才有 112px 画布把按键撑到 42px 半径。
         * 「贴底」不走这里，走 {@link #centerY()} 的 compact 分支。
         */
        float bottom = compact ? 0f : Ui.dpf(getContext(), KEY_BOTTOM_GAP_DP);
        return Math.max(1f, h - progPad() - bottom);
    }
    /**
     * 按钮行中心线。
     *
     * m352：进度条**恒在三键上方**（用户「将音乐进度条移动到三键控件的上方」），
     * 所以中心线只有一种算法：进度条区之下、键区之内居中。
     *
     * 旧实现有 progAtBottom 分支（键上移、进度贴底），现在那个分支在几何上
     * 已经没有位置了 —— 进度条永远在上，键永远在下。
     */
    /**
     * 按钮行中心线 —— **三键贴底的唯一出口**（m418）。
     *
     * <h4>用户要求</h4>
     *
     * <blockquote>「小卡状态下，三键要始终位移底端，保持和大卡的相同统一」</blockquote>
     *
     * <h4>两档原来的差异（实测）</h4>
     *
     * <pre>
     *   大卡 容器 613..705（92px）：centerY = 0 + 85/2 = 42.5
     *        墨迹 = 613+42.5±42 → 下缘 697.5 → 距卡底 7.5px
     *
     *   小卡 容器 589..701（112px）：centerY = 0 + 112/2 = 56
     *        墨迹 = 589+56±42 → 下缘 687   → 距卡底 14px
     * </pre>
     *
     * 小卡的 controls 撑满 strip（112px）比大卡的固定行（92px）高，
     * 「区域内居中」于是把小卡的三键推得离底更远 —— 差 6.5px。
     *
     * <h4>为什么不能在 keyArea 里扣 4dp 解决</h4>
     *
     * 扣了之后小卡 keyArea=105、centerY=52.5，墨迹下缘 683.5，距卡底 17.5px，
     * **比原来还远**。因为 centerY 是「在 keyArea 内居中」，扣底部留白
     * 只会把整块往上推，方向正好相反。
     *
     * <h4>正确做法：compact 直接按卡底对齐</h4>
     *
     * 把圆心放在「卡底 − BOTTOM_GAP_DP − 半径」，墨迹下缘到卡底的距离
     * 就**恒等于 4dp 留白**，与大卡完全一致。
     *
     * 半径取 {@link #touchR()}（与绘制同一口径）—— 画多大就摆多高，
     * 不能另算一套，否则又会分叉。
     *
     * {@code Math.max(r, ...)} 兜底：极矮卡里 h 可能小于 2r，
     * 那时优先保证按键完整（最高处 = r），宁可贴边也不裁掉半颗键。
     */
    private float centerY() {
        if (compact) {
            float r = touchR();
            float out = Math.max(r, h - Ui.dpf(getContext(), KEY_BOTTOM_GAP_DP) - r);
            return out;
        }
        return progPad() + keyArea() / 2f;
    }

    /** 进度条轨道的 y：贴在上留白的下缘（= 上留白 + 轨道半厚）。 */
    private float trackY() {
        float half = Ui.dpf(getContext(), PROG_DP) / 2f;
        return Ui.dpf(getContext(), PROG_TOP_GAP_DP) + half;
    }

    /**
     * 键心距（2026-11-03 用户拍板"居中固定间隔"）：三键以卡片中线为轴、
     * 间隔不随卡宽变。原来按 0.30/0.50/0.70 比例铺开，卡一宽按钮就稀稀
     * 拉拉，和居中的封面也对不上轴。固定 52dp —— 42dp 高的控件行里，
     * 相邻两键圆缘之间还剩 ~12dp，手指分得清；卡特别窄时按可用宽收，
     * 保住命中区不重叠。
     */
    private float keyGap() {
        Context c = getContext();
        return Math.min(Ui.dpf(c, 52),
                Math.max(Ui.dpf(c, 36), w / 2f - touchR() - Ui.dpf(c, 2)));
    }

    private float keyX(int which) {
        if (compact) {
            if (coverPriority) return w * (which == MID ? 0.25f : 0.75f);
            return w * (which * 2 + 1) / 6f;
        }
        if (which == PREV) return w / 2f - keyGap();
        if (which == NEXT) return w / 2f + keyGap();
        return w / 2f;
    }

    private float touchR() {
        float radius = Math.min(Ui.dpf(getContext(), 24), keyArea() * 0.55f);
        // 半个均分格再留1dp，两键与三键都不能相互抢命中或伸出控件区。
        return compact ? Math.min(radius,
                Math.max(0f, w / (coverPriority ? 4f : 6f) - Ui.dpf(getContext(), 1))) : radius;
    }

    private int hit(float x, float y) {
        // m753：紧凑三键按整条三等分命中（避免宽卡上 24dp 半径留下大片死区）。
        if (compact && !coverPriority && w > 0) {
            if (x < 0 || x > w) return -1;
            int idx = (int) (x * 3f / w);
            return idx < 0 ? 0 : (idx > 2 ? 2 : idx);
        }
        float best = -1;
        int which = -1;
        for (int i = 0; i < 3; i++) {
            if (compact && coverPriority && i == PREV) continue;
            float d = Math.abs(x - keyX(i));
            if (d < touchR() && (which < 0 || d < best)) {
                best = d;
                which = i;
            }
        }
        return which;
    }

    /** 隐藏的进度不能响应：手指滑出控件上边缘时 y 可能为负，不能误当进度点击。 */
    private boolean seekable() {
        MediaBridge.State st = MediaBridge.state();
        /*
         * m375：showProg 关掉时内部进度不响应触摸 —— 否则那 15dp 的隐形命中区
         * 会吞掉本该落在三键上沿的点击，表现为"按键反应不灵"。
         */
        return showProg && !compact && progPad() > 0 && st.available && st.duration > 0;
    }

    /**
     * 手指 y 是否落在进度条区。
     *
     * m352：进度条恒在三键上方，所以判定恒为 y &lt; progPad()。
     * 旧的 {@code progAtBottom ? y >= keyArea() : ...} 分支随进度条位置统一而删除。
     */
    private boolean inProgArea(float y) {
        if (!seekable()) return false;
        return y < progPad();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                /*
                 * 点在进度条区就不选按键：否则中心键的命中半径（23dp）覆盖了
                 * 整条进度区，按进度条时中间那颗会先亮一下再跳转。
                 */
                if (inProgArea(e.getY())) {
                    pressed = -1;
                    invalidate();
                    return true;
                }
                /* m598：按键自己接管按下 → 撤掉整卡长按拾起（同进度条那条路径）。 */
                cn.aomcarfiled.widget.SlotGrid.cancelPickupFor(this);
                pressed = hit(e.getX(), e.getY());
                invalidate();
                return pressed >= 0;
            case MotionEvent.ACTION_UP: {
                int i = hit(e.getX(), e.getY());
                int old = pressed;
                pressed = -1;
                invalidate();

                // 进度条跳转：轨道上（y 在进度条区）优先于按键
                float x = e.getX();
                float y = e.getY();
                if (inProgArea(y)) {
                    float left = Ui.dpf(getContext(), PROG_INSET_DP);
                    float span = Math.max(1f, w - left * 2f);
                    float f = Math.max(0f, Math.min(1f, (x - left) / span));
                    MediaBridge.seekTo(getContext(),
                            (long) (f * MediaBridge.state().duration));
                    return true;
                }

                if (i >= 0 && i == old) {
                    int action = i == PREV ? MediaBridge.PREV
                            : i == NEXT ? MediaBridge.NEXT : MediaBridge.TOGGLE;
                    /*
                     * m126：与负一屏音乐组件共用同一条下发兜底链（见
                     * MediaWidget.transportOrLaunch）—— 两处读同一份 MediaBridge
                     * 状态、走同一套「下发 → 拉来源 → 三级兜底」，不再各写一份。
                     */
                    MediaWidget.transportOrLaunch(getContext(), action);
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                pressed = -1;
                invalidate();
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }

    @Override
    protected void onDraw(Canvas cv) {
        if (w <= 0 || h <= 0) return;
        MediaBridge.State st = MediaBridge.state();
        Context c = getContext();
        // m327：颜色逐帧对齐当前主题（构造器不再设色，理由见 applyColors）。
        applyColors();

        boolean enabled = st.available;
        float cy = centerY();
        float r = Math.min(Ui.dpf(c, 20), keyArea() * 0.46f);
        if (compact) r = Math.min(r,
                Math.max(0f, w / (coverPriority ? 4f : 6f) - Ui.dpf(c, 2)));
        float ico = r * 0.433f;
        /*
         * m340（用户给了三键 LinearLayout 原型，要求重绘、"三角形是圆角三角形"）：
         *
         * 原型尺寸换算：
         *   切歌钮 52dp、padding 13dp → 图标槽 26dp
         *   播放钮 60dp、padding 16dp → 图标槽 28dp
         *   边距 12dp
         *
         * 播放钮直径 60dp 对应我们的 2r，所以 1dp = r/30：
         *   切歌图标总高 26/30 = 0.867r → 半高 0.433r
         *   播放图标总高 28/30 = 0.933r → 半高 0.467r
         *
         * 关键结论：**播放图标只比切歌图标大 7.7%**（28/26）。
         * 之前这里是 `ico = 0.62r` + `midIco = ico × 1.25`：
         *   - 切歌 0.62r vs 原型 0.433r → 大了 43%
         *   - 播放 0.775r vs 原型 0.467r → 大了 66%
         *   - 播放图标占圆直径 77.5%，原型只有 46.7%
         *
         * m338/m339 两批我都口头提过"图标偏大"，但没动；这次原型直接给了数，按它改。
         * 顺带把"1.25 倍"去掉 —— 原型那个 7.7% 的差已经足够让播放键突出，
         * 放大 25% 是之前没有依据的设定。
         */
        float midIco = r * 0.467f;

        // ---- 顶部进度条 ----
        /*
         * m375：这里读字段 showProg（是否允许画内部进度），而非再声明一个同名局部量。
         * 原来写成 `boolean showProg = ...` 会在加入同名字段后遮蔽字段 ——
         * setShowProg(false) 后这条线照样画出来，与外部 seek 重复。
         */
        boolean drawProg = showProg && !compact && st.available && st.duration > 0;
        if (drawProg) {
            float inset = Ui.dpf(c, PROG_INSET_DP);
            float half = Ui.dpf(c, PROG_DP) / 2f;
            float trackY = trackY();
            pTrack.setStrokeWidth(half * 2f);
            cv.drawLine(inset, trackY, w - inset, trackY, pTrack);
            long pos = Math.min(st.duration, Math.max(0, MediaBridge.nowPosition()));
            float f = pos / (float) st.duration;
            float bx = inset + Math.max(0f, w - inset * 2f) * f;
            pBar.setStrokeWidth(half * 2f);
            cv.drawLine(inset, trackY, bx, trackY, pBar);
            // 游标：窄卡上轨道只有几十像素，圆点比线段端头更容易看出播到哪
            cv.drawCircle(bx, trackY, half * 1.15f, pBar);
        }

        /*
         * ---- 中间那颗：m331 主题色实心底 + 自动前景色 ----
         *
         * 原来是「半透明中性底 + 主题色图标」。用户选定对齐原型 play-blob-btn：
         * 实心主题色圆 + 对比色图标。这样琥珀黄/纯白这些浅强调色也不会糊。
         *
         * 不可用时退回原来的中性底（灰色），不用主题色 —— 否则"不可用"看起来
         * 和"可用"一样亮，用户会反复戳。
         */
        if (enabled) {
            /*
             * m336（用户给了渐变圆底 + 微高光描边 + 圆角三角的素材，要求重绘）：
             *
             * 原型是三层：
             *   ① 135° 线性渐变圆底（#5596FF → #2970F5，即主题色提亮 → 压暗）
             *   ② 顶部 1dp 半透明白描边（#4DFFFFFF），消掉纯色圆的塑料感
             *   ③ 圆角倒角的播放三角
             *
             * 这里的渐变端点**不写死那两个蓝**：原型是拿默认蓝做的示意，项目里
             * 主题色有 10 档、还有自定义。所以按当前 Ui.ACCENT 现算 —— 亮端提亮
             * 约 1.25、暗端压到 0.85，与原型那两个蓝的相对关系一致。
             */
            ensureMidShader(r);
            // 按下时整体压暗一点（不改变色相），给触觉反馈
            pMidGrad.setAlpha(pressed == MID ? 200 : 255);
            cv.drawCircle(keyX(MID), cy, r, pMidGrad);
            // ② 顶部微高光描边（原型 30% 白 / 1dp）
            pMidRim.setStrokeWidth(Ui.dpf(getContext(), 1f));
            pMidRim.setColor(Ui.alpha(0xFFFFFFFF, pressed == MID ? 0.18f : 0.30f));
            cv.drawCircle(keyX(MID), cy, r - Ui.dpf(getContext(), 0.5f), pMidRim);
            drawPlayPause(cv, keyX(MID), cy, midIco, st.playing, pIconOnAccent);
        } else {
            pMidBg.setColor(Ui.alpha(Ui.TEXT, 0.08f));
            cv.drawCircle(keyX(MID), cy, r, pMidBg);
            drawPlayPause(cv, keyX(MID), cy, midIco, st.playing, pIconOff);
        }

        // ---- 两侧 ----
        if (!compact || !coverPriority) {
            drawSkip(cv, keyX(PREV), cy, ico, true,
                    pressed == PREV ? pIcon : (enabled ? pIconDim : pIconOff));
        }
        drawSkip(cv, keyX(NEXT), cy, ico, false, pressed == NEXT ? pIcon : (enabled ? pIconDim : pIconOff));
    }

    /**
     * m336：按当前主题色与半径建/复用播放键的渐变 Shader。
     *
     * <p>只在「主题色变了」或「半径变了」时重建 —— 这两个都是低频事件（换配色、
     * 卡片换档），其余帧只是把已有 Shader 指给 Paint 或直接复用，不分配。
     *
     * <p>角度用 135°（左下 → 右上，与原型 `android:angle="135"` 一致）。
     * Android 的 gradient angle 以逆时针、0°=左→右计，135° 即左上角亮、右下角暗；
     * 这里用坐标直接表达，避免再记一套角度约定。
     */
    private void ensureMidShader(float r) {
        int accent = Ui.ACCENT;
        if (midShader != null && accent == midShaderColor && Math.abs(r - midShaderR) < 0.5f) {
            return;
        }
        int light = Ui.lighten(accent, 1.25f);      // 亮端
        int dark = Ui.lighten(accent, 0.85f);       // 暗端
        // 从左上到右下：亮 → 暗
        midShader = new android.graphics.LinearGradient(
                -r * 0.7f, -r * 0.7f, r * 0.7f, r * 0.7f,
                light, dark, android.graphics.Shader.TileMode.CLAMP);
        pMidGrad.setShader(midShader);
        midShaderColor = accent;
        midShaderR = r;
    }

    /**
     * m342：尝试用 vector 渲染的位图画图标。
     *
     * @return true 表示已画完（调用方直接返回）；false 表示没有资源、需自绘兜底
     */
    private boolean drawResIcon(Canvas cv, float cx, float cy, float r, boolean playing, Paint p) {
        String name = playing ? "ic_pause_rounded" : "ic_play_rounded";
        android.graphics.Bitmap bmp = iconBitmap(name, r * 2f, p.getColor());
        if (bmp == null) return false;
        int half = bmp.getWidth() / 2;
        cv.drawBitmap(bmp, cx - half, cy - half, null);
        return true;
    }

    /** m342：按 (资源名, 尺寸, 颜色) 取位图，带 2G 友好的失败兜底。 */
    private android.graphics.Bitmap iconBitmap(String name, float sizePx, int color) {
        int size = Math.round(sizePx);
        if (size <= 0) return null;
        int id = resId(name);
        if (id == 0) return null;
        return MediaIconCache.get(getContext(), id, size, color);
    }

    /**
     * m342：资源名 → id。反射一次后缓存，避免每次绘制都查表。
     *
     * <p>**必须用 Class.forName("...R$drawable") 而不是 {@code R.drawable.class}**：
     * 离线检查（tools/checks/run.sh）是用 javac 直接编译 Java 源码的，不经过 aapt，
     * 因此没有生成的 R 类。源码里只要出现 R 符号，那一整套检查就编译失败被跳过 ——
     * 而 run.sh 对编译失败的处理是"跳过"而非"报错"，套数会悄悄从 31 掉到 29，
     * 看起来仍然全绿。m335/m336 已经因为这个坑吃过两次亏。
     */
    private static final java.util.HashMap<String, Integer> RES_IDS = new java.util.HashMap<>();

    private int resId(String name) {
        Integer hit = RES_IDS.get(name);
        if (hit != null) return hit;
        /*
         * m346（release 混淆包实测 0/4）：改用 getIdentifier，**不能用
         * Class.forName("...R$drawable")**。
         *
         * 原因：release 开了 minifyEnabled，R8 判定 R$drawable 没有任何代码引用
         * （反射用的是字符串，静态分析看不见），直接把它从 dex 里删掉了 ——
         * 见 build/outputs/mapping/release/usage.txt 里 "cn.aomcarfiled.R$drawable"。
         * 结果 Class.forName 抛 ClassNotFoundException，静默回退自绘，
         * 四个图标在正式包里全部消失（debug 包正常，所以之前没发现）。
         *
         * getIdentifier 走的是运行时资源表，不依赖 R 类的二进制存在，
         * 混淆和资源裁剪都影响不到它；代价是稍慢，所以结果照旧缓存。
         */
        int id = 0;
        try {
            id = getContext().getResources()
                    .getIdentifier(name, "drawable", getContext().getPackageName());
        } catch (Throwable ignored) {
            id = 0;     // 资源不存在 → 自绘兜底
        }
        RES_IDS.put(name, id);
        return id;
    }

    private void drawPlayPause(Canvas cv, float cx, float cy, float r, boolean playing, Paint p) {
        // m342：有图形资源就用图形，没有才走下面的自绘
        if (drawResIcon(cv, cx, cy, r, playing, p)) return;
        if (playing) {
            /*
             * m338（用户给了暂停键 vector，要求与上一批的播放三角配套）：
             *
             * 原型两个 path 的几何（24×24 viewport）：
             *   竖条 x 7.5~10.5（宽 3）   y 5.2~18.8（高 13.6）  圆角 0.5
             *   槽间距 = 两槽中心差 = 6
             * 归一化到「半高 = r」的坐标（r 对应 13.6/2）：
             *   条宽 = 3/13.6 × (2r) ≈ 0.44r
             *   条高 = ±r
             *   槽间距 = 6/13.6 × (2r) ≈ 0.88r
             *   圆角 = 0.5/13.6 × (2r) ≈ 0.074r
             *
             * 之前是「条宽 0.34r、间距 0.26r、圆角 0.102r」—— 条太粗、间距太挤、
             * 圆角过大，和原型不是一套比例。这里按原型重算。
             *
             * 另外确认了「两个状态视觉等大」这件事：原型三角高 13.6、暂停条高 13.6，
             * 所以两者都用 ±r 作半高，切换时不会一跳。
             */
            float bw = r * 0.44f;          // 条宽
            float gap = r * 0.88f;         // 两槽中心距
            float cr = r * 0.074f;         // 圆角半径
            cv.drawRoundRect(cx - gap / 2f - bw / 2f, cy - r, cx - gap / 2f + bw / 2f, cy + r,
                    cr, cr, p);
            cv.drawRoundRect(cx + gap / 2f - bw / 2f, cy - r, cx + gap / 2f + bw / 2f, cy + r,
                    cr, cr, p);
        } else {
            /*
             * m336：三角改成圆角倒角（原型 pathData 用三段曲线把三个角磨圆）。
             *
             * 不照搬那串 pathData —— 它按 24×24 viewport 写死，换卡片档位不会缩放。
             * 这里按 r 归一化，并用「三顶点 + 每角一段圆弧」的解析画法：
             *
             *   对每个顶点 P，取两条邻边方向 u/v，切点距顶点 d = cr / tan(θ/2)，
             *   圆心 C = P + (u+v 归一化) * (cr / sin(θ/2))，用 quadTo 近似这段弧。
             *
             * 比手写缩进坐标的好处：圆角半径 cr 是唯一参数，改它不会把形状带歪。
             *
             * 视觉右移 0.06r：三角形重心偏左才显得居中（原型从 x=8.5 起笔而非 8）。
             */
            float apexR = cx + r * 0.75f + r * 0.06f;
            float apexLX = cx - r * 0.49f + r * 0.06f;
            float apexTY = cy - r;
            float apexBY = cy + r;
            /*
             * m341（用户报「当前图标不是三角形」）：
             *
             * m340 我把 cr 从 0.28r 提到 0.38r，理由是"图标缩小后圆角看不见"。
             * 结果是**圆角吃掉太多，三角感没了**。算一下三个角的切距就知道：
             *
             *   三个角：上顶 51.1°、右尖 77.8°、下顶 51.1°
             *   cr=0.28r → 上顶切距 0.586r（占半高 59%）
             *   cr=0.38r → 上顶切距 0.717r（占半高 72%）← 两个上角几乎连成一段弧
             *   cr=0.12r → 上顶切距 0.251r（占半高 25%）
             *
             * 反推原 vector：起笔 x8.5 → 直线开始 x10.08，弧的水平投影 1.58 单位
             * = 0.232r；按 ~51° 的角换算，半径约 0.14r~0.20r。
             * 所以 0.38r 比原型大了 2~3 倍 —— 是我上一批的错误判断。
             *
             * 现在取 0.16r：在反推区间内，上顶切距约占半高 33%，
             * 圆角看得见、形状仍是明确的三角形。
             *
             * 教训：判断"圆角够不够明显"不能只看绝对值缩小，要算它占边长的比例。
             */
            float cr = r * 0.16f;   // 圆角半径

            path.reset();
            // 顶角的两条邻边方向分别指向「右下顶点」和「左下顶点」
            roundedTriCorner(path, apexLX, apexTY, apexR, cy, apexLX, apexBY, cr, true);
            roundedTriCorner(path, apexR, cy, apexLX, apexBY, apexLX, apexTY, cr, false);
            roundedTriCorner(path, apexLX, apexBY, apexLX, apexTY, apexR, cy, cr, false);
            path.close();
            cv.drawPath(path, p);
        }
    }

    /**
     * m336：圆角三角形的单个角 —— 把「顶点 P」磨成半径 cr 的圆弧。
     *
     * @param px,py   当前角顶点
     * @param aX,aY   邻边 1 的另一端（用来求切点与弧心）
     * @param bX,bY   邻边 2 的另一端
     * @param first   true 时用 moveTo 起笔（整条路径的第一个角），否则 lineTo 接上一点
     *
     * <p>几何：设 u、v 为 P 指向两个邻点的单位向量，θ 为两边夹角。
     * 切点距顶点 d = cr / tan(θ/2)；弧心在 P 处角平分线上，距离 cr / sin(θ/2)。
     * 这里用 quadTo（控制点取顶点 P 本身）近似那段弧 —— 对于 ≤90° 的角，
     * 二次贝塞尔与真圆弧的偏差远小于 1px，肉眼不可辨，且省掉 acos/atan。
     */
    private void roundedTriCorner(Path path, float px, float py,
                                  float aX, float aY, float bX, float bY,
                                  float cr, boolean first) {
        float ux = aX - px, uy = aY - py;
        float vx = bX - px, vy = bY - py;
        float ul = (float) Math.hypot(ux, uy);
        float vl = (float) Math.hypot(vx, vy);
        if (ul < 0.001f || vl < 0.001f) return;
        ux /= ul; uy /= ul;
        vx /= vl; vy /= vl;

        // 夹角 θ 由点积求出；cr / tan(θ/2) 用半角公式换算，避免 acos。
        float cos = ux * vx + uy * vy;
        if (cos > 0.999f) cos = 0.999f;
        if (cos < -0.999f) cos = -0.999f;
        float theta = (float) Math.acos(cos);
        float half = theta / 2f;
        float tanHalf = (float) Math.tan(half);
        if (tanHalf < 0.001f) tanHalf = 0.001f;
        float d = cr / tanHalf;

        // 顶点可能很尖：d 不能超过邻边长的一半，否则圆角会互相吃掉。
        d = Math.min(d, Math.min(ul, vl) * 0.45f);

        float t1x = px + ux * d, t1y = py + uy * d;   // 邻边 1 上的切点
        float t2x = px + vx * d, t2y = py + vy * d;   // 邻边 2 上的切点

        if (first) path.moveTo(t1x, t1y);
        else path.lineTo(t1x, t1y);
        // 控制点取顶点本身，曲线被"拉"向 P，形成圆角
        path.quadTo(px, py, t2x, t2y);
    }

    private void drawSkip(Canvas cv, float cx, float cy, float r, boolean prev, Paint p) {
        pSkip.setAlpha(p == pIconOff ? 110 : 255);
        p = pSkip;
        /*
         * m342：优先用 vector 资源。切歌图标比播放键略小（原型 52dp 按钮 26dp 图标槽
         * vs 60dp 按钮 28dp 槽），所以画的时候用 r*2 作为边长、再按比例微调。
         */
        android.graphics.Bitmap skipBmp = iconBitmap(
                prev ? "ic_prev_rounded" : "ic_next_rounded", r * 2f, p.getColor());
        if (skipBmp != null) {
            int half = skipBmp.getWidth() / 2;
            cv.drawBitmap(skipBmp, cx - half, cy - half, null);
            return;
        }
        /*
         * m339（用户给两键切歌 vector：左侧挡线 + 圆角左向三角）：
         *
         * 原型 24×24 viewport 的几何：
         *   挡线  x 5.5~7.1（宽 1.6）  y 5.4~18.6（高 13.2）  圆角 0.8 = 半宽 → 胶囊
         *   三角  x 9.82~18.5（宽 8.68） y 5.5~16.68  圆角 ≈1.0
         *   整个图形相对 viewport 中心 12 的横向范围：-6.5 ~ +6.5
         *
         * 以「半高 = r」归一化（r 对应 13.2/2 = 6.6）：
         *   挡线宽 = 1.6/6.6 ≈ 0.24r
         *   挡线中心 x = 6.3 → 相对中心 -5.7/6.6 ≈ -0.86r
         *   三角底边 x = 18.5 → +6.5/6.6 ≈ +0.98r
         *   三角尖 x = 9.82 → -2.18/6.6 ≈ -0.33r
         *   三角半高 ≈ 5.6/6.6 ≈ 0.85r
         *
         * 之前是手写的「底边 0.55r、尖 -0.30r、半高 0.78r、挡线 0.66r、宽 0.22r」，
         * 三角更短更飘、挡线更粗。这里按原型重算。
         *
         * prev=true 画 |◀（尖朝左、挡线在左），false 画 ▶|（水平镜像）。
         * dir 取"尖端偏移方向"：+1 尖朝左。
         */
        float dir = prev ? 1f : -1f;

        // 三角：底边在 +0.98r 侧，尖在 -0.33r 侧，半高 0.85r
        float triBaseX = cx + dir * r * 0.98f;
        float triTipX = cx - dir * r * 0.33f;
        float triHalfY = r * 0.85f;
        /*
         * 只磨「尖」那一侧的两个角，底边两端保持方角 —— 原型 pathData 的三段
         * C 曲线都聚在 x≈9.82 的尖端附近，底边 x=18.5 是直角。
         *
         * 磨法：把尖端往内缩 d，在缩进点与底边端点之间接一段二次曲线；
         * d 取三角宽的 22%，既看得出圆角又不吃掉太多面积。
         */
        float d = Math.abs(triBaseX - triTipX) * 0.22f * dir;
        float upperTipX = triTipX + d;
        path.reset();
        path.moveTo(upperTipX, cy - triHalfY * 0.62f);
        path.quadTo(triTipX, cy, upperTipX, cy + triHalfY * 0.62f);
        path.lineTo(triBaseX, cy + triHalfY);
        path.lineTo(triBaseX, cy - triHalfY);
        path.close();
        cv.drawPath(path, p);

        // 挡线：胶囊，中心 -0.86r、宽 0.24r、高 ±r
        float bw = r * 0.24f;
        float bx = cx - dir * r * 0.86f;
        cv.drawRoundRect(bx - bw / 2f, cy - r, bx + bw / 2f, cy + r,
                bw / 2f, bw / 2f, p);
    }
}
