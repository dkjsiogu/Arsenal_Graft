package com.arsenalgraft.network;

import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WeaponSwingPacketTest {

    @Test
    void constructorClampsWeaponsToProtocolLimit() {
        WeaponSwingPacket packet = new WeaponSwingPacket(
                1,
                2,
                0.0,
                0.0,
                0.0,
                Collections.nCopies(40, ItemStack.EMPTY)
        );

        assertEquals(32, packet.weapons().size());
    }
}
