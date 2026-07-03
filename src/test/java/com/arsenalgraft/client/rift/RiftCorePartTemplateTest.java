package com.arsenalgraft.client.rift;

import com.arsenalgraft.rift.RiftRitualRoute;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
}
