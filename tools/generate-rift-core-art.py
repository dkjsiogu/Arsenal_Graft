#!/usr/bin/env python3
"""Minecraft-native crisp pixel-art texture generator for Arsenal Graft's 3 Stronghold Cores.

Design doctrine ("融入我的世界"):
- Exact Minecraft pixel-art language: 32x32 tileable blocks (rendered at 0.50x = 16 crisp pixels/block,
  identical texel density to vanilla Minecraft deepslate/iron/crimson_stem/bone_block/obsidian!).
- Discrete quantized color palettes (5-7 hand-curated color steps per material, crisp 1px dark seams
  and 1px edge highlights, subtle pixel dithering, ZERO blurry Gaussian gradients or photoreal CGI noise).
- Warm Minecraft-harmonized palettes:
  * Mechanical: Deepslate-iron, forge anvil charcoal, Create-style burnished brass & oxidized copper,
    vanilla-harmonized stepped molten magma.
  * Flesh: Deep Nether-wart oxblood, dried blood-crimson muscle fibers, black-umber sinew, weathered
    vanilla-bone ivory, dark clotted arterial amber-blood ichor (zero neon, zero candy pink).
  * Magic: Crying-obsidian & deep carved basalt masonry, cobalt-violet filigree, blazing golden-amber
    obelisk runes, crisp pixel-edged antique parchment grimoire pages, sharp astrolabe VFX.
"""
from __future__ import annotations

import math
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent
TEX_ROOT = ROOT / "src/main/resources/assets/arsenalgraft/textures/rift_core"
CONQUEST_DIR = TEX_ROOT / "conquest"
VFX_DIR = TEX_ROOT / "vfx"


def ensure_dirs() -> None:
    TEX_ROOT.mkdir(parents=True, exist_ok=True)
    CONQUEST_DIR.mkdir(parents=True, exist_ok=True)
    VFX_DIR.mkdir(parents=True, exist_ok=True)


def save_pixel_rgba(path: Path, arr: np.ndarray) -> None:
    """Save crisp RGBA pixel art with zero smoothing."""
    u8 = np.clip(np.round(arr), 0, 255).astype(np.uint8)
    Image.fromarray(u8, mode="RGBA").save(path)


def palette_map(field: np.ndarray, palette: list[tuple[int, int, int]],
                alpha: np.ndarray | int = 255, dither: bool = True) -> np.ndarray:
    """Quantize a continuous [0..1] field into a crisp Minecraft pixel-art palette with optional Bayer 2x2 dither."""
    h, w = field.shape
    n = len(palette)
    f = np.clip(field, 0.0, 0.9999) * (n - 1)
    if dither:
        bayer = np.array([[0.0, 0.5], [0.75, 0.25]], dtype=np.float32) - 0.375
        yy, xx = np.mgrid[0:h, 0:w]
        f = np.clip(f + bayer[yy % 2, xx % 2] * 0.42, 0.0, n - 1.0001)
    idx = np.clip(np.round(f).astype(np.int32), 0, n - 1)
    pal = np.array(palette, dtype=np.float32)
    rgb = pal[idx]
    if np.isscalar(alpha):
        a = np.full((h, w, 1), float(alpha), dtype=np.float32)
    else:
        a = np.asarray(alpha, dtype=np.float32)[..., None]
    return np.concatenate([rgb, a], axis=-1)


def tileable_noise(h: int, w: int, gy: int, gx: int, seed: int) -> np.ndarray:
    rng = np.random.default_rng(seed)
    grid = rng.random((gy, gx), dtype=np.float32)
    y = np.linspace(0, gy, h, endpoint=False, dtype=np.float32)
    x = np.linspace(0, gx, w, endpoint=False, dtype=np.float32)
    yi, xi = np.floor(y).astype(np.int32), np.floor(x).astype(np.int32)
    yf, xf = y - yi, x - xi
    ys = yf * yf * (3 - 2 * yf)
    xs = xf * xf * (3 - 2 * xf)
    y0, y1 = yi % gy, (yi + 1) % gy
    x0, x1 = xi % gx, (xi + 1) % gx
    top = grid[np.ix_(y0, x0)] * (1 - xs[None, :]) + grid[np.ix_(y0, x1)] * xs[None, :]
    bot = grid[np.ix_(y1, x0)] * (1 - xs[None, :]) + grid[np.ix_(y1, x1)] * xs[None, :]
    return top * (1 - ys[:, None]) + bot * ys[:, None]


def tileable_fbm(h: int, w: int, by: int, bx: int, octaves: int, seed: int) -> np.ndarray:
    out = np.zeros((h, w), dtype=np.float32)
    amp, tot = 1.0, 0.0
    for i in range(octaves):
        out += amp * tileable_noise(h, w, min(h, by * (1 << i)), min(w, bx * (1 << i)), seed + i * 71)
        tot += amp
        amp *= 0.5
    return out / tot


def set_px(img: np.ndarray, y: int, x: int, col: tuple[int, int, int] | tuple[int, int, int, int]) -> None:
    h, w, _ = img.shape
    y %= h
    x %= w
    if len(col) == 3:
        img[y, x, :3] = col
        img[y, x, 3] = 255
    else:
        img[y, x] = col


def draw_pixel_rivet(img: np.ndarray, cy: int, cx: int, dark: tuple[int, int, int],
                     mid: tuple[int, int, int], hi: tuple[int, int, int]) -> None:
    """Crisp 2x2 Minecraft pixel rivet with 1px top-left catchlight and bottom-right shadow."""
    set_px(img, cy, cx, hi)
    set_px(img, cy, cx + 1, mid)
    set_px(img, cy + 1, cx, mid)
    set_px(img, cy + 1, cx + 1, dark)


