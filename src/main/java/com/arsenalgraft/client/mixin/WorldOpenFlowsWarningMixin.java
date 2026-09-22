package com.arsenalgraft.client.mixin;

import com.mojang.serialization.Lifecycle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldOpenFlows;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 建世界时不再为「实验性设置」弹确认框：只要装了带自有维度的模组，每个新世界都会被判为实验性，这里直接继续。 */
@Mixin(value = WorldOpenFlows.class, priority = 100)
public abstract class WorldOpenFlowsWarningMixin {

    /** 默认静默；加 -Darsenalgraft.experimentalWarnings=true 可恢复原版/NeoForge 的提示。 */
    @Unique
    private static boolean arsenalgraft$quietWarnings() {
        return !Boolean.getBoolean("arsenalgraft.experimentalWarnings");
    }

    @Inject(method = "confirmWorldCreation", at = @At("HEAD"), cancellable = true, require = 0)
    private static void arsenalgraft$skipExperimentalConfirm(Minecraft minecraft, CreateWorldScreen screen,
                                                             Lifecycle lifecycle, Runnable loadWorld,
                                                             boolean skipWarnings, CallbackInfo callback) {
        if (lifecycle == Lifecycle.experimental() && arsenalgraft$quietWarnings()) {
            loadWorld.run();
            callback.cancel();
        }
    }
}
