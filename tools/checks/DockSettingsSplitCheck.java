import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * m600：设置页「Dock」把侧栏与底栏的选项分开显示。
 *
 * <p>这条只能验源码结构：设置页的行由宿主 Activity 拼装，离线跑不起来。
 * 但真正需要盯住的就是"两段各自存在、各自读自己的键"——
 * 排版细节靠装机截图看。
 */
public final class DockSettingsSplitCheck {

    private static int passed, failed;

    public static void main(String[] args) {
        String pages = src("app/src/main/java/cn/aomcarfiled/settings/Pages.java");

        check("m600 · 侧栏与底栏各成一段（三张卡：Dock 栏 / 侧栏 / 底栏）",
                pages.contains("SettingsGroup.group(list, \"侧栏\"")
                        && pages.contains("SettingsGroup.group(list, \"底栏\"")
                        && pages.contains("SettingsGroup.group(list, \"Dock 栏\""));
        check("m600 · 侧栏格数读 dock_count，底栏格数读 BottomDockStore.count（各管各的键）",
                pages.contains("Prefs.dockCount(a)")
                        && pages.contains("cn.aomcarfiled.data.BottomDockStore.count(a)")
                        && pages.contains("DockMenu.showCountSheet(")
                        && pages.contains("DockMenu.showBottomCountSheet("));
        check("m600 · 不再按位置二选一显示同一行（旧写法 atBottom ? \"底栏…\" : \"侧栏…\" 已消失）",
                !pages.contains("atBottom ? \"底栏应用格子数量\" : \"侧栏应用格子数量\""));

        /*
         * m639（用户「删除吧，滑一下就能进应用页」）：没有 Dock 栏时不显示应用页圆钮。
         *
         * 实测依据：无 dock 时 uiautomator dump 里圆钮仍在 [16,613][107,704]，
         * 与有 dock 时逐像素一致 —— 它一直存在，不是「本来就没了」。
         * 改后：无 dock 节点消失；有 dock 时圆钮仍在（[0,618] 91×91，贴左栏下方）。
         * 左滑手势（m433）进应用页不受影响，实测 mResumedActivity=AppDrawerActivity。
         */
        String home = src("app/src/main/java/cn/aomcarfiled/HomeActivity.java");
        check("m639 · 无 Dock 栏时不显示应用页圆钮（左滑手势仍在）",
                home.contains("dot.setVisibility(dockVisible() ? View.VISIBLE : View.GONE);")
                        && home.contains("public void openDrawerBySwipe()"));
        check("m639 · 有 Dock 栏时圆钮保留",
                home.contains("return Prefs.homeDockEnabled(this) && !\"hidden\".equals(Prefs.dockSide(this));"));

        System.out.println("SUMMARY dock_settings_split " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }

    private static String src(String rel) {
        try {
            return new String(Files.readAllBytes(Paths.get(rel)),
                    java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    private static void check(String name, boolean ok) {
        if (ok) { passed++; System.out.println("PASS " + name); }
        else { failed++; System.out.println("FAIL " + name); }
    }
}
