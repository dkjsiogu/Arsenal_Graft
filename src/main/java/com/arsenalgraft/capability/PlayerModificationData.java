package com.arsenalgraft.capability;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.api.SlotFilter;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.body.BodyHostProfile;
import com.arsenalgraft.body.BodyHostType;
import com.arsenalgraft.body.SlotCapacity;
import com.arsenalgraft.combat.WeaponUtils;
import com.arsenalgraft.component.IModificationComponent;
import com.arsenalgraft.component.impl.HeterograftComponent;
import com.arsenalgraft.component.impl.InventoryComponent;
import com.arsenalgraft.component.impl.VoidAspectComponent;
import com.arsenalgraft.integration.spell.SpellBridge;
import com.arsenalgraft.magic.BodyProtocol;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.util.INBTSerializable;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * PlayerModificationData - 玩家改造数据
 *
 * 存储玩家身上已安装的所有改造
 */
public class PlayerModificationData implements INBTSerializable<CompoundTag> {

    private static final Logger LOGGER = LoggerFactory.getLogger(PlayerModificationData.class);

    /** 玩家UUID */
    private UUID playerUUID;

    /** 已安装的改造 (slotId -> InstalledModification) */
    private final Map<UUID, InstalledModification> installedModifications = new ConcurrentHashMap<>();

    /** 已付费但未装备的原实例，组件物品随实例保留。 */
    private final Map<UUID, InstalledModification> storedModifications = new LinkedHashMap<>();

    private static final int MAX_RECENT_REQUEST_ORDERS = 512;

    /** 服务端持久化回执（离线返还/战躯和解等），随玩家 NBT 保存。 */
    private final Set<UUID> completedOrders = new LinkedHashSet<>();

    /** 客户端请求防重窗口（仅会话期有界缓存，不写入 NBT，防止恶意包膨胀存档）。 */
    private final Set<UUID> recentRequestOrders = new LinkedHashSet<>();

    /** 按槽位类型索引 (SlotType -> Set<slotId>) */
    private final Map<SlotType, Set<UUID>> slotTypeIndex = new ConcurrentHashMap<>();

    /** 按模板ID索引 (templateId -> Set<slotId>) */
    private final Map<ResourceLocation, Set<UUID>> templateIndex = new ConcurrentHashMap<>();

    /** 最大常规（未同化）改造数量 */
    private int maxModifications = 30; // 与模拟器 MAX_INSTALLS 一致(30 件大构筑目标,2187de9c 槽位扩容配套)
    /** 独立有界同化容量上限（已同化件不挤占常规 30 件上限）。 */
    public static final int MAX_ASSIMILATED = 10;
    /** 每同化 1 件启用器官，为宿主 4 项容量各反哺 +2。 */
    public static final int HOST_CAPACITY_PER_ASSIMILATED = 2;

    /** 当前承载这组身体改造协议的宿主。 */
    private BodyHostType selectedBodyHost = BodyHostType.PLAYER_BODY;
    private String selectedSpellFocus = "";
    public static final int QUICK_SLOT_COUNT = 4;
    private final String[] quickSlots = new String[] {"", "", ""};
    private static final int MAX_CUSTOM_PROTOCOLS = BodyProtocol.MAX_PROTOCOLS;
    private final Map<String, BodyProtocol> customProtocols = new LinkedHashMap<>();

    // ==================== 构造函数 ====================

    public PlayerModificationData() {
    }

    // ==================== 改造管理 ====================

    /**
     * 安装改造
     *
     * @param template 改造模板
     * @return 安装的改造实例，失败返回 null
     */
    @Nullable
    public InstalledModification installModification(@Nonnull ModificationTemplate template) {
        return install(new InstalledModification(template), template);
    }

    @Nullable
    public InstalledModification installExisting(@Nonnull InstalledModification installed) {
        ModificationTemplate template = installed.getTemplate();
        return template == null ? null : install(installed, template);
    }

    private InstalledModification install(InstalledModification installed, ModificationTemplate template) {
        if (installedModifications.containsKey(installed.getSlotId())) return null;
        // 独立统计同化容量与常规改造上限，避免同化后仍被 30/30 卡死。
        if (installed.isAssimilated()) {
            if (assimilatedCount() >= MAX_ASSIMILATED) {
                return null;
            }
        } else if (nonAssimilatedCount() >= maxModifications) {
            return null;
        }

        // 检查是否已达到该模板的最大安装数量（含同化件，防无限堆同件）
        int currentCount = getInstallCountByTemplate(template.getId());
        if (currentCount >= template.getMaxInstallCount()) {
            return null;
        }

        // 槽位容量:同一身体区域可同时安装的数量受物理约束(头部一颗、手臂一对),
        // 但多肢体改造(如三头六臂)经 expandsSlots 授予额外容量。
        if (!installed.isAssimilated()
                && slotUsage(template.getSlotType()) >= effectiveSlotCapacity(template.getSlotType())) {
            return null;
        }

        // 添加到映射
        installedModifications.put(installed.getSlotId(), installed);

        // 更新索引
        slotTypeIndex.computeIfAbsent(template.getSlotType(), k -> ConcurrentHashMap.newKeySet())
                .add(installed.getSlotId());
        templateIndex.computeIfAbsent(template.getId(), k -> ConcurrentHashMap.newKeySet())
                .add(installed.getSlotId());

        return installed;
    }

