package com.arsenalgraft.network;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;

class PacketGuardTest {

    @Test
    void voidAspectChangeDeltaIsClampedBeforeHandleUsesIt() {
        assertEquals(-1, ChangeVoidAspectSpellPacket.clampDelta(-99));
        assertEquals(0, ChangeVoidAspectSpellPacket.clampDelta(0));
        assertEquals(1, ChangeVoidAspectSpellPacket.clampDelta(99));
    }

    @Test
    void voidAspectSelectionBoundsAreClampedBeforeHandleUsesThem() {
        assertEquals(0, SelectVoidAspectSpellPacket.clampBookSlot(-10));
        assertEquals(53, SelectVoidAspectSpellPacket.clampBookSlot(100));
        assertEquals(-1, SelectVoidAspectSpellPacket.clampSpellIndex(-99));
        assertEquals(255, SelectVoidAspectSpellPacket.clampSpellIndex(999));
    }

    @Test
    void openConfigRejectsInvalidModificationIds() {
        UUID id = UUID.randomUUID();

        assertTrue(OpenModificationConfigPacket.parseModificationId(id.toString()).isPresent());
        assertTrue(OpenModificationConfigPacket.parseModificationId("not-a-uuid").isEmpty());
        assertTrue(OpenModificationConfigPacket.parseModificationId(null).isEmpty());
    }

}
