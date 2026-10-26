#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成改造终端躯体图：一张 80x160 的像素解剖剪影。

不是灰色方块：左侧机械臂（钢/铜关节）、右侧生体臂（血肉/缝线）、胸口造化核心（青/铜环）、
脊柱铜线、骨盆装甲板。输出：
  src/main/resources/assets/arsenalgraft/textures/gui/terminal/body_front.png
"""
import os
from PIL import Image, ImageDraw

W, H = 80, 160
OUT = "src/main/resources/assets/arsenalgraft/textures/gui/terminal/body_front.png"

INK = (10, 14, 17, 255)
BODY = (50, 70, 86, 255)
BODY_L = (78, 104, 122, 255)
BODY_D = (32, 46, 58, 255)
STEEL = (108, 122, 128, 255)
STEEL_L = (160, 176, 180, 255)
STEEL_D = (64, 76, 82, 255)
BIO = (128, 48, 58, 255)
BIO_L = (178, 88, 98, 255)
BIO_D = (80, 26, 36, 255)
COPPER = (180, 112, 58, 255)
COPPER_L = (226, 166, 96, 255)
CYAN = (92, 200, 212, 255)
CYAN_D = (38, 104, 114, 255)
BONE = (206, 196, 170, 255)

img = Image.new("RGBA", (W, H), (0, 0, 0, 0))
d = ImageDraw.Draw(img)


def poly(points, fill, outline=INK, width=2):
    d.polygon(points, fill=fill)
    d.line(points + [points[0]], fill=outline, width=width, joint="curve")


def plate(x0, y0, x1, y1, fill, outline=INK, width=2):
    d.rectangle([x0, y0, x1, y1], fill=fill, outline=outline, width=width)


def hline(x0, x1, y, c, w=1):
    d.line([x0, y, x1, y], fill=c, width=w)


def vline(x, y0, y1, c, w=1):
    d.line([x, y0, x, y1], fill=c, width=w)


# ── 躯干 / 骨盆 / 腿：先铺大形，再上高光与装甲线 ──
poly([(23, 36), (57, 36), (61, 46), (57, 92), (23, 92), (19, 46)], BODY)
# 肩甲
poly([(20, 36), (28, 34), (30, 44), (20, 48)], STEEL_D)
poly([(52, 34), (60, 36), (60, 48), (50, 44)], STEEL_D)
hline(20, 60, 38, BODY_L, 2)
# 胸廓 / 肋骨
for y in (48, 56, 64, 72, 80):
    d.arc([24, y - 4, 56, y + 12], 200, 340, fill=STEEL_D, width=2)
# 脊柱
vline(40, 38, 94, COPPER, 2)
for y in range(42, 94, 8):
    hline(37, 43, y, COPPER_L, 1)
# 造化核心
d.ellipse([31, 52, 49, 72], fill=INK)
d.ellipse([33, 54, 47, 70], fill=COPPER)
d.ellipse([36, 57, 44, 67], fill=CYAN_D)
d.ellipse([38, 59, 42, 65], fill=CYAN)
for a in ((40, 52), (40, 72), (31, 62), (49, 62)):
    d.line([40, 62, a[0], a[1]], fill=COPPER_L, width=1)
# 腰 / 骨盆
poly([(24, 91), (56, 91), (58, 100), (53, 110), (27, 110), (22, 100)], BODY_D)
plate(28, 96, 52, 108, STEEL_D, width=2)
hline(30, 50, 100, STEEL_L, 1)
# 腿
poly([(26, 108), (38, 108), (37, 128), (36, 150), (28, 150), (25, 128)], BODY)
poly([(42, 108), (54, 108), (55, 128), (52, 150), (44, 150), (43, 128)], BODY)
# 膝盖
for x in (30, 47):
    d.ellipse([x - 4, 124, x + 4, 132], fill=STEEL_D, outline=INK, width=1)
# 脚
poly([(25, 148), (37, 148), (37, 158), (21, 158), (22, 153)], STEEL_D)
poly([(43, 148), (55, 148), (58, 153), (59, 158), (43, 158)], STEEL_D)
hline(23, 35, 155, STEEL_L, 1)
hline(45, 57, 155, STEEL_L, 1)
# 腿部高光
vline(28, 112, 148, BODY_L, 1)
vline(45, 112, 148, BODY_L, 1)

# ── 左臂：机械（钢段 + 铜关节） ──
poly([(22, 36), (30, 36), (30, 48), (22, 48)], STEEL_D)
poly([(14, 46), (24, 44), (26, 62), (16, 64)], STEEL)
poly([(12, 62), (24, 60), (24, 82), (12, 84)], STEEL)
poly([(10, 82), (23, 80), (22, 104), (10, 106)], STEEL_D)
for y in (48, 64, 84):
    d.ellipse([15, y - 4, 25, y + 4], fill=COPPER, outline=INK, width=1)
    d.ellipse([18, y - 2, 22, y + 2], fill=COPPER_L)
hline(15, 23, 54, STEEL_L, 1)
hline(13, 22, 72, STEEL_L, 1)
# 手
poly([(10, 104), (22, 104), (24, 112), (18, 118), (10, 116)], STEEL)
vline(13, 108, 115, COPPER_L, 1)
vline(17, 108, 115, COPPER_L, 1)

# ── 右臂：生体（血肉 + 缝线） ──
poly([(50, 36), (58, 36), (58, 48), (50, 48)], BIO_D)
poly([(56, 46), (66, 44), (68, 64), (58, 66)], BIO)
poly([(58, 62), (68, 60), (70, 84), (60, 86)], BIO)
poly([(60, 82), (70, 80), (72, 106), (62, 108)], BIO_D)
# 肌肉高光
vline(60, 48, 102, BIO_L, 1)
# 缝线
for y in (54, 66, 78, 92):
    d.line([57, y, 68, y + 3], fill=BONE, width=1)
    d.line([60, y - 2, 60, y + 4], fill=COPPER, width=1)
# 手
poly([(62, 106), (72, 104), (76, 112), (68, 118), (61, 116)], BIO)
vline(65, 108, 115, BIO_L, 1)

# ── 头 / 颈 ──
d.rounded_rectangle([26, 3, 54, 33], radius=8, fill=BODY, outline=INK, width=2)
# 头壳受光
d.arc([28, 5, 52, 24], 180, 280, fill=BODY_L, width=2)
# 面罩
d.rectangle([30, 18, 50, 22], fill=INK)
d.line([31, 19, 49, 19], fill=CYAN_D, width=1)
d.line([33, 22, 47, 22], fill=CYAN, width=1)
# 头侧接口
d.rectangle([24, 14, 27, 24], fill=COPPER, outline=INK, width=1)
d.rectangle([53, 14, 56, 24], fill=STEEL, outline=INK, width=1)
# 颈
poly([(35, 31), (45, 31), (46, 38), (34, 38)], BODY_D)

# ── 移植缝：左肩铜线、胸骨铆钉 ──
d.line([22, 40, 32, 50], fill=COPPER_L, width=1)
d.line([24, 46, 34, 56], fill=COPPER, width=1)
for (x, y) in ((26, 42), (30, 48), (34, 54), (46, 44), (50, 50)):
    d.point((x, y), fill=COPPER_L)

# ── 轮廓再压一遍，保证 1px 墨线 ──
# （poly/plate 已经描边；这里只补几处被后画的部件盖住的接缝）
hline(22, 57, 92, INK, 1)
hline(24, 56, 90, STEEL_D, 1)

os.makedirs(os.path.dirname(OUT), exist_ok=True)
img.save(OUT)
print(f"[body] {OUT} {img.size}")
