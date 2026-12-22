#!/usr/bin/env python3
"""
gen_magic_textures_v5.py
Generates 3 crisp, zero-blur, seamless 32x256 (8 frames of 32x32) animated
pixel-art textures + .png.mcmeta files for Magic V5 ("Astral Obsidian Cathedral Evolved"):
  1. magic_runic_glow.png   (frametime: 2)
  2. magic_astral_crystal.png (frametime: 3)
  3. magic_carved_slate.png (frametime: 4)

Also writes a 4x nearest-neighbor audit sheet (magic_v5_textures_audit.png)
and verifies discrete palette size (<= 16 colors per texture) and seam continuity.
"""

from __future__ import annotations

import json
import math
import os
from pathlib import Path
from typing import Dict, List, Sequence, Tuple

import numpy as np
from PIL import Image, ImageDraw

FRAME_SIZE = 32
NUM_FRAMES = 8
SHEET_H = FRAME_SIZE * NUM_FRAMES  # 256


def hex_to_rgba(h: str, a: int = 255) -> Tuple[int, int, int, int]:
    h = h.lstrip("#")
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), a)


def make_palette(hex_list: Sequence[str]) -> np.ndarray:
    arr = np.array([hex_to_rgba(h) for h in hex_list], dtype=np.uint8)
    assert len(arr) <= 16, f"Palette exceeds 16 colors: {len(arr)}"
    return arr


def save_mcmeta(path: Path, frametime: int, interpolate: bool = False) -> None:
    meta = {
        "animation": {
            "interpolate": interpolate,
            "frametime": frametime,
            "frames": list(range(NUM_FRAMES)),
        }
    }
    path.write_text(json.dumps(meta, indent=2) + "\n", encoding="utf-8")


def save_sheet(
    out_dir: Path,
    name: str,
    frames_idx: List[np.ndarray],
    palette: np.ndarray,
    frametime: int,
) -> Path:
    assert len(frames_idx) == NUM_FRAMES
    sheet = np.zeros((SHEET_H, FRAME_SIZE, 4), dtype=np.uint8)
    for i, f in enumerate(frames_idx):
        assert f.shape == (FRAME_SIZE, FRAME_SIZE)
        sheet[i * FRAME_SIZE : (i + 1) * FRAME_SIZE, :, :] = palette[f]
    png_path = out_dir / f"{name}.png"
    Image.fromarray(sheet, mode="RGBA").save(png_path, format="PNG")
    save_mcmeta(out_dir / f"{name}.png.mcmeta", frametime=frametime, interpolate=False)
    return png_path


# ---------------------------------------------------------------------------
# 1. magic_runic_glow (32x256, 8 frames, 14 colors, frametime=2)
# ---------------------------------------------------------------------------
RUNIC_PALETTE = make_palette([
    "#090714",  # 0: deepest obsidian recess
    "#120f24",  # 1: obsidian stone base
    "#1c1736",  # 2: obsidian mid bevel
    "#28214a",  # 3: slate-indigo ridge highlight
    "#3a2d6b",  # 4: arcane violet groove shadow
    "#573ea1",  # 5: violet glyph dim
    "#7c5ce0",  # 6: violet glyph bright
    "#143852",  # 7: cyan rune dormant
    "#195d80",  # 8: cyan rune waking
    "#1f8eb0",  # 9: cyan rune active
    "#34c9db",  # 10: cyan-ice bright
    "#75f0ff",  # 11: astral cyan core
    "#c2fbff",  # 12: ice-white flash
    "#ffffff",  # 13: pure astral white
])


