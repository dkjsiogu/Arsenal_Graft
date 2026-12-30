package com.arsenalgraft.body;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.TemplateMetadataLookup;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.equipment.EquipmentAxiom;
import com.arsenalgraft.equipment.EquipmentGraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.Collection;

/**
 * 纯真器官能力解析中心（零假分数、零总件数阶梯）。
 *
 * <p>随身自主重构、全息投影、筑桥、整地与群系塑形全部严格绑定玩家当前真实激活的器官标签、
 * 特定器官本体、世界献祭部件、装备共鸣词条或自有世界造物主身份。</p>
 */
public final class OrganCapabilityResolver {

    public static final String FIELD_RECONSTRUCT_TAG = "field_reconstruct";
    public static final String BRIDGE_TAG = "worldshaper_bridge";
    public static final String PLATFORM_TAG = "worldshaper_platform";
    public static final String BIOME_TAG = "worldshaper_biome";
    public static final String ECHO_CARTOGRAPHY_EYE = "echo_cartography_eye";

    private OrganCapabilityResolver() {}

    public static boolean canFieldReconstruct(@Nullable Player player) {
        if (player == null) return false;
        if (player.isCreative()) return true;
        return canFieldReconstruct(modsOf(player));
    }

    public static boolean canFieldReconstruct(@Nullable Collection<InstalledModification> mods) {
        if (mods == null || mods.isEmpty()) return false;
        for (InstalledModification mod : mods) {
            if (mod == null || !mod.isActive()) continue;
            if ("shulker_life".equals(mod.worldPart())) {
                return true;
            }
            if (TemplateMetadataLookup.tagsOf(mod.getTemplateId()).contains(FIELD_RECONSTRUCT_TAG)) {
                return true;
            }
        }
        return false;
    }

    public static boolean canBridge(@Nullable Player player, boolean inAuthorizedHome) {
        if (player == null) return false;
        if (player.isCreative() || inAuthorizedHome) return true;
        return canBridge(modsOf(player), false) || hasResonantOmniBreaker(player);
    }

    public static boolean canBridge(@Nullable Collection<InstalledModification> mods, boolean inAuthorizedHome) {
        return inAuthorizedHome || hasActiveTag(mods, BRIDGE_TAG);
    }

    public static boolean canPlatform(@Nullable Player player, boolean inAuthorizedHome) {
        if (player == null) return false;
        if (player.isCreative() || inAuthorizedHome) return true;
        return canPlatform(modsOf(player), false) || hasResonantOmniBreaker(player);
    }

    public static boolean canPlatform(@Nullable Collection<InstalledModification> mods, boolean inAuthorizedHome) {
        return inAuthorizedHome || hasActiveTag(mods, PLATFORM_TAG);
    }

    public static boolean canBiome(@Nullable Player player, boolean inAuthorizedHome) {
        if (player == null) return false;
        if (player.isCreative() || inAuthorizedHome) return true;
        return canBiome(modsOf(player), false);
    }

    public static boolean canBiome(@Nullable Collection<InstalledModification> mods, boolean inAuthorizedHome) {
        return inAuthorizedHome || hasActiveTag(mods, BIOME_TAG);
    }

    public static boolean canProject(@Nullable Player player, boolean inAuthorizedHome) {
        if (player == null) return false;
        if (player.isCreative() || inAuthorizedHome) return true;
        return hasActivePath(modsOf(player), ECHO_CARTOGRAPHY_EYE)
                || canBridge(player, false)
                || canPlatform(player, false)
                || canBiome(player, false);
    }

    public static int biomeSpan(@Nullable Player player, boolean inAuthorizedHome) {
        if (player == null) return 16;
        if (player.isCreative() || inAuthorizedHome) return 32;
        return biomeSpan(modsOf(player), false);
    }

    public static int biomeSpan(@Nullable Collection<InstalledModification> mods, boolean inAuthorizedHome) {
        if (inAuthorizedHome) return 32;
        if (mods == null || mods.isEmpty()) return 16;
        int biomeOrgans = 0;
        for (InstalledModification mod : mods) {
            if (mod == null || !mod.isActive()) continue;
            String path = mod.getTemplateId().getPath();
            if ("arcane_manifold_lattice".equals(path)) {
                return 32;
            }
            if ("aether_phase_engine".equals(path) && mod.getLevel() >= 3) {
                return 32;
            }
            if (TemplateMetadataLookup.tagsOf(mod.getTemplateId()).contains(BIOME_TAG)) {
                biomeOrgans++;
                if (mod.isAssimilated() || biomeOrgans >= 2) {
                    return 32;
                }
            }
        }
        return 16;
    }

    private static boolean hasResonantOmniBreaker(Player player) {
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty() || !EquipmentGraft.isToolItem(held)) return false;
        return EquipmentGraft.readAxioms(held).contains(EquipmentAxiom.OMNI_BREAKER)
                && EquipmentAxiom.isAuthorizedByBody(player, EquipmentAxiom.OMNI_BREAKER);
    }

    private static Collection<InstalledModification> modsOf(Player player) {
        return player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getAllModifications();
    }

    private static boolean hasActiveTag(@Nullable Collection<InstalledModification> mods, String tag) {
        if (mods == null || mods.isEmpty()) return false;
        for (InstalledModification mod : mods) {
            if (mod == null || !mod.isActive()) continue;
            if (TemplateMetadataLookup.tagsOf(mod.getTemplateId()).contains(tag)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasActivePath(@Nullable Collection<InstalledModification> mods, String path) {
        if (mods == null || mods.isEmpty()) return false;
        for (InstalledModification mod : mods) {
            if (mod != null && mod.isActive() && path.equals(mod.getTemplateId().getPath())) {
                return true;
            }
        }
        return false;
    }
}
