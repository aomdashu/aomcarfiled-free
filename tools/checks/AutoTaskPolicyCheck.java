import cn.aomcarfiled.data.AutoTaskPolicy;

/**
 * m516：自动任务（计划任务）纯规则断言。
 * 对应需求「自动任务参考嘟嘟更新」：触发条件/动作编码、周期、包名校验、任务字段校验。
 */
public class AutoTaskPolicyCheck {

    /** 读源码文本（m705 起用它做"执行器结构"断言）。 */
    private static String read(String rel) {
        try {
            return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(rel)),
                    java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    private static int passed, failed;

    private static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (ok) passed++; else failed++;
    }

    public static void main(String[] args) {
        // 1. 触发条件清单：启动桌面 + WIFI 四态 + 启动/关闭应用 + 计时器
        // m564：删系统启动触发、计时器由 2/5/10 分钟三档改为 1~30 秒单个计时器。
        int[] trig = AutoTaskPolicy.triggerIds();
        check("触发条件共 8 种（无系统启动/屏幕，含启动关闭应用与计时器）",
                trig.length == 8);
        check("系统启动触发已删", !AutoTaskPolicy.validTrigger(AutoTaskPolicy.LEGACY_TRIG_BOOT)
                && !AutoTaskPolicy.isBootTrigger(AutoTaskPolicy.LEGACY_TRIG_BOOT));
        check("包含启动桌面", AutoTaskPolicy.validTrigger(AutoTaskPolicy.TRIG_DESKTOP_START)
                && "启动桌面".equals(AutoTaskPolicy.triggerLabel(AutoTaskPolicy.TRIG_DESKTOP_START)));
        check("屏幕点亮/关闭已移除", !AutoTaskPolicy.validTrigger(201)
                && !AutoTaskPolicy.validTrigger(202));
        check("包含启动应用与关闭应用", AutoTaskPolicy.validTrigger(AutoTaskPolicy.TRIG_APP_FRONT)
                && AutoTaskPolicy.validTrigger(AutoTaskPolicy.TRIG_APP_EXIT)
                && "启动应用".equals(AutoTaskPolicy.triggerLabel(AutoTaskPolicy.TRIG_APP_FRONT))
                && "关闭应用".equals(AutoTaskPolicy.triggerLabel(AutoTaskPolicy.TRIG_APP_EXIT)));
        check("包含 WIFI 打开/关闭/已连接/未连接",
                AutoTaskPolicy.validTrigger(AutoTaskPolicy.TRIG_WIFI_ON)
                        && AutoTaskPolicy.validTrigger(AutoTaskPolicy.TRIG_WIFI_OFF)
                        && AutoTaskPolicy.validTrigger(AutoTaskPolicy.TRIG_WIFI_CONNECTED)
                        && AutoTaskPolicy.validTrigger(AutoTaskPolicy.TRIG_WIFI_DISCONNECTED));
        check("包含计时器 1~30 秒（无旧 2/5/10 分钟档）",
                AutoTaskPolicy.validTrigger(AutoTaskPolicy.TRIG_TIMER)
                        && !AutoTaskPolicy.validTrigger(302)
                        && !AutoTaskPolicy.validTrigger(303)
                        && AutoTaskPolicy.validTimerSec("1")
                        && AutoTaskPolicy.validTimerSec("30")
                        && !AutoTaskPolicy.validTimerSec("0")
                        && !AutoTaskPolicy.validTimerSec("31")
                        && !AutoTaskPolicy.validTimerSec("abc"));
        check("计时器档位 1/2/3/4/5/10/15/20/30 秒",
                AutoTaskPolicy.timerSeconds().length == 9
                        && AutoTaskPolicy.timerSeconds()[0] == 1
                        && AutoTaskPolicy.timerSeconds()[8] == 30);
        check("未知触发 id 判无效", !AutoTaskPolicy.validTrigger(999) && !AutoTaskPolicy.validTrigger(-1));

        // 2. 动作清单
        int[] act = AutoTaskPolicy.actionIds();
        check("动作共 6 种", act.length == 6);
        check("打开应用/返回桌面/结束应用均有效",
                AutoTaskPolicy.validAction(AutoTaskPolicy.ACT_OPEN_APP)
                        && AutoTaskPolicy.validAction(AutoTaskPolicy.ACT_HOME)
                        && AutoTaskPolicy.validAction(AutoTaskPolicy.ACT_KILL_APP));
        check("媒体播放暂停/上一首/下一首均有效",
                AutoTaskPolicy.validAction(AutoTaskPolicy.ACT_MEDIA_TOGGLE)
                        && AutoTaskPolicy.validAction(AutoTaskPolicy.ACT_MEDIA_PREV)
                        && AutoTaskPolicy.validAction(AutoTaskPolicy.ACT_MEDIA_NEXT));
        check("未知动作 id 判无效", !AutoTaskPolicy.validAction(888));

        // 3. 周期语义
        check("计时器为周期触发",
                AutoTaskPolicy.isPeriodicTrigger(AutoTaskPolicy.TRIG_TIMER));
        check("事件型触发非周期",
                !AutoTaskPolicy.isPeriodicTrigger(AutoTaskPolicy.TRIG_DESKTOP_START)
                        && !AutoTaskPolicy.isPeriodicTrigger(AutoTaskPolicy.TRIG_APP_EXIT)
                        && !AutoTaskPolicy.isPeriodicTrigger(AutoTaskPolicy.TRIG_WIFI_CONNECTED));
        check("计时器周期毫秒数按秒数准确：1 秒=1000、5 秒=5000、30 秒=30000",
                AutoTaskPolicy.timerPeriodMs("1") == 1000L
                        && AutoTaskPolicy.timerPeriodMs("5") == 5000L
                        && AutoTaskPolicy.timerPeriodMs("30") == 30000L
                        && AutoTaskPolicy.timerPeriodMs("0") == 0L
                        && AutoTaskPolicy.timerPeriodMs("31") == 0L);
        check("事件型触发无计时器周期", AutoTaskPolicy.timerPeriodMs("") == 0L);

        // 4. 需要包名的动作
        check("打开应用与结束应用需要包名",
                AutoTaskPolicy.actionNeedsPkg(AutoTaskPolicy.ACT_OPEN_APP)
                        && AutoTaskPolicy.actionNeedsPkg(AutoTaskPolicy.ACT_KILL_APP));
        check("返回桌面与媒体动作不需要包名",
                !AutoTaskPolicy.actionNeedsPkg(AutoTaskPolicy.ACT_HOME)
                        && !AutoTaskPolicy.actionNeedsPkg(AutoTaskPolicy.ACT_MEDIA_TOGGLE)
                        && !AutoTaskPolicy.actionNeedsPkg(AutoTaskPolicy.ACT_MEDIA_PREV)
                        && !AutoTaskPolicy.actionNeedsPkg(AutoTaskPolicy.ACT_MEDIA_NEXT));

        // 5. 校验组合
        check("完整合法任务校验通过",
                AutoTaskPolicy.validate(AutoTaskPolicy.TRIG_WIFI_CONNECTED,
                        AutoTaskPolicy.ACT_OPEN_APP, "com.autonavi.amapauto", 5) == null);
        check("返回桌面延时 0 校验通过",
                AutoTaskPolicy.validate(AutoTaskPolicy.TRIG_DESKTOP_START,
                        AutoTaskPolicy.ACT_HOME, "", 0) == null);
        check("需要包名动作缺包名被拦",
                AutoTaskPolicy.validate(AutoTaskPolicy.TRIG_WIFI_OFF,
                        AutoTaskPolicy.ACT_OPEN_APP, "", 0) != null);
        check("非法包名被拦",
                AutoTaskPolicy.validate(AutoTaskPolicy.TRIG_WIFI_OFF,
                        AutoTaskPolicy.ACT_KILL_APP, "com.a;reboot", 0) != null
                        && !AutoTaskPolicy.validPkg("com.a;reboot"));
        check("合法包名通过", AutoTaskPolicy.validPkg("com.autonavi.amapauto"));
        check("延时越界被拦",
                AutoTaskPolicy.validate(AutoTaskPolicy.TRIG_TIMER,
                        AutoTaskPolicy.ACT_HOME, "", -1) != null
                        && AutoTaskPolicy.validate(AutoTaskPolicy.TRIG_TIMER,
                        AutoTaskPolicy.ACT_HOME, "", AutoTaskPolicy.MAX_DELAY_SEC + 1) != null);
        check("延时上限本身合法",
                AutoTaskPolicy.validate(AutoTaskPolicy.TRIG_TIMER,
                        AutoTaskPolicy.ACT_HOME, "", AutoTaskPolicy.MAX_DELAY_SEC) == null);

        // 6. 触发匹配与任务上限
        check("触发匹配按 id 相等",
                AutoTaskPolicy.matches(AutoTaskPolicy.TRIG_WIFI_ON, AutoTaskPolicy.TRIG_WIFI_ON)
                        && !AutoTaskPolicy.matches(AutoTaskPolicy.TRIG_WIFI_ON, AutoTaskPolicy.TRIG_WIFI_OFF));
        check("任务上限 12 项", AutoTaskPolicy.MAX_TASKS == 12);

        // 7. 显示名
        check("触发显示名正确：计时器带秒数",
                "计时器 5 秒".equals(AutoTaskPolicy.triggerLabel(
                        AutoTaskPolicy.TRIG_TIMER, "5"))
                        && "计时器".equals(AutoTaskPolicy.triggerLabel(AutoTaskPolicy.TRIG_TIMER)));
        check("动作显示名正确",
                "打开应用".equals(AutoTaskPolicy.actionLabel(AutoTaskPolicy.ACT_OPEN_APP))
                        && "音乐下一首".equals(AutoTaskPolicy.actionLabel(AutoTaskPolicy.ACT_MEDIA_NEXT)));

        // 8. m532：步骤序列（更简化——触发 + 一串步骤）
        // m564：返回桌面排添加列表首位（用户要求默认置顶），其余顺序不变。
        check("新建步骤可选 7 种（返回桌面置顶：桌面/延时/应用/热点/关闭应用/蓝牙/无障碍）",
                AutoTaskPolicy.editableStepTypes().length == 7
                        && AutoTaskPolicy.editableStepTypes()[0] == AutoTaskPolicy.STEP_HOME
                        && AutoTaskPolicy.editableStepTypes()[1] == AutoTaskPolicy.STEP_DELAY
                        && AutoTaskPolicy.editableStepTypes()[2] == AutoTaskPolicy.STEP_OPEN_APP
                        && AutoTaskPolicy.editableStepTypes()[3] == AutoTaskPolicy.STEP_HOTSPOT_ON
                        && AutoTaskPolicy.editableStepTypes()[4] == AutoTaskPolicy.STEP_KILL_APP
                        && AutoTaskPolicy.editableStepTypes()[5] == AutoTaskPolicy.STEP_BLUETOOTH_ON
                        && AutoTaskPolicy.editableStepTypes()[6] == AutoTaskPolicy.STEP_ACCESSIBILITY);
        // 示例串：启动桌面 → 延时5 → 打开高德 → 打开热点 → 返回桌面
        String demo = AutoTaskPolicy.buildSteps(
                new int[]{AutoTaskPolicy.STEP_DELAY, AutoTaskPolicy.STEP_OPEN_APP,
                        AutoTaskPolicy.STEP_HOTSPOT_ON, AutoTaskPolicy.STEP_HOME},
                new String[]{"5", "com.autonavi.amapauto", "", ""});
        check("步骤串编解码往返", "d:5;o:com.autonavi.amapauto;h:;m:".equals(demo)
                && AutoTaskPolicy.splitSteps(demo).length == 4);
        check("步骤类型码/参数解析正确",
                AutoTaskPolicy.stepType('d') == AutoTaskPolicy.STEP_DELAY
                        && AutoTaskPolicy.stepType('o') == AutoTaskPolicy.STEP_OPEN_APP
                        && AutoTaskPolicy.stepType('h') == AutoTaskPolicy.STEP_HOTSPOT_ON
                        && AutoTaskPolicy.stepType('m') == AutoTaskPolicy.STEP_HOME
                        && AutoTaskPolicy.stepType('k') == AutoTaskPolicy.STEP_KILL_APP
                        && "com.x".equals(AutoTaskPolicy.stepItemArg("o:com.x")));
        check("整串可读文案含顺序箭头", AutoTaskPolicy.describeSteps(demo).contains(" → ")
                && AutoTaskPolicy.describeSteps(demo).contains("打开热点")
                && AutoTaskPolicy.describeSteps(demo).contains("返回桌面"));
        check("合法步骤串校验通过", AutoTaskPolicy.validateSteps(demo) == null);
        check("空步骤串校验被拦", AutoTaskPolicy.validateSteps("") != null);
        // m689（用户「延时从 0s 开始」）：d:0 合法，负数/非法被拦
        check("m689 延时0步骤合法、负数被拦",
                AutoTaskPolicy.validateSteps("d:0;m:") == null
                        && AutoTaskPolicy.validateSteps("d:-1;m:") != null);
        check("打开应用缺包名被拦", AutoTaskPolicy.validateSteps("o:;m:") != null);
        check("未知步骤码被拦", AutoTaskPolicy.validateSteps("z:;m:") != null);
        check("延时解析夹到上限与下限",
                AutoTaskPolicy.parseDelay("30") == 30
                        && AutoTaskPolicy.parseDelay("-5") == 0
                        && AutoTaskPolicy.parseDelay("999999") == AutoTaskPolicy.MAX_DELAY_SEC
                        && AutoTaskPolicy.parseDelay("x") == 0);
        // 老任务迁移：action=open app + delay5 → d:5;o:包名；返回桌面 → m:
        String migratedOpen = AutoTaskPolicy.legacyActionToSteps(
                AutoTaskPolicy.ACT_OPEN_APP, "com.autonavi.amapauto", 5);
        String migratedHome = AutoTaskPolicy.legacyActionToSteps(AutoTaskPolicy.ACT_HOME, "", 0);
        check("老打开应用任务带延时迁移正确", "d:5;o:com.autonavi.amapauto".equals(migratedOpen));
        check("老返回桌面任务迁移正确", "m:".equals(migratedHome));
        String migratedMedia = AutoTaskPolicy.legacyActionToSteps(AutoTaskPolicy.ACT_MEDIA_NEXT, "", 0);
        check("老媒体任务也能迁移（功能不删）", "n:".equals(migratedMedia));

        // m545：参考乐酷补蓝牙/无障碍两步——新码往返、标签、校验均正确，且老码不变位。
        check("m545 新步骤码 b/a 往返正确",
                AutoTaskPolicy.stepCode(AutoTaskPolicy.STEP_BLUETOOTH_ON) == 'b'
                        && AutoTaskPolicy.stepCode(AutoTaskPolicy.STEP_ACCESSIBILITY) == 'a'
                        && AutoTaskPolicy.stepType('b') == AutoTaskPolicy.STEP_BLUETOOTH_ON
                        && AutoTaskPolicy.stepType('a') == AutoTaskPolicy.STEP_ACCESSIBILITY);
        check("m545 新步骤标签正确",
                "打开蓝牙".equals(AutoTaskPolicy.stepLabel("b:"))
                        && "无障碍设置".equals(AutoTaskPolicy.stepLabel("a:")));
        check("m545 蓝牙/无障碍串校验通过，老码仍有效",
                AutoTaskPolicy.validateSteps("b:;a:") == null
                        && AutoTaskPolicy.validateSteps("d:3;o:com.x;h:;m:;k:com.y;t:;p:;n:") == null);

        // m563：两类自动任务——开机类（autoHome 收尾）+ 触发类（启动/关闭应用按包名 pidof 探测）。
        check("m563 启动应用触发有效且显示名正确",
                AutoTaskPolicy.validTrigger(AutoTaskPolicy.TRIG_APP_FRONT)
                        && "启动应用".equals(AutoTaskPolicy.triggerLabel(AutoTaskPolicy.TRIG_APP_FRONT)));
        check("m563 关闭应用触发有效且显示名正确",
                AutoTaskPolicy.validTrigger(AutoTaskPolicy.TRIG_APP_EXIT)
                        && "关闭应用".equals(AutoTaskPolicy.triggerLabel(AutoTaskPolicy.TRIG_APP_EXIT)));
        check("m563 仅启动/关闭应用触发需要包名参数",
                AutoTaskPolicy.triggerNeedsPkg(AutoTaskPolicy.TRIG_APP_FRONT)
                        && AutoTaskPolicy.triggerNeedsPkg(AutoTaskPolicy.TRIG_APP_EXIT)
                        && AutoTaskPolicy.isAppProcessTrigger(AutoTaskPolicy.TRIG_APP_EXIT)
                        && !AutoTaskPolicy.triggerNeedsPkg(AutoTaskPolicy.TRIG_DESKTOP_START)
                        && !AutoTaskPolicy.isAppProcessTrigger(AutoTaskPolicy.TRIG_WIFI_ON));
        // 触发值校验：启动/关闭应用必须有合法包名；其它触发不校验（传空也合法）。
        check("m563 应用进程触发缺包名被拦、合法包名通过",
                AutoTaskPolicy.validateTriggerValue(AutoTaskPolicy.TRIG_APP_FRONT, "") != null
                        && AutoTaskPolicy.validateTriggerValue(AutoTaskPolicy.TRIG_APP_EXIT, "com.a;b") != null
                        && AutoTaskPolicy.validateTriggerValue(AutoTaskPolicy.TRIG_APP_FRONT,
                                "com.baidu.carlifevehicle") == null);
        check("m563 非应用进程触发不校验触发值",
                AutoTaskPolicy.validateTriggerValue(AutoTaskPolicy.TRIG_DESKTOP_START, "") == null
                        && AutoTaskPolicy.validateTriggerValue(AutoTaskPolicy.TRIG_WIFI_OFF, null) == null);
        check("m564 计时器触发值 1~30 秒校验",
                AutoTaskPolicy.validateTriggerValue(AutoTaskPolicy.TRIG_TIMER, "1") == null
                        && AutoTaskPolicy.validateTriggerValue(AutoTaskPolicy.TRIG_TIMER, "30") == null
                        && AutoTaskPolicy.validateTriggerValue(AutoTaskPolicy.TRIG_TIMER, "0") != null
                        && AutoTaskPolicy.validateTriggerValue(AutoTaskPolicy.TRIG_TIMER, "31") != null
                        && AutoTaskPolicy.validateTriggerValue(AutoTaskPolicy.TRIG_TIMER, "") != null);
        // 带包名的触发匹配：CarLife 案例——只有 com.baidu.carlifevehicle 命中，高德不命中。
        check("m563 应用进程触发按包名精确匹配",
                AutoTaskPolicy.matches(AutoTaskPolicy.TRIG_APP_FRONT, AutoTaskPolicy.TRIG_APP_FRONT,
                        "com.baidu.carlifevehicle", "com.baidu.carlifevehicle")
                        && AutoTaskPolicy.matches(AutoTaskPolicy.TRIG_APP_EXIT, AutoTaskPolicy.TRIG_APP_EXIT,
                        "com.baidu.carlifevehicle", "com.baidu.carlifevehicle")
                        && !AutoTaskPolicy.matches(AutoTaskPolicy.TRIG_APP_FRONT, AutoTaskPolicy.TRIG_APP_FRONT,
                        "com.baidu.carlifevehicle", "com.autonavi.amapauto")
                        && !AutoTaskPolicy.matches(AutoTaskPolicy.TRIG_APP_FRONT, AutoTaskPolicy.TRIG_APP_EXIT,
                        "com.baidu.carlifevehicle", "com.baidu.carlifevehicle"));
        // m564：计时器按秒数精确匹配——5 秒的计时器任务不能被 10 秒的事件带走。
        check("m564 计时器按秒数精确匹配",
                AutoTaskPolicy.matches(AutoTaskPolicy.TRIG_TIMER, AutoTaskPolicy.TRIG_TIMER, "5", "5")
                        && !AutoTaskPolicy.matches(AutoTaskPolicy.TRIG_TIMER, AutoTaskPolicy.TRIG_TIMER, "5", "10")
                        && !AutoTaskPolicy.matches(AutoTaskPolicy.TRIG_TIMER, AutoTaskPolicy.TRIG_DESKTOP_START, "5", "5"));
        // 普通触发不受包名影响：老的两参数 matches 仍按 id 相等。
        check("m563 普通触发匹配不受包名影响",
                AutoTaskPolicy.matches(AutoTaskPolicy.TRIG_DESKTOP_START, AutoTaskPolicy.TRIG_DESKTOP_START, null, null)
                        && !AutoTaskPolicy.matches(AutoTaskPolicy.TRIG_DESKTOP_START, AutoTaskPolicy.TRIG_TIMER, null, null));
        // pidof 命令拼装：合法包名生成命令，shell 元字符被拦（进程轮询的 su 注入防线）。
        check("m563 pidof 命令白名单",
                "pidof com.autonavi.amapauto".equals(
                        cn.aomcarfiled.data.StripPolicy.pidofCommand("com.autonavi.amapauto"))
                        && cn.aomcarfiled.data.StripPolicy.pidofCommand("com.a;reboot") == null
                        && cn.aomcarfiled.data.StripPolicy.pidofCommand("") == null);
        // m564：系统启动触发已删，isBootTrigger 恒假（设置页左页空壳）。
        check("m564 isBootTrigger 恒假（系统启动已删）",
                !AutoTaskPolicy.isBootTrigger(AutoTaskPolicy.LEGACY_TRIG_BOOT)
                        && !AutoTaskPolicy.isBootTrigger(AutoTaskPolicy.TRIG_DESKTOP_START)
                        && !AutoTaskPolicy.isBootTrigger(AutoTaskPolicy.TRIG_APP_FRONT)
                        && !AutoTaskPolicy.isBootTrigger(AutoTaskPolicy.TRIG_TIMER));
        // 历史任务清理判据：系统启动/屏幕/旧定时器清理，新计时器与其它触发保留。
        check("m564 历史任务清理判据正确",
                AutoTaskPolicy.isRetiredTask(AutoTaskPolicy.LEGACY_TRIG_BOOT, "")
                        && AutoTaskPolicy.isRetiredTask(201, "")
                        && AutoTaskPolicy.isRetiredTask(202, "")
                        && AutoTaskPolicy.isRetiredTask(302, "")
                        && AutoTaskPolicy.isRetiredTask(303, "")
                        && AutoTaskPolicy.isRetiredTask(AutoTaskPolicy.TRIG_TIMER, "0")
                        && !AutoTaskPolicy.isRetiredTask(AutoTaskPolicy.TRIG_TIMER, "5")
                        && !AutoTaskPolicy.isRetiredTask(AutoTaskPolicy.TRIG_DESKTOP_START, ""));
        // CarLife 省运存案例的完整步骤串：延时 180 秒 → 关高德。
        String carlifeSteps = AutoTaskPolicy.buildSteps(
                new int[]{AutoTaskPolicy.STEP_DELAY, AutoTaskPolicy.STEP_KILL_APP},
                new String[]{"180", "com.autonavi.amapauto"});
        check("m561 CarLife 省运存步骤串正确且合法",
                "d:180;k:com.autonavi.amapauto".equals(carlifeSteps)
                        && AutoTaskPolicy.validateSteps(carlifeSteps) == null
                        && AutoTaskPolicy.describeSteps(carlifeSteps).contains("关闭应用"));

        /*
         * ---- m705：执行器加固（在途门 / 迭代执行 / 轮询自愈 / pidof 三态）----
         *
         * 这四条都属"只能靠真机才发现"的行为，所以用源码结构 + 纯函数断言锁住：
         * 计时器重入（1 秒档叠加）、退避后轮询永不复活、pidof 127 被当成"进程不在"。
         */
        String eng = read("app/src/main/java/cn/aomcarfiled/svc/AutoTaskEngine.java");
        check("m705 任务级在途门存在（计时器 1 秒档不再叠加执行）",
                eng.contains("private final java.util.HashSet<String> inFlight")
                        && eng.contains("if (inFlight.contains(key))"));
        check("m705 在途门按任务 id 建键，跑完整条链才释放",
                eng.contains("private static String taskKey(JSONObject t)")
                        && eng.contains("inFlight.remove(key)"));
        check("m705 执行改为迭代 + 步数上限（手改超长 steps 不会压栈溢出）",
                eng.contains("private static final int MAX_STEPS = 32")
                        && eng.contains("while (true) {")
                        && eng.contains("step >= MAX_STEPS"));
        check("m705 轮询按剩余退避时间自愈重挂（30 分钟到期自动恢复）",
                eng.contains("RootGate.msUntilRetry(now)")
                        && eng.contains("main.postDelayed(this, wait + 1000L)"));
        String gate = read("app/src/main/java/cn/aomcarfiled/data/RootGate.java");
        check("m705 RootGate 暴露 msUntilRetry", gate.contains("public static long msUntilRetry("));
        check("m705 pidof 三态：rc=1 才算\"不在\"，其它非零记探测坏掉",
                eng.contains("static final int PROBE_BROKEN = -1")
                        && eng.contains("if (r.code == 1) return PROBE_DEAD;"));
        check("m705 探测坏掉时不改状态、不触发（避免通道恢复时凭空触发一次启动）",
                eng.contains("if (st == PROBE_BROKEN) {")
                        && eng.contains("pidof probe broken, keep last state"));
        check("m705 旧布尔接口已删除（否则两套语义并存）",
                !eng.contains("private boolean isProcessAlive("));

        /*
         * ---- m708：空任务不抢前台 / 失败留痕 / 删任务撤销在途链 ----
         */
        String eng2 = read("app/src/main/java/cn/aomcarfiled/svc/AutoTaskEngine.java");
        check("m708 既无 steps 也无 action 的空任务不回落成\"返回桌面\"",
                eng2.contains("else if (!t.has(\"action\"))")
                        && eng2.contains("empty task skipped"));
        check("m708 单步失败写入 RuntimeLog（不再全链路静默）",
                eng2.contains("step fail type="));
        check("m708 延时续跑前复核任务是否还在（删了/关了要停链）",
                eng2.contains("private boolean taskExists(String key)")
                        && eng2.contains("chain cancelled"));
        String ps1 = read("tools/checks/run.ps1");
        check("m708 KeyMapInjectCheck 已登记进 run.ps1（此前只有 run.sh 有）",
                ps1.contains("KeyMapInjectCheck"));

        /*
         * ---- m709：去抖多槽 + 任务表异步落盘 ----
         */
        String eng3 = read("app/src/main/java/cn/aomcarfiled/svc/AutoTaskEngine.java");
        check("m709 去抖改为按 (trigger:pkg) 分槽（A→B→A 的第二个 A 也会被拦）",
                eng3.contains("HashMap<Integer, Long> lastEventAt")
                        && eng3.contains("DEBOUNCE_SLOTS")
                        && !eng3.contains("private int lastEventTrigger"));
        String runner = read("app/src/main/java/cn/aomcarfiled/svc/BootTaskRunner.java");
        check("m709 任务表用 apply() 落盘（不再在主线程 fsync）",
                runner.contains("putString(TASKS, tasks.toString()).apply()")
                        && !runner.contains("putString(TASKS, tasks.toString()).commit()"));

        /*
         * ---- m710：退役的开机执行状态机已删除（读取即滤除后恒不可达）----
         */
        String runner2 = read("app/src/main/java/cn/aomcarfiled/svc/BootTaskRunner.java");
        check("m710 旧开机执行状态机已删（onBoot/execute/status/15 分钟窗口）",
                !runner2.contains("public static synchronized void onBoot(")
                        && !runner2.contains("WINDOW_MS")
                        && !runner2.contains("public static String status("));
        check("m710 保留存储层与 bootId、桌面就绪仅转发 BootListRunner",
                runner2.contains("public static JSONArray tasks(Context c)")
                        && runner2.contains("public static String bootId(Context c)")
                        && runner2.contains("BootListRunner.onHomeReady(a)"));
        String recv = read("app/src/main/java/cn/aomcarfiled/svc/BootReceiver.java");
        check("m710 开机广播不再调用已删的 BootTaskRunner.onBoot",
                !recv.contains("BootTaskRunner.onBoot(c)"));

        System.out.println("SUMMARY autotaskpolicy " + passed + " " + failed);
        // 失败必须非 0 退出：run.sh 依赖退出码判定，否则失败会被印成全部通过
        if (failed > 0) System.exit(1);
    }
}
