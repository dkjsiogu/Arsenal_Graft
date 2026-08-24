package com.arsenalgraft.network;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.GraftTier;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.entity.BodyHostEntity;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/**
 * 客户端 → 服务端:给附近宿主安装/移除改造(宿主配置界面触发)。
 *
 * <p>安全校验全在服务端:宿主必须真实存在、玩家与宿主距离 ≤ 6 格、模板存在且槽位兼容、
 * 安装数量未超上限。消耗复用玩家安装体系——按模板 {@code chipCost} 收 graft 芯片,
 * 并同步消耗模板的额外材料门槛({@code requirements})。
 */
public record HostModificationActionPacket(Action action, int hostId, ResourceLocation templateId)
        implements CustomPacketPayload {
    public static final Type<HostModificationActionPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "host_modification_action"));

    public static final StreamCodec<FriendlyByteBuf, HostModificationActionPacket> STREAM_CODEC =
            StreamCodec.of(HostModificationActionPacket::encode, HostModificationActionPacket::decode);

    private static final int HOST_INTERACTION_DISTANCE_SQR = 36;
    private static final int HOST_MAX_MODIFICATIONS = 10;

    public enum Action {
        INSTALL,
        REMOVE
    }

    public HostModificationActionPacket {
        templateId = templateId == null
                ? ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "missing")
                : templateId;
    }

    private static void encode(FriendlyByteBuf buf, HostModificationActionPacket packet) {
        buf.writeEnum(packet.action());
        buf.writeVarInt(packet.hostId());
        buf.writeResourceLocation(packet.templateId());
    }

    private static HostModificationActionPacket decode(FriendlyByteBuf buf) {
        Action action = buf.readEnum(Action.class);
        int hostId = buf.readVarInt();
        ResourceLocation templateId = buf.readResourceLocation();
        return new HostModificationActionPacket(action, hostId, templateId);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(HostModificationActionPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            if (!(player.serverLevel().getEntity(packet.hostId()) instanceof BodyHostEntity host)
                    || !host.isAlive()) {
                return;
            }
            if (player.distanceToSqr(host) > HOST_INTERACTION_DISTANCE_SQR) {
                player.sendSystemMessage(Component.translatable("message.arsenalgraft.host_too_far"));
                return;
            }
            switch (packet.action()) {
                case INSTALL -> install(player, host, packet.templateId());
                case REMOVE -> remove(player, host, packet.templateId());
            }
        });
    }

    private static void install(ServerPlayer player, BodyHostEntity host, ResourceLocation templateId) {
        ModificationTemplate template = ModificationRegistry.getTemplate(templateId);
        if (template == null) {
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.template_not_found"));
            return;
        }
        var inventory = host.modificationInventory();
        if (!inventory.canInstall(template)) {
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.host_slot_incompatible"));
            return;
        }
        if (inventory.getInstalledCount() >= HOST_MAX_MODIFICATIONS) {
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.host_inventory_full"));
            return;
        }

        boolean creative = player.isCreative();
        // 与玩家安装路径同一道品级门槛。漏掉这里等于门槛旁路:
        // 用基础芯片就能给宿主装 endgame 改造,横向推进的阀门被绕开。
        GraftTier required = GraftTier.requiredFor(template.getBodyProfile().stage());
        if (!creative) {
            if (GraftTier.countUsable(player.getInventory().items, required) < template.getChipCost()) {
                player.sendSystemMessage(Component.translatable(
                        "message.arsenalgraft.insufficient_graft_tier",
                        Component.translatable(required.translationKey()), template.getChipCost()));
                return;
            }
            if (!ModificationActionPacket.hasTemplateRequirements(
                    player.getInventory().items, template.getRequirements())) {
                player.sendSystemMessage(Component.translatable("message.arsenalgraft.missing_template_requirements"));
                return;
            }
        }

        InstalledModification installed = host.installModification(template);
        if (installed == null) {
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.install_failed"));
            return;
        }
        // 装成功后再扣料,与玩家安装路径一致:上限/槽位失败时不白扣。
        if (!creative && template.getChipCost() > 0) {
            GraftTier.consumeUsable(player.getInventory().items, required, template.getChipCost());
        }
        if (!creative) {
            ModificationActionPacket.consumeTemplateRequirements(
                    player.getInventory().items, template.getRequirements());
        }
        host.refreshInstalledLoad();
        refreshHostList(player);
    }

    private static void remove(ServerPlayer player, BodyHostEntity host, ResourceLocation templateId) {
        var inventory = host.modificationInventory();
        boolean removed = false;
        for (InstalledModification mod : List.copyOf(inventory.getAllModifications())) {
            if (mod.getTemplateId().equals(templateId)) {
                if (inventory.uninstallModification(mod.getSlotId(), host)) {
                    removed = true;
                }
            }
        }
        if (removed) {
            host.refreshInstalledLoad();
            refreshHostList(player);
        }
    }

    private static void refreshHostList(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, SyncHostConfigPacket.refresh(
                SyncHostConfigPacket.collectHostsNear(player.serverLevel(), player.blockPosition(), 16.0D)));
    }
}
