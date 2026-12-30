package cn.aomcarfiled.ui;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import cn.aomcarfiled.AppDrawerActivity;
import cn.aomcarfiled.data.AppRepository;
import cn.aomcarfiled.data.Prefs;

/**
 * 应用图标管理浮层（m253）。
 *
 * m252 做的是独立 Activity；这一版按用户要求改成**自绘弹窗**，
 * 照 PresetPicker 的路子：自己 addView 一层半透明遮罩到 decor，
 * 返回键交给 Sheet.dismissTop() 统一处理，不新开 Activity。
 *
 * 为什么不用通用 Sheet.show：它的 Item 只有 label/hint/color/run 四个字段，
 * 塞不下真图标 + 勾选态 + 状态标签，硬套会把 m252 的三态卡片打回纯文本，
 * 而"选择看不出来"正是当初要修的 bug。所以这里自绘，只借用 Sheet 的返回键协议。
 *
 * 业务逻辑（数据源/选中集合/持久化/抽屉刷新/保护规则）从 AppIconManageActivity
 * 原样迁入，一行不改；唯一变化是载体从 Activity 变成浮层。
 *
 * 唯一标识用包名：搜索、筛选都会改变列表顺序和长度，下标会错位、显示名会重名。
 */
public final class AppIconManageSheet {

    private AppIconManageSheet() {}

    private static final int FILTER_ALL = 0, FILTER_VISIBLE = 1, FILTER_HIDDEN = 2;

    /**
     * m258：取消系统应用保护名单。用户明确要求电话/短信/联系人/系统设置
     * 等系统图标也可隐藏，不再有特殊保护。原 PROTECTED_PKGS 七个包名
     * （dialer/messaging/contacts/settings 各 android+google 两套）整体删除。
     *
     * 只保留桌面自身一个防御性判断：它压根不进这个列表（loadApps 按包名过滤），
     * 留着只是防止将来误把自身塞进列表后隐藏掉自己导致无法恢复。
     */
    public static boolean isProtectedPackage(String selfPkg, String pkg) {
        if (pkg == null) return false;
        return selfPkg != null && pkg.equals(selfPkg);
    }

    public static void show(Activity a) {
        if (a == null || a.isFinishing()) return;
        FrameLayout decor = (FrameLayout) a.findViewById(android.R.id.content);
        if (decor == null) return;
        new Controller(a, decor).attach();
    }

    /** 每次打开一个新实例，状态不跨会话残留。 */
    private static final class Controller {
        final Activity a;
        final FrameLayout decor;

        final List<AppRepository.App> allApps = new ArrayList<>();
        final List<AppRepository.App> visible = new ArrayList<>();
        final Map<String, AppRepository.App> byPkg = new HashMap<>();
        final Set<String> selected = new HashSet<>();
        Set<String> hidden = new HashSet<>();

        int filterMode = FILTER_ALL;
        boolean busy;

        /*
         * m333（用户「应用图标管理页面，图标的背景填充是黑色，不适合使用，参考昼夜颜色调整」）：
         *
         * 原来是写死的 `CARD_SOFT = 0xFF1E1E1E`（m257 为在深色面板上做出层次而定）。
         * 问题是它**不随昼夜变** —— 一旦切到日间，浮层面板本身变成浅色
         * （Ui.CARD_HI 走日间档），而图标卡片仍是近黑色，于是浅底上浮着一片黑块。
         *
         * 现在改成按昼夜取值的函数：
         *   夜间：比面板 Ui.CARD_HI 略亮一档（保持 m257 想要的"卡片从背景分离"）
         *   日间：比面板略暗一档，用中性浅灰而不是黑
         *
         * 为什么派生而不是各写一个常量：面板底色本身是 Ui.CARD_HI（可变静态），
         * 派生能保证"卡面永远比面板差一档"这个关系在两种昼夜里都成立。
         */
        private static int cardSoft() {
            return Ui.nightPalette()
                    ? Ui.lighten(Ui.CARD_HI, 1.22f)    // 夜间：略亮一档，从深底分离
                    /*
                     * 日间：显式给中性浅灰 #EDEFF3。
                     *
                     * 不用「CARD_HI × 0.94」—— 日间 CARD_HI 是 #E9EDF3，乘 0.94 只到
                     * #DBDFE4，与面板差得太少、卡片会糊在底上。这里要的是"浅灰卡
                     * 压在近白面板上"，差 6~8 个色阶才看得出层次。
                     */
                    : 0xFFEDEFF3;
        }

