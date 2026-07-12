package com.arsenalgraft.client.renderer;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
public final class MechanicalArmRenderCaches {
    private MechanicalArmRenderCaches() {}

    public static void clearAfterModelReload() {
        MechanicalArmWeaponShape.clearCache();
        MechanicalArmPartLibrary.clearCache();
        MechanicalArmEndEffector.clearCache();
    }
}
