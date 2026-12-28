"""
Arsenal Graft V5 Cloud-Native Crisp Minecraft Rigged Monument Kit.

Combines:
- Commit 7c65123f7 V3 / Flesh V2 monumental architecture with 100% preserved
  outward face winding and authored UVs.
- High-precision flat-shaded hard-edge articulated V5 sub-assemblies with
  pixel-locked 14.5 px/block (tile_size=2.2 on 32x32) world-box UVs.
- Cycles OPTIX GPU Vertex-AO baking & 1:1 rigged OBJ/MTL export + 6-panel
  studio/motion renders on Blender 4.2.23 LTS.
"""

import bpy
import json
import math
import os
import time
from mathutils import Euler, Matrix, Vector

TEX_DIR = os.environ.get("V5_TEX_DIR", "/content/v5_job/textures_blender_32")
OUT_DIR = os.environ.get("V5_OUT_DIR", "/content/v5_job/out_objs")
RENDER_DIR = os.environ.get("V5_RENDER_DIR", "/content/v5_job/renders")
TWO_PI = math.pi * 2.0

DEFAULT_MATERIALS = []
DEFAULT_CYL_ANCHOR = "center"


def bl_to_mc(v):
    """Exact right-handed +90deg X rotation: Blender (X,Y,Z-up) -> Minecraft (X,Y-up,Z)."""
    return Vector((float(v[0]), float(v[2]), -float(v[1])))


def mc_to_bl(v):
    """Exact inverse -90deg X rotation: Minecraft (X,Y-up,Z) -> Blender (X,Y,Z-up)."""
    return Vector((float(v[0]), -float(v[2]), float(v[1])))


def normalize_anim_track(tr):
    out = dict(tr)
    if "kind" not in out and "type" in out:
        out["kind"] = out.pop("type")
    if "axis_bl" not in out and "axis" in out:
        out["axis_bl"] = out.pop("axis")
    return out


def reset_scene():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    scene = bpy.context.scene
    scene.render.engine = "CYCLES"
    prefs = bpy.context.preferences.addons["cycles"].preferences
    has_gpu = False
    gpu_names = []
    for compute_type in ("OPTIX", "CUDA"):
        try:
            prefs.compute_device_type = compute_type
            prefs.get_devices()
            found = False
            for d in prefs.devices:
                use = (d.type == compute_type)
                d.use = use
                if use:
                    found = True
                    gpu_names.append(f"{d.name} ({d.type})")
            if found:
                has_gpu = True
                break
        except Exception:
            continue
    if os.environ.get("V5_DEVICE", "").upper() == "CPU":
        has_gpu = False
    scene.cycles.device = "GPU" if has_gpu else "CPU"
    scene.cycles.use_denoising = True
    # Blender 4.0 exposes denoising without the later enum value. Keep the
    # builder usable on both the Colab package and the 4.2 authoring build.
    if hasattr(scene.cycles, "denoiser"):
        try:
            scene.cycles.denoiser = "OPENIMAGEDENOISE"
        except (TypeError, ValueError):
            pass
    if hasattr(scene.cycles, "denoising_use_gpu"):
        scene.cycles.denoising_use_gpu = has_gpu
    scene.view_settings.view_transform = "AgX"
    print(f"🔧 Cycles initialized on {scene.cycles.device}: {gpu_names or ['CPU']}")
    return scene


def make_mc_material(name, tex_file, emissive=False, metallic=0.18, roughness=0.52, emission_strength=7.5):
    """Creates a crisp Closest-sampled Minecraft material linked to Frame-0 32x32 texture in TEX_DIR."""
    mat = bpy.data.materials.new(name)
    mat.use_nodes = True
    nt = mat.node_tree
    nt.nodes.clear()
    out = nt.nodes.new("ShaderNodeOutputMaterial")
    bsdf = nt.nodes.new("ShaderNodeBsdfPrincipled")
    bsdf.inputs["Metallic"].default_value = 0.0 if emissive else metallic
    bsdf.inputs["Roughness"].default_value = 0.25 if emissive else roughness

    tex_node = nt.nodes.new("ShaderNodeTexImage")
    img_path = os.path.join(TEX_DIR, tex_file)
    img = bpy.data.images.load(img_path, check_existing=True)
    tex_node.image = img
    tex_node.interpolation = "Closest"

    if emissive:
        nt.links.new(tex_node.outputs["Color"], bsdf.inputs["Base Color"])
        if "Emission Color" in bsdf.inputs:
            nt.links.new(tex_node.outputs["Color"], bsdf.inputs["Emission Color"])
            bsdf.inputs["Emission Strength"].default_value = emission_strength
    else:
        vc = nt.nodes.new("ShaderNodeVertexColor")
        vc.layer_name = "BakedAO"
        mix = nt.nodes.new("ShaderNodeMix")
        mix.data_type = "RGBA"
        mix.blend_type = "MULTIPLY"
        mix.inputs["Factor"].default_value = 0.82
        nt.links.new(tex_node.outputs["Color"], mix.inputs["A"])
        nt.links.new(vc.outputs["Color"], mix.inputs["B"])
        nt.links.new(mix.outputs["Result"], bsdf.inputs["Base Color"])

    nt.links.new(bsdf.outputs["BSDF"], out.inputs["Surface"])
    mat["mc_tex"] = f"arsenalgraft:textures/rift_core/monuments/{tex_file}"
    mat["mc_emissive"] = 1 if emissive else 0
    return mat


