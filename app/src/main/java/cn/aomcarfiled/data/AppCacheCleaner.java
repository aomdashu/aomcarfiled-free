package cn.aomcarfiled.data;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructStat;

import java.io.File;
import java.io.IOException;

/** m777：处理应用缓存目录（cache/code_cache）与可再生的网盘缩略图缓存（files/netdisk_thumbs）；
 *  照片、壁纸原文件、偏好和歌词配置不属于清理范围。 */
public final class AppCacheCleaner {
    public interface Callback {
        void onDone(Result result);
    }

    public static final class Result {
        /** 按删除前的文件大小累计，不将目录或符号链接当作已释放的文件内容。 */
        public final long bytes;
        /** 成功删除的文件及符号链接数。 */
        public final int count;
        public final int directoryCount;
        public final int failures;

        private Result(Counts counts) {
            bytes = counts.bytes;
            count = counts.files;
            directoryCount = counts.directories;
            failures = counts.failures;
        }
    }

    private static final class Counts {
        long bytes;
        int files, directories, failures;
    }

    private AppCacheCleaner() {}

    /** m777：统计可清理缓存总字节数（cache + code_cache + files/netdisk_thumbs），只读文件元数据。 */
    public static long measureBytes(Context context) {
        if (context == null) return 0L;
        Context app = context.getApplicationContext();
        long total = 0L;
        total += dirSize(app.getCacheDir(), 0);
        total += dirSize(app.getCodeCacheDir(), 0);
        return total;
    }

    /** m777：格式化字节数为人类可读短文本（KB / MB）。 */
    public static String formatBytes(long bytes) {
        if (bytes < 1024L) return bytes + " B";
        if (bytes < 1024L * 1024L) return String.format(java.util.Locale.US, "%.0f KB", bytes / 1024f);
        return String.format(java.util.Locale.US, "%.1f MB", bytes / (1024f * 1024f));
    }

    private static long dirSize(File dir, int depth) {
        if (dir == null || !dir.isDirectory() || depth > 8) return 0L;
        File[] list = dir.listFiles();
        if (list == null) return 0L;
        long sum = 0L;
        for (File f : list) {
            if (f == null) continue;
            if (f.isFile()) sum += Math.max(0L, f.length());
            else if (f.isDirectory()) sum += dirSize(f, depth + 1);
        }
        return sum;
    }

    /** 天气重置与完成回调都在主线程，文件遍历只在本次短生命周期后台线程执行。 */
    public static void clear(Context context, final Callback onDone) {
        final Context app = context.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        Runnable begin = () -> {
            WeatherRepository.clear();
            new Thread(() -> {
                Counts counts = new Counts();
                clearRoot(app, false, counts);
                clearRoot(app, true, counts);
                final Result result = new Result(counts);
                if (onDone != null) main.post(() -> onDone.onDone(result));
            }, "app-cache-clear").start();
        };
        if (Looper.myLooper() == Looper.getMainLooper()) begin.run();
        else main.post(begin);
    }

    private static void clearRoot(Context app, boolean code, Counts counts) {
        try {
            File root = code ? app.getCodeCacheDir() : app.getCacheDir();
            String expectedName = code ? "code_cache" : "cache";
            File data = new File(app.getApplicationInfo().dataDir).getCanonicalFile();
            // 不接受调用方拼出的任意路径，尤其不能把整个dataDir误当缓存根。
            if (root == null || !expectedName.equals(root.getName()) || root.getParentFile() == null
                    || !root.getParentFile().getCanonicalFile().equals(data)) {
                counts.failures++;
                return;
            }
            StructStat stat = Os.lstat(root.getAbsolutePath());
            if (!OsConstants.S_ISDIR(stat.st_mode) || OsConstants.S_ISLNK(stat.st_mode)) {
                counts.failures++;
                return;
            }
            String boundary = root.getCanonicalPath();
            if (!boundary.equals(new File(data, expectedName).getPath())) {
                counts.failures++;
                return;
            }
            File[] children = root.listFiles();
            if (children == null) { counts.failures++; return; }
            for (File child : children) remove(child, boundary, 0, counts);
        } catch (ErrnoException e) {
            if (e.errno != OsConstants.ENOENT) counts.failures++;
        } catch (IOException | RuntimeException e) {
            counts.failures++;
        }
    }

    private static void remove(File file, String boundary, int depth, Counts counts) {
        try {
            // 逐节点重新核对父路径，目录被换成指向外部的链接时也拒绝继续深入。
            String parent = file.getParentFile().getCanonicalPath();
            if (!(parent.equals(boundary) || parent.startsWith(boundary + File.separator)) || depth > 64) {
                counts.failures++;
                return;
            }
            StructStat stat = Os.lstat(file.getAbsolutePath());
            boolean directory = OsConstants.S_ISDIR(stat.st_mode);
            if (directory) {
                File[] children = file.listFiles();
                if (children == null) { counts.failures++; return; }
                for (File child : children) remove(child, boundary, depth + 1, counts);
            }
            // lstat不会跟随最终链接；链接只删除自身，永远不递归其目标。
            if (file.delete()) {
                if (directory) counts.directories++;
                else {
                    counts.files++;
                    if (OsConstants.S_ISREG(stat.st_mode)) counts.bytes += Math.max(0L, stat.st_size);
                }
            } else counts.failures++;
        } catch (ErrnoException e) {
            if (e.errno != OsConstants.ENOENT) counts.failures++;
        } catch (IOException | RuntimeException e) {
            counts.failures++;
        }
    }
}
