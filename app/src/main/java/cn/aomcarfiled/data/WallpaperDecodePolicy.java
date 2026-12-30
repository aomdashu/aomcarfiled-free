package cn.aomcarfiled.data;

/**
 * m538：图片壁纸导入时的粗降采样档位（纯 Java，供离线断言）。
 *
 * <p>为什么单独收口：文件管理「设为壁纸」与主题壁纸页导入都走
 * {@link WallpaperStore#importImages} → {@code decodeUri}，采样档位算错会让两者一起糊。
 * 这里钉住规则，避免以后又被改成「除到不大于目标」。
 */
public final class WallpaperDecodePolicy {

    private WallpaperDecodePolicy() {}

    /**
     * 采样档位只做「粗降」：粗降后的长边仍不小于目标边长，精确尺寸交给后续缩放。
     *
     * <p>为什么不能像旧实现那样「除到不大于目标」：BitmapFactory 的 inSampleSize
     * 只能取 2 的幂，1600 宽在目标 1280 下会被直接除成 800 宽；存盘后再被放大
     * 1.6 倍铺满 1280×720 屏，肉眼就是糊。改成「再降一档仍不小于目标才降」后，
     * 1600 宽保持 1 倍采样、缩放阶段精确落到 1280。
     */
    public static int sampleFor(int width, int height, int edge) {
        if (width <= 0 || height <= 0 || edge <= 0) return 1;
        int longest = Math.max(width, height);
        int sample = 1;
        while (longest / (sample * 2f) >= edge && sample < (1 << 28)) sample *= 2;
        return sample;
    }
}
