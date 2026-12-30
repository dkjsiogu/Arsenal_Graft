package com.arsenalgraft.equipment;

import com.arsenalgraft.api.GraftTier;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.WillSovereignty;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.rift.conquest.MaterialPayment;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Collection;

/**
 * 六大随心「意志词条（Will Axiom）」：可铭刻于已嫁接的武器/工具/护盾之上，
 * 槽位随 {@link WillSovereignty.WillTier} 开放（I→1, II→2, III+→3）。
 *
 * <p>III 阶及以上零成本自由切换；低于 III 阶时，持有基础芯片或已安装对应流派器官即可免费铭刻。</p>
 */
public enum EquipmentAxiom {
    OMNI_BREAKER("omni_breaker", 1, 0xFF7BE8B0),
    ETERNAL_EDGE("eternal_edge", 2, 0xFFB8F8FF),
    CRESCENT_WAVE("crescent_wave", 1, 0xFFFFE066),
    CRIMSON_SIPHON("crimson_siphon", 1, 0xFFFF4858),
    VOID_GRAVITY("void_gravity", 1, 0xFFC28AFF),
    SHATTER_IMPACT("shatter_impact", 1, 0xFFFFAE38);

    public static final int MAX_SLOTS = 3;

    private final String id;
    private final int minWillTier;
    private final int colorRgb;

    EquipmentAxiom(String id, int minWillTier, int colorRgb) {
        this.id = id;
        this.minWillTier = minWillTier;
        this.colorRgb = colorRgb;
    }

    public String id() { return id; }
    public int minWillTier() { return minWillTier; }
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
                                      int currentCount, boolean alreadyPresent) {
        if (alreadyPresent) return true;
        if (player.isCreative()) return currentCount < MAX_SLOTS;
        WillSovereignty.WillTier tier = WillSovereignty.of(player).tier();
        if (currentCount >= tier.axiomSlots()) return false;
        if (tier.rank() >= 3) return true;
        if (tier.rank() < axiom.minWillTier) return false;
        if (axiom == ETERNAL_EDGE || axiom == OMNI_BREAKER) {
            return true;
        }
        Collection<InstalledModification> mods =
                player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getAllModifications();
        if (tier.rank() >= 2 || hasMatchingOrgan(mods, axiom)) {
            return true;
        }
        return hasBasicChip(player);
    }

    public static boolean hasMatchingOrgan(@Nullable Collection<InstalledModification> mods,
                                           @Nonnull EquipmentAxiom axiom) {
        if (mods == null || mods.isEmpty()) return false;
        for (InstalledModification mod : mods) {
            if (!mod.isActive()) continue;
            ModificationTemplate template = mod.getTemplate();
            if (template == null) continue;
            String path = mod.getTemplateId().getPath();
            BodyRoute route = template.getBodyProfile().route();
            var tags = template.getTags();
            boolean match = switch (axiom) {
                case OMNI_BREAKER, ETERNAL_EDGE -> true;
                case CRESCENT_WAVE -> route == BodyRoute.MECHANICAL || tags.contains("melee") || tags.contains("weapon");
                case CRIMSON_SIPHON -> route == BodyRoute.FLESH || "counter_clot_needle".equals(path);
                case VOID_GRAVITY -> route == BodyRoute.MAGIC || "counter_wing_shear".equals(path)
                        || "counter_arcane_dampener".equals(path);
                case SHATTER_IMPACT -> route == BodyRoute.MECHANICAL || "counter_shatter_clamp".equals(path);
            };
            if (match) return true;
        }
        return false;
    }

    private static boolean hasBasicChip(Player player) {
        return MaterialPayment.prepare(player, java.util.List.of(), GraftTier.BASIC, 1) != null;
    }
}
