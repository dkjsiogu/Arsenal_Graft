package com.arsenalgraft.combat;

import com.arsenalgraft.component.impl.AutoAttackComponent;
import com.arsenalgraft.component.impl.MagicTargetingComponent;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CombatTargetingTest {

    @Test
    void mechanicalAndMagicPoliciesShareRulesWithoutLosingTheirWeights() {
        AutoAttackComponent autoAttack = new AutoAttackComponent(true, 0.9F, 0)
                .setTargetPlayers(true)
                .setTargetNeutralMobs(true);
        MagicTargetingComponent magicTargeting = new MagicTargetingComponent()
                .setMaxTargetDistance(12)
                .setTargetPlayers(true)
                .setTargetNeutralMobs(true);

        assertFalse(CombatTargeting.forMechanical(autoAttack).targetPlayers());
        assertFalse(CombatTargeting.forMagic(magicTargeting).targetNeutralMobs());
        autoAttack.setTargetScope(com.arsenalgraft.api.TargetScope.ALL);
        magicTargeting.setTargetScope(com.arsenalgraft.api.TargetScope.NEUTRAL);

        CombatTargeting.Options mechanical = CombatTargeting.forMechanical(autoAttack);
        CombatTargeting.Options magic = CombatTargeting.forMagic(magicTargeting);

        assertEquals(1.0D, mechanical.range());
        assertEquals(12.0D, magic.range());
        assertTrue(mechanical.targetPlayers());
        assertTrue(magic.targetNeutralMobs());
        assertEquals(CombatTargeting.LineOfSightMode.VANILLA, mechanical.lineOfSightMode());
        assertEquals(CombatTargeting.LineOfSightMode.SOFT, magic.lineOfSightMode());

        assertEquals(8.0D, CombatTargeting.score(100.0D,
                true, true, true, true, mechanical));
        assertEquals(-86.0D, CombatTargeting.score(100.0D,
                true, true, true, true, magic));
    }

    @Test
    void combatControllersDelegateTargetSelectionToSharedRules() throws Exception {
        Path project = Path.of(System.getProperty("arsenalgraft.projectDir", "."));
        String mechanical = Files.readString(project.resolve(
                "src/main/java/com/arsenalgraft/combat/CombatIntelligenceController.java"), StandardCharsets.UTF_8);
        String magic = Files.readString(project.resolve(
                "src/main/java/com/arsenalgraft/combat/MagicTargetingController.java"), StandardCharsets.UTF_8);

        assertDelegatesTargeting(mechanical);
        assertDelegatesTargeting(magic);
    }

    @Test
    void bodyHostAutonomyUsesSharedCombatTargetingRules() throws Exception {
        Path project = Path.of(System.getProperty("arsenalgraft.projectDir", "."));
        String targeting = Files.readString(project.resolve(
                "src/main/java/com/arsenalgraft/combat/CombatTargeting.java"), StandardCharsets.UTF_8);
        String bodyHost = Files.readString(project.resolve(
                "src/main/java/com/arsenalgraft/entity/BodyHostEntity.java"), StandardCharsets.UTF_8);

        assertTrue(targeting.contains("findNearestAutonomousHostile"),
                "non-player body host hostile scans should live in shared combat targeting");
        assertTrue(targeting.contains("isAutonomousHostileTarget"),
                "non-player body host target validity should live in shared combat targeting");
        assertTrue(bodyHost.contains("CombatTargeting.isAutonomousHostileTarget"));
        assertTrue(bodyHost.contains("CombatTargeting.findNearestAutonomousHostile"));
        assertFalse(bodyHost.contains("private boolean isAutonomyTarget"));
        assertFalse(bodyHost.contains("getEntitiesOfClass(Monster.class"));
    }

    private static void assertDelegatesTargeting(String source) {
        assertTrue(source.contains("CombatTargeting.findLockCandidate"));
        assertTrue(source.contains("CombatTargeting.findTargetsAroundPlayer"));
        assertFalse(source.contains("private static boolean isValidTarget"));
        assertFalse(source.contains("private static double targetScore"));
        assertFalse(source.contains("private static double crosshairScore"));
    }
}
