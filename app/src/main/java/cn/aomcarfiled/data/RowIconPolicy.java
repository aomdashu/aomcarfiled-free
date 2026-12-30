package cn.aomcarfiled.data;

/**
 * 设置行图标的选择规则（m608，纯 Java）：label 关键字 → 图标 id。
 *
 * <p>为什么单独成类：绘制端 {@code ui/RowGlyph} 依赖 android.graphics，离线套件不能
 * javac 它；把"选哪个图标"这段纯规则抽出来，断言就能直接核对映射表
 * （65 处行调用不改、也能被表驱动覆盖）。
 */
public final class RowIconPolicy {

    private RowIconPolicy() {}

    public static final int G_INFO = 0;
    public static final int G_GEAR = 1;
    public static final int G_CLOCK = 2;
    public static final int G_SUN = 3;
    public static final int G_VOLUME = 4;
    public static final int G_IMAGE = 5;
    public static final int G_LAYOUT = 6;
    public static final int G_KEYBOARD = 7;
    public static final int G_CLOUD = 8;
    public static final int G_LOCATION = 9;
    public static final int G_LOCK = 10;
    public static final int G_WIFI = 11;
    public static final int G_BLUETOOTH = 12;
    public static final int G_BATTERY = 13;
    public static final int G_STORAGE = 14;
    public static final int G_APPS = 15;
    public static final int G_MUSIC = 16;
    public static final int G_GESTURE = 17;
    public static final int G_CHEVRON = 18;
    public static final int G_COUNT = 19;

    /**
     * 关键字 → 图标。**顺序有意义**：更具体的设备词必须排在泛词前面
     * （「蓝牙连接」要落到蓝牙，而不是落到"连接"那一档），所以这里不是 HashMap 而是有序判断。
     */
    public static int forLabel(String label) {
        if (label == null) return G_INFO;
        String s = label;
        if (s.contains("蓝牙")) return G_BLUETOOTH;
        if (s.contains("WLAN") || s.contains("WiFi") || s.contains("wifi") || s.contains("无线")) return G_WIFI;
        if (s.contains("壁纸") || s.contains("图片") || s.contains("封面")) return G_IMAGE;
        if (s.contains("亮度") || s.contains("夜间") || s.contains("日间") || s.contains("昼夜")) return G_SUN;
        if (s.contains("音量") || s.contains("静音") || s.contains("声音")) return G_VOLUME;
        if (s.contains("歌词") || s.contains("音乐")) return G_MUSIC;
        if (s.contains("按键") || s.contains("方控") || s.contains("键位")) return G_KEYBOARD;
        if (s.contains("天气") || s.contains("云") || s.contains("网盘") || s.contains("下载")) return G_CLOUD;
        if (s.contains("定位") || s.contains("城市") || s.contains("当前位置")) return G_LOCATION;
        if (s.contains("权限") || s.contains("锁") || s.contains("安全")) return G_LOCK;
        if (s.contains("电量") || s.contains("电源") || s.contains("充电")) return G_BATTERY;
        if (s.contains("存储") || s.contains("空间") || s.contains("清理")) return G_STORAGE;
        if (s.contains("手势") || s.contains("滑动") || s.contains("拖动")) return G_GESTURE;
        if (s.contains("Dock") || s.contains("侧栏") || s.contains("底栏") || s.contains("格子")
                || s.contains("布局") || s.contains("位置") || s.contains("宽度") || s.contains("高度")) return G_LAYOUT;
        if (s.contains("应用") || s.contains("全部应用") || s.contains("组件")) return G_APPS;
        if (s.contains("时间") || s.contains("日期") || s.contains("时钟") || s.contains("日历")) return G_CLOCK;
        if (s.contains("设置") || s.contains("系统")) return G_GEAR;
        if (s.contains("关于") || s.contains("版本") || s.contains("检查更新")) return G_INFO;
        return G_INFO;
    }
}
