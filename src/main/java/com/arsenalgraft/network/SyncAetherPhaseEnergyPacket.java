package com.arsenalgraft.network;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.energy.AetherPhaseEnergy;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * 服务端 → 客户端:以太相能量当前值同步。
 *
 * <p>与魔能同步包同构;客户端 HUD 用它显示以太相能量。无限模式下 current == max,
 * 客户端收到后可按满格显示。</p>
 */
public record SyncAetherPhaseEnergyPacket(double current, double max) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<SyncAetherPhaseEnergyPacket> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "sync_aether_phase_energy"));

    public static final StreamCodec<FriendlyByteBuf, SyncAetherPhaseEnergyPacket> STREAM_CODEC =
            StreamCodec.of(SyncAetherPhaseEnergyPacket::encode, SyncAetherPhaseEnergyPacket::decode);

    public static void sendTo(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, new SyncAetherPhaseEnergyPacket(
                AetherPhaseEnergy.current(player), AetherPhaseEnergy.max(player)));
    }

    private static void encode(FriendlyByteBuf buf, SyncAetherPhaseEnergyPacket packet) {
        buf.writeDouble(packet.current());
        buf.writeDouble(packet.max());
    }

    private static SyncAetherPhaseEnergyPacket decode(FriendlyByteBuf buf) {
        return new SyncAetherPhaseEnergyPacket(buf.readDouble(), buf.readDouble());
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(SyncAetherPhaseEnergyPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketBridge.handleSyncAetherPhaseEnergy(packet));
    }
}
