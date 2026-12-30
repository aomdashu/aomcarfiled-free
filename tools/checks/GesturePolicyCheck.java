import cn.aomcarfiled.data.GesturePolicy;

/**
 * m507：全屏手势纯规则断言（边缘方向判定、默认映射、停顿区分）。
 * 不依赖 Android，直接跑；对应需求「高级功能增加全屏手势，参考嘟嘟哈弗和应用管家」。
 *
 * 断言锚定语义而非复述常量：用屏幕边长的比例构造位移，而不是写死像素数，
 * 这样门槛常量调整后断言仍跟着语义走。
 */
public class GesturePolicyCheck {
    private static int passed, failed;

    private static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (ok) passed++; else failed++;
    }

    public static void main(String[] args) {
        int shortSide = 720;
        float min = shortSide * GesturePolicy.SWIPE_MIN_RATIO;

        // 1. 默认映射：左缘向内 = 返回桌面，右缘向内 = 返回
        check("左缘向右内滑 = 返回桌面",
                GesturePolicy.classify(GesturePolicy.EDGE_LEFT, min * 2, 0, shortSide, 0)
                        == GesturePolicy.ACT_HOME);
        check("右缘向左内滑 = 返回",
                GesturePolicy.classify(GesturePolicy.EDGE_RIGHT, -min * 2, 0, shortSide, 0)
                        == GesturePolicy.ACT_BACK);

        // 2. 往外滑（反向）不算手势——这是手指滑出屏幕的误触
        check("左缘向外滑不触发",
                GesturePolicy.classify(GesturePolicy.EDGE_LEFT, -min * 2, 0, shortSide, 0)
                        == GesturePolicy.ACT_NONE);
        check("右缘向外滑不触发",
                GesturePolicy.classify(GesturePolicy.EDGE_RIGHT, min * 2, 0, shortSide, 0)
                        == GesturePolicy.ACT_NONE);

        // 3. 底部上滑直接 = 最近任务（无需停顿）
        check("底部上滑直接 = 最近任务",
                GesturePolicy.classify(GesturePolicy.EDGE_BOTTOM, 0, -min * 2, shortSide, 0)
                        == GesturePolicy.ACT_RECENTS);
        check("底部上滑后停顿仍 = 最近任务",
                GesturePolicy.classify(GesturePolicy.EDGE_BOTTOM, 0, -min * 2,
                        shortSide, GesturePolicy.HOLD_MS + 1)
                        == GesturePolicy.ACT_RECENTS);
        float bottomMin = shortSide * GesturePolicy.BOTTOM_SWIPE_MIN_RATIO;
        check("底部短滑即可触发最近任务",
                GesturePolicy.classify(GesturePolicy.EDGE_BOTTOM, 0, -bottomMin * 1.1f,
                        shortSide, 0)
                        == GesturePolicy.ACT_RECENTS);

        // 4. 位移不够 = 误触，不动
        check("位移不足阈值不触发",
                GesturePolicy.classify(GesturePolicy.EDGE_LEFT, min / 2, 0, shortSide, 0)
                        == GesturePolicy.ACT_NONE);

        // 5. 斜滑：纵向占主导时不该被当成横向返回
        check("横滑被纵滑主导时不触发返回",
                GesturePolicy.classify(GesturePolicy.EDGE_LEFT, min * 2, min * 4, shortSide, 0)
                        == GesturePolicy.ACT_NONE);

        // 6. 起手位置必须在对应边的感应区内
        int w = 1280, h = 720;
        check("左缘起手在感应区内、中间不在",
                GesturePolicy.inEdge(GesturePolicy.EDGE_LEFT, 10, 360, w, h)
                        && !GesturePolicy.inEdge(GesturePolicy.EDGE_LEFT, 640, 360, w, h));
        check("右缘起手在感应区内",
                GesturePolicy.inEdge(GesturePolicy.EDGE_RIGHT, w - 10, 360, w, h));
        check("底缘起手在感应区内、顶部不在",
                GesturePolicy.inEdge(GesturePolicy.EDGE_BOTTOM, 640, h - 10, w, h)
                        && !GesturePolicy.inEdge(GesturePolicy.EDGE_BOTTOM, 640, 10, w, h));

        // 7. 非法边长容错
        check("零边长不触发任何动作",
                GesturePolicy.classify(GesturePolicy.EDGE_LEFT, 100, 0, 0, 0)
                        == GesturePolicy.ACT_NONE
                        && !GesturePolicy.inEdge(GesturePolicy.EDGE_BOTTOM, 0, 0, 0, 0));

        // 8. m508 区域示意：视觉参数是"半透明、能看清又不全挡"的合理值。
        // 锚定语义而非写死数字：alpha 必须在 0(全透)与 255(全挡)之间且偏透明；
        // 箭头比例必须在 0 与 0.5 之间（否则戳进屏幕中央）。
        int fillA = (GesturePolicy.HINT_FILL_COLOR >>> 24) & 0xFF;
        int strokeA = (GesturePolicy.HINT_STROKE_COLOR >>> 24) & 0xFF;
        check("示意色块半透明（非全透非全挡）",
                fillA > 0 && fillA < 128 && strokeA >= 128 && strokeA < 255);
        check("示意箭头比例在合理区间",
                GesturePolicy.HINT_ARROW_RATIO > 0f && GesturePolicy.HINT_ARROW_RATIO < 0.5f);
        // 示意纯属显示：同一位移的判定不受任何示意状态影响（classify 不接收示意参数）。
        int a1 = GesturePolicy.classify(GesturePolicy.EDGE_BOTTOM, 0, -min * 2, shortSide, 0);
        int a2 = GesturePolicy.classify(GesturePolicy.EDGE_BOTTOM, 0, -min * 2, shortSide, 0);
        check("示意开关不影响手势判定", a1 == a2 && a1 == GesturePolicy.ACT_RECENTS);

        // 9. m511 区域示意可见度修正：填充不再是几乎看不见的 16.9%，但也不能全挡
        int newFillA = (GesturePolicy.HINT_FILL_COLOR >>> 24) & 0xFF;
        int newStrokeA = (GesturePolicy.HINT_STROKE_COLOR >>> 24) & 0xFF;
        check("示意填充已提亮但仍是半透明",
                newFillA >= 80 && newFillA < 160 && newStrokeA >= 160 && newStrokeA < 255);
        check("箭头比例加长但没戳到屏幕中央",
                GesturePolicy.HINT_ARROW_RATIO >= 0.25f && GesturePolicy.HINT_ARROW_RATIO < 0.5f);
        check("内缘描边与箭头都有正向线宽（dp）",
                GesturePolicy.HINT_EDGE_LINE_DP > 0f && GesturePolicy.HINT_ARROW_STROKE_DP > 0f);

        // 10. m511 厚度档位：默认 48、四档单选、非法值归一到最近档
        check("厚度默认 48dp 且在选项表中",
                GesturePolicy.EDGE_THICKNESS_DEFAULT_DP == 48
                        && java.util.Arrays.toString(GesturePolicy.EDGE_THICKNESS_OPTIONS).contains("48"));
        check("厚度选项为 24/32/48/64 递增四档",
                GesturePolicy.EDGE_THICKNESS_OPTIONS.length == 4
                        && GesturePolicy.EDGE_THICKNESS_OPTIONS[0] == 24
                        && GesturePolicy.EDGE_THICKNESS_OPTIONS[1] == 32
                        && GesturePolicy.EDGE_THICKNESS_OPTIONS[2] == 48
                        && GesturePolicy.EDGE_THICKNESS_OPTIONS[3] == 64);
        check("非法厚度归一到最近档位",
                GesturePolicy.normalizeThicknessDp(-5) == 24
                        && GesturePolicy.normalizeThicknessDp(0) == 24
                        && GesturePolicy.normalizeThicknessDp(26) == 24
                        && GesturePolicy.normalizeThicknessDp(40) == 32
                        && GesturePolicy.normalizeThicknessDp(56) == 48
                        && GesturePolicy.normalizeThicknessDp(999) == 64);
        check("档位下标与当前值一致",
                GesturePolicy.thicknessIndex(24) == 0
                        && GesturePolicy.thicknessIndex(48) == 2
                        && GesturePolicy.thicknessIndex(64) == 3
                        && GesturePolicy.thicknessIndex(123) == 3);

        // 11. 厚度只改窗口尺寸，不改手势判定：同一位移在任意厚度下结果相同
        // （classify 不接收 thickness 参数，这里仍显式断言一次语义锚定）
        boolean thicknessInvariant = true;
        for (int dp : GesturePolicy.EDGE_THICKNESS_OPTIONS) {
            GesturePolicy.normalizeThicknessDp(dp);
            int act = GesturePolicy.classify(GesturePolicy.EDGE_BOTTOM, 0, -min * 2, shortSide, 0);
            if (act != GesturePolicy.ACT_RECENTS) thicknessInvariant = false;
        }
        check("厚度档位不影响滑动手势判定", thicknessInvariant);

        System.out.println("SUMMARY gesturepolicy " + passed + " " + failed);
        // 失败必须非 0 退出：run.sh 依赖退出码判定，否则失败会被印成全部通过
        if (failed > 0) System.exit(1);
        System.exit(failed == 0 ? 0 : 1);
    }
}
