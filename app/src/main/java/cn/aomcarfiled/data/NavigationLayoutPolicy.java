package cn.aomcarfiled.data;

import android.graphics.Rect;

import java.util.List;

import cn.aomcarfiled.widget.LayoutPreset;
import cn.aomcarfiled.widget.WidgetHost;

/**
 * m250：导航卡在各版式里的落位策略。
 *
 * <h3>为什么要有这个类</h3>
 * 用户的需求原话：「不要把位于时间卡上方写死为固定屏幕坐标，而应作为布局系统中的
 * 默认优先级规则」。导航卡既然从时间卡内部搬出来了（{@code NavPanelView}），它就
 * 必须由父布局统一算位置、尺寸、间距 —— 固定坐标会在换版式/转屏/拖分隔条时立刻
 * 打架，而「谁的地盘里塞」这件事每套版式的答案都不一样：
 *
 * <pre>
 *   duo     地图 + 一格（音乐或时间）      → 唯一那格里扣
 *   split   地图 + 右栏 N 格（时间在最上） → 时间卡那格里扣
 *   dash    左右两列通高、无地图            → 含时间卡那列里扣
 *   thirds  地图 + 音乐 + 时间（格可换）    → 时间卡那格里扣
 *   portrait 地图在上 + 时间|音乐 双卡行    → 时间卡那格里扣
 * </pre>
 *
 * <h3>核心手法：拆分宿主槽位，不新增槽位</h3>
 * 只在「宿主那一格」内部一分为二（导航卡 + 原卡），**绝不往 {@code Frame.slots}
 * 里加新元素**。这一条是整个方案的安全阀：
 * <ul>
 *   <li>{@code slots.size()} 不变 → SlotGrid 的子 View 配对、缩略图、容量计算全都不受影响；</li>
 *   <li>{@code Frame.order} 长度不变 → 卡列表顺序、单击换位、拖动换位的口径不变；</li>
 *   <li>{@code Frame.grips} 不变 → 懒加载的分隔条数组、拖动索引映射不用改。</li>
 * </ul>
 * 结果就是需求里那几条硬约束天然成立：不新增持久化 Slot、不改用户保存的布局、
 * 结束后原样恢复 —— 因为持久化那侧压根没看见导航卡。
 *
 * <h3>高度从哪来</h3>
 * 只从宿主自己那一格里让出来，且宿主有下限（时间卡 44dp 净高 + 上下各 8dp 宿主内边距
 * = 60dp 外框）—— 于是「不许为显示导航卡强行恢复或扩大时间卡」这条自动成立：
 * 时间卡已经被用户拖到很矮时，让不出最小档（m655 起 80dp）就整卡不显示
 * （{@code visible=false}），而不是去挤别人的格子。
 *
 * <h3>零分配</h3>
 * {@link Result} 复用实例，面板每次测量调一次不产生垃圾。
 */
public final class NavigationLayoutPolicy {

