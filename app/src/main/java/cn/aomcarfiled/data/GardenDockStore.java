package cn.aomcarfiled.data;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import org.json.JSONArray;


/**
 * 负一屏左下应用格子的配置（2026-11-11 用户要求：应用页按钮右边加 dock 格子，
 * 设置内调数量；2026-11-12 迁到「桌面布局 → 负一屏」并补整行开关）。
 * 数据与桌面 Dock（DockStore）、时间卡格子（TimeApps）互相独立。
 *
 * m261 用户「dock 栏应用格子数量应该相同」：**格数不再是本类私有**。
 *
 * 之前本类独占 {@code garden_dock_count}（0=关 / 1–4=格数），主页底栏用
 * {@code BottomDockStore} 自己一套 {@code bottom_dock_count}（1–5）。两处各调各的，
 * 用户在设置页看到「底部栏应用数量 4 个」和「负一屏格子数量 2 格」就是两个数，
 * 而这两处明明都是「dock 栏应用格子」——同一个概念两个真值，必然对不上。
 *
 * 现在：**格数真值只有一份**，落在 {@link BottomDockStore#count}（它们本来就是
 * 同一个「dock 栏应用格子数」）；本类只保留「负一屏这一行显不显示」这一个布尔，
 * 键从原来的 {@code garden_dock_count} 挪到 {@code garden_dock_enabled}。
 *
 * 迁移：老的 garden_dock_count>0 视为开启；=0 视为关闭。格数读统一真值，
 * 老值不再参与——因为迁移后的格数以主页那份为准（用户最新调的那个）。
 * {@code garden_dock_apps}（每格包名）保持本类私有：主页和负一屏放哪些应用
 * 本来就可以不同，用户要统一的是**数量**，不是内容。
 */
public final class GardenDockStore {
    public static final int REQUEST_PICK = 9496;

    /** m261：整行显隐的独立布尔（原 garden_dock_count 的 0/1 语义拆出来）。 */
    private static final String KEY_ENABLED = "garden_dock_enabled";
    /** m261 之前的老键，只读一次做迁移，不再写。 */
    private static final String KEY_COUNT_LEGACY = "garden_dock_count";
    private static final String KEY_APPS = "garden_dock_apps";

    // 性能（2026-11-18）：pkgAt 被负一屏 onDraw 每格每帧调用，原先每帧都 new JSONArray
    // 全量解析。缓存「上次解析的源串 + 结果」，源串没变就直接复用；写入口失效即可。
    private static String sCachedRaw;
    private static String[] sCachedPkgs = new String[0];

    /** 迁移只做一次，进程内标记，避免每帧读三个键。 */
    private static boolean sMigrated;

