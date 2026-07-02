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

        switch (visual.route().visualSide()) {
            case MECHANICAL -> {
                renderFrame(cube, active, danger);
                renderPumpWheel(poseStack, cube, time, speed, flow);
                renderValves(poseStack, cube, time, extraction, glow);
                renderPressureGauge(cube, extraction, visual.altarIntegrity(), flow);
                renderPipeline(poseStack, cube, time, visual.phase(), extraction, flow);
            }
            case MAGIC -> renderMagicAltar(poseStack, cube, time, extraction, visual.phase(), danger);
            case BIO -> renderBioAltar(poseStack, cube, time, extraction, visual.phase(), danger,
                    visual.route().id().equals("heterograft"));
            case HYBRID -> renderHybridAltar(poseStack, cube, time, extraction, visual.phase(), danger);
        }

        poseStack.popPose();
    }

    @Override
    public boolean shouldRenderOffScreen(RiftMechanicalAltarBlockEntity blockEntity) {
        return true;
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
                                          float extraction, RiftRitualPhase phase, boolean danger) {
        float fault = danger ? 1.0F : 0.35F;
        renderFrame(cube, 0.90F, danger);
        renderMagicRing(poseStack, cube, time * 0.62F, 0.27F, 0.70F, MAGIC, 8);
        renderMagicRing(poseStack, cube, -time * 0.82F + fault * 18.0F, 0.42F, 0.48F, MAGIC_FLOW, 6);
        renderBioAltarCore(poseStack, cube, time, extraction, danger);
        renderPumpWheel(poseStack, cube, time, 4.0F + extraction * 14.0F,
                danger ? RiftCuboidRenderer.DANGER : RiftCuboidRenderer.HEAT);
        renderHybridPhaseSpines(poseStack, cube, time, extraction, fault);
        renderHybridFaultShards(poseStack, cube, time, fault);
        if (phase != RiftRitualPhase.INACTIVE) {
            renderPipeline(poseStack, cube, time, phase, extraction,
                    danger ? RiftCuboidRenderer.DANGER : MAGIC_FLOW);
        }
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
}