def load_v3_obj_data(obj_path):
    """Parses a commit 7c65123f7 V3 OBJ file (MC Y-up) into Blender Z-up parts with authored UVs."""
    verts_bl = []
    uvs_raw = []
    cur_obj = "default"
    cur_mat = "default"
    parts = {}
    with open(obj_path, "r", encoding="utf-8") as f:
        for line in f:
            s = line.strip()
            if not s or s.startswith("#"):
                continue
            tok = s.split()
            cmd = tok[0]
            if cmd == "v":
                x_mc, y_mc, z_mc = float(tok[1]), float(tok[2]), float(tok[3])
                verts_bl.append(Vector((x_mc, -z_mc, y_mc)))
            elif cmd == "vt":
                uvs_raw.append((float(tok[1]), float(tok[2])))
            elif cmd in ("o", "g"):
                cur_obj = tok[1]
            elif cmd == "usemtl":
                cur_mat = tok[1]
            elif cmd == "f":
                f_v = []
                f_uv = []
                for vx in tok[1:]:
                    sp = vx.split("/")
                    vi = int(sp[0]) - 1
                    uvi = int(sp[1]) - 1 if len(sp) > 1 and sp[1] else -1
                    f_v.append(vi)
                    f_uv.append(uvs_raw[uvi] if 0 <= uvi < len(uvs_raw) else (0.0, 0.0))
                parts.setdefault(cur_obj, []).append((f_v, f_uv, cur_mat))
    return verts_bl, parts


