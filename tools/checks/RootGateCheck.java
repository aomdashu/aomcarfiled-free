import cn.aomcarfiled.data.RootGate;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * m690：su 拒绝退避门离线断言。
 * 锚定需求「模拟器一直弹超级用户拒绝弹窗」：被拒后进入退避不再反复 exec su，
 * 只有用户重新保存/删除任务才允许再探测一次。
 */
public class RootGateCheck {
    private static int passed, failed;

    private static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (ok) passed++; else failed++;
    }

    private static String read(String rel) throws Exception {
        return new String(Files.readAllBytes(Paths.get(rel)), StandardCharsets.UTF_8);
    }

    public static void main(String[] args) throws Exception {
        RootGate.resetForUserAction();
        long t0 = 100000L;
        check("初始允许尝试 su", RootGate.mayTrySu(t0) && !RootGate.isDenied(t0));

        RootGate.markDenied(t0);
        check("被拒后立即进入退避：不允许再试", !RootGate.mayTrySu(t0)
                && !RootGate.mayTrySu(t0 + 1000L)
                && RootGate.isDenied(t0 + RootGate.DENY_BACKOFF_MS - 1L));
        check("退避窗口到点后允许重新尝试", RootGate.mayTrySu(t0 + RootGate.DENY_BACKOFF_MS));

        RootGate.markGranted();
        check("确认 root 后始终允许", RootGate.isGranted() && RootGate.mayTrySu(t0 + 5L)
                && !RootGate.isDenied(t0 + 5L));

        RootGate.markDenied(t0);
        RootGate.resetForUserAction();
        check("用户重新操作后可再探测一次", RootGate.mayTrySu(t0 + 1L) && !RootGate.isGranted());

        check("uid=0 才认 root", RootGate.isRootIdOutput("uid=0(root) gid=0(root)")
                && !RootGate.isRootIdOutput("uid=10099(u0_a99)")
                && !RootGate.isRootIdOutput(null));
        check("拒绝文案识别（AOSP Permission denied / 中文拒绝）",
                RootGate.looksDenied("Permission denied")
                        && RootGate.looksDenied("su: permission denied")
                        && RootGate.looksDenied("已拒绝获取超级用户权限")
                        && !RootGate.looksDenied("")
                        && !RootGate.looksDenied(null));

        // 源码结构：引擎确实在每次 su 前过闸、被拒后停轮询，设置页保存/删除后复位
        String eng = read("app/src/main/java/cn/aomcarfiled/svc/AutoTaskEngine.java");
        String ui = read("app/src/main/java/cn/aomcarfiled/ui/BootTaskSettings.java");
        /*
         * m705：口径从"被拒就彻底停"改成"被拒就按剩余退避时间暂停，到点自动复活"。
         * 需求仍是同一条：退避期内不 exec su（不再每 3 秒弹框）；新增的是**复活**，
         * 因为旧写法在 30 分钟退避到期后没有任何重挂点，用户不进设置页就永久失效。
         */
        check("进程轮询被拒期间暂停、到期自动复活（不再每 3 秒弹框，也不再永久停摆）",
                eng.contains("RootGate.msUntilRetry(now)")
                        && eng.contains("main.postDelayed(this, wait + 1000L)"));
        /*
         * m703：读 stderr 的动作收口到 SuExec（它同时 drain stdout/stderr，带 3s 超时）。
         * 这里守的仍是同一条需求：「被拒要能识别，并记退避」——只是锚点从
         * getErrorStream()/errText 换成 SuExec.Result 的字段。
         */
        check("isProcessAlive 用 SuExec 拿到的 stderr 区分被拒并记退避",
                eng.contains("RootGate.looksDenied(r.err)")
                        && eng.contains("RootGate.markDenied(SystemClock.elapsedRealtime())")
                        && eng.contains("SuExec.su(cmd)"));
        check("挂轮询前检查退避",
                eng.contains("if (hasAppProcessTrigger() && RootGate.mayTrySu(SystemClock.elapsedRealtime())) {"));
        check("用户保存/删除任务后复位退避（可重新探测）",
                ui.contains("RootGate.resetForUserAction();"));

        System.out.println("SUMMARY rootgate " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }
}
