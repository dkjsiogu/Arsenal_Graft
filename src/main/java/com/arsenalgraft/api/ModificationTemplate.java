package com.arsenalgraft.api;

import com.arsenalgraft.component.IModificationComponent;
import com.arsenalgraft.body.ModificationBodyProfile;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.*;

/**
 * ModificationTemplate - 改造模板
 *
 * 定义一种改造的属性和组件
 * 使用 Builder 模式构建
 */
public class ModificationTemplate {

    /** 模板ID */
    private final ResourceLocation id;

    /** 显示名称 */
    private final Component displayName;

    /** 描述 */
    private final List<Component> description;

    /** 槽位类型 */
    private final SlotType slotType;

    /** 组件列表 */
    private final Map<String, IModificationComponent> components;

    /** 最大安装数量 */
    private final int maxInstallCount;

    /** 安装所需的改造芯片数量（生存模式消耗） */
    private final int chipCost;

    /** 安装所需的额外物品门槛（生存模式消耗） */
    private final List<TemplateRequirement> requirements;

    /** 是否需要 AxiomCore */
    private final boolean requiresAxiomCore;

    /** 所需 mod 列表 */
    private final Set<String> requiredMods;

    /** 图标物品（用于GUI显示） */
    @Nullable
    private final ResourceLocation iconItem;

    /** 身体协议元数据：路线、资源、压力调节和信号合同。 */
    private final ModificationBodyProfile bodyProfile;

    /** 协同标签（如 kinetic/multihit），用于激活协同规则。 */
    private final Set<String> tags;

    /** 安装后提升的目标槽位容量（如六臂把手部容量 +4）。 */
    private final Map<SlotType, Integer> expandsSlots;

    /**
     * 数据驱动的行为规则（{@code rules} 数组）。这是"加一个改造 = 写数据"的载体：
     * 同样的行为在这套语言之前必须写一个 {@code OrganBehavior} / {@code BodyEventOrgan} 的 Java 类。
     */
    private final List<com.arsenalgraft.rule.BodyRule> rules;

    /** 等级化规格(顶层 {@code levelable});缺省不可升级。 */
    private final LevelableSpec levelable;

    // ==================== 构造函数 ====================

    private ModificationTemplate(Builder builder) {
        this.id = builder.id;
        this.displayName = builder.displayName;
        this.description = Collections.unmodifiableList(new ArrayList<>(builder.description));
        this.slotType = builder.slotType;
        this.components = Collections.unmodifiableMap(new HashMap<>(builder.components));
        this.maxInstallCount = builder.maxInstallCount;
        this.chipCost = builder.chipCost;
        this.requirements = List.copyOf(builder.requirements);
        this.requiresAxiomCore = builder.requiresAxiomCore;
        this.requiredMods = Collections.unmodifiableSet(new LinkedHashSet<>(builder.requiredMods));
        this.iconItem = builder.iconItem;
        this.bodyProfile = builder.bodyProfile;
        this.tags = Collections.unmodifiableSet(new LinkedHashSet<>(builder.tags));
        this.expandsSlots = Collections.unmodifiableMap(new EnumMap<>(builder.expandsSlots));
        this.rules = List.copyOf(builder.rules);
        this.levelable = builder.levelable;
    }

    // ==================== Getter ====================

    @Nonnull
    public ResourceLocation getId() {
        return id;
    }

    @Nonnull
    public Component getDisplayName() {
        return displayName;
    }

    @Nonnull
    public List<Component> getDescription() {
        return description;
    }

    @Nonnull
    public SlotType getSlotType() {
        return slotType;
    }

    @Nonnull
    public Map<String, IModificationComponent> getComponents() {
        return components;
    }

    @Nullable
    public IModificationComponent getComponent(String type) {
        return components.get(type);
    }

    public int getMaxInstallCount() {
        return maxInstallCount;
    }

    /** 安装所需的改造芯片数量（生存模式消耗），最小为 0。 */
    public int getChipCost() {
        return chipCost;
    }

    /** 安装所需的额外物品门槛（生存模式消耗）。 */
    @Nonnull
    public List<TemplateRequirement> getRequirements() {
        return requirements;
    }

    public boolean requiresAxiomCore() {
        return requiresAxiomCore;
    }

    @Nonnull
    public Set<String> getRequiredMods() {
        return requiredMods;
    }

    public boolean hasRequiredMods() {
        for (String modId : requiredMods) {
            if (!com.arsenalgraft.ArsenalGraft.isModLoaded(modId)) {
                return false;
            }
        }
        return true;
    }

    @Nullable
    public ResourceLocation getIconItem() {
        return iconItem;
    }

    @Nonnull
    public ModificationBodyProfile getBodyProfile() {
        return bodyProfile;
    }

    /** 协同标签集合（可能为空）。 */
    @Nonnull
    public Set<String> getTags() {
        return tags;
    }

    /** 安装后提升的目标槽位容量（可能为空）。 */
    @Nonnull
    public Map<SlotType, Integer> getExpandsSlots() {
        return expandsSlots;
    }

    /** 数据驱动的行为规则（可能为空）。 */
    @Nonnull
    public List<com.arsenalgraft.rule.BodyRule> getRules() {
        return rules;
    }

    /** 等级化规格;模板未配置时返回 {@link LevelableSpec#NONE}(不可升级)。 */
    @Nonnull
    public LevelableSpec getLevelable() {
        return levelable;
    }

    // ==================== Builder ====================

