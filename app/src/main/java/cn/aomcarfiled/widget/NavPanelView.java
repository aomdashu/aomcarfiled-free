package cn.aomcarfiled.widget;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;

import cn.aomcarfiled.data.NavCardBands;
import cn.aomcarfiled.data.NavCardStore;
import cn.aomcarfiled.data.NightMode;
import cn.aomcarfiled.ui.Ui;

/**
 * m250：独立导航卡（需求「导航卡是独立 Widget，拥有自己的 View、绘制、数据更新
 * 和生命周期」）。
 *
 * <h3>为什么必须单独成 View</h3>
 * 之前导航卡是 {@code ClockWidget} 在**自己的 Canvas 上**画的，等于寄生在时间卡
 * 内部 —— 要显示导航，时间卡先得让出那块地，两者绑死。用户这轮把关系掰开了：
 * 「不再嵌入时间卡片内部」「时间卡保留原有时钟/日期/天气」「导航卡显示在时间卡
 * 上方」。搬到独立 View 之后几何由父布局（NavigationLayoutPolicy）统一算，时间卡
 * 完全不知道导航卡的存在。
 *
 * <h3>绘制代码的来源（这不是重写，是搬家）</h3>
 * 版式连同 m84~m141 十几轮调参，全部从 {@code ClockWidget.drawNavCard} 原样
 * 迁来：上段「转向箭头 + 距离 + 下一道路名 + 读秒圈」，中段「车道条 + 当前道路
 * 胶囊 + 全程剩余 + 还有 N 个」。像素口径一个字没改，只把「读 ClockWidget 字段」
 * 换成「读本类字段」。
 *
 * <h3>m300：单行三列</h3>
 *
 * 用户「删除导航卡片箭头下的胶囊地点和分隔线，将红路灯下的距离提示移动到
 * 路标文本下排成三段式，左边大箭头，适当放大红绿灯」。于是：
 *
 * <pre>
 *   [ 转向箭头 ]   [ 39米 锡拉胡同 ]   [ 红绿灯读秒圈 ]
 *                  [ 2.5公里       ]
 * </pre>
 *
 * 三条信息（转向距离 / 下一道路名 / 全程剩余）竖排在中间一列，箭头在左、读秒圈
 * 在右，中间不再有分隔线与当前道路胶囊。
 *
 * <h3>m354：删除车道提示一行</h3>
 *
 * 用户「删除导航卡片下的路标功能和素材」。车道条（下段满宽的车道箭头行）、
 * 它的图集 {@code assets/nav/lane_atlas.webp} 与 {@code LaneIcons} 一起删除；
 * 现在整张卡只有上面那一条三列内容区，上段吃满整卡，不再为下段留白。
 *
 * <h3>m299：下段「当前时间 + 预计到达」已删除</h3>
 *
 * 桌面上本来就有时间卡，时刻就在同一屏里、字更大也更准；导航卡再写一遍是同一
 * 信息占两块地方，预计到达对短途通勤也没有决策价值。删掉之后腾出的高度按原比例
 * 还给上段与中段（见 {@code NavCardBands.HEAD_SHARE}），两段各自放大约 32%。
 *
 * 同时删掉 {@code clockText()} 与它的 {@code Calendar}/{@code minuteKey} 缓存 ——
 * 时间不再绘制，这套每分钟刷一次的缓存就是纯死代码。
 *
 * <h3>灯态渐变画笔为什么要 6 支</h3>
 * 原实现用 {@code navFadeFrom[3] / navFadeTo[3]} 两组独立画笔做 400ms 交叉淡化。
 * 这里保持同样的结构：**每层每侧一支**。共用一支会互相改 alpha，淡出与淡入的
 * 强度被同一份 255 额度平分，颜色会发灰。
 *
 * <h3>数据与刷新</h3>
 * 只读 {@link NavCardStore}，不新建广播接收器、不改它的字段合并与过期处理
 * （需求「保留现有导航数据接收/字段合并/状态判断/过期处理逻辑」）。数据变了
 * **只 invalidate 本 View**，绝不 requestLayout、绝不重建桌面（验收第 6 项）。
 *
 * <h3>零分配</h3>
 * onDraw 不 new：Paint 构造期建好，矩形复用 {@link #workRect}，读秒与时间字符串
 * 只在值变化时拼。车机 2G 内存，每帧几十个临时对象顶不住。
 */
public final class NavPanelView extends View {

    /** 灯态交叉淡化时长（m86 的 400ms，与原口径一致）。 */
    private static final long NAV_FADE_MS = 400L;
    /**
     * m568：红绿灯环的内圈半径比例。环厚 = 外圈×(1−本值)：
     * 0.76 → 环厚 24%，小尺寸车机上描边显得过粗、边缘适配易糊；
     * 0.84 → 环厚 16%，读秒圈更纤细，数字区更大。只动观感，不改几何/数据。
     */
    private static final float NAV_CORE_R = 0.84f;
    // m569：提升为 public 供布局缩略图的红绿灯徽章复用，保证同一颗红绿灯
    // 在导航卡与布局预览里是同一组颜色（用户要求跨场景颜色分工一致）。
    public static final int NAV_C_RED = 0xFFEF4139;
    public static final int NAV_C_GREEN = 0xFF10CF6B;
    public static final int NAV_C_YELLOW = 0xFFF6C02B;
    private static final int NAV_CORE_RED = 0xFFA52C29;
    private static final int NAV_CORE_GREEN = 0xFF088E4A;
    private static final int NAV_CORE_YELLOW = 0xFF8A6410;
    /** 大写字高比例：拉丁大写墨高，用来算文本块的墨迹高。 */
    private static final float CAP_RATIO = 0.72f;

    private Paint pBig, pDim, pNum, pUnit, pDash;
    /**
     * m306：路名与全程剩余各用一支独立画笔。
     *
     * 用户要求「道路名称字号适中，增强文字辨识度」「剩余路程降低字号和对比度」——
     * 两者原来是同一支 pDim（0.62 alpha 弱化色），共用一个颜色就做不出层级：
     * 改深了剩余路程太抢眼，改浅了路名又读不清。
     *
     * pMid  = 实色（Ui.TEXT），画路名；
     * pRoute = 更淡（0.55 alpha），画全程剩余。
     * 两者字号也不同（roadSize > routeSize），所以必须分开持有字号。
     */
    private Paint pMid, pRoute;
    private final Paint.FontMetrics fmMid = new Paint.FontMetrics();
    private final Paint.FontMetrics fmRoute = new Paint.FontMetrics();
    /**
     * m312（用户「主要要导航箭头右边的三条文本，给道路增加胶囊图形」）：
     * 路名胶囊的底 + 描边。
     *
     * <h4>为什么要胶囊，而不是继续只调颜色</h4>
     *
     * 三行文本里「39 米」「锡拉胡同」「2.5 公里」原本**只有字，没有容器**。
     * 前两行是"这条路的即时信息"，第三行是"整段路还剩多少"—— 语义上不同层，
     * 但视觉上用同一种裸文字排下来，读者分不出哪一行是这一段的主角。
     *
     * 用户截图给的方案是对的：**给路名一个胶囊底**，它就成了一张"标签"，
     * 与上下两行裸文字自动分层，而且不需要改字号/行距（"大体布局保持不变"）。
     *
     * <h4>为什么颜色取 GardenTone.cardHi 的提亮版而不是写死</h4>
     *
     * 胶囊必须同时在日间（浅色卡面）和夜间（近黑卡面）上"比卡面亮一档"。
     * 写死一个灰值会在其中一种昼夜下消失。GardenTone.cardHi 本来就是
     * 「卡面高亮档」（WidgetHost/控制中心都用它），在它上面再叠一层白，
     * 就能在两种昼夜下都保持"比卡面亮一点"的相对关系。
     */
    private Paint pRoadPill, pRoadPillEdge;
    /** 胶囊矩形，与 workRect / cardRect 分开（那两个在绘制中有别的用途）。 */
    private final android.graphics.RectF pillRect = new android.graphics.RectF();
    private Paint pIconNight, pIconDay;
    private Paint pCoreRed, pCoreGreen, pCoreYellow;
    private Paint pDiscRed, pDiscGreen, pDiscYellow;
    /**
     * m276 用户「导航卡片当前不是卡片形态」。
     *
     * 导航卡是唯一**不经过 WidgetHost** 的卡片（它挂在 gridWrap 上直接叠放，
     * 见 HomeActivity 的 navPanel），而圆角底 + 描边一直由 WidgetHost 提供
     * （{@code CARD_TOP→CARD_BOTTOM} 渐变 + {@code Ui.RADIUS_DP} + GardenTone.edge）。
     * 结果就是：时钟卡、音乐卡都有卡面，导航卡只有文字与分隔线裸浮在壁纸上。
     *
     * 这里按 WidgetHost 同一套口径自绘一层：先画圆角矩形填底，再描边，
     * 之后才是原有内容。颜色全部走 GardenTone（昼夜跟随），不写死。
     */
    /**
     * m396：只留 pCardFill。pCardEdge 随「移除卡片一圈白线」一起删掉 ——
     * 描边不再画，留着 Paint 就是每帧一次无意义的持有。
     */
    private Paint pCardFill;
    /*
     * m631：负一屏那张卡的「紧凑三段式」专用画笔 —— 左箭头 / 中间车速 / 右边灯圈。
     *
     * 为什么另建两支而不是复用 pBig：pBig 是给「39米」那种带单位拆分的距离串用的，
     * 字号由三行文本的排版算出来；车速只有一个数字 + 一个 km/h，字号只跟卡高走，
     * 共用一支会让两处互相覆盖 textSize（onDraw 里已经踩过这种坑）。
     */
    private Paint pSpeedFig, pSpeedUnit;
    /** m636：巡航卡三灯里「本车不走 / 无数据」的那两组，只画中性环。 */
    private Paint pLightIdle;

    /**
     * m677：车道条画笔。推荐车道亮蓝底白箭头、非推荐淡底淡蓝箭头，
     * 与历史 ClockWidget 车道条同口径；构造期定型、onDraw 零分配。
     */
    private Paint pLaneBgAdvised, pLaneBgPlain, pLaneIconAdvised, pLaneIconPlain;
    private final android.graphics.RectF laneRect = new android.graphics.RectF();
    /** demo 开关下的固定示例车道（构造期常量，onDraw 零分配）。 */
    private static final int[] DEMO_LANES = {1, 2, 2, 4};

