package com.arsenalgraft.entity;

import com.arsenalgraft.body.BodyHostProfile;
import com.arsenalgraft.body.BodyHostType;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/** Registry-facing descriptor for the non-player body host entities. */
public enum BodyHostEntitySpec {
    MAGIC_GOLEM(BodyHostType.MAGIC_GOLEM, "magic_golem", 0x6D52A8, 0xB8A2FF,
            0.7F, 1.95F, 24.0D, 0.22D),
    MECHANICAL_AUTOMATON(BodyHostType.MECHANICAL_AUTOMATON, "mechanical_automaton", 0x5B6670, 0xD08A39,
            0.75F, 2.05F, 30.0D, 0.18D),
    FLESH_GOLEM(BodyHostType.FLESH_GOLEM, "flesh_golem", 0x8F4D4D, 0xC9957A,
            0.8F, 2.0F, 32.0D, 0.2D);

    private final BodyHostType hostType;
    private final String entityId;
    private final int eggBaseColor;
    private final int eggHighlightColor;
    private final float width;
    private final float height;
    private final double maxHealth;
    private final double movementSpeed;

    BodyHostEntitySpec(BodyHostType hostType, String entityId, int eggBaseColor, int eggHighlightColor,
                       float width, float height, double maxHealth, double movementSpeed) {
        this.hostType = hostType;
        this.entityId = entityId;
        this.eggBaseColor = eggBaseColor;
        this.eggHighlightColor = eggHighlightColor;
        this.width = width;
        this.height = height;
        this.maxHealth = maxHealth;
        this.movementSpeed = movementSpeed;
    }

    public BodyHostType hostType() {
        return hostType;
    }

    public BodyHostProfile profile() {
        return BodyHostProfile.forType(hostType);
    }

    public String entityId() {
        return entityId;
    }

    public String spawnEggId() {
        return entityId + "_spawn_egg";
    }

    public int eggBaseColor() {
        return eggBaseColor;
    }

    public int eggHighlightColor() {
        return eggHighlightColor;
    }

    public float width() {
        return width;
    }

    public float height() {
        return height;
    }

    public double maxHealth() {
        return maxHealth;
    }

    public double movementSpeed() {
        return movementSpeed;
    }

    public static List<BodyHostEntitySpec> all() {
        return List.of(values());
    }

    public static Optional<BodyHostEntitySpec> forHostType(BodyHostType hostType) {
        return Arrays.stream(values())
                .filter(spec -> spec.hostType == hostType)
                .findFirst();
    }
}
