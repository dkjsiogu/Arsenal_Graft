package com.arsenalgraft.client.rift;

import com.arsenalgraft.block.RiftMechanicalAltarBlockEntity;
import com.arsenalgraft.client.renderer.EnergyVfxPrimitives;
import com.arsenalgraft.rift.RiftDebugPreviewState;
import com.arsenalgraft.rift.RiftRitualPhase;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import com.mojang.math.Axis;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Programmatic renderer for the rift altar visual cores. */
public class RiftMechanicalAltarRenderer implements BlockEntityRenderer<RiftMechanicalAltarBlockEntity> {
    /** 验收录制开关(与 autoshot 同源):生产路径短路 recordGlobal,消除每帧 Frame 分配。 */
    private static final boolean VALIDATION_RECORDING =
            RiftVisualValidationSwitch.recordingEnabled();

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
        // 魔法核心的 billboard 光束端点在 BER 局部坐标系里(原点 = 方块坐标 + (0.5, 0, 0.5),
        // 与上一行 translate 对齐)。相机位置必须转换到同一局部空间再传下去,
        // 否则祭坛远离世界原点时朝向计算错误(光束侧棱化/消失)。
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
        boolean magicModularCore = side == com.arsenalgraft.rift.RiftRitualRoute.VisualSide.MAGIC;
        if (magicModularCore) {
            RiftCorePartLibrary.renderMagicModularCore(poseStack, buffer, packedLight, localCameraPos);
        } else {
            RiftCorePartLibrary.render(side, poseStack, buffer, packedLight);
        }
        RiftCuboidRenderer cube = RiftCuboidRenderer.metal(poseStack, buffer, packedLight);
        RiftCoreModelValidation.Metrics coreMetrics = magicModularCore
                ? RiftCorePartLibrary.magicModularCoreMetrics()
                : RiftCorePartLibrary.metrics(side);

