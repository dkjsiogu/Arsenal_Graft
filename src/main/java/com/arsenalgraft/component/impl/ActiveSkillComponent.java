package com.arsenalgraft.component.impl;

import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.component.BaseComponent;
import com.arsenalgraft.component.IModificationComponent;
import com.google.gson.JsonObject;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;

import java.util.Locale;

/** Persistent configuration and cooldown state for a server-authoritative active skill. */
public final class ActiveSkillComponent extends BaseComponent {
    public static final String TYPE = "active_skill";

    public enum Kind {
        HYDRAULIC_WINCH("hydraulic_winch", BodyRoute.MECHANICAL, 70, "body_signal.arsenalgraft.hydraulic_pressure"),
        PREDATOR_LUNGE("predator_lunge", BodyRoute.FLESH, 80, "body_signal.arsenalgraft.rejection"),
        PHASE_STEP("phase_step", BodyRoute.MAGIC, 90, "energy.arsenalgraft.arcane"),
        SEISMIC_PING("seismic_ping", BodyRoute.SURVIVAL, 140, "body_signal.arsenalgraft.neural_overload"),
        VENT_SLAM("vent_slam", BodyRoute.MECHANICAL, 100, "body_signal.arsenalgraft.stored_impact"),
        GRUDGE_ROAR("grudge_roar", BodyRoute.FLESH, 160, "body_signal.arsenalgraft.grudge"),
        AMBER_SHELL("amber_shell", BodyRoute.SURVIVAL, 200, "body_signal.arsenalgraft.neural_overload"),
        RETURN_TETHER("return_tether", BodyRoute.SURVIVAL, 120, "body_signal.arsenalgraft.neural_overload"),
        PHASE_SIDESTEP("phase_sidestep", BodyRoute.MAGIC, 120, "energy.arsenalgraft.arcane");

        private final String name;
        private final BodyRoute route;
        private final int cooldown;
        private final String costLabelKey;

        Kind(String name, BodyRoute route, int cooldown, String costLabelKey) {
            this.name = name;
            this.route = route;
            this.cooldown = cooldown;
            this.costLabelKey = costLabelKey;
        }

        public String translationKey() { return "skill.arsenalgraft." + name; }
        public BodyRoute route() { return route; }
        public int defaultCooldownTicks() { return cooldown; }
        public String costLabelKey() { return costLabelKey; }
    }

    private Kind kind = Kind.HYDRAULIC_WINCH;
    private int cooldown;
    private int cooldownDuration = Kind.HYDRAULIC_WINCH.defaultCooldownTicks();
    private float power = 1.0F;
    private float resourceCost = 1.0F;

    @Override public String getComponentType() { return TYPE; }
    public Kind kind() { return kind; }
    public int cooldown() { return cooldown; }
    public float power() { return power; }
    public float resourceCost() { return resourceCost; }
    public int maxCooldown() { return cooldownDuration > 0 ? cooldownDuration : kind.defaultCooldownTicks(); }
    public boolean ready() { return isActive() && cooldown <= 0; }
    public void spend(int ticks) { cooldown = Math.max(cooldown, Math.max(0, ticks)); }
    public void syncCooldown(int ticks) { cooldown = Math.max(0, ticks); }

    @Override public void tick(Player player) { if (cooldown > 0) cooldown--; }

    @Override public void deserializeFromJson(JsonObject json) {
        if (json.has("kind")) {
            try { kind = Kind.valueOf(json.get("kind").getAsString().toUpperCase(Locale.ROOT)); }
            catch (IllegalArgumentException ignored) { kind = Kind.HYDRAULIC_WINCH; }
        }
        cooldownDuration = json.has("cooldown") ? Math.max(1, json.get("cooldown").getAsInt()) : kind.defaultCooldownTicks();
        cooldown = 0;
        if (json.has("power")) power = Math.max(0.0F, json.get("power").getAsFloat());
        if (json.has("resource_cost")) resourceCost = Math.max(0.0F, json.get("resource_cost").getAsFloat());
    }

    @Override protected void saveAdditional(HolderLookup.Provider provider, CompoundTag tag) {
        tag.putString("Kind", kind.name());
        tag.putInt("Cooldown", cooldown);
        tag.putInt("CooldownDuration", maxCooldown());
        tag.putFloat("Power", power);
        tag.putFloat("ResourceCost", resourceCost);
    }

    @Override protected void loadAdditional(HolderLookup.Provider provider, CompoundTag tag) {
        if (tag.contains("Kind")) {
            try { kind = Kind.valueOf(tag.getString("Kind")); }
            catch (IllegalArgumentException ignored) { kind = Kind.HYDRAULIC_WINCH; }
        }
        cooldown = Math.max(0, tag.getInt("Cooldown"));
        cooldownDuration = tag.contains("CooldownDuration") ? Math.max(1, tag.getInt("CooldownDuration")) : kind.defaultCooldownTicks();
        power = tag.contains("Power") ? Math.max(0.0F, tag.getFloat("Power")) : 1.0F;
        resourceCost = tag.contains("ResourceCost") ? Math.max(0.0F, tag.getFloat("ResourceCost")) : 1.0F;
    }

    @Override public IModificationComponent copy() {
        ActiveSkillComponent copy = new ActiveSkillComponent();
        copy.active = active;
        copy.kind = kind;
        copy.cooldownDuration = cooldownDuration;
        copy.power = power;
        copy.resourceCost = resourceCost;
        return copy;
    }
}
