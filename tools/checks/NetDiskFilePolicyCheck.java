import cn.aomcarfiled.data.NetDiskFilePolicy;

/**
 * m525：网盘文件规则（类型判断、文件名清洗、大小格式化、重定向合并、MIME）离线断言。
 * 不依赖 Android，纯 javac 直接跑；锚定「删除连接/光鸭 + 批量下载 + 文件管理」共用规则。
 */
public class NetDiskFilePolicyCheck {
    private static int passed, failed;

    private static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (ok) passed++; else failed++;
    }

    public static void main(String[] args) {
        check("图片类型（大小写不敏感）",
                NetDiskFilePolicy.isImage("a.jpg") && NetDiskFilePolicy.isImage("B.JPEG")
                        && NetDiskFilePolicy.isImage("c.webp") && !NetDiskFilePolicy.isImage("d.mp4")
                        && !NetDiskFilePolicy.isImage(null));
        check("视频类型（大小写不敏感）",
                NetDiskFilePolicy.isVideo("a.mp4") && NetDiskFilePolicy.isVideo("B.MKV")
                        && NetDiskFilePolicy.isVideo("c.3gp") && !NetDiskFilePolicy.isVideo("d.jpg"));
        check("APK 类型",
                NetDiskFilePolicy.isApk("app.APK") && !NetDiskFilePolicy.isApk("app.apk.zip"));
        check("文件名清洗",
                "a_b".equals(NetDiskFilePolicy.sanitizeFileName("a/b"))
                        && "x_y_z".equals(NetDiskFilePolicy.sanitizeFileName("x:y*z"))
                        && "download".equals(NetDiskFilePolicy.sanitizeFileName(".."))
                        && "download".equals(NetDiskFilePolicy.sanitizeFileName(null)));
        check("大小格式化",
                "512 B".equals(NetDiskFilePolicy.humanSize(512))
                        && "1.0 KB".equals(NetDiskFilePolicy.humanSize(1024))
                        && "1.5 MB".equals(NetDiskFilePolicy.humanSize(1572864))
                        && "?".equals(NetDiskFilePolicy.humanSize(-1)));
        check("重定向 URL 合并",
                "https://a.b/c/d".equals(NetDiskFilePolicy.resolveUrl(
                        "https://a.b/x/y", "/c/d"))
                        && "https://a.b/x/y".equals(NetDiskFilePolicy.resolveUrl(
                        "https://a.b/x/y", "")));
        check("MIME 映射",
                "application/vnd.android.package-archive".equals(NetDiskFilePolicy.mimeOf("a.apk"))
                        && "image/jpeg".equals(NetDiskFilePolicy.mimeOf("a.JPG"))
                        && "video/mp4".equals(NetDiskFilePolicy.mimeOf("a.mp4"))
                        && "application/octet-stream".equals(NetDiskFilePolicy.mimeOf("a.bin")));

        // m527：每类文件都有明确图标，APK 有专属图标，不再全用通用文件夹。
        // isDir 优先于扩展名；图片/视频/APK/未知各归其位。
        check("图标类型：文件夹优先",
                NetDiskFilePolicy.ICON_FOLDER == NetDiskFilePolicy.iconFor("a.apk", true)
                        && NetDiskFilePolicy.ICON_FOLDER == NetDiskFilePolicy.iconFor("x", true));
        check("图标类型：APK 专属",
                NetDiskFilePolicy.ICON_APK == NetDiskFilePolicy.iconFor("setup.apk", false)
                        && NetDiskFilePolicy.ICON_APK == NetDiskFilePolicy.iconFor("A.APK", false));
        check("图标类型：图片/视频/通用",
                NetDiskFilePolicy.ICON_IMAGE == NetDiskFilePolicy.iconFor("p.png", false)
                        && NetDiskFilePolicy.ICON_PLAY == NetDiskFilePolicy.iconFor("v.mp4", false)
                        && NetDiskFilePolicy.ICON_FILE == NetDiskFilePolicy.iconFor("r.txt", false)
                        && NetDiskFilePolicy.ICON_FILE == NetDiskFilePolicy.iconFor("noext", false));

        // m544：远端缩略图拉取判定——图片/视频纳入，目录/本地已存在/其他类型排除。
        check("m544 远端缩略图：图片和视频都要拉",
                NetDiskFilePolicy.shouldFetchRemoteThumb("photo.jpg", false, false)
                        && NetDiskFilePolicy.shouldFetchRemoteThumb("clip.mp4", false, false));
        check("m544 远端缩略图：目录/本地已存在/其他类型不拉",
                !NetDiskFilePolicy.shouldFetchRemoteThumb("folder", true, false)
                        && !NetDiskFilePolicy.shouldFetchRemoteThumb("photo.jpg", false, true)
                        && !NetDiskFilePolicy.shouldFetchRemoteThumb("doc.txt", false, false));
        check("m544 远端缩略图：大小写扩展名同样识别",
                NetDiskFilePolicy.shouldFetchRemoteThumb("PIC.PNG", false, false)
                        && NetDiskFilePolicy.shouldFetchRemoteThumb("MOVIE.MKV", false, false));
        check("m544 远端缩略图上限为 1MB（2G 流量兜底）",
                NetDiskFilePolicy.REMOTE_THUMB_MAX_BYTES == 1024L * 1024L);

        System.out.println("SUMMARY netdiskfilepolicy " + passed + " " + failed);
        // 失败必须非 0 退出：run.sh 依赖退出码判定，否则失败会被印成全部通过
        if (failed > 0) System.exit(1);
        System.exit(failed == 0 ? 0 : 1);
    }
}
