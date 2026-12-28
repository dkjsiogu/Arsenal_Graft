#!/usr/bin/env python3
"""
生成 Arsenal Graft 像素风战斗、搬山、术式与光翼特效贴图集（硬边最近邻像素美术，大留白高对比零糊边）。
输出目录：src/main/resources/assets/arsenalgraft/textures/vfx/
"""
from __future__ import annotations

import math
import os
from PIL import Image

OUT_DIR = os.path.join(
    os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
    "src", "main", "resources", "assets", "arsenalgraft", "textures", "vfx"
)
os.makedirs(OUT_DIR, exist_ok=True)


def clamp(v: float, lo: float = 0.0, hi: float = 1.0) -> float:
    return lo if v < lo else (hi if v > hi else v)


def hash2(x: int, y: int, seed: int = 0) -> float:
    n = (x * 374761393 + y * 668265263 + seed * 1442695041) & 0xFFFFFFFF
    n = ((n ^ (n >> 13)) * 1274126177) & 0xFFFFFFFF
    return ((n ^ (n >> 16)) & 0xFFFF) / 65535.0


def save_pixel_art(name: str, grid_img: Image.Image, scale: int = 2) -> None:
    out = grid_img.resize((grid_img.width * scale, grid_img.height * scale), Image.Resampling.NEAREST)
    path = os.path.join(OUT_DIR, name)
    out.save(path)
    print(f"wrote {name} ({out.width}x{out.height})")


def make_mountain_impact_ring() -> Image.Image:
    """64x64 像素裂岩冲击环：中空大留白，外圈锐利锯齿岩裂 + 熔金/炽白高压前锋。"""
    s = 64
    img = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    px = img.load()
    c = (s - 1) / 2.0
    for y in range(s):
        for x in range(s):
            dx, dy = x - c, y - c
            r = math.hypot(dx, dy) / (s * 0.5)
            ang = math.atan2(dy, dx)
            # 16 条主岩裂脉冲锯齿 + 细微噪点
            jag = 0.055 * math.sin(ang * 16.0) + 0.032 * math.cos(ang * 9.0 + 0.7)
            rn = r + jag
            # 外锋急锐能量环
            if 0.80 <= rn <= 0.94:
                t = 1.0 - abs(rn - 0.87) / 0.07
                a = int(255 * clamp(t * 1.25))
                if t > 0.65:
                    px[x, y] = (255, 244, 210, a)
                elif t > 0.30:
                    px[x, y] = (245, 178, 86, a)
                else:
                    px[x, y] = (176, 98, 46, a)
            # 中段放射裂纹纹路（16道断续细裂纹，保持大量通透留白）
            elif 0.50 <= r <= 0.80:
                spoke = abs(math.sin(ang * 8.0 + 0.25 * math.sin(r * 14.0)))
                if spoke < 0.085 and hash2(x, y, 11) > 0.12:
                    t = (r - 0.50) / 0.30
                    a = int(215 * clamp(t * 1.1))
                    px[x, y] = (255, 212, 128, a) if t > 0.6 else (196, 126, 68, a)
                elif 0.63 <= rn <= 0.68 and hash2(x, y, 7) > 0.35:
                    px[x, y] = (210, 152, 84, 150)
    return img


