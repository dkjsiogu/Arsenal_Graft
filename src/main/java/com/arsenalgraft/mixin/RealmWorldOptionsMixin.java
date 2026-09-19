package com.arsenalgraft.mixin;

import com.arsenalgraft.realm.RealmServerLevel;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.dimension.end.EndDragonFight;
import net.minecraft.world.level.storage.PrimaryLevelData;
import net.minecraft.world.level.storage.WorldData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 原版结构检查在构造器直接读服务器选项；幻化世界改读自己的冻结选项。 */
@Mixin(ServerLevel.class)
public abstract class RealmWorldOptionsMixin {
    @WrapOperation(method = "<init>", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/level/storage/WorldData;worldGenOptions()Lnet/minecraft/world/level/levelgen/WorldOptions;"))
    private WorldOptions arsenalgraft$worldOptions(WorldData data, Operation<WorldOptions> original) {
        return (Object) this instanceof RealmServerLevel realm ? realm.worldOptions() : original.call(data);
    }

    @WrapOperation(method = "saveLevelData", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/level/storage/WorldData;setEndDragonFightData(Lnet/minecraft/world/level/dimension/end/EndDragonFight$Data;)V"))
    private void arsenalgraft$saveDragon(WorldData world, EndDragonFight.Data fight, Operation<Void> original) {
        if ((Object) this instanceof RealmServerLevel realm) ((PrimaryLevelData) realm.getLevelData()).setEndDragonFightData(fight);
        else original.call(world, fight);
    }
}
