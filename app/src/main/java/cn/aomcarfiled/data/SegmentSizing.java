package cn.aomcarfiled.data;

/** 三卡布局的分段与拖动共用像素口径，最小段之外只在相邻两段间搬高度/宽度。 */
public final class SegmentSizing {
    private SegmentSizing() {}

    public static int[] allocate(int total, int minimum, float[] weights, int count) {
        if (count < 1) return new int[0];
        total = Math.max(0, total);
        int min = Math.max(0, Math.min(minimum, total / count));
        int[] sizes = new int[count];
        boolean valid = weights != null && weights.length == count;
        if (valid) {
            for (float weight : weights) {
                if (!(weight > 0) || Float.isInfinite(weight)) { valid = false; break; }
            }
        }
        for (int i = 0; i < count; i++) sizes[i] = -1;
        int remaining = total;
        int open = count;
        // 先固定分不到下限的段，再按原比例分剩余；不能逐段 max 后把亏空塞给末段。
        while (open > 0) {
            double sum = 0;
            for (int i = 0; i < count; i++) if (sizes[i] < 0) sum += valid ? weights[i] : 1;
            int pin = -1;
            for (int i = 0; i < count; i++) {
                if (sizes[i] < 0 && remaining * (valid ? weights[i] : 1d) / sum < min) {
                    pin = i;
                    break;
                }
            }
            if (pin < 0) break;
            sizes[pin] = min;
            remaining -= min;
            open--;
        }
        double sum = 0;
        for (int i = 0; i < count; i++) if (sizes[i] < 0) sum += valid ? weights[i] : 1;
        double cumulative = 0;
        int assigned = 0;
        for (int i = 0; i < count; i++) {
            if (sizes[i] >= 0) continue;
            cumulative += valid ? weights[i] : 1;
            open--;
            int end = open == 0 ? remaining : (int) Math.round(remaining * cumulative / sum);
            int size = Math.max(min, Math.min(remaining - assigned - min * open, end - assigned));
            sizes[i] = size;
            assigned += size;
        }
        return sizes;
    }

    public static void drag(float[] output, int[] base, int index, int delta, int minimum) {
        if (base == null || output == null || output.length != base.length
                || index < 0 || index + 1 >= base.length) return;
        int total = 0;
        for (int size : base) total += size;
        if (total <= 0) return;
        int pair = base[index] + base[index + 1];
        int min = Math.max(0, Math.min(minimum, Math.min(total / base.length, pair / 2)));
        int first = Math.max(min, Math.min(pair - min, base[index] + delta));
        for (int i = 0; i < base.length; i++) {
            int size = i == index ? first : i == index + 1 ? pair - first : base[i];
            // 总权重约等于段数，保留三位小数时仍可还原到原像素（而非每帧累加误差）。
            output[i] = base.length * (float) size / total;
        }
    }
}