    public boolean stowModification(UUID id) {
        InstalledModification mod = installedModifications.get(id);
        if (mod == null || !uninstallModification(id)) return false;
        storedModifications.put(id, mod);
        return true;
    }

    public InstalledModification equipStored(UUID id) {
        InstalledModification mod = storedModifications.get(id);
        if (mod == null || installExisting(mod) == null) return null;
        storedModifications.remove(id);
        return mod;
    }

    public Collection<InstalledModification> getStoredModifications() {
        return Collections.unmodifiableCollection(storedModifications.values());
    }

    public InstalledModification getOwnedModification(UUID id) {
        InstalledModification installed = installedModifications.get(id);
        return installed != null ? installed : storedModifications.get(id);
    }

    public void storeManufactured(InstalledModification mod) {
        if (installedModifications.containsKey(mod.getSlotId()) || storedModifications.containsKey(mod.getSlotId())) {
            throw new IllegalStateException("Modification instance already owned");
        }
        storedModifications.put(mod.getSlotId(), mod);
    }

    public InstalledModification takeStored(UUID id) {
        return storedModifications.remove(id);
    }

    public boolean orderCompleted(UUID order) {
        return order != null && (completedOrders.contains(order) || recentRequestOrders.contains(order));
    }

    public void completeOrder(UUID order) {
        if (order != null) completedOrders.add(order);
    }

    public void completeRequestOrder(UUID order) {
        if (order == null) return;
        recentRequestOrders.remove(order);
        recentRequestOrders.add(order);
        while (recentRequestOrders.size() > MAX_RECENT_REQUEST_ORDERS) {
            Iterator<UUID> it = recentRequestOrders.iterator();
            it.next();
            it.remove();
        }
    }

    /**
     * 卸载改造
     *
     * <p>容量守卫下沉到数据层:卸载"容量授予者"(如三头六臂)会收回它给的槽位,
     * 可能让其他区域超容——网络层、同步裁剪、clearAll 等所有路径都必须经过同一守卫,
     * 不能只在一个 C2S 包入口拦。</p>
     *
     * @param slotId 槽位ID
     * @return 是否成功卸载(超容时返回 false,拒绝卸载)
     */
    public boolean uninstallModification(@Nonnull UUID slotId) {
        InstalledModification removed = installedModifications.get(slotId);
        if (!canUninstallModification(slotId)) {
            return false;
        }

        installedModifications.remove(slotId);
        clearQuickSkillReferences(slotId);
        removeFromIndexes(slotId, removed);
        return true;
    }

    private void clearQuickSkillReferences(@Nonnull UUID slotId) {
        String activeKey = "active:" + slotId;
        String artKey = "art:" + slotId;
        if (activeKey.equals(selectedSpellFocus) || artKey.equals(selectedSpellFocus)) {
            selectedSpellFocus = "";
        }
        for (int i = 0; i < quickSlots.length; i++) {
            if (activeKey.equals(quickSlots[i]) || artKey.equals(quickSlots[i])) {
                quickSlots[i] = "";
            }
        }
    }

    public boolean canUninstallModification(@Nonnull UUID slotId) {
        InstalledModification mod = installedModifications.get(slotId);
        if (mod == null) {
            return false;
        }
        // 同化进基线是不可逆的终局出口:已同化的器官既不能卸载也不能退回工坊。
        if (mod.isAssimilated()) {
            return false;
        }
        ModificationTemplate template = mod.getTemplate();
        return template == null || template.getExpandsSlots().isEmpty() || canUninstallWithoutOverflow(slotId);
    }

