import cn.aomcarfiled.data.SegmentSizing;

/** 验证真实像素几何，防止权重公式虽自洽却无法让白条跟手。 */
public class SegmentSizingCheck {
    private static int passed, failed;

    private static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (ok) passed++; else failed++;
    }

    private static int sum(int[] values) {
        int total = 0;
        for (int value : values) total += value;
        return total;
    }

    private static boolean equal(int[] actual, int... expected) {
        return java.util.Arrays.equals(actual, expected);
    }

    private static int[] dragged(int[] base, int index, int delta, float[] output) {
        SegmentSizing.drag(output, base, index, delta, 120);
        return SegmentSizing.allocate(sum(base), 120, output, base.length);
    }

    private static float[] rounded(float[] weights) {
        float[] result = weights.clone();
        for (int i = 0; i < result.length; i++) result[i] = Math.round(result[i] * 1000f) / 1000f;
        return result;
    }

    public static void main(String[] args) {
        check("默认等分", equal(SegmentSizing.allocate(1200, 120, null, 3), 400, 400, 400));
        check("非等分忠实还原", equal(SegmentSizing.allocate(1200, 120,
                new float[]{1, 1.5f, 0.5f}, 3), 400, 600, 200));
        check("不足整除时总长守恒", sum(SegmentSizing.allocate(1201, 120,
                new float[]{1, 1, 1}, 3)) == 1201);
        float[][] bad = {new float[]{1, 1}, new float[]{0, 1, 1}, new float[]{-1, 1, 1},
                new float[]{Float.NaN, 1, 1}, new float[]{1, Float.POSITIVE_INFINITY, 1}};
        for (int i = 0; i < bad.length; i++) {
            check("坏权重回等分 " + i, equal(SegmentSizing.allocate(1200, 120, bad[i], 3),
                    400, 400, 400));
        }
        check("极端首段仍为其余两段留空间", equal(SegmentSizing.allocate(1200, 120,
                new float[]{10000, 1, 1}, 3), 960, 120, 120));
        check("极端中段不侵入末段", equal(SegmentSizing.allocate(1200, 120,
                new float[]{1, 10000, 1}, 3), 120, 960, 120));
        check("极端末段不挤掉前两段", equal(SegmentSizing.allocate(1200, 120,
                new float[]{1, 1, 10000}, 3), 120, 120, 960));
        check("窄屏自适应最低段长", equal(SegmentSizing.allocate(300, 120,
                new float[]{10000, 1, 1}, 3), 100, 100, 100));
        int[] narrow = SegmentSizing.allocate(301, 120, new float[]{1, 10000, 1}, 3);
        check("窄屏余数不产生负段或丢像素", sum(narrow) == 301
                && narrow[0] >= 100 && narrow[1] >= 100 && narrow[2] >= 100);
        check("三个像素仍可分配", equal(SegmentSizing.allocate(3, 120,
                new float[]{10000, 1, 1}, 3), 1, 1, 1));

        int[][] bases = {{400, 400, 400}, {300, 500, 400}};
        for (int bi = 0; bi < bases.length; bi++) {
            int[] base = bases[bi];
            int[] original = base.clone();
            for (int index = 0; index < 2; index++) {
                for (int delta : new int[]{-40, 40}) {
                    int[] expected = base.clone();
                    expected[index] += delta;
                    expected[index + 1] -= delta;
                    float[] output = new float[3];
                    int[] actual = dragged(base, index, delta, output);
                    check("基线 " + bi + " 白条 " + index + " 位移 " + delta,
                            equal(actual, expected));
                    float weightSum = output[0] + output[1] + output[2];
                    check("权重归一与快照不变 " + bi + "/" + index + "/" + delta,
                            Math.abs(weightSum - 3f) < 0.001f
                                    && equal(base, original));
                }
                int[] left = dragged(base, index, -10000, new float[3]);
                int[] right = dragged(base, index, 10000, new float[3]);
                check("白条 " + index + " 左端点为120且不影响第三段 基线 " + bi,
                        left[index] == 120 && left[index + 1] == base[index] + base[index + 1] - 120
                                && left[2 - index * 2] == base[2 - index * 2]);
                check("白条 " + index + " 右端点为120且不影响第三段 基线 " + bi,
                        right[index + 1] == 120 && right[index] == base[index] + base[index + 1] - 120
                                && right[2 - index * 2] == base[2 - index * 2]);
                float[] stepped = new float[3];
                for (int delta = 10; delta <= 40; delta += 10) dragged(base, index, delta, stepped);
                int[] once = dragged(base, index, 40, new float[3]);
                check("分步事件使用累计位移不叠加 " + bi + "/" + index,
                        equal(SegmentSizing.allocate(sum(base), 120, stepped, 3), once));
            }
        }

        boolean roundTrip = true;
        boolean follows = true;
        int[] base = {331, 487, 431};
        for (int index = 0; index < 2; index++) {
            for (int delta = -1000; delta <= 1000; delta++) {
                float[] output = new float[3];
                int[] actual = dragged(base, index, delta, output);
                int[] restored = SegmentSizing.allocate(sum(base), 120, rounded(output), 3);
                int want = Math.max(120, Math.min(base[index] + base[index + 1] - 120,
                        base[index] + delta));
                if (Math.abs(actual[index] - want) > 1 || sum(actual) != sum(base)
                        || actual[2 - index * 2] != base[2 - index * 2]) follows = false;
                for (int i = 0; i < 3; i++) {
                    if (Math.abs(restored[i] - actual[i]) > 1) roundTrip = false;
                }
            }
        }
        check("两缝全部中间落点跟手且非相邻段不动", follows);
        check("三位小数持久化往返误差不超过1像素", roundTrip);
        System.out.println("SUMMARY segment_sizing " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }
}
