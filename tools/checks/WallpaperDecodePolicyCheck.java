import cn.aomcarfiled.data.WallpaperDecodePolicy;

/**
 * m538：图片壁纸导入采样档位断言（纯 Java，不依赖 Android）。
 *
 * 锚定需求：「文件管理设为壁纸很糊」。根因是 1600 宽的图在 1280 目标下被
 * inSampleSize=2 直接除成 800 宽，存盘后再放大 1.7 倍铺满屏幕。
 * 这里钉住「粗降后长边仍不小于目标」的规则。
 */
public class WallpaperDecodePolicyCheck {
    private static int passed, failed;

    private static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (ok) passed++; else failed++;
    }

    public static void main(String[] args) {
        // 1600 宽在 1280 目标下必须保持 1 倍采样（旧实现给 2，直接砍半成 800）
        check("1600×834 目标 1280 不降采样", WallpaperDecodePolicy.sampleFor(1600, 834, 1280) == 1);
        // 2560 宽才吃 2 倍：2560/2=1280 仍够目标
        check("2560×1440 目标 1280 降 2 倍", WallpaperDecodePolicy.sampleFor(2560, 1440, 1280) == 2);
        // 5120 宽 → 4 倍（5120/4=1280）
        check("5120×2880 目标 1280 降 4 倍", WallpaperDecodePolicy.sampleFor(5120, 2880, 1280) == 4);
        // 3840 宽 → 2 倍（3840/2=1920 >= 1280，3840/4=960 < 1280 不能再降）
        check("3840×2160 目标 1280 降 2 倍", WallpaperDecodePolicy.sampleFor(3840, 2160, 1280) == 2);
        // 低于目标的小图不放大也不降采样
        check("800×417 目标 1280 保持 1 倍", WallpaperDecodePolicy.sampleFor(800, 417, 1280) == 1);
        // 竖图按长边（高度）判断
        check("竖图 834×1600 目标 1280 不降采样", WallpaperDecodePolicy.sampleFor(834, 1600, 1280) == 1);
        // 非法入参兜底 1，避免除零或死循环
        check("非法尺寸兜底 1 倍", WallpaperDecodePolicy.sampleFor(0, 0, 1280) == 1
                && WallpaperDecodePolicy.sampleFor(1600, 834, 0) == 1);
        // 采样结果永远是 2 的幂
        int s = WallpaperDecodePolicy.sampleFor(3000, 2000, 1280);
        check("采样档位为 2 的幂", s > 0 && (s & (s - 1)) == 0);
        // 粗降后长边不小于目标（除到底层仍满足，保证不出现「降完比目标小」）
        check("粗降后长边仍不小于目标",
                1600 / WallpaperDecodePolicy.sampleFor(1600, 834, 1280) >= 1280
                        && 2560 / WallpaperDecodePolicy.sampleFor(2560, 1440, 1280) >= 1280);

        // m559：删除日夜双壁纸组，选组规则(pickGroup)已移除；只留轮播口径断言。
        String[] day = {"d1.jpg", "d2.jpg"};
        check("轮播需至少两张",
                cn.aomcarfiled.data.WallpaperDayNightPolicy.canRotate(day)
                        && !cn.aomcarfiled.data.WallpaperDayNightPolicy.canRotate(new String[]{"one"})
                        && !cn.aomcarfiled.data.WallpaperDayNightPolicy.canRotate(null));
        check("m548 间隔档位口径与设置页一致",
                cn.aomcarfiled.data.WallpaperDayNightPolicy.INTERVAL_PRESETS.length == 5
                        && cn.aomcarfiled.data.WallpaperDayNightPolicy.validInterval(30)
                        && !cn.aomcarfiled.data.WallpaperDayNightPolicy.validInterval(45));

        System.out.println("SUMMARY wallpaperdecodepolicy " + passed + " " + failed);
        // 失败必须非 0 退出：run.sh 依赖退出码判定，否则失败会被印成全部通过
        if (failed > 0) System.exit(1);
        System.exit(failed == 0 ? 0 : 1);
    }
}
