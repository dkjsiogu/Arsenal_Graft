package com.arsenalgraft.network;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * 服务端 → 客户端：搬山、物理战斗与封锁晶核崩裂的统一世界空间 3D 特效广播包。
 *
 * <p>服务端只在真实动作结算时派发稀疏事件，客户端按独立动作曲线渲染 3D 几何与像素贴图，
 * 避免依赖高频粒子刷屏或产生视觉污染。</p>
 */
public record WorldVfxPacket(
        Kind kind,
        double x, double y, double z,
        float dirX, float dirY, float dirZ,
        float radius,
        float scale,
        int colorRgb,
        int variant,
        int durationTicks
) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<WorldVfxPacket> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "world_vfx"));

    public static final StreamCodec<FriendlyByteBuf, WorldVfxPacket> STREAM_CODEC =
            StreamCodec.of(WorldVfxPacket::encode, WorldVfxPacket::decode);

    private static final double BROADCAST_RANGE_SQR = 96.0D * 96.0D;

    public enum Kind {
        MOUNTAIN_COMPRESS,
        MOUNTAIN_DEPLOY,
        MOUNTAIN_FURNACE_FEED,
        MOUNTAIN_SMASH_DROP,
        MOUNTAIN_SMASH_IMPACT,
        BLADE_WAVE,
        GROUND_SLAM,
        STEAM_BLAST,
        CHAIN_ARC,
        PULSE_RING,
        DEFLECT_SHIELD,
        GUILLOTINE_SLASH,
        BLEED_BURST,
        BLOCKER_SHATTER,
        PROTOCOL_BEAM,
        ECHO_GHOST
    }

    public static void broadcast(ServerLevel level, Kind kind,
                                 double x, double y, double z,
                                 float dirX, float dirY, float dirZ,
                                 float radius, float scale,
                                 int colorRgb, int variant, int durationTicks) {
        if (level == null) return;
        WorldVfxPacket packet = new WorldVfxPacket(kind, x, y, z, dirX, dirY, dirZ,
                radius, scale, colorRgb & 0x00FFFFFF, variant, Math.max(4, Math.min(200, durationTicks)));
        for (ServerPlayer player : level.players()) {
            double dx = player.getX() - x;
            double dy = player.getY() - y;
            double dz = player.getZ() - z;
            if (dx * dx + dy * dy + dz * dz <= BROADCAST_RANGE_SQR) {
                PacketDistributor.sendToPlayer(player, packet);
            }
        }
    }

    private static void encode(FriendlyByteBuf buf, WorldVfxPacket p) {
        buf.writeEnum(p.kind);
        buf.writeDouble(p.x);
        buf.writeDouble(p.y);
        buf.writeDouble(p.z);
        buf.writeFloat(p.dirX);
        buf.writeFloat(p.dirY);
        buf.writeFloat(p.dirZ);
        buf.writeFloat(p.radius);
        buf.writeFloat(p.scale);
        buf.writeInt(p.colorRgb);
        buf.writeVarInt(p.variant);
        buf.writeVarInt(p.durationTicks);
    }

    private static WorldVfxPacket decode(FriendlyByteBuf buf) {
        return new WorldVfxPacket(
                buf.readEnum(Kind.class),
                buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readFloat(), buf.readFloat(), buf.readFloat(),
                buf.readFloat(), buf.readFloat(),
                buf.readInt() & 0x00FFFFFF,
                buf.readVarInt(),
                Math.max(4, Math.min(200, buf.readVarInt()))
        );
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(WorldVfxPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketBridge.handleWorldVfx(packet));
    }
}
