import cn.aomcarfiled.data.NotificationTextPolicy;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/** m361：通知文本解析工程 P2 ①~④ —— 占位过滤、splitSong、车机倒装、连接时两轮遍历。 */
public final class NotificationTextPolicyCheck {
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
        // ② 占位文案/App 名：整条 App 名算占位，带歌名不算
        check("占位：空串/null 算占位",
                NotificationTextPolicy.isPlaceholder(null)
                        && NotificationTextPolicy.isPlaceholder("")
                        && NotificationTextPolicy.isPlaceholder("   "));
        check("占位：含正在播放/点击进入子串",
                NotificationTextPolicy.isPlaceholder("网易云音乐正在播放")
                        && NotificationTextPolicy.isPlaceholder("点击进入播放器"));
        check("占位：整条 App 名算占位",
                NotificationTextPolicy.isPlaceholder("QQ音乐")
                        && NotificationTextPolicy.isPlaceholder("网易云音乐")
                        && NotificationTextPolicy.isPlaceholder("蓝牙音乐"));
        check("占位：带歌名不误杀",
                !NotificationTextPolicy.isPlaceholder("夜曲 - 周杰伦")
                        && !NotificationTextPolicy.isPlaceholder("QQ音乐-夜曲"));

        // ④ splitSong：规范分隔符、全角竖线、无空格连字符的保守条件
        String[] s1 = NotificationTextPolicy.splitSong("周杰伦 - 夜曲");
        check("拆歌：规范空格分隔符",
                s1 != null && "周杰伦".equals(s1[0]) && "夜曲".equals(s1[1]));
        String[] s2 = NotificationTextPolicy.splitSong("夜曲｜周杰伦");
        check("拆歌：全角竖线分隔符",
                s2 != null && "夜曲".equals(s2[0]) && "周杰伦".equals(s2[1]));
        check("拆歌：英文歌名自带连字符不误伤",
                NotificationTextPolicy.splitSong("Shoot-Out") == null);
        String[] s3 = NotificationTextPolicy.splitSong("周杰伦&林俊杰 - 夜曲");
        check("拆歌：左边像歌手串的无空格连字符也拆",
                s3 != null && "周杰伦&林俊杰".equals(s3[0]) && "夜曲".equals(s3[1]));

        // ③ artistFirst：车机版包名特征
        check("车机倒装包名识别",
                NotificationTextPolicy.artistFirst("com.kugou.android.auto")
                        && NotificationTextPolicy.artistFirst("com.xxx.car")
                        && !NotificationTextPolicy.artistFirst("com.qq.music"));

        // ③ 倒装对账三种情形
        String[] r1 = NotificationTextPolicy.reconcile("周杰伦 - 夜曲", "夜曲", "com.qq.music");
        check("对账：第二行等于右半边判为歌手在前",
                r1 != null && "夜曲".equals(r1[0]) && "周杰伦".equals(r1[1]));
        String[] r2 = NotificationTextPolicy.reconcile("夜曲 - 周杰伦", null, "com.qq.music");
        check("对账：普通包单行按歌名-歌手",
                r2 != null && "夜曲".equals(r2[0]) && "周杰伦".equals(r2[1]));
        String[] r3 = NotificationTextPolicy.reconcile("周杰伦 - 夜曲", null, "com.kugou.android.auto");
        check("对账：车机包单行倒过来读",
                r3 != null && "夜曲".equals(r3[0]) && "周杰伦".equals(r3[1]));
        check("对账：占位/无可拆分隔符返回null",
                NotificationTextPolicy.reconcile("正在播放", "夜曲", "com.qq.music") == null
                        && NotificationTextPolicy.reconcile("夜曲", null, "com.qq.music") == null);

        // ① 连接时两轮遍历：普通先行、transport 收尾盖住占位
        String listener = src("app/src/main/java/cn/aomcarfiled/svc/LyricNotificationListener.java");
        check("onListenerConnected 补两轮遍历",
                listener.contains("getActiveNotifications()")
                        && listener.contains("pass < 2")
                        && listener.contains("\"transport\".equals"));
        // ②③ 通知文本确实接进策略，而不是只建了类没用
        check("通知文本接入占位过滤与倒装对账",
                listener.contains("NotificationTextPolicy.isPlaceholder")
                        && listener.contains("NotificationTextPolicy.reconcile"));

        System.out.println("SUMMARY notification_text_policy " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }
}
