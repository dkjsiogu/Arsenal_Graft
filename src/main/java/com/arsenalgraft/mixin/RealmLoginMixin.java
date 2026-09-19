package com.arsenalgraft.mixin;

import com.arsenalgraft.realm.RealmRuntime;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 在原版读取登录维度时恢复目标，防止休眠世界被当作不存在。 */
@Mixin(PlayerList.class)
public abstract class RealmLoginMixin {
    @WrapOperation(method = "placeNewPlayer", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/server/MinecraftServer;getLevel(Lnet/minecraft/resources/ResourceKey;)Lnet/minecraft/server/level/ServerLevel;"))
    private ServerLevel arsenalgraft$restoreLogin(MinecraftServer server, ResourceKey<Level> key, Operation<ServerLevel> original) {
        ServerLevel level = original.call(server, key);
        return level == null ? RealmRuntime.restoreDestination(server, key) : level;
    }
}
