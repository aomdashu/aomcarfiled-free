package cn.aomcarfiled.ui;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.WeakHashMap;

import cn.aomcarfiled.data.WallpaperStore;

/** 图片和视频保存到本机，页面共用同一壁纸选择；视频区照参考图重排（2026-11-11）。 */
public final class WallpaperSettings {
    private static final int PHOTO = 9471, ROTATE = 9472, VIDEO = 9474;
    private static final WeakHashMap<Activity, WeakReference<Runnable>> REFRESH = new WeakHashMap<>();
    /** 小图缩略解码走单线程队列（视频取帧最重），结果回主线程只刷对应卡。 */
    private static final java.util.concurrent.ExecutorService THUMBS =
            java.util.concurrent.Executors.newSingleThreadExecutor();
    private static final Handler UI = new Handler(Looper.getMainLooper());
    private WallpaperSettings() {}

    // m199：pickerAvailable/openBuiltin 已上提到 ui/ImagePicker —— 这两处原本只有本类
    // 有兜底，另外三处（BallSettings/Pages/AppDrawer）各写了一套纯系统调用，
    // 真车上直接弹 Toast 就没下文了。现在统一入口，行为一致。

    public static void populate(final Activity activity, LinearLayout container, final Runnable onChanged) {
        REFRESH.put(activity, new WeakReference<>(onChanged));
        // 页面存活期间保留回调；后台导入不能因GC丢掉完成刷新。
        container.setTag(onChanged);
        int mode = WallpaperStore.mode(activity);
        boolean videoMode = mode == WallpaperStore.VIDEO;
        // m580：动画壁纸是「第三种独占模式」——开着它的时候图片/视频那两组入口都该收起来，
        // 理由和 m549 藏图片组一样：三套壁纸入口并列摆着，用户会以为能叠加。
        boolean sceneMode = mode == WallpaperStore.SCENE;

        /*
         * m235：通用项置顶。
         *
         * 用户的要求是「主题壁纸把通用选项移动到上面」。原来「夜间壁纸变暗 / 轮播间隔 /
         * 一键清空」压在最底部，而这三项恰好是全局生效、与选哪种壁纸无关的设置，
         * 反而被三张具体壁纸卡（模式/视频/图片）挡在后面，每次都要滚到底才找得到。
         * 现在拆成两块：通用项（两项）置顶；「一键清空壁纸」单独拆到最底部 ——
         * 它是不可恢复的破坏性操作，和日常调的开关放同一个卡里容易被误触。
         */
        /*
         * m329（用户选定删除 A/B/C 三组说明文本）：副标题统一清空。
         *
         * 「夜间模式下给壁纸压暗一层」正是用户点名的例子 —— 标题已经把话说完，
         * 副标题只是换个说法重述一遍。ToggleRow 收到空串会跳过副标题那一行，
         * 行高随之收紧。
         */
        ToggleRow darker = new ToggleRow(activity, "夜间壁纸变暗", "",
                cn.aomcarfiled.data.NightMode.darkenWallpaper(activity), true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        cn.aomcarfiled.data.NightMode.setDarkenWallpaper(activity,
                                !cn.aomcarfiled.data.NightMode.darkenWallpaper(activity));
                        Ui.applyTheme(activity);
                        changed(onChanged);
                    }
                });
        // 轮播间隔被图片轮播与 VideoWallpaper.rotateTick 共用，归「通用」而不是图片组。
        TextView interval = row(activity,
                "轮播间隔 · " + WallpaperStore.intervalSeconds(activity) + "秒", () -> {
            ArrayList<Sheet.Item> items = new ArrayList<>();
            // m548：档位只在 WallpaperDayNightPolicy 定义一处，设置页与断言共用。
            for (final int seconds : cn.aomcarfiled.data.WallpaperDayNightPolicy.INTERVAL_PRESETS) {
                items.add(new Sheet.Item(seconds < 60 ? seconds + "秒" : seconds / 60 + "分钟", Ui.TEXT,
                        () -> { WallpaperStore.setInterval(activity, seconds); changed(onChanged); }));
            }
            Sheet.show(activity, "轮播间隔", "图片轮播与视频轮播共用；仅页面在前台时更换当前一张",
                    items.toArray(new Sheet.Item[0]));
        });
        // m559：删除「编辑夜间壁纸」开关与日夜双壁纸组——壁纸永远一套图，
        // 夜间只保留「夜间壁纸变暗」遮罩（darker 开关在下面，不动）。
        // m550：通用组与壁纸模式组【合并成一张卡】，下面 summary/enableVideo/两个手势开关
        // 定义完后统一 group 一次——避免一次 populate 里出现两张相邻小卡。

        // 2026-11-17 修正：真车 ROM（远峰 IHU01）里既没有 DocumentsUI 也没有任何
        // 文件管理器，原先「没选择器就把选择入口整行隐藏」等于永久封死换壁纸的路。
        // 现在系统那套拉不起来就退回应用内自带的 FilePickerActivity，入口恒显示。
        String current = mode == WallpaperStore.PHOTO ? "静态图片" : mode == WallpaperStore.ROTATE
                ? "轮播（" + WallpaperStore.files(activity).length + "张）" : mode == WallpaperStore.SYSTEM
                ? "系统壁纸" : mode == WallpaperStore.VIDEO
                ? "视频壁纸（" + WallpaperStore.videoList(activity).size() + "个）"
                : mode == WallpaperStore.SCENE ? "动画壁纸（跟随昼夜）"
                : mode == WallpaperStore.COLOR ? "纯色底" : "关闭";
        /*
         * m332（用户「壁纸模式说明文本：当前视频壁纸1个.....」）：删掉长摘要，
         * 只留当前模式的短状态。
         *
         * 原句后面挂着「桌面、负一屏与应用列表共用；导入的文件保存在本机。
         * 视频循环播放，退出页面后释放播放器。」—— 这三句是实现细节，
         * 没有动作价值。但"当前是哪种壁纸"确实有用，短状态保留。
         */
        TextView summary = new TextView(activity);
        String shortState = "当前：" + current;
        if (WallpaperStore.importing()) shortState += "\n壁纸正在后台导入…";
        summary.setText(shortState);
        summary.setTextColor(Ui.TEXT_DIM); Ui.textSize(summary, 12);
        int pad = Ui.dp(activity, 16);
        summary.setPadding(pad, pad, pad, pad);
        ToggleRow enableVideo = new ToggleRow(activity, "启用视频壁纸",
                "", videoMode, true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (busy(activity)) return;
                        boolean turnOn = !videoMode;
                        // m551：允许先开启再添加视频——视频组开启后才显示「添加视频」入口，
                        // 旧版「没视频不让开」会在关闭时隐藏整组后造成永远加不了第一个视频的死锁。
                        WallpaperStore.setMode(activity, turnOn ? WallpaperStore.VIDEO
                                : (WallpaperStore.files(activity).length > 0
                                ? WallpaperStore.ROTATE : WallpaperStore.OFF));
                        changed(onChanged);
                    }
                });
        // m551：图片/视频手势合并为一个总开关——负一屏上下滑动切图/切视频共用，
        // 放合并「通用」卡。老用户的两个旧键由 WallpaperStore.wallGesture 迁移读取，不丢状态。
        ToggleRow wallGesture = new ToggleRow(activity, "手势切换壁纸",
                "负一屏上下滑动切换图片或视频",
                WallpaperStore.wallGesture(activity), true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        WallpaperStore.setWallGesture(activity,
                                !WallpaperStore.wallGesture(activity));
                        changed(onChanged);
                    }
                });
        // m552：「轮播播放」从视频组提到通用卡，与手势开关同款当总控——所有模式可见，
        // 视频关着也能先设好，开启后即生效。
        ToggleRow videoRotate = new ToggleRow(activity, "轮播播放", "",
                WallpaperStore.videoRotate(activity), true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        WallpaperStore.setVideoRotate(activity,
                                !WallpaperStore.videoRotate(activity));
                        changed(onChanged);
                    }
                });
        /*
         * m580：动画壁纸开关（夜景/日景跟随昼夜）。
         *
         * 放在「启用视频壁纸」旁边而不是新开一张卡：用户对壁纸的认知是「当前用哪一种」，
         * 两个独占开关并排，一眼就能看出它们在抢同一个位置。关掉时的回落口径与视频开关
         * 完全一致（有图落轮播、没图落关闭），不引入第二套规则。
         */
        ToggleRow enableScene = new ToggleRow(activity, "动画壁纸（夜景 / 日景）",
                "跟随昼夜自动切换；程序化绘制，不占存储、不耗解码",
                sceneMode, true,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (busy(activity)) return;
                        boolean turnOn = WallpaperStore.mode(activity) != WallpaperStore.SCENE;
                        WallpaperStore.setMode(activity, turnOn ? WallpaperStore.SCENE
                                : (WallpaperStore.files(activity).length > 0
                                ? WallpaperStore.ROTATE : WallpaperStore.OFF));
                        changed(onChanged);
                    }
                });
        // m552：通用卡重新排列——模式优先：当前状态→启用视频→轮播播放→轮播间隔→
        // 手势→夜间变暗→编辑夜间。先看模式与播放，再看高级项。
        SettingsGroup.group(container, "通用", summary, enableVideo, enableScene, videoRotate,
                interval, wallGesture, darker);

        // 视频细节开关只剩「播放声音」，只在 VIDEO 模式下才被 VideoWallpaper 读到：
        // 壁纸关着还摆着可点开关属于「点不动的入口」。手势/轮播播放 m550/m552 已挪到
        // 合并「通用」卡，不在这里。这里只隐藏、不写偏好，启用后原样展开。
        // m551：关闭视频壁纸时整组隐藏（含「添加视频」）——开启后组内才有添加入口，
        // 配合上面「允许先开再添加」，不再死锁。只隐藏不写偏好不删文件。
        if (videoMode) {
            View addVideo = addVideoRow(activity);
            // 小图 UI（2026-11-12 用户要求）：视频列表直接以缩略图卡呈现（首帧 +
            // 居中红 × 删除），替换原「视频列表 · N个」文本行加 Sheet 的两级流程。
            View videoStrip = videoThumbStrip(activity, onChanged);
            // m621：单视频的当前片首帧卡（与单壁纸同构；@ext: 不显示，留给文件夹段）
            View singleVideo = singleVideoCard(activity, onChanged);
            // m552：轮播播放已移到通用卡；视频组只留添加/缩略条/声音。
            /*
             * m618（用户「文件夹轮换功能删除」）：这里原来有一行「视频文件夹轮换 · 开/关」。
             * 开关删掉后视频池恒定读 Download/傲桌面视频（见 WallpaperStore.videoFolderRotate），
             * 用户只需把文件放进那个目录 —— 少一个入口，少一种"开了没开"的困惑。
             */
            /*
             * m619（用户「壁纸功能分 2 种：单壁纸和文件夹壁纸」）：视频壁纸拆成两段。
             * 单壁纸 = 你自己加的那几个视频（逐个添加/删除）；文件夹壁纸 = 恒读
             * Download/傲桌面视频，缩略条就是那个目录里的首帧。
             */
            SettingsGroup.group(container, "视频壁纸 · 单壁纸", addVideo, singleVideo,
                    new ToggleRow(activity, "播放视频声音", "",
                            WallpaperStore.videoSound(activity), true,
                            new View.OnClickListener() {
                                @Override public void onClick(View v) {
                                    WallpaperStore.setVideoSound(activity,
                                            !WallpaperStore.videoSound(activity));
                                    changed(onChanged);
                                }
                            }));
            String vDir = new java.io.File(activity.getExternalFilesDir(null), "video_folder")
                    .getAbsolutePath();
            SettingsGroup.group(container, "视频壁纸 · 文件夹壁纸",
                    folderDirRow(activity, "视频", vDir),
                    videoStrip != null ? videoStrip : folderEmptyRow(activity, "视频", vDir));
        }

        // m228 曾删「默认壁纸」「当前壁纸 · 裁切」两行；m240 按用户要求加回。
        // 静态行下=当前壁纸单张预览（无删除钮）；轮播行下=全部图片缩略图条（× 删/点选/长按裁切）。
        // 裁切入口既保留在缩略卡长按（imageThumbStrip → resizeSheet），也恢复成独立一行。
        // m549：启用视频壁纸时整组隐藏图片壁纸 UI（含标题与 6 行），与视频细节开关
        // 只在 VIDEO 模式显示的口径一致——避免两种壁纸入口同时摆着让人以为能叠加。
        // 整段创建也放进 if：imageThumbStrip 会触发缩略图后台解码，
        // 视频模式下白解一遍是 2G 车机不该有的开销（m557 已删 currentImagePreview，
        // 它与缩略条重复展示同一张图）。只隐藏、不写偏好、不删文件。
        // m580：动画壁纸同样独占，图片组一并收起（口径同 m549 对视频模式的处理）。
        if (!videoMode && !sceneMode) {
            View imageStrip = imageThumbStrip(activity, onChanged);
            // m557：删掉「当前壁纸单张预览」——它与缩略条是同一张图的二次展示
            // （缩略条已用主题色描边高亮当前张），去掉后图片组少一行、少一次后台解码，
            // 不动任何入口位置与功能。「当前壁纸·裁切」独立行仍在，裁切入口不丢。
            // m55/m240：裁切 / 调整分辨率入口——当前壁纸（静态或轮播当前一张）直接进面板。
            // 缩略卡长按是同一个面板的隐藏入口，但只在缩略图条可见时才有，刚导入新图、
            // 或者只有一张静图时用户找不到，所以恢复成独立可点行。
            /*
             * m618：裁切行（「当前壁纸 · 裁切 / 调整分辨率」）随文件夹轮换开关一起下线。
             * 理由不是"觉得没用"：轮播恒读外部池后，当前图是 @ext: 绝对路径，而 resizeImage
             * 只认 filesDir 内的相对路径 —— 这个入口点下去必然失败，摆在那就是个死入口。
             * 静态单张（filesDir 内）想裁切，仍可在缩略卡长按进同一个面板。
             */
            /*
             * m618：上面那行「图片文件夹轮换 · 开/关」已删（开关并入默认行为）。
             * 轮播恒读 Download/傲桌面壁纸，图片组只剩「静态图片·选择一张」+ 缩略条；
             * 缩略条展示的就是那个池子，裁切行只在静态单张（filesDir 内）时有意义。
             */
            /*
             * m619：图片壁纸同样拆两段。单壁纸 = 从系统选择器挑一张（拷进 filesDir）；
             * 文件夹壁纸 = 恒读 Download/傲桌面壁纸，缩略条是目录实况，点某张就从它开始轮播。
             */
            String iDir = new java.io.File(activity.getExternalFilesDir(null), "wallpaper_folder")
                    .getAbsolutePath();
            SettingsGroup.group(container, "图片壁纸 · 单壁纸",
                    row(activity, "选择一张图片", () -> choose(activity, false)),
                    singleWallCard(activity, onChanged));
            SettingsGroup.group(container, "图片壁纸 · 文件夹壁纸",
                    folderDirRow(activity, "图片", iDir),
                    imageStrip != null ? imageStrip : folderEmptyRow(activity, "图片", iDir));
        }

        // 夜间变暗：页首那个由 NightSettings 注入的同名开关已删，整页只留这一处，
        // 且必须自己 applyTheme —— 注入版的回调里带这句，合并后不补就不会立刻变色。
        // m235：该开关与「轮播间隔」一起上移到页首「通用」组，此处不再重复。
        TextView clear = row(activity, "一键清空壁纸", () -> {
            Sheet.show(activity, "一键清空壁纸",
                    "将清除图片与视频壁纸及文件，并切回动画壁纸，不可找回",
                    new Sheet.Item("清空", Ui.WARN, () -> {
                        WallpaperStore.clearAll(activity);
                        changed(onChanged);
                    }));
        });
        clear.setTextColor(Ui.WARN);
        // m235：破坏性操作单独成组放最底，不与日常开关同卡（防误触）。
        SettingsGroup.group(container, "重置", clear);
    }

    // ------------------------------------------------------------ 小图 UI（2026-11-12）

    /** 视频小图条：每个视频一张首帧缩略卡（居中红 × 删除），点卡切当前播放。 */
    private static View videoThumbStrip(final Activity a, final Runnable onChanged) {
        java.util.List<String> videos = WallpaperStore.videoList(a);
        if (videos.isEmpty()) return null;
        /*
         * m282：打开视频分区时，后台补齐缺失的首帧缓存。
         *
         * m282 之前导入的视频没有 .vthumb，老用户升级后切到那些视频仍会"先黑一段"。
         * 这里丢一个低优先级线程去补，不阻塞设置页渲染，也不跟当前播放抢 IO。
         * 已经有缓存的视频在 writeVideoThumbIfAbsent 内部直接跳过，代价是一次 isFile。
         */
        new Thread(new Runnable() {
            @Override public void run() {
                WallpaperStore.ensureAllVideoThumbs(a.getApplicationContext());
            }
        }, "wallpaper-thumb-backfill").start();
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        int pad = Ui.dp(a, 16);
        row.setPadding(pad, 0, pad, pad);
        int current = WallpaperStore.videoIndex(a);
        for (int i = 0; i < videos.size(); i++) {
            final int index = i;
            String relative = videos.get(i);
            row.addView(thumbCard(a, relative, true, index == current,
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            WallpaperStore.removeVideoAt(a, index);
                            changed(onChanged);
                        }
                    },
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            WallpaperStore.setVideoIndex(a, index);
                            changed(onChanged);
                        }
                    }));
        }
        return scrollWrap(a, row);
    }

    /** 图片小图条：m558 起数据源改成图片文件夹（folderFiles），取代旧的导入式轮播缩略条。
     *  · 无删除钮（外部文件归文件管理管，缩略条不删）；
     *  · 点卡 = 设为当前静态壁纸（写 @ext: 绝对路径，壁纸层 resolveForDisplay 能读）；
     *  · 长按裁切禁用（resizeImage 只支持 filesDir 相对路径，外部图裁切会失败）。
     *  文件夹开关关或池空时返回 null，整条不显示。 */
    private static View imageThumbStrip(final Activity a, final Runnable onChanged) {
        if (!WallpaperStore.folderRotate(a)) return null;
        String[] files = WallpaperStore.folderFiles(a);
        if (files.length == 0) return null;
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        int pad = Ui.dp(a, 16);
        row.setPadding(pad, 0, pad, pad);
        String current = WallpaperStore.currentFile(a);
        for (int i = 0; i < files.length; i++) {
            final String relative = files[i];
            final int slot = i;   // m619：lambda 里用序号当轮播起点，必须是 effectively final
            // onDelete=null：文件夹图不显示红 × 删除钮（m558）
            View card = thumbCard(a, relative, false, relative.equals(current),
                    null,
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            /*
                             * m619：点缩略图 = 从这张开始轮播（不是退回单壁纸）。
                             * 只把起点偏移 + 锚点重置，mode 不动。
                             */
                            WallpaperStore.startRotationAt(a, slot);
                            toast(a, "从这张开始轮播");
                            changed(onChanged);
                        }
                    });
            // m558：长按裁切对文件夹图禁用——外部图不在 filesDir，resizeImage 解析不了。
            // 不设 OnLongClickListener，长按就是普通点按（设静态），不进裁切面板。
            row.addView(card);
        }
        return scrollWrap(a, row);
    }

    /** 卡片：128×72dp 圆角缩略 + 居中红 × 删除钮；选中态描主题色边。 */
    private static View thumbCard(final Activity a, String relative, final boolean video,
                                  boolean selected, View.OnClickListener onDelete,
                                  View.OnClickListener onTap) {
        return thumbCard(a, relative, video, selected, onDelete, onTap, 128, 72);
    }

    /**
     * m621（用户「单壁纸下使用图片也需要一个缩略图，和文件夹区分」）：尺寸可调的版本。
     * 单壁纸用更大的卡（168×94dp）+ 右侧文字标签，与文件夹那条密集的 128×72 横排分开。
     */
    private static View thumbCard(final Activity a, String relative, final boolean video,
                                  boolean selected, View.OnClickListener onDelete,
                                  View.OnClickListener onTap, int wDp, int hDp) {
        FrameLayout card = new FrameLayout(a);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                Ui.dp(a, wDp), Ui.dp(a, hDp));
        clp.rightMargin = Ui.dp(a, 10);
        card.setLayoutParams(clp);

        final ImageView iv = new ImageView(a);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setBackgroundColor(Ui.alpha(Ui.TEXT, 0.08f));
        iv.setTag(relative);
        card.addView(iv, new FrameLayout.LayoutParams(-1, -1));

        GradientDrawable border = Ui.rounded(selected ? Ui.ACCENT : Ui.alpha(Ui.EDGE, 0.9f),
                Ui.dpf(a, 10));
        border.setColor(Color.TRANSPARENT);   // 透明底 + 描边：选中框不遮缩略图
        border.setStroke(Ui.dp(a, selected ? 2 : 1),
                selected ? Ui.ACCENT : Ui.alpha(Ui.EDGE, 0.9f));
        card.setForeground(border);

        // m558：文件夹图不允许删（外部文件归文件管理管），onDelete==null 时不挂红 × 钮。
        if (onDelete != null) {
            TextView del = new TextView(a);
            del.setText("×");
            del.setGravity(Gravity.CENTER);
            del.setTextColor(Color.WHITE);
            Ui.textSize(del, 14);
            GradientDrawable circle = Ui.rounded(0xE5D95F5F, Ui.dpf(a, 13));
            del.setBackground(circle);
            FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(
                    Ui.dp(a, 26), Ui.dp(a, 26), Gravity.CENTER);
            card.addView(del, dlp);
            del.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { onDelete.onClick(v); }
            });
        }

        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { onTap.onClick(v); }
        });
        loadThumb(a, relative, video, iv);
        return card;
    }

    private static View scrollWrap(Activity a, LinearLayout row) {
        HorizontalScrollView scroll = new HorizontalScrollView(a);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.addView(row, new HorizontalScrollView.LayoutParams(
                -2, LinearLayout.LayoutParams.WRAP_CONTENT));
        return scroll;
    }

    /** 缩略加载：图片降采样解码、视频取首帧，统一单线程队列，回主线程按 tag 刷新。 */
    private static void loadThumb(final Activity a, final String relative,
                                  final boolean video, final ImageView iv) {
        THUMBS.execute(new Runnable() {
            @Override public void run() {
                Bitmap bmp = null;
                try {
                    // m558：缩略条数据源改成图片文件夹（folderFiles）后，文件名是 @ext: 绝对路径，
                    // 必须走 resolveForDisplay 才能经双白名单校验后解码；仍兼容老 filesDir 相对路径。
                    // 外部路径绝不用 new File 兜底——那会绕过白名单，让任意绝对路径被解码。
                    java.io.File file = relative != null && relative.startsWith(
                            cn.aomcarfiled.data.WallpaperFolderPolicy.EXT_PREFIX)
                            ? WallpaperStore.resolveForDisplay(a, relative)
                            : WallpaperStore.resolve(a, relative);
                    if (file == null && relative != null && !relative.startsWith(
                            cn.aomcarfiled.data.WallpaperFolderPolicy.EXT_PREFIX)) {
                        java.io.File legacy = new java.io.File(relative);
                        file = legacy.exists() ? legacy : file;
                    }
                    if (file != null && file.exists()) {
                        if (video) {
                            // 优先读已缓存的 .vthumb 首帧 JPEG，避免设置页与视频壁纸抢硬件解码器，
                            // 也解决 DRA74X/Android 6 上 getFrameAtTime() 偶发返回 null 的问题。
                            java.io.File thumb = WallpaperStore.videoThumbFile(a, file.getName());
                            if (thumb == null || !thumb.isFile() || thumb.length() <= 0) {
                                try {
                                    boolean wrote = WallpaperStore.writeVideoThumbIfAbsent(
                                            a.getApplicationContext(), relative);
                                    android.util.Log.i("leghome.VThumb",
                                            "writeVideoThumb " + file.getName() + " -> " + wrote);
                                } catch (Throwable t) {
                                    android.util.Log.w("leghome.VThumb",
                                            "writeVideoThumb err " + file.getName() + ": " + t);
                                }
                                thumb = WallpaperStore.videoThumbFile(a, file.getName());
                            }
                            if (thumb != null && thumb.isFile() && thumb.length() > 0) {
                                bmp = Ui.decodeScaled(thumb.getPath(), 512);
                            }
                            if (bmp == null) {
                                MediaMetadataRetriever r = new MediaMetadataRetriever();
                                java.io.FileInputStream fis = null;
                                try {
                                    fis = new java.io.FileInputStream(file);
                                    r.setDataSource(fis.getFD());
                                    bmp = r.getFrameAtTime(
                                            0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                                    if (bmp == null) bmp = r.getFrameAtTime();
                                    android.util.Log.i("leghome.VThumb",
                                            "mmr(fd) " + file.getName() + " -> " + (bmp != null));
                                } catch (Throwable t) {
                                    android.util.Log.w("leghome.VThumb",
                                            "mmr(fd) err " + file.getName() + ": " + t);
                                } finally {
                                    try { if (fis != null) fis.close(); } catch (Throwable ignore) { }
                                    try { r.release(); } catch (Throwable ignore) { }
                                }
                            }
                            if (bmp == null) {
                                try {
                                    bmp = android.media.ThumbnailUtils.createVideoThumbnail(
                                            file.getPath(),
                                            android.provider.MediaStore.Images.Thumbnails.MINI_KIND);
                                    android.util.Log.i("leghome.VThumb",
                                            "thumbUtil " + file.getName() + " -> " + (bmp != null));
                                } catch (Throwable t) {
                                    android.util.Log.w("leghome.VThumb",
                                            "thumbUtil err " + file.getName() + ": " + t);
                                }
                            }
                        } else {
                            // 图片缩略必须走公共安全解码入口：原来这里先读 bounds 又新建
                            // 一个 Options 把 outWidth/outHeight 丢了，sample 恒为 1，
                            // 大图按原尺寸解出几十 MB 常驻位图，把设置页拖死甚至 OOM。
                            // Ui.decodeScaled 保留 bounds、显式置 inSampleSize=1、走 RGB_565，
                            // 与 WallpaperController 的首帧垫图同源，不在原地重写一遍。
                            bmp = Ui.decodeScaled(file.getPath(), 512);
                        }
                    } else {
                        android.util.Log.w("leghome.VThumb",
                                "resolve null/missing rel=" + relative + " file=" + file);
                    }
                } catch (Throwable t) {
                    android.util.Log.w("leghome.VThumb", "loadThumb err rel=" + relative + ": " + t);
                }
                final Bitmap result = bmp;
                UI.post(new Runnable() {
                    @Override public void run() {
                        if (relative.equals(iv.getTag()) && result != null) {
                            iv.setImageBitmap(result);
                        }
                    }
                });
            }
        });
    }

    /** 可点按的「添加视频」行，返回行交由调用方装进分组卡。
     *  2026-11-17：原长按 GET_CONTENT 的兜底撤掉 —— 车内 ROM 连 GET_CONTENT
     *  都没人应答，长按只会弹一个「没有选择器」；现在点按内部自动决定走系统
     *  选择器还是应用内自带浏览页，副文本改成说明来源与限制。 */
    private static View addVideoRow(final Activity activity) {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(activity, 16);
        box.setPadding(pad, pad, pad, pad);
        TextView title = new TextView(activity);
        title.setText("添加视频"); title.setTextColor(Ui.TEXT); Ui.textSize(title, 14);
        box.addView(title);
        TextView hint = new TextView(activity);
        hint.setText("从本机 Movies / Download 等目录选；1080P 及以下、单个不超过 128MB");
        hint.setTextColor(Ui.TEXT_FAINT); Ui.textSize(hint, 11);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-1, -2);
        hp.topMargin = Ui.dp(activity, 4);
        box.addView(hint, hp);
        box.setOnClickListener(view -> pickVideo(activity));
        return box;
    }

    private static void pickVideo(Activity activity) {
        if (busy(activity)) return;
        // m553：原车没有文件管理器，壁纸选视频直接用桌面自绘的文件管理器，跳过系统两级空白页。
        ImagePicker.pickLocal(activity, ImagePicker.VIDEO, false, 1, VIDEO);
    }

    /**
     * m242：壁纸变更的统一收口。
     *
     * 以前这里只跑 onChanged（重建设置页自己），壁纸控制器一次都收不到通知。
     * 而 m233 全局壁纸层之后 WallpaperController.resume() 开头是
     * {@code if (active) return;} —— 桌面页去设置时只走 pageLeave() 把前台页计数 -1，
     * 计数不归零，桌面那个控制器实例的 active 始终是 true。回桌面时
     * HomeActivity.applyWallpaper() → resume() 直接 return，update() 一次都不跑，
     * 新写的 wall_mode / wall_file 永远没机会被读到。
     *
     * 表现为：清空壁纸后桌面全黑，点「默认壁纸·山峦夜空」文件明明落盘了、
     * prefs 也改对了，桌面依旧全黑；只有杀进程重启才恢复。
     *
     * refreshGlobal() 是现成的立即刷新入口（内部走 refreshNow → removeCallbacks(tick)
     * + tick.run()，active 为 true 时正好可用），负一屏轮播手势一直在用它。
     * 挂在这里而不是散在 17 个调用点上：一处覆盖全部壁纸变更（导图/切视频/
     * 恢复默认/删除/清空），以后新增入口也自动带上。
     */
    private static void changed(Runnable callback) {
        if (callback != null) callback.run();
        cn.aomcarfiled.ui.WallpaperController.refreshGlobal();
    }
    private static boolean busy(Activity activity) {
        if (!WallpaperStore.importing()) return false;
        toast(activity, "壁纸正在导入，请稍候"); return true;
    }
    private static void choose(Activity activity, boolean rotate) {
        if (busy(activity)) return;
        int code = rotate ? ROTATE : PHOTO;
        // m553：原车没有文件管理器，壁纸选图直接用桌面自绘的文件管理器，跳过系统两级空白页。
        // 轮播要多选，上限沿用 WallpaperStore 的规则。
        ImagePicker.pickLocal(activity, ImagePicker.IMAGE, rotate,
                rotate ? WallpaperStore.MAX_IMAGES : 1, code);
    }
    /** m55：裁切 / 调整分辨率两层面板——先选裁切方式，再选目标长边，后台处理后回刷新。 */
    private static void resizeSheet(final Activity a, final String relative, final Runnable onChanged) {
        if (busy(a)) return;
        Sheet.show(a, "裁切 / 调整分辨率", "先缩再上屏，桌面与设置页不再被大图拖慢；失败自动保留原图",
                new Sheet.Item[]{
                        new Sheet.Item("裁齐屏幕比例（居中裁掉多余）", Ui.TEXT, () ->
                                edgeSheet(a, relative, true, onChanged)),
                        new Sheet.Item("保持原比例（只缩不裁）", Ui.TEXT, () ->
                                edgeSheet(a, relative, false, onChanged)),
                        new Sheet.Item("取消", Ui.TEXT, null)});
    }

    private static void edgeSheet(final Activity a, final String relative,
                                  final boolean crop, final Runnable onChanged) {
        final WeakReference<Activity> host = new WeakReference<>(a);
        Sheet.Item[] items = new Sheet.Item[4];
        int[] edges = {1280, 1600, 1920, 2560};
        for (int i = 0; i < edges.length; i++) {
            final int edge = edges[i];
            items[i] = new Sheet.Item("长边 " + edge + "px", Ui.TEXT, () -> {
                toast(a, "正在后台处理…");
                WallpaperStore.resizeImage(a, relative, edge, crop, (ok, message) -> {
                    Activity current = host.get();
                    if (current == null || current.isFinishing() || current.isDestroyed()) return;
                    toast(current, message);
                    WeakReference<Runnable> refresh = REFRESH.get(current);
                    changed(refresh == null ? null : refresh.get());
                });
            });
        }
        Sheet.show(a, "目标长边", crop ? "裁齐屏幕比例后把长边缩到目标" : "长边缩到目标，短边等比",
                items);
    }

    public static boolean onActivityResult(Activity activity, int request, int result, Intent data) {
        if (request == VIDEO) {
            if (result != Activity.RESULT_OK || data == null || data.getData() == null) return true;
            final WeakReference<Activity> host = new WeakReference<>(activity);
            toast(activity, "正在后台导入视频…");
            WallpaperStore.importVideo(activity, data.getData(), (ok, message) -> {
                Activity current = host.get();
                if (current == null || current.isFinishing() || current.isDestroyed()) return;
                toast(current, message);
                WeakReference<Runnable> refresh = REFRESH.get(current);
                changed(refresh == null ? null : refresh.get());
            });
            return true;
        }
        if (request != PHOTO && request != ROTATE) return false;
        if (result != Activity.RESULT_OK || data == null) return true;
        ArrayList<Uri> uris = new ArrayList<>();
        ClipData clip = data.getClipData();
        if (clip != null) {
            for (int i = 0; i < clip.getItemCount(); i++) {
                Uri uri = clip.getItemAt(i).getUri();
                if (uri != null && !uris.contains(uri)) uris.add(uri);
                if (uris.size() > WallpaperStore.MAX_IMAGES) break;
            }
        } else if (data.getData() != null) uris.add(data.getData());
        if (uris.isEmpty() || uris.size() > WallpaperStore.MAX_IMAGES || (request == PHOTO && uris.size() != 1)) {
            toast(activity, request == PHOTO ? "静态壁纸请选择一张图片" : "轮播请选择1至12张图片");
            return true;
        }
        final WeakReference<Activity> host = new WeakReference<>(activity);
        toast(activity, "正在后台导入图片…");
        WallpaperStore.importImages(activity, uris, request == ROTATE, (ok, message) -> {
            Activity current = host.get();
            if (current == null || current.isFinishing() || current.isDestroyed()) return;
            toast(current, message);
            WeakReference<Runnable> refresh = REFRESH.get(current);
            changed(refresh == null ? null : refresh.get());
        });
        return true;
    }
    /** 分组卡内的一行：底片与组内细线由 SettingsGroup 统一画，这里不自带圆角背景。 */
    private static TextView row(Activity activity, String label, Runnable click) {
        TextView text = new TextView(activity);
        text.setText(label); text.setTextColor(Ui.TEXT); Ui.textSize(text, 14);
        int pad = Ui.dp(activity, 16); text.setPadding(pad, pad, pad, pad);
        text.setOnClickListener(view -> click.run());
        return text;
    }
    /**
     * m621：单壁纸的当前图缩略卡。
     *
     * <p>为什么要有：单壁纸段原来只有一行「选择一张图片」，选完没有任何视觉反馈 ——
     * 用户不知道当前是哪张、也不方便换。这里给当前那张一张**更大的卡**（168×94dp，
     * 文件夹条是 128×72 密集横排）+ 右侧文字「当前单壁纸 · 点按裁切」，两种壁纸一眼分得开。
     *
     * <p>返回 null 时该段只留「选择一张图片」一行（设置页的 card() 会跳过 null 行）。
     * m623：不再按 `@ext:` 排除 —— 那张仍是当前壁纸，在「单壁纸」段失去缩略图说不通；
     * 与视频卡同口径，只看有没有值。
     */
    private static View singleWallCard(final Activity a, final Runnable onChanged) {
        final String cur = WallpaperStore.currentStaticFile(a);
        if (cur.length() == 0) return null;

        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        int pad = Ui.dp(a, 16);
        row.setPadding(pad, 0, pad, pad);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);

        View card = thumbCard(a, cur, false, true,
                // 红 ×：删掉这张单壁纸（文件在 filesDir 内，归本模块管）
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        WallpaperStore.removeImage(a, cur);
                        toast(a, "已删除这张单壁纸");
                        changed(onChanged);
                    }
                },
                // 点卡：进裁切面板 —— 单壁纸在 filesDir 内，resizeImage 解析得到，裁切是有效的
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        resizeSheet(a, cur, onChanged);
                    }
                }, 168, 94);
        row.addView(card);

        TextView hint = new TextView(a);
        hint.setText("当前单壁纸\n点按裁切 · 右上角 × 删除");
        hint.setTextColor(Ui.TEXT_FAINT);
        Ui.textSize(hint, 11);
        hint.setPadding(Ui.dp(a, 12), 0, 0, 0);
        row.addView(hint);
        return row;
    }

    /**
     * m621（用户「单视频也如此」）：单视频的当前片首帧卡，与单壁纸那张同构。
     *
     * <p>数据用 {@code videoFile(c)}（= videoList()[videoIndex()] 的投影）。
     * 若当前播的是 `@ext:`（文件夹池里的视频），不显示这张卡 —— 那属于「文件夹壁纸」，
     * 与单壁纸处理 `@ext:` 的口径一致，否则两边会各显示一次同一段视频。
     *
     * <p>文件夹条是 128×72 密集横排，这张是 168×94 + 右侧文字，两种壁纸一眼分得开。
     */
    private static View singleVideoCard(final Activity a, final Runnable onChanged) {
        final String cur = WallpaperStore.videoFile(a);
        // m623：原来这里还排除了 @ext: 前缀，是错的 —— 文件夹池里的路径是原生绝对路径
        // （不带 @ext:），那条排除永远不会命中，真正让卡消失的是 videoFile 的越界回落。
        // 现在视频卡与图片卡口径一致：只看「当前视频」有没有值。
        if (cur.length() == 0) return null;

        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        int pad = Ui.dp(a, 16);
        row.setPadding(pad, 0, pad, pad);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);

        View card = thumbCard(a, cur, true, true,
                // 红 ×：从列表里删掉这条（含文件与首帧缓存）
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        int idx = -1;
                        java.util.List<String> list = WallpaperStore.videoList(a);
                        for (int i = 0; i < list.size(); i++) {
                            if (cur.equals(list.get(i))) { idx = i; break; }
                        }
                        if (idx >= 0) {
                            WallpaperStore.removeVideoAt(a, idx);
                            toast(a, "已删除这条视频");
                            changed(onChanged);
                        }
                    }
                },
                // 点卡：进视频组现有的首帧条（想换就点那一张），这里只做提示
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        toast(a, "当前单视频 · 换片请点下方缩略条或「添加视频」");
                    }
                }, 168, 94);
        row.addView(card);

        TextView hint = new TextView(a);
        hint.setText("当前单视频\n右上角 × 删除");
        hint.setTextColor(Ui.TEXT_FAINT);
        Ui.textSize(hint, 11);
        hint.setPadding(Ui.dp(a, 12), 0, 0, 0);
        row.addView(hint);
        return row;
    }

    /**
     * m619：文件夹壁纸的目录行 —— 用户必须看得见"图放哪"，否则缩略图空了只会以为坏了。
     * 点它弹路径与用法，不用去文件管理里猜。
     */
    private static View folderDirRow(final Activity a, final String kind, final String dir) {
        return row(a, kind + "文件夹 · " + shortDir(dir), () -> Sheet.show(a,
                kind + "文件夹",
                "把" + kind + "放进这个目录即可，壁纸会自动轮换：\n" + dir,
                new Sheet.Item("知道了", Ui.ACCENT, () -> { })));
    }

    /**
     * m619：空池占位。原来池子空时缩略条直接 return null，整条从界面上消失 ——
     * 用户看到的是"文件夹壁纸没有缩略图"，而不是"文件夹里还没东西"。
     */
    private static View folderEmptyRow(final Activity a, final String kind, final String dir) {
        View v = row(a, "文件夹里还没有" + kind + " · 点此看目录", () -> Sheet.show(a,
                kind + "文件夹",
                "把" + kind + "放进这个目录即可，壁纸会自动轮换：\n" + dir,
                new Sheet.Item("知道了", Ui.ACCENT, () -> { })));
        v.setAlpha(0.6f);
        return v;
    }

    /** 目录只显示末两段，完整路径在弹窗里给（车上横屏放不下长路径）。 */
    private static String shortDir(String dir) {
        if (dir == null || dir.length() == 0) return "";
        int i = dir.lastIndexOf('/');
        if (i <= 0) return dir;
        int j = dir.lastIndexOf('/', i - 1);
        return j < 0 ? dir.substring(i + 1) : dir.substring(j + 1);
    }

    private static void toast(Activity activity, String message) {
        Toast.makeText(activity, message, Toast.LENGTH_SHORT).show();
    }
}
