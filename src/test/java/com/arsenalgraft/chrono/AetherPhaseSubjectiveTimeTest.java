package com.arsenalgraft.chrono;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 以太相「主观时间」换算的回归测试。
 *
 * <p>核心不变量:同一条物理事实(实体以 s 倍速推进)在两个参考系里的读数必须互为倒数——
 * 主人看到世界慢了,被减速者看到世界快了,且快的倍数正好是慢的倒数。</p>
 */
class AetherPhaseSubjectiveTimeTest {

    @Test
    void normalTimeProducesNoEffectInEitherFrame() {
        assertEquals(0.0, AetherPhaseSubjectiveTime.observerIntensity(1.0), 1e-9);
        assertEquals(0.0, AetherPhaseSubjectiveTime.subjectIntensity(1.0), 1e-9);
        assertEquals(1.0, AetherPhaseSubjectiveTime.apparentWorldSpeed(1.0), 1e-9);
        assertEquals(1.0, AetherPhaseSubjectiveTime.stutterPeriodTicks(1.0), 1e-9);
    }

    @Test
    void apparentWorldSpeedIsReciprocalOfOwnScale() {
        // 自己以半速推进 → 世界在自己眼里是 2 倍速。
        assertEquals(2.0, AetherPhaseSubjectiveTime.apparentWorldSpeed(0.5), 1e-9);
        assertEquals(4.0, AetherPhaseSubjectiveTime.apparentWorldSpeed(0.25), 1e-9);
    }

    @Test
    void apparentWorldSpeedIsCappedSoItCannotDiverge() {
        // 1/s 在 s→0 时发散；默认场心 strength=0.05 就已经是 20 倍，必须钳住。
        assertEquals(AetherPhaseSubjectiveTime.MAX_APPARENT_SPEED,
                AetherPhaseSubjectiveTime.apparentWorldSpeed(0.05), 1e-9);
        assertEquals(AetherPhaseSubjectiveTime.MAX_APPARENT_SPEED,
                AetherPhaseSubjectiveTime.apparentWorldSpeed(0.0), 1e-9);
        assertEquals(AetherPhaseSubjectiveTime.MAX_APPARENT_SPEED,
                AetherPhaseSubjectiveTime.apparentWorldSpeed(-1.0), 1e-9);
    }

    @Test
    void bothIntensitiesGrowMonotonicallyAsTimeSlows() {
        double prevObserver = -1.0;
        double prevSubject = -1.0;
        for (double scale = 1.0; scale >= 0.1; scale -= 0.05) {
            double observer = AetherPhaseSubjectiveTime.observerIntensity(scale);
            double subject = AetherPhaseSubjectiveTime.subjectIntensity(scale);
            assertTrue(observer >= prevObserver, "observer 强度在 scale=" + scale + " 处回落");
            assertTrue(subject >= prevSubject, "subject 强度在 scale=" + scale + " 处回落");
            prevObserver = observer;
            prevSubject = subject;
        }
    }

    @Test
    void allIntensitiesStayNormalised() {
        for (double scale = -0.5; scale <= 1.5; scale += 0.05) {
            double observer = AetherPhaseSubjectiveTime.observerIntensity(scale);
            double subject = AetherPhaseSubjectiveTime.subjectIntensity(scale);
            assertTrue(observer >= 0.0 && observer <= 1.0, "observer 越界 @" + scale + " = " + observer);
            assertTrue(subject >= 0.0 && subject <= 1.0, "subject 越界 @" + scale + " = " + subject);
        }
        assertEquals(0.0, AetherPhaseSubjectiveTime.observerIntensity(Double.NaN), 1e-9);
        assertEquals(0.0, AetherPhaseSubjectiveTime.subjectIntensity(Double.NaN), 1e-9);
    }

    @Test
    void subjectIntensityTracksSpeedNotLossRatio() {
        // s=0.5 时"损失比例"只有 50%，但世界已经是 2 倍速；强度应按倍速归一化，
        // 因此明显低于 50%——这正是不用 1-s 的原因。
        double subject = AetherPhaseSubjectiveTime.subjectIntensity(0.5);
        assertEquals((2.0 - 1.0) / (AetherPhaseSubjectiveTime.MAX_APPARENT_SPEED - 1.0), subject, 1e-9);
        assertTrue(subject < AetherPhaseSubjectiveTime.observerIntensity(0.5));
    }

    @Test
    void stutterPeriodIsHowManyWorldTicksPerOwnTick() {
        // 自己 1/4 速 → 每 4 个世界 tick 才轮到自己动一次。
        assertEquals(4.0, AetherPhaseSubjectiveTime.stutterPeriodTicks(0.25), 1e-9);
        assertTrue(AetherPhaseSubjectiveTime.stutterPeriodTicks(0.0)
                <= AetherPhaseSubjectiveTime.MAX_APPARENT_SPEED);
    }

    @Test
    void renderClockAccumulatesAcrossTickBoundariesAtTheActualRate() {
        var clock = new com.arsenalgraft.client.chrono.AetherPhaseRenderClock.AnimationClock(20, 100);
        assertEquals(20.125F, clock.advance(100.5, 0.25), 1e-5);
        assertEquals(20.25F, clock.advance(101, 0.25), 1e-5);
        for (int tick = 102; tick <= 140; tick++) clock.advance(tick, 0.25);
        assertEquals(30, clock.advance(140, 0.25), 1e-5);
    }

    @Test
    void renderClockChangesReferenceFrameWithoutResettingItsPhase() {
        var clock = new com.arsenalgraft.client.chrono.AetherPhaseRenderClock.AnimationClock(20, 100);
        assertEquals(20.5F, clock.advance(101, 0.5));
        assertEquals(24.5F, clock.advance(102, 4));
        assertEquals(25.5F, clock.advance(103, 1));
    }

    @Test
    void renderClockDoesNotJumpBackwardsWhenWorldTimeResets() {
        var clock = new com.arsenalgraft.client.chrono.AetherPhaseRenderClock.AnimationClock(20, 100);
        assertEquals(20, clock.advance(0, 0.25));
        assertEquals(20.25F, clock.advance(1, 0.25));
    }
}
