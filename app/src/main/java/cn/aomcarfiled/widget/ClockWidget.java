package cn.aomcarfiled.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.os.SystemClock;

import java.util.Calendar;

import cn.aomcarfiled.data.TimeCardSizing;
import cn.aomcarfiled.ui.Ui;

/**
 * 时钟卡（2x1）。
 *
 * 时间是这个桌面上唯一"每秒都在变"的东西，所以它占最上面一整行。
 *
 * 2026-11-03 底部那条"今日进度"（进度条 + 百分比 + 问候语）整块撤掉：
 * 时间卡上最有价值的信息就是时间本身，一天的百分比在车机上既不影响决策，
 * 又占了卡片最后一行。撤掉之后卡片只剩"时间 + 星期日期"，整块垂直居中 ——
 * 原来时间贴顶是为了给底部让位，现在没有底部了，贴顶会显得上半满、下半空。
 *
 * 2026-11-12 用户要求「删除翻页时间效果改成数字大时间」：翻页卡主样式整删
 * （FlipClockGeometry/FlipClockPalette 两个纯计算类与工具套件一并退场），
 * 时间样式只剩两档——数字大时间（盘档几何上的大数字，字号按盒高撑，
 * 原翻页卡的默认位；2026-11-12 字型换成系统 Medium 实用档）与表盘
 * （刻度 + 指针）。偏好键沿用 clock_flip_style，
 * true=数字大时间 / false=表盘，选过表盘的用户不受影响。
 */
public class ClockWidget extends WidgetView {

    private static final String[] WEEK = {"周日", "周一", "周二", "周三", "周四", "周五", "周六"};

    private final Paint pTime;
    private final Paint pWeek;
    private final Paint pDate;
    /** 大样式表盘（用户参考图拍板，圆角矩形）：沿周长刻度构成图案 + 12/9/3 淡数字。 */
    private final Paint pTickMajor;
    private final Paint pTickMinor;
    private final Paint pTickNum;
    /** 大样式模拟指针：大数字上叠时针/分针 + 中心轴点（参考图最有辨识度的元素）。 */
    private final Paint pHandHour;
    private final Paint pHandMin;
    private final Paint pHandDot;
    private final Paint pDialOutline;
    private final int dialOutlineColor;
    /**
     * 白色主题（白天）标记（2026-11-12）。
     *
     * 昼夜调色板由 AppDisplay 走 activity.recreate() 重建整棵 View，
     * 本类的 Paint 全在构造里定型，所以这里存一份快照即可，不需要运行期刷新。
     */
    private final boolean dayTheme;
    private final Calendar cal = Calendar.getInstance();
    private final Paint.FontMetrics timeMetrics = new Paint.FontMetrics();
    private final Paint.FontMetrics dateMetrics = new Paint.FontMetrics();
    private final Paint.FontMetrics tickMetrics = new Paint.FontMetrics();
    // 原刻度数封顶120；只存直线端点和长短标记，避免为拖动帧创建路径或位图。
    private final float[] dialTicks = new float[120 * 4];
    private final boolean[] dialTickMajor = new boolean[120];
    private int dialTickCount;
    private int dialGeometryW = -1, dialGeometryH = -1;
    private float dialGeometryDensity;
    private final Path dialRing = new Path();
    private final PathMeasure dialMeasure = new PathMeasure();
    private final float[] dialPosition = new float[2];
    private int textHour = -1, textMinute = -1, textMonth = -1, textDay = -1, textWeek = -1;
    private String timeText = "", dialTimeText = "", dateText = "";
    private String dateLine = "", compactDateLine = "", tinyDateLine = "";

    private int lastMinute = -1;

    /** 卡片窄到放不下"时间 + 右侧日期"时，日期改到时间下面一行。 */
    private boolean stackDate;

    /**
     * 是否由自己画星期/日期（2026-11-04 三改）。
     *
     * 时间卡改成「左列时间+日期、右侧天气」之后，日期归 TimeCard 的 dateText 画
     * （它要跟天气块在同一列对齐），这里就只负责时间本身。关掉之后宽度也不再
     * 被右侧日期吃掉，小卡的时间能按高度吃满 —— 这正是用户要的"时间加大"。
     */
    private boolean showDate = true;
    private boolean centerTime;

    /**
     * m485：最近一次实际绘制的时间串（如 "12:57"）。
     *
     * <p>天气图标要按时间右缘水平错开，而 onLayout 与 onDraw 的时序不保证，
     * 所以存下绘制时用的字符串，由 {@link #timeRightPx()} 用同一支画笔复现位置。
     * 只存引用，不产生新对象。
     */
    private String lastDrawnTime;

    /**
     * m463：数字档「数字 + 日历」整块在时钟盒内垂直居中的偏移量（px，向下为正）。
     *
     * <h4>为什么需要这个偏移</h4>
     *
     * 用户「样式一需要让日历紧贴数字时间下方，而且在尺寸盒子中居中」。
     *
     * 改前数字按盒高居中（{@code h/2}），日历紧贴其下 —— 于是「数字+日历」
     * 这块的实际中心不在盒中心，而是**偏下**：
     *
     * <pre>
     *   盒高 229.2px，墨迹 63..166（高 103），日历 176.7..215.2（高 38.5）
     *   整块 63..215.2，中心 139.1
     *   盒中心 114.6
     *   → 偏下 24.5px
     * </pre>
     *
     * 把整块上提 24.5px 后上下留白才相等，盒子看起来才是"内容装在中间"。
     *
     * <h4>为什么由 ClockWidget 算、而不是 TimeCardSizing</h4>
     *
     * 墨迹高与日历行高只有绘制层知道（字号是 {@link #fitDiscreteSize}
     * 按盒高反推的，日历字号是 {@code DATE_SP}）。TimeCardSizing 若自己
     * 再推一遍，就成了两套真值 —— m461 的「跟盒底 vs 跟墨迹底」正是
     * 这么漂掉的。这里暴露一个值，让 {@code TimeCard} 布局日历行时直接用。
     *
     * @return 上提量取正值时表示内容整体上移
     */
    /** 数字单行的可见内容边界，供组合卡按墨迹贴顶/排紧，避免按容器空白定位。 */
    public float timeInkTop() { return (getHeight() - timeInkHeight()) / 2f; }
    public float timeInkHeight() { return pTime.getTextSize() * CAP_RATIO; }

    /**
     * m485（用户选定「保持大图标，水平错开」）：时间墨迹的**右缘** x 坐标（px）。
     *
     * <h4>为什么需要它</h4>
     * 天气图标要整块让到时间数字右侧、与之水平错开。错开量必须按**实测文字宽度**
     * 算，不能猜字符数（"12:57" 与 "9:41" 宽度差一大截）。
     *
     * <h4>与 drawText 同源</h4>
     * 绘制时 `timeX = centerTime && !showDate ? (w − measureText(time))/2 : 0`
     * （见本文件 drawText 处）。这里用完全相同的判定与测量，保证"报告的右缘"
     * 就是"实际画出来的右缘" —— 两处各算一套的话，图标又会贴错位置。
     *
     * <p>时间是分钟级重绘，这个方法只在 onLayout 里被调用一次，不进 onDraw，
     * 2G 红线不受影响。measureText 不分配对象。
     */
    public float timeRightPx() {
        String t = lastDrawnTime;
        /*
         * m485 修正：还没画过时间时，**不能**返回卡宽。
         *
         * <p>onLayout 可能早于首帧 onDraw 执行，那时 lastDrawnTime 为空。
         * 若兜底返回 getWidth()，调用方会以为"时间占满整卡"，把天气图标
         * 推到卡外（实测 timeR=382 → 图标可见区 392.5..640.7，全在卡外）。
         *
         * 更合理的兜底：按当前字号估一个「时分」宽度的一半 —— 宁可让图标
         * 略靠左一点，也不要把整卡宽当成时间右缘。
         */
        if (t == null || t.length() == 0) {
            return Math.min(getWidth(), pTime.getTextSize() * 2.4f);
        }
        float tw = pTime.measureText(t);
        float x = (centerTime && !showDate) ? (getWidth() - tw) / 2f : 0f;
        return x + tw;
    }

    /**
     * m313：当前字号的**真实行高**（ascent..descent，含字体自带上下留白）。
     *
     * <p>为什么不复用 {@link #timeInkHeight()}：那个只算墨迹高（cap），
     * 而判断"会不会被卡边裁掉"必须看行高 —— 字体上下那两截留白同样会被
     * Canvas 的 clipping 切掉。用户报的「时间小卡的时间存在裁剪问题」，
     * 视觉上切掉的正是墨迹顶部，但判据必须用行高才够保守。
     *
     * <p>只给自检与内部排版用；业务代码不要拿它做逻辑判断。
     */
    public float timeLineHeight() {
        pTime.getFontMetrics(timeMetrics);
        return timeMetrics.descent - timeMetrics.ascent;
    }

    /**
     * m493：时间墨迹的**水平中心**（供日历等其它元素对齐同一竖轴）。
     *
     * <p>与 {@link #timeRightPx()} 共用同一次 measureText 口径：时间在
     * `centerTime && !showDate` 时是「整宽居中」，左缘 = (w − tw)/2，
     * 中心 = 左缘 + tw/2 = w/2（与文字宽无关）；其余档位时间贴左，
     * 中心 = tw/2。
     *
     * <p>为什么单独开一个方法而不让调用方自己减：调用方拿不到 `tw`，
     * 各自重算一遍 measureText 就会漂。这里和 timeRightPx 一样只在
     * onLayout 里调一次，不进 onDraw，2G 红线不受影响。
     */
    public float timeCenterXPx() {
        String t = lastDrawnTime;
        if (t == null || t.length() == 0) {
            // 还没画过：与 timeRightPx 的兜底同源，宁可估窄不估宽。
            return Math.min(getWidth(), pTime.getTextSize() * 2.4f) / 2f;
        }
        float tw = pTime.measureText(t);
        float boxLeft = (centerTime && !showDate) ? (getWidth() - tw) / 2f : 0f;
        /*
         * m494（用户「日历…没有和时间水平居中」）：返回**墨迹**中心，不是文本框中心。
         *
         * <h4>为什么框中心不够</h4>
         *
         * 数字字形的左右侧留白（bearing）不对称：实测「21:07」在 100px 字号下
         * 左边距约 20px、右边距只有 8px。按文本框中心对齐时，日期框虽然与
         * 时间框同心（差 0.0px），但两者的**可见墨迹**中心差 8px，
         * 眼睛看到的是日期整体贴在时间左缘，像左对齐而不是居中。
         *
         * getTextBounds 给出相对绘制原点的真实墨迹框，中心 = (left+right)/2，
         * 与字形无关，任何字号、任何 bearing 都能对齐。
         *
         * <p>仍然只在 onLayout 调用，不进 onDraw；getTextBounds 复用成员 Rect，
         * 不分配对象。
         */
        pTime.getTextBounds(t, 0, t.length(), timeInkRect);
        return boxLeft + (timeInkRect.left + timeInkRect.right) / 2f;
    }

