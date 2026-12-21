package com.arsenalgraft.combat;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.api.TargetMode;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.component.impl.AutoAttackComponent;
import com.arsenalgraft.component.impl.RangedWeaponComponent;
import com.arsenalgraft.entity.ArsenalEntityTypes;
import com.arsenalgraft.entity.GuidedMissileEntity;
import com.arsenalgraft.network.RangedWeaponStatePacket;
import com.arsenalgraft.rift.conquest.ConquestEncounterMechanics;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 把现有攻击输入转换成经过视线、弹药、动力和热量结算的真实武装动作，并承载等级物理形态进化。 */
public final class RangedWeaponRuntime {
    public static final double MAX_WEAPON_LEVEL_GROWTH = 1.32D;
    private static final Map<UUID, Request> REQUESTS = new HashMap<>();

    private RangedWeaponRuntime() {}

    public static boolean hasWeapon(Player player) {
        return ModificationRegistry.getPlayerModifications(player).stream()
                .anyMatch(mod -> mod.isActive() && mod.getComponent(RangedWeaponComponent.TYPE)
                        instanceof RangedWeaponComponent weapon && weapon.isActive());
    }

    public static void request(ServerPlayer player, int preferred, boolean held, boolean release) {
        if (release || !player.isAlive() || !hasWeapon(player)) {
            cleanup(player.getUUID());
            return;
        }
        REQUESTS.put(player.getUUID(), new Request(player.level().dimension(), player.level().getGameTime(), preferred, held));
    }

    public static void cleanup(UUID player) { REQUESTS.remove(player); }

