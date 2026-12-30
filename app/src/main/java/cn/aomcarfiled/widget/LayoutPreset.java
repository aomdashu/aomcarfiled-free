package cn.aomcarfiled.widget;

import android.content.Context;
import android.graphics.Rect;

import java.util.ArrayList;
import java.util.List;

import cn.aomcarfiled.ui.Ui;
import cn.aomcarfiled.data.NavCardStore;
import cn.aomcarfiled.data.NavigationLayoutPolicy;
import cn.aomcarfiled.data.Prefs;
import cn.aomcarfiled.data.TimeCardSizing;

/**
 * 布局预设。
 *
 * 原桌面是「格子绑定」的：每套预设由若干固定的格子组成，换布局时格子里放的东西
 * 跟着保留，而不是"把卡片重新流式排一遍"。
 *
 * 所以这里把几何算清楚：给定可用宽高，直接吐出每个格子的矩形和每条可拖动的边界。
 * 预设只描述几何，不管格子里放什么（那是 SlotGrid 的事）。
 *
 * 有界重写（2026-11-05）：只此一套版式，preset / ratio / flip / 权重都是单键存
 * （见 Prefs）——横竖双记忆与另三套预设已删。
 */
public final class LayoutPreset {

    /** 默认左图右栏（2026-11-03 用户确认）：地图位 + 右侧组件列，宽度够时开两列。 */
    public static final String DEFAULT = "split";

    public final String id;
    public final String name;
    public final String desc;
    /** 有没有地图位。有地图位的预设才有"地图 : 组件"那根主分隔条。 */
    public final boolean hasMap;

    /**
     * m409：「地图 + 单卡」两套（map_media / map_time）—— 原来的 duo。
     *
     * <h4>为什么单列一格也要算进 split 家族</h4>
     *
     * 这三套共用同一套几何引擎：左边地图位、右边组件列、中间一根可拖的竖白条。
     * 区别只在于"单卡定态"（一格固定放某张卡）还是"多卡"（按组件列表排）。
     * 把它们归成一族，主分隔、比例上下限、拖动分流全都不用各写一份。
     */
    public boolean isMapDualLike() {
        return "map_media".equals(id) || "map_time".equals(id);
    }

    /** 结构上属于"地图 + 右栏"家族（map_media/map_time/split 共用 split 引擎）。 */
    public boolean isSplitLike() {
        return isMapDualLike() || "split".equals(id);
    }

    /** 分隔条按实际含义分流：竖屏主分隔与 split/dash 的第一竖条拖的是地图比例。 */
    public boolean isMainDivider(boolean vertical, int index) {
        /*
         * m307：导航卡白条（NAV_GRIP_INDEX = -2）**不是**主分隔。
         *
         * 踩过的坑：下面 `index < 0` 那条本意是认竖屏主分隔的 -1，而 -2 也小于 0，
         * 于是导航白条被当成主分隔 —— 用户点一下它就走「点一下翻转」分支
         * （SlotGrid UP 里的 canFlip → callback.onFlip），比例被翻过去，
         * 表现就是「导航状态下点时间与音乐之间的小白条，布局被恢复」。
         * 这条白条只负责导航卡高度（nav_ratio），不该有任何「点一下」语义。
         */
        if (index == NavigationLayoutPolicy.NAV_GRIP_INDEX) return false;
        return index < 0 || (vertical && index == 0
                && isSplitLike());
    }

    public boolean hasSegmentDividers() {
        return false;
    }

    /**
     * 静态版 {@link #isSplitLike()}（调用方手上只有 id 字符串时用）。
     * m409：同样认 map_media / map_time 两套。
     */
    public static boolean isSplitLikeById(String id) {
        return "map_media".equals(id) || "map_time".equals(id) || "split".equals(id);
    }

    private LayoutPreset(String id, String name, String desc, boolean hasMap) {
        this.id = id;
        this.name = name;
        this.desc = desc;
        this.hasMap = hasMap;
    }

    public static List<LayoutPreset> all() {
        List<LayoutPreset> l = new ArrayList<>();
        /*
         * 四预设（2026-11-06 用户拍板，照野菜缩略图重开布局族；2026-11-07 起
         * 横竖屏共用一套，见 Prefs.keyOf）：
         *
         *   duo    主副：地图 + 一格（split 的单列定态独立成预设）
         *   split  一主2卡：地图 + 右栏两格（时间大卡上、音乐下）
         *   thirds 三卡布局（2026-11-06 用户拍板，原「三等分」）：悬浮高德 +
         *          音乐卡 + 时间大卡，三格横排/纵排
         *   dash   仪表盘（2026-11-07）：无地图位，时间大卡与媒体卡左右并排
         *
         * m89（2026-11-14 用户要求「桌面布局删除」+ 三张组件条截图）：底部组件条
         * 三套（mapbar / duo_bar / bar_grid）连同它们承载的 BottomBarView 一并
         * 删除。停在这三套上的旧配置由 byId 的兜底迁移落到 split，宿主再把归正后
         * 的 id 写回偏好（HomeActivity#populate）。
         */
        /*
         * m409（用户「主副布局改名，同时新增布局，地图+时间卡片和地图+音乐卡片」，
         * 选定方案 C）：把含义模糊的「主副（duo）」拆成两套写清内容的版式。
         *
         * <h4>为什么删 duo 而不是留着再加两套</h4>
         *
         * duo 的实际内容就是「地图 + 音乐卡」—— 与新增的「地图+音乐卡」完全重合，
         * 两套并存的唯一后果是用户在设置页看到两个长得一样、名字不同的选项。
         * 方案 C 是把 duo **原地拆成**这两套，不是加两套。
         *
         * <h4>老配置怎么办</h4>
         *
         * 存着 "duo" 的机器由 {@link #byId} 的兜底迁移落到默认版式，宿主再把
         * 归正后的 id 写回偏好 —— 与 m89 删三套组件条时同一套机制，不写迁移代码。
         * 这里额外把 duo 的 slotIds 行为等价保留在 map_media 里（单卡放音乐），
         * 所以用户视觉上只是换了个名字。
         */
        l.add(new LayoutPreset("map_media", "地图+音乐卡", "地图 + 音乐卡", true));
        l.add(new LayoutPreset("map_time", "地图+时间卡", "地图 + 时间大卡", true));
        l.add(new LayoutPreset("split", "一主二卡", "地图 + 音乐卡 + 时间大卡", true));
        return l;
    }

    /**
     * 按 id 取预设。
     *
     * 认不出来的 id 一律落到默认版式（不抛、不返回 null）—— 这一条同时承担了
     * "预设被删掉"的迁移：存着 quad 的老配置读出来就是默认版式，宿主再把
     * 归正后的 id 写回偏好，第二次启动就彻底干净了。
     */
    public static LayoutPreset byId(String id) {
        for (LayoutPreset p : all()) {
            if (p.id.equals(id)) return p;
        }
        return byIdOrDefault();
    }

    private static LayoutPreset byIdOrDefault() {
        for (LayoutPreset p : all()) {
            if (p.id.equals(DEFAULT)) return p;
        }
        return all().get(0);
    }

    /**
     * 放这么多个组件时开几张卡（含条内格）。
     *
     * split 家族恒等于卡列表数（封顶 6）：装不下就临时超装（行高压缩），
     * 卡不能丢（2026-11-03 用户拍板）。其余版式格子数固定，多出的卡收起。
     */
    public int slotCountFor(int widgetCount, Context c, int widthPx, int heightPx) {
        if ("map_media".equals(id) || "map_time".equals(id)) return 1;
        return Math.min(6, Math.max(2, widgetCount));
    }

    /** 宿主与缩略图共用卡数口径；固定卡缺失时保留可添加的空位。 */
    public int visibleSlotCount(Context c, int widgetCount, int width, int height, int trim) {
        int cap = capacity(c, width, height);
        boolean fixed = isMapDualLike();
        int hi = Math.min(cap, fixed ? cap : Math.max(1, widgetCount));
        return Math.max(0, Math.min(slotCountFor(widgetCount, c, width, height) - trim, hi));
    }

