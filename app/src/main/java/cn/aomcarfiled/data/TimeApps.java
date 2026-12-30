package cn.aomcarfiled.data;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import org.json.JSONArray;

import cn.aomcarfiled.AppDrawerActivity;

/**
 * 时间大卡底端应用格子的配置（2026-11-10 用户要求）。
 *
 * 与 Dock 栏（DockStore）相互独立：格子数可调（1–4），每格可空（null，画
 * 虚线加号占位）或放一个包名。选择页复用应用页的 EXTRA_PICK 回传，请求码
 * 与 Dock 的 REQ_PICK 区分开，宿主把两路 onActivityResult 各自交给各自
 * 的 applyPick 即可，互不知晓。
 */
public final class TimeApps {
    /** 打开应用选择页的请求码（与 DockMenu.REQ_PICK 不同的独立值）。 */
    public static final int REQ_PICK = 0x0D0E;

    private static final String KEY_COUNT = "time_apps_count";
    private static final String KEY_APPS = "time_apps_json";
    private static final int MAX_COUNT = 4;

    // 性能（2026-11-18）：pkgAt 被 onDraw 每格每帧调用，原先每帧都 new JSONArray
    // 全量解析。缓存「上次解析的源串 + 结果」，源串没变就直接复用；写入口失效即可。
    private static String sCachedRaw;
    private static String[] sCachedPkgs = new String[0];

    private TimeApps() {}

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("legacy_home", Context.MODE_PRIVATE);
    }

    /** 格子数量（1–4）。 */
    public static int count(Context c) {
        return Math.max(1, Math.min(MAX_COUNT, sp(c).getInt(KEY_COUNT, 2)));
    }

    public static void setCount(Context c, int count) {
        sp(c).edit().putInt(KEY_COUNT, Math.max(1, Math.min(MAX_COUNT, count))).apply();
    }

    /** 逐格读包名；空格子返回空串（不返回 null，调用方判 isEmpty 即可）。 */
    public static String pkgAt(Context c, int index) {
        if (index < 0) return "";
        String raw = sp(c).getString(KEY_APPS, "[]");
        String[] pkgs = parsed(c, raw);
        return index < pkgs.length ? pkgs[index] : "";
    }

    /** 源串没变就复用上次解析结果，变了才 new JSONArray 全量重解。 */
    private static String[] parsed(Context c, String raw) {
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

    /** 写某一格；空串 = 清空为虚线加号占位。越界直接忽略。 */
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

    /** 打开应用选择页（选择结果走 {@link #applyPick}）。 */
    public static void openPicker(Activity a, int index, String title) {
        Intent i = new Intent(a, AppDrawerActivity.class);
        i.putExtra(AppDrawerActivity.EXTRA_PICK, true);
        i.putExtra(AppDrawerActivity.EXTRA_PICK_INDEX, index);
        i.putExtra(AppDrawerActivity.EXTRA_PICK_TITLE, title);
        a.startActivityForResult(i, REQ_PICK);
    }

    /**
     * 应用选择页回来的结果。
     *
     * @return 配置是否变了（变了宿主才需要刷新格子）。
     */
    public static boolean applyPick(Activity a, int req, int res, Intent data) {
        if (req != REQ_PICK || res != Activity.RESULT_OK || data == null) return false;
        String pkg = data.getStringExtra(AppDrawerActivity.EXTRA_PICK_PKG);
        int index = data.getIntExtra(AppDrawerActivity.EXTRA_PICK_INDEX, -1);
        if (index < 0 || index >= count(a)) return false;
        setAt(a, index, pkg);
        return true;
    }
}
