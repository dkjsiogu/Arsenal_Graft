#!/usr/bin/env python3
"""
Mechanical V5 ("Industrial Forge Citadel Evolved") Add-On Rig Builder.

Bolts high-precision, flat-shaded, multi-part articulated kinetic machinery
onto the preserved commit 7c65123f7 Mechanical V3 structural citadel chassis.

Coordinate convention:
  Blender Z-up (x_bl, y_bl, z_bl), 1.0 unit = 1 Minecraft block.
  Conversion to Minecraft Y-up: (x_mc, y_mc, z_mc) = (x_bl, z_bl, -y_bl).
  All geometry calls use world Blender Z-up coordinates; PartBuilder shifts
  vertices relative to pivot_bl when build_object() is called.
"""

from __future__ import annotations

import math
from typing import Any, List, Sequence, Tuple

MAT_HULL = "mech_hull_dark"
MAT_IRON = "mech_cast_iron"
MAT_STEEL = "mech_steel_rib"
MAT_BRASS = "mech_brass_gear"
MAT_COPPER = "mech_copper_pipe"
MAT_MOLTEN = "mech_molten_emissive"

HALF_PI = math.pi * 0.5


def _add_bolt_ring(
    pb: Any,
    center: Tuple[float, float, float],
    radius: float,
    count: int,
    bolt_size: float,
    bolt_depth: float,
    mat: str,
    axis: str = "x",
    angle_offset: float = 0.0,
) -> None:
    """Adds a crisp ring of hex-like chamfered bolt heads around an axis."""
    cx, cy, cz = center
    for i in range(count):
        ang = angle_offset + 2.0 * math.pi * i / count
        ca, sa = math.cos(ang), math.sin(ang)
        if axis == "x":
            pos = (cx, cy + radius * ca, cz + radius * sa)
            rot = (0.0, HALF_PI, 0.0)
        elif axis == "y":
            pos = (cx + radius * ca, cy, cz + radius * sa)
            rot = (HALF_PI, 0.0, 0.0)
        else:
            pos = (cx + radius * ca, cy + radius * sa, cz)
            rot = (0.0, 0.0, ang)
        pb.add_polygonal_cylinder(
            pos,
            bolt_size,
            bolt_size * 0.88,
            bolt_depth,
            4,
            mat,
            rot_euler=rot,
        )


def _add_flange_pipe(
    pb: Any,
    points: Sequence[Tuple[float, float, float]],
    radius: float,
    sides: int = 6,
    flange_indices: Sequence[int] = (),
) -> None:
    """Adds a segmented copper steam pipe with bolted steel/brass flanges."""
    radii = [radius] * len(points)
    pb.add_segmented_rib(list(points), radii, sides, MAT_COPPER)
    for idx in flange_indices:
        if 0 <= idx < len(points):
            px, py, pz = points[idx]
            if idx + 1 < len(points):
                nx, ny, nz = points[idx + 1]
                dx, dy, dz = nx - px, ny - py, nz - pz
            else:
                px0, py0, pz0 = points[idx - 1]
                dx, dy, dz = px - px0, py - py0, pz - pz0
            if abs(dx) >= abs(dy) and abs(dx) >= abs(dz):
                rot = (0.0, HALF_PI, 0.0)
            elif abs(dy) >= abs(dx) and abs(dy) >= abs(dz):
                rot = (HALF_PI, 0.0, 0.0)
            else:
                rot = (0.0, 0.0, 0.0)
            pb.add_octagonal_ring(
                (px, py, pz),
                radius + 0.08,
                0.10,
                0.14,
                8,
                MAT_BRASS,
                chamfer=0.0,
                rot_euler=rot,
            )


