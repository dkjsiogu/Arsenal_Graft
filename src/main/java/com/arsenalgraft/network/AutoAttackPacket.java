package com.arsenalgraft.network;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.combat.CombatIntelligenceController;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

public record AutoAttackPacket(
        int targetEntityId,
        boolean attackDown,
        boolean attackStarted,
        boolean release
) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<AutoAttackPacket> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "auto_attack"));

    public static final StreamCodec<FriendlyByteBuf, AutoAttackPacket> STREAM_CODEC =
            StreamCodec.of(
                    AutoAttackPacket::encode,
                    AutoAttackPacket::decode
            );

    private static void encode(FriendlyByteBuf buf, AutoAttackPacket packet) {
        buf.writeInt(packet.targetEntityId);
        buf.writeBoolean(packet.attackDown);
        buf.writeBoolean(packet.attackStarted);
        buf.writeBoolean(packet.release);
    }

    private static AutoAttackPacket decode(FriendlyByteBuf buf) {
        return new AutoAttackPacket(
                buf.readInt(),
                buf.readBoolean(),
                buf.readBoolean(),
                buf.readBoolean()
        );
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(AutoAttackPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                com.arsenalgraft.combat.RangedWeaponRuntime.request(player, packet.targetEntityId, packet.attackDown, packet.release);
                CombatIntelligenceController.handleRequest(
                        player,
                        packet.targetEntityId,
                        packet.attackDown,
                        packet.attackStarted,
                        packet.release
                );
            }
        });
    }

    public static void cleanupPlayer(UUID playerId) {
        CombatIntelligenceController.cleanupPlayer(playerId);
        com.arsenalgraft.combat.RangedWeaponRuntime.cleanup(playerId);
    }

    public static AutoAttackPacket create(int targetEntityId, boolean attackDown,
                                          boolean attackStarted, boolean release) {
        return new AutoAttackPacket(targetEntityId, attackDown, attackStarted, release);
    }

    public static AutoAttackPacket createRelease() {
        return new AutoAttackPacket(-1, false, false, true);
    }
}
