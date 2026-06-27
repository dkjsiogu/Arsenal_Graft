package com.arsenalgraft.client.renderer;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class MechanicalArmPartTemplateTest {
    private static final String DEFAULT_PARTS = "assets/arsenalgraft/mechanical_arm/parts/default.json";

    @Test
    void defaultPartTemplatesParseAndResolve() throws Exception {
        Map<String, MechanicalArmPartTemplate> templates = loadDefaultTemplates();

        Map<String, Integer> expectedCounts = Map.of(
                "end_effector_frame", 13,
                "end_effector_jaw", 10,
                "end_effector_center_sleeve", 5,
                "end_effector_center_clamp", 6,
                "joint", 10,
                "tool_socket", 3,
                "arm_segment", 13,
                "back_harness", 12,
                "shoulder_mount", 14);
        assertEquals(expectedCounts.keySet(), templates.keySet());
        expectedCounts.forEach((name, count) -> assertEquals(count, templates.get(name).cuboidCount(), name));

        MechanicalArmPartTemplate.Variables variables = MechanicalArmPartTemplate.variables()
                .set("palmTop", px(2.0f))
                .set("fingerLen", px(6.0f))
                .set("jawBodyX", px(4.0f))
                .set("jawOuterFaceX", px(5.2f))
                .set("jawInnerFaceX", px(2.8f))
                .set("jawTipX", px(3.0f))
                .set("jawPadX", px(2.0f))
                .set("sleeveLen", px(5.0f))
                .set("sleeveWidth", px(2.2f))
                .set("sleeveY", px(5.5f))
                .set("clampY", px(8.3f))
                .set("clampWidth", px(3.0f))
                .set("jointSize", px(5.5f))
                .set("socketLength", px(4.5f))
                .set("segmentLength", px(16.0f))
                .set("segmentWidth", px(4.0f))
                .set("segmentDepth", px(4.0f))
                .set("sideX15", px(1.5f))
                .set("sideX17", px(1.7f))
                .set("sideX20", px(2.0f))
                .set("sideX25", px(2.5f))
                .set("sideX33", px(3.3f))
                .set("strutLen", px(5.0f))
                .set("plateY", px(5.3f))
                .set("plateZ", px(2.4f))
                .set("harnessWidth", px(8.6f))
                .set("harnessHeight", px(8.4f))
                .set("harnessY", px(1.25f))
                .set("harnessZ", px(2.55f));

        templates.values().forEach(template -> template.validate(variables));
    }

    private static Map<String, MechanicalArmPartTemplate> loadDefaultTemplates() throws Exception {
        ClassLoader loader = MechanicalArmPartTemplateTest.class.getClassLoader();
        try (InputStream stream = loader.getResourceAsStream(DEFAULT_PARTS)) {
            assertNotNull(stream, "missing test resource " + DEFAULT_PARTS);
            try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
                return MechanicalArmPartTemplate.parse(root);
            }
        }
    }

    private static float px(float pixels) {
        return MechanicalArmRenderUnits.px(pixels);
    }
}
