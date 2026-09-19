package com.arsenalgraft.network;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** 世界改造界面只接收当前请求的一页，不携带冻结生成器或历史世界目录。 */
public record RealmStatePacket(CompoundTag state) implements CustomPacketPayload {
    public static final Type<RealmStatePacket> TYPE = new Type<>(ResourceLocation.parse("arsenalgraft:realm_state"));
    public static final StreamCodec<FriendlyByteBuf, RealmStatePacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> buf.writeNbt(packet.state), buf -> new RealmStatePacket(java.util.Objects.requireNonNull(buf.readNbt())));

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    public static void handle(RealmStatePacket packet, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketBridge.handleRealmState(packet));
    }
}
