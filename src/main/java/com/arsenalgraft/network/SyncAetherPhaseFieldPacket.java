package com.arsenalgraft.network;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.chrono.AetherPhaseTimeField;
import com.arsenalgraft.chrono.AetherPhaseTimeFieldRuntime;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * 服务端 → 客户端:以太相时间场状态同步。
 *
 * <p>把激活时间缓滞改造的玩家位置/半径/强度广播给追踪该玩家实体的客户端(含本人),
 * 让附近玩家也能看到/感受到领域。</p>
 */
public record SyncAetherPhaseFieldPacket(int playerId, double x, double y, double z,
                                         double radius, double strength)
        implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<SyncAetherPhaseFieldPacket> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "sync_aether_phase_field"));

    public static final StreamCodec<FriendlyByteBuf, SyncAetherPhaseFieldPacket> STREAM_CODEC =
            StreamCodec.of(SyncAetherPhaseFieldPacket::encode, SyncAetherPhaseFieldPacket::decode);

    /** 从服务端领域状态生成同步包。 */
    public static SyncAetherPhaseFieldPacket fromServer(ServerPlayer player) {
        // 发<b>实际生效</b>的半径/强度而不是默认值:引擎功率不足时领域会降效运行,
        // 客户端的穹顶尺寸与残影强度必须跟着退,否则画面显示的是一个并不存在的完全体领域。
        AetherPhaseTimeField field = AetherPhaseTimeFieldRuntime.effectiveField(player);
        double radius = field != null ? field.radius() : AetherPhaseTimeFieldRuntime.DEFAULT_RADIUS;
        double strength = field != null ? field.strength() : AetherPhaseTimeFieldRuntime.DEFAULT_STRENGTH;
        return new SyncAetherPhaseFieldPacket(
                player.getId(),
                player.getX(), player.getY(), player.getZ(),
                radius, strength
        );
    }

    /** 广播给追踪该玩家实体的所有客户端(含本人)。 */
    public static void broadcast(ServerPlayer player) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, fromServer(player));
    }

    private static void encode(FriendlyByteBuf buf, SyncAetherPhaseFieldPacket packet) {
        buf.writeInt(packet.playerId());
        buf.writeDouble(packet.x());
        buf.writeDouble(packet.y());
        buf.writeDouble(packet.z());
        buf.writeDouble(packet.radius());
        buf.writeDouble(packet.strength());
    }

    private static SyncAetherPhaseFieldPacket decode(FriendlyByteBuf buf) {
        return new SyncAetherPhaseFieldPacket(
                buf.readInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readDouble(), buf.readDouble()
        );
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(SyncAetherPhaseFieldPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketBridge.handleSyncAetherPhaseField(packet));
    }
}