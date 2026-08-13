package com.arsenalgraft.capability;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.body.BodyHostProfile;
import com.arsenalgraft.body.BodyHostType;
import com.arsenalgraft.body.SlotCapacity;
import com.arsenalgraft.component.impl.SkillComponent;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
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

    /** 按槽位类型索引 (SlotType -> Set<slotId>) */
    private final Map<SlotType, Set<UUID>> slotTypeIndex = new ConcurrentHashMap<>();

    /** 按模板ID索引 (templateId -> Set<slotId>) */
    private final Map<ResourceLocation, Set<UUID>> templateIndex = new ConcurrentHashMap<>();

    /** 最大改造数量 */
    private int maxModifications = 30; // 与模拟器 MAX_INSTALLS 一致(30 件大构筑目标,2187de9c 槽位扩容配套)

    /** 当前承载这组身体改造协议的宿主。 */
    private BodyHostType selectedBodyHost = BodyHostType.PLAYER_BODY;

    /** 技能装配槽：有序绑定到技能键 1/2（null 表示未绑定） */
    public static final int SKILL_LOADOUT_SIZE = 2;
    private final ResourceLocation[] skillLoadout = new ResourceLocation[SKILL_LOADOUT_SIZE];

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
        // 检查数量限制
        if (installedModifications.size() >= maxModifications) {
            return null;
        }

        // 检查是否已达到该模板的最大安装数量
        int currentCount = getInstallCountByTemplate(template.getId());
        if (currentCount >= template.getMaxInstallCount()) {
            return null;
        }

        // 槽位容量:同一身体区域可同时安装的数量受物理约束(头部一颗、手臂一对),
        // 但多肢体改造(如三头六臂)经 expandsSlots 授予额外容量。
        if (slotUsage(template.getSlotType()) >= effectiveSlotCapacity(template.getSlotType())) {
            return null;
        }

        // 创建安装实例
        InstalledModification installed = new InstalledModification(template);

        // 添加到映射
        installedModifications.put(installed.getSlotId(), installed);

        // 更新索引
        slotTypeIndex.computeIfAbsent(template.getSlotType(), k -> ConcurrentHashMap.newKeySet())
                .add(installed.getSlotId());
        templateIndex.computeIfAbsent(template.getId(), k -> ConcurrentHashMap.newKeySet())
                .add(installed.getSlotId());

        return installed;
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
        if (removed == null) {
            return false;
        }
        ModificationTemplate template = removed.getTemplate();
        if (template != null && !template.getExpandsSlots().isEmpty()
                && !canUninstallWithoutOverflow(slotId)) {
            LOGGER.warn("拒绝卸载容量授予者 {}:卸载后会留下超容槽位", removed.getTemplateId());
            return false;
        }

        installedModifications.remove(slotId);
        removeFromIndexes(slotId, removed);
        return true;
    }

    /** 卸载给定改造后,是否所有槽位都不超容(容量 = 基础 + 剩余改造授予)。 */
    private boolean canUninstallWithoutOverflow(@Nonnull UUID excludedSlotId) {
        Map<SlotType, Integer> usage = new java.util.EnumMap<>(SlotType.class);
        for (InstalledModification mod : installedModifications.values()) {
            if (mod.getId().equals(excludedSlotId)) {
                continue;
            }
            usage.merge(mod.getSlotType(), 1, Integer::sum);
        }
        for (InstalledModification mod : installedModifications.values()) {
            if (mod.getId().equals(excludedSlotId)) {
                continue;
            }
            ModificationTemplate template = mod.getTemplate();
            if (template == null) {
                continue;
            }
            for (var entry : template.getExpandsSlots().entrySet()) {
                usage.merge(entry.getKey(), entry.getValue(), Integer::sum);
            }
        }
        for (var entry : usage.entrySet()) {
            if (entry.getValue() > SlotCapacity.baseCapacity(entry.getKey())) {
                return false;
            }
        }
        return true;
    }

    /**
     * 升级已安装改造(Lv → Lv+1)。深度构筑等级化(框架 §1.3/§6 第二次提交)。
     *
     * <p>契约(待 levelable 解析落地后填充实现,当前为接口占位):</p>
     * <ol>
     *   <li>校验:槽位存在改造,且 level &lt; levelable.maxLevel(数据层约束 ≤5)</li>
     *   <li>校验:玩家持有 upgrades[level].requirements 的全部物品(TemplateRequirement item×count)</li>
     *   <li>校验:玩家持有足够 graft 芯片(等级芯片成本,框架 §3 经济层"芯片预算 + 等级芯片成本 ×L")</li>
     *   <li>全部校验通过后扣材料 + 扣芯片 → {@code level++}(先校验后扣费,
     *       与 installModification 的"先装后扣"一致,避免校验失败白扣)</li>
     * </ol>
     *
     * <p>levelable 数据将由 {@code ModificationBodyProfile} 侧的解析落地
     * (与 amplifies 同批),届时经模板的 bodyProfile 读入;等级成长速率的缩放
     * (growth^(L-1))在模板数据里,实例侧只需推进 {@link InstalledModification#setLevel}。
     * 当前 levelable 未落地,恒返回 null 并记警告。</p>
     *
     * @param player 执行升级的玩家(材料/芯片从他身上扣)
     * @param slotId 目标改造的槽位 ID
     * @return 升级后的改造实例;失败(槽位不存在/满级/材料不足/芯片不足/未落地)返回 null
     */
    @Nullable
    public InstalledModification upgradeModification(@Nonnull net.minecraft.world.entity.player.Player player,
                                                     @Nonnull UUID slotId) {
        InstalledModification mod = installedModifications.get(slotId);
        if (mod == null) {
            LOGGER.warn("升级失败:槽位 {} 无已安装改造", slotId);
            return null;
        }
        // TODO(等级化):levelable 解析落地(ModificationBodyProfile 侧)后实现——
        // 读 template.getBodyProfile() 的 levelable(满级/升级要求),校验材料与
        // graft 芯片(ArsenalGraft.GRAFT,参照 ModificationActionPacket.countItem/consumeItem),
        // 全部通过后扣费并 mod.setLevel(level+1),失败发对应消息。
        LOGGER.warn("升级改造 {} 未实现:levelable 解析尚未落地(依赖 ModificationBodyProfile 扩展)",
                mod.getTemplateId());
        return null;
    }

    /** 某槽位当前已装改造数。 */
    public int slotUsage(SlotType slot) {
        Set<UUID> ids = slotTypeIndex.get(slot);
        return ids == null ? 0 : ids.size();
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
                mod.onUninstall(player);
            } catch (Exception e) {
                LOGGER.error("Failed to uninstall modification {} while clearing player data",
                        mod.getTemplateId(), e);
            }
        }
        installedModifications.clear();
        slotTypeIndex.clear();
        templateIndex.clear();
        Arrays.fill(skillLoadout, null);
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
        pruneUnavailableSkillLoadout();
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

    @Nonnull
    public BodyHostProfile selectedBodyHostProfile() {
        return BodyHostProfile.forType(selectedBodyHost);
    }

    // ==================== 技能装配 ====================

    /**
     * 获取指定技能槽绑定的技能ID（null 表示未绑定）。
     */
    @Nullable
    public ResourceLocation getSkillLoadout(int slot) {
        if (slot < 0 || slot >= SKILL_LOADOUT_SIZE) {
            return null;
        }
        return skillLoadout[slot];
    }

    /**
     * 设置技能槽绑定（skillId 为 null 表示清空）。
     */
    public void setSkillLoadout(int slot, @Nullable ResourceLocation skillId) {
        if (slot < 0 || slot >= SKILL_LOADOUT_SIZE) {
            return;
        }
        skillLoadout[slot] = skillId;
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

    private void pruneUnavailableSkillLoadout() {
        for (int i = 0; i < SKILL_LOADOUT_SIZE; i++) {
            ResourceLocation skillId = skillLoadout[i];
            if (skillId != null && !hasActiveSkill(skillId)) {
                skillLoadout[i] = null;
            }
        }
    }

    private boolean hasActiveSkill(ResourceLocation skillId) {
        for (InstalledModification mod : installedModifications.values()) {
            if (!mod.isActive()) {
                continue;
            }
            for (var component : mod.getComponents().values()) {
                if (component instanceof SkillComponent skill && skill.isActive() && skill.hasSkill(skillId)) {
                    return true;
                }
            }
        }
        return false;
    }

    // ==================== NBT 序列化 ====================

    @Override
    @Nonnull
    public CompoundTag serializeNBT(@Nonnull HolderLookup.Provider provider) {
        CompoundTag tag = new CompoundTag();

        if (playerUUID != null) {
            tag.putUUID("PlayerUUID", playerUUID);
        }

        tag.putInt("MaxModifications", maxModifications);
        tag.putString("SelectedBodyHost", selectedBodyHost.id());

        // 序列化技能装配（定长，空槽写空串）
        ListTag loadoutList = new ListTag();
        for (ResourceLocation skill : skillLoadout) {
            loadoutList.add(net.minecraft.nbt.StringTag.valueOf(skill != null ? skill.toString() : ""));
        }
        tag.put("SkillLoadout", loadoutList);

        // 序列化已安装改造
        ListTag modList = new ListTag();
        for (InstalledModification mod : installedModifications.values()) {
            try {
                modList.add(mod.serializeNBT(provider));
            } catch (Exception e) {
                LOGGER.error("Failed to serialize modification {}", mod.getTemplateId(), e);
            }
        }
        tag.put("InstalledModifications", modList);

        return tag;
    }

    @Override
    public void deserializeNBT(@Nonnull HolderLookup.Provider provider, @Nonnull CompoundTag tag) {
        if (tag.hasUUID("PlayerUUID")) {
            playerUUID = tag.getUUID("PlayerUUID");
        }

        maxModifications = tag.getInt("MaxModifications");
        if (maxModifications <= 0) {
            maxModifications = 30;
        }

        selectedBodyHost = BodyHostType.PLAYER_BODY;
        if (tag.contains("SelectedBodyHost", Tag.TAG_STRING)) {
            try {
                selectedBodyHost = BodyHostType.fromId(tag.getString("SelectedBodyHost"));
            } catch (IllegalArgumentException e) {
                LOGGER.warn("跳过无效身体宿主ID: {}", tag.getString("SelectedBodyHost"));
            }
        }

        // 反序列化技能装配
        for (int i = 0; i < SKILL_LOADOUT_SIZE; i++) {
            skillLoadout[i] = null;
        }
        if (tag.contains("SkillLoadout", Tag.TAG_LIST)) {
            ListTag loadoutList = tag.getList("SkillLoadout", Tag.TAG_STRING);
            for (int i = 0; i < Math.min(loadoutList.size(), SKILL_LOADOUT_SIZE); i++) {
                String s = loadoutList.getString(i);
                if (!s.isEmpty()) {
                    ResourceLocation skillId = ResourceLocation.tryParse(s);
                    if (skillId != null) {
                        skillLoadout[i] = skillId;
                    } else {
                        LOGGER.warn("跳过无效技能装配ID: {}", s);
                    }
                }
            }
        }

        // 反序列化已安装改造
        installedModifications.clear();
        slotTypeIndex.clear();
        templateIndex.clear();

        ListTag modList = tag.getList("InstalledModifications", Tag.TAG_COMPOUND);
        for (int i = 0; i < modList.size(); i++) {
            try {
                InstalledModification mod = InstalledModification.deserializeNBT(provider, modList.getCompound(i));
                if (mod != null) {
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
    }
}
