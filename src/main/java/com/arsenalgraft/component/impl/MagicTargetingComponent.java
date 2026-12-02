package com.arsenalgraft.component.impl;

import com.arsenalgraft.api.TargetMode;
import com.arsenalgraft.api.TargetScope;
import com.arsenalgraft.component.BaseComponent;
import com.arsenalgraft.component.IModificationComponent;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/** 魔法侧目标演算组件：为虚相施法提供 AOE/LOCK 目标选择和朝向辅助。 */
public class MagicTargetingComponent extends BaseComponent {
    public static final String TYPE = "spell_targeting";

    private boolean enabled = true;
    private int maxTargetDistance = 12;
    private int scanInterval = 4;
    private TargetMode targetMode = TargetMode.LOCK;
    private boolean targetPlayers = false;
    private boolean targetNeutralMobs = false;
    private TargetScope targetScope = TargetScope.HOSTILE;
    private boolean autoFaceTarget = true;

    @Override
    @Nonnull
    public String getComponentType() {
        return TYPE;
    }

    public boolean shouldSendClientRequest(boolean castDown, boolean castStarted,
                                           long currentTick, long lastRequestTick) {
        return enabled
                && castDown
                && (castStarted || lastRequestTick < 0 || currentTick - lastRequestTick >= scanInterval);
    }

    public boolean isEnabled() {
        return enabled;
    }

    public MagicTargetingComponent setEnabled(boolean enabled) {
        this.enabled = enabled;
        return this;
    }

    public int getMaxTargetDistance() {
        return maxTargetDistance;
    }

    public MagicTargetingComponent setMaxTargetDistance(int maxTargetDistance) {
        this.maxTargetDistance = Math.max(1, Math.min(48, maxTargetDistance));
        return this;
    }

    public int getScanInterval() {
        return scanInterval;
    }

    public MagicTargetingComponent setScanInterval(int scanInterval) {
        this.scanInterval = Math.max(1, scanInterval);
        return this;
    }

    public TargetMode getTargetMode() {
        return targetMode;
    }

    public MagicTargetingComponent setTargetMode(TargetMode targetMode) {
        this.targetMode = targetMode != null ? targetMode : TargetMode.AOE;
        return this;
    }

    public MagicTargetingComponent cycleTargetMode() {
        targetMode = targetMode.next();
        return this;
    }

    public TargetScope getTargetScope() {
        return targetScope;
    }

    public MagicTargetingComponent setTargetScope(TargetScope targetScope) {
        this.targetScope = targetScope != null ? targetScope : TargetScope.HOSTILE;
        return this;
    }

    public boolean canTargetPlayers() {
        return targetPlayers && targetScope == TargetScope.ALL;
    }

    public MagicTargetingComponent setTargetPlayers(boolean targetPlayers) {
        this.targetPlayers = targetPlayers;
        return this;
    }

    public boolean canTargetNeutralMobs() {
        return targetNeutralMobs && targetScope != TargetScope.HOSTILE;
    }

    public MagicTargetingComponent setTargetNeutralMobs(boolean targetNeutralMobs) {
        this.targetNeutralMobs = targetNeutralMobs;
        return this;
    }

    public boolean shouldAutoFaceTarget() {
        return autoFaceTarget;
    }

    public MagicTargetingComponent setAutoFaceTarget(boolean autoFaceTarget) {
        this.autoFaceTarget = autoFaceTarget;
        return this;
    }

    @Override
    @Nullable
    public IModificationComponent copy() {
        MagicTargetingComponent copy = new MagicTargetingComponent();
        copy.enabled = enabled;
        copy.maxTargetDistance = maxTargetDistance;
        copy.scanInterval = scanInterval;
        copy.targetMode = targetMode;
        copy.targetPlayers = targetPlayers;
        copy.targetNeutralMobs = targetNeutralMobs;
        copy.targetScope = targetScope;
        copy.autoFaceTarget = autoFaceTarget;
        copy.setActive(isActive());
        return copy;
    }

    @Override
    protected void saveAdditional(@Nonnull HolderLookup.Provider provider, @Nonnull CompoundTag tag) {
        tag.putBoolean("enabled", enabled);
        tag.putInt("maxTargetDistance", maxTargetDistance);
        tag.putInt("scanInterval", scanInterval);
        tag.putString("targetMode", targetMode.name());
        tag.putBoolean("targetPlayers", targetPlayers);
        tag.putBoolean("targetNeutralMobs", targetNeutralMobs);
        tag.putString("targetScope", targetScope.name());
        tag.putBoolean("autoFaceTarget", autoFaceTarget);
    }

    @Override
    protected void loadAdditional(@Nonnull HolderLookup.Provider provider, @Nonnull CompoundTag tag) {
        if (tag.contains("enabled")) {
            enabled = tag.getBoolean("enabled");
        }
        if (tag.contains("maxTargetDistance")) {
            setMaxTargetDistance(tag.getInt("maxTargetDistance"));
        }
        if (tag.contains("scanInterval")) {
            setScanInterval(tag.getInt("scanInterval"));
        }
        if (tag.contains("targetMode")) {
            targetMode = TargetMode.fromId(tag.getString("targetMode"));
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
        if (tag.contains("autoFaceTarget")) {
            autoFaceTarget = tag.getBoolean("autoFaceTarget");
        }
    }
}