    /**
     * 导航卡**标准**高度（m503 起固定值；navRatio 已不参与高度）。
     *
     * <p>m655（用户「主页导航卡片减少高度，在车机上空间大」）：96dp → 80dp。
     * 车机 160dpi 走 {@code Ui.CAL_DENSITY=1.75} 校准密度：168px → 140px，
     * 少占 28px（-16.7%），空间还给同列时间/音乐卡；卡内字号/读秒圈按 h
     * 等比缩到约 81%，不溢出。只影响主页导航卡，负一屏三栏卡用自身尺寸不受影响。
     */
    public static final float NAV_STD_DP = 80f;
    /** 导航卡**最小**高度：再矮三行文字与读秒圈就挤成一团，没有信息价值。 */
    /**
     * m370（用户「增加导航卡片的最小尺寸」，选定 68dp → 80dp）：
     * 导航卡被拖到最矮时的高度下限。
     *
     * <h4>为什么抬高</h4>
     *
     * 68dp 在 1.75 密度下净高约 56dp，三行内容（转向箭头 / 路名 / 距离）压进去后
     * 每行只剩十几 dp，箭头的圆圈也跟着缩到接近不可辨。用户希望最小档也要看得清，
     * 所以下限抬到 80dp —— 净高约 69dp，与标准档 96dp 之间留出「矮但仍完整」的一档。
     *
     * <h4>为什么不动 NAV_STD_DP(96dp)</h4>
     *
     * 标准档是默认观感的锚点，改了会让所有没拖过导航卡的用户升级后看到不一样的高度。
     * 这次只要求「最小值变大」，标准档保持原样。
     *
     * <h4>连带影响</h4>
     *
     * · {@code NavCardBands} 完全由实际像素高 h 驱动（无档位常量），会随之自动
     *   调整上下内缩，不需要改；
     * · {@code NavScalePolicy} 只截上限不截下限，80dp 下元素仍等比收缩，只是比
     *   68dp 时大一圈，符合「最小档也要看得清」的诉求；
     * · {@code hostFloorPx} 那套宿主下限与导航卡下限是两件事（前者限制宿主被挤到多矮，
     *   后者限制导航卡自己多矮），互不影响；
     * · 宿主空间不足 80dp 时导航卡会整体不出现（原有 AVAILABLE_HEIGHT_LIMIT 闸），
     *   这是有意的：宁可不出卡，也不出一张看不清的卡。
     */
    /*
     * m655：标准档已从 96dp 降到 80dp，与最小档同值 —— 即主页导航卡现在只有
     * 80dp 这一档（room 不足 80dp 时整卡不显示，不再有更矮的压缩档）。
     */
    public static final float NAV_COMPACT_DP = 80f;
    /**
     * m309：navRatio 的**固定换算基准**（dp）。
     *
     * <p>为什么是 282：m303 定默认比例 0.34 时，拍的是「96dp 导航卡 ÷ 282dp 宿主高」。
     * 把分母固定下来，0.34 × 282 = 95.9 ≈ 96dp，升级后观感逐像素不变。
     *
     * <p>为什么不继续用宿主实时高度：那会让导航卡跟着「时间/音乐之间的行缝」
     * 一起长缩（用户 2026-12-01 报的就是这个）。比例必须乘一个不随拖动变化的
     * 常量，才算「只控制导航卡自己」。
     */
    public static final float NAV_BASE_DP = 282f;
    /**
     * m303：白条专用 grip 的哨兵 index。
     *
     * 既有约定：-1 = 竖屏主分隔（比例）、>=0 = 行列缝（权重）。导航卡这条白条
     * 既不是主分隔也不是行列缝，用一个负哨兵把它分流出去。
     */
    public static final int NAV_GRIP_INDEX = -2;
    /** 导航卡与宿主卡之间的缝（比桌面 4dp 细缝略宽 —— 它是两块不同性质的卡）。 */
    public static final float NAV_GAP_DP = 4f;

    /*
     * m501：导航会话内锁定的让位量（px）。
     *
     * 用户要「拖导航白条只伸缩导航卡、下面两卡不动」。m420 的 shrinkHost 用
     * 实时 nav 高重排两卡，破坏了该行为。这里在导航卡**首次出现**时按其初始
     * 高度锁一份让位量，整段导航期间复用；拖白条只改 navH（nav 矩形），
     * 两卡按锁定的 reservedNeed 摆放，恒定不动。
     *
     * 为什么是静态：同一时刻只有一段导航会话，frame() 被反复调用算同一段
     * 会话的几何；锁存值必须活过单次 compute/shrinkHost 调用（与 LayoutPreset
     * 的 sLiveNavRatio 同理）。退出导航时由宿主 resetReservedNeed() 清零，
     * 下次进入重新锁存当前高度。
     */
    private static int sReservedNeed = -1;
    /** m748：记录锁存让位量时的密度，避免预览/低密度先锁存后与真实 CAL_DENSITY 不一致导致重叠。 */
    private static float sReservedDensity = -1f;

    /** 退出导航时清零，使下次进入重新锁定让位量。 */
    public static void resetReservedNeed() {
        sReservedNeed = -1;
        sReservedDensity = -1f;
    }

    /** 仅供离线断言/自检注入；正常路径由 compute 首次锁存。 */
    public static int reservedNeedForTest() {
        return sReservedNeed;
    }

    private NavigationLayoutPolicy() {
    }

    /** 一次计算的结果。字段可读，写入只在本类内。 */
    public static final class Result {
        /** 导航卡矩形（内容区坐标）。visible=false 时内容无效。 */
        public final Rect nav = new Rect();
        /** 宿主槽位下标（对应 Frame.slots 的下标）；-1 = 这套版式容不下导航卡。 */
        public int hostSlot = -1;
        public boolean visible;
        public boolean compact;
        /** 宿主原矩形（便于调用方按需还原/校验）。 */
        public final Rect host = new Rect();
        /**
         * m501：本次为导航卡锁定的让位量（nav 高 + 缝，px）。
         * shrinkHost 用它而非实时 nav 高来摆两卡 —— 拖白条只伸缩 nav 本身，
         * 两卡位置恒定（见类级锁存字段的说明）。
         */
        public int reservedNeed;
        /**
         * m501：导航卡是否摆在第一张卡之后（两档切换）。false = 列顶（默认），
         * true = 第一张卡下方、第二张卡上方。由 Prefs.navBelowFirst 决定。
         */
        public boolean navBelowFirst;
        /**
         * m504：列内各卡的高度权重（与 shrinkHost 的 srcIdx 顺序一致，可为 null）。
         *
         * <h4>为什么必须传进几何层</h4>
         *
         * 换位档导航卡夹在两卡之间，两卡高度最终由 NavColumnReflow.reflowWeighted
         * 按「上一帧 slots 高度」比例分配 —— 那是个自引用：拖白条写进 rowWeights
         * 后，allocSplitRows 算出的高度又被按旧比例摊回去，实测手指走 74px、
         * 时间卡 259→268 就停住（权重看起来"没生效"）。
         * 有这份权重时按它分配，用户拖出来的比例才会真正落到几何上。
         */
        public float[] weights;

