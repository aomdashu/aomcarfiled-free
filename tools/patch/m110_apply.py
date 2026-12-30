# -*- coding: utf-8 -*-
"""
m110：音乐卡只保留漂飞粒子，粒子在整张音乐卡内部飞。

- 撤掉 m109 的 20 柱仿真频谱带 / 峰值帽 / LUT / attack-decay。
- 特效 View 从「底部 26dp 窄带」改为覆盖整张音乐卡；粒子坐标经
  MusicFxPolicy.inside() 映射到卡片内缩区，硬保证不越出卡片。
- 保持红线：纯 Canvas、onDraw 零分配、零依赖、单 dex、独立子 View 排帧。

幂等：整文件 put 用字节比较，锚点 patch 用「new 整体出现即跳过」，
方法级替换用 start/end 切片，new 出现即跳过。
"""
import io, os

P = r"C:/Users/AOMMASTER/Downloads/哈佛h6远峰车机/legacy_home"

POLICY = '''package cn.wayecai.leghome.data;

/**
 * 音乐播放特效的纯策略：漂飞光点的漂移、横向摆动、卡片内边界映射与启停门槛。
 *
 * m110 起只保留漂飞粒子（撤掉 m109 的 20 柱仿真频谱带与峰值帽）：粒子在整张
 * 音乐卡内部飞，不再局限于卡底 26dp 窄带。不依赖 Android，可离线断言。
 * 运行期零分配、零 sin、零 Random：初始分布与速度由构造时的整数取模给出，
 * 横摆是纯整数三角波。
 */
public final class MusicFxPolicy {

    /** 铺满整卡后 24 个太稀，略增到 28；每帧固定 56 次 drawCircle。 */
    public static final int PARTICLES = 28;
    /** 20fps：车机上比 60fps 省三倍重绘，肉眼已足够顺滑。 */
    public static final int FRAME_MS = 50;
    /** 粒子活动区相对卡片四边的内缩（dp），保证光点不贴边、不越出卡片。 */
    public static final int INSET_DP = 10;
    /** 横摆周期（帧）与单帧最大横移（归一化坐标）。 */
    public static final int SWAY_PERIOD = 40;
    public static final float SWAY_AMPLITUDE = 0.0024f;

    private MusicFxPolicy() {}

    /** 粒子双向漂飞，越界回绕到另一端；不分配、不调用 sin。 */
    public static float driftY(float y, float vy) {
        float n = y - vy;
        if (n < 0f) return n + 1f;
        if (n > 1f) return n - 1f;
        return n;
    }

    public static float driftX(float x, float vx) {
        float n = x + vx;
        if (n < 0f) return n + 1f;
        if (n > 1f) return n - 1f;
        return n;
    }

    /** 确定性三角波横摆：每个粒子相位不同，但零 sin、零 Random、零分配。 */
    public static float sway(long frame, int phase) {
        long n = (frame + (long) phase * 5L) % SWAY_PERIOD;
        if (n < 0L) n += SWAY_PERIOD;
        float half = (SWAY_PERIOD - 1) * 0.5f;
        return ((float) n - half) / half * SWAY_AMPLITUDE;
    }

    /**
     * 把 0..1 的归一化粒子坐标映射到卡片内缩 insetPx 后的可用区域。
     * 返回值恒在 [insetPx, size-insetPx]：这是「粒子只在卡片内部飞」的硬边界。
     * 尺寸不足以容纳两侧内缩时退化到卡片中心，不会出现负坐标或越界。
     */
    public static float inside(float n, float insetPx, float size) {
        if (size <= insetPx * 2f) return size * 0.5f;
        float v = n < 0f ? 0f : (n > 1f ? 1f : n);
        return insetPx + v * (size - insetPx * 2f);
    }

    /** 只有播放中、可见、有窗口焦点才排帧。 */
    public static boolean running(boolean playing, boolean shown, boolean focused) {
        return playing && shown && focused;
    }
}
'''

