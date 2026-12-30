package cn.aomcarfiled.card;

import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import cn.aomcarfiled.data.MediaRowCover;
import cn.aomcarfiled.data.MediaShape;
import cn.aomcarfiled.data.Prefs;
import cn.aomcarfiled.ui.Ui;
import cn.aomcarfiled.widget.LyricWidget;
import cn.aomcarfiled.widget.MediaControls;
import cn.aomcarfiled.widget.MediaSeekBar;
import cn.aomcarfiled.widget.MediaTitleView;
import cn.aomcarfiled.widget.MediaWidget;
import cn.aomcarfiled.widget.MusicFxView;

/**
 * m310：音乐组件 —— **一个组件、三种形态**（用户「重新定义音乐组件，123 三种布局，
 * 增加一个左滑卡片变成歌词模式卡片」）。
 *
 * <h3>三形态（与设计稿一一对应）</h3>
 *
 * <pre>
 *   ① FULL  完整竖卡：工具行 → 大封面 → 歌名/歌手 + 歌词双行 → 进度条 → 底部三键
 *   ② ROW   横向窄卡：左小封面 → 歌名/歌手 → 右侧小控制组 → 进度条（一行式）
 *   ③ MINI  极矮档：只保留可辨的封面与播放键
 * </pre>
 *
 * <p>m399（用户「删除歌词卡」）：第 ④ 档「LYRIC 歌词模式」已移除 —— 整卡翻成
 * 「当前句大标题」那种看法不再提供。大卡里的歌词预览条（≥200dp 自动出现）
 * 保留不变，见 {@link MediaShape#lyricVisible(int)}。
 *
 * <h3>为什么合并成一张卡，而不是保留 media/mini/lyric 三张</h3>
 *
 * 原来三张卡各自的职责是「补丁式分工」：mini 是"矮格也能操作播放器"，
 * lyric 是"词可以单独去窄列"。用户要的是**同一个播放器的三种看法**，
 * 三者共享全部数据（同一个 MediaBridge）、共享同一批绘制积木
 * （MediaWidget / MediaControls / LyricWidget）—— 拆成三张卡等于让用户
 * 自己选"我要哪种"，而这件事本来就该由卡片自己按空间和手势决定。
 *
 * 旧 id（mini / lyric）由 {@link cn.aomcarfiled.widget.WidgetRegistry#migrate}
 * 折成 media，桌面数据不丢。
 *
 * <h3>形状自动、模式手动</h3>
 *
 * - ①② 由**尺寸**决定（够高就完整卡，压矮了就横排）：拖白条是高频动作，
 *   不该每拖一次还要再选一次形态。口径见 {@link MediaShape#autoFor}。
 * - ③ 由**左滑**触发并落盘：那是语义切换（我要看词），不是改大小。
 *   自动推断做不到也不该做。见 {@link MediaShape#nextOnSwipeLeft}。
 *
 * <h3>2G 红线</h3>
 *
 * 三形态共用**同一批子 View**（不 new 三套）：切换形态只改
 * LinearLayout 的方向、权重、可见性、LayoutParams，一次切形态不产生新 View、
 * 不产生位图。唯一的额外常驻是一个指向自身的 {@code swipeRunnable}（复用，
 * 每次手势不新建）。
 */
public class MediaCard extends CardView {


    /**
     * 底行进度条占的高度（dp）。m315。
     *
     * 14dp 的来由：轨道 3dp + 游标直径 8dp + 上下各 1.5dp 呼吸。压到 10dp 以下
     * 游标就会被卡片裁边（中卡的卡高本来就只有 120~200dp）；再往上是白多占
     * 歌名一行的高度。取中：够放下游标，又不至于把中卡的字挤走。
     */
    private static final int SEEK_ROW_DP = 14;
    /**
     * m352：三键控件行高度（dp）。
     *
     * <h4>为什么从 42 加到 46</h4>
     *
     * 用户「把音乐进度条移到三键上方，并优化内部间隔使其更均匀紧凑」。
     * 42dp 里要排「上留白 4 + 轨道 3 + 轨道到键 11 + 键区 + 下留白 4」，
     * 键区只剩 20dp、按钮半径 9.2dp（原来 16.1），肉眼可见地缩小。
     *
     * 用户选择「保住按钮尺寸，控件行加高」，于是 42 → 46dp：多出的 4dp
     * 正好把键区补回 24dp，半径维持 16.1dp。
     *
     * <h4>这 4dp 从哪来</h4>
     *
     * 不从封面或歌词里抠 —— 大卡是「media 权重 1 + lyric 固定 + controls 固定」，
     * controls 长高 4dp，media 的权重会自然让出这 4dp（封面略小一点），
     * 歌词区高度由公式算、不受影响。歌词模式同理：底行 46dp，歌词仍吃剩余。
     */
    private static final int CONTROLS_ROW_DP =
            cn.aomcarfiled.data.MediaControlsGeometry.ROW_DP;
    /**
     * m318：小卡显示歌名的最小**卡片**宽度（dp）。
     *
     * 小卡横排 = 封面权重1 + 三键固定 140dp。卡片宽到 260dp 时媒体块约剩
     * 120dp，够放下 64dp 封面 + 8dp 缝 + 一段可辨认的歌名；再窄歌名只会
     * 缩成省略号，不如不画。小白条把组件区拖宽后越过这条线，歌名自动出现。
     */
    private static final int MINI_TITLE_MIN_W_DP = 260;

    /**
     * m319：中卡封面宽度随卡片宽度线性放大，夹在 [88, 120]dp。
     *
     * 白条拖宽组件区后卡片变宽，封面按比例长一点（上限 120dp，避免吃掉
    /**
     * m351（用户「中卡封面大小采用大卡封面的起始大小」）：中卡封面改为
     * <b>与大卡同一套口径</b>：72~96dp，随卡宽线性插值。
     *
     * <h4>改之前为什么要改</h4>
     *
     * 旧口径是 88~120dp（卡宽 240→88、360→120）。而大卡封面在
     * {@code MediaWidget} 里上限只有 <b>96dp</b>。于是出现荒谬的倒挂：
     *
     * <pre>
     *   中卡最宽时封面 120dp
     *   大卡 160dp 时封面 96dp        ← 卡变大了，封面反而小了 24dp
     * </pre>
     *
     * 用户拖动白条跨过档位时，看到的就是"封面突然缩一下"。用户要的
     * 「中卡采用大卡的起始大小」正是消除这个跳变：两档共用同一区间，
     * 跨档时封面连续不跳。
     *
     * <h4>为什么下限是 72</h4>
     *
     * 大卡封面的历史下限就是 72dp（横排分支 {@code min(72dp, ...)}）。取同一个
     * 数，保证"中卡最窄 → 大卡最矮"这条路径上封面只会变大、不会变小。
     */
    private static final int ROW_COVER_MIN_DP = 72;
    /**
     * m377：中卡封面宽度上限 96→80dp。
     *
     * 旧值按"封面占满左列、右列放歌名+三键"定的。改三列后封面/文字/三键
     * 平起平坐，嘟嘟实测封面约占卡宽 1/4（488px 里 84px≈56dp）。80dp 是
     * 在"够看清封面"与"给歌名让位"之间的折中——再小就失去封面意义。
     */
    private static final int ROW_COVER_MAX_DP = 80;
    /** 歌手在此宽度（右列 dp）以上才显示，防止被挤成省略号。 */
    private static final int ROW_ARTIST_MIN_W_DP = 160;
    /** m377：两行模式下歌手独占一行，宽度门槛降到 72dp。 */
    private static final int ROW_ARTIST_MIN_W_DP_TWO_LINE = 72;
    /** m320：中卡标题单行高度（歌名+歌手同一行）。 */
    private static final int ROW_TITLE_H_DP = 26;
    /**
     * m377：中卡**两行**标题高度（歌名在上、歌手在下，照嘟嘟无界小卡）。
     *
     * 42dp = 歌名 13sp 字框约 19dp + 缝 2dp + 歌手 11sp 字框约 16dp，
     * 再留一点呼吸。比单行 26dp 高 16dp，从底行进度条那里补回来
     * （进度条从横跨整卡降级为中间列内的一行）。
     */
    private static final int ROW_TITLE_TWO_LINE_DP = 42;
    /**
     * m325：大卡歌词区固定高度（两行小字）。
     *
     * 原来歌词参与权重分配（media 1.5 / lyric 1），200dp 歌词一出现就按比例
     * 分走 media 的高度，导致"卡变高、封面反而变小"的倒挂（实测 160dp=104px
     * 但 220dp=91px）。改成固定高度后 media 独占剩余，封面随卡高单调变化。
     */
    private static final int LYRIC_H_DP = 58;

    /**
     * m402：大卡歌词区最多占卡高的比例。
     *
     * <p>参考图实测歌词区占 27.6%，这里放到 35% 留缓冲 —— 卡片被拉得很高时
     * 歌词不该无限长（否则一行字会被摊成稀稀落落的几行），封顶后剩余高度
     * 归封面与留白。
     */
    private static final float LYRIC_MAX_RATIO = 0.35f;

    /**
     * m414：歌词区最小高度（dp）—— **保底一行**，刚过 200dp 门槛时用。
     *
     * <p>21dp 的来由：LyricWidget 的行高是 {@code 字号 × 1.38}
     * （见 LyricWidget.onDraw 里的 lineH），默认字号 15sp 下为
     * 15 × 1.38 ≈ 20.7dp，取 21 让一行字连同上下呼吸完整放得下。
     *
     * <p>为什么需要保底：旧公式 over×0.8 在 208dp 时只给 6dp，
     * 连一行都放不下，文字被进度条压住 —— 用户报的"歌词没正常显示"。
     */
    private static final int LYRIC_MIN_LINE_DP = 21;

    /**
     * m402：大卡封面边长 = 卡宽 × 这个比例（参考图实测 32.5%）。
     *
     * <p>为什么按宽度而不是高度：按高度算时"卡越高封面越大"，305dp 卡上
     * 封面会吃满 96dp（占高度 61%），歌名被挤到角落、歌词只剩一条缝。
     * 参考图的版式是封面小而克制、歌词占主体，边长必须与高度解耦。
     */
    private static final float COVER_W_RATIO = 0.32f;
    /**
     * m326：中卡封面与右列之间的分隔（dp）。
     *
     * 用户「中卡当前歌名依旧紧贴封面，需要有分隔」——加在右列整体上，
     * 歌名与三键共用同一条左基线，一起让开封面。
     */
    private static final int ROW_COL_GAP_DP = 8;
    /*
     * m413：原 rowHeightForApply 字段已删除。
     *
     * 它当初（m383）是为了避开 appliedH 在断言路径下滞后一轮的问题 ——
     * 但根因是形态判定读旧高度，本次已在 applyShape 里改成用参数 h
     * 直接算、并把 hDp 显式传给 apply*()，字段本身就没必要存在了。
     * 留着只会多一个可能被误用的过期状态。
     */

    private final MediaWidget media;
    private final MediaControls controls;
    private final LyricWidget lyric;
    private final MusicFxView fx;

    /**
     * m315：横穿卡片下缘的进度条（中卡 / 歌词模式底行共用）。
     *
     * 与 {@code controls} 里那条顶部进度条是**两套**：那条画在控件组自己的顶部，
     * 只有整宽的大卡才等于"整卡宽度"；中卡的控件组只占右边一段，画不出
     * "从封面左下开始"的线。见 {@link MediaSeekBar} 的类注释。
     */
    private final MediaSeekBar seek;

    /**
     * m315：横向的「条带」容器，被三种形态复用：
     *
     *   中卡   → 装 media | controls（上段，权重占满）
     *   小卡   → 装 media | controls（同上，只是没有进度条）
     *   歌词模式 → 装 media | seek | controls（底部 42dp 紧缩行，三样上下平齐）
     *
     * <h4>为什么必须有它</h4>
     *
     * LinearLayout 的方向是整组的。中卡要「上段左右并排、下段一条进度」，歌词模式要
     * 「上段歌词、下段三样并排」—— 这两种结构的共同点是"卡内既有横排又有竖排"，
     * 单靠 col 一个 LinearLayout 做不到，必须有一个横排的子容器。
     *
     * 三种形态共用一个容器而不是各建一个：容器本身零绘制、零状态，复用省一个常驻 View
     * （2G 红线）；而且切形态时只搬它的孩子，容器自己的 LayoutParams 改一下就行。
     */
    private final LinearLayout strip;

    /**
     * m317 建、m377 改语义：中卡中间列 —— 竖排装「歌名/歌手（title）+ 进度条（seek）」。
     *
     * <h4>m377 为什么要改它的内容（原为 title + controls）</h4>
     *
     * 照嘟嘟无界小卡：三键独占最右一列，进度条挪到歌名下方。于是中间列
     * 从「title + 三键」变成「title + seek」，三键直接挂 strip 右侧。
     *
     * <p>为什么复用 rightCol 这个字段而不是新建：它本来就是零绘制的竖排容器，
     * 中卡需要"外横（strip）内竖（文字两行）"，LinearLayout 方向是整组的，
     * 必须有一层这样的容器。复用省一个常驻 View（2G 红线），切形态只搬孩子。
     */
    private final LinearLayout rightCol;

    /** m317：中卡右列顶部的歌名/歌手，纯文字视图（见 {@link MediaTitleView}）。 */
    private final MediaTitleView title;

    /** 已套用的形态（-1 = 还没套过，第一次必定套用）。 */
    private int appliedShape = -1;
    private int appliedW = -1;
    private int appliedH = -1;

    /**
     * m684：上次应用形态时的导航态。
     *
     * <p>导航态与常规态的歌词门槛不同（156dp vs 200dp），但切态时**卡的宽高
     * 完全不变** —— onSizeChanged 不会触发，applyShape 的早退判据里也没有导航态，
     * 于是歌词区停在切换前的显隐状态。用户报「导航模式下一行都不显示」正是这个：
     * 进导航后门槛降到 156 本该出现一行，卡却没重算，歌词区仍是 0 高。
     * 把导航态纳入早退判据后，切态必定重走一遍。
     */
    private boolean appliedNav = false;

    /**
     * m684：导航态变化 → 主动重排一次。
     *
     * <p>为什么 post 而不是直接调：广播回调可能在测量/布局过程中（10019 与其它
     * 分片 1Hz 交替到达），此刻 requestLayout 会被 ViewRootImpl 丢弃 ——
     * 与 onSizeChanged 里那条 m414 的教训同一原因。
     */
    private final Runnable navSync = new Runnable() {
        @Override public void run() {
            post(shapeSync);
        }
    };

    private final Runnable shapeSync = new Runnable() {
        @Override public void run() {
            applyShape(getWidth(), getHeight());
        }
    };

    /**
     * m403：上次应用形态时歌词区是否可见。
     *
     * <p>onSizeChanged 用它判断"这次尺寸变化会不会改变版面结构"。
     * 只比 shape + 宽度不够：歌词显隐的翻转发生在 200dp 门槛，
     * 那时 shape 仍是 FULL 不变，但排版要从"组+三键"变成"组+歌词+进度+三键"。
     */
    private boolean appliedLyricOn = false;
    private boolean appliedFx = false;

    /**
     * m408（用户「小卡变大卡，需要合理调整组件动画，确保动画一致性」）：
     * 跨档用 **FLIP** 逐组件过渡，而不是整卡淡入淡出。
     *
     * <h4>为什么放弃整卡淡出淡入（m375 方案 Y）</h4>
     *
     * m375 写了 {@code switchWithFade}（整卡 alpha 0 → 换版 → alpha 1），
     * 但**从未接上调用点** —— 全工程搜不到一处调用，所以跨档一直是瞬间重排，
     * 用户看到的跳变正是"功能写了没生效"。
     *
     * 而且即便接上，整卡淡出在拖动时也不成立：用户拖白条连续跨档，卡片会
     * 反复闪一下，比跳变更难受。整卡淡入淡出只适合"点击切换"这类离散操作。
     *
     * <h4>FLIP 是什么</h4>
     *
     * <pre>
     *   First  → 重排前，记下每个组件的窗口坐标
     *   Last   → applyShape 重排，组件到了新位置
     *   Invert → 立刻把 translationY 设成 (旧Y − 新Y)，视觉上回到旧位置
     *   Play   → 动画把 translationY 归零，组件从旧位置"长"到新位置
     * </pre>
     *
     * <h4>为什么 FLIP 比"给容器加动画"好</h4>
     *
     * 跨档时三块各走各的路：封面几乎不动、歌名从无到有、三键从右侧挪到底部。
     * 整卡动画只能让它们同时淡出淡入，看不出"谁从哪来"。FLIP 是逐组件的，
     * 三键真的会从封面右边滑到下方，视觉上能看懂版面怎么重排的。
     *
     * <h4>2G 红线</h4>
     *
     * 只改 translationY / alpha / scaleX-Y —— 这些都是**渲染变换**，
     * 由 RenderNode 在合成阶段应用，不触发 measure、不触发 onDraw 重绘。
     * 拖动跨档时每帧只写几个属性，比重新 measure 一整棵子树便宜得多。
     */
    private static final long FLIP_MS = 220L;

