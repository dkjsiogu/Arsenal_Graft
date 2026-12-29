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
}
