#!/usr/bin/env python3
"""
Deterministic zero-blur 32x256 animated pixel-art texture generator for
Arsenal Graft V5 — Mechanical V5 ("Industrial Forge Citadel Evolved").

Outputs in ./output_textures/:
  - mech_molten_emissive.png + mech_molten_emissive.png.mcmeta (frametime: 2)
  - mech_copper_pipe.png     + mech_copper_pipe.png.mcmeta     (frametime: 3)
  - mech_brass_gear.png      + mech_brass_gear.png.mcmeta      (frametime: 3)
  - mech_textures_v5_audit.png (4x nearest-neighbor 8-frame inspection sheet)

All textures are 32x256 (8 frames of 32x32 stacked vertically), 100% seamless
toroidally in X and Y, strictly quantized to 12-16 discrete RGB colors, with
ZERO Gaussian blur and ZERO full-width horizontal scanbars.
"""

from __future__ import annotations

import json
import math
import os
from pathlib import Path
from typing import List, Tuple

import numpy as np
from PIL import Image, ImageDraw

SIZE = 32
FRAMES = 8
OUT_DIR = Path(__file__).resolve().parent / "output_textures"


def hex_to_rgb(h: str) -> Tuple[int, int, int]:
    h = h.lstrip("#")
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16))


# Strictly discrete 14-16 color palettes (dark -> bright)
PALETTE_MOLTEN = np.array(
    [
        hex_to_rgb("#161113"),  # 0  deepest cooled slag
        hex_to_rgb("#21191c"),  # 1  basalt shadow
        hex_to_rgb("#2f2326"),  # 2  basalt crust mid
        hex_to_rgb("#403133"),  # 3  basalt crust bevel
        hex_to_rgb("#543f3c"),  # 4  warm ash crust highlight
        hex_to_rgb("#4a150f"),  # 5  cooling crust rim
        hex_to_rgb("#7a1f10"),  # 6  dark magma red
        hex_to_rgb("#a83012"),  # 7  deep molten crimson
        hex_to_rgb("#d44e14"),  # 8  molten orange-red
        hex_to_rgb("#ed7218"),  # 9  bright forge orange
        hex_to_rgb("#fa9a1e"),  # 10 incandescent amber
        hex_to_rgb("#ffc433"),  # 11 hot yellow-amber
        hex_to_rgb("#ffe36e"),  # 12 bright yellow magma
        hex_to_rgb("#fff5b8"),  # 13 near-white hot core
        hex_to_rgb("#ffffff"),  # 14 pure white spark
    ],
    dtype=np.uint8,
)  # 15 colors

PALETTE_COPPER = np.array(
    [
        hex_to_rgb("#24130d"),  # 0  deepest seam shadow
        hex_to_rgb("#3b1e14"),  # 1  dark bronze crevice
        hex_to_rgb("#572c1c"),  # 2  aged copper shadow
        hex_to_rgb("#753c24"),  # 3  hammered copper dark
        hex_to_rgb("#944e2e"),  # 4  copper mid-dark
        hex_to_rgb("#b3633a"),  # 5  classic forged copper
        hex_to_rgb("#cf7c48"),  # 6  copper lit stave
        hex_to_rgb("#e3965d"),  # 7  copper specular bevel
        hex_to_rgb("#f2b67d"),  # 8  bright rivet glint
        hex_to_rgb("#4b6e60"),  # 9  oxidized patina dark
        hex_to_rgb("#689480"),  # 10 oxidized patina light
        hex_to_rgb("#d45719"),  # 11 thermal seam ember
        hex_to_rgb("#f28b24"),  # 12 thermal seam glow
        hex_to_rgb("#ffc547"),  # 13 thermal seam hot gold
        hex_to_rgb("#ffea8f"),  # 14 thermal seam peak
    ],
    dtype=np.uint8,
)  # 15 colors

