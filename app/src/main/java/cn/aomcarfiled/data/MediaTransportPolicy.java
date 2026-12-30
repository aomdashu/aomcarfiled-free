package cn.aomcarfiled.data;

/**
 * m126：一次播放控制下发失败后「接下来做什么」的纯规则。
 *
 * 背景：桌面音乐卡的 MediaControls 在 m120 已经补过兜底，但负一屏底侧音乐卡
 * 和歌词轻点仍在直接调 {@link MediaBridge#transport}，没有会话时静默失败 ——
 * 用户看到的就是「点了播放键什么也没发生」。两处各写一份兜底逻辑迟早漂移，
 * 这里把判定收成一个纯函数，由 {@code MediaWidget.transportOrLaunch} 统一执行，
 * 桌面音乐卡与负一屏音乐组件共用同一条链。
 *
 * 三条分支的语义：
 *   1. 下发成功 → 什么都不用做（不能因为 st.available 为假就越权拉起应用）；
 *   2. 有会话却下发失败（对方不给 transport controls / 会话刚死）→ 拉来源应用到前台；
 *   3. 真没有会话 → 走 m120 的「关联 → 上次来源 → 已知名单」三级兜底。
 *
 * 判定只依赖入参，不读偏好、不碰 Binder，便于离线断言。
 */
public final class MediaTransportPolicy {

    /** 控制指令已下发，调用方到此为止。 */
    public static final int HANDLED = 0;
    /** 有会话但下发失败，拉起来源应用。 */
    public static final int LAUNCH_SOURCE = 1;
    /** 没有会话，交给音乐卡的三级兜底挑选。 */
    public static final int LAUNCH_MUSIC = 2;
    /**
     * m426：什么都不做，只提示一句。
     *
     * <h4>用户需求</h4>
     *
     * 「音乐播放按钮不再跳转 app」—— 在桌面上点播放键就应该在桌面上生效，
     * 不该把用户弹出桌面掉进音乐应用里。
     *
     * <h4>为什么不是静默失败</h4>
     *
     * 完全不提示时，用户点了没反应会以为卡片卡死。给一句 Toast 说明
     * 「暂无可控制的播放器」，人知道发生了什么，也就不会再连点。
     *
     * <h4>为什么不删掉旧分支</h4>
     *
     * {@link #LAUNCH_SOURCE} / {@link #LAUNCH_MUSIC} 仍被负一屏的
     * 「关联音乐应用」入口（{@code launchAssociatedMusic}）与自检引用，
     * 那条路径是用户**主动**要打开应用，与本需求无关。只把桌面卡默认走
     * {@link #NOTIFY_ONLY}。
     */
    public static final int NOTIFY_ONLY = 3;
    /*
     * 上面这行是 NOTIFY_ONLY 的声明。放在 javadoc 之后而不是之前，
     * 是因为 javadoc 里引用了 {@link #NOTIFY_ONLY} —— 前面已有三个常量
     * 按「注释在前、声明在后」排好，这里保持同一形状。

    private MediaTransportPolicy() {}

    /**
     * @param sent      本次 transport 是否真的下发了指令
     * @param available 最近一次轮询是否拿到活跃会话
     * @param pkg       该会话的包名（可为空）
     */
    public static int fallback(boolean sent, boolean available, String pkg) {
        if (sent) return HANDLED;
        if (available && pkg != null && pkg.length() > 0) return LAUNCH_SOURCE;
        return LAUNCH_MUSIC;
    }

    /** 与 {@link #fallback} 同参，但失败时只提示、不拉起任何应用（m426）。 */
    /*
     * m645（用户「没有启动音乐时，点击播放没有反应」）：
     * 原来无论有没有会话，下发失败一律只弹一句提示 —— 没有会话时点了等于没反应。
     * 现在分两种：
     *   · 有会话（available=true）：说明播放器在但这条指令没进去 → 只提示，不要抢前台；
     *   · 没有会话：用户点播放的意思就是"开始放"，直接把音乐应用拉起来，由它自己播。
     */
    public static int fallbackStay(boolean sent, boolean available, String pkg) {
        if (sent) return HANDLED;
        return available ? NOTIFY_ONLY : LAUNCH_MUSIC;
    }
}
