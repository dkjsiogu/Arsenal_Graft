package com.arsenalgraft.combat;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nonnull;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Predicts near-term projectile threats before the damage event fallback fires. */
public final class BodyThreatPredictionHandler {
    private static final double PROJECTILE_SCAN_RANGE = 10.0;
    private static final double PROJECTILE_REACTION_MARGIN = 0.85;
    private static final double PROJECTILE_PREDICTION_TICKS = 12.0;
    private static final double MIN_PROJECTILE_SPEED_SQR = 0.01;
    private static final double PROJECTILE_IMPACT_SCALE = 3.0;
    private static final double MIN_PROJECTILE_IMPACT = 1.0;
    private static final double MAX_PROJECTILE_IMPACT = 6.0;
    private static final double MELEE_SCAN_RANGE = 4.25;
    private static final double MELEE_REACTION_MARGIN = 0.6;
    private static final double MELEE_BASE_REACH = 2.0;
    private static final double MELEE_IMPACT_STRENGTH = 2.5;
    private static final long MELEE_PREDICTION_COOLDOWN_TICKS = 18L;
    /** 预判记录保留时长(远超 18t 冷却窗口;过期条目对 wasPredictedAttack 语义上也不再相关)。 */
    private static final long PREDICTION_RETENTION_TICKS = 200L;
    /** 摊销清扫间隔:每次写入计数,倒计数归零时全表扫一遍过期条目。 */
    private static final long PREDICTION_SWEEP_INTERVAL = 512L;
    private static final Map<UUID, Integer> LAST_PREDICTED_PROJECTILES = new ConcurrentHashMap<>();
    private static final Map<ThreatKey, Long> LAST_PREDICTED_ATTACKS = new ConcurrentHashMap<>();
    private static long sweepCountdown = PREDICTION_SWEEP_INTERVAL;

    private BodyThreatPredictionHandler() {
    }

    public static void cleanupPlayer(@Nonnull UUID playerId) {
        LAST_PREDICTED_PROJECTILES.remove(playerId);
        LAST_PREDICTED_ATTACKS.keySet().removeIf(key -> key.playerId().equals(playerId));
    }

    public static boolean wasPredictedProjectile(@Nonnull ServerPlayer player, int projectileId) {
        return LAST_PREDICTED_PROJECTILES.getOrDefault(player.getUUID(), Integer.MIN_VALUE) == projectileId;
    }

    public static boolean wasPredictedAttack(@Nonnull ServerPlayer player, int attackerId) {
        return LAST_PREDICTED_ATTACKS.containsKey(new ThreatKey(player.getUUID(), attackerId));
    }

    /** Scans one player's surroundings; installed-load refresh happens earlier in the SENSE phase. */
    public static void scanPlayer(@Nonnull ServerPlayer player,
                                  @Nonnull Collection<ModificationBodyProfile> profiles,
                                  @Nonnull BodySignalNetwork network) {
        if (PlayerBodySignalRuntime.hasActiveSignalOutput(profiles, BodySignal.INCOMING_PROJECTILE)
                && scanProjectiles(player, profiles, network)) {
            return;
        }
        if (PlayerBodySignalRuntime.hasActiveSignalOutput(profiles, BodySignal.INCOMING_ATTACK)) {
            scanMeleeAttackers(player, profiles, network);
        }
    }

    private static boolean scanProjectiles(@Nonnull ServerPlayer player,
                                           @Nonnull Collection<ModificationBodyProfile> profiles,
                                           @Nonnull BodySignalNetwork network) {
        AABB searchBox = player.getBoundingBox().inflate(PROJECTILE_SCAN_RANGE);
        for (Projectile projectile : player.serverLevel().getEntitiesOfClass(Projectile.class, searchBox,
                projectile -> isPotentialThreat(player, projectile))) {
            double impactStrength = projectileImpactStrength(projectile.getDeltaMovement());
            double incomingStrength = PlayerBodySignalRuntime.recordIncomingThreat(network,
                    BodySignal.INCOMING_PROJECTILE, impactStrength, "magic_targeting",
                    PlayerBodySignalRuntime.subject(projectile));
            double absorbed = PlayerBodySignalRuntime.recordReactiveParry(network, profiles,
                    BodySignal.INCOMING_PROJECTILE, incomingStrength, PlayerBodySignalRuntime.subject(projectile));
            if (absorbed <= 0.0) {
                PlayerBodySignalRuntime.logSnapshot(player, "predicted_projectile");
                continue;
            }

            PlayerBodySignalRuntime.storeAbsorbedImpact(network, profiles, absorbed,
                    PlayerBodySignalRuntime.subject(projectile));
            LAST_PREDICTED_PROJECTILES.put(player.getUUID(), projectile.getId());
            projectile.discard();
            PlayerBodySignalRuntime.logSnapshot(player, "predicted_projectile_parry");
            return true;
        }
        return false;
    }

