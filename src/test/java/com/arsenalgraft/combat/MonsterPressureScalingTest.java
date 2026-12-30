package com.arsenalgraft.combat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 怪物侧后期压力的纯函数面:威胁度合成、目标值插值、精英概率与简单构筑选型。
 *
 * <p>需要 {@code ServerLevel} / 活的 {@code Monster} 的路径(属性修饰符、发光、规则投递)
 * 由实机验证;这里锁住所有可以在 JUnit 里锁住的数值契约。</p>
 */
class MonsterPressureScalingTest {

    @AfterEach
    void resetTuning() {
        MonsterPressureTuning.reset();
    }

    @Test
    void pressureCombinesTimeAndDistanceWithSoftCaps() {
        assertEquals(0.0D, MonsterPressureScaling.pressureFromFactors(0.0D, 0.0D));
        assertEquals(1.0D, MonsterPressureScaling.pressureFromFactors(
                MonsterPressureTuning.softCapDays(), MonsterPressureTuning.softCapDistance()));
        assertEquals(1.0D, MonsterPressureScaling.pressureFromFactors(
                MonsterPressureTuning.softCapDays() * 3.0D,
                MonsterPressureTuning.softCapDistance() * 3.0D));
        assertEquals(0.6D, MonsterPressureScaling.pressureFromFactors(
                MonsterPressureTuning.softCapDays(), 0.0D), 1e-9);
        assertEquals(0.4D, MonsterPressureScaling.pressureFromFactors(
                0.0D, MonsterPressureTuning.softCapDistance()), 1e-9);
    }

    @Test
    void growthCurveIsExponentialAndBounded() {
        assertEquals(0.0D, MonsterPressureScaling.growth(0.0D), 1e-9);
        assertEquals(1.0D, MonsterPressureScaling.growth(1.0D), 1e-9);
        assertTrue(MonsterPressureScaling.growth(0.5D) > 0.3D);
        assertTrue(MonsterPressureScaling.growth(0.5D) < 0.45D);
        assertEquals(1.0D, MonsterPressureScaling.growth(2.0D), 1e-9);
        assertEquals(0.0D, MonsterPressureScaling.growth(-1.0D), 1e-9);
    }

    @Test
    void targetDeltaInterpolatesBaseToExactTarget() {
        // growth=0:原版不动;growth=1:基础值恰好补到目标值(不再按倍率)。
        assertEquals(0.0D, MonsterPressureScaling.targetDelta(20.0D, 5_000_000.0D, 0.0D));
        double full = MonsterPressureScaling.targetDelta(20.0D, 5_000_000.0D, 1.0D);
        assertEquals(20.0D + full, 5_000_000.0D, 0.01D, "满威胁度必须恰好 5e6 血");

        assertEquals(0.0D, MonsterPressureScaling.targetDelta(3.0D, 80_000.0D, 0.0D));
        double atk = MonsterPressureScaling.targetDelta(3.0D, 80_000.0D, 1.0D);
        assertEquals(3.0D + atk, 80_000.0D, 0.01D, "满威胁度必须恰好 8e4 攻击");

        assertEquals(0.0D, MonsterPressureScaling.targetDelta(2.0D, 800.0D, 0.0D));
        assertEquals(2.0D + MonsterPressureScaling.targetDelta(2.0D, 800.0D, 1.0D),
                800.0D, 0.01D, "满威胁度必须恰好 800 护甲");

        // 基础值已经高于目标值时不倒扣。
        assertEquals(0.0D, MonsterPressureScaling.targetDelta(9_000.0D, 800.0D, 1.0D));
    }

    @Test
    void eliteChanceStartsLowAndCapsAtTuningCeiling() {
        assertEquals(0.02D, MonsterPressureScaling.eliteChance(0.0D, 0.0D), 1e-9);
        double capped = MonsterPressureScaling.eliteChance(5000.0D, 1.0D);
        assertEquals(MonsterPressureTuning.eliteChanceMax(), capped, 1e-9);
        assertTrue(MonsterPressureScaling.eliteChance(10.0D, 0.5D)
                < MonsterPressureScaling.eliteChance(30.0D, 0.5D));
    }

    @Test
    void tuningSanitizesInvalidTargetsPerField() {
        MonsterPressureTuning.accept(new MonsterPressureTuning.Values(
                false, -1.0D, 0.0D, 0.5D, -5.0D, 0.0D, 2.0D));

        assertFalse(MonsterPressureTuning.enabled(), "enabled 原样接受");
        assertEquals(MonsterPressureTuning.DEFAULTS.softCapDays(),
                MonsterPressureTuning.softCapDays(), "负天数回退默认");
        assertEquals(MonsterPressureTuning.DEFAULTS.softCapDistance(),
                MonsterPressureTuning.softCapDistance(), "零距离回退默认");
        assertEquals(MonsterPressureTuning.DEFAULTS.healthTarget(),
                MonsterPressureTuning.healthTarget(), "<1 的生命目标回退默认");
        assertEquals(MonsterPressureTuning.DEFAULTS.armorTarget(),
                MonsterPressureTuning.armorTarget(), "负护甲目标回退默认");
        assertEquals(MonsterPressureTuning.DEFAULTS.damageTarget(),
                MonsterPressureTuning.damageTarget(), "<1 的攻击目标回退默认");
        assertEquals(MonsterPressureTuning.DEFAULTS.eliteChanceMax(),
                MonsterPressureTuning.eliteChanceMax(), ">1 的概率回退默认");
    }

