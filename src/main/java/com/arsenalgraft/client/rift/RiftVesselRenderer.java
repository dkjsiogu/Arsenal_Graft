package com.arsenalgraft.client.rift;

import com.arsenalgraft.block.RiftVesselBlockEntity;
import com.arsenalgraft.rift.RiftRitualPhase;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;

/** Programmatic pressure-vessel renderer for rift output storage. */
public class RiftVesselRenderer implements BlockEntityRenderer<RiftVesselBlockEntity> {
    /** 验收录制开关(与 autoshot 同源):生产路径短路 recordGlobal,消除每帧 Frame 分配。 */
    private static final boolean VALIDATION_RECORDING =
            com.arsenalgraft.client.RiftAcceptanceAutoShot.validationRecordingEnabled();
    private static final int MAGIC = 0xFF8F6EE8;
    private static final int MAGIC_FLOW = 0xFFD8DCFF;
    private static final int MAGIC_ECHO = 0xFF5D7DFF;
    private static final int BIO = 0xFF7B2633;
    private static final int BIO_TISSUE = 0xFFB86A70;
    private static final int BIO_GREEN = 0xFF76B06A;
    private static final int BIO_DARK = 0xFF5C1830;

    public RiftVesselRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(RiftVesselBlockEntity vessel, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight, int packedOverlay) {
        long gameTime = vessel.getLevel() == null ? 0L : vessel.getLevel().getGameTime();
        RiftRitualVisualState visual = ClientRiftRitualState.visual(gameTime, partialTick);
        float time = gameTime + partialTick;
        float fill = visual.phase() == RiftRitualPhase.INACTIVE ? 0.0F : visual.vesselFill();
        int flowColor = visual.dangerIntensity() > 0.50F ? RiftCuboidRenderer.DANGER : RiftCuboidRenderer.GOLD;
        boolean full = fill >= 0.88F;
        float exposure = visual.vesselExposure();

        poseStack.pushPose();
        poseStack.translate(0.5F, 0.0F, 0.5F);
        RiftCuboidRenderer cube = RiftCuboidRenderer.metal(poseStack, buffer, packedLight);

        int features = switch (visual.route().visualSide()) {
            case MECHANICAL -> {
                renderTank(cube, fill, full, flowColor, time);
                renderGauge(cube, fill, full, flowColor);
                renderInlet(poseStack, cube, time, fill, flowColor);
                yield 3;
            }
            case MAGIC -> {
                yield renderMagicVessel(poseStack, cube, time, fill, full);
            }
            case BIO -> {
                renderBioVessel(poseStack, cube, time, fill, full,
                        visual.route().id().equals("heterograft"));
                yield 4;
            }
            case HYBRID -> {
                renderHybridVessel(poseStack, cube, time, fill, full, flowColor);
                yield 5;
            }
        };
        renderExposure(cube, time, exposure, visual.primaryColor());
        if (VALIDATION_RECORDING) {
            RiftVisualCoverageValidation.recordGlobal(RiftVisualCoverageValidation.Layer.VESSEL,
                    visual.route().visualSide(), visual.phase(), features + (exposure > 0.04F ? 1 : 0), gameTime);
        }

        poseStack.popPose();
    }

    @Override
    public boolean shouldRenderOffScreen(RiftVesselBlockEntity blockEntity) {
        return true;
    }

