package com.arsenalgraft.integration.spell;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;

class IronsSpellsCompatTest {

    @Test
    void unknownCooldownDoesNotBlockManaBasedCheck() {
        IronsSpellsCompat compat = new IronsSpellsCompat();

        assertFalse(compat.isOnCooldown(null,
                ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "test_spell")));
    }
}