        public void clear() {
            nav.setEmpty();
            host.setEmpty();
            hostSlot = -1;
            visible = false;
            compact = false;
            reservedNeed = 0;
            navBelowFirst = false;
            weights = null;
        }
    }

    /**
     * 算导航卡的落位。
     *
     * @param presetId 版式 id（duo/split/thirds/dash/portrait）
     * @param ids      当前槽位编排（Frame.order；用于找时间卡在哪一格）
     * @param slots    Frame.slots（只读，本类不改）
     * @param mapRect  地图位（用于越界防御；dash 为空矩形）
     * @param density  屏幕密度
     * @param out      复用结果对象
     */
    public static Result compute(String presetId, String[] ids, List<Rect> slots,
                                Rect mapRect, float density, Result out) {
        return compute(presetId, ids, slots, mapRect, density, -1f, false, out);
    }

    /**
     * @param navRatio 导航卡占宿主高度的比例；&lt;=0 表示用默认档（NAV_STD_DP）
     */
    public static Result compute(String presetId, String[] ids, List<Rect> slots,
                                Rect mapRect, float density, float navRatio, Result out) {
        return compute(presetId, ids, slots, mapRect, density, navRatio, false, out);
    }

    /**
     * m501：带「导航卡是否在第一张卡之后」档位的完整入口。
     */
    public static Result compute(String presetId, String[] ids, List<Rect> slots,
                                Rect mapRect, float density, float navRatio,
                                boolean navBelowFirst, Result out) {
        out.clear();
        if (slots == null || slots.isEmpty() || density <= 0f) return out;

        int host = hostSlotFor(presetId, ids, slots.size());
        if (host < 0 || host >= slots.size()) return out;
        Rect r = slots.get(host);
        out.hostSlot = host;
        out.host.set(r);
        if (r.width() <= 0 || r.height() <= 0) return out;

        float stdPx = NAV_STD_DP * density;
        float compactPx = NAV_COMPACT_DP * density;
        float gapPx = NAV_GAP_DP * density;

        /*
         * 能让出多少：宿主高度 − 宿主自身下限 − 之间的缝。
         * 注意下限是「外框」口径：时间卡净高 44dp 是卡自己算的，槽位比卡多出
         * 宿主上下内边距各 8dp，所以外框下限 = 44 + 16 = 60dp。早先这里写成
         * 14dp×2 是记岔了（WidgetHost.PAD 是 8 不是 14），会让「导航卡算得下、
         * 时间卡其实已经被压穿下限」—— 实测会看到时间卡只剩一条缝。
         */
        /*
         * m303：导航卡高度不再固定，改为「宿主高度 × navRatio」。
         *
         * 上限 room = 宿主高 − 宿主自身下限 − 缝：导航卡再贪心也不能把时间卡
         * 压穿它的最小高度。下限 compactPx（68dp）：再矮三行文字与读秒圈就
         * 挤成一团。落在这个区间之外时**夹住**，不是隐藏 —— 用户拖白条拖到头
         * 应该是"到头了"，不是"卡片突然消失"。
         */
        /*
         * m420（用户「导航卡出现时，时间小卡保留内容，减少音乐卡高度」）：
         * 上限从「宿主自己能扣多少」改成「**同列可让总量**」。
         *
         * <h4>旧口径的缺陷</h4>
         *
         * 旧值是 `r.height() - 宿主下限 - 缝`，只算宿主一张卡能让多少。
         * 于是导航卡高度完全由时间卡买单：103dp 的导航卡把时间卡从 200dp
         * 直接压到 93.7dp 外框（77.7dp 净高），低于 MINI_DATE_MIN_HEIGHT_DP，
         * 日历被让位 —— 正是用户报的"时间小卡内容没了"。而同一列的音乐卡
         * 201.7dp 一动不动，明明空间都堆在它身上。
         *
         * <h4>现在怎么算</h4>
         *
         * 右栏总高 − 同列**每一张卡**的下限之和 − 缝 = 这一列真正能交出来的
         * 高度。用户选定：导航卡最大到「时间卡 104dp + 音乐卡 72dp 之后剩下的
         * 空间」，拖到头就是到头，不再压穿别人。
         *
         * 单卡列（map_media / map_time 只有一格）时同列只有宿主自己，
         * columnRoomPx 退化成旧口径，行为不变。
         */
        /*
         * 上限取 columnRoomPx（整列可让总量）**单独**，不再与「宿主单卡高度减缝」
         * 取 min —— 那是第一版的写法，一取 min 就等于把同列让位整个抹掉：
         * 宿主自己只有 350px 高，min 之后上限恒为 350−7，音乐卡那 227px
         * 的可让量根本进不来。整列口径已经包含宿主自己的高度，无需二次夹。
         */
        float room = columnRoomPx(ids, host, slots, density);
        if (room < compactPx) {
            // 整列都装不下最小档：整张不显示，绝不外溢到地图/别的卡上。
            out.visible = false;
            return out;
        }
        /*
         * m309（用户「导航模式下，移动时间和音乐之间的小白条会同时影响导航卡片，
         * 改为不影响」）：导航卡高度**不再按宿主当前高度换算**。
         *
         * <h4>原来的算法错在哪</h4>
         *
         * m303 写的是 `wanted = r.height() * navRatio`，而 `r` 是宿主那一格
         * **当前**的矩形。拖「时间 / 音乐」那条行缝时，时间卡变高变矮，
         * 宿主矩形跟着变 —— 导航卡高度 = 宿主高 × 比例，于是它也跟着长缩。
         * 用户拖的是两张卡之间的缝，屏幕上却有三样东西在动。
         *
         * <h4>现在用固定基准</h4>
         *
         * 比例始终乘同一个基准高度 {@link #NAV_BASE_DP}（282dp，即 m303 定
         * 0.34 默认值时的那个原始宿主高：96 ÷ 0.34 ≈ 282）。这样：
         *   · 默认档仍算出 96dp，升级后观感逐像素不变；
         *   · 拖行缝只改卡本身，导航卡纹丝不动；
         *   · 拖导航白条只改导航卡，两张卡纹丝不动。
         *
         * 上限仍由 `room` 夹住（宿主被压矮时导航卡不能反把时间卡压穿），
         * 下限仍是 compactPx —— 这两条是空间约束，与"谁跟谁联动"无关。
         */
        /*
         * m503：用户「放弃导航卡可以修改高度，只保留换位」——高度固定标准档，
         * 不再读 navRatio（nav_ratio 存值继续兼容但不生效，避免老用户升级后跳变）。
         * m655：标准档 96dp → 80dp（用户「主页导航卡片减少高度，在车机上空间大」）。
         */
        float wanted = stdPx;
        float navHf = Math.max(compactPx, Math.min(room, wanted));
        /*
         * 只有「夹到下限」才算紧凑档。夹到上限不算 —— 那是用户主动拖大，
         * 卡片仍能正常显示全部内容，只是不能再高了。
         */
        out.compact = navHf <= compactPx + 0.5f;
        int navH = Math.round(navHf);
        if (navH <= 0) return out;
        /*
         * m498：导航卡锚定「组件列顶部」而不是宿主卡顶部。
         * 为什么必须这样：宿主是 time 卡，widgets=media,time 时 time 在下格
         * (top≈357)，若按宿主 top 摆导航卡，它就掉到下半区压住两卡之间的横缝，
         * SlotGrid 据此把那条横缝判成「被导航卡盖住」删掉 —— 用户看到的就是
         * 「导航态横条消失、不能换位」。列顶 = 宿主与同列伙伴的最小 top，
         * 导航卡钉在这里才恒在右列最上方，与 m498「锚定组件列顶部」一致。
         * shrinkHost 的 y=colTop+need 用的也是同一列顶，两者天然对齐。
         */
        int colTop = r.top;
        for (int i : columnMates(host, slots)) {
            Rect m = slots.get(i);
            if (m.top < colTop) colTop = m.top;
        }
        /*
         * m501：锁定让位量。首次进入导航（sReservedNeed=-1）时按当前 navH 锁存，
         * 整段会话复用；拖白条时 navH 随 navRatio 变，但这里不再改锁存值 ——
         * 于是 nav 矩形伸缩，两卡让位恒定。
         */
        int needPx = navH + Math.round(gapPx);
        if (sReservedNeed <= 0 || Math.abs(sReservedDensity - density) > 0.01f) {
            sReservedNeed = needPx;
            sReservedDensity = density;
        }
        out.reservedNeed = sReservedNeed;
        /*
         * m501：compute 里 nav 始终先按列顶占位（room 判定、越界防御都用这个
         * 位置）。true 档的最终 y 由 shrinkHost 摆完第一张卡后覆盖 —— 那里才
         * 知道第一张卡重排后的实际高度。
         */
        out.navBelowFirst = navBelowFirst;
        out.nav.set(r.left, colTop, r.right, colTop + navH);
        out.visible = true;

        // 越界防御：与地图位相交说明哪一步算歪了，宁可不出卡也不要压在图上。
        if (mapRect != null && Rect.intersects(out.nav, mapRect)) out.clear();
        return out;
    }

