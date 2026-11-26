package com.arsenalgraft.network;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 身体信号事件包的编解码往返合同:三种事件类型都必须能无损编解码。
 */
class BodySignalEventPacketTest {

    private static BodySignalEventPacket roundTrip(BodySignalEventPacket packet) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        BodySignalEventPacket.STREAM_CODEC.encode(buf, packet);
        BodySignalEventPacket decoded = BodySignalEventPacket.STREAM_CODEC.decode(buf);
        buf.release();
        return decoded;
    }

    @Test
    void parryEventRoundTrips() {
        BodySignalEventPacket packet = new BodySignalEventPacket(
                BodySignalEventPacket.EventKind.PARRY, 4.5F, 0);
        BodySignalEventPacket decoded = roundTrip(packet);
        assertEquals(BodySignalEventPacket.EventKind.PARRY, decoded.kind());
        assertEquals(4.5F, decoded.amount(), 1e-6F);
    }

    @Test
    void storedImpactEventRoundTrips() {
        BodySignalEventPacket packet = new BodySignalEventPacket(
                BodySignalEventPacket.EventKind.STORED_IMPACT_ATTACK, 9.0F, 0);
        BodySignalEventPacket decoded = roundTrip(packet);
        assertEquals(BodySignalEventPacket.EventKind.STORED_IMPACT_ATTACK, decoded.kind());
        assertEquals(9.0F, decoded.amount(), 1e-6F);
    }

    @Test
    void allCeremonyKindsCameraSpringAndSurgeryRitualRoundTrip() {
        for (BodySignalEventPacket.EventKind kind : BodySignalEventPacket.EventKind.values()) {
            BodySignalEventPacket decoded = roundTrip(new BodySignalEventPacket(kind, 3.25F, 42));
            assertEquals(kind, decoded.kind());
            assertEquals(3.25F, decoded.amount(), 1e-6F);
            assertEquals(42, decoded.entityId());
        }

        com.arsenalgraft.client.chrono.CameraSpringShake.reset();
        com.arsenalgraft.client.chrono.CameraSpringShake.impulse(1.5F, 0.8F, 1.0F);
        com.arsenalgraft.client.chrono.CameraSpringShake.step(0.02F);
        org.junit.jupiter.api.Assertions.assertTrue(
                Math.abs(com.arsenalgraft.client.chrono.CameraSpringShake.pitchOffset()) > 0.01F);
        for (int i = 0; i < 120; i++) {
            com.arsenalgraft.client.chrono.CameraSpringShake.step(0.02F);
        }
        org.junit.jupiter.api.Assertions.assertFalse(com.arsenalgraft.client.chrono.CameraSpringShake.active());

        assertEquals(1.0D, com.arsenalgraft.body.ClinicalSurgeryRitual.postOpDampeningFactor(
                com.arsenalgraft.body.ClinicalSurgeryRitual.POST_OP_DURATION_TICKS), 1e-6);
        assertEquals(0.5D, com.arsenalgraft.body.ClinicalSurgeryRitual.postOpDampeningFactor(
                com.arsenalgraft.body.ClinicalSurgeryRitual.POST_OP_DURATION_TICKS / 2), 1e-6);
        assertEquals(0.0D, com.arsenalgraft.body.ClinicalSurgeryRitual.postOpDampeningFactor(0), 1e-6);
    }
}