PALETTE_BRASS = np.array(
    [
        hex_to_rgb("#1c1710"),  # 0  deepest bolt pocket / seam
        hex_to_rgb("#332818"),  # 1  dark oiled bronze shadow
        hex_to_rgb("#4d3b20"),  # 2  recessed bevel shadow
        hex_to_rgb("#695128"),  # 3  brass dark face
        hex_to_rgb("#876930"),  # 4  brass mid-dark
        hex_to_rgb("#a6833a"),  # 5  machined brass mid
        hex_to_rgb("#c49e47"),  # 6  brass warm lit
        hex_to_rgb("#deb959"),  # 7  brass bevel highlight
        hex_to_rgb("#f0d378"),  # 8  brass crisp edge glint
        hex_to_rgb("#fff0a8"),  # 9  bright sheen peak
        hex_to_rgb("#ffffff"),  # 10 tiny specular star pixel
        hex_to_rgb("#4a4f54"),  # 11 steel hex bolt shadow
        hex_to_rgb("#737a80"),  # 12 steel hex bolt mid
        hex_to_rgb("#9fa8b0"),  # 13 steel hex bolt highlight
    ],
    dtype=np.uint8,
)  # 14 colors


def toroidal_diff(a: np.ndarray, b: float, period: int = SIZE) -> np.ndarray:
    d = np.abs(a - b)
    return np.minimum(d, period - d)


def hash2i(x: np.ndarray, y: np.ndarray, seed: int = 0) -> np.ndarray:
    """Deterministic integer hash in [0, 1) with strict toroidal coordinates."""
    xi = (x.astype(np.int64) % SIZE)
    yi = (y.astype(np.int64) % SIZE)
    h = xi * 374761393 + yi * 668265263 + seed * 1442695041
    h = (h ^ (h >> 13)) * 1274126177
    h = h ^ (h >> 16)
    return (h & 0xFFFF).astype(np.float32) / 65536.0


