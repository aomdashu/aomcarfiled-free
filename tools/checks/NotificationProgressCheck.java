import cn.aomcarfiled.data.NotificationProgressPolicy;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/** m367：P2⑤ 通知进度读取——单位换算纯规则可离线断言。 */
public final class NotificationProgressCheck {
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
        // 单位猜测
        long[] ms = NotificationProgressPolicy.toMillis(62000, 210000, -1);
        check("max≥3000 当毫秒", ms != null && ms[0] == 62000 && ms[1] == 210000);
        long[] sec = NotificationProgressPolicy.toMillis(62, 210, -1);
        check("max≥60 当秒", sec != null && sec[0] == 62000 && sec[1] == 210000);
        // max=100 会先落入≥60 的秒档（与参考件顺序一致）；百分比档要 max<60
        long[] pct = NotificationProgressPolicy.toMillis(30, 50, 200000);
        check("max<60 且有整首时长当百分比",
                pct != null && pct[0] == 120000 && pct[1] == 200000);
        check("max<60 但无时长换算不了",
                NotificationProgressPolicy.toMillis(30, 50, -1) == null);
        check("负数/零值返回 null",
                NotificationProgressPolicy.toMillis(-1, 100, -1) == null
                        && NotificationProgressPolicy.toMillis(10, 0, -1) == null);

        // 新鲜度 + sanity
        check("15s 内新鲜",
                NotificationProgressPolicy.fresh(100000, 110000)
                        && !NotificationProgressPolicy.fresh(100000, 116000)
                        && !NotificationProgressPolicy.fresh(0, 100000));
        check("sanity 挡住野值",
                NotificationProgressPolicy.sane(ms)
                        && !NotificationProgressPolicy.sane(new long[]{300000, 210000})
                        && !NotificationProgressPolicy.sane(new long[]{1, 0})
                        && !NotificationProgressPolicy.sane(null));

        // 接入存在
        String listener = src("app/src/main/java/cn/aomcarfiled/svc/LyricNotificationListener.java");
        String bridge = src("app/src/main/java/cn/aomcarfiled/data/MediaBridge.java");
        check("通知读取 android.progress/progressMax 并做单位换算",
                listener.contains("android.progress")
                        && listener.contains("NotificationProgressPolicy.toMillis")
                        && listener.contains("notificationPosition"));
        check("MediaSession 缺位置时用通知兜底",
                bridge.contains("LyricNotificationListener.notificationPosition(next.pkg)"));

        System.out.println("SUMMARY notification_progress " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }
}
