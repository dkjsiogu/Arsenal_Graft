package com.arsenalgraft.component;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.ArmConfig;
import com.arsenalgraft.api.CastingConduit;
import com.arsenalgraft.api.GripType;
import com.arsenalgraft.api.SlotFilter;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.component.impl.AttributeComponent;
import com.arsenalgraft.component.impl.AutoAttackComponent;
import com.arsenalgraft.component.impl.EffectComponent;
import com.arsenalgraft.component.impl.HeterograftComponent;
import com.arsenalgraft.component.impl.HexCoreComponent;
import com.arsenalgraft.component.impl.InventoryComponent;
import com.arsenalgraft.component.impl.MagicTargetingComponent;
import com.arsenalgraft.component.impl.RegenComponent;
import com.arsenalgraft.component.impl.SkillComponent;
import com.arsenalgraft.component.impl.VoidAspectComponent;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * 组件工厂 - 负责组件的创建和反序列化
 *
 * 注册新组件类型后，可以从NBT自动反序列化
 */
public class ComponentFactory {

    private static final ConcurrentMap<String, Supplier<? extends IModificationComponent>> REGISTRY = new ConcurrentHashMap<>();
    private static final ConcurrentMap<String, Function<JsonObject, ? extends IModificationComponent>> JSON_REGISTRY =
            new ConcurrentHashMap<>();

    static {
        // 注册内置组件类型
        register(InventoryComponent.TYPE, InventoryComponent::new, ComponentFactory::parseInventoryComponent);
        register(AttributeComponent.TYPE, AttributeComponent::new, ComponentFactory::parseAttributeComponent);
        register(EffectComponent.TYPE, EffectComponent::new, ComponentFactory::parseEffectComponent);
        register(SkillComponent.TYPE, SkillComponent::new, ComponentFactory::parseSkillComponent);
        register(AutoAttackComponent.TYPE, AutoAttackComponent::new, ComponentFactory::parseAutoAttackComponent);
        register(HeterograftComponent.TYPE, HeterograftComponent::new, ComponentFactory::parseHeterograftComponent);
        register(HexCoreComponent.TYPE, HexCoreComponent::new, ComponentFactory::parseHexCoreComponent);
        register(VoidAspectComponent.TYPE, VoidAspectComponent::new, ComponentFactory::parseVoidAspectComponent);
        register(MagicTargetingComponent.TYPE, MagicTargetingComponent::new, ComponentFactory::parseMagicTargetingComponent);
        register(RegenComponent.TYPE, RegenComponent::new, ComponentFactory::parseRegenComponent);
    }

    /**
     * 注册组件类型
     *
     * @param type 类型标识符
     * @param factory 工厂方法
     */
    public static <T extends IModificationComponent> void register(String type, Supplier<T> factory) {
        register(type, factory, json -> {
            T component = factory.get();
            component.deserializeFromJson(json);
            return component;
        });
    }

    /**
     * 注册支持 JSON 数据包配置的组件类型。
     */
    public static <T extends IModificationComponent> void register(String type, Supplier<T> factory,
                                                                   Function<JsonObject, T> jsonFactory) {
        Supplier<? extends IModificationComponent> previous = REGISTRY.put(type, factory);
        Function<JsonObject, ? extends IModificationComponent> previousJson = JSON_REGISTRY.put(type, jsonFactory);
        if (previous != null || previousJson != null) {
            ArsenalGraft.LOGGER.warn("组件类型 {} 已注册，将被覆盖", type);
        }
    }

    /**
     * 创建组件实例
     *
     * @param type 类型标识符
     * @return 新组件实例，如果类型未知则返回null
     */
    public static IModificationComponent create(String type) {
        Supplier<? extends IModificationComponent> factory = REGISTRY.get(type);
        if (factory == null) {
            ArsenalGraft.LOGGER.warn("未知组件类型: {}", type);
            return null;
        }
        return factory.get();
    }

