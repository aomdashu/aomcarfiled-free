import cn.aomcarfiled.data.Lunar;

import java.util.Calendar;

/**
 * 农历回归检查（零依赖、离线、JDK 直跑）。
 *
 * 为什么先做农历：它是这个工程唯一出过「整年全错」的地方——
 * yearDays 位循环边界写成 > 0x10，腊月永远不计入，每个农历年短一天，
 * 所有日期从某个时点起整体错位；而这类错误在截图上看起来「很像正常日期」，
 * 只能靠连续性与锚点去撞。
 *
 * 两类用例：
 *   1. 锚点：春节等权威日期，错了立刻红。
 *   2. 连续性：1900-01-31 → 2100-12-31 逐日推进，必须严格 +1 天且换月规则自洽。
 *      这一条正是 yearDays 那类 bug 的探针：某年短一天 → 某处会出现
 *      「昨天廿九、今天还是初一」或「昨天三十、今天三十」的断裂。
 */
public final class LunarCheck {

    private static int pass;
    private static int fail;

    public static void main(String[] args) {
        anchor("2026-11-02", 2026, 11, 2, 9, 24, false, "丙午·马");
        anchor("2024-02-10 春节", 2024, 2, 10, 1, 1, false, "甲辰·龙");
        anchor("2025-01-29 春节", 2025, 1, 29, 1, 1, false, "乙巳·蛇");
        anchor("2026-02-17 春节", 2026, 2, 17, 1, 1, false, "丙午·马");
        anchor("1900-01-31 起点", 1900, 1, 31, 1, 1, false, null);
        continuity();

        System.out.println();
        // run.sh 的台账解析行（SUMMARY <suite> <passed> <failed>），三套统一格式
        System.out.println("SUMMARY lunar " + pass + " " + fail);
        System.out.println("农历检查：" + pass + " 通过 / " + fail + " 失败");
        if (fail > 0) System.exit(1);
    }

    private static Calendar cal(int y, int m, int d) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(y, m - 1, d);
        return c;
    }

    private static void anchor(String label, int y, int m, int d,
                               int expectMonth, int expectDay, boolean expectLeap,
                               String expectYearName) {
        Lunar.Date got = Lunar.from(cal(y, m, d));
        boolean ok = got.month == expectMonth && got.day == expectDay
                && got.leap == expectLeap
                && (expectYearName == null || expectYearName.equals(got.yearName));
        String detail = String.format("%d-%02d-%02d → %s%s value=%s",
                y, m, d, got.monthText(), got.dayName, got.yearName);
        report(ok, label, detail,
                String.format("期望 %s%s %s", expectLeap ? "闰" : "",
                        expectMonth + "月", expectDay + "日"));
    }

    /** 逐日推进 1900-01-31 → 2100-12-31，任何一天必须严格比前一天多一天。 */
    private static void continuity() {
        Calendar c = cal(1900, 1, 31);
        Lunar.Date prev = Lunar.from(c);
        int breaks = 0;
        String firstBreak = "";
        int days = 1;

        while (true) {
            c.add(Calendar.DAY_OF_MONTH, 1);
            if (c.get(Calendar.YEAR) > 2100) break;
            Lunar.Date cur = Lunar.from(c);
            days++;

            int expect;
            if (prev.day < 30 && cur.day == prev.day + 1) {
                // 同月顺延：月与闰标志必须不变
                expect = prev.month == cur.month && prev.leap == cur.leap ? 0 : 1;
            } else if (cur.day == 1) {
                /*
                 * 换月：月份 +1（腊月→正月要回绕），或进入/退出闰月（月号相同）。
                 * 回绕这一条最初漏了，200 年正好误报 200 处 —— 用例自身的 bug，
                 * 与被测代码无关；留着这段注释免得下次再踩。
                 */
                boolean nextMonth = !cur.leap
                        && (cur.month == prev.month + 1
                        || (prev.month == 12 && cur.month == 1));
                boolean enterLeap = cur.leap && cur.month == prev.month && !prev.leap;
                boolean leaveLeap = prev.leap && !cur.leap && cur.month == prev.month + 1;
                expect = nextMonth || enterLeap || leaveLeap ? 0 : 1;
            } else {
                expect = 1;
            }

            if (expect != 0) {
                breaks++;
                if (firstBreak.isEmpty()) {
                    firstBreak = String.format("%d-%02d-%02d 由 %s%s 断裂为 %s%s",
                            c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1,
                            c.get(Calendar.DAY_OF_MONTH),
                            prev.monthText(), prev.dayName, cur.monthText(), cur.dayName);
                }
            }
            prev = cur;
        }

        report(breaks == 0, "连续性 1900-2100 逐日推进",
                days + " 天，断裂 " + breaks + " 处" + (breaks > 0 ? "，首处：" + firstBreak : ""),
                "0 处断裂");
    }

    private static void report(boolean ok, String name, String detail, String expect) {
        if (ok) {
            pass++;
            System.out.println("PASS  " + name + "  [" + detail + "]");
        } else {
            fail++;
            System.out.println("FAIL  " + name + "  [" + detail + "]  需要 " + expect);
        }
    }
}
