package cn.aomcarfiled.data;

/**
 * m559：壁纸轮播的纯规则层（不依赖 Android/Context，可离线断言）。
 *
 * <p>原为 m548 日夜双壁纸选组规则，m559 删除双组后只剩轮播相关口径：
 * 集中轮播间隔档位（设置页已用这套档位，这里钉住口径避免散落）与「是否可轮播」判定。
 *
 * <p>为什么放纯类：这些是纯数值/数组规则，放进纯 Java 类就能用 javac 离线钉住，
 * 不必起模拟器。
 */
public final class WallpaperDayNightPolicy {

    /** 设置页轮播间隔档位（秒）；与 WallpaperSettings 的档位数组一致。 */
    public static final int[] INTERVAL_PRESETS = {15, 30, 60, 300, 600};

    private WallpaperDayNightPolicy() {}

    // m559：删除日夜双壁纸组——原 pickGroup(night, day, nightFiles) 已无调用方，
    // 壁纸永远单组。夜间只保留「夜间壁纸变暗」遮罩（NightMode.wallpaperDim）。

    /** 该组是否可用于轮播（至少两张才轮播，否则静态）。 */
    public static boolean canRotate(String[] files) {
        return files != null && files.length > 1;
    }

    /** 档位是否合法（必须是预设之一，防手写脏值）。 */
    public static boolean validInterval(int seconds) {
        for (int s : INTERVAL_PRESETS) if (s == seconds) return true;
        return false;
    }
}
