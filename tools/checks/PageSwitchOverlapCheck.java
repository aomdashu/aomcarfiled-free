import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * m660：切页过程中组件残影叠加（半透明卡片变实心）。
 *
 * 两条根因一起修：
 * ① 过渡时暂停场景用了 setActive(false)，它同时把 SceneBackdropView 设 GONE，
 *    半透明卡片失去背后的壁纸，叠在纯色窗口背景上 → 看起来变实心。
 *    修法：只停帧循环（pauseFrames），保留下最后一帧；落地后再恢复。
 * ② 离场动画 endAction 到 startActivity 之间没有让「alpha=0 的干净帧」落屏，
 *    半透明新页透出旧页最后一帧组件。修法：Home 组件层 alpha 钉 0 后等 34ms 再开页；
 *    Garden 进应用页先 contentAlpha=0 + 底排 alpha=0，等 34ms 再开抽屉。
 */
public final class PageSwitchOverlapCheck {
    private static int passed, failed;

    public static void main(String[] args) throws Exception {
        String scene = read("app/src/main/java/cn/aomcarfiled/ui/SceneBackdropView.java");
        check(scene.contains("public void pauseFrames()"), "SceneBackdropView 新增 pauseFrames：只停帧循环");
        check(scene.contains("public void resumeFrames()"), "SceneBackdropView 新增 resumeFrames：恢复帧循环");
        check(!scene.contains("pauseFrames() {\n        setVisibility") , "pauseFrames 不隐藏场景层");

        String home = read("app/src/main/java/cn/aomcarfiled/HomeActivity.java");
        check(home.contains("private void pauseSceneForTransition() {\n        if (sceneBackdrop != null) sceneBackdrop.pauseFrames();"),
                "Home 过渡只暂停帧循环，不再 setActive(false) 隐藏壁纸");
        check(home.contains("SUBPAGE_HANDOFF_SETTLE_MS = 34L"), "Home 离场后等待一帧再启动子页");
        check(home.contains("chromeRoot.setAlpha(0f);") && home.contains("dot.setAlpha(0f);"),
                "启动子页前把主页组件层透明度钉 0");
        int post = home.indexOf("getWindow().getDecorView().postDelayed(() -> {");
        int start = home.indexOf("startActivity(i);", post);
        check(post > 0 && start > post && home.contains("}, SUBPAGE_HANDOFF_SETTLE_MS);"),
                "startActivity 在延迟回调里、由 SUBPAGE_HANDOFF_SETTLE_MS 等待一帧");

        String g = read("app/src/main/java/cn/aomcarfiled/GardenActivity.java");
        int onClick = g.indexOf("appsButton.setOnClickListener");
        int end = g.indexOf("navModeButton = new NavModeButton", onClick);
        String block = (onClick >= 0 && end > onClick) ? g.substring(onClick, end) : g;
        check(block.contains("drawerStarting = true"), "负一屏进应用页有防连点标记");
        check(block.contains("shiftBottomRow(rowOutX(), 0f);"), "启动抽屉前把底排透明度钉 0");
        check(block.contains("view.postDelayed(new Runnable()"), "内容钉 0 后延迟一帧再开抽屉");
        int startIdx = block.indexOf("startActivity(drawer)");
        int postIdx = block.indexOf("view.postDelayed(new Runnable()");
        check(postIdx > 0 && startIdx > postIdx, "顺序：先 postDelayed，再在回调里 startActivity");

        String drawer = read("app/src/main/java/cn/aomcarfiled/AppDrawerActivity.java");
        check(drawer.contains("animateAppExitOut(this::finishAfterFade)"),
                "应用页退出仍先淡出再 finishAfterFade");
        check(g.contains("animateBottomRow(rowOutX(), 0f, ROW_OUT_MS, this::finishNow)"),
                "负一屏自身退出仍等底排动画结束 finishNow");

        System.out.println("SUMMARY pageswitch_overlap " + passed + " " + failed);
        if (failed != 0) System.exit(1);
    }

    private static String read(String p) throws Exception {
        return new String(Files.readAllBytes(Paths.get(p)), StandardCharsets.UTF_8);
    }

    private static void check(boolean ok, String label) {
        if (ok) passed++; else failed++;
        System.out.println((ok ? "PASS " : "FAIL ") + label);
    }
}
