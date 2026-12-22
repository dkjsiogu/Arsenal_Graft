"""High-precision Flesh V5 ("Ossified Leviathan Heart Evolved") add-on rig builder.

Preserves commit 7c65123f7 Flesh V2's exact chunky stepped bone-and-copper silhouette
while augmenting every zone with surgical copper hardware, bone dorsal spines,
multi-chamber heart harness, pulsing amber-ichor bio-glands, lower thoracic mandibles,
and rotating aortic arch spore-valves.

Coordinate system: Blender Z-up (x_bl, y_bl, z_bl), 1.0 = 1 MC block.
Conversion to Minecraft Y-up: (x_mc, y_mc, z_mc) = (x_bl, z_bl, -y_bl).
"""

from __future__ import annotations

import math
from typing import Any, Dict, List, Sequence, Tuple

Vec3 = Tuple[float, float, float]


def _rot_z(x: float, y: float, angle: float) -> Tuple[float, float]:
    c = math.cos(angle)
    s = math.sin(angle)
    return (x * c - y * s, x * s + y * c)


def _polar(r: float, theta: float, z: float) -> Vec3:
    return (r * math.cos(theta), r * math.sin(theta), z)


def _add_bolt_head(pb: Any, pos: Vec3, mat: str, r: float = 0.055, h: float = 0.06, rot_euler: Vec3 = (0.0, 0.0, 0.0)) -> None:
    pb.add_polygonal_cylinder(pos, r, r * 0.85, h, 6, mat, rot_euler=rot_euler)


def _enrich_base(pb: Any, mats: Dict[str, Any]) -> None:
    """Enrich V2 01_Nether_Terraces (z_bl=0.00..2.25, R_xy<=5.02).

    Adds 8 bolted surgical copper anchor cleats, 8 bone-spur buttress claws
    (strictly z_bl >= 0.02), and 8 recessed glowing amber-ichor drainage vents.
    """
    m_bone = mats["flesh_ossified_bone"]
    m_copper = mats["flesh_copper_clamp"]
    m_sinew = mats["flesh_dark_sinew"]
    m_ichor = mats["flesh_amber_ichor"]

    for i in range(8):
        theta = (i * math.pi / 4.0) + math.pi / 8.0
        tx, ty = math.cos(theta), math.sin(theta)

        # 1) Bolted surgical copper anchor cleat at R=4.68, z_bl=0.22..1.05
        cleat_c = _polar(4.62, theta, 0.54)
        pb.add_box(cleat_c, (0.34, 0.62, 0.64), m_copper, rot_euler=(0.0, 0.0, theta), chamfer=0.03)
        # Stepped upper gusset bracket
        gusset_c = _polar(4.42, theta, 0.94)
        pb.add_box(gusset_c, (0.42, 0.44, 0.24), m_copper, rot_euler=(0.0, -0.22, theta), chamfer=0.02)
        # Dual hex bolts on cleat outer face
        for side in (-0.18, 0.18):
            bx, by = _rot_z(4.80, side, theta)
            _add_bolt_head(pb, (bx, by, 0.48), m_copper, r=0.06, h=0.07, rot_euler=(0.0, math.pi * 0.5, theta))
            _add_bolt_head(pb, (bx, by, 0.72), m_copper, r=0.055, h=0.06, rot_euler=(0.0, math.pi * 0.5, theta))

        # 2) Bone-spur buttress claw at R=4.55, z_bl=0.25..1.85 (strictly z_bl >= 0.02)
        claw_pts: List[Vec3] = [
            _polar(4.58, theta + 0.11, 0.28),
            _polar(4.52, theta + 0.06, 0.88),
            _polar(4.28, theta + 0.02, 1.44),
            _polar(4.02, theta, 1.84),
        ]
        pb.add_segmented_rib(claw_pts, [0.22, 0.19, 0.14, 0.07], 6, m_bone, oval=(1.15, 0.85))
        # Copper base collar clamping the buttress claw
        pb.add_box(_polar(4.54, theta + 0.08, 0.62), (0.34, 0.36, 0.18), m_copper, rot_euler=(0.0, -0.10, theta), chamfer=0.02)

        # 3) Recessed glowing amber-ichor drainage vent on terrace steps
        vent_theta = i * math.pi / 4.0
        vc = _polar(4.18, vent_theta, 0.90)
        pb.add_box(vc, (0.28, 0.66, 0.42), m_sinew, rot_euler=(0.0, 0.0, vent_theta), chamfer=0.02)
        # Inner glowing ichor slit
        pb.add_box(_polar(4.26, vent_theta, 0.90), (0.16, 0.48, 0.22), m_ichor, rot_euler=(0.0, 0.0, vent_theta), chamfer=0.01)
        # Vertical copper grate bar across vent
        pb.add_box(_polar(4.33, vent_theta, 0.90), (0.06, 0.09, 0.34), m_copper, rot_euler=(0.0, 0.0, vent_theta))
        # Lower sill lip
        pb.add_box(_polar(4.36, vent_theta, 0.66), (0.18, 0.68, 0.10), m_copper, rot_euler=(0.0, 0.0, vent_theta), chamfer=0.01)


