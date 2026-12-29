package com.arsenalgraft.client.renderer;

import com.arsenalgraft.entity.WildAnomalyEntity;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DimensionalConquestOverlayTest {

    @Test
    void detectKindRecognizesSovereignPulseHunterAndResonanceBeaconVariants() {
        assertEquals(DimensionalConquestOverlayRenderer.OverlayKind.SOVEREIGN,
                DimensionalConquestOverlayRenderer.detectKind(
                        Component.translatable("conquest.arsenalgraft.title.sovereign.overworld", 1, "Iron Golem")));
        assertEquals(DimensionalConquestOverlayRenderer.OverlayKind.SOVEREIGN,
                DimensionalConquestOverlayRenderer.detectKind(
                        Component.translatable("conquest.arsenalgraft.title.sovereign.nether", 2, "Hoglin")));
        assertEquals(DimensionalConquestOverlayRenderer.OverlayKind.SOVEREIGN,
                DimensionalConquestOverlayRenderer.detectKind(
                        Component.translatable("conquest.arsenalgraft.title.sovereign.end", 3, "Enderman")));
        assertEquals(DimensionalConquestOverlayRenderer.OverlayKind.SOVEREIGN,
                DimensionalConquestOverlayRenderer.detectKind(
                        Component.translatable("conquest.arsenalgraft.title.sovereign.custom", 4, "Custom")));

        assertEquals(DimensionalConquestOverlayRenderer.OverlayKind.PULSE_HUNTER,
                DimensionalConquestOverlayRenderer.detectKind(
                        Component.translatable("entity.arsenalgraft.conquest_pulse_hunter", 2, "Wolf")));

        assertEquals(DimensionalConquestOverlayRenderer.OverlayKind.RESONANCE_BEACON,
                DimensionalConquestOverlayRenderer.detectKind(
                        Component.translatable("entity.arsenalgraft.conquest_resonance_beacon", 2, "Cow")));
        assertEquals(DimensionalConquestOverlayRenderer.OverlayKind.RESONANCE_BEACON,
                DimensionalConquestOverlayRenderer.detectKind(
                        Component.translatable("entity.arsenalgraft.conquest_resonance_beacon_shield", 2, "Cow")));
        assertEquals(DimensionalConquestOverlayRenderer.OverlayKind.RESONANCE_BEACON,
                DimensionalConquestOverlayRenderer.detectKind(
                        Component.translatable("entity.arsenalgraft.conquest_resonance_beacon_overload", 2, "Cow")));

        assertNull(DimensionalConquestOverlayRenderer.detectKind(null));
        assertNull(DimensionalConquestOverlayRenderer.detectKind(Component.literal("Plain Mob")));
        assertNull(DimensionalConquestOverlayRenderer.detectKind(
                Component.translatable("conquest.arsenalgraft.title.overworld.biosphere", "Wolf")));
    }

    @Test
    void allOverlayTexturesExistAndAre32By32SquarePngs() throws Exception {
        Path root = Path.of(System.getProperty("arsenalgraft.projectDir", "."))
                .resolve("src/main/resources/assets/arsenalgraft");
        for (var id : List.of(
                DimensionalConquestOverlayRenderer.MECH_CAST,
                DimensionalConquestOverlayRenderer.COPPER_CLAMP,
                DimensionalConquestOverlayRenderer.MAGIC_OBSIDIAN,
                DimensionalConquestOverlayRenderer.MAGIC_GOLD,
                DimensionalConquestOverlayRenderer.TEX_FACET)) {
            Path file = root.resolve(id.getPath());
            assertTrue(Files.exists(file), "Missing overlay texture: " + file);
            byte[] bytes = Files.readAllBytes(file);
            int width = ByteBuffer.wrap(bytes, 16, 4).getInt();
            int height = ByteBuffer.wrap(bytes, 20, 4).getInt();
            assertEquals(32, width, "Overlay texture must be 32px wide: " + id);
            assertEquals(32, height, "Overlay texture must be 32px tall: " + id);
        }
    }

    @Test
    void counterRevealScaleOvershootsAndSettlesOnlyDuringCounterGraft() {
        assertEquals(1.0F, WildAnomalySculptedRenderer.counterRevealScale(WildAnomalyEntity.AnimState.IDLE, 0.0F));
        assertEquals(1.0F, WildAnomalySculptedRenderer.counterRevealScale(WildAnomalyEntity.AnimState.STRIKE, 4.0F));
        float start = WildAnomalySculptedRenderer.counterRevealScale(WildAnomalyEntity.AnimState.COUNTER_GRAFT, 0.0F);
        float peak = WildAnomalySculptedRenderer.counterRevealScale(WildAnomalyEntity.AnimState.COUNTER_GRAFT, 7.8F);
        float end = WildAnomalySculptedRenderer.counterRevealScale(WildAnomalyEntity.AnimState.COUNTER_GRAFT, 12.0F);
        assertEquals(0.08F, start, 0.001F);
        assertEquals(1.16F, peak, 0.01F);
        assertEquals(1.0F, end, 0.001F);
    }
}
