package com.arsenalgraft.client.renderer;

import com.arsenalgraft.entity.ArcaneIncarnationEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** 法身使用归属玩家的真实皮肤、步行动画与独立施法姿态，不复制玩家装备。 */
public final class ArcaneIncarnationRenderer extends EntityRenderer<ArcaneIncarnationEntity> {
    private final PlayerModel<ArcaneIncarnationEntity> normal, slim;

    public ArcaneIncarnationRenderer(EntityRendererProvider.Context context) {
        super(context);
        normal = new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false);
        slim = new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER_SLIM), true);
    }

    private PlayerSkin skin(ArcaneIncarnationEntity entity) {
        var connection = Minecraft.getInstance().getConnection();
        var info = connection == null ? null : connection.getPlayerInfo(entity.ownerId());
        return info == null ? DefaultPlayerSkin.get(entity.ownerId()) : info.getSkin();
    }

    @Override public ResourceLocation getTextureLocation(ArcaneIncarnationEntity entity) { return skin(entity).texture(); }

    @Override public void render(ArcaneIncarnationEntity entity, float yaw, float partialTick, PoseStack pose,
                                 MultiBufferSource buffer, int light) {
        var skin = skin(entity);
        var model = skin.model() == PlayerSkin.Model.SLIM ? slim : normal;
        float age = entity.tickCount + partialTick;
        float body = Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot);
        model.young = false; model.riding = false; model.crouching = false; model.attackTime = 0;
        model.prepareMobModel(entity, entity.walkAnimation.position(partialTick), entity.walkAnimation.speed(partialTick), partialTick);
        model.setupAnim(entity, entity.walkAnimation.position(partialTick), entity.walkAnimation.speed(partialTick), age,
                Mth.rotLerp(partialTick, entity.yHeadRotO, entity.yHeadRot) - body, entity.getViewXRot(partialTick));
        if (entity.castingTicks() > 0) {
            model.rightArm.xRot = -1.45f; model.leftArm.xRot = -1.3f;
            model.rightArm.zRot = 0.16f; model.leftArm.zRot = -0.22f;
            model.rightSleeve.copyFrom(model.rightArm); model.leftSleeve.copyFrom(model.leftArm);
        }
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(180 - body));
        pose.scale(-1, -1, 1); pose.translate(0, -1.501, 0);
        int tint = entity.hurtTime > 0 ? 0xB0FFE1C2 : 0xAABFABF2;
        model.renderToBuffer(pose, buffer.getBuffer(RenderType.entityTranslucent(skin.texture())),
                0xF000F0, OverlayTexture.NO_OVERLAY, tint);
        pose.popPose();
        ArcaneGlyphRenderer.ring(pose, buffer, 0.55f, 0.05f, age * 0.025f, 0.7f, ArcaneGlyphRenderer.GOLD, true);
        ArcaneGlyphRenderer.ring(pose, buffer, 0.28f, 2.03f, -age * 0.04f, 0.55f, ArcaneGlyphRenderer.VIOLET, true);
        super.render(entity, yaw, partialTick, pose, buffer, light);
    }
}
