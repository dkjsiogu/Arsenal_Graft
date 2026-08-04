package com.arsenalgraft.network;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * 客户端 → 服务端:打开宿主标签时请求刷新附近宿主列表。
 * 服务端收集玩家 16 格内宿主并回 {@link SyncHostConfigPacket}。
 */
public record RefreshHostConfigRequestPacket() implements CustomPacketPayload {
    public static final Type<RefreshHostConfigRequestPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "refresh_host_config"));

    public static final StreamCodec<FriendlyByteBuf, RefreshHostConfigRequestPacket> STREAM_CODEC =
            StreamCodec.of(RefreshHostConfigRequestPacket::encode, RefreshHostConfigRequestPacket::decode);

    private static void encode(FriendlyByteBuf buf, RefreshHostConfigRequestPacket packet) {
    }

    private static RefreshHostConfigRequestPacket decode(FriendlyByteBuf buf) {
        return new RefreshHostConfigRequestPacket();
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(RefreshHostConfigRequestPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            PacketDistributor.sendToPlayer(player, SyncHostConfigPacket.refresh(
                    SyncHostConfigPacket.collectHostsNear(player.serverLevel(), player.blockPosition(), 16.0D)));
        });
    }
}