# ---------------------------------------------------------------------------
# 1. MECHANICAL PIXEL-ART BLOCKS (32x32 crisp -> 16 px/block at 0.50 tileScale)
#    Warm forged deepslate-iron, Create-style burnished brass & oxidized copper
# ---------------------------------------------------------------------------
def gen_mechanical_plates() -> None:
    s = 32
    yy, xx = np.mgrid[0:s, 0:s]

    # --- dark_alloy.png: Forged blackened anvil-iron armor plate with crisp beveled border & rivets ---
    pal_dark = [
        (24, 24, 28),
        (34, 35, 40),
        (46, 48, 53),
        (60, 62, 68),
        (76, 78, 84),
        (94, 96, 102),
    ]
    n = tileable_fbm(s, s, 4, 4, 3, 101) * 0.55 + tileable_noise(s, s, 16, 4, 102) * 0.25 + 0.12
    img = palette_map(n * 0.72, pal_dark)
    # Crisp 1px Minecraft beveled armor panel border + horizontal heavy weld seam at y=20
    for i in range(s):
        set_px(img, 0, i, pal_dark[0])
        set_px(img, s - 1, i, pal_dark[0])
        set_px(img, i, 0, pal_dark[0])
        set_px(img, i, s - 1, pal_dark[0])
        set_px(img, 20, i, pal_dark[0])
        set_px(img, 1, i, pal_dark[4] if i % 3 != 0 else pal_dark[3])
        set_px(img, 21, i, pal_dark[4] if i % 4 != 0 else pal_dark[3])
        if 1 <= i <= s - 2:
            set_px(img, i, 1, pal_dark[3])
            set_px(img, i, s - 2, pal_dark[1])
    # Recessed forged inner panel (x=5..26, y=5..16)
    for y in range(5, 17):
        for x in range(5, 27):
            if y == 5 or x == 5:
                set_px(img, y, x, pal_dark[0])
            elif y == 16 or x == 26:
                set_px(img, y, x, pal_dark[4])
            else:
                img[y, x, :3] = np.clip(img[y, x, :3] * 0.84, 18, 255)
    for ry, rx in [(2, 2), (2, 15), (2, 28), (17, 2), (17, 28), (23, 2), (23, 15), (23, 28), (28, 2), (28, 28)]:
        draw_pixel_rivet(img, ry, rx, pal_dark[0], pal_dark[3], pal_dark[5])
    save_pixel_rgba(CONQUEST_DIR / "dark_alloy.png", img)

    # --- cast_alloy.png: Heavy cast iron / weathered gunmetal hull plates (warm deepslate-iron harmony) ---
    pal_cast = [
        (42, 42, 46),
        (56, 57, 62),
        (72, 74, 79),
        (90, 92, 98),
        (110, 112, 118),
        (132, 134, 140),
    ]
    n = tileable_fbm(s, s, 4, 4, 3, 111) * 0.65 + tileable_noise(s, s, 8, 8, 112) * 0.35
    img = palette_map(n * 0.82, pal_cast)
    # 2 interlocking cast iron hull slabs with a central bolted iron flange strip (x=15..16)
    for i in range(s):
        set_px(img, 0, i, pal_cast[0])
        set_px(img, i, 0, pal_cast[0])
        set_px(img, i, 14, pal_cast[0])
        set_px(img, i, 17, pal_cast[0])
        set_px(img, i, 15, pal_cast[3])
        set_px(img, i, 16, pal_cast[2])
        set_px(img, 1, i, pal_cast[4])
        set_px(img, s - 1, i, pal_cast[1])
    # Subtle warm rust-oil flecks along seams (authentic weathered Minecraft forge!)
    rng = np.random.default_rng(113)
    for _ in range(18):
        ry = int(rng.integers(1, s - 1))
        rx = int(rng.choice([1, 2, 13, 18, 30]))
        set_px(img, ry, rx, (84, 58, 42))
    for ry in (3, 11, 19, 27):
        draw_pixel_rivet(img, ry, 15, pal_cast[0], pal_cast[3], pal_cast[5])
    for ry, rx in [(3, 3), (3, 27), (27, 3), (27, 27)]:
        draw_pixel_rivet(img, ry, rx, pal_cast[0], pal_cast[3], pal_cast[5])
    save_pixel_rgba(CONQUEST_DIR / "cast_alloy.png", img)

    # --- machined_steel.png: Brushed forged steel with riveted border & crisp louvered vent ---
    pal_steel = [
        (56, 58, 63),
        (74, 77, 83),
        (94, 98, 105),
        (118, 122, 130),
        (144, 148, 156),
        (170, 174, 182),
    ]
    n = tileable_fbm(s, s, 4, 12, 3, 121) * 0.55 + tileable_noise(s, s, 16, 4, 122) * 0.45
    img = palette_map(n * 0.85, pal_steel)
    for i in range(s):
        set_px(img, 0, i, pal_steel[0])
        set_px(img, 16, i, pal_steel[0])
        set_px(img, i, 0, pal_steel[0])
        set_px(img, 1, i, pal_steel[5])
        set_px(img, 17, i, pal_steel[5])
        set_px(img, 15, i, pal_steel[1])
        set_px(img, s - 1, i, pal_steel[1])
    # Crisp industrial pixel louver bay on lower half (x=6..25, y=20..28)
    for y in range(20, 29):
        for x in range(6, 26):
            if y % 2 == 0:
                set_px(img, y, x, pal_steel[0])
            else:
                set_px(img, y, x, pal_steel[4] if (x + y) % 5 != 0 else pal_steel[3])
    for ry, rx in [(3, 3), (3, 27), (12, 3), (12, 27), (19, 2), (19, 28), (28, 2), (28, 28)]:
        draw_pixel_rivet(img, ry, rx, pal_steel[0], pal_steel[3], pal_steel[5])
    save_pixel_rgba(CONQUEST_DIR / "machined_steel.png", img)

    # --- aged_brass.png: Create-Mod-inspired warm burnished industrial brass with dark trim & rivets ---
    pal_brass = [
        (64, 46, 22),
        (96, 70, 32),
        (134, 100, 44),
        (172, 134, 58),
        (206, 168, 82),
        (234, 204, 120),
    ]
    n = tileable_fbm(s, s, 4, 8, 3, 131) * 0.6 + (0.5 + 0.5 * np.sin((xx + yy) * math.pi / 16)) * 0.4
    img = palette_map(n * 0.85, pal_brass)
    for i in range(s):
        set_px(img, 0, i, pal_brass[0])
        set_px(img, s - 1, i, pal_brass[0])
        set_px(img, i, 0, pal_brass[0])
        set_px(img, i, s - 1, pal_brass[0])
        set_px(img, 1, i, pal_brass[5])
        set_px(img, i, 1, pal_brass[4])
        set_px(img, s - 2, i, pal_brass[1])
        set_px(img, i, s - 2, pal_brass[1])
    # Raised central industrial bronze banding
    for x in range(4, 28):
        set_px(img, 4, x, pal_brass[1])
        set_px(img, 27, x, pal_brass[1])
        set_px(img, 5, x, pal_brass[5])
    for ry, rx in [(2, 2), (2, 15), (2, 28), (15, 2), (15, 28), (28, 2), (28, 15), (28, 28)]:
        draw_pixel_rivet(img, ry, rx, pal_brass[0], pal_brass[3], pal_brass[5])
    save_pixel_rgba(CONQUEST_DIR / "aged_brass.png", img)

    # --- pressure_copper.png: Vanilla-harmonized corrugated industrial copper with verdigris flecks ---
    pal_copper = [
        (74, 38, 26),
        (112, 56, 36),
        (154, 78, 48),
        (192, 106, 66),
        (220, 138, 92),
    ]
    rib = 0.5 + 0.5 * np.sin(yy * math.pi / 2.0)
    n = rib * 0.55 + tileable_fbm(s, s, 4, 4, 2, 141) * 0.45
    img = palette_map(n, pal_copper)
    for y in (0, 15, 16, 31):
        for x in range(s):
            set_px(img, y, x, pal_copper[0] if y in (0, 16) else pal_copper[4])
    # Subtle Minecraft oxidized copper verdigris accent pixels in crevices
    rng = np.random.default_rng(142)
    for _ in range(14):
        set_px(img, int(rng.choice([1, 5, 9, 13, 17, 21, 25, 29])), int(rng.integers(0, s)), (76, 136, 114))
    save_pixel_rgba(CONQUEST_DIR / "pressure_copper.png", img)

    # --- thermal_emitter.png: Dark iron radiator bars over glowing Minecraft-magma furnace slits ---
    pal_lava = [(118, 24, 8), (186, 56, 12), (236, 118, 22), (255, 186, 54), (255, 238, 156)]
    n = tileable_fbm(s, s, 4, 4, 3, 151)
    img = palette_map(n, pal_lava)
    for y in range(s):
        is_bar = (y % 6) < 4
        for x in range(s):
            if is_bar or x < 3 or x >= s - 3:
                if (y % 6) == 3 and 3 <= x < s - 3:
                    set_px(img, y, x, (68, 34, 22))
                else:
                    set_px(img, y, x, (32, 33, 38) if (x + y) % 4 != 0 else (44, 46, 52))
    save_pixel_rgba(CONQUEST_DIR / "thermal_emitter.png", img)

    # --- pressure_light.png: Heavy iron-caged molten forge cell ---
    dist = np.maximum(np.abs(xx - 15.5), np.abs(yy - 15.5)) / 15.5
    heat = np.clip(1.08 - dist * 0.92 + (tileable_fbm(s, s, 4, 4, 2, 161) - 0.5) * 0.25, 0.0, 1.0)
    img = palette_map(heat, pal_lava)
    for i in range(s):
        for b in (0, 1, s - 2, s - 1):
            set_px(img, b, i, (32, 32, 38))
            set_px(img, i, b, (32, 32, 38))
    save_pixel_rgba(CONQUEST_DIR / "pressure_light.png", img)


