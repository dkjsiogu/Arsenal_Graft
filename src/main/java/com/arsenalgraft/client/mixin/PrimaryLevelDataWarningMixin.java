package com.arsenalgraft.client.mixin;

import com.mojang.serialization.Lifecycle;
import net.minecraft.world.level.storage.PrimaryLevelData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 打开已有世界时不再为「实验性设置」弹备份提示：判定与建世界同源，只看实验性，弃用/自定义旧世界的原提示保留。 */
@Mixin(value = PrimaryLevelData.class, priority = 100)
public abstract class PrimaryLevelDataWarningMixin {

    /** 默认静默；加 -Darsenalgraft.experimentalWarnings=true 可恢复 NeoForge 的备份提示。 */
    @Inject(method = "hasConfirmedExperimentalWarning", at = @At("HEAD"), cancellable = true, require = 0)
    private void arsenalgraft$treatExperimentalAsConfirmed(CallbackInfoReturnable<Boolean> callback) {
        if (Boolean.getBoolean("arsenalgraft.experimentalWarnings")) {
            return;
        }
        PrimaryLevelData self = (PrimaryLevelData) (Object) this;
        if (self.worldGenSettingsLifecycle() == Lifecycle.experimental()) {
            callback.setReturnValue(true);
        }
    }
}
