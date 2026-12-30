package com.arsenalgraft.rift.conquest;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.body.BodyHostProfile;
import com.arsenalgraft.body.BodyResource;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.body.genetic.GeneticRuntime;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.combat.ArsenalDamageTypes;
import com.arsenalgraft.combat.RangedWeaponRuntime;
import com.arsenalgraft.combat.RuleDamageDealer;
import com.arsenalgraft.component.impl.GeneticComponent;
import com.arsenalgraft.component.impl.HeterograftComponent;
import com.arsenalgraft.component.impl.InventoryComponent;
import com.arsenalgraft.entity.BodyHostEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.Collection;
import java.util.EnumMap;
import java.util.List;

/** 维度献祭法则级物理特权：取代旧版纯 ×4 面板乘区，改写能量、重力、耐久、空间与虚空边界。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class WorldPartBenefits {
    private static final ResourceLocation LEGACY_HEALTH = ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "world_part_health");
    private static final ResourceLocation KNOCKBACK = ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "world_part_knockback");
    private static final String HOVER = "ArsenalWorldPartHover";
    private static final String SCULK_BLINK_READY_KEY = "ArsenalSculkBlinkReadyAt";
    private static final String BLAZE_PILLAR_READY_KEY = "ArsenalBlazePillarReadyAt";
    private static final String CHORUS_ECHO_READY_KEY = "ArsenalChorusEchoReadyAt";
    private static final String CHORUS_WARD_READY_KEY = "ArsenalChorusWardReadyAt";

    private static final ThreadLocal<Boolean> IN_WORLD_PART_EFFECT = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private WorldPartBenefits() {}

    public static Collection<InstalledModification> modifications(LivingEntity entity) {
        if (entity instanceof Player player) return player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getAllModifications();
        if (entity instanceof BodyHostEntity host) return host.modificationInventory().getAllModifications();
        return List.of();
    }

    public static boolean active(LivingEntity entity, String... parts) {
        return active(modifications(entity), parts);
    }

    public static boolean active(Collection<InstalledModification> mods, String... parts) {
        for (InstalledModification mod : mods) {
            if (!mod.isActive()) continue;
            for (String part : parts) if (part.equals(mod.worldPart())) return true;
        }
        return false;
    }

    /** 远古残骸献祭：超临界无热引擎提供 2.0× 引擎输出功率（废热每 tick 归零）。 */
    public static double engine(LivingEntity entity) {
        return active(entity, "ancient_debris") ? 2.0D : 1.0D;
    }

    /** 移除旧版 ×4 固定治疗倍率，保持原值。 */
    public static float fixedHealing(LivingEntity entity) {
        return 1.0F;
    }

    /** 潜影贝献祭（折叠口袋维度）：身体四项负载容量翻倍（×2，取代旧 ×4）。 */
    public static BodyHostProfile capacity(BodyHostProfile base, Collection<InstalledModification> mods) {
        if (!active(mods, "shulker_life")) return base;
        var capacity = new EnumMap<BodyResource, Integer>(BodyResource.class);
        base.capacity().forEach((key, value) -> capacity.put(key, Math.multiplyExact(value, 2)));
        return new BodyHostProfile(base.type(), base.controlMode(), capacity, base.slots());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.isCanceled()) return;
        LivingEntity victim = event.getEntity();

        // 熔核等离子体：完全免疫一切火焰与熔岩伤害
        if (event.getSource().is(DamageTypeTags.IS_FIRE) && active(victim, "blaze_life")) {
            victim.clearFire();
            event.setCanceled(true);
            return;
        }

        // 金刚石相变镀层：攻击直接击穿首领与精英的谐振岩壳与脉冲护盾
        if (!victim.level().isClientSide && event.getSource().getEntity() instanceof LivingEntity attacker
                && active(attacker, "diamond_vein")) {
            if (attacker instanceof Player player) {
                repairAllMountedWeapons(player);
            }
            if (victim instanceof Mob mob) {
                ConquestEncounterMechanics.shatterEliteShield(mob, attacker, 140);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onDamagePost(LivingDamageEvent.Post event) {
        if (IN_WORLD_PART_EFFECT.get() || event.getNewDamage() <= 0.0F) return;
        LivingEntity victim = event.getEntity();
        if (!(victim.level() instanceof ServerLevel serverLevel)) return;

        // 紫颂相位护体：受击跌破 35% 生命时自动激发相位抗性护体
        if (victim instanceof ServerPlayer hurtPlayer && hurtPlayer.isAlive()
                && hurtPlayer.getHealth() <= hurtPlayer.getMaxHealth() * 0.35F
                && active(hurtPlayer, "chorus_growth")) {
            long now = serverLevel.getGameTime();
            if (now >= hurtPlayer.getPersistentData().getLong(CHORUS_WARD_READY_KEY)) {
                hurtPlayer.getPersistentData().putLong(CHORUS_WARD_READY_KEY, now + 120L);
                hurtPlayer.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 60, 1, true, true));
                serverLevel.sendParticles(ParticleTypes.PORTAL, hurtPlayer.getX(), hurtPlayer.getY() + 1.0,
                        hurtPlayer.getZ(), 24, 0.4, 0.6, 0.4, 0.25);
                serverLevel.playSound(null, hurtPlayer.blockPosition(), SoundEvents.CHORUS_FRUIT_TELEPORT,
                        SoundSource.PLAYERS, 0.75F, 1.35F);
            }
        }

        if (!(event.getSource().getEntity() instanceof ServerPlayer attacker) || attacker == victim) return;
        long now = serverLevel.getGameTime();

        // 熔核等离子体：近战/法术命中喷发熔岩火柱（2.5m 范围 +18 火焰伤害，15 tick 内置冷却）
        if (active(attacker, "blaze_life") && now >= attacker.getPersistentData().getLong(BLAZE_PILLAR_READY_KEY)) {
            attacker.getPersistentData().putLong(BLAZE_PILLAR_READY_KEY, now + 15L);
            eruptBlazePillar(serverLevel, attacker, victim);
        }

        // 紫颂相位回响：攻击激荡虚空折跃余震（25 tick 内置冷却）
        if (active(attacker, "chorus_growth") && now >= attacker.getPersistentData().getLong(CHORUS_ECHO_READY_KEY)) {
            attacker.getPersistentData().putLong(CHORUS_ECHO_READY_KEY, now + 25L);
            triggerChorusEcho(serverLevel, attacker, victim);
        }
    }

    private static void eruptBlazePillar(ServerLevel level, ServerPlayer attacker, LivingEntity primary) {
        Vec3 pos = primary.position();
        for (int step = 0; step < 5; step++) {
            level.sendParticles(ParticleTypes.LAVA, pos.x, pos.y + 0.3 + step * 0.65, pos.z,
                    4, 0.35, 0.2, 0.35, 0.02);
            level.sendParticles(ParticleTypes.FLAME, pos.x, pos.y + 0.2 + step * 0.65, pos.z,
                    8, 0.45, 0.25, 0.45, 0.04);
        }
        level.playSound(null, primary.blockPosition(), SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 0.85F, 0.85F);

        IN_WORLD_PART_EFFECT.set(Boolean.TRUE);
        try {
            AABB area = new AABB(pos, pos).inflate(2.5D, 2.5D, 2.5D);
            for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, area,
                    e -> e.isAlive() && RangedWeaponRuntime.canDamage(attacker, e, e == primary, e == primary))) {
                if (target.position().distanceToSqr(pos) > 2.5D * 2.5D) continue;
                target.igniteForSeconds(4.0F);
                target.hurt(level.damageSources().inFire(), 18.0F);
            }
        } finally {
            IN_WORLD_PART_EFFECT.set(Boolean.FALSE);
        }
    }

    private static void triggerChorusEcho(ServerLevel level, ServerPlayer attacker, LivingEntity primary) {
        Vec3 center = primary.getBoundingBox().getCenter();
        level.sendParticles(ParticleTypes.END_ROD, center.x, center.y, center.z, 14, 0.5, 0.5, 0.5, 0.06);
        level.sendParticles(ParticleTypes.PORTAL, center.x, center.y, center.z, 18, 0.6, 0.5, 0.6, 0.2);
        level.playSound(null, primary.blockPosition(), SoundEvents.CHORUS_FRUIT_TELEPORT, SoundSource.PLAYERS, 0.6F, 1.45F);

        IN_WORLD_PART_EFFECT.set(Boolean.TRUE);
        try {
            AABB area = new AABB(center, center).inflate(2.5D);
            for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, area,
                    e -> e.isAlive() && RangedWeaponRuntime.canDamage(attacker, e, e == primary, e == primary))) {
                RuleDamageDealer.dealWithOwnCooldown(attacker, target, ArsenalDamageTypes.ARCANE, 14.0F);
            }
        } finally {
            IN_WORLD_PART_EFFECT.set(Boolean.FALSE);
        }
    }

    @SubscribeEvent
    public static void playerTick(PlayerTickEvent.Pre event) {
        Player player = event.getEntity();
        refresh(player);
        if (!player.isAlive()) return;

        // 熔核等离子体：双端熔岩推进加速与灭火
        if (active(player, "blaze_life")) {
            if (player.getRemainingFireTicks() > 0) player.clearFire();
            if (player.isInLava()) {
                Vec3 v = player.getDeltaMovement();
                double horiz = Math.hypot(v.x, v.z);
                if (horiz > 0.005D && horiz < 0.55D) {
                    double lift = !player.isShiftKeyDown() && (v.y > 0.01D || player.getXRot() < -18.0F) ? 0.07D : 0.015D;
                    player.setDeltaMovement(v.x * 1.45D, Math.min(0.32D, v.y + lift), v.z * 1.45D);
                }
            }
        }

        if (!(player instanceof ServerPlayer serverPlayer)) return;
        ServerLevel level = serverPlayer.serverLevel();
        Collection<InstalledModification> mods = modifications(serverPlayer);

        // 超临界无热引擎：每 tick 清零全身机械热量
        if (active(mods, "ancient_debris")) {
            BodySignalNetwork network = PlayerBodySignalRuntime.network(serverPlayer);
            if (network != null) {
                network.clear(BodySignal.HEAT);
            }
        }

        // 金刚石相变镀层：每 10 tick 维护主手、副手及所有机械臂武器耐久满值
        if (serverPlayer.tickCount % 10 == 0 && active(mods, "diamond_vein")) {
            repairAllMountedWeapons(serverPlayer);
        }

        // 反刍永动胃囊：每 20 tick 锁满饥饿值 20 与饱和度 >= 12，净化基因代谢疲劳债务与排异应变
        if (serverPlayer.tickCount % 20 == 0 && active(mods, "bovine_life")) {
            FoodData food = serverPlayer.getFoodData();
            if (food.getFoodLevel() < 20 || food.getSaturationLevel() < 12.0F) {
                food.eat(20, 0.6F);
            }
            for (GeneticComponent.Kind kind : GeneticComponent.Kind.values()) {
                GeneticComponent gene = GeneticRuntime.component(serverPlayer, kind);
                if (gene != null) {
                    for (int i = 0; i < 40 && (gene.debt() > 0.0F || gene.injuryTicks() > 0); i++) {
                        gene.advance(true, true);
                    }
                }
            }
            BodySignalNetwork network = PlayerBodySignalRuntime.network(serverPlayer);
            if (network != null) {
                network.read(BodySignal.REJECTION).ifPresent(val -> {
                    if ("cellular_reconstruction".equals(val.source()) || "genetic_strike".equals(val.source())) {
                        network.clear(BodySignal.REJECTION);
                    }
                });
            }
        }

        // 熔核等离子体：常驻抗火状态
        if (serverPlayer.tickCount % 20 == 0 && active(mods, "blaze_life")) {
            serverPlayer.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 60, 0, true, false, false));
        }

        // 亡魂引力锚：清除浮空，每 10 tick 强制下拽 12 格内空中敌对生物并施加迟缓 I
        if (active(mods, "soul_sand")) {
            if (serverPlayer.hasEffect(MobEffects.LEVITATION)) {
                serverPlayer.removeEffect(MobEffects.LEVITATION);
            }
            if (serverPlayer.tickCount % 10 == 0) {
                pullAirborneHostilesDown(level, serverPlayer);
            }
        }

        // 折叠口袋维度：随身平复临床排异峰值并提供轻度补给稳态
        if (serverPlayer.tickCount % 20 == 0 && active(mods, "shulker_life")) {
            BodySignalNetwork network = PlayerBodySignalRuntime.network(serverPlayer);
            if (network != null) {
                network.read(BodySignal.REJECTION).ifPresent(val -> {
                    if ("clinical_surgery".equals(val.source())) {
                        network.clear(BodySignal.REJECTION);
                    }
                });
            }
            if (serverPlayer.tickCount % 80 == 0 && serverPlayer.getFoodData().getFoodLevel() < 20) {
                serverPlayer.getFoodData().eat(1, 0.5F);
            }
        }

        // 回声空间折叠：潜行 + 疾跑触发最多 20 格视线相位瞬移与幽匿音爆波（60 tick 冷却）
        if (serverPlayer.isShiftKeyDown() && serverPlayer.isSprinting() && active(mods, "sculk_memory")) {
            trySculkPhaseBlink(level, serverPlayer);
        }
    }

    private static void repairAllMountedWeapons(Player player) {
        repairStack(player.getMainHandItem());
        repairStack(player.getOffhandItem());
        for (InstalledModification mod : modifications(player)) {
            if (!mod.isActive()) continue;
            for (var comp : mod.getComponents().values()) {
                if (comp instanceof HeterograftComponent hetero) {
                    for (var held : hetero.getAllHeldItems()) {
                        repairStack(held.item());
                    }
                } else if (comp instanceof InventoryComponent inv) {
                    for (int i = 0; i < inv.getSlotCount(); i++) {
                        repairStack(inv.getItem(i));
                    }
                }
            }
        }
    }

    private static void repairStack(ItemStack stack) {
        if (!stack.isEmpty() && stack.isDamageableItem() && stack.getDamageValue() > 0) {
            stack.setDamageValue(0);
        }
    }

    private static void pullAirborneHostilesDown(ServerLevel level, ServerPlayer player) {
        AABB range = player.getBoundingBox().inflate(12.0D);
        for (Mob mob : level.getEntitiesOfClass(Mob.class, range,
                m -> m.isAlive() && RangedWeaponRuntime.canDamage(player, m, false, false))) {
            if (mob.distanceToSqr(player) > 144.0D) continue;
            mob.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 35, 0, true, false));
            if (!mob.onGround()) {
                Vec3 v = mob.getDeltaMovement();
                mob.setDeltaMovement(v.x * 0.8D, Math.min(v.y - 0.35D, -0.35D), v.z * 0.8D);
                mob.hurtMarked = true;
                level.sendParticles(ParticleTypes.SOUL, mob.getX(), mob.getY() + 0.5, mob.getZ(),
                        2, 0.2, 0.2, 0.2, 0.01);
            }
        }
    }

    private static void trySculkPhaseBlink(ServerLevel level, ServerPlayer player) {
        long now = level.getGameTime();
        if (now < player.getPersistentData().getLong(SCULK_BLINK_READY_KEY)) return;

        Vec3 start = player.position();
        Vec3 look = player.getLookAngle().normalize();
        Vec3 destination = null;

        // 从远到近搜索视线射线上可容身的安全空气落点（支持穿墙相位折叠）
        for (int step = 20; step >= 3; step--) {
            Vec3 candidate = start.add(look.scale(step));
            BlockPos feet = BlockPos.containing(candidate);
            if (!level.hasChunkAt(feet) || candidate.y <= level.getMinBuildHeight() + 1) continue;
            AABB movedBox = player.getBoundingBox().move(candidate.subtract(start));
            if (level.noCollision(player, movedBox)) {
                destination = candidate;
                break;
            }
            // 允许向上微调 1 格登上台阶/坡面
            Vec3 steppedUp = candidate.add(0, 1.0, 0);
            if (level.noCollision(player, player.getBoundingBox().move(steppedUp.subtract(start)))) {
                destination = steppedUp;
                break;
            }
        }
        if (destination == null) return;

        player.getPersistentData().putLong(SCULK_BLINK_READY_KEY, now + 60L);
        level.sendParticles(ParticleTypes.SCULK_SOUL, start.x, start.y + 1.0, start.z, 12, 0.3, 0.5, 0.3, 0.03);
        level.sendParticles(ParticleTypes.SONIC_BOOM,
                (start.x + destination.x) * 0.5, (start.y + destination.y) * 0.5 + 1.0, (start.z + destination.z) * 0.5,
                1, 0, 0, 0, 0);

        player.teleportTo(level, destination.x, destination.y, destination.z, player.getYRot(), player.getXRot());
        player.fallDistance = 0.0F;

        level.sendParticles(ParticleTypes.SONIC_BOOM, destination.x, destination.y + 1.0, destination.z, 2, 0.35, 0.2, 0.35, 0.0);
        level.sendParticles(ParticleTypes.SCULK_SOUL, destination.x, destination.y + 0.8, destination.z, 20, 0.8, 0.4, 0.8, 0.05);
        level.playSound(null, BlockPos.containing(destination), SoundEvents.WARDEN_SONIC_BOOM,
                SoundSource.PLAYERS, 0.5F, 1.15F);

        IN_WORLD_PART_EFFECT.set(Boolean.TRUE);
        try {
            AABB shockArea = new AABB(destination, destination).inflate(4.5D, 3.0D, 4.5D);
            for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, shockArea,
                    e -> e.isAlive() && e != player && RangedWeaponRuntime.canDamage(player, e, false, false))) {
                Vec3 offset = target.position().subtract(destination);
                if (offset.lengthSqr() > 4.5D * 4.5D) continue;
                if (target instanceof Mob mob) {
                    ConquestEncounterMechanics.shatterEliteShield(mob, player, 100);
                }
                RuleDamageDealer.dealWithOwnCooldown(player, target, ArsenalDamageTypes.ARCANE, 45.0F);
                target.knockback(1.25D, -offset.x, -offset.z);
            }
        } finally {
            IN_WORLD_PART_EFFECT.set(Boolean.FALSE);
        }
    }

    /** 献祭提交也直接调用，悬浮、虚空托底与抗击退必须早于维度方块的删除。 */
    public static void refresh(LivingEntity body) {
        if (!body.level().isClientSide) {
            // 清理旧版 ×4 最大生命修饰符，杜绝生命值指数膨胀，同时按比例保留伤势
            var max = body.getAttribute(Attributes.MAX_HEALTH);
            if (max != null && max.hasModifier(LEGACY_HEALTH)) {
                float oldMax = body.getMaxHealth();
                float oldHealth = body.getHealth();
                max.removeModifier(LEGACY_HEALTH);
                com.arsenalgraft.combat.CombatSurvivalScaling.preserveHealthRatio(body, oldMax, oldHealth);
            }
            var resistance = body.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
            boolean grounded = active(body, "soul_sand");
            if (resistance != null && grounded != resistance.hasModifier(KNOCKBACK)) {
                if (grounded) resistance.addTransientModifier(new AttributeModifier(KNOCKBACK, 1, AttributeModifier.Operation.ADD_VALUE));
                else resistance.removeModifier(KNOCKBACK);
            }
        }

        boolean hover = body.isAlive() && active(body, "end_stone");
        var state = body.getPersistentData();
        if (hover) {
            if (!state.contains(HOVER)) state.putBoolean(HOVER, body.isNoGravity());
            body.setNoGravity(true);
            if (body.isShiftKeyDown()) body.setDeltaMovement(body.getDeltaMovement().x, -0.16, body.getDeltaMovement().z);
            else if (body.getDeltaMovement().y < 0) body.setDeltaMovement(body.getDeltaMovement().multiply(1, 0, 1));
            body.fallDistance = 0;
            body.setOnGround(!body.isShiftKeyDown());

            // 虚空托底主权：跌破世界最小建筑高度 - 2 时立刻反重力弹回安全高度并赋予缓降
            int minY = body.level().getMinBuildHeight();
            if (!body.level().isClientSide && body.getY() < minY - 2) {
                double safeY = minY + 24.0D;
                body.fallDistance = 0.0F;
                body.setDeltaMovement(body.getDeltaMovement().x * 0.2D, 0.35D, body.getDeltaMovement().z * 0.2D);
                if (body instanceof ServerPlayer sp) {
                    sp.teleportTo(sp.serverLevel(), sp.getX(), safeY, sp.getZ(), sp.getYRot(), sp.getXRot());
                    sp.displayClientMessage(Component.translatable("message.arsenalgraft.world_part.void_rescue"), true);
                } else {
                    body.teleportTo(body.getX(), safeY, body.getZ());
                }
                body.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 200, 0, true, true));
                if (body.level() instanceof ServerLevel serverLevel) {
                    serverLevel.sendParticles(ParticleTypes.PORTAL, body.getX(), safeY + 1.0, body.getZ(),
                            48, 0.8, 1.0, 0.8, 0.35);
                    serverLevel.sendParticles(ParticleTypes.END_ROD, body.getX(), safeY + 0.5, body.getZ(),
                            20, 0.6, 0.4, 0.6, 0.08);
                    serverLevel.playSound(null, body.blockPosition(), SoundEvents.ENDERMAN_TELEPORT,
                            SoundSource.PLAYERS, 1.0F, 0.85F);
                }
            }
        } else if (state.contains(HOVER)) {
            body.setNoGravity(state.getBoolean(HOVER));
            state.remove(HOVER);
        }
    }
}
