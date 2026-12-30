import cn.aomcarfiled.data.AppInfo;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/** m658：关于桌面页版本号 / 更新日期口径与挂载点。 */
public final class AppInfoCheck {
    private static int passed, failed;

    public static void main(String[] args) throws Exception {
        check(AppInfo.versionLine("0.4.0-m658", 575L).equals("版本：0.4.0-m658（575）"),
                "版本行显示 versionName 与 versionCode");
        check(AppInfo.versionLine(" 0.4.0-m658 ", 575L).equals("版本：0.4.0-m658（575）"),
                "版本名去首尾空格");
        check(AppInfo.versionLine(null, 0L).equals("版本：未知"),
                "版本名与 code 都缺失时显示未知");
        check(AppInfo.versionLine("0.4.0-m658", -1L).equals("版本：0.4.0-m658"),
                "versionCode 无效时只显示版本名");
        check(AppInfo.UPDATE_DATE != null && AppInfo.UPDATE_DATE.matches("\\d{4}-\\d{2}-\\d{2}"),
                "更新日期是 YYYY-MM-DD");
        check(AppInfo.dateLine().equals("更新日期：" + AppInfo.UPDATE_DATE),
                "更新日期行前缀 + 常量一致");
        check(AppInfo.ABOUT_DESC.equals(
                        "为2G车机开发的轻量桌面；设计适配安卓版本安卓5-安卓6；主要适配了21年代哈弗H6车机"),
                "关于桌面说明文案按用户原文");
        check(aboutContains("cn.aomcarfiled.data.AppInfo.ABOUT_DESC"),
                "关于桌面说明行引用 AppInfo.ABOUT_DESC");

        String about = new String(Files.readAllBytes(
                Paths.get("app/src/main/java/cn/aomcarfiled/SettingsActivity.java")),
                StandardCharsets.UTF_8);
        check(about.contains("cn.aomcarfiled.data.AppInfo.versionLine(verName, verCode)")
                        && about.contains("cn.aomcarfiled.data.AppInfo.dateLine()"),
                "关于桌面 aboutCard 已挂版本行与更新日期行");
        check(about.contains("getPackageManager()")
                        && about.contains("getPackageInfo(getPackageName(), 0)"),
                "版本号运行期从 PackageManager 读取（不引 R/BuildConfig）");

        // m670：安装应用后应用页要刷新——监听 PACKAGE_ADDED/REMOVED 并让缓存失效重扫。
        String drawer = new String(Files.readAllBytes(
                Paths.get("app/src/main/java/cn/aomcarfiled/AppDrawerActivity.java")),
                StandardCharsets.UTF_8);
        check(drawer.contains("Intent.ACTION_PACKAGE_ADDED")
                        && drawer.contains("Intent.ACTION_PACKAGE_REMOVED")
                        && drawer.contains("f.addDataScheme(\"package\")"),
                "m670 · 应用页监听包增删");
        check(drawer.contains("sHiddenConfigChanged = true")
                        && drawer.contains("reloadApps();")
                        && drawer.contains("AppRepository.invalidate()"),
                "m670 · 包变化时让应用集合失效重扫");
        check(drawer.contains("unregisterReceiver(packageReceiver)")
                        && drawer.contains("registerPackageReceiver()"),
                "m670 · receiver 随页面生命周期注销");
        check(drawer.contains("Context.RECEIVER_NOT_EXPORTED"),
                "m670 · API33+ 显式声明导出标志");

        System.out.println("SUMMARY appinfo " + passed + " " + failed);
        if (failed != 0) System.exit(1);
    }

    private static boolean aboutContains(String needle) {
        try {
            String about = new String(Files.readAllBytes(
                    Paths.get("app/src/main/java/cn/aomcarfiled/SettingsActivity.java")),
                    StandardCharsets.UTF_8);
            return about.contains(needle);
        } catch (Throwable t) {
            return false;
        }
    }

    private static void check(boolean ok, String label) {
        if (ok) passed++; else failed++;
        System.out.println((ok ? "PASS " : "FAIL ") + label);
    }
}
