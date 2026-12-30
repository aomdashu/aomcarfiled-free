# -*- coding: utf-8 -*-
"""m86 取证解析：设备端连续 raw 帧 → 灯态圈环带颜色曲线 + 序列拼图。
用法: python m86_evidence.py <workspace-dir>
输入: <workspace>/gelv-probe/frames/m86_seq.raw（9 帧，每帧 16B 头 + 1280*720*RGBA）
      <workspace>/gelv-probe/frames/m86_ab_m{85,86}_red.png（红稳态，用于定位圆心）
"""
import os
import sys
import math
from PIL import Image, ImageDraw

W, H, N = 1280, 720, 9
FRAMES = os.path.join(sys.argv[1], 'gelv-probe', 'frames')

raw = open(os.path.join(FRAMES, 'm86_seq.raw'), 'rb').read()
fb = len(raw) // N
hdr = fb - W * H * 4
print('raw total=%d per-frame=%d header=%d' % (len(raw), fb, hdr))
assert hdr == 16, 'unexpected screencap header'
assert len(raw) == N * fb, 'frame count mismatch'

# ---- 用红稳态 PNG 定位圈心与半径 ----
ref = Image.open(os.path.join(FRAMES, 'm86_ab_m86_red.png')).convert('RGB')
xs, ys = [], []
for y in range(20, 145):
    for x in range(1130, 1275):
        r, g, b = ref.getpixel((x, y))
        if r - g > 45 and r > 95:
            xs.append(x)
            ys.append(y)
cx = (min(xs) + max(xs)) / 2.0
cy = (min(ys) + max(ys)) / 2.0
rad = max(max(xs) - min(xs), max(ys) - min(ys)) / 2.0
print('circle center=(%.1f,%.1f) radius=%.1f (%d red px)' % (cx, cy, rad, len(xs)))
r0, r1 = rad * 0.58, rad * 0.95

# ---- 逐帧量化环带（避开中心数字） ----
curve = []
for i in range(N):
    base = i * fb + hdr
    sr = sg = sb = n = red = green = 0
    for y in range(int(cy - r1) - 2, int(cy + r1) + 3):
        for x in range(int(cx - r1) - 2, int(cx + r1) + 3):
            d = math.hypot(x - cx, y - cy)
            if not (r0 <= d <= r1):
                continue
            o = base + (y * W + x) * 4
            R, G, B = raw[o], raw[o + 1], raw[o + 2]
            sr += R
            sg += G
            sb += B
            n += 1
            if R - G > 45 and R > 95:
                red += 1
            if G - R > 25 and G > 95:
                green += 1
    curve.append((sr / n, sg / n, sb / n, red, green))
    print('f%d RGB=(%6.2f,%6.2f,%6.2f) R-G=%7.2f red_px=%4d green_px=%4d'
          % (i, sr / n, sg / n, sb / n, sr / n - sg / n, red, green))

# ---- 序列拼图 ----
cell, box = 150, 60
out = Image.new('RGB', (3 * cell, 3 * (cell + 22)), (24, 26, 30))
d = ImageDraw.Draw(out)
for i in range(N):
    base = i * fb + hdr
    tile = Image.new('RGB', (box * 2, box * 2))
    px = tile.load()
    for yy in range(box * 2):
        for xx in range(box * 2):
            X, Y = int(cx - box + xx), int(cy - box + yy)
            o = base + (Y * W + X) * 4
            px[xx, yy] = (raw[o], raw[o + 1], raw[o + 2])
    tile = tile.resize((cell, cell), Image.LANCZOS)
    col, row = i % 3, i // 3
    out.paste(tile, (col * cell, row * (cell + 22) + 22))
    lab = 't<0 RED' if i == 0 else 't~%.2fs' % (i * 0.12)
    d.text((col * cell + 5, row * (cell + 22) + 5), 'f%d %s' % (i, lab), fill=(255, 255, 255))
out.save(os.path.join(FRAMES, 'm86_fade_seq.png'))
print('saved m86_fade_seq.png', out.size)

# ---- 单帧 PNG（f0 红 / f1、f2 中间 / f3 绿稳态） ----
for i in (0, 1, 2, 3):
    base = i * fb + hdr
    tile = Image.new('RGB', (box * 2, box * 2))
    px = tile.load()
    for yy in range(box * 2):
        for xx in range(box * 2):
            X, Y = int(cx - box + xx), int(cy - box + yy)
            o = base + (Y * W + X) * 4
            px[xx, yy] = (raw[o], raw[o + 1], raw[o + 2])
    tile.resize((300, 300), Image.LANCZOS).save(os.path.join(FRAMES, 'm86_f%d.png' % i))
print('saved m86_f0..f3.png')

# ---- m85 / m86 红稳态 A/B（同一环带口径） ----
def ring_png(path):
    im = Image.open(os.path.join(FRAMES, path)).convert('RGB')
    sr = sg = sb = n = 0
    for y in range(int(cy - r1) - 2, int(cy + r1) + 3):
        for x in range(int(cx - r1) - 2, int(cx + r1) + 3):
            dd = math.hypot(x - cx, y - cy)
            if not (r0 <= dd <= r1):
                continue
            R, G, B = im.getpixel((x, y))
            sr += R; sg += G; sb += B; n += 1
    return (sr / n, sg / n, sb / n)

for f in ('m86_ab_m85_red.png', 'm86_ab_m86_red.png'):
    a = ring_png(f)
    print('%-24s RGB=(%.2f,%.2f,%.2f) R-G=%.2f' % (f, a[0], a[1], a[2], a[0] - a[1]))

# ---- 动态壁纸底色波动对照（排除 A/B 差异来自代码） ----
def avg(im, box2):
    x0, y0, x1, y1 = box2
    s = [0, 0, 0]; n = 0
    for y in range(y0, y1, 3):
        for x in range(x0, x1, 3):
            c = im.getpixel((x, y))
            s[0] += c[0]; s[1] += c[1]; s[2] += c[2]; n += 1
    return [v / n for v in s]

A = Image.open(os.path.join(FRAMES, 'm86_ab_m85_red.png')).convert('RGB')
B = Image.open(os.path.join(FRAMES, 'm86_ab_m86_red.png')).convert('RGB')
for b2, lab in [((100, 600, 200, 680), 'wallpaper'), ((1150, 250, 1250, 310), 'card lower')]:
    a, b = avg(A, b2), avg(B, b2)
    print('%-12s m85=%s m86=%s delta=%s' % (lab, [round(v, 1) for v in a],
                                            [round(v, 1) for v in b],
                                            [round(b[k] - a[k], 1) for k in range(3)]))