    /** 创建与摆放共用这一份编排，不能让几何寻找宿主尚未创建的固定卡。 */
    public String[] slotIds(int count, String[] available) {
        count = Math.max(0, count);
        String[] order = new String[count];
        java.util.Arrays.fill(order, "");
        /*
         * m409：原 duo 的"单卡固定放音乐"行为，现在归 map_media。
         * map_time 同样只有一格，但放的是时间卡 —— 两套因此长得一样、内容不同。
         *
         * 缺失时留空（不塞别的卡）：与「删除固定卡保留空位」同一口径，
         * 用户删掉音乐卡后，地图+音乐卡这套就只显示地图，不会莫名出现时间卡。
         */
        if ("map_media".equals(id)) {
            if (count > 0 && (available == null || contains(available, "media"))) {
                order[0] = "media";
            }
            return order;
        }
        if ("map_time".equals(id)) {
            if (count > 0 && (available == null || contains(available, "time"))) {
                order[0] = "time";
            }
            return order;
        }
        int at = 0;
        if ("split".equals(id)) {
            /*
             * m490（用户「横向小白条不能换卡位」）：右栏两卡的**先后必须跟着
             * 组件列表走**，不能写死 time→media。
             *
             * <h4>写死顺序会造成什么</h4>
             *
             * 右栏两条卡之间有一条横缝，点一下 = `swapSlots(0,1)`。那条路径会
             * 老老实实把 prefs 改成 `media,time`（磁盘上能看到），但 populate()
             * 再调本方法时，这里按写死的 time→media 重排一遍，顺序又被盖回原位 ——
             * 屏幕上纹丝不动。实测：点前 `widgets=time,media` 上格 TimeCard；
             * 点后磁盘 `widgets=media,time`，上格**还是** TimeCard。
             *
             * <h4>为什么不是简单照抄 thirds</h4>
             *
             * 不能直接 `pairOrder(order, count, available, "media", "time")`：
             * split 的右栏允许只有一张卡，也允许出现非 time/media 的卡（自定义
             * 组件）。所以取「available 的真实顺序」为序，只在缺卡时按
             * time→media 兜底，与下方 `available` 兜底循环共用同一个 at 游标。
             *
             * 这个坑 thirds 在 2026-11-14 已经踩过一次并修好（见上方 thirds 分支
             * 注释），当时漏了 split。
             */
            for (String cid : available == null ? new String[0] : available) {
                if (at == count) break;
                if ("time".equals(cid) || "media".equals(cid)) order[at++] = cid;
            }
            // 缺卡时按既有默认顺序补齐，保证「删掉一张仍保留空位」的老口径不变。
            for (String preferred : new String[]{"time", "media"}) {
                if (at == count) break;
                boolean placed = false;
                for (int k = 0; k < at; k++) if (preferred.equals(order[k])) { placed = true; break; }
                if (placed) continue;
                if (available == null || contains(available, preferred)) order[at++] = preferred;
            }
        }
        if (available != null) {
            for (String cid : available) {
                if (at == count) break;
                if ("split".equals(id) && ("time".equals(cid) || "media".equals(cid))) continue;
                order[at++] = cid == null ? "" : cid;
            }
        }
        return order;
    }

    /** order 前 at 位里是否已经放过 wanted（局部判重，避免与 contains 的语义混淆）。 */
    private static boolean contains(String[] ids, String wanted) {
        if (ids != null) for (String cid : ids) if (wanted.equals(cid)) return true;
        return false;
    }

    /**
     * m101（用户：「切换桌面布局后无法接续导航卡片」）：主副（duo）布局那
     * 1 格给谁。旧口径写死音乐卡，从三卡/一主2卡切过去，时间卡整张被收起，
     * 导航卡无处显示。现在导航进行中给时间卡（导航卡在钟面位置接续显示，
     * ClockWidget 场景机首帧即导航态），导航结束回音乐卡；组件里没有时间卡
     * 时维持音乐卡不动。纯函数：判断权在宿主，这里只管映射。
     */
    public static String duoSlot(boolean navActive, String[] available) {
        if (navActive && (available == null || contains(available, "time"))) return "time";
        return "media";
    }

    /**
     * 固定双卡版式的槽位编排（dash 与 thirds）。
     *
     * 两张卡都在时**先后跟随组件列表**：单击格间白条、长按把卡拖到另一格，
     * 都是先改列表顺序再重建，编排必须随之变化，否则交换等于白做。
     * 缺一张时回固定位、缺的那格留空 —— 不让剩下的卡跳到自己不熟的格子。
     */
    private static void pairOrder(String[] order, int count, String[] available,
                                  String first, String second) {
        boolean hasFirst = available == null || contains(available, first);
        boolean hasSecond = available == null || contains(available, second);
        if (available != null && hasFirst && hasSecond) {
            int at = 0;
            for (String cid : available) {
                if (at == count) break;
                if (first.equals(cid) || second.equals(cid)) order[at++] = cid;
            }
        } else {
            if (hasFirst && count > 0) order[0] = first;
            if (hasSecond && count > 1) order[1] = second;
        }
    }

    /** 一张卡的最小可用高度：低于它，卡的标题和值就会叠在一起（split 的行下限也是这个数）。 */
    private static final int CARD_FLOOR_H_DP = 84;

    /**
     * 当前几何下最多能摆几张卡。
     *
     * 这是"手动多摆一张"的上限，判据只有一条：每张卡至少还有 {@link #CARD_FLOOR_H_DP}
     * 高。再挤下去卡片自己会退到紧凑档，一行字都读不利索 —— 那就不该叫"摆得下"。
     *
     * 和 {@link #slotCountFor} 的分工：那个回答的是"这么多组件、这套版式**该**开几格"
     * （带产品取舍：不满 3 张不开第二列等等）；这个回答的是"物理上**能**塞几格"，
     * 不带取舍。用户手动要摆更多时，挡住他的应该只有物理边界。
     */
    public int capacity(Context c, int w, int h) {
        if (w <= 0 || h <= 0) return 1;
        int gap = Ui.dp(c, SlotGrid.GAP_DP);
        int rowMin = Ui.dp(c, CARD_FLOOR_H_DP);
        int rowsFit = Math.max(1, (h + gap) / (rowMin + gap));
        int colMin = Ui.dp(c, COL_MIN_DP);
        int cols = Math.max(1, Math.min(3, (w + gap) / (colMin + gap)));
        /*
         * 不扣掉"时间卡独占末列"那一格：独占列只放一张，按满列算会少报容量，
         * 让用户在明明还塞得下的时候被拦住。多报一格也不会真挤坏 —— frame()
         * 里任何一列装不下都会走 allocSplitRows 的压缩分支。
         */
        if ("map_media".equals(id) || "map_time".equals(id)) return 1;
        return Math.max(1, Math.min(6, cols * rowsFit));
    }

    /*
     * 分隔条的限位基准（dp）。
     *
     * 这三个数不是装饰，是"地图能缩多小、组件能被挤多窄"的物理边界。
     * 拖动限位和 frame() 吃同一组值 —— 手指停住的那一刻几何正好也到头，
     * 不会出现"还在拖、画面不动"的空档。
     */
    private static final int MAP_MIN_DP = 120;   // 地图位再小就只剩一个图钉
    /*
     * 92dp 现在只服务 {@link #capacity}：用户手动往右栏多摆卡时，判"物理上还塞得下
     * 几格"。它不参与 frame() 的列数决策了（2026-11-04 改判给 LANE_MIN_DP）。
     *
     * 历史：这个常量一度兼任两者。3al 时期因为 0.68 比例下右栏 202dp、两列各
     * 95dp，门槛 150dp 会把它判成"只够一列"，时间卡掉到 84dp 下限看不到时钟，
     * 于是压到 92 让它开两列。2026-11-04 用户重新定义了三等分布局——地图 2/3
     * 时右栏本来就该一列上下排，不再需要靠 114dp 的窄列硬凑两张并排。
     * 所以 92 退回"容量判断"本职，frame 用 150。
     */
    private static final int COL_MIN_DP = 92;
    /**
     * 一列卡最少要 150dp 宽。两个地方共用这一个数：
     *   ① ratioMax 的限位 —— 右栏整条不能被拖到比一列还窄；
     *   ② frame 的列数门槛 —— 右栏能切出几列，按每列 150dp 数。
     * 150dp 的依据是时间卡在窄列下仍摆得下「11月4日 周三」+ 大号时钟。
     */
    private static final int LANE_MIN_DP = 150;
    private static final int ROW_MIN_DP = 120;   // 组件行再矮，标题和副标题会叠在一起
    /**
     * split 单张卡片的最大宽度（dp，2026-11-03 用户确认 460）。
     *
     * 两处生效：① 组件不足 3 张开不出第二列时，把地图下限抬高到"屏宽−460"，
     * 卡片拉不爆；② 双列模式里钳单列宽度（超宽屏才有意义，720p 车机两列
     * 各 ~210dp 远够不着）。
     */
    private static final int COL_MAX_DP = 460;
    /** 设计上的比例偏好区间；物理边界更紧时以物理为准。 */
    private static final float RATIO_LO_V = 0.34f;
    private static final float RATIO_HI_V = 0.68f;
    private static final float RATIO_LO_H = 0.30f;
    private static final float RATIO_HI_H = 0.70f;

    /** 一条可拖动的边界。 */
    public static final class Grip {
        /** 细条的可视位置（内容区坐标），命中区由 SlotGrid 自行放宽。 */
        public final Rect rect = new Rect();
        /** true = 竖条，横向拖，改两侧的列宽；false = 横条，纵向拖，改行高。 */
        public final boolean vertical;
        /** 改的是第 index 与 index+1 条之间的那条缝（列或行）。 */
        public final int index;

        Grip(boolean vertical, int index) {
            this.vertical = vertical;
            this.index = index;
        }
    }

