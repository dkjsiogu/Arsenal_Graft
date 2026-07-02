package com.arsenalgraft.body;

import java.util.Collection;
import java.util.EnumMap;
import java.util.Map;

/** Resolves body resource usage and overload pressure from installed profiles. */
public final class BodyLoadAnalyzer {
    public static final int DEFAULT_CAPACITY = 10;

    private BodyLoadAnalyzer() {}

    public static BodyLoadSnapshot summarize(Collection<ModificationBodyProfile> profiles) {
        return summarize(profiles, BodyHostProfile.PLAYER);
    }

    public static BodyLoadSnapshot summarize(Collection<ModificationBodyProfile> profiles, BodyHostProfile host) {
        Map<BodyResource, Integer> used = new EnumMap<>(BodyResource.class);
        Map<BodyResource, Integer> capacity = new EnumMap<>(BodyResource.class);
        Map<BodyPressure, Integer> pressure = new EnumMap<>(BodyPressure.class);
        Map<BodyPressure, Integer> relief = new EnumMap<>(BodyPressure.class);

        for (BodyResource resource : BodyResource.values()) {
            capacity.put(resource, host.capacity(resource));
            used.put(resource, 0);
        }
        for (BodyPressure pressureType : BodyPressure.values()) {
            pressure.put(pressureType, 0);
            relief.put(pressureType, 0);
        }

        for (ModificationBodyProfile profile : profiles) {
            for (var entry : profile.resources().entrySet()) {
                used.merge(entry.getKey(), entry.getValue(), Integer::sum);
            }
            for (var entry : profile.governors().entrySet()) {
                relief.merge(entry.getKey(), entry.getValue(), Integer::sum);
            }
        }

        for (BodyResource resource : BodyResource.values()) {
            int overload = Math.max(0, used.getOrDefault(resource, 0) - capacity.getOrDefault(resource, DEFAULT_CAPACITY));
            if (overload > 0) {
                pressure.merge(resource.overloadPressure(), overload, Integer::sum);
            }
        }
        for (BodyPressure pressureType : BodyPressure.values()) {
            int reduced = Math.max(0, pressure.getOrDefault(pressureType, 0) - relief.getOrDefault(pressureType, 0));
            pressure.put(pressureType, reduced);
        }

        return new BodyLoadSnapshot(used, capacity, pressure, relief);
    }
}
