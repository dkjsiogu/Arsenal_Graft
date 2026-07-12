package com.arsenalgraft.body.event;

import javax.annotation.Nonnull;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Static registry of event organs, grouped by event type then role. Mirrors BodyOrganRegistry. */
public final class BodyEventRegistry {

    private static final Map<BodyEventType, Map<BodyEventRole, List<BodyEventOrgan>>> ORGANS =
            new EnumMap<>(BodyEventType.class);
    private static final Map<BodyEventType, Map<BodyEventRole, List<BodyEventOrgan>>> VIEWS =
            new EnumMap<>(BodyEventType.class);

    private BodyEventRegistry() {}

    public static synchronized void register(@Nonnull BodyEventOrgan organ) {
        Map<BodyEventRole, List<BodyEventOrgan>> byRole =
                ORGANS.computeIfAbsent(organ.eventType(), ignored -> new EnumMap<>(BodyEventRole.class));
        List<BodyEventOrgan> list = byRole.computeIfAbsent(organ.role(), ignored -> new ArrayList<>());
        list.add(organ);
        list.sort(Comparator.comparingInt(BodyEventOrgan::priority));
        rebuildView(organ.eventType());
    }

    @Nonnull
    public static synchronized List<BodyEventOrgan> forEventRole(@Nonnull BodyEventType type,
                                                                @Nonnull BodyEventRole role) {
        Map<BodyEventRole, List<BodyEventOrgan>> byRole = VIEWS.get(type);
        if (byRole == null) {
            return List.of();
        }
        return byRole.getOrDefault(role, List.of());
    }

    @Nonnull
    public static synchronized List<BodyEventOrgan> snapshotForTest() {
        List<BodyEventOrgan> all = new ArrayList<>();
        for (BodyEventType type : BodyEventType.values()) {
            for (BodyEventRole role : BodyEventRole.values()) {
                all.addAll(forEventRole(type, role));
            }
        }
        return all;
    }

    public static synchronized void restoreForTest(@Nonnull List<BodyEventOrgan> organs) {
        ORGANS.clear();
        VIEWS.clear();
        organs.forEach(BodyEventRegistry::register);
    }

    public static synchronized void clearForTest() {
        ORGANS.clear();
        VIEWS.clear();
    }

    /** True when nothing is registered — lets {@code bootstrap()} recover after a test clear. */
    static synchronized boolean isEmpty() {
        return ORGANS.isEmpty();
    }

    private static void rebuildView(@Nonnull BodyEventType type) {
        Map<BodyEventRole, List<BodyEventOrgan>> byRole = ORGANS.getOrDefault(type, Map.of());
        Map<BodyEventRole, List<BodyEventOrgan>> view = new EnumMap<>(BodyEventRole.class);
        for (var entry : byRole.entrySet()) {
            view.put(entry.getKey(), List.copyOf(entry.getValue()));
        }
        VIEWS.put(type, view);
    }
}
