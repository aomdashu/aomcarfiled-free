# -*- coding: utf-8 -*-
"""
m98：导航转向箭头图集 —— 这次直接吃**官方原图**，不重新绘制轮廓。

素材来源（m98 用户提供）：
    <高德车机版>/res/drawable-hdpi-v4/global_image_landfront_<id>.png
    —— 53x70 固定画布，主箭头纯白不透明，路口其他分支纯黑 alpha 77（30%）。
    固定画布这一点很关键：所有形状共用同一个 53x70 盒子，切换箭头时
    包围盒不跳，版式不会跟着晃。

为什么不再用 m82/m93 那套矢量化轮廓：用户要求「直接用图片素材」。
m97 是「用轮廓离线渲成图」，形状对但有一步间接；m98 直接贴原图。

映射口径：官方文件名后缀（0/5/8/20/21/43/61/63…）与广播 ICON 十进制
2..20 是**两套编号空间**（m82 已实证），所以这里按**形状语义**匹配。
官方没提供环岛与 POI 图标，那两个形状（圆点 / 环岛）由本脚本几何生成，
仍走同一张图集、同一条 drawBitmap 路径。

产物：app/src/main/assets/nav/turn_atlas.webp  5 列 x 2 行 = 10 格，
每格 126x136。官方 53x70 按高度 136 缩放进格（宽 103，水平居中），
于是「1 归一化单位 = 140 像素」这个口径与 m97 完全一致，运行期
PAD / CELL_U / CELL_V / 布局数值一个都不用改。

m201：产物格式从 PNG 换成**无损 WebP**（42,810 B -> 16,624 B，省 61%）。
无损存储保证像素与旧 PNG 逐点相同，箭头墨迹 / 格位 / SRC_IN 色滤口径全不变。
"""

import io
import os
import sys

from PIL import Image, ImageDraw

OFFICIAL = (r"C:/Users/AOMMASTER/Downloads/哈佛h6远峰车机/哈弗专用/"
            r"【H6】1.4灯14声-主横次横灯-氢桌面高德v9.1/res/drawable-hdpi-v4")

OUT = r"app/src/main/assets/nav/turn_atlas.webp"

COLS = 5
CELL_W = 126
CELL_H = 136
# 官方画布 53x70 按高度铺满格子：136/70 = 1.9429，宽 53*1.9429 = 103。
SRC_W, SRC_H = 53, 70
FIT_H = CELL_H
FIT_W = int(round(SRC_W * CELL_H / float(SRC_H)))
OFF_X = (CELL_W - FIT_W) // 2

# 格序号 -> 官方文件名（None = 本脚本几何生成）。顺序即图集从左到右。
CELLS = [
    ("global_image_landfront_0.png", "直行"),
    ("global_image_landfront_20.png", "直行·路口"),
    ("global_image_landfront_21.png", "左转"),
    ("global_image_landfront_43.png", "右转"),
    ("global_image_landfront_61.png", "左前"),
    ("global_image_landfront_63.png", "右前"),
    ("global_image_landfront_5.png", "掉头左"),
    ("global_image_landfront_8.png", "掉头右"),
    (None, "圆点"),
    (None, "环岛"),
]

# 几何生成形状的参数（单位：格内像素）
DOT_D = 46.0
RING_OUTER_D = 56.0
RING_INNER_D = 30.0
SS = 4  # 超采样倍数，几何形状靠它拿抗锯齿