class PartBuilder:
    """Builds one rigged modular component with crisp, watertight hard-edge geometry."""

    def __init__(self, name, materials=None, parent=None, pivot_bl=(0.0, 0.0, 0.0),
                 pivot=None, anims=None, anim=None, ao_mode="world", tile_size=2.2,
                 cyl_anchor=None):
        self.name = name
        mats_src = materials if materials is not None else DEFAULT_MATERIALS
        self.materials = list(mats_src)
        self.mat_index_by_name = {
            (m if isinstance(m, str) else m.name): i
            for i, m in enumerate(self.materials)
        }
        self.parent = parent
        eff_piv = pivot if pivot is not None else pivot_bl
        self.pivot_bl = tuple(float(c) for c in eff_piv)
        raw_anims = anims if anims is not None else (anim or [])
        self.anims = [normalize_anim_track(a) for a in raw_anims]
        self.anim = self.anims
        self.ao_mode = ao_mode
        self.tile_size = float(tile_size)
        self.cyl_anchor = cyl_anchor or DEFAULT_CYL_ANCHOR
        self.verts = []
        self.faces = []
        self.face_mats = []
        self.face_uvs = []  # None -> auto world-box UV; list[(u,v)] -> preserved V3 UV
        self.shell_count = 0

    def set_anim(self, anim_list):
        self.anims = [normalize_anim_track(a) for a in (anim_list or [])]
        self.anim = self.anims

    def _resolve_mat(self, mat):
        if isinstance(mat, int):
            return mat
        if hasattr(mat, "name"):
            return self.mat_index_by_name[mat.name]
        return self.mat_index_by_name[str(mat)]

    def import_v3_faces(self, global_verts_bl, face_tuples):
        """Imports preserved V3 faces [(f_v, f_uv, mat_name), ...] without altering outward winding or UVs."""
        local_map = {}
        for f_v, f_uv, mat_name in face_tuples:
            if len(f_v) < 3:
                continue
            mapped = []
            for vi in f_v:
                if vi not in local_map:
                    local_map[vi] = len(self.verts)
                    self.verts.append(global_verts_bl[vi].copy())
                mapped.append(local_map[vi])
            self.faces.append(tuple(mapped))
            self.face_mats.append(self._resolve_mat(mat_name))
            self.face_uvs.append(list(f_uv))

    @staticmethod
    def _signed_volume(verts, faces):
        vol = 0.0
        for f in faces:
            if len(f) < 3:
                continue
            v0 = verts[f[0]]
            for i in range(1, len(f) - 1):
                v1 = verts[f[i]]
                v2 = verts[f[i + 1]]
                vol += v0.dot(v1.cross(v2)) / 6.0
        return vol

    def add_shell(self, raw_verts, raw_faces, mat, face_mats=None):
        """Appends one watertight shell, auto-fixing winding if signed volume < 0."""
        vlist = [Vector(v) for v in raw_verts]
        flist = [tuple(f) for f in raw_faces if len(f) >= 3]
        if not vlist or not flist:
            return
        if self._signed_volume(vlist, flist) < 0.0:
            flist = [tuple(reversed(f)) for f in flist]
        base = len(self.verts)
        self.verts.extend(vlist)
        if face_mats is not None:
            resolved = [self._resolve_mat(m) for m in face_mats]
            for f, m in zip(flist, resolved):
                self.faces.append(tuple(base + idx for idx in f))
                self.face_mats.append(m)
                self.face_uvs.append(None)
        else:
            m_idx = self._resolve_mat(mat)
            for f in flist:
                self.faces.append(tuple(base + idx for idx in f))
                self.face_mats.append(m_idx)
                self.face_uvs.append(None)
        self.shell_count += 1

    def add_box(self, center, size, mat, rot_euler=(0.0, 0.0, 0.0), chamfer=0.0):
        sx, sy, sz = (float(size[0]), float(size[1]), float(size[2]))
        hx, hy, hz = sx * 0.5, sy * 0.5, sz * 0.5
        xf = Matrix.Translation(Vector(center)) @ Euler(rot_euler, "XYZ").to_matrix().to_4x4()
        if chamfer > 1e-4:
            c = min(float(chamfer), hx * 0.42, hy * 0.42)
            prof = [
                (-hx + c, -hy), (hx - c, -hy), (hx, -hy + c), (hx, hy - c),
                (hx - c, hy), (-hx + c, hy), (-hx, hy - c), (-hx, -hy + c),
            ]
            self.add_extruded_polygon(prof, -hz, hz, mat, xf=xf)
        else:
            prof = [(-hx, -hy), (hx, -hy), (hx, hy), (-hx, hy)]
            self.add_extruded_polygon(prof, -hz, hz, mat, xf=xf)

    def add_extruded_polygon(self, profile_2d, z0, z1, mat, xf=None, side_mats=None, bottom_mat=None, top_mat=None):
        n = len(profile_2d)
        assert n >= 3
        verts = [Vector((p[0], p[1], z0)) for p in profile_2d] + [Vector((p[0], p[1], z1)) for p in profile_2d]
        if xf is not None:
            verts = [xf @ v for v in verts]
        faces = [tuple(reversed(range(n))), tuple(range(n, 2 * n))]
        fmats = [bottom_mat if bottom_mat is not None else mat, top_mat if top_mat is not None else mat]
        for i in range(n):
            ni = (i + 1) % n
            faces.append((i, ni, n + ni, n + i))
            fmats.append(side_mats[i] if side_mats is not None else mat)
        self.add_shell(verts, faces, mat, face_mats=fmats)

    def add_loft(self, rings, mat, band_mats=None, bottom_mat=None, top_mat=None, cap_bottom=True, cap_top=True):
        n = len(rings[0])
        num_r = len(rings)
        verts = [Vector(p) for ring in rings for p in ring]
        faces = []
        fmats = []
        if cap_bottom:
            faces.append(tuple(reversed(range(n))))
            fmats.append(bottom_mat if bottom_mat is not None else (band_mats[0] if band_mats else mat))
        for ri in range(num_r - 1):
            lo, hi = ri * n, (ri + 1) * n
            bm = band_mats[ri] if band_mats is not None else mat
            for j in range(n):
                nj = (j + 1) % n
                faces.append((lo + j, lo + nj, hi + nj, hi + j))
                fmats.append(bm)
        if cap_top:
            faces.append(tuple(range((num_r - 1) * n, num_r * n)))
            fmats.append(top_mat if top_mat is not None else (band_mats[-1] if band_mats else mat))
        self.add_shell(verts, faces, mat, face_mats=fmats)

    def _add_centered_cylinder(self, center, r_bot, r_top, height, sides, mat, rot_euler=(0.0, 0.0, 0.0), angle_offset=0.0):
        xf = Matrix.Translation(Vector(center)) @ Euler(rot_euler, "XYZ").to_matrix().to_4x4()
        hz = height * 0.5
        r0 = [xf @ Vector((r_bot * math.cos(angle_offset + i * TWO_PI / sides),
                           r_bot * math.sin(angle_offset + i * TWO_PI / sides), -hz)) for i in range(sides)]
        r1 = [xf @ Vector((r_top * math.cos(angle_offset + i * TWO_PI / sides),
                           r_top * math.sin(angle_offset + i * TWO_PI / sides), hz)) for i in range(sides)]
        self.add_loft([r0, r1], mat)

    def add_polygonal_cylinder(self, center, r_bot, r_top, height, sides, mat, rot_euler=(0.0, 0.0, 0.0), angle_offset=0.0):
        xf = Matrix.Translation(Vector(center)) @ Euler(rot_euler, "XYZ").to_matrix().to_4x4()
        if self.cyl_anchor == "bottom":
            z0, z1 = 0.0, float(height)
        else:
            z0, z1 = -height * 0.5, height * 0.5
        r0 = [xf @ Vector((r_bot * math.cos(angle_offset + i * TWO_PI / sides),
                           r_bot * math.sin(angle_offset + i * TWO_PI / sides), z0)) for i in range(sides)]
        r1 = [xf @ Vector((r_top * math.cos(angle_offset + i * TWO_PI / sides),
                           r_top * math.sin(angle_offset + i * TWO_PI / sides), z1)) for i in range(sides)]
        self.add_loft([r0, r1], mat)

    def add_octagonal_ring(self, center, radius, radial_w, height, segs, mat, chamfer=0.04, rot_euler=(0.0, 0.0, 0.0)):
        hw, hh = radial_w * 0.5, height * 0.5
        c = min(float(chamfer), hw * 0.42, hh * 0.42)
        sec = [
            (-hw + c, -hh), (hw - c, -hh), (hw, -hh + c), (hw, hh - c),
            (hw - c, hh), (-hw + c, hh), (-hw, hh - c), (-hw, -hh + c),
        ] if c > 1e-4 else [(-hw, -hh), (hw, -hh), (hw, hh), (-hw, hh)]
        k = len(sec)
        xf = Matrix.Translation(Vector(center)) @ Euler(rot_euler, "XYZ").to_matrix().to_4x4()
        verts = []
        for i in range(segs):
            a = i * TWO_PI / segs
            ca, sa = math.cos(a), math.sin(a)
            for dr, dz in sec:
                rr = radius + dr
                verts.append(xf @ Vector((rr * ca, rr * sa, dz)))
        faces = []
        for i in range(segs):
            ni = (i + 1) % segs
            for j in range(k):
                nj = (j + 1) % k
                faces.append((i * k + j, ni * k + j, ni * k + nj, i * k + nj))
        self.add_shell(verts, faces, mat)

    def add_precision_gear(self, center, r_inner, r_outer, thickness, teeth, tooth_depth,
                           spokes, spoke_w, hub_r, rim_mat, tooth_mat=None, spoke_mat=None,
                           hub_mat=None, rot_euler=(0.0, 0.0, 0.0)):
        t_mat = tooth_mat if tooth_mat is not None else rim_mat
        s_mat = spoke_mat if spoke_mat is not None else rim_mat
        h_mat = hub_mat if hub_mat is not None else t_mat
        r_mid = 0.5 * (r_inner + r_outer)
        rad_w = max(0.08, r_outer - r_inner)
        segs = max(16, teeth * 2)
        self.add_octagonal_ring(center, r_mid, rad_w, thickness, segs, rim_mat, chamfer=min(0.04, thickness * 0.16), rot_euler=rot_euler)

        xf_root = Matrix.Translation(Vector(center)) @ Euler(rot_euler, "XYZ").to_matrix().to_4x4()
        pitch = TWO_PI * r_outer / max(4, teeth)
        tw_base = pitch * 0.48
        tw_tip = pitch * 0.28
        hz = thickness * 0.46
        for i in range(teeth):
            a = i * TWO_PI / teeth
            xf = xf_root @ Matrix.Rotation(a, 4, "Z")
            r0 = r_outer - 0.04
            r1 = r_outer + tooth_depth
            prof = [(r0, -tw_base * 0.5), (r1, -tw_tip * 0.5), (r1, tw_tip * 0.5), (r0, tw_base * 0.5)]
            self.add_extruded_polygon(prof, -hz, hz, t_mat, xf=xf)

        for i in range(spokes):
            a = i * TWO_PI / spokes
            xf = xf_root @ Matrix.Rotation(a, 4, "Z")
            r0 = max(0.05, hub_r * 0.72)
            r1 = r_inner + 0.06
            prof = [(r0, -spoke_w * 0.5), (r1, -spoke_w * 0.42), (r1, spoke_w * 0.42), (r0, spoke_w * 0.5)]
            self.add_extruded_polygon(prof, -thickness * 0.34, thickness * 0.34, s_mat, xf=xf)

        # Hub always centered around gear plane regardless of cyl_anchor
        self._add_centered_cylinder(center, hub_r, hub_r, thickness * 1.25, 12, h_mat, rot_euler=rot_euler)
        self._add_centered_cylinder(center, hub_r * 0.55, hub_r * 0.55, thickness * 1.65, 8, rim_mat, rot_euler=rot_euler)

    def add_segmented_rib(self, points, radii, sides, mat, oval=(1.0, 1.0), twist=0.0):
        pts = [Vector(p) for p in points]
        n = len(pts)
        assert n >= 2
        rads = [float(radii)] * n if isinstance(radii, (int, float)) else [float(r) for r in radii]
        tans = []
        for i in range(n):
            t = (pts[1] - pts[0]) if i == 0 else ((pts[-1] - pts[-2]) if i == n - 1 else (pts[i + 1] - pts[i - 1]))
            tans.append(t.normalized() if t.length > 1e-6 else Vector((0, 0, 1)))
        up = Vector((0, 0, 1)) if abs(tans[0].z) < 0.92 else Vector((1, 0, 0))
        u = tans[0].cross(up).normalized()
        v = tans[0].cross(u).normalized()
        rings = []
        for i in range(n):
            if i > 0:
                u = (tans[i - 1].rotation_difference(tans[i]) @ u).normalized()
                v = tans[i].cross(u).normalized()
            tw = twist * (i / max(1, n - 1))
            ct, st = math.cos(tw), math.sin(tw)
            uu, vv = u * ct + v * st, -u * st + v * ct
            rad = max(1e-4, rads[i])
            ring = []
            for s in range(sides):
                a = s * TWO_PI / sides + math.pi / sides
                ring.append(pts[i] + uu * (math.cos(a) * rad * oval[0]) + vv * (math.sin(a) * rad * oval[1]))
            rings.append(ring)
        self.add_loft(rings, mat)

    def add_faceted_crystal(self, base_pos, direction, length, radius, facets, mat, double_ended=False, mid_ratio=0.35):
        """Adds a razor-crisp flat-faceted single or double-ended crystal spanning base_pos -> base_pos + d * length."""
        d = Vector(direction).normalized()
        up = Vector((0, 0, 1)) if abs(d.z) < 0.92 else Vector((1, 0, 0))
        u = d.cross(up).normalized()
        v = d.cross(u).normalized()
        bp = Vector(base_pos)
        if double_ended:
            lo_r = max(0.14, min(0.72, mid_ratio - 0.13))
            hi_r = max(lo_r + 0.10, min(0.88, mid_ratio + 0.13))
            verts = [bp, bp + d * length]
            for i in range(facets):
                a = i * TWO_PI / facets
                verts.append(bp + d * (length * lo_r) + (u * math.cos(a) + v * math.sin(a)) * (radius * 0.94))
            for i in range(facets):
                a = i * TWO_PI / facets + math.pi / facets * 0.25
                verts.append(bp + d * (length * hi_r) + (u * math.cos(a) + v * math.sin(a)) * radius)
            faces = []
            for i in range(facets):
                ni = (i + 1) % facets
                lo0, lo1 = 2 + i, 2 + ni
                hi0, hi1 = 2 + facets + i, 2 + facets + ni
                faces.append((0, lo1, lo0))
                faces.append((lo0, lo1, hi1, hi0))
                faces.append((hi0, hi1, 1))
            self.add_shell(verts, faces, mat)
        else:
            verts = [bp + d * length]
            for i in range(facets):
                a = i * TWO_PI / facets
                verts.append(bp + (u * math.cos(a) + v * math.sin(a)) * (radius * 0.80))
            for i in range(facets):
                a = i * TWO_PI / facets
                verts.append(bp + d * (length * mid_ratio) + (u * math.cos(a) + v * math.sin(a)) * radius)
            faces = [tuple(reversed(range(1, 1 + facets)))]
            for i in range(facets):
                ni = (i + 1) % facets
                b0, b1 = 1 + i, 1 + ni
                m0, m1 = 1 + facets + i, 1 + facets + ni
                faces.append((b0, b1, m1, m0))
                faces.append((m0, m1, 0))
            self.add_shell(verts, faces, mat)

    def build_object(self):
        """Finalizes into a flat-shaded Blender Object preserving V3 UVs on V3 faces and 14.5 px/blk UVs on V5 faces."""
        raw_anims = self.anims if self.anims else getattr(self, "anim", [])
        norm_anims = [normalize_anim_track(a) for a in (raw_anims or [])]

        mesh = bpy.data.meshes.new(self.name)
        mesh.from_pydata([tuple(v) for v in self.verts], [], self.faces)
        for m in self.materials:
            mesh.materials.append(bpy.data.materials[m] if isinstance(m, str) else m)
        for poly, m_idx in zip(mesh.polygons, self.face_mats):
            poly.material_index = m_idx
            poly.use_smooth = False
        mesh.update()

        uv_layer = mesh.uv_layers.new(name="UVMap").data
        scale = 1.0 / max(1e-4, self.tile_size)
        verts = mesh.vertices
        for pi, poly in enumerate(mesh.polygons):
            pre_uv = self.face_uvs[pi] if pi < len(self.face_uvs) else None
            if pre_uv is not None and len(pre_uv) == len(poly.loop_indices):
                for k, li in enumerate(poly.loop_indices):
                    uv_layer[li].uv = pre_uv[k]
            else:
                n = poly.normal
                ax, ay, az = abs(n.x), abs(n.y), abs(n.z)
                for li in poly.loop_indices:
                    p = verts[mesh.loops[li].vertex_index].co
                    if az >= ax and az >= ay:
                        u, v = p.x * scale, p.y * scale
                    elif ax >= ay:
                        u, v = p.y * scale, p.z * scale
                    else:
                        u, v = p.x * scale, p.z * scale
                    uv_layer[li].uv = (u, v)

        obj = bpy.data.objects.new(self.name, mesh)
        bpy.context.scene.collection.objects.link(obj)
        obj["rig_parent"] = self.parent or "none"
        obj["rig_pivot_bl"] = list(self.pivot_bl)
        obj["rig_anims"] = json.dumps(norm_anims)
        obj["ao_mode"] = self.ao_mode
        return obj


