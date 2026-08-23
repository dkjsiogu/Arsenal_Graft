package com.arsenalgraft.client.chrono;

import com.arsenalgraft.client.renderer.EnergyVfxPrimitives;
import com.arsenalgraft.network.SyncAetherPhaseFieldPacket;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 以太相时间缓滞领域——客户端视觉层。
 *
 * <p>通过 {@link SyncAetherPhaseFieldPacket} 接收服务端广播的时间场状态,
 * 每个激活玩家都是领域中心。客户端负责:
 * <ul>
 *   <li>每 tick 在领域内撒“时间尘埃”粒子;</li>
 *   <li>渲染同心时间波纹,越靠近中心越密集;</li>
 *   <li>对领域内实体画“被时间拉住”的拖影线。</li>
 * </ul>
 * </p>
 */
@EventBusSubscriber(modid = "arsenalgraft", value = Dist.CLIENT)
public final class AetherPhaseClientField {

    public static final double DEFAULT_RADIUS = 8.0;

    private static final Map<Integer, FieldEntry> FIELDS = new ConcurrentHashMap<>();

    private AetherPhaseClientField() {
    }

    /** 接收服务端同步的时间场状态。 */
    public static void accept(SyncAetherPhaseFieldPacket packet) {
        FieldEntry entry = new FieldEntry(
                new Vec3(packet.x(), packet.y(), packet.z()),
                packet.radius(), packet.strength(), packet.playerId());
        FIELDS.put(packet.playerId(), entry);
    }

    public static void clear() {
        FIELDS.clear();
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            clear();
            return;
        }
        if (FIELDS.isEmpty()) {
            return;
        }
        long gameTime = mc.level.getGameTime();
        for (FieldEntry field : FIELDS.values()) {
            if (gameTime - field.lastSeen > 40) {
                FIELDS.remove(field.playerId, field);
                continue;
            }
            spawnDust(mc.level, field.center, field.radius);
        }
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || FIELDS.isEmpty()) {
            return;
        }
        MultiBufferSource.BufferSource buffer = mc.renderBuffers().bufferSource();
        VertexConsumer consumer = buffer.getBuffer(RenderType.lightning());
        PoseStack poseStack = event.getPoseStack();
        Camera camera = event.getCamera();
        Vec3 cameraPos = camera.getPosition();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float ticks = mc.player.tickCount + partial;

        poseStack.pushPose();
        poseStack.translate(-cameraPos.x, -cameraPos.y, -cameraPos.z);
        Matrix4f matrix = poseStack.last().pose();
        for (FieldEntry field : FIELDS.values()) {
            renderTimeRings(matrix, consumer, field.center, (float) field.radius, ticks);
            renderEntityLag(matrix, consumer, mc.level, field.center, field.radius, partial, ticks);
        }
        poseStack.popPose();
        buffer.endBatch(RenderType.lightning());
    }

    private static void spawnDust(ClientLevel level, Vec3 center, double radius) {
        var random = level.random;
        for (int i = 0; i < 3; i++) {
            double angle = random.nextDouble() * Math.PI * 2.0;
            double dist = Math.sqrt(random.nextDouble()) * radius;
            double x = center.x + Math.cos(angle) * dist;
            double z = center.z + Math.sin(angle) * dist;
            double y = center.y + (random.nextDouble() - 0.5) * 2.0;
            double speed = 0.01 + (1.0 - dist / radius) * 0.03;
            level.addParticle(ParticleTypes.END_ROD,
                    x, y, z,
                    -Math.cos(angle) * speed, 0.0, -Math.sin(angle) * speed);
        }
    }

    private static void renderTimeRings(Matrix4f matrix, VertexConsumer consumer, Vec3 center,
                                        float radius, float ticks) {
        int color = 0xFF7FE3FF;
        var glow = EnergyVfxPrimitives.argb(color);
        int rings = Math.max(3, (int) Math.ceil(radius / 1.6F));
        for (int ring = 0; ring < rings; ring++) {
            float ringRadius = 0.8F + ring * (radius / rings);
            float pulse = 0.55F + 0.25F * (float) Math.sin(ticks * 0.07F + ring * 1.1F);
            float alpha = 0.30F * pulse * (1.0F - ring * 0.10F);
            Vec3 prev = center.add(ringRadius, 0.0, 0.0);
            for (int i = 1; i <= 8; i++) {
                double angle = Math.PI * 2.0 * i / 8.0;
                Vec3 cur = center.add(Math.cos(angle) * ringRadius, 0.0, Math.sin(angle) * ringRadius);
                EnergyVfxPrimitives.flatSegment(matrix, consumer, prev, cur, glow, alpha, 0.026F);
                prev = cur;
            }
        }
    }

    private static void renderEntityLag(Matrix4f matrix, VertexConsumer consumer, ClientLevel level,
                                        Vec3 center, double radius, float partial, float ticks) {
        for (Entity entity : level.entitiesForRendering()) {
            if (entity == null || entity.isRemoved() || entity instanceof Player) {
                continue;
            }
            Vec3 pos = entity.position();
            if (pos.distanceToSqr(center) >= radius * radius) {
                continue;
            }
            double scale = 1.0 - pos.distanceTo(center) / radius;
            if (scale <= 0.05) {
                continue;
            }
            Vec3 dir = center.subtract(pos).normalize();
            Vec3 tail = pos.subtract(dir.scale(0.12 + 0.45 * scale));
            int color = 0xFF7FE3FF;
            var glow = EnergyVfxPrimitives.argb(color);
            float alpha = (float) (0.16 + 0.24 * scale);
            EnergyVfxPrimitives.flatSegment(matrix, consumer, pos, tail, glow, alpha, 0.030F);
        }
    }

    private static final class FieldEntry {
        final Vec3 center;
        final double radius;
        final double strength;
        final int playerId;
        long lastSeen;

        FieldEntry(Vec3 center, double radius, double strength, int playerId) {
            this.center = center;
            this.radius = radius;
            this.strength = strength;
            this.playerId = playerId;
            this.lastSeen = Minecraft.getInstance().level != null
                    ? Minecraft.getInstance().level.getGameTime() : 0L;
        }
    }
}