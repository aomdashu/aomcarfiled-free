import cn.aomcarfiled.data.CardPairSizing;

/** 防止“拖动有效、松手或重启又弹回”的几何回归。 */
public class CardPairSizingCheck {

    /** 把 slotIds 结果拼成 "a,b" 便于断言（原生数组 equals 比较引用）。 */
    /** 读工程内文本文件（检查源码结构用；读不到返回空串，让断言自己失败）。 */
    private static String read(String rel) {
        try {
            java.io.File f = new java.io.File(rel);
            if (!f.isFile()) f = new java.io.File("..", rel);
            byte[] b = java.nio.file.Files.readAllBytes(f.toPath());
            return new String(b, "UTF-8");
        } catch (Throwable t) {
            return "";
        }
    }

    private static String join(String[] a) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < a.length; i++) {
            if (i > 0) sb.append(",");
            sb.append(a[i]);
        }
        return sb.toString();
    }
    private static int passed, failed;
    private static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (ok) passed++; else failed++;
    }
    public static void main(String[] args) {
        check("正序两卡", CardPairSizing.matches(new String[]{"time", "media"}));
        check("反序两卡", CardPairSizing.matches(new String[]{"media", "time"}));
        check("普通卡不套收起规则", !CardPairSizing.matches(new String[]{"time", "sys"}));
        check("三卡不套收起规则", !CardPairSizing.matches(new String[]{"time", "media", "sys"}));
        int total = 640;
        check("无拖动时保留默认基础占量", CardPairSizing.first(total, 126, 262, 1.6f, 1f, null) == 281);
        check("首卡收起", CardPairSizing.first(total, 126, 262, 1.6f, 1f,
                CardPairSizing.weights(0, total)) == 0);
        check("末卡收起", CardPairSizing.first(total, 126, 262, 1.6f, 1f,
                CardPairSizing.weights(total, total)) == total);
        check("越界上拉", CardPairSizing.first(total, 126, 262, 1.6f, 1f,
                CardPairSizing.weights(-100, total)) == 0);
        check("越界下拉", CardPairSizing.first(total, 126, 262, 1.6f, 1f,
                CardPairSizing.weights(900, total)) == total);
        boolean roundTrip = true;
        for (int px = 2; px < total - 2; px++) {
            float[] w = CardPairSizing.weights(px, total);
            for (int i = 0; i < w.length; i++) w[i] = Math.round(w[i] * 1000f) / 1000f;
            int actual = CardPairSizing.first(total, 126, 262, 1.6f, 1f, w);
            if (Math.abs(px - actual) > 1 || w[0] <= 0 || w[1] <= 0) roundTrip = false;
        }
        check("全部中间像素三位小数落盘误差不超过 1px", roundTrip);
        check("NaN 回默认", CardPairSizing.first(total, 126, 262, 1.6f, 1f,
                new float[]{Float.NaN, 1}) == 281);
        check("无限值回默认", CardPairSizing.first(total, 126, 262, 1.6f, 1f,
                new float[]{1, Float.POSITIVE_INFINITY}) == 281);
        check("时间首段低于门槛立即收起", CardPairSizing.collapseFirst(108, total, 109, 80) == 0);
        check("时间首段恰在门槛保持显示", CardPairSizing.collapseFirst(109, total, 109, 80) == 109);
        check("时间尾段低于门槛不留空白", CardPairSizing.collapseFirst(532, total, 80, 109) == total);
        check("时间尾段恰在门槛保持显示", CardPairSizing.collapseFirst(531, total, 80, 109) == 531);
        check("时间尾段反向恢复跨过门槛", CardPairSizing.collapseFirst(530, total, 80, 109) == 530);
        check("时间首段反向恢复跨过门槛", CardPairSizing.collapseFirst(110, total, 109, 80) == 110);
        check("媒体首段低于门槛立即收起", CardPairSizing.collapseFirst(79, total, 80, 109) == 0);
        check("媒体首段恰在门槛保持显示", CardPairSizing.collapseFirst(80, total, 80, 109) == 80);
        check("媒体尾段低于门槛立即收起", CardPairSizing.collapseFirst(561, total, 109, 80) == total);
        check("媒体尾段恰在门槛保持显示", CardPairSizing.collapseFirst(560, total, 109, 80) == 560);
        check("媒体尾段反向恢复跨过门槛", CardPairSizing.collapseFirst(559, total, 109, 80) == 559);
        check("中间落点保持原像素", CardPairSizing.collapseFirst(250.5f, total, 109, 80) == 250.5f);
        check("首段越界收为零", CardPairSizing.collapseFirst(-20, total, 109, 80) == 0);
        check("尾段越界收为全高", CardPairSizing.collapseFirst(700, total, 109, 80) == total);
        float closed = CardPairSizing.collapseFirst(532, total, 80, 109);
        check("时间尾段收起权重落盘仍独显", CardPairSizing.first(total, 80, 109, 1, 1,
                CardPairSizing.weights(closed, total)) == total);

        /*
         * m422（用户「导航模式下要保留三卡同时存在，不能隐藏」）：
         * leastBoth 是导航态专用落点，核心契约是**两张卡永远都 >= 1px**。
         *
         * 这里不测具体像素，只测那条不可退让的性质：任何输入组合下，
         * 首段与尾段都不会变成 0（0 在 SlotGrid 语义里 = 这张卡不存在）。
         */
        int[][] cases = {
                // {total, min0, min1, first}
                {703, 214, 273, 347},    // 实测默认：两卡都够
                {409, 214, 273, 300},    // 实测紧：连下限都不够
                {200, 214, 273, 100},    // 极端：远小于下限之和
                {50, 214, 273, 0},       // 更极端
                {1000, 214, 273, 0},     // first 给 0 也不许收起
                {1000, 214, 273, 1000},  // first 给满也不许收起
        };
        int lvPassed = 0, lvFailed = 0;
        for (int[] cs : cases) {
            float v = CardPairSizing.leastBoth(cs[3], cs[0], cs[1], cs[2]);
            float tail = cs[0] - v;
            String tag = "total=" + cs[0] + " min0=" + cs[1] + " min1=" + cs[2]
                    + " first=" + cs[3] + " -> " + v + "/" + tail;
            if (v >= 1f && tail >= 1f) lvPassed++;
            else {
                lvFailed++;
                System.out.println("FAIL leastBoth 有卡被收起 | " + tag);
            }
        }
        check("leastBoth 六种极端输入两张卡都存活", lvFailed == 0);
        /*
         * 空间充足时必须尊重原分配（不能把正常落点也改掉）。
         */
        check("空间充足时 leastBoth 保持原落点",
                CardPairSizing.leastBoth(347, 703, 214, 273) == 347);
        check("空间充足时 leastBoth 夹到首段下限",
                CardPairSizing.leastBoth(100, 703, 214, 273) == 214);
        check("空间充足时 leastBoth 夹到尾段下限",
                CardPairSizing.leastBoth(600, 703, 214, 273) == 703 - 273);
        /*
         * 空间不足时按**下限比例**分：音乐下限 273 > 时间 214，
         * 所以音乐应当拿到更多（不与"平分"混淆）。
         */
        float tight = CardPairSizing.leastBoth(300, 409, 214, 273);
        check("空间不足时按下限比例分配（下限大者得更多）", tight < (409 - tight));
        check("空间不足时两张卡高度之和等于总高",
                Math.abs((tight + (409 - tight)) - 409) < 0.01f);

        /*
         * m490（用户「横向小白条不能换卡位」）：split 右栏两卡的先后必须跟着
         * 组件列表走，不能写死 time→media。
         *
         * <h4>为什么用源码文本断言而不是调 slotIds()</h4>
         * LayoutPreset 依赖 android.content.Context 与 android.graphics.Rect，
         * 纯 Java 检查套件里装不进来（挂 android.jar 编译会在运行期抛 Stub!，
         * 整套无 SUMMARY 被 run.sh 静默跳过）。所以这里检查源码结构：
         * split 分支必须遍历 available 决定顺序，且不得再出现写死的
         * `new String[]{"time", "media"}` 首选循环。
         */
        String lp = read("app/src/main/java/cn/aomcarfiled/widget/LayoutPreset.java");
        int splitAt = lp.indexOf("if (\"split\".equals(id)) {");
        check("m490 · split 分支存在", splitAt > 0);
        if (splitAt > 0) {
            int splitEnd = lp.indexOf("return order;", splitAt);
            String splitBody = splitEnd > splitAt ? lp.substring(splitAt, splitEnd) : "";
            check("m490 · split 按 available 的真实顺序排（遍历 available）",
                    splitBody.contains("for (String cid : available"));
            /*
             * 关键不变量：决定顺序的是「遍历 available」那一段，它必须出现在
             * 兜底补齐（new String[]{"time","media"}）之前。兜底本身可以保留 —
             * 缺卡时按默认顺序补位是既有口径，不是写死顺序。
             */
            int availLoop = splitBody.indexOf("for (String cid : available");
            int fallback = splitBody.indexOf("new String[]{\"time\", \"media\"}");
            check("m490 · 遍历 available 决定顺序，且早于兜底补齐",
                    availLoop >= 0 && (fallback < 0 || availLoop < fallback));
        }
        /*
         * thirds 既有口径不回归：它历史上就走 pairOrder(..., "media", "time")，
         * 保留即可（那条路径本来就跟随列表）。
         */
        check("m490 · thirds 仍走 pairOrder 跟随列表",
                lp.contains("pairOrder(order, count, available, \"media\", \"time\")"));

        /*
         * m491（用户「交换卡片只交换位置，不变更尺寸」）：swapSlots 必须把
         * split_row_w 的对应两项一起换。
         *
         * <h4>为什么用源码结构断言</h4>
         * swapSlots 在 HomeActivity（依赖 Android 全套），纯 Java 套件装不进来。
         * 这里检查源码里两件事同时存在于 swapSlots 方法体内：
         *   1. 残留了"换完 ids 就 populate"的旧形态 → 尺寸会跟着位置走；
         *   2. 必须有 swapRowWeights(from, to) 且早于 populate()。
         */
        String ha = read("app/src/main/java/cn/aomcarfiled/HomeActivity.java");
        int swapAt = ha.indexOf("private void swapSlots(int from, int to) {");
        check("m491 · swapSlots 存在", swapAt > 0);
        if (swapAt > 0) {
            int swapEnd = ha.indexOf("\n    }", swapAt);
            String body = swapEnd > swapAt ? ha.substring(swapAt, swapEnd) : "";
            int wCall = body.indexOf("swapRowWeights(from, to)");
            int pop = body.indexOf("populate()");
            check("m491 · swapSlots 调用了 swapRowWeights(from, to)", wCall > 0);
            check("m491 · 换权重发生在 populate() 之前（先改数据再重建）",
                    wCall > 0 && pop > wCall);
        }
        /*
         * 只在"两卡都存活"时换权重：落到空格子那条分支没有对面卡片可交换身高，
         * 保留原比例才对。断言守卫条件写在调用前。
         */
        check("m491 · 仅 target>=0 时换权重（空格分支不动比例）",
                ha.contains("if (target >= 0) swapRowWeights(from, to);"));

        /*
         * m493/m494（用户「日历也需要修，而且没有和时间水平居中」）：
         * 日历必须按**时间墨迹中心**对齐，不能按文本框中心、更不能贴左。
         *
         * <h4>为什么断言源码结构</h4>
         * 真正算坐标的代码在 TimeCard.onDraw 与 ClockWidget（都依赖 Android
         * 绘制栈），纯 Java 套件装不进来。这里检查三件关键事实同时成立：
         *   ① ClockWidget 提供 timeCenterXPx，且它用 getTextBounds 取墨迹；
         *   ② TimeCard 用 clock.timeCenterXPx() 定位日期，不再写死 0f；
         *   ③ 日期侧也做了墨迹修正（getTextBounds）。
         */
        String cw = read("app/src/main/java/cn/aomcarfiled/widget/ClockWidget.java");
        check("m494 · ClockWidget 提供 timeCenterXPx()",
                cw.contains("public float timeCenterXPx()"));
        check("m494 · timeCenterXPx 用 getTextBounds 取墨迹（不是 measureText 一半）",
                cw.contains("pTime.getTextBounds(t, 0, t.length(), timeInkRect)")
                        && cw.contains("timeInkRect.left + timeInkRect.right"));

        String tc2 = read("app/src/main/java/cn/aomcarfiled/card/TimeCard.java");
        check("m494 · 日期定位改为 clock.timeCenterXPx() − groupW/2",
                tc2.contains("clock.timeCenterXPx() - groupW / 2f"));
        check("m494 · 日期侧也按墨迹修正（getTextBounds）",
                tc2.contains("dateP.getTextBounds(dateText")
                        && tc2.contains("dateInk.left + dateInk.right"));
        /*
         * 反向守卫：m475 时代那句「日期贴卡左缘」的 `float centerBase = 0f;`
         * 必须不再存在 —— 它是"没和时间居中"的那一版。
         */
        check("m493 · 不再把日期写死贴左（centerBase = 0f）",
                !tc2.contains("float centerBase = 0f;"));

        /*
         * m497（用户「导航模式下横向小白条功能缺失」+ 明确要求
         * 「导航态所有白条都放开、永久生效退出后保留」）：m250 那套
         * navTransient 拦截全部删除。
         *
         * <h4>为什么用源码结构断言</h4>
         * 这些落盘出口在 HomeActivity/SlotGrid（依赖 Android），纯 Java 套件
         * 装不进来。断言源码里四处拦截语句不再存在、且落盘调用裸露。
         */
        String ha7 = read("app/src/main/java/cn/aomcarfiled/HomeActivity.java");
        String sg7 = read("app/src/main/java/cn/aomcarfiled/widget/SlotGrid.java");
        check("m497 · HomeActivity 不再有 navGeometryTransient 拦截",
                !ha7.contains("if (grid != null && grid.navGeometryTransient()) return;"));
        check("m497 · SlotGrid 不再有 navTransient return",
                !sg7.contains("if (navTransient) return;"));
        check("m497 · 行权重分支裸落盘（无 !navTransient 守卫）",
                sg7.contains("callback.onGridChanged(rowWeights);")
                        && !sg7.contains("else if (!navTransient) {"));
        check("m497 · 比例分支裸落盘",
                sg7.contains("callback.onRatioChanged(ratio);")
                        && !sg7.contains("if (!navTransient) callback.onRatioChanged(ratio);"));

        System.out.println("SUMMARY card_pair_sizing " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }
}
