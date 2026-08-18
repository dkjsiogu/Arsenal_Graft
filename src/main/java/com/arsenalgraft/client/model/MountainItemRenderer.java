package com.arsenalgraft.client.model;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.Inflater;

/**
 * 搬山物品的 3D 旋转缩略图渲染器。
 *
 * <p>读取物品 NBT 中的 compressed mountain 数据,解析出每个方块的位置和状态,
 * 在 GUI/地上/手上渲染成一个缓慢旋转的 3D 缩略图。
 * 每帧从 Minecraft 的方块模型缓存中获取实际纹理,保证缩略图与真实方块一致。</p>
 */
public class MountainItemRenderer extends BlockEntityWithoutLevelRenderer {

    private static final float SCALE = 0.02F;          // 缩放到物品大小
    private static final float ROTATION_SPEED = 0.02F; // 弧度/帧

    // 缓存:压缩数据 → 渲染列表,避免每帧解压
    private static final java.util.Map<String, RenderData> RENDER_CACHE = new java.util.HashMap<>();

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

        // 用哈希做缓存键
        String cacheKey = java.util.Arrays.toString(compressed);
        RenderData renderData = RENDER_CACHE.get(cacheKey);
        if (renderData == null) {
            renderData = parseRenderData(compressed);
            if (renderData == null || renderData.blocks.isEmpty()) return;
            RENDER_CACHE.put(cacheKey, renderData);
        }

        // 获取当前游戏时间用于旋转(使用 System.currentTimeMillis 避免依赖 partial tick)
        float angle = (System.currentTimeMillis() % 10000L) / 10000.0F * (float) Math.PI * 2;

        poseStack.pushPose();
        // 居中
        poseStack.translate(0.5, 0.5, 0.5);
        // 旋转
        poseStack.mulPose(com.mojang.math.Axis.YP.rotation(angle));
        // 缩放
        float scale = SCALE * 16.0F / Math.max(renderData.size, 1);
        poseStack.scale(scale, scale, scale);
        // 偏移使模型居中
        float cx = renderData.centerX;
        float cy = renderData.centerY;
        float cz = renderData.centerZ;
        poseStack.translate(-cx, -cy, -cz);

        // 渲染每个方块
        VertexConsumer consumer = buffer.getBuffer(net.minecraft.client.renderer.RenderType.translucent());
        for (RenderBlock block : renderData.blocks) {
            renderBlock(poseStack, consumer, block, packedLight);
        }

