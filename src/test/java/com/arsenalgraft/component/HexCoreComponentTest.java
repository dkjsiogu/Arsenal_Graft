package com.arsenalgraft.component;

import com.arsenalgraft.api.CastingConduit;
import com.arsenalgraft.component.IModificationComponent;
import com.arsenalgraft.component.impl.HexCoreComponent;
import com.arsenalgraft.integration.spell.SpellOvercastHelper;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HexCoreComponentTest {

    @Test
    void conduitIdsAreUniqueEvenWhenCreatedInABurst() {
        Set<String> ids = new HashSet<>();

        for (int i = 0; i < 256; i++) {
            HexCoreComponent component = new HexCoreComponent(CastingConduit.ConduitLocation.HAND, 1);
            assertTrue(component.getConduitId().startsWith("hand_"));
            assertTrue(ids.add(component.getConduitId()), "duplicate conduit id: " + component.getConduitId());
        }
    }

    @Test
    void conduitIdSurvivesNbtRoundTrip() {
        HexCoreComponent original = new HexCoreComponent(CastingConduit.ConduitLocation.EYE, 2);
        CompoundTag tag = original.serializeNBT(null);

        HexCoreComponent restored = new HexCoreComponent();
        restored.deserializeNBT(null, tag);

        assertEquals(original.getConduitId(), restored.getConduitId());
    }

    @Test
    void nbtLoadClampsConcurrentCasts() {
        HexCoreComponent original = new HexCoreComponent(CastingConduit.ConduitLocation.HAND, 1);
        CompoundTag tag = original.serializeNBT(null);
        tag.putInt("MaxConcurrentCasts", 999);
        tag.putFloat("CooldownModifier", 99.0f);
        tag.putFloat("ChantingSpeedModifier", 99.0f);
        tag.putFloat("ManaModifier", 99.0f);
        tag.putInt("SpellLevelBonus", 99);

        HexCoreComponent restored = new HexCoreComponent();
        restored.deserializeNBT(null, tag);

        assertEquals(10, restored.getMaxConcurrentCasts());
        assertEquals(2.0f, restored.getCooldownModifier(), 0.0001f);
        assertEquals(3.0f, restored.getChantingSpeedModifier(), 0.0001f);
        assertEquals(2.0f, restored.getManaModifier(), 0.0001f);
        assertEquals(5, restored.getSpellLevelBonus());
    }

    @Test
    void echoChamberAddsOneOvercastLevelAndCopiesIt() {
        HexCoreComponent echo = HexCoreComponent.createEchoChamber();

        assertEquals(CastingConduit.ConduitLocation.MOUTH, echo.getLocation());
        assertEquals(1, echo.getSpellLevelBonus());

        IModificationComponent copied = echo.copy();
        HexCoreComponent copy = assertInstanceOf(HexCoreComponent.class, copied);
        assertEquals(1, copy.getSpellLevelBonus());
    }

    @Test
    void overcastHelperSumsDirectAndPlayerConduitsWithoutDoubleCounting() {
        HexCoreComponent direct = new HexCoreComponent(CastingConduit.ConduitLocation.HAND, 1)
                .setSpellLevelBonus(1);
        HexCoreComponent echo = HexCoreComponent.createEchoChamber();

        var directOnly = SpellOvercastHelper.fromConduits(2, direct, List.of(direct));
        assertEquals(2, directOnly.baseLevel());
        assertEquals(1, directOnly.bonus());
        assertEquals(3, directOnly.finalLevel());

        var combined = SpellOvercastHelper.fromConduits(2, direct, List.of(direct, echo));
        assertEquals(2, combined.bonus());
        assertEquals(4, combined.finalLevel());
    }
}