    /** 卸载给定改造后,是否所有槽位都不超容(容量 = 基础 + 剩余改造授予)。 */
    private boolean canUninstallWithoutOverflow(@Nonnull UUID excludedSlotId) {
        Map<SlotType, Integer> usage = new java.util.EnumMap<>(SlotType.class);
        List<ModificationTemplate> remainingTemplates = new ArrayList<>();
        for (InstalledModification mod : installedModifications.values()) {
            if (mod.getSlotId().equals(excludedSlotId)) {
                continue;
            }
            ModificationTemplate template = mod.getTemplate();
            if (template != null) {
                remainingTemplates.add(template);
            }
            // 已同化的器官仍授予 expandsSlots,但不再占用槽位。
            if (mod.isAssimilated()) {
                continue;
            }
            usage.merge(mod.getSlotType(), 1, Integer::sum);
        }
        for (var entry : usage.entrySet()) {
            if (entry.getValue() > SlotCapacity.effectiveCapacity(entry.getKey(), remainingTemplates)) {
                return false;
            }
        }
        return true;
    }

    /**
     * 升级已安装改造(Lv → Lv+1)。深度构筑等级化(§1.3/§6 第二次提交)。
     *
     * <p>读取模板顶层 {@code levelable} 数据;模板未配置或已满级时失败。</p>
     * <ol>
     *   <li>校验:槽位存在改造,且 level &lt; levelable.maxLevel(数据层约束 ≤5)</li>
     *   <li>校验:玩家持有 upgrades[level].requirements 的全部物品(TemplateRequirement item×count)</li>
     *   <li>校验:玩家持有足够 graft 芯片(等级芯片成本 = 安装 chipCost × (targetLevel-1))</li>
     *   <li>全部校验通过后扣材料 + 扣芯片 → {@code mod.setLevel(targetLevel)}</li>
     * </ol>
     *
     * @param player 执行升级的玩家(材料/芯片从他身上扣;创造模式免扣)
     * @param slotId 目标改造的槽位 ID
     * @return 升级后的改造实例;失败返回 null
     */
    @Nullable
    public InstalledModification upgradeModification(@Nonnull net.minecraft.world.entity.player.Player player,
                                                     @Nonnull UUID slotId) {
        InstalledModification mod = getOwnedModification(slotId);
        if (mod == null) {
            LOGGER.warn("升级失败:槽位 {} 无已安装改造", slotId);
            return null;
        }
        ModificationTemplate template = mod.getTemplate();
        if (template == null) {
            LOGGER.warn("升级失败:槽位 {} 模板不可用", slotId);
            return null;
        }
        com.arsenalgraft.api.LevelableSpec spec = template.getLevelable();
        if (!spec.canUpgrade()) {
            LOGGER.warn("升级失败:改造 {} 未配置 levelable", template.getId());
            return null;
        }
        int targetLevel = mod.getLevel() + 1;
        if (targetLevel > spec.maxLevel()) {
            LOGGER.warn("升级失败:改造 {} 已满级(Lv{})", template.getId(), mod.getLevel());
            return null;
        }
        var payment = com.arsenalgraft.rift.conquest.MaterialPayment.prepare(player,
                spec.requirementsFor(targetLevel), com.arsenalgraft.api.GraftTier.requiredFor(template, targetLevel),
                spec.upgradeChipCost(template.getChipCost(), targetLevel));
        if (payment == null) return null;
        return payment.execute(() -> finishUpgrade(player, mod, targetLevel));
    }

    /** 升级落账：只有仍在已安装栏中的改造才刷新玩家属性，仓库存件仅更新等级。 */
    public InstalledModification finishUpgrade(@Nullable net.minecraft.world.entity.player.Player player,
                                        @Nonnull InstalledModification mod,
                                        int targetLevel) {
        mod.setLevel(targetLevel);
        if (installedModifications.containsKey(mod.getSlotId())) {
            mod.refreshLevelAttributes(player);
        }
        return mod;
    }

    /** 同化的芯片数量口径:模板 chipCost × 本系数(与升级链「第 2 级」同量级)。 */
    private static final int ASSIMILATION_CHIP_MULTIPLIER = 2;

    /** 同化收的芯片品级:与升级链同口径(目标等级 2)。 */
    @Nonnull
    public static com.arsenalgraft.api.GraftTier assimilationTier(@Nonnull ModificationTemplate template) {
        return com.arsenalgraft.api.GraftTier.requiredFor(template, 2);
    }

    /** 同化收的芯片数量。 */
    public static int assimilationChipCost(@Nonnull ModificationTemplate template) {
        return template.getChipCost() * ASSIMILATION_CHIP_MULTIPLIER;
    }

