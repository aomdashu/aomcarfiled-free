/**
 * m607：图标几何网格（Apple HIG icons.md 口径）与两处图标的接线。
 *
 * <p>断言三层：①网格与安全区数值；②每个图标的极值坐标都落在 20×20 内容区内
 * （出界说明"按网格画"只是口号）；③源码真的引用网格常量、旧的手搓百分比已消失、
 * onDraw 仍然零分配。
 */
public final class IconGridCheck {

    private static int passed, failed;

    public static void main(String[] args) {
        class_();

        // ① 网格基础
        check("网格 24×24、安全区 2、内容区 20×20",
                cn.aomcarfiled.data.IconGrid.GRID == 24f
                        && cn.aomcarfiled.data.IconGrid.SAFE == 2f
                        && cn.aomcarfiled.data.IconGrid.GRID - 2 * cn.aomcarfiled.data.IconGrid.SAFE == 20f);
        check("线宽 2/24 ≈ 0.0833（配 12~13sp 文字是 medium 档）",
                Math.abs(cn.aomcarfiled.data.IconGrid.STROKE / cn.aomcarfiled.data.IconGrid.GRID
                        - 0.0833f) < 0.001f);
        check("scale/strokePx：16px 图标 → 线宽 1.33px，不低于下限",
                Math.abs(cn.aomcarfiled.data.IconGrid.scale(16f) - 16f / 24f) < 1e-6
                        && Math.abs(cn.aomcarfiled.data.IconGrid.strokePx(16f, 1f) - 1.3333f) < 0.01f
                        && cn.aomcarfiled.data.IconGrid.strokePx(8f, 1.2f) == 1.2f);

        // ② 内容区边界（20/2=10 是内容界内最大绝对值）
        float lim = 10f;
        // 判据要按几何真意写：弧不跨满圆（扫 96°），所以约束是"半径/圆心/顶点"各自在界内，
        // 而不是把点半径串到弧半径上相加（那样会把合法的 wifi 判死）。
        check("WiFi 弧半径/圆心/顶点都在内容区内",
                cn.aomcarfiled.data.IconGrid.WIFI_ARC_R[0] <= lim
                        && cn.aomcarfiled.data.IconGrid.WIFI_ORIGIN_Y <= lim
                        && Math.abs(cn.aomcarfiled.data.IconGrid.WIFI_ORIGIN_Y
                        - cn.aomcarfiled.data.IconGrid.WIFI_ARC_R[0]) <= lim
                        && cn.aomcarfiled.data.IconGrid.WIFI_DOT_R <= lim);
        check("蓝牙上下端点不越内容区",
                Math.abs(cn.aomcarfiled.data.IconGrid.BT_TOP_Y) <= lim
                        && cn.aomcarfiled.data.IconGrid.BT_BOTTOM_Y <= lim);
        check("热点外弧半径不越内容区",
                cn.aomcarfiled.data.IconGrid.HOT_ARC_R[1] <= lim);
        check("音量锥高 + 声波半径不越内容区",
                Math.abs(cn.aomcarfiled.data.IconGrid.VOL_CONE_HALF_H) <= lim
                        && cn.aomcarfiled.data.IconGrid.VOL_ARC_R[1] <= lim);
        check("房子极值不越内容区",
                cn.aomcarfiled.data.IconGrid.HOUSE_HALF_W <= lim
                        && Math.abs(cn.aomcarfiled.data.IconGrid.HOUSE_APEX_Y) <= lim
                        && cn.aomcarfiled.data.IconGrid.HOUSE_BASE_Y <= lim);
        check("公文包极值不越内容区",
                cn.aomcarfiled.data.IconGrid.BAG_HALF_W <= lim
                        && cn.aomcarfiled.data.IconGrid.BAG_BOTTOM_Y <= lim
                        && Math.abs(cn.aomcarfiled.data.IconGrid.BAG_HANDLE_TOP_Y) <= lim);
        check("光学偏移都是小量（|d| ≤ 1 网格）",
                Math.abs(cn.aomcarfiled.data.IconGrid.OPTICAL_DY_WIFI) <= 1f
                        && Math.abs(cn.aomcarfiled.data.IconGrid.OPTICAL_DX_VOLUME) <= 1f
                        && Math.abs(cn.aomcarfiled.data.IconGrid.OPTICAL_DY_HOUSE) <= 1f
                        && Math.abs(cn.aomcarfiled.data.IconGrid.OPTICAL_DY_BAG) <= 1f);
        check("四个控制中心图标共用同一组弧半径长度（2/3 段）",
                cn.aomcarfiled.data.IconGrid.WIFI_ARC_R.length == 3
                        && cn.aomcarfiled.data.IconGrid.HOT_ARC_R.length == 2
                        && cn.aomcarfiled.data.IconGrid.VOL_ARC_R.length == 2);

        // ③ 源码接线
        /*
         * m611：控制中心回到"左胶囊 + 右四点"，四个设备图标函数已删除，
         * 所以网格的落点改由 NavButtonsWidget（房子/包）与 RowGlyph（设置行）承担，
         * 控制中心只核"确实不再有手搓图标几何"。
         */
        String toggles = src("app/src/main/java/cn/aomcarfiled/garden/GardenSystemToggles.java");
        String nav = src("app/src/main/java/cn/aomcarfiled/widget/NavButtonsWidget.java");

        check("控制中心：已无自绘设备图标（本形态只用状态点，几何不残留）",
                !toggles.contains("IconGrid.WIFI_ARC_R") && !toggles.contains("IconGrid.HOT_ARC_R")
                        && !toggles.contains("IconGrid.VOL_ARC_R"));
        check("导航：房子/包都走 IconGrid.scale 与网格常量",
                count(nav, "IconGrid.scale(") >= 2
                        && nav.contains("HOUSE_HALF_W") && nav.contains("BAG_HALF_W"));
        check("导航：旧的手搓百分比坐标已清除",
                !nav.contains("x0 + s * 0.50f") && !nav.contains("x0 + s * 0.36f"));
        check("导航：房子/包带光学居中偏移",
                nav.contains("OPTICAL_DY_HOUSE") && nav.contains("OPTICAL_DY_BAG"));
        check("两处 onDraw 仍然零分配（无 new）",
                onDrawAllocFree(toggles) && onDrawAllocFree(nav));

        System.out.println("SUMMARY icon_grid " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }

    private static void class_() { }

    private static int count(String s, String sub) {
        int n = 0, i = 0;
        while ((i = s.indexOf(sub, i)) >= 0) { n++; i += sub.length(); }
        return n;
    }

    private static boolean onDrawAllocFree(String src) {
        int at = src.indexOf("protected void onDraw(Canvas");
        if (at < 0) return false;
        int end = src.indexOf("\n    private void ", at);
        if (end < 0) end = src.length();
        return !src.substring(at, end).contains("new ");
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
