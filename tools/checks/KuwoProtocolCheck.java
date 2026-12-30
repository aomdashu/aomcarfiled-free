import cn.aomcarfiled.data.KuwoProtocol;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/** m366：P6 酷我私有协议——规则可离线断言。 */
public final class KuwoProtocolCheck {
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
        // 包名识别
        check("酷我包识别",
                KuwoProtocol.isKuwoPkg("cn.kuwo.kwmusiccar")
                        && KuwoProtocol.isKuwoPkg("CN.KUWO.KWMUSICCAS")
                        && !KuwoProtocol.isKuwoPkg("com.netease.cloudmusic"));
        check("legacy 判定：kwmusiccar 不算（走标准会话）",
                !KuwoProtocol.isLegacyKuwo("cn.kuwo.kwmusiccar")
                        && KuwoProtocol.isLegacyKuwo("cn.kuwo.kwmusicauto")
                        && KuwoProtocol.isLegacyKuwo("cn.kuwo.player"));

        // 控制键映射：上一首是 MEDIA_PRE 陷阱
        check("控制键：下一首",
                "MEDIA_NEXT".equals(KuwoProtocol.extraFor(KuwoProtocol.CMD_NEXT, false)));
        check("控制键：上一首是 MEDIA_PRE 不是 MEDIA_PREVIOUS",
                "MEDIA_PRE".equals(KuwoProtocol.extraFor(KuwoProtocol.CMD_PREV, false)));
        check("控制键：播放/暂停按当前态",
                "MEDIA_PAUSE".equals(KuwoProtocol.extraFor(KuwoProtocol.CMD_PLAY_PAUSE, true))
                        && "MEDIA_PLAY".equals(KuwoProtocol.extraFor(
                                KuwoProtocol.CMD_PLAY_PAUSE, false)));
        check("未知控制码返回 null",
                KuwoProtocol.extraFor(99, false) == null);

        // 状态枚举 + 版本画像
        check("播放态：PLAYING/BUFFERING 算播放",
                KuwoProtocol.playingFromStatus(KuwoProtocol.ST_PLAYING)
                        && KuwoProtocol.playingFromStatus(KuwoProtocol.ST_BUFFERING)
                        && !KuwoProtocol.playingFromStatus(KuwoProtocol.ST_PAUSE));
        check("版本画像：60009 seek 需对齐",
                KuwoProtocol.seekNeedsLyricAlign(60009)
                        && !KuwoProtocol.seekNeedsLyricAlign(6010));
        check("版本画像：6010 忽略私有 playing",
                KuwoProtocol.ignorePrivatePlaying(6010)
                        && !KuwoProtocol.ignorePrivatePlaying(60009));
        check("AIDL transact 编号",
                KuwoProtocol.TRANSACT_STATE == 3 && KuwoProtocol.TRANSACT_POS == 4
                        && KuwoProtocol.TRANSACT_DUR == 5 && KuwoProtocol.TRANSACT_SEEK == 13);

        // rid 污染防护
        check("位置/时长 sanity 挡住 rid 野值",
                KuwoProtocol.sanePosDur(60000, 210000)
                        && !KuwoProtocol.sanePosDur(999999, 210000)
                        && !KuwoProtocol.sanePosDur(60000, -1)
                        && !KuwoProtocol.sanePosDur(1000, 13L * 3600000L));

        // 接入存在
        String mb = src("app/src/main/java/cn/aomcarfiled/data/MediaBridge.java");
        String kd = src("app/src/main/java/cn/aomcarfiled/svc/KuwoDirect.java");
        String ha = src("app/src/main/java/cn/aomcarfiled/HomeActivity.java");
        check("MediaBridge 标准失败才降级私有广播",
                mb.contains("sendKuwoFallback")
                        && mb.contains("isLegacyKuwo(pkg)"));
        check("KuwoDirect 按包定向群发 + 状态接收",
                kd.contains("setPackage(PACKAGES[i])")
                        && kd.contains("ACTION_PLAYER_STATUS")
                        && kd.contains("ignorePrivatePlaying"));
        check("HomeActivity 注册/注销成对",
                ha.contains("KuwoDirect.register(this)")
                        && ha.contains("KuwoDirect.unregister(this)"));

        System.out.println("SUMMARY kuwo_protocol " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }
}
