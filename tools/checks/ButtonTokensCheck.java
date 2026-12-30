/**
 * m606：按钮 token 与负一屏三组按钮的重绘口径。
 *
 * <p>断言分三层：①token 数值与色彩合成（纯算术，可手算复核）；
 * ②对比度不得低于可访问性下限（WCAG：小字 4.5:1、大字 3:1）；
 * ③源码接线与形状（圆角统一、装饰图标已删、四个设备图标存在、onDraw 不分配对象）。
 */
public final class ButtonTokensCheck {

    private static int passed, failed;

    public static void main(String[] args) {
        // ---- ① 尺寸档：只有这四档，改了必须同步这条断言 ----
        check("行/方钮 48dp（≥44dp 触控下限）",
                cn.aomcarfiled.data.ButtonMetrics.ROW_DP == 48
                        && cn.aomcarfiled.data.ButtonMetrics.SQUARE_DP == 48);
        check("按钮圆角 14dp、大卡片 20dp（两者不混用）",
                cn.aomcarfiled.data.ButtonMetrics.RADIUS_DP == 14
                        && cn.aomcarfiled.data.ButtonMetrics.CARD_RADIUS_DP == 20);
        check("按下缩放 0.97（瞬时，无动画）",
                Math.abs(cn.aomcarfiled.data.ButtonMetrics.PRESS_SCALE - 0.97f) < 1e-6);
        check("圆键直径：主 54 / 次 44", cn.aomcarfiled.data.ButtonMetrics.PRIMARY_DIAMETER_DP == 54
                && cn.aomcarfiled.data.ButtonMetrics.SECONDARY_DIAMETER_DP == 44);
        check("pressScale：按下 0.97、常态 1.0",
                Math.abs(cn.aomcarfiled.data.ButtonMetrics.pressScale(true) - 0.97f) < 1e-6
                        && cn.aomcarfiled.data.ButtonMetrics.pressScale(false) == 1f);

        // ---- ② 色彩合成：白底 + accent 8% 的手算值 ----
        int white = 0xFFF2F2F2, accent = 0xFF3B74E6;
        int mixed = cn.aomcarfiled.data.ButtonMetrics.compose(white, accent, 0.08f);
        // r=242*(1-0.08)+59*0.08=227.3→227  g=242*0.92+116*0.08=232.0→232  b=242*0.92+230*0.08=241.1→241
        check("compose：白+accent8% = 227/232/241（alpha 沿用底色）",
                ((mixed >>> 24) & 0xFF) == 0xFF
                        && ((mixed >>> 16) & 0xFF) == 227
                        && ((mixed >>> 8) & 0xFF) == 232
                        && (mixed & 0xFF) == 241);
        check("compose：alpha=0 时等于底色",
                cn.aomcarfiled.data.ButtonMetrics.compose(white, accent, 0f) == white);

        // ---- 对比度：文字 vs 卡面（WCAG 相对亮度公式）----
        double dayFg = ratio(0xFF1F2328, 0xFFFFFFFF);
        double nightFg = ratio(0xFFF0F0F0, 0xFF1B2136);
        check(String.format("日间墨 #1F2328 on #FFFFFF = %.2f:1 ≥ 4.5", dayFg), dayFg >= 4.5);
        check(String.format("夜间墨 #F0F0F0 on #1B2136 = %.2f:1 ≥ 4.5", nightFg), nightFg >= 4.5);
        double accentOnWhite = ratio(0xFF3B74E6, 0xFFFFFFFF);
        check(String.format("主题色 #3B74E6 on #FFFFFF = %.2f:1（仅作强调，不承载正文）",
                accentOnWhite), accentOnWhite >= 3.0);

        // ---- ③ 接线：三组负一屏按钮 ----
        String toggles = src("app/src/main/java/cn/aomcarfiled/garden/GardenSystemToggles.java");
        String music = src("app/src/main/java/cn/aomcarfiled/garden/GardenMusicCard.java");
        String nav = src("app/src/main/java/cn/aomcarfiled/widget/NavButtonsWidget.java");

        /*
         * m609 需求变更：控制中心改为"只画图标"（无底板），这条不再要求圆角走 token，
         * 改钉"确实没有底板圆角逻辑"。旧断言（要求出现 ButtonTokens.RADIUS_DP）已按新语义重写，
         * 不能拿它否定新需求。
         */
        // m611 长条钮：圆角走 token（不再 side*0.30 之类手算）。
        check("控制中心：长条圆角走 ButtonTokens.RADIUS_DP",
                toggles.contains("ButtonTokens.RADIUS_DP")
                        && !toggles.contains("Math.min(h, w) * 0.30f"));
        check("控制中心：装饰性双胶囊 tile 已删除（pTile / pKnobHole 不再存在）",
                !toggles.contains("pTile") && !toggles.contains("pKnobHole"));
        /*
         * m611 回到"左胶囊 + 右 4 点"：四个设备图标函数已删除，状态改由四颗状态点承载
         * （开 = 主题色、关 = 55% ink）。断言随之改口径，不是把要求丢掉：
         * 状态仍要"有形状（点）+ 有颜色"，只靠颜色深浅是不够的。
         */
        check("控制中心：状态点承载状态（开=accent / 关=55% ink）",
                toggles.contains("pDotOn.setColor(on ? cn.aomcarfiled.ui.ButtonTokens.accent()")
                        && toggles.contains("GardenTone.ink(c, 0.55f, 0.55f)"));
        // m611 回到整条一个点击区：按下恢复整条以自身中心收缩。
        check("控制中心：按下整条收缩",
                toggles.contains("cv.scale(press, press, w / 2f, h / 2f)"));

        check("音乐三键：主键实心主题色 + 白图标（主次分层）",
                music.contains("pFill.setColor(avail ? Ui.ACCENT")
                        && music.contains("0xFFFFFFFF"));
        check("音乐三键：次级键有 1dp 描边底",
                music.contains("ButtonTokens.outline(c)"));
        check("音乐三键：按下圆底与图标同源缩放 0.94",
                music.contains("0.94f") && music.contains("cv.scale(s2, s2"));

        check("导航双键：圆角统一到 ButtonTokens（不再 side*0.15）",
                nav.contains("ButtonTokens.RADIUS_DP") && !nav.contains("side * 0.15f"));
        check("导航双键：按下缩放只作用于负一屏方钮",
                nav.contains("ButtonTokens.pressScale(i == pressed)"));

        // ---- onDraw 零分配（2G 红线）----
        check("三个控件的 onDraw 内不 new 对象",
                onDrawAllocFree(toggles) && onDrawAllocFree(music) && onDrawAllocFree(nav));

        // ---- 行/弹层接入统一下压背景 ----
        String settings = src("app/src/main/java/cn/aomcarfiled/SettingsActivity.java");
        String row = src("app/src/main/java/cn/aomcarfiled/ui/ToggleRow.java");
        String sheet = src("app/src/main/java/cn/aomcarfiled/ui/Sheet.java");
        check("设置值行接 Ui.pressable（改前无按下反馈）",
                settings.contains("Ui.pressable(this)") && !settings.contains("Ui.rounded(Ui.CARD, Ui.dpf(this, 12))"));
        check("开关行接 Ui.pressable",
                row.contains("Ui.pressable(context)") && !row.contains("Ui.dpf(context, 12)"));
        check("弹层项改底色反馈（不再 RippleDrawable）",
                sheet.contains("Ui.pressable(a)") && !sheet.contains("new RippleDrawable("));

        System.out.println("SUMMARY button_tokens " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }

    /** WCAG 对比度。 */
    private static double ratio(int fg, int bg) {
        double l1 = lum(fg), l2 = lum(bg);
        double hi = Math.max(l1, l2), lo = Math.min(l1, l2);
        return (hi + 0.05) / (lo + 0.05);
    }

    private static double lum(int c) {
        double r = ((c >>> 16) & 0xFF) / 255.0, g = ((c >>> 8) & 0xFF) / 255.0, b = (c & 0xFF) / 255.0;
        r = r <= 0.03928 ? r / 12.92 : Math.pow((r + 0.055) / 1.055, 2.4);
        g = g <= 0.03928 ? g / 12.92 : Math.pow((g + 0.055) / 1.055, 2.4);
        b = b <= 0.03928 ? b / 12.92 : Math.pow((b + 0.055) / 1.055, 2.4);
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }

    /** 截取 onDraw 方法体，确认里面没有 new。 */
    private static boolean onDrawAllocFree(String src) {
        int at = src.indexOf("protected void onDraw(Canvas");
        if (at < 0) return false;
        int end = src.indexOf("\n    private void ", at);
        if (end < 0) end = src.length();
        String body = src.substring(at, end);
        return !body.contains("new ");
    }

    private static String src(String rel) {
        try {
            return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(rel)),
                    java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) { return ""; }
    }

    private static void check(String n, boolean ok) {
        if (ok) { passed++; System.out.println("PASS " + n); }
        else { failed++; System.out.println("FAIL " + n); }
    }
}
