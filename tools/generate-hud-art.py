#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Arsenal Graft HUD/UI 像素美术生成器。

输出（相对 src/main/resources/assets/arsenalgraft/textures/gui/hud/）：
  frame.png        9 切片主面板（4px 角 + 可拉伸边/心）
  frame_inset.png  9 切片内容框（无铆钉、无强调线）
  button.png / button_hover.png / button_disabled.png  9 切片按钮底图
  bar_frame.png    9 切片仪表框（8x8，2px 角，中心透明）
  icon_*.png       16x16 图标：heart / armor / arcane / aether / graft / chip /
                   rift / gene / laser / missile / heat

设计口径与既有美术一致（见 docs/rift-ritual-visual-spec.md §2 与改造图标生成器）：
  1px 近黑描边、低饱和金属底、铜/金/青三色只做“仪表读数”，不做霓虹大色块。
所有图都是 16px 网格上的整数倍，HUD 里以 8 或 16 像素绘制，避免非整数采样把像素画糊掉。

用法：
  python3 tools/generate-hud-art.py
  python3 tools/generate-hud-art.py --sheet docs/images/hud/hud-art-sheet.png
"""
import os
import sys

try:
    from PIL import Image, ImageDraw
except ImportError:
    raise SystemExit("需要 Pillow: pip install pillow")

OUT_DIR = "src/main/resources/assets/arsenalgraft/textures/gui/hud"
SHEET_BG = (9, 12, 14, 255)

# ---------- 叙事色板（与 generate-modification-icons.py 同源） ----------
OUTLINE = (0x0B, 0x0E, 0x10, 255)
PANEL = (0x0E, 0x13, 0x16, 255)
PANEL_DEEP = (0x0A, 0x0E, 0x11, 255)
PANEL_LIGHT = (0x12, 0x1A, 0x1F, 255)
LINE = (0x2A, 0x36, 0x3C, 255)
LINE_SOFT = (0x3A, 0x47, 0x4E, 255)
STEEL_DEEP = (0x2A, 0x2D, 0x2E, 255)
STEEL = (0x5F, 0x63, 0x62, 255)
STEEL_LIT = (0x86, 0x8B, 0x89, 255)
STEEL_PALE = (0xA9, 0xB5, 0xB0, 255)
ACCENT = (0x7F, 0xB3, 0xBE, 255)
ACCENT_DIM = (0x4A, 0x6B, 0x72, 255)
CYAN = (0x5B, 0xE1, 0xF0, 255)
CYAN_DIM = (0x2E, 0x8A, 0x96, 255)
BIO_DEEP = (0x2B, 0x12, 0x18, 255)
BIO = (0x7B, 0x26, 0x33, 255)
BIO_LIT = (0xB8, 0x6A, 0x70, 255)
BLOOD = (0xC2, 0x4A, 0x4A, 255)
BLOOD_LIT = (0xE8, 0x8A, 0x8A, 255)
MAGIC_DEEP = (0x24, 0x1C, 0x3A, 255)
MAGIC = (0x8F, 0x6E, 0xE8, 255)
MAGIC_LIT = (0xBB, 0xA0, 0xF2, 255)
COPPER = (0xD3, 0x6B, 0x2F, 255)
GOLD = (0xD8, 0xB4, 0x5A, 255)
BONE = (0xDD, 0xD0, 0xB5, 255)
TEXT = (0xE6, 0xE1, 0xD8, 255)
DANGER = (0xBE, 0x8A, 0x7F, 255)
TRANSPARENT = (0, 0, 0, 0)


class Canvas:
    def __init__(self, w=16, h=16, fill=TRANSPARENT):
        self.img = Image.new("RGBA", (w, h), fill)
        self.w, self.h = w, h
        self.px = self.img.load()

    def set(self, x, y, c):
        if 0 <= x < self.w and 0 <= y < self.h:
            self.px[x, y] = c

    def rect(self, x, y, w, h, c):
        for yy in range(y, y + h):
            for xx in range(x, x + w):
                self.set(xx, yy, c)

    def hline(self, x, y, w, c):
        for xx in range(x, x + w):
            self.set(xx, y, c)

    def vline(self, x, y, h, c):
        for yy in range(y, y + h):
            self.set(x, yy, c)

    def frame(self, x, y, w, h, c):
        self.hline(x, y, w, c)
        self.hline(x, y + h - 1, w, c)
        self.vline(x, y, h, c)
        self.vline(x + w - 1, y, h, c)

    def poly(self, points, c):
        ImageDraw.Draw(self.img).polygon(points, fill=c)

    def ellipse_outline(self, cx, cy, rx, ry, c):
        steps = max(24, (rx + ry) * 8)
        prev = None
        import math
        for i in range(steps + 1):
            a = 2.0 * math.pi * i / steps
            p = (round(cx + math.cos(a) * rx), round(cy + math.sin(a) * ry))
            if prev is not None:
                self.line(prev[0], prev[1], p[0], p[1], c)
            prev = p

    def line(self, x0, y0, x1, y1, c):
        dx, dy = abs(x1 - x0), abs(y1 - y0)
        sx = 1 if x0 < x1 else -1
        sy = 1 if y0 < y1 else -1
        err = dx - dy
        while True:
            self.set(x0, y0, c)
            if x0 == x1 and y0 == y1:
                break
            e2 = 2 * err
            if e2 > -dy:
                err -= dy
                x0 += sx
            if e2 < dx:
                err += dx
                y0 += sy

    def save(self, name):
        path = os.path.join(OUT_DIR, name)
        os.makedirs(os.path.dirname(path), exist_ok=True)
        self.img.save(path)
        return path


# ---------- 9 切片 ----------
def make_frame(name, accent=True, bolts=True, inset=False):
    """16x16，4px 角。机加工冷钛外框 + 暖铜角铆钉（或深凹手术槽）；中心平涂可拉伸。"""
    fill = (0x0D, 0x13, 0x18, 255) if not inset else (0x08, 0x0D, 0x11, 255)
    c = Canvas(16, 16, fill)
    for (x, y) in [(0, 0), (1, 0), (0, 1), (15, 0), (14, 0), (15, 1),
                   (0, 15), (1, 15), (0, 14), (15, 15), (14, 15), (15, 14)]:
        c.set(x, y, TRANSPARENT)
    c.hline(2, 0, 12, (0x04, 0x07, 0x09, 255))
    c.hline(2, 15, 12, (0x04, 0x07, 0x09, 255))
    c.vline(0, 2, 12, (0x04, 0x07, 0x09, 255))
    c.vline(15, 2, 12, (0x04, 0x07, 0x09, 255))
    c.frame(1, 1, 14, 14, (0x14, 0x1C, 0x22, 255) if not inset else (0x0F, 0x16, 0x1B, 255))
    if not inset:
        c.frame(2, 2, 12, 12, (0x33, 0x44, 0x4E, 255))
        c.hline(4, 2, 8, (0x62, 0x7A, 0x86, 255))
        c.hline(4, 3, 8, (0x19, 0x24, 0x2B, 255))
        c.hline(4, 12, 8, (0x09, 0x0E, 0x12, 255))
        c.hline(4, 13, 8, (0x1B, 0x26, 0x2C, 255))
        c.vline(3, 4, 8, (0x14, 0x1E, 0x24, 255))
        c.vline(12, 4, 8, (0x0A, 0x10, 0x14, 255))
    else:
        c.frame(2, 2, 12, 12, (0x1E, 0x2A, 0x31, 255))
        c.hline(3, 2, 10, (0x11, 0x18, 0x1D, 255))
        c.vline(2, 3, 10, (0x11, 0x18, 0x1D, 255))
        c.hline(3, 3, 10, (0x04, 0x07, 0x0A, 255))
        c.vline(3, 3, 10, (0x04, 0x07, 0x0A, 255))
        c.hline(4, 13, 8, (0x2A, 0x39, 0x42, 255))
        c.vline(13, 4, 8, (0x25, 0x33, 0x3B, 255))
    c.rect(4, 4, 8, 8, fill)
    if accent:
        for (x, y) in [(2, 2), (13, 2), (2, 13), (13, 13)]:
            c.set(x, y, (0x8D, 0xA6, 0xB0, 255))
        for (x, y) in [(3, 2), (2, 3), (12, 2), (13, 3)]:
            c.set(x, y, (0x54, 0xA9, 0xB6, 255))
        for (x, y) in [(3, 13), (2, 12), (12, 13), (13, 12)]:
            c.set(x, y, (0x3F, 0x52, 0x5C, 255))
    if bolts:
        c.set(3, 3, (0xD6, 0x94, 0x50, 255))
        c.set(12, 3, (0xD6, 0x94, 0x50, 255))
        c.set(3, 12, (0xA4, 0x6B, 0x38, 255))
        c.set(12, 12, (0xA4, 0x6B, 0x38, 255))
    return c.save(name)


def make_button(name, hover=False, disabled=False, primary=False):
    if primary:
        fill = (0x1B, 0x49, 0x54, 255) if hover else (0x13, 0x35, 0x3F, 255)
        outer = (0x08, 0x16, 0x1B, 255)
        rim = (0x62, 0xD4, 0xE0, 255) if hover else (0x36, 0x8F, 0x9E, 255)
        top_hi = (0x96, 0xF0, 0xF7, 255) if hover else (0x5B, 0xC6, 0xD2, 255)
        bot_sh = (0x0B, 0x22, 0x29, 255)
    elif disabled:
        fill = (0x0E, 0x14, 0x18, 255)
        outer = (0x09, 0x0D, 0x10, 255)
        rim = (0x20, 0x29, 0x2F, 255)
        top_hi = (0x17, 0x20, 0x25, 255)
        bot_sh = (0x09, 0x0D, 0x10, 255)
    elif hover:
        fill = (0x22, 0x31, 0x3A, 255)
        outer = (0x0B, 0x10, 0x14, 255)
        rim = (0xD2, 0x92, 0x4E, 255)
        top_hi = (0xE8, 0xB5, 0x70, 255)
        bot_sh = (0x13, 0x1C, 0x22, 255)
    else:
        fill = (0x17, 0x22, 0x29, 255)
        outer = (0x09, 0x0E, 0x12, 255)
        rim = (0x34, 0x46, 0x50, 255)
        top_hi = (0x51, 0x67, 0x73, 255)
        bot_sh = (0x0C, 0x13, 0x18, 255)

    c = Canvas(16, 16, fill)
    for (x, y) in [(0, 0), (1, 0), (0, 1), (15, 0), (14, 0), (15, 1),
                   (0, 15), (1, 15), (0, 14), (15, 15), (14, 15), (15, 14)]:
        c.set(x, y, TRANSPARENT)
    c.frame(1, 1, 14, 14, outer)
    c.frame(2, 2, 12, 12, rim)
    c.hline(3, 2, 10, top_hi)
    c.hline(3, 3, 10, fill)
    c.hline(3, 12, 10, bot_sh)
    c.rect(3, 4, 10, 8, fill)
    return c.save(name)


def make_bar_frame():
    """16x16，2px 角，中心透明；上沿一道冷钢高光、下沿暗影。"""
    c = Canvas(16, 16, TRANSPARENT)
    c.frame(0, 0, 16, 16, (0x0A, 0x0D, 0x0F, 255))
    c.frame(1, 1, 14, 14, (0x3C, 0x49, 0x4F, 255))
    c.hline(2, 1, 12, (0x6A, 0x7C, 0x82, 255))
    c.hline(2, 14, 12, (0x12, 0x17, 0x1A, 255))
    c.vline(1, 2, 12, (0x2A, 0x35, 0x3A, 255))
    c.vline(14, 2, 12, (0x2A, 0x35, 0x3A, 255))
    return c.save("bar_frame.png")


# ---------- 图标 ----------
# 16x16 像素图：1px 近黑描边、至少两层内部结构、四侧叙事色板。
PAL = {
    '.': TRANSPARENT,
    '#': (10, 13, 14, 255),
    'k': (30, 38, 42, 255),
    'd': (55, 65, 70, 255),
    's': (95, 103, 105, 255),
    'l': (145, 155, 155, 255),
    'w': (230, 225, 210, 255),
    'r': (120, 35, 45, 255),
    'R': (165, 55, 62, 255),
    'H': (205, 105, 110, 255),
    'c': (190, 110, 50, 255),
    'g': (215, 180, 95, 255),
    'v': (100, 75, 170, 255),
    'V': (150, 125, 220, 255),
    'y': (90, 205, 215, 255),
    'Y': (45, 120, 130, 255),
    'b': (215, 205, 180, 255),
    'm': (150, 85, 45, 255),
    'M': (200, 130, 70, 255),
    'o': (200, 100, 40, 255),
    'O': (235, 150, 60, 255),
    'e': (250, 220, 150, 255),
}


def draw_map(name, rows):
    c = Canvas()
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch in PAL:
                c.set(x, y, PAL[ch])
    return c.save(name)


def make_heart():
    draw_map("icon_heart.png", [
        "................",
        "................",
        "....##....##....",
        "...#rr#..#rr#...",
        "..#rRRr##rRRr#..",
        "..#rRRRrrRRRr#..",
        "..#rRHRRRRRRr#..",
        "..#rrRRcRRRRr#..",
        "..#rrrRcRRRrr#..",
        "...#rrrRcRrr#...",
        "...#rrrrRcrr#...",
        "....#rrrrrr#....",
        ".....#rrrr#.....",
        "......#rr#......",
        ".......##.......",
        "................",
    ])


def make_armor():
    draw_map("icon_armor.png", [
        "................",
        "...##########...",
        "..#ssssssssss#..",
        "..#sllssssssd#..",
        "..#slsssssddd#..",
        "..#ssss##ssdd#..",
        "..#sss#gg#sdd#..",
        "..#sss#gg#sdd#..",
        "..#ssss##ssdd#..",
        "..#ssssssssdd#..",
        "..#ssssssssdd#..",
        "..#ssssssssdd#..",
        "...#sssssssd#...",
        "....#sssssd#....",
        ".....#sssd#.....",
        "......###.......",
    ])


def make_hunger():
    draw_map("icon_hunger.png", [
        "................",
        "..........##....",
        ".........#bb#...",
        "........#bb#....",
        ".......#bb#.....",
        "......#bb#......",
        ".....#bb#.......",
        "....##b##.......",
        "...#mmmmm#......",
        "..#mMMMMMm#.....",
        ".#mMMMMMMMm#....",
        ".#mMMMMMMMm#....",
        ".#mMMMMMMMm#....",
        "..#mMMMMMm#.....",
        "...#mmmmm#......",
        "....#####.......",
    ])


def make_arcane():
    draw_map("icon_arcane.png", [
        "................",
        ".......yy.......",
        "......####......",
        "....##vvvv##....",
        "...#vVVVVVVv#...",
        "..#vVVvvvvVVv#..",
        "..#vVv#yy#vVv#..",
        ".#yvVv#yy#vVv#y.",
        ".#yvVv#yy#vVv#y.",
        "..#vVv#yy#vVv#..",
        "..#vVVvvvvVVv#..",
        "...#vVVVVVVv#...",
        "....##vvvv##....",
        "......####......",
        ".......yy.......",
        "................",
    ])


def make_aether():
    draw_map("icon_aether.png", [
        "................",
        ".......##.......",
        ".....#vvvv#.....",
        "....#vVVVVv#....",
        "....#vV##Vv#....",
        ".....#vVVv#.....",
        "......#vv#......",
        ".g.....yy.....g.",
        "......#vv#......",
        ".....#vVVv#.....",
        "....#vV##Vv#....",
        "....#vVVVVv#....",
        ".....#vvvv#.....",
        ".......##.......",
        "................",
        "................",
    ])


def make_graft_core():
    draw_map("icon_graft.png", [
        "................",
        ".......cc.......",
        "......#gg#......",
        ".....##cc##.....",
        "...#cc#rr#cc#...",
        "..#c##rRRr##c#..",
        "..#c#rRRrrr#c#..",
        "..#c#rrrrrr#c#..",
        "..#c#rr##rr#c#..",
        "..#c#rr##rr#c#..",
        "...#c#rrrr#c#...",
        "....#c####c#....",
        ".....#cccc#.....",
        "......####......",
        "................",
        "................",
    ])


def make_chip():
    draw_map("icon_chip.png", [
        "................",
        "....#.#.#.#.....",
        "..##g#g#g#g##...",
        "..#d########d#..",
        "..#d#kkkkkk#d#..",
        "#g##k#yyyy#k##g#",
        "#g##k#y##y#k##g#",
        "#g##k#yyyy#k##g#",
        "#g##k#kkkk#k##g#",
        "..#d#kkkkkk#d#..",
        "..#d########d#..",
        "..##g#g#g#g##...",
        "....#.#.#.#.....",
        "................",
        "................",
        "................",
    ])


def make_rift():
    draw_map("icon_rift.png", [
        "................",
        ".......yy.......",
        "......#vv#......",
        ".....#vVVv#.....",
        "....#vV##Vv#....",
        "...#vV#yy#Vv#...",
        "..#vV#yyyy#Vv#..",
        "..#vV#yyyy#Vv#..",
        "..#vV#yyyy#Vv#..",
        "...#vV#yy#Vv#...",
        "....#vV##Vv#....",
        ".....#vVVv#.....",
        "......#vv#......",
        ".......yy.......",
        "................",
        "................",
    ])


def make_gene():
    draw_map("icon_gene.png", [
        "................",
        "....##....##....",
        "...#RR#..#bb#...",
        "...#RR#cc#bb#...",
        "....#RR##bb#....",
        ".....#RRbb#.....",
        ".....#RRbb#.....",
        "....#RR##bb#....",
        "...#RR#..#bb#...",
        "...#RR#..#bb#...",
        "....#RR##bb#....",
        ".....#RRbb#.....",
        "......####......",
        "................",
        "................",
        "................",
    ])


def make_laser():
    draw_map("icon_laser.png", [
        "................",
        "................",
        "................",
        "....########....",
        "...#ssssssss##..",
        "..#sllssssssyy#.",
        ".#ssssssssss#y#.",
        ".#ssss##ssss###.",
        "..#ss#cc#ss#....",
        "...#s#cc#s#.....",
        "....#s##s#......",
        "....#s##s#......",
        "....####........",
        "................",
        "................",
        "................",
    ])


def make_missile():
    draw_map("icon_missile.png", [
        "................",
        "....##..##......",
        "...#oo##oo#.....",
        "...#gg##gg#.....",
        "..#d##dd##d#....",
        "..#d#s##s#d#....",
        "..#d#s##s#d#....",
        "..#d#s##s#d#....",
        "..#d#s##s#d#....",
        "..#d#s##s#d#....",
        "..#d##dd##d#....",
        "...#d#dd#d#.....",
        "....#dddd#......",
        ".....#dd#.......",
        "......##........",
        "................",
    ])


def make_heat():
    draw_map("icon_heat.png", [
        "................",
        ".......##.......",
        "......#oo#......",
        ".....#oooo#.....",
        "....#ooggoo#....",
        "...#ooggggoo#...",
        "...#ogghhggo#...",
        "..#ooghhhhgoo#..",
        "..#ogghhhhggo#..",
        "..#ogghhhhggo#..",
        "...#ogghhggo#...",
        "....#ooggoo#....",
        ".....#oooo#.....",
        "......####......",
        "................",
        "................",
    ])


def make_table():
    draw_map("icon_table.png", [
        "................",
        "....########....",
        "...#ssyyyyss#...",
        "...#sk####ks#...",
        "....##....##....",
        ".....#d##d#.....",
        ".##############.",
        "#llssssssssssll#",
        "#sdccddddddccds#",
        ".##############.",
        "..#sd#....#ds#..",
        "..#dd#....#dd#..",
        "..#dd######dd#..",
        "..#sd#....#ds#..",
        "..####....####..",
        "................",
    ])


def make_icon_set():
    make_heart()
    make_armor()
    make_hunger()
    make_arcane()
    make_aether()
    make_graft_core()
    make_chip()
    make_rift()
    make_gene()
    make_laser()
    make_missile()
    make_heat()
    make_table()


def write_sheet(path):
    """把资源拼成一张 4x 预览图，方便美术 review 与交接。"""
    names = [
        "frame.png", "frame_inset.png", "button.png", "button_hover.png",
        "button_primary.png", "button_primary_hover.png",
        "button_disabled.png", "bar_frame.png",
        "icon_heart.png", "icon_armor.png", "icon_hunger.png", "icon_arcane.png",
        "icon_aether.png", "icon_graft.png", "icon_chip.png", "icon_rift.png",
        "icon_gene.png", "icon_laser.png", "icon_missile.png", "icon_heat.png",
        "icon_table.png",
    ]
    scale, pad, label_h = 4, 12, 14
    cols = 6
    cell_w = max(16, 20) * scale + pad
    rows = (len(names) + cols - 1) // cols
    sheet = Image.new("RGBA", (cols * cell_w + pad, rows * (20 * scale + pad + label_h) + pad), SHEET_BG)
    draw = ImageDraw.Draw(sheet)
    for i, name in enumerate(names):
        p = os.path.join(OUT_DIR, name)
        if not os.path.exists(p):
            continue
        img = Image.open(p).convert("RGBA").resize((16 * scale, 16 * scale), Image.NEAREST)
        col, row = i % cols, i // cols
        x = pad + col * cell_w
        y = pad + row * (20 * scale + pad + label_h)
        # 棋盘格底，透明区域看得见
        for by in range(0, 16 * scale, 8):
            for bx in range(0, 16 * scale, 8):
                shade = (0x1A, 0x1A, 0x1A, 255) if (bx // 8 + by // 8) % 2 else (0x22, 0x22, 0x22, 255)
                draw.rectangle([x + bx, y + by, x + bx + 7, y + by + 7], fill=shade)
        sheet.alpha_composite(img, (x, y))
        draw.text((x, y + 16 * scale + 2), name, fill=(200, 200, 200, 255))
    os.makedirs(os.path.dirname(path), exist_ok=True)
    sheet.save(path)
    print(f"[hud-art] sheet -> {path}")


def main():
    os.makedirs(OUT_DIR, exist_ok=True)
    make_frame("frame.png", accent=True, bolts=True)
    make_frame("frame_inset.png", accent=False, bolts=False, inset=True)
    make_button("button.png")
    make_button("button_hover.png", hover=True)
    make_button("button_primary.png", primary=True)
    make_button("button_primary_hover.png", hover=True, primary=True)
    make_button("button_disabled.png", disabled=True)
    make_bar_frame()
    make_icon_set()
    print(f"[hud-art] textures -> {OUT_DIR}")
    if "--sheet" in sys.argv:
        idx = sys.argv.index("--sheet")
        path = sys.argv[idx + 1] if idx + 1 < len(sys.argv) else "docs/images/hud/hud-art-sheet.png"
        write_sheet(path)


if __name__ == "__main__":
    main()
