package cn.aomcarfiled.widget;

import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.provider.Settings;

import java.util.List;

import cn.aomcarfiled.data.LyricsRepo;
import cn.aomcarfiled.data.LyricLineLayout;
import cn.aomcarfiled.data.LyricLayoutPolicy;
import cn.aomcarfiled.data.LyricScrollPolicy;
import cn.aomcarfiled.data.LyricTimePolicy;
import cn.aomcarfiled.data.MediaBridge;
import cn.aomcarfiled.data.Prefs;
import cn.aomcarfiled.ui.Ui;

/**
 * 歌词卡（2x2）。
 *
 * 用 2x2 是有意的：歌词是这个桌面上唯一"需要用眼角扫一眼"的内容，
 * 字小就没意义。2 列宽 + 3 行足够放下完整的一句。
 *
 * 词的来源分两级（M5）：
 *  · 通知词优先 —— 第三方播放器自己的通知里带了逐行词（LyricNotificationListener），
 *    它由播放器自己掐时间，精度最高；
 *  · 通知没词时走在线词（LyricsRepo）：按歌名/歌手/时长搜 LRC，
 *    按 MediaBridge.nowPosition() + 用户对时偏移滚动，失败静默没词。
 *
 * 样式（颜色/字号/对齐）进 Prefs，设置页和长按菜单都有入口；Paint 是缓存的，
 * onDraw 里只 setTextSize/setColor，不分配（2G 红线）。
 */
public class LyricWidget extends WidgetView {

    /** m310：对齐方式 —— 沿用用户偏好（默认）。 */
    public static final int ALIGN_FOLLOW = -1;
    public static final int ALIGN_CENTER = 0;
    public static final int ALIGN_START = 1;

    /*
     * m310：音乐卡要按形态改歌词的「显示几行」和「怎么对齐」。
     *
     * 为什么形态要能压过用户偏好：歌词模式（设计稿形态 3）的语义是
     * 「当前句放大居中 + 后两句弱化」，那是对齐和行数的**结构要求**，
     * 不是偏好问题。而完整卡/横排仍应尊重用户选的对齐。
     *
     * 两个字段都是 0 分配的 int，形态切换时由 MediaCard 写入。
     */
    /*
     * m310：音乐卡要按形态改歌词的「怎么对齐」。
     *
     * 为什么形态要能压过用户偏好：歌词模式（设计稿形态 3）的语义是
     * 「当前句居中 + 上下文跟着走」的结构要求，不是偏好问题；完整卡/横排
     * 仍应尊重用户选的对齐。
     */
    private int shapeAlign = ALIGN_FOLLOW;

    /** m310：外部（MusicCard 各形态）覆盖对齐；传 {@link #ALIGN_FOLLOW} 恢复用户偏好。 */
    public void setAlign(int align) {
        if (shapeAlign == align) return;
        shapeAlign = align;
        invalidate();
    }

    /*
     * m596（#7 清死参数）：删掉 m594 之后就不再被读的 shapeMaxLines / setLines()。
     *
     * 老语义是"歌词模式固定 3 行"，那是三行块时代的产物；m594 改成嘟嘟式滚动列表后，
     * 显示几行完全由可用高度与行缝决定，这个参数既读不到也不该被外部设定 ——
     * 留着只会让人以为"歌词模式的行数"还能调。CheckTimeMedia 里对它做反射断言
     * 的那段一并删掉（断言要锚需求，不能锚一个已经作废的字段）。
     */
    // m596：竖列渲染整套搬进 LyricRowsEngine，桌面与负一屏共用同一份。
    private final LyricRowsEngine engine = new LyricRowsEngine();

    /* m593 起：歌词的"当前句/上下文句"两支填色笔 + 两支描边笔（描边口径见 syncStrokePaints）。 */
    private final Paint pLyric;
    private final Paint pHint;
    private final Paint pNext;
    private final Paint pLyricEdge;
    private final Paint pNextEdge;

