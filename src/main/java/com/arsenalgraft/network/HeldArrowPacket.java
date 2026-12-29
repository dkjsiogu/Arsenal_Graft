package com.arsenalgraft.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** 告知附近客户端暂缓原箭的自行模拟，避免它在第一人称视野里坠落。 */
public record HeldArrowPacket(int playerId, int arrowId, boolean held) implements CustomPacketPayload {
    public static final Type<HeldArrowPacket> TYPE = new Type<>(ResourceLocation.parse("arsenalgraft:held_arrow"));
    public static final StreamCodec<FriendlyByteBuf, HeldArrowPacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> {
                buf.writeVarInt(packet.playerId);
                buf.writeVarInt(packet.arrowId);
                buf.writeBoolean(packet.held);
            }, buf -> new HeldArrowPacket(buf.readVarInt(), buf.readVarInt(), buf.readBoolean()));
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(HeldArrowPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketBridge.handleHeldArrow(packet));
    }
}
