import cn.aomcarfiled.data.RuntimeLogCore;

/**
 * UI108 运行记录核心的防回归：帧统计口径与日志裁剪偏移。
 * 纯 JDK 直跑（被测类零 Android 依赖）。
 */
public final class RuntimeLogCoreCheck {
    private static int passed, failed;

    private static void check(boolean ok, String name) {
        if (ok) passed++;
        else { failed++; System.out.println("FAIL " + name); }
    }

    public static void main(String[] args) {
        check(RuntimeLogCore.SLOW_MS == 8f && RuntimeLogCore.JANK_MS == 16f,
                "UI108 慢帧阈值 8ms/16ms");
        check(RuntimeLogCore.SAMPLE_BATCH == 60, "UI108 批次 60 帧");
        check(RuntimeLogCore.LOG_CAP_BYTES == 192 * 1024, "UI108 日志 cap 192KB");

        RuntimeLogCore.FrameStats fs = new RuntimeLogCore.FrameStats();
        for (int i = 0; i < 59; i++) fs.add(3.0);
        check(!fs.full() && fs.n == 59, "批次未满不落摘要");
        fs.add(3.0);
        check(fs.full(), "第 60 帧批次满");
        String s = fs.summaryAndReset();
        check(s.startsWith("frame n=60"), "摘要行含样本数: " + s);
        check(s.contains("avg=3.0ms"), "摘要行含均值: " + s);
        check(s.contains("max=3.0ms") && s.contains("slow8=0") && s.contains("slow16=0"),
                "摘要行含 max 与慢帧计数: " + s);
        check(fs.n == 0 && fs.sum == 0 && fs.max == 0, "出摘要后归零");

        RuntimeLogCore.FrameStats fs2 = new RuntimeLogCore.FrameStats();
        fs2.add(10);
        fs2.add(20);
        fs2.add(5);
        String s2 = fs2.summaryAndReset();
        check(s2.contains("avg=11.7ms") && s2.contains("max=20.0ms")
                && s2.contains("slow8=2") && s2.contains("slow16=1"),
                "慢帧分档与最大值口径: " + s2);

        RuntimeLogCore.FrameStats fs3 = new RuntimeLogCore.FrameStats();
        fs3.add(-1);
        fs3.add(Double.NaN);
        fs3.add(99_999);
        fs3.add(2.0);
        String s3 = fs3.summaryAndReset();
        check(s3.contains("n=1") && s3.contains("avg=2.0ms"),
                "脏样本（负/NaN/超上限）丢弃: " + s3);

        check(RuntimeLogCore.nextStartOffset(1000, 192 * 1024) == 0,
                "未超 cap 不裁剪");
        check(RuntimeLogCore.nextStartOffset(400 * 1024, 192 * 1024) == 200 * 1024,
                "超 cap 从一半处起");

        byte[] buf = "line1\nline2\nline3".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        check(RuntimeLogCore.afterFirstNewline(buf, 0) == 6, "找第一个换行后的起点");
        check(RuntimeLogCore.afterFirstNewline(buf, 6) == 12, "从中部继续找换行");
        check(RuntimeLogCore.afterFirstNewline(buf, 12) == -1, "无换行返回 -1");

        System.out.println("SUMMARY runtime_log_core " + passed + " " + failed);
        // 失败必须非 0 退出：run.sh 依赖退出码判定，否则失败会被印成全部通过
        if (failed > 0) System.exit(1);
    }
}