FXVIEW = '''package cn.wayecai.leghome.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import cn.wayecai.leghome.data.MediaBridge;
import cn.wayecai.leghome.data.MusicFxPolicy;
import cn.wayecai.leghome.ui.Ui;

/**
 * 音乐卡内部漂飞的光点（m110：只保留粒子，撤掉 m109 的 20 柱频谱带）。
 *
 * 形态参考「自闭车机桌面」com.cartech.desktop.ParticleView 的
 * float[] px/py/vx/vy/radius/alpha + dotPaint/glowPaint + drawCircle，
 * 但活动范围从卡底窄带放大到整张音乐卡：粒子坐标经 MusicFxPolicy.inside()
 * 映射到卡片内缩区域，永不越出卡片、不贴边。
 *
 * 按本工程红线：纯 Canvas、onDraw 零分配、独立子 View 自己排帧，不让特效的
 * invalidate 触发父卡的 fitTitle() 文字测量与整卡重绘。View 覆盖整卡但不消费
 * 触摸，卡片控件行照常可点。暂停 / 不可见 / 失焦立即停排帧，且暂停时不画光点。
 */
public final class MusicFxView extends View {

    private final Paint pDot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pGlow = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final float[] px = new float[MusicFxPolicy.PARTICLES];
    private final float[] py = new float[MusicFxPolicy.PARTICLES];
    private final float[] vx = new float[MusicFxPolicy.PARTICLES];
    private final float[] vy = new float[MusicFxPolicy.PARTICLES];
    private final float[] pa = new float[MusicFxPolicy.PARTICLES];
    private final float[] radPx = new float[MusicFxPolicy.PARTICLES];

    private final float insetPx;

    private final MediaBridge.Listener listener = new MediaBridge.Listener() {
        @Override public void onMediaChanged(MediaBridge.State s) {
            apply(s.playing);
        }
    };

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!MusicFxPolicy.running(playing, isShown(), hasWindowFocus())) return;
            frame++;
            advance();
            invalidate();
            postDelayed(this, MusicFxPolicy.FRAME_MS);
        }
    };

    private boolean playing;
    private long frame;

    public MusicFxView(Context c) {
        super(c);
        pDot.setStyle(Paint.Style.FILL);
        pGlow.setStyle(Paint.Style.FILL);
        insetPx = Ui.dpf(c, MusicFxPolicy.INSET_DP);
        for (int i = 0; i < MusicFxPolicy.PARTICLES; i++) {
            px[i] = ((i * 37 + 11) % 97) / 97f;
            py[i] = ((i * 53 + 29) % 89) / 89f;
            vx[i] = ((i % 5) - 2) * 0.0012f;
            // 一半上浮、一半下沉，交错漂飞比整齐上浮更像光点
            vy[i] = (i % 2 == 0 ? 1f : -1f) * (0.0035f + (i % 4) * 0.0015f);
            pa[i] = 0.18f + (i % 5) * 0.06f;
            radPx[i] = Ui.dpf(c, 1.2f + (i % 3) * 0.7f);
        }
        // 覆盖整卡也不能吃掉控件行的点击：View 默认不消费触摸，这里写明意图
        setClickable(false);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        MediaBridge.addListener(listener);
        apply(MediaBridge.state().playing);
    }

    @Override protected void onDetachedFromWindow() {
        MediaBridge.removeListener(listener);
        stop();
        super.onDetachedFromWindow();
    }

    @Override public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        if (has) apply(MediaBridge.state().playing); else stop();
    }

    @Override protected void onVisibilityChanged(View changed, int visibility) {
        super.onVisibilityChanged(changed, visibility);
        if (visibility != VISIBLE) stop();
        else apply(MediaBridge.state().playing);
    }

    private void apply(boolean on) {
        if (playing == on) return;
        playing = on;
        removeCallbacks(tick);
        if (on) postDelayed(tick, MusicFxPolicy.FRAME_MS);
        // 暂停时这一帧会把上一帧的光点清空（onDraw 里 !playing 直接返回）
        invalidate();
    }

    private void stop() {
        playing = false;
        removeCallbacks(tick);
        invalidate();
    }

    private void advance() {
        for (int i = 0; i < MusicFxPolicy.PARTICLES; i++) {
            px[i] = MusicFxPolicy.driftX(px[i],
                    vx[i] + MusicFxPolicy.sway(frame, i));
            py[i] = MusicFxPolicy.driftY(py[i], vy[i]);
        }
    }

    @Override protected void onDraw(Canvas cv) {
        if (!playing) return;
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        int accent = Ui.ACCENT;
        for (int i = 0; i < MusicFxPolicy.PARTICLES; i++) {
            float x = MusicFxPolicy.inside(px[i], insetPx, w);
            float y = MusicFxPolicy.inside(py[i], insetPx, h);
            float rad = radPx[i];
            float a = pa[i];
            pGlow.setColor(Ui.alpha(accent, a * 0.30f));
            cv.drawCircle(x, y, rad * 2.2f, pGlow);
            pDot.setColor(Ui.alpha(accent, a));
            cv.drawCircle(x, y, rad, pDot);
        }
    }
}
'''

