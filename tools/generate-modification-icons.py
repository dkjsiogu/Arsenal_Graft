#!/usr/bin/env python3
# -*- coding: utf-8 -*-
# 改造图标生成器(Python 版):为没有贴图的 arsenal_modifications 模板补齐 16x16 RGBA 图标。
"""
改造图标生成器(Python 版):为没有贴图的 arsenal_modifications 模板补齐 16x16 RGBA 图标。
输出:src/main/resources/assets/arsenalgraft/textures/gui/modification/<id>.png

视觉规范与 tools/generate-modification-icons.cjs 完全一致:
  - 16x16 RGBA / 透明背景 / 1px 近黑描边(OUTLINE)
  - 四侧色板:MECH 锻铁灰 / MAGIC 紫晶 / BIO 血肉 / GHOST 半透明肉粉
  - 底框家族(按 body.role):
      sensor→圆环眼形  actuator→肢体块链  reservoir→罐腔+液位
      governor→盾形稳定环  converter→漏斗汇聚箭头  support→支架格栅

混搭侧(route=hybrid)15 件另有四条附加规则,见下方 HYB 色板处的注释。
其中 neural_interface / neural_signal_relay / variable_neural_stack / arcane_warframe
原由 cjs 版产出,已整体迁来重绘,cjs 版不再注册它们。

默认只生成"模板存在但 PNG 缺失"的图标。--all 重绘本生成器登记的模板,
不覆盖 CJS 负责的 26 张；--only 按明确 ID 重绘。
用法: python3 tools/generate-modification-icons.py [--all] [--only id1,id2] [--preview out.png]
"""
import glob
import json
import os
import sys

try:
    from PIL import Image
except ImportError:
    print("[modIcons] 需要 Pillow: pip install pillow", file=sys.stderr)
    raise

OUT_DIR = "src/main/resources/assets/arsenalgraft/textures/gui/modification"
TPL_DIR = "src/main/resources/data/arsenalgraft/arsenal_modifications"
SIZE = 16
W = H = SIZE

# ---------- 色板(与 cjs 版一致) ----------
OUTLINE = 0xFF101314
T = 0x00000000  # 透明
MECH = {"body": 0xFF5F6362, "energy": 0xFFD36B2F, "accent": 0xFFD8B45A, "deep": 0xFF2A2D2E}
MAGIC = {"body": 0xFF8F6EE8, "energy": 0xFFD8DCFF, "accent": 0xFF5D7DFF, "deep": 0xFF241C3A}
BIO = {"body": 0xFF7B2633, "energy": 0xFFB86A70, "accent": 0xFF76B06A, "deep": 0xFF2B1218}
GHOST_PINK = 0x96B86A70
GHOST_DEEP = 0x962B1218
COPPER = 0xFFD36B2F
GOLD = 0xFFD8B45A
WHITE = 0xFFD8DCFF
MAGIC_LIT = 0xFFBBA0F2  # 紫晶受光面，冷白仅用于刻线和镜面反光
BIO_LIT = 0xFFD99A9A
BONE = 0xFFDDD0B5
PUPIL = 0xFF141018

# ---------- 混搭侧(hybrid)专用:三相融合 ----------
# 规范见 docs/rift-ritual-visual-spec.md §2.4。三侧主色同现但"不能糊成彩虹",
# 因此混搭图标额外遵守四条:
#   1) 面积配比 6:3:1 —— 一侧主导剪影,一侧做对位结构,第三侧只留点缀,禁止三等分平铺
#   2) 相缝用 HYB 青(取自 mod-catalog 混搭标识色 #7FE3FF),既是家族识别也是对比锚点
#   3) 剪影唯一 —— 混搭 15 件互不重形,尤其禁止复用"桅杆+双弧""灰紫对半块"
#   4) 三段明暗 deep→body→energy/accent,光源固定左上
HYB = {"body": 0xFF3E9CB8, "energy": 0xFF7FE3FF, "accent": 0xFFE8FBFF, "deep": 0xFF17414F}
SLOT_BG = 0xFF1B1F24
RAIL = 0xFF3A3E42
MECH_LIT = 0xFF868B89  # 机械亮面(MECH.body 的高光档,避免 body/deep 两档拉不开)
WOOD = 0xFF6B4A2E


# ---------- 图像底座 ----------
class ImageBuf:
    __slots__ = ("w", "h", "data")

    def __init__(self, w, h, bg):
        self.w, self.h = w, h
        self.data = bytearray(w * h * 4)
        fill_rect(self, 0, 0, w, h, bg)


def px(g, x, y, color):
    fill_rect(g, x, y, 1, 1, color)


def fill_rect(g, x, y, w, h, color):
    r = (color >> 16) & 0xFF
    gr = (color >> 8) & 0xFF
    b = color & 0xFF
    a = (color >> 24) & 0xFF
    x0, y0 = max(0, x), max(0, y)
    x1, y1 = min(g.w, x + w), min(g.h, y + h)
    for yy in range(y0, y1):
        row = yy * g.w
        for xx in range(x0, x1):
            i = (row + xx) * 4
            g.data[i] = r
            g.data[i + 1] = gr
            g.data[i + 2] = b
            g.data[i + 3] = a


def draw_line(g, x0, y0, x1, y1, color):
    dx = abs(x1 - x0)
    sx = 1 if x0 < x1 else -1
    dy = -abs(y1 - y0)
    sy = 1 if y0 < y1 else -1
    err = dx + dy
    while True:
        px(g, x0, y0, color)
        if x0 == x1 and y0 == y1:
            break
        e2 = 2 * err
        if e2 >= dy:
            err += dy
            x0 += sx
        if e2 <= dx:
            err += dx
            y0 += sy


def fill_circle(g, cx, cy, r, color):
    lim = r * r + max(1, r >> 1)
    for dy in range(-r, r + 1):
        for dx in range(-r, r + 1):
            if dx * dx + dy * dy <= lim:
                px(g, cx + dx, cy + dy, color)


def ring_circle(g, cx, cy, r, color):
    hi = r * r + max(1, r >> 1)
    ri = r - 1
    lo = ri * ri + max(1, ri >> 1)
    for dy in range(-r, r + 1):
        for dx in range(-r, r + 1):
            d = dx * dx + dy * dy
            if lo < d <= hi:
                px(g, cx + dx, cy + dy, color)


def fill_diamond(g, cx, cy, radius, color):
    for y in range(cy - radius, cy + radius + 1):
        for x in range(cx - radius, cx + radius + 1):
            if abs(x - cx) + abs(y - cy) <= radius:
                px(g, x, y, color)


# 圆环的一段:keep(dx, dy) 为真的方位才画。用于镰刃这类弧形剪影。
def arc_ring(g, cx, cy, r, color, keep):
    hi = r * r + max(1, r >> 1)
    ri = r - 1
    lo = ri * ri + max(1, ri >> 1)
    for dy in range(-r, r + 1):
        for dx in range(-r, r + 1):
            d = dx * dx + dy * dy
            if lo < d <= hi and keep(dx, dy):
                px(g, cx + dx, cy + dy, color)


def chevron_up(g, cx, y, half, color):
    px(g, cx, y, color)
    for i in range(1, half + 1):
        px(g, cx - i, y + i, color)
        px(g, cx + i, y + i, color)


def chevron_down(g, cx, y, half, color):
    px(g, cx, y, color)
    for i in range(1, half + 1):
        px(g, cx - i, y - i, color)
        px(g, cx + i, y - i, color)


def chevron_right(g, cx, y, half, color):
    px(g, cx, y, color)
    for i in range(1, half + 1):
        px(g, cx - i, y - i, color)
        px(g, cx - i, y + i, color)


def chevron_left(g, cx, y, half, color):
    px(g, cx, y, color)
    for i in range(1, half + 1):
        px(g, cx + i, y - i, color)
        px(g, cx + i, y + i, color)


# 自动描边:α>0 像素的 4 邻接透明像素 → 近黑描边(只依据原始快照,不扩散)
def outline_icon(g):
    opaque = bytearray(g.w * g.h)
    for i in range(g.w * g.h):
        opaque[i] = 1 if g.data[i * 4 + 3] > 0 else 0
    for y in range(g.h):
        for x in range(g.w):
            idx = y * g.w + x
            if opaque[idx]:
                continue
            near = (
                (x > 0 and opaque[y * g.w + x - 1])
                or (x < g.w - 1 and opaque[y * g.w + x + 1])
                or (y > 0 and opaque[(y - 1) * g.w + x])
                or (y < g.h - 1 and opaque[(y + 1) * g.w + x])
            )
            if near:
                fill_rect(g, x, y, 1, 1, OUTLINE)


def save_png(path, g):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    Image.frombytes("RGBA", (g.w, g.h), bytes(g.data)).save(path)
    return path


def make_icon(draw):
    g = ImageBuf(W, H, T)
    draw(g)
    outline_icon(g)
    return g


# =========================================================
# 已登记模板的逐张绘制(按模板 id 手工像素构图)
# =========================================================

# ---- 奥术:amplifier_chamber 增幅室(support:支架腔体 + 上升增幅箭头) ----
def draw_amplifier_chamber(g):
    fill_rect(g, 4, 3, 8, 9, MAGIC["body"])
    px(g, 4, 3, T), px(g, 11, 3, T), px(g, 4, 11, T), px(g, 11, 11, T)
    fill_rect(g, 5, 4, 6, 7, MAGIC["deep"])
    chevron_up(g, 8, 9, 2, MAGIC["energy"])
    chevron_up(g, 8, 6, 1, MAGIC["accent"])
    fill_rect(g, 5, 12, 2, 1, MAGIC["body"])
    fill_rect(g, 9, 12, 2, 1, MAGIC["body"])
    px(g, 8, 12, MAGIC["accent"])


# ---- 奥术:curio_adrenal_socket 饰品肾上腺素插座(actuator:首饰嵌槽 + 电弧脉动) ----
def draw_curio_adrenal_socket(g):
    # 打开的嵌槽承接独立宝石，主体不再借用圆环剪影。
    fill_rect(g, 3, 6, 10, 5, MAGIC["body"])
    fill_rect(g, 4, 11, 8, 2, MAGIC["body"])
    fill_rect(g, 5, 6, 6, 4, MAGIC["deep"])
    fill_rect(g, 3, 6, 1, 4, MAGIC_LIT)
    fill_rect(g, 12, 6, 1, 5, MAGIC["deep"])
    fill_rect(g, 5, 12, 6, 1, MAGIC["deep"])
    fill_rect(g, 3, 4, 2, 2, MAGIC["body"])
    fill_rect(g, 11, 4, 2, 2, MAGIC["body"])
    px(g, 3, 4, MAGIC_LIT)
    px(g, 11, 4, MAGIC_LIT)
    fill_diamond(g, 8, 4, 2, MAGIC["accent"])
    px(g, 7, 4, MAGIC_LIT)
    px(g, 8, 3, MAGIC["energy"])
    fill_rect(g, 7, 8, 2, 3, MAGIC["accent"])
    px(g, 7, 8, MAGIC["energy"])
    px(g, 4, 13, MAGIC["accent"])
    px(g, 11, 13, MAGIC["accent"])


# ---- 奥术:resonant_curio_core 共鸣饰品核心(converter:悬浮棱晶 + 共振弧) ----
def draw_resonant_curio_core(g):
    for y, x, w in [(2, 8, 1), (3, 7, 3), (4, 6, 5), (5, 5, 7),
                    (6, 5, 7), (7, 5, 7), (8, 6, 5), (9, 6, 5),
                    (10, 7, 3), (11, 8, 1)]:
        fill_rect(g, x, y, w, 1, MAGIC["body"])
    draw_line(g, 8, 2, 5, 6, MAGIC_LIT)
    draw_line(g, 5, 6, 8, 11, MAGIC["accent"])
    draw_line(g, 9, 4, 11, 6, MAGIC["deep"])
    draw_line(g, 11, 6, 8, 11, MAGIC["deep"])
    fill_rect(g, 7, 5, 1, 4, MAGIC_LIT)
    fill_rect(g, 8, 4, 1, 3, MAGIC["energy"])
    px(g, 9, 8, MAGIC["accent"])
    for x, y in [(2, 4), (1, 5), (1, 6), (1, 7), (2, 8),
                 (13, 7), (14, 8), (14, 9), (14, 10), (13, 11)]:
        px(g, x, y, MAGIC["accent"])
    px(g, 2, 4, MAGIC_LIT)
    px(g, 13, 11, MAGIC_LIT)
    px(g, 8, 14, MAGIC["body"])


# ---- 奥术:arcane_curio_matrix 奥术饰品织阵(support:网格结点 + 环状编织) ----
def draw_arcane_curio_matrix(g):
    for r in (4, 8, 12):
        fill_rect(g, r - 1, r - 1, 3, 3, MAGIC["body"])
        fill_rect(g, r, r, 1, 1, MAGIC["energy"])
    fill_rect(g, 3, 3, 1, 11, MAGIC["body"])
    fill_rect(g, 13, 3, 1, 11, MAGIC["body"])
    fill_rect(g, 5, 6, 7, 1, MAGIC["accent"])
    fill_rect(g, 5, 10, 7, 1, MAGIC["accent"])
    px(g, 8, 2, MAGIC["energy"]), px(g, 8, 14, MAGIC["energy"])


# ---- 奥术:curio_amplifier_socket 饰品放大器座(support:音叉形底座 + 晶核) ----
def draw_curio_amplifier_socket(g):
    fill_rect(g, 5, 12, 6, 2, MAGIC["body"])
    fill_rect(g, 5, 12, 6, 1, MAGIC_LIT)
    fill_rect(g, 7, 9, 2, 3, MAGIC["body"])
    fill_rect(g, 8, 10, 1, 2, MAGIC["deep"])
    fill_rect(g, 4, 8, 8, 2, MAGIC["body"])
    fill_rect(g, 3, 4, 2, 5, MAGIC["body"])
    fill_rect(g, 11, 4, 2, 5, MAGIC["body"])
    fill_rect(g, 3, 4, 1, 4, MAGIC_LIT)
    fill_rect(g, 12, 5, 1, 4, MAGIC["deep"])
    fill_rect(g, 5, 9, 6, 1, MAGIC["deep"])
    fill_diamond(g, 8, 5, 2, MAGIC["accent"])
    px(g, 7, 5, MAGIC_LIT)
    px(g, 8, 4, MAGIC["energy"])
    px(g, 2, 2, MAGIC["accent"])
    px(g, 3, 1, MAGIC_LIT)
    px(g, 12, 1, MAGIC_LIT)
    px(g, 13, 2, MAGIC["accent"])


# ---- 奥术:blood_furnace 生命燃炉(converter:火炉 + 滴血) ----
def draw_blood_furnace(g):
    fill_rect(g, 4, 2, 8, 10, MAGIC["body"])
    fill_rect(g, 4, 2, 8, 2, MAGIC["accent"])
    fill_rect(g, 5, 4, 6, 6, MAGIC["deep"])
    fill_diamond(g, 8, 9, 1, MECH["energy"])
    px(g, 6, 12, BIO["body"]), px(g, 10, 12, BIO["body"])
    px(g, 7, 13, BIO["energy"]), px(g, 9, 13, BIO["energy"])
    px(g, 8, 14, BIO["energy"])


# ---- 奥术:arcane_blood_pump 蓝血泵(converter:泵体 + 流向箭头) ----
def draw_arcane_blood_pump(g):
    fill_rect(g, 3, 3, 10, 5, MAGIC["body"])
    fill_rect(g, 3, 3, 2, 5, MAGIC["accent"])
    fill_rect(g, 5, 8, 6, 2, MAGIC["body"])
    fill_rect(g, 5, 10, 6, 1, MAGIC["accent"])
    chevron_up(g, 8, 12, 1, MAGIC["energy"])
    chevron_up(g, 8, 14, 2, MAGIC["energy"])


# ---- 奥术:mana_thirst 玛那饥渴(converter:尖牙 + 虹吸弧) ----
def draw_mana_thirst(g):
    fill_rect(g, 3, 7, 2, 1, MAGIC["body"])
    fill_rect(g, 11, 7, 2, 1, MAGIC["body"])
    fill_rect(g, 5, 5, 6, 5, MAGIC["deep"])
    fill_diamond(g, 8, 8, 2, MAGIC["body"])
    fill_rect(g, 8, 5, 1, 3, MAGIC["energy"])
    px(g, 8, 4, MAGIC["accent"])
    px(g, 4, 9, MAGIC["energy"]), px(g, 12, 9, MAGIC["energy"])


