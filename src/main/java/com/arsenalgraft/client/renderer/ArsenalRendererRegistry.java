package com.arsenalgraft.client.renderer;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.block.ArsenalBlocks;
import com.arsenalgraft.client.rift.RiftMechanicalAltarRenderer;
import com.arsenalgraft.client.rift.RiftVesselRenderer;
import com.arsenalgraft.entity.ArsenalEntityTypes;
import com.arsenalgraft.entity.BodyHostEntitySpec;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/**
 * 客户端渲染器注册
 */
@SuppressWarnings("removal")
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public class ArsenalRendererRegistry {
    @SubscribeEvent
    public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        for (BodyHostEntitySpec spec : BodyHostEntitySpec.values()) {
            event.registerEntityRenderer(ArsenalEntityTypes.type(spec).get(), BodyHostEntityRenderer::new);
        }
        event.registerBlockEntityRenderer(ArsenalBlocks.RIFT_MECHANICAL_ALTAR_ENTITY.get(),
                RiftMechanicalAltarRenderer::new);
        event.registerBlockEntityRenderer(ArsenalBlocks.RIFT_VESSEL_ENTITY.get(),
                RiftVesselRenderer::new);
    }

    /**
     * 添加渲染层到玩家渲染器
     */
    @SubscribeEvent
    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        FirstPersonMechanicalArmRenderer.reload(event.getContext());
        // 为默认玩家模型添加机械臂渲染层
        for (var skin : event.getSkins()) {
            var renderer = event.getSkin(skin);
            if (renderer instanceof PlayerRenderer playerRenderer) {
                playerRenderer.addLayer(new MechanicalArmLayer(playerRenderer));
                playerRenderer.addLayer(new VoidAspectLayer(playerRenderer));
                playerRenderer.addLayer(new BodySignalVfxLayer(playerRenderer));
                ArsenalGraft.LOGGER.info("已为玩家模型 {} 添加机械臂渲染层", skin);
                playerRenderer.addLayer(new ManaShieldLayer(playerRenderer));
                ArsenalGraft.LOGGER.info("已为玩家模型 {} 添加机械臂/虚空法术/魔力护盾渲染层", skin);
            }
        }
    }
}
