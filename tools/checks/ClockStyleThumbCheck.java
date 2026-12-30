import cn.aomcarfiled.data.ClockStyle;
import cn.aomcarfiled.data.ClockStyleThumb;
import cn.aomcarfiled.data.TimeCardSizing;

/**
 * m443：时间卡样式**缩略图**的离线断言（纯 Java，不挂 android.jar）。
 *
 * <h4>这一套在守什么</h4>
 *
 * 缩略图的价值全在「图里画的 == 选完会看到的」。它的失效方式都很安静：
 *
 * <ul>
 *   <li>拿缩略图尺寸直接算几何 → 三档门槛（80/106/134/148dp）全部误判，
 *       三张图变成同一个空白，用户以为选项坏了；</li>
 *   <li>宽高比与真卡不同 → 表盘被拉成椭圆，但"看不太出来"，没人报；</li>
 *   <li>面板变窄后每列不够宽 → 表盘刻度糊掉，三档分不清。</li>
 * </ul>
 *
 * 这些在装机截图里都很难一眼发现（三张图并排，肉眼只看出"三个框"）。
 * 所以按数值断言：参考尺寸必须越过所有门槛、宽高比必须等于真卡、
 * 面板必须容得下三张可辨尺寸的图。
 */
public class ClockStyleThumbCheck {

    private static int failed = 0;

    /** 通过数必须自己累计 —— 写死总数会在加一条断言时悄悄错位（本套首版就写错过）。 */
    private static int passed = 0;

    private static void check(String name, boolean ok) {
        if (ok) {
            passed++;
            System.out.println("PASS " + name);
        } else {
            failed++;
            System.out.println("FAIL " + name);
        }
    }

    private static boolean near(float a, float b) {
        return Math.abs(a - b) < 0.01f;
    }

