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
import com.arsenalgraft.combat.CombatSurvivalScaling;
import com.arsenalgraft.combat.MechanicalArmWeaponCache;
import com.arsenalgraft.progression.OpeningJourney;
import com.arsenalgraft.rift.conquest.ConquestRuntime;
import com.arsenalgraft.rift.conquest.ConquestSavedData;
import com.arsenalgraft.rift.conquest.MaterialPayment;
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
        String modificationId,
        java.util.UUID orderId
) implements CustomPacketPayload {

    private static final Logger LOGGER = LoggerFactory.getLogger(ModificationActionPacket.class);

    public enum Action {
        INSTALL,    // 安装改造
        UNINSTALL,  // 卸载改造
        TOGGLE,     // 启用/停用改造
        EQUIP,
        UPGRADE,
        ASSIMILATE, // 同化进基线（内腔器官的终局出口，不可逆）
        CRAFT_POD,  // 制造并封装为密封培养舱物品，带往临床手术台植入
        EXTRACT_POD,
        FIELD_PROTOTYPE,
        REINVEST_INSTALL,
        REINVEST_UPGRADE,
        S2_INSTALL,
        SUPPORT_INSTALL;

        boolean carriesTemplate() {
            return this == INSTALL || this == CRAFT_POD || this == FIELD_PROTOTYPE
                    || this == REINVEST_INSTALL || this == S2_INSTALL || this == SUPPORT_INSTALL;
        }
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
        if (packet.action.carriesTemplate()) {
            buf.writeResourceLocation(packet.templateId);
        }
        buf.writeUtf(packet.modificationId != null ? packet.modificationId : "");
        buf.writeUUID(packet.orderId);
    }

    private static ModificationActionPacket decode(FriendlyByteBuf buf) {
        Action action = buf.readEnum(Action.class);
        ResourceLocation templateId = action.carriesTemplate()
                ? buf.readResourceLocation() : null;
        String modificationId = buf.readUtf();
        return new ModificationActionPacket(action, templateId, modificationId.isEmpty() ? null : modificationId,
                buf.readUUID());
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
                PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
                if (packet.orderId == null || data.orderCompleted(packet.orderId)) return;
                data.completeRequestOrder(packet.orderId);
                switch (packet.action) {
                    case INSTALL -> handleInstall(player, packet.templateId, null);
                    case FIELD_PROTOTYPE -> handleInstall(player, packet.templateId, OpeningJourney.Offer.PROTOTYPE);
                    case REINVEST_INSTALL -> handleInstall(player, packet.templateId, OpeningJourney.Offer.REINVEST);
                    case S2_INSTALL -> handleInstall(player, packet.templateId, OpeningJourney.Offer.S2);
                    case SUPPORT_INSTALL -> handleInstall(player, packet.templateId, OpeningJourney.Offer.SUPPORT);
                    case REINVEST_UPGRADE -> handleReinvestmentUpgrade(player, data, packet.modificationId);
                    case CRAFT_POD -> handleCraftPod(player, packet.templateId);
                    case EXTRACT_POD -> handleExtractPod(player, packet.modificationId);
                    case UNINSTALL -> handleUninstall(player, packet.modificationId);
                    case TOGGLE -> handleToggle(player, packet.modificationId);
                    case ASSIMILATE -> handleAssimilate(player, packet.modificationId);
                    case EQUIP, UPGRADE -> {
                        try {
                            java.util.UUID id = java.util.UUID.fromString(packet.modificationId);
                            if (packet.action == Action.EQUIP) ModificationRegistry.equipStored(player, id);
                            else {
                                data.upgradeModification(player, id);
                                syncAfterModificationStateChange(player);
                            }
                        } catch (IllegalArgumentException | NullPointerException ignored) {
                            player.sendSystemMessage(Component.translatable("message.arsenalgraft.not_your_modification"));
                        }
                    }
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

    private static void handleInstall(ServerPlayer player, ResourceLocation templateId, @Nullable OpeningJourney.Offer offer) {
        // 验证模板是否存在
        ModificationTemplate template = ModificationRegistry.getTemplate(templateId);
        if (template == null) {
            ArsenalGraft.LOGGER.warn("玩家 {} 尝试安装不存在的改造模板: {}",
                    player.getName().getString(), templateId);
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.template_not_found"));
            blocked(player);
            return;
        }

        // 验证外部 mod 依赖
        if (!template.hasRequiredMods()) {
            ArsenalGraft.LOGGER.warn("改造 {} 缺少所需 mod {}", templateId, template.getRequiredMods());
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.requires_mods"));
            blocked(player);
            return;
        }

        // 槽位容量校验:该身体区域已满(除非模板授予额外容量,如三头六臂)。
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        if (data.slotUsage(template.getSlotType()) >= data.effectiveSlotCapacity(template.getSlotType())) {
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.slot_full",
                    Component.translatable(template.getSlotType().getTranslationKey())));
            blocked(player);
            return;
        }

        if (offer != null && !canRedeem(player, template, offer)) return;
        var cost = offer == null ? new OpeningJourney.Cost(template.getRequirements(), template.getChipCost())
                : OpeningJourney.cost(offer, template.getRequirements());
        var payment = MaterialPayment.prepare(player, cost.materials(), GraftTier.requiredFor(template, 1), cost.chips());
        if (payment == null) {
            MaterialPayment.reportShortfall(player, cost.materials(), GraftTier.requiredFor(template, 1), cost.chips());
            blocked(player);
            return;
        }
        boolean nearTable = com.arsenalgraft.block.ClinicalSurgicalTableBlock.hasNearbyTable(
                player, com.arsenalgraft.block.ClinicalSurgicalTableBlock.SURGERY_LINK_RADIUS);
        boolean fieldReconstruct = com.arsenalgraft.body.WillSovereignty.canFieldReconstruct(player);
        if (!player.isCreative() && !fieldReconstruct
                && com.arsenalgraft.config.ArsenalConfig.requireSurgicalTableForImplant() && !nearTable) {
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.surgery.table_required"));
            blocked(player);
            return;
        }
        var installed = payment.execute(() -> offer == null
                ? ModificationRegistry.grantModification(player, templateId)
                : ConquestSavedData.get(player.server).redeemOpening(player.getUUID(), offer, templateId,
                        () -> ModificationRegistry.grantModification(player, templateId)));
        if (installed != null) {
            if (!player.isCreative() && nearTable) {
                com.arsenalgraft.body.ClinicalSurgeryRitual.trigger(player, true);
                com.arsenalgraft.progression.ArsenalProgression.recordSurgicalHub(player);
            } else if (offer != null || fieldReconstruct) {
                // Opening S1/S2 redemptions or Tier III+ Will Sovereignty field reconstructions
                // still play the implant ceremony feedback.
                BodySignalEventPacket.send(player, BodySignalEventPacket.EventKind.SURGERY_IMPLANT, 0.0F);
            }
            ArsenalGraft.LOGGER.info("玩家 {} 安装改造 {}", player.getName().getString(), templateId);
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.modification_installed",
                    template.getDisplayName()));
            if (offer != null) announceOpening(player, template, offer);
            ConquestRuntime.sync(player);
        } else {
            ArsenalGraft.LOGGER.warn("玩家 {} 安装改造 {} 失败（可能已达上限）",
                    player.getName().getString(), templateId);
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.install_failed"));
            blocked(player);
        }
    }

    private static void blocked(ServerPlayer player) {
        BodySignalEventPacket.send(player, BodySignalEventPacket.EventKind.OPERATION_BLOCKED, 1.0F);
    }

    private static boolean canRedeem(ServerPlayer player, ModificationTemplate template, OpeningJourney.Offer offer) {
        if (!player.isAlive() || player.isCreative() || player.isSpectator()
                || !player.level().dimension().location().equals(OpeningJourney.OVERWORLD)
                || !template.hasRequiredMods()
                || !OpeningJourney.accepts(offer, template.getId(), template.getBodyProfile())
                || !ConquestSavedData.get(player.server).openingOffers(player.getUUID()).available(offer)) {
            player.sendSystemMessage(Component.translatable("opening.arsenalgraft.unavailable"));
            blocked(player);
            return false;
        }
        return true;
    }

    private static void handleReinvestmentUpgrade(ServerPlayer player, PlayerModificationData data, String instance) {
        InstalledModification mod;
        try {
            mod = instance == null ? null : data.getModification(java.util.UUID.fromString(instance));
        } catch (IllegalArgumentException invalid) {
            mod = null;
        }
        var template = mod == null ? null : mod.getTemplate();
        if (template == null || mod.getLevel() != 1 || !template.getLevelable().canUpgrade()
                || GraftTier.requiredFor(template, 2) != GraftTier.BASIC) {
            player.sendSystemMessage(Component.translatable("opening.arsenalgraft.unavailable"));
            blocked(player);
            return;
        }
        var offer = OpeningJourney.Offer.REINVEST;
        if (!canRedeem(player, template, offer)) return;
        if (!com.arsenalgraft.body.WillSovereignty.canFieldReconstruct(player)
                && com.arsenalgraft.config.ArsenalConfig.requireSurgicalTableForImplant()
                && !com.arsenalgraft.block.ClinicalSurgicalTableBlock.hasNearbyTable(
                        player, com.arsenalgraft.block.ClinicalSurgicalTableBlock.SURGERY_LINK_RADIUS)) {
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.surgery.table_required"));
            blocked(player);
            return;
        }
        var cost = OpeningJourney.REINVEST_COST;
        var payment = MaterialPayment.prepare(player, cost.materials(), GraftTier.BASIC, cost.chips());
        if (payment == null) {
            MaterialPayment.reportShortfall(player, cost.materials(), GraftTier.BASIC, cost.chips());
            blocked(player);
            return;
        }
        var target = mod;
        var result = payment.execute(() -> ConquestSavedData.get(player.server).redeemOpening(
                player.getUUID(), offer, template.getId(), () -> {
                    target.setLevel(2);
                    return target;
                }));
        if (result == null) return;
        syncAfterModificationStateChange(player);
        announceOpening(player, template, offer);
        ConquestRuntime.sync(player);
    }

    private static void announceOpening(ServerPlayer player, ModificationTemplate template, OpeningJourney.Offer offer) {
        com.arsenalgraft.progression.ArsenalProgression.recordOpeningChoice(player, offer);
        String key = switch (offer) {
            case PROTOTYPE -> "opening.arsenalgraft.prototyped";
            case REINVEST -> "opening.arsenalgraft.graduated";
            case SUPPORT -> "opening.arsenalgraft.supported";
            case S2 -> "opening.arsenalgraft.s2_graduated";
        };
        player.sendSystemMessage(Component.translatable(key, template.getDisplayName())
                .withStyle(net.minecraft.ChatFormatting.GOLD));
        player.playNotifySound(net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP,
                net.minecraft.sounds.SoundSource.PLAYERS, 0.55F, 1.2F);
    }

    private static void handleCraftPod(ServerPlayer player, ResourceLocation templateId) {
        ModificationTemplate template = ModificationRegistry.getTemplate(templateId);
        if (template == null) {
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.template_not_found"));
            return;
        }
        if (!template.hasRequiredMods()) {
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.requires_mods"));
            return;
        }
        var payment = com.arsenalgraft.rift.conquest.MaterialPayment.prepare(player, template.getRequirements(),
                GraftTier.requiredFor(template, 1), template.getChipCost());
        if (payment == null) {
            com.arsenalgraft.rift.conquest.MaterialPayment.reportShortfall(
                    player, template.getRequirements(), GraftTier.requiredFor(template, 1), template.getChipCost());
            return;
        }
        ItemStack pod = payment.execute(() -> com.arsenalgraft.item.SealedGraftPodItem.create(templateId, 1));
        if (pod != null && !pod.isEmpty()) {
            if (!player.getInventory().add(pod)) {
                player.drop(pod, false);
            }
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.pod_crafted",
                    template.getDisplayName()));
        }
    }

    private static void handleExtractPod(ServerPlayer player, String modificationId) {
        if (!ownsModification(player, modificationId)) {
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.not_your_modification"));
            return;
        }
        if (!player.isCreative() && !com.arsenalgraft.body.WillSovereignty.canFieldReconstruct(player)
                && !com.arsenalgraft.block.ClinicalSurgicalTableBlock.hasNearbyTable(
                        player, com.arsenalgraft.block.ClinicalSurgicalTableBlock.SURGERY_LINK_RADIUS)) {
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.surgery.table_required"));
            return;
        }
        try {
            com.arsenalgraft.block.ClinicalSurgicalTableBlock.extractToPod(player, java.util.UUID.fromString(modificationId));
        } catch (IllegalArgumentException e) {
            ArsenalGraft.LOGGER.warn("玩家 {} 提交了无效的拆舱实例ID: {}", player.getName().getString(), modificationId);
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.not_your_modification"));
        }
    }

    static boolean hasTemplateRequirements(List<ItemStack> items, Collection<TemplateRequirement> requirements) {
        for (var requirement : com.arsenalgraft.rift.conquest.MaterialPayment.sum(requirements).entrySet()) {
            if (countMainInventoryItems(items, requirement.getKey()) < requirement.getValue()) {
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

    private static void consumeMainInventoryItems(List<ItemStack> items, ResourceLocation itemId, long amount) {
        long remaining = amount;
        for (ItemStack stack : items) {
            if (remaining <= 0) {
                return;
            }
            if (itemId.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()))) {
                int take = (int) Math.min(remaining, stack.getCount());
                stack.shrink(take);
                remaining -= take;
            }
        }
    }

    /**
     * 同化进基线：把一个已装的内腔器官的规则永久化进基线生理并释放它的槽位（不可逆）。
     *
     * <p>与安装/卸载同一条链：校验归网络层，付款与置标志收口在
     * {@link ModificationRegistry#assimilate}，失败时按同一套 {@code MaterialPayment} 口径报缺口。</p>
     */
    private static void handleAssimilate(ServerPlayer player, String modificationId) {
        if (modificationId == null) {
            ArsenalGraft.LOGGER.warn("同化改造失败：modificationId 为空");
            return;
        }
        if (!ownsModification(player, modificationId)) {
            ArsenalGraft.LOGGER.warn("玩家 {} 尝试同化不属于自己的改造: {}",
                    player.getName().getString(), modificationId);
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.not_your_modification"));
            return;
        }

        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        InstalledModification mod = data.getModification(java.util.UUID.fromString(modificationId));
        if (mod == null || mod.isAssimilated() || !mod.isActive()) {
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.assimilate_failed"));
            return;
        }
        if (data.assimilatedCount() >= PlayerModificationData.MAX_ASSIMILATED) {
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.assimilate_cap_reached",
                    PlayerModificationData.MAX_ASSIMILATED));
            return;
        }

        ModificationTemplate template = mod.getTemplate();
        if (ModificationRegistry.assimilate(player, modificationId)) {
            ArsenalGraft.LOGGER.info("玩家 {} 同化改造 {}", player.getName().getString(), modificationId);
            player.sendSystemMessage(Component.translatable("message.arsenalgraft.modification_assimilated",
                    template != null ? template.getDisplayName() : Component.literal(modificationId)));
            return;
        }
        if (template != null) {
            com.arsenalgraft.rift.conquest.MaterialPayment.reportShortfall(player, template.getRequirements(),
                    PlayerModificationData.assimilationTier(template),
                    PlayerModificationData.assimilationChipCost(template));
        }
        player.sendSystemMessage(Component.translatable("message.arsenalgraft.assimilate_failed"));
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
                // 同化件不可卸载，但玩家可通过意志自由启停。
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
        CombatSurvivalScaling.apply(player);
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
        if (!uninstallData.canUninstallModification(java.util.UUID.fromString(modificationId))) {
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


    /**
     * 创建安装请求
     */
    public static ModificationActionPacket install(ResourceLocation templateId) {
        return new ModificationActionPacket(Action.INSTALL, templateId, null, java.util.UUID.randomUUID());
    }

    /**
     * 创建卸载请求
     */
    public static ModificationActionPacket uninstall(String modificationId) {
        return new ModificationActionPacket(Action.UNINSTALL, null, modificationId, java.util.UUID.randomUUID());
    }

    /**
     * 创建启用/停用切换请求
     */
    public static ModificationActionPacket toggle(String modificationId) {
        return new ModificationActionPacket(Action.TOGGLE, null, modificationId, java.util.UUID.randomUUID());
    }

    public static ModificationActionPacket equip(String modificationId) {
        return new ModificationActionPacket(Action.EQUIP, null, modificationId, java.util.UUID.randomUUID());
    }

    public static ModificationActionPacket upgrade(String modificationId) {
        return new ModificationActionPacket(Action.UPGRADE, null, modificationId, java.util.UUID.randomUUID());
    }

    public static ModificationActionPacket opening(OpeningJourney.Offer offer, ResourceLocation templateId) {
        Action action = switch (offer) {
            case PROTOTYPE -> Action.FIELD_PROTOTYPE;
            case REINVEST -> Action.REINVEST_INSTALL;
            case SUPPORT -> Action.SUPPORT_INSTALL;
            case S2 -> Action.S2_INSTALL;
        };
        return new ModificationActionPacket(action, templateId, null, java.util.UUID.randomUUID());
    }

    public static ModificationActionPacket reinvestUpgrade(String instance) {
        return new ModificationActionPacket(Action.REINVEST_UPGRADE, null, instance, java.util.UUID.randomUUID());
    }

    /**
     * 创建同化请求
     */
    public static ModificationActionPacket assimilate(String modificationId) {
        return new ModificationActionPacket(Action.ASSIMILATE, null, modificationId, java.util.UUID.randomUUID());
    }

    public static ModificationActionPacket extractPod(String modificationId) {
        return new ModificationActionPacket(Action.EXTRACT_POD, null, modificationId, java.util.UUID.randomUUID());
    }

    public static ModificationActionPacket craftPod(ResourceLocation templateId) {
        return new ModificationActionPacket(Action.CRAFT_POD, templateId, null, java.util.UUID.randomUUID());
    }


}
