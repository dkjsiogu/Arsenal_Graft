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
                BodySignalEventPacket.EventKind.PARRY, 4.5F);
        BodySignalEventPacket decoded = roundTrip(packet);
        assertEquals(BodySignalEventPacket.EventKind.PARRY, decoded.kind());
        assertEquals(4.5F, decoded.amount(), 1e-6F);
    }

    @Test
    void storedImpactEventRoundTrips() {
        BodySignalEventPacket packet = new BodySignalEventPacket(
                BodySignalEventPacket.EventKind.STORED_IMPACT_ATTACK, 9.0F);
        BodySignalEventPacket decoded = roundTrip(packet);
        assertEquals(BodySignalEventPacket.EventKind.STORED_IMPACT_ATTACK, decoded.kind());
        assertEquals(9.0F, decoded.amount(), 1e-6F);
    }

    @Test
    void overheatEventRoundTrips() {
        BodySignalEventPacket packet = new BodySignalEventPacket(
                BodySignalEventPacket.EventKind.OVERHEAT, 0.75F);
        BodySignalEventPacket decoded = roundTrip(packet);
        assertEquals(BodySignalEventPacket.EventKind.OVERHEAT, decoded.kind());
        assertEquals(0.75F, decoded.amount(), 1e-6F);
    }

    @Test
    void rejectionOverloadRoundTrips() {
        BodySignalEventPacket packet = new BodySignalEventPacket(
                BodySignalEventPacket.EventKind.REJECTION_OVERLOAD, 2.5F);
        BodySignalEventPacket decoded = roundTrip(packet);
        assertEquals(BodySignalEventPacket.EventKind.REJECTION_OVERLOAD, decoded.kind());
        assertEquals(2.5F, decoded.amount(), 1e-6F);
    }

    @Test
    void arcaneOverloadRoundTrips() {
        BodySignalEventPacket packet = new BodySignalEventPacket(
                BodySignalEventPacket.EventKind.ARCANE_OVERLOAD, 3.5F);
        BodySignalEventPacket decoded = roundTrip(packet);
        assertEquals(BodySignalEventPacket.EventKind.ARCANE_OVERLOAD, decoded.kind());
        assertEquals(3.5F, decoded.amount(), 1e-6F);
    }

    @Test
    void neuralOverloadRoundTrips() {
        BodySignalEventPacket packet = new BodySignalEventPacket(
                BodySignalEventPacket.EventKind.NEURAL_OVERLOAD, 1.75F);
        BodySignalEventPacket decoded = roundTrip(packet);
        assertEquals(BodySignalEventPacket.EventKind.NEURAL_OVERLOAD, decoded.kind());
        assertEquals(1.75F, decoded.amount(), 1e-6F);
    }
}
