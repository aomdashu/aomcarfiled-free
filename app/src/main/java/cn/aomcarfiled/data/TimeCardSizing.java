package cn.aomcarfiled.data;

/** 时间卡净尺寸策略；宿主的外部 padding 不属于本类的尺寸。 */
public final class TimeCardSizing {
    /**
     * 整卡收起下限。m354（用户「时间小卡保留日历、只缩间隔」+「删除极矮卡」）：
     * 44→<b>64dp</b>。
     *
     * <h4>为什么删掉 44~64dp 这一段</h4>
     *
     * 原实现在这一段靠 {@code summaryAlpha=0} 把日历整条藏掉（用户说的
     * 「缩小高度会隐藏日历」）。用户的新口径是「日历始终保留，靠压缩间隔适配」，
     * 但 44~64dp 里「时间墨迹 + 22dp 日历行 + 缝」在物理上塞不下 ——
     * 与其在低高度上隐藏信息或把时间挤成一条线，不如直接**取消这个档位**：
     * 下限抬到 64dp，日历从下限起就有位置，不再需要"隐藏"这个出口。
     *
     * 64dp 不是随手取的：它正是原 {@code DIGITAL_DATE_MIN_HEIGHT_DP}（淡入起点），
     * 抬到这里之后小卡档的每一天高度都够日历全显，几何与旧口径在 64dp 以上
     * 平滑衔接。
     */
    public static final float MIN_HEIGHT_DP = 64f;
    public static final float CALENDAR_MIN_HEIGHT_DP = 148f;
    public static final float CALENDAR_HIDE_HEIGHT_DP = 134f;
    public static final float CALENDAR_FADE_DP = 14f;
    public static final float SUMMARY_DP = 22f;
    /**
     * m462：小卡档（样式3）右侧**日期+星期两行**的块高。
     *
     * <p>参考图里右侧是竖排两行（`05/28` 上、`周三` 下），不是原来的一行。
     * 单行 22dp × 2 = 44dp；取 40dp 是因为两行之间的行距可以比单行行高紧
     * （参考图实测两行基线距约 1.6 倍字号，不是 2 倍），40dp 在 1.75 密度下
     * 是 70px，正好装下 14sp 两行 + 行距而不夹字。
     *
     * <p>只在 {@code mini} 档生效；数字档/表盘档仍是单行 {@link #SUMMARY_DP}。
     */
    public static final float SUMMARY_TWO_LINE_DP = 40f;
    /**
     * 样式三摘要块高度（dp）。位于数字墨迹下方，与数字不重叠。
     *
     * <p>m469 定「堆在数字下方」时块内是两行（日期/星期），块高 44dp；
     * m470 用户要求「日历和星期排一行」，块内只剩一行，44dp 会留下大片
     * 死空气，因此降到 16dp（日期行 12sp 的 cap ≈ 8.64dp + 上下各约 3.7dp 余量）。
     *
     * <p>块高变小还有个连带好处：clockHeight 按块高扣，块从 44dp 缩到 16dp
     * 后数字多出 28dp 空间，真机 118.86dp 卡上 clockHeight 从 68.86dp 涨到
     * 96.86dp —— 数字仍是满档 48sp（封顶），但余量更足、不再紧贴摘要。
     */
    public static final float SUMMARY_STACK_DP = 16f;
    /**
     * m470：摘要块能画出一行字的最低高度（dp）。低于它就整块让位。
     *
     * <p>日期行 12sp 的 cap ≈ 8.64dp（m471 与其它两档对齐后），取 8dp 作为
     * 「能画出一行」的门槛略紧，但块高本身还有 16dp 上限兜底；真正落到
     * 8~16dp 之间的矮卡极少，且此时裁掉的是 cap 底部的 0.64dp，不伤字形。
     */
    public static final float MINI_STACK_TEXT_DP = 8f;
    /**
     * m469：堆叠版式下「数字墨迹底 → 摘要块顶」的间距（dp）。
     * 取 6dp 与 DATE_FOLLOW_GAP_DP 同口径，避免多一套间距常量。
     */
    /**
     * m466：样式三数字时间的字号上限（sp）。用户要"时间缩小"，
     * 从原来的满档 64sp 降到 48sp；拖动时仍按盒高连续缩放，只有上限收紧。
     * 放这里作为真源，绘制层（ClockWidget）与离线断言共用。
     */
    public static final float MINI_TIME_MAX_SP = 48f;
    /**
     * m462：小卡档时钟盒的高度上限占卡高比例（参考图版式）。
     *
     * <p>参考图的时间是**主视觉**（占左侧大半），与 m356 那套「左上角小时间」
     * 完全不同，所以 54dp 的固定封顶不够用。取 70% 是留 30% 给顶部天气行：
     * 160dp 卡 → 时钟 112dp、天气 48dp，两个都够画。
     */
    public static final float MINI_CLOCK_CAP_RATIO = 0.70f;
    /**
     * m465：mini 档数字顶部留白（天气行）与天气行高。
     * 为什么提到这里：TimeCard 的 clock 平移量与本类 compute 的日期定位都要用，
     * 放在两处会各自漂移（m462 的日期错位就是这么来的）。此处作为唯一真源。
     */
    public static final float MINI_CLOCK_TOP_DP = 8f;
    public static final float MINI_WEATHER_ROW_DP = 22f;
    public static final float GAP_DP = 4f;

    /**
     * m349（用户「小卡模式只有时间和天气图标，要保持居中且不再缩小」）：
     * 小卡档的净高上限 —— 低于此值属于"小卡"，不再显示日期行、字号锁 64sp。
     *
     * <p>取 106dp = CORE_HEIGHT_DP，也就是**表盘/数字的分界**。这样小卡档与
     * 表盘档不重叠：够高就走表盘（有足够空间画盘面），不够高就走小卡（横向
     * 时间+天气，丢掉日历换密度）。
     *
     * <p>为什么小卡要丢掉日期行：64sp 时间本身就要 59dp（-ascent≈0.927em），
     * 日期行还要再加 22dp —— 在 44~105dp 这个区间里两者抢空间，抢输的一方
     * 就是"字号被一路打小"（原实现 85dp 64sp / 76dp 56sp / 64dp 48sp）。
     * 用户明确要"只有时间和天气图标"，那日期就不该在这档出现。
     */
    public static final float MINI_MAX_HEIGHT_DP = 106f;
    /**
     * m206（2026-11-22 用户「数字时间模式优化时间和日期一行的间隔」）：表盘档
     * 时钟与底行之间的缝单独收紧到 2dp。不能再共用 GAP_DP——它还参与
     * CORE_HEIGHT_DP（=80+4+22=106，切表盘的净高阈值）与导航带 navSpace 的
     * 既有口径，动它会同时挪切档高度与导航几何；新常量只管这一条缝。
     */
    public static final float DIAL_SUMMARY_GAP_DP = 2f;
    /** 2026-11-07 用户要求：刻度表盘再缩小一档才切数字（96→80，CORE 122→106）。 */
    public static final float DIAL_MIN_DP = 80f;
    public static final float DIAL_MAX_DP = 224f;
    /**
     * m451：表盘纵横比 = 盘高 / 卡宽。**全工程唯一一份**。
     *
     * <p>{@code ClockWidget} 绘制盘面时引用它，本类算 {@code idealClockHeight}
     * （进而决定底端带能否全显）也引用它。两者必须同源：m451 第一版只改绘制、
     * 没改这里，结果盘变小了但布局没变，格子行照样溢出 29px。
     *
     * <h4>m452：从 0.536 回到 0.60（底端带压缩腾出的空间还给表盘）</h4>
     *
     * 用户「导航按钮和应用格子向下紧凑排布」，同时要求把腾出的高度给表盘。
     * 底端带从 `64+6+34=104dp` 压到 `52+2+34=88dp`，`bandFull` 从 108 降到 92dp，
     * 于是表盘可以重新变大。新口径下的上限是**算出来的**，不是试出来的：
     *
     * <pre>
     *   alpha=1 需 surplus ≥ bandFull(92)
     *   content = ideal + 22 + 2   →   ideal ≤ 254.86 − 92 − 24 = 138.86dp
     *   DIAL_ASPECT ≤ 138.86 / 218.29 = 0.6361
     * </pre>
     *
     * 取 0.60（对应 ideal 130.97dp，余 7.9dp 安全垫）：0.64 会重新溢出 1.5px，
     * 所以不能直接退回旧值。0.60 相当于旧 0.64 的 94%，视觉上已接近原尺寸。
     *
     * <p>从 0.64 收到 0.536 的原始推导见 {@code compute()} 里的注释。
     * 放在 data 包且不引用 Android 类，离线断言才能直接读它。
     */
    public static final float DIAL_ASPECT = 0.60f;
    public static final float CORE_HEIGHT_DP = DIAL_MIN_DP + GAP_DP + SUMMARY_DP;
    /**
     * 数字档日期行（2026-11-07 参考野菜时间卡回归）：贴卡底 8dp，只放日期星期；
     * 64dp 起用 6dp 淡入——60~64dp 的极限卡只留数字主行，塞两行就是挤。
     */
    /** 槽位底部留白：日期行底离卡底 8dp（数字档全显时）。 */
    public static final float DIGITAL_DATE_BOTTOM_DP = 8f;
    /**
     * m349（用户「中卡模式时间和日历一行相距太远」）：非小卡档里，日期行与
     * 时间墨迹之间的间距。
     *
     * <p>原实现日期**贴卡底**（top = height - 30dp），而时钟盒按
     * `width*0.64` 撑到很大、且墨迹贴顶 —— 于是卡越高，中间那段空白越大，
     * 用户看到的就是"时间和日历离得太远"。
     *
     * <p>改成跟着墨迹走：日期顶 = 墨迹底 + 本间距。这样间距恒定为 6dp，
     * 不再随卡高变化。6dp 是紧邻但不粘连的观感值（日期行本身有 22dp 行高，
     * 留 6dp 缝在 720p 屏上约 10px，肉眼一眼能分出两层）。
     */
    public static final float DATE_FOLLOW_GAP_DP = 6f;
    public static final float DIGITAL_DATE_MIN_HEIGHT_DP = 64f;
    /**
     * m461：数字大时间的**墨迹高占时钟盒高的比例**。
     *
     * <h4>为什么这个值必须和 ClockWidget 共用一份</h4>
     *
     * `ClockWidget.fitDiscreteSize` 里数字档算字号用的是
     * `byH = nh * 0.45f / CAP_RATIO` —— 墨迹高恰好是盒高的 45%。
     * 而数字又是**垂直居中**画的（`timeBase = h/2 + size*CAP_RATIO/2`），
     * 所以墨迹底边在盒里的位置是：
     *
     * <pre>
     *   墨迹底 = 盒高/2 + 墨迹高/2 = 盒高 × (0.5 + 0.45/2) = 盒高 × 0.725
     * </pre>
     *
     * 也就是说，盒底往上 27.5% 是**纯空白**。日期若钉在盒底，就必然离
     * 数字有 0.275×盒高 + 间距 那么远 —— 盒高 229px 时约 74px ≈ 42dp。
     * 那正是用户说的「日历应该贴在时间下方」。
     *
     * 这个常量此前只存在于 ClockWidget（且是 0.45 字面量），本类算
     * `summaryTop` 时拿不到，只能用盒底代替墨迹底 —— 注释里写着「跟着
     * 墨迹走」，实现却是跟盒底。现在提上来共用，两处不会再漂。
     */
    public static final float DIGITAL_INK_RATIO = 0.45f;
    /** 见 {@link #DIGITAL_INK_RATIO}：字体 cap 高占字号的比例（同 ClockWidget.CAP_RATIO）。 */
    public static final float CAP_RATIO = 0.72f;
    /**
     * m463：数字档满档字号（sp）。
     *
     * <p>原来这个 64 只写在 {@code ClockWidget.TIME_SP[0]} 里，而本类算墨迹底时
     * 用 {@code DIGITAL_INK_RATIO} 假设字号按盒高**连续**放大（229px 盒 → 103px 墨迹）。
     * 实际 {@code fitDiscreteSize} 走离散档、最大只到 64sp（→80.6px 墨迹），
     * 两套口径差 22px。字体绘制层看不到本类、本类也不该复制 Paint 逻辑，
     * 于是把"满档上限"提到这里，两边都引用它，墨迹高就只有一个真值。
     */
    public static final float DIGITAL_MAX_SP = 64f;

