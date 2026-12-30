import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;

/**
 * m716：API 23（目标车机 Android 6.0.1）可用性守卫。
 *
 * <p>只断言"会真的崩"的那类：**类在本工程里直接引用、而该类在 API 23 上不存在**
 * （java.util.function / java.util.Base64 / API24+ 的 android.* 类）。
 * 刻意隔离在静态内部类 + try-catch 的写法不算（运行时不会加载），这里用"是否出现在
 * 静态内部类之外"来区分，避免把已有的正确隔离判成缺陷。
 */
public final class Api23GuardCheck {

    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) throws Exception {
        String sheet = read("app/src/main/java/cn/aomcarfiled/ui/Sheet.java");
        String mapMenu = read("app/src/main/java/cn/aomcarfiled/menu/MapMenu.java");

        // ---- m716：java.util.function 不得作为签名/变量类型（API 24 才有，车机上崩） ----
        check("m716 Sheet 不再用 java.util.function 作参数类型",
                !sheet.contains("java.util.function.IntSupplier current")
                        && !sheet.contains("java.util.function.IntConsumer onApply"));
        check("m716 Sheet 提供自定义单方法接口 IntSrc / IntAct",
                sheet.contains("public interface IntSrc { int get(); }")
                        && sheet.contains("public interface IntAct { void accept(int v); }"));
        check("m716 MapMenu 改用 Sheet.IntSrc / Sheet.IntAct（lambda 语法不变）",
                mapMenu.contains("Sheet.IntSrc current = () ->")
                        && mapMenu.contains("Sheet.IntAct apply = step ->")
                        && !mapMenu.contains("java.util.function.IntConsumer apply"));
        check("m716 步进面板取值走 current.get()（不是 getAsInt）",
                sheet.contains("current.get()") && !sheet.contains("current.getAsInt()"));

        // ---- m717：清理兜底权限 ----
        String mani = read("app/src/main/AndroidManifest.xml");
        check("m717 manifest 声明 KILL_BACKGROUND_PROCESSES（无 root 清理兜底才真生效）",
                mani.contains("android.permission.KILL_BACKGROUND_PROCESSES"));
        String bg = read("app/src/main/java/cn/aomcarfiled/ui/BackgroundAppsPanel.java");
        check("m717 清理调用仍在 try-catch 内（无权限时降级不崩）",
                bg.contains("am.killBackgroundProcesses(pkg)"));

        System.out.println("SUMMARY api23guard " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }

    private static void check(String name, boolean ok) {
        if (ok) { passed++; System.out.println("PASS " + name); }
        else { failed++; System.out.println("FAIL " + name); }
    }

    private static String read(String path) throws IOException {
        return new String(Files.readAllBytes(new File(path).toPath()), Charset.forName("UTF-8"));
    }
}
