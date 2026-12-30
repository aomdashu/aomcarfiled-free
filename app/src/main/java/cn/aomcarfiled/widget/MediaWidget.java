package cn.aomcarfiled.widget;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.provider.Settings;
import android.widget.Toast;

import cn.aomcarfiled.data.AppRepository;
import cn.aomcarfiled.data.MediaBridge;
import cn.aomcarfiled.data.Prefs;
import cn.aomcarfiled.ui.Ui;

/**
 * 媒体块：封面 + 歌名 + 歌手 + 进度。
 *
 * 三种状态各有各的样子，不做"假装在播放"：
 *   无通知使用权 → 状态行「需要通知使用权」
 *   有权限无播放 → 状态行「未在播放」
 *   在播放     → 封面 + 歌名
 *
 * m77（2026-11-14 用户要求「删除音乐卡片提示词」）：空态第二行引导语整条
 * 退场 —— 未授权时的「点这里去开启 / 点开关联音乐应用」、未播放时的
 * 「点开音乐应用 / 点开关联音乐应用」全部删除。媒体块恒为「封面 + 一行
 * 文字」，封面不再为第二行预留高度。点击封面打开音乐应用的行为保留
 * （见 onClicked），只是不再用文字提示用户去做。
 *
 * 上一首/播放/下一首在 MediaControls（组合卡/mini 卡最底下的控件行），
 * 这里不再画按钮；点击优先打开显式关联应用，未关联才沿用通知授权/系统音乐入口。
 */
public class MediaWidget extends WidgetView {

    private final Paint pTitle;
    private final Paint pArt;
    private final Paint pGlyph;
    /*
     * m327：titleColor / emptyTitleColor 原来是在构造器里从 Ui.TEXT / Ui.TEXT_DIM
     * 取一次并 final 缓存。这两个是可变静态字段，换主题/切昼夜后会变，
     * 缓存值却不变 —— 歌名就停在旧色上。改为 onDraw 里现读（见 l1Color 的赋值）。
     */
    /** 无封面时的占位底色。常驻而非每次 onDraw 新建 —— 2G 机上一帧一个 Paint 是白扔。 */
    private final Paint bgPaint;
    private final RectF artR = new RectF();
    private boolean compact;

    public void setCompact(boolean on) {
        if (compact == on) return;
        compact = on;
        pTitle.setTextSize(Ui.sp(getContext(), on ? 13 : 15));
        invalidate();
    }

    /**
     * m310：歌词模式顶部那条「小封面 + 歌名」窄带。
     *
     * <h4>为什么需要一个独立开关，而不是直接用 setCompact(true)</h4>
     *
     * {@code compact} 的既有语义是「卡片被压矮了，把文字空间让给播放控件」——
     * 所以它在 onDraw 末尾直接 {@code return}，不画歌名。而歌词模式需要
     * **画**歌名（用户得知道这是哪首歌），只是不需要大封面。
     *
     * 两件事拆成两个字段：{@code compact} 管"怎么排"（横排/字号），
     * {@code bandMode} 管"要不要画歌名"。合并成一个布尔会让旧的横排紧凑档
     * 突然冒出歌名、挤掉两键 —— 那是另一处回归。
     */
    private boolean bandMode;

    public void setBandMode(boolean on) {
        if (bandMode == on) return;
        bandMode = on;
        invalidate();
    }

    /**
     * m318：小卡封面靠左（用户「小卡模式封面应该跟随左边」）。
     *
     * 小卡只画封面 + 三键，封面贴住媒体块左缘，视觉重量落在左侧。为什么不用
     * compact && !bandMode 直接判断：中卡也是这个组合，但中卡是右列化布局里
     * 独立的一列，封面必须在自己的列内居中。所以单独开一个布尔，只有小卡
     * 形态（applyMini）打开，其余形态一律关掉，互不干扰。
     */
    private boolean miniCoverLeft;

    /**
     * m400：大卡横排组里「封面在自己这一列内垂直居中」。
     *
     * <p>用户要求「大卡模式封面不再居中，而是以中大大小上移，歌名歌手位于
     * 封面右侧」。改完之后大卡的结构是 {@code [封面 96dp | 歌名/歌手/进度]}，
     * 封面不再是"整卡居中"的主体，而是行内左列 —— 它要在组高里居中，
     * 且**不再为歌名预留高度**（歌名搬到右列去了）。
     *
     * <h4>为什么不能直接复用 row</h4>
     *
     * {@code row} 那个布尔是"竖排挤不下就改横排"的兜底，它会同时把边长压到
     * 72dp 上限、宽度收到 40% 卡宽。大卡要的是**边长 96dp 的横排**，
     * 尺寸语义完全不同。混用一个布尔会让小卡/中卡的既有排版跟着漂移，
     * 这正是 m320/m323 反复踩过的那类回归。
     *
     * <p>所以单独开一个开关，只有 {@code applyFull} 打开，其余形态一律关掉。
     */
    private boolean coverCenterInRow;

    public void setCoverCenterInRow(boolean on) {
        if (coverCenterInRow == on) return;
        coverCenterInRow = on;
        invalidate();
    }

    /**
     * m719：窄高条大封面 —— 封面边长 = min(视图宽, 视图高)，水平垂直居中。
     *
     * 与 coverCenterInRow 的区别：那个是"横排组里封面在自己的左列居中"，上限 96dp；
     * 这个是"整卡宽就是封面宽"，用于三卡布局右列这类窄高条。
     */
    private boolean coverFillWidth;

    public void setCoverFillWidth(boolean on) {
        if (coverFillWidth == on) return;
        coverFillWidth = on;
        invalidate();
    }

    public void setMiniCoverLeft(boolean on) {
        if (miniCoverLeft == on) return;
        miniCoverLeft = on;
        invalidate();
    }