    /** 一次测量的结果：地图位、各组件格、可拖动的边界。 */
    public static final class Frame {
        public final Rect map = new Rect();
        public final List<Rect> slots = new ArrayList<>();
        public final List<Grip> grips = new ArrayList<>();
        /** 右栏列数（1–3）/ 桌面卡总数。SlotGrid 拖动换算行权重时要用。 */
        public int cols;
        public int rows;
        /**
         * 三卡布局里地图位落在第几格（0 起）。只有 thirds 会写非 0：
         * 地图位可以被白条换到中间或末格，SlotGrid 拼分段基数时要按它插位置。
         */
        public int mapSlot;
        /**
         * 槽位 → 卡 id 的编排（时间卡独占末列时非 null）。
         *
         * 多列时时间卡挪到最后一列做大样式，槽位顺序不再等于卡列表顺序；
         * SlotGrid 按 id 给子 View 找槽位，宿主的子 View 创建顺序不用跟着变。
         */
        public String[] order;
        /**
         * m250：导航卡的落位（导航态才有内容，非导航态 {@code navArea.isEmpty()}）。
         *
         * 关键：导航卡**不是** slots 里的一格 —— 它是把宿主那一格一分为二之后
         * 上面那半。slots 的元素个数、order 的长度、grips 的条数全部不变，
         * 于是持久化、卡编排、拖动索引这些路径天生免疫（需求「不新增持久化
         * Slot」「导航结束恢复原布局」靠的就是这一条）。
         */
        public final Rect navArea = new Rect();
        /** 导航卡嵌在第几格（-1 = 本帧没有导航卡）。 */
        public int navHostSlot = -1;
        /** 导航卡是否吃紧凑档（可用空间只够 68dp 时）。 */
        public boolean navCompact;
        /**
         * 导航卡底沿 + 缝的 y（-1 = 无导航卡）。SlotGrid 据此判断某条横缝是否被
         * 导航卡盖住 —— 盖住的那条不画、不响应拖动（导航期间「宿主与上一格之间」
         * 那条缝已经没有意义，宿主整个上沿被切走了）。
         */
        public int navBottomForGrip = -1;
        /**
         * m303：导航卡下沿那条**可拖白条**的矩形（内容区坐标）。
         *
         * 与 navBottomForGrip 的分工必须分清：
         * · navBottomForGrip 用来**丢掉**「宿主与上一格之间」那条被导航卡盖住的旧缝；
         * · 本字段是**新增的一条**，位置就在导航卡与时间卡之间那条真正的视觉缝上，
         *   专门用来调两者的高度比例。
         * 两者不是一回事，不能合并 —— 合并会把"跳过一条旧缝"和"新增一条白条"
         * 搅成同一个开关，将来谁改谁错。
         */
        public final Rect navGripArea = new Rect();
        /**
         * m502：换位档（导航卡在首卡之后）专用 —— 导航卡**上沿**那条白条。
         * 默认档导航卡在列顶，上方没有缝，此矩形为空。
         */
        public final Rect navGripTopArea = new Rect();

        public boolean hasNav() {
            return navHostSlot >= 0 && !navArea.isEmpty();
        }
    }

    public Frame frame(Context c, int w, int h, int gap, int slotCount, float ratio, boolean flip) {
        return frame(c, w, h, gap, slotCount, ratio, flip, null, null, null);
    }

    public Frame frame(Context c, int w, int h, int gap, int slotCount, float ratio, boolean flip,
                       float[] colWeights, float[] rowWeights) {
        return frame(c, w, h, gap, slotCount, ratio, flip, colWeights, rowWeights, null);
    }

    /**
     * @param ids 每个格位放的是哪张卡（顺序与 SlotGrid 的子 View 一致）。
     *            编排（时间卡独占末列）靠它识别时间卡；colWeights 已无版式使用，传 null。
     */
    public Frame frame(Context c, int w, int h, int gap, int slotCount, float ratio, boolean flip,
                       float[] colWeights, float[] rowWeights, String[] ids) {
        return frame(c, w, h, gap, slotCount, ratio, flip, colWeights, rowWeights, ids, 0);
    }

    /**
     * @param mapSlot 三卡布局里地图位所在格（0..2，其他版式忽略）。缺省 0 = 地图在最前，
     *                与 m98 及以前完全一致。
     */
    public Frame frame(Context c, int w, int h, int gap, int slotCount, float ratio, boolean flip,
                       float[] colWeights, float[] rowWeights, String[] ids, int mapSlot) {
        Frame f = new Frame();
        if (w <= 0 || h <= 0) return f;
        boolean land = w >= h;
        /*
         * m250：导航态判断只在这里做一次，各版式算完自己的几何后统一调
         * applyNav()。非导航时它什么都不做 —— 非导航路径的字节行为与改动前
         * 完全一致（渲染/拖动/落盘都不受影响）。
         */
        boolean navOn = NavCardStore.active(c);

        if (isSplitLikeById(id)) {
            /*
             * 竖屏排法：地图在上（flip 在下），副格下方单列 —— 左右分在
             * 720px 宽的竖屏上会把地图压成一条，上下分才是竖屏的"主副"。
             */
            if (!land) {
                layoutPortraitSplit(c, f, w, h, gap, slotCount, ratio, flip,
                        rowWeights, ids);
                if (navOn) applyNav(c, f);
                return f;
            }
            /*
             * 比例只有限位、没有"推过头就收起来"这第二种结局。
             *
             * 上一版在这里留了个出口：推过 0.74 就把组件列收成标签，地图铺满整屏。
             * 原桌面确实有这一手，但在 720p 车机上它更像一次误操作 —— 用户只想把
             * 地图调大一点，手指一过线，整列组件消失、屏幕只剩地图，退回还得再找
             * 那个细标签点一下。要"只看地图"的人本来就会去开高德，不需要桌面代劳。
             * 所以现在拖到底就停住（见 ratioMax），不再有第二个状态。
             */
            float lo = splitRatioMin(c, w, gap, false);
            float hi = ratioMax(c, w, gap, true);
            lo = Math.min(lo, Math.max(0.01f, hi - 0.001f));   // 窄屏兜底：区间不反转
            int mapW = Math.round((w - gap) * clamp(ratio, lo, hi));
            int colW = Math.max(1, w - mapW - gap);
            int n = Math.max(1, Math.min(6, slotCount));
            /*
             * 右栏恒一列（2026-11-06 用户拍板）：一主2卡 = 地图 + 上下两格，
             * "小白条向左拖会拖出第二列"的多列自适应删除。卡多摆不下时照旧
             * 超装（行高压缩，宁可每张变矮也不让卡消失）。
             *
             * 编排（2026-11-06 用户指定，照野菜图3）：一主2卡右栏 =
             * 「时间大卡」在上（占大格走盘档/全档）+ 其余卡按列表序排后面
             * （媒体卡紧随其下）；主副那 1 格 = 音乐卡。
             */
            String[] ord = slotIds(n, ids);
            f.order = ord;
            f.cols = 1;
            f.rows = n;   // dragRows 靠它把行下标映射回卡

            /*
             * m421：这里**不扣**导航卡占位。
             *
             * 第一版在这里扣了 navReserve，结果导航态下整列只剩 553px
             * （实测 273+144+124+两缝），比右栏 704px 少了 151px ——
             * 因为 applyNav → shrinkHost → NavColumnReflow **又会**扣一遍
             * 导航卡，两处重复扣减让所有卡一起被压穿。
             *
             * 正确的分工是：分配阶段只按「没有导航卡」的口径把列分完，
             * 导航占位的重排在 applyNav 里一次算清（那里能看到所有槽位的
             * 真实高度，也能按各卡下限重新分摊）。下限约束则交给
             * allocSplitRows 自己的 minPx —— 见下方 m421 注释。
             */
            int freeH = Math.max(1, h - gap * (n - 1));
            int[] rowH = allocSplitRows(c, freeH, n, gap, rowWeights, ord, navOn);
            int colLeft = flip ? 0 : mapW + gap;
            int mapLeft = flip ? w - mapW : 0;
            f.map.set(mapLeft, 0, mapLeft + mapW, h);
            int dx = flip ? (w - mapW - gap) : mapW;
            Grip g = new Grip(true, 0);
            g.rect.set(dx, 0, dx + gap, h);
            f.grips.add(g);

            int y = 0;
            int[] rowB = new int[n];
            for (int i = 0; i < n; i++) {
                int sh = Math.max(0, rowH[i]);
                f.slots.add(new Rect(colLeft, y, colLeft + colW, y + sh));
                rowB[i] = y + sh;
                y += sh + (sh == 0 || (i + 1 < n && rowH[i + 1] == 0) ? 0 : gap);
            }
            for (int j = 0; j < n - 1; j++) {
                Grip hg = new Grip(false, j);
                int gy = rowB[j];
                if (rowH[j] == 0) gy = Ui.dp(c, 8);
                else if (rowH[j + 1] == 0) gy = h - Ui.dp(c, 8) - gap;
                hg.rect.set(colLeft, gy, colLeft + colW, Math.min(h, gy + gap));
                f.grips.add(hg);
            }
            if (navOn) applyNav(c, f);
            return f;
        }

        // 未知 id 兜底空布局（byIdOrDefault 已把 id 归正，理论上来不了）。
        return f;
    }

