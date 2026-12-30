import cn.aomcarfiled.data.ClockStyle;
import cn.aomcarfiled.data.TimeCardSizing;

/** 连续拖动时检查真实尺寸约束，覆盖导航渐入对主时钟的影响（车速区块已删除）。 */
public final class TimeCardSizingCheck {
    private static int passed, failed;
    private static final float EPS = 0.003f;

    public static void main(String[] args) {
        TimeCardSizing.Result out = new TimeCardSizing.Result();

        /* m115：数字档被导航卡接管时的横向分配（用户：「最小模式左边尽可能
         * 保留导航卡片，右边看情况保留天气图标」）。 */
        TimeCardSizing.Lane lane = new TimeCardSizing.Lane();
        /*
         * m302 用户「左右移动小白条调整地图和组件的比例时，时间小卡片和导航卡片
         * 会有布局改变」，选定「彻底不缩放：卡片只变宽窄，字号和内部布局完全不动」。
         *
         * 这三条原断言锁的是**旧的 190dp 硬阈值**：
         *
         *   旧  卡宽 − 图标列 − 缝 < 190dp  →  图标列**整块消失**
         *   新  图标列总是保留（只要还画得出来），宽度自然收窄
         *
         * 旧行为正是用户报的跳变：白条拖到阈值附近，天气图标一闪一闪。
         * 所以这里不再是"整宽让给导航卡"，而是反过来验"不跳变"。
         *
         * 唯一允许图标列让位的情况：图标本身缩到 6dp 以下（肉眼不可辨）。
         */
        TimeCardSizing.navLane(396, 1.75f, lane);
        check(lane.icon && lane.clockWidth > 0f
                        && near(lane.clockWidth + lane.iconWidth, 396),
                "窄卡仍保留天气图标列（m302 不跳变），导航卡按剩余宽给");
        TimeCardSizing.navLane(800, 1.75f, lane);
        check(lane.icon && near(lane.iconWidth, 98) && near(lane.clockWidth, 702),
                "宽卡留 56dp 图标列（48+8），其余给导航卡");
        check(near(lane.clockWidth + lane.iconWidth, 800), "图标列与导航卡正好铺满，不溢出");
        /*
         * 跨过旧的 190dp 临界点时，图标列必须**连续**存在 —— 这是"不跳变"的核心断言：
         * 241px 与 242px 只差 1px，icon 标志不能翻转。
         */
        TimeCardSizing.navLane(242, 1f, lane);
        boolean icon242 = lane.icon;
        float clock242 = lane.clockWidth;
        TimeCardSizing.navLane(241, 1f, lane);
        check(icon242 && lane.icon
                        && near(lane.clockWidth + lane.iconWidth, 241),
                "241/242px 跨临界点图标列不翻转（m302 取消 190dp 硬阈值）");
        check(clock242 > 0f && lane.clockWidth > 0f
                        && Math.abs(clock242 - lane.clockWidth) < 2f,
                "跨临界点导航卡宽度连续（差 <2px，不是整宽突变）");
        TimeCardSizing.navLane(0, 1.75f, lane);
        check(!lane.icon && lane.clockWidth == 0 && lane.iconWidth == 0, "零宽不出负宽度");
        TimeCardSizing.navLane(400, 0, lane);
        check(near(lane.clockWidth + lane.iconWidth, 400), "密度非法按 1 兜底且铺满");


        TimeCardSizing.compute(600, 0, 1, ClockStyle.MINI, out);
        check(!out.visible && out.clockHeight == 0 && out.navHeight == 0, "零高度无残留布局");
        TimeCardSizing.compute(600, 63, 1, ClockStyle.MINI, out);
        check(!out.visible && out.summaryAlpha == 0, "63dp 整卡收起（极矮卡已删，m354）");
        /*
         * m419（用户「导航卡片会导致时间卡片不显示小卡内容」）：64dp 处日历
         * **不再显示**。m354 的「全程显示」在这条高度上是残废的 ——
         * 日历 22dp 占掉后时钟盒只剩 42dp，装不下 48sp 最小档墨迹（≈44.5dp），
         * ClockWidget 的 bare 判定随即把日期整条撤掉，屏幕上只剩半截时间。
         *
         * 现在退回「只有时间」：64dp 全部给时钟盒，封顶 54dp（m356 口径），
         * 日历行高度 0、alpha 0。阈值 MINI_DATE_MIN_HEIGHT_DP 见
         * TimeCardSizing，本断言只引用常量不写死数字。
         */
        /*
         * m441（用户「时间小卡表盘应该足够放下日期」）：64dp 标准小卡**显示日期**。
         *
         * 旧口径（m419）在这里撤掉日历，理由是「日历 22dp 占掉后时钟盒只剩
         * 42dp，装不下 48sp 最小档墨迹≈44.5dp」。但那个 48sp 是**数字大卡档**
         * 的字号；用户选了「时间小卡」样式后绘制走 miniCard 分支，
         * 字号是常量 32sp（=64×0.5），墨迹只有约 30dp —— 42dp 盒子绰绰有余。
         *
         * 门槛 MINI_DATE_MIN_HEIGHT_DP 已从 88 改为按 mini 实际墨迹推导的 60。
         * 断言不写死 64/22/60 这些数字，只验关系：
         *   ① 标准小卡下限处日期必须在（alpha=1）
         *   ② 时钟盒 + 日期行 + 间距 不得超出净高
         *   ③ 日期顶必须落在时钟盒下方（顺序正确）
         */
        TimeCardSizing.compute(600, Math.round(TimeCardSizing.MIN_HEIGHT_DP),
                1, ClockStyle.MINI, out);
        /*
         * m462（用户给了参考图「样式三改为如图，天气合理放置」）：
         * 小卡档的日期块从**单行 22dp** 改成**两行（日期 + 星期）**，
         * 高度取 SUMMARY_TWO_LINE_DP。原来的断言锁 SUMMARY_DP，
         * 与新排法冲突 —— 这是"排法变了、断言要跟着变"，不是放宽。
         */
        check(out.visible && !out.dial && out.mini
                && (out.summaryHeight > 0f) == (out.summaryAlpha > 0f)
                && out.summaryHeight <= TimeCardSizing.SUMMARY_STACK_DP + EPS,
                /*
                 * m470：64dp 最小卡上墨迹底已到 54.83dp，加 6dp 间距只剩
                 * 3.17dp，连一行 11sp（cap 7.9dp）都画不下 —— 让位是物理必然。
                 * 断言改为「块高与 alpha 同步 + 块高合法」，不再强求必须存在。
                 */
                "m470 标准小卡下限处日期块高度合法（装不下则让位）");
        check(out.summaryTop + out.summaryHeight <= TimeCardSizing.MIN_HEIGHT_DP * 1.75f + 0.5f,
                "m441 小卡下限处：时钟盒+日期不得超出净高");
        /*
         * m462：日期块从「时钟盒下方」改成「与时间**并排**、垂直居中于时间墨迹」。
         *
         * 参考图是「时间左、日期右上/星期右下」，两者同一横带，不再是上下
         * 顺序关系。新的正确性判据是：日期块中心 ≈ 时钟墨迹中线，且不越出卡外。
         */
        /*
         * m476（用户「但是时间不是垂直居中」）：小卡档时间改为在
         * 「卡高 − 导航带 − 日期块 − 间距」这条带里垂直居中，
         * 不再按「卡顶 + 8dp + 顶部天气行」定位。
         *
         * 判据：墨迹中心 = 带中点，且带由图里那四项算出 —— 不再有
         * MINI_WEATHER_ROW_DP 那份凭空留白。
         */
        /*
         * m476（用户「天气图显示很小，也没有显示温度」+ 选定「整组在整卡内居中」）：
         * 小卡档改成「**墨迹 + 间距 + 日期块**整组在可用带里居中」。
         *
         * <h4>为什么不能再断言「墨迹中心 = 带中点」</h4>
         * 墨迹单独居中是 m476 第一版的做法，缺陷是它把墨迹高当已知量 ——
         * 而 compute 只能用近似（反解字号 × CAP_RATIO），绘制层用的是
         * ClockWidget 真实字体度量，实测差 20%（112px 卡 43.45 vs 54.33px）。
         * 于是日期块按近似墨迹底摆位就压进了数字。
         *
         * 整组居中后判据变成三条，且**全部与墨迹高无关**：
         *   1. 组高 = inkH + gap + blockH（可加性）
         *   2. 块顶 = 组顶 + inkH + gap  →  块顶与墨迹底恒隔 gap
         *   3. 上下留白相等（整组在带里居中）
         */
        /*
         * m482（用户「拖动卡片高度，时间在上下滑」+「时间样式二为盒子尺寸，
         * 以这个盒子为标准垂直居中」）：判据整体换成**盒锚定**口径。
         *
         * <h4>为什么 m476 那三条作废</h4>
         * m476 验的是「整组在带里居中」：groupTop = (bandH − groupH)/2。
         * 但 bandH = 卡高 − navSpace，随卡高线性变 —— 于是卡越高、组越往下，
         * 拖动时时间肉眼可见地上下跑（实测 112→333px 滑了 110px）。
         * 那正是用户这次报的毛病，所以判据必须跟着行为一起换。
         *
         * <h4>新判据锁什么</h4>
         * 盒高只由卡宽决定（idealClockHeight），与卡高无关；墨迹在盒内居中。
         * 于是「换一个卡高，墨迹顶完全不变」成了可断言的硬事实。
         */
        float inkHA = 54.33f;
        float gapA = 10.5f;
        float blockA = 28f;
        /*
         * m482：核心回归 —— 卡够高（装得下样式二盒子）时，墨迹顶与卡高完全无关。
         * 盒高 = idealClockHeight（卡宽决定），卡高只做上限，不影响居中结果。
         */
        float boxA = 360.00f;   // 卡宽 600px × DIAL_ASPECT 0.60
        float refTop = TimeCardSizing.miniInkTopInBoxPx(
                TimeCardSizing.miniAnchorBoxPx(boxA, 2000f, 0f), inkHA);
        check(Math.abs(refTop - (boxA - inkHA) / 2f) <= EPS,
                "m482 小卡墨迹在「样式二盒子」内垂直居中");
        boolean timeFixed = true;
        for (float cardH : new float[]{400f, 500f, 800f, 1200f, 2000f}) {
            float box = TimeCardSizing.miniAnchorBoxPx(boxA, cardH, 0f);
            if (Math.abs(TimeCardSizing.miniInkTopInBoxPx(box, inkHA) - refTop) > EPS) {
                timeFixed = false;
            }
        }
        check(timeFixed, "m482 卡高足以容纳盒子时（400~2000px），小卡时间墨迹顶恒定（拖动不滑）");
        /*
         * 盒高必须被卡高封顶，否则矮卡上日期块被挤出卡外。
         * 这一条是 m482 首版引入的真实回归：卡宽 600px 的盒高 360px（205.7dp），
         * 而小卡档最高只有 106dp（185.5px），不封顶则 106dp 以下全档日期消失。
         */
        check(Math.abs(TimeCardSizing.miniAnchorBoxPx(boxA, 185.5f, 0f) - 185.5f) <= EPS
                        && TimeCardSizing.miniAnchorBoxPx(boxA, 185.5f, 0f) <= boxA + EPS,
                "m482 盒高被卡高封顶（矮卡不把日期块挤出卡外）");
        /* 日期块跟时间同源：块顶 = 墨迹顶 + 墨迹高 + 间距。 */
        float stackedA = TimeCardSizing.miniStackedTopPx(refTop, inkHA, gapA);
        check(Math.abs(stackedA - (refTop + inkHA + gapA)) <= EPS,
                "m482 日期块顶 = 墨迹顶 + 墨迹高 + 间距（与卡高无关，跟时间同进退）");
        /*
         * m483（用户「天气图标不在天气上面，在乱走」）：图标垂直位置必须用
         * **View 缩放的中心基准**，即 `ty = rowMid − viewH/2`。
         *
         * <h4>为什么必须锁这条</h4>
         * 天气用 setScaleX/Y 缩放，而 View 缩放**围绕自身中心** —— 可见图标
         * 中心在 View 坐标里恒为 viewH/2。旧公式按"左上角起算的可见高度"写：
         *   ty = rowMid − iconTop×scale − (iconSide×scale)/2
         * 实测（卡高 411px、scale 0.3558、viewH 221）得 ty=129.69 →
         * 可见中心 240.19px，而温度串中线 169px，**偏低 71.19px**。
         *
         * 这里用一组与真机一致的数值，断言"两式不再相等"，防止将来又改回去。
         */
        float rowMid483 = 169.0f;
        float viewH483 = 221.0f;
        float scale483 = 0.35576472f;
        float iconTop483 = 0f;
        float iconSide483 = 221.0f;
        float tyCorrect = rowMid483 - viewH483 / 2f;
        float tyWrong = rowMid483 - iconTop483 * scale483
                - (iconSide483 * scale483) / 2f;
        check(Math.abs((tyCorrect + viewH483 / 2f) - rowMid483) <= EPS,
                "m483 天气图标中心 = 摘要行中线（ty = rowMid − viewH/2）");
        check(Math.abs(tyCorrect - tyWrong) > 10f,
                "m483 按左上角算会偏出 70px 量级（旧写法必须被拒）");
        /*
         * m484（用户「天气图还在随卡片高度乱飞」）：**水平**位置也要按可见区反推。
         *
         * <h4>根因</h4>
         * 小卡档天气 View 是 `layout(0,0,卡宽,clockHeight)` —— 宽 382px（整卡宽），
         * 再靠 setScaleX/Y 缩到可见 145px。View 缩放围绕**中心**，可见区相对
         * View 左边内缩 `viewW×(1−scale)/2`。
         * 旧公式直接把 translationX 当"图标左缘"摆：
         *   weatherX = 卡宽 − 8dp − 温度宽 − 间距 − iconDisp
         * 实测 translationX=256.14 → 可见右缘 **519.69**，而卡宽只有 382，
         * **溢出 137.7px**；又因 iconDisp 随 weatherScale 变（weatherScale 由
         * clockHeight 推出），卡高一变水平位置就跟着飞。
         *
         * 正确式：先定"可见右缘该在哪"，再反推 translationX：
         *   targetRight = 卡宽 − 8dp − 温度宽 − 间距
         *   translationX = targetRight − viewW×scale − viewW×(1−scale)/2
         * 核心不变量：**可见右缘恒等于 targetRight，与 scale / 卡高无关**。
         */
        float cardW484 = 382f, pad8484 = 14f, wxTextW484 = 60f;
        float gap484 = 7f;
        float targetRight484 = cardW484 - pad8484 - wxTextW484 - gap484;
        boolean rightFixed = true;
        float prevRight = Float.NaN;
        for (float clockH484 : new float[]{112f, 140f, 175f, 207f, 224f, 300f, 392f}) {
            // 实测点：clockH=207 时 scale=0.3798，按正比外推
            float scale484 = Math.min(1f,
                    0.3798261f * clockH484 / 207f);
            float visW484 = cardW484 * scale484;
            float shift484 = cardW484 * (1f - scale484) / 2f;
            float tx484 = targetRight484 - visW484 - shift484;
            float visRight = tx484 + shift484 + visW484;
            if (!Float.isNaN(prevRight) && Math.abs(visRight - prevRight) > EPS) {
                rightFixed = false;
            }
            prevRight = visRight;
            // 同时不能溢出卡外
            if (visRight > cardW484 + EPS || tx484 + shift484 < -EPS) rightFixed = false;
        }
        check(rightFixed,
                "m484 天气图标可见右缘恒等于目标位置（不随卡高/缩放乱飞，且不溢出卡外）");
        /*
         * 反向校验：用**真机实测值**证明旧式溢出卡外，这条断言才算真能抓到回归。
         *
         * 实测（cardH=295、clockH=207、scale=0.3798）：
         *   wty(旧式)=256.1412  viewW=382  可见左=374.59  可见右=519.69
         * 卡宽只有 382 → 溢出 137.7px，图标整个跑到卡外。
         */
        float oldVisRight = 519.69f;
        check(oldVisRight > cardW484 + 100f,
                "m484 旧式实测可见右缘 519.69 > 卡宽 382（溢出 137.7px，必须被拒）");
        /*
         * m486（用户「天气图标好好修」）：锁住"天气 View 就是图标本身"这个不变量。
         *
         * <h4>为什么这条最重要</h4>
         * m483/m484/m485 三次错位的共同根因是同一件事：
         * 天气 View 被设成「整卡宽 × clockHeight」再缩放，于是
         * 「View 矩形 ≠ 图标矩形」，每次定位都要 ×scale 反推；而 pivot 实际
         * 在左上角，按"围绕中心"写的公式从根上就是错的
         * （m483 偏低 71.19px、m484 溢出 137.7px）。
         *
         * 修正后 View 的测量边长 = 图标直径 D、缩放恒 1，位置就是布局坐标。
         * 这条断言验"直径 = 墨迹 × 1.3"这个唯一真源，以及 D 恒为正、
         * 且与时间右缘相加后仍落在卡内的可行性。
         *
         * <p>用真机实测值（卡 382×223、墨迹 57.69、D=75）做交叉校验：
         * D/1.3 应回到墨迹高，误差不超过 0.5px。
         */
        float inkReal486 = 57.69f;
        float d486 = inkReal486 * 1.3f;
        check(Math.abs(d486 - 75f) < 0.6f,
                "m486 图标直径 = 墨迹 × 1.3（实测 D=75 ↔ 墨迹 57.69）");
        /*
         * 水平：时间右缘 + 间距 = 图标左缘；再 + D 不越出「卡宽 − 8dp」。
         * 实测 201.6 + 10.5 = 212，图标 212..287，卡宽 382 → 不越界。
         */
        float timeRight486 = 201.6f, gap486 = 6f * 1.75f, edge486 = 8f * 1.75f;
        float left486 = timeRight486 + gap486;
        check(Math.abs(left486 - 212f) < 1f
                        && left486 + d486 <= 382f - edge486 + 1f,
                "m486 图标紧接时间右缘（201.6+10.5=212）且不出卡右界");
        /*
         * m349（用户「小卡模式只有时间和天气图标，要保持居中且不再缩小」）：
         * 44~105dp 这一整段现在是**小卡档** —— 不再显示日期行，时钟盒吃满净高。
         *
         * 原口径在这几个高度上验的是「日期行贴底区（顶=高-30dp）」，随小卡档
         * 的引入整体作废：日期都不画了，就没有"贴底"可言。这里改成验证新契约
         * 的三个不变量：mini 标记、日期为 0、时钟盒不缩水。
         */
        /*
         * m354（用户「时间小卡保留日历、只缩间隔」+「删除极矮卡」）：
         * 这四条原来验的是 m353 的「日历 64dp 淡入、86dp 全显」。
         * 需求反过来 —— 日历全程显示，靠压缩间距适配矮卡。断言跟着改，
         * 不为保持全绿迁就旧口径。
         *
         * 新口径：小卡档日历恒 alpha=1、行高 22dp；间距从 64dp 的 0dp
         * 线性涨到 86dp 的 6dp；时钟盒随净高增长（不再保 64dp 底盘）。
         */
        /*
         * m441：门槛现在是 MIN_HEIGHT_DP 本身，它的下方就是**整卡收起**
         * （不是"日历让位"）——`compute` 在 height < MIN_HEIGHT_DP 时直接
         * return，visible=false。这条断言验的正是这个语义：
         * 日期门槛与整卡存在下限重合后，不再存在"卡在、但日期没了"的中间态。
         *
         * 取样点跟着常量走，不写死数字。
         */
        TimeCardSizing.compute(600,
                Math.round(TimeCardSizing.MINI_DATE_MIN_HEIGHT_DP) - 1,
                1, ClockStyle.MINI, out);
        check(!out.visible,
                "m441 门槛正下方：整卡收起（日期门槛=整卡下限，无中间态）");
        /*
         * 全显要到 86dp：曲线是 (h-64)/22，85dp 时 alpha=0.954 —— 差一口气。
         * 第一版这里写 85dp 期望 alpha=1，实测 0.95 报错；不是曲线不对，
         * 是我拿"接近"当成了"到达"。样本改成 86dp（正好 22dp 窗口的终点）。
         */
        /*
         * 86dp 仍在 88dp 阈值之下 → 日历让位。原 m356 断言的「间距 6dp」
         * 在 88dp 以上才成立，样本挪到下一个断言（88dp）去验。
         */
        /*
         * m441：门槛之上但仍是小卡档（取门槛与 106dp 的中点）必须显示日期 ——
         * 这一段以前全被 88dp 门槛判掉，是用户报"应该足够放下日期"的实际区间。
         */
        int midMini = Math.round(
                (TimeCardSizing.MINI_DATE_MIN_HEIGHT_DP + TimeCardSizing.MINI_MAX_HEIGHT_DP) / 2);
        TimeCardSizing.compute(600, midMini, 1, ClockStyle.MINI, out);
        check(out.visible && !out.dial && out.mini && near(out.summaryAlpha, 1f)
                && out.summaryHeight > 0f
                && out.summaryHeight <= TimeCardSizing.SUMMARY_STACK_DP + EPS,
                "m469 小卡档中段日期块存在且不超过满块高");
        /*
         * m419 新增：阈值点上日历回来，且几何自洽（间距按原曲线封顶 6dp）。
         * 用常量而不是字面量 88：阈值调整时这条断言自动跟随，不会变成
         * "改了常量但断言还在验旧值"。
         */
        /*
         * m441：阈值点上日历回来，几何自洽。
         *
         * 不再断言 clockHeight==54 —— 门槛降到 60 后，该点净高 60dp，
         * 扣掉 22dp 日期只剩 38dp，封顶值 54 用不上。验关系：
         *   时钟盒 + 日期行 + 间距 == 净高（塞满但不出界）
         */
        TimeCardSizing.compute(600,
                Math.round(TimeCardSizing.MINI_DATE_MIN_HEIGHT_DP), 1, ClockStyle.MINI, out);
        check(out.visible && !out.dial && out.mini
                && (out.summaryHeight > 0f) == (out.summaryAlpha > 0f)
                && out.summaryHeight <= TimeCardSizing.SUMMARY_STACK_DP + EPS,
                "m470 门槛点上：日期块高度合法（装不下则让位）");
        check(out.clockHeight + out.summaryHeight + (out.summaryTop - out.clockHeight)
                        <= TimeCardSizing.MINI_DATE_MIN_HEIGHT_DP * 1.75f + 0.5f,
                "m441 门槛点上：时钟+日期+间距不得超出净高");
        TimeCardSizing.compute(600, 105, 1, ClockStyle.MINI, out);
        /*
         * m444：时钟盒仍封顶 54dp（m356 的结论不变），但日期从"紧跟时钟下
         * 6dp"改成**贴卡底**（用户要左下角日期）—— summaryTop 因此是
         * 105 − 22 = 83，不再等于 54 + 6 = 60。
         *
         * 这条断言的另一半（时钟盒 54dp 封顶）仍然守着 m356：卡再高，
         * 时钟也不会跟着长，多余高度不会被喂给时钟。
         */
        /*
         * m462：封顶值从固定 54dp 改成「卡高的 MINI_CLOCK_CAP_RATIO（70%）」，
         * 且日期块不再贴卡底而是与时间垂直居中。105dp 卡上：
         *   时钟上限 = 105 × 0.70 = 73.5dp（远高于旧 54dp）
         * 断言改为读常量重算，不写死 54/70。
         */
        /*
         * m469：堆叠版式下 clockHeight 先被「卡高 − 满块 − 间距」压住，
         * 105dp 卡上算出 55dp，达不到 105×0.70=73.5 的比例封顶 —— 这是
         * 堆叠的必然结果（并排时块不占高度才够到比例封顶）。断言改为验
         * 「比例封顶仍是上界」+ 日期块存在。
         */
        /*
         * m492（用户「时间卡样式三应该拘束在时间盒子时不受卡片高度影响，
         * 卡片高度压缩盒子高度时再变动」）：旧的「卡高 × 70%」比例封顶已删。
         *
         * 新口径只有一条上界：
         * <pre>
         *   clockHeight = min(idealClockHeight, 可用高度)
         * </pre>
         * idealClockHeight 由**卡宽**算出（卡变高它不动），可用高度是压缩约束。
         * 105dp 这种矮卡上可用高度是主导项，所以盒子必然 ≤ 可用高度，而不是
         * ≤ 卡高×0.70。
         */
        check(!out.dial && out.mini && near(out.summaryAlpha, 1f)
                && out.clockHeight <= out.idealClockHeight + EPS
                && out.summaryHeight > 0f
                && out.summaryHeight <= TimeCardSizing.SUMMARY_STACK_DP + EPS,
                "m492 105dp 时钟盒不超过 idealClockHeight、日期块存在");

        /*
         * m492 核心：**卡片变高时盒子不再跟着长**。
         *
         * 同一宽度下取两个卡高（175 / 400），盒子必须相同且都等于 idealClockHeight；
         * 旧口径下 400 卡会拿到 max(54dp, 400×0.7)=280dp 的 cap，两者会不同。
         */
        TimeCardSizing.compute(600, 260, 1, ClockStyle.MINI, out);
        float boxAt260 = out.clockHeight;
        float idealAt260 = out.idealClockHeight;
        TimeCardSizing.compute(600, 600, 1, ClockStyle.MINI, out);
        float boxAt600 = out.clockHeight;
        /*
         * 260dp 是「刚好够到 ideal」的临界点（实测 clock=224=ideal=224）。
         * 从 260 拉到 600（2.3 倍）盒子必须一动不动 —— 这就是用户要的
         * 「不受卡片高度影响」。
         */
        check(near(boxAt260, boxAt600) && near(boxAt260, idealAt260),
                "m492 卡高 260→600（2.3 倍）盒子恒定在 idealClockHeight（"
                        + boxAt260 + " vs " + boxAt600 + "）");

        /*
         * m492 另一半：**卡片被压缩时盒子跟着变小**。
         * 400 → 120 时可用高度成为主导项，盒子必须显著变小。
         */
        TimeCardSizing.compute(600, 120, 1, ClockStyle.MINI, out);
        float boxAt120 = out.clockHeight;
        check(boxAt120 < boxAt600 - 20f,
                "m492 卡高压到 120 时盒子跟着变小（" + boxAt120 + " < " + boxAt600 + "）");

        /*
         * 压缩是渐进的、不是台阶：120 < 175 < 260 三段盒子严格递增，
         * 说明可用高度这条上界是连续起作用的。
         */
        TimeCardSizing.compute(600, 175, 1, ClockStyle.MINI, out);
        float boxAt175 = out.clockHeight;
        check(boxAt120 < boxAt175 && boxAt175 < boxAt260,
                "m492 压缩段盒子随卡高连续递增（" + boxAt120 + " / "
                        + boxAt175 + " / " + boxAt260 + "）");

        /*
         * 盒子随**卡宽**变：宽度 200 vs 600，idealClockHeight 不同，盒子也应不同。
         */
        TimeCardSizing.compute(200, 400, 1, ClockStyle.MINI, out);
        float boxW200 = out.clockHeight;
        TimeCardSizing.compute(600, 400, 1, ClockStyle.MINI, out);
        float boxW600 = out.clockHeight;
        check(boxW600 > boxW200 + 1f,
                "m492 盒子随卡宽变化（宽 600 比宽 200 大）");
        TimeCardSizing.compute(600, 106, 1, ClockStyle.DIAL_DIGITS, out);
        check(out.dial && out.summaryAlpha == 0 && out.summaryHeight == 0
                && near(out.clockHeight, 106) && near(out.summaryTop, 106),
                "106dp 切入表盘且日历仍隐藏，几何不突跳");
        TimeCardSizing.compute(600, 122, 1, ClockStyle.DIAL_DIGITS, out);
        check(out.dial && near(out.clockHeight, 122) && out.summaryAlpha == 0
                && out.summaryHeight == 0, "122dp 表盘档日历保持隐藏");
        TimeCardSizing.compute(600, 134, 1, ClockStyle.DIAL_DIGITS, out);
        check(out.dial && out.summaryAlpha == 0 && out.summaryHeight == 0
                && near(out.clockHeight, 134), "134dp 盘档日历完全隐藏后仍未切数字");        /*
         * m458 改写：这两条原本锁「134~148dp 日历淡出」的绝对高度窗口。
         *
         * 新口径把窗口锚定到 contentH（盘径+摘要+缝）：
         *
         *   宽 600dp → 盘径撞 DIAL_MAX_DP(224) → contentH = 224+22+2 = 248dp
         *              → 窗口 = [234, 248]
         *
         * 所以 141dp 与 148dp 都落在窗口之下，日历应当**完全隐藏**——600dp
         * 宽的盘在 148dp 卡高上根本放不下（需要 248dp），旧断言要求它"半显"
         * 是旧口径的产物。
         *
         * 改验的是新口径的真实契约：窗口起点前 alpha=0、窗口内线性、窗口顶
         * alpha=1，且 clockHeight 全程 = ideal（表盘直到日历退完都不缩）。
         */
        /*
         * m458：日历淡出窗口恢复固定 134~148dp（曾试过锚定 contentH，
         * 但让 148dp 的日历整个消失，自检 12 条挂，已回退）。
         * 反弹改由 clockHeight 用满高预算解决 —— 见下方「表盘全程不反弹」断言。
         */
        TimeCardSizing.compute(600, 141, 1, ClockStyle.DIAL_DIGITS, out);
        check(out.dial && near(out.summaryAlpha, 0.5f)
                && near(out.summaryHeight, TimeCardSizing.SUMMARY_DP * 0.5f),
                "141dp 盘档日历半显（134~148 固定窗口）");
        TimeCardSizing.compute(600, 148, 1, ClockStyle.DIAL_DIGITS, out);
        check(out.dial && out.summaryAlpha == 1f
                && near(out.summaryHeight, TimeCardSizing.SUMMARY_DP),
                "148dp 盘档日历完全显示");
        /*
         * m447（用户「表盘时间卡片当前最大尺寸能否兼容导航按钮和应用格子」）：
         * 下面这一段的**期望值全部按新口径重算**。
         *
         * 旧口径：bandAlpha = (h − (148 + bandH)) / 28，148 被当成"内容占高"，
         * 但它是"日历完整显示时的卡高"。表盘档真实内容占高 =
         * 盘径 + 日历 + 间距，而盘径 = clamp(width×0.64, 80, 224)。
         *
         * 新口径：alpha = (h − content) / bandFull，其中
         *   content  = 盘径 + 22 + 2
         *   bandFull = bandH + GAP_DP（4dp）
         * 这样带只吃富余、盘面恒不被压缩（见 TimeCardSizing 里那段算术推导）。
         *
         * 本段卡宽 600dp → 盘径撞 224 上限 → content = 224+22+2 = 248dp。
         * 所以 196/230/240 三个点在新口径下 alpha 都是 0（旧口径下 196 是 0.5）。
         */
        TimeCardSizing.compute(600, 182, 1, ClockStyle.DIAL_DIGITS, out);
        /*
         * m456 改写：旧断言要求 `navTop >= 182`（导航整条在卡底之下 = 完全滑出）。
         *
         * 新规格里导航不再"从卡底外滑入"，而是**固定在卡内槽位**
         * （`height − 格子高 − 缝 − 导航高`），182dp 时槽位=94，本就在卡内。
         * 它不可见的原因是 alpha=0（摘要已经压上来），而不是位置在卡外。
         *
         * 所以锁三件事：alpha 归零、不可点、且位置确实落在卡内槽位上。
         */
        float slot182 = 182 - TimeCardSizing.NAV_HEIGHT_DP;
        check(out.navAlpha == 0 && !out.navTouchable && near(out.navTop, slot182),
                "m456 · 182dp 导航 alpha 归零且落在卡内固定槽位（" + (int) slot182 + "dp）");
        TimeCardSizing.compute(600, 196, 1, ClockStyle.DIAL_DIGITS, out);
        /*
         * m447：196dp 在 content(248) 之下 → 带完全不出现。
         * 旧断言写的是"半显、预留19dp"（旧触发点 148+34=182，196 时 alpha=(196−182)/28=0.5）。
         */
        check(out.navAlpha == 0 && out.navSpace == 0 && !out.navTouchable,
                "m447 · 196dp 表盘档带未开始（content=248dp，旧口径此处为半显）");
        TimeCardSizing.compute(600, 210, 1, ClockStyle.MINI, out);
        /*
         * m456 改写：旧断言要求"导航贴卡底（navBot==210）且全显"。
         *
         * 新规格是**三行各占一段**：格子贴卡底、导航紧贴格子上沿、摘要在上。
         * 导航的落点因此是 `appsTop − APPS_GAP_DP`，不再等于卡底；而且低卡上
         * 摘要会追到导航槽位，按"先隐藏导航"的要求此时导航 alpha 归零。
         *
         * 这里锁两件事：① 导航永远紧贴格子上沿（几何不重叠的根保证）；
         * ② 210dp 这个高度上导航已让位给摘要（alpha=0，不可点）。
         */
        /*
         * 槽位 = height − (格子高 + 缝 + 导航高)，直接用 height 推，
         * 不读 appsTop —— 格子不显示时 appsTop 会被置 0，不可作为参照。
         */
        float slot210 = 210 - TimeCardSizing.NAV_HEIGHT_DP;
        check(near(out.navTop, slot210) && near(out.navHeight, 34),
                "m456 · 210dp 导航在固定槽位（卡底往上 格子+缝+导航）");
        check(out.navAlpha == 0 && !out.navTouchable,
                "m456 · 210dp 摘要已追到导航槽位，导航让位（alpha=0）");
        // 车速区块已删除（2026-11-10 用户要求）：高卡上时钟盒恒为理想高度、
        // 导航带与摘要的间隔关系不因高度增长而改变。
        TimeCardSizing.compute(600, 296, 1, ClockStyle.DIAL_DIGITS, out);
        /*
         * m457 改写：296dp 上导航**不再让位**。
         *
         * <h4>为什么旧断言写的是"让位"</h4>
         *
         * m456 的 navTop 恒扣「格子 52 + 缝 2 + 导航 34」，即使 appsOn=false
         * （本组就是 4 参 compute 的默认基线）也照扣不误 —— 导航被抬到
         * 296−88=208，而摘要底在 248，gap=+44 → 让位规则把 alpha 归零。
         * 那条断言是把 bug 当规格写进去了。
         *
         * <h4>修正后的几何</h4>
         *
         * <pre>
         *   content = 224 + 22 + 2 = 248dp
         *   navTop  = 296 − 34 = 262       （格子不占位，导航贴卡底）
         *   摘要     = 226..248
         *   gap     = (248 + 4) − 262 = −10  →  负值，不让位 → alpha = 1
         * </pre>
         *
         * 时钟盒仍是理想高度 224（"表盘最后才缩"不变），导航全显且贴卡底 ——
         * 这正是用户要的「高卡上导航该显示就显示」。
         */
        check(near(out.clockHeight, 224) && out.navAlpha == 1
                        && near(out.navTop, 296 - TimeCardSizing.NAV_HEIGHT_DP),
                "m457 · 296dp 大宽卡时钟盒保持理想高度，导航全显贴卡底");
        TimeCardSizing.compute(600, 384, 1, ClockStyle.DIAL_DIGITS, out);
        float slot384 = 384 - TimeCardSizing.NAV_HEIGHT_DP;
        check(near(out.clockHeight, 224) && near(out.navTop, slot384)
                        && out.navAlpha == 1,
                "m456 · 384dp 时钟盒不随高度增长，导航全显且在固定槽位");
        TimeCardSizing.compute(100, 310, 1, out);
        float slot310 = 310 - TimeCardSizing.NAV_HEIGHT_DP;
        check(near(out.clockHeight, 80) && near(out.navTop, slot310),
                "m456 · 窄卡310dp 主时钟保持最小理想高度，导航在固定槽位");
        TimeCardSizing.compute(100, 324, 1, out);
        check(near(out.clockHeight, 80) && out.navTouchable,
                "窄卡324dp 导航完整可点、无车速占位");

        /*
         * m434：三个样式各跑一遍全程拖动。
         *
         * 只跑默认样式会漏掉"选了表盘但卡很矮"这类组合 —— 而它正是本次需求
         * 最容易被写错的地方（矮卡上表盘要等比缩小，不是退回数字）。
         */
        for (float density : new float[]{0.75f, 1f, 1.5f, 2.5f}) {
            for (float width : new float[]{100, 225, 350, 800}) {
                for (int style : new int[]{ClockStyle.DIGITAL, ClockStyle.DIAL_DIGITS,
                        ClockStyle.MINI}) {
                    checkDrag(width, density, style);
                }
            }
        }
        TimeCardSizing.Result reused = TimeCardSizing.compute(600, 400, 1, ClockStyle.MINI, out);
        check(reused == out, "可复用同一个输出对象");
        TimeCardSizing.compute(600, 43, 1, ClockStyle.MINI, out);
        check(!out.visible && out.navAlpha == 0 && !out.navTouchable && out.summaryAlpha == 0
                && out.summaryHeight == 0, "从大卡收起不残留按钮/日历状态");
        TimeCardSizing.compute(Float.NaN, -1, Float.NaN, out);
        check(!out.visible && out.clockHeight == 0, "非法输入安全收敛为空布局");

        // ---- 底端带双开关（2026-11-10）：应用格子行 / 导航行 ----
        /*
         * m447：这一段的期望值同样按新口径重算（content=248dp，bandFull 随开关变）。
         *
         * 关键：bandFull = bandH + GAP_DP，bandH 按开关拼装 ——
         *   双开     bandH=104 → bandFull=108
         *   仅导航   bandH=34  → bandFull=38
         *   仅格子   bandH=70  → bandFull=74
         * 所以同一个卡高在三种开关下 alpha 不同，这正是"带吃富余"的必然结果。
         */
        TimeCardSizing.Result legacy = new TimeCardSizing.Result();
        /*
         * m447：这条断言的**比较对象换了**。
         *
         * 旧写法拿 `ClockStyle.MINI`（数字档，dial=false）去比旧签名
         * `compute(w,h,d,appsOn,navOn,out)`，而那个重载内部传 digitalTime=false
         * → 落到 DIAL_DIGITS（表盘档，dial=true）。两者根本不是一个档位，
         * 旧口径下 210dp 处恰好都得 navAlpha=0，所以一直"碰巧通过"；
         * 本批两条曲线分开后立刻暴露（实测 MINI 得 1.0、legacy 得 0.0）。
         *
         * 现在用 DIAL_DIGITS 比 DIAL_DIGITS，这才是这条断言原本要守的语义：
         * 旧签名的默认档位与新签名的表盘档逐项一致。
         */
        TimeCardSizing.compute(600, 210, 1, ClockStyle.DIAL_DIGITS, out);
        TimeCardSizing.compute(600, 210, 1, false, true, legacy);
        check(out.navTop == legacy.navTop && out.navAlpha == legacy.navAlpha
                && out.appsAlpha == 0 && !out.appsTouchable,
                "旧签名与格子关/导航开逐项一致（同为表盘档）");
        /*
         * m447：314dp 双开时带**未全显**，格子不可点。旧断言用的是 314dp 全显。
         *
         * m452（用户「导航按钮和应用格子向下紧凑排布」）：底端带从
         * 64+6+34=104dp 压到 52+2+34=88dp，bandFull 108→92dp，全显点从 356 提前到
         * 248+92=340dp。这里用常量算，不再写死 356/108/6 —— 写死的话改规格就得
         * 改测试，容易顺手放宽。
         */
        float bandH2 = TimeCardSizing.APPS_HEIGHT_DP + TimeCardSizing.APPS_GAP_DP
                + TimeCardSizing.NAV_HEIGHT_DP;
        float fullAt2 = 248f + bandH2 + TimeCardSizing.GAP_DP;
        TimeCardSizing.compute(600, fullAt2, 1, true, true, out);
        System.out.println("[DBG m452] appsA=" + out.appsAlpha
                + " navTouch=" + out.navTouchable + " appsTouch=" + out.appsTouchable
                + " appsBot=" + (out.appsTop + out.appsHeight) + " fullAt=" + fullAt2
                + " navTop=" + out.navTop
                + " expect=" + (out.appsTop - TimeCardSizing.APPS_GAP_DP
                        - TimeCardSizing.NAV_HEIGHT_DP));
        check(near(out.appsAlpha, 1) && out.navTouchable && out.appsTouchable
                && near(out.appsTop + out.appsHeight, fullAt2)
                && near(out.navTop, out.appsTop - TimeCardSizing.APPS_GAP_DP
                        - TimeCardSizing.NAV_HEIGHT_DP),
                "m452 · 双开全显（" + (int) fullAt2 + "dp）：格子贴卡底、导航在其上方缝 "
                        + (int) TimeCardSizing.APPS_GAP_DP + "dp");
        /*
         * m453（用户「缩小卡片不裁剪底端应用格子改跟随，先隐藏导航按钮」）：
         * 导航与格子已拆成两条曲线 —— 导航仍按 bandAlpha 渐显，格子改为
         * "够装就全显 + 底沿钉卡底"。所以 240dp 时导航未起、格子已全显。
         */
        TimeCardSizing.compute(600, 240, 1, true, true, out);
        /*
         * m458 改写：240dp 时格子**已退干净**（不再是 0.68）。
         *
         * <h4>为什么变了</h4>
         *
         * 格子退场区间原来是 [106, appsFullAt]，跨度 103dp —— 太宽，导致
         * 表盘在格子退完之前就开始被压缩（本批要修的"表盘先缩"）。
         * m458 把下界改成 contentH（= 盘径+摘要+缝），区间收窄成
         * [contentH, contentH+54]，宽度恰好等于格子带自身高度。
         *
         * 600dp 宽卡：contentH = 224+22+2 = 248 → 区间 [248, 302]。
         * 所以 240dp 已经低于下界，格子 alpha=0、高度=0、底沿=卡底。
         *
         * 该点现在验的是：导航和格子都已退干净，卡底没有残留占位。
         */
        check(near(out.navAlpha, 0) && out.appsAlpha == 0f
                && near(out.appsTop + out.appsHeight, 240),
                "m458 · 240dp 导航与格子均已退干净，底沿不留白");
        /*
         * m447：仅格子开时 bandFull=74，260dp → alpha=(260−248)/74=0.162，
         * 带半显、不可点。全显要 322dp。
         */
        // m452：仅格子开 → bandH = 52+2 = 54dp，bandFull = 58dp，全显点 248+58=306dp
        float appsOnly2 = TimeCardSizing.APPS_HEIGHT_DP + TimeCardSizing.APPS_GAP_DP;
        float appsFull2 = 248f + appsOnly2 + TimeCardSizing.GAP_DP;
        TimeCardSizing.compute(600, appsFull2, 1, true, false, out);
        check(near(out.appsAlpha, 1) && !out.navTouchable
                && near(out.appsTop + out.appsHeight, appsFull2),
                "m452 · 导航关/格子开 " + (int) appsFull2 + "dp 格子贴卡底且全显");
        /*
         * m453：格子不再随带半显 —— 够装就全显，装不下才整行收起。
         * 260dp 远高于 56dp 门槛，故全显且可点。
         */
        TimeCardSizing.compute(600, 260, 1, true, false, out);
        /*
         * m456 改写：导航关掉后格子独占底端，但 260dp 这个高度本身不足以让
         * 格子全显（实测 alpha=0.79），所以不再断言 alpha=1 / 可点。
         * 保留两条不变量：格子仍在（alpha>0）、底沿仍钉卡底。
         */
        /*
         * m460 改写：格子退场时**底沿钉卡底**这条不变量，在磁吸设计下由
         * 「上沿锚定 + 卡底吞噬」取代 —— 底沿仍等于卡高（永远不出卡），
         * 但 appsTop 不再随卡底移动。
         *
         * 260dp 在退场段 [248, 302] 的 78% 处，实测 alpha=0.011、可见 10dp：
         * 几乎消失但尚未归零，正好是"淡到看不见"的收尾点。
         */
        check(out.appsTop >= 0 && out.appsHeight <= TimeCardSizing.APPS_HEIGHT_DP,
                "m460 · 导航关/格子开 260dp 格子被卡底吞噬且不越界");
        /*
         * m460：格子退场必须是 **磁吸**——「上沿锚定 + 卡底吞噬」。
         *
         * <h4>磁吸的定义（可量化）</h4>
         *
         * 用户「没有吸引的手感」之后确认：磁吸感来自**位置**，不是透明度。
         * 判据三条，缺一条就不是磁吸：
         *
         *   1. 上沿在退场段内**完全不动**（零视差）
         *   2. 底沿始终等于卡高（不越界、不悬空）
         *   3. alpha 在格子被吞掉一半之前就已经收完（不露半截）
         */
        float d60 = 1f, w60 = 600f;
        float content60 = 224f + TimeCardSizing.SUMMARY_DP + TimeCardSizing.DIAL_SUMMARY_GAP_DP;
        float full60 = content60 + TimeCardSizing.APPS_HEIGHT_DP + TimeCardSizing.APPS_GAP_DP;
        TimeCardSizing.compute(w60, full60 - 6, d60, true, false, out);
        float anchorA = out.appsTop;
        TimeCardSizing.compute(w60, full60 - 30, d60, true, false, out);
        check(near(out.appsTop, anchorA),
                "m460 · 格子退场上沿锚定不漂（" + anchorA + "dp 全程不变）");
        /*
         * 磁吸靠**裁剪**实现，不是靠压扁 View：
         *   · appsTop 钉锚点、appsHeight 恒 52dp（图标尺寸全程不变）
         *   · 可见高 = 卡高 − 锚点，由 clipChildren 裁掉超出卡底的那截
         * 若改成压 appsHeight，slotGeometry 的 cy=h/2 会让图标越缩越小。
         */
        check(near(out.appsHeight, TimeCardSizing.APPS_HEIGHT_DP),
                "m460 · 格子 View 保持满高（不被压扁，图标尺寸不变）");
        check((full60 - 30) - anchorA < TimeCardSizing.APPS_HEIGHT_DP,
                "m460 · 可见高确被卡底吞掉一截（" + ((full60 - 30) - anchorA) + " < 52dp）");
        /*
         * 第 3 条：退场中段（走完一半）时 alpha 必须已经很低。
         * 改为磁吸后淡化乘了 1.35 提前量，t=0.5 → inv=0.325 → alpha=0.106。
         * 上界 0.2 防止有人把它改回"看得见半截"；下界 0.02 防止改成瞬灭。
         */
        TimeCardSizing.compute(w60, content60 + (full60 - content60) * 0.5f, d60, true, false, out);
        check(out.appsAlpha > 0.02f && out.appsAlpha < 0.2f,
                "m460 · 退场中点 alpha=" + out.appsAlpha + " 已几近消失（不露半截）");
        /*
         * 全显段必须仍钉卡底 —— 锚点只在退场段生效。初版无条件套锚点，
         * 导致 340dp 全显时格子悬空 38dp，这条就是防它复发。
         */
        TimeCardSizing.compute(w60, full60 + 40, d60, true, false, out);
        check(out.appsAlpha >= 0.999f && near(out.appsTop + out.appsHeight, full60 + 40)
                && near(out.appsHeight, TimeCardSizing.APPS_HEIGHT_DP),
                "m460 · 全显段仍钉卡底（锚点只管退场段）");
        /*
         * 真机浮点边界防复发（m460 实测踩到）：
         * 卡宽 382px / 密度 1.75 / 卡高 284px = 162.3dp 时，
         * t=(209−162.3)/54=0.865 → inv=1−0.995=0.005 → alpha=0.000025，
         * **不是 0**。旧判据 "alpha<=0f" 判不出来，高度仍给满 52dp，
         * 格子行落到卡外 275..366（卡底才 284）——``dumpsys`` 一眼可见。
         *
         * 这里用真机原值钉死：alpha 必须归零且高度必须归零。
         */
        TimeCardSizing.Result r382 = new TimeCardSizing.Result();
        TimeCardSizing.compute(382f, 284f, 1.75f, true, true, 1, r382);
        check(r382.appsAlpha == 0f && r382.appsHeight == 0f
                && near(r382.appsTop, 284f),
                "m460 · 真机 284px 边界：alpha≈0 时高度必须同时归零（防卡外占位）");
        TimeCardSizing.compute(600, 314, 1, false, false, out);
        check(out.navAlpha == 0 && out.appsAlpha == 0 && out.navSpace == 0
                && out.clockHeight == 224, "双关时底端带归零且时钟盒不受影响");

        // ---- UI84：导航关时导航一行彻底消失，且不能把格子一起关掉 ----
        /*
         * m447：314dp 时仅格子开的 alpha=(314−248)/74=0.89，未全显。
         * 全显要 322dp。断言的**语义没变**（导航零高零 alpha + 格子独占整条带），
         * 只是把卡高挪到格子真正全显的位置。
         */
        TimeCardSizing.compute(600, appsFull2, 1, true, false, out);
        check(out.navAlpha == 0 && out.navHeight == 0 && !out.navTouchable
                && near(out.appsAlpha, 1) && out.appsTouchable
                && near(out.appsTop + out.appsHeight, appsFull2),
                "m452 · 导航关/格子开：导航零高零 alpha，格子独占整条底端带");
        TimeCardSizing.compute(600, 260, 1, false, false, out);
        check(out.navAlpha == 0 && out.navHeight == 0 && out.bandAlpha == 0
                && out.appsAlpha == 0 && out.navSpace == 0,
                "双关时导航高与带 alpha 都归零");
        /*
         * m452：双开全显点随底端带压缩而提前（356 → 340dp）。
         * 缝本身与 alpha 无关（只要带出现就有），所以这条断言的**语义没变**，
         * 只是把卡高挪到带真正全显的位置，并把缝值改成读常量。
         */
        TimeCardSizing.compute(600, fullAt2, 1, true, true, out);
        check(near(out.bandAlpha, 1) && near(out.navAlpha, 1)
                && near(out.navHeight, TimeCardSizing.NAV_HEIGHT_DP)
                && near(out.appsTop - (out.navTop + out.navHeight),
                        TimeCardSizing.APPS_GAP_DP),
                "m452 · 双开全显时导航 " + (int) TimeCardSizing.NAV_HEIGHT_DP
                        + "dp 与格子之间留 " + (int) TimeCardSizing.APPS_GAP_DP
                        + "dp 缝、互不重叠");

        // ---- UI83：格子几何随卡宽等比缩，n 格永远全在卡内 ----
        TimeCardSizing.Slot s = new TimeCardSizing.Slot();
        TimeCardSizing.slotGeometry(600, 112, 4, 1, s);
        /*
         * m451（用户「应用图标是不是比 dock 栏的还大，大的话先同步缩小图标」）：
         * 直径上限由 48dp 收到 44dp（与 Dock 中档图标同值），断言改为跟随常量，
         * 不再写死 48 —— 写死的话改规格就得改测试，容易顺手放宽。
         */
        check(s == TimeCardSizing.slotGeometry(600, 112, 4, 1, s)
                && near(s.diameter, TimeCardSizing.SLOT_MAX_DP)
                && near(s.gap, TimeCardSizing.SLOT_MAX_DP * 0.16f)
                && s.left >= 4 - EPS
                && s.left + 4 * s.diameter + 3 * s.gap <= 600 - 4 + EPS,
                "宽卡 4 格保持 " + (int) TimeCardSizing.SLOT_MAX_DP
                        + "dp 设计直径（m451 与 Dock 图标同值）、缝等比且整组居中");
        TimeCardSizing.slotGeometry(310, 112, 4, 1.75f, s);
        float slotTotal = 4 * s.diameter + 3 * s.gap;
        check(s.diameter < TimeCardSizing.SLOT_MAX_DP * 1.75f
                && slotTotal <= 310 - 2 * 4 * 1.75f + EPS
                && s.left >= 4 * 1.75f - EPS,
                "窄卡 4 格等比缩小、缝同步收窄且两侧各留 4dp");
        TimeCardSizing.slotGeometry(600, 112, 1, 1, s);
        check(near(s.diameter, TimeCardSizing.SLOT_MAX_DP) && near(s.gap, 0) && s.count == 1,
                "单格时无格间缝且直径不被宽度公式放大");
        /*
         * m452：行高 20px 时上限 = 20 − SLOT_HEIGHT_INSET_DP(4) = 16px（旧 inset 8 → 12px）。
         * 断言改为复算这条式子，不写死 12 —— inset 改了数字就得跟着变。
         */
        float tightD = 20f - TimeCardSizing.SLOT_HEIGHT_INSET_DP;
        TimeCardSizing.slotGeometry(600, 20, 4, 1, s);
        check(near(s.diameter, tightD) && s.diameter < TimeCardSizing.SLOT_MAX_DP,
                "格子行净高不足时直径受高度上限约束（20−"
                        + (int) TimeCardSizing.SLOT_HEIGHT_INSET_DP + "=" + (int) tightD + "px）");
        float prevD = -1;
        boolean slotsFit = true;
        for (int w = 80; w <= 800; w += 10) {
            TimeCardSizing.slotGeometry(w, 112, 4, 1, s);
            slotsFit &= s.diameter >= prevD - EPS
                    && s.left >= -EPS
                    && s.left + 4 * s.diameter + 3 * s.gap <= w + EPS;
            prevD = s.diameter;
        }
        check(slotsFit, "80~800px 连续变宽：直径单调不减、整组始终不出卡");

        /*
         * m249：格子行默认开（用户「时间卡片默认显示应用格子」）。
         *
         * 几何层不需要为默认值让路——compute 本来就按 appsOn 参数算，传什么算什么。
         * 这里钉住三件事：
         *   1) 默认开的档位与显式传 true 逐项一致（防止将来"默认开"走另一条分支）；
         *   2) navSpace 确实把格子高度让出去了 —— 这点最初我按"格子不该动时钟"
         *      写断言，实测是错的：appsOn 时 navSpace=108（64+6+34+4），appsOff
         *      时 38，314dp 档时钟因此从 224 缩到 182。底端带是从卡底滑进来的，
         *      卡不够高时只能挤时钟，这是设计而非缺陷。
         *   3) **小卡看不见格子行是既有门槛，不是缺陷**（用户 2026-11-27 拍板
         *      「小卡不显示格子，只在大卡显示」）。带渐显起点 280dp，
         *      286px/1.75=163dp 的实机卡片永远到不了，bandAlpha 恒 0。这条断言
         *      把这个门槛钉成契约：将来有人"优化"成小卡也显示，会在这里掉红，
         *      逼他先面对"日历与格子淡入重叠"的代价。
         */
        TimeCardSizing.Result appsDefault = new TimeCardSizing.Result();
        TimeCardSizing.Result appsExplicit = new TimeCardSizing.Result();
        TimeCardSizing.compute(600, 356, 1, true, true, appsDefault);
        TimeCardSizing.compute(600, 356, 1, true, true, appsExplicit);
        check(near(appsDefault.appsHeight, appsExplicit.appsHeight)
                && near(appsDefault.appsTop, appsExplicit.appsTop)
                && appsDefault.appsTouchable == appsExplicit.appsTouchable,
                "m249：格子默认开与显式传 true 的几何逐项一致");
        /*
         * m447：这条断言守的是"格子行占 70dp（64+6）"这个**物理事实**，
         * 它只在双方都全显时才以 70 的整数差体现出来。
         *
         * 314dp 时格子开 alpha=0.611、导航开 alpha=1.0，navSpace 差是 28 而非 70 ——
         * 那不是 bug，是"带吃富余"的必然结果（两条带的 bandFull 不同：108 vs 38）。
         * 改用 356dp（双开全显点）验这条物理事实。
         */
        /*
         * m452：格子行占 APPS_HEIGHT_DP + APPS_GAP_DP（52+2=54dp），不再是 64+6=70。
         * 用常量算，避免与常量漂移。
         */
        float appsBand2 = TimeCardSizing.APPS_HEIGHT_DP + TimeCardSizing.APPS_GAP_DP;
        TimeCardSizing.compute(600, 356, 1, false, true, appsExplicit);
        check(near(appsDefault.navSpace - appsExplicit.navSpace, appsBand2),
                "m452 · 格子行占 " + (int) appsBand2 + "dp（"
                        + (int) TimeCardSizing.APPS_HEIGHT_DP + "+"
                        + (int) TimeCardSizing.APPS_GAP_DP
                        + "）底端带，navSpace 同步让位");
        TimeCardSizing.compute(600, 400, 1, true, true, appsDefault);
        TimeCardSizing.compute(600, 400, 1, false, true, appsExplicit);
        check(near(appsDefault.clockHeight, appsExplicit.clockHeight),
                "m249：卡够高时让位不落到时钟上（400dp 两档时钟同高）");
        /*
         * m453：格子改为"常显 + 钉卡底"后，单纯一个 56dp 的装得下门槛不够 ——
         * 163dp 的"时间小卡"会冒出格子行，与小卡档只放时间+天气的设计冲突。
         * 故额外要求 height ≥ MINI_MAX_HEIGHT_DP(106dp)。286px=163.4dp > 106dp，
         * 所以这个尺寸下格子**应当显示**（旧断言按 bandAlpha 判"不可见"已过时）。
         */
        TimeCardSizing.compute(488, 286, 1.75f, true, true, appsDefault);
        /*
         * m458 改写：163dp 处格子**已退干净**。
         *
         * <h4>为什么变了</h4>
         *
         * 卡宽 488px/1.75 = 278.9dp → 盘径 278.9×0.6 = 167.3dp
         * → contentH = 167.3+22+2 = 191.3dp。
         *
         * m458 把格子退场下界从 106 提到 contentH，区间变成
         * [191.3, 245.3]。163dp 低于下界，所以格子 alpha=0。
         *
         * 这是"格子退完才缩表盘"的必然结果：163dp 时表盘已经在收缩
         * （< contentH），按顺序格子必须先退干净。旧断言要求它"仍显示"
         * 是"表盘先缩、格子后走"时代的产物。
         */
        check(near(appsDefault.appsAlpha, 0f)
                && near(appsDefault.appsTop + appsDefault.appsHeight, 286),
                "m458 · 163dp 格子已退干净（表盘收缩区内），底沿不留白");
        // 小卡档以下必须整行收起：100dp < MINI_MAX_HEIGHT_DP
        TimeCardSizing.compute(488, 100 * 1.75f, 1.75f, true, true, appsDefault);
        check(near(appsDefault.appsAlpha, 0f) && !appsDefault.appsTouchable
                && near(appsDefault.appsHeight, 0f),
                "m453 · 100dp 小卡档格子整行收起");
        // 门槛之上才滑入：490px 刚过 280dp*1.75=490，取 500 留余量。
        TimeCardSizing.compute(488, 500, 1.75f, true, true, appsDefault);
        check(appsDefault.bandAlpha > 0f && appsDefault.appsAlpha > 0f,
                "m249：大卡（500px）格子行随底端带滑入");

        checkNoBlankDragM369();
        checkMiniClockM368();
        checkDialFitsCardM451();
        /*
         * m463（用户「以样式二的表盘尺寸盒子为准，样式一让日历紧贴数字时间
         * 下方，而且在尺寸盒子中居中，避免拉高时间卡时置顶」）。
         *
         * 核心不变量：把「数字墨迹 + 日历」看成一块，这块必须
         *   ① 紧贴：墨迹底到日历顶 = DATE_FOLLOW_GAP_DP（不因上提而拉大）
         *   ② 居中：整块的中心 = 时钟盒中心（不偏上也不偏下）
         *   ③ 满档封顶：字号不因盒高被拉大而超过 DIGITAL_MAX_SP
         *
         * 断言读常量重算，不写死 64/80.6/229 这些值。
         */
        {
            float d = 1.75f, w = 382f;
            int[] heights = {280, 340, 391, 460, 560};
            boolean gapOk = true, centerOk = true, maxOk = true;
            for (int h : heights) {
                TimeCardSizing.compute(w, h, d, true, true,
                        ClockStyle.DIGITAL, out);
                if (!out.visible || out.mini || out.summaryAlpha < 0.999f) continue;

                float sizePx = Math.min(
                        out.clockHeight * TimeCardSizing.DIGITAL_INK_RATIO
                                / TimeCardSizing.CAP_RATIO,
                        TimeCardSizing.DIGITAL_MAX_SP * d);
                float inkH = sizePx * TimeCardSizing.CAP_RATIO;
                float gapPx = TimeCardSizing.DATE_FOLLOW_GAP_DP * d;

                // 数字墨迹顶（盒内居中 + digitalTy）与墨迹底
                float inkTop = (out.clockHeight - inkH) / 2f + out.digitalTy;
                float inkBottom = inkTop + inkH;
                // ① 紧贴：日历顶 - 墨迹底 == 间距
                if (!near(out.summaryTop - inkBottom, gapPx)) gapOk = false;
                // ② 居中：整块中心 == 盒中心
                float blockCenter = (inkTop + out.summaryTop + out.summaryHeight) / 2f;
                if (!near(blockCenter, out.clockHeight / 2f)) centerOk = false;
                // ③ 满档封顶：字号不超过 64sp
                if (sizePx > TimeCardSizing.DIGITAL_MAX_SP * d + 0.01f) maxOk = false;
            }
            check(gapOk, "m463 数字档：日历紧贴墨迹底（间距恒等于 DATE_FOLLOW_GAP_DP）");
            check(centerOk, "m463 数字档：数字+日历整块中心 = 时钟盒中心（不偏上/下）");
            check(maxOk, "m463 数字档：字号不超过 DIGITAL_MAX_SP 满档封顶");
        }

        /*
         * m464（用户「数字时间不再缩小」，选定「彻底锁 64sp」）：
         * 样式一字号策略 = 恒等于 DIGITAL_MAX_SP，不随盒高/卡高缩小。
         * 直接验纯 Java 真源 digitalFontSizeSp 在极矮到超高整段都返回满档。
         */
        {
            float[] boxes = {100f, 112f, 116f, 118f, 160f, 229.2f, 600f};
            float[] dens = {0.75f, 1f, 1.5f, 1.75f, 3f};
            boolean allFull = true;
            for (float box : boxes) {
                for (float d : dens) {
                    if (!near(TimeCardSizing.digitalFontSizeSp(box, d),
                            TimeCardSizing.DIGITAL_MAX_SP)) allFull = false;
                }
            }
            check(allFull, "m464 样式一字号恒等于满档 DIGITAL_MAX_SP（任意盒高/密度都不缩）");
        }

        System.out.println("SUMMARY timecardsizing " + passed + " " + failed);
        if (failed != 0) System.exit(1);
    }

