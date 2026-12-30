# -*- coding: utf-8 -*-
"""
把 WeatherGlyph.java 的 19 个天气图标按同一套几何参数重绘成对比图。

为什么单独写这个脚本：图标是 onDraw 里手算 Path 画出来的，没有位图可看，
每次改形状都得「编译→装机→进负一屏→截图→裁图」才能确认一次，一轮十几分钟。
这个脚本把 Java 里的每个相对坐标照抄过来（half 归一化），在 PC 上秒级出图，
先在脚本里把形状调对再去改码，省掉绝大部分往返。

注意：这里是「照抄参数」的镜像实现，改了 WeatherGlyph.java 必须同步这里，
否则预览会和真机不一致 —— 它不是产品代码，只是设计辅助。
"""
import math
import os

from PIL import Image, ImageDraw, ImageFont

S = 4            # 超采样倍数，最后用 LANCZOS 缩小拿抗锯齿
CELL = 190       # 每个格子的内框尺寸（缩小后的像素）
HALF = 0.5 * CELL * 0.90   # 与 WeatherWidget 口径一致：图标占可视区 80%

DARK_BG = (14, 39, 74)     # 夜间时间卡底，取自 m190 实拍像素 (800,40)
LIGHT_BG = (237, 237, 237)  # 日间卡底 Ui.CARD #EDEDED

NAMES = ["晴", "晴（夜）", "多云", "多云（夜）", "阴", "毛毛雨", "小雨", "中雨",
         "大雨", "阵雨", "雷阵雨", "冰雹", "冻雨", "小雪", "中雪", "大雪",
         "阵雪", "雾", "未知"]


def font(size, bold=False):
    for p in ([r"C:\Windows\Fonts\msyhbd.ttc"] if bold else []) + [
            r"C:\Windows\Fonts\msyh.ttc",
            r"C:\Windows\Fonts\simhei.ttf",
            r"C:\Windows\Fonts\arial.ttf"]:
        if os.path.exists(p):
            try:
                return ImageFont.truetype(p, size)
            except Exception:
                pass
    return ImageFont.load_default()


class Pen:
    """在超采样画布上作画的辅助类：所有坐标都用 half 归一化，和 Java 一致。"""

    def __init__(self, d, cx, cy, half):
        self.d = d
        self.cx = cx
        self.cy = cy
        self.h = half

    # ---- 基础图元（坐标全部相对 half） ----
    def circle(self, x, y, r, v=255):
        self.d.ellipse([x - r, y - r, x + r, y + r], fill=v)

    def line(self, x1, y1, x2, y2, w, v=255):
        self.d.line([x1, y1, x2, y2], fill=v, width=max(1, int(round(w))))
        # 模拟 Android 的 ROUND cap：两端各补一个圆
        r = w / 2.0
        self.circle(x1, y1, r, v)
        self.circle(x2, y2, r, v)

    def poly(self, pts, v=255):
        self.d.polygon(pts, fill=v)

    # ---- 云：三圆瓣 + 底带，和 cloudInto() 一致 ----
    def cloud_into(self, cx, cy, half, v=255):
        r = half * 0.30
        w = half * 0.86
        self.circle(cx - w * 0.42, cy + half * 0.08, r * 0.80, v)
        self.circle(cx, cy - half * 0.18, r, v)
        self.circle(cx + w * 0.44, cy + half * 0.10, r * 0.76, v)
        self.d.rectangle([cx - w * 0.42, cy - half * 0.12,
                          cx + w * 0.44, cy + half * 0.44], fill=v)

    # ---- 19 个图标，逐条对应 WeatherGlyph.draw() 的 switch ----
    def sun(self):
        h, cx, cy = self.h, self.cx, self.cy
        self.circle(cx, cy, h * 0.36)
        lw = max(1.0, h * 0.13)
        for i in range(8):
            a = i * math.pi / 4.0
            dx, dy = math.cos(a), math.sin(a)
            self.line(cx + dx * h * 0.58, cy + dy * h * 0.58,
                      cx + dx * h * 0.92, cy + dy * h * 0.92, lw)

    def moon(self):
        h, cx, cy = self.h, self.cx, self.cy
        # 外圆填充，内圆挖空 => 月牙（对应 Path.op(DIFFERENCE)）
        self.circle(cx, cy, h * 0.92)
        self.circle(cx + h * 0.34, cy - h * 0.10, h * 0.80, v=0)

    def partly(self, night):
        h, cx, cy = self.h, self.cx, self.cy
        sx, sy, sr = cx + h * 0.34, cy - h * 0.30, h * 0.24
        if night:
            self.circle(sx, sy, sr)
            self.circle(sx + sr * 0.5, sy - sr * 0.3, sr * 0.86, v=0)
        else:
            self.circle(sx, sy, sr)
        self.cloud_into(cx - h * 0.10, cy + h * 0.12, h * 0.82)

    def cloud(self):
        h, cx, cy = self.h, self.cx, self.cy
        self.cloud_into(cx + h * 0.16, cy - h * 0.12, h * 0.70)
        self.cloud_into(cx - h * 0.18, cy + h * 0.16, h * 0.78)

    def rain(self, n):
        h, cx, cy = self.h, self.cx, self.cy
        self.cloud_into(cx, cy - h * 0.16, h * 0.84)
        lw = max(1.0, h * 0.10)
        y_top, y_bot = cy + h * 0.32, cy + h * 0.74
        for i in range(n):
            x = cx + (i - (n - 1) / 2.0) * h * 0.42
            self.line(x - h * 0.08, y_top, x - h * 0.24, y_bot, lw)

    def thunder(self):
        h, cx, cy = self.h, self.cx, self.cy
        self.cloud_into(cx, cy - h * 0.24, h * 0.82)
        self.poly([(cx + h * 0.10, cy + h * 0.22), (cx - h * 0.20, cy + h * 0.58),
                   (cx - h * 0.02, cy + h * 0.58), (cx - h * 0.14, cy + h * 0.92),
                   (cx + h * 0.26, cy + h * 0.50), (cx + h * 0.06, cy + h * 0.50)])

    def hail(self):
        h, cx, cy = self.h, self.cx, self.cy
        self.cloud_into(cx, cy - h * 0.18, h * 0.84)
        r = max(1.0, h * 0.09)
        self.circle(cx - h * 0.28, cy + h * 0.58, r)
        self.circle(cx + h * 0.02, cy + h * 0.70, r)
        self.circle(cx + h * 0.30, cy + h * 0.54, r)

    def snow(self, n):
        h, cx, cy = self.h, self.cx, self.cy
        self.cloud_into(cx, cy - h * 0.20, h * 0.82)
        lw = max(1.0, h * 0.09)
        for i in range(n):
            x = cx + (i - (n - 1) / 2.0) * h * 0.40
            y = cy + h * (0.56 + (i % 2) * 0.10)
            r = h * 0.13
            self.line(x - r, y, x + r, y, lw)
            self.line(x - r * 0.5, y - r * 0.87, x + r * 0.5, y + r * 0.87, lw)
            self.line(x - r * 0.5, y + r * 0.87, x + r * 0.5, y - r * 0.87, lw)

    def fog(self):
        h, cx, cy = self.h, self.cx, self.cy
        self.cloud_into(cx, cy - h * 0.18, h * 0.80)
        lw = max(1.0, h * 0.11)
        self.line(cx - h * 0.56, cy + h * 0.52, cx + h * 0.56, cy + h * 0.52, lw)
        self.line(cx - h * 0.40, cy + h * 0.78, cx + h * 0.40, cy + h * 0.78, lw)

    def unknown(self):
        h, cx, cy = self.h, self.cx, self.cy
        f = font(int(h * 1.8 * 1.0))
        bb = self.d.textbbox((0, 0), "?", font=f)
        tw, th = bb[2] - bb[0], bb[3] - bb[1]
        self.d.text((cx - tw / 2.0 - bb[0], cy + h * 0.62 - th - bb[1]), "?", font=f, fill=255)