# ---------------------------------------------------------------------------
# 2. MAGIC PIXEL-ART OBSIDIAN TEMPLE MASONRY (32x32 crisp)
# ---------------------------------------------------------------------------
def gen_magic_stones() -> None:
    s = 32
    yy, xx = np.mgrid[0:s, 0:s]

    # --- ritual_stone.png: Carved Minecraft crying-obsidian / dark basalt ashlar ---
    pal_obs = [
        (18, 14, 30),
        (28, 22, 46),
        (42, 33, 68),
        (58, 46, 92),
        (78, 64, 120),
    ]
    n = tileable_fbm(s, s, 4, 4, 3, 201)
    img = palette_map(n * 0.85, pal_obs)
    # Crisp 2-course Minecraft stone-brick mortar joints
    for x in range(s):
        set_px(img, 0, x, pal_obs[0])
        set_px(img, 16, x, pal_obs[0])
        set_px(img, 1, x, pal_obs[3])
        set_px(img, 17, x, pal_obs[3])
    for y in range(1, 16):
        set_px(img, y, 0, pal_obs[0])
        set_px(img, y, 16, pal_obs[0])
    for y in range(17, 32):
        set_px(img, y, 8, pal_obs[0])
        set_px(img, y, 24, pal_obs[0])
    # Subtle crying-obsidian violet mineral flecks
    for cy, cx in [(6, 5), (11, 22), (22, 14), (27, 28)]:
        set_px(img, cy, cx, (116, 86, 198))
    save_pixel_rgba(CONQUEST_DIR / "ritual_stone.png", img)

    # --- ritual_inlay.png: Chiseled obsidian rune-inlay stone ---
    img2 = img.copy()
    for i in range(3, s - 3):
        set_px(img2, 3, i, (96, 118, 224))
        set_px(img2, s - 4, i, (96, 118, 224))
        set_px(img2, i, 3, (96, 118, 224))
        set_px(img2, i, s - 4, (96, 118, 224))
    # Center chiseled arcane diamond
    for k in range(-6, 7):
        d = 6 - abs(k)
        set_px(img2, 16 + k, 16 + d, (148, 132, 244))
        set_px(img2, 16 + k, 16 - d, (148, 132, 244))
    set_px(img2, 16, 16, (198, 226, 255))
    save_pixel_rgba(CONQUEST_DIR / "ritual_inlay.png", img2)


