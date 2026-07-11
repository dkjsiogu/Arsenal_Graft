package com.arsenalgraft.network;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.rift.RiftDebugPreviewState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Server-to-client selector for temporary rift debug preview resources. */
public record SyncRiftDebugPreviewPacket(
        String modularResource,
        ResourceKey<Level> dimension,
        BlockPos altarPos) implements CustomPacketPayload {
    public static final Type<SyncRiftDebugPreviewPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "sync_rift_debug_preview"));

    public static final StreamCodec<FriendlyByteBuf, SyncRiftDebugPreviewPacket> STREAM_CODEC =
            StreamCodec.of(SyncRiftDebugPreviewPacket::encode, SyncRiftDebugPreviewPacket::decode);

    public SyncRiftDebugPreviewPacket {
        modularResource = modularResource == null ? "" : modularResource;
        dimension = dimension == null ? Level.OVERWORLD : dimension;
        altarPos = altarPos == null ? BlockPos.ZERO : altarPos.immutable();
    }

    private static void encode(FriendlyByteBuf buf, SyncRiftDebugPreviewPacket packet) {
        buf.writeUtf(packet.modularResource(), 128);
        buf.writeResourceLocation(packet.dimension().location());
        buf.writeInt(packet.altarPos().getX());
        buf.writeInt(packet.altarPos().getY());
        buf.writeInt(packet.altarPos().getZ());
    }

    private static SyncRiftDebugPreviewPacket decode(FriendlyByteBuf buf) {
        String modularResource = buf.readUtf(128);
        ResourceKey<Level> dimension = ResourceKey.create(Registries.DIMENSION, buf.readResourceLocation());
        return new SyncRiftDebugPreviewPacket(modularResource,
                dimension,
                new BlockPos(buf.readInt(), buf.readInt(), buf.readInt()));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(SyncRiftDebugPreviewPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (packet.modularResource().isBlank()) {
                RiftDebugPreviewState.clear();
            } else {
                RiftDebugPreviewState.setModularResourcePreview(packet.modularResource(),
                        packet.dimension(), packet.altarPos());
            }
        });
    }
}
