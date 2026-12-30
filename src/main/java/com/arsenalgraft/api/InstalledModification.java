package com.arsenalgraft.api;

import com.arsenalgraft.component.IModificationComponent;
import com.arsenalgraft.component.ComponentFactory;
import com.arsenalgraft.component.impl.InventoryComponent;
import com.arsenalgraft.component.impl.VoidAspectComponent;
import com.arsenalgraft.component.impl.ActiveSkillComponent;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * InstalledModification - 已安装的改造实例
 *
 * 代表玩家身上已安装的一个改造
 */
public class InstalledModification {

    private static final Logger LOGGER = LoggerFactory.getLogger(InstalledModification.class);

    /** 槽位唯一ID */
    private final UUID slotId;

    /** 对应的模板 */
    private ModificationTemplate template;

    /** 模板ID（用于延迟加载） */
    private ResourceLocation templateId;

    /** 模板不可用时仍可用于客户端查询的槽位快照 */
    private SlotType slotType;

    /** 组件实例（从模板复制） */
    private final Map<String, IModificationComponent> components;

    /** 安装时间 */
    private long installedTime;

    /** 是否激活 */
    private boolean active = true;

    /** 是否已同化进基线:规则永久生效、不再占用槽位、不可卸载。 */
    private boolean assimilated;

    /**
     * 器官等级(Lv1 起)。深度构筑等级化(框架 §1.3):喂材料升级,Lv→Lv+1,
     * 速率按 growth^(L-1) 增长(amplifies 声明生效于身体层;组件侧行为由模板决定)。
     */
    private int level = 1;

    private String worldPart = "";
    private UUID manufacturedBy;

    public String worldPart() { return worldPart; }
    public UUID manufacturedBy() { return manufacturedBy; }
    public void setManufacturedBy(UUID owner) { manufacturedBy = owner; }

    public void bindWorldPart(String id) {
        if (!worldPart.isEmpty()) throw new IllegalStateException("Instance already carries a world part");
        worldPart = id;
    }

    // ==================== 构造函数 ====================

    public InstalledModification(@Nonnull ModificationTemplate template) {
        this.slotId = UUID.randomUUID();
        this.template = template;
        this.templateId = template.getId();
        this.slotType = template.getSlotType();
        this.components = new HashMap<>();
        this.installedTime = System.currentTimeMillis();

        // 深拷贝组件
        for (Map.Entry<String, IModificationComponent> entry : template.getComponents().entrySet()) {
            IModificationComponent copy = entry.getValue().copy();
            if (copy != null) {
                components.put(entry.getKey(), copy);
            }
        }
    }

    private InstalledModification(UUID slotId, ResourceLocation templateId) {
        this.slotId = slotId;
        this.templateId = templateId;
        this.slotType = SlotType.UNIVERSAL;
        this.components = new HashMap<>();
    }

    // ==================== 生命周期 ====================

    /**
     * 安装时调用
     */
    public void onInstall(@Nonnull Player player) {
        List<Map.Entry<String, IModificationComponent>> installed = new ArrayList<>();
        for (Map.Entry<String, IModificationComponent> entry : components.entrySet()) {
            IModificationComponent component = entry.getValue();
            if (!component.isActive()) {
                continue;
            }
            try {
                if (component instanceof com.arsenalgraft.component.impl.AttributeComponent attr && attr.scalesWithLevel()) {
                    attr.applyScaled(player, attributeLevelScale());
                } else {
                    component.onInstall(player);
                }
                installed.add(entry);
            } catch (Exception e) {
                rollbackInstall(player, entry, installed);
                if (e instanceof RuntimeException runtime) {
                    throw runtime;
                }
                throw new IllegalStateException("Component install failed", e);
            }
        }
    }

