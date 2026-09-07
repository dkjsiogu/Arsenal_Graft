package com.arsenalgraft.client.rift;

import com.arsenalgraft.client.renderer.EnergyVfxPrimitives;
import com.arsenalgraft.rift.RiftRitualPhase;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** 横向裂口、定向抽取流和实体调压锁销的状态反馈。 */
final class RiftMechanicalCoreEffects {
    private RiftMechanicalCoreEffects() {
    }

    static void render(PoseStack pose, MultiBufferSource buffer, RiftCuboidRenderer cube,
                       Vec3 camera, float time, RiftRitualVisualState state) {
        float activity = activity(state.phase(), state.phaseTicks());
        float stress = state.dangerIntensity();
        float hit = Math.min(1.0F, state.altarHitTicks() / 12.0F);
        float pulse = (float) Math.sin(time * (0.16F + stress * 0.30F));
        float aperture = 0.35F + activity * 0.65F;
        for (int side = -1; side <= 1; side += 2) {
            float lock = state.maintenanceTicks() > 0 ? -0.16F
                    : pulse * (0.035F + stress * 0.10F) - (1 - activity) * 0.18F;
            cube.boxAt(RiftCuboidRenderer.IRON_DARK, side * 1.78F, 6.12F + lock, -1.12F,
                    0.48F, 1.48F, 0.42F);
            cube.boxAt(RiftCuboidRenderer.STEEL, side * 1.78F, 5.60F + lock, -1.34F,
                    0.64F, 0.28F, 0.20F);
            cube.boxAtRotated(RiftCuboidRenderer.GOLD, side * 2.15F, 7.50F, -1.22F,
                    0, 0, activity * time * 0.7F, 0.38F, 0.12F, 0.10F);
        }
        VertexConsumer glow = buffer.getBuffer(RiftVfxRenderTypes.VORTEX_GLOW);
        Matrix4f matrix = pose.last().pose();
        int green = (int) (156 - stress * 90);
        int intensity = (int) (28 + activity * 158 + Math.abs(pulse) * activity * 36);

        for (int face = -1; face <= 1; face += 2) {
            for (int lip = -1; lip <= 1; lip += 2) {
                for (int i = 0; i < 16; i++) {
                    float x0 = -3.2F + i * 0.4F;
                    float x1 = x0 + 0.4F;
                    float shake = (float) Math.sin(time * 1.1F + i) * (0.014F * stress + 0.03F * hit);
                    float y0 = 4.08F + lip * seamHeight(i) * aperture + shake;
                    float y1 = 4.08F + lip * seamHeight(i + 1) * aperture + shake;
                    float z = face * 1.28F;
                    beam(matrix, glow, camera, x0, y0, z, x1, y1, z,
                            0.17F, 255, green / 2, 18, intensity / 3);
                    beam(matrix, glow, camera, x0, y0, z, x1, y1, z,
                            0.060F, 255, green, 30, intensity);
                    beam(matrix, glow, camera, x0, y0, z, x1, y1, z,
                            0.016F, 255, 227, 142, intensity);
                }
            }
            if (activity > 0.15F) {
                for (int side = -1; side <= 1; side += 2) {
                    for (int i = 0; i < 9; i++) {
                        float progress = (time * (0.014F + state.extractionRate() * 0.028F) + i / 9.0F) % 1;
                        if (state.phase() == RiftRitualPhase.RETURNING) {
                            progress = 1 - progress;
                        }
                        float x = side * (0.4F + progress * 2.65F);
                        float y = 4.08F + (float) Math.sin(i * 2.41F) * (0.4F - progress * 0.3F);
                        beam(matrix, glow, camera, x, y, face * 1.30F,
                                x + side * 0.16F, y - 0.025F, face * 1.30F,
                                0.020F, 255, green, 40, (int) (activity * (100 + progress * 85)));
                    }
                }
            }
        }

        for (int side = -1; side <= 1; side += 2) {
            for (int i = 0; i < 6; i++) {
                float progress = (time * 0.020F * activity + i / 6.0F) % 1;
                float z = 0.48F + progress * 3.12F;
                beam(matrix, glow, camera, side * 3.30F, 4.02F - progress * 0.05F, z,
                        side * 3.30F, 4.02F - progress * 0.05F, z + 0.14F,
                        0.028F, 255, green, 32, (int) (activity * 160));
            }
        }
        float level = Math.max(0.08F, state.vesselFill());
        beam(matrix, glow, camera, -0.9F, 6.05F, -1.15F,
                -0.9F + level * 1.8F, 6.05F, -1.15F,
                0.025F, 255, green, 38, (int) (35 + activity * 95));
    }

    static float seamHeight(int point) {
        if (point == 0 || point == 16) {
            return 0.10F;
        }
        float taper = Math.min(1, Math.min(point, 16 - point) / 2.0F);
        return taper * (0.70F + (point % 2 == 0 ? 0.13F : -0.10F));
    }

    static float activity(RiftRitualPhase phase, int phaseTicks) {
        return switch (phase) {
            case INACTIVE -> 0;
            case INTERRUPTED -> Math.max(0, 1 - phaseTicks / 24.0F) * 0.25F;
            case PRIMING -> Math.min(1, phaseTicks / 60.0F);
            case RETURNING -> 0.36F;
            default -> 1;
        };
    }

    private static void beam(Matrix4f matrix, VertexConsumer consumer, Vec3 camera,
                             float x0, float y0, float z0, float x1, float y1, float z1,
                             float width, int red, int green, int blue, int alpha) {
        EnergyVfxPrimitives.cameraFacingBeam(matrix, consumer, camera,
                x0, y0, z0, x1, y1, z1, width, red, green, blue, alpha);
    }
}
