package com.arsenalgraft.rule;

import com.arsenalgraft.body.event.BodyEvent;
import com.google.gson.JsonObject;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * 魔力与奥能收支类内置效果，涵盖消耗、回复、护盾吸收、超频施法与燃魔增伤。
 *
 * <p>护盾同时兼容通用魔力与奥能；超频与燃魔均遵守可选的 {@code reserve} 最低留存比例。</p>
 */
final class BuiltinManaEffects {

    private BuiltinManaEffects() {
    }

    static void registerManaEffects() {
        RuleRegistries.registerEffect("consume_mana", (arg, frame) -> {
            ManaEffectSpec spec = parseManaEffectSpec(arg, frame);
            return context -> {
                var entity = context.entity();
                if (entity == null) return;
                float value = (float) spec.amount().eval(context);
                if (value <= 0.0F) return;
                if (com.arsenalgraft.integration.spell.ManaAccess.isAvailable()) {
                    com.arsenalgraft.integration.spell.ManaAccess.consume(entity, value);
                    if (spec.syncArcane() && entity instanceof net.minecraft.server.level.ServerPlayer sp
                            && com.arsenalgraft.energy.ArcaneEnergy.max(sp) > 0.0D) {
                        com.arsenalgraft.energy.ArcaneEnergy.consume(sp, value);
                    }
                } else if (com.arsenalgraft.energy.ArcaneEnergy.max(entity) > 0.0D) {
                    com.arsenalgraft.energy.ArcaneEnergy.consume(entity, value);
                }
            };
        });

        RuleRegistries.registerEffect("restore_mana", (arg, frame) -> {
            ManaEffectSpec spec = parseManaEffectSpec(arg, frame);
            return context -> {
                var entity = context.entity();
                if (entity == null) return;
                float value = (float) spec.amount().eval(context);
                if (value <= 0.0F) return;
                if (com.arsenalgraft.integration.spell.ManaAccess.isAvailable()) {
                    com.arsenalgraft.integration.spell.ManaAccess.restore(entity, value);
                    if (spec.syncArcane() && entity instanceof net.minecraft.server.level.ServerPlayer sp
                            && com.arsenalgraft.energy.ArcaneEnergy.max(sp) > 0.0D) {
                        com.arsenalgraft.energy.ArcaneEnergy.restore(sp, value);
                    }
                } else if (com.arsenalgraft.energy.ArcaneEnergy.max(entity) > 0.0D) {
                    com.arsenalgraft.energy.ArcaneEnergy.restore(entity, value);
                }
            };
        });

        registerManaCompositeEffects();
    }

    private record ManaEffectSpec(RuleValue amount, boolean syncArcane) {}

    private static ManaEffectSpec parseManaEffectSpec(com.google.gson.JsonElement arg, RuleParseException.Frame frame) {
        if (arg.isJsonObject()) {
            JsonObject obj = arg.getAsJsonObject();
            if (obj.has("amount") || obj.has("syncArcane")) {
                RuleValue amount = RuleParser.requireValue(obj, "amount", frame);
                boolean syncArcane = obj.has("syncArcane") && obj.get("syncArcane").getAsBoolean();
                return new ManaEffectSpec(amount, syncArcane);
            }
        }
        return new ManaEffectSpec(RuleParser.parseValue(arg, frame), false);
    }

