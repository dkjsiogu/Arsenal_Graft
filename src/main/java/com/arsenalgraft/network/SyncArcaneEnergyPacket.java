package com.arsenalgraft.network;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.energy.ArcaneEnergy;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * 服务端 → 客户端:魔能当前值同步。
 *
 * <p>魔能静态池只在服务端;客户端 HUD 显示魔能需要这个轻量 S2C 包。发送节奏由
 * {@link #sendTo(ServerPlayer)} 的调用方控制(默认每 10 tick 一次 + 登录/切换维度/重生补发),
 * 不做每 tick 全量广播,避免无意义的网络开销。</p>
 */
public record SyncArcaneEnergyPacket(double current, double max) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<SyncArcaneEnergyPacket> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "sync_arcane_energy"));

    public static final StreamCodec<FriendlyByteBuf, SyncArcaneEnergyPacket> STREAM_CODEC =
            StreamCodec.of(SyncArcaneEnergyPacket::encode, SyncArcaneEnergyPacket::decode);

    public static void sendTo(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, new SyncArcaneEnergyPacket(
                ArcaneEnergy.current(player), ArcaneEnergy.max(player)));
    }

    private static void encode(FriendlyByteBuf buf, SyncArcaneEnergyPacket packet) {
        buf.writeDouble(packet.current());
        buf.writeDouble(packet.max());
    }

    private static SyncArcaneEnergyPacket decode(FriendlyByteBuf buf) {
        return new SyncArcaneEnergyPacket(buf.readDouble(), buf.readDouble());
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(SyncArcaneEnergyPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketBridge.handleSyncArcaneEnergy(packet));
    }
}