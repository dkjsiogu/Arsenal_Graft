package com.arsenalgraft.client.rift;

import com.arsenalgraft.client.renderer.EnergyVfxPrimitives;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;

/** 把原中央容器与上方冠冕连成一条抽取轴，远处也能读到仪式焦点。 */
final class ConquestMagicFocus {
    private ConquestMagicFocus() {}

    static void render(PoseStack pose, MultiBufferSource buffers, Vec3 camera, float time, RiftRitualVisualState state) {
        var consumer = buffers.getBuffer(RiftVfxRenderTypes.VORTEX_GLOW);
        var matrix = pose.last().pose();
        float activity = .65f + state.extractionRate() * .35f;
        float pulse = .85f + .15f * (float) Math.sin(time * .07f);
        EnergyVfxPrimitives.cameraFacingBeam(matrix, consumer, camera, 0, 3.70f, 0, 0, 8.72f, 0,
                .62f, 113, 115, 248, (int) (42 * activity * pulse));
        EnergyVfxPrimitives.cameraFacingBeam(matrix, consumer, camera, 0, 3.70f, 0, 0, 8.72f, 0,
                .23f, 173, 194, 255, (int) (175 * activity * pulse));
        EnergyVfxPrimitives.cameraFacingBeam(matrix, consumer, camera, 0, 3.70f, 0, 0, 8.72f, 0,
                .095f, 238, 241, 255, (int) (230 * activity));
        // 焦点落在原冠冕的顶环内，最高处沿用原光效的 9.22 格边界。
        for (int i = 0; i < 4; i++) {
            float angle = time * .012f + i * (float) Math.PI / 2;
            float x = (float) Math.cos(angle) * .48f, z = (float) Math.sin(angle) * .48f;
            EnergyVfxPrimitives.cameraFacingBeam(matrix, consumer, camera, x, 8.72f, z, 0, 9.22f, 0,
                    .065f, 208, 231, 255, (int) (195 * activity * pulse));
            EnergyVfxPrimitives.cameraFacingBeam(matrix, consumer, camera, x, 8.72f, z, 0, 8.22f, 0,
                    .045f, 161, 185, 255, (int) (150 * activity));
        }
        for (int i = 0; i < 5; i++) {
            float progress = (time * .007f + i / 5f) % 1;
            float y = 3.85f + progress * 4.55f;
            float radius = .25f - progress * .15f;
            float angle = time * .025f + i * 1.2566371f;
            float x = (float) Math.cos(angle) * radius, z = (float) Math.sin(angle) * radius;
            EnergyVfxPrimitives.cameraFacingBeam(matrix, consumer, camera, x, y, z, x, y + .11f, z,
                    .035f, 179, 201, 255, (int) (145 * activity));
        }
    }
}
