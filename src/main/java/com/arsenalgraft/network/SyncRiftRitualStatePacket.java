package com.arsenalgraft.network;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.rift.RiftRitualPhase;
import com.arsenalgraft.rift.RiftRitualRoute;
import com.arsenalgraft.rift.RiftRitualState;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Server-to-client sync for rift ritual presentation state. */
public record SyncRiftRitualStatePacket(RiftRitualState state) implements CustomPacketPayload {
    public static final Type<SyncRiftRitualStatePacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "sync_rift_ritual_state"));

    public static final StreamCodec<FriendlyByteBuf, SyncRiftRitualStatePacket> STREAM_CODEC =
            StreamCodec.of(SyncRiftRitualStatePacket::encode, SyncRiftRitualStatePacket::decode);

    private static void encode(FriendlyByteBuf buf, SyncRiftRitualStatePacket packet) {
        RiftRitualState state = packet.state();
        buf.writeResourceLocation(state.packetSafeDimensionKey());
        buf.writeEnum(state.route());
        buf.writeEnum(state.phase());
        buf.writeFloat(state.extractionRate());
        buf.writeFloat(state.dimensionDepletion());
        buf.writeFloat(state.vesselFill());
        buf.writeFloat(state.altarIntegrity());
        buf.writeVarInt(state.backlashThreat());
        buf.writeVarInt(state.deployedHosts());
    }

    private static SyncRiftRitualStatePacket decode(FriendlyByteBuf buf) {
        return new SyncRiftRitualStatePacket(new RiftRitualState(
                buf.readResourceLocation(),
                buf.readEnum(RiftRitualRoute.class),
                buf.readEnum(RiftRitualPhase.class),
                buf.readFloat(),
                buf.readFloat(),
                buf.readFloat(),
                buf.readFloat(),
                buf.readVarInt(),
                buf.readVarInt()
        ));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(SyncRiftRitualStatePacket packet, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketBridge.handleSyncRiftRitualState(packet));
    }
}
