package cn.aomcarfiled.data;

/**
 * m111：音乐卡「关联应用」与会话挑选的判据（纯 Java，可离线断言）。
 *
 * 用户报的问题：设置里把音乐卡关联成酷我，桌面卡却仍在显示/控制网易云。
 * 根因是关联值此前只用于「点卡片打开哪个 App」，MediaBridge 挑会话时
 * 只看「源锁定 → 正在播放优先 → 枚举序最后一个」，关联从未参与。
 *
 * 这里把口径定死成三条，运行期零分配：
 *   1) 关联有效且该应用有会话 —— 只认它，哪怕它在暂停、别家正在播；
 *   2) 关联有效但当前没有会话 —— 不回落（卡片显示「未在播放」，点卡片去拉起它）；
 *   3) 没关联 / 关联的应用已卸载 —— 走自动挑选，保持桌面原来的行为。
 *
 * 第 3 条为什么把「已卸载」也算进来：否则用户卸掉那个播放器之后，卡片会
 * 永远停在「未在播放」，且没有任何提示能让他意识到是关联在挡路。
 */
public final class MediaSourcePolicy {

    /** 自动挑选：正在播的优先，都不播时取枚举序第一个（与历史口径一致）。 */
    public static final int AUTO = -1;
    /** 已关联、应用也装着，但当前没有活跃会话：不回落。 */
    public static final int NO_SESSION = -2;

    private MediaSourcePolicy() {}

    /** 关联值归一：两侧空白不算有效关联（设置页可能回传带空格的包名）。 */
    public static String normalize(String bound) {
        return bound == null ? "" : bound.trim();
    }

    /**
     * 按关联挑会话下标。
     *
     * @param bound     设置里保存的关联包名
     * @param pkgs      当前枚举到的会话包名
     * @param installed 关联包是否仍安装
     * @return &gt;=0 命中下标；{@link #NO_SESSION} 不回落；{@link #AUTO} 按未关联处理
     */
    public static int boundIndex(String bound, String[] pkgs, boolean installed) {
        String b = normalize(bound);
        if (b.length() == 0 || !installed) return AUTO;
        if (pkgs != null) {
            // 包名唯一，倒序遍历只是让「同一包多个会话」时取最后注册的那个
            for (int i = pkgs.length - 1; i >= 0; i--) {
                if (b.equals(pkgs[i])) return i;
            }
        }
        return NO_SESSION;
    }

    /**
     * 自动挑选：有正在播的取其中最后一个，都不播时取枚举序第一个。
     *
     * 与迁移前的 pick() 逐行等价（best 初值 null，首个会话先占位，之后只被
     * 「正在播」覆盖），抽出来只是为了能离线断言 —— 别按「最后一个」去理解。
     */
    public static int autoIndex(boolean[] playing) {
        if (playing == null || playing.length == 0) return -1;
        int best = -1;
        for (int i = 0; i < playing.length; i++) {
            if (best == -1 || playing[i]) best = i;
        }
        return best;
    }

    /** 是否应该把「未在播放」解释成「关联的应用没启动」，而不是「真的没有会话」。 */
    public static boolean waitingForBound(int boundResult) {
        return boundResult == NO_SESSION;
    }
}
