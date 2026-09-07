package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.BodyHostProfile;
import com.arsenalgraft.body.BodyOrganRole;
import com.arsenalgraft.body.BodyPressure;
import com.arsenalgraft.body.BodyResource;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalTuning;
import com.arsenalgraft.body.BodyStage;
import com.arsenalgraft.body.ModificationBodyProfile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.annotation.Nonnull;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BodyTickPipelineTest {

    private List<OrganBehavior> registrySnapshot;

    @Test
    void failingTickDoesNotSkipLaterOrgansOrDecay() {
        assertIsolatedFailure(false);
    }

    @Test
    void failingMatchDoesNotSkipLaterOrgansOrDecay() {
        assertIsolatedFailure(true);
    }

    private void assertIsolatedFailure(boolean inMatch) {
        BodySignalNetwork network = new BodySignalNetwork();
        network.pulse(BodySignal.CAST_REQUEST, 1, "test", null);
        List<String> order = new ArrayList<>();
        BodyOrganRegistry.register(new OrganBehavior() {
            @Override public BodyTickPhase phase() { return BodyTickPhase.SENSE; }
            @Override public boolean matches(BodyContext context) {
                if (inMatch) throw new IllegalStateException("match failure");
                return true;
            }
            @Override public void tick(BodyContext context) { throw new IllegalStateException("tick failure"); }
        });
        BodyOrganRegistry.register(recording(BodyTickPhase.SENSE, 10, order, "later"));
        BodyTickPipeline.tickBody(BodyContext.detached(network, List.of()));
        assertEquals(List.of("later"), order);
        assertTrue(network.pulses(BodySignal.CAST_REQUEST).isEmpty());
    }

    @Test
    void fatalErrorIsNotSwallowedButDecayStillRuns() {
        BodySignalNetwork network = new BodySignalNetwork();
        network.pulse(BodySignal.CAST_REQUEST, 1, "test", null);
        BodyOrganRegistry.register(new OrganBehavior() {
            @Override public BodyTickPhase phase() { return BodyTickPhase.SENSE; }
            @Override public boolean matches(BodyContext context) { return true; }
            @Override public void tick(BodyContext context) { throw new AssertionError("fatal"); }
        });
        assertThrows(AssertionError.class, () -> BodyTickPipeline.tickBody(BodyContext.detached(network, List.of())));
        assertTrue(network.pulses(BodySignal.CAST_REQUEST).isEmpty());
    }

    @BeforeEach
    void isolateRegistry() {
        registrySnapshot = BodyOrganRegistry.snapshotForTest();
        BodyOrganRegistry.clearForTest();
        BodySignalTuning.reset();
    }

    @AfterEach
    void restoreRegistry() {
        BodyOrganRegistry.restoreForTest(registrySnapshot);
        BodySignalTuning.reset();
    }

    @Test
    void phasesRunInFixedOrderRegardlessOfRegistrationOrder() {
        List<String> order = new ArrayList<>();
        BodyOrganRegistry.register(recording(BodyTickPhase.CONSEQUENCE, 0, order, "consequence"));
        BodyOrganRegistry.register(recording(BodyTickPhase.SENSE, 0, order, "sense"));
        BodyOrganRegistry.register(recording(BodyTickPhase.GOVERN, 0, order, "govern"));
        BodyOrganRegistry.register(recording(BodyTickPhase.ACT, 0, order, "act"));
        BodyOrganRegistry.register(recording(BodyTickPhase.HUB, 0, order, "hub"));

        BodyTickPipeline.tickBody(BodyContext.detached(new BodySignalNetwork(), List.of()));

        assertEquals(List.of("sense", "hub", "act", "govern", "consequence"), order);
    }

    @Test
    void samePhaseBehaviorsRunByAscendingPriorityWithStableTies() {
        List<String> order = new ArrayList<>();
        BodyOrganRegistry.register(recording(BodyTickPhase.HUB, 10, order, "late"));
        BodyOrganRegistry.register(recording(BodyTickPhase.HUB, 0, order, "early"));
        BodyOrganRegistry.register(recording(BodyTickPhase.HUB, 10, order, "late_second"));

        BodyTickPipeline.tickBody(BodyContext.detached(new BodySignalNetwork(), List.of()));

        assertEquals(List.of("early", "late", "late_second"), order);
    }

    @Test
    void selectedPhasesRunWithoutForcingTheWholePipeline() {
        List<String> order = new ArrayList<>();
        BodyOrganRegistry.register(recording(BodyTickPhase.SENSE, 0, order, "sense"));
        BodyOrganRegistry.register(recording(BodyTickPhase.HUB, 0, order, "hub"));
        BodyOrganRegistry.register(recording(BodyTickPhase.ACT, 0, order, "act"));
        BodyOrganRegistry.register(recording(BodyTickPhase.GOVERN, 0, order, "govern"));

        int ran = BodyTickPipeline.tickPhases(BodyContext.detached(new BodySignalNetwork(), List.of()),
                BodyTickPhase.SENSE, BodyTickPhase.HUB, BodyTickPhase.GOVERN);

        assertEquals(3, ran);
        assertEquals(List.of("sense", "hub", "govern"), order);
    }

    @Test
    void behaviorsAreSkippedWhenContractDoesNotMatch() {
        List<String> order = new ArrayList<>();
        BodyOrganRegistry.register(new OrganBehavior() {
            @Nonnull
            @Override
            public BodyTickPhase phase() {
                return BodyTickPhase.SENSE;
            }

            @Override
            public boolean matches(@Nonnull BodyContext context) {
                return false;
            }

            @Override
            public void tick(@Nonnull BodyContext context) {
                order.add("must_not_run");
            }
        });

        BodyTickPipeline.tickBody(BodyContext.detached(new BodySignalNetwork(), List.of()));

        assertTrue(order.isEmpty());
    }

    @Test
    void selectedDecayPhaseIsRejectedBecauseItIsTheTail() {
        assertThrows(IllegalArgumentException.class,
                () -> BodyTickPipeline.tickPhase(BodyContext.detached(new BodySignalNetwork(), List.of()),
                        BodyTickPhase.DECAY));
    }

    @Test
    void decayTailClearsPulsesAndAppliesPerSignalRates() {
        BodySignalNetwork network = new BodySignalNetwork();
        network.pulse(BodySignal.CAST_REQUEST, 1.0, "test", null);
        network.addDecayingState(BodySignal.HEAT, 1.0, "test", null);
        network.addDecayingState(BodySignal.STORED_IMPACT, 1.0, "test", null);
        BodySignalTuning.acceptDecayRates(Map.of(
                BodySignal.HEAT, 0.25,
                BodySignal.STORED_IMPACT, 1.0
        ));

        BodyTickPipeline.tickBody(BodyContext.detached(network, List.of()));

        assertEquals(0, network.pulses(BodySignal.CAST_REQUEST).size());
        assertEquals(0.75, network.read(BodySignal.HEAT).orElseThrow().strength(), 0.0001);
        assertFalse(network.has(BodySignal.STORED_IMPACT));
    }

    @Test
    void hostDecayTailUsesTheSameSignalTuning() {
        BodySignalNetwork network = new BodySignalNetwork();
        network.pulse(BodySignal.ATTACK_REQUEST, 1.0, "test", "entity:1");
        network.addDecayingState(BodySignal.HEAT, 2.0, "test", "entity:1");
        BodySignalTuning.acceptDecayRates(Map.of(BodySignal.HEAT, 0.75));

        BodyContext context = BodyTickPipeline.contextForHost(network, List.of(),
                BodyHostProfile.MECHANICAL_AUTOMATON, null, 99L);

        assertEquals(BodyHostProfile.MECHANICAL_AUTOMATON, context.host());
        assertNull(context.player());
        assertNull(context.body());

        BodyTickPipeline.decayBody(context);

        assertEquals(0, network.pulses(BodySignal.ATTACK_REQUEST).size());
        assertEquals(1.25, network.read(BodySignal.HEAT).orElseThrow().strength(), 0.0001);
    }

    @Test
    void hostContextCanRunCompatibleSenseHubAndGovernPhases() {
        BodySignalNetwork network = new BodySignalNetwork();
        List<String> observed = new ArrayList<>();
        ModificationBodyProfile heavyCoolingBody = new ModificationBodyProfile(
                BodyRoute.MECHANICAL,
                BodyStage.MID,
                BodyOrganRole.GOVERNOR,
                Map.of(BodyResource.STRUCTURAL_LOAD, 20),
                Map.of(BodyPressure.HEAT, 2),
                List.of(BodySignal.HEAT),
                List.of(BodySignal.COOLING)
        );
        BodyContext context = BodyTickPipeline.contextForHost(network, List.of(heavyCoolingBody),
                BodyHostProfile.MECHANICAL_AUTOMATON, null, 123L);
        BodyOrganRegistry.register(new InstalledLoadSenseBehavior());
        BodyOrganRegistry.register(new OrganBehavior() {
            @Nonnull
            @Override
            public BodyTickPhase phase() {
                return BodyTickPhase.HUB;
            }

            @Override
            public boolean matches(@Nonnull BodyContext context) {
                return true;
            }

            @Override
            public void tick(@Nonnull BodyContext context) {
                observed.add(context.player() == null && context.body() == null ? "host_hub" : "player_hub");
            }
        });
        BodyOrganRegistry.register(new GovernorBehavior());

        assertEquals(1, BodyTickPipeline.tickPhase(context, BodyTickPhase.SENSE));
        assertEquals(2.0, network.read(BodySignal.HEAT).orElseThrow().strength(), 0.0001);
        assertEquals("body_load", network.read(BodySignal.HEAT).orElseThrow().source());

        network.clear(BodySignal.HEAT);
        network.addDecayingState(BodySignal.HEAT, 7.0, "combat_intelligence", "entity:2");
        assertEquals(2, BodyTickPipeline.tickPhases(context, BodyTickPhase.HUB, BodyTickPhase.GOVERN));

        assertEquals(List.of("host_hub"), observed);
        assertEquals(5.0, network.read(BodySignal.HEAT).orElseThrow().strength(), 0.0001);
        assertEquals("combat_intelligence", network.read(BodySignal.HEAT).orElseThrow().source());
        assertEquals(1, network.pulses(BodySignal.COOLING).size());
        assertEquals(2.0, network.pulses(BodySignal.COOLING).getFirst().strength(), 0.0001);
    }

    @Test
    void pulsesEmittedBeforeThePipelineSurviveUntilBehaviorsRun() {
        BodySignalNetwork network = new BodySignalNetwork();
        network.pulse(BodySignal.INCOMING_ATTACK, 2.0, "test", "entity:1");
        List<Double> observed = new ArrayList<>();
        BodyOrganRegistry.register(new OrganBehavior() {
            @Nonnull
            @Override
            public BodyTickPhase phase() {
                return BodyTickPhase.HUB;
            }

            @Override
            public boolean matches(@Nonnull BodyContext context) {
                return true;
            }

            @Override
            public void tick(@Nonnull BodyContext context) {
                context.network().pulses(BodySignal.INCOMING_ATTACK)
                        .forEach(value -> observed.add(value.strength()));
            }
        });

        BodyTickPipeline.tickBody(BodyContext.detached(network, List.of()));

        assertEquals(List.of(2.0), observed);
        assertEquals(0, network.pulses(BodySignal.INCOMING_ATTACK).size());
    }

    @Test
    void decayPhaseAcceptsNoBehaviors() {
        assertThrows(IllegalArgumentException.class,
                () -> BodyOrganRegistry.register(recording(BodyTickPhase.DECAY, 0, new ArrayList<>(), "decay")));
    }

    @Test
    void nonDecayingSignalsIgnoreConfiguredDecayRates() {
        BodySignalTuning.acceptDecayRates(Map.of(
                BodySignal.TARGET_LOCK, 5.0,
                BodySignal.ARCANE_PRESSURE, 0.5
        ));

        assertEquals(BodySignalTuning.DEFAULT_DECAY, BodySignalTuning.decayRate(BodySignal.TARGET_LOCK));
        assertEquals(0.5, BodySignalTuning.decayRate(BodySignal.ARCANE_PRESSURE));
    }

    private static OrganBehavior recording(BodyTickPhase phase, int priority, List<String> order, String name) {
        return new OrganBehavior() {
            @Nonnull
            @Override
            public BodyTickPhase phase() {
                return phase;
            }

            @Override
            public int priority() {
                return priority;
            }

            @Override
            public boolean matches(@Nonnull BodyContext context) {
                return true;
            }

            @Override
            public void tick(@Nonnull BodyContext context) {
                order.add(name);
            }
        };
    }
}
