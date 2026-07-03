package com.arsenalgraft.client.rift;

import com.arsenalgraft.block.RiftMechanicalAltarBlockEntity;
import com.arsenalgraft.rift.RiftRitualPhase;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import com.mojang.math.Axis;

/** Programmatic pump-station renderer for the mechanical rift altar. */
public class RiftMechanicalAltarRenderer implements BlockEntityRenderer<RiftMechanicalAltarBlockEntity> {
    private static final int MAGIC = 0xFF8F6EE8;
    private static final int MAGIC_FLOW = 0xFFD8DCFF;
    private static final int MAGIC_ECHO = 0xFF5D7DFF;
    private static final int BIO = 0xFF7B2633;
    private static final int BIO_TISSUE = 0xFFB86A70;
    private static final int BIO_GREEN = 0xFF76B06A;
    private static final int BIO_DARK = 0xFF5C1830;

    public RiftMechanicalAltarRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(RiftMechanicalAltarBlockEntity altar, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight, int packedOverlay) {
        long gameTime = altar.getLevel() == null ? 0L : altar.getLevel().getGameTime();
        RiftRitualVisualState visual = ClientRiftRitualState.visual(gameTime, partialTick);
        float time = gameTime + partialTick;
        float active = 0.18F + visual.activityLevel() * 0.82F;
        float extraction = Math.max(visual.extractionRate(), active * 0.12F);
        float speed = 2.0F + extraction * 10.0F;
        boolean danger = visual.dangerIntensity() > 0.50F;
        int glow = danger ? RiftCuboidRenderer.DANGER : RiftCuboidRenderer.HEAT;
        int flow = danger ? RiftCuboidRenderer.DANGER : RiftCuboidRenderer.GOLD;

        poseStack.pushPose();
        poseStack.translate(0.5F, 0.0F, 0.5F);
        RiftCuboidRenderer cube = RiftCuboidRenderer.metal(poseStack, buffer, packedLight);
        var side = visual.route().visualSide();
        RiftCorePartLibrary.render(side, cube);
        RiftCoreModelValidation.Metrics coreMetrics = RiftCorePartLibrary.metrics(side);

        int features = switch (side) {
            case MECHANICAL -> {
                renderMechanicalCoreDynamics(poseStack, cube, time, extraction, visual.phase(), danger, flow);
                renderFrame(cube, active, danger);
                renderPumpWheel(poseStack, cube, time, speed, flow);
                renderValves(poseStack, cube, time, extraction, glow);
                renderPressureGauge(cube, extraction, visual.altarIntegrity(), flow);
                renderPipeline(poseStack, cube, time, visual.phase(), extraction, flow);
                yield featureCount(coreMetrics, visual.phase() == RiftRitualPhase.INACTIVE ? 14 : 17);
            }
            case MAGIC -> {
                renderMagicCoreDynamics(poseStack, cube, time, extraction, visual.phase(), danger);
                renderMagicAltar(poseStack, cube, time, extraction, visual.phase(), danger);
                yield featureCount(coreMetrics, visual.phase() == RiftRitualPhase.INACTIVE ? 13 : 16);
            }
            case BIO -> {
                renderBioCoreDynamics(poseStack, cube, time, extraction, visual.phase(), danger,
                        visual.route().id().equals("heterograft"));
                renderBioAltar(poseStack, cube, time, extraction, visual.phase(), danger,
                        visual.route().id().equals("heterograft"));
                yield featureCount(coreMetrics, visual.phase() == RiftRitualPhase.INACTIVE ? 12 : 16);
            }
            case HYBRID -> {
                renderHybridCoreDynamics(poseStack, cube, time, extraction, visual.phase(), danger,
                        visual.governorStability());
                renderHybridAltar(poseStack, cube, time, extraction, visual.phase(), danger,
                        visual.governorStability());
                yield featureCount(coreMetrics, visual.phase() == RiftRitualPhase.INACTIVE ? 18 : 22);
            }
        };
        RiftVisualCoverageValidation.recordGlobal(RiftVisualCoverageValidation.Layer.ALTAR,
                visual.route().visualSide(), visual.phase(), features, gameTime);
        recordCoreScale(visual, gameTime);

        poseStack.popPose();
    }

    @Override
    public boolean shouldRenderOffScreen(RiftMechanicalAltarBlockEntity blockEntity) {
        return true;
    }

    private static int featureCount(RiftCoreModelValidation.Metrics metrics, int dynamicFeatures) {
        return dynamicFeatures + (metrics == null ? 0 : metrics.structuralFeatures());
    }

    private static void recordCoreScale(RiftRitualVisualState visual, long gameTime) {
        RiftCoreModelValidation.Metrics metrics = RiftCorePartLibrary.metrics(visual.route().visualSide());
        if (metrics == null) {
            return;
        }
        RiftCoreScaleValidation.recordGlobal(visual.route().visualSide(), visual.phase(),
                metrics.width(), metrics.depth(), metrics.height(), metrics.layerMask(),
                metrics.structuralFeatures(), metrics.silhouetteSignature(),
                metrics.vesselVisibility(), metrics.connectionPorts(), metrics.monolithRisk(), gameTime);
    }

