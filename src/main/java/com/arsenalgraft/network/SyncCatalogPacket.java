package com.arsenalgraft.network;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.api.TemplateSummary;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * 同步改造库包 - 服务端向客户端下发已注册改造模板的摘要列表
 *
 * 因为 {@link ModificationRegistry} 只在服务端由数据包填充，专用服上客户端
 * 注册表为空，需借此包让「改造库」界面在客户端可用。
 */
public record SyncCatalogPacket(List<TemplateSummary> summaries) implements CustomPacketPayload {
    private static final int MAX_SUMMARIES = 1024;
    private static final int MAX_TOTAL_TEXT_CHARS = 262_144;
    private static final Logger LOGGER = LoggerFactory.getLogger(SyncCatalogPacket.class);

    public static final CustomPacketPayload.Type<SyncCatalogPacket> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "sync_catalog"));

    public static final StreamCodec<FriendlyByteBuf, SyncCatalogPacket> STREAM_CODEC =
            StreamCodec.of(SyncCatalogPacket::encode, SyncCatalogPacket::decode);

    public SyncCatalogPacket {
        if (summaries.size() > MAX_SUMMARIES) {
            throw new IllegalArgumentException("Catalog summary count exceeds limit: " + summaries.size());
        }
        int textChars = summaries.stream().mapToInt(TemplateSummary::encodedTextChars).sum();
        if (textChars > MAX_TOTAL_TEXT_CHARS) {
            throw new IllegalArgumentException("Catalog summary text exceeds limit: " + textChars);
        }
        summaries = List.copyOf(summaries);
    }

    private static void encode(FriendlyByteBuf buf, SyncCatalogPacket packet) {
        buf.writeVarInt(packet.summaries.size());
        for (TemplateSummary s : packet.summaries) {
            s.write(buf);
        }
    }

    private static SyncCatalogPacket decode(FriendlyByteBuf buf) {
        int n = buf.readVarInt();
        if (n < 0 || n > MAX_SUMMARIES) {
            throw new DecoderException("Invalid catalog summary count: " + n);
        }
        List<TemplateSummary> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            list.add(TemplateSummary.read(buf));
        }
        return new SyncCatalogPacket(list);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** 客户端处理：写入客户端缓存。 */
    public static void handle(SyncCatalogPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketBridge.handleSyncCatalog(packet));
    }

    /** 从服务端当前注册表构建同步包。 */
    public static SyncCatalogPacket create() {
        List<TemplateSummary> list = new ArrayList<>();
        for (ModificationTemplate template : ModificationRegistry.getAllTemplates()) {
            if (list.size() >= MAX_SUMMARIES) {
                LOGGER.warn("Catalog sync truncated to {} summaries; registered templates exceed client packet limit",
                        MAX_SUMMARIES);
                break;
            }
            TemplateSummary summary = TemplateSummary.from(template);
            int nextTextChars = list.stream().mapToInt(TemplateSummary::encodedTextChars).sum()
                    + summary.encodedTextChars();
            if (nextTextChars > MAX_TOTAL_TEXT_CHARS) {
                LOGGER.warn("Catalog sync truncated before {}; summary text would exceed {} chars",
                        template.getId(), MAX_TOTAL_TEXT_CHARS);
                break;
            }
            list.add(summary);
        }
        return new SyncCatalogPacket(list);
    }
}
