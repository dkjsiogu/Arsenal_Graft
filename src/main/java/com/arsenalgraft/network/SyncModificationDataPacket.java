package com.arsenalgraft.network;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * 同步改造数据包 - 服务端向客户端同步玩家改造数据
 */
public record SyncModificationDataPacket(CompoundTag data) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<SyncModificationDataPacket> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "sync_modification_data"));

    public static final StreamCodec<FriendlyByteBuf, SyncModificationDataPacket> STREAM_CODEC =
            StreamCodec.of(
                    SyncModificationDataPacket::encode,
                    SyncModificationDataPacket::decode
            );

    private static void encode(FriendlyByteBuf buf, SyncModificationDataPacket packet) {
        buf.writeNbt(packet.data);
    }

    private static SyncModificationDataPacket decode(FriendlyByteBuf buf) {
        CompoundTag tag = buf.readNbt();
        return new SyncModificationDataPacket(tag != null ? tag : new CompoundTag());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** 客户端处理：写入玩家改造数据。 */
    public static void handle(SyncModificationDataPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketBridge.handleSyncModificationData(packet));
    }

    /**
     * 从玩家数据创建同步包
     */
    public static SyncModificationDataPacket fromPlayer(Player player) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        return new SyncModificationDataPacket(data.serializeNBT(player.registryAccess()));
    }
}