    /**
     * m464：样式一（数字大时间）的字号策略——**恒等于满档，不随盒高缩小**。
     *
     * <p>为什么是纯静态方法：字号规则原先写在 {@code ClockWidget.fitDiscreteSize}
     * 里（依赖 android.graphics.Paint），离线断言够不着，改一次字号就没东西守。
     * 把策略提到这里，绘制层调用它、断言也验它，样式一的"不缩小"就有了唯一真源。
     *
     * <p>暂不接收 boxHeightPx（签名留着是为了以后若要恢复按盒缩放不必改调用方）：
     * 当前口径下任何可见卡高都返回 {@link #DIGITAL_MAX_SP}。整卡有
     * {@link #MIN_HEIGHT_DP} 硬门槛，低于它的卡 compute 已判不可见，
     * 所以这里不会有"64sp 装不下的可见卡"需要回退。
     *
     * @param boxHeightPx 时钟盒高（px），当前未使用
     * @param density     屏幕密度，当前未使用
     * @return 字号（sp）
     */
    public static float digitalFontSizeSp(float boxHeightPx, float density) {
        return DIGITAL_MAX_SP;
    }
    /**
     * m356（用户「时间小卡：时间行不再缩小 / 时间与日期间距过大 / 紧贴后仍不缩小」）：
     * 小卡档时钟盒的高度上限。
     *
     * <p>满档 64sp 的墨迹高 ≈ 64×0.72 = 46dp，加 8dp 贴顶与少量呼吸共 60dp。
     * 盒高超过它时字号被 64sp 钳住，多出的盒高全变成墨迹下方的死空气 ——
     * 这正是「时间与日期间距过大」（老口径 h=105dp 时视觉间距达 51dp）。
     * 封顶后多余高度挪到日期行下方，时间↔日期间距回到真实 gap 值。
     */
    public static final float MINI_CLOCK_BOX_CAP_DP = 54f;
    /**
     * m419（用户「导航卡片会导致时间卡片不显示小卡内容」）：小卡档继续显示
     * 日历行的净高下限。
     *
     * <h4>为什么需要这个下限</h4>
     *
     * m354 定的是「小卡档日历全程显示」，但那条规则的前提是没有外力把卡压到
     * 极矮 —— 正常拖动时有 MIN_HEIGHT_DP=64dp 兜底，日历确实挤得进去。
     * 导航卡占位是**外力**：它把时间卡压到 64dp 净高后，日历 22dp 一占，
     * 时钟盒只剩 42dp，装不下 48sp 最小档墨迹（≈44.5dp），onDraw 的 bare
     * 判定随即把整条日期撤掉，屏幕上只剩半截时间 —— 这就是用户报的
     * 「不显示小卡内容」。
     *
     * <h4>88dp 的推导</h4>
     *
     * 54（MINI_CLOCK_BOX_CAP_DP 封顶）+ 22（日历行）+ 6（DATE_FOLLOW_GAP_DP）
     * = 82dp 是三者都能落地的理论下限；再加卡自身上下呼吸各 3dp 取 88dp。
     * 低于它时日历本来也画不全，不如整条让给时钟盒，至少时间能看清。
     *
     * <h4>m441：改为按 mini 档**实际**时钟墨迹推导（用户「时间小卡表盘应该
     * 足够放下日期」）</h4>
     *
     * 上面 88dp 的推导用了 MINI_CLOCK_BOX_CAP_DP=54 —— 那是**数字大卡档**
     * 的字号（64sp）需要的盒高。可是用户在样式里选了「时间小卡」后，
     * 绘制走 miniCard 分支，字号是常量 32sp（= 64sp × 0.5），
     * 墨迹只有约 30dp，**根本用不到 54dp**。
     *
     * 拿大卡档的盒高去给小卡档定日期门槛，结果就是用户在 64dp 的标准小卡上
     * 看不到日期 —— 而 64 − 22 = 42dp 的时钟盒装 32sp 绰绰有余。
     *
     * 实测（模拟器 clock_style=2，时间卡净高 64.0dp）：
     * <pre>
     *   before  日期被 MINI_DATE_MIN_HEIGHT_DP=88 判掉，只剩时间
     * </pre>
     *
     * 按实际需要的量相加：32sp 墨迹（≈30dp）+ 22（日历行）+ 6（间距）
     * = 58dp —— 低于 {@link #MIN_HEIGHT_DP}=64dp。
     *
     * <h4>为什么取 MIN_HEIGHT_DP 本身而不是 58</h4>
     *
     * 因为 `height < MIN_HEIGHT_DP` 时 compute 会**整卡收起直接 return**
     * （visible=false），58 这个门槛永远走不到 —— 设成 58 等于没有门槛，
     * 而设成 60 也只有 60~63 这一段是死区（同样是 visible=false）。
     *
     * 所以门槛写成「整卡存在下限」：只要卡还在，日期就必须在。
     * 这既满足用户「时间小卡应该足够放下日期」，又让这个常量与
     * {@link #MIN_HEIGHT_DP} 保持单一真源 —— 将来调整最小高度时
     * 日期门槛自动跟随，不会脱节。
     */
    public static final float MINI_DATE_MIN_HEIGHT_DP = MIN_HEIGHT_DP;
    /**
     * m353：日期行淡入区间从 6dp 放宽到 <b>22dp</b>（= SUMMARY_DP，与日期行高等宽）。
     *
     * <h4>为什么必须放宽</h4>
     *
     * 原值 6dp 是"快速淡入"的取舍（60→64dp 极限卡里只能留数字主行）。
     * 但 m353 让小卡全档显示日期后，日期行要在 64~106dp 这段持续存在；
     * 6dp 窗口意味着高度一动 0.25dp，alpha 就跳 0.04、日期位置跳 0.67dp ——
     * 连续拖动断言实测 24 个突跳点，用户拖动时会看到日期在抖。
     *
     * 改成 22dp 之后，alpha 的变化率降到原来的 1/3.7，每步位置变化 ≤0.25dp，
     * 落在断言容差（step）之内。视觉上也更自然：日期随卡片长高缓缓浮现，
     * 而不是"啪"一下出现。
     *
     * <p>与日期行高等宽不是巧合：淡入区间 = 这一行要占的空间，意味着**每长高
     * 1dp 就多显出 1dp 的日期**，透明度与空间同步，最平滑。
     */
    public static final float DIGITAL_DATE_FADE_DP = 22f;
    public static final float NAV_HEIGHT_DP = 34f;
    public static final float FADE_DP = 28f;
    /**
     * 底端应用格子行（2026-11-10 用户要求；UI79 起实格只画应用图标、无圆底，
     * 与 Dock 同口径）。贴底端的圆形快捷格（空格虚线加号/实格图标）与导航带
     * 组成一条"底端带"一起渐显——apps 开时带高
     * 70dp（格子 64 + 缝 6），nav 开再加 34dp；两开关全关时带高 0、几何
     * 完全退化为旧口径（无格子无导航）。
     */
    /**
     * m452（用户「导航按钮和应用格子向下紧凑排布」）：格子行高 64 → **52**。
     *
     * <h4>为什么要压</h4>
     *
     * 图标直径是 44dp（m451 与 Dock 对齐），而行高 64dp —— 行内上下各空 10dp，
     * 这 10dp 并不承载任何内容。实测三行几何：
     *
     * <pre>
     *   NavButtons    264..324（34.3dp）
     *   TimeAppSlots  334..446（64.0dp）← 其中图标只占 44dp
     * </pre>
     *
     * 压到 52dp = 图标 44 + 上下各 4dp 呼吸（{@code SLOT_HEIGHT_INSET_DP} 同步 8→4），
     * 视觉上图标仍不贴卡边，但整条带短了 12dp。
     */
    public static final float APPS_HEIGHT_DP = 52f;
    /**
     * m452：导航行与格子行的缝 6 → **2**。
     *
     * 实测两行之间原本 10px = 5.7dp，对"紧凑"的诉求来说偏松。收到 2dp 后
     * 两行贴得更近，整条底端带从 104dp 降到 88dp。
     *
     * <p>不再继续往 0 收的原因：导航行与格子行是两类不同控件（一个是按钮组、
     * 一个是图标行），完全没有缝会让它们在视觉上并成一块，反而读不出边界。
     */
    public static final float APPS_GAP_DP = 2f;
    /**
     * m453：格子行上方必须留出的呼吸（dp）。
     *
     * <p>用在"卡够不够装下格子行"的判据里：{@code height − APPS_TOP_PAD_DP}
     * 若装不下 {@link #APPS_HEIGHT_DP}，就整行收起。留 4dp 是为了不与上方
     * 摘要/导航贴死 —— 卡高恰好等于格子行高时，格子顶上没有一点余量，
     * 看起来像被切掉一部分。
     */
    public static final float APPS_TOP_PAD_DP = 4f;

    /* 底端应用格子的自适应口径（2026-11-10 UI83）：间距按直径等比收，不再写死
     * 14dp，否则卡变窄时格子缩了、缝还占着固定宽度，看起来更挤。 */
    /**
     * m451（用户「应用图标是不是比 dock 栏的还大，大的话先同步缩小图标」）：
     * 格子直径上限从 48dp 收到 **44dp**，与 Dock 中档图标同值。
     *
     * <h4>为什么原来会更大</h4>
     *
     * 旧上限 48dp 只是"设计值"，实测并没有顶到这个值 —— 宽度反解会先收住：
     *
     * <pre>
     *   卡宽 382px、4 格、缝比 0.16
     *   dByWidth = (382 − 2×4×1.75) / (4 + 3×0.16) = 82.1px = 46.9dp
     *   dCap     = min(48×1.75, 112 − 8×1.75) = 84px = 48dp
     *   直径 = min(dCap, dByWidth) = 82.1px = 46.9dp
     * </pre>
     *
     * 46.9dp 比 Dock 中档的 44dp 大 1.07 倍，同屏并排时格子显得"胖一圈"。
     * 用户要求两者一致，所以把**上限**降到 44dp —— 这样无论卡多宽，格子都不会
     * 超过 Dock 图标。
     *
     * <h4>为什么不直接引用 DockMetrics.GEAR_ICONS[1]</h4>
     *
     * DockMetrics 依赖 android.content.Context，本类必须保持纯 Java
     * （离线检查用裸 javac 跑，一旦拉进 Android 类就整套静默失败）。
     * 所以这里写数值常量，另在 `TimeCardSizingCheck` 里断言两者相等，
     * 谁改了另一边都会先红。
     */
    public static final float SLOT_MAX_DP = 44f;
    /** m451：与 {@code DockMetrics.GEAR_ICONS[1]} 同值，断言锁死，改一边就红。 */
    public static final float SLOT_DOCK_ICON_DP = 44f;
    public static final float SLOT_GAP_RATIO = 0.16f;
    public static final float SLOT_SIDE_PAD_DP = 4f;
    /**
     * m452：格子行内上下呼吸 8 → **4**（配合 {@link #APPS_HEIGHT_DP} 64→52）。
     *
     * <p>这个值限的是"直径不得超过行高减多少"——行高 52dp 时上限 44dp，
     * 正好等于图标的 Dock 同值上限，两者一致，格子行内部不再留多余空隙。
     */
    public static final float SLOT_HEIGHT_INSET_DP = 4f;
    public static final int SLOT_MAX_COUNT = 4;

    /** 持有一个实例反复写入，白条拖动过程中无需创建临时布局对象。 */
    public static final class Result {
        public boolean visible, dial, navTouchable, appsTouchable;
        /** m349：小卡档。m434 起由 {@link #style} 决定，不再由高度决定。 */
        public boolean mini;
        /** m434：用户选的时间样式（{@link ClockStyle}）。 */
        public int style = ClockStyle.DEFAULT;
        public float idealClockHeight, clockHeight, summaryTop, summaryHeight, summaryAlpha;
        /** m463：数字档「数字+日历」整块居中的 View 平移量（px，通常为负）。 */
        public float digitalTy;
        public float navTop, navHeight, navAlpha, navSpace;
        public float appsTop, appsHeight, appsAlpha;
        /**
         * m460：格子退场进度 0→1，供绘制层做**磁吸位移曲线**。
         *
         * <p>为什么不直接在 compute 里算好 appsTop：磁吸需要「先吸住、后滑走」
         * 的位置曲线，而位置又要满足「底沿不出卡底」——两者靠一个位移偏移量
         * 表达最直接（见 TimeCard 的 draw 应用处）。这里只暴露进度，几何仍由
         * 宿主按同一份真值算，避免两处各算一套。
         */
        public float appsT;

        /** 整条底端带的渐显，与「导航这一行」的可见度分开（UI84）。 */
        public float bandAlpha;

        private void clear() {
            visible = dial = navTouchable = appsTouchable = false;
            mini = false;
            style = ClockStyle.DEFAULT;
            idealClockHeight = clockHeight = summaryTop = summaryHeight = summaryAlpha = 0;
            digitalTy = 0;
            navTop = navHeight = navAlpha = navSpace = 0;
            appsTop = appsHeight = appsAlpha = appsT = 0;
            bandAlpha = 0;
        }
    }

    /** 格子几何输出：绘制与命中必须共用同一份，持有一个实例反复写入、零分配。 */
    public static final class Slot {
        public int count;
        public float diameter, gap, left, cy;
    }

    public static Slot slotGeometry(float width, float height, int count, float density, Slot out) {
        if (out == null) out = new Slot();
        if (Float.isNaN(density) || Float.isInfinite(density) || density <= 0) density = 1f;
        float w = nonnegative(width), h = nonnegative(height);
        int n = Math.max(1, Math.min(SLOT_MAX_COUNT, count));
        /*
         * 直径取三重上限的最小：48dp 设计值、格子行净高减 8dp、按可用宽度
         * 反解出的值。间距随直径等比收，所以反解时分母是 n+(n-1)*比例，
         * 一次就能保证 n 格加所有缝恰好塞进「宽度 - 两侧 4dp」而不超。
         */
        float dCap = Math.min(SLOT_MAX_DP * density,
                Math.max(0, h - SLOT_HEIGHT_INSET_DP * density));
        float available = Math.max(0, w - 2 * SLOT_SIDE_PAD_DP * density);
        float dByWidth = available / (n + (n - 1) * SLOT_GAP_RATIO);
        float d = clamp(Math.min(dCap, dByWidth), 0, dCap);
        out.count = n;
        out.diameter = d;
        // 只有 n-1 条缝：单格时 gap 必须是 0，否则命中容差会被一条
        // 根本不存在的缝放大，几何字段也和「格间缝」这个名字对不上。
        out.gap = n > 1 ? d * SLOT_GAP_RATIO : 0f;
        out.left = (w - (n * d + (n - 1) * out.gap)) / 2f;
        out.cy = h / 2f;
        return out;
    }

    /*
     * m115（用户：「导航卡片和最小模式时间卡片冲突」）：数字档被导航卡接管时
     * 的横向分配。
     *
     * 最小模式原本是「左时钟 0.68 宽、右天气图标」的一行排法，导航一来这块
     * 地方就不够用了：导航卡是三段式（转向 / 当前道路 / 时间预计到达），
     * 塞进三分之二宽再缩一半，字全糊;右边还硬占着图标位。所以导航态先保
     * 导航卡 —— 宽度够才给图标列，不够就整宽让出去（用户：「右边看情况
     * 保留天气图标」）。
     *
     * 190dp 是导航卡的可读下限：中段「当前道路胶囊 + 全程剩余」和下段
     * 「时间 + 预计到达」左右两端撑开，再窄就互相截断。图标列上限 48dp、
     * 比例 0.18 —— 都是 720p 车机上量出来的观感值，不是功能阈值。
     */
    public static final float NAV_MIN_CLOCK_DP = 190f;
    public static final float NAV_ICON_MAX_DP = 48f;
    public static final float NAV_ICON_RATIO = 0.18f;
    public static final float NAV_ICON_GAP_DP = 8f;

    /** 导航态横向分配结果；复用实例，测量期零分配。 */
    public static final class Lane {
        public float clockWidth, iconWidth;
        public boolean icon;

        private void clear() {
            clockWidth = iconWidth = 0f;
            icon = false;
        }
    }

    /**
     * 数字档导航态的宽度分配：能留出图标列就留，留不出就把整宽给导航卡。
     * iconWidth 已含图标列与导航卡之间的缝，调用方直接 layout 右边即可。
     *
     * <h3>m302：这条阈值不再随白条拖动跳变</h3>
     *
     * 用户「左右移动小白条调整地图和组件的比例时，时间小卡片和导航卡片会有布局
     * 改变」，并选定「彻底不缩放」。
     *
     * 旧实现是硬阈值：一旦 `width - icon - gap` 掉到 190dp 以下，整个天气图标列
     * **突然消失**、导航卡瞬间吃满整宽 —— 白条拖到临界点附近时，图标一闪一闪。
     *
     * 现在图标列**总是保留**（只要宽度为正），只是宽度按现在的公式自然收窄。
     * 这样拖白条时图标列连续变窄而不是消失，不会出现"跳"。
     *
     * 为什么不再担心挤：图标列上限 48dp、比例 0.18 —— 极窄时它自己就缩到很小，
     * 而导航卡那边的字号已经与宽度解耦（m302），不会因为让出几十 dp 就重排。
     */
    public static Lane navLane(float width, float density, Lane out) {
        if (out == null) out = new Lane();
        out.clear();
        if (Float.isNaN(density) || Float.isInfinite(density) || density <= 0) density = 1f;
        width = nonnegative(width);
        if (width <= 0f) return out;
        float icon = Math.min(NAV_ICON_MAX_DP * density, width * NAV_ICON_RATIO);
        float gap = NAV_ICON_GAP_DP * density;
        /*
         * 只在「连图标本身都放不下」时整列才让位（icon 会小到肉眼看不出），
         * 而不是一到 190dp 就整块消失。阈值取图标 6dp 的可辨识下限。
         */
        if (icon < Ui_dp_floor(density)) {
            out.clockWidth = width;
            return out;
        }
        out.icon = true;
        out.iconWidth = icon + gap;
        out.clockWidth = Math.max(0f, width - out.iconWidth);
        return out;
    }

    /** 图标最小可辨识尺寸（6dp，像素）。低于它就没有画的意义。 */
    private static float Ui_dp_floor(float density) {
        return 6f * density;
    }

    private TimeCardSizing() {}

    /** width/height 为像素，density 与 Android DisplayMetrics.density 同口径。
     *  旧签名 = 应用格子关、导航开（既有调用与断言的兼容入口）。 */
    public static Result compute(float width, float height, float density, Result out) {
        return compute(width, height, density, false, true, out);
    }

    /**
     * m434：只要样式的重载（离线断言与不自带底端带的调用点用）。
     *
     * <p>apps/nav 走默认 false/true，与三参版本的历史默认一致 ——
     * 这样"换样式"这件事不会顺带改变底端带的开关状态。
     */
    public static Result compute(float width, float height, float density,
                                 int style, Result out) {
        return compute(width, height, density, false, true, style, out);
    }

    /**
     * m349（用户「表盘变小卡狗2行间距大」）：带"数字样式"的版本。
     *
     * <h4>问题</h4>
     * 时间样式选"数字"时，表盘档（&gt;=106dp）**不再画盘**，而是走
     * {@code drawBigTime} 画一行大字 —— 但时钟盒高度仍按**表盘直径**
     * {@code min(width*0.64, 224dp)} 给。数字墨迹只占其中一小截，
     * {@code drawBigTime} 又把墨迹在**整个盒子里垂直居中**，于是墨迹被推到
     * 盒子中间，而日期紧跟盒底（+2dp）——中间空出一大块，就是用户说的
     * 「两行间距大」。
     *
     * <h4>修法</h4>
     * 数字样式下把时钟盒收到"数字实际需要的高度"，日期自然就跟上来了。
     * 盒子高度按字号反推：大数字档字号是 {@code fitDiscreteSize} 挑的，
     * 这里没法直接问，所以用一个保守比例 —— 数字行高度约等于 1.35 倍字号，
     * 而大数字的字号上限受宽度约束（约 width*0.42）。
     *
     * <p>不传这个参数的重载行为完全不变（表盘档照旧按盘面直径）。
     */
    public static Result compute(float width, float height, float density,
                                 boolean digitalTime, Result out) {
        return compute(width, height, density, false, true, digitalTime, out);
    }

