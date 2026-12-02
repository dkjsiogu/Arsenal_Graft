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
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 把现有攻击输入转换成经过视线、弹药、动力和热量结算的真实武装动作。 */
public final class RangedWeaponRuntime {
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
        Aim aim = aim(player, weapon, held ? request : null, chip, options);
        double power = strength(network, weapon.resource());
        double heat = strength(network, BodySignal.HEAT);
        int ammo = ammunition(player);
        boolean shot = weapon.advance(held, aim.target() == null ? -1 : aim.target().getId(), power, ammo, heat);
        if (shot) {
            consume(network, weapon.resource(), weapon.powerCost());
            network.addDecayingState(BodySignal.HEAT, weapon.heatPerShot(), weapon.kind().name().toLowerCase(java.util.Locale.ROOT), null);
            network.pulse(BodySignal.ATTACK_REQUEST, 1, "ranged_weapon",
                    aim.target() == null ? null : PlayerBodySignalRuntime.subject(aim.target()));
            float damage = scaledDamage(player, weapon);
            if (weapon.kind() == RangedWeaponComponent.Kind.LASER) {
                if (aim.target() != null) {
                    RuleDamageDealer.dealWithOwnCooldown(player, aim.target(), ArsenalDamageTypes.KINETIC, damage);
                }
                if (player.tickCount % 12 < 4) player.serverLevel().playSound(null, player.blockPosition(),
                        SoundEvents.BEACON_AMBIENT, SoundSource.PLAYERS, 0.35f, 1.8f);
            } else {
                consumeAmmunition(player, weapon.ammunition());
                List<LivingEntity> targets = chip != null && chip.getTargetMode() == TargetMode.AOE
                        ? CombatTargeting.findTargetsAroundPlayer(player, aim.target().getId(), options)
                        : List.of(aim.target());
                for (int i = 0; i < weapon.ammunition(); i++) {
                    LivingEntity target = targets.isEmpty() ? aim.target() : targets.get(i % targets.size());
                    GuidedMissileEntity missile = new GuidedMissileEntity(ArsenalEntityTypes.GUIDED_MISSILE.get(), player.level());
                    Vec3 origin = muzzle(player, weapon.kind()).add(0, i * 0.18, 0);
                    boolean chosen = target == aim.target();
                    missile.launch(player, target, origin, damage,
                            options.targetPlayers() || chosen && target instanceof net.minecraft.world.entity.player.Player,
                            options.targetNeutralMobs() || chosen && !(target instanceof net.minecraft.world.entity.player.Player));
                    player.serverLevel().addFreshEntity(missile);
                }
                player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.FIREWORK_ROCKET_LAUNCH,
                        SoundSource.PLAYERS, 1.0f, 0.65f);
            }
        }
        if (shot || player.tickCount % 4 == 0) sync(player, weapon, aim, power, heat, ammo, shot);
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

    private static float scaledDamage(ServerPlayer player, RangedWeaponComponent weapon) {
        for (InstalledModification mod : ModificationRegistry.getPlayerModifications(player)) {
            if (mod.getComponent(RangedWeaponComponent.TYPE) == weapon) {
                return (float) (weapon.damage() * Math.pow(mod.getTemplate().getLevelable().growth(), mod.getLevel() - 1));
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
