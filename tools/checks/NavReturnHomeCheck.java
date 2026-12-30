import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * m650：点「回家 / 上班」导航按钮后延迟回桌面。
 *
 * NavReturnHome 依赖 android.*（Handler/Looper/Context），离线 javac 编译不了运行时，
 * 与 NavProtocolP7Check 同口径——只读源码文本，钉住「三处按钮都改走新工具、
 * 延时复用 boot_map_restore_delay_ms、回桌面走 GlobalActions 唯一出口」这些可静态判定的接线。
 */
public final class NavReturnHomeCheck {
    private static int passed, failed;

    private static void check(String name, boolean ok) {
        if (ok) { passed++; System.out.println("PASS " + name); }
        else { failed++; System.out.println("FAIL " + name); }
    }

    private static String src(String rel) {
        try {
            return new String(Files.readAllBytes(Paths.get(rel)), StandardCharsets.UTF_8);
        } catch (Throwable t) {
            return "";
        }
    }

    public static void main(String[] args) {
        String tool = src("app/src/main/java/cn/aomcarfiled/compat/NavReturnHome.java");
        String time = src("app/src/main/java/cn/aomcarfiled/card/TimeCard.java");
        String home = src("app/src/main/java/cn/aomcarfiled/HomeActivity.java");
        String garden = src("app/src/main/java/cn/aomcarfiled/GardenActivity.java");

        // ① 工具类本体：拉起成功后才排延时回桌面
        check("m650 导航成功后才调度回桌面",
                tool.contains("AmapShortcut.go(c, home) || AmapShortcut.fallback(c, home)")
                        && tool.contains("if (launched)"));
        check("m650 延时复用 boot_map_restore_delay_ms（与点地图位同节奏）",
                tool.contains("Prefs.bootMapRestoreDelayMs(c)"));
        check("m650 回桌面走 GlobalActions 唯一出口",
                tool.contains("GlobalActions.home(appCtx)"));
        check("m650 连点只留最后一个回调（不堆积对象）",
                tool.contains("H.removeCallbacks(BACK)")
                        && tool.contains("H.postDelayed(BACK"));

        // ② 三处导航按钮都改走新工具，且不再各自直接调 AmapShortcut
        check("m650 时间卡导航钮走 NavReturnHome",
                time.contains("NavReturnHome.goThenHome(context, home)")
                        && !time.contains("AmapShortcut.go(context, home)"));
        check("m650 主页底栏导航钮走 NavReturnHome",
                home.contains("NavReturnHome.goThenHome(HomeActivity.this, home)")
                        && !home.contains("AmapShortcut.go(HomeActivity.this, home)"));
        check("m650 负一屏导航钮走 NavReturnHome",
                garden.contains("NavReturnHome.goThenHome(GardenActivity.this, home)")
                        && !garden.contains("AmapShortcut.go(GardenActivity.this, home)"));

        System.out.println("SUMMARY nav_return_home " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }
}
