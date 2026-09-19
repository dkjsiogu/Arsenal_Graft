package com.arsenalgraft.mixin;

import com.arsenalgraft.realm.RealmServerLevel;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.dimension.end.DragonRespawnAnimation;
import net.minecraft.world.level.dimension.end.EndDragonFight;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/** 私人末地保留复活中的龙战；读档后缺失水晶时停止复活，世界仍可正常运行。 */
@Mixin(EndDragonFight.class)
public abstract class RealmDragonFightMixin {
    @Shadow @Final private ServerLevel level;
    @Shadow private DragonRespawnAnimation respawnStage;
    @Shadow private List<EndCrystal> respawnCrystals;
    @Shadow private BlockPos portalLocation;
    @Shadow private int respawnTime;
    @Shadow public abstract void resetSpikeCrystals();
    @Shadow private void spawnExitPortal(boolean active) { throw new AssertionError(); }

    @Inject(method = "saveData", at = @At("RETURN"), cancellable = true)
    private void arsenalgraft$saveRespawn(CallbackInfoReturnable<EndDragonFight.Data> result) {
        if (!(level instanceof RealmServerLevel)) return;
        var saved = result.getReturnValue();
        result.setReturnValue(new EndDragonFight.Data(saved.needsStateScanning(), saved.dragonKilled(), saved.previouslyKilled(),
                respawnStage != null, saved.dragonUUID(), saved.exitPortalLocation(), saved.gateways()));
    }

    @Inject(method = "isArenaLoaded", at = @At("RETURN"), cancellable = true)
    private void arsenalgraft$waitForCrystalEntities(CallbackInfoReturnable<Boolean> result) {
        if (!(level instanceof RealmServerLevel) || !result.getReturnValue() || respawnStage == null
                || respawnCrystals != null || portalLocation == null) return;
        boolean loaded = ChunkPos.rangeClosed(new ChunkPos(portalLocation.offset(-4, 0, -4)),
                new ChunkPos(portalLocation.offset(4, 0, 4))).allMatch(pos -> level.areEntitiesLoaded(pos.toLong()));
        if (!loaded) result.setReturnValue(false);
    }

    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/level/dimension/end/DragonRespawnAnimation;tick(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/dimension/end/EndDragonFight;Ljava/util/List;ILnet/minecraft/core/BlockPos;)V"))
    private void arsenalgraft$restoredRespawn(DragonRespawnAnimation animation, ServerLevel world, EndDragonFight fight,
                                             List<EndCrystal> crystals, int time, BlockPos portal, Operation<Void> original) {
        if (!(world instanceof RealmServerLevel) || animation != null && crystals != null) {
            original.call(animation, world, fight, crystals, time, portal);
        } else if (animation == null) {
            respawnTime = 0;
            resetSpikeCrystals();
            spawnExitPortal(true);
        }
    }

    @WrapOperation(method = "onCrystalDestroyed", at = @At(value = "INVOKE", target =
            "Ljava/util/List;contains(Ljava/lang/Object;)Z"))
    private boolean arsenalgraft$restoringCrystal(List<EndCrystal> crystals, Object candidate, Operation<Boolean> original) {
        if (!(level instanceof RealmServerLevel) || crystals != null) return original.call(crystals, candidate);
        if (portalLocation == null || !(candidate instanceof EndCrystal crystal)) return false;
        for (Direction direction : Direction.Plane.HORIZONTAL)
            if (new AABB(portalLocation.above().relative(direction, 2)).intersects(crystal.getBoundingBox())) return true;
        return false;
    }
}
