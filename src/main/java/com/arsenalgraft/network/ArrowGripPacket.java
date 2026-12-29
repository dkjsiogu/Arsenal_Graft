package com.arsenalgraft.network;

import com.arsenalgraft.combat.ArrowGrip;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** 客户端只上报手势，不能指定拦截目标、速度、位置或伤害。 */
public record ArrowGripPacket(Action action) implements CustomPacketPayload {
    public enum Action { REACH, RELEASE, DROP }
    public static final Type<ArrowGripPacket> TYPE = new Type<>(ResourceLocation.parse("arsenalgraft:arrow_grip"));
    public static final StreamCodec<FriendlyByteBuf, ArrowGripPacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> buf.writeEnum(packet.action), buf -> new ArrowGripPacket(buf.readEnum(Action.class)));
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(ArrowGripPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) ArrowGrip.input(player, packet.action);
        });
    }
}