    /** m631：三段式（负一屏用）；主页那张卡保持原样，默认 false。 */
    private boolean threePane;
    /** 卡片底 + 描边的圆角矩形，与 workRect 分开以免被内容绘制覆盖。 */
    private final android.graphics.RectF cardRect = new android.graphics.RectF();
    /**
     * m631（用户「负一屏导航卡片为左箭头，中间车速，右边红绿灯」）：切成三段式。
     *
     * <p>为什么做成开关而不是新写一个 View：箭头（{@code NavTurnArrows} 的素材格）
     * 与红绿灯圈（双层盘 + 读秒）都是同一套绘制，复制一份出去等于给自己留两处会
     * 各自漂移的实现。主页不调这个方法，行为逐像素不变。
     *
     * <p>**不复用既有的 compact**：那个字段是槽位档位（「紧凑档 = 中段整条不画」），
     * 与本需求的三段式是两件事，混用一个开关会让主页的紧凑档也突然变形。
     */
    public void setThreePane(boolean on) {
        if (threePane == on) return;
        threePane = on;
        invalidate();
    }

    public boolean isThreePane() {
        return threePane;
    }

    /** m276：卡面透明度（0..1），由宿主通过 {@link #setPlateAlpha} 传入。 */
    private float plateAlpha = 1f;
    /** 渐变专用：淡出 3 层 + 淡入 3 层，各自独立，互不改 alpha。 */
    private final Paint[] fadeFrom = new Paint[3];
    private final Paint[] fadeTo = new Paint[3];

    private final RectF workRect = new RectF();
    private final Paint.FontMetrics fmBig = new Paint.FontMetrics();
    private final Paint.FontMetrics fmUnit = new Paint.FontMetrics();
    private final Paint.FontMetrics fmNum = new Paint.FontMetrics();
    private final NavCardBands.Result bands = new NavCardBands.Result();

    private boolean paintsReady;
    private boolean compact;
    private int w, h;

    private int fadeFromState = -1;
    private int fadeToState = -1;
    private long fadeAt = 0L;
    private int numValue = Integer.MIN_VALUE;
    private String numTextCache = "";

    /**
     * m350：三行文本块的竖直排版结果（复用，不在 onDraw 里 new）。
     * 计算逻辑在 data/NavTextBlock，这里只持有结果。
     */
    /** m373：右侧单元（红绿灯 + 公里行）的竖直定位（复用，不在 onDraw 里 new）。 */
    private final cn.aomcarfiled.data.NavTextBlock.RingUnit ringUnit =
            new cn.aomcarfiled.data.NavTextBlock.RingUnit();

    private final cn.aomcarfiled.data.NavTextBlock.Result navText =
            new cn.aomcarfiled.data.NavTextBlock.Result();

    public NavPanelView(Context c) {
        super(c);
        setWillNotDraw(false);
    }

    /** 布局策略算出来的档位：true = 紧凑（中段整条不画）。 */
    public void setCompact(boolean on) {
        if (compact == on) return;
        compact = on;
        invalidate();
    }

    /**
     * m276：卡面透明度，与 WidgetHost.setPlateAlpha 同语义（0..1）。
     *
     * 宿主在 onResume / 设置变更时传入 styleAlphaFor("nav")，让导航卡
     * 跟其它卡一起淡出，而不是永远是实心块。
     */
    public void setPlateAlpha(float alpha) {
        float a = Math.max(0f, Math.min(1f, alpha));
        if (Math.abs(a - plateAlpha) < 0.001f) return;
        plateAlpha = a;
        invalidate();
    }

    public boolean isCompact() {
        return compact;
    }

    @Override
    protected void onSizeChanged(int nw, int nh, int ow, int oh) {
        super.onSizeChanged(nw, nh, ow, oh);
        w = nw;
        h = nh;
    }

    /** m631：卡面（底色 + 组件透明度）。抽出来给三段式与主页两种布局共用一份。 */
    private void drawPlate(Canvas cv, Context c) {
        float cardR = Ui.dpf(c, Ui.RADIUS_DP);
        cardRect.set(0, 0, w, h);
        float a = plateAlpha;
        pCardFill.setShader(new android.graphics.LinearGradient(
                0, 0, 0, h,
                cn.aomcarfiled.garden.GardenTone.card(c),
                cn.aomcarfiled.garden.GardenTone.cardHi(c),
                android.graphics.Shader.TileMode.CLAMP));
        pCardFill.setAlpha(Math.round(255 * Math.max(0f, Math.min(1f, a))));
        cv.drawRoundRect(cardRect, cardR, cardR, pCardFill);
        pCardFill.setShader(null);
    }

    /**
     * m631（用户「负一屏导航卡片为左箭头，中间车速，右边红绿灯」）：三段式布局。
     *
     * <p>三块各占一列、纵向居中，列宽按「可用宽 - 两道缝」均分后再按内容收缩：
     * 左列放箭头（矢量素材，走 NavTurnArrows 与主页同一份）、中列放车速大字 + km/h、
     * 右列放红绿灯双层盘与读秒。灯态判据与主页完全一致（visibleLightAt /
     * countdownAt），只有排布不同 —— 数据口径不能因为换了张卡就分叉。
     *
     * <p>没有灯态时不画圈（留空），没有车速时中列留空，箭头始终按 turnIcon 回退到
     * 「前方直行」，所以平峰态这张卡不会被画出来（闸在宿主侧）。
     */
    private void drawThreePane(Canvas cv, Context c) {
        drawPlate(cv, c);
        NavCardStore.NavState s = NavCardStore.state();
        // m636（用户「巡航卡片是左车速，右边最多三灯」）：巡航与导航是两套排布，
        // 数据源相同，但巡航没有转向箭头、也没有「当前段距离」的意义。
        // m664：高德 9.1 巡航时 10019 不发 24/25，isCruising() 恒 false，旧条件把
        // 巡航画成了导航卡（车速+箭头+单灯）。没有路线内容且 cruiseActive() 才走
        // 巡航排布（车速+三灯）；真导航仍由 activeByContent() 决定，不误伤导航卡。
        if (NavCardStore.cruiseActive() && !NavCardStore.activeByContent()) {
            drawCruisePane(cv, c, s);
            return;
        }

        /*
         * m632（用户「卡片缩短，减少无用空间」）：内边距与列缝一起收紧。
         *
         * 上一版 pad 14dp / gap 12dp 是按「卡高 144、三段各占三分之一」配的，
         * 实测中列 202px 宽而车速只有两位数字（约 70px），左右各空 78px；
         * 垂直方向箭头 80px 压在 144px 里，上下各空 32px —— 这些就是用户说的
         * 「无用空间」。现在 pad 收到 10dp、gap 收到 8dp，箭头与灯圈都放大到
         * 更贴近卡边（0.60h / 0.33h），同样的信息用更小的卡装。
         */
        /*
         * m677（用户「负一屏导航卡片增加车道引导」）：卡片加高到 20%（144px），
         * 顶部 topH 仍放车速/箭头/单灯三段（口径不变，只是把 cy 从卡片中心抬到
         * topH 中心），底部 laneH 单独画车道条。无车道数据时 laneH=0，三段回满高，
         * 视觉与加车道前完全一致。
         */
        int[] laneIcons = NavCardStore.laneIcons();
        boolean[] laneAdvised = NavCardStore.laneAdvised();
        boolean demoLane = cn.aomcarfiled.data.Prefs.gardenNavDemo(c);
        boolean hasLanes = (laneIcons != null && laneIcons.length > 0
                && LaneIcons.ready()) || demoLane;
        float laneH = hasLanes ? h * 0.28f : 0f;
        float topH = h - laneH;
        float pad = Ui.dp(c, 10);
        float gap = Ui.dp(c, 8);
        float cy = topH * 0.5f;
        /*
         * m689（用户「导航卡片的导航箭头和红绿灯一样大」）：箭头放大到 0.72h，
         * 灯圈收到 0.24h。宽度系数同步 0.36→0.42：原来 arrowBox 被宽度钳制在
         * 87.8px，放大高度系数没有效果，箭头墨迹（0.70×size）仍小于灯直径。
         * 实测 307×144 卡：箭头墨迹 ≈79.7px，灯直径 ≈69.1px（+15%）。
         */
        float arrowBox = Math.min(topH * 0.72f, (w - pad * 2f - gap * 2f) * 0.42f);

        // 左：箭头
        /*
         * m633（用户「负一屏箭头颜色改一下」）：之前这里硬编码 pIconNight（纯白），
         * 而主页那张卡是按昼夜换的（arrowTint = night ? 白 : 黑）。日间卡面是中灰，
         * 白箭头糊在上面既不像图标也不像文字 —— 现在与主页同一支口径。
         */
        Paint arrowTint = cn.aomcarfiled.data.NightMode.isNight(c) ? pIconNight : pIconDay;
        /*
         * m644（用户「负数屏导航卡片，车速移动到转向箭头左边」）：
         * 三段顺序由「箭头 / 车速 / 灯」改成「**车速 / 箭头 / 灯**」。
         *
         * 只交换两个中心点，尺寸口径一个不动：左列仍占 arrowBox 的宽度预算，
         * 中列宽度仍由「左列右缘 → 灯圈左缘」决定（307px 卡宽下中列 108px，
         * 容得下 64.8px 的箭头）。这样灯圈、字号、pad/gap 全部与上一版同值，
         * 不会因为交换而牵动其它尺寸。
         */
        /*
         * 三条列的中心先算全，再按「左车速 / 中箭头 / 右灯圈」的顺序画。
         * 右列必须先算：中列宽度由「左列右缘 → 灯圈左缘」决定，顺序反了就算不出来。
         */
        float ringR = Math.min(topH * 0.24f, (w - pad * 2f) * 0.17f);
        float ringCx = w - pad - ringR;
        float leftCx = pad + arrowBox * 0.5f;                 // 左列：车速
        float midLeft = leftCx + arrowBox * 0.5f + gap;
        float midRight = ringCx - ringR - gap;
        float midCx = (midLeft + midRight) * 0.5f;            // 中列：箭头
        float arrowSize = arrowBox / 0.90f;

        // 中：箭头
        Bitmap icon = s.icon;
        if (icon != null && !icon.isRecycled()) {
            float drawH = cn.aomcarfiled.widget.NavTurnArrows.cellV() * arrowSize;
            float drawW = icon.getWidth() / (float) icon.getHeight() * drawH;
            if (drawW > arrowBox) {
                drawW = arrowBox;
                drawH = icon.getHeight() / (float) icon.getWidth() * drawW;
            }
            workRect.set(midCx - drawW * 0.5f, cy - drawH * 0.5f,
                    midCx + drawW * 0.5f, cy + drawH * 0.5f);
            cv.drawBitmap(icon, null, workRect, arrowTint);
        } else {
            NavTurnArrows.draw(cv, s.turnIcon, midCx, cy, arrowSize, arrowTint);
        }

        // 右：红绿灯圈
        boolean demoOn = cn.aomcarfiled.data.Prefs.gardenNavDemo(c);
        int status = demoOn ? 1 : NavCardStore.visibleLightStatus();
        int cd = demoOn ? 20 : NavCardStore.countdownSeconds();
        if (status > 0) {
            boolean green = status == 3;
            boolean yellow = status == 2;
            cv.drawCircle(ringCx, cy, ringR,
                    green ? pDiscGreen : (yellow ? pDiscYellow : pDiscRed));
            cv.drawCircle(ringCx, cy, ringR * NAV_CORE_R,
                    green ? pCoreGreen : (yellow ? pCoreYellow : pCoreRed));
            int num = NavCardStore.ringNumber(status, cd, Math.round(ringR));
            if (num >= 0) drawNumber(cv, num, ringCx, cy, ringR * 0.92f);
            else if (num == NavCardStore.RING_DASH) drawDash(cv, ringCx, cy, ringR);
        } else {
            // m678：无灯态保留与巡航卡同款空白圈（细环占位），不整块消失。
            cv.drawCircle(ringCx, cy, ringR, pLightIdle);
        }

        /*
         * m634（用户「负一屏上行删除，只留车速」）：中列只画车速 + km/h。
         *
         * 上一版（m633）按「中间只有车速没有道路信息」补了上行「39米 锡拉胡同」，
         * 加到 122 高的卡里后两行各自被压小、整块也偏下 —— 用户看过后要求删掉上行。
         * 现在中列回到单一元素：车速大字 + km/h，整块（数字 + 缝 + 单位）在卡高里
         * 居中，字号只按卡高定，不再为第二行预留可用高。
         */
        /*
         * m635（用户「写个假车速方便看」）：调试开关打开时用固定假数据，
         * 免得每次都要发广播才能看到这张卡。开关见 Prefs.gardenNavDemo。
         */
        boolean demo = cn.aomcarfiled.data.Prefs.gardenNavDemo(c);
        int speed = demo ? 45 : s.curSpeed;

        float fig = Math.max(Ui.sp(c, 12f), topH * 0.52f);
        // m637/m725：车速单位 160dpi 下不低于 10sp，避免车内一臂距离看不清
        float unitSize = Math.max(Ui.sp(c, 10f), fig * 0.26f);
        pSpeedFig.setTextSize(fig);
        pSpeedUnit.setTextSize(unitSize);
        pSpeedFig.getFontMetrics(fmBig);
        pSpeedUnit.getFontMetrics(fmUnit);
        if (speed > 0) {
            float numBase = cy - (fmBig.ascent + fmBig.descent) * 0.5f;
            // m644：车速落在左列（原箭头位），箭头在中列
            cv.drawText(Integer.toString(speed), leftCx, numBase, pSpeedFig);
            cv.drawText("km/h", leftCx, numBase + 3f - fmUnit.ascent, pSpeedUnit);
        }

        // m677：底部车道条。n 格水平居中，推荐车道亮蓝底白箭头、非推荐淡底淡蓝箭头。
        // demo 开关下用固定示例车道，方便无广播时看版式。
        if (hasLanes) {
            int[] icons = demoLane ? DEMO_LANES : laneIcons;
            boolean[] advised = demoLane ? null : laneAdvised;
            int n = Math.min(icons.length, 8);
            float rowAvail = w - pad * 2f;
            float maxCell = Math.min(laneH * 1.02f, h * 0.13f);
            float cellW = Math.min(rowAvail / n, maxCell);
            float totalW = cellW * n;
            float startX = (w - totalW) * 0.5f;
            float laneCy = topH + laneH * 0.5f;
            float inkH = laneH * 0.58f;
            float cellPad = Math.max(Ui.dpf(c, 1f), cellW * 0.06f);
            float laneRadius = Math.min(cellW, laneH) * 0.22f;
            for (int i = 0; i < n; i++) {
                float cx0 = startX + i * cellW;
                boolean isAdvised = advised == null || (i < advised.length && advised[i]);
                laneRect.set(cx0 + cellPad, topH + cellPad,
                        cx0 + cellW - cellPad, topH + laneH - cellPad);
                cv.drawRoundRect(laneRect, laneRadius, laneRadius,
                        isAdvised ? pLaneBgAdvised : pLaneBgPlain);
                LaneIcons.draw(cv, icons[i], cx0 + cellW * 0.5f, laneCy, inkH,
                        isAdvised ? pLaneIconAdvised : pLaneIconPlain);
            }
        }
    }