# ---------------------------------------------------------------------------
# 3. FLESH MINECRAFT-NATIVE NETHER-BLOOD & FOSSIL BONE PIXEL ART (32x32 crisp!)
#    Harmonized with Nether Wart Block, Crimson Stem, Soul Soil & Bone Block
# ---------------------------------------------------------------------------
def gen_flesh_surfaces() -> None:
    s = 32
    yy, xx = np.mgrid[0:s, 0:s]

    # --- living_membrane.png: Deep Nether-wart oxblood striated flesh (crisp pixel strands, zero candy gloss!) ---
    pal_flesh = [
        (46, 14, 18),
        (68, 20, 24),
        (94, 28, 32),
        (118, 38, 40),
        (142, 52, 50),
        (164, 72, 66),
    ]
    warp = tileable_fbm(s, s, 4, 4, 3, 301)
    strand = 0.5 + 0.5 * np.sin((xx / s) * 6.0 * math.pi + warp * 4.5)
    f = strand * 0.62 + warp * 0.38
    img = palette_map(f * 0.86, pal_flesh)
    # Dark pixel muscle furrows + subtle sinew highlights
    furrow = strand < 0.16
    img[furrow, :3] = pal_flesh[0]
    save_pixel_rgba(CONQUEST_DIR / "living_membrane.png", img)

    # --- arterial_wall.png: Mottled dark crimson dermis with crisp dark clotted pixel veins ---
    pal_art = [
        (36, 10, 15),
        (58, 16, 22),
        (84, 24, 30),
        (108, 34, 38),
        (132, 46, 48),
    ]
    n = tileable_fbm(s, s, 4, 4, 3, 311)
    img = palette_map(n * 0.88, pal_art)
    # Hand-drawn crisp branching dark clotted veins (tileable)
    vein_n = np.abs(tileable_fbm(s, s, 4, 4, 3, 312) - 0.5)
    vein = vein_n < 0.045
    vein_hi = (vein_n >= 0.045) & (vein_n < 0.072)
    img[vein, :3] = (24, 6, 12)
    img[vein_hi, :3] = (128, 44, 48)
    save_pixel_rgba(CONQUEST_DIR / "arterial_wall.png", img)

    # --- dark_tendon.png: Black-umber / scorched crimson braided sinew cords ---
    pal_tendon = [
        (22, 10, 14),
        (36, 14, 20),
        (52, 20, 26),
        (70, 28, 34),
        (88, 38, 42),
    ]
    w = tileable_fbm(s, s, 4, 4, 2, 321)
    cord = np.maximum(
        0.5 + 0.5 * np.sin((xx + yy) * math.pi / 4.0 + w * 3.0),
        0.5 + 0.5 * np.sin((xx - yy) * math.pi / 4.0 - w * 2.5) * 0.8,
    )
    img = palette_map(cord * 0.85, pal_tendon)
    save_pixel_rgba(CONQUEST_DIR / "dark_tendon.png", img)

    # --- aged_bone.png: Vanilla Bone-Block harmonized weathered fossil bone with pixel cracks & dried blood ---
    pal_bone = [
        (114, 98, 76),
        (146, 130, 104),
        (178, 164, 134),
        (206, 194, 164),
        (226, 218, 192),
    ]
    n = tileable_fbm(s, s, 4, 8, 3, 331)
    ridge = 0.5 + 0.5 * np.sin(xx * math.pi / 4.0 + n * 1.8)
    img = palette_map(ridge * 0.45 + n * 0.55, pal_bone)
    # Crisp pixel bone cracks & dried blood staining near joints
    crack = np.abs(tileable_fbm(s, s, 4, 4, 2, 333) - 0.5) < 0.028
    img[crack, :3] = (74, 52, 42)
    for y in range(s):
        if y < 3 or y > s - 4:
            for x in range(s):
                if (x + y * 3) % 3 != 0:
                    img[y, x, :3] = (92, 48, 38)
    save_pixel_rgba(CONQUEST_DIR / "aged_bone.png", img)

    # --- ichor.png: Deep blood-amber organic organ sac with dark clotted pixel veins (ZERO neon!) ---
    pal_ichor = [
        (54, 12, 12),
        (106, 26, 14),
        (164, 54, 18),
        (212, 98, 28),
        (242, 158, 62),
        (255, 210, 118),
    ]
    n = tileable_fbm(s, s, 4, 4, 3, 341)
    img = palette_map(n, pal_ichor)
    vein = np.abs(tileable_fbm(s, s, 4, 4, 3, 342) - 0.5) < 0.055
    img[vein, :3] = (32, 8, 12)
    save_pixel_rgba(CONQUEST_DIR / "ichor.png", img)


