package com.arsenalgraft.client.renderer;

import com.arsenalgraft.entity.GuidedMissileEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;

/** 带尾翼、红色导引头和发光喷口的实体导弹。 */
public final class GuidedMissileRenderer extends EntityRenderer<GuidedMissileEntity> {
    private final Vector3f normal = new Vector3f();
    public GuidedMissileRenderer(EntityRendererProvider.Context context) { super(context); }
    @Override public ResourceLocation getTextureLocation(GuidedMissileEntity entity) { return RangedWeaponLayer.TEXTURE; }

    @Override public void render(GuidedMissileEntity entity, float yaw, float partialTick, PoseStack pose,
                                 MultiBufferSource buffer, int light) {
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(entity.getYRot()));
        pose.mulPose(Axis.XP.rotationDegrees(-entity.getXRot()));
        part(pose, buffer, light, 0xFFC6CCCF, 0, 0.12f, 0.12f, 0.60f);
        part(pose, buffer, light, 0xFFDC745B, 0.32f, 0.075f, 0.075f, 0.14f);
        part(pose, buffer, 0xF000F0, 0xFFFFC862, -0.32f, 0.075f, 0.075f, 0.04f);
        part(pose, buffer, light, 0xFF485661, -0.19f, 0.32f, 0.035f, 0.14f);
        part(pose, buffer, light, 0xFF485661, -0.19f, 0.035f, 0.32f, 0.14f);
        pose.popPose();
        super.render(entity, yaw, partialTick, pose, buffer, light);
    }

    private void part(PoseStack pose, MultiBufferSource buffer, int light, int color,
                      float z, float xSize, float ySize, float zSize) {
        pose.pushPose(); pose.translate(0, 0, z);
        CuboidMeshEmitter.cube(pose.last(), buffer.getBuffer(RenderType.entitySolid(RangedWeaponLayer.TEXTURE)),
                light, color, xSize, ySize, zSize, normal, true);
        pose.popPose();
    }
}