def bake_cycles_optix_vertex_ao(part_objects, samples=4, ao_samples=8, ao_distance=3.4):
    if os.environ.get("V5_SKIP_AO", "0") == "1":
        for obj in part_objects:
            attrs = obj.data.color_attributes
            if "BakedAO" not in attrs:
                attrs.new(name="BakedAO", type="FLOAT_COLOR", domain="CORNER")
            for color in attrs["BakedAO"].data:
                color.color = (1.0, 1.0, 1.0, 1.0)
        print("⚠️ V5_SKIP_AO=1: using neutral vertex AO for geometry-only export")
        return
    scene = bpy.context.scene
    t0 = time.perf_counter()
    old_samples = scene.cycles.samples
    scene.cycles.samples = samples
    scene.render.bake.target = "VERTEX_COLORS"
    scene.render.bake.use_pass_direct = False
    scene.render.bake.use_pass_indirect = False

    def make_ao_mat(only_local, min_floor):
        m = bpy.data.materials.new(f"_AO_V5_{only_local}")
        m.use_nodes = True
        nt = m.node_tree
        nt.nodes.clear()
        out = nt.nodes.new("ShaderNodeOutputMaterial")
        emit = nt.nodes.new("ShaderNodeEmission")
        ao = nt.nodes.new("ShaderNodeAmbientOcclusion")
        ao.samples = ao_samples
        ao.only_local = only_local
        ao.inputs["Distance"].default_value = ao_distance

        pw = nt.nodes.new("ShaderNodeMath")
        pw.operation = "POWER"
        pw.inputs[1].default_value = 1.40
        nt.links.new(ao.outputs["AO"], pw.inputs[0])

        rm = nt.nodes.new("ShaderNodeMapRange")
        rm.inputs["From Min"].default_value = 0.0
        rm.inputs["From Max"].default_value = 1.0
        rm.inputs["To Min"].default_value = min_floor
        rm.inputs["To Max"].default_value = 1.0
        nt.links.new(pw.outputs["Value"], rm.inputs["Value"])

        nt.links.new(rm.outputs["Result"], emit.inputs["Color"])
        nt.links.new(emit.outputs["Emission"], out.inputs["Surface"])
        return m

    mat_world = make_ao_mat(False, min_floor=0.38)
    mat_local = make_ao_mat(True, min_floor=0.46)

    saved_slots = {}
    for obj in part_objects:
        mats = obj.data.materials
        saved_slots[obj.name] = [mats[i] for i in range(len(mats))]
        if "BakedAO" not in obj.data.color_attributes:
            obj.data.color_attributes.new(name="BakedAO", type="FLOAT_COLOR", domain="CORNER")
        obj.data.color_attributes.active_color_name = "BakedAO"
        bake_mat = mat_local if obj.get("ao_mode", "world") == "self" else mat_world
        for i in range(len(mats)):
            mats[i] = bake_mat

    for obj in part_objects:
        bpy.ops.object.select_all(action="DESELECT")
        obj.select_set(True)
        bpy.context.view_layer.objects.active = obj
        bpy.ops.object.bake(type="EMIT")

    for obj in part_objects:
        mats = obj.data.materials
        for i, orig in enumerate(saved_slots[obj.name]):
            mats[i] = orig

    bpy.data.materials.remove(mat_world)
    bpy.data.materials.remove(mat_local)
    scene.cycles.samples = old_samples
    print(f"⚡ Cycles OPTIX Vertex-AO baked across {len(part_objects)} parts in {time.perf_counter()-t0:.2f}s")


