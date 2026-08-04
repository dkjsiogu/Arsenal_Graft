package com.arsenalgraft.network;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.rift.RiftRitualPhase;
import com.arsenalgraft.rift.RiftRitualRoute;
import com.arsenalgraft.rift.RiftRitualRuntime;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * 镇守控制台的操作请求(玩法动作)。
 *
 * <p>只保留终端按钮真正要用的动作:启动(选流派)、中断、维护、稳相、归还。
 * 调试/验收动作(场景搭建、伪造受击脉冲、强制相位、自动领取)已迁出本包,
 * 改由 {@code /arsenal} 命令(权限 2)+ {@code RiftDebugScenes} 提供——那类动作
 * 能清区块、刷怪、改难度、传玩家,不该放在客户端可直达的 C2S 路径上。
 */
public record RiftRitualActionPacket(Action action) implements CustomPacketPayload {
    public static final Type<RiftRitualActionPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "rift_ritual_action"));

    public static final StreamCodec<FriendlyByteBuf, RiftRitualActionPacket> STREAM_CODEC =
            StreamCodec.of(RiftRitualActionPacket::encode, RiftRitualActionPacket::decode);

    public RiftRitualActionPacket {
        action = action == null ? Action.RETURN : action;
    }

    private static void encode(FriendlyByteBuf buf, RiftRitualActionPacket packet) {
        buf.writeEnum(packet.action);
    }

    private static RiftRitualActionPacket decode(FriendlyByteBuf buf) {
        return new RiftRitualActionPacket(buf.readEnum(Action.class));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(RiftRitualActionPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            switch (packet.action()) {
                case START_MECHANICAL -> startRift(player, RiftRitualRoute.MECHANICAL);
                case START_MAGIC -> startRift(player, RiftRitualRoute.MAGIC);
                case START_SURVIVAL -> startRift(player, RiftRitualRoute.SURVIVAL);
                case START_HETEROGRAFT -> startRift(player, RiftRitualRoute.HETEROGRAFT);
                case START_HYBRID -> startRift(player, RiftRitualRoute.HYBRID);
                case INTERRUPT -> RiftRitualRuntime.setPhase(player, RiftRitualPhase.INTERRUPTED);
                case MAINTAIN -> RiftRitualRuntime.maintain(player);
                case STABILIZE -> RiftRitualRuntime.stabilize(player);
                case RETURN -> RiftRitualRuntime.requestReturn(player);
            }
        });
    }

    private static void startRift(ServerPlayer player, RiftRitualRoute route) {
        PacketDistributor.sendToPlayer(player,
                new SyncRiftDebugPreviewPacket("", player.serverLevel().dimension(), BlockPos.ZERO));
        RiftRitualRuntime.startDemo(player, route);
    }

    public enum Action {
        START_MECHANICAL,
        START_MAGIC,
        START_SURVIVAL,
        START_HETEROGRAFT,
        START_HYBRID,
        INTERRUPT,
        MAINTAIN,
        STABILIZE,
        RETURN
    }
}
