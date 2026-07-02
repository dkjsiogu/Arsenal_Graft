package com.arsenalgraft.network;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.menu.ModificationComponentMenu;
import com.arsenalgraft.progression.ArsenalProgression;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.Optional;
import java.util.UUID;

public record OpenModificationConfigPacket(String modificationId) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<OpenModificationConfigPacket> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "open_modification_config"));

    public static final StreamCodec<FriendlyByteBuf, OpenModificationConfigPacket> STREAM_CODEC =
            StreamCodec.of(OpenModificationConfigPacket::encode, OpenModificationConfigPacket::decode);

    private static void encode(FriendlyByteBuf buf, OpenModificationConfigPacket packet) {
        buf.writeUtf(packet.modificationId != null ? packet.modificationId : "");
    }

    private static OpenModificationConfigPacket decode(FriendlyByteBuf buf) {
        return new OpenModificationConfigPacket(buf.readUtf());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(OpenModificationConfigPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                open(player, packet.modificationId);
            }
        });
    }

    private static void open(ServerPlayer player, String modificationId) {
        Optional<UUID> parsedSlotId = parseModificationId(modificationId);
        if (parsedSlotId.isEmpty()) {
            ArsenalGraft.LOGGER.warn("Invalid modification config id from {}: {}", player.getName().getString(), modificationId);
            return;
        }
        UUID slotId = parsedSlotId.get();

        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        InstalledModification modification = data.getModification(slotId);
        if (modification == null) {
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.not_your_modification"));
            return;
        }

        ModificationComponentMenu.findFirstConfigurableComponent(modification).ifPresentOrElse(target -> {
            player.openMenu(new SimpleMenuProvider(
                    (containerId, inventory, p) -> new ModificationComponentMenu(containerId, inventory,
                            modification, target.componentType()),
                    target.title()
            ), buf -> ModificationComponentMenu.writeOpenData(buf, modification, target.componentType()));
            ArsenalProgression.recordConfiguration(player);
        }, () -> player.sendSystemMessage(Component.translatable("message.arsenalgraft.no_configurable_component")));
    }

    static Optional<UUID> parseModificationId(String modificationId) {
        try {
            return Optional.of(UUID.fromString(modificationId));
        } catch (Exception e) {
            return Optional.empty();
        }
    }
}