    /**
     * 从数据包 JSON 创建并配置组件实例。
     */
    public static IModificationComponent createFromJson(String type, JsonObject json) {
        Function<JsonObject, ? extends IModificationComponent> factory = JSON_REGISTRY.get(type);
        if (factory == null) {
            ArsenalGraft.LOGGER.warn("未知组件类型: {}", type);
            return null;
        }
        IModificationComponent component = factory.apply(json);
        if (component == null) {
            ArsenalGraft.LOGGER.warn("组件类型 {} 的 JSON 工厂返回 null", type);
        }
        return component;
    }

    /**
     * 检查组件类型是否已注册
     */
    public static boolean isRegistered(String type) {
        return REGISTRY.containsKey(type);
    }

    /**
     * 获取所有已注册的组件类型
     */
    public static Iterable<String> getRegisteredTypes() {
        return List.copyOf(REGISTRY.keySet());
    }

    private static AttributeComponent parseAttributeComponent(JsonObject json) {
        AttributeComponent component = new AttributeComponent();
        if (json.has("attribute")) {
            ResourceLocation attrId = ResourceLocation.parse(json.get("attribute").getAsString());
            double amount = json.has("value") ? json.get("value").getAsDouble() : json.get("amount").getAsDouble();
            String operation = json.has("operation") ? json.get("operation").getAsString() : "ADDITION";
            component.addModifier(attrId, amount, parseAttributeOperation(operation));
        }
        if (json.has("modifiers")) {
            JsonObject modifiers = json.getAsJsonObject("modifiers");
            for (var entry : modifiers.entrySet()) {
                ResourceLocation attrId = ResourceLocation.parse(entry.getKey());
                JsonObject modData = entry.getValue().getAsJsonObject();
                double amount = modData.get("amount").getAsDouble();
                String operation = modData.has("operation") ? modData.get("operation").getAsString() : "ADDITION";
                component.addModifier(attrId, amount, parseAttributeOperation(operation));
            }
        }
        return component;
    }

    private static AttributeModifier.Operation parseAttributeOperation(String operation) {
        return switch (operation.toUpperCase(java.util.Locale.ROOT)) {
            case "MULTIPLY_BASE", "ADD_MULTIPLIED_BASE" -> AttributeModifier.Operation.ADD_MULTIPLIED_BASE;
            case "MULTIPLY_TOTAL", "ADD_MULTIPLIED_TOTAL" -> AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL;
            default -> AttributeModifier.Operation.ADD_VALUE;
        };
    }

    private static EffectComponent parseEffectComponent(JsonObject json) {
        EffectComponent component = new EffectComponent();
        if (json.has("effects")) {
            JsonArray effects = json.getAsJsonArray("effects");
            for (JsonElement element : effects) {
                JsonObject effectData = element.getAsJsonObject();
                ResourceLocation effectId = ResourceLocation.parse(effectData.get("effect").getAsString());
                int amplifier = effectData.has("amplifier") ? effectData.get("amplifier").getAsInt() : 0;
                boolean ambient = !effectData.has("ambient") || effectData.get("ambient").getAsBoolean();
                boolean visible = effectData.has("visible") && effectData.get("visible").getAsBoolean();
                component.addEffect(effectId, amplifier, ambient, visible);
            }
        }
        return component;
    }

    private static InventoryComponent parseInventoryComponent(JsonObject json) {
        int slots = json.has("slots") ? json.get("slots").getAsInt() : 9;
        SlotType slotType = SlotType.fromId(json.has("slotType") ? json.get("slotType").getAsString() : "INTERNAL");
        SlotFilter slotFilter = SlotFilter.fromId(json.has("slotFilter") ? json.get("slotFilter").getAsString() : "ANY");
        return new InventoryComponent(slots, slotType, slotFilter);
    }

