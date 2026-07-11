package com.arsenalgraft.body.organ;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BodyOrgansBootstrapTest {

    @Test
    void bootstrapRegistersPipelineBehaviorsInTheirPhases() {
        BodyOrgans.bootstrap();

        List<Class<?>> sense = BodyOrganRegistry.forPhase(BodyTickPhase.SENSE).stream()
                .<Class<?>>map(Object::getClass).toList();
        List<Class<?>> hub = BodyOrganRegistry.forPhase(BodyTickPhase.HUB).stream()
                .<Class<?>>map(Object::getClass).toList();
        List<Class<?>> govern = BodyOrganRegistry.forPhase(BodyTickPhase.GOVERN).stream()
                .<Class<?>>map(Object::getClass).toList();

        assertTrue(sense.contains(ThreatPredictionSenseBehavior.class));
        assertTrue(sense.contains(InertiaFlywheelBehavior.class));
        assertTrue(sense.indexOf(ThreatPredictionSenseBehavior.class)
                < sense.indexOf(InertiaFlywheelBehavior.class));
        assertTrue(hub.contains(CopperLampMemoryBehavior.class));
        assertTrue(govern.contains(GovernorBehavior.class));
    }

    @Test
    void bootstrapIsIdempotent() {
        BodyOrgans.bootstrap();
        int before = BodyOrganRegistry.snapshotForTest().size();
        BodyOrgans.bootstrap();

        assertEquals(before, BodyOrganRegistry.snapshotForTest().size());
    }
}
