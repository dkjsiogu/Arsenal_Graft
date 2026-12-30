package com.arsenalgraft.body;

import com.arsenalgraft.api.SlotType;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/** Base capacity, slot compatibility, and control source for one body host. */
public record BodyHostProfile(
        BodyHostType type,
        BodyControlMode controlMode,
        Map<BodyResource, Integer> capacity,
        Set<SlotType> slots
) {
    public static final BodyHostProfile PLAYER = new BodyHostProfile(
            BodyHostType.PLAYER_BODY,
            BodyControlMode.PLAYER_INPUT,
            capacities(10, 10, 10, 10),
            EnumSet.allOf(SlotType.class));

    public static final BodyHostProfile MAGIC_GOLEM = new BodyHostProfile(
            BodyHostType.MAGIC_GOLEM,
            BodyControlMode.COMBAT_STANCE_AI,
            capacities(8, 6, 4, 16),
            EnumSet.of(SlotType.HEAD, SlotType.CHEST, SlotType.BACK, SlotType.INTERNAL, SlotType.UNIVERSAL));

    public static final BodyHostProfile MECHANICAL_AUTOMATON = new BodyHostProfile(
            BodyHostType.MECHANICAL_AUTOMATON,
            BodyControlMode.COMBAT_STANCE_AI,
            capacities(8, 16, 3, 6),
            EnumSet.of(SlotType.HEAD, SlotType.CHEST, SlotType.HAND, SlotType.LEGS, SlotType.FEET,
                    SlotType.BACK, SlotType.INTERNAL, SlotType.UNIVERSAL));

    public static final BodyHostProfile FLESH_GOLEM = new BodyHostProfile(
            BodyHostType.FLESH_GOLEM,
            BodyControlMode.COMBAT_STANCE_AI,
            capacities(7, 8, 16, 4),
            EnumSet.of(SlotType.HEAD, SlotType.CHEST, SlotType.HAND, SlotType.LEGS, SlotType.FEET,
                    SlotType.INTERNAL, SlotType.UNIVERSAL));

    public BodyHostProfile {
        capacity = copyCapacityMap(capacity);
        slots = Set.copyOf(slots);
    }

    public int capacity(BodyResource resource) {
        return capacity.getOrDefault(resource, BodyLoadAnalyzer.DEFAULT_CAPACITY);
    }

    public boolean accepts(SlotType slot) {
        return slot == SlotType.UNIVERSAL || slots.contains(slot);
    }

    /** 同化反哺宿主承载力：按传入增量同步抬高 4 项容量上限。 */
    public BodyHostProfile withAssimilationBonus(int bonus) {
        if (bonus <= 0) {
            return this;
        }
        EnumMap<BodyResource, Integer> boosted = new EnumMap<>(BodyResource.class);
        for (BodyResource resource : BodyResource.values()) {
            boosted.put(resource, capacity(resource) + bonus);
        }
        return new BodyHostProfile(type, controlMode, boosted, slots);
    }

    public static BodyHostProfile forType(BodyHostType type) {
        return switch (type) {
            case PLAYER_BODY -> PLAYER;
            case MAGIC_GOLEM -> MAGIC_GOLEM;
            case MECHANICAL_AUTOMATON -> MECHANICAL_AUTOMATON;
            case FLESH_GOLEM -> FLESH_GOLEM;
        };
    }

    private static Map<BodyResource, Integer> capacities(int neural, int structural, int metabolic, int arcane) {
        Map<BodyResource, Integer> values = new EnumMap<>(BodyResource.class);
        values.put(BodyResource.NEURAL_CAPACITY, neural);
        values.put(BodyResource.STRUCTURAL_LOAD, structural);
        values.put(BodyResource.METABOLIC_LOAD, metabolic);
        values.put(BodyResource.ARCANE_STABILITY, arcane);
        return values;
    }

    private static Map<BodyResource, Integer> copyCapacityMap(Map<BodyResource, Integer> input) {
        Map<BodyResource, Integer> copy = new EnumMap<>(BodyResource.class);
        for (BodyResource resource : BodyResource.values()) {
            copy.put(resource, BodyLoadAnalyzer.DEFAULT_CAPACITY);
        }
        copy.putAll(input);
        return Map.copyOf(copy);
    }
}
