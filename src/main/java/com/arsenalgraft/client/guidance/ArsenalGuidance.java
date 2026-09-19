package com.arsenalgraft.client.guidance;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

import java.util.HashSet;
import java.util.Set;

public final class ArsenalGuidance {

    public static final String GRAFT_ACQUIRED = "graft_acquired";
    public static final String TERMINAL_OPENED = "terminal_opened";

    private static final Set<String> SEEN = new HashSet<>();

    private ArsenalGuidance() {}

    public static void tick(LocalPlayer player) {
        if (!GuidedObjectives.ready()) return;
        if (hasGraft(player)) {
            trigger(GRAFT_ACQUIRED);
        }
    }

    public static void trigger(String id) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }

        if (!SEEN.add(id)) {
            return;
        }

        mc.getToasts().addToast(new ArsenalGuidanceToast(
                Component.translatable("toast.arsenalgraft." + id + ".title"),
                Component.translatable("toast.arsenalgraft." + id + ".body")
        ));
    }

    public static void resetSession() {
        SEEN.clear();
    }

    public static void seed(LocalPlayer player) {
        if (hasGraft(player) || player.getData(com.arsenalgraft.capability.ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getInstalledCount() > 0)
            SEEN.add(GRAFT_ACQUIRED);
    }

    private static boolean hasGraft(LocalPlayer player) {
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            net.minecraft.world.item.ItemStack stack = inventory.getItem(i);
            if (com.arsenalgraft.api.GraftTier.countUsable(java.util.List.of(stack),
                    com.arsenalgraft.api.GraftTier.BASIC) > 0) {
                return true;
            }
        }
        return false;
    }
}
