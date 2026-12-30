import cn.aomcarfiled.data.LaunchCoverPolicy;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/** m143：桌面启动封面的纯策略——揭幕延时的钳制与常量口径。 */
public class LaunchCoverCheck {
    private static int passed, failed;

    private static void ok(String name, boolean cond) {
        if (cond) { passed++; System.out.println("  ok  " + name); }
        else { failed++; System.out.println("  FAIL " + name); }
    }

    public static void main(String[] args) {
        // m148 口径对齐 11-18：启动封面改「图标启动」，节拍收紧 240/300/800。
        ok("常量：淡出 240 / 最短停留 300 / 兜底 800（下限 < 上限）",
                LaunchCoverPolicy.FADE_MS == 240
                        && LaunchCoverPolicy.MIN_HOLD_MS == 300
                        && LaunchCoverPolicy.MAX_HOLD_MS == 800
                        && LaunchCoverPolicy.MIN_HOLD_MS < LaunchCoverPolicy.MAX_HOLD_MS);
        ok("快启动补足最短停留",
                LaunchCoverPolicy.revealDelayMs(0) == 300
                        && LaunchCoverPolicy.revealDelayMs(200) == 100
                        && LaunchCoverPolicy.revealDelayMs(299) == 1);
        ok("慢启动立即揭幕",
                LaunchCoverPolicy.revealDelayMs(300) == 0
                        && LaunchCoverPolicy.revealDelayMs(1000) == 0);
        ok("总停留不超兜底",
                LaunchCoverPolicy.revealDelayMs(800) == 0
                        && LaunchCoverPolicy.revealDelayMs(2200) == 0);
        ok("负入参安全",
                LaunchCoverPolicy.revealDelayMs(-1) == 300
                        && LaunchCoverPolicy.revealDelayMs(Long.MIN_VALUE) == 300);

        System.out.println("SUMMARY launch_cover " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }
}