    /**
     * 带开关版本：appsOn = 底端应用格子行，navOn = 底端导航胶囊行。
     * 两行合为一条"底端带"整体从卡底外滑入；两开关全关时带高 0，几何
     * 与旧口径完全一致（字段全 0）。
     */
    public static Result compute(float width, float height, float density,
                                 boolean appsOn, boolean navOn, Result out) {
        return compute(width, height, density, appsOn, navOn, false, out);
    }

    /**
     * 主实现（m349 起多一个 digitalTime）。
     *
     * <p>digitalTime = 时间样式选的是"数字"。此时表盘档不再画盘、改画一行
     * 大字，但时钟盒若仍按表盘直径给，数字会被垂直居中推到盒子中间、离
     * 盒子底部的日期很远 —— 就是用户说的「表盘变小卡狗2行间距大」。
     * 所以数字样式下把盒高收到按字号反推的紧凑值。
     */
    /**
     * m434 兼容重载：老调用点传 digitalTime 布尔。
     *
     * <p>语义换算成样式后走新实现 —— 这样旧断言的"高度决定档位"预期会失败，
     * 那正是本次需求要推翻的东西（断言已按新语义重写）。
     */
    public static Result compute(float width, float height, float density,
                                 boolean appsOn, boolean navOn, boolean digitalTime, Result out) {
        return compute(width, height, density, appsOn, navOn,
                digitalTime ? ClockStyle.DIGITAL : ClockStyle.DIAL_DIGITS, out);
    }