    /**
     * m323：强制竖排（封面在上、歌名在下），只由大卡 applyFull 打开。
     *
     * <h4>为什么需要这个开关</h4>
     *
     * onDraw 里有一条"封面算出来不足 64dp 就改横排"的兜底（见下方 row 的注释），
     * 它的初衷是矮块里保住封面尺寸。但大卡是**结构确定的竖排**：MediaCard 把
     * media / lyric / controls 竖着排，而 media 自己却可能因为这条兜底改画成
     * "左封面右歌名" —— 于是整张卡上半是横排、下半是竖排，用户看到的就是
     * "大卡模式还存在一个左封面右歌名的异常"。
     *
     * 兜底本身不该删（中卡/小卡/歌词模式仍然吃它），所以用一个显式开关隔离：
     * 大卡打开后，row 恒为 false，封面只按竖排口径算。
     */
    private boolean forceColumn;

    public void setForceColumn(boolean on) {
        if (forceColumn == on) return;
        forceColumn = on;
        invalidate();
    }

    /**
     * m320：中卡封面贴顶（用户「歌名与封面上端平齐」）。
     *
     * 只在中卡 applyRow 打开；小卡（只有封面+键）和歌词模式（封面在底行）
     * 仍走原来的垂直居中，互不干扰。
     */
    private boolean coverTopAlign;

    /**
     * m383：中卡封面边长（dp）。0 表示未启用，仍走旧的 64dp 居中逻辑。
     *
     * <p>由 {@code MediaCard.applyRow} 通过 {@link #setRowCoverEdgeDp} 传入，
     * 值来自纯函数 {@code data.MediaRowCover.edgeDp(行高, 卡宽)}。
     *
     * <p>为什么不是"在这里自己算"：封面边长要等于行高才能上下两端都齐，
     * 而"行高"和"卡宽"都属于 MediaCard 的布局语境（它知道 appliedW/appliedH）。
     * 绘制层再复算一遍会出现两边取值不一致 —— m322 那次正是这么错的
     * （MediaWidget 按竖排口径扣掉一行字，MediaCard 却按两列排，于是差 28~38dp）。
     * 让布局层下发唯一真值，绘制层只负责摆。
     */
    private int rowCoverEdgeDp;

    /**
     * m403：读当前下发的封面边长（dp）。
     *
     * <p>给 MediaCard 在 onSizeChanged 里做"值真的变了才下发"的判断用 ——
     * 拖动时每帧都调 setRowCoverEdgeDp 会不停 invalidate，
     * 而 unifiedEdgeDp 按 4dp 量化后多数帧算出的值其实没变。
     */
    public int rowCoverEdgeDp() {
        return rowCoverEdgeDp;
    }

    public void setCoverTopAlign(boolean on) {
        if (coverTopAlign == on) return;
        coverTopAlign = on;
        invalidate();
    }

    /**
     * m383：设置中卡封面边长（dp）。0 = 不启用（回到旧逻辑）。
     *
     * <p>只在值真的变了才 invalidate，避免每次 applyRow 都触发重绘。
     */
    /**
     * m388：桌面卡不画封面（用户「删除音乐封面」）。只删显示：
     * MediaBridge 的获取/缓存链路不动。打开后绘制层跳过封面矩形（位图和
     * 占位 ♫ 都不画），布局层由 MediaCard 回收封面占的宽度/高度。
     * 负一屏音乐卡与 Dock 封面不受影响（它们是独立视图，不走这个开关）。
     */
    private boolean hideCoverArt;
    /**
     * m395：封面绘制透明度（0..1），由 MediaCard 按卡高下发。
     *
     * <p>与 {@link #hideCoverArt} 的分工：hideCoverArt 是**用户偏好**（整块永久隐藏），
     * coverAlpha 是**过渡动画**（随高度在 0..1 之间连续变化）。两者都用 0 表示
     * "不画"，但语义不同，所以不合并 —— 合并会让"用户隐藏"被高度变化重新打开。
     */
    private float coverAlpha = 1f;

    /** m388：桌面卡隐藏封面显示。数据层（下载/缓存）不受影响。 */
    public void setHideCoverArt(boolean on) {
        if (hideCoverArt == on) return;
        hideCoverArt = on;
        invalidate();
    }

    /**
     * m395：设置封面绘制透明度（0..1）。
     *
     * <p>值没变就不 invalidate —— 拖动时每次 apply 都会调，省掉无效重绘。
     */
    public void setCoverAlpha(float a) {
        if (a < 0f) a = 0f;
        if (a > 1f) a = 1f;
        if (Math.abs(coverAlpha - a) < 0.01f) return;
        coverAlpha = a;
        invalidate();
    }

    public void setRowCoverEdgeDp(int dp) {
        if (rowCoverEdgeDp == dp) return;
        rowCoverEdgeDp = dp;
        invalidate();
    }

    /**
     * 当前封面顶边（**窗口坐标**，px）。2026-11-04 拍板：时间卡的表盘顶边要和
     * 音乐封面顶边平齐。
     *
     * 原来这里存的是"相对本视图"的坐标，被另一张卡直接当自己的坐标用了 ——
     * 两张卡是上下叠着排的，坐标系原点差了一个卡片高度，于是时间卡的盘比封面
     * 低了一截（还被 52dp 上限截住）。窗口坐标是两张卡唯一共享的原点，
     * 谁读它都只需要再减一次自己的 getLocationOnScreen。
     *
     * 静态 + volatile 只因跨卡读取；一个 int，无常驻开销。
     */
    public static volatile int coverTopPx = -1;

