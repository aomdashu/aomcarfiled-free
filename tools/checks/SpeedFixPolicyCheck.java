import cn.aomcarfiled.data.SpeedFixPolicy;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/** 真静止与无速度必须区分，旧位置不能把行驶速度无限留在屏幕上。 */
public class SpeedFixPolicyCheck {
    private static int passed, failed;
    private static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (ok) passed++; else failed++;
    }
    public static void main(String[] args) {
        check("真实静止显示零", SpeedFixPolicy.speedKmh(true, 0, 1000, 1001) == 0);
        check("没有速度字段不伪造零", SpeedFixPolicy.speedKmh(false, 0, 1000, 1001) == -1);
        check("速度单位转公里每小时", SpeedFixPolicy.speedKmh(true, 10, 1000, 1001) == 36);
        check("十秒边界仍有效", SpeedFixPolicy.speedKmh(true, 10, 1000, 11_000) == 36);
        check("超过十秒立即失效", SpeedFixPolicy.speedKmh(true, 10, 1000, 11_001) == -1);
        check("未来时间戳不接受", SpeedFixPolicy.speedKmh(true, 10, 1001, 1000) == -1);
        check("没有定位时间戳不接受", !SpeedFixPolicy.fresh(-1, 1000));
        check("负速度不接受", SpeedFixPolicy.speedKmh(true, -1, 1000, 1001) == -1);
        check("NaN速度不接受", SpeedFixPolicy.speedKmh(true, Float.NaN, 1000, 1001) == -1);
        check("无限速度不接受", SpeedFixPolicy.speedKmh(true, Float.POSITIVE_INFINITY, 1000, 1001) == -1);
        check("保留整数四舍五入", SpeedFixPolicy.speedKmh(true, 1, 1000, 1001) == 4);
        /*
         * m129 原断言写的是「真实静止 0 也画」，那是门槛可调之前的口径。
         * 2026-11-25 起默认门槛 MIN_VISIBLE_KMH = 20（用户设定的低速不显示），
         * 于是 0 与 36 必须分开验：0 属于"有定位但不显示"，36 才该画。
         * 无参版会被默认门槛挡住，所以这里用显式两参版验判据本体，
         * 再用无参版确认"默认门槛就是 20"这件事本身。
         */
        check("m129：无信号/无权限不画卫星图标",
                !SpeedFixPolicy.gardenGlyphVisible(-1, 20)
                        && !SpeedFixPolicy.gardenGlyphVisible(-2, 20));
        check("低速门槛：真实静止 0 不画，行驶 36 画",
                !SpeedFixPolicy.gardenGlyphVisible(0, 20)
                        && SpeedFixPolicy.gardenGlyphVisible(36, 20));
        check("默认门槛 = 20（无参版与两参版同口径）",
                SpeedFixPolicy.MIN_VISIBLE_KMH == 20
                        && SpeedFixPolicy.gardenGlyphVisible(19) == false
                        && SpeedFixPolicy.gardenGlyphVisible(20));
        try {
            String view = new String(Files.readAllBytes(Paths.get(
                    "app/src/main/java/cn/aomcarfiled/garden/GardenView.java")),
                    StandardCharsets.UTF_8);
            /*
             * 门槛作用于「补偿后的显示值」，且门槛从 Prefs 读（用户可调），
             * 所以绘制入口的判据是两参版 + shown，不再是原来的 speedKmh 单参。
             */
            /*
             * m629（用户「负一屏不显示导航卡片，导航卡片仿照主页的导航卡片样式」）：
             * 负一屏那块手绘巡航卡整个撤掉，改用主页同一个 NavPanelView。车速从此与主页
             * 同源（NavPanelView 直接读 NavCardStore 的 curSpeed），负一屏里不再有
             * 本地补偿与门槛判据 —— 断言跟着新结构走，不拿旧写法否定新需求。
             *
             * 注意这条断言的语义变了：原来是「补偿与门槛在绘制前生效」，现在是
             * 「负一屏不再自己算这两样」。补偿/门槛这两个设置项因此只服务主页
             * （见 Pages 的速度补偿 / 低速不显示两行），不再影响负一屏。
             */
            check("m629：负一屏车速与主页同源，不再本地补偿",
                    !view.contains("SpeedFixPolicy.compensate(")
                            && !view.contains("SpeedFixPolicy.gardenGlyphVisible("));
        } catch (Throwable t) {
            check("m129：巡航卡车速先过可见性判据（读用户门槛）", false);
        }
        System.out.println("SUMMARY speed_fix_policy " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }
}
