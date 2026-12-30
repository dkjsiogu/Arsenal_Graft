package com.arsenalgraft.entity;

import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.world.WildFieldSiteSavedData;

/** Registry-facing data for the five non-humanoid wilderness and cross-dimension anomalies. */
public enum WildAnomalySpec {
    SCRAP_STRIDER("scrap_strider", BodyRoute.MECHANICAL, WildFieldSiteSavedData.SiteType.MECHANICAL_RELAY,
            0x4E5B68, 0xE6953E, 1.25F, 0.85F, 26.0D, 0.30D, 5.0D, 6.0D, false),
    OSSUARY_STALKER("ossuary_stalker", BodyRoute.FLESH, WildFieldSiteSavedData.SiteType.FLESH_CHRYSALIS,
            0x6E2028, 0xE8D8B5, 1.05F, 1.15F, 30.0D, 0.33D, 6.0D, 2.0D, false),
    ASTROLABE_SENTINEL("astrolabe_sentinel", BodyRoute.MAGIC, WildFieldSiteSavedData.SiteType.AXIOM_OBELISK,
            0x3A2C5E, 0xF0CA6A, 1.00F, 1.55F, 28.0D, 0.24D, 5.5D, 4.0D, true),
    PYROCLAST_CRAB("pyroclast_crab", BodyRoute.MECHANICAL, WildFieldSiteSavedData.SiteType.MECHANICAL_RELAY,
            0x3D2522, 0xFF7A28, 1.45F, 1.00F, 36.0D, 0.28D, 7.0D, 8.0D, false),
    PHASE_RAY("phase_ray", BodyRoute.MAGIC, WildFieldSiteSavedData.SiteType.AXIOM_OBELISK,
            0x241B3E, 0xC678FF, 1.40F, 1.10F, 34.0D, 0.27D, 6.5D, 4.0D, true);

    private final String entityId;
    private final BodyRoute route;
    private final WildFieldSiteSavedData.SiteType siteType;
    private final int eggBaseColor;
    private final int eggHighlightColor;
    private final float width;
    private final float height;
    private final double maxHealth;
    private final double movementSpeed;
    private final double attackDamage;
    private final double armor;
    private final boolean hovering;

    WildAnomalySpec(String entityId, BodyRoute route, WildFieldSiteSavedData.SiteType siteType,
                    int eggBaseColor, int eggHighlightColor, float width, float height,
                    double maxHealth, double movementSpeed, double attackDamage, double armor,
                    boolean hovering) {
        this.entityId = entityId;
        this.route = route;
        this.siteType = siteType;
        this.eggBaseColor = eggBaseColor;
        this.eggHighlightColor = eggHighlightColor;
        this.width = width;
        this.height = height;
        this.maxHealth = maxHealth;
        this.movementSpeed = movementSpeed;
        this.attackDamage = attackDamage;
        this.armor = armor;
        this.hovering = hovering;
    }

    public String entityId() {
        return entityId;
    }

    public String spawnEggId() {
        return entityId + "_spawn_egg";
    }

    public BodyRoute route() {
        return route;
    }

    public WildFieldSiteSavedData.SiteType siteType() {
        return siteType;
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

    public double attackDamage() {
        return attackDamage;
    }

    public double armor() {
        return armor;
    }

    public boolean hovering() {
        return hovering;
    }
}
