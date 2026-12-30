package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.client.model.MountainItemRenderer;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

public final class ClientBootstrap {
    private ClientBootstrap() {
    }

    private static final MountainItemRenderer MOUNTAIN_RENDERER = new MountainItemRenderer();

    public static void register(IEventBus modEventBus) {
        modEventBus.addListener(ClientBootstrap::clientSetup);
        modEventBus.addListener(ClientBootstrap::registerClientReloadListeners);
        ClientRegistrar.register(modEventBus);
        modEventBus.addListener(ArsenalKeyBindings::registerKeyMappings);
        modEventBus.addListener(ClientBootstrap::registerItemRenderers);
    }

    private static void registerClientReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(new com.arsenalgraft.synergy.SynergyDataLoader());
        event.registerReloadListener(new net.minecraft.server.packs.resources.ResourceManagerReloadListener() {
            @Override
            public void onResourceManagerReload(net.minecraft.server.packs.resources.ResourceManager resourceManager) {
                // 语言文件重载(含玩家在设置里切换语言)后重建本地化显示,不必等重连。
                ClientModificationCatalog.invalidateLocalization();
                // HUD 贴图存在性缓存也要跟着资源包一起失效，否则换包后仍按旧图绘制。
                com.arsenalgraft.client.hud.HudSkin.invalidate();
            }
        });
    }

    private static void clientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            com.arsenalgraft.integration.spell.IronsManaBarCompat.relocateForVitalsHud();
            com.arsenalgraft.api.TemplateMetadataLookup.registerClientFallback(
                    id -> {
                        var summary = ClientModificationCatalog.get(id);
                        return summary == null ? java.util.Set.of() : java.util.Set.copyOf(summary.tags());
                    },
                    id -> {
                        var summary = ClientModificationCatalog.get(id);
                        return summary == null ? null : summary.bodyProfile().route();
                    });
        });
        ArsenalGraft.LOGGER.info("Arsenal Graft client setup complete");
    }

    private static void registerItemRenderers(RegisterClientExtensionsEvent event) {
        event.registerItem(new IClientItemExtensions() {
            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                return MOUNTAIN_RENDERER;
            }
        }, ArsenalGraft.COMPRESSED_STRUCTURE.get());
    }
}
