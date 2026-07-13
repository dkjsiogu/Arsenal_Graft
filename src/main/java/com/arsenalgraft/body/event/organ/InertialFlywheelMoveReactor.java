package com.arsenalgraft.body.event.organ;

import com.arsenalgraft.body.BodyInertiaSignals;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.body.event.BodyEvent;
import com.arsenalgraft.body.event.BodyEventOrgan;
import com.arsenalgraft.body.event.BodyEventRole;
import com.arsenalgraft.body.event.BodyEventType;
import com.arsenalgraft.body.organ.BodyContext;

import javax.annotation.Nonnull;

/** MOVE reactor that converts resolved body motion into flywheel impact and heat. */
public final class InertialFlywheelMoveReactor implements BodyEventOrgan {

    @Nonnull
    @Override
    public BodyEventType eventType() {
        return BodyEventType.MOVE;
    }

    @Nonnull
    @Override
    public BodyEventRole role() {
        return BodyEventRole.REACTOR;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        return event.totalMagnitude() > 0.0D
                && BodyInertiaSignals.hasInertialFlywheel(context.profiles());
    }

    @Override
    public void onEvent(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
        double stored = BodyInertiaSignals.recordResolvedImpulse(
                context.network(), event.totalMagnitude(), event.subject());
        if (stored > 0.0D && context.player() != null) {
            PlayerBodySignalRuntime.logSnapshot(context.player(), "inertial_flywheel_move");
        }
    }
}
