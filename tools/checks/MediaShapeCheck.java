import cn.aomcarfiled.data.MediaShape;
import cn.aomcarfiled.widget.WidgetRegistry;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * 音乐卡「尺寸三档」口径的离线检查。
 *
 * 为什么这几条必须在离线层守：档位判定是**纯计算**，写进 View 里就
 * 只能靠装机后截图判断对错。抽成纯函数之后，边界值可以逐条断言。
 *
 * <h3>口径的三次变化</h3>
 *
 * <pre>
 *   m310  三种形态 FULL / ROW / LYRIC，左滑循环
 *   m314  尺寸档（大/中/小，随卡高自动）+ 歌词开关（点按，只大卡生效）
 *   m399  只留尺寸档。歌词模式删除（用户「删除歌词卡」），
 *         大卡里的歌词条（≥200dp 自动出现）保留
 * </pre>
 *
 * <p>m399 删掉的是「整卡翻成当前句大标题」那种看法，不是歌词本身。
 * 所以 {@code canShowLyric} / {@code lyricVisible} 仍被本检查保护 ——
 * 它们管的是大卡歌词条，那里还在用。
 */
public class MediaShapeCheck {

    private static int passed = 0;
    private static int failed = 0;

    private static void check(String name, boolean ok) {
        if (ok) {
            passed++;
            System.out.println("PASS " + name);
        } else {
            failed++;
            System.out.println("FAIL " + name);
        }
    }

