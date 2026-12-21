package com.arsenalgraft.rule;

import com.arsenalgraft.ArsenalGraft;
import com.google.gson.JsonObject;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

import javax.annotation.Nonnull;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 内置规则效果注册入口，并负责身体属性、护盾吸收与生命恢复类效果。
 *
 * <p>按“事件 → 信号 → 身体 → 伤害 → 战斗 → 魔力”的固定顺序分块注册，便于排查与审计。</p>
 */
final class BuiltinEffects {

    private static final AtomicInteger MODIFIER_SEQUENCE = new AtomicInteger();

    private BuiltinEffects() {
    }

    static void register() {
        BuiltinSignalEffects.registerEventEffects();
        BuiltinSignalEffects.registerSignalEffects();
        registerBodyEffects();
        BuiltinDamageEffects.registerDamageEffects();
        BuiltinSignalEffects.registerCombatEffects();
        BuiltinManaEffects.registerManaEffects();
    }

    private static void registerBodyEffects() {
        RuleRegistries.registerEffect("attribute", (arg, frame) -> {
            JsonObject json = RuleParser.expectObject(arg, frame);
            String rawId = RuleParser.getString(json, "id", frame);
            ResourceLocation attributeId = ResourceLocation.tryParse(rawId);
            if (attributeId == null) {
                throw frame.fail("属性 id 不合法: '" + rawId + "'");
            }
            attributeId = com.arsenalgraft.component.impl.AttributeComponent.canonicalAttributeId(attributeId);
            RuleValue amount = RuleParser.requireValue(json, "amount", frame);
            AttributeModifier.Operation operation = parseOperation(json, frame);
            int durationTicks = json.has("durationTicks")
                    ? Math.max(0, json.get("durationTicks").getAsInt())
                    : 0;
            ResourceLocation modifierId = ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID,
                    "rule_" + attributeId.getPath() + "_" + MODIFIER_SEQUENCE.getAndIncrement());

            ResourceLocation finalAttributeId = attributeId;
            return context -> {
                LivingEntity entity = context.entity();
                if (entity == null) {
                    return;
                }
                boolean maxHealth = finalAttributeId.getPath().endsWith("max_health");
                float oldMax = maxHealth ? entity.getMaxHealth() : 0.0F;
                float oldHealth = maxHealth ? entity.getHealth() : 0.0F;
                RuleAttributeState.apply(entity, finalAttributeId, modifierId,
                        amount.eval(context), operation,
                        context.body().gameTime(), durationTicks);
                if (maxHealth) com.arsenalgraft.combat.CombatSurvivalScaling.preserveHealthRatio(entity, oldMax, oldHealth);
            };
        });

        RuleRegistries.registerEffect("heal", (arg, frame) -> {
            RuleValue amount = RuleParser.parseValue(arg, frame);
            boolean fixedAmount = arg.isJsonPrimitive() && arg.getAsJsonPrimitive().isNumber();
            return context -> {
                LivingEntity entity = context.entity();
                if (entity == null) {
                    return;
                }
                float healed = (float) amount.eval(context);
                if (fixedAmount) healed *= com.arsenalgraft.rift.conquest.WorldPartBenefits.fixedHealing(entity);
                if (healed > 0.0F && entity.getHealth() < entity.getMaxHealth()) {
                    entity.heal(healed);
                }
            };
        });

        RuleRegistries.registerEffect("grant_absorption", (arg, frame) -> {
            RuleValue amount = RuleParser.parseValue(arg, frame);
            return context -> {
                LivingEntity entity = context.entity();
                if (entity == null) {
                    return;
                }
                float shield = (float) Math.max(0.0D, Math.min(200.0D, amount.eval(context)));
                if (shield <= 0.0F) {
                    return;
                }
                entity.setAbsorptionAmount(Math.max(entity.getAbsorptionAmount(), shield));
                if (entity.level() instanceof ServerLevel serverLevel) {
                    serverLevel.sendParticles(ParticleTypes.END_ROD,
                            entity.getX(), entity.getY() + 1.0D, entity.getZ(),
                            16, 0.5D, 0.6D, 0.5D, 0.05D);
                    serverLevel.playSound(null, entity.getX(), entity.getY(), entity.getZ(),
                            SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.9F, 1.2F);
                }
            };
        });

        RuleRegistries.registerEffect("spend_health", (arg, frame) -> {
            RuleValue cost = RuleParser.parseValue(arg, frame);
            return context -> {
                LivingEntity entity = context.entity();
                if (entity == null) {
                    return;
                }
                float spent = (float) Math.max(0.0D, cost.eval(context));
                if (spent > 0.0F && entity.getHealth() > spent + 2.0F) {
                    entity.setHealth(entity.getHealth() - spent);
                }
            };
        });
    }

    private static AttributeModifier.Operation parseOperation(@Nonnull JsonObject json,
                                                              @Nonnull RuleParseException.Frame frame) {
        if (!json.has("operation")) {
            return AttributeModifier.Operation.ADD_VALUE;
        }
        String raw = RuleParser.getString(json, "operation", frame);
        return switch (raw.toUpperCase(Locale.ROOT)) {
            case "ADDITION", "ADD_VALUE" -> AttributeModifier.Operation.ADD_VALUE;
            case "MULTIPLY_BASE", "ADD_MULTIPLIED_BASE" -> AttributeModifier.Operation.ADD_MULTIPLIED_BASE;
            case "MULTIPLY_TOTAL", "ADD_MULTIPLIED_TOTAL" -> AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL;
            default -> throw frame.fail("未知属性操作 '" + raw
                    + "',可用: add_value / add_multiplied_base / add_multiplied_total");
        };
    }
}
