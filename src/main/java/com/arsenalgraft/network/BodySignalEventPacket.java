package com.arsenalgraft.network;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * 服务端 → 客户端:身体信号关键时刻的轻量事件通知。
 *
 * <p>信号黑板在服务端,纯客户端无法知道"刚才格挡成功/蓄了一次重击/过热了"。
 * 这些是战斗手感的核心,所以服务端在关键时刻发一条事件,客户端弹浮字+音效。
 * 事件很稀疏(格挡/蓄能重击/过热),不会刷屏。
 *
 * <p>entityId 标识事件来源实体(谁被打了/谁格挡了),客户端据此把特效渲染到正确的人身上。
 * 0 表示来源不明(仅弹浮字,无特效)。
 */
public record BodySignalEventPacket(EventKind kind, float amount, int entityId) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<BodySignalEventPacket> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "body_signal_event"));

    public static final StreamCodec<FriendlyByteBuf, BodySignalEventPacket> STREAM_CODEC =
            StreamCodec.of(BodySignalEventPacket::encode, BodySignalEventPacket::decode);

    public enum EventKind {
        PARRY,
        STORED_IMPACT_ATTACK,
        MANA_SHIELD_ABSORB,
        SURGERY_IMPLANT,
        SURGERY_EXTRACT,
        ASSIMILATION_CEREMONY,
        AMPLIFIER_OVERHEAT,
        CORE_EXPAND,
        CLINICAL_TABLE_OPEN,
        CLINICAL_TABLE_EXTRACT,
        PROTOTYPE_UNLOCKED,
        OUTPOST_DISCOVERED,
        ARROW_CATCH,
        ARROW_REDIRECT,
        OPERATION_BLOCKED,
        DEFENSE_FAILURE
    }

    public static void send(net.minecraft.server.level.ServerPlayer player, EventKind kind, float amount) {
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,
                new BodySignalEventPacket(kind, amount, player.getId()));
    }

    /** 广播给所有追踪该实体的玩家(旁观者也能看到护盾特效)。 */
    public static void broadcast(net.minecraft.server.level.ServerPlayer player, EventKind kind, float amount) {
        var packet = new BodySignalEventPacket(kind, amount, player.getId());
        // 受击者自己
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player, packet);
        // 追踪此玩家的其他玩家(旁观者)
        for (net.minecraft.server.level.ServerPlayer viewer : player.server.getPlayerList().getPlayers()) {
            if (viewer != player && viewer.hasLineOfSight(player)) {
                net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(viewer, packet);
            }
        }
    }

    private static void encode(FriendlyByteBuf buf, BodySignalEventPacket packet) {
        buf.writeEnum(packet.kind());
        buf.writeFloat(packet.amount());
        buf.writeInt(packet.entityId());
    }

    private static BodySignalEventPacket decode(FriendlyByteBuf buf) {
        return new BodySignalEventPacket(buf.readEnum(EventKind.class), buf.readFloat(), buf.readInt());
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(BodySignalEventPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketBridge.handleBodySignalEvent(packet));
    }
}
