package com.arsenalgraft.client.rift;

import com.arsenalgraft.rift.RiftRitualPhase;
import com.arsenalgraft.rift.RiftRitualRoute;

import java.util.ArrayList;
import java.util.List;

/** Plans the ritual sound layers from the synced visual state without touching Minecraft audio APIs. */
public final class RiftRitualSoundPlanner {
    private static final float MIN_AUDIBLE_EXTRACTION = 0.08F;
    private static final float VESSEL_FULL_THRESHOLD = 0.92F;
    private static final float ALTAR_HIT_DROP = 0.06F;

    private long nextAmbientTick;
    private long nextExtractionTick;
    private long nextDangerTick;
    private boolean initialized;
    private boolean vesselFullAnnounced;
    private float previousAltarIntegrity = 1.0F;
    private RiftRitualRoute previousRoute = RiftRitualRoute.MECHANICAL;
    private RiftRitualPhase previousPhase = RiftRitualPhase.INACTIVE;

    /**
     * Produces sound cues due on this client tick.
     *
     * Args:
     *   gameTick: Current client level game tick.
     *   visual: Server-synced ritual presentation state.
     *
     * Returns:
     *   Ordered cues for ambient, extraction, and danger layers.
     */
    public List<Cue> plan(long gameTick, RiftRitualVisualState visual) {
        if (visual == null) {
            reset();
            return List.of();
        }
        if (visual.phase() == RiftRitualPhase.INTERRUPTED) {
            return planInterrupted(gameTick, visual);
        }
        if (!visual.phase().active()) {
            reset();
            return List.of();
        }

        RiftRitualRoute.VisualSide side = visual.route().visualSide();
        boolean routeChanged = !initialized || visual.route() != previousRoute;
        boolean phaseChanged = !initialized || visual.phase() != previousPhase;
        if (routeChanged || phaseChanged) {
            primeImmediateLayers(gameTick, routeChanged);
        }

        List<Cue> cues = new ArrayList<>(4);
        if (gameTick >= nextAmbientTick) {
            int interval = ambientIntervalTicks(visual.extractionRate(), visual.phase(), side);
            cues.add(cue(Layer.AMBIENT, side, gameTick, interval, visual));
            nextAmbientTick = gameTick + interval;
        }

        if (visual.extractionRate() >= MIN_AUDIBLE_EXTRACTION && gameTick >= nextExtractionTick) {
            int interval = extractionIntervalTicks(visual.extractionRate(), visual.phase(), side);
            cues.add(cue(Layer.EXTRACTION, side, gameTick, interval, visual));
            nextExtractionTick = gameTick + offbeatInterval(interval, visual.phase(), side, gameTick);
        }

        if (initialized && previousAltarIntegrity - visual.altarIntegrity() >= ALTAR_HIT_DROP) {
            cues.add(cue(Layer.ALTAR_HIT, side, gameTick, 0, visual));
            nextDangerTick = Math.max(nextDangerTick, gameTick);
        }

        if (!vesselFullAnnounced && visual.vesselFill() >= VESSEL_FULL_THRESHOLD) {
            cues.add(cue(Layer.VESSEL_FULL, side, gameTick, 0, visual));
            vesselFullAnnounced = true;
        }

        if (shouldWarnDanger(visual) && gameTick >= nextDangerTick) {
            int interval = dangerIntervalTicks(visual.backlashThreat(), visual.phase(), side);
            cues.add(cue(Layer.CRITICAL, side, gameTick, interval, visual));
            nextDangerTick = gameTick + interval;
        }

        initialized = true;
        previousAltarIntegrity = visual.altarIntegrity();
        previousRoute = visual.route();
        previousPhase = visual.phase();
        if (visual.vesselFill() < 0.78F) {
            vesselFullAnnounced = false;
        }
        return cues;
    }

    private List<Cue> planInterrupted(long gameTick, RiftRitualVisualState visual) {
        RiftRitualRoute.VisualSide side = visual.route().visualSide();
        boolean justInterrupted = initialized
                && previousPhase != RiftRitualPhase.INTERRUPTED
                && previousPhase != RiftRitualPhase.INACTIVE;
        List<Cue> cues = new ArrayList<>(2);
        if (justInterrupted) {
            cues.add(cue(Layer.EMERGENCY_STOP, side, gameTick, 0, visual));
            cues.add(cue(Layer.ALTAR_HIT, side, gameTick, 0, visual));
        }
        initialized = true;
        previousAltarIntegrity = visual.altarIntegrity();
        previousRoute = visual.route();
        previousPhase = visual.phase();
        if (visual.vesselFill() < 0.78F) {
            vesselFullAnnounced = false;
        }
        return cues;
    }

    /** Clears rhythm memory after world unloads or state becomes invisible. */
    public void reset() {
        initialized = false;
        vesselFullAnnounced = false;
        previousAltarIntegrity = 1.0F;
        previousRoute = RiftRitualRoute.MECHANICAL;
        previousPhase = RiftRitualPhase.INACTIVE;
        nextAmbientTick = 0L;
        nextExtractionTick = 0L;
        nextDangerTick = 0L;
    }

