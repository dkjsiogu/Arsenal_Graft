package com.arsenalgraft.network;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.component.VoidAspectAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record ChangeVoidAspectSpellPacket(int delta, boolean book) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<ChangeVoidAspectSpellPacket> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "change_void_aspect_spell"));

    public static final StreamCodec<FriendlyByteBuf, ChangeVoidAspectSpellPacket> STREAM_CODEC =
            StreamCodec.of(ChangeVoidAspectSpellPacket::encode, ChangeVoidAspectSpellPacket::decode);

    private static void encode(FriendlyByteBuf buf, ChangeVoidAspectSpellPacket packet) {
        buf.writeVarInt(packet.delta);
        buf.writeBoolean(packet.book);
    }

    private static ChangeVoidAspectSpellPacket decode(FriendlyByteBuf buf) {
        return new ChangeVoidAspectSpellPacket(buf.readVarInt(), buf.readBoolean());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ChangeVoidAspectSpellPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                change(player, packet.delta, packet.book);
            }
        });
    }

    private static void change(ServerPlayer player, int delta, boolean book) {
        int clampedDelta = clampDelta(delta);
        if (clampedDelta == 0) {
            return;
        }
        if (!com.arsenalgraft.magic.ActiveSkills.entries(player).isEmpty()) {
            if (com.arsenalgraft.magic.ArcaneArts.change(player, clampedDelta, book)) {
                com.arsenalgraft.events.PlayerDataSyncHandler.syncModificationData(player, "术式切换");
            }
            return;
        }
        var instance = VoidAspectAccess.findFirst(player).orElse(null);
        if (instance == null) {
            return;
        }
        boolean changed = book
                ? VoidAspectAccess.changeBook(instance, clampedDelta)
                : VoidAspectAccess.changeSpell(instance, clampedDelta);
        if (changed) {
            com.arsenalgraft.magic.ArcaneArts.followBookSelection(player);
            com.arsenalgraft.events.PlayerDataSyncHandler.syncModificationData(player, "虚相法术切换");
        }
    }

    static int clampDelta(int delta) {
        return Math.max(-1, Math.min(1, delta));
    }
}
