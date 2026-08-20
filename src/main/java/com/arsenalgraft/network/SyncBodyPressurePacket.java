package com.arsenalgraft.network;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalValue;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 服务端 → 客户端:身体压力信号快照。
 *
 * <p>压力信号(过热/排异/奥压/神经过载)的黑板在服务端,客户端无法读到持续值。
 * 这个包把某个玩家的四个压力强度周期下发,供客户端在该玩家身体上渲染世界内特效。
 * 广播给追踪该玩家实体的所有客户端(以及本人),让附近玩家也能看到其过热/奥压等状态。</p>
 */
public record SyncBodyPressurePacket(int playerId, float heat, float rejection,
                                     float arcanePressure, float neuralOverload)
        implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<SyncBodyPressurePacket> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "sync_body_pressure"));

    public static final StreamCodec<FriendlyByteBuf, SyncBodyPressurePacket> STREAM_CODEC =
            StreamCodec.of(SyncBodyPressurePacket::encode, SyncBodyPressurePacket::decode);

    /** 从服务端信号黑板读取某个玩家的四个压力强度,打包成快照。 */
    public static SyncBodyPressurePacket fromNetwork(int playerId, BodySignalNetwork network) {
        return new SyncBodyPressurePacket(
                playerId,
                strength(network, BodySignal.HEAT),
                strength(network, BodySignal.REJECTION),
                strength(network, BodySignal.ARCANE_PRESSURE),
                strength(network, BodySignal.NEURAL_OVERLOAD));
    }

    /** 广播给追踪该玩家实体的所有客户端(含本人)。 */
    public static void broadcast(ServerPlayer player, BodySignalNetwork network) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, fromNetwork(player.getId(), network));
    }

    public boolean isEmpty() {
        return heat <= 0.0f && rejection <= 0.0f && arcanePressure <= 0.0f && neuralOverload <= 0.0f;
    }

    private static float strength(BodySignalNetwork network, BodySignal signal) {
        var value = network.read(signal).map(BodySignalValue::strength);
        return value.map(s -> (float) (double) s).orElse(0.0f);
    }

    private static void encode(FriendlyByteBuf buf, SyncBodyPressurePacket packet) {
        buf.writeInt(packet.playerId());
        buf.writeFloat(packet.heat());
        buf.writeFloat(packet.rejection());
        buf.writeFloat(packet.arcanePressure());
        buf.writeFloat(packet.neuralOverload());
    }

    private static SyncBodyPressurePacket decode(FriendlyByteBuf buf) {
        return new SyncBodyPressurePacket(buf.readInt(), buf.readFloat(), buf.readFloat(),
                buf.readFloat(), buf.readFloat());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(SyncBodyPressurePacket packet, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketBridge.handleSyncBodyPressure(packet));
    }
}
