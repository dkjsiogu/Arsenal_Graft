package com.arsenalgraft.equipment;

import com.arsenalgraft.api.GraftTier;
import com.arsenalgraft.rift.RiftRitualRoute;
import com.arsenalgraft.rift.conquest.MaterialPayment;
import com.arsenalgraft.support.McBootstrap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.neoforged.neoforge.event.ItemAttributeModifierEvent;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 装备实例、报价边界、外部组件与实际属性事件共用的回归。 */
class EquipmentGraftTest {
    @Test
    void upgradesAndRepairKeepIdentityAndOtherComponentsAcrossItemSave() {
        McBootstrap.ensureBootstrap();
        ItemStack original = new ItemStack(Items.IRON_SWORD);
        original.set(DataComponents.CUSTOM_NAME, Component.literal("旧伙伴"));
        CompoundTag foreign = new CompoundTag(); foreign.putString("OtherModOwner", "retained");
        original.set(DataComponents.CUSTOM_DATA, CustomData.of(foreign));
        original.setDamageValue(125);
        ItemStack first = EquipmentGraft.apply(original, EquipmentGraft.quote(original, RiftRitualRoute.MECHANICAL, false));
        assertNotNull(first);
        assertNull(EquipmentGraft.read(original));
        var identity = EquipmentGraft.read(first).id();
        double worn = first.getDamageValue() / (double) first.getMaxDamage();
        var upgraded = EquipmentGraft.apply(first, EquipmentGraft.quote(first, RiftRitualRoute.MECHANICAL, false));
        assertEquals(identity, EquipmentGraft.read(upgraded).id());
        assertEquals(worn, upgraded.getDamageValue() / (double) upgraded.getMaxDamage(), 0.002);
        assertEquals(original.get(DataComponents.CUSTOM_NAME), upgraded.get(DataComponents.CUSTOM_NAME));
        assertEquals("retained", upgraded.get(DataComponents.CUSTOM_DATA).copyTag().getString("OtherModOwner"));
        ItemStack restored = ItemStack.parse(McBootstrap.provider(), upgraded.save(McBootstrap.provider())).orElseThrow();
        assertTrue(ItemStack.matches(upgraded, restored));
        var repaired = EquipmentGraft.apply(restored, EquipmentGraft.quote(restored, RiftRitualRoute.MECHANICAL, true));
        assertEquals(identity, EquipmentGraft.read(repaired).id());
        assertEquals(0, repaired.getDamageValue());
        assertFalse(MaterialPayment.fungible(repaired), "已改造的物品不能折入普通材料余额");
    }

