package cn.aomcarfiled.data;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/** 与Prefs共用备份文件；图片放files而非cache，清缓存不会丢掉用户选择。 */
public final class WallpaperStore {
    public static final int OFF = 0, COLOR = 1, PHOTO = 2, ROTATE = 3, SYSTEM = 4, VIDEO = 5;
    /**
     * m580：程序化动画壁纸（夜景/日景跟随昼夜）。
     *
     * <p>和 VIDEO 并列而不是它的子模式：VIDEO 走 MediaPlayer + TextureView 那条重链路，
     * 这个模式没有文件、没有解码器，只是壁纸层自己按帧画，两条路径互不干扰。
     */
    public static final int SCENE = 6;
    public static final int MAX_IMAGES = 12;
    private static final AtomicBoolean IMPORTING = new AtomicBoolean();

    public interface ImportCallback { void onDone(boolean success, String message); }
    private WallpaperStore() {}
    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("legacy_home", Context.MODE_PRIVATE);
    }
    /**
     * m582：**动画壁纸成为默认**。只有「从没选过壁纸」的机器（键不存在）才落到
     * SCENE；用户存过任何值（含刻意选的「关闭」= 0）一律照旧 —— 默认值只管首装，
     * 不去覆盖用户的选择。
     */
    public static int mode(Context c) {
        android.content.SharedPreferences p = prefs(c);
        int m = p.contains("wall_mode") ? p.getInt("wall_mode", SCENE) : SCENE;
        /*
         * m620（用户「单壁纸没有填充壁纸」）：图片模式却一张图都没有 → 视为动画壁纸。
         *
         * 怎么会出现这种状态：`wall_mode=PHOTO` 但 `wall_file` 为空（历史遗留、
         * 或选了单壁纸那一步没走完）。这时控制器按 PHOTO 去取文件拿到空串，
         * 结果整屏只剩底色 —— 用户看到的就是"壁纸没填充"。
         * 只在"图片列表和当前文件都空"时兜底，用户有图时不受影响，也不改写偏好。
         */
        if (m == PHOTO && files(c).length == 0
                && Prefs.wallFile(c).length() == 0) return SCENE;
        // 文件夹壁纸（ROTATE）走 rotationFiles()，不写 wall_files/wall_file；
        // 旧判据漏查 folderFiles() 会把选中的文件夹轮播误兜底回动画壁纸。
        if (m == ROTATE && rotationFiles(c).length == 0
                && Prefs.wallFile(c).length() == 0) return SCENE;
        return m;
    }
    public static boolean importing() { return IMPORTING.get(); }
    /**
     * 轮播间隔（秒）。**0 是合法值**（m618 用户要求）：表示"不按时间切"——
     * 视频壁纸播完那条再换下一个（见 VideoWallpaper 的 onFinished 与
     * WallpaperController 的视频分支）；图片轮播则为不自动切换。
     * 旧实现把下限夹到 15，导致 0 根本设不进来。
     */
    public static int intervalSeconds(Context c) {
        return Math.max(0, Math.min(3600, prefs(c).getInt("wall_interval_seconds", 30)));
    }
    public static void setInterval(Context c, int seconds) {
        prefs(c).edit().putInt("wall_interval_seconds", Math.max(0, Math.min(3600, seconds)))
                .putLong("wall_rotation_at", System.currentTimeMillis()).apply();
    }
    public static void setMode(Context c, int mode) {
        // m580：上限从 VIDEO 改到 SCENE —— 否则动画壁纸一写就被夹回视频模式。
        prefs(c).edit().putInt("wall_mode", Math.max(OFF, Math.min(SCENE, mode))).apply();
    }
    /**
     * 当前视频的相对路径 —— m298 起是**派生值**（以 wall_video_index 为准）。
     *
     * <h4>为什么不再当独立字段读</h4>
     *
     * 笔记本侧实车抓到一次 `wall_video_index=0` 但 `wall_video_file` 指向第 2 个视频。
     * 两个字段各写各的，必然漂移：`setVideoIndex` 只动 index、`importVideo` 只动 file、
     * `removeVideoAt` 两个都动但用的是**删前**的 index。
     *
     * 真车 UI 上没有一处读 file，所以漂移平时看不见；但只要有一条路径读它
     * （备份恢复、老版本数据、清缓存后重建），就会播出与「当前选中」不同的那一条。
     *
     * 现在 file 是 index 的**投影**：videoList()[videoIndex()]。唯一事实源是
     * 列表 + 下标；file 仍会被 setVideoIndex 同步落盘，但只作为快照供迁移/备份读。
     *
     * 列表为空时才回落到 legacy 单文件字段 —— 那是「一条视频」时代的格式，
     * 列表化之后由 videoList() 自己把它并成单项，这里只在列表真为空时露头。
     */
    public static String videoFile(Context c) {
        List<String> list = videoList(c);
        if (!list.isEmpty()) {
            int idx = videoIndex(c);
            // m623：池子变了（文件夹里增删视频）之后 index 会落在列表之外 ——
            // 原来直接走 legacy 回落，而列表化之后 legacy 是空的，于是「当前视频」
            // 会静默变成空：播放器不动、设置页的当前片卡也整块消失。
            // 这里按轮播语义取模收敛，宁可换一条播，也不让「当前」凭空没有。
            if (idx >= 0 && idx < list.size()) return list.get(idx);
            int wrapped = list.size() > 0 ? Math.abs(idx) % list.size() : 0;
            return list.get(wrapped);
        }
        return rawVideoFile(c);
    }

    /** legacy 单文件字段原文。只在 {@link #videoFile} 的回落分支与 videoList() 内使用。 */
    private static String rawVideoFile(Context c) {
        return prefs(c).getString("wall_video_file", "");
    }

    // ---- 视频列表（2026-11-11 用户要求照参考图扩展）：多视频 + 轮播/手势切换 ----
    public static final int MAX_VIDEOS = 6;

    /** 视频列表（相对路径）；旧单文件配置自动并入列表首位。 */
    public static List<String> videoList(Context c) {
        // m554：文件夹视频开关开且池非空 → 用外部目录（@ext: 绝对路径，免导入）；
        // 否则走原有"已导入列表"。所有视频消费者（控制器/切换/缩略图）都走这个方法，
        // 在源头切换数据源，口径统一，不必逐个改调用点。无权限/空池自动回落已导入。
        String[] external = folderVideos(c);
        if (external.length > 0) {
            List<String> ext = new ArrayList<>();
            for (String s : external) ext.add(s);
            return ext;
        }
        List<String> out = new ArrayList<>();
        String raw = prefs(c).getString("wall_video_files", "");
        if (raw.length() > 0) {
            try {
                org.json.JSONArray arr = new org.json.JSONArray(raw);
                for (int i = 0; i < arr.length() && i < MAX_VIDEOS; i++) {
                    String v = arr.optString(i, "");
                    if (v.length() > 0) out.add(v);
                }
            } catch (Exception ignored) { }
        }
        if (out.isEmpty()) {
            // m298：这里必须读原文而不是 videoFile()——后者现在会反过来调 videoList()。
            String legacy = rawVideoFile(c);
            if (legacy.length() > 0) out.add(legacy);
        }
        return out;
    }

    /** m34：图片轮播的手动切换偏移（负一屏纵向滑动=下一张/上一张），叠加在自动轮播取模上。 */
    public static int rotateShift(Context c) {
        return prefs(c).getInt("wall_rotate_shift", 0);
    }

    /**
     * m619（用户「文件夹壁纸需要显示缩略图」+ 点某张即从它开始）：把轮播起点对到第 index 张。
     *
     * <p>**必须顺手把 mode 切成 ROTATE**（m620 修 m619 的漏）：用户可能在「单壁纸」
     * 模式下点「文件夹壁纸」里的缩略图，若只改偏移不改模式，读取仍走
     * {@code currentStaticFile}（此时 wall_file 往往是空的）—— 结果是一张图都不画，
     * 看起来就是「单壁纸没有填充壁纸」。点文件夹里的某张，语义本来就是"进入文件夹壁纸
     * 并从这张开始"，所以模式跟着切。
     */
    public static void startRotationAt(Context c, int index) {
        prefs(c).edit()
                .putInt("wall_mode", ROTATE)
                .putInt("wall_rotate_shift", Math.max(0, index))
                .putLong("wall_rotation_at", System.currentTimeMillis())
                .apply();
    }

    public static void setRotateShift(Context c, int delta) {
        prefs(c).edit().putInt("wall_rotate_shift",
                prefs(c).getInt("wall_rotate_shift", 0) + delta).apply();
    }

    public static int videoIndex(Context c) {
        List<String> list = videoList(c);
        return Math.max(0, Math.min(Math.max(0, list.size() - 1),
                prefs(c).getInt("wall_video_index", 0)));
    }

    /**
     * m298：下标与 file 快照**同一笔事务**落盘。
     *
     * 旧实现只写 index，file 停在最后一次 import 的那条 —— 用户切到第 1 条，
     * file 还指着第 3 条。UI 全走 index 所以看不出来，但备份恢复后就会播错。
     * 同时把 index 收敛进 [0, size-1]：越界下标读出来本来也是 clamp 的，
     * 落盘成非法值只会让下一个读者再 clamp 一次。
     */
    public static void setVideoIndex(Context c, int index) {
        List<String> list = videoList(c);
        int next = list.isEmpty() ? 0 : Math.max(0, Math.min(list.size() - 1, index));
        android.content.SharedPreferences.Editor edit = prefs(c).edit()
                .putInt("wall_video_index", next);
        if (!list.isEmpty()) edit.putString("wall_video_file", list.get(next));
        edit.apply();
    }

    /**
     * m298：收敛历史漂移（index 越界、file 快照与 index 不符）。幂等。
     *
     * 只修指向关系，不动列表本身 —— 用户选的是哪条视频这个事实必须保留。
     *
     * @return 是否真的改过值（自检与设置页都用它判断"要不要提示"）
     */
    public static boolean repairVideoPointers(Context c) {
        List<String> list = videoList(c);
        if (list.isEmpty()) return false;
        android.content.SharedPreferences p = prefs(c);
        int idx = p.getInt("wall_video_index", 0);
        int fixed = Math.max(0, Math.min(list.size() - 1, idx));
        String want = list.get(fixed);
        boolean changed = fixed != idx || !want.equals(rawVideoFile(c));
        if (changed) {
            p.edit().putInt("wall_video_index", fixed)
                    .putString("wall_video_file", want).apply();
        }
        return changed;
    }

    public static boolean videoSound(Context c) {
        return prefs(c).getBoolean("wall_video_sound", false);
    }

    public static void setVideoSound(Context c, boolean on) {
        prefs(c).edit().putBoolean("wall_video_sound", on).apply();
    }

    public static boolean videoRotate(Context c) {
        return prefs(c).getBoolean("wall_video_rotate", true);
    }

    public static void setVideoRotate(Context c, boolean on) {
        prefs(c).edit().putBoolean("wall_video_rotate", on).apply();
    }

    // ---- m554：文件夹轮换（免导入）双开关 + 扫描缓存 ----
    // 两个开关默认关：关闭时完全走既有逻辑（图片日夜组 / 视频已导入列表），老用户零影响。
    // 开关只是"是否读外部文件夹"的总闸；文件仍在 Download 子目录，不在 prefs 里存列表，
    // 这样网盘下载的文件移进来就自动进池、删掉就自动出池，不维护第二份状态。
    /**
     * m618：**文件夹轮换的开关已删除**，轮播一律读文件夹（用户「轮播壁纸默认读文件夹，
     * 简化选择」）。保留方法签名只为不牵动调用点，恒返回 true。
     */
    public static boolean folderRotate(Context c) {
        return true;
    }

    private static boolean folderRotateLegacy(Context c) {
        return prefs(c).getBoolean("wall_folder_rotate", false);
    }
    public static void setFolderRotate(Context c, boolean on) {
        /*
         * m558：文件夹轮换取代「导入式轮播」后，开启文件夹开关必须同时把图片模式切到
         * ROTATE —— 原来靠导入轮播图把 wall_mode 写成 ROTATE，现在那条入口删了，
         * 不开模式的话开关亮着却只显示单张，用户又会觉得"没生效"。关闭时回落 PHOTO，
         * 当前静态图保留。视频模式(VIDEO)不碰，避免关图片开关把视频壁纸顶掉。
         */
        SharedPreferences.Editor ed = prefs(c).edit().putBoolean("wall_folder_rotate", on);
        int target = WallpaperFolderPolicy.modeForFolderToggle(on, mode(c));
        if (target != mode(c)) ed.putInt("wall_mode", target);
        ed.apply();
        invalidateFolderCache();
    }
    /** m618：视频文件夹轮换开关同样删除，恒读文件夹。 */
    public static boolean videoFolderRotate(Context c) {
        return true;
    }

    private static boolean videoFolderRotateLegacy(Context c) {
        return prefs(c).getBoolean("wall_video_folder_rotate", false);
    }
    public static void setVideoFolderRotate(Context c, boolean on) {
        prefs(c).edit().putBoolean("wall_video_folder_rotate", on).apply();
    }

    /*
     * 外部目录扫描节流：壁纸轮换 tick 每 interval 唤醒一次、相邻预热也会读，2G 车机
     * 不能每次都 listFiles。缓存的是"路径字符串数组 + 时间戳"（不缓存位图，常驻内存
     * 只有 ≤12 个短字符串），30s 内复用；文件增删由文件管理操作后主动 invalidate。
     */
    private static String[] sFolderCache;
    private static String[] sVideoFolderCache;
    private static long sFolderCacheAt;
    private static long sVideoFolderCacheAt;
    private static final long FOLDER_CACHE_MS = 30_000L;

    /** 文件管理移入/移出/删除后调，让下一帧轮换立刻重扫，不必等 30s 缓存过期。 */
    public static void invalidateFolderCache() {
        sFolderCache = null;
        sVideoFolderCache = null;
        sFolderCacheAt = 0L;
        sVideoFolderCacheAt = 0L;
    }

    /**
     * 扫描外部轮换池目录，返回带 @ext: 前缀的绝对路径字符串（≤12）。
     * 只做元数据过滤+排序，不解码；无 READ 权限或目录不可读时返回空数组（回落已导入图）。
     */
    private static String[] scanFolder(File dir, boolean images) {
        File[] list = dir.listFiles();
        if (list == null || list.length == 0) return new String[0];
        java.util.ArrayList<File> picked = new java.util.ArrayList<>();
        for (File f : list) {
            if (!f.isFile()) continue;
            String name = f.getName();
            String ln = name.toLowerCase(java.util.Locale.US); boolean want = images && (ln.endsWith(".jpg") || ln.endsWith(".jpeg") || ln.endsWith(".png") || ln.endsWith(".webp") || ln.endsWith(".bmp"));
            if (want) picked.add(f);
        }
        if (picked.isEmpty()) return new String[0];
        File[] arr = picked.toArray(new File[0]);
        WallpaperFolderPolicy.sort(arr);
        int n = Math.min(WallpaperFolderPolicy.MAX_FILES, arr.length);
        String[] out = new String[n];
        for (int i = 0; i < n; i++) out[i] = WallpaperFolderPolicy.EXT_PREFIX + arr[i].getAbsolutePath();
        return out;
    }

    /** 图片轮换池当前文件列表（带缓存）；未开启或不可读时返回空数组。 */
    public static String[] folderFiles(Context c) {
        long now = System.currentTimeMillis();
        if (sFolderCache != null && now - sFolderCacheAt < FOLDER_CACHE_MS) return sFolderCache;
        String[] out;
        try {
            out = folderRotate(c) ? scanFolder(new File(c.getExternalFilesDir(null), "wallpaper_folder"), true) : new String[0];
        } catch (Throwable t) {
            out = new String[0];
        }
        sFolderCache = out;
        sFolderCacheAt = now;
        return out;
    }

    /** 视频轮换池当前文件列表（带缓存）；未开启或不可读时返回空数组。 */
    public static String[] folderVideos(Context c) {
        long now = System.currentTimeMillis();
        if (sVideoFolderCache != null && now - sVideoFolderCacheAt < FOLDER_CACHE_MS) return sVideoFolderCache;
        String[] out;
        try {
            out = videoFolderRotate(c) ? scanFolder(new File(c.getExternalFilesDir(null), "video_folder"), false) : new String[0];
        } catch (Throwable t) {
            out = new String[0];
        }
        sVideoFolderCache = out;
        sVideoFolderCacheAt = now;
        return out;
    }

    /**
     * 图片轮换的有效文件源：开关开且池非空 → 外部文件夹；否则回落到已导入的日夜组。
     * 与 files() 的区别仅在于此，currentFile/nextDelay/预热都改读它。
     */
    public static String[] rotationFiles(Context c) {
        String[] external = folderFiles(c);
        return external.length > 0 ? external : files(c);
    }

    /**
     * 把"显示名"解析成可解码文件：@ext: 前缀 = 外部轮换池绝对路径，经双白名单校验后放行；
     * 其余仍走原 resolve（filesDir 相对路径），安全边界不变。
     */
    public static File resolveForDisplay(Context c, String name) throws IOException {
        if (name != null && name.startsWith(WallpaperFolderPolicy.EXT_PREFIX)) {
            String path = name.substring(WallpaperFolderPolicy.EXT_PREFIX.length());
            File candidate = new File(path).getCanonicalFile();
            File wp = new File(c.getExternalFilesDir(null), "wallpaper_folder");
            File vd = new File(c.getExternalFilesDir(null), "video_folder");
            if (WallpaperFolderPolicy.insideWhiteList(wp, candidate)
                    || WallpaperFolderPolicy.insideWhiteList(vd, candidate)) {
                return candidate.isFile() ? candidate : null;
            }
            return null;
        }
        return resolve(c, name);
    }

    /**
     * m551：壁纸手势总开关（图片/视频共用一个按钮），默认开。
     *
     * <p>负一屏纵向滑动切壁纸——图片轮播切上一张/下一张、视频切上一个/下一个，
     * 都受这一个开关控制。GardenActivity 手势入口读它。
     *
     * <p>老用户迁移：新键不存在时看旧的 wall_image_gesture / wall_video_gesture，
     * 任一关闭则总开关关闭——不丢老用户此前的设置；两个旧键不再写入，仅作迁移读取。
     */
    public static boolean wallGesture(Context c) {
        SharedPreferences p = prefs(c);
        if (!p.contains("wall_gesture")) {
            return p.getBoolean("wall_image_gesture", true)
                    && p.getBoolean("wall_video_gesture", true);
        }
        return p.getBoolean("wall_gesture", true);
    }

    public static void setWallGesture(Context c, boolean on) {
        prefs(c).edit().putBoolean("wall_gesture", on).apply();
    }

    /** 移除列表第 index 个视频（含文件删除）；返回是否删除成功。 */
    public static boolean removeVideoAt(Context c, int index) {
        List<String> list = videoList(c);
        if (index < 0 || index >= list.size()) return false;
        String removed = list.remove(index);
        /*
         * m298：这里原来用 `videoIndex(c)` 收敛，而它在 list 已被 remove 之后又去
         * prefs 里读了一次**旧列表**做的 clamp —— 删第 0 条时，旧 index=0、旧列表
         * 长度还是删前的，clamp 结果仍是 0，看似没事；但删的是**当前条之前**的条目时
         * 下标就该前移一位，它没移，于是"删掉第 1 条之后自动跳到第 2 条"。
         * 直接用删后的 list 长度收敛，并且把 file 快照一起对齐。
         */
        int fixedIndex = Math.max(0, Math.min(list.size() - 1, index));
        android.content.SharedPreferences.Editor edit = prefs(c).edit()
                .putString("wall_video_files", jsonOf(list))
                .putInt("wall_video_index", fixedIndex);
        if (!list.isEmpty()) edit.putString("wall_video_file", list.get(fixedIndex));
        // m224：删空时 legacy 单文件字段必须一起清掉。videoList() 在列表为空时会
        // 把 wall_video_file 当"单个视频"读回来，不清就会让刚删掉的视频又冒出来，
        // 且 wall_mode 还停在 VIDEO，壁纸控制器照着这个已删文件去播。
        if (list.isEmpty()) edit.remove("wall_video_file").putInt("wall_video_index", 0);
        boolean ok = edit.commit();
        if (ok && removed.length() > 0) {
            deleteOwnedVideo(c, removed);
            cn.aomcarfiled.ui.WallpaperController.evictVideoCache(new File(removed).getName());
            invalidateFolderCache();
            pruneOrphanVideoThumbs(c);
        }
        // m224：删掉最后一个视频 → 关掉视频模式改用图片壁纸；没有图片时用内置默认图兜底。
        if (ok && list.isEmpty() && mode(c) == VIDEO) fallbackToImage(c);
        return ok;
    }

    /**
     * m224：壁纸删空后的统一兜底——回到图片壁纸。
     * 还有图片：沿用当前选中的那张（不在列表里就取第一张），模式回 PHOTO；
     * 一张都不剩：从 assets 重铺内置默认图（用户点了"默认壁纸"的同款入口），
     * 万一铺图失败至少把模式关掉，不让控制器对着空列表空转。
     */
    private static void fallbackToImage(Context c) {
        String[] images = files(c);
        if (images.length == 0) {
            // m582：一张图都不剩就交给动画壁纸（内置默认图已删除）
            prefs(c).edit().putInt("wall_mode", SCENE).apply();
            return;
        }
        String current = activeCurrentFile(c);
        boolean valid = false;
        for (String image : images) {
            if (image.equals(current)) { valid = true; break; }
        }
        if (!valid) current = images[0];
        // 多张图沿用轮播，单张图静态——与用户导入视频前的图片配置观感一致。
        // m548：写回生效组，不串组。
        SharedPreferences.Editor ed = prefs(c).edit()
                .putInt("wall_mode", images.length > 1 ? ROTATE : PHOTO);
        writeCurrentFile(ed, c, current);
        ed.apply();
    }

    /**
     * 移除一张图片（2026-11-12 小图 UI）：同步列表、被删文件一并删除；当前
     * 静态图指向被删那张时回退到相邻一张；列表删空改用内置默认壁纸兜底（m224）。
     */
    public static boolean removeImageAt(Context c, int index) {
        String[] files = files(c);
        if (index < 0 || index >= files.length) return false;
        // m559：单组固定键（保留取键调用，日后若再分组只改这一处）。
        String filesKey = activeFilesKey(c);
        String fileKey = activeFileKey(c);
        String removed = files[index];
        List<String> rest = new ArrayList<>();
        for (int i = 0; i < files.length; i++) if (i != index) rest.add(files[i]);
        StringBuilder join = new StringBuilder();
        for (int i = 0; i < rest.size(); i++) {
            if (i > 0) join.append(',');
            join.append(rest.get(i));
        }
        SharedPreferences p = prefs(c);
        boolean ok = p.edit().putString(filesKey, join.toString()).commit();
        if (ok && removed.length() > 0) {
            deleteOwnedImage(c, removed);
            cn.aomcarfiled.ui.WallpaperController.evictImageCache(removed);
            invalidateFolderCache();
        }
        if (ok && removed.equals(p.getString(fileKey, ""))) {
            String next = rest.isEmpty() ? "" : rest.get(Math.max(0, Math.min(index, rest.size() - 1)));
            p.edit().putString(fileKey, next).commit();
        }
        // m224：删掉最后一张图片，原来模式停 PHOTO/ROTATE 但 wall_files 空、
        // wall_file 被清成 ""，壁纸控制器对着空名什么都不画（纯色底/黑底）。
        // 改为重铺内置默认图兜底，用户看到的永远是完整壁纸而不是空背景。
        // 只在图片模式（PHOTO/ROTATE）下兜底——视频/纯色/关闭模式不受影响。
        int m = mode(c);
        if (ok && rest.isEmpty() && (m == PHOTO || m == ROTATE)) {
            // m582：删掉最后一张图 → 动画壁纸（不再重铺内置图）
            p.edit().putInt("wall_mode", SCENE).apply();
        }
        return ok;
    }

    /**
     * m248：按相对路径移除一张图。
     *
     * <p>为什么需要：设置页缩略条只展示用户自己的图（原本要滤掉内置默认图，m582 起那张图已删）。
     * 展示下标与 files() 下标不再相等，调用方拿不到真实下标。按路径定位
     * 既避开这个错位，也不再依赖"显示顺序 == 存储顺序"。
     */
    public static boolean removeImage(Context c, String relative) {
        String[] files = files(c);
        for (int i = 0; i < files.length; i++) {
            if (files[i].equals(relative)) return removeImageAt(c, i);
        }
        return false;
    }

    /** 一键清空壁纸（2026-11-11 参考图）：图片与视频列表、文件全部清除，落回内置默认壁纸。 */
    public static void clearAll(Context c) {
        SharedPreferences p = prefs(c);
        List<String> videos = videoList(c);
        for (String v : videos) deleteOwnedVideo(c, v);
        String[] images = files(c);
        for (String image : images) deleteOwnedImage(c, image);
        /*
         * m242：wall_file 也要一起清。
         *
         * 旧实现只 remove 了三个列表键，wall_file 还留着指向已删文件的悬空引用，
         * 谁读到谁白解码一次。现在列表键与单文件键同批清干净（m582 起清空后落动画模式）。
         */
        p.edit().remove("wall_files").remove("wall_video_files").remove("wall_video_file")
                .remove("wall_video_index").remove("wall_file")
                .putInt("wall_mode", SCENE).apply();
        /*
         * m242（用户拍板）：清空后自动落回内置默认壁纸，与 m224「删掉最后一张图」同口径。
         *
         * 旧行为是直接把 wall_mode 写成 OFF，壁纸层就 drawColor(Ui.BG) 铺一层近黑，
         * 桌面整屏发灰黑、只剩 Dock 和卡片，读起来就是"桌面坏了"。
         * 但用户点"清空"的本意是「把我导入的那些删掉」，不是「我要一块黑屏」。
         * 铺图失败才退回关闭态，至少语义上不静默。
         */
        // m582：清空后落到动画壁纸 —— 用户点清空的本意是「删掉我导入的那些」，
        // 不是「要一块黑屏」；内置默认图已删除，动画就是那张永远在的底。
        p.edit().putInt("wall_mode", SCENE).apply();
        // m775：同步清理全部磁盘缩略图缓存、目录扫描缓存及内存位图缓存。
        deleteAllVideoThumbs(c);
        invalidateFolderCache();
        cn.aomcarfiled.ui.WallpaperController.clearAllCaches();
    }

    /** m775：清空 wallpapers/.vthumb 目录下全部首帧缩略图缓存。 */
    private static void deleteAllVideoThumbs(Context c) {
        try {
            File dir = new File(new File(c.getFilesDir(), "wallpapers"), ".vthumb");
            File[] files = dir.isDirectory() ? dir.listFiles() : null;
            if (files == null) return;
            for (File f : files) {
                if (f != null && f.isFile()) f.delete();
            }
        } catch (Throwable ignored) {}
    }

    /** m775：清理已不存在对应视频的孤立 .vthumb 缩略图缓存（释放 /data 空间）。 */
    private static void pruneOrphanVideoThumbs(Context c) {
        try {
            File dir = new File(new File(c.getFilesDir(), "wallpapers"), ".vthumb");
            File[] thumbs = dir.isDirectory() ? dir.listFiles() : null;
            if (thumbs == null || thumbs.length == 0) return;
            java.util.HashSet<String> keep = new java.util.HashSet<>();
            for (String v : videoList(c)) {
                String base = v.startsWith(WallpaperFolderPolicy.EXT_PREFIX)
                        ? new File(v.substring(WallpaperFolderPolicy.EXT_PREFIX.length())).getName()
                        : new File(v).getName();
                String tn = WallpaperFolderPolicy.videoThumbName(base);
                if (tn != null) keep.add(tn);
            }
            for (File f : thumbs) {
                if (f != null && f.isFile() && !keep.contains(f.getName())) f.delete();
            }
        } catch (Throwable ignored) {}
    }

    private static void deleteOwnedImage(Context c, String relative) {
        if (relative == null || !relative.startsWith("wallpapers/")) return;
        try {
            File f = resolve(c, relative);
            if (f != null) f.delete();
        } catch (java.io.IOException ignored) { }
    }

    private static List<String> append(List<String> list, String value) {
        List<String> out = new ArrayList<>(list);
        out.add(value);
        return out;
    }

    private static String jsonOf(List<String> list) {
        org.json.JSONArray arr = new org.json.JSONArray();
        for (String v : list) arr.put(v == null ? "" : v);
        return arr.toString();
    }
    // m559：删除日夜双壁纸组——壁纸永远只有一套（wall_files/wall_file）。
    // 旧的 wall_files_night / wall_file_night / wall_editing_night 键不再读写，
    // 但保留在用户 prefs 里不删（回滚可恢复，且不额外写盘）。夜间只保留"变暗"遮罩。

    /** 壁纸文件列表键 / 当前静态文件键：m559 起固定日间单组，不再随昼夜切换。 */
    private static String activeFilesKey(Context c) {
        return "wall_files";
    }
    private static String activeFileKey(Context c) {
        return "wall_file";
    }
    private static String activeCurrentFile(Context c) {
        return prefs(c).getString(activeFileKey(c), "");
    }
    private static void writeCurrentFile(android.content.SharedPreferences.Editor ed, Context c, String value) {
        ed.putString(activeFileKey(c), value);
    }

    /** m548：点缩略图「设为静态」——写当前生效组，不串组。 */
    public static void setStaticFile(Context c, String relative) {
        prefs(c).edit().putString(activeFileKey(c), relative).apply();
    }

    private static String[] parseFiles(String value) {
        if (value == null || value.length() == 0) return new String[0];
        String[] all = value.split(",");
        if (all.length <= MAX_IMAGES) return all;
        return java.util.Arrays.copyOf(all, MAX_IMAGES);
    }

    /**
     * 图片列表。
     *
     * <p>m620：列表键为空时从磁盘自愈一次 —— 实测有机器 `/data/.../files/wallpapers/`
     * 里躺着导入过的 `wall_*.jpg`，而 `wall_files` 键是空的（历史写入丢过一次），
     * 表现就是"单壁纸没填充壁纸"。真·空白机器上这次扫描立刻返回空，之后靠
     * {@link #sHealTried} 不再重复扫。
     */
    public static String[] files(Context c) {
        // m559：删除日夜双壁纸组——永远只用一组图（老用户的日间组），夜间不再换图。
        String[] parsed = parseFiles(prefs(c).getString("wall_files", ""));
        if (parsed.length > 0) return parsed;
        return healFilesFromDisk(c);
    }

    /*
     * m620：这里原来有个 "进程内只试一次" 的开关，实测在设备上是**反效果** ——
     * 启动早期某一次调用（目录还没就绪/时机太早）扫空之后就再也不试了，
     * 明明磁盘上有图也永远修不回来。去掉这个限制：一次 listFiles + 几个字符串匹配
     * 在启动期只有一次真实成本（找到就写回偏好，之后走正常路径不再扫）。
     */
    private static String[] healFilesFromDisk(Context c) {
        try {
            File dir = new File(c.getFilesDir(), "wallpapers");
            File[] list = dir.listFiles();
            if (list == null) return new String[0];
            java.util.ArrayList<String> found = new java.util.ArrayList<>();
            for (File f : list) {
                // 只认本模块写出来的文件名：wall_<uuid>_<n>.jpg / wall_<uuid>_r.jpg
                String name = f.getName();
                if (f.isFile() && name.matches("wall_[A-Za-z0-9-]+(_[0-9]+|_r)\\.jpg")) {
                    found.add("wallpapers/" + name);
                }
            }
            if (found.isEmpty()) {
                android.util.Log.i("aomcarfiled.Wallpaper", "files 自愈：目录里没有 wall_*.jpg");
                return new String[0];
            }
            java.util.Collections.sort(found);
            String[] out = found.toArray(new String[0]);
            if (out.length > MAX_IMAGES) out = java.util.Arrays.copyOf(out, MAX_IMAGES);
            StringBuilder join = new StringBuilder();
            for (String v : out) { if (join.length() > 0) join.append(','); join.append(v); }
            prefs(c).edit().putString("wall_files", join.toString())
                    .putString("wall_file", out[0]).apply();
            android.util.Log.i("aomcarfiled.Wallpaper",
                    "files 自愈：" + out.length + " 张（磁盘上有、列表键丢了）");
            return out;
        } catch (Throwable t) {
            return new String[0];
        }
    }

    /**
     * 当前静态文件：m559 起单一组，直接读 wall_file。
     *
     * <p>m620：`wall_file` 空但列表里有图（导入写成功、单文件键被清/丢失）时，
     * 回落到列表第一张 —— 否则 PHOTO 模式会拿到空串，整屏只有底色。
     */
    public static String currentStaticFile(Context c) {
        String cur = Prefs.wallFile(c);
        if (cur.length() > 0) return cur;
        String[] fs = files(c);
        return fs.length > 0 ? fs[0] : "";
    }

    public static String currentFile(Context c) {
        if (mode(c) != ROTATE) return currentStaticFile(c);
        // m554：轮换源改读 rotationFiles——文件夹开关开且池非空时用外部目录，否则回落已导入图。
        String[] files = rotationFiles(c);
        if (files.length == 0) return currentStaticFile(c);
        long anchor = prefs(c).getLong("wall_rotation_at", System.currentTimeMillis());
        long elapsed = Math.max(0, System.currentTimeMillis() - anchor);
        // m554：索引口径收口到纯规则层，离线断言与运行期共用同一套取模/shift 逻辑。
        int idx = WallpaperFolderPolicy.rotationIndex(elapsed, intervalSeconds(c), files.length, rotateShift(c));
        if (idx < 0) return currentStaticFile(c);
        return files[idx];
    }
    public static long nextDelayMillis(Context c) {
        long interval = intervalSeconds(c) * 1000L;
        // 间隔 0：不排下一次（返回 0 让调用方别续命）。视频模式由播完回调驱动切换。
        if (interval <= 0L) return 0L;
        long anchor = prefs(c).getLong("wall_rotation_at", System.currentTimeMillis());
        long elapsed = Math.max(0, System.currentTimeMillis() - anchor);
        // 直接等下一轮边界，靠近边界时也不引入短周期唤醒。
        return Math.max(15_000L, interval - elapsed % interval);
    }
    public static File resolve(Context c, String relative) throws IOException {
        if (relative == null || relative.length() == 0 || new File(relative).isAbsolute()) return null;
        File base = c.getFilesDir().getCanonicalFile();
        File image = new File(base, relative).getCanonicalFile();
        if (!image.getPath().startsWith(base.getPath() + File.separator)) return null;
        return image;
    }

    /**
     * m24：视频首帧垫图缓存文件（wallpapers/.vthumb/<视频文件名>.jpg）。
     *
     * 视频首帧渲染（prepared + 第一帧上屏）前 TextureView 是透明的，进负一屏/
     * 桌面时会先露出底下的纯色底再蹦出视频——用户看到的「先黑后壁纸」。垫图
     * 用 MediaMetadataRetriever 取首帧，生成一次各页共用；图片/视频同源展示。
     */
    public static File videoThumbFile(Context c, String videoFileName) {
        // m556：命名收口到纯规则层——老 video_<uuid>.mp4 原样兼容（老 .vthumb 不失效），
        // m554 文件夹轮换的视频原名（含中文/特殊字符）也能安全生成缩略名。
        String thumbName = WallpaperFolderPolicy.videoThumbName(videoFileName);
        if (thumbName == null) return null;
        File dir = new File(new File(c.getFilesDir(), "wallpapers"), ".vthumb");
        if (!dir.isDirectory() && !dir.mkdirs()) return null;
        return new File(dir, thumbName);
    }

    /**
     * m244：只在缩略图已存在时返回它，绝不建目录。
     *
     * 删除路径（removeVideoAt / clearAll）要清首帧垫图，但那些时候 .vthumb 可能
     * 整个还没建过——走 videoThumbFile 会顺手 mkdirs，等于删东西时反而造出一个
     * 空目录。生成路径仍然用 videoThumbFile（它需要把目录建出来）。
     */
    public static File existingVideoThumbFile(Context c, String videoFileName) {
        String thumbName = WallpaperFolderPolicy.videoThumbName(videoFileName);
        if (thumbName == null) return null;
        File dir = new File(new File(c.getFilesDir(), "wallpapers"), ".vthumb");
        return dir.isDirectory() ? new File(dir, thumbName) : null;
    }

    /**
     * m582：首启只落「默认 = 动画壁纸」，不再往 files 里复制任何图。
     *
     * <p>原来这里做「全新机器首启铺内置山峦夜空」：从 assets 拷 95KB 到
     * files/wallpapers 再写 wall_mode=PHOTO。用户要求删掉那张图、把动画当默认，
     * 于是只剩一件事——让「没选过」的机器落在 SCENE 上。已有 wall_mode 就不动。
     */
    public static void seedDefaultModeIfNeeded(Context c) {
        android.content.SharedPreferences p = prefs(c);
        if (!p.contains("wall_mode")) p.edit().putInt("wall_mode", SCENE).apply();
    }

    /** 多图是整批提交；任意一张无法解码或写盘，旧选择和旧文件都保留。 */
    public static void importImages(Context context, List<Uri> selected, final boolean rotate,
                                    final ImportCallback callback) {
        final Context app = context.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        if (selected == null || selected.isEmpty() || selected.size() > MAX_IMAGES
                || !IMPORTING.compareAndSet(false, true)) {
            main.post(() -> callback.onDone(false, importing() ? "正在导入，请稍候" : "请选择1至12张图片"));
            return;
        }
        final ArrayList<Uri> uris = new ArrayList<>(selected);
        final int maxEdge = Math.max(720, Math.min(1920, Math.max(
                app.getResources().getDisplayMetrics().widthPixels,
                app.getResources().getDisplayMetrics().heightPixels)));
        new Thread(() -> {
            ArrayList<String> created = new ArrayList<>();
            boolean success = false;
            String message = "图片导入失败，原壁纸已保留";
            try {
                File directory = new File(app.getFilesDir(), "wallpapers");
                if ((!directory.isDirectory() && !directory.mkdirs())
                        || !directory.getCanonicalFile().equals(new File(
                        app.getFilesDir().getCanonicalFile(), "wallpapers"))) throw new IOException();
                String id = UUID.randomUUID().toString();
                for (int i = 0; i < uris.size(); i++) {
                    String relative = "wallpapers/wall_" + id + "_" + i + ".jpg";
                    File output = resolve(app, relative);
                    if (output == null) throw new IOException();
                    created.add(relative);
                    Bitmap bitmap = decodeUri(app, uris.get(i), maxEdge);
                    if (bitmap == null) throw new IOException();
                    try (FileOutputStream stream = new FileOutputStream(output)) {
                        if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 90, stream)) throw new IOException();
                        stream.getFD().sync();
                    } finally { bitmap.recycle(); }
                }
                SharedPreferences p = prefs(app);
                int oldMode = mode(app);
                // m559：删除日夜双组——导入固定写 wall_files/wall_file 单一组。
                String filesKey = "wall_files";
                String fileKey = "wall_file";
                String oldFile = p.getString(fileKey, "");
                String oldFiles = p.getString(filesKey, "");
                long oldAnchor = p.getLong("wall_rotation_at", 0);
                StringBuilder list = new StringBuilder();
                for (String file : created) { if (list.length() > 0) list.append(','); list.append(file); }
                // 两组都走同一个 editor + commit，避免与 Prefs.setWallFile 的 apply 竞态。
                success = p.edit()
                        .putInt("wall_mode", rotate ? ROTATE : PHOTO)
                        .putString(filesKey, list.toString())
                        .putString(fileKey, created.get(0))
                        .putLong("wall_rotation_at", System.currentTimeMillis())
                        .commit();
                if (!success) {
                    p.edit().putInt("wall_mode", oldMode).putString(filesKey, oldFiles)
                            .putString(fileKey, oldFile).putLong("wall_rotation_at", oldAnchor).commit();
                } else {
                    // 只回收本模块上一批文件，不碰旧版wallpaper.jpg或其它内部文件。
                    for (String old : oldFiles.split(",")) deleteOwned(app, old);
                    message = rotate ? "已导入" + created.size() + "张轮播图片" : "静态壁纸已更新";
                }
            } catch (Exception | OutOfMemoryError ignored) {
                // 单张释放后才导入下一张，失败回滚只删除本批新文件。
            } finally {
                if (!success) for (String file : created) deleteOwned(app, file);
                IMPORTING.set(false);
                final boolean ok = success;
                final String text = message;
                main.post(() -> callback.onDone(ok, text));
            }
        }, "wallpaper-import").start();
    }

    /**
     * m55：对已入库图片壁纸做「裁切 + 调整分辨率」重存（用户：「图片壁纸增加
     * 裁切调整分辨率功能，避免大图卡死」）。cropScreen = 居中裁齐屏幕宽高比后再
     * 缩；否则只把长边缩到 targetEdge。写入新文件并原位替换列表引用——各页壁纸
     * 控制器按文件名判重，新名字会自动重载；旧文件在偏好提交成功后删除。
     */
    public static void resizeImage(Context context, final String relative, final int targetEdge,
                                   final boolean cropScreen, final ImportCallback callback) {
        final Context app = context.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        if (relative == null || relative.length() == 0
                || !IMPORTING.compareAndSet(false, true)) {
            main.post(() -> callback.onDone(false,
                    importing() ? "正在导入，请稍候" : "没有可调整的壁纸文件"));
            return;
        }
        new Thread(() -> {
            boolean success = false;
            String message = "分辨率调整失败，原文件保留";
            String created = null;
            try {
                File source = resolve(app, relative);
                if (source == null || !source.isFile()) throw new IOException();
                BitmapFactory.Options bounds = new BitmapFactory.Options();
                bounds.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(source.getPath(), bounds);
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw new IOException();
                // 采样只做粗降（长边压到目标两倍以内），精确尺寸交给 createScaledBitmap
                int sample = 1;
                while (Math.max(bounds.outWidth, bounds.outHeight) / (sample * 2f) > targetEdge
                        && sample < (1 << 20)) sample *= 2;
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inSampleSize = sample;
                Bitmap decoded = BitmapFactory.decodeFile(source.getPath(), options);
                if (decoded == null) throw new IOException();
                int w = decoded.getWidth(), h = decoded.getHeight();
                int tw, th;
                if (cropScreen) {
                    // 目标框 = 屏幕宽高比、长边取 targetEdge
                    android.util.DisplayMetrics dm = app.getResources().getDisplayMetrics();
                    float ratio = Math.max(dm.widthPixels, dm.heightPixels)
                            / (float) Math.min(dm.widthPixels, dm.heightPixels);
                    if (w >= h) { tw = targetEdge; th = Math.max(1, Math.round(targetEdge / ratio)); }
                    else { th = targetEdge; tw = Math.max(1, Math.round(targetEdge / ratio)); }
                    // 居中裁到目标框长宽比
                    float srcRatio = w / (float) h, dstRatio = tw / (float) th;
                    int cw, ch;
                    if (srcRatio > dstRatio) { ch = h; cw = Math.round(h * dstRatio); }
                    else { cw = w; ch = Math.round(cw / dstRatio); }
                    cw = Math.min(w, Math.max(1, cw));
                    ch = Math.min(h, Math.max(1, ch));
                    Bitmap cropped = Bitmap.createBitmap(decoded,
                            (w - cw) / 2, (h - ch) / 2, cw, ch);
                    if (cropped != decoded) decoded.recycle();
                    decoded = cropped;
                } else {
                    if (w >= h) { tw = targetEdge; th = Math.max(1, Math.round(targetEdge * h / (float) w)); }
                    else { th = targetEdge; tw = Math.max(1, Math.round(targetEdge * w / (float) h)); }
                }
                Bitmap out;
                if (decoded.getWidth() != tw || decoded.getHeight() != th) {
                    out = Bitmap.createScaledBitmap(decoded, tw, th, true);
                    if (out != decoded) decoded.recycle();
                } else {
                    out = decoded;
                }
                String id = UUID.randomUUID().toString();
                String next = "wallpapers/wall_" + id + "_r.jpg";
                File output = resolve(app, next);
                if (output == null) throw new IOException();
                created = next;
                try (FileOutputStream stream = new FileOutputStream(output)) {
                    if (!out.compress(Bitmap.CompressFormat.JPEG, 90, stream)) throw new IOException();
                    stream.getFD().sync();
                } finally {
                    out.recycle();
                }
                // 偏好：生效组的列表原位替换；当前文件指向旧文件时同步改指向（m548 不串组）
                SharedPreferences p = prefs(app);
                String filesKey = activeFilesKey(app);
                String fileKey = activeFileKey(app);
                StringBuilder list = new StringBuilder();
                boolean inList = false;
                for (String f : p.getString(filesKey, "").split(",")) {
                    if (f.length() == 0) continue;
                    if (list.length() > 0) list.append(',');
                    if (f.equals(relative)) { list.append(next); inList = true; }
                    else list.append(f);
                }
                String cur = p.getString(fileKey, "");
                boolean pointing = relative.equals(cur);
                success = p.edit()
                        .putString(filesKey, list.toString())
                        .putString(fileKey, pointing ? next : cur)
                        .commit();
                if (success) {
                    deleteOwned(app, relative);
                    message = (cropScreen ? "已裁齐屏幕比例并缩到 " : "已缩到 ") + tw + "×" + th;
                }
            } catch (Exception | OutOfMemoryError ignored) {
                // 失败回滚：只删本方法新建的文件，原文件与偏好都不动
            } finally {
                if (!success && created != null) deleteOwned(app, created);
                IMPORTING.set(false);
                final boolean ok = success;
                final String text = message;
                main.post(() -> callback.onDone(ok, text));
            }
        }, "wallpaper-resize").start();
    }

    /** 视频先完整复制并校验，成功后追加进视频列表并切到它；图片配置保持不变。 */
    public static void importVideo(Context context, final Uri uri, final ImportCallback callback) {
        final Context app = context.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        if (uri == null) {
            main.post(() -> callback.onDone(false, "请选择视频"));
            return;
        }
        if (!IMPORTING.compareAndSet(false, true)) {
            main.post(() -> callback.onDone(false, "正在导入，请稍候"));
            return;
        }
        new Thread(() -> {
            String relative = "wallpapers/video_" + UUID.randomUUID() + ".mp4";
            boolean success = false;
            String message = "视频导入失败，原壁纸已保留";
            try {
                File directory = new File(app.getFilesDir(), "wallpapers");
                if ((!directory.isDirectory() && !directory.mkdirs())
                        || !directory.getCanonicalFile().equals(new File(
                        app.getFilesDir().getCanonicalFile(), "wallpapers"))) throw new IOException();
                File output = resolve(app, relative);
                if (output == null) throw new IOException();
                long total = 0;
                try (InputStream input = app.getContentResolver().openInputStream(uri);
                     FileOutputStream stream = new FileOutputStream(output)) {
                    if (input == null) throw new IOException();
                    byte[] buffer = new byte[64 * 1024];
                    int count;
                    while ((count = input.read(buffer)) != -1) {
                        total += count;
                        if (total > 128L * 1024 * 1024) {
                            message = "视频不能超过128MB，原壁纸已保留";
                            throw new IOException();
                        }
                        stream.write(buffer, 0, count);
                    }
                    stream.getFD().sync();
                }
                if (total == 0) throw new IOException();
                /*
                 * 2026-11-24：元数据读取容错。
                 * 用户反馈"萨卡兹.mp4 导入失败"，实测该文件 moov 在尾部、含 ctts
                 * 与非零起始 PTS，MediaMetadataRetriever 在部分 ROM 上读不到元数据，
                 * 原实现 Long.parseLong(null) 抛 NFE 被外层静默吞掉，只显示"导入失败"。
                 * 现在：读不到记 0 并打日志，不判死；尺寸只在读到有效值时校验；
                 * 真正能否播放交给下面的 verifyPlayable（同步 prepare 试解）。
                 */
                long width = 0, height = 0, duration = 0;
                MediaMetadataRetriever retriever = new MediaMetadataRetriever();
                try {
                    retriever.setDataSource(output.getAbsolutePath());
                    width = parseMetadata(retriever, MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH);
                    height = parseMetadata(retriever, MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
                    duration = parseMetadata(retriever, MediaMetadataRetriever.METADATA_KEY_DURATION);
                } catch (Throwable meta) {
                    android.util.Log.w("leghome.WallpaperStore",
                            "video metadata unavailable: " + meta);
                } finally {
                    try { retriever.release(); } catch (Throwable ignore) { }
                }
                android.util.Log.i("leghome.WallpaperStore",
                        "importVideo size=" + total + " w=" + width + " h=" + height + " dur=" + duration);
                if (width > 0 && height > 0) {
                    // 显式长短边：横竖屏统一按"长边≤1920 且短边≤1080"。
                    // 原判据 width > 1920*1080/height 实为宽高比换算，竖屏 720x1280
                    // 会算出 1620 误杀，这里一并修正。
                    long longSide = Math.max(width, height), shortSide = Math.min(width, height);
                    if (longSide > 1920L || shortSide > 1080L) {
                        message = "请选择1080P及以下视频（当前 " + width + "×" + height + "），原壁纸已保留";
                        throw new IOException();
                    }
                }
                // 复制+元数据都过了，还要确认解码器真能播：否则是"导入成功但壁纸是图片"。
                verifyPlayable(output);
                SharedPreferences p = prefs(app);
                List<String> oldList = videoList(app);
                if (oldList.size() >= MAX_VIDEOS) {
                    message = "视频列表最多 " + MAX_VIDEOS + " 个，请先移除再添加";
                    throw new IOException();
                }
                int oldMode = mode(app);
                List<String> rollback = new ArrayList<>(oldList);
                int oldIndex = videoIndex(app);
                success = p.edit().putInt("wall_mode", VIDEO)
                        .putString("wall_video_file", relative)
                        .putString("wall_video_files", jsonOf(append(oldList, relative)))
                        .putInt("wall_video_index", oldList.size()).commit();
                if (!success) {
                    p.edit().putInt("wall_mode", oldMode)
                            .putString("wall_video_files", jsonOf(rollback))
                            .putInt("wall_video_index", oldIndex).commit();
                } else {
                    /*
                     * m282 用户「视频壁纸首次加成会出现一段时间的黑背景…比如先用首帧图，
                     * 在导入视频时就保留首帧图，也能当缩略图」。
                     *
                     * 问题：原实现只在「真正切到视频壁纸」时由
                     * WallpaperController.ensureVideoThumb() 异步截首帧，
                     * 那段时间窗口背景是纯黑 —— 车机解码慢，肉眼可见一段黑。
                     *
                     * 现在：**导入成功的那一刻就同步截好首帧**并落盘到
                     * .vthumb/<文件名>.jpg。之后首次切视频壁纸时，ensureVideoThumb
                     * 走"文件缓存命中"分支同步解码（m246 实测 6.3ms），不再有黑窗。
                     *
                     * 为什么放在导入而不是延后：导入本身已经是异步线程 + 用户在看
                     * "正在导入"提示，多截一帧不增加感知延迟；而切壁纸是即时操作，
                     * 那里多花 100ms 就是肉眼可见的黑。
                     *
                     * 失败不阻断导入：截帧失败只是回到旧行为（切壁纸时再异步截），
                     * 不能因为拿不到首帧就把用户刚导入的视频判失败。
                     */
                    try {
                        writeVideoThumbIfAbsent(app, relative);
                    } catch (Throwable thumbFail) {
                        android.util.Log.w("leghome.WallpaperStore",
                                "importVideo thumb failed (non-fatal): " + thumbFail);
                    }
                    message = "视频已加入列表并启用";
                }
            } catch (Exception | OutOfMemoryError ignored) {
                // 2026-11-24：不再静默吞。至少打一行异常类，车机上 logcat 就能定位真因。
                android.util.Log.w("leghome.WallpaperStore",
                        "importVideo failed: uri=" + uri + " " + ignored);
                if (ignored instanceof IOException
                        && String.valueOf(ignored.getMessage()).startsWith("probe failed")) {
                    message = "该视频在车机上无法解码，请换一个文件（原壁纸已保留）";
                }
            } finally {
                if (!success) deleteOwnedVideo(app, relative);
                IMPORTING.set(false);
                final boolean ok = success;
                final String text = message;
                main.post(() -> callback.onDone(ok, text));
            }
        }, "wallpaper-video-import").start();
    }

    /** 读不到/非数字的元数据一律记 0，不让 NFE 把整个导入判死。 */
    private static long parseMetadata(MediaMetadataRetriever r, int key) {
        try {
            String v = r.extractMetadata(key);
            if (v == null || v.length() == 0) return 0L;
            return Long.parseLong(v.trim());
        } catch (Throwable t) {
            return 0L;
        }
    }

    /**
     * m282：给列表里所有视频补齐首帧缓存（已存在的跳过）。
     *
     * 为什么需要：m282 之前导入的视频都没有 .vthumb —— 老用户升级后，
     * 切到那些视频仍是"先黑一段"。这个入口在设置页打开视频壁纸分区时调一次，
     * 用低优先级后台线程慢慢补，不抢当前播放的 CPU/IO。
     *
     * 调用方负责放后台线程；本方法自身是同步阻塞的。
     */
    public static void ensureAllVideoThumbs(Context c) {
        if (c == null) return;
        for (String relative : videoList(c)) {
            try {
                writeVideoThumbIfAbsent(c, relative);
            } catch (Throwable t) {
                android.util.Log.w("leghome.WallpaperStore",
                        "ensureVideoThumb failed: " + relative + " " + t);
            }
        }
    }

    /**
     * m282：取视频首帧写进 .vthumb 缓存（已存在则跳过）。
     *
     * **唯一出口**：导入时（{@link #importVideo}）与切壁纸时
     * （{@code WallpaperController.warmOneVideoThumbUnsafe}）都走这里。
     *
     * 为什么必须唯一：截帧尺寸、压缩质量、缓存命中判据一旦分两处写，
     * 必然出现"导入时写的和播放时读的不一致"——比如一处 JPEG 85、另一处 70，
     * 或者一处判 length>0 另一处判 isFile。这类不一致只在某些视频上暴露，极难查。
     *
     * @param relative 相对 files/ 的路径，如 wallpapers/video_xxx.mp4
     * @return 是否真的产出了首帧（已存在也算成功）
     */
    public static boolean writeVideoThumbIfAbsent(Context app, String relative) throws IOException {
        // m556：外部视频（@ext: 绝对路径）也要能取首帧——改走 resolveForDisplay，
        // 内部已导入视频仍走原 resolve，两条路都在这里收口。
        final File file = resolveForDisplay(app, relative);
        if (file == null || !file.isFile()) return false;
        final String name = file.getName();
        final File thumb = videoThumbFile(app, name);
        if (thumb == null) return false;
        // 已经有有效首帧就直接跳过 —— 不重复取帧、不重复写盘
        if (thumb.isFile() && thumb.length() > 0) return true;
        MediaMetadataRetriever mm = new MediaMetadataRetriever();
        java.io.FileInputStream fis = null;
        try {
            // Android 6.0.1 的 mediaserver 进程对 setDataSource(String path) 在含中文/FUSE 挂载
            // 路径上会报 status=0x80000000；改传 FileDescriptor 由本进程打开后跨 Binder 传递。
            fis = new java.io.FileInputStream(file);
            mm.setDataSource(fis.getFD());
            /*
             * m556：长视频黑屏根因之三——全分辨率取首帧。1080p 长视频 getFrameAtTime
             * 要解一整帧 1920×1080，车机软解慢且部分 ROM 读不到非零 PTS 的元数据。
             * getScaledFrameAtTime(...,480,480) 让解码器直接输出限定在 480 边界内的
             * 缩略帧（1080p 横屏约 480×270），seek + 解码大幅加速；垫图只顶首帧落地前
             * 一两帧，随后被 MediaPlayer 原分辨率画面盖住，画质无损。
             * 为什么不用 setScale：那是隐藏 API，compileSdk 33 的 android.jar 里没有、
             * 编译期直接报错；getScaledFrameAtTime 是公开 API，但**要求 API 27+**（lint: NewApi），所以下面必须包 try-catch。
             * 部分 ROM 对缩略取帧支持不佳返回 null，回落到原取帧，保证兜底不缺。
             */
            Bitmap frame = null;
            try {
                frame = mm.getScaledFrameAtTime(
                        0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 480, 480);
            } catch (Throwable scaledFail) {
                frame = null;
            }
            if (frame == null) {
                frame = mm.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            }
            if (frame == null) return false;
            FileOutputStream out = new FileOutputStream(thumb);
            try {
                // 质量 85：与既有实现一致（这数值是从旧代码原样搬过来的，
                // 不是新挑的；改成别的会让老缓存的观感突然变化）。
                frame.compress(Bitmap.CompressFormat.JPEG, 85, out);
                out.flush();
                out.getFD().sync();
            } finally {
                out.close();
                frame.recycle();
            }
            return true;
        } catch (IOException | RuntimeException e) {
            // 截帧失败不该阻断任何上层流程（导入/切壁纸都另有兜底）
            android.util.Log.w("leghome.WallpaperStore", "writeVideoThumb failed: " + e);
            return false;
        } finally {
            try { if (fis != null) fis.close(); } catch (Throwable ignore) { }
            try { mm.release(); } catch (Throwable ignore) { }
        }
    }

    /**
     * 同步试解一遍：MediaPlayer.prepare() 走的是真正播放用的解码器，
     * 元数据能读但码流解不了的文件（HEVC/异常编辑列表等）在这里被拦下，
     * 避免"导入成功、回到桌面却是图片回退"。
     * 注意 prepare() 在导入后台线程执行，不阻塞 UI。
     */
    private static void verifyPlayable(File file) throws IOException {
        MediaPlayer probe = new MediaPlayer();
        try {
            probe.setDataSource(file.getAbsolutePath());
            probe.prepare();
            int vw = probe.getVideoWidth(), vh = probe.getVideoHeight(), dur = probe.getDuration();
            android.util.Log.i("leghome.WallpaperStore",
                    "verifyPlayable ok w=" + vw + " h=" + vh + " dur=" + dur);
            if (vw <= 0 || vh <= 0) throw new IOException("probe failed: no video track");
        } catch (Exception | OutOfMemoryError e) {
            throw new IOException("probe failed: " + e, e);
        } finally {
            try { probe.release(); } catch (Throwable ignore) { }
        }
    }

    private static void deleteOwnedVideo(Context app, String relative) {
        if (relative == null || !relative.matches("wallpapers/video_[a-zA-Z0-9_-]+\\.mp4")) return;
        try {
            File file = resolve(app, relative);
            File directory = new File(app.getFilesDir().getCanonicalFile(), "wallpapers");
            if (file != null && directory.equals(file.getParentFile())) file.delete();
            /*
             * m244：缩略图跟着视频一起删。
             *
             * 首帧垫图存在 wallpapers/.vthumb/<视频名>.jpg，命名只跟视频文件名绑定。
             * 以前删视频不管它，`.vthumb` 就随着「导入—删除」反复堆垃圾（每个几十 KB，
             * 车机存储本来就紧）。更隐蔽的是导入时文件名带随机 uuid 才不撞；一旦以后
             * 改用固定名，残留的旧首帧会被当成新视频的垫图直接画上去。
             * 这里按同一条 getFilesDir/wallpapers/.vthumb 路径算，不额外开目录。
             */
            File thumb = file != null ? existingVideoThumbFile(app, file.getName()) : null;
            if (thumb != null && thumb.isFile()) thumb.delete();
        } catch (IOException | RuntimeException ignored) {}
    }

    private static void deleteOwned(Context app, String relative) {
        if (!relative.matches("wallpapers/wall_[a-zA-Z0-9_-]+_[0-9]+\\.jpg")) return;
        try {
            File file = resolve(app, relative);
            File directory = new File(app.getFilesDir().getCanonicalFile(), "wallpapers");
            if (file != null && directory.equals(file.getParentFile())) file.delete();
        } catch (IOException | RuntimeException ignored) {}
    }

    private static Bitmap decodeUri(Context app, Uri uri, int edge) throws IOException {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream stream = app.getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(stream, null, bounds);
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
        BitmapFactory.Options options = new BitmapFactory.Options();
        // m538：采样只做粗降，精确尺寸交给下面的 createScaledBitmap。旧写法「除到不大于 edge」
        // 会把 1600 宽的图直接除成 800（inSampleSize 只能 2 的幂），存盘后再被放大铺满
        // 1280 屏，肉眼就是糊。规则与 m55 resizeImage 的粗降口径保持一致。
        int sample = WallpaperDecodePolicy.sampleFor(bounds.outWidth, bounds.outHeight, edge);
        options.inSampleSize = sample;
        options.inPreferredConfig = Bitmap.Config.RGB_565;
        Bitmap bitmap;
        try (InputStream stream = app.getContentResolver().openInputStream(uri)) {
            bitmap = BitmapFactory.decodeStream(stream, null, options);
        }
        if (bitmap == null) return null;
        float scale = Math.min(1f, Math.min(edge / (float) Math.max(bitmap.getWidth(), bitmap.getHeight()),
                (float) Math.sqrt(1_500_000d / ((long) bitmap.getWidth() * bitmap.getHeight()))));
        if (scale < 1f) {
            Bitmap small = Bitmap.createScaledBitmap(bitmap, Math.max(1, Math.round(bitmap.getWidth() * scale)),
                    Math.max(1, Math.round(bitmap.getHeight() * scale)), true);
            if (small != bitmap) bitmap.recycle();
            bitmap = small;
        }
        if (bitmap.getConfig() != Bitmap.Config.RGB_565) {
            Bitmap rgb = bitmap.copy(Bitmap.Config.RGB_565, false);
            bitmap.recycle();
            bitmap = rgb;
        }
        return bitmap;
    }
}
