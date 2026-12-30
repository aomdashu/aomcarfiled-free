import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * m703：外部命令执行的**超时与线程归属**离线检查。
 *
 * <h3>为什么要一套专门守它</h3>
 *
 * 全工程原有 6 处 {@code Runtime.exec("su" …)} + 无参 {@code waitFor()}。su 在车机上
 * 可能弹授权框，没人点就永不返回；其中 {@code BackgroundAppsPanel.killAll} 更是
 * **在主线程的 for 循环里**逐个调用 —— 用户点一次「一键清理」，桌面直接冻到 ANR。
 *
 * 这类回归没法靠截图发现，也没法在模拟器上稳定复现（模拟器的 su 会弹框但不卡住），
 * 所以把「命令只能从 SuExec 走」「waitFor 不许裸用」写成源码断言，改坏了 1 秒内报。
 *
 * <h3>这套守不住什么</h3>
 *
 * 真实车机上 su 的授权行为、3 秒是否够用。那要在真机上打点看。
 */
public class ShellTimeoutCheck {

    private static int passed, failed;

    private static void check(String name, boolean ok) {
        check(name, ok, "");
    }

    /** 带证据的一版：失败时把现场打出来，省得再跑一遍才知道为什么挂。 */
    private static void check(String name, boolean ok, String detail) {
        System.out.println((ok ? "PASS " : "FAIL ") + name
                + (ok || detail == null || detail.length() == 0 ? "" : " | " + detail));
        if (ok) passed++; else failed++;
    }