    /**
     * m636（用户「巡航卡片是左车速，右边最多三灯」）：巡航态排布。
     *
     * <p>左：车速大字 + km/h。右：三个方向灯位（左转 / 直行 / 右转），最多三个。
     *
     * <p><b>哪一组亮</b>：高德只下发当前路口一个 `trafficLightStatus`，没有按方向拆，
     * 所以用 `turnIcon` 判本车要走哪个方向（2/4/6/8/19 归左，3/5/7 归右，其余直行），
     * 把真实灯态画在那一组上；另外两组画中性环 —— 它们表示「这个路口有这组灯」，
     * 不编颜色（用户也说了「当前地图可能没三灯数据」）。
     *
     * <p>读秒只画在真实那一组上；其余两组不画数字。
     */
    private void drawCruisePane(Canvas cv, Context c, NavCardStore.NavState s) {
        float pad = Ui.dp(c, 10);
        float gap = Ui.dp(c, 4);
        float cy = h * 0.5f;
        boolean demoOn = cn.aomcarfiled.data.Prefs.gardenNavDemo(c);

        int status = demoOn ? 1 : NavCardStore.visibleLightStatus();
        int cd = demoOn ? 20 : NavCardStore.countdownSeconds();
        int arrowId = s.turnIcon;
        // 0 = 左转 / 1 = 直行 / 2 = 右转
        int dir = (arrowId == 2 || arrowId == 4 || arrowId == 6 || arrowId == 8 || arrowId == 19)
                ? 0 : ((arrowId == 3 || arrowId == 5 || arrowId == 7) ? 2 : 1);

        /*
         * 右：三灯位。灯径由卡高定，三个并排占右侧；左边剩下的宽度留给车速。
         *
         * m638（用户「巡航灯可以再大点」）：0.22h / 0.085w → 0.27h / 0.105w，
         * 灯缝 5dp → 4dp。直径 46 → 约 57（+24%）。代价是车速区从 130 收到 88 宽，
         * 数字仍按卡高 0.52 取字号（56px）、两位数字约 62px —— 放得下。
         */
        float r = Math.min(h * 0.27f, (w - pad * 2f) * 0.105f);
        float step = r * 2f + gap;
        float lightsW = step * 3f - gap;
        float lightsLeft = w - pad - lightsW;
        // m662：高德定制巡航广播可带多方向灯（左/直/右）；有该组数据时逐位画，
        // 没有时退回旧单灯口径（按 turnIcon 选一格），不改变原有导航/单灯行为。
        boolean anyDir = !demoOn && NavCardStore.hasDirLights();
        for (int i = 0; i < 3; i++) {
            float cx = lightsLeft + i * step + r;
            int slotStatus;
            int slotCd;
            if (demoOn) {
                slotStatus = (i == dir) ? 1 : 0;
                slotCd = 20;
            } else if (anyDir) {
                slotStatus = NavCardStore.dirVisibleStatus(i);
                slotCd = NavCardStore.dirCountdownSeconds(i);
            } else {
                slotStatus = (i == dir) ? status : 0;
                slotCd = (i == dir) ? cd : -1;
            }
            if (slotStatus > 0) {
                boolean green = slotStatus == 3;
                boolean yellow = slotStatus == 2;
                cv.drawCircle(cx, cy, r, green ? pDiscGreen : (yellow ? pDiscYellow : pDiscRed));
                cv.drawCircle(cx, cy, r * NAV_CORE_R,
                        green ? pCoreGreen : (yellow ? pCoreYellow : pCoreRed));
                int num = NavCardStore.ringNumber(slotStatus, slotCd, Math.round(r));
                if (num >= 0) drawNumber(cv, num, cx, cy, r * 0.92f);
                else if (num == NavCardStore.RING_DASH) drawDash(cv, cx, cy, r);
            } else {
                cv.drawCircle(cx, cy, r, pLightIdle);
            }
        }

        // 左：车速（数字 + km/h），在「左内缩 ~ 三灯左缘」之间居中
        int speed = demoOn ? 45 : s.curSpeed;
        if (speed > 0) {
            float midLeft = pad;
            float midRight = lightsLeft - gap * 2f;
            float midCx = (midLeft + midRight) * 0.5f;
            float fig = Math.max(Ui.sp(c, 12f), h * 0.52f);
            float unitSize = Math.max(Ui.sp(c, 10f), fig * 0.26f);
            pSpeedFig.setTextSize(fig);
            pSpeedUnit.setTextSize(unitSize);
            pSpeedFig.getFontMetrics(fmBig);
            pSpeedUnit.getFontMetrics(fmUnit);
            /*
             * m637（用户「车速数字需要垂直居中，单位底下缩小」）：
             *
             * 上一版把「数字 + 缝 + km/h」当成一整块在卡高里居中 —— 但 km/h 只占
             * 数字下面那一条，整块居中就等于**数字被往上顶**了 (unitH+2)/2 ≈ 10px，
             * 肉眼就是「数字偏上」。现在让**数字自身**居中（基线 = 卡中心 − 字高半），
             * km/h 挂在数字底下方，字号 0.34 → 0.26 并只留 1px 缝。
             */
            float numCy = cy;
            float numBase = numCy - (fmBig.ascent + fmBig.descent) * 0.5f;
            cv.drawText(Integer.toString(speed), midCx, numBase, pSpeedFig);
            cv.drawText("km/h", midCx, numBase + 3f - fmUnit.ascent, pSpeedUnit);
        }
    }

