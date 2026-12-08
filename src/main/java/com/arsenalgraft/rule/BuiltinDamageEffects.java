package com.arsenalgraft.rule;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.combat.ArsenalDamageTypes;
import com.arsenalgraft.combat.RuleDamageDealer;
import com.google.gson.JsonObject;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;

/**
 * 伤害倍率、穿甲转伤、附带药水、信号引爆与范围溅射等伤害期内置效果。
 *
 * <p>所有二次伤害都通过 {@link RuleDamageDealer} 派发，受规则键重入保护。</p>
 */
final class BuiltinDamageEffects {

    private BuiltinDamageEffects() {
    }

    static void registerDamageEffects() {
        RuleRegistries.registerEffect("scale_damage", (arg, frame) -> {
            RuleValue factor = RuleParser.parseValue(arg, frame);
            return context -> {
                RuleDamage damage = context.damage();
                if (damage != null) {
                    damage.setAmount((float) (damage.amount() * factor.eval(context)));
                }
            };
        });

        RuleRegistries.registerEffect("set_damage", (arg, frame) -> {
            RuleValue amount = RuleParser.parseValue(arg, frame);
            return context -> {
                RuleDamage damage = context.damage();
                if (damage != null) {
                    damage.setAmount((float) amount.eval(context));
                }
            };
        });

        RuleRegistries.registerEffect("damage", (arg, frame) -> {
            JsonObject json = RuleParser.expectObject(arg, frame);
            ResourceKey<DamageType> type = parseDamageType(RuleParser.getString(json, "type", frame), frame);
            RuleValue amount = RuleParser.requireValue(json, "amount", frame);
            DamageTarget target = DamageTarget.parse(json, frame);
            return context -> {
                RuleDamage damage = context.damage();
                if (damage == null) {
                    return;
                }
                LivingEntity victim = target.resolve(damage);
                if (victim != null) {
                    RuleDamageDealer.deal(context.entity(), victim, type,
                            (float) amount.eval(context), context.currentDamageRuleKey());
                }
            };
        });

        RuleRegistries.registerEffect("armor_pierce", (arg, frame) -> {
            RuleValue fraction = RuleParser.parseValue(arg, frame);
            return context -> {
                RuleDamage damage = context.damage();
                if (damage == null) {
                    return;
                }
                double ratio = Math.max(0.0D, Math.min(1.0D, fraction.eval(context)));
                float pierced = (float) (damage.amount() * ratio);
                if (pierced <= 0.0F) {
                    return;
                }
                damage.setAmount(damage.amount() - pierced);
                RuleDamageDealer.deal(damage.attacker(), damage.victim(),
                        ArsenalDamageTypes.PIERCE, pierced, context.currentDamageRuleKey());
            };
        });

        RuleRegistries.registerEffect("apply_effect", (arg, frame) -> {
            JsonObject json = RuleParser.expectObject(arg, frame);
            String rawEffect = RuleParser.getString(json, "effect", frame);
            ResourceLocation effectId = ResourceLocation.tryParse(rawEffect);
            if (effectId == null) {
                throw frame.fail("药水效果 id 不合法: '" + rawEffect + "'");
            }
            RuleValue duration = RuleParser.requireValue(json, "durationTicks", frame);
            RuleValue amplifier = RuleParser.requireValue(json, "amplifier", frame);
            DamageTarget target = DamageTarget.parse(json, frame);
            boolean ambient = json.has("ambient") && json.get("ambient").getAsBoolean();
            boolean visible = !json.has("visible") || json.get("visible").getAsBoolean();
            return context -> {
                RuleDamage damage = context.damage();
                if (damage == null) {
                    return;
                }
                LivingEntity victim = target.resolve(damage);
                if (victim == null) {
                    return;
                }
                int ticks = Math.max(1, (int) Math.round(duration.eval(context)));
                int level = Math.max(0, Math.min(255, (int) Math.round(amplifier.eval(context))));
                BuiltInRegistries.MOB_EFFECT.getOptional(effectId).ifPresent(effect -> {
                    Holder<MobEffect> holder = BuiltInRegistries.MOB_EFFECT.wrapAsHolder(effect);
                    victim.addEffect(new MobEffectInstance(holder, ticks, level, ambient, visible));
                });
            };
        });

        RuleRegistries.registerEffect("burst_signal", (arg, frame) -> {
            JsonObject json = RuleParser.expectObject(arg, frame);
            BodySignal signal = BuiltinValues.parseSignal(
                    RuleParser.getString(json, "signal", frame), frame);
            ResourceKey<DamageType> type = parseDamageType(RuleParser.getString(json, "type", frame), frame);
            RuleValue ratio = RuleParser.requireValue(json, "ratio", frame);
            DamageTarget target = DamageTarget.parse(json, frame);
            return context -> {
                RuleDamage damage = context.damage();
                if (damage == null) {
                    return;
                }
                double strength = context.signal(signal);
                if (!(strength > 0.0D)) {
                    return;
                }
                double factor = ratio.eval(context);
                if (!Double.isFinite(factor) || factor <= 0.0D) {
                    return;
                }
                LivingEntity victim = target.resolve(damage);
                if (victim == null) {
                    return;
                }
                RuleDamageDealer.deal(context.entity(), victim, type,
                        (float) (strength * factor), context.currentDamageRuleKey());
                BuiltinSignalEffects.consume(context.network(), signal, strength);
            };
        });

        RuleRegistries.registerEffect("damage_area", (arg, frame) -> {
            JsonObject json = RuleParser.expectObject(arg, frame);
            ResourceKey<DamageType> type = parseDamageType(RuleParser.getString(json, "type", frame), frame);
            RuleValue amount = RuleParser.requireValue(json, "amount", frame);
            RuleValue radius = RuleParser.requireValue(json, "radius", frame);
            AreaCenter center = AreaCenter.parse(json, frame);
            int maxTargets = json.has("max_targets")
                    ? Math.max(1, Math.min(32, json.get("max_targets").getAsInt()))
                    : 6;
            return context -> {
                RuleDamage damage = context.damage();
                if (damage == null) {
                    return;
                }
                LivingEntity centerEntity = center.resolve(damage);
                if (centerEntity == null) {
                    return;
                }
                double range = radius.eval(context);
                if (!Double.isFinite(range) || range <= 0.0D) {
                    return;
                }
                range = Math.min(16.0D, range);
                float dealt = (float) amount.eval(context);
                if (dealt <= 0.0F) {
                    return;
                }
                Entity attribution = context.entity();
                if (attribution == null) {
                    attribution = damage.attacker();
                }
                LivingEntity owner = context.entity();
                AABB box = centerEntity.getBoundingBox().inflate(range);
                List<LivingEntity> candidates = centerEntity.level().getEntitiesOfClass(
                        LivingEntity.class, box,
                        e -> e.isAlive() && e != centerEntity && e != owner);
                for (int i = 0; i < candidates.size() && i < maxTargets; i++) {
                    RuleDamageDealer.deal(attribution, candidates.get(i), type, dealt,
                            context.currentDamageRuleKey());
                }
            };
        });

        RuleRegistries.registerEffect("convert_damage", (arg, frame) -> {
            ResourceKey<DamageType> type = parseDamageType(RuleParser.expectString(arg, frame), frame);
            return context -> {
                RuleDamage damage = context.damage();
                if (damage == null) {
                    return;
                }
                float converted = damage.amount();
                if (converted <= 0.0F) {
                    return;
                }
                damage.setAmount(0.0F);
                RuleDamageDealer.deal(damage.attacker(), damage.victim(), type, converted,
                        context.currentDamageRuleKey());
            };
        });
    }