# ---- 奥术:armor_furnace 护甲熔炉(converter:盾形 + 熔炉腔) ----
def draw_armor_furnace(g):
    fill_rect(g, 4, 2, 8, 10, MECH["body"])
    fill_rect(g, 4, 2, 8, 2, MECH["accent"])
    fill_rect(g, 5, 4, 6, 6, MECH["deep"])
    fill_diamond(g, 8, 9, 1, MAGIC["energy"])
    px(g, 8, 4, MAGIC["energy"])
    ring_circle(g, 8, 12, 3, MAGIC["body"])
    fill_circle(g, 8, 12, 1, MAGIC["energy"])


# ---- 奥术:arcane_blood_ward 蓝血守卫(support:心形护壁 + 生命脉冲) ----
def draw_arcane_blood_ward(g):
    fill_rect(g, 4, 3, 3, 1, MAGIC["body"])
    fill_rect(g, 9, 3, 3, 1, MAGIC["body"])
    fill_rect(g, 3, 4, 10, 4, MAGIC["body"])
    px(g, 7, 4, MAGIC["deep"])
    px(g, 8, 4, MAGIC["deep"])
    fill_rect(g, 4, 8, 8, 2, MAGIC["body"])
    fill_rect(g, 5, 10, 6, 1, MAGIC["body"])
    fill_rect(g, 6, 11, 4, 1, MAGIC["accent"])
    fill_rect(g, 7, 12, 2, 1, MAGIC["accent"])
    fill_rect(g, 4, 4, 2, 1, MAGIC_LIT)
    fill_rect(g, 3, 5, 1, 2, MAGIC_LIT)
    fill_rect(g, 11, 5, 2, 3, MAGIC["deep"])
    px(g, 10, 9, MAGIC["deep"])
    draw_line(g, 5, 7, 7, 9, MAGIC["energy"])
    draw_line(g, 7, 9, 9, 6, MAGIC["energy"])
    px(g, 10, 7, MAGIC_LIT)
    fill_rect(g, 1, 6, 1, 3, MAGIC["accent"])
    fill_rect(g, 14, 6, 1, 3, MAGIC["accent"])
    px(g, 2, 10, MAGIC["accent"])
    px(g, 13, 10, MAGIC["accent"])
# ---- 奥术:spell_feedback_loop 法术反馈环(amplifier:循环箭头环) ----
def draw_spell_feedback_loop(g):
    # 两段顺时针箭头留出断口，方向来自剪影而不是中央白色圆斑。
    fill_rect(g, 5, 2, 5, 2, MAGIC["body"])
    fill_rect(g, 10, 3, 2, 2, MAGIC["body"])
    fill_rect(g, 11, 5, 2, 2, MAGIC["body"])
    fill_rect(g, 9, 7, 5, 1, MAGIC["body"])
    fill_rect(g, 10, 8, 3, 1, MAGIC["body"])
    px(g, 11, 9, MAGIC["body"])
    fill_rect(g, 5, 2, 4, 1, MAGIC_LIT)
    px(g, 5, 2, MAGIC["energy"])
    px(g, 11, 5, MAGIC_LIT)
    fill_rect(g, 6, 12, 5, 2, MAGIC["accent"])
    fill_rect(g, 4, 11, 2, 2, MAGIC["accent"])
    fill_rect(g, 3, 9, 2, 2, MAGIC["accent"])
    fill_rect(g, 2, 8, 5, 1, MAGIC["accent"])
    fill_rect(g, 3, 7, 3, 1, MAGIC["accent"])
    px(g, 4, 6, MAGIC["accent"])
    px(g, 4, 12, MAGIC_LIT)
    px(g, 10, 12, MAGIC["body"])
    px(g, 8, 7, MAGIC["energy"])
    px(g, 7, 8, MAGIC_LIT)
    px(g, 8, 9, MAGIC["body"])
# ---- 奥术:spell_thief 法术窃贼(converter:钩爪+吸管) ----
def draw_spell_thief(g):
    fill_rect(g, 3, 2, 3, 5, MAGIC["body"])
    fill_rect(g, 5, 2, 2, 3, MAGIC["accent"])
    px(g, 8, 5, MAGIC["energy"]), px(g, 9, 5, MAGIC["energy"]), px(g, 10, 5, MAGIC["energy"])
    px(g, 10, 6, MAGIC["energy"]), px(g, 10, 7, MAGIC["energy"])
    px(g, 11, 7, MAGIC["energy"]), px(g, 11, 8, MAGIC["energy"])
    fill_rect(g, 11, 8, 4, 2, MAGIC["body"])
    fill_diamond(g, 14, 9, 2, MAGIC["energy"])
# ---- 奥术:void_wings 虚空之翼(actuator:翅膀展开 + 奥术弧) ----
def draw_void_wings(g):
    # 翼膜用完整色块，肋骨和后缘缺口共同形成展开的翼形。
    for y, x, w in [(2, 1, 1), (3, 1, 2), (4, 1, 4), (5, 1, 6),
                    (6, 1, 6), (7, 2, 5), (8, 2, 5), (9, 3, 3),
                    (10, 3, 2), (11, 3, 1)]:
        fill_rect(g, x, y, w, 1, MAGIC["body"])
        fill_rect(g, 16 - x - w, y, w, 1, MAGIC["body"])
    draw_line(g, 1, 2, 6, 7, MAGIC_LIT)
    draw_line(g, 14, 2, 9, 7, MAGIC["accent"])
    fill_rect(g, 2, 5, 3, 1, MAGIC_LIT)
    draw_line(g, 2, 6, 6, 8, MAGIC["deep"])
    draw_line(g, 13, 6, 9, 8, MAGIC["deep"])
    draw_line(g, 6, 8, 3, 11, MAGIC["accent"])
    draw_line(g, 9, 8, 12, 11, MAGIC["deep"])
    fill_rect(g, 7, 6, 2, 6, MAGIC["deep"])
    fill_rect(g, 7, 7, 1, 3, MAGIC["accent"])
    px(g, 8, 8, MAGIC["energy"])
    px(g, 8, 11, MAGIC["body"])


# ---- 奥术:arcane_sprint 魔能疾走(actuator:奔跑腿 + 风痕) ----
def draw_arcane_sprint(g):
    fill_rect(g, 9, 2, 4, 3, MAGIC["body"])
    fill_rect(g, 9, 2, 3, 1, MAGIC_LIT)
    fill_rect(g, 8, 5, 3, 2, MAGIC["body"])
    fill_rect(g, 6, 6, 3, 3, MAGIC["body"])
    fill_rect(g, 6, 6, 1, 2, MAGIC_LIT)
    fill_rect(g, 7, 9, 3, 3, MAGIC["body"])
    fill_rect(g, 9, 9, 1, 3, MAGIC["deep"])
    fill_rect(g, 8, 12, 6, 2, MAGIC["body"])
    fill_rect(g, 9, 13, 5, 1, MAGIC["deep"])
    fill_rect(g, 10, 12, 3, 1, MAGIC_LIT)
    fill_rect(g, 4, 8, 2, 3, MAGIC["deep"])
    fill_rect(g, 3, 10, 3, 2, MAGIC["accent"])
    px(g, 3, 10, MAGIC_LIT)
    px(g, 8, 8, MAGIC["accent"])
    px(g, 9, 3, MAGIC["energy"])
    fill_rect(g, 1, 4, 4, 1, MAGIC["accent"])
    fill_rect(g, 2, 7, 2, 1, MAGIC["energy"])
    px(g, 1, 11, MAGIC["accent"])
def draw_mana_overload(g):
    fill_diamond(g, 8, 8, 5, MAGIC["deep"])
    fill_diamond(g, 8, 7, 4, MAGIC["body"])
    fill_rect(g, 7, 2, 2, 2, MAGIC["body"])
    fill_rect(g, 7, 11, 2, 3, MAGIC["body"])
    draw_line(g, 7, 3, 4, 7, MAGIC_LIT)
    draw_line(g, 4, 7, 6, 9, MAGIC["accent"])
    draw_line(g, 10, 7, 8, 12, MAGIC["accent"])
    px(g, 8, 4, MAGIC["energy"])
    px(g, 7, 5, MAGIC["energy"])
    fill_rect(g, 6, 6, 3, 1, MAGIC_LIT)
    fill_rect(g, 8, 7, 2, 1, MAGIC["energy"])
    px(g, 8, 8, MAGIC["energy"])
    px(g, 7, 9, MAGIC["energy"])
    px(g, 7, 10, MAGIC_LIT)
    fill_rect(g, 11, 2, 2, 2, MAGIC["accent"])
    px(g, 11, 2, MAGIC_LIT)
    px(g, 2, 5, MAGIC["accent"])
    px(g, 13, 10, MAGIC_LIT)
    px(g, 3, 12, MAGIC["body"])
# ---- 奥术:arcane_shield 奥术护盾(support:尖底盾牌 + 立体符文) ----
def draw_focused_beam_cannon(g):
    fill_rect(g, 2, 8, 5, 5, MECH["deep"])
    fill_rect(g, 3, 8, 2, 4, MECH["body"])
    draw_line(g, 5, 10, 9, 6, GOLD)
    fill_rect(g, 6, 4, 7, 5, MECH["body"])
    fill_rect(g, 7, 3, 5, 1, WHITE)
    for x in (7, 10):
        fill_rect(g, x, 4, 1, 5, COPPER)
    fill_rect(g, 12, 5, 2, 3, 0xFF76DDEB)
    draw_line(g, 14, 6, 15, 6, WHITE)


def draw_shoulder_missile_pod(g):
    fill_rect(g, 3, 3, 10, 10, MECH["deep"])
    fill_rect(g, 2, 2, 11, 2, GOLD)
    fill_rect(g, 3, 12, 4, 2, MECH["body"])
    for y in (4, 7, 10):
        fill_rect(g, 5, y, 8, 2, MECH["body"])
        fill_rect(g, 7, y, 4, 1, WHITE)
        px(g, 12, y, 0xFFE9765B)


def draw_arcane_mantle(g):
    """绘制有肩部轮廓、织线与胸前符印的护体法衣。"""
    fill_rect(g, 5, 2, 6, 2, MAGIC["deep"])
    fill_rect(g, 3, 4, 10, 3, MAGIC["body"])
    fill_rect(g, 2, 6, 3, 7, MAGIC["accent"])
    fill_rect(g, 11, 6, 3, 7, MAGIC["deep"])
    fill_rect(g, 5, 6, 6, 8, MAGIC["body"])
    fill_rect(g, 9, 7, 2, 7, MAGIC["deep"])
    draw_line(g, 3, 4, 6, 5, MAGIC_LIT)
    draw_line(g, 12, 4, 9, 5, MAGIC_LIT)
    draw_line(g, 5, 8, 5, 12, MAGIC_LIT)
    draw_line(g, 7, 10, 7, 13, MAGIC_LIT)
    fill_diamond(g, 8, 7, 2, MAGIC["accent"])
    fill_diamond(g, 8, 7, 1, MAGIC["energy"])
    px(g, 3, 12, MAGIC["energy"])
    px(g, 12, 12, MAGIC_LIT)


def draw_cataclysm_conduit(g):
    """以垂直天柱和地面刻环表现天坠术式。"""
    ring_circle(g, 8, 11, 5, MAGIC["body"])
    draw_line(g, 3, 12, 12, 12, GOLD)
    fill_rect(g, 6, 2, 5, 9, MAGIC["deep"])
    fill_rect(g, 7, 2, 3, 10, MAGIC["body"])
    draw_line(g, 8, 1, 8, 12, WHITE)
    draw_line(g, 4, 3, 6, 6, MAGIC_LIT)
    draw_line(g, 12, 3, 10, 6, MAGIC_LIT)
    fill_diamond(g, 8, 11, 2, GOLD)
    px(g, 8, 10, WHITE)


def draw_gravitic_lattice(g):
    """以相交轨环和内陷中心表现引力织场。"""
    ring_circle(g, 8, 8, 6, MAGIC["body"])
    draw_line(g, 3, 3, 12, 12, GOLD)
    draw_line(g, 3, 12, 12, 3, MAGIC_LIT)
    fill_diamond(g, 8, 8, 3, MAGIC["accent"])
    fill_diamond(g, 8, 8, 2, MAGIC["deep"])
    px(g, 8, 8, PUPIL)
    for x, y in [(2, 8), (8, 2), (13, 8), (8, 13)]:
        px(g, x, y, WHITE)


def draw_arcane_incarnation(g):
    """以双重人形、肩部投影和金色光环表现法身。"""
    fill_rect(g, 3, 4, 3, 3, MAGIC["deep"])
    fill_rect(g, 2, 8, 5, 4, MAGIC["body"])
    fill_rect(g, 3, 11, 2, 3, MAGIC["deep"])
    ring_circle(g, 10, 4, 3, GOLD)
    fill_rect(g, 9, 3, 3, 3, MAGIC_LIT)
    fill_rect(g, 8, 7, 5, 4, MAGIC["body"])
    draw_line(g, 7, 8, 6, 11, MAGIC_LIT)
    draw_line(g, 13, 8, 14, 10, WHITE)
    fill_rect(g, 8, 11, 2, 4, MAGIC_LIT)
    fill_rect(g, 11, 11, 2, 4, MAGIC["body"])
    px(g, 10, 8, WHITE)


def draw_adaptive_epidermis(g):
    """绘制完整人形胸肩与细胞双链，表达基因强化。"""
    fill_rect(g, 6, 2, 4, 3, BONE)
    fill_rect(g, 3, 5, 10, 3, BONE)
    fill_rect(g, 2, 7, 3, 5, BIO["energy"])
    fill_rect(g, 11, 7, 3, 5, BIO["body"])
    fill_rect(g, 5, 8, 6, 6, BIO["energy"])
    fill_rect(g, 10, 8, 1, 6, BIO["body"])
    draw_line(g, 3, 5, 5, 5, WHITE)
    px(g, 6, 2, WHITE)
    for y, left in [(6, 6), (8, 7), (10, 6), (12, 7)]:
        px(g, left, y, WHITE)
        px(g, 15 - left, y, BIO["accent"])
        draw_line(g, left, y + 1, 15 - left, y + 1, BONE)


def draw_high_density_musculature(g):
    """完整前臂握拳，肌束包住骨梁，避免外翻畸变。"""
    fill_rect(g, 3, 2, 8, 5, BIO["body"])
    fill_rect(g, 2, 4, 3, 5, BIO["energy"])
    fill_rect(g, 5, 6, 6, 8, BIO["energy"])
    fill_rect(g, 10, 6, 2, 7, BIO["body"])
    fill_rect(g, 5, 2, 6, 2, BONE)
    for x in (4, 6, 8):
        draw_line(g, x, 3, x, 5, BIO_LIT)
    draw_line(g, 6, 7, 7, 12, BONE)
    draw_line(g, 8, 7, 9, 12, BIO["body"])
    fill_rect(g, 6, 13, 4, 1, WHITE)
    px(g, 12, 3, GOLD)
    px(g, 13, 5, BONE)


def draw_inertial_control(g):
    """向右上飞行的人形与弧形轨迹，手足维持正常比例。"""
    draw_line(g, 2, 12, 7, 14, BIO["body"])
    draw_line(g, 1, 9, 4, 12, BIO["energy"])
    draw_line(g, 2, 5, 2, 7, BONE)
    fill_rect(g, 10, 3, 3, 3, BONE)
    draw_line(g, 6, 8, 10, 5, BIO_LIT)
    draw_line(g, 7, 9, 11, 6, BIO["energy"])
    draw_line(g, 8, 6, 12, 2, BONE)
    draw_line(g, 6, 8, 3, 10, BONE)
    draw_line(g, 7, 10, 5, 13, BIO_LIT)
    draw_line(g, 9, 8, 11, 10, BONE)
    px(g, 10, 3, WHITE)
    px(g, 13, 1, WHITE)


