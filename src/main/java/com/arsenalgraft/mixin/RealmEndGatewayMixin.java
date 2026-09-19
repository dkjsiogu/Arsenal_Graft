package com.arsenalgraft.mixin;

import com.arsenalgraft.realm.RealmRecord;
import com.arsenalgraft.realm.RealmServerLevel;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.TheEndGatewayBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 外岛折跃沿当前私人末地生成出口，保持实际世界身份不变。 */
@Mixin(TheEndGatewayBlockEntity.class)
public abstract class RealmEndGatewayMixin {
    @WrapOperation(method = "getPortalPosition", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/server/level/ServerLevel;dimension()Lnet/minecraft/resources/ResourceKey;"))
    private ResourceKey<Level> arsenalgraft$endSource(ServerLevel level, Operation<ResourceKey<Level>> original) {
        return level instanceof RealmServerLevel realm && realm.realm().kind() == RealmRecord.Kind.MANIFESTATION
                && realm.realm().source().equals(Level.END.location()) ? Level.END : original.call(level);
    }
}
