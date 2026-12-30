package com.arsenalgraft.component.impl;

import com.arsenalgraft.component.BaseComponent;
import com.arsenalgraft.component.IModificationComponent;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * AttributeComponent - 属性修改组件
 *
 * 为玩家提供属性加成，支持不同的操作类型
 */
public class AttributeComponent extends BaseComponent {

    public static final String TYPE = "attribute";

    private static final java.util.Set<String> PLAYER_SCOPED_ATTRIBUTES = java.util.Set.of(
            "block_interaction_range",
            "entity_interaction_range",
            "block_break_speed",
            "submerged_mining_speed",
            "mining_efficiency",
            "sweeping_damage_ratio",
            "sneaking_speed"
    );

    private record StaleModifier(int index, ResourceLocation attributeId) {}

    /**
     * 属性修改条目
     */
    public record ModifierEntry(
            ResourceLocation attributeId,
            double amount,
            AttributeModifier.Operation operation
    ) {
        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("attribute", attributeId.toString());
            tag.putDouble("amount", amount);
            tag.putString("operation", operation.name());
            return tag;
        }

        public static ModifierEntry load(CompoundTag tag) {
            return new ModifierEntry(
                    canonicalAttributeId(ResourceLocation.parse(tag.getString("attribute"))),
                    tag.getDouble("amount"),
                    parseSavedOperation(tag.getString("operation"))
            );
        }
    }

    private final List<ModifierEntry> modifiers = new ArrayList<>();
    private final List<StaleModifier> staleModifiers = new ArrayList<>();
    private UUID modifierId = UUID.randomUUID();
    private boolean scaleWithLevel = false;
    private double appliedLevelScale = 1.0D;

    public AttributeComponent() {
    }

    @Override
    @Nonnull
    public String getComponentType() {
        return TYPE;
    }

    /**
     * 添加属性修改器（默认加法操作）
     */
    public AttributeComponent addModifier(ResourceLocation attributeId, double amount) {
        return addModifier(attributeId, amount, AttributeModifier.Operation.ADD_VALUE);
    }

    /**
     * 添加属性修改器（指定操作类型）
     */
    public AttributeComponent addModifier(ResourceLocation attributeId, double amount, AttributeModifier.Operation operation) {
        modifiers.add(new ModifierEntry(canonicalAttributeId(attributeId), amount, operation));
        return this;
    }

    public static ResourceLocation canonicalAttributeId(ResourceLocation attributeId) {
        // 1.21.1 的注册表键区分 minecraft:player.* 与 minecraft:generic.*，数据包惯用简写需按真实前缀规范化。
        if ("minecraft".equals(attributeId.getNamespace()) && !attributeId.getPath().contains(".")) {
            String path = attributeId.getPath();
            String prefix = PLAYER_SCOPED_ATTRIBUTES.contains(path) ? "player." : "generic.";
            return ResourceLocation.withDefaultNamespace(prefix + path);
        }
        return attributeId;
    }

    private static AttributeModifier.Operation parseSavedOperation(String operation) {
        return switch (operation.toUpperCase(java.util.Locale.ROOT)) {
            case "ADDITION", "ADD_VALUE" -> AttributeModifier.Operation.ADD_VALUE;
            case "MULTIPLY_BASE", "ADD_MULTIPLIED_BASE" -> AttributeModifier.Operation.ADD_MULTIPLIED_BASE;
            case "MULTIPLY_TOTAL", "ADD_MULTIPLIED_TOTAL" -> AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL;
            default -> AttributeModifier.Operation.ADD_VALUE;
        };
    }

    public boolean scalesWithLevel() {
        return scaleWithLevel;
    }

    public void setScaleWithLevel(boolean scaleWithLevel) {
        this.scaleWithLevel = scaleWithLevel;
    }

    /** 模板权威对账：同步 scaleWithLevel 并以当前模板列表为准，旧条目记录进 staleModifiers 以在刷新时清理。 */
    public void applyTemplateScaling(@Nonnull AttributeComponent templateComponent) {
        this.scaleWithLevel = templateComponent.scaleWithLevel;
        List<ModifierEntry> canonicalTemplate = new ArrayList<>(templateComponent.modifiers.size());
        for (ModifierEntry tplEntry : templateComponent.modifiers) {
            canonicalTemplate.add(new ModifierEntry(
                    canonicalAttributeId(tplEntry.attributeId()),
                    tplEntry.amount(),
                    tplEntry.operation()));
        }
        boolean identical = modifiers.size() == canonicalTemplate.size();
        if (identical) {
            for (int i = 0; i < modifiers.size(); i++) {
                ModifierEntry current = modifiers.get(i);
                ModifierEntry target = canonicalTemplate.get(i);
                if (!canonicalAttributeId(current.attributeId()).equals(target.attributeId())
                        || Math.abs(current.amount() - target.amount()) > 1e-9D
                        || current.operation() != target.operation()) {
                    identical = false;
                    break;
                }
            }
        }
        if (identical) {
            return;
        }
        for (int i = 0; i < modifiers.size(); i++) {
            staleModifiers.add(new StaleModifier(i, canonicalAttributeId(modifiers.get(i).attributeId())));
        }
        modifiers.clear();
        modifiers.addAll(canonicalTemplate);
    }

    public int staleModifierCount() {
        return staleModifiers.size();
    }

    /** 仅刷新属性修饰符差异并保持生命比例（供旧存档登录热补齐调用，不触发其他组件副作用）。 */
    public void refreshModifiers(@Nonnull Player player, double levelScale) {
        if (!active) return;
        float maximum = player.getMaxHealth(), health = player.getHealth();
        appliedLevelScale = scaleWithLevel && Double.isFinite(levelScale) && levelScale > 0.0D ? levelScale : 1.0D;
        applyModifiers(player, appliedLevelScale);
        com.arsenalgraft.combat.CombatSurvivalScaling.preserveHealthRatio(player, maximum, health);
    }

    public double appliedLevelScale() {
        return appliedLevelScale;
    }

    // ==================== 便捷方法 ====================

    public AttributeComponent maxHealth(double amount) {
        return addModifier(ResourceLocation.withDefaultNamespace("max_health"), amount);
    }

    public AttributeComponent attackDamage(double amount) {
        return addModifier(ResourceLocation.withDefaultNamespace("attack_damage"), amount);
    }

    public AttributeComponent movementSpeed(double amount) {
        return addModifier(ResourceLocation.withDefaultNamespace("movement_speed"), amount);
    }

    public AttributeComponent armor(double amount) {
        return addModifier(ResourceLocation.withDefaultNamespace("armor"), amount);
    }

    /**
     * 百分比增加移动速度
     */
    public AttributeComponent movementSpeedPercent(double percent) {
        return addModifier(
                ResourceLocation.withDefaultNamespace("movement_speed"),
                percent,
                AttributeModifier.Operation.ADD_MULTIPLIED_BASE
        );
    }

    /**
     * 百分比增加攻击力
     */
    public AttributeComponent attackDamagePercent(double percent) {
        return addModifier(
                ResourceLocation.withDefaultNamespace("attack_damage"),
                percent,
                AttributeModifier.Operation.ADD_MULTIPLIED_BASE
        );
    }

    // ==================== 生命周期 ====================

    @Override
    public void onInstall(@Nonnull Player player) {
        float maximum = player.getMaxHealth(), health = player.getHealth();
        applyModifiers(player, appliedLevelScale);
        com.arsenalgraft.combat.CombatSurvivalScaling.preserveHealthRatio(player, maximum, health);
    }

    public void applyScaled(@Nonnull Player player, double levelScale) {
        double safeScale = Double.isFinite(levelScale) && levelScale > 0.0D ? levelScale : 1.0D;
        float maximum = player.getMaxHealth(), health = player.getHealth();
        removeModifiers(player);
        appliedLevelScale = scaleWithLevel ? safeScale : 1.0D;
        applyModifiers(player, appliedLevelScale);
        com.arsenalgraft.combat.CombatSurvivalScaling.preserveHealthRatio(player, maximum, health);
    }

    @Override
    public void onUninstall(@Nonnull Player player) {
        float maximum = player.getMaxHealth(), health = player.getHealth();
        removeModifiers(player);
        com.arsenalgraft.combat.CombatSurvivalScaling.preserveHealthRatio(player, maximum, health);
    }

    public ResourceLocation modifierIdFor(int index, ResourceLocation attributeId) {
        return ResourceLocation.fromNamespaceAndPath("arsenalgraft",
                "mod_" + modifierId.toString().replace("-", "") + "_" + index + "_" + attributeId.getPath());
    }

    public ResourceLocation legacyModifierIdFor(int index, ResourceLocation attributeId) {
        return ResourceLocation.fromNamespaceAndPath("arsenalgraft",
                "mod_" + modifierId.toString().substring(0, 8) + "_" + index + "_" + attributeId.getPath());
    }

    private void removeStaleModifiers(@Nonnull Player player) {
        if (staleModifiers.isEmpty()) return;
        for (StaleModifier stale : staleModifiers) {
            Holder<Attribute> attrHolder = BuiltInRegistries.ATTRIBUTE.getHolder(stale.attributeId()).orElse(null);
            if (attrHolder == null) continue;
            AttributeInstance instance = player.getAttribute(attrHolder);
            if (instance == null) continue;
            instance.removeModifier(legacyModifierIdFor(stale.index(), stale.attributeId()));
            instance.removeModifier(modifierIdFor(stale.index(), stale.attributeId()));
        }
        staleModifiers.clear();
    }

    private void applyModifiers(@Nonnull Player player, double levelScale) {
        removeStaleModifiers(player);
        double scale = scaleWithLevel && Double.isFinite(levelScale) && levelScale > 0.0D ? levelScale : 1.0D;
        for (int i = 0; i < modifiers.size(); i++) {
            ModifierEntry entry = modifiers.get(i);

            Holder<Attribute> attrHolder = BuiltInRegistries.ATTRIBUTE.getHolder(entry.attributeId()).orElse(null);
            if (attrHolder == null) continue;

            AttributeInstance instance = player.getAttribute(attrHolder);
            if (instance == null) continue;

            // 先清理旧版 8 位短 UUID 修饰符，防止升级到全 128 位 UUID 时双倍叠加。
            instance.removeModifier(legacyModifierIdFor(i, entry.attributeId()));

            ResourceLocation modId = modifierIdFor(i, entry.attributeId());

            AttributeModifier modifier = new AttributeModifier(
                    modId,
                    entry.amount() * scale,
                    entry.operation()
            );

            AttributeModifier existing = instance.getModifier(modId);
            if (existing == null) {
                instance.addPermanentModifier(modifier);
            } else if (Math.abs(existing.amount() - modifier.amount()) > 1e-9D
                    || existing.operation() != modifier.operation()) {
                instance.removeModifier(modId);
                instance.addPermanentModifier(modifier);
            }
        }
    }

    private void removeModifiers(@Nonnull Player player) {
        removeStaleModifiers(player);
        for (int i = 0; i < modifiers.size(); i++) {
            ModifierEntry entry = modifiers.get(i);

            Holder<Attribute> attrHolder = BuiltInRegistries.ATTRIBUTE.getHolder(entry.attributeId()).orElse(null);
            if (attrHolder == null) continue;

            AttributeInstance instance = player.getAttribute(attrHolder);
            if (instance == null) continue;

            instance.removeModifier(legacyModifierIdFor(i, entry.attributeId()));
            instance.removeModifier(modifierIdFor(i, entry.attributeId()));
        }
    }

    // ==================== NBT 序列化 ====================

    @Override
    protected void saveAdditional(@Nonnull HolderLookup.Provider provider, @Nonnull CompoundTag tag) {
        tag.putUUID("ModifierId", modifierId);
        tag.putBoolean("ScaleWithLevel", scaleWithLevel);
        tag.putDouble("AppliedLevelScale", appliedLevelScale);

        ListTag modifiersList = new ListTag();
        for (ModifierEntry entry : modifiers) {
            modifiersList.add(entry.save());
        }
        tag.put("Modifiers", modifiersList);
    }

    @Override
    protected void loadAdditional(@Nonnull HolderLookup.Provider provider, @Nonnull CompoundTag tag) {
        if (tag.hasUUID("ModifierId")) {
            modifierId = tag.getUUID("ModifierId");
        }
        scaleWithLevel = tag.getBoolean("ScaleWithLevel");
        appliedLevelScale = tag.contains("AppliedLevelScale") ? Math.max(0.1D, tag.getDouble("AppliedLevelScale")) : 1.0D;

        modifiers.clear();
        if (tag.contains("Modifiers", Tag.TAG_LIST)) {
            ListTag modifiersList = tag.getList("Modifiers", Tag.TAG_COMPOUND);
            for (int i = 0; i < modifiersList.size(); i++) {
                modifiers.add(ModifierEntry.load(modifiersList.getCompound(i)));
            }
        }
    }

    @Override
    @Nullable
    public IModificationComponent copy() {
        AttributeComponent copy = new AttributeComponent();
        copy.active = this.active;
        copy.modifierId = UUID.randomUUID();
        copy.scaleWithLevel = this.scaleWithLevel;
        copy.appliedLevelScale = this.appliedLevelScale;
        copy.modifiers.addAll(this.modifiers);
        return copy;
    }

    public List<ModifierEntry> getModifiers() {
        return modifiers;
    }
}