def draw_cellular_reconstruction(g):
    """完整细胞膜、双链细胞核和正在愈合的边缘。"""
    fill_circle(g, 7, 8, 6, BIO["body"])
    fill_circle(g, 7, 8, 5, BIO["energy"])
    ring_circle(g, 7, 8, 6, BONE)
    for y, x in ((4, 6), (6, 8), (8, 6), (10, 8)):
        draw_line(g, x, y, 14 - x, y + 2, WHITE)
        draw_line(g, 14 - x, y, x, y + 2, BIO["body"])
        draw_line(g, 6, y + 1, 8, y + 1, BONE)
    fill_rect(g, 11, 3, 3, 4, T)
    fill_rect(g, 12, 2, 2, 2, BIO["accent"])
    px(g, 14, 5, BONE)
    px(g, 12, 7, WHITE)


def draw_arcane_shield(g):
    fill_rect(g, 3, 3, 10, 6, MAGIC["accent"])
    fill_rect(g, 4, 9, 8, 2, MAGIC["accent"])
    fill_rect(g, 5, 11, 6, 1, MAGIC["accent"])
    fill_rect(g, 6, 12, 4, 1, MAGIC["accent"])
    fill_rect(g, 7, 13, 2, 1, MAGIC["accent"])
    fill_rect(g, 4, 4, 8, 5, MAGIC["body"])
    fill_rect(g, 5, 9, 6, 1, MAGIC["body"])
    fill_rect(g, 6, 10, 4, 1, MAGIC["body"])
    fill_rect(g, 7, 11, 2, 1, MAGIC["body"])
    fill_rect(g, 9, 4, 3, 5, MAGIC["deep"])
    fill_rect(g, 9, 9, 2, 1, MAGIC["deep"])
    fill_rect(g, 3, 3, 9, 1, MAGIC_LIT)
    fill_rect(g, 3, 4, 1, 4, MAGIC_LIT)
    px(g, 4, 4, MAGIC["energy"])
    fill_rect(g, 7, 6, 2, 4, MAGIC_LIT)
    fill_rect(g, 6, 5, 4, 1, MAGIC["energy"])
    px(g, 7, 6, MAGIC["energy"])
    px(g, 8, 11, MAGIC["deep"])
def draw_arcane_amplifier(g):
    fill_rect(g, 2, 6, 2, 4, MAGIC["body"])
    fill_rect(g, 4, 5, 3, 6, MAGIC["body"])
    fill_rect(g, 7, 3, 5, 10, MAGIC["body"])
    fill_rect(g, 7, 3, 5, 1, MAGIC["accent"])
    fill_rect(g, 3, 6, 1, 4, MAGIC["deep"])
    px(g, 5, 8, MAGIC["energy"])
    px(g, 13, 5, MAGIC["accent"]), px(g, 14, 6, MAGIC["accent"])
    px(g, 13, 9, MAGIC["accent"]), px(g, 14, 8, MAGIC["accent"])
    px(g, 12, 7, MAGIC["energy"])


# ---- 奥术:arcane_counterpulse_weave 反脉冲织纹(converter:四向对撞箭头) ----
def draw_arcane_counterpulse_weave(g):
    fill_diamond(g, 8, 8, 3, MAGIC["body"])
    fill_diamond(g, 8, 8, 1, MAGIC["energy"])
    px(g, 8, 2, MAGIC["accent"]), px(g, 7, 3, MAGIC["accent"]), px(g, 9, 3, MAGIC["accent"])
    px(g, 8, 14, MAGIC["accent"]), px(g, 7, 13, MAGIC["accent"]), px(g, 9, 13, MAGIC["accent"])
    px(g, 2, 8, MAGIC["accent"]), px(g, 3, 7, MAGIC["accent"]), px(g, 3, 9, MAGIC["accent"])
    px(g, 14, 8, MAGIC["accent"]), px(g, 13, 7, MAGIC["accent"]), px(g, 13, 9, MAGIC["accent"])
    px(g, 3, 3, MAGIC["deep"]), px(g, 12, 3, MAGIC["deep"])
    px(g, 3, 12, MAGIC["deep"]), px(g, 12, 12, MAGIC["deep"])


# ---- 奥术:arcane_echo_membrane 回响膜(converter:同心膜环) ----
def draw_arcane_echo_membrane(g):
    ring_circle(g, 8, 8, 6, MAGIC["body"])
    ring_circle(g, 8, 8, 4, MAGIC["accent"])
    ring_circle(g, 8, 8, 2, MAGIC["body"])
    px(g, 8, 8, MAGIC["energy"])
    px(g, 8, 1, MAGIC["accent"]), px(g, 8, 15, MAGIC["accent"])
    px(g, 3, 6, MAGIC["energy"]), px(g, 13, 10, MAGIC["energy"])


# ---- 奥术:arcane_manifold_lattice 奥术流形晶格(converter:晶格节点汇聚) ----
def draw_arcane_manifold_lattice(g):
    for c in (5, 8, 11):
        fill_rect(g, c, 3, 1, 10, MAGIC["body"])
        fill_rect(g, 3, c, 10, 1, MAGIC["body"])
    px(g, 5, 5, MAGIC["accent"]), px(g, 11, 5, MAGIC["accent"])
    px(g, 5, 11, MAGIC["accent"]), px(g, 11, 11, MAGIC["accent"])
    px(g, 8, 5, MAGIC["energy"]), px(g, 8, 11, MAGIC["energy"])
    px(g, 5, 8, MAGIC["energy"]), px(g, 11, 8, MAGIC["energy"])
    fill_diamond(g, 8, 8, 1, MAGIC["energy"])
    px(g, 8, 13, MAGIC["accent"])


# ---- 奥术:chain_arc_coil 链弧线圈(converter:双端子 + 折线电弧) ----
def draw_chain_arc_coil(g):
    fill_rect(g, 2, 2, 5, 2, MAGIC["body"])
    fill_rect(g, 9, 12, 5, 2, MAGIC["body"])
    fill_rect(g, 2, 2, 5, 1, MAGIC["accent"])
    fill_rect(g, 9, 12, 5, 1, MAGIC["accent"])
    draw_line(g, 6, 4, 10, 8, MAGIC["body"])
    draw_line(g, 10, 8, 5, 12, MAGIC["body"])
    px(g, 6, 4, MAGIC["energy"]), px(g, 10, 8, MAGIC["energy"]), px(g, 5, 12, MAGIC["energy"])
    draw_line(g, 8, 6, 12, 6, MAGIC["accent"])
    px(g, 4, 4, MAGIC["deep"]), px(g, 11, 10, MAGIC["deep"])


# ---- 奥术:echo_throat 回声喉(reservoir:漏斗喉 + 声环) ----
def draw_echo_throat(g):
    fill_rect(g, 3, 2, 10, 4, MAGIC["body"])
    fill_rect(g, 3, 2, 10, 1, MAGIC["accent"])
    fill_rect(g, 5, 6, 6, 2, MAGIC["body"])
    fill_rect(g, 6, 8, 4, 6, MAGIC["body"])
    fill_rect(g, 7, 9, 2, 4, MAGIC["deep"])
    fill_rect(g, 6, 12, 4, 1, MAGIC["energy"])
    px(g, 2, 4, MAGIC["accent"]), px(g, 1, 5, MAGIC["accent"])
    px(g, 1, 6, MAGIC["accent"]), px(g, 2, 7, MAGIC["accent"])
    px(g, 13, 4, MAGIC["energy"]), px(g, 14, 5, MAGIC["energy"])


# ---- 奥术:overlimit_echo 超限回响(converter:满溢量表 + 溢出回环) ----
def draw_overlimit_echo(g):
    fill_rect(g, 3, 4, 6, 1, MAGIC["accent"])
    fill_rect(g, 4, 5, 4, 9, MAGIC["body"])
    fill_rect(g, 5, 6, 2, 7, MAGIC["deep"])
    fill_rect(g, 5, 3, 2, 3, MAGIC["energy"])
    fill_rect(g, 5, 8, 2, 5, MAGIC["energy"])
    px(g, 9, 2, MAGIC["accent"]), px(g, 10, 3, MAGIC["accent"])
    px(g, 11, 4, MAGIC["accent"]), px(g, 10, 5, MAGIC["accent"])
    px(g, 11, 10, MAGIC["accent"]), px(g, 10, 11, MAGIC["accent"])
    px(g, 9, 12, MAGIC["accent"]), px(g, 10, 13, MAGIC["accent"])


# ---- 奥术:thunderstrike_heart 雷霆之心(converter:心形 + 闪电) ----
def draw_thunderstrike_heart(g):
    fill_rect(g, 4, 3, 2, 1, MAGIC["body"]), fill_rect(g, 10, 3, 2, 1, MAGIC["body"])
    fill_rect(g, 3, 4, 4, 1, MAGIC["body"]), fill_rect(g, 9, 4, 4, 1, MAGIC["body"])
    fill_rect(g, 3, 5, 10, 3, MAGIC["body"])
    fill_rect(g, 4, 8, 8, 1, MAGIC["body"])
    fill_rect(g, 5, 9, 6, 1, MAGIC["body"])
    fill_rect(g, 6, 10, 4, 1, MAGIC["body"])
    fill_rect(g, 7, 11, 2, 1, MAGIC["body"])
    px(g, 4, 4, MAGIC["energy"]), px(g, 3, 5, MAGIC["energy"])
    draw_line(g, 9, 3, 6, 7, MAGIC["energy"])
    draw_line(g, 6, 7, 8, 7, MAGIC["energy"])
    draw_line(g, 8, 7, 5, 12, MAGIC["energy"])
    px(g, 9, 3, MAGIC["accent"]), px(g, 5, 12, MAGIC["accent"])


# ---- 奥术:echo_cartography_eye 回声测绘瞳(sensor:雷达环 + 测绘点) ----
def draw_echo_cartography_eye(g):
    ring_circle(g, 8, 8, 6, MAGIC["body"])
    fill_circle(g, 8, 8, 3, MAGIC["deep"])
    draw_line(g, 6, 8, 10, 8, MAGIC["accent"])
    draw_line(g, 8, 6, 8, 10, MAGIC["accent"])
    px(g, 8, 8, MAGIC["energy"])
    px(g, 10, 6, MAGIC["energy"]), px(g, 6, 10, MAGIC["energy"])
    px(g, 11, 10, MAGIC["accent"])
    px(g, 8, 1, MAGIC["accent"]), px(g, 15, 8, MAGIC["accent"])
    px(g, 8, 15, MAGIC["accent"]), px(g, 1, 8, MAGIC["accent"])


# ---- 机械:bone_clutch 骨爪离合(governor:双啮合圆盘) ----
def draw_bone_clutch(g):
    fill_circle(g, 6, 8, 4, MECH["body"])
    fill_circle(g, 10, 8, 4, MECH["body"])
    fill_circle(g, 6, 8, 2, MECH["deep"])
    fill_circle(g, 10, 8, 2, MECH["deep"])
    px(g, 6, 8, MECH["energy"]), px(g, 10, 8, MECH["accent"])
    px(g, 2, 6, MECH["deep"]), px(g, 2, 10, MECH["deep"])
    px(g, 14, 6, MECH["deep"]), px(g, 14, 10, MECH["deep"])
    px(g, 4, 4, MECH["accent"]), px(g, 10, 4, MECH["energy"])
    px(g, 6, 12, MECH["energy"]), px(g, 12, 12, MECH["accent"])


# ---- 机械:bulwark_core 壁垒核心(support:菱形盾 + 中央核心 + 侧撑) ----
def draw_bulwark_core(g):
    fill_diamond(g, 8, 8, 6, MECH["body"])
    fill_diamond(g, 8, 8, 4, MECH["deep"])
    fill_diamond(g, 8, 8, 2, MECH["energy"])
    fill_rect(g, 2, 7, 2, 2, MECH["body"])
    fill_rect(g, 12, 7, 2, 2, MECH["body"])
    px(g, 3, 8, MECH["deep"]), px(g, 12, 8, MECH["deep"])
    px(g, 8, 2, MECH["accent"]), px(g, 8, 14, MECH["accent"])
    px(g, 5, 5, MECH["accent"]), px(g, 11, 11, MECH["accent"])


# ---- 机械:earth_vein_drill_spine 地脉钻脊(converter:竖脊 + 螺旋纹 + 钻尖) ----
def draw_earth_vein_drill_spine(g):
    fill_rect(g, 6, 1, 4, 3, MECH["body"])
    fill_rect(g, 5, 4, 6, 7, MECH["body"])
    fill_rect(g, 7, 11, 2, 2, MECH["body"])
    px(g, 8, 13, MECH["body"]), px(g, 7, 14, MECH["body"]), px(g, 8, 14, MECH["body"]), px(g, 9, 14, MECH["body"])
    px(g, 8, 15, MECH["energy"])
    draw_line(g, 5, 5, 10, 7, MECH["accent"])
    draw_line(g, 5, 8, 10, 10, MECH["accent"])
    px(g, 8, 2, MECH["energy"]), px(g, 8, 6, MECH["energy"])
    px(g, 3, 12, MECH["deep"]), px(g, 12, 12, MECH["deep"])
    px(g, 2, 14, MECH["deep"]), px(g, 13, 14, MECH["deep"])


# ---- 机械:fiery_ember_core 炽焰余烬核心(converter:熔炉 + 余烬上升) ----
def draw_fiery_ember_core(g):
    fill_rect(g, 3, 5, 10, 7, MECH["body"])
    fill_rect(g, 3, 5, 10, 1, MECH["accent"])
    fill_rect(g, 5, 8, 6, 4, MECH["deep"])
    px(g, 7, 10, MECH["energy"]), px(g, 8, 9, MECH["energy"]), px(g, 9, 10, MECH["energy"])
    px(g, 8, 11, MECH["energy"]), px(g, 8, 8, MECH["accent"])
    px(g, 2, 3, MECH["energy"]), px(g, 5, 2, MECH["energy"]), px(g, 11, 2, MECH["energy"])
    px(g, 13, 4, MECH["energy"])
    fill_rect(g, 4, 12, 2, 1, MECH["body"]), fill_rect(g, 10, 12, 2, 1, MECH["body"])


# ---- 机械:giant_slayer 屠巨之刃(converter:巨型斜刃 + 豁口) ----
def draw_giant_slayer(g):
    draw_line(g, 2, 13, 11, 4, MECH["body"])
    draw_line(g, 2, 12, 11, 3, MECH["body"])
    draw_line(g, 3, 13, 12, 4, MECH["body"])
    px(g, 12, 3, MECH["energy"]), px(g, 13, 2, MECH["accent"])
    px(g, 7, 8, MECH["deep"]), px(g, 6, 9, MECH["deep"])
    px(g, 9, 6, MECH["accent"])
    fill_rect(g, 11, 12, 2, 2, MECH["deep"])
    px(g, 12, 13, MECH["accent"])


# ---- 机械:impact_overdrive_core 冲击过载核心(converter:核心 + 四向冲击箭) ----
def draw_impact_overdrive_core(g):
    fill_circle(g, 8, 8, 3, MECH["body"])
    fill_circle(g, 8, 8, 1, MECH["energy"])
    draw_line(g, 6, 6, 2, 2, MECH["accent"])
    draw_line(g, 10, 6, 14, 2, MECH["accent"])
    draw_line(g, 6, 10, 2, 14, MECH["accent"])
    draw_line(g, 10, 10, 14, 14, MECH["accent"])
    px(g, 1, 1, MECH["energy"]), px(g, 15, 1, MECH["energy"])
    px(g, 1, 15, MECH["energy"]), px(g, 15, 15, MECH["energy"])
    px(g, 8, 4, MECH["deep"]), px(g, 12, 8, MECH["deep"]), px(g, 4, 8, MECH["deep"])


# ---- 机械:ironhide_plating 铁皮装甲板(support:铆钉板 + 内框 + 能量缝) ----
def draw_ironhide_plating(g):
    fill_rect(g, 2, 2, 12, 12, MECH["body"])
    px(g, 3, 3, MECH["accent"]), px(g, 12, 3, MECH["accent"])
    px(g, 3, 12, MECH["accent"]), px(g, 12, 12, MECH["accent"])
    fill_rect(g, 4, 4, 8, 8, MECH["deep"])
    fill_rect(g, 7, 4, 2, 8, MECH["body"])
    fill_rect(g, 4, 7, 8, 2, MECH["body"])
    px(g, 8, 8, MECH["energy"])
    fill_rect(g, 5, 5, 1, 1, MECH["accent"])
    fill_rect(g, 10, 10, 1, 1, MECH["accent"])