def _build_runic_masks() -> Tuple[np.ndarray, np.ndarray, np.ndarray]:
    """
    Returns:
      base_stone: 32x32 uint8 indices (0..3) for carved obsidian tablet
      circuit_tier: 32x32 int8 (-1 if non-rune, 0..4 radial ignition tier from center outward)
      is_violet_accent: 32x32 bool mask for secondary violet arcane inlays
    """
    # Start with carved obsidian-indigo base & beveled border
    base = np.full((32, 32), 1, dtype=np.uint8)
    for y in range(32):
        for x in range(32):
            # Subtle symmetric ashlar framing & diagonal chamfers
            dx = min(x, 31 - x)
            dy = min(y, 31 - y)
            d_edge = min(dx, dy)
            if d_edge == 0:
                base[y, x] = 0
            elif d_edge == 1:
                base[y, x] = 2 if (x + y) % 2 == 0 else 3
            elif d_edge == 4:
                base[y, x] = 0
            elif d_edge == 5:
                base[y, x] = 2
            else:
                # Deterministic micro-carved symmetry
                h = ((x ^ (31 - x)) * 73 + (y ^ (31 - y)) * 41) & 15
                if h == 0:
                    base[y, x] = 0
                elif h == 1:
                    base[y, x] = 2

    # Build 16x16 quadrant symmetry, then mirror to 32x32
    tier_q = np.full((16, 16), -1, dtype=np.int8)
    violet_q = np.zeros((16, 16), dtype=bool)

    def put_q(qx: int, qy: int, t: int, vio: bool = False) -> None:
        if 0 <= qx < 16 and 0 <= qy < 16:
            tier_q[qy, qx] = t
            if vio:
                violet_q[qy, qx] = True

    # Coordinates are in top-left quadrant where center of 32x32 is between (15,15) and (16,16)
    # Distance from center measured as (cx, cy) = (15 - qx, 15 - qy)
    # Tier 0: Inner diamond eye (radius <= 2)
    for cy in range(4):
        for cx in range(4):
            md = cx + cy
            if md <= 2:
                put_q(15 - cx, 15 - cy, 0)
            elif md == 3:
                base[15 - cy, 15 - cx] = 0  # dark recess moat

    # Tier 1: Inner diamond frame & cardinal spokes (radius 4..6)
    for cy in range(16):
        for cx in range(16):
            md = cx + cy
            if md == 5:
                put_q(15 - cx, 15 - cy, 1)
            elif md == 6 and (cx == 0 or cy == 0 or cx == cy):
                put_q(15 - cx, 15 - cy, 1)
            # Cardinal arms extending outward
            if cx == 0 and 4 <= cy <= 11:
                put_q(15 - cx, 15 - cy, 1 if cy <= 7 else 2)
            if cy == 0 and 4 <= cx <= 11:
                put_q(15 - cx, 15 - cy, 1 if cx <= 7 else 2)
            # Diagonal arms
            if cx == cy and 4 <= cx <= 8:
                put_q(15 - cx, 15 - cy, 2)

    # Tier 2: Octagonal containment circuit (Chebyshev 7..8)
    for cy in range(16):
        for cx in range(16):
            md = cx + cy
            ch = max(cx, cy)
            if ch == 8 and min(cx, cy) <= 5:
                put_q(15 - cx, 15 - cy, 2)
            if md == 11 and 3 <= cx <= 8 and 3 <= cy <= 8:
                put_q(15 - cx, 15 - cy, 2)
            # Inner violet arc pips
            if md == 8 and min(cx, cy) >= 2 and cx != cy:
                if (cx + 1) % 2 == 0:
                    put_q(15 - cx, 15 - cy, 2, vio=True)

    # Tier 3: Outer diamond brackets & corner rune glyphs
    corner_glyph = [
        (13, 13), (12, 13), (11, 13), (13, 12), (13, 11),
        (12, 11), (11, 12), (10, 10), (9, 10), (10, 9),
    ]
    for qx, qy in corner_glyph:
        # qx, qy near top-left border -> convert from outer edge (0..5)
        cx, cy = 15 - qx, 15 - qy
        put_q(15 - cx, 15 - cy, 3)

    # Outer violet anchor runes on quadrant sides
    for ox, oy in [(2, 2), (3, 2), (2, 3), (4, 2), (2, 4), (5, 3), (3, 5)]:
        put_q(ox, oy, 3, vio=True)

    # Tier 4: Seamless border glyph chain (edge distance == 2..3)
    for i in range(16):
        if i in (0, 1, 2, 4, 6, 7, 9, 11, 13, 14):
            put_q(i, 2, 4)
            put_q(2, i, 4)
        if i in (5, 10, 15):
            put_q(i, 3, 4, vio=True)
            put_q(3, i, 4, vio=True)

    # Mirror quadrant to full 32x32
    tier = np.full((32, 32), -1, dtype=np.int8)
    violet = np.zeros((32, 32), dtype=bool)
    for y in range(16):
        for x in range(16):
            t = tier_q[y, x]
            v = violet_q[y, x]
            tier[y, x] = t
            tier[y, 31 - x] = t
            tier[31 - y, x] = t
            tier[31 - y, 31 - x] = t
            violet[y, x] = v
            violet[y, 31 - x] = v
            violet[31 - y, x] = v
            violet[31 - y, 31 - x] = v

    # Ensure outer-eye obsidian frame is crisp around the center diamond
    for y in range(32):
        for x in range(32):
            if tier[y, x] >= 0:
                continue
            # Darken stone directly adjacent to active rune circuits (carved channel)
            adj = False
            for dy, dx in ((-1, 0), (1, 0), (0, -1), (0, 1)):
                ny, nx = (y + dy) % 32, (x + dx) % 32
                if tier[ny, nx] >= 0:
                    adj = True
                    break
            if adj:
                base[y, x] = 0

    return base, tier, violet