def make_mountain_lock_sigil() -> Image.Image:
    """64x64 搬山空间锁相测绘阵：外沿精密刻度双环 + 四向内指锁标，内圈通透。"""
    s = 64
    img = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    px = img.load()
    c = (s - 1) / 2.0
    for y in range(s):
        for x in range(s):
            dx, dy = x - c, y - c
            r = math.hypot(dx, dy) / (s * 0.5)
            ang = math.atan2(dy, dx)
            # 外主细环
            if 0.88 <= r <= 0.94:
                tick = (int((ang + math.pi) / (math.pi / 12.0)) % 2) == 0
                px[x, y] = (160, 246, 255, 240) if tick else (82, 186, 214, 185)
            # 内刻度细环
            elif 0.72 <= r <= 0.76:
                if abs(math.sin(ang * 4.0)) > 0.18:
                    px[x, y] = (232, 192, 108, 210)
            # 4 向内指三角锁相标
            ax, ay = abs(dx), abs(dy)
            for flip in (False, True):
                u, v = (ay, ax) if flip else (ax, ay)
                if 16.0 <= u <= 25.0 and v <= (u - 15.0) * 0.45:
                    edge = abs(v - (u - 15.0) * 0.45) < 1.3 or u > 23.6
                    px[x, y] = (224, 252, 255, 245) if edge else (92, 212, 232, 140)
            # 中心极简测绘十字
            if (ax < 1.0 and 2.5 <= ay <= 6.5) or (ay < 1.0 and 2.5 <= ax <= 6.5):
                px[x, y] = (255, 232, 156, 215)
    return img


def make_blade_wave_arc() -> Image.Image:
    """64x32 弯月破空气刃：极锐炽白前锋 + 柔和拖尾衰减，纯单色白灰供顶点色灵活染青/紫/金。"""
    w, h = 64, 32
    img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    px = img.load()
    for y in range(h):
        for x in range(w):
            # u in [-1, 1] 沿弧长，v in [0, 1] 从后缘到前锋
            u = (x / (w - 1.0)) * 2.0 - 1.0
            v = y / (h - 1.0)
            # 前锋弯月曲线 & 后缘曲线（形成两端尖、中间厚实的月牙刃）
            front = 0.88 - 0.58 * (u * u)
            back = 0.28 + 0.02 * (u * u)
            if v <= front and v >= back:
                span = max(0.05, front - back)
                t = (v - back) / span  # 0=后缘, 1=最锐利前锋
                tip_fade = clamp(1.0 - (u * u) ** 2.2)
                # 后缘风痕锯齿
                streak = 0.72 + 0.28 * math.sin(u * 26.0 + t * 5.0)
                if t > 0.78:
                    # 炽白极锐刀锋核心
                    a = int(255 * clamp(tip_fade * 1.15))
                    px[x, y] = (255, 255, 255, a)
                elif t > 0.40:
                    # 刀身亮能层
                    a = int(225 * clamp((t - 0.15) * tip_fade * streak))
                    px[x, y] = (220, 236, 255, a)
                else:
                    # 尾流风痕（像素稀疏消散）
                    if hash2(x, y, 23) < t * 2.2:
                        a = int(165 * clamp(t * 2.1 * tip_fade))
                        px[x, y] = (176, 208, 240, a)
    return img


def make_hex_deflect_shield() -> Image.Image:
    """64x64 刚体偏转蜂窝能量盾：清晰六边形外框 + 通透蜂窝网格 + 弹反高光棱。"""
    s = 64
    img = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    px = img.load()
    c = (s - 1) / 2.0
    for y in range(s):
        for x in range(s):
            dx, dy = (x - c) / (s * 0.46), (y - c) / (s * 0.46)
            # 正六边形距离场
            ax, ay = abs(dx), abs(dy)
            hex_d = max(ax * 0.866025 + ay * 0.5, ay)
            if hex_d > 1.0:
                continue
            # 外棱高亮硬边
            if hex_d > 0.86:
                a = int(250 * clamp(1.0 - (hex_d - 0.93) / 0.08))
                px[x, y] = (232, 252, 255, a) if hex_d > 0.91 else (126, 224, 248, a)
                continue
            # 内部蜂窝六边形线格
            gx = (x - c) * 0.22
            gy = (y - c) * 0.22
            # 简化六边格边缘距离
            q = gx * 0.57735 - gy * 0.33333
            r = gy * 0.66667
            rq, rr = round(q), round(r)
            rs = round(-q - r)
            dq, dr, ds = abs(rq - q), abs(rr - r), abs(rs - (-q - r))
            if dq > dr and dq > ds:
                rq = -rr - rs
            elif dr > ds:
                rr = -rq - rs
            cx = (rq * 1.73205 + rr * 0.866025)
            cy = rr * 1.5
            ld = math.hypot(gx - cx, gy - cy)
            if ld > 0.68:
                a = int(175 * (0.45 + 0.55 * hex_d))
                px[x, y] = (146, 232, 252, a)
            elif hex_d < 0.28:
                # 弹反中心闪光十字
                if abs(dx) < 0.045 or abs(dy) < 0.045:
                    px[x, y] = (255, 255, 255, int(230 * (1.0 - hex_d / 0.28)))
                else:
                    px[x, y] = (96, 198, 228, 52)
            else:
                px[x, y] = (72, 168, 206, 36)
    return img


