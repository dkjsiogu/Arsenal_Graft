package com.arsenalgraft.client.gui;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArsenalTerminalScreenTest {

    /** 统一终端:五个常驻标签全部对玩家可见(镇守不再隐藏)。 */
    @Test
    void terminalExposesExactlyFivePermanentTabs() {
        List<ArsenalTerminalScreen.Tab> tabs = List.of(ArsenalTerminalScreen.Tab.values());

        assertEquals(List.of(
                ArsenalTerminalScreen.Tab.OVERVIEW,
                ArsenalTerminalScreen.Tab.WORKSHOP,
                ArsenalTerminalScreen.Tab.HOSTS,
                ArsenalTerminalScreen.Tab.SKILLS,
                ArsenalTerminalScreen.Tab.RIFT
        ), tabs);
        assertTrue(tabs.contains(ArsenalTerminalScreen.Tab.RIFT),
                "镇守标签应常驻可见,不再受开发者门控");
    }
}