    private void rollbackInstall(@Nonnull Player player,
                                 Map.Entry<String, IModificationComponent> failed,
                                 List<Map.Entry<String, IModificationComponent>> installed) {
        try {
            failed.getValue().onDeactivate(player);
        } catch (Exception rollbackError) {
            LOGGER.error("Failed to rollback component {} after install failure for modification {}",
                    failed.getKey(), templateId, rollbackError);
        }
        for (int i = installed.size() - 1; i >= 0; i--) {
            Map.Entry<String, IModificationComponent> entry = installed.get(i);
            try {
                entry.getValue().onDeactivate(player);
            } catch (Exception rollbackError) {
                LOGGER.error("Failed to rollback component {} after install failure for modification {}",
                        entry.getKey(), templateId, rollbackError);
            }
        }
    }

    /**
     * 卸载时调用
     */
    public void onUninstall(@Nonnull Player player) {
        for (Map.Entry<String, IModificationComponent> entry : components.entrySet()) {
            if (!entry.getValue().isActive()) {
                continue;
            }
            try {
                entry.getValue().onUninstall(player);
            } catch (Exception e) {
                LOGGER.error("Failed to uninstall component {} for modification {}",
                        entry.getKey(), templateId, e);
            }
        }
    }

    /**
     * 停用时调用(GUI 停用、非死亡克隆):移除激活副作用但保留组件内物品。
     * 卸载改造仍走 {@link #onUninstall}(物品掉落)。
     */
    public void onDeactivate(@Nonnull Player player) {
        for (Map.Entry<String, IModificationComponent> entry : components.entrySet()) {
            if (!entry.getValue().isActive()) {
                continue;
            }
            try {
                entry.getValue().onDeactivate(player);
            } catch (Exception e) {
                LOGGER.error("Failed to deactivate component {} for modification {}",
                        entry.getKey(), templateId, e);
            }
        }
    }

    /**
     * 每 tick 调用
     */
    public void tick(@Nonnull Player player) {
        if (!active) return;

        for (IModificationComponent component : components.values()) {
            if (component.isActive()) {
                component.tick(player);
            }
        }
    }

    // ==================== Getter/Setter ====================

    @Nonnull
    public UUID getSlotId() {
        return slotId;
    }

    /**
     * 获取改造的唯一ID（字符串形式）
     */
    @Nonnull
    public String getId() {
        return slotId.toString();
    }

    /**
     * 获取槽位类型
     */
    @Nonnull
    public SlotType getSlotType() {
        ModificationTemplate tmpl = getTemplate();
        return tmpl != null ? tmpl.getSlotType() : slotType;
    }

    @Nullable
    public ModificationTemplate getTemplate() {
        // 延迟加载
        if (templateId != null) {
            template = ModificationRegistry.getTemplate(templateId);
        }
        return template;
    }

    @Nonnull
    public ResourceLocation getTemplateId() {
        return templateId;
    }

    @Nonnull
    public Map<String, IModificationComponent> getComponents() {
        return Collections.unmodifiableMap(components);
    }

    @Nullable
    public IModificationComponent getComponent(String type) {
        return components.get(type);
    }