    public static Builder builder(ResourceLocation id) {
        return new Builder(id);
    }

    public static class Builder {
        private final ResourceLocation id;
        private Component displayName;
        private final List<Component> description = new ArrayList<>();
        private SlotType slotType = SlotType.UNIVERSAL;
        private final Map<String, IModificationComponent> components = new HashMap<>();
        private int maxInstallCount = 1;
        private int chipCost = 1;
        private final List<TemplateRequirement> requirements = new ArrayList<>();
        private boolean requiresAxiomCore = false;
        private final Set<String> requiredMods = new LinkedHashSet<>();
        private ResourceLocation iconItem;
        private ModificationBodyProfile bodyProfile = ModificationBodyProfile.EMPTY;
        private final Set<String> tags = new LinkedHashSet<>();
        private final EnumMap<SlotType, Integer> expandsSlots = new EnumMap<>(SlotType.class);
        private final List<com.arsenalgraft.rule.BodyRule> rules = new ArrayList<>();
        private LevelableSpec levelable = LevelableSpec.NONE;

        public Builder(ResourceLocation id) {
            this.id = id;
            this.displayName = Component.literal(id.getPath());
        }

        public Builder displayName(Component displayName) {
            this.displayName = displayName;
            return this;
        }

        public Builder displayName(String displayName) {
            this.displayName = Component.literal(displayName);
            return this;
        }

        /** 以翻译 key 设置显示名（显式语言文件引用，不会被当字面量处理）。 */
        public Builder displayNameKey(String key) {
            this.displayName = Component.translatable(key);
            return this;
        }

        public Builder description(Component... lines) {
            description.addAll(Arrays.asList(lines));
            return this;
        }

        public Builder description(String line) {
            description.add(Component.literal(line));
            return this;
        }

        public Builder slotType(SlotType slotType) {
            this.slotType = slotType;
            return this;
        }

        public Builder component(String type, IModificationComponent component) {
            this.components.put(type, component);
            return this;
        }

        public Builder maxInstallCount(int count) {
            this.maxInstallCount = Math.max(1, count);
            return this;
        }

        /** 安装所需的改造芯片数量（生存模式消耗）；0 表示免费。 */
        public Builder chipCost(int count) {
            this.chipCost = Math.max(0, count);
            return this;
        }

        public Builder requirement(TemplateRequirement requirement) {
            if (requirement != null) {
                this.requirements.add(requirement);
            }
            return this;
        }

        public Builder requirements(Collection<TemplateRequirement> requirements) {
            for (TemplateRequirement requirement : requirements) {
                requirement(requirement);
            }
            return this;
        }

        public Builder unlimitedInstall() {
            this.maxInstallCount = Integer.MAX_VALUE;
            return this;
        }

        public Builder requiresAxiomCore() {
            this.requiresAxiomCore = true;
            this.requiredMods.add("axiomcore");
            return this;
        }

        public Builder requiresAxiomCore(boolean requires) {
            this.requiresAxiomCore = requires;
            if (requires) {
                this.requiredMods.add("axiomcore");
            } else {
                this.requiredMods.remove("axiomcore");
            }
            return this;
        }

        public Builder requiresMod(String modId) {
            if (modId != null && !modId.isBlank()) {
                this.requiredMods.add(modId);
                if ("axiomcore".equals(modId)) {
                    this.requiresAxiomCore = true;
                }
            }
            return this;
        }

        public Builder requiresMods(Collection<String> modIds) {
            for (String modId : modIds) {
                requiresMod(modId);
            }
            return this;
        }

        /**
         * 添加组件（使用组件的类型ID作为键）
         */
        public Builder addComponent(IModificationComponent component) {
            this.components.put(component.getComponentType(), component);
            return this;
        }

        /** 数据驱动的行为规则（{@code rules} 数组的解析结果）。 */
        public Builder levelable(LevelableSpec levelable) {
            this.levelable = levelable != null ? levelable : LevelableSpec.NONE;
            return this;
        }

        public Builder rules(Collection<com.arsenalgraft.rule.BodyRule> rules) {
            this.rules.clear();
            if (rules != null) {
                this.rules.addAll(rules);
            }
            return this;
        }

        public Builder iconItem(ResourceLocation item) {
            this.iconItem = item;
            return this;
        }

        public Builder bodyProfile(ModificationBodyProfile bodyProfile) {
            this.bodyProfile = bodyProfile != null ? bodyProfile : ModificationBodyProfile.EMPTY;
            return this;
        }

        public Builder tag(String tag) {
            if (tag != null && !tag.isBlank()) {
                this.tags.add(tag);
            }
            return this;
        }

        public Builder tags(Collection<String> tags) {
            for (String tag : tags) {
                tag(tag);
            }
            return this;
        }

        public Builder expandsSlot(SlotType slot, int amount) {
            if (slot != null && amount > 0) {
                this.expandsSlots.merge(slot, amount, Integer::sum);
            }
            return this;
        }

        public Builder expandsSlotAll(Map<SlotType, Integer> slots) {
            for (var entry : slots.entrySet()) {
                expandsSlot(entry.getKey(), entry.getValue());
            }
            return this;
        }

        public ModificationTemplate build() {
            return new ModificationTemplate(this);
        }
    }

    @Override
    public String toString() {
        return String.format("ModificationTemplate{id=%s, slot=%s, components=%d}",
                id, slotType, components.size());
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        ModificationTemplate that = (ModificationTemplate) o;
        return Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}
