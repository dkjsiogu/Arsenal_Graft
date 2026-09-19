package com.arsenalgraft.network;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.component.VoidAspectAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record SelectVoidAspectSpellPacket(int bookSlot, int spellIndex) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<SelectVoidAspectSpellPacket> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "select_void_aspect_spell"));

    public static final StreamCodec<FriendlyByteBuf, SelectVoidAspectSpellPacket> STREAM_CODEC =
            StreamCodec.of(SelectVoidAspectSpellPacket::encode, SelectVoidAspectSpellPacket::decode);

    private static void encode(FriendlyByteBuf buf, SelectVoidAspectSpellPacket packet) {
        buf.writeVarInt(packet.bookSlot);
        buf.writeVarInt(packet.spellIndex);
    }

    private static SelectVoidAspectSpellPacket decode(FriendlyByteBuf buf) {
        return new SelectVoidAspectSpellPacket(buf.readVarInt(), buf.readVarInt());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(SelectVoidAspectSpellPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                select(player, packet.bookSlot, packet.spellIndex);
            }
        });
    }

    private static void select(ServerPlayer player, int bookSlot, int spellIndex) {
        int clampedSlot = clampBookSlot(bookSlot);
        int clampedSpell = clampSpellIndex(spellIndex);
        var instance = VoidAspectAccess.findFirst(player).orElse(null);
        if (instance == null) {
            return;
        }
        boolean changed = clampedSpell < 0
                ? VoidAspectAccess.selectBookSlot(instance, clampedSlot)
                : VoidAspectAccess.selectSpell(instance, clampedSlot, clampedSpell);
        if (changed) {
            com.arsenalgraft.magic.ArcaneArts.followBookSelection(player);
            com.arsenalgraft.events.PlayerDataSyncHandler.syncModificationData(player, "虚相法术选择");
        }
    }

    static int clampBookSlot(int bookSlot) {
        return Math.max(0, Math.min(53, bookSlot));
    }

    static int clampSpellIndex(int spellIndex) {
        return Math.max(-1, Math.min(255, spellIndex));
    }
}