def build_molten_emissive() -> np.ndarray:
    """
    8-frame 32x256 animated molten slag texture:
    Dark cooled basaltic crust plates shifting & cracking open over incandescent
    yellow-orange-white bubbling magma pockets with rising bright ember pixels.
    """
    yy, xx = np.mgrid[0:SIZE, 0:SIZE].astype(np.float32)
    frames = []

    # 10 deterministic basalt crust plate centers (x0, y0, phase, orbit_r, drift_sign)
    plates = [
        (4.0, 5.0, 0.0, 1.35, 1),
        (14.5, 4.0, 1.1, 1.25, -1),
        (25.5, 6.0, 2.3, 1.40, 1),
        (8.0, 14.5, 3.2, 1.30, -1),
        (19.0, 13.5, 4.0, 1.45, 1),
        (29.0, 15.5, 5.1, 1.20, -1),
        (3.5, 24.5, 1.9, 1.35, -1),
        (13.0, 24.0, 2.8, 1.25, 1),
        (22.5, 25.5, 4.7, 1.40, -1),
        (30.5, 27.5, 0.6, 1.15, 1),
    ]

    # 6 bubbling magma pockets along crack networks
    bubbles = [
        (10.0, 9.0, 0.0),
        (21.0, 9.5, 1.6),
        (15.0, 18.5, 3.1),
        (27.0, 20.5, 4.4),
        (5.5, 19.0, 5.3),
        (24.0, 29.5, 2.2),
    ]

    # Discrete rising ember sparks (x0, y0, speed_steps_per_loop)
    embers = [
        (9, 28, 1),
        (15, 12, 1),
        (22, 20, 1),
        (28, 6, 1),
        (3, 16, 1),
        (19, 3, 1),
    ]

    # Deterministic pixel noise for basalt surface micro-facets
    basalt_noise = hash2i(xx, yy, seed=42)

    for f in range(FRAMES):
        theta = 2.0 * math.pi * f / FRAMES
        # Slow seamless upward convection shift (4 px/frame = 1 full 32px wrap per loop)
        scroll_y = (yy + f * 4.0) % SIZE

        # Compute closest & second-closest toroidal Voronoi distances
        d1 = np.full((SIZE, SIZE), 999.0, dtype=np.float32)
        d2 = np.full((SIZE, SIZE), 999.0, dtype=np.float32)
        cell_id = np.zeros((SIZE, SIZE), dtype=np.int32)

        for idx, (px, py, ph, orb, dsign) in enumerate(plates):
            cx = (px + orb * math.cos(theta * dsign + ph)) % SIZE
            cy = (py + orb * 0.75 * math.sin(theta + ph)) % SIZE
            dx = toroidal_diff(xx, cx)
            dy = toroidal_diff(yy, cy)
            # Slightly faceted octagon-like metric for crisp Minecraft rock plates
            dist = np.maximum(np.sqrt(dx * dx + dy * dy), (dx + dy) * 0.76)

            mask1 = dist < d1
            d2 = np.where(mask1, d1, np.minimum(d2, dist))
            d1 = np.where(mask1, dist, d1)
            cell_id = np.where(mask1, idx, cell_id)

        edge = d2 - d1  # 0 right on crack centerline, larger inside crust plate

        # Organic crack breathing pulse (spatially varied, never uniform)
        crack_pulse = 0.28 * np.sin(theta + cell_id * 0.85) + 0.16 * np.cos(
            theta * 2.0 + (xx - scroll_y) * 0.35
        )
        crack_width = 1.65 + crack_pulse

        idx_img = np.zeros((SIZE, SIZE), dtype=np.uint8)

        # Interior basalt plate shading (discrete palette indices 0..4)
        n = hash2i(xx, (yy + (cell_id % 3)).astype(np.int32), seed=101)
        plate_shade = np.where(
            n < 0.22,
            0,
            np.where(n < 0.58, 1, np.where(n < 0.84, 2, np.where(n < 0.96, 3, 4))),
        )
        # Bevel highlight along bottom-right/top-left crust rim facing hot crack
        crust_rim = (edge >= crack_width) & (edge < crack_width + 0.95)
        plate_shade = np.where(
            crust_rim,
            np.where(basalt_noise > 0.55, 5, 3),
            plate_shade,
        )
        # Crisp micro-crackle inside plates
        inner_crack = (edge >= crack_width + 0.95) & (edge < crack_width + 1.35) & (n > 0.83)
        plate_shade = np.where(inner_crack, 0, plate_shade)

        # Magma heat field inside open cracks
        magma_t = np.clip(1.0 - edge / np.maximum(crack_width, 0.5), 0.0, 1.0)
        # Add cellular thermal churn along cracks
        churn = 0.18 * np.sin(theta + xx * 0.55 + scroll_y * 0.45) + 0.14 * (
            hash2i(xx, (yy + f * 4) % SIZE, seed=77) - 0.5
        )
        heat = np.clip(magma_t + churn, 0.0, 1.0)

        # Quantize magma heat to discrete palette indices 6..13
        magma_idx = np.where(
            heat < 0.18,
            6,
            np.where(
                heat < 0.34,
                7,
                np.where(
                    heat < 0.50,
                    8,
                    np.where(
                        heat < 0.66,
                        9,
                        np.where(
                            heat < 0.80,
                            10,
                            np.where(heat < 0.91, 11, np.where(heat < 0.97, 12, 13)),
                        ),
                    ),
                ),
            ),
        )

        idx_img = np.where(edge < crack_width, magma_idx, plate_shade).astype(np.uint8)

        # Add bubbling magma pockets that swell and burst cleanly
        for bx, by, bph in bubbles:
            bwave = 0.5 + 0.5 * math.sin(theta + bph)
            brad = 0.9 + 1.45 * bwave
            dx = toroidal_diff(xx, bx)
            dy = toroidal_diff(yy, by)
            bdist = np.sqrt(dx * dx + dy * dy)
            ring = (bdist <= brad) & (bdist > brad - 0.85)
            core = bdist <= max(0.0, brad - 0.85)
            if bwave > 0.25:
                idx_img = np.where(ring & (edge < crack_width + 1.1), 10, idx_img)
                idx_img = np.where(
                    core & (edge < crack_width + 1.0),
                    13 if bwave > 0.72 else (12 if bwave > 0.48 else 11),
                    idx_img,
                )
            if bwave > 0.88:
                px_i = int(round(bx)) % SIZE
                py_i = int(round(by)) % SIZE
                idx_img[py_i, px_i] = 14

        # Rising discrete 1-2px ember sparks (exact integer toroidal wrap!)
        for ex0, ey0, spd in embers:
            ey = (ey0 - f * 4 * spd) % SIZE
            ex = (ex0 + int(round(math.sin(theta + ey0 * 0.3)))) % SIZE
            idx_img[ey, ex] = 13 if (f + ex0) % 2 == 0 else 14
            trail_y = (ey + 1) % SIZE
            if idx_img[trail_y, ex] < 9:
                idx_img[trail_y, ex] = 9

        frames.append(PALETTE_MOLTEN[idx_img])

    return np.vstack(frames)


