package com.arsenalgraft.body;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BodyLoadAnalyzerTest {

    @Test
    void overloadCreatesPressureWithoutBlockingTheBuild() {
        BodyLoadSnapshot snapshot = BodyLoadAnalyzer.summarize(List.of(
                profile(Map.of(BodyResource.STRUCTURAL_LOAD, 7), Map.of()),
                profile(Map.of(BodyResource.STRUCTURAL_LOAD, 6), Map.of())
        ));

        assertEquals(13, snapshot.used(BodyResource.STRUCTURAL_LOAD));
        assertTrue(snapshot.overloaded(BodyResource.STRUCTURAL_LOAD));
        assertEquals(3, snapshot.pressure(BodyPressure.HEAT));
    }

    @Test
    void governorsReduceTheirMatchingPressureOnly() {
        BodyLoadSnapshot snapshot = BodyLoadAnalyzer.summarize(List.of(
                profile(Map.of(BodyResource.STRUCTURAL_LOAD, 14, BodyResource.ARCANE_STABILITY, 13), Map.of()),
                profile(Map.of(), Map.of(BodyPressure.HEAT, 2, BodyPressure.ARCANE_PRESSURE, 5))
        ));

        assertEquals(2, snapshot.pressure(BodyPressure.HEAT));
        assertEquals(0, snapshot.pressure(BodyPressure.ARCANE_PRESSURE));
        assertEquals(2, snapshot.relief(BodyPressure.HEAT));
        assertEquals(5, snapshot.relief(BodyPressure.ARCANE_PRESSURE));
    }

    @Test
    void pressureSnapshotCanEmitProtocolSignals() {
        BodyLoadSnapshot snapshot = BodyLoadAnalyzer.summarize(List.of(
                profile(Map.of(BodyResource.ARCANE_STABILITY, 12, BodyResource.NEURAL_CAPACITY, 13), Map.of())
        ));
        BodySignalNetwork network = new BodySignalNetwork();

        snapshot.emitPressureSignals(network);

        assertEquals(2.0, network.read(BodySignal.ARCANE_PRESSURE).orElseThrow().strength());
        assertEquals(3.0, network.read(BodySignal.NEURAL_OVERLOAD).orElseThrow().strength());
        assertFalse(network.has(BodySignal.HEAT));
    }

    @Test
    void bodyProfileRoundTripsThroughPacketBuffer() {
        ModificationBodyProfile original = new ModificationBodyProfile(
                BodyRoute.MAGIC,
                BodyStage.LATE,
                BodyOrganRole.ACTUATOR,
                Map.of(BodyResource.ARCANE_STABILITY, 4, BodyResource.NEURAL_CAPACITY, 2),
                Map.of(BodyPressure.ARCANE_PRESSURE, 1),
                List.of(BodySignal.TARGET_LOCK, BodySignal.CAST_REQUEST),
                List.of(BodySignal.SPELL_SIGNATURE, BodySignal.ARCANE_PRESSURE)
        );
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());

        original.write(buf);
        ModificationBodyProfile restored = ModificationBodyProfile.read(buf);

        assertEquals(original, restored);

        ModificationBodyProfile withBehavior = original.withBehavior(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("arsenalgraft", "owl_eye"));
        FriendlyByteBuf behaviorBuf = new FriendlyByteBuf(Unpooled.buffer());
        withBehavior.write(behaviorBuf);
        assertEquals(withBehavior, ModificationBodyProfile.read(behaviorBuf));
    }

    @Test
    void bodyProfileRejectsOversizedSignalListsFromPacketBuffer() {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeEnum(BodyRoute.MAGIC);
        buf.writeEnum(BodyStage.LATE);
        buf.writeEnum(BodyOrganRole.ACTUATOR);
        buf.writeVarInt(0);
        buf.writeVarInt(0);
        buf.writeVarInt(BodySignal.values().length + 1);

        assertThrows(DecoderException.class, () -> ModificationBodyProfile.read(buf));
    }

    private ModificationBodyProfile profile(Map<BodyResource, Integer> resources,
                                            Map<BodyPressure, Integer> governors) {
        return new ModificationBodyProfile(BodyRoute.GENERAL, BodyStage.MID, BodyOrganRole.SUPPORT,
                resources, governors, List.of(), List.of());
    }
}
