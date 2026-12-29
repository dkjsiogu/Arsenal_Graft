package com.arsenalgraft.client.model;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ThreadLocalRandom;

/** 改造物品的每栈随机形态模型。 */
@SuppressWarnings("deprecation")
public class GraftItemModel implements BakedModel {

    private static final int ROUTE_COUNT = 7;
    private static final int FRAMES_PER_ROUTE = 64;
    private static final int TOTAL_FRAMES = ROUTE_COUNT * FRAMES_PER_ROUTE;
    private static final int MS_PER_FRAME = 200;
    private static final long ROUTE_MS = (long) FRAMES_PER_ROUTE * MS_PER_FRAME;
    private static final long ROUTE_SALT = 0x6A09E667F3BCC909L;
    private static final long PHASE_SALT = 0xBB67AE8584CAA73BL;

    private final BakedModel original;
    private final long stackSeed;
    private final ItemOverrides overrides;
    private final GraftFrameCache frameCache;

    public GraftItemModel(BakedModel original) {
        this.original = original;
        this.stackSeed = 0L;
        this.frameCache = new GraftFrameCache();
        this.overrides = new GraftStackOverrides(original, frameCache);
    }

    private GraftItemModel(BakedModel original, long stackSeed, GraftFrameCache frameCache) {
        this.original = original;
        this.stackSeed = stackSeed;
        this.overrides = ItemOverrides.EMPTY;
        this.frameCache = frameCache;
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random) {
        return remapQuads(original.getQuads(state, side, random));
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random, ModelData data, @Nullable RenderType renderType) {
        return remapQuads(original.getQuads(state, side, random, data, renderType));
    }

    private int currentFrame() {
        long ms = System.currentTimeMillis();
        long routeEpoch = Math.floorDiv(ms, ROUTE_MS);
        int route = routeForEpoch(stackSeed, routeEpoch);
        int phase = hashToRange(stackSeed ^ PHASE_SALT, FRAMES_PER_ROUTE);
        int localFrame = Math.floorMod((int) Math.floorDiv(ms, MS_PER_FRAME) + phase, FRAMES_PER_ROUTE);
        return route * FRAMES_PER_ROUTE + localFrame;
    }

    private static int routeForEpoch(long seed, long epoch) {
        int route = routeCandidate(seed, epoch);
        int previous = routeCandidate(seed, epoch - 1L);
        if (route != previous) {
            return route;
        }

        int offset = 1 + hashToRange(seed ^ mix64(epoch + ROUTE_SALT), ROUTE_COUNT - 1);
        return (route + offset) % ROUTE_COUNT;
    }

    private static int routeCandidate(long seed, long epoch) {
        return hashToRange(seed ^ mix64(epoch + ROUTE_SALT), ROUTE_COUNT);
    }

    private static int hashToRange(long seed, int range) {
        return (int) Math.floorMod(mix64(seed), range);
    }

    private static long mix64(long value) {
        long z = value + 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    private List<BakedQuad> remapQuads(List<BakedQuad> originalQuads) {
        if (originalQuads.isEmpty()) return originalQuads;

        TextureAtlasSprite firstSprite = originalQuads.get(0).getSprite();
        int width = Math.max(1, firstSprite.contents().width());
        int height = firstSprite.contents().height();
        int strips = height / width;
        // 原生 .png.mcmeta 序列帧贴图在图集中已是 1:1 单帧尺寸，直接交由原版动画管线渲染，不再重复切片。
        if (strips <= 1) {
            return originalQuads;
        }

        int frame = strips == TOTAL_FRAMES ? currentFrame() : Math.floorMod(currentFrame(), strips);
        float frameHeight = 1.0f / strips;
        // 种子只选帧，几何不随种子变化。所有物品栈共享同一份有预算的帧缓存。
        return frameCache.get(originalQuads, frame, () -> {
            List<BakedQuad> remapped = new ArrayList<>(originalQuads.size());
            for (BakedQuad quad : originalQuads) {
                remapped.add(remapQuadUV(quad, frame, frameHeight));
            }
            return List.copyOf(remapped);
        });
    }

    private BakedQuad remapQuadUV(BakedQuad quad, int frame, float frameHeight) {
        TextureAtlasSprite sprite = quad.getSprite();
        float spriteV0 = sprite.getV0();
        float spriteV1 = sprite.getV1();
        float spriteHeight = spriteV1 - spriteV0;

        float targetV0 = spriteV0 + frame * frameHeight * spriteHeight;
        float targetV1 = targetV0 + frameHeight * spriteHeight;

        int[] vertices = quad.getVertices();
        int[] newVertices = vertices.clone();
        int vertexSize = vertices.length / 4;

        for (int v = 0; v < 4; v++) {
            int base = v * vertexSize;
            float oldV = Float.intBitsToFloat(vertices[base + 5]);
            float frac = (oldV - spriteV0) / spriteHeight;
            float newV = targetV0 + frac * (targetV1 - targetV0);
            newVertices[base + 5] = Float.floatToIntBits(newV);
        }

        return new BakedQuad(newVertices, quad.getTintIndex(), quad.getDirection(), sprite, quad.isShade());
    }

    @Override public boolean useAmbientOcclusion() { return original.useAmbientOcclusion(); }
    @Override public boolean isGui3d() { return false; }
    @Override public boolean usesBlockLight() { return original.usesBlockLight(); }
    @Override public boolean isCustomRenderer() { return false; }
    @Override public TextureAtlasSprite getParticleIcon() { return original.getParticleIcon(); }
    @Override public ItemOverrides getOverrides() { return overrides; }
    @Override public ItemTransforms getTransforms() { return original.getTransforms(); }

    private static final class GraftStackOverrides extends ItemOverrides {
        private static final int MODEL_CACHE_LIMIT = 64;

        private final BakedModel original;
        private final GraftFrameCache frameCache;
        private final Map<ItemStack, Long> stackSeeds = Collections.synchronizedMap(new WeakHashMap<>());
        private final Map<Long, GraftItemModel> seedModels = new LinkedHashMap<>(32, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<Long, GraftItemModel> eldest) {
                return size() > MODEL_CACHE_LIMIT;
            }
        };

        private GraftStackOverrides(BakedModel original, GraftFrameCache frameCache) {
            this.original = original;
            this.frameCache = frameCache;
        }

        @Override
        public BakedModel resolve(BakedModel model, ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity entity, int renderSeed) {
            BakedModel resolved = original.getOverrides().resolve(original, stack, level, entity, renderSeed);
            if (resolved != null && resolved != original) {
                return resolved;
            }

            long seed = seedFor(stack, renderSeed);
            synchronized (seedModels) {
                return seedModels.computeIfAbsent(seed, value -> new GraftItemModel(original, value, frameCache));
            }
        }

        private long seedFor(ItemStack stack, int renderSeed) {
            if (stack.isEmpty()) {
                return mix64(renderSeed);
            }

            synchronized (stackSeeds) {
                return stackSeeds.computeIfAbsent(stack, ignored ->
                        ThreadLocalRandom.current().nextLong() ^ mix64(renderSeed) ^ mix64(System.identityHashCode(stack)));
            }
        }
    }
}