    @Test
    void attributeEventKeepsForeignModifiersAndDoesNotStackRepeatedQueries() {
        McBootstrap.ensureBootstrap();
        ItemStack sword = new ItemStack(Items.IRON_SWORD);
        var foreignId = ResourceLocation.parse("other_mod:blade");
        var original = ItemAttributeModifiers.builder()
                .add(Attributes.ATTACK_DAMAGE, new AttributeModifier(foreignId, 10, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .add(Attributes.LUCK, new AttributeModifier(foreignId, 2, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND).build();
        sword.set(DataComponents.ATTRIBUTE_MODIFIERS, original);
        var upgraded = EquipmentGraft.apply(sword, EquipmentGraft.quote(sword, RiftRitualRoute.FLESH, false));
        var event = new ItemAttributeModifierEvent(upgraded, original);
        EquipmentGraftEvents.attributes(event);
        assertTrue(event.getModifiers().containsAll(original.modifiers()));
        double bonus = event.getModifiers().stream().filter(entry -> entry.attribute().equals(Attributes.ATTACK_DAMAGE)
                && !entry.modifier().id().equals(foreignId)).mapToDouble(entry -> entry.modifier().amount()).sum();
        assertEquals(1.5, bonus, 1e-6);
        var once = event.build();
        EquipmentGraftEvents.attributes(event);
        assertEquals(once, event.build());
        assertEquals(original, upgraded.get(DataComponents.ATTRIBUTE_MODIFIERS));
        assertEquals(5, EquipmentGraftEvents.scaledWear(500, 2000));
        assertEquals(1, EquipmentGraftEvents.scaledWear(500, 14000));
        assertEquals(0, EquipmentGraftEvents.scaledWear(0, 14000));
        assertEquals(0.5F, EquipmentGraftEvents.scaledWear(0.5F, 14000));
        assertEquals(5, EquipmentGraftEvents.scaledWear(5, 20));
    }

    @Test
    void staleQuotesUnsupportedItemsAndLevelSkipsCannotMutateEquipment() {
        McBootstrap.ensureBootstrap();
        assertNull(EquipmentGraft.quote(new ItemStack(Items.STONE), RiftRitualRoute.MAGIC, false));
        ItemStack armor = new ItemStack(Items.IRON_CHESTPLATE);
        assertNull(EquipmentGraft.quote(armor, RiftRitualRoute.MAGIC, true));
        var first = EquipmentGraft.quote(armor, RiftRitualRoute.MAGIC, false);
        assertNull(EquipmentGraft.apply(armor, new EquipmentGraft.Quote(first.route(), 6, first.materials(), GraftTier.BASIC, 0, false)));
        armor = EquipmentGraft.apply(armor, first);
        assertNull(EquipmentGraft.apply(armor, first));
        assertEquals(RiftRitualRoute.MAGIC, EquipmentGraft.quote(armor, RiftRitualRoute.MECHANICAL, false).route());
        var id = EquipmentGraft.read(armor).id();
        while (EquipmentGraft.read(armor).level() < EquipmentGraft.MAX_LEVEL)
            armor = EquipmentGraft.apply(armor, EquipmentGraft.quote(armor, RiftRitualRoute.MAGIC, false));
        assertNull(EquipmentGraft.quote(armor, RiftRitualRoute.MAGIC, false));
        assertEquals(id, EquipmentGraft.read(armor).id());
    }

    @Test
    void supportsShieldAndToolsFreeReforgeWithoutRepairAndAxiomsWithUnbreakable() {
        McBootstrap.ensureBootstrap();
        assertTrue(EquipmentGraft.eligible(new ItemStack(Items.SHIELD)));
        assertTrue(EquipmentGraft.eligible(new ItemStack(Items.DIAMOND_PICKAXE)));
        assertTrue(EquipmentGraft.eligible(new ItemStack(Items.IRON_AXE)));
        assertTrue(EquipmentGraft.eligible(new ItemStack(Items.SHEARS)));

        ItemStack pick = new ItemStack(Items.IRON_PICKAXE);
        pick.setDamageValue(100);
        ItemStack graftedPick = EquipmentGraft.apply(pick, EquipmentGraft.quote(pick, RiftRitualRoute.MECHANICAL, false));
        assertNotNull(graftedPick);
        assertEquals(1.15F, EquipmentGraftEvents.computeBreakSpeed(1.0F, graftedPick, true), 1e-4F);

        var origId = EquipmentGraft.read(graftedPick).id();
        double wearBefore = graftedPick.getDamageValue() / (double) graftedPick.getMaxDamage();
        ItemStack reforged = EquipmentGraft.reforgeRoute(graftedPick, RiftRitualRoute.MAGIC);
        assertNotNull(reforged);
        assertEquals(origId, EquipmentGraft.read(reforged).id());
        assertEquals(RiftRitualRoute.MAGIC, EquipmentGraft.read(reforged).route());
        assertEquals(wearBefore, reforged.getDamageValue() / (double) reforged.getMaxDamage(), 1e-6);
        assertNull(EquipmentGraft.reforgeRoute(reforged, RiftRitualRoute.MAGIC));

        ItemStack withBreaker = EquipmentGraft.toggleAxiom(reforged, EquipmentAxiom.OMNI_BREAKER, 1);
        assertNotNull(withBreaker);
        assertEquals(List.of(EquipmentAxiom.OMNI_BREAKER), EquipmentGraft.readAxioms(withBreaker));
        assertNull(EquipmentGraft.toggleAxiom(withBreaker, EquipmentAxiom.CRESCENT_WAVE, 1), "Slot cap enforced");
        assertEquals(1.15F * 1.80F, EquipmentGraftEvents.computeBreakSpeed(1.0F, withBreaker, true), 1e-4F);
        assertEquals(1.15F, EquipmentGraftEvents.computeBreakSpeed(1.0F, withBreaker, true, false), 1e-4F,
                "Dormant OMNI_BREAKER keeps base tool speed only");

        ItemStack sword = EquipmentGraft.apply(new ItemStack(Items.IRON_SWORD),
                EquipmentGraft.quote(new ItemStack(Items.IRON_SWORD), RiftRitualRoute.MECHANICAL, false));
        sword = EquipmentGraft.toggleAxiom(sword, EquipmentAxiom.OMNI_BREAKER, 1);
        assertEquals(3.0F * 1.80F, EquipmentGraftEvents.computeBreakSpeed(1.0F, sword, false), 1e-4F);

        // Upgrade to Lv2 to unlock the 2nd axiom slot & ETERNAL_EDGE.
        ItemStack lv2Pick = EquipmentGraft.apply(withBreaker, EquipmentGraft.quote(withBreaker, RiftRitualRoute.MAGIC, false));
        assertEquals(2, EquipmentGraft.maxAxiomSlots(lv2Pick));
        ItemStack eternal = EquipmentGraft.toggleAxiom(lv2Pick, EquipmentAxiom.ETERNAL_EDGE, 2);
        assertNotNull(eternal);
        assertTrue(eternal.has(DataComponents.UNBREAKABLE));
        assertEquals(0, eternal.getDamageValue());
        ItemStack reverted = EquipmentGraft.toggleAxiom(eternal, EquipmentAxiom.ETERNAL_EDGE, 2);
        assertNotNull(reverted);
        assertFalse(reverted.has(DataComponents.UNBREAKABLE));
        assertEquals(1, EquipmentGraft.readAxioms(reverted).size());

        // Codec round-trip for EquipmentAxiomPacket
        var buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        var pkt = com.arsenalgraft.network.EquipmentAxiomPacket.toggleAxiom(7, origId, EquipmentAxiom.CRESCENT_WAVE);
        com.arsenalgraft.network.EquipmentAxiomPacket.STREAM_CODEC.encode(buf, pkt);
        assertEquals(pkt, com.arsenalgraft.network.EquipmentAxiomPacket.STREAM_CODEC.decode(buf));
        buf.release();
    }

    @Test
    void axiomSlotsTrackEquipmentLevelAndReadTrimsIllegalOverflow() {
        McBootstrap.ensureBootstrap();
        assertEquals(0, EquipmentGraft.maxAxiomSlots(0));
        assertEquals(1, EquipmentGraft.maxAxiomSlots(1));
        assertEquals(2, EquipmentGraft.maxAxiomSlots(2));
        assertEquals(3, EquipmentGraft.maxAxiomSlots(3));
        assertEquals(3, EquipmentGraft.maxAxiomSlots(6));

        ItemStack sword = EquipmentGraft.apply(new ItemStack(Items.IRON_SWORD),
                EquipmentGraft.quote(new ItemStack(Items.IRON_SWORD), RiftRitualRoute.MECHANICAL, false));
        // Direct toggleAxiom guard rejects over-cap and under-level inscriptions even if caller passes maxSlots=3.
        assertNull(EquipmentGraft.toggleAxiom(sword, EquipmentAxiom.ETERNAL_EDGE, 3),
                "ETERNAL_EDGE must be rejected on Lv1 inside toggleAxiom");
        ItemStack withOne = EquipmentGraft.toggleAxiom(sword, EquipmentAxiom.CRESCENT_WAVE, 3);
        assertNotNull(withOne);
        assertNull(EquipmentGraft.toggleAxiom(withOne, EquipmentAxiom.SHATTER_IMPACT, 3),
                "2nd axiom must be rejected on Lv1 inside toggleAxiom");

        // Inject legacy/corrupt Lv1 NBT containing ETERNAL_EDGE (EternalOwned=true, PreEternalDamage=45) + 2nd axiom.
        CompoundTag root = withOne.get(DataComponents.CUSTOM_DATA).copyTag();
        CompoundTag imprintTag = root.getCompound("ArsenalGraftEquipment");
        net.minecraft.nbt.ListTag legacyAxioms = new net.minecraft.nbt.ListTag();
        legacyAxioms.add(net.minecraft.nbt.StringTag.valueOf("eternal_edge"));
        legacyAxioms.add(net.minecraft.nbt.StringTag.valueOf("crescent_wave"));
        legacyAxioms.add(net.minecraft.nbt.StringTag.valueOf("shatter_impact"));
        imprintTag.put("Axioms", legacyAxioms);
        imprintTag.putBoolean("EternalOwned", true);
        imprintTag.putInt("PreEternalDamage", 45);
        root.put("ArsenalGraftEquipment", imprintTag);
        withOne.set(DataComponents.CUSTOM_DATA, CustomData.of(root));
        withOne.set(DataComponents.UNBREAKABLE, new net.minecraft.world.item.component.Unbreakable(true));
        assertEquals(List.of(EquipmentAxiom.CRESCENT_WAVE), EquipmentGraft.readAxioms(withOne),
                "readV2 must filter out under-level ETERNAL_EDGE and trim excess axioms");

        // Reconcile (and reforge / upgrade) on legacy Lv1 item strips mod-owned UNBREAKABLE and restores damage=45.
        ItemStack reforgedLegacy = EquipmentGraft.reforgeRoute(withOne, RiftRitualRoute.MAGIC);
        assertNotNull(reforgedLegacy);
        assertFalse(reforgedLegacy.has(DataComponents.UNBREAKABLE));
        assertEquals(45, reforgedLegacy.getDamageValue());
        assertTrue(EquipmentGraft.reconcileEternalEdge(withOne, null));
        assertFalse(withOne.has(DataComponents.UNBREAKABLE));
        assertEquals(45, withOne.getDamageValue());

        assertFalse(EquipmentAxiom.hasMatchingOrgan(List.of(), EquipmentAxiom.OMNI_BREAKER));
        assertFalse(EquipmentAxiom.hasMatchingOrgan(List.of(), EquipmentAxiom.ETERNAL_EDGE));
        assertFalse(EquipmentAxiom.hasMatchingOrgan(List.of(), EquipmentAxiom.CRESCENT_WAVE));
        assertFalse(EquipmentAxiom.hasMatchingOrgan(List.of(), EquipmentAxiom.CRIMSON_SIPHON));
        assertFalse(EquipmentAxiom.hasMatchingOrgan(List.of(), EquipmentAxiom.VOID_GRAVITY));
        assertFalse(EquipmentAxiom.hasMatchingOrgan(List.of(), EquipmentAxiom.SHATTER_IMPACT));

        var sensor = com.arsenalgraft.api.ModificationTemplate.builder(
                ResourceLocation.fromNamespaceAndPath("arsenalgraft_ax_test", "sensor_only"))
                .slotType(com.arsenalgraft.api.SlotType.HEAD).tag("sensing")
                .bodyProfile(new com.arsenalgraft.body.ModificationBodyProfile(
                        com.arsenalgraft.body.BodyRoute.HYBRID, com.arsenalgraft.body.BodyStage.EARLY,
                        com.arsenalgraft.body.BodyOrganRole.SENSOR,
                        java.util.Map.of(), java.util.Map.of(), List.of(), List.of()))
                .build();
        var storageChest = com.arsenalgraft.api.ModificationTemplate.builder(
                ResourceLocation.fromNamespaceAndPath("arsenalgraft_ax_test", "extra_storage"))
                .slotType(com.arsenalgraft.api.SlotType.CHEST).tag("economy")
                .bodyProfile(new com.arsenalgraft.body.ModificationBodyProfile(
                        com.arsenalgraft.body.BodyRoute.HYBRID, com.arsenalgraft.body.BodyStage.EARLY,
                        com.arsenalgraft.body.BodyOrganRole.SUPPORT,
                        java.util.Map.of(), java.util.Map.of(), List.of(), List.of()))
                .build();
        com.arsenalgraft.api.ModificationRegistry.registerTemplate(sensor);
        com.arsenalgraft.api.ModificationRegistry.registerTemplate(storageChest);
        try {
            var inst = new com.arsenalgraft.api.InstalledModification(sensor);
            var chestInst = new com.arsenalgraft.api.InstalledModification(storageChest);
            assertFalse(EquipmentAxiom.hasMatchingOrgan(List.of(inst), EquipmentAxiom.OMNI_BREAKER));
            assertFalse(EquipmentAxiom.hasMatchingOrgan(List.of(chestInst), EquipmentAxiom.OMNI_BREAKER),
                    "Economy storage chest must never authorize OMNI_BREAKER");
            assertFalse(EquipmentAxiom.hasMatchingOrgan(List.of(inst), EquipmentAxiom.ETERNAL_EDGE));
            inst.setAssimilated(true);
            assertTrue(EquipmentAxiom.hasMatchingOrgan(List.of(inst), EquipmentAxiom.ETERNAL_EDGE),
                    "Assimilated active organ authorizes ETERNAL_EDGE");
        } finally {
            com.arsenalgraft.api.ModificationRegistry.unregisterTemplate(sensor.getId());
            com.arsenalgraft.api.ModificationRegistry.unregisterTemplate(storageChest.getId());
        }
    }

    @Test
    void reforgePreservesAxiomsForeignDataNameAndIncrementsRevision() {
        McBootstrap.ensureBootstrap();
        ItemStack axe = new ItemStack(Items.DIAMOND_AXE);
        axe.set(DataComponents.CUSTOM_NAME, Component.literal("Breaker"));
        CompoundTag foreign = new CompoundTag();
        foreign.putString("KeepKey", "KeepVal");
        axe.set(DataComponents.CUSTOM_DATA, CustomData.of(foreign));

        ItemStack grafted = EquipmentGraft.apply(axe, EquipmentGraft.quote(axe, RiftRitualRoute.MECHANICAL, false));
        assertNotNull(grafted);
        int rev1 = EquipmentGraft.readRevision(grafted);
        ItemStack ax1 = EquipmentGraft.toggleAxiom(grafted, EquipmentAxiom.CRESCENT_WAVE, 2);
        assertNotNull(ax1);
        int rev2 = EquipmentGraft.readRevision(ax1);
        assertTrue(rev2 > rev1);

        ItemStack reforged = EquipmentGraft.reforgeRoute(ax1, RiftRitualRoute.FLESH);
        assertNotNull(reforged);
        assertTrue(EquipmentGraft.readRevision(reforged) > rev2);
        assertEquals(List.of(EquipmentAxiom.CRESCENT_WAVE), EquipmentGraft.readAxioms(reforged));
        assertEquals(Component.literal("Breaker"), reforged.get(DataComponents.CUSTOM_NAME));
        assertEquals("KeepVal", reforged.get(DataComponents.CUSTOM_DATA).copyTag().getString("KeepKey"));
        assertTrue(EquipmentGraft.benefits(reforged, RiftRitualRoute.FLESH, 1).contains("+15%"));
    }

    @Test
    void shieldAttributeModifiersApplyOnHandSlotWithoutCrash() {
        McBootstrap.ensureBootstrap();
        ItemStack shield = EquipmentGraft.apply(new ItemStack(Items.SHIELD),
                EquipmentGraft.quote(new ItemStack(Items.SHIELD), RiftRitualRoute.MECHANICAL, false));
        assertNotNull(shield);
        var event = new ItemAttributeModifierEvent(shield, ItemAttributeModifiers.EMPTY);
        assertDoesNotThrow(() -> EquipmentGraftEvents.attributes(event));
        assertTrue(event.getModifiers().stream().anyMatch(e -> e.attribute().equals(Attributes.KNOCKBACK_RESISTANCE)));
        assertTrue(EquipmentGraft.benefits(shield, RiftRitualRoute.MECHANICAL, 1).contains("+2%"));
    }

    @Test
    void equipmentAxiomParsingAndMenuButtonIdsRemainCompatible() {
        assertEquals(EquipmentAxiom.VOID_GRAVITY, EquipmentAxiom.byId("void_gravity"));
        assertNull(EquipmentAxiom.byId("nonexistent"));
        assertNull(EquipmentAxiom.byId(null));
        McBootstrap.ensureBootstrap();
        ItemStack sword = new ItemStack(Items.IRON_SWORD);
        var quote = EquipmentGraft.quote(sword, RiftRitualRoute.MAGIC, false);
        int id = com.arsenalgraft.menu.EquipmentGraftMenu.buttonId(quote);
        assertTrue(id >= 0 && id < 256);
    }

    @Test
    void eternalEdgePreservesPreExistingUnbreakableAndRestoresWearWithoutFreeRepair() {
        McBootstrap.ensureBootstrap();

        // 1. Worn Lv2 item: enabling ETERNAL_EDGE remembers damage; reforging keeps it; disabling restores exact wear.
        ItemStack wornPick = new ItemStack(Items.IRON_PICKAXE);
        wornPick.setDamageValue(80);
        ItemStack lv1 = EquipmentGraft.apply(wornPick, EquipmentGraft.quote(wornPick, RiftRitualRoute.MECHANICAL, false));
        ItemStack grafted = EquipmentGraft.apply(lv1, EquipmentGraft.quote(lv1, RiftRitualRoute.MECHANICAL, false));
        int expectedWear = grafted.getDamageValue();
        assertTrue(expectedWear > 0);
        ItemStack eternal = EquipmentGraft.toggleAxiom(grafted, EquipmentAxiom.ETERNAL_EDGE, 2);
        assertTrue(eternal.has(DataComponents.UNBREAKABLE));
        assertEquals(0, eternal.getDamageValue());
        ItemStack reforged = EquipmentGraft.reforgeRoute(eternal, RiftRitualRoute.MAGIC);
        ItemStack restored = ItemStack.parse(McBootstrap.provider(), reforged.save(McBootstrap.provider())).orElseThrow();
        ItemStack reverted = EquipmentGraft.toggleAxiom(restored, EquipmentAxiom.ETERNAL_EDGE, 2);
        assertFalse(reverted.has(DataComponents.UNBREAKABLE));
        assertEquals(expectedWear, reverted.getDamageValue(), "Removing ETERNAL_EDGE must restore prior damage");

        // 2. Native UNBREAKABLE Lv2 item: enabling/reconciling/disabling ETERNAL_EDGE must NEVER strip original UNBREAKABLE.
        ItemStack nativeUnbreakable = new ItemStack(Items.DIAMOND_SWORD);
        nativeUnbreakable.set(DataComponents.UNBREAKABLE, new net.minecraft.world.item.component.Unbreakable(true));
        ItemStack nativeLv1 = EquipmentGraft.apply(nativeUnbreakable,
                EquipmentGraft.quote(nativeUnbreakable, RiftRitualRoute.MAGIC, false));
        ItemStack nativeGrafted = EquipmentGraft.apply(nativeLv1,
                EquipmentGraft.quote(nativeLv1, RiftRitualRoute.MAGIC, false));
        ItemStack nativeWithAxiom = EquipmentGraft.toggleAxiom(nativeGrafted, EquipmentAxiom.ETERNAL_EDGE, 2);
        assertTrue(nativeWithAxiom.has(DataComponents.UNBREAKABLE));
        assertFalse(EquipmentGraft.reconcileEternalEdge(nativeWithAxiom, null),
                "Native UNBREAKABLE must never be stripped when dropped/unauthorized");
        assertTrue(nativeWithAxiom.has(DataComponents.UNBREAKABLE));
        ItemStack nativeRemoved = EquipmentGraft.toggleAxiom(nativeWithAxiom, EquipmentAxiom.ETERNAL_EDGE, 2);
        assertTrue(nativeRemoved.has(DataComponents.UNBREAKABLE),
                "Original UNBREAKABLE must never be removed when un-inscribing ETERNAL_EDGE");

        // 3. Upgrading while ETERNAL_EDGE active proportionally rescales PreEternalDamage (no free repair).
        ItemStack lv3Eternal = EquipmentGraft.apply(eternal,
                EquipmentGraft.quote(eternal, RiftRitualRoute.MECHANICAL, false));
        assertTrue(lv3Eternal.has(DataComponents.UNBREAKABLE));
        double expectedRatio = expectedWear / (double) eternal.getMaxDamage();
        assertTrue(EquipmentGraft.reconcileEternalEdge(lv3Eternal, null),
                "Losing authorization / tossing item must strip mod-owned UNBREAKABLE");
        assertFalse(lv3Eternal.has(DataComponents.UNBREAKABLE));
        assertEquals(expectedRatio, lv3Eternal.getDamageValue() / (double) lv3Eternal.getMaxDamage(), 0.01,
                "PreEternalDamage must scale proportionally across upgrades");
    }
}
