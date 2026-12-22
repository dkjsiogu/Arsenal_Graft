#!/usr/bin/env python3
"""Generate 3 crisp, zero-blur, seamless 32x256 animated pixel-art textures
for Arsenal Graft V5 — Track 3: Flesh ("Ossified Leviathan Heart Evolved").

Outputs (in ./out_textures/):
  - flesh_dark_sinew.png       + flesh_dark_sinew.png.mcmeta
  - flesh_crimson_heart.png    + flesh_crimson_heart.png.mcmeta
  - flesh_amber_ichor.png      + flesh_amber_ichor.png.mcmeta
  - flesh_textures_v5_audit.png (4x nearest-neighbor upscaled 8-frame contact sheet)

Strict pixel-art rules:
  - Exactly 32x256 (8 frames of 32x32, vertical strip).
  - Discrete 14-color palette per texture (zero Gaussian blur, zero soft alpha).
  - Seamless toroidal tiling in both X and Y for every frame.
  - Zero horizontal scanline bars: vein pulses travel strictly along branching
    organic tree paths; myocardium pulses along striated diagonal muscle ridges;
    amber ichor pulses inside phase-offset cellular vesicles.
"""

from __future__ import annotations

import json
import math
from pathlib import Path
from typing import Dict, List, Sequence, Tuple

import numpy as np
from PIL import Image, ImageDraw

SIZE = 32
FRAMES = 8
OUT_DIR = Path(__file__).resolve().parent / "out_textures"


def hex_to_rgb(hex_color: str) -> Tuple[int, int, int]:
    h = hex_color.lstrip("#")
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16))


def palette_array(hex_list: Sequence[str]) -> np.ndarray:
    return np.array([hex_to_rgb(c) for c in hex_list], dtype=np.uint8)


def toroidal_delta(a: np.ndarray, b: float, period: int = SIZE) -> np.ndarray:
    d = (a - b + period * 0.5) % period - period * 0.5
    return d


def toroidal_dist_to_segment(
    xx: np.ndarray,
    yy: np.ndarray,
    p0: Tuple[float, float],
    p1: Tuple[float, float],
    period: int = SIZE,
) -> Tuple[np.ndarray, np.ndarray]:
    """Shortest distance on a 32x32 torus from every pixel to segment p0->p1,
    plus normalized parameter t in [0, 1] along the segment.
    """
    vx = p1[0] - p0[0]
    vy = p1[1] - p0[1]
    seg_len_sq = vx * vx + vy * vy + 1e-9

    # Test wrapped copies of segment start to guarantee seamless edges.
    best_dist_sq = np.full(xx.shape, 1e9, dtype=np.float32)
    best_t = np.zeros(xx.shape, dtype=np.float32)
    for ox in (-period, 0, period):
        for oy in (-period, 0, period):
            dx = xx - (p0[0] + ox)
            dy = yy - (p0[1] + oy)
            t = np.clip((dx * vx + dy * vy) / seg_len_sq, 0.0, 1.0)
            px = dx - t * vx
            py = dy - t * vy
            d2 = px * px + py * py
            mask = d2 < best_dist_sq
            best_dist_sq = np.where(mask, d2, best_dist_sq)
            best_t = np.where(mask, t, best_t)
    return np.sqrt(best_dist_sq), best_t


# ---------------------------------------------------------------------------
# 1. flesh_dark_sinew.png (14 colors)
# ---------------------------------------------------------------------------
SINEW_PALETTE = palette_array(
    [
        "#120609",  # 0: deep wine-black crevice
        "#1d0a10",  # 1: dark tendon shadow
        "#2b0f17",  # 2: base woven sinew
        "#3a151f",  # 3: mid tendon fiber
        "#4c1d28",  # 4: raised sinew ridge
        "#5e2531",  # 5: worn tendon highlight
        "#22060c",  # 6: vein wall dark rim
        "#6a0d1a",  # 7: resting deep crimson vein
        "#8f1322",  # 8: pressurized crimson
        "#b81b2b",  # 9: bright arterial red
        "#df2838",  # 10: pulsing arterial crest
        "#ff424e",  # 11: vivid pulse peak
        "#ff7a70",  # 12: hot arterial glint
        "#ffaea0",  # 13: micro specular dot at crest
    ]
)

