package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.BodyInertiaSignals;
import com.arsenalgraft.body.PlayerBodySignalRuntime;

import javax.annotation.Nonnull;

/** SENSE：惯性飞轮脊把身体运动采样为可消费的动能与热量。 */
public final class InertiaFlywheelBehavior implements OrganBehavior {

    @Nonnull
    @Override
    public BodyTickPhase phase() {
        return BodyTickPhase.SENSE;
    }

    @Override
    public int priority() {
        return 20;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context) {
        return context.player() != null && BodyInertiaSignals.hasInertialFlywheel(context.profiles());
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        double stored = BodyInertiaSignals.tickPlayer(context.player(), context.network(), context.profiles());
        if (stored > 0.0D) {
            PlayerBodySignalRuntime.logSnapshot(context.player(), "inertial_flywheel");
        }
    }
}
