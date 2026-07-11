package com.arsenalgraft.client.rift;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RiftRenderingFrameworkTest {
    @Test
    void riftPipeWrappersUseSharedShadowedSegmentPrimitive() throws Exception {
        Path project = Path.of(System.getProperty("arsenalgraft.projectDir", "."));

        assertPipeUsesSharedPrimitive(project, "RiftHostVisuals.java", "0.46F", "2.0F");
        assertPipeUsesSharedPrimitive(project, "RiftBacklashVisuals.java", "0.42F", "2.0F");
        assertPipeUsesSharedPrimitive(project, "RiftExtractionEffectRenderer.java", "0.42F", "2.1F");
    }

    private static void assertPipeUsesSharedPrimitive(Path project, String file,
                                                      String alphaScale, String widthScale) throws Exception {
        Path sourceFile = project.resolve("src/main/java/com/arsenalgraft/client/rift").resolve(file);
        String source = Files.readString(sourceFile, StandardCharsets.UTF_8);
        String drawPipe = methodBody(source, "drawPipe");
        String compact = drawPipe.replaceAll("\\s+", "");
        String expected = ("EnergyVfxPrimitives.shadowedSegment(matrix, consumer, a, b, "
                + "EnergyVfxPrimitives.argb(SHADOW), EnergyVfxPrimitives.argb(color), "
                + "alpha, width, " + alphaScale + ", " + widthScale + ");")
                .replaceAll("\\s+", "");

        assertTrue(compact.contains(expected),
                file + " drawPipe should delegate shadow + core emission to EnergyVfxPrimitives");
        assertFalse(compact.contains("drawSegment(matrix,consumer,a,b,SHADOW"),
                file + " drawPipe should not duplicate the shadow segment sequence");
    }

    private static String methodBody(String source, String methodName) {
        int start = source.indexOf("private static void " + methodName + "(");
        assertTrue(start >= 0, "missing method " + methodName);
        int open = source.indexOf('{', start);
        assertTrue(open > start, "missing method body " + methodName);
        int depth = 0;
        for (int i = open; i < source.length(); i++) {
            char ch = source.charAt(i);
            if (ch == '{') {
                depth++;
            } else if (ch == '}') {
                depth--;
                if (depth == 0) {
                    return source.substring(open + 1, i);
                }
            }
        }
        throw new AssertionError("unterminated method " + methodName);
    }
}
