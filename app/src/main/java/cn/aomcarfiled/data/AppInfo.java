package cn.aomcarfiled.data;

/**
 * m658：关于桌面页的版本号 / 更新日期口径（纯 Java，离线可断言）。
 *
 * <p>版本号运行期从 PackageManager 读取（不引 BuildConfig / R，保持本仓
 * Java 零 R 引用）；更新日期随每个发布批次手工同步，和 versionName 一起改。
 * 日期是**构建/发布日期**，不是设备安装时间——用户要的是“这一版什么时候改的”。
 */
public final class AppInfo {

    private AppInfo() {
    }

    /** 当前批次更新日期（YYYY-MM-DD），每批随 app/build.gradle 的 versionName 同步。 */
    public static final String UPDATE_DATE = "2026-12-25";

    /** m659：关于桌面说明文案（用户 2026-12-21 给定原文）。 */
    public static final String ABOUT_DESC =
            "为2G车机开发的轻量桌面；设计适配安卓版本安卓5-安卓6；主要适配了21年代哈弗H6车机";

    /** m757：用户交流群。 */
    public static final String QQ_GROUP = "QQ群:1138931481";

    /** 版本行：版本：0.4.0-m658（575）。versionCode 未知/非正时只显示版本名。 */
    public static String versionLine(String versionName, long versionCode) {
        String name = versionName == null ? "" : versionName.trim();
        if (name.length() == 0) name = "未知";
        if (versionCode <= 0L) return "版本：" + name;
        return "版本：" + name + "（" + versionCode + "）";
    }

    /** 更新日期行：更新日期：2026-12-21。 */
    public static String dateLine() {
        return "更新日期：" + UPDATE_DATE;
    }
}