    @Override
    protected void onDraw(Canvas cv) {
        if (w <= 0 || h <= 0) return;
        Context c = getContext();
        ensurePaints(c);

        // m631：负一屏用三段式；主页那张卡走下面原有布局，逐像素不变。
        if (threePane) { drawThreePane(cv, c); return; }

        /*
         * m276：先铺卡片底，再画内容。
         *
         * 顺序不能反：卡底是半透明填充，画在内容之后会把文字/图标蒙一层。
         * 圆角矩形用整个 View 的范围（导航卡本身就是那块地盘，不需要 inset——
         * 别的卡由 WidgetHost 的 padding 让出边距，这里 inset 由内容自己的 pad 负责）。
         */
        drawPlate(cv, c);
        /*
         * m396（用户「移除导航卡片的白色高光线」→ 确认是"卡片一圈的白线"）：
         * **导航卡不再画外框描边**。
         *
         * 描边原口径是 GardenTone.edge —— 夜间 13% 白、日间 8% 黑（玻璃反光边，
         * 见 GardenTone 的 m327 注释）。在时钟卡/音乐卡上它是有效的质感层：
         * 那几张卡并排贴在一起，白丝线让每张卡的边界可辨。
         *
         * 导航卡的情形不同：它是**单独一张**、面积最大、且压在壁纸/地图色块上，
         * 四边那一圈亮线没有任何相邻卡需要区分，读起来就只是"边上多了根白线"。
         * 用户要的是干净边界，不是玻璃高光。
         *
         * 只摘导航卡这一处，**不动 GardenTone.edge**：其余三类卡
         * （WidgetHost 的所有卡、MapSlotView、路名胶囊）靠它维持一致的描边语言，
         * 改全局会把"描边不一致"这个 m203 已经修过的问题重新打开。
         */

        NavCardStore.NavState s = NavCardStore.state();
        float pad = Ui.dp(c, 14);
        float gap = Ui.dp(c, 8);

        NavCardBands.compute(h, Ui.density(c), bands);
        float topPad = bands.topPad;
        float bottom = bands.bottom;
        float contentH = Math.max(1f, bottom - topPad);
        float contentCy = (topPad + bottom) * 0.5f;

        /*
         * m354：用户要求删除导航卡的车道提示一行及其素材。车道条曾占据整卡下段
         * （有数据时从上段切走 26~44dp + 5dp 气口），现在整张卡只有一个内容区：
         * 转向箭头 + 距离 / 路名 / 全程剩余 + 读秒圈，垂直居中于整卡。
         *
         * infoBottom 直接等于 bottom —— 上段吃满整卡，不再为任何下段留白。
         */
        float infoBottom = bottom;
        float infoH = Math.max(1f, infoBottom - topPad);
        /*
         * m316（用户「导航卡片上下拉伸时不能过渡放大组件元素」）：
         * 元素缩放只认 **effH**，口径统一走纯函数 NavScalePolicy ——
         * 这样封顶边界既能离线断言，又不会和绘制代码各写一份漂移。
         */
        float effH = Math.max(1f,
                cn.aomcarfiled.data.NavScalePolicy.effectiveH(infoH, Ui.density(c)));
        float infoCy = (topPad + infoBottom) * 0.5f;

        boolean night = NightMode.isNight(c);
        Paint arrowTint = night ? pIconNight : pIconDay;
        Bitmap icon = s.icon;

        // ---- 右：红绿灯读秒圈（m300 起随内容高放大、与整行同轴）----
        /*
         * m300 用户「适当放大红绿灯」。
         *
         * 旧口径 0.30·contentH 是给「三段式」算的，那时圆圈要和上段那条窄带对齐；
         * 现在整张卡只有一个内容区，圆圈可以按内容高直接定尺寸。0.40 是量出来的：
         * 再大就会与中间列的第三行（全程剩余）抢横向空间。
         *
         * <h4>m302：圆圈只按内容高，去掉两支按宽的钳制</h4>
         *
         * 用户「左右移动小白条调整地图和组件的比例时，时间小卡片和导航卡片会有
         * 布局改变」，选定「彻底不缩放」。旧式的 `min(contentH*0.40, w*0.135,
         * (w-2pad)*0.20)` 里后两支都吃宽度 —— 白条一拖，圆圈直径跟着变，
         * 看着就是"布局变了"。
         *
         * 卡宽变窄时圆圈会不会压到文字？会，但那一列文字本来就按 colW 截断，
         * 极端窄卡上宁可文字少显示几个字，也不让整张卡的视觉重心跟着白条跳。
         *
         * <h4>m303：必须补回一个按宽的上限</h4>
         *
         * m302 把宽度钳制全删了，当时没暴露问题是因为导航卡高度恒为 96dp。
         * m303 让白条能拖高度之后，`contentH` 可以从 99px 涨到 300px+，圆圈跟着
         * 涨到横向吃穿文字列 —— 实测拖高后读秒圈直接压在「39米」上。
         *
         * 现在的口径分两层，两者不冲突：
         *   · **常态**（合理高度区间内）：只按 contentH，拖高拖矮圆圈跟着走，
         *     这是"卡片变大、内容等比变大"的正常观感；
         *   · **上限**：圆圈直径不得超过卡宽的 26%（约文字列还能留 3~4 个字）。
         *     它只在"卡被拖得又高又窄"时生效，不是常态缩放。
         *
         * 为什么阈值取 26%：单行三列里圆圈独占右列，箭头约占 22%、文字列要留
         * 一半左右，右列超过三成文字就必被截。26% 是留了余量的值。
         */
        /*
         * m689（用户「导航卡片的导航箭头和红绿灯一样大」）：灯圈半径 0.40→0.30，
         * 箭头 0.78→0.95（见下方 arrowSize）。实测 80dp 卡 effH=119px：
         * 箭头墨迹 ≈79px，灯直径 ≈71px（+11%），不再「一样大」。
         */
        float ringR = effH * 0.30f;
        // 半径上限 = 卡宽可用部分的 13%（直径 26%），只防"又高又窄"时圆圈吃穿文字列
        float ringMaxR = (w - pad * 2f) * 0.13f;
        if (ringR > ringMaxR) ringR = ringMaxR;
        float ringCx = w - pad - ringR;
        /*
         * m373（用户「把导航卡片的公里一行移动到红绿灯下方」）：
         * 圆圈不再直接以 infoCy 为心，而是与下方的公里行组成一个整体、
         * **整体中心**落在 infoCy。这样右列视觉上仍是居中一列，
         * 圆圈因此上移一点给公里行让位。
         *
         * 具体定位在下面公里行量出行高后算（见 ringUnit 调用），
         * 这里先占位，随后赋值。
         */
        /*
         * m373：圆的中心由「圆圈 + 公里行」这个右侧单元整体决定，
         * 单元中心落在 infoCy。公里行行高在用 pRoute 量过之后才知道，
         * 所以这里先声明，等量完 routeLineH 再调用 ringUnit 定位。
         */
        float ringCy = infoCy;
        int light = NavCardStore.visibleLightStatus();
        int cd = NavCardStore.countdownSeconds();
        boolean hasLight = light > 0;
        /*
         * m238 口径原样继承：limit 只认真正的限速（limitSpeed）。
         * 原来这里回退成 curSpeed，于是红灯读秒走到 0、灯态不可见的那一瞬间，
         * 环里从「0」跳到车速「45」，看起来就是红绿灯计时变成了车速 —— 用户
         * 报过的那个 bug。无灯态时整环不画，不留中性环占位。
         */
        int limit = s.limitSpeed;
        int num = hasLight ? NavCardStore.ringNumber(light, cd, limit) : NavCardStore.RING_BLANK;

        long now = SystemClock.elapsedRealtime();
        int visual = hasLight ? light : 0;
        if (fadeToState != visual) {
            fadeFromState = (fadeToState < 0) ? visual : fadeToState;
            fadeToState = visual;
            fadeAt = (fadeFromState == fadeToState) ? 0L : now;
        }
        long dd = fadeAt > 0L ? now - fadeAt : Long.MAX_VALUE;
        boolean fading = dd >= 0L && dd < NAV_FADE_MS;
        float t = fading ? (float) dd / (float) NAV_FADE_MS : 1f;
        float u = 1f - t;
        float fadeP = 1f - u * u * u;   // decelerate 的三次近似

        /*
         * m379：圆圈与读秒**不再在这里画**，整块移到 ringUnitIn 之后。
         *
         * <h4>为什么必须挪（m374 引入的真实重叠）</h4>
         *
         * m374 把「公里行」挂到圆圈下方，并用 ringUnitIn 按可用高反推一个更小的
         * 半径（96dp 卡上 67.2 → 59.1，收窄 8px）。但这里原本在这行之前就
         * drawCircle，用的是**收窄前的旧 ringR**、圆心也还是 infoCy ——
         * 而公里行的 labelTop 是按**收窄后**的半径算的。两者各按一套几何画，
         * 实测圆圈底 165.2 / 公里行顶 145.2，**公里行压进圆圈 20px**，
         * 用户看到的就是「红绿灯和道路重叠」。
         *
         * 所以绘制顺序必须是：先 ringUnitIn 定出最终 ringR/ringCy → 再画圆圈读数
         * → 最后画公里行。任何一个用旧值画都会错位。
         */

        /*
         * m300：单行三列。
         *
         *   [ 转向箭头 ]   [ 39米 锡拉胡同 ]   [ 红绿灯读秒圈 ]
         *                  [ 2.5公里       ]
         *
         * 中间列三行竖排：转向距离 / 下一道路名 / 全程剩余。用户要求把原来挂在
         * 读秒圈下面一行的「2.5公里」移到这里；它和路名是同一类信息（这条路还要
         * 走多远），贴在一起读起来是一条句子，比原来隔着半张卡更省一次眼球移动。
         *
         * m354 起车道条整行删除，整卡只有这一段内容区，三行垂直居中于整卡。
         */
        // m678：无灯态也画空白圈占位，故右列恒被圈占用，文字列不能再占满宽度。
        boolean ringDrawn = true;
        float textRight = ringCx - ringR - gap;

        // ---- 左：转向箭头（放大到接近整个内容高）----
        /*
         * m300：箭头尺寸必须按**图集格**算，不能按 ink 算。
         *
         * 上一版写成 `arrowSize = min(contentH*0.78, w*0.20)` 再令
         * `arrowInk = arrowSize*0.70`、`arrowCx = pad + arrowInk*0.5` —— 但
         * NavTurnArrows.draw() 实际画的是以 (cx,cy) 为中心、宽 CELL_U*size 的整格
         * 位图（CELL_U = 126/140 = 0.9），比 arrowInk 宽出约 29%。于是箭头左半边
         * 直接画到卡片外面被裁掉，肉眼看是「箭头缺了一块」。
         *
         * 现在把「箭头占位」定义成图集格的宽度（0.9*size），并从 pad 内缘起算，
         * 保证整格落在卡片内；箭头墨水本身在格里居中，所以视觉上仍然贴左但不越界。
         *
         * <h4>m302：箭头只按内容高，去掉两支按宽的钳制</h4>
         *
         * 旧式 `min(contentH*0.78, w*0.20)` 加一次 `arrowBox > w*0.22` 的收口，
         * 两处都吃宽度 —— 白条拖动时箭头跟着缩放。用户要「彻底不缩放」，
         * 这里只留内容高。卡窄到箭头压住文字时，文字那列自己截断（见 colW）。
         */
        float arrowSize = effH * 0.95f;
        float arrowBox = arrowSize * 0.90f;          // 图集格宽 = CELL_U * size
        // m689：0.26→0.30 —— 0.95 系数下 arrowBox 会被 0.26 的宽钳制削回 0.90 的墨迹高
        float arrowMaxW = (w - pad * 2f) * 0.30f;    // 只在极端窄卡兜底，不参与常态
        if (arrowBox > arrowMaxW) {
            arrowBox = arrowMaxW;
            arrowSize = arrowBox / 0.90f;
        }
        float arrowCx = pad + arrowBox * 0.5f;
        /*
         * m350（用户「导航箭头与三行文本应作为一组互相关联的元素」「文本块上下
         * 与箭头平齐」）：箭头**实际占高**必须只有一个口径。
         *
         * 历史遗留的分裂：矢量分支画的是 CELL_V*size（0.9714），位图分支却写
         * 0.94*arrowBox = 0.846*size，两者差 13%。文本块要和箭头上下沿严格平齐，
         * 就不能有两个"箭头高度" —— 有图标时块缩一圈、没图标时又变，肉眼就是
         * 「同样一张卡，箭头换了个样子，文字跟着跳」。
         *
         * 现在统一为格高 CELL_V*size（矢量分支本来就是这个值），位图分支也画到
         * 同一个高度上；arrowTop/arrowBottom 于是成为整个左中两列的公共基准。
         */
        float arrowH = NavTurnArrows.cellV() * arrowSize;
        float arrowTop = infoCy - arrowH * 0.5f;
        float arrowBottom = infoCy + arrowH * 0.5f;
        if (icon != null && !icon.isRecycled()) {
            // 位图分支：高锁 arrowH，宽按图比例但不超过格宽，整体在格里居中。
            float drawH = arrowH;
            float drawW = icon.getWidth() / (float) icon.getHeight() * drawH;
            if (drawW > arrowBox) {
                drawW = arrowBox;
                drawH = icon.getHeight() / (float) icon.getWidth() * drawW;
            }
            workRect.set(arrowCx - drawW * 0.5f, infoCy - drawH * 0.5f,
                    arrowCx + drawW * 0.5f, infoCy + drawH * 0.5f);
            cv.drawBitmap(icon, null, workRect, arrowTint);
        } else {
            // m97：一整套箭头走素材贴图；无编号落默认「前方直行」。
            NavTurnArrows.draw(cv, s.turnIcon, arrowCx, infoCy, arrowSize, arrowTint);
        }

        // ---- 中：三行文本 ----
        /*
         * m300：中间列的文字在「箭头右缘 ~ 读秒圈左缘」之间**居中排**，不是贴左。
         *
         * 上一版用 textLeft 顶格起排，实测（1280×720 / 1160 车机）右侧会空出一大片
         * —— 三行文字只占中间列左半边，看着像右边丢了内容。参考图里这三行是居中的。
         *
         * 但棘手的是：三行宽度不同（「39米」最宽、「2.5公里」次之、「锡拉胡同」最窄），
         * 逐行各自居中会让左缘参差、读起来像三段不相干的字。所以先量出三行里最宽的
         * 那一行，用它的宽度作为整块的右边界，再让整块在中间列居中。
         */
        float textLeft = pad + arrowBox + gap;
        float textRightLimit = textRight;
        float colW = Math.max(1f, textRightLimit - textLeft);
        /*

        /*
         * m300 二改：字号上限从「按卡宽」改成「按内容高」。
         *
         * 旧口径 `w*0.088` 是给三段式算的 —— 那时上段只占 0.448h，字再大就会顶破
         * 那条窄带。现在整卡只有一个内容区（0.906h），继续用卡宽当上限会让字明显
         * 偏小：实测 1160 车机 / 96dp 卡上，`39米` 只有约 110px 宽、中间列还有
         * 310px 可用，右侧空出一大片，看着像没画完。
         *
         * 改成以内容高为主、卡宽只作兜底，字跟着卡长高，三列才成比例。
         *
         * <h4>m302：三行字号只按内容高</h4>
         *
         * 用户「左右移动小白条调整地图和组件的比例时，时间小卡片和导航卡片会有
         * 布局改变」，选定「彻底不缩放」。上面那三行里 `w*0.105 / w*0.072 /
         * w*0.070` 三支全吃宽度，白条一拖字号就变 —— 这正是用户报的现象。
         *
         * 现在只留内容高那一支。卡变窄时三行按 colW 截断（ellipsize），
         * 字号不动。
         */
        /*
         * m303：三行字号在「按内容高」之上，再夹一个「横向放得下」的上限。
         *
         * 为什么必须加：m302 为了"拖白条不缩放"把宽度支全删了，当时导航卡高度
         * 恒为 96dp，contentH 是个小常数，看不出问题。m303 让白条能拖高度之后，
         * 拖高 → contentH 变大 → 字号跟着长大 → 但**卡宽一点没变** →
         * `39米` 被截成 `...米`（实测）。m302 那条"彻底不缩放"在竖向被打破后，
         * 反而把内容挤坏了。
         *
         * <h4>怎么夹：先设字号再实测，不用估算公式</h4>
         *
         * 第一版试过用系数反推（colW / 2.4 / 0.62），实测仍被截 —— 因为中文数字
         * 串的实际字宽跟字符数不是线性关系（"39米" 里 "米" 是全角、"39" 是半角），
         * 任何估算系数都会在某个真实字符串上失准。
         *
         * 现在改成**实测缩放**：按 contentH 设一个初值，量出 "39米" 的实际宽度，
         * 超过 colW 就按比例收到刚好放下。这样无论数据是 "39米" 还是 "1.5公里"
         * 都准确。代价是每帧多一次 measureText（本 View 本来就要量三次字号）。
         */
        /*
         * m306：三行字号改为**按信息区高**（infoH），并落实用户给的分层：
         *
         *   距离数字  39   → 最大字号（0.46·infoH）
         *   路名      锡拉胡同 → 适中，但**加粗**（用户「增强文字辨识度」）
         *   全程剩余  2.5 公里 → 降字号 + 降对比度（用户「降低字号和对比度」）
         *
         * 为什么改基准：车道条吃掉下段之后，可用高度只剩 infoH；继续按
         * contentH 算会让三行溢出到车道条上。字号跟着 infoH 走，车道条有没有
         * 数据都不会压字。
         */
        /*
         * m649（用户「缩小导航卡片的道路上面一行的文字大小和粗细」）：
         * 距离行再小一档 0.40 → 0.34。它上面是箭头/路名，这一行是「道路上面一行」。
         *
         * 只动这一支不动 0.17/0.175 那两条：路名与全程剩余本来就是「不得超过数字」
         * 的相对封顶（bigSize * 0.62 / 0.50），数字变小它们会跟着小，比例关系不破。
         */
        float bigSize = effH * 0.34f;
        // 用当前真实数据预量一次，按"放得下"收缩。
        // m321：去掉"导航中"占位文字（用户「又大又丑」）——没有转向距离时
        // 这行留空即可，不再拿最大字号画四个汉字。
        pBig.setTextSize(bigSize);
        float probeW = pBig.measureText(s.segRemain);
        if (probeW > colW && probeW > 0f) {
            bigSize = Math.max(Ui.sp(c, 10f), bigSize * (colW / probeW));
        }
        float unitSize = bigSize * 0.52f;
        /*
         * m398（用户「道路指引缩小」）：路名系数 0.205 → 0.17。
         *
         * 96dp 基准档实测从 17.3sp 降到 14.4sp（占距离数字 45% → 37%）。
         * 为什么只动系不动 bigSize*0.62 那个封顶：那条是「路名不得超过数字的 62%」
         * 的兜底，极端窄卡时才会生效；常态下起作用的始终是 effH*系数这一支。
         * 两者都留着，语义是「想小一点，但永远不许追平数字」。
         */
        float roadSize = Math.min(effH * 0.17f, bigSize * 0.62f);
        float routeSize = Math.min(effH * 0.175f, bigSize * 0.50f);
        pBig.setTextSize(bigSize);
        pUnit.setTextSize(unitSize);
        // 「16米 / 1.5公里」拆成数字 + 单位：参考图里单位只占数字一半高。
        // m321：segRemain 为空时留空，不再回退到"导航中"大字占位。
        String segText = s.segRemain;
        int cut = 0;
        while (cut < segText.length()) {
            char ch = segText.charAt(cut);
            if ((ch >= '0' && ch <= '9') || ch == '.' || ch == ' ') cut++;
            else break;
        }
        String numPart = segText, unitPart = "";
        if (cut > 0 && cut < segText.length()) {
            numPart = segText.substring(0, cut);
            unitPart = segText.substring(cut);
        }
        float unitW = unitPart.length() > 0 ? pUnit.measureText(unitPart) : 0f;
        float unitGap = unitPart.length() > 0 ? Ui.dpf(c, 1.5f) : 0f;
        float numAvail = Math.max(1f, colW - unitW - unitGap);
        String numLine = Ui.ellipsize(pBig, numPart, numAvail);
        float numW = pBig.measureText(numLine);
        float numInk = bigSize * CAP_RATIO;
        float roadInk = roadSize * CAP_RATIO;
        float routeInk = routeSize * CAP_RATIO;

        /*
         * 三行宽度先都量出来，取最宽的一行当整块宽度 —— 整块在中间列居中，
         * 三行左缘因此共用同一条竖轴（各自居中会参差，像三段不相干的字）。
         */
        pDim.setTextSize(roadSize);
        String roadLine = Ui.ellipsize(pDim, s.nextRoad, colW);
        float roadW = pDim.measureText(roadLine);
        /*
         * 「还有 N 个红绿灯」原来是中段右侧单列。中段没了，它跟着全程剩余挤进同一行
         *  —— 两者都是「这条路还剩多少」的口径，并排读是同一句话。
         */
        String routeText = s.routeRemain;
        if (s.lights > 0) {
            routeText = routeText.length() > 0
                    ? routeText + " · 还有" + s.lights + "个"
                    : "还有" + s.lights + "个红绿灯";
        }
        /*
         * m373：距离行不再进中间列，改到红绿灯下方。宽度按**右侧单元可用宽度**
         * 截断，而不是中间列的 colW —— 右列比中列窄得多（圆圈直径 + 两侧余量），
         * 沿用 colW 会让「2.5公里 · 还有3个」这类长串顶出卡片右缘。
         */
        pDim.setTextSize(routeSize);
        /*
         * m649（用户「红绿灯下面的米数在车机上无法显示完整，整体左移一点」）：
         * 可用宽度原来只算圆右侧到卡边那一点（实测 83px，'2.5公里 · 还有3个'
         * 被截成 '2.5公…'）。改为整卡内宽（w - 2·pad），再由绘制处的 labelX clamp
         * 在 [pad, w-pad-labelW] 内自动左移——平时仍居中于圆心，只有右缘超出时
         * 才整体左移，正好是用户要的"整体左移一点"。
         */
        float routeAvail = Math.max(1f, (w - pad) - pad);
        String routeLine = routeText.length() > 0
                ? Ui.ellipsize(pDim, routeText, routeAvail) : "";
        float routeW = routeLine.length() > 0 ? pDim.measureText(routeLine) : 0f;

        /*
         * m300 二改：整块**贴箭头左对齐**，不居中。
         *
         * 中间试过「整块在中间列居中」，实测更差：文字浮到卡片中间，与左边的箭头
         * 隔着一大片空白，读起来像三段互不相干的东西 —— 它既不属于箭头也不属于
         * 读秒圈。三列版式的阅读顺序是「箭头 → 文字 → 灯」，文字必须紧挨箭头，
         * 右缘留白反而让这一列和圆圈各自成形。
         *
         * 三行共用 textLeft 同一条左缘，所以不需要再算 blockW。
         */
        float blockLeft = textLeft;

        /*
         * 三行的竖向排布。
         *
         * <h4>m312：改用**真实 FontMetrics**，不再用 CAP_RATIO 估墨高</h4>
         *
         * 踩到的坑：原来三行位置全是按 `墨高 = 字号 × CAP_RATIO(0.72)` 推算的，
         * 再用 `infoH × 0.055/0.045` 当行距。静态算下来「块高只占 infoH 的 70.5%」，
         * 看着很安全 —— 但那是**估算的墨高**。
         *
         * 实测（导航卡拉到 nav_ratio=0.58、infoH≈200px 的高卡）：
         *
         * ```
         * 墨迹横带：y 44..164 高 121px   ← 三行叠成了一整条
         * ```
         *
         * 原因：中文字形的实际 ascent/descent 比 0.72 大得多（「胡」「同」这类字
         * 带竖勾，实测墨迹能到字号的 0.86~0.93）。三行每行低估约 15%，
         * 加上行距也偏小，累积起来正好把三行叠进去。
         *
         * **估算值只能用来"挑字号"，不能用来"定位基线"** —— 定位必须用
         * paint.getFontMetrics() 的真实 ascent/descent，那是这套字体在这台机器上
         * 的实际度量。字号缩小后估算值的误差会变小，所以矮卡看不出来，
         * 只有把卡拖高（字号变大）才会暴露。
         *
         * 行距也改成按**行高**（ascent..descent）的比例给，而不是按 infoH：
         * 字大了行距自动跟着大，两者不再各自独立漂移。
         */
        /*
         * 字号先落到三支画笔上，再取 FontMetrics —— 顺序不能反：
         * FontMetrics 是**按当前 textSize** 算出来的，之前 pMid/pRoute 的字号
         * 只在收窄分支里设过，正常路径会沿用上一帧的字号，量出来与实画不符。
         */
        pBig.setTextSize(bigSize);
        pMid.setTextSize(roadSize);
        pRoute.setTextSize(routeSize);
        pBig.getFontMetrics(fmBig);
        pMid.getFontMetrics(fmMid);
        pRoute.getFontMetrics(fmRoute);
        // 每一行占用的真实高度（ascent + descent，含字体自带的上下留白）
        float numLineH = fmBig.descent - fmBig.ascent;
        float roadLineH = fmMid.descent - fmMid.ascent;
        float routeLineH = fmRoute.descent - fmRoute.ascent;
        /*
         * m373：公里行已经量出行高，此时才能定出右侧单元（圆圈 + 公里行）的
         * 整体位置。单元的**中心**落在 infoCy，圆圈因此比原来上移
         * (公里行高 + 缝)/2 —— 用户要求「公里一行移到红绿灯下方」。
         *
         * 没有公里行（routeLine 为空）时 labelH 传 0，ringUnit 自动退回
         * 圆圈单独居中，与改动前的行为逐像素一致。
         */
        float ringLabelH = routeLine.length() > 0 ? routeLineH : 0f;
        cn.aomcarfiled.data.NavTextBlock.ringUnitIn(
                infoCy, ringR, ringLabelH, ringR * 0.22f, effH, ringUnit);
        ringCy = ringUnit.ringCy;
        /*
         * m373：把公里行挂到圆下方后，单元总高会超过内容区（直径 80% + 缝 + 行高
         * ≈ 109%），圆圈顶会被画到卡片外。ringUnitIn 会按可用高反推出一个更小的
         * 半径（ringUnit.ringR），这里必须**用那个半径去画**，否则算小了却照着
         * 旧半径画，等于没改。
         */
        if (ringUnit.ringR > 0f) ringR = ringUnit.ringR;

        /*
         * m379：圆圈与读秒在**这里**画 —— 必须在 ringUnitIn 定完 ringR/ringCy 之后。
         *
         * 原来这段在方法上半部分（箭头之前），那时 ringR 还是收窄前的 67.2、
         * ringCy 还是 infoCy；而公里行按收窄后的 59.1 排，两者错开 8px 半径 +
         * 单元整体上移量，实测重叠 20px。挪到这儿只剩一套几何，圆心、半径、
         * 公里行全部来自同一个 ringUnit 结果。
         */
        if (fading) {
            drawLightFade(cv, ringCx, ringCy, ringR, fadeP);
        } else if (hasLight) {
            boolean green = light == 3;
            boolean yellow = light == 2;
            cv.drawCircle(ringCx, ringCy, ringR,
                    green ? pDiscGreen : (yellow ? pDiscYellow : pDiscRed));
            cv.drawCircle(ringCx, ringCy, ringR * NAV_CORE_R,
                    green ? pCoreGreen : (yellow ? pCoreYellow : pCoreRed));
        } else {
            // m678：无灯态保留与负一屏巡航卡/导航卡同款空白圈，整块不再消失。
            cv.drawCircle(ringCx, ringCy, ringR, pLightIdle);
        }
        // m627：读秒字号系数 1.10 → 0.92。1.10×ringR 在两位数下几乎顶到圈壁，
        // 车机远看就是"数字比灯还抢眼"；0.92 留出一圈呼吸边，环仍然是主体。
        if (num >= 0) drawNumber(cv, num, ringCx, ringCy, ringR * 0.92f);
        else if (num == NavCardStore.RING_DASH) drawDash(cv, ringCx, ringCy, ringR);

        /*
         * m350（用户「导航箭头与三行文本应作为一组互相关联的元素」「三行文本的
         * 整体高度应与导航箭头上下平齐」「三行文本之间应保留一致且适当的垂直
         * 间距」）：三行竖直排版整体交给纯函数 NavTextBlock。
         *
         * 抽出去的理由：这三条都是竖直几何，原来埋在 onDraw 里只能装机目视。
         * 现在「块高等不等于箭头高」「两道缝等不等宽」都能离线断言。
         *
         * 纯函数给出：gap（统一行距）、blockH、blockTop（= 箭头顶）、scale
         * （装不下时的收字号系数）。
         */
        /*
         * m373：中间列从三行降到两行（距离 / 路名），「全程剩余」移到红绿灯下方。
         * compute 的签名随之去掉了 routeLineH。
         */
        cn.aomcarfiled.data.NavTextBlock.compute(
                infoCy, arrowH, effH, numLineH, roadLineH, navText);
        float vGap = navText.gap;
        float vGap1 = vGap;
        float vGap2 = vGap;
        float blockH = navText.blockH;

        /*
         * 三行装不进箭头高就整体等比收字号。
         *
         * scale 只乘字号、**不乘行距** —— 行距跟着 effH 走而不是跟着字号走，
         * 这样收了字号之后两道缝仍然一模一样宽；若把行距也跟着 k 缩，"大数字
         * 被收得最多、路名收得少"会让两道缝重新变得不等，等于白改。
         */
        if (navText.scale < 1f) {
            float k = navText.scale;
            bigSize *= k;
            roadSize *= k;
            routeSize *= k;
            pBig.setTextSize(bigSize);
            pMid.setTextSize(roadSize);
            pRoute.setTextSize(routeSize);
            // 字号变了，需要重新量：文字宽度与行高都跟着变
            numLine = Ui.ellipsize(pBig, numPart, Math.max(1f, colW - unitW - unitGap));
            numW = pBig.measureText(numLine);
            numInk = bigSize * CAP_RATIO;
            roadInk = roadSize * CAP_RATIO;
            routeInk = routeSize * CAP_RATIO;
            roadLine = Ui.ellipsize(pMid, s.nextRoad, colW);
            roadW = pMid.measureText(roadLine);
            routeLine = routeText.length() > 0
                    ? Ui.ellipsize(pRoute, routeText, routeAvail) : "";
            pBig.getFontMetrics(fmBig);
            pMid.getFontMetrics(fmMid);
            pRoute.getFontMetrics(fmRoute);
            numLineH = fmBig.descent - fmBig.ascent;
            roadLineH = fmMid.descent - fmMid.ascent;
            routeLineH = fmRoute.descent - fmRoute.ascent;
            vGap1 = vGap;
            vGap2 = vGap;
            // m373：块只有两行，一道缝
            blockH = numLineH + vGap1 + roadLineH;
            /*
             * m699：字号被收小 → 块高跟着变了，块顶必须按**新块高**重新居中。
             *
             * 纯函数在收字号之前就把 blockTop 算好了（它用的是原字号的行高），
             * 这里若不覆写，收字号后块高比纯函数以为的矮一截，块就又会偏上 ——
             * 与用户报的「没垂直居中」是同一个错，只是发生在另一个分支上。
             */
            navText.blockTop = infoCy - blockH * 0.5f;
            navText.blockBottom = navText.blockTop + blockH;
        }

        /*
         * 从块顶往下逐行摆基线：一行的基线 = 行顶 + (-ascent)。
         * ascent 是负值，所以 -ascent 就是墨迹顶到基线的距离。
         *
         * 字号与 FontMetrics 已在上面（收窄判断之前）统一设好，这里不再重复设置
         * —— 否则收窄分支改过的字号会被这里覆盖回去，三行又叠上。
         *
         * m350 曾把块顶钉在箭头顶（"块高=箭头高"才成立的写法）。m373 把中间列
         * 从三行降到两行后块高只有箭头带的三分之二，钉顶就等于整块偏上约 10px
         * —— m699 用户报的「道路参数一列没有垂直居中」正是它。
         *
         * 现在块顶由纯函数按**块自身高度**居中给出（blockTop = infoCy - blockH/2），
         * 收字号分支里再按新块高覆写一次；两种情形块心都落在 infoCy。
         */
        float blockTop = navText.blockTop;
        float numBase = blockTop - fmBig.ascent;
        float roadBase = blockTop + numLineH + vGap1 - fmMid.ascent;
        float routeBase = blockTop + numLineH + vGap1 + roadLineH + vGap2 - fmRoute.ascent;
        cv.drawText(numLine, blockLeft, numBase, pBig);
        if (unitPart.length() > 0) {
            // 单位底与数字底同线，只抬一点点（参考图「米」的基线略高于数字底线）。
            cv.drawText(unitPart, blockLeft + numW + unitGap, numBase - numInk * 0.05f, pUnit);
        }
        if (roadLine.length() > 0) {
            /*
             * m306 用户「道路名称 字号适中，增强文字辨识度」：
             * 路名原来是 pDim（0.62 alpha 的弱化色），夹在 39 米和 2.5 公里之间
             * 最不显眼 —— 可它恰恰是"走哪条路"的答案。改成 pMid（实色、加粗一档）。
             *
             * m312 用户「给道路增加胶囊图形」：外面再套一层圆角胶囊。
             *
             * <h4>为什么胶囊比单纯调色更对</h4>
             *
             * 三行文本原本全是裸文字，「39 米」「锡拉胡同」「2.5 公里」视觉上完全
             * 平级 —— 但语义上第二行是"这一段要走哪条路"，是主角。加一个容器，
             * 它立刻变成一张**标签**，层级自己就出来了，不需要动字号、动行距
             * （用户明确要求"大体布局保持不变"）。
             *
             * <h4>胶囊的竖直范围用真实 ascent/descent</h4>
             *
             * 第一版按 `CAP_RATIO(0.72)` 估墨迹上下，结果胶囊比文字窄一截、
             * 字像从框里溢出来。中文的 ascent/descent 比 0.72 大不少，
             * 直接把实测的 ascent..descent 当作胶囊内区，四周再留固定内衬即可。
             *
             * 注意 ascent 是负值：墨迹顶 = base + ascent，墨迹底 = base + descent。
             */
            pMid.getFontMetrics(fmMid);
            pMid.setColor(Ui.TEXT);
            float inkTop = roadBase + fmMid.ascent;      // ascent 为负 → 上沿更小
            float inkBottom = roadBase + fmMid.descent;
            float capPadX = roadSize * 0.46f;            // 左右内衬
            float capPadY = roadSize * 0.16f;            // 上下内衬
            // 胶囊底与描边的颜色按当前昼夜现算（与卡面同一套，见 GardenTone 的约定）。
            pRoadPill.setColor(cn.aomcarfiled.garden.GardenTone.cardHi(c));
            pRoadPill.setAlpha(Math.round(255 * 0.55f * Math.max(0f, Math.min(1f, plateAlpha))));
            /*
             * m398（用户「描边胶囊」）：胶囊描边**不再复用 GardenTone.edge**。
             *
             * 那个值夜间只有 13% 白（卡片"玻璃反光边"的量级），套在这么小的一圈
             * 胶囊上几乎看不见 —— 用户看不出它是张标签，只觉得路名旁边有块脏。
             * 胶囊需要的是"能认出这是个框"，不是"若隐若现的玻璃感"。
             *
             * 取夜间 35% 白 / 日间 20% 黑：比卡片描边重一档，但仍明显轻于文字
             * （文字是实色），读起来是"围了一圈淡框"而不是"又一条白线"。
             * m396 删掉的是**整卡外框**，那条占满视野所以显眼；这里只围一行字，
             * 加强反而建立了层级，两者不是一回事。
             */
            pRoadPillEdge.setColor(NightMode.isNight(c)
                    ? Ui.alpha(0xFFFFFFFF, 0.35f * Math.max(0f, Math.min(1f, plateAlpha)))
                    : Ui.alpha(0xFF000000, 0.20f * Math.max(0f, Math.min(1f, plateAlpha))));

            pillRect.set(blockLeft - capPadX, inkTop - capPadY,
                    blockLeft + roadW + capPadX, inkBottom + capPadY);
            float pillR = pillRect.height() * 0.5f;   // 全圆角：两端是半圆
            cv.drawRoundRect(pillRect, pillR, pillR, pRoadPill);
            cv.drawRoundRect(pillRect, pillR, pillR, pRoadPillEdge);

            cv.drawText(roadLine, blockLeft, roadBase, pMid);
        }
        if (routeLine.length() > 0) {
            /*
             * m306 用户「剩余路程 降低字号和对比度」：用比路名更淡的颜色单独一支，
             * 不跟路名共用 pDim（否则两者同色，层级又平了）。
             *
             * m373（用户「把导航卡片的公里一行移动到红绿灯下方」）：
             * 这一行从中间列第三行移到红绿灯圆圈正下方，**水平居中对齐圆圈中心**。
             *
             * 为什么居中而不是左对齐：它是圆的附属标签（"这个灯还要等多久 /
             * 这条路还剩多远"），左对齐会让它和圆圈脱开、看起来又是一列独立文字。
             * 居中后「圆圈 + 下方一行」读起来是一个整体单元。
             *
             * 基线用 ringUnit 给出的 labelTop 加本行自己的 -ascent：
             * 不能沿用中间列的 routeBase —— 那是按两行块的基线下推的，
             * 与右侧单元的位置毫无关系。
             */
            pRoute.getFontMetrics(fmRoute);
            float labelBase = ringUnit.labelTop - fmRoute.ascent;
            float labelW = pRoute.measureText(routeLine);
            float labelX = ringCx - labelW * 0.5f;
            /*
             * 夹一次：居中后左右可能超出卡片（长串「2.5公里 · 还有3个」在窄卡上）。
             * 左缘不早于 pad、右缘不晚于 w-pad，宁可偏移也不让它被卡边硬切
             * （Canvas 画字没有 ellipsize 兜底）。
             */
            float maxX = Math.max(pad, w - pad - labelW);
            if (labelX < pad) labelX = pad;
            if (labelX > maxX) labelX = maxX;
            /*
             * m649 诊断：只在数据变化时打一次，量「红绿灯下米数」被截成什么样。
             * 真车 density 1.0 时卡高 96px、可用宽只有 ~49px —— 这是用户报
             * 「在车机上无法显示完整」的现场，必须看到 routeLine 的原文与实测宽。
             */
            String navTxtSig = w + "/" + routeText + "/" + routeLine + "/" + Math.round(routeAvail);
            if (!navTxtSig.equals(lastNavTxtSig)) {
                lastNavTxtSig = navTxtSig;
                android.util.Log.i("aomcarfiled.NavText", "w=" + w + " pad=" + pad
                        + " effH=" + effH + " big=" + Math.round(bigSize) + " road=" + Math.round(roadSize)
                        + " route=" + Math.round(routeSize) + " routeText='" + routeText
                        + "' routeLine='" + routeLine + "' routeAvail=" + Math.round(routeAvail)
                        + " routeW=" + Math.round(routeW) + " labelW=" + Math.round(labelW)
                        + " labelX=" + Math.round(labelX) + " ringCx=" + Math.round(ringCx)
                        + " ringR=" + Math.round(ringR) + " colW=" + Math.round(colW));
            }
            cv.drawText(routeLine, labelX, labelBase, pRoute);
        }

        /*
         * m299：这里原来画「下段：当前时间（左）+ 预计到达（右）」。
         *
         * 已按用户要求删除 —— 桌面已有时间卡，同一屏里时刻出现两次既占地方又
         * 让人分不清该看哪个。腾出的高度由 NavCardBands 按原比例还给上段与中段，
         * 所以这里不需要任何「补位」绘制：删掉就是放大。
         */
        /*
         * 读秒自刷新。原实现挂在 ClockWidget.onTick（分钟级）上根本看不见跳秒，
         * m84 起就是本 View 自己排队；m100 改成对齐整秒边界。
         */
        if (fading) postInvalidateDelayed(32L);
        else if (hasLight) postInvalidateDelayed(nextTickMs());
    }

