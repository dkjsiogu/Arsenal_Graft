package com.arsenalgraft.skill;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 护盾技能减伤状态合同:吸收预算扣减、耗尽结束、时长推进到点清除。
 * 这是替代 MobEffect 抗性/吸收药水的真实减伤层,行为必须可离线断言。
 */
class SkillShieldStateTest {

    @Test
    void absorbsRealDamageWithinBudget() {
        UUID id = UUID.randomUUID();
        SkillShieldState.apply(id, 100, 16.0F);

        assertEquals(4.0F, SkillShieldState.absorb(id, 4.0F), 1e-6F);
        assertEquals(12.0F, SkillShieldState.remainingAbsorb(id), 1e-6F);
        assertTrue(SkillShieldState.active(id));
    }

    @Test
    void budgetExhaustionEndsShieldEarly() {
        UUID id = UUID.randomUUID();
        SkillShieldState.apply(id, 100, 8.0F);

        // 单次伤害超过剩余预算:吸收掉剩余全部,护盾立即结束。
        assertEquals(8.0F, SkillShieldState.absorb(id, 20.0F), 1e-6F);
        assertFalse(SkillShieldState.active(id));
        assertEquals(0.0F, SkillShieldState.remainingAbsorb(id), 1e-6F);
    }

    @Test
    void timeDecayClearsShieldWhenDurationElapses() {
        UUID id = UUID.randomUUID();
        SkillShieldState.apply(id, 3, 16.0F);

        assertTrue(SkillShieldState.active(id));
        SkillShieldState.tick(id); // 2
        SkillShieldState.tick(id); // 1
        assertTrue(SkillShieldState.active(id));
        SkillShieldState.tick(id); // 0 → 清除
        assertFalse(SkillShieldState.active(id));
    }

    @Test
    void noShieldAbsorbsNothing() {
        assertEquals(0.0F, SkillShieldState.absorb(UUID.randomUUID(), 5.0F), 1e-6F);
    }

    @Test
    void reapplyRefreshesToStrongerShield() {
        UUID id = UUID.randomUUID();
        SkillShieldState.apply(id, 10, 4.0F);
        SkillShieldState.apply(id, 100, 12.0F);

        assertEquals(12.0F, SkillShieldState.remainingAbsorb(id), 1e-6F);
    }
}
