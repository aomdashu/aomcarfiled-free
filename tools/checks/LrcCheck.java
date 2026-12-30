import cn.aomcarfiled.data.LyricsRepo;

import java.util.List;

/**
 * LRC 解析与滚动定位（data/LyricsRepo 的纯逻辑）用例 —— M5 的验收基座。
 *
 * M5 的核心体验"按进度滚词"全押在 parseLrc / lineAt 两个函数上：
 * 解析错了行序乱了、二分错了一行差一拍，肉眼看都是"歌词不同步"。
 * 编译需 android.jar（LyricsRepo import 了 android.*），运行期只调纯逻辑。
 */
public final class LrcCheck {

    private static int pass = 0;
    private static int fail = 0;

    public static void main(String[] args) {
        // ---- parseTag：三种精度 + 非法 ----
        report(LyricsRepo.parseTag("01:02") == 62000L, "[01:02] → 62000ms", tag(62000));
        report(LyricsRepo.parseTag("01:02.5") == 62500L, "[01:02.5] → 62500ms", tag(62500));
        report(LyricsRepo.parseTag("01:02.53") == 62530L, "[01:02.53] → 62530ms", tag(62530));
        report(LyricsRepo.parseTag("01:02.531") == 62531L, "[01:02.531] → 62531ms", tag(62531));
        report(LyricsRepo.parseTag("bad") == -1, "非时间标签 → -1", "-1");
        report(LyricsRepo.parseTag("ti") == -1, "元数据标签形状 → -1", "-1");

        // ---- parseLrc：元数据跳过、空行跳过、排序、多标签行 ----
        String lrc = "[ti:测试]\n[by:谁]\n[00:03.00]第二句\n[00:01.00]第一句\n"
                + "[00:05.00][00:25.00]副歌句\n[00:04.50]\n不是LRC的一行\n"
                + "[00:07.20] 结尾句 ";
        List<LyricsRepo.Line> ls = LyricsRepo.parseLrc(lrc);
        // 排序后：1000 第一句 / 3000 第二句 / 5000 副歌 / 7200 结尾句 / 25000 副歌（第二标签）
        report(ls.size() == 5, "元数据/空行/非LRC行被滤掉，5 条有效（含多标签拆出的）", String.valueOf(ls.size()));
        report(ls.get(0).t == 1000L && ls.get(0).s.equals("第一句"), "首行按时间排序在前",
                ls.get(0).t + "|" + ls.get(0).s);
        boolean dupe = ls.get(2).s.equals("副歌句") && ls.get(2).t == 5000L
                && ls.get(4).s.equals("副歌句") && ls.get(4).t == 25000L;
        report(dupe, "多标签行拆成两条（5000 与 25000 各一条）",
                ls.get(2).t + "/" + ls.get(4).t);

        // ---- lineAt：二分定位 ----
        report(LyricsRepo.lineAt(ls, 0) == -1, "前奏期（0ms）还没有词", "-1");
        report(LyricsRepo.lineAt(ls, 1000) == 0, "1000ms 命中第一句", "0");
        report(LyricsRepo.lineAt(ls, 4900) == 1, "4900ms 已进第二句（3000 起）", "1");
        report(LyricsRepo.lineAt(ls, 5000) == 2, "5000ms 进入副歌句", "2");
        report(LyricsRepo.lineAt(ls, 999999) == ls.size() - 1, "超出末尾停最后一句", String.valueOf(ls.size() - 1));
        report(LyricsRepo.lineAt(null, 1000) == -1, "没词时 -1", "-1");

        // ---- durMatch：时长匹配口径 ----
        report(LyricsRepo.durMatch(240000, 241500, 3000), "±3s 内算同一首", "true");
        report(!LyricsRepo.durMatch(240000, 246000, 3000), "超 3s 不算", "false");
        report(LyricsRepo.durMatch(240000, 0, 3000), "候选无时长不筛掉", "true");
        report(LyricsRepo.durMatch(0, 240000, 3000), "本机无时长不筛掉", "true");

        // ---- 对时语义：offset>0 = 歌词延后 = 查询位置左移 ----
        int raw = LyricsRepo.lineAt(ls, 3080);
        int delayed = LyricsRepo.lineAt(ls, 3080 - 150);
        report(raw == 1 && delayed == 0,
                "贴着换行时延后 0.15s 会留在上一句（3080 原是第二句，延后查 2930 落回第一句）",
                raw + "/" + delayed);
        report(LyricsRepo.lineAt(ls, 4900) == LyricsRepo.lineAt(ls, 4900 - 150),
                "句中对时不动行", "1/1");

        System.out.println("SUMMARY lrc " + pass + " " + fail);
        System.out.println("LRC 解析检查：" + pass + " 通过 / " + fail + " 失败");
        if (fail > 0) System.exit(1);
    }

    private static String tag(long v) {
        return String.valueOf(v);
    }

    private static void report(boolean ok, String name, String got) {
        if (ok) {
            pass++;
            System.out.println("PASS  " + name + "  [" + got + "]");
        } else {
            fail++;
            System.out.println("FAIL  " + name + "  实际 " + got);
        }
    }
}
