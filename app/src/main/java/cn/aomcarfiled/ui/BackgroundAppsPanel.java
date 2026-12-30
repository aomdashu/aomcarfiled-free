package cn.aomcarfiled.ui;

import android.app.ActivityManager;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import cn.aomcarfiled.compat.Overlay;

/**
 * 后台应用管理浮层（m254）：三键条第三键「最近任务」的替代。
 *
 * 为什么不用系统最近任务：车机 ROM 普遍裁掉了 GLOBAL_ACTION_RECENTS，点了只弹
 * 「这台设备没有系统最近任务」，等于废键。用户真正想要的是「看看后台还开着什么，
 * 顺手关掉」——所以换成自己管理的列表：列出正在运行的用户应用，点一项就
 * killBackgroundProcesses 关掉它，另有「一键清理」。
 *
 * 为什么是 overlay 而不是 Activity：触发源是悬浮三键条，用户正停在第三方应用里。
 * 起一个自己的 Activity 会把桌面顶到前台，关完应用还得手动退回原应用；用
 * WindowManager overlay 盖在当前应用之上，关完点 × 就回到原处，不打断操作。
 * 载体权限与三键条同源（Overlay.canDraw），不会额外要权限。
 *
 * 内存：列表用框架 ListView + ViewHolder，图标直接取 ApplicationInfo.loadIcon
 * 由系统缓存，不自建图集、不解码大图——2G 车机上这是底线。
 */
public final class BackgroundAppsPanel {

    private static BackgroundAppsPanel instance;

    private final Context ctx;
    private final WindowManager wm;
    private final List<AppInfo> apps = new ArrayList<>();
    private View root;
    private WindowManager.LayoutParams lp;
    private ListView list;
    private AppAdapter adapter;
    private boolean attached;

    private static final class AppInfo {
        String pkg;
        CharSequence label;
        Drawable icon;
    }

    private BackgroundAppsPanel(Context c) {
        this.ctx = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        this.wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
    }

    /** 三键条调这里；面板期间收起三键条，关掉面板再放回去。 */
    public static void show(Context c) {
        if (c == null) return;
        if (instance == null) instance = new BackgroundAppsPanel(c);
        instance.attach();
    }

    public static void dismiss() {
        if (instance != null) instance.detach();
    }

    private int dp(float v) {
        return Ui.dp(ctx, v);
    }

