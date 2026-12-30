import cn.aomcarfiled.data.GardenBarPolicy;
import cn.aomcarfiled.dock.DockMetrics;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/** m135：负一屏底栏几何（九点钮与桌面同落点、底板内衬与组间缝等宽）。 */
public final class GardenBarPolicyCheck {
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

    /**
     * m381：从 `{` 的位置起按大括号配平截出一段源码体。
     *
     * 为什么不用 `indexOf("\n    }")`：方法体里常有缩进更深的内层 `}`（if/for 的收尾），
     * 简单的换行+4空格匹配会**提前截断**，截出来的片段恰好不含要检查的那行，
     * 断言于是永远"通过"——这比没有断言更危险（m381 首次写这条时就是这样，
     * 临时把判定改回方向返回仍然全绿，才发现截取错位）。
     *
     * @param s   整份源码
     * @param open `{` 的下标
     * @return 花括号包起来的完整方法体（on 不含），找不到配对时返回空串
     */
    private static String braceBody(String s, int open) {
        if (s == null || open < 0 || open >= s.length() || s.charAt(open) != '{') return "";
        int depth = 0;
        for (int i = open; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '{') depth++;
            else if (ch == '}') {
                depth--;
                if (depth == 0) return s.substring(open + 1, i);
            }
        }
        return "";
    }

    public static void main(String[] args) {
        // 720p / density 1.75 的实测口径：钮 91px、pad 18px、开关组内衬 16px、封面内衬 14px
        final int width = 1280, size = 91, pad = 18, gap = 11;
        final int slotsW = 137, togglesW = 293, tPad = 16, artPad = 14;
        final int outer = 7;

        check("九点钮与桌面共用同一组落点常量",
                DockMetrics.APPS_BUTTON_LEFT_DP == 6 && DockMetrics.APPS_BUTTON_BOTTOM_DP == 4);

        int left = GardenBarPolicy.plateLeft(0, size, gap);
        int right = GardenBarPolicy.plateRight(width, 0, outer);
        check("底板左沿＝钮右缘+缝、右沿＝屏宽-外边距",
                left == 0 + size + gap && right == width - outer
                        && GardenBarPolicy.plateRight(width, 48, outer) == width - 48 - outer);

        // m148 口径对齐 11-18：底排顺序 应用格→导航→系统开关→音乐卡（五缝），
        // compute 多了 navWidthPx（导航组宽度，0 = 导航关闭不占缝）。
        // m188 用户「上班和回家按钮移动到控制中心按钮右边，导航按钮移动到控制中心按钮左边」：
        // 顺序改 应用格 → 导航箭头钮 → 控制中心 → 回家/上班 → 音乐卡（六缝），
        // compute 再多一个 mapBtnWidthPx（导航模式切换钮宽，0 = 该钮隐藏不占位）。
        final int navW = 170;
        final int mapBtnW = size;
        GardenBarPolicy.Boxes b = GardenBarPolicy.compute(width, left, right, pad,
                true, slotsW, navW, true, togglesW, tPad, mapBtnW, artPad);
        int g1 = b.slotsLeft - b.plateLeft;
        int g2 = b.mapBtnLeft - (b.slotsLeft + slotsW);
        int g3 = (b.togglesLeft + tPad) - (b.mapBtnLeft + mapBtnW);
        int g4 = b.navLeft - (b.togglesLeft + togglesW - tPad);
        int g5 = (b.musicLeft + artPad) - (b.navLeft + navW);
        int g6 = b.plateRight - b.musicRight;
        check("底板内衬与五处组间缝处处等宽",
                g1 == pad && g2 == pad && g3 == pad && g4 == pad && g5 == pad && g6 == pad);
        check("底板宽度＝右沿-左沿且与卡片右内衬同源",
                b.plateWidth() == right - left
                        && b.musicRightMargin(width) == (width - (right - pad)));

        // 关掉应用格子：导航模式钮顶到第一位，音乐卡左移，缝仍是同一个 pad
        GardenBarPolicy.Boxes noSlots = GardenBarPolicy.compute(width, left, right, pad,
                false, 0, navW, true, togglesW, tPad, mapBtnW, artPad);
        check("关掉应用格子后导航钮顶到首位、音乐卡左移且缝不变",
                noSlots.musicLeft < b.musicLeft
                        && noSlots.mapBtnLeft == noSlots.plateLeft + pad);

        // 关掉系统开关（控制中心）：回家/上班组贴着导航模式钮，仍是同一个 pad
        GardenBarPolicy.Boxes noToggles = GardenBarPolicy.compute(width, left, right, pad,
                true, slotsW, navW, false, togglesW, tPad, mapBtnW, artPad);
        check("关掉系统开关后回家/上班贴着导航钮且缝不变",
                noToggles.navLeft - (noToggles.mapBtnLeft + mapBtnW) == pad);

        // 导航宽 0（关闭）：不占缝，音乐卡直接接在控制中心后
        GardenBarPolicy.Boxes noNav = GardenBarPolicy.compute(width, left, right, pad,
                true, slotsW, 0, true, togglesW, tPad, mapBtnW, artPad);
        check("导航关闭时不占缝",
                (noNav.musicLeft + artPad) - (noNav.togglesLeft + togglesW - tPad) == pad);

        // 导航模式钮隐藏（m163 开关关掉）：不占位，控制中心紧贴应用格
        GardenBarPolicy.Boxes noMap = GardenBarPolicy.compute(width, left, right, pad,
                true, slotsW, navW, true, togglesW, tPad, 0, artPad);
        check("导航模式钮隐藏时不占缝",
                (noMap.togglesLeft + tPad) - (noMap.slotsLeft + slotsW) == pad);

        // 输入退化：窄屏/零宽不产生负宽，也不把底板右沿推到左沿左边
        GardenBarPolicy.Boxes tiny = GardenBarPolicy.compute(80, 60, 40, pad,
                true, 200, 0, true, 200, tPad, mapBtnW, artPad);
        check("极端窄屏不出负宽/右沿不越过左沿",
                tiny.plateWidth() >= 0 && tiny.musicRight >= tiny.musicLeft
                        && tiny.musicRightMargin(80) >= 0);

        // 源码接入：宿主真的用了这套几何与同一组落点常量，而不是各自留一份 14dp 内缩
        String garden = src("app/src/main/java/cn/aomcarfiled/GardenActivity.java");
        String home = src("app/src/main/java/cn/aomcarfiled/HomeActivity.java");
        String view = src("app/src/main/java/cn/aomcarfiled/garden/GardenView.java");
        String toggles = src("app/src/main/java/cn/aomcarfiled/garden/GardenSystemToggles.java");
        String music = src("app/src/main/java/cn/aomcarfiled/garden/GardenMusicCard.java");
        check("负一屏底排接入 GardenBarPolicy 且落点走 DockMetrics",
                garden.contains("GardenBarPolicy.compute")
                        && garden.contains("DockMetrics.APPS_BUTTON_BOTTOM_DP")
                        && garden.contains("DockMetrics.APPS_BUTTON_LEFT_DP")
                        && !garden.contains("Ui.dp(this, 14) + uiLeftInset"));
        check("桌面圆钮与负一屏同源、歌词下沿跟同一底线",
                home.contains("DockMetrics.APPS_BUTTON_BOTTOM_DP")
                        && home.contains("DockMetrics.APPS_BUTTON_LEFT_DP")
                        && view.contains("DockMetrics.APPS_BUTTON_BOTTOM_DP"));
        check("各组公开内部内衬供排布扣除",
                toggles.contains("public static float contentPad(")
                        && music.contains("public static float artPadPx("));

        // ---- m381：主页不再用上下划切换视频壁纸（用户「主页去除手势切换壁纸效果」）----
        /*
         * 断言的落点：判定入口必须恒返回 0，而不是"回调置空"。
         *
         * 只看 HomeActivity.onVideoSwitch 是否被清空是不够的 —— 调用方拿到非 0 会
         * return true 抢走手势并给子 View 发 CANCEL，用户感受到的是"卡片上上下划
         * 没反应"，比切壁纸更糟。用户明确要的是「不生效手势」，所以必须从判定源头
         * 关掉。这里同时钉住两件事：SlotGrid 的判定体已无方向返回、负一屏通道仍在。
         */
        String grid = src("app/src/main/java/cn/aomcarfiled/widget/SlotGrid.java");
        int fnAt = grid.indexOf("private int videoGestureDir(");
        boolean fnReturnsZero = false;
        if (fnAt >= 0) {
            String body = braceBody(grid, grid.indexOf('{', fnAt));
            /*
             * 判定必须**只**返回 0：既不能出现方向返回（dy < 0 ? 1 : -1），
             * 也不能出现任何其它非零字面量返回。只允许 `return 0;`。
             */
            fnReturnsZero = !body.isEmpty()
                    && !body.contains("return dy")
                    && !body.contains("return 1")
                    && !body.contains("return -1")
                    && body.contains("return 0;");
        }
        check("主页上下划不再被判为视频手势（判定入口恒返回 0）", fnReturnsZero);
        check("负一屏的切视频通道仍在（只关主页，不误伤负一屏）",
                garden.contains("switchVideoGlobal"));

        // ---- m381/m382：负一屏不参与进程重启后的栈恢复（用户「重启桌面应该返回桌面」）----
        /*
         * m381 曾断言 GardenActivity 带 stateNotNeeded + noHistory。**那条断言是错的**：
         *
         * 它只证明"属性写上了"，而属性根本没生效。实测（root + kill -9 + dumpsys）：
         *   · 本页 windowIsTranslucent=true，被盖住时只走 onPause 不走 onStop，
         *     noHistory 的移除依赖 onStop —— 完全没触发；
         *   · stateNotNeeded 的语义是"重建不看实例状态"，不是"不恢复"。
         *
         * 用户回「依旧」后才发现。教训：manifest 属性类断言的"写上了"与"生效了"
         * 是两件事，不能拿前者当验收。现在改为断言真正解决问题的机制。
         */
        String restart = src("app/src/main/java/cn/aomcarfiled/compat/LauncherRestart.java");
        int flagAt = restart.indexOf("FLAG_ACTIVITY_CLEAR_TOP");
        check("重启桌面用 CLEAR_TOP 清掉 Home 之上的页面（修遮挡）", flagAt >= 0);
        /*
         * 同时必须**没有** CLEAR_TASK：那会换掉 HomeActivity 实例，m223（2026-11-25）
         * 实测过它会把刚稳定的桌面 + 高德浮窗整个推倒重来（closemap×4 + showmap×2）。
         * CLEAR_TOP 两者兼得：清上层 + 复用同一实例。
         */
        check("拉起不吃 CLEAR_TASK（避免重建桌面，m223 的老坑）",
                restart.indexOf("FLAG_ACTIVITY_CLEAR_TASK") < 0);

        System.out.println("SUMMARY garden_bar_policy " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }
}
