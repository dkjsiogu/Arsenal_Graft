package com.arsenalgraft.client.renderer;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderType;

/**
 * 无贴图的纯色渲染状态，供「不需要方块图集」的界面级几何使用（沙盘的天幕、暗格网格、门框的能量帘）。
 *
 * <p>它们都是 {@code POSITION_COLOR} 四边形：顶点只写位置与颜色，因此不能调用 setUv/setLight/setNormal。
 * 与 {@code client/rift/RiftVfxRenderTypes} 的分工一致：那边是裂隙特效的专用状态，这里是跨特性共享的一小套。</p>
 */
public final class EnergyRenderTypes extends RenderType {
    /** 加色发光：用于能量线、光点、光柱（替代会把顶点写进天气缓冲的 {@code RenderType.lightning()}）。 */
    public static final RenderType GLOW = create("arsenalgraft_energy_glow",
            DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 8192, false, true,
            CompositeState.builder()
                    .setShaderState(POSITION_COLOR_SHADER)
                    .setTransparencyState(LIGHTNING_TRANSPARENCY)
                    .setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setWriteMaskState(COLOR_WRITE)
                    .setCullState(NO_CULL)
                    .createCompositeState(false));

    /** 背景天幕：不写深度，只填色，因此无论观察者在门的哪一侧，后面的地形都还能画在它上面。 */
    public static final RenderType SKY = create("arsenalgraft_energy_sky",
            DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 4096, false, true,
            CompositeState.builder()
                    .setShaderState(POSITION_COLOR_SHADER)
                    .setTransparencyState(NO_TRANSPARENCY)
                    .setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setWriteMaskState(COLOR_WRITE)
                    .setCullState(NO_CULL)
                    .createCompositeState(false));

    /** 沙盘地形的方块贴图状态：双面可见，于是从门内回看时同一个沙盘也立得住。 */
    public static final RenderType TERRAIN = create("arsenalgraft_sandbox_terrain",
            DefaultVertexFormat.BLOCK, VertexFormat.Mode.QUADS, 1536, true, false,
            CompositeState.builder()
                    .setShaderState(RENDERTYPE_CUTOUT_SHADER)
                    .setTextureState(BLOCK_SHEET)
                    .setTransparencyState(NO_TRANSPARENCY)
                    .setLightmapState(LIGHTMAP)
                    .setOverlayState(OVERLAY)
                    .setCullState(NO_CULL)
                    .createCompositeState(true));

    /** 不透明纯色：用于暗格底板这类要被后面几何正常遮挡的实心面。 */
    public static final RenderType FLAT = create("arsenalgraft_energy_flat",
            DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 4096, false, true,
            CompositeState.builder()
                    .setShaderState(POSITION_COLOR_SHADER)
                    .setTransparencyState(NO_TRANSPARENCY)
                    .setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setWriteMaskState(COLOR_DEPTH_WRITE)
                    .setCullState(NO_CULL)
                    .createCompositeState(false));

    /** 半透明纯色：用于能量帘、水面光泽这类要透出后面内容的薄面。 */
    public static final RenderType VEIL = create("arsenalgraft_energy_veil",
            DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 4096, false, true,
            CompositeState.builder()
                    .setShaderState(POSITION_COLOR_SHADER)
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setWriteMaskState(COLOR_WRITE)
                    .setCullState(NO_CULL)
                    .createCompositeState(false));

    private EnergyRenderTypes(String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize,
                              boolean affectsCrumbling, boolean sortOnUpload, Runnable setupState, Runnable clearState) {
        super(name, format, mode, bufferSize, affectsCrumbling, sortOnUpload, setupState, clearState);
    }
}
