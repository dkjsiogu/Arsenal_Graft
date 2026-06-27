package com.arsenalgraft.component;

import com.arsenalgraft.component.impl.MagicTargetingComponent;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MagicTargetingComponentTest {

    @Test
    void holdRequestsRespectScanIntervalButAlwaysSendFirstPress() {
        MagicTargetingComponent component = new MagicTargetingComponent()
                .setScanInterval(4);

        assertTrue(component.shouldSendClientRequest(true, true, 20, 19));
        assertFalse(component.shouldSendClientRequest(true, false, 21, 20));
        assertFalse(component.shouldSendClientRequest(true, false, 23, 20));
        assertTrue(component.shouldSendClientRequest(true, false, 24, 20));
        assertFalse(component.shouldSendClientRequest(false, false, 25, 20));
    }

    @Test
    void nbtRoundTripClampsAndKeepsMode() {
        MagicTargetingComponent original = new MagicTargetingComponent()
                .setMaxTargetDistance(999)
                .setScanInterval(0)
                .setTargetMode(MagicTargetingComponent.TargetMode.LOCK)
                .setTargetPlayers(true)
                .setTargetNeutralMobs(true)
                .setAutoFaceTarget(false);
        CompoundTag tag = original.serializeNBT(null);

        MagicTargetingComponent restored = new MagicTargetingComponent();
        restored.deserializeNBT(null, tag);

        assertEquals(48, restored.getMaxTargetDistance());
        assertEquals(1, restored.getScanInterval());
        assertEquals(MagicTargetingComponent.TargetMode.LOCK, restored.getTargetMode());
        assertTrue(restored.canTargetPlayers());
        assertTrue(restored.canTargetNeutralMobs());
        assertFalse(restored.shouldAutoFaceTarget());
    }

    @Test
    void copyPreservesTargetingConfiguration() {
        MagicTargetingComponent original = new MagicTargetingComponent()
                .setEnabled(false)
                .setMaxTargetDistance(16)
                .setScanInterval(3)
                .setTargetMode(MagicTargetingComponent.TargetMode.LOCK)
                .setTargetPlayers(true);

        MagicTargetingComponent copy = assertInstanceOf(MagicTargetingComponent.class, original.copy());

        assertFalse(copy.isEnabled());
        assertEquals(16, copy.getMaxTargetDistance());
        assertEquals(3, copy.getScanInterval());
        assertEquals(MagicTargetingComponent.TargetMode.LOCK, copy.getTargetMode());
        assertTrue(copy.canTargetPlayers());
    }
}
