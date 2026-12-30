package cn.aomcarfiled.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;

import cn.aomcarfiled.data.MediaBridge;
import cn.aomcarfiled.ui.Ui;

/**
 * m315：音乐组件的**水平进度条**（中卡底行 / 歌词模式底行共用）。
 *
 * <h3>为什么单独拆一个 View，而不是塞进 MediaControls</h3>
 *
 * {@code MediaControls} 的进度条画在**它自己那块**的顶部（见它的 progPad），
 * 而中卡的控件组只占右半张卡 —— 用户要的是「进度条从封面左下开始」，
 * 那就必须跨过封面区、横穿整张卡的下缘。控件组没法画出自己范围之外的线。
 *
 * 所以进度条的**几何归属**变了：它不再是"控件行的附属物"，而是
 * "整张卡的一条底线"。有了这个独立的 View，中卡把它摆成底行、
 * 歌词模式把它摆进底部紧缩行（封面 / 进度 / 三键平齐），同一份绘制代码两处复用。
 *
 * <h3>「从封面左下开始」怎么落地</h3>
 *
 * 中卡里封面不是贴左缘的：{@code MediaWidget} 从 2026-11-11 起把
 * 「封面 + 歌名」作为一组水平居中（用户要求，防右侧留大空豁）。
 * 所以进度条的起点不能取视图左缘，得取**封面实际左缘**——
 * 那只能从 {@code MediaWidget.coverLeftPx}（窗口坐标）换算过来。
 *
 * 每帧读一次窗口坐标而不是缓存左缘：卡片被拖动、换列、跨页时左缘都会变，
 * 缓存值一旦过期就是"进度条错位到别的卡上"，而且极难复现。
 * getLocationOnScreen 只在本视图重绘时跑（1 秒一次心跳 + 状态变化），
 * 不构成 2G 红线里的 onDraw 分配问题（出参 int[2] 是复用的字段）。
 *
 * <h3>别的形态呢</h3>
 *
 * 大卡（完整竖卡）的进度条仍画在 MediaControls 顶部 —— 那是 m104 起就有的
 * 版式（用户 2026-11-04 要求），本批不动它。小卡只有封面和三键，不放进度。
 * 本视图在这两档是 GONE，不参与 measure。
 */
public class MediaSeekBar extends WidgetView {

    /** 轨道厚度（与 MediaControls 的 PROG_DP 同口径，两者视觉一致）。 */
    private static final int TRACK_DP = 3;

    /** 游标半径。窄卡上轨道只有几十像素，圆点比线段端头更容易看出播到哪。 */
    private static final int CAP_DP = 4;

    /** 左右呼吸：轨道两端各留一点，圆点不贴边被裁。 */
    private static final int INSET_DP = 6;

    private final Paint pTrack;
    private final Paint pBar;
    /**
     * m327：圆形游标单独一支实心 Paint。
     *
     * 原先进度条与游标共用 pBar（STROKE 圆头），游标实际是"描边圆"——
     * 小尺寸下中间是空的，看着像个环。原型 scrubber-thumb 是实心白点，
     * 所以拆出 FILL 的 pDot。
     */
    private final Paint pDot;

    /** getLocationOnScreen 的出参，复用（onDraw 里不分配）。 */
    private final int[] loc = new int[2];

    /**
     * 起点是否对齐封面左缘（中卡 true / 歌词模式底行 false）。
     *
     * 歌词模式里本视图已经摆在封面右边，单元格左缘就是起点，
     * 再对齐一次封面反而会把它推到封面底下。
     */
    private boolean alignToCover;

    private boolean dragging;

    public MediaSeekBar(Context c) {
        super(c);
        setWillNotDraw(false);
        pTrack = new Paint(Paint.ANTI_ALIAS_FLAG);
        pTrack.setStyle(Paint.Style.STROKE);
        pTrack.setStrokeCap(Paint.Cap.ROUND);
        pBar = new Paint(Paint.ANTI_ALIAS_FLAG);
        pBar.setStyle(Paint.Style.STROKE);
        pBar.setStrokeCap(Paint.Cap.ROUND);
        pDot = new Paint(Paint.ANTI_ALIAS_FLAG);
        pDot.setStyle(Paint.Style.FILL);
        /*
         * m327：颜色**不在这里** setColor。
         *
         * Ui.ACCENT / Ui.TEXT_FAINT 是可变的静态字段，{@code Ui.applyTheme}
         * 在 Activity 创建之后才刷新。构造器里取一次色，用户换主题后这条
         * 进度条仍然停在旧颜色上 —— 与 SlotGrid 里记录的是同一个坑
         * （见 SlotGrid 第 918 行那段注释）。改为在 onDraw 里逐帧取当前值，
         * 主题一变下一帧就跟上，且不分配对象（只是读静态 int）。
         */
        setClickable(true);
    }

    /** 中卡：进度条起点对齐封面左下角（见类注释）。 */
    public void setAlignToCover(boolean on) {
        if (alignToCover == on) return;
        alignToCover = on;
        invalidate();
    }

    @Override
    public String id() {
        return "media_seek";
    }