    private int lastColor = -1, lastSize = -1;
    /** m702：上一次打印过的歌词句索引（debug 包的可观测点，见 drawLyricBlock）。 */
    private int lastLoggedIdx = -2;

    private final MediaBridge.Listener listener = new MediaBridge.Listener() {
        @Override
        public void onMediaChanged(MediaBridge.State s) {
            invalidate();
            startTicker();   // m595：播起来了就把心跳拉回来
        }
    };

    private final LyricsRepo.Listener lyricListener = new LyricsRepo.Listener() {
        @Override
        public void onLyricsChanged() {
            invalidate();
            startTicker();   // m595：词到了就开始推进
        }
    };

    public LyricWidget(Context c) {
        super(c);
        pLyric = Ui.paint(c, 20, Ui.TEXT, 2);
        pHint = Ui.paint(c, 11, Ui.TEXT_FAINT, 1);
        pNext = new Paint(pLyric);
        // m480：描边笔从填色笔复制（字型/字号/抗锯齿一致），只改颜色与描边参数。
        pLyricEdge = new Paint(pLyric);
        pNextEdge = new Paint(pLyric);
        initEdgePaint(pLyricEdge);
        initEdgePaint(pNextEdge);

        engine.setInvalidateHook(this::invalidate);
        /*
         * m646（用户「是主页音乐卡片是白色的」）：桌面歌词卡是**画在卡面上**的，
         * 必须走 onCard=true —— 日间 #2A2A2A 深墨、夜间 #F0F0F0 近白。
         *
         * 原来这里漏了这一行，LyricRowsEngine.onCard 保持默认 false，于是
         * Ui.lyricColor(code, false) 走 onWall → WALL_INK #F0F0F0，**昼夜都是近白**。
         * 这就是「歌词当前依旧是白色」的真正原因 —— 不在主题白档位，也不在
         * applyStyle 的 pLyric（那条其实一直是对的），而在渲染引擎自己的字段。
         */
        engine.setOnCard(true);

        setOnClickListener(v -> {
            if (!MediaBridge.state().permitted) {
                try {
                    Intent i = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    getContext().startActivity(i);
                } catch (Throwable ignore) {
                }
            }
        });
    }

    @Override
    public String id() {
        return "lyric";
    }

    /** 歌词要在横屏上也能一眼扫到，占满两列。 */
    @Override
    public int spanX() {
        return 2;
    }

    @Override
    protected void onVisibilityChanged(android.view.View changed, int visibility) {
        super.onVisibilityChanged(changed, visibility);
        if (visibility == VISIBLE) startTicker(); else stopTicker();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        MediaBridge.addListener(listener);
        LyricsRepo.addListener(lyricListener);
        startTicker();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        MediaBridge.removeListener(listener);
        LyricsRepo.removeListener(lyricListener);
        stopTicker();
    }

    @Override
    public void onTick(long nowElapsed) {
        Context c = getContext();
        MediaBridge.poll(c);
        LyricsRepo.maybeFetch(c);
    }

    /*
     * m595（用户「歌词存在延迟，比歌慢了 1s」）：歌词不再等 onTick（每秒一次），
     * 自己按 200ms 心跳推进。
     *
     * 旧路径的账：onTick 1s → 平均晚 0.5s、最坏 1s；再叠上 1.2s 的换句滞回，
     * 密集段落里每句都被按住，屏幕上恒定落后一句。心跳改成 200ms 后，
     * 换句延迟上限 ≈ 200ms（心跳）+ 250ms（滞回）= 0.45s，平均 0.25s。
     * 只在「可见 + 在播 + 有词」时跑，暂停/分离立刻停，不占空转 CPU。
     */
    private final Runnable lyricTick = new Runnable() {
        @Override
        public void run() {
            if (!tickerOn) return;
            if (!MediaBridge.state().playing || LyricsRepo.state().lines == null) {
                stopTicker();
                return;
            }
            invalidate();
            postDelayed(this, LyricScrollPolicy.TICK_MS);
        }
    };
    private boolean tickerOn;