def export_rigged_monument(base_name, part_objects, materials):
    os.makedirs(OUT_DIR, exist_ok=True)
    obj_path = os.path.join(OUT_DIR, f"{base_name}.obj")
    mtl_path = os.path.join(OUT_DIR, f"{base_name}.mtl")

    with open(mtl_path, "w", encoding="utf-8") as f:
        f.write("# Arsenal Graft V5 Modular High-Precision Animated Monument MTL\n")
        for m in materials:
            em = bool(m.get("mc_emissive", 0))
            ka = "1.0000 1.0000 1.0000" if em else "0.0000 0.0000 0.0000"
            f.write(f"newmtl {m.name}\n")
            f.write(f"Ka {ka}\nKd 1.0000 1.0000 1.0000\nKs 0.0000 0.0000 0.0000\nd 1.0000\n")
            f.write(f"map_Kd {m['mc_tex']}\n\n")

    v_off = vt_off = vn_off = 1
    total_polys = 0
    total_tris = 0
    mat_counts = {}
    ao_min, ao_max = 1.0, 0.0
    xs, ys, zs = [], [], []

    with open(obj_path, "w", encoding="utf-8") as f:
        f.write(f"# Arsenal Graft V5 Multi-Part Animated Monument: {base_name}\n")
        f.write(f"mtllib {base_name}.mtl\n")
        for obj in part_objects:
            parent = obj.get("rig_parent", "none")
            piv_mc = bl_to_mc(obj["rig_pivot_bl"])
            f.write(f"# rig_part {obj.name} parent={parent} pivot={piv_mc.x:.3f},{piv_mc.y:.3f},{piv_mc.z:.3f}\n")
            for raw_tr in json.loads(obj.get("rig_anims", "[]")):
                tr = normalize_anim_track(raw_tr)
                parts = [f"# rig_anim {obj.name} {tr['kind']}"]
                if "axis_bl" in tr:
                    amc = bl_to_mc(tr["axis_bl"])
                    parts.append(f"axis={amc.x:.3f},{amc.y:.3f},{amc.z:.3f}")
                if "scale_bl" in tr:
                    sx, sy, sz = tr["scale_bl"]
                    parts.append(f"scale={sx:.3f},{sz:.3f},{sy:.3f}")
                for k in ("speed", "amp", "freq", "phase", "bias", "min", "max", "wave", "activity"):
                    if k in tr:
                        val = tr[k]
                        parts.append(f"{k}={val:.3f}" if isinstance(val, float) else f"{k}={val}")
                f.write(" ".join(parts) + "\n")
        f.write("\n")

        for obj in part_objects:
            mesh = obj.data
            uv_layer = mesh.uv_layers.active.data if mesh.uv_layers.active else None
            ca = mesh.color_attributes.get("BakedAO")

            v_ao_sum = [0.0] * len(mesh.vertices)
            v_ao_cnt = [0] * len(mesh.vertices)
            if ca is not None:
                for li, loop in enumerate(mesh.loops):
                    vi = loop.vertex_index
                    col = ca.data[li].color
                    lum = max(0.0, min(1.0, (col[0] + col[1] + col[2]) / 3.0))
                    val = max(0.38, min(1.0, lum ** 0.55))
                    v_ao_sum[vi] += val
                    v_ao_cnt[vi] += 1

            f.write(f"o {obj.name}\n")
            for vi, v in enumerate(mesh.vertices):
                p_mc = bl_to_mc(v.co)
                xs.append(p_mc.x); ys.append(p_mc.y); zs.append(p_mc.z)
                ao_v = (v_ao_sum[vi] / v_ao_cnt[vi]) if v_ao_cnt[vi] > 0 else 1.0
                ao_min = min(ao_min, ao_v); ao_max = max(ao_max, ao_v)
                f.write(f"v {p_mc.x:.3f} {p_mc.y:.3f} {p_mc.z:.3f} {ao_v:.2f} {ao_v:.2f} {ao_v:.2f}\n")

            for loop in mesh.loops:
                u, v = uv_layer[loop.index].uv if uv_layer else (0.0, 0.0)
                f.write(f"vt {u:.3f} {v:.3f}\n")

            for poly in mesh.polygons:
                n_mc = bl_to_mc(poly.normal)
                if n_mc.length > 1e-5:
                    n_mc.normalize()
                else:
                    n_mc = Vector((0, 1, 0))
                f.write(f"vn {n_mc.x:.2f} {n_mc.y:.2f} {n_mc.z:.2f}\n")

            by_mat = {}
            for pi, poly in enumerate(mesh.polygons):
                m_idx = poly.material_index
                mat_name = mesh.materials[m_idx].name if m_idx < len(mesh.materials) else materials[0].name
                by_mat.setdefault(mat_name, []).append((pi, poly))

            for mat_name, items in by_mat.items():
                f.write(f"usemtl {mat_name}\n")
                for pi, poly in items:
                    n_idx = pi + vn_off
                    loops = list(poly.loop_indices)
                    if len(loops) <= 4:
                        toks = [f"{mesh.loops[li].vertex_index + v_off}/{li + vt_off}/{n_idx}" for li in loops]
                        f.write("f " + " ".join(toks) + "\n")
                        total_polys += 1
                        tris_here = max(1, len(loops) - 2)
                        total_tris += tris_here
                        mat_counts[mat_name] = mat_counts.get(mat_name, 0) + tris_here
                    else:
                        l0 = loops[0]
                        for k in range(1, len(loops) - 1):
                            la, lb = loops[k], loops[k + 1]
                            f.write(
                                f"f {mesh.loops[l0].vertex_index + v_off}/{l0 + vt_off}/{n_idx} "
                                f"{mesh.loops[la].vertex_index + v_off}/{la + vt_off}/{n_idx} "
                                f"{mesh.loops[lb].vertex_index + v_off}/{lb + vt_off}/{n_idx}\n"
                            )
                            total_polys += 1
                            total_tris += 1
                            mat_counts[mat_name] = mat_counts.get(mat_name, 0) + 1

            v_off += len(mesh.vertices)
            vt_off += len(mesh.loops)
            vn_off += len(mesh.polygons)

    kb = os.path.getsize(obj_path) / 1024.0
    print(f"📦 Exported {base_name}.obj ({kb:.0f} KB | {len(part_objects)} parts | {total_polys:,} faces / {total_tris:,} tris | AO=[{ao_min:.2f},{ao_max:.2f}] | MC X=[{min(xs):.2f},{max(xs):.2f}] Y=[{min(ys):.2f},{max(ys):.2f}] Z=[{min(zs):.2f},{max(zs):.2f}])")
    print("🎨 Material tri breakdown:", mat_counts)
    return obj_path, mtl_path