# Seamless branching organic capillary/vein tree on 32x32 torus.
# Each entry: (p0, p1, half_width, s0, s1) where s in [0, 1) is arc phase from trunk->tip.
VEIN_SEGMENTS: List[Tuple[Tuple[float, float], Tuple[float, float], float, float, float]] = [
    # Primary sinuous diagonal trunk wrapping cleanly from (4,0) -> (20,32) -> wraps
    ((4.0, 0.0), (8.0, 7.0), 1.35, 0.00, 0.22),
    ((8.0, 7.0), (14.0, 14.0), 1.45, 0.22, 0.44),
    ((14.0, 14.0), (11.0, 22.0), 1.30, 0.44, 0.66),
    ((11.0, 22.0), (18.0, 28.0), 1.25, 0.66, 0.86),
    ((18.0, 28.0), (22.0, 32.0), 1.20, 0.86, 1.00),
    # Branch A (upper-right off node (8,7))
    ((8.0, 7.0), (17.0, 5.0), 1.00, 0.22, 0.46),
    ((17.0, 5.0), (25.0, 9.0), 0.85, 0.46, 0.70),
    ((25.0, 9.0), (31.0, 4.0), 0.70, 0.70, 0.90),
    ((17.0, 5.0), (21.0, 0.0), 0.70, 0.46, 0.64),
    # Branch B (left-middle off node (14,14))
    ((14.0, 14.0), (23.0, 18.0), 1.05, 0.44, 0.68),
    ((23.0, 18.0), (29.0, 15.0), 0.80, 0.68, 0.88),
    ((23.0, 18.0), (26.0, 25.0), 0.75, 0.68, 0.92),
    # Branch C (lower-left off node (11,22))
    ((11.0, 22.0), (4.0, 19.0), 0.95, 0.66, 0.86),
    ((4.0, 19.0), (0.0, 13.0), 0.72, 0.86, 1.00),
    ((4.0, 19.0), (2.0, 27.0), 0.72, 0.86, 1.00),
    # Secondary anastomosing twigs for true organic web look
    ((25.0, 9.0), (29.0, 15.0), 0.65, 0.70, 0.88),
    ((26.0, 25.0), (18.0, 28.0), 0.65, 0.92, 0.86),
    ((8.0, 7.0), (2.0, 10.0), 0.70, 0.22, 0.45),
]