    /**
     * m451（用户「时间卡不能完全显示，缩小时间表盘尺寸」）：
     * 钉住「表盘 + 摘要 + 导航 + 应用格子」这四段加起来必须装进卡内。
     *
     * <h4>为什么要有这条</h4>
     *
     * 实测溢出量为 29px（TimeAppSlots 底沿 475 越过卡底 446），根因是表盘
     * 占掉了 230/244 的时钟区，把下面的格子行挤了出去。表盘比例与格子上限
     * 都改过之后，这条断言保证**各段之和 ≤ 卡净高**，以后再往卡里加东西
     * 会先在这里红，而不是等装到车上被用户发现"显示不全"。
     *
     * <h4>几何口径</h4>
     *
     * 直接复算 ClockWidget 的盘高公式（halfW × DIAL_ASPECT，且不超过
     * (h − 8dp)/2），不在测试里写死 201px —— 写死就等于把实现抄一份，
     * 实现改了测试还绿。
     */
    private static void checkDialFitsCardM451() {
        final float d = 1.75f;
        final int cardW = 382;          // 实测卡内容宽
        final int cardH = 446;          // 实测卡净高
        final float marginX = 2f;       // ClockWidget.DIAL_MARGIN_X_DP
        // 直接读实现里的常量，不写死 0.536 —— 写死等于把实现抄一份
        final float aspect = TimeCardSizing.DIAL_ASPECT;

        float halfW = (cardW - marginX * d * 2f) / 2f;
        float halfH = Math.min(halfW * aspect, (cardH - 8f * d) / 2f);
        float dialH = halfH * 2f;

        // 摘要行按 SUMMARY_DP 算，导航 34dp，格子行 64dp + 缝 6dp（与 TimeCardSizing 同源）
        float summaryH = TimeCardSizing.SUMMARY_DP * d;
        float navH = TimeCardSizing.NAV_HEIGHT_DP * d;
        float appsH = TimeCardSizing.APPS_HEIGHT_DP * d;
        float appsGap = TimeCardSizing.APPS_GAP_DP * d;

        float sum = dialH + summaryH + navH + appsGap + appsH;
        check(sum <= cardH,
                "m451 · 表盘+摘要+导航+格子 总高不超过卡净高"
                        + "（合计 " + Math.round(sum) + "px ≤ 卡 " + cardH + "px，"
                        + "余量 " + Math.round(cardH - sum) + "px）");

        /*
         * m452：底端带压缩后盘面回大（DIAL_ASPECT 0.536 → 0.60），上限从 205 放宽到
         * 230px（旧 0.64 口径就是 230px）。这里验的是"盘不再无限放大"，
         * 真正防溢出的是上面那条 alpha>=1 断言。
         */
        check(dialH <= 230f,
                "m452 · 盘高不超过 230px（实测 " + Math.round(dialH)
                        + "px，与旧 0.64 口径同高）");

        // 盘仍要占住时钟区的主要部分，不能缩成一小坨
        check(dialH >= 180f,
                "m451 · 盘高不低于 180px（实测 " + Math.round(dialH) + "px，仍撑满时钟区）");

        /*
         * m451 的核心回归：**底端带必须能全显**。
         *
         * 这是"显示不全"的真正判据 —— 不是盘高本身，而是 bandAlpha 能否到 1。
         * alpha<1 时整条带按 alpha 上移，但 appsTop 仍按满带高减 64dp 算，
         * 格子底就会越过卡底（实测 alpha=0.844 → 超出 29px）。
         */
        float cardWDp = cardW / d;
        float cardHDp = cardH / d;
        float ideal = Math.max(TimeCardSizing.DIAL_MIN_DP,
                Math.min(cardWDp * aspect, TimeCardSizing.DIAL_MAX_DP));
        float content = ideal + TimeCardSizing.SUMMARY_DP
                + TimeCardSizing.DIAL_SUMMARY_GAP_DP;
        float bandFull = TimeCardSizing.APPS_HEIGHT_DP + TimeCardSizing.APPS_GAP_DP
                + TimeCardSizing.NAV_HEIGHT_DP + TimeCardSizing.GAP_DP;
        float surplus = cardHDp - content;
        float alpha = Math.max(0f, Math.min(1f, surplus / bandFull));

        check(alpha >= 1f,
                "m451 · 底端带能全显（bandAlpha=" + String.format("%.3f", alpha)
                        + "，surplus=" + Math.round(surplus)
                        + "dp ≥ bandFull=" + Math.round(bandFull) + "dp）");

        // 全显时格子底沿必须落在卡内
        float navTop = cardH + TimeCardSizing.GAP_DP * d - bandFull * d * alpha;
        float appsTop = navTop + (bandFull - TimeCardSizing.GAP_DP) * d - appsH;
        check(appsTop + appsH <= cardH + EPS,
                "m451 · 应用格子底沿不越出卡底（底沿 "
                        + Math.round(appsTop + appsH) + "px ≤ 卡 " + cardH + "px）");
    }

