import cn.aomcarfiled.data.AccessibilityHealPolicy;

/**
 * 无障碍自愈的规则断言（纯 Java，不引用 android.*）。
 *
 * 覆盖点：先删后加的字符串算术、脏分隔符、按项比较（防前缀误命中）、
 * 以及执行体确实按「删 → 延迟 → 加」的顺序调用。
 */
public final class AccessibilityHealCheck {

    private static int pass = 0;
    private static int fail = 0;
    private static final String C = "cn.aomcarfiled/cn.aomcarfiled.svc.NavAccessibilityService";
    private static final String X = "com.other/com.other.SomeA11y";
    private static final String Y = "com.third/com.third.OtherA11y";

    private static void check(String name, boolean ok, String detail) {
        if (ok) { pass++; return; }
        fail++;
        System.out.println("FAIL " + name + (detail == null ? "" : " | " + detail));
    }

    public static void main(String[] a) throws Exception {
        // ---- remove：三种位置都要清干净 ----
        check("中段剔除", "A:B".replace("A", X).replace("B", Y)
                .equals(AccessibilityHealPolicy.remove(X + ":" + C + ":" + Y, C)), null);
        check("首位剔除", AccessibilityHealPolicy.remove(C + ":" + X, C).equals(X), null);
        check("末位剔除", AccessibilityHealPolicy.remove(X + ":" + C, C).equals(X), null);
        check("唯一项剔除后为空", AccessibilityHealPolicy.remove(C, C).isEmpty(), null);
        check("不在列表里则原样", AccessibilityHealPolicy.remove(X, C).equals(X), null);

        // ---- 脏数据：前导/尾随/连续分隔符 ----
        check("前导分隔符", AccessibilityHealPolicy.remove(":" + C + ":" + X, C).equals(X),
                AccessibilityHealPolicy.remove(":" + C + ":" + X, C));
        check("连续分隔符压成一个",
                AccessibilityHealPolicy.remove(X + "::" + Y, C).equals(X + ":" + Y),
                AccessibilityHealPolicy.remove(X + "::" + Y, C));
        check("null 当空", AccessibilityHealPolicy.remove(null, C).isEmpty(), null);
        check("重复项去重", AccessibilityHealPolicy.normalize(X + ":" + X).equals(X), null);

        // ---- add / contains ----
        check("空列表追加", AccessibilityHealPolicy.add("", C).equals(C), null);
        check("追加到末尾", AccessibilityHealPolicy.add(X, C).equals(X + ":" + C), null);
        check("已存在不重复追加", AccessibilityHealPolicy.add(X + ":" + C, C).equals(X + ":" + C), null);
        check("按项比较：前缀相同不算含", !AccessibilityHealPolicy.contains(C + "X", C),
                "子串匹配会把别的服务误判成我们");
        check("含自己", AccessibilityHealPolicy.contains(X + ":" + C, C), null);
        check("remove 后 contains 为假", !AccessibilityHealPolicy.contains(
                AccessibilityHealPolicy.remove(X + ":" + C, C), C), null);
        check("remove 再 add 等于原列表（往返一致）",
                AccessibilityHealPolicy.add(AccessibilityHealPolicy.remove(X + ":" + C + ":" + Y, C), C)
                        .equals(X + ":" + Y + ":" + C), null);

        // ---- 执行体顺序：删 → 延迟 → 加，且不碰总开关 ----
        String heal = src("app/src/main/java/cn/aomcarfiled/svc/AccessibilityHeal.java");
        check("常量 2000ms（与嘟嘟一致）", heal.contains("READD_DELAY_MS = 2000L"), null);
        // m654：原来永不重置的静态上限 MAX_PER_RUN=2 就是「又丢失」的根因，
        // 改成时间窗冷却（HEAL_COOLDOWN_MS），并可再次尝试。
        check("节流改为时间窗冷却（不再永久计数）",
                heal.contains("HEAL_COOLDOWN_MS = 5000L")
                        && !heal.contains("MAX_PER_RUN =")
                        && heal.contains("sLastHealAt"), null);
        check("有 WRITE_SECURE_SETTINGS 门禁", heal.contains("WRITE_SECURE_SETTINGS"), null);
        check("判定用 getRunningServices", heal.contains("getRunningServices(100)"), null);
        check("先写 remove 再延迟写 add",
                heal.indexOf("AccessibilityHealPolicy.remove(cur, component)")
                        < heal.indexOf("AccessibilityHealPolicy.add(now, component)"), null);
        /*
         * m644（用户「无障碍服务异常消失」）：这条原语义是「删了一定要延迟才追加」。
         * 现在按**两种情形**分开：
         *   情形 b（列表里已经没有我们）—— 没有东西可 unbind，同步补回，
         *           恰恰**不能**延迟，否则断电/杀进程正好跨过空窗就永久丢失；
         *   情形 a（在册但服务没跑）—— 仍要「删 → 延迟 → 加」才能触发重绑，保留原判。
         * 所以断言跟着改成「两支各自成立」，而不是继续用旧口径否定新需求。
         */
        int r = heal.indexOf("AccessibilityHealPolicy.remove(cur, component)");
        // 注意：不能用 heal.indexOf("postDelayed") —— 源码注释里也提到了它（解释旧流程），
        // 会命中注释、把 d 算到 remove 之前。用整条调用串定位才是代码位置。
        int d = heal.indexOf("new Handler(Looper.getMainLooper()).postDelayed");
        check("不在册分支存在且同步写回", heal.contains("if (!listed) {"), null);
        check("在册分支仍是「删 → 延迟 → 加」", r > 0 && r < d, null);
        check("不在册分支的 add 出现在删之前（同步路径独立）",
                heal.indexOf("AccessibilityHealPolicy.add(cur, component)")
                        < heal.indexOf("AccessibilityHealPolicy.remove(cur, component)"), null);
        check("延迟前先落盘待补标记", heal.indexOf("setA11yReaddPending(app, true)") < d, null);
        // m654：参考 ADB 文档第 5 步，总开关归 0 时只补服务列表无效；
        // 仅 everOn=true 时才恢复 accessibility_enabled=1。
        check("everOn 时恢复 accessibility_enabled 总开关",
                heal.contains("ACCESSIBILITY_ENABLED")
                        && heal.contains("if (everOn) restoreMasterSwitch(app);")
                        && heal.contains("restoreMasterSwitch(Context app)"), null);
        check("用户没开过则不擅自打开（条件含 everOn）",
                heal.contains("if (!listed && !everOn)"), null);

        // ---- 「曾经开过」的证据（区分「ROM 抹掉」与「从没授权」）----
        check("记着用户曾开过（默认 false）",
                prefsOf().contains("getBoolean(\"a11y_ever_enabled\", false)"), null);
        check("服务活着即记录证据",
                heal.contains("isServiceRunning(app, NavAccessibilityService.class.getName())")
                        && heal.contains("Prefs.setA11yEverEnabled(app, true)"), null);
        check("列表被抹掉时凭证据继续修",
                heal.contains("boolean everOn = cn.aomcarfiled.data.Prefs.a11yEverEnabled(app);")
                        && heal.contains("if (!listed && !everOn)"), null);
        check("从没授权过则不擅自打开",
                heal.contains("确实从没授权过"), null);

        // ---- 开关默认关 + 接线 ----
        String prefs = src("app/src/main/java/cn/aomcarfiled/data/Prefs.java");
        /*
         * m651（用户「自愈开关打开也没用」+「重启后无障碍丢失」）：
         * 根因是 ever 标记的唯一置位点在 tryHeal 的「服务正在跑」分支，
         * 而用户手动在系统设置里开启时只走 onServiceConnected、不走 tryHeal，
         * 于是 ever 永远 false → 重启后 `!listed && !everOn` 直接放弃，开关形同虚设。
         * 按新语义重写：①开关默认开（everOn 门保证不误开）；②ever 在服务连上时落盘；
         * ③开机广播受开关控制补一次自愈。
         */
        check("开关默认开（everOn 门保证不误开）",
                prefs.contains("getBoolean(\"a11y_auto_heal\", true)"), null);
        String svc = src("app/src/main/java/cn/aomcarfiled/svc/NavAccessibilityService.java");
        check("服务连上时落 ever 标记（根因修复）",
                svc.contains("protected void onServiceConnected()")
                        && svc.contains("Prefs.setA11yEverEnabled(this, true)"), null);
        String boot = src("app/src/main/java/cn/aomcarfiled/svc/BootReceiver.java");
        check("开机广播受开关控制补一次自愈",
                boot.contains("Prefs.accessibilityAutoHeal(c)")
                        && boot.contains("AccessibilityHeal.tryHeal(c)"), null);
        // m654：wake 分支（SCREEN_ON/USER_PRESENT/POWER_CONNECTED）也要补一次自愈
        int healCall1 = boot.indexOf("AccessibilityHeal.tryHeal(c)");
        check("唤醒分支也受开关控制补自愈",
                boot.indexOf("Prefs.accessibilityAutoHeal(c)")
                        < boot.indexOf("if (!autoStart) return;")
                        && boot.indexOf("AccessibilityHeal.tryHeal(c)", healCall1 + 1) > 0, null);
        // 兜底落盘点：列表命中即记 ever（车机 ROM 上服务常“在列表但没 bind”）。
        check("列表命中即记 ever（onServiceConnected 之外的兜底）",
                heal.contains("AccessibilityHealPolicy.contains(cur, component)")
                        && heal.contains("Prefs.setA11yEverEnabled(app, true)"), null);
        String home = src("app/src/main/java/cn/aomcarfiled/HomeActivity.java");
        check("回桌面触发，且受开关控制",
                home.contains("Prefs.accessibilityAutoHeal(this)")
                        && home.contains("AccessibilityHeal.tryHeal(this)"), null);
        String pages = src("app/src/main/java/cn/aomcarfiled/settings/Pages.java");
        check("设置页有开关行", pages.contains("\"无障碍自愈\""), null);

        // ---- 服务标签改成能认出来的名字 ----
        String str = src("app/src/main/res/values/strings.xml");
        check("无障碍标签不再是旧名 carfiled",
                !str.contains("carfiled桌面返回") && str.contains("傲哈桌面 · 返回键"), null);

        System.out.println("SUMMARY accessibility_heal " + pass + " " + fail);
        if (fail > 0) System.exit(1);
    }

    private static String prefsOf() {
        return src("app/src/main/java/cn/aomcarfiled/data/Prefs.java");
    }

    private static String src(String rel) {
        try {
            return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(rel)),
                    java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }
}