        // m257：轻量按压反馈——按下整体 alpha 微沉，抬起还原；返回 false 不吞 GridView 点击。
        private final View.OnTouchListener PRESS_FEEDBACK = new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:   v.setAlpha(0.82f); break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL: v.setAlpha(1f); break;
                }
                return false; // 关键：不消费，选择点击照常到达 AdapterView
            }
        };

        TextView tvStat, tvSelected, btnHide, btnRestore;
        final TextView[] filterTabs = new TextView[3];
        GridView grid;
        TextView empty;
        AppAdapter adapter;
        FrameLayout overlay;

        int selStrokePx, radiusPx, iconPx, cardW, cardH;

        Controller(Activity a, FrameLayout decor) {
            this.a = a;
            this.decor = decor;
            selStrokePx = Math.max(2, Ui.dp(a, 2));
            radiusPx = Ui.dp(a, 10);
            // m256：图标缩小 56→44dp，卡片高相应收紧，一屏能多显示一行。
            // m258：图标 44→36dp、卡片高 96→84dp。GridView 可视区实测 290px，
            // 原两排 = 96dp×1.5×2 + 行距 12 + 上下 padding 18 = 318px，第二排被裁 28px；
            // 现两排 = 84dp×1.5×2 + 12 + 18 = 282px < 290px，可完整显示。
            // 列宽 104dp 不动——m256 实测它让 1280 横屏稳定排五列，改了会破坏列数。
            iconPx = Ui.dp(a, 36);
            cardW = Ui.dp(a, 104);
            cardH = Ui.dp(a, 84);
        }

        void attach() {
            int screenW = a.getResources().getDisplayMetrics().widthPixels;
            int screenH = a.getResources().getDisplayMetrics().heightPixels;

            overlay = new FrameLayout(a);
            overlay.setBackgroundColor(0xC2000000);

            LinearLayout panel = new LinearLayout(a);
            panel.setOrientation(LinearLayout.VERTICAL);
            int pad = Ui.dp(a, 18);
            panel.setPadding(pad, pad, pad, pad);
            GradientDrawable bg = Ui.rounded(Ui.CARD_HI, Ui.dpf(a, 20));
            bg.setStroke(Ui.dp(a, 1), Ui.EDGE);
            panel.setBackground(bg);
            panel.setClickable(true); // 吃点击，避免穿透到遮罩

            // ===== 顶部固定区：标题+统计 / 说明 / 三态筛选，wrap_content 不随网格滚动 =====
            LinearLayout header = new LinearLayout(a);
            header.setOrientation(LinearLayout.VERTICAL);

            LinearLayout head = new LinearLayout(a);
            head.setOrientation(LinearLayout.HORIZONTAL);
            head.setGravity(Gravity.CENTER_VERTICAL);
            TextView title = new TextView(a);
            title.setText("应用图标管理");   // m332：标题保留，下方说明文本已删
            title.setTextColor(Ui.TEXT);
            Ui.textSize(title, 18);
            title.setTypeface(Ui.typeface(2));
            head.addView(title, new LinearLayout.LayoutParams(-2, -2));

            // m256：统计行并入标题行（全部/已隐藏/已选 与「应用图标管理」同一行，靠右显示）。
            tvStat = new TextView(a);
            tvStat.setTextColor(Ui.TEXT_DIM);
            Ui.textSize(tvStat, 12);
            tvStat.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
            head.addView(tvStat, new LinearLayout.LayoutParams(0, -2, 1f));

            TextView close = new TextView(a);
            close.setText("✕");
            close.setTextColor(Ui.TEXT_DIM);
            Ui.textSize(close, 16);
            close.setGravity(Gravity.CENTER);
            close.setPadding(Ui.dp(a, 12), Ui.dp(a, 4), Ui.dp(a, 4), Ui.dp(a, 4));
            close.setClickable(true);
            close.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { dismiss(); }
            });
            head.addView(close, new LinearLayout.LayoutParams(-2, -2));
            header.addView(head, new LinearLayout.LayoutParams(-1, -2));

            TextView tip = new TextView(a);
            tip.setText("点按图标只选择，批量隐藏/恢复请点击底部按钮");
            tip.setTextColor(Ui.TEXT_FAINT);
            Ui.textSize(tip, 11);
            header.addView(tip, lp(-1, -2, 0, 6, 0, 0));

            // 三态筛选：统一分段控件样式，选中项主题色底、未选中低对比底
            LinearLayout tabs = new LinearLayout(a);
            tabs.setOrientation(LinearLayout.HORIZONTAL);
            tabs.setBackground(Ui.rounded(Ui.alpha(Ui.CARD, 1f), Ui.dp(a, 10)));
            tabs.setPadding(Ui.dp(a, 3), Ui.dp(a, 3), Ui.dp(a, 3), Ui.dp(a, 3));
            String[] tabNames = {"全部", "未隐藏", "已隐藏"};
            for (int i = 0; i < 3; i++) {
                final int mode = i;
                TextView t = new TextView(a);
                t.setText(tabNames[i]);
                t.setGravity(Gravity.CENTER);
                Ui.textSize(t, 13);
                t.setPadding(Ui.dp(a, 8), Ui.dp(a, 10), Ui.dp(a, 8), Ui.dp(a, 10));
                t.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        filterMode = mode;
                        styleTabs();
                        applyFilter();
                    }
                });
                filterTabs[i] = t;
                tabs.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
                if (i < 2) {
                    View sep = new View(a);
                    sep.setBackgroundColor(Ui.alpha(Ui.EDGE, 0.7f));
                    tabs.addView(sep, new LinearLayout.LayoutParams(Ui.dp(a, 1), Ui.dp(a, 20)));
                }
            }
            styleTabs();
            header.addView(tabs, lp(-1, -2, 0, 10, 0, 0));
            // 固定区总高度：wrap_content，weight=0，绝不参与剩余空间争夺
            panel.addView(header, new LinearLayout.LayoutParams(-1, -2));

            // ===== 中部滚动区：FrameLayout 把 GridView 与空态叠加在同一容器 =====
            // 关键：GridView 高度=0/weight=1 只占 header 与 bar 之间的剩余空间；
            // clipToPadding=true 把滚动内容裁在自身范围内，第二排以后不再画到固定底栏下面。
            FrameLayout gridFrame = new FrameLayout(a);
            grid = new GridView(a);
            grid.setNumColumns(GridView.AUTO_FIT);
            grid.setColumnWidth(cardW);
            // m256 实测 104dp 列宽 + 8dp 间距在 1280×720 横屏稳定 5 列，保持不动；
            // 需求 7 要求横屏五列，改间距会改变 AUTO_FIT 列数，故沿用原值。
            grid.setHorizontalSpacing(Ui.dp(a, 8));
            grid.setVerticalSpacing(Ui.dp(a, 8));
            grid.setPadding(Ui.dp(a, 2), Ui.dp(a, 6), Ui.dp(a, 2), Ui.dp(a, 6));
            grid.setClipToPadding(true);
            grid.setSelector(android.R.color.transparent);
            gridFrame.addView(grid, new FrameLayout.LayoutParams(-1, -1));

            empty = new TextView(a);
            empty.setText("没有匹配的应用");
            empty.setTextColor(Ui.TEXT_FAINT);
            empty.setGravity(Gravity.CENTER);
            Ui.textSize(empty, 14);
            empty.setVisibility(View.GONE);
            gridFrame.addView(empty, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
            grid.setEmptyView(empty);
            adapter = new AppAdapter();
            grid.setAdapter(adapter);
            grid.setOnItemClickListener(new AdapterView.OnItemClickListener() {
                @Override public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                    toggleSelect(pos);
                }
            });
            // weight=1：把剩余高度全给网格，底栏固定在其下方独立占高
            panel.addView(gridFrame, new LinearLayout.LayoutParams(-1, 0, 1f));

            // ===== 底部固定区：主次分明。左=次要，中=已选数，右=主操作 =====
            LinearLayout bar = new LinearLayout(a);
            bar.setOrientation(LinearLayout.HORIZONTAL);
            bar.setGravity(Gravity.CENTER_VERTICAL);
            bar.setBackground(Ui.rounded(Ui.alpha(Ui.CARD_HI, 1f), Ui.dpf(a, 12)));
            bar.setPadding(Ui.dp(a, 8), Ui.dp(a, 10), Ui.dp(a, 8), Ui.dp(a, 10));
            int sideW = Ui.dp(a, 46);

            addMinor(bar, "全选", sideW, new Runnable() { @Override public void run() { selectAll(); } });
            addMinor(bar, "反选", sideW, new Runnable() { @Override public void run() { invertSelect(); } });
            addMinor(bar, "清空", sideW, new Runnable() { @Override public void run() { clearSelect(); } });

            tvSelected = new TextView(a);
            tvSelected.setTextColor(Ui.ACCENT);
            tvSelected.setGravity(Gravity.CENTER);
            Ui.textSize(tvSelected, 12);
            tvSelected.setTypeface(Ui.typeface(2));
            bar.addView(tvSelected, new LinearLayout.LayoutParams(0, -2, 1f));

            btnHide = new TextView(a);
            btnHide.setText("批量隐藏");
            btnRestore = new TextView(a);
            btnRestore.setText("批量恢复");
            stylePrimary(btnHide, false);
            stylePrimary(btnRestore, false);
            btnHide.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { doHide(false); }
            });
            btnRestore.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { doHide(true); }
            });
            bar.addView(btnHide, new LinearLayout.LayoutParams(Ui.dp(a, 88), -2));
            bar.addView(btnRestore, lp(Ui.dp(a, 88), -2, Ui.dp(a, 6), 0, 0, 0));
            // wrap_content/weight=0：底栏固定在面板底部，不随网格滚动
            panel.addView(bar, lp(-1, -2, 0, 10, 0, 0));

            int panelW = Math.min(Ui.dp(a, 920), screenW - Ui.dp(a, 64));
            int panelH = (int) (screenH * 0.88f);
            overlay.addView(panel, new FrameLayout.LayoutParams(panelW, panelH, Gravity.CENTER));
            overlay.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { dismiss(); }
            });
            decor.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
            Sheet.adopt(overlay);
            loadApps();
        }

        /** 次要小按钮：淡底小字。 */
        private void addMinor(LinearLayout bar, String label, int w, final Runnable action) {
            TextView t = new TextView(a);
            t.setText(label);
            t.setTextColor(Ui.TEXT_DIM);
            t.setGravity(Gravity.CENTER);
            Ui.textSize(t, 11);
            t.setBackground(Ui.rounded(Ui.alpha(Ui.CARD_HI, 1f), Ui.dp(a, 8)));
            t.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (!busy) action.run();
                }
            });
            bar.addView(t, new LinearLayout.LayoutParams(w, Ui.dp(a, 34)));
        }

        /** 主按钮：有效时主题色实心，空选择时灰显（不是隐藏，仍能看到入口）。 */
        private void stylePrimary(TextView t, boolean enabled) {
            Ui.textSize(t, 12);
            t.setGravity(Gravity.CENTER);
            t.setTypeface(Ui.typeface(2));
            t.setMinHeight(Ui.dp(a, 34));
            // 空选择时视觉灰显，但仍可点：点进去 doHide 会 toast「请先选择应用」，
            // 需求八节要求空选择必须有明确反馈，不能只是灰着不响应。
            if (enabled) {
                // m333：压在主题色底上的文字用 Ui.onAccent() 自动取对比色。
                // 原来写死 #0B0E14（近黑）—— 选靛蓝/正红这类深主题色时会看不清。
                t.setTextColor(Ui.onAccent());
                t.setBackground(Ui.rounded(Ui.ACCENT, Ui.dp(a, 8)));
            } else {
                t.setTextColor(Ui.TEXT_DIM);
                t.setBackground(Ui.rounded(Ui.alpha(Ui.CARD_HI, 1f), Ui.dp(a, 8)));
            }
        }

        private void dismiss() {
            ViewGroup p = (ViewGroup) overlay.getParent();
            if (p != null) p.removeView(overlay);
            Sheet.clearIfCurrent(overlay);
        }

        private void loadApps() {
            AppRepository.invalidate();
            List<AppRepository.App> src = AppRepository.all(a);
            allApps.clear();
            byPkg.clear();
            for (AppRepository.App app : src) {
                // 桌面自身与两个虚拟项（桌面设置/重启桌面）不进管理页：隐藏它们没有意义，
                // 而且桌面设置是回到这里的唯一入口，藏了就出不来了。
                if (app.pkg == null || app.pkg.length() == 0) continue;
                if (a.getPackageName().equals(app.pkg)) continue;
                allApps.add(app);
                if (!byPkg.containsKey(app.pkg)) byPkg.put(app.pkg, app);
            }
            hidden = Prefs.hiddenApps(a);
            selected.clear();
            applyFilter();
        }

        private void applyFilter() {
            visible.clear();
            for (AppRepository.App app : allApps) {
                boolean isHidden = hidden.contains(app.pkg);
                if (filterMode == FILTER_VISIBLE && isHidden) continue;
                if (filterMode == FILTER_HIDDEN && !isHidden) continue;
                visible.add(app);
            }
            adapter.notifyDataSetChanged();
            updateStats();
        }

        private void styleTabs() {
            for (int i = 0; i < 3; i++) {
                boolean on = i == filterMode;
                filterTabs[i].setTextColor(on ? Ui.TEXT : Ui.TEXT_DIM);
                filterTabs[i].setBackground(Ui.rounded(
                        on ? Ui.alpha(Ui.ACCENT, 0.22f) : Ui.alpha(Ui.CARD, 1f), Ui.dp(a, 8)));
            }
        }

        private void updateStats() {
            int hiddenCount = 0;
            for (AppRepository.App app : allApps) if (hidden.contains(app.pkg)) hiddenCount++;
            // 需求 4.1：数字比说明文字突出——数字用主题色+加粗，说明文字保持 dim。
            SpannableStringBuilder sb = new SpannableStringBuilder();
            appendStat(sb, "全部 ", allApps.size());
            sb.append("   ·   ");
            appendStat(sb, "已隐藏 ", hiddenCount);
            sb.append("   ·   ");
            appendStat(sb, "已选 ", selected.size());
            tvStat.setText(sb);
            tvSelected.setText(buildSelected(selected.size()));
            boolean has = !selected.isEmpty();
            stylePrimary(btnHide, has);
            stylePrimary(btnRestore, has);
        }

        /** 往统计串里追加一段「说明 + 主题色加粗数字」。 */
        private static void appendStat(SpannableStringBuilder sb, String label, int n) {
            sb.append(label);
            int start = sb.length();
            sb.append(String.valueOf(n));
            sb.setSpan(new ForegroundColorSpan(Ui.ACCENT), start, sb.length(),
                    Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new StyleSpan(Typeface.BOLD), start, sb.length(),
                    Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }

        /** 底部「已选择 N 个应用」，N 同样主题色加粗。 */
        private static SpannableStringBuilder buildSelected(int n) {
            SpannableStringBuilder sb = new SpannableStringBuilder();
            sb.append("已选择 ");
            int start = sb.length();
            sb.append(String.valueOf(n));
            sb.setSpan(new ForegroundColorSpan(Ui.ACCENT), start, sb.length(),
                    Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new StyleSpan(Typeface.BOLD), start, sb.length(),
                    Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.append(" 个应用");
            return sb;
        }

        private void toggleSelect(int position) {
            if (position < 0 || position >= visible.size()) return;
            AppRepository.App app = visible.get(position);
            if (selected.contains(app.pkg)) {
                selected.remove(app.pkg);
            } else {
                // m258：系统应用不再保护，点按只是纯粹切换选择，无任何跳过提示。
                selected.add(app.pkg);
            }
            adapter.notifyDataSetChanged();
            updateStats();
        }

        private void selectAll() {
            for (AppRepository.App app : visible) selected.add(app.pkg);
            adapter.notifyDataSetChanged();
            updateStats();
        }

        private void invertSelect() {
            for (AppRepository.App app : visible) {
                if (selected.contains(app.pkg)) selected.remove(app.pkg);
                else selected.add(app.pkg);
            }
            adapter.notifyDataSetChanged();
            updateStats();
        }

        private void clearSelect() {
            selected.clear();
            adapter.notifyDataSetChanged();
            updateStats();
        }

        /** 批量隐藏（restore=false）或恢复（restore=true）。 */
        private void doHide(final boolean restore) {
            if (busy) return;
            if (selected.isEmpty()) { toast("请先选择应用"); return; }
            busy = true;
            List<String> targets = new ArrayList<>();
            int skipped = 0;
            for (String pkg : selected) {
                AppRepository.App app = byPkg.get(pkg);
                if (app == null) { skipped++; continue; }              // 操作期间被卸载
                boolean isHidden = hidden.contains(pkg);
                if (!restore) {
                    // m258：系统应用已可隐藏，这里只跳过已隐藏的（避免重复写）。
                    if (isHidden) { skipped++; continue; }
                } else {
                    if (!isHidden) { skipped++; continue; }
                }
                targets.add(pkg);
            }
            if (targets.isEmpty()) {
                busy = false;
                // m258：不再有"受保护"跳过原因，空结果只可能是全都已隐藏。
                toast(restore ? "选中的应用里没有已隐藏的" : "选中的应用都已隐藏");
                return;
            }
            boolean ok = Prefs.setAppHiddenBatch(a, targets, !restore);
            busy = false;
            if (!ok) { toast("保存失败，请重试"); return; }

            hidden = Prefs.hiddenApps(a);
            AppRepository.invalidate();
            // 通知抽屉：它若还在后台栈里，回前台立刻 reloadApps()，图标即时消失/重现。
            AppDrawerActivity.markHiddenChanged();
            selected.clear();
            applyFilter();

            int n = targets.size();
            String msg;
            if (restore) {
                msg = skipped > 0 ? "已恢复显示 " + n + " 个，跳过 " + skipped + " 个"
                        : "已恢复显示 " + n + " 个应用";
            } else {
                // m258：跳过原因不再有"受保护"，只可能是已隐藏。
                msg = skipped > 0 ? "成功隐藏 " + n + " 个，跳过 " + skipped + " 个（已隐藏）"
                        : "已隐藏 " + n + " 个应用";
            }
            toast(msg);
        }

        private void toast(String s) {
            Toast.makeText(a, s, Toast.LENGTH_SHORT).show();
        }

        private static LinearLayout.LayoutParams lp(int w, int h, int left, int top, int right, int bottom) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
            p.setMargins(left, top, right, bottom);
            return p;
        }

        private final class AppAdapter extends BaseAdapter {
            @Override public int getCount() { return visible.size(); }
            @Override public Object getItem(int p) { return visible.get(p); }
            @Override public long getItemId(int p) { return p; }

            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                View v = convertView;
                Holder h;
                if (v == null) {
                    LinearLayout card = new LinearLayout(a);
                    card.setOrientation(LinearLayout.VERTICAL);
                    card.setGravity(Gravity.CENTER_HORIZONTAL);
                    // m258：卡片 84dp，内部上下 padding 8→5dp 给图标+名称+角标留足空间。
                    card.setPadding(Ui.dp(a, 4), Ui.dp(a, 5), Ui.dp(a, 4), Ui.dp(a, 5));
                    card.setLayoutParams(new AbsListView.LayoutParams(cardW, cardH));

                    FrameLayout iconBox = new FrameLayout(a);
                    ImageView icon = new ImageView(a);
                    icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    iconBox.addView(icon, new FrameLayout.LayoutParams(iconPx, iconPx, Gravity.CENTER));

                    TextView check = new TextView(a);
                    check.setText("✓");
                    // m333：勾选标记压在主题色底上，用自动对比色（理由同上）。
                    check.setTextColor(Ui.onAccent());
                    check.setBackground(Ui.rounded(Ui.ACCENT, Ui.dp(a, 10)));
                    check.setGravity(Gravity.CENTER);
                    Ui.textSize(check, 11);
                    int cs = Ui.dp(a, 20);
                    check.setVisibility(View.GONE);
                    iconBox.addView(check, new FrameLayout.LayoutParams(cs, cs, Gravity.TOP | Gravity.RIGHT));
                    card.addView(iconBox, new LinearLayout.LayoutParams(-1, iconPx + Ui.dp(a, 4)));

                    TextView name = new TextView(a);
                    name.setSingleLine(true);
                    name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    name.setGravity(Gravity.CENTER);
                    Ui.textSize(name, 11);
                    card.addView(name, lp(-1, -2, 0, 2, 0, 0));

                    TextView badge = new TextView(a);
                    badge.setGravity(Gravity.CENTER);
                    Ui.textSize(badge, 10);
                    card.addView(badge, lp(-1, -2, 0, 2, 0, 0));

                    h = new Holder();
                    h.card = card; h.icon = icon; h.check = check; h.name = name; h.badge = badge;
                    // m257：卡片底与面板拉开层次；常驻 1px 低对比描边 + 统一圆角。
                    // 按压反馈用整体 alpha 轻微下沉，不建动画对象、返回 false 不吃掉
                    // GridView 的点击选择。
                    // m333：底色改成按昼夜取的 cardSoft()（绑定路径会再刷一次）。
                    h.bg = Ui.roundedStroke(Ui.alpha(cardSoft(), 1f), radiusPx,
                            Ui.alpha(Ui.EDGE, 0.9f), Ui.dp(a, 1));
                    card.setBackground(h.bg);
                    card.setTag(h);
                    card.setOnTouchListener(PRESS_FEEDBACK);
                    v = card;
                } else {
                    h = (Holder) v.getTag();
                }
                // 复用项可能停在按下态的 0.82 alpha（滑动中被回收），每次绑定先还原。
                v.setAlpha(1f);

                AppRepository.App app = visible.get(position);
                boolean sel = selected.contains(app.pkg);
                boolean isHidden = hidden.contains(app.pkg);
                // m258：系统应用不再保护，卡片无"受保护"角标；桌面自身不进列表。

                h.icon.setImageDrawable(app.icon);
                // 隐藏态图标适度降亮度，不完全不可辨；正常/选中态保持原亮度。
                h.icon.setAlpha(isHidden ? 0.5f : 1f);
                String label = app.label == null || app.label.length() == 0 ? app.pkg : app.label;
                h.name.setText(label);
                h.name.setTextColor(isHidden ? Ui.TEXT_FAINT : Ui.TEXT);
                // m258：只剩"已隐藏"角标；系统应用不再有"受保护"角标。
                if (isHidden) {
                    h.badge.setText("已隐藏");
                    h.badge.setTextColor(Ui.TEXT_FAINT);
                } else {
                    h.badge.setText("");
                }
                // 三态靠多通道区分：选中=主题色描边 + 淡底 + 右上 ✓；
                // 隐藏=图标降亮 + 文字标签；正常=中性卡底无标签。
                //
                // m333：卡底改由 cardSoft() 按昼夜取，绑定路径里无条件重设 ——
                // GridView 会复用视图，若只在创建时定色，切昼夜后旧视图仍停在
                // 上一个模式的颜色上。
                h.check.setVisibility(sel ? View.VISIBLE : View.GONE);
                h.bg.setColor(Ui.alpha(sel ? Ui.ACCENT : cardSoft(), sel ? 0.20f : 1f));
                h.bg.setStroke(sel ? selStrokePx : Ui.dp(a, 1),
                        sel ? Ui.ACCENT : Ui.alpha(Ui.EDGE, 0.9f));
                return v;
            }
        }

        private static final class Holder {
            LinearLayout card;
            ImageView icon;
            TextView check;
            TextView name;
            TextView badge;
            GradientDrawable bg;
        }
    }
}
