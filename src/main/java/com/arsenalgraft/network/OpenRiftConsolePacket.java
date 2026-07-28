package com.arsenalgraft.network;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * S2C:请求客户端打开镇守控制台(改造终端的 RIFT 面板)。由祭坛右键在服务端发出,
 * 发送前服务端已经 {@code syncPreparedStructure} 同步了该祭坛的结构扫描,面板打开即有数据。
 */
public record OpenRiftConsolePacket() implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<OpenRiftConsolePacket> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "open_rift_console"));

    public static final StreamCodec<FriendlyByteBuf, OpenRiftConsolePacket> STREAM_CODEC =
            StreamCodec.unit(new OpenRiftConsolePacket());

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(OpenRiftConsolePacket packet, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketBridge.handleOpenRiftConsole(packet));
    }
}