    /**
     * 当前封面**左缘**（窗口坐标，px），m315 新增。
     *
     * <h4>为什么需要它</h4>
     *
     * 用户要求中卡的进度条「从封面左下开始」。而中卡的封面**不是贴左缘**的：
     * 从 2026-11-11 起，{@code MediaWidget} 把「封面 + 歌名」作为一组水平居中
     * （当时用户明确要求，否则右边会留一大块空豁）。也就是说封面的左缘比本视图
     * 左缘更靠里，一个随卡宽变化的量。
     *
     * {@code MediaSeekBar} 只能从视图左缘起画，所以必须由这里发布真实封面左缘，
     * 它再减掉自己的 getLocationOnScreen 换算成本地坐标。
     *
     * <h4>为什么和 coverTopPx 一样用窗口坐标</h4>
     *
     * 同一个理由：两张卡/两个 View 唯一共享的原点是窗口。用"相对父容器"的坐标
     * 会在卡片换列、跨页、被缩放时错位 —— 本工程 2026-11-18 在应用入口圆钮上
     * 已经踩过一次（见 AGENTS.md 的 placeDot 记录）。
     *
     * 与 coverTopPx 一样是静态 volatile：一个 int，无常驻开销，只为跨 View 读取。
     */
    public static volatile int coverLeftPx = -1;

    /** getLocationOnScreen 的出参，复用（onDraw 里不分配）。 */
    private final int[] loc = new int[2];

    private final MediaBridge.Listener listener = new MediaBridge.Listener() {
        @Override
        public void onMediaChanged(MediaBridge.State s) {
            invalidate();
        }
    };

    public MediaWidget(Context c) {
        super(c);
        pTitle = Ui.paint(c, 15, Ui.TEXT, 2);
        /*
         * m327：这里不再缓存 titleColor / emptyTitleColor。
         *
         * 二者原本是 pTitle.getColor() / 一支 TEXT_DIM Paint 的颜色快照 ——
         * 而底层的 Ui.TEXT / Ui.TEXT_DIM 是可变静态，换主题后不变的是快照。
         * 现在改成 onDraw 里直接用 Ui.TEXT / Ui.TEXT_DIM（用户主色映射已在
         * Ui.paint 层做过一次，直接取值等价，见 l1Color 的赋值处）。
         */
        pArt = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        pGlyph = Ui.paint(c, 22, Ui.TEXT_FAINT, 1);
        pGlyph.setTextAlign(Paint.Align.CENTER);
        bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        // 整卡不再触发跳转（2026-11-11 用户要求）：只有点击封面区域才打开
        // 关联音乐应用——触摸判定见 onTouchEvent（artR 为封面实际矩形）。
        setClickable(true);
        touchSlop = android.view.ViewConfiguration.get(c).getScaledTouchSlop();
    }

    private float touchDownX, touchDownY;
    private boolean touchMoved;
    private int touchSlop;

