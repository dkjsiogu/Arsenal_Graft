package com.arsenalgraft.client.rift;

import com.arsenalgraft.rift.RiftRitualPhase;
import com.arsenalgraft.rift.RiftRitualRoute;
import com.arsenalgraft.rift.conquest.CoreLayout;
import com.arsenalgraft.rift.model.CoreModelAssembly;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** 由附近核心快照绘制原模型，不依赖中心区块的方块实体是否仍在客户端。 */
public final class ConquestCoreRenderer {
    private static final boolean RECORDING = Boolean.getBoolean("arsenalgraft.conquestSystemsShot")
            || Boolean.getBoolean("arsenalgraft.conquestInvasionShot")
            || Boolean.getBoolean("arsenalgraft.coreStudioShot");
    private static final Map<CoreModelAssembly, Models> MODELS = new HashMap<>();
    private static final Map<UUID, Frame> FRAMES = new LinkedHashMap<>() {
        @Override protected boolean removeEldestEntry(Map.Entry<UUID, Frame> eldest) { return size() > 12; }
    };

    private ConquestCoreRenderer() {}

    static void render(Minecraft mc, PoseStack pose, Vec3 camera, CompoundTag core,
                       CoreLayout layout, CompoundTag battle, float time) {
        if (core.getInt("ModelRevision") < CoreModelAssembly.REVISION) return;
        float fogStart = com.mojang.blaze3d.systems.RenderSystem.getShaderFogStart();
        float fogEnd = com.mojang.blaze3d.systems.RenderSystem.getShaderFogEnd();
        float visualSpan = Math.max(layout.width(), layout.bodyWidth() * (layout.route() == RiftRitualRoute.MAGIC ? 2.65f : 1.35f));
        var bounds = layout.bounds();
        float clearDistance = (float) (camera.distanceTo(bounds.getCenter())
                + Math.hypot(visualSpan, layout.height() * 1.6) * 0.75 + 32);
        boolean shortView = fogStart < clearDistance
                && mc.gameRenderer.getMainCamera().getFluidInCamera() == net.minecraft.world.level.material.FogType.NONE
                && !mc.player.hasEffect(net.minecraft.world.effect.MobEffects.BLINDNESS)
                && !mc.player.hasEffect(net.minecraft.world.effect.MobEffects.DARKNESS);
        if (!shortView) { renderModel(mc, pose, camera, core, layout, battle, time); return; }
        var buffers = mc.renderBuffers().bufferSource();
        buffers.endBatch();
        try {
            // 巨核与魔法远距法阵的远端可以跨出地形视距雾线；只延长本次模型绘制的雾距，随后恢复世界雾。
            com.mojang.blaze3d.systems.RenderSystem.setShaderFogStart(clearDistance + 16);
            com.mojang.blaze3d.systems.RenderSystem.setShaderFogEnd(clearDistance + 64);
            renderModel(mc, pose, camera, core, layout, battle, time);
            buffers.endBatch();
        } finally {
            com.mojang.blaze3d.systems.RenderSystem.setShaderFogStart(fogStart);
            com.mojang.blaze3d.systems.RenderSystem.setShaderFogEnd(fogEnd);
        }
    }

    private static void renderModel(Minecraft mc, PoseStack pose, Vec3 camera, CompoundTag core,
                                    CoreLayout layout, CompoundTag battle, float time) {
        var assembly = CoreModelAssembly.of(layout);
        Models models = MODELS.computeIfAbsent(assembly, value -> new Models(
                RiftCorePartTemplate.fromConquestParts(layout.route().visualSide(), value.original()),
                RiftCorePartTemplate.fromConquestParts(layout.route().visualSide(), value.additions())));
        var buffers = mc.renderBuffers().bufferSource();
        int ambient = LevelRenderer.getLightColor(mc.level, mc.player.blockPosition().above());
        int light = LightTexture.pack(Math.max(4, LightTexture.block(ambient)), LightTexture.sky(ambient));
        pose.pushPose();
        pose.translate(layout.center().getX(), layout.center().getY(), layout.center().getZ());
        pose.mulPose(Axis.YP.rotationDegrees(-layout.rotation() * 90f));
        var state = visual(mc, layout, battle);
        float floorOffsetY = (1.12F - assembly.shiftY()) / assembly.scale();
        configureCorePbrLighting(pose, layout.route(), assembly, time, state, floorOffsetY);
        models.original.render(pose, buffers, light);
        models.additions.render(pose, buffers, light);

        Vec3 relativeCamera = camera.subtract(Vec3.atLowerCornerOf(layout.center()));
        double angle = layout.rotation() * Math.PI / 2, cos = Math.cos(angle), sin = Math.sin(angle);
        Vec3 localCamera = new Vec3(
                (relativeCamera.x * cos + relativeCamera.z * sin - assembly.shiftX()) / assembly.scale(),
                (relativeCamera.y - assembly.shiftY()) / assembly.scale(),
                (relativeCamera.z * cos - relativeCamera.x * sin - assembly.shiftZ()) / assembly.scale());
        pose.translate(assembly.shiftX(), assembly.shiftY(), assembly.shiftZ());
        pose.scale(assembly.scale(), assembly.scale(), assembly.scale());
        RiftCuboidRenderer cube = RiftCuboidRenderer.metal(pose, buffers, light);
        switch (layout.route()) {
            case MECHANICAL -> RiftMechanicalCoreEffects.render(pose, buffers, cube, localCamera, time, state,
                    true, floorOffsetY);
            case FLESH -> RiftFleshCoreEffects.render(pose, buffers, localCamera, time,
                    state.extractionRate(), state.phase(), state.phase().dangerous(), false, light);
            case MAGIC -> {
                RiftMagicCorePrimitiveRenderer.render(pose, buffers, localCamera);
                RiftMagicVortexRenderer.render(pose, buffers, time, state.extractionRate(), state.vesselFill(),
                        state.phase(), state.phase().dangerous(), localCamera, true, floorOffsetY);
                RiftMagicCorePrimitiveRenderer.renderCreationStar(pose, buffers);
                ConquestMagicFocus.render(pose, buffers, localCamera, time, state);
            }
        }
        RiftVfxRenderTypes.flushPbr(buffers);
        pose.popPose();
        if (RECORDING) FRAMES.put(core.getUUID("Id"), new Frame(mc.level.getGameTime(), layout.stage(),
                assembly.original().size(), assembly.additions().size(), assembly.scale()));
    }

