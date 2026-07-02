package com.arsenalgraft.client.gui.panel;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RiftPanelLayoutTest {
    @Test
    void routeButtonsKeepStableFooterSpacing() {
        int left = 620;

        assertEquals(left + 8, RiftPanelLayout.routeX(left, 0));
        assertEquals(RiftPanelLayout.BUTTON_STEP,
                RiftPanelLayout.routeX(left, 1) - RiftPanelLayout.routeX(left, 0));
        assertEquals(RiftPanelLayout.BUTTON_STEP,
                RiftPanelLayout.routeX(left, 3) - RiftPanelLayout.routeX(left, 2));
    }

    @Test
    void actionButtonsRemainBetweenRoutesAndClose() {
        int right = 980;

        int interrupt = RiftPanelLayout.interruptX(right);
        int maintain = RiftPanelLayout.maintainX(right);
        int returning = RiftPanelLayout.returnX(right);
        int close = RiftPanelLayout.closeX(right);

        assertTrue(interrupt < maintain);
        assertTrue(maintain < returning);
        assertTrue(returning < close);
        assertEquals(RiftPanelLayout.BUTTON_STEP, maintain - interrupt);
        assertEquals(RiftPanelLayout.BUTTON_STEP, returning - maintain);
    }

    @Test
    void centersUseActualButtonWidths() {
        assertEquals(647, RiftPanelLayout.centerX(628));
        assertEquals(947, RiftPanelLayout.centerX(922, RiftPanelLayout.CLOSE_W));
    }
}