    public static void main(String[] args) {
        /*
         * ---- ① 参考尺寸必须越过全部门槛 ----
         *
         * 这是本套最核心的一条：缩略图按 REF_* 算几何，若参考高落在任何一档
         * 门槛之下，"表盘时钟"会掉进小卡档、"数字时间"会掉进收起档 ——
         * 三张图画出来一模一样，而装机截图看不出哪里错了。
         */
        check("参考高度越过表盘门槛 DIAL_MIN_DP",
                ClockStyleThumb.REF_HEIGHT_DP >= TimeCardSizing.DIAL_MIN_DP);
        check("参考高度越过小卡上限 MINI_MAX_HEIGHT_DP",
                ClockStyleThumb.REF_HEIGHT_DP > TimeCardSizing.MINI_MAX_HEIGHT_DP);
        check("参考高度越过日历完整显示门槛 CALENDAR_MIN_HEIGHT_DP",
                ClockStyleThumb.REF_HEIGHT_DP >= TimeCardSizing.CALENDAR_MIN_HEIGHT_DP);
        check("参考宽度够宽（不是窄条，否则表盘挤成一条）",
                ClockStyleThumb.REF_WIDTH_DP >= 200f);

        /*
         * ---- ② 三档在参考尺寸下必须真的长得不一样 ----
         *
         * 用 TimeCardSizing 现算，而不是复述常量：
         *  - 数字档/小卡档不画盘（dial=false），表盘档画盘（dial=true）
         *  - 小卡档不进 mini（参考高度远高于 106dp）
         *  - 三档都有日期行（否则缩略图下半截空白，三张图又趋同）
         */
        float density = 1.5f;
        float w = ClockStyleThumb.REF_WIDTH_DP * density;
        float h = ClockStyleThumb.REF_HEIGHT_DP * density;

        TimeCardSizing.Result digital = new TimeCardSizing.Result();
        TimeCardSizing.compute(w, h, density, false, false, ClockStyle.DIGITAL, digital);
        TimeCardSizing.Result dial = new TimeCardSizing.Result();
        TimeCardSizing.compute(w, h, density, false, false, ClockStyle.DIAL_DIGITS, dial);
        TimeCardSizing.Result mini = new TimeCardSizing.Result();
        TimeCardSizing.compute(w, h, density, false, false, ClockStyle.MINI, mini);

        check("数字档不画盘", !digital.dial);
        check("表盘档画盘", dial.dial);
        check("小卡档不画盘", !mini.dial);
        /*
         * 三档在小卡档位上的归属：MINI 样式**就该**是 mini 档（那是它的定义），
         * 而数字档与表盘档在 200dp 参考高下都不该掉进 mini —— 一旦掉了，
         * 「数字时间」和「表盘时钟」会被画成同一张图。
         *
         * 首版这里写成"三档都不进 mini"，MINI 那条必然失败：错的是断言，不是实现。
         */
        check("数字档与表盘档在参考高下都不进 mini 档（否则两图趋同）",
                !digital.mini && !dial.mini);
        check("小卡档是 mini 档（该样式的定义）", mini.mini);

        /*
         * 三档的绘制差异来自**画法**，不是盒高：
         * 实测 200dp 卡上表盘与数字档的时钟盒都是 221.76px（都吃满整卡），
         * 真正区分它们的是 dial 布尔（刻度+指针 vs 一行大数字）。
         * 所以这里只锁"小卡档明显更矮"这条可量化差异，不去编造盒高差。
         */
        /*
         * m462（用户给了参考图「样式三改为如图」）：小卡档的时钟盒从
         * 「封顶 54dp 的小块」改成「卡高的 70%」，它不再比数字档矮 50dp 以上。
         *
         * 参考图里小卡的时间也是**主视觉大字**，与数字档的差别已经变成
         * 「排法」（天气在顶、日期在右两行），不再是「盒高更小」。
         * 断言改为验那条真正的差异：小卡有右侧两行日期块，数字档没有。
         */
        /*
         * m470：块内只剩一行后块高从 44dp 缩到 16dp，而数字档是单行 22dp ——
         * 「小卡块更高」这条旧判据不再成立。两者真正的差异回到**排法**：
         * 小卡档是「数字 + 下方日期行」两段（mini 标记），数字档是单行居中。
         * 判据改为锁这两个可量化事实，不去比较块高大小。
         */
        check("小卡档与数字档的差异在排法（日期块堆在数字下方），不在盒高",
                mini.mini && !digital.mini
                        && mini.summaryHeight > 0f
                        && mini.summaryHeight
                                <= TimeCardSizing.SUMMARY_STACK_DP * density + 0.5f);

        // showsSummary 必须与几何现算一致（它是缩略图的日期行判据）
        check("showsSummary 与 TimeCardSizing 现算一致（数字档）",
                ClockStyleThumb.showsSummary(ClockStyle.DIGITAL, density)
                        == (digital.summaryHeight > 0.5f && digital.summaryAlpha > 0.5f));
        check("showsSummary 与 TimeCardSizing 现算一致（表盘档）",
                ClockStyleThumb.showsSummary(ClockStyle.DIAL_DIGITS, density)
                        == (dial.summaryHeight > 0.5f && dial.summaryAlpha > 0.5f));
        check("参考尺寸下三档都显示日期行（缩略图下半截不空）",
                ClockStyleThumb.showsSummary(ClockStyle.DIGITAL, density)
                        && ClockStyleThumb.showsSummary(ClockStyle.DIAL_DIGITS, density)
                        && ClockStyleThumb.showsSummary(ClockStyle.MINI, density));

        /*
         * ---- ③ 宽高比必须等于真卡 ----
         *
         * 比例不一致 → 时钟被拉伸。真卡实测 231dp × 200dp，
         * 这里断言 thumbHeight 严格按这个比例反推（不是给个固定高度）。
         */
        float tw = 100f;
        check("缩略图高度按参考卡宽高比反推",
                near(ClockStyleThumb.thumbHeight(tw),
                        tw * (ClockStyleThumb.REF_HEIGHT_DP / ClockStyleThumb.REF_WIDTH_DP)));
        check("宽度为 0 时高度为 0（不产生负尺寸给 LayoutParams）",
                ClockStyleThumb.thumbHeight(0f) == 0f);
        check("宽度为负时高度为 0（防御）",
                ClockStyleThumb.thumbHeight(-5f) == 0f);

        /*
         * ---- ④ 缩放比：按真实尺寸算，再整体缩 ----
         *
         * scale() 的定义就是"缩略图宽 / 真实卡宽"。三张图缩放比相同
         * （宽度按等分力度算出来是同一个数），否则并排看比例不一致。
         */
        check("缩放比 = 缩略图宽 / 真实卡宽",
                near(ClockStyleThumb.scale(200f, 2f), 200f / (ClockStyleThumb.REF_WIDTH_DP * 2f)));
        check("密度为 0 / 负宽度时缩放比为 0（不产生 Infinity 进 Canvas.scale）",
                ClockStyleThumb.scale(200f, 0f) == 0f
                        && ClockStyleThumb.scale(0f, 2f) == 0f);

        /*
         * ---- ⑤ 面板宽度：三列并排必须留得下可辨尺寸 ----
         *
         * 通用 Sheet 是 320dp；实算过三列每列只有 88dp、高 76dp，表盘刻度
         * 在那个尺寸下糊成一团 —— 这正是本面板要单独开到 560dp 的原因。
         * 断言里锁住"160dp 以前都属于糊档"，防止有人把面板改窄回去。
         */
        check("面板比通用 Sheet 的 320dp 宽", ClockStyleThumb.PANEL_WIDTH_DP > 320f);
        float den = ClockStyleThumb.density(1.5f);
        float panelPx = ClockStyleThumb.PANEL_WIDTH_DP * den;
        float cellPx = ClockStyleThumb.cellWidth(panelPx, den);
        float colDp = cellPx / den;
        check("560dp 面板下每列宽度 ≥ 150dp（表盘刻度与指针可辨）", colDp >= 150f);
        check("三列 + 两个间距 + 两侧内边距正好占满面板（不溢出）",
                near(colDp * 3f + ClockStyleThumb.GAP_DP * 2f
                        + ClockStyleThumb.PANEL_PAD_DP * 2f, ClockStyleThumb.PANEL_WIDTH_DP));
        /*
         * 密度地板：Ui.dp() 用 max(物理密度, 1.75)，缩略图必须同一口径。
         * 首次装机实测的错就是这里 —— 面板按 1.75 摆 980px，图按物理 1.5 算 271px，
         * 三列铺不满行宽，右边空出 39%。
         */
        check("校准密度对物理密度 1.5 抬到 1.75（与 Ui.dp 同源）",
                near(ClockStyleThumb.density(1.5f), 1.75f));
        check("校准密度不会压低高密度设备（3.0 仍是 3.0）",
                near(ClockStyleThumb.density(3f), 3f));

        /*
         * ---- ⑤b 缩略图不得被单元格裁剪 ----
         *
         * FrameLayout 的内容区 = 外框 − padding。首版把"单元格外宽"直接当 View 宽，
         * 于是 View 比内容区大 2×inset×density，被裁掉右侧与底部 ——
         * 宽高比悄悄变成另一个值（图被压扁），截图里根本看不出来。
         * 这两条断言锁住「View 宽 = 外宽 − 内边距」「高按 View 宽反推」。
         */
        float viewPx = ClockStyleThumb.viewWidth(cellPx, den);
        check("View 宽 = 单元格宽 − 两侧内边距（否则被裁剪）",
                near(viewPx, cellPx - ClockStyleThumb.CELL_INSET_DP * den * 2f));
        check("View 宽严格小于单元格宽（留得下描边与内边距）",
                viewPx < cellPx);
        check("内部图宽高比与真卡一致（不被压扁）",
                near(ClockStyleThumb.thumbHeight(viewPx) / viewPx,
                        ClockStyleThumb.REF_HEIGHT_DP / ClockStyleThumb.REF_WIDTH_DP));
        check("单元格过窄时 View 宽取 0 而不是负数",
                ClockStyleThumb.viewWidth(4f, den) == 0f);
        /*
         * 屏宽按目标机算：1280×720 @ 校准密度 1.75 → 731dp。
         * 首版把 1280px 当 dp 用（1280×0.85），560dp 必然"超标"——错的是断言。
         * 真机上 560/731 = 76.6%，两侧仍露得出桌面。
         */
        float screenDp = 1280f / den;
        check("面板宽度不超过目标机屏宽的 80%（否则像换了页面）",
                ClockStyleThumb.PANEL_WIDTH_DP <= screenDp * 0.80f);

        /*
         * ---- ⑥ 样式编号仍然稳定（缩略图按编号索引三档）----
         *
         * 缩略图面板用一个 for 循环按 0..COUNT-1 建三张图，编号一乱
         * 就会出现"点第二张选中了第三档"。
         */
        check("三档编号仍是 DIGITAL=0 / DIAL_DIGITS=1 / MINI=2",
                ClockStyle.DIGITAL == 0 && ClockStyle.DIAL_DIGITS == 1 && ClockStyle.MINI == 2);
        check("COUNT=3（三张缩略图）", ClockStyle.COUNT == 3);

        System.out.println("SUMMARY clock_style_thumb " + passed + " " + failed);
        if (failed != 0) System.exit(1);
    }
}