# ---- 机械:ironwire_frame 铁线框架(support:四角节点 + 对角张线) ----
def draw_ironwire_frame(g):
    for ox, oy in ((1, 1), (12, 1), (1, 12), (12, 12)):
        fill_rect(g, ox, oy, 3, 3, MECH["body"])
        px(g, ox + 1, oy + 1, MECH["accent"])
    draw_line(g, 4, 4, 8, 8, MECH["deep"])
    draw_line(g, 11, 4, 8, 8, MECH["deep"])
    draw_line(g, 4, 11, 8, 8, MECH["deep"])
    draw_line(g, 11, 11, 8, 8, MECH["deep"])
    fill_diamond(g, 8, 8, 1, MECH["energy"])
    px(g, 3, 8, MECH["deep"]), px(g, 12, 8, MECH["deep"])


# ---- 机械:kinetic_loop_coupler 动能环耦合器(support:双环互锁) ----
def draw_kinetic_loop_coupler(g):
    ring_circle(g, 6, 7, 3, MECH["body"])
    ring_circle(g, 10, 9, 3, MECH["body"])
    px(g, 6, 7, MECH["energy"]), px(g, 10, 9, MECH["accent"])
    px(g, 8, 8, MECH["body"])
    px(g, 3, 4, MECH["accent"]), px(g, 13, 12, MECH["accent"])
    px(g, 2, 8, MECH["deep"]), px(g, 14, 8, MECH["deep"])


# ---- 机械:kinetic_momentum_matrix 动能矩阵(converter:格栅 + 对角动量箭) ----
def draw_kinetic_momentum_matrix(g):
    fill_rect(g, 2, 2, 12, 12, MECH["body"])
    fill_rect(g, 3, 3, 10, 10, MECH["deep"])
    for c in (6, 9):
        fill_rect(g, c, 3, 1, 10, MECH["body"])
        fill_rect(g, 3, c, 10, 1, MECH["body"])
    draw_line(g, 4, 11, 11, 4, MECH["energy"])
    chevron_up(g, 11, 3, 1, MECH["energy"])
    px(g, 6, 6, MECH["accent"]), px(g, 9, 6, MECH["accent"])
    px(g, 6, 9, MECH["accent"]), px(g, 9, 9, MECH["accent"])


# ---- 机械:kinetic_overdrive 动能超载(converter:满表 + 溢出箭) ----
def draw_kinetic_overdrive(g):
    fill_rect(g, 3, 7, 8, 2, MECH["body"])
    fill_rect(g, 4, 8, 6, 1, MECH["deep"])
    px(g, 4, 5, MECH["accent"]), px(g, 6, 5, MECH["accent"]), px(g, 8, 5, MECH["accent"])
    fill_rect(g, 4, 8, 7, 1, MECH["energy"])
    px(g, 12, 6, MECH["energy"]), px(g, 12, 7, MECH["energy"]), px(g, 12, 8, MECH["energy"])
    px(g, 13, 7, MECH["accent"]), px(g, 14, 7, MECH["accent"])
    chevron_right(g, 15, 7, 1, MECH["energy"])
    fill_rect(g, 3, 11, 2, 1, MECH["deep"]), fill_rect(g, 9, 11, 2, 1, MECH["deep"])


# ---- 机械:kinetic_resonator 动能谐振叉(support:音叉 + 谐振波) ----
def draw_kinetic_resonator(g):
    fill_rect(g, 7, 8, 2, 6, MECH["body"])
    fill_rect(g, 5, 2, 2, 6, MECH["body"])
    fill_rect(g, 9, 2, 2, 6, MECH["body"])
    fill_rect(g, 5, 2, 2, 1, MECH["accent"])
    fill_rect(g, 9, 2, 2, 1, MECH["accent"])
    fill_rect(g, 4, 13, 8, 1, MECH["body"])
    px(g, 2, 3, MECH["accent"]), px(g, 1, 4, MECH["accent"])
    px(g, 1, 5, MECH["accent"]), px(g, 2, 6, MECH["accent"])
    px(g, 13, 3, MECH["accent"]), px(g, 14, 4, MECH["accent"])
    px(g, 14, 5, MECH["accent"]), px(g, 13, 6, MECH["accent"])
    px(g, 8, 8, MECH["energy"]), px(g, 8, 12, MECH["deep"])


# ---- 机械:kinetic_riposte_coil 动能反击线圈(converter:弹簧 + 入射/反击箭) ----
def draw_kinetic_riposte_coil(g):
    fill_rect(g, 3, 2, 8, 2, MECH["body"])
    fill_rect(g, 3, 12, 8, 2, MECH["body"])
    draw_line(g, 5, 4, 10, 6, MECH["body"])
    draw_line(g, 10, 6, 5, 8, MECH["body"])
    draw_line(g, 5, 8, 10, 10, MECH["body"])
    draw_line(g, 10, 10, 5, 12, MECH["body"])
    px(g, 10, 6, MECH["energy"]), px(g, 5, 8, MECH["energy"]), px(g, 10, 10, MECH["energy"])
    draw_line(g, 1, 7, 4, 7, MECH["accent"])
    chevron_left(g, 1, 7, 1, MECH["accent"])
    draw_line(g, 4, 5, 1, 5, MECH["energy"])
    chevron_left(g, 1, 5, 1, MECH["energy"])


# ---- 机械:momentum_burn_gland 动量燃烧腺(converter:喷口 + 焰尾) ----
def draw_momentum_burn_gland(g):
    fill_rect(g, 6, 1, 4, 3, MECH["body"])
    px(g, 7, 2, MECH["deep"]), px(g, 9, 2, MECH["accent"])
    fill_rect(g, 5, 4, 6, 3, MECH["body"])
    fill_rect(g, 7, 7, 2, 2, MECH["body"])
    fill_rect(g, 7, 9, 2, 4, MECH["energy"])
    px(g, 8, 10, MECH["accent"]), px(g, 8, 12, MECH["accent"])
    chevron_down(g, 7, 13, 1, MECH["energy"])
    chevron_down(g, 10, 14, 1, MECH["energy"])
    px(g, 3, 5, MECH["deep"]), px(g, 12, 5, MECH["deep"])


# ---- 机械:piercing_needle 穿刺针(support:斜针 + 针眼) ----
def draw_piercing_needle(g):
    # 原图仅 19% 不透明，8px 下只剩几个孤立像素。补下端握柄与导向槽把视觉重量撑起来，
    # 针体本身保持细长——重量来自握柄，锐利感来自针尖，两者不互相稀释。
    fill_rect(g, 1, 11, 5, 4, MECH["body"])
    fill_rect(g, 2, 12, 3, 2, MECH["deep"])
    px(g, 2, 12, MECH_LIT), px(g, 4, 13, MECH["energy"])
    draw_line(g, 4, 11, 12, 3, MECH_LIT)
    draw_line(g, 5, 12, 13, 4, MECH["body"])
    draw_line(g, 6, 12, 13, 5, MECH["deep"])
    px(g, 13, 3, MECH["energy"])
    px(g, 14, 2, MECH["accent"])
    px(g, 8, 8, MECH["accent"])


# ---- 机械:pneumatic_lung_sac 气动肺囊(converter:菱形风箱 + 气箭) ----
def draw_pneumatic_lung_sac(g):
    fill_diamond(g, 8, 7, 5, MECH["body"])
    fill_diamond(g, 8, 7, 3, MECH["deep"])
    px(g, 8, 7, MECH["energy"])
    px(g, 5, 6, MECH["accent"]), px(g, 11, 8, MECH["accent"])
    fill_rect(g, 13, 6, 2, 2, MECH["body"])
    chevron_right(g, 15, 7, 1, MECH["energy"])
    px(g, 13, 4, MECH["energy"]), px(g, 14, 3, MECH["energy"])
    px(g, 2, 9, MECH["deep"]), px(g, 4, 11, MECH["deep"])


# ---- 机械:silent_veil 静默帷幕(reservoir:垂幕 + 折叠纹 + 液位) ----
def draw_silent_veil(g):
    fill_rect(g, 3, 1, 10, 14, MECH["body"])
    draw_line(g, 6, 1, 5, 14, MECH["deep"])
    draw_line(g, 10, 1, 11, 14, MECH["deep"])
    fill_rect(g, 3, 12, 10, 1, MECH["accent"])
    px(g, 4, 13, MECH["energy"]), px(g, 7, 13, MECH["energy"]), px(g, 10, 13, MECH["energy"])
    px(g, 8, 2, MECH["energy"]), px(g, 8, 6, MECH["deep"]), px(g, 8, 10, MECH["deep"])


# ---- 机械:trial_adrenal 试炼肾上腺(reservoir:试管 + 上升液位) ----
def draw_trial_adrenal(g):
    fill_rect(g, 5, 1, 6, 2, MECH["body"])
    fill_rect(g, 6, 3, 4, 2, MECH["body"])
    fill_rect(g, 4, 5, 8, 9, MECH["body"])
    px(g, 4, 5, T), px(g, 11, 5, T), px(g, 4, 13, T), px(g, 11, 13, T)
    fill_rect(g, 5, 6, 6, 7, MECH["deep"])
    fill_rect(g, 5, 11, 6, 2, MECH["energy"])
    px(g, 6, 11, MECH["accent"]), px(g, 10, 11, MECH["accent"])
    px(g, 7, 8, MECH["energy"]), px(g, 9, 9, MECH["energy"])


# ---- 机械:wing_membrane_scapula 翼膜肩胛(converter:掠翼 + 膜纹) ----
def draw_wing_membrane_scapula(g):
    draw_line(g, 2, 13, 12, 3, MECH["body"])
    draw_line(g, 2, 14, 13, 4, MECH["body"])
    draw_line(g, 3, 13, 13, 3, MECH["body"])
    draw_line(g, 7, 6, 5, 12, MECH["body"])
    draw_line(g, 10, 9, 7, 14, MECH["body"])
    px(g, 13, 3, MECH["accent"]), px(g, 14, 2, MECH["energy"])
    px(g, 8, 6, MECH["accent"]), px(g, 5, 9, MECH["energy"])
    px(g, 4, 7, MECH["deep"]), px(g, 9, 12, MECH["deep"])


# ---- 血肉:atomized_lymph 雾化淋巴(reservoir:雾化腔 + 上升微粒) ----
def draw_atomized_lymph(g):
    fill_rect(g, 4, 3, 8, 10, BIO["body"])
    px(g, 4, 3, T), px(g, 11, 3, T), px(g, 4, 12, T), px(g, 11, 12, T)
    fill_rect(g, 5, 4, 6, 8, BIO["deep"])
    px(g, 7, 10, BIO["energy"]), px(g, 6, 8, BIO["energy"]), px(g, 9, 7, BIO["energy"])
    px(g, 7, 5, BIO["energy"]), px(g, 8, 4, BIO["accent"])
    fill_rect(g, 5, 11, 6, 1, BIO["accent"])
    fill_rect(g, 7, 1, 2, 2, BIO["body"])
    px(g, 8, 1, BIO["energy"])


# ---- 生体:blood_pump_heart 血泵心室(reservoir:偏心心室 + 铜管阀体) ----
def draw_blood_pump_heart(g):
    # 铜管和偏心心室共同区分血泵与再生模块的对称红心。
    fill_rect(g, 6, 2, 2, 4, COPPER)
    px(g, 6, 2, GOLD)
    fill_rect(g, 9, 3, 2, 3, BIO["body"])
    px(g, 9, 3, BIO_LIT)
    fill_circle(g, 8, 8, 4, BIO["body"])
    fill_rect(g, 6, 11, 5, 2, BIO["body"])
    fill_rect(g, 8, 13, 2, 1, BIO["deep"])
    fill_rect(g, 5, 6, 2, 4, BIO["energy"])
    px(g, 5, 6, BIO_LIT)
    px(g, 6, 5, BIO_LIT)
    fill_rect(g, 7, 10, 1, 2, BIO["energy"])
    draw_line(g, 9, 6, 8, 9, BIO["deep"])
    draw_line(g, 8, 9, 10, 11, BIO["deep"])
    fill_rect(g, 1, 7, 4, 2, COPPER)
    fill_rect(g, 1, 7, 3, 1, GOLD)
    px(g, 1, 8, MECH["deep"])
    fill_rect(g, 11, 5, 3, 2, COPPER)
    fill_rect(g, 13, 3, 2, 3, COPPER)
    px(g, 13, 3, GOLD)
    px(g, 11, 5, GOLD)
    px(g, 11, 11, BIO["deep"])


# ---- 生体:chemical_liver_lobe 化学肝叶(converter:不对称肝叶 + 胆管) ----
def draw_chemical_liver_lobe(g):
    fill_rect(g, 4, 3, 7, 1, BIO["body"])
    fill_rect(g, 2, 4, 11, 4, BIO["body"])
    fill_rect(g, 3, 8, 9, 2, BIO["body"])
    fill_rect(g, 4, 10, 4, 1, BIO["body"])
    fill_rect(g, 5, 11, 2, 1, BIO["deep"])
    fill_rect(g, 3, 4, 5, 1, BIO["energy"])
    fill_rect(g, 2, 5, 2, 2, BIO["energy"])
    px(g, 3, 4, BIO_LIT)
    px(g, 4, 4, BIO_LIT)
    draw_line(g, 9, 5, 7, 10, BIO["deep"])
    fill_rect(g, 11, 7, 2, 2, BIO["deep"])
    px(g, 10, 5, BIO["energy"])
    fill_rect(g, 9, 9, 1, 3, BIO["accent"])
    fill_rect(g, 9, 12, 3, 1, BIO["accent"])
    fill_rect(g, 11, 10, 2, 2, BIO["accent"])
    px(g, 11, 10, BONE)
    px(g, 12, 11, BIO["deep"])


# ---- 血肉:fear_echo 恐惧回响(converter:张口 + 扩散声环) ----
def draw_fear_echo(g):
    fill_rect(g, 3, 6, 10, 5, BIO["body"])
    fill_rect(g, 4, 7, 8, 3, BIO["deep"])
    px(g, 5, 7, BIO["energy"]), px(g, 7, 7, BIO["energy"]), px(g, 9, 7, BIO["energy"]), px(g, 11, 7, BIO["energy"])
    px(g, 6, 9, BIO["energy"]), px(g, 8, 9, BIO["energy"]), px(g, 10, 9, BIO["energy"])
    px(g, 13, 5, BIO["accent"]), px(g, 14, 4, BIO["accent"])
    px(g, 14, 6, BIO["accent"]), px(g, 13, 9, BIO["accent"])
    px(g, 14, 10, BIO["accent"]), px(g, 14, 8, BIO["accent"])
    px(g, 2, 4, BIO["deep"]), px(g, 1, 10, BIO["deep"])


# ---- 血肉:grudge_spine 苦行脊(reservoir:骨质脊节 + 双侧棘刺 + 蓄怨核) ----
def draw_grudge_spine(g):
    fill_rect(g, 7, 1, 2, 14, BIO["deep"])
    for y in [2, 5, 8, 11]:
        fill_rect(g, 5, y, 6, 2, BIO["body"])
        fill_rect(g, 6, y, 3, 1, BIO["energy"])
        px(g, 6, y, BONE)
        px(g, 10, y + 1, BIO["deep"])
        px(g, 4, y - 1, BIO["energy"])
        px(g, 3, y - 1, BIO_LIT)
        px(g, 11, y - 1, BIO["body"])
        px(g, 12, y - 1, BIO["energy"])
        px(g, 7, y + 1, BIO_LIT)
    px(g, 8, 7, BIO["accent"])
    px(g, 8, 14, BIO["body"])


# ---- 生体:hunter_ear 猎手耳(converter:耳廓 + 猎听声波) ----
def draw_hunter_ear(g):
    fill_rect(g, 6, 2, 3, 1, BIO["body"])
    fill_rect(g, 4, 3, 6, 2, BIO["body"])
    fill_rect(g, 3, 5, 7, 4, BIO["body"])
    fill_rect(g, 4, 9, 5, 2, BIO["body"])
    fill_rect(g, 5, 11, 3, 2, BIO["body"])
    fill_rect(g, 6, 13, 2, 1, BIO["deep"])
    fill_rect(g, 5, 3, 3, 1, BIO_LIT)
    fill_rect(g, 4, 4, 1, 4, BIO["energy"])
    px(g, 3, 5, BIO_LIT)
    fill_rect(g, 6, 5, 3, 2, BIO["deep"])
    fill_rect(g, 8, 7, 1, 3, BIO["deep"])
    px(g, 7, 9, BIO["energy"])
    px(g, 6, 10, BIO_LIT)
    px(g, 5, 11, BIO["energy"])
    px(g, 6, 7, BIO["energy"])
    px(g, 12, 4, BIO["accent"])
    fill_rect(g, 13, 5, 1, 4, BIO["accent"])
    px(g, 12, 9, BIO["accent"])
    px(g, 11, 6, BIO["accent"])
    px(g, 11, 7, BIO["accent"])