    /**
     * m250：各版式几何算完之后，把导航卡插进宿主那一格。
     *
     * <p>做的事只有三件：①问策略要落位 ②宿主矩形上沿下移让出「导航卡高 + 缝」
     * ③把导航态的那条分隔条收起来。**slots 元素个数、order 长度、grips 条数
     * 一律不动** —— 这是「不新增持久化 Slot / 结束后原样恢复」的实现底线。
     */
    /**
     * m305：导航白条拖动期间的**实时比例**（&lt;0 表示没在拖）。
     *
     * <h4>为什么需要这个字段</h4>
     *
     * 用户「导航卡片和时间卡片之间的小白条不显示拖动动画，只显示拖动结果」。
     *
     * 根因：`applyNav` 读的是 `Prefs.navRatio(c)`，而 prefs 只在**松手时**写
     * （`onNavRatioChanged`）。拖动中 `SlotGrid.dragNavRatio` 确实把新值算出来了、
     * 也确实 `requestLayout()` 了，但几何复算时又从 prefs 读回旧值 ——
     * 于是画面一格不动，直到松手才"啪"地跳到位。这与主分隔（改成员字段 `ratio`、
     * frame 直接读它）的跟手行为不一致，用户看到的就是"没有动画只有结果"。
     *
     * <h4>为什么用静态字段而不是给 frame() 加参数</h4>
     *
     * `frame()` 有四个重载、被 SlotGrid 两处调用，加参数要穿透四层签名；
     * 而"正在拖谁"是全局单例状态（同一时刻只可能拖一条白条），
     * 静态字段语义正好，且不影响任何持久化路径 —— 松手后仍由 prefs 接管。
     *
     * 拖动结束必须清回 -1（见 {@link #clearLiveNavRatio}），否则下一次
     * 非拖动的重排会沿用旧值。
     */
    private static float sLiveNavRatio = -1f;

    /**
     * m504：拖动两卡白条时的**实时行权重**（null = 没在拖，读 Prefs）。
     *
     * <h4>为什么也要静态字段</h4>
     *
     * 与 sLiveNavRatio 同理：frame() 被 SlotGrid 多处调用，加参数要穿透四层
     * 签名；「当前在拖哪条白条」是全局单例状态。松手后由 Prefs 接管。
     *
     * <h4>为什么必须让几何层看到它</h4>
     *
     * 换位档两卡高度最终由 NavColumnReflow 按权重分配（见 Result.weights）。
     * 拖动中若这里仍是 pref 的旧值，画面就只在松手时才跳一下 —— 用户要的
     * 是拖的时候就跟着走。
     */
    private static float[] sLiveRowWeights;

    /** 拖动中设置实时两卡权重；null 等价于清除。 */
    public static void setLiveRowWeights(float[] w) {
        sLiveRowWeights = (w != null && w.length > 0) ? w.clone() : null;
    }

    /** 松手 / 手势取消时调用，让几何回到「读持久化值」的常态。 */
    public static void clearLiveRowWeights() {
        sLiveRowWeights = null;
    }

    /** 当前生效的两卡权重：拖动中优先用实时值，否则读 prefs。 */
    private static float[] liveRowWeights(Context c, int count) {
        float[] live = sLiveRowWeights;
        if (live != null && live.length == count) return live;
        float[] saved = cn.aomcarfiled.data.Prefs.splitRowWeights(c);
        return (saved != null && saved.length == count) ? saved : null;
    }

    /** 拖动中设置实时比例；传 &lt;=0 等价于清除。 */
    public static void setLiveNavRatio(float r) {
        sLiveNavRatio = r > 0f ? r : -1f;
    }

    /** 松手 / 手势取消时调用，让几何回到「读持久化值」的常态。 */
    public static void clearLiveNavRatio() {
        sLiveNavRatio = -1f;
    }

    /** 当前生效的导航比例：拖动中优先用实时值，否则读 prefs。 */
    private static float liveNavRatio(Context c) {
        float live = sLiveNavRatio;
        if (live > 0f) return live;
        return cn.aomcarfiled.data.Prefs.navRatio(c);
    }

    private void applyNav(Context c, Frame f) {        if (f.slots.isEmpty()) return;
        /*
         * m421：用 calDensity 而不是 density。
         *
         * NavigationLayoutPolicy 内部所有 dp 常量（NAV_*_DP、各卡下限）
         * 都要换成 px，必须与 Ui.dp 同一口径；用物理密度在低密度设备上
         * 会差 1.75/1.5 = 16.7%，实测音乐卡下限差 39px。
         */
        float density = Ui.calDensity(c);
        NavigationLayoutPolicy.Result r = new NavigationLayoutPolicy.Result();
        NavigationLayoutPolicy.compute(id, f.order, f.slots, f.map, density,
                liveNavRatio(c), cn.aomcarfiled.data.Prefs.navBelowFirst(c), r);
        if (!r.visible) return;
        /*
         * m302：窄列降档**取消**。
         *
         * 用户「左右移动小白条调整地图和组件的比例时，时间小卡片和导航卡片会有
         * 布局改变」，选定「彻底不缩放」。这段降档正是最明显的一处跳变：白条拖过
         * 300dp 那条线，导航卡整张从 96dp 缩到 68dp、字号跟着全变 —— 拖到临界点
         * 时来回抖两下能明显看到"卡片忽大忽小"。
         *
         * 为什么现在可以取消：降档原是为「三段式」设的（上段+中段+下段，窄列真的
         * 排不下）。m300 改成单行三列后，横向只要箭头 + 三行字 + 读秒圈，
         * 200dp 就能排；再窄也只是文字被截断，不需要整张卡变矮。
         *
         * 于是导航卡高度恒为 NAV_STD_DP，与卡片宽度完全解耦 —— 白条怎么拖，
         * 它的高度、字号、内部布局都不动。太窄时文字按 colW 截断（ellipsize）。 */
        /*
         * m504：把当前两卡权重交给几何层 —— 换位档导航卡夹在两卡之间时，
         * 两卡高度由 NavColumnReflow 按权重分配；不传的话拖白条只会被按
         * 旧比例摊回去，画面几乎不动。
         */
        if (f.slots.size() == 2) {
            /*
             * m687：没有拖过两卡权重时，导航态不能沿用非导航的「时间 1.6 : 音乐 1」
             * 默认分配 —— 导航卡再占掉顶部后音乐卡只剩 ~152.6dp 净高，低于
             * LYRIC_NAV_MIN_DP=172dp，一行歌词都显示不出来。按卡类型给导航默认
             * 权重（时间 0.40 : 音乐 0.60），让音乐卡默认拿到足够一行歌词的高度，
             * 时间卡仍保住表盘门槛。用户一旦手动拖过权重（落盘值非空）仍以用户值为准。
             */
            float[] savedW = liveRowWeights(c, 2);
            r.weights = savedW != null ? savedW
                    : cn.aomcarfiled.data.NavColumnReflow.defaultNavWeights(f.order);
        }
        f.navArea.set(r.nav);
        f.navHostSlot = r.hostSlot;
        f.navCompact = r.compact;
        NavigationLayoutPolicy.shrinkHost(r, f.order, f.slots, density);
        /*
         * m501：shrinkHost 会重摆 r.nav（换位档把它从列顶移到第一张卡之后），
         * 必须在它之后再同步一次 navArea —— 设在它之前的话，换位档下这里留着
         * 的还是列顶旧值，NavPanelView 就停在列顶不下来（实测画面纹丝不动）。
         * 默认档 shrinkHost 不改 nav 的 y，重复 set 无害。
         */
        f.navArea.set(r.nav);
        /*
         * 导航卡压在宿主原上沿，宿主被切掉的那段高度让原来的「宿主与上一格之间
         * 的缝」失效 —— 那条缝还在原来位置会横穿导航卡。按 Frame 的既有约定，
         * 缝的位置由 SlotGrid 按 slots 重算（见 onMeasure 的 keepV/行缝逻辑），
         * 这里只需把「导航卡盖住的那条横缝」标出来，由 SlotGrid 跳过绘制/命中。
         */
        f.navBottomForGrip = NavigationLayoutPolicy.navBottomWithGap(r, density);
        /*
         * m303：白条落在导航卡下沿与宿主上沿之间那条缝的**中心**上。
         *
         * 注意这里必须用「宿主被 shrinkHost 之后的上沿」= nav.bottom + 缝，
         * 而不是 r.nav.bottom 本身。第一版写成 r.nav.bottom 直接加缝的一半，
         * 结果白条落在 y=244，而导航卡实际下沿在 208 —— 差 36px，正好是缝宽
         * 以外的误差，用户点屏幕上看到的缝时命中不了（日志实测 gi=-1）。
         */
        {
            float d = Math.max(0f, density);
            int gapPx = Math.round(4f * d);
            int gripH = Math.max(1, Math.round(4f * d));
            // 宿主上沿 = 导航卡下沿 + 缝；白条就在这条缝的中线上。
            int seamTop = r.nav.bottom;
            int seamCy = seamTop + gapPx / 2;
            f.navGripArea.set(r.nav.left, seamCy - gripH / 2,
                    r.nav.right, seamCy - gripH / 2 + gripH);
            /*
             * m502：换位档导航卡上方还有一条缝（首卡下沿 ↔ 导航卡上沿），
             * 这里给它也放一根白条。默认档导航卡贴列顶，上方无缝，保持空。
             */
            f.navGripTopArea.setEmpty();
            if (r.navBelowFirst) {
                int topSeamCy = r.nav.top - gapPx / 2;
                f.navGripTopArea.set(r.nav.left, topSeamCy - gripH / 2,
                        r.nav.right, topSeamCy - gripH / 2 + gripH);
            }
        }
        /*
         * m423（用户「音乐卡和时间卡的小白条跑到了时间卡内」）：
         * shrinkHost 改完 slots 之后，必须把横缝矩形一起重算 —— 见 resyncRowGrips。
         */
        resyncRowGrips(f);
    }

