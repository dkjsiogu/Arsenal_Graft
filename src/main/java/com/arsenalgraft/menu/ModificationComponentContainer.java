package com.arsenalgraft.menu;

import com.arsenalgraft.api.ArmConfig;
import com.arsenalgraft.api.GripType;
import com.arsenalgraft.api.SlotFilter;
import com.arsenalgraft.component.impl.HeterograftComponent;
import com.arsenalgraft.component.impl.InventoryComponent;
import com.arsenalgraft.combat.MechanicalArmWeaponCache;
import net.minecraft.core.NonNullList;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

public class ModificationComponentContainer implements Container {

    private final Player owner;
    private final InventoryComponent inventoryComponent;
    private final HeterograftComponent heterograftComponent;
    private final NonNullList<ItemStack> clientItems;
    private final List<ModificationComponentMenu.SlotInfo> slotInfo;

    private ModificationComponentContainer(Player owner, InventoryComponent inventoryComponent,
                                           HeterograftComponent heterograftComponent,
                                           NonNullList<ItemStack> clientItems,
                                           List<ModificationComponentMenu.SlotInfo> slotInfo) {
        this.owner = owner;
        this.inventoryComponent = inventoryComponent;
        this.heterograftComponent = heterograftComponent;
        this.clientItems = clientItems;
        this.slotInfo = List.copyOf(slotInfo);
    }

    public static ModificationComponentContainer of(Player owner, InventoryComponent component) {
        List<ModificationComponentMenu.SlotInfo> info = new ArrayList<>();
        for (int i = 0; i < component.getSlotCount(); i++) {
            info.add(new ModificationComponentMenu.SlotInfo(component.getSlotFilter(), null));
        }
        return new ModificationComponentContainer(owner, component, null, null, info);
    }

    public static ModificationComponentContainer of(Player owner, HeterograftComponent component) {
        List<ModificationComponentMenu.SlotInfo> info = new ArrayList<>();
        for (int i = 0; i < component.getTotalSlots(); i++) {
            ArmConfig config = armConfigFor(component, i);
            SlotFilter filter = config != null ? config.itemFilter() : SlotFilter.ANY;
            GripType grip = config != null ? config.gripType() : GripType.WEAPON_ACTIVE;
            info.add(new ModificationComponentMenu.SlotInfo(filter, grip));
        }
        return new ModificationComponentContainer(owner, null, component, null, info);
    }

    public static ModificationComponentContainer client(List<ModificationComponentMenu.SlotInfo> slotInfo) {
        return new ModificationComponentContainer(null, null, null,
                NonNullList.withSize(slotInfo.size(), ItemStack.EMPTY), slotInfo);
    }

    @Nullable
    private static ArmConfig armConfigFor(HeterograftComponent component, int slot) {
        for (ArmConfig config : component.getArmConfigs()) {
            if (config.slotIndex() == slot) {
                return config;
            }
        }
        return null;
    }

    public List<ModificationComponentMenu.SlotInfo> slotInfo() {
        return slotInfo;
    }

    @Override
    public int getContainerSize() {
        if (inventoryComponent != null) {
            return inventoryComponent.getSlotCount();
        }
        if (heterograftComponent != null) {
            return heterograftComponent.getTotalSlots();
        }
        return clientItems.size();
    }

    @Override
    public boolean isEmpty() {
        for (int i = 0; i < getContainerSize(); i++) {
            if (!getItem(i).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    @Override
    @Nonnull
    public ItemStack getItem(int slot) {
        if (!validSlot(slot)) {
            return ItemStack.EMPTY;
        }
        if (inventoryComponent != null) {
            return inventoryComponent.getItem(slot);
        }
        if (heterograftComponent != null) {
            return heterograftComponent.getItem(slot);
        }
        return clientItems.get(slot);
    }

    @Override
    @Nonnull
    public ItemStack removeItem(int slot, int amount) {
        if (!validSlot(slot) || amount <= 0) {
            return ItemStack.EMPTY;
        }
        if (clientItems != null) {
            ItemStack removed = ContainerHelper.removeItem(clientItems, slot, amount);
            if (!removed.isEmpty()) {
                setChanged();
            }
            return removed;
        }
        ItemStack stack = getItem(slot);
        if (stack.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack removed = stack.split(amount);
        if (stack.isEmpty()) {
            setItem(slot, ItemStack.EMPTY);
        } else {
            setChanged();
        }
        return removed;
    }

    @Override
    @Nonnull
    public ItemStack removeItemNoUpdate(int slot) {
        if (!validSlot(slot)) {
            return ItemStack.EMPTY;
        }
        ItemStack current = getItem(slot);
        if (current.isEmpty()) {
            return ItemStack.EMPTY;
        }
        setItem(slot, ItemStack.EMPTY);
        return current;
    }

    @Override
    public void setItem(int slot, @Nonnull ItemStack stack) {
        if (!validSlot(slot)) {
            return;
        }
        ItemStack value = stack;
        if (!value.isEmpty() && value.getCount() > getMaxStackSize(value)) {
            value = value.copy();
            value.setCount(getMaxStackSize(value));
        }
        if (!value.isEmpty() && !canPlaceItem(slot, value)) {
            return;
        }
        if (inventoryComponent != null) {
            inventoryComponent.setItem(slot, value);
        } else if (heterograftComponent != null) {
            heterograftComponent.setItem(slot, value);
        } else {
            clientItems.set(slot, value);
        }
        setChanged();
    }

    @Override
    public void setChanged() {
        if (owner != null && !owner.level().isClientSide) {
            MechanicalArmWeaponCache.invalidate(owner.getUUID());
        }
    }

    @Override
    public boolean stillValid(@Nonnull Player player) {
        return owner == null || owner.getUUID().equals(player.getUUID());
    }

    @Override
    public boolean canPlaceItem(int slot, @Nonnull ItemStack stack) {
        if (stack.isEmpty()) {
            return true;
        }
        if (!validSlot(slot)) {
            return false;
        }
        return slotInfo.get(slot).filter().accepts(stack);
    }

    @Override
    public void clearContent() {
        for (int i = 0; i < getContainerSize(); i++) {
            setItem(i, ItemStack.EMPTY);
        }
    }

    private boolean validSlot(int slot) {
        return slot >= 0 && slot < getContainerSize();
    }
}