def _add_pressure_gauge(
    pb: Any,
    center: Tuple[float, float, float],
    facing_y: int = -1,
    radius: float = 0.26,
) -> None:
    """Mounts a crisp brass-bezel industrial pressure gauge facing +/-Y."""
    cx, cy, cz = center
    rot_y = (HALF_PI, 0.0, 0.0)
    # Brass bezel housing ring
    pb.add_octagonal_ring(
        (cx, cy, cz),
        radius,
        0.055,
        0.10,
        8,
        MAT_BRASS,
        chamfer=0.0,
        rot_euler=rot_y,
    )
    # Recessed dark dial backing
    pb.add_polygonal_cylinder(
        (cx, cy - facing_y * 0.02, cz),
        radius * 0.78,
        radius * 0.78,
        0.06,
        6,
        MAT_HULL,
        rot_euler=rot_y,
    )
    # Glowing indicator pin & needle
    pb.add_box(
        (cx + 0.05, cy + facing_y * 0.04, cz + 0.04),
        (0.14, 0.03, 0.035),
        MAT_MOLTEN,
        rot_euler=(0.0, 0.65, 0.0),
    )


def _populate_chassis_upgrades(chassis_pb: Any) -> None:
    """
    Adds crisp bolted industrial detail upgrades directly onto V3's preserved
    static chassis_pb:
      - Flanged copper steam manifolds bridging all 4 Boiler drums into Governor_deck
      - Riveted bearing pillow-blocks for the planetary drive & pinion axles
      - Pressure gauge bezels on boiler/furnace faces
      - 8 bolted crucible rim clamps gripping the octagonal slag bowl
    """
    # 1. Four flanged copper steam manifolds: Boiler tops (|x|≈3.8, |y|≈3.2) -> Governor_deck
    for sx in (-1, 1):
        for sy in (-1, 1):
            pts = [
                (sx * 3.78, sy * 3.22, 8.20),
                (sx * 3.78, sy * 3.22, 8.85),
                (sx * 3.40, sy * 2.75, 9.05),
                (sx * 2.65, sy * 2.05, 9.05),
                (sx * 2.35, sy * 1.75, 8.65),
            ]
            _add_flange_pipe(chassis_pb, pts, radius=0.19, sides=6, flange_indices=(0, 2, 4))

            # Auxiliary copper pressure gauge on boiler outer shoulder
            _add_pressure_gauge(
                chassis_pb,
                (sx * 3.78, sy * 4.56, 6.25),
                facing_y=sy,
                radius=0.28,
            )

    # 2. Riveted bearing pillow-blocks at x_bl=±4.45, y_bl=0, z_bl=5.20 (main planetary axles)
    for sx in (-1, 1):
        bx = sx * 4.42
        # Heavy cast-iron pedestal housing
        chassis_pb.add_box(
            (bx, 0.0, 5.20),
            (0.46, 0.92, 0.96),
            MAT_IRON,
            chamfer=0.04,
        )
        # Bearing journal collar ring
        chassis_pb.add_octagonal_ring(
            (sx * 4.56, 0.0, 5.20),
            0.46,
            0.14,
            0.28,
            8,
            MAT_STEEL,
            chamfer=0.0,
            rot_euler=(0.0, HALF_PI, 0.0),
        )
        _add_bolt_ring(
            chassis_pb,
            (sx * 4.62, 0.0, 5.20),
            0.46,
            4,
            0.04,
            0.18,
            MAT_BRASS,
            axis="x",
        )
        # Upper pinion bearing bracket at x_bl=±4.35, y_bl=1.38, z_bl=6.65
        chassis_pb.add_box(
            (sx * 4.34, 1.38, 6.65),
            (0.42, 0.56, 0.58),
            MAT_IRON,
            chamfer=0.0,
        )
        chassis_pb.add_octagonal_ring(
            (sx * 4.48, 1.38, 6.65),
            0.28,
            0.10,
            0.20,
            8,
            MAT_STEEL,
            chamfer=0.0,
            rot_euler=(0.0, HALF_PI, 0.0),
        )
        # Diagonal gusset strut tying main pillow-block to upper pinion bracket
        chassis_pb.add_segmented_rib(
            [(sx * 4.38, 0.25, 5.55), (sx * 4.34, 1.15, 6.45)],
            [0.14, 0.12],
            6,
            MAT_STEEL,
        )

    # 3. Furnace brow pressure gauges flanking the open front/rear maw
    for sy in (-1, 1):
        for sx in (-1, 1):
            _add_pressure_gauge(
                chassis_pb,
                (sx * 2.95, sy * 3.80, 5.65),
                facing_y=sy,
                radius=0.25,
            )

    # 4. Eight bolted crucible rim clamps around the octagonal slag bowl (z_bl≈1.35)
    for i in range(8):
        ang = math.pi * 0.125 + i * math.pi * 0.25
        r_clamp = 2.46
        cx = r_clamp * math.cos(ang)
        cy = r_clamp * math.sin(ang)
        chassis_pb.add_box(
            (cx, cy, 1.32),
            (0.42, 0.34, 0.52),
            MAT_IRON,
            rot_euler=(0.0, 0.0, ang),
            chamfer=0.0,
        )
        chassis_pb.add_box(
            (cx * 0.94, cy * 0.94, 1.54),
            (0.32, 0.26, 0.16),
            MAT_STEEL,
            rot_euler=(0.0, 0.0, ang),
            chamfer=0.0,
        )
        chassis_pb.add_polygonal_cylinder(
            (cx * 1.04, cy * 1.04, 1.56),
            0.065,
            0.058,
            0.14,
            4,
            MAT_BRASS,
        )


