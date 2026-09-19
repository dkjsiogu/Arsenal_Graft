package com.arsenalgraft.realm;

import com.arsenalgraft.ArsenalGraft;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** 休眠检查只遍历当前活动世界；停服由原版完整保存并关闭仍在运行的世界。 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class RealmEvents {
    private RealmEvents() {}

    @SubscribeEvent public static void tick(ServerTickEvent.Post event) { RealmRuntime.get(event.getServer()).tick(); }
    @SubscribeEvent public static void stopping(ServerStoppingEvent event) { RealmRuntime.get(event.getServer()).stopping(); }
    @SubscribeEvent public static void stopped(ServerStoppedEvent event) { RealmRuntime.stopped(event.getServer()); }
}