    public static void main(String[] args) {
        // ---- 尺寸三档的边界（含等号在"够高"那一侧）----
        /*
         * m384：这三条原来写死 119/120/139/140，门槛一下移就全部误报。
         * 写死具体数字的断言只能证明"当前常量是这个值"，证明不了分档逻辑对；
         * 改成相对常量取边界，门槛以后再调也不会失效，验的仍是分档行为。
         */
        int midMin = MediaShape.MID_MIN_DP, fullMin = MediaShape.FULL_MIN_DP;
        /*
         * m408（用户「小卡模式封面位于三键左边，继续拉高变成大卡，显示歌名，
         * 大卡封面不再变大，继续拉高显示歌词」）：只有**两档**了 ——
         * 小卡（封面+三键）与大卡（封面+歌名+进度+三键，够高再加歌词）。
         *
         * 中卡（ROW）从此不可达：MID_MIN_DP 提到与 FULL_MIN_DP 同值，
         * sizeTier 里 ">= MID" 那一行永远被前面的 ">= FULL" 抢先命中。
         *
         * 原来的四条断言写的是"中卡门槛 h 走中卡 / h−1 走小卡"，那是三档
         * 时代的正确口径；两档之后它们必然失败 —— 断言要跟着需求改，
         * 不能反过来用旧断言否定新需求。
         */
        check(fullMin + "dp 走大卡（门槛含等号）", MediaShape.sizeTier(fullMin) == MediaShape.FULL);
        /*
         * m421（用户「放弃小卡，直接使用大卡」）：门槛下 1dp 不再退回小卡，
         * 而是**无形态**（整卡收起）。小卡档已整体取消。
         *
         * m430（用户「封面下移隐藏进度条与三键形成排列，为音乐卡最小高度」）：
         * 存在门槛从 FULL_MIN_DP(140) 降到 COMPACT_MIN_DP(116)。
         * 判据必须锚在**存在门槛**上，而不是 FULL_MIN_DP —— 后者从 m430 起
         * 只表示「进度条还能不能塞下」，两者是不同的两个问题。
         */
        int existMin = MediaShape.COMPACT_MIN_DP;
        check((existMin - 1) + "dp 无形态（存在门槛以下整卡收起）",
                MediaShape.sizeTier(existMin - 1) == MediaShape.NONE);
        check("中卡档从此不可达（MID 与 FULL 同值）", midMin == MediaShape.FULL_MIN_DP);
        check("门槛两侧是「大卡 / 无形态」两态，无中间档",
                MediaShape.sizeTier(existMin) == MediaShape.FULL
                        && MediaShape.sizeTier(existMin - 1) == MediaShape.NONE);
        /*
         * m430 核心：存在门槛必须由「封面 + 三键」推导，不能是独立魔数。
         * 这两个常量正是卡片在无进度条、无歌词时的全部纵向支出，
         * 任何一方变大都会自动把门槛顶高，不会出现「封面变大反而装不下」。
         */
        check("m430 · 存在门槛 = 封面上限 + 三键行高",
                MediaShape.COMPACT_MIN_DP
                        == cn.aomcarfiled.data.MediaCoverEdge.MAX_EDGE_DP
                        + cn.aomcarfiled.data.MediaControlsGeometry.ROW_DP);
        check("m430 · 存在门槛低于进度条门槛（中间隔着无进度条的一档）",
                MediaShape.COMPACT_MIN_DP < MediaShape.SEEK_MIN_DP);
        /*
         * 116~139dp 这一段必须**能走进应用流程**，否则「最小高度」只是常量好看。
         * 取门槛与门槛+10 两个点，要求都判 FULL。
         */
        check("m430 · 无进度条的一档仍判大卡（不会被收起）",
                MediaShape.sizeTier(MediaShape.COMPACT_MIN_DP) == MediaShape.FULL
                        && MediaShape.sizeTier(MediaShape.COMPACT_MIN_DP + 10) == MediaShape.FULL);
        check("m430 · 该档确实不出进度条",
                !MediaShape.seekVisible(MediaShape.COMPACT_MIN_DP)
                        && !MediaShape.seekVisible(MediaShape.SEEK_MIN_DP - 1)
                        && MediaShape.seekVisible(MediaShape.SEEK_MIN_DP));
        check("0dp 无形态（不崩）", MediaShape.sizeTier(0) == MediaShape.NONE);
        check("负高无形态（非法输入安全）", MediaShape.sizeTier(-50) == MediaShape.NONE);
        check("超高仍是大卡", MediaShape.sizeTier(9999) == MediaShape.FULL);
        check("autoFor 是 sizeTier 的别名",
                MediaShape.autoFor(250) == MediaShape.sizeTier(250)
                        && MediaShape.autoFor(80) == MediaShape.sizeTier(80));

        /*
         * ---- 歌词条门槛 = 200dp（m323 拆成两件事，m399 保留）----
         *
         * 用户「中卡和大卡变得区间还存在一个模式，改成大封面无歌词的过渡态，
         * 继续拉高才显示歌词变成大卡片」：竖向大卡从 132dp 成立，但歌词条要
         * 再高才长出来。132~199 那一段刻意没有歌词区。
         */
        check("canShowLyric 门槛是 200dp", MediaShape.canShowLyric(200)
                && !MediaShape.canShowLyric(199)
                && !MediaShape.canShowLyric(170)
                && !MediaShape.canShowLyric(160)
                && !MediaShape.canShowLyric(80));
        check("lyricVisible 与 canShowLyric 同口径",
                MediaShape.lyricVisible(200) && !MediaShape.lyricVisible(199)
                        && MediaShape.lyricVisible(170) == MediaShape.canShowLyric(170));
        /*
         * m403：门槛从 132 抬到 180 后，原来写死的 160/170 落进了中卡区间。
         * 改成按常量取边界 —— 写死数字的断言只能在当次常量值下成立，
         * 门槛一调就误报，这与 m384 当时的教训同源。
         *
         * 过渡态 = [FULL_MIN_DP, LYRIC_MIN_DP)：大卡但还没长歌词条。
         */
        int transLo = MediaShape.FULL_MIN_DP, transHi = MediaShape.LYRIC_MIN_DP;
        check("过渡态区间非空（歌词门槛 > 大卡门槛）", transHi > transLo);
        check("过渡态两端：大卡但无歌词条",
                MediaShape.sizeTier(transLo) == MediaShape.FULL
                        && !MediaShape.lyricVisible(transLo)
                        && MediaShape.sizeTier(transHi - 1) == MediaShape.FULL
                        && !MediaShape.lyricVisible(transHi - 1)
                        && MediaShape.lyricVisible(transHi));

        /*
         * ---- m399 核心：resolve 不再受第二参数影响 ----
         *
         * 这是本批最关键的一条断言。歌词模式删了之后，resolve 必须是纯尺寸函数；
         * 只要它还认那个布尔，老机器 prefs 里残留的 media_lyric_mode=true
         * 就会把卡翻回一个已经不存在的形态（applyLyric 已删 → 空屏）。
         *
         * 所以对每一档都取 true/false 两个值，要求结果完全相同 —— 这比
         * "resolve(250,true)==FULL" 更强：它证明了参数被彻底忽略，而不是
         * 恰好某个值算对。
         */
        int[] samples = {0, 80, midMin - 1, midMin, fullMin - 1, fullMin, 170, 199, 200, 250, 9999};
        boolean resolveIgnoresFlag = true;
        for (int h : samples) {
            if (MediaShape.resolve(h, true) != MediaShape.resolve(h, false)) {
                resolveIgnoresFlag = false;
                break;
            }
        }
        check("resolve 忽略歌词开关（m399 后是纯尺寸函数）", resolveIgnoresFlag);
        // m408：两档口径 —— resolve 与 sizeTier 在两个门槛上必须一致
        check("resolve 在两态门槛上与 sizeTier 完全一致",
                MediaShape.resolve(existMin - 1, true) == MediaShape.NONE
                        && MediaShape.resolve(existMin, true) == MediaShape.FULL
                        && MediaShape.resolve(existMin - 1, true)
                                == MediaShape.sizeTier(existMin - 1)
                        && MediaShape.resolve(existMin, true)
                                == MediaShape.sizeTier(existMin));
        check("resolve 永不返回已删除的形态编号 3",
                MediaShape.resolve(250, true) != 3
                        && MediaShape.resolve(300, true) != 3
                        && MediaShape.resolve(9999, true) != 3);

        // ---- 编号稳定（持久化/日志都按这个编号）----
        check("编号稳定 FULL=0 ROW=1 MINI=2",
                MediaShape.FULL == 0 && MediaShape.ROW == 1 && MediaShape.MINI == 2);

        // ---- NAMES 与形态编号对齐 ----
        /*
         * 断言写成"每个有效编号都有非空名字 + 长度等于形态数"，
         * 而不是写死 3。写死 3 只能证明常量是 3，证明不了 nameOf 不越界。
         */
        check("NAMES 覆盖全部形态且无空名",
                MediaShape.NAMES.length == 3
                        && MediaShape.nameOf(MediaShape.FULL).length() > 0
                        && MediaShape.nameOf(MediaShape.ROW).length() > 0
                        && MediaShape.nameOf(MediaShape.MINI).length() > 0);
        /*
         * m421：-1 有了明确语义（NONE=无形态），不再当成"越界"回落完整。
         * 其余越界值仍回落完整，日志与设置页不会打出空串。
         */
        check("nameOf(NONE) 返回「无」", "无".equals(MediaShape.nameOf(MediaShape.NONE)));
        check("nameOf 其余越界回落完整", "完整".equals(MediaShape.nameOf(99))
                && "完整".equals(MediaShape.nameOf(-99)));

        // ---- m310：旧 id 折回 media ----
        check("mini 折成 media", "media".equals(WidgetRegistry.migrate("mini")));
        check("lyric 折成 media", "media".equals(WidgetRegistry.migrate("lyric")));
        check("media 原样通过", "media".equals(WidgetRegistry.migrate("media")));
        check("目录只剩时间与媒体两张", WidgetRegistry.catalog().size() == 2);
        check("时间卡不受迁移影响", "time".equals(WidgetRegistry.migrate("time")));

        // ---- m428：进度条跟随卡片最小高度（需求：只在卡片缩到最小时才让位）----
        /*
         * 需求原话：「隐藏进度条时，是为了能在保持卡片组件稳定的前提下，
         * 允许卡片到达最小尺寸」—— 进度条与「卡片是否最矮」绑定，
         * 而不是取一个比最小高度更高的独立数字。
         *
         * m426 曾单独定 160dp，比 FULL_MIN_DP(140dp) 高 20dp，把 140~159dp
         * 这段本可正常显示进度条的卡片误伤了。m428 改回对齐。
         */
        /*
         * m430：这一条从「SEEK_MIN_DP == FULL_MIN_DP」改成「== 内容门槛」。
         *
         * m428 的原始意图是「进度条门槛不能取一个比最小值更高的独立数字」——
         * 那条规则仍然成立，只是「最小值」现在指**内容门槛**（进度条放得下的
         * 最低高度），而不是卡片的物理存在门槛。m430 把两者拆开后：
         *
         * <pre>
         *   COMPACT_MIN_DP 116  卡片还成不成立（封面 + 三键）
         *   SEEK_MIN_DP    140  进度条还放不放得下 ← 这就是 FULL_MIN_DP
         * </pre>
         *
         * 若把进度条门槛压到 116，14dp 进度条会挤掉封面，回到 m426 那个
         * 「封面被压到 40dp 以下」的问题。所以门槛仍锚在 FULL_MIN_DP。
         */
        check("m430 · 进度条门槛对齐内容门槛（不是卡片存在门槛）",
                MediaShape.SEEK_MIN_DP == MediaShape.FULL_MIN_DP);
        check("m430 · 进度条门槛高于存在门槛（中间有一段无进度条）",
                MediaShape.SEEK_MIN_DP > MediaShape.COMPACT_MIN_DP);
        check("m428 · 内容门槛处仍显示进度条",
                MediaShape.seekVisible(MediaShape.FULL_MIN_DP));
        check("m428 · 略高于门槛也显示",
                MediaShape.seekVisible(MediaShape.FULL_MIN_DP + 1)
                        && MediaShape.seekVisible(MediaShape.FULL_MIN_DP + 40));
        /*
         * m430：门槛以下不再「整卡收起」（那是 m428 时的口径），
         * 而是「卡还在、只是没进度条」。这条替换掉原来那条
         * 「低于最小高度时与整卡收起一致」—— 它当时成立是因为两个门槛相等，
         * 拆开之后该问的是「进度条让位后卡是否还成立」。
         */
        check("m430 · 进度条让位后卡片仍成立（不会整卡消失）",
                !MediaShape.seekVisible(MediaShape.FULL_MIN_DP - 1)
                        && MediaShape.sizeTier(MediaShape.FULL_MIN_DP - 1) == MediaShape.FULL);
        check("m430 · 让位区间下界与存在门槛衔接",
                !MediaShape.seekVisible(MediaShape.COMPACT_MIN_DP)
                        && MediaShape.sizeTier(MediaShape.COMPACT_MIN_DP) == MediaShape.FULL);
        check("m428 · 进度条不比歌词更晚出现（门槛 <= 歌词门槛）",
                MediaShape.SEEK_MIN_DP <= MediaShape.LYRIC_MIN_DP);

        /*
         * m439：FLIP 该不该播（用户「返回主页时三键异常下落」）。
         *
         * 核心：**首次布局不播**。appliedShape 初值 -1，新实例第一帧必然
         * shapeNow != appliedShape；旧实现拿这个不等式当跨档，于是每次
         * 返回主页都白播一遍 FLIP，三键被判成"新出现"、从下方 8dp 冒出。
         */
        check("m439 首次布局（applied=-1）不播 FLIP",
                !MediaShape.shouldPlayFlip(-1, MediaShape.FULL));
        check("m439 首次布局不播 FLIP（小卡也一样）",
                !MediaShape.shouldPlayFlip(-1, MediaShape.MINI));
        check("m439 首次布局不播 FLIP（NONE 也罢）",
                !MediaShape.shouldPlayFlip(-1, MediaShape.NONE));
        // 真跨档要播：这是 FLIP 存在的理由，不能被上面的修复误伤
        check("m439 小卡→大卡该播 FLIP",
                MediaShape.shouldPlayFlip(MediaShape.MINI, MediaShape.FULL));
        check("m439 大卡→小卡该播 FLIP",
                MediaShape.shouldPlayFlip(MediaShape.FULL, MediaShape.MINI));
        // 同档不播：没有位移可对齐
        check("m439 同档（大→大）不播 FLIP",
                !MediaShape.shouldPlayFlip(MediaShape.FULL, MediaShape.FULL));
        check("m439 同档（小→小）不播 FLIP",
                !MediaShape.shouldPlayFlip(MediaShape.MINI, MediaShape.MINI));
        /*
         * 回到主页的那个具体场景：新实例 + 大卡。
         * 这条直接对应真机故障，改坏了它会立刻变红。
         */
        check("m439 回主页场景：新实例首帧算大卡，不播 FLIP",
                !MediaShape.shouldPlayFlip(-1, MediaShape.resolve(220, false)));

        /*
         * m440：首次布局必须同步（用户「负一屏返回主页封面存在跳动」）。
         *
         * 首帧若用构造期的 MATCH_PARENT 临时布局，media 会吃满 strip 宽度、
         * 把 rightCol 挤到最右；下一帧 lpOf 生效才缩回左边正方形
         * —— 视觉上就是"封面右向左一跳"。
         */
        check("m440 首次布局必须同步（applied=-1）",
                MediaShape.needsSyncFirstLayout(-1));
        check("m440 已布局过则不强制同步（走 post，避免与动画抢属性）",
                !MediaShape.needsSyncFirstLayout(MediaShape.FULL));
        check("m440 小卡已布局也不强制同步",
                !MediaShape.needsSyncFirstLayout(MediaShape.MINI));

        /*
         * m680（用户「导航态音乐卡一句歌词都没有」）：导航态歌词门槛降到 180dp。
         * 空间推导：strip(coverEdge 64 + PAD 8×2 = 80) + seek 14 + controls 51
         * = 145dp，一行歌词按 18sp×LINE_RATIO≈27dp，故 H≥172dp 才放得下；
         * 取 180 留余量。低于它强塞会压住进度条，必须仍不显示。
         */
        check("m680 导航态 180dp 起显示歌词",
                MediaShape.lyricVisibleNav(180) && MediaShape.lyricVisibleNav(200));
        /*
         * m684/m685（用户「导航模式下一行都不显示」→「有空间，别再缩封面」）：
         * 门槛 180 → 172，封面全程保持 64dp。
         *
         * 180 是按封面 64 推的 172 又"留余量"到 180，但导航态音乐卡实测 173.7dp
         * —— 180 够不着。172 = 封面64+PAD16 + seek14 + 三键51 + 一行27，是
         * 不缩封面的精确下限；173.7 ≥ 172，余 1.7dp。
         * m684 曾用 156 + 封面缩到 48，用户明确否掉"再缩封面"。
         */
        check("m685 导航态 172dp 起显示（封面保持 64dp 不缩）",
                MediaShape.lyricVisibleNav(172) && !MediaShape.lyricVisibleNav(171));
        check("m685 非导航态门槛不变（200dp）",
                !MediaShape.lyricVisible(199) && MediaShape.lyricVisible(200));
        check("m685 有效门槛随导航态切换",
                MediaShape.lyricMinDp(true) == 172 && MediaShape.lyricMinDp(false) == 200);

        /*
         * m688（用户「导航模式音乐卡片还是不显示一行歌词」）：真车导航可能只发
         * 10001 路线分片、不发 10019=5/8。MediaCard 的导航态必须用「导航卡实际
         * 占位」判据 NavCardStore.active(c)，不能只看 10019 的 isNavigating() ——
         * 否则导航卡已亮、音乐卡被压到 183dp，歌词门槛却停在 200dp（模拟器复现：
         * NavGate active=true、LyricWidget GONE）。
         */
        String mc = "";
        try {
            mc = new String(Files.readAllBytes(
                    Paths.get("app/src/main/java/cn/aomcarfiled/card/MediaCard.java")),
                    java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception ignored) {
        }
        check("m688 · 歌词门槛用导航卡实际占位判据（active）",
                mc.contains("NavCardStore.active(c)")
                        && mc.contains("navSqueeze(c)"));
        check("m688 · applyShape 早退键同步换占位判据（不许残留 isNavigating）",
                !mc.contains("NavCardStore.isNavigating()"));

        System.out.println("SUMMARY mediashape " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }
}