    public long getInstalledTime() {
        return installedTime;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public boolean isAssimilated() {
        return assimilated;
    }

    /** 同化不可逆:只由 PlayerModificationData#assimilate 在付款成功后调用一次。 */
    public void setAssimilated(boolean assimilated) {
        this.assimilated = assimilated;
    }

    /** 器官等级,默认 1(未升级)。 */
    public int getLevel() {
        return level;
    }

    /** 按模板 levelable.growth 计算当前等级属性倍率（封顶 1.32^(L-1)，未配置则 1.0）。 */
    public double attributeLevelScale() {
        if (level <= 1) return 1.0D;
        ModificationTemplate tmpl = getTemplate();
        if (tmpl == null || !tmpl.getLevelable().canUpgrade()) return 1.0D;
        double raw = tmpl.getLevelable().growth();
        double growth = raw > 1.0D ? Math.min(1.32D, raw) : 1.0D;
        return Math.pow(growth, level - 1);
    }

    /** 等级变化后刷新带 scaleWithLevel 标记的属性组件，确保升阶即时生效。 */
    public void refreshLevelAttributes(@Nullable Player player) {
        if (player == null || !active) return;
        double scale = attributeLevelScale();
        for (IModificationComponent component : components.values()) {
            if (component.isActive()
                    && component instanceof com.arsenalgraft.component.impl.AttributeComponent attr
                    && attr.scalesWithLevel()) {
                attr.applyScaled(player, scale);
            }
        }
    }

    /** 刷新本实例所有属性组件修饰符（供旧档登录时同步模板新增的真实属性，不触发其他组件副作用）。 */
    public void refreshAttributeModifiers(@Nullable Player player) {
        if (player == null || !active) return;
        double scale = attributeLevelScale();
        for (IModificationComponent component : components.values()) {
            if (component.isActive()
                    && component instanceof com.arsenalgraft.component.impl.AttributeComponent attr) {
                attr.refreshModifiers(player, scale);
            }
        }
    }

    /** 在数据包重载时对账当前实例的 AttributeComponent（缺失则回填，已有则权威对账并记账 staleModifiers）。 */
    public void reconcileAttributesFromTemplate(@Nullable Player player) {
        ModificationTemplate tmpl = getTemplate();
        if (tmpl == null) return;
        if (tmpl.getComponent(com.arsenalgraft.component.impl.AttributeComponent.TYPE)
                instanceof com.arsenalgraft.component.impl.AttributeComponent tplAttr) {
            if (components.get(com.arsenalgraft.component.impl.AttributeComponent.TYPE)
                    instanceof com.arsenalgraft.component.impl.AttributeComponent existingAttr) {
                existingAttr.applyTemplateScaling(tplAttr);
            } else {
                IModificationComponent copied = tplAttr.copy();
                if (copied != null) {
                    components.put(com.arsenalgraft.component.impl.AttributeComponent.TYPE, copied);
                }
            }
            refreshAttributeModifiers(player);
        }
    }

    /**
     * 设置器官等级(钳制 ≥1)。升级动作由 {@link com.arsenalgraft.capability.PlayerModificationData
     * #upgradeModification} 驱动,校验(满级/材料/芯片)与扣费都在彼处完成。
     */
    public void setLevel(int level) {
        this.level = Math.max(1, level);
    }

    // ==================== NBT 序列化 ====================

    @Nonnull
    public CompoundTag serializeNBT(@Nonnull HolderLookup.Provider provider) {
        CompoundTag tag = new CompoundTag();

        tag.putUUID("SlotId", slotId);
        tag.putString("TemplateId", templateId.toString());
        tag.putString("SlotType", getSlotType().name());
        tag.putLong("InstalledTime", installedTime);
        tag.putBoolean("Active", active);
        tag.putBoolean("Assimilated", assimilated);
        tag.putInt("Level", level);
        tag.putString("WorldPart", worldPart);
        if (manufacturedBy != null) tag.putUUID("ManufacturedBy", manufacturedBy);

        // 序列化组件
        ListTag componentList = new ListTag();
        for (Map.Entry<String, IModificationComponent> entry : components.entrySet()) {
            try {
                CompoundTag compTag = new CompoundTag();
                compTag.putString("Type", entry.getKey());
                compTag.put("Data", entry.getValue().serializeNBT(provider));
                componentList.add(compTag);
            } catch (Exception e) {
                LOGGER.error("Failed to serialize component {} for modification {}",
                        entry.getKey(), templateId, e);
            }
        }
        tag.put("Components", componentList);

        return tag;
    }

    @Nullable
    public static InstalledModification deserializeNBT(@Nonnull HolderLookup.Provider provider, @Nonnull CompoundTag tag) {
        if (!tag.hasUUID("SlotId") || !tag.contains("TemplateId")) {
            return null;
        }

        UUID slotId = tag.getUUID("SlotId");
        String templateIdString = tag.getString("TemplateId");
        ResourceLocation templateId = ResourceLocation.tryParse(templateIdString);
        if (templateId == null) {
            LOGGER.warn("跳过无效改造模板ID: {}", templateIdString);
            return null;
        }

        InstalledModification installed = new InstalledModification(slotId, templateId);
        installed.installedTime = tag.getLong("InstalledTime");
        installed.active = !tag.contains("Active") || tag.getBoolean("Active");
        // Assimilated 键缺失 = 同化上线前的旧存档,默认未同化。
        installed.assimilated = tag.getBoolean("Assimilated");
        // Level 键缺失 = 旧存档,默认 1(等级化后写入)
        installed.level = Math.max(1, tag.getInt("Level"));
        installed.worldPart = tag.getString("WorldPart");
        if (tag.hasUUID("ManufacturedBy")) installed.manufacturedBy = tag.getUUID("ManufacturedBy");
        if (tag.contains("SlotType")) {
            installed.slotType = SlotType.fromId(tag.getString("SlotType"));
        }

        // 尝试加载模板
        installed.template = ModificationRegistry.getTemplate(templateId);
        if (installed.template != null) {
            installed.slotType = installed.template.getSlotType();
        }

        // 反序列化组件；客户端没有完整模板时用 ComponentFactory 兜底。
        ListTag componentList = tag.getList("Components", Tag.TAG_COMPOUND);
        for (int i = 0; i < componentList.size(); i++) {
            try {
                CompoundTag compTag = componentList.getCompound(i);
                String type = compTag.getString("Type");

                IModificationComponent component = null;
                IModificationComponent prototype = null;
                if (installed.template != null) {
                    prototype = installed.template.getComponent(type);
                    component = prototype != null ? prototype.copy() : null;
                }
                if (component == null) {
                    component = ComponentFactory.create(type);
                }
                if (component != null) {
                    component.deserializeNBT(provider, compTag.getCompound("Data"));
                    reconcileTemplateDefinition(component, prototype);
                    installed.components.put(type, component);
                }
            } catch (Exception e) {
                LOGGER.error("Skipped corrupt component at index {} for modification {}",
                        i, templateId, e);
            }
        }

        // Older saves predate active skills or newly declared organ attributes.
        // Backfill missing components from the current template and leave unrelated persisted data untouched.
        if (installed.template != null
                && installed.template.getComponent(ActiveSkillComponent.TYPE) instanceof ActiveSkillComponent prototype
                && !installed.components.containsKey(ActiveSkillComponent.TYPE)) {
            installed.components.put(ActiveSkillComponent.TYPE, prototype.copy());
        }
        if (installed.template != null
                && installed.template.getComponent(com.arsenalgraft.component.impl.AttributeComponent.TYPE)
                        instanceof com.arsenalgraft.component.impl.AttributeComponent attrPrototype
                && !installed.components.containsKey(com.arsenalgraft.component.impl.AttributeComponent.TYPE)) {
            IModificationComponent copied = attrPrototype.copy();
            if (copied != null) {
                installed.components.put(com.arsenalgraft.component.impl.AttributeComponent.TYPE, copied);
            }
        }

        return installed;
    }

    private static void reconcileTemplateDefinition(@Nonnull IModificationComponent component,
                                                    @Nullable IModificationComponent prototype) {
        if (prototype == null) {
            return;
        }
        if (component instanceof InventoryComponent inventory
                && prototype instanceof InventoryComponent templateInventory) {
            inventory.applyTemplateShape(templateInventory);
        } else if (component instanceof VoidAspectComponent aspect
                && prototype instanceof VoidAspectComponent templateAspect) {
            aspect.applyTemplateConfig(templateAspect);
        } else if (component instanceof com.arsenalgraft.component.impl.AttributeComponent attr
                && prototype instanceof com.arsenalgraft.component.impl.AttributeComponent templateAttr) {
            attr.applyTemplateScaling(templateAttr);
        }
    }

    @Override
    public String toString() {
        return String.format("InstalledModification{slotId=%s, template=%s, active=%s}",
                slotId.toString().substring(0, 8), templateId, active);
    }
}
