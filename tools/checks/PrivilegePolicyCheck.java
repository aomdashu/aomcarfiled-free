import cn.aomcarfiled.data.PrivilegePolicy;

/**
 * m546：应用沉浸提权规则离线断言（纯 Java，不依赖 Android）。
 * 锚定「一键提权四条命令序列正确、包名白名单挡注入」。
 */
public class PrivilegePolicyCheck {
    private static int passed, failed;

    private static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (ok) passed++; else failed++;
    }

    public static void main(String[] args) {
        String[] cmds = PrivilegePolicy.grantCommands("cn.aomcarfiled");
        check("合法包名生成四条命令", cmds != null && cmds.length == 4);
        check("第1条打开 adb", cmds != null && "settings put global adb_enabled 1".equals(cmds[0]));
        check("第2条设无线 ADB 端口 5555",
                cmds != null && ("setprop service.adb.tcp.port " + PrivilegePolicy.ADB_TCP_PORT).equals(cmds[1]));
        check("第3条重启 adbd", cmds != null && "setprop ctl.restart adbd".equals(cmds[2]));
        check("第4条 pm grant 自身 WRITE_SECURE_SETTINGS",
                cmds != null && ("pm grant cn.aomcarfiled "
                        + PrivilegePolicy.WRITE_SECURE_SETTINGS).equals(cmds[3]));
        check("adbd 重启等待 4 秒（应用管家实测）",
                PrivilegePolicy.ADBD_RESTART_WAIT_MS == 4000L);
        check("shell 元字符包名被拒", PrivilegePolicy.grantCommands("com.x;rm -rf /") == null);
        check("空包名被拒", PrivilegePolicy.grantCommands("") == null
                && PrivilegePolicy.grantCommands(null) == null);
        check("grant 命令安全校验只认精确串",
                PrivilegePolicy.safeGrantCommand(
                        "pm grant cn.aomcarfiled " + PrivilegePolicy.WRITE_SECURE_SETTINGS,
                        "cn.aomcarfiled")
                        && !PrivilegePolicy.safeGrantCommand("pm grant com.x android.permission.READ_SMS",
                                "cn.aomcarfiled"));

        System.out.println("SUMMARY privilegepolicy " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }
}