def _piston_wave(cycle):
    p = cycle % 1.0
    if p < 0.16:
        u = p / 0.16
        return u * u * (3.0 - 2.0 * u)
    if p < 0.26:
        return 1.0
    if p < 0.84:
        u = (p - 0.26) / 0.58
        return 1.0 - (u * u * (3.0 - 2.0 * u))
    return 0.0


def _cardiac_wave(cycle):
    p = cycle % 1.0
    lub = math.exp(-((p - 0.15) / 0.058) ** 2)
    dub = math.exp(-((p - 0.34) / 0.080) ** 2) * 0.62
    return min(1.0, lub + dub)


def _sample_wave(wave, sec, freq, phase):
    if wave == "piston":
        return _piston_wave(sec * freq + phase / TWO_PI)
    if wave == "cardiac":
        return _cardiac_wave(sec * freq + phase / TWO_PI)
    return math.sin(sec * freq * TWO_PI + phase)


def pose_parts_at_time(part_objects, sec, activity=0.95, danger=False):
    by_name = {o.name: o for o in part_objects}
    world_mats = {}
    speed_mul = 1.45 if danger else (0.85 + activity * 0.30)
    amp_mul = 1.18 if danger else (0.88 + activity * 0.18)

    def eval_obj(obj):
        if obj.name in world_mats:
            return world_mats[obj.name]
        pname = obj.get("rig_parent", "none")
        pmat = eval_obj(by_name[pname]) if (pname != "none" and pname in by_name) else Matrix.Identity(4)
        anims = [normalize_anim_track(a) for a in json.loads(obj.get("rig_anims", "[]"))]
        if not anims:
            world_mats[obj.name] = pmat
            obj.matrix_world = pmat
            return pmat

        piv = Vector(obj["rig_pivot_bl"])
        tx = ty = tz = 0.0
        sx = sy = sz = 1.0
        rot_m = Matrix.Identity(4)
        for tr in anims:
            t_eff = sec * speed_mul if tr.get("activity", True) else sec
            kind = tr["kind"]
            wave = tr.get("wave", "sine")
            if kind == "bob":
                w = _sample_wave(wave, t_eff, tr.get("freq", 0.25), tr.get("phase", 0.0))
                ax = Vector(tr["axis_bl"])
                d = tr.get("amp", 0.0) * amp_mul * w
                tx += ax.x * d; ty += ax.y * d; tz += ax.z * d
            elif kind == "pulse":
                w = _sample_wave(wave, t_eff, tr.get("freq", 0.25), tr.get("phase", 0.0))
                sc = tr["scale_bl"]
                s = amp_mul * w
                sx *= 1.0 + sc[0] * s; sy *= 1.0 + sc[1] * s; sz *= 1.0 + sc[2] * s
            elif kind == "spin":
                deg = tr.get("phase", 0.0) + t_eff * tr.get("speed", 0.0)
                ax = Vector(tr["axis_bl"]).normalized()
                rot_m = rot_m @ Matrix.Rotation(math.radians(deg), 4, ax)
            elif kind == "sway":
                w = _sample_wave(wave, t_eff, tr.get("freq", 0.25), tr.get("phase", 0.0))
                deg = tr.get("bias", 0.0) + tr.get("amp", 0.0) * amp_mul * w
                ax = Vector(tr["axis_bl"]).normalized()
                rot_m = rot_m @ Matrix.Rotation(math.radians(deg), 4, ax)

        scale_m = Matrix.Diagonal((sx, sy, sz, 1.0))
        local = Matrix.Translation(piv + Vector((tx, ty, tz))) @ rot_m @ scale_m @ Matrix.Translation(-piv)
        wmat = pmat @ local
        world_mats[obj.name] = wmat
        obj.matrix_world = wmat
        return wmat

    for o in part_objects:
        eval_obj(o)