def _enrich_rib_quadrants(rib_quad_pbs: Sequence[Any], mats: Dict[str, Any]) -> None:
    """Enrich the 4 articulated rib quadrant PartBuilders (q=0..3).

    Each quadrant holds 2 of V2's chunky stepped fossil ribs + copper collars
    at quadrant angles 45, 135, 225, 315 deg.
    Adds outer bone dorsal spines, riveted surgical copper clamp bolts &
    hydraulic tension pistons, and faceted amber-ichor pressure ampoules.
    """
    m_bone = mats["flesh_ossified_bone"]
    m_copper = mats["flesh_copper_clamp"]
    m_sinew = mats["flesh_dark_sinew"]
    m_ichor = mats["flesh_amber_ichor"]

    quad_centers_deg = [45.0, 135.0, 225.0, 315.0]
    for q_idx, pb in enumerate(rib_quad_pbs):
        q_deg = quad_centers_deg[q_idx]
        for offset_deg in (-22.5, 22.5):
            theta = math.radians(q_deg + offset_deg)
            rad_dir = (math.cos(theta), math.sin(theta), 0.0)

            # 1) 3 articulated outer bone dorsal spines along rib ridge
            spine_specs = [
                (4.24, 3.65, 0.62, 0.16, 0.28),
                (4.36, 5.15, 0.68, 0.17, 0.14),
                (4.02, 6.72, 0.58, 0.14, -0.18),
            ]
            for r_base, z_base, s_len, s_rad, pitch in spine_specs:
                bpos = _polar(r_base, theta, z_base)
                sdir = (
                    math.cos(theta) * math.cos(pitch),
                    math.sin(theta) * math.cos(pitch),
                    math.sin(pitch) + 0.32,
                )
                pb.add_faceted_crystal(bpos, sdir, s_len, s_rad, 5, m_bone, double_ended=False, mid_ratio=0.30)

            # 2) Riveted surgical copper clamp strips & hydraulic tension piston
            for z_clamp, r_clamp in ((3.20, 4.18), (4.65, 4.30), (6.15, 4.12)):
                pb.add_box(
                    _polar(r_clamp, theta, z_clamp),
                    (0.24, 0.54, 0.26),
                    m_copper,
                    rot_euler=(0.0, 0.0, theta),
                    chamfer=0.02,
                )
                for side in (-0.18, 0.18):
                    bx, by = _rot_z(r_clamp + 0.14, side, theta)
                    _add_bolt_head(pb, (bx, by, z_clamp), m_copper, r=0.048, h=0.06, rot_euler=(0.0, math.pi * 0.5, theta))

            # Hydraulic tension piston sleeve linking lower & mid copper clamps
            piston_base = _polar(4.22, theta + 0.06, 3.35)
            pb.add_polygonal_cylinder(piston_base, 0.095, 0.095, 1.15, 6, m_copper)
            # Inner dark-sinew piston rod
            rod_base = _polar(4.22, theta + 0.06, 4.45)
            pb.add_polygonal_cylinder(rod_base, 0.06, 0.06, 1.05, 6, m_sinew)

            # 3) Faceted amber-ichor pressure ampoule vial strapped to outer collar
            vial_theta = theta - 0.065
            vial_bot = _polar(4.24, vial_theta, 4.40)
            pb.add_polygonal_cylinder(vial_bot, 0.15, 0.15, 1.48, 6, m_ichor)
            # Copper top & bottom endcaps
            pb.add_polygonal_cylinder(_polar(4.24, vial_theta, 4.22), 0.19, 0.17, 0.22, 6, m_copper)
            pb.add_polygonal_cylinder(_polar(4.24, vial_theta, 5.84), 0.17, 0.19, 0.22, 6, m_copper)
            # Mid copper retaining band
            pb.add_polygonal_cylinder(_polar(4.24, vial_theta, 5.04), 0.18, 0.18, 0.12, 6, m_copper)
            # Top pressure needle cap
            pb.add_faceted_crystal(
                _polar(4.24, vial_theta, 6.06),
                (rad_dir[0] * 0.15, rad_dir[1] * 0.15, 1.0),
                0.28,
                0.08,
                5,
                m_ichor,
                double_ended=False,
            )


