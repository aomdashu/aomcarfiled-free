package cn.aomcarfiled.ui;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 应用内自带的文件选择器。
 *
 * 为什么需要它（2026-11-17 真车实测）：目标车机是远峰 IHU01 定制 ROM，系统里既
 * 没有 DocumentsUI，也没有任何一个注册了 ACTION_OPEN_DOCUMENT / GET_CONTENT 的
 * 应用（`pm list packages` 里一个文件管理器、图库都没有）。系统选择器这条路在
 * 这台机器上根本走不通，壁纸页只能把「选择」入口整行隐藏 —— 用户永远换不了壁纸。
 * 补不上的系统能力只能在应用内自己补，这也是本页存在的唯一理由。
 *
 * 只做「挑文件」一件事：不复制、不删除、不重命名，避免长成第二个文件管理器。
 * 选中后回 file:// Uri 给调用方，导入链路（ContentResolver.openInputStream）
 * 原样复用 —— 它对 file scheme 直接开 FileInputStream，一行都不用改。
 *
 * 2G 内存红线的取舍：
 *   - 列表用框架自带 ListView + ViewHolder 复用，不自己摊 N 个 View；
 *   - 缩略图走单线程队列 + 6MB LruCache，失败的文件名进黑名单不再重试；
 *   - 视频首帧解码最重，只有真正划到可见位置才取帧，且串行。
 */
public final class FilePickerActivity extends Activity {

    public static final String EXTRA_KIND = "kind";     // "image" / "video"
    public static final String EXTRA_MULTI = "multi";   // 是否多选
    public static final String EXTRA_LIMIT = "limit";   // 多选上限

    private static final int REQ_PERM = 0x51;
    private static final String[] IMAGE_EXT = {".jpg", ".jpeg", ".png", ".webp", ".bmp", ".gif"};
    private static final String[] VIDEO_EXT = {".mp4", ".mkv", ".avi", ".3gp", ".mov", ".m4v", ".webm"};