    /**
     * 导航卡该嵌进哪一格的「宿主」。
     *
     * <p>优先级（用户口径「默认位于时间卡上方」）：
     * <ol>
     *   <li>时间卡所在的格 —— 五套版式里时间卡都是最该让位的那张（导航信息比
     *       时钟更即时，而且用户本来就习惯了「导航时时钟让位」的老行为）；</li>
     *   <li>没有时间卡时退到第 0 格（duo 的音乐卡 / 其它版式的首格）。</li>
     * </ol>
     * dash 原本还有一条「两侧等高取左列」的分支，实际几何里 dash 就是两列通高、
     * 高度相等，取 indexOf 的结果已经等于取左，故不再单列分支。
     */
    public static int hostSlotFor(String presetId, String[] ids, int slotCount) {
        if (slotCount <= 0) return -1;
        /*
         * m500（用户「导航态时间/音乐不能换位也不能调高度」）：
         * 根因是本方法恒返回 time 的下标，shrinkHost 再把宿主钉到导航卡正下方
         * 第一格 —— 于是无论 widgets 怎么换，time 永远在上、media 永远在下，
         * 落盘顺序与画面相反。用户要「释放导航卡、下面两卡自由换位」，
         * 宿主（贴导航卡、享有保高特权）应跟着当前第一格走，即 slot 0。
         * 换位后 order[0] 是谁，谁就是宿主，高度也随卡一起搬（m491）。
         */
        return 0;
    }