def build_dark_sinew() -> np.ndarray:
    yy, xx = np.mgrid[0:SIZE, 0:SIZE].astype(np.float32)

    # Precompute woven tendon background (strictly discrete, periodic in 32x32)
    tau = 2.0 * math.pi / SIZE
    weave_a = np.sin((xx * 2.0 + yy * 1.0) * tau)
    weave_b = np.sin((xx * 1.0 - yy * 3.0) * tau)
    cross_grain = np.sin((xx * 4.0 + yy * 4.0) * tau) * 0.25
    bayer = (((xx.astype(np.int32) & 1) << 1) | (yy.astype(np.int32) & 1))
    dither = np.array([-0.14, 0.14, 0.08, -0.08], dtype=np.float32)[bayer]
    tendon_field = weave_a * 0.50 + weave_b * 0.38 + cross_grain + dither

    base_idx = np.full((SIZE, SIZE), 2, dtype=np.uint8)
    base_idx[tendon_field < -0.58] = 0
    base_idx[(tendon_field >= -0.58) & (tendon_field < -0.22)] = 1
    base_idx[(tendon_field >= -0.22) & (tendon_field < 0.22)] = 2
    base_idx[(tendon_field >= 0.22) & (tendon_field < 0.55)] = 3
    base_idx[(tendon_field >= 0.55) & (tendon_field < 0.86)] = 4
    base_idx[tendon_field >= 0.86] = 5

    # Compute branching vein mask + normalized arc-length phase `vein_s`
    vein_dist = np.full((SIZE, SIZE), 99.0, dtype=np.float32)
    vein_hw = np.ones((SIZE, SIZE), dtype=np.float32)
    vein_s = np.zeros((SIZE, SIZE), dtype=np.float32)

    for p0, p1, hw, s0, s1 in VEIN_SEGMENTS:
        d, t = toroidal_dist_to_segment(xx, yy, p0, p1)
        rel = d / hw
        cur_rel = vein_dist / vein_hw
        mask = rel < cur_rel
        vein_dist = np.where(mask, d, vein_dist)
        vein_hw = np.where(mask, hw, vein_hw)
        vein_s = np.where(mask, s0 + t * (s1 - s0), vein_s)

    rel_dist = vein_dist / vein_hw
    is_vein_rim = (rel_dist >= 0.88) & (rel_dist < 1.38)
    is_vein_core = rel_dist < 0.88
    is_vein_center = rel_dist < 0.40

    # Assemble 8 frames (32x256)
    strip = np.zeros((SIZE * FRAMES, SIZE, 3), dtype=np.uint8)
    for f in range(FRAMES):
        idx = base_idx.copy()
        # Subtle 1px organic tendon shimmer shift on beat frames
        if f in (2, 3, 4):
            shift = 1 if f == 3 else 0
            if shift:
                idx = np.roll(idx, shift=1, axis=0)

        # Vein dark rim (crisp outline against tendon)
        idx[is_vein_rim] = 6
        idx[is_vein_core] = 7

        # Peristaltic arterial pressure wave traveling along branching vein arc `vein_s`
        # Two staggered pulses so branches remain vividly alive with ZERO horizontal bar
        phase = f / FRAMES
        d1 = np.abs((vein_s - phase + 0.5) % 1.0 - 0.5)
        d2 = np.abs((vein_s - (phase + 0.52) + 0.5) % 1.0 - 0.5)
        wave = np.maximum(np.clip(1.0 - d1 / 0.22, 0.0, 1.0), 0.72 * np.clip(1.0 - d2 / 0.16, 0.0, 1.0))

        # Subtle cardiac systole boost on frames 2 & 3
        boost = 0.22 if f == 2 else (0.34 if f == 3 else (0.12 if f == 4 else 0.0))
        pressure = np.clip(wave + boost * wave, 0.0, 1.25)

        idx[is_vein_core & (pressure > 0.20)] = 8
        idx[is_vein_core & (pressure > 0.42)] = 9
        idx[is_vein_core & (pressure > 0.64)] = 10
        idx[is_vein_center & (pressure > 0.76)] = 11
        idx[is_vein_center & (pressure > 0.92)] = 12

        # Crisp 1px micro-specular dots only on tight crest pixels
        spec_mask = is_vein_center & (pressure > 1.06) & (((xx.astype(np.int32) + yy.astype(np.int32) + f) % 3) == 0)
        idx[spec_mask] = 13

        strip[f * SIZE : (f + 1) * SIZE] = SINEW_PALETTE[idx]
    return strip


# ---------------------------------------------------------------------------
# 2. flesh_crimson_heart.png (14 colors)
# ---------------------------------------------------------------------------
HEART_PALETTE = palette_array(
    [
        "#1e050a",  # 0: deep coronary groove
        "#2d070e",  # 1: shadow myocardium
        "#350912",  # 2: dark vessel wall
        "#430b15",  # 3: deep cardiac muscle
        "#5c111e",  # 4: base muscle bundle
        "#781828",  # 5: mid striated fiber
        "#962133",  # 6: raised muscle ridge
        "#b52b3d",  # 7: lit crimson fiber
        "#cf3948",  # 8: flushed myocardium
        "#e3515c",  # 9: bright muscle crest
        "#d82c38",  # 10: diagonal coronary vessel
        "#ff5b60",  # 11: pulsed coronary highlight
        "#f2757a",  # 12: wet tissue sheen
        "#ffb0aa",  # 13: crisp specular wet glint
    ]
)

