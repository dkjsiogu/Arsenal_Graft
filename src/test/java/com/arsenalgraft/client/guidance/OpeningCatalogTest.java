package com.arsenalgraft.client.guidance;

import com.arsenalgraft.api.TemplateSummary;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.progression.OpeningJourney;
import com.arsenalgraft.rift.conquest.ConquestCrafting;
import com.arsenalgraft.support.TemplateTestSupport;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class OpeningCatalogTest {
    private static TemplateSummary summary(String path) {
        return TemplateSummary.from(TemplateTestSupport.loadTemplate(path));
    }

    @Test void startingChoicesDoNotCompeteWithPrototypeOrFirstReward() {
        var arm = summary("reinforced_arm");
        assertTrue(OpeningCatalog.included(arm, null));
        assertFalse(OpeningCatalog.included(arm, OpeningJourney.Offer.PROTOTYPE));
        assertFalse(OpeningCatalog.included(summary("cataclysm_conduit"), null));
        assertTrue(OpeningCatalog.included(summary("mechanical_arm"), OpeningJourney.Offer.PROTOTYPE));
        assertFalse(OpeningCatalog.included(summary("arcane_incarnation"), OpeningJourney.Offer.REINVEST));
        assertFalse(OpeningCatalog.included(summary("aether_phase_engine"), OpeningJourney.Offer.PROTOTYPE));
    }

    @Test void choiceWarnsOfMissingSourcesButNeverLocksOtherwiseValidCombinations() {
        var field = summary("aether_phase_time_field");
        assertEquals(BodySignal.AETHER_POWER, OpeningCatalog.missingSupport(field, Set.of()));
        assertEquals(BodySignal.CAPACITOR_CHARGE, OpeningCatalog.missingSupport(field, Set.of(BodySignal.AETHER_POWER)));
        assertNull(OpeningCatalog.missingSupport(field, Set.of(BodySignal.CAPACITOR_CHARGE, BodySignal.AETHER_POWER)));
        assertEquals(BodySignal.STEAM_CHARGE, OpeningCatalog.missingSupport(summary("shoulder_missile_pod"), Set.of()));
        assertNull(OpeningCatalog.missingSupport(summary("mechanical_arm"), Set.of()));
        assertNull(OpeningCatalog.missingSupport(summary("ironhide_plating"), Set.of()));
    }

    @Test void equallyAffordableCatalogShowsDifferentRoutesBeforeRepeats() {
        var choices = new ArrayList<OpeningCatalog.Choice>();
        for (String key : List.of("cataclysm_conduit", "gravitic_lattice", "adaptive_epidermis",
                "reinforced_arm", "mechanical_arm", "wing_membrane_scapula", "speed_boost")) {
            choices.add(new OpeningCatalog.Choice(summary(key), null, List.of(), "", null, false));
        }
        var list = OpeningCatalog.arrange(choices);
        assertEquals(4, list.stream().limit(4).map(row -> row.template().bodyProfile().route()).distinct().count());
        assertEquals(7, list.size());
    }

    @Test void tablePadsAcceptMixedOrdinaryMaterialsInTheStorageRecipeToo() {
        var recipe = ConquestCrafting.recipe(ResourceLocation.parse("arsenalgraft:clinical_surgical_table"));
        var padding = recipe.ingredients().stream().filter(ingredient -> ingredient.count() == 2).findFirst().orElseThrow();
        for (var key : List.of("white_wool", "blue_wool", "paper", "leather")) {
            assertTrue(padding.options().contains(ResourceLocation.withDefaultNamespace(key)));
        }
        var stock = java.util.Map.of("iron_ingot", 4L, "graft", 1L, "copper_ingot", 1L, "leather", 1L, "red_wool", 1L);
        var paid = recipe.quote(1, id -> stock.getOrDefault(id.getPath(), 0L));
        assertTrue(paid.affordable());
        assertEquals(5, paid.costs().size());
        var shortfall = recipe.quote(2, id -> stock.getOrDefault(id.getPath(), 0L));
        assertFalse(shortfall.affordable());
        assertEquals(4, shortfall.lines().stream().filter(line -> !line.enough()).count());
    }

    @Test void sampleOptionsAndVictoryRewardsUseTheSameLimitsAsTheServer() {
        var roles = java.util.EnumSet.noneOf(com.arsenalgraft.body.BodyOrganRole.class);
        for (var template : TemplateTestSupport.loadAllTemplates()) {
            var summary = TemplateSummary.from(template);
            for (var offer : OpeningJourney.Offer.values()) {
                assertEquals(OpeningJourney.accepts(offer, template.getId(), template.getBodyProfile()),
                        OpeningCatalog.included(summary, offer), template.getId().toString());
            }
            if (OpeningCatalog.included(summary, OpeningJourney.Offer.SUPPORT)) roles.add(summary.bodyProfile().role());
        }
        assertFalse(roles.contains(com.arsenalgraft.body.BodyOrganRole.ACTUATOR));
        assertTrue(roles.contains(com.arsenalgraft.body.BodyOrganRole.CONVERTER));
        assertTrue(roles.contains(com.arsenalgraft.body.BodyOrganRole.SENSOR));
        assertTrue(OpeningCatalog.included(summary("mountain_compress"), OpeningJourney.Offer.S2));
        assertFalse(OpeningCatalog.included(summary("arcane_incarnation"), OpeningJourney.Offer.S2));
        assertFalse(OpeningCatalog.included(summary("aether_phase_engine"), OpeningJourney.Offer.S2));
    }

    @Test void supportAndReinvestAcceptEarlyOrgansWhilePrototypeAndS2StayMidOnly() {
        for (String id : List.of("ironhide_plating", "counter_shatter_clamp",
                "counter_clot_needle", "counter_arcane_dampener")) {
            var early = summary(id);
            assertTrue(OpeningCatalog.included(early, OpeningJourney.Offer.SUPPORT), id + " -> SUPPORT");
            assertTrue(OpeningCatalog.included(early, OpeningJourney.Offer.REINVEST), id + " -> REINVEST");
            assertFalse(OpeningCatalog.included(early, OpeningJourney.Offer.PROTOTYPE), id + " -> PROTOTYPE");
            assertFalse(OpeningCatalog.included(early, OpeningJourney.Offer.S2), id + " -> S2");
        }
    }
}
