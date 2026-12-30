package com.arsenalgraft.api;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.IEventBus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * ModificationRegistry - 改造注册中心
 *
 * 管理所有改造模板的注册和查询
 */
public class ModificationRegistry {

    private static final Logger LOGGER = LoggerFactory.getLogger(ModificationRegistry.class);

    /** 已注册的改造模板 */
    private static final Map<ResourceLocation, ModificationTemplate> TEMPLATES = new ConcurrentHashMap<>();

    /** 按槽位类型索引 */
    private static final Map<SlotType, Set<ResourceLocation>> SLOT_TYPE_INDEX = new ConcurrentHashMap<>();

    // ==================== 注册 ====================

    public static void register(IEventBus modEventBus) {
        ArsenalGraft.LOGGER.info("ModificationRegistry 初始化");
    }

    /**
     * 注册改造模板
     *
     * @param template 改造模板
     * @return 是否成功注册
     */
    public static boolean registerTemplate(@Nonnull ModificationTemplate template) {
        ResourceLocation id = template.getId();

        if (TEMPLATES.containsKey(id)) {
            ArsenalGraft.LOGGER.warn("改造模板 {} 已存在，跳过注册", id);
            return false;
        }

        if (!template.hasRequiredMods()) {
            ArsenalGraft.LOGGER.info("改造模板 {} 缺少所需 mod {}，跳过注册", id, template.getRequiredMods());
            return false;
        }

        TEMPLATES.put(id, template);
        SLOT_TYPE_INDEX.computeIfAbsent(template.getSlotType(), k -> ConcurrentHashMap.newKeySet())
                .add(id);

        ArsenalGraft.LOGGER.debug("注册改造模板: {} (槽位: {})", id, template.getSlotType());
        return true;
    }

    /**
     * 批量注册模板
     */
    public static void registerTemplates(@Nonnull Collection<ModificationTemplate> templates) {
        for (ModificationTemplate template : templates) {
            registerTemplate(template);
        }
    }

    /**
     * 注销改造模板
     */
    public static boolean unregisterTemplate(@Nonnull ResourceLocation id) {
        ModificationTemplate removed = TEMPLATES.remove(id);
        if (removed != null) {
            Set<ResourceLocation> set = SLOT_TYPE_INDEX.get(removed.getSlotType());
            if (set != null) {
                set.remove(id);
            }
            return true;
        }
        return false;
    }

    /**
     * 清空所有模板（用于重载）
     */
    public static void clearAll() {
        TEMPLATES.clear();
        SLOT_TYPE_INDEX.clear();
        ArsenalGraft.LOGGER.info("已清空所有改造模板");
    }

    // ==================== 查询 ====================

    /**
     * 获取改造模板
     */
    @Nullable
    public static ModificationTemplate getTemplate(@Nonnull ResourceLocation id) {
        return TEMPLATES.get(id);
    }

    /**
     * 获取所有模板
     */
    @Nonnull
    public static Collection<ModificationTemplate> getAllTemplates() {
        return Collections.unmodifiableCollection(TEMPLATES.values());
    }

    /**
     * 获取所有模板ID
     */
    @Nonnull
    public static Set<ResourceLocation> getAllTemplateIds() {
        return Collections.unmodifiableSet(TEMPLATES.keySet());
    }

    /**
     * 获取指定槽位类型的所有模板
     */
    @Nonnull
    public static List<ModificationTemplate> getTemplatesBySlotType(@Nonnull SlotType slotType) {
        Set<ResourceLocation> ids = SLOT_TYPE_INDEX.get(slotType);
        if (ids == null || ids.isEmpty()) {
            return Collections.emptyList();
        }

        List<ModificationTemplate> result = new ArrayList<>();
        for (ResourceLocation id : ids) {
            ModificationTemplate template = TEMPLATES.get(id);
            if (template != null) {
                result.add(template);
            }
        }
        return result;
    }

    /**
     * 检查模板是否存在
     */
    public static boolean hasTemplate(@Nonnull ResourceLocation id) {
        return TEMPLATES.containsKey(id);
    }

