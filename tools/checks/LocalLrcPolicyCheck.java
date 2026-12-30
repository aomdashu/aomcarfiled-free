import cn.aomcarfiled.data.LocalLrcPolicy;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/** m364：P4 本地歌词缓存扫描——纯策略规则可离线断言。 */
public final class LocalLrcPolicyCheck {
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
        // 归一化：大小写/空格/连字符/下划线/全角括号
        check("norm 归一化",
                "夜曲周杰伦".equals(LocalLrcPolicy.norm(" 夜曲 - 周杰伦_"))
                        && "a(b)".equals(LocalLrcPolicy.norm("A（B）")));
        // 第一轮文件名命中
        check("文件名含歌名命中",
                LocalLrcPolicy.nameMatches("周杰伦 - 夜曲.lrc", "夜曲")
                        && !LocalLrcPolicy.nameMatches("晴天.lrc", "夜曲")
                        && !LocalLrcPolicy.nameMatches("夜曲.lrc", ""));
        // 第二轮标签命中
        String lrc = "[ti:夜曲][ar:周杰伦]\n[00:01.00]一群嗜血的蚂蚁";
        check("[ti:]/[ar:] 标签提取",
                "夜曲".equals(LocalLrcPolicy.tag(lrc, "[ti:"))
                        && "周杰伦".equals(LocalLrcPolicy.tag(lrc, "[ar:")));
        check("内容标签命中歌名+歌手",
                LocalLrcPolicy.tagMatches(lrc, "夜曲", "周杰伦")
                        && LocalLrcPolicy.tagMatches(lrc, "夜曲", "")
                        && !LocalLrcPolicy.tagMatches(lrc, "夜曲", "林俊杰"));
        check("标签互相包含也算命中",
                LocalLrcPolicy.tagMatches("[ti:夜曲（现场版）]", "夜曲", ""));

        // 酷我时间戳清洗
        check("酷我 [1234,567] → 标准 mm:ss.xx",
                LocalLrcPolicy.clean("[1234,567]hello").startsWith("[00:01.23]")
                        && LocalLrcPolicy.clean("[<[1234,567>]]hi").startsWith("[00:01.23]"));
        check("清洗不影响标准 LRC",
                LocalLrcPolicy.clean("[00:01.23]词").equals("[00:01.23]词"));
        // 编码探测
        String utf8 = "歌词中文";
        check("UTF-8 无 BOM 识别",
                utf8.equals(LocalLrcPolicy.decodeCharset(utf8.getBytes(StandardCharsets.UTF_8))));
        byte[] bom = new byte[]{ (byte)0xef, (byte)0xbb, (byte)0xbf };
        byte[] withBom = new byte[bom.length + utf8.getBytes(StandardCharsets.UTF_8).length];
        System.arraycopy(bom, 0, withBom, 0, 3);
        System.arraycopy(utf8.getBytes(StandardCharsets.UTF_8), 0, withBom, 3, utf8.length() * 3);
        check("UTF-8 BOM 去掉",
                utf8.equals(LocalLrcPolicy.decodeCharset(withBom)));
        // XOR
        byte[] plain = "abc".getBytes(StandardCharsets.UTF_8);
        byte[] key = "yeelion".getBytes(StandardCharsets.UTF_8);
        check("XOR 编解码可逆",
                "abc".equals(new String(LocalLrcPolicy.xor(
                        LocalLrcPolicy.xor(plain, key), key), StandardCharsets.UTF_8)));
        // 长度门槛
        check("歌词长度门槛",
                !LocalLrcPolicy.usableText("短")
                        && LocalLrcPolicy.usableText("这是一段足够长的歌词正文内容肯定超过二十个字了吧")
                        && LocalLrcPolicy.MAX_FILE_BYTES == 512 * 1024);

        // 接入确实存在
        String repo = src("app/src/main/java/cn/aomcarfiled/data/LyricsRepo.java");
        String scan = src("app/src/main/java/cn/aomcarfiled/data/LocalLrcScanner.java");
        check("LyricsRepo 在线前先扫本地缓存",
                repo.contains("LocalLrcScanner.findAny")
                        && repo.contains("S.sourceLabel = \"本地缓存\""));
        check("扫描器三轮 + lrcx 解码",
                scan.contains("depth > 3")
                        && scan.contains("decodeLrcx")
                        && scan.contains("Base64.getDecoder()"));

        // m560：自定义歌词目录的精确命名候选（歌名.lrc / 歌名-歌手.lrc）。
        String[] c1 = LocalLrcPolicy.candidateNames("夜曲", "周杰伦");
        check("m560 歌名+歌手产出两个候选",
                c1.length == 2 && "夜曲.lrc".equals(c1[0]) && "夜曲-周杰伦.lrc".equals(c1[1]));
        String[] c2 = LocalLrcPolicy.candidateNames("夜曲", "");
        check("m560 无歌手只产出一个候选且无脏名",
                c2.length == 1 && "夜曲.lrc".equals(c2[0]) && !c2[0].contains("-."));
        check("m560 空歌名不产候选", LocalLrcPolicy.candidateNames("", "周杰伦").length == 0);

        System.out.println("SUMMARY local_lrc_policy " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }
}
