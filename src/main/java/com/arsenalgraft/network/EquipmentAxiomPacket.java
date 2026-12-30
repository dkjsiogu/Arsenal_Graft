package com.arsenalgraft.network;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.WillSovereignty;
import com.arsenalgraft.equipment.EquipmentAxiom;
import com.arsenalgraft.equipment.EquipmentGraft;
import com.arsenalgraft.equipment.EquipmentGraftEvents;
import com.arsenalgraft.menu.EquipmentGraftMenu;
import com.arsenalgraft.rift.RiftRitualRoute;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/**
 * 装备自由改道、意志词条铭刻与破空气刃挥击包（独立于既有 EquipmentGraftMenu 0..511 按钮协议）。
 */
public record EquipmentAxiomPacket(
        Action action,
        int containerId,
        UUID expectedEquipId,
        String targetId
) implements CustomPacketPayload {

    public enum Action {
        REFORGE_ROUTE,
        TOGGLE_AXIOM,
        SWING_WAVE
    }

    private static final UUID EMPTY_ID = new UUID(0L, 0L);

    public static final CustomPacketPayload.Type<EquipmentAxiomPacket> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "equipment_axiom"));

    public static final StreamCodec<FriendlyByteBuf, EquipmentAxiomPacket> STREAM_CODEC =
            StreamCodec.of(EquipmentAxiomPacket::encode, EquipmentAxiomPacket::decode);

    public static EquipmentAxiomPacket reforge(int containerId, UUID equipId, RiftRitualRoute route) {
        return new EquipmentAxiomPacket(Action.REFORGE_ROUTE, containerId,
                equipId == null ? EMPTY_ID : equipId, route.id());
    }

    public static EquipmentAxiomPacket toggleAxiom(int containerId, UUID equipId, EquipmentAxiom axiom) {
        return new EquipmentAxiomPacket(Action.TOGGLE_AXIOM, containerId,
                equipId == null ? EMPTY_ID : equipId, axiom.id());
    }

    public static EquipmentAxiomPacket swingWave() {
        return new EquipmentAxiomPacket(Action.SWING_WAVE, -1, EMPTY_ID, "");
    }

    private static void encode(FriendlyByteBuf buf, EquipmentAxiomPacket packet) {
        buf.writeEnum(packet.action);
        buf.writeVarInt(packet.containerId);
        buf.writeUUID(packet.expectedEquipId == null ? EMPTY_ID : packet.expectedEquipId);
        buf.writeUtf(packet.targetId == null ? "" : packet.targetId, 64);
    }

    private static EquipmentAxiomPacket decode(FriendlyByteBuf buf) {
        return new EquipmentAxiomPacket(
                buf.readEnum(Action.class),
                buf.readVarInt(),
                buf.readUUID(),
                buf.readUtf(64));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(EquipmentAxiomPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) return;
            switch (packet.action) {
                case SWING_WAVE -> EquipmentGraftEvents.tryFireCrescentWave(player, player.getMainHandItem());
                case REFORGE_ROUTE -> handleReforge(player, packet);
                case TOGGLE_AXIOM -> handleToggleAxiom(player, packet);
            }
        });
    }

    private static void handleReforge(ServerPlayer player, EquipmentAxiomPacket packet) {
        if (!(player.containerMenu instanceof EquipmentGraftMenu menu)
                || menu.containerId != packet.containerId
                || !menu.stillValid(player)) {
            return;
        }
        if (!player.isCreative() && WillSovereignty.of(player).tier().rank() < 2) {
            menu.setActionStatus(3);
            return;
        }
        ItemStack current = menu.equipment();
        EquipmentGraft.ImprintV2 imprint = EquipmentGraft.readV2(current);
        if (imprint == null || !imprint.id().equals(packet.expectedEquipId)) {
            menu.setActionStatus(3);
            return;
        }
        RiftRitualRoute target = null;
        for (RiftRitualRoute route : RiftRitualRoute.values()) {
            if (route.id().equals(packet.targetId)) {
                target = route;
                break;
            }
        }
        if (target == null || target == imprint.route()) return;
        ItemStack reforged = EquipmentGraft.reforgeRoute(current, target);
        if (reforged == null) {
            menu.setActionStatus(3);
            return;
        }
        menu.replaceEquipment(reforged, 1);
        player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.PLAYERS, 0.7F, 1.25F);
        player.serverLevel().sendParticles(ParticleTypes.END_ROD,
                player.getX(), player.getY() + 1.0D, player.getZ(), 10, 0.25D, 0.25D, 0.25D, 0.03D);
    }

    private static void handleToggleAxiom(ServerPlayer player, EquipmentAxiomPacket packet) {
        if (!(player.containerMenu instanceof EquipmentGraftMenu menu)
                || menu.containerId != packet.containerId
                || !menu.stillValid(player)) {
            return;
        }
        ItemStack current = menu.equipment();
        EquipmentGraft.ImprintV2 imprint = EquipmentGraft.readV2(current);
        EquipmentAxiom axiom = EquipmentAxiom.byId(packet.targetId);
        if (imprint == null || axiom == null || !imprint.id().equals(packet.expectedEquipId)) {
            menu.setActionStatus(3);
            return;
        }
        boolean alreadyPresent = imprint.axioms().contains(axiom);
        if (!EquipmentAxiom.canInscribe(player, axiom, imprint.axioms().size(), alreadyPresent)) {
            menu.setActionStatus(2);
            return;
        }
        ItemStack updated = EquipmentGraft.toggleAxiom(current, axiom, WillSovereignty.maxAxiomSlots(player));
        if (updated == null) {
            menu.setActionStatus(3);
            return;
        }
        menu.replaceEquipment(updated, 1);
        player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.ENCHANTMENT_TABLE_USE,
                SoundSource.PLAYERS, 0.65F, alreadyPresent ? 0.85F : 1.35F);
        player.serverLevel().sendParticles(ParticleTypes.ENCHANT,
                player.getX(), player.getY() + 1.0D, player.getZ(), 12, 0.3D, 0.3D, 0.3D, 0.05D);
    }
}
