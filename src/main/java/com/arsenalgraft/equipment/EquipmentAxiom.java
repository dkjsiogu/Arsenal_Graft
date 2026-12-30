package com.arsenalgraft.equipment;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.TemplateMetadataLookup;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.rift.conquest.WorldPartBenefits;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Collection;
import java.util.Set;

/**
 * 六大装备共鸣词条：槽位严格等于装备自身嫁接等级（Lv1→1、Lv2→2、Lv3+→3），
 * 铭刻与运行时触发 100% 由玩家当前真实激活的身体器官或世界献祭部件授权。
 */
public enum EquipmentAxiom {
    OMNI_BREAKER("omni_breaker", 1, 0xFF7BE8B0),
    ETERNAL_EDGE("eternal_edge", 2, 0xFFB8F8FF),
    CRESCENT_WAVE("crescent_wave", 1, 0xFFFFE066),
    CRIMSON_SIPHON("crimson_siphon", 1, 0xFFFF4858),
    VOID_GRAVITY("void_gravity", 1, 0xFFC28AFF),
    SHATTER_IMPACT("shatter_impact", 1, 0xFFFFAE38);

    public static final int MAX_SLOTS = 3;

    private static final Set<String> OMNI_BREAKER_ORGANS = Set.of(
            "reinforced_arm", "mechanical_arm", "hydraulic_pulverizer",
            "high_density_musculature", "arcane_extractor", "mountain_compress",
            "mountain_deploy", "devouring_gullet", "earth_vein_drill_spine"
    );

    private static final Set<String> ETERNAL_EDGE_CORES = Set.of(
            "bulwark_core", "aether_phase_engine", "pressure_forge",
            "regeneration_module", "bastion_resonator", "blood_bastion"
    );

    private static final Set<String> CRESCENT_WAVE_ORGANS = Set.of(
            "reinforced_arm", "mechanical_arm", "heterograft_combat",
            "heterograft_six_arms", "high_density_musculature",
            "kinetic_momentum_matrix", "kinetic_overdrive", "kinetic_resonator",
            "mana_thirst"
    );

    private static final Set<String> CRIMSON_SIPHON_ORGANS = Set.of(
            "counter_clot_needle", "blood_pump_heart"
    );

    private static final Set<String> VOID_GRAVITY_ORGANS = Set.of(
            "counter_wing_shear", "gravitic_lattice", "counter_arcane_dampener"
    );

    private static final Set<String> SHATTER_IMPACT_ORGANS = Set.of(
            "counter_shatter_clamp", "shatter_pulse", "hydraulic_pulverizer", "bulwark_core"
    );

    private final String id;
    private final int minEquipLevel;
    private final int colorRgb;

    EquipmentAxiom(String id, int minEquipLevel, int colorRgb) {
        this.id = id;
        this.minEquipLevel = minEquipLevel;
        this.colorRgb = colorRgb;
    }

    public String id() { return id; }
    public int minEquipLevel() { return minEquipLevel; }
    public int colorRgb() { return colorRgb; }

    public String translationKey() {
        return switch (this) {
            case OMNI_BREAKER -> "gui.arsenalgraft.axiom.omni_breaker";
            case ETERNAL_EDGE -> "gui.arsenalgraft.axiom.eternal_edge";
            case CRESCENT_WAVE -> "gui.arsenalgraft.axiom.crescent_wave";
            case CRIMSON_SIPHON -> "gui.arsenalgraft.axiom.crimson_siphon";
            case VOID_GRAVITY -> "gui.arsenalgraft.axiom.void_gravity";
            case SHATTER_IMPACT -> "gui.arsenalgraft.axiom.shatter_impact";
        };
    }

    public String shortKey() {
        return switch (this) {
            case OMNI_BREAKER -> "gui.arsenalgraft.axiom.short.omni_breaker";
            case ETERNAL_EDGE -> "gui.arsenalgraft.axiom.short.eternal_edge";
            case CRESCENT_WAVE -> "gui.arsenalgraft.axiom.short.crescent_wave";
            case CRIMSON_SIPHON -> "gui.arsenalgraft.axiom.short.crimson_siphon";
            case VOID_GRAVITY -> "gui.arsenalgraft.axiom.short.void_gravity";
            case SHATTER_IMPACT -> "gui.arsenalgraft.axiom.short.shatter_impact";
        };
    }

