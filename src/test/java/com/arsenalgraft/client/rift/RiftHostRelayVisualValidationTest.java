package com.arsenalgraft.client.rift;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RiftHostRelayVisualValidationTest {
    @Test
    void freshRelayCoverageRequiresPulseFeatureCountAndAge() {
        RiftHostRelayVisualValidation validation = new RiftHostRelayVisualValidation();
        validation.record(1, 10, 100L);

        assertFalse(validation.hasFresh(2, 10, 101L, 8));
        assertFalse(validation.hasFresh(1, 12, 101L, 8));
        assertTrue(validation.hasFresh(1, 10, 108L, 8));
        assertFalse(validation.hasFresh(1, 10, 109L, 8));
    }

    @Test
    void sameFrameRecordsAccumulateMultipleHostRelays() {
        RiftHostRelayVisualValidation validation = new RiftHostRelayVisualValidation();
        validation.record(1, 8, 200L);
        validation.record(1, 7, 200L);

        assertTrue(validation.hasFresh(2, 15, 201L, 8));
        assertTrue(validation.summary(201L).contains("pulses=2"));
        assertTrue(validation.summary(201L).contains("features=15"));
    }

    @Test
    void newerFrameReplacesOlderCoverage() {
        RiftHostRelayVisualValidation validation = new RiftHostRelayVisualValidation();
        validation.record(2, 20, 300L);
        validation.record(1, 6, 301L);

        assertFalse(validation.hasFresh(2, 12, 302L, 8));
        assertTrue(validation.hasFresh(1, 6, 302L, 8));
        assertTrue(validation.describeFresh(2, 12, 302L, 8).contains("features=6"));
    }

    @Test
    void descriptionNamesMissingCoverage() {
        RiftHostRelayVisualValidation validation = new RiftHostRelayVisualValidation();

        assertTrue(validation.describeFresh(1, 12, 10L, 8).contains("missing"));
        assertTrue(validation.summary(10L).contains("missing"));
    }
}
