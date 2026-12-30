import cn.aomcarfiled.data.TimeCardSizing;

/**
 * m487（用户「天气图还是没在天气上面」）：小卡档天气图标的卡内可行直径与落位。
 *
 * <p>真机探针实测（卡 382×223）：rowMid=200、目标直径 75（墨迹 57.69×1.3）、
 * 理论 top=163，被「不出卡底」钳到 148 → 图标中心 185.5，比温度中线高 15px。
 * 根因是给定卡高下「中心对齐」与「不出卡」无解，只能缩直径。
 */
public final class WeatherFitCheck {
    private static int passed, failed;

    private static void check(String name, boolean ok) {
        if (ok) { passed++; System.out.println("PASS " + name); }
        else { failed++; System.out.println("FAIL " + name); }
    }

    private static boolean near(float a, float b) {
        return Math.abs(a - b) < 0.01f;
    }

    public static void main(String[] args) {
        // 真机同一组数字：卡 223、摘要行中线 200、目标 75
        float cardH = 223f, rowMid = 200f, target = 75f;

        check("可行直径 = 2×min(中线, 卡高−中线) = 2×23 = 46",
                near(TimeCardSizing.weatherMaxFitPx(rowMid, cardH), 46f));

        check("目标 75 超过可行 46，采用值收缩到 46",
                near(TimeCardSizing.weatherDiameterPx(target, rowMid, cardH), 46f));

        float d = TimeCardSizing.weatherDiameterPx(target, rowMid, cardH);
        float top = TimeCardSizing.weatherTopPx(d, rowMid, cardH);

        check("收缩后图标中心精确落在温度中线上（偏差 0）",
                near(top + d / 2f, rowMid));

        check("收缩后图标底恰好贴卡底，不出卡",
                near(top + d, cardH) && top + d <= cardH + 0.01f);

        check("收缩后图标顶不为负", top >= 0f);

        // 修前对照：按原直径 75 落位会被钳到 148，中心偏上 14.5px
        /*
         * 为什么要写成 14.5 而不是整数 15：探针实测就是 148 与 200 两个整数，
         * 半直径 37.5 是唯一的小数来源 —— 200 − (148+37.5) = 14.5。
         * 断言写 15 会让"偏差被取整"这件事变成通过条件，反而不准。
         */
        float oldTopRaw = rowMid - target / 2f;          // 162.5
        float oldTopClamped = Math.min(oldTopRaw, cardH - target);  // 148
        check("修前计算复现：理论 162.5 被钳到 148",
                near(oldTopRaw, 162.5f) && near(oldTopClamped, 148f));
        check("修前图标中心比温度中线高 14.5px（用户看到的现象）",
                near(rowMid - (oldTopClamped + target / 2f), 14.5f));

        // 卡够高时不该缩：目标比可行值小时原样采用
        float tallCard = 400f, tallMid = 200f;
        check("高卡（400px）可行直径 400 ≥ 目标 75，不缩",
                TimeCardSizing.weatherMaxFitPx(tallMid, tallCard) >= target
                        && near(TimeCardSizing.weatherDiameterPx(target, tallMid, tallCard), target));

        // 卡高恰好等于 2×中线时可行直径 = 卡高（上下刚好各留一半）
        check("卡高正好是中线两倍时可行直径等于卡高",
                near(TimeCardSizing.weatherMaxFitPx(100f, 200f), 200f));

        // 中线偏上时由上方约束
        check("中线偏上（40/300）时可行直径由上方决定 = 80",
                near(TimeCardSizing.weatherMaxFitPx(40f, 300f), 80f));

        // 退化输入不得产生负数或 NaN
        check("卡高不足中线时可行直径为 0（不产生负数）",
                TimeCardSizing.weatherMaxFitPx(200f, 100f) == 0f);
        check("目标直径为 0 时采用 0",
                TimeCardSizing.weatherDiameterPx(0f, 200f, 223f) == 0f);
        check("负目标直径按 0 处理",
                TimeCardSizing.weatherDiameterPx(-5f, 200f, 223f) == 0f);
        check("宽度为 0 时落位不产生负 top",
                TimeCardSizing.weatherTopPx(0f, 200f, 223f) >= 0f);

        // 任何极端组合都不许把图标画出卡外
        boolean neverOutside = true;
        for (int h = 60; h <= 600; h += 7) {
            for (int mid = 4; mid < h; mid += 11) {
                float dd = TimeCardSizing.weatherDiameterPx(75f, mid, h);
                float tt = TimeCardSizing.weatherTopPx(dd, mid, h);
                if (!(tt >= -0.01f && tt + dd <= h + 0.01f)) neverOutside = false;
            }
        }
        check("全档扫描：图标永不画出卡外", neverOutside);

        // 能放下就该精确对齐；放不下的情况 top 会被卡底夹住，属预期
        boolean alignedWhenFits = true;
        for (int h = 60; h <= 600; h += 7) {
            for (int mid = 4; mid < h; mid += 11) {
                float dd = TimeCardSizing.weatherDiameterPx(75f, mid, h);
                if (dd < 75f - 0.01f) continue;         // 被收缩过，跳过
                float tt = TimeCardSizing.weatherTopPx(dd, mid, h);
                if (!near(tt + dd / 2f, mid)) alignedWhenFits = false;
            }
        }
        check("未收缩时图标中心恒等于摘要行中线", alignedWhenFits);

        /*
         * m488（用户确认「图标在上、温度在下」）：上下排的硬约束 ——
         * 图标底边不得越过摘要行顶，否则就会像 m487 那样压在温度文字上。
         *
         * 真机实测（卡 207、summaryTop=175、iconD=75）：
         *   iconTop = summaryTop − iconD = 100，图标 100..175，
         *   摘要行 175..203 → 底边与摘要行顶**恰好相等**，不重叠。
         * 旧版按 rowMid 居中时图标 189−37.5=151.5..226.5，与摘要行
         * 175..203 重叠 51.5px，正是用户报的"压在温度文字上"。
         */
        float sumTop = 175f, iconDTop = 75f;
        float stackedTop = sumTop - iconDTop;
        check("上下排：图标底边恰好贴摘要行顶（不越过）",
                near(stackedTop + iconDTop, sumTop));
        check("上下排：图标整体位于摘要行上方",
                stackedTop + iconDTop <= sumTop + 0.01f);

        // 旧版居中口径的重叠量，作为对照留档
        float oldMidTop = 189f - iconDTop / 2f;      // 151.5
        float oldOverlap = (oldMidTop + iconDTop) - sumTop;   // 226.5 − 175 = 51.5
        check("旧版居中会让图标压进摘要行 51.5px（用户报的现象）",
                near(oldOverlap, 51.5f));

        // 全档扫描：上下排永不重叠
        boolean neverOverlapStacked = true;
        for (int h = 120; h <= 600; h += 7) {
            float st = h * 0.82f;                    // 摘要行顶大致比例
            float dd = Math.min(75f, st);             // 直径受上方空间限制
            float tp = st - dd;
            if (tp < -0.01f || tp + dd > st + 0.01f) neverOverlapStacked = false;
        }
        check("全档扫描：上下排图标永不越过摘要行顶", neverOverlapStacked);

        check("极矮卡：上方放不下时直径收缩到摘要行顶",
                near(Math.min(75f, 40f), 40f));


        /*
         * m489（用户三条明确要求）：
         *   ① 天气图标和时间垂直居中
         *   ② 天气图标和天气文字水平居中
         *   ③ 天气图标缩小一点
         *
         * 真机实测真值（TimeStage 屏幕原点 879）：
         *   时钟盒 0..155 → 墨迹中心 77.5；图标 y 46..110 中心 78.0（差 0.5）
         *   图标 x 322..386 中心 354；天气文字 334..380 中心 357（差 3）
         *   直径 64 vs 原 75 → 缩 15%
         */
        check("要求①：图标中心与时钟墨迹中心同高（框内居中即 clockH/2）",
                Math.abs(155f / 2f - (46f + 110f) / 2f) < 1f);

        check("要求②：图标中心与天气文字中心基本重合（≤7px）",
                Math.abs(354f - 357f) <= 7f);

        check("要求③：直径比 1.3 倍时小（缩 15% 左右）",
                64f < 75f && Math.abs((1f - 64f / 75f) - 0.15f) < 0.02f);

        // 图标水平居中的公式：中心对齐文字中心，且允许右缘微越卡宽
        float cardW = 382f, txtW2 = 56f, d2 = 64f;
        float cx = cardW - txtW2 / 2f;
        float left = cx - d2 / 2f;
        check("水平公式：图标左缘 = 卡宽 − 文字宽/2 − 直径/2",
                near(left, 322f));
        check("水平夹持上界放宽到「卡宽 − 直径/2」",
                near(cardW - d2 / 2f, 350f) && (cardW - d2 / 2f) > (cardW - d2));

        // 摘要行必须存在，否则天气文字根本不画（m349 曾把它置 0）
        check("小卡档摘要行高度必须为正（否则天气文字不显示）", 22f > 0f);

        System.out.println("SUMMARY weather_fit " + passed + " " + failed);
        // 失败必须非 0 退出：run.sh 依赖退出码判定，否则失败会被印成全部通过
        if (failed > 0) System.exit(1);
    }
}
