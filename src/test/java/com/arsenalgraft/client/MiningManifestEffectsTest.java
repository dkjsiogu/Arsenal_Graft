package com.arsenalgraft.client;

import com.arsenalgraft.network.MiningManifestPacket.Route;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MiningManifestEffectsTest {
    @Test
    void mechanicalExpandsWhileFleshAndMagicConverge() {
        assertTrue(MiningManifestEffects.radialScale(Route.MECHANICAL, 16)
                > MiningManifestEffects.radialScale(Route.MECHANICAL, 0));
        assertTrue(MiningManifestEffects.radialScale(Route.FLESH, 16)
                < MiningManifestEffects.radialScale(Route.FLESH, 0));
        assertTrue(MiningManifestEffects.radialScale(Route.MAGIC, 16)
                < MiningManifestEffects.radialScale(Route.MAGIC, 0));
    }

    @Test
    void endOfEffectHasBoundedRadius() {
        assertEquals(0, MiningManifestEffects.radialScale(Route.FLESH, 100));
        assertEquals(0.10F, MiningManifestEffects.radialScale(Route.MAGIC, 100));
        assertTrue(MiningManifestEffects.radialScale(Route.MECHANICAL, 100) < 1);
    }

    @Test
    void negativeAgeUsesStartInsteadOfExpandingBeyondBudget() {
        for (Route route : Route.values()) {
            assertEquals(MiningManifestEffects.radialScale(route, 0), MiningManifestEffects.radialScale(route, -10));
        }
    }
}
