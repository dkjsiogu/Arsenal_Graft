#!/usr/bin/env python3
"""
magic_v5_parts.py
High-precision articulated celestial & arcane sub-assemblies for Magic V5
("Astral Obsidian Cathedral Evolved", Minecraft 1.21.1 NeoForge).

Preserves 100% of commit 7c65123f7 Magic V3's 6-part Gothic cathedral (7,588 quads)
and adds:
  - Static Gothic micro-architectural details onto `cathedral_pb`:
      * 8 carved obsidian-and-gold reliquary gargoyle/buttress corbels (R=5.25, z_bl=2.55)
      * 8 stepped runic keystone clasps on lancet arch crowns (R=4.05, z_bl=8.45)
      * 8 under-plinth obsidian chain-anchor brackets (R=5.45, z_bl=-0.12)
  - 7 high-precision animated PartBuilder objects (ao_mode="self"):
      1. magic_nave_gimbal_outer   (parent=None,                    pivot=(0, 0, 5.85))
      2. magic_nave_gimbal_inner   (parent=magic_nave_gimbal_outer, pivot=(0, 0, 5.85))
      3. magic_singularity_prism   (parent=magic_nave_gimbal_inner, pivot=(0, 0, 5.85))
      4. magic_dais_compass        (parent=None,                    pivot=(0, 0, 3.24))
      5. magic_crown_astrolabe     (parent=None,                    pivot=(0, 0, 10.65))
      6. magic_orbit_reliquaries   (parent=None,                    pivot=(0, 0, 5.75))
      7. magic_keel_pendulum       (parent=None,                    pivot=(0, 0, -0.85))

Coordinate system: Blender Z-up (x_bl, y_bl, z_bl), 1.0 unit = 1 MC block.
"""

from __future__ import annotations

import math
from typing import Any, Dict, List, Optional, Sequence, Tuple

Vec3 = Tuple[float, float, float]


# ---------------------------------------------------------------------------
# Small rotation & vector helpers (pure Python, zero Blender dependency)
# ---------------------------------------------------------------------------
def _rot_euler_xyz(v: Vec3, euler: Vec3) -> Vec3:
    """Applies intrinsic XYZ Euler rotation (radians) to a 3D vector."""
    x, y, z = v
    rx, ry, rz = euler
    if rx:
        cx, sx = math.cos(rx), math.sin(rx)
        y, z = y * cx - z * sx, y * sx + z * cx
    if ry:
        cy, sy = math.cos(ry), math.sin(ry)
        x, z = x * cy + z * sy, -x * sy + z * cy
    if rz:
        cz, sz = math.cos(rz), math.sin(rz)
        x, y = x * cz - y * sz, x * sz + y * cz
    return (x, y, z)


def _add(a: Vec3, b: Vec3) -> Vec3:
    return (a[0] + b[0], a[1] + b[1], a[2] + b[2])


def _make_part(
    kit: Any,
    name: str,
    pivot: Vec3,
    parent: Optional[str] = None,
    ao_mode: str = "self",
    anim: Optional[List[Dict[str, Any]]] = None,
) -> Any:
    """Constructs a PartBuilder cleanly and attaches rig metadata."""
    pb = kit.PartBuilder(name, pivot=pivot, parent=parent, ao_mode=ao_mode)
    if anim is not None:
        if hasattr(pb, "set_anim"):
            pb.set_anim(anim)
        else:
            pb.anim = anim
    return pb


def _mat(mats: Dict[str, Any], key: str) -> Any:
    """Looks up material object or falls back to the exact string name."""
    return mats.get(key, key) if isinstance(mats, dict) else key


