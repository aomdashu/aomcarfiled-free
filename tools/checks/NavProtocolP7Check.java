import cn.aomcarfiled.data.DayNightPolicy;
import cn.aomcarfiled.data.NavBundlePolicy;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/** m363：P7 高德协议补全三项——解析工具 / 昼夜兜底 / 主动 RECV。 */
public final class NavProtocolP7Check {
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

    /** 纯内存 Source，模拟高德广播的多形态 extra。 */
    private static NavBundlePolicy.Source src(final Map<String, Object> m) {
        return new NavBundlePolicy.Source() {
            @Override public Object get(String key) { return m.get(key); }
        };
    }

    public static void main(String[] args) {
        Map<String, Object> m = new HashMap<String, Object>();

        // ① 解析工具：多候选键 / int 多形态 / double / bool / intArray
        m.put("A", null); m.put("B", "16米");
        check("gInt：多候选键取第一个有值 + 带单位串取开头数字",
                NavBundlePolicy.gInt(src(m), -1, "A", "B") == 16);
        m.put("N", Integer.valueOf(48));
        check("gInt：Number 直取",
                NavBundlePolicy.gInt(src(m), -1, "N") == 48);
        m.put("D", "12.5");
        check("gDouble：字符串解析",
                NavBundlePolicy.gDouble(src(m), 0.0, "D") == 12.5);
        m.put("B1", Boolean.TRUE); m.put("B2", "false"); m.put("B3", Integer.valueOf(1));
        check("gBool：Boolean/字符串/数字全兼容",
                NavBundlePolicy.gBool(src(m), false, "B1")
                        && !NavBundlePolicy.gBool(src(m), true, "B2")
                        && NavBundlePolicy.gBool(src(m), false, "B3"));
        m.put("L", "1,2,3");
        check("intArray：逗号串",
                Arrays.equals(NavBundlePolicy.intArray(src(m), null, "L"),
                        new int[]{1, 2, 3}));
        m.put("L2", new int[]{4, 5});
        check("intArray：int[] 直取 + 多候选键",
                Arrays.equals(NavBundlePolicy.intArray(src(m), null, "X", "L2"),
                        new int[]{4, 5}));
        check("无值返回 fallback",
                NavBundlePolicy.gInt(src(m), -9, "MISSING") == -9
                        && NavBundlePolicy.intArray(src(m), new int[]{7}, "MISSING")[0] == 7);

        // ② 昼夜兜底：30min 时效 + 6/18 点猜测
        long utc = 0L; // 1970-01-01 00:00 UTC → 本地 08:00，日间
        check("AMAP 信号新鲜直接用",
                DayNightPolicy.amapNightEffective(Boolean.TRUE, 1000L, utc)
                        && !DayNightPolicy.amapNightEffective(Boolean.FALSE, 1000L, utc));
        long noonUtc = 10L * 3600000L; // 本地 18:00 → 夜
        check("AMAP 信号超时按钟点猜（18 点夜）",
                DayNightPolicy.amapNightEffective(Boolean.FALSE,
                        DayNightPolicy.AMAP_FRESH_MS + 1, noonUtc));
        long morningUtc = 1L * 3600000L; // 本地 09:00 → 日
        check("AMAP 无信号按钟点猜（9 点日）",
                !DayNightPolicy.amapNightEffective(null, -1, morningUtc));
        long nightUtc = 23L * 3600000L; // 本地 07:00(=23+8) → 日；再取 21UTC→本地05夜
        check("AMAP 凌晨（本地 5 点）判夜",
                DayNightPolicy.amapNightEffective(null, -1, 21L * 3600000L));

        // ③ 接入确实存在（不靠读图）
        String ns = src("app/src/main/java/cn/aomcarfiled/data/NavCardStore.java");
        String ar = src("app/src/main/java/cn/aomcarfiled/compat/AmapNavRefresh.java");
        String ds = src("app/src/main/java/cn/aomcarfiled/compat/AmapDayNightState.java");
        String nm = src("app/src/main/java/cn/aomcarfiled/data/NightMode.java");
        String pf = src("app/src/main/java/cn/aomcarfiled/data/Prefs.java");
        check("NavCardStore anyInt 委托纯函数 + 主动 RECV 挂接",
                ns.contains("NavBundlePolicy.gInt(intentSource(intent)")
                        && ns.contains("startPull")
                        && ns.contains("stopPull();   // m363"));
        check("AmapNavRefresh 拉四分片",
                ar.contains("SLICE_TYPES = {10062, 60073, 13011, 10030}")
                        && ar.contains("requestSlices"));
        check("昼夜持久化 + 时效接入",
                ds.contains("Prefs.amapNightAt") && ds.contains("freshAgeMs")
                        && pf.contains("setAmapNight")
                        && nm.contains("amapNightEffective"));

        // m568：①map_media 导航态不冒时间卡 ②仪表盘中央白条交换左右卡
        // ④红绿灯环描边减薄。前两条是分支语义，用源码门禁锁住。
        String home = src("app/src/main/java/cn/aomcarfiled/HomeActivity.java");
        check("m568 · map_media 导航态不再换成时间卡",
                home.contains("if (\"map_time\".equals(preset.id) && visible.length > 0)")
                        && !home.contains("\"map_media\".equals(preset.id)\n                    ? \"media\".equals(slot)"));
        check("m568 · 仪表盘 onFlip 走 swapSlots(0,1)",
                home.contains("if (\"dash\".equals(preset.id)) {\n                    swapSlots(0, 1);"));
        String nav = src("app/src/main/java/cn/aomcarfiled/widget/NavPanelView.java");
        check("m568 · 红绿灯环内圈比例 0.84（环厚 16%）",
                nav.contains("NAV_CORE_R = 0.84f"));

        // m577：仿野菜 Desk.Layout 格模型重写缩略图——行列权重+格覆盖。
        // m578：格子在共用边界上各内缩 gap/2，卡片之间留出缝（用户「直接增加缝隙」）。
        // m579：删掉 ◷/♫ 字符填充，格子只填纯色块（用户「删除符号，太丑了」）。
        String picker = src("app/src/main/java/cn/aomcarfiled/ui/PresetPicker.java");
        check("m577 · 格模型(行列权重+Cell覆盖)替代带缝 frame",
                picker.contains("class CellModel")
                        && picker.contains("final float[] cols, rows")
                        && picker.contains("new Cell(0, 0, 2, 1, T_MAP)")
                        && !picker.contains("preset.frame(c, realW, realH"));
        check("m579 · 缩略图不画字符/图标，只填纯色块",
                !picker.contains("drawText")
                        && !picker.contains("FontMetrics")
                        && !picker.contains("pChar")
                        && picker.contains("cv.drawRect(box, cell.type == T_MAP ? pMap : pSlot)")
                        && !picker.contains("planeSolid")
                        && !picker.contains("drawNavCard"));
        check("m578 · 格子在共用边界上各内缩 gap/2，卡片之间留缝",
                picker.contains("for (int k = 0; k < cell.c; k++) x0 +=")
                        && picker.contains("for (int k = 0; k < cell.cs; k++) x1 +=")
                        && picker.contains("for (int k = 0; k < cell.rs; k++) y1 +=")
                        && picker.contains("float gap = Math.max(")
                        && picker.contains("box.inset(gap * 0.5f, gap * 0.5f)")
                        && !picker.contains("f.grips.isEmpty()"));
        // m573：切布局不再清卡片位置权重（liveRowWeights 按长度校验兜底）。
        String picker2 = picker;
        int sp = picker2.indexOf("private static void selectPreset(");
        int spEnd = sp >= 0 ? picker2.indexOf("\n    }", sp) : -1;
        String selectPreset = spEnd > sp ? picker2.substring(sp, spEnd) : "";
        check("m573 · 切布局保留卡片位置权重（不 resetSplitRowWeights）",
                selectPreset.contains("Prefs.resetSlotTrim(a)")
                        && !selectPreset.contains("resetSplitRowWeights"));
        String layoutPreset = src("app/src/main/java/cn/aomcarfiled/widget/LayoutPreset.java");
        check("m573 · liveRowWeights 按长度校验（卡数不同自动忽略旧权重）",
                layoutPreset.contains("saved.length == count"));

        // ---------- m627：39 米行字号与读秒字重（用户「太大」「太粗大」）----------
        // m649：用户再要求「缩小道路上面一行（39米）的文字大小和粗细」→ 字重 BOLD → medium。
        // 字号基准 15sp 保留（实际大小由 drawThreePane 的 bigSize 系数与 measure 收缩决定）。
        check("距离行字重改 medium（m649：BOLD → medium）",
                nav.contains("pBig = Ui.paint(c, 15, ink, 2);")
                        && !nav.contains("pBig = Ui.paint(c, 15, ink, 3);"));
        check("读秒字重改 medium（原 BOLD）",
                nav.contains("pNum = Ui.paint(c, 13, 0xFFFFFFFF, 2);")
                        && !nav.contains("pNum = Ui.paint(c, 13, 0xFFFFFFFF, 3);"));
        check("读秒字号系数 0.92（原 1.10，圈内留边）",
                nav.contains("ringR * 0.92f") && !nav.contains("ringR * 1.10f"));
        check("距离行仍是卡内最大字（未降到路名 13sp）",
                nav.contains("pMid = Ui.paint(c, 13, ink, 2);"));

        System.out.println("SUMMARY nav_protocol_p7 " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }
}
