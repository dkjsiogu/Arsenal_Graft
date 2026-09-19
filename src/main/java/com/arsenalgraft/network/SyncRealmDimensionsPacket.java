package com.arsenalgraft.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;

/** 只同步当前运行维度，历史世界不进入每位客户端的活动列表。 */
public record SyncRealmDimensionsPacket(List<ResourceLocation> dimensions) implements CustomPacketPayload {
    public static final Type<SyncRealmDimensionsPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "realm_dimensions"));
    public static final StreamCodec<FriendlyByteBuf, SyncRealmDimensionsPacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> buf.writeCollection(packet.dimensions, FriendlyByteBuf::writeResourceLocation),
            buf -> new SyncRealmDimensionsPacket(buf.readList(FriendlyByteBuf::readResourceLocation)));

    public SyncRealmDimensionsPacket { dimensions = List.copyOf(dimensions); }
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    public static void handle(SyncRealmDimensionsPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketBridge.handleRealmDimensions(packet));
    }
}