    private void attach() {
        if (attached) {
            load();
            return;
        }
        if (!Overlay.canDraw(ctx) || wm == null) {
            Toast.makeText(ctx, "需要「显示在其他应用上层」权限才能打开后台管理",
                    Toast.LENGTH_LONG).show();
            return;
        }
        root = buildView();
        int type = Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        int dmW = ctx.getResources().getDisplayMetrics().widthPixels;
        int dmH = ctx.getResources().getDisplayMetrics().heightPixels;
        int w = Math.min(dp(600), dmW - dp(48));
        int h = Math.min(dp(720), dmH - dp(120));
        lp = new WindowManager.LayoutParams(w, h, type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.CENTER;
        lp.x = 0;
        lp.y = 0;
        try {
            wm.addView(root, lp);
            attached = true;
            // 面板盖住三键条时把它收起来，免得两块 overlay 叠在一起。
            FloatingStrip.get(ctx).hide();
            load();
        } catch (Throwable t) {
            attached = false;
            root = null;
            Toast.makeText(ctx, "后台管理浮层打开失败", Toast.LENGTH_SHORT).show();
        }
    }

    private void detach() {
        if (!attached) return;
        try {
            wm.removeView(root);
        } catch (Throwable ignore) {
        }
        attached = false;
        root = null;
        // 触发场景一定是停在第三方应用，关掉面板就把三键条放回去。
        FloatingStrip.get(ctx).show();
    }

    private View buildView() {
        LinearLayout panel = new LinearLayout(ctx);
        panel.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        panel.setPadding(pad, pad, pad, pad);
        GradientDrawable bg = Ui.rounded(Ui.CARD_HI, Ui.dpf(ctx, 16));
        bg.setStroke(Ui.dp(ctx, 1), Ui.EDGE);
        panel.setBackground(bg);
        panel.setClickable(true);

        // 标题行：左标题，右关闭
        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(ctx);
        title.setText("后台应用");
        title.setTextColor(Ui.TEXT);
        title.setTextSize(17);
        title.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(title);
        TextView close = new TextView(ctx);
        close.setText("✕ 关闭");
        close.setTextColor(Ui.ACCENT);
        close.setTextSize(14);
        close.setPadding(dp(10), dp(4), dp(4), dp(4));
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dismiss(); }
        });
        head.addView(close);
        panel.addView(head);

        TextView hint = new TextView(ctx);
        hint.setText("点一项关闭它的后台进程；系统会保留前台与关键进程");
        hint.setTextColor(Ui.TEXT_DIM);
        hint.setTextSize(12);
        hint.setPadding(0, dp(4), 0, dp(10));
        panel.addView(hint);

        clearAllBtn = new TextView(ctx);
        clearAllBtn.setText("一键清理全部后台应用");
        clearAllBtn.setTextColor(Ui.ACCENT);
        clearAllBtn.setTextSize(14);
        GradientDrawable pill = Ui.rounded(Ui.CARD, Ui.dpf(ctx, 8));
        pill.setStroke(Ui.dp(ctx, 1), Ui.ACCENT);
        clearAllBtn.setBackground(pill);
        clearAllBtn.setGravity(Gravity.CENTER);
        clearAllBtn.setPadding(dp(10), dp(9), dp(10), dp(9));
        clearAllBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { killAll(); }
        });
        panel.addView(clearAllBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        list = new ListView(ctx);
        list.setDividerHeight(Ui.dp(ctx, 1));
        adapter = new AppAdapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                if (pos < 0 || pos >= apps.size()) return;
                killOne(apps.get(pos).pkg, apps.get(pos).label);
                apps.remove(pos);
                adapter.notifyDataSetChanged();
            }
        });
        list.setEmptyView(emptyView(panel));
        panel.addView(list, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return panel;
    }

    /** 空态占住列表区，ListView 的 setEmptyView 才会生效。 */
    private View emptyView(LinearLayout parent) {
        TextView t = new TextView(ctx);
        t.setText("没有可关闭的后台应用");
        t.setTextColor(Ui.TEXT_DIM);
        t.setTextSize(13);
        t.setGravity(Gravity.CENTER);
        parent.addView(t, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return t;
    }

    /** 关键进程白名单：杀掉它们会黑屏或让守护打架，与 HomeMenu.killBackgrounds 同源。 */
    private Set<String> keepPackages() {
        return new HashSet<String>(Arrays.asList(
                ctx.getPackageName(), "android", "com.android.systemui",
                "com.mcar.auto", "com.yftech.launcher", "com.android.launcher3"));
    }

    private void load() {
        apps.clear();
        PackageManager pm = ctx.getPackageManager();
        ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
        Set<String> running = new LinkedHashSet<String>();
        try {
            List<ActivityManager.RunningAppProcessInfo> ps = am.getRunningAppProcesses();
            if (ps != null) {
                for (ActivityManager.RunningAppProcessInfo p : ps) {
                    if (p != null && p.pkgList != null) {
                        for (String s : p.pkgList) running.add(s);
                    }
                }
            }
        } catch (Throwable ignore) {
        }
        Set<String> keep = keepPackages();
        fillApps(pm, running, keep);
        /*
         * m254 实测：Android 5.1+ 普通应用读不到别人的进程表，getRunningAppProcesses()
         * 只返回自己（已在 keep 白名单里被过滤），apps 就是空的。
         * 所以回退判据必须看「过滤后的 apps」，不能看 running 是否为空——
         * 后者含自身进程永远非空，会让面板永远是空白，第三键又成了废键。
         * 回退到已安装的用户应用（第三方），虽不精确但能达成分批关闭的意图。
         */
        if (apps.isEmpty()) {
            Set<String> installed = new LinkedHashSet<String>();
            try {
                List<PackageInfo> pis = pm.getInstalledPackages(0);
                if (pis != null) {
                    for (PackageInfo pi : pis) {
                        if (pi.applicationInfo != null
                                && (pi.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) == 0) {
                            installed.add(pi.packageName);
                        }
                    }
                }
            } catch (Throwable ignore) {
            }
            fillApps(pm, installed, keep);
        }
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    /** 把一组包名转成可显示、可关闭的条目；白名单内的跳过。 */
    private void fillApps(PackageManager pm, Set<String> pkgs, Set<String> keep) {
        for (String pkg : pkgs) {
            if (pkg == null || keep.contains(pkg)) continue;
            try {
                ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                AppInfo info = new AppInfo();
                info.pkg = pkg;
                info.label = ai.loadLabel(pm);
                info.icon = ai.loadIcon(pm);
                apps.add(info);
            } catch (Throwable ignore) {
            }
        }
    }

    /**
     * m509：真正关掉一个应用。
     *
     * 根因：killBackgroundProcesses 是普通权限，Android 5.0+ 对第三方、尤其当前前台
     * 应用直接被系统忽略——面板恰恰停在第三方应用前台时打开，所以点"关闭"从来没真关掉。
     * 目标车机有 root，走 `am force-stop <pkg>` 才能结束前台应用进程；无 root 的设备
     * （模拟器/普通手机）回落到 killBackgroundProcesses，并如实提示，不假装关成功。
     *
     * 命令拼装用 StripPolicy.forceStopCommand 校验包名（拒 shell 元字符），不手拼。
     * @return 是否强关成功（root 执行成功）
     */
    private boolean forceStop(String pkg) {
        String cmd = cn.aomcarfiled.data.StripPolicy.forceStopCommand(pkg);
        if (cmd == null) return false;
        /*
         * m703：改走 {@link cn.aomcarfiled.data.SuExec}（3 秒超时 + 双流 drain）。
         *
         * 原来这里是 `Runtime.exec("su"…).waitFor()`：su 弹授权框时永等，
         * 而调用方 killAll 就在点击回调（主线程）里循环调用它 —— 点一次
         * 「一键清理」界面直接冻住到 ANR。现在超时即 destroy 并返回 false，
         * 走下面的 killBackgroundProcesses 兜底，UI 最多卡 3 秒且不会无限等。
         */
        // root removed in free edition
        // 无 root / root 执行失败：保留旧语义，尽力请求系统回收。
        ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
        try {
            am.killBackgroundProcesses(pkg);
        } catch (Throwable ignore) {
        }
        return false;
    }

    private void killOne(String pkg, CharSequence label) {
        boolean forced = forceStop(pkg);
        Toast.makeText(ctx, forced ? "已关闭 " + label
                : "仅已请求关闭 " + label + "（前台应用需在应用内退出）",
                Toast.LENGTH_SHORT).show();
    }

    /**
     * m703：批量强关搬到后台线程。
     *
     * <p>旧实现在主线程 for 循环里一个个 su；即使每个都加了超时，「N 个应用 ×
     * 几十~几百毫秒」也会把界面拖住。现在整批交给一次性线程，期间按钮置灰防重复点，
     * 结果回到主线程弹 Toast 并关闭面板（dismiss 必须在主线程）。
     */
    private void killAll() {
        if (killAllRunning) return;
        killAllRunning = true;
        clearAllBtn.setEnabled(false);
        clearAllBtn.setText("正在清理…");
        final java.util.List<AppInfo> snapshot = new java.util.ArrayList<AppInfo>(apps);
        new Thread(new Runnable() {
            @Override public void run() {
                int forced = 0;
                for (AppInfo info : snapshot) {
                    if (forceStop(info.pkg)) forced++;
                }
                final int f = forced;
                final int total = snapshot.size();
                clearAllBtn.post(new Runnable() {
                    @Override public void run() {
                        killAllRunning = false;
                        clearAllBtn.setEnabled(true);
                        // 文案回到与构建时一致的那句，避免两种状态长得不一样
                        clearAllBtn.setText("一键清理全部后台应用");
                        Toast.makeText(ctx, "已强关 " + f + "/" + total + " 个应用"
                                + (f < total ? "；其余仅已请求，前台应用需在应用内退出" : ""),
                                Toast.LENGTH_SHORT).show();
                        dismiss();
                    }
                });
            }
        }, "BgAppsKillAll").start();
    }

    /** m703：一键清理按钮（提成字段：后台批处理结束时要回主线程恢复它）。 */
    private android.widget.TextView clearAllBtn;
    /** m703：一键清理是否正在跑（防重复点击 + 后台线程与主线程的交接标志）。 */
    private boolean killAllRunning;

    private final class AppAdapter extends BaseAdapter {
        @Override public int getCount() { return apps.size(); }
        @Override public Object getItem(int i) { return apps.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override public View getView(int i, View convert, ViewGroup parent) {
            Holder h;
            View v = convert;
            if (v == null) {
                v = new LinearLayout(ctx);
                ((LinearLayout) v).setOrientation(LinearLayout.HORIZONTAL);
                ((LinearLayout) v).setGravity(Gravity.CENTER_VERTICAL);
                int p = dp(8);
                v.setPadding(p, p, p, p);
                h = new Holder();
                h.icon = new ImageView(ctx);
                int iconS = dp(40);
                h.icon.setLayoutParams(new LinearLayout.LayoutParams(iconS, iconS));
                h.icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                ((LinearLayout) v).addView(h.icon);
                h.label = new TextView(ctx);
                h.label.setTextColor(Ui.TEXT);
                h.label.setTextSize(14);
                h.label.setSingleLine(true);
                h.label.setEllipsize(android.text.TextUtils.TruncateAt.END);
                h.label.setLayoutParams(new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                h.label.setPadding(dp(10), 0, dp(6), 0);
                ((LinearLayout) v).addView(h.label);
                h.close = new TextView(ctx);
                h.close.setText("关闭");
                h.close.setTextColor(Ui.ACCENT);
                h.close.setTextSize(13);
                h.close.setPadding(dp(10), dp(5), dp(10), dp(5));
                ((LinearLayout) v).addView(h.close);
                v.setTag(h);
            } else {
                h = (Holder) v.getTag();
            }
            AppInfo info = apps.get(i);
            h.icon.setImageDrawable(info.icon);
            h.label.setText(info.label);
            return v;
        }

        private final class Holder {
            ImageView icon;
            TextView label;
            TextView close;
        }
    }
}