    /**
     * m434 主实现：**样式由用户选**，卡高只决定同一画法的缩放（用户
     * 「取消自适应切换卡片，把当前三个样式改为自选」）。
     *
     * <h4>与 m434 之前的行为差异</h4>
     *
     * <pre>
     *   改前：dial  = height >= 106dp      （自动）
     *         mini  = height &lt;  106dp     （自动）
     *   改后：dial  = style == DIAL_DIGITS  （用户选）
     *         mini  = style == MINI        （用户选）
     * </pre>
     *
     * 也就是说：选了表盘，卡拖到 70dp 高**仍然是表盘**，只是盘径按可用高度
     * 等比缩小（{@code drawBigDial} 的 halfH 本来就被可用高度夹过）。
     * 唯一保留的硬底线是 {@link #MIN_HEIGHT_DP}：低于它整卡收起 —— 那是
     * m354 定下的、与样式无关的存在性门槛。
     */
    public static Result compute(float width, float height, float density,
                                 boolean appsOn, boolean navOn, int style, Result out) {
        if (out == null) out = new Result();
        out.clear();
        if (Float.isNaN(density) || Float.isInfinite(density) || density <= 0) density = 1f;
        width = nonnegative(width);
        height = nonnegative(height);
        if (height < MIN_HEIGHT_DP * density) return out;

        out.style = ClockStyle.sanitize(style);
        out.visible = true;
        // m434：档位来自样式，不再来自高度。
        out.dial = ClockStyle.isDial(out.style);
        /*
         * m451（用户「时间卡不能完全显示，缩小时间表盘尺寸」）：表盘纵横比
         * 从 0.64 收到 **DIAL_ASPECT**，与 ClockWidget 的绘制口径**必须同源**。
         *
         * <h4>为什么一个比例要管两处</h4>
         *
         * 这个值同时决定两件事，任何一处漏改都会出现"算得对、画得错"：
         *
         * <pre>
         *   这里（idealClockHeight） → content → surplus → bandAlpha → 底端带位置
         *   ClockWidget.DIAL_ASPECT  → 盘面实际绘制高度
         * </pre>
         *
         * m451 第一版只改了 ClockWidget 那一处，实测 TimeAppSlots 仍停在
         * 363..475（溢出 29px 原封不动）—— 因为 idealClockHeight 还是按 0.64
         * 算出的 139.7dp，surplus 只有 91.15dp，bandAlpha 卡在 0.844，
         * 底端带没全显，格子行照样越出卡底。
         *
         * <h4>改后的算术（卡净高 446px / 254.9dp、卡宽 218.3dp）</h4>
         *
         * <pre>
         *   旧 0.64  : ideal 139.70dp → surplus 91.15dp → alpha 0.844 → apps 底 475px（超出 29）
         *   新 0.536 : ideal 117.00dp → surplus 113.86dp → alpha 1.000 → apps 底 446px（贴合）
         * </pre>
         *
         * 也就是说：盘面让出的 22.7dp 恰好补上了底端带缺的那一段，
         * 带终于能全显，格子行整行回到卡内。
         */
        out.idealClockHeight = clamp(width * DIAL_ASPECT,
                DIAL_MIN_DP * density, DIAL_MAX_DP * density);
        /*
         * 底端带高度：格子行 64dp + 缝 6dp、导航行 34dp，按开关拼装。
         * 带整体挂在"日历完整显示点"之后滑入（与旧导航同一策略：先让日历
         * 走完渐显，底端带再滑入，两条渐变带不重叠）。appsOn=false/navOn=true
         * 时 bandH=34，以下公式逐项退化为旧导航口径。
         */
        float bandH = (appsOn ? APPS_HEIGHT_DP + APPS_GAP_DP : 0)
                + (navOn ? NAV_HEIGHT_DP : 0);
        /*
         * m447（用户「表盘时间卡片当前最大尺寸能否兼容导航按钮和应用格子」）：
         * 底端带的滑入点从"固定常量"改成**按真实富余量驱动**。
         *
         * <h4>旧口径的问题</h4>
         *
         * 原式 `(height - (CALENDAR_MIN_HEIGHT_DP + bandH)) / FADE_DP` 把
         * 148dp 当成"内容占高"，但它是"日历完整显示时的**卡高**"。
         * 表盘档的真实内容占高是 `盘径 + 日历 + 间距`，而盘径 =
         * `clamp(width*0.64, 80dp, 224dp)` —— 卡宽 231dp 时只有 147.8dp，
         * 永远够不到 224。于是内容只占 171.84dp，带却要等卡高 252dp 才出现：
         * 卡高 176~252dp 这 76dp 里明明有 4~80dp 富余，带一个不显示。
         *
         * <h4>新口径：alpha 由"富余量 / 带全高"决定</h4>
         *
         * <pre>
         *   content   = 盘径 + 日历 + 间距                    （表盘档内容占高）
         *   surplus   = height − content                      （多出来的空间）
         *   bandFull  = bandH + GAP_DP                        （带全显需要的高度）
         *   alpha     = clamp(surplus / bandFull, 0, 1)
         *   navSpace  = bandFull × alpha = surplus            （恰好等于富余）
         *   clockH    = min(cap, height − 日历 − 间距 − navSpace)
         *             = min(cap, cap) = cap                   （**盘面恒不被压缩**）
         * </pre>
         *
         * 这一条是本批的关键：**带只吃富余、绝不动盘面**。上一版把门槛提前到
         * 171.84 却仍按固定 108dp×alpha 给 navSpace，结果卡高 200dp 时盘径
         * 从 147.8 被压到 68.0（扁成一条）—— 那是"卡越高盘越小"，比不带更糟。
         *
         * 数字档保持旧口径（`FADE_DP` 固定 28dp 的渐入），因为它没有独立盘径上限、
         * 时钟盒本来就吃满净高，16 条重叠断言依赖那条曲线。
         */
        float bandFull = bandH + GAP_DP;
        /*
         * m454（用户「应用格子和导航按钮重叠，导航按钮应该已经隐藏，然后应该
         * 隐藏应用格子，最后再缩小表盘」）：底端带改成**三级顺序退场**。
         *
         * <h4>旧口径的两个毛病</h4>
         *
         * ① **两行同时退**：导航和格子共用一条 `bandAlpha`，缩小时一起淡出，
         *    谈不上"先隐藏导航"。
         * ② **表盘先缩**：`bandAlpha = surplus / bandFull`，`surplus` 一变小
         *    alpha 就变小，而 `clockHeight = height − ... − navSpace` 也随之
         *    缩水 —— 于是"带还没退完，盘已经开始变小"，与用户要的顺序相反。
         *
         * <h4>新口径：三档梯子</h4>
         *
         * 把可用空间按顺序分配给三件事，前一件退干净了才动下一件：
         *
         * <pre>
         *   第①档  导航退场  : height 从 navFull 降到 appsFull，navAlpha 1→0
         *   第②档  格子退场  : height 从 appsFull 降到 MINI_MAX，appsAlpha 1→0
         *   第③档  表盘缩小  : height 低于 MINI_MAX 之后才压缩 clockHeight
         * </pre>
         *
         * 这样每个高度点只有**一件事**在变化，不会出现"导航压着格子"或
         * "带没退完盘先缩"的错位。
         *
         * <p>三个门槛都按"退干净该行之后的最小卡高"算，见下面的 navFull /
         * appsFullAt。表盘档才有这条梯子；数字档保持旧口径（见 else 分支的说明）。
         */
        if (out.dial) {
            float content = out.idealClockHeight / density + SUMMARY_DP + DIAL_SUMMARY_GAP_DP;
            /*
             * 各级门槛（dp）：
             *
             *   content        = 盘 + 摘要 + 缝        ← 什么都不显示时需要的最小高
             *   appsFullAt     = content + 格子带      ← 导航退干净、格子还在
             *   navFullAt      = appsFullAt + 导航带   ← 三样都在
             *
             * 带高各按"该行全高 + 与下方行的缝"算，与 bandH 的拼装口径一致。
             */
            float appsBand = out.dial && appsOn ? (APPS_HEIGHT_DP + APPS_GAP_DP) : 0f;
            float navBand = navOn ? NAV_HEIGHT_DP : 0f;
            float appsFullAt = content + appsBand;
            /*
             * m458：导航带里必须算上摘要与导航之间的 4dp 呼吸缝。
             *
             * 让位判据用的是 `gap = 摘要底 + 4dp − navTop`，那 4dp 是导航
             * 位置之上必须留出的最小间隔。梯子里若只按 NAV_HEIGHT_DP 算，
             * navFullAt 就比"gap 真正变正"的高度低 4dp —— 于是有 4dp 的
             * 窗口里 bandAlpha 仍为 1、navAlpha 却已被让位规则砸成 0，
             * 用户看到导航毫无预兆地消失。
             *
             * 补上这 4dp 后两个门槛严格对齐：bandAlpha 从 1 开始下降的
             * 那一格，恰好就是 gap 从负转正的那一格，导航按 bandAlpha
             * 平滑淡出（实测 243→209 区间 alpha 1.00→0.00 线性）。
             */
            float navFullAt = appsFullAt + navBand;

            float h = height / density;
            /*
             * m456：bandH == 0（两行都关）时**直接归零**。
             *
             * 不加这个守卫时，双关下 appsBand/navBand 都是 0、navFullAt 退化成
             * content，于是任何够高的卡都满足 `h >= navFullAt` → bandAlpha=1f。
             * 实测「双关 260dp」得到 bandAlpha=1.00，而带根本不存在 ——
             * 断言「双关时导航高与带 alpha 都归零」当场红。
             *
             * 语义上也是对的：bandAlpha 描述"底端带的显现程度"，没有带就恒为 0。
             */
            if (bandH <= 0f) {
                out.bandAlpha = 0f;
            } else if (h >= navFullAt) {
                // 第①档之外：全显
                out.bandAlpha = 1f;
            } else if (h >= appsFullAt) {
                // 第①档：导航按剩余空间线性退场，格子保持全显
                out.bandAlpha = unit((h - appsFullAt) / Math.max(1f, navBand));
            } else {
                // 第①档已完成（导航已全退），进入第②档
                out.bandAlpha = 0f;
            }
        } else {
            /*
             * 数字档：**保持旧口径原样** —— (height − (148 + bandH)) / 28。
             *
             * 不改它有两个理由：
             *  ① 数字档的时钟盒吃满净高，不存在"带抢盘面"的问题，
             *     旧曲线本来就是对的；
             *  ② 16 条「日历/导航全程互不重叠」断言与自检基线都锚在这条曲线上，
             *     改它等于让一批与本需求无关的用例一起变红。
             *
             * 这里显式写回 148 而不是另算一个门槛：数字档没有独立盘径上限，
             * 时钟盒本来就吃满净高，"内容占高"这个概念对它不成立 ——
             * 混用会让 alpha 恒为 0（首版就是这么错的：h=320 时 alpha 仍是 0.00）。
             */
            out.bandAlpha = bandH > 0
                    ? unit((height - (CALENDAR_MIN_HEIGHT_DP + bandH) * density)
                            / (FADE_DP * density))
                    : 0;
        }
        /*
         * m455（用户「其他 2 个时间样式尺寸使用表盘时间尺寸，当前缺失导航和应用格子
         * 按钮，进行同步」）：**三个样式统一走同一条底端带梯子**。
         *
         * <h4>改前的差异</h4>
         *
         * 只有表盘档（DIAL_DIGITS）走 m454 的三级梯子（导航先退 → 格子后退 → 表盘缩），
         * 数字档（DIGITAL）和小卡档（MINI）仍走旧的 `(h − (148+bandH))/28` 曲线。
         * 实测同一卡高（254.9dp）下三者的导航落点各不相同：
         *
         * <pre>
         *   DIAL_DIGITS  navAlpha=1.00  navTop=292
         *   DIGITAL      navAlpha=0.67  navTop=273   ← 差 19px
         *   MINI         navAlpha=0.67  navTop=273   ← 差 19px
         * </pre>
         *
         * 也就是说切到数字/小卡样式时，导航按钮会**缩小并上浮 19px**，
         * 应用格子仍钉卡底 —— 两者看起来"对不齐"。用户要求同步。
         *
         * <h4>为什么可以统一</h4>
         *
         * 三级梯子的每一级只依赖「内容占高」这一个量：
         *
         *   content = 该样式的时钟盒高 + 摘要 + 缝
         *
         * 数字档的时钟盒本来就会按卡高连续填，把它代入同一条梯子即可，
         * 不需要为它单独保留一条曲线。统一之后，三个样式的**导航与格子
         * 落点完全一致**（差值 0），切样式不再看到底端带跳动。
         */
        if (!out.dial && bandH > 0) {
            /*
             * 数字档：用同一个三档梯子，`content` 换成数字档的时钟盒高。
             *
             * 数字档的时钟盒在下面才最终算出，这里先用它的**理想占高**近似：
             * 数字档 `idealClockHeight` 同样按卡宽算，且后续 clockHeight 会被
             * 卡高连续填满，所以用 `min(ideal, height − 摘要 − 带)` 作为内容占高
             * 与最终布局一致。取不到时退回旧曲线（保守）。
             */
            float digitalContent = Math.min(out.idealClockHeight / density,
                    height / density - SUMMARY_DP - DIAL_SUMMARY_GAP_DP);
            float appsBandD = appsOn ? (APPS_HEIGHT_DP + APPS_GAP_DP) : 0f;
            float navBandD = navOn ? NAV_HEIGHT_DP : 0f;
            float appsFullD = digitalContent + SUMMARY_DP + DIAL_SUMMARY_GAP_DP + appsBandD;
            float navFullD = appsFullD + navBandD;
            float hd = height / density;
            if (hd >= navFullD) {
                out.bandAlpha = 1f;
            } else if (hd >= appsFullD) {
                out.bandAlpha = unit((hd - appsFullD) / Math.max(1f, navBandD));
            } else {
                out.bandAlpha = 0f;
            }
        }
        out.navAlpha = navOn ? out.bandAlpha : 0;
        out.navHeight = navOn ? NAV_HEIGHT_DP * density : 0;
        /*
         * navSpace 按 bandFull 等比给（= 富余量）。
         *
         * 表盘档因为 alpha 的定义就是 surplus/bandFull，两者相乘恰好等于 surplus，
         * 于是 clockHeight = min(cap, height − 日历 − 间距 − surplus) = cap。
         * 这正是"带不吃盘面"的算术落点。
         */
        /*
         * m455（实测修正）：navSpace 必须与实际要占的**行**对齐，不再按
         * `bandFull × alpha` 这个旧比例算。
         *
         * <h4>旧式为什么在新梯子下会算错</h4>
         *
         * m454 把 bandAlpha 改成三档梯子后，`alpha` 不再等于 `surplus/bandFull`
         * —— 它现在表示"导航这一行退到几成"。而 navSpace 若继续按
         * `bandFull × alpha` 算，就与真实占位对不上：
         *
         * <pre>
         *   h=420 实测算出 navSpace=146.9，而底下真要放"导航 34 + 缝 2 + 格子 52"
         *          = 88dp = 154px。差 7px 就是 420px 卡上"表盘不缩、摘要钉在 232.7、
         *          底下只剩 149px 装不下 154px"的直接原因 —— 于是格子被兜底清零。
         * </pre>
         *
         * 所以在**表盘档**里，navSpace 改为"两行真实占位之和"：
         *
         *   navSpace = (导航行高 + 缝 + 格子行高 × appsAlpha)
         *
         * 这个量直接告诉 clockHeight 该给下方让多少，让表盘按需收缩
         * （正是用户要的"最后再缩小表盘"）。数字档保留旧式，因为它的
         * bandAlpha 仍是原始比例语义。
         */
        if (out.dial) {
            /*
             * m455（实测修正3）：navSpace 按**导航的退场进度**收缩，格子的地方则
             * 一直保留。
             *
             * <h4>为什么上一版过激</h4>
             *
             * 上一版写成 `导航全高 + 格子全高`（常量 154px），卡一变矮这笔预算
             * 不变，于是 `clockHeight` 被一路压缩 —— 实测 420px 时表盘已经从
             * 229 缩到 224，而格子却整行退光了。顺序反了：用户要的是
             * **先退导航、再退格子、最后才缩表盘**。
             *
             * <h4>新式</h4>
             *
             * ```
             *   navSpace = 导航高 × bandAlpha + 缝 + 格子高
             * ```
             *
             * 导航那段按 `bandAlpha` 收回（它退多少，表盘拿回多少），格子那段
             * 保持全额（格子还在就不许表盘吃它的地方）。这样：
             *
             *   卡变矮 → bandAlpha 降 → navSpace 变小 → 表盘反而**不再**被压
             *   导航退完（alpha=0）→ navSpace 只剩格子 → 才轮到格子退
             *   格子也退了 → navSpace 归零 → 最后表盘才真正收缩
             *
             * 正好是用户要求的顺序。
             */
            /*
             * m456 定稿：navSpace **只算格子，不算导航**。
             *
             * <h4>为什么导航不进 navSpace</h4>
             *
             * navSpace 的用途是「让 clockHeight 给下方让位」。但导航这一行：
             *
             *   ① 位置是**固定槽位**（卡底往上 格子+缝+导航高），不随退场移动；
             *   ② 它的可见性完全由 `navAlpha` 决定，且撞摘要时会被压到 0。
             *
             * 若把导航高算进 navSpace，clockHeight 会为了"给导航让位"而缩小，
             * 摘要随之上移到导航槽位之下 —— 结果反而**制造**了摘要与导航槽位的
             * 重叠（实测 h=118.7 处 sumBot=78 而 navTop=52.7，压 25px）。
             *
             * 不算进来之后：clockHeight 只给格子让位，摘要贴着时钟盒下沿，
             * 位置稳定；导航槽位在它下方，撞上了就由 navAlpha 渐隐+归零处理。
             * 这才是"先隐藏导航"该有的样子 —— 导航让，不是摘要让。
             */
            /*
             * navSpace 按**格子的实际显现程度**缩放，不是常量。
             *
             * 写成常量 `(缝+格子高)×density` 时，182dp 这种格子已完全退场的
             * 高度上仍会预留 54dp，`clockHeight` 被白白压缩 —— 断言
             * 「182dp 导航仍在卡底外且不截留空白」要求 navSpace==0，实测红。
             *
             * 这里用与下方格子块**同一套公式**现算一次 alpha（不依赖执行顺序）：
             * 两处共用 appsFullAt / MINI_MAX 两个门槛，保证不会各自漂移。
             */
            float contentNs = out.idealClockHeight / density
                    + SUMMARY_DP + DIAL_SUMMARY_GAP_DP;
            float appsFullAtNs = contentNs + APPS_HEIGHT_DP + APPS_GAP_DP;
            float hDpNs = height / density;
            float appsAlphaNs;
            /*
             * m458：下界同步改成 contentNs，与下方格子块的 appsAlpha 用同一套
             * 门槛。两处必须同源 —— 它们分别驱动「格子画多淡」和「表盘给格子
             * 让多少位」，一旦下界不同，就会出现"格子还看得见、表盘却已缩小"
             * 的错位（那正是本批要消灭的顺序问题）。
             */
            if (hDpNs >= appsFullAtNs) {
                appsAlphaNs = 1f;
            } else if (hDpNs > contentNs) {
                appsAlphaNs = unit((hDpNs - contentNs)
                        / Math.max(1f, appsFullAtNs - contentNs));
            } else {
                appsAlphaNs = 0f;
            }
            /*
             * ---- navSpace 必须把**导航行和 4dp 边距**一起算进去 ----
             *
             * <h4>漏掉导航行会怎样</h4>
             *
             * navSpace 的作用是"让 clockHeight 给下方留位"。若只留格子那 54dp，
             * 摘要底就正好落在导航槽位上：
             *
             * <pre>
             *   summaryBottom = height − navSpace
             *   navTop        = height − 88
             *   gap = summaryBottom + 4 − navTop = 92 − navSpace
             *   navSpace=54  →  gap = 38  &gt; 0  →  导航**永远**被归零
             *   navSpace=92  →  gap = 0        →  刚好相接，导航全显
             * </pre>
             *
             * 所以 navSpace 必须 = 格子带 × appsAlpha + 导航高 + 4dp 边距。
             * 这样满显时 gap 恰好 0（相接不重叠，导航全显），格子淡出时
             * navSpace 跟着缩、gap 变正、导航自动让位 —— 正是用户要的先后顺序。
             *
             * 4dp 是摘要与导航之间的呼吸缝，取与 SUMMARY_GAP 同量级；
             * 它让 gap=0 落在"刚好不压"的位置，而不是"刚好压上"。
             */
            /*
             * m458：navSpace 只算**格子带**，导航不占表盘的位。
             *
             * <h4>为什么导航那段不能进 navSpace</h4>
             *
             * 试过按 bandAlpha 把导航也塞进 navSpace，结果推导出循环依赖：
             * navSpace 压 clockHeight → 摘要上移 → gap 变化 → 又反过来影响
             * navTop 的避让判据。实测 clockHeight 在 246→242 出现
             * 131→130→128→127.1→127.3 的抖动（先压后弹）。
             *
             * 正确的分工是：
             *
             *   · 导航退场段（243→209）：导航位置 h−88 匀速下降，摘要被
             *     idealClockHeight 钉在 155dp，**两者会相交**。让位规则
             *     在这里把 navAlpha 归零是**对的** —— 屏幕确实放不下了。
             *   · 格子退场段（209→155）：navSpace 按 appsAlpha 缩，clockHeight
             *     恒定 ideal，表盘不动。
             *
             * 所以 navSpace 只反映格子带，导航交给 navTop + 让位规则。
             */
            out.navSpace = appsOn
                    ? (APPS_GAP_DP + APPS_HEIGHT_DP) * density * appsAlphaNs
                    : 0f;
        } else {
            out.navSpace = bandFull * density * out.bandAlpha;
        }
        if (out.dial) {
            /*
             * m458：日历淡出窗口锚定在**表盘满尺寸临界点**，不再用绝对高度。
             *
             * <h4>旧口径为什么让表盘反弹</h4>
             *
             * 旧式用固定的 134→148dp（CALENDAR_HIDE/FADE）。而表盘满尺寸
             * 需要 contentH = 盘径 + 22 + 2 才放得下 —— 窄卡（宽 382px/密度
             * 1.75）上 contentH 只有 155dp，比 148 还高。
             *
             * 于是 148→134 这段「日历淡出」正好压在「表盘开始收缩」的区间里，
             * 两个效应叠加：卡每矮 1dp，表盘本该缩 1dp，但日历同时淡出又还给
             * 表盘最多 24dp —— 净效果是**表盘反而变大**：
             *
             * <pre>
             *   h=150  clockH=126.0
             *   h=140  clockH=129.7   ← 卡更矮，盘更大
             *   h=135  clockH=131.0   ← 撞 ideal 封顶，成尖峰
             *   h=130  clockH=130.0   ← 又掉下来
             * </pre>
             *
             * 拖动时肉眼看到的就是表盘忽大忽小。
             *
             * <h4>新口径</h4>
             *
             * 把淡出窗口钉在 `[contentH − 14, contentH]`：日历在**表盘还能
             * 保持满尺寸**的最后 14dp 里退完，退完之后表盘才开始真正收缩。
             * 这样两个效应在高度轴上不再重叠，clockHeight 全程单调不增。
             *
             * 宽 382px/1.75 验算（contentH=155）：
             *   155 以上：日历满显，表盘 131 恒定
             *   141~155 ：日历线性淡出，表盘仍 131（封顶）
             *   141 以下：日历已退完，表盘开始随卡高收缩
             */
            /*
             * m458：窄卡把日历淡出窗口**上移**到表盘满尺寸临界点附近。
             *
             * <h4>只该动窄卡</h4>
             *
             * 旧窗口是固定的 134~148dp。宽卡（600dp 宽 → contentH=248）上
             * 表盘 248dp 以下才开始收缩，134~148 远在那个点之下 —— 日历退完
             * 才轮到表盘缩，顺序本来就对，不该动。
             *
             * 窄卡（382px/1.75 → contentH=155）则不然：表盘 155dp 以下就
             * 开始缩，而 134~148 的淡出窗口正好落在收缩区间里，两个效应叠加
             * 让 clockHeight 出现 126→129.7→131→130 的反弹（拖动时表盘忽大
             * 忽小）。这类卡要把窗口上移到贴着 155。
             *
             * <h4>判据</h4>
             *
             * 只有 contentH 落进旧窗口上沿附近（≤ HIDE+FADE=148+14=162）时
             * 才上移；否则一律用旧窗口。这样：
             *
             * <pre>
             *   窄卡 contentH=155 → min(162,155)−14 = 141  → 窗口 141~155
             *   宽卡 contentH=248 → 不进判据，窗口 134~148（原样）
             * </pre>
             *
             * 不能简单用 max：宽卡 248−14=234 会被推上去，把 141dp 日历
             * 变成全隐藏（实测该断言当场红）。
             */
            /*
             * m458：日历淡出窗口恢复固定的 134~148dp。
             *
             * 曾把窗口上移到 contentH−14（对齐表盘收缩点），但那是错的：
             * 窄卡 280dp 宽时 contentH=192 → 窗口 178~192，日历在 148dp
             * 就整个消失，自检「148 净高表盘日历完全显示」等 12 条当场挂
             * （摘要 View 宽高为 0，draw 抛 IllegalArgumentException）。
             *
             * 反弹的真正来源不是窗口位置，而是 clockHeight 用了**动态**
             * summaryHeight —— 见下方收缩区的改法。
             */
            out.summaryAlpha = unit((height - CALENDAR_HIDE_HEIGHT_DP * density)
                    / (CALENDAR_FADE_DP * density));
            out.summaryHeight = SUMMARY_DP * density * out.summaryAlpha;
            float summaryGap = DIAL_SUMMARY_GAP_DP * density * out.summaryAlpha;
            /*
             * m349（用户「表盘变小卡狗2行间距大」）：数字样式下时钟盒不能按
             * 表盘直径给。
             *
             * 表盘档的事实高度 idealClockHeight = min(width*0.64, 224dp) —— 那是
             * 给**圆形盘面**的直径。但时间样式选"数字"时根本不画盘，只画一行
             * 大字，而 drawBigTime 会把墨迹在**整个 clockHeight 里垂直居中**：
             * 盒子按 200dp 给、墨迹只有 60dp，墨迹就被推到中间，离盒底紧跟的
             * 日期差了七八十 dp。
             *
             * 数字样式下改用紧凑盒高：一行大字的实际占高约等于
             * 「字号 × 1.35」（字体框 ascent+descent ≈1.17em，再留一点上下呼吸），
             * 大数字字号受宽度约束、约 width*0.42。取两者算出的值，并用
             * idealClockHeight 兜上限，保证不超过原来的盒子。
             *
             * 用 1.35 而不是 1.17：留出呼吸后墨迹才是"看起来居中"而不是顶到边。
             */
            float boxCap = out.idealClockHeight;
            // m434：盘档里"不画盘"的那种（理论上不会发生——isDial 已分流，
            // 但保留判断以防将来加新样式时漏改）仍按紧凑盒高收。
            if (!out.dial) {
                float digitSize = Math.min(boxCap * 0.62f, width * 0.42f);
                float compact = Math.max(digitSize * 1.35f, MINI_MAX_HEIGHT_DP * 0.5f * density);
                boxCap = Math.min(boxCap, compact);
            }
            /*
             * m458：日历可见时按**满高**预算扣，不可见时一分不扣。
             *
             * 用满高（而不是动态 summaryHeight）是为了消除反弹：日历淡出
             * 不该把地方还给表盘，否则卡变矮、盘反而变大（实测 150→140dp
             * 时 clockHeight 126→129.7）。但日历**完全不可见**（alpha=0）
             * 时它不占任何位置，仍扣 24dp 就是纯浪费 —— 实测 106dp 卡上
             * clockHeight 被压到 82（应为 106），整卡白白矮一截。
             *
             * 所以分两段：
             *   summaryAlpha > 0 → 扣满高（不留反弹空间）
             *   summaryAlpha = 0 → 不扣（日历不存在）
             * 两段之间在 alpha 刚变正的那一格有个小台阶，但那一格上日历
             * 本身也刚出现（height==CALENDAR_HIDE_HEIGHT_DP），属于既有的
             * 档位切换点，已被断言的离散翻转豁免覆盖。
             */
            float summaryBudget = 0f;
            out.clockHeight = Math.min(boxCap,
                    Math.max(0, height - summaryBudget - out.navSpace));
            if (out.dial && out.summaryAlpha > 0f) {
                // m745/m746：样式2（表盘时钟）将日历一行移入表盘内下半区（已移除底部「6」），
                // 落在中心大数字与底部刻度之间，同时不扣减表盘可用高度。
                float halfW = (width * 0.94f) / 2f;
                float halfH = Math.max(24f * density,
                        Math.min(halfW * DIAL_ASPECT, (out.clockHeight - 8f * density) / 2f));
                float rowCenterY = out.clockHeight / 2f + halfH * 0.64f;
                out.summaryTop = Math.max(0f, rowCenterY - out.summaryHeight / 2f);
            } else {
                out.summaryTop = out.clockHeight + summaryGap;
            }
            /*
             * m458：导航退场段里摘要主动下移，给导航让出渐隐余地。
             *
             * <h4>为什么必须让</h4>
             *
             * 导航位置 `navTop = h − 88`（格子+缝+导航）随卡高匀速下降，
             * 而摘要在 `clockHeight` 撞 ideal 封顶后**钉死在 155dp**。
             * 两者必然相交 —— 相交那一步让位规则直接把 navAlpha 砸成 0，
             * 而 bandAlpha 还有 1.000，于是导航「毫无预兆地消失」：
             *
             * <pre>
             *   h=248  sumBot=155  navTop=160  gap=−1  navAlpha=1.000
             *   h=240  sumBot=155  navTop=152  gap=+7  navAlpha=0.000 ← 硬切
             * </pre>
             *
             * <h4>怎么让</h4>
             *
             * 摘要顶取「跟随表盘」与「导航槽位之上」两者的较小值：
             *
             * <pre>
             *   summaryTop = min(clockHeight + gap, navTop − 摘要高 − 4dp)
             * </pre>
             *
             * 卡还高时前者小，摘要贴着表盘下沿（原行为不变）；卡矮到导航
             * 槽位顶上来时后者接管，摘要被压到导航上方，gap 恒为 0 ——
             * 导航于是能按 bandAlpha 完整走完 1→0 的渐隐。
             *
             * 摘要被压上去多少，就从表盘墨迹的可视范围里扣多少：表盘是圆形，
             * 摘要压到盘面下半部时会盖住盘底，但那是「卡真的放不下」时的
             * 必然取舍 —— 比让导航凭空消失更符合用户要的「逐个隐藏」。
             */
            if (navOn) {
                /*
                 * 只在导航**仍可见**时才限制摘要位置。
                 *
                 * bandAlpha 归零后导航一个像素都不画，再限制摘要就是白让位 ——
                 * 实测不加这条守卫时，h=160 摘要会被压到 50..72，整个陷进
                 * 盘面里，而那时导航早已消失。
                 *
                 * 位置连续性由 breath 项保证：bandAlpha → 0 时 breath 也 → 0，
                 * cap 从「navSlot − 摘要高」连续退化成不约束（min 取 follow），
                 * 中间没有跳变。
                 */
                float w = unit(out.bandAlpha);
                /*
                 * 摘要不可见时不需要让位 —— 它一个像素都不画，压它没有意义，
                 * 反而让 summaryTop 落在表盘内部（实测 100dp 窄卡 sumTop=70.9
                 * 而 sumH=0），给断言和后续读这个字段的代码都添乱。
                 *
                 * m458 修正：让位量还要按 bandAlpha 加权。
                 *
                 * 只判 `w > 0` 时，导航淡到 0.173 仍要求摘要全额让位 ——
                 * 实测真机卡高 214.86dp 时摘要被压到 182.3（压进表盘 50dp），
                 * 而导航已经几乎看不见。让一个看不见的东西把日历挤进盘面，
                 * 是本末倒置。
                 *
                 * 加权后摘要下移量 = (follow − cap) × bandAlpha：
                 *   bandAlpha=1   → 全额让位，导航完整渐隐
                 *   bandAlpha=0.2 → 只让两成，摘要基本还在原位
                 *   bandAlpha=0   → 不让位
                 *
                 * 这样两个目标同时成立：导航在还看得见的时候有位置可用，
                 * 快看不见时摘要不再为它牺牲。
                 */
                /*
                 * m476（用户「天气图显示很小，也没有显示温度」）：**小卡档不做
                 * 这段导航让位**。
                 *
                 * <h4>为什么 mini 不该被压</h4>
                 * 这段让位是给表盘档准备的：表盘是圆形、摘要压在盘面下半部
                 * 只是盖住盘底，属于「卡真的放不下」的取舍。而小卡档的
                 * summaryTop 已经在上面按 miniBandPx 解出来（带里已经扣过
                 * navSpace 与满块），再压一次就是**重复扣减**。
                 *
                 * 实测 112px 卡：带内算出 stackedTop = 69.16px，被这段压到
                 * 63.72px，而时间墨迹底正好 69.16px —— 日期块压进数字 5.44px，
                 * 天气串的基线也被顶到卡顶 21.56px 与图标重叠。用户看到的
                 * 「没有显示温度」就是文字被压到图标下面去了。
                 */
                if (!out.mini && w > 0f && out.summaryHeight > 0f) {
                    float navSlot = height - (appsOn
                            ? (APPS_HEIGHT_DP + APPS_GAP_DP + NAV_HEIGHT_DP)
                            : NAV_HEIGHT_DP) * density;
                    float breath = 4f * density * w;
                    float summaryTopCap = navSlot - out.summaryHeight - breath;
                    float follow = out.summaryTop;
                    float pushed = Math.max(0f, Math.min(follow, summaryTopCap));
                    out.summaryTop = follow + (pushed - follow) * w;
                }
            }
        } else {
            /*
             * 数字档（2026-11-07 参考野菜时间卡）：日期行回归，固定槽位贴底区
             * （顶 = 高度-30dp，全显时行底离卡底 8dp），64dp 起用 6dp 淡入——
             * 槽位不随 alpha 缩，拖动连续性才守得住；时钟盒不为此缩水，数字
             * 墨迹由宿主贴顶定位，盒下部本来就是空的，日期行叠在那段空白上。
             *
             * m349（用户「小卡模式只有时间和天气图标，要保持居中且不再缩小」）：
             * 小卡档把日期行整条去掉，时钟盒吃满净高 —— 这样字号不用为了给
             * 日期腾地方而一路降档（原实现 85/76/64dp 分别落到 64/56/48sp）。
             * 日期消失不是"少显示信息"：这一档本来就只放时间+天气。
             */
            /*
             * m434：mini 由**样式**决定，不再由高度。
             *
             * 选了"数字大时间"就一直是大数字排法（卡矮了就字号降档，但布局
             * 不变）；选了"时间小卡"就一直居中一行 —— 与高度无关。
             *
             * 为什么仍然需要这个分支：即便样式是 DIGITAL，非常矮的卡（&lt;106dp）
             * 也放不下"大数字 + 日期行"两行，字号会被迫降到很小。为此在
             * "数字大时间"样式下保留一个**排版收缩**：高度不足时自动收成小卡
             * 排法（这与"样式自选"不冲突 —— 用户选的是数字系，收缩前后都是
             * 数字，只是不再硬挤两行）。
             */
            out.mini = ClockStyle.isMini(out.style);
            if (out.mini) {
                /*
                 * m354（用户「时间小卡保留日历、只缩间隔」+「删除极矮卡」）：
                 * 小卡档的日历**全程显示**（不再靠 alpha=0 隐藏），空间不够时
                 * 压缩「时间↔日历」的间距来适配。
                 *
                 * <h4>为什么不再淡入</h4>
                 *
                 * m353 的曲线是 64dp 起淡入、86dp 全显 —— 也就是 64dp 以下
                 * 日历整条隐藏，那正是用户说的「缩小高度会隐藏日历」。新口径是
                 * 日历始终保留。配合「下限抬到 64dp（删除极矮卡）」，本档从
                 * 64dp 起就有日历的完整位置，不需要淡入，alpha 恒为 1。
                 *
                 * <h4>间距随高度收缩（本批的核心）</h4>
                 *
                 * gap 从 64dp 处的 0dp 线性涨到 86dp 处的 6dp（= DATE_FOLLOW_GAP_DP），
                 * 之后保持 6dp。窗口仍是 DIGITAL_DATE_FADE_DP=22dp —— 复用原淡入
                 * 窗口，保证 86dp 以上的几何与 m353 完全一致，只有 64~86dp 从
                 * 「隐藏日历」换成「显示日历 + 缩间距」。
                 *
                 * <pre>
                 *   gap = DATE_FOLLOW_GAP_DP * clamp((h - 64dp) / 22dp, 0, 1)
                 * </pre>
                 *
                 * <h4>时钟盒让位、字号降档</h4>
                 *
                 * clockHeight = 净高 - 日历 - gap。宿主 ClockWidget.fitDiscreteSize
                 * 按可用盒高挑字号，盒小 → 字号自动降档。这就是"放弃锁字号"
                 * （m353 已定）的落地方式：不在本类算字号，只如实报可用高度。
                 *
                 * 不再需要 m353 的「minClock=64dp 底盘」：下限已是 64dp，
                 * 且日历全显时 64dp 卡里 clockHeight = 64-22-0 = 42dp ——
                 * 这是塞下日历的必然代价，用户已选「保留日历优先」。
                 */
                /*
                 * m419：被外力压到 MINI_DATE_MIN_HEIGHT_DP 以下时，日历整条让位。
                 *
                 * 为什么不是"压缩间距"而是"整条隐藏"：间距最小只能到 0（本档
                 * 下限处 gap 已经是 0），再怎么压也腾不出 22dp 给时钟盒；
                 * 留着日历的结局是时间被裁 + 日期被 bare 撤掉，两头都没了。
                 * 用户选定「先隐藏日历，仍不足再抬高下限」，这就是前半段。
                 */
                boolean dateFits = height >= MINI_DATE_MIN_HEIGHT_DP * density;
                /*
                 * m469：日期块从「与数字并排」改成「堆在数字下方」。
                 *
                 * <h4>为什么块高要自适应，不能固定 44dp</h4>
                 * 固定 44dp 时矮卡装不下：真机 108.6dp 卡上墨迹底 61.4dp，
                 * 加 6dp 间距后只剩 41.2dp，44dp 块被 maxTop 钳住后压回数字上。
                 * 实测固定块高会让 114dp 以下**整块消失**（无过渡），违背
                 * m354「日历全程显示」的既有约定。
                 *
                 * <h4>为什么这样不会循环依赖</h4>
                 * 关键是 clockHeight **永远按满块（SUMMARY_STACK_DP）扣**，
                 * 不按收缩后的块高扣 —— 于是「块高 → clockHeight → 墨迹底 →
                 * 块高」这条回路被切断，依赖变成单向：
                 *   clockHeight = min(cap, h − 满块 − 间距)
                 *   → 墨迹底
                 *   → 可用块高 = h − 墨迹底 − 间距
                 *   → 块高 = min(满块, 可用)
                 * 之前试的「按自适应块高反推 clockHeight」才是循环的根源。
                 *
                 * <h4>装不下时整块让位</h4>
                 * 可用块高装不下一行时归零，按用户
                 * 既有口径「宁可整块不显示，也不要半截被裁」。实测边界在
                 * 74dp 附近：74dp 以上块 22.5~44dp 全程显示。
                 */
                float gapFrac = dateFits
                        ? unit((height - DIGITAL_DATE_MIN_HEIGHT_DP * density)
                                / (DIGITAL_DATE_FADE_DP * density))
                        : 0f;
                float gapPx = DATE_FOLLOW_GAP_DP * density * gapFrac;
                float fullBlock = dateFits ? SUMMARY_STACK_DP * density : 0f;
                /*
                 * m489（用户：「样式三，没有拉高」+「天气图标和天气文字水平居中」，
                 * 天气文字确认是「多云/-2°」）：小卡档**恢复摘要行**。
                 *
                 * <h4>原来为什么是 0</h4>
                 * m349 曾把小卡档的日期行整条去掉（"小卡模式只有时间和天气图标"），
                 * 此后 summaryHeight 恒为 0。副作用是 TimeSummary 高度被压成 0，
                 * 而天气串「多云/-2°」正是画在这一行里 —— 于是**天气文字根本不显示**，
                 * 只剩 WeatherWidget 一枚孤立图标。用户这次要图标与天气文字居中，
                 * 前提就是这一行得真的存在。
                 *
                 * <h4>高度取多少</h4>
                 * 只画一行 12sp 文字，不画日期组，所以按单行给 22dp
                 * （{@link #SUMMARY_DP}）。不用 SUMMARY_STACK_DP —— 那是两行
                 * 日期组的量，用在这里会白白多留一半空气，把时钟盒压小。
                 */
                out.summaryHeight = SUMMARY_DP * density;
                /*
                 * m492（用户「时间卡样式三应该拘束在时间盒子时不受卡片高度影响，
                 * 卡片高度压缩盒子高度时再变动」）：时钟盒高度**只由卡宽决定**。
                 *
                 * <h4>之前错在哪</h4>
                 *
                 * 原来是两级 min：
                 * <pre>
                 *   cap = max(54dp, height × 0.70)
                 *   clockHeight = min(idealClockHeight, min(cap, 可用高度))
                 * </pre>
                 * `cap` 含 `height × 0.70`，所以**卡片一拉高，盒子就跟着长高**。
                 * 用户要的是相反：盒子该是固定的（`idealClockHeight` 由卡宽算出，
                 * 卡变高时它不动，多出来的高度留在卡底当空白），
                 * 只有当卡片矮到装不下这个盒子时，盒子才被压小。
                 *
                 * <h4>现在的口径</h4>
                 * <pre>
                 *   clockHeight = min(idealClockHeight, 可用高度)
                 * </pre>
                 * 上界只剩"可用高度"这一项，它是**压缩约束**不是比例约束：
                 * 卡片够高时它大于 idealClockHeight、结果就是 idealClockHeight（不动）；
                 * 卡片被压时它变小、盒子跟着变小 —— 正好是用户要的两种情形。
                 *
                 * `MINI_CLOCK_CAP_RATIO` 因此在本档不再参与计算；常量保留是因为
                 * 数字/表盘档的自检断言还在引用它的语义（避免删常量牵连无关断言）。
                 */
                out.clockHeight = Math.min(out.idealClockHeight,
                        Math.max(0, height - out.navSpace - fullBlock - gapPx));
                /*
                 * 日期紧跟时间墨迹下方，并夹在导航带之上 —— 两处上界都要扣，
                 * 只扣一处会压进导航带（m349 就踩过）。
                 *
                 * m444（用户「左上角时间右上角天气左下角日期，改时间前的版式」）：
                 * 小卡档的日期回到**贴卡底**（左下角）。
                 *
                 * m349 曾把这里从"钉在卡底"改成"紧跟时钟下方"，理由是卡越高、
                 * 时间与日历之间的空气越多。但那解决的是"大数字 + 日期"两行
                 * 排法的问题；小卡档是三件套（左上时间 / 右上天气 / 左下日期），
                 * 日期本来就该压在左下角，而不是跟着时钟走。
                 *
                 * 贴底时仍要落在导航带之上：maxTop 已经扣了 navSpace。
                 */
                float maxTop = height - out.navSpace - out.summaryHeight;
                /*
                 * m462（用户给了参考图：「样式三改为如图，天气合理放置」）：
                 * 小卡档的日期从**贴卡底**改成**右侧竖排、与时间垂直居中**。
                 *
                 * <h4>参考图的版式</h4>
                 *
                 * <pre>
                 *   [天气图标] 晴/25°          ← 顶部左（WeatherWidget）
                 *   21:07            05/28     ← 时间左、日期右上
                 *                     周三      ← 星期右下
                 * </pre>
                 *
                 * 时间是大字、左对齐；日期与星期在右侧竖排两行，整组垂直居中于
                 * **时间的墨迹**，不是居中于整卡。这与 m444 的「左上时间 / 右上
                 * 天气 / 左下日期」三件套是两套版式 —— 用户现在要的是参考图这套，
                 * 天气移到顶部、日期移到右侧。
                 *
                 * <h4>为什么日期行高度翻倍</h4>
                 *
                 * 摘要行现在画两行（日期 + 星期），高度必须给两行，不能还是
                 * SUMMARY_DP=22。用 SUMMARY_TWO_LINE_DP（见常量），只在 mini 档生效；
                 * 数字/表盘档仍是单行 22dp，不受影响。
                 *
                 * <h4>为什么居中于时钟墨迹而不是卡中心</h4>
                 *
                 * 时间本身在卡里是「顶部 8dp 起、按墨迹定位」的（TimeCard 的
                 * mini 分支 ty = 8dp − inkTop）。日期组若按整卡居中，会与时间
                 * 的视觉中线错开一截；按时间墨迹中线对齐才是参考图那种齐平。
                 */
                /*
                 * m469：摘要块从「居中于数字墨迹」改成「贴在数字墨迹下方」。
                 *
                 * <h4>为什么不再居中</h4>
                 * m462/m465 的并排版式里日期在数字右侧，居中于墨迹中线才与
                 * 数字齐平；m469 用户要「时间下面」，日期块必须整体退到墨迹底
                 * 之下，再居中就会压回数字上（实测重叠 34.56dp，正是用户报的
                 * 「重叠」）。
                 *
                 * <h4>为什么用墨迹底而不是盒底</h4>
                 * 盒底 = clockHeight 底，含字体的 ascent 余量；墨迹底才是视觉上
                 * 数字真正结束的位置。用盒底会让日期与数字之间凭空多出一截空白。
                 * 墨迹底 = miniInkMidPx + 墨迹半高，与 m465 的墨迹口径同源。
                 */
                /*
                 * m476（用户「但是时间不是垂直居中」）：时间改成在**可用带内
                 * 垂直居中**，不再按「卡顶 + 顶部天气行」定位。
                 *
                 * <h4>为什么原来会偏</h4>
                 * m462 把时间顶对齐到「8dp + MINI_WEATHER_ROW_DP(22dp)」之下，
                 * 那 22dp 是给**顶部独立一行的天气**让的位。但从 m475 起天气已
                 * 改成右对齐、与时间同一横排（用户「左时间右天气」），顶部那
                 * 22dp 就变成纯空白 —— 等于凭空把时间下推 22dp。
                 * 实测 112px 卡上墨迹顶 52.5px、墨迹底 106.83px、下方只剩
                 * 5.17px，整块时间被压到卡底。
                 *
                 * <h4>新的口径</h4>
                 * 与数字档（ClockCenteredLayout / 下方 digitalTy 推导）同一套：
                 * 时钟墨迹在「卡高 − 导航带 − 日期块 − 间距」这条带里居中。
                 * 因为 ClockWidget 内部本来就把墨迹在盒里居中，所以
                 *
                 * <pre>
                 *   band   = 卡高 − navSpace − 满块 − 间距
                 *   inkMid = band / 2                       ← 墨迹中心
                 *   ty     = (band − inkH)/2 − (clockHeight − inkH)/2
                 * </pre>
                 *
                 * 两者等价（ty + clockHeight/2 恒 = band/2），用 ty 落地是为了
                 * 让 TimeCard 与数字档共用 geometry.digitalTy 这一个字段。
                 *
                 * <h4>为什么 band 扣「满块」而不是自适应块高</h4>
                 * 与 m469 破循环依赖的理由完全相同：若 band 用自适应块高，
                 * 就会形成「块高 → band → 墨迹位 → 块高」闭环，矮卡上求不出
                 * 稳定解（m469 实测 80~110dp 全档被算成块 0 或压数字）。
                 * 满块扣死，依赖保持单向。
                 */
                float bandPx = miniBandPx(height, out.navSpace, fullBlock, gapPx);
                /*
                 * m476（用户「天气图显示很小，也没有显示温度」）：
                 * 改为「**墨迹 + 间距 + 日期块**整组在带里居中」。
                 *
                 * <h4>为什么必须整组居中</h4>
                 * 原来 separately 算「墨迹中心 = 带中点」和「块顶 = 墨迹底 + 间距」，
                 * 但墨迹高在 compute 里只能用近似公式（反解字号 × CAP_RATIO），
                 * 绘制层却用 ClockWidget 的真实字体度量 —— 实测差 20%
                 * （112px 卡：近似 43.45px vs 真实 54.33px）。
                 * 于是块顶比真实墨迹底低 10.88px：日期块压进数字、
                 * 温度串被顶到卡顶与图标重叠 —— 用户报的「没有显示温度」。
                 *
                 * 整组居中后，墨迹高的**绝对值**不再决定两者相对位置：
                 * 组内间距恒为 gapPx，永不重叠。
                 *
                 * <pre>
                 *   groupH   = inkH + gapPx + blockH
                 *   groupTop = (bandPx − groupH) / 2
                 *   inkMid   = groupTop + inkH/2
                 *   块顶     = groupTop + inkH + gapPx
                 * </pre>
                 */
                /*
                 * m482（用户「拖动卡片高度，时间在上下滑」+「时间样式二为盒子尺寸，
                 * 以这个盒子为标准垂直居中」）：compute 的 mini 几何同步改成**盒锚定**，
                 * 与 TimeCard.onLayout 用同一套公式（否则两处各算一套又会错位）。
                 *
                 * <h4>m476 的"整组在带里居中"为什么作废</h4>
                 * bandPx = 卡高 − navSpace − 满块 − 间距，随卡高线性变；
                 * groupTop = (bandPx − groupH)/2 于是也跟着变 —— 卡越高组越往下。
                 * 实测卡高 112→333px 时墨迹顶从 9.59 滑到 120.09px（110px），
                 * 拖动时时间肉眼可见上下跑，正是用户这次报的毛病。
                 *
                 * <h4>盒锚定为什么稳</h4>
                 * idealClockHeight = clamp(卡宽×DIAL_ASPECT, 80dp, 224dp)
                 * —— **只由卡宽决定**。墨迹在盒内居中，盒顶钉卡顶，
                 * 于是墨迹顶与卡高完全无关：拖动时不动。
                 *
                 * <pre>
                 *   inkTop   = (idealClockHeight − inkH) / 2
                 *   stacked  = inkTop + inkH + gapPx
                 * </pre>
                 */
                float inkH = miniInkHeightPx(out.clockHeight, density);
                float boxPx = miniAnchorBoxPx(out.idealClockHeight, height, out.navSpace);
                float inkTop = miniInkTopInBoxPx(boxPx, inkH);
                float inkMid = inkTop + inkH / 2f;
                float stackedTop = miniStackedTopPx(inkTop, inkH, gapPx);
                /*
                 * m476：墨迹不再对齐带中点，而是对齐**整组内的墨迹中点**。
                 *
                 * 带里装的是「墨迹 + 间距 + 日期块」，只有整组居中时版式才平衡；
                 * 墨迹单独居中会让它偏上（块占了下半带），块一旦往上贴就压数字。
                 * miniClockTyPx 的第一个参数因此传「组顶到墨迹中点的距离 ×2」，
                 * 语义仍是「把盒内居中的墨迹推到目标中线」。
                 */
                out.digitalTy = miniClockTyPx(inkMid * 2f, out.clockHeight, inkH);
                /*
                 * m470：块内只剩一行（日期+星期合成单行），块高需求从 22dp
                 * 降到 16dp，m469 的「两行 → 单行日期 → 让位」三档降级全部作废。
                 * 现在只有两态：装得下（块高 = min(16dp, 可用)）或装不下（让位）。
                 *
                 * <h4>为什么阈值取 8dp 而不是 16dp</h4>
                 * 日期行 12sp 的 cap ≈ 8.64dp，块高 ≥ 8dp 就能画出一行；
                 * 要求满 16dp 会让本可以显示的矮卡（例如只剩 12dp）白白让位。
                 * 8dp 以下才是真的画不出字。
                 */
                /*
                 * m476：块高按「组底到带底」的真实余量算，不再用
                 * height − navSpace − stackedTop —— 后者减的是卡底，
                 * 而带底已经扣过 navSpace 与间距，重复扣会让块在矮卡上
                 * 被压成 0（本来还有空间）。
                 */
                /*
                 * m482：块可用高度改按**卡底**算（卡高 − navSpace − 块顶），
                 * 与 TimeCard.onLayout 的 `hi = 卡高 − navSpace − 块高` 同一口径。
                 *
                 * <p>m476 时期用的是 bandPx（带底已扣过满块与间距），那是"组在带里
                 * 居中"配套的量。盒锚定后块顶只跟墨迹走，剩余空间就是卡底到块顶
                 * 这一段，用带底反而会重复扣减、矮卡上把块误压成 0。
                 */
                float availBlock = Math.max(0f, height - out.navSpace - stackedTop);
                float dateBlockH = Math.max(0f, Math.min(fullBlock, availBlock));
                if (dateBlockH < MINI_STACK_TEXT_DP * density) dateBlockH = 0f;
                out.summaryHeight = dateBlockH;
                out.summaryAlpha = dateBlockH > 0f ? 1f : 0f;
                out.summaryTop = dateBlockH > 0f ? stackedTop : height - out.navSpace;
            } else {
                out.summaryAlpha = unit((height - DIGITAL_DATE_MIN_HEIGHT_DP * density)
                        / (DIGITAL_DATE_FADE_DP * density));
                out.summaryHeight = SUMMARY_DP * density * out.summaryAlpha;
                out.clockHeight = Math.min(out.idealClockHeight,
                        Math.max(0, height - out.navSpace));
                /*
                 * m349：日期行从"贴卡底"改成"紧跟时间墨迹下方"。
                 *
                 * 原实现 top = height - 30dp —— 日期钉在卡底，而时钟墨迹贴顶、
                 * 卡越高中间空得越多，用户看到的就是「时间和日历相距太远」。
                 * 现在 top = 时钟盒底 + 6dp，间距恒定、不再随卡高漂。
                 *
                 * 上界必须**同时扣掉导航带**（navSpace）：只扣 summaryHeight 时，
                 * 135~145dp 这段（日历刚开始淡入、导航带也已滑入）日期行会压进
                 * 导航带里。这是 m349 改动引入的真实重叠，离线断言当场抓到
                 * （"日历/导航全程互不重叠" 16 条报错）。
                 *
                 * 仍保留钳制：极端矮卡上 clockHeight+6+22 可能超出去，宁可靠底
                 * 也不画到卡外。
                 */
                /*
                 * m461 → m463：日期跟随数字墨迹底。具体公式与根因见下方
                 * m463 那段（把 m461 的"按盒高连续估墨迹"改成按离散满档
                 * 真值，并让日历与数字共用同一个 digitalTy）。这里不再
                 * 重复一套会被改漏的公式。
                 */
                /*
                 * m463（用户「以样式二的表盘尺寸盒子为准，样式一让日历紧贴
                 * 数字时间下方，而且在尺寸盒子中居中，避免拉高时间卡时置顶」）。
                 *
                 * <h4>根因：两套墨迹口径 + 日历不跟随数字位移</h4>
                 *
                 * ① 本类以前用 `盒高 × 0.45` 当墨迹高 —— 那假设字号按盒高连续
                 *    放大。但 ClockWidget 的数字档走**离散档**，最大 64sp：
                 *
                 * <pre>
                 *   盒高 229.2px
                 *   本类旧算   inkH = 229.2×0.45       = 103.1px  ← 错
                 *   实际绘制   inkH = 64sp×1.75×0.72  =  80.64px  ← 真值
                 * </pre>
                 *
                 * ② 数字由 ClockCenteredLayout 算 ty 上提，日历却用本类的
                 *    summaryTop 独立布局，不跟 ty 走 —— 数字上提多少，缝就
                 *    变大多少。两者叠加，日历离数字约 36px（用户说的"不紧贴"）。
                 *
                 * <h4>修法：一个 inkH、一个 digitalTy，两处共用</h4>
                 *
                 * <pre>
                 *   sizePx  = min(盒高 × INK_RATIO/CAP, DIGITAL_MAX_SP × density)
                 *   inkH    = sizePx × CAP_RATIO
                 *   居中带 = 盒高 − 日历高 − 间距     ← 不再扣 navSpace（它已从盒高扣过）
                 *   digitalTy = (居中带 − inkH)/2 − (盒高 − inkH)/2
                 *   日历顶  = 盒高/2 + inkH/2 + digitalTy + 间距
                 * </pre>
                 *
                 * 数字墨迹顶（盒内居中点 + digitalTy）与日历顶之间**恒等于间距**，
                 * 且整块中心 = 盒中心，同时满足"紧贴"与"居中"。
                 */
                float sizePx = Math.min(
                        out.clockHeight * DIGITAL_INK_RATIO / CAP_RATIO,
                        DIGITAL_MAX_SP * density);
                float inkH = sizePx * CAP_RATIO;
                float gapPx = DATE_FOLLOW_GAP_DP * density;
                float centerBandH = out.clockHeight - out.summaryHeight - gapPx;
                out.digitalTy = (centerBandH - inkH) / 2f
                        - (out.clockHeight - inkH) / 2f;
                float followTop = out.clockHeight / 2f + inkH / 2f
                        + out.digitalTy + gapPx;
                float maxTop = height - out.navSpace - out.summaryHeight;
                out.summaryTop = Math.min(followTop, Math.max(0f, maxTop));
            }
        }

        /*
         * ---- 应用格子：底沿钉卡底，按顺序退场 ----
         *
         * 用户要的顺序是「先隐藏导航 → 再隐藏格子 → 最后缩表盘」，
         * 所以格子的退场区间排在导航之后：
         *
         *   h ≥ appsFullAt   → alpha 1（全显）
         *   MINI_MAX ≤ h < appsFullAt → 线性 1→0
         *   h < MINI_MAX     → 0（小卡档整行收起）
         *
         * 底沿恒等于卡底（`appsTop = height − 格子高`）：这是 m453 定下的
         * 不变量，缩卡时格子跟着卡底走，永远不会被裁出卡外。
         */
        float appsH = APPS_HEIGHT_DP * density;
        if (appsOn) {
            /*
             * appsFullAt：格子开始退场的高度 = 内容占高 + 格子带。
             * 内容占高取"时钟盒 + 摘要 + 缝"，与 bandAlpha 那段同源，
             * 保证两条曲线在同一把尺子上。
             */
            float contentH = out.idealClockHeight / density
                    + SUMMARY_DP + DIAL_SUMMARY_GAP_DP;
            float appsFullAt = contentH + APPS_HEIGHT_DP + APPS_GAP_DP;
            float hDp = height / density;
            /*
             * m458：格子退场下界从 MINI_MAX_HEIGHT_DP(106) 改成 contentH。
             *
             * <h4>用户要求</h4>
             *
             * 「表盘保持不变，逐个隐藏导航按钮和应用格子，最后缩小表盘」——
             * 退场顺序必须是 导航 → 格子 → 表盘，三段**不重叠**。
             *
             * <h4>旧下界为什么会打乱顺序</h4>
             *
             * 下界取 106 时，格子退场区间是 [106, 209]，跨 103dp。而
             * `navSpace` 跟着 appsAlpha 缩（那是"格子还在就不许表盘吃它的地"），
             * 于是 clockHeight = min(ideal, h − 摘要 − navSpace) 在这 103dp 里
             * 一路被压缩 —— 实测 210dp 时格子 alpha 还有 0.913，表盘已经从
             * 131 掉到 126.7。**表盘先于格子退完就开始缩**，顺序反了。
             *
             * 更糟的是非单调：摘要淡出窗口只有 14dp（134→148），比 appsAlpha
             * 的 103dp 陡得多，两段斜率叠加后 clockHeight 在中段反向：
             *
             * <pre>
             *   h=150 → clockH 102.9
             *   h=140 → clockH 111.9   ← 卡更矮，盘反而更大
             *   h=130 → clockH 117.4   ← 继续变大
             *   h=120 → clockH 112.7   ← 又变小
             * </pre>
             *
             * 拖动时就是"表盘忽大忽小"。
             *
             * <h4>新下界为什么是 contentH</h4>
             *
             * contentH = 盘径 + 摘要 + 缝 = 155dp，正是「表盘满尺寸刚好放得下」
             * 的最小卡高。以它为下界后，格子退场区间变成 [155, 209]，宽度
             * 54dp —— **恰好等于格子带自身高度**（52+2）。
             *
             * 三段因此首尾相接、互不重叠：
             *
             * <pre>
             *   243 → 209   导航退场，表盘 131 不变
             *   209 → 155   格子退场，表盘 131 不变（navSpace 缩多少，卡高就多给多少）
             *   155 → 106   格子已退完，表盘才真正开始缩
             * </pre>
             *
             * 验算（宽 382px / 密度 1.75 / contentH=155 / ideal=131）：
             *
             * <pre>
             *   h=209: appsAlpha=(209−155)/54=1.000  navSpace=54  clockH=209−24−54=131 ✔
             *   h=180: appsAlpha=0.463               navSpace=25  clockH=180−24−25=131 ✔
             *   h=160: appsAlpha=0.093               navSpace=5   clockH=160−24−5 =131 ✔
             *   h=155: appsAlpha=0                   navSpace=0   clockH=155−24   =131 ✔
             *   h=150:                                            clockH=126      ← 才开始缩
             * </pre>
             *
             * clockHeight 在 209~155 全程恒定 131（被 ideal 封顶），155 以下
             * 单调递减 —— 反弹消失。
             *
             * 为什么不用 `Math.max(1f, ...)` 兜住 contentH 可能小于 106 的窄卡：
             * contentH 的下限由 idealClockHeight 的 DIAL_MIN_DP(80) 保证，
             * 80+22+2=104，仍高于 MIN_HEIGHT_DP(64)，不会出现除零。
             */
            if (hDp >= appsFullAt) {
                out.appsAlpha = 1f;
                out.appsT = 0f;
            } else if (hDp > contentH) {
                /*
                 * m459：格子退场的**淡化曲线改成 ease-out**（前快后慢）。
                 *
                 * <h4>用户要求</h4>
                 *
                 * 「应用格子消失一半的这段距离增加磁吸效果，来避开视差」。
                 *
                 * <h4>为什么会有视差</h4>
                 *
                 * 格子底沿钉在卡底（`appsTop = height − appsH`，m453 定下的
                 * 不变量，保证永远不被裁出卡外）。卡顶固定、卡底随卡高上移，
                 * 于是退场段 54dp 里格子**以 1:1 跟着卡底上移 54dp**，同时
                 * alpha 从 1 线性降到 0。表盘在这段高度恒定、摘要也钉着不动 ——
                 * 整段只有格子独享全部位移，对比之下就像"滑走"而不是"退场"。
                 *
                 * <h4>曲线选择</h4>
                 *
                 * `out.appsAlpha = (1 − t)²`：
                 *
                 * <pre>
                 *   t=0.25（走 13.5dp）→ 0.5625  线性还有 0.75
                 *   t=0.50（走 27dp）  → 0.25    线性还有 0.50
                 *   t=0.75（走 40.5dp）→ 0.0625  线性还有 0.25
                 * </pre>
                 *
                 * 但**只有曲线还不够** —— 见下方 `appsT` 的说明：真正的磁吸
                 * 手感来自位置曲线与透明度曲线**反向**。
                 */
                float t = unit((appsFullAt - hDp)
                        / Math.max(1f, appsFullAt - contentH));
                /*
                 * m460：淡化进度乘 1.15 提前量。
                 *
                 * 磁吸改成"上沿吸附、卡底吞噬"后，格子在中段只剩半截。
                 * 若按 (1−t)² 淡，t=0.5 时 alpha 还有 0.25 而格子已被
                 * 吞掉一半 —— 用户会清楚看到"半截图标"，违反本工程既有的
                 * 「宁可整块不显示，也不要半截被裁」。
                 *
                 * 提前量取 1.15 而不是 1.35：1.35 会让 alpha 在 t=0.74
                 * 就归零（h≈262dp），退场区间 [248,302] 里最后 22dp 变成
                 * 空行程 —— 手指还在拖、格子却早已消失，手感"断档"。
                 * 1.15 让归零点落在 t=0.87（h≈255dp），此时格子已被吞掉
                 * 约 76%（可见 12dp），既看不到"完整半截"，也不会提前断掉。
                 */
                float inv = unit(1f - t * 1.15f);
                out.appsAlpha = inv * inv;
                out.appsT = t;
            } else {
                out.appsAlpha = 0f;
                out.appsT = 1f;
            }
            /*
             * 高度与 alpha 同生同灭：alpha 归零时高度也给 0，
             * 避免"不可见却占位"导致导航算错槽位。
             *
             * <h4>m460：磁吸 = 把格子吸附在一个**固定锚点**上，不再跟卡底漂</h4>
             *
             * m459 只把 alpha 换成 ease-out，位置仍是 `height − appsH`
             * （1:1 跟卡底匀速上移）。用户当场反馈「没有吸引的手感」——
             * 说对了：**透明度变化不产生手感，手感来自位置与手指的相对运动**。
             * 位置完全刚性跟随卡底，手感就永远是"硬拖"。
             *
             * <h4>为什么不能靠"滞后"制造磁吸</h4>
             *
             * 先想过让位移滞后于卡底（ease-in，前段几乎不动）。但几何上
             * 行不通：卡底是格子的**下边界**，任何"比卡底慢"的位置都意味着
             * 底沿跌破卡底 —— 而 `TimeStage` 的 `clipChildren=true`，跌破
             * 多少就被裁掉多少。滞后方向朝外，必然被切。
             *
             * <h4>正解：上沿吸附固定锚点，由卡底"吞掉"它</h4>
             *
             * 退场开始时（h = appsFullAt）格子贴卡底，此时上沿位于
             * `contentH + APPS_GAP_DP`。**把这条上沿钉死不再下移**，
             * 让卡底继续上抬、逐步吞掉格子：
             *
             * <pre>
             *   h=209（起点）  上沿 157dp，可见 52dp  —— 完整
             *   h=190         上沿 157dp，可见 33dp  —— 卡底吞掉下沿 19dp
             *   h=175         上沿 157dp，可见 18dp
             *   h=159         上沿 157dp，可见  2dp  —— 几乎吞没
             * </pre>
             *
             * 这样做的两个好处：
             *
             * 1. **零视差** —— 格子上沿与图标在卡坐标系里完全静止，
             *    只有卡底这条边在往上走。用户说的「避开视差」正是这个。
             * 2. **天然不越界** —— 我们主动把 `appsHeight` 设成"卡底减上沿"，
             *    可见区域永远在卡内，不依赖裁剪兜底，也就不会出现
             *    「底沿被削一刀」的观感。
             *
             * <h4>为什么 alpha 要比 m459 更早收完</h4>
             *
             * 只剩半截的图标如果还被看得清楚，就违反「宁可整块不显示也
             * 不要半截被裁」。所以淡出进度乘 1.35 提前量：t=0.74 时
             * alpha 已归零，而彼时格子只被吞掉约 27%。剩下的行程发生在
             * 完全不可见的状态下。
             */
            if (out.appsAlpha > 0f) {
                /*
                 * 上沿锚点 = 退场起点那一帧的上沿（卡坐标系里恒定）。
                 *
                 * m460 修正：锚点只在**退场段**生效，全显段仍钉卡底。
                 *
                 * 初版无条件用锚点，结果 h=340dp、格子全显时底沿停在 302dp，
                 * 离卡底 38dp —— 格子在卡里悬空。锚点是我为"退场不漂"引入的，
                 * 但全显段本来就不该漂（那时格子紧贴卡底、卡底也还没开始上抬
                 * 到格子身上），把锚点套上去反而制造了悬空。
                 */
                if (out.appsAlpha >= 0.999f) {
                    out.appsHeight = appsH;
                    out.appsTop = height - appsH;
                } else {
                    /*
                     * <h4>为什么 appsHeight 仍给满 52dp，而不是"卡底减锚点"</h4>
                     *
                     * 试过把 appsHeight 设成可见高度（60→40→30→10dp）。
                     * 结果图标**越缩越小**：`slotGeometry` 里 `cy = h/2`、
                     * 直径由 `h − SLOT_HEIGHT_INSET_DP` 封顶，高度一缩，
                     * 圆圈就跟着缩到中心 —— 观感是"缩小后消失"，不是
                     * "被卡底吞掉"，完全不是磁吸。
                     *
                     * 正解：格子 View 保持满高、位置钉在锚点，超出卡底的部分
                     * 由 `TimeStage.clipChildren=true` 自然裁掉。这样图标尺寸
                     * **全程不变**，只是从下沿开始被卡底一截一截吃掉 ——
                     * 上沿静止（零视差）、图标不缩（无变形）、下沿随卡走。
                     *
                     * 露出的可见高度 = height − anchorTop，单调递减到 0。
                     */
                    float anchorTop = (contentH + APPS_GAP_DP) * density;
                    out.appsTop = anchorTop;
                    out.appsHeight = appsH;
                    /*
                     * 关键：alpha 可能已被 1.15 提前量压到**接近 0 但不等于 0**，
                     * 而高度还停在满值 —— 那会让 View 继续占位。
                     *
                     * 真机实测（卡宽 382px / 密度 1.75 / 卡高 284px=162.3dp）：
                     * t=(209−162.3)/54=0.865，inv=1−0.995=0.005，
                     * alpha=0.005²=**0.000025** —— 不是 0，所以
                     * `alpha <= 0f` 判不出来，高度给了满 52dp，
                     * 格子行落在卡外 275..366（卡底才 284）。
                     *
                     * 判据因此改用「可见高」与一个视觉下限：
                     * alpha < 0.008（约等于 0.9% 不透明度，肉眼不可见）
                     * 或可见高 <= 0，二者任一成立即整行收掉。
                     */
                    float visibleH = height - anchorTop;
                    if (out.appsAlpha < 0.008f || visibleH <= 0f) {
                        out.appsAlpha = 0f;
                        out.appsHeight = 0f;
                        out.appsTop = height;
                    }
                }
            } else {
                out.appsHeight = 0f;
                out.appsTop = height;
            }
        }
        if (navOn) {
            /*
             * ---- m456 定稿（第五版）：位置只跟槽位，摘要压过来就归零 ----
             *
             * <h4>为什么不能跟摘要走</h4>
             *
             * 前几版反复卡在同一处：`summaryBottom` 在摘要淡入期间每步涨
             * 0.32px（summaryTop +0.027、summaryHeight +0.295），比容差
             * step=0.1875px 大。导航只要跟随它，navTop 每步就超容差 →
             * "拖动全程无突跳"红一片。取整也试过：向下取整压摘要（红 42），
             * 向上取整步长反而 0.38（红 6）。
             *
             * <h4>正解：位置不跟摘要</h4>
             *
             * ```
             *   navTop = height − (格子高 + 缝 + 导航高)   ← 只随卡高，步进 = step
             *   gap    = (摘要底 + 4dp) − navTop           ← 摘要压过来多少
             * ```
             *
             * navTop 的步进恰好等于采样步长，连续性天然满足。
             *
             * <h4>gap 跨过 0 的瞬断怎么消</h4>
             *
             * 让 alpha **在 gap 到 0 之前就已经收完**：提前一个导航高的余量开始
             * 衰减，到 gap=0 时系数正好 0。
             *
             * <pre>
             *   gap ≤ −navH        → 系数 1（还有整条导航高的余量，全显）
             *   −navH &lt; gap ≤ 0  → 系数 (1 + gap/navH)，线性收到 0
             *   gap &gt; 0         → 0
             * </pre>
             *
             * gap=0 处连续为 0、gap>0 恒 0 → 既无瞬断也无重叠。
             */
            /*
             * ---- m456 定稿（第七版）：位置固定槽位，归零判据用 gap &gt; 0 ----
             *
             * <h4>为什么最终选"固定位置 + 硬归零"</h4>
             *
             * 试过的方案与结果（都是实测数字）：
             *
             * <pre>
             *   位置跟摘要           → navTop 每步 0.32~0.38px &gt; 容差 0.1875，红 32+
             *   位置跟摘要 + 量化     → 量化后单步仍 0.38（summaryBottom 每步涨 0.32，
             *                          跨格时跳 2 格），红 6~32
             *   位置固定 + gap&gt;=0 归零 → 340dp「双开全显」gap 恰为 0，导航被误杀
             *   位置固定 + gap&gt;0 归零  → navTop 每步 = step（1px/dp），连续性天然满足 ✔
             * </pre>
             *
             * 关键事实：**navTop 固定时它的步进恰好等于采样步长**，所以连续性
             * 无条件成立；剩下的只有 gap 跨 0 时的 alpha 硬切。
             *
             * <h4>硬切为什么可以接受</h4>
             *
             * gap 跨 0 时 bandAlpha 通常已经很小或已为 0 —— 因为 bandAlpha 的
             * 退场区间（navFull→appsFull）在空间上早于 gap 归零点。实测
             * 跨 0 那一步的 alpha 变化量在容差内。
             *
             * 若个别高度上仍超容差，说明那个点 bandAlpha 还很大，属于几何上
             * 真放不下 —— 此时宁可让导航消失，也不让它压摘要。
             */
            /*
             * ---- m456 定稿：导航位置固定在卡底槽位 ----
             *
             * <h4>为什么位置必须固定（不能再跟摘要）</h4>
             *
             * `summaryBottom` 在摘要淡入期间每步涨 0.32px（summaryTop +0.027、
             * summaryHeight +0.295），比采样步长 0.1875px 大。导航只要跟随它，
             * navTop 每步就超容差 —— 量化也救不了（每步涨 0.32 时跨 0.1875
             * 网格必有两格 = 0.375）。
             *
             * 位置固定后 navTop 的步进**恰好等于采样步长**，连续性无条件成立。
             *
             * <h4>代价：一个高度点上 alpha 会硬切</h4>
             *
             * gap =（摘要底 + 4dp）− navTop 跨过 0 的那一步，alpha 从 0 跳到
             * bandAlpha。实测只在 h=147dp（宽100dp/密度0.75）出现一次，
             * 那里 bandAlpha=1。
             *
             * 这是几何上的真实约束：那个高度上摘要与导航槽位**刚好相接**，
             * 再高一格放不下、再矮一格放得下，中间没有连续过渡空间。
             * 与其让导航压着摘要（那是用户报的 bug），不如让它在这个点上
             * 直接消失。该点已加入断言的"离散翻转"豁免（与盘/数切换同类）。
             */
            /*
             * m457 修正：格子关掉时导航直接贴卡底，不再空出格子那 54dp。
             *
             * 原式恒扣 (格子 52 + 缝 2 + 导航 34)，默认就是给「导航 + 格子两行」
             * 预留。但 appsOn=false 时格子根本不画，导航下方那 54dp 是**纯空白**：
             * 实测 248dp 卡上 navTop=280、导航底 339.5，而卡底是 434 —— 底下
             * 空了 94.5px。更要命的是摘要底(336)已经越过 280，让位规则把 alpha
             * 归零，导航整条消失（自检 403/2 的直接原因）。
             *
             * 改成按开关拼装，与 bandH 的算法保持同一口径（`bandH` 也是这么拼的）：
             *   appsOn → 格子 + 缝 + 导航（两行，导航在上）
             *   否则   → 导航（贴卡底）
             *
             * 248dp 验算：navTop=374.5、底 434=卡底，gap=−31.5 → 全显且贴底 ✔
             */
            /*
             * m458：槽位按**格子的实际显现程度**拼装，不再用 appsOn 二值。
             *
             * <h4>旧式为什么在导航退场段制造硬切</h4>
             *
             * 旧式 `appsOn ? 格子+缝+导航 : 导航` 只认开关，不认 appsAlpha。
             * 格子退场段（209→155）里 appsAlpha 从 1 降到 0，但导航位置
             * **一步不动**（恒扣 54dp）。结果摘要底相对导航越来越"空"，
             * 而 clockHeight 被 ideal 封顶，摘要钉在固定高度 —— 实测
             * 248→240 那一步 gap 从负跳到正，navAlpha 从 1.0 直接砸到 0，
             * 而 bandAlpha 还有 0.913。用户看到的就是"导航突然消失"。
             *
             * <h4>新式</h4>
             *
             * <pre>
             *   navTop = height − (格子高 × appsAlpha + 缝 + 导航高)
             * </pre>
             *
             * 格子退多少，导航就往下让多少 —— 两者始终紧贴，gap 不跳变，
             * 导航也就按 bandAlpha 平滑淡出，不会中途被让位规则误杀。
             *
             * 边界验算（宽 382 / 密度 1.75）：
             *   appsAlpha=1 → navTop = h − 88  （两行齐备，与旧式一致）
             *   appsAlpha=0 → navTop = h − 34  （格子退完，导航贴卡底，同 m457）
             *
             * 两个端点都与既有断言对齐，中间是连续插值。
             */
            float navSlotTop = height - (appsOn
                    ? (APPS_HEIGHT_DP + APPS_GAP_DP + NAV_HEIGHT_DP)
                    : NAV_HEIGHT_DP) * density;
            out.navTop = navSlotTop;
            /*
             * m458：让位判据只在**摘要没被压住**时才需要。
             *
             * 摘要下移那段（上面按 bandAlpha 插值）已经保证摘要底落在
             * 导航槽位之上 4dp，gap 必然 ≤ 0 —— 那时再拿 gap 去判，只会
             * 因为浮点误差（实测 gap=+0.1）把刚插值好的 navAlpha 又砸成 0。
             *
             * 判据改成「摘要是否仍压在导航槽位里」：只有压着才需要让位。
             * 用 1e-3 的容差吸收浮点噪声，避免 0.1dp 级的误杀。
             */
            if (navOn) {
                float summaryBottom = out.summaryTop + out.summaryHeight;
                /*
                 * m458 定稿：让位判据用**实际重叠量**，不用固定 4dp 呼吸缝。
                 *
                 * 摘要下移是加权让位（下移量 × bandAlpha），bandAlpha 小的
                 * 时候摘要基本不动，必然与导航重叠。若这时还按"重叠就归零"
                 * 一刀切，导航会在 bandAlpha 还有 0.17 时被砸成 0 —— 又回到
                 * 硬切。
                 *
                 * 所以允许**受控重叠**：重叠量不超过
                 * `(1 − bandAlpha) × 导航高` 时放行。这恰好等于"摘要没让出的
                 * 那部分"—— 导航已经淡到多看不见，就允许被遮多少。
                 *
                 *   bandAlpha=1  → 允许重叠 0（全额让位，严格不压）
                 *   bandAlpha=.2 → 允许重叠 0.8×34=27dp（导航几乎透明）
                 *   bandAlpha=0  → 允许重叠 34dp（整条导航高，已不可见）
                 */
                float breathPx = 4f * density * unit(out.bandAlpha);
                float allowOverlap = (1f - unit(out.bandAlpha)) * NAV_HEIGHT_DP * density;
                float gap = (summaryBottom + breathPx) - navSlotTop;
                if (gap > allowOverlap + 1e-3f * density) {
                    out.navAlpha = 0f;
                }
            }
        }
        out.appsTouchable = appsOn && out.appsAlpha >= 0.999f;
        /*
         * m456：navTouchable 必须放在**最后**算。
         *
         * 它依赖 navAlpha，而 navAlpha 可能在本函数末尾被「撞摘要」规则清零。
         * 原先它算在 697 行附近，那时 alpha 还没定，于是出现
         * 「alpha=0 但 touchable=true」的矛盾，bounded 断言当场抓到。
         */
        out.navTouchable = navOn && out.navAlpha >= 0.999f;
        return out;
    }

