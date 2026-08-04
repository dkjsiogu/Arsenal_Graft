package com.arsenalgraft.network;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.BodyHostType;
import com.arsenalgraft.entity.BodyHostEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.List;

/**
 * 服务端 → 客户端:部署点附近的宿主列表(宿主配置界面的数据源)。
 *
 * <p>{@code open=true} 时客户端打开宿主配置界面并展示这批宿主;每次安装/移除后
 * 服务端再发 {@code open=false} 的同包刷新列表,界面保持打开。
 */
public record SyncHostConfigPacket(boolean open, List<HostRow> hosts) implements CustomPacketPayload {
    public static final Type<SyncHostConfigPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "sync_host_config"));

    public static final StreamCodec<FriendlyByteBuf, SyncHostConfigPacket> STREAM_CODEC =
            StreamCodec.of(SyncHostConfigPacket::encode, SyncHostConfigPacket::decode);

    /** 单个宿主行的只读快照。 */
    public record HostRow(
            int hostId,
            String customName,
            BodyHostType type,
            List<ResourceLocation> installedTemplateIds
    ) {
    }

    public SyncHostConfigPacket {
        hosts = hosts == null ? List.of() : List.copyOf(hosts);
    }

    private static void encode(FriendlyByteBuf buf, SyncHostConfigPacket packet) {
        buf.writeBoolean(packet.open());
        List<HostRow> hosts = packet.hosts();
        buf.writeVarInt(hosts.size());
        for (HostRow row : hosts) {
            buf.writeVarInt(row.hostId());
            buf.writeUtf(row.customName() == null ? "" : row.customName());
            buf.writeEnum(row.type());
            List<ResourceLocation> installed = row.installedTemplateIds();
            buf.writeVarInt(installed.size());
            for (ResourceLocation id : installed) {
                buf.writeResourceLocation(id);
            }
        }
    }

    private static SyncHostConfigPacket decode(FriendlyByteBuf buf) {
        boolean open = buf.readBoolean();
        int count = buf.readVarInt();
        List<HostRow> hosts = new ArrayList<>(Math.min(count, 64));
        for (int i = 0; i < count; i++) {
            int hostId = buf.readVarInt();
            String customName = buf.readUtf(256);
            BodyHostType type = buf.readEnum(BodyHostType.class);
            int installedCount = buf.readVarInt();
            List<ResourceLocation> installed = new ArrayList<>(Math.min(installedCount, 64));
            for (int j = 0; j < installedCount; j++) {
                installed.add(buf.readResourceLocation());
            }
            hosts.add(new HostRow(hostId, customName, type, installed));
        }
        return new SyncHostConfigPacket(open, hosts);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(SyncHostConfigPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> ClientPacketBridge.handleSyncHostConfig(packet));
    }

    /** 收集以 {@code center} 为中心、半径 {@code radius} 内所有存活宿主的行快照。 */
    public static List<HostRow> collectHostsNear(ServerLevel level, BlockPos center, double radius) {
        AABB area = AABB.ofSize(center.getCenter(), radius * 2.0D, radius, radius * 2.0D);
        List<HostRow> rows = new ArrayList<>();
        for (BodyHostEntity host : level.getEntitiesOfClass(BodyHostEntity.class, area,
                entity -> entity.isAlive() && !entity.isRemoved())) {
            List<ResourceLocation> installed = host.modificationInventory().getAllModifications().stream()
                    .map(mod -> mod.getTemplateId())
                    .toList();
            rows.add(new HostRow(host.getId(),
                    host.getCustomName() != null ? host.getCustomName().getString() : "",
                    host.bodyHostSpec().hostType(),
                    installed));
        }
        return rows;
    }

    public static SyncHostConfigPacket open(List<HostRow> hosts) {
        return new SyncHostConfigPacket(true, hosts);
    }

    public static SyncHostConfigPacket refresh(List<HostRow> hosts) {
        return new SyncHostConfigPacket(false, hosts);
    }
}
