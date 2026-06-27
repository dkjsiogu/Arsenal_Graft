package com.arsenalgraft.integration.spell;

import com.arsenalgraft.api.CastingConduit;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.component.IModificationComponent;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/** 聚合咒核等导管提供的 Iron's Spells 法术等级超限。 */
public final class SpellOvercastHelper {
    private static final int MAX_EFFECTIVE_LEVEL = 255;

    private SpellOvercastHelper() {
    }

    public record OvercastLevel(int baseLevel, int bonus, int finalLevel) {
    }

    @Nonnull
    public static OvercastLevel calculate(@Nonnull Player player,
                                          @Nullable CastingConduit directConduit,
                                          int baseLevel) {
        List<CastingConduit> playerConduits = new ArrayList<>();
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        for (InstalledModification modification : data.getAllModifications()) {
            if (!modification.isActive()) {
                continue;
            }
            for (IModificationComponent component : modification.getComponents().values()) {
                if (component.isActive() && component instanceof CastingConduit conduit) {
                    playerConduits.add(conduit);
                }
            }
        }
        return fromConduits(baseLevel, directConduit, playerConduits);
    }

    @Nonnull
    public static OvercastLevel fromConduits(int baseLevel,
                                             @Nullable CastingConduit directConduit,
                                             @Nonnull Iterable<? extends CastingConduit> playerConduits) {
        int safeBase = Math.max(1, baseLevel);
        int bonus = Math.max(0, directConduit != null ? directConduit.getSpellLevelBonus() : 0);
        for (CastingConduit conduit : playerConduits) {
            if (conduit == directConduit) {
                continue;
            }
            bonus += Math.max(0, conduit.getSpellLevelBonus());
        }
        int finalLevel = Math.max(1, Math.min(MAX_EFFECTIVE_LEVEL, safeBase + bonus));
        return new OvercastLevel(safeBase, finalLevel - safeBase, finalLevel);
    }
}