    private void startTicker() {
        if (tickerOn) return;
        tickerOn = true;
        removeCallbacks(lyricTick);
        postDelayed(lyricTick, LyricScrollPolicy.TICK_MS);
    }

    private void stopTicker() {
        tickerOn = false;
        removeCallbacks(lyricTick);
    }

    /**
     * m593：把描边笔（pLyricEdge / pNextEdge）同步到当前字号。
     *
     * 描边宽度是按字号算的（0.006 × 字号，下限 0.6dp），字号一旦被自适应改小，
     * 不重算就会留下"粗边包细字"的观感 —— 字越小越像糊成一团。
     * applyStyle 与字号自适应两条路都走这一个方法，口径只有一份。
     */
    private void syncStrokePaints(Context c) {
        float minPx = Ui.dpf(c, cn.aomcarfiled.data.LyricLayoutPolicy.STROKE_MIN_DP);
        pLyricEdge.setColor(Ui.darken(pLyric.getColor(),
                cn.aomcarfiled.data.LyricLayoutPolicy.STROKE_DARKEN));
        pLyricEdge.setTextSize(pLyric.getTextSize());
        pLyricEdge.setStrokeWidth(cn.aomcarfiled.data.LyricLayoutPolicy.strokeWidthPx(
                pLyric.getTextSize(), minPx) * 2f);
        pNextEdge.setColor(Ui.darken(pNext.getColor(),
                cn.aomcarfiled.data.LyricLayoutPolicy.STROKE_DARKEN));
        pNextEdge.setTextSize(pNext.getTextSize());
        pNextEdge.setStrokeWidth(cn.aomcarfiled.data.LyricLayoutPolicy.strokeWidthPx(
                pNext.getTextSize(), minPx) * 2f);
    }

    /** 上次落到 Paint 上的主题色快照，用于判断是否需要重贴（m327）。 */
    /** m593：上一次落到画笔上的自适应字号（避免每帧重复 setTextSize）。 */
    private int lastFitSp = -1, lastFitWant = -1, lastFitH = -1;

    private int lastAccent = 0;
    private boolean lastNight = false;

