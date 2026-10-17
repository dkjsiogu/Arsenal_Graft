package com.arsenalgraft.data;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalTuning;
import com.arsenalgraft.body.event.organ.MineTuning;
import com.arsenalgraft.combat.CombatTuning;
import com.arsenalgraft.combat.MonsterPressureTuning;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

import javax.annotation.Nonnull;
import java.util.EnumMap;
import java.util.Map;

/** Loads body-signal and combat tuning from the arsenal_body datapack folder. */
public final class BodyTuningLoader extends SimpleJsonResourceReloadListener {
    private static final Gson GSON = new Gson();
    private static final String FOLDER = "arsenal_body";
    private static final String SIGNAL_TUNING = "signal_tuning";
    private static final String COMBAT_TUNING = "combat_tuning";
    private static final String MINE_TUNING = "mine_tuning";

    public BodyTuningLoader() {
        super(GSON, FOLDER);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> data, ResourceManager resourceManager,
                         ProfilerFiller profiler) {
        applyTuning(data);
    }

    public static void applyTuning(@Nonnull Map<ResourceLocation, JsonElement> data) {
        BodySignalTuning.reset();
        CombatTuning.reset();
        MonsterPressureTuning.reset();
        MineTuning.reset();

        int loaded = 0;
        int skipped = 0;
        for (Map.Entry<ResourceLocation, JsonElement> entry : data.entrySet()) {
            if (!ArsenalGraft.MODID.equals(entry.getKey().getNamespace())) {
                continue;
            }
            if (!entry.getValue().isJsonObject()) {
                continue;
            }
            String path = entry.getKey().getPath();
            JsonObject root = entry.getValue().getAsJsonObject();
            try {
                if (SIGNAL_TUNING.equals(path)) {
                    BodySignalTuning.acceptDecayRates(parseDecayRates(root));
                    loaded++;
                } else if (COMBAT_TUNING.equals(path)) {
                    CombatTuning.accept(parseCombatTuning(root));
                    MonsterPressureTuning.accept(parseMonsterPressureTuning(root));
                    loaded++;
                } else if (MINE_TUNING.equals(path)) {
                    MineTuning.accept(parseMineTuning(root));
                    loaded++;
                }
            } catch (RuntimeException e) {
                skipped++;
                // tuning 解析失败会退回默认值：默认值不会报错，只是「数值悄悄变了」。
                // 带栈 + 汇总，避免把它当成一条无害的 warning 略过。
                ArsenalGraft.LOGGER.error("解析身体调校 {} 失败，该文件退回默认值", entry.getKey(), e);
            }
        }
        if (skipped > 0) {
            ArsenalGraft.LOGGER.error("Body tuning loaded: {} file(s), **{} failed and fell back to defaults**",
                    loaded, skipped);
        } else {
            ArsenalGraft.LOGGER.info("Body tuning loaded: {} file(s)", loaded);
        }
    }

    private static Map<BodySignal, Double> parseDecayRates(JsonObject root) {
        JsonObject rates = root.has("decay_rates") && root.get("decay_rates").isJsonObject()
                ? root.getAsJsonObject("decay_rates")
                : root;
        Map<BodySignal, Double> parsed = new EnumMap<>(BodySignal.class);
        for (Map.Entry<String, JsonElement> entry : rates.entrySet()) {
            if (!entry.getValue().isJsonPrimitive() || !entry.getValue().getAsJsonPrimitive().isNumber()) {
                continue;
            }
            try {
                parsed.put(BodySignal.fromId(entry.getKey()), entry.getValue().getAsDouble());
            } catch (IllegalArgumentException e) {
                ArsenalGraft.LOGGER.warn("Ignoring unknown body signal decay rate '{}'", entry.getKey());
            }
        }
        return parsed;
    }

    private static CombatTuning.Values parseCombatTuning(JsonObject root) {
        CombatTuning.Values defaults = CombatTuning.DEFAULTS;
        return new CombatTuning.Values(
                doubleOr(root, "melee_parry_ratio", defaults.meleeParryRatio()),
                doubleOr(root, "max_melee_parry", defaults.maxMeleeParry()),
                doubleOr(root, "stored_impact_damage_multiplier", defaults.storedImpactDamageMultiplier()),
                doubleOr(root, "max_stored_impact_damage", defaults.maxStoredImpactDamage())
        );
    }

    private static MonsterPressureTuning.Values parseMonsterPressureTuning(JsonObject root) {
        MonsterPressureTuning.Values defaults = MonsterPressureTuning.DEFAULTS;
        return new MonsterPressureTuning.Values(
                boolOr(root, "monster_pressure_enabled", defaults.enabled()),
                doubleOr(root, "monster_soft_cap_days", defaults.softCapDays()),
                doubleOr(root, "monster_soft_cap_distance", defaults.softCapDistance()),
                doubleOr(root, "monster_health_target", defaults.healthTarget()),
                doubleOr(root, "monster_armor_target", defaults.armorTarget()),
                doubleOr(root, "monster_damage_target", defaults.damageTarget()),
                doubleOr(root, "monster_elite_chance_max", defaults.eliteChanceMax())
        );
    }

    private static boolean boolOr(JsonObject root, String field, boolean fallback) {
        if (!root.has(field) || !root.get(field).isJsonPrimitive()
                || !root.get(field).getAsJsonPrimitive().isBoolean()) {
            return fallback;
        }
        return root.get(field).getAsBoolean();
    }

    private static double doubleOr(JsonObject root, String field, double fallback) {
        if (!root.has(field) || !root.get(field).isJsonPrimitive()
                || !root.get(field).getAsJsonPrimitive().isNumber()) {
            return fallback;
        }
        return root.get(field).getAsDouble();
    }

    private static MineTuning.Values parseMineTuning(JsonObject root) {
        MineTuning.Values defaults = MineTuning.DEFAULTS;
        return new MineTuning.Values(
                doubleOr(root, "mechanical_kinetic_scale", defaults.mechanicalKineticScale()),
                doubleOr(root, "mechanical_kinetic_cap", defaults.mechanicalKineticCap()),
                doubleOr(root, "mechanical_heat_scale", defaults.mechanicalHeatScale()),
                doubleOr(root, "mechanical_heat_cap", defaults.mechanicalHeatCap()),
                doubleOr(root, "magic_phase_scale", defaults.magicPhaseScale()),
                doubleOr(root, "magic_phase_cap", defaults.magicPhaseCap()),
                doubleOr(root, "magic_arcane_scale", defaults.magicArcaneScale()),
                doubleOr(root, "magic_arcane_cap", defaults.magicArcaneCap()),
                doubleOr(root, "flesh_biomass_scale", defaults.fleshBiomassScale()),
                doubleOr(root, "flesh_biomass_cap", defaults.fleshBiomassCap()),
                doubleOr(root, "flesh_hunger_scale", defaults.fleshHungerScale()),
                doubleOr(root, "flesh_hunger_cap", defaults.fleshHungerCap()),
                doubleOr(root, "currency_per_radius", defaults.currencyPerRadius()),
                doubleOr(root, "base_radius", defaults.baseRadius()),
                doubleOr(root, "max_radius", defaults.maxRadius())
        );
    }
}
