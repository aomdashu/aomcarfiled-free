package cn.aomcarfiled.data;

import java.io.File;
import java.util.Arrays;
import java.util.Comparator;

/**
 * m554：文件夹轮换（免导入）的纯规则层（不依赖 Android/Context，可离线断言）。
 *
 * <p>用户「主题壁纸参考乐酷更新」第二批：把图片/视频丢进 Download 下的固定文件夹，
 * 桌面直接轮换，免去逐张导入。图片与视频各一个文件夹，与网盘下载同根目录。
 *
 * <p>为什么单独拆一层：2G 车机上"文件扫描 → 排序 → 索引"是纯字符串/元数据操作，
 * 没有任何 Android 依赖，放进纯 Java 类就能用 javac 离线钉住边界（排序、截断、
 * 路径穿越拦截），不必起模拟器。扩展名判断复用 {@link NetDiskFilePolicy}，不重复定义，
 * 与文件管理"这是不是图片/视频"的口径永远一致。
 */
public final class WallpaperFolderPolicy {

    /** 轮换池上限，与 WallpaperStore.MAX_IMAGES 同口径；外部视频也按此截断控内存。 */
    public static final int MAX_FILES = 12;

    /** 文件路径前缀标记：resolveForDisplay 见到它才走"白名单目录下的绝对路径"分支。 */
    public static final String EXT_PREFIX = "@ext:";

    /** 壁纸模式常量镜像（与 WallpaperStore 的 OFF/PHOTO/ROTATE/VIDEO 同值，纯类不依赖它）。 */
    public static final int MODE_OFF = 0, MODE_PHOTO = 2, MODE_ROTATE = 3, MODE_VIDEO = 5;

    /**
     * m558：切换「图片文件夹轮换」开关后的目标模式（纯函数，可离线断言）。
     *
     * <p>开启 → ROTATE（文件夹图要轮播，取代被删掉的导入式轮播入口）；
     * 关闭 → PHOTO（回到单张静态，当前图保留）；
     * 当前是 VIDEO 时一律不碰（关图片开关不能把正在播的视频壁纸顶掉）。
     */
    public static int modeForFolderToggle(boolean on, int currentMode) {
        if (currentMode == MODE_VIDEO) return MODE_VIDEO;
        return on ? MODE_ROTATE : MODE_PHOTO;
    }

    private static final Comparator<File> NAME_ASC = new Comparator<File>() {
        @Override public int compare(File a, File b) {
            return a.getName().compareTo(b.getName());
        }
    };

    private WallpaperFolderPolicy() {}

    /** 文件名升序排序，保证轮换顺序稳定（不按 mtime，下载先后会变）。 */
    public static void sort(File[] files) {
        if (files != null) Arrays.sort(files, NAME_ASC);
    }

    /**
     * 轮播索引：从 elapsed/interval 得到整数圈位，叠加手动 shift，再对 size 取模。
     * size<=0 返回 -1（无图可切），调用方据此回落到静态图。
     */
    public static int rotationIndex(long elapsedMs, int intervalSeconds, int size, int shift) {
        if (size <= 0) return -1;
        long interval = Math.max(1, intervalSeconds) * 1000L;
        long step = Math.max(0, elapsedMs) / interval;
        long idx = (step + shift) % size;
        if (idx < 0) idx += size;   // shift 为负时兜底
        return (int) idx;
    }

    /** 同名冲突后缀："a.jpg" → "a_1.jpg"；n>=1。用于"移入文件夹"时避免覆盖。 */
    public static String withIndexSuffix(String name, int n) {
        if (name == null) return "";
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        return base + "_" + Math.max(1, n) + ext;
    }

    /**
     * m556：视频首帧缩略文件名（纯函数、确定性、可离线断言）。
     *
     * <p>旧规则只认 {@code video_<uuid>.mp4}，m554 文件夹轮换用视频原名（如「动漫少女.mp4」）
     * 正则不匹配 → 永远生成不了 .vthumb → 长视频首帧落地前没有垫图、黑屏久。这里把命名收口：
     * 老格式原样加 .jpg（兼容已缓存的老视频，老用户零影响）；新格式过滤非法字符 + 短 hash
     * 后缀（防非法路径字符、防不同视频同名冲突）。
     */
    public static String videoThumbName(String videoFileName) {
        if (videoFileName == null || videoFileName.length() == 0) return null;
        // 老格式保持原名 + .jpg，与既有 .vthumb 缓存完全一致，老视频不失效。
        if (videoFileName.matches("video_[a-zA-Z0-9_-]+\\.mp4")) return videoFileName + ".jpg";
        int dot = videoFileName.lastIndexOf('.');
        String base = dot > 0 ? videoFileName.substring(0, dot) : videoFileName;
        StringBuilder sb = new StringBuilder(base.length() + 16);
        for (int i = 0; i < base.length(); i++) {
            char ch = base.charAt(i);
            if (ch == '/' || ch == '\\' || ch == ':' || ch == '*' || ch == '?'
                    || ch == '"' || ch == '<' || ch == '>' || ch == '|'
                    || ch == '\n' || ch == '\r') {
                sb.append('_');
            } else {
                sb.append(ch);
            }
            if (sb.length() >= 60) break;   // 限长，防超长中文名超过文件名上限
        }
        String safe = sb.length() == 0 ? "v" : sb.toString();
        String hex = Integer.toHexString(videoFileName.hashCode());   // 可能为负号开头的十六进制，仍是合法文件名
        return safe + "_" + hex + ".jpg";
    }

    /** 是否为旧格式视频名（导入时重命名的 video_<uuid>.mp4）——决定缩略命名是否走兼容分支。 */
    public static boolean isLegacyVideoName(String videoFileName) {
        return videoFileName != null && videoFileName.matches("video_[a-zA-Z0-9_-]+\\.mp4");
    }

    /**
     * 防目录穿越：给定白名单目录与候选绝对路径，判断候选是否确实位于该目录正下方。
     * 用 canonical path + 分隔前缀比较，"../" 与软链逃出都挡住。
     */
    public static boolean insideWhiteList(File whiteDir, File candidate) {
        if (whiteDir == null || candidate == null) return false;
        try {
            String base = whiteDir.getCanonicalPath();
            String path = candidate.getCanonicalPath();
            String prefix = base.endsWith(File.separator) ? base : base + File.separator;
            return path.startsWith(prefix);
        } catch (Throwable t) {
            return false;
        }
    }
}
