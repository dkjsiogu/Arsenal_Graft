package com.arsenalgraft.combat;

import javax.annotation.Nonnull;

/** Datapack-backed combat constants; defaults preserve the legacy combat math. */
public final class CombatTuning {
    public static final Values DEFAULTS = new Values(0.4D, 4.0D, 1.5D, 12.0D);

    private static volatile Values values = DEFAULTS;

    private CombatTuning() {}

    public static double meleeParryRatio() {
        return values.meleeParryRatio();
    }

    public static double maxMeleeParry() {
        return values.maxMeleeParry();
    }

    public static double storedImpactDamageMultiplier() {
        return values.storedImpactDamageMultiplier();
    }

    public static double maxStoredImpactDamage() {
        return values.maxStoredImpactDamage();
    }

    public static void accept(@Nonnull Values next) {
        values = next.sanitized();
    }

    public static void reset() {
        values = DEFAULTS;
    }

    public record Values(double meleeParryRatio,
                         double maxMeleeParry,
                         double storedImpactDamageMultiplier,
                         double maxStoredImpactDamage) {
        private Values sanitized() {
            return new Values(
                    nonNegative(meleeParryRatio, DEFAULTS.meleeParryRatio),
                    nonNegative(maxMeleeParry, DEFAULTS.maxMeleeParry),
                    nonNegative(storedImpactDamageMultiplier, DEFAULTS.storedImpactDamageMultiplier),
                    nonNegative(maxStoredImpactDamage, DEFAULTS.maxStoredImpactDamage)
            );
        }

        private static double nonNegative(double value, double fallback) {
            return Double.isFinite(value) && value >= 0.0D ? value : fallback;
        }
    }
}