    public String descKey() {
        return switch (this) {
            case OMNI_BREAKER -> "gui.arsenalgraft.axiom.desc.omni_breaker";
            case ETERNAL_EDGE -> "gui.arsenalgraft.axiom.desc.eternal_edge";
            case CRESCENT_WAVE -> "gui.arsenalgraft.axiom.desc.crescent_wave";
            case CRIMSON_SIPHON -> "gui.arsenalgraft.axiom.desc.crimson_siphon";
            case VOID_GRAVITY -> "gui.arsenalgraft.axiom.desc.void_gravity";
            case SHATTER_IMPACT -> "gui.arsenalgraft.axiom.desc.shatter_impact";
        };
    }

    public String requirementKey() {
        return switch (this) {
            case OMNI_BREAKER -> "gui.arsenalgraft.axiom.req.omni_breaker";
            case ETERNAL_EDGE -> "gui.arsenalgraft.axiom.req.eternal_edge";
            case CRESCENT_WAVE -> "gui.arsenalgraft.axiom.req.crescent_wave";
            case CRIMSON_SIPHON -> "gui.arsenalgraft.axiom.req.crimson_siphon";
            case VOID_GRAVITY -> "gui.arsenalgraft.axiom.req.void_gravity";
            case SHATTER_IMPACT -> "gui.arsenalgraft.axiom.req.shatter_impact";
        };
    }

    @Nullable
    public static EquipmentAxiom byId(@Nullable String raw) {
        if (raw == null || raw.isEmpty()) return null;
        for (EquipmentAxiom axiom : values()) {
            if (axiom.id.equals(raw)) return axiom;
        }
        return null;
    }

    /** 校验该玩家是否满足铭刻或卸载此词条的资格（卸载始终免费且无条件放行）。 */
    public static boolean canInscribe(@Nonnull Player player, @Nonnull EquipmentAxiom axiom,
                                      int equipLevel, int currentCount, boolean alreadyPresent) {
        if (alreadyPresent) return true;
        int maxSlots = EquipmentGraft.maxAxiomSlots(equipLevel);
        if (currentCount >= maxSlots || equipLevel < axiom.minEquipLevel) return false;
        if (player.isCreative()) return true;
        return isAuthorizedByBody(player, axiom);
    }

    /** 实时校验玩家当前是否仍激活与词条共鸣的真实器官（创造模式放行）。 */
    public static boolean isAuthorizedByBody(@Nullable Player player, @Nonnull EquipmentAxiom axiom) {
        if (player == null) return false;
        if (player.isCreative()) return true;
        Collection<InstalledModification> mods =
                player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getAllModifications();
        return hasMatchingOrgan(mods, axiom);
    }

    public static boolean hasMatchingOrgan(@Nullable Collection<InstalledModification> mods,
                                           @Nonnull EquipmentAxiom axiom) {
        if (mods == null || mods.isEmpty()) return false;
        if (axiom == ETERNAL_EDGE && WorldPartBenefits.active(mods, "diamond_vein")) {
            return true;
        }
        for (InstalledModification mod : mods) {
            if (mod == null || !mod.isActive()) continue;
            if (axiom == ETERNAL_EDGE && mod.isAssimilated()) {
                return true;
            }
            String path = mod.getTemplateId().getPath();
            var tags = TemplateMetadataLookup.tagsOf(mod.getTemplateId());
            BodyRoute route = TemplateMetadataLookup.routeOf(mod.getTemplateId());
            boolean match = switch (axiom) {
                case OMNI_BREAKER -> OMNI_BREAKER_ORGANS.contains(path)
                        || tags.contains("worldshaper_bridge")
                        || tags.contains("worldshaper_platform");
                case ETERNAL_EDGE -> ETERNAL_EDGE_CORES.contains(path) || tags.contains("vitality");
                case CRESCENT_WAVE -> CRESCENT_WAVE_ORGANS.contains(path) || tags.contains("melee");
                case CRIMSON_SIPHON -> route == BodyRoute.FLESH || CRIMSON_SIPHON_ORGANS.contains(path);
                case VOID_GRAVITY -> route == BodyRoute.MAGIC || VOID_GRAVITY_ORGANS.contains(path);
                case SHATTER_IMPACT -> route == BodyRoute.MECHANICAL || SHATTER_IMPACT_ORGANS.contains(path);
            };
            if (match) return true;
        }
        return false;
    }
}