    /**
     * m148 竖屏布局：地图在上（主分隔横条拖高度比例），下面一行「时间 | 音乐」
     * 双卡横排——竖缝拖两卡宽度（SegmentSizing 两段权重）、单击对调两卡。
     * 地图不在双卡的横排链里（f.mapSlot = -1，SlotGrid 的分段基数因此只有
     * 双卡两段）；上行高度由 {@link #ratioMaxDeck} 钳住（双卡行不矮过卡下限）。
     */
    private void layoutPortraitDeck(Context c, Frame f, int w, int h, int gap, float ratio,
                                    float[] rowWeights, String[] ids) {
        float lo = ratioMin(c, h, gap, false);
        float hi = ratioMaxDeck(c, h, gap);
        lo = Math.min(lo, Math.max(0.01f, hi - 0.001f));
        int mapH = Math.round((h - gap) * clamp(ratio, lo, hi));
        int rowTop = mapH + gap;
        f.map.set(0, 0, w, mapH);
        Grip main = new Grip(false, 0);
        main.rect.set(0, mapH, w, Math.min(h, rowTop));
        f.grips.add(main);
        f.order = slotIds(2, ids);
        int[] widths = cn.aomcarfiled.data.SegmentSizing.allocate(
                Math.max(1, w - gap), Ui.dp(c, 120), rowWeights, 2);
        int firstW = Math.max(1, Math.min(w - gap, widths[0]));
        f.slots.add(new Rect(0, rowTop, firstW, h));
        f.slots.add(new Rect(Math.min(w, firstW + gap), rowTop, w, h));
        Grip seg = new Grip(true, 0);
        seg.rect.set(firstW, rowTop, Math.min(w, firstW + gap), h);
        f.grips.add(seg);
        f.mapSlot = -1;   // 地图不在双卡横排链里：SlotGrid 分段基数只有双卡两段
        f.cols = 2;
        f.rows = 1;
    }

    /**
     * 竖屏主分隔的上限：双卡行至少要装下媒体/时间卡的下限（有歌词 182dp、
     * 无歌词 150dp，时间卡还有自己的盘档下限）——地图再大也不能把双卡压穿。
     */
    public static float ratioMaxDeck(Context c, int spanH, int gap) {
        float free = Math.max(1f, spanH - gap);
        boolean lyric = cn.aomcarfiled.data.MediaBridge.state().lyric.length() > 0;
        int need = Math.max(timeSlotMinimum(c), Ui.dp(c, lyric ? 182 : 150));
        float physical = 1f - (float) need / free;
        return Math.max(0.55f, Math.min(0.70f, physical));
    }

    /**
     * 三卡布局（原「三等分」，2026-11-06 用户拍板）：悬浮高德 + 音乐卡 +
     * 时间大卡。横屏三格横排（格0=地图位），竖屏三行纵排；格间小白条
     * 可拖可点：拖=改格权重，单击=对调相邻两格（格的内容由地图位与卡列表一起决定）。
     * 地图位也能被换到中间/末格（2026-11-15 用户要求：地图侧那条白条点了没反应），
     * 它的位置见 {@link Frame#mapSlot}；列表里缺卡就留在固定格。
     */
    private void layoutThirds(Context c, Frame f, int w, int h, int gap, int slotCount,
                              boolean land, float[] rowWeights, String[] ids, int mapSlot) {
        int count = Math.max(1, Math.min(2, slotCount)) + 1;
        f.order = slotIds(count - 1, ids);
        int mapAt = Math.max(0, Math.min(count - 1, mapSlot));
        f.mapSlot = mapAt;
        int span = land ? w : h;
        int actualGap = Math.max(0, Math.min(gap, span / (count - 1)));
        int[] sizes = cn.aomcarfiled.data.SegmentSizing.allocate(
                span - actualGap * (count - 1), Ui.dp(c, 120), rowWeights, count);
        int at = 0;
        for (int i = 0; i < count; i++) {
            int end = at + sizes[i];
            /*
             * 地图位可以被换到任意一格（m99）：格 0 不再是"永远是地图"。
             * slots 只装卡，顺序仍是「从左到右（竖屏上到下）跳过地图位」，
             * 所以 f.order 的长度与卡数对齐，SlotGrid 按 id 配对不用改。
             */
            if (i == mapAt) {
                if (land) f.map.set(at, 0, end, h);
                else f.map.set(0, at, w, end);
            } else if (land) {
                f.slots.add(new Rect(at, 0, end, h));
            } else {
                f.slots.add(new Rect(0, at, w, end));
            }
            if (i < count - 1) {
                Grip grip = new Grip(land, i);
                if (land) grip.rect.set(end, 0, end + actualGap, h);
                else grip.rect.set(0, end, w, end + actualGap);
                f.grips.add(grip);
            }
            at = end + actualGap;
        }
        f.cols = count;
        f.rows = count;
    }

    /**
     * split/duo 竖屏排法：地图在上（flip 在下），副格下方单列。
     * 主分隔条是横条，index 用 -1（SlotGrid 据此区分"竖屏主分隔"和普通行缝：
     * -1 走比例拖动，>=0 走行高拖动）。
     */
    private void layoutPortraitSplit(Context c, Frame f, int w, int h, int gap,
                                     int slotCount, float ratio, boolean flip,
                                     float[] rowWeights, String[] ids) {
        float lo = ratioMin(c, h, gap, false);
        float hi = ratioMax(c, h, gap, false);
        lo = Math.min(lo, Math.max(0.01f, hi - 0.001f));
        int mapH = Math.round((h - gap) * clamp(ratio, lo, hi));
        int listTop = flip ? 0 : mapH + gap;
        int mapTop = flip ? h - mapH : 0;
        f.map.set(0, mapTop, w, mapTop + mapH);
        int dy = flip ? (h - mapH - gap) : mapH;
        Grip g = new Grip(false, -1);
        g.rect.set(0, dy, w, dy + gap);
        f.grips.add(g);
        int n = Math.max(1, Math.min(6, slotCount));
        int listH = Math.max(1, h - mapH - gap);
        // 跟横屏时权重共用，卡的编排也必须共用；同时只保留本次实际显示的卡数。
        f.order = slotIds(n, ids);
        int freeH = Math.max(1, listH - gap * (n - 1));
        /*
         * 竖屏列表在地图下方、独立成段，导航卡占的是右栏那一列，不影响这里 ——
         * 传 false 让权重照常生效（竖屏没有"导航挤压导致丢卡"的场景）。
         */
        int[] rowH = allocSplitRows(c, freeH, n, gap, rowWeights, f.order, false);
        int y = listTop;
        int[] rowB = new int[n];
        for (int i = 0; i < n; i++) {
            int sh = Math.max(0, rowH[i]);
            f.slots.add(new Rect(0, y, w, y + sh));
            rowB[i] = y + sh;
            y += sh + (sh == 0 || (i + 1 < n && rowH[i + 1] == 0) ? 0 : gap);
        }
        for (int j = 0; j < n - 1; j++) {
            Grip hg = new Grip(false, j);
            int gy = rowB[j];
            if (rowH[j] == 0) gy = listTop + Ui.dp(c, 8);
            else if (rowH[j + 1] == 0) gy = listTop + listH - Ui.dp(c, 8) - gap;
            hg.rect.set(0, gy, w, Math.min(h, gy + gap));
            f.grips.add(hg);
        }
        f.cols = 1;
        f.rows = n;
    }

    /** 把外部权重对齐到 cols 长度；缺失或全零时等分。 */
    private static float[] normalize(float[] in, int cols) {
        float[] out = new float[cols];
        boolean ok = in != null && in.length == cols;
        if (ok) {
            for (float v : in) {
                if (!(v > 0f)) {
                    ok = false;
                    break;
                }
            }
        }
        for (int i = 0; i < cols; i++) out[i] = ok ? in[i] : 1f;
        return out;
    }

    private static float sum(float[] a) {
        float s = 0;
        for (float v : a) s += v;
        return s <= 0f ? 1f : s;
    }

    /**
     * split 家族没拖过时各卡的默认行高权重。
     *
     * 2026-11-06 调平（用户反馈"小时间"）：媒体 1.5 → 1.25、时间 1.0 → 1.25 ——
     * 单列两卡时旧默认让媒体拿走大半高度（其 182dp 下限又先扣走一块），
     * 时间卡被压到净高 96dp 只剩简档；两卡平权后时间格能摸到全档门槛。
     * 用户拖过权重则以拖动值为准，这里只管"没拖过"的第一眼。
     */
    public static float defaultSplitRowWeight(String id) {
        if ("media".equals(id)) return 1f;
        if ("time".equals(id)) return 1.6f;   // 时间大卡要盘档（用户 2026-11-06），权重向上偏
        if ("sys".equals(id)) return 0.85f;  // 只剩一行开关，比时钟/歌词矮一档
        if ("nav".equals(id)) return 0.9f;
        if ("mini".equals(id)) return 0.8f;
        if ("apps".equals(id)) return 0.7f;   // 一行图标不带应用名，矮格就够
        return 1f;   // 歌词卡
    }

