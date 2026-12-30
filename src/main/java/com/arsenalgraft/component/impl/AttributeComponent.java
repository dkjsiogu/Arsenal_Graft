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
        // 1.21.1 的注册表键是 minecraft:generic.xxx;数据包惯用简写 minecraft:max_health。
        // 这里把无命名空间的路径补成 vanilla 真实注册表键(与实体 NBT attributes 一致)。
        if ("minecraft".equals(attributeId.getNamespace()) && !attributeId.getPath().contains(".")) {
            return ResourceLocation.withDefaultNamespace("generic." + attributeId.getPath());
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

    /** 按当前模板原型同步 scaleWithLevel 声明，避免旧存档反序列化后丢失属性成长标记。 */
    public void applyTemplateScaling(@Nonnull AttributeComponent templateComponent) {
        this.scaleWithLevel = templateComponent.scaleWithLevel;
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

    private void applyModifiers(@Nonnull Player player, double levelScale) {
        double scale = scaleWithLevel && Double.isFinite(levelScale) && levelScale > 0.0D ? levelScale : 1.0D;
        for (int i = 0; i < modifiers.size(); i++) {
            ModifierEntry entry = modifiers.get(i);

            Holder<Attribute> attrHolder = BuiltInRegistries.ATTRIBUTE.getHolder(entry.attributeId()).orElse(null);
            if (attrHolder == null) continue;

            AttributeInstance instance = player.getAttribute(attrHolder);
            if (instance == null) continue;

            ResourceLocation modId = ResourceLocation.fromNamespaceAndPath("arsenalgraft",
                    "mod_" + modifierId.toString().substring(0, 8) + "_" + i + "_" + entry.attributeId().getPath());

            AttributeModifier modifier = new AttributeModifier(
                    modId,
                    entry.amount() * scale,
                    entry.operation()
            );

            if (!instance.hasModifier(modId)) {
                instance.addPermanentModifier(modifier);
            }
        }
    }

    private void removeModifiers(@Nonnull Player player) {
        for (int i = 0; i < modifiers.size(); i++) {
            ModifierEntry entry = modifiers.get(i);

            Holder<Attribute> attrHolder = BuiltInRegistries.ATTRIBUTE.getHolder(entry.attributeId()).orElse(null);
            if (attrHolder == null) continue;

            AttributeInstance instance = player.getAttribute(attrHolder);
            if (instance == null) continue;

            ResourceLocation modId = ResourceLocation.fromNamespaceAndPath("arsenalgraft",
                    "mod_" + modifierId.toString().substring(0, 8) + "_" + i + "_" + entry.attributeId().getPath());

            instance.removeModifier(modId);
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
