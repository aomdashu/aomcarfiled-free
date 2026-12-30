package cn.aomcarfiled.data;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.zip.Inflater;

/**
 * 本地歌词缓存扫描（m364，移植参考件 P4）。
 *
 * 为什么需要：在线歌词要联网，车机进隧道/无 SIM 时一首都取不到；而各播放器
 * 早就把歌词缓存在本地了。扫它们的缓存目录是"离线零延迟"的取词通道。
 *
 * 只做只读扫描，不写、不删任何播放器文件；读失败/格式不对一律跳过，
 * 绝不让第三方缓存目录把桌面拖崩（2G 车机红线）。匹配规则在 LocalLrcPolicy，
 * 这里只负责目录遍历与 .lrcx 解码。
 */
public final class LocalLrcScanner {

    private LocalLrcScanner() {}

    /** 酷我专有缓存目录（最规整，优先扫）。 */
    private static String[] kuwoDirs(String root) {
        return new String[]{
                root + "/kwmusiccar/Cache/CacheMgr/LYRICS_CACHE",
                root + "/Android/data/cn.kuwo.kwmusiccar/cache/CacheMgr/LYRICS_CACHE",
                root + "/Android/data/cn.kuwo.kwmusiccas/cache/CacheMgr/LYRICS_CACHE",
                root + "/Android/data/cn.kuwo.kwmusicauto/cache/CacheMgr/LYRICS_CACHE",
                root + "/Android/data/cn.kuwo.player/cache/CacheMgr/LYRICS_CACHE",
                root + "/kwmusic/Cache/CacheMgr/LYRICS_CACHE",
                root + "/kwmusiccar/Lyrics",
        };
    }

    /** 其它播放器的包名 + 常见歌词子目录。 */
    private static final String[] PKGS = {
            "com.netease.cloudmusic.iot", "com.netease.cloudmusic",
            "com.tencent.qqmusiccar", "com.tencent.qqmusic",
            "com.luna.music", "com.luna.music.car",
            "com.lingyin.yinyue",
            "com.kugou.android.auto", "com.kugou.android.lite", "com.kugou.android",
    };
    private static final String[] SUBS = {
            "files/lyric", "files/lyrics", "cache/lyric", "cache/lyrics",
            "files", "cache", "Lyrics", "lyric",
    };

    /** 目录全集：酷我先、其它按包名×子目录。用 List 避免算长度的溢出坑。 */
    static List<String> allDirs(String root) {
        List<String> out = new ArrayList<String>();
        String[] kuwo = kuwoDirs(root);
        for (int i = 0; i < kuwo.length; i++) out.add(kuwo[i]);
        for (int i = 0; i < PKGS.length; i++) {
            String base = root + "/Android/data/" + PKGS[i] + "/";
            for (int j = 0; j < SUBS.length; j++) out.add(base + SUBS[j]);
            out.add(base);   // 兜底整个包目录
        }
        return out;
    }

    /**
     * m560：先查用户自定义歌词目录（精确命名 歌名.lrc / 歌名-歌手.lrc），
     * 再回落原播放器缓存扫描。customDir 为空/不可读时等价于 {@link #findAny}。
     * 为什么要精确优先：用户手动放的歌词文件名规整，命中快且不会被缓存里的同名歌抢先。
     */
    public static String findAnyWithDir(String root, String title, String artist, String customDir) {
        if (customDir != null && customDir.length() > 0 && title != null && title.length() > 0) {
            try {
                File d = new File(customDir);
                if (d.isDirectory()) {
                    String[] names = LocalLrcPolicy.candidateNames(title, artist);
                    for (int i = 0; i < names.length; i++) {
                        File f = new File(d, names[i]);
                        if (!f.isFile()) continue;
                        String s = read(f);
                        if (LocalLrcPolicy.usableText(s)) return s;
                    }
                }
            } catch (Throwable ignore) {
                // 自定义目录不可读不挡后续扫描
            }
        }
        return findAny(root, title, artist);
    }

