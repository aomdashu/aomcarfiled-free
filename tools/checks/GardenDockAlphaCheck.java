import cn.aomcarfiled.data.GardenDockAlpha;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/** m124：负一屏 dock 底板透明度的纯函数断言（不依赖 Android）。 */
public final class GardenDockAlphaCheck {
    private static int passed, failed;

    private static void check(String name, boolean ok) {
        if (ok) { passed++; System.out.println("PASS " + name); }
        else { failed++; System.out.println("FAIL " + name); }
    }

    private static boolean near(float a, float b) {
        return Math.abs(a - b) < 0.0001f;
    }

    public static void main(String[] args) {
        check("默认值就是跟随全局", GardenDockAlpha.FOLLOW == -1);
        check("覆盖值钳位 0~100", GardenDockAlpha.clampOverride(-5) == -1
                && GardenDockAlpha.clampOverride(0) == 0
                && GardenDockAlpha.clampOverride(37) == 37
                && GardenDockAlpha.clampOverride(130) == 100);
        check("全局值钳位但保留 0", GardenDockAlpha.clampGlobal(-9) == 0
                && GardenDockAlpha.clampGlobal(40) == 40
                && GardenDockAlpha.clampGlobal(999) == 100);
        check("跟随时面板显示全局当前值",
                GardenDockAlpha.effective(40, GardenDockAlpha.FOLLOW) == 40
                        && GardenDockAlpha.effective(100, GardenDockAlpha.FOLLOW) == 100);
        check("覆盖后面板显示覆盖值",
                GardenDockAlpha.effective(40, 20) == 20
                        && GardenDockAlpha.effective(40, 0) == 0);
        check("夜间跟随全局不做地板（旧观感不变）",
                near(GardenDockAlpha.plate(40, -1, true, 0.62f), 0.40f));
        check("白天跟随全局仍抬可读性地板",
                near(GardenDockAlpha.plate(40, -1, false, 0.62f), 0.62f));
        check("白天显式覆盖立即生效不被地板挡住",
                near(GardenDockAlpha.plate(40, 20, false, 0.62f), 0.20f)
                        && near(GardenDockAlpha.plate(40, 10, false, 0.62f), 0.10f));
        check("夜间显式覆盖与白天同值",
                near(GardenDockAlpha.plate(40, 20, false, 0.62f),
                        GardenDockAlpha.plate(40, 20, true, 0.62f)));
        check("100% 覆盖就是实心", near(GardenDockAlpha.plate(40, 100, false, 0.62f), 1f));
        check("0% 覆盖全透（底板不挡壁纸）",
                near(GardenDockAlpha.plate(40, 0, false, 0.62f), 0f));
        check("超范围输入先钳再算，不产生越界 alpha",
                near(GardenDockAlpha.plate(-9, 180, false, 0.62f), 1f)
                        && near(GardenDockAlpha.plate(180, -1, false, 2f), 1f));
        check("底板不透明度随覆盖值单调",
                GardenDockAlpha.plate(40, 20, true, 0.62f)
                        < GardenDockAlpha.plate(40, 60, true, 0.62f));

        // m674：去掉加号格白色底板（用户「负一屏应用格子白色背景」）——纯描边，无底板。
        try {
            String bottom = new String(Files.readAllBytes(
                    Paths.get("app/src/main/java/cn/aomcarfiled/dock/BottomDockSlots.java")),
                    StandardCharsets.UTF_8);
            String garden = new String(Files.readAllBytes(
                    Paths.get("app/src/main/java/cn/aomcarfiled/garden/GardenDockSlots.java")),
                    StandardCharsets.UTF_8);
            check("m674 · 加号格无白色底板（纯描边）",
                    !bottom.contains("drawRoundRect(plateRect")
                            && !garden.contains("drawRoundRect(plateRect")
                            && !bottom.contains("DockSlotPlate")
                            && !garden.contains("DockSlotPlate"));
        } catch (Throwable t) {
            check("m674 · 加号格无白色底板（纯描边）", false);
        }
        // m673：选应用弹窗走实心底，避免透明窗口压壁纸看不清。
        try {
            String drawer = new String(Files.readAllBytes(
                    Paths.get("app/src/main/java/cn/aomcarfiled/AppDrawerActivity.java")),
                    StandardCharsets.UTF_8);
            check("m673 · 选应用弹窗自动实心底",
                    drawer.contains("solidBg = pickMode ||"));
        } catch (Throwable t) {
            check("m673 · 选应用弹窗自动实心底", false);
        }

        System.out.println("SUMMARY garden_dock_alpha " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }
}
