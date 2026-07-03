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
        int stabilize = RiftPanelLayout.stabilizeX(right);
        int maintain = RiftPanelLayout.maintainX(right);
        int returning = RiftPanelLayout.returnX(right);
        int close = RiftPanelLayout.closeX(right);

        assertTrue(interrupt < stabilize);
        assertTrue(stabilize < maintain);
        assertTrue(maintain < returning);
        assertTrue(returning < close);
        assertEquals(RiftPanelLayout.BUTTON_STEP, stabilize - interrupt);
        assertEquals(RiftPanelLayout.BUTTON_STEP, maintain - stabilize);
        assertEquals(RiftPanelLayout.BUTTON_STEP, returning - maintain);
    }

    @Test
    void actionButtonsUseSeparateRowFromRouteButtons() {
        int left = 60;
        int right = left + 360;
        int footerY = 220;

        int hybridRoute = RiftPanelLayout.routeX(left, 3);
        int interrupt = RiftPanelLayout.interruptX(right);

        assertTrue(interrupt < hybridRoute + RiftPanelLayout.BUTTON_W);
        assertTrue(hybridRoute < interrupt + RiftPanelLayout.BUTTON_W);
        assertEquals(footerY - RiftPanelLayout.ACTION_ROW_Y_OFFSET, RiftPanelLayout.actionY(footerY));
        assertTrue(RiftPanelLayout.ACTION_ROW_Y_OFFSET >= 16);
    }

    @Test
    void centersUseActualButtonWidths() {
        assertEquals(647, RiftPanelLayout.centerX(628));
        assertEquals(947, RiftPanelLayout.centerX(922, RiftPanelLayout.CLOSE_W));
    }

    @Test
    void hostCardKeepsRoomForThreeStatusRows() {
        int panelY = 180;

        assertEquals(panelY + 74, RiftPanelLayout.hostCardY(panelY));
        assertEquals(3, RiftPanelLayout.HOST_ROWS_VISIBLE);
        assertTrue(RiftPanelLayout.HOST_CARD_H >= 74);
    }
}
