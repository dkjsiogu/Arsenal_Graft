package com.arsenalgraft.client.model;

import net.minecraft.client.renderer.block.model.BakedQuad;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** 一次资源烘焙内共享的芯片帧缓存；预算按面片而非物品栈数量计算。 */
final class GraftFrameCache {
    static final int MAX_QUADS = 4096;
    private final Map<FrameKey, List<BakedQuad>> frames = new LinkedHashMap<>(64, 0.75f, true);
    private int quadCount;

    /** 返回已有帧或创建帧，并按 LRU 淘汰到几何预算内。 */
    List<BakedQuad> get(List<BakedQuad> source, int frame, Supplier<List<BakedQuad>> factory) {
        FrameKey key = new FrameKey(source, frame);
        List<BakedQuad> cached = frames.get(key);
        if (cached != null) return cached;
        List<BakedQuad> result = factory.get();
        if (result.isEmpty() || result.size() > MAX_QUADS) return result;
        var iterator = frames.entrySet().iterator();
        while (quadCount + result.size() > MAX_QUADS && iterator.hasNext()) {
            quadCount -= iterator.next().getValue().size();
            iterator.remove();
        }
        frames.put(key, result);
        quadCount += result.size();
        return result;
    }

    int quadCount() { return quadCount; }

    private record FrameKey(List<BakedQuad> source, int frame) {
        @Override public boolean equals(Object other) {
            return other instanceof FrameKey key && source == key.source && frame == key.frame;
        }
        @Override public int hashCode() { return 31 * System.identityHashCode(source) + frame; }
    }
}