    /**
     * 宿主卡的外框下限（像素）：导航卡最多只能把它挤到这个高度。
     *
     * <p>数值与 {@code LayoutPreset.allocSplitRows} 里的下限逐个对齐 —— 两边算的是
     * 同一件事（这张卡最低还能不能看），对不上就会出现「布局算得下、卡自己退场」。
     */
    public static int hostFloorPx(String[] ids, int host, float density) {
        String id = (ids != null && host >= 0 && host < ids.length) ? ids[host] : "";
        if (id == null) id = "";
        if ("time".equals(id)) {
            /*
             * m419（用户「导航卡片会导致时间卡片不显示小卡内容」）：下限从
             * MIN_HEIGHT_DP(64dp) 抬到 MINI_DATE_MIN_HEIGHT_DP(88dp)。
             *
             * 为什么 64dp 不够：64dp 只保证时间卡不整卡收起，但导航卡一占位
             * 就把它压到这里 —— 日历 22dp 占掉后时钟盒只剩 42dp，日期被
             * ClockWidget 的 bare 判定撤掉，屏幕上是半张残卡。留 88dp 才能
             * 让「时间 + 日历」都落地（推导见 TimeCardSizing.MINI_DATE_MIN_HEIGHT_DP）。
             *
             * 为什么不是"导航卡无条件让路"：room < compactPx 时导航卡整张
             * 不显示，这是用户明确选的优先级 —— 宁可少一张导航卡，也不交出
             * 一张看不清内容的时间卡。
             */
            /*
             * m505（用户「导航模式下，时间卡片无法压缩」）：CORE_HEIGHT_DP(106dp)
             * → MIN_HEIGHT_DP(64dp)，导航态时间卡可以真正压小。
             *
             * <h4>为什么原来卡住</h4>
             *
             * m421 为了「保留表盘尺寸」把这里定在 106dp = CORE_HEIGHT_DP，那正是
             * TimeCardSizing 里**表盘档与小卡档的分界**（MINI_MAX_HEIGHT_DP）。
             * 于是拖白条最多压到 106dp×1.75+PAD×2 = 214px 就停，用户实测
             * 「时间卡片无法压缩」。
             *
             * <h4>现在为什么放开</h4>
             *
             * 用户已在 m505 明确选择「压到 64dp 整卡下限」：低于 106dp 时时间卡
             * 退成数字小卡（横向时间+天气、无日期行），这是主动拖出来的结果，
             * 不是被导航卡偷偷压变形 —— 与 m421 要防的「表盘莫名变形」不是
             * 同一件事。自动挤压与主动拖动共用这个下限，行为一致。
             *
             * 下限仍取 MIN_HEIGHT_DP 而不是更小：低于它 TimeCardSizing.compute
             * 会整卡收起（visible=false），三卡同存约束（m422）不允许。
             */
            return Math.round(TimeCardSizing.MIN_HEIGHT_DP * density)
                    + Math.round(WidgetHost.PAD * density) * 2;
        }
        if ("media".equals(id)) {
            /*
             * 内容下限（150/182dp）保持不变：它管的是 allocSplitRows 正常排版时
             * "歌名与歌词能不能好好放下"，与 squeezeFloorPx 的"卡片存不存在"
             * 是两个不同问题。m421 只改后者（56→140dp），这条不动。
             */
            boolean lyric = MediaBridge.state().lyric.length() > 0;
            return Math.round((lyric ? 182f : 150f) * density);
        }
        if ("lyric".equals(id)) return Math.round(182f * density);
        return Math.round(84f * density);
    }

