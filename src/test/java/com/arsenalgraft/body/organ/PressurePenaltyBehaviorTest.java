package com.arsenalgraft.body.organ;

import com.arsenalgraft.body.BodySignalNetwork;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 压力惩罚行为:detached 上下文(无玩家/宿主)必须安全跳过。 */
class PressurePenaltyBehaviorTest {

    @Test
    void detachedContextIsSkipped() {
        PressurePenaltyBehavior behavior = new PressurePenaltyBehavior();
        assertFalse(behavior.matches(BodyContext.detached(new BodySignalNetwork(), List.of())));
    }

    @Test
    void tickOnDetachedContextIsSafe() {
        BodyContext detached = BodyContext.detached(new BodySignalNetwork(), List.of());
        BodyTickPipeline.tickPhase(detached, BodyTickPhase.CONSEQUENCE);
        // 无异常即可;detached 的 player=null,matches 为 false,tick 不执行。
    }

    @Test
    void registeredInConsequencePhase() {
        BodyOrgans.bootstrap();
        boolean present = BodyOrganRegistry.forPhase(BodyTickPhase.CONSEQUENCE).stream()
                .anyMatch(behavior -> behavior instanceof PressurePenaltyBehavior);
        assertTrue(present, "PressurePenaltyBehavior 未注册到 CONSEQUENCE 相位");
        assertEquals(BodyTickPhase.CONSEQUENCE, new PressurePenaltyBehavior().phase());
    }
}