def _enrich_heart_core(pb: Any, mats: Dict[str, Any]) -> None:
    """Enrich V2 central heart cavity (flesh_heart_core, pivot (0,0,5.35)).

    Wraps/augments z_bl=3.05..7.95, R<=2.25 with crisscrossed riveted surgical
    copper harness bands, protruding multi-faceted coronary ventricle ridges,
    6 pulsing amber-ichor cardiac nodes, and segmented dark-sinew valve cuffs.
    """
    m_heart = mats["flesh_crimson_heart"]
    m_copper = mats["flesh_copper_clamp"]
    m_sinew = mats["flesh_dark_sinew"]
    m_ichor = mats["flesh_amber_ichor"]

    # 1) Crisscrossed riveted surgical copper harness rings around mid-heart
    pb.add_octagonal_ring((0.0, 0.0, 5.35), 1.98, 0.18, 0.24, 10, m_copper, chamfer=0.03, rot_euler=(0.34, 0.12, 0.0))
    pb.add_octagonal_ring((0.0, 0.0, 5.35), 1.98, 0.18, 0.24, 10, m_copper, chamfer=0.03, rot_euler=(-0.34, 0.12, math.pi * 0.25))
    # Lower horizontal aortic girth clamp
    pb.add_octagonal_ring((0.0, 0.0, 4.18), 1.56, 0.16, 0.22, 8, m_copper, chamfer=0.02)

    # 4 vertical surgical tension straps with rivet heads
    for i in range(4):
        theta = i * math.pi * 0.5 + math.pi * 0.12
        strap_pts = [
            _polar(1.38, theta, 3.65),
            _polar(1.94, theta, 4.75),
            _polar(2.00, theta, 5.85),
            _polar(1.52, theta, 7.10),
        ]
        pb.add_segmented_rib(strap_pts, [0.11, 0.13, 0.13, 0.11], 4, m_copper, oval=(1.4, 0.65))
        for z_b, r_b in ((4.25, 1.82), (5.35, 2.08), (6.50, 1.82)):
            _add_bolt_head(pb, _polar(r_b, theta, z_b), m_copper, r=0.055, h=0.06, rot_euler=(0.0, math.pi * 0.5, theta))

    # 2) Protruding multi-faceted coronary ventricle muscle ridges
    for i in range(6):
        theta = i * math.pi / 3.0
        ridge_pts = [
            _polar(1.25, theta - 0.10, 3.45),
            _polar(1.86, theta - 0.02, 4.55),
            _polar(1.98, theta + 0.06, 5.55),
            _polar(1.70, theta + 0.12, 6.55),
            _polar(1.30, theta + 0.14, 7.25),
        ]
        pb.add_segmented_rib(ridge_pts, [0.16, 0.24, 0.26, 0.21, 0.13], 6, m_heart, oval=(1.2, 0.85))

    # 3) Segmented dark-sinew upper & lower valve cuffs
    pb.add_octagonal_ring((0.0, 0.0, 7.38), 1.38, 0.22, 0.34, 8, m_sinew, chamfer=0.03)
    pb.add_octagonal_ring((0.0, 0.0, 3.42), 1.12, 0.20, 0.28, 8, m_sinew, chamfer=0.02)

    # 4) 6 pulsing amber-ichor cardiac nodes seated in copper grommets
    for i in range(6):
        theta = i * math.pi / 3.0 + math.pi / 6.0
        z_node = 4.65 if (i % 2 == 0) else 6.05
        r_node = 1.92 if (i % 2 == 0) else 1.88
        grommet_pos = _polar(r_node, theta, z_node)
        pb.add_polygonal_cylinder(grommet_pos, 0.22, 0.20, 0.14, 6, m_copper, rot_euler=(0.0, math.pi * 0.5, theta))
        pb.add_faceted_crystal(
            _polar(r_node + 0.06, theta, z_node),
            (math.cos(theta), math.sin(theta), 0.12),
            0.34,
            0.16,
            6,
            m_ichor,
            double_ended=True,
            mid_ratio=0.45,
        )


