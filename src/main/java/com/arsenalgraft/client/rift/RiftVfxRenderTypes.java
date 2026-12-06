package com.arsenalgraft.client.rift;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 能量类特效的 RenderType 集合。原本是裂隙专属(包私有),现在魔力护盾渲染层也在用,
 * 所以提到 public。
 *
 * <p>注意这与 {@code client/renderer/EnergyVfxPrimitives} 的分工:那边是共享的**顶点发射**
 * 原语(线段/火花/光束),这边是共享的**渲染状态**。如果之后再多几个跨特性消费者,
 * 按 framework-api.md 的共享渲染原语约定,这个类应当搬到 {@code client/renderer/} 去,
 * 而不是让更多包反向依赖 {@code client.rift}。</p>
 */
public final class RiftVfxRenderTypes extends RenderType {
    private static final TransparencyStateShard VORTEX_DARKEN_TRANSPARENCY = new TransparencyStateShard(
            "arsenalgraft_vortex_darken",
            () -> {
                RenderSystem.enableBlend();
                RenderSystem.blendFuncSeparate(
                        GlStateManager.SourceFactor.ONE_MINUS_SRC_ALPHA,
                        GlStateManager.DestFactor.SRC_COLOR,
                        GlStateManager.SourceFactor.ONE,
                        GlStateManager.DestFactor.ZERO);
            },
            () -> {
                RenderSystem.disableBlend();
                RenderSystem.defaultBlendFunc();
            });

    static final RenderType VORTEX_DARK = create(
            "arsenalgraft_rift_vortex_dark",
            DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.TRIANGLES,
            4096,
            false,
            true,
            CompositeState.builder()
                    .setShaderState(POSITION_COLOR_SHADER)
                    .setTransparencyState(VORTEX_DARKEN_TRANSPARENCY)
                    .setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setWriteMaskState(COLOR_WRITE)
                    .setCullState(NO_CULL)
                    .createCompositeState(false));

    static final RenderType VORTEX_OCCLUSION = create(
            "arsenalgraft_rift_vortex_occlusion",
            DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.TRIANGLES,
            8192,
            false,
            true,
            CompositeState.builder()
                    .setShaderState(POSITION_COLOR_SHADER)
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setWriteMaskState(COLOR_WRITE)
                    .setCullState(NO_CULL)
                    .createCompositeState(false));

    public static final RenderType VORTEX_GLOW = create(
            "arsenalgraft_rift_vortex_glow",
            DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.TRIANGLES,
            4096,
            false,
            true,
            CompositeState.builder()
                    .setShaderState(POSITION_COLOR_SHADER)
                    .setTransparencyState(LIGHTNING_TRANSPARENCY)
                    .setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setWriteMaskState(COLOR_WRITE)
                    .setCullState(NO_CULL)
                    .createCompositeState(false));

    static final RenderType VORTEX_LENS_GLOW = create(
            "arsenalgraft_rift_vortex_lens_glow",
            DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.TRIANGLES,
            4096,
            false,
            true,
            CompositeState.builder()
                    .setShaderState(POSITION_COLOR_SHADER)
                    .setTransparencyState(LIGHTNING_TRANSPARENCY)
                    .setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setWriteMaskState(COLOR_WRITE)
                    .setCullState(NO_CULL)
                    .createCompositeState(false));

    static final RenderType VORTEX_OVERLAY_GLOW = create(
            "arsenalgraft_rift_vortex_overlay_glow",
            DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.TRIANGLES,
            4096,
            false,
            true,
            CompositeState.builder()
                    .setShaderState(POSITION_COLOR_SHADER)
                    .setTransparencyState(LIGHTNING_TRANSPARENCY)
                    .setDepthTestState(NO_DEPTH_TEST)
                    .setWriteMaskState(COLOR_WRITE)
                    .setCullState(NO_CULL)
                    .createCompositeState(false));

    public static final RenderType VORTEX_TRANSLUCENT = create(
            "arsenalgraft_rift_vortex_translucent",
            DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.TRIANGLES,
            4096,
            false,
            true,
            CompositeState.builder()
                    .setShaderState(POSITION_COLOR_SHADER)
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setWriteMaskState(COLOR_WRITE)
                    .setCullState(NO_CULL)
                    .createCompositeState(false));

    static final RenderType VORTEX_STAR_GLOW = create(
            "arsenalgraft_rift_vortex_star_glow",
            DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.TRIANGLES,
            4096,
            false,
            true,
            CompositeState.builder()
                    .setShaderState(POSITION_COLOR_SHADER)
                    .setTransparencyState(LIGHTNING_TRANSPARENCY)
                    .setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setWriteMaskState(COLOR_WRITE)
                    .setCullState(NO_CULL)
                    .createCompositeState(false));

    private static final Map<String, RenderType> EMISSIVE_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, RenderType> PBR_CACHE = new ConcurrentHashMap<>();
    private static final RenderStateShard.TexturingStateShard PBR_UNIFORM_STATE =
            new RenderStateShard.TexturingStateShard(
                    "arsenalgraft_core_pbr_uniforms", RiftCoreShaders::applyPbrUniforms, () -> {});