    public static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    /**
     * split 专用拖动下限（地图侧最小比例）。
     *
     * 基础限位是地图 120dp；但当右栏开不出第二列时（组件不足 3 张），卡片
     * 宽度还要受 460dp 上限约束 —— 地图再小卡片就超宽了，此时把地图下限
     * 抬高到"可用宽 − 460dp"。能开两列时不抬：超过 460dp 的部分交给第二列
     * 消化。调用方自行保证 lo ≤ hi（窄屏上可能算反，frame/slotCountFor/
     * SlotGrid 三处已各自兜底）。
     */
    public static float splitRatioMin(Context c, int span, int gap, boolean allowTwoCol) {
        float lo = ratioMin(c, span, gap, true);
        if (allowTwoCol) return lo;
        float free = Math.max(1f, span - gap);
        float capLo = 1f - Ui.dp(c, COL_MAX_DP) / free;
        return Math.max(lo, capLo);
    }

    /**
     * 分隔条能拖到的最小比例（地图侧最窄）。
     *
     * span 是分栏方向上的可用像素（已扣掉内边距），gap 是两栏之间的间隔。
     * 取"设计偏好"与"地图最小尺寸"里更紧的那个；0.45 是兜底上限，
     * 保证再窄的屏幕也不会把区间算反。
     */
    public static float ratioMin(Context c, int span, int gap, boolean vertical) {
        float free = Math.max(1f, span - gap);
        float physical = Ui.dp(c, MAP_MIN_DP) / free;
        float aesthetic = vertical ? RATIO_LO_V : RATIO_LO_H;
        return Math.min(0.45f, Math.max(aesthetic, physical));
    }

    /**
     * 分隔条能拖到的最大比例（组件侧最窄）。
     *
     * 这里就是"限位器"本体：到位即停，没有越过之后的全屏/收起结局。
     * physical 这一项在小屏上是真的会生效的 —— 720p 上上下分栏只剩 480px 可用高，
     * 组件行留 120dp 就顶到 0.56，比设计值 0.70 紧得多；要是只按 0.70 限位，
     * 手指最后 30% 的行程里画面一动不动，拖起来像卡住了。
     */
    public static float ratioMax(Context c, int span, int gap, boolean vertical) {
        float free = Math.max(1f, span - gap);
        int need = Ui.dp(c, vertical ? LANE_MIN_DP : ROW_MIN_DP);
        float physical = 1f - need / free;
        float aesthetic = vertical ? RATIO_HI_V : RATIO_HI_H;
        return Math.max(0.55f, Math.min(aesthetic, physical));
    }

