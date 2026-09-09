package com.arsenalgraft.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Vector3f;

@OnlyIn(Dist.CLIENT)
final class MechanicalArmCuboidRenderer {
    static final ResourceLocation METAL_TEXTURE =
            ResourceLocation.withDefaultNamespace("textures/block/iron_block.png");

    static final int FULL_BRIGHT = 0x00F000F0;
    static final int FORGE_IRON = 0xFF6A5E58;
    static final int IRON_DARK  = 0xFF453E38;
    static final int OCHRE      = 0xFFB06A2E;
    static final int OCHRE_HI   = 0xFFD8924E;
    static final int STEEL      = 0xFF7A746E;
    static final int EMBER      = 0xFFFF7A1A;

    private final PoseStack poseStack;
    private final VertexConsumer consumer;
    private final int packedLight;
    private final boolean firstPerson;
    private final Vector3f normalScratch = new Vector3f();

    private MechanicalArmCuboidRenderer(PoseStack poseStack, VertexConsumer consumer, int packedLight, boolean firstPerson) {
        this.poseStack = poseStack;
        this.consumer = consumer;
        this.packedLight = packedLight;
        this.firstPerson = firstPerson;
    }

    static MechanicalArmCuboidRenderer metal(PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        return new MechanicalArmCuboidRenderer(
                poseStack,
                buffer.getBuffer(RenderType.entitySolid(METAL_TEXTURE)),
                packedLight, buffer instanceof FirstPersonArmBuffer);
    }

    void boxAt(int color, float x, float y, float z, float sx, float sy, float sz) {
        boxAt(packedLight, color, x, y, z, sx, sy, sz);
    }

    void boxAt(int light, int color, float x, float y, float z, float sx, float sy, float sz) {
        poseStack.pushPose();
        poseStack.translate(x, y, z);
        box(light, color, sx, sy, sz);
        poseStack.popPose();
    }

    void box(int color, float sx, float sy, float sz) {
        box(packedLight, color, sx, sy, sz);
    }

    void box(int light, int color, float sx, float sy, float sz) {
        poseStack.pushPose();
        renderCube(light, color, sx, sy, sz);
        poseStack.popPose();
    }

    private void renderCube(int light, int color, float sx, float sy, float sz) {
        if (firstPerson) {
            var transform = poseStack.last().pose();
            float opacity = FirstPersonArmBuffer.visibility(transform.m30(), transform.m31(), transform.m32());
            if (opacity < 0.1F) return;
            color = (color & 0x00FFFFFF) | (Math.round((color >>> 24) * opacity) << 24);
        }
        CuboidMeshEmitter.cube(poseStack.last(), consumer, light, color, sx, sy, sz, normalScratch);
    }
}
