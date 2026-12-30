package cn.aomcarfiled.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import cn.aomcarfiled.data.MediaBridge;
import cn.aomcarfiled.ui.Ui;

/**
 * 中卡右列里的「歌名 + 歌手」纯文字视图（m317）。
 *
 * <h4>为什么单独做一个视图，而不是让 MediaWidget 继续画歌名</h4>
 *
 * 中卡右列化之后，封面独占左列，歌名要挪到三键**上方**。MediaWidget 的
 * 绘制是把封面和歌名当作一组处理的（封面左、文字右，整组水平居中），
 * 没有把文字单独挪到另一列的能力。于是把文字职责拆到这个视图，
 * MediaWidget 只画封面（{@code bandMode=false}）。
 *
 * <h4>2G 红线</h4>
 *
 * 两个 Paint 在构造期分配；onDraw 里只 setTextSize/setColor 与 drawText，
 * 不新建对象。省略号结果按「原文 + 宽度」缓存，播放中每秒的重绘不会
 * 反复分配字符串。
 */
public class MediaTitleView extends View {

    private final Paint pTitle;
    private final Paint pArtist;
    /** onDraw 零分配：FontMetrics 提字段，用 getFontMetrics(fm) 复用而非无参版每帧 new。 */
    private final Paint.FontMetrics fm1 = new Paint.FontMetrics();
    private final Paint.FontMetrics fm2 = new Paint.FontMetrics();

    /** 上次参与计算的原始文本与宽度，用于判断是否需要重算省略号。 */
    private String lastTitle = null;
    private String lastArtist = null;
    private int lastW = -1;
    /** 已经省略号处理、可直接交给 drawText 的结果。 */
    private String shownTitle = "";
    private String shownArtist = "";

    /**
     * m319：是否显示歌手。右列够宽（≥160dp，见 MediaCard.applyRow）才打开，
     * 否则只画歌名，免得歌手被压成省略号。
     */
    private boolean showArtist = true;

    public void setShowArtist(boolean on) {
        if (showArtist == on) return;
        showArtist = on;
        lastArtist = null;   // 重新决定要不要画，强制重算省略号缓存
        invalidate();
    }

    /**
     * m407：设置文字块是否贴视图顶端。见 {@link #alignTop} 的说明。
     */
    /**
     * m719：文字块水平居中（窄高条大封面下，歌名/歌手在封面正下方居中）。
     *
     * 默认左对齐：中卡/大卡横排的文字都在封面右侧一列，左对齐才是对的。
     */
    private boolean center;

    public void setCenter(boolean on) {
        if (center == on) return;
        center = on;
        invalidate();
    }

    public void setAlignTop(boolean top) {
        if (alignTop == top) return;
        alignTop = top;
        invalidate();
    }

    /**
     * m377：歌名歌手排布。
     *
     * <h4>为什么要加两行模式</h4>
     *
     * m320 把两行改成同一行，是为了让中卡"更紧凑"——那是针对旧中卡
     * （封面占满左列、右列只有一块竖空间）定的。现在用户拿嘟嘟桌面
     * 无界模式的小卡做参照：歌名在上、歌手在下，两行分得很清楚。
     *
     * 两种排布各有适用形态，所以做成开关而不是改死：
     *   · 大卡 / 歌词模式（不显示 title）：无所谓
     *   · 中卡（m377 起）：两行
     *
     * 真值在 {@code LyricLayoutPolicy} 之外另设——这是中卡版式，
     * 与歌词布局无关，不必塞进那个类。
     */
    private boolean twoLine = false;

    public void setTwoLine(boolean on) {
        if (twoLine == on) return;
        twoLine = on;
        lastTitle = null;
        lastArtist = null;   // 单行/双行的可用宽度不同，省略号缓存必须重算
        invalidate();
    }

    private final MediaBridge.Listener listener = new MediaBridge.Listener() {
        @Override
        public void onMediaChanged(MediaBridge.State s) {
            invalidate();
        }
    };

    public MediaTitleView(Context c) {
        super(c);
        setWillNotDraw(false);
        pTitle = Ui.paint(c, 13, Ui.TEXT, 2);
        pArtist = Ui.paint(c, 11, Ui.TEXT_DIM, 1);
        /*
         * m327：titleColor / dimColor 不再在构造期缓存。
         *
         * Ui.TEXT / Ui.TEXT_DIM 是可变的静态字段（Ui.applyTheme 在 Activity
         * 创建后才刷新），构造期取一次会让歌名在换主题/切昼夜后停在旧色。
         * 改为 onDraw 里现取 —— 只是两次静态读，无分配。
         */
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        MediaBridge.addListener(listener);
        MediaBridge.pollNow(getContext());
    }

