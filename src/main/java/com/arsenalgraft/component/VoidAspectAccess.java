package com.arsenalgraft.component;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.component.impl.InventoryComponent;
import com.arsenalgraft.component.impl.VoidAspectComponent;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nonnull;
import java.util.List;
import java.util.Optional;

/** 虚相组件与同改造 inventory 的配对查询。 */
public final class VoidAspectAccess {

    private VoidAspectAccess() {
    }

    public record Instance(InstalledModification modification,
                           VoidAspectComponent aspect,
                           InventoryComponent inventory) {
    }

    @Nonnull
    public static Optional<Instance> findFirst(@Nonnull Player player) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        for (InstalledModification mod : data.getAllModifications()) {
            if (!mod.isActive()) {
                continue;
            }
            if (mod.getComponent(VoidAspectComponent.TYPE) instanceof VoidAspectComponent aspect
                    && aspect.isActive()
                    && mod.getComponent(InventoryComponent.TYPE) instanceof InventoryComponent inventory
                    && inventory.isActive()) {
                return Optional.of(new Instance(mod, aspect, inventory));
            }
        }
        return Optional.empty();
    }

    @Nonnull
    public static List<Integer> availableBookSlots(@Nonnull InventoryComponent inventory) {
        return VoidAspectComponent.availableBookSlots(inventory);
    }

    @Nonnull
    public static ItemStack selectedBook(@Nonnull Instance instance) {
        return instance.aspect().selectedBook(instance.inventory());
    }

    public static int selectedBookSlot(@Nonnull Instance instance) {
        return instance.aspect().selectedBookSlot(instance.inventory());
    }

    public static boolean changeBook(@Nonnull Instance instance, int delta) {
        return instance.aspect().changeBook(instance.inventory(), delta);
    }

    public static boolean changeSpell(@Nonnull Instance instance, int delta) {
        return instance.aspect().changeSpell(instance.inventory(), delta);
    }

    public static boolean selectBookSlot(@Nonnull Instance instance, int inventorySlot) {
        return instance.aspect().selectBookSlot(instance.inventory(), inventorySlot);
    }

    public static boolean selectSpell(@Nonnull Instance instance, int inventorySlot, int spellIndex) {
        return instance.aspect().selectSpell(instance.inventory(), inventorySlot, spellIndex);
    }

    public static boolean castSelectedSpell(@Nonnull Player player, @Nonnull Instance instance) {
        return instance.aspect().castSelectedSpell(player, instance.inventory());
    }

    public static boolean castSpellFromInventorySlot(@Nonnull Player player, @Nonnull Instance instance,
                                                     int inventorySlot) {
        return castSpellFromInventorySlot(player, instance, inventorySlot, false);
    }

    public static boolean castSpellFromInventorySlot(@Nonnull Player player, @Nonnull Instance instance,
                                                     int inventorySlot, boolean additionalChannel) {
        if (inventorySlot < 0 || inventorySlot >= instance.inventory().getSlotCount()) {
            return false;
        }
        return instance.aspect().castSpellFromInventorySlot(player, instance.inventory(), inventorySlot, additionalChannel);
    }

    public static int castConcurrentSpells(@Nonnull Player player, @Nonnull Instance instance) {
        return castConcurrentSpells(player, instance, false);
    }

    public static int castConcurrentSpells(@Nonnull Player player, @Nonnull Instance instance,
                                           boolean immediate) {
        return instance.aspect().castConcurrentSpells(player, instance.inventory(), immediate);
    }
}
