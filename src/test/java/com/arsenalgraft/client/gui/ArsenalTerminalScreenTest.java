package com.arsenalgraft.client.gui;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArsenalTerminalScreenTest {

    @Test
    void normalPlayersSeeSixManagementTabs() {
        List<ArsenalTerminalScreen.Tab> tabs = ArsenalTerminalScreen.visibleTabs(
                false, ArsenalTerminalScreen.Tab.OVERVIEW);

        assertEquals(List.of(
                ArsenalTerminalScreen.Tab.OVERVIEW,
                ArsenalTerminalScreen.Tab.CATALOG,
                ArsenalTerminalScreen.Tab.HOSTS,
                ArsenalTerminalScreen.Tab.SKILLS,
                ArsenalTerminalScreen.Tab.MECHANICAL,
                ArsenalTerminalScreen.Tab.MAGIC
        ), tabs);
        assertFalse(tabs.contains(ArsenalTerminalScreen.Tab.RIFT));
    }

    @Test
    void developerModeAddsRiftTab() {
        List<ArsenalTerminalScreen.Tab> tabs = ArsenalTerminalScreen.visibleTabs(
                true, ArsenalTerminalScreen.Tab.OVERVIEW);

        assertEquals(7, tabs.size());
        assertTrue(tabs.contains(ArsenalTerminalScreen.Tab.RIFT));
    }

    @Test
    void directRiftOpenKeepsItsSelectedTabVisible() {
        List<ArsenalTerminalScreen.Tab> tabs = ArsenalTerminalScreen.visibleTabs(
                false, ArsenalTerminalScreen.Tab.RIFT);

        assertEquals(7, tabs.size());
        assertEquals(ArsenalTerminalScreen.Tab.RIFT, tabs.get(tabs.size() - 1));
    }
}
