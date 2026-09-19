package com.arsenalgraft.client.renderer;

import com.arsenalgraft.entity.RealmGateEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;

/** 界门以分层接合的石质轮廓与转写亮线塑形，透视区域留给实际目标世界。 */
public final class RealmGateRenderer extends EntityRenderer<RealmGateEntity> {
    public RealmGateRenderer(EntityRendererProvider.Context context) { super(context); }
    @Override public ResourceLocation getTextureLocation(RealmGateEntity entity) {
        return ResourceLocation.withDefaultNamespace("textures/block/calcite.png");
    }
    @Override public void render(RealmGateEntity entity, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        var player = Minecraft.getInstance().player;
        if (player == null || !entity.visibleTo(player.getUUID())) return;
        float progress = entity.progress() / 100f;
        float drift = (1 - progress) * 1.1f;
        float time = entity.tickCount + partial;
        pose.pushPose(); pose.mulPose(Axis.YP.rotationDegrees(-entity.getYRot()));
        for (int side : new int[]{-1, 1}) for (int i = 0; i < 6; i++) {
            float offset = drift * (0.6f + 0.4f * (float) Math.sin(time * 0.07 + i));
            block(pose, buffers, light, side * (2.22f + offset), i * 0.9f - 0.18f,
                    (i % 2 == 0 ? -1 : 1) * offset * 0.4f, 0.38f, 0.8f, 0.55f, i % 2 == 0);
        }
        for (int i = -2; i <= 2; i++) {
            block(pose, buffers, light, i * 0.85f, 5.18f + drift, 0, 0.78f, 0.32f, 0.5f, i % 2 == 0);
            block(pose, buffers, light, i * 0.85f, -0.2f - drift * 0.1f, 0, 0.78f, 0.18f, 0.5f, i % 2 != 0);
        }
        var vertices = buffers.getBuffer(RenderType.lightning());
        var matrix = pose.last().pose();
        var glow = EnergyVfxPrimitives.argb(entity.ready() ? 0xFFB0EFE0 : 0xFFFFD99A);
        float alpha = entity.ready() ? 0.65f : 0.3f + progress * 0.4f;
        for (float z : new float[]{-0.3f, 0.3f}) {
            EnergyVfxPrimitives.crossSegment(matrix, vertices, -2.06f, 0, z, -2.06f, 5.0f * progress, z, glow, alpha, 0.025f);
            EnergyVfxPrimitives.crossSegment(matrix, vertices, 2.06f, 0, z, 2.06f, 5.0f * progress, z, glow, alpha, 0.025f);
            EnergyVfxPrimitives.crossSegment(matrix, vertices, -2.06f, 5.05f, z, -2.06f + 4.12f * progress, 5.05f, z,
                    glow, alpha, 0.025f);
        }
        if (!entity.ready()) for (int i = 0; i < 4; i++) {
            float y = (time * 0.04f + i * 1.25f) % 5;
            EnergyVfxPrimitives.crossSegment(matrix, vertices, -2, y, 0, 2, y, 0, glow, 0.12f, 0.01f);
        }
        pose.popPose();
    }

    private void block(PoseStack pose, MultiBufferSource buffer, int light, float x, float y, float z,
                       float width, float height, float depth, boolean pale) {
        pose.pushPose(); pose.translate(x - width / 2, y, z - depth / 2); pose.scale(width, height, depth);
        Minecraft.getInstance().getBlockRenderer().renderSingleBlock((pale ? Blocks.CALCITE : Blocks.SMOOTH_QUARTZ)
                .defaultBlockState(), pose, buffer, light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }
}