    /** m494：时间墨迹框的复用缓冲（getTextBounds 用，避免 onLayout 每帧分配）。 */
    private final Rect timeInkRect = new Rect();

    /** m313：当前时间字号（px），自检诊断用。 */
    public float timeTextSize() {
        return pTime.getTextSize();
    }
    public float timeInkWidth() {
        return pTime.measureText(timeText.length() == 0 ? "00:00" : timeText);
    }

    /**
     * m345：数字时间的横向压缩比（1 = 不压）。
     *
     * <h4>为什么要这个字段</h4>
     *
     * m302 用户要求「拖白条时卡片只变宽窄，字号完全不动」，于是
     * {@link #fitDiscreteSize} 把宽度从挑档里摘了出去，并在注释里记下代价：
     * <b>「00:00」在极窄卡上会两端被裁</b>，这是当时明确选的取舍。
     *
     * 现在用户报「时间小卡的时间存在裁剪」，要修的就是这一步 —— 但不能推翻
     * m302：字号仍然不跟着卡宽变。两者能同时满足的办法是**只压横向、不缩字号**：
     * 高度不变（视觉大小不跳），横向按可用宽度等比压扁。
     *
     * <p>压缩比在 {@link #applyMetrics()} 里算一次（那三次 measureText 不进
     * 每帧路径），onDraw 只读字段 —— 2G 红线要求绘制期零分配。
     */
    private float timeScaleX = 1f;

    /** m345：供自检读的当前横向压缩比。 */
    public float timeScaleXValue() {
        return timeScaleX;
    }

    /**
     * 强制日期画在时间正下方（2026-11-04 三改）。
     *
     * 小卡排法是「左列时间+日期、右侧天气」，日期必须紧贴时间、整体垂直居中。
     * 交给 TimeCard 的 dateText 画做不到"紧贴"—— 它是 leftCol 的第二个孩子，
     * clock 撑满剩余高度之后日期就被顶到卡底，离时间隔着一大片空白。
     * 所以小卡仍由这里画日期（自绘的内容块天然是一个整体，居中即可），
     * 大卡才把日期交给 TimeCard 的 infoRow。
     */
    private boolean dateBelow;

    /** 允许画表盘（大卡）。小卡由 TimeCard 置 false，改画大号数字。 */
    private boolean dialAllowed = true;

    /**
     * 极限压缩档（2026-11-04）：卡净高不到 96dp 时进入。
     *
     * 这一档要同时装下「时间 + 日期」两行（用户 2026-11-04：「小时间卡缺少了
     * 日历」），所以时间高度占比从 0.78 收到 0.60，日期降到 12sp。
     * 万一卡矮到两行真的放不下，onDraw 会退成只画时间 —— 少一行比裁一半好。
     */
    private boolean microMode;

    /**
     * m349：小卡档锁满档字号（见 {@link #fitDiscreteSize} 的 lockFullSize 分支）。
     * 由 TimeCard 在 geometry.mini 时置位 —— 那一档不画日期行，省下的空间用来
     * 保住 64sp，不再随高度掉到 56/48。
     */
    private boolean lockFullSize;

    /**
     * m356：数字档字号按时钟盒高连续填满（不再只在 64/56/48sp 三档里跳）。
     * 由 TimeCard 对非表盘档置位 —— 用户要「时间随卡片连续缩小、够高时不再缩」。
     * 字号上限仍是 64sp（{@link #fitDiscreteSize} 的满档），下限 22sp，
     * 避免极矮卡把字压成一条线。
     */
    private boolean fillBox;

    /**
     * m368：时间小卡档（净高 &lt; 106dp）—— 由 TimeCard 在 geometry.mini 时置位。
     *
     * 用户原话：「时间小卡当前时间数字过大，缩小一半且后续不再缩放，也就是
     * 时间小卡只剩位移动画」。所以这一档的字号是**常量**，与卡高、盒高都无关：
     * 拖动只让整块内容位移，字号一动不动。
     *
     * 为什么单独开一个开关而不是复用 fillBox：fillBox 的语义是「按盒高连续填满」，
     * 恰恰是要随高度变；而小卡档要的是**反过来** —— 不变。两者语义冲突，混在
     * 一个分支里以后必然互相改坏（m349 的 lockFullSize 就是先例，最后被 m353 弃用）。
     */
    private boolean miniCard;

    /**
     * 通高大样式（2026-11-03）：split 多列时时间卡独占一列，时钟按用户给的
     * 参考图放大成"圆角矩形表盘"—— 刻度沿周长构成图案（无描边）+ 12/9/3 淡数字
     * + 大数字居中 + 模拟指针 + 日期贴底。字号不再被 64sp 压着。门槛 200dp：
     * 独占列里时钟分到 ~230dp（扣掉天气/车速两行），正常卡内高最高 ~160dp，
     * 不会误触发。
     */
    private boolean bigMode;

    /** 大表盘左右留白（dp，相对组件宽）：只留一点点，刻度几乎贴着卡片两边。 */
    private static final float DIAL_MARGIN_X_DP = 2f;

    /**
     * m451（用户「时间卡不能完全显示，缩小时间表盘尺寸」）：盘高 / 盘宽 的比例。
     *
     * <p><b>唯一来源是 {@link cn.aomcarfiled.data.TimeCardSizing#DIAL_ASPECT}</b>，
     * 这里只是取个别名。为什么不在这里另写一个常量：这个比例同时决定"盘画多大"
     * 和"底端带能不能全显"——后者由 TimeCardSizing 用它算 idealClockHeight，进而
     * 推出 surplus / bandAlpha。两处各写一份就会出现 m451 第一版的错：
     * 盘缩了、布局没变、格子行仍溢出 29px。
     *
     * <p>数值从 0.64 收到 0.536 的推导见 TimeCardSizing.compute() 的注释。
     */
    private static final float DIAL_ASPECT =
            cn.aomcarfiled.data.TimeCardSizing.DIAL_ASPECT;

    /**
     * 数字档的横向比例（2026-11-12 换实用字型后重定）。
     *
     * 旧细体档靠 0.74 的横向压缩换"细高"字形：textScaleX 只削 x 方向，横笔
     * 一点没动、竖笔先被削掉四分之一，"1" 直接压成一根线；配上 ExtraLight
     * 骨架，压在车机浅色壁纸上、一米外就是几根白丝。系统 Medium 字重本身就
     * 够厚，压瘦只剩副作用 —— 松到 0.94，只给窄卡留一点余量，字形恢复正常
     * 比例，"1/7/0" 的开口才分得清。
     */
    private static final float CLOCK_SCALE_X = 0.94f;

    /**
     * 数字档的补墨描边系数（2026-11-12 由 0.0107 下调）。
     *
     * 旧值是给 Light(300) 骨架补到 Regular 用的；换成 Medium(500) 之后墨重
     * 自带，描边只剩"亮壁纸上勾一道边"的作用，沿用旧值会把数字糊成 Bold。
     * 仍按比例跟字号：描边是绝对宽度，全局字号缩放时固定 dp 会时轻时糊。
     */
    private static final float INK_STROKE_RATIO = 0.0055f;

    /**
     * 数字字形的可见高度占字号的比例（2026-11-04 六改）。
     *
     * 排版用的 ascent 比字形顶高一截（细体数字 ascent ≈0.90em、cap ≈0.72em），
     * 所以「按字体框居中」看起来总是偏下。垂直居中要按可见墨迹算，这一档
     * 就是墨迹顶相对基线的高度（见 onDraw 里的 inkTop）。
     */
    /**
     * 数字墨迹高 / 字号的经验比（拉丁大写字母口径）。
     *
     * <p>m313：改成 public —— 自检要按同一条式子复算字号（见
     * CheckTimeMedia.checkSmallCardClockFits），写死一份副本就会与实现漂移。
     * 业务代码仍不要用它做布局判断：汉字实际墨迹比这个值大（见 NavPanelView
     * m312 关于「估算值只能挑字号、不能定位基线」的教训）。
     */
    public static final float CAP_RATIO = TimeCardSizing.CAP_RATIO;

    /**
     * 数字档的三级字号 + 配套日期字号（2026-11-04 七改）。
     *
     * 只有三档，不再按卡高连续插值 —— 这是"拖小白条不让元素跟着缩"的落点：
     * 高度不够时由 TimeCard 整块撤掉元素，字号只在 64 / 56 / 48 之间跳。
     * 三档的落差都控制在 12% 左右：跳档时看得出"变了"，但不至于前后像两张卡。
     */
    private static final float[] TIME_SP = {64f, 56f, 48f};
    private static final float[] DATE_SP = {14f, 12f, 11f};

