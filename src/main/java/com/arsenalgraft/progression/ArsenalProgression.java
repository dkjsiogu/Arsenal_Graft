package com.arsenalgraft.progression;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/** Awards body-grafting progression from real server-side player actions. */
public final class ArsenalProgression {
    public static final ResourceLocation FIRST_INSTALL = id("body_grafting/installed_modification");
    public static final ResourceLocation FIRST_CONFIG = id("body_grafting/configured_modification");

    private static final String DONE = "done";

    private ArsenalProgression() {}

    /**
     * Records a successful modification installation.
     *
     * @param player Player whose body state changed.
     */
    public static void recordInstallation(ServerPlayer player) {
        award(player, FIRST_INSTALL);
    }

    /**
     * Records that the player opened a real configurable graft component.
     *
     * @param player Player who opened the configuration menu.
     */
    public static void recordConfiguration(ServerPlayer player) {
        award(player, FIRST_CONFIG);
    }

    private static void award(ServerPlayer player, ResourceLocation id) {
        AdvancementHolder advancement = player.server.getAdvancements().get(id);
        if (advancement == null) {
            ArsenalGraft.LOGGER.warn("Missing Arsenal Graft advancement {}", id);
            return;
        }
        if (player.getAdvancements().award(advancement, DONE)) {
            ArsenalGraft.LOGGER.info("[progression] awarded {} to {}", id, player.getName().getString());
        }
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, path);
    }
}
