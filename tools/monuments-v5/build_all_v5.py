"""
Unified Blender 4.2.23 LTS V5 Monument Builder, Cycles OPTIX AO Baker & Studio Renderer.

Builds all three V5 monuments on top of commit 7c65123f7 V3 / Flesh V2 foundations:
1. mechanical_core (Industrial Forge Citadel Evolved — 10 parts, 9 animated)
2. magic_core      (Floating Astral Obsidian Cathedral Evolved — 8 parts, 7 animated)
3. flesh_core      (Ossified Leviathan Heart Evolved — 10 parts, 9 animated)
"""

import math
import os
import sys
import time

_HERE = os.path.dirname(os.path.abspath(__file__))
if _HERE not in sys.path:
    sys.path.insert(0, _HERE)

import v5_mc_rig_kit as kit
import mech_v5_parts
import magic_v5_parts
import flesh_v5_parts

V3_DIR = os.environ.get("V5_V3_DIR", "/content/v5_job/v3_base")


def build_mechanical_v5():
    print("\n================ [1/3] BUILDING MECHANICAL V5 ================")
    kit.reset_scene()
    kit.DEFAULT_CYL_ANCHOR = "center"
    mats = [
        kit.make_mc_material("mech_hull_dark",       "mech_hull_dark.png",       emissive=False, metallic=0.22, roughness=0.56),
        kit.make_mc_material("mech_cast_iron",       "mech_cast_iron.png",       emissive=False, metallic=0.28, roughness=0.48),
        kit.make_mc_material("mech_steel_rib",       "mech_steel_rib.png",       emissive=False, metallic=0.42, roughness=0.38),
        kit.make_mc_material("mech_brass_gear",      "mech_brass_gear.png",      emissive=False, metallic=0.55, roughness=0.32),
        kit.make_mc_material("mech_copper_pipe",     "mech_copper_pipe.png",     emissive=False, metallic=0.48, roughness=0.36),
        kit.make_mc_material("mech_molten_emissive", "mech_molten_emissive.png", emissive=True,  emission_strength=8.0),
    ]
    kit.DEFAULT_MATERIALS = mats

    v3_verts, v3_parts = kit.load_v3_obj_data(os.path.join(V3_DIR, "mechanical_core.obj"))
    chassis_pb = kit.PartBuilder("mech_v3_chassis", mats, ao_mode="world", tile_size=2.2)
    omitted = {"Planetary_drive_-1", "Planetary_drive_+1"}
    for pname, flist in v3_parts.items():
        if pname not in omitted:
            chassis_pb.import_v3_faces(v3_verts, flist)

    addon_pbs = mech_v5_parts.build_mech_v5_addons(kit, mats, chassis_pb)
    all_pbs = [chassis_pb] + list(addon_pbs)
    part_objects = [pb.build_object() for pb in all_pbs]

    kit.bake_cycles_optix_vertex_ao(part_objects, samples=4, ao_samples=8, ao_distance=3.4)
    kit.export_rigged_monument("mechanical_core", part_objects, mats)
    kit.render_studio_frames(
        "mechanical_core",
        part_objects,
        target_z=5.6,
        cam_dist=21.5,
        motion_times=(0.0, 0.45, 1.15),
        show_ground=True,
    )


