# -*- coding: utf-8 -*-
"""截图里的歌词块像素体检（不需要"看懂图"，只量数字）。

用法：
    python tools/analysis/lyric_shot.py <png> [x0,y0,x1,y1]

输出：
    · 每一行文字的上下沿、墨迹高度（px）
    · 相邻两行的基线间距（pitch）与"行距/字高"比 —— <1.05 基本就是叠字
    · 整块包围盒，以及它和卡片边界（若给了裁剪框）的关系

判定口径：文字墨迹 = 与所在行中值亮度差 > 18 的像素（自适应，不依赖配色）。
"""
import sys
import statistics

from PIL import Image, ImageChops, ImageFilter


def load(path, box=None):
    im = Image.open(path).convert('L')
    if box:
        im = im.crop(box)
    return im


def ink_rows(im, thr=26, blur=12):
    """返回每行的墨迹像素数。

    用「原图 − 横向模糊背景」而不是「与行中值比较」：壁纸是渐变，行中值法会把
    整幅渐变判成墨迹（第一版就踩了这个坑，整屏只检出一行 710px 高的"文字"）。
    模糊半径 12px 接近一个汉字的笔画跨度，文字与背景的差值才稳定大于阈值。
    """
    w, h = im.size
    bg = im.filter(ImageFilter.BoxBlur(blur))
    diff = ImageChops.difference(im, bg)
    px = diff.load()
    counts = []
    for y in range(h):
        counts.append(sum(1 for x in range(w) if px[x, y] > thr))
    return counts, w, h


def bands(counts, min_ink=None, min_run=3):
    """把连续墨迹行合并成"文字行"，返回 (top, bottom) 列表。"""
    if min_ink is None:
        # 自适应阈值：宽度的一小截，至少 4 个像素
        min_ink = max(4, int(0.008 * max(counts) * 4))
    out, start = [], None
    for y, c in enumerate(counts):
        if c >= min_ink and start is None:
            start = y
        elif c < min_ink and start is not None:
            if y - start >= min_run:
                out.append((start, y - 1))
            start = None
    if start is not None and len(counts) - start >= min_run:
        out.append((start, len(counts) - 1))
    return out


def main():
    if len(sys.argv) < 2:
        print(__doc__)
        return 2
    path = sys.argv[1]
    box = None
    if len(sys.argv) > 2:
        box = tuple(int(v) for v in sys.argv[2].split(','))
    im = load(path, box)
    counts, w, h = ink_rows(im)
    bs = bands(counts)
    print('图像 %dx%d（裁剪框 %s）' % (w, h, box or '无'))
    print('检出文字行 %d 条' % len(bs))
    prev = None
    worst = None
    for i, (a, b) in enumerate(bs):
        height = b - a + 1
        pitch = None if prev is None else a - prev
        ratio = None if not pitch else pitch / float(height)
        print('  行%-2d y=%4d..%-4d 墨迹高 %2dpx%s' % (
            i + 1, a, b, height,
            '' if pitch is None else '  间距 %dpx  行距/字高 %.2f%s'
            % (pitch, ratio, '  <<< 疑似叠字' if ratio < 1.05 else '')))
        if ratio is not None and (worst is None or ratio < worst[0]):
            worst = (ratio, i + 1, pitch, height)
        prev = a
    if worst:
        print('最紧的一对：行%d 行距/字高 = %.2f（间距 %dpx / 字高 %dpx）' % (worst[1], worst[0], worst[2], worst[3]))
    if bs:
        print('整块包围盒：y=%d..%d（%dpx 高）' % (bs[0][0], bs[-1][1], bs[-1][1] - bs[0][0] + 1))
    # 「热点」提示：整幅纹理（雨丝/山坡）会让行检测退化成一整块，
    # 这一节给出墨迹最密的一段 20 行窗口，用来定位文字区去裁一刀再量。
    win = 20
    sums = [sum(counts[i:i + win]) for i in range(max(0, h - win))]
    if sums:
        order = sorted(range(len(sums)), key=lambda i: -sums[i])
        picked = []
        for i in order:
            if all(abs(i - j) > 40 for j in picked):
                picked.append(i)
            if len(picked) == 3:
                break
        print('墨迹最密的 3 段（起点 y，%d 行内墨迹像素和）：' % win
              + '  '.join('y=%d(%d)' % (i, sums[i]) for i in picked))
    return 0


if __name__ == '__main__':
    sys.exit(main())