def _enrich_crown_cradle(pb: Any, mats: Dict[str, Any]) -> None:
    """Enrich V2 05_Octagonal_Crown + 06_Forked_Fossil_Cradles (z_bl=8.05..10.60).

    Adds an articulated inner ring of 8 carved bone fangs, riveted copper tension
    collar, and central multi-faceted amber-ichor apex heart-beacon crystal (tip z_bl=11.02).
    """
    m_bone = mats["flesh_ossified_bone"]
    m_copper = mats["flesh_copper_clamp"]
    m_ichor = mats["flesh_amber_ichor"]

    # Riveted copper tension collar ring
    pb.add_octagonal_ring((0.0, 0.0, 8.75), 2.38, 0.22, 0.24, 8, m_copper, chamfer=0.03)
    for i in range(8):
        theta = i * math.pi / 4.0
        _add_bolt_head(pb, _polar(2.54, theta, 8.75), m_copper, r=0.06, h=0.07, rot_euler=(0.0, math.pi * 0.5, theta))

    # Inner ring of 8 carved ossified-bone crown fangs curving inward
    for i in range(8):
        theta = i * math.pi / 4.0 + math.pi / 8.0
        fang_pts = [
            _polar(2.26, theta, 8.65),
            _polar(2.08, theta, 9.35),
            _polar(1.78, theta, 10.02),
            _polar(1.56, theta, 10.48),
        ]
        pb.add_segmented_rib(fang_pts, [0.18, 0.14, 0.10, 0.05], 5, m_bone, oval=(1.15, 0.85))
        pb.add_box(_polar(2.20, theta, 8.95), (0.20, 0.26, 0.14), m_copper, rot_euler=(0.0, 0.18, theta), chamfer=0.015)

    # Central copper beacon socket & multi-faceted amber-ichor apex crystal (tip <= 11.02)
    pb.add_polygonal_cylinder((0.0, 0.0, 9.18), 0.62, 0.44, 0.36, 8, m_copper)
    pb.add_faceted_crystal(
        (0.0, 0.0, 9.48),
        (0.0, 0.0, 1.0),
        1.54,  # 9.48 + 1.54 = 11.02 (stays <= 11.30 even with +0.14 bob!)
        0.44,
        6,
        m_ichor,
        double_ended=True,
        mid_ratio=0.38,
    )
    # 4 minor satellite amber shards flanking beacon
    for i in range(4):
        theta = i * math.pi * 0.5 + math.pi * 0.25
        pb.add_faceted_crystal(
            _polar(0.50, theta, 9.36),
            (0.26 * math.cos(theta), 0.26 * math.sin(theta), 0.96),
            0.82,
            0.16,
            5,
            m_ichor,
            double_ended=False,
        )