    /**
     * 读秒重绘的等待时长：把帧对齐到「数字下一次真的会变」的时刻（m100）。
     * 夹在 [16, 250]：最少留一帧绘制时间，最多仍 250ms 一次，避免休眠把等待
     * 算成天文数字。
     */
    private long nextTickMs() {
        long ms = NavCardStore.nextTickMs();
        if (ms < 0L) {
            // 黄灯保底窗口内没有权威读秒时，直接排到窗口结束那一帧。
            long hold = NavCardStore.lightHoldMs();
            return hold > 0L ? Math.max(16L, hold) : 16L;
        }
        if (ms < 16L) return 16L;
        if (ms > 250L) return 250L;
        return ms;
    }

    /** 灯态交叉淡化：旧态三层淡出、新态三层淡入，数字不进渐变（语义即时）。 */
    private void drawLightFade(Canvas cv, float cx, float cy, float r, float p) {
        int aFrom = Math.round(255f * (1f - p));
        int aTo = Math.round(255f * p);
        for (int layer = 0; layer < 3; layer++) {
            float rr = (layer == 1) ? r * NAV_CORE_R : r;
            int cf = layerColor(fadeFromState, layer);
            if (cf != 0 && aFrom > 0) {
                Paint pf = fadeFrom[layer];
                pf.setColor(cf);
                pf.setAlpha(((cf >>> 24) * aFrom) / 255);
                cv.drawCircle(cx, cy, rr, pf);
            }
            int ct = layerColor(fadeToState, layer);
            if (ct != 0 && aTo > 0) {
                Paint pt = fadeTo[layer];
                pt.setColor(ct);
                pt.setAlpha(((ct >>> 24) * aTo) / 255);
                cv.drawCircle(cx, cy, rr, pt);
            }
        }
    }

