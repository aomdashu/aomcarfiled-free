package cn.aomcarfiled.data;

import android.content.Context;
import android.os.Build;
import android.os.Debug;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * UI108 运行记录器：给「上车后优化」留证据。
 *
 * 记什么：
 * - start/ac/crash 事件（版本、设备、页面时间线、崩溃堆栈）；
 * - 帧耗时批次摘要（ClockWidget 翻页卡路径采样，>8ms/>16ms 分档计数）——
 *   对准挂账的「Android 6 真车帧时间」：模拟器全绿不代表真车不卡，装上跑
 *   一天导出报告就能看到真实的 avg/max/掉帧次数；
 * - 内存心跳（每 30 分钟一条 PSS/可用内存/开机时长）。
 *
 * 怎么记不伤性能：
 * - 单线程 executor 做全部文件 IO，主线程只拼一行字符串；
 * - 帧采样只做两次 nanoTime + 几次比较，批次满才落一行；
 * - 文件 192KB cap，超限砍半（RuntimeLogCore.nextStartOffset），追加为主。
 *
 * 导出：SettingsActivity「维护与重置 → 导出运行记录」生成报告文件到
 * getExternalFilesDir（免权限），车机上 adb pull 即可取走。
 */
public final class RuntimeLog {

    private static final Object LOCK = new Object();
    private static File dir;
    private static ExecutorService io;
    private static Handler main;
    private static boolean inited;
    private static Thread.UncaughtExceptionHandler systemHandler;
    private static final RuntimeLogCore.FrameStats frames = new RuntimeLogCore.FrameStats();

    private RuntimeLog() {
    }

    /** AppDisplay.onCreate 调一次；重复调用是空操作。 */
    public static void init(Context appContext) {
        synchronized (LOCK) {
            if (inited) return;
            inited = true;
            dir = new File(appContext.getFilesDir(), "runtime");
            if (!dir.exists()) dir.mkdirs();
            io = Executors.newSingleThreadExecutor();
            main = new Handler(Looper.getMainLooper());
            appRef = appContext.getApplicationContext();
        }
        event("start", "v" + versionName() + " sdk=" + Build.VERSION.SDK_INT
                + " " + Build.MANUFACTURER + " " + Build.MODEL);
        installCrashHook();
        main.postDelayed(heartbeat, HEARTBEAT_MS);
    }

    private static final long HEARTBEAT_MS = 30L * 60 * 1000;

    private final static Runnable heartbeat = new Runnable() {
        @Override public void run() {
            try {
                Context c = appRef;
                if (c != null) {
                    Debug.MemoryInfo mi = new Debug.MemoryInfo();
                    Debug.getMemoryInfo(mi);
                    android.app.ActivityManager am = (android.app.ActivityManager)
                            c.getSystemService(Context.ACTIVITY_SERVICE);
                    android.app.ActivityManager.MemoryInfo sys =
                            new android.app.ActivityManager.MemoryInfo();
                    am.getMemoryInfo(sys);
                    event("hb", "pss=" + mi.getTotalPss() + "KB"
                            + " avail=" + (sys.availMem >> 10) + "KB"
                            + " low=" + sys.lowMemory
                            + " up=" + (SystemClock.uptimeMillis() / 60000) + "min");
                }
            } catch (Throwable ignore) {
            }
            main.postDelayed(this, HEARTBEAT_MS);
        }
    };

    private static Context appRef;

    /** 崩溃钩子：先落盘再交还系统（保持系统弹窗/重启行为不变）。 */
    private static void installCrashHook() {
        Thread.UncaughtExceptionHandler cur = Thread.getDefaultUncaughtExceptionHandler();
        if (cur instanceof Hook) return; // 重装/重复 init 不叠层
        systemHandler = cur;
        Thread.setDefaultUncaughtExceptionHandler(new Hook());
    }

    private static final class Hook implements Thread.UncaughtExceptionHandler {
        @Override public void uncaughtException(Thread t, Throwable e) {
            try {
                writeSync("crash", android.util.Log.getStackTraceString(e));
            } catch (Throwable ignore) {
            }
            if (systemHandler != null) systemHandler.uncaughtException(t, e);
        }
    }

    /** 页面/业务事件。detail 可空。 */
    public static void event(String tag, String detail) {
        if (!inited) return;
        final String line = stamp() + " " + tag
                + (detail == null || detail.isEmpty() ? "" : " " + detail) + "\n";
        io.execute(new Runnable() {
            @Override public void run() {
                appendAndTrim(line.getBytes(StandardCharsets.UTF_8));
            }
        });
    }

    /** 崩溃线程里同步写，保证交还系统前落盘。 */
    private static void writeSync(String tag, String detail) {
        if (!inited) return;
        String line = stamp() + " " + tag + " " + detail + "\n";
        appendAndTrim(line.getBytes(StandardCharsets.UTF_8));
    }

    private static String stamp() {
        return new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
                .format(new Date(System.currentTimeMillis()));
    }