        int features = switch (side) {
            case MECHANICAL -> {
                renderMechanicalCoreDynamics(poseStack, cube, time, extraction, visual.phase(), danger, flow);
                yield featureCount(coreMetrics, visual.phase() == RiftRitualPhase.INACTIVE ? 14 : 17);
            }
            case MAGIC -> {
                RiftMagicVortexRenderer.render(poseStack, buffer, time, extraction,
                        visual.vesselFill(), visual.phase(), danger, localCameraPos);
                RiftMagicCorePrimitiveRenderer.renderCreationStar(poseStack, buffer);
                yield featureCount(coreMetrics, visual.phase() == RiftRitualPhase.INACTIVE ? 10 : 16);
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
        if (VALIDATION_RECORDING) {
            RiftVisualCoverageValidation.recordGlobal(RiftVisualCoverageValidation.Layer.ALTAR,
                    visual.route().visualSide(), visual.phase(), features, gameTime);
            recordCoreScale(visual, coreMetrics, gameTime);
        }

        poseStack.popPose();
    }

    /** 把相机世界坐标转换到本 BER 的局部坐标系(端点所在空间);详见 render 内注释。 */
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

    private static int featureCount(RiftCoreModelValidation.Metrics metrics, int dynamicFeatures) {
        return dynamicFeatures + (metrics == null ? 0 : metrics.structuralFeatures());
    }

    private static void recordCoreScale(RiftRitualVisualState visual, RiftCoreModelValidation.Metrics metrics,
                                        long gameTime) {
        if (metrics == null) {
            return;
        }
        RiftCoreScaleValidation.recordGlobal(visual.route().visualSide(), visual.phase(),
                metrics.width(), metrics.depth(), metrics.height(), metrics.layerMask(),
                metrics.structuralFeatures(), metrics.silhouetteSignature(),
                metrics.vesselVisibility(), metrics.connectionPorts(), metrics.monolithRisk(),
                metrics.groupCount(), metrics.materialCount(), metrics.textureCount(),
                metrics.fineDetailRatio(), metrics.rotatedDetailRatio(), metrics.fullBrightRatio(),
                metrics.dominantTextureRatio(), gameTime);
    }

    private static void renderMechanicalCoreDynamics(PoseStack poseStack, RiftCuboidRenderer cube,
                                                     float time, float extraction,
                                                     RiftRitualPhase phase, boolean danger,
                                                     int flowColor) {
        float pulse = 0.5F + 0.5F * (float) Math.sin(time * (0.16F + extraction * 0.18F));
        int riftColor = danger ? RiftCuboidRenderer.DANGER : flowColor;
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, riftColor,
                0.0F, 4.08F, -0.48F, 6.20F, 0.18F + pulse * 0.10F, 0.18F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftCuboidRenderer.GOLD,
                0.0F, 4.42F + pulse * 0.05F, -0.58F, 5.85F, 0.12F, 0.14F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftCuboidRenderer.GOLD,
                0.0F, 3.74F - pulse * 0.05F, -0.58F, 5.85F, 0.12F, 0.14F);
        for (int i = 0; i < 11; i++) {
            float x = -2.75F + i * 0.55F;
            float stagger = (i % 2 == 0 ? 1.0F : -1.0F) * (0.10F + pulse * 0.04F);
            cube.boxAtRotated(RiftCuboidRenderer.FULL_BRIGHT, i % 3 == 0 ? RiftCuboidRenderer.DANGER : riftColor,
                    x, 4.20F + stagger, -0.68F, 0.0F, 0.0F, i % 2 == 0 ? 24.0F : -24.0F,
                    0.40F, 0.10F, 0.12F);
            cube.boxAtRotated(RiftCuboidRenderer.FULL_BRIGHT, RiftCuboidRenderer.GOLD,
                    x, 3.96F - stagger, -0.68F, 0.0F, 0.0F, i % 2 == 0 ? -24.0F : 24.0F,
                    0.40F, 0.10F, 0.12F);
        }
        for (int side = -1; side <= 1; side += 2) {
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftCuboidRenderer.GOLD,
                    side * 3.05F, 4.08F, -0.62F, 0.12F, 1.22F, 0.12F);
            cube.boxAtRotated(RiftCuboidRenderer.FULL_BRIGHT, riftColor,
                    side * 3.62F, 4.68F, -0.54F, 0.0F, 0.0F, side * 24.0F,
                    1.22F, 0.08F, 0.10F);
            cube.boxAtRotated(RiftCuboidRenderer.FULL_BRIGHT, riftColor,
                    side * 3.62F, 3.48F, -0.54F, 0.0F, 0.0F, side * -24.0F,
                    1.22F, 0.08F, 0.10F);
        }
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, danger ? RiftCuboidRenderer.DANGER : RiftCuboidRenderer.GOLD,
                0.0F, 6.05F, -1.56F, 2.16F, 0.08F, 0.08F);
        if (phase != RiftRitualPhase.INACTIVE) {
            for (int i = 0; i < 14; i++) {
                float offset = ((time * (0.018F + extraction * 0.055F)) + i * 0.071F) % 1.0F;
                cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, danger ? RiftCuboidRenderer.DANGER : flowColor,
                        -4.18F + offset * 8.36F, 0.66F, -4.36F, 0.16F, 0.10F, 0.16F);
            }
        }
    }

    private static void renderMagicCoreDynamics(PoseStack poseStack, RiftCuboidRenderer cube,
                                                float time, float extraction,
                                                float vesselFill,
                                                RiftRitualPhase phase, boolean danger) {
        int primary = danger ? RiftPalette.MAGIC_DANGER : RiftPalette.MAGIC;
        int pressure = phase == RiftRitualPhase.CRITICAL ? RiftCuboidRenderer.DANGER : primary;
        int starAccent = phase == RiftRitualPhase.RETURNING ? RiftPalette.GOVERNOR_BLUE : RiftPalette.MAGIC_CORE_BLUE;
        int starBody = phase == RiftRitualPhase.CRITICAL || phase == RiftRitualPhase.STRAINED
                ? RiftPalette.MAGIC : primary;
        int amber = phase == RiftRitualPhase.CRITICAL || phase == RiftRitualPhase.STRAINED
                ? RiftCuboidRenderer.DANGER : RiftCuboidRenderer.GOLD;
        float pulse = 0.5F + 0.5F * (float) Math.sin(time * (0.13F + extraction * 0.10F));
        float ritualFill = Math.max(0.0F, Math.min(1.0F, vesselFill));
        float fill = switch (phase) {
            case INACTIVE -> 0.06F;
            case PRIMING -> 0.22F;
            case RETURNING -> Math.max(0.18F, Math.max(ritualFill * 0.62F, 0.55F - extraction * 0.28F));
            case STRAINED, CRITICAL -> 0.92F;
            default -> Math.min(0.88F, Math.max(0.24F + extraction * 0.42F, 0.18F + ritualFill * 0.76F));
        };
        float ringJitter = phase == RiftRitualPhase.CRITICAL
                ? 5.0F * (float) Math.sin(time * 0.45F)
                : 0.0F;
        renderMagicStoneRing(poseStack, cube, 8.0F, 0.62F, 5.10F, RiftPalette.MAGIC_DEEP_STONE, 8,
                0.92F, 0.18F, 0.30F);
        renderMagicStoneRing(poseStack, cube, 22.0F, 1.18F, 3.74F, RiftPalette.MAGIC_RUNE_STONE, 6,
                0.86F, 0.14F, 0.24F);
        renderMagicRing(poseStack, cube, time * 0.08F + 4.0F, 0.82F, 5.18F, RiftPalette.MAGIC_ECHO, 8,
                0.70F, 0.074F, 0.10F);
        renderMagicRing(poseStack, cube, -time * 0.14F + 11.0F, 1.70F, 3.54F, RiftPalette.MAGIC_ECHO, 6,
                0.64F, 0.064F, 0.09F);

        renderMagicMonolithicHollowRuneVessel(cube, phase, fill, pulse);
        renderMagicInnerRuneLens(cube, ringJitter, phase, fill);
        renderMagicSideVesselHalo(cube, ringJitter, phase, fill);
        renderMagicIndependentTornPages(poseStack, cube, time, phase, fill);

        poseStack.pushPose();
        poseStack.translate(0.0F, 4.20F + (phase == RiftRitualPhase.RETURNING ? -0.12F : 0.0F), -0.46F);
        poseStack.mulPose(Axis.YP.rotationDegrees(time * (1.2F + extraction * 3.8F)));
        renderMagicVolumetricCreationStar(cube, 0.0F, 0.0F, 0.0F,
                0.62F + fill * 0.10F + pulse * 0.03F, starBody, starAccent,
                phase == RiftRitualPhase.CRITICAL || phase == RiftRitualPhase.STRAINED);
        if (phase == RiftRitualPhase.CRITICAL || phase == RiftRitualPhase.STRAINED) {
            for (int i = 0; i < 6; i++) {
                poseStack.pushPose();
                poseStack.mulPose(Axis.YP.rotationDegrees(i * 60.0F + time * 1.1F));
                cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftCuboidRenderer.DANGER,
                        0.0F, 0.04F, 0.86F, 0.08F, 0.05F, 0.56F);
                poseStack.popPose();
            }
        }
        poseStack.popPose();

        float frontStar = 0.92F + fill * 0.08F + pulse * 0.03F;
        int starViolet = phase == RiftRitualPhase.CRITICAL || phase == RiftRitualPhase.STRAINED
                ? RiftCuboidRenderer.DANGER
                : 0xFFC84DFF;
        int starDeepViolet = phase == RiftRitualPhase.RETURNING ? RiftPalette.MAGIC_ECHO : 0xFF7D36FF;
        renderMagicFrontCrystalStar(cube, frontStar, starViolet,
                phase == RiftRitualPhase.CRITICAL || phase == RiftRitualPhase.STRAINED);
        float capacitySignal = phase == RiftRitualPhase.CRITICAL || phase == RiftRitualPhase.STRAINED
                ? Math.max(fill, ritualFill)
                : Math.max(fill * 0.44F, ritualFill);
        float frontFill = 0.28F + capacitySignal * 1.85F;
        int capacityColor = phase == RiftRitualPhase.CRITICAL || phase == RiftRitualPhase.STRAINED
                ? RiftCuboidRenderer.DANGER
                : phase == RiftRitualPhase.RETURNING ? RiftPalette.MAGIC_ECHO : RiftPalette.MAGIC_FLOW;
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, capacityColor,
                -1.92F, 3.10F + frontFill * 0.5F, -2.02F, 0.08F, frontFill, 0.07F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, capacityColor,
                1.92F, 3.10F + frontFill * 0.5F, -2.02F, 0.08F, frontFill, 0.07F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, phase == RiftRitualPhase.CRITICAL
                        ? RiftCuboidRenderer.DANGER : RiftPalette.MAGIC_CORE_BLUE,
                0.0F, 3.12F + frontFill, -2.04F, 0.78F + capacitySignal * 0.50F, 0.065F, 0.07F);
        if (capacitySignal > 0.20F) {
            int bands = Math.min(4, 2 + (int) (capacitySignal * 3.0F));
            for (int i = 0; i < bands; i++) {
                float step = (i + 1.0F) / (bands + 1.0F);
                float y = 3.14F + frontFill * step;
                float bandWidth = 0.48F + capacitySignal * 0.72F - i * 0.045F;
                cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, i % 2 == 0 ? capacityColor : RiftPalette.MAGIC_CORE_BLUE,
                        0.0F, y, -2.08F, bandWidth, 0.042F, 0.060F);
            }
        }
        if (ritualFill > 0.14F || phase == RiftRitualPhase.CRITICAL || phase == RiftRitualPhase.STRAINED) {
            float visibleFill = phase == RiftRitualPhase.CRITICAL || phase == RiftRitualPhase.STRAINED
                    ? Math.max(0.78F, ritualFill)
                    : Math.max(0.0F, (ritualFill - 0.10F) / 0.90F);
            float fillColumnHeight = 0.34F + visibleFill * 2.34F;
            float fillColumnY = 2.92F + fillColumnHeight * 0.5F;
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_CORE_BLUE,
                    -2.16F, fillColumnY, -2.14F, 0.06F, fillColumnHeight, 0.06F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_CORE_BLUE,
                    2.16F, fillColumnY, -2.14F, 0.06F, fillColumnHeight, 0.06F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_FLOW,
                    0.0F, 2.92F + fillColumnHeight, -2.16F,
                    0.42F + visibleFill * 0.32F, 0.045F, 0.06F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, 0xFFEDEAFF,
                    -2.16F, 2.96F + fillColumnHeight * 0.54F, -2.18F,
                    0.08F, 0.28F + visibleFill * 0.32F, 0.05F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, 0xFFEDEAFF,
                    2.16F, 2.96F + fillColumnHeight * 0.54F, -2.18F,
                    0.08F, 0.28F + visibleFill * 0.32F, 0.05F);
        }

        if (phase.active()) {
            int frontGlyphs = phase == RiftRitualPhase.PRIMING ? 1 : 2;
            for (int i = 0; i < frontGlyphs; i++) {
                float rise = ((time * (phase == RiftRitualPhase.RETURNING ? -0.018F : 0.020F + extraction * 0.036F))
                        + i * 0.078F) % 1.0F;
                if (rise < 0.0F) {
                    rise += 1.0F;
                }
                float y = 1.92F + rise * 3.86F;
                float x = (i % 2 == 0 ? -1.46F : 1.46F) + (float) Math.sin(time * 0.07F + i) * 0.03F;
                float z = -2.20F + rise * 0.24F;
                int glyphColor = phase == RiftRitualPhase.CRITICAL || phase == RiftRitualPhase.STRAINED
                        ? (i % 3 == 0 ? RiftCuboidRenderer.DANGER : RiftPalette.MAGIC_FLOW)
                        : i % 3 == 0 ? RiftPalette.MAGIC_CORE_BLUE : i % 3 == 1 ? RiftPalette.MAGIC_FLOW : RiftPalette.MAGIC_ECHO;
                cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, glyphColor,
                        x, y, z, 0.18F, 0.045F, 0.06F);
                cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, glyphColor,
                        x * 0.74F, y + 0.18F, z + 0.05F, 0.06F, 0.13F, 0.06F);
            }
        }

        for (int i = 0; i < 1; i++) {
            float angle = i * 180.0F + time * 0.035F;
            double radians = Math.toRadians(angle);
            float x = (float) Math.sin(radians) * 1.32F;
            float y = 4.20F + (float) Math.cos(radians) * 1.32F;
            int color = i % 3 == 0 ? RiftPalette.MAGIC_CORE_BLUE : i % 3 == 1 ? RiftPalette.MAGIC_FLOW : RiftPalette.MAGIC_ECHO;
            cube.boxAtRotated(RiftCuboidRenderer.FULL_BRIGHT, color,
                    x, y, -1.38F, 0.0F, 0.0F, -angle, 0.20F, 0.038F, 0.052F);
        }

        if (phase.active()) {
            int glyphs = phase == RiftRitualPhase.PRIMING ? 1 : 1;
            for (int i = 0; i < glyphs; i++) {
                float rise = ((time * (phase == RiftRitualPhase.RETURNING ? -0.018F : 0.018F + extraction * 0.032F))
                        + i * 0.125F) % 1.0F;
                if (rise < 0.0F) {
                    rise += 1.0F;
                }
                poseStack.pushPose();
                poseStack.mulPose(Axis.YP.rotationDegrees(45.0F + i * 90.0F + time * 0.10F));
                float lane = 2.64F;
                cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, phase == RiftRitualPhase.CRITICAL
                                ? RiftCuboidRenderer.DANGER : i % 3 == 0 ? RiftPalette.MAGIC_ECHO : RiftPalette.MAGIC_FLOW,
                        0.0F, 1.05F + rise * 5.70F, lane - rise * 0.48F,
                        0.070F, 0.040F, 0.065F);
                poseStack.popPose();
            }
        }
    }

    private static void renderMagicContinuousRuneVessel(PoseStack poseStack, MultiBufferSource buffer,
                                                        float time, RiftRitualPhase phase, float vesselFill) {
        VertexConsumer consumer = buffer.getBuffer(RenderType.lightning());
        Matrix4f matrix = poseStack.last().pose();
        float fill = Math.max(0.0F, Math.min(1.0F, vesselFill));
        float pulse = 0.5F + 0.5F * (float) Math.sin(time * 0.12F);
        int main = phase == RiftRitualPhase.CRITICAL || phase == RiftRitualPhase.STRAINED
                ? RiftCuboidRenderer.DANGER
                : RiftPalette.MAGIC_FLOW;
        int rim = phase == RiftRitualPhase.RETURNING ? RiftPalette.MAGIC_ECHO : RiftPalette.MAGIC_CORE_BLUE;

        drawEllipseXY(matrix, consumer, 0.0F, 4.20F, -3.18F,
                2.18F, 2.02F, 32, 0xFF1A1024, 0.34F, 0.105F);
        drawEllipseXY(matrix, consumer, 0.0F, 4.20F, -3.22F,
                2.04F, 1.90F, 32, main, 0.82F, 0.040F + pulse * 0.010F);
        drawEllipseXY(matrix, consumer, 0.0F, 4.20F, -3.24F,
                1.36F, 1.30F, 24, rim, 0.70F, 0.028F + fill * 0.010F);

        drawEllipseYZ(matrix, consumer, -2.34F, 4.20F, 0.0F,
                1.56F, 1.18F, 24, 0xFF211532, 0.30F, 0.085F);
        drawEllipseYZ(matrix, consumer, -2.36F, 4.20F, 0.0F,
                1.44F, 1.06F, 24, main, 0.62F, 0.035F);
        drawEllipseYZ(matrix, consumer, 2.34F, 4.20F, 0.0F,
                1.56F, 1.18F, 24, 0xFF211532, 0.30F, 0.085F);
        drawEllipseYZ(matrix, consumer, 2.36F, 4.20F, 0.0F,
                1.44F, 1.06F, 24, main, 0.62F, 0.035F);

        drawBrokenCircleXZ(matrix, consumer, 0.0F, 0.92F, 0.0F,
                5.20F, 28, main, 0.42F, 0.030F, 3);
        drawBrokenCircleXZ(matrix, consumer, 0.0F, 1.42F, 0.0F,
                3.62F, 20, rim, 0.46F, 0.026F, 4);
    }

    private static void drawEllipseXY(Matrix4f matrix, VertexConsumer consumer, float cx, float cy, float z,
                                      float rx, float ry, int segments, int color, float alpha, float width) {
        EnergyVfxPrimitives.GlowColor glow = EnergyVfxPrimitives.argb(color);
        for (int i = 0; i < segments; i++) {
            float a = (float) (Math.PI * 2.0 * i / segments);
            float b = (float) (Math.PI * 2.0 * (i + 1) / segments);
            float ax = cx + (float) Math.sin(a) * rx;
            float ay = cy + (float) Math.cos(a) * ry;
            float bx = cx + (float) Math.sin(b) * rx;
            float by = cy + (float) Math.cos(b) * ry;
            EnergyVfxPrimitives.segmentXY(matrix, consumer, ax, ay, z, bx, by, z,
                    glow, alpha, width);
        }
    }

    private static void drawEllipseYZ(Matrix4f matrix, VertexConsumer consumer, float x, float cy, float cz,
                                      float ry, float rz, int segments, int color, float alpha, float width) {
        EnergyVfxPrimitives.GlowColor glow = EnergyVfxPrimitives.argb(color);
        for (int i = 0; i < segments; i++) {
            float a = (float) (Math.PI * 2.0 * i / segments);
            float b = (float) (Math.PI * 2.0 * (i + 1) / segments);
            float ay = cy + (float) Math.cos(a) * ry;
            float az = cz + (float) Math.sin(a) * rz;
            float by = cy + (float) Math.cos(b) * ry;
            float bz = cz + (float) Math.sin(b) * rz;
            EnergyVfxPrimitives.segmentYZ(matrix, consumer, x, ay, az, x, by, bz,
                    glow, alpha, width);
        }
    }

    private static void drawBrokenCircleXZ(Matrix4f matrix, VertexConsumer consumer, float cx, float y, float cz,
                                           float radius, int segments, int color, float alpha,
                                           float width, int skipEvery) {
        EnergyVfxPrimitives.GlowColor glow = EnergyVfxPrimitives.argb(color);
        for (int i = 0; i < segments; i++) {
            if (skipEvery > 0 && i % skipEvery == skipEvery - 1) {
                continue;
            }
            float a = (float) (Math.PI * 2.0 * i / segments);
            float b = (float) (Math.PI * 2.0 * (i + 1) / segments);
            float ax = cx + (float) Math.sin(a) * radius;
            float az = cz + (float) Math.cos(a) * radius;
            float bx = cx + (float) Math.sin(b) * radius;
            float bz = cz + (float) Math.cos(b) * radius;
            EnergyVfxPrimitives.segmentXZ(matrix, consumer, ax, y, az, bx, y, bz,
                    glow, alpha, width);
        }
    }

    private static void renderMagicMonolithicHollowRuneVessel(RiftCuboidRenderer cube,
                                                              RiftRitualPhase phase,
                                                              float fill, float pulse) {
        int pressureColor = phase == RiftRitualPhase.CRITICAL || phase == RiftRitualPhase.STRAINED
                ? RiftCuboidRenderer.DANGER
                : RiftPalette.MAGIC_VESSEL_RIM;
        float swell = 0.05F + fill * 0.09F + pulse * 0.025F;

        cube.boxAt(RiftPalette.MAGIC_VOID_STONE, 0.0F, 4.20F, -2.52F,
                0.78F, 0.78F, 0.18F);
        cube.boxAt(RiftPalette.MAGIC_DEEP_STONE, 0.0F, 6.00F, -2.32F,
                0.88F, 0.22F + swell * 0.50F, 0.30F);
        cube.boxAt(RiftPalette.MAGIC_DEEP_STONE, 0.0F, 2.40F, -2.32F,
                0.88F, 0.22F + swell * 0.50F, 0.30F);
        cube.boxAt(RiftPalette.MAGIC_AMETHYST_STONE, -1.86F, 4.20F, -2.32F,
                0.20F + swell * 0.45F, 0.92F, 0.30F);
        cube.boxAt(RiftPalette.MAGIC_AMETHYST_STONE, 1.86F, 4.20F, -2.32F,
                0.20F + swell * 0.45F, 0.92F, 0.30F);

        float[][] archBlocks = {
                {-0.72F, 5.62F, -20.0F, 0.42F, 0.22F},
                {-1.22F, 5.34F, -14.0F, 0.36F, 0.20F},
                {-1.66F, 4.88F, -8.0F, 0.34F, 0.20F},
                {0.72F, 5.62F, 20.0F, 0.42F, 0.22F},
                {1.22F, 5.34F, 14.0F, 0.36F, 0.20F},
                {1.66F, 4.88F, 8.0F, 0.34F, 0.20F},
                {-0.72F, 2.78F, 20.0F, 0.42F, 0.22F},
                {-1.22F, 3.06F, 14.0F, 0.36F, 0.20F},
                {-1.66F, 3.52F, 8.0F, 0.34F, 0.20F},
                {0.72F, 2.78F, -20.0F, 0.42F, 0.22F},
                {1.22F, 3.06F, -14.0F, 0.36F, 0.20F},
                {1.66F, 3.52F, -8.0F, 0.34F, 0.20F}
        };
        for (int i = 0; i < archBlocks.length; i++) {
            float[] block = archBlocks[i];
            int stone = i % 4 == 0 ? RiftPalette.MAGIC_AMETHYST_STONE : i % 2 == 0 ? RiftPalette.MAGIC_DEEP_STONE : RiftPalette.MAGIC_RUNE_STONE;
            cube.boxAtRotated(stone, block[0], block[1], -2.38F,
                    0.0F, 0.0F, block[2], block[3], block[4] + swell, 0.36F);
        }

        cube.boxAt(RiftPalette.MAGIC_RUNE_STONE, 0.0F, 4.20F, -0.84F,
                1.28F, 0.12F, 0.20F);
        cube.boxAt(RiftPalette.MAGIC_RUNE_STONE, 0.0F, 4.20F, 0.84F,
                1.28F, 0.12F, 0.20F);
        cube.boxAt(RiftPalette.MAGIC_DEEP_STONE, -2.06F, 4.20F, 0.0F,
                0.16F, 1.08F, 0.28F);
        cube.boxAt(RiftPalette.MAGIC_DEEP_STONE, 2.06F, 4.20F, 0.0F,
                0.16F, 1.08F, 0.28F);
        cube.boxAt(RiftPalette.MAGIC_VOID_STONE, -2.06F, 4.20F, 0.0F,
                0.08F, 0.48F, 0.16F);
        cube.boxAt(RiftPalette.MAGIC_VOID_STONE, 2.06F, 4.20F, 0.0F,
                0.08F, 0.48F, 0.16F);

        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, pressureColor,
                -1.28F, 4.20F, -2.72F, 0.060F, 1.02F, 0.060F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, pressureColor,
                1.28F, 4.20F, -2.72F, 0.060F, 1.02F, 0.060F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_FLOW,
                0.0F, 5.30F, -2.74F, 0.92F, 0.052F, 0.060F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_CORE_BLUE,
                0.0F, 3.10F, -2.74F, 0.92F, 0.052F, 0.060F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, 0xFFEDEAFF,
                0.0F, 4.20F, -2.82F, 0.24F + fill * 0.14F, 0.24F + fill * 0.14F, 0.050F);
    }

    private static void renderMagicIndependentTornPages(PoseStack poseStack, RiftCuboidRenderer cube,
                                                        float time, RiftRitualPhase phase, float fill) {
        if (!phase.active()) {
            return;
        }
        float spread = phase == RiftRitualPhase.CRITICAL || phase == RiftRitualPhase.STRAINED
                ? 0.32F : 0.0F;
        int pageCount = phase == RiftRitualPhase.CRITICAL ? 4 : 3;
        for (int i = 0; i < pageCount; i++) {
            float orbit = i * (360.0F / pageCount) + time * (0.10F + fill * 0.04F);
            float bob = 0.08F * (float) Math.sin(time * 0.16F + i * 0.7F);
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(orbit));
            float lane = 2.72F + (i % 2) * 0.12F + spread;
            float y = 4.26F + (i % 2) * 0.24F + bob;
            float tilt = (i % 2 == 0 ? 12.0F : -14.0F) + (float) Math.sin(time * 0.08F + i) * 4.0F;
            int pageColor = i % 3 == 0 ? 0xFFFFF2D0 : 0xFFE8D8A8;
            cube.boxAtRotated(pageColor, 0.0F, y, lane,
                    0.0F, 0.0F, tilt, 0.42F, 0.030F, 0.52F);
            cube.boxAtRotated(RiftCuboidRenderer.GOLD, -0.10F, y - 0.010F, lane + 0.010F,
                    0.0F, 0.0F, tilt, 0.055F, 0.032F, 0.48F);
            cube.boxAtRotated(RiftCuboidRenderer.FULL_BRIGHT,
                    i % 2 == 0 ? RiftPalette.MAGIC_FLOW : RiftPalette.MAGIC_ECHO,
                    0.06F, y + 0.014F, lane - 0.24F,
                    0.0F, 0.0F, tilt, 0.11F, 0.028F, 0.032F);
            if (phase == RiftRitualPhase.CRITICAL && i % 3 == 0) {
                cube.boxAtRotated(RiftPalette.MAGIC_VOID_STONE, 0.11F, y + 0.002F, lane + 0.13F,
                        0.0F, 0.0F, tilt, 0.050F, 0.026F, 0.060F);
            }
            poseStack.popPose();
        }
    }

    private static void renderMagicStableOctagonalHollowVessel(RiftCuboidRenderer cube, float ringJitter,
                                                               RiftRitualPhase phase, float fill) {
        int pressureColor = phase == RiftRitualPhase.CRITICAL || phase == RiftRitualPhase.STRAINED
                ? RiftCuboidRenderer.DANGER
                : RiftPalette.MAGIC_VESSEL_RIM;
        float phaseOffset = ringJitter * 0.05F;
        float pulseFill = 0.02F + fill * 0.06F;

        for (int i = 0; i < 16; i++) {
            if (i % 4 == 1 || i % 4 == 3) {
                continue;
            }
            float angle = i * 22.5F + phaseOffset;
            double radians = Math.toRadians(angle);
            float x = (float) Math.sin(radians) * 1.96F;
            float y = 4.20F + (float) Math.cos(radians) * 1.88F;
            int stone = i % 4 == 0 ? RiftPalette.MAGIC_AMETHYST_STONE : i % 4 == 2 ? RiftPalette.MAGIC_DEEP_STONE : RiftPalette.MAGIC_RUNE_STONE;
            cube.boxAtRotated(stone, x, y, -2.62F,
                    0.0F, 0.0F, -angle,
                    i % 4 == 0 ? 0.72F : 0.56F,
                    0.24F + pulseFill, 0.34F);
            if (i % 4 == 0) {
                cube.boxAtRotated(RiftCuboidRenderer.FULL_BRIGHT, pressureColor,
                        x * 0.90F, 4.20F + (y - 4.20F) * 0.90F, -2.96F,
                        0.0F, 0.0F, -angle,
                        0.36F + fill * 0.08F, 0.060F, 0.070F);
            }
        }

        for (int i = 0; i < 8; i++) {
            float angle = i * 45.0F + 22.5F - phaseOffset * 0.5F;
            double radians = Math.toRadians(angle);
            float x = (float) Math.sin(radians) * 1.36F;
            float y = 4.20F + (float) Math.cos(radians) * 1.34F;
            int color = i % 2 == 0 ? RiftPalette.MAGIC_CORE_BLUE : RiftPalette.MAGIC_FLOW;
            cube.boxAtRotated(RiftCuboidRenderer.FULL_BRIGHT, color,
                    x, y, -2.86F, 0.0F, 0.0F, -angle,
                    0.30F + fill * 0.08F, 0.042F, 0.060F);
        }

        cube.boxAt(RiftPalette.MAGIC_VOID_STONE, 0.0F, 4.20F, -2.78F,
                0.78F, 0.78F, 0.12F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, 0xFFEDEAFF,
                0.0F, 4.20F, -2.98F, 0.26F + fill * 0.10F, 0.26F + fill * 0.10F, 0.050F);
    }

    private static void renderMagicUnifiedHollowVesselBody(RiftCuboidRenderer cube,
                                                           RiftRitualPhase phase, float fill) {
        int pressureColor = phase == RiftRitualPhase.CRITICAL || phase == RiftRitualPhase.STRAINED
                ? RiftCuboidRenderer.DANGER
                : RiftPalette.MAGIC_VESSEL_RIM;
        float swell = fill * 0.08F;

        cube.boxAt(RiftPalette.MAGIC_VOID_STONE, 0.0F, 4.20F, -2.70F,
                0.86F, 0.86F, 0.18F);
        cube.boxAt(RiftPalette.MAGIC_DEEP_STONE, 0.0F, 6.08F, -2.54F,
                1.96F, 0.46F + swell, 0.44F);
        cube.boxAt(RiftPalette.MAGIC_DEEP_STONE, 0.0F, 2.32F, -2.54F,
                1.96F, 0.46F + swell, 0.44F);
        cube.boxAt(RiftPalette.MAGIC_RUNE_STONE, -2.18F, 4.20F, -2.54F,
                0.46F + swell, 1.82F, 0.44F);
        cube.boxAt(RiftPalette.MAGIC_RUNE_STONE, 2.18F, 4.20F, -2.54F,
                0.46F + swell, 1.82F, 0.44F);

        float[][] blocks = {
                {-1.46F, 5.72F, -34.0F}, {1.46F, 5.72F, 34.0F},
                {-1.46F, 2.68F, 34.0F}, {1.46F, 2.68F, -34.0F},
                {-2.04F, 5.00F, -12.0F}, {2.04F, 5.00F, 12.0F},
                {-2.04F, 3.40F, 12.0F}, {2.04F, 3.40F, -12.0F}
        };
        for (int i = 0; i < blocks.length; i++) {
            float[] block = blocks[i];
            int stone = i % 3 == 0 ? RiftPalette.MAGIC_AMETHYST_STONE : i % 3 == 1 ? RiftPalette.MAGIC_RUNE_STONE : RiftPalette.MAGIC_DEEP_STONE;
            cube.boxAtRotated(stone, block[0], block[1], -2.62F,
                    0.0F, 0.0F, block[2], 1.02F, 0.36F + swell, 0.42F);
        }

        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, pressureColor,
                -1.68F, 4.20F, -2.88F, 0.090F, 1.44F, 0.090F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, pressureColor,
                1.68F, 4.20F, -2.88F, 0.090F, 1.44F, 0.090F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_FLOW,
                0.0F, 5.52F, -2.88F, 1.26F, 0.082F, 0.090F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_CORE_BLUE,
                0.0F, 2.88F, -2.88F, 1.26F, 0.082F, 0.090F);
    }

    private static void renderMagicVolumetricCreationStar(RiftCuboidRenderer cube, float x, float y, float z,
                                                          float scale, int deepColor, int coreColor,
                                                          boolean cracked) {
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, deepColor, x, y, z + 0.18F,
                scale * 0.28F, scale * 0.28F, scale * 0.34F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, coreColor, x, y, z - 0.02F,
                scale * 0.20F, scale * 0.20F, scale * 0.50F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_CORE_BLUE, x, y, z - 0.28F,
                scale * 0.14F, scale * 0.14F, scale * 0.28F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, 0xFFFFE6FF, x, y, z - 0.46F,
                scale * 0.07F, scale * 0.07F, scale * 0.10F);

        for (int i = 0; i < 8; i++) {
            float angle = i * 45.0F;
            int shardColor = i % 3 == 0 ? RiftPalette.MAGIC_CORE_BLUE : i % 3 == 1 ? coreColor : RiftPalette.MAGIC_ECHO;
            float length = scale * (i % 2 == 0 ? 0.98F : 0.72F);
            cube.boxAtRotated(RiftCuboidRenderer.FULL_BRIGHT, shardColor,
                    x, y, z - 0.18F, 0.0F, 0.0F, angle,
                    length, scale * 0.045F, scale * 0.080F);
            cube.boxAtRotated(RiftCuboidRenderer.FULL_BRIGHT, i % 2 == 0 ? 0xFFFFE6FF : RiftPalette.MAGIC_FLOW,
                    x, y, z - 0.34F, 0.0F, 0.0F, angle + 22.5F,
                    scale * 0.46F, scale * 0.030F, scale * 0.054F);
        }
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_ECHO, x, y, z + 0.38F,
                scale * 0.11F, scale * 0.11F, scale * 0.72F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_FLOW, x, y, z - 0.02F,
                scale * 0.08F, scale * 0.66F, scale * 0.08F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_FLOW, x, y, z - 0.02F,
                scale * 0.66F, scale * 0.08F, scale * 0.08F);
        if (cracked) {
            cube.boxAtRotated(RiftCuboidRenderer.FULL_BRIGHT, RiftCuboidRenderer.DANGER,
                    x - scale * 0.08F, y + scale * 0.10F, z - 0.58F,
                    0.0F, 0.0F, 18.0F, scale * 0.54F, scale * 0.036F, scale * 0.045F);
            cube.boxAtRotated(RiftCuboidRenderer.FULL_BRIGHT, RiftCuboidRenderer.DANGER,
                    x + scale * 0.10F, y - scale * 0.08F, z - 0.56F,
                    0.0F, 0.0F, -32.0F, scale * 0.38F, scale * 0.032F, scale * 0.045F);
        }
    }

    private static void renderMagicFrontCrystalStar(RiftCuboidRenderer cube, float scale, int coreColor,
                                                    boolean cracked) {
        float z = -3.16F;
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, coreColor,
                0.0F, 4.20F, z + 0.20F, scale * 0.22F, scale * 0.22F, scale * 0.30F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_ECHO,
                0.0F, 4.20F, z + 0.00F, scale * 0.17F, scale * 0.17F, scale * 0.36F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, 0xFFFFE6FF,
                0.0F, 4.20F, z - 0.22F, scale * 0.10F, scale * 0.10F, scale * 0.20F);
        for (int i = 0; i < 8; i++) {
            float angle = i * 45.0F;
            double radians = Math.toRadians(angle);
            float x = (float) Math.sin(radians) * scale * 0.62F;
            float y = 4.20F + (float) Math.cos(radians) * scale * 0.62F;
            int ringColor = i % 4 == 0 ? 0xFFFFE6FF : i % 2 == 0 ? RiftPalette.MAGIC_CORE_BLUE : RiftPalette.MAGIC_FLOW;
            cube.boxAtRotated(RiftCuboidRenderer.FULL_BRIGHT, ringColor,
                    x, y, z - 0.12F, 0.0F, 0.0F, -angle,
                    scale * 0.18F, scale * 0.030F, scale * 0.050F);
        }
        for (int i = 0; i < 8; i++) {
            float angle = i * 45.0F;
            boolean cardinal = i % 2 == 0;
            int color = cardinal ? coreColor : RiftPalette.MAGIC_CORE_BLUE;
            cube.boxAtRotated(RiftCuboidRenderer.FULL_BRIGHT, color,
                    0.0F, 4.20F, z, 0.0F, 0.0F, angle,
                    scale * (cardinal ? 0.76F : 0.58F), scale * 0.060F, scale * 0.105F);
            cube.boxAtRotated(RiftCuboidRenderer.FULL_BRIGHT, cardinal ? 0xFFFFE6FF : RiftPalette.MAGIC_FLOW,
                    0.0F, 4.20F, z - 0.08F, 0.0F, 0.0F, angle + 22.5F,
                    scale * (cardinal ? 0.36F : 0.28F), scale * 0.034F, scale * 0.058F);
        }
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, 0xFFFFE6FF,
                0.0F, 4.20F, z - 0.38F, scale * 0.050F, scale * 0.050F, scale * 0.070F);
        if (cracked) {
            cube.boxAtRotated(RiftCuboidRenderer.FULL_BRIGHT, RiftCuboidRenderer.DANGER,
                    -0.06F, 4.30F, z - 0.18F, 0.0F, 0.0F, 18.0F,
                    scale * 0.54F, scale * 0.028F, scale * 0.038F);
        }
    }

    private static void renderMagicReadableHollowVessel(RiftCuboidRenderer cube, float ringJitter,
                                                        RiftRitualPhase phase, float fill) {
        int pressureColor = phase == RiftRitualPhase.CRITICAL || phase == RiftRitualPhase.STRAINED
                ? RiftCuboidRenderer.DANGER
                : RiftPalette.MAGIC_VESSEL_RIM;
        for (int i = 0; i < 12; i++) {
            float angle = i * 30.0F + ringJitter * 0.04F;
            double radians = Math.toRadians(angle);
            float x = (float) Math.sin(radians) * 2.04F;
            float y = 4.20F + (float) Math.cos(radians) * 2.02F;
            float z = -2.72F + (float) Math.cos(radians) * 0.42F;
            int stone = i % 3 == 0 ? RiftPalette.MAGIC_AMETHYST_STONE : i % 3 == 1 ? RiftPalette.MAGIC_RUNE_STONE : RiftPalette.MAGIC_DEEP_STONE;
            cube.boxAtRotated(stone, x, y, z, 0.0F, 0.0F, -angle,
                    i % 3 == 0 ? 0.56F : 0.46F, 0.20F, 0.18F);
            if (i % 3 != 1) {
                cube.boxAtRotated(RiftCuboidRenderer.FULL_BRIGHT, i % 2 == 0 ? pressureColor : RiftPalette.MAGIC_CORE_BLUE,
                        x * 0.88F, 4.20F + (y - 4.20F) * 0.88F, z - 0.08F,
                        0.0F, 0.0F, -angle, 0.34F + fill * 0.05F, 0.055F, 0.062F);
            }
        }
        cube.boxAt(RiftPalette.MAGIC_VOID_STONE, 0.0F, 4.20F, -2.58F,
                0.84F, 0.84F, 0.10F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_ECHO,
                -1.62F, 4.20F, -2.94F, 0.060F, 1.22F, 0.060F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_ECHO,
                1.62F, 4.20F, -2.94F, 0.060F, 1.22F, 0.060F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_FLOW,
                0.0F, 5.42F, -2.94F, 1.12F, 0.052F, 0.060F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_FLOW,
                0.0F, 2.98F, -2.94F, 1.12F, 0.052F, 0.060F);
    }

    private static void renderMagicContinuousHollowVesselMass(RiftCuboidRenderer cube,
                                                              RiftRitualPhase phase, float fill) {
        int pressureColor = phase == RiftRitualPhase.CRITICAL || phase == RiftRitualPhase.STRAINED
                ? RiftCuboidRenderer.DANGER
                : RiftPalette.MAGIC_VESSEL_RIM;
        float swell = 0.04F + fill * 0.08F;

        cube.boxAt(RiftPalette.MAGIC_VOID_STONE, 0.0F, 4.20F, -2.36F,
                1.42F, 1.42F, 0.16F);
        cube.boxAt(RiftPalette.MAGIC_DEEP_STONE, 0.0F, 6.08F, -2.24F,
                1.76F, 0.34F + swell, 0.34F);
        cube.boxAt(RiftPalette.MAGIC_DEEP_STONE, 0.0F, 2.32F, -2.24F,
                1.76F, 0.34F + swell, 0.34F);
        cube.boxAt(RiftPalette.MAGIC_RUNE_STONE, -2.08F, 4.20F, -2.24F,
                0.34F + swell, 1.76F, 0.34F);
        cube.boxAt(RiftPalette.MAGIC_RUNE_STONE, 2.08F, 4.20F, -2.24F,
                0.34F + swell, 1.76F, 0.34F);

        float[][] arch = {
                {-1.38F, 5.58F, -38.0F}, {1.38F, 5.58F, 38.0F},
                {-1.38F, 2.82F, 38.0F}, {1.38F, 2.82F, -38.0F},
                {-2.08F, 4.88F, -12.0F}, {2.08F, 4.88F, 12.0F},
                {-2.08F, 3.52F, 12.0F}, {2.08F, 3.52F, -12.0F}
        };
        for (int i = 0; i < arch.length; i++) {
            float[] block = arch[i];
            int stone = i % 3 == 0 ? RiftPalette.MAGIC_AMETHYST_STONE : i % 3 == 1 ? RiftPalette.MAGIC_RUNE_STONE : RiftPalette.MAGIC_DEEP_STONE;
            cube.boxAtRotated(stone, block[0], block[1], -2.28F,
                    0.0F, 0.0F, block[2], 0.76F, 0.28F + swell, 0.32F);
        }

        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, pressureColor,
                -1.58F, 4.20F, -2.58F, 0.075F, 1.36F, 0.080F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, pressureColor,
                1.58F, 4.20F, -2.58F, 0.075F, 1.36F, 0.080F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_FLOW,
                0.0F, 5.46F, -2.58F, 1.18F, 0.070F, 0.080F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_CORE_BLUE,
                0.0F, 2.94F, -2.58F, 1.18F, 0.070F, 0.080F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, 0xFFEDEAFF,
                0.0F, 4.20F, -2.64F, 0.18F + fill * 0.12F, 0.18F + fill * 0.12F, 0.060F);
    }

    private static void renderMagicDominantVesselVolume(RiftCuboidRenderer cube, float pulse,
                                                        RiftRitualPhase phase, float fill) {
        int pressureColor = phase == RiftRitualPhase.CRITICAL || phase == RiftRitualPhase.STRAINED
                ? RiftCuboidRenderer.DANGER
                : RiftPalette.MAGIC_VESSEL_RIM;
        float breathe = 0.06F + pulse * 0.06F + fill * 0.08F;

        for (int i = 0; i < 18; i++) {
            if (i % 6 == 2 || i % 6 == 4) {
                continue;
            }
            float angle = i * 20.0F + 10.0F;
            double radians = Math.toRadians(angle);
            float x = (float) Math.sin(radians) * (2.12F + breathe * 0.16F);
            float y = 4.20F + (float) Math.cos(radians) * (2.12F + breathe * 0.16F);
            int color = i % 3 == 0 ? RiftPalette.MAGIC_ECHO : i % 3 == 1 ? RiftPalette.MAGIC_CORE_BLUE : pressureColor;
            cube.boxAtRotated(RiftCuboidRenderer.FULL_BRIGHT, color,
                    x, y, -2.74F, 0.0F, 0.0F, -angle,
                    0.78F, 0.070F, 0.070F);
        }
        for (int i = 0; i < 12; i++) {
            float angle = i * 30.0F;
            double radians = Math.toRadians(angle);
            float x = (float) Math.sin(radians) * 1.42F;
            float y = 4.20F + (float) Math.cos(radians) * 1.42F;
            int color = i % 2 == 0 ? 0xFFEDEAFF : RiftPalette.MAGIC_CORE_BLUE;
            cube.boxAtRotated(RiftCuboidRenderer.FULL_BRIGHT, color,
                    x, y, -2.84F, 0.0F, 0.0F, -angle,
                    0.38F + fill * 0.06F, 0.050F, 0.060F);
        }
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, 0xFFEDEAFF,
                0.0F, 4.20F, -2.92F, 0.40F + fill * 0.14F, 0.40F + fill * 0.14F, 0.050F);

        for (float sideX : new float[]{-2.56F, 2.56F}) {
            cube.boxAt(RiftPalette.MAGIC_RUNE_STONE, sideX, 4.20F, 0.0F,
                    0.16F, 2.18F + breathe * 0.18F, 0.26F);
            cube.boxAt(RiftPalette.MAGIC_VOID_STONE, sideX, 4.20F, 0.0F,
                    0.10F, 0.88F, 0.18F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, pressureColor, sideX, 5.58F, 0.0F,
                    0.080F, 0.09F, 0.86F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_CORE_BLUE, sideX, 2.82F, 0.0F,
                    0.080F, 0.09F, 0.86F);
            for (int i = 0; i < 4; i++) {
                float angle = 45.0F + i * 90.0F;
                double radians = Math.toRadians(angle);
                float z = (float) Math.sin(radians) * (1.44F + breathe * 0.10F);
                float y = 4.20F + (float) Math.cos(radians) * (1.68F + breathe * 0.12F);
                int color = i % 3 == 0 ? RiftPalette.MAGIC_ECHO : i % 3 == 1 ? RiftPalette.MAGIC_CORE_BLUE : pressureColor;
                cube.boxAtRotated(RiftCuboidRenderer.FULL_BRIGHT, color,
                    sideX, y, z, 90.0F + angle, 0.0F, 0.0F,
                        0.080F, 0.44F, 0.064F);
            }
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, 0xFFEDEAFF,
                    sideX, 4.20F, 0.0F, 0.050F, 0.28F + fill * 0.10F, 0.24F + fill * 0.08F);
        }
    }

    private static void renderMagicHeavyHollowVesselShell(RiftCuboidRenderer cube, float ringJitter,
                                                          RiftRitualPhase phase, float fill) {
        int pressureColor = phase == RiftRitualPhase.CRITICAL || phase == RiftRitualPhase.STRAINED
                ? RiftCuboidRenderer.DANGER
                : RiftPalette.MAGIC_VESSEL_RIM;
        float phaseOffset = ringJitter * 0.05F;

        for (int i = 0; i < 12; i++) {
            if (i % 6 == 1 || i % 6 == 5) {
                continue;
            }
            float angle = i * 30.0F + phaseOffset;
            double radians = Math.toRadians(angle);
            float x = (float) Math.sin(radians) * 2.28F;
            float y = 4.20F + (float) Math.cos(radians) * 2.12F;
            int stone = i % 4 == 0 ? RiftPalette.MAGIC_AMETHYST_STONE : i % 4 == 1 ? RiftPalette.MAGIC_RUNE_STONE : RiftPalette.MAGIC_DEEP_STONE;
            float wide = i % 4 == 0 ? 0.96F : 0.78F;
            cube.boxAtRotated(stone, x, y, -2.68F, 0.0F, 0.0F, -angle,
                    wide + 0.10F, 0.34F, 0.34F);
            if (i % 4 == 0) {
                cube.boxAtRotated(RiftCuboidRenderer.FULL_BRIGHT, pressureColor,
                        x * 0.98F, 4.20F + (y - 4.20F) * 0.98F, -3.04F,
                        0.0F, 0.0F, -angle, wide * 0.42F, 0.085F, 0.080F);
                cube.boxAtRotated(RiftCuboidRenderer.FULL_BRIGHT, pressureColor,
                        x * 0.82F, 4.20F + (y - 4.20F) * 0.82F, -2.92F,
                        0.0F, 0.0F, -angle, 0.36F + fill * 0.06F, 0.060F, 0.070F);
            }
        }

        cube.boxAt(RiftPalette.MAGIC_RUNE_STONE, 0.0F, 6.20F, -2.62F, 1.36F, 0.30F, 0.26F);
        cube.boxAt(RiftPalette.MAGIC_RUNE_STONE, 0.0F, 2.20F, -2.62F, 1.36F, 0.30F, 0.26F);
        cube.boxAt(RiftPalette.MAGIC_DEEP_STONE, -2.28F, 4.20F, -2.58F, 0.28F, 1.54F, 0.24F);
        cube.boxAt(RiftPalette.MAGIC_DEEP_STONE, 2.28F, 4.20F, -2.58F, 0.28F, 1.54F, 0.24F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_CORE_BLUE,
                -1.88F, 4.20F, -3.00F, 0.080F, 1.42F, 0.080F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_CORE_BLUE,
                1.88F, 4.20F, -3.00F, 0.080F, 1.42F, 0.080F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_FLOW,
                0.0F, 5.74F, -3.00F, 1.32F, 0.070F, 0.080F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_FLOW,
                0.0F, 2.66F, -3.00F, 1.32F, 0.070F, 0.080F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC,
                0.0F, 5.96F, -3.08F, 1.04F, 0.105F, 0.085F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC,
                0.0F, 2.44F, -3.08F, 1.04F, 0.105F, 0.085F);

        for (float sideX : new float[]{-2.62F, 2.62F}) {
            cube.boxAt(RiftPalette.MAGIC_RUNE_STONE, sideX, 4.20F, 0.0F, 0.20F, 1.30F, 0.34F);
            cube.boxAt(RiftPalette.MAGIC_DEEP_STONE, sideX, 5.68F, 0.0F, 0.18F, 0.26F, 0.68F);
            cube.boxAt(RiftPalette.MAGIC_DEEP_STONE, sideX, 2.72F, 0.0F, 0.18F, 0.26F, 0.68F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, pressureColor,
                    sideX, 4.20F, -0.92F, 0.070F, 1.04F, 0.070F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_CORE_BLUE,
                    sideX, 4.20F, 0.92F, 0.070F, 1.04F, 0.070F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC,
                    sideX, 5.28F, 0.0F, 0.080F, 0.085F, 0.72F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC,
                    sideX, 3.12F, 0.0F, 0.080F, 0.085F, 0.72F);
        }
    }

    private static void renderMagicForegroundVesselFrame(RiftCuboidRenderer cube, float ringJitter,
                                                         RiftRitualPhase phase, float fill) {
        int pressureColor = phase == RiftRitualPhase.CRITICAL || phase == RiftRitualPhase.STRAINED
                ? RiftCuboidRenderer.DANGER
                : RiftPalette.MAGIC_VESSEL_RIM;

        for (int i = 0; i < 18; i++) {
            if (i % 6 == 2 || i % 6 == 4) {
                continue;
            }
            float angle = i * 20.0F + ringJitter * 0.08F;
            double radians = Math.toRadians(angle);
            float radius = 2.16F + (i % 3 == 0 ? 0.05F : 0.0F);
            float x = (float) Math.sin(radians) * radius;
            float y = 4.20F + (float) Math.cos(radians) * radius;
            int stone = i % 4 == 0 ? RiftPalette.MAGIC_AMETHYST_STONE : i % 2 == 0 ? RiftPalette.MAGIC_DEEP_STONE : RiftPalette.MAGIC_RUNE_STONE;
            cube.boxAtRotated(stone, x, y, -2.56F, 0.0F, 0.0F, -angle,
                    i % 3 == 0 ? 0.54F : 0.42F, 0.16F, 0.13F);
        }
        for (int i = 0; i < 18; i++) {
            float angle = i * 20.0F + 10.0F - ringJitter * 0.04F;
            double radians = Math.toRadians(angle);
            float x = (float) Math.sin(radians) * 1.68F;
            float y = 4.20F + (float) Math.cos(radians) * 1.68F;
            int color = i % 3 == 0 ? RiftPalette.MAGIC_CORE_BLUE : i % 3 == 1 ? RiftPalette.MAGIC_FLOW : 0xFFEDEAFF;
            cube.boxAtRotated(RiftCuboidRenderer.FULL_BRIGHT, color,
                    x, y, -2.72F, 0.0F, 0.0F, -angle,
                    0.36F + fill * 0.08F, 0.044F, 0.052F);
        }

        for (int i = 0; i < 12; i++) {
            if (i % 6 == 1 || i % 6 == 4) {
                continue;
            }
            float angle = i * 30.0F + ringJitter * 0.10F;
            double radians = Math.toRadians(angle);
            float x = (float) Math.sin(radians) * 1.98F;
            float y = 4.20F + (float) Math.cos(radians) * 2.08F;
            int stone = i % 3 == 0 ? RiftPalette.MAGIC_AMETHYST_STONE : i % 3 == 1 ? RiftPalette.MAGIC_DEEP_STONE : RiftPalette.MAGIC_RUNE_STONE;
            cube.boxAtRotated(stone, x, y, -0.94F, 0.0F, 0.0F, -angle,
                    i % 4 == 0 ? 0.52F : 0.42F, 0.18F, 0.20F);
            cube.boxAtRotated(i % 2 == 0 ? RiftPalette.MAGIC_DEEP_STONE : RiftPalette.MAGIC_RUNE_STONE,
                    x * 0.88F, 4.20F + (y - 4.20F) * 0.88F, -0.54F,
                    0.0F, 0.0F, -angle, i % 4 == 0 ? 0.38F : 0.30F, 0.12F, 0.14F);
            if (i % 4 == 0) {
                cube.boxAtRotated(RiftCuboidRenderer.FULL_BRIGHT, pressureColor,
                        x * 0.82F, 4.20F + (y - 4.20F) * 0.82F, -1.08F,
                        0.0F, 0.0F, -angle, 0.34F, 0.060F, 0.070F);
            }
        }

        for (int i = 0; i < 12; i++) {
            float angle = i * 30.0F + ringJitter * 0.08F;
            double radians = Math.toRadians(angle);
            float radius = 1.34F + (i % 2) * 0.05F;
            float x = (float) Math.sin(radians) * radius;
            float y = 4.20F + (float) Math.cos(radians) * radius;
            int facet = i % 4 == 0 ? 0xFFEDEAFF : i % 2 == 0 ? RiftPalette.MAGIC_CORE_BLUE : RiftPalette.MAGIC_FLOW;
            cube.boxAtRotated(RiftCuboidRenderer.FULL_BRIGHT, facet,
                    x, y, -1.10F, 0.0F, 0.0F, -angle,
                    0.24F + fill * 0.08F, 0.044F, 0.056F);
            if (i % 4 == 0) {
                cube.boxAtRotated(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_ECHO,
                        x * 0.88F, 4.20F + (y - 4.20F) * 0.88F, -1.16F,
                        0.0F, 0.0F, -angle, 0.14F, 0.034F, 0.048F);
            }
        }

        for (int i = 0; i < 8; i++) {
            float angle = i * 30.0F + 15.0F;
            double radians = Math.toRadians(angle);
            float radius = i % 3 == 0 ? 1.90F : 1.78F;
            float x = (float) Math.sin(radians) * radius;
            float y = 4.20F + (float) Math.cos(radians) * radius;
            int stone = i % 4 == 0 ? RiftPalette.MAGIC_AMETHYST_STONE : i % 2 == 0 ? RiftPalette.MAGIC_DEEP_STONE : RiftPalette.MAGIC_RUNE_STONE;
            cube.boxAtRotated(stone, x, y, -1.34F, 0.0F, 0.0F, -angle,
                    i % 3 == 0 ? 0.40F : 0.32F, 0.13F, 0.15F);
            if (i % 3 == 0) {
                cube.boxAtRotated(RiftCuboidRenderer.FULL_BRIGHT, pressureColor,
                        x * 0.82F, 4.20F + (y - 4.20F) * 0.82F, -1.58F,
                        0.0F, 0.0F, -angle, 0.36F, 0.050F, 0.060F);
            }
        }
        cube.boxAt(RiftPalette.MAGIC_AMETHYST_STONE, -2.06F, 4.20F, -1.22F, 0.14F, 0.74F, 0.15F);
        cube.boxAt(RiftPalette.MAGIC_AMETHYST_STONE, 2.06F, 4.20F, -1.22F, 0.14F, 0.74F, 0.15F);
        cube.boxAt(RiftPalette.MAGIC_RUNE_STONE, 0.0F, 5.72F, -1.24F, 0.86F, 0.14F, 0.15F);
        cube.boxAt(RiftPalette.MAGIC_RUNE_STONE, 0.0F, 2.68F, -1.24F, 0.86F, 0.14F, 0.15F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_CORE_BLUE,
                -1.50F, 4.20F, -1.72F, 0.060F, 1.24F, 0.055F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_CORE_BLUE,
                1.50F, 4.20F, -1.72F, 0.060F, 1.24F, 0.055F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_FLOW,
                0.0F, 5.38F, -1.72F, 1.18F, 0.052F, 0.055F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_FLOW,
                0.0F, 3.02F, -1.72F, 1.18F, 0.052F, 0.055F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_CORE_BLUE,
                -1.84F, 4.20F, -0.42F, 0.050F, 1.18F, 0.060F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_CORE_BLUE,
                1.84F, 4.20F, -0.42F, 0.050F, 1.18F, 0.060F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_FLOW,
                0.0F, 5.18F, -0.42F, 0.86F, 0.045F, 0.060F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_FLOW,
                0.0F, 3.22F, -0.42F, 0.86F, 0.045F, 0.060F);
    }

    private static void renderMagicInnerRuneLens(RiftCuboidRenderer cube, float ringJitter,
                                                 RiftRitualPhase phase, float fill) {
        int pressureColor = phase == RiftRitualPhase.CRITICAL || phase == RiftRitualPhase.STRAINED
                ? RiftCuboidRenderer.DANGER
                : RiftPalette.MAGIC;
        for (int i = 0; i < 8; i++) {
            if (i % 4 == 1) {
                continue;
            }
            float angle = i * 45.0F + ringJitter * 0.06F;
            double radians = Math.toRadians(angle);
            float x = (float) Math.sin(radians) * 1.58F;
            float y = 4.20F + (float) Math.cos(radians) * 1.58F;
            int color = i % 4 == 0 ? RiftPalette.MAGIC_CORE_BLUE : i % 4 == 1 ? RiftPalette.MAGIC_FLOW : pressureColor;
            cube.boxAtRotated(RiftCuboidRenderer.FULL_BRIGHT, color,
                    x, y, -2.24F, 0.0F, 0.0F, -angle,
                    0.46F + fill * 0.10F, 0.052F, 0.062F);
        }
        for (int i = 0; i < 6; i++) {
            float angle = i * 60.0F - ringJitter * 0.05F;
            double radians = Math.toRadians(angle);
            float x = (float) Math.sin(radians) * 1.18F;
            float y = 4.20F + (float) Math.cos(radians) * 1.18F;
            int color = i % 3 == 0 ? 0xFFEDEAFF : i % 3 == 1 ? RiftPalette.MAGIC_CORE_BLUE : RiftPalette.MAGIC_FLOW;
            cube.boxAtRotated(RiftCuboidRenderer.FULL_BRIGHT, color,
                    x, y, -2.30F, 0.0F, 0.0F, -angle,
                    0.32F + fill * 0.06F, 0.040F, 0.054F);
        }
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_ECHO,
                -1.16F, 4.20F, -2.18F, 0.052F, 1.34F, 0.050F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_ECHO,
                1.16F, 4.20F, -2.18F, 0.052F, 1.34F, 0.050F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_FLOW,
                0.0F, 5.34F, -2.18F, 1.18F, 0.045F, 0.050F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_FLOW,
                0.0F, 3.06F, -2.18F, 1.18F, 0.045F, 0.050F);
    }

    private static void renderMagicSideVesselHalo(RiftCuboidRenderer cube, float ringJitter,
                                                  RiftRitualPhase phase, float fill) {
        int pressureColor = phase == RiftRitualPhase.CRITICAL || phase == RiftRitualPhase.STRAINED
                ? RiftCuboidRenderer.DANGER
                : RiftPalette.MAGIC_CORE_BLUE;
        float swell = 0.04F + fill * 0.08F;
        for (float sideX : new float[]{-2.12F, 2.12F}) {
            cube.boxAt(RiftPalette.MAGIC_RUNE_STONE, sideX, 4.20F, 0.0F,
                    0.32F + swell * 0.30F, 2.42F, 0.92F);
            cube.boxAt(RiftPalette.MAGIC_VOID_STONE, sideX, 4.20F, 0.0F,
                    0.16F, 1.02F, 0.48F);
            cube.boxAt(RiftPalette.MAGIC_DEEP_STONE, sideX, 5.70F, 0.0F,
                    0.30F, 0.34F, 1.34F);
            cube.boxAt(RiftPalette.MAGIC_DEEP_STONE, sideX, 2.70F, 0.0F,
                    0.30F, 0.34F, 1.34F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_ECHO,
                    sideX, 5.46F, 0.0F, 0.070F, 0.058F, 0.94F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_ECHO,
                    sideX, 2.94F, 0.0F, 0.070F, 0.058F, 0.94F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_FLOW,
                    sideX, 4.20F, 0.72F, 0.070F, 1.08F, 0.054F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_FLOW,
                    sideX, 4.20F, -0.72F, 0.070F, 1.08F, 0.054F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_ECHO,
                    sideX, 4.20F, -0.08F, 0.080F, 0.38F, 0.16F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_CORE_BLUE,
                    sideX, 4.20F, -0.08F, 0.085F, 0.16F, 0.38F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, 0xFFEDEAFF,
                    sideX, 4.20F, -0.08F, 0.090F, 0.18F, 0.18F);
        }
    }

    private static void renderBioCoreDynamics(PoseStack poseStack, RiftCuboidRenderer cube,
                                              float time, float extraction,
                                              RiftRitualPhase phase, boolean danger,
                                              boolean heterograft) {
        float pulse = 0.5F + 0.5F * (float) Math.sin(time * (0.10F + extraction * 0.12F));
        int tissue = heterograft ? 0xFF8E3144 : RiftPalette.BIO_TISSUE;
        int vein = danger ? RiftPalette.BIO_DARK : tissue;
        float sac = 0.88F + pulse * 0.16F + extraction * 0.12F;
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, danger ? RiftPalette.BIO_DARK : tissue,
                0.0F, 4.12F, 0.0F, sac * 1.18F, 2.62F + pulse * 0.30F, sac * 1.18F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, heterograft ? 0xFF4B112B : RiftPalette.BIO_GREEN,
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
        int faultColor = danger && stability < 0.55F ? RiftCuboidRenderer.DANGER : RiftPalette.MAGIC_FLOW;
        float vesselPulse = 0.5F + 0.5F * (float) Math.sin(time * (0.11F + extraction * 0.10F));
        renderMagicRing(poseStack, cube, time * 0.42F, 5.85F, 3.42F, RiftPalette.MAGIC, 18);
        renderMagicRing(poseStack, cube, -time * 0.58F, 7.20F, 2.72F, RiftPalette.MAGIC_FLOW, 14);
        renderTriangularFrame(poseStack, cube, 3.10F, 1.86F, 0.09F, RiftCuboidRenderer.GOLD,
                30.0F + vesselPulse * 8.0F);
        renderTriangularFrame(poseStack, cube, 5.60F, 1.94F, 0.09F, faultColor,
                -30.0F - vesselPulse * 10.0F);
        renderTriangularFrame(poseStack, cube, 7.92F, 3.10F, 0.10F, RiftCuboidRenderer.GOLD,
                30.0F + time * 0.18F);
        renderTriangularFrame(poseStack, cube, 8.52F, 2.34F, 0.08F, faultColor,
                -30.0F - time * 0.24F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.BIO_TISSUE,
                0.0F, 4.34F, 0.0F, 1.34F + vesselPulse * 0.16F + fault * 0.10F,
                2.54F + extraction * 0.44F,
                1.34F + vesselPulse * 0.16F + fault * 0.10F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, faultColor,
                0.0F, 4.34F, 0.0F, 0.78F, 3.05F * Math.max(0.35F, extraction), 0.78F);
        for (int i = 0; i < 3; i++) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(30.0F + i * 120.0F
                    + time * (0.18F + i * 0.08F)));
            int color = i == 0 ? RiftCuboidRenderer.HEAT : i == 1 ? RiftPalette.MAGIC : RiftPalette.BIO_TISSUE;
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, color,
                    0.0F, 4.28F, 1.42F, 1.18F + vesselPulse * 0.12F, 2.26F, 0.58F);
            float railRoll = i == 1 ? 7.0F : -7.0F;
            cube.boxAtRotated(RiftCuboidRenderer.IRON_DARK, -0.62F, 4.28F, 2.08F,
                    0.0F, 0.0F, railRoll, 0.12F, 2.46F, 0.10F);
            cube.boxAtRotated(RiftCuboidRenderer.IRON_DARK, 0.62F, 4.28F, 2.08F,
                    0.0F, 0.0F, railRoll, 0.12F, 2.46F, 0.10F);
            cube.boxAtRotated(RiftCuboidRenderer.IRON_DARK, 0.0F, 3.08F, 2.08F,
                    0.0F, 0.0F, railRoll, 1.18F, 0.12F, 0.10F);
            cube.boxAtRotated(RiftCuboidRenderer.IRON_DARK, 0.0F, 5.48F, 2.08F,
                    0.0F, 0.0F, railRoll, 1.18F, 0.12F, 0.10F);
            cube.boxAtRotated(RiftCuboidRenderer.STEEL, 0.0F, 4.28F, 2.11F,
                    0.0F, 0.0F, -railRoll, 0.82F, 0.10F, 0.08F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, color,
                    0.0F, 3.06F, 1.56F, 1.34F, 0.12F, 0.72F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, color,
                    0.0F, 5.52F, 1.56F, 1.34F, 0.12F, 0.72F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, color,
                    0.0F, 2.25F + i * 1.62F, 3.72F, 0.18F, 0.16F, 4.20F);
            cube.boxAtRotated(RiftCuboidRenderer.IRON_DARK, 0.0F, 7.76F, 3.46F,
                    i == 0 ? -14.0F : i == 1 ? 14.0F : -6.0F, 0.0F, 0.0F,
                    0.22F, 1.58F, 0.20F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, color,
                    0.0F, 8.06F, 3.66F, 1.08F, 0.10F, 0.24F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, color,
                    0.0F, 2.76F, 4.04F, 0.66F, 0.10F, 0.82F);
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
        int primary = danger ? RiftPalette.MAGIC_DANGER : RiftPalette.MAGIC;
        cube.boxAt(0xAA201A2A, 0.0F, 0.05F, 0.0F, 8.8F, 0.08F, 8.8F);
        renderMagicRing(poseStack, cube, time * 0.20F, 0.18F, 4.32F, primary, 24);
        renderMagicRing(poseStack, cube, -time * 0.28F, 0.34F, 3.42F, RiftPalette.MAGIC_FLOW, 18);
        renderMagicRing(poseStack, cube, time * 0.36F, 6.90F, 3.55F, RiftPalette.MAGIC, 18);
        renderMagicRing(poseStack, cube, -time * 0.44F, 8.10F, 2.72F, RiftPalette.MAGIC_ECHO, 14);
        for (int i = 0; i < 8; i++) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(i * 45.0F));
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, primary,
                    0.0F, 3.20F, 4.10F, 0.16F, 5.60F, 0.16F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_FLOW,
                    0.0F, 6.05F, 4.10F, 0.50F, 0.08F, 0.50F);
            poseStack.popPose();
        }
        poseStack.pushPose();
        poseStack.translate(0.0F, 4.35F + extraction * 0.30F, 0.0F);
        poseStack.mulPose(Axis.YP.rotationDegrees(time * (0.60F + extraction * 2.8F)));
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, primary, 0.0F, 0.0F, 0.0F,
                2.20F, 2.20F, 2.20F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_FLOW, 0.0F, 0.0F, 0.0F,
                0.72F, 3.10F, 0.72F);
        poseStack.popPose();
        if (phase != RiftRitualPhase.INACTIVE) {
            for (int i = 0; i < 10; i++) {
                float offset = ((time * (0.012F + extraction * 0.030F)) + i * 0.10F) % 1.0F;
                cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_FLOW,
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
        int tissue = heterograft ? 0xFF8E3144 : RiftPalette.BIO_TISSUE;
        int vein = danger ? RiftPalette.BIO_DARK : tissue;
        cube.boxAt(RiftPalette.BIO_DARK, 0.0F, 0.08F, 0.0F, 5.40F + pulse * 0.30F, 0.20F, 5.40F + pulse * 0.30F);
        for (int i = 0; i < 12; i++) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(i * 30.0F + (i % 2) * 7.0F));
            float length = 3.20F + (i % 3) * 0.42F + extraction * 0.55F;
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, vein, 0.0F, 0.44F, length * 0.5F,
                    0.12F, 0.12F, length);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.BIO_DARK, 0.0F, 2.72F, 3.85F,
                    0.16F, 4.90F + pulse * 0.42F, 0.16F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, tissue, 0.0F, 7.58F, 3.30F,
                    0.42F, 0.14F, 0.90F);
            poseStack.popPose();
        }
        poseStack.pushPose();
        poseStack.translate(0.0F, 4.10F, 0.0F);
        float sac = 1.52F + pulse * 0.22F + extraction * 0.18F;
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, danger ? RiftPalette.BIO_DARK : tissue,
                0.0F, 0.0F, 0.0F, sac * 1.24F, 4.80F + pulse * 0.25F, sac * 1.24F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, heterograft ? 0xFF4B112B : RiftPalette.BIO_GREEN,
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
        int faultColor = danger && stability < 0.55F ? RiftCuboidRenderer.DANGER : RiftPalette.MAGIC_FLOW;
        float pulse = 0.5F + 0.5F * (float) Math.sin(time * (0.10F + extraction * 0.08F));
        renderTriangularFrame(poseStack, cube, 0.16F, 4.75F, 0.20F, RiftCuboidRenderer.IRON_DARK, 30.0F);
        renderTriangularFrame(poseStack, cube, 0.34F, 3.92F, 0.12F, RiftCuboidRenderer.STEEL, -30.0F);
        renderTriangularFrame(poseStack, cube, 2.80F, 2.34F, 0.13F, RiftCuboidRenderer.STEEL, 30.0F);
        renderTriangularFrame(poseStack, cube, 5.72F, 2.74F, 0.12F, RiftCuboidRenderer.IRON_DARK, -30.0F);
        for (int i = 0; i < 3; i++) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(30.0F + i * 120.0F));
            int color = i == 0 ? RiftCuboidRenderer.HEAT : i == 1 ? RiftPalette.MAGIC_FLOW : RiftPalette.BIO_TISSUE;
            cube.boxAtRotated(RiftCuboidRenderer.IRON_DARK, 0.0F, 4.45F, 3.96F,
                    i == 0 ? -7.0F : i == 1 ? 8.0F : -4.0F, 0.0F, 0.0F,
                    0.34F, 7.42F, 0.34F);
            cube.boxAtRotated(RiftCuboidRenderer.STEEL, 0.0F, 2.12F, 2.24F,
                    -17.0F, 0.0F, 0.0F, 0.18F, 0.18F, 4.10F);
            cube.boxAtRotated(RiftCuboidRenderer.STEEL, 0.0F, 5.18F, 2.02F,
                    14.0F, 0.0F, 0.0F, 0.18F, 0.16F, 3.72F);
            cube.boxAtRotated(RiftCuboidRenderer.IRON_DARK, 0.0F, 7.42F, 1.74F,
                    -10.0F, 0.0F, 0.0F, 0.16F, 0.14F, 3.28F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, color, 0.0F, 4.16F, 3.96F,
                    0.86F, 0.12F, 0.20F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, color, 0.0F, 7.92F, 3.96F,
                    0.62F, 0.12F, 0.46F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, color, 0.0F, 1.02F, 3.18F,
                    0.46F, 0.12F, 0.74F);
            poseStack.popPose();
        }
        renderMagicRing(poseStack, cube, time * 0.42F, 5.85F, 3.50F, RiftPalette.MAGIC, 18);
        renderTriangularFrame(poseStack, cube, 7.18F, 3.04F, 0.10F, RiftPalette.MAGIC_FLOW, -time * 0.58F);
        renderTriangularFrame(poseStack, cube, 8.04F, 2.12F, 0.08F, faultColor, time * 0.36F + 60.0F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.BIO_TISSUE,
                0.0F, 4.34F, 0.0F, 1.08F + pulse * 0.12F, 1.90F + pulse * 0.22F, 1.08F + pulse * 0.12F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, faultColor,
                0.0F, 4.34F, 0.0F, 0.66F, 2.38F * Math.max(0.35F, extraction), 0.66F);
        for (int i = 0; i < 3; i++) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(i * 120.0F));
            int color = i == 0 ? RiftCuboidRenderer.HEAT : i == 1 ? RiftPalette.MAGIC : RiftPalette.BIO_TISSUE;
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, color,
                    0.0F, 4.34F, 1.54F, 0.92F + pulse * 0.10F, 1.82F, 0.78F);
            cube.boxAtRotated(RiftCuboidRenderer.IRON_DARK, 0.0F, 4.34F, 2.34F,
                    0.0F, 0.0F, i == 1 ? 5.0F : -5.0F, 1.20F, 2.16F, 0.12F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, color,
                    0.0F, 5.28F, 2.00F, 0.18F, 0.18F, 1.18F);
            poseStack.popPose();
        }
        for (int i = 0; i < 3; i++) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(i * 120.0F + 30.0F + time * (0.28F + i * 0.12F)));
            int color = i == 0 ? RiftCuboidRenderer.HEAT : i == 1 ? RiftPalette.MAGIC : RiftPalette.BIO_TISSUE;
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, color,
                    0.0F, 2.25F + i * 1.62F, 3.72F, 0.18F, 0.16F, 3.62F);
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
        int dangerColor = danger ? RiftPalette.MAGIC_DANGER : RiftPalette.MAGIC;
        cube.boxAt(0xFF201A2A, 0.0F, 0.08F, 0.0F, 1.32F, 0.14F, 1.32F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, danger ? 0x55301938 : 0x55302A58,
                0.0F, 0.17F, 0.0F, 1.16F, 0.04F, 1.16F);
        renderMagicRing(poseStack, cube, time * 0.55F, 0.24F, 0.84F, RiftPalette.MAGIC, 10);
        renderMagicRing(poseStack, cube, -time * 0.72F, 0.36F, 0.62F, RiftPalette.MAGIC_FLOW, 8);
        renderMagicRing(poseStack, cube, time * 0.34F + 30.0F, 0.50F, 0.42F, RiftPalette.MAGIC_ECHO, 6);

        poseStack.pushPose();
        poseStack.translate(0.0F, 1.12F + extraction * 0.18F, 0.0F);
        poseStack.mulPose(Axis.YP.rotationDegrees(time * (1.3F + extraction * 5.0F)));
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, dangerColor, 0.0F, 0.0F, 0.0F,
                0.44F, 0.44F, 0.44F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_FLOW, 0.0F, 0.0F, 0.0F,
                0.24F, 0.58F, 0.24F);
        for (int i = 0; i < 3; i++) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(i * 120.0F + time * 0.7F));
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_FLOW, 0.0F, 0.03F, 0.58F,
                    0.50F, 0.050F, 0.24F);
            poseStack.popPose();
        }
        poseStack.popPose();

        for (int i = 0; i < 7; i++) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(i * 51.42F - time * 1.6F));
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, danger ? RiftPalette.MAGIC_DANGER : RiftPalette.MAGIC_FLOW,
                    0.0F, 0.62F + i * 0.045F, 0.86F, 0.18F, 0.050F, 0.34F);
            poseStack.popPose();
        }

        if (phase != RiftRitualPhase.INACTIVE) {
            for (int i = 0; i < 6; i++) {
                float offset = ((time * (0.018F + extraction * 0.036F)) + i * 0.25F) % 1.0F;
                cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_FLOW, -1.00F + offset * 2.0F,
                        0.50F + offset * 0.32F, 0.0F, 0.12F, 0.050F, 0.12F);
            }
            for (int i = 0; i < 4; i++) {
                poseStack.pushPose();
                poseStack.mulPose(Axis.YP.rotationDegrees(i * 90.0F + 45.0F));
                cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, danger ? RiftPalette.MAGIC_DANGER : RiftPalette.MAGIC,
                        0.0F, 0.76F, 0.76F, 0.07F, 0.76F, 0.07F);
                cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC_FLOW,
                        0.0F, 1.17F, 0.76F, 0.20F, 0.05F, 0.20F);
                poseStack.popPose();
            }
        }
    }

    private static void renderBioAltar(PoseStack poseStack, RiftCuboidRenderer cube, float time,
                                       float extraction, RiftRitualPhase phase, boolean danger,
                                       boolean heterograft) {
        float pulse = 0.5F + 0.5F * (float) Math.sin(time * (0.10F + extraction * 0.10F));
        int tissue = heterograft ? 0xFF8E3144 : RiftPalette.BIO_TISSUE;
        int vein = danger ? RiftPalette.BIO_DARK : tissue;
        cube.boxAt(RiftPalette.BIO_DARK, 0.0F, 0.10F, 0.0F, 1.10F, 0.18F, 1.10F);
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
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, danger ? RiftPalette.BIO_DARK : tissue,
                0.0F, 0.0F, 0.0F, core, core * 0.88F, core);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, heterograft ? 0xFF4B112B : RiftPalette.BIO_GREEN,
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
        renderTriangularFrame(poseStack, cube, 0.16F, 1.05F, 0.08F,
                danger && stability < 0.50F ? RiftCuboidRenderer.DANGER : RiftCuboidRenderer.IRON_DARK,
                30.0F + fault * 18.0F);
        renderMagicRing(poseStack, cube, time * 0.62F, 0.27F, 0.70F, RiftPalette.MAGIC, 8);
        renderMagicRing(poseStack, cube, -time * 0.82F + fault * 18.0F, 0.42F, 0.48F, RiftPalette.MAGIC_FLOW, 6);
        renderBioAltarCore(poseStack, cube, time, extraction, danger);
        renderHybridGovernorCage(poseStack, cube, time, fault, stability);
        renderHybridTriRotor(poseStack, cube, time, extraction,
                stability > 0.20F ? RiftPalette.MAGIC_FLOW : danger ? RiftCuboidRenderer.DANGER : RiftCuboidRenderer.HEAT);
        renderHybridPhaseSpines(poseStack, cube, time, extraction, fault);
        renderHybridFaultShards(poseStack, cube, time, fault);
        renderHybridStabilizerLock(poseStack, cube, time, stability);
        if (phase != RiftRitualPhase.INACTIVE) {
            renderHybridPhaseFlow(poseStack, cube, time, extraction,
                    stability > 0.20F ? RiftPalette.MAGIC_FLOW : danger ? RiftCuboidRenderer.DANGER : RiftPalette.MAGIC_FLOW);
        }
    }

    private static void renderHybridTriRotor(PoseStack poseStack, RiftCuboidRenderer cube,
                                             float time, float extraction, int flowColor) {
        poseStack.pushPose();
        poseStack.translate(0.0F, 1.18F, 0.0F);
        poseStack.mulPose(Axis.YP.rotationDegrees(time * (5.0F + extraction * 16.0F)));
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, flowColor, 0.0F, 0.0F, 0.0F,
                0.24F, 0.18F, 0.24F);
        for (int i = 0; i < 3; i++) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(i * 120.0F));
            int color = i == 0 ? RiftCuboidRenderer.HEAT : i == 1 ? RiftPalette.MAGIC_FLOW : RiftPalette.BIO_TISSUE;
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, color, 0.0F, 0.0F, 0.50F,
                    0.12F, 0.10F, 0.82F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, color, 0.0F, 0.03F, 0.94F,
                    0.34F, 0.07F, 0.20F);
            poseStack.popPose();
        }
        poseStack.popPose();
    }

    private static void renderHybridPhaseFlow(PoseStack poseStack, RiftCuboidRenderer cube,
                                              float time, float extraction, int flowColor) {
        int[] colors = {RiftCuboidRenderer.HEAT, RiftPalette.MAGIC_FLOW, RiftPalette.BIO_TISSUE};
        for (int i = 0; i < 3; i++) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(30.0F + i * 120.0F));
            float offset = ((time * (0.018F + extraction * 0.045F)) + i * 0.24F) % 1.0F;
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, colors[i],
                    0.0F, 0.44F + offset * 0.24F, 0.48F + offset * 1.36F,
                    0.13F, 0.08F, 0.18F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, flowColor,
                    0.0F, 0.58F, 1.12F, 0.08F, 0.08F, 1.20F);
            poseStack.popPose();
        }
    }

    private static void renderHybridGovernorCage(PoseStack poseStack, RiftCuboidRenderer cube,
                                                 float time, float fault, float stability) {
        int hotColor = stability > 0.20F ? RiftPalette.MAGIC_FLOW : RiftCuboidRenderer.DANGER;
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
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftPalette.MAGIC,
                    0.0F, 1.36F, 0.0F, 1.10F, 0.050F, 0.08F);
            poseStack.popPose();
        }
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, hotColor,
                0.0F, 1.68F, 0.0F, 0.18F + fault * 0.10F, 0.42F, 0.18F + fault * 0.10F);
    }

    private static void renderHybridPhaseSpines(PoseStack poseStack, RiftCuboidRenderer cube,
                                                float time, float extraction, float fault) {
        int[] colors = {RiftCuboidRenderer.HEAT, RiftPalette.MAGIC, RiftPalette.BIO_TISSUE};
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
        int[] colors = {RiftCuboidRenderer.DANGER, RiftPalette.MAGIC_FLOW, RiftPalette.BIO_DARK};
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
        int lockColor = RiftPalette.GOVERNOR_BLUE;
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
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, danger ? RiftPalette.BIO_DARK : RiftPalette.BIO_TISSUE,
                0.0F, 0.0F, 0.0F, 0.22F + pulse * 0.08F, 0.20F + pulse * 0.06F, 0.22F + pulse * 0.08F);
        poseStack.popPose();
    }

    private static void renderMagicRing(PoseStack poseStack, RiftCuboidRenderer cube, float angleOffset,
                                        float y, float radius, int color, int segments) {
        renderMagicRing(poseStack, cube, angleOffset, y, radius, color, segments,
                0.50F, 0.055F, 0.075F);
    }

    private static void renderMagicRing(PoseStack poseStack, RiftCuboidRenderer cube, float angleOffset,
                                        float y, float radius, int color, int segments,
                                        float segmentLength, float segmentHeight, float segmentDepth) {
        for (int i = 0; i < segments; i++) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(angleOffset + i * (360.0F / segments)));
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, color, 0.0F, y, radius,
                    segmentLength, segmentHeight, segmentDepth);
            poseStack.popPose();
        }
    }

    private static void renderMagicStoneRing(PoseStack poseStack, RiftCuboidRenderer cube, float angleOffset,
                                             float y, float radius, int color, int segments,
                                             float segmentLength, float segmentHeight, float segmentDepth) {
        for (int i = 0; i < segments; i++) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(angleOffset + i * (360.0F / segments)));
            cube.boxAt(color, 0.0F, y, radius, segmentLength, segmentHeight, segmentDepth);
            poseStack.popPose();
        }
    }

    private static void renderTriangularFrame(PoseStack poseStack, RiftCuboidRenderer cube, float y,
                                              float radius, float thickness, int color,
                                              float angleOffset) {
        float apothem = radius * 0.50F;
        float sideLength = radius * 1.732F;
        for (int i = 0; i < 3; i++) {
            float angle = angleOffset + i * 120.0F;
            double radians = Math.toRadians(angle);
            float x = (float) Math.sin(radians) * apothem;
            float z = (float) Math.cos(radians) * apothem;
            cube.boxAtRotated(color, x, y, z, 0.0F, angle + 90.0F, 0.0F,
                    thickness, thickness, sideLength);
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
