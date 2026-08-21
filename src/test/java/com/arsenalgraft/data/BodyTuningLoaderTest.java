package com.arsenalgraft.data;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalTuning;
import com.arsenalgraft.combat.CombatTuning;
import com.arsenalgraft.combat.MonsterPressureTuning;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class BodyTuningLoaderTest {

    @AfterEach
    void resetTuning() {
        BodySignalTuning.reset();
        CombatTuning.reset();
        MonsterPressureTuning.reset();
    }

    @Test
    void missingFilesKeepDefaults() {
        BodySignalTuning.acceptDecayRates(Map.of(BodySignal.HEAT, 0.9D));
        CombatTuning.accept(new CombatTuning.Values(0.1D, 2.0D, 0.5D, 3.0D));
        MonsterPressureTuning.accept(new MonsterPressureTuning.Values(
                false, 10.0D, 100.0D, 2.0D, 2.0D, 2.0D, 0.1D));

        BodyTuningLoader.applyTuning(Map.of());

        assertEquals(BodySignalTuning.DEFAULT_DECAY, BodySignalTuning.decayRate(BodySignal.HEAT));
        assertEquals(CombatTuning.DEFAULTS.meleeParryRatio(), CombatTuning.meleeParryRatio());
        assertEquals(CombatTuning.DEFAULTS.maxStoredImpactDamage(), CombatTuning.maxStoredImpactDamage());
        assertEquals(MonsterPressureTuning.DEFAULTS.enabled(), MonsterPressureTuning.enabled());
        assertEquals(MonsterPressureTuning.DEFAULTS.healthTarget(), MonsterPressureTuning.healthTarget());
    }

    @Test
    void loadsSignalAndCombatTuning() {
        BodyTuningLoader.applyTuning(Map.of(
                id("signal_tuning"), JsonParser.parseString("""
                        {
                          "decay_rates": {
                            "heat": 0.6,
                            "arcane_pressure": 0.1,
                            "target_lock": 9.0
                          }
                        }
                        """),
                id("combat_tuning"), JsonParser.parseString("""
                        {
                          "melee_parry_ratio": 0.25,
                          "max_melee_parry": 6.0,
                          "stored_impact_damage_multiplier": 2.0,
                          "max_stored_impact_damage": 18.0
                        }
                        """)
        ));

        assertEquals(0.6D, BodySignalTuning.decayRate(BodySignal.HEAT));
        assertEquals(0.1D, BodySignalTuning.decayRate(BodySignal.ARCANE_PRESSURE));
        assertEquals(BodySignalTuning.DEFAULT_DECAY, BodySignalTuning.decayRate(BodySignal.TARGET_LOCK));
        assertEquals(0.25D, CombatTuning.meleeParryRatio());
        assertEquals(6.0D, CombatTuning.maxMeleeParry());
        assertEquals(2.0D, CombatTuning.storedImpactDamageMultiplier());
        assertEquals(18.0D, CombatTuning.maxStoredImpactDamage());
    }

    @Test
    void loadsMonsterPressureTuningFromCombatTuningFile() {
        BodyTuningLoader.applyTuning(Map.of(
                id("combat_tuning"), JsonParser.parseString("""
                        {
                          "melee_parry_ratio": 0.4,
                          "max_melee_parry": 4.0,
                          "stored_impact_damage_multiplier": 1.5,
                          "max_stored_impact_damage": 12.0,
                          "monster_pressure_enabled": false,
                          "monster_soft_cap_days": 20.0,
                          "monster_soft_cap_distance": 2000.0,
                          "monster_health_target": 6000000.0,
                          "monster_armor_target": 900.0,
                          "monster_damage_target": 100000.0,
                          "monster_elite_chance_max": 0.5
                        }
                        """)
        ));

        assertFalse(MonsterPressureTuning.enabled());
        assertEquals(20.0D, MonsterPressureTuning.softCapDays());
        assertEquals(2000.0D, MonsterPressureTuning.softCapDistance());
        assertEquals(6000000.0D, MonsterPressureTuning.healthTarget());
        assertEquals(900.0D, MonsterPressureTuning.armorTarget());
        assertEquals(100000.0D, MonsterPressureTuning.damageTarget());
        assertEquals(0.5D, MonsterPressureTuning.eliteChanceMax());
    }

    @Test
    void invalidMonsterPressureNumbersFallBackPerField() {
        BodyTuningLoader.applyTuning(Map.of(
                id("combat_tuning"), JsonParser.parseString("""
                        {
                          "monster_pressure_enabled": "yes",
                          "monster_soft_cap_days": 0.0,
                          "monster_soft_cap_distance": -5.0,
                          "monster_health_target": 0.5,
                          "monster_armor_target": -5.0,
                          "monster_damage_target": 3.0,
                          "monster_elite_chance_max": 1.5
                        }
                        """)
        ));

        assertEquals(MonsterPressureTuning.DEFAULTS.enabled(), MonsterPressureTuning.enabled());
        assertEquals(MonsterPressureTuning.DEFAULTS.softCapDays(), MonsterPressureTuning.softCapDays());
        assertEquals(MonsterPressureTuning.DEFAULTS.softCapDistance(), MonsterPressureTuning.softCapDistance());
        assertEquals(MonsterPressureTuning.DEFAULTS.healthTarget(), MonsterPressureTuning.healthTarget());
        assertEquals(MonsterPressureTuning.DEFAULTS.armorTarget(), MonsterPressureTuning.armorTarget());
        assertEquals(3.0D, MonsterPressureTuning.damageTarget(), "合法攻击目标保留");
        assertEquals(MonsterPressureTuning.DEFAULTS.eliteChanceMax(), MonsterPressureTuning.eliteChanceMax());
    }

    @Test
    void invalidCombatNumbersFallBackPerField() {
        BodyTuningLoader.applyTuning(Map.of(
                id("combat_tuning"), JsonParser.parseString("""
                        {
                          "melee_parry_ratio": -1.0,
                          "max_melee_parry": 5.0,
                          "stored_impact_damage_multiplier": -2.0,
                          "max_stored_impact_damage": 20.0
                        }
                        """)
        ));

        assertEquals(CombatTuning.DEFAULTS.meleeParryRatio(), CombatTuning.meleeParryRatio());
        assertEquals(5.0D, CombatTuning.maxMeleeParry());
        assertEquals(CombatTuning.DEFAULTS.storedImpactDamageMultiplier(),
                CombatTuning.storedImpactDamageMultiplier());
        assertEquals(20.0D, CombatTuning.maxStoredImpactDamage());
    }

    @Test
    void ignoresOtherNamespacesForSingletonTuningFiles() {
        BodyTuningLoader.applyTuning(Map.of(
                ResourceLocation.fromNamespaceAndPath("other", "signal_tuning"), JsonParser.parseString("""
                        {
                          "decay_rates": {
                            "heat": 0.9
                          }
                        }
                        """),
                ResourceLocation.fromNamespaceAndPath("other", "combat_tuning"), JsonParser.parseString("""
                        {
                          "melee_parry_ratio": 0.1
                        }
                        """)
        ));

        assertEquals(BodySignalTuning.DEFAULT_DECAY, BodySignalTuning.decayRate(BodySignal.HEAT));
        assertEquals(CombatTuning.DEFAULTS.meleeParryRatio(), CombatTuning.meleeParryRatio());
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, path);
    }
}
