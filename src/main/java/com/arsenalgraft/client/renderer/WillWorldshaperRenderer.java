package com.arsenalgraft.client.renderer;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.WillSovereignty;
import com.arsenalgraft.body.WillWorldshaper;
import com.arsenalgraft.client.ClientWillWorldState;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * 实时 3D 全息体素线框投影渲染器（零 Mixin，仅在玩家开启投影后绘制）。
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class WillWorldshaperRenderer {

    private WillWorldshaperRenderer() {}

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        if (!ClientWillWorldState.projectionEnabled()) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || player.isSpectator() || mc.level == null) return;

        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());

        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);

        switch (ClientWillWorldState.previewMode()) {
            case BRIDGE -> {
                for (BlockPos pos : WillWorldshaper.bridgePositions(
                        player.blockPosition(), player.getDirection(), WillWorldshaper.BRIDGE_LENGTH)) {
                    LevelRenderer.renderLineBox(pose, lines,
                            pos.getX() + 0.02D, pos.getY() + 0.02D, pos.getZ() + 0.02D,
                            pos.getX() + 0.98D, pos.getY() + 0.98D, pos.getZ() + 0.98D,
                            0.36F, 0.90F, 0.96F, 0.78F);
                }
            }
            case PLATFORM -> {
                BlockPos center = WillWorldshaper.platformCenter(
                        player.getEyePosition(), player.getLookAngle(), player.blockPosition());
                int r = WillWorldshaper.PLATFORM_HALF;
                for (int dx = -r; dx <= r; dx++) {
                    for (int dz = -r; dz <= r; dz++) {
                        BlockPos p = center.offset(dx, 0, dz);
                        boolean edge = Math.abs(dx) == r || Math.abs(dz) == r;
                        LevelRenderer.renderLineBox(pose, lines,
                                p.getX() + 0.03D, p.getY() + 0.03D, p.getZ() + 0.03D,
                                p.getX() + 0.97D, p.getY() + 0.97D, p.getZ() + 0.97D,
                                edge ? 1.0F : 0.36F, edge ? 0.88F : 0.90F, edge ? 0.48F : 0.96F, 0.80F);
                    }
                }
                AABB clearBox = new AABB(
                        center.getX() - r, center.getY() + 1, center.getZ() - r,
                        center.getX() + r + 1, center.getY() + 4, center.getZ() + r + 1);
                LevelRenderer.renderLineBox(pose, lines, clearBox, 0.95F, 0.88F, 0.45F, 0.42F);
            }
            case BIOME -> {
                boolean wide = player.isCreative() || WillSovereignty.of(player).tier().rank() >= 4;
                ChunkPos chunk = new ChunkPos(player.blockPosition());
                int minX = chunk.getMinBlockX();
                int minZ = chunk.getMinBlockZ();
                int size = wide ? 32 : 16;
                double y0 = player.getY() - 0.1D;
                LevelRenderer.renderLineBox(pose, lines,
                        minX, y0, minZ,
                        minX + size, y0 + 3.0D, minZ + size,
                        0.55F, 0.96F, 0.64F, 0.82F);
            }
        }

        pose.popPose();
        buffers.endBatch(RenderType.lines());
    }
}
