package com.arsenalgraft.client.model;

import com.arsenalgraft.energy.MountainScanner;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.Inflater;

/** 搬山物品的 3D 旋转缩略图渲染器，使用摘要哈希与版本号定长键缓存网格并按方块图集写入完整半透明顶点。 */
public class MountainItemRenderer extends BlockEntityWithoutLevelRenderer {

    private static final float SCALE = 0.02F;
    private static final int MAX_CACHE_ENTRIES = 64;
    private static final int FLOATS_PER_BLOCK = 10;
    public static final long MAX_NBT_BYTES = 2L * 1024L * 1024L;
    private static final int MAX_COMPRESSED_BYTES = 4 * 1024 * 1024;
    private static final int MAX_PALETTE_ENTRIES = 4096;
    private static final int MAX_SOLID_BLOCKS = 65536;

    static final LruMeshCache RENDER_CACHE = new LruMeshCache(MAX_CACHE_ENTRIES);

    public MountainItemRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(),
                Minecraft.getInstance().getEntityModels());
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack poseStack,
                             MultiBufferSource buffer, int packedLight, int packedOverlay) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return;

        CompoundTag tag = data.copyTag();
        if (!tag.contains("mountain_data")) return;

        byte[] compressed = tag.getByteArray("mountain_data");
        if (compressed.length == 0) return;

        CacheKey cacheKey = cacheKeyOf(tag, compressed);
        RenderData renderData = RENDER_CACHE.get(cacheKey);
        if (renderData == null || renderData.isReleased()) {
            renderData = parseRenderData(compressed);
            if (renderData == null || renderData.isEmpty()) return;
            RENDER_CACHE.put(cacheKey, renderData);
        }

        float angle = (System.currentTimeMillis() % 10000L) / 10000.0F * (float) Math.PI * 2;

        poseStack.pushPose();
        poseStack.translate(0.5, 0.5, 0.5);
        poseStack.mulPose(com.mojang.math.Axis.YP.rotation(angle));
        float scale = SCALE * 16.0F / Math.max(renderData.size, 1.0F);
        poseStack.scale(scale, scale, scale);
        poseStack.translate(-renderData.centerX, -renderData.centerY, -renderData.centerZ);

        VertexConsumer consumer = buffer.getBuffer(RenderType.translucent());
        PoseStack.Pose pose = poseStack.last();
        renderData.emit(pose, consumer, packedLight, packedOverlay);

        poseStack.popPose();
    }

    public static CacheKey cacheKeyOf(CompoundTag tag, byte[] compressed) {
        String digest = tag.getString("mountain_digest");
        if (digest.isEmpty()) {
            digest = MountainScanner.digest(compressed);
        }
        int version = tag.contains("mountain_version") ? tag.getInt("mountain_version") : 1;
        return new CacheKey(digest, version);
    }

    private static void emitCube(PoseStack.Pose pose, VertexConsumer consumer,
                                 float x, float y, float z,
                                 float r, float g, float b,
                                 float u0, float v0, float u1, float v1,
                                 int packedLight, int packedOverlay) {
        float s = 0.5F;
        // +Y 顶面 (CCW)
        vertex(consumer, pose, x - s, y + s, z - s, r, g, b, u0, v0, 0, 1, 0, packedLight, packedOverlay);
        vertex(consumer, pose, x - s, y + s, z + s, r, g, b, u0, v1, 0, 1, 0, packedLight, packedOverlay);
        vertex(consumer, pose, x + s, y + s, z + s, r, g, b, u1, v1, 0, 1, 0, packedLight, packedOverlay);
        vertex(consumer, pose, x + s, y + s, z - s, r, g, b, u1, v0, 0, 1, 0, packedLight, packedOverlay);
        // -Y 底面 (CCW)
        vertex(consumer, pose, x - s, y - s, z - s, r, g, b, u0, v1, 0, -1, 0, packedLight, packedOverlay);
        vertex(consumer, pose, x + s, y - s, z - s, r, g, b, u1, v1, 0, -1, 0, packedLight, packedOverlay);
        vertex(consumer, pose, x + s, y - s, z + s, r, g, b, u1, v0, 0, -1, 0, packedLight, packedOverlay);
        vertex(consumer, pose, x - s, y - s, z + s, r, g, b, u0, v0, 0, -1, 0, packedLight, packedOverlay);
        // +Z 前面 (CCW)
        vertex(consumer, pose, x - s, y - s, z + s, r, g, b, u0, v1, 0, 0, 1, packedLight, packedOverlay);
        vertex(consumer, pose, x + s, y - s, z + s, r, g, b, u1, v1, 0, 0, 1, packedLight, packedOverlay);
        vertex(consumer, pose, x + s, y + s, z + s, r, g, b, u1, v0, 0, 0, 1, packedLight, packedOverlay);
        vertex(consumer, pose, x - s, y + s, z + s, r, g, b, u0, v0, 0, 0, 1, packedLight, packedOverlay);
        // -Z 背面 (CCW)
        vertex(consumer, pose, x + s, y - s, z - s, r, g, b, u0, v1, 0, 0, -1, packedLight, packedOverlay);
        vertex(consumer, pose, x - s, y - s, z - s, r, g, b, u1, v1, 0, 0, -1, packedLight, packedOverlay);
        vertex(consumer, pose, x - s, y + s, z - s, r, g, b, u1, v0, 0, 0, -1, packedLight, packedOverlay);
        vertex(consumer, pose, x + s, y + s, z - s, r, g, b, u0, v0, 0, 0, -1, packedLight, packedOverlay);
        // -X 左面 (CCW)
        vertex(consumer, pose, x - s, y - s, z - s, r, g, b, u0, v1, -1, 0, 0, packedLight, packedOverlay);
        vertex(consumer, pose, x - s, y - s, z + s, r, g, b, u1, v1, -1, 0, 0, packedLight, packedOverlay);
        vertex(consumer, pose, x - s, y + s, z + s, r, g, b, u1, v0, -1, 0, 0, packedLight, packedOverlay);
        vertex(consumer, pose, x - s, y + s, z - s, r, g, b, u0, v0, -1, 0, 0, packedLight, packedOverlay);
        // +X 右面 (CCW)
        vertex(consumer, pose, x + s, y - s, z + s, r, g, b, u0, v1, 1, 0, 0, packedLight, packedOverlay);
        vertex(consumer, pose, x + s, y - s, z - s, r, g, b, u1, v1, 1, 0, 0, packedLight, packedOverlay);
        vertex(consumer, pose, x + s, y + s, z - s, r, g, b, u1, v0, 1, 0, 0, packedLight, packedOverlay);
        vertex(consumer, pose, x + s, y + s, z + s, r, g, b, u0, v0, 1, 0, 0, packedLight, packedOverlay);
    }

    private static void vertex(VertexConsumer consumer, PoseStack.Pose pose,
                               float x, float y, float z,
                               float r, float g, float b,
                               float u, float v,
                               float nx, float ny, float nz,
                               int packedLight, int packedOverlay) {
        consumer.addVertex(pose.pose(), x, y, z)
                .setColor(r, g, b, 1.0F)
                .setUv(u, v)
                .setOverlay(packedOverlay)
                .setLight(packedLight)
                .setNormal(pose, nx, ny, nz);
    }

    /**
     * 解码搬山缩略图 NBT：优先单层 GZIP（与服务端 {@link MountainScanner} 一致），
     * 并兼容旧版 zlib 包裹 GZIP 双重压缩数据；全程使用有界内存上限防压缩炸弹。
     */
    @Nullable
    public static CompoundTag decodeMountainNbt(@Nullable byte[] compressed) {
        if (compressed == null || compressed.length < 2 || compressed.length > MAX_COMPRESSED_BYTES) {
            return null;
        }
        if ((compressed[0] & 0xFF) == 0x1F && (compressed[1] & 0xFF) == 0x8B) {
            try {
                return NbtIo.readCompressed(new ByteArrayInputStream(compressed), NbtAccounter.create(MAX_NBT_BYTES));
            } catch (Exception e) {
                com.arsenalgraft.ArsenalGraft.LOGGER.error("Failed to decode single-layer gzip mountain NBT", e);
                return null;
            }
        }
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(compressed);
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            while (!inflater.finished()) {
                int len = inflater.inflate(buf);
                if (len == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) {
                        break;
                    }
                    return null;
                }
                if (baos.size() + len > MAX_NBT_BYTES) {
                    return null;
                }
                baos.write(buf, 0, len);
            }
            return NbtIo.readCompressed(new ByteArrayInputStream(baos.toByteArray()), NbtAccounter.create(MAX_NBT_BYTES));
        } catch (Exception e) {
            com.arsenalgraft.ArsenalGraft.LOGGER.error("Failed to decode legacy mountain NBT", e);
            return null;
        } finally {
            inflater.end();
        }
    }

    @Nullable
    private RenderData parseRenderData(byte[] compressed) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return null;
        try {
            CompoundTag tag = decodeMountainNbt(compressed);
            if (tag == null) return null;

            CompoundTag paletteTag = tag.getCompound("palette");
            List<BlockState> palette = new ArrayList<>();
            var blockLookup = mc.level.holderLookup(Registries.BLOCK);
            for (int i = 0; paletteTag.contains(String.valueOf(i)) && i < MAX_PALETTE_ENTRIES; i++) {
                palette.add(NbtUtils.readBlockState(blockLookup, paletteTag.getCompound(String.valueOf(i))));
            }
            if (palette.isEmpty()) return null;

            float[] paletteUv = new float[palette.size() * 4];
            float[] paletteRgb = new float[palette.size() * 3];
            var shaper = mc.getBlockRenderer().getBlockModelShaper();
            var blockColors = mc.getBlockColors();
            for (int i = 0; i < palette.size(); i++) {
                BlockState state = palette.get(i);
                TextureAtlasSprite sprite = shaper.getParticleIcon(state);
                if (sprite != null) {
                    paletteUv[i * 4] = sprite.getU0();
                    paletteUv[i * 4 + 1] = sprite.getV0();
                    paletteUv[i * 4 + 2] = sprite.getU1();
                    paletteUv[i * 4 + 3] = sprite.getV1();
                    int tint = blockColors.getColor(state, null, null, 0);
                    if (tint != -1) {
                        paletteRgb[i * 3] = ((tint >> 16) & 0xFF) / 255.0F;
                        paletteRgb[i * 3 + 1] = ((tint >> 8) & 0xFF) / 255.0F;
                        paletteRgb[i * 3 + 2] = (tint & 0xFF) / 255.0F;
                    } else {
                        paletteRgb[i * 3] = 1.0F;
                        paletteRgb[i * 3 + 1] = 1.0F;
                        paletteRgb[i * 3 + 2] = 1.0F;
                    }
                } else {
                    int color = state.getBlock().defaultMapColor().col;
                    paletteRgb[i * 3] = ((color >> 16) & 0xFF) / 255.0F;
                    paletteRgb[i * 3 + 1] = ((color >> 8) & 0xFF) / 255.0F;
                    paletteRgb[i * 3 + 2] = (color & 0xFF) / 255.0F;
                }
            }

            int[] posX = tag.getIntArray("posX");
            int[] posY = tag.getIntArray("posY");
            int[] posZ = tag.getIntArray("posZ");
            int[] indices = tag.getIntArray("indices");
            int count = Math.min(Math.min(posX.length, posY.length), Math.min(posZ.length, indices.length));
            if (count == 0) return null;

            float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE;
            float minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
            float minZ = Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
            int solidCount = 0;

            for (int i = 0; i < count && solidCount < MAX_SOLID_BLOCKS; i++) {
                int idx = indices[i];
                if (idx < 0 || idx >= palette.size() || palette.get(idx).isAir()) continue;
                solidCount++;
                if (posX[i] < minX) minX = posX[i];
                if (posX[i] > maxX) maxX = posX[i];
                if (posY[i] < minY) minY = posY[i];
                if (posY[i] > maxY) maxY = posY[i];
                if (posZ[i] < minZ) minZ = posZ[i];
                if (posZ[i] > maxZ) maxZ = posZ[i];
            }
            if (solidCount == 0) return null;

            float[] packed = new float[solidCount * FLOATS_PER_BLOCK];
            int cursor = 0;
            for (int i = 0; i < count && cursor < packed.length; i++) {
                int idx = indices[i];
                if (idx < 0 || idx >= palette.size() || palette.get(idx).isAir()) continue;
                packed[cursor++] = posX[i];
                packed[cursor++] = posY[i];
                packed[cursor++] = posZ[i];
                packed[cursor++] = paletteRgb[idx * 3];
                packed[cursor++] = paletteRgb[idx * 3 + 1];
                packed[cursor++] = paletteRgb[idx * 3 + 2];
                packed[cursor++] = paletteUv[idx * 4];
                packed[cursor++] = paletteUv[idx * 4 + 1];
                packed[cursor++] = paletteUv[idx * 4 + 2];
                packed[cursor++] = paletteUv[idx * 4 + 3];
            }

            float cx = (minX + maxX) * 0.5F;
            float cy = (minY + maxY) * 0.5F;
            float cz = (minZ + maxZ) * 0.5F;
            float size = Math.max(maxX - minX, Math.max(maxY - minY, maxZ - minZ));
            return new RenderData(packed, solidCount, cx, cy, cz, size);
        } catch (Exception e) {
            com.arsenalgraft.ArsenalGraft.LOGGER.error("Failed to parse mountain render data", e);
            return null;
        }
    }

    public static void invalidateCache() {
        RENDER_CACHE.clearAndRelease();
    }

    public record CacheKey(String digest, int version) {
    }

    public static final class LruMeshCache {
        private final int capacity;
        private final LinkedHashMap<CacheKey, RenderData> entries;

        public LruMeshCache(int capacity) {
            this.capacity = Math.max(1, capacity);
            this.entries = new LinkedHashMap<>(16, 0.75F, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<CacheKey, RenderData> eldest) {
                    if (size() > LruMeshCache.this.capacity) {
                        eldest.getValue().release();
                        return true;
                    }
                    return false;
                }
            };
        }

        @Nullable
        public synchronized RenderData get(CacheKey key) {
            return entries.get(key);
        }

        public synchronized void put(CacheKey key, RenderData data) {
            RenderData previous = entries.put(key, data);
            if (previous != null && previous != data) {
                previous.release();
            }
        }

        public synchronized void clearAndRelease() {
            for (RenderData data : entries.values()) {
                data.release();
            }
            entries.clear();
        }

        public synchronized int size() {
            return entries.size();
        }
    }

    public static final class RenderData {
        private float[] packedBlocks;
        private int blockCount;
        final float centerX, centerY, centerZ;
        final float size;
        private boolean released;

        public RenderData(float[] packedBlocks, int blockCount, float centerX, float centerY, float centerZ, float size) {
            this.packedBlocks = packedBlocks;
            this.blockCount = blockCount;
            this.centerX = centerX;
            this.centerY = centerY;
            this.centerZ = centerZ;
            this.size = size;
        }

        public boolean isEmpty() {
            return blockCount == 0 || packedBlocks == null;
        }

        public boolean isReleased() {
            return released;
        }

        void emit(PoseStack.Pose pose, VertexConsumer consumer, int packedLight, int packedOverlay) {
            float[] data = this.packedBlocks;
            if (released || data == null) return;
            for (int i = 0, offset = 0; i < blockCount; i++, offset += FLOATS_PER_BLOCK) {
                emitCube(pose, consumer,
                        data[offset], data[offset + 1], data[offset + 2],
                        data[offset + 3], data[offset + 4], data[offset + 5],
                        data[offset + 6], data[offset + 7], data[offset + 8], data[offset + 9],
                        packedLight, packedOverlay);
            }
        }

        void release() {
            if (!released) {
                released = true;
                packedBlocks = null;
                blockCount = 0;
            }
        }
    }
}