    private static void renderTank(RiftCuboidRenderer cube, float fill, boolean full,
                                   int flowColor, float time) {
        cube.boxAt(RiftCuboidRenderer.IRON_DARK, 0.0F, 0.12F, 0.0F, 0.82F, 0.24F, 0.82F);
        for (int x = -1; x <= 1; x += 2) {
            for (int z = -1; z <= 1; z += 2) {
                cube.boxAt(RiftCuboidRenderer.IRON, x * 0.31F, 0.62F, z * 0.31F,
                        0.10F, 0.82F, 0.10F);
            }
        }
        cube.boxAt(RiftCuboidRenderer.STEEL, 0.0F, 0.25F, 0.35F, 0.72F, 0.10F, 0.08F);
        cube.boxAt(RiftCuboidRenderer.STEEL, 0.0F, 0.25F, -0.35F, 0.72F, 0.10F, 0.08F);
        cube.boxAt(RiftCuboidRenderer.STEEL, 0.35F, 0.25F, 0.0F, 0.08F, 0.10F, 0.72F);
        cube.boxAt(RiftCuboidRenderer.STEEL, -0.35F, 0.25F, 0.0F, 0.08F, 0.10F, 0.72F);
        cube.boxAt(RiftCuboidRenderer.STEEL, 0.0F, 0.94F, 0.35F, 0.72F, 0.12F, 0.08F);
        cube.boxAt(RiftCuboidRenderer.STEEL, 0.0F, 0.94F, -0.35F, 0.72F, 0.12F, 0.08F);
        cube.boxAt(RiftCuboidRenderer.STEEL, 0.35F, 0.94F, 0.0F, 0.08F, 0.12F, 0.72F);
        cube.boxAt(RiftCuboidRenderer.STEEL, -0.35F, 0.94F, 0.0F, 0.08F, 0.12F, 0.72F);
        cube.boxAt(RiftCuboidRenderer.IRON_DARK, 0.0F, 1.15F, 0.0F, 0.44F, 0.24F, 0.44F);

        float fillHeight = 0.05F + fill * 0.56F;
        int glow = fill <= 0.02F ? 0xFF7A6330 : flowColor;
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, glow, 0.0F,
                0.23F + fillHeight * 0.5F, 0.0F, 0.40F, fillHeight, 0.40F);