    @Override
    public boolean onTouchEvent(android.view.MotionEvent e) {
        switch (e.getActionMasked()) {
            case android.view.MotionEvent.ACTION_DOWN:
                touchDownX = e.getX(); touchDownY = e.getY(); touchMoved = false;
                return true;
            case android.view.MotionEvent.ACTION_MOVE:
                if (Math.abs(e.getX() - touchDownX) > touchSlop
                        || Math.abs(e.getY() - touchDownY) > touchSlop) touchMoved = true;
                return true;
            case android.view.MotionEvent.ACTION_UP:
                if (!touchMoved && artR.contains(e.getX(), e.getY())) onClicked();
                return true;
            case android.view.MotionEvent.ACTION_CANCEL:
                touchMoved = false;
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }

    @Override
    public String id() {
        return "media";
    }

    @Override
    public int spanX() {
        return 2;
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

    @Override
    public void onTick(long nowElapsed) {
        MediaBridge.poll(getContext());
    }

    /**
     * 点卡片（封面区）：没授权又没设关联时先去开权限，否则开哪个播放器都读不到会话；
     * 其余情况一律交给 {@link #launchMusic(Context)} 决定打开谁。
     */
    private void onClicked() {
        Context c = getContext();
        MediaBridge.State st = MediaBridge.state();
        if (!st.permitted && Prefs.musicPackage(c).length() == 0) {
            try {
                Intent i = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                c.startActivity(i);
            } catch (Throwable ignore) {
            }
            return;
        }
        launchMusic(c);
    }

    /**
     * m120：卡片处于「未在播放」时，点播放键到底该发生什么。
     *
     * 以前只有一条路 —— 关联包；没设关联就什么都不做（原来那条
     * `com.android.music` 兜底在车机上通常没有这个包），用户看到的就是
     * 「点了没反应、图标也不变」。现在按 关联 → 上次播放来源 → 已知车机音乐
     * 三级兜底；一个都没有时给一句 Toast，因为「静默无反馈」本身就是最差的结果。
     *
     * @return 是否已经打开某个应用（Toast 分支返回 false）
     */
    public static boolean launchMusic(Context context) {
        if (Prefs.musicPackage(context).length() > 0) return launchAssociatedMusic(context);
        String last = Prefs.lastMusicPackage(context);
        boolean lastOk = last.length() > 0 && launchable(context, last);
        boolean[] known = new boolean[cn.aomcarfiled.data.MusicLaunchPolicy.KNOWN.length];
        for (int i = 0; i < known.length; i++) {
            known[i] = launchable(context, cn.aomcarfiled.data.MusicLaunchPolicy.KNOWN[i]);
        }
        int at = cn.aomcarfiled.data.MusicLaunchPolicy.choose(lastOk, known);
        if (at == cn.aomcarfiled.data.MusicLaunchPolicy.LAST) {
            if (launchApp(context, last)) {
                MediaBridge.requestPlayWhenReady();
                return true;
            }
        } else {
            String pkg = cn.aomcarfiled.data.MusicLaunchPolicy.packageAt(at);
            if (pkg.length() > 0 && launchApp(context, pkg)) {
                MediaBridge.requestPlayWhenReady();
                return true;
            }
        }
        Toast.makeText(context, "没找到可用的音乐应用，请到组件设置里关联一个",
                Toast.LENGTH_SHORT).show();
        return false;
    }

    /**
     * m126：一次播放控制下发的统一入口。桌面音乐卡（MediaControls）与负一屏
     * 音乐组件（GardenMusicCard / GardenView 歌词轻点）都走这里，两处行为同步 ——
     * 不再各自复制一份兜底逻辑而慢慢漂移。
     *
     * ① transport 下发成功就结束；
     * ② 有会话却下发失败 → 拉来源应用到前台；
     * ③ 真没会话 → {@link #launchMusic(Context)} 的关联/上次来源/白名单三级兜底，
     *    其中登记了 6s 待办窗口，应用起来后自动补一条 play。
     *
     * <h4>m426：桌面卡不再拉应用</h4>
     *
     * 用户「音乐播放按钮不再跳转 app」。上面 ②③ 两条兜底都会把用户弹出桌面
     * 掉进音乐应用里，在车机上尤其突兀 —— 点一下播放，整个桌面没了。
     *
     * 现在桌面卡走 {@link cn.aomcarfiled.data.MediaTransportPolicy#fallbackStay}：
     * 只有「下发成功」与「提示一句」两种结果，**任何情况下都不 startActivity**。
     *
     * <p>负一屏的「关联音乐应用」入口仍走原来那条会拉应用的链 ——
     * 那是用户主动点开应用的语义，与本需求不冲突，见
     * {@link #launchAssociatedMusic(Context)}。
     *
     * @return 是否真的下发了控制指令
     */
    public static boolean transportOrLaunch(Context context, int action) {
        boolean sent = MediaBridge.transport(context, action);
        MediaBridge.State st = MediaBridge.state();
        int what = cn.aomcarfiled.data.MediaTransportPolicy.fallbackStay(
                sent, st.available, st.pkg);
        if (what == cn.aomcarfiled.data.MediaTransportPolicy.HANDLED) return true;
        // m645：没有会话时点播放 = 「开始放」，把音乐应用拉起来，而不是静默或只弹提示
        if (what == cn.aomcarfiled.data.MediaTransportPolicy.LAUNCH_MUSIC) {
            return launchMusic(context);
        }
        /*
         * 没下发成功：停在桌面，只说明一句。
         *
         * 不写「请先打开音乐应用」这类指示 —— 车机场景用户可能正在开车，
         * 一句简短的状态说明比操作指引更合适。
         */
        Toast.makeText(context, "暂无可控制的播放器", Toast.LENGTH_SHORT).show();
        return false;
    }

    /** 有启动入口才算可用：装了但被停用的应用 getLaunchIntentForPackage 返回 null。 */
    private static boolean launchable(Context c, String pkg) {
        try {
            return c.getPackageManager().getLaunchIntentForPackage(pkg) != null;
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean launchApp(Context c, String pkg) {
        try {
            Intent intent = c.getPackageManager().getLaunchIntentForPackage(pkg);
            if (intent == null) return false;
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            c.startActivity(intent);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 返回是否已经处理关联选择；选中的应用失效也不能继续打开其它播放器。 */
    public static boolean launchAssociatedMusic(Context context) {
        String pkg = Prefs.musicPackage(context);
        if (pkg.length() == 0) return false;
        try {
            // 每次重新解析启动入口，不能复用抽屉缓存里已经卸载或停用的旧组件。
            Intent intent = context.getPackageManager().getLaunchIntentForPackage(pkg);
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                context.startActivity(intent);
                return true;
            }
        } catch (Exception ignored) {
            // 卸载、停用或系统拒绝启动都收敛到同一处提示，保留选择供用户确认。
        }
        Toast.makeText(context, "关联的音乐应用不可用，请到组件设置重新关联", Toast.LENGTH_SHORT).show();
        return true;
    }

    @Override
    protected void onDraw(Canvas cv) {
        if (w <= 0 || h <= 0) return;

        MediaBridge.State st = MediaBridge.state();
        Context c = getContext();

        boolean has = st.permitted && st.available && st.title.length() > 0;

        /*
         * 让位顺序（2026-11-04 用户拍板）：**封面 > 歌名 > 歌词**。
         *
         * 以前是"先扣掉歌名两行、剩下的才算封面"——235dp 的媒体块里封面只剩
         * 36dp，一张认不出是哪首歌的缩略图。现在封面先定尺寸，歌名拿剩下的；
         * 封面够大（≥64dp）走竖排，不够改**横排**（封面在左、歌名在右）：
         * 横排用同一份高度同时放下两者，是矮块里唯一能保住封面尺寸的排法。
         * 歌词那一段的让位在 MediaCard 里（<200dp 整块退场）。
         */
        float padV = Ui.dpf(c, compact ? 2 : 4);
        float availW = w - Ui.dpf(c, 24);
        float availH = h - padV * 2f;

        String line1;
        int l1Color;
        if (!st.permitted) {
            // m77：权限状态是真实状态，保留；「点这里去开启」引导语删除。
            line1 = "需要通知使用权";
            l1Color = Ui.ACCENT;
        } else if (!has) {
            // m77：保留「未在播放」状态行，「点开音乐应用」引导语删除。
            line1 = "未在播放";
            // m327：现取（原 emptyTitleColor 是构造期快照，换主题不跟随）。
            l1Color = Ui.TEXT_DIM;
        } else {
            line1 = st.title;
            // m327：现取（原 titleColor 是构造期快照，换主题不跟随）。
            l1Color = Ui.TEXT;
        }
        pTitle.setColor(l1Color);

        float titleH = pTitle.descent() - pTitle.ascent();
        // m77：空态引导语整条退场，媒体块恒为「封面 + 一行文字」；
        // 封面尺寸不再为第二行预留高度。

        // ---- 封面先定：竖排时给文字留一至两行，剩下的归封面（上限 96dp，
        // 2026-11-11 用户要求限制最大尺寸；原 120dp 在高卡上过大）----
        /*
         * m408（用户「大卡封面不再变大」）：coverCenterInRow（大卡横排组）下
         * 封面边长由布局层唯一决定，绘制层**不再扣标题行**。
         *
         * <h4>为什么必须区分</h4>
         *
         * 这一行原本是「竖排时给文字留一至两行，剩下归封面」的算法 —— 那时
         * 歌名画在封面**下方**，同一块视图里既要封面又要字，所以得先扣 titleH。
         *
         * 但 m400 起大卡改成「封面在左、歌名在右列」，封面视图就是一个正方形，
         * 里面**只有封面**。此时再扣一行 titleH 就会把 64dp 削成 56dp：
         *
         * <pre>
         *   media 视图 = 112px(64dp) 正方形
         *   availH - titleH - 10dp ≈ 98px(56dp)  ← 实测到的 98 就是这么来的
         * </pre>
         *
         * 布局层下发 64dp、绘制层画出 56dp，两层各说各话 —— 这正是用户
         * 看到的「封面比预期小一圈」。
         */
        float s;
        if (coverCenterInRow) {
            /*
             * 大卡：边长 = 布局层下发的 rowCoverEdgeDp；没下发才回落到视图高度。
             *
             * <h4>为什么这里不能再用 availW / availH</h4>
             *
             * 那两个值是给"同一块视图里既画封面又画歌名"的竖排/横排算法用的：
             *
             * <pre>
             *   padV    = 4dp（上下呼吸）
             *   availW  = w − 24dp（左右各 12dp 呼吸）
             *   availH  = h − 8dp
             * </pre>
             *
             * 但大卡的 media 视图本身就是一个**正方形**（布局层按 coverEdge
             * 下发宽=高），里面只有封面，两侧的 12dp 呼吸没有意义 ——
             * 112px 的视图算 min(112−42, 112−14) = 98px，封面白白小了 14px。
             * 这正是实测「下发 64dp、画出 56dp」的第二个扣减点。
             *
             * 下发了值就直接用；只有缺席（0）时才回落到视图较短边。
             */
            int edgeDp408 = rowCoverEdgeDp;
            s = edgeDp408 > 0
                    ? Ui.dpf(c, edgeDp408)
                    : Math.min(w, h);
        } else {
            s = Math.min(Ui.dpf(c, 96),
                    Math.min(availW, availH - titleH - Ui.dpf(c, 10)));
        }
        /*
         * 竖排挤到封面不足 64dp 就换横排：竖排放不下"大封面 + 一行字"，
         * 硬挤的结果是封面先被压死 —— 而封面是这三样里最不该让的。
         *
         * m323：forceColumn（大卡）下禁止这条兜底。大卡是结构竖排，绘制层
         * 擅自改横排会让"封面在上、歌名在下"的版面突然变成"左封面右歌名"，
         * 与卡片的 LinearLayout 竖排结构打架 —— 用户报的正是这个异常。
         */
        boolean row = coverCenterInRow || (!forceColumn && (compact || s < Ui.dpf(c, 64)));
        if (row && !coverCenterInRow) {
            // 横排：高度吃满（上限 72dp），宽度不超过四成，把右边留给歌名
            s = Math.min(Ui.dpf(c, compact ? 64 : 72),
                    Math.min(availH, compact ? w - Ui.dpf(c, 4) : w * 0.40f));
        }
        /*
         * m400：大卡横排组的封面尺寸由布局层下发（media.setRowCoverEdgeDp），
         * 这里不重算 —— 上面那条 "row" 分支会把边长压到 72dp，
         * 那是给小卡兜底用的，套到大卡上会让 96dp 缩水成 72dp。
         * 实际夹取在下面 rowCoverEdgeDp 分支里按视图真实高度做。
         */
        /*
         * m325（用户「大卡的封面再变大后不再缩小重新变大」）：
         * 原来这里是一行 `s = compact ? max(0,s) : max(s, 18dp)` —— 非 compact
         * 分支把封面**下限托到 18dp**。后果是：卡被拖矮时
         * `availH - titleH - 10dp` 可能算出负数或很小，但 s 被 18dp 托住不再
         * 缩小；再拖高时又被上面的 min(96dp) 顶住不再变大。用户看到的就是
         * 「封面先变大、之后就卡住不动，拖小也不回来」。
         *
         * 现在非 compact 也按真实可用空间走，只保 0 下限。封面变小是拖矮时
         * 的正确表现（让位顺序是 封面 > 歌名 > 歌词，但拖到极小档时封面
         * 本来就该跟着缩，否则会画出界）。
         */
        s = Math.max(0f, s);
        /*
         * m393：竖排（大卡）封面边长走唯一真源 MediaCoverEdge，与中卡同一条曲线。
         *
         * 为什么在这里再夹一次：media 视图拿到的是固定高（MediaCard 按
         * edgeDp(卡高) 下发），但绘制层原本还要再扣一行歌名（availH-titleH-10），
         * 于是同样卡高下中卡画 123dp、大卡只画 54dp —— 跨档必弹。
         * 统一取 edgeDp(视图高) 后，两档在同一高度算出同一个数。
         */
        if (forceColumn) {
            /*
             * m393：竖排封面边长 = MediaCoverEdge.edgeDp(媒体块高)，与中卡同一条
             * 曲线。注意这里要**加回**上面扣掉的歌名预留 —— 中卡封面不扣歌名
             * （歌名在右列，不占封面高度），大卡却要先扣再画。
             *
             * 所以口径是：s = min(自算值, edgeDp(视图高))，其中视图高已经由
             * MediaCard 按「封面 + 歌名预留」下发，故此处 edgeDp 用的是
             * 「视图高 − 歌名预留」对应的卡高，两者同源才能跨档连续。
             *
             * 更准确的做法：直接信任 MediaCard 下发的 rowCoverEdgeDp —— 它
             * 已经按卡高算好；只有它缺席（0）时才回退自算。原来这里不管
             * 下发的值、又拿视图高当卡高，于是 160/220/300dp 三档都算成 96dp
             * 上限（视图高被裁到接近 96+歌名），封面不随高度变化。
             */
            int edgeDp393 = rowCoverEdgeDp > 0
                    ? rowCoverEdgeDp
                    : cn.aomcarfiled.data.MediaCoverEdge.edgeDp(Ui.dpOf(c, h));
            if (edgeDp393 > 0) s = Math.min(s, Ui.dpf(c, edgeDp393));
            /*
             * m394：同样夹到视图高度内。大卡 media 高度 = min(封面+歌名预留,
             * 卡高−控件行)，窄档时可能比封面还矮（132dp 卡里 media 只有 90dp
             * 却要画 124dp 封面），不夹就会被底部裁掉。
             */
            float availCol = h;
            if (availCol > 0f) s = Math.min(s, availCol);
        }
        /*
         * m322（用户「中卡片封面下端和三键控件要适应平齐」）：
         * 中卡（coverTopAlign）里封面撑满整行高度，取 min(行高, 列宽, 120dp)，
         * 再靠贴顶绘制（coverY=0），底边 = s = 行高 → 与右侧三键控件底边齐平。
         *
         * 为什么不再受 64dp 限制：中卡右列高度由"标题 26dp + 三键"撑出来，
         * 封面被 64dp 卡住时下方会空一截，底边与三键差着几十 dp。
         * 上限 120dp 防止白条拖宽后封面无限长大（用户「有上限」）。
         */
        if (coverTopAlign) {
            // 用整个视图高 h（不是 availH）：中卡要的是底边贴行底、与三键底边齐平，
            // 留 2dp 内边距会让封面比三键短一截。
            //
            // m351（用户「中卡封面大小采用大卡封面的起始大小」）：上限从 120dp
            // 收到 96dp —— 与大卡封面的上限取同一个数。旧口径中卡能到 120dp，
            // 比大卡的 96dp 还大，跨档时封面会突然缩小，正是用户报的跳变。
            s = Math.min(h, Math.min(w, Ui.dpf(c, 96)));
            s = Math.max(0f, s);
        }
        /*
         * m391：中卡边长不再"=行高"，改为 Dock 口径 min(上限, 行高−8dp)。
         * m383 的"两端齐"方案被用户 2026-12-04「封面逻辑垃圾」推翻——
         * 边长=行高时封面是巨大方块占满左列，非方形图 contain 后两侧
         * 大片垫底色，观感差。新口径与 DockView 的 MusicStripPolicy.artSide
         * 同构：min(ART_DP 上限, 区高−8dp)，封面留出呼吸感。
         * rowCoverEdgeDp 下发链保留（MediaCard 仍算并发），只是公式改了。
         */
        /*
         * m388 引入、m389 保留：setHideCoverArt(true) 时 s 归零、artR 缩到
         * 原点空矩形，文字限宽吃满整行。默认 false（封面恢复显示），
         * 走 rowCoverEdgeDp / 自算 s 的正常路径。
         */
        if (hideCoverArt) {
            s = 0f;
        } else if (rowCoverEdgeDp > 0) {
            s = Ui.dpf(c, rowCoverEdgeDp);
            /*
             * m394（用户「中卡封面被裁剪」）：边长必须再按**本视图实际高度**夹一次。
             *
             * rowCoverEdgeDp 是布局层按卡高算的（中卡 130dp → 122dp=214px），
             * 但本视图只是卡里的一段：中卡 media 填 strip（= 卡高 − seek 14dp），
             * 实测高 207px。214px 的正方形画进 207px 高的视图，底部直接被
             * 父容器 clipChildren 切掉 7px —— 用户看到封面下沿被削。
             *
             * 绘制层是唯一知道自己多高的地方，这个夹取放在这里最可靠：
             * 无论布局层下发的值多大，都不会画出本视图之外。
             * 方差 h 也参与（横排时会扣 padV），取两者较小值。
             */
            /*
             * m408：大卡横排组（coverCenterInRow）**不再扣 padV**。
             *
             * 这段夹取原本是给"同一视图里既画封面又画字"的结构兜底：字要占
             * 高度，所以封面得让出上下呼吸（h − padV×2）。可大卡的 media
             * 视图本身就是一个正方形（布局层按 coverEdge 下发宽=高），里里
             * 外外只有封面，那 8dp 呼吸扣下去等于直接把封面削小：
             *
             * <pre>
             *   112px 视图 → min(112, 112−14) = 98px
             *   → 下发 64dp、画出 56dp（实测 artR.width() 一直是 98）
             * </pre>
             *
             * 这就是"封面比预期小一圈"的第三层扣减点（前三层分别在这行之前
             * 的 titleH 预留、availW/availH 回落、以及本行的 padV）。
             *
             * 只保"不画出视图之外"这一条硬约束：min(s, w, h)。
             */
            float availForArt = coverCenterInRow ? h
                    : (h - padV * 2f > 0 ? h - padV * 2f : h);
            if (availForArt > 0f) s = Math.min(s, availForArt);
            // 卡宽可能比边长窄（极端窄条），横向也夹一下，避免画出界
            s = Math.max(0f, Math.min(s, w));
        }

        // 省略号口径与"组居中"一致：横排文字限宽 = 卡宽 - 封面 - 缝 - 两侧呼吸。
        // m389：开关打开（隐藏封面）时缝与封面都不减，歌名吃满整行。
        float gap = Ui.dpf(c, compact ? 8 : 13);
        float maxTextW = hideCoverArt
                ? Math.max(Ui.dpf(c, 24), w - Ui.dpf(c, compact ? 8 : 16))
                : (row
                        ? Math.max(Ui.dpf(c, 24), w - s - gap - Ui.dpf(c, compact ? 8 : 16))
                        : w - Ui.dpf(c, 12));
        String t1 = Ui.ellipsize(pTitle, line1, maxTextW);

        float coverX;
        float coverY;
        float t1Base;
        float rowTextX = 0f;
        if (row) {
            float textH = titleH;
            float textTop = (h - textH) / 2f;
            /*
             * 组居中（2026-11-11 用户要求"有进度条时保持封面居中"）：封面 + 文字
             * 作为一组水平居中，不再贴左缘留右大空豁；文字宽取实际内容量
             * （省略号已按同一口径截好），组宽 = 封面 + 缝 + 文字宽。
             */
            float t1W = Math.min(pTitle.measureText(t1), Math.max(0f, maxTextW));
            float textW = Math.max(Ui.dpf(c, 24), t1W);
            float groupLeft = Math.max(0f, (w - (s + gap + textW)) / 2f);
            coverX = groupLeft;
            // m320：中卡封面贴顶，与右列 MediaTitleView 的歌名顶端同源对齐。
            // 用独立开关而非直接改这里，避免误伤小卡/歌词模式的 row 分支。
            /*
             * m391：中卡封面改为**行内垂直居中**，对齐 DockView 音乐区画法
             * （那边 artT = plate.centerY() - artSide/2f，始终居中）。
             *
             * m383 的贴顶（coverY=0）成立前提是「边长 = 行高」，那时贴顶与
             * 居中同位置。m391 边长收到 行高−8dp 后，贴顶会让顶部空 0、底部
             * 空 8dp，视觉偏上；居中则上下各 4dp，与 Dock 一致。
             */
            coverY = (h - s) / 2f;
            rowTextX = groupLeft + s + gap;
            t1Base = textTop - pTitle.ascent();
        } else {
            float textH = titleH;
            float blockH = s + Ui.dpf(c, 7) + textH;
            // 有余量时整组下沉一半：视觉重心在卡心，而不是顶着一排字
            coverY = padV + Math.max(0f, (h - padV * 2f - blockH) / 2f);
            coverX = (w - s) / 2f;
            t1Base = coverY + s + Ui.dpf(c, 7) - pTitle.ascent();
        }
        /*
         * m310：紧凑档把封面**居中**（旧口径：小卡只留一张居中的缩略图，没有文字
         * 要陪衬）。但窄带 / 横排形态要画「封面 + 歌名」，此时封面必须在左、
         * 歌名在右 —— 强行居中会把歌名压在封面底下（实测就是文字盖在封面上）。
         *
         * bandMode 正是"这一档要画歌名"的标记，所以它跳过居中。
         */
        if (miniCoverLeft) {
            // m318：小卡封面贴左缘，歌名（若放行）紧跟在封面右侧，不跟封面一起居中。
            coverX = 0f;
            if (row) rowTextX = coverX + s + gap;
        } else if (compact && !bandMode) {
            coverX = (w - s) / 2f;
        }
        /*
         * m400：大卡横排组 —— 封面在自己的列内**上下居中**，横向贴左缘。
         *
         * 不能沿用上面竖排分支算出的 coverY（那是 padV + 整卡垂直居中，
         * 会把封面推到媒体块偏下），也不能用 row 分支的 (h-s)/2（那个 h 里
         * 还含歌名预留）。这里直接按本视图实际高度居中，且不扣歌名 ——
         * 歌名已经搬到右列，封面列里只有封面。
         */
        if (coverCenterInRow) {
            coverX = 0f;
            /*
             * m407（用户「音乐封面一行应该紧卡片顶端」）：大卡封面改为贴顶。
             *
             * 原来是 (h - s) / 2 在本视图内垂直居中。m406 把封面上限收到 64dp 后，
             * 大卡的 media 视图仍有 112px 高（128dp），而封面只有 111px ——
             * 居中和贴顶只差 0.5px，看起来还行；但 media 视图高度其实由布局层
             * 按 coverEdge 下发（正方形），实测却是 [879,457][991,569] 相对
             * strip 顶 y=440 有 17px 空隙：那是 strip 里 media 的
             * LayoutParams 高度（112px）比绘制边长（111px）多 1px，加上
             * 视图自身的整数取整，居中把它放大成了 17px 的可见缝隙。
             *
             * 用户要"紧卡片顶端"，所以不再居中，直接贴 0。这样无论 media
             * 视图比封面大多少，封面永远顶在视图上沿 = 卡片上沿。
             */
            coverY = 0f;
        }
        /*
         * m719（用户「三卡模式下音乐卡片是居中大封面」）：窄高条布局专用 ——
         * 封面边长取 min(视图宽, 视图高) 后**水平/垂直都居中**，即"撑满卡宽的大封面"。
         *
         * 为什么不复用上面的 rowCoverEdgeDp / coverTopAlign / coverCenterInRow：
         * 那三条分别服务中卡(边长=行高上限96dp)、大卡横排(96dp 上限)、贴顶对齐，
         * 上限都远小于窄条卡宽（三卡右列 220dp）。窄条要的正方形边长本身就等于卡宽，
         * 任何"上限"都会把它压回小封面。所以单独一个开关，放在所有夹取之后生效，
         * 不干扰既有三档。
         */
        if (coverFillWidth) {
            // m749：居中封面封顶 136dp，避免宽卡放大低清封面变模糊并挤压歌词区。
            s = Math.min(Math.min(w, h), Ui.dp(c, 136));
            coverX = (w - s) / 2f;
            coverY = (h - s) / 2f;
        }
        artR.set(coverX, coverY, coverX + s, coverY + s);
        /*
         * 时间卡拿这个值去和自己的表盘顶边对齐（见 TimeCard#alignToCover）。
         * 发布窗口坐标：两张卡在同一个窗口里，减掉各自的 getLocationOnScreen
         * 就是"从我卡上沿往下多少"，跟谁在第几列、上下叠了几张都无关。
         */
        getLocationOnScreen(loc);
        coverTopPx = loc[1] + (int) artR.top;
        // m315：封面左缘同样发布窗口坐标，供 MediaSeekBar 把进度条起点对齐到它
        coverLeftPx = loc[0] + (int) artR.left;

        /*
         * m388/m389：setHideCoverArt(true) 时封面（位图和 ♫ 占位）都不画。
         * artR 矩形仍然计算并保留——它还服务触摸判定（点封面开音乐应用），
         * 只是绘制为空。s 也照常参与文字限宽计算，保证删封面后布局的其余
         * 部分行为可预期；宽度回收由 MediaCard 布局层做，这里只管画。
         */
        /*
         * m395：过渡段封面显隐。alpha 为 0 时整块不画 —— 必须**先判 alpha 再进
         * 绘制分支**，不能靠 Paint 的 alpha 混过去：占位路径用的是 bgPaint 与
         * pGlyph 两个对象，逐个设 alpha 要成对复原，漏一个就在下一帧泄漏。
         * 用 saveLayer 包裹可以一次生效且自动复原，代价是每个跨档帧一次离屏，
         * 过渡段只在 132~200dp 拖动时出现，静态时 alpha 恒为 0 或 1 走原路径。
         */
        boolean fadeActive = coverAlpha > 0.001f && coverAlpha < 0.999f;
        if (!hideCoverArt && coverAlpha > 0.001f) {
            int saveLayer = -1;
            if (fadeActive) {
                int sc = cv.saveLayer(
                        artR.left, artR.top, artR.right, artR.bottom, pArt,
                        Canvas.ALL_SAVE_FLAG);
                // saveLayer 用的是 pArt，它的 alpha 不能预乘进去（由层 alpha 统一管）
                pArt.setAlpha(Math.round(255 * coverAlpha));
                saveLayer = sc;
            }
            Bitmap art = st.art;
            // 圆角跟封面边长走：18dp 的小封面上 12dp 圆角会把图切没
            float r = Math.min(Ui.dpf(c, 12), s * 0.22f);
            if (art != null && has) {
                /*
                 * m391（用户「使用负一屏 dock 栏的音乐封面逻辑」→ 选方案 2）：
                 * 留白垫 Ui.CARD_HI 实心底，对齐 DockView 底栏音乐区的封面
                 * 画法（那边 m159 起就垫 CARD_HI）。透明留白在深色壁纸上
                 * 显得"图缩了一圈还露底"，垫实底后封面位永远是一个完整的
                 * 圆角色块，非方形封面（CD 4:3 内嵌图）不再难看。
                 */
                Ui.drawBitmapRoundFit(cv, art, artR, r, pArt, Ui.CARD_HI);
            } else {
                if (coverFillWidth) {
                    // m725：三卡窄条大封面无歌曲时淡化占位底色并补细描边，避免浅壁纸上灰块突兀。
                    bgPaint.setStyle(Paint.Style.FILL);
                    bgPaint.setColor(Ui.alpha(Ui.TEXT, 0.08f));
                    cv.drawRoundRect(artR, r, r, bgPaint);
                    bgPaint.setStyle(Paint.Style.STROKE);
                    bgPaint.setStrokeWidth(Ui.dpf(c, 1f));
                    bgPaint.setColor(Ui.alpha(Ui.TEXT, 0.14f));
                    cv.drawRoundRect(artR, r, r, bgPaint);
                    bgPaint.setStyle(Paint.Style.FILL);
                } else {
                    bgPaint.setColor(Ui.CARD_HI);
                    cv.drawRoundRect(artR, r, r, bgPaint);
                }
                cv.drawText("♫", artR.centerX(),
                        artR.centerY() - (pGlyph.descent() + pGlyph.ascent()) / 2f, pGlyph);
            }
            if (saveLayer >= 0) {
                cv.restoreToCount(saveLayer);
                pArt.setAlpha(255);   // 复原，避免泄漏到下一次绘制
            }
        }

        /*
         * 小卡把文字空间交还完整播放控件；恢复普通档时无需重建媒体块。
         *
         * m310：但**歌词模式**的窄带需要「小封面 + 歌名」（设计稿形态 3 顶部那条），
         * 那种场景下封面已经在左、歌名紧挨着排，正是 row 分支的画法 ——
         * 所以用 bandMode 单独放行，而不是把 compact 的整体早退删掉
         * （那会让旧的横排紧凑档突然冒出歌名，挤掉两键）。
         */
        if (compact && !bandMode) return;
        /*
         * m719：窄条大封面模式下，本视图只负责封面 —— 歌名/歌手交给下面的
         * MediaTitleView（居中两行）。不早退的话封面里会再画一遍歌名，
         * 屏幕上出现两个"未在播放"（一个在封面里、一个在 title 行）。
         */
        if (coverFillWidth) return;
        if (row) {
            cv.drawText(t1, rowTextX, t1Base, pTitle);
        } else {
            // 居中 = (w - 文本宽) / 2
            cv.drawText(t1, (w - pTitle.measureText(t1)) / 2f, t1Base, pTitle);
        }
    }
}
