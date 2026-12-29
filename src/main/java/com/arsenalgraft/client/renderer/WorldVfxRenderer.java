package com.arsenalgraft.client.renderer;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.client.chrono.CameraSpringShake;
import com.arsenalgraft.client.rift.RiftVfxRenderTypes;
import com.arsenalgraft.network.WorldVfxPacket;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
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
import java.util.Random;

/**
 * 搬山、物理战斗与封锁晶核崩裂的世界空间 3D 特效渲染器。
 *
 * <p>以实体体素山峰、飞溅棱岩、像素贴图冲击环与分段动作曲线（蓄力→加速→顿挫→余韵）为主视觉，
 * 避免全粒子堆叠与视觉污染，同时按距离触发克制的二阶阻尼镜头震动。</p>
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT)
public final class WorldVfxRenderer {

    private static final int MAX_ACTIVE = 64;
    private static final int FULL_BRIGHT = 0x00F000F0;

    static final ResourceLocation TEX_IMPACT_RING = vfx("mountain_impact_ring.png");
    static final ResourceLocation TEX_LOCK_SIGIL = vfx("mountain_lock_sigil.png");
    static final ResourceLocation TEX_BLADE_WAVE = vfx("blade_wave_arc.png");
    static final ResourceLocation TEX_HEX_SHIELD = vfx("hex_deflect_shield.png");
    static final ResourceLocation TEX_GUILLOTINE = vfx("guillotine_slash.png");
    static final ResourceLocation TEX_STEAM_RING = vfx("steam_shock_ring.png");
    static final ResourceLocation TEX_ROCK_FACADE = vfx("mountain_rock_facade.png");
    static final ResourceLocation TEX_FACET = ResourceLocation.fromNamespaceAndPath(
            ArsenalGraft.MODID, "textures/rift_core/glowing_facet.png");

    private static final Deque<ActiveVfx> ACTIVE = new ArrayDeque<>();
    private static ClientLevel currentLevel;

    private static final class ActiveVfx {
        final WorldVfxPacket packet;
        final long seed;
        int age;

        ActiveVfx(WorldVfxPacket packet, long seed) {
            this.packet = packet;
            this.seed = seed;
        }
    }

    private WorldVfxRenderer() {}

    private static ResourceLocation vfx(String name) {
        return ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "textures/vfx/" + name);
    }

    public static void accept(WorldVfxPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        syncLevel(mc.level);
        if (ACTIVE.size() >= MAX_ACTIVE) ACTIVE.removeFirst();
        long seed = Double.doubleToLongBits(packet.x()) * 31L
                ^ Double.doubleToLongBits(packet.z()) * 17L
                ^ mc.level.getGameTime() * 131L;
        ACTIVE.addLast(new ActiveVfx(packet, seed));
        triggerCameraShake(mc, packet);
    }

    public static void clear() {
        ACTIVE.clear();
        currentLevel = null;
    }

    private static void syncLevel(ClientLevel level) {
        if (currentLevel != level) {
            ACTIVE.clear();
            currentLevel = level;
        }
    }

    private static void triggerCameraShake(Minecraft mc, WorldVfxPacket p) {
        if (mc.player == null) return;
        double dist = mc.player.position().distanceTo(new Vec3(p.x(), p.y(), p.z()));
        float falloff = (float) Math.max(0.0D, 1.0D - dist / 42.0D);
        if (falloff <= 0.05F) return;
        switch (p.kind()) {
            case MOUNTAIN_SMASH_IMPACT -> CameraSpringShake.impulse(2.6F * falloff, 0.7F * falloff, 1.35F * falloff);
            case GROUND_SLAM, BLOCKER_SHATTER -> CameraSpringShake.impulse(1.45F * falloff, 0.45F * falloff, 0.75F * falloff);
            case GUILLOTINE_SLASH -> CameraSpringShake.impulse(1.15F * falloff, 0.55F * falloff, 0.9F * falloff);
            case MOUNTAIN_COMPRESS, MOUNTAIN_DEPLOY, MOUNTAIN_FURNACE_FEED ->
                    CameraSpringShake.impulse(0.95F * falloff, 0.25F * falloff, 0.4F * falloff);
            case STEAM_BLAST -> CameraSpringShake.impulse(0.75F * falloff, 0.3F * falloff, 0.35F * falloff);
            default -> {}
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        syncLevel(mc.level);
        if (mc.level == null || mc.isPaused()) return;
        var it = ACTIVE.iterator();
        while (it.hasNext()) {
            ActiveVfx vfx = it.next();
            vfx.age++;
            if (vfx.age >= vfx.packet.durationTicks()) {
                it.remove();
            }
        }
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || ACTIVE.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.level != currentLevel) return;

        float pt = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();

        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);

        for (ActiveVfx vfx : ACTIVE) {
            float age = vfx.age + pt;
            float duration = Math.max(1.0F, vfx.packet.durationTicks());
            float t = VfxEasings.clamp01(age / duration);
            renderOne(mc, pose, buffers, cam, vfx, age, t);
        }

        pose.popPose();
        buffers.endBatch();
    }

    private static void renderOne(Minecraft mc, PoseStack pose, MultiBufferSource buffers,
                                  Vec3 cam, ActiveVfx vfx, float age, float t) {
        WorldVfxPacket p = vfx.packet;
        int r = (p.colorRgb() >> 16) & 0xFF;
        int g = (p.colorRgb() >> 8) & 0xFF;
        int b = p.colorRgb() & 0xFF;
        int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(p.x(), p.y() + 1.0D, p.z()));

        switch (p.kind()) {
            case MOUNTAIN_SMASH_DROP -> renderMountainDrop(pose, buffers, cam, p, vfx.seed, age, t, light);
            case MOUNTAIN_SMASH_IMPACT -> renderMountainImpact(pose, buffers, cam, p, vfx.seed, age, t, light);
            case MOUNTAIN_COMPRESS -> renderMountainCompress(pose, buffers, p, vfx.seed, age, t, light);
            case MOUNTAIN_DEPLOY -> renderMountainDeploy(pose, buffers, p, age, t);
            case MOUNTAIN_FURNACE_FEED -> renderMountainFurnace(pose, buffers, p, vfx.seed, age, t, light);
            case BLADE_WAVE -> renderBladeWave(pose, buffers, p, age, t, r, g, b);
            case GROUND_SLAM -> renderGroundSlam(pose, buffers, p, vfx.seed, age, t, light, r, g, b);
            case STEAM_BLAST -> renderSteamBlast(pose, buffers, p, age, t, r, g, b);
            case CHAIN_ARC -> renderChainArc(pose, buffers, cam, p, vfx.seed, vfx.age, t, r, g, b);
            case PULSE_RING -> renderPulseRing(pose, buffers, p, age, t, r, g, b);
            case DEFLECT_SHIELD -> renderDeflectShield(pose, buffers, p, age, t, r, g, b);
            case GUILLOTINE_SLASH -> renderGuillotineSlash(pose, buffers, p, age, t, r, g, b);
            case BLEED_BURST -> renderBleedBurst(pose, buffers, p, age, t, r, g, b);
            case BLOCKER_SHATTER -> renderBlockerShatter(pose, buffers, p, vfx.seed, age, t, r, g, b);
            case PROTOCOL_BEAM -> renderProtocolBeam(pose, buffers, cam, p, age, t, r, g, b);
            case ECHO_GHOST -> renderEchoGhost(pose, buffers, p, age, t, r, g, b);
        }
    }

    // ==================== 1. 搬山系列 3D 视听演出 ====================

    private static void renderMountainDrop(PoseStack pose, MultiBufferSource buffers, Vec3 cam,
                                           WorldVfxPacket p, long seed, float age, float t, int light) {
        float peakScale = Math.max(1.2F, p.scale());
        float lockRadius = Math.max(4.5F, p.radius());
        float startHeight = 25.0F;

        // 地面像素锁相测绘阵：前 35% 急收缩锁死，后段高频警戒脉动
        float lockShrink = t < 0.35F
                ? Mth.lerp(VfxEasings.easeOutQuart(t / 0.35F), 1.48F, 1.0F)
                : 1.0F + 0.03F * Mth.sin(age * 1.4F);
        int lockAlpha = (int) (220 * Math.min(1.0F, t * 4.5F));
        VertexConsumer lockVc = buffers.getBuffer(RiftVfxRenderTypes.emissiveAdditive("vfx_lock_sigil", TEX_LOCK_SIGIL));
        horizontalDisc(pose.last().pose(), lockVc, (float) p.x(), (float) p.y() + 0.08F, (float) p.z(),
                lockRadius * lockShrink, age * 0.05F, 132, 232, 255, lockAlpha);
        horizontalDisc(pose.last().pose(), lockVc, (float) p.x(), (float) p.y() + 0.12F, (float) p.z(),
                lockRadius * 0.56F * lockShrink, -age * 0.09F, 255, 206, 118, (int) (lockAlpha * 0.85F));

        // 巨峰动作：前 28% 空间裂隙猛扩显形并悬停蓄力，后 72% 按 t^3 重力加速度轰然砸落
        float appear = t < 0.28F ? VfxEasings.easeOutBack(t / 0.28F, 1.25F) : 1.0F;
        float fallT = t < 0.28F ? 0.0F : VfxEasings.easeInCubic((t - 0.28F) / 0.72F);
        float hover = t < 0.28F ? Mth.sin((t / 0.28F) * Mth.PI) * 0.95F : 0.0F;
        float curY = (float) p.y() + Mth.lerp(fallT, startHeight, 0.2F) + hover;
        float stretchY = 1.0F + fallT * 0.22F;
        float tilt = 4.0F + fallT * 7.5F;

        pose.pushPose();
        pose.translate(p.x(), curY, p.z());
        pose.mulPose(Axis.YP.rotationDegrees((seed % 360) + age * 1.4F));
        pose.mulPose(Axis.ZP.rotationDegrees(tilt));
        pose.scale(peakScale * appear, peakScale * appear * stretchY, peakScale * appear);
        emitMountainPeakMesh(pose, buffers, light, p.variant(), 1.0F);
        pose.popPose();

        // 下坠大气重入火环 + 6 道锐利风压速度线（仅在加速坠落阶段显现，绝不杂乱）
        if (fallT > 0.04F) {
            VertexConsumer ringVc = buffers.getBuffer(RiftVfxRenderTypes.emissiveAdditive("vfx_reentry", TEX_STEAM_RING));
            float ringR = peakScale * (2.25F + fallT * 0.75F);
            int ringA = (int) (205 * fallT);
            horizontalDisc(pose.last().pose(), ringVc, (float) p.x(), curY - peakScale * 0.35F, (float) p.z(),
                    ringR, age * 0.18F, 255, 188, 96, ringA);

            VertexConsumer glow = buffers.getBuffer(RiftVfxRenderTypes.VORTEX_GLOW);
            Matrix4f m = pose.last().pose();
            float streakLen = 3.2F + fallT * 6.5F;
            for (int i = 0; i < 6; i++) {
                float ang = i * (Mth.TWO_PI / 6.0F) + (seed & 7) * 0.4F;
                float sx = (float) p.x() + Mth.cos(ang) * peakScale * 1.75F;
                float sz = (float) p.z() + Mth.sin(ang) * peakScale * 1.75F;
                EnergyVfxPrimitives.cameraFacingBeam(m, glow, cam,
                        sx, curY + 0.5F, sz, sx, curY + 0.5F + streakLen, sz,
                        0.11F, 255, 224, 152, (int) (135 * fallT));
            }
        }
    }

    private static void renderMountainImpact(PoseStack pose, MultiBufferSource buffers, Vec3 cam,
                                             WorldVfxPacket p, long seed, float age, float t, int light) {
        float radius = Math.max(5.5F, p.radius());
        float peakScale = Math.max(1.3F, p.scale());

        // 1. 触地山体压扁顿挫 + 快速崩解收缩（前 42% 保持 100% 不透明厚重深岩，绝不显成玻璃幽灵！）
        if (t < 0.58F) {
            float mt = t / 0.58F;
            float squashY = VfxEasings.impactSquashY(mt);
            float spreadXZ = 1.0F + (1.0F - squashY) * 0.42F;
            float shrinkOut = mt < 0.70F ? 1.0F : Math.max(0.05F, 1.0F - VfxEasings.easeInCubic((mt - 0.70F) / 0.30F));
            float solidAlpha = mt < 0.72F ? 1.0F : Math.max(0.05F, 1.0F - (mt - 0.72F) / 0.28F);
            pose.pushPose();
            pose.translate(p.x(), p.y() + 0.08F, p.z());
            pose.mulPose(Axis.YP.rotationDegrees((seed % 360) + 18.0F));
            pose.scale(peakScale * spreadXZ * shrinkOut, peakScale * squashY * shrinkOut, peakScale * spreadXZ * shrinkOut);
            emitMountainPeakMesh(pose, buffers, light, p.variant(), solidAlpha);
            pose.popPose();
        }

        // 2. 触地 3-tick 炽白爆心闪光环（极短促的 Hitstop 爆发力）
        if (t < 0.22F) {
            float ft = t / 0.22F;
            int flashA = (int) (240 * (1.0F - ft * ft));
            VertexConsumer flashVc = buffers.getBuffer(RiftVfxRenderTypes.emissiveAdditive("vfx_impact_flash", TEX_STEAM_RING));
            horizontalDisc(pose.last().pose(), flashVc, (float) p.x(), (float) p.y() + 0.22F, (float) p.z(),
                    radius * (0.35F + 0.55F * VfxEasings.easeOutQuart(ft)), age * 0.08F, 255, 246, 212, flashA);
        }

        // 3. 主裂岩地脉冲击圆盘：easeOutQuart 急炸开、缓慢驻留淡出
        float expand = VfxEasings.easeOutQuart(t);
        float alphaCurve = VfxEasings.holdThenFade(t, 0.16F);
        VertexConsumer impactVc = buffers.getBuffer(RiftVfxRenderTypes.emissiveAdditive("vfx_mountain_impact", TEX_IMPACT_RING));
        horizontalDisc(pose.last().pose(), impactVc, (float) p.x(), (float) p.y() + 0.10F, (float) p.z(),
                radius * (0.28F + 0.88F * expand), (seed % 10) * 0.5F + t * 0.18F,
                255, 206, 118, (int) (245 * alphaCurve));
        // 次层延迟追击波（制造双段重击层次感）
        if (t > 0.08F) {
            float t2 = (t - 0.08F) / 0.92F;
            float expand2 = VfxEasings.easeOutQuart(t2);
            horizontalDisc(pose.last().pose(), impactVc, (float) p.x(), (float) p.y() + 0.16F, (float) p.z(),
                    radius * 0.72F * (0.20F + 0.92F * expand2), -(seed % 10) * 0.4F - t2 * 0.22F,
                    142, 234, 255, (int) (180 * VfxEasings.holdThenFade(t2, 0.12F)));
        }

        // 4. 12 块真实重力抛物线飞溅 3D 棱岩（带三轴旋转与落反弹）
        renderFlyingRocks(pose, buffers, p.x(), p.y() + 0.35D, p.z(), seed, age, t, light, 12, radius * 0.78F, 7.6F);
    }

    private static void renderMountainCompress(PoseStack pose, MultiBufferSource buffers,
                                               WorldVfxPacket p, long seed, float age, float t, int light) {
        float maxR = Math.max(6.0F, Math.min(24.0F, p.radius()));
        // 前 18% 外扩蓄力，后 82% 按 t^3 猛然向中心奇点坍缩
        float scaleFactor = t < 0.18F
                ? Mth.lerp(VfxEasings.easeOutQuart(t / 0.18F), 0.95F, 1.12F)
                : Mth.lerp(VfxEasings.easeInCubic((t - 0.18F) / 0.82F), 1.12F, 0.06F);
        float alpha = t < 0.85F ? Math.min(1.0F, t * 5.0F) : (1.0F - (t - 0.85F) / 0.15F);

        VertexConsumer sigilVc = buffers.getBuffer(RiftVfxRenderTypes.emissiveAdditive("vfx_compress_sigil", TEX_LOCK_SIGIL));
        horizontalDisc(pose.last().pose(), sigilVc, (float) p.x(), (float) p.y() + 0.14F, (float) p.z(),
                maxR * scaleFactor, age * 0.08F, 126, 232, 255, (int) (220 * alpha));
        horizontalDisc(pose.last().pose(), sigilVc, (float) p.x(), (float) p.y() + 1.8F * scaleFactor, (float) p.z(),
                maxR * 0.65F * scaleFactor, -age * 0.12F, 248, 210, 128, (int) (175 * alpha));

        // 14 块岩片沿螺旋轨道被高速吸入中心奇点
        float pull = t < 0.18F ? 0.0F : VfxEasings.easeInCubic((t - 0.18F) / 0.82F);
        Random rnd = new Random(seed ^ 0x51A7L);
        VertexConsumer rockVc = buffers.getBuffer(RenderType.entitySolid(TEX_ROCK_FACADE));
        Vector3f normal = new Vector3f();
        for (int i = 0; i < 14; i++) {
            float baseAng = i * (Mth.TWO_PI / 14.0F) + rnd.nextFloat() * 0.4F;
            float r0 = maxR * (0.35F + rnd.nextFloat() * 0.55F);
            float h0 = 0.5F + rnd.nextFloat() * 6.0F;
            float rNow = r0 * (1.0F - pull);
            float ang = baseAng + pull * 3.8F;
            float yNow = (float) p.y() + Mth.lerp(pull, h0, 1.4F);
            float sz = (0.38F + rnd.nextFloat() * 0.34F) * (1.0F - pull * 0.72F);
            if (sz < 0.08F) continue;
            pose.pushPose();
            pose.translate(p.x() + Mth.cos(ang) * rNow, yNow, p.z() + Mth.sin(ang) * rNow);
            pose.mulPose(Axis.YP.rotationDegrees(age * (8.0F + i * 1.1F)));
            pose.mulPose(Axis.XP.rotationDegrees(age * 6.5F + i * 25.0F));
            CuboidMeshEmitter.cube(pose.last(), rockVc, light, 0xFFD8DEE8, sz, sz * 0.85F, sz * 1.15F, normal, true);
            pose.popPose();
        }

        // 收束完成的锐利白青空间折叠闪光
        if (t > 0.78F) {
            float ft = (t - 0.78F) / 0.22F;
            float flashR = 3.2F * VfxEasings.easeOutQuart(ft);
            int fa = (int) (240 * (1.0F - ft));
            VertexConsumer flashVc = buffers.getBuffer(RiftVfxRenderTypes.emissiveAdditive("vfx_compress_flash", TEX_STEAM_RING));
            horizontalDisc(pose.last().pose(), flashVc, (float) p.x(), (float) p.y() + 1.4F, (float) p.z(),
                    flashR, age * 0.2F, 210, 250, 255, fa);
        }
    }

    private static void renderMountainDeploy(PoseStack pose, MultiBufferSource buffers,
                                             WorldVfxPacket p, float age, float t) {
        float maxR = Math.max(6.0F, Math.min(20.0F, p.radius()));
        float expand = VfxEasings.easeOutQuart(t);
        float fade = VfxEasings.holdThenFade(t, 0.22F);

        VertexConsumer sigilVc = buffers.getBuffer(RiftVfxRenderTypes.emissiveAdditive("vfx_deploy_sigil", TEX_LOCK_SIGIL));
        horizontalDisc(pose.last().pose(), sigilVc, (float) p.x(), (float) p.y() + 0.12F, (float) p.z(),
                maxR * (0.20F + 0.85F * expand), age * 0.04F, 128, 236, 255, (int) (215 * fade));

        // 由下而上掠过山体的重构扫描光环
        float scanY = (float) p.y() + 0.3F + 10.0F * VfxEasings.smoothStep(t);
        float scanR = maxR * (0.78F - 0.28F * t);
        VertexConsumer ringVc = buffers.getBuffer(RiftVfxRenderTypes.emissiveAdditive("vfx_deploy_scan", TEX_IMPACT_RING));
        horizontalDisc(pose.last().pose(), ringVc, (float) p.x(), scanY, (float) p.z(),
                scanR, -age * 0.06F, 245, 214, 134, (int) (185 * fade));
    }

    private static void renderMountainFurnace(PoseStack pose, MultiBufferSource buffers,
                                              WorldVfxPacket p, long seed, float age, float t, int light) {
        // 前 28% 在炉口上方 4.2 格旋转悬停展示缩略山体，中段加速俯冲入炉并纵向拉伸熔解
        float appear = t < 0.20F ? VfxEasings.easeOutBack(t / 0.20F, 1.2F) : 1.0F;
        float dive = t < 0.28F ? 0.0F : VfxEasings.easeInCubic(VfxEasings.clamp01((t - 0.28F) / 0.44F));
        if (t < 0.74F) {
            float yNow = (float) p.y() + Mth.lerp(dive, 4.0F, 0.35F);
            float sx = 0.72F * appear * (1.0F - dive * 0.65F);
            float sy = 0.72F * appear * (1.0F + dive * 0.55F) * (1.0F - dive * 0.55F);
            pose.pushPose();
            pose.translate(p.x(), yNow, p.z());
            pose.mulPose(Axis.YP.rotationDegrees(age * (6.0F + dive * 18.0F)));
            pose.scale(sx, sy, sx);
            emitMountainPeakMesh(pose, buffers, FULL_BRIGHT, p.variant(), 1.0F - dive * 0.6F);
            pose.popPose();
        }
        // 吞噬瞬间炉口炸开炽金冲击环 + 飞溅熔矿晶屑
        if (t > 0.62F) {
            float bt = (t - 0.62F) / 0.38F;
            float ringR = 1.2F + 4.8F * VfxEasings.easeOutQuart(bt);
            int ringA = (int) (240 * VfxEasings.holdThenFade(bt, 0.15F));
            VertexConsumer ringVc = buffers.getBuffer(RiftVfxRenderTypes.emissiveAdditive("vfx_furnace_ring", TEX_IMPACT_RING));
            horizontalDisc(pose.last().pose(), ringVc, (float) p.x(), (float) p.y() + 0.95F, (float) p.z(),
                    ringR, age * 0.10F, 255, 178, 72, ringA);
            renderFlyingShards(pose, buffers, p.x(), p.y() + 1.0D, p.z(), seed, bt, 6, 3.2F, 255, 194, 92);
        }
    }

    // ==================== 2. 物理战斗规则 3D 特效 ====================

    private static void renderBladeWave(PoseStack pose, MultiBufferSource buffers,
                                        WorldVfxPacket p, float age, float t, int r, int g, int b) {
        float maxDist = Math.max(3.0F, p.radius());
        float halfW = Math.max(1.2F, p.scale());
        Vec3 dir = new Vec3(p.dirX(), p.dirY(), p.dirZ());
        if (dir.lengthSqr() < 1e-4) dir = new Vec3(0, 0, 1);
        dir = dir.normalize();
        float yawRad = (float) Math.atan2(dir.x, dir.z);
        float pitchRad = (float) -Math.asin(Mth.clamp(dir.y, -0.95D, 0.95D));
        float bankDeg = (p.variant() % 2 == 0 ? 15.0F : -15.0F);

        VertexConsumer vc = buffers.getBuffer(RiftVfxRenderTypes.emissiveAdditive("vfx_blade_wave", TEX_BLADE_WAVE));
        // 主刀波 + 2 层滞后残影（呈现极速挥斩的残像速度感）
        for (int echo = 0; echo < 3; echo++) {
            float te = VfxEasings.clamp01(t - echo * 0.085F);
            if (te <= 0.001F) continue;
            float travel = maxDist * VfxEasings.easeOutQuart(te);
            float widthGrow = 0.78F + 0.36F * VfxEasings.easeOutQuart(Math.min(1.0F, te * 2.2F));
            float fade = VfxEasings.holdThenFade(te, 0.25F) * (echo == 0 ? 1.0F : (echo == 1 ? 0.52F : 0.24F));
            int alpha = (int) (245 * fade);
            if (alpha < 8) continue;

            pose.pushPose();
            pose.translate(p.x() + dir.x * travel, p.y() + dir.y * travel, p.z() + dir.z * travel);
            pose.mulPose(Axis.YP.rotation(yawRad));
            pose.mulPose(Axis.XP.rotation(pitchRad));
            pose.mulPose(Axis.ZP.rotationDegrees(bankDeg));
            emitCurvedBladeArc(pose.last().pose(), vc, halfW * widthGrow, 1.35F + echo * 0.15F, r, g, b, alpha);
            pose.popPose();
        }
    }

    private static void renderGroundSlam(PoseStack pose, MultiBufferSource buffers,
                                         WorldVfxPacket p, long seed, float age, float t, int light,
                                         int r, int g, int b) {
        float rad = Math.max(2.5F, p.radius());
        float expand = VfxEasings.easeOutQuart(t);
        float fade = VfxEasings.holdThenFade(t, 0.15F);
        VertexConsumer ringVc = buffers.getBuffer(RiftVfxRenderTypes.emissiveAdditive("vfx_slam_ring", TEX_IMPACT_RING));
        horizontalDisc(pose.last().pose(), ringVc, (float) p.x(), (float) p.y() + 0.09F, (float) p.z(),
                rad * (0.25F + 0.85F * expand), (seed % 7) * 0.6F, r, g, b, (int) (240 * fade));
        if (t > 0.10F) {
            float t2 = (t - 0.10F) / 0.90F;
            horizontalDisc(pose.last().pose(), ringVc, (float) p.x(), (float) p.y() + 0.15F, (float) p.z(),
                    rad * 0.65F * (0.2F + 0.85F * VfxEasings.easeOutQuart(t2)), -(seed % 5) * 0.5F,
                    255, 240, 198, (int) (185 * VfxEasings.holdThenFade(t2, 0.10F)));
        }
        renderFlyingRocks(pose, buffers, p.x(), p.y() + 0.25D, p.z(), seed, age, t, light, 8, rad * 0.72F, 5.2F);
    }

    private static void renderSteamBlast(PoseStack pose, MultiBufferSource buffers,
                                         WorldVfxPacket p, float age, float t, int r, int g, int b) {
        float rad = Math.max(2.2F, p.radius());
        float expand = VfxEasings.easeOutQuart(t);
        float fade = VfxEasings.holdThenFade(t, 0.14F);
        VertexConsumer vc = buffers.getBuffer(RiftVfxRenderTypes.emissiveTranslucent("vfx_steam_blast", TEX_STEAM_RING));
        // 水平主激波环 + 两个斜切立体气浪环（通透清脆，绝不糊脸）
        horizontalDisc(pose.last().pose(), vc, (float) p.x(), (float) p.y(), (float) p.z(),
                rad * (0.22F + 0.85F * expand), age * 0.08F, r, g, b, (int) (210 * fade));
        pose.pushPose();
        pose.translate(p.x(), p.y(), p.z());
        pose.mulPose(Axis.XP.rotationDegrees(42.0F));
        pose.mulPose(Axis.YP.rotationDegrees(age * 4.5F));
        horizontalDisc(pose.last().pose(), vc, 0.0F, 0.0F, 0.0F,
                rad * 0.78F * (0.22F + 0.85F * expand), 0.0F, 245, 250, 255, (int) (145 * fade));
        pose.popPose();
    }

    private static void renderChainArc(PoseStack pose, MultiBufferSource buffers, Vec3 cam,
                                       WorldVfxPacket p, long seed, int ageTicks, float t, int r, int g, int b) {
        float fade = VfxEasings.holdThenFade(t, 0.35F);
        int alpha = (int) (240 * fade);
        if (alpha < 10) return;
        VertexConsumer glow = buffers.getBuffer(RiftVfxRenderTypes.VORTEX_GLOW);
        Matrix4f m = pose.last().pose();

        float x0 = (float) p.x(), y0 = (float) p.y(), z0 = (float) p.z();
        float dx = p.dirX(), dy = p.dirY(), dz = p.dirZ();
        float dLen = Mth.sqrt(dx * dx + dy * dy + dz * dz);
        if (dLen > 1e-4F && dLen <= 1.05F && p.radius() > 1.5F) {
            float k = p.radius() / dLen;
            dx *= k; dy *= k; dz *= k;
        }
        float x1 = x0 + dx, y1 = y0 + dy, z1 = z0 + dz;
        int segments = 6;
        // 每 2 tick 换一次折线随机种子，呈现高压雷电高频跳跃感
        Random rnd = new Random(seed ^ ((long) (ageTicks / 2) * 0x9E3779B9L));
        float jitter = 0.28F * (0.65F + 0.35F * fade);

        float px = x0, py = y0, pz = z0;
        for (int i = 1; i <= segments; i++) {
            float u = i / (float) segments;
            float nx = Mth.lerp(u, x0, x1);
            float ny = Mth.lerp(u, y0, y1);
            float nz = Mth.lerp(u, z0, z1);
            if (i < segments) {
                float env = Mth.sin(u * Mth.PI);
                nx += (rnd.nextFloat() * 2.0F - 1.0F) * jitter * env;
                ny += (rnd.nextFloat() * 2.0F - 1.0F) * jitter * env;
                nz += (rnd.nextFloat() * 2.0F - 1.0F) * jitter * env;
            }
            // 外晕 + 炽白细电芯
            EnergyVfxPrimitives.cameraFacingBeam(m, glow, cam, px, py, pz, nx, ny, nz,
                    0.12F * fade + 0.03F, r, g, b, (int) (alpha * 0.55F));
            EnergyVfxPrimitives.cameraFacingBeam(m, glow, cam, px, py, pz, nx, ny, nz,
                    0.042F, 245, 252, 255, alpha);
            // 中段派生 1 条细电弧分叉
            if (i == 3) {
                float bx = nx + (rnd.nextFloat() * 2.0F - 1.0F) * 0.75F;
                float by = ny + (rnd.nextFloat() * 2.0F - 1.0F) * 0.55F;
                float bz = nz + (rnd.nextFloat() * 2.0F - 1.0F) * 0.75F;
                EnergyVfxPrimitives.cameraFacingBeam(m, glow, cam, nx, ny, nz, bx, by, bz,
                        0.032F, r, g, b, (int) (alpha * 0.70F));
            }
            px = nx; py = ny; pz = nz;
        }
    }

    private static void renderPulseRing(PoseStack pose, MultiBufferSource buffers,
                                        WorldVfxPacket p, float age, float t, int r, int g, int b) {
        float rad = Math.max(2.0F, p.radius());
        float expand = VfxEasings.easeOutQuart(t);
        float fade = VfxEasings.holdThenFade(t, 0.14F);
        if (p.variant() == 2) {
            // 日照高对比协议脉冲：半透明高饱底环 + 锐利加色冲击外环，白天草地和暗洞都清晰可辨
            VertexConsumer baseVc = buffers.getBuffer(RiftVfxRenderTypes.emissiveTranslucent("vfx_pulse_proto_base", TEX_LOCK_SIGIL));
            horizontalDisc(pose.last().pose(), baseVc, (float) p.x(), (float) p.y() + 0.12F, (float) p.z(),
                    rad * (0.24F + 0.80F * expand), age * 0.06F, r, g, b, (int) (205 * fade));
            VertexConsumer addVc = buffers.getBuffer(RiftVfxRenderTypes.emissiveAdditive("vfx_pulse_proto_add", TEX_IMPACT_RING));
            horizontalDisc(pose.last().pose(), addVc, (float) p.x(), (float) p.y() + 0.22F, (float) p.z(),
                    rad * (0.20F + 0.88F * expand), -age * 0.08F, Math.min(255, r + 40), Math.min(255, g + 40), Math.min(255, b + 40), (int) (220 * fade));
            return;
        }
        ResourceLocation tex = p.variant() == 1 ? TEX_IMPACT_RING : TEX_STEAM_RING;
        VertexConsumer vc = buffers.getBuffer(RiftVfxRenderTypes.emissiveAdditive("vfx_pulse_" + p.variant(), tex));
        horizontalDisc(pose.last().pose(), vc, (float) p.x(), (float) p.y() + 0.16F, (float) p.z(),
                rad * (0.20F + 0.85F * expand), age * 0.05F, r, g, b, (int) (225 * fade));
        horizontalDisc(pose.last().pose(), vc, (float) p.x(), (float) p.y() + 0.75F + t * 0.45F, (float) p.z(),
                rad * 0.68F * (0.25F + 0.85F * expand), -age * 0.07F, 255, 244, 224, (int) (145 * fade));
    }

    private static void renderDeflectShield(PoseStack pose, MultiBufferSource buffers,
                                            WorldVfxPacket p, float age, float t, int r, int g, int b) {
        if (p.variant() == 1) {
            // 3D 立体六边形静滞能量罩：三片 60° 交错垂直蜂窝晶面 + 上下束缚光环（通透不糊屏）
            float pop = t < 0.12F ? 0.30F + 0.70F * VfxEasings.easeOutBack(t / 0.12F, 1.4F)
                    : (t > 0.88F ? Math.max(0.15F, 1.0F - (t - 0.88F) / 0.12F) : 1.0F);
            float pulse = 1.0F + 0.025F * Mth.sin(age * 0.35F);
            float fade = t < 0.10F ? (t / 0.10F) : (t > 0.86F ? (1.0F - (t - 0.86F) / 0.14F) : 1.0F);
            float rad = Math.max(1.55F, Math.min(2.85F, p.scale() > 1.4F ? p.scale() * 0.82F : 1.95F)) * pop * pulse;
            float halfH = rad * 0.92F;

            VertexConsumer wallVc = buffers.getBuffer(RiftVfxRenderTypes.emissiveTranslucent("vfx_hex_dome", TEX_HEX_SHIELD));
            for (int i = 0; i < 3; i++) {
                pose.pushPose();
                pose.translate(p.x(), p.y() + 0.15D, p.z());
                pose.mulPose(Axis.YP.rotationDegrees(i * 60.0F + age * 1.1F));
                Matrix4f m = pose.last().pose();
                quad(m, wallVc,
                        -rad, -halfH, 0.0F, 0.0F, 1.0F,
                        rad, -halfH, 0.0F, 1.0F, 1.0F,
                        rad, halfH, 0.0F, 1.0F, 0.0F,
                        -rad, halfH, 0.0F, 0.0F, 0.0F,
                        r, g, b, (int) (165 * fade));
                pose.popPose();
            }

            VertexConsumer sigilVc = buffers.getBuffer(RiftVfxRenderTypes.emissiveTranslucent("vfx_hex_dome_ring", TEX_LOCK_SIGIL));
            horizontalDisc(pose.last().pose(), sigilVc, (float) p.x(), (float) p.y() - halfH * 0.62F, (float) p.z(),
                    rad * 1.08F, age * 0.04F, r, g, b, (int) (210 * fade));
            horizontalDisc(pose.last().pose(), sigilVc, (float) p.x(), (float) p.y() + halfH * 0.78F, (float) p.z(),
                    rad * 0.72F, -age * 0.06F, Math.min(255, r + 45), Math.min(255, g + 45), Math.min(255, b + 45), (int) (170 * fade));
            return;
        }
        // 前 22% 弹性过冲展开 (0.25 -> 1.12 -> 1.0)，后段干净收拢
        float pop = t < 0.24F ? 0.25F + 0.75F * VfxEasings.easeOutBack(t / 0.24F, 1.7F) : 1.0F;
        float fade = VfxEasings.holdThenFade(t, 0.35F);
        float size = Math.max(0.85F, p.scale()) * pop;

        Vec3 dir = new Vec3(p.dirX(), p.dirY(), p.dirZ());
        if (dir.lengthSqr() < 1e-4) dir = new Vec3(0, 0, 1);
        dir = dir.normalize();
        float yaw = (float) Math.atan2(dir.x, dir.z);
        float pitch = (float) -Math.asin(Mth.clamp(dir.y, -0.95D, 0.95D));

        VertexConsumer vc = buffers.getBuffer(RiftVfxRenderTypes.emissiveAdditive("vfx_hex_shield", TEX_HEX_SHIELD));
        pose.pushPose();
        pose.translate(p.x(), p.y(), p.z());
        pose.mulPose(Axis.YP.rotation(yaw));
        pose.mulPose(Axis.XP.rotation(pitch));
        Matrix4f m = pose.last().pose();
        quad(m, vc,
                -size, -size, 0.0F, 0.0F, 1.0F,
                size, -size, 0.0F, 1.0F, 1.0F,
                size, size, 0.0F, 1.0F, 0.0F,
                -size, size, 0.0F, 0.0F, 0.0F,
                r, g, b, (int) (245 * fade));
        pose.popPose();
    }

    /** 躯体反射弧投射轨迹光束（AIM_POINT / RAY_LINE / ANCHOR）：细亮导引弦 + 落点收束准星，零烟雾污染。 */
    private static void renderProtocolBeam(PoseStack pose, MultiBufferSource buffers, Vec3 cam,
                                           WorldVfxPacket p, float age, float t, int r, int g, int b) {
        float fade = VfxEasings.holdThenFade(t, 0.28F);
        int alpha = (int) (235 * fade);
        if (alpha < 10) return;

        float x0 = (float) p.x(), y0 = (float) p.y(), z0 = (float) p.z();
        float dx = p.dirX(), dy = p.dirY(), dz = p.dirZ();
        float dLen = Mth.sqrt(dx * dx + dy * dy + dz * dz);
        if (dLen > 1e-4F && dLen <= 1.05F && p.radius() > 1.5F) {
            float k = p.radius() / dLen;
            dx *= k; dy *= k; dz *= k;
        }
        float x1 = x0 + dx, y1 = y0 + dy, z1 = z0 + dz;

        float outerW = (p.variant() == 1 ? 0.145F : 0.095F) * (0.45F + 0.55F * fade);
        float coreW = (p.variant() == 1 ? 0.048F : 0.032F);
        VertexConsumer glow = buffers.getBuffer(RiftVfxRenderTypes.VORTEX_GLOW);
        Matrix4f m = pose.last().pose();
        EnergyVfxPrimitives.cameraFacingBeam(m, glow, cam, x0, y0, z0, x1, y1, z1,
                outerW, r, g, b, (int) (alpha * 0.62F));
        EnergyVfxPrimitives.cameraFacingBeam(m, glow, cam, x0, y0, z0, x1, y1, z1,
                coreW, 248, 252, 255, alpha);

        // 落点高精度锁定准星环（由外向内快速收敛）
        float reticleR = Mth.lerp(VfxEasings.easeOutQuart(t), 1.35F, 0.65F);
        VertexConsumer reticleVc = buffers.getBuffer(RiftVfxRenderTypes.emissiveTranslucent("vfx_proto_reticle", TEX_LOCK_SIGIL));
        horizontalDisc(m, reticleVc, x1, y1 + 0.06F, z1, reticleR, age * 0.14F, r, g, b, (int) (210 * fade));
    }

    /** 回声重放全息倒计时虚影：双环逆旋收缩 + 3 根竖向相位标尺，1.4 秒后二次引爆前清晰预警。 */
    private static void renderEchoGhost(PoseStack pose, MultiBufferSource buffers,
                                        WorldVfxPacket p, float age, float t, int r, int g, int b) {
        float baseR = Math.max(1.4F, Math.min(3.5F, p.radius()));
        float shrink = Mth.lerp(VfxEasings.easeInCubic(t), 1.15F, 0.22F);
        float appear = Math.min(1.0F, t * 5.0F);
        float pulse = 0.85F + 0.15F * Mth.sin(age * (0.45F + t * 0.9F));
        int alpha = (int) (220 * appear * pulse);

        Matrix4f m = pose.last().pose();
        VertexConsumer outerVc = buffers.getBuffer(RiftVfxRenderTypes.emissiveTranslucent("vfx_echo_outer", TEX_LOCK_SIGIL));
        horizontalDisc(m, outerVc, (float) p.x(), (float) p.y() + 0.10F, (float) p.z(),
                baseR * shrink, age * (0.08F + t * 0.16F), r, g, b, alpha);

        VertexConsumer innerVc = buffers.getBuffer(RiftVfxRenderTypes.emissiveAdditive("vfx_echo_inner", TEX_IMPACT_RING));
        horizontalDisc(m, innerVc, (float) p.x(), (float) p.y() + 0.45F + 0.55F * (1.0F - t), (float) p.z(),
                baseR * (0.35F + 0.50F * (1.0F - shrink)), -age * 0.15F,
                Math.min(255, r + 50), Math.min(255, g + 50), Math.min(255, b + 50), (int) (185 * appear));

        // 3 根极简竖向全息折面（确保平视和俯视都能一眼定位回声点）
        VertexConsumer pillarVc = buffers.getBuffer(RiftVfxRenderTypes.emissiveTranslucent("vfx_echo_pillar", TEX_HEX_SHIELD));
        float pillarH = 1.25F * (0.65F + 0.35F * (1.0F - t));
        float ringR = baseR * shrink * 0.72F;
        for (int i = 0; i < 3; i++) {
            float ang = i * (Mth.TWO_PI / 3.0F) + age * 0.08F;
            pose.pushPose();
            pose.translate(p.x() + Mth.cos(ang) * ringR, p.y() + pillarH * 0.55F, p.z() + Mth.sin(ang) * ringR);
            pose.mulPose(Axis.YP.rotation(-ang + Mth.HALF_PI));
            Matrix4f pm = pose.last().pose();
            quad(pm, pillarVc,
                    -0.22F, -pillarH * 0.5F, 0.0F, 0.0F, 1.0F,
                    0.22F, -pillarH * 0.5F, 0.0F, 1.0F, 1.0F,
                    0.22F, pillarH * 0.5F, 0.0F, 1.0F, 0.0F,
                    -0.22F, pillarH * 0.5F, 0.0F, 0.0F, 0.0F,
                    r, g, b, (int) (155 * appear));
            pose.popPose();
        }
    }

    private static void renderGuillotineSlash(PoseStack pose, MultiBufferSource buffers,
                                              WorldVfxPacket p, float age, float t, int r, int g, int b) {
        // 0..0.18 上方蓄力闪现 -> 0.18..0.34 按 t^4 极速垂直斩落 -> 0.34..1.0 顿挫停顿后消散
        float slashScale = Math.max(1.3F, p.scale());
        VertexConsumer slashVc = buffers.getBuffer(RiftVfxRenderTypes.emissiveAdditive("vfx_guillotine", TEX_GUILLOTINE));
        if (t < 0.18F) {
            float wt = t / 0.18F;
            float s = slashScale * (0.45F + 0.35F * VfxEasings.easeOutQuart(wt));
            pose.pushPose();
            pose.translate(p.x(), p.y() + 2.4F, p.z());
            pose.mulPose(Axis.YP.rotationDegrees(age * 10.0F));
            emitCrossSlash(pose.last().pose(), slashVc, s, 255, 160, 165, (int) (190 * wt));
            pose.popPose();
            return;
        }
        float dropT = t < 0.34F ? VfxEasings.easeInQuart((t - 0.18F) / 0.16F) : 1.0F;
        float fade = t < 0.34F ? 1.0F : VfxEasings.holdThenFade((t - 0.34F) / 0.66F, 0.22F);
        float curY = (float) p.y() + Mth.lerp(dropT, 2.4F, 0.25F);
        float expand = 1.0F + (t >= 0.34F ? 0.35F * VfxEasings.easeOutQuart((t - 0.34F) / 0.66F) : 0.0F);

        pose.pushPose();
        pose.translate(p.x(), curY, p.z());
        pose.mulPose(Axis.YP.rotationDegrees((float) Math.toDegrees(Math.atan2(p.dirX(), p.dirZ()))));
        emitCrossSlash(pose.last().pose(), slashVc, slashScale * expand, r, g, b, (int) (250 * fade));
        pose.popPose();

        if (t >= 0.32F) {
            float rt = (t - 0.32F) / 0.68F;
            VertexConsumer ringVc = buffers.getBuffer(RiftVfxRenderTypes.emissiveAdditive("vfx_exec_ring", TEX_IMPACT_RING));
            horizontalDisc(pose.last().pose(), ringVc, (float) p.x(), (float) p.y() - 0.6F, (float) p.z(),
                    slashScale * (0.45F + 1.35F * VfxEasings.easeOutQuart(rt)), rt * 0.4F,
                    235, 38, 56, (int) (225 * VfxEasings.holdThenFade(rt, 0.18F)));
        }
    }

    private static void renderBleedBurst(PoseStack pose, MultiBufferSource buffers,
                                         WorldVfxPacket p, float age, float t, int r, int g, int b) {
        if (p.variant() == 0) {
            VertexConsumer slashVc = buffers.getBuffer(RiftVfxRenderTypes.emissiveAdditive("vfx_bleed_slash", TEX_GUILLOTINE));
            // 普通叠层：一道干脆利落的斜切猩红锋痕
            float s = Math.max(0.75F, p.scale()) * (0.75F + 0.35F * VfxEasings.easeOutQuart(t));
            int a = (int) (225 * VfxEasings.holdThenFade(t, 0.20F));
            pose.pushPose();
            pose.translate(p.x(), p.y(), p.z());
            pose.mulPose(Axis.YP.rotationDegrees(p.dirX() * 57.3F));
            emitCrossSlash(pose.last().pose(), slashVc, s, r, g, b, a);
            pose.popPose();
            return;
        }
        // 5 层血爆：前 16% 向心蓄力抽吸 -> 后 84% 猩红锯齿冲击环 + 十字血斩爆裂
        float rad = Math.max(2.6F, p.radius());
        VertexConsumer ringVc = buffers.getBuffer(RiftVfxRenderTypes.emissiveAdditive("vfx_bleed_ring", TEX_IMPACT_RING));
        if (t < 0.16F) {
            float k = t / 0.16F;
            horizontalDisc(pose.last().pose(), ringVc, (float) p.x(), (float) p.y(), (float) p.z(),
                    rad * Mth.lerp(VfxEasings.easeInCubic(k), 0.72F, 0.18F), age * 0.25F,
                    220, 26, 48, (int) (200 * k));
            return;
        }
        float bt = (t - 0.16F) / 0.84F;
        float fade = VfxEasings.holdThenFade(bt, 0.16F);
        horizontalDisc(pose.last().pose(), ringVc, (float) p.x(), (float) p.y(), (float) p.z(),
                rad * (0.20F + 0.92F * VfxEasings.easeOutQuart(bt)), -bt * 0.45F, r, g, b, (int) (245 * fade));
        VertexConsumer slashVc = buffers.getBuffer(RiftVfxRenderTypes.emissiveAdditive("vfx_bleed_slash", TEX_GUILLOTINE));
        pose.pushPose();
        pose.translate(p.x(), p.y() + 0.4F, p.z());
        emitCrossSlash(pose.last().pose(), slashVc, rad * 0.55F * (0.65F + 0.45F * VfxEasings.easeOutQuart(bt)),
                255, 76, 88, (int) (235 * fade));
        pose.popPose();
    }

    private static void renderBlockerShatter(PoseStack pose, MultiBufferSource buffers,
                                             WorldVfxPacket p, long seed, float age, float t,
                                             int r, int g, int b) {
        float rad = Math.max(3.5F, p.radius());
        float expand = VfxEasings.easeOutQuart(t);
        float fade = VfxEasings.holdThenFade(t, 0.18F);
        VertexConsumer ringVc = buffers.getBuffer(RiftVfxRenderTypes.emissiveAdditive("vfx_blocker_shatter", TEX_IMPACT_RING));
        horizontalDisc(pose.last().pose(), ringVc, (float) p.x(), (float) p.y() + 0.25F, (float) p.z(),
                rad * (0.22F + 0.95F * expand), age * 0.08F, r, g, b, (int) (245 * fade));
        horizontalDisc(pose.last().pose(), ringVc, (float) p.x(), (float) p.y() + 0.95F, (float) p.z(),
                rad * 0.65F * (0.25F + 0.90F * expand), -age * 0.11F, 255, 255, 255, (int) (180 * fade));
        renderFlyingShards(pose, buffers, p.x(), p.y() + 0.7D, p.z(), seed, t, 10, rad * 0.85F, r, g, b);
    }

    // ==================== 3. 3D 立体山峰、飞溅棱岩与通用几何原语 ====================

    /** 渲染多岩层立体深岩巨峰（中央主峰 + 4 错落棱肩 + 底部倒锥岩根）。 */
    private static void emitMountainPeakMesh(PoseStack pose, MultiBufferSource buffers,
                                             int light, int variant, float alpha) {
        if (alpha <= 0.04F) return;
        int a = Math.max(0, Math.min(255, Math.round(alpha * 255.0F)));
        // 按山体规模/维度区分厚重深岩本色（高对比不发灰白，0=深板岩、1=下界黑石、2=末地黑曜岩）
        int baseTint = switch (variant) {
            case 1 -> (a << 24) | 0x8F6E66;
            case 2 -> (a << 24) | 0x7A6899;
            default -> (a << 24) | 0x98A2B2;
        };
        int darkTint = switch (variant) {
            case 1 -> (a << 24) | 0x6A4E48;
            case 2 -> (a << 24) | 0x564872;
            default -> (a << 24) | 0x727C8C;
        };
        RenderType rt = alpha >= 0.98F ? RenderType.entitySolid(TEX_ROCK_FACADE)
                : RenderType.entityTranslucent(TEX_ROCK_FACADE);
        VertexConsumer vc = buffers.getBuffer(rt);
        Vector3f normal = new Vector3f();

        // 底部宽岩盘 + 倒锥岩根（更暗沉，托出上峰层次）
        rockBlock(pose, vc, light, darkTint, 0.0F, 0.35F, 0.0F, 3.2F, 1.1F, 3.0F, 0.0F, 0.0F, normal);
        rockBlock(pose, vc, light, darkTint, 0.0F, -0.45F, 0.0F, 1.85F, 0.95F, 1.75F, 18.0F, 0.0F, normal);
        // 中层主峰体
        rockBlock(pose, vc, light, baseTint, 0.10F, 1.55F, -0.08F, 2.35F, 1.85F, 2.25F, 8.0F, 3.0F, normal);
        // 顶层尖棱主峰
        rockBlock(pose, vc, light, baseTint, 0.18F, 2.85F, -0.14F, 1.35F, 1.55F, 1.28F, 22.0F, -5.0F, normal);
        // 四向错落棱岩肩（打破方盒单调感，呈现真实嶙峋山岳剪影）
        rockBlock(pose, vc, light, darkTint, 1.38F, 0.95F, 0.72F, 1.35F, 1.45F, 1.25F, 31.0F, 9.0F, normal);
        rockBlock(pose, vc, light, baseTint, -1.42F, 1.15F, 0.45F, 1.28F, 1.75F, 1.32F, -24.0F, -8.0F, normal);
        rockBlock(pose, vc, light, darkTint, -0.82F, 0.85F, -1.36F, 1.42F, 1.32F, 1.18F, 42.0F, 7.0F, normal);
        rockBlock(pose, vc, light, baseTint, 0.96F, 1.28F, -1.18F, 1.15F, 1.88F, 1.22F, -36.0F, -6.0F, normal);
    }

    private static void rockBlock(PoseStack pose, VertexConsumer vc, int light, int argb,
                                  float x, float y, float z, float sx, float sy, float sz,
                                  float yawDeg, float rollDeg, Vector3f normal) {
        pose.pushPose();
        pose.translate(x, y, z);
        if (yawDeg != 0.0F) pose.mulPose(Axis.YP.rotationDegrees(yawDeg));
        if (rollDeg != 0.0F) pose.mulPose(Axis.ZP.rotationDegrees(rollDeg));
        CuboidMeshEmitter.cube(pose.last(), vc, light, argb, sx, sy, sz, normal, true);
        pose.popPose();
    }

    /** 真实重力抛物线飞溅的 3D 深岩碎块（末段自然缩隐，零残影垃圾）。 */
    private static void renderFlyingRocks(PoseStack pose, MultiBufferSource buffers,
                                          double ox, double oy, double oz, long seed,
                                          float age, float t, int light, int count,
                                          float maxSpread, float launchH) {
        Random rnd = new Random(seed ^ 0x7F31L);
        VertexConsumer vc = buffers.getBuffer(RenderType.entitySolid(TEX_ROCK_FACADE));
        Vector3f normal = new Vector3f();
        float shrink = t < 0.70F ? 1.0F : (1.0F - (t - 0.70F) / 0.30F);
        if (shrink <= 0.05F) return;

        for (int i = 0; i < count; i++) {
            float ang = i * (Mth.TWO_PI / count) + (rnd.nextFloat() - 0.5F) * 0.42F;
            float radialSpeed = maxSpread * (0.55F + rnd.nextFloat() * 0.65F);
            float peakY = launchH * (0.52F + rnd.nextFloat() * 0.62F);
            float baseSize = (0.34F + rnd.nextFloat() * 0.38F) * shrink;

            // 真实抛物线 + 落地一次轻弹
            float flightT = Math.min(1.0F, t * 1.18F);
            float rNow = radialSpeed * VfxEasings.easeOutQuart(flightT);
            float hNow = 4.0F * peakY * flightT * (1.0F - flightT);
            if (flightT >= 1.0F) {
                float bounceT = (t - 1.0F / 1.18F) / (1.0F - 1.0F / 1.18F);
                hNow = Math.max(0.0F, 0.85F * 4.0F * bounceT * (1.0F - bounceT));
                rNow += radialSpeed * 0.10F * bounceT;
            }

            pose.pushPose();
            pose.translate(ox + Mth.cos(ang) * rNow, oy + hNow, oz + Mth.sin(ang) * rNow);
            pose.mulPose(Axis.YP.rotationDegrees(age * (12.0F + i * 2.5F)));
            pose.mulPose(Axis.XP.rotationDegrees(age * (16.0F + (i % 3) * 5.0F)));
            CuboidMeshEmitter.cube(pose.last(), vc, light, 0xFFD4DBE6,
                    baseSize, baseSize * 0.82F, baseSize * 1.18F, normal, true);
            pose.popPose();
        }
    }

    /** 发光抛物线晶棱飞片（用于搬山投炉与封锁晶核碎裂）。 */
    private static void renderFlyingShards(PoseStack pose, MultiBufferSource buffers,
                                           double ox, double oy, double oz, long seed,
                                           float t, int count, float maxSpread, int r, int g, int b) {
        Random rnd = new Random(seed ^ 0x3A9CL);
        VertexConsumer vc = buffers.getBuffer(RiftVfxRenderTypes.emissiveSolid(TEX_FACET, true));
        Vector3f normal = new Vector3f();
        float shrink = 1.0F - t * t;
        if (shrink <= 0.05F) return;
        int argb = 0xFF000000 | (r << 16) | (g << 8) | b;
        for (int i = 0; i < count; i++) {
            float ang = i * (Mth.TWO_PI / count) + rnd.nextFloat() * 0.5F;
            float dist = maxSpread * (0.45F + rnd.nextFloat() * 0.65F) * VfxEasings.easeOutQuart(t);
            float peakH = (1.8F + rnd.nextFloat() * 2.4F);
            float h = 4.0F * peakH * t * (1.0F - t);
            float sz = (0.20F + rnd.nextFloat() * 0.22F) * shrink;
            pose.pushPose();
            pose.translate(ox + Mth.cos(ang) * dist, oy + h, oz + Mth.sin(ang) * dist);
            pose.mulPose(Axis.YP.rotationDegrees(t * 420.0F + i * 37.0F));
            pose.mulPose(Axis.ZP.rotationDegrees(t * 310.0F));
            CuboidMeshEmitter.cube(pose.last(), vc, FULL_BRIGHT, argb, sz * 0.65F, sz * 1.85F, sz * 0.65F, normal, true);
            pose.popPose();
        }
    }

    /** 6 段真实弯曲 3D 月牙刀波面（非平板，立体弧形斩切）。 */
    private static void emitCurvedBladeArc(Matrix4f m, VertexConsumer vc, float halfW, float depth,
                                           int r, int g, int b, int a) {
        int segs = 6;
        for (int i = 0; i < segs; i++) {
            float u0 = i / (float) segs;
            float u1 = (i + 1) / (float) segs;
            float a0 = (u0 - 0.5F) * 2.0F;
            float a1 = (u1 - 0.5F) * 2.0F;
            float x0 = a0 * halfW;
            float x1 = a1 * halfW;
            float curve0 = (1.0F - a0 * a0) * 0.45F * depth;
            float curve1 = (1.0F - a1 * a1) * 0.45F * depth;
            quad(m, vc,
                    x0, 0.0F, curve0 - depth * 0.65F, u0, 0.0F,
                    x1, 0.0F, curve1 - depth * 0.65F, u1, 0.0F,
                    x1, 0.0F, curve1 + depth * 0.35F, u1, 1.0F,
                    x0, 0.0F, curve0 + depth * 0.35F, u0, 1.0F,
                    r, g, b, a);
        }
    }

    private static void emitCrossSlash(Matrix4f m, VertexConsumer vc, float half, int r, int g, int b, int a) {
        quad(m, vc,
                -half, -half, 0.0F, 0.0F, 1.0F,
                half, -half, 0.0F, 1.0F, 1.0F,
                half, half, 0.0F, 1.0F, 0.0F,
                -half, half, 0.0F, 0.0F, 0.0F,
                r, g, b, a);
        quad(m, vc,
                0.0F, -half, -half, 0.0F, 1.0F,
                0.0F, -half, half, 1.0F, 1.0F,
                0.0F, half, half, 1.0F, 0.0F,
                0.0F, half, -half, 0.0F, 0.0F,
                r, g, b, a);
    }

    public static void horizontalDisc(Matrix4f m, VertexConsumer vc,
                                      float cx, float y, float cz, float halfSize, float rotRadians,
                                      int r, int g, int b, int a) {
        if (a <= 4 || halfSize <= 0.01F) return;
        float c = Mth.cos(rotRadians) * halfSize;
        float s = Mth.sin(rotRadians) * halfSize;
        quad(m, vc,
                cx - c + s, y, cz - s - c, 0.0F, 0.0F,
                cx + c + s, y, cz + s - c, 1.0F, 0.0F,
                cx + c - s, y, cz + s + c, 1.0F, 1.0F,
                cx - c - s, y, cz - s + c, 0.0F, 1.0F,
                r, g, b, a);
    }

    public static void quad(Matrix4f m, VertexConsumer vc,
                            float x0, float y0, float z0, float u0, float v0,
                            float x1, float y1, float z1, float u1, float v1,
                            float x2, float y2, float z2, float u2, float v2,
                            float x3, float y3, float z3, float u3, float v3,
                            int r, int g, int b, int a) {
        vtx(m, vc, x0, y0, z0, u0, v0, r, g, b, a);
        vtx(m, vc, x1, y1, z1, u1, v1, r, g, b, a);
        vtx(m, vc, x2, y2, z2, u2, v2, r, g, b, a);
        vtx(m, vc, x3, y3, z3, u3, v3, r, g, b, a);
    }

    private static void vtx(Matrix4f m, VertexConsumer vc,
                            float x, float y, float z, float u, float v,
                            int r, int g, int b, int a) {
        vc.addVertex(m, x, y, z)
                .setColor(r, g, b, a)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(FULL_BRIGHT)
                .setNormal(0.0F, 1.0F, 0.0F);
    }
}
