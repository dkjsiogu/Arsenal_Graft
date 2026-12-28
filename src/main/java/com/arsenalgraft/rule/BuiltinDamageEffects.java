package com.arsenalgraft.rule;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.body.event.BodyEvent;
import com.arsenalgraft.combat.ArsenalDamageTypes;
import com.arsenalgraft.combat.RuleDamageDealer;
import com.google.gson.JsonObject;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.OptionalInt;
import java.util.Set;

/**
 * 伤害与三维物理执行器内置效果（破空气刃、碎地震击、蒸汽爆破、链式电弧、脉冲环、刚体偏转盾、动脉撕裂等）。
 *
 * <p>所有二次伤害均通过 {@link RuleDamageDealer} 派发，受规则键重入保护。</p>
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

        registerPhysicalActuatorEffects();
    }

    private static void registerPhysicalActuatorEffects() {
        // 1. blade_wave: 破空弧形气刃 / 过载相变巨束 / 青铜残影追斩
        RuleRegistries.registerEffect("blade_wave", (arg, frame) -> {
            JsonObject json = RuleParser.expectObject(arg, frame);
            RuleValue amount = RuleParser.requireValue(json, "amount", frame);
            RuleValue range = RuleParser.getValue(json, "range", RuleValue.constant(6.0D), frame);
            RuleValue width = RuleParser.getValue(json, "width", RuleValue.constant(1.6D), frame);
            RuleValue knockback = RuleParser.getValue(json, "knockback", RuleValue.constant(0.75D), frame);
            ResourceKey<DamageType> type = json.has("type")
                    ? parseDamageType(RuleParser.getString(json, "type", frame), frame)
                    : ArsenalDamageTypes.KINETIC;
            int cooldownTicks = json.has("cooldownTicks") ? Math.max(0, json.get("cooldownTicks").getAsInt()) : 0;
            return context -> {
                LivingEntity actor = resolveActor(context);
                if (actor == null || !(actor.level() instanceof ServerLevel level)) {
                    return;
                }
                if (cooldownTicks > 0 && !context.tryAcquireCooldown(cooldownTicks)) {
                    return;
                }
                double maxRange = Math.clamp(finiteOr(range.eval(context), 6.0D), 2.0D, 16.0D);
                double halfWidth = Math.clamp(finiteOr(width.eval(context), 1.6D), 0.6D, 4.0D);
                double kb = Math.clamp(finiteOr(knockback.eval(context), 0.75D), 0.0D, 3.0D);
                float dealt = (float) Math.max(0.0D, finiteOr(amount.eval(context), 0.0D));

                Vec3 look = actor.getLookAngle();
                Vec3 forward = look.lengthSqr() > 1.0e-4D ? look.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
                Vec3 origin = actor.getEyePosition().add(0.0D, -0.35D, 0.0D);
                boolean arcaneStyle = ArsenalDamageTypes.ARCANE.equals(type);

                level.playSound(null, actor.getX(), actor.getY(), actor.getZ(),
                        SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.9F, arcaneStyle ? 1.35F : 1.1F);

                com.arsenalgraft.network.WorldVfxPacket.broadcast(level,
                        com.arsenalgraft.network.WorldVfxPacket.Kind.BLADE_WAVE,
                        origin.x, origin.y, origin.z,
                        (float) forward.x, (float) forward.y, (float) forward.z,
                        (float) maxRange, (float) halfWidth,
                        arcaneStyle ? 0xB888FF : 0x8CEAFF,
                        (int) (level.getGameTime() & 1L), 10);
                // 仅保留少量沿线星屑/微尘点缀，主体由 3D 弯月刀波承载
                for (double d = 2.0D; d <= maxRange; d += 3.0D) {
                    Vec3 pt = origin.add(forward.scale(d));
                    level.sendParticles(arcaneStyle ? ParticleTypes.END_ROD : ParticleTypes.CRIT,
                            pt.x, pt.y, pt.z, 2, halfWidth * 0.25D, 0.1D, halfWidth * 0.25D, 0.04D);
                }

                LivingEntity primary = resolvePrimaryVictim(context, level);
                AABB sweepBox = actor.getBoundingBox().expandTowards(forward.scale(maxRange))
                        .inflate(halfWidth + 0.75D, 1.5D, halfWidth + 0.75D);
                List<LivingEntity> candidates = level.getEntitiesOfClass(LivingEntity.class, sweepBox,
                        e -> isValidAoETarget(actor, e, primary));
                for (LivingEntity enemy : candidates) {
                    Vec3 toEnemy = enemy.getBoundingBox().getCenter().subtract(origin);
                    double along = toEnemy.dot(forward);
                    if (along < -0.6D || along > maxRange + 0.85D) {
                        continue;
                    }
                    double clamped = Math.clamp(along, 0.0D, maxRange);
                    double perpDist = toEnemy.subtract(forward.scale(clamped)).length();
                    if (perpDist > halfWidth + enemy.getBbWidth() * 0.5D) {
                        continue;
                    }
                    if (dealt > 0.0F) {
                        RuleDamageDealer.deal(actor, enemy, type, dealt, context.currentDamageRuleKey());
                    }
                    if (kb > 0.0D) {
                        Vec3 push = new Vec3(forward.x, 0.0D, forward.z);
                        if (push.lengthSqr() > 1.0e-4D) {
                            push = push.normalize();
                            enemy.setDeltaMovement(
                                    enemy.getDeltaMovement().x * 0.35D + push.x * kb,
                                    Math.max(0.22D, enemy.getDeltaMovement().y + 0.18D),
                                    enemy.getDeltaMovement().z * 0.35D + push.z * kb);
                            enemy.hurtMarked = true;
                        }
                    }
                }
            };
        });

        // 2. ground_slam: 超频音爆碎地波 + 撞墙重钝击 + 击碎征服相位护盾
        RuleRegistries.registerEffect("ground_slam", (arg, frame) -> {
            JsonObject json = RuleParser.expectObject(arg, frame);
            RuleValue amount = RuleParser.requireValue(json, "amount", frame);
            RuleValue radius = RuleParser.getValue(json, "radius", RuleValue.constant(5.0D), frame);
            RuleValue stunTicks = RuleParser.getValue(json, "stunTicks", RuleValue.constant(50.0D), frame);
            RuleValue knockback = RuleParser.getValue(json, "knockback", RuleValue.constant(1.5D), frame);
            RuleValue forwardOffset = RuleParser.getValue(json, "forwardOffset", RuleValue.constant(2.0D), frame);
            RuleValue wallBonus = RuleParser.getValue(json, "wallBonus", RuleValue.constant(25.0D), frame);
            ResourceKey<DamageType> type = json.has("type")
                    ? parseDamageType(RuleParser.getString(json, "type", frame), frame)
                    : ArsenalDamageTypes.KINETIC;
            int cooldownTicks = json.has("cooldownTicks") ? Math.max(0, json.get("cooldownTicks").getAsInt()) : 0;
            return context -> {
                LivingEntity actor = resolveActor(context);
                if (actor == null || !(actor.level() instanceof ServerLevel level)) {
                    return;
                }
                if (cooldownTicks > 0 && !context.tryAcquireCooldown(cooldownTicks)) {
                    return;
                }
                double r = Math.clamp(finiteOr(radius.eval(context), 5.0D), 1.5D, 14.0D);
                int stun = Math.clamp((int) Math.round(finiteOr(stunTicks.eval(context), 50.0D)), 0, 200);
                double kb = Math.clamp(finiteOr(knockback.eval(context), 1.5D), 0.0D, 3.5D);
                double offset = Math.clamp(finiteOr(forwardOffset.eval(context), 2.0D), 0.0D, 6.0D);
                float baseDmg = (float) Math.max(0.0D, finiteOr(amount.eval(context), 0.0D));
                float wallDmg = (float) Math.max(0.0D, finiteOr(wallBonus.eval(context), 25.0D));

                Vec3 horiz = new Vec3(actor.getLookAngle().x, 0.0D, actor.getLookAngle().z);
                horiz = horiz.lengthSqr() > 1.0e-4D ? horiz.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
                Vec3 slamPos = actor.position().add(horiz.scale(offset));

                com.arsenalgraft.network.WorldVfxPacket.broadcast(level,
                        com.arsenalgraft.network.WorldVfxPacket.Kind.GROUND_SLAM,
                        slamPos.x, slamPos.y, slamPos.z,
                        0.0F, 1.0F, 0.0F, (float) r, 1.0F, 0xFFBC64, 0, 20);
                level.sendParticles(ParticleTypes.CRIT, slamPos.x, slamPos.y + 0.35D, slamPos.z,
                        10, r * 0.35D, 0.2D, r * 0.35D, 0.15D);
                level.playSound(null, slamPos.x, slamPos.y, slamPos.z,
                        SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.8F, 1.15F);
                level.playSound(null, slamPos.x, slamPos.y, slamPos.z,
                        SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.6F, 0.75F);

                LivingEntity primary = resolvePrimaryVictim(context, level);
                AABB box = new AABB(slamPos.x - r, slamPos.y - 2.0D, slamPos.z - r,
                        slamPos.x + r, slamPos.y + 3.0D, slamPos.z + r);
                List<LivingEntity> targets = level.getEntitiesOfClass(LivingEntity.class, box,
                        e -> isValidAoETarget(actor, e, primary) && e.position().distanceToSqr(slamPos) <= r * r);
                long brokenUntil = level.getGameTime() + 120L;
                for (LivingEntity mob : targets) {
                    mob.getPersistentData().putLong("ConquestPulseBrokenUntil", brokenUntil);
                    if (mob.isUsingItem()) {
                        mob.stopUsingItem();
                    }
                    Vec3 away = mob.position().subtract(actor.position());
                    Vec3 pushDir = new Vec3(away.x, 0.0D, away.z);
                    pushDir = pushDir.lengthSqr() > 1.0e-4D ? pushDir.normalize() : horiz;

                    boolean hitsWall = !level.noCollision(mob, mob.getBoundingBox().move(pushDir.scale(2.2D)));
                    float total = baseDmg + (hitsWall ? wallDmg : 0.0F);
                    if (total > 0.0F) {
                        RuleDamageDealer.deal(actor, mob, type, total, context.currentDamageRuleKey());
                    }
                    if (kb > 0.0D) {
                        mob.setDeltaMovement(
                                mob.getDeltaMovement().x * 0.2D + pushDir.x * kb,
                                Math.max(0.36D, mob.getDeltaMovement().y + 0.32D),
                                mob.getDeltaMovement().z * 0.2D + pushDir.z * kb);
                        mob.hurtMarked = true;
                    }
                    if (stun > 0) {
                        mob.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, stun, 4, false, true));
                    }
                }
            };
        });

        // 3. steam_blast: 高温白雾蒸汽冲击球 + 吹散敌方飞行弹幕
        RuleRegistries.registerEffect("steam_blast", (arg, frame) -> {
            JsonObject json = RuleParser.expectObject(arg, frame);
            RuleValue amount = RuleParser.requireValue(json, "amount", frame);
            RuleValue radius = RuleParser.getValue(json, "radius", RuleValue.constant(3.5D), frame);
            RuleValue knockback = RuleParser.getValue(json, "knockback", RuleValue.constant(1.15D), frame);
            AreaCenter center = AreaCenter.parse(json, frame);
            ResourceKey<DamageType> type = json.has("type")
                    ? parseDamageType(RuleParser.getString(json, "type", frame), frame)
                    : ArsenalDamageTypes.KINETIC;
            int cooldownTicks = json.has("cooldownTicks") ? Math.max(0, json.get("cooldownTicks").getAsInt()) : 0;
            return context -> {
                LivingEntity actor = resolveActor(context);
                if (actor == null || !(actor.level() instanceof ServerLevel level)) {
                    return;
                }
                if (cooldownTicks > 0 && !context.tryAcquireCooldown(cooldownTicks)) {
                    return;
                }
                LivingEntity primary = resolvePrimaryVictim(context, level);
                LivingEntity anchor = (center == AreaCenter.VICTIM && primary != null) ? primary : actor;
                Vec3 blastPos = anchor.position().add(0.0D, anchor.getBbHeight() * 0.5D, 0.0D);

                double r = Math.clamp(finiteOr(radius.eval(context), 3.5D), 1.5D, 10.0D);
                double kb = Math.clamp(finiteOr(knockback.eval(context), 1.15D), 0.0D, 3.0D);
                float dealt = (float) Math.max(0.0D, finiteOr(amount.eval(context), 0.0D));

                com.arsenalgraft.network.WorldVfxPacket.broadcast(level,
                        com.arsenalgraft.network.WorldVfxPacket.Kind.STEAM_BLAST,
                        blastPos.x, blastPos.y, blastPos.z,
                        0.0F, 1.0F, 0.0F, (float) r, 1.0F, 0xD8F2FF, 0, 14);
                level.sendParticles(ParticleTypes.CLOUD, blastPos.x, blastPos.y, blastPos.z,
                        8, r * 0.30D, r * 0.22D, r * 0.30D, 0.06D);
                level.playSound(null, blastPos.x, blastPos.y, blastPos.z,
                        SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 1.0F, 0.85F);

                AABB box = new AABB(blastPos.x - r, blastPos.y - r, blastPos.z - r,
                        blastPos.x + r, blastPos.y + r, blastPos.z + r);
                List<LivingEntity> targets = level.getEntitiesOfClass(LivingEntity.class, box,
                        e -> isValidAoETarget(actor, e, primary)
                                && e.getBoundingBox().getCenter().distanceToSqr(blastPos) <= r * r);
                for (LivingEntity mob : targets) {
                    if (dealt > 0.0F) {
                        RuleDamageDealer.deal(actor, mob, type, dealt, context.currentDamageRuleKey());
                    }
                    if (kb > 0.0D) {
                        Vec3 away = mob.position().subtract(blastPos);
                        Vec3 dir = new Vec3(away.x, 0.0D, away.z);
                        dir = dir.lengthSqr() > 1.0e-4D ? dir.normalize() : new Vec3(1.0D, 0.0D, 0.0D);
                        mob.setDeltaMovement(
                                mob.getDeltaMovement().x * 0.25D + dir.x * kb,
                                Math.max(0.3D, mob.getDeltaMovement().y + 0.25D),
                                mob.getDeltaMovement().z * 0.25D + dir.z * kb);
                        mob.hurtMarked = true;
                    }
                }

                for (Projectile proj : level.getEntitiesOfClass(Projectile.class, box,
                        p -> p.isAlive() && p.getOwner() != actor)) {
                    Vec3 away = proj.position().subtract(blastPos);
                    Vec3 dir = away.lengthSqr() > 1.0e-4D ? away.normalize() : new Vec3(0.0D, 1.0D, 0.0D);
                    double speed = Math.max(0.85D, proj.getDeltaMovement().length());
                    proj.setDeltaMovement(dir.scale(speed));
                    proj.setOwner(actor);
                    proj.hurtMarked = true;
                }
            };
        });

        // 4. chain_arc: 电磁/奥术折线跃迁电弧 + 打断蓄力/拉弓
        RuleRegistries.registerEffect("chain_arc", (arg, frame) -> {
            JsonObject json = RuleParser.expectObject(arg, frame);
            RuleValue amount = RuleParser.requireValue(json, "amount", frame);
            RuleValue jumps = RuleParser.getValue(json, "jumps", RuleValue.constant(4.0D), frame);
            RuleValue range = RuleParser.getValue(json, "range", RuleValue.constant(6.0D), frame);
            ResourceKey<DamageType> type = json.has("type")
                    ? parseDamageType(RuleParser.getString(json, "type", frame), frame)
                    : ArsenalDamageTypes.ARCANE;
            int cooldownTicks = json.has("cooldownTicks") ? Math.max(0, json.get("cooldownTicks").getAsInt()) : 0;
            return context -> {
                LivingEntity actor = resolveActor(context);
                if (actor == null || !(actor.level() instanceof ServerLevel level)) {
                    return;
                }
                if (cooldownTicks > 0 && !context.tryAcquireCooldown(cooldownTicks)) {
                    return;
                }
                float dealt = (float) Math.max(0.0D, finiteOr(amount.eval(context), 0.0D));
                int maxJumps = Math.clamp((int) Math.round(finiteOr(jumps.eval(context), 4.0D)), 1, 10);
                double maxRange = Math.clamp(finiteOr(range.eval(context), 6.0D), 2.0D, 18.0D);
                if (dealt <= 0.0F) {
                    return;
                }

                LivingEntity primary = resolvePrimaryVictim(context, level);
                LivingEntity current = (primary != null && primary.isAlive() && primary != actor)
                        ? primary
                        : findNearestArcTarget(level, actor, actor.position(), maxRange, Set.of());
                if (current == null) {
                    return;
                }

                Vec3 fromPos = actor.getEyePosition().add(0.0D, -0.25D, 0.0D);
                Set<LivingEntity> hit = new HashSet<>();
                for (int step = 0; step < maxJumps && current != null; step++) {
                    hit.add(current);
                    Vec3 toPos = current.getBoundingBox().getCenter();
                    spawnArcSegment(level, fromPos, toPos);
                    RuleDamageDealer.deal(actor, current, type, dealt, context.currentDamageRuleKey());
                    if (current.isUsingItem()) {
                        current.stopUsingItem();
                    }
                    current.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 12, 2, false, false));
                    fromPos = toPos;
                    current = findNearestArcTarget(level, actor, toPos, maxRange, hit);
                }
                level.playSound(null, actor.getX(), actor.getY(), actor.getZ(),
                        SoundEvents.TRIDENT_THUNDER.value(), SoundSource.PLAYERS, 0.32F, 1.6F);
            };
        });

        // 5. pulse_ring: 反重力涟漪 / 高压灼热排障气浪 / 天顶回响余震环
        RuleRegistries.registerEffect("pulse_ring", (arg, frame) -> {
            JsonObject json = RuleParser.expectObject(arg, frame);
            RuleValue radius = RuleParser.getValue(json, "radius", RuleValue.constant(5.0D), frame);
            RuleValue amount = RuleParser.getValue(json, "amount", RuleValue.constant(0.0D), frame);
            RuleValue knockback = RuleParser.getValue(json, "knockback", RuleValue.constant(0.9D), frame);
            RuleValue levitateTicks = RuleParser.getValue(json, "levitateTicks", RuleValue.constant(0.0D), frame);
            boolean thermal = json.has("style")
                    && "thermal".equalsIgnoreCase(RuleParser.getString(json, "style", frame).trim());
            ResourceKey<DamageType> type = json.has("type")
                    ? parseDamageType(RuleParser.getString(json, "type", frame), frame)
                    : (thermal ? ArsenalDamageTypes.KINETIC : ArsenalDamageTypes.ARCANE);
            int cooldownTicks = json.has("cooldownTicks") ? Math.max(0, json.get("cooldownTicks").getAsInt()) : 0;
            return context -> {
                LivingEntity actor = resolveActor(context);
                if (actor == null || !(actor.level() instanceof ServerLevel level)) {
                    return;
                }
                if (cooldownTicks > 0 && !context.tryAcquireCooldown(cooldownTicks)) {
                    return;
                }
                double r = Math.clamp(finiteOr(radius.eval(context), 5.0D), 1.5D, 12.0D);
                float dealt = (float) Math.max(0.0D, finiteOr(amount.eval(context), 0.0D));
                double kb = Math.clamp(finiteOr(knockback.eval(context), 0.9D), 0.0D, 3.0D);
                int levTicks = Math.clamp((int) Math.round(finiteOr(levitateTicks.eval(context), 0.0D)), 0, 100);

                Vec3 center = actor.position().add(0.0D, 0.55D, 0.0D);
                com.arsenalgraft.network.WorldVfxPacket.broadcast(level,
                        com.arsenalgraft.network.WorldVfxPacket.Kind.PULSE_RING,
                        actor.getX(), actor.getY(), actor.getZ(),
                        0.0F, 1.0F, 0.0F, (float) r, 1.0F,
                        thermal ? 0xFF8C3C : 0xA892FF, thermal ? 1 : 0, 16);
                level.sendParticles(thermal ? ParticleTypes.FLAME : ParticleTypes.END_ROD,
                        center.x, center.y, center.z, 8, r * 0.38D, 0.2D, r * 0.38D, 0.04D);
                level.playSound(null, center.x, center.y, center.z,
                        thermal ? SoundEvents.FIRE_EXTINGUISH : SoundEvents.AMETHYST_BLOCK_CHIME,
                        SoundSource.PLAYERS, 0.85F, thermal ? 0.95F : 1.15F);

                LivingEntity primary = resolvePrimaryVictim(context, level);
                AABB box = actor.getBoundingBox().inflate(r, 2.5D, r);
                List<LivingEntity> targets = level.getEntitiesOfClass(LivingEntity.class, box,
                        e -> isValidAoETarget(actor, e, primary)
                                && e.position().distanceToSqr(actor.position()) <= r * r);
                for (LivingEntity mob : targets) {
                    if (dealt > 0.0F) {
                        RuleDamageDealer.deal(actor, mob, type, dealt, context.currentDamageRuleKey());
                    }
                    if (kb > 0.0D) {
                        Vec3 away = mob.position().subtract(actor.position());
                        Vec3 dir = new Vec3(away.x, 0.0D, away.z);
                        dir = dir.lengthSqr() > 1.0e-4D ? dir.normalize() : new Vec3(1.0D, 0.0D, 0.0D);
                        mob.setDeltaMovement(
                                mob.getDeltaMovement().x * 0.3D + dir.x * kb,
                                Math.max(mob.getDeltaMovement().y, levTicks > 0 ? 0.28D : 0.2D),
                                mob.getDeltaMovement().z * 0.3D + dir.z * kb);
                        mob.hurtMarked = true;
                    }
                    if (levTicks > 0) {
                        mob.addEffect(new MobEffectInstance(MobEffects.LEVITATION, levTicks, 1, false, true));
                    }
                }
            };
        });

        // 6. deflect_field: 纯度刚体偏转盾(100% 物理反弹远程投射物 + 震退近战攻击者)
        RuleRegistries.registerEffect("deflect_field", (arg, frame) -> {
            JsonObject json = RuleParser.expectObject(arg, frame);
            RuleValue radius = RuleParser.getValue(json, "radius", RuleValue.constant(4.0D), frame);
            RuleValue knockback = RuleParser.getValue(json, "knockback", RuleValue.constant(1.1D), frame);
            RuleValue reflectDamageFactor = RuleParser.getValue(json, "reflectDamageFactor", RuleValue.constant(0.0D), frame);
            int cooldownTicks = json.has("cooldownTicks") ? Math.max(0, json.get("cooldownTicks").getAsInt()) : 0;
            return context -> {
                LivingEntity actor = resolveActor(context);
                if (actor == null || !(actor.level() instanceof ServerLevel level)) {
                    return;
                }
                if (cooldownTicks > 0 && !context.tryAcquireCooldown(cooldownTicks)) {
                    return;
                }
                double r = Math.clamp(finiteOr(radius.eval(context), 4.0D), 1.5D, 8.0D);
                double kb = Math.clamp(finiteOr(knockback.eval(context), 1.1D), 0.0D, 3.0D);
                boolean playedFeedback = false;

                RuleDamage damage = context.damage();
                if (damage != null && damage.victim() == actor) {
                    if (damage.typeMatches("#minecraft:is_projectile")) {
                        double factor = Math.clamp(finiteOr(reflectDamageFactor.eval(context), 0.0D), 0.0D, 1.0D);
                        damage.setAmount((float) (damage.amount() * factor));
                        playedFeedback = true;
                    } else if (damage.attacker() instanceof LivingEntity attacker && attacker != actor && kb > 0.0D) {
                        Vec3 away = attacker.position().subtract(actor.position());
                        Vec3 dir = new Vec3(away.x, 0.0D, away.z);
                        dir = dir.lengthSqr() > 1.0e-4D ? dir.normalize() : new Vec3(1.0D, 0.0D, 0.0D);
                        attacker.setDeltaMovement(
                                attacker.getDeltaMovement().x * 0.25D + dir.x * kb,
                                Math.max(0.26D, attacker.getDeltaMovement().y + 0.22D),
                                attacker.getDeltaMovement().z * 0.25D + dir.z * kb);
                        attacker.hurtMarked = true;
                        level.sendParticles(ParticleTypes.CRIT,
                                attacker.getX(), attacker.getY() + 1.0D, attacker.getZ(),
                                10, 0.3D, 0.3D, 0.3D, 0.15D);
                        playedFeedback = true;
                    }
                }

                AABB box = actor.getBoundingBox().inflate(r);
                Vec3 actorCenter = actor.getBoundingBox().getCenter();
                for (Projectile proj : level.getEntitiesOfClass(Projectile.class, box,
                        p -> p.isAlive() && p.getOwner() != actor)) {
                    Vec3 vel = proj.getDeltaMovement();
                    Vec3 toActor = actorCenter.subtract(proj.position());
                    if (vel.dot(toActor) <= 0.0D && toActor.lengthSqr() > 6.25D) {
                        continue;
                    }
                    double speed = Math.max(0.95D, vel.length());
                    Vec3 reverse;
                    if (proj.getOwner() instanceof LivingEntity shooter && shooter.isAlive()) {
                        Vec3 toShooter = shooter.getEyePosition().subtract(proj.position());
                        reverse = toShooter.lengthSqr() > 1.0e-4D ? toShooter.normalize().scale(speed) : vel.scale(-1.0D);
                    } else {
                        reverse = vel.lengthSqr() > 1.0e-4D ? vel.scale(-1.0D) : toActor.normalize().scale(-speed);
                    }
                    proj.setDeltaMovement(reverse);
                    proj.setOwner(actor);
                    proj.hurtMarked = true;
                    level.sendParticles(ParticleTypes.CRIT, proj.getX(), proj.getY(), proj.getZ(),
                            6, 0.15D, 0.15D, 0.15D, 0.1D);
                    playedFeedback = true;
                }

                if (playedFeedback) {
                    Vec3 shieldDir = actor.getLookAngle();
                    if (damage != null && damage.attacker() != null) {
                        Vec3 toAttacker = damage.attacker().getBoundingBox().getCenter()
                                .subtract(actor.getBoundingBox().getCenter());
                        if (toAttacker.lengthSqr() > 1e-4) shieldDir = toAttacker.normalize();
                    }
                    Vec3 shieldPos = actor.getBoundingBox().getCenter().add(shieldDir.scale(0.95D));
                    com.arsenalgraft.network.WorldVfxPacket.broadcast(level,
                            com.arsenalgraft.network.WorldVfxPacket.Kind.DEFLECT_SHIELD,
                            shieldPos.x, shieldPos.y, shieldPos.z,
                            (float) shieldDir.x, (float) shieldDir.y, (float) shieldDir.z,
                            1.0F, 1.05F, 0x8CF0FF, 0, 11);
                    level.playSound(null, actor.getX(), actor.getY(), actor.getZ(),
                            SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 0.85F, 1.2F);
                }
            };
        });

        // 7. bleed_stack: 动脉撕裂叠层(上限 5 层,满 5 层触发半径 3m 猩红动脉爆裂并重置)
        RuleRegistries.registerEffect("bleed_stack", (arg, frame) -> {
            JsonObject json = RuleParser.expectObject(arg, frame);
            RuleValue perStack = RuleParser.getValue(json, "perStack", RuleValue.constant(6.0D), frame);
            RuleValue burstAmount = RuleParser.getValue(json, "burstAmount", RuleValue.constant(28.0D), frame);
            RuleValue radius = RuleParser.getValue(json, "radius", RuleValue.constant(3.0D), frame);
            int maxStacks = json.has("maxStacks") ? Math.clamp(json.get("maxStacks").getAsInt(), 2, 10) : 5;
            int expireTicks = json.has("expireTicks") ? Math.max(20, json.get("expireTicks").getAsInt()) : 100;
            int cooldownTicks = json.has("cooldownTicks") ? Math.max(0, json.get("cooldownTicks").getAsInt()) : 0;
            return context -> {
                LivingEntity actor = resolveActor(context);
                if (actor == null || !(actor.level() instanceof ServerLevel level)) {
                    return;
                }
                LivingEntity victim = resolvePrimaryVictim(context, level);
                if (victim == null || !victim.isAlive() || victim == actor) {
                    return;
                }
                if (cooldownTicks > 0 && !context.tryAcquireCooldown(cooldownTicks)) {
                    return;
                }

                CompoundTag data = victim.getPersistentData();
                long now = level.getGameTime();
                int stacks = (now <= data.getLong("ArsenalBleedExpiresAt"))
                        ? data.getInt("ArsenalBleedStacks")
                        : 0;
                stacks = Math.min(maxStacks, stacks + 1);

                float stackDamage = (float) Math.max(0.0D, finiteOr(perStack.eval(context), 6.0D)) * stacks;
                if (stackDamage > 0.0F) {
                    RuleDamageDealer.deal(actor, victim, ArsenalDamageTypes.FLESH, stackDamage,
                            context.currentDamageRuleKey());
                }
                level.sendParticles(ParticleTypes.DAMAGE_INDICATOR,
                        victim.getX(), victim.getY() + victim.getBbHeight() * 0.65D, victim.getZ(),
                        Math.min(8, stacks * 2), 0.25D, 0.25D, 0.25D, 0.08D);

                if (stacks >= maxStacks) {
                    data.putInt("ArsenalBleedStacks", 0);
                    data.remove("ArsenalBleedExpiresAt");
                    double r = Math.clamp(finiteOr(radius.eval(context), 3.0D), 1.0D, 8.0D);
                    float burst = (float) Math.max(0.0D, finiteOr(burstAmount.eval(context), 28.0D));
                    Vec3 vPos = victim.getBoundingBox().getCenter();
                    com.arsenalgraft.network.WorldVfxPacket.broadcast(level,
                            com.arsenalgraft.network.WorldVfxPacket.Kind.BLEED_BURST,
                            vPos.x, victim.getY() + 0.15D, vPos.z,
                            0.0F, 1.0F, 0.0F, (float) r, 1.15F, 0xE82438, 1, 16);
                    level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, vPos.x, vPos.y, vPos.z,
                            6, 0.35D, 0.35D, 0.35D, 0.12D);
                    level.playSound(null, vPos.x, vPos.y, vPos.z,
                            SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.0F, 0.75F);
                    if (burst > 0.0F) {
                        AABB box = victim.getBoundingBox().inflate(r);
                        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, box,
                                e -> isValidAoETarget(actor, e, victim)
                                        && e.position().distanceToSqr(victim.position()) <= r * r)) {
                            RuleDamageDealer.deal(actor, target, ArsenalDamageTypes.FLESH, burst,
                                    context.currentDamageRuleKey());
                        }
                    }
                } else {
                    data.putInt("ArsenalBleedStacks", stacks);
                    data.putLong("ArsenalBleedExpiresAt", now + expireTicks);
                    Vec3 vPos = victim.getBoundingBox().getCenter();
                    com.arsenalgraft.network.WorldVfxPacket.broadcast(level,
                            com.arsenalgraft.network.WorldVfxPacket.Kind.BLEED_BURST,
                            vPos.x, vPos.y, vPos.z,
                            (float) (stacks * 1.1F), 0.0F, 0.0F, 1.0F, 0.85F, 0xD92638, 0, 8);
                }
            };
        });

        // 8. guillotine_execute: 断头台处决闪击(低血普通/精英瞬杀 + 首领封顶真实处刑 + 打断读条)
        RuleRegistries.registerEffect("guillotine_execute", (arg, frame) -> {
            JsonObject json = RuleParser.expectObject(arg, frame);
            RuleValue executeThreshold = RuleParser.getValue(json, "executeThreshold", RuleValue.constant(80.0D), frame);
            RuleValue bossCap = RuleParser.getValue(json, "bossCap", RuleValue.constant(120.0D), frame);
            int cooldownTicks = json.has("cooldownTicks") ? Math.max(0, json.get("cooldownTicks").getAsInt()) : 120;
            return context -> {
                LivingEntity actor = resolveActor(context);
                if (actor == null || !(actor.level() instanceof ServerLevel level)) {
                    return;
                }
                LivingEntity victim = resolvePrimaryVictim(context, level);
                if (victim == null || !victim.isAlive() || victim == actor) {
                    return;
                }
                if (cooldownTicks > 0 && !context.tryAcquireCooldown(cooldownTicks)) {
                    return;
                }
                float threshold = (float) Math.max(1.0D, finiteOr(executeThreshold.eval(context), 80.0D));
                float cap = (float) Math.max(1.0D, finiteOr(bossCap.eval(context), 120.0D));

                Vec3 pos = victim.getBoundingBox().getCenter();
                Vec3 faceDir = pos.subtract(actor.position());
                com.arsenalgraft.network.WorldVfxPacket.broadcast(level,
                        com.arsenalgraft.network.WorldVfxPacket.Kind.GUILLOTINE_SLASH,
                        pos.x, pos.y, pos.z,
                        (float) faceDir.x, 0.0F, (float) faceDir.z,
                        2.6F, 1.45F, 0xF02A3C, 0, 14);
                level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, pos.x, pos.y, pos.z,
                        6, 0.3D, 0.4D, 0.3D, 0.08D);
                level.playSound(null, pos.x, pos.y, pos.z,
                        SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.0F, 0.65F);

                if (victim.isUsingItem()) {
                    victim.stopUsingItem();
                }
                victim.getPersistentData().putLong("ConquestPulseBrokenUntil", level.getGameTime() + 120L);
                victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 20, 3, false, true));

                boolean isBossLike = victim.getMaxHealth() > 350.0F || !victim.canChangeDimensions(level, level);
                float executeDamage = (!isBossLike && victim.getHealth() <= threshold)
                        ? Math.max(cap, victim.getHealth() + 20.0F)
                        : cap;
                RuleDamageDealer.deal(actor, victim, ArsenalDamageTypes.PIERCE, executeDamage,
                        context.currentDamageRuleKey());
            };
        });

        // 9. siphon_buff: 法术窃贼吸取目标增益药水效果
        RuleRegistries.registerEffect("siphon_buff", (arg, frame) -> {
            RuleValue durationTicks = RuleParser.parseValue(arg, frame);
            return context -> {
                LivingEntity actor = resolveActor(context);
                if (actor == null || !(actor.level() instanceof ServerLevel level)) {
                    return;
                }
                LivingEntity victim = resolvePrimaryVictim(context, level);
                if (victim == null || !victim.isAlive() || victim == actor) {
                    return;
                }
                int ticks = Math.clamp((int) Math.round(finiteOr(durationTicks.eval(context), 60.0D)), 20, 400);
                List<MobEffectInstance> active = new ArrayList<>(victim.getActiveEffects());
                for (MobEffectInstance inst : active) {
                    Holder<MobEffect> holder = inst.getEffect();
                    if (holder.value().isBeneficial()) {
                        actor.addEffect(new MobEffectInstance(holder, ticks,
                                Math.min(2, inst.getAmplifier()), inst.isAmbient(), inst.isVisible()));
                        victim.removeEffect(holder);
                        break;
                    }
                }
            };
        });
    }

    private static void spawnArcSegment(ServerLevel level, Vec3 from, Vec3 to) {
        Vec3 diff = to.subtract(from);
        if (diff.lengthSqr() < 1.0e-4D) {
            return;
        }
        com.arsenalgraft.network.WorldVfxPacket.broadcast(level,
                com.arsenalgraft.network.WorldVfxPacket.Kind.CHAIN_ARC,
                from.x, from.y, from.z,
                (float) diff.x, (float) diff.y, (float) diff.z,
                (float) diff.length(), 1.0F, 0x78E4FF, 0, 8);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, to.x, to.y, to.z, 3, 0.15D, 0.15D, 0.15D, 0.05D);
    }

    @Nullable
    private static LivingEntity findNearestArcTarget(ServerLevel level, LivingEntity actor,
                                                     Vec3 origin, double range, Set<LivingEntity> exclude) {
        AABB box = new AABB(origin.x - range, origin.y - range, origin.z - range,
                origin.x + range, origin.y + range, origin.z + range);
        return level.getEntitiesOfClass(LivingEntity.class, box,
                        e -> !exclude.contains(e)
                                && isValidAoETarget(actor, e, null)
                                && e.getBoundingBox().getCenter().distanceToSqr(origin) <= range * range)
                .stream()
                .min(Comparator.comparingDouble(e -> e.getBoundingBox().getCenter().distanceToSqr(origin)))
                .orElse(null);
    }

    @Nullable
    private static LivingEntity resolveActor(@Nonnull BodyRuleContext context) {
        LivingEntity entity = context.entity();
        if (entity != null) {
            return entity;
        }
        RuleDamage damage = context.damage();
        if (damage != null && damage.attacker() instanceof LivingEntity living) {
            return living;
        }
        return null;
    }

    @Nullable
    private static LivingEntity resolvePrimaryVictim(@Nonnull BodyRuleContext context,
                                                     @Nonnull ServerLevel level) {
        RuleDamage damage = context.damage();
        if (damage != null) {
            return damage.victim();
        }
        BodyEvent event = context.rawEvent();
        if (event != null && event.subject() != null) {
            OptionalInt id = PlayerBodySignalRuntime.parseEntitySubject(event.subject());
            if (id.isPresent()) {
                Entity e = level.getEntity(id.getAsInt());
                if (e instanceof LivingEntity living) {
                    return living;
                }
            }
        }
        return null;
    }

    private static boolean isValidAoETarget(@Nonnull LivingEntity actor,
                                            @Nonnull LivingEntity candidate,
                                            @Nullable LivingEntity primaryTarget) {
        if (!candidate.isAlive() || candidate.isRemoved() || candidate == actor
                || candidate.isSpectator() || !candidate.isPickable()
                || actor.isAlliedTo(candidate) || candidate.isPassengerOfSameVehicle(actor)) {
            return false;
        }
        if (candidate instanceof ArmorStand || candidate instanceof Villager) {
            return false;
        }
        if (candidate instanceof TamableAnimal tamable && tamable.isTame() && tamable.getOwner() == actor) {
            return false;
        }
        if (candidate.getType().getDescriptionId().contains("arcane_incarnation")) {
            return false;
        }
        if (candidate == primaryTarget) {
            return true;
        }
        if (candidate instanceof Player otherPlayer) {
            if (otherPlayer.isCreative() || otherPlayer.isSpectator()) {
                return false;
            }
            return !(actor instanceof Player p) || p.canHarmPlayer(otherPlayer);
        }
        if (actor instanceof Monster) {
            return (candidate instanceof Mob mob && mob.getTarget() == actor);
        }
        if (candidate instanceof Enemy) {
            return true;
        }
        if (candidate instanceof Mob mob && mob.getTarget() == actor) {
            return true;
        }
        for (String tag : candidate.getTags()) {
            if (tag.contains("conquest")) {
                return true;
            }
        }
        return false;
    }

    private static double finiteOr(double value, double fallback) {
        return Double.isFinite(value) ? value : fallback;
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