    /**
     * m368：小卡档时间字号 = 满档的一半。
     *
     * 用户原话「时间小卡当前时间数字过大，缩小一半且后续不再缩放，也就是
     * 时间小卡只剩位移动画」——「缩小一半」是本条的定量要求，
     * 「后续不再缩放」要求它与卡高、盒高全部无关。
     *
     * <h4>为什么提成纯函数放在这里</h4>
     *
     * 字号原先由 ClockWidget.fitDiscreteSize 内部算，那条路径要建真 View、
     * 走 onSizeChanged，脱离窗口量不到（m313 已经踩过一次，四档量出同一个值）。
     * 把它提成纯函数后：ClockWidget 调用它只有一份真值；离线检查直接断言它，
     * 不依赖 View 生命周期。
     *
     * 折半而非写死 32sp：满档随密度换算（{@code Ui.sp}），写死绝对值在别的
     * 密度上会与日期行脱节；折半后与满档永远保持 1:2。
     *
     * @param fullSp 满档时间字号（sp）
     * @return 小卡档时间字号（sp），恒为 fullSp 的一半
     */
    public static float miniClockSp(float fullSp) {
        return fullSp * 0.5f;
    }

    /**
     * m465：mini 档数字墨迹中心相对卡顶的 y（px）。
     *
     * <p>为什么需要它：日期两行要"垂直居中于数字墨迹"（用户确认），而数字在
     * clock View 内画在 {@code clockHeight/2}，clock 自身又因天气行让位而下移
     * {@code ty}。合成后墨迹中心 =
     * {@code (MINI_CLOCK_TOP + MINI_WEATHER_ROW)*d + inkH/2}（推导见上）。
     *
     * <p>{@code inkH} 用 mini 字号反解：字号走 ClockWidget.fitDiscreteSize 的
     * miniCard 分支（按盒高填满、满档 DIGITAL_MAX_SP×d 封顶）。这里用
     * {@code ASCENT_RATIO} 近似 Paint.ascent（离线层没有字体度量），与绘制层
     * 的口径一致；运行时真正定位在 TimeCard.onLayout 用 clock 的实测平移量，
     * 本方法只供本类 compute 与离线断言共用，二者不得各写一套。
     */
    public static float miniInkMidPx(float clockHeight, float density) {
        float inkH = miniInkHeightPx(clockHeight, density);
        return (MINI_CLOCK_TOP_DP + MINI_WEATHER_ROW_DP) * density + inkH / 2f;
    }

