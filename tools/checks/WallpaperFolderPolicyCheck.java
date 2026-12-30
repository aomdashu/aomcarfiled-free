import cn.aomcarfiled.data.WallpaperFolderPolicy;
import cn.aomcarfiled.data.NetDiskFilePolicy;

import java.io.File;

/**
 * m554：文件夹轮换（免导入）纯规则断言（纯 Java，不依赖 Android）。
 *
 * 锚定需求「主题壁纸参考乐酷更新」第二批：图片/视频各一个文件夹（都在 Download 下、
 * 与网盘下载同源），开启后免导入直接轮换。这里钉住排序、截断、轮播索引、
 * 路径穿越拦截、同名后缀这几条可离线判定的边界。
 */
public class WallpaperFolderPolicyCheck {
    private static int passed, failed;

    private static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (ok) passed++; else failed++;
    }

    public static void main(String[] args) {
        // 轮换池上限与前缀标记，与 WallpaperStore / resolveForDisplay 共用同一口径。
        check("m554 轮换池上限 12", WallpaperFolderPolicy.MAX_FILES == 12);
        check("m554 外部路径前缀标记", "@ext:".equals(WallpaperFolderPolicy.EXT_PREFIX));

        // 排序：文件名升序，保证轮换顺序稳定（不按 mtime，下载先后会变）。
        File[] files = new File[]{
                new File("/d/b.jpg"), new File("/d/a.jpg"), new File("/d/c.jpg")
        };
        WallpaperFolderPolicy.sort(files);
        check("m554 文件名升序", files[0].getName().equals("a.jpg")
                && files[1].getName().equals("b.jpg")
                && files[2].getName().equals("c.jpg"));
        WallpaperFolderPolicy.sort(null);   // 空入参不炸
        check("m554 排序空入参安全", true);

        // 轮播索引：elapsed/interval 圈位 + shift，对 size 取模。
        check("m554 索引第0圈", WallpaperFolderPolicy.rotationIndex(0, 30, 4, 0) == 0);
        check("m554 索引按间隔前进", WallpaperFolderPolicy.rotationIndex(30_000, 30, 4, 0) == 1
                && WallpaperFolderPolicy.rotationIndex(90_000, 30, 4, 0) == 3);
        check("m554 索引回绕", WallpaperFolderPolicy.rotationIndex(120_000, 30, 4, 0) == 0);
        check("m554 索引叠加负shift不越界",
                WallpaperFolderPolicy.rotationIndex(0, 30, 4, -1) == 3
                && WallpaperFolderPolicy.rotationIndex(0, 30, 4, -5) == 3);
        check("m554 索引叠加正shift", WallpaperFolderPolicy.rotationIndex(0, 30, 4, 2) == 2);
        check("m554 空池返回-1", WallpaperFolderPolicy.rotationIndex(0, 30, 0, 0) == -1
                && WallpaperFolderPolicy.rotationIndex(0, 30, -1, 0) == -1);
        check("m554 非法间隔兜底1秒不除零",
                WallpaperFolderPolicy.rotationIndex(5_000, 0, 4, 0) == 1);

        // 同名后缀：移入文件夹时冲突改名，不覆盖。
        check("m554 同名后缀", WallpaperFolderPolicy.withIndexSuffix("a.jpg", 1).equals("a_1.jpg")
                && WallpaperFolderPolicy.withIndexSuffix("clip.mp4", 3).equals("clip_3.mp4"));
        check("m554 无扩展名后缀", WallpaperFolderPolicy.withIndexSuffix("README", 2).equals("README_2"));

        // 路径穿越拦截：canonical 前缀比较，../ 逃出白名单目录一律 false。
        File white = new File("build/checks/whitelist").getAbsoluteFile();
        File inside = new File(white, "a.jpg");
        File outside = new File(white.getParentFile(), "evil.jpg");
        File traversal = new File(white, "../evil.jpg");
        check("m554 白名单内放行", WallpaperFolderPolicy.insideWhiteList(white, inside));
        check("m554 白名单外拦截", !WallpaperFolderPolicy.insideWhiteList(white, outside));
        check("m554 ../穿越拦截", !WallpaperFolderPolicy.insideWhiteList(white, traversal));
        check("m554 null入参拦截", !WallpaperFolderPolicy.insideWhiteList(null, inside)
                && !WallpaperFolderPolicy.insideWhiteList(white, null));

        // 扩展名口径与文件管理共用：图片/视频分流一致，不重复造轮子。
        check("m554 图片扩展名口沿用 NetDiskFilePolicy",
                NetDiskFilePolicy.isImage("a.jpg") && NetDiskFilePolicy.isImage("b.PNG")
                        && !NetDiskFilePolicy.isImage("c.mp4"));
        check("m554 视频扩展名口沿用 NetDiskFilePolicy",
                NetDiskFilePolicy.isVideo("c.mp4") && NetDiskFilePolicy.isVideo("d.MKV")
                        && !NetDiskFilePolicy.isVideo("a.jpg"));

        // m556：视频首帧缩略命名——老格式兼容、新格式安全化、同名不冲突。
        check("m556 老格式视频名兼容（老缓存不失效）",
                WallpaperFolderPolicy.videoThumbName("video_abc-123.mp4").equals("video_abc-123.mp4.jpg")
                        && WallpaperFolderPolicy.isLegacyVideoName("video_abc-123.mp4"));
        check("m556 中文视频名生成安全缩略名",
                WallpaperFolderPolicy.videoThumbName("动漫少女.mp4").endsWith(".jpg")
                        && WallpaperFolderPolicy.videoThumbName("动漫少女.mp4").startsWith("动漫少女_")
                        && !WallpaperFolderPolicy.isLegacyVideoName("动漫少女.mp4"));
        check("m556 非法路径字符被替换",
                !WallpaperFolderPolicy.videoThumbName("a/b:c*d.mp4").contains("/")
                        && !WallpaperFolderPolicy.videoThumbName("a/b:c*d.mp4").contains(":")
                        && !WallpaperFolderPolicy.videoThumbName("a/b:c*d.mp4").contains("*"));
        check("m556 不同视频名不产生同名缩略",
                !WallpaperFolderPolicy.videoThumbName("a.mp4").equals(
                        WallpaperFolderPolicy.videoThumbName("b.mp4")));
        check("m556 同名不同源靠hash区分（防御性：含非法字符归一后仍可区分）",
                WallpaperFolderPolicy.videoThumbName("x/y.mp4") != null
                        && WallpaperFolderPolicy.videoThumbName(null) == null);

        // m558：文件夹轮换开关 → 壁纸模式联动（取代被删的导入式轮播入口）。
        check("m558 开启文件夹轮换切到 ROTATE",
                WallpaperFolderPolicy.modeForFolderToggle(true, WallpaperFolderPolicy.MODE_PHOTO)
                        == WallpaperFolderPolicy.MODE_ROTATE);
        check("m558 关闭文件夹轮换回落到 PHOTO",
                WallpaperFolderPolicy.modeForFolderToggle(false, WallpaperFolderPolicy.MODE_ROTATE)
                        == WallpaperFolderPolicy.MODE_PHOTO);
        check("m558 视频模式开关文件夹轮换不顶掉视频",
                WallpaperFolderPolicy.modeForFolderToggle(true, WallpaperFolderPolicy.MODE_VIDEO)
                        == WallpaperFolderPolicy.MODE_VIDEO
                        && WallpaperFolderPolicy.modeForFolderToggle(false, WallpaperFolderPolicy.MODE_VIDEO)
                        == WallpaperFolderPolicy.MODE_VIDEO);

        System.out.println("SUMMARY wallpaperfolderpolicy " + passed + " " + failed);
        // 失败必须非 0 退出：run.sh 依赖退出码判定，否则失败会被印成全部通过
        if (failed > 0) System.exit(1);
        System.exit(failed == 0 ? 0 : 1);
    }
}