    /**
     * 获取模板数量
     */
    public static int getTemplateCount() {
        return TEMPLATES.size();
    }

    // ==================== 玩家操作 ====================

    /**
     * 为玩家安装改造
     *
     * @param player 玩家
     * @param templateId 模板ID
     * @return 安装的改造实例，失败返回 null
     */
    @Nullable
    public static InstalledModification grantModification(@Nonnull Player player, @Nonnull ResourceLocation templateId) {
        ModificationTemplate template = getTemplate(templateId);
        if (template == null) {
            ArsenalGraft.LOGGER.warn("找不到改造模板: {}", templateId);
            return null;
        }

        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        InstalledModification installed = data.installModification(template);
        if (installed != null) installed.setManufacturedBy(player.getUUID());

        if (installed != null && applyInstalledModification(data, installed, player)) {
            ArsenalGraft.LOGGER.info("玩家 {} 安装改造: {}", player.getName().getString(), templateId);
            if (player instanceof ServerPlayer serverPlayer) {
                com.arsenalgraft.progression.ArsenalProgression.recordInstallation(serverPlayer, template);
            }
            syncAfterMutation(player, "Registry 安装 " + templateId);
        } else {
            installed = null;
        }

        return installed;
    }

    private static void syncAfterMutation(Player player, String reason) {
        if (player instanceof ServerPlayer serverPlayer) {
            com.arsenalgraft.combat.CombatSurvivalScaling.apply(serverPlayer);
            com.arsenalgraft.realm.HomeCreatorRuntime.refreshHomeHover(serverPlayer);
            com.arsenalgraft.combat.MechanicalArmWeaponCache.invalidate(serverPlayer.getUUID());
            com.arsenalgraft.network.ModificationDataSync.sync(serverPlayer, reason);
        }
    }

