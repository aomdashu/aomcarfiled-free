# -*- coding: utf-8 -*-
"""
m97：把 NavTurnArrows 里的矢量点表现场渲染成一张箭头图集 PNG。

为什么要这一步：用户要求「导航箭头直接使用图片素材，不再绘制」。形状本身
沿用 m82 离线矢量化、m93 重算过的官方轮廓（对官方 PNG 的 IoU 0.9971），
所以不能重画，只能把**同一套点表**搬到离线侧用 Java2D 的 EVEN_ODD 填充
+ 抗锯齿渲染成位图，运行时退化成 drawBitmap。

几何口径必须与运行时逐像素等价：
  运行时  canvas.translate(cx,cy); canvas.scale(size,size); drawPath(unit)
  素材    1 归一化单位 = UNIT_PX 像素；格子左上角对应几何 (-PAD,-PAD)
  ⇒ 格内像素 (x,y) 对应几何 ((x/UNIT_PX)-PAD, (y/UNIT_PX)-PAD)
  ⇒ 绘制端 dst = (cx-PAD*size, cy-PAD*size, +CELL_W/UNIT_PX*size, ...)

颜色：主箭头纯白不透明，路口次要路径白 0x3A（23%）。两套昼夜不各画一张，
运行时用 PorterDuff SRC_IN 色滤把白整片换成白 / 黑，alpha 比例原样保留，
正好等于原来 pNavArrowFillNight/Day + pNavMinorNight/Day 的四个颜色值。

输出：app/src/main/assets/nav/turn_atlas.png（6 列 x 3 行，17 个形状）
"""
import io
import os
import re
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.abspath(os.path.join(HERE, "..", ".."))
SRC = os.path.join(ROOT, "app", "src", "main", "java", "cn", "wayecai",
                   "leghome", "widget", "NavTurnArrows.java")
OUT_PNG = os.path.join(ROOT, "app", "src", "main", "assets", "nav", "turn_atlas.png")
WORK = os.path.join(ROOT, "tmp-reset", "nav_atlas")
JDK = r"C:/Users/AOMMASTER/WorkBuddy/2026-10-20-22-26-27/build_env/jdk-17.0.2"


def cut_array(text, name):
    """截出 `private static final float[][][] NAME = { ... };` 的花括号体。"""
    i = text.index(name)
    j = text.index("{", i)
    depth = 0
    for k in range(j, len(text)):
        if text[k] == "{":
            depth += 1
        elif text[k] == "}":
            depth -= 1
            if depth == 0:
                return text[j:k + 1]
    raise RuntimeError("unbalanced " + name)


JAVA = r"""
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

public class GenNavAtlas {
    static final float[][][] MAIN = @MAIN@;
    static final float[][][] MINOR = @MINOR@;

    static final float UNIT_PX = 140f;      // 1 归一化单位 = 140 像素（源图 70px 的 2 倍）
    static final float PAD = 0.45f;         // 格左上角对应的几何坐标
    static final int CELL_W = 126;          // 0.90 单位
    static final int CELL_H = 136;          // 0.9714 单位
    static final int COLS = 6;
    static final int ROWS = 3;

    public static void main(String[] args) throws Exception {
        int n = MAIN.length;
        if (MINOR.length != n) throw new IllegalStateException("shape count mismatch");
        BufferedImage img = new BufferedImage(COLS * CELL_W, ROWS * CELL_H,
                BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        for (int i = 0; i < n; i++) {
            int cx = (i % COLS) * CELL_W;
            int cy = (i / COLS) * CELL_H;
            Graphics2D cg = (Graphics2D) g.create();
            cg.translate(cx, cy);
            // 格内像素 = (几何单位 + PAD) * UNIT_PX；Java2D 的后乘语义下
            // 「先 translate(+63) 再 scale(140)」得到的正是 140*u + 63。
            cg.translate(PAD * UNIT_PX, PAD * UNIT_PX);
            cg.scale(UNIT_PX, UNIT_PX);
            cg.setColor(new Color(255, 255, 255, 0x3A));
            cg.fill(path(MINOR[i]));
            cg.setColor(new Color(255, 255, 255, 0xFF));
            cg.fill(path(MAIN[i]));
            cg.dispose();
        }
        g.dispose();
        new File(args[0]).getParentFile().mkdirs();
        ImageIO.write(img, "png", new File(args[0]));
        System.out.println("shapes=" + n + " size=" + img.getWidth() + "x" + img.getHeight());
    }

    static Path2D.Float path(float[][] polys) {
        Path2D.Float p = new Path2D.Float(Path2D.WIND_EVEN_ODD);
        for (float[] poly : polys) {
            p.moveTo(poly[0], poly[1]);
            for (int k = 2; k < poly.length; k += 2) p.lineTo(poly[k], poly[k + 1]);
            p.closePath();
        }
        return p;
    }
}
"""


def main():
    with io.open(SRC, "r", encoding="utf-8", newline="") as f:
        text = f.read().replace("\r\n", "\n")
    main_arr = cut_array(text, "MAIN_SHAPES")
    minor_arr = cut_array(text, "MINOR_SHAPES")
    os.makedirs(WORK, exist_ok=True)
    java = JAVA.replace("@MAIN@", main_arr).replace("@MINOR@", minor_arr)
    src_path = os.path.join(WORK, "GenNavAtlas.java")
    with io.open(src_path, "w", encoding="utf-8", newline="\n") as f:
        f.write(java)
    javac = os.path.join(JDK, "bin", "javac.exe")
    javaexe = os.path.join(JDK, "bin", "java.exe")
    subprocess.check_call([javac, "-encoding", "UTF-8", "-d", WORK, src_path])
    subprocess.check_call([javaexe, "-cp", WORK, "GenNavAtlas", OUT_PNG])
    print("wrote", OUT_PNG, os.path.getsize(OUT_PNG), "B")


if __name__ == "__main__":
    main()
