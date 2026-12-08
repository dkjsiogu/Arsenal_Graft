package com.arsenalgraft.integration.spell;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IronsSpellsCompatTest {

    @Test
    void manaModifierUsesTheCurrentEventCostIncludingZero() throws ReflectiveOperationException {
        class CastEvent {
            int manaCost = 76;
            public int getManaCost() { return manaCost; }
            public void setManaCost(int cost) { manaCost = cost; }
        }
        CastEvent cast = new CastEvent();
        IronsSpellApi.scaleManaCost(cast, 0.75f);
        assertEquals(57, cast.getManaCost());
        cast.setManaCost(0);
        IronsSpellApi.scaleManaCost(cast, 0.5f);
        assertEquals(0, cast.getManaCost());
    }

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