def _build_planetary_assembly(
    kit: Any,
    mats: Sequence[str],
    side: int,
) -> Any:
    """
    Compound 20-tooth brass sun/ring gear (R=1.72), steel spider carrier,
    4 bolted planetary sub-gears, and protruding hex axle nut occupying V3's
    exact Planetary_drive_{side} bay.
    """
    name = "mech_planetary_left" if side < 0 else "mech_planetary_right"
    px = side * 4.65
    pb = kit.PartBuilder(
        name,
        list(mats),
        pivot_bl=(px, 0.0, 5.20),
        anims=[
            {
                "kind": "spin",
                "axis_bl": [1, 0, 0],
                "speed": -36.0 * side,  # left=-(-36)=+36, right=-36
                "phase": 0.0 if side < 0 else 9.0,
            }
        ],
        ao_mode="self",
        tile_size=2.2,
    )
    rot_x = (0.0, HALF_PI, 0.0)

    # Outer main 20-tooth brass ring gear (R_outer=1.72)
    pb.add_precision_gear(
        center=(side * 4.78, 0.0, 5.20),
        r_inner=1.18,
        r_outer=1.72,
        thickness=0.38,
        teeth=20,
        tooth_depth=0.18,
        spokes=6,
        spoke_w=0.18,
        hub_r=0.44,
        rim_mat=MAT_BRASS,
        tooth_mat=MAT_BRASS,
        spoke_mat=MAT_STEEL,
        hub_mat=MAT_IRON,
        rot_euler=rot_x,
    )

    # Inner stepped counter-flange iron ring
    pb.add_octagonal_ring(
        (side * 4.58, 0.0, 5.20),
        1.16,
        0.18,
        0.22,
        8,
        MAT_IRON,
        chamfer=0.0,
        rot_euler=rot_x,
    )

    # Steel spider carrier frame (X-shaped cross arms holding 4 planetary sub-gears)
    for k in range(4):
        ang = math.pi * 0.25 + k * HALF_PI
        cy = 0.88 * math.cos(ang)
        cz = 5.20 + 0.88 * math.sin(ang)
        # Spider arm spoke from center hub to planet pin
        pb.add_box(
            (side * 5.02, cy * 0.56, 5.20 + (cz - 5.20) * 0.56),
            (0.16, 0.96, 0.19),
            MAT_STEEL,
            rot_euler=(ang, 0.0, 0.0),
            chamfer=0.0,
        )
        # Bolted planetary sub-gear (compact 8-tooth forged gear)
        pb.add_precision_gear(
            center=(side * 5.06, cy, cz),
            r_inner=0.18,
            r_outer=0.36,
            thickness=0.22,
            teeth=8,
            tooth_depth=0.08,
            spokes=0,
            spoke_w=0.07,
            hub_r=0.12,
            rim_mat=MAT_COPPER if k % 2 == 0 else MAT_BRASS,
            tooth_mat=MAT_BRASS,
            spoke_mat=MAT_IRON,
            hub_mat=MAT_STEEL,
            rot_euler=rot_x,
        )
        # Planet pin hex cap
        pb.add_polygonal_cylinder(
            (side * 5.22, cy, cz),
            0.095,
            0.080,
            0.18,
            6,
            MAT_IRON,
            rot_euler=rot_x,
        )

    # Outer forged-steel retaining ring tying the spider carrier perimeter
    pb.add_octagonal_ring(
        (side * 5.00, 0.0, 5.20),
        1.14,
        0.13,
        0.16,
        8,
        MAT_STEEL,
        chamfer=0.0,
        rot_euler=rot_x,
    )

    # Protruding central drive axle + chamfered hex axle nut
    pb.add_polygonal_cylinder(
        (side * 4.96, 0.0, 5.20),
        0.30,
        0.28,
        0.64,
        8,
        MAT_IRON,
        rot_euler=rot_x,
    )
    pb.add_polygonal_cylinder(
        (side * 5.34, 0.0, 5.20),
        0.24,
        0.20,
        0.24,
        6,
        MAT_BRASS,
        rot_euler=rot_x,
    )
    # Recessed glowing core indicator stud
    pb.add_polygonal_cylinder(
        (side * 5.47, 0.0, 5.20),
        0.10,
        0.08,
        0.08,
        6,
        MAT_MOLTEN,
        rot_euler=rot_x,
    )
    _add_bolt_ring(
        pb,
        (side * 4.98, 0.0, 5.20),
        1.34,
        6,
        0.048,
        0.14,
        MAT_STEEL,
        axis="x",
        angle_offset=0.0,
    )
    return pb