    @Test
    void simpleBuildsMapEliteTierAndPressureDeterministically() {
        assertEquals(MonsterRuleBuilds.Build.ARC_WARRIOR, MonsterRuleBuilds.buildForEliteTier(1));
        assertEquals(MonsterRuleBuilds.Build.THUNDER_TANK, MonsterRuleBuilds.buildForEliteTier(2));
        assertEquals(MonsterRuleBuilds.Build.REAPER_OVERLORD, MonsterRuleBuilds.buildForEliteTier(3));
        assertNull(MonsterRuleBuilds.buildForEliteTier(0));
        assertNull(MonsterRuleBuilds.buildForEliteTier(4));

        assertNull(MonsterRuleBuilds.buildForPressure(0.0D), "低威胁度普通怪不挂构筑");
        assertEquals(MonsterRuleBuilds.Build.ARC_WARRIOR,
                MonsterRuleBuilds.buildForPressure(0.6D), "高威胁度普通怪至少是电弧武士");
    }

    @Test
    void simpleBuildTemplatesExistOnDisk() {
        Path templates = Path.of(System.getProperty("arsenalgraft.projectDir", ""))
                .toAbsolutePath()
                .resolve("src/main/resources/data/arsenalgraft/arsenal_modifications");
        for (MonsterRuleBuilds.Build build : MonsterRuleBuilds.Build.values()) {
            for (String templateId : build.templateIds()) {
                Path file = templates.resolve(templateId + ".json");
                assertTrue(Files.exists(file), "怪物构筑引用了不存在的模板: " + file);
            }
        }
        assertNotNull(MonsterRuleBuilds.Build.byId("thunder_tank"));
        assertNull(MonsterRuleBuilds.Build.byId("no_such_build"));
    }

    @Test
    void fourStageSurvivalScalingAndCompositeEarlyOrganContract() {
        assertEquals(CombatSurvivalScaling.GrowthStage.VANILLA, CombatSurvivalScaling.resolveStage(java.util.List.of()));
        assertEquals(0.0D, CombatSurvivalScaling.progressiveHealthBonus(java.util.List.of()), 1e-6);
        assertEquals(1.00D, CombatSurvivalScaling.incomingDamageScale(java.util.List.of()), 1e-6);
        assertEquals(20.0D, CombatSurvivalScaling.GrowthStage.VANILLA.targetMaxHealth(), 1e-6);
        assertEquals(20.0D, CombatSurvivalScaling.GrowthStage.EARLY_CYBERNETIC.targetMaxHealth(), 1e-6);
        assertEquals(0.90D, CombatSurvivalScaling.GrowthStage.EARLY_CYBERNETIC.incomingDamageScale(), 1e-6);
        assertEquals(20.0D, CombatSurvivalScaling.GrowthStage.HIGH_ASSIMILATION.targetMaxHealth(), 1e-6);
        assertEquals(0.78D, CombatSurvivalScaling.GrowthStage.HIGH_ASSIMILATION.incomingDamageScale(), 1e-6);
        assertEquals(20.0D, CombatSurvivalScaling.GrowthStage.ENDGAME_MEGASTRUCTURE.targetMaxHealth(), 1e-6);
        assertEquals(0.65D, CombatSurvivalScaling.GrowthStage.ENDGAME_MEGASTRUCTURE.incomingDamageScale(), 1e-6);

        // Pure sensors with defensive tag must NEVER unlock damage reduction stages.
        var whisker = com.arsenalgraft.api.ModificationTemplate.builder(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("arsenalgraft", "copper_whisker_array"))
                .slotType(com.arsenalgraft.api.SlotType.BACK).tag("sensing").tag("defensive").build();
        var ear = com.arsenalgraft.api.ModificationTemplate.builder(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("arsenalgraft", "hunter_ear"))
                .slotType(com.arsenalgraft.api.SlotType.INTERNAL).tag("sensing").tag("defensive").build();
        com.arsenalgraft.api.ModificationRegistry.registerTemplate(whisker);
        com.arsenalgraft.api.ModificationRegistry.registerTemplate(ear);
        try {
            var sensors = java.util.List.of(
                    new com.arsenalgraft.api.InstalledModification(whisker),
                    new com.arsenalgraft.api.InstalledModification(ear));
            assertEquals(CombatSurvivalScaling.GrowthStage.VANILLA, CombatSurvivalScaling.resolveStage(sensors));
            assertEquals(0.0D, CombatSurvivalScaling.progressiveHealthBonus(sensors), 1e-6);
            assertEquals(1.00D, CombatSurvivalScaling.incomingDamageScale(sensors), 1e-6);
        } finally {
            com.arsenalgraft.api.ModificationRegistry.unregisterTemplate(whisker.getId());
            com.arsenalgraft.api.ModificationRegistry.unregisterTemplate(ear.getId());
        }

        double baseNight = com.arsenalgraft.body.organ.OwlEyeBehavior.nightDamageBonus(6.0D, 0.25D);
        double lateNight = com.arsenalgraft.body.organ.OwlEyeBehavior.nightDamageBonus(120.0D, 2.0D);
        assertTrue(baseNight > 2.0D && baseNight < 4.0D, "夜枭眼早期提供稳定基底");
        assertTrue(lateNight > baseNight * 5.0D, "夜枭眼随武器面板与信号强度复合放大");
    }
}