def generate_runic_glow() -> List[np.ndarray]:
    base, tier, violet = _build_runic_masks()
    # Discrete energy wave propagating radially from tier 0 -> tier 4 across 8 frames
    # Wave center phase wraps cleanly mod 8
    frames: List[np.ndarray] = []
    for f in range(NUM_FRAMES):
        img = base.copy()
        phase = f  # 0..7
        for y in range(32):
            for x in range(32):
                t = int(tier[y, x])
                if t < 0:
                    continue
                # Wave peak travels outward: tier t peaks at frame ~t*1.2
                # Circular distance in 8-frame cycle
                diff = abs(((phase - t * 1.15) + 4.0) % 8.0 - 4.0)
                if violet[y, x]:
                    if diff < 0.75:
                        img[y, x] = 11  # brief cyan spark in violet accent
                    elif diff < 1.65:
                        img[y, x] = 6   # bright violet
                    elif diff < 2.65:
                        img[y, x] = 5   # dim violet
                    else:
                        img[y, x] = 4   # dark violet groove
                else:
                    if t == 0:
                        # Inner eye always glows bright, surges to pure white at frame 0 & 4
                        if diff < 0.9 or f == 0:
                            img[y, x] = 13
                        elif diff < 1.9:
                            img[y, x] = 12
                        else:
                            img[y, x] = 11
                    else:
                        if diff < 0.65:
                            img[y, x] = 13
                        elif diff < 1.25:
                            img[y, x] = 12
                        elif diff < 1.95:
                            img[y, x] = 11
                        elif diff < 2.65:
                            img[y, x] = 10
                        elif diff < 3.25:
                            img[y, x] = 9
                        else:
                            img[y, x] = 8 if (x + y + f) % 2 == 0 else 7
        frames.append(img)
    return frames


# ---------------------------------------------------------------------------
# 2. magic_astral_crystal (32x256, 8 frames, 14 colors, frametime=3)
# ---------------------------------------------------------------------------
CRYSTAL_PALETTE = make_palette([
    "#061b26",  # 0: deep abyssal fracture
    "#0b2e3d",  # 1: shadow facet dark
    "#104357",  # 2: shadow facet mid
    "#165c73",  # 3: deep teal facet
    "#1b798f",  # 4: teal body
    "#2399ab",  # 5: aquamarine mid
    "#32bcc4",  # 6: bright aqua facet
    "#5ce0de",  # 7: light cyan glint
    "#9bf7f0",  # 8: ice-aqua specular
    "#d4fffa",  # 9: near-white flash
    "#ffffff",  # 10: pure starlight sparkle
    "#1d345e",  # 11: deep astral indigo facet
    "#2c4e87",  # 12: sapphire-indigo mid
    "#4f75bd",  # 13: astral blue sheen
])