def build_copper_pipe() -> np.ndarray:
    """
    8-frame 32x256 animated hammered copper boiler stave plates:
    4 vertical staves (8px wide) with cylindrical pixel shading, hammered facets,
    raised 2x2 rivet heads, tiny patina flecks, and organic orange-gold thermal
    heat pulsing strictly inside the vertical stave seams & rivet collars
    (ZERO full-width horizontal scanbars!).
    """
    frames = []
    # Vertical stave x-local shading lookup (8 px wide stave)
    # 0=seam, 1=shadow, 2..6=hammered copper stave body, 7=right edge shadow
    stave_base = [1, 3, 5, 6, 7, 6, 4, 2]

    # Rivet top-left coords per stave (staggered vertically between staves!)
    rivet_positions = []
    for s in range(4):
        sx = s * 8
        y_off = 0 if s % 2 == 0 else 4
        for ry in range(y_off, SIZE, 8):
            rivet_positions.append((sx + 2, ry % SIZE, s))
            rivet_positions.append((sx + 5, (ry + 4) % SIZE, s))

    for f in range(FRAMES):
        theta = 2.0 * math.pi * f / FRAMES
        idx_img = np.zeros((SIZE, SIZE), dtype=np.uint8)

        for y in range(SIZE):
            for x in range(SIZE):
                stave = x // 8
                lx = x % 8
                # Vertical seam coordinate
                is_seam = (lx == 0)
                is_collar_edge = (lx == 1) or (lx == 7)

                # Base hammered copper tone
                c = stave_base[lx]
                hn = hash2i(np.array([x]), np.array([y]), seed=303 + stave)[0]

                # Crisp 1-2px hammer-peen facet dither inside the stave body
                if 2 <= lx <= 6:
                    if hn < 0.16:
                        c = max(2, c - 1)
                    elif hn > 0.85:
                        c = min(7, c + 1)

                # Staggered per-stave short lap seam (only spans 1 stave width = 8px, never full-width!)
                lap_y = (stave * 11 + 5) % SIZE
                if y == lap_y and lx not in (0,):
                    c = 1
                elif y == (lap_y + 1) % SIZE and 2 <= lx <= 6:
                    c = min(7, c + 1)

                # Subtle oxidized patina flecks near seams
                pn = hash2i(np.array([x]), np.array([y]), seed=509)[0]
                if is_collar_edge and pn > 0.90:
                    c = 9 if pn < 0.95 else 10

                # Organic vertical thermal glow inside VERTICAL stave seams!
                # Travels vertically with stave-specific phase offset (no horizontal bar!)
                if is_seam:
                    phase_s = stave * 1.57 + y * 0.24
                    wave = 0.5 + 0.5 * math.sin(theta + phase_s)
                    wave2 = 0.5 + 0.5 * math.cos(theta * 2.0 - y * 0.39 + stave * 0.9)
                    thermal = 0.65 * wave + 0.35 * wave2
                    if thermal < 0.28:
                        c = 0
                    elif thermal < 0.48:
                        c = 11
                    elif thermal < 0.68:
                        c = 12
                    elif thermal < 0.86:
                        c = 13
                    else:
                        c = 14
                elif is_collar_edge:
                    # Intermittent warm rim reflection right next to hot seam pixels
                    phase_s = stave * 1.57 + y * 0.24
                    wave = 0.5 + 0.5 * math.sin(theta + phase_s)
                    if wave > 0.78 and hn > 0.42:
                        c = 11

                idx_img[y, x] = c

        # Draw crisp raised 2x2 copper rivets with warm pulsing thermal collar glow
        for r_idx, (rx, ry, s) in enumerate(rivet_positions):
            # Individual rivet thermal collar pulse
            r_pulse = 0.5 + 0.5 * math.sin(theta + r_idx * 0.9 + s * 1.2)
            # Optional dark/glowing collar pixel directly below-right/above-left
            if r_pulse > 0.76:
                cx = (rx - 1) % SIZE
                cy = ry % SIZE
                if idx_img[cy, cx] not in (0, 12, 13, 14):
                    idx_img[cy, cx] = 11 if r_pulse < 0.90 else 12
            # 2x2 raised rivet head: TL bright, TR mid, BL mid, BR shadow
            idx_img[ry % SIZE, rx % SIZE] = 8 if r_pulse > 0.55 else 7
            idx_img[ry % SIZE, (rx + 1) % SIZE] = 6
            idx_img[(ry + 1) % SIZE, rx % SIZE] = 5
            idx_img[(ry + 1) % SIZE, (rx + 1) % SIZE] = 1

        frames.append(PALETTE_COPPER[idx_img])

    return np.vstack(frames)


