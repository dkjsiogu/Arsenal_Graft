package com.arsenalgraft.network;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/**
 * 远程玩家改造数据同步包 - 服务端向"正在追踪该玩家"的客户端同步其改造数据。
 *
 * <p>自己的数据走 {@link SyncModificationDataPacket}(写入本地 capability);
 * 其他玩家的数据走本包,客户端存入 {@link com.arsenalgraft.capability.RemotePlayerModifications},
 * 供机械臂/虚相书等第三人称渲染读取。触发点:StartTracking(进入视野)与任何改造数据变更。</p>
 */
public record SyncTrackedModificationDataPacket(UUID playerId, CompoundTag data) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<SyncTrackedModificationDataPacket> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "sync_tracked_modification_data"));

    public static final StreamCodec<FriendlyByteBuf, SyncTrackedModificationDataPacket> STREAM_CODEC =
            StreamCodec.of(
                    SyncTrackedModificationDataPacket::encode,
                    SyncTrackedModificationDataPacket::decode
            );

    private static void encode(FriendlyByteBuf buf, SyncTrackedModificationDataPacket packet) {
        buf.writeUUID(packet.playerId);
        buf.writeNbt(packet.data);
    }

    private static SyncTrackedModificationDataPacket decode(FriendlyByteBuf buf) {
        UUID playerId = buf.readUUID();
        CompoundTag tag = buf.readNbt();
        return new SyncTrackedModificationDataPacket(playerId, tag != null ? tag : new CompoundTag());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** 客户端处理:写入远程玩家改造数据存储。 */
    public static void handle(SyncTrackedModificationDataPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketBridge.handleSyncTrackedModificationData(packet));
    }

    /** 从玩家数据创建同步包(大小防护与 {@link SyncModificationDataPacket} 共用)。 */
    public static SyncTrackedModificationDataPacket fromPlayer(Player player) {
        return new SyncTrackedModificationDataPacket(player.getUUID(), SyncModificationDataPacket.buildSyncNbt(player));
    }
}