    private static void registerManaCompositeEffects() {
        RuleRegistries.registerEffect("mana_shield", (arg, frame) -> {
            JsonObject json = RuleParser.expectObject(arg, frame);
            String resource = json.has("resource") ? json.get("resource").getAsString() : "mana";
            if (!resource.equals("mana") && !resource.equals("arcane_energy")) throw frame.fail("未知护盾资源: " + resource);
            RuleValue absorbPerMana = RuleParser.requireValue(json, "absorb_per_mana", frame);
            RuleValue maxAbsorbRatio = RuleParser.requireValue(json, "max_absorb_ratio", frame);
            return context -> {
                RuleDamage damage = context.damage();
                LivingEntity entity = context.entity();
                if (damage == null || entity == null) {
                    return;
                }
                double incoming = damage.amount();
                double rate = absorbPerMana.eval(context);
                double ratio = Math.max(0.0D, Math.min(1.0D, maxAbsorbRatio.eval(context)));
                if (incoming <= 0.0D || rate <= 0.0D || ratio <= 0.0D) {
                    return;
                }
                double wantedAbsorb = incoming * ratio;
                float neededMana = (float) (wantedAbsorb / rate);
                double spent = resource.equals("arcane_energy")
                        ? com.arsenalgraft.energy.ArcaneEnergy.consume(entity, neededMana)
                        : com.arsenalgraft.integration.spell.ManaAccess.consume(entity, neededMana);
                if (spent <= 0.0F) {
                    return;
                }
                double absorbed = Math.min(wantedAbsorb, spent * rate);
                damage.setAmount((float) Math.max(0.0D, incoming - absorbed));
                if (context.entity() instanceof net.minecraft.server.level.ServerPlayer sp) {
                    com.arsenalgraft.network.BodySignalEventPacket.broadcast(sp,
                            com.arsenalgraft.network.BodySignalEventPacket.EventKind.MANA_SHIELD_ABSORB,
                            (float) absorbed);
                }
            };
        });

        RuleRegistries.registerEffect("overcast", (arg, frame) -> {
            JsonObject json = RuleParser.expectObject(arg, frame);
            RuleValue manaAmount = RuleParser.requireValue(json, "mana", frame);
            RuleValue payout = RuleParser.requireValue(json, "payout", frame);
            RuleValue reserveRatio = json.has("reserve")
                    ? RuleParser.requireValue(json, "reserve", frame)
                    : null;
            return context -> {
                BodyEvent event = context.rawEvent();
                LivingEntity entity = context.entity();
                if (event == null || entity == null) {
                    return;
                }
                double perUnit = payout.eval(context);
                if (perUnit <= 0.0D) {
                    return;
                }
                double wanted = spendableMana(context, entity, manaAmount, reserveRatio);
                if (wanted <= 0.0D) {
                    return;
                }
                float spent = com.arsenalgraft.integration.spell.ManaAccess.consume(entity, (float) wanted);
                if (spent <= 0.0F) {
                    return;
                }
                event.multiply(1.0D + spent / perUnit);
            };
        });

        RuleRegistries.registerEffect("mana_burn", (arg, frame) -> {
            JsonObject json = RuleParser.expectObject(arg, frame);
            RuleValue manaAmount = RuleParser.requireValue(json, "mana", frame);
            RuleValue payout = RuleParser.requireValue(json, "payout", frame);
            RuleValue reserveRatio = json.has("reserve")
                    ? RuleParser.requireValue(json, "reserve", frame)
                    : null;
            return context -> {
                RuleDamage damage = context.damage();
                LivingEntity entity = context.entity();
                if (damage == null || entity == null || damage.amount() <= 0.0F) {
                    return;
                }
                double perUnit = payout.eval(context);
                if (perUnit <= 0.0D) {
                    return;
                }
                double wanted = spendableMana(context, entity, manaAmount, reserveRatio);
                if (wanted <= 0.0D) {
                    return;
                }
                float spent = com.arsenalgraft.integration.spell.ManaAccess.consume(entity, (float) wanted);
                if (spent <= 0.0F) {
                    return;
                }
                damage.setAmount((float) (damage.amount() * (1.0D + spent / perUnit)));
            };
        });
    }

    private static double spendableMana(@Nonnull RuleContext context, @Nonnull LivingEntity entity,
                                        @Nonnull RuleValue manaAmount, @Nullable RuleValue reserveRatio) {
        double wanted = manaAmount.eval(context);
        if (reserveRatio == null) {
            return wanted;
        }
        double reserve = Math.max(0.0D, Math.min(1.0D, reserveRatio.eval(context)))
                * com.arsenalgraft.integration.spell.ManaAccess.max(entity);
        return Math.min(wanted, com.arsenalgraft.integration.spell.ManaAccess.current(entity) - reserve);
    }
}