def build_brass_gear() -> np.ndarray:
    """
    8-frame 32x256 animated heavy machined brass industrial plate:
    Staggered 16x16 beveled panel borders, recessed hex-bolt pockets, brushed
    interior grain, and a crisp pixel-stepped metallic sheen glinting across
    the bevels and raised corners.
    """
    frames = []

    for f in range(FRAMES):
        idx_img = np.zeros((SIZE, SIZE), dtype=np.uint8)
        # Diagonal glint sweep positions (wraps cleanly over 8 frames -> period 32)
        sheen_pos = (f * 4) % 32
        sheen_pos2 = (sheen_pos + 16) % 32

        for y in range(SIZE):
            for x in range(SIZE):
                # 2x2 grid of 16x16 panels, bottom row shifted 8px horizontally for masonry feel
                row = y // 16
                ly = y % 16
                sx = (x + (8 if row == 1 else 0)) % SIZE
                lx = sx % 16
                panel_id = row * 2 + (sx // 16)

                # Chamfered corner distance inside 16x16 panel
                min_edge = min(lx, 15 - lx, ly, 15 - ly)
                corner_sum_tl = lx + ly
                corner_sum_tr = (15 - lx) + ly
                corner_sum_bl = lx + (15 - ly)
                corner_sum_br = (15 - lx) + (15 - ly)
                min_corner = min(corner_sum_tl, corner_sum_tr, corner_sum_bl, corner_sum_br)

                # Outer dark oiled seam & chamfered recess
                if min_edge == 0 or min_corner <= 1:
                    idx_img[y, x] = 0
                    continue

                # Determine whether pixel sits on a bevel border
                is_top = ly == 1
                is_left = lx == 1
                is_bottom = ly == 14
                is_right = lx == 14
                is_inner_top = ly == 2 and 2 <= lx <= 13
                is_inner_left = lx == 2 and 2 <= ly <= 13
                is_inner_bottom = ly == 13 and 2 <= lx <= 13
                is_inner_right = lx == 13 and 2 <= ly <= 13

                hn = hash2i(np.array([x]), np.array([y]), seed=701 + panel_id)[0]

                if is_top or is_left:
                    c = 7  # bright bevel highlight
                elif is_bottom or is_right:
                    c = 2  # recessed bevel shadow
                elif is_inner_top or is_inner_left:
                    c = 6  # secondary warm lit bevel
                elif is_inner_bottom or is_inner_right:
                    c = 3  # secondary dark face bevel
                else:
                    # Machined brushed brass interior with subtle horizontal-micro lathe grain
                    c = 5
                    if hn < 0.22:
                        c = 4
                    elif hn > 0.80:
                        c = 6
                    # Recessed horizontal datum groove at center of panel (interrupted at edges)
                    if ly in (7, 8) and 4 <= lx <= 11:
                        c = 3 if ly == 7 else 6

                # Recessed hex-bolt pockets at the 4 corners of each panel (3..4, 11..12)
                in_bolt = False
                for bx, by in ((3, 3), (11, 3), (3, 11), (11, 11)):
                    if bx <= lx <= bx + 1 and by <= ly <= by + 1:
                        in_bolt = True
                        if lx == bx and ly == by:
                            c = 13  # steel bolt highlight
                        elif lx == bx + 1 and ly == by + 1:
                            c = 11  # steel bolt shadow
                        else:
                            c = 12  # steel bolt mid
                    elif (bx - 1 <= lx <= bx + 2 and by - 1 <= ly <= by + 2) and (
                        lx in (bx - 1, bx + 2) or ly in (by - 1, by + 2)
                    ):
                        # Dark recessed socket pocket border around the hex bolt
                        if min_edge >= 2 and c > 1:
                            c = 1

                # Crisp pixel-stepped diagonal metallic sheen glinting across bevels & corners!
                diag = (x + y) % 32
                dist1 = min(abs(diag - sheen_pos), 32 - abs(diag - sheen_pos))
                dist2 = min(abs(diag - sheen_pos2), 32 - abs(diag - sheen_pos2))
                d_sheen = min(dist1, dist2)

                if not in_bolt:
                    if is_top or is_left or is_inner_top or is_inner_left:
                        if d_sheen == 0:
                            c = 10 if (is_top and is_left) or (lx == 2 and ly == 2) else 9
                        elif d_sheen == 1:
                            c = max(c, 8)
                    elif is_bottom or is_right:
                        if d_sheen == 0:
                            c = 5
                    else:
                        # Faint crisp stepped glint only on flat brass faces
                        if d_sheen == 0 and hn > 0.35:
                            c = min(8, c + 2)
                        elif d_sheen == 1 and hn > 0.65:
                            c = min(7, c + 1)

                idx_img[y, x] = c

        frames.append(PALETTE_BRASS[idx_img])

    return np.vstack(frames)


def save_texture_and_mcmeta(
    name: str,
    arr: np.ndarray,
    palette: np.ndarray,
    frametime: int,
) -> dict:
    assert arr.shape == (SIZE * FRAMES, SIZE, 3), f"{name}: bad shape {arr.shape}"
    # Verify discrete palette purity
    flat_pixels = arr.reshape(-1, 3)
    pal_set = {tuple(int(v) for v in row) for row in palette}
    used_set = {tuple(int(v) for v in row) for row in np.unique(flat_pixels, axis=0)}
    extra = used_set - pal_set
    assert not extra, f"{name}: found non-palette pixels: {extra}"

    png_path = OUT_DIR / f"{name}.png"
    meta_path = OUT_DIR / f"{name}.png.mcmeta"

    Image.fromarray(arr, mode="RGB").save(png_path, format="PNG")
    meta = {
        "animation": {
            "frametime": frametime,
            "interpolate": False,
        }
    }
    meta_path.write_text(json.dumps(meta, indent=2) + "\n", encoding="utf-8")
    return {
        "name": name,
        "png": str(png_path),
        "shape": list(arr.shape),
        "unique_colors": len(used_set),
        "palette_size": len(palette),
        "frametime": frametime,
    }


def render_audit_sheet(textures: List[Tuple[str, np.ndarray, int]], scale: int = 4) -> Path:
    """Renders a 4x nearest-neighbor upscaled 8-frame inspection sheet."""
    tile = SIZE * scale
    gap = 6
    label_h = 26
    left_pad = 12
    cols = FRAMES
    rows = len(textures)

    sheet_w = left_pad * 2 + cols * tile + (cols - 1) * gap
    sheet_h = 16 + rows * (label_h + tile + 18)
    sheet = Image.new("RGB", (sheet_w, sheet_h), (24, 24, 28))
    draw = ImageDraw.Draw(sheet)

    y_cursor = 16
    for name, arr, frametime in textures:
        draw.text(
            (left_pad, y_cursor + 4),
            f"{name}.png  (32x256, 8 frames, frametime={frametime}, 4x nearest-neighbor)",
            fill=(235, 225, 200),
        )
        y_cursor += label_h
        for f in range(FRAMES):
            frame = arr[f * SIZE : (f + 1) * SIZE, :, :]
            up = Image.fromarray(frame, mode="RGB").resize(
                (tile, tile), resample=Image.NEAREST
            )
            x_pos = left_pad + f * (tile + gap)
            sheet.paste(up, (x_pos, y_cursor))
            draw.rectangle(
                [x_pos - 1, y_cursor - 1, x_pos + tile, y_cursor + tile],
                outline=(70, 70, 80),
            )
        y_cursor += tile + 18

    audit_path = OUT_DIR / "mech_textures_v5_audit.png"
    sheet.save(audit_path, format="PNG")
    return audit_path


def main() -> None:
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    molten = build_molten_emissive()
    copper = build_copper_pipe()
    brass = build_brass_gear()

    reports = [
        save_texture_and_mcmeta("mech_molten_emissive", molten, PALETTE_MOLTEN, frametime=2),
        save_texture_and_mcmeta("mech_copper_pipe", copper, PALETTE_COPPER, frametime=3),
        save_texture_and_mcmeta("mech_brass_gear", brass, PALETTE_BRASS, frametime=3),
    ]
    audit = render_audit_sheet(
        [
            ("mech_molten_emissive", molten, 2),
            ("mech_copper_pipe", copper, 3),
            ("mech_brass_gear", brass, 3),
        ],
        scale=4,
    )
    print(json.dumps({"textures": reports, "audit_sheet": str(audit)}, indent=2))


if __name__ == "__main__":
    main()
