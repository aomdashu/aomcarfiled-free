package cn.aomcarfiled.data;

/**
 * 没有会话时「点播放键该打开谁」的挑选规则（m120）。
 *
 * 背景：卡片在「未在播放」状态下点播放此前是**彻底没反应** ——
 * {@code MediaBridge.transport()} 没有 controller 只能返回 false，
 * 而兜底只认 `Prefs.musicPackage`，用户没设关联这条链就断在半路
 * （`MediaWidget` 里那条 {@code com.android.music} 兜底在车机上基本不存在该包）。
 *
 * 这里把「打开谁」做成纯函数，三条优先级：
 *   1. 关联应用 —— 用户显式选过，永远第一（在调用方判，本类不参与）；
 *   2. 上次真正在播的来源 —— 用户上次听谁，这次大概率还听谁；
 *   3. 已知车机音乐应用的安装顺序 —— 见 {@link #KNOWN}。
 *
 * 不扫全机的 {@code ACTION_VIEW audio/*}：车机 ROM 上解析出的常常是
 * 文件管理器或视频应用，扫出来反而点开错的东西。白名单短、可断言，
 * 用户装的车机版音乐若不在名单里，走「关联应用」一条即可。
 */
public final class MusicLaunchPolicy {

    /** 已知车机音乐应用（顺序即优先级，只取第一个已装的）。 */
    public static final String[] KNOWN = {
            "cn.kuwo.kwmusiccar",          // 酷我音乐车机版
            "com.netease.cloudmusic.iot",  // 网易云音乐车机版
            "com.tencent.qqmusiccar",      // QQ 音乐车机版
            "com.kugou.android.auto",      // 酷狗音乐车机版
            "com.android.music"            // 系统音乐（部分 ROM 自带）
    };

    /** 挑「上次播放来源」。 */
    public static final int LAST = -1;
    /** 一个都没有。 */
    public static final int NONE = -2;

    private MusicLaunchPolicy() {}

    /**
     * 返回 {@link #LAST}、{@link #NONE}，或 {@link #KNOWN} 的下标。
     *
     * @param lastOk  上次播放来源是否还装着（装了才算数，卸载后不该挡住名单）
     * @param knownOk 与 {@link #KNOWN} 等长的「是否已装」标记
     */
    public static int choose(boolean lastOk, boolean[] knownOk) {
        if (lastOk) return LAST;
        if (knownOk != null) {
            int n = Math.min(knownOk.length, KNOWN.length);
            for (int i = 0; i < n; i++) {
                if (knownOk[i]) return i;
            }
        }
        return NONE;
    }

    /** 下标 → 包名；{@link #LAST}/{@link #NONE} 返回空串（由调用方处理上次来源）。 */
    public static String packageAt(int at) {
        return at >= 0 && at < KNOWN.length ? KNOWN[at] : "";
    }
}
