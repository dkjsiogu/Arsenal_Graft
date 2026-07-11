package com.arsenalgraft.data;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalTuning;
import com.arsenalgraft.combat.CombatTuning;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BodyTuningLoaderTest {

    @AfterEach
    void resetTuning() {
        BodySignalTuning.reset();
        CombatTuning.reset();
    }

    @Test
    void missingFilesKeepDefaults() {
        BodySignalTuning.acceptDecayRates(Map.of(BodySignal.HEAT, 0.9D));
        CombatTuning.accept(new CombatTuning.Values(0.1D, 2.0D, 0.5D, 3.0D));

        BodyTuningLoader.applyTuning(Map.of());

        assertEquals(BodySignalTuning.DEFAULT_DECAY, BodySignalTuning.decayRate(BodySignal.HEAT));
        assertEquals(CombatTuning.DEFAULTS.meleeParryRatio(), CombatTuning.meleeParryRatio());
        assertEquals(CombatTuning.DEFAULTS.maxStoredImpactDamage(), CombatTuning.maxStoredImpactDamage());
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
