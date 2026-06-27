package com.arsenalgraft.network;

import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.component.impl.SkillComponent;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;

class PacketGuardTest {

    @Test
    void skillLoadoutRejectsOutOfRangeSlots() {
        assertFalse(SkillLoadoutPacket.isValidLoadoutSlot(-1));
        assertFalse(SkillLoadoutPacket.isValidLoadoutSlot(PlayerModificationData.SKILL_LOADOUT_SIZE));
        assertTrue(SkillLoadoutPacket.isValidLoadoutSlot(0));
    }

    @Test
    void skillLoadoutRequiresActiveOwnedSkill() {
        ResourceLocation skillId = id("blink");
        PlayerModificationData data = new PlayerModificationData();
        var installed = data.installModification(ModificationTemplate.builder(id("skill_source"))
                .addComponent(new SkillComponent().addSkill(skillId, 20))
                .build());

        assertTrue(SkillLoadoutPacket.playerHasSkill(data, skillId));

        installed.setActive(false);
        assertFalse(SkillLoadoutPacket.playerHasSkill(data, skillId));
    }

    @Test
    void activateSkillSeesCooldownAcrossAllActiveComponents() {
        ResourceLocation skillId = id("pulse");
        PlayerModificationData data = new PlayerModificationData();
        var installed = data.installModification(ModificationTemplate.builder(id("cooldown_source"))
                .addComponent(new SkillComponent().addSkill(skillId, 20))
                .build());
        SkillComponent skill = (SkillComponent) installed.getComponent(SkillComponent.TYPE);
        assertTrue(skill.tryActivateSkill(null, skillId, player -> true));

        assertTrue(ActivateSkillPacket.isSkillOnAnyActiveCooldown(data, skillId));
    }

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

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("arsenalgraft_test", path);
    }
}