    /**
     * 状态 × 层 → 颜色（与原 ClockWidget.navLayerColor 逐字一致）。
     * layer 0 = 外层亮灯色整圆 / 1 = 内层压暗深芯 / 2 = 无（m88 双层口径）。
     */
    private static int layerColor(int state, int layer) {
        if (state <= 0) return 0;
        if (layer == 0) return Ui.alpha(baseColor(state), 0.96f);
        if (layer == 1) return coreColor(state);
        return 0;
    }

    private static int baseColor(int state) {
        return state == 3 ? NAV_C_GREEN : (state == 2 ? NAV_C_YELLOW : NAV_C_RED);
    }

    private static int coreColor(int state) {
        return state == 3 ? NAV_CORE_GREEN : (state == 2 ? NAV_CORE_YELLOW : NAV_CORE_RED);
    }

    /** 圈内数字：只在值变化时拼串，绘制帧零分配。 */
    private void drawNumber(Canvas cv, int value, float cx, float cy, float size) {
        if (value != numValue) {
            numValue = value;
            numTextCache = String.valueOf(value);
        }
        pNum.setTextSize(size);
        pNum.getFontMetrics(fmNum);
        cv.drawText(numTextCache, cx,
                cy - (fmNum.ascent + fmNum.descent) * 0.5f, pNum);
    }