# ---------------------------------------------------------------------------
# Static micro-architectural detailing on preserved V3 cathedral_pb
# ---------------------------------------------------------------------------
def _add_cathedral_micro_details(pb: Any, mats: Dict[str, Any]) -> None:
    obs = _mat(mats, "magic_obsidian_stone")
    slate = _mat(mats, "magic_carved_slate")
    gold = _mat(mats, "magic_arcane_gold")
    rune = _mat(mats, "magic_runic_glow")
    crys = _mat(mats, "magic_astral_crystal")

    for k in range(8):
        ang = k * (math.pi / 4.0)
        ca, sa = math.cos(ang), math.sin(ang)

        def radial_pos(r: float, z: float, tang: float = 0.0) -> Vec3:
            return (r * ca - tang * sa, r * sa + tang * ca, z)

        # 1) Carved obsidian-and-gold reliquary gargoyle/buttress corbels (R=5.25, z_bl=2.55)
        pb.add_box(radial_pos(5.16, 2.55), (0.46, 0.34, 0.28), obs, rot_euler=(0.0, 0.0, ang), chamfer=0.0)
        pb.add_box(radial_pos(5.30, 2.40), (0.34, 0.26, 0.20), slate, rot_euler=(0.0, 0.22, ang), chamfer=0.0)
        pb.add_box(radial_pos(5.38, 2.66), (0.42, 0.38, 0.10), slate, rot_euler=(0.0, 0.0, ang), chamfer=0.0)
        # Restrained gold collar strap
        pb.add_box(radial_pos(5.26, 2.55), (0.08, 0.38, 0.31), gold, rot_euler=(0.0, 0.0, ang), chamfer=0.0)
        # Small glowing rune inset on each flank
        for s in (-1.0, 1.0):
            pb.add_box(radial_pos(5.20, 2.55, s * 0.18), (0.18, 0.04, 0.12), rune, rot_euler=(0.0, 0.0, ang))
        # Forward-angled astral fang crystal protruding outward from the corbel brow
        pb.add_faceted_crystal(
            radial_pos(5.36, 2.54),
            (0.92 * ca, 0.92 * sa, 0.36),
            length=0.44,
            radius=0.09,
            facets=6,
            mat=crys,
            double_ended=False,
            mid_ratio=0.28,
        )

        # 2) Stepped runic keystone clasps on the 8 lancet arch crowns (R=4.05, z_bl=8.45)
        ang_l = ang + (math.pi / 8.0)
        cl, sl = math.cos(ang_l), math.sin(ang_l)

        def lancet_pos(r: float, z: float, tang: float = 0.0) -> Vec3:
            return (r * cl - tang * sl, r * sl + tang * cl, z)

        pb.add_box(lancet_pos(4.05, 8.45), (0.36, 0.42, 0.44), obs, rot_euler=(0.0, 0.0, ang_l), chamfer=0.0)
        pb.add_box(lancet_pos(4.05, 8.69), (0.28, 0.32, 0.14), slate, rot_euler=(0.0, 0.0, ang_l), chamfer=0.0)
        pb.add_box(lancet_pos(4.05, 8.21), (0.24, 0.28, 0.14), slate, rot_euler=(0.0, 0.0, ang_l), chamfer=0.0)
        # Recessed glowing cyan rune core faces (outward & inward)
        for dr in (-0.19, 0.19):
            pb.add_box(lancet_pos(4.05 + dr, 8.45), (0.04, 0.20, 0.24), rune, rot_euler=(0.0, 0.0, ang_l))
        # Twin thin gold clasp pins
        for s in (-1.0, 1.0):
            pb.add_box(lancet_pos(4.05, 8.45, s * 0.21), (0.40, 0.06, 0.10), gold, rot_euler=(0.0, 0.0, ang_l))
        # Small top finial shard
        pb.add_faceted_crystal(
            lancet_pos(4.05, 8.74),
            (0.0, 0.0, 1.0),
            length=0.34,
            radius=0.075,
            facets=6,
            mat=crys,
            double_ended=False,
        )

        # 3) Under-plinth obsidian chain-anchor brackets (R=5.45, z_bl=-0.12)
        pb.add_box(radial_pos(5.45, -0.02), (0.42, 0.34, 0.24), obs, rot_euler=(0.0, 0.0, ang), chamfer=0.0)
        pb.add_box(radial_pos(5.45, -0.22), (0.30, 0.26, 0.22), slate, rot_euler=(0.0, 0.0, ang), chamfer=0.0)
        # U-shaped chain anchor loop legs
        for s in (-1.0, 1.0):
            pb.add_box(radial_pos(5.45, -0.44, s * 0.12), (0.10, 0.08, 0.28), obs, rot_euler=(0.0, 0.0, ang))
        pb.add_box(radial_pos(5.45, -0.58), (0.12, 0.32, 0.08), obs, rot_euler=(0.0, 0.0, ang))
        pb.add_box(radial_pos(5.60, -0.22), (0.05, 0.12, 0.12), rune, rot_euler=(0.0, 0.0, ang))


