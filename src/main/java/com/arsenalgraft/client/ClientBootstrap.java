package com.arsenalgraft.client;

import com.arsenalgraft.ArsenalGraft;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

public final class ClientBootstrap {
    private ClientBootstrap() {
    }

    public static void register(IEventBus modEventBus) {
        modEventBus.addListener(ClientBootstrap::clientSetup);
        ClientRegistrar.register(modEventBus);
        modEventBus.addListener(ArsenalKeyBindings::registerKeyMappings);
    }

    private static void clientSetup(FMLClientSetupEvent event) {
        ArsenalGraft.LOGGER.info("Arsenal Graft client setup complete");
    }
}
