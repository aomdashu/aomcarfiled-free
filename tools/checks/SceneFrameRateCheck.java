/**
 * m616：场景动画帧率下调（30fps → 12fps）。
 * m657：m654 拆层 + 雨改预烘瓦片后改回 Choreographer vsync 30fps；
 *       火车改子像素平移，不再每帧 Math.round 取整。
 *
 * <p>历史根因（m616）：视频走 MediaPlayer → SurfaceView overlay（SurfaceFlinger
 * 直接叠，几乎零成本），场景动画曾每帧把整张桌面窗口重绘一遍。m654 已拆成
 * 静态地形 / 动态雨列车 / 遮罩三层，m657 再把动态层每帧的 6 次全屏 Path 描边
 * 换成 3 次雨纹 drawRect，才把预算腾回 30fps。
 */
public final class SceneFrameRateCheck {

    private static int passed, failed;

    public static void main(String[] args) {
        String s = src("app/src/main/java/cn/aomcarfiled/ui/SceneBackdropView.java");

        check("m657 · 目标 30fps（FRAME_INTERVAL_NS = 1e9 / 30）",
                s.contains("FRAME_INTERVAL_NS = 1_000_000_000L / 30L"));
        check("m657 · 改 Choreographer vsync 帧回调，不再 Handler.postDelayed(83ms)",
                s.contains("Choreographer.FrameCallback")
                        && s.contains("postFrameCallback(frameCallback)")
                        && !s.contains("postDelayed(this, FRAME_MS)")
                        && !s.contains("FRAME_MS = 83"));
        check("m657 · 帧回调按时间戳跳帧（30Hz/60Hz 屏落在同一目标帧率）",
                s.contains("frameTimeNanos - lastFrameNanos < FRAME_INTERVAL_NS - 2_000_000L")
                        && s.contains("scheduleFrame();"));
        check("m657 · 先排下一帧再 invalidate（顺序不能反）",
                s.indexOf("scheduleFrame();") < s.indexOf("dynamicLayer.invalidate();",
                        s.indexOf("scheduleFrame();")));
        check("m657 · 注释保留 vsync / 12fps→30fps 的带宽根因说明",
                s.contains("vsync") && s.contains("12fps") && s.contains("30fps"));
        check("m654 拆三层：静态地形 / 动态雨列车 / 遮罩，只有动态层每帧 invalidate",
                s.contains("extends FrameLayout")
                        && s.contains("terrainLayer")
                        && s.contains("dynamicLayer")
                        && s.contains("shadeLayer")
                        && s.contains("dynamicLayer.invalidate();"));

        // m617：静态层半分辨率
        String scene = src("app/src/main/java/cn/aomcarfiled/ui/NightSceneWallpaper.java");
        check("静态层烘焙比例 = 0.5（读带宽 44MB/s → 11MB/s）",
                scene.contains("private static final float TERRAIN_SCALE = 0.5f;"));
        check("烘焙按比例缩放（bake 里 g.scale(s,s)，不是只改 Bitmap 尺寸）",
                scene.contains("float s = bw / (float) w;") && scene.contains("g.scale(s, s);"));
        check("贴图仍是一次 drawBitmap 铺满 bounds（放大交给 FILTER_BITMAP）",
                scene.contains("dst.set(bounds);") && scene.contains("cv.drawBitmap(terrain, null, dst, pImage);"));

        // m657：雨纹瓦片 + 火车子像素
        check("m657 · 雨改三层 384 无缝瓦片 + BitmapShader REPEAT（每层一次 drawRect）",
                scene.contains("RAIN_TILE = 384")
                        && scene.contains("rainTiles")
                        && scene.contains("rainShaders")
                        && scene.contains("new BitmapShader(rainTiles[d], Shader.TileMode.REPEAT")
                        && scene.contains("cv.drawRect(bounds.left - tx"));
        check("m657 · 雨改绝对时间相位（掉帧不再忽快忽慢）",
                scene.contains("now % periodY") && scene.contains("now % periodX"));
        check("m657 · 火车子像素平移：canvas.translate(l, t) 替代 Math.round 目标框",
                scene.contains("cv.translate(l, t)")
                        && scene.contains("cv.translate(rl, rt)")
                        && !scene.contains("Math.round(bounds.left + x - padPx)"));

        // m654：静态/动态分层 + 共享场景 + 切页过渡暂停
        String backdrop = src("app/src/main/java/cn/aomcarfiled/ui/SceneBackdropView.java");
        check("m654 静态层与动态层独立绘制入口",
                scene.contains("public boolean drawTerrain(Canvas cv, Rect bounds)")
                        && scene.contains("public void drawDynamic(Canvas cv, Rect bounds)"));
        String ctrl = src("app/src/main/java/cn/aomcarfiled/ui/WallpaperController.java");
        check("m654 全进程一份共享场景（不重复烘焙）",
                ctrl.contains("sSharedScene")
                        && ctrl.contains("public static NightSceneWallpaper sharedScene(Context c)"));
        String garden = src("app/src/main/java/cn/aomcarfiled/GardenActivity.java");
        check("m682 负一屏复用主页单一场景层（不自建第二份避免返回旧帧倒退）",
                !garden.contains("new cn.aomcarfiled.ui.SceneBackdropView(this)")
                        && !garden.contains("page.addView(sceneBackdrop, 0,")
                        && garden.contains("view.setSceneOn(on)"));
        String home = src("app/src/main/java/cn/aomcarfiled/HomeActivity.java");
        check("m654/m682 切页过渡暂停场景并在启动半透明子页后恢复",
                home.contains("pauseSceneForTransition()")
                        && home.contains("applySceneLayer();")
                        && !home.contains("if (!toGarden) applySceneLayer()"));

        // m668：负一屏导航卡顶部对齐时间字形上沿——取锚点，不再写死 20dp
        String gv = src("app/src/main/java/cn/aomcarfiled/garden/GardenView.java");
        check("m668 时间字形上沿锚点与 drawHead 共用字号/基线公式",
                gv.contains("public float timeGlyphTopPx()")
                        && gv.contains("w * 0.24f / unit")
                        && gv.contains("h * 0.22f")
                        // m683 起按 2G 红线改走 ascent()，与 FontMetrics.ascent 同值但零分配；
                        // 断言锚定「用字形上沿」的需求，不锚定具体取法。
                        && (gv.contains("pTime.ascent()") || gv.contains("getFontMetrics().ascent")));
        String gardenAct = src("app/src/main/java/cn/aomcarfiled/GardenActivity.java");
        check("m668 导航卡 topMargin 布局期覆盖为时间锚点（非仅初始 20dp）",
                gardenAct.contains("Math.round(view.timeGlyphTopPx())")
                        && gardenAct.contains("navLp.topMargin = top;")
                        && gardenAct.indexOf("navLp.topMargin = top;")
                                > gardenAct.indexOf("npParams.topMargin = Ui.dp(this, 20)"));
        System.out.println("SUMMARY scene_frame_rate " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }

    private static String src(String rel) {
        try {
            return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(rel)),
                    java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) { return ""; }
    }

    private static void check(String n, boolean ok) {
        if (ok) passed++;
        else { failed++; System.out.println("FAIL " + n); }
    }
}