    private GardenDockStore() {}

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("legacy_home", Context.MODE_PRIVATE);
    }

    /**
     * 老键向新键的一次性迁移。
     *
     * 为什么放在读入口而不是 Application.onCreate：本类没有任何初始化时机，
     * 两个 Activity 都可能先到；用「新键已存在就跳过」的幂等判断，
     * 无论谁先读都只迁一次，且不需要给 Application 加一行启动逻辑。
     */
    private static void migrateIfNeeded(Context c) {
        if (sMigrated) return;
        SharedPreferences p = sp(c);
        if (!p.contains(KEY_ENABLED) && p.contains(KEY_COUNT_LEGACY)) {
            p.edit().putBoolean(KEY_ENABLED, p.getInt(KEY_COUNT_LEGACY, 0) > 0).apply();
        }
        sMigrated = true;
    }

    /** 格数：与主页底栏同一个真值（{@link BottomDockStore#count}）。 */
    public static int count(Context c) {
        return BottomDockStore.count(c);
    }

    /**
     * 改格数：直接写统一真值。
     *
     * 顺手把整行打开——用户在负一屏这边选「4 格」，意思是「我要看见 4 格」，
     * 不该因为整行恰好关着就只改数字、屏幕上什么都不出现。
     */
    public static void setCount(Context c, int count) {
        BottomDockStore.setCount(c, count);
        if (count > 0) setEnabled(c, true);
    }

    public static int maxCount() { return BottomDockStore.maxCount(); }

    /**
     * 整行开关 —— m266 起它管的是**整条底栏**，不再只是"应用格子这一行"。
     *
     * 用户「负一屏显示应用格子要能控制主页底栏开关，负一屏底栏和主页底栏是
     * 同一个底栏的不同分支」：主页底栏与负一屏底栏是同一条 Dock 的两个渲染分支
     * （同样四段、同样格数、同样功能钮），显隐本来就该是一个决定。
     * m255 的 home_dock_enabled 与 m264 的 garden_dock_bar 是同一个意思被拆成了
     * 两个键，本批合并回这一个。
     *
     * 键名保留 garden_dock_enabled：它最早存在、存量数据最多，且语义从
     * "负一屏格子行开不开"扩成"这条 dock 开不开"，是扩大不是改变。
     */
    public static boolean enabled(Context c) {
        migrateIfNeeded(c);
        return sp(c).getBoolean(KEY_ENABLED, true);
    }

    public static void setEnabled(Context c, boolean on) {
        sp(c).edit().putBoolean(KEY_ENABLED, on).apply();
    }

    /** 上次开启时用的格数（供设置页文案读），就是统一真值本身。 */
    public static int lastCount(Context c) {
        return Math.max(1, BottomDockStore.count(c));
    }

    /** 逐格读包名；空格返回空串。 */
    public static String pkgAt(Context c, int index) {
        if (index < 0) return "";
        String raw = sp(c).getString(KEY_APPS, "[]");
        String[] pkgs = parsed(raw);
        return index < pkgs.length ? pkgs[index] : "";
    }

    /** 源串没变就复用上次解析结果，变了才 new JSONArray 全量重解。 */
    private static String[] parsed(String raw) {
        if (raw.equals(sCachedRaw) && sCachedPkgs != null) return sCachedPkgs;
        String[] out;
        try {
            JSONArray arr = new JSONArray(raw);
            out = new String[arr.length()];
            for (int i = 0; i < arr.length(); i++) out[i] = arr.optString(i, "");
        } catch (Exception ignored) {
            out = new String[0];
        }
        sCachedRaw = raw;
        sCachedPkgs = out;
        return out;
    }

    public static void setAt(Context c, int index, String pkg) {
        try {
            int n = count(c);
            JSONArray arr = new JSONArray(sp(c).getString(KEY_APPS, "[]"));
            while (arr.length() < n) arr.put("");
            while (arr.length() > n && arr.length() - 1 >= index) arr.remove(arr.length() - 1);
            if (index < 0 || index >= n) return;
            arr.put(index, pkg == null ? "" : pkg);
            sp(c).edit().putString(KEY_APPS, arr.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    public static void openPicker(Activity a, int index, String title) {
        Intent pick = new Intent(a, cn.aomcarfiled.AppDrawerActivity.class);
        pick.putExtra(cn.aomcarfiled.AppDrawerActivity.EXTRA_PICK, true);
        pick.putExtra(cn.aomcarfiled.AppDrawerActivity.EXTRA_PICK_INDEX, index);
        pick.putExtra(cn.aomcarfiled.AppDrawerActivity.EXTRA_PICK_TITLE, title);
        a.startActivityForResult(pick, REQUEST_PICK);
    }

    /** 选择页回传：写入对应格子。返回是否变化。 */
    public static boolean applyPick(Activity a, int req, int res, Intent data) {
        if (req != REQUEST_PICK || res != Activity.RESULT_OK || data == null) return false;
        String pkg = data.getStringExtra(cn.aomcarfiled.AppDrawerActivity.EXTRA_PICK_PKG);
        int index = data.getIntExtra(cn.aomcarfiled.AppDrawerActivity.EXTRA_PICK_INDEX, -1);
        if (index < 0 || index >= count(a)) return false;
        setAt(a, index, pkg);
        return true;
    }
}
