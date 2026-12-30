/**
 * m608：设置行图标集与排版、控制中心胶囊标识回归。
 *
 * <p>纯 Java 断言 {@link cn.aomcarfiled.data.RowIconPolicy} 的映射表（不能引用 android.*），
 * 加上源码接线：行组件真的插了图标槽、chevron 走矢量、行高对齐 48dp、
 * 控制中心胶囊标识回来了且不与设备图标抢宽度。
 */
public final class SettingsIconsCheck {

    private static int passed, failed;

    public static void main(String[] args) {
        // ① 图标集规模与默认值
        check("图标集 19 项（含 chevron）", cn.aomcarfiled.data.RowIconPolicy.G_COUNT == 19
                && cn.aomcarfiled.data.RowIconPolicy.G_CHEVRON == 18);
        check("未命中给中性 info（不留空槽）",
                cn.aomcarfiled.data.RowIconPolicy.forLabel("莫名其妙的开关") == cn.aomcarfiled.data.RowIconPolicy.G_INFO
                        && cn.aomcarfiled.data.RowIconPolicy.forLabel(null) == cn.aomcarfiled.data.RowIconPolicy.G_INFO);

        // ② 关键字映射（每条都是设置页真实出现过的 label 片段）
        expect("蓝牙", cn.aomcarfiled.data.RowIconPolicy.G_BLUETOOTH);
        expect("WLAN", cn.aomcarfiled.data.RowIconPolicy.G_WIFI);
        expect("壁纸", cn.aomcarfiled.data.RowIconPolicy.G_IMAGE);
        expect("亮度", cn.aomcarfiled.data.RowIconPolicy.G_SUN);
        expect("音量", cn.aomcarfiled.data.RowIconPolicy.G_VOLUME);
        expect("歌词", cn.aomcarfiled.data.RowIconPolicy.G_MUSIC);
        expect("方控映射", cn.aomcarfiled.data.RowIconPolicy.G_KEYBOARD);
        expect("天气", cn.aomcarfiled.data.RowIconPolicy.G_CLOUD);
        expect("定位权限", cn.aomcarfiled.data.RowIconPolicy.G_LOCATION);
        expect("存储空间", cn.aomcarfiled.data.RowIconPolicy.G_STORAGE);
        expect("全部应用", cn.aomcarfiled.data.RowIconPolicy.G_APPS);
        expect("日期与时间", cn.aomcarfiled.data.RowIconPolicy.G_CLOCK);
        expect("系统设置", cn.aomcarfiled.data.RowIconPolicy.G_GEAR);
        expect("关于桌面", cn.aomcarfiled.data.RowIconPolicy.G_INFO);
        expect("Dock 栏", cn.aomcarfiled.data.RowIconPolicy.G_LAYOUT);
        expect("手势", cn.aomcarfiled.data.RowIconPolicy.G_GESTURE);
        check("「蓝牙」优先于「连接」这类泛词（顺序不可换）",
                cn.aomcarfiled.data.RowIconPolicy.forLabel("蓝牙连接") == cn.aomcarfiled.data.RowIconPolicy.G_BLUETOOTH);

        // ③ 源码接线
        String settings = src("app/src/main/java/cn/aomcarfiled/SettingsActivity.java");
        String toggle = src("app/src/main/java/cn/aomcarfiled/ui/ToggleRow.java");
        String drawable = src("app/src/main/java/cn/aomcarfiled/ui/RowIconDrawable.java");
        String toggles = src("app/src/main/java/cn/aomcarfiled/garden/GardenSystemToggles.java");

        // m626（用户「设置去除三级页面多余的图标」）：右栏整体不画行图标。
        // 断言语义随之反转 —— 从"必须有图标槽"改成"不许再调 glyphSlot / 不许再给行配图标"，
        // 同时保留 RowIconPolicy 映射表自身的断言（类还在，只是不再被行使用）。
        check("值行：不再调用图标槽",
                !settings.contains("row.addView(glyphSlot(label))"));
        check("值行：文字不再为图标留缩进",
                !settings.contains("llp.leftMargin = Ui.dp(this, 10);"));
        /*
         * 判据只看"箭头怎么画"：改前是把 › 塞进 TextView（chev.setText），
         * 现在换成 ImageView + RowGlyph.G_CHEVRON。注释里提到那个字符不算违规。
         */
        check("值行：箭头换成矢量（不再用 TextView 塞字符）",
                settings.contains("RowGlyph.G_CHEVRON") && !settings.contains("chev.setText"));
        check("值行：行高对齐 ButtonTokens.ROW_DP",
                settings.contains("ButtonTokens.ROW_DP"));
        check("开关行：不再有图标槽",
                !toggle.contains("RowGlyph.forLabel(title)")
                        && !toggle.contains("ImageView glyph = new android.widget.ImageView"));
        // 只看 draw() 方法体：类名 RowIconDrawable 本身含 "onDraw" 子串，别误伤。
        check("Drawable 一次分配、draw() 内不 new",
                drawable.contains("new Paint(Paint.ANTI_ALIAS_FLAG)")
                        && drawable.contains("new Path()")
                        && drawBodyAllocFree(drawable));
        /*
         * m611（用户「左胶囊右 4 点的版本」）：回归钉住这个形态本身 ——
         * 一条 88dp 长条 + 左侧双胶囊开关图标 + 右侧 2×2 田字四状态点 + 整条一个点击区。
         */
        check("控制中心：长条底板 + 1dp 描边回来了",
                toggles.contains("drawRoundRect(tmpRect, radius, radius, pBg)")
                        && toggles.contains("drawRoundRect(tmpRect, radius, radius, pEdge)"));
        check("控制中心：宽度回到 88dp（m185 收窄值）",
                toggles.contains("PILL_W_DP = 88f"));
        check("控制中心：左侧双胶囊（上实心下描边、滑块各靠一端）",
                toggles.contains("CAP_W_DP = 20f") && toggles.contains("CAP_H_DP = 7f")
                        && toggles.contains("topY") && toggles.contains("botY")
                        && toggles.contains("left + capW - trackR") && toggles.contains("left + trackR"));
        check("控制中心：右侧 2×2 田字四点，顺序偶左奇右/0 上行 1 下行",
                toggles.contains("(i % 2 == 0) ? leftCx : rightCx")
                        && toggles.contains("(i / 2 == 0) ? topCy : botCy"));
        check("控制中心：点距横竖同值（才方正）",
                toggles.contains("topCy = cy - dotGap / 2f") && toggles.contains("botCy = cy + dotGap / 2f")
                        && toggles.contains("leftCx = rightCx - dotGap"));
        check("控制中心：开 = 主题色、关 = 55% ink",
                toggles.contains("ButtonTokens.accent()") && toggles.contains("GardenTone.ink(c, 0.55f, 0.55f)"));
        check("控制中心：整条一个点击区（回到 m446 语义）",
                toggles.contains("if (!moved && pressed && host != null) host.onOpenControlCenter()")
                        && !toggles.contains("hitIndex"));
        check("控制中心：整条按下 0.97",
                toggles.contains("cv.scale(press, press, w / 2f, h / 2f)"));
        check("四个设备图标函数已删（本形态不再用，死代码不留）",
                !toggles.contains("drawWifi(") && !toggles.contains("drawBt(")
                        && !toggles.contains("drawAp(") && !toggles.contains("drawVol("));
        check("两处 onDraw 仍零分配",
                onDrawAllocFree(toggles));

        System.out.println("SUMMARY settings_icons " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }

    private static void expect(String label, int glyph) {
        check("「" + label + "」→ " + glyph, cn.aomcarfiled.data.RowIconPolicy.forLabel(label) == glyph);
    }

    /** 提取 draw(Canvas…){…} 方法体，确认里面没有 new。 */
    private static boolean drawBodyAllocFree(String src) {
        int at = src.indexOf("public void draw(Canvas");
        if (at < 0) return false;
        int end = src.indexOf("\n    @Override public void setAlpha", at);
        if (end < 0) end = src.length();
        return !src.substring(at, end).contains("new ");
    }

    private static boolean onDrawAllocFree(String src) {
        int at = src.indexOf("protected void onDraw(Canvas");
        if (at < 0) return false;
        int end = src.indexOf("\n    private ", at);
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