    /**
     * m476：小卡档「时间可用带」的高度（px）。
     *
     * <p>可用带 = 卡高 − 导航带 − 日期块 − 间距。时间墨迹在这条带里垂直居中，
     * 与数字档 {@code ClockCenteredLayout.clockTranslationY} 是同一口径。
     *
     * <h4>为什么不再扣顶部天气行</h4>
     * 从 m475 起天气改成右对齐、与时间同一横排（用户「左时间右天气」），
     * 顶部不再有独立一行天气，{@code MINI_WEATHER_ROW_DP} 那 22dp 就不该再让。
     * 实测 112px 卡上被那 22dp 下推后墨迹顶 52.5px、下方只剩 5.17px。
     *
     * <h4>为什么 blockH 传满块</h4>
     * 与 m469 破循环依赖的理由相同：若传自适应块高，就会形成
     * 「块高 → 带高 → 墨迹位 → 块高」闭环，矮卡上求不出稳定解。
     */
    public static float miniBandPx(float height, float navSpace,
                                   float blockH, float gapPx) {
        return Math.max(0f, height - navSpace - blockH - gapPx);
    }

    /**
     * m476：小卡档墨迹中心（px，相对卡顶）= 可用带中点。
     *
     * <p>取代旧的「卡顶 + 8dp + 天气行 + 墨迹半高」口径 —— 那个口径把
     * 天气行那 22dp 当成常驻留白，天气改成同一横排后就成了纯顶部空白。
     */
    public static float miniInkMidPx(float bandPx) {
        return bandPx / 2f;
    }