    /** 从工坊装回同一实例，不重新制造，也不扣原料。 */
    public static InstalledModification equipStored(Player player, UUID id) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        InstalledModification installed = data.equipStored(id);
        if (installed == null) return null;
        if (installed.isActive() && !applyInstalledModification(data, installed, player)) {
            data.storeManufactured(installed);
            return null;
        }
        syncAfterMutation(player, "装备已有实例");
        return installed;
    }

    static boolean applyInstalledModification(PlayerModificationData data, InstalledModification installed, @Nullable Player player) {
        boolean componentsInstalled = false;
        try {
            installed.onInstall(player);
            componentsInstalled = true;
            if (player instanceof ServerPlayer serverPlayer) {
                notifyInstalledSkillOrCounter(serverPlayer, installed);
            }
            // 规则语言的 install 挂载点。放在这里而不是 InstalledModification.onInstall,
            // 是因为后者也被重生重应用与启用切换复用（见 RuleLifecycle 的语义边界说明）。
            com.arsenalgraft.rule.RuleLifecycle.onInstall(player, installed);
            return true;
        } catch (Exception installError) {
            // onInstall 自身抛错时,InstalledModification.onInstall 已经回滚过组件;只有"组件已装上、
            // 规则阶段才失败"这一种情况要在这里补回滚,否则会重复调用 onDeactivate。
            // data.uninstallModification 只动数据层,不碰属性/效果等运行时副作用;刻意不跑规则卸载——
            // 安装失败时规则多半没生效,跑卸载规则风险更大。
            if (componentsInstalled) {
                try {
                    installed.onDeactivate(player);
                } catch (Exception rollbackError) {
                    LOGGER.error("玩家 {} 安装改造 {} 失败后回滚组件副作用时再次异常",
                            player != null ? player.getName().getString() : "<unknown>",
                            installed.getTemplateId(), rollbackError);
                }
            }
            data.uninstallModification(installed.getSlotId());
            LOGGER.error("玩家 {} 安装改造 {} 时 onInstall 失败，已回滚组件副作用与玩家数据",
                    player != null ? player.getName().getString() : "<unknown>",
                    installed.getTemplateId(), installError);
            return false;
        }
    }

    /**
     * 为玩家移除改造
     *
     * @param player 玩家
     * @param templateId 模板ID
     * @return 移除的数量
     */
    public static int removeModification(@Nonnull Player player, @Nonnull ResourceLocation templateId) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);

        // 先获取所有要移除的改造并调用 onUninstall
        List<InstalledModification> toRemove = new ArrayList<>();
        for (InstalledModification mod : data.getAllModifications()) {
            if (mod.getTemplateId().equals(templateId)) {
                toRemove.add(mod);
            }
        }
        int removed = 0;
        for (InstalledModification mod : toRemove) {
            if (removeInstalledModification(player, data, mod)) {
                removed++;
            }
        }
        if (removed > 0) {
            ArsenalGraft.LOGGER.info("玩家 {} 移除改造: {} x{}", player.getName().getString(), templateId, removed);
            syncAfterMutation(player, "Registry 批量移除 " + templateId);
        }

        return removed;
    }

    /**
     * 通过改造实例ID移除改造
     *
     * @param player 玩家
     * @param modificationId 改造实例ID（字符串形式的UUID）
     * @return 是否成功移除
     */
    public static boolean removeModification(@Nonnull Player player, @Nonnull String modificationId) {
        try {
            UUID slotId = UUID.fromString(modificationId);
            PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);

            InstalledModification mod = data.getModification(slotId);
            if (mod != null) {
                boolean removed = removeInstalledModification(player, data, mod);
                if (removed) {
                    ArsenalGraft.LOGGER.info("玩家 {} 移除改造实例: {}", player.getName().getString(), modificationId);
                    syncAfterMutation(player, "Registry 移除实例 " + modificationId);
                }
                return removed;
            }
            return false;
        } catch (IllegalArgumentException e) {
            ArsenalGraft.LOGGER.warn("无效的改造ID: {}", modificationId);
            return false;
        }
    }

    static boolean removeInstalledModification(@Nullable Player player, PlayerModificationData data,
                                                @Nonnull InstalledModification mod) {
        if (!data.canUninstallModification(mod.getSlotId())) {
            return false;
        }
        try {
            com.arsenalgraft.rule.RuleLifecycle.onUninstall(player, mod);
        } catch (RuntimeException e) {
            LOGGER.error("Failed uninstall rules for {}", mod.getTemplateId(), e);
        }
        if (!data.stowModification(mod.getSlotId())) {
            return false;
        }
        try {
            mod.onDeactivate(player);
        } catch (Exception e) {
            LOGGER.error("Failed to uninstall modification {}", mod.getTemplateId(), e);
        }
        return true;
    }

    /**
     * 把一个已装的内腔器官同化进基线生理:付既有经济里的代价,规则永久生效、释放槽位、不可逆。
     *
     * <p>与安装/卸载同一条链——付款、置标志、同步都在这里收口,命令与 C2S 包共用本入口。</p>
     *
     * @param player 玩家
     * @param modificationId 改造实例ID（字符串形式的UUID）
     * @return 是否成功同化
     */
    public static boolean assimilate(@Nonnull Player player, @Nonnull String modificationId) {
        UUID slotId;
        try {
            slotId = UUID.fromString(modificationId);
        } catch (IllegalArgumentException e) {
            LOGGER.warn("无效的改造ID: {}", modificationId);
            return false;
        }
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        InstalledModification assimilated = data.assimilate(player, slotId);
        if (assimilated == null) {
            return false;
        }
        LOGGER.info("玩家 {} 同化改造: {}", player.getName().getString(), assimilated.getTemplateId());
        syncAfterMutation(player, "Registry 同化 " + assimilated.getTemplateId());
        if (player instanceof ServerPlayer serverPlayer) {
            com.arsenalgraft.network.BodySignalEventPacket.broadcast(serverPlayer,
                    com.arsenalgraft.network.BodySignalEventPacket.EventKind.ASSIMILATION_CEREMONY, 1.0F);
        }
        return true;
    }

    /**
     * 检查玩家是否拥有改造
     */
    public static boolean hasModification(@Nonnull Player player, @Nonnull ResourceLocation templateId) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        return data.hasModification(templateId);
    }

    /**
     * 获取玩家所有改造
     */
    @Nonnull
    public static Collection<InstalledModification> getPlayerModifications(@Nonnull Player player) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        return data.getAllModifications();
    }

    // ==================== Tick 处理 ====================

    /**
     * 处理所有在线玩家的改造 tick
     */
    public static void tickAllPlayers(@Nonnull MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            tickPlayer(player);
        }
    }

    /**
     * 处理单个玩家的改造 tick
     */
    public static void tickPlayer(@Nonnull Player player) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);

        for (InstalledModification mod : data.getAllModifications()) {
            try {
                mod.tick(player);
            } catch (Exception e) {
                ArsenalGraft.LOGGER.error("改造 {} tick 异常", mod.getTemplateId(), e);
            }
        }
        if (player instanceof ServerPlayer serverPlayer) {
            com.arsenalgraft.magic.ActiveSkillRuntime.tick(serverPlayer);
        }
    }

    private static final String[] QUICK_KEYBIND_IDS = {
            "key.arsenalgraft.cast_void_aspect",
            "key.arsenalgraft.cast_void_aspect_alt",
            "key.arsenalgraft.cast_slot_2",
            "key.arsenalgraft.cast_slot_3"
    };

    private static void notifyInstalledSkillOrCounter(ServerPlayer player, InstalledModification installed) {
        var skillComp = installed.getComponent(com.arsenalgraft.component.impl.ActiveSkillComponent.TYPE);
        var artComp = installed.getComponent(com.arsenalgraft.component.impl.ArcaneArtComponent.TYPE);
        boolean hasSkill = skillComp instanceof com.arsenalgraft.component.impl.ActiveSkillComponent;
        boolean hasArt = artComp instanceof com.arsenalgraft.component.impl.ArcaneArtComponent;
        if (hasSkill || hasArt) {
            String key = hasSkill ? "active:" + installed.getSlotId() : "art:" + installed.getSlotId();
            var data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
            boolean alreadyBound = data.findQuickSkillSlot(key) >= 0;
            int assigned = com.arsenalgraft.magic.ActiveSkills.autoAssignIfRoom(player, installed);
            net.minecraft.network.chat.Component skillName = hasSkill
                    ? net.minecraft.network.chat.Component.translatable(
                    ((com.arsenalgraft.component.impl.ActiveSkillComponent) skillComp).kind().translationKey())
                    : net.minecraft.network.chat.Component.translatable(
                    ((com.arsenalgraft.component.impl.ArcaneArtComponent) artComp).kind().translationKey());
            if (assigned >= 0 && assigned < QUICK_KEYBIND_IDS.length) {
                net.minecraft.network.chat.Component msg = net.minecraft.network.chat.Component.translatable(
                        "message.arsenalgraft.skill.auto_bound", skillName,
                        net.minecraft.network.chat.Component.keybind(QUICK_KEYBIND_IDS[assigned]));
                player.displayClientMessage(msg, true);
                player.sendSystemMessage(msg);
            } else if (!alreadyBound) {
                net.minecraft.network.chat.Component msg = net.minecraft.network.chat.Component.translatable(
                        "message.arsenalgraft.skill.slots_full", skillName);
                player.displayClientMessage(msg, true);
                player.sendSystemMessage(msg);
            }
            return;
        }
        ModificationTemplate template = installed.getTemplate();
        if (template != null && template.getTags().contains("counter_graft")) {
            String path = installed.getTemplateId().getPath();
            String hintKey = "message.arsenalgraft.counter_graft.installed." + path;
            net.minecraft.network.chat.Component msg = net.minecraft.network.chat.Component.translatable(hintKey);
            player.displayClientMessage(msg, true);
            player.sendSystemMessage(msg);
        }
    }
}
