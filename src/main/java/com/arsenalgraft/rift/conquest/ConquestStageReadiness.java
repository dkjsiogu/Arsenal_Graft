package com.arsenalgraft.rift.conquest;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.body.BodyOrganRole;
import com.arsenalgraft.body.BodyStage;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.entity.BodyHostEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 去 RPG 化 S1–S6 机体与巨构工程就绪度检定。
 *
 * <p>完全取代传统 RPG 的「最大生命 / 秒伤门槛」装等锁：
 * 每一阶考察玩家的躯体架构完整度、世界物质母本定标深度、地质/相位对抗手段与副体战线编队。</p>
 */
public final class ConquestStageReadiness {
    private static final Set<String> S1_WEAPON_PATHS = Set.of(
            "mechanical_arm", "reinforced_arm", "shield_arm", "heterograft_six_arms",
            "shoulder_missile_pod", "void_aspect",
            "cataclysm_conduit", "arcane_incarnation", "hydraulic_pulverizer"
    );

    static final Set<String> S2_POWER_PATHS = Set.of(
            "thermal_boiler_core", "arc_capacitor_bank",
            "hydraulic_compressor", "blood_pump_heart", "devouring_gullet"
    );

    static final Set<String> S2_SENSOR_PATHS = Set.of(
            "bone_stethoscope_array", "owl_eye",
            "combat_intelligence", "sniffer_turbinate", "echo_cartography_eye"
    );

    private static final Set<ResourceLocation> S2_SHALLOW_CRYSTALS = Set.of(
            ResourceLocation.withDefaultNamespace("redstone"),
            ResourceLocation.withDefaultNamespace("lapis_lazuli"),
            ResourceLocation.withDefaultNamespace("amethyst_shard"),
            ResourceLocation.withDefaultNamespace("gold_ingot"),
            ResourceLocation.withDefaultNamespace("ender_pearl"),
            ResourceLocation.withDefaultNamespace("glowstone_dust"),
            ResourceLocation.withDefaultNamespace("quartz"),
            ResourceLocation.withDefaultNamespace("blaze_rod"),
            ResourceLocation.withDefaultNamespace("magma_cream")
    );

    public static int shallowSamples(Set<ResourceLocation> seeded) {
        return Math.min(com.arsenalgraft.progression.OpeningJourney.SAMPLE_GOAL,
                countMatches(seeded, S2_SHALLOW_CRYSTALS));
    }

    private static final Set<String> S3_GEOLOGY_PATHS = Set.of(
            "mountain_compress", "mountain_deploy", "hydraulic_pulverizer",
            "earth_vein_drill_spine", "arcane_extractor", "devouring_gullet",
            "cataclysm_conduit", "thermal_boiler_core"
    );

    private static final Set<ResourceLocation> S3_DEEP_VEINS = Set.of(
            ResourceLocation.withDefaultNamespace("diamond"),
            ResourceLocation.withDefaultNamespace("emerald"),
            ResourceLocation.withDefaultNamespace("obsidian"),
            ResourceLocation.withDefaultNamespace("quartz"),
            ResourceLocation.withDefaultNamespace("crying_obsidian"),
            ResourceLocation.withDefaultNamespace("gilded_blackstone"),
            ResourceLocation.withDefaultNamespace("ghast_tear"),
            ResourceLocation.withDefaultNamespace("netherite_scrap"),
            ResourceLocation.withDefaultNamespace("shulker_shell")
    );

    private static final Set<String> S4_PHASE_COUNTERS = Set.of(
            "aether_phase_time_field", "gravitic_lattice", "silent_veil",
            "echo_cartography_eye", "sniffer_turbinate", "combat_intelligence",
            "earth_vein_drill_spine"
    );

    private static final Set<String> S4_GOVERNOR_PATHS = Set.of(
            "cooling_module", "arcane_stabilizer",
            "governor_amplifier", "root_weave", "tidal_lung",
            "subdermal_pressure_membrane", "chemical_liver_lobe", "aether_phase_time_field"
    );

