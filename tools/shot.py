# -*- coding: utf-8 -*-
"""
截图像素采样：把「肉眼看图」变成可断言、可复现的数字（m354）。

## 为什么需要这个
本工程的视觉类改动（间距、对齐、大小）一直是「几何断言通过 + 目视待验证」。
而当前 AI 模型读不了图（read_image 报 model does not declare image input，
modlens 报没有 vision provider），所以视觉项永远是盲区 ——
布局错了，只要断言没覆盖到，就没人发现。

这个工具把截图转成**文字**和**数字**，让不看图也能判断：
  1. 边缘强度网格 / 亮度网格 —— 哪块平坦（卡片）、哪块有字、分隔线在哪
  2. 区域测量 —— 指定矩形内的墨迹边界、空隙、文字行位置
  3. 卡片探测 —— 自动找出连续平坦区域（卡片/面板）的包围盒
  4. 样本比对 —— 两次改动之间同一区域的量化差异

## 用法
    python tools/shot.py grid  shots/m353/home.png
    python tools/shot.py probe shots/m353/home.png --x 60 --y 300 --w 400 --h 300
    python tools/shot.py cards shots/m353/home.png
    python tools/shot.py diff  shots/a.png shots/b.png
    python tools/shot.py grab  shots/m354/home.png          # 现抓一张再分析

所有坐标都是**截图像素**。本机模拟器 1280x720 @ density 240，
1dp = 1.5px（density/160），所以 px / 1.5 = dp。

## 边界
- 壁纸是照片时没有纯色卡片，「平坦区」判据依赖纹理，阈值见 FLAT_* 常量
- 拿不到真机像素级目视结论，只是把可量化的部分自动化；形状美观与否仍需人看
"""
import argparse
import os
import subprocess
import sys

import numpy as np
from PIL import Image

DENSITY = 240
PX_PER_DP = DENSITY / 160.0   # 1.5

# 平坦度判据（边缘强度：相邻像素差的均值）
# 实测 m353 桌面：卡片内部 ~0.5，壁纸纹理 2~8，文字 20~80
FLAT_CARD = 1.2      # < 此值视为平坦（卡片/纯色）
FLAT_TEXT = 12.0     # > 此值视为文字/图形墨迹
# 墨迹判据：像素与局部背景（9x9 中值）的亮度差。
# 实测桌面白字压在浅色壁纸上差 40~180，壁纸自身纹理 3~12。
INK_DIFF = 22.0

RAMP_DARK = " .:-=+*#%@"   # 亮度：越亮字符越疏
RAMP_EDGE = " .o#@"        # 边缘：越强字符越密


def load(path):
    if not os.path.exists(path):
        sys.exit(f"找不到图片：{path}")
    im = Image.open(path).convert("RGB")
    return np.asarray(im).astype(np.float32)


def lum_of(a):
    # 感知亮度（Rec.709 系数），对判断"有没有墨迹"比算术平均准
    return a[:, :, 0] * 0.2126 + a[:, :, 1] * 0.7152 + a[:, :, 2] * 0.0722


def ink_map(l):
    """墨迹强度：像素亮度与「局部背景」的差。

    为什么不用边缘梯度：桌面卡片是半透明的，壁纸照片的纹理透过卡片，
    用相邻像素差会把大片壁纸纹理算成墨迹（实测控件行 89px 全被判为墨迹）。
    文字/图标与它所处的局部背景有明显亮度差，用「大窗口中值 = 背景」
    再取差值，对纹理的抗干扰强得多，而且与透明度无关。
    """
    from PIL import ImageFilter
    img = Image.fromarray(np.clip(l, 0, 255).astype(np.uint8))
    # 中值滤波当背景估计：半径取得比笔画粗、比版面变化细
    bg = np.asarray(img.filter(ImageFilter.MedianFilter(size=9)), dtype=np.float32)
    return np.abs(l - bg)


def edge_map(l):
    """相邻像素梯度绝对值之和：平坦区接近 0，边界和文字很大。"""
    e = np.zeros_like(l)
    e[:, :-1] += np.abs(np.diff(l, axis=1))
    e[:-1, :] += np.abs(np.diff(l, axis=0))
    return e