def render_slot(slot):
    """渲染单个槽位，返回灰度遮罩（CELL x CELL）。"""
    w = CELL * S
    img = Image.new("L", (w, w), 0)
    d = ImageDraw.Draw(img)
    cx = cy = w / 2.0
    half = HALF * S
    p = Pen(d, cx, cy, half)
    if slot == 0:
        p.sun()
    elif slot == 1:
        p.moon()
    elif slot == 2:
        p.partly(False)
    elif slot == 3:
        p.partly(True)
    elif slot == 4:
        p.cloud()
    elif slot in (5, 6):
        p.rain(2)
    elif slot == 7:
        p.rain(3)
    elif slot == 8:
        p.rain(4)
    elif slot == 9:
        p.rain(3)
    elif slot == 10:
        p.thunder()
    elif slot == 11:
        p.hail()
    elif slot == 12:
        p.rain(2)
    elif slot == 13:
        p.snow(3)
    elif slot == 14:
        p.snow(4)
    elif slot == 15:
        p.snow(5)
    elif slot == 16:
        p.snow(3)
    elif slot == 17:
        p.fog()
    else:
        p.unknown()
    return img.resize((CELL, CELL), Image.LANCZOS)


def make_sheet(dark=True, path=None):
    cols, rows = 7, 3
    pad, label_h = 14, 30
    cw, ch = CELL + pad * 2, CELL + pad * 2 + label_h
    W, H = cols * cw, rows * ch
    ink = (240, 240, 240) if dark else (0, 0, 0)
    bg = DARK_BG if dark else LIGHT_BG
    sheet = Image.new("RGB", (W, H), bg)
    f = font(19)

    for slot in range(19):
        r, c = slot // cols, slot % cols
        ox, oy = c * cw + pad, r * ch + pad
        mask = render_slot(slot)
        # 用遮罩把图标色叠到底色上（等价 Android 的 SRC_IN 着色）
        layer = Image.new("RGB", (CELL, CELL), ink)
        sheet.paste(layer, (ox, oy), mask)
        d = ImageDraw.Draw(sheet)
        text = f"{slot:02d}  {NAMES[slot]}"
        bb = d.textbbox((0, 0), text, font=f)
        d.text((ox + (CELL - (bb[2] - bb[0])) / 2 - bb[0], oy + CELL + 6),
               text, font=f, fill=ink)

    if path:
        sheet.save(path)
    return sheet


if __name__ == "__main__":
    out = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "shots", "m192")
    os.makedirs(out, exist_ok=True)
    make_sheet(True, os.path.join(out, "weather_glyphs_dark.png"))
    make_sheet(False, os.path.join(out, "weather_glyphs_light.png"))
    print("ok:", out)