def load_official(path):
    """官方 PNG -> 白+alpha 的格内图。"""
    im = Image.open(path).convert("RGBA")
    if im.size != (SRC_W, SRC_H):
        raise SystemExit("画布尺寸不对：%s %s" % (path, im.size))
    im = im.resize((FIT_W, FIT_H), Image.LANCZOS)
    cell = Image.new("RGBA", (CELL_W, CELL_H), (0, 0, 0, 0))
    cell.alpha_composite(im, (OFF_X, 0))
    # 归一化成「白色 + 原 alpha」：官方原图的辅路是纯黑 30%，主箭头是纯白。
    # 运行期靠 PorterDuff SRC_IN 色滤整片换白 / 换黑，只看 alpha，
    # 所以这里统一成白色，避免依赖源图的 RGB。
    px = cell.load()
    for y in range(CELL_H):
        for x in range(CELL_W):
            r, g, b, a = px[x, y]
            if a:
                px[x, y] = (255, 255, 255, a)
    return cell


def draw_dot():
    cell = Image.new("RGBA", (CELL_W * SS, CELL_H * SS), (0, 0, 0, 0))
    d = ImageDraw.Draw(cell)
    cx, cy = CELL_W * SS / 2.0, CELL_H * SS / 2.0
    r = DOT_D * SS / 2.0
    d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=(255, 255, 255, 255))
    return cell.resize((CELL_W, CELL_H), Image.LANCZOS)


def draw_ring():
    cell = Image.new("RGBA", (CELL_W * SS, CELL_H * SS), (0, 0, 0, 0))
    d = ImageDraw.Draw(cell)
    cx, cy = CELL_W * SS / 2.0, CELL_H * SS / 2.0
    ro = RING_OUTER_D * SS / 2.0
    ri = RING_INNER_D * SS / 2.0
    d.ellipse([cx - ro, cy - ro, cx + ro, cy + ro], fill=(255, 255, 255, 255))
    # 内圈挖空（清成透明），得到环。
    d.ellipse([cx - ri, cy - ri, cx + ri, cy + ri], fill=(0, 0, 0, 0))
    return cell.resize((CELL_W, CELL_H), Image.LANCZOS)


def main():
    if not os.path.isdir(OFFICIAL):
        raise SystemExit("官方素材目录不存在：%s" % OFFICIAL)

    rows = (len(CELLS) + COLS - 1) // COLS
    atlas = Image.new("RGBA", (COLS * CELL_W, rows * CELL_H), (0, 0, 0, 0))
    for i, (name, label) in enumerate(CELLS):
        if name is None:
            cell = draw_dot() if label == "圆点" else draw_ring()
        else:
            path = os.path.join(OFFICIAL, name)
            if not os.path.isfile(path):
                raise SystemExit("缺文件：%s" % path)
            cell = load_official(path)
        atlas.paste(cell, ((i % COLS) * CELL_W, (i // COLS) * CELL_H), cell)

    d = os.path.dirname(OUT)
    if d and not os.path.isdir(d):
        os.makedirs(d)
    # m201：无损 WebP，像素与旧 PNG 逐点相同（exact=True 保留全 alpha 精度）。
    atlas.save(OUT, "WEBP", lossless=True, method=6, exact=True)
    print("atlas %s -> %dx%d, %d 格, %d B" % (
        OUT, atlas.size[0], atlas.size[1], len(CELLS), os.path.getsize(OUT)))

    # 逐格自检：墨迹像素数 + 包围盒必须落在格内、不触格边
    a = atlas.split()[3]
    bad = 0
    for i, (name, label) in enumerate(CELLS):
        c, r = i % COLS, i // COLS
        box = a.crop((c * CELL_W, r * CELL_H, c * CELL_W + CELL_W, r * CELL_H + CELL_H))
        n = sum(1 for p in box.get_flattened_data() if p)
        bb = box.getbbox()
        edge = (bb[0] <= 0 or bb[1] <= 0 or bb[2] >= CELL_W or bb[3] >= CELL_H)
        if n < 300 or edge:
            bad += 1
        print("  #%d %-14s %-10s ink=%-5d bbox=%s%s" % (
            i, label, name or "(生成)", n, bb, "  << 触边/过空" if (n < 300 or edge) else ""))
    if bad:
        raise SystemExit("有 %d 格不合格" % bad)
    print("ok")


if __name__ == "__main__":
    main()