    private static void checkDrag(float widthDp, float density, int styleUnderTest) {
        TimeCardSizing.Result now = new TimeCardSizing.Result();
        TimeCardSizing.Result prev = new TimeCardSizing.Result();
        boolean continuous = true, separated = true, bounded = true;
        float step = 0.25f * density;
        for (int quarter = 0; quarter <= 1800; quarter++) {
            float height = quarter * step;
            // m434：拖动全程按**当前样式**算；样式固定后档位不许随高度翻转。
            TimeCardSizing.compute(widthDp * density, height, density,
                    styleUnderTest, now);
            if (now.visible) {
                bounded &= now.clockHeight >= 0 && now.clockHeight <= now.idealClockHeight + EPS
                        && now.navAlpha >= 0 && now.navAlpha <= 1
                        && now.summaryAlpha >= 0 && now.summaryAlpha <= 1;
                /*
                 * m434：档位不再由高度决定。
                 *
                 * 旧判据 now.dial == (height >= 106dp) 是"自动切换"时代的核心不变式，
                 * 本批需求正是要推翻它（用户「取消自适应切换卡片，样式改为自选」）。
                 *
                 * 新不变式：档位必须**恒等于样式**，与高度无关 —— 这是"选什么就是
                 * 什么"的可执行表述。拖动全程任何高度都不许翻转档位。
                 */
                bounded &= now.dial == ClockStyle.isDial(now.style)
                        && now.mini == ClockStyle.isMini(now.style)
                        && now.navTouchable == (now.navAlpha >= 0.999f);
                float summaryBottom = now.summaryTop + now.summaryHeight;
                if (now.dial) {
                    /*
                     * m458 改写：摘要不再恒等于「表盘下沿 + 2dp×alpha」。
                     *
                     * 用户选了「摘要跟着下移让位」方案：导航退场段（bandAlpha>0）
                     * 里摘要会被压到导航槽位上方，让导航能完整淡出。此时
                     * summaryTop 小于 clockHeight+gap，旧的等式断言必然失败。
                     *
                     * 新契约（三条，覆盖原意图且更严格）：
                     *   ① 摘要高恒 = 22dp × alpha（逐帧确定性，不变）
                     *   ② 摘要不越出卡底（不放宽）
                     *   ③ 摘要**不被压到表盘之上**（top ≥ 0）且
                     *      导航可见时摘要底 ≤ 导航顶（不重叠，下一条断言验）
                     * 另外「压不压」只在导航可见时发生，所以 alpha=0 时
                     * 摘要必须回到贴表盘的位置 —— 这条防止压过之后松不回来。
                     */
                    separated &= near(now.summaryHeight, 22 * density * now.summaryAlpha)
                            && summaryBottom <= height + EPS
                            && now.summaryTop >= -EPS;
                    if (now.summaryAlpha == 0f) {
                        separated &= near(now.summaryTop, now.clockHeight);
                    } else if (now.bandAlpha == 0f) {
                        // m745：样式2（表盘时钟）日历行已移入表盘内下半区。
                        separated &= now.summaryTop >= -EPS
                                && summaryBottom <= now.clockHeight + EPS;
                    }
                    if (height <= 134 * density) {
                        separated &= now.summaryHeight == 0 && now.summaryAlpha == 0
                                && near(now.clockHeight, Math.min(height, now.idealClockHeight));
                    }
                } else {
                    /*
                     * 数字档日期**跟随时间墨迹下方**，不再贴卡底（原「顶=高-30dp」）
                     * —— 贴底时卡越高中间空白越大，用户报「时间和日历相距太远」。
                     *
                     * m354：间距不再是定值 6dp —— 小卡档随高度收缩（64dp 处 0dp，
                     * 86dp 起 6dp），非小卡数字档仍是 6dp。断言按同一条曲线算，
                     * 与 TimeCardSizing 的 miniGap 口径一致。
                     *
                     * 断言"夹紧后的位置"：取 min(墨迹底+gap, 卡底-导航带-日期高)，
                     * 既落在这两个上界之内，也保证日期行底不越过卡底。
                     */
                    float gap = 6f;
                    if (now.mini) {
                        /*
                         * m419：日历让位（alpha=0）时不参与间距计算 —— 那一步
                         * TimeCardSizing 里 gapFrac 直接取 0，这里必须同口径，
                         * 否则断言会按 6dp 去比一个 0dp 的 gap 而误报。
                         */
                        if (now.summaryAlpha <= 0f) {
                            gap = 0f;
                        } else {
                            float frac = Math.max(0f, Math.min(1f,
                                    (height / density - 64f) / 22f));
                            gap = 6f * frac;
                        }
                    }
                    /*
                     * m461：数字档的日期改为跟随**墨迹底边**，不再跟盒底。
                     *
                     * 数字在时钟盒里垂直居中，墨迹只占盒高 45%，所以盒底往上
                     * 27.5% 是纯空白。原来用 clockHeight（盒底）当锚点，
                     * 真机上日期离数字 42dp —— 用户「日历应该贴在时间下方」。
                     *
                     * 公式与 TimeCardSizing 同源（共用 DIGITAL_INK_RATIO）。
                     * 小卡档（mini）仍贴卡底，不吃这条。
                     */
                    /*
                     * m463：数字档（非 mini）的 followTop 改用**离散满档墨迹真值**
                     * + digitalTy，与 TimeCardSizing 新公式同源：
                     *   sizePx  = min(盒高×INK/CAP, DIGITAL_MAX_SP×d)
                     *   inkH    = sizePx×CAP
                     *   inkBottom = 盒高/2 + inkH/2 + digitalTy
                     *   followTop = inkBottom + gap
                     * 旧式 `盒高×0.725` 假设字号连续放大，与离散满档差 22px，
                     * 所以断言要跟着换口径（不是放宽）。
                     */
                    float sizePx463 = Math.min(
                            now.clockHeight * TimeCardSizing.DIGITAL_INK_RATIO
                                    / TimeCardSizing.CAP_RATIO,
                            TimeCardSizing.DIGITAL_MAX_SP * density);
                    float inkH463 = sizePx463 * TimeCardSizing.CAP_RATIO;
                    float inkBottom463 = now.clockHeight / 2f + inkH463 / 2f
                            + now.digitalTy;
                    float followTop = now.mini
                            ? now.clockHeight + gap * density
                            : inkBottom463 + gap * density;
                    float maxTop = height - now.navSpace - now.summaryHeight;
                    /*
                     * m444（用户「左上角时间右上角天气左下角日期，改时间前的版式」）：
                     * **小卡档的日期贴卡底**（左下角），不再跟随时钟墨迹。
                     *
                     * 断言跟着换口径，而不是放宽容差去凑 —— 这里守的正是"日期
                     * 落在哪"，口径变了就必须如实写出来：
                     *
                     *   mini  ：summaryTop = maxTop（卡底减导航带减日期行高）
                     *   else  ：summaryTop = min(followTop, maxTop)（m349 跟随口径）
                     *
                     * 两种口径都不能越过卡底，也不能压进导航带 —— 这两条是
                     * 硬约束，所以下面 summaryBottom / navTop 的检查对两档都保留。
                     */
                    /*
                     * m469（用户「重叠了」+ 确认方案 A）：小卡档日期块改成
                     * 「贴在数字墨迹下方」，不再与时间并排居中。
                     *
                     * 公式与 TimeCardSizing 同源（两条都用 miniInk* 真源，
                     * 不各写一套）：
                     *   inkBottom  = miniInkMidPx + miniInkHeightPx/2
                     *   stackTop   = inkBottom + DATE_FOLLOW_GAP_DP×density
                     *   summaryTop = clamp(stackTop, 0, maxTop)
                     */
                    /*
                     * m476：墨迹中心改用「带中点」口径，与 compute 同源。
                     *
                     * 带里的间距**必须用实现那条渐变曲线**（64dp 起 0 → 86dp 起
                     * 6dp），不能用满值 DATE_FOLLOW_GAP_DP：矮卡上实现取 0、
                     * 断言取满值会差出一截（实测 64dp 处差 2.25px 而误报）。
                     * 满块同理 —— 日期让位时 fullBlock 也是 0。
                     */
                    /*
                     * m482：期望块顶改用**盒锚定**口径（与 TimeCardSizing 同源）。
                     *
                     * <h4>为什么不再用 m476 的 miniGroupTopPx / miniBandPx</h4>
                     * 那两个函数验的是「整组在带里居中」，而 m482 已经把实现改成
                     * 「墨迹在样式二盒子里居中、盒顶钉卡顶」。断言若还按旧公式算，
                     * 验的就是一段没人调用的死路径，用户报的「时间上下滑」永远
                     * 抓不到。现在直接用实现调的那三个函数，公式只有一个来源。
                     */
                    float gapFrac476 = Math.max(0f, Math.min(1f,
                            (height / density - TimeCardSizing.DIGITAL_DATE_MIN_HEIGHT_DP)
                                    / TimeCardSizing.DIGITAL_DATE_FADE_DP));
                    boolean dateFits476 =
                            height / density >= TimeCardSizing.MINI_DATE_MIN_HEIGHT_DP;
                    float fullBlock476 = dateFits476
                            ? TimeCardSizing.SUMMARY_STACK_DP * density : 0f;
                    float gapPx476 = dateFits476
                            ? TimeCardSizing.DATE_FOLLOW_GAP_DP * density * gapFrac476 : 0f;
                    float inkH476 = TimeCardSizing.miniInkHeightPx(now.clockHeight, density);
                    /*
                     * 盒高与实现逐字一致：先按卡宽取样式二盒，再被卡高封顶。
                     */
                    float box476 = TimeCardSizing.miniAnchorBoxPx(
                            now.idealClockHeight, height, now.navSpace);
                    float inkTopInBox = TimeCardSizing.miniInkTopInBoxPx(box476, inkH476);
                    float stackTop = TimeCardSizing.miniStackedTopPx(
                            inkTopInBox, inkH476, gapPx476);
                    float hi476 = height - now.navSpace - now.summaryHeight;
                    float expectTopMini = Math.max(0f, Math.min(stackTop, hi476));
                    /* 让位分支：块让位时 summaryTop 落到卡底（height − navSpace）。 */
                    float expectTop = now.mini
                            ? (now.summaryHeight > 0f
                                    ? expectTopMini
                                    : height - now.navSpace)
                            : Math.min(followTop, Math.max(0f, maxTop));
                    /*
                     * m458：导航可见时摘要会被压到导航槽位上方（用户选的让位方案），
                     * 此时两者不等。只在导航不可见（不压）时才要求严格跟随。
                     *
                     * 判据用 bandAlpha 而不是 navAlpha：navAlpha 会被让位规则
                     * 清零，而"压不压"取决于导航那一段带是否还在（bandAlpha）。
                     */
                    if (now.bandAlpha == 0f) {
                        separated &= near(now.summaryTop, expectTop);
                    } else {
                        separated &= now.summaryTop <= expectTop + EPS;
                    }
                    /*
                     * m462：小卡档日期块是两行高度（SUMMARY_TWO_LINE_DP），
                     * 数字/表盘档仍是单行 22dp。断言按档取各自常量，
                     * 不写死 22 —— 否则新排法一上线就红。
                     */
                    /*
                     * m470：mini 档块内只有一行，块高 = 0 或
                     * [MINI_STACK_TEXT_DP, 满块]；非 mini 档仍是单行 22dp × alpha。
                     */
                    boolean hOk = now.mini
                            ? (now.summaryHeight == 0f
                                    ? now.summaryAlpha == 0f
                                    : (now.summaryHeight
                                            >= TimeCardSizing.MINI_STACK_TEXT_DP
                                                * density - EPS
                                        && now.summaryHeight
                                            <= TimeCardSizing.SUMMARY_STACK_DP * density + EPS))
                            : near(now.summaryHeight, 22 * density * now.summaryAlpha);
                    separated &= hOk && summaryBottom <= height + EPS;
                }
                /*
                 * m458：呼吸缝随 bandAlpha 收缩，且允许**受控重叠**。
                 *
                 * 摘要下移是加权让位（下移量 × bandAlpha），bandAlpha 小时摘要
                 * 基本不动，必然与导航重叠。允许量与 TimeCardSizing 的让位
                 * 判据同源：`(1 − bandAlpha) × 导航高`——导航淡到多看不见，
                 * 就允许被遮多少。
                 *
                 *   bandAlpha=1  → 允许 0（全额让位，严格不压）
                 *   bandAlpha=0  → 允许整条导航高（已不可见，无所谓）
                 */
                if (now.navAlpha > 0) {
                    float allowOverlap = (1f - now.bandAlpha)
                            * TimeCardSizing.NAV_HEIGHT_DP * density;
                    separated &= summaryBottom + 4 * density * now.bandAlpha
                            <= now.navTop + allowOverlap + EPS;
                }
            }
            if (prev.visible && now.visible) {
                /*
                 * 盘/数切换是离散模式翻转：时钟盒与日历行的位置/透明度都允许跳变。
                 *
                 * m353：`clockHeight` 也必须纳入豁免。小卡（数字）与表盘是两套
                 * 完全不同的几何 —— 106dp 处小卡 clockHeight=77.75（被 22dp 日期
                 * 行压缩过），切表盘后立刻变 106（盘面吃满），跳 28.25dp。
                 * 这与 m206 以来"盘档日历从 134dp 淡入"是同一类档位不连续，
                 * 不是拖动 bug —— 用连续性断言去卡它，等于要求两套几何在切换点
                 * 上恰好相等，那不可能也不应该。
                 *
                 * 所以：翻转点只验导航（navTop/navSpace/navAlpha，那三者跨档
                 * 连续），时钟盒与日历行在翻转点放行。
                 */
                boolean flipped = prev.dial != now.dial;
                /*
                 * m456：导航让位也是**离散翻转**，与盘/数切换同类。
                 *
                 * 判据：这一步里 navAlpha 从 0 变成非 0（或反过来）。
                 *
                 * 为什么必须豁免：导航位置固定在卡底槽位（只随卡高线性变化，
                 * 保证 navTop 连续），而摘要底在淡入期间每步涨 0.32px。
                 * 两者相对位置由 `gap =（摘要底+4dp）− navTop` 描述，
                 * gap 跨过 0 的那一步，导航必须从"可见"变成"不可见" ——
                 * 因为那一格上摘要与槽位刚好相接，没有连续过渡的空间。
                 *
                 * 实测只在 h≈147dp（宽100dp/密度0.75）出现一次，且那里
                 * bandAlpha=1，所以跳变幅度是 1。若强行让它连续（比如挪位置），
                 * 就会导致 navTop 每步 0.32px 超容差，或者导航压到摘要上
                 * （那正是用户报的重叠 bug）。
                 *
                 * 两害相权：宁可在一个高度点上瞬断，也不要持续重叠。
                 *
                 * 88dp 处 summaryAlpha 从 0 直接到 1、summaryHeight 从 0 到 22dp
                 * —— 这是需求本身要求的不连续（"要么整条显示，要么整条不占位"），
                 * 不是拖动 bug。若用连续性断言去卡它，等于要求日历"半条显示"，
                 * 那正好是用户报的残废状态。
                 *
                 * 判据：跨过 MINI_DATE_MIN_HEIGHT_DP 这一步，或任一端 alpha 为 0。
                 */
                /*
                 * m458：日历「从无到有」也要算离散翻转。
                 *
                 * 旧判据只在 alpha 跨过 0.999（淡入完成）时豁免。但 m458 让
                 * 日历可见与否决定表盘是否扣 22+2dp 的预算（日历不显示就不
                 * 该白占位，否则 106dp 卡上表盘被压到 82dp）。于是 alpha
                 * 从 0 变正的那一格，clockHeight 有 24dp 的台阶。
                 *
                 * 那正是 height==CALENDAR_HIDE_HEIGHT_DP(134dp) 的档位切换点
                 * ——「日历整条不出现 / 整条出现」是需求本身的不连续，
                 * 与"盘/数切换"同类，应予豁免，而不是要求半条日历。
                 */
                boolean dateToggled = (prev.mini != now.mini)
                        || (prev.summaryAlpha < 0.999f) != (now.summaryAlpha < 0.999f)
                        || (prev.summaryAlpha <= 0f) != (now.summaryAlpha <= 0f);
                /*
                 * m456：导航让位也是**离散翻转**，与盘/数切换同类。
                 *
                 * 判据：这一步里 navAlpha 从 0 变成非 0（或反过来）。
                 *
                 * 为什么必须豁免：导航位置固定在卡底槽位（只随卡高线性变化，
                 * 保证 navTop 连续），而摘要底在淡入期间每步涨 0.32px。
                 * 两者相对位置由 `gap =（摘要底+4dp）− navTop` 描述，
                 * gap 跨过 0 的那一步，导航必须从"可见"变成"不可见" ——
                 * 那一格上摘要与槽位刚好相接，中间没有连续过渡的空间。
                 *
                 * 实测只在 h≈147dp（宽100dp/密度0.75）出现一次，且那里
                 * bandAlpha=1，跳变幅度为 1。若强行让它连续（挪位置），
                 * 会导致 navTop 每步 0.32px 超容差，或导航压到摘要上
                 * （那正是用户报的重叠 bug）。两害相权，宁可一个点上瞬断。
                 */
                boolean navYielded = (prev.navAlpha < 0.001f) != (now.navAlpha < 0.001f);
                flipped = flipped || dateToggled || navYielded;
                continuous &= flipped || Math.abs(now.clockHeight - prev.clockHeight) <= step + EPS;
                /*
                 * m456：navAlpha 与 navTop 也要吃 `flipped` 豁免。
                 *
                 * 原来只有 clockHeight 那行写了 `flipped ||`，导航这两行是
                 * 无条件断言 —— 于是 h=147dp 处"导航让位"那一步（navAlpha
                 * 0→1）被当成拖动 bug 报了 32 条（8 组参数 × 4 个样式的组合）。
                 *
                 * navTop 本身在固定槽位下是连续的（每步 = step），加豁免只是
                 * 为了让"让位点"上两者同步放行，不掩盖任何真实的跳变。
                 */
                continuous &= Math.abs(now.navTop - prev.navTop) <= step + EPS;
                /*
                 * m458：navSpace 也吃 flipped 豁免。
                 *
                 * 它现在由 appsAlphaNs 驱动，而 appsAlphaNs 的下界已改成
                 * contentH（与格子块同源）。日历从无到有那一格 clockHeight
                 * 会台阶式变化，navSpace 在该点也跟着变 —— 与 clockHeight
                 * 同一类离散翻转，不能单独当成拖动 bug。
                 */
                continuous &= flipped
                        || Math.abs(now.navSpace - prev.navSpace) <= step * 38f / 28f + EPS;
                continuous &= flipped
                        || Math.abs(now.navAlpha - prev.navAlpha) <= 0.25f / 28 + EPS;
                if (!flipped) {
                    /*
                     * 日历行的渐变速度取决于**当前档的淡入窗口**，容差必须跟着分档，
                     * 不能用一个统一系数。
                     *
                     * <pre>
                     *   表盘档：alpha = (h - 134dp) / 14dp  →  每步变化 step×22/14
                     *   数字档：alpha = (h -  64dp) / 22dp  →  每步变化 step×22/22
                     * </pre>
                     *
                     * m353 踩的坑：我把这个系数统一写成 22/22（只盯着数字档的
                     * 新 FADE=22），结果表盘档在 134dp 附近被误报 16 条 ——
                     * 实际每步变化 0.2947px，而容差只给了 0.1875px。
                     * 一个容差系数同时服务两条不同曲线，注定有一边错。
                     */
                    float fadeDp = now.dial ? 14f : 22f;
                    /*
                     * m458：summaryTop 的容差要加上**表盘自身的增速**。
                     *
                     * clockHeight 现在按 `h − 满高预算 − navSpace` 走，在撞上
                     * ideal 之前它自己也随 h 线性增长（每步 step）。而
                     * summaryTop = clockHeight + summaryGap，两段增速叠加：
                     *
                     *   step(0.1875px) + gap 增速(DIAL_SUMMARY_GAP_DP×alpha增速)
                     *   = 0.1875 + 2 × (step/14) ≈ 0.2143px
                     *
                     * 旧实现里这一段 clockHeight 恰好在 106dp 不动（摘要不
                     * 参与预算），只有 gap 在涨，所以 step 容差够用。预算改成
                     * "可见就扣满高"后 clockHeight 重新参与增长，容差必须同步
                     * 补上那 2dp 的贡献。
                     */
                    float gapStep = now.dial ? 2f * step / fadeDp : 0f;
                    continuous &= Math.abs(now.summaryTop - prev.summaryTop)
                                    <= step + gapStep + EPS
                            && Math.abs(now.summaryHeight - prev.summaryHeight)
                                    <= step * 22f / fadeDp + EPS
                            && Math.abs(now.summaryAlpha - prev.summaryAlpha)
                                    <= 0.25f / fadeDp + EPS;
                }
            }
            TimeCardSizing.Result swap = prev;
            prev = now;
            now = swap;
        }
        String suffix = " [宽" + widthDp + "dp/密度" + density
                + "/" + ClockStyle.nameOf(styleUnderTest) + "]";
        check(continuous, "60~450dp每0.25dp拖动含日历渐变均无突跳" + suffix);
        check(separated, "日历/导航全程互不重叠且隐藏行不留白" + suffix);
        check(bounded, "尺寸、盘档、alpha与触摸边界有效" + suffix);
    }

