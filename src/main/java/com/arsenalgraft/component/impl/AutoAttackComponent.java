package com.arsenalgraft.component.impl;

import com.arsenalgraft.api.TargetMode;
import com.arsenalgraft.api.TargetScope;
import com.arsenalgraft.component.BaseComponent;
import com.arsenalgraft.component.IModificationComponent;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Locale;

public class AutoAttackComponent extends BaseComponent {

    public static final String TYPE = "auto_attack";

    public enum TriggerMode {
        LEFT_CLICK,
        HOLD,
        AUTO;

        public TriggerMode next() {
            TriggerMode[] values = values();
            return values[(ordinal() + 1) % values.length];
        }

        public static TriggerMode fromId(String id) {
            if (id == null || id.isBlank()) {
                return HOLD;
            }
            try {
                return TriggerMode.valueOf(id.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                return HOLD;
            }
        }
    }

    private boolean enabled = true;
    private boolean multiWeaponEnabled = true;
    private float minCooldownPercent = 0.9f;
    private int maxTargetDistance = 5;
    private boolean auraEnabled = true;
    private boolean targetPlayers = false;
    private boolean targetNeutralMobs = false;
    private TargetScope targetScope = TargetScope.HOSTILE;
    private int auraScanInterval = 2;
    private TargetMode targetMode = TargetMode.AOE;
    private TriggerMode triggerMode = TriggerMode.HOLD;

    public AutoAttackComponent() {
        super();
    }

    public AutoAttackComponent(boolean multiWeaponEnabled, float minCooldownPercent, int maxTargetDistance) {
        super();
        this.multiWeaponEnabled = multiWeaponEnabled;
        this.minCooldownPercent = minCooldownPercent;
        this.maxTargetDistance = maxTargetDistance;
    }

    @Override
    @Nonnull
    public String getComponentType() {
        return TYPE;
    }

    public boolean shouldAutoAttack(Player player) {
        if (!enabled) {
            return false;
        }
        return player.getAttackStrengthScale(0.5f) >= minCooldownPercent;
    }

    public boolean shouldSendClientRequest(boolean attackDown, boolean attackStarted,
                                           long currentTick, long lastAutoRequestTick) {
        return switch (triggerMode) {
            case LEFT_CLICK -> attackStarted;
            case HOLD -> attackDown;
            case AUTO -> lastAutoRequestTick < 0 || currentTick - lastAutoRequestTick >= auraScanInterval;
        };
    }

    public boolean isMultiWeaponEnabled() {
        return multiWeaponEnabled;
    }

    public float getMinCooldownPercent() {
        return minCooldownPercent;
    }

    public int getMaxTargetDistance() {
        return maxTargetDistance;
    }

    public boolean isAuraEnabled() {
        return auraEnabled;
    }

    public AutoAttackComponent setAuraEnabled(boolean auraEnabled) {
        this.auraEnabled = auraEnabled;
        return this;
    }

    public TargetScope getTargetScope() {
        return targetScope;
    }

    public AutoAttackComponent setTargetScope(TargetScope targetScope) {
        this.targetScope = targetScope != null ? targetScope : TargetScope.HOSTILE;
        return this;
    }

    public boolean canTargetPlayers() {
        return targetPlayers && targetScope == TargetScope.ALL;
    }

    public AutoAttackComponent setTargetPlayers(boolean targetPlayers) {
        this.targetPlayers = targetPlayers;
        return this;
    }

    public boolean canTargetNeutralMobs() {
        return targetNeutralMobs && targetScope != TargetScope.HOSTILE;
    }

    public AutoAttackComponent setTargetNeutralMobs(boolean targetNeutralMobs) {
        this.targetNeutralMobs = targetNeutralMobs;
        return this;
    }

    public int getAuraScanInterval() {
        return auraScanInterval;
    }

    public AutoAttackComponent setAuraScanInterval(int auraScanInterval) {
        this.auraScanInterval = Math.max(1, auraScanInterval);
        return this;
    }

