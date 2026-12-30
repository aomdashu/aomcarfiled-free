import cn.aomcarfiled.data.NetDiskPathPolicy;

import java.util.ArrayList;
import java.util.List;

/**
 * m539：网盘目录面包屑断言（纯 Java，不依赖 Android）。
 *
 * 锚定需求：「网盘缺少返回之类的操作」——进子目录后要能看见当前路径。
 */
public class NetDiskPathPolicyCheck {
    private static int passed, failed;

    private static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (ok) passed++; else failed++;
    }

    public static void main(String[] args) {
        check("根目录面包屑", "根目录".equals(NetDiskPathPolicy.breadcrumb(null, "")));
        List<String> parents = new ArrayList<>();
        parents.add("大叔二代h6专用软件");
        parents.add("车机互联");
        check("子目录面包屑", "根目录 / 大叔二代h6专用软件 / 车机互联 / 视频壁纸"
                .equals(NetDiskPathPolicy.breadcrumb(parents, "视频壁纸")));
        check("空父级只显示根目录与当前目录", "根目录 / diy"
                .equals(NetDiskPathPolicy.breadcrumb(new ArrayList<String>(), "diy")));
        check("空目录名与 null 不产生空段", "根目录 / a"
                .equals(NetDiskPathPolicy.breadcrumb(null, "a"))
                && "根目录".equals(NetDiskPathPolicy.breadcrumb(null, null)));
        check("目录名首尾空白被忽略", "根目录 / a"
                .equals(NetDiskPathPolicy.breadcrumb(null, "  a  ")));

        System.out.println("SUMMARY netdiskpathpolicy " + passed + " " + failed);
        // 失败必须非 0 退出：run.sh 依赖退出码判定，否则失败会被印成全部通过
        if (failed > 0) System.exit(1);
        System.exit(failed == 0 ? 0 : 1);
    }
}
