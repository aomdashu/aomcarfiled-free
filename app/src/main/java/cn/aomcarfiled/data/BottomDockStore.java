package cn.aomcarfiled.data;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import org.json.JSONArray;

/**
 * 底部 Dock 栏的应用格子配置（m229 桌面底栏从 DockView 拆分出来）。
 *
 * 2026-11-25 用户要求：底部 dock 栏从原 dock（DockView 同时承担左/右/底四方位）
 * 拆出来，仿照负一屏 dock 栏（GardenDockStore + GardenDockSlots）重构；底部栏
 * 和侧边栏不能同时使用（位置二选一：底部 / 侧边左 / 侧边右 / 隐藏）。
 *
 * m261 用户「dock 栏应用格子数量应该相同」：**本类升级为「dock 栏应用格子数」的
 * 唯一真值**。负一屏 {@link GardenDockStore#count} 直接转发到这里，只保留自己的
 * 「整行显不显示」布尔。改这里，主页底栏和负一屏一起变。
 *
 * 为什么选这一份做真值而不是负一屏那份：主页底栏是用户最常看到、最常调的那个，
 * 设置页里「底部栏应用数量」排在前面；而且它的 1~5 区间比负一屏原来的 1~4 宽，
 * 原地扩容不会把老用户的值夹小。
 *
 * {@code bottom_dock_apps}（每格包名）仍是本类私有：两处放哪些应用本来就可以不同，
 * 用户要统一的是**数量**，不是内容。
 */
public final class BottomDockStore {
    /** 请求码与负一屏 dock（9496）错开，避免两个选择页回传串台。 */
    public static final int REQUEST_PICK = 9497;

    private static final String KEY_COUNT = "bottom_dock_count";
    private static final String KEY_APPS = "bottom_dock_apps";
    /**
     * m270 用户「设置内缺少底部应用栏格子开关，需要位于格子数量上面」。
     *
     * 主页底栏的应用格子此前**没有显隐开关**——只能把格数调到 0 才能让它消失，
     * 而 0 不在 1~5 的合法区间里（会被夹成 1），所以实际上根本关不掉。
     * 负一屏那边有「负一屏显示应用格子」，主页缺这一项，是为不对称。
     *
     * 用独立布尔而不是复用「0 格」：m261 在负一屏那侧踩过——用 0 表示关闭，
     * 关一次就把用户设的格数抹掉。这里从第一天就分开。
     */
    private static final String KEY_ENABLED = "bottom_dock_enabled";
    /**
     * 上限 5 / 默认 4：m261 统一格数时把负一屏原上限 4 抬到 5（跟本类对齐），
     * 负一屏那边老用户存的是 ≤4，落在新区间内不会越界；默认沿用本类原值 4，
     * 负一屏老用户首次升级后会从 2 变 4 —— 这是「数量统一」的必然结果，
     * 用户明确要的就是两处一样多。
     */
    private static final int MAX_COUNT = 5;
    private static final int DEFAULT_COUNT = 4;

    private static String sCachedRaw;
    private static String[] sCachedPkgs = new String[0];

    private BottomDockStore() {}

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("legacy_home", Context.MODE_PRIVATE);
    }

    /** 底部栏格数（0–5，0 = 隐藏，与位置选择独立，一般不用 0）。 */
    public static int count(Context c) {
        return Math.max(0, Math.min(MAX_COUNT, sp(c).getInt(KEY_COUNT, DEFAULT_COUNT)));
    }

    public static int maxCount() { return MAX_COUNT; }
    public static int defaultCount() { return DEFAULT_COUNT; }

    /** m270：底栏应用格子那一行显不显示。与格数正交（关掉不清格数）。 */
    public static boolean enabled(Context c) {
        return sp(c).getBoolean(KEY_ENABLED, true);
    }

    public static void setEnabled(Context c, boolean on) {
        sp(c).edit().putBoolean(KEY_ENABLED, on).apply();
    }

    public static void setCount(Context c, int count) {
        int n = Math.max(0, Math.min(MAX_COUNT, count));
        SharedPreferences.Editor e = sp(c).edit().putInt(KEY_COUNT, n);
        JSONArray arr = new JSONArray();
        String raw = sp(c).getString(KEY_APPS, "[]");
        try {
            JSONArray old = new JSONArray(raw);
            for (int i = 0; i < Math.min(n, old.length()); i++) arr.put(old.optString(i, ""));
        } catch (Exception ignored) {
        }
        e.putString(KEY_APPS, arr.toString()).apply();
        sCachedRaw = null;
    }

    /** 逐格读包名；空格返回空串。 */
    public static String pkgAt(Context c, int index) {
        if (index < 0) return "";
        String[] pkgs = parsed(sp(c).getString(KEY_APPS, "[]"));
        return index < pkgs.length ? pkgs[index] : "";
    }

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
            while (arr.length() > n) arr.remove(arr.length() - 1);
            if (index < 0 || index >= n) return;
            arr.put(index, pkg == null ? "" : pkg);
            sp(c).edit().putString(KEY_APPS, arr.toString()).apply();
            sCachedRaw = null;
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