def make_guillotine_slash() -> Image.Image:
    """64x64 猩红断头台垂直/斜切斩锋：极锐黑红暗边 + 炽白血刃芯。"""
    s = 64
    img = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    px = img.load()
    for y in range(s):
        for x in range(s):
            u = (x / (s - 1.0)) * 2.0 - 1.0
            v = (y / (s - 1.0)) * 2.0 - 1.0
            # 主斜斩痕（从右上到左下，锐利纺锤形）
            along = (u + v) * 0.7071
            perp = abs(u - v) * 0.7071
            width = 0.24 * clamp(1.0 - (along * along) * 1.08)
            if width > 0.01 and perp < width:
                t = 1.0 - perp / width
                if t > 0.62:
                    px[x, y] = (255, 240, 236, 255)
                elif t > 0.28:
                    px[x, y] = (232, 42, 58, 240)
                else:
                    px[x, y] = (118, 12, 24, int(215 * (t / 0.28)))
            # 细微交叉次斩（形成干脆的十字处决感）
            perp2 = abs(u + v) * 0.7071
            along2 = (u - v) * 0.7071
            w2 = 0.09 * clamp(1.0 - (along2 * along2) * 1.45)
            if w2 > 0.01 and perp2 < w2:
                t2 = 1.0 - perp2 / w2
                cur = px[x, y]
                if cur[3] < 200:
                    px[x, y] = (255, 196, 196, 235) if t2 > 0.55 else (196, 28, 44, int(195 * t2 * 1.6))
    return img


def make_steam_shock_ring() -> Image.Image:
    """64x64 高压蒸汽薄壁激波环：通透清爽，绝不糊脸。"""
    s = 64
    img = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    px = img.load()
    c = (s - 1) / 2.0
    for y in range(s):
        for x in range(s):
            dx, dy = x - c, y - c
            r = math.hypot(dx, dy) / (s * 0.5)
            ang = math.atan2(dy, dx)
            wisp = 0.04 * math.sin(ang * 12.0) + 0.025 * math.cos(ang * 7.0)
            rn = r + wisp
            if 0.70 <= rn <= 0.94:
                t = 1.0 - abs(rn - 0.84) / 0.12
                grain = 0.75 + 0.25 * hash2(x, y, 31)
                a = int(225 * clamp(t * grain))
                if rn > 0.85:
                    px[x, y] = (255, 255, 255, a)
                else:
                    px[x, y] = (210, 232, 242, int(a * 0.85))
    return img