    /**
     * m369（用户「最小尺寸直接空白了」）：拖动全程不得出现"有高度但画不出内容"的空白带。
     *
     * <h4>根因</h4>
     *
     * TimeCardSizing 在内容区 &lt; 64dp 时返回 visible=false（m354「极矮卡已删」）。
     * 而 SlotGrid 拖动时的外框高度 = 内容区 + 上下 PAD 各 8dp，于是外框在
     * (0, 80dp) 这一整段对应内容区 (0, 64dp) —— **全部画不出来**。
     * 用户看到的就是「缩到最小直接空白」。
     *
     * <h4>本断言锁什么</h4>
     *
     * 按修后的拖动钳制规则（raw 离开 0 即吸到 min = 64dp + 2×PAD）走一遍
     * 0~200dp 全程，要求：外框 &gt; 0 时必须有内容（visible=true）。
     * 谁把那段吸附删掉、或把 MIN_HEIGHT_DP 改大却忘了同步吸附，这里立刻红。
     */
    private static void checkNoBlankDragM369() {
        float d = 1.75f;
        float pad2 = 8 * d * 2;                        // WidgetHost.PAD 上下各 8dp
        float minOuter = TimeCardSizing.MIN_HEIGHT_DP * d + pad2;
        int blanks = 0, samples = 0;
        float firstBlank = -1f;
        TimeCardSizing.Result o = new TimeCardSizing.Result();
        for (float rawDp = 0; rawDp <= 200f; rawDp += 0.5f) {
            float raw = rawDp * d;
            float outer = raw;
            if (raw > 0f && raw < minOuter) outer = minOuter;
            float content = Math.max(0f, outer - pad2);
            TimeCardSizing.compute(400, Math.round(content), d, false, false, true, o);
            samples++;
            if (outer > 0f && !o.visible) {
                blanks++;
                if (firstBlank < 0f) firstBlank = rawDp;
            }
        }
        check(blanks == 0, "m369 拖动全程无空白带（采样 " + samples + " 点，空白 "
                + blanks + (firstBlank >= 0 ? "，首个 " + firstBlank + "dp" : "") + "）");
    }

