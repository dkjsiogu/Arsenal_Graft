package com.arsenalgraft.client.renderer;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.block.ArsenalBlocks;
import com.arsenalgraft.client.rift.RiftCoreShaders;
import com.arsenalgraft.client.rift.RiftMechanicalAltarRenderer;
import com.arsenalgraft.entity.ArsenalEntityTypes;
import com.arsenalgraft.entity.BodyHostEntitySpec;
import com.arsenalgraft.entity.WildAnomalySpec;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;

/**
 * 客户端渲染器注册
 */
@SuppressWarnings("removal")
@EventBusSubscriber(modid = ArsenalGraft.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public class ArsenalRendererRegistry {
    @SubscribeEvent
    public static void onRegisterShaders(RegisterShadersEvent event) {
        RiftCoreShaders.onRegisterShaders(event);
    }

    @SubscribeEvent
    public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ArsenalEntityTypes.GUIDED_MISSILE.get(), GuidedMissileRenderer::new);
        event.registerEntityRenderer(ArsenalEntityTypes.ARCANE_SPELL.get(), ArcaneSpellRenderer::new);
        event.registerEntityRenderer(ArsenalEntityTypes.ARCANE_INCARNATION.get(), ArcaneIncarnationRenderer::new);
        event.registerEntityRenderer(ArsenalEntityTypes.REALM_GATE.get(), RealmGateRenderer::new);
        for (BodyHostEntitySpec spec : BodyHostEntitySpec.values()) {
            event.registerEntityRenderer(ArsenalEntityTypes.type(spec).get(), BodyHostEntityRenderer::new);
        }
        for (WildAnomalySpec spec : WildAnomalySpec.values()) {
            event.registerEntityRenderer(ArsenalEntityTypes.anomalyType(spec).get(), WildAnomalyEntityRenderer::new);
        }
        event.registerBlockEntityRenderer(ArsenalBlocks.RIFT_MECHANICAL_ALTAR_ENTITY.get(),
                RiftMechanicalAltarRenderer::new);
        event.registerBlockEntityRenderer(ArsenalBlocks.CLINICAL_SURGICAL_TABLE_ENTITY.get(),
                LedgerCrystalClusterRenderer::new);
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
                playerRenderer.addLayer(new RangedWeaponLayer(playerRenderer));
                playerRenderer.addLayer(new VoidAspectLayer(playerRenderer));
                playerRenderer.addLayer(new ArcaneWingsLayer(playerRenderer));
                playerRenderer.addLayer(new BodySilhouetteLayer(playerRenderer));
                playerRenderer.addLayer(new BodySignalVfxLayer(playerRenderer));
                playerRenderer.addLayer(new ManaShieldLayer(playerRenderer));
                ArsenalGraft.LOGGER.info("已为玩家模型 {} 添加机械臂/光翼/虚空法术/魔力护盾渲染层", skin);
            }
        }
    }
}
