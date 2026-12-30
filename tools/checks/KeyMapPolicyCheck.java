import cn.aomcarfiled.data.KeyMapPolicy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * m506：方向键映射纯规则断言（键码→动作、串解析、覆盖/禁用）。
 * 不依赖 Android，直接跑；对应需求「参考嘟嘟哈弗增加方控映射」。
 */
public class KeyMapPolicyCheck {

    /** 读源码文本（m706 起用于"生命周期/迁移"类结构断言）。 */
    private static String read(String rel) {
        try {
            return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(rel)),
                    java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    private static int passed, failed;

    private static boolean containsInt(int[] arr, int v) {
        if (arr == null) return false;
        for (int x : arr) if (x == v) return true;
        return false;
    }

    private static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (ok) passed++; else failed++;
    }

    /** 读源码文本做接线断言（读不到返回空串，让对应断言自然失败）。 */
    private static String src2(String rel) {
        try {
            return new String(Files.readAllBytes(Paths.get(rel)), StandardCharsets.UTF_8);
        } catch (Throwable t) {
            return "";
        }
    }

    public static void main(String[] args) {
        // 1. 默认表：未配置时任何键都是「不执行」
        check("未配置时任意键都无动作",
                KeyMapPolicy.actionFor(KeyMapPolicy.KEY_NEXT, "") == KeyMapPolicy.ACT_NONE
                        && KeyMapPolicy.actionFor(9999, null) == KeyMapPolicy.ACT_NONE);

        // 2. 键名与动作名有可读文案，未知键有兜底
        check("已知键有可读名字、未知键兜底",
                "下一曲".equals(KeyMapPolicy.keyLabel(KeyMapPolicy.KEY_NEXT))
                        && "上一曲".equals(KeyMapPolicy.keyLabel(KeyMapPolicy.KEY_PREV))
                        && KeyMapPolicy.keyLabel(12345).contains("12345"));
        check("动作名覆盖媒体/桌面/禁用",
                "播放 / 暂停".equals(KeyMapPolicy.actionLabel(KeyMapPolicy.ACT_PLAY_PAUSE))
                        && "返回桌面".equals(KeyMapPolicy.actionLabel(KeyMapPolicy.ACT_HOME))
                        && "禁用".equals(KeyMapPolicy.actionLabel(KeyMapPolicy.ACT_NONE)));

        // 3. 写入/读回：键码在前、动作码在后；同一份规则顺序稳定
        String r = KeyMapPolicy.withRule("", KeyMapPolicy.KEY_NEXT, KeyMapPolicy.ACT_PLAY_PAUSE);
        check("写一条规则后能按原值读回",
                KeyMapPolicy.actionFor(KeyMapPolicy.KEY_NEXT, r) == KeyMapPolicy.ACT_PLAY_PAUSE);
        check("再写一条保持有序且不丢旧规则",
                r.equals("7:3")
                        && KeyMapPolicy.withRule(r, KeyMapPolicy.KEY_VOL_UP, KeyMapPolicy.ACT_VOL_UP)
                                .equals("1:4,7:3"));
        check("覆盖同一键只保留最新动作",
                KeyMapPolicy.withRule("1:4,7:3", 7, KeyMapPolicy.ACT_PREV).equals("1:4,7:1"));

        // 4. 显式禁用（动作 0）与「没配置」在动作执行上等价，但 hasRule 能区分
        String off = KeyMapPolicy.withRule("", 6, KeyMapPolicy.ACT_NONE);
        check("显式禁用仍保留规则但动作为 NONE",
                KeyMapPolicy.hasRule(6, off)
                        && KeyMapPolicy.actionFor(6, off) == KeyMapPolicy.ACT_NONE);
        check("未配置的键 hasRule 为假",
                !KeyMapPolicy.hasRule(6, "7:3"));

        // 5. 坏数据容错：坏片段跳过，不让整张表清空
        final String dirty = "7:3,bad,1:xx,:4,2:";
        check("坏片段跳过、好片段保留",
                KeyMapPolicy.actionFor(7, dirty) == KeyMapPolicy.ACT_PLAY_PAUSE
                        && KeyMapPolicy.actionFor(1, dirty) == KeyMapPolicy.ACT_NONE);

        // 6. 越界动作码拒绝写入/编码，不污染表
        check("非法动作码不写入",
                KeyMapPolicy.withRule("7:3", 6, -1).equals("7:3")
                        && KeyMapPolicy.withRule("7:3", 6, 999).equals("7:3"));
        // m693：车管回调键码不保证为正数，负键码也要能存能读（原「负键码不写入」已按新语义翻转）
        String negRule = KeyMapPolicy.withRule("7:3", -5, KeyMapPolicy.ACT_NEXT);
        check("m693 负键码可写入并可读回",
                negRule.equals("-5:2,7:3")
                        && KeyMapPolicy.actionFor(-5, negRule) == KeyMapPolicy.ACT_NEXT);
        check("m693 显示表接受负键码",
                KeyMapPolicy.addShown("", -5).equals("-5")
                        && KeyMapPolicy.decodeShown("-5,7").contains(-5));
        String kme = src2("app/src/main/java/cn/aomcarfiled/svc/KeyMapEngine.java");
        check("m693/m756 设置页不再展示「执行结果」诊断行",
                !src2("app/src/main/java/cn/aomcarfiled/settings/Pages.java")
                        .contains("a.infoRow(\"执行结果\""));
        check("m693 引擎记录诊断并落 RuntimeLog",
                kme.contains("lastKeyText") && kme.contains("RuntimeLog.event(\"keymap\"")
                        && kme.contains("setDiagListener"));

        // 7. decode/encode 往返一致
        String src = "1:4,6:2,7:1,31:6,32:0";
        check("decode 后 encode 往返一致",
                KeyMapPolicy.encode(KeyMapPolicy.decode(src)).equals(src));

        // 8. 已知键列表包含远峰主机的八个方控键
        int[] keys = KeyMapPolicy.knownKeys();
        boolean allKnown = keys.length == 8;
        for (int k : keys) {
            if (KeyMapPolicy.keyLabel(k).startsWith("键码")) allKnown = false;
        }
        check("内置八个远峰方控键都有键名", allKnown);

        // 9. m666/m667：显示键列表（删键 / 录制加键；默认空，不铺内置键）
        check("m667 默认显示表 = 空（只显示用户录制的键）",
                KeyMapPolicy.decodeShown(KeyMapPolicy.defaultShown()).isEmpty());
        check("m667 空串解析为空表",
                KeyMapPolicy.decodeShown("").isEmpty()
                        && KeyMapPolicy.decodeShown(null).isEmpty());
        check("m666 删键后不再出现",
                !KeyMapPolicy.decodeShown(
                        KeyMapPolicy.removeShown("1,2,6,7", 6)).contains(6));
        check("m666 录制加键后进表、去重、升序",
                KeyMapPolicy.addShown("1,2,7", 6).equals("1,2,6,7")
                        && KeyMapPolicy.addShown("1,2,6", 6).equals("1,2,6"));
        check("m666 坏片段跳过",
                KeyMapPolicy.decodeShown("1,bad,7,,2").equals(
                        java.util.Arrays.asList(1, 2, 7)));
        check("m666 内置键/自定义键区分",
                !KeyMapPolicy.isCustomKey(KeyMapPolicy.KEY_PREV)
                        && KeyMapPolicy.isCustomKey(999));
        String page = src2("app/src/main/java/cn/aomcarfiled/settings/Pages.java");
        check("m667 列表由 shown 驱动 + 删键清映射 + 不回退内置键",
                page.contains("Prefs.keyMapShown(a)")
                        && page.contains("从列表删除此键")
                        && !page.contains("恢复默认按键列表")
                        && page.contains("KeyMapPolicy.addShown(cur, keyCode)"));
        check("m667 空列表时不画「按键映射」分组",
                page.contains("if (rows.length > 0)")
                        && page.contains("cn.aomcarfiled.ui.SettingsGroup.group(list, \"按键映射\", rows)"));

        /*
         * ---- m706：录制态生命周期 / 老用户迁移 / 删除语义 ----
         */
        String engine = read("app/src/main/java/cn/aomcarfiled/svc/KeyMapEngine.java");
        check("m706 录制态有 15s 自动超时兜底",
                engine.contains("CAPTURE_TIMEOUT_MS = 15000L")
                        && engine.contains("postDelayed(captureTimeout, CAPTURE_TIMEOUT_MS)"));
        check("m706 stopCapture 同时撤掉超时定时器（不是只清引用）",
                engine.contains("removeCallbacks(captureTimeout)"));
        String settings = read("app/src/main/java/cn/aomcarfiled/SettingsActivity.java");
        check("m706 设置页销毁时撤录制态（否则下一次方向盘键被吞 + Activity 泄漏）",
                settings.contains("KeyMapEngine.get().stopCapture()"));
        String prefs = read("app/src/main/java/cn/aomcarfiled/data/Prefs.java");
        check("m706 老用户 shown 迁移幂等且跳过 key:0 幽灵项",
                prefs.contains("migrateKeyMapShown666")
                        && prefs.contains("keymap_shown_migrated")
                        && prefs.contains("ACT_NONE")
                        && prefs.contains("encodeShown"));
        String app = read("app/src/main/java/cn/aomcarfiled/AppDisplay.java");
        check("m706 迁移在启动路径执行一次（早于设置页读 shown）",
                app.contains("Prefs.migrateKeyMapShown666(this)"));
        String pages = read("app/src/main/java/cn/aomcarfiled/settings/Pages.java");
        check("m706 列表删除 = 真正移除条目（不再留 key:0）",
                pages.contains("rulesMap.remove(keyCode)")
                        && pages.contains("KeyMapPolicy.encode(rulesMap)"));

        /*
         * ---- m711：先保证"能生效"—— 输入通道可见 + 进页重试挂载 ----
         */
        String eng711 = read("app/src/main/java/cn/aomcarfiled/svc/KeyMapEngine.java");
        check("m711 引擎提供输入通道状态文案（区分未开开关/无 so/未挂载）",
                eng711.contains("public String attachStateText()")
                        && eng711.contains("无车管 so")
                        && eng711.contains("方控开关未打开"));
        check("m711 挂载成功/失败都写 RuntimeLog 并刷诊断行",
                eng711.contains("RuntimeLog.event(\"keymap\", \"attached\")")
                        && eng711.contains("attach skip: "));
        String pages711 = read("app/src/main/java/cn/aomcarfiled/settings/Pages.java");
        check("m711/m756 进页时重试挂载（诊断卡片已按用户要求移除）",
                pages711.contains("engine.ensureAttached(a);")
                        && !pages711.contains("\"按键诊断\""));

        /*
         * ---- m712：按键探针（方向盘"空白键"能不能映射，取决于车管是否上报其键码）----
         */
        check("m712 引擎记录最近按键码（去重保序、上限 8）",
                eng711.contains("probedKeysText()")
                        && eng711.contains("PROBE_MAX = 8")
                        && eng711.contains("private boolean noteProbed(int keyCode)"));
        check("m712 每个按下事件都先记探针再走映射（含录制态）",
                eng711.indexOf("noteProbed(keyCode);") > 0
                        && eng711.indexOf("noteProbed(keyCode);") < eng711.indexOf("return perform(c, keyCode);"));
        check("m712/m756 设置页不再展示「最近按键码」诊断行",
                !pages711.contains("a.infoRow(\"最近按键码\""));

        // ---- m721：系统键通道（不依赖车管 so） ----
        check("m721 系统键码空间 10000+KeyEvent，与车管码不冲突",
                KeyMapPolicy.SYS_BASE == 10000
                        && KeyMapPolicy.sysKey(87) == 10087
                        && KeyMapPolicy.isSystemKey(10087)
                        && !KeyMapPolicy.isSystemKey(7));
        check("m721 只有方控类标准键进映射（方向键/回车必须放行）",
                KeyMapPolicy.isSteeringSystemKey(87)
                        && KeyMapPolicy.isSteeringSystemKey(24)
                        && KeyMapPolicy.isSteeringSystemKey(79)
                        && !KeyMapPolicy.isSteeringSystemKey(20)
                        && !KeyMapPolicy.isSteeringSystemKey(66));
        check("m721 系统键有可读名字",
                KeyMapPolicy.keyLabel(10087).contains("系统键")
                        && KeyMapPolicy.keyLabel(10087).contains("下一曲"));
        check("m721 未配置的键必须放行（否则会把音量/媒体键全吞掉）",
                KeyMapPolicy.hasRule(10087, "7:2") == false
                        && KeyMapPolicy.hasRule(10087, "10087:2"));
        String engineSrc = read("app/src/main/java/cn/aomcarfiled/svc/KeyMapEngine.java");
        check("m721 引擎提供 handleSystemKey 且未映射时返回 false",
                engineSrc.contains("public boolean handleSystemKey(Context c, int androidKeyCode)")
                        && engineSrc.contains("return false;"));
        for (String f : new String[]{"HomeActivity", "AppDrawerActivity"}) {
            String act = read("app/src/main/java/cn/aomcarfiled/" + f + ".java");
            check("m721 " + f + " 接住 dispatchKeyEvent",
                    act.contains("public boolean dispatchKeyEvent(android.view.KeyEvent e)")
                            && act.contains("handleSystemKey(this, e.getKeyCode())"));
        }

        // ---- m722：方控动作精简为三项（暂停音乐 / 返回桌面 / 返回） ----
        int[] def = KeyMapPolicy.DEFAULT_ACTIONS;
        check("m722 默认动作只有三项",
                def != null && def.length == 3);
        check("m722 三项分别是 暂停音乐 / 返回桌面 / 返回",
                def[0] == KeyMapPolicy.ACT_PLAY_PAUSE
                        && def[1] == KeyMapPolicy.ACT_HOME
                        && def[2] == KeyMapPolicy.ACT_BACK);
        check("m722 选单不再提供 上一曲/下一曲/音量/抽屉",
                !containsInt(def, KeyMapPolicy.ACT_PREV)
                        && !containsInt(def, KeyMapPolicy.ACT_NEXT)
                        && !containsInt(def, KeyMapPolicy.ACT_VOL_UP)
                        && !containsInt(def, KeyMapPolicy.ACT_VOL_DOWN)
                        && !containsInt(def, KeyMapPolicy.ACT_DRAWER));
        check("m722 砍选项不砍能力：全量动作码仍可解析",
                KeyMapPolicy.actionLabel(KeyMapPolicy.ACT_PREV).equals("上一曲")
                        && KeyMapPolicy.actionLabel(KeyMapPolicy.ACT_DRAWER).length() > 0);
        check("m722 方控选单文案把播放暂停说成「暂停音乐（再按继续）」",
                KeyMapPolicy.keyMapActionLabel(KeyMapPolicy.ACT_PLAY_PAUSE).contains("暂停音乐")
                        && KeyMapPolicy.keyMapActionLabel(KeyMapPolicy.ACT_HOME).equals("返回桌面")
                        && KeyMapPolicy.keyMapActionLabel(KeyMapPolicy.ACT_BACK).equals("返回"));
        String pages722 = read("app/src/main/java/cn/aomcarfiled/settings/Pages.java");
        check("m722 面板改用 DEFAULT_ACTIONS + 专用文案",
                pages722.contains("cn.aomcarfiled.data.KeyMapPolicy.DEFAULT_ACTIONS")
                        && pages722.contains("keyMapActionLabel(act)"));

        /*
         * ---- m723：方控诊断瘦身（用户「方控里面不需要这么多冲突诊断」）----
         *
         * 用户嫌的不是"有诊断"，是"诊断把页面撑满了却答不了问题"：一屏里既有
         * 五个诊断行、又有整段 UnsatisfiedLinkError 堆栈、还有永远挂着的无 root 报错。
         * 这三条断言把"瘦身"钉死：行数、文案长度、空冲突组不显示。
         */
        String pages723 = read("app/src/main/java/cn/aomcarfiled/settings/Pages.java");
        check("m723/m756 按键诊断分组已移除",
                !pages723.contains("\"按键诊断\"")
                        && !pages723.contains("a.infoRow(\"最近一次按键\"")
                        && !pages723.contains("a.infoRow(\"系统键通道\""));
        int at723 = eng711.indexOf("public String attachStateText()");
        int atEnd723 = at723 < 0 ? -1 : eng711.indexOf("public String probedKeysText()", at723);
        String body723 = (at723 < 0 || atEnd723 < 0) ? "" : eng711.substring(at723, atEnd723);
        check("m723 输入通道不再展开异常堆栈（结论一句 + 缺哪个库）",
                body723.contains("未挂载：无车管 so（libcarservice2-jni.so）")
                        && !body723.contains("loadError()"));
        check("m726 按键冲突模块已移除（不再保留 root 停用面板）",
                !pages723.contains("renderKeyConflict")
                        && !pages723.contains("按键冲突"));

        /*
         * ---- m724：不 root 的按键通道（用户「之前氢桌面也没root」）----
         *
         * 车管 JNI 缺 so 就全灭；氢桌面那类桌面走的是无障碍按键过滤，不需要 root。
         * 断言钉住三件事：无障碍真的申请了按键过滤、准入表比 dispatchKeyEvent 那条宽、
         * 媒体键通道只在用户配过系统键时才激活（否则会抢走原车音乐的媒体键）。
         */
        String a11yXml = read("app/src/main/res/xml/accessibility_nav.xml");
        check("m724 无障碍声明申请按键过滤（canRequestFilterKeyEvents）",
                a11yXml.contains("canRequestFilterKeyEvents=\"true\"")
                        && a11yXml.contains("flagRequestFilterKeyEvents"));
        String a11ySvc = read("app/src/main/java/cn/aomcarfiled/svc/NavAccessibilityService.java");
        check("m724 无障碍服务实现 onKeyEvent 并消费已配置的键",
                a11ySvc.contains("protected boolean onKeyEvent(KeyEvent event)")
                        && a11ySvc.contains("handleA11yKey(this, event.getKeyCode())")
                        && a11ySvc.contains("FLAG_REQUEST_FILTER_KEY_EVENTS"));
        check("m724 无障碍准入放宽到方向键，但仍排除 HOME/BACK/RECENTS/POWER",
                KeyMapPolicy.isA11yKey(KeyMapPolicy.KC_DPAD_LEFT)
                        && !KeyMapPolicy.isA11yKey(KeyMapPolicy.KC_HOME)
                        && !KeyMapPolicy.isA11yKey(KeyMapPolicy.KC_BACK)
                        && !KeyMapPolicy.isA11yKey(KeyMapPolicy.KC_APP_SWITCH)
                        && !KeyMapPolicy.isA11yKey(KeyMapPolicy.KC_POWER));
        check("m724 媒体键通道只在配过系统键时才激活（不默认抢原车媒体键）",
                eng711.contains("ensureMediaSession")
                        && eng711.contains("KeyMapPolicy.hasSystemRule(Prefs.keyMapRules(app))")
                        && KeyMapPolicy.hasSystemRule("10087:2")
                        && !KeyMapPolicy.hasSystemRule("7:2"));
        check("m724 诊断行合并三条来源并区分「开了没连上」",
                eng711.contains("public String channelText()")
                        && eng711.contains("无障碍已开启但未连上"));

        System.out.println("SUMMARY keymappolicy " + passed + " " + failed);
        // 失败必须非 0 退出：run.sh 依赖退出码判定，否则失败会被印成全部通过
        if (failed > 0) System.exit(1);
        System.exit(failed == 0 ? 0 : 1);
    }
}