def _build_crystal_facets() -> Tuple[np.ndarray, np.ndarray, np.ndarray]:
    """
    Creates a razor-sharp seamless 32x32 diamond-cut crystal facet mosaic.
    Uses wrapped diamond Manhattan Voronoi cells (16px primary + half-shifted)
    split into triangular/kite facets by quadrant sign so every plane is crisp!
    Returns:
      facet_id: 32x32 int (0..N-1)
      base_shade: 32x32 uint8 (palette index)
      is_ridge: 32x32 bool (sharp 1px specular ridge / fracture bevel)
    """
    # Seamless tileable lattice of crystal centers in 32x32 torus
    centers = [
        (0, 0), (16, 0), (0, 16), (16, 16),
        (8, 8), (24, 8), (8, 24), (24, 24),
    ]
    facet_id = np.zeros((32, 32), dtype=np.int32)
    base_shade = np.zeros((32, 32), dtype=np.uint8)
    is_ridge = np.zeros((32, 32), dtype=bool)

    for y in range(32):
        for x in range(32):
            best_d = 999
            second_d = 999
            best_i = 0
            best_dx = 0
            best_dy = 0
            for idx, (cx, cy) in enumerate(centers):
                dx = x - cx
                dy = y - cy
                if dx > 16:
                    dx -= 32
                elif dx < -16:
                    dx += 32
                if dy > 16:
                    dy -= 32
                elif dy < -16:
                    dy += 32
                # Slightly anisotropic diamond metric for sharp gem cuts
                d = abs(dx) + abs(dy)
                if d < best_d:
                    second_d = best_d
                    best_d = d
                    best_i = idx
                    best_dx = dx
                    best_dy = dy
                elif d < second_d:
                    second_d = d

            # Split each diamond into 4 crisp triangular facets + inner crown table
            if best_d <= 2:
                sub = 4  # central flat table facet
            elif abs(best_dx) >= abs(best_dy):
                sub = 0 if best_dx >= 0 else 2
            else:
                sub = 1 if best_dy >= 0 else 3

            fid = best_i * 5 + sub
            facet_id[y, x] = fid

            # Sharp ridge/bevel on boundaries between diamonds or between sub-facets
            if second_d - best_d <= 0 or (best_d == 2) or (best_d > 2 and abs(abs(best_dx) - abs(best_dy)) == 0):
                is_ridge[y, x] = True

            # Directional light from top-left (-1, -1) gives authentic 3D cut planes
            if sub == 4:
                base_shade[y, x] = 6 if (best_i % 2 == 0) else 7
            elif sub == 2:  # left-facing lit
                base_shade[y, x] = 5 if (best_i % 3 != 0) else 6
            elif sub == 3:  # top-facing lit
                base_shade[y, x] = 6 if (best_i % 2 == 0) else 13
            elif sub == 0:  # right-facing mid/shadow
                base_shade[y, x] = 3 if (best_i % 2 == 0) else 12
            else:  # bottom-facing deep shadow
                base_shade[y, x] = 2 if (best_i % 2 == 0) else 11

    return facet_id, base_shade, is_ridge


