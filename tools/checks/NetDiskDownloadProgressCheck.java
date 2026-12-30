import cn.aomcarfiled.data.NetDiskDownloadProgress;

/**
 * m541：网盘下载进度规则离线断言（纯 Java，不依赖 Android）。
 *
 * 锚定需求：「网盘下载需要显示下载进度条」——百分比/比例/文案在已知总量与
 * 未知总量（chunked/gzip）两种情况下都必须给出正确且不溢出的结果。
 */
public class NetDiskDownloadProgressCheck {
    private static int passed, failed;

    private static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (ok) passed++; else failed++;
    }

    public static void main(String[] args) {
        check("未知总量（total<=0）不显示百分比",
                !NetDiskDownloadProgress.hasTotal(0) && !NetDiskDownloadProgress.hasTotal(-1)
                        && NetDiskDownloadProgress.percent(100, 0) == -1
                        && NetDiskDownloadProgress.percent(100, -1) == -1);
        check("未知总量比例固定 0（进度条不假满）",
                NetDiskDownloadProgress.fraction(100, 0) == 0f
                        && NetDiskDownloadProgress.fraction(100, -1) == 0f);
        check("0 字节时百分比 0",
                NetDiskDownloadProgress.percent(0, 100) == 0
                        && NetDiskDownloadProgress.fraction(0, 100) == 0f);
        check("一半进度 50%",
                NetDiskDownloadProgress.percent(50, 100) == 50
                        && NetDiskDownloadProgress.fraction(50, 100) == 0.5f);
        check("写满 100% 且不溢出（done>total 截到 100）",
                NetDiskDownloadProgress.percent(100, 100) == 100
                        && NetDiskDownloadProgress.percent(150, 100) == 100
                        && NetDiskDownloadProgress.fraction(150, 100) == 1f);
        check("负数 done 视为 0",
                NetDiskDownloadProgress.percent(-5, 100) == 0
                        && NetDiskDownloadProgress.fraction(-5, 100) == 0f);
        check("大文件百分比不溢出（int 乘法改用 long）",
                NetDiskDownloadProgress.percent(3L * 1024 * 1024 * 1024, 4L * 1024 * 1024 * 1024) == 75);
        check("已知总量文案含已下/总量/百分比",
                "1.0 MB / 2.0 MB · 50%".equals(
                        NetDiskDownloadProgress.label(1048576, 2097152)));
        check("未知总量文案只报已下载",
                "已下载 1.0 MB".equals(NetDiskDownloadProgress.label(1048576, -1))
                        && "已下载 0 B".equals(NetDiskDownloadProgress.label(-1, 0)));

        System.out.println("SUMMARY netdiskdownloadprogress " + passed + " " + failed);
        // 失败必须非 0 退出：run.sh 依赖退出码判定，否则失败会被印成全部通过
        if (failed > 0) System.exit(1);
        System.exit(failed == 0 ? 0 : 1);
    }
}