def render_studio_frames(base_name, part_objects, target_z=5.4, cam_dist=20.5,
                         motion_times=(0.0, 0.45, 1.15), night_bg=(0.012, 0.016, 0.028),
                         day_bg=(0.45, 0.62, 0.86), show_ground=True):
    if os.environ.get("V5_SKIP_RENDER", "0") == "1":
        print(f"⚠️ V5_SKIP_RENDER=1: skipped studio renders for {base_name}")
        return
    os.makedirs(RENDER_DIR, exist_ok=True)
    scene = bpy.context.scene
    is_gpu = (scene.cycles.device == 'GPU')
    scene.cycles.samples = 48 if is_gpu else 14
    scene.cycles.max_bounces = 6 if is_gpu else 3
    scene.render.resolution_x = 640 if is_gpu else 560
    scene.render.resolution_y = 480 if is_gpu else 420
    scene.render.image_settings.file_format = "PNG"

    if show_ground:
        bpy.ops.mesh.primitive_plane_add(size=80, location=(0, 0, -0.02))
        gnd = bpy.context.active_object
        gm = bpy.data.materials.new("_StudioGround")
        gm.use_nodes = True
        bsdf = gm.node_tree.nodes.get("Principled BSDF")
        bsdf.inputs["Base Color"].default_value = (0.14, 0.16, 0.14, 1.0)
        bsdf.inputs["Roughness"].default_value = 0.88
        gnd.data.materials.append(gm)

    world = bpy.data.worlds.new("_StudioWorld")
    scene.world = world
    world.use_nodes = True
    bg = world.node_tree.nodes.get("Background")

    sun_data = bpy.data.lights.new("Sun", type="SUN")
    sun_data.energy = 3.6
    sun_obj = bpy.data.objects.new("Sun", sun_data)
    scene.collection.objects.link(sun_obj)
    sun_obj.rotation_euler = (math.radians(52), math.radians(15), math.radians(-35))

    rim_data = bpy.data.lights.new("Rim", type="AREA")
    rim_data.energy = 2000
    rim_data.size = 8.0
    rim_data.color = (0.72, 0.86, 1.0)
    rim_obj = bpy.data.objects.new("Rim", rim_data)
    scene.collection.objects.link(rim_obj)
    rim_obj.location = (-12, 12, 12)
    rim_obj.rotation_euler = (Vector((0, 0, target_z)) - rim_obj.location).to_track_quat("-Z", "Y").to_euler()

    cam_data = bpy.data.cameras.new("StudioCam")
    cam_data.lens = 36
    cam_obj = bpy.data.objects.new("StudioCam", cam_data)
    scene.collection.objects.link(cam_obj)
    scene.camera = cam_obj

    t0, t1, t2 = motion_times
    shots = [
        (f"Hero 3/4 Day (t={t0:.2f}s)",  (cam_dist*0.72, -cam_dist*0.72, target_z + 4.0), (0, 0, target_z), t0, True),
        ("Detail Close-Up",              (cam_dist*0.42, -cam_dist*0.44, 2.25),           (0, 0, target_z + 0.2), t1, True),
        ("Hero Night Emissive",          (cam_dist*0.72, -cam_dist*0.72, target_z + 4.0), (0, 0, target_z), t1, False),
        (f"Motion Pose A (t={t0:.2f}s)", (cam_dist*0.64, -cam_dist*0.78, target_z + 2.4), (0, 0, target_z), t0, True),
        (f"Motion Pose B (t={t1:.2f}s)", (cam_dist*0.64, -cam_dist*0.78, target_z + 2.4), (0, 0, target_z), t1, True),
        (f"Motion Pose C (t={t2:.2f}s)", (cam_dist*0.64, -cam_dist*0.78, target_z + 2.4), (0, 0, target_z), t2, True),
    ]

    meta = []
    ts = time.perf_counter()
    for idx, (label, loc, tgt, sec, is_day) in enumerate(shots):
        pose_parts_at_time(part_objects, sec, activity=0.95, danger=False)
        if is_day:
            bg.inputs["Color"].default_value = (*day_bg, 1.0)
            bg.inputs["Strength"].default_value = 0.90
            sun_data.energy = 3.8
            rim_data.energy = 1600
        else:
            bg.inputs["Color"].default_value = (*night_bg, 1.0)
            bg.inputs["Strength"].default_value = 0.22
            sun_data.energy = 0.16
            rim_data.energy = 900
        cam_obj.location = Vector(loc)
        cam_obj.rotation_euler = (Vector(tgt) - cam_obj.location).to_track_quat("-Z", "Y").to_euler()
        p = os.path.join(RENDER_DIR, f"{base_name}_v5_shot_{idx}.png")
        scene.render.filepath = p
        bpy.ops.render.render(write_still=True)
        meta.append({"path": p, "label": label})

    with open(os.path.join(RENDER_DIR, f"{base_name}_v5_shots.json"), "w", encoding="utf-8") as f:
        json.dump(meta, f, indent=2)
    print(f"📸 OPTIX rendered 6 studio+motion frames for {base_name} in {time.perf_counter()-ts:.1f}s")
