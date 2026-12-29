package com.arsenalgraft.mixin;

import net.minecraft.world.entity.projectile.Projectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 转交一支原箭时恢复原版的离手保护，避免转身后立刻击中持箭者。 */
@Mixin(Projectile.class)
public interface ProjectileAccessor {
    @Accessor("leftOwner")
    void arsenalgraft$setLeftOwner(boolean left);
}
