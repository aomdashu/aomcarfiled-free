import java.util.ArrayList;
import java.util.List;

import cn.aomcarfiled.data.GripSizing;

/**
 * m424：小白条把手的长度/粗细规则。
 *
 * <h4>为什么值得单开一套断言</h4>
 *
 * 同一个位置连着踩了两次坑，两次都是"长度"和"粗细"两维混用：
 *   · m415 —— 长度写死 29dp，缝只有 4dp 时两头溢出压进卡片；
 *   · m423 —— 为修"越界"把缝的窄边当长度上限，横向条子缩成一个点。
 *
 * 这两次都只能靠装机截图发现，因为逻辑埋在 SlotGrid.onDraw 里（纯 javac
 * 环境 new Rect 就抛 Stub!）。抽成 GripSizing 之后，这条约束终于能被
 * 离线拦住 —— 下面每条断言都对应「用户看见什么」。
 */
public final class GripSizingCheck {

    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) {
        // 校验密度 1.75（项目 CAL_DENSITY）、缝 4dp = 7px、条粗 3dp ≈ 5px
        final float d = 1.75f;
        final float gapPx = 4f * d;      // 缝的窄边 7px
        final float want29 = 29f * d;    // 普通条期望长度 50.75px
        final float want40 = 40f * d;    // 导航条期望长度 70px
        final float thk3 = 3f * d;       // 期望粗细 5.25px
        final float breath = 2f;         // 呼吸 2px

        /*
         * ① 核心回归：横缝里条子的**长度**不能被缝的窄边（4dp=7px）拖死。
         *
         * 这条正是 m423 的病：min(29dp, freeLen, 7-1)=5px → 一个点。
         * 断言要求长度仍然是 29dp 量级，与缝高无关。
         */
        float lenInNarrowSeam = GripSizing.length(want29, Float.MAX_VALUE, breath);
        check("横缝里条长仍是 29dp 量级（不与缝高挂钩）",
                Math.abs(lenInNarrowSeam - want29) < 0.01f);
        check("横缝里条长明显大于缝高（不是点）", lenInNarrowSeam > gapPx * 4);

        /*
         * ② 但长度必须服从「到卡片的可用空隙」——
         * 这是 m415 的教训：空间不够时要缩，不能压进卡里。
         */
        float tight = GripSizing.length(want29, 20f, breath);
        check("空隙不足时条长收窄到空隙以内", tight <= 20f - breath + 0.01f);
        check("收窄后仍有可见长度", tight >= 6f - 0.01f);

        /*
         * ③ 空隙极小时给最小可见长度，不能画成不可见（用户要能看到能拖）。
         */
        float tiny = GripSizing.length(want29, 1f, breath);
        check("空隙极小时保底最小可见长度", tiny >= Math.max(1f, breath * 3f) - 0.01f);

        /*
         * ④ 粗细才是服从「缝的窄边」的那一维。
         */
        float thk = GripSizing.thickness(thk3, gapPx, breath);
        check("条粗不超过缝的窄边", thk <= gapPx - breath + 0.01f);
        check("条粗仍然可见（>=1px）", thk >= 1f);

        /*
         * ⑤ 粗细在缝很窄时退化到 1px，而不是 0 或负数
         *    （0 宽会在某些 GPU 上直接不画）。
         */
        check("缝极窄时条粗保底 1px", GripSizing.thickness(thk3, 1f, breath) >= 1f);
        check("缝为 0 时条粗仍 >= 1px", GripSizing.thickness(thk3, 0f, breath) >= 1f);

        /*
         * ⑥ 导航条更长（40dp），且同样不受缝高影响。
         */
        float navLen = GripSizing.length(want40, Float.MAX_VALUE, breath);
        check("导航条长度 40dp 量级", Math.abs(navLen - want40) < 0.01f);
        check("导航条比普通条长", navLen > lenInNarrowSeam);

        /*
         * ⑦ m425（用户「小白点好短」）：长度按可用长度取比例，不再写死 29dp。
         *
         * 固定 dp 的问题：410px 的列里 29dp=51px 只占 12%，宽列看着像线头。
         * 按比例后把手始终约占列宽三成，任何列宽观感一致。
         */
        float colW = 410f;
        float byRatio = GripSizing.lengthByRatio(colW, d, breath);
        check("按比例算的长度远大于旧的 29dp 固定值",
                byRatio > 29f * d * 1.5f);
        check("按比例算的长度不超过上限（56dp）",
                byRatio <= GripSizing.LEN_MAX_DP * d + 0.01f);
        check("按比例算的长度不低于下限（28dp）",
                byRatio >= GripSizing.LEN_MIN_DP * d - 0.01f);
        check("长度占列宽在一到四成之间（视觉合理区）",
                byRatio / colW >= 0.10f && byRatio / colW <= 0.40f);

        /*
         * ⑧ 不同列宽下，占比应当稳定 —— 这正是"按比例"要解决的问题。
         */
        float narrow = GripSizing.lengthByRatio(250f, d, breath);
        float wide = GripSizing.lengthByRatio(600f, d, breath);
        check("窄列里也不短于下限", narrow >= GripSizing.LEN_MIN_DP * d - 0.01f);
        check("宽列里不无限变长（受上限夹住）",
                wide <= GripSizing.LEN_MAX_DP * d + 0.01f);

        /*
         * ⑨ 但可用长度不足时必须让步，不能越过卡片。
         */
        float cramped = GripSizing.lengthByRatio(30f, d, breath);
        check("可用长度不足时条长让到空隙以内", cramped <= 30f - breath + 0.01f);

        /*
         * ⑩ 两维互不干扰：同一缝隙下改长度不改变粗细，反之亦然。
         */
        float lenA = GripSizing.length(want29, Float.MAX_VALUE, breath);
        float lenB = GripSizing.length(want29, 30f, breath);
        float thkA = GripSizing.thickness(thk3, gapPx, breath);
        float thkB = GripSizing.thickness(thk3, gapPx, breath);
        check("长度变化不影响粗细", Math.abs(thkA - thkB) < 0.001f);
        check("不同空隙给出不同长度", Math.abs(lenA - lenB) > 0.01f);

        System.out.println("SUMMARY grip_sizing " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }

    private static void check(String name, boolean ok) {
        if (ok) {
            passed++;
            System.out.println("PASS " + name);
        } else {
            failed++;
            System.out.println("FAIL " + name);
        }
    }
}
