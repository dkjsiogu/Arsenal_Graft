package com.arsenalgraft.client.renderer;

import com.arsenalgraft.entity.WildAnomalyEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * 野外非人形改造异兽渲染器：承接实体朝向、受击闪红、死亡倒地并将立体多关节建模委托给
 * {@link WildAnomalySculptedRenderer}。
 */
public final class WildAnomalyEntityRenderer extends EntityRenderer<WildAnomalyEntity> {
    private static final ResourceLocation FALLBACK_TEXTURE =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "textures/rift_core/monuments/mech_cast_iron.png");

    public WildAnomalyEntityRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.65F;
    }

    @Override
    public void render(WildAnomalyEntity entity, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight) {
        float age = entity.tickCount + partialTick;
        float bodyYaw = Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot);
        float headYaw = Mth.wrapDegrees(Mth.rotLerp(partialTick, entity.yHeadRotO, entity.yHeadRot) - bodyYaw);
        float headPitch = Mth.lerp(partialTick, entity.xRotO, entity.getXRot());
        float limbSwing = entity.walkAnimation.position(partialTick);
        float limbSwingAmount = entity.walkAnimation.speed(partialTick);
        float hurtFlash = entity.hurtTime > 0 ? Mth.clamp((entity.hurtTime - partialTick) / 10.0F, 0.0F, 1.0F) : 0.0F;

        this.shadowRadius = switch (entity.anomalySpec()) {
            case SCRAP_STRIDER -> 0.72F;
            case OSSUARY_STALKER -> 0.62F;
            case ASTROLABE_SENTINEL -> 0.48F;
            case PYROCLAST_CRAB -> 0.85F;
            case PHASE_RAY -> 0.65F;
        };

        poseStack.pushPose();
        // 统一本地坐标系：+Z 为实体正前方，+Y 向上，-X 为右侧，+X 为左侧，Y=0 严格贴地。
        poseStack.mulPose(Axis.YP.rotationDegrees(-bodyYaw));
        if (entity.isCounterElite()) {
            poseStack.scale(1.18F, 1.18F, 1.18F);
        }
        if (entity.deathTime > 0) {
            float deathProgress = Mth.clamp((entity.deathTime + partialTick - 1.0F) / 20.0F, 0.0F, 1.0F);
            poseStack.mulPose(Axis.ZP.rotationDegrees(Mth.sqrt(deathProgress) * 90.0F));
        }

        WildAnomalySculptedRenderer.render(entity, poseStack, bufferSource, packedLight,
                partialTick, age, limbSwing, limbSwingAmount, -headYaw, headPitch, hurtFlash);
        poseStack.popPose();

        super.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(WildAnomalyEntity entity) {
        return FALLBACK_TEXTURE;
    }
}