def _build_ichor_glands(kit: Any, mats: Dict[str, Any]) -> Any:
    """New animated part #1: flesh_ichor_glands (parent=flesh_heart_core, pivot (0,0,5.10))."""
    pb = kit.PartBuilder("flesh_ichor_glands")
    m_ichor = mats["flesh_amber_ichor"]
    m_copper = mats["flesh_copper_clamp"]
    m_sinew = mats["flesh_dark_sinew"]

    for i in range(6):
        theta = i * math.pi / 3.0
        z_sac = 4.25 if (i % 2 == 0) else 5.65
        r_sac = 1.66 if (i % 2 == 0) else 1.78
        sac_pos = _polar(r_sac, theta, z_sac)

        # Faceted amber-ichor bio-reservoir sac
        pb.add_faceted_crystal(
            sac_pos,
            (0.32 * math.cos(theta), 0.32 * math.sin(theta), -0.94),
            0.78,
            0.28,
            6,
            m_ichor,
            double_ended=True,
            mid_ratio=0.45,
        )
        # Upper copper injector nozzle
        noz_pos = _polar(r_sac - 0.10, theta, z_sac + 0.32)
        pb.add_polygonal_cylinder(noz_pos, 0.16, 0.11, 0.26, 6, m_copper)
        # Short dark-sinew feeder tube back toward heart wall
        tube_pts = [
            _polar(r_sac - 0.12, theta, z_sac + 0.42),
            _polar(r_sac - 0.38, theta, z_sac + 0.56),
            _polar(r_sac - 0.58, theta, z_sac + 0.38),
        ]
        pb.add_segmented_rib(tube_pts, [0.09, 0.08, 0.09], 5, m_sinew)
    return pb


def _build_lower_mandibles(kit: Any, mats: Dict[str, Any]) -> Any:
    """New animated part #2: flesh_lower_mandibles (parent=None, pivot (0,0,2.55))."""
    pb = kit.PartBuilder("flesh_lower_mandibles")
    m_bone = mats["flesh_ossified_bone"]
    m_copper = mats["flesh_copper_clamp"]
    m_ichor = mats["flesh_amber_ichor"]

    # Base inner copper collar ring anchoring the 8 guard fangs
    pb.add_octagonal_ring((0.0, 0.0, 2.26), 2.74, 0.22, 0.22, 8, m_copper, chamfer=0.03)

    for i in range(8):
        theta = i * math.pi / 4.0 + math.pi / 8.0
        # 8 inward-curving stepped ossified-bone thoracic guard fangs (R=2.05..3.10, z=2.15..3.85)
        fang_pts = [
            _polar(2.88, theta, 2.18),
            _polar(2.68, theta, 2.74),
            _polar(2.38, theta, 3.28),
            _polar(2.10, theta, 3.76),
        ]
        pb.add_segmented_rib(fang_pts, [0.22, 0.18, 0.13, 0.07], 6, m_bone, oval=(1.2, 0.85))
        # Surgical copper clamp cuff mid-fang
        pb.add_box(_polar(2.62, theta, 2.78), (0.28, 0.30, 0.18), m_copper, rot_euler=(0.0, 0.34, theta), chamfer=0.02)
        _add_bolt_head(pb, _polar(2.78, theta, 2.78), m_copper, r=0.048, h=0.06, rot_euler=(0.0, math.pi * 0.5, theta))
        # Tiny glowing amber venom/ichor bead near tip
        pb.add_faceted_crystal(
            _polar(2.08, theta, 3.68),
            (-0.45 * math.cos(theta), -0.45 * math.sin(theta), 0.89),
            0.26,
            0.09,
            5,
            m_ichor,
            double_ended=False,
        )
    return pb