def build_magic_v5():
    print("\n================ [2/3] BUILDING MAGIC V5 (CATHEDRAL PRESERVED) ================")
    kit.reset_scene()
    kit.DEFAULT_CYL_ANCHOR = "center"
    mats = [
        kit.make_mc_material("magic_obsidian_stone", "magic_obsidian_stone.png", emissive=False, metallic=0.16, roughness=0.46),
        kit.make_mc_material("magic_carved_slate",   "magic_carved_slate.png",   emissive=False, metallic=0.20, roughness=0.44),
        kit.make_mc_material("magic_arcane_gold",    "magic_arcane_gold.png",    emissive=False, metallic=0.64, roughness=0.26),
        kit.make_mc_material("magic_runic_glow",     "magic_runic_glow.png",     emissive=True,  emission_strength=7.8),
        kit.make_mc_material("magic_astral_crystal", "magic_astral_crystal.png", emissive=True,  emission_strength=8.2),
    ]
    kit.DEFAULT_MATERIALS = mats

    v3_verts, v3_parts = kit.load_v3_obj_data(os.path.join(V3_DIR, "magic_core.obj"))
    cathedral_pb = kit.PartBuilder("magic_v3_cathedral", mats, ao_mode="world", tile_size=2.2)
    # Preserve 100% of all 6 Gothic cathedral parts from commit 7c65123f7!
    for pname, flist in v3_parts.items():
        cathedral_pb.import_v3_faces(v3_verts, flist)

    mat_dict = {m.name: m.name for m in mats}
    addon_pbs = magic_v5_parts.build_magic_v5_addons(kit, mat_dict, cathedral_pb)
    all_pbs = [cathedral_pb] + list(addon_pbs)
    part_objects = [pb.build_object() for pb in all_pbs]

    kit.bake_cycles_optix_vertex_ao(part_objects, samples=4, ao_samples=8, ao_distance=3.4)
    kit.export_rigged_monument("magic_core", part_objects, mats)
    kit.render_studio_frames(
        "magic_core",
        part_objects,
        target_z=5.7,
        cam_dist=23.2,
        motion_times=(0.0, 0.75, 1.75),
        night_bg=(0.014, 0.012, 0.034),
        day_bg=(0.38, 0.56, 0.85),
        show_ground=False,
    )


