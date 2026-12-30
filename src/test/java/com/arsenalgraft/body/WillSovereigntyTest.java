package com.arsenalgraft.body;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationRegistry;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.body.WillSovereignty.WillTier;
import com.arsenalgraft.body.event.organ.MagicPhaseExtractMineOrgan;
import com.arsenalgraft.body.organ.AssimilatedMyelinBehavior;
import com.arsenalgraft.body.organ.BoneClutchBehavior;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.client.model.MountainItemRenderer;
import com.arsenalgraft.rule.BodyRule;
import com.arsenalgraft.rule.RuleCondition;
import com.arsenalgraft.rule.RuleEngine;
import com.arsenalgraft.rule.RuleTrigger;
import com.google.gson.JsonParser;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.DeflaterOutputStream;

import static org.junit.jupiter.api.Assertions.*;

/** Wave H0 & H1 回归单测：意志主权阶梯、同化容量独立、宿主扩容与 5 项 P0 地雷清零。 */
class WillSovereigntyTest {

    private final List<ResourceLocation> registered = new ArrayList<>();

    @AfterEach
    void tearDown() {
        registered.forEach(ModificationRegistry::unregisterTemplate);
        registered.clear();
    }

    private ModificationTemplate reg(String path, SlotType slot, int maxInstall, String... tags) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("arsenalgraft_will_test", path);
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

    @Test
    void depthFormulaAndFiveTierBoundaries() {
        assertEquals(WillTier.TIER_0, WillTier.forDepth(0));
        assertEquals(WillTier.TIER_1, WillTier.forDepth(1));
        assertEquals(WillTier.TIER_1, WillTier.forDepth(3));
        assertEquals(WillTier.TIER_2, WillTier.forDepth(4));
        assertEquals(WillTier.TIER_2, WillTier.forDepth(8));
        assertEquals(WillTier.TIER_3, WillTier.forDepth(9));
        assertEquals(WillTier.TIER_3, WillTier.forDepth(15));
        assertEquals(WillTier.TIER_4, WillTier.forDepth(16));
        assertEquals(WillTier.TIER_4, WillTier.forDepth(40));

        assertFalse(WillTier.TIER_2.fieldReconstruct());
        assertTrue(WillTier.TIER_3.fieldReconstruct());
        assertFalse(WillTier.TIER_3.homeHover());
        assertTrue(WillTier.TIER_4.homeHover());

        assertEquals(0, WillTier.TIER_0.axiomSlots());
        assertEquals(1, WillTier.TIER_1.axiomSlots());
        assertEquals(2, WillTier.TIER_2.axiomSlots());
        assertEquals(3, WillTier.TIER_3.axiomSlots());
        assertEquals(3, WillTier.TIER_4.axiomSlots());

        // D = N + 2*A (only active mods with live templates count)
        ModificationTemplate t1 = reg("t1", SlotType.INTERNAL, 1);
        ModificationTemplate t2 = reg("t2", SlotType.INTERNAL, 1);
        ModificationTemplate t3 = reg("t3", SlotType.HEAD, 1);
        InstalledModification m1 = new InstalledModification(t1);
        m1.setAssimilated(true); // active + assimilated => +1 + 2 = 3
        InstalledModification m2 = new InstalledModification(t2);
        m2.setActive(false); // inactive => 0
        InstalledModification m3 = new InstalledModification(t3); // active => 1
        var snap = WillSovereignty.compute(List.of(m1, m2, m3));
        assertEquals(2, snap.activeCount());
        assertEquals(1, snap.assimilatedCount());
        assertEquals(4, snap.depth());
        assertEquals(WillTier.TIER_2, snap.tier());
        assertEquals(WillTier.TIER_3, snap.nextTier());
        assertEquals(5, snap.depthToNext());
    }

