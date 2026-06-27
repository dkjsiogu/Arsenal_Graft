package com.arsenalgraft.network;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.combat.MagicTargetingController;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

public record MagicTargetingPacket(
        int targetEntityId,
        boolean castDown,
        boolean castStarted,
        boolean release
) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<MagicTargetingPacket> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "magic_targeting"));

    public static final StreamCodec<FriendlyByteBuf, MagicTargetingPacket> STREAM_CODEC =
            StreamCodec.of(
                    MagicTargetingPacket::encode,
                    MagicTargetingPacket::decode
            );

    private static void encode(FriendlyByteBuf buf, MagicTargetingPacket packet) {
        buf.writeInt(packet.targetEntityId);
        buf.writeBoolean(packet.castDown);
        buf.writeBoolean(packet.castStarted);
        buf.writeBoolean(packet.release);
    }

    private static MagicTargetingPacket decode(FriendlyByteBuf buf) {
        return new MagicTargetingPacket(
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

    public static void handle(MagicTargetingPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                MagicTargetingController.handleRequest(
                        player,
                        packet.targetEntityId,
                        packet.castDown,
                        packet.castStarted,
                        packet.release
                );
            }
        });
    }

    public static void cleanupPlayer(UUID playerId) {
        MagicTargetingController.cleanupPlayer(playerId);
    }

    public static MagicTargetingPacket create(int targetEntityId, boolean castDown,
                                              boolean castStarted, boolean release) {
        return new MagicTargetingPacket(targetEntityId, castDown, castStarted, release);
    }

    public static MagicTargetingPacket createRelease() {
        return new MagicTargetingPacket(-1, false, false, true);
    }
}
