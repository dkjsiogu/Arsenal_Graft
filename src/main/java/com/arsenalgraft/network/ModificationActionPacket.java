package com.arsenalgraft.network;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.GraftTier;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.api.TemplateRequirement;
import com.arsenalgraft.body.SlotCapacity;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.combat.MechanicalArmWeaponCache;
import com.arsenalgraft.progression.ArsenalProgression;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 改造操作包 - 客户端请求服务端执行改造操作
 *
 * 安全性说明：
 * - 安装操作需要创造模式或足够材料
 * - 卸载操作验证玩家是否拥有该改造
 * - 所有操作都在服务端验证
 */
public record ModificationActionPacket(
        Action action,
        ResourceLocation templateId,
        String modificationId  // 用于卸载操作
) implements CustomPacketPayload {

    private static final Logger LOGGER = LoggerFactory.getLogger(ModificationActionPacket.class);

    public enum Action {
        INSTALL,    // 安装改造
        UNINSTALL,  // 卸载改造
        TOGGLE      // 启用/停用改造
    }

    public static final CustomPacketPayload.Type<ModificationActionPacket> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "modification_action"));

    public static final StreamCodec<FriendlyByteBuf, ModificationActionPacket> STREAM_CODEC =
            StreamCodec.of(
                    ModificationActionPacket::encode,
                    ModificationActionPacket::decode
            );

    private static void encode(FriendlyByteBuf buf, ModificationActionPacket packet) {
        buf.writeEnum(packet.action);
        if (packet.action == Action.INSTALL) {
            buf.writeResourceLocation(packet.templateId);
        }
        buf.writeUtf(packet.modificationId != null ? packet.modificationId : "");
    }

    private static ModificationActionPacket decode(FriendlyByteBuf buf) {
        Action action = buf.readEnum(Action.class);
        ResourceLocation templateId = action == Action.INSTALL ? buf.readResourceLocation() : null;
        String modificationId = buf.readUtf();
        return new ModificationActionPacket(action, templateId, modificationId.isEmpty() ? null : modificationId);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /**
     * 服务端处理
     */
    public static void handle(ModificationActionPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                switch (packet.action) {
                    case INSTALL -> handleInstall(player, packet.templateId);
                    case UNINSTALL -> handleUninstall(player, packet.modificationId);
                    case TOGGLE -> handleToggle(player, packet.modificationId);
                }
            }
        });
    }

    /**
     * 统计玩家背包中某物品的总数量
     */
    private static int countItem(ServerPlayer player, Item item) {
        return countMainInventoryItems(player.getInventory().items, item);
    }

    static int countMainInventoryItems(List<ItemStack> items, Item item) {
        int count = 0;
        for (ItemStack stack : items) {
            if (stack.is(item)) {
                count += stack.getCount();
            }
        }
        return count;
    }

    /**
     * 从玩家背包消耗指定数量的物品
     */
    private static void consumeItem(ServerPlayer player, Item item, int amount) {
        consumeMainInventoryItems(player.getInventory().items, item, amount);
    }

    static void consumeMainInventoryItems(List<ItemStack> items, Item item, int amount) {
        int remaining = amount;
        for (ItemStack stack : items) {
            if (remaining <= 0) {
                return;
            }
            if (stack.is(item)) {
                int take = Math.min(remaining, stack.getCount());
                stack.shrink(take);
                remaining -= take;
            }
        }
    }

    /**
     * 检查玩家是否拥有指定改造
     */
    private static boolean ownsModification(ServerPlayer player, String modificationId) {
        if (modificationId == null) return false;

        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        return data.getAllModifications().stream()
                .anyMatch(mod -> mod.getId().equals(modificationId));
    }

    private static void handleInstall(ServerPlayer player, ResourceLocation templateId) {
        // 验证模板是否存在
        ModificationTemplate template = ModificationRegistry.getTemplate(templateId);
        if (template == null) {
            ArsenalGraft.LOGGER.warn("玩家 {} 尝试安装不存在的改造模板: {}",
                    player.getName().getString(), templateId);
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.template_not_found"));
            return;
        }

        // 验证外部 mod 依赖
        if (!template.hasRequiredMods()) {
            ArsenalGraft.LOGGER.warn("改造 {} 缺少所需 mod {}", templateId, template.getRequiredMods());
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.requires_mods"));
            return;
        }

        // 槽位容量校验:该身体区域已满(除非模板授予额外容量,如三头六臂)。
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        if (data.slotUsage(template.getSlotType()) >= data.effectiveSlotCapacity(template.getSlotType())) {
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.slot_full",
                    Component.translatable(template.getSlotType().getTranslationKey())));
            return;
        }

        // 材料校验：创造模式免费；生存模式消耗改造
        boolean creative = player.isCreative();
        int chipCost = template.getChipCost();
        // 品级门槛:late/endgame 改造要求更高品级的芯片。这是横向推进的阀门——
        // 在此之前 stage 对进度不承重,凑够材料开局就能装终局改造。
        GraftTier required = GraftTier.requiredFor(template.getBodyProfile().stage());
        if (!creative) {
            if (countUsableChips(player, required) < chipCost) {
                player.sendSystemMessage(Component.translatable(
                        "message.arsenalgraft.insufficient_graft_tier",
                        Component.translatable(required.translationKey()), chipCost));
                return;
            }
            if (!hasTemplateRequirements(player.getInventory().items, template.getRequirements())) {
                player.sendSystemMessage(Component.translatable("message.arsenalgraft.missing_template_requirements"));
                return;
            }
        }

        // 执行安装（grantModification 内部会校验数量上限）
        var installed = ModificationRegistry.grantModification(player, templateId);
        if (installed != null) {
            // 安装成功后再扣除材料，避免上限失败时白扣
            if (!creative && chipCost > 0) {
                consumeChips(player, required, chipCost);
            }
            if (!creative) {
                consumeTemplateRequirements(player.getInventory().items, template.getRequirements());
            }
            ArsenalGraft.LOGGER.info("玩家 {} 安装改造 {}", player.getName().getString(), templateId);
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.modification_installed",
                    template.getDisplayName()));
            ArsenalProgression.recordInstallation(player);
            // 装载/卸载的缓存失效与同步由 ModificationRegistry 统一广播
        } else {
            ArsenalGraft.LOGGER.warn("玩家 {} 安装改造 {} 失败（可能已达上限）",
                    player.getName().getString(), templateId);
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.install_failed"));
        }
    }

    static boolean hasTemplateRequirements(List<ItemStack> items, Collection<TemplateRequirement> requirements) {
        for (TemplateRequirement requirement : requirements) {
            if (countMainInventoryItems(items, requirement.itemId()) < requirement.count()) {
                return false;
            }
        }
        return true;
    }

    static void consumeTemplateRequirements(List<ItemStack> items, Collection<TemplateRequirement> requirements) {
        for (TemplateRequirement requirement : requirements) {
            consumeMainInventoryItems(items, requirement.itemId(), requirement.count());
        }
    }

    private static int countMainInventoryItems(List<ItemStack> items, ResourceLocation itemId) {
        int count = 0;
        for (ItemStack stack : items) {
            if (itemId.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()))) {
                count += stack.getCount();
            }
        }
        return count;
    }

    private static void consumeMainInventoryItems(List<ItemStack> items, ResourceLocation itemId, int amount) {
        int remaining = amount;
        for (ItemStack stack : items) {
            if (remaining <= 0) {
                return;
            }
            if (itemId.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()))) {
                int take = Math.min(remaining, stack.getCount());
                stack.shrink(take);
                remaining -= take;
            }
        }
    }

    /**
     * 启用/停用已安装改造
     */
    private static void handleToggle(ServerPlayer player, String modificationId) {
        if (modificationId == null || !ownsModification(player, modificationId)) {
            ArsenalGraft.LOGGER.warn("玩家 {} 尝试切换不属于自己的改造: {}",
                    player.getName().getString(), modificationId);
            return;
        }

        try {
            java.util.UUID slotId = java.util.UUID.fromString(modificationId);
            PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
            var mod = data.getModification(slotId);
            if (mod != null) {
                if (!toggleModification(player, mod)) {
                    player.sendSystemMessage(Component.translatable("message.arsenalgraft.toggle_failed"));
                    return;
                }
                syncAfterModificationStateChange(player);
            }
        } catch (IllegalArgumentException e) {
            ArsenalGraft.LOGGER.warn("无效的改造ID: {}", modificationId);
        }
    }

    static boolean toggleModification(@Nullable Player player, InstalledModification mod) {
        if (mod.isActive()) {
            // 停用不是卸载:副作用移除,物品留在组件 NBT 里,重新激活后原样可用。
            mod.onDeactivate(player);
            mod.setActive(false);
            return true;
        }

        mod.setActive(true);
        try {
            mod.onInstall(player);
            return true;
        } catch (Exception e) {
            mod.setActive(false);
            LOGGER.error("Failed to activate modification {} for player {}, rolled back to inactive",
                    mod.getTemplateId(), playerName(player), e);
            return false;
        }
    }

    private static String playerName(@Nullable Player player) {
        return player != null ? player.getName().getString() : "<unknown>";
    }

    private static void syncAfterModificationStateChange(ServerPlayer player) {
        MechanicalArmWeaponCache.invalidate(player.getUUID());
        com.arsenalgraft.events.PlayerDataSyncHandler.syncModificationData(player, "改造开关");
    }

    private static void handleUninstall(ServerPlayer player, String modificationId) {
        if (modificationId == null) {
            ArsenalGraft.LOGGER.warn("卸载改造失败：modificationId 为空");
            return;
        }

        // 服务端验证：检查玩家是否拥有该改造
        if (!ownsModification(player, modificationId)) {
            ArsenalGraft.LOGGER.warn("玩家 {} 尝试卸载不属于自己的改造: {}",
                    player.getName().getString(), modificationId);
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.not_your_modification"));
            return;
        }

        // 容量授予守卫:卸载"容量授予者"(如三头六臂)会收回它给的槽位,可能让其他区域超容。
        PlayerModificationData uninstallData = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        var uninstallMod = uninstallData.getModification(java.util.UUID.fromString(modificationId));
        if (uninstallMod != null && !uninstallMod.getTemplate().getExpandsSlots().isEmpty()
                && !canUninstallWithoutOverflow(player, uninstallMod)) {
            player.sendSystemMessage(Component.translatable(
                    "message.arsenalgraft.uninstall_blocked_by_capacity"));
            return;
        }

        boolean success = ModificationRegistry.removeModification(player, modificationId);
        if (success) {
            ArsenalGraft.LOGGER.info("玩家 {} 卸载改造 {}", player.getName().getString(), modificationId);
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.modification_removed", modificationId));
        } else {
            ArsenalGraft.LOGGER.warn("玩家 {} 卸载改造 {} 失败", player.getName().getString(), modificationId);
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.uninstall_failed"));
        }
    }

    /** 卸载"容量授予者"后,是否仍无槽位超容(否则拒绝卸载,避免非法态)。 */
    private static boolean canUninstallWithoutOverflow(ServerPlayer player,
                                                       InstalledModification mod) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        Map<SlotType, Integer> grants = mod.getTemplate().getExpandsSlots();
        for (var entry : grants.entrySet()) {
            SlotType slot = entry.getKey();
            int usage = data.slotUsage(slot);
            int capacity = SlotCapacity.effectiveCapacity(slot, data.installedTemplatesExcluding(mod));
            if (usage > capacity) {
                return false;
            }
        }
        return true;
    }

    /**
     * 创建安装请求
     */
    public static ModificationActionPacket install(ResourceLocation templateId) {
        return new ModificationActionPacket(Action.INSTALL, templateId, null);
    }

    /**
     * 创建卸载请求
     */
    public static ModificationActionPacket uninstall(String modificationId) {
        return new ModificationActionPacket(Action.UNINSTALL, null, modificationId);
    }

    /**
     * 创建启用/停用切换请求
     */
    public static ModificationActionPacket toggle(String modificationId) {
        return new ModificationActionPacket(Action.TOGGLE, null, modificationId);
    }

    /**
     * 数出玩家身上能用于该门槛的芯片总数(高品级可顶替低品级)。
     *
     * @param required 该改造阶段要求的最低品级
     */
    private static int countUsableChips(ServerPlayer player, GraftTier required) {
        int total = 0;
        for (GraftTier tier : GraftTier.values()) {
            if (tier.satisfies(required)) {
                total += countItem(player, tier.item());
            }
        }
        return total;
    }

    /**
     * 扣芯片:<b>从低品级往高品级扣</b>。
     *
     * <p>顺序不是随意的——反过来会把稀有的公理芯片先花在低阶改造上,
     * 玩家事后才发现装不了终局内容。低阶优先是唯一不会让人吃亏的顺序。</p>
     */
    private static void consumeChips(ServerPlayer player, GraftTier required, int amount) {
        int remaining = amount;
        for (GraftTier tier : GraftTier.values()) {
            if (remaining <= 0) {
                return;
            }
            if (!tier.satisfies(required)) {
                continue;
            }
            int have = countItem(player, tier.item());
            int take = Math.min(have, remaining);
            if (take > 0) {
                consumeItem(player, tier.item(), take);
                remaining -= take;
            }
        }
    }

}