    private static int indexOf(String[] ids, String wanted) {
        if (ids == null) return -1;
        for (int i = 0; i < ids.length; i++) {
            if (wanted.equals(ids[i])) return i;
        }
        return -1;
    }

    /**
     * m420：被导航卡挤压时，某张卡**结构上**不能更矮的外框高度（px）。
     *
     * <p>与 {@link #hostFloorPx} 的区别是「内容」与「结构」两件事：
     * hostFloorPx 保的是内容展示（音乐卡 150dp 才留得住歌名），这里保的是
     * **整张卡不被收起**。导航卡是外力，外力挤压时可以牺牲内容档位
     * （音乐卡掉到小卡只剩封面 + 三键），但不能让卡整张消失。
     *
     * <p>时间卡两者重合（88dp 净高既保日历又是结构底），音乐卡差得最远
     * （150dp 内容 vs 56dp 结构）。
     */
    public static int squeezeFloorPx(String[] ids, int slot, float density) {
        String id = (ids != null && slot >= 0 && slot < ids.length) ? ids[slot] : "";
        if ("media".equals(id) || "lyric".equals(id)) {
            /*
             * m421（用户「放弃小卡，直接使用大卡」）：56 → FULL_MIN_DP(140dp)。
             *
             * 小卡档取消后，矮于 140dp 的音乐卡**整卡收起**，不再是"另一种
             * 样式"。所以这里不能再用 56dp 当"结构下限"—— 那会让导航卡把
             * 音乐卡压进收起态，屏幕上音乐卡凭空消失（用户报过同类问题）。
             *
             * 与 SlotGrid.pairCardMinPx 同源：拖动下限、导航挤压下限、
             * 布局分配下限三者必须是同一个数，否则三处会算出不同结果。
             */
            return Math.round(MediaShape.COMPACT_MIN_DP * density)
                    + Math.round(WidgetHost.PAD * density) * 2;
        }
        // 其余卡（时间/应用/开关）结构下限本来就不高于内容下限，沿用即可。
        return hostFloorPx(ids, slot, density);
    }

    /**
     * m420：同一列里可以一起让位的卡下标（升序）。
     *
     * <p>为什么按列而不是全表：split 是多行一列（也有多列编排），跨列扣高度
     * 会让别的列错位。同一列共用一段竖向空间，才是能互相让的正确粒度。
     *
     * <p>判据用「左边缘相同且宽度相同」而不是行下标连续性：竖屏双卡是同 y
     * 不同 x，自然不会被算进同列；split 右栏各行的 left/width 由同一个
     * colLeft/colW 算出，精确相等。
     */
    private static int[] columnMates(int host, List<Rect> slots) {
        if (slots == null || host < 0 || host >= slots.size()) return new int[0];
        Rect h = slots.get(host);
        int n = 0;
        int[] buf = new int[slots.size()];
        for (int i = 0; i < slots.size(); i++) {
            if (i == host) continue;
            Rect r = slots.get(i);
            if (r.left == h.left && r.width() == h.width() && r.height() > 0) {
                buf[n++] = i;
            }
        }
        int[] out = new int[n];
        System.arraycopy(buf, 0, out, 0, n);
        return out;
    }

    /**
     * m420：整列（宿主 + 同列伙伴）能交出来给导航卡的总高度。
     *
     * <pre>
     *   列总高 − Σ(每张卡下限) − 缝
     * </pre>
     *
     * 列总高按**列内首卡上沿到末卡下沿**算（含卡间缝），不是单卡高度 ——
     * 单卡高度只反映自己那一格，算出来的可让量会漏掉伙伴卡那一截。
     */
    private static float columnRoomPx(String[] ids, int host, List<Rect> slots, float density) {
        if (slots == null || host < 0 || host >= slots.size()) return 0f;
        Rect h = slots.get(host);
        int gap = Math.round(NAV_GAP_DP * Math.max(0f, density));
        int[] mates = columnMates(host, slots);
        int k = mates.length + 1;

        int colTop = h.top;
        int colBottom = h.bottom;
        int[] origH = new int[k];
        int[] floorH = new int[k];
        origH[0] = h.height();
        floorH[0] = squeezeFloorPx(ids, host, density);
        for (int j = 1; j < k; j++) {
            Rect m = slots.get(mates[j - 1]);
            origH[j] = m.height();
            floorH[j] = squeezeFloorPx(ids, mates[j - 1], density);
            if (m.top < colTop) colTop = m.top;
            if (m.bottom > colBottom) colBottom = m.bottom;
        }
        return NavColumnReflow.columnRoom(origH, floorH, colTop, colBottom, gap);
    }