def _build_pinion_pair(kit: Any, mats: Sequence[str]) -> Any:
    """
    Twin left/right (x_bl=±4.72) 10-tooth high-speed meshing upper brass
    pinion gears (R=0.88) engaging the main planetary drives, connected by a
    slender synchronizer shaft.
    """
    pb = kit.PartBuilder(
        "mech_pinion_pair",
        list(mats),
        pivot_bl=(0.0, 1.38, 6.65),
        anims=[
            {
                "kind": "spin",
                "axis_bl": [1, 0, 0],
                "speed": -72.0,
                "phase": 18.0,
            }
        ],
        ao_mode="self",
        tile_size=2.2,
    )
    rot_x = (0.0, HALF_PI, 0.0)

    # Central horizontal synchronizer shaft bridging left & right pinions
    pb.add_polygonal_cylinder(
        (0.0, 1.38, 6.65),
        0.14,
        0.14,
        9.86,
        8,
        MAT_STEEL,
        rot_euler=rot_x,
    )
    # Coupling collars along the synchronizer shaft
    for cx in (-3.25, -1.55, 0.0, 1.55, 3.25):
        pb.add_octagonal_ring(
            (cx, 1.38, 6.65),
            0.22,
            0.09,
            0.22,
            8,
            MAT_BRASS if cx == 0.0 else MAT_IRON,
            chamfer=0.02,
            rot_euler=rot_x,
        )

    # Twin high-speed 10-tooth brass pinion gears at x_bl=±4.72
    for sx in (-1, 1):
        pb.add_precision_gear(
            center=(sx * 4.72, 1.38, 6.65),
            r_inner=0.38,
            r_outer=0.88,
            thickness=0.34,
            teeth=10,
            tooth_depth=0.14,
            spokes=5,
            spoke_w=0.11,
            hub_r=0.24,
            rim_mat=MAT_BRASS,
            tooth_mat=MAT_BRASS,
            spoke_mat=MAT_STEEL,
            hub_mat=MAT_IRON,
            rot_euler=rot_x,
        )
        pb.add_polygonal_cylinder(
            (sx * 4.98, 1.38, 6.65),
            0.16,
            0.13,
            0.22,
            6,
            MAT_BRASS,
            rot_euler=rot_x,
        )
        _add_bolt_ring(
            pb,
            (sx * 4.90, 1.38, 6.65),
            0.54,
            5,
            0.036,
            0.12,
            MAT_STEEL,
            axis="x",
        )
    return pb


