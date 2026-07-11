package com.arsenalgraft.body.event;

import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.organ.BodyContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.annotation.Nonnull;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BodyEventDispatcherTest {

    private List<BodyEventOrgan> saved;

    @BeforeEach
    void isolateRegistry() {
        saved = BodyEventRegistry.snapshotForTest();
        BodyEventRegistry.clearForTest();
    }

    @AfterEach
    void restoreRegistry() {
        BodyEventRegistry.restoreForTest(saved);
    }

    private static BodyContext context() {
        return BodyContext.detached(new BodySignalNetwork(), List.of());
    }

    private static BodyEvent attackEvent() {
        return new BodyEvent(BodyEventType.ATTACK, BodySourceArchetype.LIMB, BodyRoute.MECHANICAL, 1.0, null);
    }

    /** Records its role into a shared trace when it runs. */
    private record RecordingOrgan(BodyEventRole role, boolean gate, List<BodyEventRole> trace)
            implements BodyEventOrgan {
        @Nonnull
        @Override
        public BodyEventType eventType() {
            return BodyEventType.ATTACK;
        }

        @Nonnull
        @Override
        public BodyEventRole role() {
            return role;
        }

        @Override
        public boolean matches(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
            return gate;
        }

        @Override
        public void onEvent(@Nonnull BodyContext context, @Nonnull BodyEvent event) {
            trace.add(role);
        }
    }

    @Test
    void dispatchRunsSourceThenModifierThenReactor() {
        List<BodyEventRole> trace = new ArrayList<>();
        BodyEventRegistry.register(new RecordingOrgan(BodyEventRole.REACTOR, true, trace));
        BodyEventRegistry.register(new RecordingOrgan(BodyEventRole.SOURCE, true, trace));
        BodyEventRegistry.register(new RecordingOrgan(BodyEventRole.MODIFIER, true, trace));

        BodyEventDispatcher.dispatch(context(), attackEvent());

        assertEquals(List.of(BodyEventRole.SOURCE, BodyEventRole.MODIFIER, BodyEventRole.REACTOR), trace);
    }

    @Test
    void noSourceMatchMeansNoModifierOrReactor() {
        List<BodyEventRole> trace = new ArrayList<>();
        // Only modifier + reactor installed: nothing sources the event.
        BodyEventRegistry.register(new RecordingOrgan(BodyEventRole.MODIFIER, true, trace));
        BodyEventRegistry.register(new RecordingOrgan(BodyEventRole.REACTOR, true, trace));

        BodyEventDispatcher.dispatch(context(), attackEvent());

        assertTrue(trace.isEmpty());
    }

    @Test
    void sourceGateFalseBreaksTheChain() {
        List<BodyEventRole> trace = new ArrayList<>();
        BodyEventRegistry.register(new RecordingOrgan(BodyEventRole.SOURCE, false, trace));
        BodyEventRegistry.register(new RecordingOrgan(BodyEventRole.MODIFIER, true, trace));
        BodyEventRegistry.register(new RecordingOrgan(BodyEventRole.REACTOR, true, trace));

        BodyEventDispatcher.dispatch(context(), attackEvent());

        assertTrue(trace.isEmpty());
    }

    @Test
    void modifierBonusFeedsReactorTotalMagnitude() {
        BodyEvent event = attackEvent();
        BodyEventRegistry.register(new BodyEventOrgan() {
            @Nonnull public BodyEventType eventType() {
                return BodyEventType.ATTACK;
            }

            @Nonnull public BodyEventRole role() {
                return BodyEventRole.SOURCE;
            }

            public boolean matches(@Nonnull BodyContext c, @Nonnull BodyEvent e) {
                return true;
            }

            public void onEvent(@Nonnull BodyContext c, @Nonnull BodyEvent e) {
            }
        });
        BodyEventRegistry.register(new BodyEventOrgan() {
            @Nonnull public BodyEventType eventType() {
                return BodyEventType.ATTACK;
            }

            @Nonnull public BodyEventRole role() {
                return BodyEventRole.MODIFIER;
            }

            public boolean matches(@Nonnull BodyContext c, @Nonnull BodyEvent e) {
                return true;
            }

            public void onEvent(@Nonnull BodyContext c, @Nonnull BodyEvent e) {
                e.addBonus(3.0);
            }
        });

        BodyEventDispatcher.dispatch(context(), event);

        assertEquals(4.0, event.totalMagnitude());
        assertEquals(3.0, event.bonus());
    }
}