    /**
     * 导航卡在场时，宿主那格让出顶部那段给导航卡。
     *
     * <p>调用方（LayoutPreset 各版式）算出 slots 之后调一次：宿主矩形上沿下移
     * 「导航卡高 + 缝」，下沿不动。**不新增 slots 元素**，所以下标、编排、
     * 分隔条索引全部保持不变。
     *
     * @return 实际让出的像素高度（0 = 没让，即导航卡不可见）
     */
    public static int shrinkHost(Result nav, String[] ids, List<Rect> slots, float density) {
        if (nav == null || !nav.visible || slots == null) return 0;
        int host = nav.hostSlot;
        if (host < 0 || host >= slots.size()) return 0;
        Rect r = slots.get(host);
        int gap = Math.round(NAV_GAP_DP * Math.max(0f, density));
        /*
         * m501：用 compute 锁存的让位量，而不是实时 nav 高。拖白条时 nav 高变、
         * 这里不变 —— 两卡位置恒定，实现「只调导航卡、不动下面两卡」。
         * reservedNeed<=0 是历史/防御路径（如自检直接构造 Result），退回实时值。
         */
        int need = nav.reservedNeed > 0 ? nav.reservedNeed : nav.nav.height() + gap;
        if (need <= 0) return 0;

        /*
         * m420（用户「导航卡出现时，时间小卡保留内容，减少音乐卡高度」）：
         * 导航卡占掉列顶端 need 之后，整列剩余空间**重新分配**。
         *
         * <h4>为什么必须重排，不能位移</h4>
         *
         * 导航卡实体占的 nav+gap 是从整列扣的。前两版想靠「宿主下移」或
         * 「伙伴收窄」表达这件事，推演都会冒出重叠：time [0,350] 与
         * nav [0,168] 盖在一起。位移不减少占用，只有重排才能让总高守恒。
         *
         * <h4>算术在 NavColumnReflow</h4>
         *
         * 分配优先级、缝登记、取整余数都在那边（纯函数、可离线断言）。
         * 这里只做三件事：取列范围、按 ids 翻译各卡下限、把结果写回 Rect。
         */
        int[] mates = columnMates(host, slots);
        int k = mates.length + 1;

        int colTop = r.top;
        int colBottom = r.bottom;
        for (int i : mates) {
            Rect m = slots.get(i);
            if (m.top < colTop) colTop = m.top;
            if (m.bottom > colBottom) colBottom = m.bottom;
        }

        // 第 0 位恒为宿主（NavColumnReflow 的契约），其余按 columnMates 顺序。
        int[] srcIdx = new int[k];
        int[] origH = new int[k];
        int[] floorH = new int[k];
        srcIdx[0] = host;
        origH[0] = r.height();
        floorH[0] = squeezeFloorPx(ids, host, density);
        for (int j = 1; j < k; j++) {
            int i = mates[j - 1];
            srcIdx[j] = i;
            origH[j] = slots.get(i).height();
            floorH[j] = squeezeFloorPx(ids, i, density);
        }

        /*
         * m500：导航态改用「下限之上按 orig 比例分配」——origH 已含用户拖出来的
         * 权重（拖动后 orig 从 [474,229] 变 [394,309]）。旧的 reflow 把伙伴死压到
         * 下限、宿主拿全部余量，导致拖权重时 new 恒为 [292,229]、画面纹丝不动。
         */
        /*
         * m504：有用户权重时，先把 origH 换成「权重分布」再交给 reflowWeighted。
         *
         * <h4>为什么不能直接传 origH</h4>
         *
         * reflowWeighted 按 origH 比例分余量，而 origH 是**上一次布局结果**，
         * 也就是它自己的输出 —— 自引用。拖两卡白条写进 rowWeights 后，下一帧
         * 又被按旧比例摊回原位，用户看到「白条能拖、画面几乎不动」（实测
         * 时间卡 259→268 就停）。
         *
         * 这里把权重折算成同一总量下的目标高度：权重比例决定分给谁，
         * 下限仍由 floorH 兜住（两张卡都不消失）。总量取 origH 之和，
         * 所以不会突破列的可分配空间。
         */
        int[] weighted = null;
        if (nav.weights != null && nav.weights.length == k) {
            int sum = 0;
            float wsum = 0f;
            for (int i = 0; i < k; i++) {
                sum += Math.max(0, origH[i]);
                wsum += Math.max(0f, nav.weights[i]);
            }
            if (sum > 0 && wsum > 0f) {
                weighted = new int[k];
                for (int i = 0; i < k; i++) {
                    weighted[i] = Math.max(floorH[i],
                            Math.round(sum * Math.max(0f, nav.weights[i]) / wsum));
                }
            }
        }
        int[] src = weighted != null ? weighted : origH;
        int[] newH = NavColumnReflow.reflowWeighted(src, floorH, colTop, colBottom, need, gap);
        if (newH.length != k) return 0;

        /*
         * m501：按档位摆放。两卡高度用锁存让位量算出的 newH（恒定），导航卡
         * 高度用实时 nav 矩形（拖白条时变）——于是拖白条只伸缩导航卡，两卡
         * 纹丝不动。顺序：
         *   默认档：nav | host | mate…（导航卡在列顶）
         *   换位档：host | nav | mate…（导航卡在第一张卡之后）
         */
        int navH = nav.nav.height();
        int y = colTop;
        if (nav.navBelowFirst) {
            /*
             * 换位档：第一张卡留在列顶，导航卡紧跟其后，其余卡再往下。
             * 顺序 host | nav | mate…（k>=2 时才有意义；单卡列连同宿主也
             * 只有一张卡，此时退化为 nav 在卡后，行为仍守恒）。
             */
            Rect first = slots.get(srcIdx[0]);
            first.top = y;
            first.bottom = y + newH[0];
            int navTop = first.bottom + gap;
            nav.nav.top = navTop;
            nav.nav.bottom = navTop + navH;
            /*
             * 卡1 的 top 锁在 navTop + reservedNeed（锁存），不跟 nav.bottom 走
             * —— 与默认档同理，拖白条只伸缩导航卡，卡1 纹丝不动。
             */
            y = navTop + need;
            for (int j = 1; j < k; j++) {
                Rect t = slots.get(srcIdx[j]);
                t.top = y;
                t.bottom = y + newH[j];
                y = t.bottom + gap;
            }
        } else {
            /*
             * 默认档：导航卡在列顶；第一张卡的 top 锁在 colTop + reservedNeed
             * （锁存位置），不再跟 nav.bottom 走 —— 否则拖白条时 nav 变高，
             * nav.bottom 下移，卡跟着下移（m501 用户要的正是两卡纹丝不动）。
             * nav 自己按实时高度伸缩，拖大时会盖住第一张卡上沿（用户已确认接受）。
             */
            nav.nav.top = colTop;
            nav.nav.bottom = colTop + navH;
            y = colTop + need;
            for (int j = 0; j < k; j++) {
                Rect t = slots.get(srcIdx[j]);
                t.top = y;
                t.bottom = y + newH[j];
                y = t.bottom + gap;
            }
        }
        return need;
    }

