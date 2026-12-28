package com.arsenalgraft.client.rift;

import com.arsenalgraft.rift.RiftRitualRoute;
import com.arsenalgraft.rift.model.CoreModelShape;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RiftCorePartTemplateTest {
    @Test
    void visiblePartsKeepAuthoredOrderWithinEachPass() {
        var solid = part("solid", 0xFFFFFFFF, false, "iron", "layered_solid", "double_sided");
        var glow = part("glow", 0xFFFFFFFF, true, "iron");
        var hidden = part("hidden", 0x00FFFFFF, true, "iron");
        var page = part("page", 0xFFFFFFFF, true, "floating_page_runes");
        var facet = part("facet", 0xFFFFFFFF, false, "glowing_facet");
        var web = part("web", 0xFFFFFFFF, false, "tissue", "membrane");
        var glass = part("glass", 0x80FFFFFF, false, "iron");
        var core = new RiftCorePartTemplate.Core(RiftRitualRoute.VisualSide.MAGIC,
                List.of(page, glow, solid, hidden, glass, web, facet));

        assertEquals(List.of(List.of(solid), List.of(glow), List.of(page, glass, web, facet)),
                core.passes.stream().map(pass -> pass.stream().map(RiftCorePartTemplate.RenderPart::part).toList()).toList());
        var opaque = core.passes.get(0).getFirst();
        assertTrue(opaque.layeredSolid() && opaque.noCull());
        assertEquals(opaque.textureSlot(), core.passes.get(1).getFirst().textureSlot());
        assertTrue(core.passes.get(2).getFirst().noCull());
        assertEquals(CoreModelShape.MEMBRANE, core.passes.get(2).get(2).shape());
    }

    private static RiftCorePartTemplate.Part part(String group, int color, boolean bright, String texture, String... tags) {
        return new RiftCorePartTemplate.Part(group, "steel", color, bright,
                ResourceLocation.withDefaultNamespace("textures/" + texture + ".png"),
                0, 0, 0, 1, 1, 1, 0, 0, 0, Set.of(tags));
    }

    @Test
    void heartSacFacesPointAlongTheirLightingNormals() {
        var format = DefaultVertexFormat.NEW_ENTITY;
        int stride = format.getVertexSize();
        try (var storage = new ByteBufferBuilder(18 * 12 * 4 * stride)) {
            var builder = new BufferBuilder(storage, VertexFormat.Mode.QUADS, format);
            CoreVfxMesh.organicHeartSac(new PoseStack().last(), builder, 0, 0, 0, 1.42f, 1.24f, 1.18f,
                    5, 0.22f, 0.4f, 210, 186, 188, 255, 0);
            try (var mesh = builder.buildOrThrow()) {
                assertEquals(18 * 12 * 4, mesh.drawState().vertexCount());
                var vertices = mesh.vertexBuffer();
                for (int i = 0; i < mesh.drawState().vertexCount(); i += 4) {
                    int pos = i * stride + format.getOffset(VertexFormatElement.POSITION);
                    var a = new Vector3f(pos, vertices);
                    var ab = new Vector3f(pos + stride, vertices).sub(a);
                    var ac = new Vector3f(pos + 2 * stride, vertices).sub(a);
                    var ad = new Vector3f(pos + 3 * stride, vertices).sub(a);
                    int normal = i * stride + format.getOffset(VertexFormatElement.NORMAL);
                    var outward = new Vector3f(vertices.get(normal), vertices.get(normal + 1), vertices.get(normal + 2));
                    assertTrue(ab.cross(ac).add(ac.cross(ad)).dot(outward) > 0, "quad " + i / 4);
                }
            }
        }
    }

    @Test
    void expandsRadialRepeatIntoRotatedParts() {
        var root = JsonParser.parseString("""
                {
                  "cores": {
                    "mechanical": [
                      {
                        "group": "ports",
                        "material": "steel",
                        "tags": ["port"],
                        "repeat": {
                          "count": 4,
                          "parts": [
                            { "at": [0.0, 2.0, 4.0], "size": [1.0, 1.0, 1.0] }
                          ]
                        }
                      }
                    ]
                  }
                }
                """).getAsJsonObject();

        Map<RiftRitualRoute.VisualSide, RiftCorePartTemplate.Core> cores = RiftCorePartTemplate.parse(root);
        RiftCorePartTemplate.Core mechanical = cores.get(RiftRitualRoute.VisualSide.MECHANICAL);

        assertEquals(4, mechanical.parts().size());
        assertTrue(mechanical.parts().stream().allMatch(part -> part.hasTag("port")));
        assertTrue(mechanical.parts().stream().anyMatch(part -> Math.abs(part.x() + 4.0F) < 0.001F));
        assertTrue(mechanical.parts().stream().anyMatch(part -> Math.abs(part.z() - 4.0F) < 0.001F));
    }

    @Test
    void inheritsLightAndMaterialWithinGroups() {
        var root = JsonParser.parseString("""
                {
                  "cores": {
                    "magic": [
                      {
                        "group": "glyphs",
                        "material": "magic_flow",
                        "light": "full_bright",
                        "tags": ["vessel"],
                        "repeat": {
                          "count": 2,
                          "parts": [
                            { "at": [0.0, 4.0, 1.0], "size": [0.2, 1.0, 0.2] }
                          ]
                        }
                      }
                    ]
                  }
                }
                """).getAsJsonObject();

        RiftCorePartTemplate.Core magic = RiftCorePartTemplate.parse(root)
                .get(RiftRitualRoute.VisualSide.MAGIC);

        assertEquals(2, magic.parts().size());
        assertTrue(magic.parts().stream().allMatch(RiftCorePartTemplate.Part::fullBright));
        assertTrue(magic.parts().stream().allMatch(part -> part.hasTag("vessel")));
    }

    @Test
    void expandsModularResourceReferencesWithOffsetsAndRepeatYaw() {
        var root = JsonParser.parseString("""
                {
                  "modularResources": {
                    "base_resource": {
                      "groups": [
                        {
                          "group": "base marker",
                          "material": "arcane_dark",
                          "tags": ["base"],
                          "at": [0.0, 1.0, 1.0],
                          "size": [0.5, 0.5, 0.5]
                        }
                      ]
                    },
                    "assembly_resource": {
                      "groups": [
                        {
                          "tags": ["assembly"],
                          "repeat": {
                            "count": 2,
                            "parts": [
                              { "resourceRef": "base_resource", "offset": [0.0, 1.0, 2.0] }
                            ]
                          }
                        }
                      ]
                    }
                  }
                }
                """).getAsJsonObject();

        RiftCorePartTemplate.Core assembly = RiftCorePartTemplate.parseModularResources(root)
                .get("assembly_resource");

        assertEquals(2, assembly.parts().size());
        assertTrue(assembly.parts().stream().allMatch(part -> part.hasTag("base")));
        assertTrue(assembly.parts().stream().allMatch(part -> part.hasTag("assembly")));
        assertTrue(assembly.parts().stream().allMatch(part -> Math.abs(part.y() - 2.0F) < 0.001F));
        assertTrue(assembly.parts().stream().anyMatch(part -> Math.abs(part.z() - 3.0F) < 0.001F));
        assertTrue(assembly.parts().stream().anyMatch(part -> Math.abs(part.z() + 3.0F) < 0.001F));
    }

    @Test
    void rejectsArtAuditFieldsInRuntimeSideCores() {
        var root = JsonParser.parseString("""
                {
                  "cores": {
                    "magic": [
                      {
                        "group": "concept leakage",
                        "material": "magic",
                        "reference": "docs/concepts/magic-core/example.png",
                        "at": [0.0, 1.0, 1.0],
                        "size": [0.5, 0.5, 0.5]
                      }
                    ]
                  }
                }
                """).getAsJsonObject();

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> RiftCorePartTemplate.parse(root));

        assertTrue(exception.getMessage().contains("riftCore.cores.magic"));
        assertTrue(exception.getMessage().contains("art-audit data"));
    }

    @Test
    void rejectsInGameArtAuditCropInRuntimeCoreResources() {
        var root = JsonParser.parseString("""
                {
                  "cores": {
                    "magic": [
                      {
                        "group": "in game crop leakage",
                        "material": "magic",
                        "inGameCrop": [0, 0, 32, 32],
                        "at": [0.0, 1.0, 1.0],
                        "size": [0.5, 0.5, 0.5]
                      }
                    ]
                  }
                }
                """).getAsJsonObject();

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> RiftCorePartTemplate.parse(root));

        assertTrue(exception.getMessage().contains("inGameCrop"));
        assertTrue(exception.getMessage().contains("art-audit data"));
    }

    @Test
    void rejectsArtAuditFieldsInRuntimeModularResources() {
        var root = JsonParser.parseString("""
                {
                  "modularResources": {
                    "resource_with_art_audit_data": {
                      "groups": [
                        {
                          "group": "base marker",
                          "material": "arcane_dark",
                          "referenceCrop": [0, 0, 16, 16],
                          "at": [0.0, 1.0, 1.0],
                          "size": [0.5, 0.5, 0.5]
                        }
                      ]
                    }
                  }
                }
                """).getAsJsonObject();

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> RiftCorePartTemplate.parseModularResources(root));

        assertTrue(exception.getMessage().contains("art-audit data"));
        assertTrue(exception.getMessage().contains("out of runtime assets"));
    }

    @Test
    void objMonumentMeshEvaluatesHierarchicalRigAndWaveforms() throws Exception {
        ObjMonumentMesh.MtlLoader stubMtl = mtl -> Map.of(
                "steel", new ObjMonumentMesh.MaterialSpec(ResourceLocation.fromNamespaceAndPath("arsenalgraft", "textures/test.png"), false),
                "glow", new ObjMonumentMesh.MaterialSpec(ResourceLocation.fromNamespaceAndPath("arsenalgraft", "textures/glow.png"), true)
        );
        String obj = """
                mtllib stub.mtl
                # rig_part inner_ring parent=outer_ring pivot=2.0,5.0,0.0
                # rig_anim inner_ring spin axis=0,1,0 speed=90 phase=0 activity=0
                # rig_anim inner_ring glow min=0.5 max=1.0 freq=0.5 phase=0 wave=sine activity=0
                # rig_part outer_ring parent=none pivot=0.0,5.0,0.0
                # rig_anim outer_ring spin axis=0,1,0 speed=90 phase=0 activity=0
                v 0 0 0 0.8 0.8 0.8
                v 1 0 0 0.8 0.8 0.8
                v 1 1 0 0.8 0.8 0.8
                v 2 5 0
                v 3 5 0
                v 3 6 0
                vt 0 0
                vt 1 0
                vt 1 1
                vn 0 0 1
                o outer_ring
                usemtl steel
                f 1/1/1 2/2/1 3/3/1
                o inner_ring
                usemtl glow
                f 4/1/1 5/2/1 6/3/1
                """;
        ObjMonumentMesh.Monument m = ObjMonumentMesh.parseMonument(new java.io.StringReader(obj), "rig.obj", stubMtl);
        assertTrue(m != null && m.parts.length == 2 && m.animatedPartCount() == 2);
        assertEquals("outer_ring", m.parts[0].name);
        assertEquals(0, m.parts[1].parentIndex);

        m.evaluateTransforms(20.0F, 0.5F, false);
        Vector3f p = new Vector3f(3.0F, 5.0F, 0.0F);
        m.worldDeltas[1].transformPosition(p);
        assertEquals(-1.0F, p.x, 1e-3F);
        assertEquals(5.0F, p.y, 1e-3F);
        assertEquals(-2.0F, p.z, 1e-3F);
        assertTrue(ObjMonumentMesh.pistonWave(0.20F) > 0.99F && ObjMonumentMesh.pistonWave(0.92F) < 0.01F);
        assertTrue(ObjMonumentMesh.cardiacWave(0.15F) > 0.95F && ObjMonumentMesh.cardiacWave(0.75F) < 0.05F);

        // Verify .png.mcmeta vertical-strip animated texture parsing & danger speed-up
        ObjMonumentMesh.AnimMeta meta = ObjMonumentMesh.parseAnimationMeta(
                "{\"animation\":{\"frametime\":2,\"frames\":[0,2,4,2]}}", 8);
        assertEquals(2, meta.frameTimeTicks());
        assertEquals(4, meta.order().length);
        ResourceLocation f0 = ResourceLocation.fromNamespaceAndPath("arsenalgraft", "f0");
        ResourceLocation f2 = ResourceLocation.fromNamespaceAndPath("arsenalgraft", "f2");
        ResourceLocation f4 = ResourceLocation.fromNamespaceAndPath("arsenalgraft", "f4");
        ObjMonumentMesh.AnimatedTex anim = new ObjMonumentMesh.AnimatedTex(
                new ResourceLocation[]{f0, f0, f2, f0, f4}, meta.order(), meta.frameTimeTicks());
        assertEquals(f0, anim.select(0.0F, 0.6F, false));
        assertEquals(f2, anim.select(2.5F, 0.6F, false));
        assertEquals(f4, anim.select(4.5F, 0.6F, false));
    }

    private static void verifyMagicPlacement(ObjMonumentMesh.Monument m) {
        var star = java.util.Arrays.stream(m.parts).filter(part -> part.name.equals("magic_singularity_prism"))
                .findFirst().orElseThrow();
        assertEquals(star.py, RiftMagicCorePrimitiveRenderer.SCULPTED_STAR_Y, 1e-5);
        for (boolean low : new boolean[]{false, true}) for (int stage = 1; stage <= 6; stage++) {
            var layout = new com.arsenalgraft.rift.conquest.CoreLayout(net.minecraft.core.BlockPos.ZERO,
                    RiftRitualRoute.MAGIC, stage, low, 0);
            var model = com.arsenalgraft.rift.model.CoreModelAssembly.of(layout);
            float floor = ConquestCoreRenderer.floorOffset(model);
            float origin = ConquestCoreRenderer.magicBaseY(floor, m.minY);
            assertTrue(model.shiftY() + model.scale() * (origin + m.minY - 0.12F * 1.18F) > 1.0F);
        }
    }

    @Test
    void loadsAllThreeSculptedMonumentsWithLiveAnimationRig() throws Exception {
        for (String name : new String[]{"mechanical_core", "magic_core", "flesh_core"}) {
            String base = "/assets/arsenalgraft/models/rift_core/" + name;
            Map<String, ObjMonumentMesh.MaterialSpec> mats = new java.util.HashMap<>();
            try (var in = RiftCorePartTemplateTest.class.getResourceAsStream(base + ".mtl")) {
                assertTrue(in != null, "Missing classpath resource " + base + ".mtl");
                String cur = null;
                boolean em = false;
                for (String line : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).split("\\R")) {
                    line = line.trim();
                    if (line.startsWith("newmtl ")) {
                        cur = line.substring(7).trim();
                        em = false;
                    } else if (line.startsWith("Ka ")) {
                        String[] tok = line.split("\\s+");
                        em = tok.length >= 4 && Float.parseFloat(tok[1]) >= 0.5F;
                    } else if (line.startsWith("map_Kd ") && cur != null) {
                        mats.put(cur, new ObjMonumentMesh.MaterialSpec(
                                ResourceLocation.fromNamespaceAndPath("arsenalgraft", "textures/test.png"), em));
                    }
                }
            }
            try (var in = RiftCorePartTemplateTest.class.getResourceAsStream(base + ".obj")) {
                assertTrue(in != null, "Missing classpath resource " + base + ".obj");
                var reader = new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8);
                ObjMonumentMesh.Monument m = ObjMonumentMesh.parseMonument(reader, name + ".obj", f -> mats);
                assertTrue(m != null && m.parts.length >= 7 && m.animatedPartCount() >= 6 && m.totalQuads >= 9000,
                        "Unexpected monument structure for " + name);
                if (name.equals("magic_core")) verifyMagicPlacement(m);
                m.evaluateTransforms(35.0F, 0.9F, false);
                int moved = 0;
                for (int i = 0; i < m.parts.length; i++) {
                    if (m.partMoved[i]) {
                        moved++;
                        Vector3f probe = new Vector3f(1.0F, 5.0F, 1.0F);
                        m.worldDeltas[i].transformPosition(probe);
                        assertTrue(Float.isFinite(probe.x) && Float.isFinite(probe.y) && Float.isFinite(probe.z));
                    }
                }
                assertTrue(moved >= 6, name + " expected >=6 moving parts");
            }
        }
    }
}
