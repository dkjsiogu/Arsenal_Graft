package com.arsenalgraft.client.rift;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RiftHostTacticalVisualValidationTest {
    @Test
    void freshCoverageRequiresDeployedEngagedDamagedFeaturesAndAge() {
        RiftHostTacticalVisualValidation validation = new RiftHostTacticalVisualValidation();
        validation.record(3, 1, 1, 0, 27, 100L);

        assertFalse(validation.hasFresh(3, 2, 1, 0, 27, 101L, 8));
        assertFalse(validation.hasFresh(3, 1, 1, 0, 28, 101L, 8));
        assertTrue(validation.hasFresh(3, 1, 1, 0, 27, 108L, 8));
        assertFalse(validation.hasFresh(3, 1, 1, 0, 27, 109L, 8));
    }

    @Test
    void sameFrameRecordsAccumulateMultipleHosts() {
        RiftHostTacticalVisualValidation validation = new RiftHostTacticalVisualValidation();
        validation.record(1, 1, 0, 0, 10, 200L);
        validation.record(1, 1, 1, 0, 12, 200L);
        validation.record(1, 0, 0, 0, 8, 200L);

        assertTrue(validation.hasFresh(3, 2, 1, 0, 30, 201L, 8));
        assertTrue(validation.summary(201L).contains("deployed=3"));
        assertTrue(validation.summary(201L).contains("engaged=2"));
        assertTrue(validation.summary(201L).contains("damaged=1"));
    }

    @Test
    void maintenanceCanBeRequiredWhenASceneProvidesIt() {
        RiftHostTacticalVisualValidation validation = new RiftHostTacticalVisualValidation();
        validation.record(1, 1, 1, 1, 14, 300L);

        assertTrue(validation.hasFresh(1, 1, 1, 1, 14, 301L, 8));
        assertFalse(validation.hasFresh(1, 1, 1, 2, 14, 301L, 8));
        assertTrue(validation.describeFresh(1, 1, 1, 2, 14, 301L, 8).contains("maintenance=1"));
    }

    @Test
    void newerFrameReplacesOlderCoverage() {
        RiftHostTacticalVisualValidation validation = new RiftHostTacticalVisualValidation();
        validation.record(3, 3, 1, 0, 40, 400L);
        validation.record(1, 0, 0, 0, 8, 401L);

        assertFalse(validation.hasFresh(3, 2, 1, 0, 28, 402L, 8));
        assertTrue(validation.hasFresh(1, 0, 0, 0, 8, 402L, 8));
        assertTrue(validation.describeFresh(3, 2, 1, 0, 28, 402L, 8).contains("deployed=1"));
    }

    @Test
    void descriptionNamesMissingCoverage() {
        RiftHostTacticalVisualValidation validation = new RiftHostTacticalVisualValidation();

        assertTrue(validation.describeFresh(3, 2, 1, 0, 28, 10L, 8).contains("missing"));
        assertTrue(validation.summary(10L).contains("missing"));
    }
}