# ---------------------------------------------------------------------------
# 4. MAGIC CORE 9 AUTHORED OVERLAY TEXTURES (crisp pixel-art runes & vellum!)
# ---------------------------------------------------------------------------
def draw_arcane_glyph(draw: ImageDraw.ImageDraw, cx: float, cy: float, r: float,
                      color: tuple[int, int, int, int], width: int, variant: int) -> None:
    v = variant % 8
    pts = [
        (cx, cy - r), (cx + r * 0.65, cy - r * 0.35), (cx + r * 0.65, cy + r * 0.35),
        (cx, cy + r), (cx - r * 0.65, cy + r * 0.35), (cx - r * 0.65, cy - r * 0.35),
    ]
    draw.line([(cx, cy - r), (cx, cy + r)], fill=color, width=width)
    if v == 0:
        draw.polygon([pts[0], pts[1], pts[3], pts[5]], outline=color, width=width)
        draw.line([(cx - r * 0.75, cy), (cx + r * 0.75, cy)], fill=color, width=width)
    elif v == 1:
        draw.line([pts[5], pts[0], pts[1], pts[4], pts[3], pts[2]], fill=color, width=width)
    elif v == 2:
        draw.polygon([pts[0], pts[2], pts[4]], outline=color, width=width)
        draw.line([(cx - r * 0.6, cy - r * 0.5), (cx + r * 0.6, cy - r * 0.5)], fill=color, width=width)
    elif v == 3:
        draw.line([pts[5], pts[1], pts[4], pts[2]], fill=color, width=width)
        draw.ellipse([cx - r * 0.32, cy - r * 0.32, cx + r * 0.32, cy + r * 0.32], outline=color, width=width)
    elif v == 4:
        draw.line([pts[0], pts[2], pts[3], pts[5], pts[0]], fill=color, width=width)
        draw.line([pts[1], pts[4]], fill=color, width=width)
    elif v == 5:
        draw.arc([cx - r * 0.65, cy - r * 0.75, cx + r * 0.65, cy + r * 0.75], 210, 330, fill=color, width=width)
        draw.arc([cx - r * 0.65, cy - r * 0.75, cx + r * 0.65, cy + r * 0.75], 30, 150, fill=color, width=width)
        draw.line([(cx - r * 0.6, cy), (cx + r * 0.6, cy)], fill=color, width=width)
    elif v == 6:
        draw.line([pts[5], (cx, cy), pts[1]], fill=color, width=width)
        draw.line([pts[4], (cx, cy), pts[2]], fill=color, width=width)
        draw.line([(cx - r * 0.55, cy - r * 0.78), (cx + r * 0.55, cy - r * 0.78)], fill=color, width=width)
    else:
        draw.polygon([pts[0], pts[1], pts[2], pts[3], pts[4], pts[5]], outline=color, width=width)
        draw.line([(cx, cy - r * 0.55), (cx + r * 0.45, cy), (cx, cy + r * 0.55), (cx - r * 0.45, cy), (cx, cy - r * 0.55)],
                  fill=color, width=width)


def pixelize_image(img: Image.Image, target_w: int, target_h: int) -> Image.Image:
    """Downsample to crisp pixel-art grid with quantized alpha so Magic runes read as authentic Minecraft art."""
    small = img.resize((target_w, target_h), Image.Resampling.BILINEAR)
    arr = np.asarray(small, dtype=np.float32)
    # Crisp 2-tier alpha cleanup while preserving translucent parchment/circles
    arr[..., 3] = np.where(arr[..., 3] < 24, 0, arr[..., 3])
    return Image.fromarray(np.clip(np.round(arr), 0, 255).astype(np.uint8), "RGBA")


