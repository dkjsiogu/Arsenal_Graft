package com.arsenalgraft.chrono;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * 时间缓滞领域的服务端 tick 驱动。
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class AetherPhaseTimeFieldEvents {

    private AetherPhaseTimeFieldEvents() {}

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        for (ServerLevel level : event.getServer().getAllLevels()) {
            AetherPhaseTimeFieldRuntime.tickAll(level);
        }
    }
}
