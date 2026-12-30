import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * m580：夜景动画壁纸（程序化绘制，参考 usehallmark.com/themes/ribbon 的 night.js）。
 *
 * 断言锚定「需求」而不是复述常量：模式是否独立、静态层是否烘焙、绘制期是否零分配、
 * 三层景深/列车/地平线是否照站点参数、帧调度是否 30fps 且能停、本批是否只启用夜景。
 */
public final class NightSceneCheck {
    private static int passed, failed;

    private static void check(String name, boolean ok) {
        if (ok) { passed++; System.out.println("PASS " + name); }
        else { failed++; System.out.println("FAIL " + name); }
    }

    private static String src(String rel) {
        try {
            return new String(Files.readAllBytes(Paths.get(rel)), StandardCharsets.UTF_8);
        } catch (Throwable t) {
            return "";
        }
    }

    /** 取一个方法体（从签名到下一个顶格四空格闭合括号），用来断言"这段里没有 new"。 */
    private static String body(String s, String signature) {
        int i = s.indexOf(signature);
        if (i < 0) return "";
        int j = s.indexOf("\n    }", i);
        return j > i ? s.substring(i, j) : s.substring(i);
    }

    public static void main(String[] args) {
        String store = src("app/src/main/java/cn/aomcarfiled/data/WallpaperStore.java");
        String scene = src("app/src/main/java/cn/aomcarfiled/ui/NightSceneWallpaper.java");
        String ctrl = src("app/src/main/java/cn/aomcarfiled/ui/WallpaperController.java");
        String settings = src("app/src/main/java/cn/aomcarfiled/ui/WallpaperSettings.java");
        String palette = src("app/src/main/java/cn/aomcarfiled/data/ScenePalette.java");

        // ① 独立模式：不能挂在 VIDEO 上（那条链路是 MediaPlayer + Surface，动画壁纸一个都用不到）
        check("m580 · 动画壁纸是独立模式 SCENE，与 VIDEO 并列",
                store.contains("SCENE = 6")
                        && store.contains("Math.min(SCENE, mode)"));

        // ② 烘焙期/绘制期分离 + 半分辨率静态层（2G 红线：整屏 ARGB 3.52MB → 半屏 0.88MB）
        /*
         * m617：静态层烘焙比例由 1f 降到 0.5f（读带宽 44MB/s → 11MB/s）。
         * 断言改成"按 TERRAIN_SCALE 缩放烘焙"，不写死比例 —— 比例是性能参数，
         * 会随真车再调；被钉住的是"烘焙期一次、绘制期一次贴图"这个结构。
         */
        check("m584/m772 · 静态层按 TERRAIN_SCALE 烘焙（全分辨率），与绘制期分离",
                scene.contains("TERRAIN_SCALE = 1.0f")
                        && scene.contains("Math.round(w * TERRAIN_SCALE)")
                        && scene.contains("g.scale(s, s);")
                        && scene.contains("bakeTerrain(")
                        && scene.contains("bakeSprite(")
                        && scene.contains("Bitmap.Config.ARGB_8888"));

        String draw = body(scene, "public void draw(Canvas cv, Rect bounds)");
        String rain = body(scene, "private void drawRain(");
        String bakeRain = body(scene, "private void bakeRain(");
        check("m580/m657 · 绘制期零分配（draw/drawRain 里没有 new，雨改瓦片无 Path）",
                draw.length() > 0 && rain.length() > 0
                        && !draw.contains("new ")
                        && !rain.contains("new ")
                        && scene.contains("private final Bitmap[] rainTiles")
                        && !rain.contains("drawPath(")
                        && !rain.contains("drawLine(")
                        && rain.contains("cv.drawRect("));

        // ③ 雨：三层景深照站点 DEPTH 表；m657 改预烘无缝瓦片 + BitmapShader REPEAT
        check("m586 · 雨线宽按 1x 屏修正（站点 0.55 是 dpr2 值，照搬会消失）",
                scene.contains("0.8f, 1.05f, 1.35f"));
        check("m657 · 雨：三层景深参数保留，颗数按 面积/10000 折算到 384 瓦片",
                scene.contains("12f, 24f, 43f")
                        && scene.contains("48f, 84f, 138f")
                        && scene.contains("0.09f, 0.15f, 0.24f")
                        && scene.contains("RAIN_TILE = 384")
                        && scene.contains("w * h / 10000")
                        && bakeRain.contains("Bitmap.createBitmap(RAIN_TILE, RAIN_TILE")
                        && bakeRain.contains("new BitmapShader(rainTiles[d], Shader.TileMode.REPEAT"));
        check("m657 · 雨纹绘制：绝对时间相位 + BitmapShader REPEAT 每层一次 drawRect",
                rain.contains("pRainTile.setShader(sh)")
                        && rain.contains("cv.drawRect(bounds.left - tx")
                        && rain.contains("now % periodY")
                        && rain.contains("now % periodX"));

        /*
         * ④ m585（用户「空中的雾拉，效果更差」）：风线整组撤掉。
         *
         * 5 条 6px 宽、alpha .16 的长线飘在空中，叠上贴脊雾带之后整片天空都是横向
         * 拉丝 —— 这是"雾被拉"的主因。断言反过来钉住：不许再出现风线。
         */
        check("m585 · 无风线（空中的横向拉丝已移除）",
                !scene.contains("drawWind")
                        && !scene.contains("pWindSoft")
                        && !scene.contains("WINDS"));

        // ⑤ 列车：6 节 × 5 扇窗、周期与行程都 30s（m681 无空档）、两端淡入淡出
        check("m681 · 列车 6节×5窗、行程覆盖整个 30s 周期（空档归零）、两端淡入淡出",
                scene.contains("TRAIN_PERIOD_MS = 30000")
                        && scene.contains("TRAIN_TRAVEL_MS = 30000")
                        && scene.contains("car < 6")
                        && scene.contains("k < 5")
                        && scene.contains("idx % 9 != 4 && idx % 13 != 7")
                        && scene.contains("p * 12f"));
        /*
         * m681：切页「后撤一步」的真根因是 6s 空档造成的周期边界可见跳变
         * （车尾在右端只露 10px → return 消失 → 下一班车头在左端露 138px）。
         * 行程拉满整周期后，边界两侧靠 fade 归零衔接，必须没有空档 return。
         */
        check("m681 · 行程覆盖整周期，无空档 return（周期边界靠 fade 衔接）",
                !body(scene, "private void drawTrain(").contains("life > TRAIN_TRAVEL_MS")
                        && scene.contains("TRAIN_TRAVEL_MS = 30000"));

        // ⑥ 大地：地平线 62%，两层种子噪声山脊（种子 11/29，站点原值）
        // m583：雾改成贴脊带、地平线加 1px 亮线、列车经过时地平线暖光呼吸
        check("m585 · 雾只在地平线一条窄带（hz-3dp ~ hz+9dp）+ 接缝线仍在",
                !scene.contains("mistAlongRidge")
                        && scene.contains("hz - 3f * density")
                        && scene.contains("hz + 9f * density")
                        && scene.contains("g.drawLine(0f, hz, W, hz, bStroke)"));
        check("m583 · 列车经过时地平线暖光呼吸（每帧只 1 次 drawRect）",
                scene.contains("pLight.setAlpha((int) (255f * 0.055f * fade))")
                        && body(scene, "private void drawTrain(").contains("cv.drawRect(bounds.left"));

        // ⑥ 大地：地平线 62%，两层种子噪声山脊（种子 11/29，站点原值）
        check("m584 · 第三层远山补空气透视（seed 7，融进天光）",
                scene.contains("noise(7)") && scene.contains("520f, 6f, 40f"));
        check("m584/m657 · 列车倒影保留；车体与倒影改子像素 translate（不再 Math.round 取整）",
                scene.contains("trainRefl")
                        && body(scene, "private void drawTrain(").contains("drawBitmap(trainRefl")
                        && body(scene, "private void drawTrain(").contains("cv.translate(l, t)")
                        && !scene.contains("Math.round(bounds.left + x - padPx)"));

        check("m586 · 地平线 42%（参考帧实测 y=303/720）+ 种子噪声山脊",
                scene.contains("HORIZON = 0.42f")
                        && scene.contains("noise(11)")
                        && scene.contains("noise(29)")
                        && scene.contains("fbm("));

        /*
         * m588（用户「整体显黑，只有山峰区域有点亮度」）：
         * 天空由两档渐变（=一块近黑）扩成五档等梯度天幕，平原由三段扩成四档等梯度。
         * 断言锚在**停靠点数组**上，而不是某个色值：色值会随调色微调，层数和位置不会。
         */
        check("m588 · 天幕五档等梯度（天顶→上中天→中天→霞带→地平线，相邻层差 4~5）",
                scene.contains("new float[]{0f, 0.34f, 0.64f, 0.87f, 1f}")
                        && scene.contains("new int[]{pal.skyTop, pal.skyUpper, pal.skyMid, pal.skyNear, pal.skyLow}")
                        && palette.contains("skyUpper")
                        && palette.contains("skyNear"));
        check("m588 · 平原四档等梯度（L26→20.4→14.8→9.2），地面不再是一块黑",
                scene.contains("new float[]{0f, 0.33f, 0.66f, 1f}")
                        && scene.contains("new int[]{pal.plainHaze, pal.plainTop, pal.plainMid, pal.plainBot}")
                        && palette.contains("plainHaze"));

        /*
         * m589（用户「制作白天动画」）：色板原来恒定返回 NIGHT。
         * 现在按 NightMode 判昼夜；日景多一层日晕（pal.sun，夜间为 0）。
         * 断言锚在"判昼夜 + 日晕字段 + 日景色板五档"这三件事上。
         */
        check("m589 · 白天动画启用：pick() 按 NightMode 判昼夜，key 变化触发重新烘焙",
                palette.contains("NightMode.isNight(c) ? NIGHT : DAY")
                        && palette.contains("key 1 = 夜、2 = 日"));
        check("m589 · 日晕只白天有（pal.sun；夜间 alpha=0 时 glow 直接返回，不建 shader）",
                palette.contains("public final int sun;")
                        && palette.contains("0x00000000,                              // m589 日晕：夜里没有")
                        && scene.contains("glow(g, 0.62f * W, hz, 0.46f * W, 110f * density, pal.sun)"));

        // ⑦ 帧调度：桌面只画静态帧（壁纸层 96% 被卡片挡住，30fps 白烧整窗重绘）；
        //    动画只在负一屏的独立层里跑，且 tick 必须「先续命再 invalidate」
        String backdrop = src("app/src/main/java/cn/aomcarfiled/ui/SceneBackdropView.java");
        // m654：场景改成全进程共享实例，Background 分支的入口从 scene.draw 变为
        // sharedScene(activity).draw（同一份实例），语义仍是「桌面背景只画静态帧、不跑循环」。
        check("m580 · 桌面不跑帧循环（静态帧，避免整窗 30fps 重绘）",
                !ctrl.contains("sceneTick")
                        && ctrl.contains("mode == WallpaperStore.SCENE")
                        && (ctrl.contains("scene.draw(canvas, bounds)")
                                || ctrl.contains("sharedScene(activity).draw(canvas, bounds)")));
        check("m657 · 场景层 Choreographer vsync 30fps：先续帧再 invalidate、可见性自愈",
                backdrop.contains("Choreographer.FrameCallback")
                        && backdrop.contains("FRAME_INTERVAL_NS = 1_000_000_000L / 30L")
                        && backdrop.indexOf("scheduleFrame();")
                        < backdrop.indexOf("dynamicLayer.invalidate();", backdrop.indexOf("scheduleFrame();"))
                        && backdrop.contains("onWindowVisibilityChanged")
                        && backdrop.contains("public void release()"));

        // ⑧ 本批只交夜景：用户「先做夜景版确定效果」，日景色板留着但 pick 恒定夜色
        /*
         * m589 取代 m580 的「先做夜景」临时口径：pick() 不再恒返回 NIGHT，
         * 而是按 NightMode 判昼夜。这条断言反过来了——要校验"日景真的接上了"。
         */
        check("m589 · 昼夜双场景：pick() 按 NightMode 返 DAY/NIGHT，日景色板结构对齐（五档天幕 + 日晕）",
                palette.contains("NightMode.isNight(c) ? NIGHT : DAY")
                        && palette.contains("public static final ScenePalette DAY")
                        && palette.contains("public final int sun;")
                        && !palette.contains("return NIGHT;"));

        /*
         * m590（用户「白天蓝天青山绿水这样」）：日景从"把夜色洗白的灰"换成自然色轴。
         * 断言锚在**色相关系**上：天顶的蓝必须比红高出一大截、山的绿必须压过红和蓝、
         * 水的绿要高于红。只锚三个十六进制值，不做整段文本比对 —— 具体色号会微调，
         * 但"天是蓝的、山是绿的、水是绿的"这条不许变。
         */
        /*
         * m591（用户「拖动小白条会导致动画卡住」=「桌面的场景壁纸不动了」）：
         * 桌面壁纸原先画在窗口背景里，只有窗口背景失效才重画 —— 实测空闲 1 帧/秒、
         * 最长 45 秒不重画，拖动白条期间也只有 1~2 帧。修法是照负一屏 m580 的同一套，
         * 给桌面单开一层 SceneBackdropView 自己按 33ms 驱动。
         *
         * 断言锚"结构关系"，不锚帧率（帧率要真机测，见 DEV-SUMMARY）：
         *   · 场景层能接宿主的实例（setScene）并自己画罩子（setShade）；
         *   · 桌面把这一层挂在 index 0；
         *   · 控制器在场景层存在时**不再自己画**（否则一帧画两遍）；
         *   · 销毁顺序是"先停层、再让控制器放场景"，反过来会画到 recycled 位图。
         */
        String controllerSrc = src("app/src/main/java/cn/aomcarfiled/ui/WallpaperController.java");
        String homeSrc = src("app/src/main/java/cn/aomcarfiled/HomeActivity.java");
        check("m591 · 桌面场景单开动画层：共享场景实例 + 控制器让路 + 销毁先停层",
                backdrop.contains("public void setScene(NightSceneWallpaper shared)")
                        && backdrop.contains("public void setShade(float overlayAlpha, float dimAlpha)")
                        && backdrop.contains("NightMode.isNight(getContext())")
                        && homeSrc.contains("chromeOverlay.addView(sceneBackdrop, 0")
                        && homeSrc.contains("sceneBackdrop.setScene(wallpaperController.sceneForView())")
                        && controllerSrc.contains("public void setSceneInView(boolean inView)")
                        && controllerSrc.contains("if (sceneInView) return;")
                        && homeSrc.indexOf("sceneBackdrop.release();") < homeSrc.indexOf("wallpaperController.destroy();"));

        check("m590 · 日景是蓝天/青山/绿水：天顶蓝>红、山绿压过红与蓝、水绿>红",
                palette.contains("0xFF1B4E9B, 0xFF2E6FBE, 0xFF5C9CD8, 0xFF94C6E8, 0xFFC9E2F2")
                        && palette.contains("0xFF5F8F73, 0xFF97BAA1")   // 远山：绿青
                        && palette.contains("0xFF2A5436, 0xFF1F4029")   // 近山：森林深绿
                        && palette.contains("0xFF8AC2BE, 0xFF4E9C96, 0xFF34766F, 0xFF26554F"));  // 绿水

        // ⑨ 负一屏是唯一有大面积可见性的位置（桌面实测壁纸层只露 3.54%）
        String garden = src("app/src/main/java/cn/aomcarfiled/garden/GardenView.java");
        String gardenAct = src("app/src/main/java/cn/aomcarfiled/GardenActivity.java");
        check("m580/m682 · 负一屏：不自建第二层场景，透出主页单一场景层并让开不透明底色",
                !gardenAct.contains("new cn.aomcarfiled.ui.SceneBackdropView(this)")
                        && !homeSrc.contains("if (!toGarden) applySceneLayer()")
                        && gardenAct.contains("view.setSceneOn(on)")
                        && garden.contains("setSceneOn(")
                        && garden.contains("getBackground() == null && !sceneOn"));
        check("m580 · 负一屏不再自己画场景（避免整页 30fps 重绘，实测 2fps→30fps）",
                !garden.contains("NightSceneWallpaper")
                        && !garden.contains("sceneTick"));

        // ⑩ 设置页：独占开关 + 开着时把图片/视频入口收起（口径同 m549）
        check("m580 · 设置页独占开关，开着时收起图片组",
                settings.contains("动画壁纸（夜景 / 日景）")
                        && settings.contains("!videoMode && !sceneMode")
                        && settings.contains("WallpaperStore.SCENE"));

        System.out.println("SUMMARY night_scene " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }
}