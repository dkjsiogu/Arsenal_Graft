package com.arsenalgraft.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(LivingEntity.class)
public interface LivingEntityAccessor {
    @Accessor("attackStrengthTicker")
    int arsenalgraft$getAttackStrengthTicker();

    @Accessor("attackStrengthTicker")
    void arsenalgraft$setAttackStrengthTicker(int value);

    @Accessor("lastHurt")
    float arsenalgraft$getLastHurt();

    @Accessor("lastHurt")
    void arsenalgraft$setLastHurt(float value);

    @Invoker("detectEquipmentUpdates")
    void arsenalgraft$detectEquipmentUpdates();
}