CHECK = '''import cn.wayecai.leghome.data.MusicFxPolicy;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/** m110：音乐卡漂飞粒子的纯策略 + 「只保留粒子」源码门禁。 */
public class MusicFxCheck {
    private static int passed, failed;

    private static void ok(String name, boolean cond) {
        if (cond) { passed++; System.out.println("  ok  " + name); }
        else { failed++; System.out.println("  FAIL " + name); }
    }

    private static String src(String rel) {
        try {
            return new String(Files.readAllBytes(Paths.get(rel)), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    public static void main(String[] args) {
        ok("常量：28 光点 / 20fps / 内缩 10dp / 摆动周期 40",
                MusicFxPolicy.PARTICLES == 28 && MusicFxPolicy.FRAME_MS == 50
                        && MusicFxPolicy.INSET_DP == 10
                        && MusicFxPolicy.SWAY_PERIOD == 40);

        String policy = src("app/src/main/java/cn/wayecai/leghome/data/MusicFxPolicy.java");
        ok("策略类已撤掉频谱带常量与死代码",
                policy.length() > 0 && !policy.contains("BANDS")
                        && !policy.contains("ATTACK") && !policy.contains("LUT")
                        && !policy.contains("targetBand"));

        String view = src("app/src/main/java/cn/wayecai/leghome/widget/MusicFxView.java");
        ok("绘制层只剩 drawCircle（无频谱柱 / 峰值帽 / RectF）",
                view.length() > 0 && view.contains("drawCircle")
                        && !view.contains("drawRoundRect")
                        && !view.contains("RectF") && !view.contains("targetBand")
                        && !view.contains("pBand"));

        String card = src("app/src/main/java/cn/wayecai/leghome/card/MediaCard.java");
        ok("特效 View 覆盖整卡（不再是 26dp 底部窄带）",
                card.length() > 0 && !card.contains("Ui.dp(c, 26)")
                        && !card.contains("Gravity.BOTTOM")
                        && card.contains("LayoutParams.MATCH_PARENT"));

        ok("卡内映射端点：0→inset，1→size-inset",
                MusicFxPolicy.inside(0f, 10f, 400f) == 10f
                        && MusicFxPolicy.inside(1f, 10f, 400f) == 390f);
        ok("卡内映射中点", MusicFxPolicy.inside(0.5f, 10f, 400f) == 200f);
        ok("卡内映射越界夹取", MusicFxPolicy.inside(-3f, 10f, 400f) == 10f
                && MusicFxPolicy.inside(9f, 10f, 400f) == 390f);

        boolean inCard = true;
        for (int k = -30; k <= 130; k++) {
            float v = MusicFxPolicy.inside(k / 100f, 10f, 400f);
            if (v < 10f || v > 390f) inCard = false;
        }
        ok("归一化全区间扫描恒在卡内", inCard);
        ok("小卡退化到卡片中心", MusicFxPolicy.inside(0.5f, 10f, 12f) == 6f
                && MusicFxPolicy.inside(0f, 10f, 12f) == 6f);

        boolean bounded = true, phased = false;
        float amp = MusicFxPolicy.SWAY_AMPLITUDE;
        for (long f = -100L; f <= 100L; f++) {
            for (int p = 0; p < MusicFxPolicy.PARTICLES; p++) {
                float v = MusicFxPolicy.sway(f, p);
                if (v < -amp - 0.000001f || v > amp + 0.000001f) bounded = false;
            }
        }
        phased = MusicFxPolicy.sway(0L, 0) != MusicFxPolicy.sway(0L, 1);
        ok("横摆确定性有界（零 sin / 零 Random）", bounded);
        ok("不同粒子相位不同", phased);
        ok("横摆按周期回绕且负帧号安全",
                MusicFxPolicy.sway(0L, 0) == MusicFxPolicy.sway(40L, 0)
                        && MusicFxPolicy.sway(-70L, 0) == MusicFxPolicy.sway(10L, 0));

        ok("双向漂飞上浮越界回绕",
                MusicFxPolicy.driftY(0.002f, 0.006f) > 0.99f);
        ok("双向漂飞下沉越界回绕",
                MusicFxPolicy.driftY(0.998f, -0.006f) < 0.01f);
        ok("横移越界回绕", MusicFxPolicy.driftX(0.998f, 0.006f) < 0.01f);
        ok("区间内不跳变",
                Math.abs(MusicFxPolicy.driftY(0.5f, 0.006f) - 0.494f) < 0.0001f
                        && Math.abs(MusicFxPolicy.driftX(0.5f, 0.002f) - 0.502f) < 0.0001f);

        ok("三重启停门槛", MusicFxPolicy.running(true, true, true)
                && !MusicFxPolicy.running(true, false, true)
                && !MusicFxPolicy.running(true, true, false)
                && !MusicFxPolicy.running(false, true, true));

        System.out.println("SUMMARY musicfx " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }
}
'''