# ---- 血肉:lodestone_navel 磁石脐(support:菱核 + 磁场线) ----
def draw_lodestone_navel(g):
    fill_diamond(g, 8, 8, 4, BIO["body"])
    fill_diamond(g, 8, 8, 2, BIO["deep"])
    px(g, 8, 8, BIO["energy"])
    px(g, 8, 3, BIO["accent"]), px(g, 8, 13, BIO["accent"])
    px(g, 4, 2, BIO["accent"]), px(g, 3, 3, BIO["accent"]), px(g, 3, 4, BIO["accent"]), px(g, 4, 5, BIO["accent"])
    px(g, 12, 11, BIO["accent"]), px(g, 13, 12, BIO["accent"]), px(g, 13, 13, BIO["accent"]), px(g, 12, 14, BIO["accent"])
    px(g, 12, 2, BIO["energy"]), px(g, 4, 13, BIO["energy"])


# ---- 血肉:return_compass_heart 归航罗盘心(support:心形 + 罗盘针) ----
def draw_return_compass_heart(g):
    fill_rect(g, 5, 4, 2, 1, BIO["body"]), fill_rect(g, 9, 4, 2, 1, BIO["body"])
    fill_rect(g, 4, 5, 3, 1, BIO["body"]), fill_rect(g, 9, 5, 3, 1, BIO["body"])
    fill_rect(g, 4, 6, 8, 2, BIO["body"])
    fill_rect(g, 5, 8, 6, 1, BIO["body"])
    fill_rect(g, 6, 9, 4, 1, BIO["body"])
    fill_rect(g, 7, 10, 2, 1, BIO["body"])
    px(g, 5, 5, BIO["energy"])
    draw_line(g, 8, 8, 8, 2, BIO["accent"])
    px(g, 8, 1, BIO["energy"]), px(g, 8, 3, BIO["energy"])
    draw_line(g, 8, 8, 11, 5, BIO["accent"])
    px(g, 12, 4, BIO["deep"]), px(g, 13, 3, BIO["deep"])


# ---- 血肉:root_weave 根系织网(governor:三根盘绕根系 + 节点) ----
def draw_root_weave(g):
    draw_line(g, 2, 2, 4, 6, BIO["body"])
    draw_line(g, 4, 6, 2, 10, BIO["body"])
    draw_line(g, 2, 10, 5, 14, BIO["body"])
    draw_line(g, 7, 1, 6, 6, BIO["body"])
    draw_line(g, 6, 6, 9, 11, BIO["body"])
    draw_line(g, 9, 11, 7, 15, BIO["body"])
    draw_line(g, 11, 2, 10, 7, BIO["body"])
    draw_line(g, 10, 7, 13, 10, BIO["body"])
    draw_line(g, 13, 10, 12, 15, BIO["body"])
    px(g, 4, 6, BIO["accent"]), px(g, 9, 11, BIO["accent"]), px(g, 10, 7, BIO["accent"])
    px(g, 7, 1, BIO["energy"]), px(g, 2, 2, BIO["deep"]), px(g, 13, 10, BIO["deep"])


# ---- 血肉:sniffer_turbinate 嗅探鼻甲(support:螺旋鼻甲 + 嗅迹微粒) ----
def draw_sniffer_turbinate(g):
    fill_circle(g, 8, 9, 5, BIO["body"])
    fill_circle(g, 8, 9, 3, BIO["deep"])
    draw_line(g, 7, 6, 5, 8, BIO["accent"])
    draw_line(g, 5, 8, 7, 9, BIO["accent"])
    draw_line(g, 7, 9, 9, 10, BIO["accent"])
    px(g, 9, 10, BIO["energy"])
    px(g, 5, 3, BIO["energy"]), px(g, 10, 4, BIO["energy"]), px(g, 7, 1, BIO["accent"])
    px(g, 12, 6, BIO["energy"]), px(g, 13, 8, BIO["accent"])


# ---- 血肉:territory_pleura 领界胸膜(governor:菱形边界 + 肋纹 + 界标) ----
def draw_territory_pleura(g):
    fill_diamond(g, 8, 8, 6, BIO["body"])
    fill_diamond(g, 8, 8, 4, BIO["deep"])
    fill_rect(g, 4, 7, 8, 1, BIO["accent"])
    fill_rect(g, 4, 9, 8, 1, BIO["accent"])
    px(g, 8, 8, BIO["energy"])
    px(g, 8, 2, BIO["energy"]), px(g, 5, 4, BIO["energy"]), px(g, 11, 4, BIO["energy"])
    px(g, 2, 8, BIO["accent"]), px(g, 14, 8, BIO["accent"])
    px(g, 5, 12, BIO["energy"]), px(g, 11, 12, BIO["energy"])


# ---- 血肉:tidal_lung 潮汐肺(converter:肺叶 + 潮线 + 液位) ----
def draw_tidal_lung(g):
    fill_rect(g, 7, 1, 2, 3, BIO["body"])
    fill_rect(g, 2, 4, 5, 8, BIO["body"])
    px(g, 2, 4, T), px(g, 2, 11, T)
    fill_rect(g, 9, 4, 5, 8, BIO["body"])
    px(g, 13, 4, T), px(g, 13, 11, T)
    draw_line(g, 6, 4, 4, 8, BIO["deep"])
    draw_line(g, 9, 4, 11, 8, BIO["deep"])
    # 与 copper_lamp_memory_lung 同为"红肺+叶脉点"，10px 下只剩两团红。
    # tidal=潮汐，把叶脉与液面换成 MAGIC 冷蓝档（调色板内既有色），
    # 下半肺整体压一层水位，形成"红肺装蓝水"的高对比读法。
    fill_rect(g, 2, 9, 5, 3, MAGIC["deep"])
    fill_rect(g, 9, 9, 5, 3, MAGIC["deep"])
    fill_rect(g, 2, 9, 5, 1, MAGIC["accent"])
    fill_rect(g, 9, 9, 5, 1, MAGIC["accent"])
    draw_line(g, 3, 7, 6, 5, MAGIC["accent"])
    draw_line(g, 12, 7, 9, 5, MAGIC["accent"])
    px(g, 3, 11, MAGIC["energy"]), px(g, 5, 11, MAGIC["energy"])
    px(g, 10, 11, MAGIC["energy"]), px(g, 12, 11, MAGIC["energy"])


# ---- 血肉:predator_marking 捕食者标记(converter:三道利爪) ----
def draw_predator_marking(g):
    draw_line(g, 2, 14, 7, 7, BIO["body"])
    draw_line(g, 5, 14, 10, 7, BIO["body"])
    draw_line(g, 8, 14, 13, 7, BIO["body"])
    px(g, 7, 7, BIO["energy"]), px(g, 10, 7, BIO["energy"]), px(g, 13, 7, BIO["energy"])
    px(g, 4, 12, BIO["accent"]), px(g, 11, 10, BIO["accent"])
    px(g, 1, 14, BIO["deep"]), px(g, 14, 14, BIO["deep"])


# ---- 血肉:wound_opener 创口开启者(converter:裂口 + 血珠) ----
def draw_wound_opener(g):
    # 原图仅 19% 不透明（一条斜线），8px 下几乎消失。改画成"撑开器"本形：
    # 上下两片对开的钳叶 + 中心转轴，剪影闭合、左右对称，缩放后仍能认出是把张开的器械。
    for i in range(5):
        fill_rect(g, 3 + i, 3 + i, 3, 1, BIO["body"])
        fill_rect(g, 3 + i, 12 - i, 3, 1, BIO["body"])
    fill_rect(g, 4, 4, 2, 1, BIO["energy"])
    fill_rect(g, 4, 11, 2, 1, BIO["energy"])
    fill_rect(g, 8, 7, 6, 1, BIO["deep"])
    fill_rect(g, 8, 8, 6, 1, BIO["deep"])
    fill_rect(g, 11, 7, 3, 2, BIO["body"])
    px(g, 13, 7, BIO["accent"])
    fill_rect(g, 7, 6, 3, 4, MECH["body"])
    px(g, 8, 7, MECH["energy"]), px(g, 8, 8, MECH["deep"])


# ---- 血肉:necrotic_feeder 坏死喂食者(converter:中央口器 + 四向吸取触须) ----
def draw_necrotic_feeder(g):
    ring_circle(g, 8, 8, 3, BIO["body"])
    fill_circle(g, 8, 8, 2, BIO["deep"])
    px(g, 8, 8, BIO["energy"])
    draw_line(g, 6, 6, 2, 2, BIO["body"])
    draw_line(g, 10, 6, 14, 2, BIO["body"])
    draw_line(g, 6, 10, 2, 14, BIO["body"])
    draw_line(g, 10, 10, 14, 14, BIO["body"])
    px(g, 2, 2, BIO["energy"]), px(g, 14, 2, BIO["energy"])
    px(g, 2, 14, BIO["energy"]), px(g, 14, 14, BIO["energy"])
    px(g, 6, 6, BIO["accent"]), px(g, 10, 10, BIO["accent"])


# ---- 血肉:bleeding_edge 流血之刃(converter:斜刃 + 滴血) ----
def draw_bleeding_edge(g):
    draw_line(g, 2, 2, 10, 10, BIO["body"])
    draw_line(g, 2, 3, 9, 11, BIO["body"])
    draw_line(g, 3, 2, 11, 10, BIO["body"])
    px(g, 1, 2, BIO["energy"]), px(g, 2, 1, BIO["accent"])
    px(g, 11, 10, BIO["deep"])
    px(g, 6, 13, BIO["energy"]), px(g, 8, 14, BIO["energy"])
    px(g, 11, 12, BIO["accent"]), px(g, 12, 13, BIO["energy"])
    px(g, 4, 5, BIO["accent"])


# ---- 血肉:blood_bastion 血之堡垒(converter:城垛 + 血池门) ----
def draw_blood_bastion(g):
    fill_rect(g, 2, 5, 12, 7, BIO["body"])
    fill_rect(g, 2, 2, 3, 3, BIO["body"])
    fill_rect(g, 7, 2, 3, 3, BIO["body"])
    fill_rect(g, 11, 2, 3, 3, BIO["body"])
    fill_rect(g, 2, 2, 12, 1, BIO["accent"])
    fill_rect(g, 6, 8, 4, 4, BIO["deep"])
    fill_rect(g, 7, 10, 2, 2, BIO["energy"])
    px(g, 7, 12, BIO["accent"])
    px(g, 4, 7, BIO["energy"]), px(g, 11, 7, BIO["energy"])


# ---- 血肉:blood_rage_gland 血怒腺(converter:腺体 + 怒脉冲环) ----
def draw_blood_rage_gland(g):
    fill_rect(g, 7, 2, 2, 3, BIO["body"])
    fill_rect(g, 4, 4, 7, 2, BIO["body"])
    fill_rect(g, 3, 6, 9, 5, BIO["body"])
    fill_rect(g, 4, 11, 7, 1, BIO["body"])
    fill_rect(g, 6, 12, 4, 1, BIO["deep"])
    px(g, 4, 3, BIO["energy"])
    px(g, 11, 5, BIO["energy"])
    px(g, 12, 8, BIO["body"])
    px(g, 2, 9, BIO["body"])
    fill_rect(g, 4, 5, 2, 2, BIO["energy"])
    px(g, 4, 5, BIO_LIT)
    fill_rect(g, 10, 7, 1, 4, BIO["deep"])
    fill_rect(g, 6, 7, 3, 3, BIO["deep"])
    px(g, 8, 6, BIO_LIT)
    px(g, 7, 7, BIO_LIT)
    fill_rect(g, 6, 8, 3, 1, BIO["energy"])
    px(g, 8, 9, BIO_LIT)
    px(g, 7, 10, BIO["energy"])
    px(g, 3, 4, BIO["accent"])
    px(g, 11, 12, BIO["accent"])
    px(g, 10, 13, BIO["accent"])


# ---- 血肉:bastion_resonator 堡垒谐振器(support:堡垒 + 谐振波) ----
def draw_bastion_resonator(g):
    fill_rect(g, 2, 3, 7, 9, BIO["body"])
    fill_rect(g, 2, 1, 2, 2, BIO["body"])
    fill_rect(g, 5, 1, 2, 2, BIO["body"])
    fill_rect(g, 7, 1, 2, 2, BIO["body"])
    fill_rect(g, 3, 6, 5, 6, BIO["deep"])
    px(g, 5, 8, BIO["energy"])
    px(g, 10, 4, BIO["accent"]), px(g, 11, 3, BIO["accent"]), px(g, 12, 4, BIO["accent"])
    px(g, 13, 3, BIO["accent"])
    px(g, 10, 8, BIO["accent"]), px(g, 11, 7, BIO["accent"]), px(g, 12, 8, BIO["accent"])
    px(g, 13, 7, BIO["accent"])
    px(g, 10, 11, BIO["energy"]), px(g, 12, 11, BIO["energy"]), px(g, 13, 10, BIO["energy"])


# ---- 血肉:ember_gland 余烬腺(converter:腺体 + 升腾余烬) ----
def draw_ember_gland(g):
    fill_circle(g, 8, 9, 4, BIO["body"])
    fill_circle(g, 8, 9, 2, BIO["deep"])
    px(g, 8, 9, BIO["energy"])
    px(g, 5, 4, BIO["energy"]), px(g, 9, 2, BIO["energy"]), px(g, 12, 6, BIO["energy"])
    px(g, 6, 1, BIO["accent"])
    px(g, 8, 4, BIO["accent"]), px(g, 11, 9, BIO["accent"])


# ---- 血肉:scarred_bone_graft 疤骨移植物(support:长骨 + 裂疤 + 缝线) ----
def draw_scarred_bone_graft(g):
    fill_rect(g, 3, 4, 10, 3, BIO["body"])
    fill_rect(g, 3, 10, 10, 2, BIO["body"])
    fill_rect(g, 2, 3, 2, 2, BIO["body"])
    fill_rect(g, 12, 3, 2, 2, BIO["body"])
    fill_rect(g, 2, 9, 2, 2, BIO["body"])
    fill_rect(g, 12, 9, 2, 2, BIO["body"])
    draw_line(g, 5, 4, 8, 6, BIO["deep"])
    draw_line(g, 8, 4, 11, 6, BIO["deep"])
    px(g, 6, 5, BIO["accent"]), px(g, 7, 6, BIO["accent"]), px(g, 9, 5, BIO["accent"])
    px(g, 8, 4, BIO["energy"]), px(g, 6, 11, BIO["accent"])


# ---- 异质:phantom_limb_loom 幻肢织机(converter:织机框 + 经线 + 幻肢) ----
def draw_phantom_limb_loom(g):
    fill_rect(g, 1, 2, 2, 12, BIO["body"])
    fill_rect(g, 13, 2, 2, 12, BIO["body"])
    fill_rect(g, 1, 2, 14, 2, BIO["body"])
    fill_rect(g, 1, 12, 14, 2, BIO["body"])
    px(g, 2, 3, BIO["accent"]), px(g, 13, 3, BIO["accent"])
    px(g, 2, 13, BIO["accent"]), px(g, 13, 13, BIO["accent"])
    for x in (5, 8, 11):
        fill_rect(g, x, 4, 1, 8, BIO["accent"])
    fill_rect(g, 5, 7, 3, 2, GHOST_PINK)
    fill_rect(g, 7, 8, 3, 2, GHOST_PINK)
    fill_rect(g, 9, 9, 3, 2, GHOST_PINK)
    px(g, 11, 9, 0xFFB86A70), px(g, 12, 10, 0xFFB86A70)
    px(g, 6, 5, GHOST_DEEP)


