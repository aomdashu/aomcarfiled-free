import cn.aomcarfiled.data.WeatherIconCode;

import java.io.File;
import java.io.FileInputStream;
import java.util.HashSet;
import java.util.Set;

/**
 * m113：天气码 → 和风图标码的换算表，以及 assets/weather 下资源与码表的一致性。
 *
 * 资源是二进制，这里只做「存在 + 非空 + 真是 WebP」三件事 —— 打错码、漏打包、
 * 误把 SVG 改名成 webp 都会当场红，而不必等上车看到一片空白才发现。
 */
public class WeatherIconCodeCheck {
    private static int passed, failed;

    private static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (ok) passed++; else failed++;
    }

    private static final String DIR = "app/src/main/assets/weather/";

    public static void main(String[] args) {
        // ---- 晴 / 多云 只有这两族分昼夜 ----
        check("晴 白天=100 夜间=150",
                WeatherIconCode.codeOf(0, false) == 100 && WeatherIconCode.codeOf(0, true) == 150);
        check("少云/多云 白天=101 夜间=151",
                WeatherIconCode.codeOf(1, false) == 101 && WeatherIconCode.codeOf(2, false) == 101
                        && WeatherIconCode.codeOf(1, true) == 151 && WeatherIconCode.codeOf(2, true) == 151);
        check("阴不分昼夜", WeatherIconCode.codeOf(3, false) == 104
                && WeatherIconCode.codeOf(3, true) == 104);

        // ---- 降水按强度分档，别把中雨画成小雨 ----
        check("雾/霜雾=501", WeatherIconCode.codeOf(45, false) == 501
                && WeatherIconCode.codeOf(48, true) == 501);
        check("毛毛雨族=309", WeatherIconCode.codeOf(51, false) == 309
                && WeatherIconCode.codeOf(55, false) == 309
                && WeatherIconCode.codeOf(57, true) == 309);
        check("小雨/中雨/大雨=305/306/307", WeatherIconCode.codeOf(61, false) == 305
                && WeatherIconCode.codeOf(63, false) == 306
                && WeatherIconCode.codeOf(65, false) == 307);
        check("冻雨=313", WeatherIconCode.codeOf(66, false) == 313
                && WeatherIconCode.codeOf(67, true) == 313);
        check("阵雨族=300", WeatherIconCode.codeOf(80, false) == 300
                && WeatherIconCode.codeOf(82, false) == 300);

        // ---- 雪：小雪/中雪/大雪/阵雪 ----
        check("小雪=400 且雪粒并入小雪", WeatherIconCode.codeOf(71, false) == 400
                && WeatherIconCode.codeOf(77, false) == 400);
        check("中雪=401 大雪=402", WeatherIconCode.codeOf(73, false) == 401
                && WeatherIconCode.codeOf(75, false) == 402);
        check("阵雪=407", WeatherIconCode.codeOf(85, false) == 407
                && WeatherIconCode.codeOf(86, true) == 407);

        // ---- 雷：雷阵雨 / 伴冰雹两档 ----
        check("雷阵雨=302 伴冰雹=304", WeatherIconCode.codeOf(95, false) == 302
                && WeatherIconCode.codeOf(96, false) == 304
                && WeatherIconCode.codeOf(99, true) == 304);

        // ---- 没有数据的诚实口径：不冒充晴，也不冒充阴 ----
        check("无数据/越界码落 999", WeatherIconCode.codeOf(-1, false) == 999
                && WeatherIconCode.codeOf(42, false) == 999
                && WeatherIconCode.codeOf(1000, true) == 999);
        check("999 自己有槽位", WeatherIconCode.slotOf(999) == 18
                && WeatherIconCode.slotOf(WeatherIconCode.UNKNOWN) >= 0);
        check("未收录的码给 -1", WeatherIconCode.slotOf(1001) == -1
                && WeatherIconCode.slotOf(103) == -1);
        check("槽位换算不吃越界码", WeatherIconCode.slotOfWmo(0, true) == 1
                && WeatherIconCode.slotOfWmo(42, false) == 18);

        // ---- 码表自身 ----
        int[] codes = WeatherIconCode.CODES;
        Set<Integer> unique = new HashSet<>();
        boolean allKnown = true;
        for (int code : codes) {
            unique.add(code);
            if (WeatherIconCode.slotOf(code) < 0) allKnown = false;
        }
        check("码表 19 项且无重复", codes.length == 19 && unique.size() == 19);
        check("码表每项都能反查回自己", allKnown);
        boolean selfSlotOk = true;
        for (int i = 0; i < codes.length; i++) {
            if (WeatherIconCode.slotOf(codes[i]) != i) selfSlotOk = false;
        }
        check("槽位即下标（onDraw 直取位图数组）", selfSlotOk);
        check("文件名按码拼", "305.webp".equals(WeatherIconCode.fileName(305)));

        // ---- 资源实盘 ----
        File dir = new File(DIR);
        check("assets/weather 目录存在", dir.isDirectory());
        Set<String> onDisk = new HashSet<>();
        String[] names = dir.list();
        if (names != null) {
            for (String n : names) {
                if (n.endsWith(".webp")) onDisk.add(n);
            }
        }
        int missing = 0, empty = 0, notWebp = 0, tiny = 0;
        for (int code : codes) {
            File f = new File(dir, WeatherIconCode.fileName(code));
            if (!f.isFile()) { missing++; continue; }
            long len = f.length();
            if (len <= 0) { empty++; continue; }
            if (len < 400) tiny++;
            byte[] head = new byte[12];
            int read = 0;
            FileInputStream in = null;
            try {
                in = new FileInputStream(f);
                read = in.read(head);
            } catch (Exception e) {
                read = -1;
            } finally {
                if (in != null) { try { in.close(); } catch (Exception ignored) { } }
            }
            if (read < 12 || head[0] != 'R' || head[1] != 'I' || head[2] != 'F' || head[3] != 'F'
                    || head[8] != 'W' || head[9] != 'E' || head[10] != 'B' || head[11] != 'P') {
                notWebp++;
            }
        }
        check("19 个码的图标都在包里", missing == 0);
        check("图标文件非空", empty == 0);
        check("图标是真 WebP（RIFF/WEBP 头）", notWebp == 0);
        check("没有近空的占位文件", tiny == 0);
        check("目录里没有码表之外的多余 webp", onDisk.size() == codes.length);

        System.out.println("SUMMARY weather_icon_code " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }
}