    /**
     * 把一个已装且启用的器官同化进基线生理（全槽位开放）:付既有经济里的代价后规则永久生效、释放槽位,不可逆。
     *
     * <p>走独立有界同化容量 {@link #MAX_ASSIMILATED}，且允许玩家通过意志自由启停（不可卸载）。</p>
     *
     * @param player 付款的玩家
     * @param slotId 目标改造实例
     * @return 同化后的实例;失败返回 null
     */
    @Nullable
    public InstalledModification assimilate(@Nonnull net.minecraft.world.entity.player.Player player,
                                            @Nonnull UUID slotId) {
        InstalledModification mod = installedModifications.get(slotId);
        if (mod == null || mod.isAssimilated() || !mod.isActive() || assimilatedCount() >= MAX_ASSIMILATED) {
            return null;
        }
        ModificationTemplate template = mod.getTemplate();
        if (template == null) {
            return null;
        }
        var payment = com.arsenalgraft.rift.conquest.MaterialPayment.prepare(player, template.getRequirements(),
                assimilationTier(template), assimilationChipCost(template));
        if (payment == null) {
            return null;
        }
        return payment.execute(() -> {
            mod.setAssimilated(true);
            return mod;
        });
    }

    /** 未同化（占用常规 30 上限）的已装改造数量。 */
    public int nonAssimilatedCount() {
        int count = 0;
        for (InstalledModification mod : installedModifications.values()) {
            if (!mod.isAssimilated()) {
                count++;
            }
        }
        return count;
    }

    /** 已同化进基线的改造数量（走独立 MAX_ASSIMILATED 上限）。 */
    public int assimilatedCount() {
        int count = 0;
        for (InstalledModification mod : installedModifications.values()) {
            if (mod.isAssimilated()) {
                count++;
            }
        }
        return count;
    }

    /** 某槽位当前占用的槽位数:已同化进基线的器官不再占用(规则已长在身体上,实例仍在)。 */
    public int slotUsage(SlotType slot) {
        Set<UUID> ids = slotTypeIndex.get(slot);
        if (ids == null) {
            return 0;
        }
        int used = 0;
        for (UUID id : ids) {
            InstalledModification mod = installedModifications.get(id);
            if (mod != null && !mod.isAssimilated()) {
                used++;
            }
        }
        return used;
    }

    /** 某槽位有效容量(基础 + 已装模板授予)。 */
    public int effectiveSlotCapacity(SlotType slot) {
        return com.arsenalgraft.body.SlotCapacity.effectiveCapacity(slot, installedTemplates());
    }

    private List<ModificationTemplate> installedTemplates() {
        List<ModificationTemplate> templates = new java.util.ArrayList<>();
        for (InstalledModification mod : installedModifications.values()) {
            ModificationTemplate template = mod.getTemplate();
            if (template != null) {
                templates.add(template);
            }
        }
        return templates;
    }

    /** 已装模板集合(排除指定改造,用于"卸载后容量是否仍合法"的预演)。 */
    @Nonnull
    public List<ModificationTemplate> installedTemplatesExcluding(@Nonnull InstalledModification excluded) {
        List<ModificationTemplate> templates = new java.util.ArrayList<>();
        for (InstalledModification mod : installedModifications.values()) {
            if (mod == excluded) {
                continue;
            }
            ModificationTemplate template = mod.getTemplate();
            if (template != null) {
                templates.add(template);
            }
        }
        return templates;
    }

    // ==================== 查询方法 ====================

    /**
     * 获取已安装改造
     */
    @Nullable
    public InstalledModification getModification(@Nonnull UUID slotId) {
        return installedModifications.get(slotId);
    }

    /**
     * 获取所有已安装改造
     */
    @Nonnull
    public Collection<InstalledModification> getAllModifications() {
        return Collections.unmodifiableCollection(installedModifications.values());
    }

    /**
     * 获取指定槽位类型的所有改造
     */
    @Nonnull
    public List<InstalledModification> getModificationsBySlotType(@Nonnull SlotType slotType) {
        Set<UUID> slotIds = slotTypeIndex.get(slotType);
        if (slotIds == null || slotIds.isEmpty()) {
            return Collections.emptyList();
        }

        List<InstalledModification> result = new ArrayList<>();
        for (UUID slotId : slotIds) {
            InstalledModification mod = installedModifications.get(slotId);
            if (mod != null) {
                result.add(mod);
            }
        }
        return result;
    }

    /**
     * 获取指定模板的安装数量
     */
    public int getInstallCountByTemplate(@Nonnull ResourceLocation templateId) {
        Set<UUID> slotIds = templateIndex.get(templateId);
        return slotIds != null ? slotIds.size() : 0;
    }

    /**
     * 检查是否拥有指定模板的改造
     */
    public boolean hasModification(@Nonnull ResourceLocation templateId) {
        return getInstallCountByTemplate(templateId) > 0;
    }

    /** 是否至少有一个仍启用、模板可用的指定改造实例。 */
    public boolean hasActiveModification(@Nonnull ResourceLocation templateId) {
        return getAllModifications().stream().anyMatch(mod -> mod.isActive()
                && templateId.equals(mod.getTemplateId()) && mod.getTemplate() != null);
    }