def generate_astral_crystal() -> List[np.ndarray]:
    facet_id, base_shade, is_ridge = _build_crystal_facets()
    unique_facets = np.unique(facet_id)

    # Deterministic glint phase per facet so facets twinkle individually (no scrolling bar!)
    facet_phase: Dict[int, int] = {}
    for fid in unique_facets:
        facet_phase[int(fid)] = (int(fid) * 5 + 3) % NUM_FRAMES

    # Pre-placed crisp 1px / cross starlight vertices (diamond tips)
    sparkle_pts = [
        (0, 0, 0), (16, 16, 4), (8, 8, 2), (24, 24, 6),
        (24, 8, 1), (8, 24, 5), (16, 0, 3), (0, 16, 7),
        (12, 4, 2), (28, 20, 6), (4, 20, 0), (20, 12, 4),
    ]

    frames: List[np.ndarray] = []
    for f in range(NUM_FRAMES):
        img = base_shade.copy()
        for y in range(32):
            for x in range(32):
                fid = int(facet_id[y, x])
                ph = facet_phase[fid]
                dist = min((f - ph) % NUM_FRAMES, (ph - f) % NUM_FRAMES)

                if is_ridge[y, x]:
                    # Ridges stay razor-sharp: dark fracture on shaded sides, ice highlight on lit
                    if img[y, x] in (2, 11, 3):
                        img[y, x] = 1 if dist > 1 else 4
                    else:
                        img[y, x] = 8 if dist == 0 else (7 if dist == 1 else 5)
                    # Deepest corners get abyssal fracture outline
                    if (x + y) % 8 == 0 and (x % 8 == 0 or y % 8 == 0):
                        img[y, x] = 0
                else:
                    # Discrete planar step-up when facet catches the astral light
                    if dist == 0:
                        if img[y, x] in (11, 12, 13):
                            img[y, x] = 8
                        else:
                            img[y, x] = min(9, int(img[y, x]) + 3)
                    elif dist == 1:
                        if img[y, x] in (11, 12):
                            img[y, x] = 13
                        else:
                            img[y, x] = min(8, int(img[y, x]) + 1)

        # Overlay crisp 1px & tiny 5px starlight cross-sparkles
        for sx, sy, sp in sparkle_pts:
            sd = min((f - sp) % NUM_FRAMES, (sp - f) % NUM_FRAMES)
            if sd == 0:
                img[sy % 32, sx % 32] = 10
                for dy, dx in ((-1, 0), (1, 0), (0, -1), (0, 1)):
                    img[(sy + dy) % 32, (sx + dx) % 32] = 9
            elif sd == 1:
                img[sy % 32, sx % 32] = 9

        frames.append(img)
    return frames


# ---------------------------------------------------------------------------
# 3. magic_carved_slate (32x256, 8 frames, 15 colors, frametime=4)
# ---------------------------------------------------------------------------
SLATE_PALETTE = make_palette([
    "#0d0b1a",  # 0: deep mortar groove
    "#151226",  # 1: dark slate shadow bevel
    "#1c1833",  # 2: slate base dark
    "#252040",  # 3: slate ashlar main
    "#2f2950",  # 4: slate mid tone
    "#3a3361",  # 5: slate light grain
    "#473f73",  # 6: slate top-left highlight bevel
    "#574e87",  # 7: crisp edge chip highlight
    "#312459",  # 8: dormant violet mana vein
    "#4b3491",  # 9: waking violet mana vein
    "#6d4cc9",  # 10: bright violet mana vein
    "#1f496e",  # 11: deep cyan-slate rune groove
    "#287ca3",  # 12: breathing cyan mana mortar
    "#42b8d9",  # 13: bright cyan mana spark
    "#8aeaff",  # 14: peak astral mortar glint
])


