import cn.aomcarfiled.widget.WidgetRegistry;

/**
 * 组件 id 迁移（WidgetRegistry.migrate）的用例 —— M5.5 ⑥ 的第 3 套。
 *
 * migrate 本身是纯字符串映射，能在 JDK 上直跑；WidgetRegistry 里依赖 Context
 * 的部分（normalizeOrder / create）不在这里测，归 SelfCheckActivity（设备上跑）。
 * 编译需要 android.jar 在 classpath —— run.sh 已挂；运行时 android.jar 的桩方法
 * 只要不被调用就不会抛，migrate 不碰 Context。
 *
 * 这套用例钉的是迁移契约：老 id 必须落到正确的合并卡上，新 id 原样通过，
 * 未知 id 落 null（宁可桌面少一格也不能崩）。
 */
public final class RegistryMigrateCheck {

    private static int pass = 0;
    private static int fail = 0;

    public static void main(String[] args) {
        // M3 老组件 → 合并卡（交接文档「五张合并卡」的映射口径）
        String[][] fold = {
                {"clock", WidgetRegistry.TIME},
                {"weather", WidgetRegistry.TIME},
                {"lunar", WidgetRegistry.TIME},
                {"toggles", WidgetRegistry.SYS},
                {"sysmon", WidgetRegistry.SYS},
                {"storage", WidgetRegistry.SYS},
                {"battery", WidgetRegistry.SYS},
                {"dest", WidgetRegistry.NAV},
                {"speed", WidgetRegistry.NAV},
                {"media", WidgetRegistry.MEDIA},
                {"apps", WidgetRegistry.APPS},
        };
        for (String[] m : fold) {
            report(m[1].equals(WidgetRegistry.migrate(m[0])),
                    "老 id " + m[0] + " → " + m[1], WidgetRegistry.migrate(m[0]));
        }

        // 新 id 原样通过（media / apps 同时是老 id 与新 id，identity 也已覆盖）
        String[] own = {WidgetRegistry.TIME, WidgetRegistry.SYS, WidgetRegistry.NAV};
        for (String id : own) {
            report(id.equals(WidgetRegistry.migrate(id)), "新 id " + id + " 原样通过",
                    WidgetRegistry.migrate(id));
        }

        /*
         * m310（用户「重新定义音乐组件，123 三种布局」）：mini（小卡）与
         * lyric（歌词卡）不再是独立组件，而是 media 的两种形态（横排 / 歌词模式）。
         *
         * 旧断言写的是「mini/lyric 原样通过」，现在它们必须**折回 media** ——
         * 那位用户的桌面上如果摆着 mini 或 lyric，折回才能保住内容
         * （返回 null 会让那张卡整个消失）。
         */
        for (String old : new String[]{WidgetRegistry.MINI, WidgetRegistry.LYRIC}) {
            report(WidgetRegistry.MEDIA.equals(WidgetRegistry.migrate(old)),
                    "老 id " + old + " → media（m310 合并为三形态）", WidgetRegistry.migrate(old));
        }

        // 未知 id 落 null：桌面宁缺一格，不能崩
        report(WidgetRegistry.migrate("no_such_widget") == null, "未知 id → null", "null");
        report(WidgetRegistry.migrate(null) == null, "null → null", "null");

        // labelOf 对未知 id 退回原 id 而不是 null/崩溃（菜单里要显示）
        report("no_such_widget".equals(WidgetRegistry.labelOf("no_such_widget")),
                "labelOf 未知 id 退回原 id", WidgetRegistry.labelOf("no_such_widget"));

        System.out.println("SUMMARY registry_migrate " + pass + " " + fail);
        System.out.println("组件迁移检查：" + pass + " 通过 / " + fail + " 失败");
        if (fail > 0) System.exit(1);
    }

    private static void report(boolean ok, String name, String got) {
        if (ok) {
            pass++;
            System.out.println("PASS  " + name + "  [" + got + "]");
        } else {
            fail++;
            System.out.println("FAIL  " + name + "  实际 " + got);
        }
    }
}
