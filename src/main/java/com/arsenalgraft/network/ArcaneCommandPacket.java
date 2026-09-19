package com.arsenalgraft.network;

import com.arsenalgraft.entity.ArcaneIncarnationEntity;
import com.arsenalgraft.events.PlayerDataSyncHandler;
import com.arsenalgraft.magic.ArcaneArts;
import com.arsenalgraft.magic.ArcaneRuntime;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** 客户端只传术式选择或意图；法身归属、集火目标与守点位置由服务端判定。 */
public record ArcaneCommandPacket(Action action, String selection) implements CustomPacketPayload {
    public enum Action { SELECT, FOLLOW, GUARD, FOCUS, RETURN }
    public static final Type<ArcaneCommandPacket> TYPE = new Type<>(ResourceLocation.parse("arsenalgraft:arcane_command"));
    public static final StreamCodec<FriendlyByteBuf, ArcaneCommandPacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> { buf.writeEnum(packet.action); buf.writeUtf(packet.selection, 96); },
            buf -> new ArcaneCommandPacket(buf.readEnum(Action.class), buf.readUtf(96)));

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(ArcaneCommandPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) execute(player, packet.action, packet.selection);
        });
    }

    public static boolean execute(ServerPlayer player, Action action, String selection) {
        if (!player.isAlive() || player.isSpectator()) return false;
        if (action == Action.SELECT) {
            if (!ArcaneArts.select(player, selection)) return false;
            PlayerDataSyncHandler.syncModificationData(player, "术式选择");
            return true;
        }
        var projection = ArcaneRuntime.projection(player.getUUID());
        if (projection == null || projection.level() != player.level()) return false;
        var aim = ArcaneRuntime.aim(player, action == Action.FOCUS ? 24 : 48);
        BlockPos at = BlockPos.containing(aim.position());
        if (action == Action.FOCUS && aim.target() == null) {
            ArcaneRuntime.message(player, "message.arsenalgraft.arcane.no_target");
            return false;
        }
        if (action == Action.GUARD && !player.serverLevel().hasChunkAt(at)) return false;
        projection.command(ArcaneIncarnationEntity.Command.valueOf(action.name()), at, aim.target());
        return true;
    }
}
