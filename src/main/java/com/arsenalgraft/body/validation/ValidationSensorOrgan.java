package com.arsenalgraft.body.validation;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalOrgan;

import javax.annotation.Nonnull;

/** Internal Sensor proof organ that publishes a target lock without knowing its consumers. */
public final class ValidationSensorOrgan implements BodySignalOrgan {

    private final String targetId;
    private final double threatScore;

    public ValidationSensorOrgan(String targetId, double threatScore) {
        this.targetId = targetId;
        this.threatScore = threatScore;
    }

    @Override
    public void tick(@Nonnull BodySignalNetwork network) {
        network.setState(BodySignal.TARGET_LOCK, 1.0, "validation_sensor", targetId);
        network.setState(BodySignal.THREAT_SCORE, threatScore, "validation_sensor", targetId);
    }
}
