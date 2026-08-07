package com.arsenalgraft.combat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 副武器攻击执行器的纯函数合同:蓄力 tick 计算(满蓄力=完整延迟,非满蓄力按比例)。 */
class VanillaSecondaryAttackExecutorTest {

    @Test
    void fullChargeUsesFullAttackDelay() {
        assertEquals(20, VanillaSecondaryAttackExecutor.attackStrengthTickerFor(20.0F, 1.0F));
        assertEquals(20, VanillaSecondaryAttackExecutor.attackStrengthTickerFor(19.5F, 1.0F));
        assertEquals(10, VanillaSecondaryAttackExecutor.attackStrengthTickerFor(9.4F, 1.0F));
    }

    @Test
    void partialChargeScalesProportionally() {
        assertEquals(10, VanillaSecondaryAttackExecutor.attackStrengthTickerFor(20.0F, 0.5F));
        assertEquals(5, VanillaSecondaryAttackExecutor.attackStrengthTickerFor(20.0F, 0.25F));
        assertEquals(19, VanillaSecondaryAttackExecutor.attackStrengthTickerFor(20.0F, 0.99F));
    }

    @Test
    void neverReturnsNegative() {
        assertEquals(0, VanillaSecondaryAttackExecutor.attackStrengthTickerFor(0.0F, 0.0F));
        assertEquals(0, VanillaSecondaryAttackExecutor.attackStrengthTickerFor(1.0F, 0.1F));
    }
}
