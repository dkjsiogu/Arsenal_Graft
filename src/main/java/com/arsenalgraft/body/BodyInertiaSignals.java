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
    public static void cleanupPlayer(@Nonnull UUID playerId) {
        SNAPSHOTS.remove(playerId);
    }

    /**
     * Samples server-side player motion and records flywheel inertia when the body has a matching contract.
     *
     * @param player Player to sample.
     * @param network Player body signal network.
     * @param profiles Active body profiles.
     * @return Stored inertia strength emitted this tick.
     */
    public static double tickPlayer(@Nonnull ServerPlayer player,
                                    @Nonnull BodySignalNetwork network,
                                    @Nonnull Collection<ModificationBodyProfile> profiles) {
        MotionSnapshot current = MotionSnapshot.capture(player);
        MotionSnapshot previous = SNAPSHOTS.put(player.getUUID(), current);
        if (previous == null || !previous.dimension.equals(current.dimension)) {
            return 0.0D;
        }
        double dx = current.x - previous.x;
        double dz = current.z - previous.z;
        double horizontalDelta = Math.sqrt(dx * dx + dz * dz);
        double yawDelta = Math.abs(wrapDegrees(current.yaw - previous.yaw));
        return recordImpulse(network, profiles, horizontalDelta, yawDelta, "motion");
    }

    /**
     * Records a motion impulse as stored impact and heat when an inertial flywheel contract is active.
     *
     * @param network Body signal network.
     * @param profiles Active body profiles.
     * @param horizontalDelta Horizontal movement since the previous sample, in blocks.
     * @param yawDeltaDegrees Absolute body yaw change since the previous sample.
     * @param subject Optional signal subject.
     * @return Stored inertia strength emitted by the flywheel.
     */
    public static double recordImpulse(@Nonnull BodySignalNetwork network,
                                       @Nonnull Collection<ModificationBodyProfile> profiles,
                                       double horizontalDelta,
                                       double yawDeltaDegrees,
                                       @Nullable String subject) {
        if (!hasInertialFlywheel(profiles)) {
            return 0.0D;
        }
        double movementGain = Math.max(0.0D, horizontalDelta) * 0.65D;
        double turnGain = Math.min(Math.max(0.0D, yawDeltaDegrees), 70.0D) / 70.0D * 0.55D;
        double gain = Math.min(MAX_GAIN, movementGain + turnGain);
        if (gain < MIN_GAIN) {
            return 0.0D;
        }
        network.addDecayingState(BodySignal.STORED_IMPACT, gain, SOURCE, subject);
        network.addDecayingState(BodySignal.HEAT, Math.max(0.10D, gain * 0.25D), SOURCE, subject);
        return gain;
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
