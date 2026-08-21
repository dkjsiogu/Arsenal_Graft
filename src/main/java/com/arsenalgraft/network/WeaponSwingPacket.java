package com.arsenalgraft.network;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.network.ClientPacketBridge;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.List;

/**
 * 武器挥舞动画包
 *
 * 服务端 → 客户端
 * 通知客户端播放机械臂武器的挥舞动画
 */
public record WeaponSwingPacket(
        int playerId,
        int targetId,
        double targetX,
        double targetY,
        double targetZ,
        List<ItemStack> weapons
) implements CustomPacketPayload {
    private static final int MAX_SWING_WEAPONS = 32;

    public WeaponSwingPacket {
        if (weapons.size() > MAX_SWING_WEAPONS) {
            weapons = List.copyOf(weapons.subList(0, MAX_SWING_WEAPONS));
        } else {
            weapons = List.copyOf(weapons);
        }
    }

    public static final CustomPacketPayload.Type<WeaponSwingPacket> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "weapon_swing"));

    public static final StreamCodec<RegistryFriendlyByteBuf, WeaponSwingPacket> STREAM_CODEC =
            StreamCodec.of(
                    WeaponSwingPacket::encode,
                    WeaponSwingPacket::decode
            );

    private static void encode(RegistryFriendlyByteBuf buf, WeaponSwingPacket packet) {
        buf.writeInt(packet.playerId);
        buf.writeInt(packet.targetId);
        buf.writeDouble(packet.targetX);
        buf.writeDouble(packet.targetY);
        buf.writeDouble(packet.targetZ);
        buf.writeInt(packet.weapons.size());
        for (ItemStack weapon : packet.weapons) {
            ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, weapon);
        }
    }

    private static WeaponSwingPacket decode(RegistryFriendlyByteBuf buf) {
        int playerId = buf.readInt();
        int targetId = buf.readInt();
        double targetX = buf.readDouble();
        double targetY = buf.readDouble();
        double targetZ = buf.readDouble();
        int count = buf.readInt();
        if (count < 0 || count > MAX_SWING_WEAPONS) {
            throw new DecoderException("Invalid swing weapon count: " + count);
        }
        List<ItemStack> weapons = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            weapons.add(ItemStack.OPTIONAL_STREAM_CODEC.decode(buf));
        }
        return new WeaponSwingPacket(playerId, targetId, targetX, targetY, targetZ, weapons);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** 客户端处理：播放机械臂挥击动画。 */
    public static void handle(WeaponSwingPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketBridge.handleWeaponSwing(packet));
    }
}
