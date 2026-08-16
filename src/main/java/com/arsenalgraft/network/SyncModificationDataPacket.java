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
     * 从玩家数据创建同步包。
     *
     * <p>带大小防护:客户端自定义包上限约 1MiB,54 格改造储物塞满大 NBT 物品(如满潜影盒)会让
     * 编码超限、玩家每次登录被踢,数据又在存档里 → 账号事实卡死。超限时剥离所有组件的物品列表
     * ("Items",仅 Inventory/Heterograft 组件使用)再发送:客户端侧物品视图靠原版容器菜单同步,
     * 这里的降级只影响机械臂渲染的持物显示。</p>
     */
    public static SyncModificationDataPacket fromPlayer(Player player) {
        return new SyncModificationDataPacket(buildSyncNbt(player));
    }

    /** 预留头部空间的 NBT 大小上限(客户端 payload 硬限制约 1MiB)。 */
    static final int MAX_SYNC_NBT_BYTES = 768 * 1024;

    /**
     * 构建带大小防护的同步 NBT(自己与远程旁观者两种同步包共用)。
     *
     * <p>超限时剥离所有组件的物品列表("Items",仅 Inventory/Heterograft 组件序列化使用该键):
     * 降级只影响机械臂渲染的持物显示,不阻断同步。</p>
     */
    static CompoundTag buildSyncNbt(Player player) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        CompoundTag tag = data.serializeNBT(player.registryAccess());
        if (tag.sizeInBytes() > MAX_SYNC_NBT_BYTES) {
            int before = tag.sizeInBytes();
            stripItemLists(tag);
            ArsenalGraft.LOGGER.warn(
                    "玩家 {} 的改造数据同步包过大({} 字节 > 上限 {}),已剥离物品列表后发送({} 字节)。"
                            + "请检查其改造储物内是否堆放了大 NBT 物品。",
                    player.getName().getString(), before, MAX_SYNC_NBT_BYTES, tag.sizeInBytes());
        }
        return tag;
    }

    /** 递归移除所有 "Items" 列表(仅 Inventory/Heterograft 组件序列化使用该键)。 */
    private static void stripItemLists(CompoundTag tag) {
        tag.remove("Items");
        for (String key : tag.getAllKeys()) {
            if (tag.get(key) instanceof CompoundTag child) {
                stripItemLists(child);
            } else if (tag.get(key) instanceof net.minecraft.nbt.ListTag list) {
                for (int i = 0; i < list.size(); i++) {
                    if (list.get(i) instanceof CompoundTag entry) {
                        stripItemLists(entry);
                    }
                }
            }
        }
    }
}