    private static SkillComponent parseSkillComponent(JsonObject json) {
        SkillComponent component = new SkillComponent();
        if (json.has("skills")) {
            JsonArray skills = json.getAsJsonArray("skills");
            for (JsonElement element : skills) {
                JsonObject skillData = element.getAsJsonObject();
                ResourceLocation skillId = ResourceLocation.parse(skillData.get("skill").getAsString());
                int cooldown = skillData.has("cooldown") ? skillData.get("cooldown").getAsInt() : 0;
                component.addSkill(skillId, cooldown);
            }
        }
        return component;
    }

    private static RegenComponent parseRegenComponent(JsonObject json) {
        RegenComponent component = new RegenComponent();
        if (json.has("healPerPulse")) {
            component.healPerPulse(json.get("healPerPulse").getAsFloat());
        }
        if (json.has("intervalTicks")) {
            component.intervalTicks(json.get("intervalTicks").getAsInt());
        }
        return component;
    }

    private static AutoAttackComponent parseAutoAttackComponent(JsonObject json) {
        boolean multiWeaponEnabled = !json.has("multiWeaponEnabled") || json.get("multiWeaponEnabled").getAsBoolean();
        float minCooldownPercent = json.has("minCooldownPercent") ? json.get("minCooldownPercent").getAsFloat() : 0.9f;
        int maxTargetDistance = json.has("maxTargetDistance") ? json.get("maxTargetDistance").getAsInt() : 5;
        boolean auraEnabled = !json.has("auraEnabled") || json.get("auraEnabled").getAsBoolean();
        boolean targetPlayers = json.has("targetPlayers") && json.get("targetPlayers").getAsBoolean();
        boolean targetNeutralMobs = json.has("targetNeutralMobs") && json.get("targetNeutralMobs").getAsBoolean();
        int auraScanInterval = json.has("auraScanInterval") ? json.get("auraScanInterval").getAsInt() : 2;
        AutoAttackComponent.TargetMode targetMode = json.has("targetMode")
                ? AutoAttackComponent.TargetMode.fromId(json.get("targetMode").getAsString())
                : AutoAttackComponent.TargetMode.AOE;
        AutoAttackComponent.TriggerMode triggerMode = json.has("triggerMode")
                ? AutoAttackComponent.TriggerMode.fromId(json.get("triggerMode").getAsString())
                : AutoAttackComponent.TriggerMode.HOLD;
        return new AutoAttackComponent(multiWeaponEnabled, minCooldownPercent, maxTargetDistance)
                .setAuraEnabled(auraEnabled)
                .setTargetPlayers(targetPlayers)
                .setTargetNeutralMobs(targetNeutralMobs)                .setAuraScanInterval(auraScanInterval)
                .setTargetMode(targetMode)
                .setTriggerMode(triggerMode);
    }

    private static MagicTargetingComponent parseMagicTargetingComponent(JsonObject json) {
        MagicTargetingComponent component = new MagicTargetingComponent();
        if (json.has("enabled")) {
            component.setEnabled(json.get("enabled").getAsBoolean());
        }
        if (json.has("maxTargetDistance")) {
            component.setMaxTargetDistance(json.get("maxTargetDistance").getAsInt());
        }
        if (json.has("scanInterval")) {
            component.setScanInterval(json.get("scanInterval").getAsInt());
        }
        if (json.has("targetMode")) {
            component.setTargetMode(MagicTargetingComponent.TargetMode.fromId(json.get("targetMode").getAsString()));
        }
        if (json.has("targetPlayers")) {
            component.setTargetPlayers(json.get("targetPlayers").getAsBoolean());
        }
        if (json.has("targetNeutralMobs")) {
            component.setTargetNeutralMobs(json.get("targetNeutralMobs").getAsBoolean());
        }
        if (json.has("autoFaceTarget")) {
            component.setAutoFaceTarget(json.get("autoFaceTarget").getAsBoolean());
        }
        return component;
    }

