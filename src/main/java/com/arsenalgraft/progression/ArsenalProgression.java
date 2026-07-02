package com.arsenalgraft.progression;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.body.BodyLoadAnalyzer;
import com.arsenalgraft.body.BodyLoadSnapshot;
import com.arsenalgraft.body.BodyPressure;
import com.arsenalgraft.body.BodyResource;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** Awards body-grafting progression from real server-side player actions. */
public final class ArsenalProgression {
    public static final ResourceLocation FIRST_INSTALL = id("body_grafting/installed_modification");
    public static final ResourceLocation FIRST_CONFIG = id("body_grafting/configured_modification");
    public static final ResourceLocation FIRST_OVERLOAD = id("body_grafting/overloaded_body");
    public static final ResourceLocation FIRST_STABILIZED = id("body_grafting/stabilized_body");

    private static final String DONE = "done";

    private ArsenalProgression() {}

    /**
     * Records a successful modification installation and evaluates body-load milestones.
     *
     * @param player Player whose body state changed.
     */
    public static void recordInstallation(ServerPlayer player) {
        award(player, FIRST_INSTALL);
        recordBodyLoad(player);
    }

    /**
     * Records that the player opened a real configurable graft component.
     *
     * @param player Player who opened the configuration menu.
     */
    public static void recordConfiguration(ServerPlayer player) {
        award(player, FIRST_CONFIG);
    }

    /**
     * Evaluates overload and governor stabilization against currently active grafts.
     *
     * @param player Player whose active body should be inspected.
     */
    public static void recordBodyLoad(ServerPlayer player) {
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        BodyLoadSnapshot snapshot = summarizeActive(data);
        boolean stabilized = isStabilized(snapshot);
        if (snapshot.hasPressure() || stabilized) {
            award(player, FIRST_OVERLOAD);
        }
        if (stabilized) {
            award(player, FIRST_STABILIZED);
        }
    }

    static BodyLoadSnapshot summarizeActive(PlayerModificationData data) {
        List<ModificationBodyProfile> profiles = new ArrayList<>();
        for (InstalledModification mod : data.getAllModifications()) {
            if (mod.isActive() && mod.getTemplate() != null) {
                profiles.add(mod.getTemplate().getBodyProfile());
            }
        }
        return summarizeProfiles(profiles);
    }

    static BodyLoadSnapshot summarizeProfiles(Collection<ModificationBodyProfile> profiles) {
        return BodyLoadAnalyzer.summarize(profiles);
    }

    static boolean isStabilized(BodyLoadSnapshot snapshot) {
        for (BodyResource resource : BodyResource.values()) {
            int overload = snapshot.used(resource) - snapshot.capacity(resource);
            if (overload <= 0) {
                continue;
            }
            BodyPressure pressure = resource.overloadPressure();
            if (snapshot.relief(pressure) > 0 && snapshot.pressure(pressure) == 0) {
                return true;
            }
        }
        return false;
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
