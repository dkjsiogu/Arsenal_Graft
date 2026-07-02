package com.arsenalgraft.body.validation;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalOrgan;

import javax.annotation.Nonnull;

/** Internal Reservoir proof organ that stores action history as decaying impact. */
public final class ValidationReservoirOrgan implements BodySignalOrgan {

    private final double gainPerRequest;

    public ValidationReservoirOrgan(double gainPerRequest) {
        this.gainPerRequest = Math.max(0.0, gainPerRequest);
    }

    @Override
    public void tick(@Nonnull BodySignalNetwork network) {
        for (var request : network.pulses(BodySignal.ATTACK_REQUEST)) {
            network.addDecayingState(BodySignal.STORED_IMPACT, gainPerRequest,
                    "validation_reservoir", request.subject());
        }
    }
}
