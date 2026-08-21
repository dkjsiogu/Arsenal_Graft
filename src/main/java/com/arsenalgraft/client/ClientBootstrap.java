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
    }

    private static void clientSetup(FMLClientSetupEvent event) {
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
