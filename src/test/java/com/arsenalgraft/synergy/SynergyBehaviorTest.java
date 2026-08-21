package com.arsenalgraft.synergy;

import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.organ.BodyContext;
import com.arsenalgraft.body.organ.BodyOrganRegistry;
import com.arsenalgraft.body.organ.BodyOrgans;
import com.arsenalgraft.body.organ.BodyTickPhase;
import com.arsenalgraft.body.organ.BodyTickPipeline;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 协同行为:detached 上下文(无玩家/宿主)必须安全跳过,且注册在 CONSEQUENCE 相位。 */
class SynergyBehaviorTest {

    @Test
    void detachedContextIsSkipped() {
        SynergyBehavior behavior = new SynergyBehavior();
        assertFalse(behavior.matches(BodyContext.detached(new BodySignalNetwork(), List.of())));
    }

    @Test
    void registeredInConsequencePhase() {
        BodyOrgans.bootstrap();
        boolean present = BodyOrganRegistry.forPhase(BodyTickPhase.CONSEQUENCE).stream()
                .anyMatch(behavior -> behavior instanceof SynergyBehavior);
        assertTrue(present, "SynergyBehavior 未注册到 CONSEQUENCE 相位");
        assertEquals(BodyTickPhase.CONSEQUENCE, new SynergyBehavior().phase());
    }
}