    @Test
    void complementDeltaNeverDowngradesExternalValues() {
        assertEquals(0.5D, WillSovereignty.complementDelta(0.6D, 1.1D), 1e-6);
        assertEquals(0.0D, WillSovereignty.complementDelta(2.0D, 1.1D), 1e-6);
        assertEquals(0.0D, WillSovereignty.complementDelta(1.1D, 1.1D), 1e-6);
        assertEquals(0.8D, WillSovereignty.complementDelta(0.2D, 1.0D), 1e-6);
        assertEquals(0.0D, WillSovereignty.complementDelta(1.5D, 1.0D), 1e-6);
    }

    @Test
    void assimilatedCapacityIsIndependentAndExpandsHostCapacity() {
        PlayerModificationData data = new PlayerModificationData();
        // Fill 30 non-assimilated UNIVERSAL items (base capacity = 30? Use INTERNAL/UNIVERSAL mix).
        ModificationTemplate univ = reg("u_stack", SlotType.UNIVERSAL, 40);
        for (int i = 0; i < 30; i++) {
            assertNotNull(data.installModification(univ));
        }
        assertEquals(30, data.nonAssimilatedCount());
        assertNull(data.installModification(univ), "31st unassimilated mod must be blocked by maxModifications=30");

        // Assimilate one existing mod -> frees non-assimilated slot & keeps uninstall blocked.
        InstalledModification first = data.getAllModifications().iterator().next();
        first.setAssimilated(true);
        assertFalse(data.canUninstallModification(first.getSlotId()), "Assimilated organ must remain non-uninstallable");
        assertEquals(29, data.nonAssimilatedCount());
        assertEquals(1, data.assimilatedCount());
        assertNotNull(data.installModification(univ), "After assimilation, 30th unassimilated mod must fit");

        // Host capacity boosted by +2 per active assimilated organ across all 4 resources.
        BodyHostProfile base = BodyHostProfile.PLAYER;
        BodyHostProfile boosted = data.selectedBodyHostProfile();
        for (BodyResource resource : BodyResource.values()) {
            assertEquals(base.capacity(resource) + 2, boosted.capacity(resource));
        }

        // Independent MAX_ASSIMILATED = 10 ceiling.
        ModificationTemplate assimUniv = reg("u_assim", SlotType.UNIVERSAL, 20);
        for (int i = 0; i < WillSovereignty.MAX_ASSIMILATED - 1; i++) {
            InstalledModification m = new InstalledModification(assimUniv);
            m.setAssimilated(true);
            assertNotNull(data.installExisting(m));
        }
        assertEquals(WillSovereignty.MAX_ASSIMILATED, data.assimilatedCount());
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
        sample.putString("label", "wave_h");
        ByteArrayOutputStream gzipOut = new ByteArrayOutputStream();
        NbtIo.writeCompressed(sample, gzipOut);
        byte[] singleLayerGzip = gzipOut.toByteArray();
        CompoundTag decodedNew = MountainItemRenderer.decodeMountainNbt(singleLayerGzip);
        assertNotNull(decodedNew);
        assertEquals(42, decodedNew.getInt("count"));
        assertEquals("wave_h", decodedNew.getString("label"));

        ByteArrayOutputStream doubleOut = new ByteArrayOutputStream();
        try (DeflaterOutputStream dos = new DeflaterOutputStream(doubleOut)) {
            dos.write(singleLayerGzip);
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
    void progressToNextClampsAndZeroDepthMatchesMortal() {
        var zero = WillSovereignty.compute(List.of());
        assertEquals(0, zero.depth());
        assertEquals(WillTier.TIER_0, zero.tier());
        assertEquals(WillTier.TIER_1, zero.nextTier());
        assertEquals(1, zero.depthToNext());
        assertEquals(0.0F, zero.progressToNext(), 1e-6F);

        ModificationTemplate t = reg("prog_t", SlotType.UNIVERSAL, 20);
        List<InstalledModification> many = new ArrayList<>();
        for (int i = 0; i < 16; i++) many.add(new InstalledModification(t));
        var max = WillSovereignty.compute(many);
        assertEquals(WillTier.TIER_4, max.tier());
        assertNull(max.nextTier());
        assertEquals(0, max.depthToNext());
        assertEquals(1.0F, max.progressToNext(), 1e-6F);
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
    void applyAssimilationCapacityLeavesBaseUntouchedWhenZeroAssimilated() {
        ModificationTemplate internal = reg("cap_test", SlotType.INTERNAL, 2);
        InstalledModification normal = new InstalledModification(internal);
        InstalledModification inactiveAssim = new InstalledModification(internal);
        inactiveAssim.setAssimilated(true);
        inactiveAssim.setActive(false);
        assertSame(BodyHostProfile.PLAYER,
                WillSovereignty.applyAssimilationCapacity(BodyHostProfile.PLAYER, List.of(normal, inactiveAssim)));
    }

    @Test
    void homeHoverPredicateAndDeserializationClampsEnforceSafety() {
        // Pure hover grant predicate never checks mayfly so it never drops players on tick 20.
        assertTrue(WillUnboundRuntime.shouldGrantHomeHover(true, true, false, false, true, false));
        assertFalse(WillUnboundRuntime.shouldGrantHomeHover(false, true, false, false, true, false));
        assertFalse(WillUnboundRuntime.shouldGrantHomeHover(true, false, false, false, true, false));
        assertFalse(WillUnboundRuntime.shouldGrantHomeHover(true, true, true, false, true, false));
        assertFalse(WillUnboundRuntime.shouldGrantHomeHover(true, true, false, true, true, false));
        assertFalse(WillUnboundRuntime.shouldGrantHomeHover(true, true, false, false, false, false));
        assertFalse(WillUnboundRuntime.shouldGrantHomeHover(true, true, false, false, true, true));

        // Corrupt NBT clamps maxModifications into [1, 128] and caps assimilated entries at MAX_ASSIMILATED.
        com.arsenalgraft.support.McBootstrap.ensureBootstrap();
        var provider = com.arsenalgraft.support.McBootstrap.provider();
        ModificationTemplate t = reg("nbt_clamp", SlotType.UNIVERSAL, 20);
        CompoundTag root = new CompoundTag();
        root.putInt("MaxModifications", 9999);
        net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
        for (int i = 0; i < WillSovereignty.MAX_ASSIMILATED + 3; i++) {
            InstalledModification m = new InstalledModification(t);
            m.setAssimilated(true);
            list.add(m.serializeNBT(provider));
        }
        // Append a duplicate slotId entry to verify deduplication.
        list.add(list.getCompound(0).copy());
        root.put("InstalledModifications", list);

        PlayerModificationData restored = new PlayerModificationData();
        restored.deserializeNBT(provider, root);
        assertEquals(128, restored.getMaxModifications());
        assertEquals(WillSovereignty.MAX_ASSIMILATED, restored.assimilatedCount());
        assertEquals(WillSovereignty.MAX_ASSIMILATED, restored.getInstalledCount());
    }

    @Test
    void modificationSyncAndRegistryWireWillUnboundRuntimeRefresh() throws Exception {
        Path root = Path.of(System.getProperty("arsenalgraft.projectDir", "")).toAbsolutePath();
        String syncSrc = Files.readString(
                root.resolve("src/main/java/com/arsenalgraft/network/ModificationDataSync.java"),
                StandardCharsets.UTF_8);
        String regSrc = Files.readString(
                root.resolve("src/main/java/com/arsenalgraft/api/ModificationRegistry.java"),
                StandardCharsets.UTF_8);
        assertTrue(syncSrc.contains("WillUnboundRuntime.refresh(player)"),
                "ModificationDataSync.sync must refresh WillUnboundRuntime immediately");
        assertTrue(regSrc.contains("WillUnboundRuntime.refresh(serverPlayer)"),
                "ModificationRegistry.syncAfterMutation must refresh WillUnboundRuntime immediately");
    }
}
