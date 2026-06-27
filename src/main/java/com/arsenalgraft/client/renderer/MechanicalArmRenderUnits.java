package com.arsenalgraft.client.renderer;

final class MechanicalArmRenderUnits {
    private MechanicalArmRenderUnits() {}

    static float px(float pixels) {
        return pixels / 16.0f * MechanicalArmRenderConfig.armScale();
    }
}
