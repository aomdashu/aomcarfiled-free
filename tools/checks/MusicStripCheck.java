import cn.aomcarfiled.data.MusicStripPolicy;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/** m155：底栏音乐区纯策略——键几何/歌名区/命中判定（m152 区口径 + m155 歌名增强）。 */
public class MusicStripCheck {
    private static int passed, failed;

    private static void ok(String name, boolean cond) {
        if (cond) { passed++; System.out.println("  ok  " + name); }
        else { failed++; System.out.println("  FAIL " + name); }
    }

    private static String src(String rel) {
        try {
            return new String(Files.readAllBytes(Paths.get(rel)), StandardCharsets.UTF_8);
        } catch (Throwable t) {
            return "";
        }
    }

    public static void main(String[] args) {
        ok("常量：键内衬 8 / 触摸余量 6 / 主键 1.25 / 歌名区 176 / 封面 56 / 缝 8 / 进度线 3 / HIT_TITLE 3",
                MusicStripPolicy.PAD_DP == 8 && MusicStripPolicy.TOUCH_SLACK_DP == 6
                        && MusicStripPolicy.MID_SCALE == 1.25f
                        && MusicStripPolicy.TITLE_DP == 176
                        && MusicStripPolicy.ART_DP == 56
                        && MusicStripPolicy.ART_GAP_DP == 8
                        && MusicStripPolicy.PROG_DP == 3
                        && MusicStripPolicy.HIT_TITLE == 3);
        // 密度尺度 1.0：keyHalf(112) = 48；keysWidth = 384；titleWidth = 176；zoneWidth = 560
        float sc = 1f;
        float kH = MusicStripPolicy.keyHalf(112, sc);
        float kL = MusicStripPolicy.keysLeft(0, sc);
        float kW = MusicStripPolicy.keysWidth(kH);
        float zW = MusicStripPolicy.zoneWidth(kH, sc);
        float[] kx = MusicStripPolicy.keyX(kL, kW);
        ok("键几何：半径/键区宽/歌名区宽/总区宽",
                kH == 48f && kL == 176f && kW == 384f && zW == 560f);
        ok("三键中心（键区内均分）",
                kx[0] == 176f + 64f && kx[1] == 176f + 192f && kx[2] == 176f + 320f);
        // m159 封面几何：区高 112、密度 1 → artSide=56、artL=4、artR=60、文字宽=108
        ok("封面几何：边长/左缘/右缘/文字宽",
                MusicStripPolicy.artSide(112, sc) == 56f
                        && MusicStripPolicy.artLeft(0, sc) == 4f
                        && MusicStripPolicy.artRight(0, 112, sc) == 60f
                        && MusicStripPolicy.titleTextWidth(sc) == 108f);
        ok("歌名文字中线在封面右侧",
                MusicStripPolicy.titleTextCenterX(0, 112, sc) > MusicStripPolicy.artRight(0, 112, sc));
        ok("命中三键（0/1/2 对齐 MediaBridge）",
                MusicStripPolicy.hit(176 + 64, 56, 0, zW, 112, sc) == 0
                        && MusicStripPolicy.hit(176 + 192, 56, 0, zW, 112, sc) == 1
                        && MusicStripPolicy.hit(176 + 320, 56, 0, zW, 112, sc) == 2);
        ok("命中歌名区（HIT_TITLE = 3，封面与歌名同区）",
                MusicStripPolicy.hit(20, 56, 0, zW, 112, sc) == 3
                        && MusicStripPolicy.hit(150, 56, 0, zW, 112, sc) == 3);
        ok("区外不误触",
                MusicStripPolicy.hit(-100, 56, 0, zW, 112, sc) == -1
                        && MusicStripPolicy.hit(192, -40, 0, zW, 112, sc) == -1
                        && MusicStripPolicy.hit(600, 56, 0, zW, 112, sc) == -1);
        ok("触摸余量生效",
                MusicStripPolicy.hit(240 + 52, 56, 0, zW, 112, sc) == 0
                        || MusicStripPolicy.hit(368 + 52, 56, 0, zW, 112, sc) == 1);
        // 源码接入
        String view = src("app/src/main/java/cn/aomcarfiled/dock/DockView.java");
        String home = src("app/src/main/java/cn/aomcarfiled/HomeActivity.java");
        ok("DockView 音乐区接入（命中/绘制/媒体翻面/歌名/进度/封面）",
                view.contains("MusicStripPolicy.hit")
                        && view.contains("drawMusicTransport")
                        && view.contains("MediaBridge.addListener")
                        && view.contains("setMusicZone")
                        && view.contains("pMusicTitle")
                        && view.contains("pProgFill")
                        && view.contains("MusicStripPolicy.artSide")
                        && view.contains("Ui.drawBitmapRound")
                        && view.contains("pArtGlyph"));
        /*
         * m229 把底栏拆成 BottomDockSlots（只画应用格子，不带音乐区）之后，
         * 主页不再走 DockView 的音乐区；音乐/歌词改由 FloatingStrip 承担。
         * 断言随之改为「能力保留但不启用」——保留 setMusicZone 这条唯一出口，
         * 同时确认宿主没有偷偷把它打开（否则底栏会多出一条音乐区、格子被挤窄）。
         */
        ok("宿主不启用 DockView 音乐区（m229 起由 FloatingStrip 承担）",
                !home.contains("dock.setMusicZone(true)")
                        && view.contains("public void setMusicZone(boolean b)"));
        ok("底栏格子行不带音乐区（BottomDockSlots 只管应用图标）",
                !src("app/src/main/java/cn/aomcarfiled/dock/BottomDockSlots.java")
                        .contains("MusicStripPolicy"));
        System.out.println("SUMMARY music_strip " + passed + " " + failed);
        if (failed > 0) System.exit(1);
    }
}
