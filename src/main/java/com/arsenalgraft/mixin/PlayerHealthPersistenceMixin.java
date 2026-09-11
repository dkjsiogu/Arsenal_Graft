package com.arsenalgraft.mixin;

import com.arsenalgraft.combat.CombatSurvivalScaling;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 原版先按已保存属性钳制生命；先还原比例，再让装备和改造依原有流程恢复上限。 */
@Mixin(LivingEntity.class)
public abstract class PlayerHealthPersistenceMixin {
    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void arsenalgraft$saveHealthFraction(CompoundTag tag, CallbackInfo ci) {
        if ((Object) this instanceof Player player && !player.level().isClientSide)
            CombatSurvivalScaling.saveHealthFraction(tag, player.getHealth(), player.getMaxHealth());
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void arsenalgraft$loadHealthFraction(CompoundTag tag, CallbackInfo ci) {
        if ((Object) this instanceof Player player && !player.level().isClientSide)
            player.setHealth(CombatSurvivalScaling.loadHealthFraction(tag, player.getMaxHealth(), player.getHealth()));
    }
}
