import cn.aomcarfiled.data.MediaControlsGeometry;

/**
 * m352：音乐控件行内部竖直几何的断言。
 *
 * 用户「把音乐进度条移动到三键控件上方，并优化控件内部间隔（进度条与上下
 * 相邻元素、按键与进度条之间），使视觉上更均匀紧凑」。
 *
 * 三条要求都能化归成竖直几何的不变量：
 *   ① 进度条在三键**上方**
 *   ② 上下留白**对称**（"均匀"的第一层）
 *   ③ 轨道与键之间的缝**比留白宽**（细线需更多呼吸，"不呆板"）
 *
 * 另有一条硬约束：**按钮尺寸不许变**（用户明确选择保住按钮）。
 */
public final class MediaControlsGeometryCheck {
    private static int passed, failed;

    private static void check(String name, boolean ok) {
        if (ok) { passed++; System.out.println("PASS " + name); }
        else { failed++; System.out.println("FAIL " + name); }
    }

    private static void checkf(String name, boolean ok, String detail) {
        if (ok) { passed++; System.out.println("PASS " + name + " | " + detail); }
        else { failed++; System.out.println("FAIL " + name + " | " + detail); }
    }

    private static boolean eq(float a, float b) {
        return Math.abs(a - b) < 0.01f;
    }

    public static void main(String[] args) {
        float d = 1f;   // 用 density=1 让 dp 与 px 同值，便于读断言细节
        float rowH = MediaControlsGeometry.ROW_DP * d;

        float trackY = MediaControlsGeometry.trackYPx(d);
        float cy = MediaControlsGeometry.centerYPx(rowH, d);
        float r = MediaControlsGeometry.keyRadiusPx(rowH, d);
        float keyTop = cy - r;
        float keyBottom = cy + r;
        float progPad = MediaControlsGeometry.progPadPx(d);

        /*
         * ---------- ① 进度条在三键上方 ----------
         */
        checkf("① 进度条在键中心之上", trackY < cy,
                "轨道 y=" + trackY + " < 键心 y=" + cy);
        checkf("① 进度条完全在键顶之上（不与按钮重叠）", trackY < keyTop,
                "轨道 y=" + trackY + " < 键顶 y=" + keyTop);

        /*
         * ---------- ② 上下留白对称 ----------
         *
         * 量的是"轨道上沿到行顶"与"键底到行底"。这两段必须相等，视觉上
         * 进度条与按钮才是被同样大小的空气包住的。
         *
         * 注意不能拿 keyArea 直接当键高：keyArea=35dp，而按钮直径 2r=32.2dp，
         * 键区内还剩 2.8dp 由 centerY 居中分给上下。所以下留白要算**键底**
         * 到行底（含那 1.4dp），不是 keyArea 的底。
         */
        float topGap = MediaControlsGeometry.TOP_GAP_DP * d;
        float bottomGap = rowH - keyBottom;
        checkf("② 上下留白视觉对称（差 ≤ 1dp）",
                Math.abs(topGap - bottomGap) <= 1f,
                "上=" + topGap + " 下=" + bottomGap
                        + "（下含键区内居中余量 1.4dp，故 TOP_GAP 取 4 而非 3）");

        /*
         * ---------- ③ 轨道到键的缝比留白宽 ----------
         */
        float gapToKey = keyTop - (trackY + MediaControlsGeometry.PROG_DP * d / 2f);
        checkf("③ 轨道到键顶的净缝 > 上下留白", gapToKey > topGap,
                "净缝=" + gapToKey + " > 留白=" + topGap + "（细线需要更多呼吸）");

        /*
         * ---------- 按钮尺寸保持不变（硬约束）----------
         *
         * 旧口径：42dp 行 - progPad 7dp = keyArea 35dp，半径 35×0.46 = 16.1dp。
         * 新口径必须让 keyArea 仍是 35dp，否则按钮会缩小 —— 用户明确选了
         * "保住按钮尺寸，控件行加高"。
         */
        float keyArea = MediaControlsGeometry.keyAreaPx(rowH, d);
        checkf("按钮尺寸不变：keyArea 仍为 35dp（旧口径同值）", eq(keyArea, 35f),
                "keyArea=" + keyArea + "dp  半径=" + r + "dp（旧 16.1dp）");
        checkf("半径与旧口径一致（35×0.46=16.1dp）", eq(r, 16.1f),
                "r=" + r + "dp");

        /*
         * 行高必须等于四段之和，否则 LayoutParams 和内部几何会打架
         * （控件行按 50 给、内部按 46 算 → 底部凭空多出一条空隙）。
         */
        float sum = progPad + keyArea + MediaControlsGeometry.BOTTOM_GAP_DP * d;
        checkf("行高恒等于 进度区+键区+底留白（无悬空空隙）", eq(sum, rowH),
                progPad + " + " + keyArea + " + "
                        + MediaControlsGeometry.BOTTOM_GAP_DP + " = " + sum
                        + " == 行高 " + rowH);

        /*
         * ---------- 反证：旧口径不满足①②③ ----------
         *
         * 旧实现 progAtBottom=true 时：
         *   trackY = 42 - 1.5 - 1 = 39.5（贴底，在键下方）
         *   keyArea = 42 - 7 = 35，cy = 17.5，键底 = 33.6
         * → 进度条在键下方 5.9dp，距行底仅 2.5dp（几乎贴边）
         */
        float oldTrackY = 42f - MediaControlsGeometry.PROG_DP / 2f - 1f;
        float oldCy = 35f / 2f;
        checkf("反证：旧口径进度条在键下方（正是用户要修的问题）",
                oldTrackY > oldCy,
                "旧轨道 y=" + oldTrackY + " > 旧键心 y=" + oldCy
                        + "，且在键底 33.6 之下");

        /*
         * ---------- 退化：density 变化时 dp 口径稳定 ----------
         */
        float d3 = 3f;   // xxhdpi
        checkf("density=3 时各行高按比例缩放（dp 口径不自漂）",
                eq(MediaControlsGeometry.trackYPx(d3), trackY * 3f),
                "d=3 轨道 y=" + MediaControlsGeometry.trackYPx(d3));

        // 同 NavTextBlockCheck：SUMMARY 必须是「SUMMARY <小写套件名> <通过> <失败>」三段式，
        // 否则 run.ps1/run.sh 解析失败、整套静默丢失（m352 引入的格式错）。
        System.out.println("SUMMARY media_controls_geometry " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }
}
