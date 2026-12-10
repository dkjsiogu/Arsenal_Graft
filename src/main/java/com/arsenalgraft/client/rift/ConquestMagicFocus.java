package com.arsenalgraft.client.rift;

import com.arsenalgraft.client.renderer.EnergyVfxPrimitives;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** 魔法核心单一贯天圣轴光柱与高悬天顶紫白八面造物主晶（克制留白，去除冗余螺旋杂带）。 */
final class ConquestMagicFocus {
    private static final float APEX_Y = 16.40F;

    private ConquestMagicFocus() {}

    static void render(PoseStack pose, MultiBufferSource buffers, Vec3 camera, float time, RiftRitualVisualState state) {
        float activity = 0.72F + state.extractionRate() * 0.28F;
        float pulse = 0.88F + 0.12F * (float) Math.sin(time * 0.062F);
        float hover = (float) Math.sin(time * 0.026F) * 0.10F;
        Matrix4f m = pose.last().pose();

        // 1. 冠顶孤悬旋转紫白多面晶钻（静静镇守在远距天冠星环之上）
        VertexConsumer solidVc = buffers.getBuffer(
                RiftVfxRenderTypes.emissiveSolid(CoreVfxMesh.TEX_MAGIC_FACET, true));
        CoreVfxMesh.crystalOctahedron(m, solidVc, 0.0F, APEX_Y + hover, 0.0F,
                0.54F, 1.02F, 0.76F, 0.54F, time * 0.018F, 214, 182, 255, 255);
        CoreVfxMesh.crystalOctahedron(m, solidVc, 0.0F, APEX_Y + hover, 0.0F,
                0.32F, 0.64F, 0.48F, 0.32F, -time * 0.030F, 248, 252, 255, 255);

        // 2. 冠顶克制星芒
        VertexConsumer flareVc = buffers.getBuffer(
                RiftVfxRenderTypes.emissiveAdditive("magic_apex_flare", CoreVfxMesh.TEX_MAGIC_FLARE));
        CoreVfxMesh.billboard(m, flareVc, camera, 0.0F, APEX_Y + hover, 0.0F,
                1.28F + pulse * 0.16F, 1.28F + pulse * 0.16F, time * 0.012F,
                210, 234, 255, (int) (178 * activity * pulse));

        // 3. 唯一一条肃穆纤细的贯天圣轴（连结中央造物星核、高悬天冠与天顶主晶，零蛛网干扰）
        float beamStartY = RiftMagicCorePrimitiveRenderer.starY() + 0.20F;
        VertexConsumer consumer = buffers.getBuffer(RiftVfxRenderTypes.VORTEX_GLOW);
        EnergyVfxPrimitives.cameraFacingBeam(m, consumer, camera, 0, beamStartY, 0, 0, APEX_Y + hover, 0,
                0.28F, 134, 152, 255, (int) (42 * activity * pulse));
        EnergyVfxPrimitives.cameraFacingBeam(m, consumer, camera, 0, beamStartY, 0, 0, APEX_Y + hover, 0,
                0.095F, 186, 222, 255, (int) (158 * activity * pulse));
        EnergyVfxPrimitives.cameraFacingBeam(m, consumer, camera, 0, beamStartY, 0, 0, APEX_Y + hover, 0,
                0.042F, 246, 250, 255, (int) (215 * activity));
    }
}