    private static void renderMechanicalCoreDynamics(PoseStack poseStack, RiftCuboidRenderer cube,
                                                     float time, float extraction,
                                                     RiftRitualPhase phase, boolean danger,
                                                     int flowColor) {
        float fill = 0.45F + extraction * 2.35F;
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, danger ? RiftCuboidRenderer.DANGER : flowColor,
                0.0F, 2.10F + fill * 0.5F, 0.0F, 1.08F, fill, 1.08F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, danger ? RiftCuboidRenderer.DANGER : RiftCuboidRenderer.GOLD,
                0.0F, 6.05F, -1.56F, 2.16F, 0.08F, 0.08F);
        poseStack.pushPose();
        poseStack.translate(0.0F, 6.72F, 0.0F);
        poseStack.mulPose(Axis.YP.rotationDegrees(time * (1.5F + extraction * 7.0F)));
        cube.boxAt(RiftCuboidRenderer.IRON, 0.0F, 0.0F, 0.0F, 0.42F, 0.28F, 0.42F);
        for (int i = 0; i < 4; i++) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(i * 90.0F));
            cube.boxAt(RiftCuboidRenderer.STEEL, 0.0F, 0.0F, 1.42F, 0.18F, 0.14F, 2.24F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, danger ? RiftCuboidRenderer.DANGER : flowColor,
                    0.0F, 0.0F, 2.46F, 0.36F, 0.10F, 0.24F);
            poseStack.popPose();
        }
        poseStack.popPose();
        if (phase != RiftRitualPhase.INACTIVE) {
            for (int i = 0; i < 8; i++) {
                float offset = ((time * (0.018F + extraction * 0.055F)) + i * 0.125F) % 1.0F;
                cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, danger ? RiftCuboidRenderer.DANGER : flowColor,
                        -4.18F + offset * 8.36F, 0.66F, -4.36F, 0.16F, 0.10F, 0.16F);
            }
        }
    }

    private static void renderMagicCoreDynamics(PoseStack poseStack, RiftCuboidRenderer cube,
                                                float time, float extraction,
                                                RiftRitualPhase phase, boolean danger) {
        int primary = danger ? 0xFFE04BD8 : MAGIC;
        renderMagicRing(poseStack, cube, time * 0.36F, 3.84F, 2.64F, MAGIC_FLOW, 16);
        renderMagicRing(poseStack, cube, -time * 0.46F, 6.88F, 3.36F, primary, 18);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, primary, 0.0F, 4.35F, 0.0F,
                0.46F, 3.20F + extraction * 0.75F, 0.46F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, MAGIC_FLOW, 0.0F, 4.35F, 0.0F,
                1.30F, 0.16F, 1.30F);
        if (phase != RiftRitualPhase.INACTIVE) {
            for (int i = 0; i < 10; i++) {
                float rise = ((time * (0.012F + extraction * 0.030F)) + i * 0.10F) % 1.0F;
                poseStack.pushPose();
                poseStack.mulPose(Axis.YP.rotationDegrees(i * 36.0F + time * 0.18F));
                cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, MAGIC_FLOW,
                        0.0F, 1.15F + rise * 5.90F, 2.68F, 0.10F, 0.05F, 0.10F);
                poseStack.popPose();
            }
        }
    }

    private static void renderBioCoreDynamics(PoseStack poseStack, RiftCuboidRenderer cube,
                                              float time, float extraction,
                                              RiftRitualPhase phase, boolean danger,
                                              boolean heterograft) {
        float pulse = 0.5F + 0.5F * (float) Math.sin(time * (0.10F + extraction * 0.12F));
        int tissue = heterograft ? 0xFF8E3144 : BIO_TISSUE;
        int vein = danger ? BIO_DARK : tissue;
        float sac = 0.88F + pulse * 0.16F + extraction * 0.12F;
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, danger ? BIO_DARK : tissue,
                0.0F, 4.12F, 0.0F, sac * 1.18F, 2.62F + pulse * 0.30F, sac * 1.18F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, heterograft ? 0xFF4B112B : BIO_GREEN,
                0.0F, 4.12F, 0.0F, sac * 0.44F, 3.22F + extraction * 0.70F, sac * 0.44F);
        if (phase != RiftRitualPhase.INACTIVE) {
            for (int i = 0; i < 10; i++) {
                poseStack.pushPose();
                poseStack.mulPose(Axis.YP.rotationDegrees(i * 36.0F + time * 0.22F));
                float rise = ((time * 0.016F) + i * 0.10F) % 1.0F;
                cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, vein,
                        0.0F, 1.00F + rise * 6.20F, 3.28F, 0.10F, 0.10F, 0.10F);
                poseStack.popPose();
            }
        }
    }

    private static void renderHybridCoreDynamics(PoseStack poseStack, RiftCuboidRenderer cube,
                                                 float time, float extraction,
                                                 RiftRitualPhase phase, boolean danger,
                                                 float governorStability) {
        float stability = Math.max(0.0F, Math.min(1.0F, governorStability));
        float fault = Math.max(0.06F, (danger ? 1.0F : 0.35F) - stability * 0.82F);
        int faultColor = danger && stability < 0.55F ? RiftCuboidRenderer.DANGER : MAGIC_FLOW;
        renderMagicRing(poseStack, cube, time * 0.42F, 5.85F, 3.42F, MAGIC, 18);
        renderMagicRing(poseStack, cube, -time * 0.58F, 7.20F, 2.72F, MAGIC_FLOW, 14);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, BIO_TISSUE,
                0.0F, 4.34F, 0.0F, 1.08F + fault * 0.12F, 1.74F + extraction * 0.40F,
                1.08F + fault * 0.12F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, faultColor,
                0.0F, 4.34F, 0.0F, 0.50F, 2.40F * Math.max(0.35F, extraction), 0.50F);
        for (int i = 0; i < 3; i++) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(i * 120.0F + time * (0.28F + i * 0.12F)));
            int color = i == 0 ? RiftCuboidRenderer.HEAT : i == 1 ? MAGIC : BIO_TISSUE;
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, color,
                    0.0F, 2.25F + i * 1.62F, 3.72F, 0.18F, 0.16F, 4.20F);
            poseStack.popPose();
        }
        if (phase != RiftRitualPhase.INACTIVE) {
            for (int i = 0; i < 9; i++) {
                poseStack.pushPose();
                poseStack.mulPose(Axis.YP.rotationDegrees(i * 40.0F - time * 0.45F));
                cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, faultColor,
                        0.0F, 0.92F + (i % 3) * 1.40F, 4.25F, 0.14F, 0.12F, 0.14F);
                poseStack.popPose();
            }
        }
    }

    private static void renderMechanicalStrongholdCore(PoseStack poseStack, RiftCuboidRenderer cube,
                                                       float time, float extraction,
                                                       RiftRitualPhase phase, boolean danger,
                                                       int flowColor) {
        int frame = danger ? RiftCuboidRenderer.DANGER : RiftCuboidRenderer.IRON_DARK;
        cube.boxAt(RiftCuboidRenderer.IRON_DARK, 0.0F, 0.08F, 0.0F, 9.0F, 0.16F, 9.0F);
        cube.boxAt(RiftCuboidRenderer.STEEL, 0.0F, 0.28F, 4.08F, 8.4F, 0.22F, 0.28F);
        cube.boxAt(RiftCuboidRenderer.STEEL, 0.0F, 0.28F, -4.08F, 8.4F, 0.22F, 0.28F);
        cube.boxAt(RiftCuboidRenderer.STEEL, 4.08F, 0.28F, 0.0F, 0.28F, 0.22F, 8.4F);
        cube.boxAt(RiftCuboidRenderer.STEEL, -4.08F, 0.28F, 0.0F, 0.28F, 0.22F, 8.4F);
        for (int x = -1; x <= 1; x += 2) {
            for (int z = -1; z <= 1; z += 2) {
                cube.boxAt(frame, x * 3.85F, 4.45F, z * 3.85F, 0.22F, 6.80F, 0.22F);
                cube.boxAt(RiftCuboidRenderer.STEEL, x * 3.05F, 3.18F, z * 3.85F, 1.58F, 0.16F, 0.20F);
                cube.boxAt(RiftCuboidRenderer.STEEL, x * 3.85F, 3.18F, z * 3.05F, 0.20F, 0.16F, 1.58F);
                cube.boxAt(RiftCuboidRenderer.STEEL, x * 3.05F, 7.22F, z * 3.85F, 1.58F, 0.14F, 0.18F);
                cube.boxAt(RiftCuboidRenderer.STEEL, x * 3.85F, 7.22F, z * 3.05F, 0.18F, 0.14F, 1.58F);
                cube.boxAt(frame, x * 3.85F, 8.46F, z * 3.85F, 0.12F, 1.55F, 0.12F);
                cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, danger ? RiftCuboidRenderer.DANGER : flowColor,
                        x * 3.85F, 8.96F, z * 3.85F, 0.36F, 0.10F, 0.36F);
            }
        }

        float fillHeight = 1.20F + extraction * 3.20F;
        for (int x = -1; x <= 1; x += 2) {
            for (int z = -1; z <= 1; z += 2) {
                cube.boxAt(RiftCuboidRenderer.IRON, x * 1.45F, 3.95F, z * 1.45F,
                        0.14F, 4.10F, 0.14F);
            }
        }
        cube.boxAt(RiftCuboidRenderer.IRON, 0.0F, 1.72F, 1.45F, 2.90F, 0.18F, 0.18F);
        cube.boxAt(RiftCuboidRenderer.IRON, 0.0F, 1.72F, -1.45F, 2.90F, 0.18F, 0.18F);
        cube.boxAt(RiftCuboidRenderer.IRON, 1.45F, 1.72F, 0.0F, 0.18F, 0.18F, 2.90F);
        cube.boxAt(RiftCuboidRenderer.IRON, -1.45F, 1.72F, 0.0F, 0.18F, 0.18F, 2.90F);
        cube.boxAt(RiftCuboidRenderer.IRON, 0.0F, 6.18F, 1.45F, 2.90F, 0.18F, 0.18F);
        cube.boxAt(RiftCuboidRenderer.IRON, 0.0F, 6.18F, -1.45F, 2.90F, 0.18F, 0.18F);
        cube.boxAt(RiftCuboidRenderer.IRON, 1.45F, 6.18F, 0.0F, 0.18F, 0.18F, 2.90F);
        cube.boxAt(RiftCuboidRenderer.IRON, -1.45F, 6.18F, 0.0F, 0.18F, 0.18F, 2.90F);
        renderSquareFrame(cube, 2.30F, 1.62F, 0.14F, RiftCuboidRenderer.IRON);
        renderSquareFrame(cube, 4.02F, 1.72F, 0.12F, RiftCuboidRenderer.STEEL);
        renderSquareFrame(cube, 5.72F, 1.62F, 0.14F, RiftCuboidRenderer.IRON);
        for (int x = -1; x <= 1; x += 2) {
            for (int z = -1; z <= 1; z += 2) {
                cube.boxAt(RiftCuboidRenderer.IRON_DARK, x * 1.62F, 4.00F, z * 1.62F,
                        0.16F, 3.40F, 0.16F);
            }
        }
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, flowColor, 0.0F,
                2.28F + fillHeight * 0.5F, 0.0F, 2.72F, fillHeight, 2.72F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, danger ? RiftCuboidRenderer.DANGER : flowColor,
                0.0F, 4.02F, -1.74F, 3.12F, 0.14F, 0.12F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, danger ? RiftCuboidRenderer.DANGER : flowColor,
                1.74F, 4.02F, 0.0F, 0.12F, 0.14F, 3.12F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, danger ? RiftCuboidRenderer.DANGER : RiftCuboidRenderer.GOLD,
                0.0F, 6.02F, -1.56F, 2.42F, 0.10F, 0.10F);

        for (Direction direction : Direction.Plane.HORIZONTAL) {
            float dx = direction.getStepX();
            float dz = direction.getStepZ();
            boolean xAxis = direction.getAxis() == Direction.Axis.X;
            float sx = xAxis ? 0.82F : 1.08F;
            float sz = xAxis ? 1.08F : 0.82F;
            float fill = 0.52F + extraction * 2.16F;
            if (xAxis) {
                cube.boxAt(RiftCuboidRenderer.IRON_DARK, dx * 2.42F, 3.72F, 0.58F,
                        0.16F, 3.38F, 0.12F);
                cube.boxAt(RiftCuboidRenderer.IRON_DARK, dx * 2.42F, 3.72F, -0.58F,
                        0.16F, 3.38F, 0.12F);
                cube.boxAt(RiftCuboidRenderer.STEEL, dx * 2.82F, 3.72F, 0.0F,
                        0.12F, 3.08F, 1.02F);
            } else {
                cube.boxAt(RiftCuboidRenderer.IRON_DARK, 0.58F, 3.72F, dz * 2.42F,
                        0.12F, 3.38F, 0.16F);
                cube.boxAt(RiftCuboidRenderer.IRON_DARK, -0.58F, 3.72F, dz * 2.42F,
                        0.12F, 3.38F, 0.16F);
                cube.boxAt(RiftCuboidRenderer.STEEL, 0.0F, 3.72F, dz * 2.82F,
                        1.02F, 3.08F, 0.12F);
            }
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, flowColor, dx * 2.42F,
                    2.58F + fill * 0.5F, dz * 2.42F, sx * 0.70F, fill, sz * 0.70F);
            cube.boxAt(RiftCuboidRenderer.IRON, dx * 2.42F, 2.00F, dz * 2.42F,
                    sx + 0.30F, 0.18F, sz + 0.30F);
            cube.boxAt(RiftCuboidRenderer.IRON, dx * 2.42F, 5.48F, dz * 2.42F,
                    sx + 0.30F, 0.18F, sz + 0.30F);
            cube.boxAt(RiftCuboidRenderer.STEEL, dx * 1.72F, 3.45F, dz * 1.72F,
                    xAxis ? 1.05F : 0.16F, 0.18F, xAxis ? 0.16F : 1.05F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, flowColor, dx * 1.64F, 3.48F, dz * 1.64F,
                    xAxis ? 0.74F : 0.10F, 0.08F, xAxis ? 0.10F : 0.74F);
        }

        cube.boxAt(RiftCuboidRenderer.IRON_DARK, 0.0F, 3.05F, -4.18F, 2.10F, 1.05F, 0.22F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, flowColor, -0.62F, 3.20F, -4.32F, 0.22F, 0.44F, 0.08F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, danger ? RiftCuboidRenderer.DANGER : RiftCuboidRenderer.GOLD,
                0.0F, 3.26F, -4.32F, 0.40F, 0.10F, 0.08F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, danger ? RiftCuboidRenderer.DANGER : flowColor,
                0.62F, 3.18F, -4.32F, 0.18F, 0.34F, 0.08F);

        for (Direction direction : Direction.Plane.HORIZONTAL) {
            float dx = direction.getStepX();
            float dz = direction.getStepZ();
            cube.boxAt(RiftCuboidRenderer.IRON_DARK, dx * 2.95F, 1.05F, dz * 2.95F,
                    direction.getAxis() == Direction.Axis.X ? 3.10F : 0.34F,
                    0.34F,
                    direction.getAxis() == Direction.Axis.Z ? 3.10F : 0.34F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, flowColor, dx * 3.05F, 1.08F, dz * 3.05F,
                    direction.getAxis() == Direction.Axis.X ? 0.70F : 0.18F,
                    0.13F,
                    direction.getAxis() == Direction.Axis.Z ? 0.70F : 0.18F);
            cube.boxAt(RiftCuboidRenderer.IRON, dx * 4.15F, 1.36F, dz * 4.15F,
                    direction.getAxis() == Direction.Axis.X ? 0.28F : 0.76F,
                    0.80F,
                    direction.getAxis() == Direction.Axis.Z ? 0.28F : 0.76F);
        }

        poseStack.pushPose();
        poseStack.translate(0.0F, 6.72F, 0.0F);
        poseStack.mulPose(Axis.YP.rotationDegrees(time * (1.5F + extraction * 7.0F)));
        cube.boxAt(RiftCuboidRenderer.IRON, 0.0F, 0.0F, 0.0F, 0.50F, 0.32F, 0.50F);
        for (int i = 0; i < 4; i++) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(i * 90.0F));
            cube.boxAt(RiftCuboidRenderer.STEEL, 0.0F, 0.0F, 1.62F, 0.22F, 0.18F, 2.78F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, danger ? RiftCuboidRenderer.DANGER : flowColor,
                    0.0F, 0.0F, 2.90F, 0.46F, 0.12F, 0.32F);
            poseStack.popPose();
        }
        poseStack.popPose();

        if (phase != RiftRitualPhase.INACTIVE) {
            for (int i = 0; i < 6; i++) {
                float offset = ((time * (0.018F + extraction * 0.055F)) + i * 0.17F) % 1.0F;
                cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, danger ? RiftCuboidRenderer.DANGER : flowColor,
                        -4.20F + offset * 8.40F, 0.66F, -4.36F, 0.18F, 0.12F, 0.18F);
                cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, danger ? RiftCuboidRenderer.DANGER : flowColor,
                        4.36F, 0.66F, -4.20F + offset * 8.40F, 0.18F, 0.12F, 0.18F);
            }
        }
    }

    private static void renderMagicStrongholdCore(PoseStack poseStack, RiftCuboidRenderer cube,
                                                  float time, float extraction,
                                                  RiftRitualPhase phase, boolean danger) {
        int primary = danger ? 0xFFE04BD8 : MAGIC;
        cube.boxAt(0xAA201A2A, 0.0F, 0.05F, 0.0F, 8.8F, 0.08F, 8.8F);
        renderMagicRing(poseStack, cube, time * 0.20F, 0.18F, 4.32F, primary, 24);
        renderMagicRing(poseStack, cube, -time * 0.28F, 0.34F, 3.42F, MAGIC_FLOW, 18);
        renderMagicRing(poseStack, cube, time * 0.36F, 6.90F, 3.55F, MAGIC, 18);
        renderMagicRing(poseStack, cube, -time * 0.44F, 8.10F, 2.72F, MAGIC_ECHO, 14);
        for (int i = 0; i < 8; i++) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(i * 45.0F));
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, primary,
                    0.0F, 3.20F, 4.10F, 0.16F, 5.60F, 0.16F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, MAGIC_FLOW,
                    0.0F, 6.05F, 4.10F, 0.50F, 0.08F, 0.50F);
            poseStack.popPose();
        }
        poseStack.pushPose();
        poseStack.translate(0.0F, 4.35F + extraction * 0.30F, 0.0F);
        poseStack.mulPose(Axis.YP.rotationDegrees(time * (0.60F + extraction * 2.8F)));
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, primary, 0.0F, 0.0F, 0.0F,
                2.20F, 2.20F, 2.20F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, MAGIC_FLOW, 0.0F, 0.0F, 0.0F,
                0.72F, 3.10F, 0.72F);
        poseStack.popPose();
        if (phase != RiftRitualPhase.INACTIVE) {
            for (int i = 0; i < 10; i++) {
                float offset = ((time * (0.012F + extraction * 0.030F)) + i * 0.10F) % 1.0F;
                cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, MAGIC_FLOW,
                        -4.20F + offset * 8.40F, 1.05F + offset * 2.30F, 0.0F,
                        0.12F, 0.05F, 0.12F);
            }
        }
    }

    private static void renderBioStrongholdCore(PoseStack poseStack, RiftCuboidRenderer cube,
                                                float time, float extraction,
                                                RiftRitualPhase phase, boolean danger,
                                                boolean heterograft) {
        float pulse = 0.5F + 0.5F * (float) Math.sin(time * (0.10F + extraction * 0.12F));
        int tissue = heterograft ? 0xFF8E3144 : BIO_TISSUE;
        int vein = danger ? BIO_DARK : tissue;
        cube.boxAt(BIO_DARK, 0.0F, 0.08F, 0.0F, 5.40F + pulse * 0.30F, 0.20F, 5.40F + pulse * 0.30F);
        for (int i = 0; i < 12; i++) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(i * 30.0F + (i % 2) * 7.0F));
            float length = 3.20F + (i % 3) * 0.42F + extraction * 0.55F;
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, vein, 0.0F, 0.44F, length * 0.5F,
                    0.12F, 0.12F, length);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, BIO_DARK, 0.0F, 2.72F, 3.85F,
                    0.16F, 4.90F + pulse * 0.42F, 0.16F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, tissue, 0.0F, 7.58F, 3.30F,
                    0.42F, 0.14F, 0.90F);
            poseStack.popPose();
        }
        poseStack.pushPose();
        poseStack.translate(0.0F, 4.10F, 0.0F);
        float sac = 1.52F + pulse * 0.22F + extraction * 0.18F;
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, danger ? BIO_DARK : tissue,
                0.0F, 0.0F, 0.0F, sac * 1.24F, 4.80F + pulse * 0.25F, sac * 1.24F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, heterograft ? 0xFF4B112B : BIO_GREEN,
                0.0F, 0.10F, 0.0F, sac * 0.46F, 3.10F + extraction * 0.70F, sac * 0.46F);
        poseStack.popPose();
        if (phase != RiftRitualPhase.INACTIVE) {
            for (int i = 0; i < 8; i++) {
                poseStack.pushPose();
                poseStack.mulPose(Axis.YP.rotationDegrees(i * 45.0F + time * 0.22F));
                float rise = ((time * 0.016F) + i * 0.125F) % 1.0F;
                cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, vein,
                        0.0F, 1.00F + rise * 5.20F, 3.18F, 0.10F, 0.10F, 0.10F);
                poseStack.popPose();
            }
        }
    }

    private static void renderHybridStrongholdCore(PoseStack poseStack, RiftCuboidRenderer cube,
                                                   float time, float extraction,
                                                   RiftRitualPhase phase, boolean danger,
                                                   float governorStability) {
        float stability = Math.max(0.0F, Math.min(1.0F, governorStability));
        int faultColor = danger && stability < 0.55F ? RiftCuboidRenderer.DANGER : MAGIC_FLOW;
        cube.boxAt(RiftCuboidRenderer.IRON_DARK, 0.0F, 0.10F, 0.0F, 9.0F, 0.18F, 9.0F);
        for (int i = 0; i < 3; i++) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(30.0F + i * 120.0F));
            int color = i == 0 ? RiftCuboidRenderer.HEAT : i == 1 ? MAGIC_FLOW : BIO_TISSUE;
            cube.boxAt(RiftCuboidRenderer.IRON_DARK, 0.0F, 4.35F, 3.92F, 0.34F, 7.55F, 0.34F);
            cube.boxAt(RiftCuboidRenderer.STEEL, 0.0F, 2.15F, 1.95F, 0.22F, 0.20F, 3.90F);
            cube.boxAt(RiftCuboidRenderer.STEEL, 0.0F, 5.02F, 1.82F, 0.20F, 0.18F, 3.64F);
            cube.boxAt(RiftCuboidRenderer.IRON_DARK, 0.0F, 7.36F, 1.62F, 0.18F, 0.16F, 3.24F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, color, 0.0F, 4.16F, 3.96F,
                    0.86F, 0.12F, 0.20F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, color, 0.0F, 7.92F, 3.96F,
                    0.62F, 0.12F, 0.46F);
            poseStack.popPose();
        }
        renderMagicRing(poseStack, cube, time * 0.42F, 5.85F, 3.50F, MAGIC, 18);
        renderMagicRing(poseStack, cube, -time * 0.58F, 7.20F, 2.72F, MAGIC_FLOW, 14);
        float pulse = 0.5F + 0.5F * (float) Math.sin(time * (0.10F + extraction * 0.08F));
        renderSquareFrame(cube, 3.10F, 1.76F, 0.12F, RiftCuboidRenderer.STEEL);
        renderSquareFrame(cube, 5.58F, 1.76F, 0.12F, RiftCuboidRenderer.STEEL);
        for (int x = -1; x <= 1; x += 2) {
            for (int z = -1; z <= 1; z += 2) {
                cube.boxAt(RiftCuboidRenderer.IRON_DARK, x * 1.76F, 4.34F, z * 1.76F,
                        0.14F, 2.48F, 0.14F);
            }
        }
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, BIO_TISSUE,
                0.0F, 4.34F, 0.0F, 1.44F + pulse * 0.16F, 1.74F + pulse * 0.22F, 1.44F + pulse * 0.16F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, faultColor,
                0.0F, 4.34F, 0.0F, 0.66F, 2.38F * Math.max(0.35F, extraction), 0.66F);
        for (int i = 0; i < 3; i++) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(i * 120.0F));
            int color = i == 0 ? RiftCuboidRenderer.HEAT : i == 1 ? MAGIC : BIO_TISSUE;
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, color,
                    0.0F, 4.34F, 2.35F, 1.05F, 1.74F, 0.36F);
            cube.boxAt(RiftCuboidRenderer.IRON_DARK, 0.0F, 4.34F, 2.72F, 1.30F, 2.08F, 0.14F);
            poseStack.popPose();
        }
        for (int i = 0; i < 3; i++) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(i * 120.0F + time * (0.28F + i * 0.12F)));
            int color = i == 0 ? RiftCuboidRenderer.HEAT : i == 1 ? MAGIC : BIO_TISSUE;
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, color,
                    0.0F, 2.25F + i * 1.62F, 3.72F, 0.20F, 0.18F, 4.40F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, color,
                    0.0F, 7.95F - i * 0.35F, 2.82F, 0.62F, 0.10F, 0.70F);
            poseStack.popPose();
        }
        if (phase != RiftRitualPhase.INACTIVE) {
            for (int i = 0; i < 9; i++) {
                poseStack.pushPose();
                poseStack.mulPose(Axis.YP.rotationDegrees(i * 40.0F - time * 0.45F));
                cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, faultColor,
                        0.0F, 0.92F + (i % 3) * 1.40F, 4.25F, 0.14F, 0.12F, 0.14F);
                poseStack.popPose();
            }
        }
    }

    private static void renderFrame(RiftCuboidRenderer cube, float active, boolean danger) {
        int frame = danger ? RiftCuboidRenderer.DANGER : RiftCuboidRenderer.IRON;
        cube.boxAt(RiftCuboidRenderer.IRON_DARK, 0.0F, 0.10F, 0.0F, 1.05F, 0.20F, 1.05F);
        cube.boxAt(frame, 0.0F, 0.34F, 0.0F, 0.86F, 0.12F, 0.86F);
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            float dx = direction.getStepX() * 0.42F;
            float dz = direction.getStepZ() * 0.42F;
            float height = 0.52F + active * 0.32F;
            cube.boxAt(RiftCuboidRenderer.STEEL, dx, 0.38F + height * 0.5F, dz,
                    direction.getAxis() == Direction.Axis.X ? 0.14F : 0.18F,
                    height,
                    direction.getAxis() == Direction.Axis.Z ? 0.14F : 0.18F);
        }
        cube.boxAt(RiftCuboidRenderer.IRON, 0.0F, 1.02F, 0.0F, 0.62F, 0.10F, 0.62F);
    }

    private static void renderPumpWheel(PoseStack poseStack, RiftCuboidRenderer cube,
                                        float time, float speed, int flowColor) {
        poseStack.pushPose();
        poseStack.translate(0.0F, 1.12F, 0.0F);
        poseStack.mulPose(Axis.YP.rotationDegrees(time * speed * 8.0F));
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, flowColor, 0.0F, 0.0F, 0.0F,
                0.24F, 0.18F, 0.24F);
        for (int i = 0; i < 4; i++) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(i * 90.0F));
            cube.boxAt(RiftCuboidRenderer.STEEL, 0.0F, 0.0F, 0.28F, 0.10F, 0.10F, 0.48F);
            cube.boxAt(flowColor, 0.0F, 0.0F, 0.52F, 0.18F, 0.08F, 0.12F);
            poseStack.popPose();
        }
        poseStack.popPose();
    }

    private static void renderValves(PoseStack poseStack, RiftCuboidRenderer cube,
                                     float time, float extraction, int glowColor) {
        for (int i = 0; i < 4; i++) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(i * 90.0F));
            float pulse = (float) ((Math.sin(time * 0.16F + i * 0.8F) + 1.0F) * 0.5F);
            float lift = 0.04F + pulse * extraction * 0.14F;
            cube.boxAt(RiftCuboidRenderer.IRON_DARK, 0.0F, 0.74F, 0.54F, 0.24F, 0.12F, 0.18F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, glowColor, 0.0F, 0.78F + lift, 0.54F,
                    0.30F, 0.07F, 0.24F);
            poseStack.popPose();
        }
    }

    private static void renderPressureGauge(RiftCuboidRenderer cube, float extraction,
                                            float integrity, int flowColor) {
        cube.boxAt(RiftCuboidRenderer.IRON_DARK, -0.54F, 0.78F, -0.36F, 0.12F, 0.74F, 0.12F);
        cube.boxAt(RiftCuboidRenderer.GLASS, -0.54F, 0.78F, -0.36F, 0.06F, 0.64F, 0.06F);
        float height = 0.08F + extraction * 0.54F;
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, flowColor, -0.54F,
                0.49F + height * 0.5F, -0.36F, 0.07F, height, 0.07F);
        int integrityColor = integrity < 0.55F ? RiftCuboidRenderer.DANGER : RiftCuboidRenderer.GOLD;
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, integrityColor, 0.54F, 0.48F, -0.36F,
                0.10F, 0.12F + integrity * 0.42F, 0.10F);
    }

    private static void renderPipeline(PoseStack poseStack, RiftCuboidRenderer cube, float time,
                                       RiftRitualPhase phase, float extraction, int flowColor) {
        cube.boxAt(RiftCuboidRenderer.IRON_DARK, 0.70F, 0.42F, 0.0F, 0.72F, 0.14F, 0.18F);
        cube.boxAt(RiftCuboidRenderer.IRON_DARK, 1.34F, 0.42F, 0.0F, 0.72F, 0.14F, 0.18F);
        if (phase == RiftRitualPhase.INACTIVE) {
            return;
        }
        boolean blocked = phase == RiftRitualPhase.CRITICAL && extraction > 0.85F;
        for (int i = 0; i < 4; i++) {
            float offset = ((time * (0.02F + extraction * 0.04F)) + i * 0.25F) % 1.0F;
            float x = blocked ? 2.04F - offset * 1.55F : 0.52F + offset * 1.55F;
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, blocked ? RiftCuboidRenderer.DANGER : flowColor,
                    x, 0.43F, 0.0F, blocked ? 0.22F : 0.16F, 0.08F, 0.10F);
        }
        if (blocked) {
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftCuboidRenderer.DANGER,
                    1.10F, 0.45F, 0.0F, 0.10F, 0.34F, 0.24F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftCuboidRenderer.DANGER,
                    1.72F, 0.45F, 0.0F, 0.10F, 0.34F, 0.24F);
        }
    }

    private static void renderMagicAltar(PoseStack poseStack, RiftCuboidRenderer cube, float time,
                                         float extraction, RiftRitualPhase phase, boolean danger) {
        int dangerColor = danger ? 0xFFE04BD8 : MAGIC;
        cube.boxAt(0xFF201A2A, 0.0F, 0.08F, 0.0F, 1.32F, 0.14F, 1.32F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, danger ? 0x55301938 : 0x55302A58,
                0.0F, 0.17F, 0.0F, 1.16F, 0.04F, 1.16F);
        renderMagicRing(poseStack, cube, time * 0.55F, 0.24F, 0.84F, MAGIC, 10);
        renderMagicRing(poseStack, cube, -time * 0.72F, 0.36F, 0.62F, MAGIC_FLOW, 8);
        renderMagicRing(poseStack, cube, time * 0.34F + 30.0F, 0.50F, 0.42F, MAGIC_ECHO, 6);

        poseStack.pushPose();
        poseStack.translate(0.0F, 1.12F + extraction * 0.18F, 0.0F);
        poseStack.mulPose(Axis.YP.rotationDegrees(time * (1.3F + extraction * 5.0F)));
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, dangerColor, 0.0F, 0.0F, 0.0F,
                0.44F, 0.44F, 0.44F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, MAGIC_FLOW, 0.0F, 0.0F, 0.0F,
                0.24F, 0.58F, 0.24F);
        for (int i = 0; i < 3; i++) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(i * 120.0F + time * 0.7F));
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, MAGIC_FLOW, 0.0F, 0.03F, 0.58F,
                    0.50F, 0.050F, 0.24F);
            poseStack.popPose();
        }
        poseStack.popPose();

        for (int i = 0; i < 7; i++) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(i * 51.42F - time * 1.6F));
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, danger ? 0xFFE04BD8 : MAGIC_FLOW,
                    0.0F, 0.62F + i * 0.045F, 0.86F, 0.18F, 0.050F, 0.34F);
            poseStack.popPose();
        }

        if (phase != RiftRitualPhase.INACTIVE) {
            for (int i = 0; i < 6; i++) {
                float offset = ((time * (0.018F + extraction * 0.036F)) + i * 0.25F) % 1.0F;
                cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, MAGIC_FLOW, -1.00F + offset * 2.0F,
                        0.50F + offset * 0.32F, 0.0F, 0.12F, 0.050F, 0.12F);
            }
            for (int i = 0; i < 4; i++) {
                poseStack.pushPose();
                poseStack.mulPose(Axis.YP.rotationDegrees(i * 90.0F + 45.0F));
                cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, danger ? 0xFFE04BD8 : MAGIC,
                        0.0F, 0.76F, 0.76F, 0.07F, 0.76F, 0.07F);
                cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, MAGIC_FLOW,
                        0.0F, 1.17F, 0.76F, 0.20F, 0.05F, 0.20F);
                poseStack.popPose();
            }
        }
    }

    private static void renderBioAltar(PoseStack poseStack, RiftCuboidRenderer cube, float time,
                                       float extraction, RiftRitualPhase phase, boolean danger,
                                       boolean heterograft) {
        float pulse = 0.5F + 0.5F * (float) Math.sin(time * (0.10F + extraction * 0.10F));
        int tissue = heterograft ? 0xFF8E3144 : BIO_TISSUE;
        int vein = danger ? BIO_DARK : tissue;
        cube.boxAt(BIO_DARK, 0.0F, 0.10F, 0.0F, 1.10F, 0.18F, 1.10F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, tissue, 0.0F, 0.25F, 0.0F,
                0.80F + pulse * 0.10F, 0.20F, 0.80F + pulse * 0.10F);

        for (int i = 0; i < 8; i++) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(i * 45.0F));
            float rootLength = 0.58F + extraction * 0.28F + (i % 2) * 0.10F;
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, vein, 0.0F, 0.26F, rootLength * 0.5F,
                    0.08F, 0.08F, rootLength);
            poseStack.translate(0.0F, 0.0F, 0.36F);
            poseStack.mulPose(Axis.ZP.rotationDegrees(i % 2 == 0 ? 18.0F : -18.0F));
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, tissue, 0.0F, 0.64F, 0.0F,
                    0.08F, 0.90F, 0.08F);
            poseStack.popPose();
        }

        poseStack.pushPose();
        poseStack.translate(0.0F, 0.93F, 0.0F);
        float core = 0.28F + pulse * 0.08F + extraction * 0.04F;
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, danger ? BIO_DARK : tissue,
                0.0F, 0.0F, 0.0F, core, core * 0.88F, core);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, heterograft ? 0xFF4B112B : BIO_GREEN,
                0.0F, 0.02F, 0.0F, core * 0.42F, core * 0.42F, core * 0.42F);
        poseStack.popPose();

        if (phase != RiftRitualPhase.INACTIVE) {
            for (int i = 0; i < 5; i++) {
                poseStack.pushPose();
                poseStack.mulPose(Axis.YP.rotationDegrees(i * 72.0F + time * 0.9F));
                float rise = ((time * 0.018F) + i * 0.2F) % 1.0F;
                cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, vein,
                        0.0F, 0.38F + rise * 0.62F, 0.54F, 0.06F, 0.06F, 0.06F);
                poseStack.popPose();
            }
        }
    }

    private static void renderHybridAltar(PoseStack poseStack, RiftCuboidRenderer cube, float time,
                                          float extraction, RiftRitualPhase phase, boolean danger,
                                          float governorStability) {
        float stability = Math.max(0.0F, Math.min(1.0F, governorStability));
        float fault = Math.max(0.06F, (danger ? 1.0F : 0.35F) - stability * 0.82F);
        renderFrame(cube, 0.90F, danger && stability < 0.50F);
        renderMagicRing(poseStack, cube, time * 0.62F, 0.27F, 0.70F, MAGIC, 8);
        renderMagicRing(poseStack, cube, -time * 0.82F + fault * 18.0F, 0.42F, 0.48F, MAGIC_FLOW, 6);
        renderBioAltarCore(poseStack, cube, time, extraction, danger);
        renderHybridGovernorCage(poseStack, cube, time, fault, stability);
        renderPumpWheel(poseStack, cube, time, 4.0F + extraction * 14.0F,
                stability > 0.20F ? MAGIC_FLOW : danger ? RiftCuboidRenderer.DANGER : RiftCuboidRenderer.HEAT);
        renderHybridPhaseSpines(poseStack, cube, time, extraction, fault);
        renderHybridFaultShards(poseStack, cube, time, fault);
        renderHybridStabilizerLock(poseStack, cube, time, stability);
        if (phase != RiftRitualPhase.INACTIVE) {
            renderPipeline(poseStack, cube, time, phase, extraction,
                    stability > 0.20F ? MAGIC_FLOW : danger ? RiftCuboidRenderer.DANGER : MAGIC_FLOW);
        }
    }

    private static void renderHybridGovernorCage(PoseStack poseStack, RiftCuboidRenderer cube,
                                                 float time, float fault, float stability) {
        int hotColor = stability > 0.20F ? MAGIC_FLOW : RiftCuboidRenderer.DANGER;
        for (int i = 0; i < 4; i++) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(45.0F + i * 90.0F));
            float wobble = fault * 0.07F * (float) Math.sin(time * 0.18F + i * 1.4F);
            cube.boxAt(RiftCuboidRenderer.IRON_DARK,
                    wobble, 1.02F, 0.78F, 0.10F, 1.18F, 0.10F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, hotColor,
                    wobble, 1.55F, 0.78F, 0.28F, 0.055F, 0.14F);
            poseStack.popPose();
        }
        for (int i = 0; i < 2; i++) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(i * 90.0F + fault * 20.0F));
            cube.boxAt(RiftCuboidRenderer.IRON_DARK,
                    0.0F, 1.54F, 0.0F, 1.48F, 0.08F, 0.12F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, MAGIC,
                    0.0F, 1.36F, 0.0F, 1.10F, 0.050F, 0.08F);
            poseStack.popPose();
        }
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, hotColor,
                0.0F, 1.68F, 0.0F, 0.18F + fault * 0.10F, 0.42F, 0.18F + fault * 0.10F);
    }

    private static void renderHybridPhaseSpines(PoseStack poseStack, RiftCuboidRenderer cube,
                                                float time, float extraction, float fault) {
        int[] colors = {RiftCuboidRenderer.HEAT, MAGIC, BIO_TISSUE};
        for (int i = 0; i < 3; i++) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(i * 120.0F + time * (0.55F + i * 0.28F)));
            float sway = fault * 0.10F * (float) Math.sin(time * 0.13F + i);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, colors[i],
                    sway, 0.78F + i * 0.06F, 0.68F,
                    0.10F + fault * 0.04F, 0.72F + extraction * 0.22F, 0.10F + fault * 0.04F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, colors[(i + 1) % colors.length],
                    sway, 1.18F + i * 0.04F, 0.68F,
                    0.36F, 0.050F, 0.18F);
            poseStack.popPose();
        }
    }

    private static void renderHybridFaultShards(PoseStack poseStack, RiftCuboidRenderer cube,
                                                float time, float fault) {
        if (fault <= 0.40F) {
            return;
        }
        int[] colors = {RiftCuboidRenderer.DANGER, MAGIC_FLOW, BIO_DARK};
        for (int i = 0; i < 6; i++) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(i * 60.0F - time * 1.7F));
            float y = 1.22F + (i % 3) * 0.12F + 0.06F * (float) Math.sin(time * 0.18F + i);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, colors[i % colors.length],
                    0.0F, y, 0.92F, 0.22F, 0.055F, 0.30F);
            poseStack.popPose();
        }
    }

    private static void renderHybridStabilizerLock(PoseStack poseStack, RiftCuboidRenderer cube,
                                                   float time, float stability) {
        if (stability <= 0.04F) {
            return;
        }
        int lockColor = 0xFF9FD8FF;
        int white = 0xFFD8DCFF;
        float pulse = 0.5F + 0.5F * (float) Math.sin(time * 0.24F);
        for (int i = 0; i < 3; i++) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(i * 120.0F));
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, lockColor,
                    0.0F, 1.30F + i * 0.035F, 0.78F,
                    0.64F * stability, 0.045F, 0.08F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, white,
                    0.0F, 1.02F, 0.54F,
                    0.08F, 0.48F * stability, 0.08F);
            poseStack.popPose();
        }
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, lockColor,
                0.0F, 1.48F, 0.0F,
                0.28F + pulse * 0.06F, 0.055F, 0.28F + pulse * 0.06F);
    }

    private static void renderBioAltarCore(PoseStack poseStack, RiftCuboidRenderer cube, float time,
                                           float extraction, boolean danger) {
        float pulse = 0.5F + 0.5F * (float) Math.sin(time * (0.12F + extraction * 0.10F));
        poseStack.pushPose();
        poseStack.translate(0.0F, 0.88F, 0.0F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, danger ? BIO_DARK : BIO_TISSUE,
                0.0F, 0.0F, 0.0F, 0.22F + pulse * 0.08F, 0.20F + pulse * 0.06F, 0.22F + pulse * 0.08F);
        poseStack.popPose();
    }

    private static void renderMagicRing(PoseStack poseStack, RiftCuboidRenderer cube, float angleOffset,
                                        float y, float radius, int color, int segments) {
        for (int i = 0; i < segments; i++) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(angleOffset + i * (360.0F / segments)));
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, color, 0.0F, y, radius,
                    0.50F, 0.055F, 0.075F);
            poseStack.popPose();
        }
    }

    private static void renderSquareFrame(RiftCuboidRenderer cube, float y, float halfExtent,
                                          float thickness, int color) {
        float length = halfExtent * 2.0F;
        cube.boxAt(color, 0.0F, y, halfExtent, length, thickness, thickness);
        cube.boxAt(color, 0.0F, y, -halfExtent, length, thickness, thickness);
        cube.boxAt(color, halfExtent, y, 0.0F, thickness, thickness, length);
        cube.boxAt(color, -halfExtent, y, 0.0F, thickness, thickness, length);
    }
}