    private static ResourceKey<DamageType> parseDamageType(String rawType, RuleParseException.Frame frame) {
        ResourceKey<DamageType> type = ArsenalDamageTypes.byId(rawType);
        if (type == null) {
            throw frame.fail("伤害类型 id 不合法: '" + rawType + "'");
        }
        return type;
    }

    private enum DamageTarget {
        VICTIM,
        ATTACKER;

        static DamageTarget parse(@Nonnull JsonObject json, @Nonnull RuleParseException.Frame frame) {
            if (!json.has("target")) {
                return VICTIM;
            }
            String raw = RuleParser.getString(json, "target", frame);
            return switch (raw.trim().toLowerCase(Locale.ROOT)) {
                case "victim" -> VICTIM;
                case "attacker" -> ATTACKER;
                default -> throw frame.fail("未知伤害目标 '" + raw + "',可用: victim / attacker");
            };
        }

        @Nullable
        LivingEntity resolve(@Nonnull RuleDamage damage) {
            if (this == VICTIM) {
                return damage.victim();
            }
            return damage.attacker() instanceof LivingEntity living ? living : null;
        }
    }

    private enum AreaCenter {
        VICTIM,
        ATTACKER;

        static AreaCenter parse(@Nonnull JsonObject json, @Nonnull RuleParseException.Frame frame) {
            if (!json.has("center")) {
                return VICTIM;
            }
            String raw = RuleParser.getString(json, "center", frame);
            return switch (raw.trim().toLowerCase(Locale.ROOT)) {
                case "victim" -> VICTIM;
                case "attacker" -> ATTACKER;
                default -> throw frame.fail("未知爆发中心 '" + raw + "',可用: victim / attacker");
            };
        }

        @Nullable
        LivingEntity resolve(@Nonnull RuleDamage damage) {
            return this == VICTIM ? damage.victim()
                    : damage.attacker() instanceof LivingEntity living ? living : null;
        }
    }
}
