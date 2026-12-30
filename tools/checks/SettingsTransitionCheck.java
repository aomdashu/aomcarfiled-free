import cn.aomcarfiled.data.PageMotionPolicy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * m691：设置页打开动画与轻量性能修复离线断言。
 * 锚定需求「当前打开设置页面动画需要优化」：统一透明转场 + 入口收起系统动画 +
 * 内容层按 PageMotion 口径滑入、退出统一渐隐（m692）+ 切页短淡入 + 左中栏增量更新。
 */
public class SettingsTransitionCheck {
    private static int passed, failed;

    private static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (ok) passed++; else failed++;
    }

    private static String src(String rel) throws Exception {
        return new String(Files.readAllBytes(Paths.get(rel)), StandardCharsets.UTF_8);
    }

    private static int count(String s, String needle) {
        int n = 0, i = 0;
        while ((i = s.indexOf(needle, i)) >= 0) { n++; i += needle.length(); }
        return n;
    }

    public static void main(String[] args) throws Exception {
        String act = src("app/src/main/java/cn/aomcarfiled/SettingsActivity.java");
        String manifest = src("app/src/main/AndroidManifest.xml");

        check("m691 设置页配透明子页主题（不再即时闪 #0B0E14 窗口底）",
                manifest.contains("android:name=\".SettingsActivity\"")
                        && manifest.indexOf("android:theme=\"@style/Theme.LegacyHome.Page\"",
                        manifest.indexOf("android:name=\".SettingsActivity\"")) > 0);

        check("m691 统一滑入幅度 PAGE_SLIDE_DP=320（与负一屏/应用页同值）",
                PageMotionPolicy.PAGE_SLIDE_DP == 320);
        check("m691 入场时长/退出时长沿用页面口径 260 / 150",
                PageMotionPolicy.enterDurationMs(true) == 260
                        && PageMotionPolicy.EXIT_FADE_DURATION_MS == 150);

        String[] entries = {
                "app/src/main/java/cn/aomcarfiled/menu/HomeMenu.java",
                "app/src/main/java/cn/aomcarfiled/dock/DockView.java",
                "app/src/main/java/cn/aomcarfiled/data/AppRepository.java",
                "app/src/main/java/cn/aomcarfiled/card/TimeCard.java",
                "app/src/main/java/cn/aomcarfiled/AppDrawerActivity.java"
        };
        boolean allOpen = true;
        for (String e : entries) {
            String s = src(e);
            boolean ok = s.contains("SettingsActivity.open(")
                    && !s.contains("new Intent(a, SettingsActivity.class)")
                    && !s.contains("new Intent(c, SettingsActivity.class)")
                    && !s.contains("new Intent(context, SettingsActivity.class)")
                    && !s.contains("new Intent(AppDrawerActivity.this, SettingsActivity.class)");
            if (!ok) allOpen = false;
        }
        check("m691 五个设置入口统一走 SettingsActivity.open（不再各自裸 startActivity）",
                allOpen);

        check("m691 open() 收起系统转场动画，由页面自己滑入",
                act.contains("public static void open(Context c)")
                        && act.contains("overridePendingTransition(0, 0)"));
        check("m691 内容层按 PageMotion 横轴滑入（320dp / 260ms）",
                act.contains("new PageMotion(motionRoot, PageMotion.HORIZONTAL, 1f, null, 0f)")
                        && act.contains("setEnterOffsetPx(Ui.dp(this, PageMotionPolicy.PAGE_SLIDE_DP))")
                        && act.contains("setEntryDurationMs(PageMotionPolicy.enterDurationMs(true))"));
        check("m692 退出改为 150ms 整页渐隐（不再右滑位移）",
                act.contains("private void exitFade(final Runnable done)")
                        && act.contains(".alpha(0f)")
                        && act.contains(".setDuration(PageMotionPolicy.EXIT_FADE_DURATION_MS)")
                        && !act.contains(".translationX(Ui.dp(this, PageMotionPolicy.PAGE_SLIDE_DP))"));
        check("m692/m696 系统返回与「返回桌面」按钮共用同一渐隐退出，且返回桌面只 finishNow（不再多发 HOME 跳转）",
                count(act, "exitFade(") == 3
                        && act.contains("exitFade(new Runnable() {\n            @Override public void run() { finishNow(); }")
                        && !act.contains("GlobalActions.home(SettingsActivity.this)"));
        String homeAct = src("app/src/main/java/cn/aomcarfiled/HomeActivity.java");
        int resumeIdx = homeAct.indexOf("protected void onResume()");
        int reenterIdx = homeAct.indexOf("if (sChromeReenter) {", resumeIdx);
        check("m696 回场提前到 onResume 开头（applyWindow 之后、applyChrome/populate 之前）",
                reenterIdx > resumeIdx
                        && reenterIdx < homeAct.indexOf("applyWallpaper();", resumeIdx)
                        && homeAct.indexOf("animateChromeIn();", reenterIdx) > reenterIdx);
        String drawerAct = src("app/src/main/java/cn/aomcarfiled/AppDrawerActivity.java");
        check("m694 设置页「返回桌面」先静默收掉下层应用页（不闪回应用页）",
                act.contains("AppDrawerActivity.dismissForHome();")
                        && drawerAct.contains("public static void dismissForHome()")
                        && drawerAct.contains("private void finishSilently()")
                        && drawerAct.contains("sAlive = new java.lang.ref.WeakReference<>(this);")
                        && drawerAct.contains("if (ref != null && ref.get() == this) sAlive = null;"));
        check("m695 应用页内打开设置即静默销毁本页（返回栈只剩 Home → 设置）",
                drawerAct.contains("private void openSettingsAndClose()")
                        && drawerAct.contains("SettingsActivity.open(this);\n        finishSilently();")
                        && count(drawerAct, "openSettingsAndClose();") == 2
                        && !drawerAct.contains("SettingsActivity.open(AppDrawerActivity.this)"));
        check("m691 首次 onResume 不重复 rebuild（onCreate 只建一次）",
                act.contains("private boolean firstResume = true;")
                        && act.contains("if (firstResume) { firstResume = false; return; }")
                        && act.contains("rebuild();\n        playEnter();"));

        check("m691 左栏只建一次，不再每次 rebuild 全量删建",
                act.contains("private void ensureRail()")
                        && act.contains("private void updateRail(boolean navWarn)")
                        && !act.contains("rail.removeAllViews()"));
        check("m691 中栏同页签内只更新选中态（removeAllViews 只在 ensureMid 一处）",
                act.contains("private void ensureMid()")
                        && act.contains("private void updateMid()")
                        && count(act, "mid.removeAllViews()") == 1);
        check("m691 切一级/二级右栏短淡入（100ms）",
                act.contains("private static final int CONTENT_SWITCH_MS = 100;")
                        && act.contains("contentTransitionPending = true;")
                        && act.contains("list.animate().alpha(1f).translationY(0f)"));
        check("m691 销毁时取消页面补间，避免持有已销毁窗口",
                act.indexOf("pageMotion.cancel();", act.indexOf("protected void onDestroy()")) > 0);
        check("m691 API26 透明页禁固定方向保护纳入设置页",
                src("app/src/main/java/cn/aomcarfiled/AppDisplay.java")
                        .contains("activity instanceof SettingsActivity"));

        System.out.println("SUMMARY settings_transition " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }
}
