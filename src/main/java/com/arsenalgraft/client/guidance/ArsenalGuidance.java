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

    private static boolean hasGraft(LocalPlayer player) {
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (inventory.getItem(i).is(ArsenalGraft.GRAFT.get())) {
                return true;
            }
        }
        return false;
    }
}
