package com.arsenalgraft.client.rift;

import com.arsenalgraft.block.RiftMechanicalAltarBlockEntity;
import com.arsenalgraft.rift.RiftDebugPreviewState;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 裂隙仪式祭坛方块实体渲染器：按当前路线与阶段绘制程序化核心及周边特效。
 *
 * <p>当祭坛坐标已由征服巨核接管渲染时直接跳过，避免与巨核叠画。</p>
 */
public class RiftMechanicalAltarRenderer implements BlockEntityRenderer<RiftMechanicalAltarBlockEntity> {

    public RiftMechanicalAltarRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(RiftMechanicalAltarBlockEntity altar, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight, int packedOverlay) {
        if (ClientConquestState.ownsSeed(altar.getBlockPos())) return;
        long gameTime = altar.getLevel() == null ? 0L : altar.getLevel().getGameTime();
        RiftRitualVisualState visual = ClientRiftRitualState.visual(gameTime, partialTick);
        float time = gameTime + partialTick;
        float active = 0.18F + visual.activityLevel() * 0.82F;
        float extraction = Math.max(visual.extractionRate(), active * 0.12F);
        boolean danger = visual.dangerIntensity() > 0.50F;

        if (altar.getLevel() != null) {
            packedLight = LevelRenderer.getLightColor(altar.getLevel(), altar.getBlockPos().above());
        }

        poseStack.pushPose();
        poseStack.translate(0.5F, 0.0F, 0.5F);
        Vec3 localCameraPos = localCameraPos(altar.getBlockPos());
        var dimension = altar.getLevel() == null ? null : altar.getLevel().dimension();
        String modularPreview = RiftDebugPreviewState.modularResourcePreview(dimension, altar.getBlockPos());
        if (modularPreview != null && !modularPreview.isBlank()) {
            RiftCorePartLibrary.renderModularResource(modularPreview, poseStack, buffer, packedLight,
                    localCameraPos);
            if ("magic_core_center_focus".equals(modularPreview)
                    || "magic_core_throat_occlusion_focus".equals(modularPreview)) {
                RiftMagicVortexRenderer.renderFocusedPreview(poseStack, buffer, time, localCameraPos);
            }
            poseStack.popPose();
            return;
        }
        var side = visual.route().visualSide();
        boolean sculpted = ObjMonumentMesh.hasMonument(side);
        float liftY = sculpted ? Math.max(0.0F, -ObjMonumentMesh.minY(side)) : 0.0F;
        poseStack.pushPose();
        poseStack.translate(0.0F, liftY, 0.0F);
        localCameraPos = localCameraPos.subtract(0.0D, liftY, 0.0D);
        RiftCoreLighting.configureAltarPbrLighting(poseStack, side, time, extraction);
        if (sculpted) {
            ObjMonumentMesh.render(side, poseStack, buffer, packedLight, time, active, danger);
        } else {
            boolean magicModularCore = side == com.arsenalgraft.rift.RiftRitualRoute.VisualSide.MAGIC;
            if (magicModularCore) {
                RiftCorePartLibrary.renderMagicModularCore(poseStack, buffer, packedLight, localCameraPos);
            } else {
                RiftCorePartLibrary.render(side, poseStack, buffer, packedLight);
            }
        }
        RiftCuboidRenderer cube = RiftCuboidRenderer.metal(poseStack, buffer, packedLight);

        switch (side) {
            case MECHANICAL -> RiftMechanicalCoreEffects.render(poseStack, buffer, cube, localCameraPos, time, visual,
                    false, 0.0F, sculpted);
            case MAGIC -> {
                RiftMagicVortexRenderer.render(poseStack, buffer, time, extraction,
                        visual.vesselFill(), visual.phase(), danger, localCameraPos, false, 0.14F - liftY);
                if (!sculpted) {
                    RiftMagicCorePrimitiveRenderer.renderCreationStar(poseStack, buffer);
                }
            }
            case FLESH -> RiftFleshCoreEffects.render(poseStack, buffer, localCameraPos, time,
                    extraction, visual.phase(), danger,
                    visual.route().id().equals("heterograft"), packedLight, sculpted, 0.0F);
        }
        RiftVfxRenderTypes.flushPbr(buffer);
        poseStack.popPose();

        long ledgerStock = com.arsenalgraft.client.renderer.LedgerCrystalClusterRenderer.totalLedgerStock(
                ClientConquestState.snapshot());
        if (ledgerStock > 0L) {
            poseStack.pushPose();
            poseStack.translate(0.0F, 0.35F, 0.0F);
            com.arsenalgraft.client.renderer.LedgerCrystalClusterRenderer.renderCluster(
                    poseStack, buffer, time, ledgerStock, 1.35F);
            poseStack.popPose();
        }

        poseStack.popPose();
    }

    private static Vec3 localCameraPos(BlockPos origin) {
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        return new Vec3(
                camera.x - (origin.getX() + 0.5D),
                camera.y - origin.getY(),
                camera.z - (origin.getZ() + 0.5D));
    }

    @Override
    public boolean shouldRenderOffScreen(RiftMechanicalAltarBlockEntity blockEntity) {
        return false;
    }

    @Override
    public int getViewDistance() {
        return 256;
    }

    @Override
    public AABB getRenderBoundingBox(RiftMechanicalAltarBlockEntity blockEntity) {
        return AABB.ofSize(Vec3.atCenterOf(blockEntity.getBlockPos()), 48.0D, 24.0D, 48.0D);
    }
}