def _build_furnace_crusher(kit: Any, mats: Sequence[str]) -> Any:
    """
    Colossal horizontal forged-iron & molten-slotted rotary ingot crusher drum
    (x_bl ∈ [-2.15, 2.15], R=0.96) with 12 staggered chamfered steel crusher
    teeth & glowing molten core flutes visible inside V3's open furnace maw.
    """
    pb = kit.PartBuilder(
        "mech_furnace_crusher",
        list(mats),
        pivot_bl=(0.0, 0.0, 5.45),
        anims=[
            {"kind": "spin", "axis_bl": [1, 0, 0], "speed": 48.0, "phase": 0.0},
            {
                "kind": "glow",
                "min": 0.82,
                "max": 1.22,
                "freq": 0.45,
                "phase": 0.0,
                "wave": "sine",
            },
        ],
        ao_mode="self",
        tile_size=2.2,
    )
    rot_x = (0.0, HALF_PI, 0.0)

    # Inner glowing molten core drum
    pb.add_polygonal_cylinder(
        (0.0, 0.0, 5.45),
        0.58,
        0.58,
        4.10,
        10,
        MAT_MOLTEN,
        rot_euler=rot_x,
    )
    # Main forged-iron cylindrical axle stubs extending into maw walls
    pb.add_polygonal_cylinder(
        (0.0, 0.0, 5.45),
        0.34,
        0.34,
        4.30,
        8,
        MAT_IRON,
        rot_euler=rot_x,
    )

    # 4 heavy iron divider collar disks across the drum span
    for dx in (-1.75, -0.58, 0.58, 1.75):
        pb.add_octagonal_ring(
            (dx, 0.0, 5.45),
            0.76,
            0.22,
            0.24,
            8,
            MAT_IRON,
            chamfer=0.0,
            rot_euler=rot_x,
        )
        pb.add_octagonal_ring(
            (dx, 0.0, 5.45),
            0.84,
            0.10,
            0.14,
            8,
            MAT_BRASS,
            chamfer=0.0,
            rot_euler=rot_x,
        )

    # 12 staggered chamfered steel crusher teeth arranged in 3 helical rings
    band_xs = (-1.16, 0.0, 1.16)
    for b_idx, bx in enumerate(band_xs):
        for t in range(4):
            ang = (t * HALF_PI) + b_idx * (math.pi / 6.0)
            ty = 0.78 * math.cos(ang)
            tz = 5.45 + 0.78 * math.sin(ang)
            pb.add_box(
                (bx, ty, tz),
                (0.76, 0.34, 0.24),
                MAT_STEEL,
                rot_euler=(ang, 0.0, 0.0),
                chamfer=0.03,
            )
            # Small glowing slag-slot rib directly beside each crusher bar
            ang_slot = ang + math.pi * 0.25
            sy = 0.62 * math.cos(ang_slot)
            sz = 5.45 + 0.62 * math.sin(ang_slot)
            pb.add_box(
                (bx, sy, sz),
                (0.82, 0.14, 0.10),
                MAT_MOLTEN,
                rot_euler=(ang_slot, 0.0, 0.0),
            )
    return pb


