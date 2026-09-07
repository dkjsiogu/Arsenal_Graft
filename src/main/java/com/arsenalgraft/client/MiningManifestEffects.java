package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.network.MiningManifestPacket;
import com.arsenalgraft.client.renderer.EnergyVfxPrimitives;
import com.arsenalgraft.client.rift.RiftVfxRenderTypes;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.Deque;

/** 机械向外冲击、血肉向内吞噬、奥术双环相位收束；只响应权威结算通知。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class MiningManifestEffects {
    static final int LIFETIME = 36;
    private static final int MAX_ACTIVE = 8;
    private static final DustParticleOptions METAL = new DustParticleOptions(new Vector3f(1.0F, 0.58F, 0.10F), 1.6F);
    private static final DustParticleOptions FLESH = new DustParticleOptions(new Vector3f(0.75F, 0.08F, 0.16F), 1.8F);
    private static final DustParticleOptions MAGIC = new DustParticleOptions(new Vector3f(0.48F, 0.40F, 1.0F), 1.4F);
    private static final Deque<Pulse> ACTIVE = new ArrayDeque<>();
    private static ClientLevel currentLevel;

    private MiningManifestEffects() {
    }

    public static void accept(MiningManifestPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        changeLevel(mc.level);
        Vec3 center = Vec3.atCenterOf(packet.origin());
        var source = mc.level.getEntity(packet.sourceId());
        Vec3 normal = source == null ? new Vec3(0, 0, -1)
                : source.getEyePosition().subtract(center).normalize();
        Vec3 right = normal.cross(new Vec3(0, 1, 0)).normalize();
        if (right.lengthSqr() < 0.1) right = new Vec3(1, 0, 0);
        Vec3 up = right.cross(normal).normalize();
        if (ACTIVE.size() == MAX_ACTIVE) ACTIVE.removeFirst();
        ACTIVE.addLast(new Pulse(packet, center, right, up));
        var sound = switch (packet.route()) {
            case MECHANICAL -> SoundEvents.ANVIL_LAND;
            case FLESH -> SoundEvents.SLIME_SQUISH;
            case MAGIC -> SoundEvents.AMETHYST_BLOCK_CHIME;
        };
        mc.level.playLocalSound(center.x, center.y, center.z, sound, SoundSource.PLAYERS,
                0.65F, packet.route() == MiningManifestPacket.Route.FLESH ? 0.65F : 0.9F, false);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        changeLevel(mc.level);
        if (mc.level == null || mc.isPaused()) return;
        var iterator = ACTIVE.iterator();
        while (iterator.hasNext()) {
            Pulse pulse = iterator.next();
            if (pulse.age >= LIFETIME) { iterator.remove(); continue; }
            emit(mc.level, pulse);
            pulse.age++;
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || ACTIVE.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.level != currentLevel) return;
        var pose = event.getPoseStack();
        Vec3 camera = event.getCamera().getPosition();
        var buffer = mc.renderBuffers().bufferSource();
        VertexConsumer consumer = buffer.getBuffer(RiftVfxRenderTypes.VORTEX_GLOW);
        pose.pushPose();
        pose.translate(-camera.x, -camera.y, -camera.z);
        for (Pulse pulse : ACTIVE) {
            float age = pulse.age + event.getPartialTick().getGameTimeDeltaPartialTick(false);
            renderPulse(pose.last().pose(), consumer, camera, pulse, age);
        }
        pose.popPose();
        buffer.endBatch(RiftVfxRenderTypes.VORTEX_GLOW);
    }

    private static void renderPulse(Matrix4f matrix, VertexConsumer consumer, Vec3 camera, Pulse pulse, float age) {
        float radius = pulse.packet.radius() * radialScale(pulse.packet.route(), age);
        int alpha = (int) (210 * Math.min(1, age / 2) * Math.max(0, Math.min(1, (LIFETIME - age) / 12)));
        switch (pulse.packet.route()) {
            case MECHANICAL -> {
                for (int i = 0; i < 48; i++) {
                    if (i % 8 == 7) continue;
                    double angle = i * Math.PI * 2 / 48;
                    trace(matrix, consumer, camera, pulse, radius, angle, radius,
                            angle + Math.PI * 2 / 48, 0.24F, 255, 171, 45, alpha);
                    if (i % 8 == 0) trace(matrix, consumer, camera, pulse, radius * 0.87F, angle,
                            radius * 1.08F, angle, 0.17F, 255, 217, 138, alpha);
                }
            }
            case FLESH -> {
                for (int arm = 0; arm < 6; arm++) for (int segment = 0; segment < 10; segment++) {
                    float t = segment / 10.0F;
                    float next = (segment + 1) / 10.0F;
                    double start = arm * Math.PI / 3 + age * 0.055;
                    trace(matrix, consumer, camera, pulse, radius * (0.12F + t * 0.88F), start + t * 0.9,
                            radius * (0.12F + next * 0.88F), start + next * 0.9,
                            0.38F * (1 - t) + 0.08F, 223, 31, 51, alpha);
                }
            }
            case MAGIC -> {
                for (int ring = 0; ring < 2; ring++) for (int i = 0; i < 40; i++) {
                    if (i % 10 >= 8) continue;
                    double angle = i * Math.PI / 20 + age * (ring == 0 ? 0.025 : -0.04);
                    float r = radius * (ring == 0 ? 1 : 0.77F);
                    trace(matrix, consumer, camera, pulse, r, angle, r, angle + Math.PI / 20,
                            ring == 0 ? 0.16F : 0.11F, 128, ring == 0 ? 167 : 102, 255, alpha);
                    if (i % 10 == 0) trace(matrix, consumer, camera, pulse, r * 0.90F, angle,
                            r * 1.1F, angle, 0.16F, 202, 211, 255, alpha);
                }
            }
        }
    }

    private static void trace(Matrix4f matrix, VertexConsumer consumer, Vec3 camera, Pulse pulse,
                              float r0, double a0, float r1, double a1, float width,
                              int red, int green, int blue, int alpha) {
        double x0 = Math.cos(a0) * r0, y0 = Math.sin(a0) * r0;
        double x1 = Math.cos(a1) * r1, y1 = Math.sin(a1) * r1;
        EnergyVfxPrimitives.cameraFacingBeam(matrix, consumer, camera,
                (float) (pulse.center.x + pulse.right.x * x0 + pulse.up.x * y0),
                (float) (pulse.center.y + pulse.right.y * x0 + pulse.up.y * y0),
                (float) (pulse.center.z + pulse.right.z * x0 + pulse.up.z * y0),
                (float) (pulse.center.x + pulse.right.x * x1 + pulse.up.x * y1),
                (float) (pulse.center.y + pulse.right.y * x1 + pulse.up.y * y1),
                (float) (pulse.center.z + pulse.right.z * x1 + pulse.up.z * y1),
                width, red, green, blue, alpha);
    }

    private static void changeLevel(ClientLevel level) {
        if (currentLevel != level) {
            ACTIVE.clear();
            currentLevel = level;
        }
    }

    static float radialScale(MiningManifestPacket.Route route, float age) {
        float progress = Math.max(0, Math.min(1, age / (float) LIFETIME));
        return switch (route) {
            case MECHANICAL -> 0.14F + 0.82F * Math.min(1, progress * 2);
            case FLESH -> 0.94F * (1 - progress);
            case MAGIC -> 0.70F * (1 - progress) + 0.10F;
        };
    }

    private static void emit(ClientLevel level, Pulse pulse) {
        var route = pulse.packet.route();
        if (route == MiningManifestPacket.Route.MECHANICAL && pulse.age > 18) return;
        if (pulse.age % 3 != 0) return;
        float radius = pulse.packet.radius() * radialScale(route, pulse.age);
        var dust = switch (route) { case MECHANICAL -> METAL; case FLESH -> FLESH; case MAGIC -> MAGIC; };
        int count = route == MiningManifestPacket.Route.FLESH ? 6 : 12;
        for (int i = 0; i < count; i++) {
            double angle = i * Math.PI * 2 / count;
            if (route == MiningManifestPacket.Route.FLESH) angle += pulse.age * 0.19;
            if (route == MiningManifestPacket.Route.MAGIC) angle += (i % 2 == 0 ? 1 : -1) * pulse.age * 0.05;
            Vec3 point = pulse.center.add(pulse.right.scale(Math.cos(angle) * radius))
                    .add(pulse.up.scale(Math.sin(angle) * radius));
            level.addParticle(dust, point.x, point.y, point.z, 0, 0, 0);
            if (route == MiningManifestPacket.Route.MECHANICAL && pulse.age % 4 == 0 && i % 3 == 0) {
                Vec3 velocity = point.subtract(pulse.center).normalize().scale(0.3);
                level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.STONE.defaultBlockState()),
                        point.x, point.y, point.z, velocity.x, velocity.y + 0.15, velocity.z);
            } else if (route == MiningManifestPacket.Route.MAGIC && i % 4 == 0) {
                level.addParticle(ParticleTypes.END_ROD, point.x, point.y, point.z, 0, 0.01, 0);
            }
        }
    }

    private static final class Pulse {
        final MiningManifestPacket packet;
        final Vec3 center, right, up;
        int age;

        Pulse(MiningManifestPacket packet, Vec3 center, Vec3 right, Vec3 up) {
            this.packet = packet;
            this.center = center;
            this.right = right;
            this.up = up;
        }
    }
}