    /** 缓存上限按字节算：640×360 级的缩略一张约 0.4MB，6MB 够铺满两屏。 */
    private static final LruCache<String, Bitmap> THUMB_CACHE =
            new LruCache<String, Bitmap>(6 * 1024 * 1024) {
                @Override protected int sizeOf(String key, Bitmap value) {
                    return value.getByteCount();
                }
            };
    private static final ExecutorService THUMBS = Executors.newSingleThreadExecutor();
    /** 解码失败的文件不再反复重试，否则每次滚动都会把队列后面堵一串废任务。
     *  用并发集合：解码线程写、主线程读，普通 HashSet 会偶发 ConcurrentModification。 */
    private static final Set<String> FAILED =
            java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<String, Boolean>());

    private boolean videoMode;
    private boolean multi;
    private int limit = 12;

    /** null = 停在「存储设备」这一层（本机存储 + U 盘）。 */
    private File currentDir;
    private final ArrayList<Entry> entries = new ArrayList<>();
    private final LinkedHashSet<File> selected = new LinkedHashSet<>();

    private TextView pathText;
    private TextView summaryText;
    private TextView doneButton;
    private LinearLayout bottomBar;
    private LinearLayout body;
    private ListView listView;
    private Adapter adapter;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Intent in = getIntent();
        videoMode = in != null && "video".equals(in.getStringExtra(EXTRA_KIND));
        multi = in != null && in.getBooleanExtra(EXTRA_MULTI, false);
        limit = in == null ? 12 : Math.max(1, in.getIntExtra(EXTRA_LIMIT, 12));
        buildUi();
        if (hasStoragePermission()) load(null); else requestStorage();
    }

    // ------------------------------------------------------------ 权限

    private boolean hasStoragePermission() {
        try {
            return checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE)
                    == PackageManager.PERMISSION_GRANTED;
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private void requestStorage() {
        // 6.0 起这是运行时权限。车机 ROM 若把弹窗裁掉了，装机后可以用
        // `adb shell pm grant cn.aomcarfiled android.permission.READ_EXTERNAL_STORAGE`
        // 兜底，所以拒绝时给的提示里点明了这条出路。
        try {
            requestPermissions(new String[]{android.Manifest.permission.READ_EXTERNAL_STORAGE}, REQ_PERM);
        } catch (RuntimeException ignored) {
            showDenied();
        }
    }

    @Override public void onRequestPermissionsResult(int req, String[] permissions, int[] granted) {
        super.onRequestPermissionsResult(req, permissions, granted);
        if (req != REQ_PERM) return;
        if (hasStoragePermission()) { ensureList(); load(null); return; }
        showDenied();
    }

    /** 没权限时列表被提示语顶掉了，授权成功后要把它放回 body 才能继续用。 */
    private void ensureList() {
        if (listView == null || listView.getParent() == body) return;
        body.removeAllViews();
        body.addView(listView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
    }

    /** 没权限时不假装能选：直接把「为什么不行 + 两条出路」写在页面中央。 */
    private void showDenied() {
        entries.clear();
        if (adapter != null) adapter.notifyDataSetChanged();
        if (pathText != null) pathText.setText("没有读取存储的权限");
        TextView tip = new TextView(this);
        tip.setText("需要「读取存储」权限才能列出 DCIM / Pictures / Movies 里的图片和视频。\n\n"
                + "· 点这段文字重新授权；\n"
                + "· 若系统始终不弹窗，可在电脑上执行：\n"
                + "  adb shell pm grant cn.aomcarfiled android.permission.READ_EXTERNAL_STORAGE");
        tip.setTextColor(Ui.TEXT_DIM);
        Ui.textSize(tip, 13);
        tip.setLineSpacing(Ui.dp(this, 4), 1f);
        int p = Ui.dp(this, 24);
        tip.setPadding(p, p, p, p);
        tip.setOnClickListener(v -> requestStorage());
        body.removeAllViews();
        body.addView(tip);
    }

    // ------------------------------------------------------------ 骨架

    private void buildUi() {
        Ui.applyTheme(this);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_FULLSCREEN);
        try {
            getWindow().setStatusBarColor(Ui.BG);
            getWindow().setNavigationBarColor(Ui.BG);
        } catch (Throwable ignore) { }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);

        // 顶栏：返回 + 标题 + 已选计数。车机没有系统返回键，页内返回必须自带。
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        int tp = Ui.dp(this, 12);
        top.setPadding(tp, tp, tp, tp);

        FrameLayout back = new FrameLayout(this);
        GlyphView arrow = new GlyphView(this, GlyphView.GLYPH_BACK);
        arrow.setGlyphColor(Ui.TEXT);
        back.addView(arrow, new FrameLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22), Gravity.CENTER));
        back.setOnClickListener(v -> onBackPressed());
        top.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = Ui.dp(this, 10);
        titles.setLayoutParams(tlp);
        TextView title = new TextView(this);
        title.setText(videoMode ? "选择视频" : "选择图片");
        title.setTextColor(Ui.TEXT);
        Ui.textSize(title, 16);
        titles.addView(title);
        pathText = new TextView(this);
        pathText.setTextColor(Ui.TEXT_FAINT);
        Ui.textSize(pathText, 11);
        pathText.setSingleLine(true);
        pathText.setEllipsize(android.text.TextUtils.TruncateAt.START);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = Ui.dp(this, 2);
        titles.addView(pathText, plp);
        // 点路径 = 回到「存储设备」层：比一路点上一级快，且不占额外一行按钮。
        pathText.setOnClickListener(v -> load(null));
        top.addView(titles);

        summaryText = new TextView(this);
        summaryText.setTextColor(Ui.TEXT_DIM);
        Ui.textSize(summaryText, 12);
        summaryText.setGravity(Gravity.END);
        top.addView(summaryText);
        root.addView(top, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        root.addView(body, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        listView = new ListView(this);
        listView.setDivider(null);
        listView.setSelector(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        listView.setCacheColorHint(0);
        listView.setVerticalScrollBarEnabled(false);
        listView.setPadding(0, 0, 0, Ui.dp(this, 8));
        listView.setClipToPadding(false);
        adapter = new Adapter();
        listView.setAdapter(adapter);
        body.addView(listView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // 底部确认条：只有多选时才出现，单选点一张就返回，不额外多按一次。
        bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setGravity(Gravity.CENTER_VERTICAL);
        bottomBar.setBackgroundColor(Ui.BG_SOFT);
        int bp = Ui.dp(this, 12);
        bottomBar.setPadding(bp, bp, bp, bp);
        bottomBar.setVisibility(View.GONE);
        TextView hint = new TextView(this);
        hint.setText("点一行加入选择，再点一次取消");
        hint.setTextColor(Ui.TEXT_FAINT);
        Ui.textSize(hint, 12);
        bottomBar.addView(hint, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        doneButton = new TextView(this);
        doneButton.setText("完成");
        doneButton.setTextColor(Color.WHITE);
        Ui.textSize(doneButton, 14);
        int dp = Ui.dp(this, 18);
        doneButton.setPadding(dp, Ui.dp(this, 8), dp, Ui.dp(this, 8));
        doneButton.setBackground(Ui.rounded(Ui.ACCENT, Ui.dpf(this, 16)));
        doneButton.setOnClickListener(v -> confirm());
        bottomBar.addView(doneButton);
        root.addView(bottomBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        setContentView(root);
        // inset 打在自家的 root 上（打在 decorView 上不生效：content 在它内部另算）。
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(insets.getSystemWindowInsetLeft(), 0,
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
    }

    // ------------------------------------------------------------ 目录

    /** 根层候选：本机存储 + /storage 下挂进来的 U 盘（车机常有外接盘，别只认主存储）。 */
    private List<File> roots() {
        ArrayList<File> out = new ArrayList<>();
        File primary = Environment.getExternalStorageDirectory();
        if (primary != null && primary.isDirectory()) out.add(primary);
        File[] kids = new File("/storage").listFiles();
        if (kids != null) {
            for (File kid : kids) {
                String name = kid.getName();
                // emulated/self 是主存储的另一条路径，重复列出会让人以为有两个盘。
                if ("emulated".equals(name) || "self".equals(name)) continue;
                if (kid.isDirectory() && kid.canRead()) out.add(kid);
            }
        }
        return out;
    }

    private boolean accept(String name) {
        String lower = name.toLowerCase(Locale.US);
        String[] exts = videoMode ? VIDEO_EXT : IMAGE_EXT;
        for (String ext : exts) if (lower.endsWith(ext)) return true;
        return false;
    }

    /**
     * 列目录一律走后台线程：U 盘或几千张图的 DCIM 会在主线程卡住整整一秒，
     * 车机这种 2G 内存的机器上直接 ANR。
     */
    private void load(final File dir) {
        currentDir = dir;
        pathText.setText(dir == null ? "存储设备" : display(dir));
        // 已选不清空：多选时用户常常「先挑 DCIM 两张、再进 Pictures 挑一张」，
        // 每换一级就把前面的勾掉会让人重来。
        refreshSummary();
        final ArrayList<Entry> result = new ArrayList<>();
        new Thread(() -> {
            if (dir == null) {
                for (File root : roots()) result.add(new Entry(root, true, 0, null));
                // 常用目录上提到第一层，省掉「主存储 → Pictures」这种两步走。
                File primary = Environment.getExternalStorageDirectory();
                if (primary != null) {
                    String[] quick = {"DCIM", "Pictures", "Movies", "Download", "Pictures/Screenshots"};
                    for (String q : quick) {
                        File f = new File(primary, q);
                        if (f.isDirectory() && f.canRead()) result.add(new Entry(f, true, 0, q));
                    }
                }
            } else {
                File[] all = dir.listFiles();
                if (all != null) {
                    for (File f : all) {
                        String name = f.getName();
                        if (name.startsWith(".")) continue;   // 隐藏文件和 .thumbnails 一概不列
                        if (f.isDirectory()) result.add(new Entry(f, true, 0, null));
                        else if (accept(name)) result.add(new Entry(f, false, f.length(), null));
                    }
                    Collections.sort(result, ORDER);
                }
            }
            runOnUiThread(() -> {
                if (isFinishing()) return;
                entries.clear();
                entries.addAll(result);
                adapter.notifyDataSetChanged();
                if (result.isEmpty()) {
                    Toast.makeText(this, videoMode ? "这个目录里没有视频" : "这个目录里没有图片",
                            Toast.LENGTH_SHORT).show();
                }
            });
        }, "file-picker-list").start();
    }

    /** 目录在前、同类按名称不区分大小写排 —— 与系统选择器的手感一致。 */
    private static final Comparator<Entry> ORDER = new Comparator<Entry>() {
        @Override public int compare(Entry a, Entry b) {
            if (a.dir != b.dir) return a.dir ? -1 : 1;
            return a.file.getName().compareToIgnoreCase(b.file.getName());
        }
    };

    private String display(File dir) {
        File primary = Environment.getExternalStorageDirectory();
        if (primary != null) {
            String base = primary.getAbsolutePath();
            String path = dir.getAbsolutePath();
            if (path.equals(base)) return "本机存储";
            if (path.startsWith(base + "/")) return "本机存储/" + path.substring(base.length() + 1);
        }
        return dir.getAbsolutePath();
    }

    // ------------------------------------------------------------ 选择

    private void onEntry(Entry entry) {
        if (entry.dir) { load(entry.file); return; }
        if (!multi) {
            finishWith(Collections.singletonList(entry.file));
            return;
        }
        if (selected.contains(entry.file)) selected.remove(entry.file);
        else if (selected.size() >= limit) {
            Toast.makeText(this, "最多选 " + limit + (videoMode ? " 个视频" : " 张图片"),
                    Toast.LENGTH_SHORT).show();
            return;
        } else selected.add(entry.file);
        adapter.notifyDataSetChanged();
        refreshSummary();
    }

    private void refreshSummary() {
        if (multi) {
            bottomBar.setVisibility(View.VISIBLE);
            summaryText.setText(selected.isEmpty() ? "" : "已选 " + selected.size() + "/" + limit);
            doneButton.setText("完成" + (selected.isEmpty() ? "" : "（" + selected.size() + "）"));
            doneButton.setAlpha(selected.isEmpty() ? 0.4f : 1f);
        } else {
            bottomBar.setVisibility(View.GONE);
            summaryText.setText("");
        }
    }

    private void confirm() {
        if (selected.isEmpty()) {
            Toast.makeText(this, videoMode ? "请先选一个视频" : "请先选一张图片",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        if (!videoMode && selected.size() > limit) {
            Toast.makeText(this, "最多选 " + limit + " 张", Toast.LENGTH_SHORT).show();
            return;
        }
        finishWith(new ArrayList<>(selected));
    }

    /** 回 file:// Uri；多选用 ClipData，调用方（WallpaperSettings）两条路都已支持。 */
    private void finishWith(List<File> files) {
        ArrayList<Uri> uris = new ArrayList<>();
        for (File f : files) {
            Uri uri = Uri.fromFile(f);
            if (uri != null) uris.add(uri);
        }
        if (uris.isEmpty()) return;
        Intent data = new Intent();
        if (uris.size() == 1) data.setData(uris.get(0));
        else {
            ClipData clip = ClipData.newRawUri("picked", uris.get(0));
            for (int i = 1; i < uris.size(); i++) clip.addItem(new ClipData.Item(uris.get(i)));
            data.setClipData(clip);
        }
        setResult(RESULT_OK, data);
        finish();
    }

    @Override public void onBackPressed() {
        if (currentDir != null && hasStoragePermission()) { load(null); return; }
        super.onBackPressed();
    }

    // ------------------------------------------------------------ 列表

    private static final class Entry {
        final File file;
        final boolean dir;
        final long size;
        final String label;   // 快捷入口显示相对名（Pictures/Screenshots），为空则用文件名

        Entry(File file, boolean dir, long size, String label) {
            this.file = file; this.dir = dir; this.size = size; this.label = label;
        }

        String name() { return label == null ? file.getName() : label; }
    }

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return entries.size(); }
        @Override public Entry getItem(int i) { return entries.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override public View getView(int position, View reuse, ViewGroup parent) {
            Holder h;
            if (reuse == null) {
                LinearLayout row = new LinearLayout(FilePickerActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                int p = Ui.dp(FilePickerActivity.this, 14);
                row.setPadding(p, p, p, p);
                row.setLayoutParams(new AbsListView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(FilePickerActivity.this, 74)));

                FrameLayout thumb = new FrameLayout(FilePickerActivity.this);
                ImageView iv = new ImageView(FilePickerActivity.this);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setBackgroundColor(Ui.alpha(Ui.TEXT, 0.06f));
                thumb.addView(iv, new FrameLayout.LayoutParams(-1, -1));
                GlyphView icon = new GlyphView(FilePickerActivity.this, GlyphView.GLYPH_FOLDER);
                icon.setGlyphColor(Ui.TEXT_DIM);
                int iconSize = Ui.dp(FilePickerActivity.this, 24);
                FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER);
                thumb.addView(icon, ilp);
                GlyphView play = new GlyphView(FilePickerActivity.this, GlyphView.GLYPH_PLAY);
                play.setGlyphColor(Color.WHITE);
                FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(
                        Ui.dp(FilePickerActivity.this, 18), Ui.dp(FilePickerActivity.this, 18),
                        Gravity.BOTTOM | Gravity.END);
                flp.rightMargin = Ui.dp(FilePickerActivity.this, 4);
                flp.bottomMargin = Ui.dp(FilePickerActivity.this, 4);
                thumb.addView(play, flp);
                LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                        Ui.dp(FilePickerActivity.this, 96), Ui.dp(FilePickerActivity.this, 54));
                tlp.rightMargin = Ui.dp(FilePickerActivity.this, 12);
                row.addView(thumb, tlp);

                LinearLayout texts = new LinearLayout(FilePickerActivity.this);
                texts.setOrientation(LinearLayout.VERTICAL);
                TextView name = new TextView(FilePickerActivity.this);
                name.setTextColor(Ui.TEXT);
                Ui.textSize(name, 14);
                name.setSingleLine(true);
                name.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
                texts.addView(name);
                TextView meta = new TextView(FilePickerActivity.this);
                meta.setTextColor(Ui.TEXT_FAINT);
                Ui.textSize(meta, 11);
                LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                mlp.topMargin = Ui.dp(FilePickerActivity.this, 3);
                texts.addView(meta, mlp);
                row.addView(texts, new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView mark = new TextView(FilePickerActivity.this);
                mark.setGravity(Gravity.CENTER);
                Ui.textSize(mark, 12);
                row.addView(mark, new LinearLayout.LayoutParams(
                        Ui.dp(FilePickerActivity.this, 26), Ui.dp(FilePickerActivity.this, 26)));

                h = new Holder(iv, icon, play, name, meta, mark);
                row.setTag(h);
                reuse = row;
            } else h = (Holder) reuse.getTag();

            Entry e = entries.get(position);
            String text = e.name();
            if (text.length() > 42) text = text.substring(0, 42) + "…";
            h.name.setText(text);
            h.icon.setVisibility(e.dir ? View.VISIBLE : View.GONE);
            h.play.setVisibility(!e.dir && videoMode ? View.VISIBLE : View.GONE);
            h.meta.setText(e.dir ? "文件夹" : humanSize(e.size));

            if (e.dir) {
                h.iv.setImageDrawable(null);
                h.iv.setTag(null);
            } else {
                h.iv.setTag(e.file.getAbsolutePath());
                bindThumb(h.iv, e.file.getAbsolutePath());
            }

            boolean picked = !e.dir && selected.contains(e.file);
            // 勾选框背景只在状态翻转时重建：滚动时每行都 new 一个 GradientDrawable
            // 是给 2G 机器找 GC 麻烦，而这台机器最经不起的就是 GC。
            String state = e.dir ? "none" : multi ? (picked ? "on" : "off") : "arrow";
            if (!state.equals(h.mark.getTag())) {
                h.mark.setTag(state);
                if ("none".equals(state)) {
                    h.mark.setText("");
                    h.mark.setBackground(null);
                } else if ("on".equals(state)) {
                    h.mark.setText("✓");
                    h.mark.setTextColor(Color.WHITE);
                    h.mark.setBackground(Ui.rounded(Ui.ACCENT, Ui.dpf(FilePickerActivity.this, 13)));
                } else if ("off".equals(state)) {
                    h.mark.setText("");
                    h.mark.setTextColor(Color.WHITE);
                    h.mark.setBackground(Ui.roundedStroke(Color.TRANSPARENT,
                            Ui.dpf(FilePickerActivity.this, 13),
                            Ui.alpha(Ui.EDGE, 0.9f), Ui.dp(FilePickerActivity.this, 1)));
                } else {
                    h.mark.setText("›");
                    h.mark.setTextColor(Ui.TEXT_FAINT);
                    h.mark.setBackground(null);
                }
            }

            final Entry item = e;
            reuse.setOnClickListener(v -> onEntry(item));
            return reuse;
        }
    }

    private static final class Holder {
        final ImageView iv;
        final GlyphView icon;
        final GlyphView play;
        final TextView name;
        final TextView meta;
        final TextView mark;

        Holder(ImageView iv, GlyphView icon, GlyphView play, TextView name, TextView meta, TextView mark) {
            this.iv = iv; this.icon = icon; this.play = play;
            this.name = name; this.meta = meta; this.mark = mark;
        }
    }

    // ------------------------------------------------------------ 缩略图

    /** 命中缓存就同步贴上（滚动回来不该再闪一下灰底），否则排队解码。 */
    private void bindThumb(ImageView iv, String path) {
        Bitmap cached = THUMB_CACHE.get(path);
        if (cached != null) { iv.setImageBitmap(cached); return; }
        iv.setImageDrawable(null);
        if (FAILED.contains(path)) return;
        final int w = Ui.dp(this, 96), hgt = Ui.dp(this, 54);
        THUMBS.execute(() -> {
            Bitmap bmp = decode(path, w, hgt);
            if (bmp == null) { FAILED.add(path); return; }
            THUMB_CACHE.put(path, bmp);
            runOnUiThread(() -> {
                // 页面已经关掉就不必再贴图（选中文件后立即 finish 的情况很多）。
                if (isFinishing() || isDestroyed()) return;
                // 复用列表里这一格可能已经换成别的文件了，按 tag 校验再贴。
                if (iv.getTag() instanceof String && path.equals(iv.getTag())) iv.setImageBitmap(bmp);
            });
        });
    }

    private Bitmap decode(String path, int w, int hgt) {
        try {
            if (videoMode) {
                MediaMetadataRetriever r = new MediaMetadataRetriever();
                try {
                    r.setDataSource(path);
                    return r.getFrameAtTime();
                } finally {
                    try { r.release(); } catch (Throwable ignore) { }
                }
            }
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
            BitmapFactory.Options o = new BitmapFactory.Options();
            int sample = 1;
            // 目标就是 96×54 的格子里铺满：按短边撑满留 2 倍余量，避免锯齿。
            int target = Math.max(w, hgt) * 2;
            while (Math.max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= target
                    && sample < (1 << 10)) sample *= 2;
            o.inSampleSize = sample;
            o.inPreferredConfig = Bitmap.Config.RGB_565;   // 缩略图不需要 32 位色，省一半内存
            return BitmapFactory.decodeFile(path, o);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private String humanSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024L * 1024L) return String.format(Locale.US, "%.1f KB", bytes / 1024f);
        if (bytes < 1024L * 1024L * 1024L) return String.format(Locale.US, "%.1f MB", bytes / 1048576f);
        return String.format(Locale.US, "%.2f GB", bytes / 1073741824f);
    }
}
