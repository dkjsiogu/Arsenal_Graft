package com.arsenalgraft.client.renderer;

import com.arsenalgraft.ArsenalGraft;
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

    /**
     * 添加渲染层到玩家渲染器
     */
    @SubscribeEvent
    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        // 为默认玩家模型添加机械臂渲染层
        for (var skin : event.getSkins()) {
            var renderer = event.getSkin(skin);
            if (renderer instanceof PlayerRenderer playerRenderer) {
                playerRenderer.addLayer(new MechanicalArmLayer(playerRenderer));
                playerRenderer.addLayer(new VoidAspectLayer(playerRenderer));
                ArsenalGraft.LOGGER.info("已为玩家模型 {} 添加机械臂渲染层", skin);
            }
        }
    }
}
