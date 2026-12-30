import cn.aomcarfiled.data.MusicFxPolicy;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/** m110：音乐卡漂飞粒子的纯策略 + 「只保留粒子」源码门禁。 */
public class MusicFxCheck {
    private static int passed, failed;

    private static void ok(String name, boolean cond) {
        if (cond) { passed++; System.out.println("  ok  " + name); }
        else { failed++; System.out.println("  FAIL " + name); }
    }

    private static String src(String rel) {
        try {
            return new String(Files.readAllBytes(Paths.get(rel)), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    public static void main(String[] args) {
        ok("常量：28 光点 / 20fps / 内缩 10dp / 摆动周期 40",
                MusicFxPolicy.PARTICLES == 28 && MusicFxPolicy.FRAME_MS == 50
                        && MusicFxPolicy.INSET_DP == 10
                        && MusicFxPolicy.SWAY_PERIOD == 40);

        String policy = src("app/src/main/java/cn/aomcarfiled/data/MusicFxPolicy.java");
        ok("策略类已撤掉频谱带常量与死代码",
                policy.length() > 0 && !policy.contains("BANDS")
                        && !policy.contains("ATTACK") && !policy.contains("LUT")
                        && !policy.contains("targetBand"));

        String view = src("app/src/main/java/cn/aomcarfiled/widget/MusicFxView.java");
        ok("绘制层只剩 drawCircle（无频谱柱 / 峰值帽 / RectF）",
                view.length() > 0 && view.contains("drawCircle")
                        && !view.contains("drawRoundRect")
                        && !view.contains("RectF") && !view.contains("targetBand")
                        && !view.contains("pBand"));

        String card = src("app/src/main/java/cn/aomcarfiled/card/MediaCard.java");
        ok("特效 View 覆盖整卡（不再是 26dp 底部窄带）",
                card.length() > 0 && !card.contains("Ui.dp(c, 26)")
                        && !card.contains("Gravity.BOTTOM")
                        && card.contains("LayoutParams.MATCH_PARENT"));

        ok("卡内映射端点：0→inset，1→size-inset",
                MusicFxPolicy.inside(0f, 10f, 400f) == 10f
                        && MusicFxPolicy.inside(1f, 10f, 400f) == 390f);
        ok("卡内映射中点", MusicFxPolicy.inside(0.5f, 10f, 400f) == 200f);
        ok("卡内映射越界夹取", MusicFxPolicy.inside(-3f, 10f, 400f) == 10f
                && MusicFxPolicy.inside(9f, 10f, 400f) == 390f);

        boolean inCard = true;
        for (int k = -30; k <= 130; k++) {
            float v = MusicFxPolicy.inside(k / 100f, 10f, 400f);
            if (v < 10f || v > 390f) inCard = false;
        }
        ok("归一化全区间扫描恒在卡内", inCard);
        ok("小卡退化到卡片中心", MusicFxPolicy.inside(0.5f, 10f, 12f) == 6f
                && MusicFxPolicy.inside(0f, 10f, 12f) == 6f);

        boolean bounded = true, phased = false;
        float amp = MusicFxPolicy.SWAY_AMPLITUDE;
        for (long f = -100L; f <= 100L; f++) {
            for (int p = 0; p < MusicFxPolicy.PARTICLES; p++) {
                float v = MusicFxPolicy.sway(f, p);
                if (v < -amp - 0.000001f || v > amp + 0.000001f) bounded = false;
            }
        }
        phased = MusicFxPolicy.sway(0L, 0) != MusicFxPolicy.sway(0L, 1);
        ok("横摆确定性有界（零 sin / 零 Random）", bounded);
        ok("不同粒子相位不同", phased);
        ok("横摆按周期回绕且负帧号安全",
                MusicFxPolicy.sway(0L, 0) == MusicFxPolicy.sway(40L, 0)
                        && MusicFxPolicy.sway(-70L, 0) == MusicFxPolicy.sway(10L, 0));

        ok("双向漂飞上浮越界回绕",
                MusicFxPolicy.driftY(0.002f, 0.006f) > 0.99f);
        ok("双向漂飞下沉越界回绕",
                MusicFxPolicy.driftY(0.998f, -0.006f) < 0.01f);
        ok("横移越界回绕", MusicFxPolicy.driftX(0.998f, 0.006f) < 0.01f);
        ok("区间内不跳变",
                Math.abs(MusicFxPolicy.driftY(0.5f, 0.006f) - 0.494f) < 0.0001f
                        && Math.abs(MusicFxPolicy.driftX(0.5f, 0.002f) - 0.502f) < 0.0001f);

        ok("三重启停门槛", MusicFxPolicy.running(true, true, true)
                && !MusicFxPolicy.running(true, false, true)
                && !MusicFxPolicy.running(true, true, false)
                && !MusicFxPolicy.running(false, true, true));

        boolean pBounded = true, pPhased, pWrap;
        for (long f = -120L; f <= 120L; f++) {
            for (int p = 0; p < MusicFxPolicy.PARTICLES; p++) {
                float v = MusicFxPolicy.pulse(f, p);
                if (v < MusicFxPolicy.PULSE_MIN - 0.000001f || v > 1f + 0.000001f)
                    pBounded = false;
            }
        }
        pPhased = MusicFxPolicy.pulse(0L, 0) != MusicFxPolicy.pulse(0L, 1);
        pWrap = MusicFxPolicy.pulse(0L, 0)
                == MusicFxPolicy.pulse(MusicFxPolicy.PULSE_PERIOD, 0)
                && MusicFxPolicy.pulse(-98L, 0) == MusicFxPolicy.pulse(14L, 0);
        ok("m142 萤火脉冲有界 / 相位错开 / 按周期回绕", pBounded && pPhased && pWrap);

        // m560：律动样式切换 + 六芒星顶点纯度（零分配几何，离线断言）。
        ok("样式钳制到 0/1",
                MusicFxPolicy.clampStyle(1) == MusicFxPolicy.FX_HEXAGRAM
                        && MusicFxPolicy.clampStyle(0) == MusicFxPolicy.FX_PARTICLES
                        && MusicFxPolicy.clampStyle(99) == MusicFxPolicy.FX_PARTICLES
                        && MusicFxPolicy.clampStyle(-1) == MusicFxPolicy.FX_PARTICLES);
        boolean polyOk = Math.abs(MusicFxPolicy.polyX(0, 6, 1f) - 1f) < 1e-5f
                && Math.abs(MusicFxPolicy.polyY(0, 6, 1f)) < 1e-5f;
        for (int i = 0; i < 6; i++) {
            float x = MusicFxPolicy.polyX(i, 6, 0.5f), y = MusicFxPolicy.polyY(i, 6, 0.5f);
            if (Math.abs(Math.sqrt(x * x + y * y) - 0.5f) > 1e-5f) polyOk = false;
        }
        ok("六芒星顶点半径恒为 ratio、首顶点在正右", polyOk);
        ok("六芒星几何常量正且幅度合理",
                MusicFxPolicy.HEX_VERTICES == 6 && MusicFxPolicy.HEX_ROTATE_DEG > 0f
                        && MusicFxPolicy.HEX_PULSE_SCALE > 0f && MusicFxPolicy.HEX_PULSE_SCALE < 1f);

        System.out.println("SUMMARY musicfx " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }
}