def block_reduce(m, bs):
    h, w = m.shape
    h2, w2 = (h // bs) * bs, (w // bs) * bs
    if h2 == 0 or w2 == 0:
        return m
    return m[:h2, :w2].reshape(h2 // bs, bs, w2 // bs, bs).mean(axis=(1, 3))


def cmd_grid(args):
    a = load(args.path)
    l = lum_of(a)
    H, W = l.shape
    bs = args.block
    print(f"图片 {W}x{H}  块 {bs}x{bs}px  （{W/bs:.0f}x{H/bs:.0f} 格）")
    print(f"亮度均值 {l.mean():.1f}  最小 {l.min():.0f}  最大 {l.max():.0f}\n")

    L = block_reduce(l, bs)
    E = block_reduce(edge_map(l), bs)
    bh, bw = L.shape

    print("=== 亮度（越暗字符越密：空格=亮，@=黑）===")
    print("    " + "".join(str((x * bs // 100) % 10) for x in range(bw)))
    for by in range(bh):
        row = "".join(RAMP_DARK[min(len(RAMP_DARK) - 1, int(L[by, bx] / 25.6))]
                      for bx in range(bw))
        print(f"{by*bs:4d}|{row}|")

    print("\n=== 边缘强度（空格=平坦块，@=强纹理/文字）===")
    print("    " + "".join(str((x * bs // 100) % 10) for x in range(bw)))
    for by in range(bh):
        row = ""
        for bx in range(bw):
            v = E[by, bx]
            if v < FLAT_CARD:
                row += " "
            elif v < 4:
                row += "."
            elif v < FLAT_TEXT:
                row += "o"
            else:
                row += "@"
        print(f"{by*bs:4d}|{row}|")


def cmd_probe(args):
    """测量指定矩形内的墨迹分布：每行/每列的墨迹范围与空隙。"""
    a = load(args.path)
    l = lum_of(a)
    x0, y0 = max(0, args.x), max(0, args.y)
    x1 = min(l.shape[1], x0 + args.w) if args.w else l.shape[1]
    y1 = min(l.shape[0], y0 + args.h) if args.h else l.shape[0]
    sub = l[y0:y1, x0:x1]
    e = ink_map(sub)

    print(f"区域 x={x0}..{x1} y={y0}..{y1}  ({x1-x0}x{y1-y0}px)")

    thr = INK_DIFF
    print(f"墨迹阈值 {thr:.0f}（与局部背景的亮度差）")

    # 逐行墨迹：该行有多深墨迹的像素数
    row_ink = (e > thr).sum(axis=1)
    col_ink = (e > thr).sum(axis=0)

    def runs(mask, merge_gap=0):
        """把布尔序列压成 [start, end) 连续段。

        merge_gap：间隔小于该值的相邻段会被并成一段。文字的笔画之间
        本来就只隔 1~3px，不合并的话一个字会被切成七八段，读起来没有意义
        （实测音乐控件行 488px 宽切出 26 段）。
        """
        raw, s = [], None
        for i, v in enumerate(mask):
            if v and s is None:
                s = i
            elif not v and s is not None:
                raw.append([s, i])
                s = None
        if s is not None:
            raw.append([s, len(mask)])
        if merge_gap <= 0:
            return [tuple(r) for r in raw]
        out = []
        for r in raw:
            if out and r[0] - out[-1][1] <= merge_gap:
                out[-1][1] = r[1]
            else:
                out.append(r)
        return [tuple(r) for r in out]

    # 至少 2 个墨迹像素才算有内容（排除单像素噪声）
    #
    # 合并间距怎么定：文字块内部的笔画间隙约 2~5px，块与块之间的真实
    # 间隙约 8~20px。取 scale 后既能把一个字合成一块，又不会把相邻块粘连。
    # 实测音乐控件行：merge=6 时 26 段（碎），merge=10 时 4 块（正好）。
    MG = max(8, int(round(x1 - x0) * 0.02)) if (x1 - x0) else 8
    MGY = max(6, int(round(y1 - y0) * 0.06)) if (y1 - y0) else 6

    print(f"\n--- 内容行段（y 区间，空隙 ≤{MGY}px 合并）---")
    for s, t in runs(row_ink >= 2, merge_gap=MGY):
        seg = row_ink[s:t].max()
        print(f"  y {y0+s:4d}..{y0+t:4d}  高 {t-s:3d}px = {(t-s)/PX_PER_DP:5.1f}dp  峰值墨迹 {seg}")

    print(f"\n--- 内容列段（x 区间，空隙 ≤{MG}px 合并成文字块）---")
    for s, t in runs(col_ink >= 2, merge_gap=MG):
        if t - s < args.min_w:
            continue
        seg = col_ink[s:t].max()
        print(f"  x {x0+s:4d}..{x0+t:4d}  宽 {t-s:3d}px = {(t-s)/PX_PER_DP:5.1f}dp  峰值墨迹 {seg}")

    # 空隙（内容之间的空白）
    print("\n--- 纵向空隙（相邻内容行段之间）---")
    rr = runs(row_ink >= 2, merge_gap=MGY)
    for i in range(len(rr) - 1):
        gap = rr[i + 1][0] - rr[i][1]
        if gap >= 2:
            print(f"  y {y0+rr[i][1]:4d}..{y0+rr[i+1][0]:4d}  缝 {gap:3d}px = {gap/PX_PER_DP:5.1f}dp")

    print("\n--- 横向空隙（相邻文字块之间）---")
    cc = runs(col_ink >= 2, merge_gap=MG)
    for i in range(len(cc) - 1):
        gap = cc[i + 1][0] - cc[i][1]
        if gap >= 2:
            print(f"  x {x0+cc[i][1]:4d}..{x0+cc[i+1][0]:4d}  缝 {gap:3d}px = {gap/PX_PER_DP:5.1f}dp")


def cmd_cards(args):
    """找出连续平坦区域（卡片/面板）的包围盒。"""
    a = load(args.path)
    l = lum_of(a)
    E = edge_map(l)
    flat = E < FLAT_CARD

    # 行/列投影：某行/列有大量平坦像素，就属于卡片带
    H, W = flat.shape
    row_flat = flat.mean(axis=1)
    col_flat = flat.mean(axis=0)

    def runs(mask, min_len):
        out, s = [], None
        for i, v in enumerate(mask):
            if v and s is None:
                s = i
            elif not v and s is not None:
                if i - s >= min_len:
                    out.append((s, i))
                s = None
        if s is not None and len(mask) - s >= min_len:
            out.append((s, len(mask)))
        return out

    print("=== 推测的卡片横带（平坦像素占比 >55% 的行段）===")
    for s, t in runs(row_flat > 0.55, 24):
        band = flat[s:t]
        cs = band.mean(axis=0)
        # 在该带里找列范围
        cols = np.where(cs > 0.5)[0]
        if len(cols) == 0:
            continue
        print(f"  y {s:4d}..{t:4d}  高 {t-s:3d}px = {(t-s)/PX_PER_DP:5.1f}dp"
              f"   x {cols[0]:4d}..{cols[-1]+1:4d}  宽 {cols[-1]+1-cols[0]:4d}px = "
              f"{(cols[-1]+1-cols[0])/PX_PER_DP:5.1f}dp   平坦度 {row_flat[s:t].mean():.0%}")

    print("\n=== 推测的卡片竖带（平坦像素占比 >55% 的列段）===")
    for s, t in runs(col_flat > 0.55, 24):
        band = flat[:, s:t]
        rs = band.mean(axis=1)
        rows = np.where(rs > 0.5)[0]
        if len(rows) == 0:
            continue
        print(f"  x {s:4d}..{t:4d}  宽 {t-s:3d}px = {(t-s)/PX_PER_DP:5.1f}dp"
              f"   y {rows[0]:4d}..{rows[-1]+1:4d}  高 {rows[-1]+1-rows[0]:4d}px = "
              f"{(rows[-1]+1-rows[0])/PX_PER_DP:5.1f}dp   平坦度 {col_flat[s:t].mean():.0%}")


def cmd_diff(args):
    """对比两张图：整图差异 + 分块差异热区。用于改动前后 A/B。"""
    a1, a2 = load(args.path), load(args.path2)
    if a1.shape != a2.shape:
        sys.exit(f"尺寸不同：{a1.shape} vs {a2.shape}")

    d = np.abs(a1 - a2).mean(axis=2)
    print(f"整图平均差异 {d.mean():.2f}  最大 {d.max():.0f}")
    print(f"差异像素占比 >8: {(d > 8).mean():.1%}   >32: {(d > 32).mean():.1%}")

    bs = args.block
    D = block_reduce(d, bs)
    print(f"\n=== 分块差异（{bs}x{bs}px，空格=无变化，@=>40）===")
    print("    " + "".join(str((x * bs // 100) % 10) for x in range(D.shape[1])))
    for by in range(D.shape[0]):
        row = ""
        for bx in range(D.shape[1]):
            v = D[by, bx]
            if v < 2:
                row += " "
            elif v < 8:
                row += "."
            elif v < 20:
                row += "o"
            elif v < 40:
                row += "#"
            else:
                row += "@"
        print(f"{by*bs:4d}|{row}|")

    hot = D > 8
    if hot.any():
        ys, xs = np.where(hot)
        print(f"\n变化区域包围盒：x {xs.min()*bs}..{(xs.max()+1)*bs}  "
              f"y {ys.min()*bs}..{(ys.max()+1)*bs}")


def cmd_grab(args):
    """从设备现抓一张截图再分析（需要 adb 在线）。"""
    bb = r"C:\Users\AOMMASTER\WorkBuddy\2026-10-20-22-26-27\build_env"
    adb = os.path.join(bb, "android-sdk", "platform-tools", "adb.exe")
    dev = os.environ.get("DEV", "emulator-5554")

    os.makedirs(os.path.dirname(os.path.abspath(args.path)), exist_ok=True)
    png = subprocess.run([adb, "-s", dev, "exec-out", "screencap", "-p"],
                         capture_output=True).stdout
    if len(png) < 1000:
        sys.exit(f"截图失败（{len(png)} bytes），设备 {dev} 在线吗？")
    with open(args.path, "wb") as f:
        f.write(png)
    print(f"已保存 {args.path}（{len(png)} bytes）")
    a = load(args.path)
    print(f"尺寸 {a.shape[1]}x{a.shape[0]}")


def main():
    ap = argparse.ArgumentParser(description="截图像素采样：把看图变成读数字")
    sub = ap.add_subparsers(dest="cmd", required=True)

    g = sub.add_parser("grid", help="亮度 + 边缘强度的字符网格")
    g.add_argument("path")
    g.add_argument("--block", type=int, default=16, help="每格像素数（默认 16）")
    g.set_defaults(fn=cmd_grid)

    p = sub.add_parser("probe", help="测量矩形内的内容行/列段与空隙")
    p.add_argument("path")
    p.add_argument("--x", type=int, default=0)
    p.add_argument("--y", type=int, default=0)
    p.add_argument("--w", type=int, default=0)
    p.add_argument("--h", type=int, default=0)
    p.add_argument("--min-w", type=int, default=4,
                   help="列段最小宽度 px，滤掉单像素碎片（默认 4）")
    p.set_defaults(fn=cmd_probe)

    c = sub.add_parser("cards", help="探测连续平坦区域（卡片包围盒）")
    c.add_argument("path")
    c.set_defaults(fn=cmd_cards)

    d = sub.add_parser("diff", help="对比两张截图找变化热点")
    d.add_argument("path")
    d.add_argument("path2")
    d.add_argument("--block", type=int, default=16)
    d.set_defaults(fn=cmd_diff)

    r = sub.add_parser("grab", help="从设备抓截图")
    r.add_argument("path")
    r.set_defaults(fn=cmd_grab)

    args = ap.parse_args()
    args.fn(args)


if __name__ == "__main__":
    main()
