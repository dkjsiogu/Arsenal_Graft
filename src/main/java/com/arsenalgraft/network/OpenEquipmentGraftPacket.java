package com.arsenalgraft.network;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.menu.EquipmentGraftMenu;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** 工坊只请求打开菜单；实际装备和付款不接受客户端物品数据。 */
public record OpenEquipmentGraftPacket() implements CustomPacketPayload {
    public static final Type<OpenEquipmentGraftPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
            ArsenalGraft.MODID, "open_equipment_graft"));
    public static final StreamCodec<FriendlyByteBuf, OpenEquipmentGraftPacket> STREAM_CODEC =
            StreamCodec.unit(new OpenEquipmentGraftPacket());

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(OpenEquipmentGraftPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player && player.isAlive())
                player.openMenu(new SimpleMenuProvider((id, inventory, owner) -> new EquipmentGraftMenu(id, inventory),
                        Component.translatable("gui.arsenalgraft.workshop.equipment_graft")));
        });
    }
}