    private static String versionName() {
        try {
            return appRef != null
                    ? appRef.getPackageManager().getPackageInfo(appRef.getPackageName(), 0).versionName
                    : "?";
        } catch (Throwable t) {
            return "?";
        }
    }

    private static File logFile() {
        return new File(dir, "runtime.log");
    }

    /** 追加一行并在超 cap 时砍掉旧半段（IO 线程）。 */
    private static void appendAndTrim(byte[] line) {
        try {
            File f = logFile();
            long start = RuntimeLogCore.nextStartOffset(f.length(),
                    RuntimeLogCore.LOG_CAP_BYTES);
            if (start > 0) {
                byte[] tail = readTail(f, start);
                FileOutputStream out = new FileOutputStream(f, false);
                out.write(tail);
                out.close();
            }
            FileOutputStream out = new FileOutputStream(f, true);
            out.write(line);
            out.close();
        } catch (Throwable ignore) {
            // 记录器绝不能反过来弄崩桌面
        }
    }

    private static byte[] readTail(File f, long fromByte) throws Exception {
        RandomAccessFile raf = new RandomAccessFile(f, "r");
        try {
            long skip = fromByte;
            if (skip > 0) { // 从 half 起找下一个换行，丢掉残行
                raf.seek(skip - 1);
                int b;
                while ((b = raf.read()) != -1) {
                    if (b == '\n') break;
                }
                skip = raf.getFilePointer();
            }
            byte[] buf = new byte[(int) (raf.length() - skip)];
            raf.readFully(buf);
            return buf;
        } finally {
            raf.close();
        }
    }

    /**
     * 生成人类可读的报告文件（含设备信息、当前内存、运行日志全文），
     * 写到 getExternalFilesDir（免存储权限）；外部存储不可用时退内部目录。
     * 返回报告文件，失败返回 null。
     */
    public static File exportReport(Context context) {
        // 导出必须排在此前所有 event() 异步写之后，否则刚发生的事件还没落盘，
        // 报告里就漏掉最新记录；读写也必须在同一 IO 线程串行，避免与 append/砍半并发。
        // 用 Future.get 同步等待，保留「同步返回 File」的原签名，调用方（设置页）无需改。
        final Context c = context == null ? null : context.getApplicationContext();
        Callable<File> task = new Callable<File>() {
            @Override public File call() throws Exception {
                StringBuilder sb = new StringBuilder(4096);
                sb.append("== legacy 桌面 运行记录报告 ==\n");
                sb.append("time=").append(stamp()).append("\n");
                sb.append("version=").append(versionName()).append("\n");
                sb.append("device=").append(Build.MANUFACTURER).append(' ')
                        .append(Build.MODEL).append(" sdk=").append(Build.VERSION.SDK_INT)
                        .append(" board=").append(Build.BOARD).append("\n");
                sb.append("uptime=").append(SystemClock.uptimeMillis() / 60000).append("min\n");
                try {
                    Debug.MemoryInfo mi = new Debug.MemoryInfo();
                    Debug.getMemoryInfo(mi);
                    sb.append("pss_now=").append(mi.getTotalPss()).append("KB\n");
                    android.app.ActivityManager am = (android.app.ActivityManager)
                            c.getSystemService(Context.ACTIVITY_SERVICE);
                    android.app.ActivityManager.MemoryInfo sys =
                            new android.app.ActivityManager.MemoryInfo();
                    am.getMemoryInfo(sys);
                    sb.append("total_mem=").append(sys.totalMem >> 20).append("MB")
                            .append(" avail=").append(sys.availMem >> 20).append("MB\n");
                } catch (Throwable ignore) {
                }
                sb.append("\n---- runtime.log ----\n");
                FileInputStream in = new FileInputStream(logFile());
                byte[] buf = new byte[8192];
                int r;
                while ((r = in.read(buf)) > 0) {
                    sb.append(new String(buf, 0, r, StandardCharsets.UTF_8));
                }
                in.close();

                File base = c.getExternalFilesDir(null);
                File outDir = base != null ? base : c.getFilesDir();
                File out = new File(outDir, "leghome_runtime_report.txt");
                FileOutputStream out2 = new FileOutputStream(out, false);
                out2.write(sb.toString().getBytes(StandardCharsets.UTF_8));
                out2.close();
                // event 会再往同一队列排一条，记在本次导出之后（进入下一份报告），不会自锁。
                event("export", out.getAbsolutePath());
                return out;
            }
        };
        try {
            // 未 init 的极端情况下 io 为空，退化为直接同步执行，保持旧行为不崩。
            if (io == null) return task.call();
            Future<File> f = io.submit(task);
            // 超时防御：万一 IO 线程被别的任务卡住，最多等 10 秒就返回，不永久冻结 UI。
            return f.get(10, TimeUnit.SECONDS);
        } catch (Throwable t) {
            return null;
        }
    }
}
