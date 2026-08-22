#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
宿主适配器像素贴图生成器(16x16 RGBA):
  - magic_golem_adapter.png       魔法傀儡适配器
  - mechanical_automaton_adapter.png 机械人适配器
  - flesh_golem_adapter.png       血肉傀儡适配器
输出: src/main/resources/assets/arsenalgraft/textures/item/
用法: python3 tools/generate-item-pixel-art.py
"""
import os

try:
    from PIL import Image
except ImportError:
    raise SystemExit("需要 Pillow: pip install pillow")

OUT = "src/main/resources/assets/arsenalgraft/textures/item"
SIZE = 16

# 与 tools/generate-modification-icons.py 同一套叙事色板
MECH = {"body": (0x5F, 0x63, 0x62), "energy": (0xD3, 0x6B, 0x2F),
        "accent": (0xD8, 0xB4, 0x5A), "deep": (0x2A, 0x2D, 0x2E)}
MAGIC = {"body": (0x8F, 0x6E, 0xE8), "energy": (0xD8, 0xDC, 0xFF),
         "accent": (0x5D, 0x7D, 0xFF), "deep": (0x24, 0x1C, 0x3A)}
BIO = {"body": (0x7B, 0x26, 0x33), "energy": (0xB8, 0x6A, 0x70),
       "accent": (0x76, 0xB0, 0x6A), "deep": (0x2B, 0x12, 0x18)}
OUTLINE = (0x10, 0x13, 0x14)
T = (0, 0, 0, 0)


class Buf:
    def __init__(self):
        self.img = Image.new("RGBA", (SIZE, SIZE), T)

    def px(self, x, y, c):
        if 0 <= x < SIZE and 0 <= y < SIZE:
            self.img.putpixel((x, y), (c[0], c[1], c[2], 255))

    def rect(self, x, y, w, h, c):
        for yy in range(y, y + h):
            for xx in range(x, x + w):
                self.px(xx, yy, c)

    def circle(self, cx, cy, r, c):
        for dy in range(-r, r + 1):
            for dx in range(-r, r + 1):
                if dx * dx + dy * dy <= r * r + max(1, r // 2):
                    self.px(cx + dx, cy + dy, c)

    def ring(self, cx, cy, r, c):
        inner = r - 1
        for dy in range(-r, r + 1):
            for dx in range(-r, r + 1):
                d = dx * dx + dy * dy
                if inner * inner < d <= r * r + max(1, r // 2):
                    self.px(cx + dx, cy + dy, c)

    def line(self, x0, y0, x1, y1, c):
        dx = abs(x1 - x0)
        sx = 1 if x0 < x1 else -1
        dy = -abs(y1 - y0)
        sy = 1 if y0 < y1 else -1
        err = dx + dy
        while True:
            self.px(x0, y0, c)
            if x0 == x1 and y0 == y1:
                break
            e2 = 2 * err
            if e2 >= dy:
                err += dy
                x0 += sx
            if e2 <= dx:
                err += dx
                y0 += sy

    def outline(self):
        opaque = [[self.img.getpixel((x, y))[3] > 0 for x in range(SIZE)] for y in range(SIZE)]
        for y in range(SIZE):
            for x in range(SIZE):
                if opaque[y][x]:
                    continue
                near = ((x > 0 and opaque[y][x - 1]) or
                        (x < SIZE - 1 and opaque[y][x + 1]) or
                        (y > 0 and opaque[y - 1][x]) or
                        (y < SIZE - 1 and opaque[y + 1][x]))
                if near:
                    self.px(x, y, OUTLINE)

    def save(self, name):
        os.makedirs(OUT, exist_ok=True)
        self.img.save(os.path.join(OUT, name))
        print(f"[itemArt] wrote {name}")


# 魔法傀儡适配器:紫晶钥匙头 + 法阵核心 + 手柄
def magic():
    b = Buf()
    b.ring(8, 6, 5, MAGIC["body"])
    b.ring(8, 6, 3, MAGIC["deep"])
    b.circle(8, 6, 1, MAGIC["energy"])
    b.rect(7, 10, 2, 4, MAGIC["body"])
    b.rect(8, 14, 2, 1, MAGIC["accent"])
    # 四向法阵刻度
    for x, y in [(8, 1), (13, 6), (8, 11), (3, 6)]:
        b.px(x, y, MAGIC["accent"])
    b.px(5, 4, MAGIC["energy"]); b.px(11, 8, MAGIC["energy"])
    b.outline(); b.save("magic_golem_adapter.png")


# 机械人适配器:齿轮核心 + 红石插槽
def mechanical():
    b = Buf()
    b.ring(8, 8, 5, MECH["body"])
    b.ring(8, 8, 3, MECH["deep"])
    b.rect(7, 7, 2, 2, MECH["energy"])
    # 齿
    for x, y, w, h in [(6, 1, 4, 2), (12, 6, 2, 4), (6, 13, 4, 2), (2, 6, 2, 4),
                       (4, 3, 2, 2), (10, 3, 2, 2), (4, 11, 2, 2), (10, 11, 2, 2)]:
        b.rect(x, y, w, h, MECH["body"])
    b.px(8, 2, MECH["accent"]); b.px(13, 8, MECH["accent"])
    b.px(8, 14, MECH["accent"]); b.px(3, 8, MECH["accent"])
    b.outline(); b.save("mechanical_automaton_adapter.png")


# 血肉傀儡适配器:肋笼 + 血肉珠 + 骨柄
def flesh():
    b = Buf()
    b.circle(8, 7, 3, BIO["body"])
    b.circle(8, 7, 1, BIO["accent"])
    # 肋条左右
    b.line(3, 3, 3, 11, BIO["body"])
    b.line(13, 3, 13, 11, BIO["body"])
    b.line(4, 5, 12, 5, BIO["accent"])
    b.line(4, 8, 12, 8, BIO["accent"])
    b.line(4, 11, 12, 11, BIO["accent"])
    b.rect(7, 10, 2, 4, BIO["body"])
    b.rect(8, 14, 2, 1, BIO["energy"])
    b.px(5, 4, BIO["energy"]); b.px(11, 4, BIO["energy"])
    b.outline(); b.save("flesh_golem_adapter.png")


if __name__ == "__main__":
    magic()
    mechanical()
    flesh()
