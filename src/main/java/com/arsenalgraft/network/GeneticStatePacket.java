package com.arsenalgraft.network;

import com.arsenalgraft.component.impl.GeneticComponent;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** 基因器官的真实恢复状态和一次性动作反馈，同步给本人及观察者。 */
public record GeneticStatePacket(ResourceLocation dimension, int playerId, GeneticComponent.Kind kind,
                                 float debt, int cooldown, int injuryTicks, boolean active, boolean flying, boolean fatigued,
                                 Action action, Vec3 origin, float strength) implements CustomPacketPayload {
    public enum Action { NONE, STRIKE, FLIGHT, COLLISION, LANDING, REPAIR }
    public static final Type<GeneticStatePacket> TYPE = new Type<>(ResourceLocation.parse("arsenalgraft:genetic_state"));
    public static final StreamCodec<FriendlyByteBuf, GeneticStatePacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> {
                buf.writeResourceLocation(packet.dimension); buf.writeVarInt(packet.playerId); buf.writeEnum(packet.kind);
                buf.writeFloat(packet.debt); buf.writeVarInt(packet.cooldown); buf.writeVarInt(packet.injuryTicks);
                buf.writeBoolean(packet.active); buf.writeBoolean(packet.flying); buf.writeBoolean(packet.fatigued);
                buf.writeEnum(packet.action); buf.writeVec3(packet.origin); buf.writeFloat(packet.strength);
            }, buf -> new GeneticStatePacket(buf.readResourceLocation(), buf.readVarInt(), buf.readEnum(GeneticComponent.Kind.class),
                    buf.readFloat(), buf.readVarInt(), buf.readVarInt(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean(),
                    buf.readEnum(Action.class), buf.readVec3(), buf.readFloat()));

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    public static void handle(GeneticStatePacket packet, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketBridge.handleGeneticState(packet));
    }
}