# ---- 混搭:assimilated_myelin 髓鞘凝缩(support:自上而下逐节收窄的髓鞘 + 郎飞结青脉冲) ----
def draw_assimilated_myelin(g):
    fill_rect(g, 7, 1, 2, 14, HYB["deep"])  # 轴突贯穿
    for hw, y in ((4, 2), (3, 5), (2, 8), (1, 11)):  # 髓鞘节:越往下越窄=凝缩
        fill_rect(g, 7 - hw, y, hw, 2, MECH["body"])
        fill_rect(g, 9, y, hw, 2, MAGIC["body"])
        fill_rect(g, 7 - hw, y + 1, hw, 1, MECH["deep"])
        fill_rect(g, 9, y + 1, hw, 1, MAGIC["deep"])
    for y in (4, 7, 10, 13):  # 郎飞结:空出来的一格才发亮
        fill_rect(g, 7, y, 2, 1, HYB["energy"])
    px(g, 3, 2, MECH["accent"]), px(g, 12, 2, MAGIC["accent"])
    fill_rect(g, 7, 1, 2, 1, HYB["accent"])
    px(g, 8, 14, HYB["energy"])


# ---- 混搭:bane_of_tank 屠坦咒(converter:铆接重甲板,咒刺自左下贯入并炸开破口) ----
def draw_bane_of_tank(g):
    fill_rect(g, 2, 2, 12, 12, MECH["deep"])  # 板背
    fill_rect(g, 3, 3, 10, 10, MECH["body"])  # 板面
    fill_rect(g, 3, 3, 10, 1, MECH_LIT)  # 上沿高光
    fill_rect(g, 3, 12, 10, 1, MECH["deep"])
    for x, y in ((4, 4), (11, 4), (4, 11), (11, 11)):
        px(g, x, y, MECH["accent"])  # 铆钉
    fill_circle(g, 8, 8, 2, T)  # 破口:透明→自动描边成黑洞
    px(g, 10, 6, T), px(g, 6, 10, T), px(g, 10, 10, T)
    px(g, 11, 5, HYB["energy"]), px(g, 12, 4, HYB["body"])  # 崩裂纹
    px(g, 5, 5, HYB["energy"]), px(g, 4, 5, HYB["body"])
    px(g, 11, 9, HYB["energy"]), px(g, 12, 10, HYB["body"])
    draw_line(g, 1, 14, 7, 9, BIO["deep"])  # 咒刺:刺尖没进破口
    draw_line(g, 2, 14, 8, 9, BIO["energy"])
    px(g, 8, 9, HYB["accent"]), px(g, 2, 13, BIO["energy"])


# ---- 混搭:executioner_contract 处刑契约(converter:斩首斜刃悬在血封契约之上) ----
def draw_executioner_contract(g):
    for x in range(2, 14):  # 斜刃:左高右低
        edge = 3 + (x - 2) // 3
        fill_rect(g, x, 1, 1, edge, MECH["body"])
        px(g, x, 1, MECH_LIT)
        px(g, x, edge - 1, MECH["deep"])  # 刃口暗带,把高光顶出来
        px(g, x, edge, MECH["accent"])
    px(g, 13, 6, HYB["accent"])  # 刃尖冷光
    fill_rect(g, 2, 9, 12, 6, WHITE)  # 契约纸
    fill_rect(g, 3, 11, 5, 1, MAGIC["deep"])  # 条款行
    fill_rect(g, 3, 13, 4, 1, MAGIC["deep"])
    fill_circle(g, 11, 12, 2, BIO["body"])  # 血封
    px(g, 11, 12, BIO["energy"]), px(g, 10, 11, BIO["energy"])
    px(g, 9, 8, HYB["energy"])  # 契成之火花


# ---- 混搭:glass_cannon_eye 玻璃大炮眼(sensor:扁杏仁眼,右下崩出缺口并坠碎) ----
def draw_glass_cannon_eye(g):
    for y, x0, w in ((6, 4, 8), (7, 2, 12), (8, 1, 14), (9, 2, 12), (10, 4, 8)):
        fill_rect(g, x0, y, w, 1, WHITE)  # 玻璃巩膜(两端出尖)
    fill_rect(g, 4, 6, 8, 1, MAGIC["accent"])  # 上睑:玻璃厚度压暗
    fill_circle(g, 8, 8, 2, MAGIC["body"])  # 虹膜
    fill_rect(g, 7, 7, 2, 2, MAGIC["deep"])  # 瞳
    px(g, 7, 7, HYB["accent"])
    px(g, 5, 7, WHITE)  # 玻璃反光
    px(g, 13, 8, T), px(g, 12, 9, T)  # 右下崩掉一角
    draw_line(g, 9, 9, 12, 12, HYB["body"])  # 单道贯穿裂纹,切出眼外
    px(g, 10, 10, HYB["energy"])
    fill_rect(g, 12, 13, 2, 1, WHITE)  # 坠落碎片


# ---- 混搭:governance_relay 治理中继(support:六边中枢 + 三路 120° 分相支线) ----
def draw_governance_relay(g):
    for y, hw in ((4, 2), (5, 3), (6, 4), (7, 4), (8, 4), (9, 4), (10, 3), (11, 2)):
        fill_rect(g, 8 - hw, y, hw * 2, 1, MECH_LIT)
    for y, hw in ((5, 2), (6, 3), (7, 3), (8, 3), (9, 3), (10, 2)):
        fill_rect(g, 8 - hw, y, hw * 2, 1, MECH["body"])
    fill_rect(g, 6, 7, 4, 2, HYB["deep"])  # 治理青芯
    fill_rect(g, 7, 7, 2, 2, HYB["energy"])
    px(g, 7, 7, HYB["accent"])
    draw_line(g, 5, 6, 3, 4, HYB["body"])  # 三条外送链路
    draw_line(g, 10, 6, 12, 4, HYB["body"])
    fill_rect(g, 7, 12, 2, 2, HYB["body"])
    fill_rect(g, 1, 2, 3, 2, MAGIC["body"]), px(g, 2, 2, MAGIC["energy"])  # 放大器池节点
    fill_rect(g, 12, 2, 3, 2, BIO["body"]), px(g, 13, 2, BIO["energy"])
    fill_rect(g, 5, 14, 6, 1, MECH["body"]), px(g, 7, 14, MECH["accent"])


# ---- 机械:governor_amplifier 调速放大盾(support:菱形盾 + 放大锥;route 实为 mechanical) ----
def draw_governor_amplifier(g):
    # 与 bulwark_core 同为 mechanical/support，原本共用"灰菱形+橙心"底框，8px 下同图。
    # 菱形留给 bulwark_core（盾=防御），本件改为竖向增益塔：底座 → 塔身 → 顶部溢出箭头，
    # 剪影从"对角对称"变成"上下有向"，主色换 GOLD 增益金。
    fill_rect(g, 3, 12, 10, 2, MECH["body"])
    fill_rect(g, 4, 13, 8, 1, MECH["deep"])
    fill_rect(g, 6, 5, 4, 7, MECH["body"])
    fill_rect(g, 7, 6, 2, 6, MECH["deep"])
    for i, y in enumerate((10, 8, 6)):
        fill_rect(g, 7, y, 2, 1, GOLD if i else MECH["energy"])
    chevron_up(g, 8, 1, 3, GOLD)
    px(g, 8, 2, MECH["energy"])
    px(g, 3, 12, MECH["accent"]), px(g, 12, 12, MECH["accent"])


# ---- 混搭:immune_memory_plate 刻痕免疫膜(governor:盾形膜 + 计数刻痕,最新一刻在记录) ----
def draw_immune_memory_plate(g):
    fill_rect(g, 3, 2, 10, 8, MECH["body"])  # 盾体
    fill_rect(g, 4, 10, 8, 1, MECH["body"])
    fill_rect(g, 5, 11, 6, 1, MECH["body"])
    fill_rect(g, 6, 12, 4, 1, MECH["body"])
    fill_rect(g, 7, 13, 2, 1, MECH["body"])
    fill_rect(g, 4, 3, 8, 7, MECH["deep"])  # 内凹膜面
    fill_rect(g, 5, 10, 6, 1, MECH["deep"])
    fill_rect(g, 6, 11, 4, 1, MECH["deep"])
    fill_rect(g, 3, 2, 10, 1, MECH["accent"])  # 顶沿高光
    for x in (5, 7, 9):  # 已凝固的记忆刻
        fill_rect(g, x, 4, 1, 5, GOLD)
    fill_rect(g, 11, 4, 1, 5, MAGIC["body"])
    draw_line(g, 4, 9, 12, 3, HYB["energy"])  # 正在记录的那一刻
    px(g, 12, 3, HYB["accent"])
    px(g, 8, 12, BIO["body"])


# ---- 混搭:momentum_loop_lattice 动量环晶格(support:晶格底 + 粗动量环 + 顺时针彗尾) ----
def draw_momentum_loop_lattice(g):
    for c in (3, 8, 13):  # 晶格
        fill_rect(g, c, 2, 1, 12, MECH["deep"])
        fill_rect(g, 2, c, 12, 1, MECH["deep"])
    px(g, 3, 3, MAGIC["accent"]), px(g, 13, 3, MAGIC["accent"])
    px(g, 3, 13, MECH["accent"]), px(g, 13, 13, MECH["accent"])
    ring_circle(g, 8, 8, 6, HYB["deep"])  # 动量环
    ring_circle(g, 8, 8, 5, HYB["body"])
    for x, y in ((6, 3), (7, 3), (8, 3), (9, 3), (10, 4), (11, 5), (12, 6), (12, 7)):
        px(g, x, y, HYB["energy"])  # 彗尾:环上一段被加速点亮
    px(g, 12, 6, HYB["accent"])
    chevron_down(g, 12, 10, 2, HYB["accent"])  # 顺时针箭头
    fill_rect(g, 7, 7, 2, 2, HYB["deep"])  # 蓄能芯
    px(g, 8, 8, HYB["energy"])


# ---- 混搭:owl_eye 夜枭眼(sensor:琥珀枭瞳 + 耳羽 + 夜色新月) ----
def draw_owl_eye(g):
    fill_circle(g, 8, 8, 6, BIO["deep"])  # 面盘羽环
    fill_circle(g, 8, 8, 5, GOLD)  # 琥珀虹膜
    fill_circle(g, 8, 8, 3, MECH["energy"])
    fill_circle(g, 8, 8, 2, PUPIL)  # 夜瞳
    px(g, 7, 6, WHITE)
    for x, y in ((2, 1), (3, 1), (3, 2), (4, 3)):  # 耳羽
        px(g, x, y, BIO["deep"])
    for x, y in ((12, 1), (13, 1), (12, 2), (11, 3)):
        px(g, x, y, BIO["deep"])
    px(g, 2, 1, BIO["body"]), px(g, 13, 1, BIO["body"])
    px(g, 1, 12, HYB["energy"]), px(g, 2, 13, HYB["energy"]), px(g, 1, 14, HYB["energy"])  # 新月
    px(g, 2, 13, HYB["accent"])


# ---- 混搭:percent_reaper 百分比收割者(converter:新月镰刃 + 木柄 + 青色百分号) ----
def draw_percent_reaper(g):
    upper_left = lambda dx, dy: dy <= 1 and dx <= 2  # noqa: E731 —— 只取左上一段弧
    arc_ring(g, 11, 10, 8, MECH["deep"], upper_left)  # 刃背
    arc_ring(g, 11, 10, 7, MECH["body"], upper_left)
    arc_ring(g, 11, 10, 6, MECH["accent"], upper_left)  # 刃口在凹侧
    draw_line(g, 11, 3, 13, 13, WOOD)  # 镰柄
    draw_line(g, 12, 3, 14, 13, WOOD)
    px(g, 12, 3, MECH_LIT), px(g, 11, 4, MECH_LIT)  # 刃座
    fill_rect(g, 13, 12, 2, 2, MECH["deep"])  # 握把
    fill_rect(g, 1, 10, 2, 2, HYB["accent"])  # 百分号
    draw_line(g, 7, 10, 2, 15, HYB["energy"])
    fill_rect(g, 6, 14, 2, 2, HYB["accent"])


# ---- 混搭:pressure_forge 压力熔炉(converter:三压导管汇入倒梯形炉膛,底部熔池发白) ----
def draw_pressure_forge(g):
    fill_rect(g, 3, 1, 2, 4, MECH["energy"])  # heat
    fill_rect(g, 7, 1, 2, 4, MAGIC["body"])  # arcane
    fill_rect(g, 11, 1, 2, 4, BIO["body"])  # rejection
    px(g, 3, 1, MECH["accent"]), px(g, 7, 1, MAGIC["accent"]), px(g, 11, 1, BIO["energy"])
    fill_rect(g, 2, 5, 12, 2, MECH["body"])  # 汇流盖
    fill_rect(g, 2, 6, 12, 1, MECH["deep"])
    for y, x0, w in ((7, 3, 10), (8, 3, 10), (9, 4, 8), (10, 4, 8), (11, 5, 6), (12, 5, 6)):
        fill_rect(g, x0, y, w, 1, MECH["body"])  # 倒梯形炉体
    for y, x0, w in ((8, 5, 6), (9, 6, 4), (10, 6, 4), (11, 7, 2)):
        fill_rect(g, x0, y, w, 1, HYB["deep"])  # 炉膛
    fill_rect(g, 6, 9, 4, 2, HYB["body"])
    fill_rect(g, 7, 10, 2, 1, HYB["energy"])
    px(g, 7, 11, HYB["accent"]), px(g, 8, 11, HYB["accent"])  # 熔池开炉
    fill_rect(g, 4, 13, 8, 2, MECH["deep"])  # 底座
    px(g, 4, 13, MECH["accent"]), px(g, 11, 13, MECH["accent"])


# ---- 混搭:arcane_warframe 奥术战甲(actuator:胸甲 + 上二实臂持械持咒 / 下二青色幻握臂,四臂成 X) ----
def draw_arcane_warframe(g):
    for y, x0, w in ((4, 5, 6), (5, 4, 8), (6, 4, 8), (7, 4, 8), (8, 5, 6),
                     (9, 5, 6), (10, 5, 6), (11, 6, 4), (12, 6, 4)):
        fill_rect(g, x0, y, w, 1, MECH["body"])  # 胸甲:上宽下窄,左机械半
        fill_rect(g, 8, y, x0 + w - 8, 1, MAGIC["body"])  # 右奥术半(以中线分相)
    fill_rect(g, 5, 4, 3, 1, MECH_LIT), fill_rect(g, 8, 4, 3, 1, MAGIC["accent"])
    fill_rect(g, 6, 12, 2, 1, MECH["deep"]), fill_rect(g, 8, 12, 2, 1, MAGIC["deep"])
    draw_line(g, 4, 6, 1, 3, MECH["body"])  # 左上臂:持械
    draw_line(g, 5, 6, 2, 3, MECH["body"])
    fill_rect(g, 1, 1, 2, 2, MECH["accent"])
    draw_line(g, 11, 6, 14, 3, MAGIC["body"])  # 右上臂:持咒
    draw_line(g, 10, 6, 13, 3, MAGIC["body"])
    fill_rect(g, 13, 1, 2, 2, MAGIC["energy"])
    draw_line(g, 5, 10, 2, 13, HYB["body"])  # 下二臂:幻握
    fill_rect(g, 1, 13, 2, 2, HYB["energy"])
    draw_line(g, 10, 10, 13, 13, HYB["body"])
    fill_rect(g, 13, 13, 2, 2, HYB["energy"])
    fill_rect(g, 6, 7, 4, 3, HYB["deep"])  # 融合核
    fill_rect(g, 7, 8, 2, 1, HYB["energy"]), px(g, 7, 8, HYB["accent"])


# ---- 混搭:neural_interface 神经接枝(support:左神经束三叉汇入右机械接口座,接驳点起青火) ----
def draw_neural_interface(g):
    fill_rect(g, 9, 3, 5, 10, MECH_LIT)  # 接口座外框
    fill_rect(g, 10, 4, 4, 8, MECH["body"])
    fill_rect(g, 10, 5, 3, 6, MECH["deep"])  # 插槽腔
    fill_rect(g, 10, 5, 3, 1, MECH["accent"])  # 三根插针
    fill_rect(g, 10, 7, 3, 1, MECH["accent"])
    fill_rect(g, 10, 9, 3, 1, MECH["accent"])
    fill_rect(g, 5, 6, 4, 4, MAGIC["body"])  # 神经束
    fill_rect(g, 5, 7, 4, 2, MAGIC["deep"])
    draw_line(g, 5, 8, 2, 5, MAGIC["body"])  # 三叉末梢
    draw_line(g, 5, 8, 2, 11, MAGIC["body"])
    draw_line(g, 5, 8, 1, 8, MAGIC["body"])
    px(g, 1, 4, MAGIC["accent"]), px(g, 1, 12, MAGIC["accent"])
    fill_rect(g, 9, 7, 1, 2, HYB["energy"])  # 接驳火花
    px(g, 9, 6, HYB["accent"]), px(g, 9, 9, HYB["accent"])


