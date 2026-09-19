package com.arsenalgraft.component;

import com.arsenalgraft.component.impl.VoidAspectComponent;
import com.arsenalgraft.component.impl.ArcaneArtComponent;
import com.google.gson.JsonParser;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VoidAspectComponentTest {

    @Test
    void conduitIdsAreUnique() {
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < 128; i++) {
            VoidAspectComponent component = new VoidAspectComponent();
            assertTrue(component.getConduitId().startsWith("void_aspect_"));
            assertTrue(ids.add(component.getConduitId()));
        }
    }

    @Test
    void nbtRoundTripKeepsSelectionAndModifiers() {
        VoidAspectComponent original = new VoidAspectComponent()
                .setMaxConcurrentCasts(2)
                .setCooldownModifier(0.8f)
                .setManaModifier(0.75f);
        original.setActiveSpellIndex(3);
        original.setSpellIndexForSlot(2, 5);

        CompoundTag tag = original.serializeNBT(null);
        VoidAspectComponent restored = new VoidAspectComponent();
        restored.deserializeNBT(null, tag);

        assertEquals(original.getConduitId(), restored.getConduitId());
        assertEquals(2, restored.getMaxConcurrentCasts());
        assertEquals(0.8f, restored.getCooldownModifier(), 0.0001f);
        assertEquals(0.75f, restored.getManaModifier(), 0.0001f);
        assertEquals(5, restored.getActiveSpellIndex());
        assertEquals(5, restored.getSpellIndexForSlot(2));
        assertEquals(0, restored.getSpellIndexForSlot(1));

        for (var kind : ArcaneArtComponent.Kind.values()) {
            var art = new ArcaneArtComponent();
            art.deserializeFromJson(JsonParser.parseString("{\"kind\":\"" + kind.name()
                    + "\",\"damage\":80,\"mana\":45,\"recovery\":100}").getAsJsonObject());
            art.spend(47);
            var resumed = new ArcaneArtComponent();
            resumed.deserializeNBT(null, art.serializeNBT(null));
            assertEquals(kind, resumed.kind());
            assertEquals(47, resumed.cooldown());
            assertEquals(80, resumed.damage());
            assertEquals(45, resumed.mana());
            var manufactured = (ArcaneArtComponent) art.copy();
            assertEquals(0, manufactured.cooldown());
            assertEquals(100, manufactured.recovery());
            assertTrue(manufactured.ready());
            resumed.syncCooldown(-10);
            assertTrue(resumed.ready());
        }
    }

    @Test
    void nbtLoadClampsConcurrentCasts() {
        CompoundTag tag = new VoidAspectComponent().serializeNBT(null);
        tag.putInt("MaxConcurrentCasts", 999);
        tag.putFloat("CooldownModifier", 99.0f);
        tag.putFloat("ManaModifier", 99.0f);

        VoidAspectComponent restored = new VoidAspectComponent();
        restored.deserializeNBT(null, tag);

        assertEquals(3, restored.getMaxConcurrentCasts());
        assertEquals(2.0f, restored.getCooldownModifier(), 0.0001f);
        assertEquals(2.0f, restored.getManaModifier(), 0.0001f);
    }

    @Test
    void oldSaveMigratesActiveSpellIndexToFirstActualBookSlot() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("MaxConcurrentCasts", 3);
        tag.putInt("ActiveBookIndex", 1);
        tag.putInt("ActiveSpellIndex", 2);

        VoidAspectComponent restored = new VoidAspectComponent();
        restored.deserializeNBT(null, tag);

        assertEquals(2, restored.getSpellIndexForSlot(0));
        assertEquals(0, restored.getSpellIndexForSlot(1));
    }

    @Test
    void copyKeepsSelectionState() {
        VoidAspectComponent original = new VoidAspectComponent();
        original.setActiveBookIndex(2);
        original.setActiveSpellIndex(4);
        original.setSpellIndexForSlot(2, 6);

        VoidAspectComponent copy = (VoidAspectComponent) original.copy();

        assertEquals(2, copy.getActiveBookIndex());
        assertEquals(6, copy.getActiveSpellIndex());
        assertEquals(6, copy.getSpellIndexForSlot(2));
    }
}
