import cn.aomcarfiled.data.BigTimeAlpha;

/**
 * 大时间透明度（数字大时间 / 表盘大时间共用）的纯函数断言，不依赖 Android。
 *
 * <p>m335：模型从「单值 + 跟随昼夜」改为「日/夜双档」，本套断言同步重写。
 * 旧用例验的"显式覆盖昼夜同值"正是本次拆掉的耦合，保留它就会把 bug 当契约。
 */
public final class BigTimeAlphaCheck {
    private static int passed, failed;

    private static void check(String name, boolean ok) {
        if (ok) { passed++; System.out.println("PASS " + name); }
        else { failed++; System.out.println("FAIL " + name); }
    }

    private static boolean near(float a, float b) {
        return Math.abs(a - b) < 0.0001f;
    }

    public static void main(String[] args) {
        // ---- 常量与钳位 ----
        check("未设置常量是 -1", BigTimeAlpha.UNSET == -1);
        check("旧名 FOLLOW 仍指向未设置（兼容）", BigTimeAlpha.FOLLOW == BigTimeAlpha.UNSET);
        check("默认值 日70 / 夜40", BigTimeAlpha.DAY_DEFAULT == 70
                && BigTimeAlpha.NIGHT_DEFAULT == 40);
        check("钳位 0~100，负数保留为未设置", BigTimeAlpha.clamp(-5) == -1
                && BigTimeAlpha.clamp(0) == 0
                && BigTimeAlpha.clamp(37) == 37
                && BigTimeAlpha.clamp(130) == 100);

        // ---- 两档默认值：与 m117 表盘口径逐像素一致 ----
        check("两档都未设置 → 日间 0.70",
                near(BigTimeAlpha.alphaOf(-1, -1, false), 0.70f));
        check("两档都未设置 → 夜间 0.40",
                near(BigTimeAlpha.alphaOf(-1, -1, true), 0.40f));

        // ---- 核心：两档互相独立（m335 拆掉的耦合）----
        check("只设日间 60% → 日间 0.60",
                near(BigTimeAlpha.alphaOf(60, -1, false), 0.60f));
        check("只设日间 60% → 夜间仍 0.40（不被带跑）",
                near(BigTimeAlpha.alphaOf(60, -1, true), 0.40f));
        check("只设夜间 85% → 夜间 0.85",
                near(BigTimeAlpha.alphaOf(-1, 85, true), 0.85f));
        check("只设夜间 85% → 日间仍 0.70（不被带跑）",
                near(BigTimeAlpha.alphaOf(-1, 85, false), 0.70f));
        check("两档各设不同值，互不覆盖",
                near(BigTimeAlpha.alphaOf(30, 90, false), 0.30f)
                        && near(BigTimeAlpha.alphaOf(30, 90, true), 0.90f));

        // ---- 边界：0 / 100 / 超范围 ----
        check("日间 100% 实心", near(BigTimeAlpha.alphaOf(100, -1, false), 1f));
        check("日间 0% 全透", near(BigTimeAlpha.alphaOf(0, -1, false), 0f));
        check("超范围先钳再算", near(BigTimeAlpha.alphaOf(180, -1, false), 1f)
                && near(BigTimeAlpha.alphaOf(-9, -1, false), 0.70f));

        // ---- 展示值：未设置时显示该档默认 ----
        check("display 未设置日间显示 70", BigTimeAlpha.display(-1, false) == 70);
        check("display 未设置夜间显示 40", BigTimeAlpha.display(-1, true) == 40);
        check("display 已设置原样返回",
                BigTimeAlpha.display(35, false) == 35
                        && BigTimeAlpha.display(35, true) == 35);

        // ---- 步进：从未设置出发时先落到该档默认再加减 ----
        check("从未设置的日间步进 -10 → 60",
                BigTimeAlpha.step(-1, -10, false) == 60);
        check("从未设置的夜间步进 +10 → 50",
                BigTimeAlpha.step(-1, +10, true) == 50);
        check("步进钳到 0~100", BigTimeAlpha.step(5, -10, false) == 0
                && BigTimeAlpha.step(95, +10, false) == 100);

        System.out.println("SUMMARY big_time_alpha " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }
}
