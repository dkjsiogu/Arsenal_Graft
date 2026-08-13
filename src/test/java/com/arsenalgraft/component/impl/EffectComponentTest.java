package com.arsenalgraft.component.impl;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EffectComponentTest {

    private static final ResourceLocation SPEED = ResourceLocation.fromNamespaceAndPath("minecraft", "speed");

    @Test
    void managedEffectCanBeRemovedWhenItMatchesComponentShape() {
        EffectComponent.EffectEntry entry = new EffectComponent.EffectEntry(SPEED, 1, true, false);

        assertTrue(EffectComponent.shouldRemoveManagedEffect(400, 1, true, false, entry));
    }

    @Test
    void longerExternalEffectIsPreservedOnUninstall() {
        EffectComponent.EffectEntry entry = new EffectComponent.EffectEntry(SPEED, 1, true, false);

        assertFalse(EffectComponent.shouldRemoveManagedEffect(1200, 1, true, false, entry));
    }

    @Test
    void mismatchedExternalEffectIsPreservedOnUninstall() {
        EffectComponent.EffectEntry entry = new EffectComponent.EffectEntry(SPEED, 1, true, false);

        assertFalse(EffectComponent.shouldRemoveManagedEffect(400, 2, true, false, entry));
        assertFalse(EffectComponent.shouldRemoveManagedEffect(400, 1, false, false, entry));
        assertFalse(EffectComponent.shouldRemoveManagedEffect(400, 1, true, true, entry));
    }
}