# ---- 混搭:neural_signal_relay 神经信号中继器(sensor:主锁定环把目标沿链路同步成幽灵副环) ----
def draw_neural_signal_relay(g):
    fill_circle(g, 5, 5, 4, MECH["body"])  # 主锁定环
    fill_circle(g, 5, 5, 2, SLOT_BG)
    px(g, 5, 5, HYB["energy"]), px(g, 4, 4, HYB["body"])
    fill_rect(g, 5, 0, 1, 2, MECH["accent"]), fill_rect(g, 5, 9, 1, 2, MECH["accent"])
    fill_rect(g, 0, 5, 2, 1, MECH["accent"]), fill_rect(g, 9, 5, 2, 1, MECH["accent"])
    px(g, 3, 3, MECH_LIT)
    fill_circle(g, 11, 11, 3, MAGIC["body"])  # 幽灵副环:同协议的邻近 Body
    fill_circle(g, 11, 11, 1, SLOT_BG)
    px(g, 11, 11, HYB["energy"])
    px(g, 8, 8, HYB["energy"]), px(g, 7, 7, HYB["body"]), px(g, 9, 9, HYB["body"])  # 同步链路


# ---- 混搭:variable_neural_stack 变量神经栈(support:带索引沟槽的诊断面板,槽位填充长度=变量值) ----
def draw_variable_neural_stack(g):
    fill_rect(g, 1, 2, 14, 12, MECH["body"])  # 外框
    fill_rect(g, 2, 3, 12, 10, SLOT_BG)
    fill_rect(g, 2, 3, 2, 10, RAIL)  # 索引沟槽
    px(g, 3, 4, MECH["accent"]), px(g, 3, 7, MECH["accent"]), px(g, 3, 10, MECH["accent"])
    fill_rect(g, 5, 4, 8, 2, MECH["deep"])  # 变量槽:填充长度不同
    fill_rect(g, 5, 4, 6, 2, MAGIC["body"])
    px(g, 5, 4, MAGIC["energy"])
    fill_rect(g, 5, 7, 8, 2, MECH["deep"])
    fill_rect(g, 5, 7, 3, 2, BIO["body"])
    px(g, 5, 7, BIO["energy"])
    fill_rect(g, 5, 10, 8, 2, MECH["deep"])
    fill_rect(g, 5, 10, 7, 2, HYB["body"])
    fill_rect(g, 5, 10, 7, 1, HYB["energy"])
    px(g, 12, 10, HYB["accent"]), px(g, 12, 11, HYB["accent"])  # 读取游标


# ---- 机械:static_carapace 静电甲壳(CHEST:铆钉甲板 + 中央静电折线) ----
def draw_static_carapace(g):
    fill_rect(g, 3, 2, 10, 11, MECH["body"])
    fill_rect(g, 4, 3, 8, 9, MECH["deep"])
    px(g, 3, 3, MECH["accent"]), px(g, 12, 3, MECH["accent"])
    px(g, 3, 11, MECH["accent"]), px(g, 12, 11, MECH["accent"])
    px(g, 5, 5, MECH_LIT), px(g, 10, 5, MECH_LIT)
    draw_line(g, 7, 4, 5, 8, MECH["energy"])
    draw_line(g, 5, 8, 7, 8, MECH["energy"])
    draw_line(g, 7, 8, 9, 6, MECH["energy"])
    draw_line(g, 9, 6, 11, 8, MECH["energy"])
    fill_rect(g, 7, 8, 2, 1, MECH["accent"])


# ---- 奥术:cascade_lens 链爆透镜(HEAD:三重会聚透镜 + 逐层放大箭) ----
def draw_cascade_lens(g):
    ring_circle(g, 8, 8, 6, MAGIC["body"])
    ring_circle(g, 8, 8, 4, MAGIC["deep"])
    ring_circle(g, 8, 8, 2, MAGIC["body"])
    px(g, 8, 8, MAGIC["energy"])
    chevron_right(g, 4, 3, 1, MAGIC["accent"])
    chevron_right(g, 6, 3, 2, MAGIC["accent"])
    chevron_right(g, 9, 3, 3, MAGIC["energy"])


# ---- 机械:aether_phase_engine 以太相引擎(INTERNAL:六边形能量核心 + 无限环) ----
def draw_aether_phase_engine(g):
    fill_rect(g, 2, 4, 12, 8, MECH["body"])  # 引擎底座
    fill_rect(g, 3, 5, 10, 6, MECH["deep"])
    draw_line(g, 1, 5, 4, 2, MECH["energy"]) # 左侧能量脊
    draw_line(g, 4, 2, 8, 2, MECH["energy"])
    draw_line(g, 8, 2, 12, 5, MECH["energy"])
    draw_line(g, 12, 5, 15, 5, MECH["energy"])
    draw_line(g, 1, 11, 4, 14, MECH["energy"])
    draw_line(g, 4, 14, 8, 14, MECH["energy"])
    draw_line(g, 8, 14, 12, 11, MECH["energy"])
    draw_line(g, 12, 11, 15, 11, MECH["energy"])
    fill_circle(g, 8, 8, 3, MECH["accent"])  # 中央反应芯
    fill_circle(g, 8, 8, 1, MECH["energy"])
    px(g, 8, 5, MECH["accent"]), px(g, 8, 11, MECH["accent"])
    px(g, 5, 8, MECH["accent"]), px(g, 11, 8, MECH["accent"])


# ---- 机械:aether_phase_time_field 以太相·时间缓滞(INTERNAL:时钟核心 + 散开波纹) ----
def draw_aether_phase_time_field(g):
    fill_circle(g, 8, 8, 5, MECH["body"])  # 时钟外环
    fill_circle(g, 8, 8, 3, MECH["deep"])
    px(g, 8, 8, MECH["accent"])
    draw_line(g, 8, 8, 8, 5, MECH["energy"])  # 时针
    draw_line(g, 8, 8, 11, 8, MECH["energy"])  # 分针
    px(g, 8, 8, MECH["accent"])
    ring_circle(g, 8, 8, 7, MECH["energy"])  # 外扩时间波纹
    px(g, 1, 8, MECH["accent"]), px(g, 15, 8, MECH["accent"])
    px(g, 4, 13, MECH["accent"]), px(g, 12, 13, MECH["accent"])


# ---- 机械:overcharge_accumulator 过充蓄能堆(INTERNAL:罐腔 + 液位 + 满溢爆发) ----
def draw_overcharge_accumulator(g):
    fill_rect(g, 3, 3, 10, 10, MECH["body"])
    fill_rect(g, 4, 4, 8, 8, MECH["deep"])
    fill_rect(g, 4, 8, 8, 4, MECH["energy"])
    fill_rect(g, 4, 8, 8, 1, MECH["accent"])
    chevron_up(g, 8, 3, 2, MECH["energy"])
    chevron_up(g, 8, 13, 2, MECH["accent"])
    px(g, 5, 5, MECH_LIT), px(g, 10, 5, MECH_LIT)


# ---- 血肉:vengeful_suture 复仇缝合线(CHEST:交叉缝线 + 两端伤口节) ----
def draw_vengeful_suture(g):
    draw_line(g, 3, 3, 12, 12, BIO["body"])
    draw_line(g, 12, 3, 3, 12, BIO["body"])
    draw_line(g, 3, 3, 12, 12, BIO["accent"])
    fill_circle(g, 3, 3, 1, BIO["deep"])
    fill_circle(g, 12, 12, 1, BIO["deep"])
    fill_circle(g, 12, 3, 1, BIO["energy"])
    fill_circle(g, 3, 12, 1, BIO["energy"])
    px(g, 8, 8, BIO["accent"])


# ---- 血肉:venom_drip_gland 毒液滴腺(INTERNAL:腺体 + 毒滴 + 导管) ----
def draw_venom_drip_gland(g):
    fill_circle(g, 7, 5, 3, BIO["body"])
    fill_circle(g, 7, 5, 1, BIO["accent"])
    fill_rect(g, 6, 7, 2, 3, BIO["body"])
    fill_rect(g, 5, 10, 4, 1, BIO["accent"])
    fill_rect(g, 6, 11, 2, 2, BIO["energy"])
    px(g, 7, 11, BIO["deep"])
    px(g, 10, 3, BIO["accent"]), px(g, 11, 2, BIO["energy"])


# ---- 奥术:cryo_halo 冰霜光晕(HEAD:六角冰环 + 中央晶核) ----
def draw_cryo_halo(g):
    # 与 arcane_stabilizer 同为"紫环+中心点"，10px 下无法分辨。
    # 改用 MAGIC.accent 冷蓝做环体（调色板内既有色，不新增色相；青色留给混搭线做家族标识），
    # 并把四正位换成外凸冰棱，剪影从"光滑圆环"变成"带刺冰环"。
    ring_circle(g, 8, 8, 6, MAGIC["accent"])
    for dx, dy in ((0, -1), (0, 1), (-1, 0), (1, 0)):
        px(g, 8 + dx * 7, 8 + dy * 7, MAGIC["energy"])
        px(g, 8 + dx * 6, 8 + dy * 6, MAGIC["energy"])
    px(g, 4, 4, MAGIC["energy"]), px(g, 12, 12, MAGIC["energy"])
    px(g, 12, 4, MAGIC["energy"]), px(g, 4, 12, MAGIC["energy"])
    fill_diamond(g, 8, 8, 2, MAGIC["deep"])
    px(g, 8, 8, WHITE)


# ---- 血肉:death_bloom_spore 死绽孢子(INTERNAL:中央孢子 + 六向菌丝放射) ----
def draw_death_bloom_spore(g):
    fill_circle(g, 8, 8, 3, BIO["body"])
    fill_circle(g, 8, 8, 1, BIO["accent"])
    px(g, 8, 3, BIO["energy"]), px(g, 8, 13, BIO["energy"])
    px(g, 3, 8, BIO["energy"]), px(g, 13, 8, BIO["energy"])
    px(g, 4, 4, BIO["energy"]), px(g, 12, 12, BIO["energy"])
    px(g, 12, 4, BIO["energy"]), px(g, 4, 12, BIO["energy"])
    px(g, 5, 2, BIO["accent"]), px(g, 11, 2, BIO["accent"])
    px(g, 2, 5, BIO["accent"]), px(g, 2, 11, BIO["accent"])


# ---- 机械:shatter_pulse 碎甲脉冲(INTERNAL:裂纹甲板 + 扩散冲击波) ----
def draw_shatter_pulse(g):
    fill_diamond(g, 8, 8, 5, MECH["body"])
    draw_line(g, 4, 5, 8, 8, MECH["deep"])
    draw_line(g, 8, 8, 12, 6, MECH["deep"])
    draw_line(g, 8, 8, 6, 12, MECH["deep"])
    px(g, 8, 3, MECH["accent"]), px(g, 13, 8, MECH["accent"])
    px(g, 8, 13, MECH["accent"]), px(g, 3, 8, MECH["accent"])
    px(g, 8, 8, MECH["energy"])
    chevron_up(g, 8, 2, 1, MECH["energy"])


# ---- 奥术:retribution_matrix 惩戒矩阵(CHEST:矩阵环 + 四向惩戒箭) ----
def draw_retribution_matrix(g):
    fill_diamond(g, 8, 8, 5, MAGIC["deep"])
    ring_circle(g, 8, 8, 4, MAGIC["body"])
    px(g, 8, 8, MAGIC["energy"])
    chevron_up(g, 8, 2, 1, MAGIC["accent"])
    chevron_down(g, 8, 14, 1, MAGIC["accent"])
    chevron_left(g, 2, 8, 1, MAGIC["accent"])
    chevron_right(g, 14, 8, 1, MAGIC["accent"])


# ---- 奥术:iron_resonance_coil 铁磁回响线圈(INTERNAL:线圈 + 双重回响弧) ----
def draw_iron_resonance_coil(g):
    ring_circle(g, 8, 8, 5, MAGIC["body"])
    fill_circle(g, 8, 8, 2, MAGIC["deep"])
    px(g, 8, 8, MAGIC["energy"])
    draw_line(g, 3, 3, 8, 8, MAGIC["accent"])
    draw_line(g, 13, 3, 8, 8, MAGIC["accent"])
    draw_line(g, 3, 13, 8, 8, MAGIC["accent"])
    draw_line(g, 13, 13, 8, 8, MAGIC["accent"])
    px(g, 3, 3, MAGIC["energy"]), px(g, 13, 3, MAGIC["energy"])
    px(g, 3, 13, MAGIC["energy"]), px(g, 13, 13, MAGIC["energy"])


# ---- 机械:haste_actuator 急速执行器(INTERNAL:双活塞 + 三速线) ----
def draw_haste_actuator(g):
    fill_rect(g, 3, 5, 4, 6, MECH["body"])
    fill_rect(g, 9, 5, 4, 6, MECH["body"])
    fill_rect(g, 5, 7, 6, 2, MECH["deep"])
    px(g, 8, 7, MECH["energy"]), px(g, 8, 8, MECH["energy"])
    chevron_right(g, 3, 2, 1, MECH["accent"])
    chevron_right(g, 3, 2, 2, MECH["accent"])
    chevron_right(g, 3, 2, 3, MECH["energy"])


# ---- 混搭:fortified_anchor 坚毅锚点(CHEST:锚体 + 盾环 + 六向锚刺) ----
def draw_fortified_anchor(g):
    fill_rect(g, 6, 3, 4, 10, HYB["body"])
    fill_rect(g, 6, 3, 4, 3, HYB["energy"])
    fill_rect(g, 3, 7, 10, 2, HYB["deep"])
    px(g, 3, 7, HYB["accent"]), px(g, 12, 7, HYB["accent"])
    px(g, 8, 1, HYB["accent"]), px(g, 8, 14, HYB["accent"])
    px(g, 1, 8, HYB["accent"]), px(g, 15, 8, HYB["accent"])
    ring_circle(g, 8, 8, 6, HYB["body"])
    px(g, 8, 8, HYB["energy"])


# ---- 奥术:arcane_attack_bridge 奥术打击桥(CHEST:左奥术锚点 + 桥拱 + 右攻击锚点) ----
def draw_arcane_attack_bridge(g):
    ring_circle(g, 4, 8, 3, MAGIC["body"])
    fill_diamond(g, 4, 8, 1, MAGIC["energy"])
    fill_circle(g, 12, 8, 2, MECH["body"])
    px(g, 12, 8, MECH["energy"])
    draw_line(g, 6, 9, 8, 5, MAGIC["accent"])
    draw_line(g, 8, 5, 10, 9, MAGIC["accent"])
    draw_line(g, 6, 9, 10, 9, MAGIC["body"])
    px(g, 8, 5, MAGIC["energy"])
    px(g, 8, 9, MAGIC["energy"])
    px(g, 2, 8, MAGIC["accent"])
    px(g, 14, 8, MECH["accent"])


# ---- 奥术:arcane_wings 奥术翼(旧档兼容:V形羽翼 + 中央符石) ----
def draw_arcane_wings(g):
    for i in range(5):
        fill_rect(g, 2 + i, 9 - i, 2, 1, MAGIC["body"])
        fill_rect(g, 13 - i, 9 - i, 2, 1, MAGIC["body"])
    px(g, 2, 4, MAGIC["energy"])
    px(g, 14, 4, MAGIC["energy"])
    fill_diamond(g, 8, 9, 2, MAGIC["deep"])
    px(g, 8, 9, MAGIC["energy"])
    px(g, 8, 5, MAGIC["accent"])
    px(g, 5, 5, MAGIC["accent"])
    px(g, 11, 5, MAGIC["accent"])


# ---- 机械:copper_whisker_array 铜线触须(BACK:背部基座 + 三束铜须 + 感知尖点) ----
def draw_copper_whisker_array(g):
    fill_rect(g, 7, 12, 2, 2, MECH["body"])
    fill_rect(g, 6, 12, 4, 1, MECH["accent"])
    draw_line(g, 8, 12, 4, 3, MECH["body"])
    draw_line(g, 8, 12, 8, 2, MECH["body"])
    draw_line(g, 8, 12, 12, 3, MECH["body"])
    px(g, 4, 3, MECH["energy"])
    px(g, 8, 2, MECH["accent"])
    px(g, 12, 3, MECH["energy"])
    px(g, 2, 5, MECH["accent"])
    px(g, 14, 5, MECH["accent"])
    px(g, 8, 7, MECH["energy"])


