package com.arsenalgraft.body.event.organ;

import javax.annotation.Nonnull;

/**
 * 挖掘路线的数据包调谐常量(替代各器官里的硬编码换算系数)。
 * 默认值即历史平衡值;由 arsenal_body/mine_tuning.json 覆盖。
 */
public final class MineTuning {
    public static final Values DEFAULTS = new Values(
            0.03D, 80.0D,   // mechanical: kinetic scale/cap
            0.02D, 50.0D,   // mechanical: heat scale/cap
            0.03D, 80.0D,   // magic: phase scale/cap
            0.02D, 50.0D,   // magic: arcane scale/cap
            0.04D, 80.0D,   // flesh: biomass scale/cap
            0.01D, 20.0D,   // flesh: hunger scale/cap
            6.0D, 12.0D, 18.0D); // currency per radius, base radius, max radius

    private static volatile Values values = DEFAULTS;

    private MineTuning() {
    }

    public static double mechanicalKineticScale() {
        return values.mechanicalKineticScale();
    }

    public static double mechanicalKineticCap() {
        return values.mechanicalKineticCap();
    }

    public static double mechanicalHeatScale() {
        return values.mechanicalHeatScale();
    }

    public static double mechanicalHeatCap() {
        return values.mechanicalHeatCap();
    }

    public static double magicPhaseScale() {
        return values.magicPhaseScale();
    }

    public static double magicPhaseCap() {
        return values.magicPhaseCap();
    }

    public static double magicArcaneScale() {
        return values.magicArcaneScale();
    }

    public static double magicArcaneCap() {
        return values.magicArcaneCap();
    }

    public static double fleshBiomassScale() {
        return values.fleshBiomassScale();
    }

    public static double fleshBiomassCap() {
        return values.fleshBiomassCap();
    }

    public static double fleshHungerScale() {
        return values.fleshHungerScale();
    }

    public static double fleshHungerCap() {
        return values.fleshHungerCap();
    }

    public static double currencyPerRadius() {
        return values.currencyPerRadius();
    }

    public static double baseRadius() {
        return values.baseRadius();
    }

    public static double maxRadius() {
        return values.maxRadius();
    }

    public static void accept(@Nonnull Values next) {
        values = next.sanitized();
    }

    public static void reset() {
        values = DEFAULTS;
    }

    public record Values(double mechanicalKineticScale, double mechanicalKineticCap,
                         double mechanicalHeatScale, double mechanicalHeatCap,
                         double magicPhaseScale, double magicPhaseCap,
                         double magicArcaneScale, double magicArcaneCap,
                         double fleshBiomassScale, double fleshBiomassCap,
                         double fleshHungerScale, double fleshHungerCap,
                         double currencyPerRadius, double baseRadius, double maxRadius) {
        private Values sanitized() {
            return new Values(
                    nonNegative(mechanicalKineticScale, DEFAULTS.mechanicalKineticScale),
                    nonNegative(mechanicalKineticCap, DEFAULTS.mechanicalKineticCap),
                    nonNegative(mechanicalHeatScale, DEFAULTS.mechanicalHeatScale),
                    nonNegative(mechanicalHeatCap, DEFAULTS.mechanicalHeatCap),
                    nonNegative(magicPhaseScale, DEFAULTS.magicPhaseScale),
                    nonNegative(magicPhaseCap, DEFAULTS.magicPhaseCap),
                    nonNegative(magicArcaneScale, DEFAULTS.magicArcaneScale),
                    nonNegative(magicArcaneCap, DEFAULTS.magicArcaneCap),
                    nonNegative(fleshBiomassScale, DEFAULTS.fleshBiomassScale),
                    nonNegative(fleshBiomassCap, DEFAULTS.fleshBiomassCap),
                    nonNegative(fleshHungerScale, DEFAULTS.fleshHungerScale),
                    nonNegative(fleshHungerCap, DEFAULTS.fleshHungerCap),
                    nonNegative(currencyPerRadius, DEFAULTS.currencyPerRadius),
                    nonNegative(baseRadius, DEFAULTS.baseRadius),
                    nonNegative(maxRadius, DEFAULTS.maxRadius)
            );
        }

        private static double nonNegative(double value, double fallback) {
            return Double.isFinite(value) && value >= 0.0D ? value : fallback;
        }
    }
}
