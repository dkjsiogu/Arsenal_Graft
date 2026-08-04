package com.arsenalgraft.network;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * 服务端 → 客户端:右键宿主部署点(空手)后,让客户端打开终端宿主标签并刷新宿主列表。
 * 数据本身由 {@link SyncHostConfigPacket} 单独下发。
 */
public record OpenHostConfigPacket() implements CustomPacketPayload {
    public static final Type<OpenHostConfigPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "open_host_config"));

    public static final StreamCodec<FriendlyByteBuf, OpenHostConfigPacket> STREAM_CODEC =
            StreamCodec.of(OpenHostConfigPacket::encode, OpenHostConfigPacket::decode);

    private static void encode(FriendlyByteBuf buf, OpenHostConfigPacket packet) {
    }

    private static OpenHostConfigPacket decode(FriendlyByteBuf buf) {
        return new OpenHostConfigPacket();
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(OpenHostConfigPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketBridge.handleOpenHostConfig(packet));
    }
}