def _build_drop_hammer(
    kit: Any,
    mats: Sequence[str],
    side: int,
) -> Any:
    """
    Heavy chamfered forged-iron & glowing-face hydraulic forge tup + copper
    piston rod & guide collar slamming down toward the crucible anvil.
    At full downward extension (amp=0.62), bottom stays strictly >= 1.38 (>= 1.35!).
    """
    name = "mech_drop_hammer_left" if side < 0 else "mech_drop_hammer_right"
    hx = side * 1.35
    pb = kit.PartBuilder(
        name,
        list(mats),
        pivot_bl=(hx, 0.0, 3.15),
        anims=[
            {
                "kind": "bob",
                "axis_bl": [0, 0, -1],
                "amp": 0.62,
                "freq": 0.42,
                "phase": 0.0 if side < 0 else 3.14159,
                "wave": "piston",
            }
        ],
        ao_mode="world",
        tile_size=2.2,
    )

    # Upper copper hydraulic piston rod
    pb.add_polygonal_cylinder(
        (hx, 0.0, 3.22),
        0.21,
        0.21,
        1.15,
        8,
        MAT_COPPER,
    )
    # Brushed steel & brass guide collar rings
    for gz in (3.08, 3.45):
        pb.add_octagonal_ring(
            (hx, 0.0, gz),
            0.30,
            0.10,
            0.14,
            8,
            MAT_BRASS,
            chamfer=0.0,
        )
    # Heavy chamfered forged-iron upper hammer block
    pb.add_box(
        (hx, 0.0, 2.52),
        (0.86, 0.86, 0.62),
        MAT_IRON,
        chamfer=0.06,
    )
    # Steel reinforcement belly band around hammer tup
    pb.add_box(
        (hx, 0.0, 2.52),
        (0.94, 0.94, 0.16),
        MAT_STEEL,
        chamfer=0.0,
    )
    # Bottom tapered steel anvil striking shoe (z_bl=2.04..2.22 -> min dyn = 1.42 >= 1.35)
    pb.add_box(
        (hx, 0.0, 2.13),
        (0.76, 0.76, 0.18),
        MAT_STEEL,
        chamfer=0.03,
    )
    # Recessed incandescent glowing forge striking face (z_bl=2.02..2.06 -> min dyn = 1.40 >= 1.35)
    pb.add_box(
        (hx, 0.0, 2.04),
        (0.54, 0.54, 0.04),
        MAT_MOLTEN,
    )
    # Side brass bolt pins on the tup cheeks
    for sy in (-1, 1):
        for sx in (-1, 1):
            pb.add_polygonal_cylinder(
                (hx + sx * 0.28, sy * 0.44, 2.66),
                0.055,
                0.048,
                0.08,
                4,
                MAT_BRASS,
                rot_euler=(HALF_PI, 0.0, 0.0),
            )
    return pb


def _build_governor_turbine(kit: Any, mats: Sequence[str]) -> Any:
    """
    Precision vertical-axis centrifugal brass & copper Watt flyball governor +
    12-blade steam exhaust turbine perched cleanly on the central Governor_deck
    bridge (x_bl ∈ [-0.88, 0.88], clearing twin flues at |x_bl| ≈ 1.55).
    """
    pb = kit.PartBuilder(
        "mech_governor_turbine",
        list(mats),
        pivot_bl=(0.0, 0.0, 9.65),
        anims=[
            {
                "kind": "spin",
                "axis_bl": [0, 0, 1],
                "speed": 85.0,
                "phase": 0.0,
            }
        ],
        ao_mode="self",
        tile_size=2.2,
    )

    # Central vertical steel governor spindle
    pb.add_polygonal_cylinder(
        (0.0, 0.0, 9.68),
        0.13,
        0.11,
        1.78,
        8,
        MAT_STEEL,
    )
    # Lower 12-blade radial steam exhaust turbine drum (max radius ~0.80 < 0.88!)
    pb.add_octagonal_ring(
        (0.0, 0.0, 9.18),
        0.54,
        0.14,
        0.26,
        8,
        MAT_IRON,
        chamfer=0.0,
    )
    for i in range(12):
        ang = 2.0 * math.pi * i / 12.0
        bx = 0.62 * math.cos(ang)
        by = 0.62 * math.sin(ang)
        pb.add_box(
            (bx, by, 9.18),
            (0.32, 0.06, 0.24),
            MAT_COPPER if i % 2 == 0 else MAT_BRASS,
            rot_euler=(0.38, 0.0, ang),
            chamfer=0.0,
        )

    # Middle brass collar sleeve
    pb.add_octagonal_ring(
        (0.0, 0.0, 9.72),
        0.24,
        0.10,
        0.18,
        8,
        MAT_BRASS,
        chamfer=0.0,
    )
    # Upper crown collar
    pb.add_octagonal_ring(
        (0.0, 0.0, 10.35),
        0.22,
        0.09,
        0.14,
        8,
        MAT_IRON,
        chamfer=0.0,
    )

    # Twin Watt centrifugal flyball arms + heavy chamfered brass spheres
    for sx in (-1, 1):
        # Upper diagonal arm
        pb.add_segmented_rib(
            [(sx * 0.14, 0.0, 10.32), (sx * 0.66, 0.0, 9.90)],
            [0.055, 0.050],
            6,
            MAT_STEEL,
        )
        # Lower tie-link arm
        pb.add_segmented_rib(
            [(sx * 0.16, 0.0, 9.72), (sx * 0.62, 0.0, 9.88)],
            [0.045, 0.045],
            6,
            MAT_COPPER,
        )
        # Faceted brass flyball weight
        pb.add_polygonal_cylinder(
            (sx * 0.68, 0.0, 9.88),
            0.16,
            0.16,
            0.22,
            8,
            MAT_BRASS,
        )
        pb.add_polygonal_cylinder(
            (sx * 0.68, 0.0, 10.02),
            0.13,
            0.08,
            0.08,
            8,
            MAT_MOLTEN,
        )
        pb.add_polygonal_cylinder(
            (sx * 0.68, 0.0, 9.74),
            0.08,
            0.13,
            0.08,
            8,
            MAT_BRASS,
        )

    # Top glowing pressure finial cap
    pb.add_faceted_crystal(
        (0.0, 0.0, 10.42),
        (0.0, 0.0, 1.0),
        0.34,
        0.12,
        6,
        MAT_BRASS,
        double_ended=False,
        mid_ratio=0.45,
    )
    return pb


