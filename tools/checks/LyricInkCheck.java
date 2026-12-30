/**
 * m603：白天模式歌词可读性 —— 墨色跟承载面走，模糊投影换实描边。
 *
 * <p>这里算的是**真实对比度**（WCAG 相对亮度），不是"看着差不多"：
 * 旧行为（白字压近白卡）必须被判为不可读，新行为必须过门槛，否则这条检查没意义。
 */
public final class LyricInkCheck {

    private static int passed, failed;
    private static final int CARD_DAY = cn.aomcarfiled.data.LyricInkPolicy.CARD_DAY_BG;
    private static final int CARD_NIGHT = cn.aomcarfiled.data.LyricInkPolicy.CARD_NIGHT_BG;
    private static final int WHITE = cn.aomcarfiled.data.LyricInkPolicy.NIGHT_INK;
    private static final int DARK = cn.aomcarfiled.data.LyricInkPolicy.CARD_DAY_INK;

    public static void main(String[] args) {
        check("卡内日间取深墨 #2A2A2A",
                cn.aomcarfiled.data.LyricInkPolicy.onCard(false) == DARK);
        check("卡内夜间取近白 #F0F0F0",
                cn.aomcarfiled.data.LyricInkPolicy.onCard(true) == WHITE);
        check("压壁纸昼夜都是近白", wall(true) == WHITE && wall(false) == WHITE);

        double cNew = cn.aomcarfiled.data.LyricInkPolicy.contrast(DARK, CARD_DAY);
        check("日间卡内深墨对比度 ≥ 10:1（实测 " + r(cNew) + "）", cNew >= 10.0);

        double cOld = cn.aomcarfiled.data.LyricInkPolicy.contrast(WHITE, CARD_DAY);
        check("旧行为（白字压白卡）对比度 < 1.2:1（实测 " + r(cOld) + "）", cOld < 1.2);

        double cOldDim = cn.aomcarfiled.data.LyricInkPolicy.contrast(
                cn.aomcarfiled.data.LyricInkPolicy.blend(WHITE, 0.49, CARD_DAY), CARD_DAY);
        check("旧行为 + 49% 不透明度：几乎不可见（实测 " + r(cOldDim) + "）", cOldDim < 1.1);

        double cNewDim = cn.aomcarfiled.data.LyricInkPolicy.contrast(
                cn.aomcarfiled.data.LyricInkPolicy.blend(DARK, 0.49, CARD_DAY), CARD_DAY);
        check("新行为 + 49%（次要行）：可读但明显弱于当前行（实测 " + r(cNewDim) + "）",
                cNewDim >= 2.5 && cNewDim < cNew);

        check("夜间卡内对比度 ≥ 10:1（实测 "
                        + r(cn.aomcarfiled.data.LyricInkPolicy.contrast(WHITE, CARD_NIGHT)) + "）",
                cn.aomcarfiled.data.LyricInkPolicy.contrast(WHITE, CARD_NIGHT) >= 10.0);

        check("描边：1dp + 半透明黑（不是实心黑框）",
                cn.aomcarfiled.data.LyricInkPolicy.OUTLINE_DP == 1f
                        && ((cn.aomcarfiled.data.LyricInkPolicy.OUTLINE_COLOR >>> 24) & 0xFF) == 0x66);

        String widget = src("app/src/main/java/cn/aomcarfiled/widget/LyricWidget.java");
        String garden = src("app/src/main/java/cn/aomcarfiled/garden/GardenView.java");
        String engine = src("app/src/main/java/cn/aomcarfiled/widget/LyricRowsEngine.java");
        check("接线：桌面歌词卡按卡内承载面取色", widget.contains("Ui.lyricColor(col, true)"));
        check("接线：负一屏用 setOutline，且不再用模糊投影",
                garden.contains("lyricRows.setOutline(") && !garden.contains("lyricRows.setShadow("));
        check("接线：描边先于填充绘制（STROKE 在 FILL 之前）",
                engine.indexOf("Paint.Style.STROKE") > 0
                        && engine.indexOf("Paint.Style.STROKE") < engine.indexOf("Paint.Style.FILL)"));
        check("接线：承载面参数进了重建键（换面不会沿用旧墨色）",
                engine.contains("builtOnCard") || engine.contains("setOnCard"));
        check("清理：渲染器里不再有模糊投影分支", !engine.contains("setShadowLayer"));

        System.out.println("SUMMARY lyric_ink " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }

    private static int wall(boolean night) { return cn.aomcarfiled.data.LyricInkPolicy.onWall(night); }
    private static String r(double v) { return String.valueOf(Math.round(v * 100) / 100.0); }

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