    /**
     * split 右栏一列的行高分配：下限优先，剩余按权重，总和严格等于 freeH。
     *
     * 单列/双列共用（见 frame 的 split 分支）。规则：
     *   1. 每行先拿自己的下限（媒体卡 182dp，其余 84dp）；
     *   2. 剩余高度按权重分；
     *   3. 普通卡封顶在"可用高度的一半"，超出的部分按权重退给同列还没到顶的卡；
     *      退不出去（同列都到顶）就留白，不硬撑。
     * 下限总和超支时，特护行（下限高于 84dp 的行）保住各自下限，其余行均摊
     * 剩余（每人至少 24dp）；连这也保不住就全体等比压 —— 宁可扁，不可溢出。
     *
     * 系统卡原来有 116dp 特护（"开关行 + 指标行"两段结构），指标行撤掉之后
     * 只剩一行开关，走通用下限即可（2026-11-03）—— 留着 116 就是白白撑高留空。
     *
     * 媒体卡 182dp 不是拍的：卡片净高比 slot 矮 32dp（宿主留的 16dp 上下
     * 内边距），歌词段要 150dp 净高才不退场（见 MediaCard 的分档），所以
     * slot 下限 = 150 + 32 = 182dp。低于它，"限最小"就限了个寂寞。
     *
     * 上限（2026-11-03 用户需求）：卡片高度不超过半屏，只有"音乐歌词大卡"和
     * "歌词大卡"两种能吃到全屏 —— 它们的内容本来就是"越多越高越好看"，而
     * 时间/导航/应用/开关这类卡拉满整屏只剩一大片空白。半屏按**可用内容区**
     * 算（扣掉顶栏和 Dock），不按物理屏高：物理屏的一半会把卡片顶到顶栏底下。
     *
     * 落位钳制的意义：已落盘的权重是"拖动那一刻"的产物，栏宽一变（拖地图、
     * 换密度）4:1 的绝对值就变了，旧数据会画出叠字的扁卡，这里按当前几何
     * 钳回下限。weights 为 null 时给按卡类型的建议值（媒体高、导航矮）。
     */
    private int[] allocSplitRows(Context c, int freeH, int count, int gap,
                                 float[] weights, String[] ids, boolean navOn) {
        int[] rowH = new int[count];
        if ("split".equals(id) && count == 2 && cn.aomcarfiled.data.CardPairSizing.matches(ids)) {
            boolean lyric = cn.aomcarfiled.data.MediaBridge.state().lyric.length() > 0;
            /*
             * m421：导航态下时间卡下限用**表盘档**门槛（CORE_HEIGHT_DP 106dp），
             * 不是普通下限 64dp。
             *
             * <h4>为什么原来会算错</h4>
             *
             * 这里一直用 timeSlotMinimum（64dp=140px），而项目里早就有一个
             * timeSlotMinimumNav（106dp）专门服务导航态 —— m349 加它就是为了
             * 「开导航前是表盘，导航中也保住表盘」。本分支漏用了它，实测日志
             * min0=140（64dp），时间卡因此允许被压到数字档，用户看到的正是
             * 「导航一来表盘就变形」。
             */
            int timeFloor = navOn ? timeSlotMinimumNav(c) : timeSlotMinimum(c);
            /*
             * m421：音乐卡下限抬高到「大卡存在门槛」。
             *
             * <h4>这是音乐卡被压穿的真正位置</h4>
             *
             * 一主二卡（split + 恰好两张卡）走的是 CardPairSizing 这条专用分支，
             * 不经过 allocSplitRows 后半段的 minPx 计算 —— 我在那边加的
             * mediaExistFloor 对这条路径完全不生效（实测改装后几何一字未变）。
             *
             * 原来这里是 150/182dp 内容下限，而 150dp 恰好 >= FULL_MIN_DP(140)，
             * 看起来"顺带"满足。但导航卡占位后 freeH 缩小，CardPairSizing.first
             * 在缺额过大时会越过下限往下压，最后落到 122dp（< 140）→ 整卡收起。
             */
            /*
             * m430：存在门槛取 COMPACT_MIN_DP(116dp)，不再取 FULL_MIN_DP(140)。
             * 这里问的是「这张卡还成不成立」，而去掉进度条后大卡到 116dp 仍完整。
             * 注意它与上面的 150/182dp **内容下限**是两个问题：内容下限保证
             * 「歌名放得下」，存在门槛只保证「别整卡消失」。两者取 max，
             * 所以数值上仍由 150 生效 —— 改这里是为了语义不错位，
             * 将来若内容下限下调，存在门槛会立刻接管。
             */
            int mediaExistFloor = Ui.dp(c, cn.aomcarfiled.data.MediaShape.COMPACT_MIN_DP)
                    + Ui.dp(c, WidgetHost.PAD) * 2;
            int min0 = "time".equals(ids[0]) ? timeFloor
                    : Math.max(Ui.dp(c, lyric ? 182 : 150), mediaExistFloor);
            int min1 = "time".equals(ids[1]) ? timeFloor
                    : Math.max(Ui.dp(c, lyric ? 182 : 150), mediaExistFloor);
            /*
             * m421：导航态下**不让落盘权重决定分配**，改为「下限优先」。
             *
             * <h4>为什么会丢卡</h4>
             *
             * CardPairSizing.first 在 weights 非空时直接按比例返回，完全不看
             * min0/min1。导航卡占位后 freeH 从 553px 缩到 409px，用户拖过的
             * 0.74/0.26 算出来音乐卡只剩 106px，低于新的 156dp 下限 →
             * collapseFirst 判定空间不足 → 第一卡撑满整列，音乐卡整张消失。
             *
             * <h4>为什么导航态忽略权重</h4>
             *
             * 权重是「没有导航卡时用户想要的分配比例」。导航卡是外力，它占位后
             * 可用空间本身变了，旧比例不再有意义；此时该按下限重新分 ——
             * 先保证两张卡都活着，剩下的才按默认权重（1.6:1）。
             *
             * 这正是用户提的「重新考虑三卡状态，导航卡不需要太多空间，
             * 时间卡保留表盘尺寸，音乐卡应该足够」。
             */
            /*
             * m500：导航态也尊重用户拖出来的权重。m421 这里写 `navOn ? null : weights`
             * 是为了防「旧比例把音乐卡压穿」，但那道风险现在由下面的 leastBoth
             * （+m429 的 1px 硬底线）彻底兜住了 —— leastBoth 会把 first 夹回
             * [f0, freeH−f1]，两张卡都活着。继续无视权重的代价是：用户拖两卡白条，
             * 落盘权重变了、画面却纹丝不动（实测 widgets 换了、bounds 不变同理）。
             * 现在权重照常用，越界部分交给 leastBoth 夹，既不丢卡又能调高度。
             */
            float[] wUse = weights;
            int first = cn.aomcarfiled.data.CardPairSizing.first(freeH, min0, min1,
                    defaultSplitRowWeight(ids[0]), defaultSplitRowWeight(ids[1]), wUse);
            int f0 = "time".equals(ids[0]) ? timeFloor : mediaExistFloor;
            int f1 = "time".equals(ids[1]) ? timeFloor : mediaExistFloor;
            /*
             * m422（用户「导航模式下要保留三卡同时存在，不能隐藏」）：
             * 导航态**绝不收起任何卡**，改用 leastBoth 一起压到下限。
             *
             * <h4>与非导航态的区别</h4>
             *
             * 非导航时用户拖小白条，本意就是「把一张拖没」，collapseFirst 的
             * 0/total 是对的。但导航卡是**外力**：它一出现就把用户摆好的卡弄没
             * 一张，用户明确禁止。所以这里分两条路。
             *
             * <h4>为什么不在 collapseFirst 里改</h4>
             *
             * 那会把「拖动收起」这个正常能力一起废掉（m410 用户要的就是拖到
             * 0 能收起）。语义该由调用点决定，不该改坏通用函数。
             */
            /*
             * m429（用户「整卡收起这个代码移除，组件不再通过小白条收起」）：
             * **一律走 leastBoth**，不再区分导航态。
             *
             * <h4>改了什么</h4>
             *
             * 原来非导航态用 {@code collapseFirst}：空间不足时第一张卡吞掉整列，
             * 另一张高度归 0 —— 用户拖小白条就能把一张卡「拖没」。
             * 现在两条路合并成一条，**两张卡永远都活着**，空间再紧也只是
             * 各按比例压到下限，绝不会出现整卡消失。
             *
             * <h4>为什么不再需要 navOn 分支</h4>
             *
             * m422 当时给导航态单开一条，是因为「非导航要保留拖到 0 收起」
             * 这个能力（m410 的需求）。用户这次明确取消该能力，两条路的前提
             * 就只剩一条 —— 留着分支只会让人误以为收起还生效。
             *
             * <h4>collapseFirst 函数本身保留</h4>
             *
             * 它在 {@code CardPairSizing} 里还有离线断言引用（自检验的是
             * 「低于下限时返回 0 或 total」这个纯函数语义）。删掉会让那套断言
             * 失去被测对象；保留但不再被布局调用，语义仍在文档里。
             */
            float landed = cn.aomcarfiled.data.CardPairSizing.leastBoth(
                    first, freeH, f0, f1);
            first = Math.round(landed);
            /*
             * 四舍五入可能把某一张推到 0，那等于收起。
             * 用「两张都 >= 1px」作硬底线 —— 整列再挤，两张卡也必须各留一点。
             */
            if (first < 1) first = 1;
            if (freeH - first < 1) first = freeH - 1;
            rowH[0] = first;
            rowH[1] = freeH - first;
            /*
             * m429：这两个分支上方已不可达 —— leastBoth + 1px 硬底线保证
             * 两张卡都有高度，不会出现「一张收成 0 另一张吞掉整列」。
             * 保留代码是为了明确「若将来又允许收起，缝该怎么让」，
             * 但当前布局永远走不到。
             */
            if (first == 0) rowH[1] += gap;
            else if (first == freeH) rowH[0] += gap;
            return rowH;
        }
        int minAll = Math.max(1, Ui.dp(c, 84));
        // 媒体下限按歌词状态分档（2026-11-06 时间大卡盘档配套）：有歌词 182dp
        // （歌词段要 150dp 净高），空态/无歌词 150dp——把高度让给时间大卡的盘。
        boolean mediaLyric = cn.aomcarfiled.data.MediaBridge.state().lyric.length() > 0;
        /*
         * m421（用户「放弃小卡，直接使用大卡」）：音乐卡下限取「内容下限」与
         * 「大卡存在门槛」的**较大者**。
         *
         * <h4>为什么必须加这一层</h4>
         *
         * 原来只有 150/182dp 内容下限（"歌名歌词放不放得下"）。小卡取消后，
         * 矮于 FULL_MIN_DP(140dp) 的音乐卡会整卡收起 —— 也就是说 150dp 这条
         * 线本身就保证了大卡成立，看似没问题。
         *
         * 但导航态下实测出问题：右栏 704px、导航 124px，freeH 只剩 553px，
         * 按 1.6:1 权重分给音乐卡只有 144px (96dp) —— 远低于 150dp 下限。
         * 说明 allocSplitRows 的压缩分支（freeH ≤ usedMin 时）把下限压穿了。
         * 显式把「大卡存在门槛 + 内边距」并入下限，让压缩分支也知道这张卡
         * 压不得：宁可从时间卡让，也不要让音乐卡消失。
         */
        /*
         * m421：音乐卡下限取「内容下限」与「大卡存在门槛」的较大者。
         * 注意：一主二卡（split + 两卡）走的是上面的 CardPairSizing 专用分支，
         * 不到这里；本处的 minMedia 服务三卡及以上与其它版式。
         */
        // m430：存在门槛 → COMPACT_MIN_DP(116dp)，理由同上处 mediaExistFloor。
        int mediaExistFloor = Ui.dp(c, cn.aomcarfiled.data.MediaShape.COMPACT_MIN_DP)
                + Ui.dp(c, WidgetHost.PAD) * 2;
        int minMedia = Math.max(Math.max(minAll, Ui.dp(c, mediaLyric ? 182 : 150)),
                mediaExistFloor);
        // 时间卡低于共享最小净高会整块退场，外框下限必须加回宿主两侧内边距。
        int minTime = timeSlotMinimum(c);
        int half = Math.max(minAll, freeH / 2);
        int[] minPx = new int[count];
        int[] maxPx = new int[count];
        int usedMin = 0;
        int slackRows = 0;
        int protectedUsed = 0;   // 特护行（下限 > 84dp）下限之和
        for (int i = 0; i < count; i++) {
            String cid = ids != null && i < ids.length ? ids[i] : "";
            boolean media = "media".equals(cid);
            // 只有媒体大卡和歌词大卡允许吃到全屏，其余封顶半屏。
            // 例外：时间卡独占一列（split 多列编排把它挪到末列做大样式）也吃全高
            // —— 2026-11-03 用户拍板"第二列为时间大卡片"，通高才有大卡的样子。
            boolean tall = media || "lyric".equals(cid)
                    || (count == 1 && "time".equals(cid));
            minPx[i] = media ? minMedia : ("time".equals(cid) ? minTime : minAll);
            maxPx[i] = tall ? freeH : half;
            usedMin += minPx[i];
            if (minPx[i] > minAll) protectedUsed += minPx[i];
            else slackRows++;
        }
        if (freeH <= usedMin) {
            int floor = Ui.dp(c, 24);
            int pool = freeH - protectedUsed;   // 非特护行能分到的总数
            if (pool >= floor * slackRows) {
                // 特护行保住下限，其余行均摊剩余
                int share = pool / Math.max(1, slackRows);
                int lastNonProtected = -1;
                int tot = 0;
                for (int i = 0; i < count; i++) {
                    if (minPx[i] > minAll) {
                        rowH[i] = minPx[i];
                    } else {
                        rowH[i] = share;
                        lastNonProtected = i;
                    }
                    tot += rowH[i];
                }
                if (lastNonProtected >= 0) {
                    rowH[lastNonProtected] = Math.max(floor,
                            rowH[lastNonProtected] + freeH - tot);
                }
            } else {
                // 连特护行都保不住：全体等比压到正好铺满
                for (int i = 0; i < count; i++) {
                    rowH[i] = Math.max(floor,
                            Math.round((float) freeH * minPx[i] / usedMin));
                }
                int tot = 0;
                for (int v : rowH) tot += v;
                rowH[count - 1] = Math.max(floor, rowH[count - 1] + freeH - tot);
            }
            protectTimeRow(c, freeH, gap, ids, rowH, NavCardStore.active(c));
            return rowH;
        }
        float[] rh = normalize(weights, count);
        if (weights == null && ids != null) {
            for (int i = 0; i < count && i < ids.length; i++) {
                rh[i] = defaultSplitRowWeight(ids[i]);
            }
        }
        int rem = freeH - usedMin;
        float wsum = sum(rh);
        for (int i = 0; i < count; i++) {
            rowH[i] = minPx[i] + Math.round(rem * rh[i] / wsum);
        }

        /*
         * 上限钳制 + 余量回分。
         *
         * 先按权重分，再把超过上限的行削到上限，削下来的高度按权重退给同一列
         * 里还没到顶的行（媒体/歌词卡的顶是全高，天然接得住）。一轮退不完就再
         * 来一轮 —— 因为比例分配是取整的，一轮通常差几像素。
         *
         * 退不出去只剩一种情况：整列都是普通卡且都到了半屏。这时**留白**，
         * 不把最后一张强行拉满：用户要的就是"卡片别超过半屏"，宁可下面空一块，
         * 也不要出现一张偷偷吃满整屏的卡。frame 那边因此不再做"最后一张吃余数"。
         */
        for (int i = 0; i < count; i++) {
            if (rowH[i] > maxPx[i]) rowH[i] = maxPx[i];
        }
        int tot = 0;
        for (int v : rowH) tot += v;
        int rest = freeH - tot;
        int guard = 0;
        while (rest > 0 && guard++ < 16) {
            float openW = 0f;
            for (int i = 0; i < count; i++) {
                if (rowH[i] < maxPx[i]) openW += rh[i];
            }
            if (openW <= 0f) break;   // 全到顶，余量留白
            int added = 0;
            for (int i = 0; i < count; i++) {
                int room = maxPx[i] - rowH[i];
                if (room <= 0) continue;
                int add = Math.round(rest * (rh[i] / openW));
                if (add > room) add = room;
                if (add <= 0) continue;
                rowH[i] += add;
                added += add;
            }
            if (added <= 0) {
                // 比例算下来全是 0（余量比行数还小）：挑第一张还有空间的行补 1
                for (int i = 0; i < count; i++) {
                    if (rowH[i] < maxPx[i]) {
                        rowH[i]++;
                        added = 1;
                        break;
                    }
                }
            }
            if (added <= 0) break;
            rest -= added;
        }
        protectTimeRow(c, freeH, gap, ids, rowH, NavCardStore.active(c));
        return rowH;
    }