def build_flesh_v5():
    print("\n================ [3/3] BUILDING FLESH V5 ================")
    kit.reset_scene()
    kit.DEFAULT_CYL_ANCHOR = "bottom"
    mats = [
        kit.make_mc_material("flesh_ossified_bone", "flesh_ossified_bone.png", emissive=False, metallic=0.10, roughness=0.62),
        kit.make_mc_material("flesh_crimson_heart", "flesh_crimson_heart.png", emissive=False, metallic=0.08, roughness=0.38),
        kit.make_mc_material("flesh_dark_sinew",    "flesh_dark_sinew.png",    emissive=False, metallic=0.08, roughness=0.48),
        kit.make_mc_material("flesh_copper_clamp",  "flesh_copper_clamp.png",  emissive=False, metallic=0.52, roughness=0.34),
        kit.make_mc_material("flesh_amber_ichor",   "flesh_amber_ichor.png",   emissive=True,  emission_strength=7.8),
    ]
    kit.DEFAULT_MATERIALS = mats

    v3_verts, v3_parts = kit.load_v3_obj_data(os.path.join(V3_DIR, "flesh_core.obj"))

    base_pb = kit.PartBuilder("flesh_base", mats, ao_mode="world", tile_size=2.2)
    base_pb.import_v3_faces(v3_verts, v3_parts["01_Nether_Terraces_and_Fossil_Shields"])

    quad_specs = [
        ("flesh_v2_ribs_q0", (2.60, 2.60, 2.05),   math.radians(45.0),  0.00),
        ("flesh_v2_ribs_q1", (-2.60, 2.60, 2.05),  math.radians(135.0), 0.12),
        ("flesh_v2_ribs_q2", (-2.60, -2.60, 2.05), math.radians(225.0), 0.24),
        ("flesh_v2_ribs_q3", (2.60, -2.60, 2.05),  math.radians(315.0), 0.36),
    ]
    rib_pbs = []
    for qname, qpiv, qth, qph in quad_specs:
        # Tangential axis (-sin th, cos th, 0) so positive cardiac sway flares ribs outward radially
        ax_bl = [-math.sin(qth), math.cos(qth), 0.0]
        rpb = kit.PartBuilder(
            qname,
            mats,
            pivot_bl=qpiv,
            anims=[{"kind": "sway", "axis_bl": ax_bl, "amp": 2.6, "freq": 0.58, "phase": qph, "wave": "cardiac"}],
            ao_mode="world",
            tile_size=2.2,
        )
        rib_pbs.append(rpb)

    quad_buckets = [[], [], [], []]
    for src_name in ("02_Eight_Stepped_Fossil_Ribs", "03_Copper_Collars_and_Square_Arteries"):
        for f_v, f_uv, mname in v3_parts[src_name]:
            cx = sum(v3_verts[vi].x for vi in f_v) / len(f_v)
            cy = sum(v3_verts[vi].y for vi in f_v) / len(f_v)
            ang = math.atan2(cy, cx) % (2.0 * math.pi)
            qi = int(ang // (math.pi * 0.5)) % 4
            quad_buckets[qi].append((f_v, f_uv, mname))
    for qi in range(4):
        rib_pbs[qi].import_v3_faces(v3_verts, quad_buckets[qi])

    heart_pb = kit.PartBuilder(
        "flesh_heart_core",
        mats,
        pivot_bl=(0.0, 0.0, 5.35),
        anims=[
            {"kind": "pulse", "scale_bl": [0.085, 0.085, 0.065], "freq": 0.58, "phase": 0.0, "wave": "cardiac"},
            {"kind": "sway", "axis_bl": [0.0, 0.0, 1.0], "amp": 3.2, "freq": 0.58, "phase": 0.0, "wave": "cardiac"},
        ],
        ao_mode="self",
        tile_size=2.2,
    )
    heart_pb.import_v3_faces(v3_verts, v3_parts["04_Leviathan_Heart_and_Aortas"])

    crown_pb = kit.PartBuilder(
        "flesh_crown_cradle",
        mats,
        pivot_bl=(0.0, 0.0, 8.85),
        anims=[
            {"kind": "bob", "axis_bl": [0.0, 0.0, 1.0], "amp": 0.14, "freq": 0.58, "phase": 0.35, "wave": "cardiac"},
            {"kind": "glow", "min": 0.80, "max": 1.28, "freq": 0.58, "phase": 0.35, "wave": "cardiac"},
        ],
        ao_mode="world",
        tile_size=2.2,
    )
    crown_pb.import_v3_faces(v3_verts, v3_parts["05_Octagonal_Crown_and_Straps"])
    crown_pb.import_v3_faces(v3_verts, v3_parts["06_Forked_Fossil_Cradles_and_Amber_Pods"])

    mat_dict = {m.name: m.name for m in mats}
    extra_map = flesh_v5_parts.build_flesh_v5_addons(
        kit, mat_dict, base_pb, rib_pbs, heart_pb, crown_pb
    )
    extra_pbs = []
    for ename, info in extra_map.items():
        epb = info["pb"]
        epb.name = ename
        epb.parent = info.get("parent")
        if "pivot" in info and info["pivot"] is not None:
            epb.pivot_bl = tuple(float(c) for c in info["pivot"])
        epb.set_anim(info.get("anims", []))
        epb.ao_mode = "self"
        extra_pbs.append(epb)

    all_pbs = [base_pb] + rib_pbs + [heart_pb, crown_pb] + extra_pbs
    part_objects = [pb.build_object() for pb in all_pbs]

    kit.bake_cycles_optix_vertex_ao(part_objects, samples=4, ao_samples=8, ao_distance=3.4)
    kit.export_rigged_monument("flesh_core", part_objects, mats)
    kit.render_studio_frames(
        "flesh_core",
        part_objects,
        target_z=5.3,
        cam_dist=21.0,
        motion_times=(0.0, 0.26, 0.59),
        night_bg=(0.024, 0.010, 0.014),
        day_bg=(0.48, 0.58, 0.78),
        show_ground=True,
    )
    kit.DEFAULT_CYL_ANCHOR = "center"


def main():
    t0 = time.perf_counter()
    build_mechanical_v5()
    build_magic_v5()
    build_flesh_v5()
    print(f"\n✅ ALL 3 V5 MONUMENTS BAKED & RENDERED IN {time.perf_counter() - t0:.1f}s")


if __name__ == "__main__":
    main()
