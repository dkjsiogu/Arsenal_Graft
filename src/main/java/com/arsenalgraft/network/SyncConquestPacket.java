package com.arsenalgraft.network;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** 只发送接收者库存与公共征服状态。 */
public record SyncConquestPacket(CompoundTag snapshot) implements CustomPacketPayload {
    public static final Type<SyncConquestPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("arsenalgraft", "conquest_state"));
    public static final StreamCodec<FriendlyByteBuf, SyncConquestPacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> buf.writeNbt(packet.snapshot), buf -> new SyncConquestPacket(java.util.Objects.requireNonNull(buf.readNbt())));

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    public static void handle(SyncConquestPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketBridge.handleConquest(packet));
    }
}