# ---------------------------------------------------------------------------
# 1. magic_nave_gimbal_outer (pivot=(0,0,5.85), clears piers R>=3.35)
# ---------------------------------------------------------------------------
def _build_nave_gimbal_outer(kit: Any, mats: Dict[str, Any]) -> Any:
    obs = _mat(mats, "magic_obsidian_stone")
    slate = _mat(mats, "magic_carved_slate")
    gold = _mat(mats, "magic_arcane_gold")
    rune = _mat(mats, "magic_runic_glow")
    crys = _mat(mats, "magic_astral_crystal")

    pivot = (0.0, 0.0, 5.85)
    tilt = (math.radians(24.0), 0.0, 0.0)
    anim = [
        {"type": "spin", "axis": [0.0, 0.0, 1.0], "speed": 22.0},
        {"type": "sway", "axis": [1.0, 0.0, 0.0], "amp": 8.0, "freq": 0.18},
    ]
    pb = _make_part(kit, "magic_nave_gimbal_outer", pivot=pivot, parent=None, ao_mode="self", anim=anim)

    # Primary carved-slate octagonal armillary ring (R=2.32, radial_w=0.22 -> R_outer=2.43)
    pb.add_octagonal_ring(pivot, radius=2.32, radial_w=0.22, height=0.20, segs=12, mat=slate, chamfer=0.03, rot_euler=tilt)
    # Upper & lower beveled obsidian retaining flanges
    for dz in (-0.115, 0.115):
        off = _rot_euler_xyz((0.0, 0.0, dz), tilt)
        pb.add_octagonal_ring(
            _add(pivot, off), radius=2.32, radial_w=0.16, height=0.07, segs=12, mat=obs, chamfer=0.0, rot_euler=tilt
        )
    # Glowing runic equator inlay (slightly proud on outer & inner rim)
    pb.add_octagonal_ring(pivot, radius=2.445, radial_w=0.03, height=0.08, segs=12, mat=rune, chamfer=0.0, rot_euler=tilt)
    pb.add_octagonal_ring(pivot, radius=2.195, radial_w=0.03, height=0.08, segs=12, mat=rune, chamfer=0.0, rot_euler=tilt)

    # 8 vernier clasps (obsidian housing + restrained gold accent strip)
    for k in range(8):
        ang = k * (math.pi / 4.0)
        ca, sa = math.cos(ang), math.sin(ang)
        local_p = (2.32 * ca, 2.32 * sa, 0.0)
        wp = _add(pivot, _rot_euler_xyz(local_p, tilt))
        pb.add_box(wp, (0.30, 0.14, 0.34), obs, rot_euler=(tilt[0], tilt[1], ang), chamfer=0.0)
        pb.add_box(wp, (0.32, 0.05, 0.36), gold, rot_euler=(tilt[0], tilt[1], ang), chamfer=0.0)

    # 4 cardinal astral pointer crystals (pointing inward & slightly outward tip <= 2.60)
    for k in range(4):
        ang = k * (math.pi / 2.0)
        ca, sa = math.cos(ang), math.sin(ang)
        local_base = (2.40 * ca, 2.40 * sa, 0.0)
        local_dir = (ca, sa, 0.0)
        wp = _add(pivot, _rot_euler_xyz(local_base, tilt))
        wd = _rot_euler_xyz(local_dir, tilt)
        pb.add_faceted_crystal(wp, wd, length=0.22, radius=0.085, facets=6, mat=crys, double_ended=False)
        # Matching inner pointer prong
        local_in = (2.18 * ca, 2.18 * sa, 0.0)
        wi = _add(pivot, _rot_euler_xyz(local_in, tilt))
        wdi = _rot_euler_xyz((-ca, -sa, 0.0), tilt)
        pb.add_faceted_crystal(wi, wdi, length=0.28, radius=0.075, facets=6, mat=crys, double_ended=False)

    return pb


