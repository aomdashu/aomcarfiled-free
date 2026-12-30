import cn.aomcarfiled.data.PageMotionPolicy;

/** 检查实际手势边界，避免速度方向、密度换算或异常测量导致误退出。 */
public class PageMotionPolicyCheck {
    private static int passed, failed;
    private static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (ok) passed++; else failed++;
    }
    private static boolean near(float a, float b) { return Math.abs(a - b) < .0001f; }
    public static void main(String[] args) {
        /*
         * m437：入场时长统一到负一屏口径 260ms（原 120）。
         *
         * 断言不写死 120 这个旧值：它锚的是"入场时长必须等于负一屏的 ROW_IN_MS"。
         * 两边任一处改动而另一处没跟上，这条就该红。
         */
        check("m437 入场时长与负一屏一致（260ms）",
                PageMotionPolicy.ENTRY_DURATION_MS == 260);
        check("回位时长不变（100ms）", PageMotionPolicy.RETURN_DURATION_MS == 100);
        check("m437 入场缓动 = 负一屏 Decelerate(1.5f)",
                Math.abs(PageMotionPolicy.ENTER_DECEL - 1.5f) < 0.001f);
        /*
         * 入场比退场慢：负一屏 ROW_IN_MS(260) > ROW_OUT_MS(150)。
         * 进来要看得清、出去要利落，这个关系是两个页面共有的手感前提。
         */
        check("m438 横向入场必须慢于退场（260 > 150）",
                PageMotionPolicy.ENTRY_DURATION_MS > PageMotionPolicy.EXIT_FADE_DURATION_MS);
        check("退出整程120", PageMotionPolicy.duration(1) == 120);
        check("退出剩余四分之三90", PageMotionPolicy.duration(.75f) == 90);
        check("退出半程60", PageMotionPolicy.duration(.5f) == 60);
        check("退出短程不低于60", PageMotionPolicy.duration(.1f) == 60 && PageMotionPolicy.duration(0) == 60);
        check("退出负值和NaN保底", PageMotionPolicy.duration(-1) == 60 && PageMotionPolicy.duration(Float.NaN) == 60);
        check("退出超程和正无穷封顶", PageMotionPolicy.duration(2) == 120 && PageMotionPolicy.duration(Float.POSITIVE_INFINITY) == 120);
        check("退出负无穷保底", PageMotionPolicy.duration(Float.NEGATIVE_INFINITY) == 60);
        check("拖动保留符号和中间值", PageMotionPolicy.clamp(-40, 100) == -40 && PageMotionPolicy.clamp(40, 100) == 40);
        check("拖动双向边界", PageMotionPolicy.clamp(-101, 100) == -100 && PageMotionPolicy.clamp(101, 100) == 100);
        check("无限拖动饱和", PageMotionPolicy.clamp(Float.POSITIVE_INFINITY, 100) == 100 && PageMotionPolicy.clamp(Float.NEGATIVE_INFINITY, 100) == -100);
        check("NaN拖动回零", PageMotionPolicy.clamp(Float.NaN, 100) == 0);
        check("透明度原点与中程", near(PageMotionPolicy.alpha(0, 100), 1) && near(PageMotionPolicy.alpha(50, 100), .65f));
        check("透明度双向满程三成", near(PageMotionPolicy.alpha(-100, 100), .3f) && near(PageMotionPolicy.alpha(200, 100), .3f));
        check("NaN透明度安全可见", PageMotionPolicy.alpha(Float.NaN, 100) == 1);
        check("未达距离阈值不退出", !PageMotionPolicy.shouldDismiss(17.99f, 0, 100, 1));
        check("距离阈值包含等号", PageMotionPolicy.shouldDismiss(18, 0, 100, 1));
        check("负向距离阈值对称", PageMotionPolicy.shouldDismiss(-18, 0, 100, 1));
        check("正向快甩包含900", PageMotionPolicy.shouldDismiss(25, 900, 1000, 1));
        check("负向快甩对称", PageMotionPolicy.shouldDismiss(-25, -900, 1000, 1));
        check("24dp整点不能快甩退出", !PageMotionPolicy.shouldDismiss(24, 1000, 1000, 1));
        check("慢甩不足阈值不退出", !PageMotionPolicy.shouldDismiss(25, 899, 1000, 1));
        check("反方向快甩不误退", !PageMotionPolicy.shouldDismiss(25, -1000, 1000, 1) && !PageMotionPolicy.shouldDismiss(-25, 1000, 1000, 1));
        check("两倍密度快甩按dp换算", PageMotionPolicy.shouldDismiss(50, 1800, 1000, 2));
        check("两倍密度不误用px阈值", !PageMotionPolicy.shouldDismiss(48, 2000, 1000, 2) && !PageMotionPolicy.shouldDismiss(50, 1799, 1000, 2));
        check("零位移高速不退出", !PageMotionPolicy.shouldDismiss(0, 10000, 1000, 1));
        check("非法速度不触发快甩", !PageMotionPolicy.shouldDismiss(25, Float.POSITIVE_INFINITY, 1000, 1) && !PageMotionPolicy.shouldDismiss(25, Float.NaN, 1000, 1));
        check("非法位移不退出", !PageMotionPolicy.shouldDismiss(Float.NaN, 1000, 1000, 1) && !PageMotionPolicy.shouldDismiss(Float.POSITIVE_INFINITY, 1000, 1000, 1));
        boolean badExtentSafe = true;
        for (float extent : new float[]{0, -1, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY}) {
            badExtentSafe &= PageMotionPolicy.clamp(100, extent) == 0
                    && PageMotionPolicy.alpha(100, extent) == 1
                    && !PageMotionPolicy.shouldDismiss(100, 1000, extent, 1);
        }
        check("非法测量不移动不透明不退出", badExtentSafe);
        boolean badDensitySafe = true;
        for (float density : new float[]{0, -1, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY}) {
            badDensitySafe &= !PageMotionPolicy.shouldDismiss(25, 1000, 1000, density)
                    && PageMotionPolicy.shouldDismiss(180, Float.NaN, 1000, density);
        }
        check("非法密度禁快甩但保留距离阈值", badDensitySafe);
        boolean monotone = true;
        float previousAlpha = 1;
        int previousDuration = 60;
        for (int i = 0; i <= 100; i++) {
            float fraction = i / 100f;
            float alpha = PageMotionPolicy.alpha(i, 100);
            int duration = PageMotionPolicy.duration(fraction);
            monotone &= alpha <= previousAlpha && alpha >= .2999f && alpha <= 1
                    && duration >= previousDuration && duration >= 60 && duration <= 120;
            previousAlpha = alpha;
            previousDuration = duration;
        }
        check("全程透明度与剩余时长连续单调", monotone);
        check("到头阻尼零位移不动", PageMotionPolicy.edgePull(0, 2) == 0);
        check("到头阻尼按密度换算", near(PageMotionPolicy.edgePull(20, 2), 2.4f));
        check("到头阻尼6dp封顶", near(PageMotionPolicy.edgePull(1000, 2), 12f));
        check("到头阻尼非法输入熄火", PageMotionPolicy.edgePull(Float.NaN, 2) == 0
                && PageMotionPolicy.edgePull(100, 0) == 0
                && PageMotionPolicy.edgePull(-100, 2) == 0);
        check("右缘微光24dp满程", near(PageMotionPolicy.edgeGlow(48, 2), 1f)
                && near(PageMotionPolicy.edgeGlow(24, 2), .5f));
        check("右缘微光非法输入熄火", PageMotionPolicy.edgeGlow(Float.NaN, 2) == 0
                && PageMotionPolicy.edgeGlow(100, -1) == 0);
        boolean edgeMonotone = true;
        float prevPull = -1, prevGlow = -1;
        for (int i = 0; i <= 200; i++) {
            float pull = PageMotionPolicy.edgePull(i, 2);
            float glow = PageMotionPolicy.edgeGlow(i, 2);
            edgeMonotone &= pull >= prevPull && pull <= 12f && glow >= prevGlow && glow <= 1f;
            prevPull = pull;
            prevGlow = glow;
        }
        check("到头阻尼与微光全程单调有界", edgeMonotone);
        check("消失补间固定150ms", PageMotionPolicy.EXIT_FADE_DURATION_MS == 150);
        check("消失漂移一成整宽带方向", near(PageMotionPolicy.exitDrift(1000, 1), 120f)
                && near(PageMotionPolicy.exitDrift(1000, -1), -120f));
        check("消失漂移零向归正", near(PageMotionPolicy.exitDrift(1000, 0), 120f));
        check("消失漂移非法测量回零", PageMotionPolicy.exitDrift(0, 1) == 0
                && PageMotionPolicy.exitDrift(-1, 1) == 0 && PageMotionPolicy.exitDrift(Float.NaN, -1) == 0);
        check("首页纯淡出零漂移", PageMotionPolicy.fadeDrift(1000, 1, true) == 0
                && PageMotionPolicy.fadeDrift(1000, -1, true) == 0);
        check("非首页保留一成漂移口径", near(PageMotionPolicy.fadeDrift(1000, 1, false), 120f)
                && near(PageMotionPolicy.fadeDrift(1000, -1, false), -120f));
        check("纯淡出非法测量零漂移", PageMotionPolicy.fadeDrift(0, 1, false) == 0
                && PageMotionPolicy.fadeDrift(-1, 1, false) == 0
                && PageMotionPolicy.fadeDrift(Float.NaN, 1, false) == 0);
        // m104：仿氢桌面手感（淡化保留，只调节奏）
        check("m104 收尾 230/95/Decelerate1.6", PageMotionPolicy.PAGE_SETTLE_MAX_MS == 230
                && PageMotionPolicy.PAGE_SETTLE_MIN_MS == 95
                && near(PageMotionPolicy.PAGE_SETTLE_DECEL, 1.6f));
        check("m104 整屏收尾230ms", PageMotionPolicy.pageSettleDuration(1280, 0, 1280, 1.6f) == 230);
        check("m104 短程收尾不低于95ms", PageMotionPolicy.pageSettleDuration(1, 0, 1280, 1.6f) == 95);
        check("m104 淡化前18%保持清晰", PageMotionPolicy.fadeProgress(0) == 0
                && PageMotionPolicy.fadeProgress(.1f) == 0
                && near(PageMotionPolicy.fadeProgress(.18f), 0));
        check("m104 淡化末端归一且NaN安全", near(PageMotionPolicy.fadeProgress(1), 1)
                && near(PageMotionPolicy.fadeProgress(2), 1)
                && PageMotionPolicy.fadeProgress(Float.NaN) == 0);
        boolean fadeMono = true;
        float prevF = 0;
        for (int i = 0; i <= 100; i++) {
            float v = PageMotionPolicy.fadeProgress(i / 100f);
            fadeMono &= v >= prevF && v >= 0 && v <= 1;
            prevF = v;
        }
        check("m104 淡化全程单调有界", fadeMono);
        // m105：翻页落位口径（整屏宽 → 图标格宽）
        check("m105 翻页目标取图标格宽", PageMotionPolicy.pageTurnTarget(1224, -1) == -1224
                && PageMotionPolicy.pageTurnTarget(1224, 1) == 1224);
        check("m105 终点邻页零残差", near(PageMotionPolicy.companionLanding(-1224, 1224), 0)
                && near(PageMotionPolicy.companionLanding(1224, 1224), 0));
        check("m105 旧整屏口径复现56px过量", near(PageMotionPolicy.companionLanding(-1280, 1224), -56)
                && near(PageMotionPolicy.companionLanding(1280, 1224), 56));
        boolean landMono = true;
        float prevLand = 1225f;
        for (int i = 1; i <= 100; i++) {
            float p = -1224f * i / 100f;
            float r = PageMotionPolicy.companionLanding(p, 1224);
            landMono &= r <= prevLand && r >= 0f && r <= 1224f;
            prevLand = r;
        }
        check("m105 收尾全程不过量且单调", landMono);
        check("m105 双向落位反对称", near(PageMotionPolicy.companionLanding(-612, 1224), 612)
                && near(PageMotionPolicy.companionLanding(612, 1224), -612));
        check("m105 非法宽度与偏移安全", PageMotionPolicy.pageTurnTarget(0, -1) == -1
                && PageMotionPolicy.pageTurnTarget(-1, 1) == 1
                && PageMotionPolicy.pageTurnTarget(Float.NaN, -1) == -1
                && PageMotionPolicy.pageTurnTarget(Float.POSITIVE_INFINITY, 1) == 1
                && PageMotionPolicy.companionLanding(Float.NaN, 1224) == 0
                && PageMotionPolicy.companionLanding(Float.POSITIVE_INFINITY, 1224) == 0
                && PageMotionPolicy.companionLanding(0, 0) == 0);
        /*
         * m436：应用页入场轴由入口方向决定。
         *
         * 这一组守的是用户报的「应用页能加个进入动画」——本页其实一直有入场
         * （m58 下移淡入），只是左滑入口下方向拧着：桌面横向左移、
         * 应用页却自上而下掉，120ms × 0.18 屏读不出来。
         */
        /*
         * m438（用户「圆钮还是该保留下移淡入，左右的滑动动画效果全局统一」）：
         *
         * 统一的范围是**左右滑动**，不是所有入口：
         * <pre>
         *   左滑 → 应用页   横向滑入（参数 = 负一屏）
         *   右滑 → 负一屏   横向滑入（本来就是）
         *   圆钮 → 应用页   纵向「下移淡入」（m58 保留）
         * </pre>
         *
         * m437 曾把圆钮也改成横向（恒 true），方向对了但统一范围扩过头。
         */
        check("m438 左滑入口走横向入场", PageMotionPolicy.enterHorizontal(1));  // LEFT
        check("m438 圆钮入口保留下移淡入（纵向）",
                !PageMotionPolicy.enterHorizontal(3));                          // DOWN
        check("m438 无方向兜底走纵向",
                !PageMotionPolicy.enterHorizontal(0));                          // NONE
        check("m438 未知方向兜底走纵向",
                !PageMotionPolicy.enterHorizontal(99));
        /*
         * 左右滑动必须同参数 —— 这是"全局统一"的核心。
         * 右滑进负一屏走 GardenActivity 自己的 260ms/320dp/1.5f，
         * 左滑进应用页走这里的常量，两者必须相等，否则左右手感不一致。
         */
        check("m438 左右滑动时长一致（应用页 260 = 负一屏 ROW_IN_MS 260）",
                PageMotionPolicy.ENTRY_DURATION_MS == 260);
        check("m438 左右滑动缓动一致（1.5f）",
                Math.abs(PageMotionPolicy.ENTER_DECEL - 1.5f) < 0.001f);
        /*
         * 纵向时长独立：位移只有横向的 40%，用 260 会飘。
         * 断言锚"必须短于横向"，而不是写死 180 —— 数值可调，关系不能变。
         */
        check("m438 纵向入场必须短于横向（位移更短，不能用同时长）",
                PageMotionPolicy.ENTER_DURATION_VERTICAL_MS
                        < PageMotionPolicy.ENTRY_DURATION_MS);
        check("m438 按轴取时长：横向 260",
                PageMotionPolicy.enterDurationMs(true) == PageMotionPolicy.ENTRY_DURATION_MS);
        check("m438 按轴取时长：纵向 180",
                PageMotionPolicy.enterDurationMs(false)
                        == PageMotionPolicy.ENTER_DURATION_VERTICAL_MS);
        /*
         * 幅度：横向必须与离场同量级，纵向保持 0.18 屏。
         * 1280×720 屏、离场 560px 的真实取值。
         */
        check("m436 横向入场幅度 = 离场幅度（560px）",
                near(PageMotionPolicy.enterOffsetPx(true, 560f, 1280f), 560f));
        check("m436 纵向入场幅度 = 0.18 屏（1280×0.18=230.4）",
                near(PageMotionPolicy.enterOffsetPx(false, 560f, 1280f), 230.4f));
        check("m436 纵向入场不吃离场量",
                near(PageMotionPolicy.enterOffsetPx(false, 560f, 1280f),
                        PageMotionPolicy.ENTER_OFFSET_RATIO * 1280f));
        // 离场量非法时退回过默认口径，不能把入场做成 0（等于没有动画）
        check("m436 离场量非法时退回默认幅度",
                near(PageMotionPolicy.enterOffsetPx(true, 0f, 1280f), 230.4f));
        check("m436 离场量为负时退回默认幅度",
                near(PageMotionPolicy.enterOffsetPx(true, -10f, 1280f), 230.4f));
        /*
         * 核心不变式：横向入场幅度必须**明显大于**纵向默认值，
         * 否则又回到"看不出动画"的观感。560 vs 230 差 2.4 倍。
         */
        check("m436 横向入场幅度显著大于纵向默认",
                PageMotionPolicy.enterOffsetPx(true, 560f, 1280f)
                        > PageMotionPolicy.enterOffsetPx(false, 0f, 1280f) * 2f);

        System.out.println("SUMMARY page_motion_policy " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }
}
