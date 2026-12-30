package cn.aomcarfiled.data;

/** 两卡共用的像素/权重换算，收起端点也必须能经过三位小数落盘再恢复。 */
public final class CardPairSizing {
    private CardPairSizing() {}

    public static boolean matches(String[] ids) {
        return ids != null && ids.length == 2
                && (("time".equals(ids[0]) && "media".equals(ids[1]))
                || ("media".equals(ids[0]) && "time".equals(ids[1])));
    }

    public static int first(int total, int min0, int min1, float default0,
                            float default1, float[] weights) {
        if (weights != null && weights.length == 2
                && !Float.isNaN(weights[0]) && !Float.isInfinite(weights[0])
                && !Float.isNaN(weights[1]) && !Float.isInfinite(weights[1])
                && weights[0] > 0 && weights[1] > 0) {
            if (weights[0] <= 0.001f) return 0;
            if (weights[1] <= 0.001f) return total;
            return Math.round(total * weights[0] / (weights[0] + weights[1]));
        }
        int extra = Math.max(0, total - min0 - min1);
        return Math.min(total, min0 + Math.round(extra * default0 / (default0 + default1)));
    }

    public static float[] weights(float first, float total) {
        float share = Math.max(0f, Math.min(1f, first / Math.max(1f, total)));
        // Prefs 仍只接受正权重；保留 0.001 作为端点，不引入第二套收起状态键。
        return new float[]{Math.max(0.001f, share), Math.max(0.001f, 1f - share)};
    }

    /** 简档之下直接让位，不能先留下没有内容的宿主空壳、等松手才关闭。 */
    public static float collapseFirst(float first, float total, float min0, float min1) {
        first = Math.max(0f, Math.min(total, first));
        if (first < min0) return 0f;
        if (total - first < min1) return total;
        return first;
    }

    /**
     * m422：**导航态专用**——两张卡都必须活着，任何一张都不许被收起。
     *
     * <h4>为什么不能复用 collapseFirst</h4>
     *
     * {@link #collapseFirst} 的两条返回是 {@code 0f} 与 {@code total}：
     * 空间不够时让一张卡**吞掉整列**、另一张整卡消失。那是没有导航卡时的
     * 语义（用户拖小白条，本就想把一张拖没），导航卡是**外力**，它一出现
     * 就把用户的卡弄没一张，用户明确禁止这件事。
     *
     * <h4>新的落点</h4>
     *
     * 不收起，改「一起压到各自下限」：
     * <pre>
     *   若 total >= min0 + min1 ：正常工作，first 夹进 [min0, total−min1]
     *   若 total &lt;  min0 + min1 ：两边等比压到 total，谁都不归零
     * </pre>
     *
     * 第二支是「连下限都装不下」的兜底（导航卡被外力顶到很高时可能发生）。
     * 按 <b>下限比例</b> 分配而不是平分，让本来就该高的那张保住更多。
     * 两值都保证 &ge; 1px：{@code 0} 在 SlotGrid 语义里等于「这张卡不存在」，
     * 而本方法的全部意义就是否认这种状态。
     */
    public static float leastBoth(float first, float total, float min0, float min1) {
        if (total <= 0f) return 0f;
        float lo = Math.max(1f, min0);
        float hi = Math.max(1f, min1);
        if (total >= lo + hi) {
            // 空间够：按原分配，只夹进两卡的法存活区间。
            return Math.max(lo, Math.min(total - hi, first));
        }
        // 空间不够：按下限比例分，两边都 >= 1px。
        float share = lo / (lo + hi);
        return Math.max(1f, Math.min(total - 1f, total * share));
    }
}