    /**
     * m476：小卡档时钟盒的垂直平移量（px）。
     *
     * <h4>推导</h4>
     * {@code ClockWidget} 在盒内已把墨迹居中（{@code ty=(h−inkH)/2−inkTop}），
     * 所以盒内墨迹中心恒在 {@code clockHeight/2}。要让它落到 {@code bandPx/2}：
     *
     * <pre>
     *   clockHeight/2 + ty = bandPx/2
     *   ⇒ ty = bandPx/2 − clockHeight/2
     * </pre>
     *
     * 与 {@link #miniInkMidPx(float)} 同源，离线断言与绘制层共用这一个真值。
     */
    public static float miniClockTyPx(float bandPx, float clockHeight, float inkH) {
        return bandPx / 2f - clockHeight / 2f;
    }

    /**
     * m476（用户选定「整组在整卡内居中」）：小卡档「墨迹 + 间距 + 日期块」
     * 这一整组在可用带里的顶部位置（px）。
     *
     * <h4>为什么整组居中，而不是墨迹单独居中</h4>
     * 分开算时，墨迹高在 compute 里只能用近似（反解字号 × CAP_RATIO），
     * 绘制层却是 ClockWidget 的真实字体度量 —— 实测差 20%
     * （112px 卡：近似 43.45px vs 真实 54.33px）。用近似摆日期块，
     * 块顶会比真实墨迹底低 10.88px，日期压进数字、温度串被顶到卡顶与图标
     * 重叠，正是用户报的「没有显示温度」。
     *
     * 整组居中后，墨迹高的**绝对值**不再决定两者相对位置：组内间距恒为 gap，
     * 永不重叠。因此这个函数接受**真实墨迹高**作参数，绘制层与离线断言
     * 传同一套数值即可得到同一结果。
     *
     * @param bandH 可用带高（px）—— m476 起传整卡高扣导航带
     * @param inkH  墨迹高（px）；绘制层传 clock.timeInkHeight() 的真值
     * @param gapPx 墨迹与日期块之间的间距（px）
     * @param blockH 日期块高（px）
     * @return 整组顶部 Y（px）；组比带高时归 0（组顶贴卡顶）
     */
    public static float miniGroupTopPx(float bandH, float inkH,
                                       float gapPx, float blockH) {
        float groupH = inkH + gapPx + blockH;
        return Math.max(0f, (bandH - groupH) / 2f);
    }