    /**
     * Calculates extraction rhythm speed from ritual intensity.
     *
     * Args:
     *   extractionRate: Normalized extraction intensity.
     *   phase: Current ritual phase.
     *   side: Visual side used for route-specific cadence.
     *
     * Returns:
     *   Delay in ticks before the next extraction pulse.
     */
    public static int extractionIntervalTicks(float extractionRate, RiftRitualPhase phase,
                                              RiftRitualRoute.VisualSide side) {
        int interval = Math.round(34.0F - clamp01(extractionRate) * 24.0F) + sideIntervalOffset(side);
        if (phase == RiftRitualPhase.CRITICAL) {
            interval -= 3;
        } else if (phase == RiftRitualPhase.STRAINED) {
            interval -= 1;
        }
        return clamp(interval, 7, 38);
    }

    private void primeImmediateLayers(long gameTick, boolean routeChanged) {
        nextAmbientTick = gameTick;
        nextExtractionTick = gameTick;
        nextDangerTick = gameTick;
        if (routeChanged) {
            vesselFullAnnounced = false;
        }
    }

    private static Cue cue(Layer layer, RiftRitualRoute.VisualSide side, long tick, int interval,
                           RiftRitualVisualState visual) {
        return new Cue(
                layer,
                side,
                tick,
                interval,
                volumeFor(layer, visual),
                pitchFor(layer, side, visual),
                layer == Layer.EMERGENCY_STOP
                        || layer == Layer.CRITICAL
                        || (layer == Layer.EXTRACTION && visual.phase().dangerous())
        );
    }

    private static boolean shouldWarnDanger(RiftRitualVisualState visual) {
        return visual.phase().dangerous()
                || visual.backlashThreat() >= 10
                || visual.altarIntegrity() <= 0.45F;
    }

    private static int ambientIntervalTicks(float extractionRate, RiftRitualPhase phase,
                                            RiftRitualRoute.VisualSide side) {
        int interval = Math.round(74.0F - clamp01(extractionRate) * 18.0F) + sideIntervalOffset(side) * 2;
        if (phase == RiftRitualPhase.CRITICAL) {
            interval -= 10;
        }
        return clamp(interval, 38, 82);
    }

    private static int dangerIntervalTicks(int backlashThreat, RiftRitualPhase phase,
                                           RiftRitualRoute.VisualSide side) {
        int interval = 48 - Math.min(16, backlashThreat) + sideIntervalOffset(side);
        if (phase == RiftRitualPhase.CRITICAL) {
            interval -= 6;
        }
        return clamp(interval, 22, 54);
    }

    private static long offbeatInterval(int interval, RiftRitualPhase phase,
                                        RiftRitualRoute.VisualSide side, long gameTick) {
        if (!phase.dangerous()) {
            return interval;
        }
        int wobble = switch (side) {
            case MECHANICAL -> 2;
            case MAGIC -> -2;
            case BIO -> 3;
            case HYBRID -> -3;
        };
        return Math.max(6L, interval + (((gameTick / Math.max(1, interval)) & 1L) == 0L ? wobble : -wobble));
    }

    private static float volumeFor(Layer layer, RiftRitualVisualState visual) {
        float intensity = clamp01(Math.max(visual.extractionRate(), visual.backlashThreat() / 16.0F));
        return switch (layer) {
            case AMBIENT -> 0.20F + intensity * 0.14F;
            case EXTRACTION -> (0.36F + clamp01(visual.extractionRate()) * 0.34F)
                    * (1.0F - clamp01(visual.vesselExposure()) * 0.42F);
            case ALTAR_HIT -> 1.05F;
            case EMERGENCY_STOP -> 0.92F + Math.min(0.18F, visual.backlashThreat() * 0.012F);
            case CRITICAL -> 0.62F + Math.min(0.24F, visual.backlashThreat() * 0.015F);
            case VESSEL_FULL -> 0.42F;
        };
    }

    private static float pitchFor(Layer layer, RiftRitualRoute.VisualSide side, RiftRitualVisualState visual) {
        float pitch = sideBasePitch(side) + clamp01(visual.extractionRate()) * 0.12F;
        pitch += switch (layer) {
            case AMBIENT -> -0.06F;
            case EXTRACTION -> 0.08F;
            case ALTAR_HIT -> -0.18F;
            case EMERGENCY_STOP -> -0.36F;
            case CRITICAL -> visual.phase() == RiftRitualPhase.CRITICAL ? -0.28F : -0.12F;
            case VESSEL_FULL -> 0.18F;
        };
        return Math.max(0.45F, Math.min(1.75F, pitch));
    }

    private static float sideBasePitch(RiftRitualRoute.VisualSide side) {
        return switch (side) {
            case MECHANICAL -> 0.82F;
            case MAGIC -> 1.22F;
            case BIO -> 0.66F;
            case HYBRID -> 1.02F;
        };
    }

    private static int sideIntervalOffset(RiftRitualRoute.VisualSide side) {
        return switch (side) {
            case MECHANICAL -> 0;
            case MAGIC -> -2;
            case BIO -> 3;
            case HYBRID -> -1;
        };
    }

    private static float clamp01(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) {
            return 0.0F;
        }
        return Math.max(0.0F, Math.min(1.0F, value));
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    public enum Layer {
        AMBIENT,
        EXTRACTION,
        ALTAR_HIT,
        EMERGENCY_STOP,
        CRITICAL,
        VESSEL_FULL
    }

    public record Cue(
            Layer layer,
            RiftRitualRoute.VisualSide side,
            long tick,
            int intervalTicks,
            float volume,
            float pitch,
            boolean distorted
    ) {
    }
}
