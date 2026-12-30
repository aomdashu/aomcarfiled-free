import cn.aomcarfiled.data.MusicLaunchPolicy;

import java.util.HashSet;

/**
 * m120：「未在播放」时点播放键打开谁 —— MusicLaunchPolicy 的优先级与兜底。
 *
 * 这条链之前在实机上是三段全空（无会话 → 无 controller → 无关联 → 无
 * com.android.music），点下去毫无反应。这里把「挑谁」钉成可断言的三级，
 * 免得下次改动又把某一段悄悄摘掉。
 */
public class MusicLaunchCheck {
    private static int passed, failed;

    private static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (ok) passed++; else failed++;
    }

    private static boolean[] all(boolean v) {
        boolean[] a = new boolean[MusicLaunchPolicy.KNOWN.length];
        for (int i = 0; i < a.length; i++) a[i] = v;
        return a;
    }

    public static void main(String[] args) {
        int n = MusicLaunchPolicy.KNOWN.length;

        // ---- 三级优先级 ----
        check("上次播放来源优先于白名单", MusicLaunchPolicy.choose(true, all(true))
                == MusicLaunchPolicy.LAST);
        check("上次来源没装时才看白名单", MusicLaunchPolicy.choose(false, all(true)) == 0);

        boolean[] onlyThird = new boolean[n];
        onlyThird[2] = true;
        check("白名单按数组顺序取第一个已装", MusicLaunchPolicy.choose(false, onlyThird) == 2);

        boolean[] onlyLast = new boolean[n];
        onlyLast[n - 1] = true;
        check("只剩最后一个已装也认", MusicLaunchPolicy.choose(false, onlyLast) == n - 1);

        // ---- 兜底 ----
        check("一个都没有时返回 NONE", MusicLaunchPolicy.choose(false, all(false))
                == MusicLaunchPolicy.NONE);
        check("NONE 与 LAST 是不同常量", MusicLaunchPolicy.NONE != MusicLaunchPolicy.LAST);
        check("known 为 null 不崩且返回 NONE",
                MusicLaunchPolicy.choose(false, null) == MusicLaunchPolicy.NONE);
        check("known 比 KNOWN 短时不越界", MusicLaunchPolicy.choose(false, new boolean[1])
                == MusicLaunchPolicy.NONE);

        // ---- 下标 → 包名 ----
        check("packageAt(LAST/NONE) 给空串",
                MusicLaunchPolicy.packageAt(MusicLaunchPolicy.LAST).length() == 0
                        && MusicLaunchPolicy.packageAt(MusicLaunchPolicy.NONE).length() == 0);
        check("packageAt 越界给空串（负数与超长）",
                MusicLaunchPolicy.packageAt(-9).length() == 0
                        && MusicLaunchPolicy.packageAt(n + 5).length() == 0);
        check("packageAt 下标与 KNOWN 一一对应",
                MusicLaunchPolicy.packageAt(0).equals(MusicLaunchPolicy.KNOWN[0]));

        // ---- 名单本身 ----
        HashSet<String> uniq = new HashSet<String>();
        boolean noEmpty = true;
        for (int i = 0; i < n; i++) {
            uniq.add(MusicLaunchPolicy.KNOWN[i]);
            if (MusicLaunchPolicy.KNOWN[i].trim().length() == 0) noEmpty = false;
        }
        check("名单无重复、无空项", uniq.size() == n && noEmpty);
        check("名单都是完整包名（含点、无空格）", allFullPackages());

        // ---- 纯函数：两次调用结果一致 ----
        check("choose 不依赖调用次数（无内部状态）",
                MusicLaunchPolicy.choose(false, onlyThird) == 2
                        && MusicLaunchPolicy.choose(false, onlyThird) == 2);

        System.out.println("SUMMARY musiclaunch " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }

    private static boolean allFullPackages() {
        for (int i = 0; i < MusicLaunchPolicy.KNOWN.length; i++) {
            String p = MusicLaunchPolicy.KNOWN[i];
            if (p.indexOf('.') < 0 || p.indexOf(' ') >= 0) return false;
        }
        return true;
    }
}
