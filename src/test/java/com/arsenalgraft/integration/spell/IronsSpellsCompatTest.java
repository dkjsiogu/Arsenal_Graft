package com.arsenalgraft.integration.spell;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IronsSpellsCompatTest {

    @Test
    void unknownCooldownDoesNotBlockManaBasedCheck() {
        IronsSpellsCompat compat = new IronsSpellsCompat();

        assertFalse(compat.isOnCooldown(null,
                ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "test_spell")));
    }

    @Test
    void manaBarOnlyMovesFromUntouchedDefaultPlacement() {
        assertTrue(IronsManaBarCompat.shouldRelocate("Hunger", 0, 0, 0, 0, "Contextual"),
                "默认 Hunger 会把法力条压在自绘饥饿段上，应让位");
        assertTrue(IronsManaBarCompat.shouldRelocate("Hunger", 0, 0, 0, 0, "Always"),
                "Always 显示同样会压住饥饿段");
        assertFalse(IronsManaBarCompat.shouldRelocate("TopLeft", 0, 0, 0, 0, "Contextual"),
                "玩家已经挪开，不要覆盖");
        assertFalse(IronsManaBarCompat.shouldRelocate("Hunger", 0, -11, 0, 0, "Contextual"),
                "玩家调过纵向偏移，视为有意摆放");
        assertFalse(IronsManaBarCompat.shouldRelocate("Hunger", 0, 0, 0, 0, "Never"),
                "玩家关掉法力条时没有可让的东西");
    }
}
