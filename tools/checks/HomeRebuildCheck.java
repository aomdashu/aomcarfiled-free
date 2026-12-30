import cn.aomcarfiled.data.HomeRebuildPolicy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * m697：本轮回归修复 + 回桌面重建裁剪的离线断言。
 *
 * 锚定四件事：
 * <ol>
 *   <li>负一屏 → 应用页 → 设置 → 「返回桌面」必须落到桌面（负一屏要被一并收掉）；</li>
 *   <li>选择应用（pickMode）时点「桌面设置」不能销毁选择器；</li>
 *   <li>回场补间期间场景帧循环不能被 applyWallpaper 重新拉起；</li>
 *   <li>组件树重建只发生在「可能变了」的时候，判据由 {@link HomeRebuildPolicy} 表达。</li>
 * </ol>
 */
public class HomeRebuildCheck {
    private static int passed, failed;

    private static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (ok) passed++; else failed++;
    }

    private static String src(String rel) throws Exception {
        return new String(Files.readAllBytes(Paths.get(rel)), StandardCharsets.UTF_8);
    }

    private static int at(String s, String needle) {
        return s.indexOf(needle);
    }

    private static int at(String s, String needle, int from) {
        return s.indexOf(needle, from);
    }

    public static void main(String[] args) throws Exception {
        String home = src("app/src/main/java/cn/aomcarfiled/HomeActivity.java");
        String settings = src("app/src/main/java/cn/aomcarfiled/SettingsActivity.java");
        String garden = src("app/src/main/java/cn/aomcarfiled/GardenActivity.java");
        String drawer = src("app/src/main/java/cn/aomcarfiled/AppDrawerActivity.java");

        // ---- 1. 重建判据（纯函数，先量逻辑本身）----
        check("m697 没建过就一定重建", HomeRebuildPolicy.shouldRebuild(false, true, false));
        check("m697 偏好改过就一定重建", HomeRebuildPolicy.shouldRebuild(true, true, true));
        check("m697 不是从子页回来就一定重建", HomeRebuildPolicy.shouldRebuild(true, false, false));
        check("m697 只有「从子页回来 + 偏好没动」才跳过重建",
                !HomeRebuildPolicy.shouldRebuild(true, true, false));

        // ---- 2. 桌面侧接线 ----
        String sig = src("app/src/main/java/cn/aomcarfiled/data/HomeLayoutSignature.java");
        check("m697 重建判据走布局指纹，而不是「偏好一变就重建」",
                home.contains("HomeLayoutSignature.capture(this)")
                        && !home.contains("prefsDirty"));
        check("m697 指纹覆盖底栏方位/档位/总开关",
                sig.contains("Prefs.dockSide(") && sig.contains("Prefs.dockGear(")
                        && sig.contains("Prefs.homeDockEnabled("));
        check("m697 指纹覆盖版式与组件顺序",
                sig.contains("Prefs.preset(") && sig.contains("Prefs.widgets(")
                        && sig.contains("Prefs.perWidgetAlpha("));
        check("m697 指纹覆盖配色与圆角（主题变了必须重画）",
                sig.contains("Prefs.themeAccent(") && sig.contains("Prefs.cornerRadiusDp(")
                        && sig.contains("NightMode.isNight("));
        check("m697 指纹覆盖全局字号/时间样式（populate 时烘进 Paint，改完必须重建）",
                sig.contains("Prefs.fontScalePct(") && sig.contains("Prefs.clockStyle(")
                        && sig.contains("Prefs.timeNavEnabled(") && sig.contains("Prefs.timeAppsEnabled("));
        check("m697 设置页打开时登记自家页面（sChromeReenter 覆盖不到这条路）",
                settings.contains("HomeActivity.noteOwnPageOpened()")
                        && home.contains("public static void noteOwnPageOpened()"));
        check("m697 applyChrome/populate 收进 rebuild 分支（跳过时不再跑）",
                at(home, "if (rebuild) {") < at(home, "if (grid != null) populate();")
                        && at(home, "if (rebuild) {") > 0);

        // ---- 3. 回场期间场景帧循环 ----
        int wallpaperAt = at(home, "        applyWallpaper();");
        int repauseAt = at(home, "if (chromeInPending || chromeInAnimator != null) pauseSceneForTransition();");
        check("m697 applyWallpaper 之后补一次场景暂停（setActive 会重启帧循环）",
                wallpaperAt > 0 && repauseAt > wallpaperAt);
        check("m697 补暂停在重建块之前（重建不再被动画挡着）",
                repauseAt > 0 && repauseAt < at(home, "boolean rebuild = cn.aomcarfiled.data.HomeRebuildPolicy"));

        // ---- 4. 返回桌面的落点 ----
        check("m697 负一屏提供 dismissForHome 后门", garden.contains("public static void dismissForHome()"));
        check("m697 负一屏 onCreate 登记存活实例", garden.contains("sAlive = new java.lang.ref.WeakReference<>(this);"));
        check("m697 负一屏 onDestroy 只清自己那份", garden.contains("if (sAlive != null && sAlive.get() == this) sAlive = null;"));
        int dismissDrawer = at(settings, "AppDrawerActivity.dismissForHome();");
        int dismissGarden = at(settings, "GardenActivity.dismissForHome();");
        int exitFade = at(settings, "exitFade(new Runnable()", dismissGarden);
        check("m697 设置页「返回桌面」同时收掉负一屏，且收在两段渐隐之前",
                dismissDrawer > 0 && dismissGarden > dismissDrawer
                        && exitFade > dismissGarden);

        // ---- 5. 选择模式不再被销毁 ----
        int pickGuard = at(drawer, "if (pickMode) {", at(drawer, "private void openSettingsAndClose()"));
        int closeAt = at(drawer, "private void openSettingsAndClose()");
        check("m697 openSettingsAndClose 对 pickMode 早退（选择器要留着）",
                closeAt > 0 && pickGuard > closeAt
                        && at(drawer, "finishSilently();", closeAt) > pickGuard);

        // ---- 6. 可定位性（m698）----
        String sheet = src("app/src/main/java/cn/aomcarfiled/ui/Sheet.java");
        check("m698 设置值行带可访问名（自绘行对读屏是匿名的）",
                settings.contains("row.setContentDescription("));
        check("m698 设置行在 debug 包打印屏幕矩形（本机 dump 取不到节点）",
                settings.contains("aomcarfiled.SetRow")
                        && settings.contains("logRowBounds(row, label)"));
        check("m698 浮层选项同样打印矩形（Dock 宽度这类选择靠它点中）",
                sheet.contains("aomcarfiled.SheetItem") && sheet.contains("logItemBounds("));
        check("m698 抽屉顶栏按钮带可访问名", drawer.contains("settings.setContentDescription("));

        /*
         * ---- m701：档位不落盘的排查结论 + 指纹门控 + dockCount 漏键 ----
         *
         * 结论先说：档位**能**落盘。m698 那次「点了『大』但 dock_gear 还是 1」是
         * 自动化点歪了（浮层重建后坐标换了），不是代码 bug —— m701 在 showWidthSheet
         * 与 item 回调里各打一行日志，一次点击就证明 tap→写→重开面板三步都通。
         * 真正修掉的是两处指纹问题：
         *   ① Dock 关着时改方位/档位仍会整树重建（实测 cost 66~69ms 白花）；
         *   ② dockCount 影响 DockView 的格子数却不在指纹里（改数量回桌面不生效）。
         */
        String sigSrc = src("app/src/main/java/cn/aomcarfiled/data/HomeLayoutSignature.java");
        check("m701 底栏指纹按开关门控（关着时不拼方位/档位/格数）",
                sigSrc.contains("boolean dockOn = Prefs.homeDockEnabled(c);")
                        && sigSrc.contains("if (dockOn) {"));
        check("m701 dockCount 进指纹（改应用数量回桌面立即生效）",
                sigSrc.contains("Prefs.dockCount(c)"));
        String dockMenu = src("app/src/main/java/cn/aomcarfiled/dock/DockMenu.java");
        check("m701 档位面板有可观测点：打开时打印当前档 + 点击时打印 before/after",
                dockMenu.contains("aomcarfiled.DockGear")
                        && dockMenu.contains("\"open sheet cur=\"")
                        && dockMenu.contains("\"item tap gear=\"")
                        && dockMenu.contains("\"after write=\""));
        String homeSrc = src("app/src/main/java/cn/aomcarfiled/HomeActivity.java");
        check("m701 侧栏尺寸日志在 run 里读值（否则旧档位配新宽度，读数会骗人）",
                homeSrc.contains("aomcarfiled.Dock")
                        && homeSrc.contains("thickDp=")
                        && !homeSrc.contains("final int gearNow = Prefs.dockGear(this);"));

        System.out.println("SUMMARY home_rebuild " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }
}
