package com.arsenalgraft.body;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Collection;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/** Converts recent body motion into spendable mechanical inertia. */
public final class BodyInertiaSignals {
    private static final String SOURCE = "inertial_flywheel";
    private static final double MIN_GAIN = 0.20D;
    private static final double MAX_GAIN = 1.50D;
    private static final ConcurrentMap<UUID, MotionSnapshot> SNAPSHOTS = new ConcurrentHashMap<>();

    private BodyInertiaSignals() {}

    /**
     * Clears tracked motion history for a player.
     *
     * @param playerId Player UUID.
     */
    static {
        PlayerCleanupRegistry.register("BodyInertiaSignals", BodyInertiaSignals::cleanupPlayer);
    }

    public static void cleanupPlayer(@Nonnull UUID playerId) {
        SNAPSHOTS.remove(playerId);
    }

    /** Samples one player's horizontal movement and body turn into a MOVE-event magnitude. */
    public static double samplePlayer(@Nonnull ServerPlayer player) {
        MotionSnapshot current = MotionSnapshot.capture(player);
        MotionSnapshot previous = SNAPSHOTS.put(player.getUUID(), current);
        if (previous == null || !previous.dimension.equals(current.dimension)) {
            return 0.0D;
        }
        double dx = current.x - previous.x;
        double dz = current.z - previous.z;
        double horizontalDelta = Math.sqrt(dx * dx + dz * dz);
        double yawDelta = Math.abs(wrapDegrees(current.yaw - previous.yaw));
        return movementImpulse(horizontalDelta, yawDelta);
    }

    /**
     * Converts raw horizontal movement and body turn into the canonical MOVE-event magnitude.
     */
    public static double movementImpulse(double horizontalDelta, double yawDeltaDegrees) {
        double movementGain = Math.max(0.0D, horizontalDelta) * 0.65D;
        double turnGain = Math.min(Math.max(0.0D, yawDeltaDegrees), 70.0D) / 70.0D * 0.55D;
        double gain = Math.min(MAX_GAIN, movementGain + turnGain);
        return gain < MIN_GAIN ? 0.0D : gain;
    }

    /** Writes a resolved MOVE magnitude into the flywheel's shared impact/heat signals. */
    public static double recordResolvedImpulse(@Nonnull BodySignalNetwork network,
                                               double resolvedMagnitude,
                                               @Nullable String subject) {
        double stored = Math.max(0.0D, Math.min(MAX_GAIN, resolvedMagnitude));
        if (stored <= 0.0D) {
            return 0.0D;
        }
        network.addDecayingState(BodySignal.STORED_IMPACT, stored, SOURCE, subject);
        network.addDecayingState(BodySignal.HEAT, Math.max(0.10D, stored * 0.25D), SOURCE, subject);
        return stored;
    }

    public static boolean hasInertialFlywheel(Collection<ModificationBodyProfile> profiles) {
        for (ModificationBodyProfile profile : profiles) {
            if (profile.listens().contains(BodySignal.ATTACK_REQUEST)
                    && profile.listens().contains(BodySignal.PARRY_REQUEST)
                    && profile.listens().contains(BodySignal.FREE_LIMB)
                    && profile.outputs().contains(BodySignal.STORED_IMPACT)
                    && profile.outputs().contains(BodySignal.HEAT)) {
                return true;
            }
        }
        return false;
    }

    private static double wrapDegrees(double degrees) {
        double wrapped = degrees % 360.0D;
        if (wrapped >= 180.0D) {
            wrapped -= 360.0D;
        }
        if (wrapped < -180.0D) {
            wrapped += 360.0D;
        }
        return wrapped;
    }

    private record MotionSnapshot(ResourceLocation dimension, double x, double z, float yaw) {
        static MotionSnapshot capture(ServerPlayer player) {
            return new MotionSnapshot(player.level().dimension().location(),
                    player.getX(), player.getZ(), player.getYRot());
        }
    }
}
