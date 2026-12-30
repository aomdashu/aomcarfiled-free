import cn.aomcarfiled.data.MapResizePolicy;

/** m127：拖动地图白条时悬浮高德的隐藏/恢复状态机，不依赖 Android。 */
public final class MapResizePolicyCheck {
    private static int passed, failed;

    private static void check(String name, boolean ok) {
        if (ok) { passed++; System.out.println("PASS " + name); }
        else { failed++; System.out.println("FAIL " + name); }
    }

    public static void main(String[] args) {
        check("哨兵值不与正常时间戳相撞", MapResizePolicy.NO_CLOSE < 0
                && MapResizePolicy.CLOSE_INTERVAL_MS >= 100);
        check("有地图且在前台才开始隐藏",
                MapResizePolicy.shouldHideOnStart(true, true)
                        && !MapResizePolicy.shouldHideOnStart(false, true)
                        && !MapResizePolicy.shouldHideOnStart(true, false));
        check("隐藏态吞掉所有贴位请求",
                MapResizePolicy.suppressShow(true) && !MapResizePolicy.suppressShow(false));
        check("首次补收不受时间戳限制",
                MapResizePolicy.shouldCloseAgain(true, 1234L,
                        MapResizePolicy.NO_CLOSE, MapResizePolicy.CLOSE_INTERVAL_MS));
        check("非隐藏态不补收", !MapResizePolicy.shouldCloseAgain(false, 9999L,
                MapResizePolicy.NO_CLOSE, MapResizePolicy.CLOSE_INTERVAL_MS));
        check("补收按 500ms 节流，边界含等号",
                !MapResizePolicy.shouldCloseAgain(true, 499L, 0L, 500L)
                        && !MapResizePolicy.shouldCloseAgain(true, 999L, 500L, 500L)
                        && MapResizePolicy.shouldCloseAgain(true, 500L, 0L, 500L)
                        && MapResizePolicy.shouldCloseAgain(true, 1000L, 500L, 500L));
        check("时钟回退按该收处理",
                MapResizePolicy.shouldCloseAgain(true, 100L, 900L, 500L));
        check("间隔非正时每次都收",
                MapResizePolicy.shouldCloseAgain(true, 100L, 99L, 0L));
        check("松手只在可贴位时恢复",
                MapResizePolicy.shouldRestore(true, true, false)
                        && !MapResizePolicy.shouldRestore(true, false, false)
                        && !MapResizePolicy.shouldRestore(true, true, true));
        check("没隐藏过就不恢复",
                !MapResizePolicy.shouldRestore(false, true, false));

        System.out.println("SUMMARY map_resize_policy " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }
}