def make_arcane_cataclysm_sigil() -> Image.Image:
    """64x64 天坠星轨法阵：高对比像素金紫双环 + 八芒星刻度，中央大留白衬托天柱。"""
    s = 64
    img = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    px = img.load()
    c = (s - 1) / 2.0
    for y in range(s):
        for x in range(s):
            dx, dy = x - c, y - c
            r = math.hypot(dx, dy) / (s * 0.5)
            ang = math.atan2(dy, dx)
            # 外金细星环
            if 0.89 <= r <= 0.95:
                px[x, y] = (255, 224, 134, 245) if abs(math.sin(ang * 8.0)) > 0.14 else (255, 250, 225, 255)
            # 符文刻度带
            elif 0.76 <= r <= 0.85:
                seg = int((ang + math.pi) / (math.pi / 16.0))
                if seg % 2 == 0 and (int(r * 48) % 2 == 0):
                    px[x, y] = (176, 136, 255, 210)
            # 内紫青星环
            elif 0.68 <= r <= 0.73:
                px[x, y] = (158, 216, 255, 230)
            # 内接双正方形形成八芒星轨（中空留白）
            ax, ay = abs(dx) / (s * 0.5), abs(dy) / (s * 0.5)
            d1 = max(ax, ay)
            rx = abs(dx * 0.7071 - dy * 0.7071) / (s * 0.5)
            ry = abs(dx * 0.7071 + dy * 0.7071) / (s * 0.5)
            d2 = max(rx, ry)
            if (0.52 <= d1 <= 0.57) or (0.52 <= d2 <= 0.57):
                px[x, y] = (242, 206, 138, 195)
            # 中心聚能核光环
            if 0.18 <= r <= 0.24:
                px[x, y] = (232, 244, 255, 230)
    return img


def make_arcane_gravity_vortex() -> Image.Image:
    """64x64 引力黑洞吸积盘：3 臂螺旋紫金流带，旋转时强烈展现向心吸力。"""
    s = 64
    img = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    px = img.load()
    c = (s - 1) / 2.0
    for y in range(s):
        for x in range(s):
            dx, dy = x - c, y - c
            r = math.hypot(dx, dy) / (s * 0.5)
            if r > 0.96:
                continue
            ang = math.atan2(dy, dx)
            # 中心事件视界深暗核 + 亮白金光子环
            if r < 0.18:
                px[x, y] = (14, 8, 28, 235)
                continue
            if 0.18 <= r <= 0.25:
                px[x, y] = (255, 232, 168, 250)
                continue
            # 3 臂对数螺旋吸积臂
            spiral = math.sin(3.0 * ang + r * 11.5)
            edge_fade = clamp(1.0 - (r - 0.72) / 0.24)
            if spiral > 0.32:
                t = (spiral - 0.32) / 0.68
                a = int(235 * clamp(t * edge_fade * 1.2))
                if t > 0.70:
                    px[x, y] = (224, 196, 255, a)
                elif t > 0.35:
                    px[x, y] = (148, 98, 245, a)
                else:
                    px[x, y] = (86, 54, 178, int(a * 0.85))
            # 外圈稀疏引力波细环
            if 0.86 <= r <= 0.90 and abs(math.sin(ang * 6.0)) > 0.25:
                px[x, y] = (238, 198, 118, 175)
    return img