CORONARY_SEGMENTS: List[Tuple[Tuple[float, float], Tuple[float, float], float, float, float]] = [
    ((0.0, 6.0), (11.0, 14.0), 0.95, 0.00, 0.35),
    ((11.0, 14.0), (22.0, 21.0), 0.90, 0.35, 0.70),
    ((22.0, 21.0), (32.0, 30.0), 0.85, 0.70, 1.00),
    ((11.0, 14.0), (15.0, 25.0), 0.70, 0.35, 0.72),
    ((15.0, 25.0), (19.0, 32.0), 0.65, 0.72, 1.00),
    ((22.0, 21.0), (27.0, 11.0), 0.70, 0.70, 1.00),
    ((11.0, 14.0), (5.0, 22.0), 0.65, 0.35, 0.78),
]


def build_crimson_heart() -> np.ndarray:
    yy, xx = np.mgrid[0:SIZE, 0:SIZE].astype(np.float32)
    tau = 2.0 * math.pi / SIZE

    # Precompute coronary vessel distance field
    cor_dist = np.full((SIZE, SIZE), 99.0, dtype=np.float32)
    cor_hw = np.ones((SIZE, SIZE), dtype=np.float32)
    cor_s = np.zeros((SIZE, SIZE), dtype=np.float32)
    for p0, p1, hw, s0, s1 in CORONARY_SEGMENTS:
        d, t = toroidal_dist_to_segment(xx, yy, p0, p1)
        rel = d / hw
        mask = rel < (cor_dist / cor_hw)
        cor_dist = np.where(mask, d, cor_dist)
        cor_hw = np.where(mask, hw, cor_hw)
        cor_s = np.where(mask, s0 + t * (s1 - s0), cor_s)
    cor_rel = cor_dist / cor_hw

    strip = np.zeros((SIZE * FRAMES, SIZE, 3), dtype=np.uint8)
    # 1px fiber contraction offsets matching lub-dub beat
    shifts_x = [0, 0, 1, 1, 0, 1, 0, 0]
    shifts_y = [0, 0, 1, 0, 1, 0, 0, 0]
    flush_levels = [0.0, 0.14, 0.32, 0.24, 0.18, 0.10, 0.04, 0.0]

    for f in range(FRAMES):
        sx = shifts_x[f]
        sy = shifts_y[f]
        xf = (xx + sx) % SIZE
        yf = (yy + sy) % SIZE

        # Striated diagonal myocardium muscle bundles
        bundle_coord = (xf * 2.0 + yf * 1.0) * tau + 0.45 * np.sin((xf - yf * 2.0) * tau)
        bundle = np.sin(bundle_coord)
        sub_fiber = np.sin((xf * 4.0 + yf * 2.0) * tau) * 0.30
        bayer = (((xx.astype(np.int32) & 1) << 1) | (yy.astype(np.int32) & 1))
        dither = np.array([-0.10, 0.10, 0.06, -0.06], dtype=np.float32)[bayer]

        # Traveling wet-highlight flush diagonally along muscle ridges
        ridge_phase = ((xf - yf * 0.5) / SIZE - f / FRAMES) % 1.0
        ridge_pulse = np.clip(1.0 - np.abs(ridge_phase - 0.5) / 0.20, 0.0, 1.0) * flush_levels[f] * 2.4

        val = bundle * 0.62 + sub_fiber + dither + flush_levels[f] * 0.45 + ridge_pulse * 0.55

        idx = np.full((SIZE, SIZE), 4, dtype=np.uint8)
        idx[val < -0.68] = 1
        idx[(val >= -0.68) & (val < -0.40)] = 3
        idx[(val >= -0.40) & (val < -0.10)] = 4
        idx[(val >= -0.10) & (val < 0.20)] = 5
        idx[(val >= 0.20) & (val < 0.50)] = 6
        idx[(val >= 0.50) & (val < 0.78)] = 7
        idx[(val >= 0.78) & (val < 1.02)] = 8
        idx[(val >= 1.02) & (val < 1.24)] = 9
        idx[(val >= 1.24) & (val < 1.46)] = 12
        idx[val >= 1.46] = 13

        # Overlay diagonal coronary vessels
        idx[cor_rel < 1.30] = 0
        idx[cor_rel < 0.92] = 2
        idx[cor_rel < 0.68] = 10

        c_dist = np.abs((cor_s - f / FRAMES + 0.5) % 1.0 - 0.5)
        c_pulse = np.clip(1.0 - c_dist / 0.18, 0.0, 1.0)
        idx[(cor_rel < 0.60) & (c_pulse > 0.35)] = 11
        if f in (2, 3):
            spec_dot = (cor_rel < 0.42) & (c_pulse > 0.70) & (((xx.astype(np.int32) + yy.astype(np.int32)) % 2) == 0)
            idx[spec_dot] = 13

        strip[f * SIZE : (f + 1) * SIZE] = HEART_PALETTE[idx]
    return strip


