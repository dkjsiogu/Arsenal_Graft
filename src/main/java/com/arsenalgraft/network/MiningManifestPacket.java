package com.arsenalgraft.network;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** 服务端成功结算采掘后广播的一次性过程反馈。 */
public record MiningManifestPacket(BlockPos origin, int radius, Route route, int sourceId)
        implements CustomPacketPayload {
    public enum Route { MECHANICAL, FLESH, MAGIC }

    public static final Type<MiningManifestPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "mining_manifest"));
    public static final StreamCodec<FriendlyByteBuf, MiningManifestPacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> {
                buf.writeBlockPos(packet.origin());
                buf.writeVarInt(packet.radius());
                buf.writeEnum(packet.route());
                buf.writeVarInt(packet.sourceId());
            },
            buf -> new MiningManifestPacket(buf.readBlockPos(), buf.readVarInt(),
                    buf.readEnum(Route.class), buf.readVarInt()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(MiningManifestPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketBridge.handleMiningManifest(packet));
    }
}
