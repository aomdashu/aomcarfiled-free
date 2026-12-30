package cn.aomcarfiled.ui;

import android.view.View;
import android.view.animation.DecelerateInterpolator;
import cn.aomcarfiled.data.PageMotionPolicy;

/** 两个透明页面共用的短位移；MOVE直接更新属性，只有松手才启动补间。 */
public final class PageMotion {
    public static final int HORIZONTAL = 0, VERTICAL = 1;
    private final View content;
    private final int defaultAxis;
    private final float enterSign;
    private final float enterAlpha;
    private final Runnable finish;
    private final DecelerateInterpolator easing = new DecelerateInterpolator();
    /**
     * m437：入场专用缓动 —— 与负一屏 {@code DecelerateInterpolator(1.5f)} 对齐。
     *
     * <p>为什么不复用 {@link #easing}：那个默认 factor=1.0 的曲线同时被
     * 退出/回位/翻页收尾共用，改它会波及那些已经调好的手感。入场单独一条，
     * 只影响"页面进来"这一件事，范围最小。
     */
    private final DecelerateInterpolator enterEasing =
            new DecelerateInterpolator(cn.aomcarfiled.data.PageMotionPolicy.ENTER_DECEL);
    /**
     * m438：入场时长。默认取策略常量，可按轴向覆盖。
     *
     * <p>横向（左右滑动）统一用 260ms 配 320dp 位移，与负一屏一致；
     * 纵向（圆钮下移淡入）位移只有 0.18 屏（约 230px），配同一时长
     * 会显得偏慢 —— 所以留一个可覆盖的口子，由调用点按轴向给值。
     */
    private long entryDurationMs = PageMotionPolicy.ENTRY_DURATION_MS;

    public void setEntryDurationMs(long ms) {
        if (ms > 0) entryDurationMs = ms;
    }
    private boolean dragging, exiting;
    /** 跟手时是否随位移衰减透明度（整页跟手=true 更有层次；图标格翻页=false 更清爽跟手）。 */
    private boolean dragFade = true;
    /**
     * m58：入场改「自上方滑落 + 淡入」（下移淡入）——应用页启用：与桌面整组的
     * 下沉离场（m53 CHROME_SINK_DP）同方向，整段读作画面整体下移；负一屏
     * 不启用，保持原自下而上入场。位移量仍走 extent×0.18。
     */
    private boolean enterFromTop;

    public void setEnterFromTop(boolean on) { enterFromTop = on; }

    /**
     * m436：入场位移的**幅度覆盖**（px），0 = 沿用默认 0.18 × extent。
     *
     * <h4>为什么需要覆盖</h4>
     *
     * 0.18 屏这个比例是给纵向定的：720p 上约 130px，配 120ms 读作"轻推一下"，
     * 在纵向翻页语境里刚好。应用页的横向离场是 {@code APP_OUT_SLIDE_DP=320dp}
     * （约 560px），若入場仍走 130px，一去一回两个量级差 4 倍，
     * 回场时那 130px 只是屏幕边缘的一小段抖动，看着不像"从右边滑进来"。
     *
     * 所以横向入口用离场同量级的位移，两个方向才互逆。
     * 不给值（0）时行为与原来完全一致，负一屏/图标格翻页不受影响。
     */
    private float enterOffsetPx;

    public void setEnterOffsetPx(float px) { enterOffsetPx = px > 0f ? px : 0f; }
    private final Runnable startEntry = new Runnable() {
        @Override public void run() {
            if (exiting || dragging || !content.isAttachedToWindow()) return;
            content.animate().translationX(0).translationY(0).alpha(1)
                    .setDuration(entryDurationMs)
                    .setInterpolator(enterEasing).start();
        }
    };

    public PageMotion(View content, int axis, float enterSign, Runnable finish) {
        this(content, axis, enterSign, finish, 0.82f);
    }

    /**
     * enterAlpha = 入场起步透明度（2026-11-10 用户要求负一屏右滑进入加强淡入）：
     * 0 = 完全淡入，0.82 = 旧行为（轻微淡入、位移主导）。
     */
    public PageMotion(View content, int axis, float enterSign, Runnable finish, float enterAlpha) {
        this.content = content;
        this.defaultAxis = axis;
        this.enterSign = enterSign < 0 ? -1 : 1;
        this.enterAlpha = enterAlpha;
        this.finish = finish;
    }

