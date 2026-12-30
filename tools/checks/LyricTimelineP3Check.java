import cn.aomcarfiled.data.LyricTimePolicy;
import cn.aomcarfiled.data.LyricsRepo;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

/** m365：P3 原文剩余 5 项——seek保护/骗人检测/暂停冻结/滞回/LRC增强。 */
public final class LyricTimelineP3Check {
    private static int passed, failed;

    private static void check(String name, boolean ok) {
        if (ok) { passed++; System.out.println("PASS " + name); }
        else { failed++; System.out.println("FAIL " + name); }
    }

    private static String src(String rel) {
        try {
            Path p = Paths.get(rel);
            return new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
        } catch (Throwable t) {
            return "";
        }
    }

    public static void main(String[] args) {
        // ① seek 后 10s 保护
        check("seek 保护期常量 10s", LyricTimePolicy.SEEK_GUARD_MS == 10000L);
        check("保护期内旧位置被忽略",
                LyricTimePolicy.ignoreSeekStale(5000L, 10000L, 1000L, 50000L));
        check("保护期内已接近目标不忽略",
                !LyricTimePolicy.ignoreSeekStale(5000L, 10000L, 49000L, 50000L));
        check("保护期过后不忽略",
                !LyricTimePolicy.ignoreSeekStale(11000L, 10000L, 1000L, 50000L));

        // ② 骗人检测：连续 4 次同位置
        check("连续同值计数",
                LyricTimePolicy.stalePosCount(0, 0, 3, 4) == 4
                        && LyricTimePolicy.stalePosCount(0, -1, 0, 4) == 0
                        && LyricTimePolicy.stalePosCount(100, 0, 3, 4) == 0);
        check("达到阈值转自由计时",
                LyricTimePolicy.shouldEnterFreeRun(4, 4)
                        && !LyricTimePolicy.shouldEnterFreeRun(3, 4));

        // ③ 外推钳制 + 暂停冻结
        check("外推超过歌长钳到歌长",
                LyricTimePolicy.clampPosition(250000, 210000) == 210000);
        check("负数/歌长未知",
                LyricTimePolicy.clampPosition(-1, 210000) == 0
                        && LyricTimePolicy.clampPosition(250000, 0) == 250000);
        String mb = src("app/src/main/java/cn/aomcarfiled/data/MediaBridge.java");
        check("MediaBridge 暂停冻结 + 自由计时 + seek保护接入",
                mb.contains("if (!s.playing) return s.position;   // m365：暂停冻结")
                        && mb.contains("sFreeRun")
                        && mb.contains("sSeekGuardUntil = System.currentTimeMillis()")
                        && mb.contains("guardLyricPosition(next)"));

        // ④ 行切换滞回 1.2s
        /* m595：用户「比歌慢 1s」→ 滞回 1.2s 太狠，每句最多被压 1.2s，改成 250ms。 */
        check("m595 换句滞回收到 250ms（原 1.2s 会把密集段落全压住）",
                LyricTimePolicy.LINE_SWITCH_MIN_MS == 250L);
        check("相邻行 <1.2s 保持上一句",
                LyricTimePolicy.keepPreviousLine(true, 5000L, 4000L, 1200L));
        check("≥1.2s 允许切",
                !LyricTimePolicy.keepPreviousLine(true, 5300L, 4000L, 1200L));
        check("没有上一句时不滞回",
                !LyricTimePolicy.keepPreviousLine(false, 5000L, 4000L, 1200L));
        String lr = src("app/src/main/java/cn/aomcarfiled/data/LyricsRepo.java");
        String lw = src("app/src/main/java/cn/aomcarfiled/widget/LyricWidget.java");
        String gv = src("app/src/main/java/cn/aomcarfiled/garden/GardenView.java");
        check("两处消费点都走滞回 + 换歌重置",
                lw.contains("LyricsRepo.lineAtStable(")
                        && gv.contains("LyricsRepo.lineAtStable(")
                        && lr.contains("resetLineHysteresis()"));

        // ⑤ LRC 增强：offset / 酷我格式 / 小数位 / 制作信息 / 对唱
        List<LyricsRepo.Line> withOff = LyricsRepo.parseLrc(
                "[offset:+500]\n[00:01.00]第一句");
        check("LRC offset 文件偏移生效",
                withOff.size() == 1 && withOff.get(0).t == 1500L);
        List<LyricsRepo.Line> kuwo = LyricsRepo.parseLrc("[12345,678]酷我歌词");
        check("LRC 酷我 [ms,xx] 格式",
                kuwo.size() == 1 && kuwo.get(0).t == 12345L
                        && "酷我歌词".equals(kuwo.get(0).s));
        List<LyricsRepo.Line> frac = LyricsRepo.parseLrc(
                "[00:01.1]一\n[00:02.12]二\n[00:03.123]三");
        check("LRC 小数位 1/2/3 位 ×100/×10/×1",
                frac.size() == 3 && frac.get(0).t == 1100L
                        && frac.get(1).t == 2120L && frac.get(2).t == 3123L);
        List<LyricsRepo.Line> roles = LyricsRepo.parseLrc(
                "[00:01.00]男：我爱你\n[00:02.00]女：我也爱你\n[00:03.00]作词：张三");
        check("LRC 保留对唱、过滤制作信息",
                roles.size() == 2 && roles.get(0).s.startsWith("男：")
                        && roles.get(1).s.startsWith("女："));

        System.out.println("SUMMARY lyric_timeline_p3 " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }
}
