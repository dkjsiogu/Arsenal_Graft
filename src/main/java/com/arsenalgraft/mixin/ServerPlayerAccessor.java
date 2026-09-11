package com.arsenalgraft.mixin;

import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 断线身体延续既有战斗，不能重新获得出生保护。 */
@Mixin(ServerPlayer.class)
public interface ServerPlayerAccessor {
    @Accessor("spawnInvulnerableTime")
    void arsenalgraft$setSpawnInvulnerableTime(int ticks);
}