    private float extent(int axis) {
        int measured = axis == HORIZONTAL ? content.getWidth() : content.getHeight();
        return Math.max(1, measured > 0 ? measured : axis == HORIZONTAL
                ? content.getResources().getDisplayMetrics().widthPixels
                : content.getResources().getDisplayMetrics().heightPixels);
    }

    public void enter() {
        cancel();
        // m58：enterFromTop 时位移取反——内容自上方 0.18 屏高处滑落到位（下移）
        // 并由 enterAlpha 起步渐显（下移淡入）；默认仍自下方上滑。
        // m436：幅度口径统一收到 PageMotionPolicy.enterOffsetPx（离线可测）
        float span = enterOffsetPx > 0f ? enterOffsetPx
                : PageMotionPolicy.enterOffsetPx(false, 0f, extent(defaultAxis));
        float offset = span * enterSign * (enterFromTop ? -1f : 1f);
        content.setTranslationX(defaultAxis == HORIZONTAL ? offset : 0);
        content.setTranslationY(defaultAxis == VERTICAL ? offset : 0);
        content.setAlpha(enterAlpha);
        content.post(startEntry);
    }

    public void drag(float dx, float dy) {
        if (exiting) return;
        if (!dragging) { cancel(); dragging = true; }
        float x = PageMotionPolicy.clamp(dx, extent(HORIZONTAL));
        float y = PageMotionPolicy.clamp(dy, extent(VERTICAL));
        content.setTranslationX(x);
        content.setTranslationY(y);
        if (dragFade) {
            content.setAlpha(PageMotionPolicy.alpha(Math.abs(x) > Math.abs(y) ? x : y,
                    extent(Math.abs(x) > Math.abs(y) ? HORIZONTAL : VERTICAL)));
        } else {
            content.setAlpha(1f);
        }
    }

    public void exit(float sign) { exit(defaultAxis, sign); }

    /**
     * 带一次性完成回调的退出（2026-11-10 翻页两段式用）：完成后先解锁
     * exiting 再跑回调，不覆盖构造时的 finish 字段。
     */
    public void exit(float sign, Runnable onFinish) {
        if (exiting) return;
        cancel();
        exiting = true;
        float limit = extent(defaultAxis), target = sign < 0 ? -limit : limit;
        float position = defaultAxis == HORIZONTAL ? content.getTranslationX() : content.getTranslationY();
        long duration = PageMotionPolicy.duration(Math.abs(target - position) / limit);
        content.animate().translationX(defaultAxis == HORIZONTAL ? target : 0)
                .translationY(defaultAxis == VERTICAL ? target : 0).alpha(0)
                .setDuration(duration).setInterpolator(easing)
                .withEndAction(new Runnable() {
                    @Override public void run() {
                        exiting = false;
                        if (onFinish != null) onFinish.run();
                    }
                }).start();
    }

    public void exit(int axis, float sign) {
        if (exiting) return;
        cancel();
        exiting = true;
        float limit = extent(axis), target = sign < 0 ? -limit : limit;
        float position = axis == HORIZONTAL ? content.getTranslationX() : content.getTranslationY();
        long duration = PageMotionPolicy.duration(Math.abs(target - position) / limit);
        content.animate().translationX(axis == HORIZONTAL ? target : 0)
                .translationY(axis == VERTICAL ? target : 0).alpha(0)
                .setDuration(duration).setInterpolator(easing)
                .withEndAction(new Runnable() {
                    @Override public void run() {
                        // 退出动画完成即解除退出态：翻页复用 exit 滑出旧页后，
                        // finish 回调里还要反向入场，不能带着 exiting 锁死后续手势。
                        exiting = false;
                        if (finish != null) finish.run();
                    }
                }).start();
    }

    /** 右滑回主页的消失效果：沿手势方向继续少量漂移并整页淡出，不再横扫出屏。 */
    public void exitFade(float sign) {
        if (exiting) return;
        cancel();
        exiting = true;
        float drift = PageMotionPolicy.exitDrift(extent(HORIZONTAL), sign);
        content.animate().translationX(content.getTranslationX() + drift).alpha(0)
                .setDuration(PageMotionPolicy.EXIT_FADE_DURATION_MS).setInterpolator(easing)
                .withEndAction(finish).start();
    }

    public void cancel() {
        content.removeCallbacks(startEntry);
        content.animate().withEndAction(null).cancel();
        dragging = false;
        // exiting 一并解除：页面级退出发起后由 closing/isFinishing 挡新手势，
        // 图标格翻页滑出（100ms）则需要允许下一次触摸立即接管。
        exiting = false;
    }

}
