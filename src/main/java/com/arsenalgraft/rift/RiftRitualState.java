package com.arsenalgraft.rift;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.resources.ResourceLocation;

/** Canonical server-authored state for the rift warding ritual. */
public record RiftRitualState(
        ResourceLocation dimensionKey,
        RiftRitualRoute route,
        RiftRitualPhase phase,
        float extractionRate,
        float dimensionDepletion,
        float vesselFill,
        float altarIntegrity,
        int backlashThreat,
        int deployedHosts
) {
    public static final ResourceLocation OVERWORLD =
            ResourceLocation.fromNamespaceAndPath("minecraft", "overworld");

    public RiftRitualState {
        dimensionKey = dimensionKey == null ? OVERWORLD : dimensionKey;
        route = route == null ? RiftRitualRoute.MECHANICAL : route;
        phase = phase == null ? RiftRitualPhase.INACTIVE : phase;
        extractionRate = clamp01(extractionRate);
        dimensionDepletion = clamp01(dimensionDepletion);
        vesselFill = clamp01(vesselFill);
        altarIntegrity = clamp01(altarIntegrity);
        backlashThreat = Math.max(0, Math.min(99, backlashThreat));
        deployedHosts = Math.max(0, Math.min(32, deployedHosts));
    }

    public static RiftRitualState inactive(ResourceLocation dimensionKey) {
        return new RiftRitualState(
                dimensionKey,
                RiftRitualRoute.MECHANICAL,
                RiftRitualPhase.INACTIVE,
                0.0F,
                0.0F,
                0.0F,
                1.0F,
                0,
                0
        );
    }

    public boolean visible() {
        return phase != RiftRitualPhase.INACTIVE
                || extractionRate > 0.0F
                || dimensionDepletion > 0.0F
                || vesselFill > 0.0F
                || backlashThreat > 0;
    }

    public int routeColor() {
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
