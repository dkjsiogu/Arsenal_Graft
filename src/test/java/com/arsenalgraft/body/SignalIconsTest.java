package com.arsenalgraft.body;

import com.arsenalgraft.client.gui.SignalIcons;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 信号玩家化的角色映射合同:每个信号都必须映射到链式角色(感知/执行/代价/抑制/工具),
 * 且战斗反馈层的信号(感知/执行/代价/抑制)都应被标记为实时反馈。
 */
class SignalIconsTest {

    @Test
    void everySignalHasAChainRole() {
        for (BodySignal signal : BodySignal.values()) {
            SignalIcons.ChainRole role = SignalIcons.role(signal);
            assertTrue(role != null, signal.id() + " 必须映射到链式角色");
        }
    }

    @Test
    void everySignalHasGlyphAndColor() {
        for (BodySignal signal : BodySignal.values()) {
            assertNotEquals("", SignalIcons.glyph(signal), signal.id() + " 必须有图标字符");
            assertTrue(SignalIcons.signalColor(signal) != 0, signal.id() + " 必须有颜色");
        }
    }

    @Test
    void pressureSignalsAreCostRole() {
        assertEquals(SignalIcons.ChainRole.COST, SignalIcons.role(BodySignal.HEAT));
        assertEquals(SignalIcons.ChainRole.COST, SignalIcons.role(BodySignal.REJECTION));
        assertEquals(SignalIcons.ChainRole.COST, SignalIcons.role(BodySignal.ARCANE_PRESSURE));
        assertEquals(SignalIcons.ChainRole.COST, SignalIcons.role(BodySignal.NEURAL_OVERLOAD));
    }

    @Test
    void governorSignalsAreReliefRole() {
        assertEquals(SignalIcons.ChainRole.RELIEF, SignalIcons.role(BodySignal.COOLING));
        assertEquals(SignalIcons.ChainRole.RELIEF, SignalIcons.role(BodySignal.SUPPRESSION));
        assertEquals(SignalIcons.ChainRole.RELIEF, SignalIcons.role(BodySignal.STABILIZING));
    }

    @Test
    void combatFeedbackMarkedForRealTime() {
        assertTrue(SignalIcons.isCombatFeedback(BodySignal.INCOMING_PROJECTILE));
        assertTrue(SignalIcons.isCombatFeedback(BodySignal.PARRY_REQUEST));
        assertTrue(SignalIcons.isCombatFeedback(BodySignal.STORED_IMPACT));
        assertTrue(SignalIcons.isCombatFeedback(BodySignal.HEAT));
    }
}