def _build_walking_beam(kit: Any, mats: Sequence[str]) -> Any:
    """
    Heavy riveted steel & brass twin-cheek overhead rocker beam (y_bl=±0.96,
    flanking outside the twin flues |y_bl| <= 0.76 with zero intersection!)
    with end counterweights & vertical link rods.
    """
    pb = kit.PartBuilder(
        "mech_walking_beam",
        list(mats),
        pivot_bl=(0.0, 0.0, 10.55),
        anims=[
            {
                "kind": "sway",
                "axis_bl": [0, 1, 0],
                "amp": 9.5,
                "freq": 0.42,
                "phase": 0.0,
                "wave": "piston",
            }
        ],
        ao_mode="world",
        tile_size=2.2,
    )
    rot_y = (HALF_PI, 0.0, 0.0)

    for sy in (-1, 1):
        by = sy * 0.96  # Safely outside twin flues (|y_bl| <= 0.76)
        # Main longitudinal steel girder cheek
        pb.add_box(
            (0.0, by, 10.55),
            (5.50, 0.20, 0.34),
            MAT_STEEL,
            chamfer=0.0,
        )
        # Top & bottom riveted brass truss chords
        pb.add_box(
            (0.0, by, 10.75),
            (4.80, 0.24, 0.10),
            MAT_BRASS,
            chamfer=0.0,
        )
        pb.add_box(
            (0.0, by, 10.35),
            (4.80, 0.24, 0.10),
            MAT_BRASS,
            chamfer=0.0,
        )
        # Central pivot bearing boss
        pb.add_octagonal_ring(
            (0.0, by, 10.55),
            0.34,
            0.12,
            0.28,
            8,
            MAT_IRON,
            chamfer=0.0,
            rot_euler=rot_y,
        )
        # Diagonal truss web ribs along the beam
        for sx in (-1, 1):
            pb.add_segmented_rib(
                [(sx * 0.55, by, 10.55), (sx * 1.45, by, 10.72), (sx * 2.35, by, 10.55)],
                [0.075, 0.075, 0.075],
                6,
                MAT_IRON,
            )
            # End counterweight iron drum
            pb.add_box(
                (sx * 2.75, by, 10.55),
                (0.58, 0.30, 0.52),
                MAT_IRON,
                chamfer=0.04,
            )
            # Vertical link rod dropping toward boiler/drive zone
            pb.add_polygonal_cylinder(
                (sx * 2.65, by, 9.55),
                0.085,
                0.078,
                1.62,
                6,
                MAT_COPPER,
            )
            pb.add_octagonal_ring(
                (sx * 2.65, by, 8.78),
                0.15,
                0.06,
                0.12,
                6,
                MAT_BRASS,
                chamfer=0.0,
                rot_euler=rot_y,
            )

    # Outer end tie-bars joining left/right cheek ends outside the flues (|x|=2.75)
    for sx in (-1, 1):
        pb.add_polygonal_cylinder(
            (sx * 2.75, 0.0, 10.55),
            0.12,
            0.12,
            2.12,
            6,
            MAT_STEEL,
            rot_euler=rot_y,
        )
        pb.add_octagonal_ring(
            (sx * 2.75, 0.0, 10.55),
            0.20,
            0.08,
            0.22,
            6,
            MAT_BRASS,
            chamfer=0.0,
            rot_euler=rot_y,
        )
    return pb


