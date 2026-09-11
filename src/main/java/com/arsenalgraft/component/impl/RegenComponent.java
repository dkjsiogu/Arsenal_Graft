package com.arsenalgraft.component.impl;

import com.arsenalgraft.component.BaseComponent;
import com.arsenalgraft.component.IModificationComponent;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * 再生组件 - 真实的被动生命恢复(替代 regeneration 药水)。
 * 周期性对未满血的玩家调用 heal(),可配置每次恢复量与间隔。
 */
public class RegenComponent extends BaseComponent {

    public static final String TYPE = "regen";

    /** 每次恢复的 HP。 */
    private float healPerPulse = 1.0F;
    /** 两次恢复之间的 tick 间隔。 */
    private int intervalTicks = 80;
    private int accumulator = 0;

    public RegenComponent() {
    }

    @Override
    @Nonnull
    public String getComponentType() {
        return TYPE;
    }

    public RegenComponent healPerPulse(float amount) {
        this.healPerPulse = Math.max(0.0F, amount);
        return this;
    }

    public RegenComponent intervalTicks(int ticks) {
        this.intervalTicks = Math.max(4, ticks);
        return this;
    }

    @Override
    public void tick(@Nonnull Player player) {
        if (player.getHealth() >= player.getMaxHealth()) {
            return;
        }
        if (++accumulator < intervalTicks) {
            return;
        }
        accumulator = 0;
        player.heal(healPerPulse * com.arsenalgraft.rift.conquest.WorldPartBenefits.fixedHealing(player));
    }

    @Override
    protected void saveAdditional(@Nonnull HolderLookup.Provider provider, @Nonnull CompoundTag tag) {
        tag.putFloat("HealPerPulse", healPerPulse);
        tag.putInt("IntervalTicks", intervalTicks);
    }

    @Override
    protected void loadAdditional(@Nonnull HolderLookup.Provider provider, @Nonnull CompoundTag tag) {
        healPerPulse = tag.getFloat("HealPerPulse");
        intervalTicks = Math.max(4, tag.getInt("IntervalTicks"));
    }

    @Override
    @Nullable
    public IModificationComponent copy() {
        RegenComponent copy = new RegenComponent();
        copy.active = this.active;
        copy.healPerPulse = this.healPerPulse;
        copy.intervalTicks = this.intervalTicks;
        return copy;
    }

    public float healPerPulse() {
        return healPerPulse;
    }

    public int intervalTicks() {
        return intervalTicks;
    }
}
