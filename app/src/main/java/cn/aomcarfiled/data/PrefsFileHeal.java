package cn.aomcarfiled.data;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * m592：偏好文件的自我抢救（XML 非法字符导致整表被丢弃）。
 *
 * <h3>为什么要这一手</h3>
 *
 * 老版本把歌词位置快照用 {@code '\u0001'} 当分隔符写进偏好，SharedPreferences
 * 落盘时变成 {@code &#1;} —— XML 1.0 里这类控制字符连转义引用都不合法，
 * 下一次解析直接失败，框架把整份偏好当成"坏文件"重建为空表：
 * 用户所有设置（歌词字号、全局字号、昼夜、壁纸模式、卡片布局……）**一次性回默认**。
 * 实测：播一首歌后重启桌面，偏好键从 40+ 掉到 8。
 *
 * <p>根因已在 {@link LyricTimePolicy#encodePos} 修掉（分隔符换成
 * {@code '\u2063'}），但**已经写坏的设备**还得救：框架还没来得及解析，
 * 本类在 Application.onCreate 里把文件读出来、剔掉非法的字符引用与原始控制字符、
 * 原样写回。这样其余键全部保住，用户不用重新配一遍桌面。
 *
 * <p>纯字符串规整 + 一次文件往返，只在启动路径跑一次（几 KB）；
 * 不改文件权限、不动 BOM、解析之外不做任何解释性处理。
 */
public final class PrefsFileHeal {

    private PrefsFileHeal() {}

    /**
     * @return true = 文件确实被改写（说明本来是坏的）
     */
    public static boolean heal(File file) {
        if (file == null || !file.isFile()) return false;
        byte[] raw;
        long len;
        try {
            len = file.length();
            if (len <= 0 || len > 512 * 1024) return false;
            raw = readAll(file);
        } catch (Throwable t) {
            return false;
        }
        String src = new String(raw, StandardCharsets.UTF_8);
        String fixed = stripIllegal(src);
        if (fixed.equals(src)) return false;
        try (OutputStream out = new FileOutputStream(file, false)) {
            out.write(fixed.getBytes(StandardCharsets.UTF_8));
        } catch (Throwable t) {
            return false;
        }
        return true;
    }

    /** 剔掉 XML 1.0 不允许的字符：字符引用形式 {@code &#1;} 与原始控制字符。 */
    public static String stripIllegal(String s) {
        if (s == null || s.length() == 0) return s;
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '&' && i + 3 < s.length() && s.charAt(i + 1) == '#') {
                int j = i + 2;
                int val = 0;
                int digits = 0;
                while (j < s.length() && digits < 7) {
                    char d = s.charAt(j);
                    if (d >= '0' && d <= '9') val = val * 10 + (d - '0');
                    else break;
                    j++;
                    digits++;
                }
                if (digits > 0 && j < s.length() && s.charAt(j) == ';'
                        && bad(val)) {
                    i = j;             // 整段引用丢掉
                    continue;
                }
            }
            if (ch < 0x20 && ch != '\t' && ch != '\n' && ch != '\r') continue;
            sb.append(ch);
        }
        return sb.toString();
    }

    /** XML 1.0 允许的：0x9 / 0xA / 0xD 以及 >= 0x20；其余控制字符一律非法。 */
    private static boolean bad(int v) {
        return v < 0x20 && v != 0x09 && v != 0x0A && v != 0x0D;
    }

    private static byte[] readAll(File f) throws java.io.IOException {
        try (InputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[(int) f.length()];
            int off = 0;
            while (off < buf.length) {
                int n = in.read(buf, off, buf.length - off);
                if (n <= 0) break;
                off += n;
            }
            if (off == buf.length) return buf;
            byte[] out = new byte[off];
            System.arraycopy(buf, 0, out, 0, off);
            return out;
        }
    }
}