    public static RenderType corePbrSolid(ResourceLocation texture, boolean noCull) {
        String key = (noCull ? "pbr_solid_nc|" : "pbr_solid|") + texture;
        return PBR_CACHE.computeIfAbsent(key, ignored -> create(
                noCull ? "arsenalgraft_core_pbr_solid_nc" : "arsenalgraft_core_pbr_solid",
                DefaultVertexFormat.NEW_ENTITY,
                VertexFormat.Mode.QUADS,
                4096,
                false,
                false,
                CompositeState.builder()
                        .setShaderState(new RenderStateShard.ShaderStateShard(RiftCoreShaders.pbr()))
                        .setTextureState(new RenderStateShard.TextureStateShard(texture, false, false))
                        .setTexturingState(PBR_UNIFORM_STATE)
                        .setTransparencyState(NO_TRANSPARENCY)
                        .setLightmapState(LIGHTMAP)
                        .setOverlayState(OVERLAY)
                        .setCullState(noCull ? NO_CULL : CULL)
                        .setDepthTestState(LEQUAL_DEPTH_TEST)
                        .setWriteMaskState(COLOR_DEPTH_WRITE)
                        .createCompositeState(false)));
    }

    public static RenderType corePbrTranslucent(ResourceLocation texture, boolean noCull) {
        String key = (noCull ? "pbr_trans_nc|" : "pbr_trans|") + texture;
        return PBR_CACHE.computeIfAbsent(key, ignored -> create(
                noCull ? "arsenalgraft_core_pbr_trans_nc" : "arsenalgraft_core_pbr_trans",
                DefaultVertexFormat.NEW_ENTITY,
                VertexFormat.Mode.QUADS,
                2048,
                false,
                true,
                CompositeState.builder()
                        .setShaderState(new RenderStateShard.ShaderStateShard(RiftCoreShaders.pbr()))
                        .setTextureState(new RenderStateShard.TextureStateShard(texture, false, false))
                        .setTexturingState(PBR_UNIFORM_STATE)
                        .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                        .setLightmapState(LIGHTMAP)
                        .setOverlayState(OVERLAY)
                        .setCullState(noCull ? NO_CULL : CULL)
                        .setDepthTestState(LEQUAL_DEPTH_TEST)
                        .setWriteMaskState(COLOR_DEPTH_WRITE)
                        .createCompositeState(false)));
    }

    public static void flushPbr(net.minecraft.client.renderer.MultiBufferSource buffer) {
        if (!(buffer instanceof net.minecraft.client.renderer.MultiBufferSource.BufferSource bs)) return;
        for (RenderType rt : PBR_CACHE.values()) {
            bs.endBatch(rt);
        }
    }

    public static RenderType emissiveSolid(ResourceLocation texture, boolean noCull) {
        String key = (noCull ? "solid_nc|" : "solid|") + texture;
        return EMISSIVE_CACHE.computeIfAbsent(key, ignored -> create(
                noCull ? "arsenalgraft_core_emissive_solid_nc" : "arsenalgraft_core_emissive_solid",
                DefaultVertexFormat.NEW_ENTITY,
                VertexFormat.Mode.QUADS,
                4096,
                false,
                false,
                CompositeState.builder()
                        .setShaderState(new RenderStateShard.ShaderStateShard(RiftCoreShaders.emissive()))
                        .setTextureState(new RenderStateShard.TextureStateShard(texture, false, false))
                        .setTransparencyState(NO_TRANSPARENCY)
                        .setCullState(noCull ? NO_CULL : CULL)
                        .setDepthTestState(LEQUAL_DEPTH_TEST)
                        .setWriteMaskState(COLOR_DEPTH_WRITE)
                        .createCompositeState(false)));
    }

    public static RenderType emissiveTranslucent(String layerTag, ResourceLocation texture) {
        String key = "trans|" + layerTag + "|" + texture;
        return EMISSIVE_CACHE.computeIfAbsent(key, ignored -> create(
                "arsenalgraft_core_emissive_trans_" + layerTag,
                DefaultVertexFormat.NEW_ENTITY,
                VertexFormat.Mode.QUADS,
                2048,
                false,
                false,
                CompositeState.builder()
                        .setShaderState(new RenderStateShard.ShaderStateShard(RiftCoreShaders.emissive()))
                        .setTextureState(new RenderStateShard.TextureStateShard(texture, false, false))
                        .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                        .setCullState(NO_CULL)
                        .setDepthTestState(LEQUAL_DEPTH_TEST)
                        .setWriteMaskState(COLOR_WRITE)
                        .createCompositeState(false)));
    }

    public static RenderType emissiveAdditive(String layerTag, ResourceLocation texture) {
        String key = "add|" + layerTag + "|" + texture;
        return EMISSIVE_CACHE.computeIfAbsent(key, ignored -> create(
                "arsenalgraft_core_emissive_add_" + layerTag,
                DefaultVertexFormat.NEW_ENTITY,
                VertexFormat.Mode.QUADS,
                2048,
                false,
                false,
                CompositeState.builder()
                        .setShaderState(new RenderStateShard.ShaderStateShard(RiftCoreShaders.emissive()))
                        .setTextureState(new RenderStateShard.TextureStateShard(texture, false, false))
                        .setTransparencyState(LIGHTNING_TRANSPARENCY)
                        .setCullState(NO_CULL)
                        .setDepthTestState(LEQUAL_DEPTH_TEST)
                        .setWriteMaskState(COLOR_WRITE)
                        .createCompositeState(false)));
    }

    private RiftVfxRenderTypes(String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize,
                               boolean affectsCrumbling, boolean sortOnUpload,
                               Runnable setupState, Runnable clearState) {
        super(name, format, mode, bufferSize, affectsCrumbling, sortOnUpload, setupState, clearState);
    }
}
