package com.arsenalgraft.component;

import com.arsenalgraft.component.impl.SkillComponent;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SkillComponentTest {

    @Test
    void cooldownTicksDownLocally() {
        ResourceLocation skillId = ResourceLocation.fromNamespaceAndPath("arsenalgraft_test", "cooldown");
        SkillComponent component = new SkillComponent().addSkill(skillId, 3);

        assertTrue(component.tryActivateSkill(null, skillId, player -> true));
        assertEquals(3, component.getRemainingCooldown(skillId));
        assertTrue(component.isOnCooldown(skillId));

        component.tick(null);
        assertEquals(2, component.getRemainingCooldown(skillId));

        component.tick(null);
        component.tick(null);
        assertFalse(component.isOnCooldown(skillId));
        assertEquals(0, component.getRemainingCooldown(skillId));
    }
}