    /**
     * 导航卡占据的竖向区间（用于 SlotGrid 判断「这条分隔条是不是压在导航卡上」）。
     */
    public static int navBottomWithGap(Result nav, float density) {
        if (nav == null || !nav.visible) return -1;
        return nav.nav.bottom + Math.round(NAV_GAP_DP * density);
    }

    /**
     * 导航卡自己该不该吃紧凑档 —— 版式给了标准档位置，但卡宽窄到放不下三段式
     * 时也要降档。
     *
     * <p>阈值 300dp 的来由（m250 实测校正）：第一版写 360dp，结果 1280×720 /
     * density 1.5 的默认 split 右栏只有 516px = 344dp，**正常版式被误判成窄列**，
     * 一进导航就自作主张降成紧凑档，用户在正常桌面尺寸下永远看不到标准三段式。
     * 三段式实测最窄能用宽度约 300dp（箭头 + 距离 + 路名各留一个字宽），
     * 再窄才真该收起中段。真窄到 300dp 以下的场景是 dash 拖到 140dp 列宽、
     * thirds 三格在超宽屏被压扁 —— 那时降档是对的。
     */
    public static boolean tooNarrowForStandard(Rect nav, float density) {
        if (nav == null) return false;
        return nav.width() < Math.round(300f * density);
    }

    /** 版式 id 是否在支持范围内（供自检断言用，避免拼错字符串静默降级）。 */
    public static boolean supports(String presetId) {
        if (presetId == null) return false;
        for (LayoutPreset p : LayoutPreset.all()) {
            if (p.id.equals(presetId)) return true;
        }
        return false;
    }

    /** 只为自检提供一个稳定的锚点：导航卡的标准档高度（像素）。 */
    public static int standardHeightPx(float density) {
        return Math.round(NAV_STD_DP * density);
    }

    /** 紧凑档高度（像素）。 */
    public static int compactHeightPx(float density) {
        return Math.round(NAV_COMPACT_DP * density);
    }
}