    /** 外框口径逐项取整，必须与 WidgetHost 实际像素内边距相同。 */
    private static int timeSlotMinimum(Context c) {
        return Ui.dp(c, TimeCardSizing.MIN_HEIGHT_DP) + Ui.dp(c, WidgetHost.PAD) * 2;
    }

    /*
     * ========================================================================
     * m349（用户「导航模式根据当前模式调整显示，如果是表盘模式，导航后优先
     * 展示表盘时间」）：导航激活时，时间格的下限要抬高到**表盘档的门槛**。
     *
     * ── 问题 ──
     * 原来时间格只保 44dp 最小高度（timeSlotMinimum）。导航卡一占位，时间格
     * 被压到 44~105dp 区间 —— 那正好是**数字档**，于是用户在小卡/表盘之间
     * 拖好的表盘形态，一开导航就被打回数字。
     *
     * 用户要的是"形态不变"：既然开导航前是表盘，导航中也该优先保住表盘，
     * 宁可让别的卡让一点。
     *
     * ── 为什么两项门槛 ──
     *   · DIAL_FLOOR：表盘档门槛 CORE_HEIGHT_DP（106dp）—— 低于它就切数字档，
     *     这是 TimeCardSizing.compute 里 `dial = height >= CORE` 定的，抬到
     *     刚好这个值即可，多给无用。
     *   · 加 WidgetHost.PAD*2 是因为这里算的是**格子**高度，不含卡片行内边距。
     *
     * ── 只在导航态抬 ──
     * 非导航态保持原 44dp 下限：用户主动把时间卡拖矮是合法操作，那时就该降到
     * 数字/小卡档。只有在"导航抢了空间"这个非用户意图的情况下才保护形态。
     * ========================================================================
     */
    private static int timeSlotMinimumNav(Context c) {
        int dialFloor = Ui.dp(c, TimeCardSizing.CORE_HEIGHT_DP);
        int plain = timeSlotMinimum(c);
        return Math.max(plain, dialFloor + Ui.dp(c, WidgetHost.PAD) * 2);
    }

    /** 超装与半高钳制也要保住时间简档；否则再正确的默认下限仍会被后续分支压穿。 */
    private static void protectTimeRow(Context c, int freeH, int gap, String[] ids, int[] heights) {
        protectTimeRow(c, freeH, gap, ids, heights, false);
    }

    /**
     * m349：带导航态的版本。navOn 为真时下限抬到表盘门槛（见 timeSlotMinimumNav），
     * 让"导航一开、时间卡形态从表盘掉回数字"这件事不发生。
     */
    private static void protectTimeRow(Context c, int freeH, int gap, String[] ids,
                                       int[] heights, boolean navOn) {
        int time = -1;
        if (ids != null) {
            for (int i = 0; i < heights.length && i < ids.length; i++) {
                if ("time".equals(ids[i])) { time = i; break; }
            }
        }
        int minimum = navOn ? timeSlotMinimumNav(c) : timeSlotMinimum(c);
        if (time < 0 || heights[time] >= minimum) return;
        int otherCount = heights.length - 1;
        int target = freeH >= minimum ? minimum : 0;
        int remaining = freeH - target;
        if (target == 0 && otherCount > 0) {
            // 零高行两边的缝由 frame 一并移除，空出来的像素也归还给显示中的卡。
            remaining += gap * ((time > 0 ? 1 : 0) + (time + 1 < heights.length ? 1 : 0));
        }
        float[] weights = new float[otherCount];
        for (int i = 0, out = 0; i < heights.length; i++) {
            if (i != time) weights[out++] = Math.max(1, heights[i]);
        }
        int[] others = cn.aomcarfiled.data.SegmentSizing.allocate(remaining, 1, weights, otherCount);
        for (int i = 0, from = 0; i < heights.length; i++) {
            heights[i] = i == time ? target : others[from++];
        }
    }
    /**
     * m423：按重排后的 slots 重新摆放**横向**缝。
     *
     * <h4>为什么必须做</h4>
     *
     * f.grips 是 build 阶段按"导航占位前"的 slots 算出来的。applyNav 之后
     * 时间卡整块下移（上沿 180 → 214），那条横缝的 rect 还停在旧位置 ——
     * 它现在落在时间卡**内部**。SlotGrid 直接拿 f.grips 画条子、判命中
     * （不重算），于是白条横在时间卡里面。
     *
     * <p>m250 那段"跳过被导航盖住的横缝"判据是 {@code g.rect.centerY()}，
     * 而 g.rect 本身就是旧值，判据跟着失效 —— 它跳过的是"旧坐标下被盖住的
     * 那条"，新位置这条没人管。
     *
     * <h4>为什么不按"原缝位置"反推</h4>
     *
     * 第一版用原缝的 centerY 当参照找上下两格，一旦原坐标偏差大就找不到配对、
     * 把缝误判成"该列只剩一格"直接作废（自检就抓到了这个）。改成**纯按
     * slots 重建**：横缝本来就只是"同列相邻两格之间的那道 4dp"，与它原来的
     * 位置无关。这样 applyNav 挪多少次都能算对。
     */
    /**
     * 自检出口：让断言能直接验"重排后横缝落在两卡之间"。
     *
     * <p>不把 resyncRowGrips 改成 public，是为了让生产代码的可见面保持最小。
     */
    public static void resyncRowGripsForTest(Frame f) {
        resyncRowGrips(f);
    }

    private static void resyncRowGrips(Frame f) {
        if (f.grips.isEmpty() || f.slots.isEmpty()) return;
        /*
         * 先看有几条横缝要摆 —— 数量不变，只是位置要重算。
         * 做法：按左边界把 slots 分组（同列），组内按 top 排序，
         * 相邻两格之间就是一条缝。按原缝的先后顺序依次填回。
         */
        int need = 0;
        for (Grip g : f.grips) if (!g.vertical) need++;
        if (need == 0) return;

        /* 收集同列分组：用左右边界近似（同列两格的 left/right 相等）。 */
        java.util.List<Rect> rows = new java.util.ArrayList<>();
        for (Rect r : f.slots) {
            if (r.width() > 0 && r.height() > 0) rows.add(r);
        }
        /* 按列分组：左缘相同视为同列。 */
        java.util.Map<Integer, java.util.List<Rect>> byCol = new java.util.HashMap<>();
        for (Rect r : rows) {
            java.util.List<Rect> col = byCol.get(r.left);
            if (col == null) {
                col = new java.util.ArrayList<>();
                byCol.put(r.left, col);
            }
            col.add(r);
        }
        /* 每列内部按 top 排序，相邻两格之间产生一条缝。 */
        java.util.List<Rect> seams = new java.util.ArrayList<>();
        for (java.util.List<Rect> col : byCol.values()) {
            if (col.size() < 2) continue;
            java.util.Collections.sort(col, new java.util.Comparator<Rect>() {
                @Override public int compare(Rect x, Rect y) { return Integer.compare(x.top, y.top); }
            });
            for (int i = 0; i + 1 < col.size(); i++) {
                Rect up = col.get(i), down = col.get(i + 1);
                if (down.top <= up.bottom) continue;
                seams.add(new Rect(Math.max(up.left, down.left), up.bottom,
                        Math.min(up.right, down.right), down.top));
            }
        }
        /* 依次填回原横缝；多出来的（列里格数变少）收空。 */
        int k = 0;
        for (Grip g : f.grips) {
            if (g.vertical) continue;
            if (k < seams.size()) {
                g.rect.set(seams.get(k));
            } else {
                g.rect.setEmpty();
            }
            k++;
        }
    }
}