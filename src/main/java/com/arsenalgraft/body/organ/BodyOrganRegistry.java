package com.arsenalgraft.body.organ;

import javax.annotation.Nonnull;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Static registry of organ behaviors, grouped by pipeline phase. */
public final class BodyOrganRegistry {

    private static final Map<BodyTickPhase, List<OrganBehavior>> BEHAVIORS = new EnumMap<>(BodyTickPhase.class);
    private static final Map<BodyTickPhase, List<OrganBehavior>> VIEWS = new EnumMap<>(BodyTickPhase.class);

    private BodyOrganRegistry() {}

    public static synchronized void register(@Nonnull OrganBehavior behavior) {
        if (behavior.phase() == BodyTickPhase.DECAY) {
            throw new IllegalArgumentException("DECAY is the fixed pipeline tail and accepts no behaviors");
        }
        List<OrganBehavior> list = BEHAVIORS.computeIfAbsent(behavior.phase(), ignored -> new ArrayList<>());
        list.add(behavior);
        list.sort(Comparator.comparingInt(OrganBehavior::priority));
        VIEWS.put(behavior.phase(), List.copyOf(list));
    }

    @Nonnull
    public static synchronized List<OrganBehavior> forPhase(@Nonnull BodyTickPhase phase) {
        return VIEWS.getOrDefault(phase, List.of());
    }

    @Nonnull
    public static synchronized List<OrganBehavior> snapshotForTest() {
        List<OrganBehavior> all = new ArrayList<>();
        for (BodyTickPhase phase : BodyTickPhase.values()) {
            all.addAll(VIEWS.getOrDefault(phase, List.of()));
        }
        return all;
    }

    public static synchronized void restoreForTest(@Nonnull List<OrganBehavior> behaviors) {
        BEHAVIORS.clear();
        VIEWS.clear();
        behaviors.forEach(BodyOrganRegistry::register);
    }

    public static synchronized void clearForTest() {
        BEHAVIORS.clear();
        VIEWS.clear();
    }
}