def make_wing_feather_vane() -> Image.Image:
    """64x32 阶梯分叉几何光翼羽簇：主翼骨 + 4 根斜掠锐利能量飞羽，通透锐利绝不死板。"""
    w, h = 64, 32
    img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    px = img.load()
    # 4 根沿翼展递减后掠的能量飞羽，每根由骨架线与半透明锐利羽锋组成
    feathers = [
        (0.02, 0.14, 0.96, 0.18, 0.16),  # 主长翼刃
        (0.10, 0.28, 0.84, 0.44, 0.15),  # 二级主羽
        (0.14, 0.46, 0.68, 0.68, 0.14),  # 三级中羽
        (0.12, 0.64, 0.50, 0.88, 0.13),  # 内侧次羽
    ]
    for y in range(h):
        for x in range(w):
            u = x / (w - 1.0)
            v = y / (h - 1.0)
            best_a = 0
            best_col = (0, 0, 0, 0)
            # 顶部纤细翼脊主骨（前缘高光）
            spine_y = 0.12 + 0.08 * (u ** 1.2)
            if u <= 0.96 and abs(v - spine_y) < 0.055 * (1.0 - 0.45 * u):
                best_col = (255, 255, 255, 252)
                best_a = 252
            for x0, y0, x1, y1, half_w in feathers:
                dx, dy = x1 - x0, y1 - y0
                L2 = dx * dx + dy * dy
                t = ((u - x0) * dx + (v - y0) * dy) / L2
                if t < 0.0 or t > 1.0:
                    continue
                proj_x = x0 + t * dx
                proj_y = y0 + t * dy
                # 垂直距离（不对称：前缘硬直，后缘流畅收尖）
                perp = math.hypot(u - proj_x, v - proj_y)
                width = half_w * math.sin(min(1.0, t ** 0.72) * math.pi) * (1.0 - 0.18 * t)
                if width > 0.01 and perp < width:
                    edge = 1.0 - perp / width
                    if edge > 0.72:
                        col = (255, 255, 255, 248)
                    elif edge > 0.32:
                        col = (218, 240, 255, int(205 * (0.45 + 0.55 * edge)))
                    else:
                        col = (160, 206, 244, int(145 * (edge / 0.32)))
                    if col[3] > best_a:
                        best_a = col[3]
                        best_col = col
            if best_a > 0:
                px[x, y] = best_col
    return img


def make_mountain_rock_facade() -> Image.Image:
    """32x32 搬山巨峰自然深板岩与地层肌理：贴合 Minecraft 原生粗粝深岩审美，厚重有层次。"""
    s = 32
    img = Image.new("RGBA", (s, s), (0, 0, 0, 255))
    px = img.load()
    for y in range(s):
        for x in range(s):
            # 不规则水平地层（模仿 Minecraft 深板岩/圆石粗糙块面）
            strata = int(3.0 * math.sin(x * 0.28 + (y // 6) * 1.4))
            ly = (y + strata) % 32
            band = ly // 8
            n1 = hash2(x, y, 77)
            n2 = hash2(x // 2, y // 2, 131)
            base = 62 + int(n1 * 22 + n2 * 18) + (band % 2) * 8 - (10 if band == 3 else 0)
            # 水平地层深缝
            if ly % 8 == 0 and hash2(x, band, 19) > 0.22:
                px[x, y] = (base - 26, base - 24, base - 20, 255)
            # 垂直岩石节理暗纹
            elif (x + band * 5) % 11 == 0 and hash2(x, y // 2, 41) > 0.38:
                px[x, y] = (base - 22, base - 20, base - 16, 255)
            # 岩石受光棱面高光
            elif ly % 8 == 1 and hash2(x, band, 53) > 0.30:
                px[x, y] = (min(255, base + 20), min(255, base + 22), min(255, base + 26), 255)
            else:
                px[x, y] = (base, base + 2, base + 7, 255)
    return img


def main() -> None:
    save_pixel_art("mountain_impact_ring.png", make_mountain_impact_ring(), scale=2)
    save_pixel_art("mountain_lock_sigil.png", make_mountain_lock_sigil(), scale=2)
    save_pixel_art("blade_wave_arc.png", make_blade_wave_arc(), scale=2)
    save_pixel_art("hex_deflect_shield.png", make_hex_deflect_shield(), scale=2)
    save_pixel_art("guillotine_slash.png", make_guillotine_slash(), scale=2)
    save_pixel_art("steam_shock_ring.png", make_steam_shock_ring(), scale=2)
    save_pixel_art("arcane_cataclysm_sigil.png", make_arcane_cataclysm_sigil(), scale=2)
    save_pixel_art("arcane_gravity_vortex.png", make_arcane_gravity_vortex(), scale=2)
    save_pixel_art("wing_feather_vane.png", make_wing_feather_vane(), scale=2)
    save_pixel_art("mountain_rock_facade.png", make_mountain_rock_facade(), scale=2)


if __name__ == "__main__":
    main()
