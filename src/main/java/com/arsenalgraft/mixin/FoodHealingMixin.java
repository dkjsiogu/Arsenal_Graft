package com.arsenalgraft.mixin;

import com.arsenalgraft.combat.CombatSurvivalScaling;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 只调整食物原生回血调用，饱食、饱和与自然恢复开关仍由原版控制。 */
@Mixin(FoodData.class)
public abstract class FoodHealingMixin {
    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;heal(F)V"), require = 2)
    private void arsenalgraft$scaleFoodHealing(Player player, float amount, Operation<Void> original) {
        original.call(player, CombatSurvivalScaling.foodHealing(player.getMaxHealth(), amount));
    }
}
