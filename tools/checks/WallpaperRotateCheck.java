/**
 * m618：轮播语义整理（间隔 0 = 视频播完切）+ 删文件夹轮换开关 + 歌词默认墨色。
 *
 * <p>四条用户要求各有一组断言，钉住"语义"而不是实现细节：
 * ① 间隔 0 必须是合法值（旧实现夹到 15，0 根本设不进去）；
 * ② 间隔 0 时视频不循环、播完回调切下一个（循环播时 onCompletion 不触发，
 *    所以这两个必须成对出现）；
 * ③ 文件夹轮换开关删除 → 轮播恒读文件夹（方法恒 true、设置页无该行）；
 * ④ 负一屏歌词与桌面同口径（onCard=true）→ 白天黑 / 夜间白。
 */
public final class WallpaperRotateCheck {

    private static int passed, failed;

    public static void main(String[] args) {
        String store = src("app/src/main/java/cn/aomcarfiled/data/WallpaperStore.java");
        String ctrl = src("app/src/main/java/cn/aomcarfiled/ui/WallpaperController.java");
        String video = src("app/src/main/java/cn/aomcarfiled/ui/VideoWallpaper.java");
        String settings = src("app/src/main/java/cn/aomcarfiled/ui/WallpaperSettings.java");
        String garden = src("app/src/main/java/cn/aomcarfiled/garden/GardenView.java");
        String ui = src("app/src/main/java/cn/aomcarfiled/ui/Ui.java");

        // ① 间隔 0 合法
        check("间隔允许 0（读取不再夹到 15）",
                store.contains("Math.max(0, Math.min(3600, prefs(c).getInt(\"wall_interval_seconds\""));
        check("写入也允许 0",
                store.contains("Math.max(0, Math.min(3600, seconds))"));
        check("间隔 0 → nextDelayMillis 返回 0（不按时间续命）",
                store.contains("if (interval <= 0L) return 0L;"));

        // ② 视频播完切
        check("VideoWallpaper 有 loop 开关（间隔 0 时 setLooping(false)）",
                video.contains("private boolean loop = true;") && video.contains("setLooping(loop);"));
        check("VideoWallpaper 挂 completion 回调，且只在 !loop 时触发",
                video.contains("setOnCompletionListener") && video.contains("if (!loop && onFinished != null)"));
        check("控制器按间隔决定循环/播完切，并推进视频下标",
                ctrl.contains("video.setLoop(byTime)") && ctrl.contains("video.setOnFinished(")
                        && ctrl.contains("WallpaperStore.setVideoIndex(activity,"));
        check("tick 只在 delay>0 时续命（0 不空转）",
                ctrl.contains("long delay = WallpaperStore.nextDelayMillis(activity);")
                        && ctrl.contains("if (delay > 0L) main.postDelayed(this, delay);"));

        // ③ 文件夹轮换开关删除
        check("图片轮换恒读文件夹（folderRotate 恒 true）",
                store.contains("public static boolean folderRotate(Context c) {\n        return true;\n    }"));
        check("视频轮换恒读文件夹（videoFolderRotate 恒 true）",
                store.contains("public static boolean videoFolderRotate(Context c) {\n        return true;\n    }"));
        // 只钉"活代码里没有这两行"，注释里记着"已删"是应该留下的
        check("设置页已无「文件夹轮换」两行（活代码）",
                !settings.contains("row(activity, \"图片文件夹轮换")
                        && !settings.contains("row(activity, \"视频文件夹轮换"));
        check("设置页无 folderOn 分支（不再按开关切换图片组）",
                !settings.contains("boolean folderOn ="));

        // ④ 歌词墨色
        check("负一屏歌词按 onCard 口径取色（白天黑/夜间白）",
                garden.contains("Ui.lyricColor(Prefs.lyricColor(c), true)"));
        check("负一屏歌词引擎同步 onCard(true)",
                garden.contains("lyricRows.setOnCard(true)"));
        check("onCard 下不再描边（黑字描深边会发脏）",
                garden.contains("lyricRows.setOutline(0f,"));
        check("墨色常量仍是 白天 #2A2A2A / 夜间 #F0F0F0",
                src("app/src/main/java/cn/aomcarfiled/data/LyricInkPolicy.java")
                        .contains("CARD_DAY_INK = 0xFF2A2A2A")
                        && src("app/src/main/java/cn/aomcarfiled/data/LyricInkPolicy.java")
                        .contains("NIGHT_INK = 0xFFF0F0F0"));

        // ---------- m619：壁纸分 2 种（单壁纸 / 文件夹壁纸）+ 缩略图 + 空池占位 ----------
        check("图片壁纸拆成两段（单壁纸 / 文件夹壁纸）",
                settings.contains("\"图片壁纸 · 单壁纸\"") && settings.contains("\"图片壁纸 · 文件夹壁纸\""));
        check("视频壁纸拆成两段（单壁纸 / 文件夹壁纸）",
                settings.contains("\"视频壁纸 · 单壁纸\"") && settings.contains("\"视频壁纸 · 文件夹壁纸\""));
        check("文件夹段显示目录（用户要看得见图放哪）",
                settings.contains("folderDirRow(activity,") && settings.contains("shortDir("));
        check("空池不再整条消失，改成占位行",
                settings.contains("folderEmptyRow(activity,") && settings.contains("文件夹里还没有"));
        check("缩略条空了走占位而不是返回 null 就不管",
                settings.contains("imageStrip != null ? imageStrip : folderEmptyRow")
                        && settings.contains("videoStrip != null ? videoStrip : folderEmptyRow"));
        check("点缩略图 = 从这张开始轮播（不退清单壁纸）",
                settings.contains("WallpaperStore.startRotationAt(a, slot)")
                        && store.contains("public static void startRotationAt(Context c, int index)")
                        && store.contains(".putLong(\"wall_rotation_at\", System.currentTimeMillis())"));

        // ---------- m620：单壁纸空态兜底 + 点文件夹缩略图必须切 ROTATE ----------
        check("点文件夹缩略图顺带切到 ROTATE（否则停在单壁纸且无图）",
                store.contains("public static void startRotationAt(Context c, int index)")
                        && store.contains("putInt(\"wall_mode\", ROTATE)"));
        check("PHOTO/ROTATE 且一张图都没有 → 回落动画壁纸（不给黑屏）",
                store.contains("&& Prefs.wallFile(c).length() == 0) return SCENE;"));
        check("wall_file 空但列表有图 → 取首张（不留空串）",
                store.contains("String cur = Prefs.wallFile(c);\n        if (cur.length() > 0) return cur;\n        String[] fs = files(c);\n        return fs.length > 0 ? fs[0] : \"\";"));

        check("列表键丢了 → 从磁盘自愈（扫 files/wallpapers 并写回列表+当前文件）",
                store.contains("healFilesFromDisk")
                        && store.contains("String[] parsed = parseFiles(")
                        && store.contains("return healFilesFromDisk(c);")
                        && store.contains("putString(\"wall_file\", out[0])"));

        // ---------- m621：单壁纸也要有缩略图，且与文件夹条区分 ----------
        check("单壁纸段接入当前图缩略卡",
                settings.contains("singleWallCard(activity, onChanged)")
                        && settings.contains("private static View singleWallCard("));
        check("尺寸与文件夹条不同（168×94 vs 128×72）",
                settings.contains(", 168, 94)") && settings.contains("onTap, 128, 72);"));
        check("单壁纸卡带文字标签（一眼分清两种壁纸）",
                settings.contains("当前单壁纸"));
        check("单壁纸卡可裁切（filesDir 内才有效）",
                settings.contains("resizeSheet(a, cur, onChanged)"));
        check("单壁纸卡可删除（红 ×，与文件夹图不可删区分）",
                settings.contains("WallpaperStore.removeImage(a, cur)"));

        // ---------- m621b：单视频同样给卡，与文件夹条区分 ----------
        check("视频单壁纸段接入当前片首帧卡",
                settings.contains("singleVideoCard(activity, onChanged)")
                        && settings.contains("private static View singleVideoCard(")
                        && settings.contains("\"视频壁纸 · 单壁纸\", addVideo, singleVideo,"));
        check("单视频卡与单壁纸同尺寸（168×94），与文件夹条（128×72）分开",
                settings.contains("}, 168, 94);") && settings.contains("onTap, 128, 72);"));
        check("单视频卡带文字标签",
                settings.contains("当前单视频"));
        check("单视频卡可删（走 removeVideoAt，连文件与首帧缓存一起清）",
                settings.contains("WallpaperStore.removeVideoAt(a, idx)"));
        // m623：@ext: 排除是错的（池路径不带该前缀，永不命中；真凶是 videoFile 越界回落）
        check("视频卡只看有没有值，不按 @ext: 排除",
                settings.contains("final String cur = WallpaperStore.videoFile(a);")
                        && settings.contains("if (cur.length() == 0) return null;")
                        && !settings.contains("cur.startsWith(cn.aomcarfiled.data.WallpaperFolderPolicy.EXT_PREFIX)) return null;"));

        check("videoFile 越界按轮播取模收敛，不回落空值",
                store.contains("int wrapped = list.size() > 0 ? Math.abs(idx) % list.size() : 0;")
                        && store.contains("return list.get(wrapped);"));

        System.out.println("SUMMARY wallpaper_rotate " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }

    private static String src(String rel) {
        try {
            return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(rel)),
                    java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) { return ""; }
    }

    private static void check(String n, boolean ok) {
        if (ok) { passed++; System.out.println("PASS " + n); }
        else { failed++; System.out.println("FAIL " + n); }
    }
}