    public static void tick(ServerPlayer player, RangedWeaponComponent weapon) {
        BodySignalNetwork network = PlayerBodySignalRuntime.network(player);
        Request request = REQUESTS.get(player.getUUID());
        AutoAttackComponent chip = CombatIntelligenceController.findAutoAttackComponent(player);
        boolean automatic = chip != null && chip.isEnabled() && chip.isAuraEnabled()
                && chip.getTriggerMode() == AutoAttackComponent.TriggerMode.AUTO;
        boolean held = player.isAlive() && !player.isSpectator() && request != null
                && request.dimension().equals(player.level().dimension())
                && player.level().getGameTime() - request.tick() <= 8 && (request.held() || automatic);
        CombatTargeting.Options options = options(weapon.range(), chip);
        int level = weaponLevel(player, weapon);
        Aim aim = aim(player, weapon, held ? request : null, chip, options);
        double power = strength(network, weapon.resource());
        double heat = strength(network, BodySignal.HEAT);
        int ammo = ammunition(player);
        boolean shot = weapon.advance(held, aim.target() == null ? -1 : aim.target().getId(), power, ammo, heat);
        if (shot) {
            consume(network, weapon.resource(), weapon.powerCost());
            // Lv5 聚束臂炮双散热通道使单发净升温下降，等效过热阈值提升至 ~110
            double effectiveHeat = weapon.kind() == RangedWeaponComponent.Kind.LASER && level >= 5
                    ? weapon.heatPerShot() * 0.72D : weapon.heatPerShot();
            network.addDecayingState(BodySignal.HEAT, effectiveHeat, weapon.kind().name().toLowerCase(java.util.Locale.ROOT), null);
            network.pulse(BodySignal.ATTACK_REQUEST, 1, "ranged_weapon",
                    aim.target() == null ? null : PlayerBodySignalRuntime.subject(aim.target()));
            float damage = scaledDamage(player, weapon);
            if (weapon.kind() == RangedWeaponComponent.Kind.LASER) {
                if (level >= 3) {
                    aim = firePiercingLaser(player, weapon, aim, request, options, damage, level);
                } else if (aim.target() != null) {
                    RuleDamageDealer.dealWithOwnCooldown(player, aim.target(), ArsenalDamageTypes.KINETIC, damage);
                }
                if (player.tickCount % 12 < 4) player.serverLevel().playSound(null, player.blockPosition(),
                        SoundEvents.BEACON_AMBIENT, SoundSource.PLAYERS, 0.35f, 1.8f);
            } else {
                consumeAmmunition(player, weapon.ammunition());
                int salvoCount = level >= 5 ? 7 : (level >= 3 ? 5 : weapon.ammunition());
                List<LivingEntity> targets = chip != null && chip.getTargetMode() == TargetMode.AOE
                        ? CombatTargeting.findTargetsAroundPlayer(player, aim.target().getId(), options)
                        : List.of(aim.target());
                Vec3 forward = Vec3.directionFromRotation(0, player.getYRot());
                Vec3 right = new Vec3(-forward.z, 0, forward.x);
                Vec3 baseMuzzle = muzzle(player, weapon.kind());
                for (int i = 0; i < salvoCount; i++) {
                    LivingEntity target = targets.isEmpty() ? aim.target() : targets.get(i % targets.size());
                    if (level >= 3 && target instanceof Mob mob) {
                        ConquestEncounterMechanics.shatterEliteShield(mob, player, 80);
                    }
                    GuidedMissileEntity missile = new GuidedMissileEntity(ArsenalEntityTypes.GUIDED_MISSILE.get(), player.level());
                    double lateral = (i - (salvoCount - 1) * 0.5D) * 0.22D;
                    double vertical = (i % 2 == 0 ? 0.16D : 0.34D) + (i / 3) * 0.10D;
                    Vec3 origin = baseMuzzle.add(right.scale(lateral)).add(0, vertical * 0.5D, 0);
                    boolean chosen = target == aim.target();
                    missile.launch(player, target, origin, damage,
                            options.targetPlayers() || chosen && target instanceof Player,
                            options.targetNeutralMobs() || chosen && !(target instanceof Player));
                    // Macross 式扇形微弹道展开，随后由制导寻的收束
                    Vec3 arcVel = player.getLookAngle().add(right.scale(lateral * 0.75D)).add(0, 0.24D + vertical * 0.45D, 0)
                            .normalize().scale(0.85D);
                    missile.setDeltaMovement(arcVel);
                    player.serverLevel().addFreshEntity(missile);
                }
                player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.FIREWORK_ROCKET_LAUNCH,
                        SoundSource.PLAYERS, 1.0f, level >= 5 ? 0.55f : 0.65f);
            }
        }
        if (shot || player.tickCount % 4 == 0) sync(player, weapon, aim, power, heat, ammo, shot);
    }

    /** Lv3+ 聚束臂炮：粗光束沿射线直线贯穿最多 3 个目标（Lv5 双肩交叉电离粒子束）。 */
    private static Aim firePiercingLaser(ServerPlayer player, RangedWeaponComponent weapon, Aim baseAim,
                                         Request request, CombatTargeting.Options options, float damage, int level) {
        Vec3 origin = baseAim.origin();
        Vec3 rayDir = baseAim.end().subtract(origin);
        Vec3 dir = rayDir.lengthSqr() > 1e-4 ? rayDir.normalize() : player.getLookAngle();
        Vec3 maxEnd = origin.add(dir.scale(weapon.range()));
        HitResult blockHit = player.level().clip(new ClipContext(origin, maxEnd, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, player));
        Vec3 beamEnd = blockHit.getLocation();

        double beamThickness = level >= 5 ? 0.42D : 0.30D;
        List<LivingEntity> candidates = new ArrayList<>(player.level().getEntitiesOfClass(
                LivingEntity.class, new AABB(origin, beamEnd).inflate(beamThickness + 0.15D),
                entity -> entity != player && entity.isAlive() && entity.isPickable()));
        candidates.sort(Comparator.comparingDouble(entity -> entity.distanceToSqr(origin)));

        int maxPierce = 3;
        int pierced = 0;
        LivingEntity primaryHit = baseAim.target();
        for (LivingEntity target : candidates) {
            if (pierced >= maxPierce) break;
            var clip = target.getBoundingBox().inflate(beamThickness).clip(origin, beamEnd);
            if (clip.isEmpty()) continue;
            boolean aimedByHand = request != null && target.getId() == request.preferred()
                    && CombatTargeting.isValidTarget(player, target, manualOptions(weapon.range()), false);
            if (!aimedByHand && !CombatTargeting.isValidTarget(player, target, options, false)) continue;

            RuleDamageDealer.dealWithOwnCooldown(player, target, ArsenalDamageTypes.KINETIC, damage);
            if (level >= 3) {
                target.igniteForSeconds(2.0F);
            }
            if (primaryHit == null) primaryHit = target;
            pierced++;
        }

        if (level >= 5 && player.tickCount % 2 == 0) {
            // 双肩副联装交叉电离束视觉点缀
            Vec3 altOrigin = muzzle(player, RangedWeaponComponent.Kind.MISSILE);
            Vec3 mid = altOrigin.lerp(beamEnd, 0.5D);
            player.serverLevel().sendParticles(ParticleTypes.ELECTRIC_SPARK, mid.x, mid.y, mid.z,
                    4, 0.15, 0.15, 0.15, 0.02);
        }
        return new Aim(origin, beamEnd, primaryHit);
    }

    /** 准星亲手指着的目标不受自动索敌范围限制。 */
    private static CombatTargeting.Options manualOptions(double range) {
        return options(range, null);
    }

    private static CombatTargeting.Options options(double range, AutoAttackComponent chip) {
        boolean configured = chip != null && chip.isEnabled() && chip.isAuraEnabled();
        return new CombatTargeting.Options(range, !configured || chip.canTargetPlayers(),
                !configured || chip.canTargetNeutralMobs(), 144, 24, 12, 6, CombatTargeting.LineOfSightMode.VANILLA);
    }

    private static Aim aim(ServerPlayer player, RangedWeaponComponent weapon, Request request,
                           AutoAttackComponent chip, CombatTargeting.Options options) {
        Vec3 eye = player.getEyePosition();
        Vec3 destination = eye.add(player.getLookAngle().scale(weapon.range()));
        if (request != null && chip != null && chip.isEnabled() && chip.isAuraEnabled()) {
            LivingEntity target = CombatTargeting.findLockCandidate(player, request.preferred(), options);
            if (target != null) destination = target.getBoundingBox().getCenter();
        }
        HitResult eyeHit = player.level().clip(new ClipContext(eye, destination, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, player));
        if (eyeHit.getType() != HitResult.Type.MISS) destination = eyeHit.getLocation();
        Vec3 origin = muzzle(player, weapon.kind());
        HitResult block = player.level().clip(new ClipContext(origin, destination, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, player));
        Vec3 end = block.getLocation();
        LivingEntity nearest = null;
        double distance = origin.distanceToSqr(end);
        for (LivingEntity target : player.level().getEntitiesOfClass(LivingEntity.class,
                new AABB(origin, end).inflate(0.25), entity -> entity != player && entity.isAlive() && entity.isPickable())) {
            var hit = target.getBoundingBox().inflate(0.12).clip(origin, end);
            if (hit.isPresent() && origin.distanceToSqr(hit.get()) < distance) {
                distance = origin.distanceToSqr(hit.get());
                nearest = target;
                destination = hit.get();
            }
        }
        if (nearest == null) return new Aim(origin, end, null);
        boolean aimedByHand = request != null && nearest.getId() == request.preferred()
                && CombatTargeting.isValidTarget(player, nearest, manualOptions(weapon.range()), false);
        return new Aim(origin, destination,
                aimedByHand || CombatTargeting.isValidTarget(player, nearest, options, false) ? nearest : null);
    }

    public static Vec3 muzzle(Player player, RangedWeaponComponent.Kind kind) {
        Vec3 forward = Vec3.directionFromRotation(0, player.getYRot());
        Vec3 right = new Vec3(-forward.z, 0, forward.x);
        double side = kind == RangedWeaponComponent.Kind.LASER ? 0.58 : -0.55;
        double height = kind == RangedWeaponComponent.Kind.LASER ? 1.34 : 1.72;
        return player.position().add(0, height - (player.isCrouching() ? 0.25 : 0), 0)
                .add(right.scale(side)).add(player.getLookAngle().scale(kind == RangedWeaponComponent.Kind.LASER ? 0.6 : 0.15));
    }

    private static int weaponLevel(ServerPlayer player, RangedWeaponComponent weapon) {
        for (InstalledModification mod : ModificationRegistry.getPlayerModifications(player)) {
            if (mod.getComponent(RangedWeaponComponent.TYPE) == weapon) {
                return Math.max(1, mod.getLevel());
            }
        }
        return 1;
    }

    private static float scaledDamage(ServerPlayer player, RangedWeaponComponent weapon) {
        for (InstalledModification mod : ModificationRegistry.getPlayerModifications(player)) {
            if (mod.getComponent(RangedWeaponComponent.TYPE) == weapon) {
                var template = mod.getTemplate();
                double rawGrowth = template == null ? 1.0D : template.getLevelable().growth();
                double effectiveGrowth = rawGrowth > 1.0D ? Math.min(MAX_WEAPON_LEVEL_GROWTH, rawGrowth) : 1.0D;
                return (float) (weapon.damage() * Math.pow(effectiveGrowth, Math.max(0, mod.getLevel() - 1)));
            }
        }
        return weapon.damage();
    }

    public static boolean canDamage(ServerPlayer owner, LivingEntity target, boolean players, boolean neutral) {
        return CombatTargeting.isValidTarget(owner, target, new CombatTargeting.Options(96, players, neutral,
                0, 0, 0, 0, CombatTargeting.LineOfSightMode.VANILLA), false);
    }

    public static double strength(BodySignalNetwork network, BodySignal signal) {
        return network.read(signal).map(value -> value.strength()).orElse(0.0);
    }

    private static void consume(BodySignalNetwork network, BodySignal signal, double amount) {
        var value = network.read(signal).orElseThrow();
        network.setDecayingState(signal, Math.max(0, value.strength() - amount), value.source(), value.subject());
    }

    public static int ammunition(Player player) {
        int count = 0;
        for (var stack : player.getInventory().items) if (stack.is(Items.FIREWORK_ROCKET)) count += stack.getCount();
        return count;
    }

    private static void consumeAmmunition(Player player, int remaining) {
        for (var stack : player.getInventory().items) {
            if (stack.is(Items.FIREWORK_ROCKET)) {
                int used = Math.min(remaining, stack.getCount());
                stack.shrink(used);
                remaining -= used;
                if (remaining == 0) break;
            }
        }
        player.getInventory().setChanged();
    }

    public static void syncIdle(ServerPlayer player, RangedWeaponComponent weapon) {
        Vec3 origin = muzzle(player, weapon.kind());
        sync(player, weapon, new Aim(origin, origin, null), 0, 0, ammunition(player), false);
    }

    private static void sync(ServerPlayer player, RangedWeaponComponent weapon, Aim aim,
                             double power, double heat, int ammo, boolean shot) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, new RangedWeaponStatePacket(player.level().dimension().location(), player.getId(),
                weapon.kind(), weapon.state(), aim.origin(), aim.end(), (float) weapon.charge() / weapon.chargeTicks(),
                (float) power, (float) heat, ammo, shot));
    }

    private record Request(ResourceKey<Level> dimension, long tick, int preferred, boolean held) {}
    private record Aim(Vec3 origin, Vec3 end, LivingEntity target) {}
}