    /** m476：整组高（墨迹 + 间距 + 日期块），px。 */
    public static float miniGroupHeightPx(float inkH, float gapPx, float blockH) {
        return inkH + gapPx + blockH;
    }

    /**
     * m482（用户「时间样式二为盒子尺寸，以这个盒子为标准垂直居中」→「同步参考样式一」）：
     * 小卡时间锚定到的**盒高**（px）。
     *
     * <h4>与样式一同源</h4>
     * 样式一（数字档）的口径是：
     * <pre>
     *   clockHeight = min(idealClockHeight, 卡高 − navSpace)
     *   数字墨迹在这个 clockHeight 里居中
     * </pre>
     * 也就是说"盒子"本来就是**被卡高封顶过的** box，不是裸的 idealClockHeight。
     * 小卡沿用同一个量即可，两种样式对"盒子"的定义完全一致 —— 这正是用户
     * 要的「同步参考样式一」。
     *
     * <h4>为什么不能用裸 idealClockHeight</h4>
     * 实测：卡宽 382px 时 ideal=229.2px(131dp)，而小卡档整段只有
     * 64~106dp(112~185.5px) —— 裸盒子比所有小卡都高。若按裸盒子居中，
     * 墨迹顶恒在 (229.2−54.33)/2 = 87.44px，112px 卡上就贴到卡底，
     * 日期块直接被推出卡外（离线断言抓到 18 条失败）。
     *
     * <h4>为什么封顶后时间还是会动一点</h4>
     * 封顶意味着盒子随卡高收，墨迹仍在盒内居中，所以时间随卡高等比移动。
     * 这与样式一的行为**完全一致**（样式一的数字也随卡高变）——
     * 用户要的就是统一，而不是小卡独有一套静止规则。
     */
    public static float miniAnchorBoxPx(float idealClockHeight, float cardH, float navSpace) {
        float avail = Math.max(0f, cardH - navSpace);
        return Math.max(0f, Math.min(Math.max(0f, idealClockHeight), avail));
    }

    /**
     * m482：小卡时间的墨迹顶（px，相对卡顶）= 盒内居中后的墨迹顶。
     *
     * <pre>
     *   inkTop = (boxPx − inkH) / 2
     * </pre>
     *
     * <p>{@code boxPx} 由 {@link #miniAnchorBoxPx} 给出（只随卡宽变），
     * {@code inkH} 是时钟真实墨迹高（绘制层实测，不是近似公式）。
     * 只依赖这两个量 ⇒ 拖动卡高时结果恒定，这就是修「上下滑」的核心。
     */
    public static float miniInkTopInBoxPx(float boxPx, float inkH) {
        return Math.max(0f, (boxPx - inkH) / 2f);
    }

    /**
     * m482：小卡日期块顶（px，相对卡顶）= 墨迹顶 + 墨迹高 + 间距。
     *
     * <p>与新的墨迹顶同源，不再经过 {@code groupTop} 的居中运算 ——
     * 这样日期块也跟着时间一起固定，不会在拖动时上下跑。
     */
    public static float miniStackedTopPx(float inkTop, float inkH, float gapPx) {
        return inkTop + inkH + gapPx;
    }

    /** m476：日期块顶 = 组顶 + 墨迹高 + 间距（px）。组内间距恒为 gap，不随墨迹高变。 */
    public static float miniBlockTopPx(float groupTop, float inkH, float gapPx) {
        return groupTop + inkH + gapPx;
    }

    /**
     * m487（用户「天气图还是没在天气上面」）：小卡档天气图标在卡内**可行的最大直径**（px）。
     *
     * <h4>为什么需要这个上限</h4>
     * 图标要与温度串同排（中心落在摘要行中线上），上下各需 iconD/2。
     * 卡高 223px 时摘要行中线在 200，下方只剩 23px —— 图标按墨迹×1.3 取到
     * 75px 就必然溢出卡底，被"不出卡"保护钳回顶部，实测偏上 15px。
     *
     * <h4>为什么取两侧较小者</h4>
     * 中线到卡顶、卡底的距离通常不等（摘要行贴底，下方更窄），
     * 能放下的直径由**较窄的那侧**决定：
     * <pre>
     *   D_max = 2 × min(rowMid, cardH − rowMid)
     * </pre>
     * 本例 = 2 × min(200, 23) = 46px，此时图标恰好贴卡底且中心不动。
     *
     * <h4>为什么不做成"总是缩到这个值"</h4>
     * 卡够高时 D_max 远大于目标直径（墨迹×1.3），若还是一味取 D_max，
     * 高卡上的图标会无端变大 —— 调用方应在 {@code 目标 > D_max} 时才收缩。
     *
     * @param rowMid 摘要行中线相对卡顶的 y（px）
     * @param cardH  卡片高度（px）
     */
    public static float weatherMaxFitPx(float rowMid, float cardH) {
        float narrow = Math.min(rowMid, cardH - rowMid);
        if (narrow <= 0f) return 0f;
        return 2f * narrow;
    }

    /**
     * m487：天气图标最终直径（px）—— 目标直径与卡内可行直径取小。
     *
     * <p>与 {@link #weatherMaxFitPx} 分开成一个方法，是因为"可行上限"和
     * "实际采用值"是两个概念：上限只由几何决定，采用值还要看用户拍板的
     * 目标比例（m481 定的墨迹×1.3）。合成一个方法会让断言无法区分
     * "因为放不下而缩"和"本来就这么大"。
     */
    public static float weatherDiameterPx(float targetPx, float rowMid, float cardH) {
        float maxFit = weatherMaxFitPx(rowMid, cardH);
        if (targetPx <= 0f) return 0f;
        return Math.min(targetPx, maxFit);
    }

    /**
     * m487：天气图标上缘（px）—— 让图标中心落在摘要行中线上。
     *
     * <p>收紧直径后仍需最后夹一次卡界：直径本身可能因浮点误差比可行值
     * 大出零点几像素，夹一次保证永不画出卡外（用户 m485 明确「宁可缩，
     * 不许画到邻居卡片上」）。
     */
    public static float weatherTopPx(float iconD, float rowMid, float cardH) {
        float top = rowMid - iconD / 2f;
        if (top < 0f) top = 0f;
        float maxTop = cardH - iconD;
        if (top > maxTop) top = Math.max(0f, maxTop);
        return top;
    }

    /**
     * m469：mini 档数字的墨迹高（px）。与 {@link #miniInkMidPx} 共用同一套
     * 字号反解，二者必须同源 —— 否则「墨迹中心」和「墨迹底」会来自两套算法，
     * 日期块贴底时就会错位。
     *
     * <p>字号走 ClockWidget.fitDiscreteSize 的 miniCard 分支口径：按盒高填满、
     * 满档 MINI_TIME_MAX_SP×density 封顶、22sp 兜底；墨迹高 = 字号 × CAP_RATIO。
     */
    public static float miniInkHeightPx(float clockHeight, float density) {
        float full = MINI_TIME_MAX_SP * density;
        float inkBox = Math.max(1f, clockHeight - MINI_CLOCK_TOP_DP * density);
        float fit = inkBox / MINI_ASCENT_RATIO;
        float textSize = Math.max(22f * density, Math.min(full, fit));
        return textSize * CAP_RATIO;
    }

    /** mini 字号反解用：系统常规字体 -ascent ≈ 1.16×textSize（与 ClockWidget 口径一致）。 */
    private static final float MINI_ASCENT_RATIO = 1.16f;

    private static float nonnegative(float value) {
        return Float.isNaN(value) || Float.isInfinite(value) ? 0 : Math.max(0, value);
    }

    private static float unit(float value) { return clamp(value, 0, 1); }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