def gen_magic_overlays() -> None:
    # Crisp 32x96 pixel-art pillar rune slot & glowing cutout rune
    w, h = 128, 384
    pal_obs = [(18, 14, 30), (28, 22, 46), (42, 33, 68), (58, 46, 92)]
    bg = palette_map(tileable_fbm(96, 32, 8, 4, 3, 401), pal_obs)
    base = Image.fromarray(np.round(bg).astype(np.uint8), "RGBA").resize((w, h), Image.Resampling.NEAREST)
    bd = ImageDraw.Draw(base)
    bd.rectangle([28, 8, w - 29, h - 9], fill=(14, 10, 24, 255), outline=(92, 118, 224, 255), width=4)
    bd.line([(36, 16), (36, h - 16)], fill=(255, 174, 58, 255), width=4)
    bd.line([(w - 36, 16), (w - 36, h - 16)], fill=(255, 174, 58, 255), width=4)
    for i in range(7):
        cy = 34 + i * 52
        t = i / 6.0
        c_outer = (255, 142, 28, 255) if 0.14 <= t <= 0.84 else (142, 120, 255, 255)
        c_core = (255, 246, 188, 255) if 0.14 <= t <= 0.84 else (228, 244, 255, 255)
        draw_arcane_glyph(bd, w / 2, cy, 22, c_outer, 8, i)
        draw_arcane_glyph(bd, w / 2, cy, 22, c_core, 4, i)
    pixelize_image(base, 32, 96).save(TEX_ROOT / "pylon_rune_slot.png")

    cut = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    cd = ImageDraw.Draw(cut)
    for i in range(7):
        cy = 34 + i * 52
        t = i / 6.0
        c_outer = (255, 152, 34, 255) if 0.14 <= t <= 0.84 else (138, 206, 255, 255)
        c_core = (255, 248, 206, 255) if 0.14 <= t <= 0.84 else (242, 248, 255, 255)
        draw_arcane_glyph(cd, w / 2, cy, 23, c_outer, 10, i + 2)
        draw_arcane_glyph(cd, w / 2, cy, 23, c_core, 4, i + 2)
    arr = np.asarray(cut.resize((32, 96), Image.Resampling.NEAREST), dtype=np.float32)
    arr[..., 3] = np.where(arr[..., 3] > 80, 255, 0)
    save_pixel_rgba(TEX_ROOT / "pylon_glowing_rune.png", arr)

    # pylon_shoulder_surface.png (64x32 crisp pixel art)
    bg = palette_map(tileable_fbm(32, 64, 4, 8, 3, 411), pal_obs)
    base = Image.fromarray(np.round(bg).astype(np.uint8), "RGBA")
    bd = ImageDraw.Draw(base)
    bd.rectangle([1, 1, 62, 30], outline=(68, 56, 112, 255), width=1)
    bd.line([(4, 16), (59, 16)], fill=(124, 174, 255, 255), width=2)
    for x in range(8, 64, 12):
        bd.polygon([(x, 10), (x + 4, 16), (x, 22), (x - 4, 16)], outline=(188, 138, 255, 255), width=1)
    base.save(TEX_ROOT / "pylon_shoulder_surface.png")

    # ring_segment_runes.png (96x32 crisp pixel art)
    w, h = 384, 128
    bg = palette_map(tileable_fbm(32, 96, 4, 12, 3, 421), pal_obs)
    base = Image.fromarray(np.round(bg).astype(np.uint8), "RGBA").resize((w, h), Image.Resampling.NEAREST)
    bd = ImageDraw.Draw(base)
    bd.line([(0, 16), (w, 16)], fill=(108, 172, 255, 255), width=8)
    bd.line([(0, h - 16), (w, h - 16)], fill=(108, 172, 255, 255), width=8)
    for i in range(6):
        cx = 32 + i * 64
        draw_arcane_glyph(bd, cx, h / 2, 24, (148, 126, 255, 255), 8, i)
        draw_arcane_glyph(bd, cx, h / 2, 24, (226, 242, 255, 255), 4, i)
    pixelize_image(base, 96, 32).save(TEX_ROOT / "ring_segment_runes.png")

    # vessel_arch_runes.png (64x32 crisp pixel art)
    w, h = 256, 128
    bg = palette_map(tileable_fbm(32, 64, 4, 8, 3, 431), pal_obs)
    base = Image.fromarray(np.round(bg).astype(np.uint8), "RGBA").resize((w, h), Image.Resampling.NEAREST)
    bd = ImageDraw.Draw(base)
    bd.rectangle([10, 12, w - 11, h - 13], outline=(102, 168, 255, 255), width=6)
    for i in range(4):
        cx = 44 + i * 56
        draw_arcane_glyph(bd, cx, h / 2, 22, (112, 186, 255, 255), 8, i + 3)
        draw_arcane_glyph(bd, cx, h / 2, 22, (232, 244, 255, 255), 4, i + 3)
    pixelize_image(base, 64, 32).save(TEX_ROOT / "vessel_arch_runes.png")

    # fractured_rune_panel.png (32x32 crisp pixel art)
    s = 32
    n = tileable_fbm(s, s, 4, 4, 3, 441)
    img = palette_map(n, pal_obs)
    crack = np.abs(tileable_fbm(s, s, 4, 4, 3, 442) - 0.5) < 0.042
    img[crack, :3] = (128, 174, 255)
    save_pixel_rgba(TEX_ROOT / "fractured_rune_panel.png", img)

    # glowing_facet.png (32x32 crisp faceted Minecraft crystal!)
    s = 32
    yy, xx = np.mgrid[0:s, 0:s]
    nx, ny = (xx - 15.5) / 15.5, (yy - 15.5) / 15.5
    d_manh = np.abs(nx) + np.abs(ny)
    pal_crys = [(92, 74, 224), (118, 152, 255), (154, 218, 255), (206, 244, 255), (248, 252, 255)]
    facet = np.clip(1.05 - d_manh * 0.85 + (nx > 0) * 0.14 + (ny < 0) * 0.18, 0.0, 1.0)
    alpha = np.where(d_manh <= 0.92, 255, 0)
    img = palette_map(facet, pal_crys, alpha=alpha, dither=False)
    save_pixel_rgba(TEX_ROOT / "glowing_facet.png", img)

    # dynamic_state_layer.png (64x64 crisp pixel astrolabe seal)
    s = 256
    img_d = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    d = ImageDraw.Draw(img_d)
    cx = cy = s / 2
    for r, col, wid in [(112, (132, 168, 255, 255), 8), (74, (118, 214, 255, 255), 6), (36, (236, 246, 255, 255), 6)]:
        d.ellipse([cx - r, cy - r, cx + r, cy + r], outline=col, width=wid)
    for k in range(8):
        ang = k * math.pi / 4
        d.line([(cx + math.cos(ang) * 36, cy + math.sin(ang) * 36),
                (cx + math.cos(ang) * 114, cy + math.sin(ang) * 114)], fill=(214, 236, 255, 255), width=6)
    pixelize_image(img_d, 64, 64).save(TEX_ROOT / "dynamic_state_layer.png")

    # floating_page_runes.png (32x48 crisp Minecraft pixel-art antique parchment scroll!)
    pw, ph = 32, 48
    pal_paper = [(134, 96, 54), (168, 126, 74), (198, 160, 102), (222, 190, 134)]
    pn = tileable_fbm(ph, pw, 4, 4, 3, 451)
    arr = palette_map(pn * 0.88 + 0.10, pal_paper)
    # Crisp deckled pixel parchment edge + corner bite
    yy, xx = np.mgrid[0:ph, 0:pw]
    edge_mask = (xx >= 2) & (xx <= pw - 3) & (yy >= 2) & (yy <= ph - 3)
    edge_mask &= ~((xx < 5) & (yy < 5))
    edge_mask &= ~((xx > pw - 6) & (yy > ph - 6))
    arr[..., 3] = np.where(edge_mask, 240, 0)
    # Dark toasted pixel border
    border = edge_mask & ((xx == 2) | (xx == pw - 3) | (yy == 2) | (yy == ph - 3))
    arr[border, :3] = (92, 58, 30)
    # Crisp purple arcane seal & script lines
    pimg = Image.fromarray(np.round(arr).astype(np.uint8), "RGBA")
    pd = ImageDraw.Draw(pimg)
    pd.ellipse([9, 8, 22, 21], outline=(108, 54, 212, 255), width=1)
    pd.line([(15, 10), (15, 19)], fill=(178, 124, 255, 255), width=1)
    pd.line([(11, 14), (20, 14)], fill=(178, 124, 255, 255), width=1)
    for ry in (26, 30, 34, 38):
        pd.line([(7, ry), (24 if ry % 8 == 2 else 21, ry)], fill=(96, 48, 186, 255), width=1)
    pimg.save(TEX_ROOT / "floating_page_runes.png")


