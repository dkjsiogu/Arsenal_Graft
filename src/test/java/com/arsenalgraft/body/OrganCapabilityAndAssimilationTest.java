package com.arsenalgraft.body;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.body.event.organ.MagicPhaseExtractMineOrgan;
import com.arsenalgraft.body.organ.AssimilatedMyelinBehavior;
import com.arsenalgraft.body.organ.BoneClutchBehavior;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.client.model.MountainItemRenderer;
import com.arsenalgraft.combat.CombatSurvivalScaling;
import com.arsenalgraft.component.impl.AttributeComponent;
import com.arsenalgraft.realm.HomeCreatorRuntime;
import com.arsenalgraft.rule.BodyRule;
import com.arsenalgraft.rule.RuleCondition;
import com.arsenalgraft.rule.RuleEngine;
import com.arsenalgraft.rule.RuleTrigger;
import com.arsenalgraft.support.McBootstrap;
import com.arsenalgraft.support.TemplateTestSupport;
import com.google.gson.JsonParser;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.zip.DeflaterOutputStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Wave H-R 纯净重构回归单测：
 * 反假指标红线、真实器官属性与标签校验、旧存档热迁移、独立同化容量、宿主扩容、家园造物主悬停与 H0 五项防回归。
 */
class OrganCapabilityAndAssimilationTest {

    private final List<ResourceLocation> registered = new ArrayList<>();

    @AfterEach
    void tearDown() {
        registered.forEach(ModificationRegistry::unregisterTemplate);
        registered.clear();
    }

