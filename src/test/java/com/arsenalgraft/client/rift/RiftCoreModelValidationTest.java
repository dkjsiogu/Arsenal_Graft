package com.arsenalgraft.client.rift;

import com.arsenalgraft.rift.RiftRitualRoute;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RiftCoreModelValidationTest {
    @Test
    void defaultCoreAssetsMeetStrongholdAcceptanceMetrics() {
        Map<RiftRitualRoute.VisualSide, RiftCorePartTemplate.Core> cores = loadDefaultCores();

        RiftCoreModelValidation.requireCompleteDefaultCore(cores);

        for (RiftRitualRoute.VisualSide side : RiftRitualRoute.VisualSide.values()) {
            RiftCoreModelValidation.Metrics metrics = RiftCoreModelValidation.metrics(cores.get(side));
            assertTrue(metrics.structuralFeatures() >= RiftCoreModelValidation.MIN_PARTS_PER_CORE,
                    side + " features=" + metrics.structuralFeatures());
            assertTrue(metrics.width() >= RiftCoreModelValidation.MIN_TARGET_EXTENT,
                    side + " width=" + metrics.width());
            assertTrue(metrics.depth() >= RiftCoreModelValidation.MIN_TARGET_EXTENT,
                    side + " depth=" + metrics.depth());
            assertTrue(metrics.height() >= RiftCoreModelValidation.MIN_TARGET_EXTENT,
                    side + " height=" + metrics.height());
            assertTrue(metrics.vesselVisibility() >= RiftCoreModelValidation.MIN_VESSEL_VISIBILITY,
                    side + " vessel=" + metrics.vesselVisibility());
            assertTrue(metrics.connectionPorts() >= RiftCoreModelValidation.MIN_CONNECTION_PORTS,
                    side + " ports=" + metrics.connectionPorts());
            assertTrue(metrics.monolithRisk() <= RiftCoreModelValidation.MAX_MONOLITH_RISK,
                    side + " risk=" + metrics.monolithRisk());
        }
    }

    @Test
    void defaultCoreAssetsUseDistinctSilhouetteSignatures() {
        Map<RiftRitualRoute.VisualSide, RiftCorePartTemplate.Core> cores = loadDefaultCores();

        long signatures = cores.values().stream()
                .map(RiftCoreModelValidation::metrics)
                .map(RiftCoreModelValidation.Metrics::silhouetteSignature)
                .distinct()
                .count();

        assertEquals(RiftRitualRoute.VisualSide.values().length, signatures);
    }

    @Test
    void rejectsDominantOpaqueMonolithEvenWhenScalePasses() {
        ArrayList<RiftCorePartTemplate.Part> parts = new ArrayList<>();
        parts.add(new RiftCorePartTemplate.Part("bad monolith", 0xFF333333, false,
                0.0F, 4.5F, 0.0F, 9.2F, 9.2F, 9.2F,
                0.0F, 0.0F, 0.0F, Set.of("vessel", "port")));
        for (int i = 0; i < 60; i++) {
            float x = (i % 10) - 4.5F;
            float z = (i / 10) - 2.5F;
            parts.add(new RiftCorePartTemplate.Part("detail", 0xFFFFAA33, true,
                    x, 0.3F + (i % 3) * 3.2F, z, 0.18F, 0.18F, 0.18F,
                    0.0F, 0.0F, 0.0F, Set.of("vessel", "port")));
        }
        RiftCoreModelValidation.Metrics metrics = RiftCoreModelValidation.metrics(
                new RiftCorePartTemplate.Core(RiftRitualRoute.VisualSide.MECHANICAL, parts));

        assertThrows(IllegalArgumentException.class, () -> RiftCoreModelValidation.requireComplete(metrics));
    }

    private static Map<RiftRitualRoute.VisualSide, RiftCorePartTemplate.Core> loadDefaultCores() {
        try (var stream = Thread.currentThread().getContextClassLoader()
                .getResourceAsStream("assets/arsenalgraft/rift_core/cores/default.json")) {
            if (stream == null) {
                throw new IllegalStateException("missing rift core default asset");
            }
            try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                return RiftCorePartTemplate.parse(JsonParser.parseReader(reader).getAsJsonObject());
            }
        } catch (Exception exception) {
            throw new IllegalStateException("failed to load rift core default asset", exception);
        }
    }
}