def _build_slate_bricks() -> Tuple[np.ndarray, np.ndarray, np.ndarray]:
    """
    Seamless 32x32 running-bond carved slate ashlar masonry:
      - 4 horizontal courses, each 8px tall (y % 8 == 0 is horizontal mortar).
      - Alternating brick widths/offsets per course for authentic cathedral masonry.
      - Selected mortar seams and subtle carved horizontal rune-channels carry
        breathing arcane violet-cyan mana.
    """
    stone = np.full((32, 32), 3, dtype=np.uint8)
    mana_tier = np.full((32, 32), -1, dtype=np.int8)   # -1 = none, 0..3 = breathing wave phase
    is_cyan_vein = np.zeros((32, 32), dtype=bool)

    course_joints = [
        [0, 16],       # course 0: 2 wide bricks
        [8, 24],       # course 1: staggered
        [4, 20],       # course 2: offset
        [12, 28],      # course 3: offset
    ]

    for y in range(32):
        c = y // 8
        ry = y % 8
        joints = course_joints[c]
        for x in range(32):
            # Determine which brick we are inside
            brick_idx = 0
            for j in joints:
                if x >= j:
                    brick_idx += 1
            brick_idx %= len(joints)

            # Distance to nearest vertical joint in this course
            d_left = min((x - j) % 32 for j in joints)
            d_right = min((j - x) % 32 for j in joints)

            if ry == 0 or d_left == 0:
                # Mortar joint
                stone[y, x] = 0
                # Select fine mana rune-grooves (NOT every mortar seam, keeping it refined like V3!)
                if c in (0, 2) and ry == 0:
                    mana_tier[y, x] = (x // 8) % 4
                    is_cyan_vein[y, x] = (c == 0 and 6 <= x <= 14) or (c == 2 and 18 <= x <= 26)
                elif d_left == 0 and c in (1, 3) and 1 <= ry <= 6:
                    mana_tier[y, x] = (c + brick_idx) % 4
                    is_cyan_vein[y, x] = (c == 1 and x == 8) or (c == 3 and x == 28)
            else:
                # Base shade varies slightly per brick
                b_tone = 3 if (c + brick_idx) % 2 == 0 else 2
                if (c * 3 + brick_idx) % 5 == 0:
                    b_tone = 4
                stone[y, x] = b_tone

                # Deterministic pixel-art stone grain / chiseling (zero blur)
                h = (x * 37 + y * 91 + c * 17 + brick_idx * 53) & 31
                if h == 0:
                    stone[y, x] = max(1, b_tone - 1)
                elif h == 1:
                    stone[y, x] = min(5, b_tone + 1)
                elif h == 2 and ry in (3, 4, 5):
                    stone[y, x] = min(5, b_tone + 1)

                # Crisp 1px top-left highlight & bottom-right shadow bevels
                if ry == 1:
                    stone[y, x] = 6 if d_left > 1 and h > 3 else 7 if d_left == 1 else 5
                elif ry == 7:
                    stone[y, x] = 1
                if d_left == 1 and 2 <= ry <= 6:
                    stone[y, x] = 5 if ry < 5 else 4
                elif d_right == 1 and 2 <= ry <= 6:
                    stone[y, x] = 1

    # Carve 2 subtle horizontal Gothic slate rune-inlays across brick faces
    rune_carvings = [
        # (y, x_start, x_end, cyan?, phase)
        (4, 3, 12, False, 1),
        (4, 20, 29, True, 2),
        (20, 8, 16, True, 0),
        (20, 23, 28, False, 3),
    ]
    for ry, xs, xe, cyan, ph in rune_carvings:
        for x in range(xs, xe + 1):
            if (x - xs) % 2 == 0 or (x in (xs, xe)):
                stone[ry, x] = 0
                mana_tier[ry, x] = ph
                is_cyan_vein[ry, x] = cyan

    return stone, mana_tier, is_cyan_vein


def generate_carved_slate() -> List[np.ndarray]:
    stone, mana_tier, is_cyan_vein = _build_slate_bricks()
    frames: List[np.ndarray] = []
    for f in range(NUM_FRAMES):
        img = stone.copy()
        # Smooth breathing sine wave mapped to discrete palette steps across 8 frames
        for y in range(32):
            for x in range(32):
                mt = int(mana_tier[y, x])
                if mt < 0:
                    continue
                wave = 0.5 + 0.5 * math.sin(2.0 * math.pi * (f / NUM_FRAMES - mt * 0.25))
                if is_cyan_vein[y, x]:
                    if wave > 0.88:
                        img[y, x] = 14
                    elif wave > 0.68:
                        img[y, x] = 13
                    elif wave > 0.42:
                        img[y, x] = 12
                    elif wave > 0.20:
                        img[y, x] = 11
                    else:
                        img[y, x] = 8
                else:
                    if wave > 0.82:
                        img[y, x] = 10
                    elif wave > 0.52:
                        img[y, x] = 9
                    elif wave > 0.24:
                        img[y, x] = 8
                    else:
                        img[y, x] = 0
        frames.append(img)
    return frames


def check_seamless(frame: np.ndarray, name: str) -> None:
    """Reports basic edge wrap continuity stats."""
    lr_diff = float(np.mean(np.abs(frame[:, 0].astype(float) - frame[:, -1].astype(float))))
    tb_diff = float(np.mean(np.abs(frame[0, :].astype(float) - frame[-1, :].astype(float))))
    print(f"  [seam] {name}: L/R mean idx diff={lr_diff:.2f}, T/B mean idx diff={tb_diff:.2f}")


def render_audit_sheet(
    out_dir: Path,
    sheets: List[Tuple[str, List[np.ndarray], np.ndarray]],
    scale: int = 4,
) -> Path:
    """Renders a 4x nearest-neighbor upscaled 8-frame audit PNG + 3x3 tiled preview."""
    fs = FRAME_SIZE * scale  # 128
    pad = 8
    label_w = 190
    row_h = fs + 24
    width = label_w + NUM_FRAMES * (fs + pad) + pad + fs * 2  # include 2x2 seamless tile preview
    height = len(sheets) * row_h + 44

    canvas = Image.new("RGBA", (width, height), (14, 14, 22, 255))
    draw = ImageDraw.Draw(canvas)
    draw.text(
        (12, 12),
        "MAGIC V5 TEXTURES AUDIT (4x Nearest-Neighbor | 8 Frames of 32x32 | Right: 2x2 Seamless Tile Frame 0)",
        fill=(220, 235, 255, 255),
    )

    for r, (name, frames, pal) in enumerate(sheets):
        y0 = 40 + r * row_h
        n_colors = len(pal)
        draw.text((12, y0 + 40), f"{name}\n32x256 (8x 32x32)\n{n_colors} colors | 0 blur", fill=(180, 210, 240, 255))

        for fi, fidx in enumerate(frames):
            x0 = label_w + fi * (fs + pad)
            rgba = pal[fidx]
            tile = Image.fromarray(rgba, mode="RGBA").resize((fs, fs), Image.Resampling.NEAREST)
            canvas.paste(tile, (x0, y0))
            draw.rectangle([x0 - 1, y0 - 1, x0 + fs, y0 + fs], outline=(70, 70, 100, 255))
            draw.text((x0 + 4, y0 + fs + 4), f"F{fi}", fill=(160, 170, 200, 255))

        # 2x2 seamless tile preview of frame 0 at 2x scale
        tx0 = label_w + NUM_FRAMES * (fs + pad) + pad
        rgba0 = pal[frames[0]]
        tiled = np.tile(rgba0, (2, 2, 1))
        tile_img = Image.fromarray(tiled, mode="RGBA").resize((fs, fs), Image.Resampling.NEAREST)
        canvas.paste(tile_img, (tx0, y0))
        draw.rectangle([tx0 - 1, y0 - 1, tx0 + fs, y0 + fs], outline=(110, 200, 220, 255))
        draw.text((tx0 + 4, y0 + fs + 4), "2x2 Tile (F0)", fill=(140, 220, 240, 255))

    audit_path = out_dir / "magic_v5_textures_audit.png"
    canvas.save(audit_path, format="PNG")
    return audit_path


def main() -> None:
    out_dir = Path(__file__).resolve().parent / "magic_v5_textures"
    out_dir.mkdir(parents=True, exist_ok=True)

    runic_frames = generate_runic_glow()
    crystal_frames = generate_astral_crystal()
    slate_frames = generate_carved_slate()

    specs = [
        ("magic_runic_glow", runic_frames, RUNIC_PALETTE, 2),
        ("magic_astral_crystal", crystal_frames, CRYSTAL_PALETTE, 3),
        ("magic_carved_slate", slate_frames, SLATE_PALETTE, 4),
    ]

    for name, frames, pal, ft in specs:
        png_path = save_sheet(out_dir, name, frames, pal, ft)
        check_seamless(frames[0], name)
        # Verify discrete unique colors
        im = np.array(Image.open(png_path))
        uniq = np.unique(im.reshape(-1, 4), axis=0)
        print(f"  [saved] {png_path.name} ({im.shape[1]}x{im.shape[0]}), unique_colors={len(uniq)}, frametime={ft}")

    audit_path = render_audit_sheet(
        out_dir,
        [(n, f, p) for n, f, p, _ in specs],
        scale=4,
    )
    print(f"  [audit] {audit_path}")


if __name__ == "__main__":
    main()
