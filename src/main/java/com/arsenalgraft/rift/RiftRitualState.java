package com.arsenalgraft.rift;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.resources.ResourceLocation;

/** Canonical server-authored state for the rift warding ritual. */
public record RiftRitualState(
        ResourceLocation dimensionKey,
        RiftRitualRoute route,
        RiftRitualPhase phase,
        int phaseTicks,
        float extractionRate,
        float dimensionDepletion,
        float vesselFill,
        float vesselExposure,
        float governorStability,
        float altarIntegrity,
        int altarHitTicks,
        int maintenanceTicks,
        int backlashThreat,
        int deployedHosts,
        RiftRitualStructure structure
) {
    public static final ResourceLocation OVERWORLD =
            ResourceLocation.fromNamespaceAndPath("minecraft", "overworld");

    public RiftRitualState {
        dimensionKey = dimensionKey == null ? OVERWORLD : dimensionKey;
        route = route == null ? RiftRitualRoute.MECHANICAL : route;
        phase = phase == null ? RiftRitualPhase.INACTIVE : phase;
        phaseTicks = Math.max(0, Math.min(24000, phaseTicks));
        extractionRate = clamp01(extractionRate);
        dimensionDepletion = clamp01(dimensionDepletion);
        vesselFill = clamp01(vesselFill);
        vesselExposure = clamp01(vesselExposure);
        governorStability = clamp01(governorStability);
        altarIntegrity = clamp01(altarIntegrity);
        altarHitTicks = Math.max(0, Math.min(80, altarHitTicks));
        maintenanceTicks = Math.max(0, Math.min(80, maintenanceTicks));
        backlashThreat = Math.max(0, Math.min(99, backlashThreat));
        deployedHosts = Math.max(0, Math.min(32, deployedHosts));
        structure = structure == null ? RiftRitualStructure.NONE : structure;
    }

    public RiftRitualState(ResourceLocation dimensionKey, RiftRitualRoute route,
                           RiftRitualPhase phase, float extractionRate,
                           float dimensionDepletion, float vesselFill,
                           float vesselExposure, float governorStability,
                           float altarIntegrity, int altarHitTicks,
                           int maintenanceTicks, int backlashThreat, int deployedHosts) {
        this(dimensionKey, route, phase, 0, extractionRate, dimensionDepletion,
                vesselFill, vesselExposure, governorStability, altarIntegrity,
                altarHitTicks, maintenanceTicks, backlashThreat, deployedHosts,
                RiftRitualStructure.NONE);
    }

    public RiftRitualState(ResourceLocation dimensionKey, RiftRitualRoute route,
                           RiftRitualPhase phase, int phaseTicks, float extractionRate,
                           float dimensionDepletion, float vesselFill,
                           float vesselExposure, float governorStability,
                           float altarIntegrity, int altarHitTicks,
                           int maintenanceTicks, int backlashThreat, int deployedHosts) {
        this(dimensionKey, route, phase, phaseTicks, extractionRate, dimensionDepletion,
                vesselFill, vesselExposure, governorStability, altarIntegrity,
                altarHitTicks, maintenanceTicks, backlashThreat, deployedHosts,
                RiftRitualStructure.NONE);
    }

    public RiftRitualState(ResourceLocation dimensionKey, RiftRitualRoute route,
                           RiftRitualPhase phase, float extractionRate,
                           float dimensionDepletion, float vesselFill,
                           float vesselExposure, float governorStability,
                           float altarIntegrity, int altarHitTicks,
                           int backlashThreat, int deployedHosts) {
        this(dimensionKey, route, phase, 0, extractionRate, dimensionDepletion,
                vesselFill, vesselExposure, governorStability, altarIntegrity,
                altarHitTicks, 0, backlashThreat, deployedHosts, RiftRitualStructure.NONE);
    }

    public RiftRitualState(ResourceLocation dimensionKey, RiftRitualRoute route,
                           RiftRitualPhase phase, int phaseTicks, float extractionRate,
                           float dimensionDepletion, float vesselFill,
                           float vesselExposure, float governorStability,
                           float altarIntegrity, int altarHitTicks,
                           int backlashThreat, int deployedHosts) {
        this(dimensionKey, route, phase, phaseTicks, extractionRate, dimensionDepletion,
                vesselFill, vesselExposure, governorStability, altarIntegrity,
                altarHitTicks, 0, backlashThreat, deployedHosts, RiftRitualStructure.NONE);
    }

    public RiftRitualState(ResourceLocation dimensionKey, RiftRitualRoute route,
                           RiftRitualPhase phase, float extractionRate,
                           float dimensionDepletion, float vesselFill,
                           float vesselExposure, float governorStability,
                           float altarIntegrity, int backlashThreat, int deployedHosts) {
        this(dimensionKey, route, phase, 0, extractionRate, dimensionDepletion,
                vesselFill, vesselExposure, governorStability, altarIntegrity,
                0, 0, backlashThreat, deployedHosts, RiftRitualStructure.NONE);
    }

    public RiftRitualState(ResourceLocation dimensionKey, RiftRitualRoute route,
                           RiftRitualPhase phase, int phaseTicks, float extractionRate,
                           float dimensionDepletion, float vesselFill,
                           float vesselExposure, float governorStability,
                           float altarIntegrity, int backlashThreat, int deployedHosts) {
        this(dimensionKey, route, phase, phaseTicks, extractionRate, dimensionDepletion,
                vesselFill, vesselExposure, governorStability, altarIntegrity,
                0, 0, backlashThreat, deployedHosts, RiftRitualStructure.NONE);
    }

    public static RiftRitualState inactive(ResourceLocation dimensionKey) {
        return inactive(dimensionKey, RiftRitualStructure.NONE);
    }

    public static RiftRitualState inactive(ResourceLocation dimensionKey, RiftRitualStructure structure) {
        return new RiftRitualState(
                dimensionKey,
                RiftRitualRoute.MECHANICAL,
                RiftRitualPhase.INACTIVE,
                0,
                0.0F,
                0.0F,
                0.0F,
                0.0F,
                0.0F,
                1.0F,
                0,
                0,
                0,
                0,
                structure
        );
    }

    public boolean visible() {
        return phase != RiftRitualPhase.INACTIVE
                || extractionRate > 0.0F
                || dimensionDepletion > 0.0F
                || vesselFill > 0.0F
                || vesselExposure > 0.0F
                || governorStability > 0.0F
                || altarHitTicks > 0
                || maintenanceTicks > 0
                || backlashThreat > 0
                || structure.hasAnyNodes();
    }

    public int routeColor() {
        if (governorStability > 0.20F) {
            return route.primaryColor();
        }
        if (phase.dangerous()) {
            return 0xFFD94A38;
        }
        return route.primaryColor();
    }

    public ResourceLocation packetSafeDimensionKey() {
        return dimensionKey == null
                ? ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "unknown_dimension")
                : dimensionKey;
    }

    private static float clamp01(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) {
            return 0.0F;
        }
        return Math.max(0.0F, Math.min(1.0F, value));
    }
}
