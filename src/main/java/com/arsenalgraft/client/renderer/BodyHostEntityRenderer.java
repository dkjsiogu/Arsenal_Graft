package com.arsenalgraft.client.renderer;

import com.arsenalgraft.body.BodyHostType;
import com.arsenalgraft.entity.BodyHostEntity;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;

/** 使用经典玩家模型和独立贴图渲染三种宿体。 */
public class BodyHostEntityRenderer extends MobRenderer<BodyHostEntity, PlayerModel<BodyHostEntity>> {
    private static final ResourceLocation MAGIC_GOLEM_TEXTURE =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "textures/entity/magic_golem.png");
    private static final ResourceLocation MECHANICAL_AUTOMATON_TEXTURE =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "textures/entity/mechanical_automaton.png");
    private static final ResourceLocation FLESH_GOLEM_TEXTURE =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "textures/entity/flesh_golem.png");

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
}
