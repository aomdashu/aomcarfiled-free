/**
 * m605：按键「取键值替换成能用按键」这一路的数据与接线。
 *
 * <p>纯逻辑测 {@link cn.aomcarfiled.data.KeyMapPolicy} 的替换表（解析/编码/白名单/优先级），
 * 源码断言测「引擎先看替换、再走动作」和「注入器有两条通道 + 不向上抛」。
 */
public final class KeyMapInjectCheck {

    private static int passed, failed;

    public static void main(String[] args) {
        java.util.Map<Integer, Integer> m =
                cn.aomcarfiled.data.KeyMapPolicy.decodeInject("6:87,7:88");
        check("解析：6→87（下一曲）、7→88（上一曲）",
                m.get(6) == 87 && m.get(7) == 88);
        check("编码往返一致",
                "6:87,7:88".equals(cn.aomcarfiled.data.KeyMapPolicy.encodeInject(m)));
        check("编码按键码升序（与写入顺序无关）", encodeOrderIndependent());
        check("空表：解析为空、编码为空串",
                cn.aomcarfiled.data.KeyMapPolicy.decodeInject("").isEmpty()
                        && "".equals(cn.aomcarfiled.data.KeyMapPolicy.encodeInject(new java.util.TreeMap<>())));
        check("坏片段跳过、好片段保留",
                cn.aomcarfiled.data.KeyMapPolicy.decodeInject("6:87,xx,y:9,7:88").size() == 2);
        check("目标键不在白名单的条目被丢弃（不注入没验证过的键值）",
                cn.aomcarfiled.data.KeyMapPolicy.decodeInject("6:999").isEmpty());
        check("injectFor：命中给目标键，未命中给 0",
                cn.aomcarfiled.data.KeyMapPolicy.injectFor(6, "6:87") == 87
                        && cn.aomcarfiled.data.KeyMapPolicy.injectFor(7, "6:87") == 0);
        check("标准键白名单含媒体/音量/主页/返回/语音",
                cn.aomcarfiled.data.KeyMapPolicy.isKnownTarget(87)
                        && cn.aomcarfiled.data.KeyMapPolicy.isKnownTarget(25)
                        && cn.aomcarfiled.data.KeyMapPolicy.isKnownTarget(3)
                        && cn.aomcarfiled.data.KeyMapPolicy.isKnownTarget(4)
                        && cn.aomcarfiled.data.KeyMapPolicy.isKnownTarget(219));
        check("标准键中文名可读", "下一曲".equals(cn.aomcarfiled.data.KeyMapPolicy.targetLabel(87))
                && cn.aomcarfiled.data.KeyMapPolicy.targetLabel(12345).contains("12345"));

        String engine = src("app/src/main/java/cn/aomcarfiled/svc/KeyMapEngine.java");
        check("接线：引擎先查替换表（injectFor 在 actionFor 之前）",
                engine.indexOf("KeyMapPolicy.injectFor(") > 0
                        && engine.indexOf("KeyMapPolicy.injectFor(") < engine.indexOf("KeyMapPolicy.actionFor("));
        // m709：注入调用多了一个完成回调参数（失败要回落），断言按新签名放宽到"注入入口存在"
        check("接线：替换命中即注入并返回",
                engine.contains("KeyInjector.get().inject(inject,"));

        String injector = src("app/src/main/java/cn/aomcarfiled/svc/KeyInjector.java");
        check("注入器：Instrumentation 通道存在（嘟嘟同款）",
                injector.contains("new Instrumentation().sendKeyDownUpSync("));
        check("注入器：input keyevent 兜底通道存在（su → sh）",
                injector.contains("\"input keyevent \"") && injector.contains("\"su\", \"sh\""));
        check("注入器：两条通道都失败只记日志，不向上抛",
                injector.contains("注入失败") && !injector.contains("throw t"));
        check("注入器：不在调用线程里阻塞（自起短线程）",
                injector.contains("new Thread(") && injector.contains("\"key-inject\""));
        /*
         * m707：子进程的"轮询 exitValue + 超时 destroy"收口进 SuExec，注入器只保留
         * 通道选择与 RootGate 判定。需求不变：su 前过闸、带超时、被拒要记账。
         */
        check("m693/m707 注入器：su 前过 RootGate 退避、子进程带超时（走 SuExec）",
                injector.contains("RootGate.mayTrySu(")
                        && injector.contains("RootGate.looksDenied(")
                        && injector.contains("SHELL_TIMEOUT_MS")
                        && injector.contains("cn.aomcarfiled.data.SuExec.exec("));
        check("m693 注入器：记录失败原因与通道中文名",
                injector.contains("lastError") && injector.contains("pathLabel("));

        String pages = src("app/src/main/java/cn/aomcarfiled/settings/Pages.java");
        /*
         * m708：这两条原来都是恒真断言 ——
         *  ① 用全文 indexOf 比位置，而 populateKeyMap 里也有一处「替换成 」，永远在前；
         *  ② 用 `||` 把关键点（选桌面动作时清替换）稀释成"删除分支有 inj.remove 就算过"。
         * 现在都在 chooseKeyAction 这一段源码内判断。
         */
        int chooseAt = pages.indexOf("void chooseKeyAction(final SettingsActivity a");
        String choose = chooseAt >= 0 ? pages.substring(chooseAt) : "";
        check("设置页：chooseKeyAction 里「替换成 <标准键>」排在桌面动作之前",
                choose.length() > 0
                        && choose.indexOf("替换成 ") > 0
                        && choose.indexOf("替换成 ") < choose.indexOf("for (final int act : actions)"));
        check("设置页：选桌面动作时确实清掉该键的替换（两套不同时生效）",
                choose.contains("inj.remove(keyCode)")
                        && choose.contains("setKeyMapInject"));

        /*
         * ---- m707：注入串行化与媒体键离开主线程 ----
         */
        String inj = src("app/src/main/java/cn/aomcarfiled/svc/KeyInjector.java");
        check("m707 注入走单线程执行器（不再每按一次 new Thread）",
                inj.contains("newSingleThreadExecutor")
                        && inj.contains("WORKER.execute(")
                        && !inj.contains("new Thread(new Runnable()"));
        check("m707 同键 100ms 去重", inj.contains("DEDUPE_MS = 100L")
                && inj.contains("now - lastSubmitAt < DEDUPE_MS"));
        check("m707 注入的 shell 复用 SuExec（与自动任务同一套超时/拒绝语义）",
                inj.contains("cn.aomcarfiled.data.SuExec.exec(")
                        && !inj.contains("new ProcessBuilder("));
        String eng2 = src("app/src/main/java/cn/aomcarfiled/svc/KeyMapEngine.java");
        check("m707 媒体动作在 key-media 线程下发（主线程不再做 getActiveSessions 枚举）",
                eng2.contains("dispatchMedia(")
                        && eng2.contains("newSingleThreadExecutor")
                        && eng2.contains("\"key-media\""));
        check("m707 媒体分支在 switch 之前就分流（不会再落到同步 transport）",
                eng2.indexOf("dispatchMedia(c, target, act);") > 0
                        && eng2.indexOf("dispatchMedia(c, target, act);")
                        < eng2.indexOf("case KeyMapPolicy.ACT_VOL_UP:"));

        /*
         * ---- m709：注入失败回落桌面动作 ----
         *
         * 场景：用户把车机键"替换成下一曲"，但机器既无 INJECT_EVENTS 又无 root ——
         * 注入必然失败。旧实现那个键就彻底没反应，也看不出原因。
         */
        String inj2 = src("app/src/main/java/cn/aomcarfiled/svc/KeyInjector.java");
        check("m709 注入提供完成回调（失败才能被上层感知）",
                inj2.contains("public interface Done")
                        && inj2.contains("done.onDone(ok)"));
        String eng3 = src("app/src/main/java/cn/aomcarfiled/svc/KeyMapEngine.java");
        check("m709 注入失败时回落执行同键的桌面动作",
                eng3.contains("inject fail -> fallback act=")
                        && eng3.contains("KeyInjector.Done"));
        check("m709 动作执行抽成 runAction（回落与正常路径同一份实现）",
                eng3.contains("private boolean runAction(Context c, int keyCode, int act)"));

        System.out.println("SUMMARY keymap_inject " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }

    private static boolean encodeOrderIndependent() {
        java.util.Map<Integer, Integer> a = new java.util.TreeMap<>();
        a.put(7, 88);
        a.put(6, 87);
        return "6:87,7:88".equals(cn.aomcarfiled.data.KeyMapPolicy.encodeInject(a));
    }

    private static String src(String rel) {
        try {
            return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(rel)),
                    java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) { return ""; }
    }

    private static void check(String n, boolean ok) {
        if (ok) { passed++; System.out.println("PASS " + n); }
        else { failed++; System.out.println("FAIL " + n); }
    }
}
