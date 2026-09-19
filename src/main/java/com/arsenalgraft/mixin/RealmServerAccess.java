package com.arsenalgraft.mixin;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 动态世界共用当前存档的路径管理器，各自拥有区块与实体存储。 */
@Mixin(MinecraftServer.class)
public interface RealmServerAccess {
    @Accessor("storageSource")
    LevelStorageSource.LevelStorageAccess arsenalgraft$storageSource();
}