    /**
     * 获取已安装改造数量
     */
    public int getInstalledCount() {
        return installedModifications.size();
    }

    /**
     * 清除所有改造
     *
     * @param player 玩家（用于触发卸载事件）
     */
    public void clearAllModifications(net.minecraft.world.entity.player.Player player) {
        for (InstalledModification mod : new ArrayList<>(installedModifications.values())) {
            try {
                // 与 ModificationRegistry.removeInstalledModification 对齐:真实卸载入口先跑规则卸载挂载点。
                com.arsenalgraft.rule.RuleLifecycle.onUninstall(player, mod);
            } catch (RuntimeException e) {
                LOGGER.error("清除玩家数据时卸载规则 {} 失败", mod.getTemplateId(), e);
            }
            try {
                mod.onUninstall(player);
            } catch (Exception e) {
                LOGGER.error("Failed to uninstall modification {} while clearing player data",
                        mod.getTemplateId(), e);
            }
        }
        installedModifications.clear();
        slotTypeIndex.clear();
        templateIndex.clear();
    }

    public int removeUnavailableModifications(@Nullable net.minecraft.world.entity.player.Player player) {
        int removed = 0;
        for (InstalledModification mod : new ArrayList<>(installedModifications.values())) {
            if (ModificationRegistry.hasTemplate(mod.getTemplateId())) {
                continue;
            }
            if (player != null) {
                try {
                    mod.onUninstall(player);
                } catch (Exception e) {
                    LOGGER.error("卸载悬空改造 {} 时发生异常", mod.getTemplateId(), e);
                }
            }
            installedModifications.remove(mod.getSlotId());
            removed++;
        }

        rebuildIndexes();
        return removed;
    }

    // ==================== Getter/Setter ====================

    @Nullable
    public UUID getPlayerUUID() {
        return playerUUID;
    }

    public void setPlayerUUID(@Nullable UUID playerUUID) {
        this.playerUUID = playerUUID;
    }

    public int getMaxModifications() {
        return maxModifications;
    }

    public void setMaxModifications(int maxModifications) {
        this.maxModifications = maxModifications;
    }

    @Nonnull
    public BodyHostType getSelectedBodyHostType() {
        return selectedBodyHost;
    }

    public void setSelectedBodyHostType(@Nonnull BodyHostType selectedBodyHost) {
        this.selectedBodyHost = Objects.requireNonNull(selectedBodyHost, "selectedBodyHost");
    }

    public String getSelectedSpellFocus() { return selectedSpellFocus; }
    public void setSelectedSpellFocus(String focus) { selectedSpellFocus = focus == null ? "" : focus; }

    public String getQuickSkillSlot(int slot) {
        int clamped = Math.max(0, Math.min(QUICK_SLOT_COUNT - 1, slot));
        return clamped == 0 ? selectedSpellFocus : quickSlots[clamped - 1];
    }

    public void setQuickSkillSlot(int slot, String key) {
        int clamped = Math.max(0, Math.min(QUICK_SLOT_COUNT - 1, slot));
        String value = key == null ? "" : key;
        if (clamped == 0) selectedSpellFocus = value;
        else quickSlots[clamped - 1] = value;
    }

    public int findQuickSkillSlot(String key) {
        if (key == null || key.isEmpty()) return -1;
        for (int i = 0; i < QUICK_SLOT_COUNT; i++) if (key.equals(getQuickSkillSlot(i))) return i;
        return -1;
    }

    public List<String> getQuickSkillSlots() {
        return List.of(getQuickSkillSlot(0), getQuickSkillSlot(1), getQuickSkillSlot(2), getQuickSkillSlot(3));
    }

    /** Returns custom protocol blueprints in stable slot order. */
    public List<BodyProtocol> getCustomProtocols() {
        return customProtocols.values().stream().sorted(java.util.Comparator.comparing(BodyProtocol::id)).toList();
    }

    @Nullable
    public BodyProtocol getCustomProtocol(String id) {
        return id == null ? null : customProtocols.get(id);
    }

    /** Adds or replaces a protocol and returns its assigned proto:pX id, or null when all slots are full. */
    @Nullable
    public String upsertCustomProtocol(@Nonnull BodyProtocol protocol) {
        Objects.requireNonNull(protocol, "protocol");
        String id = protocol.id();
        if (!id.matches("proto:p[0-7]")) {
            id = firstFreeProtocolId();
            if (id == null) return null;
            protocol = new BodyProtocol(id, protocol.customName(), protocol.delivery(), protocol.verb(), protocol.couplings());
        }
        if (!customProtocols.containsKey(id) && customProtocols.size() >= MAX_CUSTOM_PROTOCOLS) return null;
        customProtocols.put(id, protocol);
        return id;
    }