def _build_crucible_heart(kit: Any, mats: Sequence[str]) -> Any:
    """
    Churning octagonal molten-slag vortex core + floating basalt crust plates
    inside V3's crucible bowl (x_bl, y_bl ∈ [-2.0, 2.0], z_bl ∈ [0.35, 1.55]).
    """
    pb = kit.PartBuilder(
        "mech_crucible_heart",
        list(mats),
        pivot_bl=(0.0, 0.0, 1.18),
        anims=[
            {"kind": "spin", "axis_bl": [0, 0, 1], "speed": -18.0, "phase": 0.0},
            {
                "kind": "bob",
                "axis_bl": [0, 0, 1],
                "amp": 0.10,
                "freq": 0.42,
                "phase": 0.0,
                "wave": "piston",
            },
            {
                "kind": "glow",
                "min": 0.78,
                "max": 1.28,
                "freq": 0.84,
                "phase": 0.0,
                "wave": "sine",
            },
        ],
        ao_mode="self",
        tile_size=2.2,
    )

    # Central stepped octagonal molten vortex pool
    pb.add_polygonal_cylinder(
        (0.0, 0.0, 0.92),
        1.52,
        1.68,
        0.54,
        8,
        MAT_MOLTEN,
    )
    pb.add_octagonal_ring(
        (0.0, 0.0, 1.16),
        1.16,
        0.26,
        0.22,
        8,
        MAT_MOLTEN,
        chamfer=0.0,
    )
    # Central surging slag crest crystal
    pb.add_faceted_crystal(
        (0.0, 0.0, 1.18),
        (0.0, 0.0, 1.0),
        0.38,
        0.34,
        8,
        MAT_MOLTEN,
        double_ended=False,
        mid_ratio=0.35,
    )

    # 6 floating cooled dark basalt crust plates riding the molten vortex
    for i in range(6):
        ang = i * (math.pi / 3.0) + 0.18
        r = 1.08 + (0.14 if i % 2 == 0 else -0.06)
        cx = r * math.cos(ang)
        cy = r * math.sin(ang)
        pb.add_box(
            (cx, cy, 1.22),
            (0.56, 0.40, 0.14),
            MAT_HULL,
            rot_euler=(0.06 * math.sin(ang), 0.06 * math.cos(ang), ang),
            chamfer=0.0,
        )
        pb.add_box(
            (cx * 0.92, cy * 0.92, 1.29),
            (0.28, 0.22, 0.08),
            MAT_IRON,
            rot_euler=(0.0, 0.0, ang + 0.35),
            chamfer=0.0,
        )
    return pb


def build_mech_v5_addons(
    kit: Any,
    mats: Sequence[str],
    chassis_pb: Any,
) -> List[Any]:
    """
    Upgrades V3's preserved static chassis_pb with bolted industrial details
    and returns the 9 articulated kinetic PartBuilder objects for Mechanical V5.
    """
    _populate_chassis_upgrades(chassis_pb)

    parts = [
        _build_planetary_assembly(kit, mats, side=-1),
        _build_planetary_assembly(kit, mats, side=1),
        _build_pinion_pair(kit, mats),
        _build_furnace_crusher(kit, mats),
        _build_drop_hammer(kit, mats, side=-1),
        _build_drop_hammer(kit, mats, side=1),
        _build_governor_turbine(kit, mats),
        _build_walking_beam(kit, mats),
        _build_crucible_heart(kit, mats),
    ]
    return parts
