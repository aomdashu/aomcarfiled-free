import cn.aomcarfiled.data.MediaSourcePolicy;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * m111：音乐卡「关联应用」参与会话挑选的判据 + 粒子开关源码门禁。
 *
 * 用户报的问题：设置里把音乐卡关联成酷我，桌面卡仍显示/控制网易云。
 * 这里把三条口径钉死：关联有会话就只认它、关联没会话不回落、未关联才自动挑。
 */
public class MediaSourcePolicyCheck {
    private static int passed, failed;

    private static void ok(String name, boolean cond) {
        ok(name, cond, null);
    }

    private static void ok(String name, boolean cond, String detail) {
        if (cond) {
            passed++;
            System.out.println("  ok  " + name + (detail == null ? "" : "  [" + detail + "]"));
        } else {
            failed++;
            System.out.println("  FAIL " + name + (detail == null ? "" : "  [" + detail + "]"));
        }
    }

    private static String src(String rel) {
        try {
            return new String(Files.readAllBytes(Paths.get(rel)), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    private static int bound(String bound, String[] pkgs, boolean installed) {
        return MediaSourcePolicy.boundIndex(bound, pkgs, installed);
    }

    public static void main(String[] args) {
        String[] two = {"com.netease.cloudmusic.iot", "cn.kuwo.kwmusiccar"};
        String[] single = {"cn.kuwo.kwmusiccar"};

        ok("常量：AUTO=-1 / NO_SESSION=-2",
                MediaSourcePolicy.AUTO == -1 && MediaSourcePolicy.NO_SESSION == -2);

        // ---- 关联值归一 ----
        ok("normalize(null) 为空", "".equals(MediaSourcePolicy.normalize(null)));
        ok("normalize 去两侧空白", "a.b".equals(MediaSourcePolicy.normalize("  a.b  ")));
        ok("只有空白的关联视为未关联", bound("   ", two, true) == MediaSourcePolicy.AUTO);

        // ---- 关联优先 ----
        ok("关联命中首个会话", bound("com.netease.cloudmusic.iot", two, true) == 0);
        ok("关联命中末个会话", bound("cn.kuwo.kwmusiccar", two, true) == 1);
        ok("同包多会话时取最后注册的一个",
                bound("cn.kuwo.kwmusiccar",
                        new String[]{"cn.kuwo.kwmusiccar", "cn.kuwo.kwmusiccar"}, true) == 1,
                "倒序命中");

        // ---- 用户场景：绑定酷我，但网易云正在播 ----
        boolean[] playing = {true, false};
        int at = bound("cn.kuwo.kwmusiccar", two, true);
        ok("绑定酷我时即使网易云在播也选酷我（核心修复）",
                at == 1 && playing[0] && !playing[1],
                "选中 " + two[Math.max(at, 0)] + "，playing=" + playing[Math.max(at, 0)]);
        // ---- 反向：绑定网易云，网易云在播 / 酷我暂停 ----
        int at2 = bound("com.netease.cloudmusic.iot", two, true);
        ok("绑定网易云时选中网易云（不受酷我会话影响）",
                at2 == 0 && playing[0] && !playing[1],
                "选中 " + two[Math.max(at2, 0)]);

        // ---- 不回落 ----
        ok("关联未命中会话 → NO_SESSION（不是 AUTO）",
                bound("com.example.ghost", two, true) == MediaSourcePolicy.NO_SESSION);
        ok("NO_SESSION 表示「等关联应用启动」",
                MediaSourcePolicy.waitingForBound(MediaSourcePolicy.NO_SESSION));
        ok("AUTO 不表示在等关联应用",
                !MediaSourcePolicy.waitingForBound(MediaSourcePolicy.AUTO));
        ok("NO_SESSION 与命中下标可区分",
                MediaSourcePolicy.NO_SESSION < 0 && MediaSourcePolicy.AUTO < 0
                        && MediaSourcePolicy.NO_SESSION != MediaSourcePolicy.AUTO);
        ok("只有单会话且不匹配时也不回落",
                bound("com.netease.cloudmusic.iot", single, true) == MediaSourcePolicy.NO_SESSION);

        // ---- 未关联 / 已卸载 → 自动挑选 ----
        ok("未关联走 AUTO", bound("", two, true) == MediaSourcePolicy.AUTO);
        ok("未关联（null）走 AUTO", bound(null, two, true) == MediaSourcePolicy.AUTO);
        ok("关联的应用已卸载走 AUTO，不把卡片钉死在未在播放",
                bound("cn.kuwo.kwmusiccar", two, false) == MediaSourcePolicy.AUTO);
        ok("已卸载时即使列表里有同包会话也不硬认",
                bound("cn.kuwo.kwmusiccar", two, false) == MediaSourcePolicy.AUTO);

        // ---- 自动挑选与历史口径一致 ----
        ok("空列表返回 -1", MediaSourcePolicy.autoIndex(new boolean[0]) == -1);
        ok("null 返回 -1", MediaSourcePolicy.autoIndex(null) == -1);
        ok("都不播取枚举序第一个（历史口径，不是最后一个）",
                MediaSourcePolicy.autoIndex(new boolean[]{false, false, false}) == 0);
        ok("只有一个在播取它",
                MediaSourcePolicy.autoIndex(new boolean[]{false, true, false}) == 1);
        ok("多个在播取最后一个",
                MediaSourcePolicy.autoIndex(new boolean[]{true, false, true}) == 2);
        ok("首个在播、其余不播也取它（best 只被 playing 覆盖）",
                MediaSourcePolicy.autoIndex(new boolean[]{true, false, false}) == 0);
        ok("单个在播返回 0", MediaSourcePolicy.autoIndex(new boolean[]{true}) == 0);
        ok("单个不播也返回 0", MediaSourcePolicy.autoIndex(new boolean[]{false}) == 0);

        // ---- 源码门禁：防止关联再次被绕过 / 开关被删 ----
        String bridge = src("app/src/main/java/cn/aomcarfiled/data/MediaBridge.java");
        ok("MediaBridge 已接入关联挑选",
                bridge.length() > 0 && bridge.contains("MediaSourcePolicy.boundIndex")
                        && bridge.contains("Prefs.musicPackage(app)"),
                "boundIndex + Prefs.musicPackage");
        ok("MediaBridge 不再保留绕过关联的旧 pick()",
                bridge.length() > 0 && !bridge.contains("private static MediaController pick("));
        ok("MediaBridge 提供 rebind 让切关联立即生效",
                bridge.length() > 0 && bridge.contains("public static void rebind(Context c)"));
        ok("绑定未安装时用 PackageManager 判定",
                bridge.length() > 0 && bridge.contains("private static boolean installed(")
                        && bridge.contains("getPackageInfo(pkg, 0)"));

        String prefs = src("app/src/main/java/cn/aomcarfiled/data/Prefs.java");
        ok("Prefs 有 media_fx 开关且默认开",
                prefs.length() > 0 && prefs.contains("getBoolean(\"media_fx\", true)")
                        && prefs.contains("setMediaFxEnabled"));

        String view = src("app/src/main/java/cn/aomcarfiled/widget/MusicFxView.java");
        ok("MusicFxView 的 apply 乘上总开关",
                view.length() > 0 && view.contains("Prefs.mediaFxEnabled(getContext())")
                        && view.contains("public void refreshEnabled()"));

        String card = src("app/src/main/java/cn/aomcarfiled/card/MediaCard.java");
        ok("MediaCard 按开关决定特效可见性并带回桌面刷新",
                card.length() > 0 && card.contains("Prefs.mediaFxEnabled(c)")
                        && card.contains("onWindowVisibilityChanged")
                        && card.contains("fx.refreshEnabled()"));

        String pages = src("app/src/main/java/cn/aomcarfiled/settings/Pages.java");
        ok("设置页有「播放特效（卡内粒子）」开关行",
                pages.length() > 0 && pages.contains("播放特效（卡内粒子）")
                        && pages.contains("Prefs.setMediaFxEnabled(a,"));
        ok("设置页改关联后调用 rebind（两处：选择与取消）",
                pages.length() > 0 && pages.split("MediaBridge\\.rebind\\(a\\)", -1).length - 1 == 2,
                "rebind 调用次数");

        System.out.println("SUMMARY media_source " + passed + " " + failed);
        // 失败必须非 0 退出：run.sh 依赖退出码判定，否则失败会被印成全部通过
        if (failed > 0) System.exit(1);
        System.exit(failed == 0 ? 0 : 1);
    }
}
