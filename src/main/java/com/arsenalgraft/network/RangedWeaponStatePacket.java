package com.arsenalgraft.network;

import com.arsenalgraft.component.impl.RangedWeaponComponent;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** 服务端武装状态与实际束流端点，同步给本体和正在追踪的观察者。 */
public record RangedWeaponStatePacket(ResourceLocation dimension, int playerId, RangedWeaponComponent.Kind kind,
                                     RangedWeaponComponent.State state, Vec3 origin, Vec3 end,
                                     float charge, float power, float heat, int ammunition, boolean shot)
        implements CustomPacketPayload {
    public static final Type<RangedWeaponStatePacket> TYPE = new Type<>(ResourceLocation.parse("arsenalgraft:ranged_weapon"));
    public static final StreamCodec<FriendlyByteBuf, RangedWeaponStatePacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> {
                buf.writeResourceLocation(packet.dimension); buf.writeVarInt(packet.playerId); buf.writeEnum(packet.kind); buf.writeEnum(packet.state);
                buf.writeVec3(packet.origin); buf.writeVec3(packet.end); buf.writeFloat(packet.charge);
                buf.writeFloat(packet.power); buf.writeFloat(packet.heat); buf.writeVarInt(packet.ammunition); buf.writeBoolean(packet.shot);
            }, buf -> new RangedWeaponStatePacket(buf.readResourceLocation(), buf.readVarInt(), buf.readEnum(RangedWeaponComponent.Kind.class),
                    buf.readEnum(RangedWeaponComponent.State.class), buf.readVec3(), buf.readVec3(),
                    buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readVarInt(), buf.readBoolean()));

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    public static void handle(RangedWeaponStatePacket packet, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketBridge.handleRangedWeapon(packet));
    }
}
