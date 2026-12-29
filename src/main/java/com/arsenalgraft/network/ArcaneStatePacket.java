package com.arsenalgraft.network;

import com.arsenalgraft.magic.ActiveSkills;
import com.arsenalgraft.capability.ArsenalCapabilities;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;
import java.util.UUID;

/** 只同步术式恢复期，避免每次法身施法重发整个改造库存。 */
public record ArcaneStatePacket(ResourceLocation dimension, List<Recovery> recoveries) implements CustomPacketPayload {
    public record Recovery(UUID source, int ticks) {}
    public static final Type<ArcaneStatePacket> TYPE = new Type<>(ResourceLocation.parse("arsenalgraft:arcane_state"));
    public static final StreamCodec<FriendlyByteBuf, ArcaneStatePacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> {
                buf.writeResourceLocation(packet.dimension);
                buf.writeCollection(packet.recoveries, (b, entry) -> { b.writeUUID(entry.source); b.writeVarInt(entry.ticks); });
            }, buf -> new ArcaneStatePacket(buf.readResourceLocation(),
                    buf.readList(b -> new Recovery(b.readUUID(), b.readVarInt()))));

    public static ArcaneStatePacket from(ServerPlayer player) {
        java.util.ArrayList<Recovery> recoveries = new java.util.ArrayList<>(ActiveSkills.entries(player).stream()
                .map(entry -> new Recovery(entry.modification().getSlotId(), entry.cooldown())).toList());
        var data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        for (var protocol : data.getCustomProtocols()) {
            recoveries.add(new Recovery(ActiveSkills.protocolSource(protocol.id()),
                    ActiveSkills.protocolCooldown(player, protocol.id())));
        }
        return new ArcaneStatePacket(player.level().dimension().location(), recoveries);
    }

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    public static void handle(ArcaneStatePacket packet, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketBridge.handleArcaneState(packet));
    }
}
