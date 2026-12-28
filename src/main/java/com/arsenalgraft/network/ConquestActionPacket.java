package com.arsenalgraft.network;

import net.minecraft.network.chat.Component;
import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.rift.RiftRitualRoute;
import com.arsenalgraft.rift.conquest.ConquestRuntime;
import com.arsenalgraft.rift.conquest.ConquestInventory;
import com.arsenalgraft.rift.conquest.ConquestCrafting;
import com.arsenalgraft.rift.conquest.ConquestDelivery;
import com.arsenalgraft.rift.conquest.ConquestPvP;
import com.arsenalgraft.rift.conquest.ConquestSavedData;
import com.arsenalgraft.rift.conquest.ConquestSacrifices;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/** 终端只提交动作与选择，所有权限、价格和战斗结果由服务端确定。 */
public record ConquestActionPacket(Action action, int value, UUID target, String key, long amount, UUID order)
        implements CustomPacketPayload {
    public static final Type<ConquestActionPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "conquest_action"));
    public static final StreamCodec<FriendlyByteBuf, ConquestActionPacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> {
                buf.writeEnum(packet.action);
                buf.writeVarInt(packet.value);
                buf.writeUUID(packet.target);
                buf.writeUtf(packet.key, 256);
                buf.writeVarLong(packet.amount);
                buf.writeUUID(packet.order);
            }, buf -> new ConquestActionPacket(buf.readEnum(Action.class), buf.readVarInt(), buf.readUUID(),
                    buf.readUtf(256), buf.readVarLong(), buf.readUUID()));

    public static ConquestActionPacket of(Action action) { return of(action, 0); }
    public static ConquestActionPacket of(Action action, int value) {
        return new ConquestActionPacket(action, value, new UUID(0, 0), "", 0, UUID.randomUUID());
    }

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(ConquestActionPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player) || !player.isAlive() || player.isSpectator()) return;
            switch (packet.action) {
                case SYNC -> { ConquestRuntime.invalidateSources(player.getUUID()); ConquestRuntime.sync(player); }
                case REALM_SYNC, REALM_HOME, REALM_MANIFEST, REALM_RESEARCH, REALM_OPEN, REALM_RETURN, REALM_CLOSE,
                        REALM_ESCAPE, REALM_GUEST, REALM_BUILDER, REALM_REVOKE, REALM_WORK_QUOTE, REALM_WORK_CONFIRM,
                        REALM_CONDENSE_TARGET, REALM_CONDENSE_APPROVE, REALM_CONDENSE_ARM, REALM_CONDENSE_COMMIT,
                        REALM_CHANNEL_BIND, REALM_EXTRACT ->
                        com.arsenalgraft.realm.RealmRuntime.get(player.server).control().handle(player, packet);
                case PREVIEW_MECHANICAL -> ConquestRuntime.preview(player, RiftRitualRoute.MECHANICAL);
                case PREVIEW_FLESH -> ConquestRuntime.preview(player, RiftRitualRoute.FLESH);
                case PREVIEW_MAGIC -> ConquestRuntime.preview(player, RiftRitualRoute.MAGIC);
                case HEIGHT -> {
                    if (Math.abs((long) packet.value) <= 16) ConquestRuntime.adjustPreview(player, packet.value, false);
                }
                case ROTATE -> ConquestRuntime.adjustPreview(player, 0, true);
                case BUILD_ARM -> com.arsenalgraft.rift.conquest.CoreBuildConfirmation.arm(player, packet.target, packet.order, packet.value == 1);
                case BUILD -> ConquestRuntime.build(player, packet.target, packet.order);
                case DISMANTLE -> ConquestRuntime.dismantle(player);
                case CHALLENGE -> ConquestRuntime.challenge(player, packet.value);
                case CONTEST_OPEN -> ConquestPvP.declare(player, packet.target);
                case ABORT -> ConquestRuntime.abort(player);
                case TRAVEL -> ConquestRuntime.travel(player, packet.value);
                case JOIN -> ConquestRuntime.join(player, packet.target);
                case LEAVE -> ConquestRuntime.leave(player);
                case SACRIFICE_PROPOSE -> ConquestSacrifices.propose(player, packet.key, packet.target);
                case SACRIFICE_APPROVE -> ConquestSacrifices.approve(player, packet.target, packet.value == 1);
                case SACRIFICE_PLEDGE -> {
                    var item = ResourceLocation.tryParse(packet.key);
                    if (item != null) ConquestSacrifices.pledge(player, packet.target, item, packet.amount);
                }
                case SACRIFICE_ARM -> ConquestSacrifices.arm(player, packet.target, packet.value == 1);
                case SACRIFICE_COMMIT -> ConquestSacrifices.commit(player, packet.target);
                case GIVE_RESOURCE, GIVE_UNIT -> give(player, packet);
                case WITHDRAW, DEPOSIT, CRAFT, FILL, PLACE, VARIANT, LIVING_MODE -> resource(player, packet);
            }
        });
    }

    private static void resource(ServerPlayer player, ConquestActionPacket packet) {
        var own = player.getData(com.arsenalgraft.capability.ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        if (packet.order == null || own.orderCompleted(packet.order)) return;
        var id = packet.key.isEmpty() ? null : ResourceLocation.tryParse(packet.key);
        if (id == null && packet.action != Action.DEPOSIT) return;
        own.completeRequestOrder(packet.order);
        try {
            boolean success = switch (packet.action) {
                case WITHDRAW -> ConquestInventory.withdraw(player, id, packet.amount) > 0;
                case DEPOSIT -> ConquestInventory.depositOrCalibrate(player, id);
                case CRAFT -> ConquestCrafting.craft(player, id, packet.amount);
                case FILL -> ConquestDelivery.fillContainer(player, id);
                case PLACE -> ConquestDelivery.place(player, id);
                case VARIANT -> ConquestDelivery.deliverVariant(player, id, packet.value);
                case LIVING_MODE -> ConquestSavedData.get(player.server).setLivingMode(player.getUUID(),
                        player.level().dimension().location(), id.getPath().replace("living/", ""), packet.value == 1);
                default -> false;
            };
            if (!success) ConquestRuntime.tell(player, Component.translatable("message.arsenalgraft.conquest.action_failed"));
        } catch (ArithmeticException error) {
            ConquestRuntime.tell(player, Component.translatable("message.arsenalgraft.conquest.over_limit"));
        }
        ConquestRuntime.sync(player);
    }

    private static void give(ServerPlayer player, ConquestActionPacket packet) {
        ServerPlayer recipient = player.server.getPlayerList().getPlayer(packet.target);
        if (recipient == null || recipient == player) return;
        var data = ConquestSavedData.get(player.server);
        boolean success = false;
        try {
            if (packet.action == Action.GIVE_RESOURCE) {
                var resource = ResourceLocation.tryParse(packet.key);
                if (resource != null) success = data.giveResource(packet.order, player.getUUID(), recipient.getUUID(), resource, packet.amount);
            } else {
                success = data.giveUnit(packet.order, player.level().dimension().location(), UUID.fromString(packet.key),
                        player.getUUID(), recipient.getUUID(), packet.amount);
            }
        } catch (IllegalArgumentException | ArithmeticException exception) {
            ConquestRuntime.tell(player, Component.translatable("message.arsenalgraft.conquest.transfer_failed"));
        }
        if (success) ConquestRuntime.tell(recipient, packet.action == Action.GIVE_UNIT
                        ? Component.translatable("message.arsenalgraft.conquest.transferred_unit", player.getName())
                        : Component.translatable("message.arsenalgraft.conquest.transferred_resource", player.getName(), packet.amount, packet.key));
        ConquestRuntime.sync(player); ConquestRuntime.sync(recipient);
    }

    public enum Action {
        SYNC, PREVIEW_MECHANICAL, PREVIEW_FLESH, PREVIEW_MAGIC, HEIGHT, ROTATE,
        BUILD, DISMANTLE, CHALLENGE, ABORT, TRAVEL, JOIN, LEAVE,
        WITHDRAW, DEPOSIT, CRAFT, FILL, PLACE, VARIANT, LIVING_MODE,
        SACRIFICE_PROPOSE, SACRIFICE_APPROVE, SACRIFICE_PLEDGE, SACRIFICE_ARM, SACRIFICE_COMMIT,
        GIVE_RESOURCE, GIVE_UNIT, BUILD_ARM,
        REALM_SYNC, REALM_HOME, REALM_MANIFEST, REALM_RESEARCH, REALM_OPEN, REALM_RETURN, REALM_CLOSE,
        REALM_ESCAPE, REALM_GUEST, REALM_BUILDER, REALM_REVOKE, REALM_WORK_QUOTE, REALM_WORK_CONFIRM,
        REALM_CONDENSE_TARGET, REALM_CONDENSE_APPROVE, REALM_CONDENSE_ARM, REALM_CONDENSE_COMMIT,
        REALM_CHANNEL_BIND, REALM_EXTRACT, CONTEST_OPEN
    }
}
