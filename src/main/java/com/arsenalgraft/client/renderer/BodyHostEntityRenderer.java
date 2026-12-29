package com.arsenalgraft.client.renderer;

import com.arsenalgraft.body.BodyHostType;
import com.arsenalgraft.client.rift.RiftVfxRenderTypes;
import com.arsenalgraft.entity.BodyHostEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** 使用经典玩家模型和独立贴图渲染三种宿体。 */
public class BodyHostEntityRenderer extends MobRenderer<BodyHostEntity, PlayerModel<BodyHostEntity>> {
    private static final ResourceLocation MAGIC_GOLEM_TEXTURE =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "textures/entity/magic_golem.png");
    private static final ResourceLocation MECHANICAL_AUTOMATON_TEXTURE =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "textures/entity/mechanical_automaton.png");
    private static final ResourceLocation FLESH_GOLEM_TEXTURE =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "textures/entity/flesh_golem.png");
    private static final ResourceLocation ROGUE_HOST_HALO_TEXTURE =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "textures/vfx/steam_shock_ring.png");

    public BodyHostEntityRenderer(EntityRendererProvider.Context context) {
        super(context, new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false), 0.5F);
    }

    @Override
    public ResourceLocation getTextureLocation(BodyHostEntity entity) {
        BodyHostType type = entity.bodyHostSpec().hostType();
        return switch (type) {
            case MAGIC_GOLEM -> MAGIC_GOLEM_TEXTURE;
            case MECHANICAL_AUTOMATON -> MECHANICAL_AUTOMATON_TEXTURE;
            case FLESH_GOLEM -> FLESH_GOLEM_TEXTURE;
            case PLAYER_BODY -> FLESH_GOLEM_TEXTURE;
        };
    }

    @Override
    public void render(BodyHostEntity entity, float yaw, float partialTick, PoseStack pose,
                       MultiBufferSource buffers, int packedLight) {
        super.render(entity, yaw, partialTick, pose, buffers, packedLight);
        if (!entity.isRogueWild()) return;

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
        // 环绕头冠偏下与肩宽外圈（避开上方名牌，纯白灰度环染色确保琥珀/猩红/星紫高度纯正）
        pose.pushPose();
        pose.translate(0.0D, entity.getBbHeight() + 0.06F, 0.0D);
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