    public boolean removeCustomProtocol(@Nonnull String id) {
        if (id == null || customProtocols.remove(id) == null) return false;
        if (id.equals(selectedSpellFocus)) selectedSpellFocus = "";
        for (int i = 0; i < quickSlots.length; i++) if (id.equals(quickSlots[i])) quickSlots[i] = "";
        return true;
    }

    private String firstFreeProtocolId() {
        for (int i = 0; i < MAX_CUSTOM_PROTOCOLS; i++) {
            String id = "proto:p" + i;
            if (!customProtocols.containsKey(id)) return id;
        }
        return null;
    }

    @Nonnull
    public BodyHostProfile selectedBodyHostProfile() {
        BodyHostProfile withWorldParts = com.arsenalgraft.rift.conquest.WorldPartBenefits.capacity(
                BodyHostProfile.forType(selectedBodyHost), getAllModifications());
        int bonus = 0;
        for (InstalledModification mod : getAllModifications()) {
            if (mod != null && mod.isActive() && mod.isAssimilated()) {
                bonus += HOST_CAPACITY_PER_ASSIMILATED;
            }
        }
        return withWorldParts.withAssimilationBonus(bonus);
    }

    private void removeFromIndexes(UUID slotId, InstalledModification modification) {
        ModificationTemplate template = modification.getTemplate();
        if (template != null) {
            Set<UUID> slotSet = slotTypeIndex.get(template.getSlotType());
            if (slotSet != null) {
                slotSet.remove(slotId);
            }

            Set<UUID> templateSet = templateIndex.get(template.getId());
            if (templateSet != null) {
                templateSet.remove(slotId);
            }
            return;
        }

        Set<UUID> slotSet = slotTypeIndex.get(modification.getSlotType());
        if (slotSet != null) {
            slotSet.remove(slotId);
        }
        for (Set<UUID> indexedSlots : slotTypeIndex.values()) {
            indexedSlots.remove(slotId);
        }
        for (Set<UUID> templateSet : templateIndex.values()) {
            templateSet.remove(slotId);
        }
    }

    private void rebuildIndexes() {
        slotTypeIndex.clear();
        templateIndex.clear();
        for (InstalledModification mod : installedModifications.values()) {
            ModificationTemplate template = mod.getTemplate();
            SlotType slotType = template != null ? template.getSlotType() : mod.getSlotType();
            slotTypeIndex.computeIfAbsent(slotType, k -> ConcurrentHashMap.newKeySet())
                    .add(mod.getSlotId());
            if (template != null) {
                templateIndex.computeIfAbsent(template.getId(), k -> ConcurrentHashMap.newKeySet())
                        .add(mod.getSlotId());
            }
        }
    }

    // ==================== NBT 序列化 ====================

    /** 专用于远程玩家追踪包的脱敏序列化：只保留外观与第三人称可见武器/法术书，剔除仓库与私人容器。 */
    public CompoundTag serializeForTracking(HolderLookup.Provider provider) {
        ListTag installed = new ListTag();
        for (InstalledModification mod : installedModifications.values()) {
            try {
                ListTag components = trackingComponents(mod, provider);
                boolean shieldArm = mod.isActive() && mod.getSlotType() == SlotType.HAND
                        && mod.getComponent(InventoryComponent.TYPE) instanceof InventoryComponent inventory
                        && inventory.getSlotFilter() == SlotFilter.SHIELD;
                if (components.isEmpty() && !mod.isActive() && !mod.isAssimilated() && !shieldArm) continue;
                CompoundTag row = new CompoundTag();
                row.putUUID("SlotId", mod.getSlotId());
                row.putString("TemplateId", mod.getTemplateId().toString());
                row.putString("SlotType", mod.getSlotType().name());
                row.putBoolean("Active", mod.isActive());
                row.putBoolean("Assimilated", mod.isAssimilated());
                row.put("Components", components);
                installed.add(row);
            } catch (RuntimeException e) {
                LOGGER.warn("Skipping tracked modification {}", mod.getTemplateId(), e);
            }
        }
        CompoundTag tag = new CompoundTag();
        tag.put("InstalledModifications", installed);
        return tag;
    }

