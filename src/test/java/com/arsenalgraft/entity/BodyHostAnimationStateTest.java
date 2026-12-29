package com.arsenalgraft.entity;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Static contracts for the synchronized host poses and their sculpt materials. */
class BodyHostAnimationStateTest {
    private static final Path ROOT = Path.of(System.getProperty("arsenalgraft.projectDir", "."))
            .toAbsolutePath();
    private static final List<String> SCULPT_TEXTURES = List.of(
            "textures/rift_core/monuments/mech_hull_dark.png",
            "textures/rift_core/monuments/mech_cast_iron.png",
            "textures/rift_core/monuments/mech_steel_rib.png",
            "textures/rift_core/monuments/flesh_copper_clamp.png",
            "textures/rift_core/monuments/flesh_ossified_bone.png",
            "textures/rift_core/monuments/magic_obsidian_stone.png",
            "textures/rift_core/monuments/magic_arcane_gold.png",
            "textures/rift_core/glowing_facet.png",
            "textures/vfx/steam_shock_ring.png");

    @Test
    void animationStateEnumIsCompleteAndNonNull() {
        assertArrayEquals(new String[]{"IDLE", "WINDUP", "STRIKE", "SLAM", "RUSH", "CAST_BEAM"},
                java.util.Arrays.stream(BodyHostEntity.AnimState.values()).map(Enum::name).toArray(String[]::new));
        for (BodyHostEntity.AnimState state : BodyHostEntity.AnimState.values()) {
            assertNotNull(state);
        }
    }

    @Test
    void sculptRendererReferencesOnlySquareVerifiedTextures() throws IOException {
        String sculpt = Files.readString(ROOT.resolve(
                "src/main/java/com/arsenalgraft/client/renderer/BodyHostSculptedRenderer.java"),
                StandardCharsets.UTF_8);
        String entityRenderer = Files.readString(ROOT.resolve(
                "src/main/java/com/arsenalgraft/client/renderer/BodyHostEntityRenderer.java"),
                StandardCharsets.UTF_8);
        String renderers = sculpt + entityRenderer;
        for (String texture : SCULPT_TEXTURES) {
            assertTrue(renderers.contains(texture), () -> "renderer does not reference " + texture);
            Path file = ROOT.resolve("src/main/resources/assets/arsenalgraft").resolve(texture);
            assertTrue(Files.isRegularFile(file), () -> "missing texture " + file);
            BufferedImage image = ImageIO.read(file.toFile());
            assertNotNull(image, () -> "unreadable texture " + file);
            assertEquals(image.getWidth(), image.getHeight(), () -> "texture is not square " + file);
        }
    }

    @Test
    void bodyHostSourceKeepsSharedCombatAndRelayContracts() throws IOException {
        String source = Files.readString(ROOT.resolve(
                "src/main/java/com/arsenalgraft/entity/BodyHostEntity.java"), StandardCharsets.UTF_8);
        assertTrue(source.contains("CombatTargeting.isAutonomousHostileTarget"));
        assertTrue(source.contains("CombatTargeting.findNearestAutonomousHostile"));
        assertTrue(source.contains("BodySignalLink.supportsStableRelay"));
        assertFalse(source.contains("private boolean isAutonomyTarget"));
        assertFalse(source.contains("supportsNeuralRelay"));
        assertFalse(source.contains("getEntitiesOfClass(Monster.class"));
    }
}