    /**
     * 黄灯无权威读秒时圈内两道圆头短横（m116）。
     * 留白会让人分不清「黄灯等新灯态」和「这块坏了」，按项目惯例「没有真实数据
     * 就写 --」：既说明有内容，又不编造秒数。
     */
    private void drawDash(Canvas cv, float cx, float cy, float r) {
        float len = r * 0.30f;
        float g = r * 0.17f;
        pDash.setStrokeWidth(Math.max(2f, r * 0.115f));
        cv.drawLine(cx - g - len, cy, cx - g, cy, pDash);
        cv.drawLine(cx + g, cy, cx + g + len, cy, pDash);
    }

    /** m649：上一次的类型串（只在变化时打 NavText 诊断日志）。 */
    private String lastNavTxtSig = "";

    private void ensurePaints(Context c) {
        if (paintsReady) return;
        paintsReady = true;
        int ink = Ui.TEXT;
        /*
         * m276：卡片底 + 描边。口径与 WidgetHost 完全一致——
         *  - 底色：Ui.CARD_TOP / CARD_BOTTOM（与其它卡同色，不另造一套）
         *  - 圆角：Ui.RADIUS_DP（全局唯一圆角）
         *  - 描边：GardenTone.edge（与负一屏 m184 统一：夜间 50% #303030 / 日间 10% 黑）
         *
         * 这里没有用 GradientDrawable 而是两个 Paint：本类全部用 Canvas 直绘，
         * 引入 Drawable 反而要处理 bounds/state，且卡面要在内容之前单独铺一层。
         * 渐变用一个 LINEAR_GRADIENT shader 实现，绘制时按当前高度建一次。
         */
        pCardFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        // m627（用户「导航卡片 39 米这一行在车机上太大」）：17sp → 15sp。
        // 这一行是卡内最大字（对照：路名 13sp medium、单位 11sp medium、全程剩余 11sp），
        // 17sp+BOLD 在 1280×720 的车机上顶得很满。保留 BOLD（距离要抢眼），只降字号。
        // m649（用户「缩小…道路上面一行的文字大小和粗细」）：字重 BOLD → Medium
        pBig = Ui.paint(c, 15, ink, 2);
        pDim = Ui.paint(c, 11, Ui.alpha(ink, 0.62f), 1);
        // m306：路名用实色加粗一档；全程剩余用更淡的一支（0.55）
        pMid = Ui.paint(c, 13, ink, 2);
        pRoute = Ui.paint(c, 11, Ui.alpha(ink, 0.55f), 1);
        /*
         * m312：路名胶囊的底 + 边。构造期建好，颜色在 onDraw 里按昼夜现算
         * —— 不能在这里 setColor：Ui/GardenTone 的值会随昼夜翻转变，
         * 而本 View 是常驻实例、不会重建（m307/m309 都踩过"构造期取色不更新"）。
         */
        pRoadPill = new Paint(Paint.ANTI_ALIAS_FLAG);
        pRoadPillEdge = new Paint(Paint.ANTI_ALIAS_FLAG);
        pRoadPillEdge.setStyle(Paint.Style.STROKE);
        pRoadPillEdge.setStrokeWidth(Math.max(1f, Ui.dpf(c, 1)));
        // m627（用户「红绿灯数字太粗大」）：BOLD → medium。
        // 圈内读秒是两位数窄场景，Roboto Bold 在深色圆底上会糊成一坨笔画；
        // 10019 同族的桌面导航卡一直用 medium，这里跟齐。
        pNum = Ui.paint(c, 13, 0xFFFFFFFF, 2);
        pNum.setTextAlign(Paint.Align.CENTER);
        pDash = stroke(0xFFFFFFFF, 2f);
        pDash.setStrokeCap(Paint.Cap.ROUND);
        pIconNight = tint(0xFFFFFFFF);
        pIconDay = tint(0xFF000000);
        // 盘沿用原口径：0.94 alpha 实心（m87/m88 参考图的双层盘）。
        pDiscRed = discPaint(NAV_C_RED);
        pDiscGreen = discPaint(NAV_C_GREEN);
        pDiscYellow = discPaint(NAV_C_YELLOW);
        pCoreRed = fill(NAV_CORE_RED);
        pCoreGreen = fill(NAV_CORE_GREEN);
        pCoreYellow = fill(NAV_CORE_YELLOW);
        pUnit = Ui.paint(c, 11, Ui.alpha(ink, 0.86f), 2);
        // m631：紧凑模式的中间车速。数字走与主页大字同一支字型（Ui.clockDigits 太瘦，
        // 这里沿用 pBig 的 typeface 口径），单位降一档、对比度也降，不跟数字抢。
        pSpeedFig = Ui.paint(c, 30, ink, 2);
        pSpeedFig.setTextAlign(Paint.Align.CENTER);
        pSpeedUnit = Ui.paint(c, 11, Ui.alpha(ink, 0.72f), 2);
        pSpeedUnit.setTextAlign(Paint.Align.CENTER);
        pLightIdle = Ui.paint(c, 0, 0x40FFFFFF, 0);
        pLightIdle.setStyle(Paint.Style.STROKE);
        pLightIdle.setStrokeWidth(Math.max(2f, Ui.dpf(c, 2.5f)));
        for (int i = 0; i < 3; i++) {
            fadeFrom[i] = fill(0xFFFFFFFF);
            fadeTo[i] = fill(0xFFFFFFFF);
        }
        /*
         * m300：把转向箭头图集也装上。
         *
         * 排查「箭头不见了」时发现：NavTurnArrows.install 全工程只有自检页调过，
         * 本 View 一直没装 —— 于是 draw() 在 atlas == null 时静默 return，
         * 导航卡从 m250 搬出来那天起就没画过贴图箭头。旧版之所以「看起来有箭头」，
         * 是因为它在时间卡里由 ClockWidget 画（那条路径装了图集）。
         *
         * 静默失败在这里特别坑：卡片其余部分都正常，只有左侧空一块，
         * 看起来像版式算错，而不是素材没装。install 是幂等 + 构造期调用，代价为零。
         */
        NavTurnArrows.install(c);

        // m677：车道条画笔 + 图集安装（幂等，构造期一次，onDraw 零分配）。
        pLaneBgAdvised = fill(0xFF4C90FF);
        pLaneBgPlain = fill(Ui.alpha(ink, 0.10f));
        pLaneIconAdvised = tint(0xFFFFFFFF);
        pLaneIconPlain = tint(0xFF88C7F4);
        LaneIcons.install(c);
    }

    /**
     * 盘沿画笔：0.94 alpha 实心（m87/m88 参考图的双层盘口径）。
     *
     * 这里**不走 Ui.paint** —— 那个工厂要设字号、要读 Prefs 的文字主色覆盖，
     * 而色盘既没有字也不该被「文字颜色」设置带跑偏；直接用裸 Paint 调 setColor。
     */
    private static Paint discPaint(int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Ui.alpha(color, 0.94f));
        return p;
    }

    private static Paint fill(int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        return p;
    }

    private static Paint stroke(int color, float widthPx) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(color);
        p.setStrokeWidth(widthPx);
        return p;
    }

    /** 位图按昼夜重着色（SRC_IN 保留 alpha 轮廓）。 */
    private static Paint tint(int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        p.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
        return p;
    }
}