def _build_aortic_valves(kit: Any, mats: Dict[str, Any]) -> Any:
    """New animated part #3: flesh_aortic_valves (parent=flesh_crown_cradle, pivot (0,0,9.45))."""
    pb = kit.PartBuilder("flesh_aortic_valves")
    m_sinew = mats["flesh_dark_sinew"]
    m_copper = mats["flesh_copper_clamp"]
    m_ichor = mats["flesh_amber_ichor"]

    # Central slotted copper valve gear ring at z_bl=9.35
    pb.add_precision_gear(
        (0.0, 0.0, 9.35),
        r_inner=1.08,
        r_outer=1.34,
        thickness=0.16,
        teeth=12,
        tooth_depth=0.12,
        spokes=4,
        spoke_w=0.12,
        hub_r=0.38,
        rim_mat=m_copper,
        tooth_mat=m_copper,
        spoke_mat=m_copper,
        hub_mat=m_copper,
    )

    # 4 braided dark-sinew & copper-clamped aortic arch conduits + amber spore-bulbs
    for i in range(4):
        theta = i * math.pi * 0.5
        arch_pts = [
            _polar(1.18, theta - 0.16, 9.10),
            _polar(1.68, theta - 0.08, 9.68),
            _polar(1.96, theta, 10.22),
            _polar(1.56, theta + 0.08, 10.62),
            _polar(1.22, theta + 0.14, 10.30),
        ]
        pb.add_segmented_rib(arch_pts, [0.16, 0.15, 0.14, 0.13, 0.11], 6, m_sinew)
        # Dual copper clamp collars strapping each aortic arch
        pb.add_box(_polar(1.72, theta - 0.07, 9.72), (0.28, 0.28, 0.18), m_copper, rot_euler=(0.0, -0.40, theta), chamfer=0.02)
        pb.add_box(_polar(1.58, theta + 0.07, 10.56), (0.26, 0.26, 0.16), m_copper, rot_euler=(0.0, 0.35, theta), chamfer=0.02)
        # Glowing amber spore-bulb crowning the arch apex
        pb.add_faceted_crystal(
            _polar(2.00, theta, 10.20),
            (0.45 * math.cos(theta), 0.45 * math.sin(theta), 0.89),
            0.46,
            0.20,
            6,
            m_ichor,
            double_ended=True,
            mid_ratio=0.45,
        )
    return pb


def build_flesh_v5_addons(
    kit: Any,
    mats: Dict[str, Any],
    base_pb: Any,
    rib_quad_pbs: Sequence[Any],
    heart_pb: Any,
    crown_pb: Any,
) -> Dict[str, Dict[str, Any]]:
    """Apply all Flesh V5 add-ons to existing V2 PartBuilders and return 3 new
    independent animated part specs.

    Returns a dict keyed by new part name containing:
      - "pb": PartBuilder instance
      - "parent": parent part name or None
      - "pivot": (x_bl, y_bl, z_bl)
      - "anims": list of animation dicts
    """
    assert len(rib_quad_pbs) == 4, f"Expected 4 rib quadrant PartBuilders, got {len(rib_quad_pbs)}"

    _enrich_base(base_pb, mats)
    _enrich_rib_quadrants(rib_quad_pbs, mats)
    _enrich_heart_core(heart_pb, mats)
    _enrich_crown_cradle(crown_pb, mats)

    ichor_glands_pb = _build_ichor_glands(kit, mats)
    lower_mandibles_pb = _build_lower_mandibles(kit, mats)
    aortic_valves_pb = _build_aortic_valves(kit, mats)

    return {
        "flesh_ichor_glands": {
            "pb": ichor_glands_pb,
            "parent": "flesh_heart_core",
            "pivot": (0.0, 0.0, 5.10),
            "anims": [
                {"type": "pulse", "scale_bl": [0.13, 0.13, 0.11], "freq": 0.58, "phase": 0.55, "wave": "cardiac"},
                {"type": "glow", "min": 0.72, "max": 1.32, "freq": 0.58, "phase": 0.55, "wave": "cardiac"},
            ],
        },
        "flesh_lower_mandibles": {
            "pb": lower_mandibles_pb,
            "parent": None,
            "pivot": (0.0, 0.0, 2.55),
            "anims": [
                {"type": "sway", "axis_bl": [0, 0, 1], "amp": 4.5, "freq": 0.58, "phase": 0.20, "wave": "cardiac"},
                {"type": "bob", "axis_bl": [0, 0, 1], "amp": 0.10, "freq": 0.58, "wave": "cardiac"},
            ],
        },
        "flesh_aortic_valves": {
            "pb": aortic_valves_pb,
            "parent": "flesh_crown_cradle",
            "pivot": (0.0, 0.0, 9.45),
            "anims": [
                {"type": "spin", "axis_bl": [0, 0, 1], "speed": 12.0},
                {"type": "pulse", "scale_bl": [0.07, 0.07, 0.09], "freq": 0.58, "phase": 0.80, "wave": "cardiac"},
            ],
        },
    }
