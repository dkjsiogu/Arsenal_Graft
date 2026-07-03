package com.arsenalgraft.client.rift;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.block.ArsenalBlocks;
import com.arsenalgraft.rift.RiftRitualBlockExtraction;
import com.arsenalgraft.rift.RiftRitualPhase;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/** Renders near-field rift extraction markers from the synced ritual state. */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class RiftExtractionEffectRenderer {
    private static final BlockPos[] NEAR_OFFSETS = {
            RiftRitualBlockExtraction.NEAR_OFFSETS[0],
            RiftRitualBlockExtraction.NEAR_OFFSETS[1],
            RiftRitualBlockExtraction.NEAR_OFFSETS[2],
            RiftRitualBlockExtraction.NEAR_OFFSETS[3],
            RiftRitualBlockExtraction.NEAR_OFFSETS[4],
            RiftRitualBlockExtraction.NEAR_OFFSETS[5]
    };
    private static final BlockPos[] MEDIUM_OFFSETS = {
            new BlockPos(-8, 0, 11),
            new BlockPos(7, 1, 13),
            new BlockPos(-5, 2, 17),
            new BlockPos(4, 1, 20)
    };
    private static final int SHADOW = 0xFF1B1712;

    private static BlockPos cachedAltar;

    private RiftExtractionEffectRenderer() {
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !ClientRiftRitualState.shouldRender(mc)) {
            return;
        }
        RiftRitualVisualState visual = ClientRiftRitualState.visual(
                mc.level.getGameTime(), event.getPartialTick().getGameTimeDeltaPartialTick(false));
        boolean interrupted = visual.phase() == RiftRitualPhase.INTERRUPTED;
        if ((!visual.phase().active() && !interrupted) || (!interrupted && visual.extractionRate() < 0.10F)) {
            return;
        }
        BlockPos altar = findAltar(mc.level, mc.player.blockPosition());
        if (altar == null) {
            return;
        }

        MultiBufferSource.BufferSource buffer = mc.renderBuffers().bufferSource();
        VertexConsumer consumer = buffer.getBuffer(RenderType.lightning());
        PoseStack poseStack = event.getPoseStack();
        Camera camera = event.getCamera();
        Vec3 cameraPos = camera.getPosition();

        poseStack.pushPose();
        poseStack.translate(-cameraPos.x, -cameraPos.y, -cameraPos.z);
        Matrix4f matrix = poseStack.last().pose();
        float ticks = mc.player.tickCount + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        int color = visual.phase() == RiftRitualPhase.RETURNING
                ? 0xFF76B06A
                : visual.phase().dangerous() ? RiftCuboidRenderer.DANGER : visual.primaryColor();
        Vec3 altarCore = Vec3.atCenterOf(altar).add(0.0, 1.08, 0.0);

        if (interrupted) {
            renderInterruptedCollapse(matrix, consumer, altar, altarCore, ticks,
                    visual.dimensionDepletion(), visual.altarIntegrity());
            recordCoverage(RiftVisualCoverageValidation.Layer.EXTRACTION_INTERRUPTED, visual,
                    NEAR_OFFSETS.length + MEDIUM_OFFSETS.length, mc.level.getGameTime());
        } else if (visual.phase() == RiftRitualPhase.RETURNING) {
            renderReturningRepair(matrix, consumer, altar, altarCore, color, visual.dimensionDepletion(), ticks);
            recordCoverage(RiftVisualCoverageValidation.Layer.EXTRACTION_RETURNING, visual,
                    NEAR_OFFSETS.length + MEDIUM_OFFSETS.length, mc.level.getGameTime());
        } else {
            NearExtractionCoverage nearCoverage = renderNearExtraction(matrix, consumer, mc.level, altar,
                    altarCore, color, visual.extractionRate(), visual.phaseTicks(), ticks);
            renderMediumField(matrix, consumer, altar, color, visual.extractionRate(), ticks);
            RiftExtractionStageVisualValidation.recordGlobal(visual.route().visualSide(), visual.phase(),
                    nearCoverage.marked(), nearCoverage.stripping(), nearCoverage.depleted(),
                    nearCoverage.flowFeatures(), mc.level.getGameTime());
            recordCoverage(RiftVisualCoverageValidation.Layer.EXTRACTION_NEAR, visual,
                    NEAR_OFFSETS.length, mc.level.getGameTime());
            recordCoverage(RiftVisualCoverageValidation.Layer.EXTRACTION_MEDIUM, visual,
                    MEDIUM_OFFSETS.length, mc.level.getGameTime());
            if (visual.maintenanceTicks() > 0) {
                int reconnectFeatures = renderMaintenanceReconnect(matrix, consumer, altar, altarCore, visual, ticks);
                recordCoverage(RiftVisualCoverageValidation.Layer.MAINTENANCE_RECONNECT, visual,
                        reconnectFeatures, mc.level.getGameTime());
            }
            if (visual.dimensionDepletion() >= 0.82F) {
                renderDepletedField(matrix, consumer, altar, visual.primaryColor(), visual.dimensionDepletion(), ticks);
                recordCoverage(RiftVisualCoverageValidation.Layer.EXTRACTION_DEPLETED, visual,
                        MEDIUM_OFFSETS.length, mc.level.getGameTime());
            }
        }

        poseStack.popPose();
        buffer.endBatch(RenderType.lightning());
    }

    private static void recordCoverage(RiftVisualCoverageValidation.Layer layer, RiftRitualVisualState visual,
                                       int features, long gameTime) {
        RiftVisualCoverageValidation.recordGlobal(layer, visual.route().visualSide(),
                visual.phase(), features, gameTime);
    }

    private static BlockPos findAltar(ClientLevel level, BlockPos center) {
        if (cachedAltar != null && level.getBlockState(cachedAltar).is(ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get())) {
            return cachedAltar;
        }
        for (int y = -3; y <= 3; y++) {
            for (int z = -16; z <= 16; z++) {
                for (int x = -16; x <= 16; x++) {
                    BlockPos candidate = center.offset(x, y, z);
                    if (level.getBlockState(candidate).is(ArsenalBlocks.RIFT_MECHANICAL_ALTAR.get())) {
                        cachedAltar = candidate;
                        return candidate;
                    }
                }
            }
        }
        cachedAltar = null;
        return null;
    }

    private static void renderInterruptedCollapse(Matrix4f matrix, VertexConsumer consumer, BlockPos altar,
                                                  Vec3 altarCore, float ticks, float depletion,
                                                  float altarIntegrity) {
        int ember = 0xFFD94A38;
        int ash = 0xFF6A5654;
        float severity = clamp01((1.0F - altarIntegrity) * 0.75F + depletion * 0.35F);
        for (int i = 0; i < NEAR_OFFSETS.length; i++) {
            BlockPos block = altar.offset(NEAR_OFFSETS[i]);
            float pulse = 0.42F + 0.30F * (float) Math.sin(ticks * 0.075F + i * 0.8F);
            float alpha = (0.34F + severity * 0.38F) * pulse;
            renderBlockMark(matrix, consumer, block, ash, alpha * 0.55F);

            Vec3 surface = Vec3.atCenterOf(block).add(0.0, 0.52, 0.0);
            Vec3 lift = surface.add(0.0, 0.46 + severity * 0.26, 0.0);
            Vec3 elbow = new Vec3(surface.x, lift.y, altarCore.z);
            Vec3 sourceBreak = lift.lerp(elbow, 0.38D);
            Vec3 altarBreak = altarCore.lerp(elbow, 0.26D);
            drawPipe(matrix, consumer, surface, lift, ash, alpha * 0.78F, 0.030F);
            drawPipe(matrix, consumer, lift, sourceBreak, ash, alpha * 0.56F, 0.026F);
            drawPipe(matrix, consumer, altarCore, altarBreak, ember, alpha * 0.74F, 0.032F);
            drawSpark(matrix, consumer, sourceBreak, ember, alpha, 0.080F);
            drawSpark(matrix, consumer, altarBreak, ember, alpha * 0.92F, 0.070F);

            for (int mote = 0; mote < 3; mote++) {
                float fall = (ticks * (0.018F + severity * 0.018F) + i * 0.11F + mote * 0.29F) % 1.0F;
                Vec3 point = sourceBreak.lerp(surface, fall)
                        .add(Math.sin(ticks * 0.05F + mote + i) * 0.05, -fall * (0.55 + severity * 0.45), 0.0);
                drawSpark(matrix, consumer, point, mote == 0 ? ember : ash,
                        alpha * (1.0F - fall * 0.62F), 0.060F + mote * 0.010F);
            }
        }

        for (int i = 0; i < MEDIUM_OFFSETS.length; i++) {
            Vec3 center = Vec3.atCenterOf(altar.offset(MEDIUM_OFFSETS[i])).add(0.0, 0.18, 0.0);
            float flicker = 0.30F + 0.34F * (float) Math.sin(ticks * 0.060F + i * 1.7F);
            float alpha = severity * flicker;
            Vec3 high = center.add(0.0, 0.62, 0.0);
            Vec3 low = center.add(0.0, -0.46 - severity * 0.38, 0.0);
            drawPipe(matrix, consumer, high, center, ash, alpha * 0.62F, 0.032F);
            drawPipe(matrix, consumer, center, low, ember, alpha * 0.48F, 0.026F);
            drawDiamond(matrix, consumer, center, ash, alpha * 0.50F, 0.46F + severity * 0.16F);
        }
    }

    private static int renderMaintenanceReconnect(Matrix4f matrix, VertexConsumer consumer, BlockPos altar,
                                                  Vec3 altarCore, RiftRitualVisualState visual, float ticks) {
        int repair = 0xFF76B06A;
        int signal = 0xFFD8DCFF;
        float pulse = Math.min(1.0F, visual.maintenanceTicks() / 44.0F);
        float alpha = 0.32F + pulse * 0.42F;
        Vec3 vesselCore = Vec3.atCenterOf(altar.east(2)).add(0.0, 0.92, 0.0);
        Vec3 maintenancePad = Vec3.atCenterOf(altar.west(2).south(2)).add(0.0, 0.42, 0.0);
        Vec3 spine = altarCore.add(0.0, 0.34 + pulse * 0.18, 0.0);

        drawPipe(matrix, consumer, maintenancePad, spine, signal, alpha * 0.64F, 0.026F);
        drawPipe(matrix, consumer, spine, vesselCore, repair, alpha * 0.72F, 0.030F);
        drawRepairSeed(matrix, consumer, maintenancePad, signal, alpha * 0.70F, 0.34F);
        drawSpark(matrix, consumer, spine, repair, alpha, 0.090F);

        int features = 4;
        for (int i = 0; i < NEAR_OFFSETS.length; i++) {
            BlockPos block = altar.offset(NEAR_OFFSETS[i]);
            float lanePulse = 0.42F + 0.42F * (float) Math.sin(ticks * 0.060F + i * 0.72F);
            float laneAlpha = alpha * lanePulse;
            Vec3 surface = Vec3.atCenterOf(block).add(0.0, 0.56, 0.0);
            Vec3 elbow = new Vec3(surface.x, spine.y, altarCore.z);
            drawPipe(matrix, consumer, spine, elbow, repair, laneAlpha * 0.68F, 0.024F);
            drawPipe(matrix, consumer, elbow, surface, repair, laneAlpha * 0.82F, 0.026F);
            drawRepairSeed(matrix, consumer, surface, repair, laneAlpha * 0.78F, 0.18F);
            features++;
        }
        return features;
    }

    private static NearExtractionCoverage renderNearExtraction(Matrix4f matrix, VertexConsumer consumer,
                                                               ClientLevel level, BlockPos altar,
                                                               Vec3 altarCore, int color, float extraction,
                                                               int phaseTicks, float ticks) {
        int marked = 0;
        int stripping = 0;
        int depletedCount = 0;
        int flowFeatures = 0;
        for (int i = 0; i < NEAR_OFFSETS.length; i++) {
            BlockPos block = altar.offset(NEAR_OFFSETS[i]);
            float phase = (ticks * (0.026F + extraction * 0.030F) + i * 0.17F) % 1.0F;
            float alpha = 0.58F + 0.34F * (float) Math.sin((phase + 0.15F) * Math.PI);
            boolean depleted = level.getBlockState(block).isAir();
            RiftRitualBlockExtraction.ExtractionStage stage = extractionStage(i, phaseTicks, depleted);
            if (stage == RiftRitualBlockExtraction.ExtractionStage.DEPLETED) {
                renderDepletedSocket(matrix, consumer, block, color, alpha, extraction);
                depletedCount++;
            } else if (stage == RiftRitualBlockExtraction.ExtractionStage.STRIPPING) {
                renderBlockMark(matrix, consumer, block, color, alpha * 0.82F);
                renderBlockStripping(matrix, consumer, block, color, alpha, extraction, phase);
                stripping++;
            } else {
                renderBlockMark(matrix, consumer, block, color, alpha);
                marked++;
            }

            Vec3 surface = Vec3.atCenterOf(block).add(0.0, 0.54, 0.0);
            Vec3 lift = surface.add(0.0, 0.52 + extraction * 0.32, 0.0);
            Vec3 elbow = new Vec3(surface.x, lift.y, altarCore.z);
            drawPipe(matrix, consumer, surface, lift, color, alpha * 0.90F, 0.040F);
            drawPipe(matrix, consumer, lift, elbow, color, alpha * 0.68F, 0.032F);
            drawPipe(matrix, consumer, elbow, altarCore, color, alpha * 0.82F, 0.036F);
            flowFeatures++;

            for (int mote = 0; mote < 3; mote++) {
                float t = (phase + mote * 0.31F) % 1.0F;
                Vec3 point = hardLinePoint(surface, lift, elbow, altarCore, t);
                drawSpark(matrix, consumer, point, color, alpha * (0.65F + t * 0.40F), 0.070F);
            }
        }
        return new NearExtractionCoverage(marked, stripping, depletedCount, flowFeatures);
    }

    private static RiftRitualBlockExtraction.ExtractionStage extractionStage(int targetIndex,
                                                                            int phaseTicks,
                                                                            boolean depleted) {
        if (depleted) {
            return RiftRitualBlockExtraction.ExtractionStage.DEPLETED;
        }
        int age = Math.max(0, phaseTicks - RiftRitualBlockExtraction.startTick(targetIndex));
        return RiftRitualBlockExtraction.stageAt(age, false);
    }

    private static void renderMediumField(Matrix4f matrix, VertexConsumer consumer, BlockPos altar,
                                          int color, float extraction, float ticks) {
        for (int i = 0; i < MEDIUM_OFFSETS.length; i++) {
            Vec3 center = Vec3.atCenterOf(altar.offset(MEDIUM_OFFSETS[i]));
            float pulse = 0.35F + 0.65F * (float) Math.sin(ticks * 0.045F + i * 1.3F);
            float alpha = (0.34F + extraction * 0.42F) * pulse;
            for (int mote = 0; mote < 7; mote++) {
                float angle = ticks * 0.035F + mote * 1.256F + i;
                Vec3 point = center.add(Math.cos(angle) * 0.72, Math.sin(angle * 1.7F) * 0.42,
                        Math.sin(angle) * 0.72);
                drawSpark(matrix, consumer, point, color, alpha, 0.080F + mote * 0.006F);
            }
            Vec3 down = center.add(0.0, -0.38, 0.0);
            Vec3 up = center.add(0.0, 0.68 + extraction * 0.48, 0.0);
            drawPipe(matrix, consumer, down, up, color, alpha * 0.86F, 0.035F);
            drawDiamond(matrix, consumer, center.add(0.0, 0.12, 0.0), color, alpha * 0.62F,
                    0.62F + extraction * 0.20F);
        }
    }

    private static void renderReturningRepair(Matrix4f matrix, VertexConsumer consumer, BlockPos altar,
                                              Vec3 altarCore, int color, float depletion, float ticks) {
        Vec3 vesselCore = Vec3.atCenterOf(altar.east(2)).add(0.0, 0.92, 0.0);
        for (int i = 0; i < NEAR_OFFSETS.length; i++) {
            BlockPos block = altar.offset(NEAR_OFFSETS[i]);
            float phase = (ticks * 0.030F + i * 0.16F) % 1.0F;
            float alpha = 0.54F + 0.34F * (float) Math.sin((phase + 0.10F) * Math.PI);
            Vec3 surface = Vec3.atCenterOf(block).add(0.0, 0.56, 0.0);
            Vec3 lift = surface.add(0.0, 0.72, 0.0);
            Vec3 elbow = new Vec3(surface.x, lift.y, altarCore.z);

            drawRepairSeed(matrix, consumer, surface, color, alpha, 0.24F + depletion * 0.08F);
            drawPipe(matrix, consumer, vesselCore, altarCore, color, alpha * 0.42F, 0.028F);
            drawPipe(matrix, consumer, altarCore, elbow, color, alpha * 0.78F, 0.034F);
            drawPipe(matrix, consumer, elbow, lift, color, alpha * 0.62F, 0.030F);
            drawPipe(matrix, consumer, lift, surface, color, alpha * 0.88F, 0.036F);

            for (int mote = 0; mote < 3; mote++) {
                float t = (phase + mote * 0.28F) % 1.0F;
                Vec3 point = hardLinePoint(surface, lift, elbow, altarCore, 1.0F - t);
                drawSpark(matrix, consumer, point, color, alpha * (0.55F + t * 0.42F), 0.075F);
            }
        }
        for (int i = 0; i < MEDIUM_OFFSETS.length; i++) {
            Vec3 center = Vec3.atCenterOf(altar.offset(MEDIUM_OFFSETS[i]));
            float pulse = 0.45F + 0.45F * (float) Math.sin(ticks * 0.038F + i);
            drawRepairSeed(matrix, consumer, center, color, pulse, 0.42F);
        }
    }

    private static void renderDepletedField(Matrix4f matrix, VertexConsumer consumer, BlockPos altar,
                                            int color, float depletion, float ticks) {
        int cold = 0xFF7D8090;
        for (int i = 0; i < MEDIUM_OFFSETS.length; i++) {
            Vec3 center = Vec3.atCenterOf(altar.offset(MEDIUM_OFFSETS[i])).add(0.0, 0.35, 0.0);
            float flicker = 0.42F + 0.38F * (float) Math.sin(ticks * 0.060F + i * 1.4F);
            float alpha = (depletion - 0.70F) * flicker;
            Vec3 low = center.add(0.0, -0.70, 0.0);
            Vec3 high = center.add(0.0, 1.20 + depletion * 0.80, 0.0);
            drawPipe(matrix, consumer, low, high, cold, alpha * 0.72F, 0.055F);
            drawDiamond(matrix, consumer, center.add(0.0, 0.34, 0.0), color, alpha * 0.50F,
                    0.82F + depletion * 0.18F);
            for (int mote = 0; mote < 4; mote++) {
                float angle = ticks * 0.028F + mote * 1.57F + i;
                Vec3 point = center.add(Math.cos(angle) * 1.08, Math.sin(angle * 1.2F) * 0.54,
                        Math.sin(angle) * 1.08);
                drawSpark(matrix, consumer, point, cold, alpha * 0.86F, 0.070F);
            }
        }
    }

    private static void renderBlockMark(Matrix4f matrix, VertexConsumer consumer, BlockPos block,
                                        int color, float alpha) {
        double minX = block.getX() + 0.16;
        double maxX = block.getX() + 0.84;
        double y = block.getY() + 1.014;
        double minZ = block.getZ() + 0.16;
        double maxZ = block.getZ() + 0.84;
        Vec3 a = new Vec3(minX, y, minZ);
        Vec3 b = new Vec3(maxX, y, minZ);
        Vec3 c = new Vec3(maxX, y, maxZ);
        Vec3 d = new Vec3(minX, y, maxZ);
        drawQuad(matrix, consumer, a, b, c, d, color, alpha * 0.20F);
        drawSegment(matrix, consumer, a, b, color, alpha, 0.034F);
        drawSegment(matrix, consumer, b, c, color, alpha, 0.034F);
        drawSegment(matrix, consumer, c, d, color, alpha, 0.034F);
        drawSegment(matrix, consumer, d, a, color, alpha, 0.034F);
        drawSegment(matrix, consumer, a, c, color, alpha * 0.58F, 0.020F);
        drawSegment(matrix, consumer, b, d, color, alpha * 0.58F, 0.020F);
        Vec3 center = Vec3.atCenterOf(block).add(0.0, 0.52, 0.0);
        drawSpark(matrix, consumer, center, color, alpha * 0.90F, 0.085F);
    }

    private static void renderBlockStripping(Matrix4f matrix, VertexConsumer consumer, BlockPos block,
                                             int color, float alpha, float extraction, float phase) {
        double minX = block.getX() + 0.10;
        double maxX = block.getX() + 0.90;
        double minY = block.getY() + 0.18;
        double maxY = block.getY() + 1.08;
        double minZ = block.getZ() + 0.10;
        double maxZ = block.getZ() + 0.90;
        Vec3 center = Vec3.atCenterOf(block).add(0.0, 0.32, 0.0);
        Vec3 lift = center.add(0.0, 0.78 + extraction * 0.40, 0.0);
        float stripAlpha = alpha * (0.72F + extraction * 0.22F);

        Vec3[] corners = {
                new Vec3(minX, maxY, minZ),
                new Vec3(maxX, maxY, minZ),
                new Vec3(maxX, maxY, maxZ),
                new Vec3(minX, maxY, maxZ)
        };
        Vec3[] lowerCorners = {
                new Vec3(minX, minY, minZ),
                new Vec3(maxX, minY, minZ),
                new Vec3(maxX, minY, maxZ),
                new Vec3(minX, minY, maxZ)
        };
        for (int i = 0; i < corners.length; i++) {
            Vec3 corner = corners[i];
            Vec3 lower = lowerCorners[i];
            drawPipe(matrix, consumer, lower, corner, color, stripAlpha * 0.70F, 0.020F);
            drawPipe(matrix, consumer, corner, lift, color, stripAlpha * 0.86F, 0.026F);
            Vec3 shard = corner.lerp(lift, 0.42D + i * 0.06D)
                    .add(Math.sin((phase + i * 0.19F) * Math.PI * 2.0F) * 0.08,
                            Math.cos((phase + i * 0.13F) * Math.PI * 2.0F) * 0.05,
                            Math.cos((phase + i * 0.17F) * Math.PI * 2.0F) * 0.08);
            drawDiamond(matrix, consumer, shard, color, stripAlpha * 0.72F, 0.11F + i * 0.012F);
        }

        for (int mote = 0; mote < 5; mote++) {
            float t = (phase + mote * 0.19F) % 1.0F;
            Vec3 point = center.lerp(lift, t)
                    .add(Math.sin(t * Math.PI * 2.0F + mote) * 0.18,
                            Math.cos(t * Math.PI * 2.0F + mote * 0.7F) * 0.10,
                            Math.cos(t * Math.PI * 2.0F + mote) * 0.18);
            drawSpark(matrix, consumer, point, color, stripAlpha * (0.70F + t * 0.24F),
                    0.060F + mote * 0.006F);
        }
    }

    private static void renderDepletedSocket(Matrix4f matrix, VertexConsumer consumer, BlockPos block,
                                             int color, float alpha, float extraction) {
        double minX = block.getX() + 0.12;
        double maxX = block.getX() + 0.88;
        double y = block.getY() + 0.10;
        double minZ = block.getZ() + 0.12;
        double maxZ = block.getZ() + 0.88;
        Vec3 a = new Vec3(minX, y, minZ);
        Vec3 b = new Vec3(maxX, y, minZ);
        Vec3 c = new Vec3(maxX, y, maxZ);
        Vec3 d = new Vec3(minX, y, maxZ);
        Vec3 center = Vec3.atCenterOf(block).add(0.0, -0.36, 0.0);
        drawQuad(matrix, consumer, a, b, c, d, SHADOW, alpha * 0.34F);
        drawSegment(matrix, consumer, a, b, color, alpha * 0.82F, 0.030F);
        drawSegment(matrix, consumer, b, c, color, alpha * 0.82F, 0.030F);
        drawSegment(matrix, consumer, c, d, color, alpha * 0.82F, 0.030F);
        drawSegment(matrix, consumer, d, a, color, alpha * 0.82F, 0.030F);
        drawDiamond(matrix, consumer, center.add(0.0, 0.20, 0.0), color, alpha * 0.46F,
                0.34F + extraction * 0.16F);
        drawSpark(matrix, consumer, center, color, alpha, 0.095F);
    }

    private static Vec3 hardLinePoint(Vec3 a, Vec3 b, Vec3 c, Vec3 d, float t) {
        if (t < 0.33F) {
            return a.lerp(b, t / 0.33F);
        }
        if (t < 0.66F) {
            return b.lerp(c, (t - 0.33F) / 0.33F);
        }
        return c.lerp(d, (t - 0.66F) / 0.34F);
    }

    private static void drawSegment(Matrix4f matrix, VertexConsumer consumer, Vec3 a, Vec3 b,
                                    int color, float alpha, float width) {
        Vec3 dir = b.subtract(a);
        Vec3 side = new Vec3(-dir.z, 0.0, dir.x);
        if (side.lengthSqr() < 0.000001) {
            side = new Vec3(width, 0.0, 0.0);
        } else {
            side = side.normalize().scale(width);
        }
        vertex(matrix, consumer, a.add(side), color, alpha);
        vertex(matrix, consumer, a.subtract(side), color, alpha);
        vertex(matrix, consumer, b.subtract(side), color, alpha);
        vertex(matrix, consumer, b.add(side), color, alpha);
    }

    private static void drawPipe(Matrix4f matrix, VertexConsumer consumer, Vec3 a, Vec3 b,
                                 int color, float alpha, float width) {
        drawSegment(matrix, consumer, a, b, SHADOW, alpha * 0.42F, width * 2.1F);
        drawSegment(matrix, consumer, a, b, color, alpha, width);
    }

    private static void drawDiamond(Matrix4f matrix, VertexConsumer consumer, Vec3 center,
                                    int color, float alpha, float radius) {
        Vec3 north = center.add(0.0, 0.0, -radius);
        Vec3 east = center.add(radius, 0.0, 0.0);
        Vec3 south = center.add(0.0, 0.0, radius);
        Vec3 west = center.add(-radius, 0.0, 0.0);
        drawSegment(matrix, consumer, north, east, color, alpha, 0.026F);
        drawSegment(matrix, consumer, east, south, color, alpha, 0.026F);
        drawSegment(matrix, consumer, south, west, color, alpha, 0.026F);
        drawSegment(matrix, consumer, west, north, color, alpha, 0.026F);
    }

    private static void drawRepairSeed(Matrix4f matrix, VertexConsumer consumer, Vec3 center,
                                       int color, float alpha, float radius) {
        Vec3 up = center.add(0.0, radius, 0.0);
        Vec3 down = center.add(0.0, -radius * 0.55, 0.0);
        Vec3 north = center.add(0.0, 0.0, -radius);
        Vec3 east = center.add(radius, 0.0, 0.0);
        Vec3 south = center.add(0.0, 0.0, radius);
        Vec3 west = center.add(-radius, 0.0, 0.0);
        drawSegment(matrix, consumer, north, up, color, alpha, 0.026F);
        drawSegment(matrix, consumer, east, up, color, alpha, 0.026F);
        drawSegment(matrix, consumer, south, up, color, alpha, 0.026F);
        drawSegment(matrix, consumer, west, up, color, alpha, 0.026F);
        drawSegment(matrix, consumer, north, down, color, alpha * 0.58F, 0.020F);
        drawSegment(matrix, consumer, east, down, color, alpha * 0.58F, 0.020F);
        drawSegment(matrix, consumer, south, down, color, alpha * 0.58F, 0.020F);
        drawSegment(matrix, consumer, west, down, color, alpha * 0.58F, 0.020F);
    }

    private static void drawQuad(Matrix4f matrix, VertexConsumer consumer, Vec3 a, Vec3 b, Vec3 c, Vec3 d,
                                 int color, float alpha) {
        vertex(matrix, consumer, a, color, alpha);
        vertex(matrix, consumer, b, color, alpha);
        vertex(matrix, consumer, c, color, alpha);
        vertex(matrix, consumer, d, color, alpha);
    }

    private static void drawSpark(Matrix4f matrix, VertexConsumer consumer, Vec3 point,
                                  int color, float alpha, float radius) {
        vertex(matrix, consumer, point.add(-radius, 0.0, 0.0), color, alpha);
        vertex(matrix, consumer, point.add(0.0, radius, 0.0), color, alpha);
        vertex(matrix, consumer, point.add(radius, 0.0, 0.0), color, alpha);
        vertex(matrix, consumer, point.add(0.0, -radius, 0.0), color, alpha);
    }

    private static void vertex(Matrix4f matrix, VertexConsumer consumer, Vec3 point, int color, float alpha) {
        float r = ((color >> 16) & 0xFF) / 255.0F;
        float g = ((color >> 8) & 0xFF) / 255.0F;
        float b = (color & 0xFF) / 255.0F;
        consumer.addVertex(matrix, (float) point.x, (float) point.y, (float) point.z)
                .setColor(r, g, b, Math.max(0.0F, Math.min(1.0F, alpha)));
    }

    private static float clamp01(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) {
            return 0.0F;
        }
        return Math.max(0.0F, Math.min(1.0F, value));
    }

    private record NearExtractionCoverage(int marked, int stripping, int depleted, int flowFeatures) {
    }
}
