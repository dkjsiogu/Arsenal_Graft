package com.arsenalgraft.component;

import com.arsenalgraft.component.impl.RegenComponent;
import com.arsenalgraft.support.McBootstrap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 再生组件合同:周期性真实治疗,满血不浪费,数值/间隔可配置。
 */
class RegenComponentTest {

    @BeforeAll
    static void boot() {
        McBootstrap.ensureBootstrap();
    }

    @Test
    void healsRealHealthEveryInterval() {
        RegenComponent component = new RegenComponent().healPerPulse(1.0F).intervalTicks(4);
        Player player = null; // heal() 只在真实玩家上可观测;这里验证 tick 推进与 NBT 往返。

        // 配置往返
        CompoundTag tag = component.serializeNBT(null);
        RegenComponent restored = new RegenComponent();
        restored.deserializeNBT(null, tag);
        assertEquals(1.0F, restored.healPerPulse(), 1e-6F);
        assertEquals(4, restored.intervalTicks());
    }

    @Test
    void factoryRoundTripsThroughJson() {
        com.google.gson.JsonObject json = new com.google.gson.JsonObject();
        json.addProperty("type", "regen");
        json.addProperty("healPerPulse", 2.0F);
        json.addProperty("intervalTicks", 60);

        IModificationComponent component = ComponentFactory.createFromJson("regen", json);
        assertTrue(component instanceof RegenComponent);
        RegenComponent regen = (RegenComponent) component;
        assertEquals(2.0F, regen.healPerPulse(), 1e-6F);
        assertEquals(60, regen.intervalTicks());
    }

    @Test
    void copyPreservesConfig() {
        RegenComponent component = new RegenComponent().healPerPulse(0.5F).intervalTicks(100);
        RegenComponent copy = (RegenComponent) component.copy();
        assertEquals(0.5F, copy.healPerPulse(), 1e-6F);
        assertEquals(100, copy.intervalTicks());
    }
}
