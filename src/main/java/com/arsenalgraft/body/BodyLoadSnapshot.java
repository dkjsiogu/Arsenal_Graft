package com.arsenalgraft.body;

import java.util.EnumMap;
import java.util.Map;

/** Resolved active body load, including overload pressure after governor relief. */
public record BodyLoadSnapshot(
        Map<BodyResource, Integer> used,
        Map<BodyResource, Integer> capacity,
        Map<BodyPressure, Integer> pressure,
        Map<BodyPressure, Integer> governorRelief
) {
    public BodyLoadSnapshot {
        used = copyResourceMap(used);
        capacity = copyResourceMap(capacity);
        pressure = copyPressureMap(pressure);
        governorRelief = copyPressureMap(governorRelief);
    }

    public int used(BodyResource resource) {
        return used.getOrDefault(resource, 0);
    }

    public int capacity(BodyResource resource) {
        return capacity.getOrDefault(resource, BodyLoadAnalyzer.DEFAULT_CAPACITY);
    }

    public int pressure(BodyPressure pressureType) {
        return pressure.getOrDefault(pressureType, 0);
    }

    public int relief(BodyPressure pressureType) {
        return governorRelief.getOrDefault(pressureType, 0);
    }

    public boolean overloaded(BodyResource resource) {
        return used(resource) > capacity(resource);
    }

    public boolean hasPressure() {
        for (int value : pressure.values()) {
            if (value > 0) {
                return true;
            }
        }
        return false;
    }

    public void emitPressureSignals(BodySignalNetwork network) {
        for (var entry : pressure.entrySet()) {
            int value = entry.getValue();
            if (value <= 0) {
                continue;
            }
            BodySignal signal = entry.getKey().signal();
            if (signal.lifecycle() == BodySignalLifecycle.DECAYING_STATE) {
                network.setDecayingState(signal, value, "body_load", entry.getKey().id());
            } else {
                network.setState(signal, value, "body_load", entry.getKey().id());
            }
        }
    }

    private static Map<BodyResource, Integer> copyResourceMap(Map<BodyResource, Integer> input) {
        Map<BodyResource, Integer> copy = new EnumMap<>(BodyResource.class);
        copy.putAll(input);
        return Map.copyOf(copy);
    }

    private static Map<BodyPressure, Integer> copyPressureMap(Map<BodyPressure, Integer> input) {
        Map<BodyPressure, Integer> copy = new EnumMap<>(BodyPressure.class);
        copy.putAll(input);
        return Map.copyOf(copy);
    }
}
