package com.arsenalgraft.client.rift;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.rift.RiftRitualPhase;
import com.arsenalgraft.rift.RiftRitualRoute;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.List;

/** Draws route-specific marks on native backlash mobs. */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class RiftBacklashVisuals {
    private static final int MAX_MARKED_MOBS = 12;
    private static final double MARK_RANGE = 64.0D;
    private static final int SHADOW = 0xFF1B1712;
    private static final int MECHANICAL_GEAR = 0xFFFFB247;
    private static final int MAGIC_DANGER = 0xFFE04BD8;
    private static final int BIO_DANGER = 0xFF5C1830;
    private static final int BIO_VEIN = 0xFFB86A70;
    private static final int VALIDATION_MAX_AGE_TICKS = 20;
    private static final RiftBacklashVisualValidation VALIDATION = new RiftBacklashVisualValidation();

    private static BlockPos cachedAltar;

    private RiftBacklashVisuals() {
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
        if (!visual.phase().active() || visual.backlashThreat() <= 0) {
            return;
        }
        BlockPos altar = RiftSceneLocator.findMechanicalAltar(mc.level, mc.player.blockPosition(), cachedAltar);
        if (altar == null) {
            cachedAltar = null;
            return;
        }
        cachedAltar = altar;
        Vec3 altarCenter = Vec3.atCenterOf(altar);
        List<Monster> monsters = nearbyMonsters(mc.level, altarCenter);
        if (monsters.isEmpty()) {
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
        int color = routeDangerColor(visual);

        int rendered = 0;
        for (Monster monster : monsters) {
            renderMobMarker(matrix, consumer, monster, altarCenter, visual, color, ticks);
            rendered++;
            if (rendered >= MAX_MARKED_MOBS) {
                break;
            }
        }
        long gameTime = mc.level.getGameTime();
        VALIDATION.record(visual.route().visualSide(), visual.phase(), rendered, gameTime);
        int impactFeatures = renderAltarImpact(matrix, consumer, altarCenter.add(0.0, 1.08, 0.0),
                color, ticks, visual.backlashThreat(), visual.altarHitTicks(), visual.route().visualSide());
        if (visual.altarHitTicks() > 0) {
            RiftVisualCoverageValidation.recordGlobal(RiftVisualCoverageValidation.Layer.ALTAR_IMPACT,
                    visual.route().visualSide(), visual.phase(), impactFeatures, gameTime);
        }

        poseStack.popPose();
        buffer.endBatch(RenderType.lightning());
    }

    public static boolean hasFreshModifierCoverage(RiftRitualRoute.VisualSide side, int minMobs, long gameTime) {
        return VALIDATION.hasFreshCoverage(side, RiftRitualPhase.CRITICAL,
                minMobs, gameTime, VALIDATION_MAX_AGE_TICKS);
    }

    public static void requireFreshModifierCoverage(RiftRitualRoute.VisualSide side, int minMobs, long gameTime) {
        if (!hasFreshModifierCoverage(side, minMobs, gameTime)) {
            throw new IllegalStateException("[riftBacklashVisual] missing modifier coverage: "
                    + VALIDATION.describeFreshCoverage(side, RiftRitualPhase.CRITICAL,
                    minMobs, gameTime, VALIDATION_MAX_AGE_TICKS));
        }
        ArsenalGraft.LOGGER.info("[riftBacklashVisual] modifier side={} mobs={} coverage={}",
                side, VALIDATION.mobCount(side), VALIDATION.summary(gameTime));
    }

    private static List<Monster> nearbyMonsters(ClientLevel level, Vec3 altarCenter) {
        AABB area = AABB.ofSize(altarCenter, MARK_RANGE * 2.0D, 32.0D, MARK_RANGE * 2.0D);
        return level.getEntitiesOfClass(Monster.class, area,
                monster -> monster.isAlive() && monster.position().distanceToSqr(altarCenter) <= MARK_RANGE * MARK_RANGE);
    }

    private static void renderMobMarker(Matrix4f matrix, VertexConsumer consumer, Monster monster,
                                        Vec3 altarCenter, RiftRitualVisualState visual,
                                        int color, float ticks) {
        Vec3 feet = monster.position();
        Vec3 chest = feet.add(0.0, monster.getBbHeight() * 0.62D, 0.0);
        double distance = feet.distanceTo(altarCenter);
        float nearBoost = distance <= 12.0D ? 1.0F : 0.68F;
        float alpha = (0.48F + Math.min(0.42F, visual.backlashThreat() / 24.0F)) * nearBoost;
        float radius = Math.max(0.38F, monster.getBbWidth() * 0.70F);

        drawPathToAltar(matrix, consumer, feet.add(0.0, 0.08, 0.0), altarCenter.add(0.0, 0.08, 0.0),
                color, alpha * 0.82F, ticks);
        if (distance <= 12.0D) {
            drawPipe(matrix, consumer, chest, altarCenter.add(0.0, 0.92, 0.0), color,
                    alpha * 0.42F, 0.020F);
        }
        drawFootRing(matrix, consumer, feet.add(0.0, 0.06, 0.0), color, alpha, radius);

        switch (visual.route().visualSide()) {
            case MECHANICAL -> renderMechanicalOverload(matrix, consumer, chest, color, alpha, radius, ticks);
            case MAGIC -> renderMagicBacklash(matrix, consumer, monster, chest, color, alpha, radius, ticks);
            case BIO -> renderBioBacklash(matrix, consumer, chest, altarCenter, alpha, radius, ticks);
            case HYBRID -> renderHybridBacklash(matrix, consumer, monster, chest, altarCenter,
                    color, alpha, radius, ticks);
        }
    }

    private static int routeDangerColor(RiftRitualVisualState visual) {
        if (!visual.phase().dangerous()) {
            return visual.primaryColor();
        }
        return switch (visual.route().visualSide()) {
            case MECHANICAL -> RiftCuboidRenderer.DANGER;
            case MAGIC -> MAGIC_DANGER;
            case BIO -> BIO_DANGER;
            case HYBRID -> visual.accentColor();
        };
    }

    private static void drawPathToAltar(Matrix4f matrix, VertexConsumer consumer, Vec3 from, Vec3 to,
                                        int color, float alpha, float ticks) {
        Vec3 flat = new Vec3(to.x - from.x, 0.0, to.z - from.z);
        if (flat.lengthSqr() < 0.001D) {
            return;
        }
        Vec3 direction = flat.normalize();
        double length = Math.min(5.2D, flat.length());
        for (int i = 1; i <= 5; i++) {
            double phase = ((ticks * 0.045D) + i * 0.18D) % 1.0D;
            Vec3 center = from.add(direction.scale(length * Math.min(1.0D, i * 0.18D + phase * 0.10D)));
            drawPipe(matrix, consumer, center.subtract(direction.scale(0.18D)),
                    center.add(direction.scale(0.18D)), color, alpha * (0.45F + i * 0.08F), 0.024F);
        }
    }

    private static void drawFootRing(Matrix4f matrix, VertexConsumer consumer, Vec3 center,
                                     int color, float alpha, float radius) {
        Vec3 north = center.add(0.0, 0.0, -radius);
        Vec3 east = center.add(radius, 0.0, 0.0);
        Vec3 south = center.add(0.0, 0.0, radius);
        Vec3 west = center.add(-radius, 0.0, 0.0);
        drawPipe(matrix, consumer, north, east, color, alpha * 0.72F, 0.022F);
        drawPipe(matrix, consumer, east, south, color, alpha * 0.72F, 0.022F);
        drawPipe(matrix, consumer, south, west, color, alpha * 0.72F, 0.022F);
        drawPipe(matrix, consumer, west, north, color, alpha * 0.72F, 0.022F);
    }

    private static void renderMechanicalOverload(Matrix4f matrix, VertexConsumer consumer, Vec3 chest,
                                                 int color, float alpha, float radius, float ticks) {
        drawGearMark(matrix, consumer, chest, color, alpha, radius * 0.92F, ticks);
        float faceRadius = Math.max(0.44F, radius * 1.02F);
        drawGearFace(matrix, consumer, chest.add(0.0, 0.14D, 0.0), MECHANICAL_GEAR, alpha, faceRadius, ticks);
        drawSideGearFace(matrix, consumer, chest.add(0.0, 0.10D, 0.0), MECHANICAL_GEAR,
                alpha * 0.78F, faceRadius * 0.84F, ticks);
        for (int i = 0; i < 4; i++) {
            double angle = ticks * 0.13D + i * Math.PI * 0.5D;
            Vec3 joint = chest.add(Math.cos(angle) * radius, (i % 2 == 0 ? 0.22 : -0.22),
                    Math.sin(angle) * radius);
            drawSpark(matrix, consumer, joint, color, alpha * 0.9F, 0.075F);
        }
    }

    private static void renderMagicBacklash(Matrix4f matrix, VertexConsumer consumer, Monster monster,
                                            Vec3 chest, int color, float alpha, float radius, float ticks) {
        int echo = 0xFFD8DCFF;
        double base = ticks * 0.055D + monster.getId() * 0.17D;
        for (int i = 0; i < 3; i++) {
            double angle = base + i * Math.PI * 2.0D / 3.0D;
            Vec3 rune = chest.add(Math.cos(angle) * radius * 1.08D, 0.22D + i * 0.18D,
                    Math.sin(angle) * radius * 1.08D);
            drawDiamondGlyph(matrix, consumer, rune, i == 1 ? color : echo, alpha * (0.74F + i * 0.08F),
                    0.16F + i * 0.025F);
            drawPipe(matrix, consumer, rune.add(0.0, -0.18D, 0.0), rune.add(0.0, 0.20D, 0.0),
                    color, alpha * 0.52F, 0.018F);
        }
        drawDiamondGlyph(matrix, consumer, chest.add(0.0, 0.30D, 0.0), color, alpha, radius * 0.36F);
    }

    private static void renderBioBacklash(Matrix4f matrix, VertexConsumer consumer, Vec3 chest,
                                          Vec3 altarCenter, float alpha, float radius, float ticks) {
        Vec3 leftShoulder = chest.add(-radius * 0.72D, 0.32D, 0.0);
        Vec3 rightShoulder = chest.add(radius * 0.72D, 0.28D, 0.0);
        Vec3 leftHip = chest.add(-radius * 0.42D, -0.48D, 0.0);
        Vec3 rightHip = chest.add(radius * 0.38D, -0.44D, 0.0);
        drawPipe(matrix, consumer, leftShoulder, rightHip, BIO_VEIN, alpha * 0.86F, 0.022F);
        drawPipe(matrix, consumer, rightShoulder, leftHip, BIO_DANGER, alpha * 0.78F, 0.020F);
        drawPipe(matrix, consumer, chest.add(0.0, 0.42D, -radius * 0.28D),
                chest.add(0.0, -0.52D, radius * 0.34D), BIO_VEIN, alpha * 0.74F, 0.018F);
        drawFootRing(matrix, consumer, chest.add(0.0, -0.12D, 0.0), BIO_DANGER,
                alpha * (0.34F + 0.22F * (float) Math.sin(ticks * 0.18D)), radius * 0.78F);

        Vec3 towardAltar = altarCenter.subtract(chest);
        if (towardAltar.lengthSqr() > 0.001D) {
            towardAltar = towardAltar.normalize();
        }
        for (int i = 0; i < 4; i++) {
            double angle = ticks * 0.075D + i * Math.PI * 0.5D;
            Vec3 spore = chest.add(Math.cos(angle) * radius * 1.12D, 0.10D + i * 0.08D,
                    Math.sin(angle) * radius * 1.12D);
            drawSpark(matrix, consumer, spore, i % 2 == 0 ? BIO_VEIN : BIO_DANGER, alpha * 0.64F, 0.060F);
            drawPipe(matrix, consumer, spore, spore.add(towardAltar.scale(0.30D)),
                    BIO_DANGER, alpha * 0.34F, 0.014F);
        }
    }

    private static void renderHybridBacklash(Matrix4f matrix, VertexConsumer consumer, Monster monster,
                                             Vec3 chest, Vec3 altarCenter, int color,
                                             float alpha, float radius, float ticks) {
        int variant = Math.floorMod(monster.getId(), 3);
        if (variant == 0) {
            renderMechanicalOverload(matrix, consumer, chest, RiftCuboidRenderer.DANGER,
                    alpha * 0.90F, radius, ticks);
            renderMagicBacklash(matrix, consumer, monster, chest, color, alpha * 0.42F, radius * 0.86F, ticks);
        } else if (variant == 1) {
            renderMagicBacklash(matrix, consumer, monster, chest, MAGIC_DANGER, alpha * 0.92F, radius, ticks);
            renderBioBacklash(matrix, consumer, chest, altarCenter, alpha * 0.40F, radius * 0.90F, ticks);
        } else {
            renderBioBacklash(matrix, consumer, chest, altarCenter, alpha * 0.92F, radius, ticks);
            renderMechanicalOverload(matrix, consumer, chest, RiftCuboidRenderer.HEAT,
                    alpha * 0.36F, radius * 0.82F, ticks);
        }
    }

    private static void drawGearMark(Matrix4f matrix, VertexConsumer consumer, Vec3 center,
                                     int color, float alpha, float radius, float ticks) {
        for (int tooth = 0; tooth < 8; tooth++) {
            double angle = ticks * 0.035D + tooth * Math.PI * 0.25D;
            Vec3 inner = center.add(Math.cos(angle) * radius * 0.55D, Math.sin(angle * 1.3D) * 0.06D,
                    Math.sin(angle) * radius * 0.55D);
            Vec3 outer = center.add(Math.cos(angle) * radius * 0.86D, Math.sin(angle * 1.3D) * 0.06D,
                    Math.sin(angle) * radius * 0.86D);
            drawPipe(matrix, consumer, inner, outer, color, alpha, 0.026F);
        }
        drawSpark(matrix, consumer, center, color, alpha * 0.92F, radius * 0.20F);
    }

    private static void drawGearFace(Matrix4f matrix, VertexConsumer consumer, Vec3 center,
                                     int color, float alpha, float radius, float ticks) {
        Vec3[] points = new Vec3[8];
        double spin = ticks * 0.018D;
        for (int i = 0; i < points.length; i++) {
            double angle = spin + i * Math.PI * 0.25D;
            points[i] = center.add(Math.cos(angle) * radius, Math.sin(angle) * radius, 0.0D);
        }
        for (int i = 0; i < points.length; i++) {
            Vec3 current = points[i];
            Vec3 next = points[(i + 1) % points.length];
            double angle = spin + i * Math.PI * 0.25D;
            Vec3 tooth = center.add(Math.cos(angle) * radius * 1.28D,
                    Math.sin(angle) * radius * 1.28D, 0.0D);
            drawPipe(matrix, consumer, current, next, color, alpha * 0.82F, 0.026F);
            drawPipe(matrix, consumer, current, tooth, color, alpha, 0.030F);
        }
        drawDiamondGlyph(matrix, consumer, center, color, alpha * 0.78F, radius * 0.36F);
    }

    private static void drawSideGearFace(Matrix4f matrix, VertexConsumer consumer, Vec3 center,
                                         int color, float alpha, float radius, float ticks) {
        Vec3[] points = new Vec3[8];
        double spin = ticks * 0.018D + Math.PI * 0.125D;
        for (int i = 0; i < points.length; i++) {
            double angle = spin + i * Math.PI * 0.25D;
            points[i] = center.add(0.0D, Math.sin(angle) * radius, Math.cos(angle) * radius);
        }
        for (int i = 0; i < points.length; i++) {
            Vec3 current = points[i];
            Vec3 next = points[(i + 1) % points.length];
            double angle = spin + i * Math.PI * 0.25D;
            Vec3 tooth = center.add(0.0D, Math.sin(angle) * radius * 1.24D,
                    Math.cos(angle) * radius * 1.24D);
            drawPipe(matrix, consumer, current, next, color, alpha * 0.62F, 0.022F);
            drawPipe(matrix, consumer, current, tooth, color, alpha * 0.82F, 0.026F);
        }
    }

    private static int renderAltarImpact(Matrix4f matrix, VertexConsumer consumer, Vec3 altarCore,
                                         int color, float ticks, int threat, int hitTicks,
                                         RiftRitualRoute.VisualSide side) {
        float hit = Math.min(1.0F, hitTicks / 34.0F);
        int sparks = Math.min(7, 3 + threat / 3);
        for (int i = 0; i < sparks; i++) {
            double angle = ticks * 0.18D + i * Math.PI * 2.0D / sparks;
            Vec3 point = altarCore.add(Math.cos(angle) * 0.74D, Math.sin(ticks * 0.21D + i) * 0.22D,
                    Math.sin(angle) * 0.74D);
            drawPipe(matrix, consumer, point, point.add(Math.cos(angle) * 0.28D, 0.08D,
                    Math.sin(angle) * 0.28D), color, 0.58F + hit * 0.34F, 0.034F + hit * 0.012F);
            if (side == RiftRitualRoute.VisualSide.MAGIC) {
                drawDiamondGlyph(matrix, consumer, point, color, 0.82F, 0.13F);
            } else {
                drawSpark(matrix, consumer, point, color, 0.95F, 0.120F);
            }
        }
        float ringRadius = 0.92F;
        Vec3 north = altarCore.add(0.0, -0.34, -ringRadius);
        Vec3 east = altarCore.add(ringRadius, -0.34, 0.0);
        Vec3 south = altarCore.add(0.0, -0.34, ringRadius);
        Vec3 west = altarCore.add(-ringRadius, -0.34, 0.0);
        drawPipe(matrix, consumer, north, east, color, 0.54F, 0.028F);
        drawPipe(matrix, consumer, east, south, color, 0.54F, 0.028F);
        drawPipe(matrix, consumer, south, west, color, 0.54F, 0.028F);
        drawPipe(matrix, consumer, west, north, color, 0.54F, 0.028F);
        if (hitTicks > 0) {
            int white = 0xFFFFFFFF;
            drawPipe(matrix, consumer, altarCore.add(-0.62, -0.08, -0.22),
                    altarCore.add(0.56, 0.18, 0.28), white, 0.74F + hit * 0.24F, 0.022F);
            drawPipe(matrix, consumer, altarCore.add(0.42, -0.12, -0.50),
                    altarCore.add(-0.48, 0.22, 0.46), white, 0.64F + hit * 0.22F, 0.020F);
            drawPipe(matrix, consumer, altarCore.add(-0.18, 0.28, -0.62),
                    altarCore.add(0.20, -0.18, 0.62), white, 0.58F + hit * 0.24F, 0.018F);
        }
        if (side == RiftRitualRoute.VisualSide.BIO) {
            drawFootRing(matrix, consumer, altarCore.add(0.0, -0.18D, 0.0), BIO_DANGER, 0.48F, 1.16F);
        }
        return sparks + 4 + (hitTicks > 0 ? 3 : 0) + (side == RiftRitualRoute.VisualSide.BIO ? 1 : 0);
    }

    private static void drawDiamondGlyph(Matrix4f matrix, VertexConsumer consumer, Vec3 center,
                                         int color, float alpha, float radius) {
        Vec3 top = center.add(0.0, radius, 0.0);
        Vec3 right = center.add(radius, 0.0, 0.0);
        Vec3 bottom = center.add(0.0, -radius, 0.0);
        Vec3 left = center.add(-radius, 0.0, 0.0);
        drawPipe(matrix, consumer, top, right, color, alpha, 0.016F);
        drawPipe(matrix, consumer, right, bottom, color, alpha, 0.016F);
        drawPipe(matrix, consumer, bottom, left, color, alpha, 0.016F);
        drawPipe(matrix, consumer, left, top, color, alpha, 0.016F);
        drawPipe(matrix, consumer, center.add(0.0, 0.0, -radius * 0.58D),
                center.add(0.0, 0.0, radius * 0.58D), color, alpha * 0.55F, 0.012F);
    }

    private static void drawPipe(Matrix4f matrix, VertexConsumer consumer, Vec3 a, Vec3 b,
                                 int color, float alpha, float width) {
        drawSegment(matrix, consumer, a, b, SHADOW, alpha * 0.42F, width * 2.0F);
        drawSegment(matrix, consumer, a, b, color, alpha, width);
    }

    private static void drawSegment(Matrix4f matrix, VertexConsumer consumer, Vec3 a, Vec3 b,
                                    int color, float alpha, float width) {
        Vec3 dir = b.subtract(a);
        Vec3 side = new Vec3(-dir.z, 0.0, dir.x);
        if (side.lengthSqr() < 0.000001D) {
            side = new Vec3(width, 0.0, 0.0);
        } else {
            side = side.normalize().scale(width);
        }
        vertex(matrix, consumer, a.add(side), color, alpha);
        vertex(matrix, consumer, a.subtract(side), color, alpha);
        vertex(matrix, consumer, b.subtract(side), color, alpha);
        vertex(matrix, consumer, b.add(side), color, alpha);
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
}