    /** 样式只在变化时落到 Paint 上（onDraw 内不许分配）。 */
    private void applyStyle(Context c) {
        int col = Prefs.lyricColor(c);
        int size = Prefs.lyricSizeSp(c);
        /*
         * m327：主题色也是"样式"，必须一起进缓存键。
         *
         * Ui.lyricColor(col) 内部会读 Ui.ACCENT / Ui.TEXT —— 而这两个是
         * 可变静态字段，换主题/切昼夜后值会变，但缓存键 (col,size) 不变，
         * 于是早退、Paint 停在旧颜色上。用户看到的就是「切了主题歌词不变色」。
         * 把当前强调色与昼夜标志并入比较即可，且只是两次静态读，无分配。
         */
        int accent = Ui.ACCENT;
        boolean night = Ui.nightPalette();
        if (col == lastColor && size == lastSize
                && accent == lastAccent && night == lastNight) return;
        lastColor = col;
        lastSize = size;
        lastAccent = accent;
        lastNight = night;
        /* m603：桌面歌词是画在卡面上的 —— 日间用深墨，不再白字压白卡。 */
        pLyric.setColor(Ui.lyricColor(col, true));
        /*
         * m700（D）：m645 那行诊断日志删掉。
         *
         * 它的使命是查明「歌词日间还是白的」——结论已落到 pLyric 的取色上（见
         * Ui.lyricColor(col, true) 与 engine.setOnCard(true)）。留着的话每次样式
         * 变化都会在 release 里打一行 logcat，既污染日志又让别人以为是运行期错误。
         */
        pLyric.setTextSize(Ui.sp(c, size));
        /*
         * m478（用户「白天模式歌词看不清」→ 追加「默认加细描边」）：
         * 歌词**没有卡面托底**，直接压壁纸，任何单一颜色都可能在某种壁纸上糊掉。
         * 加一道细描边能把笔画轮廓加厚一圈，亮/暗壁纸都更立得住。
         *
         * <h4>m480（用户「歌词加深使用同色更深的颜色，能看清就行」）</h4>
         * 描边色从「与填充同色」改成**同色加深一档**（{@link Ui#darken}）。
         * 同色描边只是把笔画整体加粗，遇到「字色≈壁纸色」的壁纸仍然糊；
         * 深一档的边能在字与背景之间造出一层过渡，视觉上就是"描了边"。
         * 系数 {@link LyricLayoutPolicy#STROKE_DARKEN} = 0.70：
         * 白字 #F0F0F0 → #A8A8A8、蓝字 #448AFF → #3061B2，两档都看得出是同一色系。
         *
         * <h4>为什么比例取 0.006 而不是 ClockWidget 的 0.0055</h4>
         * 时钟数字 64sp、笔画本来就粗，0.0055 够用；歌词默认 20sp，同样比例下
         * 描边绝对宽度只有约 0.2px，几乎看不见。取 0.006 并给 0.6dp 的下限，
         * 保证小字号档也有一道实边。
         *
         * 全部在 applyStyle 里做（有缓存键，只在样式变化时执行），
         * onDraw 路径不新增任何分配，2G 红线不受影响。
         */
        /*
         * m480（用户「歌词加深使用同色更深的颜色，能看清就行」）：
         * 填色笔退回纯 FILL，描边交给 pLyricEdge（同色加深）。
         *
         * <h4>为什么要两支笔、不能一支 FILL_AND_STROKE</h4>
         * FILL_AND_STROKE 的描边色就是填充色，只能"加粗"不能"加深"。
         * 拆开后：边缘比字心深一档 → 字与壁纸之间多一层过渡，
         * 遇到「字色≈壁纸色」的壁纸也分得开。画序是先边后填（见 drawLine），
         * 所以描边只在外圈露一薄层，看起来是干净的深边，不是双层字。
         *
         * <h4>描边宽度取可见外扩量的两倍</h4>
         * 先边后填会盖掉描边的内半边，真正露出来的是 strokeWidth/2。
         * 所以这里按 strokeWidthPx 算出目标可见宽度后再乘 2，
         * 视觉厚度才与 m478 定下的 0.6dp 下限一致。
         */
        pLyric.setStyle(android.graphics.Paint.Style.FILL);
        pNext.setStyle(android.graphics.Paint.Style.FILL);
        /* m593：描边笔同步收口到 syncStrokePaints，自适应改字号后也走同一条路。 */
        syncStrokePaints(c);
    }

    /**
     * m480：把一支笔配置成「只描边」的画笔（构造期调一次）。
     *
     * <p>颜色/字号/宽度随样式在 {@link #applyStyle} 里更新，这里只定不变的
     * 那些：STROKE 样式、ROUND 接头 —— MITER 会在「1、4、7」这类锐角上
     * 戳出小尖刺（ClockWidget.applyInkWeight 同一取舍）。
     */
    private static void initEdgePaint(Paint p) {
        p.setStyle(android.graphics.Paint.Style.STROKE);
        p.setStrokeJoin(android.graphics.Paint.Join.ROUND);
        p.setStrokeCap(android.graphics.Paint.Cap.ROUND);
    }

    /**
     * m592：歌词块只在本 View 的矩形里画。
     *
     * 用户报「字叠在一起、糊成一团」：不管根因是字号被放大还是排版算高了一行，
     * 只要绘制越界就会压到卡片的歌名/进度条上，视觉上就是两层字摞一起。
     * 这里在进入歌词绘制前裁一刀，保证**任何字号配置下都不会糊出去**；
     * 排版本身仍按「放不下就少一行」处理（不裁剪半行）。
     */
    @Override
    protected void onDraw(Canvas cv) {
        int save = cv.save();
        cv.clipRect(0, 0, getWidth(), getHeight());
        try {
            drawLyricBlock(cv);
        } finally {
            cv.restoreToCount(save);
        }
    }