    private static final Set<ResourceLocation> S4_ABYSS_SAMPLES = Set.of(
            ResourceLocation.withDefaultNamespace("quartz"),
            ResourceLocation.withDefaultNamespace("blaze_rod"),
            ResourceLocation.withDefaultNamespace("ghast_tear"),
            ResourceLocation.withDefaultNamespace("netherite_scrap"),
            ResourceLocation.withDefaultNamespace("wither_skeleton_skull"),
            ResourceLocation.withDefaultNamespace("echo_shard"),
            ResourceLocation.withDefaultNamespace("sculk_catalyst"),
            ResourceLocation.withDefaultNamespace("sculk_shrieker"),
            ResourceLocation.withDefaultNamespace("sculk"),
            ResourceLocation.withDefaultNamespace("sculk_sensor"),
            ResourceLocation.withDefaultNamespace("disc_fragment_5"),
            ResourceLocation.withDefaultNamespace("shulker_shell")
    );

    private static final Set<String> S5_FORMATION_ORGANS = Set.of(
            "arcane_incarnation", "heterograft_six_arms", "neural_signal_relay"
    );

    private static final Set<ResourceLocation> S6_APEX_RELICS = Set.of(
            ResourceLocation.withDefaultNamespace("netherite_scrap"),
            ResourceLocation.withDefaultNamespace("echo_shard"),
            ResourceLocation.withDefaultNamespace("nether_star"),
            ResourceLocation.withDefaultNamespace("shulker_shell"),
            ResourceLocation.withDefaultNamespace("dragon_breath"),
            ResourceLocation.withDefaultNamespace("heavy_core"),
            ResourceLocation.withDefaultNamespace("totem_of_undying"),
            ResourceLocation.withDefaultNamespace("elytra"),
            ResourceLocation.withDefaultNamespace("dragon_egg")
    );

    private ConquestStageReadiness() {}

    public record CheckItem(String labelKey, String tipKey, int current, int target, boolean met) {
        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("Label", labelKey);
            tag.putString("Tip", tipKey);
            tag.putInt("Current", current);
            tag.putInt("Target", target);
            tag.putBoolean("Met", met);
            return tag;
        }

