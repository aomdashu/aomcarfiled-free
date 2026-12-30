package cn.aomcarfiled.data;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;

/**
 * 网络响应体的有界读取（m243）。
 *
 * 为什么必须有这个类：车机只有 2G 内存，歌词/天气/城市反查这些接口都是第三方、
 * 非官方端点，异常时可能吐回整页 HTML 而不是几 KB 的 JSON。原先几处都是
 * ByteArrayOutputStream 无限读，读完再 new String 又拷一遍，峰值内存约为响应体的
 * 三倍 —— 一次异常响应就足以把桌面拖死。这里把"读时计数、超限立刻掐断"收成一处，
 * 所有网络读取都走它，以后新接口自动带上上限。
 *
 * 纯 Java、无 Android 依赖、不进 onDraw；方法都是静态的，一次调用一个 ByteArrayOutputStream，
 * 开销只在网络路径上，不在绘制热路径。
 */
public final class HttpBody {

    private HttpBody() {
    }

    /**
     * Content-Length 快速预检。chunked 传输时服务端不带这个头（返回 -1），
     * 此时返回 false，靠 readBytes/readText 的读时计数兜底 —— 所以预检只是第一道闸，
     * 不能只依赖它，服务端也能谎报长度。
     */
    public static boolean oversized(HttpURLConnection c, int maxBytes) {
        int len = c.getContentLength();
        return len > maxBytes;
    }

    /** 读文本，超 maxBytes 立即抛 IOException 终止，不把整个响应体吃进来。 */
    public static String readText(InputStream in, int maxBytes) throws IOException {
        return new String(readBytes(in, maxBytes), StandardCharsets.UTF_8);
    }

    /**
     * 读字节，超 maxBytes 立即抛 IOException。
     * 缓冲区按 min(maxBytes, 8192) 预分配：小响应不必反复扩容，
     * 大上限也不会一上来就占 3MB。
     */
    public static byte[] readBytes(InputStream in, int maxBytes) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream(Math.min(maxBytes, 8192));
        byte[] buf = new byte[8192];
        int total = 0;
        int n;
        while ((n = in.read(buf)) > 0) {
            total += n;
            if (total > maxBytes) {
                throw new IOException("http body exceeds " + maxBytes + " bytes");
            }
            bo.write(buf, 0, n);
        }
        return bo.toByteArray();
    }
}