# ---------------------------------------------------------------------------
# 3. flesh_amber_ichor.png (14 colors)
# ---------------------------------------------------------------------------
ICHOR_PALETTE = palette_array(
    [
        "#240c02",  # 0: deep rust membrane crevice
        "#331404",  # 1: dark amber cell rim
        "#4f2107",  # 2: thick vesicle wall
        "#70320b",  # 3: shadow amber fluid
        "#944710",  # 4: deep honey amber
        "#a65012",  # 5: warm ochre margin
        "#b85f14",  # 6: mid golden amber
        "#d87a1a",  # 7: rich bio-ichor
        "#f09a24",  # 8: glowing amber body
        "#ffba33",  # 9: bright golden vesicle
        "#ffd452",  # 10: luminous yellow-gold
        "#ffe87a",  # 11: hot honey core
        "#fff5ad",  # 12: incandescent pale gold
        "#fffce0",  # 13: honey-white nucleus
    ]
)

# Seamless cellular vesicle centers (x, y, phase_offset, base_radius_scale)
ICHOR_CELLS: List[Tuple[float, float, float, float]] = [
    (5.0, 5.0, 0.00, 1.00),
    (16.0, 4.0, 0.25, 0.96),
    (27.0, 6.0, 0.50, 1.05),
    (10.0, 13.0, 0.75, 1.08),
    (21.0, 14.0, 0.12, 1.00),
    (31.0, 15.0, 0.62, 0.92),
    (4.0, 22.0, 0.37, 1.04),
    (14.0, 24.0, 0.87, 1.10),
    (25.0, 25.0, 0.20, 0.98),
    (10.0, 30.0, 0.55, 0.90),
]


def build_amber_ichor() -> np.ndarray:
    yy, xx = np.mgrid[0:SIZE, 0:SIZE].astype(np.float32)
    bayer = (((xx.astype(np.int32) & 1) << 1) | (yy.astype(np.int32) & 1))
    dither = np.array([-0.04, 0.04, 0.025, -0.025], dtype=np.float32)[bayer]

    strip = np.zeros((SIZE * FRAMES, SIZE, 3), dtype=np.uint8)
    for f in range(FRAMES):
        t = f / FRAMES
        d1 = np.full((SIZE, SIZE), 99.0, dtype=np.float32)
        d2 = np.full((SIZE, SIZE), 99.0, dtype=np.float32)
        nearest_phase = np.zeros((SIZE, SIZE), dtype=np.float32)

        for cx, cy, ph, rscale in ICHOR_CELLS:
            # Gentle organic swelling wobble in radius (strictly periodic)
            pulse = 0.5 + 0.5 * math.sin(2.0 * math.pi * (t + ph))
            eff_scale = rscale * (0.94 + 0.12 * pulse)
            dx = toroidal_delta(xx, cx, SIZE)
            dy = toroidal_delta(yy, cy, SIZE)
            dist = np.sqrt(dx * dx + dy * dy) / eff_scale

            closer1 = dist < d1
            d2 = np.where(closer1, d1, np.minimum(d2, dist))
            d1 = np.where(closer1, dist, d1)
            nearest_phase = np.where(closer1, pulse, nearest_phase)

        # Voronoi border gap gives crisp organic amber membranes
        edge = d2 - d1
        # Normalized interior brightness: high at cell center, boosted by swelling phase
        core = np.clip(1.0 - d1 / 6.2, 0.0, 1.0) + nearest_phase * 0.24 + dither

        idx = np.full((SIZE, SIZE), 7, dtype=np.uint8)
        idx[core < 0.16] = 3
        idx[(core >= 0.16) & (core < 0.28)] = 4
        idx[(core >= 0.28) & (core < 0.38)] = 5
        idx[(core >= 0.38) & (core < 0.48)] = 6
        idx[(core >= 0.48) & (core < 0.60)] = 7
        idx[(core >= 0.60) & (core < 0.72)] = 8
        idx[(core >= 0.72) & (core < 0.84)] = 9
        idx[(core >= 0.84) & (core < 0.96)] = 10
        idx[(core >= 0.96) & (core < 1.07)] = 11
        idx[(core >= 1.07) & (core < 1.16)] = 12
        idx[core >= 1.16] = 13

        # Crisp dark-rimmed organic vesicle membranes
        idx[edge < 1.85] = 2
        idx[edge < 1.15] = 1
        idx[edge < 0.60] = 0

        strip[f * SIZE : (f + 1) * SIZE] = ICHOR_PALETTE[idx]
    return strip


