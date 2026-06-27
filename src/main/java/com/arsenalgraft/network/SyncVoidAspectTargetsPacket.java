package com.arsenalgraft.network;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import javax.annotation.Nonnull;
import java.util.ArrayList;
import java.util.List;

public record SyncVoidAspectTargetsPacket(int playerId, long expireGameTime,
                                          List<Target> targets) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<SyncVoidAspectTargetsPacket> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(
                    ArsenalGraft.MODID, "sync_void_aspect_targets"));

    public static final StreamCodec<FriendlyByteBuf, SyncVoidAspectTargetsPacket> STREAM_CODEC =
            StreamCodec.of(SyncVoidAspectTargetsPacket::encode, SyncVoidAspectTargetsPacket::decode);

    public SyncVoidAspectTargetsPacket {
        targets = List.copyOf(targets);
    }

    private static void encode(FriendlyByteBuf buf, SyncVoidAspectTargetsPacket packet) {
        buf.writeVarInt(packet.playerId);
        buf.writeVarLong(packet.expireGameTime);
        buf.writeVarInt(Math.min(packet.targets.size(), 16));
        for (int i = 0; i < Math.min(packet.targets.size(), 16); i++) {
            Target target = packet.targets.get(i);
            buf.writeVarInt(target.bookSlot());
            buf.writeVarInt(target.entityId());
            buf.writeDouble(target.x());
            buf.writeDouble(target.y());
            buf.writeDouble(target.z());
        }
    }

    private static SyncVoidAspectTargetsPacket decode(FriendlyByteBuf buf) {
        int playerId = buf.readVarInt();
        long expireGameTime = buf.readVarLong();
        int count = Math.max(0, Math.min(16, buf.readVarInt()));
        List<Target> targets = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            targets.add(new Target(
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readDouble()
            ));
        }
        return new SyncVoidAspectTargetsPacket(playerId, expireGameTime, targets);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(SyncVoidAspectTargetsPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketBridge.handleVoidAspectTargets(packet));
    }

    @Nonnull
    public static SyncVoidAspectTargetsPacket clear(int playerId) {
        return new SyncVoidAspectTargetsPacket(playerId, 0L, List.of());
    }

    public record Target(int bookSlot, int entityId, double x, double y, double z) {
    }
}