    /** 原来的 onDraw 主体（裁剪只是外壳，内容一行没动）。 */
    private void drawLyricBlock(Canvas cv) {
        if (w <= 0 || h <= 0) return;

        Context c = getContext();
        // m752：高大歌词卡（如仪表盘模式）自动切为 5 行窗口，避免大屏只稀稀拉拉放 3 句。
        engine.setVisibleRows(h >= Ui.dp(c, 200)
                ? LyricScrollPolicy.GARDEN_ROWS : LyricScrollPolicy.VISIBLE_ROWS);
        MediaBridge.State st = MediaBridge.state();
        applyStyle(c);
        /*
         * m310：形态可以压过用户偏好（见 setAlign/setLines 的注释）。
         * ALIGN_FOLLOW = 沿用 Prefs.lyricAlign；歌词模式强制居中。
         */
        boolean alignLeft = shapeAlign == ALIGN_FOLLOW
                ? Prefs.lyricAlign(c) == 1
                : shapeAlign == ALIGN_START;
        LyricsRepo.State ls = LyricsRepo.state();


        /*
         * 通知词优先：播放器自己掐的行，精度比我们按进度推的高。
         * m596：走与在线词同一套渲染器（StaticLayout 折行 ≤2、居中、主题色），
         * 只是不滚动 —— 以前它是一块独立的多行文本，观感和在线词对不上。
         */
        if (!ls.hidden && st.lyric.length() > 0) {
            int fitSp = LyricLayoutPolicy.fitTextSp(Prefs.lyricSizeSp(c), h, Ui.sp(c, 1f),
                    Ui.dpf(c, LyricScrollPolicy.GAP_MIN_DP));
            if (fitSp > 0) {
                engine.layoutSingle(c, w - Ui.dpf(c, 4), h, fitSp, st.lyric, alignLeft);
                engine.draw(cv, c, Ui.dpf(c, 2), 0f, w - Ui.dpf(c, 4), h);
            }
            return;
        }

        // 在线词（2026-11-05 对齐野菜媒体卡）：多行歌词窗口——当前行强调色放大居中，
        // 前后行弱化小字，随进度滚动；高度不够时只保留当前句。
        /*
         * m594（用户「歌词你参考嘟嘟重做吧」）：在线词改成**逐行滚动的歌词列表**，
         * 结构与口径照嘟嘟的 MusicLrcView（com.dudu.autoui...minimalism.item.music）：
         *
         *   1. 每一句都排进同一条竖列（不是"当前句放大 + 前后弱化"的三行块）；
         *   2. 相邻两句的**中心距** = (上一句高 + 本句高) / 2 + 行缝（嘟嘟式间距）；
         *   3. 当前句只换颜色（同字号），整列按线性补间滚到"当前句居中"；
         *   4. 每句折行上限 2 行（嘟嘟 attr 8 默认 2）；
         *   5. 滚动时长 500ms、LinearInterpolator（嘟嘟 integer j = 500）。
         *
         * 与嘟嘟的差异只有一处：行缝。嘟嘟 dimen fp = 16dp（它的卡够高），我们的歌词区
         * 只有 ~120px，16dp 会让一屏只剩两行，所以按"一屏三行"反算 —— 见 LyricScrollPolicy。
         */
        if (!ls.hidden && ls.lines != null && !ls.lines.isEmpty()) {
            long lyricDur = ls.lines.get(ls.lines.size() - 1).t;
            long rest = LyricsRepo.restoredPosition(st);
            long nowPos = rest >= 0 ? rest : LyricTimePolicy.effectivePosition(
                    st.position > 0, MediaBridge.nowPosition(), lyricDur, st.duration);
            int idx = LyricsRepo.lineAtStable(ls.lines, nowPos - Prefs.lyricOffsetMs(c),
                    android.os.SystemClock.elapsedRealtime());
            int fitSp = LyricLayoutPolicy.fitTextSp(Prefs.lyricSizeSp(c), h, Ui.sp(c, 1f),
                    Ui.dpf(c, LyricScrollPolicy.GAP_MIN_DP));
            if (fitSp <= 0) return;
            /*
             * m702：换句索引的可观测点（仅 debug 包）。
             *
             * 「歌词到底有没有在滚动」此前只能靠肉眼看截图，而截图在自动流程里
             * 读不出来。打一行 idx/pos 就能证明 MediaBridge 的进度真的推进到了下一句 ——
             * 帧耗数字只有在"确实发生换句"时才有意义。
             */
            if (cn.aomcarfiled.BuildConfig.DEBUG && idx != lastLoggedIdx) {
                lastLoggedIdx = idx;
                android.util.Log.d("aomcarfiled.LyricIdx",
                        "idx=" + idx + " pos=" + nowPos + " lines=" + ls.lines.size());
            }
            engine.layoutLines(c, w - Ui.dpf(c, 4), h, fitSp, ls.lines, idx, alignLeft);
            engine.draw(cv, c, Ui.dpf(c, 2), 0f, w - Ui.dpf(c, 4), h);
            return;
        }

        /*
         * 没有词的空态，四种各说各的话：没授权是"去开权限"；在取是"正在找"；
         * 用户隐藏了是"按你的要求"；真没有是"这首没有词"。
         */
        String hint;
        String hint2 = null;
        if (!st.permitted) {
            hint = "开启通知使用权后显示歌词";
        } else if (!st.available) {
            // m74：未播放提示简化（用户）——只留「等待播放」，第二行
            // 「音乐开始播放后，这里会跟着走」退场
            hint = "等待播放";
        } else if (ls.hidden) {
            hint = "已按你的要求不显示这首的歌词";
        } else if (ls.fetching) {
            hint = "正在找歌词…";
        } else {
            hint = "这首歌没有找到歌词";
            hint2 = "长按这张卡可以换词源";
        }

        /*
         * m700（D）：空态文案与歌词走同一套字号口径。
         *
         * 旧写法把 pHint 的 11sp 硬绑在构造里，再用固定 6dp 当行距 —— 卡被拖矮时
         * 两行提示会顶到卡边，与歌词区「放不下就收字号」的行为不一致。现在字号按
         * 可用高度反算（fitTextSp），行距按 LINE_RATIO，与歌词块同一把尺子。
         */
        int hintWant = 11;
        int hintSp = LyricLayoutPolicy.fitTextSp(hintWant, h * 0.5f, Ui.sp(c, 1f),
                Ui.dpf(c, LyricScrollPolicy.GAP_MIN_DP));
        if (hintSp <= 0) hintSp = LyricLayoutPolicy.MIN_TEXT_SP;
        float hintPx = Ui.sp(c, hintSp);
        if (Math.abs(pHint.getTextSize() - hintPx) > 0.01f) pHint.setTextSize(hintPx);
        float hintAscent = pHint.ascent(), hintDescent = pHint.descent();
        float oneLine = hintDescent - hintAscent;
        float gap = hintPx * (LyricLayoutPolicy.LINE_RATIO - 1f);
        float blockH = hint2 == null ? oneLine : oneLine * 2f + gap;
        float firstBase = (h - blockH) / 2f - hintAscent;
        drawCentered(cv, pHint, hint, firstBase);
        if (hint2 != null) drawCentered(cv, pHint, hint2, firstBase + oneLine + gap);
    }

    /** 一行文字水平居中（超宽时先省略，再按省略后的实际宽度居中）。 */
    private void drawCentered(Canvas cv, Paint p, String s, float base) {
        String t = Ui.ellipsize(p, s, w);
        cv.drawText(t, (w - p.measureText(t)) / 2f, base, p);
    }
}