# ---------------------------------------------------------------------------
# 2. magic_nave_gimbal_inner (parent=outer, pivot=(0,0,5.85))
# ---------------------------------------------------------------------------
def _build_nave_gimbal_inner(kit: Any, mats: Dict[str, Any]) -> Any:
    obs = _mat(mats, "magic_obsidian_stone")
    slate = _mat(mats, "magic_carved_slate")
    gold = _mat(mats, "magic_arcane_gold")
    rune = _mat(mats, "magic_runic_glow")
    crys = _mat(mats, "magic_astral_crystal")

    pivot = (0.0, 0.0, 5.85)
    tilt = (math.radians(90.0), math.radians(18.0), 0.0)
    anim = [
        {"type": "spin", "axis": [1.0, 0.25, 0.0], "speed": -36.0},
    ]
    pb = _make_part(
        kit,
        "magic_nave_gimbal_inner",
        pivot=pivot,
        parent="magic_nave_gimbal_outer",
        ao_mode="self",
        anim=anim,
    )

    # Nested orthogonal inner ring (R=1.68)
    pb.add_octagonal_ring(pivot, radius=1.68, radial_w=0.18, height=0.18, segs=12, mat=slate, chamfer=0.025, rot_euler=tilt)
    for dz in (-0.10, 0.10):
        off = _rot_euler_xyz((0.0, 0.0, dz), tilt)
        pb.add_octagonal_ring(
            _add(pivot, off), radius=1.68, radial_w=0.12, height=0.055, segs=12, mat=obs, chamfer=0.0, rot_euler=tilt
        )
    # Thin runic glow & subtle gold rim bands
    pb.add_octagonal_ring(pivot, radius=1.78, radial_w=0.028, height=0.075, segs=12, mat=rune, chamfer=0.0, rot_euler=tilt)
    pb.add_octagonal_ring(pivot, radius=1.58, radial_w=0.025, height=0.065, segs=12, mat=obs, chamfer=0.0, rot_euler=tilt)

    # 8 inward-pointing faceted astral tuning prongs reaching R=1.62 -> R=1.06
    for k in range(8):
        ang = k * (math.pi / 4.0)
        ca, sa = math.cos(ang), math.sin(ang)
        local_sock = (1.60 * ca, 1.60 * sa, 0.0)
        ws = _add(pivot, _rot_euler_xyz(local_sock, tilt))
        pb.add_box(ws, (0.14, 0.14, 0.18), obs, rot_euler=(tilt[0], tilt[1], ang), chamfer=0.0)

        local_base = (1.56 * ca, 1.56 * sa, 0.0)
        wb = _add(pivot, _rot_euler_xyz(local_base, tilt))
        wd = _rot_euler_xyz((-ca, -sa, 0.0), tilt)
        pb.add_faceted_crystal(
            wb,
            wd,
            length=0.50 if k % 2 == 0 else 0.36,
            radius=0.075 if k % 2 == 0 else 0.06,
            facets=6,
            mat=crys,
            double_ended=False,
        )

    return pb


