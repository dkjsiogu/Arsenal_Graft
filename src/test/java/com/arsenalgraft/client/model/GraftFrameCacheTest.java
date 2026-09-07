package com.arsenalgraft.client.model;

import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class GraftFrameCacheTest {
    private final BakedQuad quad = new BakedQuad(new int[32], -1, Direction.NORTH, null, false);

    @Test
    void allStackSeedsReuseTheSameFrameGeometry() {
        GraftFrameCache cache = new GraftFrameCache();
        List<BakedQuad> source = List.of(quad, quad, quad, quad);
        AtomicInteger generated = new AtomicInteger();
        for (int stack = 0; stack < 256; stack++) {
            for (int frame = 0; frame < 448; frame++) {
                cache.get(source, frame, () -> { generated.incrementAndGet(); return source; });
            }
        }
        assertEquals(448, generated.get());
        assertEquals(1792, cache.quadCount());
    }

    @Test
    void changingSourceListsAndFramesCannotExceedBudget() {
        GraftFrameCache cache = new GraftFrameCache();
        for (int frame = 0; frame < 1000; frame++) {
            List<BakedQuad> source = Collections.nCopies(64, quad);
            cache.get(source, frame, () -> source);
            assertTrue(cache.quadCount() <= GraftFrameCache.MAX_QUADS);
        }
        assertEquals(GraftFrameCache.MAX_QUADS, cache.quadCount());
    }

    @Test
    void oversizedResourcePackModelsAreNotRetained() {
        GraftFrameCache cache = new GraftFrameCache();
        List<BakedQuad> huge = Collections.nCopies(GraftFrameCache.MAX_QUADS + 1, quad);
        assertSame(huge, cache.get(huge, 0, () -> huge));
        assertEquals(0, cache.quadCount());
        assertEquals(List.of(), cache.get(List.of(), 0, List::of));
    }
}