    private ModificationTemplate reg(String path, SlotType slot, int maxInstall, String... tags) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("arsenalgraft_cap_test", path);
        var builder = ModificationTemplate.builder(id).slotType(slot).maxInstallCount(maxInstall);
        for (String tag : tags) builder.tag(tag);
        ModificationTemplate template = builder.build();
        ModificationRegistry.registerTemplate(template);
        registered.add(id);
        return template;
    }

    private ModificationTemplate regExact(ResourceLocation id, SlotType slot, String... tags) {
        var builder = ModificationTemplate.builder(id).slotType(slot).maxInstallCount(1);
        for (String tag : tags) builder.tag(tag);
        ModificationTemplate template = builder.build();
        ModificationRegistry.registerTemplate(template);
        registered.add(id);
        return template;
    }

    private static Map<String, ModificationTemplate> realTemplatesByPath() {
        return TemplateTestSupport.loadAllTemplates().stream()
                .collect(Collectors.toMap(t -> t.getId().getPath(), Function.identity()));
    }

    private ModificationTemplate regReal(Map<String, ModificationTemplate> all, String path) {
        ModificationTemplate tpl = all.get(path);
        assertNotNull(tpl, "Expected real template " + path);
        ModificationRegistry.registerTemplate(tpl);
        registered.add(tpl.getId());
        return tpl;
    }

    private static void assertAttr(ModificationTemplate template, String expectedAttrId,
                                   double expectedAmount, AttributeModifier.Operation expectedOp) {
        AttributeComponent attr = (AttributeComponent) template.getComponent(AttributeComponent.TYPE);
        assertNotNull(attr, template.getId() + " missing AttributeComponent");
        ResourceLocation target = ResourceLocation.parse(expectedAttrId);
        AttributeComponent.ModifierEntry matched = attr.getModifiers().stream()
                .filter(e -> e.attributeId().equals(target))
                .findFirst()
                .orElseThrow(() -> new AssertionError(template.getId() + " missing attribute " + expectedAttrId
                        + " (has " + attr.getModifiers() + ")"));
        assertEquals(expectedAmount, matched.amount(), 1e-6, template.getId() + " amount mismatch for " + expectedAttrId);
        assertEquals(expectedOp, matched.operation(), template.getId() + " op mismatch for " + expectedAttrId);
    }

    @Test
    void tenUnrelatedOrSensingOrgansGrantZeroFreeSurvivalOrWorldshapingPrivileges() {
        Map<String, ModificationTemplate> all = realTemplatesByPath();
        List<String> nonDefensive = List.of(
                "tidal_lung",
                "copper_whisker_array",
                "hunter_ear",
                "owl_eye",
                "speed_boost",
                "reinforced_arm",
                "mechanical_arm",
                "subdermal_pressure_membrane",
                "pneumatic_lung_sac",
                "wing_membrane_scapula"
        );
        List<InstalledModification> installed = new ArrayList<>();
        for (String id : nonDefensive) {
            ModificationTemplate tpl = regReal(all, id);
            InstalledModification mod = new InstalledModification(tpl);
            if ("tidal_lung".equals(id)) {
                mod.setAssimilated(true);
            }
            installed.add(mod);
        }

        assertEquals(CombatSurvivalScaling.GrowthStage.VANILLA, CombatSurvivalScaling.resolveStage(installed));
        assertEquals(0.0D, CombatSurvivalScaling.progressiveHealthBonus(installed), 1e-6);
        assertEquals(1.00D, CombatSurvivalScaling.incomingDamageScale(installed), 1e-6);
        assertFalse(OrganCapabilityResolver.canFieldReconstruct(installed));
        assertFalse(OrganCapabilityResolver.canBridge(installed, false));
        assertFalse(OrganCapabilityResolver.canPlatform(installed, false));
        assertFalse(OrganCapabilityResolver.canBiome(installed, false));

        // Real defensive / torso / vitality organs step up DR stages transparently (with 0 hidden HP bonus).
        InstalledModification ironhide = new InstalledModification(regReal(all, "ironhide_plating"));
        InstalledModification heart = new InstalledModification(regReal(all, "blood_pump_heart"));
        InstalledModification bulwark = new InstalledModification(regReal(all, "bulwark_core"));
        InstalledModification bastion = new InstalledModification(regReal(all, "bastion_resonator"));
        InstalledModification bloodBastion = new InstalledModification(regReal(all, "blood_bastion"));
        assertEquals(CombatSurvivalScaling.GrowthStage.EARLY_CYBERNETIC,
                CombatSurvivalScaling.resolveStage(List.of(ironhide)));
        assertEquals(CombatSurvivalScaling.GrowthStage.HIGH_ASSIMILATION,
                CombatSurvivalScaling.resolveStage(List.of(ironhide, heart, bulwark)));
        var fullTank = List.of(ironhide, heart, bulwark, bastion, bloodBastion);
        assertEquals(CombatSurvivalScaling.GrowthStage.ENDGAME_MEGASTRUCTURE,
                CombatSurvivalScaling.resolveStage(fullTank));
        assertEquals(0.65D, CombatSurvivalScaling.incomingDamageScale(fullTank), 1e-6);
        assertEquals(0.0D, CombatSurvivalScaling.progressiveHealthBonus(fullTank), 1e-6);
    }

    @Test
    void realOrganAttributesAndCapabilityTagsMatchContract() {
        Map<String, ModificationTemplate> all = realTemplatesByPath();

        // Mobility / step height / fall immunity
        assertAttr(all.get("speed_boost"), "minecraft:generic.step_height", 0.5, AttributeModifier.Operation.ADD_VALUE);
        assertAttr(all.get("ironhide_plating"), "minecraft:generic.step_height", 0.5, AttributeModifier.Operation.ADD_VALUE);
        assertAttr(all.get("void_wings"), "minecraft:generic.fall_damage_multiplier", -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        assertAttr(all.get("earth_vein_drill_spine"), "minecraft:generic.fall_damage_multiplier", -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);

        // Aquatic & reach (player.* scope preserved!)
        assertAttr(all.get("tidal_lung"), "minecraft:player.submerged_mining_speed", 0.80, AttributeModifier.Operation.ADD_VALUE);
        assertAttr(all.get("tidal_lung"), "minecraft:generic.water_movement_efficiency", 0.85, AttributeModifier.Operation.ADD_VALUE);
        assertAttr(all.get("reinforced_arm"), "minecraft:player.block_interaction_range", 1.0, AttributeModifier.Operation.ADD_VALUE);

        // High-tier torso/bastion & mechanical structural real panel HP
        assertAttr(all.get("arcane_warframe"), "minecraft:generic.max_health", 45.0, AttributeModifier.Operation.ADD_VALUE);
        assertAttr(all.get("heterograft_six_arms"), "minecraft:generic.max_health", 35.0, AttributeModifier.Operation.ADD_VALUE);
        assertAttr(all.get("blood_bastion"), "minecraft:generic.max_health", 50.0, AttributeModifier.Operation.ADD_VALUE);
        assertAttr(all.get("bastion_resonator"), "minecraft:generic.max_health", 35.0, AttributeModifier.Operation.ADD_VALUE);
        assertAttr(all.get("aether_phase_engine"), "minecraft:generic.max_health", 20.0, AttributeModifier.Operation.ADD_VALUE);
        assertAttr(all.get("momentum_loop_lattice"), "minecraft:generic.max_health", 25.0, AttributeModifier.Operation.ADD_VALUE);
        assertAttr(all.get("kinetic_resonator"), "minecraft:generic.max_health", 25.0, AttributeModifier.Operation.ADD_VALUE);
        assertTrue(((AttributeComponent) all.get("aether_phase_engine").getComponent(AttributeComponent.TYPE)).scalesWithLevel(),
                "aether_phase_engine chassis HP must scaleWithLevel");

        // Field reconstruction organs
        for (String id : List.of("neural_interface", "phantom_limb_loom", "variable_neural_stack")) {
            assertTrue(OrganCapabilityResolver.canFieldReconstruct(List.of(new InstalledModification(regReal(all, id)))),
                    id + " must enable field reconstruction");
        }

        // Exact worldshaper routing
        InstalledModification mountain = new InstalledModification(regReal(all, "mountain_compress"));
        assertTrue(OrganCapabilityResolver.canBridge(List.of(mountain), false));
        assertTrue(OrganCapabilityResolver.canPlatform(List.of(mountain), false));
        assertFalse(OrganCapabilityResolver.canBiome(List.of(mountain), false));

        InstalledModification pulverizer = new InstalledModification(regReal(all, "hydraulic_pulverizer"));
        assertFalse(OrganCapabilityResolver.canBridge(List.of(pulverizer), false));
        assertTrue(OrganCapabilityResolver.canPlatform(List.of(pulverizer), false));
        assertFalse(OrganCapabilityResolver.canBiome(List.of(pulverizer), false));

        InstalledModification rootWeave = new InstalledModification(regReal(all, "root_weave"));
        assertFalse(OrganCapabilityResolver.canBridge(List.of(rootWeave), false));
        assertFalse(OrganCapabilityResolver.canPlatform(List.of(rootWeave), false));
        assertTrue(OrganCapabilityResolver.canBiome(List.of(rootWeave), false));
        assertEquals(16, OrganCapabilityResolver.biomeSpan(List.of(rootWeave), false));

        // Biome span expands to 32 for 2 biome organs, assimilated biome organ, manifold lattice, or aether engine Lv3+
        InstalledModification sniffer = new InstalledModification(regReal(all, "sniffer_turbinate"));
        assertEquals(32, OrganCapabilityResolver.biomeSpan(List.of(rootWeave, sniffer), false));

        InstalledModification assimRoot = new InstalledModification(all.get("root_weave"));
        assimRoot.setAssimilated(true);
        assertEquals(32, OrganCapabilityResolver.biomeSpan(List.of(assimRoot), false));

        InstalledModification lattice = new InstalledModification(regReal(all, "arcane_manifold_lattice"));
        assertTrue(OrganCapabilityResolver.canBridge(List.of(lattice), false));
        assertTrue(OrganCapabilityResolver.canBiome(List.of(lattice), false));
        assertEquals(32, OrganCapabilityResolver.biomeSpan(List.of(lattice), false));

        ModificationTemplate engineTpl = regReal(all, "aether_phase_engine");
        InstalledModification engineLv2 = new InstalledModification(engineTpl);
        engineLv2.setLevel(2);
        assertEquals(16, OrganCapabilityResolver.biomeSpan(List.of(engineLv2), false));
        InstalledModification engineLv3 = new InstalledModification(engineTpl);
        engineLv3.setLevel(3);
        assertEquals(32, OrganCapabilityResolver.biomeSpan(List.of(engineLv3), false));
        InstalledModification engineLv5 = new InstalledModification(engineTpl);
        engineLv5.setLevel(5);
        assertTrue(engineLv5.attributeLevelScale() > 3.0D, "aether_phase_engine Lv5 must scale attribute HP");

        // aether_phase_time_field is non-levelable: Lv3 stays 16 (no unreachable Lv3 32x32 promise).
        InstalledModification timeField = new InstalledModification(regReal(all, "aether_phase_time_field"));
        timeField.setLevel(3);
        assertEquals(16, OrganCapabilityResolver.biomeSpan(List.of(timeField), false));

        // 3x extra_storage (CHEST economy) must stay VANILLA (1.00x DR), never granting free DR.
        ModificationTemplate extraStorage = regReal(all, "extra_storage");
        var storageList = List.of(
                new InstalledModification(extraStorage),
                new InstalledModification(extraStorage),
                new InstalledModification(extraStorage));
        assertEquals(CombatSurvivalScaling.GrowthStage.VANILLA, CombatSurvivalScaling.resolveStage(storageList));
        assertEquals(1.00D, CombatSurvivalScaling.incomingDamageScale(storageList), 1e-6);

        // ConquestStageReadiness ignores deactivated assimilated organs and rejects hunter_ear + variable_neural_stack.
        InstalledModification ear = new InstalledModification(regReal(all, "hunter_ear"));
        InstalledModification neuralStack = new InstalledModification(regReal(all, "variable_neural_stack"));
        var fakeCore = com.arsenalgraft.rift.conquest.ConquestStageReadiness.evaluate(3,
                new com.arsenalgraft.rift.conquest.ConquestStageReadiness.Inputs(
                        List.of(ear, neuralStack), java.util.Set.of(), 0, true, 3, 0));
        assertFalse(fakeCore.get(0).met(), "hunter_ear + variable_neural_stack must not pass S3 structural core");

        InstalledModification deactivatedAssim = new InstalledModification(regReal(all, "ironhide_plating"));
        deactivatedAssim.setAssimilated(true);
        deactivatedAssim.setActive(false);
        var inactiveAssimCheck = com.arsenalgraft.rift.conquest.ConquestStageReadiness.evaluate(3,
                new com.arsenalgraft.rift.conquest.ConquestStageReadiness.Inputs(
                        List.of(deactivatedAssim), java.util.Set.of(), 0, true, 3, 0));
        assertFalse(inactiveAssimCheck.get(0).met(), "Deactivated assimilated organ must not pass S3 readiness");
    }

    @Test
    void legacySaveHotMigrationBackfillsMissingAttributeComponentAndAppendsNewEntries() {
        McBootstrap.ensureBootstrap();
        var provider = McBootstrap.provider();
        Map<String, ModificationTemplate> all = realTemplatesByPath();

        ModificationTemplate speedBoost = all.get("speed_boost");
        ModificationRegistry.registerTemplate(speedBoost);
        registered.add(speedBoost.getId());

        // Case 1: Legacy instance with partial AttributeComponent (missing step_height & movement_efficiency)
        InstalledModification partial = new InstalledModification(speedBoost);
        CompoundTag partialTag = partial.serializeNBT(provider);
        ListTag comps = partialTag.getList("Components", Tag.TAG_COMPOUND);
        for (int i = 0; i < comps.size(); i++) {
            CompoundTag entry = comps.getCompound(i);
            if (AttributeComponent.TYPE.equals(entry.getString("Type"))) {
                ListTag mods = entry.getCompound("Data").getList("Modifiers", Tag.TAG_COMPOUND);
                while (mods.size() > 1) mods.remove(mods.size() - 1);
            }
        }
        InstalledModification migratedPartial = InstalledModification.deserializeNBT(provider, partialTag);
        assertNotNull(migratedPartial);
        AttributeComponent migratedAttr = (AttributeComponent) migratedPartial.getComponent(AttributeComponent.TYPE);
        assertNotNull(migratedAttr);
        assertTrue(migratedAttr.getModifiers().stream()
                .anyMatch(e -> e.attributeId().equals(ResourceLocation.withDefaultNamespace("generic.step_height"))));
        assertTrue(migratedAttr.getModifiers().stream()
                .anyMatch(e -> e.attributeId().equals(ResourceLocation.withDefaultNamespace("generic.movement_efficiency"))));

        // Case 2: Legacy instance completely missing AttributeComponent
        ModificationTemplate tidalLung = all.get("tidal_lung");
        ModificationRegistry.registerTemplate(tidalLung);
        registered.add(tidalLung.getId());
        InstalledModification bare = new InstalledModification(tidalLung);
        CompoundTag bareTag = bare.serializeNBT(provider);
        bareTag.put("Components", new ListTag());

        InstalledModification migratedBare = InstalledModification.deserializeNBT(provider, bareTag);
        assertNotNull(migratedBare);
        AttributeComponent backfilled = (AttributeComponent) migratedBare.getComponent(AttributeComponent.TYPE);
        assertNotNull(backfilled, "Legacy instance missing AttributeComponent must be backfilled from template");
        assertTrue(backfilled.getModifiers().stream()
                .anyMatch(e -> e.attributeId().equals(ResourceLocation.withDefaultNamespace("player.submerged_mining_speed"))));
    }

    @Test
    void assimilatedCapacityIsIndependentAndExpandsHostCapacity() {
        PlayerModificationData data = new PlayerModificationData();
        ModificationTemplate univ = reg("u_stack", SlotType.UNIVERSAL, 40);
        for (int i = 0; i < 30; i++) {
            assertNotNull(data.installModification(univ));
        }
        assertEquals(30, data.nonAssimilatedCount());
        assertNull(data.installModification(univ), "31st unassimilated mod must be blocked by maxModifications=30");

        InstalledModification first = data.getAllModifications().iterator().next();
        first.setAssimilated(true);
        assertFalse(data.canUninstallModification(first.getSlotId()), "Assimilated organ must remain non-uninstallable");
        assertEquals(29, data.nonAssimilatedCount());
        assertEquals(1, data.assimilatedCount());
        assertNotNull(data.installModification(univ), "After assimilation, 30th unassimilated mod must fit");

        BodyHostProfile base = BodyHostProfile.PLAYER;
        BodyHostProfile boosted = data.selectedBodyHostProfile();
        for (BodyResource resource : BodyResource.values()) {
            assertEquals(base.capacity(resource) + PlayerModificationData.HOST_CAPACITY_PER_ASSIMILATED,
                    boosted.capacity(resource));
        }

        ModificationTemplate assimUniv = reg("u_assim", SlotType.UNIVERSAL, 20);
        for (int i = 0; i < PlayerModificationData.MAX_ASSIMILATED - 1; i++) {
            InstalledModification m = new InstalledModification(assimUniv);
            m.setAssimilated(true);
            assertNotNull(data.installExisting(m));
        }
        assertEquals(PlayerModificationData.MAX_ASSIMILATED, data.assimilatedCount());
        InstalledModification overflow = new InstalledModification(assimUniv);
        overflow.setAssimilated(true);
        assertNull(data.installExisting(overflow), "11th assimilated mod must be blocked by MAX_ASSIMILATED");
    }

    @Test
    void h0CounterWingShearDoesNotTriggerPhaseExtractMine() {
        ModificationTemplate wing = regExact(
                ResourceLocation.fromNamespaceAndPath("arsenalgraft", "counter_wing_shear"),
                SlotType.BACK, "mobility", "arcane", "counter_graft", "wing_shear");
        assertFalse(MagicPhaseExtractMineOrgan.canPhaseExtract(List.of(new InstalledModification(wing))));

        ModificationTemplate extractor = regExact(
                MagicPhaseExtractMineOrgan.ARCANE_EXTRACTOR_ID,
                SlotType.HEAD, "arcane", "economy");
        assertTrue(MagicPhaseExtractMineOrgan.canPhaseExtract(List.of(new InstalledModification(extractor))));

        ModificationTemplate tagged = reg("custom_phase_miner", SlotType.HEAD, 1,
                MagicPhaseExtractMineOrgan.PHASE_EXTRACT_TAG);
        assertTrue(MagicPhaseExtractMineOrgan.canPhaseExtract(List.of(new InstalledModification(tagged))));
        assertTrue(RuleEngine.isCounterGraftRule(new BodyRule(
                wing.getId(), 0, 0, RuleTrigger.damage(RuleTrigger.DamageDirection.TAKEN),
                RuleCondition.ALWAYS, List.of())));
        assertFalse(RuleEngine.isCounterGraftRule(new BodyRule(
                extractor.getId(), 0, 0, RuleTrigger.damage(RuleTrigger.DamageDirection.TAKEN),
                RuleCondition.ALWAYS, List.of())));
    }

    @Test
    void h0MountainCompressDeclaresConsumesAndRendererDecodesBothCompressionFormats() throws Exception {
        Path root = Path.of(System.getProperty("arsenalgraft.projectDir", "")).toAbsolutePath();
        String jsonText = Files.readString(
                root.resolve("src/main/resources/data/arsenalgraft/arsenal_modifications/mountain_compress.json"),
                StandardCharsets.UTF_8);
        var consumes = JsonParser.parseString(jsonText).getAsJsonObject()
                .getAsJsonObject("body").getAsJsonArray("consumes");
        assertNotNull(consumes);
        assertTrue(consumes.toString().contains("arsenalgraft:compressed_structure"));

        CompoundTag sample = new CompoundTag();
        sample.putInt("count", 42);
        sample.putString("label", "wave_hr");
        ByteArrayOutputStream gzipOut = new ByteArrayOutputStream();
        NbtIo.writeCompressed(sample, gzipOut);
        CompoundTag decodedNew = MountainItemRenderer.decodeMountainNbt(gzipOut.toByteArray());
        assertNotNull(decodedNew);
        assertEquals(42, decodedNew.getInt("count"));

        ByteArrayOutputStream doubleOut = new ByteArrayOutputStream();
        try (DeflaterOutputStream dos = new DeflaterOutputStream(doubleOut)) {
            dos.write(gzipOut.toByteArray());
        }
        CompoundTag decodedLegacy = MountainItemRenderer.decodeMountainNbt(doubleOut.toByteArray());
        assertNotNull(decodedLegacy);
        assertEquals(42, decodedLegacy.getInt("count"));
        assertNull(MountainItemRenderer.decodeMountainNbt(new byte[]{1, 2, 3, 4}));
    }

    @Test
    void h0MyelinSkipsAssimilatedAndBoneClutchAndSurgeryRitualContractsHold() {
        ModificationTemplate internal = reg("myelin_internal", SlotType.INTERNAL, 5);
        InstalledModification normal = new InstalledModification(internal);
        InstalledModification assimilated = new InstalledModification(internal);
        assimilated.setAssimilated(true);
        InstalledModification inactive = new InstalledModification(internal);
        inactive.setActive(false);
        assertEquals(1, AssimilatedMyelinBehavior.countInternalOrgans(List.of(normal, assimilated, inactive)));

        assertEquals(ResourceLocation.fromNamespaceAndPath("arsenalgraft", "bone_clutch"),
                BoneClutchBehavior.CLUTCH_MODIFIER_ID);
        assertEquals(40, ClinicalSurgeryRitual.SYNC_PULSE_TICKS);
        assertEquals(1.0D, ClinicalSurgeryRitual.postOpDampeningFactor(ClinicalSurgeryRitual.POST_OP_DURATION_TICKS), 1e-6);
        assertEquals(0.0D, ClinicalSurgeryRitual.postOpDampeningFactor(0), 1e-6);
    }

    @Test
    void inactiveArcaneExtractorDoesNotTriggerPhaseExtractMine() {
        ModificationTemplate extractor = regExact(
                MagicPhaseExtractMineOrgan.ARCANE_EXTRACTOR_ID,
                SlotType.HEAD, "arcane", "economy");
        InstalledModification inactive = new InstalledModification(extractor);
        inactive.setActive(false);
        assertFalse(MagicPhaseExtractMineOrgan.canPhaseExtract(List.of(inactive)));
    }

    @Test
    void homeHoverPredicateAndDeserializationClampsEnforceSafety() {
        assertTrue(HomeCreatorRuntime.shouldGrantHomeHover(true, false, false, true));
        assertTrue(HomeCreatorRuntime.shouldGrantHomeHover(true, false, false, true, false));
        assertTrue(HomeCreatorRuntime.shouldGrantHomeHover(true, false, false, true, true),
                "HOME hover must coexist independently with other flight grants like Void Wings");
        assertFalse(HomeCreatorRuntime.shouldGrantHomeHover(false, false, false, true, false));
        assertFalse(HomeCreatorRuntime.shouldGrantHomeHover(true, true, false, true, false));
        assertFalse(HomeCreatorRuntime.shouldGrantHomeHover(true, false, true, true, false));
        assertFalse(HomeCreatorRuntime.shouldGrantHomeHover(true, false, false, false, false));

        assertSame(BodyHostProfile.PLAYER, BodyHostProfile.PLAYER.withAssimilationBonus(0));

        McBootstrap.ensureBootstrap();
        var provider = McBootstrap.provider();
        ModificationTemplate t = reg("nbt_clamp", SlotType.UNIVERSAL, 20);
        CompoundTag root = new CompoundTag();
        root.putInt("MaxModifications", 9999);
        ListTag list = new ListTag();
        for (int i = 0; i < PlayerModificationData.MAX_ASSIMILATED + 3; i++) {
            InstalledModification m = new InstalledModification(t);
            m.setAssimilated(true);
            list.add(m.serializeNBT(provider));
        }
        list.add(list.getCompound(0).copy());
        root.put("InstalledModifications", list);

        PlayerModificationData restored = new PlayerModificationData();
        restored.deserializeNBT(provider, root);
        assertEquals(128, restored.getMaxModifications());
        assertEquals(PlayerModificationData.MAX_ASSIMILATED, restored.assimilatedCount());
        assertEquals(PlayerModificationData.MAX_ASSIMILATED, restored.getInstalledCount());
    }

    @Test
    void modificationSyncAndRegistryWireHomeCreatorRuntimeRefresh() throws Exception {
        Path root = Path.of(System.getProperty("arsenalgraft.projectDir", "")).toAbsolutePath();
        String syncSrc = Files.readString(
                root.resolve("src/main/java/com/arsenalgraft/network/ModificationDataSync.java"),
                StandardCharsets.UTF_8);
        String regSrc = Files.readString(
                root.resolve("src/main/java/com/arsenalgraft/api/ModificationRegistry.java"),
                StandardCharsets.UTF_8);
        assertTrue(syncSrc.contains("HomeCreatorRuntime.refreshHomeHover(player)"),
                "ModificationDataSync.sync must refresh HomeCreatorRuntime immediately");
        assertTrue(regSrc.contains("HomeCreatorRuntime.refreshHomeHover(serverPlayer)"),
                "ModificationRegistry.syncAfterMutation must refresh HomeCreatorRuntime immediately");
    }
}
