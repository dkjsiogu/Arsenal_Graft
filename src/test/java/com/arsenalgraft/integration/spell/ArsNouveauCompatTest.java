package com.arsenalgraft.integration.spell;

import com.arsenalgraft.support.McBootstrap;
import net.minecraft.world.InteractionResult;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArsNouveauCompatTest {

    @BeforeAll
    static void bootstrapMinecraft() {
        McBootstrap.ensureBootstrap();
    }

    @Test
    void unknownCooldownDoesNotBlockManaBasedCheck() {
        ArsNouveauCompat compat = new ArsNouveauCompat();

        assertFalse(compat.isOnCooldown(null,
                ResourceLocation.fromNamespaceAndPath("ars_nouveau", "test_spell")));
    }

    @Test
    void unknownCastResultFailsClosed() {
        assertFalse(ArsNouveauCompat.isSuccessfulCastResult(new Object()));
    }

    @Test
    void wrappedCastResultUsesUnwrappedValue() {
        assertTrue(ArsNouveauCompat.isSuccessfulCastResult(new CastResult(Boolean.TRUE)));
        assertFalse(ArsNouveauCompat.isSuccessfulCastResult(new CastResult(new Object())));
        assertFalse(ArsNouveauCompat.isSuccessfulCastResult(new CastResult(null)));
    }

    @Test
    void booleanCastResultsKeepFailureSemantic() {
        assertTrue(ArsNouveauCompat.isSuccessfulCastResult(Boolean.TRUE));
        assertFalse(ArsNouveauCompat.isSuccessfulCastResult(Boolean.FALSE));
        assertFalse(ArsNouveauCompat.isSuccessfulCastResult(new CastResult(Boolean.FALSE)));
    }

    @Test
    void interactionResultHolderUsesInteractionResultSemantic() {
        assertTrue(ArsNouveauCompat.isSuccessfulCastResult(InteractionResultHolder.consume(ItemStack.EMPTY)));
        assertFalse(ArsNouveauCompat.isSuccessfulCastResult(InteractionResultHolder.pass(ItemStack.EMPTY)));
        assertFalse(ArsNouveauCompat.isSuccessfulCastResult(InteractionResultHolder.fail(ItemStack.EMPTY)));
    }

    @Test
    void directInteractionResultUsesInteractionResultSemantic() {
        assertTrue(ArsNouveauCompat.isSuccessfulCastResult(InteractionResult.SUCCESS));
        assertFalse(ArsNouveauCompat.isSuccessfulCastResult(InteractionResult.PASS));
        assertFalse(ArsNouveauCompat.isSuccessfulCastResult(InteractionResult.FAIL));
    }

    @Test
    void readsCooldownAndManaFromSpellMethods() {
        SpellNumbers spell = new SpellNumbers();

        assertEquals(42, ArsNouveauCompat.readSpellCooldown(spell, 20));
        assertEquals(17, ArsNouveauCompat.readSpellManaCost(spell, 10));
    }

    @Test
    void readsLevelBasedManaCostWhenAvailable() {
        assertEquals(9, ArsNouveauCompat.readSpellManaCost(new LevelBasedManaSpell(), 10));
    }

    @Test
    void usesFallbackWhenSpellNumbersAreUnavailable() {
        Object spell = new Object();

        assertEquals(20, ArsNouveauCompat.readSpellCooldown(spell, 20));
        assertEquals(10, ArsNouveauCompat.readSpellManaCost(spell, 10));
        assertEquals(20, ArsNouveauCompat.readSpellCooldown(null, 20));
        assertEquals(10, ArsNouveauCompat.readSpellManaCost(null, 10));
    }

    @Test
    void spellIdMatchFailsClosedWhenIdCannotBeRead() {
        ArsNouveauCompat compat = new ArsNouveauCompat();

        assertFalse(compat.matchesRequestedSpell(new Object(),
                ResourceLocation.fromNamespaceAndPath("ars_nouveau", "test_spell")));
    }

    @Test
    void currentSpellIdAllowsExistingArsRecipeWithoutWholeSpellId() {
        ArsNouveauCompat compat = new ArsNouveauCompat();

        assertTrue(compat.matchesRequestedSpell(new Object(),
                ResourceLocation.fromNamespaceAndPath("ars_nouveau", "current")));
    }

    @Test
    void spellRecipeCanMatchRequestedGlyphId() {
        ArsNouveauCompat compat = new ArsNouveauCompat();
        ResourceLocation glyphId = ResourceLocation.fromNamespaceAndPath("ars_nouveau", "glyph_projectile");

        assertTrue(compat.spellContainsPart(new SerializedRecipeSpell(List.of(glyphId)), glyphId));
    }

    @Test
    void spellRecipeRejectsMissingGlyphId() {
        ArsNouveauCompat compat = new ArsNouveauCompat();
        ResourceLocation glyphId = ResourceLocation.fromNamespaceAndPath("ars_nouveau", "glyph_projectile");
        ResourceLocation otherId = ResourceLocation.fromNamespaceAndPath("ars_nouveau", "glyph_touch");

        assertFalse(compat.spellContainsPart(new SerializedRecipeSpell(List.of(glyphId)), otherId));
    }

    private record CastResult(Object result) {
        public Object getResult() {
            return result;
        }
    }

    private record SerializedRecipeSpell(List<ResourceLocation> recipe) {
        public List<ResourceLocation> serializeRecipe() {
            return recipe;
        }
    }

    private static final class SpellNumbers {
        public int getCooldown() {
            return 42;
        }

        public int getManaCost() {
            return 17;
        }
    }

    private static final class LevelBasedManaSpell {
        public int getManaCost(int level) {
            return level * 9;
        }
    }
}
