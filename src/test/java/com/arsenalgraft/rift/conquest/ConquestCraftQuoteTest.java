package com.arsenalgraft.rift.conquest;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ConquestCraftQuoteTest {
    @Test void fuelIsChargedPerEightAndCanMixWithCharcoal() {
        var recipe = ConquestCrafting.recipe(ResourceLocation.withDefaultNamespace("iron_ingot_from_smelting_raw_iron"));
        var stock = Map.of("raw_iron", 20L, "coal", 1L, "charcoal", 1L);
        for (int i : new int[]{1, 8, 9, 16, 17}) {
            var quote = recipe.quote(i, id -> stock.getOrDefault(id.getPath(), 0L));
            assertTrue(quote.lines().getLast().fuel());
            assertEquals((i + 7) / 8, quote.lines().getLast().required());
            assertEquals(i <= 16, quote.affordable());
        }
    }

    @Test void sharedIngredientsDoNotCountTheSamePieceTwice() {
        var id = ResourceLocation.withDefaultNamespace("iron_ingot");
        var ingredient = new ConquestCrafting.Ingredient(List.of(id), 1);
        var recipe = new ConquestCrafting.Recipe(id, id, 1, List.of(ingredient, ingredient), false);
        var quote = recipe.quote(2, ignored -> 3);
        assertFalse(quote.affordable());
        assertEquals(1, quote.lines().getLast().allocated());
        assertEquals(3L, quote.costs().get(id));
        assertThrows(IllegalArgumentException.class, () -> recipe.quote(0, ignored -> 999));
    }
}