    private static ListTag trackingComponents(InstalledModification mod, HolderLookup.Provider provider) {
        ListTag components = new ListTag();
        if (!mod.isActive()) return components;
        boolean books = mod.getComponent(VoidAspectComponent.TYPE) instanceof VoidAspectComponent aspect && aspect.isActive();
        for (var component : mod.getComponents().values()) {
            if (component instanceof HeterograftComponent arms) {
                var visible = new HeterograftComponent(arms.getTotalSlots(), arms.getArmConfigs());
                visible.setActive(arms.isActive());
                copyVisualItems(arms.getItems(), visible.getItems(), true, true);
                addTrackingComponent(components, visible, provider);
            } else if (component instanceof InventoryComponent inventory) {
                boolean weapons = inventory.getSlotFilter() == SlotFilter.WEAPON;
                if (!weapons && !books) continue;
                var visible = new InventoryComponent(inventory.getSlotCount(), inventory.getSlotType(), inventory.getSlotFilter());
                visible.setActive(inventory.isActive());
                copyVisualItems(inventory.getItems(), visible.getItems(), weapons, books);
                addTrackingComponent(components, visible, provider);
            } else if (component instanceof VoidAspectComponent && books) {
                addTrackingComponent(components, component, provider);
            }
        }
        return components;
    }

    private static void copyVisualItems(List<ItemStack> from, List<ItemStack> to, boolean weapons, boolean books) {
        for (int slot = 0; slot < from.size(); slot++) {
            ItemStack item = from.get(slot);
            if (!(weapons && WeaponUtils.isWeapon(item)) && !(books && SpellBridge.isSpellFocus(item))) continue;
            if (item.has(DataComponents.CONTAINER) || item.has(DataComponents.BUNDLE_CONTENTS)) {
                item = item.copy();
                item.remove(DataComponents.CONTAINER);
                item.remove(DataComponents.BUNDLE_CONTENTS);
            }
            to.set(slot, item);
        }
    }

    private static void addTrackingComponent(ListTag components, IModificationComponent component, HolderLookup.Provider provider) {
        CompoundTag entry = new CompoundTag();
        entry.putString("Type", component.getComponentType());
        CompoundTag data = component.serializeNBT(provider);
        if (component instanceof VoidAspectComponent) {
            data.getAllKeys().retainAll(Set.of("Active", "ActiveBookIndex", "ActiveSpellIndex", "SpellIndexesBySlot"));
        }
        entry.put("Data", data);
        components.add(entry);
    }

    @Override
    @Nonnull
    public CompoundTag serializeNBT(@Nonnull HolderLookup.Provider provider) {
        CompoundTag tag = new CompoundTag();

        if (playerUUID != null) {
            tag.putUUID("PlayerUUID", playerUUID);
        }

        tag.putInt("MaxModifications", maxModifications);
        tag.putString("SelectedBodyHost", selectedBodyHost.id());
        tag.putString("SelectedSpellFocus", selectedSpellFocus);
        ListTag quickSkillSlots = new ListTag();
        for (int i = 0; i < QUICK_SLOT_COUNT - 1; i++) quickSkillSlots.add(net.minecraft.nbt.StringTag.valueOf(this.quickSlots[i]));
        tag.put("QuickSkillSlots", quickSkillSlots);
        ListTag protocols = new ListTag();
        for (BodyProtocol protocol : getCustomProtocols()) protocols.add(protocol.toNbt());
        tag.put("CustomProtocols", protocols);

        // 序列化已安装改造
        ListTag modList = new ListTag();
        int dropped = 0;
        for (InstalledModification mod : installedModifications.values()) {
            try {
                modList.add(mod.serializeNBT(provider));
            } catch (RuntimeException e) {
                dropped++;
                // 单件失败只跳过它（否则整份玩家数据都存不下去），但**必须留痕**：
                // 一件改造凭空消失是最难复现的一类 bug，所以在存档里记下缺失数量。
                LOGGER.error("已安装改造序列化失败，本次存档会少这一件: player={} template={}",
                        playerUUID, mod.getTemplateId(), e);
            }
        }
        tag.put("InstalledModifications", modList);

        ListTag stored = new ListTag();
        for (InstalledModification mod : storedModifications.values()) {
            try {
                stored.add(mod.serializeNBT(provider));
            } catch (RuntimeException e) {
                dropped++;
                LOGGER.error("仓库改造序列化失败，本次存档会少这一件: player={} template={}",
                        playerUUID, mod.getTemplateId(), e);
            }
        }
        tag.put("StoredModifications", stored);
        if (dropped > 0) {
            tag.putInt("DroppedModifications", dropped);
            LOGGER.error("本次存档缺失 {} 件改造（序列化失败），已在玩家数据里写入 DroppedModifications 计数: player={}",
                    dropped, playerUUID);
        }
        ListTag orders = new ListTag();
        completedOrders.forEach(order -> orders.add(net.minecraft.nbt.NbtUtils.createUUID(order)));
        tag.put("CompletedOrders", orders);

        return tag;
    }

