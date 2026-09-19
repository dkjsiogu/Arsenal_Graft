package com.arsenalgraft.mixin;

import com.arsenalgraft.realm.RealmRuntime;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 先唤醒真实床位所在世界，再让原版核对床和落脚位置。 */
@Mixin(ServerPlayer.class)
public abstract class RealmRespawnMixin {
    @WrapOperation(method = "findRespawnPositionAndUseSpawnBlock", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/server/MinecraftServer;getLevel(Lnet/minecraft/resources/ResourceKey;)Lnet/minecraft/server/level/ServerLevel;"))
    private ServerLevel arsenalgraft$restoreRespawn(MinecraftServer server, ResourceKey<Level> key, Operation<ServerLevel> original) {
        ServerLevel level = original.call(server, key);
        if (level == null) {
            level = RealmRuntime.restoreDestination(server, key);
            if (level != null) com.arsenalgraft.realm.RealmPortalBridge.syncPlayer((ServerPlayer) (Object) this);
        }
        return level;
    }
}
