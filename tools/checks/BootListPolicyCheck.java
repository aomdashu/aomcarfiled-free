import cn.aomcarfiled.data.BootListPolicy;

/**
 * m565：开机任务规则（照乐酷 AutoService 重写）纯规则断言。
 * 断言锚定需求语义：8 种任务类型、固定末尾返回桌面不可删、打开应用延时至少 3 秒、
 * 独立偏好键不碰自动任务。
 */
public class BootListPolicyCheck {
    private static int passed, failed;

    private static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (ok) passed++; else failed++;
    }

    public static void main(String[] args) {
        // 1. 8 种任务类型（照乐酷 TaskType 枚举）
        int[] types = BootListPolicy.types();
        check("任务类型共 8 种", types.length == 8);
        check("包含打开应用/返回桌面/播放音乐/打开WIFI",
                BootListPolicy.validType(BootListPolicy.T_START_APP)
                        && BootListPolicy.validType(BootListPolicy.T_BACK_LECO)
                        && BootListPolicy.validType(BootListPolicy.T_PLAY_MUSIC)
                        && BootListPolicy.validType(BootListPolicy.T_OPEN_WIFI));
        check("包含打开蓝牙/热点/系统桌面/无障碍",
                BootListPolicy.validType(BootListPolicy.T_OPEN_BLUETOOTH)
                        && BootListPolicy.validType(BootListPolicy.T_OPEN_HOTSPOT)
                        && BootListPolicy.validType(BootListPolicy.T_OPEN_SYS_HOME)
                        && BootListPolicy.validType(BootListPolicy.T_OPEN_ACCESSIBILITY));
        check("未知类型判无效", !BootListPolicy.validType(0) && !BootListPolicy.validType(9));
        check("类型英文名与乐酷一致",
                "START_APP".equals(BootListPolicy.typeName(BootListPolicy.T_START_APP))
                        && "BACK_LECO".equals(BootListPolicy.typeName(BootListPolicy.T_BACK_LECO))
                        && "OPEN_ACCESSIBILITY".equals(BootListPolicy.typeName(BootListPolicy.T_OPEN_ACCESSIBILITY)));
        check("英文名可解析回类型", BootListPolicy.typeFromName("OPEN_HOTSPOT") == BootListPolicy.T_OPEN_HOTSPOT
                && BootListPolicy.typeFromName("NOPE") == 0);

        // 2. m689：延时默认 0 秒、所有类型下限 0 秒（用户「延时可以从 0 开始」）
        check("m689 默认延时 0 秒（所有类型）", BootListPolicy.defaultDelay(0) == 0
                && BootListPolicy.defaultDelay(BootListPolicy.T_START_APP) == 0
                && BootListPolicy.DEFAULT_DELAY_SEC == 0);
        check("m689 所有类型最小延时 0 秒",
                BootListPolicy.minDelay(BootListPolicy.T_START_APP) == 0
                        && BootListPolicy.minDelay(BootListPolicy.T_BACK_LECO) == 0
                        && BootListPolicy.minDelay(BootListPolicy.T_OPEN_WIFI) == 0);
        check("m689 打开应用延时可从 0 起、负值夹到 0",
                BootListPolicy.clampDelay(BootListPolicy.T_START_APP, 0) == 0
                        && BootListPolicy.clampDelay(BootListPolicy.T_START_APP, -3) == 0
                        && BootListPolicy.clampDelay(BootListPolicy.T_START_APP, 9) == 9);
        check("非应用延时可为 0 并夹到上限",
                BootListPolicy.clampDelay(BootListPolicy.T_OPEN_WIFI, 0) == 0
                        && BootListPolicy.clampDelay(BootListPolicy.T_OPEN_WIFI, 99999) == 3600);
        check("m689 延时合法性校验（0 合法）", BootListPolicy.validDelay(BootListPolicy.T_START_APP, 0) == true
                && BootListPolicy.validDelay(BootListPolicy.T_START_APP, 2) == true
                && BootListPolicy.validDelay(BootListPolicy.T_START_APP, 3) == true
                && BootListPolicy.validDelay(BootListPolicy.T_BACK_LECO, 0) == true
                && BootListPolicy.validDelay(BootListPolicy.T_BACK_LECO, 3601) == false);

        // 3. 内容：只有打开应用/打开系统桌面需要包名
        check("需要内容的类型恰为打开应用与打开系统桌面",
                BootListPolicy.needsContent(BootListPolicy.T_START_APP)
                        && BootListPolicy.needsContent(BootListPolicy.T_OPEN_SYS_HOME)
                        && !BootListPolicy.needsContent(BootListPolicy.T_BACK_LECO)
                        && !BootListPolicy.needsContent(BootListPolicy.T_OPEN_WIFI));
        check("需要包名的类型校验包名合法性",
                BootListPolicy.validContent(BootListPolicy.T_START_APP, "com.autonavi.amapauto")
                        && !BootListPolicy.validContent(BootListPolicy.T_START_APP, "com.a;reboot")
                        && !BootListPolicy.validContent(BootListPolicy.T_START_APP, ""));
        check("不需内容的类型忽略内容",
                BootListPolicy.validContent(BootListPolicy.T_OPEN_WIFI, "")
                        && BootListPolicy.validContent(BootListPolicy.T_BACK_LECO, "x"));

        // 4. 固定末尾返回桌面：不可删、新任务插在它前面
        check("返回桌面不可删除，其余可删",
                !BootListPolicy.canDelete(BootListPolicy.T_BACK_LECO)
                        && BootListPolicy.canDelete(BootListPolicy.T_START_APP));
        check("新任务插在末尾返回桌面前",
                BootListPolicy.insertIndex(true, 1) == 0
                        && BootListPolicy.insertIndex(true, 4) == 3);

        // 5. 独立偏好键不碰自动任务
        check("开机任务使用独立键，且不等于自动任务键",
                "boot_boot_tasks_json".equals(BootListPolicy.PREFS_KEY)
                        && !BootListPolicy.PREFS_KEY.equals(BootListPolicy.AUTO_TASKS_KEY));
        check("任务上限 12", BootListPolicy.MAX_TASKS == 12);

        System.out.println("SUMMARY bootlistpolicy " + passed + " " + failed);
        // 失败必须非 0 退出：run.sh 依赖退出码判定，否则失败会被印成全部通过
        if (failed > 0) System.exit(1);
        System.exit(failed == 0 ? 0 : 1);
    }
}