    /** 当前选中的日期字号（sp），由 {@link #fitDiscreteSize} 写入。 */
    private float dateSp = DATE_SP[1];

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
    }

    /*
     * m250：取消 NavCardStore 的监听。
     *
     * 原来时钟挂着一个 "广播到达 → invalidate()" 的监听（m60 加），因为导航卡
     * 曾经画在时钟自己的 Canvas 上，广播来了时钟必须重绘。现在导航卡是独立的
     * NavPanelView、自己挂自己的监听；时钟只剩表盘，它的刷新节拍是分钟级的
     * onTick()，再跟着高德广播重绘就是纯浪费 —— 车机上导航广播高峰能到每秒
     * 一条，每一条都让表盘重画一次没必要。
     */

    public ClockWidget(Context c) {
        super(c);
        pTime = Ui.paint(c, 46, Ui.TEXT, 0);
        pWeek = Ui.paint(c, 15, Ui.TEXT, 2);
        pDate = Ui.paint(c, 12, Ui.TEXT_DIM, 1);
        /*
         * 刻度是**圆头短划**（2026-11-03 晚照绿盘参考图重做）：参考图放大后
         * 每根刻度都是胶囊形的短划，两端是圆的，不是方角矩形。所以用 STROKE +
         * ROUND cap 直接 drawLine，粗细走 strokeWidth（每帧按盘高设一次）。
         *
         * 数字和刻度必须能直接读清；指针另加反差轮廓，低透明度时不融进壁纸。
         *
         * 十二改（2026-11-10，用户「指针和表身刻度透明度不一致，指针更明显」）：
         * 指针改吃 Ui.TEXT 满透明度（日间黑 / 夜间白 = 主题文字色本身），
         * 刻度与表盘数字整体降透明度（0.55 / 0.35 / 0.80），指针成为盘上唯一
         * 高对比元素；反差轮廓只保留在指针上，大数字描边同轮一并取消。
         */
        pTickMajor = new Paint(Paint.ANTI_ALIAS_FLAG);
        pTickMajor.setStyle(Paint.Style.STROKE);
        pTickMajor.setStrokeCap(Paint.Cap.ROUND);
        /*
         * 2026-11-12 用户「白色主题：表盘时钟增加刻度和时间透明度，指示透明度90%」。
         *
         * 白色主题是浅底淡黑：0.38/0.22 的刻度在灰白卡片上几乎化开，只剩指针
         * 单独一支，盘就不像盘了。这一轮把白天一侧整体补一档不透明度——
         * 长齿 0.38→0.56、短齿 0.22→0.36、盘面 12/9/3/6 数字 0.50→0.62、
         * 中央大数字时间 0.40→0.70（后者见 applyMetrics），指针则由满不透明
         * 收到 90%（0xE6），让「指针 > 时间 > 刻度数字 > 长齿 > 短齿」五级
         * 对比重新排开，而不是指针一枝独秀、刻度全消散。
         *
         * 夜间是黑底白话，原比例本来就成立（用户也只提白色主题），保持不动。
         */
        dayTheme = !cn.aomcarfiled.data.NightMode.isNight(c);
        pTickMajor.setColor(Ui.alpha(Ui.TEXT, dayTheme ? 0.56f : 0.38f));
        pTickMinor = new Paint(pTickMajor);
        pTickMinor.setColor(Ui.alpha(Ui.TEXT, dayTheme ? 0.36f : 0.22f));
        pTickNum = Ui.paint(c, 14, Ui.alpha(Ui.TEXT, dayTheme ? 0.62f : 0.50f), 2);
        pTickNum.setTextAlign(Paint.Align.CENTER);
        pHandHour = new Paint(Paint.ANTI_ALIAS_FLAG);
        pHandHour.setStyle(Paint.Style.STROKE);
        pHandHour.setStrokeWidth(Ui.dpf(c, 7f));
        // 指针更亮（2026-11-11 用户要求"指针前置成为第一视觉"）：夜间纯白、
        // 日间纯黑——比主题文字色更极端一档，数字/刻度退后后指针独自前置。
        // 2026-11-12 白色主题收到 90%（0xE6）：刻度时间补上来之后，满不透明的
        // 指针反而显得生硬，收到 9 成既保留"第一视觉"，又不再压着其它元素。
        pHandHour.setColor(dayTheme ? 0xE6000000 : 0xFFFFFFFF);
        pHandHour.setStrokeCap(Paint.Cap.ROUND);
        pHandMin = new Paint(pHandHour);
        pHandMin.setStrokeWidth(Ui.dpf(c, 5.4f));
        pHandDot = new Paint(pHandHour);
        pHandDot.setStyle(Paint.Style.FILL);
        pHandDot.setStrokeWidth(0);
        pDialOutline = new Paint(pHandHour);
        // 描边用固定浅灰、低透明（2026-11-10 用户两次修订：首版浅灰"太明显"→压淡）：
        // 原先是日间白 / 夜间黑那圈重反差，改为不随主题变色的浅灰 1px 勾边；
        // 透明度度再压到 0.20 档，仅存骨架、不抢指针本体的视觉。
        dialOutlineColor = 0x33D8D8D8;
    }

    /**
     * 时间样式开关（TimeCard 每次测量时传入，变化才重绘）。
     * true = 数字大时间（默认；2026-11-12 删翻页卡后语义替换，原翻页卡用户
     * 自动落到这一档），false = 表盘。键沿用 clock_flip_style。
     */
    public void setDigitalTime(boolean on) {
        if (digitalTime == on) return;
        digitalTime = on;
        invalidate();
    }
    private boolean digitalTime;

    @Override
    public String id() {
        return "clock";
    }

    @Override
    public int spanX() {
        return 2;
    }

    /**
     * 关掉自绘日期。时间卡把日期挪到时间下方后调用（见 {@link #showDate}）。
     * 必须重排：宽度限制变了，字号要重算。
     */
    public void setShowDate(boolean show) {
        if (showDate == show) return;
        showDate = show;
        requestLayout();
        invalidate();
    }

    /** 日期交由宿主摘要绘制时，让数字时间独占一行居中；默认仍沿用原定位。 */
    public void setCenterTime(boolean center) {
        if (centerTime == center) return;
        centerTime = center;
        invalidate();
    }

    /** 极限压缩档：只画时间，字号吃满可用高度（见 {@link #microMode}）。 */
    public void setMicro(boolean on) {
        if (microMode == on) return;
        microMode = on;
        applyMetrics();
        invalidate();
    }

    /**
     * m349：小卡档锁满档字号（用户「保持居中且不再缩小」）。
     *
     * <p>与小卡档不画日期行配套使用：省掉日期行的 22dp 后，64sp 在 59dp 以上都装得下，
     * 于是原来"高度一低就掉 56/48 档"的降级没有必要了。
     */
    public void setLockFullSize(boolean on) {
        if (lockFullSize == on) return;
        lockFullSize = on;
        applyMetrics();
        invalidate();
    }

    /** m356：数字档字号连续填满时钟盒（上限 64sp、下限 22sp）。 */
    public void setFillBox(boolean on) {
        if (fillBox == on) return;
        fillBox = on;
        applyMetrics();
        invalidate();
    }

    /**
     * m368：小卡档（净高 &lt; 106dp）—— 字号折半且不随高度缩放，只剩位移。
     * 见 {@link #miniCard}。
     */
    public void setMiniCard(boolean on) {
        if (miniCard == on) return;
        miniCard = on;
        requestLayout();
        invalidate();
    }

    /**
     * 时间字号跟卡片高度走：同一套代码要在竖屏 123dp 小卡和横屏 150dp 大卡上都成立，
     * 写死字号必然有一边难看。
     *
     * 格子版式上线后还多了一条：**宽度也得管**。以前时钟占 2x2、横跨两列，
     * 高度是瓶颈；现在每个组件只拿一格，1280 宽的屏上切成 3~4 列之后宽度反而先到顶——
     * 只按高度算字号会让"08:10"直接压到右上角的日期块上。
     */
    @Override
    protected void onSizeChanged(int nw, int nh, int ow, int oh) {
        super.onSizeChanged(nw, nh, ow, oh);
        applyMetrics();
    }

    /**
     * m313：显式重算字号（自检用）。
     *
     * <p>{@link #applyMetrics()} 只在 {@link #onSizeChanged} 里被调，而那个回调
     * 由 ViewRootImpl 在一次完整 traversal 中触发 —— **脱离窗口的 View 拿不到**。
     * 自检里把 TimeCard 建出来、measure + layout 一遍，子块的 onSizeChanged
     * 不会跑，字号停在初值（实测四档都是同一个 112px），
     * 于是断言在"没有真实复现"的前提下报红。
     *
     * <p>这里是给自检的诊断入口，业务代码不要调（尺寸变化天然会触发 onSizeChanged）。
     */
    public void remeasure() {
        applyMetrics();
    }

    /**
     * m443：**离屏绘制**入口 —— 同步尺寸字段并重算字号。
     *
     * <h4>为什么 remeasure() 不够</h4>
     *
     * {@link WidgetView} 把宽高缓存在 {@code w}/{@code h} 里，由
     * {@link #onSizeChanged} 写入 —— 而那个回调只在 ViewRootImpl 的 traversal
     * 里触发，**脱离窗口的 View 永远收不到**。所以离屏（缩略图、导出图）场景下：
     *
     * <pre>
     *   measure() + layout()  →  getWidth()/getHeight() 有值
     *   但 w/h 仍是 0        →  onDraw 第一行 if (w &lt;= 0 || h &lt;= 0) return;
     *                           →  **一个像素都不画**，而且不报错
     * </pre>
     *
     * 实测症状正是如此：缩略图里只剩我自己画的日期行，时钟整块是空的；
     * 而 probe 在那一格里量到的"墨迹"其实是背景噪点，看着像"字号太小"，
     * 把排查方向带错了一次。
     *
     * @param width  离屏画布给这块的宽（px）
     * @param height 离屏画布给这块的高（px）
     */
    public void sizeOffscreen(int width, int height) {
        w = Math.max(0, width);
        h = Math.max(0, height);
        applyMetrics();
    }

    /**
     * 表盘开关交给外层（2026-11-04 三改）。
     *
     * 时间卡自己按 240dp 判"大卡/小卡"，而这里的 bigMode 阈值是 150dp ——
     * 高度落在 150–240dp 的卡，外层认为它是小卡（要数字 + 右侧天气），
     * 这里却会画表盘，于是"表盘 + 右边挤一个天气块"。两个阈值必须听同一个
     * 决策，所以由 TimeCard 显式告诉这里该不该画盘。
     */
    public void setDialMode(boolean on) {
        if (dialAllowed == on) return;
        dialAllowed = on;
        // 只影响绘制（字号 / 表盘 vs 数字），不改布局参数 —— 所以不 requestLayout，
        // 免得在 TimeCard.onSizeChanged 里发一次会被 ViewRootImpl 丢掉的布局请求
        applyMetrics();
        invalidate();
    }


    /*
     * m250：setNavCompact() 已删除。
     *
     * 它原本是 TimeCard 在测量时给时钟下发「导航卡走小卡档」的开关 —— 现在
     * 导航卡是独立 View（NavPanelView 有自己完整的 setCompact），时钟只负责
     * 画表盘，没有任何一处还该读这个值。留着它只会让后来的人以为时钟还在
     * 参与导航版式决策。
     */

    private void applyMetrics() {
        int nw = getWidth();
        int nh = getHeight();
        if (nw <= 0 || nh <= 0) return;
        Context c = getContext();
        /*
         * m302 用户「左右移动小白条调整地图和组件的比例时，时间小卡片和导航卡片会有
         * 布局改变」——明确要求**彻底不缩放**：卡片只变宽窄，字号和内部布局完全不动。
         *
         * 于是这里把「宽度」从字号计算里彻底摘出去，只留卡高。
         *
         * 为什么原来会缩放：所有上限都是 min(按宽, 按高)。拖白条时卡片宽度连续变化，
         * 只要「按宽」那一支是瓶颈，字号就跟着连续变小/变大 —— 用户看到的就是
         * "拖一下布局就变了"。而按高那一支只跟卡高走，卡高在白条拖动时不变，
         * 于是字号稳定。
         *
         * 代价：卡被拖得**很窄**时，"00:00" 可能放不下。这不是新引入的问题 ——
         * 旧代码在最窄档也早就走 byW。现在的处理是保持字号、让绘制侧按需收口
         * （见 fitDiscreteSize 的说明），而不是把整张卡的字都改小。
         */
        /*
         * ---- 字型与横向比例：必须在量宽度之前定下来（2026-11-12 重定）----
         *
         * 旧口径（2026-11-04 照手机参考图）：内嵌 ExtraLight 数字子集 + 0.66~0.74
         * 横向压缩，换"细高"字形。车机上这套不实用：竖笔被 textScaleX 削掉四分之
         * 一，浅色壁纸上一米外读不出时间，"1" 还容易跟 "7" 混。
         *
         * 现在数字时钟（大卡数字大时间 + 小卡）统一用 Ui.clockDigits() 的系统
         * Medium(500)：笔画立得住、数字等宽、不挑 ROM 字重；横向只留 0.94 的
         * 余量，不再压瘦字形。表盘档仍是原来的 Light + fakeBold（盘上大数字要
         * 退到指针后面，不能一起变粗）。
         *
         * 顺序是硬约束：unit = measureText / textSize 会带上 textScaleX，
         * 字型和比例都设完之后再量，否则字号仍按未压缩的宽度算，白改一场。
         */
        bigMode = dialAllowed && nh >= Ui.dp(c, 60);
        if (bigMode && !digitalTime) {
            // 盘心数字仍用原字体（要 fakeBold，Medium 会跟指针抢视觉），压 0.92 在下面
            pTime.setTypeface(Ui.typeface(0));
        } else {
            pTime.setTypeface(Ui.clockDigits());
            pTime.setTextScaleX(CLOCK_SCALE_X);
        }
        /*
         * 字号不再按宽度反算单位宽（2026-11-04 七改）：数字档改成离散三档之后，
         * 宽度和高度都挪进了 fitDiscreteSize 里逐个候选量，这里不再需要预留
         * "每 1px 字号对应多宽"。表盘档的 unit4 在下面自己量。
         */
        /*
         * 表盘 vs 大数字的分界（2026-11-03 从 200dp 降到 150dp）。
         *
         * 200 是按"时间卡独占整列且没开任何顶栏/组件条"的理想几何定的，
         * 一旦别的东西吃掉几十 dp，表盘就退回横排大字 —— 而外层 TimeCard 仍
         * 认为自己是"大卡"，于是大卡里出现一个跟小卡一样的数字，正是用户说的
         * "开了信息栏，大时钟就没了"。
         *
         * 150dp 是表盘还能读的下限：halfH ≈ min(盘宽×0.68, 高度的一半)，
         * 此时盘面被压扁但刻度、指针、日期都还在位。低于它才真的该用大字。
         */
        /*
         * 不加宽度门槛：表盘本来就按盘宽算 halfW，窄卡上画出来是一只小盘，
         * 而窄卡配大字只会更难看（"19:03" 顶到日期上）。实测 152dp 宽的卡上
         * 盘面依然能读出刻度和指针。
         */
        /*
         * 表盘还是数字，由 TimeCard 说了算（setDialMode），这里只留一个画得下的
         * 物理下限：60dp 以下连刻度都摆不开，画出来是一团墨点。
         *
         * 原来这里是"nh ≥ 150dp 才画表盘"，2026-11-04 三改后不成立了：
         * 表盘高度改由卡宽决定（扁盘 1.56:1），三栏时卡宽 203dp → 盘高只有 130dp，
         * 永远够不到 150dp，大卡就退化成了数字 —— 用户要的是"表盘不变"。
         */
        /*
         * ---- 数字档：字号只在三档里挑（2026-11-04 七改）----
         *
         * 用户原话「上下拖动小白条不要过度缩放元素，而是隐藏元素」。这里原来是
         * byH = nh × 0.5~0.62 的**连续插值**：卡每矮一像素，时间就小一点，拖到
         * 底的时候时间和日期一起缩水，整张卡都在被"压扁"。
         *
         * 现在只在 64 / 56 / 48 sp 三个值里取"装得下的最大那个"，装不下就让
         * TimeCard 整块撤掉元素（天气 → 按钮 → 日期）。字号不再跟着高度陪葬。
         */
        float size;
        if (bigMode && !digitalTime) {
            /*
             * 大样式画的是**去掉冒号的 4 位数字**（对齐参考图"1954"的排法），
             * 所以宽度要按 4 位量，不能按 "00:00" 的 5 字符量 —— 否则数字会
             * 白白缩掉两成，撑不满盘宽。
             */
            // 先开粗体再量宽度：fakeBold 会让字宽涨约 3%，量完再开会溢出盘宽
            pTime.setFakeBoldText(true);
            /*
             * 横向压 8%：参考图的四位数字是**窄高**字形，同字号能塞得更满、
             * 笔画也显粗。measureText 会带上 textScaleX，所以下面按"1954"量
             * 出来的 unit4 自动变小、字号自动变大，不需要另调系数。
             */
            pTime.setTextScaleX(0.92f);
            float halfW = dialHalfW(c, nw);
            float unit4 = pTime.measureText("1954") / Math.max(1f, pTime.getTextSize());
            /*
             * 字号的上限要按**盘高**算，不能按卡高（nh）。
             *
             * 通高态卡内有 400 多 dp，而盘只有 234dp 高——用 nh 算出来的 byH
             * 大过盘，数字占不满盘宽却先被高度放开，结果大盘上数字只到盘宽的
             * 一半（参考图是 86%）。这里复算一遍盘几何：字形高 ≈ 0.72×字号，
             * 要占盘高 52%，所以 字号 = 盘高 × 0.72 ≈ halfH × 1.44。
             */
            pDate.getFontMetrics(dateMetrics);
            Paint.FontMetrics dfm0 = dateMetrics;
            float dl = dfm0.descent - dfm0.ascent;
            float hh = Math.min(halfW * DIAL_ASPECT, (nh - Ui.dpf(c, 8f) - dl) / 2f);
            /*
             * 1.68 / 1.72 是照参考图量的：参考图四位数字高 ≈ 盘高的 65%、
             * 宽 ≈ 盘宽的 83%，数字几乎顶到上下齿带。上一版（1.44 / 1.62）
             * 数字缩在盘心，周围一圈空得发白，整块盘显得"空心"。
             */
            /*
             * 宽度上限不是"盘宽的固定比例"，而是**让开左右两条齿带 + 9/3 两个
             * 小数字**之后的净宽：小盘上按 1.72 倍盘宽算，四位数字会正好压到
             * 9/3 上（两列态实测），大盘上却离得远 —— 同一个比例两头不成立。
             * 改成按净宽算，两种盘形都自动留出该留的边。
             */
            float tickLen = clamp(hh * 0.105f, Ui.dpf(c, 5.5f), Ui.dpf(c, 15f));
            float innerW = 2f * (halfW - tickLen - Ui.dpf(c, 15f));
            // m70：宽度上限补上 m50 分组绘制的呼吸间隔（dialGap = 字号×0.18）——
            // 原上限只算 "1954" 连排宽度，分组后总宽多 0.18×字号，两端压进左右
            // 齿带与 9/3 数字（用户：「缩小时间表盘的大时间，避免时间和刻度
            // 重叠」）。上限补齐后大时间整体缩一档，与刻度留出呼吸。
            /*
             * m302：盘心大数字也改成**只按卡高**定字号。
             *
             * 旧式是 min(hh*1.55, innerW/(unit4+0.18))，第二支吃宽度 —— 白条一拖、
             * 盘变宽变窄，盘心数字就跟着缩放，与"彻底不缩放"冲突。
             *
             * 盘是圆的：它的直径本来就由卡高决定（hh 里的 min 已经看过卡高），
             * 所以只留 hh 这一支，盘大数字大、盘小数字小，与卡片宽度无关。
             * innerW 仍算出来给下面用，但不再参与字号。
             */
            size = hh * 1.55f;
            if (innerW > 0f && size * (unit4 + 0.18f) > innerW * 1.02f) {
                // 只在**真的会溢出盘外**时才收（1.02 留 2% 容差），不是常态缩放
                size = innerW / (unit4 + 0.18f);
            }
        } else if (bigMode) {
            /*
             * 数字大时间（2026-11-12）：盘档几何上的实用字型大数字——墨迹可见高
             * 目标 ≈ 时钟盒高 55%（接原翻页卡数字的体量），宽度按 "00:00"
             * 实测收口；48sp 兜底，装不下再小交给 drawBigTime 的居中裁切。
             *
             * m302：宽度那一支（byW）去掉了 —— 白条拖动只改卡宽，字不该因此缩放。
             * 现在只按卡高：byH。drawBigTime 自带居中裁切，卡窄到装不下时
             * 是两端被裁而不是整张卡的字变小。
             */
            /*
             * m313（用户「时间小卡的时间存在裁剪问题」）：48sp 兜底**不能无条件生效**。
             *
             * <h4>用户看到的现象</h4>
             *
             * 时间卡被压成小卡（净高约 60~90dp）时，数字「08:41」的上下被卡片边缘
             * 切掉 —— 实测 0.16 比例档下数字顶部直接贴住卡上沿、下沿也溢出。
             *
             * <h4>为什么</h4>
             *
             * 原来无论卡多矮都 `Math.max(48sp, byH)`。48sp 在 1.5 密度下 ≈ 72px，
             * 加上字体自带的 ascent/descent 后整行约 90px —— 而小卡可供组件用的
             * 内高可能只有 60~80px。数字比容器还高，`drawBigTime` 的居中平移
             * 只能让它上下各溢出一半，画布 clipping 就把字切了。
             *
             * 注释里写的「装不下交给 drawBigTime 的居中裁切」其实是个错误预期：
             * drawBigTime 做的是**平移**，不是**缩放**。平移只能把溢出从一边挪到
             * 两边，不能让字变小。
             *
             * <h4>修法</h4>
             *
             * 兜底下限要跟**可用高度**挂钩：先按 byH 算出版式理想字号，再用
             * 「容器能不能装下」去夹。装不下就等比缩小到刚好装下，而不是
             * 硬按 48sp 画出去被裁。
             *
             * 下限仍保留 22sp（与压缩档最小可读字号一致）：再小就不是"时间"了。
             * 这一档本来就只在卡片被拖得极矮时出现，"略小但完整"比"够大但被切"好。
             */
            /*
             * m461：墨迹比与 CAP_RATIO 改为读 TimeCardSizing 的共用常量。
             *
             * 这两个值同时被「算字号」（这里）和「算日历位置」
             * （TimeCardSizing 的 summaryTop）使用。以前 0.45 是本文件里的
             * 字面量，TimeCardSizing 拿不到，只能用盒底近似墨迹底 ——
             * 结果日历离数字 42dp。共用一份后，改任一处都不会再漂。
             */
            float byH = nh * TimeCardSizing.DIGITAL_INK_RATIO / CAP_RATIO;
            /*
             * 真实行高（ascent..descent）与墨迹高（cap）都要看：
             * 数字上下各有一截字体自带留白，能装下的判据是**行高**而不是墨迹高。
             */
            float probe = Math.max(Ui.sp(c, 22f), byH);
            pTime.setTextSize(probe);
            pTime.getFontMetrics(timeMetrics);
            float lineH = timeMetrics.descent - timeMetrics.ascent;
            // 上下各留 2dp 呼吸，避免"刚好装下"时贴边看起来仍像被切
            float fitLimit = Math.max(0f, nh - Ui.dpf(c, 4f));
            if (lineH > fitLimit && lineH > 0f) {
                probe *= fitLimit / lineH;
            }
            size = Math.max(Ui.sp(c, 22f), probe);
            stackDate = false;
        } else {
            size = fitDiscreteSize(c, nw, nh);
            stackDate = true;
        }
        if (!showDate) stackDate = false;
        pTime.setTextSize(size);

        /*
         * m345：算数字时间的横向压缩比（用户「时间小卡的时间存在裁剪」）。
         *
         * 只在**数字档**生效：表盘档的数字本来就按盘宽算过，大样式走
         * drawBigDial，都不经过 timeX 居中那条路径。
         *
         * 可用宽度取 nw 减左右各 2dp 呼吸：正好装下时贴边看起来仍像被切。
         * 压缩下限 0.62 —— 再压字形就明显变形（竖笔被压成缝），那时宁可
         * 让 TimeCard 走"撤元素"那条老路，也不能把时间压成一根条。
         */
        timeScaleX = 1f;
        if (!bigMode || digitalTime) {
            /*
             * m345：压缩比是**相对 CLOCK_SCALE_X** 的额外收窄，不是绝对比例。
             *
             * 第一版写成绝对比例（setTextScaleX(1f) 后量），结果被方法末尾那句
             * setTextScaleX(CLOCK_SCALE_X) 覆盖，装到设备上照样裁。
             * 现在从一开始就带上 CLOCK_SCALE_X 作为基准来量，得到的 timeScaleX
             * 就是"还能再压多少"，最后与 CLOCK_SCALE_X 相乘落到画笔上。
             */
            pTime.setTextScaleX(CLOCK_SCALE_X);
            String sample = timeText.length() == 0 ? "00:00" : timeText;
            float avail = Math.max(1f, nw - Ui.dpf(c, 4f));
            /*
             * 两步校验：只量一次时算出的比例偏乐观（applyMetrics 跑在
             * onSizeChanged，那会儿字宽和绘制期未必一致）。套用后再量一次，
             * 还超就再收一档。每次一次 measureText，且只在尺寸变化时跑。
             */
            float ink = pTime.measureText(sample);
            if (ink > avail && ink > 0f) {
                float s = Math.max(0.62f, avail / ink);
                pTime.setTextScaleX(CLOCK_SCALE_X * s);
                float ink2 = pTime.measureText(sample);
                if (ink2 > avail && ink2 > 0f) {
                    s = Math.max(0.62f, s * (avail / ink2));
                    pTime.setTextScaleX(CLOCK_SCALE_X * s);
                }
                timeScaleX = s;
            }
        }
        // 大样式一律日期居中在时间下方（参考图排法），不走右侧日期
        if (bigMode && !digitalTime) {
            stackDate = true;
            // 大数字退后（2026-11-11 用户要求）：降透明度不再压住指针——
            // 指针（纯白/纯黑满透明度）成为盘上唯一第一视觉。
            // 2026-11-12 白色主题回调到 0.70（原 0.40）：浅底上 0.40 的中灰数字
            // 被灰白卡面吃掉半截，读时先认指针才认得出时间；加深后"时间"回到
            // 盘面第二层，仍在指针（0.90）之下。夜间保持 0.40 不动。
            // m114：日间改满不透明黑。0.70 在 40% 透明卡片上叠出来是中灰，
            // 用户要求「日间黑字」；盘面层级改由字号与指针粗细承担。
            // m117 回退：满黑的数字比时针分针更抢眼，盘上第一视觉倒挂（用户
            // 「白天模式，表盘内的时间改回去」）。日间回到 0.70 半透明、夜间
            // 仍 0.40，指针（日间 0xE6000000 实黑）重新成为唯一第一层。
            pTime.setColor(bigTimeColor(c, dayTheme));
            // 日期按盘高放大：参考图日期字号 ≈ 盘高的 22%，比数字只暗一级
            float halfW0 = dialHalfW(c, nw);
            pDate.getFontMetrics(dateMetrics);
            Paint.FontMetrics dm0 = dateMetrics;
            float hh0 = Math.min(halfW0 * DIAL_ASPECT,
                    (nh - Ui.dpf(c, 8f) - (dm0.descent - dm0.ascent)) / 2f);
            pDate.setTextSize(clamp(hh0 * 0.215f, Ui.sp(c, 12), Ui.sp(c, 20)));
            // m117：日期跟着回到 m114 前的不分昼夜 0.62 —— 日间实色日期会比
            // 刚变浅的时间更黑，表盘内层级倒挂。
            pDate.setColor(Ui.alpha(Ui.TEXT, 0.62f));
        } else {
            pTime.setFakeBoldText(false);
            /*
             * m345：这里必须乘上 timeScaleX，否则上面算的横向压缩会被覆盖。
             *
             * 这是本轮的真 bug：压缩比算了两次校验都"通过"，但装到设备上仍报
             * 「墨迹 201 > 卡宽 180」—— 因为这一行在本方法**末尾**又执行了一次
             * setTextScaleX(CLOCK_SCALE_X)，把前面按宽度收窄的结果冲掉了。
             *
             * CLOCK_SCALE_X 是字形的横向艺术比例（细高字），压缩比是"装不下时
             * 额外收窄"，两者是相乘关系，不是二选一。
             */
            pTime.setTextScaleX(CLOCK_SCALE_X * timeScaleX);
            // m745：三样式时间透明度统一同步（数字大时间 / 表盘时钟 / 时间小卡 共用 bigTimeColor）。
            pTime.setColor(bigTimeColor(c, dayTheme));
            // 日期在时间下方时放大一档（15sp）：它是卡片里第二重要的信息，
            // 而"右上角那一小行"的 12sp 是给"时间已经很满"的窄卡留的
            /*
             * 日期字号跟时间同档（2026-11-04 七改）：日期不再是"按卡宽另算一格"，
             * 而是时间下面的注脚，档位由 fitDiscreteSize 一并选定 —— 时间降档时
             * 日期跟着降半档，两者的比例关系在任何卡高上都不变。
             */
            pDate.setTextSize(Ui.sp(c, dateSp));
            pDate.setColor(microMode ? Ui.ink(Ui.TEXT, 0.86f, 1f) : Ui.TEXT_DIM);
        }
    }

    /**
     * m117：盘心大时间的墨色。日间半透明近黑（0.70）、夜间 0.40。
     *
     * m114 一度让日间走满不透明黑，但盘面上会出现「数字比时针分针深」的倒挂：
     * 秒读时间反而比看时间更抢眼，指针失去第一视觉地位。这里收回成纯函数，
     * 顺带让装机自检能直接断言，不必靠截图取色。
     */
    public static int dialTimeColor(boolean day) {
        // m335：双档后这里只取"两档都未设置"的默认值，等价于原来的 FOLLOW。
        return Ui.alpha(Ui.TEXT,
                cn.aomcarfiled.data.BigTimeAlpha.alphaOf(
                        cn.aomcarfiled.data.BigTimeAlpha.UNSET,
                        cn.aomcarfiled.data.BigTimeAlpha.UNSET, !day));
    }

    /**
     * m125：大时间墨色（数字大时间 / 表盘大时间共用）。读偏好交给 BigTimeAlpha：
     * FOLLOW = 日 0.70 / 夜 0.40（与 m117 口径一致），0~100 = 昼夜同值的显式覆盖。
     */
    public static int bigTimeColor(android.content.Context c, boolean day) {
        /*
         * m335：改读日/夜两档。day 是"当前是否日间"，与档位一一对应 ——
         * 日间画面取日间档、夜间画面取夜间档，各自独立。
         */
        int dayV = cn.aomcarfiled.data.Prefs.bigTimeAlphaDay(c);
        int nightV = cn.aomcarfiled.data.Prefs.bigTimeAlphaNight(c);
        return Ui.alpha(Ui.TEXT,
                cn.aomcarfiled.data.BigTimeAlpha.alphaOf(dayV, nightV, !day));
    }

    @Override
    public void onTick(long nowElapsed) {
        cal.setTimeInMillis(System.currentTimeMillis());
        int m = cal.get(Calendar.MINUTE);
        if (m != lastMinute) {
            lastMinute = m;
            invalidate();
        }
    }

    @Override
    protected void onDraw(Canvas cv) {
        if (w <= 0 || h <= 0) return;
        /*
         * m250：导航卡已经是独立 View（NavPanelView），时钟这里**只画表盘**。
         *
         * 原来这里有一套 300ms 场景交叉淡化机和 drawNavCard() 那段 300 多行的
         * 三段式绘制 —— 那是"导航寄生在时间卡内部"时代的产物。搬走之后这套机器
         * 没有第二个消费者了：navigation 的进出过渡改由宿主（HomeActivity）对
         * NavPanelView 做 alpha 淡碰，时间卡这侧因为它从头到尾都是表盘，压根
         * 不需要过渡。
         *
         * 为什么不直接删掉 drawNavCard 的代码：它的版式已经完整搬到
         * NavPanelView，这里留着只会变成两份会各自漂移的实现（本项目吃过这个
         * 亏 —— 主页与负一屏描边曾各写一份，结果日夜方向相反）。所以这段代码
         * 已在本批一并删除，ClockScene 日志也随之退场。
         */
        drawDialScene(cv);
    }

    /// m250：原 captureScene 已删除（同 drawScene，场景交叉淡化机随导航卡一起退场）。

    /** 表盘场景（导航卡搬走后这是唯一的画面）。m87 从 onDraw 抽出，m250 起独占 onDraw。 */
    private void drawDialScene(Canvas cv) {
        if (w <= 0 || h <= 0) return;
        Context c = getContext();
        cal.setTimeInMillis(System.currentTimeMillis());

        int hh = cal.get(Calendar.HOUR_OF_DAY);
        int mm = cal.get(Calendar.MINUTE);
        int mo = cal.get(Calendar.MONTH) + 1;
        int dd = cal.get(Calendar.DAY_OF_MONTH);
        int weekday = cal.get(Calendar.DAY_OF_WEEK) - 1;
        if (hh != textHour || mm != textMinute) {
            textHour = hh;
            textMinute = mm;
            String hour = (hh < 10 ? "0" : "") + hh;
            String minute = (mm < 10 ? "0" : "") + mm;
            timeText = hour + ":" + minute;
            dialTimeText = hour + minute;
        }
        if (mo != textMonth || dd != textDay || weekday != textWeek) {
            textMonth = mo;
            textDay = dd;
            textWeek = weekday;
            dateText = mo + "月" + dd + "日";
            dateLine = dateText + " " + WEEK[weekday];
            tinyDateLine = mo + "/" + dd;
            compactDateLine = tinyDateLine + " " + WEEK[weekday];
        }
        String time = timeText;
        String week = WEEK[weekday];
        String date = dateText;

        pTime.getFontMetrics(timeMetrics);
        Paint.FontMetrics tfm = timeMetrics;
        float timeBase = -tfm.ascent;
        float weekBase = -pWeek.ascent();
        applyInkWeight();

        /*
         * 时间样式分流（2026-11-12）：翻页卡整删后只剩两档主样式——
         * false = 表盘（刻度 + 指针，盘档几何整卡宽铺开），
         * true = 数字大时间（同一几何上画细体大数字，字号见 applyMetrics）。
         * 数字档（小卡）走下面的常规排法，不经过这里。
         */
        if (bigMode && !digitalTime) {
            drawBigDial(cv, dialTimeText, date, hh, mm);
            return;
        }
        if (bigMode) {
            drawBigTime(cv, time);
            return;
        }

        /*
         * 时间与日期的缝：压缩档 1.5dp（2026-11-04 六改，原 4dp）。
         * 细体数字的 descent 本来就浅，4dp 加上字形自带的空白，日期看起来是
         * 飘在下面的另一段；收到 1.5dp 才真的"紧贴表盘下方"。
         */
        float dateGap = Ui.dpf(c, microMode ? 1.5f : 4f);
        /*
         * 内容块的实际底边：stackDate 时日期在时间下面一行，否则右侧的星期/日期
         * 两行可能比时间还高，取两者的较大值。
         *
         * 底边必须算到日期的 **descent**（2026-11-04 六改）：原来只减 ascent，
         * 少算的 descent 全被当成"块外的余量"，于是整块在卡里被推下去 descent/2
         * ——压缩档实测上留白 62px、下留白只有 32px，卡看着像往下滑了一格。
         *
         * 注意这里说的是"组件内高"，不是格子高：WidgetHost 每边有 16dp 内边距，
         * 197px 的格子留给组件的只有 149px。
         */
        float usedBottom = !showDate
                ? timeBase
                : (stackDate
                        ? timeBase + dateGap + (pDate.descent() - pDate.ascent())
                        : Math.max(timeBase,
                                weekBase + Ui.dpf(c, 6)
                                        + (pDate.descent() - pDate.ascent())));

        /*
         * 最末一级：连"时间 + 日期"两行都放不下（三等分把卡压到 70dp 内高
         * 只剩 40dp 时会到这一步），只画时间。字号有 22sp 的下限兜着，
         * 硬挤两行的结局就是日期被卡底边裁掉一半 —— 少一行字比裁一半好。
         */
        boolean bare = usedBottom > h;
        /*
         * 垂直居中按**可见墨迹**算，不按字体框（2026-11-04 六改）。
         *
         * 数字的 ascent（≈0.90em）比字形顶（cap ≈0.72em）高出一截，按字体框
         * 居中的结局是"上面空一大块、日期贴着卡底"，整张卡看着往下沉。真正的
         * 视觉重心是"数字的字形顶 → 日期的字形底"这一段，拿它去居中才匀。
         *
         * 只影响数字档/压缩档（盘档在 drawBigDial 里自带构图，上面已 return）。
         */
        float inkTop = timeBase - pTime.getTextSize() * CAP_RATIO;
        float inkBottom = bare ? timeBase : usedBottom;
        float ty = (h - (inkBottom - inkTop)) / 2f - inkTop;

        int save = cv.save();
        /*
         * 不能再 clamp 到 0（2026-11-04 十改）：字大到几乎占满卡时 ty 是**负数**，
         * 夹到 0 就等于"只居中不了就干脆不居中"，实际效果是整块往下沉十几像素
         * —— 条档实测上留白 32px、下留白 16px，看着像数字从卡片下沿长出来。
         * 能出负值说明墨迹本来就比卡矮（bare 时的 0.72em 已由 fitDiscreteSize
         * 按高度反推过），平移上去不会切字。
         */
        cv.translate(0, ty);

        // ---- 时间：左上（压缩档永远是最简数字，翻页卡不在这里画）----
        float timeX = centerTime && !showDate ? (w - pTime.measureText(time)) / 2f : 0;
        /*
         * m485：记下本帧实际绘制的时间串，供 timeRightPx() 复现"画在哪"。
         *
         * <h4>为什么存字符串而不是算好的 x</h4>
         * 天气图标要在 onLayout 里按时间右缘定位，而 onLayout 可能早于/晚于
         * 本帧绘制。存字符串 + 复用同一个 pTime，任何时刻调用 timeRightPx()
         * 都能得到与绘制一致的结果；只存 x 的话，字号一变就失真。
         * 赋值是引用替换，不产生新字符串，零分配。
         */
        lastDrawnTime = time;
        cv.drawText(time, timeX, timeBase, pTime);

        // ---- 星期 / 日期 ----
        if (!bare && showDate) {
            if (stackDate) {
                /*
                 * 窄卡片/小卡：日期在时间下面一行，左对齐（大样式走 drawBigDial，不经过这）。
                 *
                 * 三种写法按**画笔实测宽度**退档（2026-11-04 四改）：压缩档的卡宽
                 * 只有一百多 dp，"11月4日 周三" 在 12sp 下就可能顶出卡外——Canvas 画字
                 * 没有 ellipsize 兜底，超出去就是被卡边硬切。放得下全角就用全角。
                 */
                String line = dateLine;
                if (pDate.measureText(line) > w) line = compactDateLine;
                if (pDate.measureText(line) > w) line = tinyDateLine;
                // 基线按**日期自己的** ascent 定：原来借的是 pWeek 的 ascent，
                // 两档字号（11sp / 12sp）不同时会差一两个像素，日期就浮了
                cv.drawText(line, 0, timeBase + dateGap - pDate.ascent(), pDate);
            } else {
                cv.drawText(week, w - pWeek.measureText(week), weekBase, pWeek);
                cv.drawText(date, w - pDate.measureText(date),
                        weekBase + Ui.dpf(c, 6) + -pDate.ascent(), pDate);
            }
        }
        cv.restoreToCount(save);
    }

    /**
     * 数字档的"墨重"：Medium 500 + 一道薄描边（2026-11-12 换实用字型后重定）。
     *
     * 旧口径是 Light(300) 骨架 + 0.0107 的描边硬补到 Regular 区间；换成系统
     * Medium 之后字重自带，描边系数降到 0.0055，只负责在亮壁纸上给白字勾一道
     * 边，不再承担"把字变粗"。再叠旧描边会糊成 Bold，1/5 的开口反而分不清。
     *
     * 为什么不在构造里设一次就完事：描边宽度要跟**最终选定的字号**走，而字号是
     * fitDiscreteSize 逐个候选量出来的（64/56/48 或按高度反推的中间值），
     * 每帧在 onDraw 里按当前字号算一次是最不容易漏的写法，代价只有一次赋值。
     *
     * 盘档使用独立反差轮廓，保留现有数字尺寸和指针层级。
     */
    private void applyInkWeight() {
        if (bigMode && !digitalTime) {
            // 盘档数字：独立反差轮廓，保留现有数字尺寸和指针层级
            pTime.setStyle(Paint.Style.FILL);
            return;
        }
        pTime.setStyle(Paint.Style.FILL_AND_STROKE);
        // ROUND：MITER 会在 1、4、7 的锐角上戳出小尖刺
        pTime.setStrokeJoin(Paint.Join.ROUND);
        pTime.setStrokeCap(Paint.Cap.ROUND);
        pTime.setStrokeWidth(pTime.getTextSize() * INK_STROKE_RATIO);
    }

    /**
     * 数字大时间（2026-11-12）：删翻页卡后的默认主样式——盘档几何上画一行
     * 实用字型大数字（字号在 applyMetrics 按盒高撑到墨迹 ≈55%、按宽收口），
     * 水平与垂直都按墨迹居中；日期由 TimeCard 的摘要行负责（showDate=false）。
     * Medium + 薄描边的墨重与数字档同源（applyInkWeight），分钟级重绘零分配。
     */
    private void drawBigTime(Canvas cv, String time) {
        pTime.getFontMetrics(timeMetrics);
        float timeBase = h / 2f + pTime.getTextSize() * CAP_RATIO / 2f;
        float timeX = (w - pTime.measureText(time)) / 2f;
        cv.drawText(time, timeX, timeBase, pTime);
    }

    /**
     * 圆角矩形表盘大样式（2026-11-03 用户参考图拍板，"表是圆角矩形"）：
     * 矩形刻度条构成表框图案（上下边竖直、左右边水平）+ 四角大号刻度
     * + 12/9/3/6 淡数字 + 大数字居中 + 白色模拟指针 + 日期在盘外下缘；
     * 顶边与音乐封面平齐。
     *
     * 参考图的军绿底色不取（跟主题走，用户拍板），只对齐结构。重绘频率
     * 是分钟级，整套刻度纯 drawRect、零对象分配，2G 红线不受影响。
     */
    /*
     * m250：本类已不再持有任何「导航卡」画笔 / 几何缓存 / 场景机字段。
     *
     * 原来这里有一整套 pNavBig / pNavMid / pNavDim / pNavNum / pNavDisc* /
     * pNavCore* / pNavPill* / pLane* / navFadeFrom / navFadeTo 画笔，加 navBands、
     * navFadeAt、sceneBmp、sceneCanvas、pSceneGhost、navCompact、navMinuteKey 等
     * 状态字段，以及把它们初始化出来的 ensureNavPaints()。导航卡整段绘制搬去
     * NavPanelView 之后（m250），这些成员在时钟里已经没有任何读取者，留着就是
     * 每个时钟实例白占几十个 Paint 对象 —— 车机 2G 内存下这笔账不划算，故整段删除。
     *
     * 删掉而不是注释掉：注释掉的死代码同样要人维护同步，比删干净更糟。这里只留
     * 这一行路标，说明那些符号去哪了（NavPanelView 有同名同义的私有字段）。
     */
    private void drawBigDial(Canvas cv, String time, String date, int hh, int mm) {
        Context c = getContext();
        float cx = w / 2f;
        // time 已按分钟缓存成无冒号四位数，拖动重画不再重复创建同一字符串。

        /*
         * 扁表盘（宽吃满卡宽、高取宽的 64%）：**在盘自己的块里垂直居中**。
         *
         * 盘只使用本地坐标。TimeCard固定时钟和盘下摘要的位置，不再通过延迟读取
         * 另一张卡的封面坐标来补移整组，避免白条拖动时出现第二次位置修正。
         */
        float halfW = dialHalfW(c, w);
        float halfH = Math.min(halfW * DIAL_ASPECT, (h - Ui.dpf(c, 8f)) / 2f);
        halfH = Math.max(halfH, Ui.dpf(c, 24f));
        float cy = h / 2f;

        /*
         * ---- 刻度：圆头短划，沿圆角矩形周长均布，**朝圆心放射** ----
         *
         * 2026-11-03 晚第四次照参考图重做（用户「重新模仿」，绿盘那张）：
         *
         * 上一版是"方角矩形、方向垂直于所在的边、四角一根 45° 大斜齿"。放大
         * 参考图逐根对照后，三处都不对：
         *   · 参考图的刻度是**圆头短划**（胶囊），不是方角矩形；
         *   · 方向不是垂直——顶边中间是竖直的，越往两边越斜，到角上恰好 45°，
         *     整圈像扇骨。这正是"朝圆心放射"的几何特征（垂直模型在直边上
         *     永远是 0°，做不出这个渐变）；
         *   · 四角没有单独一根"大号斜齿"——角上的斜划就是普通刻度，只是放射
         *     到那儿自然斜过来了。
         *
         * 位置按路径长度均布（不是按角度）：圆角矩形的直边比角弧长得多，
         * 按角度均布会让直边上疏密不均。起点对齐**顶边正中**（12 点方向），
         * 这样长刻度正好落在 12 上，往下每 5 格一根长的（3/6/9 附近的强调）。
         *
         * 拖动时父布局也会触发重绘，刻度端点按尺寸缓存，不能只按分钟刷新估算成本。
         */
        float cr = Math.min(Ui.dpf(c, 30f), halfH * 0.42f);          // 圆角
        /*
         * 尺寸照参考图实测出来的比例给（绿盘：盘高 186px 上，齿宽 3px、
         * 齿长 10px、齿距 11.6px）：
         *   齿宽 = halfH × 0.028、齿长 = halfH × 0.105、齿距 = halfH × 0.125
         * 上一版齿宽只有 0.0125、齿长 0.082，装上机看就是"撒了一把极淡的渣"，
         * 完全读不出参考图那种"一圈实心短划"的质感。
         */
        float baseLen = clamp(halfH * 0.105f, Ui.dpf(c, 5.5f), Ui.dpf(c, 15f));
        float majorLen = baseLen * 1.70f;
        float thin = clamp(halfH * 0.021f, Ui.dpf(c, 1.1f), Ui.dpf(c, 2.7f));
        float majorThin = thin * 1.35f;
        pTickMinor.setStrokeWidth(thin);
        pTickMajor.setStrokeWidth(majorThin);

        ensureDialTicks(c, cx, cy, halfW, halfH, cr, baseLen, majorLen);
        for (int i = 0; i < dialTickCount; i++) {
            int at = i * 4;
            cv.drawLine(dialTicks[at], dialTicks[at + 1], dialTicks[at + 2], dialTicks[at + 3],
                    dialTickMajor[i] ? pTickMajor : pTickMinor);
        }

        // ---- 12 / 9 / 3 / 6 淡数字：贴着刻度带内侧，字号跟着盘缩 ----
        pTickNum.setTextSize(clamp(halfH * 0.19f, Ui.sp(c, 9f), Ui.sp(c, 15f)));
        pTickNum.getFontMetrics(tickMetrics);
        Paint.FontMetrics nf = tickMetrics;
        float nMid = -(nf.ascent + nf.descent) / 2f;
        float nHalf = (nf.descent - nf.ascent) / 2f;
        // 内缩 = 齿带深度 + 半个字高，数字正好落在齿的下方，不把齿打断
        // 内缩按**长齿**算：12/6 位置上那根是 majorLen（baseLen×1.7），
        // 按普通齿算会让数字正好骑在长齿尖上（实测 12 被长齿切一半）。
        float nInset = majorLen + nHalf + Ui.dpf(c, 2.5f);
        cv.drawText("12", cx, cy - halfH + nInset + nMid, pTickNum);
        // m746：删除底部「6」，把位置让给表盘内下半区的日历+天气行，排版更舒展。
        cv.drawText("3", cx + halfW - nInset, cy + nMid, pTickNum);
        cv.drawText("9", cx - halfW + nInset, cy + nMid, pTickNum);

        // ---- 大数字：小时/分钟分组绘制，间隔增加（m50 用户要求）----
        // 原来是整串 "0033" 一口气画完，小时和分钟挤在一起没有呼吸感；
        // 现在拆成两组分开定位，中间留一段呼吸间隔。字号由 applyMetrics 统一
        // 缩小（bigMode 分支 0.55→0.45），两组间距按字高的 18% 铺开。
        pTime.getFontMetrics(timeMetrics);
        Paint.FontMetrics tfm = timeMetrics;
        float timeBase = cy - (tfm.ascent + tfm.descent) / 2f;
        // dialTimeText 恒为 4 位（hour + minute 各两位），按前 2 / 后 2 分组
        String hourPart = time.substring(0, Math.min(2, time.length()));
        String minPart = time.length() > 2 ? time.substring(2) : "";
        float dialGap = pTime.getTextSize() * 0.18f;
        float hourTextW = pTime.measureText(hourPart);
        float minTextW = pTime.measureText(minPart);
        float dialStartX = cx - (hourTextW + dialGap + minTextW) / 2f;
        cv.drawText(hourPart, dialStartX, timeBase, pTime);
        cv.drawText(minPart, dialStartX + hourTextW + dialGap, timeBase, pTime);

        /*
         * ---- 模拟指针：两根圆头细针 + 中心圆头 ----
         *
         * m25（2026-11-12 用户「表盘时钟指针取消加粗」）：撤销此前按参考图
         * 放宽的粗短针（盘高 10%，clamp 3.6~17dp），回到细针档——盘高 5%、
         * clamp 2.6~9dp，数字大时间档上叠的指针不再盖过数字笔画。颜色/透明度
         * 的层次（指针 > 时间 > 刻度）不受影响，中心圆点与尾段随 hourW 联动。
         * 参考图粗针的历史口径：3dp 细线 + 小圆点的原版曾被评为"像示意图"，
         * 本轮回细但保底 2.6dp，兼顾两种观感。
         */
        float hourW = clamp(halfH * 0.050f, Ui.dpf(c, 2.6f), Ui.dpf(c, 9f));
        float minW = hourW * 0.86f;
        pHandHour.setStrokeWidth(hourW);
        pHandMin.setStrokeWidth(minW);
        float hourLen = halfH * 0.52f;
        float handMinLen = halfH * 0.92f;
        double hourA = Math.toRadians((hh % 12) * 30 + mm * 0.5f - 90);
        double minA = Math.toRadians(mm * 6 - 90);
        float tail = hourW * 1.05f;
        pDialOutline.setStrokeCap(Paint.Cap.ROUND);
        pDialOutline.setColor(dialOutlineColor);
        pDialOutline.setStrokeWidth(Ui.dpf(c, 1f));
        cv.drawLine(cx - (float) Math.cos(hourA) * tail,
                cy - (float) Math.sin(hourA) * tail,
                cx + (float) Math.cos(hourA) * hourLen,
                cy + (float) Math.sin(hourA) * hourLen, pDialOutline);
        pDialOutline.setStrokeWidth(Ui.dpf(c, 1f));
        cv.drawLine(cx - (float) Math.cos(minA) * tail,
                cy - (float) Math.sin(minA) * tail,
                cx + (float) Math.cos(minA) * handMinLen,
                cy + (float) Math.sin(minA) * handMinLen, pDialOutline);
        cv.drawLine(cx - (float) Math.cos(hourA) * tail,
                cy - (float) Math.sin(hourA) * tail,
                cx + (float) Math.cos(hourA) * hourLen,
                cy + (float) Math.sin(hourA) * hourLen, pHandHour);
        cv.drawLine(cx - (float) Math.cos(minA) * tail,
                cy - (float) Math.sin(minA) * tail,
                cx + (float) Math.cos(minA) * handMinLen,
                cy + (float) Math.sin(minA) * handMinLen, pHandMin);
        // 中心：参考图是两根针叠出来的一坨圆角方块，不是小圆点
        cv.drawCircle(cx, cy, hourW * 0.62f, pHandDot);

        /*
         * 日期不再画在这里（2026-11-04 用户需求"拉大后日期天气排在钟表下方"）：
         * 日期挪进 TimeCard 盘下方的"日期+天气"行。pDate/dfm 保留给常规排法。
         */
    }

    private void ensureDialTicks(Context c, float cx, float cy, float halfW, float halfH,
                                 float cr, float baseLen, float majorLen) {
        float density = Ui.dpf(c, 1);
        if (dialGeometryW == w && dialGeometryH == h && dialGeometryDensity == density) return;
        dialGeometryW = w;
        dialGeometryH = h;
        dialGeometryDensity = density;
        dialTickCount = 0;
        dialRing.rewind();
        dialRing.addRoundRect(cx - halfW, cy - halfH, cx + halfW, cy + halfH,
                cr, cr, Path.Direction.CW);
        dialMeasure.setPath(dialRing, false);
        float total = dialMeasure.getLength();
        if (total <= 0) return;
        // 齿距按盘高定：参考图 1.82:1 的盘上齿距 ≈ 盘高 6%，平盘上按同一个
        // 绝对量铺就太稀，所以按 halfH 取比例再夹住，盘形变了密度不变。
        /*
         * 齿距 = halfH × 0.22（参考图上边直段 19 根倒推）。上一版 0.125 密了
         * 一倍多，一圈排了 60 多根，读起来像"锯齿边"而不是"刻度"。
         */
        float step = clamp(halfH * 0.22f, Ui.dpf(c, 11f), Ui.dpf(c, 26f));
        int n = Math.max(48, Math.min(120, Math.round(total / step)));
        float slot = total / n;
        float s0 = halfW - cr;      // 顶边正中（12 点）在路径上的位置
        float[] pos = dialPosition;
        for (int i = 0; i < n; i++) {
            float s = s0 + i * slot;
            s = s - total * (float) Math.floor(s / total);
            dialMeasure.getPosTan(s, pos, null);
            float dx = cx - pos[0];
            float dy = cy - pos[1];
            float d = (float) Math.hypot(dx, dy);
            if (d < 1f) continue;
            /*
             * 长短不按"每五格一根"（路径长度和钟面角度不成正比，长齿会落在
             * 莫名其妙的位置），按**归一化坐标**判定：
             *   · 贴近某条边的中点（|dxn| 或 |dyn| 很小）→ 正对 12 / 6 / 9 / 3；
             *   · 两个方向都贴边（|dxn|、|dyn| 都大）→ 在圆角上，也就是四角。
             * 这两处发长齿，其余短齿 —— 与参考图"12 上下一根长的、四个角
             * 各一根长的"完全对应。
             */
            float dxn = Math.abs(pos[0] - cx) / halfW;
            float dyn = Math.abs(pos[1] - cy) / halfH;
            boolean major = (dxn > 0.74f && dyn > 0.74f) || dxn < 0.09f || dyn < 0.09f;
            float len = major ? majorLen : baseLen;
            int at = dialTickCount * 4;
            dialTicks[at] = pos[0];
            dialTicks[at + 1] = pos[1];
            dialTicks[at + 2] = pos[0] + dx / d * len;
            dialTicks[at + 3] = pos[1] + dy / d * len;
            dialTickMajor[dialTickCount++] = major;
        }
    }

    /**
     * 数字档：从大到小挑第一个「宽度和高度都装得下」的字号（2026-11-04 七改）。
     *
     * 两个约束都要量实：细体 + textScaleX 0.66 之后，"00:00" 的实际宽度跟字号
     * 不成整数比，按公式估就会在窄卡上溢出；高度这边要连日期那一行一起算，
     * 否则选中的字号会把日期顶出卡外（以前是靠 onDraw 里的 bare 兜底，视觉上
     * 就是"日期突然消失"，不如一开始就选小一号）。
     *
     * 只在尺寸变化时跑，三次 setTextSize + measureText，不进每帧路径。
     */
    /**
     * 数字档：从大到小挑第一个「高度装得下」的字号。
     *
     * <h3>m302：宽度不再是挑档依据</h3>
     *
     * 用户「左右移动小白条调整地图和组件的比例时，时间小卡片和导航卡片会有布局改变」，
     * 并选定「彻底不缩放：卡片只变宽窄，字号和内部布局完全不动」。
     *
     * 旧判据是 `needW <= nw && timeH + dateH <= nh` —— 宽度一支一旦不满足就降到
     * 下一档。白条一拖、卡片变窄，时间就从 64sp 掉到 56sp、再掉到 48sp，这就是
     * 用户看到的"拖一下布局变了"。
     *
     * 现在只按高度挑档。宽度不足不在挑档阶段处理，交给绘制侧：
     * "00:00" 在极窄卡上会两端被裁，但字号稳定。这是用户明确选择的取舍 ——
     * 字号忽大忽小比"窄卡上数字被裁"更难受。
     *
     * 高度这边仍要连日期那一行一起算，否则选中的字号会把日期顶出卡外
     * （以前是靠 onDraw 里的 bare 兜底，视觉上就是"日期突然消失"）。
     *
     * 只在尺寸变化时跑，三次 setTextSize + measureText，不进每帧路径。
     */
    private float fitDiscreteSize(Context c, int nw, int nh) {
        /*
         * m356（用户「时间行不再缩小 / 间距过大 / 紧贴后仍不缩小」）：
         * 小卡档字号按盒高**连续**填满，不再只在 64/56/48sp 三档里跳。
         *
         * 为什么要新增这一支而不是改三档：m355 时钟盒封顶 60dp 后，盒高在
         * 34~60dp 之间连续变化，三档口径下 46dp 以上就锁死 64sp，用户看到
         * 的就是「拖卡片时间不变」。改成按盒高连续反推、上下限夹住，时间就
         * 随卡片连续缩小，够高（盒≥满档所需）时停在 64sp 不再变大。
         *
         * <pre>
         *   full  = 64sp, need = -ascent(full) ≈ 0.927em
         *   inkBox = nh - 8dp          （8dp 贴顶，与 TimeCard 的 topInset 对齐）
         *   size  = clamp(inkBox × full / need, 22sp, full)
         * </pre>
         *
         * 减 8dp 贴顶是关键：时钟盒底部不能再留死空气，否则「紧贴后仍不缩小」
         * —— 墨迹填满 inkBox 后底边正好压在盒底，日期 gap 才是真实间距。
         * 只用高度，不含宽度（m302 纪律：宽度不参与字号）；只有一次
         * setTextSize + ascent 读取，不进每帧路径。
         */
        /*
         * m462（用户给了参考图「样式三改为如图」）：小卡档**取消折半**，
         * 改为按时钟盒高连续填满。
         *
         * <h4>m368 的折半为什么不再适用</h4>
         *
         * 0.5 倍（64→32sp）针对的是旧版式：那时时间只占卡宽 0.68 的左上角
         * 一小块，右边留给天气图标、下方留给贴在卡底的日期 —— 大字会把
         * 三件套挤散。参考图的版式完全不同：
         *
         * <pre>
         *   [天气] 晴/25°        ← 顶部一行
         *   21:07        05/28   ← 时间是主视觉，占左侧大半
         *                周三
         * </pre>
         *
         * 时间本来就要大，折半与参考图直接冲突。已与用户确认取消。
         *
         * <h4>为什么复用 fillBox 的算法</h4>
         *
         * 与数字档（DIGITAL）同一套：按可用盒高反解字号，让墨迹填满盒子。
         * 好处是拖动卡片时时间连续缩放（不再只有位移），且与数字档观感一致。
         * 时钟盒高度已由 TimeCardSizing 按卡高 70% 给出（MINI_CLOCK_CAP_RATIO），
         * 这里不再二次封顶。
         */
        if (miniCard) {
            dateSp = DATE_SP[0];
            pDate.setTextSize(Ui.sp(c, dateSp));
            /*
             * m466：样式三时间缩小——满档从 64sp 降到 48sp（用户选定），
             * 真源放 TimeCardSizing.MINI_TIME_MAX_SP，与 miniInkMidPx 共用，
             * 避免日期居中位置还按旧的 64sp 墨迹算而错位。
             * 拖动时仍按盒高连续缩放（fit 分支不变），只收紧上限。
             */
            float full = Ui.sp(c, TimeCardSizing.MINI_TIME_MAX_SP);
            pTime.setTextSize(full);
            float need = -pTime.ascent();
            float inkBox = Math.max(1f, nh - Ui.dpf(c, 8f));
            float fit = need > 0f ? inkBox * full / need : full;
            return Math.max(Ui.sp(c, 22f), Math.min(full, fit));
        }
        /*
         * m464（用户「数字时间不再缩小」，选定「彻底锁 64sp」）：
         *
         * <h4>改前为什么会缩</h4>
         *
         * fillBox 原来按盒高反解字号，末尾 `min(full, fit)` 是回退：盒高低于
         * 约 116.7px（= need≈102.7px + 8dp 呼吸）时字号从 64sp 往下掉 ——
         * 实测卡高 112px 时掉到 61.1sp，114px 时 62.3sp，116px 时 63.6sp。
         * 用户拖卡变矮看到的就是这几 sp 的连续缩小。
         *
         * <h4>为什么可以直接锁满档</h4>
         *
         * ① 用户明确选「彻底锁 64sp」，接受极矮卡宁可裁也不缩。
         * ② 整卡有硬门槛 MIN_HEIGHT_DP=64dp：低于它 compute 直接判整卡不可见，
         *    所以 fillBox 只在 ≥64dp（真机 112px）的卡上跑，64sp 的字在那里
         *    就算略超盒（约 3.5px）也是被用户接受的取舍。
         * ③ 常见拖动区间（卡高 ≥118px）本来就是满档，锁死不改变正常观感。
         *
         * 只锁样式一（DIGITAL，走 fillBox）。样式三（MINI）走上面的 miniCard
         * 分支，m462 刚定为「按盒高填满」，这次不动它；表盘档走 drawBigDial
         * 自己的口径，也不受影响。
         */
        if (fillBox) {
            // 样式一字号策略的唯一真源在纯 Java 层（离线断言也验它），
            // 绘制层只做 sp→px 换算，不在这里重写规则。
            return Ui.sp(c, cn.aomcarfiled.data.TimeCardSizing
                    .digitalFontSizeSp(nh, c.getResources().getDisplayMetrics().density));
        }
        /*
         * m349（用户「小卡模式只有时间和天气图标，要保持居中且不再缩小」）：
         * 小卡档锁满档字号，不再按高度往下掉 56/48。
         *
         * 原实现三档 64/56/48 是按"时间 + 日期行都装得下"挑的 —— 64sp 需要
         * 约 80dp 净高。小卡档现在**不画日期行**（见 TimeCardSizing.MINI_MAX_HEIGHT_DP），
         * 所以 64sp 只需 59dp，44dp 以上都有机会装下。
         *
         * 但仍要防"卡实在太矮"：净高小于 59dp 时 64sp 会上下切掉，这时才允许
         * 回落到连续缩（不是回落到 56/48 档 —— 那两档存在的意义是给日期腾地方，
         * 没有日期就不需要）。
         */
        if (lockFullSize) {
            float full = Ui.sp(c, TIME_SP[0]);
            pTime.setTextSize(full);
            dateSp = DATE_SP[0];
            pDate.setTextSize(Ui.sp(c, dateSp));
            float need = -pTime.ascent();
            if (need <= nh) return full;
            // 太矮：按高度反推，下限 24sp（与原三级兜底一致）
            float fit2 = nh * full / Math.max(1f, need);
            return Math.max(Ui.sp(c, 24f), fit2);
        }
        float gap = Ui.dpf(c, microMode ? 1.5f : 4f);
        for (int i = 0; i < TIME_SP.length; i++) {
            float ts = Ui.sp(c, TIME_SP[i]);
            pTime.setTextSize(ts);
            /*
             * 高度必须按**基线到字体框顶**（-ascent）算，不能按墨迹高（×0.72）：
             * onDraw 里判"放不放得下"用的是 usedBottom（timeBase + 日期行），
             * timeBase 就是 -ascent。两处口径不一致时，这里以为放得下、那边把
             * 日期判成 bare 撤掉 —— 实测就是"加了按钮之后日期凭空消失"。
             */
            float timeH = -pTime.ascent();
            float dateH = 0f;
            if (showDate) {
                pDate.setTextSize(Ui.sp(c, DATE_SP[i]));
                dateH = (pDate.descent() - pDate.ascent()) + gap;
            }
            if (timeH + dateH <= nh) {
                dateSp = DATE_SP[i];
                return ts;
            }
        }
        /*
         * 三级都装不下（条档被拖到 40dp 净高那条极限卡）：取最小档，日期交给
         * onDraw 的 bare 判定撤掉。
         *
         * 但**最小档也可能比卡片还高** —— 48sp 的 -ascent ≈ 75px，而净高只剩
         * 71px，装上机就是数字上下各被切掉一条。用户原话「不要过度缩放元素」
         * 说的是正常拖动区间，到了这一档再死守三档就等于把字切坏。这里补一刀
         * 连续缩：只按"高度刚好装下"反推，取不到三档的整数就让它落在中间。
         */
        dateSp = DATE_SP[DATE_SP.length - 1];
        pDate.setTextSize(Ui.sp(c, dateSp));
        float base = Ui.sp(c, TIME_SP[TIME_SP.length - 1]);
        pTime.setTextSize(base);
        float byH = nh * base / Math.max(1f, -pTime.ascent());
        /*
         * m302：这一支的 byW 也去掉了。它只在"卡已经矮到三档都装不下"时触发，
         * 那时白条怎么拖都不该改变字号 —— 只按高度收。
         */
        float fit = Math.min(base, byH);
        return Math.max(Ui.sp(c, 24f), fit);
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    /**
     * 大表盘半宽（相对组件自身宽度）。
     *
     * 2026-11-03 用户要求「刻度离卡片两边的距离再小一点」：组件内留白从 8dp
     * 收到 2dp —— 卡片壳（WidgetHost）本身还有 16dp 内边距，加起来刻度外端
     * 离卡片边缘约 18dp，盘面几乎撑满卡片，接近参考图那种"刻度就是卡片
     * 边框"的关系。
     *
     * 宽度只保留这一个出口：onSizeChanged 算字号、drawBigDial 算盘面都从
     * 这里取。两处各算一次的老毛病是"字号按宽盘算、实际盘变窄"，数字直接
     * 溢出盘外（3s 节记过一次）。
     */
    private static float dialHalfW(Context c, int nw) {
        return Math.max(Ui.dpf(c, 40f),
                (nw - Ui.dpf(c, DIAL_MARGIN_X_DP) * 2f) / 2f);
    }
}