# ---------------------------------------------------------------------------
# 5. DEDICATED CRISP MINECRAFT PIXEL-CRAFT VFX SHEETS (textures/rift_core/vfx/*.png)
# ---------------------------------------------------------------------------
def gen_vfx_sheets() -> None:
    # --- magic_plinth_circle.png (512x512 sleek, minimal hollow-center horizon ring: runes strictly in outer 20% band!) ---
    s = 512
    cx = cy = s / 2
    ring = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    d = ImageDraw.Draw(ring)
    # 清晰利落的外沿双星轨（r=200..246，内圈近 80% 完全通透留白；线宽 5px/3px 保证 250 格远景不闪断、近景纤细锐利！）
    for r, col, wid in [
        (246, (106, 174, 255, 240), 5),
        (237, (220, 240, 255, 195), 3),
        (206, (162, 122, 255, 238), 5),
        (198, (255, 212, 122, 225), 3),
    ]:
        d.ellipse([cx - r, cy - r, cx + r, cy + r], outline=col, width=wid)
    # 12 枚疏朗排布的古老符文（留足呼吸间隙，零堆砌感）与 24 道清晰罗盘刻度
    for i in range(24):
        ang = i * 2 * math.pi / 24
        tick_len = 9 if i % 2 == 0 else 5
        d.line([(cx + math.cos(ang) * 246, cy + math.sin(ang) * 246),
                (cx + math.cos(ang) * (246 + tick_len), cy + math.sin(ang) * (246 + tick_len))],
               fill=(206, 232, 255, 230), width=3)
        if i % 2 == 0:
            glyph_idx = i // 2
            draw_arcane_glyph(d, cx + math.cos(ang) * 222, cy + math.sin(ang) * 222, 11,
                              (255, 218, 128, 248) if glyph_idx % 3 == 0 else (168, 218, 255, 245), 3, glyph_idx)
    # 四正方极简菱形罗盘主标
    for k in range(4):
        ang = k * math.pi / 2
        nx, ny = cx + math.cos(ang) * 222, cy + math.sin(ang) * 222
        pts = [(nx, ny - 15), (nx + 15, ny), (nx, ny + 15), (nx - 15, ny)]
        d.polygon(pts, outline=(242, 248, 255, 250), width=3)
    arr = np.asarray(ring, dtype=np.float32)
    arr[..., 3] = np.where(arr[..., 3] < 56, 0, arr[..., 3])
    save_pixel_rgba(VFX_DIR / "magic_plinth_circle.png", arr)

    # --- magic_crown_sigil.png (512x512 serene, ultra-clean sky-canopy eclipse halo: r=192..244, 76% pure open sky!) ---
    ring = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    d = ImageDraw.Draw(ring)
    for r, col, wid in [
        (244, (176, 134, 255, 242), 5),
        (235, (255, 218, 132, 235), 3),
        (196, (112, 202, 255, 240), 5),
        (188, (226, 242, 255, 185), 3),
    ]:
        d.ellipse([cx - r, cy - r, cx + r, cy + r], outline=col, width=wid)
    # 8 处极简星仪刻度与 8 枚疏朗星象印记（高悬天际如日蚀圣环，远近俱清绝不繁杂）
    for i in range(8):
        ang = i * 2 * math.pi / 8
        d.line([(cx + math.cos(ang) * 192, cy + math.sin(ang) * 192),
                (cx + math.cos(ang) * 248, cy + math.sin(ang) * 248)],
               fill=(255, 220, 138, 242) if i % 2 == 0 else (178, 222, 255, 230), width=4)
        fx, fy = cx + math.cos(ang) * 250, cy + math.sin(ang) * 250
        d.polygon([(fx, fy - 6), (fx + 6, fy), (fx, fy + 6), (fx - 6, fy)], fill=(244, 250, 255, 248))
        mid_ang = ang + math.pi / 8
        draw_arcane_glyph(d, cx + math.cos(mid_ang) * 216, cy + math.sin(mid_ang) * 216, 13,
                          (255, 222, 136, 248) if i % 2 == 0 else (164, 224, 255, 245), 3, i)
    arr = np.asarray(ring, dtype=np.float32)
    arr[..., 3] = np.where(arr[..., 3] < 56, 0, arr[..., 3])
    save_pixel_rgba(VFX_DIR / "magic_crown_sigil.png", arr)

    # --- magic_star_flare.png (64x64 crisp pixel star flare) ---
    s = 64
    yy, xx = np.mgrid[0:s, 0:s]
    nx, ny = (xx - 31.5) / 31.5, (yy - 31.5) / 31.5
    r = np.sqrt(nx * nx + ny * ny)
    sp_v = np.exp(-((np.abs(nx) / 0.055) ** 1.4)) * np.clip(1.0 - np.abs(ny), 0.0, 1.0) ** 1.5
    sp_h = np.exp(-((np.abs(ny) / 0.055) ** 1.4)) * np.clip(1.0 - np.abs(nx), 0.0, 1.0) ** 1.5
    core = np.exp(-((r / 0.18) ** 2))
    val = np.clip(core * 1.25 + sp_v + sp_h, 0.0, 1.0)
    pal_star = [(108, 78, 242), (132, 196, 255), (204, 242, 255), (255, 255, 255)]
    alpha = np.where(val > 0.08, np.clip(val * 255, 0, 255), 0)
    save_pixel_rgba(VFX_DIR / "magic_star_flare.png", palette_map(val, pal_star, alpha=alpha, dither=False))

    # --- mech_magma_maw.png: Crisp 64x32 stepped Minecraft pixel-magma furnace hearth! ---
    w, h = 64, 32
    yy, xx = np.mgrid[0:h, 0:w]
    nx, ny = (xx / w) * 2.0 - 1.0, (yy / h) * 2.0 - 1.0
    turb = tileable_fbm(h, w, 4, 8, 3, 501)
    taper = np.clip((1.0 - np.abs(nx)) * 3.6, 0.0, 1.0)
    jaw_h = np.maximum(0.14, taper * 0.82)
    inside = np.clip(1.0 - (np.abs(ny) / jaw_h) ** 1.6, 0.0, 1.0)
    plasma = np.clip(inside * (0.42 + turb * 0.52) + np.exp(-((ny / 0.28) ** 2)) * taper * 0.45, 0.0, 1.0)
    pal_magma = [(72, 14, 6), (148, 34, 8), (218, 86, 16), (255, 158, 36), (255, 224, 112), (255, 250, 210)]
    alpha = np.where((inside > 0.12) & (np.abs(nx) < 0.94), np.clip(inside * 255, 90, 240), 0)
    save_pixel_rgba(VFX_DIR / "mech_magma_maw.png", palette_map(plasma, pal_magma, alpha=alpha, dither=True))

    # --- mech_furnace_pool.png: Crisp 64x64 Minecraft cracked basalt & magma pit ---
    s = 64
    yy, xx = np.mgrid[0:s, 0:s]
    nx, ny = (xx - 31.5) / 31.5, (yy - 31.5) / 31.5
    r = np.sqrt(nx * nx + ny * ny)
    crack = np.abs(tileable_fbm(s, s, 6, 6, 3, 511) - 0.5) < 0.048
    core = np.exp(-((r / 0.28) ** 2))
    heat = np.clip(core * 1.15 + np.where(crack & (r < 0.84), 0.72 * (1.0 - r), 0.0), 0.0, 1.0)
    alpha = np.where((r < 0.86) & (heat > 0.14), np.clip(heat * 265, 100, 245), 0)
    save_pixel_rgba(VFX_DIR / "mech_furnace_pool.png", palette_map(heat, pal_magma, alpha=alpha, dither=False))

    # --- mech_spark_ember.png: Crisp 16x16 Minecraft pixel anvil spark ---
    s = 16
    img = np.zeros((s, s, 4), dtype=np.float32)
    for y in range(4, 12):
        for x in range(5, 11):
            d = abs(x - 7.5) + abs(y - 7.5)
            if d < 2.2:
                img[y, x] = (255, 246, 190, 255)
            elif d < 3.6:
                img[y, x] = (255, 152, 34, 240)
            elif d < 4.8:
                img[y, x] = (196, 58, 12, 165)
    save_pixel_rgba(VFX_DIR / "mech_spark_ember.png", img)

    # --- mech_smoke_plume.png: Authentic Minecraft vanilla campfire-style light ash pixel cloud! ---
    s = 16
    yy, xx = np.mgrid[0:s, 0:s]
    nx, ny = (xx - 7.5) / 7.5, (yy - 7.5) / 7.5
    r = np.sqrt(nx * nx + ny * ny)
    n = tileable_noise(s, s, 4, 4, 521)
    # Soft irregular pixel cloud silhouette matching Minecraft's campfire_cosy_smoke
    mask = (r + (n - 0.5) * 0.52) < 0.78
    pal_smoke = [(88, 86, 86), (118, 116, 114), (148, 144, 140), (176, 172, 166)]
    alpha = np.where(mask, np.where(r < 0.48, 148, 86), 0)
    save_pixel_rgba(VFX_DIR / "mech_smoke_plume.png", palette_map(n * 0.55 + (1.0 - r) * 0.45, pal_smoke, alpha=alpha, dither=False))

    # --- bio_membrane_web.png: Crisp 32x32 pixel-art tattered crimson-dark flesh web with pixel veins! ---
    s = 32
    yy, xx = np.mgrid[0:s, 0:s]
    n = tileable_fbm(s, s, 4, 4, 3, 601)
    vein = np.abs(tileable_fbm(s, s, 4, 4, 3, 602) - 0.5) < 0.052
    pal_web = [(48, 14, 18), (74, 22, 24), (102, 32, 32), (126, 44, 40)]
    alpha = np.full((s, s), 192.0, dtype=np.float32)
    alpha[vein] = 242.0
    # Pixel-stepped tattered perforations near edges for authentic living organic membrane
    edge = np.minimum(np.minimum(xx, s - 1 - xx), np.minimum(yy, s - 1 - yy))
    alpha[edge < 2] = 235.0
    img = palette_map(n * 0.85, pal_web, alpha=alpha)
    img[vein, :3] = (26, 8, 12)
    save_pixel_rgba(VFX_DIR / "bio_membrane_web.png", img)

    # --- bio_spore_mote.png: Crisp 16x16 Minecraft Nether crimson-amber spore pixel ---
    s = 16
    img = np.zeros((s, s, 4), dtype=np.float32)
    for y in range(5, 11):
        for x in range(5, 11):
            d = abs(x - 7.5) + abs(y - 7.5)
            if d < 1.8:
                img[y, x] = (242, 184, 102, 255)
            elif d < 3.2:
                img[y, x] = (176, 64, 32, 200)
            elif d < 4.2:
                img[y, x] = (108, 24, 22, 115)
    save_pixel_rgba(VFX_DIR / "bio_spore_mote.png", img)


def main() -> None:
    ensure_dirs()
    gen_mechanical_plates()
    gen_magic_stones()
    gen_flesh_surfaces()
    gen_magic_overlays()
    gen_vfx_sheets()
    files = sorted(TEX_ROOT.rglob("*.png"))
    print(f"Generated {len(files)} Minecraft-native pixel-art textures under {TEX_ROOT}")


if __name__ == "__main__":
    main()
