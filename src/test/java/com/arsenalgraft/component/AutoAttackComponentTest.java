package com.arsenalgraft.component;

import com.arsenalgraft.component.impl.AutoAttackComponent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AutoAttackComponentTest {

    @Test
    void autoModeClientRequestsRespectScanInterval() {
        AutoAttackComponent component = new AutoAttackComponent()
                .setTriggerMode(AutoAttackComponent.TriggerMode.AUTO)
                .setAuraScanInterval(4);

        assertTrue(component.shouldSendClientRequest(false, false, 10, -1));
        assertFalse(component.shouldSendClientRequest(false, false, 11, 10));
        assertFalse(component.shouldSendClientRequest(false, false, 13, 10));
        assertTrue(component.shouldSendClientRequest(false, false, 14, 10));
    }

    @Test
    void clickAndHoldModesKeepTheirInputSemantics() {
        AutoAttackComponent click = new AutoAttackComponent()
                .setTriggerMode(AutoAttackComponent.TriggerMode.LEFT_CLICK);
        AutoAttackComponent hold = new AutoAttackComponent()
                .setTriggerMode(AutoAttackComponent.TriggerMode.HOLD);

        assertTrue(click.shouldSendClientRequest(true, true, 0, -1));
        assertFalse(click.shouldSendClientRequest(true, false, 0, -1));
        assertTrue(hold.shouldSendClientRequest(true, false, 0, -1));
        assertFalse(hold.shouldSendClientRequest(false, false, 0, -1));
    }
}