    /**
     * FLIP 的快照：重排前每个参与过渡的组件**相对本卡**的绝对顶端 Y + 是否可见。
     *
     * <h4>m432：必须用"相对卡的绝对 Y"，不能用 getTop()</h4>
     *
     * 用户「负一屏返回主页，三键动画不对劲」。
     *
     * <p>getTop() 是**相对父容器**的坐标，而这些组件在跨档时会换父容器：
     *
     * <pre>
     *   MINI  controls 挂在 strip（横向，与封面并排）
     *   ROW   controls 挂在 col  （纵向，沉底）
     *   FULL  controls 挂在 col  （纵向，沉底）
     * </pre>
     *
     * 于是 flipCapture 记的是"在 strip 里的 top"、flipPlay 算的是"在 col 里的 top"，
     * 两个数根本不是一个坐标系，差值 dy 没有物理意义 —— 三键会先被 translationY
     * 推到某个荒谬的位置，再 220ms 动画"归位"，看起来就是"动画不对劲"。
     *
     * <p>相对卡的绝对 Y 消除了父容器差异：无论挂在哪一层，都换算到同一个基准。
     * 这也是 FLIP 的正确做法 —— First 与 Last 必须在同一坐标系里比。
     */
    private final float[] flipFromY = new float[4];
    private final int[] flipFromVis = new int[4];
    /** 参与过渡的组件，顺序固定：media / title / seek / controls。 */
    private View[] flipViews() {
        return new View[]{media, title, seek, controls};
    }

    /**
     * 把子 View 的顶端换算到**本卡坐标系**（累加各级父容器的 getTop）。
     *
     * <p>累加而不是用 getLocationInWindow / getLocationOnScreen：那两个读的是
     * 窗口坐标，负一屏切换、Activity 转场期间窗口原点会变，反而引入新的偏差。
     * 本卡自己的位置不动，相对它累加才是稳定的。
     *
     * <p>只累加到 this 为止；遇到 null 或已在卡外就停，不会死循环。
     */
    private float topInCard(View v) {
        if (v == null) return 0f;
        float y = v.getTranslationY();
        View cur = v;
        while (cur != null && cur != this) {
            y += cur.getTop();
            android.view.ViewParent p = cur.getParent();
            cur = (p instanceof View) ? (View) p : null;
        }
        return y;
    }

    /** First：重排前记录位置（本卡坐标系，跨父容器可比）。 */
    private void flipCapture() {
        View[] vs = flipViews();
        for (int i = 0; i < vs.length; i++) {
            flipFromVis[i] = vs[i].getVisibility();
            flipFromY[i] = topInCard(vs[i]);   // m432：绝对 Y，不用 getTop()
        }
    }

    /**
     * Invert + Play：重排后按差值把组件"放回旧位置"再动画归位。
     *
     * <p>位移小于 1dp 的组件不参与（例如只是一像素抖动），避免无意义动画。
     */
    private void flipPlay() {
        View[] vs = flipViews();
        float density = getResources().getDisplayMetrics().density;
        float minShift = density;   // 1dp
        for (int i = 0; i < vs.length; i++) {
            View v = vs[i];
            boolean wasVisible = flipFromVis[i] == View.VISIBLE;
            boolean isVisible = v.getVisibility() == View.VISIBLE;

            // 新出现的组件：从"下方 8dp + 透明"淡入
            if (!wasVisible && isVisible) {
                v.setTranslationY(minShift * 8);
                v.setAlpha(0f);
                v.animate().translationY(0f).alpha(1f)
                        .setDuration(FLIP_MS).start();
                continue;
            }
            // 消失的组件：立刻隐藏（它已经 GONE，无需动画）
            if (wasVisible && !isVisible) continue;
            if (!isVisible) continue;

            /*
             * m432：newY 也走 topInCard —— 与 flipCapture 同一坐标系。
             * 用 getTop() 的话，跨档换父容器后两个数不可比，dy 毫无意义。
             */
            float newY = topInCard(v);
            float dy = flipFromY[i] - newY;
            // 位置没变就只剩透明度可能从 0 回来
            if (Math.abs(dy) < minShift) {
                if (v.getAlpha() < 1f) {
                    v.animate().alpha(1f).setDuration(FLIP_MS).start();
                }
                continue;
            }
            v.setTranslationY(dy);   // Invert：视觉回到旧位置
            v.animate().translationY(0f).alpha(1f)
                    .setDuration(FLIP_MS).start();
        }
    }

    /** 取消进行中的过渡，防止连续跨档时动画叠加。 */
    private void flipCancel() {
        for (View v : flipViews()) {
            v.animate().cancel();
            v.setTranslationY(0f);
            v.setAlpha(1f);
        }
    }

    private final Runnable relayout = () -> applyShape(getWidth(), getHeight());


    public MediaCard(Context c) {
        super(c);
        media = new MediaWidget(c);
        // m389：恢复封面显示（用户「给音乐卡片增加封面，需要自适应」）。
        // 自适应缩放走 m385/m387 的 drawBitmapRoundFit（contain，已修 CLAMP 溢出），
        // setHideCoverArt 开关保留但默认 false，将来再删/显隐藏只改这一处。
        controls = new MediaControls(c);
        lyric = new LyricWidget(c);
        seek = new MediaSeekBar(c);

        /*
         * 横排条带容器。**常驻不 new**（2G 红线）：它平时就是一个空的 LinearLayout，
         * 三种形态按需把 media / seek / controls 搬进去或搬回 col。
         * 搬动 View 只是改 parent，不产生新对象。
         */
        strip = new LinearLayout(c);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setClipChildren(true);
        strip.setGravity(Gravity.CENTER_VERTICAL);

        // 右列容器与标题视图：只在中卡出现，其余形态保持 GONE（常驻，不 new）。
        rightCol = new LinearLayout(c);
        rightCol.setOrientation(LinearLayout.VERTICAL);
        rightCol.setClipChildren(true);
        title = new MediaTitleView(c);

        // 三块都进 col，顺序固定（LinearLayout 顺序即绘制顺序）：
        // media 在上、lyric 居中、seek 与 controls 沉底。各形态只改方向/权重/可见性。
        /*
         * m440：media 的**构造期**初始 LayoutParams 不能是 MATCH_PARENT 宽
         * （用户「负一屏返回主页封面存在跳动」，现象是"封面右向左一跳"）。
         *
         * <h4>为什么</h4>
         *
         * 旧实现和 lyric 共用一个 addWeighted，得到 MATCH_PARENT × 0 × weight。
         * 而 applyShape 是通过 post 排到下一帧执行的，于是**首帧布局**里
         * media 还是 MATCH_PARENT —— strip 是横向 LinearLayout，media 会吃满
         * 整个宽度、把 weight=1 的 rightCol 挤到最右（甚至挤出可视区）。
         * 等 lpOf(media, coverEdge, coverEdge) 生效，media 缩回左边正方形、
         * rightCol 回到左侧 —— 视觉上就是**封面从右侧一个宽块缩回左边**。
         *
         * 实测（负一屏返回）：
         * <pre>
         *   BEFORE mediaLP w=-1 h=-1 wgt=0.0 stripChildCount=2 mediaIdx=0
         *   （-1 = MATCH_PARENT，此刻还没被 lpOf 修正）
         * </pre>
         *
         * 所以构造期就给一个保守的正方形（MIN_EDGE_DP=48dp），
         * 首帧顶多偏小一点，不会横向撑开再缩回。
         */
        android.widget.LinearLayout.LayoutParams mlpInit =
                new android.widget.LinearLayout.LayoutParams(
                        Ui.dp(c, cn.aomcarfiled.data.MediaCoverEdge.MIN_EDGE_DP),
                        Ui.dp(c, cn.aomcarfiled.data.MediaCoverEdge.MIN_EDGE_DP));
        col.addView(media, mlpInit);
        addWeighted(col, lyric, 1f);
        col.addView(seek, new android.widget.LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(c, SEEK_ROW_DP)));