    public TargetMode getTargetMode() {
        return targetMode;
    }

    public AutoAttackComponent setTargetMode(TargetMode targetMode) {
        this.targetMode = targetMode != null ? targetMode : TargetMode.AOE;
        return this;
    }

    public AutoAttackComponent cycleTargetMode() {
        this.targetMode = this.targetMode.next();
        return this;
    }

    public TriggerMode getTriggerMode() {
        return triggerMode;
    }

    public AutoAttackComponent setTriggerMode(TriggerMode triggerMode) {
        this.triggerMode = triggerMode != null ? triggerMode : TriggerMode.HOLD;
        return this;
    }

    public AutoAttackComponent cycleTriggerMode() {
        this.triggerMode = this.triggerMode.next();
        return this;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isEnabled() {
        return enabled;
    }

    @Override
    @Nullable
    public IModificationComponent copy() {
        AutoAttackComponent copy = new AutoAttackComponent();
        copy.enabled = this.enabled;
        copy.multiWeaponEnabled = this.multiWeaponEnabled;
        copy.minCooldownPercent = this.minCooldownPercent;
        copy.maxTargetDistance = this.maxTargetDistance;
        copy.auraEnabled = this.auraEnabled;
        copy.targetPlayers = this.targetPlayers;
        copy.targetNeutralMobs = this.targetNeutralMobs;
        copy.targetScope = targetScope;
        copy.auraScanInterval = this.auraScanInterval;
        copy.targetMode = this.targetMode;
        copy.triggerMode = this.triggerMode;
        copy.setActive(this.isActive());
        return copy;
    }

    @Override
    protected void saveAdditional(@Nonnull HolderLookup.Provider provider, @Nonnull CompoundTag tag) {
        tag.putBoolean("enabled", enabled);
        tag.putBoolean("multiWeaponEnabled", multiWeaponEnabled);
        tag.putFloat("minCooldownPercent", minCooldownPercent);
        tag.putInt("maxTargetDistance", maxTargetDistance);
        tag.putBoolean("auraEnabled", auraEnabled);
        tag.putBoolean("targetPlayers", targetPlayers);
        tag.putBoolean("targetNeutralMobs", targetNeutralMobs);
        tag.putString("targetScope", targetScope.name());
        tag.putInt("auraScanInterval", auraScanInterval);
        tag.putString("targetMode", targetMode.name());
        tag.putString("triggerMode", triggerMode.name());
    }

    @Override
    protected void loadAdditional(@Nonnull HolderLookup.Provider provider, @Nonnull CompoundTag tag) {
        if (tag.contains("enabled")) {
            enabled = tag.getBoolean("enabled");
        }
        if (tag.contains("multiWeaponEnabled")) {
            multiWeaponEnabled = tag.getBoolean("multiWeaponEnabled");
        }
        if (tag.contains("minCooldownPercent")) {
            minCooldownPercent = tag.getFloat("minCooldownPercent");
        }
        if (tag.contains("maxTargetDistance")) {
            maxTargetDistance = tag.getInt("maxTargetDistance");
        }
        if (tag.contains("auraEnabled")) {
            auraEnabled = tag.getBoolean("auraEnabled");
        }
        if (tag.contains("targetPlayers")) {
            targetPlayers = tag.getBoolean("targetPlayers");
        }
        if (tag.contains("targetScope")) {
            targetScope = TargetScope.fromId(tag.getString("targetScope"));
        }
        if (tag.contains("targetNeutralMobs")) {
            targetNeutralMobs = tag.getBoolean("targetNeutralMobs");
        }
        if (tag.contains("auraScanInterval")) {
            auraScanInterval = Math.max(1, tag.getInt("auraScanInterval"));
        }
        if (tag.contains("targetMode")) {
            targetMode = TargetMode.fromId(tag.getString("targetMode"));
        }
        if (tag.contains("triggerMode")) {
            triggerMode = TriggerMode.fromId(tag.getString("triggerMode"));
        }
    }
}