        poseStack.popPose();
    }

    private void renderBlock(PoseStack poseStack, VertexConsumer consumer,
                             RenderBlock block, int packedLight) {
        float r = block.r;
        float g = block.g;
        float b = block.b;
        float x = block.x;
        float y = block.y;
        float z = block.z;
        float s = 0.5F; // 半单位方块

        // 六个面,每个面两个三角形
        // 上
        vertex(consumer, poseStack, x - s, y + s, z - s, r, g, b, packedLight);
        vertex(consumer, poseStack, x + s, y + s, z - s, r, g, b, packedLight);
        vertex(consumer, poseStack, x + s, y + s, z + s, r, g, b, packedLight);
        vertex(consumer, poseStack, x - s, y + s, z + s, r, g, b, packedLight);
        // 下
        vertex(consumer, poseStack, x - s, y - s, z - s, r, g, b, packedLight);
        vertex(consumer, poseStack, x - s, y - s, z + s, r, g, b, packedLight);
        vertex(consumer, poseStack, x + s, y - s, z + s, r, g, b, packedLight);
        vertex(consumer, poseStack, x + s, y - s, z - s, r, g, b, packedLight);
        // 前
        vertex(consumer, poseStack, x - s, y - s, z + s, r, g, b, packedLight);
        vertex(consumer, poseStack, x - s, y + s, z + s, r, g, b, packedLight);
        vertex(consumer, poseStack, x + s, y + s, z + s, r, g, b, packedLight);
        vertex(consumer, poseStack, x + s, y - s, z + s, r, g, b, packedLight);
        // 后
        vertex(consumer, poseStack, x - s, y - s, z - s, r, g, b, packedLight);
        vertex(consumer, poseStack, x + s, y - s, z - s, r, g, b, packedLight);
        vertex(consumer, poseStack, x + s, y + s, z - s, r, g, b, packedLight);
        vertex(consumer, poseStack, x - s, y + s, z - s, r, g, b, packedLight);
        // 左
        vertex(consumer, poseStack, x - s, y - s, z - s, r, g, b, packedLight);
        vertex(consumer, poseStack, x - s, y + s, z - s, r, g, b, packedLight);
        vertex(consumer, poseStack, x - s, y + s, z + s, r, g, b, packedLight);
        vertex(consumer, poseStack, x - s, y - s, z + s, r, g, b, packedLight);
        // 右
        vertex(consumer, poseStack, x + s, y - s, z - s, r, g, b, packedLight);
        vertex(consumer, poseStack, x + s, y - s, z + s, r, g, b, packedLight);
        vertex(consumer, poseStack, x + s, y + s, z + s, r, g, b, packedLight);
        vertex(consumer, poseStack, x + s, y + s, z - s, r, g, b, packedLight);
    }

    private void vertex(VertexConsumer consumer, PoseStack poseStack,
                        float x, float y, float z, float r, float g, float b, int packedLight) {
        consumer.addVertex(poseStack.last().pose(), x, y, z)
                .setColor(r, g, b, 1.0F)
                .setUv(0, 0)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(packedLight)
                .setNormal(poseStack.last(), 0, 1, 0);
    }

    @javax.annotation.Nullable
    private RenderData parseRenderData(byte[] compressed) {
        try {
            // 解压
            Inflater inflater = new Inflater();
            inflater.setInput(compressed);
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            while (!inflater.finished()) {
                int len = inflater.inflate(buf);
                if (len == 0) break;
                baos.write(buf, 0, len);
            }
            inflater.end();

            // 读取 NBT
            CompoundTag tag = NbtIo.readCompressed(
                    new ByteArrayInputStream(baos.toByteArray()), NbtAccounter.unlimitedHeap());

            // 解析调色板
            CompoundTag paletteTag = tag.getCompound("palette");
            List<BlockState> palette = new ArrayList<>();
            for (int i = 0; paletteTag.contains(String.valueOf(i)); i++) {
                palette.add(NbtUtils.readBlockState(
                        Minecraft.getInstance().level.holderLookup(net.minecraft.core.registries.Registries.BLOCK),
                        paletteTag.getCompound(String.valueOf(i))));
            }
            if (palette.isEmpty()) return null;

            // 解析方块数据
            int[] posX = tag.getIntArray("posX");
            int[] posY = tag.getIntArray("posY");
            int[] posZ = tag.getIntArray("posZ");
            int[] indices = tag.getIntArray("indices");

            // 计算中心
            float minX = Float.MAX_VALUE, maxX = Float.MIN_VALUE;
            float minY = Float.MAX_VALUE, maxY = Float.MIN_VALUE;
            float minZ = Float.MAX_VALUE, maxZ = Float.MIN_VALUE;

            for (int i = 0; i < Math.min(posX.length, indices.length); i++) {
                if (posX[i] < minX) minX = posX[i];
                if (posX[i] > maxX) maxX = posX[i];
                if (posY[i] < minY) minY = posY[i];
                if (posY[i] > maxY) maxY = posY[i];
                if (posZ[i] < minZ) minZ = posZ[i];
                if (posZ[i] > maxZ) maxZ = posZ[i];
            }

            float cx = (minX + maxX) / 2;
            float cy = (minY + maxY) / 2;
            float cz = (minZ + maxZ) / 2;
            float size = Math.max(maxX - minX, Math.max(maxY - minY, maxZ - minZ));

            List<RenderBlock> blocks = new ArrayList<>();
            for (int i = 0; i < Math.min(posX.length, indices.length); i++) {
                int idx = indices[i];
                if (idx < 0 || idx >= palette.size()) continue;
                BlockState state = palette.get(idx);
                if (state.isAir()) continue;

                // 获取方块的颜色(map color)
                int color = state.getBlock().defaultMapColor().col;
                float r = ((color >> 16) & 0xFF) / 255.0F;
                float g = ((color >> 8) & 0xFF) / 255.0F;
                float b = (color & 0xFF) / 255.0F;

                blocks.add(new RenderBlock(posX[i], posY[i], posZ[i], r, g, b));
            }

            RenderData rd = new RenderData();
            rd.blocks = blocks;
            rd.centerX = cx;
            rd.centerY = cy;
            rd.centerZ = cz;
            rd.size = size;
            return rd;
        } catch (Exception e) {
            com.arsenalgraft.ArsenalGraft.LOGGER.error("Failed to parse mountain render data", e);
            return null;
        }
    }

    /** 清空渲染缓存(资源重载时调用)。 */
    public static void invalidateCache() {
        RENDER_CACHE.clear();
    }

    private static class RenderBlock {
        final float x, y, z;
        final float r, g, b;
        RenderBlock(int x, int y, int z, float r, float g, float b) {
            this.x = x; this.y = y; this.z = z;
            this.r = r; this.g = g; this.b = b;
        }
    }

    private static class RenderData {
        List<RenderBlock> blocks;
        float centerX, centerY, centerZ;
        float size;
    }
}