        if (full) {
            int rimLight = ((int) (time / 8.0F) % 2 == 0)
                    ? RiftCuboidRenderer.FULL_BRIGHT
                    : 0x00D000D0;
            cube.boxAt(rimLight, flowColor, 0.0F, 1.31F, 0.0F, 0.64F, 0.08F, 0.64F);
            cube.boxAt(RiftCuboidRenderer.HEAT, 0.0F, 1.48F, -0.28F, 0.20F, 0.18F, 0.10F);
        } else {
            cube.boxAt(RiftCuboidRenderer.GOLD, 0.0F, 1.29F, 0.0F, 0.46F, 0.05F, 0.46F);
        }
    }

    private static void renderGauge(RiftCuboidRenderer cube, float fill, boolean full, int flowColor) {
        cube.boxAt(RiftCuboidRenderer.IRON_DARK, -0.43F, 0.62F, -0.43F, 0.10F, 0.72F, 0.10F);
        cube.boxAt(RiftCuboidRenderer.GLASS, -0.43F, 0.62F, -0.43F, 0.05F, 0.62F, 0.05F);
        float height = 0.06F + fill * 0.54F;
        int color = full ? RiftCuboidRenderer.GOLD : flowColor;
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, color, -0.43F,
                0.34F + height * 0.5F, -0.43F, 0.06F, height, 0.06F);
    }

    private static void renderInlet(PoseStack poseStack, RiftCuboidRenderer cube,
                                    float time, float fill, int flowColor) {
        cube.boxAt(RiftCuboidRenderer.IRON_DARK, -0.70F, 0.48F, 0.0F, 0.54F, 0.12F, 0.16F);
        if (fill <= 0.02F) {
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, 0xFF5A4A2C, -0.48F, 0.48F, 0.0F,
                    0.08F, 0.05F, 0.08F);
            return;
        }
        float speed = 0.04F + fill * 0.04F;
        for (int i = 0; i < 3; i++) {
            float offset = ((time * speed) + i * 0.33F) % 1.0F;
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, flowColor, -0.88F + offset * 0.56F,
                    0.50F, 0.0F, 0.08F, 0.07F, 0.08F);
        }
        poseStack.pushPose();
        poseStack.translate(0.0F, 1.13F, 0.0F);
        poseStack.mulPose(Axis.YP.rotationDegrees(time * (1.5F + fill * 8.0F)));
        cube.boxAt(RiftCuboidRenderer.STEEL, 0.0F, 0.0F, 0.34F, 0.08F, 0.08F, 0.28F);
        cube.boxAt(RiftCuboidRenderer.STEEL, 0.0F, 0.0F, -0.34F, 0.08F, 0.08F, 0.28F);
        cube.boxAt(RiftCuboidRenderer.STEEL, 0.34F, 0.0F, 0.0F, 0.28F, 0.08F, 0.08F);
        cube.boxAt(RiftCuboidRenderer.STEEL, -0.34F, 0.0F, 0.0F, 0.28F, 0.08F, 0.08F);
        poseStack.popPose();
    }

    private static int renderMagicVessel(PoseStack poseStack, RiftCuboidRenderer cube,
                                         float time, float fill, boolean full) {
        int rim = full && ((int) (time / 7.0F) % 2 == 0) ? 0xFFE04BD8 : MAGIC;
        cube.boxAt(0xFF1E1A2A, 0.0F, 0.12F, 0.0F, 0.94F, 0.16F, 0.94F);
        renderRuneRing(poseStack, cube, time * 0.72F, 0.40F, 0.64F, MAGIC, 10);
        renderRuneRing(poseStack, cube, -time * 0.58F, 1.02F, 0.50F, rim, 8);

        float crystalHeight = 0.16F + fill * 0.82F;
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, fill <= 0.02F ? 0xFF493B6A : MAGIC,
                0.0F, 0.28F + crystalHeight * 0.5F, 0.0F, 0.42F, crystalHeight, 0.42F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, MAGIC_FLOW,
                0.0F, 0.30F + crystalHeight * 0.5F, 0.0F, 0.18F, crystalHeight + 0.18F, 0.18F);
        cube.boxAt(RiftCuboidRenderer.GLASS, 0.0F, 0.70F, 0.0F, 0.56F, 0.86F, 0.56F);

        for (int i = 0; i < 6; i++) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(i * 60.0F + time * 1.4F));
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, MAGIC_FLOW,
                    0.0F, 0.74F + (i % 2) * 0.14F, 0.70F, 0.46F, 0.045F, 0.24F);
            poseStack.popPose();
        }

        if (fill > 0.02F) {
            for (int i = 0; i < 5; i++) {
                float offset = ((time * (0.018F + fill * 0.040F)) + i * 0.2F) % 1.0F;
                cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, MAGIC_ECHO, -0.82F + offset * 0.78F,
                        0.50F + offset * 0.36F, 0.0F, 0.08F, 0.030F, 0.08F);
            }
        }
        if (full) {
            int warning = ((int) (time / 5.0F) % 2 == 0) ? RiftCuboidRenderer.DANGER : MAGIC_FLOW;
            renderRuneRing(poseStack, cube, time * 1.35F, 1.34F, 0.36F, warning, 6);
            for (int i = 0; i < 4; i++) {
                poseStack.pushPose();
                poseStack.mulPose(Axis.YP.rotationDegrees(i * 90.0F - time * 1.8F));
                cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, warning,
                        0.0F, 1.18F + (i % 2) * 0.10F, 0.52F, 0.16F, 0.055F, 0.30F);
                poseStack.popPose();
            }
            return 5;
        }
        return 4;
    }

    private static void renderBioVessel(PoseStack poseStack, RiftCuboidRenderer cube,
                                        float time, float fill, boolean full, boolean heterograft) {
        float pulse = 0.5F + 0.5F * (float) Math.sin(time * (0.11F + fill * 0.12F));
        int tissue = heterograft ? 0xFF8E3144 : BIO_TISSUE;
        int fluid = fill <= 0.02F ? 0xFF3D1722 : (full ? BIO_GREEN : tissue);
        cube.boxAt(BIO_DARK, 0.0F, 0.10F, 0.0F, 0.86F, 0.18F, 0.86F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, tissue, 0.0F, 0.42F, 0.0F,
                0.56F + pulse * 0.10F, 0.54F + pulse * 0.06F, 0.56F + pulse * 0.10F);

        float fillCore = 0.08F + fill * 0.42F;
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, fluid,
                0.0F, 0.28F + fillCore * 0.5F, 0.0F, 0.34F, fillCore, 0.34F);

        for (int i = 0; i < 6; i++) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(i * 60.0F));
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, BIO, 0.0F, 0.68F, 0.40F,
                    0.07F, 0.84F, 0.07F);
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, BIO_DARK, 0.0F, 0.38F, 0.54F,
                    0.07F, 0.08F, 0.52F);
            poseStack.popPose();
        }

        if (fill > 0.02F) {
            for (int i = 0; i < 4; i++) {
                poseStack.pushPose();
                poseStack.mulPose(Axis.YP.rotationDegrees(i * 90.0F + time));
                float rise = ((time * 0.018F) + i * 0.25F) % 1.0F;
                cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, full ? BIO_GREEN : tissue,
                        0.0F, 0.30F + rise * 0.72F, 0.48F, 0.06F, 0.06F, 0.06F);
                poseStack.popPose();
            }
        }
    }

    private static void renderHybridVessel(PoseStack poseStack, RiftCuboidRenderer cube,
                                           float time, float fill, boolean full, int flowColor) {
        renderTank(cube, fill, full, flowColor, time);
        renderRuneRing(poseStack, cube, time * 0.8F, 0.90F, 0.56F, MAGIC, 8);
        renderRuneRing(poseStack, cube, -time * 1.05F, 1.08F, 0.42F,
                full ? RiftCuboidRenderer.DANGER : MAGIC_FLOW, 6);
        float pulse = 0.5F + 0.5F * (float) Math.sin(time * (0.10F + fill * 0.12F));
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, BIO_TISSUE,
                0.0F, 0.62F, 0.0F, 0.30F + pulse * 0.10F, 0.30F + pulse * 0.08F, 0.30F + pulse * 0.10F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, MAGIC_FLOW,
                0.0F, 0.62F, 0.0F, 0.16F, 0.62F + fill * 0.22F, 0.16F);
        for (int i = 0; i < 3; i++) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(i * 120.0F + time * (0.72F + i * 0.18F)));
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT,
                    i == 0 ? RiftCuboidRenderer.HEAT : i == 1 ? MAGIC : BIO_TISSUE,
                    0.0F, 0.84F + i * 0.05F, 0.66F, 0.42F, 0.045F, 0.18F);
            poseStack.popPose();
        }
        if (full) {
            for (int i = 0; i < 4; i++) {
                poseStack.pushPose();
                poseStack.mulPose(Axis.YP.rotationDegrees(i * 90.0F - time * 1.6F));
                cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, RiftCuboidRenderer.DANGER,
                        0.0F, 1.34F + (i % 2) * 0.07F, 0.72F, 0.18F, 0.055F, 0.28F);
                poseStack.popPose();
            }
        }
    }

    private static void renderRuneRing(PoseStack poseStack, RiftCuboidRenderer cube, float angleOffset,
                                       float y, float radius, int color, int segments) {
        for (int i = 0; i < segments; i++) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(angleOffset + i * (360.0F / segments)));
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, color, 0.0F, y, radius,
                    0.44F, 0.050F, 0.075F);
            poseStack.popPose();
        }
    }

    private static void renderExposure(RiftCuboidRenderer cube, float time, float exposure, int sideColor) {
        if (exposure <= 0.04F) {
            return;
        }
        float open = Math.min(1.0F, exposure * 1.35F);
        int warning = exposure > 0.45F ? RiftCuboidRenderer.DANGER : sideColor;
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, warning,
                -0.26F, 1.52F + open * 0.08F, -0.24F, 0.38F, 0.055F, 0.20F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, warning,
                0.28F, 1.37F, 0.0F, 0.08F, 0.38F * open, 0.08F);
        cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, 0xFFD8DCFF,
                -0.34F, 1.16F, 0.30F, 0.06F, 0.28F * open, 0.06F);
        for (int i = 0; i < 4; i++) {
            float drift = ((time * 0.05F) + i * 0.25F) % 1.0F;
            cube.boxAt(RiftCuboidRenderer.FULL_BRIGHT, warning,
                    -0.42F + i * 0.24F, 1.32F - drift * 0.36F, 0.42F,
                    0.045F, 0.045F, 0.045F);
        }
    }
}
