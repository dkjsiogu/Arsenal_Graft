package com.arsenalgraft.rift.conquest;

import com.arsenalgraft.api.MaterialSources;
import com.arsenalgraft.api.TemplateRequirement;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.BodyStage;
import com.arsenalgraft.progression.OpeningJourney;
import com.arsenalgraft.support.TemplateTestSupport;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static com.arsenalgraft.progression.OpeningJourney.Discovery.*;
import static com.arsenalgraft.progression.OpeningJourney.Offer.*;
import static com.arsenalgraft.progression.OpeningJourney.OVERWORLD;
import static org.junit.jupiter.api.Assertions.*;

class OpeningJourneyTest {
    private static final UUID A = new UUID(10, 1), B = new UUID(10, 2);
    private static final ResourceLocation TEMPLATE = ResourceLocation.parse("pack:another_graft");

    @Test void everyPairWorksInEitherOrderAndGrindingOneDoesNot() {
        for (var a : OpeningJourney.Discovery.values()) {
            var progress = OpeningJourney.EMPTY.discover(a);
            assertSame(progress, progress.discover(a));
            assertFalse(progress.available(PROTOTYPE));
            for (var b : OpeningJourney.Discovery.values()) {
                if (a == b) continue;
                var ready = progress.discover(b);
                assertTrue(ready.available(PROTOTYPE));
                assertFalse(ready.available(REINVEST));
                assertEquals(ready, OpeningJourney.load(ready.save()));
                assertEquals(ready, OpeningJourney.EMPTY.discover(b).discover(a));
            }
        }
    }

    @Test void guideFollowsProgressWithoutAWeaponOrMandatoryPrototype() {
        var fresh = OpeningJourney.EMPTY;
        assertEquals(0, fresh.objective(false, false, false, false, false));
        assertEquals(1, fresh.objective(true, false, false, false, false));
        assertEquals(2, fresh.objective(false, true, false, false, false));
        var ready = fresh.discover(DIVE).discover(LAND);
        assertEquals(3, ready.objective(false, true, false, false, false));
        assertEquals(4, fresh.objective(false, true, true, false, false));
        assertEquals(5, fresh.objective(false, false, false, true, false));
        var won = ready.redeem(PROTOTYPE, TEMPLATE).victory();
        assertEquals(6, won.objective(true, true, true, true, false));
        assertEquals(-1, won.redeem(REINVEST, TEMPLATE).objective(false, false, false, false, false));
        assertEquals(-1, fresh.objective(false, false, false, false, true));
    }

    @Test void personalChoicesSurviveReloadAndFailedOrRepeatedOrders() {
        var ledger = new ConquestSavedData();
        AtomicInteger grants = new AtomicInteger();
        assertNull(ledger.redeemOpening(A, REINVEST, TEMPLATE, grants::incrementAndGet));
        assertTrue(ledger.discover(A, HARVEST));
        assertFalse(ledger.discover(A, HARVEST));
        assertTrue(ledger.discover(A, ORE));
        assertFalse(ledger.journey(B).available(PROTOTYPE));
        assertNull(ledger.redeemOpening(A, PROTOTYPE, TEMPLATE, () -> null));
        assertThrows(IllegalStateException.class, () -> ledger.redeemOpening(A, PROTOTYPE, TEMPLATE,
                () -> { throw new IllegalStateException(); }));
        assertTrue(ledger.journey(A).available(PROTOTYPE));
        assertEquals(1, ledger.redeemOpening(A, PROTOTYPE, TEMPLATE, grants::incrementAndGet));
        var resumed = ConquestSavedData.load(ledger.save(new CompoundTag(), null), null);
        assertNull(resumed.redeemOpening(A, PROTOTYPE, TEMPLATE, grants::incrementAndGet));
        assertFalse(resumed.victory(OVERWORLD, 2, List.of(A)));
        assertTrue(resumed.victory(ResourceLocation.withDefaultNamespace("the_nether"), 1, List.of(A)));
        assertFalse(resumed.journey(A).available(REINVEST));
        assertTrue(resumed.victory(OVERWORLD, 1, List.of(A)));
        assertTrue(resumed.journey(A).available(REINVEST));
        assertEquals(2, resumed.redeemOpening(A, REINVEST, TEMPLATE, () -> {
            assertNull(resumed.redeemOpening(A, REINVEST, TEMPLATE, grants::incrementAndGet));
            return grants.incrementAndGet();
        }));
        var replay = ConquestSavedData.load(resumed.save(new CompoundTag(), null), null);
        assertTrue(replay.victory(OVERWORLD, 1, List.of(A, B)));
        assertTrue(replay.journey(A).graduated());
        assertNull(replay.redeemOpening(A, REINVEST, TEMPLATE, grants::incrementAndGet));
        assertTrue(replay.journey(B).available(REINVEST));
        assertEquals(0, replay.account(B).count(ResourceLocation.withDefaultNamespace("iron_ingot")));
        assertEquals(2, grants.get());
    }