    private static HeterograftComponent parseHeterograftComponent(JsonObject json) {
        if (json.has("preset")) {
            String preset = json.get("preset").getAsString();
            return switch (preset.toLowerCase(java.util.Locale.ROOT)) {
                case "six_arms" -> HeterograftComponent.createSixArms();
                case "combat" -> HeterograftComponent.createCombatArms();
                case "hybrid" -> HeterograftComponent.createHybridArms();
                default -> {
                    ArsenalGraft.LOGGER.warn("未知异质移植预设: {}, 使用默认配置", preset);
                    yield new HeterograftComponent();
                }
            };
        }
        if (json.has("arms")) {
            JsonArray armsArray = json.getAsJsonArray("arms");
            List<ArmConfig> configs = new ArrayList<>();
            for (JsonElement element : armsArray) {
                JsonObject armJson = element.getAsJsonObject();
                int slot = armJson.get("slot").getAsInt();
                GripType gripType = GripType.fromId(armJson.has("gripType")
                        ? armJson.get("gripType").getAsString()
                        : "WEAPON_ACTIVE");
                SlotFilter filter = SlotFilter.fromId(armJson.has("itemFilter")
                        ? armJson.get("itemFilter").getAsString()
                        : "ANY");
                configs.add(new ArmConfig(slot, gripType, filter));
            }
            return json.has("slots")
                    ? new HeterograftComponent(json.get("slots").getAsInt(), configs)
                    : new HeterograftComponent(configs);
        }
        return new HeterograftComponent(json.has("slots") ? json.get("slots").getAsInt() : 4);
    }

    private static HexCoreComponent parseHexCoreComponent(JsonObject json) {
        if (json.has("preset")) {
            String preset = json.get("preset").getAsString();
            return switch (preset.toLowerCase(java.util.Locale.ROOT)) {
                case "echo_chamber" -> HexCoreComponent.createEchoChamber();
                case "prismatic_eye" -> HexCoreComponent.createPrismaticEye();
                case "neural_link" -> HexCoreComponent.createNeuralLink();
                case "arcane_hand" -> HexCoreComponent.createArcaneHand();
                default -> {
                    ArsenalGraft.LOGGER.warn("未知咒核预设: {}, 使用默认配置", preset);
                    yield new HexCoreComponent();
                }
            };
        }
        CastingConduit.ConduitLocation location = CastingConduit.ConduitLocation.HAND;
        if (json.has("location")) {
            String locationStr = json.get("location").getAsString();
            for (CastingConduit.ConduitLocation loc : CastingConduit.ConduitLocation.values()) {
                if (loc.getId().equalsIgnoreCase(locationStr) || loc.name().equalsIgnoreCase(locationStr)) {
                    location = loc;
                    break;
                }
            }
        }
        int maxConcurrentCasts = json.has("maxConcurrentCasts") ? json.get("maxConcurrentCasts").getAsInt() : 1;
        HexCoreComponent component = new HexCoreComponent(location, maxConcurrentCasts);
        if (json.has("cooldownModifier")) {
            component.setCooldownModifier(json.get("cooldownModifier").getAsFloat());
        }
        if (json.has("chantingSpeedModifier")) {
            component.setChantingSpeedModifier(json.get("chantingSpeedModifier").getAsFloat());
        }
        if (json.has("manaModifier")) {
            component.setManaModifier(json.get("manaModifier").getAsFloat());
        }
        if (json.has("spellLevelBonus")) {
            component.setSpellLevelBonus(json.get("spellLevelBonus").getAsInt());
        }
        return component;
    }

    private static VoidAspectComponent parseVoidAspectComponent(JsonObject json) {
        VoidAspectComponent component = new VoidAspectComponent()
                .setMaxConcurrentCasts(json.has("maxConcurrentCasts") ? json.get("maxConcurrentCasts").getAsInt() : 1);
        if (json.has("cooldownModifier")) {
            component.setCooldownModifier(json.get("cooldownModifier").getAsFloat());
        }
        if (json.has("chantingSpeedModifier")) {
            component.setChantingSpeedModifier(json.get("chantingSpeedModifier").getAsFloat());
        }
        if (json.has("manaModifier")) {
            component.setManaModifier(json.get("manaModifier").getAsFloat());
        }
        return component;
    }
}
