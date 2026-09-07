package com.arsenalgraft.client;

import com.arsenalgraft.support.McBootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArsenalHudRendererTest {

    @BeforeAll
    static void boot() {
        McBootstrap.ensureBootstrap();
    }

    @Test
    void invalidatedCacheRefreshesImmediately() {
        ArsenalHudRenderer.invalidateCache();

        assertTrue(ArsenalHudRenderer.shouldRefreshCache(0));
    }

    @Test
    void freshCacheSkipsUntilTwoTicksPass() {
        ArsenalHudRenderer.setLastCacheUpdateForTest(10);

        assertFalse(ArsenalHudRenderer.shouldRefreshCache(11));
        assertTrue(ArsenalHudRenderer.shouldRefreshCache(12));
    }

    @Test
    void voidAspectBookReservesHudTextSpace() {
        assertEquals(80, ArsenalHudRenderer.hudTextWidth(false));
        assertEquals(62, ArsenalHudRenderer.hudTextWidth(true));
        assertTrue(ArsenalHudRenderer.hudTextWidth(true) > 0);
    }

    @Test
    void energiesHaveSeparateRowsAndLargeValuesStayCompact() {
        assertTrue(ArsenalHudRenderer.ARCANE_ROW_Y + 9 < ArsenalHudRenderer.AETHER_ROW_Y);
        assertTrue(ArsenalHudRenderer.AETHER_ROW_Y + 9 < ArsenalHudRenderer.SPELL_ROW_Y);
        assertTrue(ArsenalHudRenderer.SKILL_ROW_Y + 9 < ArsenalHudRenderer.HUD_H);
        assertEquals("100", ArsenalHudRenderer.compactEnergy(100));
        assertEquals("1.0k", ArsenalHudRenderer.compactEnergy(1000));
        assertEquals("1.0m", ArsenalHudRenderer.compactEnergy(1_000_000));
    }
}