    private static String src(String rel) {
        try {
            return new String(Files.readAllBytes(Paths.get(rel)), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    public static void main(String[] args) {
        String suExec = src("app/src/main/java/cn/aomcarfiled/data/SuExec.java");
        check("SuExec 存在默认超时（3 秒）", suExec.contains("DEFAULT_TIMEOUT_MS = 3000L"));
        check("超时用轮询 exitValue 实现（waitFor(timeout) 是 API 26，minSdk 23 用不了）",
                suExec.contains("p.exitValue()") && !suExec.contains("waitFor(tmo"));
        check("超时即 destroy 并返回 TIMEOUT_CODE",
                suExec.contains("p.destroy()") && suExec.contains("TIMEOUT_CODE = -2"));
        check("两根管道都 drain（否则子进程写满缓冲会与父进程互等）",
                suExec.contains("new Drain(p.getInputStream())")
                        && suExec.contains("new Drain(p.getErrorStream())"));

        /*
         * 关键一条：全工程除 SuExec 外不许再出现裸 exec / 裸 waitFor。
         * 用目录遍历而不是硬编码文件清单 —— 新写的类也照样被这条守住。
         */
        String[] offenders = new String[64];
        int n = 0;
        java.io.File root = new java.io.File("app/src/main/java");
        java.util.ArrayDeque<java.io.File> stack = new java.util.ArrayDeque<java.io.File>();
        stack.push(root);
        while (!stack.isEmpty()) {
            java.io.File f = stack.pop();
            java.io.File[] kids = f.listFiles();
            if (kids == null) continue;
            for (java.io.File k : kids) {
                if (k.isDirectory()) stack.push(k);
                else if (k.getName().endsWith(".java")
                        && !k.getName().equals("SuExec.java")) {
                    String t = src(k.getPath().replace('\\', '/'));
                    /*
                     * 只看代码行：注释里提到 exec/waitFor 是解释历史，不算违规。
                     */
                    String code = stripComments(t);
                    if (code.contains("Runtime.getRuntime().exec")
                            || code.contains(".waitFor()")) {
                        if (n < offenders.length) offenders[n++] = k.getName();
                    }
                }
            }
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) sb.append(offenders[i]).append(' ');
        check("全工程裸 exec / 裸 waitFor 已清零（只允许 SuExec 内部）", n == 0, sb.toString());

        String bg = src("app/src/main/java/cn/aomcarfiled/ui/BackgroundAppsPanel.java");
        check("一键清理在后台线程执行（不再主线程 for 循环 su）",
                bg.contains("new Thread(new Runnable()")
                        && bg.contains("\"BgAppsKillAll\"")
                        && bg.contains("clearAllBtn.post("));
        /*
         * 按钮在批处理期间必须置灰：否则用户会连点，每点一次再起一批 su。
         * 同时确认 killAllRunning 这个闸确实存在（双保险）。
         */
        check("清理期间按钮置灰防重复点", bg.contains("clearAllBtn.setEnabled(false)")
                && bg.contains("killAllRunning"));

        String auto = src("app/src/main/java/cn/aomcarfiled/svc/AutoTaskEngine.java");
        check("自动化引擎的 su 走 SuExec 且区分超时", auto.contains("SuExec.su(cmd)")
                && auto.contains("r.timedOut"));
        check("超时同样记 RootGate 退避并停轮询（避免每 3 秒白拉进程）",
                auto.contains("\"su timeout, backoff\""));

        String imm = src("app/src/main/java/cn/aomcarfiled/data/ImmersiveController.java");
        check("沉浸控制器三处 su 全部走 SuExec",
                !imm.contains("Runtime.getRuntime().exec")
                        && imm.contains("SuExec.captureSu(")
                        && imm.contains("SuExec.okSu(")
                        && imm.contains("SuExec.su(command)"));

        /*
         * ---- m704：清理批的守门（死类不许复活、解码只许一份、TMPRED 不许回流）----
         */
        String[] dead = {"ui/NotificationSheet.java", "ui/StatusMenu.java",
                "widget/BatteryWidget.java", "widget/LunarWidget.java",
                "widget/StorageWidget.java", "widget/SysMonWidget.java"};
        boolean noneAlive = true;
        StringBuilder deadSb = new StringBuilder();
        for (String d : dead) {
            if (new java.io.File("app/src/main/java/cn/aomcarfiled/" + d).exists()) {
                noneAlive = false;
                deadSb.append(d).append(' ');
            }
        }
        check("m704 六个零引用类已删除（别再把它们捡回来）", noneAlive, deadSb.toString());

        String thumb = src("app/src/main/java/cn/aomcarfiled/ui/ThumbDecode.java");
        check("m704 缩略图解码只有一份实现（两份语义靠 imageFirst 参数表达）",
                thumb.contains("imageFirst") && thumb.contains("Config.RGB_565"));
        String acc = src("app/src/main/java/cn/aomcarfiled/ui/NetDiskAccountView.java");
        String fm = src("app/src/main/java/cn/aomcarfiled/ui/NetDiskFileManagerView.java");
        check("m704 两个网盘页都改为调用 ThumbDecode（账号页保持先图片后取帧）",
                acc.contains("ThumbDecode.thumb(path, w, hgt, video, true)")
                        && fm.contains("ThumbDecode.thumb(path, w, hgt, video, false)"));
        check("m704 页面里不再各自 new BitmapFactory.Options（重复实现已消除）",
                !acc.contains("inJustDecodeBounds") && !fm.contains("inJustDecodeBounds"));
        String weather = src("app/src/main/java/cn/aomcarfiled/widget/WeatherWidget.java");
        check("m704 TMPRED 临时标记已清（天气图标跟随本行文本色是既有约定）",
                !weather.contains("TMPRED"));

        System.out.println("SUMMARY shell_timeout " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }

    /** 去掉 // 与 块注释，只留代码行（避免注释里的历史说明被判违规）。 */
    private static String stripComments(String s) {
        StringBuilder out = new StringBuilder(s.length());
        int i = 0, n = s.length();
        boolean inLine = false, inBlock = false, inStr = false;
        while (i < n) {
            char c = s.charAt(i);
            char d = i + 1 < n ? s.charAt(i + 1) : 0;
            if (inLine) {
                if (c == '\n') { inLine = false; out.append(c); }
                i++;
                continue;
            }
            if (inBlock) {
                if (c == '*' && d == '/') { inBlock = false; i += 2; continue; }
                i++;
                continue;
            }
            if (inStr) {
                out.append(c);
                if (c == '\\') { if (i + 1 < n) { out.append(d); i += 2; continue; } }
                else if (c == '"') inStr = false;
                i++;
                continue;
            }
            if (c == '/' && d == '/') { inLine = true; i += 2; continue; }
            if (c == '/' && d == '*') { inBlock = true; i += 2; continue; }
            if (c == '"') { inStr = true; out.append(c); i++; continue; }
            out.append(c);
            i++;
        }
        return out.toString();
    }
}
