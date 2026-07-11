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
            assertTrue(metrics.vesselVisibility() >= RiftCoreModelValidation.MIN_VESSEL_VISIBILITY,
                    side + " vessel=" + metrics.vesselVisibility());
            assertTrue(metrics.connectionPorts() >= RiftCoreModelValidation.MIN_CONNECTION_PORTS,
                    side + " ports=" + metrics.connectionPorts());
            assertTrue(metrics.monolithRisk() <= RiftCoreModelValidation.MAX_MONOLITH_RISK,
                    side + " risk=" + metrics.monolithRisk());
            assertTrue(metrics.groupCount() >= RiftCoreModelValidation.MIN_GROUPS_PER_CORE,
                    side + " groups=" + metrics.groupCount());
            assertTrue(metrics.materialCount() >= RiftCoreModelValidation.MIN_MATERIALS_PER_CORE,
                    side + " materials=" + metrics.materialCount());
            assertTrue(metrics.textureCount() >= RiftCoreModelValidation.MIN_TEXTURES_PER_CORE,
                    side + " textures=" + metrics.textureCount());
            assertTrue(metrics.fineDetailRatio() >= RiftCoreModelValidation.MIN_FINE_DETAIL_RATIO,
                    side + " detail=" + metrics.fineDetailRatio());
            assertTrue(metrics.rotatedDetailRatio() >= RiftCoreModelValidation.MIN_ROTATED_DETAIL_RATIO,
                    side + " rotated=" + metrics.rotatedDetailRatio());
            assertTrue(metrics.fullBrightRatio() <= RiftCoreModelValidation.MAX_FULL_BRIGHT_RATIO,
                    side + " fullBright=" + metrics.fullBrightRatio());
            assertTrue(metrics.dominantTextureRatio() <= RiftCoreModelValidation.MAX_DOMINANT_TEXTURE_RATIO,
                    side + " dominantTexture=" + metrics.dominantTextureRatio());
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
    void compactCoreCanPassWhenEffectFidelityMetricsPass() {
        ArrayList<RiftCorePartTemplate.Part> parts = completeCoreParts(0.32F);
        RiftCoreModelValidation.Metrics metrics = RiftCoreModelValidation.metrics(
                new RiftCorePartTemplate.Core(RiftRitualRoute.VisualSide.MAGIC, parts));

        assertTrue(metrics.width() < 8.40F, "fixture must stay compact");
        assertTrue(metrics.height() < 6.20F, "fixture must stay compact");
        RiftCoreModelValidation.requireComplete(metrics);
    }

    @Test
    void rejectsDominantOpaqueMonolithEvenWhenScalePasses() {
        ArrayList<RiftCorePartTemplate.Part> parts = new ArrayList<>();
        parts.add(new RiftCorePartTemplate.Part("bad monolith", "iron_dark", 0xFF333333, false,
                RiftCorePartTemplate.texture("iron_dark"),
                0.0F, 4.5F, 0.0F, 9.2F, 9.2F, 9.2F,
                0.0F, 0.0F, 0.0F, Set.of("vessel", "port")));
        for (int i = 0; i < 160; i++) {
            float x = (i % 16) * 0.60F - 4.5F;
            float z = ((i / 16) % 10) * 0.96F - 4.5F;
            parts.add(new RiftCorePartTemplate.Part("detail", "heat", 0xFFFFAA33, true,
                    RiftCorePartTemplate.texture("heat"),
                    x, 0.3F + (i % 6) * 1.58F, z, 0.18F, 0.18F, 0.18F,
                    0.0F, 0.0F, 0.0F, Set.of("vessel", "port")));
        }
        RiftCoreModelValidation.Metrics metrics = RiftCoreModelValidation.metrics(
                new RiftCorePartTemplate.Core(RiftRitualRoute.VisualSide.MECHANICAL, parts));

        assertThrows(IllegalArgumentException.class, () -> RiftCoreModelValidation.requireComplete(metrics));
    }

    @Test
    void rejectsDenseButBlandOrthogonalDetailCloud() {
        ArrayList<RiftCorePartTemplate.Part> parts = new ArrayList<>();
        for (int i = 0; i < 180; i++) {
            float x = (i % 18) * 0.54F - 4.6F;
            float y = 0.24F + (i % 10) * 0.98F;
            float z = ((i / 18) % 10) * 1.02F - 4.6F;
            parts.add(new RiftCorePartTemplate.Part("same gray beads", "iron", 0xFF777777, false,
                    RiftCorePartTemplate.texture("iron"),
                    x, y, z, 0.16F, 0.16F, 0.16F,
                    0.0F, 0.0F, 0.0F, Set.of("vessel", "port")));
        }
        RiftCoreModelValidation.Metrics metrics = RiftCoreModelValidation.metrics(
                new RiftCorePartTemplate.Core(RiftRitualRoute.VisualSide.MAGIC, parts));

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> RiftCoreModelValidation.requireComplete(metrics));
        assertTrue(exception.getMessage().contains("named art groups"));
    }

    @Test
    void rejectsManyColorsWhenEverythingUsesOneTexture() {
        ArrayList<RiftCorePartTemplate.Part> parts = new ArrayList<>();
        for (int i = 0; i < 180; i++) {
            float x = (i % 18) * 0.54F - 4.6F;
            float y = 0.24F + (i % 10) * 0.98F;
            float z = ((i / 18) % 10) * 1.02F - 4.6F;
            int color = 0xFF000000 | ((i * 29) & 0xFF) << 16
                    | ((i * 53) & 0xFF) << 8 | ((i * 71) & 0xFF);
            parts.add(new RiftCorePartTemplate.Part("detail group " + (i % 12), "iron", color, false,
                    RiftCorePartTemplate.texture("iron"),
                    x, y, z, 0.16F, 0.16F, 0.16F,
                    0.0F, i % 5 * 11.0F, i % 7 * 9.0F, Set.of("vessel", "port")));
        }
        RiftCoreModelValidation.Metrics metrics = RiftCoreModelValidation.metrics(
                new RiftCorePartTemplate.Core(RiftRitualRoute.VisualSide.MAGIC, parts));

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> RiftCoreModelValidation.requireComplete(metrics));
        assertTrue(exception.getMessage().contains("texture"));
    }

    private static ArrayList<RiftCorePartTemplate.Part> completeCoreParts(float scale) {
        ArrayList<RiftCorePartTemplate.Part> parts = new ArrayList<>();
        String[] materials = {
                "iron", "steel", "gold", "brass", "copper", "magic",
                "magic_flow", "magic_echo", "rune_white", "arcane_plate"
        };
        for (int i = 0; i < 180; i++) {
            float x = ((i % 18) * 0.54F - 4.6F) * scale;
            float y = (0.24F + (i % 10) * 0.98F) * scale;
            float z = (((i / 18) % 10) * 1.02F - 4.6F) * scale;
            Set<String> tags = switch (i % 6) {
                case 0, 1, 2 -> Set.of("vessel", "port");
                case 3 -> Set.of("lower", "vessel");
                case 4 -> Set.of("middle", "vessel");
                default -> Set.of("upper", "port");
            };
            parts.add(new RiftCorePartTemplate.Part("effect group " + (i % 12), materials[i % materials.length],
                    0xFF202020 | ((i * 17) & 0xFF) << 8, i % 5 == 0,
                    RiftCorePartTemplate.texture(materials[i % materials.length]),
                    x, y, z, 0.16F * scale, 0.12F * scale, 0.08F * scale,
                    i % 3 * 7.0F, i % 5 * 11.0F, i % 7 * 9.0F, tags));
        }
        return parts;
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
