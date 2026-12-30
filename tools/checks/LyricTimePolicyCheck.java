import cn.aomcarfiled.data.LyricTimePolicy;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/** m362：歌词时间轴稳定 b(stretch) + c(位置持久化) 的纯逻辑回归。 */
public final class LyricTimePolicyCheck {
    private static int passed, failed;

    private static void check(String name, boolean ok) {
        if (ok) { passed++; System.out.println("PASS " + name); }
        else { failed++; System.out.println("FAIL " + name); }
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) < 1e-9;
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
        // b: stretchRatio 边界
        check("不到30s不可信不拉伸",
                near(LyricTimePolicy.stretchRatio(20000, 25000), 1.0)
                        && near(LyricTimePolicy.stretchRatio(0, 180000), 1.0));
        check("差异小于1%不值得动",
                near(LyricTimePolicy.stretchRatio(180000, 181000), 1.0));
        check("变速版按比例拉伸（歌词短、歌曲长，1.15 在±18%内）",
                near(LyricTimePolicy.stretchRatio(156000, 180000), 180000.0 / 156000.0));
        check("超±18%视为时长不可信不拉伸",
                near(LyricTimePolicy.stretchRatio(100000, 180000), 1.0)
                        && near(LyricTimePolicy.stretchRatio(200000, 150000), 1.0));
        // b: 有真实位置就不动，没位置才拉伸
        check("有真实位置时原样返回",
                LyricTimePolicy.effectivePosition(true, 50000, 156000, 180000) == 50000);
        check("无真实位置且可信才拉伸",
                LyricTimePolicy.effectivePosition(false, 50000, 156000, 180000) == 57692);
        check("无真实位置但不可信也不拉伸",
                LyricTimePolicy.effectivePosition(false, 50000, 100000, 180000) == 50000);

        // c: 编解码往返
        String enc = LyricTimePolicy.encodePos("夜曲|周杰伦|210000", 62000, 1700000000000L, true);
        LyricTimePolicy.Pos dec = LyricTimePolicy.decodePos(enc);
        check("位置快照编解码往返",
                dec != null && "夜曲|周杰伦|210000".equals(dec.key)
                        && dec.position == 62000 && dec.at == 1700000000000L
                        && dec.wasPlaying);
        check("暂停态编解码",
                LyricTimePolicy.decodePos(
                        LyricTimePolicy.encodePos("k", 100, 200, false)).wasPlaying == false);
        check("乱码/空串/字段不足返回null",
                LyricTimePolicy.decodePos(null) == null
                        && LyricTimePolicy.decodePos("") == null
                        && LyricTimePolicy.decodePos("a\u0001b") == null
                        && LyricTimePolicy.decodePos("k\u0001x\u0001y\u0001z\u0001w") == null);

        // c: 恢复推算
        LyricTimePolicy.Pos p = new LyricTimePolicy.Pos("歌|歌手", 60000, 1000000L, true);
        check("当时在播补上间隔时间",
                LyricTimePolicy.restorePos(p, "歌|歌手", 1005000L, 210000) == 65000);
        LyricTimePolicy.Pos paused = new LyricTimePolicy.Pos("歌|歌手", 60000, 1000000L, false);
        check("当时暂停不补时间",
                LyricTimePolicy.restorePos(paused, "歌|歌手", 1005000L, 210000) == 60000);
        check("歌不对/太老/推过头不可用",
                LyricTimePolicy.restorePos(p, "别的歌|歌手", 1005000L, 210000) == -1
                        && LyricTimePolicy.restorePos(p, "歌|歌手", 1000000L + 31L * 60000L, 210000) == -1
                        && LyricTimePolicy.restorePos(p, "歌|歌手", 1005000L, 40000) == 60000);

        // 接入确实存在
        String widget = src("app/src/main/java/cn/aomcarfiled/widget/LyricWidget.java");
        String repo = src("app/src/main/java/cn/aomcarfiled/data/LyricsRepo.java");
        String bridge = src("app/src/main/java/cn/aomcarfiled/data/MediaBridge.java");
        check("LyricWidget 接入 stretch 与恢复位置",
                widget.contains("LyricTimePolicy.effectivePosition")
                        && widget.contains("LyricsRepo.restoredPosition"));
        check("LyricsRepo 读恢复且用户手动对时后失效",
                repo.contains("tryRestorePosition")
                        && repo.contains("sRestoredPos = -1"));
        check("MediaBridge 真实位置节流落盘",
                bridge.contains("maybeSaveLyricPosition")
                        && bridge.contains("sLastLyricPosSave < 5000L"));

        /*
         * m592（用户「歌词过大乱码」→ 实测根因是偏好文件被写坏）：
         * 老编码把 '\u0001' 当分隔符落进 XML，SharedPreferences 写成 &#1;，
         * XML 1.0 连转义引用都不允许 → 下次解析失败、整份偏好重建为空表。
         *
         * 断言三件事：
         *   ① 新编码出来的字符串**不含任何 XML 非法字符**（0x00~0x1F 除 tab/LF/CR）；
         *   ② 旧格式（\u0001 分隔）仍能解出来，老数据不至于直接作废；
         *   ③ Application 启动时会把坏文件里 &#N; 这类引用与原始控制字符剔掉。
         */
        StringBuilder lrcEnc = new StringBuilder(LyricTimePolicy.encodePos("歌|歌手", 12345, 999, true));
        boolean xmlClean = true;
        for (int i = 0; i < lrcEnc.length(); i++) {
            char ch = lrcEnc.charAt(i);
            if (ch < 0x20 && ch != '\t' && ch != '\n' && ch != '\r') xmlClean = false;
        }
        check("m592 · 位置快照编码不含 XML 非法字符（根因：\u0001 → &#1; 让整份偏好被丢弃）",
                xmlClean && lrcEnc.indexOf("\u0001") < 0 && lrcEnc.indexOf(String.valueOf(LyricTimePolicy.SEP)) > 0);
        LyricTimePolicy.Pos legacy = LyricTimePolicy.decodePos("歌|歌手\u000112345\u0001999\u00011");
        check("m592 · 旧 \u0001 分隔的位置快照仍可解",
                legacy != null && "歌|歌手".equals(legacy.key) && legacy.position == 12345
                        && legacy.at == 999 && legacy.wasPlaying);
        LyricTimePolicy.Pos jsonish = LyricTimePolicy.decodePos(lrcEnc.toString());
        check("m592 · 新格式往返一致",
                jsonish != null && jsonish.position == 12345 && jsonish.at == 999 && jsonish.wasPlaying);

        String heal = src("app/src/main/java/cn/aomcarfiled/data/PrefsFileHeal.java");
        String app = src("app/src/main/java/cn/aomcarfiled/AppDisplay.java");
        String healOut = cn.aomcarfiled.data.PrefsFileHeal.stripIllegal(
                "<map><string name=\"x\">a&#1;b&#11;c&#9;d&#65;</string></map>");
        check("m592 · 坏偏好抢救：剔非法引用、保留合法实体与 tab",
                heal.contains("public static boolean heal(")
                        && app.contains("PrefsFileHeal.heal(")
                        && healOut.equals("<map><string name=\"x\">abc&#9;d&#65;</string></map>"));

        System.out.println("SUMMARY lyric_time_policy " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }
}
