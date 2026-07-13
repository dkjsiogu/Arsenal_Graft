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
}
