import cn.aomcarfiled.data.LyricMetaPolicy;
import cn.aomcarfiled.data.LyricsRepo;

import java.util.List;

/** m656：歌词源开头「歌名/歌手」元数据行过滤 + 通知歌词同口径。 */
public final class LyricMetaPolicyCheck {
    private static int passed, failed;

    public static void main(String[] args) {
        check(LyricMetaPolicy.isSongMeta("歌名", "歌名", "歌手"), "单独歌名整行判为元数据");
        check(LyricMetaPolicy.isSongMeta("歌手", "歌名", "歌手"), "单独歌手整行判为元数据");
        check(LyricMetaPolicy.isSongMeta("歌名 - 歌手", "歌名", "歌手"), "歌名-歌手组合判为元数据");
        check(LyricMetaPolicy.isSongMeta("歌手 - 歌名", "歌名", "歌手"), "歌手-歌名组合判为元数据");
        check(LyricMetaPolicy.isSongMeta("《歌名》", "歌名", "歌手"), "书名号包歌名判为元数据");
        check(LyricMetaPolicy.isSongMeta("歌名 (Live)", "歌名 (Live)", "歌手"), "带括号说明的歌名整行匹配");
        check(LyricMetaPolicy.isSongMeta("歌名", "歌名 (Live)", "歌手"), "歌名去掉括号说明后仍匹配");
        check(!LyricMetaPolicy.isSongMeta("我想念歌手唱过的歌", "歌名", "歌手"),
                "包含歌手名的真正歌词不误删");
        check(!LyricMetaPolicy.isSongMeta("歌名后面还有一句歌词", "歌名", "歌手"),
                "包含歌名的真正歌词不误删");

        List<LyricsRepo.Line> lines = LyricsRepo.parseLrc(
                "[00:00.00]歌名 - 歌手\n[00:00.50]《歌名》\n[00:01.00]第一句真正歌词\n[00:02.00]歌名\n");
        List<LyricsRepo.Line> out = LyricMetaPolicy.stripLeadingMeta(lines, "歌名", "歌手");
        check(out.size() == 2, "只删开头连续元数据行，正文保留（2 条）");
        check(out.get(0).s.equals("第一句真正歌词") && out.get(1).s.equals("歌名"),
                "正文里恰好等于歌名的副歌句保留");
        check(out.get(0).t == 1000L, "过滤后时间戳不变");

        List<LyricsRepo.Line> onlyMeta = LyricsRepo.parseLrc("[00:00]歌名\n[00:01]歌手\n");
        check(LyricMetaPolicy.stripLeadingMeta(onlyMeta, "歌名", "歌手").isEmpty(),
                "整首只有元数据行时过滤为空（按没词处理）");

        List<LyricsRepo.Line> unchanged = LyricsRepo.parseLrc("[00:01]第一句\n");
        check(LyricMetaPolicy.stripLeadingMeta(unchanged, "歌名", "歌手") == unchanged,
                "开头不是元数据时原列表返回、不复制");
        check(LyricMetaPolicy.stripLeadingMeta(null, "歌名", "歌手") == null,
                "空列表安全降级");
        check(LyricMetaPolicy.normalize(" Song - 歌手（Live） ").equals("song歌手live"),
                "归一化去掉空格/标点/括号并转小写");

        System.out.println("SUMMARY lyricmetapolicy " + passed + " " + failed);
        if (failed != 0) System.exit(1);
    }

    private static void check(boolean ok, String label) {
        if (ok) passed++; else failed++;
        System.out.println((ok ? "PASS " : "FAIL ") + label);
    }
}