SELF_NEW = '''    /** m110：音乐卡漂飞粒子的整卡边界、摆动与启停门槛。 */
    private void checkMusicFx() {
        group("音乐播放特效 · 卡内漂飞粒子");

        boolean c1 = cn.wayecai.leghome.data.MusicFxPolicy.PARTICLES == 28
                && cn.wayecai.leghome.data.MusicFxPolicy.FRAME_MS == 50
                && cn.wayecai.leghome.data.MusicFxPolicy.INSET_DP == 10;
        ok("28 光点 / 20fps / 内缩 10dp", "粒子铺满整卡而非底部窄带", c1, null);

        boolean c2 = cn.wayecai.leghome.data.MusicFxPolicy.inside(0f, 10f, 400f) == 10f
                && cn.wayecai.leghome.data.MusicFxPolicy.inside(1f, 10f, 400f) == 390f
                && cn.wayecai.leghome.data.MusicFxPolicy.inside(0.5f, 10f, 400f) == 200f;
        ok("粒子坐标映射端点与中点", "归一化 → 卡片内缩区", c2, null);

        boolean c3 = true;
        for (int k = -30; k <= 130; k++) {
            float v = cn.wayecai.leghome.data.MusicFxPolicy.inside(k / 100f, 10f, 400f);
            if (v < 10f || v > 390f) c3 = false;
        }
        c3 = c3 && cn.wayecai.leghome.data.MusicFxPolicy.inside(0.5f, 10f, 12f) == 6f;
        ok("粒子永不越出卡片 / 小卡退化到中心", "inside 硬边界", c3, null);

        float amp = cn.wayecai.leghome.data.MusicFxPolicy.SWAY_AMPLITUDE;
        boolean c4 = Math.abs(cn.wayecai.leghome.data.MusicFxPolicy.sway(0L, 0)) <= amp
                && cn.wayecai.leghome.data.MusicFxPolicy.sway(0L, 0)
                        != cn.wayecai.leghome.data.MusicFxPolicy.sway(10L, 0)
                && cn.wayecai.leghome.data.MusicFxPolicy.sway(0L, 0)
                        == cn.wayecai.leghome.data.MusicFxPolicy.sway(40L, 0)
                && cn.wayecai.leghome.data.MusicFxPolicy.sway(-70L, 0)
                        == cn.wayecai.leghome.data.MusicFxPolicy.sway(10L, 0);
        ok("横摆确定性有界且按周期回绕", "零 sin / 零 Random", c4, null);

        boolean c5 = cn.wayecai.leghome.data.MusicFxPolicy.driftY(0.002f, 0.006f) > 0.99f
                && cn.wayecai.leghome.data.MusicFxPolicy.driftY(0.998f, -0.006f) < 0.01f
                && Math.abs(cn.wayecai.leghome.data.MusicFxPolicy.driftX(0.5f, 0.002f)
                        - 0.502f) < 0.0001f;
        ok("双向漂飞越界回绕", "一半上浮一半下沉", c5, null);

        boolean c6 = cn.wayecai.leghome.data.MusicFxPolicy.running(true, true, true)
                && !cn.wayecai.leghome.data.MusicFxPolicy.running(true, false, true)
                && !cn.wayecai.leghome.data.MusicFxPolicy.running(true, true, false)
                && !cn.wayecai.leghome.data.MusicFxPolicy.running(false, true, true);
        ok("三重启停门槛", "暂停/不可见/失焦即停排帧", c6, null);
    }

'''


