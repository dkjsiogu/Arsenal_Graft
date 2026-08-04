package com.arsenalgraft.body.event.organ;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 挖掘路线调谐合同:默认值即历史平衡值,接受的数据会被清洗为合法区间。
 */
class MineTuningTest {

    @Test
    void defaultsPreserveLegacyMineMath() {
        assertEquals(0.03D, MineTuning.mechanicalKineticScale(), 1e-9);
        assertEquals(80.0D, MineTuning.mechanicalKineticCap(), 1e-9);
        assertEquals(0.02D, MineTuning.mechanicalHeatScale(), 1e-9);
        assertEquals(50.0D, MineTuning.mechanicalHeatCap(), 1e-9);
        assertEquals(0.04D, MineTuning.fleshBiomassScale(), 1e-9);
        assertEquals(20.0D, MineTuning.fleshHungerCap(), 1e-9);
        assertEquals(6.0D, MineTuning.currencyPerRadius(), 1e-9);
        assertEquals(12.0D, MineTuning.baseRadius(), 1e-9);
        assertEquals(18.0D, MineTuning.maxRadius(), 1e-9);
    }

    @Test
    void negativeOrNanValuesFallBackToDefaults() {
        MineTuning.Values bad = new MineTuning.Values(
                -1.0D, 80.0D, 0.02D, 50.0D,
                0.03D, 80.0D, 0.02D, 50.0D,
                0.04D, 80.0D, 0.01D, 20.0D,
                Double.NaN, 12.0D, 18.0D);
        MineTuning.accept(bad);

        assertEquals(MineTuning.DEFAULTS.mechanicalKineticScale(), MineTuning.mechanicalKineticScale(), 1e-9);
        assertEquals(MineTuning.DEFAULTS.currencyPerRadius(), MineTuning.currencyPerRadius(), 1e-9);

        MineTuning.reset();
    }

    @Test
    void acceptedOverridesStickUntilReset() {
        MineTuning.accept(new MineTuning.Values(
                0.05D, 100.0D, 0.02D, 50.0D,
                0.03D, 80.0D, 0.02D, 50.0D,
                0.04D, 80.0D, 0.01D, 20.0D,
                6.0D, 12.0D, 18.0D));
        assertEquals(0.05D, MineTuning.mechanicalKineticScale(), 1e-9);
        assertEquals(100.0D, MineTuning.mechanicalKineticCap(), 1e-9);

        MineTuning.reset();
        assertEquals(MineTuning.DEFAULTS.mechanicalKineticScale(), MineTuning.mechanicalKineticScale(), 1e-9);
    }
}
