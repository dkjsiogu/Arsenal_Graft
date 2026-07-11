package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.BodyOrganRole;
import com.arsenalgraft.body.BodyResource;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodyStage;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CopperLampMemoryBehaviorTest {

    @Test
    void latchesCombatStanceIntoReadableTrace() {
        BodySignalNetwork network = new BodySignalNetwork();
        ModificationBodyProfile copperLamp = copperLampProfile();

        network.setState(BodySignal.COMBAT_STANCE, 0.8, "combat_intelligence", "guard");
        int emitted = CopperLampMemoryBehavior.record(network, List.of(copperLamp));

        assertEquals(1, emitted);
        assertEquals("copper_lamp_memory", network.read(BodySignal.SIGNAL_VARIABLE).orElseThrow().source());
        assertEquals("guard", network.read(BodySignal.SIGNAL_VARIABLE).orElseThrow().subject());
        assertEquals("copper_lamp_memory", network.read(BodySignal.DIAGNOSTIC_TRACE).orElseThrow().source());
        assertEquals("oxidation:fresh", network.read(BodySignal.DIAGNOSTIC_TRACE).orElseThrow().subject());
        assertEquals(1, network.pulses(BodySignal.STABILIZING).size());
        assertEquals("guard", network.pulses(BodySignal.STABILIZING).getFirst().subject());
        assertEquals("copper_lamp_memory", network.read(BodySignal.HEAT).orElseThrow().source());
        assertEquals(0.35, network.read(BodySignal.HEAT).orElseThrow().strength(), 0.0001);

        CopperLampMemoryBehavior.record(network, List.of(copperLamp));

        assertEquals(0.35, network.read(BodySignal.HEAT).orElseThrow().strength(), 0.0001);
    }

    @Test
    void overloadCreatesFlareSideEffect() {
        BodySignalNetwork network = new BodySignalNetwork();
        ModificationBodyProfile copperLamp = copperLampProfile();

        PlayerBodySignalRuntime.recordIncomingThreat(network, BodySignal.INCOMING_ATTACK,
                4.0, "validation", "entity:husk");
        int emitted = CopperLampMemoryBehavior.record(network, List.of(copperLamp));

        assertEquals(1, emitted);
        assertEquals("flare", network.read(BodySignal.SIGNAL_VARIABLE).orElseThrow().subject());
        assertEquals(1, network.pulses(BodySignal.COOLING).size());
        assertEquals("flare", network.pulses(BodySignal.COOLING).getFirst().subject());
        assertEquals("copper_lamp_memory", network.read(BodySignal.NEURAL_OVERLOAD).orElseThrow().source());
        assertEquals("flare", network.read(BodySignal.NEURAL_OVERLOAD).orElseThrow().subject());
    }

    @Test
    void doesNotOverwriteExternalHeatPressure() {
        BodySignalNetwork network = new BodySignalNetwork();
        ModificationBodyProfile copperLamp = copperLampProfile();

        network.addDecayingState(BodySignal.HEAT, 6.0, "body_load", "heat");
        CopperLampMemoryBehavior.record(network, List.of(copperLamp));
        CopperLampMemoryBehavior.record(network, List.of(copperLamp));

        assertEquals("body_load", network.read(BodySignal.HEAT).orElseThrow().source());
        assertEquals(6.0, network.read(BodySignal.HEAT).orElseThrow().strength(), 0.0001);
        assertEquals("flare", network.read(BodySignal.SIGNAL_VARIABLE).orElseThrow().subject());
        assertEquals(2, network.pulses(BodySignal.COOLING).size());
    }

    @Test
    void requiresFullBodyContract() {
        BodySignalNetwork network = new BodySignalNetwork();
        ModificationBodyProfile traceOnly = profile(
                List.of(BodySignal.COMBAT_STANCE),
                List.of(BodySignal.DIAGNOSTIC_TRACE, BodySignal.STABILIZING)
        );
        CopperLampMemoryBehavior behavior = new CopperLampMemoryBehavior();

        network.setState(BodySignal.COMBAT_STANCE, 0.8, "combat_intelligence", "guard");
        int emitted = CopperLampMemoryBehavior.record(network, List.of(traceOnly));

        assertFalse(behavior.matches(BodyContext.detached(network, List.of(traceOnly))));
        assertTrue(behavior.matches(BodyContext.detached(network, List.of(copperLampProfile()))));
        assertEquals(0, emitted);
        assertFalse(network.has(BodySignal.SIGNAL_VARIABLE));
        assertFalse(network.has(BodySignal.DIAGNOSTIC_TRACE));
        assertEquals(0, network.pulses(BodySignal.STABILIZING).size());
    }

    @Test
    void latchesSleepOnFaintStance() {
        BodySignalNetwork network = new BodySignalNetwork();
        ModificationBodyProfile copperLamp = copperLampProfile();

        network.setState(BodySignal.COMBAT_STANCE, 0.1, "combat_intelligence", null);
        int emitted = CopperLampMemoryBehavior.record(network, List.of(copperLamp));

        assertEquals(1, emitted);
        assertEquals("sleep", network.read(BodySignal.SIGNAL_VARIABLE).orElseThrow().subject());
        assertEquals("oxidation:fresh", network.read(BodySignal.DIAGNOSTIC_TRACE).orElseThrow().subject());
        assertEquals(1, network.pulses(BodySignal.SUPPRESSION).size());
        assertEquals("sleep", network.pulses(BodySignal.SUPPRESSION).getFirst().subject());
        assertFalse(network.has(BodySignal.HEAT));
        assertFalse(network.has(BodySignal.NEURAL_OVERLOAD));
    }

    @Test
    void latchesCruiseBetweenSleepAndGuard() {
        BodySignalNetwork network = new BodySignalNetwork();
        ModificationBodyProfile copperLamp = copperLampProfile();

        network.setState(BodySignal.COMBAT_STANCE, 0.4, "combat_intelligence", null);
        int emitted = CopperLampMemoryBehavior.record(network, List.of(copperLamp));

        assertEquals(1, emitted);
        assertEquals("cruise", network.read(BodySignal.SIGNAL_VARIABLE).orElseThrow().subject());
        assertEquals(1, network.pulses(BodySignal.SUPPRESSION).size());
        assertFalse(network.has(BodySignal.HEAT));
        assertFalse(network.has(BodySignal.NEURAL_OVERLOAD));
    }

    @Test
    void clearsItsOverloadWhenBodyCalmsDown() {
        BodySignalNetwork network = new BodySignalNetwork();
        ModificationBodyProfile copperLamp = copperLampProfile();

        PlayerBodySignalRuntime.recordIncomingThreat(network, BodySignal.INCOMING_ATTACK,
                4.0, "validation", "entity:husk");
        CopperLampMemoryBehavior.record(network, List.of(copperLamp));
        assertTrue(network.has(BodySignal.NEURAL_OVERLOAD));

        network.endTick(0.25);
        int emitted = CopperLampMemoryBehavior.record(network, List.of(copperLamp));

        assertEquals(0, emitted);
        assertFalse(network.has(BodySignal.NEURAL_OVERLOAD));
    }

    private static ModificationBodyProfile profile(List<BodySignal> listens, List<BodySignal> outputs) {
        return new ModificationBodyProfile(
                BodyRoute.SURVIVAL,
                BodyStage.MID,
                BodyOrganRole.RESERVOIR,
                Map.of(),
                Map.of(),
                listens,
                outputs
        );
    }

    private static ModificationBodyProfile copperLampProfile() {
        return new ModificationBodyProfile(
                BodyRoute.SURVIVAL,
                BodyStage.MID,
                BodyOrganRole.RESERVOIR,
                Map.of(BodyResource.STRUCTURAL_LOAD, 2, BodyResource.NEURAL_CAPACITY, 1),
                Map.of(),
                List.of(BodySignal.COMBAT_STANCE, BodySignal.INCOMING_ATTACK,
                        BodySignal.HEAT, BodySignal.REJECTION, BodySignal.ARCANE_PRESSURE,
                        BodySignal.NEURAL_OVERLOAD),
                List.of(BodySignal.SIGNAL_VARIABLE, BodySignal.DIAGNOSTIC_TRACE,
                        BodySignal.COOLING, BodySignal.SUPPRESSION, BodySignal.STABILIZING,
                        BodySignal.HEAT, BodySignal.NEURAL_OVERLOAD)
        );
    }
}