MCMETA_FILES: Dict[str, dict] = {
    "flesh_dark_sinew.png.mcmeta": {
        "animation": {
            "frametime": 2,
            "interpolate": False,
            "frames": [0, 1, 2, 3, 2, 4, 5, 6, 7, 0, 0],
        }
    },
    "flesh_crimson_heart.png.mcmeta": {
        "animation": {
            "frametime": 2,
            "interpolate": False,
            "frames": [0, 1, 2, 1, 3, 4, 5, 6, 7, 0],
        }
    },
    "flesh_amber_ichor.png.mcmeta": {
        "animation": {
            "frametime": 2,
            "interpolate": False,
            "frames": [0, 1, 2, 3, 4, 5, 6, 7],
        }
    },
}


def render_audit_sheet(textures: Dict[str, np.ndarray], scale: int = 4) -> Path:
    """Render a 4x nearest-neighbor upscaled 8-frame contact sheet for visual audit."""
    gap = 6
    label_h = 20
    row_h = SIZE * scale
    tile_w = SIZE * scale
    sheet_w = FRAMES * tile_w + (FRAMES + 1) * gap
    sheet_h = len(textures) * (row_h + label_h + gap) + gap

    canvas = Image.new("RGB", (sheet_w, sheet_h), (20, 20, 24))
    draw = ImageDraw.Draw(canvas)

    for row, (name, strip) in enumerate(textures.items()):
        y_top = gap + row * (row_h + label_h + gap)
        draw.text((gap, y_top), f"{name}  (32x256, 8 frames @ {scale}x nearest)", fill=(235, 230, 220))
        y_img = y_top + label_h
        for f in range(FRAMES):
            frame = strip[f * SIZE : (f + 1) * SIZE]
            im = Image.fromarray(frame, mode="RGB").resize((tile_w, row_h), Image.Resampling.NEAREST)
            x_img = gap + f * (tile_w + gap)
            canvas.paste(im, (x_img, y_img))
            draw.rectangle([x_img - 1, y_img - 1, x_img + tile_w, y_img + row_h], outline=(70, 70, 82))

    audit_path = OUT_DIR / "flesh_textures_v5_audit.png"
    canvas.save(audit_path)
    return audit_path


def main() -> None:
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    textures = {
        "flesh_dark_sinew.png": build_dark_sinew(),
        "flesh_crimson_heart.png": build_crimson_heart(),
        "flesh_amber_ichor.png": build_amber_ichor(),
    }

    for filename, strip in textures.items():
        assert strip.shape == (SIZE * FRAMES, SIZE, 3), f"Bad shape for {filename}: {strip.shape}"
        out_path = OUT_DIR / filename
        Image.fromarray(strip, mode="RGB").save(out_path)
        unique_colors = len(np.unique(strip.reshape(-1, 3), axis=0))
        print(f"Wrote {out_path} ({strip.shape[1]}x{strip.shape[0]}, {unique_colors} unique colors)")

        mcmeta_name = f"{filename}.mcmeta"
        mcmeta_path = OUT_DIR / mcmeta_name
        mcmeta_path.write_text(json.dumps(MCMETA_FILES[mcmeta_name], indent=2) + "\n", encoding="utf-8")
        print(f"Wrote {mcmeta_path}")

    audit_path = render_audit_sheet(textures, scale=4)
    print(f"Wrote audit sheet: {audit_path}")


if __name__ == "__main__":
    main()
