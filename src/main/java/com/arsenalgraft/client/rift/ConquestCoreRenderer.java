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
            com.mojang.blaze3d.systems.RenderSystem.setShaderFogStart(clearDistance + 16);
            com.mojang.blaze3d.systems.RenderSystem.setShaderFogEnd(clearDistance + 64);
            renderModel(mc, pose, camera, core, layout, battle, time);
            buffers.endBatch();
        } finally {
            com.mojang.blaze3d.systems.RenderSystem.setShaderFogStart(fogStart);
            com.mojang.blaze3d.systems.RenderSystem.setShaderFogEnd(fogEnd);
        }
    }

    static float floorOffset(CoreModelAssembly model) {
        return (1.12F - model.shiftY()) / model.scale();
    }

    /** 为 V5 吊摆的最大向下振幅（0.12 × 1.18）留出净空。 */
    static float magicBaseY(float floorY, float minY) {
        return floorY - minY + 0.15F;
    }

    private static void renderModel(Minecraft mc, PoseStack pose, Vec3 camera, CompoundTag core,
                                    CoreLayout layout, CompoundTag battle, float time) {
        var assembly = CoreModelAssembly.of(layout);
        var buffers = mc.renderBuffers().bufferSource();
        int ambient = LevelRenderer.getLightColor(mc.level, mc.player.blockPosition().above());
        int light = LightTexture.pack(Math.max(4, LightTexture.block(ambient)), LightTexture.sky(ambient));
        pose.pushPose();
        pose.translate(layout.center().getX(), layout.center().getY(), layout.center().getZ());
        pose.mulPose(Axis.YP.rotationDegrees(-layout.rotation() * 90f));
        var state = visual(mc, layout, battle);
        float floorOffsetY = floorOffset(assembly);
        var side = layout.route().visualSide();
        boolean sculpted = ObjMonumentMesh.hasMonument(side);
        float magicOrigin = sculpted && layout.route() == RiftRitualRoute.MAGIC
                ? magicBaseY(floorOffsetY, ObjMonumentMesh.minY(side)) : 0.0F;
        RiftCoreLighting.configureCorePbrLighting(pose, layout.route(), assembly, time, state, floorOffsetY, magicOrigin);
        if (!sculpted) {
            Models models = MODELS.computeIfAbsent(assembly, value -> new Models(
                    RiftCorePartTemplate.fromConquestParts(side, value.original()),
                    RiftCorePartTemplate.fromConquestParts(side, value.additions())));
            models.original.render(pose, buffers, light);
            models.additions.render(pose, buffers, light);
        }

        Vec3 relativeCamera = camera.subtract(Vec3.atLowerCornerOf(layout.center()));
        double angle = layout.rotation() * Math.PI / 2, cos = Math.cos(angle), sin = Math.sin(angle);
        Vec3 localCamera = new Vec3(
                (relativeCamera.x * cos + relativeCamera.z * sin - assembly.shiftX()) / assembly.scale(),
                (relativeCamera.y - assembly.shiftY()) / assembly.scale(),
                (relativeCamera.z * cos - relativeCamera.x * sin - assembly.shiftZ()) / assembly.scale());
        pose.translate(assembly.shiftX(), assembly.shiftY(), assembly.shiftZ());
        pose.scale(assembly.scale(), assembly.scale(), assembly.scale());

        if (layout.route() == RiftRitualRoute.MAGIC) {
            pose.translate(0.0F, magicOrigin, 0.0F);
            localCamera = localCamera.subtract(0.0D, magicOrigin, 0.0D);
        }
        if (sculpted) {
            float animActivity = 0.55F + state.extractionRate() * 0.45F;
            pose.pushPose();
            if (layout.route() != RiftRitualRoute.MAGIC) pose.translate(0.0F, floorOffsetY, 0.0F);
            ObjMonumentMesh.render(side, pose, buffers, light, time, animActivity, state.phase().dangerous());
            pose.popPose();
        }
        switch (layout.route()) {
            case MECHANICAL -> RiftMechanicalCoreEffects.render(pose, buffers, RiftCuboidRenderer.metal(pose, buffers, light),
                    localCamera, time, state,
                    true, floorOffsetY, sculpted);
            case FLESH -> RiftFleshCoreEffects.render(pose, buffers, localCamera, time,
                    state.extractionRate(), state.phase(), state.phase().dangerous(), false, light,
                    sculpted, floorOffsetY);
            case MAGIC -> {
                if (!sculpted) {
                    RiftMagicCorePrimitiveRenderer.render(pose, buffers, localCamera);
                }
                RiftMagicVortexRenderer.render(pose, buffers, time, state.extractionRate(), state.vesselFill(),
                        state.phase(), state.phase().dangerous(), localCamera, true, floorOffsetY - magicOrigin);
                if (!sculpted) {
                    RiftMagicCorePrimitiveRenderer.renderCreationStar(pose, buffers);
                }
                ConquestMagicFocus.render(pose, buffers, localCamera, time, state);
            }
        }
        RiftVfxRenderTypes.flushPbr(buffers);
        pose.popPose();
        if (RECORDING) FRAMES.put(core.getUUID("Id"), new Frame(mc.level.getGameTime(), layout.stage(),
                assembly.original().size(), assembly.additions().size(), assembly.scale()));
    }

    private static RiftRitualVisualState visual(Minecraft mc, CoreLayout layout, CompoundTag battle) {
        boolean fighting = !battle.isEmpty() && !battle.getBoolean("Done");
        float integrity = fighting ? battle.getInt("Integrity") / 100f : 1f;
        float progress = fighting ? Math.clamp(battle.getInt("ExtractionPermille") / 1000f, 0f, 1f)
                : 0.18f + layout.stage() * 0.09f;
        int anchors = fighting ? battle.getInt("ActiveAnchors") : 0;
        float extractionRate = fighting
                ? (anchors > 0 ? 0.06f : Math.clamp(battle.getInt("ExtractionRatePct") / 120f, 0.15f, 1.35f))
                : 0.2f + layout.stage() * 0.11f;
        boolean critical = fighting && (integrity < 0.35f || progress >= 0.85f || anchors > 0);
        RiftRitualPhase phase = critical ? RiftRitualPhase.CRITICAL
                : fighting ? RiftRitualPhase.STRAINED : RiftRitualPhase.RUNNING;
        RiftRitualRoute route = layout.route();
        return new RiftRitualVisualState(mc.level.dimension().location(), route, phase,
                extractionRate, layout.stage() / 6f,
                progress, 0.35f, 1, integrity, anchors * 5, 0,
                route.primaryColor(), route.accentColor());
    }

    public static Frame lastFrame(UUID core) { return FRAMES.get(core); }
    static void clear() { FRAMES.clear(); MODELS.clear(); ObjMonumentMesh.clearCache(); }

    public record Frame(long gameTime, int stage, int originalParts, int addedParts, float scale) {}
    private record Models(RiftCorePartTemplate.Core original, RiftCorePartTemplate.Core additions) {}
}
