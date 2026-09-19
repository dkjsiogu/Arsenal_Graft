package com.arsenalgraft.mixin;

import com.arsenalgraft.realm.RealmRecord;
import com.arsenalgraft.realm.RealmRuntime;
import com.arsenalgraft.realm.RealmServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EndPortalBlock;
import net.minecraft.world.level.block.NetherPortalBlock;
import net.minecraft.world.level.portal.DimensionTransition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 幻化下界与末地的原版出口使用原出发地，不会误入原生同名维度。 */
@Mixin({EndPortalBlock.class, NetherPortalBlock.class})
public abstract class RealmNativePortalMixin {
    @Inject(method = "getPortalDestination", at = @At("HEAD"), cancellable = true)
    private void arsenalgraft$returnToOrigin(ServerLevel level, Entity entity, BlockPos pos,
                                             CallbackInfoReturnable<DimensionTransition> result) {
        if (!(level instanceof RealmServerLevel realm) || realm.realm().kind() != RealmRecord.Kind.MANIFESTATION) return;
        var source = realm.realm().source();
        if ((Object) this instanceof EndPortalBlock && source.equals(Level.END.location())
                || (Object) this instanceof NetherPortalBlock && source.equals(Level.NETHER.location())) {
            RealmRuntime.get(level.getServer()).returns().fromPortal(entity);
            result.setReturnValue(null);
        }
    }
}
