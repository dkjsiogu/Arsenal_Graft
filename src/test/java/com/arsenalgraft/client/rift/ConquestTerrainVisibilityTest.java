package com.arsenalgraft.client.rift;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConquestTerrainVisibilityTest {
    @Test
    void completedBatchRefreshesOnceAfterSettling() {
        var batch = new ConquestTerrainVisibility.RefreshBatch();
        assertFalse(batch.take(100, true));
        batch.completed(100);
        assertFalse(batch.take(119, true));
        assertTrue(batch.take(120, true));
        assertFalse(batch.take(1000, true));
    }

    @Test
    void moreCompletionsExtendTheSamePendingRequest() {
        var batch = new ConquestTerrainVisibility.RefreshBatch();
        for (long tick = 100; tick <= 200; tick++) batch.completed(tick);
        assertFalse(batch.take(219, true));
        assertTrue(batch.take(220, true));
        assertFalse(batch.pending());
    }

    @Test
    void uploadsAndLightWorkDelayWithoutDroppingTheRequest() {
        var batch = new ConquestTerrainVisibility.RefreshBatch();
        batch.completed(100);
        assertFalse(batch.take(120, false));
        assertFalse(batch.take(200, false));
        assertTrue(batch.pending());
        assertTrue(batch.take(201, true));
    }

    @Test
    void lateCompilerCompletionCreatesAnotherFiniteBatch() {
        var batch = new ConquestTerrainVisibility.RefreshBatch();
        batch.completed(100);
        assertTrue(batch.take(120, true));
        batch.completed(130);
        assertFalse(batch.take(149, true));
        assertTrue(batch.take(150, true));
        assertFalse(batch.take(1000, true));
    }

    @Test
    void disconnectDiscardsWorkFromThePreviousWorld() {
        var batch = new ConquestTerrainVisibility.RefreshBatch();
        batch.completed(1000);
        batch.clear();
        assertFalse(batch.pending());
        assertFalse(batch.take(1100, true));
        batch.completed(1);
        assertTrue(batch.take(21, true));
    }
}
