package com.arsenalgraft.client;

import com.google.gson.JsonParser;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

/** 隔离验收复用 duel 的正常 ServerPlayer 登录与构筑装载，不引入发行时依赖。 */
final class ValidationDuelFixture {
    private ValidationDuelFixture() {
    }

    static ServerPlayer spawn(ServerPlayer observer, String name, String loadoutJson) {
        try {
            Class<?> factoryType = Class.forName("com.arsenalgraft.duel.bot.BotFactory");
            Object factory = factoryType.getField("INSTANCE").get(null);
            ServerPlayer bot = (ServerPlayer) factoryType.getMethod("spawn", MinecraftServer.class, String.class)
                    .invoke(factory, observer.server, name);
            apply(bot, loadoutJson);
            bot.setGameMode(GameType.SURVIVAL);
            return bot;
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("验收需要已加载的 duel fixture", error);
        }
    }

    static void apply(ServerPlayer player, String loadoutJson) {
        try {
            Class<?> loadoutType = Class.forName("com.arsenalgraft.duel.bot.Loadout");
            Object loadout = loadoutType.getMethod("parse", com.google.gson.JsonObject.class)
                    .invoke(null, JsonParser.parseString(loadoutJson).getAsJsonObject());
            Class.forName("com.arsenalgraft.duel.bot.LoadoutApplier")
                    .getMethod("apply", ServerPlayer.class, loadoutType).invoke(null, player, loadout);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("duel 构筑装载失败", error);
        }
    }
}