    @Test void secondVictoryOpensOneDifferentMidgameChoice() {
        var state = OpeningJourney.EMPTY.victory().s2Victory();
        assertTrue(state.available(S2));
        assertEquals(OpeningJourney.S2_COST, OpeningJourney.cost(S2, List.of()));
        var chosen = state.redeem(S2, TEMPLATE);
        assertTrue(chosen.s2Graduated());
        assertFalse(chosen.available(S2));
        assertEquals(-1, chosen.objective(false, true, true, true, false));
        var ledger = new ConquestSavedData();
        assertTrue(ledger.victory(OVERWORLD, 1, List.of(A)));
        assertTrue(ledger.victory(OVERWORLD, 2, List.of(A)));
        assertTrue(ledger.journey(A).available(S2));
    }

    @Test void migrationOnlyCreditsQualifiedStageOnePlayersOnce() {
        var data = new ConquestSavedData();
        data.victory(OVERWORLD, 1, List.of(A));
        var tag = data.save(new CompoundTag(), null);
        tag.remove(OpeningJourney.KEY);
        var migrated = ConquestSavedData.load(tag, null);
        assertTrue(migrated.journey(A).available(REINVEST));
        assertFalse(migrated.journey(B).won());
        migrated.redeemOpening(A, REINVEST, TEMPLATE, () -> true);
        assertFalse(ConquestSavedData.load(migrated.save(new CompoundTag(), null), null).journey(A).available(REINVEST));
        data.victory(OVERWORLD, 2, List.of(A));
        var upgraded = data.save(new CompoundTag(), null);
        upgraded.remove(OpeningJourney.KEY);
        assertFalse(ConquestSavedData.load(upgraded, null).journey(A).available(REINVEST));
    }

    @Test void fieldOfferUsesActualIngredientKindsAndPreservesTierGates() {
        var req = new TemplateRequirement(ResourceLocation.withDefaultNamespace("iron_ingot"), 48);
        var price = OpeningJourney.cost(PROTOTYPE, List.of(req, req));
        assertEquals(List.of(new TemplateRequirement(req.itemId(), 1)), price.materials());
        assertEquals(1, price.chips());
        assertTrue(OpeningJourney.eligible(TEMPLATE, BodyStage.MID));
        assertFalse(OpeningJourney.canPrototype(TEMPLATE, BodyStage.EARLY));
        assertFalse(OpeningJourney.eligible(TEMPLATE, BodyStage.LATE));
        assertFalse(OpeningJourney.eligible(TEMPLATE, BodyStage.ENDGAME));
        var routes = EnumSet.noneOf(BodyRoute.class);
        for (var t : TemplateTestSupport.loadAllTemplates()) {
            if (!OpeningJourney.eligible(t.getId(), t.getBodyProfile().stage())) continue;
            var cost = OpeningJourney.cost(PROTOTYPE, t.getRequirements());
            for (var material : cost.materials()) {
                assertEquals(1L, material.count());
                assertNotEquals(MaterialSources.GENERIC_KEY, MaterialSources.keyFor(material.itemId()), t.getId().toString());
            }
            if (t.getRequiredMods().isEmpty() && OpeningJourney.canPrototype(t.getId(), t.getBodyProfile().stage()))
                routes.add(t.getBodyProfile().route());
        }
        assertTrue(routes.containsAll(List.of(BodyRoute.MECHANICAL, BodyRoute.MAGIC, BodyRoute.FLESH,
                BodyRoute.HETEROGRAFT, BodyRoute.SURVIVAL, BodyRoute.HYBRID)));
    }

    @Test void actualFirstPayoutCoversChoiceForSoloAndSmallParty() {
        for (var party : List.of(List.of(A), List.of(A, B))) {
            var data = new ConquestSavedData();
            var before = OpeningDefense.beforeWin(data, party);
            assertTrue(data.victory(OVERWORLD, 1, party));
            for (UUID id : party) {
                assertTrue(data.journey(id).available(REINVEST));
                var gain = OpeningDefense.Stock.read(data.account(id)).delta(before.get(id));
                assertTrue(gain.iron() > 0 && gain.copper() > 0 && gain.coal() > 0);
                assertTrue(data.account(id).copy().pay(MaterialPayment.sum(OpeningJourney.REINVEST_COST.materials())));
            }
            assertTrue(OpeningDefense.beforeWin(data, party).isEmpty());
        }
    }

    @Test void dismantlingRequiresOneContinuousHoldOnTheSameCrystal() {
        assertTrue(OpeningDefense.enabled(OVERWORLD, 1));
        assertFalse(OpeningDefense.enabled(OVERWORLD, 2));
        assertFalse(OpeningDefense.enabled(ResourceLocation.withDefaultNamespace("the_end"), 1));
        OpeningDefense.Channel charge = null;
        for (int i = 1; i < 60; i++) charge = OpeningDefense.Channel.advance(charge, A, i);
        assertFalse(charge.complete());
        assertEquals(1, OpeningDefense.Channel.advance(charge, B, 60).held());
        assertEquals(1, OpeningDefense.Channel.advance(charge, A, 61).held());
        assertTrue(OpeningDefense.Channel.advance(charge, A, 60).complete());
    }
}