# ---------------------------------------------------------------------------
# 3. magic_singularity_prism (parent=inner, pivot=(0,0,5.85))
# ---------------------------------------------------------------------------
def _build_singularity_prism(kit: Any, mats: Dict[str, Any]) -> Any:
    obs = _mat(mats, "magic_obsidian_stone")
    slate = _mat(mats, "magic_carved_slate")
    gold = _mat(mats, "magic_arcane_gold")
    rune = _mat(mats, "magic_runic_glow")
    crys = _mat(mats, "magic_astral_crystal")

    pivot = (0.0, 0.0, 5.85)
    anim = [
        {"type": "spin", "axis": [0.0, 0.0, 1.0], "speed": 54.0},
        {"type": "pulse", "scale_bl": [0.07, 0.07, 0.09], "freq": 0.45},
        {"type": "glow", "min": 0.80, "max": 1.28, "freq": 0.45},
    ]
    pb = _make_part(
        kit,
        "magic_singularity_prism",
        pivot=pivot,
        parent="magic_nave_gimbal_inner",
        ao_mode="self",
        anim=anim,
    )

    # Central double-ended astral diamond singularity core (height=1.95, R=0.56)
    pb.add_faceted_crystal(
        (0.0, 0.0, 5.85 - 0.975),
        (0.0, 0.0, 1.0),
        length=1.95,
        radius=0.54,
        facets=8,
        mat=crys,
        double_ended=True,
        mid_ratio=0.50,
    )
    # Glowing runic equatorial belt ring hugging the prism core
    pb.add_octagonal_ring(pivot, radius=0.58, radial_w=0.06, height=0.14, segs=8, mat=rune, chamfer=0.015)

    # 4 floating obsidian-gold containment claws around the singularity core (R <= 0.72)
    for k in range(4):
        ang = k * (math.pi / 2.0) + math.pi / 4.0
        ca, sa = math.cos(ang), math.sin(ang)
        pts = [
            (0.42 * ca, 0.42 * sa, 5.85 - 0.82),
            (0.68 * ca, 0.68 * sa, 5.85 - 0.42),
            (0.72 * ca, 0.72 * sa, 5.85),
            (0.68 * ca, 0.68 * sa, 5.85 + 0.42),
            (0.42 * ca, 0.42 * sa, 5.85 + 0.82),
        ]
        radii = [0.055, 0.08, 0.095, 0.08, 0.055]
        pb.add_segmented_rib(pts, radii, sides=6, mat=obs)
        # Central claw knuckle & gold trim collar
        pb.add_box((0.72 * ca, 0.72 * sa, 5.85), (0.14, 0.14, 0.16), slate, rot_euler=(0.0, 0.0, ang), chamfer=0.02)
        pb.add_box((0.74 * ca, 0.74 * sa, 5.85), (0.15, 0.05, 0.18), gold, rot_euler=(0.0, 0.0, ang))
        # Tiny side shard crystal hovering between claws
        ang_s = ang + math.pi / 4.0
        cs, ss = math.cos(ang_s), math.sin(ang_s)
        pb.add_faceted_crystal(
            (0.62 * cs, 0.62 * ss, 5.85 - 0.24),
            (0.0, 0.0, 1.0),
            length=0.48,
            radius=0.08,
            facets=6,
            mat=crys,
            double_ended=True,
            mid_ratio=0.50,
        )

    return pb


# ---------------------------------------------------------------------------
# 4. magic_dais_compass (R=1.55..2.55, z_bl=3.21..3.36)
# ---------------------------------------------------------------------------
def _build_dais_compass(kit: Any, mats: Dict[str, Any]) -> Any:
    obs = _mat(mats, "magic_obsidian_stone")
    slate = _mat(mats, "magic_carved_slate")
    gold = _mat(mats, "magic_arcane_gold")
    rune = _mat(mats, "magic_runic_glow")
    crys = _mat(mats, "magic_astral_crystal")

    pivot = (0.0, 0.0, 3.24)
    anim = [
        {"type": "spin", "axis": [0.0, 0.0, 1.0], "speed": -14.0},
    ]
    pb = _make_part(kit, "magic_dais_compass", pivot=pivot, parent=None, ao_mode="self", anim=anim)

    # Outer toothed astrolabe gear-ring (R=1.55..2.55, z_bl=3.21..3.33)
    pb.add_precision_gear(
        center=(0.0, 0.0, 3.27),
        r_inner=1.58,
        r_outer=2.40,
        thickness=0.11,
        teeth=16,
        tooth_depth=0.14,
        spokes=8,
        spoke_w=0.14,
        hub_r=0.48,
        rim_mat=obs,
        tooth_mat=slate,
        spoke_mat=slate,
        hub_mat=obs,
    )
    # Recessed glowing runic track ring inlaid inside the gear rim
    pb.add_octagonal_ring((0.0, 0.0, 3.31), radius=2.02, radial_w=0.14, height=0.05, segs=16, mat=rune, chamfer=0.0)
    # Inner stepped slate collar ring
    pb.add_octagonal_ring((0.0, 0.0, 3.30), radius=1.58, radial_w=0.12, height=0.09, segs=16, mat=slate, chamfer=0.0)

    # 16-point recessed star-compass blades (8 major + 8 minor)
    for k in range(16):
        ang = k * (math.pi / 8.0)
        ca, sa = math.cos(ang), math.sin(ang)
        is_major = (k % 2 == 0)
        r_mid = 1.98 if is_major else 1.84
        length = 0.72 if is_major else 0.42
        width = 0.14 if is_major else 0.09
        mat_blade = rune if is_major else gold
        pb.add_box((r_mid * ca, r_mid * sa, 3.34), (length, width, 0.04), mat_blade, rot_euler=(0.0, 0.0, ang), chamfer=0.0)
        if is_major:
            pb.add_polygonal_cylinder(
                (2.38 * ca, 2.38 * sa, 3.35),
                r_bot=0.065,
                r_top=0.025,
                height=0.08,
                sides=6,
                mat=crys,
            )

    return pb