    @Override
    public void deserializeNBT(@Nonnull HolderLookup.Provider provider, @Nonnull CompoundTag tag) {
        if (tag.hasUUID("PlayerUUID")) {
            playerUUID = tag.getUUID("PlayerUUID");
        }
        if (tag.contains("DroppedModifications", Tag.TAG_ANY_NUMERIC) && tag.getInt("DroppedModifications") > 0) {
            // 上一次存档里有改造没序列化成功：在读档时再喊一次，避免玩家只看到「装备没了」。
            LOGGER.warn("上次存档有 {} 件改造未能序列化、已从数据里丢失: player={}（查上一次关服前的 ERROR 日志找 template id）",
                    tag.getInt("DroppedModifications"), playerUUID);
        }

        maxModifications = tag.getInt("MaxModifications");
        if (maxModifications <= 0) {
            maxModifications = 30;
        } else {
            maxModifications = Math.max(1, Math.min(128, maxModifications));
        }

        selectedBodyHost = BodyHostType.PLAYER_BODY;
        selectedSpellFocus = tag.getString("SelectedSpellFocus");
        java.util.Arrays.fill(quickSlots, "");
        if (tag.contains("QuickSkillSlots", Tag.TAG_LIST)) {
            ListTag quick = tag.getList("QuickSkillSlots", Tag.TAG_STRING);
            for (int i = 0; i < Math.min(quick.size(), QUICK_SLOT_COUNT - 1); i++) quickSlots[i] = quick.getString(i);
        }
        if (tag.contains("SelectedBodyHost", Tag.TAG_STRING)) {
            try {
                selectedBodyHost = BodyHostType.fromId(tag.getString("SelectedBodyHost"));
            } catch (IllegalArgumentException e) {
                LOGGER.warn("跳过无效身体宿主ID: {}", tag.getString("SelectedBodyHost"));
            }
        }

        // 反序列化已安装改造
        installedModifications.clear();
        slotTypeIndex.clear();
        templateIndex.clear();
        storedModifications.clear();
        completedOrders.clear();
        recentRequestOrders.clear();
        customProtocols.clear();

        ListTag protocols = tag.getList("CustomProtocols", Tag.TAG_COMPOUND);
        for (int i = 0; i < protocols.size() && customProtocols.size() < MAX_CUSTOM_PROTOCOLS; i++) {
            BodyProtocol protocol = BodyProtocol.fromNbt(protocols.getCompound(i));
            if (protocol != null && protocol.id().matches("proto:p[0-7]") && !customProtocols.containsKey(protocol.id())) {
                customProtocols.put(protocol.id(), protocol);
            }
        }

        int loadedAssimilated = 0;
        ListTag modList = tag.getList("InstalledModifications", Tag.TAG_COMPOUND);
        for (int i = 0; i < modList.size(); i++) {
            try {
                InstalledModification mod = InstalledModification.deserializeNBT(provider, modList.getCompound(i));
                if (mod != null) {
                    if (installedModifications.containsKey(mod.getSlotId())) {
                        LOGGER.warn("Skipped duplicate installed modification slotId {} at NBT index {}",
                                mod.getSlotId(), i);
                        continue;
                    }
                    if (mod.isAssimilated()) {
                        if (loadedAssimilated >= MAX_ASSIMILATED) {
                            LOGGER.warn("Skipped overflowing assimilated modification {} at NBT index {} (cap={})",
                                    mod.getTemplateId(), i, MAX_ASSIMILATED);
                            continue;
                        }
                        loadedAssimilated++;
                    }
                    installedModifications.put(mod.getSlotId(), mod);

                    // 重建索引
                    ModificationTemplate template = mod.getTemplate();
                    SlotType slotType = template != null ? template.getSlotType() : mod.getSlotType();
                    slotTypeIndex.computeIfAbsent(slotType, k -> ConcurrentHashMap.newKeySet())
                            .add(mod.getSlotId());
                    if (template != null) {
                        templateIndex.computeIfAbsent(template.getId(), k -> ConcurrentHashMap.newKeySet())
                                .add(mod.getSlotId());
                    }
                }
            } catch (Exception e) {
                LOGGER.error("Skipped corrupt installed modification at NBT index {}", i, e);
            }
        }
        ListTag stored = tag.getList("StoredModifications", Tag.TAG_COMPOUND);
        for (int i = 0; i < stored.size(); i++) {
            InstalledModification mod = InstalledModification.deserializeNBT(provider, stored.getCompound(i));
            if (mod != null && !installedModifications.containsKey(mod.getSlotId())) {
                storedModifications.put(mod.getSlotId(), mod);
            }
        }
        ListTag orders = tag.getList("CompletedOrders", Tag.TAG_INT_ARRAY);
        for (Tag order : orders) completedOrders.add(net.minecraft.nbt.NbtUtils.loadUUID(order));
    }
}