    private static void scanMeleeAttackers(@Nonnull ServerPlayer player,
                                           @Nonnull Collection<ModificationBodyProfile> profiles,
                                           @Nonnull BodySignalNetwork network) {
        long currentTick = player.level().getGameTime();
        AABB searchBox = player.getBoundingBox().inflate(MELEE_SCAN_RANGE);
        for (Mob attacker : player.serverLevel().getEntitiesOfClass(Mob.class, searchBox,
                attacker -> isPotentialMeleeThreat(player, attacker, currentTick))) {
            String subject = PlayerBodySignalRuntime.subject(attacker);
            double incomingStrength = PlayerBodySignalRuntime.recordIncomingThreat(network,
                    BodySignal.INCOMING_ATTACK, MELEE_IMPACT_STRENGTH, "magic_targeting", subject);
            double absorbed = PlayerBodySignalRuntime.recordReactiveParry(network, profiles,
                    BodySignal.INCOMING_ATTACK, incomingStrength, subject);
            ThreatKey key = new ThreatKey(player.getUUID(), attacker.getId());
            recordPredictedAttack(key, currentTick);
            if (absorbed <= 0.0) {
                PlayerBodySignalRuntime.logSnapshot(player, "predicted_attack");
                return;
            }

            PlayerBodySignalRuntime.storeAbsorbedImpact(network, profiles, absorbed, subject);
            PlayerBodySignalRuntime.logSnapshot(player, "predicted_attack_parry");
            return;
        }
    }

    /**
     * 记录一次近战预判,并摊销清扫过期条目。
     *
     * <p>key 是"玩家×怪物 entityId",刷怪场长会话里怪物 id 只增(且会被复用),
     * 不清扫会让表单调膨胀、复用 id 误读旧冷却。</p>
     */
    private static void recordPredictedAttack(ThreatKey key, long currentTick) {
        LAST_PREDICTED_ATTACKS.put(key, currentTick);
        if (--sweepCountdown <= 0) {
            sweepCountdown = PREDICTION_SWEEP_INTERVAL;
            LAST_PREDICTED_ATTACKS.entrySet()
                    .removeIf(entry -> currentTick - entry.getValue() > PREDICTION_RETENTION_TICKS);
        }
    }

    private static boolean isPotentialThreat(@Nonnull ServerPlayer player, @Nonnull Projectile projectile) {
        if (!projectile.isAlive() || projectile.isRemoved() || ArrowGrip.reserved(player, projectile)) {
            return false;
        }
        Entity owner = projectile.getOwner();
        if (owner == player || owner != null && owner.isAlliedTo(player)) {
            return false;
        }
        return isProjectilePathThreatening(player.getBoundingBox(), projectile.position(),
                projectile.getDeltaMovement());
    }

    private static boolean isPotentialMeleeThreat(@Nonnull ServerPlayer player, @Nonnull Mob attacker,
                                                  long currentTick) {
        if (!attacker.isAlive() || attacker.isRemoved() || attacker.getTarget() != player) {
            return false;
        }
        ThreatKey key = new ThreatKey(player.getUUID(), attacker.getId());
        Long lastPredicted = LAST_PREDICTED_ATTACKS.get(key);
        if (lastPredicted != null && currentTick - lastPredicted < MELEE_PREDICTION_COOLDOWN_TICKS) {
            return false;
        }
        return attacker.hasLineOfSight(player)
                && isMeleeThreatening(player.getBoundingBox(), attacker.getBoundingBox(), meleeReach(attacker));
    }

    static boolean isProjectilePathThreatening(@Nonnull AABB playerBox, @Nonnull Vec3 projectilePosition,
                                               @Nonnull Vec3 projectileVelocity) {
        if (projectileVelocity.lengthSqr() < MIN_PROJECTILE_SPEED_SQR) {
            return false;
        }
        AABB reactionBox = playerBox.inflate(PROJECTILE_REACTION_MARGIN);
        Vec3 projectedEnd = projectilePosition.add(projectileVelocity.scale(PROJECTILE_PREDICTION_TICKS));
        return reactionBox.clip(projectilePosition, projectedEnd).isPresent();
    }

    static double projectileImpactStrength(@Nonnull Vec3 projectileVelocity) {
        double strength = projectileVelocity.length() * PROJECTILE_IMPACT_SCALE;
        return Math.max(MIN_PROJECTILE_IMPACT, Math.min(MAX_PROJECTILE_IMPACT, strength));
    }

    static boolean isMeleeThreatening(@Nonnull AABB playerBox, @Nonnull AABB attackerBox, double reach) {
        double clampedReach = Math.max(0.0, reach);
        return attackerBox.inflate(clampedReach, MELEE_REACTION_MARGIN, clampedReach)
                .intersects(playerBox.inflate(MELEE_REACTION_MARGIN));
    }

    private static double meleeReach(@Nonnull Mob attacker) {
        return MELEE_BASE_REACH + attacker.getBbWidth();
    }

    private record ThreatKey(UUID playerId, int entityId) {
    }
}