# ---- 奥术:mountain_compress 搬山压缩(HAND:山体轮廓 + 下压箭头 + 压缩方块) ----
def draw_mountain_compress(g):
    draw_line(g, 2, 8, 6, 2, MECH["body"])
    draw_line(g, 6, 2, 11, 8, MECH["body"])
    fill_rect(g, 2, 8, 10, 1, MECH["body"])
    px(g, 6, 2, MECH["accent"])
    chevron_down(g, 8, 10, 1, MAGIC["energy"])
    chevron_down(g, 8, 12, 1, MAGIC["accent"])
    fill_rect(g, 6, 13, 5, 2, MAGIC["body"])
    fill_rect(g, 7, 13, 1, 1, MAGIC["energy"])
    px(g, 10, 13, MAGIC["accent"])


# ---- 奥术:mountain_deploy 搬山还原(HAND:压缩方块 + 上托箭头 + 展开山体) ----
def draw_mountain_deploy(g):
    # 与 mountain_compress 的唯一区别原本只是 1px 箭头方向，8px 下必然糊在一起。
    # 改为冷暖对立：compress 保持冷灰山（收拢/固化），deploy 整山换 MECH.energy 暖铜
    # （释放/展开），并把山体填实、体量放大——色相与体量差在任何缩放下都活得下来。
    fill_rect(g, 6, 11, 4, 3, MAGIC["body"])
    fill_rect(g, 7, 11, 1, 1, MAGIC["energy"])
    chevron_up(g, 8, 9, 1, GOLD)
    for i in range(5):
        fill_rect(g, 7 - i, 3 + i, 3 + i * 2, 1, MECH["energy"])
    fill_rect(g, 4, 7, 9, 1, MECH["energy"])
    px(g, 7, 3, GOLD), px(g, 8, 4, GOLD)
    px(g, 4, 7, MECH["accent"]), px(g, 12, 7, MECH["accent"])
    px(g, 6, 13, GOLD)
    px(g, 10, 13, GOLD)


# ---- 血肉:subdermal_pressure_membrane 皮下压觉膜(FEET:脚底膜 + 震动波纹) ----
def draw_subdermal_pressure_membrane(g):
    fill_rect(g, 3, 11, 10, 2, BIO["body"])
    fill_rect(g, 3, 11, 10, 1, BIO["accent"])
    ring_circle(g, 8, 8, 3, BIO["energy"])
    ring_circle(g, 8, 8, 5, BIO["body"])
    px(g, 8, 8, BIO["energy"])
    px(g, 5, 13, BIO["accent"])
    px(g, 8, 13, BIO["energy"])
    px(g, 11, 13, BIO["accent"])
    px(g, 4, 4, BIO["energy"])
    px(g, 12, 4, BIO["energy"])


# =========================================================
# 注册表:模板 id → 绘制函数
# =========================================================
# ---- 机械动力链:thermal_boiler_core 热能锅炉核心(converter:锅炉腔 + 上升蒸汽) ----
def draw_thermal_boiler_core(g):
    # 锅炉本体:厚壁罐 + 底部火口,顶上冒蒸汽——一眼读出"烧出蒸汽"。
    fill_rect(g, 4, 6, 8, 8, MECH["body"])
    fill_rect(g, 5, 7, 6, 6, MECH["deep"])
    px(g, 4, 6, T), px(g, 11, 6, T), px(g, 4, 13, T), px(g, 11, 13, T)
    fill_rect(g, 5, 11, 6, 2, MECH["energy"])
    fill_rect(g, 6, 12, 4, 1, GOLD)
    fill_rect(g, 5, 7, 6, 1, MECH_LIT)
    # 蒸汽:两股错开的团絮,别画成直线否则读成天线。
    px(g, 6, 4, WHITE), px(g, 7, 3, WHITE), px(g, 6, 2, WHITE)
    px(g, 9, 4, MECH_LIT), px(g, 10, 3, WHITE), px(g, 9, 2, MECH_LIT)
    px(g, 8, 5, WHITE)


# ---- 机械动力链:hydraulic_compressor 液压压缩机(converter:活塞 + 受压腔) ----
def draw_hydraulic_compressor(g):
    # 活塞杆自上而下压进腔体,腔体两侧鼓出——"压缩"靠形态而不是靠符号。
    fill_rect(g, 7, 1, 2, 5, MECH_LIT)
    fill_rect(g, 5, 5, 6, 2, MECH["body"])
    fill_rect(g, 3, 8, 10, 6, MECH["body"])
    fill_rect(g, 4, 9, 8, 4, MECH["deep"])
    px(g, 3, 8, T), px(g, 12, 8, T), px(g, 3, 13, T), px(g, 12, 13, T)
    fill_rect(g, 4, 11, 8, 2, MAGIC["accent"])
    fill_rect(g, 4, 11, 8, 1, MAGIC["energy"])
    px(g, 2, 10, MECH["body"]), px(g, 13, 10, MECH["body"])
    px(g, 7, 5, GOLD)


# ---- 机械动力链:arc_capacitor_bank 电弧电容组(converter:双极板 + 弧光) ----
def draw_arc_capacitor_bank(g):
    # 两片极板夹一道电弧:电容最直白的画法,且与锅炉/活塞的剪影完全不撞。
    fill_rect(g, 2, 3, 3, 10, MECH["body"])
    fill_rect(g, 11, 3, 3, 10, MECH["body"])
    fill_rect(g, 3, 4, 1, 8, MECH_LIT)
    fill_rect(g, 12, 4, 1, 8, MECH["deep"])
    # 锯齿弧光:中间三段折线,颜色用魔能蓝白档表示"电"。
    draw_line(g, 6, 4, 8, 7, MAGIC["energy"])
    draw_line(g, 8, 7, 6, 9, MAGIC["accent"])
    draw_line(g, 6, 9, 9, 12, MAGIC["energy"])
    px(g, 7, 6, WHITE), px(g, 7, 10, WHITE)
    px(g, 2, 3, T), px(g, 4, 3, T), px(g, 11, 3, T), px(g, 13, 3, T)
    px(g, 2, 12, T), px(g, 4, 12, T), px(g, 11, 12, T), px(g, 13, 12, T)


# ---- 机械动力链:condensate_return 冷凝回流器(converter:冷凝盘管 + 回流滴) ----
def draw_condensate_return(g):
    # 蛇���盘管 + 底部集液槽:与锅炉(罐+火)、压缩机(活塞)、电容组(极板)剪影都不撞。
    for i, y in enumerate((3, 6, 9)):
        fill_rect(g, 3, y, 10, 1, MECH_LIT if i % 2 == 0 else MECH["body"])
        if i < 2:
            px(g, 12 if i % 2 == 0 else 3, y + 1, MECH["body"])
            px(g, 12 if i % 2 == 0 else 3, y + 2, MECH["body"])
    # 冷凝滴落:蒸汽(白)进、液压(蓝)出,把"相变"画出来。
    px(g, 5, 2, WHITE), px(g, 8, 1, WHITE), px(g, 11, 2, WHITE)
    fill_rect(g, 4, 12, 8, 2, MAGIC["accent"])
    fill_rect(g, 4, 12, 8, 1, MAGIC["energy"])
    px(g, 6, 11, MAGIC["accent"]), px(g, 9, 11, MAGIC["accent"])


DRAWS = {
    "amplifier_chamber": draw_amplifier_chamber,
    "arcane_amplifier": draw_arcane_amplifier,
    "arcane_counterpulse_weave": draw_arcane_counterpulse_weave,
    "arcane_echo_membrane": draw_arcane_echo_membrane,
    "arcane_manifold_lattice": draw_arcane_manifold_lattice,
    "arcane_warframe": draw_arcane_warframe,
    "assimilated_myelin": draw_assimilated_myelin,
    "atomized_lymph": draw_atomized_lymph,
    "bane_of_tank": draw_bane_of_tank,
    "bastion_resonator": draw_bastion_resonator,
    "bleeding_edge": draw_bleeding_edge,
    "void_wings": draw_void_wings,
    "arcane_sprint": draw_arcane_sprint,
    "blood_bastion": draw_blood_bastion,
    "blood_pump_heart": draw_blood_pump_heart,
    "blood_rage_gland": draw_blood_rage_gland,
    "bone_clutch": draw_bone_clutch,
    "bulwark_core": draw_bulwark_core,
    "chain_arc_coil": draw_chain_arc_coil,
    "cascade_lens": draw_cascade_lens,
    "arcane_blood_pump": draw_arcane_blood_pump,
    "arcane_blood_ward": draw_arcane_blood_ward,
    "armor_furnace": draw_armor_furnace,
    "blood_furnace": draw_blood_furnace,
    "mana_thirst": draw_mana_thirst,
    "chemical_liver_lobe": draw_chemical_liver_lobe,
    "cryo_halo": draw_cryo_halo,
    "curio_adrenal_socket": draw_curio_adrenal_socket,
    "curio_amplifier_socket": draw_curio_amplifier_socket,
    "arcane_curio_matrix": draw_arcane_curio_matrix,
    "resonant_curio_core": draw_resonant_curio_core,
    "death_bloom_spore": draw_death_bloom_spore,
    "earth_vein_drill_spine": draw_earth_vein_drill_spine,
    "echo_cartography_eye": draw_echo_cartography_eye,
    "echo_throat": draw_echo_throat,
    "ember_gland": draw_ember_gland,
    "executioner_contract": draw_executioner_contract,
    "fear_echo": draw_fear_echo,
    "fiery_ember_core": draw_fiery_ember_core,
    "fortified_anchor": draw_fortified_anchor,
    "giant_slayer": draw_giant_slayer,
    "glass_cannon_eye": draw_glass_cannon_eye,
    "governance_relay": draw_governance_relay,
    "governor_amplifier": draw_governor_amplifier,
    "grudge_spine": draw_grudge_spine,
    "haste_actuator": draw_haste_actuator,
    "hunter_ear": draw_hunter_ear,
    "immune_memory_plate": draw_immune_memory_plate,
    "impact_overdrive_core": draw_impact_overdrive_core,
    "iron_resonance_coil": draw_iron_resonance_coil,
    "ironhide_plating": draw_ironhide_plating,
    "ironwire_frame": draw_ironwire_frame,
    "kinetic_loop_coupler": draw_kinetic_loop_coupler,
    "kinetic_momentum_matrix": draw_kinetic_momentum_matrix,
    "kinetic_overdrive": draw_kinetic_overdrive,
    "kinetic_resonator": draw_kinetic_resonator,
    "kinetic_riposte_coil": draw_kinetic_riposte_coil,
    "lodestone_navel": draw_lodestone_navel,
    "momentum_burn_gland": draw_momentum_burn_gland,
    "momentum_loop_lattice": draw_momentum_loop_lattice,
    "necrotic_feeder": draw_necrotic_feeder,
    "neural_interface": draw_neural_interface,
    "neural_signal_relay": draw_neural_signal_relay,
    "overlimit_echo": draw_overlimit_echo,
    "overcharge_accumulator": draw_overcharge_accumulator,
    "owl_eye": draw_owl_eye,
    "percent_reaper": draw_percent_reaper,
    "phantom_limb_loom": draw_phantom_limb_loom,
    "piercing_needle": draw_piercing_needle,
    "pneumatic_lung_sac": draw_pneumatic_lung_sac,
    "predator_marking": draw_predator_marking,
    "pressure_forge": draw_pressure_forge,
    "return_compass_heart": draw_return_compass_heart,
    "retribution_matrix": draw_retribution_matrix,
    "root_weave": draw_root_weave,
    "scarred_bone_graft": draw_scarred_bone_graft,
    "shatter_pulse": draw_shatter_pulse,
    "silent_veil": draw_silent_veil,
    "sniffer_turbinate": draw_sniffer_turbinate,
    "static_carapace": draw_static_carapace,
    "territory_pleura": draw_territory_pleura,
    "thunderstrike_heart": draw_thunderstrike_heart,
    "tidal_lung": draw_tidal_lung,
    "trial_adrenal": draw_trial_adrenal,
    "variable_neural_stack": draw_variable_neural_stack,
    "vengeful_suture": draw_vengeful_suture,
    "venom_drip_gland": draw_venom_drip_gland,
    "wing_membrane_scapula": draw_wing_membrane_scapula,
    "wound_opener": draw_wound_opener,
    "arcane_attack_bridge": draw_arcane_attack_bridge,
    "arcane_wings": draw_arcane_wings,
    "copper_whisker_array": draw_copper_whisker_array,
    "condensate_return": draw_condensate_return,
    "thermal_boiler_core": draw_thermal_boiler_core,
    "hydraulic_compressor": draw_hydraulic_compressor,
    "arc_capacitor_bank": draw_arc_capacitor_bank,
    "mountain_compress": draw_mountain_compress,
    "mountain_deploy": draw_mountain_deploy,
    "subdermal_pressure_membrane": draw_subdermal_pressure_membrane,
    "aether_phase_engine": draw_aether_phase_engine,
    "aether_phase_time_field": draw_aether_phase_time_field,
    "spell_feedback_loop": draw_spell_feedback_loop,
    "spell_thief": draw_spell_thief,
    "mana_overload": draw_mana_overload,
    "arcane_shield": draw_arcane_shield,
    "arcane_mantle": draw_arcane_mantle,
    "cataclysm_conduit": draw_cataclysm_conduit,
    "gravitic_lattice": draw_gravitic_lattice,
    "arcane_incarnation": draw_arcane_incarnation,
    "focused_beam_cannon": draw_focused_beam_cannon,
    "shoulder_missile_pod": draw_shoulder_missile_pod,
    "adaptive_epidermis": draw_adaptive_epidermis,
    "high_density_musculature": draw_high_density_musculature,
    "inertial_control": draw_inertial_control,
    "cellular_reconstruction": draw_cellular_reconstruction,
}


def template_ids():
    return {os.path.basename(p)[:-5] for p in glob.glob(os.path.join(TPL_DIR, "*.json"))}


def existing_icons():
    return {os.path.basename(p)[:-4] for p in glob.glob(os.path.join(OUT_DIR, "*.png"))}


def main():
    args = sys.argv[1:]
    force_all = "--all" in args
    ids = template_ids()
    if "--only" in args:
        wanted = args[args.index("--only") + 1].split(",")
        missing = [w for w in wanted if w]
    elif force_all:
        missing = sorted(ids.intersection(DRAWS))
    else:
        missing = sorted(ids - existing_icons())
    unregistered = [m for m in missing if m not in DRAWS]
    if unregistered:
        print(f"[modIcons] 缺少绘制函数: {unregistered}", file=sys.stderr)
        sys.exit(1)
    written = 0
    for name in missing:
        g = make_icon(DRAWS[name])
        out = save_png(os.path.join(OUT_DIR, f"{name}.png"), g)
        written += 1
        print(f"[modIcons] wrote {out}")
    print(f"[modIcons] done: {written} icons (templates={len(ids)}, "
          f"total icons={len(existing_icons())})")
    if "--preview" in args:
        idx = args.index("--preview")
        preview_path = args[idx + 1] if idx + 1 < len(args) else "modification-icons-preview.png"
        make_preview(preview_path, missing)


def make_preview(path, names):
    """生成 8x 放大预览图(每行 8 个),仅用于人工目检。"""
    cols, scale, pad = 8, 8, 2
    rows = (len(names) + cols - 1) // cols
    cell = (W + pad) * scale
    sheet = Image.new("RGB", (cols * cell - pad * scale, rows * cell - pad * scale), (30, 30, 34))
    for i, name in enumerate(names):
        try:
            tile = Image.open(os.path.join(OUT_DIR, f"{name}.png")).convert("RGBA")
        except FileNotFoundError:
            continue
        r, c = divmod(i, cols)
        sheet.paste(tile.resize((W * scale, H * scale), Image.NEAREST),
                    (c * cell, r * cell), tile.resize((W * scale, H * scale), Image.NEAREST))
    sheet.save(path)
    print(f"[modIcons] preview: {path}")


if __name__ == "__main__":
    main()