        android.widget.LinearLayout.LayoutParams clp =
                new android.widget.LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(c, CONTROLS_ROW_DP));
        col.addView(controls, clp);

        // m110：漂飞粒子叠在整张卡上，不进 col 的权重分配；不消费触摸。
        fx = new MusicFxView(c);
        addView(fx, new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        /*
         * m399（用户「删除歌词卡」）：这里原本是 installLyricTap()，
         * 给歌词区挂「点一下就切进歌词模式」的点击。
         *
         * 删掉它而不是留着空函数：点击落点没了，那个 OnClickListener 就成了
         * 「点了没反应」的死按钮 —— 且它会**接管** LyricWidget 自己的授权引导
         * 点击（见旧代码），于是未授权用户连去开通知使用权都点不进去。
         * LyricWidget 自身的 OnClickListener 照常生效，授权引导不受影响。
         */

        // m684：导航态切态时卡尺寸不变，靠这个监听补一次重排（见 appliedNav 注释）。
        cn.aomcarfiled.data.NavCardStore.addListener(navSync);
    }

    @Override
    protected void onDetachedFromWindow() {
        cn.aomcarfiled.data.NavCardStore.removeListener(navSync);
        removeCallbacks(shapeSync);
        super.onDetachedFromWindow();
    }

    // ------------------------------------------------------------ 生命周期

    @Override
    protected void onSizeChanged(int nw, int nh, int ow, int oh) {
        super.onSizeChanged(nw, nh, ow, oh);

        /*
         * 形态的增减不能在 onSizeChanged 里直接做：此刻 requestLayout 会被
         * ViewRootImpl 丢掉（isLayoutRequested == true，认为本轮已安排）。
         * 实测表现是「歌词退场后媒体块不回填、控件行底下悬一截空白」。
         * post 到下一帧才落地 —— 与 m104 起 MediaCard 的既有教训一致。
         */
        if (nw != appliedW || nh != appliedH) {
            /*
             * m403（用户「拖动卡片 UI 一直在跳动」）：只有**形态真的会变**才重排。
             *
             * 原来只要尺寸变一个像素就 post 一次 relayout。拖动时卡高每帧都在变，
             * 于是每帧都跑一次完整的 applyXxx（重设 LayoutParams、重新 measure、
             * 重算歌词行数与省略号）—— 即使卡高从 200 变到 201 也照跑，而那种
             * 变化在形态层是**完全一致**的（都是大卡、歌词高度公式也无变化）。
             *
             * 现在先算一遍形态，与上次相同就跳过。真正需要重排的只有：
             *   · 跨档（小→中→大）
             *   · 歌词区显隐翻转（200dp 门槛）
             *   · 内部宽度变化（断行会变）
             */
            Context c0 = getContext();
            int shapeNow = MediaShape.resolve(Ui.dpOf(c0, nh), Prefs.mediaLyricMode(c0));
            /*
             * ============================================================
             * m414（用户「当前缺失歌名歌手，歌词也没正常显示」）：
             * **删掉原来的 else 分支**，尺寸变化一律交给 applyShape。
             *
             * <h4>那个 else 分支造成了什么</h4>
             *
             * 它的想法是"形态没变就别重排，只记一下新高度"。但它做了两件
             * 互相矛盾的事：
             *
             * <pre>
             *   ① 直接 appliedH = nh       → 提前把新高度"登记成已应用"
             *   ② 自己算一遍封面边长下发   → 与 applyFull 的算法不是同一套
             * </pre>
             *
             * ① 的后果最严重：{@link #applyShape} 的早退判据是
             * {@code h == appliedH}。这里把 appliedH 先改成了 nh，于是下次
             * 任何路径（reload / onWindowVisibilityChanged / post 的 relayout）
             * 调 applyShape 时，h 与 appliedH 相等 → **直接早退**，
             * applyFull 里算歌词高、挂 lyric、设 title 那一段永远不再执行。
             *
             * 实测表现正是用户报的：卡拖到大卡档后，歌名/歌手不出现、
             * 歌词区不挂载 —— 因为负责挂它们的那次 applyFull 被早退挡掉了。
             *
             * ② 的后果是封面口径分叉：这里用 unifiedEdgeDp(卡高)，
             * 而 applyFull 用 tierEdgeDp(等效组高, true)。同一个大卡，
             * 走这条路和走 applyFull 会算出不同边长。
             *
             * <h4>为什么现在可以直接删</h4>
             *
             * m413 已经把 applyShape 拆成两层：形态变了走完整 apply*，
             * 形态没变只走 updateXxxSize（只改歌词高/封面边长几个量）。
             * 也就是说"同形态的便宜更新"这件事**已经由 applyShape 自己做**，
             * 不需要 onSizeChanged 再维护一份平行的实现。
             *
             * 而且早退判据自带 (shape,w,h,fx) 四态全等，重复 post 不会白跑：
             * 真没变就 return，代价只有一次字段比较。
             *
             * <h4>FLIP 保留</h4>
             *
             * 跨档（shapeNow != appliedShape）仍记快照并播放过渡，与之前一致。
             * 注意判据必须在 applyShape 之前取值 —— appliedShape 在 applyShape
             * 里才更新，此刻还是上一档。
             */
            removeCallbacks(relayout);
            /*
             * m439：**首次布局不播 FLIP**（用户「返回主页时三键异常下落」）。
             *
             * <h4>根因：把"新实例首次布局"当成了"跨档"</h4>
             *
             * appliedShape 初值是 -1，所以新建实例的第一帧必然满足
             * shapeNow != appliedShape —— 判据本身没错，错在 FLIP 的语义：
             *
             * <pre>
             *   跨档     同一个 View 从 A 档变 B 档 → 有"旧位置"可对齐，该播
             *   首次布局 全新 View 第一次量出尺寸   → 没有旧位置，不该播
             * </pre>
             *
             * 实测（返回主页三次，三个实例 ID）：
             *
             * <pre>
             *   @30e7fc  onWinVis VISIBLE w=0 h=0 appliedShape=-1
             *   @30e7fc  crossTier! shapeNow=0 appliedShape=-1
             *   @94eb3ea ... 同上
             *   @8e042b2 ... 同上
             * </pre>
             *
             * 每次回主页 MediaCard 都是**新实例**（appliedShape=-1 是初值），
             * 于是每次都白播一遍 FLIP。而 flipPlay 对"从不可见变可见"的组件
             * 走这条分支：
             *
             * <pre>
             *   v.setTranslationY(minShift * 8);   // 先放到下方 8dp
             *   v.setAlpha(0f);
             *   v.animate().translationY(0f).alpha(1f)...
             * </pre>
             *
             * 三键正好在首次布局里由 GONE 变 VISIBLE → 被判成"新出现"→
             * **从下方 8dp 冒出来**。这就是用户看到的"三键异常下落"。
             *
             * <h4>为什么不是"每次都重建"的错</h4>
             *
             * 卡片重建本身正常（返回主页重走 populate 是既有设计，不动它）。
             * 要修的是"重建后不该演上一轮的跨档动画"。
             */
            // m439：判据收到 MediaShape.shouldPlayFlip（纯函数，离线可测）
            final boolean crossTier =
                    cn.aomcarfiled.data.MediaShape.shouldPlayFlip(appliedShape, shapeNow);
            if (crossTier) {
                flipCancel();     // 清掉上一轮没跑完的动画，防叠加
                flipCapture();    // First：记下旧位置
            }
            /*
             * m440：**首次布局同步执行 applyShape**（用户「负一屏返回主页封面
             * 存在跳动」，现象"封面右向左一跳"）。
             *
             * <h4>为什么首帧必须同步</h4>
             *
             * applyShape 里有十几处 LayoutParams 与父子关系调整；它被 post 到
             * 下一帧执行时，**首帧用的是构造期的临时布局**：
             *
             * <pre>
             *   构造期   addWeighted(col, media, 1.5f) → MATCH_PARENT 宽
             *   moveTo   parent.addView(child, MATCH_PARENT x h)
             *   lpOf     才改成 coverEdge × coverEdge 正方形
             * </pre>
             *
             * strip 是横向 LinearLayout：media 以 MATCH_PARENT 存在的那一帧会
             * 吃满宽度、把 weight=1 的 rightCol 挤到最右；下一帧 lpOf 生效后
             * media 缩回左边正方形。视觉上就是**封面从右侧一个宽块缩回左边**。
             *
             * 实测：`BEFORE mediaLP w=-1 h=-1`（-1 = MATCH_PARENT）。
             *
             * <h4>为什么只有首次同步</h4>
             *
             * 非首次时卡片已经在屏上，同步跑整套 apply* 会在同一个绘制帧里
             * 改结构，容易和正在跑的动画抢属性。首次是"还没显示过"，
             * 在此之前没有任何正确布局可供参考，同步反而是最干净的。
             */
            if (cn.aomcarfiled.data.MediaShape.needsSyncFirstLayout(appliedShape)) {
                // 首次：立刻套用，让第一次绘制就是正确几何
                applyShape(nw, nh);
                return;
            }
            post(new Runnable() {
                @Override public void run() {
                    applyShape(getWidth(), getHeight());
                    // Play：重排已完成，组件从旧位置动画归位
                    if (crossTier) flipPlay();
                }
            });
        }
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == View.VISIBLE) {
            /*
             * m432（用户「负一屏返回主页，三键动画不对劲」）：
             * **回来时先清残留，再补一次布局。**
             *
             * <h4>根因</h4>
             *
             * 负一屏（GardenActivity）是全屏页，盖住桌面时本卡的窗口可见性
             * 变成 INVISIBLE。若此刻 flip 动画还在 220ms 内（拖完卡片立刻
             * 切负一屏就会这样），窗口不可见后 Choreographer 停止回调 ——
             * 动画**停在中间**，translationY 保留在某个非零值上。
             *
             * 返回桌面时没有代码清它：applyShape 的早退判据是 (shape,w,h,fx)
             * 四态全等，尺寸没变就直接 return，那段 translationY 原样留着。
             * 用户看到的就是"三键在动画中途的错位状态"。
             *
             * <h4>为什么 flipCancel 而不是只归零</h4>
             *
             * flipCancel 同时 cancel() + translationY=0 + alpha=1。只归零
             * translationY 的话，若残留还包括 alpha（淡入淡出停在中途），
             * 三键会半透明地待在那儿。
             */
            flipCancel();
            removeCallbacks(relayout);
            // 从设置页改完特效开关回来，卡片尺寸没变 → onSizeChanged 不会跑，
            // 这里补一次让开关立即生效（applyShape 内部同值早退）。
            post(relayout);
            return;
        }
        /*
         * 离开窗口（去负一屏 / 应用抽屉 / 别的应用）：立刻把动画收干净。
         *
         * 不等回来再清 —— 在不可见期间动画被冻结，残留值会一直挂着；
         * 越早归零，回来时看到的第一帧就是正确几何。
         *
         * 同时撤掉待跑的 relayout：那是给"可见时重新布局"用的，
         * 在不可见状态下跑一遍既浪费又可能读到错误的 w/h。
         */
        clearAnimResidue();
    }

    /**
     * m432：清掉动画与待跑布局的残留 —— 离开窗口时调用。
     *
     * <h4>为什么抽成独立方法而不是内联两行</h4>
     *
     * 自检需要验证"离开窗口这一步确实清了残留"，但**不能直接调
     * onWindowVisibilityChanged**：那是 View 的生命周期回调，手动 invoke
     * 会打乱 View 内部的可见性状态机，实测让整个自检卡死在主线程
     * （这次踩过：手动 invoke 后自检跑 270 条就停住不动）。
     *
     * 抽成独立方法后，自检只需调这个方法就能验到同一份实现，
     * 不必去碰生命周期回调。断言与生产代码走的是同一个入口，
     * 不存在"测的和跑的不是一段代码"。
     *
     * <p>public 而非包级私有：自检类在 {@code cn.aomcarfiled}，
     * 本类在 {@code cn.aomcarfiled.card}，跨包访问不到包级私有成员
     * （第一版写成包级私有，编译直接报"无法从外部包访问"）。
     */
    public void clearAnimResidue() {
        flipCancel();
        removeCallbacks(relayout);
    }

    // ------------------------------------------------------------ 形态套用

    /**
     * m310：自检的兼容入口 —— 按**给定高度**套用形态（不依赖 View 已 layout）。
     *
     * <h4>为什么保留这个方法名</h4>
     *
     * 装机自检里三条断言（紧凑媒体封面放大 / 三键或两键 / 恢复 200 净高退出紧凑档）
     * 通过反射调 {@code applySegments(int)} 来"在不 layout 的情况下强制套一次形态"。
     * m310 把内部实现改成 {@code applyShape(w,h)} 之后，反射找不到方法，
     * 三条断言直接 NoSuchMethodException 变红 —— **那是断言没跟上，不是功能坏了**。
     *
     * 与其改断言去反射新签名（它需要宽高两个参数，而断言手上只有高度），
     * 不如在这里留一个语义等同的入口：高度就是决定形态的唯一输入。
     */
    void applySegments(int height) {
        /*
         * currentShape() 读 getHeight()，而断言场景里 View 刚 layout 完、
         * getHeight() 可能还没刷新（或是 0）。所以这里**显式按传入高度**算形态，
         * 再直接派发给三个 apply*：不经过 applyShape 的早退判断（那个比的是
         * 上次记录的高度，断言需要"无条件按这个高度套一次"）。
         */
        Context c = getContext();
        int hDp = Ui.dpOf(c, height);
        int shape = MediaShape.resolve(hDp, Prefs.mediaLyricMode(c));
        appliedShape = shape;
        appliedH = height;
        appliedLyricOn = lyricVisible(c, hDp);
        /*
         * m325：宽度也要在套形态之前就定好。applyRow 用它算封面宽度
         * （见 applyRow 里 cardW 的注释）——留旧值会让歌名水平位置漂移。
         * 断言路径下 getWidth() 可能还是上一轮的值，而 measureMediaCard
         * 已经把视图量成目标宽度，所以这里取 getWidth() 是对的。
         */
        appliedW = Math.max(getWidth(), 1);
        /*
         * m413：这里**永远走完整结构布局**，不经过 applyShape 的分离逻辑。
         *
         * <h4>为什么</h4>
         *
         * 自检的语义是"把这张卡强制摆成 X 高度该有的样子"，它不关心
         * 与上一次是否同形态 —— measureMediaCard 每次量完都要求版面
         * 严格对应传入高度。若这里也走 updateXxxSize，一旦断言连续量
         * 两个同档高度（例如 170dp 中卡连量两次），第二次会只更新封面
         * 边长而**不重建 col 结构**，此前被别的档位改过的父子关系就
         * 留着了。
         *
         * 原有断言正是靠"每次无条件全套"来复现跨形态顺序 bug
         * （checkMediaLayoutM319 的注释：「必须模拟完整形态切换序列才验得出」）。
         */
        /*
         * m421：矮于大卡门槛时整卡收起，与 applyShape 的 NONE 分支同一口径。
         *
         * applySegments 绕过 applyShape 直接派发给 apply*，所以这里必须自己
         * 处理 —— 否则自检量 85dp 时会落到 default 走 applyFull，把一张
         * 本该不存在的卡摆成大卡结构（实测 colVis=VISIBLE、封面 112px）。
         */
        if (shape == MediaShape.NONE) {
            setVisible(col, false);
            if (fx != null) {
                fx.setVisibility(View.GONE);
                fx.refreshEnabled();
            }
            return;
        }
        setVisible(col, true);
        switch (shape) {
            case MediaShape.ROW:
                applyRow(c, hDp);
                break;
            /*
             * m314：补上 MINI 分支。
             *
             * 漏掉它的后果很隐蔽：switch 落到 default 走 applyFull，
             * 于是 57dp 的极矮卡被按"完整竖卡"排版 —— 自检量出
             * 「封面/控件宽=490/490」这种既不是竖卡也不是小卡的结果。
             * 三档齐全之后，每个分支都必须显式列出，不能靠 default 兜。
             */
            case MediaShape.MINI:
                applyMini(c, hDp);
                break;
            case MediaShape.FULL:
            default:
                applyFull(c, hDp);
                break;
        }
    }

    /**
     * 当前高度换算成 dp（形态判定唯一可信输入）。
     *
     * <p>m323：优先用 {@code appliedH} 而不是 {@code getHeight()}。两条路径进来时
     * 它都已经被赋值（{@code applyShape} 传 layout 高度、{@code applySegments}
     * 传断言给的高度），而 {@code getHeight()} 在断言路径下可能还没刷新。
     */
    private int hDpNow() {
        int h = appliedH > 0 ? appliedH : getHeight();
        return Ui.dpOf(getContext(), h);
    }

    /** 当前形态（读落盘的歌词模式 + 当前尺寸）。 */
    private int currentShape() {
        return MediaShape.resolve(hDpNow(), Prefs.mediaLyricMode(getContext()));
    }

    /**
     * ============================================================
     * m413：形态判定的唯一入口 —— **本次传入的 w/h 说了算**。
     *
     * <h3>修掉的两个问题</h3>
     *
     * <h4>① 旧高度参与判定（延迟切档）</h4>
     *
     * 原来这里调 {@code currentShape()}，而它读 {@code appliedH} ——
     * 上一轮已经应用的高度。于是本轮真正的高度 h 不参与判定：
     *
     * <pre>
     *   拖动 138dp → 142dp（MINI → FULL 门槛 140）
     *   本轮 h=142，但 appliedH 还是 138
     *   → 判定 MINI，继续按小卡排，贴图到下一帧才切
     * </pre>
     *
     * 用户看到的就是"门槛都过了还慢半拍"。现在直接用参数 h 算。
     *
     * <h4>② 每次尺寸变化都跑整套 apply*()</h4>
     *
     * 原来早退判据是三态全等（shape / w / h）。拖动时 h 每帧都变，
     * 于是每帧都执行一遍完整的 {@code applyFull()}：ensureInCol、
     * moveTo、detachRightColumn、setVisible、十几处 LayoutParams……
     * 而形态其实没变、版面结构一个字都不用动。
     *
     * 现在拆两层：
     *
     * <pre>
     *   shape 变了   → applyXxx(c, hDp)   完整结构切换（搬 View、改方向、改可见性）
     *   shape 没变   → updateXxxSize()    只算这一形态真正依赖尺寸的那几个量
     * </pre>
     *
     * <h3>执行顺序（状态记录必须最后写）</h3>
     *
     * <ol>
     *   <li>校验 w/h</li>
     *   <li>用<b>本次 h</b> 算 shape 与 fxOn</li>
     *   <li>判是否跨形态（加上 appliedShape == -1 的首次初始化）</li>
     *   <li>跨形态 → 完整 apply*；否则 → update*Size</li>
     *   <li>特效开关单独处理（它和形态正交，不能被第 4 步漏掉）</li>
     *   <li><b>最后</b>才写 appliedShape/W/H/Fx</li>
     * </ol>
     *
     * 第 6 步放最后是有意的：{@code applyFull} 之类的内部若有异常抛出，
     * 状态没被污染，下一轮仍会重新走完整布局，而不是"记成已应用但实际半套"。
     */
    /**
     * m719：窄高条的宽度上限（dp）。窄于此值的大卡改用「居中大封面」结构。
     *
     * 为什么按宽度而不是按 preset.id 判断：三卡布局右列现在是 220dp 左右，
     * 但分屏右列、双列窄栏也会落到同样比例。判扁"卡宽够不够横排"比写死
     * "是不是 thirds" 更本质，将来新增版式不用再改这里。
     *
     * 260dp 的由来：m400 横排组里封面 96dp + 缝 13dp + 文字最少 24dp + 两侧
     * 呼吸 16dp = 149dp 只是"排得下"，但文字只剩 40dp 时歌名必然被截成一两个字。
     * 实测 220dp 宽时右侧文字区不足 100dp，"未在播放 / 等待播放"就糊成一片 ——
     * 这种宽度下把封面放大居中、文字移到下方整宽，信息量反而是提升的。
     */
    private static final int NARROW_MAX_W_DP = 260;

    /**
     * 窄条的**宽高比**上限：卡宽 ÷ 卡高 < 此值即视为窄高条。
     *
     * <p>为什么光有宽度阈值不够（实测踩到）：三卡布局右列在 1280×720/160dpi 车机上
     * 是 390dp 宽 × 700dp 高 —— 按"宽 < 260dp"判根本不触发，屏幕上还是横排小封面，
     * 文字被挤成"♫…"。宽度只是尺度，**比例**才是"这条卡是不是窄高条"的本质。
     *
     * <p>0.8 的取舍：三卡右列 390/700 = 0.56（触发）；split 大卡 800/700 = 1.14、
     * 单卡 1280/700 = 1.8（都不触发，继续走 m400 横排）。中间地带留了余量，
     * 拖动白条把右列拖到 560dp 宽（0.8）时才会切回横排。
     */
    public static final float NARROW_MAX_RATIO = 0.8f;

    /**
     * 窄条里「歌名 + 歌手」两行的高度（dp）：13sp 歌名 + 2dp 缝 + 11sp 歌手 ≈ 38dp，
     * 留 2dp 取整余量。给固定高而不是 WRAP_CONTENT ——
     * 实测 WRAP + LinearLayout weight 的组合在首帧量出 48dp 正方形（media 只有 84px 见方），
     * 封面根本撑不开；固定高把纵向预算一次算清，media 拿到确定的剩余高度。
     */
    private static final int NARROW_TITLE_DP = 40;

    /**
     * 窄条里歌词区的**上限**（dp，约两行）。
     *
     * <p>为什么必须单独夹（m719 根因）：歌词高度用的是 m402 的口径
     * {@code lyricHeightDp = over×0.8 封顶卡高35%}，在 390dp 高的三卡右列上算出
     * 277dp≈484px —— 加上三键 89 + 进度 25 + 标题 70 已经 668px，media 只剩 14px，
     * 被 MIN_EDGE_DP 兜成 48dp（84px）。
     *
     * <p>我一开始把那个 84 误判成"构造期 LayoutParams 没被替换"，连着查了三轮测量链
     * 都是错的方向；把 col 的子 View 尺寸打出来才看清是**预算被歌词吃光**。
     * 窄条里歌词本来就该让位给封面，两行足够。
     */
    // m749：配合 136dp 封面封顶，将窄条大卡歌词上限由 44dp 放宽至 88dp，展示更多歌词。
    public static final int NARROW_LYRIC_MAX_DP = 88;

    /** 上一轮是否处于窄条大封面形态（参与早退判定，避免窄↔宽切换时不重排）。 */
    private boolean appliedNarrow;

    /*
     * m719：窄条尺寸的"补设"—— applyShape 是在 onMeasure 期间跑的，此时给子 View
     * 换 LayoutParams 会被这一次测量吞掉（实测：LP 已是 MATCH_PARENT×389，
     * 视图实际仍是构造期的 48dp 正方形 84×84）。
     * 所以同一组高度存下来，post 到本帧结束后再设一遍并 requestLayout。
     * 只用一个常驻 Runnable 与四个 int 字段，不每帧 new（2G 红线）。
     */
    private int pendingMediaH;
    private int pendingTitleH;
    private int pendingLyricH;
    private int pendingSeekH;
    private int pendingControlsH;

    private boolean narrowMatchesPending() {
        int wantCount = 3 + (pendingLyricH > 0 ? 1 : 0) + (pendingSeekH > 0 ? 1 : 0);
        if (col.getChildCount() != wantCount) return false;
        int idx = 0;
        if (!lpMatches(col.getChildAt(idx++), media, pendingMediaH)) return false;
        if (!lpMatches(col.getChildAt(idx++), title, pendingTitleH)) return false;
        if (pendingLyricH > 0 && !lpMatches(col.getChildAt(idx++), lyric, pendingLyricH)) return false;
        if (pendingSeekH > 0 && !lpMatches(col.getChildAt(idx++), seek, pendingSeekH)) return false;
        return lpMatches(col.getChildAt(idx), controls, pendingControlsH);
    }

    private static boolean lpMatches(View actual, View expected, int hPx) {
        if (actual != expected) return false;
        if (!(actual.getLayoutParams() instanceof LinearLayout.LayoutParams)) return false;
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) actual.getLayoutParams();
        return lp.width == ViewGroup.LayoutParams.MATCH_PARENT
                && lp.height == Math.max(0, hPx)
                && lp.weight == 0f;
    }

    private final Runnable reapplyNarrowSizes = new Runnable() {
        @Override public void run() {
            // m762：结构与尺寸均已匹配时不再 removeAllViews/addView，消除封面跳动与多余重排。
            if (narrowMatchesPending()) return;
            col.removeAllViews();
            col.addView(media, lpOfPx(pendingMediaH));
            col.addView(title, lpOfPx(pendingTitleH));
            if (pendingLyricH > 0) col.addView(lyric, lpOfPx(pendingLyricH));
            if (pendingSeekH > 0) col.addView(seek, lpOfPx(pendingSeekH));
            col.addView(controls, lpOfPx(pendingControlsH));
            requestLayout();
        }
    };

    /** 窄条歌词高度：m402 口径再按 NARROW_LYRIC_MAX_DP 夹一次（见常量注释）。 */
    private int narrowLyricH(Context c, int hDp, boolean showLyric) {
        if (!showLyric) return 0;
        return Math.min(Ui.dp(c, NARROW_LYRIC_MAX_DP), Ui.dp(c, lyricHeightDp(c, hDp)));
    }

    private static LinearLayout.LayoutParams lpOfPx(int hPx) {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(0, hPx));
    }

    /**
     * 结构切换后补一次 requestLayout。
     *
     * <p>为什么必须补（m719 实测踩到）：applyShape 是在 **onMeasure 期间**被调用的，
     * 此时给子 View 换 LayoutParams 不会让"这一次"测量重新走 —— Android 会把
     * measure 中的 requestLayout 吞掉。结果 media 的 LP 已经是 MATCH_PARENT×389px，
     * 屏幕上却还是构造期的 48dp 正方形（日志实测 lp=-1x389 但 draw w=84 h=84），
     * 封面永远撑不开。
     *
     * <p>post 出去等本帧结束再请求一次：下一轮 applyShape 会因 appliedNarrow 相等而早退，
     * 不会再次 post，收敛。
     */
    private final Runnable relayoutAfterShape = new Runnable() {
        @Override public void run() {
            requestLayout();
        }
    };

    private void applyShape(int w, int h) {
        if (w <= 0 || h <= 0) return;
        Context c = getContext();

        /* ---- 1. 本次 h 参与判定（不再用 currentShape() 读 appliedH）---- */
        int hDp = Ui.dpOf(c, h);
        int shape = MediaShape.resolve(hDp, Prefs.mediaLyricMode(c));
        boolean fxOn = Prefs.mediaFxEnabled(c);

        /*
         * 早退：四态全等才跳过。appliedShape == -1 时必然不等，
         * 所以首次调用一定会走完整结构初始化。
         */
        boolean navNow = navSqueeze(c);
        /*
         * m719：窄条大封面是 FULL 的另一种结构 —— 高度相同、只有卡宽跨过
         * NARROW_MAX_W_DP 时也要重排。所以它必须进早退判定与形态比较，
         * 否则拖动白条把卡拖宽/拖窄后结构不跟着换（正是 m413 那类
         * "旧尺寸参与判定"的坑）。
         */
        int wDp = Ui.dpOf(c, w);
        /*
         * m719 收尾：窄条大封面**暂时关闭**。
         *
         * 结构与绘制都已经写好，但实测卡在一个没定位的测量问题：media 的
         * LayoutParams 已经是 MATCH_PARENT×389px（日志确认），视图实际量出来
         * 始终是构造期的 84×84（48dp 正方形）—— 固定高、post 补设、requestLayout
         * 三种办法都试过，量出来都不变。在弄明白 SlotGrid/CardView 的测量链之前，
         * 不把它挂到默认路径上：宁可保持 m400 横排（现网表现正常），
         * 也不留一个"结构改了但尺寸没跟上"的半成品。
         *
         * 代码全部保留（applyFullNarrow / coverFillWidth / setCenter），
         * 定位到根因后把下面这行的 false 去掉即可启用。
         */
        /*
         * 只按**宽高比**判窄（不再用"卡宽 < 260dp"的绝对阈值）。
         *
         * 为什么把用户选的"卡宽 < 260dp"换成比例口径：实测 split 布局的右列卡
         * 是 245dp 宽 × 194dp 高 —— 按 260dp 绝对阈值它会被判成窄条，于是 m400
         * 的「左封面 + 右歌名」被换掉（用户明确要求宽卡保留 m400，那是他 2026-11
         * 拍板的）。宽高比 245/194 = 1.26 不触发，正好把两类卡分开：
         *   三卡右列 223×390 → 0.57 触发（居中大封面）
         *   split 右列 245×194 → 1.26 不触发（保持 m400 横排）
         *   单卡     731×390 → 1.87 不触发
         * 比例本身就是"这条卡是不是窄高条"的定义，分辨率/版式变化都不用再调常量。
         */
        boolean narrowNow = shape == MediaShape.FULL
                && (float) wDp < (float) hDp * NARROW_MAX_RATIO;
        if (shape == appliedShape && w == appliedW && h == appliedH
                && fxOn == appliedFx && navNow == appliedNav
                && narrowNow == appliedNarrow) {
            return;
        }

        boolean sameShape = shape == appliedShape && narrowNow == appliedNarrow;

        /*
         * m421（用户「放弃小卡，直接使用大卡」）：shape 为 NONE 表示这张卡
         * 太矮，**整卡不绘制** —— 与时间卡矮于 MIN_HEIGHT_DP 时收起同一口径。
         *
         * <h4>为什么收起而不是留个残壳</h4>
         *
         * 小卡档取消后，矮卡没有"自己的样式"。若强行按大卡摆进去，固定开销
         * （进度 14 + 三键 42 = 56dp）一扣就只剩二三十 dp 给封面和文字，
         * 屏幕上是一张糊掉的半截卡 —— 用户报过"内容被裁"的正是这种状态。
         * 宁可整块不显示（用户既有偏好：宁可整块不显示也不要半截被裁）。
         *
         * <h4>为什么只收 col 不收 this</h4>
         *
         * this（CardView 外壳）的可见性归 SlotGrid 的槽位摆布管，这里只管
         * 自己的内容容器。fx 粒子也一并关掉，否则会悬空飘在空白卡上。
         */
        if (shape == MediaShape.NONE) {
            setVisible(col, false);
            if (fx != null) {
                fx.setVisibility(View.GONE);
                fx.refreshEnabled();
            }
            appliedShape = shape;
            appliedW = w;
            appliedH = h;
            appliedFx = fxOn;
            appliedNav = navNow;
            appliedLyricOn = false;
            return;
        }
        /* 从「收起」回到有效形态时，必须把 col 打开 —— 否则会永远停在收起态。 */
        setVisible(col, true);

        /* ---- 2. 结构切换 或 同形态尺寸更新（二选一，绝不重复）---- */
        if (sameShape) {
            if (narrowNow) {
                updateFullNarrowSize(c, hDp);
            } else {
                switch (shape) {
                    case MediaShape.ROW:
                        updateRowSize(c, w, hDp);
                        break;
                    case MediaShape.MINI:
                        updateMiniSize(c, w, hDp);
                        break;
                    case MediaShape.FULL:
                    default:
                        updateFullSize(c, w, hDp);
                        break;
                }
            }
        } else {
            if (narrowNow) {
                applyFullNarrow(c, hDp);
            } else {
                switch (shape) {
                    case MediaShape.ROW:
                        applyRow(c, hDp);
                        break;
                    case MediaShape.MINI:
                        applyMini(c, hDp);
                        break;
                    case MediaShape.FULL:
                    default:
                        applyFull(c, hDp);
                        break;
                }
            }
            // 结构换过：本帧测量用的是旧 LP，排一次重测（见 relayoutAfterShape 注释）
            post(relayoutAfterShape);
        }

        /* ---- 3. 特效开关：与形态正交，两条分支都要覆盖 ---- */
        if (fx != null && (fxOn != appliedFx || !sameShape)) {
            /*
             * 特效只在大卡出现。中卡是横向一行式、小卡只剩封面与键，
             * 这两种形态上粒子是纯噪声且会挡字。
             */
            // m719：窄条里封面已经吃满卡宽，粒子只会在封面边上飘成噪点
            boolean show = fxOn && shape == MediaShape.FULL && !narrowNow;
            fx.setVisibility(show ? View.VISIBLE : View.GONE);
            fx.refreshEnabled();
        }

        /* ---- 4. 最后才记录状态（布局已成功应用）---- */
        appliedShape = shape;
        appliedW = w;
        appliedH = h;
        appliedFx = fxOn;
        appliedNav = navNow;
        appliedNarrow = narrowNow;
        appliedLyricOn = lyricVisible(c, hDp);
    }

    /**
     * ① 完整竖卡：media（上，权重大）→ lyric（中）→ seek（底，14dp）→ controls（最底，42dp）。
     *
     * 与 m104 起的既有版式一致：封面是主视觉所以权重给到 1.5，控件行固定高度
     * 不参与权重 —— 卡片被拖矮时先压封面和歌词，三颗键始终留得住。
     *
     * <h4>m315：为什么大卡的 seek 反而 GONE 掉</h4>
     *
     * 大卡的进度条一直是 {@code MediaControls} 顶部那条（2026-11-04 用户要求），
     * 而大卡里控件组是**整宽**的 —— 那两条线会完全重合，同时画出来就是"一条线
     * 被画两遍、游标一大一小"的糊。所以大卡把独立的 seek 收起来，仍走旧那条；
     * 中卡与歌词模式才用它（那两档控件组都不占整卡宽）。
     */
    /**
     * m719（用户「三卡模式下，音乐卡片是居中大封面样式」）：
     * 窄高条大卡 —— 封面撑满卡宽居中，歌名/歌手在封面下方居中，下面接歌词、进度、三键。
     *
     * <pre>
     *   ┌──────────────┐
     *   │              │
     *   │    cover     │   min(卡宽, 剩余高) 的正方形，水平居中
     *   │              │
     *   ├──────────────┤
     *   │    歌名       │   居中
     *   │    歌手       │   居中
     *   ├──────────────┤
     *   │    歌词       │   高度够才出
     *   ├──────────────┤
     *   │  ────────    │   进度
     *   │  [◀][▶][▶▶]  │   三键
     *   └──────────────┘
     * </pre>
     *
     * <h4>为什么不改 applyFull 而是另开一个方法</h4>
     *
     * applyFull 是 m400/m401/m407/m417/m431/m679 六轮叠加出来的横排结构，
     * 里面每个 setter 都在纠正上一轮的副作用。往里塞分支等于在两套纠错链之间
     * 互相覆盖 —— m417 的教训（rightCol 可见性漏设导致歌名永久消失）就是这么来的。
     *
     * 新方法把**自己用到的每个状态都显式写一遍**，不假设"上一次是谁设的"：
     * 结构化分叉，而不是在旧分叉里加开关。
     */
    private void applyFullNarrow(Context c, int hDp) {
        applyFullNarrow0(c, hDp);
    }

    private void applyFullNarrow0(Context c, int hDp) {
        col.setOrientation(LinearLayout.VERTICAL);
        setCompacted(false);

        // ---- 先把 m400 横排组用到的容器清干净，避免残留占位 ----
        detach(strip);
        detach(rightCol);
        strip.removeAllViews();
        rightCol.removeAllViews();
        detachRightColumn();

        // ---- 封面块：竖排、撑满宽度、居中 ----
        media.setForceColumn(true);
        media.setBandMode(false);
        media.setCompact(false);
        media.setMiniCoverLeft(false);
        media.setCoverTopAlign(false);
        media.setCoverCenterInRow(false);
        media.setCoverFillWidth(true);
        setVisible(media, true);

        // ---- 标题：居中两行（歌名 + 歌手） ----
        title.setCenter(true);
        title.setAlignTop(false);
        title.setTwoLine(true);
        title.setShowArtist(true);
        setVisible(title, true);

        // ---- 歌词 / 进度 / 控件：沿用既有的显隐口径，只换排布 ----
        boolean showLyric = lyricVisible(c, hDp);
        setVisible(lyric, showLyric);
        lyric.setAlign(LyricWidget.ALIGN_FOLLOW);
        boolean showSeek = MediaShape.seekVisible(hDp);
        setVisible(seek, showSeek);
        setVisible(controls, true);
        controls.setCompact(true);
        controls.setCoverPriority(false);
        controls.setShowProg(false);

        // ---- 组结构：col = [media(固定剩余高), title(两行), lyric?, seek?, controls] ----
        detach(media);
        detach(title);
        detach(lyric);
        detach(seek);
        detach(controls);

        int controlsH = Ui.dp(c, CONTROLS_ROW_DP);
        int seekH = showSeek ? Ui.dp(c, SEEK_ROW_DP) : 0;
        int titleH = Ui.dp(c, NARROW_TITLE_DP);
        int cardH = (int) Ui.dpf(c, hDp);
        // m749：封面块封顶 148dp，省下的纵向空间优先让给歌词区。
        int availForMediaLyric = Math.max(0, cardH - controlsH - seekH - titleH);
        int lyricH = narrowLyricH(c, hDp, showLyric);
        int mediaH = Math.max(Ui.dp(c, cn.aomcarfiled.data.MediaCoverEdge.MIN_EDGE_DP),
                availForMediaLyric - lyricH);
        int mediaCap = Ui.dp(c, 148);
        if (showLyric && mediaH > mediaCap) {
            int extra = mediaH - mediaCap;
            mediaH = mediaCap;
            lyricH = Math.min(availForMediaLyric - mediaH, lyricH + extra);
        }

        col.addView(media, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, mediaH));
        col.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, titleH));
        if (showLyric) {
            col.addView(lyric, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, lyricH));
        }
        if (showSeek) {
            col.addView(seek, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, seekH));
        }
        col.addView(controls, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, controlsH));

        // 记下这一组高度并排一次"本帧结束后补设"（见 reapplyNarrowSizes 注释）
        pendingMediaH = mediaH;
        pendingTitleH = titleH;
        pendingLyricH = lyricH;
        pendingSeekH = seekH;
        pendingControlsH = controlsH;
        removeCallbacks(reapplyNarrowSizes);
        if (!narrowMatchesPending()) post(reapplyNarrowSizes);
    }

    /**
     * 窄条形态下的尺寸更新（同结构，只改随高度变化的显隐与歌词高）。
     *
     * <p>不重挂 View：拖动时这个方法每帧都会被调用，重挂会带来无谓的
     * remove/add 与一次全量 requestLayout（2G 机上看得出来）。
     */
    private void updateFullNarrowSize(Context c, int hDp) {
        boolean showLyric = lyricVisible(c, hDp);
        setVisible(lyric, showLyric);
        boolean showSeek = MediaShape.seekVisible(hDp);
        setVisible(seek, showSeek);

        int controlsH = Ui.dp(c, CONTROLS_ROW_DP);
        int seekH = showSeek ? Ui.dp(c, SEEK_ROW_DP) : 0;
        int titleH = Ui.dp(c, NARROW_TITLE_DP);
        int cardH = (int) Ui.dpf(c, hDp);
        // m749：封面块封顶 148dp，省下的纵向空间优先让给歌词区。
        int availForMediaLyric = Math.max(0, cardH - controlsH - seekH - titleH);
        int lyricH = narrowLyricH(c, hDp, showLyric);
        int mediaH = Math.max(Ui.dp(c, cn.aomcarfiled.data.MediaCoverEdge.MIN_EDGE_DP),
                availForMediaLyric - lyricH);
        int mediaCap = Ui.dp(c, 148);
        if (showLyric && mediaH > mediaCap) {
            int extra = mediaH - mediaCap;
            mediaH = mediaCap;
            lyricH = Math.min(availForMediaLyric - mediaH, lyricH + extra);
        }

        setLpHeight(media, mediaH);
        setLpHeight(title, titleH);
        if (showLyric) setLpHeight(lyric, lyricH);
        if (showSeek) setLpHeight(seek, seekH);

        pendingMediaH = mediaH;
        pendingTitleH = titleH;
        pendingLyricH = showLyric ? lyricH : 0;
        pendingSeekH = showSeek ? seekH : 0;
        pendingControlsH = Ui.dp(c, CONTROLS_ROW_DP);
        removeCallbacks(reapplyNarrowSizes);
        if (!narrowMatchesPending()) post(reapplyNarrowSizes);
    }

    /** 只改高度（宽一律 MATCH_PARENT），值没变就不碰，避免无谓 requestLayout。 */
    private static void setLpHeight(View v, int hPx) {
        if (v == null || !(v.getLayoutParams() instanceof LinearLayout.LayoutParams)) return;
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) v.getLayoutParams();
        if (lp.height == hPx && lp.width == ViewGroup.LayoutParams.MATCH_PARENT) return;
        lp.height = hPx;
        lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
        v.setLayoutParams(lp);
    }

    private void applyFull(Context c, int hDp) {
        /*
         * m400（用户「大卡模式封面不再居中，而是以中大大小上移，歌名歌手位于
         * 封面右侧，上移显示歌词区域」）：
         *
         * 大卡从**竖排三块**（封面 / 歌词 / 三键）改成「一行封面+文字」+「歌词」
         * +「三键」。封面边长收到 96dp（与 m391 中卡同比），省下的纵向空间
         * 全部让给歌词。
         *
         * <pre>
         *   旧（竖排）              新（横排组）
         *   ┌───────────┐          ┌───────────────────┐
         *   │   cover   │ 140dp    │ ┌────┐ 歌名        │
         *   └───────────┘          │ │ 96 │ 歌手        │
         *      歌名 / 歌手          │ └────┘ ─────────   │
         *      ─────────           ├───────────────────┤
         *   ┌───────────┐          │  歌词（吃满剩余）  │
         *   │  歌词区    │          ├───────────────────┤
         *   └───────────┘          │  [◀]  [▶]  [▶▶]   │
         *      [◀][▶][▶▶]         └───────────────────┘
         * </pre>
         *
         * <h4>为什么复用 strip / rightCol 而不是新建容器</h4>
         *
         * 中卡（applyRow）已经是这个结构：{@code [media][rightCol(title+seek+controls)]}。
         * 大卡沿用同一套容器，好处有三：
         * ① 2G 红线 —— strip / rightCol / title 都是构造期常驻的，这里只搬不 new；
         * ② 跨档连续 —— 132dp 中卡切到 200dp 大卡时容器不换，只有 lyric 显隐，
         *    不会像以前那样整套 View 从 col 挪进 strip 再挪回来；
         * ③ 代码变短 —— 封面的尺寸/让位逻辑从"大卡自己算一遍"变成与中卡共用。
         *
         * <h4>为什么不违反 m323「大卡不许左封面右歌名」</h4>
         *
         * 那条修的是**绘制层自作主张**：MediaWidget 有"封面不足 64dp 就改横排"
         * 的兜底，会在竖排布局里突然画出横排，导致"上半张卡左封面右歌名、
         * 下半张还是竖排"的错乱。
         *
         * 现在横排是**布局层决定的既定结构**，绘制层被明确要求配合（forceColumn
         * 置 false、coverTopAlign 置 false），不存在两层各说各话。用户本次明确
         * 要求「歌名歌手位于封面右侧」，语义与 m323 修的那个 bug 不同。
         */
        col.setOrientation(LinearLayout.VERTICAL);
        setCompacted(false);

        // 横排组：封面在左、文字列在右。绘制层不得再自行改排法。
        media.setForceColumn(false);
        media.setBandMode(false);      // 封面只画封面，歌名交给 title 视图
        media.setCompact(false);
        media.setMiniCoverLeft(false);
        media.setCoverTopAlign(false);
        // m400：封面在横排组的左列内垂直居中（不再整卡居中、不再为歌名留高）
        media.setCoverCenterInRow(true);
        setVisible(media, true);

        /*
         * 歌词还在，但位置从"封面下方"变成"封面/文字组下方"。
         * 判据仍是 lyricVisible(卡高)：132~199dp 过渡态不出歌词，
         * ≥200dp 才长出来 —— 与 m323 的口径一致，本批不动。
         */
        /*
         * m413：用**本次传入**的 hDp，不再调 hDpNow()。
         *
         * hDpNow() 读 appliedH —— 那是上一轮已经应用的高度。拖动时卡片从
         * 199dp 变成 201dp，本轮 h=201 却没参与判定，歌词要等下一轮才出来。
         * 这正是"旧高度参与形态判定"的同一类 bug，只是发生在 applyFull 内部。
         */
        boolean showLyric = lyricVisible(c, hDp);
        setVisible(lyric, showLyric);
        /*
         * m426（用户「音乐卡片最小可以隐藏进度条」）：进度条按高度收放。
         *
         * 140~159dp 的卡纵向预算只有「140 − 三键42 − 进度14 = 84dp」，
         * 扣掉 64dp 封面后剩 20dp —— 再切一条进度，封面会被压到 40dp 以下。
         * 这个区间不出进度条，把空间留给封面与歌名。
         *
         * 与歌名（140dp）、歌词（200dp）是同一条思路：越矮越少。
         */
        boolean showSeek = MediaShape.seekVisible(hDp);
        setVisible(seek, showSeek);
        // 大卡的进度条走 rightCol 里那条独立 seek（与中卡同一条），
        // 控件组内部那条关掉，否则一行里出现两条进度。
        setVisible(controls, true);
        controls.setCompact(true);
        controls.setCoverPriority(false);
        controls.setShowProg(false);

        // 歌词对齐沿用用户偏好（m318 起不强制两行/左对齐）。
        lyric.setAlign(LyricWidget.ALIGN_FOLLOW);

        int cardHPx = (int) Ui.dpf(c, hDp);
        int controlsH = Ui.dp(c, CONTROLS_ROW_DP);

        /*
         * 歌词高度：与改动前同一公式 —— 只从"超出 200dp 门槛"的部分长出来，
         * 最多 LYRIC_H_DP。封面收到 96dp 后省下的空间是**额外**的好处
         * （组变矮 → 歌词自然变高），公式不必改，避免两处口径再次分叉。
         */
        /*
         * m402（用户参考图排版）：歌词从"预览条"升级成**主体**。
         *
         * 参考图（378×554）实测：标题区 13% / 歌词区 27.6% / 底部 29.4%，
         * 歌词是整卡最大的一块。旧公式 min(58dp, over/2) 是给封面让位设计的
         * —— 超出 200dp 门槛的高度只让歌词拿一半、且封顶 58dp。现在封面缩到
         * 卡宽 32% 不再吃纵向预算，歌词就该放开吃。
         *
         * 新口径：over × 0.8，再封顶卡高 35%。为什么不是 100%：歌词区下面还有
         * 进度条和三键，全给它会把底部操作区压到边、失去参考图那种上下呼吸感。
         */
        /*
         * m414：lyricHeightDp() 返回 **dp**，而 lpOf 的 height 参数是 **px**。
         * 这里必须包一层 Ui.dp() —— 我第一版直接把它当 px 传下去，
         * 于是 21 "px" 落到屏幕上只有 12dp，歌词区还是放不下一行。
         */
        int lyricH = Ui.dp(c, lyricHeightDp(c, hDp));

        /*
         * 组高度 = 卡高 − 歌词 − 三键，剩余全给行组（weight 1）。
         * 封面上限 96dp：超过组高时由绘制层夹取（MediaWidget 会读视图实际高），
         * 这里不下发固定值 —— 下发固定值正是 m393/m394 踩过的坑
         * （布局层算的值和视图实际能画的高度不是一回事）。
         */
        /*
         * 组高 = 卡高 − 歌词 − 进度 − 三键。
         *
         * m401：扣掉 seek 那一行（它占 col 的固定高度）。
         * m403：它同时是**封面尺寸曲线的输入**（见下方 coverEdge）——
         * 大卡封面只能用组高里剩下的空间，用卡高算会算出装不下的值。
         */
        /*
         * m426：seek 不显示时不能扣掉那 14dp —— 扣了等于白白留空，
         * 歌词/行组会拿到比实际能用的更小高度，封面也跟着缩。
         */
        int seekH = showSeek ? Ui.dp(c, SEEK_ROW_DP) : 0;
        int groupH = Math.max(0, cardHPx - lyricH - seekH - controlsH);

        // ---- 结构：col = [row(weight1), lyric, controls] ----
        detach(media);
        detach(lyric);
        detach(seek);
        detach(controls);
        detach(title);
        if (strip.getParent() == col) col.removeView(strip);
        if (rightCol.getParent() == col) col.removeView(rightCol);
        strip.removeAllViews();
        rightCol.removeAllViews();

        /*
         * 组内右列只有歌名/歌手。
         *
         * m401（用户「进度条应该位于三键上方」）：seek 从这里挪出去了 ——
         * 挂在组里会变成"进度条夹在歌名和三键之间、还隔着一条歌词"，
         * 用户要的是「歌词 → 进度条 → 三键」这条从下往上的次序。
         *
         * 所以 seek 改挂 col：它属于**卡级**元素（横跨整宽、贴着三键），
         * 不属于右侧文字列。
         */
        /*
         * m407：与 strip 同步改 TOP —— 歌名行必须与封面顶端对齐。
         *
         * 原来 CENTER_VERTICAL 让 title 在 258px 高的 rightCol 里居中，
         * 而封面已靠上（y=245 起），文字却落在 y≈360，两者错开 115px。
         * 用户看到的就是"封面贴着卡片顶，歌名却挂在中间"。
         *
         * rightCol 高度是 MATCH_PARENT（与 strip 等高），所以必须显式靠上，
         * 否则即使 strip 改 TOP，文字仍会在自己那一列里居中。
         */
        /*
         * m431（用户「歌名+歌手的中心和封面水平居中，歌名+歌手在封面右侧
         * 空白空间是垂直居中」）：右列 TOP → CENTER_VERTICAL。
         *
         * <h4>为什么原来靠上，现在又改回来</h4>
         *
         * m407 当时的要求是「音乐封面一行应该紧卡片顶端」，rightCol 跟着靠上
         * 是为了让歌名与封面**顶端**平齐。那时 strip 也是 TOP、封面贴顶，
         * 文字贴顶确实"看起来对齐"。
         *
         * 但封面是 64dp 固定方块，组高会随卡片变大 —— 组 80dp 时两者顶边对齐
         * 差 0，组 160dp 时歌名与封面都贴顶、而封面下方空 96dp，文字下方
         * 也空 96dp，视觉上整块内容被推到很上面。用户要的是**中心线对齐**，
         * 不是顶边对齐。
         *
         * <h4>为什么必须三处一起改</h4>
         *
         * 文字在纵向要经过三层容器才落到像素上：
         *   strip(gravity) → rightCol(gravity) → title(alignTop) → 字形
         * 任何一层还保持"贴顶"，最终位置就偏。三处同时居中后：
         *   · rightCol 与 strip 等高、居中 → 右列视图中线 = 组中线
         *   · title 是 WRAP_CONTENT，在 rightCol 里居中 → title 中线 = 组中线
         *   · alignTop=false → 文字块在 title 视图内居中 → 字形中线 = 组中线
         * 而封面同样在 strip 里 CENTER_VERTICAL，中线 = 组中线。
         * 于是三者共线，任何卡高下都成立，不依赖具体数值。
         */
        /*
         * m679：改回 TOP，与 strip 贴顶同源 —— 歌名顶边与封面顶边对齐（m407 口径）。
         * m431 这里是 CENTER_VERTICAL（中心线对齐），本次需求改为间距恒定后同步回退。
         */
        rightCol.setGravity(Gravity.TOP);
        /*
         * ============================================================
         * m417（用户「调整高度，歌名会消失」）：**右列必须显式设回 VISIBLE**。
         *
         * <h4>根因</h4>
         *
         * {@code rightCol.setVisibility()} 全类只有三处赋值：
         *
         * <pre>
         *   applyMini        → GONE     （小卡没有文字列）
         *   applyRow         → VISIBLE  （中卡有）
         *   detachRightColumn → GONE    （离开中卡时收掉）
         * </pre>
         *
         * **applyFull 一处都没有。** 而 detach() 只把 View 从父容器摘下，
         * 不改它的 visibility；moveTo() 重新 addView 回来时也不会改。
         *
         * 于是这条路径必然丢歌名：
         *
         * <pre>
         *   小卡(9x dp)  → applyMini 把 rightCol 设 GONE
         *       ↓ 往上拖
         *   140dp+       → applyFull 把 rightCol addView 回 strip
         *                  visibility 仍是 GONE → 整列不参与 measure
         *                  → uiautomator 里 strip 只有 media，title 根本没出现
         * </pre>
         *
         * 用户看到的就是「调整高度，歌名会消失」—— 而且**一旦消失就不再回来**，
         * 因为 applyFull 是唯一能把它加回去的地方，而它没有复活这一步。
         *
         * <h4>为什么之前没暴露</h4>
         *
         * 只有「先经过 MINI 或 detachRightColumn、再进入 FULL」才会触发。
         * 从大卡直接拖大（FULL→FULL）走 updateFullSize，不碰可见性，所以正常。
         *
         * <h4>修法：applyFull 是 FULL 态的唯一出口，它必须把本形态要用的
         * 容器状态全部显式声明一遍</h4>
         *
         * 这与 m408 的教训同源 —— 三档共用同一批常驻 View，每个 apply*
         * 都必须把**自己用的那些状态**写全，不能假定"上一次是谁设的"。
         * title 的 showArtist/twoLine 已经这么做了，rightCol 的可见性漏了。
         */
        rightCol.setVisibility(View.VISIBLE);
        /*
         * m407：大卡文字块贴顶 —— 与封面同一条上沿。
         *
         * MediaTitleView 的 onDraw 里，文字块默认 (h - 块高) / 2 居中。
         * 大卡 rightCol 吃 MATCH_PARENT（与 strip 等高），比一行字高出一大截，
         * 于是封面贴顶、歌名却在中间。setAlignTop(true) 让绘制层也靠上。
         *
         * 中卡/小卡不调用（保持默认居中）—— 那里视图高 ≈ 字高，居中即贴顶。
         */
        /*
         * m679：alignTop false → true。m431 为「三层居中」把这里改成 false，
         * 本次封面贴顶后文字块也要贴顶，歌名顶边才与封面顶边同源；三层一起贴顶
         * 与本批上方 strip/rightCol 的改动配套，只改这里等于白改。
         */
        title.setAlignTop(true);
        int showArtist = MediaShape.rowArtistVisible(hDp) ? 1 : 0;
        title.setTwoLine(showArtist == 1);
        title.setShowArtist(showArtist == 1);
        moveTo(rightCol, title);

        /*
         * m407（用户「音乐封面一行应该紧卡片顶端」）：strip 由 CENTER_VERTICAL
         * 改为 TOP。
         *
         * <h4>为什么</h4>
         *
         * 大卡的 strip 吃 weight=1，260dp 的卡里它有 335px（约 191dp）高，
         * 而封面在 64dp 上限下只有 111px。CENTER_VERTICAL 把 111px 的封面
         * 推到 335px 的正中，于是封面上方空出 (335−111)/2 = 112px ——
         * 实测 uiautomator：strip [879,245][1261,580]，封面 [879,356][991,468]，
         * 顶部空隙正是 111px。
         *
         * 用户要的是封面紧贴卡片顶端，所以这里靠上。
         *
         * <h4>为什么不是改右列</h4>
         *
         * 右列（rightCol）也要跟着靠上 —— 它与封面同属"顶部信息行"，
         * 歌名应该与封面顶端对齐。rightCol 的 CENTER_VERTICAL 保留：
         * 它内部只有 title 一个子 View，居中与靠上等价，不影响观感。
         */
        /*
         * m431：strip TOP → CENTER_VERTICAL —— 封面也跟着在组里居中。
         *
         * <h4>为什么不保持封面贴顶、只让文字居中</h4>
         *
         * 那样文字中线在组中线、封面中线在"贴顶后"的位置，两者差
         * (组高 − 封面高)/2。组 80dp 时差 8dp，组 160dp 时差 48dp ——
         * 卡片越大偏得越多，正是用户要消掉的那种"不居中"。
         *
         * 用户这句「歌名+歌手的中心和封面水平居中」把封面定为基准线，
         * 唯一能让两者恒等价的排法是都居中。副作用是封面不再贴卡片顶
         * （m407 的旧要求）；但 m430 之后最矮态组高恰好等于封面高，
         * 上下留白都为 0，最矮态观感与贴顶完全一致。
         */
        /*
         * m679：改回 TOP —— 封面到卡片顶的间距恒定（用户「导航态/非导航态封面
         * 顶端间距不一致」）。m431 为「歌名与封面中心线对齐」改成 CENTER_VERTICAL，
         * 但那让封面顶距 = (strip 高 − coverEdge)/2：导航态卡片被压矮、strip 吃
         * weight 变高时，这个余量跟着变，间距就不一致。本次需求优先，封面贴顶、
         * 顶距恒为 PAD_DP；歌名同步贴顶（rightCol / title 一起改回 TOP），回到
         * m407 的「封面顶边与歌名顶边同源」口径。只改 applyFull，中卡/小卡不动。
         */
        strip.setGravity(Gravity.TOP);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        /*
         * m407：setGravity 不自动 requestLayout。
         *
         * LinearLayout.setGravity 只是改字段，不调 requestLayout —— 若本轮
         * 卡片尺寸没变（形态没切换、只是重新 apply），measure/layout 不会重跑，
         * 子 View 的纵向位置仍是上一次 CENTER_VERTICAL 算出来的。
         * 实测现象：gravity 已经改成 TOP，uiautomator 读到的 media 仍在
         * strip 正中（[879,457] vs strip 顶 440，差 17px = (147−112)/2）。
         * 手动 requestLayout 保证这一轮重新排。
         */
        strip.requestLayout();
        moveTo(strip, media);
        moveTo(strip, rightCol);

        /*
         * 封面宽度：按组高算，上限 64dp（m406 用户「封面最大如截图」）。
         * 用 rowEdgeDp 而不是 edgeDp —— 后者吃"整卡高"，在大卡上会算出
         * 140dp 上限，正是本次要收掉的那个尺寸。
         */
        /*
         * m403（用户「封面页不统一」「拖动 UI 一直在跳动」）：封面边长走
         * **三档统一曲线** unifiedEdgeDp。
         *
         * <h4>大卡为什么用「等效卡高」而不是卡高本身</h4>
         *
         * 统一曲线的语义是"卡高减 8dp"。中卡/小卡里封面是并排的、能吃满高度，
         * 所以直接用卡高就是对的。但大卡是**堆叠**结构：
         *
         * <pre>
         *   卡高 = 组(封面+歌名) + 歌词 + 进度14 + 三键42
         *   → 封面能用的高度 = 卡高 − 歌词 − 14 − 42
         * </pre>
         *
         * 若直接传卡高，180dp 卡会算出 172dp 封面，而 strip 只有 124dp ——
         * 绘制层夹到 124dp，180/200/220 三档全部撞在同一个天花板上，
         * 表现为"拖高封面不动"（实测三档都是 231px）。
         *
         * 所以先减掉歌词/进度/三键，把剩余高度当"等效卡高"喂给曲线。
         * 这样封面随 strip 变大而变大，且与中卡在同一高度下算出同一个数
         * （中卡没有歌词/进度时 strip 就是卡高 - seek，两条线重合）。
         */
        int stripHDp = Ui.dpOf(c, Math.max(groupH, 1));
        /*
         * 传 hasOverhead=true：stripHDp 已经扣过歌词/进度/三键，
         * 不能再让 tierEdgeDp 扣第二遍。
         */
        /*
         * m685（用户「别再缩小封面了」）：回到 m408 的恒定 64dp，任何档位都不夹取。
         *
         * m684 曾在导航态把封面夹到 MIN_EDGE_DP(48) 来给歌词腾高度，用户明确否掉。
         * 重新核算也不需要缩：导航态音乐卡实测 173.7dp，固定开销 = strip(64+8×2=80)
         * + seek 14 + 三键 51 = 145dp，剩余 28.7dp ≥ 一行 27dp —— 封面保持 64dp
         * 一样放得下一行。门槛按这个真实预算设成 172（见 MediaShape.LYRIC_NAV_MIN_DP）。
         */
        int coverEdge = cn.aomcarfiled.data.MediaCoverEdge.tierEdgeDp(stripHDp, true);
        // m752：仪表盘等宽大音乐卡将头部封面抬到 88dp，避免 64dp 小图缩在左上角显得失衡。
        if (getWidth() >= Ui.dp(c, 360) && hDp >= 280) {
            coverEdge = Math.max(coverEdge, 88);
        }
        media.setRowCoverEdgeDp(coverEdge);

        /*
         * 组装 col：[strip(weight1) | lyric(固定高) | controls(固定高)]。
         *
         * strip 走 ensureInCol（它可能还在 col 里，要挪位置），
         * lyric / controls 用 removeView + addView —— 它们不是 LinearLayout，
         * 套不上 ensureInCol 的签名；而且上面刚 detach 过，直接加就行。
         */
        ensureInCol(strip, 0);
        col.addView(lyric, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, lyricH));
        /*
         * m401：seek 在歌词下方、三键上方 —— 与三键同属"卡底操作区"。
         *
         * m426：矮卡（140~159dp）不挂 seek。它一旦挂上去就占 14dp 固定高，
         * GONE 也仍然吃 LinearLayout 的固定 LayoutParams 高度 —— 实测过
         * m401 那次「controls 高=0」就是同一个坑（GONE 的子 View 仍在布局里）。
         * 所以这里必须**真的不加**，而不是加进去再设 GONE。
         */
        if (showSeek) {
            col.addView(seek, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(c, SEEK_ROW_DP)));
        }
        col.addView(controls, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, controlsH));

        /*
         * m402：media 视图必须是**正方形**（宽=高=coverEdge），不能再 MATCH_PARENT。
         *
         * 用 MATCH_PARENT 时 media 会吃满整个组高（实测 274px），而绘制层
         * 按 32% 卡宽算出 121px 的正方形画在 274px 高的视图里 —— 视图本身
         * 是竖长条，父容器的触摸区、clipChildren 边界都跟着变形，
         * 实测 uiautomator 读出的封面 bounds 就是 121×274。
         *
         * 参考图的封面是标准正方形、垂直居中。这里给固定高，strip 的
         * Gravity.CENTER_VERTICAL 负责居中。
         */
        lpOf(media, Ui.dp(c, coverEdge), Ui.dp(c, coverEdge), 0f);
        lpOf(rightCol, 0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        marginLeftOf(rightCol, Ui.dp(c, ROW_COL_GAP_DP));
        lpOf(title, ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0f);
        seek.setAlignToCover(false);

        /*
         * m408：strip 改成「封面高 + 上下呼吸」，不再吃 weight=1。
         *
         * <h4>为什么必须取消 weight</h4>
         *
         * 封面恒定 64dp 之后（用户「大卡封面不再变大」），strip 若继续吃
         * weight=1 会把卡片变高带来的全部空间都吞进去，而栏内只有
         * 「封面 | 歌名」一行内容 —— 那截空间就变成封面正下方的纯空白：
         *
         * <pre>
         *   140dp 卡 → 组 84  → 空白 20dp
         *   167dp 卡 → 组 111 → 空白 47dp（实测截图）
         *   300dp 卡 → 组 186 → 空白 122dp
         * </pre>
         *
         * 卡片越大空白越夸张，与「封面歌名进度三键紧凑成一块」的观感相反。
         *
         * <h4>m411（用户「大卡模式下，三键没有置底，封面没有置顶」）：</h4>
         *
         * m408 我为了消掉"封面下方一大块空白"，把 strip 改成固定高 + col 居中。
         * 那个做法解决了空白，却带出两个新问题：
         *
         * <pre>
         *   封面不贴卡片顶端（居中后上下各留一截）
         *   三键不贴卡片底端（同理）
         * </pre>
         *
         * 用户要的是"封面顶格、三键沉底"，两者之间多出来的高度才是留白。
         *
         * <h4>正确做法：用 weight 把中间撑开，而不是让整体居中</h4>
         *
         * <pre>
         *   col(竖) = [ strip(固定高，贴顶) | 歌词(weight，吃剩余) | 进度(14dp) | 三键(42dp，贴底) ]
         * </pre>
         *
         * 把 weight 从"删除"改成"交给歌词区"：
         *   · 有歌词（≥200dp）：歌词拿 weight=1，它自然占满中间，视觉上
         *     封面在顶、歌词在中、进度与三键沉底 —— 正是大卡应有的样子
         *   · 没歌词（140~199dp）：歌词 GONE 且不占位，此时中间没有任何
         *     weight 子项，col 会把这几块按顺序从顶部排下去 —— 封面贴顶、
         *     进度与三键紧跟在下方，剩余空白落在最底部
         *
         * 也就是说：**贴顶是锚点，不是居中**；空白要么被歌词吃掉，要么
         * 落在卡片底部（而不是把封面往下推）。
         */
        /*
         * ============================================================
         * m412（用户「三键要始终处于底端，当前存在跳变」）：
         * **撑开元素恒定是 strip，不再让歌词当撑开者。**
         *
         * <h4>跳变的根因</h4>
         *
         * m411 我让歌词在 showLyric 时吃 weight=1。问题在于这个条件
         * 在 200dp 处翻转：
         *
         * <pre>
         *   199dp：无 weight 子项 → col 从顶往下排 → 剩余空白落在三键下方
         *          → 三键悬空，距卡底 0dp（因为 groupH 恰好填满）
         *   200dp：歌词出现并吃 weight → 三键被压到底
         * </pre>
         *
         * 实测跨过 200dp 三键位移 20dp —— 这正是用户说的"跳变"。
         * 更糟的是 140~199dp 整档，strip 是固定高、没有元素吃剩余，
         * 三键永远悬空，用户看到的就是"三键没到底"。
         *
         * <h4>改法：把 weight 从条件表达式里拿出来</h4>
         *
         * strip 恒定 weight=1（唯一撑开者），lyric 回归固定高：
         *
         * <pre>
         *   col(竖) = [ strip(weight=1，贴顶) | lyric(固定高) | seek(14) | controls(42，贴底) ]
         * </pre>
         *
         * 这样无论 showLyric 是真是假，三键上方永远有且只有一个吃剩余的
         * 子项，三键也就**恒定贴底**，跨 200dp 零位移。
         *
         * <h4>封面不贴底怎么办（m408 的老问题）</h4>
         *
         * strip 吃 weight 后会变高，封面若 CENTER_VERTICAL 就会浮到中间。
         * 所以 strip 保持 TOP（封面贴顶），多余空间落在**封面下方**——
         * 这正是 m408 想消除的那块空白，但现在它是"卡片比内容高"的必然
         * 结果，且比"三键悬空/跳变"可接受得多：视觉上信息从上往下排，
         * 底部由三键收口。
         */
        /*
         * ============================================================
         * m416（用户「歌词页不是从封面下面开始」）：
         * **weight 从 strip 移到 lyric**，多余高度归歌词区。
         *
         * <h4>m412 那个决定造成了什么</h4>
         *
         * m412 为了「三键恒定贴底、跨 200dp 零位移」，把唯一 weight 给了
         * strip。后果是卡高超出内容时，**多余高度全堆在 strip 内、封面下方**：
         *
         * <pre>
         *   卡 166..701（535px）
         *   ├ strip   166..440（274px，其中封面只占 166..278）
         *   │          ↕ 278..440 = 162px 纯空白
         *   ├ lyric   440..587
         *   ├ seek    587..612
         *   └ controls 612..701
         * </pre>
         *
         * 封面底 278 到歌词顶 440 之间空 162px（92.5dp）—— 用户看到的就是
         * 「歌词没紧贴封面下方开始」，中间一大片空。
         *
         * <h4>为什么改 lyric 吃 weight 不会重演 m412 的跳变</h4>
         *
         * m412 之所以选 strip，是因为当时 lyric 的 weight 是**条件式**的
         * （只有 showLyric 才 1），导致 140~199dp 档没有任何元素撑开、
         * 三键悬空，跨 200dp 时又突然有人吃剩余、三键位移 20dp。
         *
         * 现在两个都无条件：
         *   · lyric **始终存在**（showLyric 为假时 height=0、weight=0）
         *   · controls 恒定固定高、贴底
         *
         * 但 showLyric 为假时若把 weight 给 lyric，它会把高度撑成一条空白带。
         * 所以这里用**同一个判据分区**：
         *
         * <pre>
         *   showLyric = true  → strip 固定内容高，lyric weight=1（吃剩余）
         *   showLyric = false → strip weight=1（吃剩余），lyric 高 0 重 0
         * </pre>
         *
         * 两种情形下都**恰好有一个**元素吃剩余，三键始终贴底 —— m412 的
         * 契约保住了，而大卡里歌词紧贴封面下方，中间不再有空白。
         *
         * <h4>歌词高度怎么算</h4>
         *
         * 有 weight 后 lyric 的 height 只是**最小高度提示**：LinearLayout
         * 会先按 height 量、再把剩余按 weight 补给带 weight 的子项。所以
         * {@code lyricHeightDp()} 退化成「歌词至少占多高」，超出部分由
         * 权重自动补齐 —— 正是"歌词是主体"该有的行为。
         */
        int stripH = Ui.dp(c, coverEdge
                + cn.aomcarfiled.data.MediaCoverEdge.PAD_DP * 2);
        if (showLyric) {
            lpOf(strip, ViewGroup.LayoutParams.MATCH_PARENT, stripH, 0f);
            lpOf(lyric, ViewGroup.LayoutParams.MATCH_PARENT, lyricH, 1f);
        } else {
            lpOf(strip, ViewGroup.LayoutParams.MATCH_PARENT, stripH, 1f);
            lpOf(lyric, ViewGroup.LayoutParams.MATCH_PARENT, lyricH, 0f);
        }
        lpOf(controls, ViewGroup.LayoutParams.MATCH_PARENT, controlsH, 0f);
        // TOP 保持：封面贴顶，剩余由上面那个唯一的 weight 子项吸收
        col.setGravity(Gravity.TOP);
    }

    // ============================================================
    // m413：同形态尺寸更新
    //
    // 这三个方法是「形态没变、只是卡片被拖动改尺寸」时的唯一出口。
    // 职责边界严格限定在**这一形态真正依赖尺寸的那几个量**：
    // 不搬 View、不改父子关系、不改容器方向、不重设可见性。
    //
    // 为什么不复用 apply*()：那里面 ensureInCol / moveTo / detachRightColumn
    // 会连着做十几处 LayoutParams set 和 removeAllViews/addView。拖动时
    // 每帧跑一遍，LinearLayout 要重新 measure 整棵子树 —— 2G 机器上就是掉帧。
    // 而同一形态下这些结构操作的结果与尺寸无关，跑第二遍纯属重复。
    // ============================================================

    /**
     * 大卡歌词区高度（dp）—— **唯一口径**，applyFull 与 updateFullSize 共用。
     *
     * <h4>m414（用户「歌词也没正常显示」）：从「over × 0.8」改成「保底一行」</h4>
     *
     * 旧公式只从"超出 200dp 门槛的部分"里长歌词：
     *
     * <pre>
     *   208dp 卡 → over=8 → 8×0.8 = 6dp 歌词区
     * </pre>
     *
     * 而 LyricWidget 的行高是 {@code 字号 × 1.38}，默认字号 15sp 下约 21dp。
     * 6dp 连**一行都放不下** —— onDraw 里 maxLines 算出 0 行，文字被进度条
     * 压住只露上半截，用户看到的就是"歌词没正常显示"。
     *
     * 这是个纯算术问题：门槛 200dp 刚过时，可用空间必然接近 0，
     * 而"有歌词区"和"能显示一行字"是两件不同的事。
     *
     * <h4>新口径：保底一行，再随超出量增长</h4>
     *
     * <pre>
     *   lyricH = min( max(超出量 × 0.8, 一行高), 卡高 × 35% )
     * </pre>
     *
     * · 刚过 200dp：给足一行，歌词读得到
     * · 继续拉高：按 over×0.8 增长，直到 35% 封顶
     * · 封顶后不再长，避免把底部操作区压到边
     *
     * 为什么保底不取"永远是最大值"：那样拉高卡片歌词区纹丝不动，
     * 等于砍掉 m402 定下的"歌词是主体"。只补最低那一档，增长曲线原样保留。
     *
     * @param hDp 卡片净高（dp）
     * @return 歌词区高度（dp）；不显示歌词时返回 0
     */
    /**
     * m680：是否显示歌词 —— 导航态用更低门槛（{@link cn.aomcarfiled.data.MediaShape#LYRIC_NAV_MIN_DP}）。
     *
     * <p>为什么放在 MediaCard 包装而不是改 MediaShape.lyricVisible：后者是纯规则函数，
     * 被离线断言直接调用，塞进 NavCardStore 的全局导航态会破坏它的纯函数性。
     * 这里按当前是否导航选门槛，非导航态行为与 m679 完全一致。
     */
    /**
     * m688：导航态是否真的在挤音乐卡 —— 用导航卡**实际占位**判据，不再只看
     * 10019 的 5/8 锁存。
     *
     * <h4>为什么换判据</h4>
     *
     * 真车导航时高德不一定发 10019=5/8（m629/m640 的现场结论），主页导航卡
     * 靠的是「10001 路线分片新鲜内容」判据（{@code NavCardStore.active}）。
     * 只发 10001 时导航卡亮了、把音乐卡压到 183dp，但 {@code isNavigating()}
     * 仍是 false → 门槛停在 200dp → 歌词一行都不显示（模拟器复现：
     * NavGate active=true，LyricWidget GONE）。
     *
     * 用 {@code NavCardStore.active(c)} 后，「导航卡显隐 / 布局让位 / 歌词门槛」
     * 三条口径同源：导航卡在占位就按 172 门槛，导航卡不在就按 200 门槛。
     */
    private static boolean navSqueeze(android.content.Context c) {
        return cn.aomcarfiled.data.NavCardStore.active(c);
    }

    private static boolean lyricVisible(android.content.Context c, int hDp) {
        return navSqueeze(c)
                ? cn.aomcarfiled.data.MediaShape.lyricVisibleNav(hDp)
                : cn.aomcarfiled.data.MediaShape.lyricVisible(hDp);
    }

    private int lyricHeightDp(android.content.Context c, int hDp) {
        if (!lyricVisible(c, hDp)) return 0;
        /*
         * m593：保底那"一行"必须按**实际字号**算。
         *
         * 旧口径写死 LYRIC_MIN_LINE_DP = 21dp，依据是「15sp × 1.38 ≈ 20.7」——
         * 可歌词默认字号是 18sp（行高 24.8dp），保底先天矮 4dp：一行字就把
         * 上下两边顶满，于是压到歌名与进度条上。用户读作「字比卡里其它内容大一圈、
         * 叠在一起」。现在一行、三行两档都由 LyricLayoutPolicy 按字号算。
         */
        int sp = cn.aomcarfiled.data.Prefs.lyricSizeSp(c);
        int oneLine = Math.round(sp * cn.aomcarfiled.data.LyricLayoutPolicy.LINE_RATIO) + 2;
        int threeLine = cn.aomcarfiled.data.LyricLayoutPolicy.bandDp(sp);

        /*
         * m684（用户「默认布局下只显示一行歌词，至少能三行」）：旧公式长不到三行。
         *
         * <h4>旧口径为什么永远只有一行</h4>
         *
         *   grow = (hDp − 门槛) × 0.8，门槛 200dp。
         *   220dp 卡 → over 20 → grow 只有 16dp；
         *   260dp 卡 → grow 48dp；
         *   而三行需要 bandDp(18sp)=69dp → 要 hDp ≥ 287dp 才够。
         *   普通大卡落在 200~260dp，于是歌词区恒在 27~48dp，**永远只有一行**。
         *   （用户实测：卡 332px=190dp 时歌词区仅 53px=30dp，即一行。）
         *
         * <h4>新口径：先算「安全可给」再取三行目标</h4>
         *
         *   安全上限 = 卡高 − 封面(64+8×2=80) − seek 14 − 三键 51
         *   即：把封面压到最小仍放得下，才允许歌词占这么多。
         *   目标 = min(三行需求, 卡高 35%)，且不低于一行。
         *
         *   <pre>
         *   220dp → 安全 75, 目标 min(69, 77)=69 → 69dp  三行 ✓
         *   190dp → 安全 45, 目标 min(69, 66)=66 → 45dp  一行半
         *   174dp(导航) → 安全 29, 目标 min(69,60)=60 → 29dp  一行 ✓（封面仍 64）
         *   </pre>
         *
         * 不再用「超出门槛的部分」做渐进：那个系数 0.8 是给「歌词不该抢封面」设计的，
         * 但 m402 之后歌词本就是主体，且实测根本长不满三行。改成按剩余空间给足，
         * 拉高卡片时歌词仍会继续长（安全上限随卡高变），单调性没丢。
         */
        // m685：封面不再缩（恒定 64dp），所以安全上限必须按 64+pad 算，不能再用 48。
        int coverFloor = cn.aomcarfiled.data.MediaCoverEdge.MAX_EDGE_DP
                + cn.aomcarfiled.data.MediaCoverEdge.PAD_DP * 2;
        int seekFloor = cn.aomcarfiled.data.MediaCoverEdge.SEEK_ROW_DP;
        int safe = hDp - coverFloor - seekFloor - CONTROLS_ROW_DP;
        int cap = Math.max(oneLine, (int) (hDp * LYRIC_MAX_RATIO));
        int upper = Math.min(threeLine, cap);
        int h = Math.max(oneLine, Math.min(Math.max(oneLine, safe), Math.max(oneLine, upper)));
        return Math.max(1, Math.min(h, Math.max(oneLine, upper)));
    }

    /**
     * 大卡同形态尺寸更新（m413）。
     *
     * <p>结构已经由 {@link #applyFull} 摆好（col 里是 strip / lyric / seek /
     * controls，strip 里是 media / rightCol），这里只重算四个尺寸量：
     *
     * <ol>
     *   <li>歌词显隐（跨 200dp 门槛）</li>
     *   <li>歌词区高度（原来在 applyFull 里的公式，一字不改）</li>
     *   <li>封面边长（tierEdgeDp 吃等效组高，与 applyFull 同一口径）</li>
     *   <li>strip 高度 —— 它恒定 weight=1，高只作为 measure 提示</li>
     * </ol>
     *
     * <h4>为什么这里必须重新处理歌词显隐</h4>
     *
     * 200dp 门槛翻转时 {@code MediaShape.resolve} 返回的仍是 FULL（形态没变），
     * 所以 applyShape 会走这条路而不是完整布局。若这里不处理，
     * 歌词区就会停在上一档的可见性上 —— 这正是 m403 在 onSizeChanged
     * 里特意加 {@code lyricNow != appliedLyricOn} 判据的原因。
     */
    private void updateFullSize(Context c, int w, int hDp) {
        boolean showLyric = lyricVisible(c, hDp);
        setVisible(lyric, showLyric);

        /*
         * m427（用户「音乐卡片进度条丢失」）：这条快路径**漏了进度条的收放**。
         *
         * <h4>为什么丢</h4>
         *
         * applyShape 判定「形态没变」时就只走 updateFullSize。而 140~159dp 与
         * ≥160dp 都落在 FULL 这一档 —— 形态没变，进度条却该跟着高度进出。
         * 这条路径既不调 setVisible(seek)，也不重新挂载，于是：
         *
         *   · 从 ≥160dp 拖到 140~159dp → seek 仍 VISIBLE 但下面 groupH 不再扣它，
         *     封面/歌词会吃到多出来的 14dp，元素错位；
         *   · 从 140~159dp 拖回 ≥160dp → seek 停在上一次的隐藏状态，
         *     **再也回不来**，用户看到的就是「进度条丢失」。
         *
         * 修法与 applyFull 保持同一口径：按高度判断 + 该挂就挂、该撤就撤。
         */
        boolean showSeek = MediaShape.seekVisible(hDp);
        setVisible(seek, showSeek);
        if (showSeek && seek.getParent() == null) {
            // 之前因矮卡被撤下过，现在要重新回到 col 里、且位于三键之前。
            detachSeekForReinsert(c);
        } else if (!showSeek && seek.getParent() != null) {
            col.removeView(seek);
        }

        int cardHPx = (int) Ui.dpf(c, hDp);
        int controlsH = Ui.dp(c, CONTROLS_ROW_DP);

        /* 歌词高度：与 applyFull 完全同一公式（over×0.8，封顶卡高 35%）。 */
        /*
         * m414：lyricHeightDp() 返回 **dp**，而 lpOf 的 height 参数是 **px**。
         * 这里必须包一层 Ui.dp() —— 我第一版直接把它当 px 传下去，
         * 于是 21 "px" 落到屏幕上只有 12dp，歌词区还是放不下一行。
         */
        int lyricH = Ui.dp(c, lyricHeightDp(c, hDp));

        /* 组高 = 卡高 − 歌词 − 进度 − 三键；喂给封面曲线当"等效卡高"。 */
        int seekH427 = showSeek ? Ui.dp(c, SEEK_ROW_DP) : 0;
        int groupH = Math.max(0, cardHPx - lyricH - seekH427 - controlsH);
        int stripHDp = Ui.dpOf(c, Math.max(groupH, 1));
        /*
         * m685（用户「别再缩小封面了」）：回到 m408 的恒定 64dp，任何档位都不夹取。
         *
         * m684 曾在导航态把封面夹到 MIN_EDGE_DP(48) 来给歌词腾高度，用户明确否掉。
         * 重新核算也不需要缩：导航态音乐卡实测 173.7dp，固定开销 = strip(64+8×2=80)
         * + seek 14 + 三键 51 = 145dp，剩余 28.7dp ≥ 一行 27dp —— 封面保持 64dp
         * 一样放得下一行。门槛按这个真实预算设成 172（见 MediaShape.LYRIC_NAV_MIN_DP）。
         */
        int coverEdge = cn.aomcarfiled.data.MediaCoverEdge.tierEdgeDp(stripHDp, true);
        // m752：仪表盘等宽大音乐卡将头部封面抬到 88dp，避免 64dp 小图缩在左上角显得失衡。
        if (getWidth() >= Ui.dp(c, 360) && hDp >= 280) {
            coverEdge = Math.max(coverEdge, 88);
        }

        /*
         * setRowCoverEdgeDp 内部已有同值早退（MediaWidget.rowCoverEdgeDp() 比对），
         * 这里不必再包一层；lpOf 同样同值早退。所以拖动的多数帧只会
         * 真正写下 lyricH 与 strip 高两个值，代价极低。
         */
        media.setRowCoverEdgeDp(coverEdge);
        lpOf(media, Ui.dp(c, coverEdge), Ui.dp(c, coverEdge), 0f);
        /*
         * m416：weight 的归属必须与 applyFull 完全一致 —— 两边分叉会导致
         * 「拖一下卡片歌词又跑到下面去了」这种只在同一档内才出现的怪状态。
         *
         * 口径同 applyFull：有歌词时 lyric 吃剩余（紧贴封面下方），
         * 没歌词时 strip 吃剩余（封面下方留白，三键仍贴底）。
         */
        int stripH = Ui.dp(c, coverEdge
                + cn.aomcarfiled.data.MediaCoverEdge.PAD_DP * 2);
        if (showLyric) {
            lpOf(strip, ViewGroup.LayoutParams.MATCH_PARENT, stripH, 0f);
            lpOf(lyric, ViewGroup.LayoutParams.MATCH_PARENT, lyricH, 1f);
        } else {
            lpOf(strip, ViewGroup.LayoutParams.MATCH_PARENT, stripH, 1f);
            lpOf(lyric, ViewGroup.LayoutParams.MATCH_PARENT, lyricH, 0f);
        }
    }

    /**
     * 中卡同形态尺寸更新（m413）。
     *
     * <p>中卡真正依赖尺寸的只有两项：
     *
     * <ol>
     *   <li>封面边长 —— {@code tierEdgeDp2(行高)} 再按卡宽 fitWidth 夹一次</li>
     *   <li>歌手是否显示 —— {@code rowArtistVisible(行高)}（判据是高度，不是宽度）</li>
     * </ol>
     *
     * <h4>为什么宽高都要传</h4>
     *
     * 封面边长两个输入都要：行高定边长上限，卡宽定它能不能塞下
     * （fitWidth 会按剩余宽度再夹一次）。少传任何一个，宽高其一变化时
     * 封面就会停在旧值。
     *
     * <h4>关于"右列可用宽度"</h4>
     *
     * 右列是 weight=1，宽度由 LinearLayout 在 measure 阶段自动算出，
     * 不需要也不应该手工设 lp.width。这里保持 lpOf(rightCol, 0, MATCH_PARENT, 1f)
     * 不动即可 —— 0 + weight 就是"吃掉剩余宽度"的标准写法。
     */
    /**
     * m427：把 seek 重新插回 col，位置在 controls **之前**。
     *
     * <p>供 {@link #updateFullSize} 在「矮卡拖高、进度条该回来」时调用。
     * 不能简单地 {@code col.addView(seek)} —— 那会插到末尾，跑到三键下面去。
     */
    private void detachSeekForReinsert(Context c) {
        if (seek.getParent() == col) col.removeView(seek);
        int ctlIdx = col.indexOfChild(controls);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(c, SEEK_ROW_DP));
        if (ctlIdx >= 0) {
            col.addView(seek, ctlIdx, lp);
        } else {
            col.addView(seek, lp);
        }
        seek.setAlignToCover(false);
    }

    private void updateRowSize(Context c, int w, int hDp) {
        int cardWPx = w > 0 ? w : (appliedW > 0 ? appliedW : getWidth());
        if (cardWPx <= 0) cardWPx = Ui.dp(c, 240);
        int coverEdge = cn.aomcarfiled.data.MediaCoverEdge.fitWidth(
                Ui.dpOf(c, cardWPx),
                cn.aomcarfiled.data.MediaCoverEdge.tierEdgeDp2(hDp));
        media.setRowCoverEdgeDp(coverEdge);
        lpOf(media, Ui.dp(c, coverEdge), Ui.dp(c, coverEdge), 0f);

        /*
         * 歌手门槛只吃高度；setShowArtist/setTwoLine 内部同值早退，
         * 拖动跨过门槛时才真正 invalidate 一次。
         */
        boolean showArtist = MediaShape.rowArtistVisible(hDp);
        title.setTwoLine(showArtist);
        title.setShowArtist(showArtist);
    }

    /**
     * 小卡同形态尺寸更新（m413）。
     *
     * <h4>小卡真正依赖尺寸的只有封面边长</h4>
     *
     * 封面走 {@code miniEdgeDp(卡高)} 再按卡宽 fitWidth —— 卡片压矮时封面
     * 跟着缩，保证"封面 | 三键"这一行永远塞得下。
     *
     * <h4>为什么不动 MINI_TITLE_MIN_W_DP</h4>
     *
     * 那个常量（260dp，"卡宽够才画歌名"）是 m405 引入的，m408 用户重新定义
     * 三档分工后**已经废弃** —— 小卡固定不显示歌名（title 整块 detach 且
     * rightCol GONE），宽度再大也不出。常量留着是因为它记录了当时的取舍，
     * 但没有代码引用它；此处若复活这段逻辑，等于把 m408 的决策推翻，
     * 超出本次"只修正确性与更新效率"的范围。
     */
    private void updateMiniSize(Context c, int w, int hDp) {
        int cardWPx = w > 0 ? w : (appliedW > 0 ? appliedW : getWidth());
        if (cardWPx <= 0) cardWPx = Ui.dp(c, 240);
        int coverEdge = cn.aomcarfiled.data.MediaCoverEdge.fitWidth(
                Ui.dpOf(c, cardWPx),
                cn.aomcarfiled.data.MediaCoverEdge.miniEdgeDp(hDp));
        media.setRowCoverEdgeDp(coverEdge);
        lpOf(media, Ui.dp(c, coverEdge), Ui.dp(c, coverEdge), 0f);
    }

    /**
     * ③ 小卡：极矮档，只留可辨的封面 + 播放键，**文字与歌词全部退场**。
     *
     * <h4>为什么要有这一档</h4>
     *
     * m310 只有「大卡 / 横排」两档，卡片被拖到极矮（&lt;120dp）时仍按横排排：
     * 小封面 + 两行字 + 三键挤在 100dp 里，字被压成一条细线、按键半径也贴下限。
     * 用户 m314 明确把"小卡"单列成一档：
     *
     * <blockquote>「1 和 2 小卡中卡不显示歌词不切换」</blockquote>
     *
     * 也就是承认三档尺寸的存在，并且小卡上不承载歌词/文字信息。
     *
     * <h4>怎么排</h4>
     *
     * 横排（与中卡同方向，避免方向突变），但：
     *   · media 只画封面（bandMode=false → MediaWidget 在 compact 下不画歌名）
     *   · controls 拿到更大的宽度占比（空间全给小按键，否则按不中）
     *   · lyric 整块 GONE
     *   · m315：进度条也 GONE —— 这一档只有 120dp 以内的高度，14dp 的进度行
     *     会挤掉封面和三键的实际可点面积；「能操作」优先于「能看进度」。
     */
    private void applyMini(Context c, int hDp) {
        /*
         * m405（用户选定方案 A）：小卡补上歌名/歌手。
         *
         * <pre>
         *   改之前（只有封面+三键）      改之后
         *   ┌────────────────────┐     ┌─────────────────────────┐
         *   │ ┌────┐             │     │ ┌────┐ 鬼迷心窍          │
         *   │ │封面 │  [◀][▶][▶▶]│     │ │封面 │ 半吨兄弟          │
         *   │ └────┘             │     │ └────┘ ─────────         │
         *   └────────────────────┘     │  [◀]   [▶]   [▶▶]       │
         *                              └─────────────────────────┘
         * </pre>
         *
         * <h4>为什么不用 bandMode 让 MediaWidget 自己画歌名</h4>
         *
         * bandMode 是"封面下面叠一行字"的画法，覆盖在封面上、字号跟着绘制层走，
         * 无法做"歌名 + 歌手两行"。小卡现在要的是**独立的文字列**，
         * 与中卡/大卡共用 MediaTitleView（同一套字号、同一套省略号口径）。
         *
         * <h4>114dp 够不够</h4>
         *
         * 三键 42 + 进度 14 + 组 = 114 → 组只剩 58dp。
         * 封面按统一曲线算出约 60dp，歌名（单行 26dp）+ 歌手（含在两行 42dp 内）
         * 在 58dp 里放得下。所以小卡**默认只显示歌名**，够高才出歌手。
         */
        media.setCoverCenterInRow(false);
        col.setOrientation(LinearLayout.VERTICAL);
        media.setCompact(true);
        media.setMiniCoverLeft(true);
        /*
         * 关掉 bandMode：歌名交给 title 视图，绘制层只画封面。
         * 两者同时开会画出两条歌名（bandMode 在封面上叠一条、title 又在右侧一条）。
         */
        media.setBandMode(false);
        controls.setCompact(true);
        controls.setCoverPriority(false);
        controls.setShowProg(false);   // 进度走独立 seek
        /*
         * m408（用户「小卡模式封面位于三键左边，继续拉高变成大卡，显示歌名」）：
         * 小卡回到「封面 + 三键」两样，歌名/歌手**整块退场**。
         *
         * m405 曾给小卡加过歌名，但用户这次重新定义了三档的分工：
         *   · 小卡 = 能操作就够（封面 + 三键）
         *   · 大卡 = 加歌名/歌手（140dp 起）
         *   · 更 高 = 再出歌词（200dp 起）
         * 歌名是"变大之后多出来的信息"，不是小卡上要挤进去的东西。
         */
        setVisible(media, true);
        setVisible(lyric, false);
        setVisible(controls, true);
        setVisible(title, false);
        /*
         * 小卡空间紧：宽度不足时不出进度条，把高度让给封面与文字。
         * 阈值取 200dp —— 窄于此时封面 + 文字已经挤，再加一条进度只会更糟。
         */
        int wPx = appliedW > 0 ? appliedW : getWidth();
        int wDp = Ui.dpOf(c, Math.max(wPx, 1));
        /*
         * m408：小卡不出进度条。
         *
         * 小卡高度 < 140dp，装「封面 + 三键」已经把纵向空间用满，
         * 再塞 14dp 的进度行会把封面压到 40dp 以下（认不出内容）。
         * 进度属于"变大之后的信息"，与歌名同一条理由。
         */
        boolean showSeek = false;
        setVisible(seek, showSeek);
        seek.setAlignToCover(false);

        /* m413：高度由调用方传入，不再读 appliedH（那是上一轮的值）。 */
        /*
         * 歌手只在够高时出现（沿用中卡的门槛语义，但小卡上限低，
         * 用小卡自己的门槛：≥140dp 才给第二行）。114dp 默认单行歌名。
         */
        /*
         * 歌手门槛：114dp 的卡里，组高 = 114 − 42(三键) − 14(进度) = 58dp，
         * 两行文字（歌名 26 + 缝 2 + 歌手 16 = 44dp）放得下。
         *
         * 所以门槛取 112dp（中卡下界附近）—— 从进小卡档就能显示两行。
         * 原来写 140dp 是我按"空间紧"猜的，没算过预算，实测歌名孤零零
         * 挂在右上角反而更空。
         */
        boolean showArtist = hDp >= 112;
        title.setAlignTop(false);  // m407：中卡视图高≈字高，保持居中
        title.setTwoLine(showArtist);
        title.setShowArtist(showArtist);

        // ---- 容器归位 ----
        detach(media);
        detach(title);
        detach(seek);
        detach(controls);
        detach(lyric);
        if (strip.getParent() == col) col.removeView(strip);
        if (rightCol.getParent() == col) col.removeView(rightCol);
        strip.removeAllViews();
        rightCol.removeAllViews();

        rightCol.setOrientation(LinearLayout.VERTICAL);
        rightCol.setGravity(Gravity.TOP);
        // m408：小卡不用右列 —— title 已 GONE，容器也撤掉，否则它仍吃 weight=1 占住整列宽度
        rightCol.setVisibility(View.GONE);
        /*
         * m408：小卡必须把 title 的**内部状态**也复位，不能只撤视图。
         *
         * <h4>为什么</h4>
         *
         * title（MediaTitleView）是构造期常驻的单例视图，三档共用。applyFull
         * 里把它设成 showArtist=true / twoLine=true；切回小卡时若不复位，
         * 那些字段就留在 true 上 —— 自检读到的正是「139dp(小卡) showArtist=true」。
         *
         * 这和 m401「GONE 的 View 仍是子 View」是同一类坑：撤掉视图不等于
         * 复位状态。三档共用同一批 View 就要求每个 apply* 都把自己用的
         * 状态显式声明一遍，不能假定"上一次是谁设的"。
         */
        title.setShowArtist(false);
        title.setTwoLine(false);
        title.setAlignTop(false);
        detach(title);   // 小卡没文字，title 完全不参与布局

        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setGravity(Gravity.TOP);
        /*
         * m407（用户「音乐封面一行应该紧卡片顶端」）：小卡封面必须贴顶。
         *
         * m407 的第一次修改只动了 applyRow —— 因为两处代码字面完全相同，
         * 我的批量替换 count==1 校验扑空后发现 applyMini 其实没改到。
         * 漏改的表现很隐蔽：诊断日志里 strip.gravity=0x800013
         * （CENTER_VERTICAL|START，而不是 TOP|START），封面被推到
         * (147−112)/2 = 17px 处居中。
         *
         * 小卡的 strip 吃 weight=1（除掉进度/三键后约 147px 高），
         * 封面只有 64dp=112px，所以必须显式靠上。
         */
        moveTo(strip, media);
        // m408：小卡 strip 只装封面，三键走 col 底部（不是右列）

        // ---- 封面边长：三档统一曲线 ----
        /*
         * m408：小卡封面走 miniEdgeDp（卡高 − 呼吸），不走统一曲线。
         *
         * 统一曲线对大卡返回恒定 64dp —— 但小卡只有 100~139dp 高，
         * 64dp 封面 + 42dp 三键并排时纵向还算得下，可卡片压到 90dp 以下
         * 就会溢出。miniEdgeDp 让封面跟着卡高缩，永远塞得进这一行。
         */
        int coverEdge = cn.aomcarfiled.data.MediaCoverEdge.fitWidth(
                wDp,
                cn.aomcarfiled.data.MediaCoverEdge.miniEdgeDp(hDp));
        media.setRowCoverEdgeDp(coverEdge);
        // 正方形（m402 教训：MATCH_PARENT 会把视图拉成竖条）
        lpOf(media, Ui.dp(c, coverEdge), Ui.dp(c, coverEdge), 0f);
        lpOf(rightCol, 0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        marginLeftOf(rightCol, Ui.dp(c, ROW_COL_GAP_DP));
        lpOf(title, ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0f);

        /*
         * ============================================================
         * m408 修正：小卡是**一行**「封面 | 三键」，不是上下两行。
         *
         * <h4>用户原话</h4>
         *
         * 「小卡模式封面位于三键**左边**，继续拉高变成大卡」
         *
         * 我第一版做成 `col(竖) = [strip[封面] | 三键]` —— 封面在上、三键在下
         * 横跨整卡宽。那是上下列，不是"左边"。自检抓到的正是这一点：
         * 封面右=84、三键左=0，横向左右关系根本不成立。
         *
         * <h4>正确结构</h4>
         *
         * <pre>
         *   col(竖) = [ strip(横) = [ 封面 | 三键 ] ]
         * </pre>
         *
         * 封面与三键同一行、左右并排，三键吃固定宽度、封面拿剩余 ——
         * 卡片压得再矮这一行也只有一个行高，不会被两行内容撑破。
         * ============================================================
         */
        moveTo(strip, controls);
        ensureInCol(strip, 0);
        /*
         * seek 在小卡不显示（showSeek 恒 false），col 里只剩 strip 一项。
         * 仍显式保留 seek 的处理：万一将来恢复，位置是对的。
         */
        if (showSeek) {
            col.addView(seek, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(c, SEEK_ROW_DP)));
        }
        lpOf(strip, ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        /*
         * 三键固定宽 140dp（m314 起沿用的口径：这个宽度里按键半径够大、不挤）。
         * weight=0 让它固定，封面那侧吃掉其余宽度。
         */
        lpOf(controls, Ui.dp(c, 140), ViewGroup.LayoutParams.MATCH_PARENT, 0f);
        col.setGravity(Gravity.CENTER_VERTICAL);

    }

    /**
     * ② 中卡（m317 右列化）：封面独占左列；右列上方是歌名/歌手，下方是三键；
     * 底部一条进度条从封面左下角起横穿到卡片右缘。歌词整块退场。
     *
     * <pre>
     *   ┌──────────┬────────────────┐
     *   │          │ 歌名 / 歌手     │  ← title
     *   │  封面     ├────────────────┤
     *   │  (media) │ 上一首 播放 下一首 │  ← controls
     *   └──────────┴────────────────┘
     *   └────────── 进度条(seek) ──────┘  ← 14dp，起点对齐封面左下
     * </pre>
     *
     * <h4>为什么从「封面+歌名同排」改成这个结构（用户反馈）</h4>
     *
     * 用户对照中卡参考图指出「歌名要排在三键上面」。原结构是 MediaWidget 把
     * 封面和歌名当作一组画在左边、三键整组在右边，歌名与三键左右同排，
     * 达不到"上面"的要求。现在文字拆到独立的 {@link MediaTitleView}，
     * MediaWidget 只画封面（bandMode=false），右列由 title + controls 竖排。
     *
     * <h4>进度条为什么仍独占底行</h4>
     *
     * 中卡高度只有 120~200dp，进度条若塞进封面或控件内部，两端都要各自让位，
     * 谁都画不完整。独占一行后"从封面左下开始"只需 seek 自己换算起点
     * （见 {@link MediaSeekBar#setAlignToCover}）。
     */
    private void applyRow(Context c, int hDp) {
        /*
         * m404（用户选定方案 ①）：中卡结构改成**与大卡同构**。
         *
         * <pre>
         *   改之前（m378 两列）        改之后（与大卡同构）
         *   ┌────┬──────────────┐    ┌────────────────────┐
         *   │    │ 歌名          │    │ ┌────┐ 歌名         │
         *   │封面 │ 歌手          │    │ │封面 │ 歌手         │
         *   │    │ [键键键]      │    │ └────┘             │
         *   └────┴──────────────┘    │   ────────          │
         *                             │  [◀]  [▶]  [▶▶]    │
         *                             └────────────────────┘
         * </pre>
         *
         * <h4>为什么改</h4>
         *
         * 旧结构里三键占掉右列下半部分，文字只剩窄窄一条；歌名贴在封面顶部、
         * 下方大片空白（用户实测截图确认）。三键挪到底部后，文字拿到**整行宽度**，
         * 且不再与按键抢位置。
         *
         * 顺带解决「封面不统一」：三档都是「封面左、文字右」，跨档只改歌词区
         * 有无与尺寸，不再有"文字在右 vs 文字在上"的结构切换。
         *
         * <h4>为什么中卡下限同时提到 160dp</h4>
         *
         * 这个结构要 三键 42 + 进度 14 + 封面/文字行。112dp 时只剩 56dp
         * 给"封面+文字"，封面会被压到 48dp —— 比改动前更小，等于倒退。
         * 160dp 剩 104dp，封面才能到 96dp。
         */
        media.setCoverCenterInRow(false);
        /*
         * 行高以 applySegments 传入的值为准，不读 appliedH：断言路径下
         * appliedH 可能是上一轮残留（实测量过 250dp 大卡再量 130dp 中卡，
         * 读到的仍是 250dp）。
         */
        /*
         * m413：行高直接用传入的 hDp。
         *
         * 原来读 rowHeightForApply（applySegments 赋的值）或 getHeight()：
         * 前者在正常拖动路径下是**上一位数**（只有断言路径才赋值），
         * 后者在 applyShape 派发时刻仍是旧的 —— 两条都不等于本次高度。
         */
        // m413：行高就是传入的 hDp，不再另设 rowH 中转变量。
        col.setOrientation(LinearLayout.VERTICAL);
        setCompacted(true);

        // 封面只画封面；文字交给 title 视图（与大卡一致）。
        media.setCoverTopAlign(false);
        media.setBandMode(false);
        media.setMiniCoverLeft(false);
        setVisible(media, true);
        setVisible(lyric, false);      // 中卡不出歌词区（那是大卡 ≥200dp 的事）
        setVisible(controls, true);
        setVisible(title, true);
        setVisible(seek, true);        // 中卡有进度条（m401 曾隐藏，m404 恢复）
        seek.setAlignToCover(false);
        controls.setCompact(true);
        controls.setCoverPriority(false);
        controls.setShowProg(false);   // 进度走独立 seek，不在控件组内部

        // m413：hDp 已是方法参数，这里不再重复声明。
        boolean showArtist = MediaShape.rowArtistVisible(hDp);
        /*
         * m407（用户「音乐封面一行应该紧卡片顶端」）：小卡也贴顶。
         *
         * 小卡的 strip 吃 weight=1（除掉进度/三键后约 147px 高），
         * 封面只有 64dp=112px —— CENTER_VERTICAL 会把封面推到正中，
         * 上方空出 (147−112)/2 ≈ 17px。用户要的是紧贴卡片顶端。
         */
        title.setAlignTop(true);
        title.setTwoLine(showArtist);
        title.setShowArtist(showArtist);

        // ---- 容器归位 ----
        detach(media);
        detach(title);
        detach(seek);
        detach(controls);
        detach(lyric);
        if (strip.getParent() == col) col.removeView(strip);
        if (rightCol.getParent() == col) col.removeView(rightCol);
        strip.removeAllViews();
        rightCol.removeAllViews();

        // 右列只有文字（与大卡的 rightCol 同构）。m407：与封面同靠上沿。
        rightCol.setOrientation(LinearLayout.VERTICAL);
        rightCol.setGravity(Gravity.TOP);
        rightCol.setVisibility(View.VISIBLE);
        moveTo(rightCol, title);

        // 组：封面在左、文字在右。m407：竖直方向靠上，封面紧卡片顶端。
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setGravity(Gravity.TOP);
        moveTo(strip, media);
        moveTo(strip, rightCol);

        // ---- 封面边长：三档统一曲线 ----
        int cardW = appliedW > 0 ? appliedW : getWidth();
        if (cardW <= 0) cardW = Ui.dp(c, 240);
        int coverEdge = cn.aomcarfiled.data.MediaCoverEdge.fitWidth(
                Ui.dpOf(c, cardW),
                cn.aomcarfiled.data.MediaCoverEdge.tierEdgeDp2(hDp));
        media.setRowCoverEdgeDp(coverEdge);
        // 封面视图是正方形（m402 教训：MATCH_PARENT 会把视图拉成竖条）
        lpOf(media, Ui.dp(c, coverEdge), Ui.dp(c, coverEdge), 0f);

        // ---- col：[组(weight1) | 进度 14dp | 三键 42dp] ----
        ensureInCol(strip, 0);
        col.addView(seek, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(c, SEEK_ROW_DP)));
        col.addView(controls, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(c, CONTROLS_ROW_DP)));

        lpOf(strip, ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        lpOf(rightCol, 0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        marginLeftOf(rightCol, Ui.dp(c, ROW_COL_GAP_DP));
        lpOf(title, ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0f);
        // 歌词整块不进 col（GONE 且已 detach），保持结构干净
        col.setGravity(Gravity.TOP);
    }

    /** 把某块搬进指定容器（已经在里面就什么都不做）。 */
    /**
     * 把某块搬进指定容器（已经在里面就什么都不做）。
     *
     * <h4>m408：title 必须用 WRAP_CONTENT，不能 MATCH_PARENT</h4>
     *
     * 原来不分类型一律给 MATCH_PARENT×MATCH_PARENT。title（歌名视图）是
     * 自绘的文字块，它的高度应当等于文字高度；被撑满 rightCol 之后
     * {@code title.getHeight()} 就等于整列高度（实测 140px），而文字块只有
     * 52px —— 断言看到「标题高=140 块高=52」，看起来像留白失控，其实是
     * 视图被 MATCH_PARENT 撑满了。
     *
     * 更糟的是 {@link #lpOf} 的早退判据：它比较的是 LayoutParams 的值，
     * 而 title 的 lp 高度一直是 {@code WRAP_CONTENT}（= −2，从没变过），
     * 所以之后每次 lpOf(title, ..., WRAP_CONTENT, 0) 都直接 return ——
     * 撑满的姿态再也回不来。
     *
     * 这里按子类型给不同参数：文字块用 WRAP_CONTENT 让它贴合内容，
     * 容器与封面仍用 MATCH_PARENT（它们本来就该吃满父容器）。
     */
    private static void moveTo(LinearLayout parent, View child) {
        /*
         * m408：**已经在该容器里时也要修正 LayoutParams**。
         *
         * 原来的早退 `if (getParent() == parent) return;` 假定"搬过一次就够了"。
         * 但 title 在 m400 之前是被其它路径以 MATCH_PARENT 加进 rightCol 的，
         * 之后 applyFull 每次都走早退、从不重设 —— 于是 {@code getHeight()}
         * 永远是 rightCol 的高（140px），而文字块只有 52px。
         *
         * 断言读到的「标题高=140 块高=52」就是这一条造成的。
         */
        boolean inParent = child.getParent() == parent;
        if (!inParent) {
            detach(child);
        }
        int h = child instanceof cn.aomcarfiled.widget.MediaTitleView
                ? ViewGroup.LayoutParams.WRAP_CONTENT
                : ViewGroup.LayoutParams.MATCH_PARENT;
        if (inParent && child.getLayoutParams() instanceof LinearLayout.LayoutParams) {
            LinearLayout.LayoutParams lp =
                    (LinearLayout.LayoutParams) child.getLayoutParams();
            if (lp.height == h) return;   // 已经对了就别碰（避免无谓的 requestLayout）
            lp.height = h;
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
            child.setLayoutParams(lp);
            return;
        }
        parent.addView(child, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, h));
    }

    /** 把某块从任意父容器摘下（不为 null 时）。 */
    private static void detach(View v) {
        if (v != null && v.getParent() instanceof ViewGroup) {
            ((ViewGroup) v.getParent()).removeView(v);
        }
    }

    /**
     * 收起中卡右列（title + rightCol）：从各自父容器摘下并 GONE。
     *
     * <p>非中卡形态必须调用它，否则右列会挂在 strip 上被一起 measure，
     * 小卡/歌词模式的底行就多出一截空白（2G 机上是白扔的一次 measure）。
     */
    private void detachRightColumn() {
        detach(title);
        title.setVisibility(View.GONE);
        /*
         * m377：两行模式只属于中卡。离开中卡时复位，免得 title 万一将来
         * 被复用到别的形态时仍按两行画（现在虽然 GONE，但状态残留迟早踩坑）。
         */
        title.setTwoLine(false);
        detach(rightCol);
        rightCol.setVisibility(View.GONE);
        rightCol.removeAllViews();
        /*
         * m326：右列左分隔缝只属于中卡，拆列时一并清掉。
         *
         * 放在这里而不是各 apply* 里：detachRightColumn 是"离开中卡"的统一出口
         * （大卡 / 小卡 / 歌词模式三处都调它），一处清理覆盖三条路径，
         * 不会漏。残留的后果是歌词模式底行复用 strip 时整体被顶偏。
         */
        marginLeftOf(rightCol, 0);
    }

    /**
     * 确保 strip 以 index 位置挂在 col 里。
     *
     * <p>顺序在 LinearLayout 里就是绘制/排布顺序，所以"插到第几个"必须显式控制：
     * 中卡与小卡要它是唯一的孩子，歌词模式要它排在 lyric 之后（沉底）。
     */
    private void ensureInCol(LinearLayout child, int index) {
        if (child.getParent() == col) {
            if (col.indexOfChild(child) == index) return;
            col.removeView(child);
        } else if (child.getParent() instanceof ViewGroup) {
            ((ViewGroup) child.getParent()).removeView(child);
        }
        int at = Math.min(index, col.getChildCount());
        col.addView(child, at, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void setCompacted(boolean on) {
        media.setCompact(on);
        // m323：强制竖排只属于大卡；中卡/小卡靠 compact 走横排画法，必须关掉。
        media.setForceColumn(false);
        // m318：小卡封面靠左只属于 applyMini；其余形态一律关掉，避免残留。
        media.setMiniCoverLeft(false);
        // m320：中卡封面贴顶只属于 applyRow；其余形态关掉，避免残留。
        media.setCoverTopAlign(false);
        // m383：非中卡形态复位封面边长，否则会沿用中卡的行高值
        media.setRowCoverEdgeDp(0);
        // 非歌词形态一律关掉窄带模式（那是形态 3 顶部专属的画法）。
        media.setBandMode(false);
        // 横排时控件组要缩一圈才能和"小封面+两行字"等高，不缩会顶出卡外。
        controls.setCompact(on);
        controls.setCoverPriority(false);
        // m319：中卡/小卡用独立 seek（中卡）或不要进度（小卡），关掉控件行的底部进度条。
        controls.setProgAtBottom(false);
        /*
         * m375：内部进度开关跟着 compact 一起复位。
         *
         * setCompacted 是「非歌词形态」的统一出口（大卡 / 中卡 / 小卡三处都走它），
         * 在这里按同一口径复位，免得歌词模式关掉的内部进度残留到后续形态：
         *   compact=true  （中卡/小卡）→ 进度由外部 seek 或干脆不要，内部关掉
         *   compact=false （大卡）      → 用内部那条，打开
         */
        controls.setShowProg(!on);
    }

    /** 可见性只在真变化时写（setVisibility 同值内部仍会 invalidate 父容器）。 */
    private static void setVisible(View v, boolean visible) {
        int want = visible ? View.VISIBLE : View.GONE;
        if (v.getVisibility() != want) v.setVisibility(want);
    }

    /**
     * 改子 View 的布局参数，**值没变就不碰**。
     *
     * <p>每帧无条件 setLayoutParams 会让 LinearLayout 每次都重新 measure，
     * 2G 机器上这就是拖动时的掉帧来源。四态（宽/高/权重/可见性）里这里管前三项。
     */
    private void lpOf(View v, int width, int height, float weight) {
        /*
         * m315：不再无脑强转 LinearLayout.LayoutParams —— 歌词模式的底行容器
         * lyricSide 是横排的，它愿意接受任何一种 LayoutParams；而 media/seek/controls
         * 在两种结构里（col 竖排 / lyricSide 横排）父容器都是 LinearLayout，
         * 所以取父容器类没有被破坏。只有 lyricSide 自己（父是 col）仍是 LinearLayout。
         *
         * 保留强转但先判类型：万一将来挂到 FrameLayout 之类的非 LinearLayout 父，
         * 这里直接跳过而不是抛 ClassCastException 把整个卡片搞崩。
         */
        if (!(v.getLayoutParams() instanceof LinearLayout.LayoutParams)) return;
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) v.getLayoutParams();
        if (lp.width == width && lp.height == height && lp.weight == weight) return;
        lp.width = width;
        lp.height = height;
        lp.weight = weight;
        v.setLayoutParams(lp);
    }

    /**
     * 改子 View 的左外边距，值没变就不碰（理由同 {@link #lpOf}）。
     *
     * <p>m326：中卡右列靠它和封面之间留出分隔缝。用 margin 而不是给标题
     * 视图内缩 padding，是因为内缩只动文字、三键仍贴在封面右缘，
     * 两块的左基线会不一致；margin 加在整列上，歌名与三键一起让开。
     */
    private static void marginLeftOf(View v, int marginLeft) {
        if (!(v.getLayoutParams() instanceof LinearLayout.LayoutParams)) return;
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) v.getLayoutParams();
        if (lp.leftMargin == marginLeft) return;
        lp.leftMargin = marginLeft;
        v.setLayoutParams(lp);
    }

    // ------------------------------------------------------------ 点按歌词切换

    // ------------------------------------------------------------ WidgetView

    @Override
    public String id() {
        return "media";
    }

    @Override
    public void reload() {
        if (media != null) media.invalidate();
        if (lyric != null) lyric.invalidate();
        if (title != null) title.invalidate();
        // 形态可能在设置页被改（未来加开关）或尺寸变了，回来重算一次。
        removeCallbacks(relayout);
        post(relayout);
        super.reload();
    }
}
