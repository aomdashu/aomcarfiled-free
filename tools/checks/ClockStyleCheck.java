import cn.aomcarfiled.data.ClockStyle;

/**
 * m434：时间卡「样式自选」的离线检查。
 *
 * <h3>为什么这套必须存在</h3>
 *
 * 本批把"时间卡长什么样"从**卡高自动决定**改成**用户自选**。这个改动有两个
 * 最容易出错的点，且都只能靠断言守住：
 *
 * <pre>
 *   ① 编号稳定 —— 样式值写进 SharedPreferences，重排编号会让老用户的选择
 *      整体错位一档，且不抛任何异常（最难查的那类 bug）
 *   ② 老键迁移 —— 升级用户只有 clock_flip_style（boolean），读新键会拿到
 *      默认值，导致"我明明选过表盘，升级后变数字了"
 * </pre>
 *
 * <h3>与 TimeCardSizingCheck 的分工</h3>
 *
 * 这里只验"样式这个值本身"（编号、名字、迁移、越界兜底）。
 * "样式如何影响几何"归 TimeCardSizingCheck —— 那边用真 compute 跑全程拖动。
 */
public final class ClockStyleCheck {

    private static int passed, failed;

    private static void check(String name, boolean ok) {
        if (ok) {
            passed++;
            System.out.println("PASS " + name);
        } else {
            failed++;
            System.out.println("FAIL " + name);
        }
    }

    public static void main(String[] args) {
        // ---- ① 编号稳定（会落盘，绝不能重排）----
        check("编号稳定 DIGITAL=0 DIAL_DIGITS=1 MINI=2",
                ClockStyle.DIGITAL == 0 && ClockStyle.DIAL_DIGITS == 1 && ClockStyle.MINI == 2);
        check("COUNT=3 与三档一致", ClockStyle.COUNT == 3);
        check("默认是数字大时间（与 m434 前默认一致）",
                ClockStyle.DEFAULT == ClockStyle.DIGITAL);

        // ---- ② 名字与副标题三档都不空、且互不相同 ----
        boolean namesOk = true, detailsOk = true;
        for (int i = 0; i < ClockStyle.COUNT; i++) {
            if (ClockStyle.nameOf(i) == null || ClockStyle.nameOf(i).length() == 0) namesOk = false;
            if (ClockStyle.detailOf(i) == null || ClockStyle.detailOf(i).length() == 0) detailsOk = false;
        }
        check("三档都有名字", namesOk);
        check("三档都有副标题（面板里要解释画法）", detailsOk);
        check("三档名字互不相同",
                !ClockStyle.nameOf(ClockStyle.DIGITAL).equals(ClockStyle.nameOf(ClockStyle.DIAL_DIGITS))
                        && !ClockStyle.nameOf(ClockStyle.DIAL_DIGITS).equals(ClockStyle.nameOf(ClockStyle.MINI))
                        && !ClockStyle.nameOf(ClockStyle.MINI).equals(ClockStyle.nameOf(ClockStyle.DIGITAL)));

        // ---- ③ 分类：只有 DIAL_DIGITS 画盘；只有 MINI 是小卡 ----
        check("只有表盘样式画盘",
                !ClockStyle.isDial(ClockStyle.DIGITAL)
                        && ClockStyle.isDial(ClockStyle.DIAL_DIGITS)
                        && !ClockStyle.isDial(ClockStyle.MINI));
        check("只有小卡样式是小卡",
                !ClockStyle.isMini(ClockStyle.DIGITAL)
                        && !ClockStyle.isMini(ClockStyle.DIAL_DIGITS)
                        && ClockStyle.isMini(ClockStyle.MINI));

        // ---- ④ 老键迁移（升级用户不能丢选择）----
        /*
         * 场景 A：只有老键且为 false（选过表盘）→ 必须迁到 DIAL_DIGITS。
         * 这条防的是"升级后表盘变数字"—— 用户会当成 bug 报上来，
         * 但代码层面不会抛任何异常。
         */
        check("老键 false → 表盘（升级不丢选择）",
                ClockStyle.resolve(false, false, ClockStyle.DEFAULT) == ClockStyle.DIAL_DIGITS);
        check("老键 true → 数字",
                ClockStyle.resolve(true, false, ClockStyle.DEFAULT) == ClockStyle.DIGITAL);
        /*
         * 场景 B：新键已存在 → 以新键为准，老键即使矛盾也不影响。
         * 这是"写过一次新键之后老键就只是降级兼容副本"的语义。
         */
        check("新键优先于老键",
                ClockStyle.resolve(false, true, ClockStyle.MINI) == ClockStyle.MINI);
        check("新键是数字时不被老键 false 覆盖",
                ClockStyle.resolve(false, true, ClockStyle.DIGITAL) == ClockStyle.DIGITAL);

        // ---- ⑤ 越界兜底（手改 prefs / 版本降级不能画出空白卡）----
        check("负数归默认", ClockStyle.sanitize(-1) == ClockStyle.DEFAULT);
        check("超大值归默认", ClockStyle.sanitize(99) == ClockStyle.DEFAULT);
        check("COUNT 本身越界", ClockStyle.sanitize(ClockStyle.COUNT) == ClockStyle.DEFAULT);
        check("合法值原样返回",
                ClockStyle.sanitize(ClockStyle.DIGITAL) == ClockStyle.DIGITAL
                        && ClockStyle.sanitize(ClockStyle.DIAL_DIGITS) == ClockStyle.DIAL_DIGITS
                        && ClockStyle.sanitize(ClockStyle.MINI) == ClockStyle.MINI);
        check("迁移时也做兜底（新键脏值不穿透）",
                ClockStyle.resolve(true, true, 77) == ClockStyle.DEFAULT);

        // ---- ⑥ 表盘能否完整画出的判定（只做提示，不参与分支）----
        check("表盘样式在够高的卡上能画完整",
                ClockStyle.dialFitsIn(ClockStyle.DIAL_DIGITS, 200f));
        check("表盘样式在矮卡上判定为放不下（但画法仍按用户选的）",
                !ClockStyle.dialFitsIn(ClockStyle.DIAL_DIGITS, 70f));
        check("非表盘样式永远不需要盘面空间",
                !ClockStyle.dialFitsIn(ClockStyle.DIGITAL, 400f)
                        && !ClockStyle.dialFitsIn(ClockStyle.MINI, 400f));

        System.out.println("SUMMARY clockstyle " + passed + " " + failed);
        if (failed != 0) System.exit(1);
    }
}
