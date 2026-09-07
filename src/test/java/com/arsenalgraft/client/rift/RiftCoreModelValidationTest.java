package com.arsenalgraft.client.rift;

import com.arsenalgraft.rift.RiftRitualRoute;
import com.google.gson.JsonParser;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RiftCoreModelValidationTest {
    @Test
    void magicCreationStarHasOpenFrontAndSideSightlines() throws Exception {
        try (var reader = new InputStreamReader(getClass().getClassLoader().getResourceAsStream(
                "assets/arsenalgraft/rift_core/cores/default.json"), StandardCharsets.UTF_8)) {
            var core = RiftCorePartTemplate.parseModularResources(JsonParser.parseReader(reader).getAsJsonObject())
                    .get("magic_core_modular_skeleton");
            for (Vec3 eye : List.of(new Vec3(8.42, 8.10, -20.33), new Vec3(-20.33, 8.10, -8.42))) {
                for (double dy : new double[]{-0.25, 0.0, 0.25}) {
                    Vec3 target = new Vec3(0, 3.54 + dy, 0);
                    var blocked = core.parts().stream()
                            .filter(part -> (part.color() >>> 24) == 255)
                            .filter(part -> intersects(part, eye, target))
                            .map(RiftCorePartTemplate.Part::group).distinct().toList();
                    assertTrue(blocked.isEmpty(), "eye=" + eye + " target=" + target + " blocked=" + blocked);
                }
            }
        }
    }

    private static boolean intersects(RiftCorePartTemplate.Part part, Vec3 eye, Vec3 target) {
        float radians = (float) (Math.PI / 180.0);
        Matrix4f inverse = new Matrix4f().translation(part.x(), part.y(), part.z())
                .rotateY(part.yaw() * radians).rotateX(part.pitch() * radians).rotateZ(part.roll() * radians).invert();
        Vector3f from = inverse.transformPosition(new Vector3f((float) eye.x, (float) eye.y, (float) eye.z));
        Vector3f to = inverse.transformPosition(new Vector3f((float) target.x, (float) target.y, (float) target.z));
        AABB box = new AABB(-part.sx() / 2, -part.sy() / 2, -part.sz() / 2,
                part.sx() / 2, part.sy() / 2, part.sz() / 2);
        return box.contains(to.x, to.y, to.z)
                || box.clip(new Vec3(from.x, from.y, from.z), new Vec3(to.x, to.y, to.z)).isPresent();
    }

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
