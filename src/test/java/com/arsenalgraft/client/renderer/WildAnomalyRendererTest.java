package com.arsenalgraft.client.renderer;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WildAnomalyRendererTest {

    @Test
    void allWildAnomalySculptTexturesExistAndAreSquare() throws Exception {
        Path root = Path.of(System.getProperty("arsenalgraft.projectDir", "."))
                .resolve("src/main/resources/assets/arsenalgraft");
        for (var id : List.of(
                WildAnomalySculptedRenderer.MECH_CAST,
                WildAnomalySculptedRenderer.MECH_RIB,
                WildAnomalySculptedRenderer.COPPER_CLAMP,
                WildAnomalySculptedRenderer.OSSIFIED_BONE,
                WildAnomalySculptedRenderer.MAGIC_OBSIDIAN,
                WildAnomalySculptedRenderer.MAGIC_GOLD,
                WildAnomalySculptedRenderer.TEX_FACET)) {
            Path file = root.resolve(id.getPath());
            assertTrue(Files.exists(file), "Missing wild anomaly texture: " + file);
            byte[] header = Files.readAllBytes(file);
            int w = ByteBuffer.wrap(header, 16, 4).getInt();
            int h = ByteBuffer.wrap(header, 20, 4).getInt();
            assertEquals(w, h, "Wild anomaly texture must be square (no animation strips): " + id);
        }
    }

    @Test
    void sculptorHandlesAllFiveSpecsAndKeepsGlowCallsPure() throws Exception {
        Path renderer = Path.of(System.getProperty("arsenalgraft.projectDir", "."))
                .resolve("src/main/java/com/arsenalgraft/client/renderer/WildAnomalySculptedRenderer.java");
        String source = Files.readString(renderer);
        assertTrue(source.contains("case PYROCLAST_CRAB -> r.renderPyroclastCrab(pose, buffers, module);"));
        assertTrue(source.contains("case PHASE_RAY -> r.renderPhaseRay(pose, buffers, module);"));
        for (String method : List.of("crabGlow", "rayGlow", "striderGlow", "stalkerGlow", "sentinelGlow", "renderCounterGlow")) {
            int start = source.indexOf("private void " + method + "(");
            assertTrue(start >= 0, "Missing glow pass method: " + method);
            int end = source.indexOf("\n    }", start);
            String body = source.substring(start, end);
            assertTrue(body.contains("glowBox("), method + " must emit through glowBox");
            assertTrue(!body.contains(" box("), method + " must not mix non-emissive box() calls");
        }
    }
}
