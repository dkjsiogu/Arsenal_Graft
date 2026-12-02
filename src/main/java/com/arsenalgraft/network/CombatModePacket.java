package com.arsenalgraft.network;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.combat.CombatIntelligenceController;
import com.arsenalgraft.combat.MagicTargetingController;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record CombatModePacket(Change change) implements CustomPacketPayload {

    public enum Change { TARGET_MODE, TRIGGER_MODE, SCOPE }

    public static final CustomPacketPayload.Type<CombatModePacket> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "combat_mode"));

    public static final StreamCodec<FriendlyByteBuf, CombatModePacket> STREAM_CODEC =
            StreamCodec.of(
                    CombatModePacket::encode,
                    CombatModePacket::decode
            );

    private static void encode(FriendlyByteBuf buf, CombatModePacket packet) {
        buf.writeEnum(packet.change);
    }

    private static CombatModePacket decode(FriendlyByteBuf buf) {
        return new CombatModePacket(buf.readEnum(Change.class));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(CombatModePacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                switch (packet.change) {
                    case TARGET_MODE -> {
                        CombatIntelligenceController.cycleMode(player, false);
                        MagicTargetingController.cycleMode(player);
                    }
                    case TRIGGER_MODE -> CombatIntelligenceController.cycleMode(player, true);
                    case SCOPE -> CombatIntelligenceController.cycleScope(player);
                }
            }
        });
    }
}
