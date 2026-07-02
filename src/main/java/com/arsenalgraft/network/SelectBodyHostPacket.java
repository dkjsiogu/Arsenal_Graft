package com.arsenalgraft.network;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.BodyHostType;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.Objects;

/** Client request to select which body host profile resolves the player's installed organ load. */
public record SelectBodyHostPacket(BodyHostType hostType) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<SelectBodyHostPacket> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(
                    ArsenalGraft.MODID, "select_body_host"));

    public static final StreamCodec<FriendlyByteBuf, SelectBodyHostPacket> STREAM_CODEC =
            StreamCodec.of(SelectBodyHostPacket::encode, SelectBodyHostPacket::decode);

    public SelectBodyHostPacket {
        hostType = Objects.requireNonNullElse(hostType, BodyHostType.PLAYER_BODY);
    }

    private static void encode(FriendlyByteBuf buf, SelectBodyHostPacket packet) {
        buf.writeEnum(packet.hostType);
    }

    private static SelectBodyHostPacket decode(FriendlyByteBuf buf) {
        return new SelectBodyHostPacket(buf.readEnum(BodyHostType.class));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** Applies the selected host on the server and syncs the canonical player data back to the client. */
    public static void handle(SelectBodyHostPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
            data.setSelectedBodyHostType(packet.hostType());
            PlayerBodySignalRuntime.refreshInstalledLoad(player);
            PacketDistributor.sendToPlayer(player, SyncModificationDataPacket.fromPlayer(player));
        });
    }
}
