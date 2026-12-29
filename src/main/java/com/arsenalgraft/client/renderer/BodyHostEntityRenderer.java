package com.arsenalgraft.client.renderer;

import com.arsenalgraft.body.BodyHostType;
import com.arsenalgraft.client.rift.RiftVfxRenderTypes;
import com.arsenalgraft.entity.BodyHostEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Entity shell for the three sculpted, non-humanoid body hosts. */
public class BodyHostEntityRenderer extends EntityRenderer<BodyHostEntity> {
    private static final ResourceLocation MAGIC_GOLEM_TEXTURE =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "textures/entity/magic_golem.png");
    private static final ResourceLocation MECHANICAL_AUTOMATON_TEXTURE =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "textures/entity/mechanical_automaton.png");
    private static final ResourceLocation FLESH_GOLEM_TEXTURE =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "textures/entity/flesh_golem.png");
    private static final ResourceLocation ROGUE_HOST_HALO_TEXTURE =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "textures/vfx/steam_shock_ring.png");

    public BodyHostEntityRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.62F;
    }

    @Override
    public ResourceLocation getTextureLocation(BodyHostEntity entity) {
        BodyHostType type = entity.bodyHostSpec().hostType();
        return switch (type) {
            case MAGIC_GOLEM -> MAGIC_GOLEM_TEXTURE;
            case MECHANICAL_AUTOMATON -> MECHANICAL_AUTOMATON_TEXTURE;
            case FLESH_GOLEM, PLAYER_BODY -> FLESH_GOLEM_TEXTURE;
        };
    }

    @Override
    public void render(BodyHostEntity entity, float yaw, float partialTick, PoseStack pose,
                       MultiBufferSource buffers, int packedLight) {
        float age = entity.tickCount + partialTick;
        float bodyYaw = Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot);
        float headYaw = Mth.rotLerp(partialTick, entity.yHeadRotO, entity.yHeadRot) - bodyYaw;
        float headPitch = Mth.lerp(partialTick, entity.xRotO, entity.getXRot());
        float limbSwing = entity.walkAnimation.position(partialTick);
        float limbSwingAmount = entity.walkAnimation.speed(partialTick);
        float hurtFlash = entity.hurtTime > 0 ? Mth.clamp((entity.hurtTime - partialTick) / 10.0F, 0.0F, 1.0F) : 0.0F;

        pose.pushPose();
        // 雕塑坐标系：+Y 向上，+Z 为实体正前方。yaw=0 朝南(+Z)，故绕 Y 旋转 -bodyYaw 即可在 360° 完全对齐朝向！
        pose.mulPose(Axis.YP.rotationDegrees(-bodyYaw));
        if (entity.deathTime > 0) {
            float death = Mth.clamp((entity.deathTime + partialTick) / 20.0F, 0.0F, 1.0F);
            pose.mulPose(Axis.ZP.rotationDegrees(death * 90.0F));
        }
        BodyHostSculptedRenderer.render(entity, pose, buffers, packedLight, partialTick, age,
                limbSwing, limbSwingAmount, -headYaw, headPitch, hurtFlash);
        pose.popPose();

        if (entity.isRogueWild()) {
            renderRogueHalo(entity, partialTick, pose, buffers);
        }
        // EntityRenderer keeps the standard nameplate and visibility rules.
        super.render(entity, yaw, partialTick, pose, buffers, packedLight);
    }

    private void renderRogueHalo(BodyHostEntity entity, float partialTick, PoseStack pose,
                                 MultiBufferSource buffers) {
        int color = switch (entity.bodyHostSpec().hostType()) {
            case MECHANICAL_AUTOMATON -> 0xFFB140;
            case FLESH_GOLEM -> 0xFF3A30;
            case MAGIC_GOLEM -> 0xC496FF;
            default -> 0xC496FF;
        };
        float time = entity.tickCount + partialTick;
        VertexConsumer halo = buffers.getBuffer(
                RiftVfxRenderTypes.emissiveTranslucent("rogue_host_halo", ROGUE_HOST_HALO_TEXTURE));
        float pulse = 0.94F + 0.06F * Mth.sin(time * 0.10F);
        int r = (color >> 16) & 0xFF;
        int g = (color >> 8) & 0xFF;
        int b = color & 0xFF;
        pose.pushPose();
        pose.translate(0.0D, entity.getBbHeight() - 0.18F, 0.0D);
        pose.mulPose(Axis.YP.rotationDegrees(time * 2.2F));
        pose.mulPose(Axis.XP.rotationDegrees(14.0F));
        WorldVfxRenderer.horizontalDisc(pose.last().pose(), halo, 0.0F, 0.0F, 0.0F,
                0.78F * pulse, time * 0.03F, r, g, b, 225);
        WorldVfxRenderer.horizontalDisc(pose.last().pose(), halo, 0.0F, 0.04F, 0.0F,
                0.56F * pulse, -time * 0.05F,
                Math.min(255, r + 40), Math.min(255, g + 40), Math.min(255, b + 40), 175);
        pose.popPose();
    }
}
