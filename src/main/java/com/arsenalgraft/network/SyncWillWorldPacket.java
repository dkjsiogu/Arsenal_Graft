package com.arsenalgraft.network;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.realm.SovereignDecree;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** 维度主权法令与回溯次数 S2C 同步包。 */
public record SyncWillWorldPacket(
        String dimension,
        SovereignDecree.SkyMode sky,
        SovereignDecree.GravityMode gravity,
        boolean sanctuary,
        boolean canIssueDecree,
        int undoCount
) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<SyncWillWorldPacket> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "sync_will_world"));

    public static final StreamCodec<FriendlyByteBuf, SyncWillWorldPacket> STREAM_CODEC =
            StreamCodec.of(SyncWillWorldPacket::encode, SyncWillWorldPacket::decode);

    private static void encode(FriendlyByteBuf buf, SyncWillWorldPacket p) {
        buf.writeUtf(p.dimension == null ? "" : p.dimension, 128);
        buf.writeEnum(p.sky);
        buf.writeEnum(p.gravity);
        buf.writeBoolean(p.sanctuary);
        buf.writeBoolean(p.canIssueDecree);
        buf.writeVarInt(p.undoCount);
    }

    private static SyncWillWorldPacket decode(FriendlyByteBuf buf) {
        return new SyncWillWorldPacket(
                buf.readUtf(128),
                buf.readEnum(SovereignDecree.SkyMode.class),
                buf.readEnum(SovereignDecree.GravityMode.class),
                buf.readBoolean(),
                buf.readBoolean(),
                buf.readVarInt());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(SyncWillWorldPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketBridge.handleSyncWillWorld(packet));
    }
}