# ---------------------------------------------------------------------------
# 5. magic_crown_astrolabe (pivot=(0,0,10.65), clears spires R>=3.30)
# ---------------------------------------------------------------------------
def _build_crown_astrolabe(kit: Any, mats: Dict[str, Any]) -> Any:
    obs = _mat(mats, "magic_obsidian_stone")
    slate = _mat(mats, "magic_carved_slate")
    gold = _mat(mats, "magic_arcane_gold")
    rune = _mat(mats, "magic_runic_glow")
    crys = _mat(mats, "magic_astral_crystal")

    pivot = (0.0, 0.0, 10.65)
    anim = [
        {"type": "spin", "axis": [0.0, 0.0, 1.0], "speed": -18.0},
        {"type": "bob", "axis": [0.0, 0.0, 1.0], "amp": 0.14, "freq": 0.28},
    ]
    pb = _make_part(kit, "magic_crown_astrolabe", pivot=pivot, parent=None, ao_mode="self", anim=anim)

    # Lower & upper twin halo rings (R=2.35, outer edge <= 2.55)
    pb.add_octagonal_ring((0.0, 0.0, 10.50), radius=2.35, radial_w=0.28, height=0.22, segs=12, mat=obs, chamfer=0.03)
    pb.add_octagonal_ring((0.0, 0.0, 10.80), radius=2.35, radial_w=0.22, height=0.16, segs=12, mat=slate, chamfer=0.0)
    # Recessed glowing runic band between halo rings
    pb.add_octagonal_ring((0.0, 0.0, 10.65), radius=2.38, radial_w=0.18, height=0.12, segs=12, mat=rune, chamfer=0.0)
    # Subtle outer bevel ring of arcane gold
    pb.add_octagonal_ring((0.0, 0.0, 10.65), radius=2.50, radial_w=0.04, height=0.06, segs=12, mat=slate, chamfer=0.0)

    # 8 radial Gothic arch struts converging on the central star-finial hub
    for k in range(8):
        ang = k * (math.pi / 4.0)
        ca, sa = math.cos(ang), math.sin(ang)
        pts = [
            (2.26 * ca, 2.26 * sa, 10.65),
            (1.62 * ca, 1.62 * sa, 11.18),
            (0.95 * ca, 0.95 * sa, 11.42),
            (0.42 * ca, 0.42 * sa, 11.35),
        ]
        pb.add_segmented_rib(pts, [0.09, 0.075, 0.065, 0.055], sides=6, mat=slate)

        # Miniature turret socket + vertical double-ended astral spire crystal on halo
        pb.add_polygonal_cylinder((2.35 * ca, 2.35 * sa, 10.95), 0.22, 0.16, 0.28, 8, obs)
        pb.add_polygonal_cylinder((2.35 * ca, 2.35 * sa, 11.11), 0.17, 0.17, 0.05, 8, gold)
        pb.add_faceted_crystal(
            (2.35 * ca, 2.35 * sa, 10.12),
            (0.0, 0.0, 1.0),
            length=1.96,
            radius=0.15,
            facets=6,
            mat=crys,
            double_ended=True,
            mid_ratio=0.52,
        )

    # Central floating apex star-finial hub & spire (up to z_bl = 12.78)
    pb.add_polygonal_cylinder((0.0, 0.0, 11.28), 0.46, 0.34, 0.34, 8, obs)
    pb.add_octagonal_ring((0.0, 0.0, 11.35), radius=0.46, radial_w=0.06, height=0.10, segs=8, mat=rune, chamfer=0.0)
    pb.add_faceted_crystal(
        (0.0, 0.0, 10.48),
        (0.0, 0.0, 1.0),
        length=2.30,
        radius=0.28,
        facets=8,
        mat=crys,
        double_ended=True,
        mid_ratio=0.40,
    )

    return pb