def put(rel, text):
    p = P + "/" + rel
    b = text.encode("utf-8")
    if os.path.exists(p) and io.open(p, "rb").read() == b:
        print("SKIP  ", rel)
        return 0
    os.makedirs(os.path.dirname(p), exist_ok=True)
    io.open(p, "wb").write(b)
    print("WRITE ", rel, len(b), "B")
    return 1


def _read(rel):
    p = P + "/" + rel
    raw = io.open(p, "rb").read()
    crlf = raw.count(b"\r\n")
    bare = raw.count(b"\n") - crlf
    nl = "\r\n" if crlf > bare else "\n"
    bom = raw[:3] == b"\xef\xbb\xbf"
    return p, raw, nl, bom, raw.decode("utf-8-sig")


def patch(rel, old_lf, new_lf):
    p, raw, nl, bom, s = _read(rel)
    old = old_lf.replace("\n", nl)
    new = new_lf.replace("\n", nl)
    if new in s:
        print("SKIP  ", rel, "(already patched)")
        return 0
    n = s.count(old)
    if n != 1:
        raise SystemExit("anchor count %d in %s: %r" % (n, rel, old[:70]))
    s2 = s.replace(old, new, 1)
    io.open(p, "wb").write((b"\xef\xbb\xbf" if bom else b"") + s2.encode("utf-8"))
    print("PATCH ", rel)
    return 1


def slice_patch(rel, start_lf, end_lf, new_lf):
    """替换 [start, end) 区间；new_lf 不含 end marker（end 自动保留）。"""
    p, raw, nl, bom, s = _read(rel)
    lf = s.replace("\r\n", "\n")
    start, end, new = start_lf, end_lf, new_lf
    if new in lf:
        print("SKIP  ", rel, "(slice already patched)")
        return 0
    i = lf.find(start)
    j = lf.find(end, i + len(start)) if i >= 0 else -1
    if i < 0 or j < 0:
        raise SystemExit("slice anchor missing in %s: i=%d j=%d" % (rel, i, j))
    s2 = lf[:i] + new + lf[j:]
    if nl == "\r\n":
        s2 = s2.replace("\n", "\r\n")
    io.open(p, "wb").write((b"\xef\xbb\xbf" if bom else b"") + s2.encode("utf-8"))
    print("SLICE ", rel)
    return 1


total = 0
total += put("app/src/main/java/cn/wayecai/leghome/data/MusicFxPolicy.java", POLICY)
total += put("app/src/main/java/cn/wayecai/leghome/widget/MusicFxView.java", FXVIEW)
total += put("tools/checks/MusicFxCheck.java", CHECK)

CARD = "app/src/main/java/cn/wayecai/leghome/card/MediaCard.java"
total += patch(CARD,
    """        // m109：频谱带 + 漂飞粒子独立叠在 FrameLayout 上，不进 col 的三段权重；
        // 它只有 26dp 高且自己排帧，脏区不会卷进父卡的文字测量与封面重绘。
        // 底部让开 42dp 的控件行，紧凑档在 applySegments 里整块隐藏。
        fx = new MusicFxView(c);
        android.widget.FrameLayout.LayoutParams flp =
                new android.widget.FrameLayout.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(c, 26));
        flp.gravity = android.view.Gravity.BOTTOM;
        flp.bottomMargin = Ui.dp(c, 42);
        addView(fx, flp);
""",
    """        // m110：只保留漂飞粒子，范围从底部 26dp 窄带放大到整张音乐卡。
        // 仍独立叠在 FrameLayout 上、不进 col 的三段权重；粒子坐标由
        // MusicFxPolicy.inside() 内缩到卡片内部，View 不消费触摸，控件行照常可点。
        // 紧凑档在 applySegments 里整块隐藏。
        fx = new MusicFxView(c);
        android.widget.FrameLayout.LayoutParams flp =
                new android.widget.FrameLayout.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT);
        addView(fx, flp);
""")

SELF = "app/src/main/java/cn/wayecai/leghome/SelfCheckActivity.java"
total += slice_patch(SELF,
    "    /** m109：音乐卡频谱带 + 漂飞粒子的纯策略常量与边界。 */\n",
    "    private void checkMotionPolicies() {\n",
    SELF_NEW)

total += patch("app/build.gradle",
    "        versionCode 101\n        versionName \"0.4.0-m109\"\n",
    "        versionCode 102\n        versionName \"0.4.0-m110\"\n")

print("APPLIED", total)
