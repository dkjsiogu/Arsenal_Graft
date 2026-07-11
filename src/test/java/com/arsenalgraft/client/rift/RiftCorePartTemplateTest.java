package com.arsenalgraft.client.rift;

import com.arsenalgraft.rift.RiftRitualRoute;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RiftCorePartTemplateTest {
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
        assertTrue(exception.getMessage().contains("tools/rift-art-acceptance"));
    }
}
