package com.arsenalgraft.client.gui.panel;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RiftPanelLayoutValidationTest {
    @Test
    void terminalGeometryKeepsRiftContentAndFooterSeparated() {
        assertDoesNotThrow(() -> RiftPanelLayoutValidation.requireTerminalGeometry(620, 828));
    }

    @Test
    void bilingualTerminalTextFitsKnownRiftRegions() {
        assertDoesNotThrow(() -> RiftPanelLayoutValidation.requireTextFits(
                RiftPanelLayoutValidation.estimatedBilingualTextFits()));
    }

    @Test
    void textValidationFailsWhenAStatusLineWouldOverflow() {
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> RiftPanelLayoutValidation.requireTextFits(List.of(
                        new RiftPanelLayoutValidation.TextFit("dimension",
                                RiftPanelLayoutValidation.estimatedMinecraftWidth(
                                        "Dim:arsenalgraft:unreasonably_long_validation_dimension_name"),
                                RiftPanelLayout.STATUS_COLUMN_W))));

        assertTrue(error.getMessage().contains("dimension"));
    }

    @Test
    void variableTabWidthUsesVisibleTabCountAndClampsEmptyInput() {
        assertTrue(RiftPanelLayout.tabWidth(6) > RiftPanelLayout.tabWidth(7));
        assertEquals(RiftPanelLayout.contentW(), RiftPanelLayout.tabWidth(0));
    }
}