    private static void configureCorePbrLighting(PoseStack pose, RiftRitualRoute route,
                                                 CoreModelAssembly assembly, float time,
                                                 RiftRitualVisualState state, float floorOffsetY) {
        pose.pushPose();
        pose.translate(assembly.shiftX(), assembly.shiftY(), assembly.shiftZ());
        pose.scale(assembly.scale(), assembly.scale(), assembly.scale());
        org.joml.Matrix4f m = pose.last().pose();
        float s = assembly.scale();
        switch (route) {
            case MECHANICAL -> {
                float flicker = 0.90F + 0.10F * (float) Math.sin(time * 0.24F) + 0.05F * (float) Math.sin(time * 0.67F);
                float drillTip = Math.max(-2.60F, floorOffsetY);
                org.joml.Vector3f mawPos = m.transformPosition(new org.joml.Vector3f(0.0F, 4.10F, 0.0F));
                org.joml.Vector3f pitPos = m.transformPosition(new org.joml.Vector3f(0.0F, drillTip + 0.95F, 0.0F));
                RiftCoreShaders.configureCoreLighting(RiftCoreShaders.MaterialProfile.MECHANICAL,
                        mawPos, 6.2F * s, 2.05F * flicker, 0.72F * flicker, 0.14F * flicker,
                        pitPos, 5.6F * s, 1.85F * flicker, 0.58F * flicker, 0.11F * flicker);
            }
            case FLESH -> {
                float speed = 0.032F + Math.min(1.0F, state.extractionRate()) * 0.018F;
                float beatCrown = RiftFleshCoreEffects.cardiacBeat(time * speed - 0.28F);
                float beatMid = RiftFleshCoreEffects.cardiacBeat(time * speed - 0.14F);
                float p0 = 0.74F + 0.36F * beatCrown;
                float p1 = 0.74F + 0.32F * beatMid;
                org.joml.Vector3f heartPos = m.transformPosition(new org.joml.Vector3f(0.0F, 7.25F, 0.0F));
                org.joml.Vector3f spinePos = m.transformPosition(new org.joml.Vector3f(0.0F, 3.80F, 0.0F));
                RiftCoreShaders.configureCoreLighting(RiftCoreShaders.MaterialProfile.FLESH,
                        heartPos, 6.5F * s, 1.48F * p0, 0.38F * p0, 0.13F * p0,
                        spinePos, 5.2F * s, 1.24F * p1, 0.28F * p1, 0.11F * p1);
            }
            case MAGIC -> {
                float pulse = 0.92F + 0.12F * (float) Math.sin(time * 0.072F);
                org.joml.Vector3f starPos = m.transformPosition(new org.joml.Vector3f(0.0F, RiftMagicCorePrimitiveRenderer.STAR_Y, 0.0F));
                org.joml.Vector3f crownPos = m.transformPosition(new org.joml.Vector3f(0.0F, 7.35F, 0.0F));
                RiftCoreShaders.configureCoreLighting(RiftCoreShaders.MaterialProfile.MAGIC,
                        starPos, 8.2F * s, 0.68F * pulse, 0.92F * pulse, 2.05F * pulse,
                        crownPos, 9.2F * s, 1.12F * pulse, 0.62F * pulse, 1.92F * pulse);
            }
        }
        pose.popPose();
    }

    private static RiftRitualVisualState visual(Minecraft mc, CoreLayout layout, CompoundTag battle) {
        boolean fighting = !battle.isEmpty() && !battle.getBoolean("Done");
        float integrity = fighting ? battle.getInt("Integrity") / 100f : 1;
        RiftRitualPhase phase = integrity < 0.35f ? RiftRitualPhase.CRITICAL
                : fighting ? RiftRitualPhase.STRAINED : RiftRitualPhase.RUNNING;
        RiftRitualRoute route = layout.route();
        return new RiftRitualVisualState(mc.level.dimension().location(), route, phase,
                0.2f + layout.stage() * 0.11f, layout.stage() / 6f,
                0.18f + layout.stage() * 0.09f, 0.35f, 1, integrity, 0, 0,
                route.primaryColor(), route.accentColor());
    }

    public static Frame lastFrame(UUID core) { return FRAMES.get(core); }
    static void clear() { FRAMES.clear(); MODELS.clear(); }

    public record Frame(long gameTime, int stage, int originalParts, int addedParts, float scale) {}
    private record Models(RiftCorePartTemplate.Core original, RiftCorePartTemplate.Core additions) {}
}
