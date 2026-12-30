import cn.aomcarfiled.data.StripPolicy;

/**
 * m509：三键方向 + 后台强关的纯规则断言（不依赖 Android，直接跑）。
 *
 * 断言锚定需求语义而非复述常量：
 *  - m515 起用户要求「三键导航可以自由移动，不是强制吸边」：横竖向都不锁定贴边；
 *  - 「强关只接受合法包名、不拼 shell 元字符」= 注入串必须被拒。
 */
public class StripPolicyCheck {
    private static int passed, failed;

    private static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (ok) passed++; else failed++;
    }

    public static void main(String[] args) {
        // 1. 方向语义
        check("默认方向为横向（老用户升级布局不变）",
                StripPolicy.DIR_HORIZONTAL == 0 && StripPolicy.DIR_VERTICAL != 0);
        check("横向与竖向都不强制吸边",
                !StripPolicy.verticalSticksRight(StripPolicy.DIR_HORIZONTAL)
                        && !StripPolicy.verticalSticksRight(StripPolicy.DIR_VERTICAL));
        check("贴右重力位与贴左重力位不同（常量保留核对）",
                StripPolicy.GRAVITY_RIGHT_BIT != StripPolicy.GRAVITY_LEFT_BIT);

        // 2. 包名校验：合法包名接受
        check("合法包名 cn.aomcarfiled 通过",
                StripPolicy.validPackage("cn.aomcarfiled"));
        check("带数字与下划线的合法包名通过",
                StripPolicy.validPackage("com.foo.bar_2"));

        // 3. 注入防护：shell 元字符/空段/非法开头一律拒绝
        String[] bad = {
                "", "com..foo", ".com.foo", "com.foo.", "9com.foo",
                "com.foo;rm -rf /", "com.foo`id`", "com.foo$(id)",
                "com.foo bar", "com/foo", "com.foo&"
        };
        for (String b : bad) {
            check("拒绝非法包名 [" + b + "]", !StripPolicy.validPackage(b)
                    && StripPolicy.forceStopCommand(b) == null);
        }

        // 4. 强关命令：前缀是 force-stop 而非 kill，且合法包名才拼命令
        String cmd = StripPolicy.forceStopCommand("com.autonavi.amapauto");
        check("强关命令用 am force-stop（能关前台应用）",
                cmd != null && cmd.startsWith(StripPolicy.FORCE_STOP_PREFIX)
                        && cmd.indexOf("kill") < 0);

        System.out.println("SUMMARY strippolicy " + passed + " " + failed);
        // 失败必须非 0 退出：run.sh 依赖退出码判定，否则失败会被印成全部通过
        if (failed > 0) System.exit(1);
        System.exit(failed == 0 ? 0 : 1);
    }
}
