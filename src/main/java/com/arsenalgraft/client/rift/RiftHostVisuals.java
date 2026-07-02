package com.arsenalgraft.client.rift;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.BodyHostType;
import com.arsenalgraft.entity.BodyHostEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.List;

/** Draws deployed body-host ward rings and recent neural relay flashes. */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class RiftHostVisuals {
    private static final int MAX_HOSTS = 8;
    private static final double HOST_RANGE = 64.0D;
    private static final int SHADOW = 0xFF141C22;
    private static final int LINK_CORE = 0xFFD8F4FF;
    private static final int LINK_EDGE = 0xFF5FA8FF;
    private static final int MAGIC = 0xFFB8A2FF;
    private static final int MECHANICAL = 0xFFFFB247;
    private static final int FLESH = 0xFFB86A70;
    private static final int FLESH_DARK = 0xFF5C1830;

    private RiftHostVisuals() {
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
        if (!visual.phase().active() || visual.deployedHosts() <= 0) {
            return;
        }
        List<BodyHostEntity> hosts = nearbyHosts(mc.level, mc.player.position());
        if (hosts.isEmpty()) {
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

        int rendered = 0;
        for (BodyHostEntity host : hosts) {
            renderHost(matrix, consumer, mc, host, ticks);
            rendered++;
            if (rendered >= MAX_HOSTS) {
                break;
            }
        }
        poseStack.popPose();
        buffer.endBatch(RenderType.lightning());
    }

    private static List<BodyHostEntity> nearbyHosts(ClientLevel level, Vec3 center) {
        AABB area = AABB.ofSize(center, HOST_RANGE * 2.0D, 32.0D, HOST_RANGE * 2.0D);
        return level.getEntitiesOfClass(BodyHostEntity.class, area,
                host -> host.isAlive() && host.position().distanceToSqr(center) <= HOST_RANGE * HOST_RANGE);
    }

    private static void renderHost(Matrix4f matrix, VertexConsumer consumer, Minecraft mc,
                                   BodyHostEntity host, float ticks) {
        Vec3 feet = host.position().add(0.0, 0.08D, 0.0);
        Vec3 chest = host.position().add(0.0, host.getBbHeight() * 0.62D, 0.0);
        int color = hostColor(host);
        float radius = Math.max(0.58F, host.getBbWidth() * 0.84F);
        float pulse = 0.72F + 0.20F * (float) Math.sin(ticks * 0.075F + host.getId());

        renderDeploymentRing(matrix, consumer, feet, color, radius, pulse);
        renderRouteGlyph(matrix, consumer, host, chest, color, radius, pulse, ticks);
        if (host.hasRecentNeuralRelayPulse()) {
            renderNeuralRelay(matrix, consumer, mc, host, chest, ticks);
        }
    }

    private static void renderDeploymentRing(Matrix4f matrix, VertexConsumer consumer, Vec3 center,
                                             int color, float radius, float pulse) {
        Vec3 north = center.add(0.0, 0.0, -radius);
        Vec3 east = center.add(radius, 0.0, 0.0);
        Vec3 south = center.add(0.0, 0.0, radius);
        Vec3 west = center.add(-radius, 0.0, 0.0);
        drawPipe(matrix, consumer, north, east, color, 0.62F * pulse, 0.025F);
        drawPipe(matrix, consumer, east, south, color, 0.62F * pulse, 0.025F);
        drawPipe(matrix, consumer, south, west, color, 0.62F * pulse, 0.025F);
        drawPipe(matrix, consumer, west, north, color, 0.62F * pulse, 0.025F);

        drawPipe(matrix, consumer, center.add(-radius * 0.30D, 0.0, -radius * 0.30D),
                center.add(radius * 0.30D, 0.0, radius * 0.30D), color, 0.34F * pulse, 0.018F);
        drawPipe(matrix, consumer, center.add(radius * 0.30D, 0.0, -radius * 0.30D),
                center.add(-radius * 0.30D, 0.0, radius * 0.30D), color, 0.34F * pulse, 0.018F);
    }

    private static void renderRouteGlyph(Matrix4f matrix, VertexConsumer consumer, BodyHostEntity host,
                                         Vec3 chest, int color, float radius, float pulse, float ticks) {
        BodyHostType type = host.bodyHostSpec().hostType();
        if (type == BodyHostType.MAGIC_GOLEM) {
            drawDiamond(matrix, consumer, chest.add(0.0, 0.34D, 0.0), color, 0.74F * pulse, radius * 0.34F);
            drawDiamond(matrix, consumer, chest.add(0.0, 0.02D, 0.0), LINK_CORE, 0.38F * pulse, radius * 0.22F);
            return;
        }
        if (type == BodyHostType.MECHANICAL_AUTOMATON) {
            for (int i = 0; i < 6; i++) {
                double angle = ticks * 0.025D + i * Math.PI / 3.0D;
                Vec3 inner = chest.add(Math.cos(angle) * radius * 0.36D, 0.10D,
                        Math.sin(angle) * radius * 0.36D);
                Vec3 outer = chest.add(Math.cos(angle) * radius * 0.72D, 0.10D,
                        Math.sin(angle) * radius * 0.72D);
                drawPipe(matrix, consumer, inner, outer, color, 0.58F * pulse, 0.022F);
            }
            drawSpark(matrix, consumer, chest.add(0.0, 0.18D, 0.0), color, 0.72F * pulse, radius * 0.14F);
            return;
        }
        drawPipe(matrix, consumer, chest.add(-radius * 0.48D, 0.34D, 0.0),
                chest.add(radius * 0.42D, -0.42D, 0.0), color, 0.66F * pulse, 0.021F);
        drawPipe(matrix, consumer, chest.add(radius * 0.42D, 0.30D, 0.0),
                chest.add(-radius * 0.38D, -0.42D, 0.0), FLESH_DARK, 0.54F * pulse, 0.019F);
        drawSpark(matrix, consumer, chest.add(0.0, 0.04D, 0.0), color, 0.46F * pulse, radius * 0.12F);
    }

    private static void renderNeuralRelay(Matrix4f matrix, VertexConsumer consumer, Minecraft mc,
                                          BodyHostEntity host, Vec3 chest, float ticks) {
        Entity source = mc.level == null ? null : mc.level.getEntity(host.neuralRelaySourceEntityId());
        Vec3 sourceChest = source == mc.player
                ? playerRelayAnchor(mc)
                : source == null
                ? mc.player.position().add(0.0, mc.player.getBbHeight() * 0.70D, 0.0)
                : source.position().add(0.0, source.getBbHeight() * 0.70D, 0.0);
        Vec3 targetChest = chest.add(0.0, 0.18D, 0.0);
        int age = host.neuralRelayPulseAge();
        float fade = Math.max(0.0F, 1.0F - age / 18.0F);
        float copiedBoost = Math.min(0.16F, host.neuralRelayCopiedSignals() * 0.04F);

        Vec3 midpoint = sourceChest.add(targetChest).scale(0.5D)
                .add(relaySideOffset(sourceChest, targetChest, host.getId()))
                .add(0.0, 1.36D, 0.0);
        drawPipe(matrix, consumer, sourceChest, midpoint, LINK_EDGE, (0.64F + copiedBoost) * fade, 0.044F);
        drawPipe(matrix, consumer, midpoint, targetChest, LINK_EDGE, (0.64F + copiedBoost) * fade, 0.044F);
        for (int i = 0; i < 4; i++) {
            double start = ((ticks * 0.075D) + i * 0.21D) % 1.0D;
            Vec3 a = relayArcPoint(sourceChest, midpoint, targetChest, start);
            Vec3 b = relayArcPoint(sourceChest, midpoint, targetChest, Math.min(1.0D, start + 0.075D));
            drawPipe(matrix, consumer, a, b, LINK_CORE, (0.96F - i * 0.08F) * fade, 0.060F);
        }
        drawDiamond(matrix, consumer, targetChest.add(0.0, 0.08D, 0.0), LINK_CORE, 0.78F * fade, 0.18F);
        drawSpark(matrix, consumer, midpoint, LINK_CORE, 0.72F * fade, 0.12F);
        drawSpark(matrix, consumer, sourceChest, LINK_CORE, 0.66F * fade, 0.10F);
    }

    private static Vec3 playerRelayAnchor(Minecraft mc) {
        Vec3 look = mc.player.getLookAngle();
        Vec3 right = new Vec3(-look.z, 0.0D, look.x);
        if (right.lengthSqr() < 0.000001D) {
            right = new Vec3(1.0D, 0.0D, 0.0D);
        }
        return mc.player.getEyePosition(1.0F)
                .add(look.normalize().scale(1.12D))
                .add(right.normalize().scale(0.58D))
                .add(0.0D, -0.42D, 0.0D);
    }

    private static Vec3 relaySideOffset(Vec3 sourceChest, Vec3 targetChest, int hostId) {
        Vec3 horizontal = targetChest.subtract(sourceChest);
        Vec3 side = new Vec3(-horizontal.z, 0.0D, horizontal.x);
        if (side.lengthSqr() < 0.000001D) {
            return new Vec3(0.95D, 0.0D, 0.0D);
        }
        double direction = (hostId & 1) == 0 ? 1.0D : -1.0D;
        return side.normalize().scale(1.15D * direction);
    }

    private static Vec3 relayArcPoint(Vec3 start, Vec3 midpoint, Vec3 end, double t) {
        double clamped = Math.max(0.0D, Math.min(1.0D, t));
        double inv = 1.0D - clamped;
        return start.scale(inv * inv)
                .add(midpoint.scale(2.0D * inv * clamped))
                .add(end.scale(clamped * clamped));
    }

    private static int hostColor(BodyHostEntity host) {
        return switch (host.bodyHostSpec().hostType()) {
            case MAGIC_GOLEM -> MAGIC;
            case MECHANICAL_AUTOMATON -> MECHANICAL;
            case FLESH_GOLEM -> FLESH;
            case PLAYER_BODY -> LINK_CORE;
        };
    }

    private static void drawDiamond(Matrix4f matrix, VertexConsumer consumer, Vec3 center,
                                    int color, float alpha, float radius) {
        Vec3 top = center.add(0.0, radius, 0.0);
        Vec3 right = center.add(radius, 0.0, 0.0);
        Vec3 bottom = center.add(0.0, -radius, 0.0);
        Vec3 left = center.add(-radius, 0.0, 0.0);
        drawPipe(matrix, consumer, top, right, color, alpha, 0.016F);
        drawPipe(matrix, consumer, right, bottom, color, alpha, 0.016F);
        drawPipe(matrix, consumer, bottom, left, color, alpha, 0.016F);
        drawPipe(matrix, consumer, left, top, color, alpha, 0.016F);
    }

    private static void drawPipe(Matrix4f matrix, VertexConsumer consumer, Vec3 a, Vec3 b,
                                 int color, float alpha, float width) {
        drawSegment(matrix, consumer, a, b, SHADOW, alpha * 0.46F, width * 2.0F);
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
