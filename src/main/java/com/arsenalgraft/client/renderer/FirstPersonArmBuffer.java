package com.arsenalgraft.client.renderer;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.util.Mth;

/** 仅淡出贴近眼睛的背部装备顶点，不移动模型或改变世界深度。 */
final class FirstPersonArmBuffer implements MultiBufferSource {
    private final MultiBufferSource delegate;

    FirstPersonArmBuffer(MultiBufferSource delegate) {
        this.delegate = delegate;
    }

    @Override
    public VertexConsumer getBuffer(RenderType type) {
        if (type == RenderType.entitySolid(RangedWeaponLayer.TEXTURE)) {
            return delegate.getBuffer(RenderType.entityTranslucentCull(RangedWeaponLayer.TEXTURE));
        }
        if (type == RenderType.entitySolid(MechanicalArmCuboidRenderer.METAL_TEXTURE)) {
            // 长条金属件由整块的中心距离控制透明度，避免逐顶点插值产生三角形拖影。
            return delegate.getBuffer(RenderType.entityTranslucentCull(MechanicalArmCuboidRenderer.METAL_TEXTURE));
        } else if (type == RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS)
                || type == RenderType.entityCutout(TextureAtlas.LOCATION_BLOCKS)
                || type == RenderType.entitySolid(TextureAtlas.LOCATION_BLOCKS)) {
            type = RenderType.entityTranslucentCull(TextureAtlas.LOCATION_BLOCKS);
        }
        return new FadingVertexConsumer(delegate.getBuffer(type));
    }

    /** 世界阶段顶点已经以相机为原点；0.9 格以内隐去，1.6 格以外完全保留。 */
    static float visibility(float x, float y, float z) {
        return visibility(x, y, z, 0.90F, 1.60F);
    }

    static float weaponVisibility(float x, float y, float z) {
        return visibility(x, y, z, 0.62F, 0.98F);
    }

    private static float visibility(float x, float y, float z, float near, float far) {
        float distanceSquared = x * x + y * y + z * z;
        float t = Mth.clamp((distanceSquared - near * near) / (far * far - near * near), 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static final class FadingVertexConsumer implements VertexConsumer {
        private final VertexConsumer delegate;
        private float opacity;

        private FadingVertexConsumer(VertexConsumer delegate) {
            this.delegate = delegate;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            opacity = visibility(x, y, z);
            delegate.addVertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            delegate.setColor(red, green, blue, Math.round(alpha * opacity));
            return this;
        }

        @Override public VertexConsumer setUv(float u, float v) { delegate.setUv(u, v); return this; }
        @Override public VertexConsumer setUv1(int u, int v) { delegate.setUv1(u, v); return this; }
        @Override public VertexConsumer setUv2(int u, int v) { delegate.setUv2(u, v); return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { delegate.setNormal(x, y, z); return this; }
    }
}
