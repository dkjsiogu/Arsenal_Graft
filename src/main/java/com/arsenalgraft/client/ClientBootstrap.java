package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;

public final class ClientBootstrap {
    private ClientBootstrap() {
    }

    public static void register(IEventBus modEventBus) {
        modEventBus.addListener(ClientBootstrap::clientSetup);
        modEventBus.addListener(ClientBootstrap::registerClientReloadListeners);
        ClientRegistrar.register(modEventBus);
        modEventBus.addListener(ArsenalKeyBindings::registerKeyMappings);
    }

    private static void registerClientReloadListeners(RegisterClientReloadListenersEvent event) {
        // 客户端也加载同一份协同规则 JSON,供工坊/概览的"已激活协同"展示。
        event.registerReloadListener(new com.arsenalgraft.synergy.SynergyDataLoader());
    }

    private static void clientSetup(FMLClientSetupEvent event) {
        ArsenalGraft.LOGGER.info("Arsenal Graft client setup complete");
    }
}
