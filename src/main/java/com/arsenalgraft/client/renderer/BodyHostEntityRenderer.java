package com.arsenalgraft.client.renderer;

import com.arsenalgraft.body.BodyHostType;
import com.arsenalgraft.entity.BodyHostEntity;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;

/** Humanoid renderer for the first real non-player body host shells. */
public class BodyHostEntityRenderer extends MobRenderer<BodyHostEntity, HumanoidModel<BodyHostEntity>> {
    private static final ResourceLocation MAGIC_GOLEM_TEXTURE =
            ResourceLocation.fromNamespaceAndPath("minecraft", "textures/entity/illager/evoker.png");
    private static final ResourceLocation MECHANICAL_AUTOMATON_TEXTURE =
            ResourceLocation.fromNamespaceAndPath("minecraft", "textures/entity/zombie/drowned.png");
    private static final ResourceLocation FLESH_GOLEM_TEXTURE =
            ResourceLocation.fromNamespaceAndPath("minecraft", "textures/entity/zombie/zombie.png");

    public BodyHostEntityRenderer(EntityRendererProvider.Context context) {
        super(context, new HumanoidModel<>(context.bakeLayer(ModelLayers.ZOMBIE)), 0.5F);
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
