package com.arsenalgraft.combat;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/** Applies stored-impact follow-up damage after a real secondary hit. */
public final class StoredImpactFollowUp {
    private StoredImpactFollowUp() {
    }

    public static float bonusDamage(double storedImpact) {
        if (!Double.isFinite(storedImpact) || storedImpact <= 0.0D) {
            return 0.0F;
        }
        return (float) Math.min(CombatTuning.maxStoredImpactDamage(),
                storedImpact * CombatTuning.storedImpactDamageMultiplier());
    }

    public static boolean applyDamage(@Nonnull LivingEntity attacker,
                                      @Nullable LivingEntity target,
                                      double storedImpact) {
        if (target == null || !target.isAlive()) {
            return false;
        }
        float damage = bonusDamage(storedImpact);
        if (damage <= 0.0F) {
            return false;
        }

        if (attacker instanceof ServerPlayer player) {
            boolean[] didDamage = {false};
            MultiWeaponAttackHandler.runSecondaryAttack(player,
                    () -> didDamage[0] = hurtWithWindow(attacker, target, damage));
            if (didDamage[0]) {
                // 蓄能重击命中 → 战斗浮字(服务端事件)。
                com.arsenalgraft.network.BodySignalEventPacket.send(player,
                        com.arsenalgraft.network.BodySignalEventPacket.EventKind.STORED_IMPACT_ATTACK, damage);
            }
            return didDamage[0];
        }
        return hurtWithWindow(attacker, target, damage);
    }

    private static boolean hurtWithWindow(LivingEntity attacker, LivingEntity target, float damage) {
        try (VanillaSecondaryAttackExecutor.ConcurrentDamageWindow damageWindow =
                     VanillaSecondaryAttackExecutor.ConcurrentDamageWindow.capture(target)) {
            damageWindow.openHit();
            boolean accepted = target.hurt(sourceFor(attacker), damage);
            damageWindow.captureHitResult();
            return accepted && damageWindow.didHit();
        }
    }

    private static DamageSource sourceFor(LivingEntity attacker) {
        if (attacker instanceof ServerPlayer player) {
            return player.damageSources().playerAttack(player);
        }
        return attacker.damageSources().mobAttack(attacker);
    }
}
