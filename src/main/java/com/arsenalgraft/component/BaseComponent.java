package com.arsenalgraft.component;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;

import javax.annotation.Nonnull;

/**
 * BaseComponent - 组件基类
 *
 * 提供通用的组件实现
 */
public abstract class BaseComponent implements IModificationComponent {

    protected boolean active = true;

    @Override
    public boolean isActive() {
        return active;
    }

    @Override
    public void setActive(boolean active) {
        this.active = active;
    }

    @Override
    @Nonnull
    public CompoundTag serializeNBT(@Nonnull HolderLookup.Provider provider) {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("Active", active);
        saveAdditional(provider, tag);
        return tag;
    }

    @Override
    public void deserializeNBT(@Nonnull HolderLookup.Provider provider, @Nonnull CompoundTag tag) {
        active = !tag.contains("Active") || tag.getBoolean("Active");
        loadAdditional(provider, tag);
    }

    /**
     * 子类重写以保存额外数据
     */
    protected void saveAdditional(@Nonnull HolderLookup.Provider provider, @Nonnull CompoundTag tag) {}

    /**
     * 子类重写以加载额外数据
     */
    protected void loadAdditional(@Nonnull HolderLookup.Provider provider, @Nonnull CompoundTag tag) {}
}
