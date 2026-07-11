package com.arsenalgraft.client.renderer;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VoidAspectRenderingFrameworkTest {
    @Test
    void voidAspectConduitCurvesUseSharedEnergyPrimitiveIteration() throws Exception {
        Path project = Path.of(System.getProperty("arsenalgraft.projectDir", "."));
        String renderer = Files.readString(project.resolve(
                "src/main/java/com/arsenalgraft/client/renderer/VoidAspectBeamRenderer.java"),
                StandardCharsets.UTF_8);

        assertTrue(renderer.contains("EnergyVfxPrimitives.forQuadraticSegments"),
                "Void Aspect curved conduit segments should use shared energy primitive iteration");
        assertTrue(renderer.contains("EnergyVfxPrimitives.quadraticPoint"),
                "Void Aspect point sampling should stay on shared quadratic primitive math");
        assertFalse(renderer.contains("private static Vector3f point("),
                "Void Aspect renderer must not keep a private quadratic point wrapper");
        assertFalse(renderer.contains("Vector3f previous = point("),
                "Void Aspect renderer must not own private curved segment iteration");
    }
}
