package cn.aomcarfiled.data;

/**
 * m509：三键导航方向 + 后台应用强关的纯规则（不依赖 Android，离线可直接断言）。
 *
 * 为什么把这些规则抽成纯 Java：
 *  - 方向：竖向必须"贴右边缘"而不是用绝对 x——2026-11-12 的踩坑是定制 ROM 限制
 *    overlay 的 x，条子悬在半空。贴右靠 Gravity.RIGHT + x=0，不依赖 ROM 放行的 x 范围。
 *  - 强关：killBackgroundProcesses 对前台/第三方应用无效（Android 5.0+ 普通权限语义），
 *    真正关掉要走 root 的 am force-stop。命令拼装必须与执行分离，才能离线验证"只接受
 *    合法包名、不会拼进 shell 元字符"。
 */
public final class StripPolicy {

    private StripPolicy() {}

    /** 方向：横向（0，默认）/ 竖向（1）。数值稳定，写进 Prefs 的是 boolean。m515 起竖向不再吸右。 */
    public static final int DIR_HORIZONTAL = 0;
    public static final int DIR_VERTICAL = 1;

    /**
     * 窗口重力常量备份（Android Gravity.RIGHT=0x0005 / LEFT=0x0003）。
     * m515 起横竖向都使用 Gravity.LEFT + 绝对 x 自由定位，不再依赖 RIGHT 位吸边；
     * 常量仅保留给离线断言核对两方向使用同一重力策略。
     */
    public static final int GRAVITY_RIGHT_BIT = 0x0005;
    public static final int GRAVITY_LEFT_BIT = 0x0003;

    /**
     * 强关命令前缀。用 force-stop 而非 kill：force-stop 会结束应用整个进程和所有 Activity，
     * 包括当前前台应用；killBackgroundProcesses 对前台应用直接被系统忽略。
     */
    public static final String FORCE_STOP_PREFIX = "am force-stop ";

    /**
     * 合法 Android 包名：段以字母开头，段内 [A-Za-z0-9_]，段间点号，至少一段。
     * 拒绝空格/斜杠/分号/反引号/$ 等 shell 元字符——包名来自已安装包名，正常都合法，
     * 但拼进 Runtime.exec 前必须自己再校验一次，防止异常包名注入命令。
     */
    public static boolean validPackage(String pkg) {
        if (pkg == null || pkg.length() == 0 || pkg.length() > 128) return false;
        int seg = 0;
        boolean segHasChar = false;
        for (int i = 0; i < pkg.length(); i++) {
            char c = pkg.charAt(i);
            if (c == '.') {
                if (!segHasChar) return false;
                seg++;
                segHasChar = false;
            } else if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) {
                segHasChar = true;
            } else if ((c >= '0' && c <= '9') || c == '_') {
                if (!segHasChar) return false;   // 段不能以数字/下划线开头
            } else {
                return false;
            }
        }
        return segHasChar;
    }

    /** 拼出强关命令；包名非法返回 null，调用方据此拒绝执行。 */
    public static String forceStopCommand(String pkg) {
        return validPackage(pkg) ? FORCE_STOP_PREFIX + pkg : null;
    }

    /**
     * m563：拼出"查进程是否存在"命令。pidof 命中进程名（不是包名）时才返回 pid，
     * 但车机上绝大多数应用主进程名==包名，故直接用包名；多进程应用用 -s 只取首个也够判存活。
     * 与强关共用 validPackage 白名单，防止包名里的 shell 元字符注入 su 命令。
     */
    public static final String PIDOF_PREFIX = "pidof ";
    public static String pidofCommand(String pkg) {
        return validPackage(pkg) ? PIDOF_PREFIX + pkg : null;
    }

    /**
     * m515：横竖向都自由移动不强制吸边，因此任何方向都不贴边锁定。
     * 保留方法名方便旧断言对照；新语义下恒返回 false。
     */
    public static boolean verticalSticksRight(int dir) {
        return false;
    }
}