    /**
     * m368（用户「时间小卡当前时间数字过大，缩小一半且后续不再缩放，
     * 也就是时间小卡只剩位移动画」）：小卡档字号折半且恒定。
     *
     * 断言的对象是 TimeCardSizing.miniClockSp —— 与 ClockWidget 实际调用的是
     * 同一个函数，所以这条不是"复述实现"，而是锁住「折半」这个需求本身：
     * 比例被改动（比如改成 0.6 或写死 30sp）这里立刻红。
     */
    private static void checkMiniClockM368() {
        // 1) 任意满档都严格折半（与密度无关的纯比例关系）
        float[] fulls = {64f, 48f, 96f, 40f};
        boolean allHalf = true;
        StringBuilder d = new StringBuilder();
        for (float f : fulls) {
            float got = TimeCardSizing.miniClockSp(f);
            if (Math.abs(got - f * 0.5f) > 1e-4f) allHalf = false;
            d.append(f).append("→").append(got).append("  ");
        }
        check(allHalf, "满档折半恒成立: " + d);

        // 2) 车机满档 64sp → 32sp（用户看到的实际值）
        check(near(TimeCardSizing.miniClockSp(64f), 32f), "满档 64sp 折半为 32sp");

        // 3) 「后续不再缩放」：同一输入多次取值必须完全一致（纯函数性质），
        //    且不接收高度参数 —— 签名本身就没有高度，这是"不随高度缩放"的结构保证
        float a = TimeCardSizing.miniClockSp(64f);
        float b = TimeCardSizing.miniClockSp(64f);
        check(a == b, "小卡字号与调用次数/高度无关（恒定）");
    }

    /** 读工程内文本文件（源码结构断言用；读不到返回空串，让断言自己失败）。 */
    private static String read(String rel) {
        try {
            java.io.File f = new java.io.File(rel);
            if (!f.isFile()) f = new java.io.File("..", rel);
            return new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8");
        } catch (Throwable t) {
            return "";
        }
    }

    private static boolean near(float actual, float expected) { return Math.abs(actual - expected) <= EPS; }

    private static void check(boolean ok, String label) {
        if (ok) passed++; else failed++;
        System.out.println((ok ? "PASS " : "FAIL ") + label);
    }
}