    /** 所有播放器一起找；命中返回 LRC 文本，找不到返回 null。 */
    public static String findAny(String root, String title, String artist) {
        if (title == null || title.length() == 0) return null;
        List<String> dirs = allDirs(root);
        for (int i = 0; i < dirs.size(); i++) {
            try {
                File d = new File(dirs.get(i));
                if (!d.isDirectory()) continue;
                String s = scan(d, title, artist, 0);
                if (s != null) return s;
            } catch (Throwable ignore) {
                // 单个目录不可读不影响其它目录
            }
        }
        return null;
    }

    /** 三轮扫描：①文件名含歌名 ②内容 [ti:]/[ar:] ③递归子目录 depth≤3。 */
    private static String scan(File dir, String title, String artist, int depth) {
        if (depth > 3) return null;
        File[] fs = dir.listFiles();
        if (fs == null) return null;
        // 第一轮：文件名命中
        for (int i = 0; i < fs.length; i++) {
            File f = fs[i];
            if (f.isDirectory()) continue;
            if (!LocalLrcPolicy.nameMatches(f.getName(), title)) continue;
            String s = read(f);
            if (LocalLrcPolicy.usableText(s)) return s;
        }
        // 第二轮：hash 文件名，读内容看标签（过大跳过）
        for (int i = 0; i < fs.length; i++) {
            File f = fs[i];
            if (f.isDirectory() || f.length() > LocalLrcPolicy.MAX_FILE_BYTES) continue;
            String s = read(f);
            if (!LocalLrcPolicy.usableText(s)) continue;
            if (LocalLrcPolicy.tagMatches(s, title, artist)) return s;
        }
        // 第三轮：子目录
        for (int i = 0; i < fs.length; i++) {
            if (!fs[i].isDirectory()) continue;
            String s = scan(fs[i], title, artist, depth + 1);
            if (s != null) return s;
        }
        return null;
    }

    /** 按扩展名解码：.lrcx / 酷我 .tmp 走 lrcx，其余按编码探测。 */
    private static String read(File f) {
        try {
            byte[] raw = readAll(f);
            if (raw == null || raw.length == 0) return null;
            String name = f.getName().toLowerCase(java.util.Locale.US);
            if (name.endsWith(".lrcx") || (name.endsWith(".tmp") && raw.length > 0)) {
                String s = decodeLrcx(raw);
                if (s != null) return s;
            }
            return LocalLrcPolicy.clean(LocalLrcPolicy.decodeCharset(raw));
        } catch (Throwable ignore) {
            return null;
        }
    }

    private static byte[] readAll(File f) throws Exception {
        InputStream in = new FileInputStream(f);
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0) bo.write(b, 0, n);
            return bo.toByteArray();
        } finally {
            try { in.close(); } catch (Throwable ignore) {}
        }
    }

    /** .lrcx：zlib inflate → Base64 → XOR "yeelion" → 编码探测。 */
    private static String decodeLrcx(byte[] raw) {
        try {
            byte[] inf = inflate(raw);
            String b64 = new String(inf, "UTF-8").trim();
            byte[] enc;
            try {
                enc = Base64.getDecoder().decode(b64);
            } catch (Throwable t) {
                enc = raw;   // 有些版本没压也没 base64
            }
            byte[] plain = LocalLrcPolicy.xor(enc, "yeelion".getBytes("UTF-8"));
            return LocalLrcPolicy.clean(LocalLrcPolicy.decodeCharset(plain));
        } catch (Throwable t) {
            return null;
        }
    }

    private static byte[] inflate(byte[] in) {
        try {
            Inflater inf = new Inflater();
            inf.setInput(in);
            ByteArrayOutputStream bo = new ByteArrayOutputStream(in.length * 3);
            byte[] b = new byte[8192];
            while (!inf.finished()) {
                int n = inf.inflate(b);
                if (n <= 0) {
                    if (inf.needsInput() || inf.needsDictionary()) break;
                }
                bo.write(b, 0, n);
            }
            inf.end();
            return bo.toByteArray();
        } catch (Throwable t) {
            return in;
        }
    }
}
