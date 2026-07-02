package com.arsenalgraft.client.rift;

import com.arsenalgraft.rift.RiftRitualPhase;
import com.arsenalgraft.rift.RiftRitualRoute;
import com.arsenalgraft.rift.RiftRitualState;
import net.minecraft.resources.ResourceLocation;

/** Read-only presentation snapshot derived from the synced rift ritual state. */
public record RiftRitualVisualState(
        ResourceLocation dimensionKey,
        RiftRitualRoute route,
        RiftRitualPhase phase,
        float extractionRate,
        float dimensionDepletion,
        float vesselFill,
        float altarIntegrity,
        int backlashThreat,
        int deployedHosts,
        int primaryColor,
        int accentColor,
        RiftRitualRoute previousRoute,
        RiftRitualPhase previousPhase,
        float transitionProgress
) {
    private static final int NUMERIC_SYNC_TICKS = 10;
    private static final int PHASE_TRANSITION_TICKS = 20;
    private static final int ROUTE_TRANSITION_TICKS = 24;
    private static final int RETURNING_TRANSITION_TICKS = 24;
    private static final int INACTIVE_TRANSITION_TICKS = 12;

    public RiftRitualVisualState {
        dimensionKey = dimensionKey == null ? RiftRitualState.OVERWORLD : dimensionKey;
        route = route == null ? RiftRitualRoute.MECHANICAL : route;
        phase = phase == null ? RiftRitualPhase.INACTIVE : phase;
        extractionRate = clamp01(extractionRate);
        dimensionDepletion = clamp01(dimensionDepletion);
        vesselFill = clamp01(vesselFill);
        altarIntegrity = clamp01(altarIntegrity);
        backlashThreat = Math.max(0, Math.min(99, backlashThreat));
        deployedHosts = Math.max(0, Math.min(32, deployedHosts));
        previousRoute = previousRoute == null ? route : previousRoute;
        previousPhase = previousPhase == null ? phase : previousPhase;
        transitionProgress = clamp01(transitionProgress);
    }

    public RiftRitualVisualState(
            ResourceLocation dimensionKey,
            RiftRitualRoute route,
            RiftRitualPhase phase,
            float extractionRate,
            float dimensionDepletion,
            float vesselFill,
            float altarIntegrity,
            int backlashThreat,
            int deployedHosts,
            int primaryColor,
            int accentColor
    ) {
        this(dimensionKey, route, phase, extractionRate, dimensionDepletion, vesselFill, altarIntegrity,
                backlashThreat, deployedHosts, primaryColor, accentColor, route, phase, 1.0F);
    }

    public static RiftRitualVisualState from(RiftRitualState state) {
        return interpolate(state, state, 1.0F, 1);
    }

    public static RiftRitualVisualState interpolate(RiftRitualState previous, RiftRitualState current,
                                                    float elapsedTicks, int durationTicks) {
        if (previous == null) {
            previous = current;
        }
        if (current == null) {
            current = previous;
        }
        if (current == null) {
            current = RiftRitualState.inactive(RiftRitualState.OVERWORLD);
        }
        if (previous == null) {
            previous = current;
        }
        int safeDuration = Math.max(0, durationTicks);
        float progress = safeDuration <= 0 ? 1.0F : clamp01(elapsedTicks / safeDuration);
        float blend = smoothStep(progress);
        return new RiftRitualVisualState(
                current.packetSafeDimensionKey(),
                current.route(),
                current.phase(),
                lerp(previous.extractionRate(), current.extractionRate(), blend),
                lerp(previous.dimensionDepletion(), current.dimensionDepletion(), blend),
                lerp(previous.vesselFill(), current.vesselFill(), blend),
                lerp(previous.altarIntegrity(), current.altarIntegrity(), blend),
                Math.round(lerp(previous.backlashThreat(), current.backlashThreat(), blend)),
                Math.round(lerp(previous.deployedHosts(), current.deployedHosts(), blend)),
                lerpColor(previous.routeColor(), current.routeColor(), blend),
                lerpColor(previous.route().accentColor(), current.route().accentColor(), blend),
                previous.route(),
                previous.phase(),
                progress
        );
    }

    public static int transitionDurationTicks(RiftRitualState previous, RiftRitualState current) {
        if (previous == null || current == null) {
            return 0;
        }
        if (!previous.packetSafeDimensionKey().equals(current.packetSafeDimensionKey())) {
            return 0;
        }
        if (current.phase() == RiftRitualPhase.INTERRUPTED) {
            return 0;
        }
        int duration = valuesChanged(previous, current) ? NUMERIC_SYNC_TICKS : 0;
        if (previous.route() != current.route()) {
            duration = Math.max(duration, ROUTE_TRANSITION_TICKS);
        }
        if (previous.phase() != current.phase()) {
            int phaseTicks = current.phase() == RiftRitualPhase.RETURNING
                    ? RETURNING_TRANSITION_TICKS
                    : current.phase() == RiftRitualPhase.INACTIVE
                    ? INACTIVE_TRANSITION_TICKS
                    : PHASE_TRANSITION_TICKS;
            duration = Math.max(duration, phaseTicks);
        }
        return duration;
    }

    public boolean transitioning() {
        return transitionProgress < 1.0F
                && (previousPhase != phase || previousRoute != route);
    }

    public float activityLevel() {
        boolean wasActive = previousPhase != RiftRitualPhase.INACTIVE && previousPhase != RiftRitualPhase.INTERRUPTED;
        boolean active = phase != RiftRitualPhase.INACTIVE && phase != RiftRitualPhase.INTERRUPTED;
        if (wasActive == active) {
            return active ? 1.0F : 0.0F;
        }
        return active ? smoothStep(transitionProgress) : 1.0F - smoothStep(transitionProgress);
    }

    public float dangerIntensity() {
        boolean wasDangerous = previousPhase.dangerous();
        boolean dangerous = phase.dangerous();
        if (wasDangerous == dangerous) {
            return dangerous ? 1.0F : 0.0F;
        }
        return dangerous ? smoothStep(transitionProgress) : 1.0F - smoothStep(transitionProgress);
    }

    public boolean visible() {
        return phase != RiftRitualPhase.INACTIVE
                || previousPhase != RiftRitualPhase.INACTIVE && transitionProgress < 1.0F
                || extractionRate > 0.0F
                || dimensionDepletion > 0.0F
                || vesselFill > 0.0F
                || backlashThreat > 0;
    }

    public RiftRitualState asRitualState() {
        return new RiftRitualState(dimensionKey, route, phase, extractionRate, dimensionDepletion,
                vesselFill, altarIntegrity, backlashThreat, deployedHosts);
    }

    public DepletionBand depletionBand() {
        return depletionBand(dimensionDepletion);
    }

    public static DepletionBand depletionBand(float depletion) {
        if (depletion >= 0.85F) {
            return DepletionBand.BARREN;
        }
        if (depletion >= 0.55F) {
            return DepletionBand.HIGH;
        }
        if (depletion >= 0.25F) {
            return DepletionBand.MEDIUM;
        }
        return DepletionBand.LOW;
    }

    private static boolean valuesChanged(RiftRitualState previous, RiftRitualState current) {
        return Math.abs(previous.extractionRate() - current.extractionRate()) > 0.001F
                || Math.abs(previous.dimensionDepletion() - current.dimensionDepletion()) > 0.001F
                || Math.abs(previous.vesselFill() - current.vesselFill()) > 0.001F
                || Math.abs(previous.altarIntegrity() - current.altarIntegrity()) > 0.001F
                || previous.backlashThreat() != current.backlashThreat()
                || previous.deployedHosts() != current.deployedHosts();
    }

    private static float smoothStep(float value) {
        float clamped = clamp01(value);
        return clamped * clamped * (3.0F - 2.0F * clamped);
    }

    private static float lerp(float from, float to, float progress) {
        return from + (to - from) * progress;
    }

    private static int lerpColor(int from, int to, float progress) {
        int a = Math.round(lerp((from >>> 24) & 0xFF, (to >>> 24) & 0xFF, progress));
        int r = Math.round(lerp((from >>> 16) & 0xFF, (to >>> 16) & 0xFF, progress));
        int g = Math.round(lerp((from >>> 8) & 0xFF, (to >>> 8) & 0xFF, progress));
        int b = Math.round(lerp(from & 0xFF, to & 0xFF, progress));
        return a << 24 | r << 16 | g << 8 | b;
    }

    private static float clamp01(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) {
            return 0.0F;
        }
        return Math.max(0.0F, Math.min(1.0F, value));
    }

    public enum DepletionBand {
        LOW("low"),
        MEDIUM("medium"),
        HIGH("high"),
        BARREN("barren");

        private final String id;

        DepletionBand(String id) {
            this.id = id;
        }

        public String translationKey() {
            return "gui.arsenalgraft.rift_depletion_band_" + id;
        }
    }
}