    @Override
    protected void onDetachedFromWindow() {
        MediaBridge.removeListener(listener);
        super.onDetachedFromWindow();
    }

    private static boolean eq(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }

    /**
     * m407：true = 文字块贴视图顶端（大卡），false = 视图内垂直居中（中卡/小卡）。
     *
     * <h4>为什么需要这个开关</h4>
     *
     * 用户「音乐封面一行应该紧卡片顶端」：大卡的 strip 吃 weight=1，高度远大于
     * 一行文字，而封面已经靠上（{@code strip.setGravity(Gravity.TOP)}）。
     * 但文字块在 onDraw 里被 {@code (h - 块高) / 2} 强制居中，于是封面上沿
     * 贴着卡片顶、歌名却挂在中间 —— 实测卡片顶 y=440、封面 y=457、
     * 文字落在 y≈500，三者不在一条线上。
     *
     * 容器的 gravity 改不动它：居中是**绘制层**算的，不是布局层排的。
     * 所以必须在这里给一个开关。中卡/小卡保持居中（那里视图高 ≈ 字高，
     * 居中与贴顶视觉上没差别），只有大卡打开。
     */
    private boolean alignTop;

    /**
     * m408：WRAP_CONTENT 下必须自己报高度，否则会吃满父容器。
     *
     * <h4>为什么</h4>
     *
     * 本类原本没有 onMeasure，LayoutParams 用 WRAP_CONTENT 时走 View 的默认
     * 实现 —— 那是 {@code getDefaultSize(getSuggestedMinimumHeight(), ...)}，
     * 也就是**直接把父容器的上限当自己的高度**。实测在 140px 高的 rightCol 里
     * {@code title.getHeight()} 就是 140px，而文字块只有 52px。
     *
     * 后果不只是断言误报：视图比文字高一大截，点击热区、后续任何按视图
     * 高度做的对齐都会偏。既然本视图是纯自绘的文字块，高度就该等于文字高。
     *
     * <h4>为什么不用 setMinHeight</h4>
     *
     * 文字高度由字号和 twoLine 状态决定（歌名 13sp 单行 ≈26dp、加歌手两行
     * ≈42dp），是随状态变的。写死 minHeight 还要在每次 setTwoLine 里同步，
     * 两处口径迟早分叉 —— 直接在测量时算最可靠。
     */
    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        float textH = pTitle.descent() - pTitle.ascent();
        float h;
        if (twoLine) {
            h = textH + Ui.dpf(getContext(), 2) + (pArtist.descent() - pArtist.ascent());
        } else {
            h = textH;
        }
        /*
         * 对齐 onDraw 的算法：onDraw 里文字块是从 (h − 块高)/2 或 0 起画的，
         * 这里让视图高 = 块高，两种对齐方式都落在同一处。
         */
        int wantH = (int) Math.ceil(h);
        int height;
        if (MeasureSpec.getMode(heightSpec) == MeasureSpec.EXACTLY) {
            height = MeasureSpec.getSize(heightSpec);
        } else {
            int limit = MeasureSpec.getSize(heightSpec);
            height = MeasureSpec.getMode(heightSpec) == MeasureSpec.AT_MOST
                    ? Math.min(wantH, limit)
                    : wantH;
        }
        setMeasuredDimension(w, height);
    }

    @Override
    protected void onDraw(Canvas cv) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;

        MediaBridge.State st = MediaBridge.state();
        boolean has = st.permitted && st.available && st.title.length() > 0;
        String rawTitle, rawArtist;
        if (!st.permitted) {
            rawTitle = "需要通知使用权";
            rawArtist = "";
        } else if (!has) {
            rawTitle = "未在播放";
            rawArtist = "";
        } else {
            rawTitle = st.title;
            rawArtist = st.artist;
        }
        pTitle.setColor(!st.permitted ? Ui.ACCENT : (has ? Ui.TEXT : Ui.TEXT_DIM));

        // 宽度变化会让省略号结果失效，连同原文一起重置（不分配新字符串）。
        if (w != lastW) {
            lastW = w;
            lastTitle = null;
            lastArtist = null;
        }
        if (!eq(rawTitle, lastTitle)) {
            lastTitle = rawTitle;
            shownTitle = Ui.ellipsize(pTitle, rawTitle, w);
        }
        // m319：歌手不够宽不画；把 rawArtist 视作空，省略号缓存同步作废。
        String effectiveArtist = showArtist ? rawArtist : "";
        if (!eq(effectiveArtist, lastArtist)) {
            lastArtist = effectiveArtist;
            shownArtist = Ui.ellipsize(pArtist, effectiveArtist, w);
        }

        pTitle.getFontMetrics(fm1);
        pArtist.getFontMetrics(fm2);
        /*
         * m320：歌名 + 歌手改为**同一行**（用户「歌名和歌手为一行」）。
         * 歌名占主位从左起；歌手小一号跟在后面，剩余宽度够才画。
         * 两行改一行后视图高度需求降低，为"中卡更紧凑"让出空间。
         *
         * <h4>m323：基线从"贴顶"改成"行内垂直居中"</h4>
         *
         * 原来写死 {@code baseline = -fm1.ascent}，即字顶贴视图上沿。可中卡的
         * 标题视图高 26dp、字号 13sp 只占约 18dp —— 剩下的 8dp 全堆在字下面，
         * 视觉上歌名贴着封面上沿、下方空一条，和右侧三键之间的呼吸也不均。
         * 现在把「字高 + 上下留白」整体居中：先算字高（ascent→descent 的跨度），
         * 再把字顶放到 (h - 字高) / 2，基线 = 字顶 - ascent。
         */
        float textH = fm1.descent - fm1.ascent;
        // m407：alignTop 时字顶贴视图上沿，否则行内垂直居中（原口径）。
        float textTop = alignTop ? 0f : (h - textH) / 2f;
        if (textTop < 0f) textTop = 0f;   // 极矮行先保字不越界，再谈居中
        float baseline = textTop - fm1.ascent;

        if (twoLine) {
            /*
             * m377：嘟嘟无界小卡口径——歌名在上、歌手在下，各自一整行。
             *
             * 为什么两行都要按各自字框居中：
             * 歌名与歌手字号不同（13sp / 11sp），若共用一条固定基线，
             * 小字会贴着大字的下沿。这里把"两行各自字高 + 中间缝"作为
             * 一个整体块垂直居中，再逐行按自己的 ascent 落基线。
             *
             * 省略号在前面已按整宽 w 算好（shownTitle/shownArtist），
             * 两行模式各自独占整宽，不需要再按剩余宽度二次省略。
             */
            float artistH = fm2.descent - fm2.ascent;
            float gap = Ui.dpf(getContext(), 2);
            float blockH = textH + gap + artistH;
            // m407：alignTop 时整块贴顶，否则整体垂直居中（原口径）。
            float blockTop = alignTop ? 0f : (h - blockH) / 2f;
            if (blockTop < 0f) blockTop = 0f;
            float titleX = center ? Math.max(0f, (w - pTitle.measureText(shownTitle)) / 2f) : 0f;
            cv.drawText(shownTitle, titleX, blockTop - fm1.ascent, pTitle);
            if (shownArtist.length() > 0) {
                float artistBase = blockTop + textH + gap - fm2.ascent;
                float artistX = center
                        ? Math.max(0f, (w - pArtist.measureText(shownArtist)) / 2f) : 0f;
                cv.drawText(shownArtist, artistX, artistBase, pArtist);
            }
            return;
        }

        // m320 单行口径（保留给其它可能的调用方）。
        float singleX = center ? Math.max(0f, (w - pTitle.measureText(shownTitle)) / 2f) : 0f;
        cv.drawText(shownTitle, singleX, baseline, pTitle);
        if (shownArtist.length() > 0) {
            float titleW = pTitle.measureText(shownTitle);
            float gap = Ui.dpf(getContext(), 4);
            float artistAvail = w - titleW - gap;
            if (artistAvail > Ui.dpf(getContext(), 24)) {
                // 剩余宽度有限，按剩余宽度重新省略歌手，避免画到视图外。
                String artist = Ui.ellipsize(pArtist, shownArtist, artistAvail);
                // 歌手小一号，基线对齐到与歌名视觉中线一致（而非字顶对齐）。
                float artistBase = baseline + (fm1.descent - fm2.descent) * 0.5f;
                cv.drawText(artist, titleW + gap, artistBase, pArtist);
            }
        }
    }
}
