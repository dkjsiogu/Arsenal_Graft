package com.arsenalgraft.client.renderer;

import com.arsenalgraft.client.rift.ClientConquestState;
import com.arsenalgraft.entity.WildAnomalyEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DimensionalConquestOverlayTest {

    @Test
    void detectKindRecognizesThreeDimensionalSovereignsChargingPulseAndElites() {
        assertEquals(DimensionalConquestOverlayRenderer.OverlayKind.SOVEREIGN_OVERWORLD,
                DimensionalConquestOverlayRenderer.detectKind(
                        Component.translatable("conquest.arsenalgraft.title.sovereign.overworld", 1, "Iron Golem")));
        assertEquals(DimensionalConquestOverlayRenderer.OverlayKind.SOVEREIGN_NETHER,
                DimensionalConquestOverlayRenderer.detectKind(
                        Component.translatable("conquest.arsenalgraft.title.sovereign.nether", 2, "Hoglin")));
        assertEquals(DimensionalConquestOverlayRenderer.OverlayKind.SOVEREIGN_END,
                DimensionalConquestOverlayRenderer.detectKind(
                        Component.translatable("conquest.arsenalgraft.title.sovereign.end", 3, "Enderman")));
        assertEquals(DimensionalConquestOverlayRenderer.OverlayKind.SOVEREIGN_OVERWORLD,
                DimensionalConquestOverlayRenderer.detectKind(
                        Component.translatable("conquest.arsenalgraft.title.sovereign.custom", 4, "Custom")));
        assertEquals(DimensionalConquestOverlayRenderer.OverlayKind.SOVEREIGN_OVERWORLD,
                DimensionalConquestOverlayRenderer.detectKind(
                        Component.translatable("conquest.arsenalgraft.unit.boss.charging", 4, "Warden")));
        assertEquals(DimensionalConquestOverlayRenderer.OverlayKind.CONQUEST_ELITE,
                DimensionalConquestOverlayRenderer.detectKind(
                        Component.translatable("conquest.arsenalgraft.unit.elite.charging", 3, "Piglin Brute")));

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
    void syncedOverlayUnitsOverrideCustomNameAndPreserveChargingAndBrokenStates() {
        var method = ClientConquestState.class;
        try {
            var setter = method.getDeclaredMethod("setOverlayUnitsForTest", Map.class);
            setter.setAccessible(true);
            setter.invoke(null, Map.of(
                    77, new ClientConquestState.OverlayUnit(77, "SOVEREIGN_NETHER", true, true, true),
                    88, new ClientConquestState.OverlayUnit(88, "PULSE_HUNTER", false, false, true),
                    99, new ClientConquestState.OverlayUnit(99, "CONQUEST_ELITE", true, false, false)));

            var sov = DimensionalConquestOverlayRenderer.resolveOverlay(77,
                    Component.translatable("conquest.arsenalgraft.unit.boss.charging", 4, "Hoglin"));
            assertNotNull(sov);
            assertEquals(DimensionalConquestOverlayRenderer.OverlayKind.SOVEREIGN_NETHER, sov.kind());
            assertTrue(sov.charging());
            assertTrue(sov.exposed());
            assertTrue(sov.broken());

            var hunter = DimensionalConquestOverlayRenderer.resolveOverlay(88, Component.literal("Renamed"));
            assertNotNull(hunter);
            assertEquals(DimensionalConquestOverlayRenderer.OverlayKind.PULSE_HUNTER, hunter.kind());
            assertTrue(hunter.broken());

            var elite = DimensionalConquestOverlayRenderer.resolveOverlay(99, null);
            assertNotNull(elite);
            assertEquals(DimensionalConquestOverlayRenderer.OverlayKind.CONQUEST_ELITE, elite.kind());
            assertTrue(elite.charging());

            var fallback = DimensionalConquestOverlayRenderer.resolveOverlay(1234,
                    Component.translatable("conquest.arsenalgraft.unit.boss.charging", 4, "Warden"));
            assertNotNull(fallback);
            assertEquals(DimensionalConquestOverlayRenderer.OverlayKind.SOVEREIGN_OVERWORLD, fallback.kind());
            assertTrue(fallback.charging());
            assertFalse(fallback.broken());
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        } finally {
            try {
                var setter = method.getDeclaredMethod("setOverlayUnitsForTest", Map.class);
                setter.setAccessible(true);
                setter.invoke(null, Map.of());
            } catch (ReflectiveOperationException ignored) {}
        }
    }

    @Test
    void pulseCycleLocksToBattleElapsedAndSovereignAdaptsToBodyProportions() {
        assertEquals(65, DimensionalConquestOverlayRenderer.pulseCycle(145, 3));
        assertEquals(17, DimensionalConquestOverlayRenderer.pulseCycle(-1, 97));

        assertEquals(0.90F, DimensionalConquestOverlayRenderer.sovereignScale(0.6F, 1.0F), 0.001F);
        assertEquals(2.40F, DimensionalConquestOverlayRenderer.sovereignScale(3.0F, 4.0F), 0.001F);
        assertEquals(1.65F, DimensionalConquestOverlayRenderer.sovereignScale(1.2F, 3.0F), 0.001F);

        // Quadruped wide body (e.g. Ravager/Hoglin) anchors at 0.78*h; upright body anchors at 0.68*h
        assertEquals(2.0F * 0.78F, DimensionalConquestOverlayRenderer.sovereignMountY(1.8F, 2.0F), 0.001F);
        assertEquals(3.0F * 0.68F, DimensionalConquestOverlayRenderer.sovereignMountY(0.9F, 3.0F), 0.001F);
    }

    @Test
    void clientConquestStateDecodesOverlayUnitsFromBattleSnapshot() throws ReflectiveOperationException {
        CompoundTag battle = new CompoundTag();
        ListTag list = new ListTag();
        CompoundTag row = new CompoundTag();
        row.putInt("EntityId", 42);
        row.putString("Kind", "SOVEREIGN_END");
        row.putBoolean("Charging", true);
        row.putBoolean("Exposed", false);
        row.putBoolean("Broken", false);
        list.add(row);
        battle.put("OverlayUnits", list);

        var parser = ClientConquestState.class.getDeclaredMethod("parseOverlayUnits", CompoundTag.class);
        parser.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<Integer, ClientConquestState.OverlayUnit> parsed =
                (Map<Integer, ClientConquestState.OverlayUnit>) parser.invoke(null, battle);
        assertEquals(1, parsed.size());
        assertEquals("SOVEREIGN_END", parsed.get(42).kind());
        assertTrue(parsed.get(42).charging());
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