        public static CheckItem load(CompoundTag tag) {
            return new CheckItem(
                    tag.getString("Label"),
                    tag.getString("Tip"),
                    tag.getInt("Current"),
                    tag.getInt("Target"),
                    tag.getBoolean("Met")
            );
        }
    }

    public record Inputs(
            Collection<InstalledModification> modifications,
            Set<ResourceLocation> seededSamples,
            int mountainFeeds,
            boolean coreReady,
            int coreStage,
            int deployedHosts
    ) {}

    public static List<CheckItem> evaluate(ServerPlayer player, ConquestSavedData data,
                                           DimensionConquest current, @Nullable CoreRecord core) {
        var modData = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        Set<ResourceLocation> seeded = new LinkedHashSet<>(data.allSeededSamples());
        seeded.addAll(current.seededSamples());
        int nextStage = current.qualified(player.getUUID()) ? Math.min(6, current.stage() + 1) : 1;
        boolean coreReady = core != null && core.ready();
        int coreStage = core != null && core.layout() != null ? core.layout().stage() : current.stage();
        int hosts = countDeployedHosts(player, core);
        return evaluate(nextStage, new Inputs(modData.getAllModifications(), seeded,
                current.mountainFeeds(), coreReady, coreStage, hosts));
    }

    public static List<CheckItem> evaluateForStage(ServerPlayer player, int stage, ConquestSavedData data,
                                                   DimensionConquest current, @Nullable CoreRecord core) {
        var modData = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        Set<ResourceLocation> seeded = new LinkedHashSet<>(data.allSeededSamples());
        seeded.addAll(current.seededSamples());
        boolean coreReady = core != null && core.ready();
        int coreStage = core != null && core.layout() != null ? core.layout().stage() : current.stage();
        int hosts = countDeployedHosts(player, core);
        return evaluate(stage, new Inputs(modData.getAllModifications(), seeded,
                current.mountainFeeds(), coreReady, coreStage, hosts));
    }

    private static int countDeployedHosts(ServerPlayer player, @Nullable CoreRecord core) {
        AABB search = core != null && core.layout() != null
                ? core.layout().challengeBounds().inflate(48.0D)
                : player.getBoundingBox().inflate(64.0D);
        List<BodyHostEntity> hosts = player.serverLevel().getEntitiesOfClass(BodyHostEntity.class, search,
                host -> host.isAlive() && (host.controller() == null || player.getUUID().equals(host.controller())));
        return hosts.size();
    }

    public static List<CheckItem> evaluate(int rawStage, Inputs inputs) {
        int stage = Math.clamp(rawStage, 1, 6);
        List<InstalledModification> activeMods = inputs.modifications().stream()
                .filter(InstalledModification::isActive)
                .toList();

        Set<SlotType> occupiedSlots = EnumSet.noneOf(SlotType.class);
        int weaponCount = 0;
        int powerLoopCount = 0;
        int sensorCount = 0;
        int governorCount = 0;
        int assimilatedCount = 0;
        int structuralCoreCount = 0;
        int geologyCount = 0;
        int phaseCounterCount = 0;
        int lv3PlusCount = 0;
        int endgameOrWorldPartCount = 0;
        int formationOrganCount = 0;

        for (InstalledModification mod : activeMods) {
            if (mod.getSlotType() != null) occupiedSlots.add(mod.getSlotType());
            if (mod.isAssimilated()) assimilatedCount++;
            if (mod.getLevel() >= 3) lv3PlusCount++;
            if (mod.getLevel() >= 4 || !mod.worldPart().isEmpty()) endgameOrWorldPartCount++;

            String path = mod.getTemplateId().getPath();
            boolean pureSensor = "copper_whisker_array".equals(path) || "hunter_ear".equals(path);
            if (S1_WEAPON_PATHS.contains(path) || path.startsWith("hex_core")
                    || mod.getComponent("genetic") != null || mod.getComponent("ranged_weapon") != null) {
                weaponCount++;
            }
            if (S2_POWER_PATHS.contains(path) || path.startsWith("hex_core")) {
                powerLoopCount++;
            }
            if (S2_SENSOR_PATHS.contains(path)) {
                sensorCount++;
            }
            if (S3_GEOLOGY_PATHS.contains(path) || mod.getComponent("genetic") != null) {
                geologyCount++;
            }
            if (S4_PHASE_COUNTERS.contains(path)) {
                phaseCounterCount++;
            }
            if (S4_GOVERNOR_PATHS.contains(path)) {
                governorCount++;
            }
            if (S5_FORMATION_ORGANS.contains(path)) {
                formationOrganCount++;
            }

            boolean isStructuralCore = false;
            ModificationTemplate template = mod.getTemplate();
            if (template != null) {
                ModificationBodyProfile profile = template.getBodyProfile();
                BodyOrganRole role = profile.role();
                if (role == BodyOrganRole.ACTUATOR) weaponCount++;
                if (role == BodyOrganRole.CONVERTER || role == BodyOrganRole.RESERVOIR) {
                    powerLoopCount++;
                    if (!pureSensor && !"variable_neural_stack".equals(path)) {
                        isStructuralCore = true;
                    }
                }
                if (role == BodyOrganRole.SENSOR) sensorCount++;
                if (role == BodyOrganRole.GOVERNOR || !profile.governors().isEmpty()) governorCount++;
                if (profile.stage() == BodyStage.ENDGAME) {
                    endgameOrWorldPartCount++;
                }
                var tags = template.getTags();
                if (tags.contains("vitality")
                        || (tags.contains("defensive") && !pureSensor)
                        || com.arsenalgraft.combat.CombatSurvivalScaling.hasPositiveDefensiveAttribute(template)) {
                    isStructuralCore = true;
                }
            }
            if (isStructuralCore) {
                structuralCoreCount++;
            }
        }

        return switch (stage) {
            case 1 -> List.of(
                    item("gui.arsenalgraft.readiness.s1_slots", "gui.arsenalgraft.readiness.s1_slots.tip",
                            Math.min(2, occupiedSlots.size()), 2),
                    item("gui.arsenalgraft.readiness.s1_weapon", "gui.arsenalgraft.readiness.s1_weapon.tip",
                            Math.min(1, weaponCount), 1),
                    item("gui.arsenalgraft.readiness.s1_core", "gui.arsenalgraft.readiness.s1_core.tip",
                            inputs.coreReady() ? 1 : 0, 1)
            );
            case 2 -> List.of(
                    item("gui.arsenalgraft.readiness.s2_power", "gui.arsenalgraft.readiness.s2_power.tip",
                            Math.min(1, powerLoopCount), 1),
                    item("gui.arsenalgraft.readiness.s2_sensor", "gui.arsenalgraft.readiness.s2_sensor.tip",
                            Math.min(1, sensorCount), 1),
                    item("gui.arsenalgraft.readiness.s2_samples", "gui.arsenalgraft.readiness.s2_samples.tip",
                            shallowSamples(inputs.seededSamples()), com.arsenalgraft.progression.OpeningJourney.SAMPLE_GOAL)
            );
            case 3 -> {
                boolean coreReady = assimilatedCount >= 1 || structuralCoreCount >= 2;
                int assimCur = assimilatedCount >= 1 ? 2 : Math.min(2, structuralCoreCount);
                int geoCur = (geologyCount >= 1 || inputs.mountainFeeds() >= 1) ? 1 : 0;
                yield List.of(
                        new CheckItem("gui.arsenalgraft.readiness.s3_assim", "gui.arsenalgraft.readiness.s3_assim.tip",
                                assimCur, 2, coreReady),
                        item("gui.arsenalgraft.readiness.s3_geology", "gui.arsenalgraft.readiness.s3_geology.tip",
                                geoCur, 1),
                        item("gui.arsenalgraft.readiness.s3_veins", "gui.arsenalgraft.readiness.s3_veins.tip",
                                Math.min(2, countMatches(inputs.seededSamples(), S3_DEEP_VEINS)), 2)
                );
            }
            case 4 -> List.of(
                    item("gui.arsenalgraft.readiness.s4_counter", "gui.arsenalgraft.readiness.s4_counter.tip",
                            Math.min(1, phaseCounterCount), 1),
                    item("gui.arsenalgraft.readiness.s4_governor", "gui.arsenalgraft.readiness.s4_governor.tip",
                            Math.min(1, governorCount), 1),
                    item("gui.arsenalgraft.readiness.s4_abyss", "gui.arsenalgraft.readiness.s4_abyss.tip",
                            Math.min(2, countMatches(inputs.seededSamples(), S4_ABYSS_SAMPLES)), 2)
            );
            case 5 -> List.of(
                    item("gui.arsenalgraft.readiness.s5_evolution", "gui.arsenalgraft.readiness.s5_evolution.tip",
                            Math.min(2, lv3PlusCount), 2),
                    item("gui.arsenalgraft.readiness.s5_squad", "gui.arsenalgraft.readiness.s5_squad.tip",
                            Math.min(1, inputs.deployedHosts() + formationOrganCount), 1),
                    item("gui.arsenalgraft.readiness.s5_strata", "gui.arsenalgraft.readiness.s5_strata.tip",
                            Math.min(6, inputs.seededSamples().size()), 6)
            );
            default -> {
                boolean axiomMet = endgameOrWorldPartCount >= 1;
                int megaCur = (inputs.coreReady() && inputs.coreStage() >= 5) || inputs.seededSamples().size() >= 8 ? 1 : 0;
                yield List.of(
                        item("gui.arsenalgraft.readiness.s6_relic", "gui.arsenalgraft.readiness.s6_relic.tip",
                                Math.min(1, countMatches(inputs.seededSamples(), S6_APEX_RELICS)), 1),
                        new CheckItem("gui.arsenalgraft.readiness.s6_axiom", "gui.arsenalgraft.readiness.s6_axiom.tip",
                                Math.min(1, endgameOrWorldPartCount), 1, axiomMet),
                        item("gui.arsenalgraft.readiness.s6_megastructure", "gui.arsenalgraft.readiness.s6_megastructure.tip",
                                megaCur, 1)
                );
            }
        };
    }

    public static ListTag toTag(List<CheckItem> items) {
        ListTag list = new ListTag();
        for (CheckItem item : items) list.add(item.save());
        return list;
    }

    public static List<CheckItem> fromSnapshot(CompoundTag snapshot) {
        ListTag raw = snapshot.getList("Readiness", Tag.TAG_COMPOUND);
        List<CheckItem> result = new ArrayList<>(raw.size());
        for (int i = 0; i < raw.size(); i++) {
            result.add(CheckItem.load(raw.getCompound(i)));
        }
        return result;
    }

    private static CheckItem item(String labelKey, String tipKey, int current, int target) {
        return new CheckItem(labelKey, tipKey, current, target, current >= target);
    }

    private static int countMatches(Set<ResourceLocation> seeded, Set<ResourceLocation> pool) {
        int matches = 0;
        for (ResourceLocation candidate : pool) {
            if (seeded.contains(candidate)) matches++;
        }
        return matches;
    }
}
