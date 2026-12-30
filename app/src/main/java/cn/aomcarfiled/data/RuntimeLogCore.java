package cn.aomcarfiled.data;


/**
 * UI108 运行记录的纯计算核心（零 Android 依赖，tools/checks 可直跑）。
 *
 * 设计口径：
 * - 帧耗时统计走「批次摘要」而不是逐帧落盘：每 SAMPLE_BATCH 帧汇总一行
 *   （n/avg/max/slow8/slow16），文件体积可预算，车机 2G 红线不受影响。
 * - 日志文件 cap 后不整文件重写，只从中间找下一个换行作为新起点——
 *   车机 flash 寿命有限，追加为主、裁剪为辅。
 */
public final class RuntimeLogCore {

    /** 慢帧阈值：>8ms 记 slow8（60fps 预算 16.7ms 的一半），>16ms 记 slow16（掉帧）。 */
    public static final float SLOW_MS = 8f;
    public static final float JANK_MS = 16f;
    /** 每多少帧出一条摘要。60 帧 ≈ 3~4 次翻页动画，上车后几分钟即有首条数据。 */
    public static final int SAMPLE_BATCH = 60;
    /** 日志文件上限（字节）。超限后保留最新约一半。 */
    public static final int LOG_CAP_BYTES = 192 * 1024;

    private RuntimeLogCore() {
    }

    /** 帧耗时滚动统计。单线程使用（onDraw 只在主线程），不加锁。 */
    public static final class FrameStats {
        public int n;
        public double sum, max;
        public int slow8, slow16;

        public void reset() {
            n = 0;
            sum = 0;
            max = 0;
            slow8 = 0;
            slow16 = 0;
        }

        public void add(double ms) {
            if (ms < 0 || ms > 10_000 || Double.isNaN(ms)) return; // 脏样本直接丢
            n++;
            sum += ms;
            if (ms > max) max = ms;
            if (ms > SLOW_MS) slow8++;
            if (ms > JANK_MS) slow16++;
        }

        public boolean full() {
            return n >= SAMPLE_BATCH;
        }

        /** 一条摘要行；出完自动归零。 */
        public String summaryAndReset() {
            double avg = n > 0 ? sum / n : 0;
            String s = "frame n=" + n
                    + " avg=" + String.format(java.util.Locale.US, "%.1fms", avg)
                    + " max=" + String.format(java.util.Locale.US, "%.1fms", max)
                    + " slow8=" + slow8 + " slow16=" + slow16;
            reset();
            return s;
        }
    }

    /**
     * 追加后裁剪：返回新文件的起始字节偏移。
     * 文件没超 cap 返回 0（不动）；超了从「总长一半后的第一个换行」起保留——
     * 不在半行中间开刀，导出的报告不会出现残行。
     */
    public static long nextStartOffset(long fileSize, long capBytes) {
        if (fileSize <= capBytes) return 0;
        long half = fileSize / 2;
        return half; // Android 侧从这里往后找第一个 '\n'（纯类无法预知内容布局）
    }

    /** 从 buf 的 from 起找第一个换行，返回其下一字节下标；找不到返回 -1（整段丢）。 */
    public static int afterFirstNewline(byte[] buf, int from) {
        for (int i = Math.max(0, from); i < buf.length; i++) {
            if (buf[i] == '\n') return i + 1;
        }
        return -1;
    }

}