# ---------------------------------------------------------------------------
# 6. magic_orbit_reliquaries (8 floating shrines at R=6.05, outside R<=5.22)
# ---------------------------------------------------------------------------
def _build_orbit_reliquaries(kit: Any, mats: Dict[str, Any]) -> Any:
    obs = _mat(mats, "magic_obsidian_stone")
    slate = _mat(mats, "magic_carved_slate")
    gold = _mat(mats, "magic_arcane_gold")
    rune = _mat(mats, "magic_runic_glow")
    crys = _mat(mats, "magic_astral_crystal")

    pivot = (0.0, 0.0, 5.75)
    anim = [
        {"type": "spin", "axis": [0.0, 0.0, 1.0], "speed": 11.0},
        {"type": "bob", "axis": [0.0, 0.0, 1.0], "amp": 0.22, "freq": 0.32},
    ]
    pb = _make_part(kit, "magic_orbit_reliquaries", pivot=pivot, parent=None, ao_mode="self", anim=anim)

    orbit_r = 6.05
    for k in range(8):
        ang = k * (math.pi / 4.0) + (math.pi / 8.0)
        ca, sa = math.cos(ang), math.sin(ang)
        z_off = 0.28 if k % 2 == 0 else -0.28
        zc = 5.75 + z_off

        def pos(dr: float, dt: float, dz: float) -> Vec3:
            r = orbit_r + dr
            return (r * ca - dt * sa, r * sa + dt * ca, zc + dz)

        # Stepped obsidian monolith frame / grimoire shrine
        pb.add_box(pos(0.0, 0.0, 0.0), (0.34, 0.72, 1.38), obs, rot_euler=(0.0, 0.0, ang), chamfer=0.04)
        # Carved slate inner border recess
        pb.add_box(pos(0.0, 0.0, 0.0), (0.38, 0.56, 1.12), slate, rot_euler=(0.0, 0.0, ang), chamfer=0.0)
        # Glowing runic tablet faces front & back
        for dr in (-0.20, 0.20):
            pb.add_box(pos(dr, 0.0, 0.0), (0.04, 0.42, 0.92), rune, rot_euler=(0.0, 0.0, ang))
        # Flanking side pillar colonnettes
        for dt in (-0.40, 0.40):
            pb.add_polygonal_cylinder(pos(0.0, dt, 0.0), 0.09, 0.09, 1.32, 6, slate)
            # Restrained gold corner clasps top & bottom
            for dz in (-0.64, 0.64):
                pb.add_box(pos(0.0, dt, dz), (0.24, 0.16, 0.10), gold if dz > 0 else obs, rot_euler=(0.0, 0.0, ang), chamfer=0.0)
        # Stepped Gothic pediment cap & base pedestal
        pb.add_box(pos(0.0, 0.0, 0.76), (0.38, 0.62, 0.18), slate, rot_euler=(0.0, 0.0, ang), chamfer=0.0)
        pb.add_box(pos(0.0, 0.0, -0.76), (0.38, 0.62, 0.18), slate, rot_euler=(0.0, 0.0, ang), chamfer=0.0)
        # Top & bottom faceted astral crystal finials
        pb.add_faceted_crystal(pos(0.0, 0.0, 0.84), (0.0, 0.0, 1.0), length=0.62, radius=0.14, facets=6, mat=crys, double_ended=False)
        pb.add_faceted_crystal(pos(0.0, 0.0, -0.84), (0.0, 0.0, -1.0), length=0.58, radius=0.13, facets=6, mat=crys, double_ended=False)

    return pb


