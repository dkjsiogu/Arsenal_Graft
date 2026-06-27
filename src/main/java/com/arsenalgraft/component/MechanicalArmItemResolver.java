package com.arsenalgraft.component;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.component.impl.HeterograftComponent;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

public final class MechanicalArmItemResolver {

    private MechanicalArmItemResolver() {
    }

    public static List<CastingFocusInfo> getCastingFocusItems(Player player) {
        List<CastingFocusInfo> focuses = new ArrayList<>();
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);

        for (InstalledModification mod : data.getAllModifications()) {
            if (!mod.isActive()) {
                continue;
            }

            for (var component : mod.getComponents().values()) {
                if (component instanceof HeterograftComponent heteroComp) {
                    for (var heldItem : heteroComp.getAllHeldItems()) {
                        if (heldItem.gripType().canCast()) {
                            focuses.add(new CastingFocusInfo(
                                    heldItem.item(),
                                    heldItem.slotIndex(),
                                    mod.getId()
                            ));
                        }
                    }
                }
            }
        }

        return focuses;
    }

    public record CastingFocusInfo(ItemStack item, int slotIndex, String modificationId) {
        public ItemStack copy() {
            return item.copy();
        }
    }
}
