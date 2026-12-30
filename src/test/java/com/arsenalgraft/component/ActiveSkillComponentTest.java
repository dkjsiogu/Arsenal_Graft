package com.arsenalgraft.component;

import com.arsenalgraft.component.impl.ActiveSkillComponent;
import com.google.gson.JsonParser;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ActiveSkillComponentTest {
    @Test
    void jsonNbtRoundTripAndCooldownTick() {
        var skill = new ActiveSkillComponent();
        skill.deserializeFromJson(JsonParser.parseString("{\"kind\":\"phase_step\",\"cooldown\":90,\"power\":1.5,\"resource_cost\":20}").getAsJsonObject());
        skill.spend(9);
        CompoundTag tag = skill.serializeNBT(null);
        var restored = new ActiveSkillComponent();
        restored.deserializeNBT(null, tag);
        assertEquals(ActiveSkillComponent.Kind.PHASE_STEP, restored.kind());
        assertEquals(9, restored.cooldown());
        assertEquals(90, restored.maxCooldown());
        assertEquals(1.5f, restored.power(), 0.001f);
        assertEquals(20f, restored.resourceCost(), 0.001f);
        restored.tick(null);
        assertEquals(8, restored.cooldown());
        restored.syncCooldown(-1);
        assertTrue(restored.ready());
    }

    @Test
    void activeSkillSignalWritesMatchEverySignalLifecycle() {
        var net = new com.arsenalgraft.body.BodySignalNetwork();
        com.arsenalgraft.magic.ActiveSkillRuntime.addSignal(net, com.arsenalgraft.body.BodySignal.HEAT, 6.0, "test");
        com.arsenalgraft.magic.ActiveSkillRuntime.addSignal(net, com.arsenalgraft.body.BodySignal.REJECTION, 4.0, "test");
        com.arsenalgraft.magic.ActiveSkillRuntime.addSignal(net, com.arsenalgraft.body.BodySignal.REJECTION, 2.0, "test");
        com.arsenalgraft.magic.ActiveSkillRuntime.addSignal(net, com.arsenalgraft.body.BodySignal.ARCANE_PRESSURE, 8.0, "test");
        com.arsenalgraft.magic.ActiveSkillRuntime.addSignal(net, com.arsenalgraft.body.BodySignal.NEURAL_OVERLOAD, 5.0, "test");
        assertEquals(6.0, net.read(com.arsenalgraft.body.BodySignal.HEAT).orElseThrow().strength(), 0.001);
        assertEquals(6.0, net.read(com.arsenalgraft.body.BodySignal.REJECTION).orElseThrow().strength(), 0.001);
        assertEquals(8.0, net.read(com.arsenalgraft.body.BodySignal.ARCANE_PRESSURE).orElseThrow().strength(), 0.001);
        assertEquals(5.0, net.read(com.arsenalgraft.body.BodySignal.NEURAL_OVERLOAD).orElseThrow().strength(), 0.001);
    }

    @Test
    void phaseSidestepScalesCooldownAndDistanceAcrossLevelsAndRoundTrips() {
        var skill = new ActiveSkillComponent();
        skill.deserializeFromJson(JsonParser.parseString(
                "{\"kind\":\"phase_sidestep\",\"cooldown\":120,\"power\":1.0,\"resource_cost\":16}").getAsJsonObject());
        CompoundTag tag = skill.serializeNBT(null);
        var restored = new ActiveSkillComponent();
        restored.deserializeNBT(null, tag);
        assertEquals(ActiveSkillComponent.Kind.PHASE_SIDESTEP, restored.kind());
        assertEquals(120, restored.maxCooldown());
        assertEquals(120, com.arsenalgraft.magic.ActiveSkillRuntime.phaseSidestepCooldown(120, 1));
        assertEquals(102, com.arsenalgraft.magic.ActiveSkillRuntime.phaseSidestepCooldown(120, 2));
        assertEquals(84, com.arsenalgraft.magic.ActiveSkillRuntime.phaseSidestepCooldown(120, 3));
        assertEquals(4.5D, com.arsenalgraft.magic.ActiveSkillRuntime.phaseSidestepDistance(1), 0.001D);
        assertEquals(5.25D, com.arsenalgraft.magic.ActiveSkillRuntime.phaseSidestepDistance(2), 0.001D);
        assertEquals(6.0D, com.arsenalgraft.magic.ActiveSkillRuntime.phaseSidestepDistance(3), 0.001D);
    }

    @Test
    void sidestepDodgeNeverCancelsVoidFallOrBypassDamageAndArcaneMaxIsSafeForNonPlayers() {
        var holderOwner = new net.minecraft.core.HolderOwner<net.minecraft.world.damagesource.DamageType>() {};
        var fellVoid = new net.minecraft.world.damagesource.DamageSource(
                net.minecraft.core.Holder.Reference.createStandAlone(holderOwner, net.minecraft.world.damagesource.DamageTypes.FELL_OUT_OF_WORLD));
        var fall = new net.minecraft.world.damagesource.DamageSource(
                net.minecraft.core.Holder.Reference.createStandAlone(holderOwner, net.minecraft.world.damagesource.DamageTypes.FALL));
        var starve = new net.minecraft.world.damagesource.DamageSource(
                net.minecraft.core.Holder.Reference.createStandAlone(holderOwner, net.minecraft.world.damagesource.DamageTypes.STARVE));
        var drown = new net.minecraft.world.damagesource.DamageSource(
                net.minecraft.core.Holder.Reference.createStandAlone(holderOwner, net.minecraft.world.damagesource.DamageTypes.DROWN));
        var inWall = new net.minecraft.world.damagesource.DamageSource(
                net.minecraft.core.Holder.Reference.createStandAlone(holderOwner, net.minecraft.world.damagesource.DamageTypes.IN_WALL));
        var bypass = new net.minecraft.world.damagesource.DamageSource(
                bypassInvulnHolder(net.minecraft.world.damagesource.DamageTypes.GENERIC_KILL));
        var mobAttack = new net.minecraft.world.damagesource.DamageSource(
                net.minecraft.core.Holder.Reference.createStandAlone(holderOwner, net.minecraft.world.damagesource.DamageTypes.MOB_ATTACK));
        var magic = new net.minecraft.world.damagesource.DamageSource(
                net.minecraft.core.Holder.Reference.createStandAlone(holderOwner, net.minecraft.world.damagesource.DamageTypes.MAGIC));

        org.junit.jupiter.api.Assertions.assertFalse(com.arsenalgraft.magic.ActiveSkillRuntime.canDodgeDamage(fellVoid));
        org.junit.jupiter.api.Assertions.assertFalse(com.arsenalgraft.magic.ActiveSkillRuntime.canDodgeDamage(fall));
        org.junit.jupiter.api.Assertions.assertFalse(com.arsenalgraft.magic.ActiveSkillRuntime.canDodgeDamage(starve));
        org.junit.jupiter.api.Assertions.assertFalse(com.arsenalgraft.magic.ActiveSkillRuntime.canDodgeDamage(drown));
        org.junit.jupiter.api.Assertions.assertFalse(com.arsenalgraft.magic.ActiveSkillRuntime.canDodgeDamage(inWall));
        org.junit.jupiter.api.Assertions.assertFalse(com.arsenalgraft.magic.ActiveSkillRuntime.canDodgeDamage(bypass));
        org.junit.jupiter.api.Assertions.assertTrue(com.arsenalgraft.magic.ActiveSkillRuntime.canDodgeDamage(mobAttack));
        org.junit.jupiter.api.Assertions.assertTrue(com.arsenalgraft.magic.ActiveSkillRuntime.canDodgeDamage(magic));

        // Non-player entity safety check for ArcaneEnergy.max (no exception thrown)
        assertEquals(0.0D, com.arsenalgraft.energy.ArcaneEnergy.max(null), 0.0001D);
    }

    private static net.minecraft.core.Holder<net.minecraft.world.damagesource.DamageType> bypassInvulnHolder(
            net.minecraft.resources.ResourceKey<net.minecraft.world.damagesource.DamageType> key) {
        var registry = new net.minecraft.core.MappedRegistry<>(
                net.minecraft.core.registries.Registries.DAMAGE_TYPE, com.mojang.serialization.Lifecycle.stable());
        var ref = registry.register(key, new net.minecraft.world.damagesource.DamageType("genericKill", 0.0F),
                net.minecraft.core.RegistrationInfo.BUILT_IN);
        registry.bindTags(java.util.Map.of(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY, java.util.List.of(ref)));
        registry.freeze();
        return ref;
    }
}