# ---------------------------------------------------------------------------
# 7. magic_keel_pendulum (z_bl in [-1.98, -0.35] static -> >= -2.10 with bob)
# ---------------------------------------------------------------------------
def _build_keel_pendulum(kit: Any, mats: Dict[str, Any]) -> Any:
    obs = _mat(mats, "magic_obsidian_stone")
    slate = _mat(mats, "magic_carved_slate")
    gold = _mat(mats, "magic_arcane_gold")
    rune = _mat(mats, "magic_runic_glow")
    crys = _mat(mats, "magic_astral_crystal")

    pivot = (0.0, 0.0, -0.85)
    anim = [
        {"type": "spin", "axis": [0.0, 0.0, 1.0], "speed": 16.0},
        {"type": "bob", "axis": [0.0, 0.0, 1.0], "amp": 0.12, "freq": 0.36},
        {"type": "glow", "min": 0.76, "max": 1.24, "freq": 0.36},
    ]
    pb = _make_part(kit, "magic_keel_pendulum", pivot=pivot, parent=None, ao_mode="self", anim=anim)

    # Upper octagonal reliquary crown ring beneath V3 crystal keel
    pb.add_octagonal_ring((0.0, 0.0, -0.50), radius=1.22, radial_w=0.22, height=0.20, segs=12, mat=obs, chamfer=0.03)
    pb.add_octagonal_ring((0.0, 0.0, -0.68), radius=0.98, radial_w=0.16, height=0.16, segs=12, mat=slate, chamfer=0.0)
    pb.add_octagonal_ring((0.0, 0.0, -0.58), radius=1.18, radial_w=0.05, height=0.08, segs=12, mat=rune, chamfer=0.0)

    # 8 hanging lantern cage ribs cradling the nadir crystal
    for k in range(8):
        ang = k * (math.pi / 4.0)
        ca, sa = math.cos(ang), math.sin(ang)
        pts = [
            (1.22 * ca, 1.22 * sa, -0.52),
            (1.10 * ca, 1.10 * sa, -0.96),
            (0.76 * ca, 0.76 * sa, -1.36),
            (0.32 * ca, 0.32 * sa, -1.56),
        ]
        pb.add_segmented_rib(pts, [0.075, 0.065, 0.055, 0.045], sides=6, mat=obs if k % 2 == 0 else slate)
        # Small outer fin/collar accent on cardinal ribs
        if k % 2 == 0:
            pb.add_box((1.24 * ca, 1.24 * sa, -0.52), (0.14, 0.08, 0.24), gold, rot_euler=(0.0, 0.0, ang), chamfer=0.0)

    # Lower gold collar ring holding the nadir astral crystal
    pb.add_octagonal_ring((0.0, 0.0, -1.06), radius=0.66, radial_w=0.08, height=0.08, segs=8, mat=gold, chamfer=0.0)

    # Faceted astral nadir crystal (tip at z_bl = -1.98; with bob amp=0.12 -> min -2.10 >= -2.15!)
    pb.add_faceted_crystal(
        (0.0, 0.0, -0.56),
        (0.0, 0.0, -1.0),
        length=1.42,
        radius=0.38,
        facets=8,
        mat=crys,
        double_ended=True,
        mid_ratio=0.36,
    )

    return pb


# ---------------------------------------------------------------------------
# Public entrypoint
# ---------------------------------------------------------------------------
def build_magic_v5_addons(kit: Any, mats: Dict[str, Any], cathedral_pb: Any) -> List[Any]:
    """
    Enhances preserved V3 `cathedral_pb` with crisp Gothic micro-architectural
    corbels, keystones, and anchor brackets, and returns 7 high-precision animated
    `PartBuilder` objects for Magic V5.
    """
    _add_cathedral_micro_details(cathedral_pb, mats)

    parts = [
        _build_nave_gimbal_outer(kit, mats),
        _build_nave_gimbal_inner(kit, mats),
        _build_singularity_prism(kit, mats),
        _build_dais_compass(kit, mats),
        _build_crown_astrolabe(kit, mats),
        _build_orbit_reliquaries(kit, mats),
        _build_keel_pendulum(kit, mats),
    ]
    return parts
