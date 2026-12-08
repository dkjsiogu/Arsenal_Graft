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
}
