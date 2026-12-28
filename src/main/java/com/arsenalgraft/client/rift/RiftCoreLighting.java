package com.arsenalgraft.client.rift;

import com.arsenalgraft.client.rift.RiftCoreShaders.MaterialProfile;
import com.arsenalgraft.rift.RiftRitualRoute;
import com.arsenalgraft.rift.RiftRitualRoute.VisualSide;
import com.arsenalgraft.rift.model.CoreModelAssembly;
import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 裂隙祭坛与征服巨核共用的 PBR 点光源配置。
 *
 * <p>光源坐标按当前 {@link PoseStack} 变换到视图空间后写入着色器；
 * 祭坛保持固定底座尺寸，征服巨核则随 {@link CoreModelAssembly#scale()} 同步缩放照射半径。</p>
 */
final class RiftCoreLighting {
    private RiftCoreLighting() {}

    static void configureAltarPbrLighting(PoseStack pose, VisualSide side, float time, float extraction) {
        Matrix4f matrix = pose.last().pose();
        switch (side) {
            case MECHANICAL -> {
                float flicker = mechanicalFlicker(time);
                submitLights(matrix, MaterialProfile.MECHANICAL,
                        4.10F, 6.0F, 1.95F * flicker, 0.68F * flicker, 0.14F * flicker,
                        0.85F, 4.6F, 1.55F * flicker, 0.50F * flicker, 0.11F * flicker);
            }
            case FLESH -> {
                float cycle = cardiacCycle(time, extraction);
                float crown = crownPulse(cycle);
                float mid = midPulse(cycle);
                submitLights(matrix, MaterialProfile.FLESH,
                        7.25F, 6.2F, 1.42F * crown, 0.36F * crown, 0.12F * crown,
                        3.80F, 5.0F, 1.18F * mid, 0.26F * mid, 0.10F * mid);
            }
            case MAGIC -> {
                float pulse = magicPulse(time);
                submitLights(matrix, MaterialProfile.MAGIC,
                        RiftMagicCorePrimitiveRenderer.starY(), 7.8F, 0.66F * pulse, 0.88F * pulse, 1.95F * pulse,
                        7.35F, 8.8F, 1.05F * pulse, 0.58F * pulse, 1.85F * pulse);
            }
        }
    }

    static void configureCorePbrLighting(PoseStack pose, RiftRitualRoute route, CoreModelAssembly assembly,
                                         float time, RiftRitualVisualState state, float floorOffsetY, float magicOrigin) {
        pose.pushPose();
        pose.translate(assembly.shiftX(), assembly.shiftY(), assembly.shiftZ());
        pose.scale(assembly.scale(), assembly.scale(), assembly.scale());
        pose.translate(0.0F, magicOrigin, 0.0F);
        Matrix4f matrix = pose.last().pose();
        float scale = assembly.scale();
        switch (route) {
            case MECHANICAL -> {
                float flicker = mechanicalFlicker(time) + 0.05F * (float) Math.sin(time * 0.67F);
                float drillTip = Math.max(-2.60F, floorOffsetY);
                submitLights(matrix, MaterialProfile.MECHANICAL,
                        4.10F, 6.2F * scale, 2.05F * flicker, 0.72F * flicker, 0.14F * flicker,
                        drillTip + 0.95F, 5.6F * scale, 1.85F * flicker, 0.58F * flicker, 0.11F * flicker);
            }
            case FLESH -> {
                float cycle = cardiacCycle(time, state.extractionRate());
                float crown = crownPulse(cycle);
                float mid = midPulse(cycle);
                submitLights(matrix, MaterialProfile.FLESH,
                        7.25F, 6.5F * scale, 1.48F * crown, 0.38F * crown, 0.13F * crown,
                        3.80F, 5.2F * scale, 1.24F * mid, 0.28F * mid, 0.11F * mid);
            }
            case MAGIC -> {
                float pulse = magicPulse(time);
                submitLights(matrix, MaterialProfile.MAGIC,
                        RiftMagicCorePrimitiveRenderer.starY(), 8.2F * scale, 0.68F * pulse, 0.92F * pulse, 2.05F * pulse,
                        7.35F, 9.2F * scale, 1.12F * pulse, 0.62F * pulse, 1.92F * pulse);
            }
        }
        pose.popPose();
    }

    private static float mechanicalFlicker(float time) {
        return 0.90F + 0.10F * (float) Math.sin(time * 0.24F);
    }

    private static float cardiacCycle(float time, float extraction) {
        float speed = 0.032F + Math.min(1.0F, extraction) * 0.018F;
        return time * speed;
    }

    private static float crownPulse(float cycle) {
        return 0.74F + 0.36F * RiftFleshCoreEffects.cardiacBeat(cycle - 0.28F);
    }

    private static float midPulse(float cycle) {
        return 0.74F + 0.32F * RiftFleshCoreEffects.cardiacBeat(cycle - 0.14F);
    }

    private static float magicPulse(float time) {
        return 0.92F + 0.12F * (float) Math.sin(time * 0.072F);
    }

    private static void submitLights(Matrix4f matrix, MaterialProfile profile,
                                     float y0, float radius0, float r0, float g0, float b0,
                                     float y1, float radius1, float r1, float g1, float b1) {
        Vector3f first = matrix.transformPosition(new Vector3f(0.0F, y0, 0.0F));
        Vector3f second = matrix.transformPosition(new Vector3f(0.0F, y1, 0.0F));
        RiftCoreShaders.configureCoreLighting(profile, first, radius0, r0, g0, b0,
                second, radius1, r1, g1, b1);
    }
}
