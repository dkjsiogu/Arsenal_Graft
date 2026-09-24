package com.arsenalgraft.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/** 界域俯视快照下发：调色板只发方块状态号，格数据先压缩再上线，光点标记按世界坐标随帧带上。
 * {@code dormant} 表示这一份是界域休眠时从存档直读的最后快照（世界没有被唤醒）。 */
public record RealmSandboxPacket(ResourceLocation dimension, int step, int size, int originX, int originZ,
                                 int[] palette, int[] cells, int[] markers, boolean dormant) implements CustomPacketPayload {
    public static final Type<RealmSandboxPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "realm_sandbox"));
    public static final StreamCodec<FriendlyByteBuf, RealmSandboxPacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> {
                buf.writeResourceLocation(packet.dimension);
                buf.writeVarInt(packet.step);
                buf.writeVarInt(packet.size);
                buf.writeVarInt(packet.originX);
                buf.writeVarInt(packet.originZ);
                buf.writeVarIntArray(packet.palette);
                buf.writeByteArray(packCells(packet.cells));
                buf.writeVarIntArray(packet.markers);
                buf.writeBoolean(packet.dormant);
            },
            buf -> new RealmSandboxPacket(buf.readResourceLocation(), buf.readVarInt(), buf.readVarInt(),
                    buf.readVarInt(), buf.readVarInt(), buf.readVarIntArray(), unpackCells(buf.readByteArray()),
                    buf.readVarIntArray(), buf.readBoolean()));

    public RealmSandboxPacket {
        palette = palette.clone();
        cells = cells.clone();
        markers = markers.clone();
    }

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    public static void handle(RealmSandboxPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketBridge.handleRealmSandbox(packet));
    }

    static byte[] packCells(int[] cells) {
        ByteBuffer raw = ByteBuffer.allocate(cells.length * Integer.BYTES);
        for (int cell : cells) raw.putInt(cell);
        Deflater deflater = new Deflater(Deflater.BEST_SPEED);
        try {
            deflater.setInput(raw.array());
            deflater.finish();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            while (!deflater.finished()) out.write(chunk, 0, deflater.deflate(chunk));
            return out.toByteArray();
        } finally {
            deflater.end();
        }
    }

    static int[] unpackCells(byte[] data) {
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(data);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            while (!inflater.finished()) {
                int read = inflater.inflate(chunk);
                if (read == 0 && inflater.needsInput()) break;
                out.write(chunk, 0, read);
            }
            ByteBuffer raw = ByteBuffer.wrap(out.toByteArray());
            int[] cells = new int[raw.remaining() / Integer.BYTES];
            for (int i = 0; i < cells.length; i++) cells[i] = raw.getInt();
            return cells;
        } catch (java.util.zip.DataFormatException failure) {
            throw new IllegalStateException("沙盘快照解压失败", failure);
        } finally {
            inflater.end();
        }
    }
}
