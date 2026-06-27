package com.arsenalgraft.menu;

import net.minecraft.world.Container;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nonnull;

public class ModificationComponentSlot extends Slot {

    public ModificationComponentSlot(Container container, int slot, int x, int y) {
        super(container, slot, x, y);
    }

    @Override
    public boolean mayPlace(@Nonnull ItemStack stack) {
        return this.container.canPlaceItem(getContainerSlot(), stack);
    }
}
