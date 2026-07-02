package com.arsenalgraft.body.validation;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalOrgan;

import javax.annotation.Nonnull;

/** Internal Actuator proof organ that turns target awareness into an action request. */
public final class ValidationActuatorOrgan implements BodySignalOrgan {

    @Override
    public void tick(@Nonnull BodySignalNetwork network) {
        network.read(BodySignal.TARGET_LOCK).ifPresent(target ->
                network.pulse(BodySignal.ATTACK_REQUEST, 1.0, "validation_actuator", target.subject()));
    }
}
