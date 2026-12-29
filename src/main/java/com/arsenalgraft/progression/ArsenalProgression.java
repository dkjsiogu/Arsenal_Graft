package com.arsenalgraft.progression;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.ModificationTemplate;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;

/** Awards body-grafting progression from real server-side player actions. */
public final class ArsenalProgression {
    public static final ResourceLocation FIRST_CONFIG = id("body_grafting/configured_modification");

    public static final ResourceLocation CRAFT_SURGICAL_TABLE = id("main/craft_surgical_table");
    public static final ResourceLocation IMPLANT_FIRST_ORGAN = id("main/implant_first_organ");
    public static final ResourceLocation CALIBRATE_MECHANICAL_ARM = id("main/calibrate_mechanical_arm");
    public static final ResourceLocation PREPARE_ARSENAL_HUB = id("main/prepare_arsenal_hub");
    public static final ResourceLocation ACTIVATE_FIRST_MEGASTRUCTURE = id("main/activate_first_megastructure");

    private static final String DONE = "done";

    private ArsenalProgression() {}

    public static void recordInstallation(ServerPlayer player) {
        recordInstallation(player, null);
    }

    public static void recordInstallation(ServerPlayer player, @Nullable ModificationTemplate template) {
        award(player, IMPLANT_FIRST_ORGAN);
        if (template != null && isArmTemplate(template.getId().getPath(), template.getTags())) {
            award(player, CALIBRATE_MECHANICAL_ARM);
        }
    }

    public static boolean isArmTemplate(String path, java.util.Collection<String> tags) {
        return tags.contains("mechanical_arm") || path.matches("(?:.*_)?arms?(?:_.*)?");
    }

    public static void recordSurgicalHub(ServerPlayer player) {
        award(player, PREPARE_ARSENAL_HUB);
    }

    public static void recordMegastructureActivation(ServerPlayer player) {
        award(player, ACTIVATE_FIRST_MEGASTRUCTURE);
    }

    public static void recordFirstDefense(ServerPlayer player) {
        award(player, id("main/first_defense"));
    }

    public static void recordOpeningChoice(ServerPlayer player, OpeningJourney.Offer offer) {
        String node = switch (offer) {
            case PROTOTYPE -> "main/field_prototype";
            case REINVEST -> "main/first_reinvestment";
            case SUPPORT -> "main/sample_support";
            case S2 -> "main/s2_reinvestment";
        };
        award(player, id(node));
    }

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