    private final MediaBridge.Listener listener = new MediaBridge.Listener() {
        @Override
        public void onMediaChanged(MediaBridge.State s) {
            invalidate();
        }
    };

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
        // 只在真有曲目在走的时候重绘，静止时一次都不画（与 MediaControls 同口径）
        MediaBridge.State st = MediaBridge.state();
        if (st.available && st.duration > 0) invalidate();
    }

    /** 轨道左端 x（考虑封面对齐）。 */
    private float trackLeft() {
        float inset = Ui.dpf(getContext(), INSET_DP);
        if (!alignToCover) return inset;
        int cover = MediaWidget.coverLeftPx;
        if (cover < 0) return inset;
        getLocationOnScreen(loc);
        float dx = cover - loc[0];
        // 封面可能在视图左边之外（中卡封面居中、进度条跨整卡时不会发生），
        // 越界就退回自身留白 —— 宁可少对齐一点，也不要画出负坐标。
        return Math.max(inset, dx);
    }

    @Override
    protected void onDraw(Canvas cv) {
        if (w <= 0 || h <= 0) return;
        Context c = getContext();
        MediaBridge.State st = MediaBridge.state();

        float half = Ui.dpf(c, TRACK_DP) / 2f;
        float cap = Ui.dpf(c, CAP_DP);
        float cy = h / 2f;
        // 圆点比轨道粗，两端留白必须容得下它，否则播放到 0% / 100% 时被裁掉半边
        float inset = Math.max(Ui.dpf(c, INSET_DP), cap + 1f);
        float left = Math.max(trackLeft(), inset);
        float right = w - inset;
        if (right <= left) return;

        long duration = st.duration;
        boolean ready = st.available && duration > 0;

        /*
         * m327：颜色逐帧取当前主题值（理由见构造器注释）。圆形游标用
         * Ui.TEXT（原型是白色 #ffffff），播放中点用主题色 —— 这样换主题、
         * 换昼夜都会立刻反映在这条进度条上。
         */
        pTrack.setColor(Ui.alpha(Ui.TEXT_FAINT, 0.50f));
        pBar.setColor(Ui.ACCENT);
        pTrack.setStrokeWidth(half * 2f);
        cv.drawLine(left, cy, right, cy, pTrack);
        if (!ready) return;

        long pos = Math.min(duration, Math.max(0, MediaBridge.nowPosition()));
        float f = pos / (float) duration;
        float bx = left + (right - left) * Math.max(0f, Math.min(1f, f));
        pBar.setStrokeWidth(half * 2f);
        cv.drawLine(left, cy, bx, cy, pBar);
        // 游标用实心圆点（原型 scrubber-thumb 是纯白 14px、带 2px 白描边）。
        pDot.setColor(Ui.TEXT);
        cv.drawCircle(bx, cy, cap, pDot);
    }

    /** 该 x 落在轨道上的比例；不在轨道上返回 -1。 */
    private float ratioAt(float x) {
        float inset = Math.max(Ui.dpf(getContext(), INSET_DP), Ui.dpf(getContext(), CAP_DP) + 1f);
        float left = Math.max(trackLeft(), inset);
        float right = w - inset;
        if (right <= left) return -1f;
        return Math.max(0f, Math.min(1f, (x - left) / (right - left)));
    }

    private boolean seekable() {
        MediaBridge.State st = MediaBridge.state();
        return st.available && st.duration > 0;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (!seekable()) return false;
                dragging = true;
                /*
                 * 让父级（SlotGrid / 拖分隔条）知道这条横线归进度条管 ——
                 * 不声明的话，手指稍微斜着滑就会变成拖卡片换位。
                 */
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                /*
                 * m598：撤掉宿主（SlotGrid）已排好的"整卡长按拾起"计时器。
                 * requestDisallowIntercept 只挡父级拦截，挡不住父级自己 postDelayed 的
                 * 长按任务 —— 不撤的话，按住进度条拖 seek 超过 0.5s 卡片就会被拾起放大，
                 * 而松手的 UP 又被本 View 消费，宿主收不到 UP，放大态会一直挂着。
                 */
                cn.aomcarfiled.widget.SlotGrid.cancelPickupFor(this);
                seekTo(e.getX());
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!dragging) return false;
                seekTo(e.getX());
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (dragging) {
                    dragging = false;
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                }
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }

    private void seekTo(float x) {
        float f = ratioAt(x);
        if (f < 0f) return;
        MediaBridge.State st = MediaBridge.state();
        if (st.duration <= 0) return;
        MediaBridge.seekTo(getContext(), (long) (f * st.duration));
        invalidate();
    }

    /** 自检用来量轨道端点（命中区与绘制必须同源，否则"点得到的位置和看到的线对不上"）。 */
    float trackLeftForCheck() {
        return Math.max(trackLeft(), Math.max(Ui.dpf(getContext(), INSET_DP),
                Ui.dpf(getContext(), CAP_DP) + 1f));
    }

    float trackRightForCheck() {
        return w - Math.max(Ui.dpf(getContext(), INSET_DP), Ui.dpf(getContext(), CAP_DP) + 1f);
    }
}
