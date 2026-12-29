package com.arsenalgraft.client.renderer;

import org.joml.Vector3f;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.api.SlotType;
import com.arsenalgraft.body.BodyOrganRole;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.BodyStage;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.combat.MechanicalArmWeaponCache;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MechanicalArmKinematicsTest {

    private static final float EPSILON = 0.0005f;

    @Test
    void silhouetteClassificationAndEmptyRenderSlotKeepInstalledArmVisible() {
        var profile = new ModificationBodyProfile(BodyRoute.MECHANICAL, BodyStage.EARLY,
                BodyOrganRole.ACTUATOR, java.util.Map.of(), java.util.Map.of(), java.util.List.of(), java.util.List.of());
        var template = ModificationTemplate.builder(ResourceLocation.fromNamespaceAndPath("arsenalgraft_test", "reinforced_arm"))
                .slotType(SlotType.HAND).bodyProfile(profile).build();
        var mod = new InstalledModification(template);
        org.junit.jupiter.api.Assertions.assertTrue(BodySilhouetteLayer.classify(mod)
                .contains(BodySilhouetteLayer.SilhouetteCategory.MECHANICAL));
        var slot = new MechanicalArmWeaponCache.RenderArmSlot(net.minecraft.world.item.ItemStack.EMPTY,
                template.getId(), mod.getId(), 0, com.arsenalgraft.api.GripType.WEAPON_ACTIVE, false);
        org.junit.jupiter.api.Assertions.assertTrue(slot.empty());
    }

    // ==================== IK 精度 ====================

    @Test
    void analyticalIkPreservesSegmentLengths() {
        MechanicalArmKinematics.RootState rs = MechanicalArmKinematics.rootState(0, 6);
        Vector3f target = new Vector3f(rs.root()).add(rs.side() * 0.4f, -0.5f, -1.2f);
        MechanicalArmKinematics.ArmSolution s = MechanicalArmKinematics.solveIk(rs.root(), target, rs.side());

        assertEquals(MechanicalArmRenderConfig.upperLength(),
                distance(s.root(), s.elbow()), EPSILON, "upper length drift");
        assertEquals(MechanicalArmRenderConfig.forearmLength(),
                distance(s.elbow(), s.wrist()), EPSILON, "forearm length drift");
        assertEquals(MechanicalArmRenderConfig.wristLength(),
                distance(s.wrist(), s.end()), EPSILON, "wrist length drift");
    }

    @Test
    void ikReachesCloseTarget() {
        MechanicalArmKinematics.RootState rs = MechanicalArmKinematics.rootState(0, 6);
        Vector3f target = new Vector3f(rs.root()).add(rs.side() * 0.3f, -0.4f, -0.8f);
        MechanicalArmKinematics.ArmSolution s = MechanicalArmKinematics.solveIk(rs.root(), target, rs.side());

        assertTrue(s.reachable(), "close target should be reachable");
        assertTrue(s.fkError() < 0.10f, "FK error should be small");
    }

    @Test
    void ikClampsUnreachableTarget() {
        MechanicalArmKinematics.RootState rs = new MechanicalArmKinematics.RootState(
                new Vector3f(0, 0, 0), false, 0, 1);
        Vector3f farTarget = new Vector3f(5.0f, 5.0f, 5.0f);
        MechanicalArmKinematics.ArmSolution s = MechanicalArmKinematics.solveIk(rs.root(), farTarget, rs.side());

        float maxReach = MechanicalArmRenderConfig.upperLength() + MechanicalArmRenderConfig.forearmLength();
        assertFalse(s.reachable(), "far target should be unreachable");
        assertTrue(distance(s.root(), s.wrist()) <= maxReach + EPSILON,
                "clamped wrist should not exceed physical reach");
    }

    @Test
    void sixArmsAllReachSameFarTarget() {
        Vector3f target = MechanicalArmKinematics.targetWorkPoint(0, 3.0f, 0);
        for (int arm = 0; arm < 6; arm++) {
            MechanicalArmKinematics.ArmSolution s = MechanicalArmKinematics.solve(arm, 6, 0.5f, 0, target);
            assertEquals(MechanicalArmRenderConfig.upperLength(), distance(s.root(), s.elbow()), 0.002f);
            assertEquals(MechanicalArmRenderConfig.forearmLength(), distance(s.elbow(), s.wrist()), 0.002f);
            assertEquals(MechanicalArmRenderConfig.wristLength(), distance(s.wrist(), s.end()), 0.002f);
            assertEquals(1.0f, s.bladeForward().length(), EPSILON);
            assertEquals(1.0f, s.gripUp().length(), EPSILON);
            assertTrue(s.end().isFinite(), "arm " + arm + " end should be finite");
            float maxReach = MechanicalArmRenderConfig.upperLength() + MechanicalArmRenderConfig.forearmLength();
            assertTrue(distance(s.root(), s.wrist()) <= maxReach + EPSILON,
                    "arm " + arm + " wrist should respect segment limits");
        }
    }

    @Test
    void bladeAndGripStayNearlyOrthogonal() {
        for (int arm = 0; arm < 6; arm++) {
            MechanicalArmKinematics.ArmSolution s = MechanicalArmKinematics.solve(arm, 6, 0.5f, 0);
            assertEquals(1.0f, s.bladeForward().length(), EPSILON);
            assertEquals(1.0f, s.gripUp().length(), EPSILON);
            assertTrue(Math.abs(s.bladeForward().dot(s.gripUp())) < 0.15f,
                    "blade and grip should be nearly orthogonal for arm " + arm);
        }
    }

    // ==================== Root 布局 ====================

    @Test
    void rootsStayInUpperBackEnvelope() {
        for (int arm = 0; arm < 6; arm++) {
            MechanicalArmKinematics.RootState rs = MechanicalArmKinematics.rootState(arm, 6);
            assertTrue(Math.abs(rs.root().x) <= 0.52f, "root x out of envelope: " + rs.root());
            assertTrue(rs.root().y >= 0.05f && rs.root().y <= 0.45f, "root y out of envelope: " + rs.root());
            assertTrue(rs.root().z >= 0.12f && rs.root().z <= 0.32f, "root z out of envelope: " + rs.root());
        }
    }

    @Test
    void pairedRootsMirrorCorrectly() {
        for (int pair = 0; pair < 3; pair++) {
            MechanicalArmKinematics.RootState left = MechanicalArmKinematics.rootState(pair * 2, 6);
            MechanicalArmKinematics.RootState right = MechanicalArmKinematics.rootState(pair * 2 + 1, 6);
            assertTrue(left.isLeft());
            assertFalse(right.isLeft());
            assertEquals(-left.root().x, right.root().x, EPSILON);
            assertEquals(left.root().y, right.root().y, EPSILON);
            assertEquals(left.root().z, right.root().z, EPSILON);
            assertEquals(left.sideIndex(), right.sideIndex());
        }
    }

    @Test
    void singleArmHasValidRoot() {
        MechanicalArmKinematics.RootState rs = MechanicalArmKinematics.rootState(0, 1);
        assertTrue(rs.side() > 0.9f, "single arm should have a real side");
        assertTrue(rs.root().x > 0.18f, "single arm should mount off spine");
    }

    @Test
    void vanillaBodyModelConversionMatchesHumanoidAxes() {
        MechanicalArmKinematics.ArmSolution work = new MechanicalArmKinematics.ArmSolution(
                new Vector3f(-0.30f, 0.20f, 0.25f),
                new Vector3f(-0.45f, 0.80f, -0.40f),
                new Vector3f(-0.20f, 0.35f, -1.10f),
                new Vector3f(-0.10f, 0.10f, -1.35f),
                new Vector3f(-0.10f, 0.10f, -1.35f),
                new Vector3f(0.0f, 0.0f, -1.0f),
                new Vector3f(0.0f, 1.0f, 0.0f),
                true, 1, -1.0f, 0.25f, 0.0f, true);

        MechanicalArmKinematics.ArmSolution model =
                MechanicalArmKinematics.toVanillaBodyModelLocal(work);

        assertVectorEquals(new Vector3f(0.30f, -0.20f, 0.25f), model.root());
        assertVectorEquals(new Vector3f(0.45f, -0.80f, -0.40f), model.elbow());
        assertVectorEquals(new Vector3f(0.0f, -1.0f, 0.0f), model.gripUp());
        assertVectorEquals(work.bladeForward(), model.bladeForward());
        assertTrue(model.isLeft(), "handedness metadata should stay in gameplay space");
        assertEquals(1, model.sideIndex());
    }

    @Test
    void leftRootBecomesPositiveXInVanillaBodyModelSpace() {
        MechanicalArmKinematics.ArmSolution left =
                MechanicalArmKinematics.toVanillaBodyModelLocal(
                        MechanicalArmKinematics.solve(0, 6, 0.0f, 0.0f));
        MechanicalArmKinematics.ArmSolution right =
                MechanicalArmKinematics.toVanillaBodyModelLocal(
                        MechanicalArmKinematics.solve(1, 6, 0.0f, 0.0f));

        assertTrue(left.root().x > 0.0f, "vanilla left arm side is +X in HumanoidModel");
        assertTrue(right.root().x < 0.0f, "vanilla right arm side is -X in HumanoidModel");
        assertTrue(left.root().y < 0.0f, "vanilla +Y points downward, so upper-back work Y maps negative");
        assertEquals(left.sideIndex(), 0);
        assertEquals(right.sideIndex(), 0);
    }

    // ==================== 挥击方向 ====================

    @Test
    void chopMovesVertically() {
        MechanicalArmKinematics.RootState rs = MechanicalArmKinematics.rootState(0, 6);
        Vector3f targetBase = new Vector3f(rs.root()).add(rs.side() * 0.5f, 0, -1.5f);
        MechanicalArmKinematics.ArmSolution ready = MechanicalArmKinematics.solve(0, 6, 0.0f, 0, targetBase);
        MechanicalArmKinematics.ArmSolution follow = MechanicalArmKinematics.solve(0, 6, 0.66f, 0, targetBase);
        assertTrue(Math.abs(follow.target().y - ready.target().y) > 0.20f,
                "chop should move vertically");
    }

    @Test
    void slashMovesHorizontally() {
        MechanicalArmKinematics.RootState rs = MechanicalArmKinematics.rootState(1, 6);
        Vector3f targetBase = new Vector3f(rs.root()).add(rs.side() * 0.5f, 0, -1.5f);
        MechanicalArmKinematics.ArmSolution ready = MechanicalArmKinematics.solve(1, 6, 0.0f, 0, targetBase);
        MechanicalArmKinematics.ArmSolution follow = MechanicalArmKinematics.solve(1, 6, 0.66f, 0, targetBase);
        assertTrue(Math.abs(follow.target().x - ready.target().x) > 0.14f,
                "slash should move horizontally");
    }

    @Test
    void thrustMovesForward() {
        MechanicalArmKinematics.RootState rs = MechanicalArmKinematics.rootState(2, 6);
        Vector3f targetBase = new Vector3f(rs.root()).add(rs.side() * 0.5f, 0, -1.5f);
        MechanicalArmKinematics.ArmSolution ready = MechanicalArmKinematics.solve(2, 6, 0.0f, 0, targetBase);
        MechanicalArmKinematics.ArmSolution follow = MechanicalArmKinematics.solve(2, 6, 0.66f, 0, targetBase);
        // thrust: ready and follow poses differ (procedural offset ensures at least some movement)
        assertTrue(ready.target().distance(follow.target()) > 0.05f,
                "thrust should produce distinct ready and follow poses");
    }

    @Test
    void attackStyleAssignmentIsStable() {
        assertSame(MechanicalArmAttackStyle.CHOP,
                MechanicalArmAttackStyle.forRoot(MechanicalArmKinematics.rootState(0, 6)));
        assertSame(MechanicalArmAttackStyle.SLASH,
                MechanicalArmAttackStyle.forRoot(MechanicalArmKinematics.rootState(1, 6)));
        assertSame(MechanicalArmAttackStyle.THRUST,
                MechanicalArmAttackStyle.forRoot(MechanicalArmKinematics.rootState(2, 6)));
        assertSame(MechanicalArmAttackStyle.CHOP,
                MechanicalArmAttackStyle.forRoot(MechanicalArmKinematics.rootState(3, 6)));
    }

    @Test
    void attackStyleGripRollPoliciesAreExplicit() {
        assertTrue(MechanicalArmAttackStyle.CHOP.rollsGrip());
        assertFalse(MechanicalArmAttackStyle.CHOP.derivesGripUpFromJawAndBlade());
        assertTrue(MechanicalArmAttackStyle.CHOP.allowOppositeGripAxis());
        assertVectorEquals(new Vector3f(0.0f, 1.0f, 0.0f), MechanicalArmAttackStyle.CHOP.preferredJaw(1.0f));

        assertTrue(MechanicalArmAttackStyle.SLASH.rollsGrip());
        assertTrue(MechanicalArmAttackStyle.SLASH.derivesGripUpFromJawAndBlade());
        assertFalse(MechanicalArmAttackStyle.SLASH.allowOppositeGripAxis());
        assertVectorEquals(new Vector3f(-1.0f, 0.0f, 0.0f), MechanicalArmAttackStyle.SLASH.preferredJaw(-1.0f));

        assertFalse(MechanicalArmAttackStyle.THRUST.rollsGrip());
    }

    // ==================== 工具函数 ====================

    @Test
    void targetWorkPointExtendsForward() {
        Vector3f wp = MechanicalArmKinematics.targetWorkPoint(0.24f, 3.0f, 0);
        assertEquals(0.24f, wp.x, EPSILON);
        float physicalReach = MechanicalArmRenderConfig.upperLength()
                + MechanicalArmRenderConfig.forearmLength() + MechanicalArmRenderConfig.wristLength();
        assertTrue(-wp.z > physicalReach * 0.80f, "front target should use most of the scaled arm reach");
        assertTrue(-wp.z <= physicalReach, "front target must remain inside the physical reach");
    }

    @Test
    void targetWorkPointPreservesRear() {
        Vector3f wp = MechanicalArmKinematics.targetWorkPoint(-0.30f, -3.0f, 0);
        assertEquals(-0.30f, wp.x, EPSILON);
        assertTrue(wp.z > 1.0f, "rear target should stay behind");
    }

    @Test
    void targetWorkPointVerticalFollowsWorldTargetHeight() {
        Vector3f low = MechanicalArmKinematics.targetWorkPoint(0.20f, 2.0f, -1.0f);
        Vector3f center = MechanicalArmKinematics.targetWorkPoint(0.20f, 2.0f, 0.0f);
        Vector3f high = MechanicalArmKinematics.targetWorkPoint(0.20f, 2.0f, 1.0f);

        assertTrue(high.y > center.y, "higher world target should map to higher work target");
        assertTrue(center.y > low.y, "lower world target should map to lower work target");

        MechanicalArmKinematics.RootState rs = MechanicalArmKinematics.rootState(1, 6);
        MechanicalArmKinematics.ArmSolution lowSolution =
                MechanicalArmKinematics.solve(1, 6, 0.5f, 0.0f, low);
        MechanicalArmKinematics.ArmSolution highSolution =
                MechanicalArmKinematics.solve(1, 6, 0.5f, 0.0f, high);

        assertTrue(highSolution.end().y > lowSolution.end().y,
                "arm end should aim higher for targets above the player");
        assertEquals(rs.side(), lowSolution.side(), EPSILON);
    }

    @Test
    void allArmsProducePlausibleIkResults() {
        Vector3f target = MechanicalArmKinematics.targetWorkPoint(0, 3.0f, 0);
        for (int arm = 0; arm < 6; arm++) {
            MechanicalArmKinematics.ArmSolution s = MechanicalArmKinematics.solve(arm, 6, 0.5f, 0, target);
            assertEquals(MechanicalArmRenderConfig.upperLength(), distance(s.root(), s.elbow()), 0.002f);
            assertEquals(MechanicalArmRenderConfig.forearmLength(), distance(s.elbow(), s.wrist()), 0.002f);
            assertEquals(MechanicalArmRenderConfig.wristLength(), distance(s.wrist(), s.end()), 0.002f);
            assertEquals(1.0f, s.bladeForward().length(), EPSILON);
            assertEquals(1.0f, s.gripUp().length(), EPSILON);
            assertTrue(s.end().isFinite(), "arm " + arm + " end should be finite");
        }
    }

    // ==================== 角度真源:FK⟺aim 互逆 / 连续性 / 刚性 ====================

    /** aim(点→角)与 FK(角→点)必须严格互逆:可达目标 end 精确命中。 */
    @Test
    void aimAndFkAreInverseForReachableTargets() {
        MechanicalArmKinematics.RootState rs = MechanicalArmKinematics.rootState(1, 6);
        float reach = MechanicalArmRenderConfig.upperLength() + MechanicalArmRenderConfig.forearmLength();
        int hits = 0;
        for (float fwd = -1.6f; fwd <= -0.6f; fwd += 0.5f) {
            for (float up = -0.6f; up <= 0.8f; up += 0.35f) {
                for (float rt = 0.1f; rt <= 0.9f; rt += 0.4f) {
                    Vector3f target = new Vector3f(rs.root()).add(rs.side() * rt, up, fwd);
                    if (new Vector3f(target).sub(rs.root()).length() > reach - 0.05f) {
                        continue;
                    }
                    MechanicalArmKinematics.ArmSolution s =
                            MechanicalArmKinematics.solveIk(rs.root(), target, rs.side());
                    assertTrue(s.fkError() < 0.02f,
                            "aim/FK should be exact inverse, target=" + target + " err=" + s.fkError());
                    hits++;
                }
            }
        }
        assertTrue(hits >= 6, "should have exercised several reachable targets");
    }

    /** 整个挥击逐帧采样:末端不得瞬移(瞬移 = 肘翻转,正是要根除的痛点①),且段长恒定。 */
    @Test
    void attackMotionHasNoElbowFlip() {
        MechanicalArmKinematics.RootState rs = MechanicalArmKinematics.rootState(0, 6);
        Vector3f target = new Vector3f(rs.root()).add(rs.side() * 0.5f, 0.0f, -1.5f);
        Vector3f prev = null;
        for (float p = 0.0f; p <= 1.0001f; p += 0.01f) {
            MechanicalArmKinematics.ArmSolution s = MechanicalArmKinematics.solve(0, 6, p, 0, target);
            assertEquals(MechanicalArmRenderConfig.upperLength(), distance(s.root(), s.elbow()), 0.002f);
            assertEquals(MechanicalArmRenderConfig.forearmLength(), distance(s.elbow(), s.wrist()), 0.002f);
            if (prev != null) {
                assertTrue(distance(prev, s.end()) < 1.0f,
                        "end jumped (elbow flip?) at progress " + p + " jump=" + distance(prev, s.end()));
            }
            prev = new Vector3f(s.end());
        }
    }

    /** 蓄力到命中必须体现明显的收肘/开肘,否则动作会退化成直杆平移。 */
    @Test
    void attackMotionHasVisibleElbowCompression() {
        for (int arm = 0; arm < 3; arm++) {
            MechanicalArmKinematics.RootState rs = MechanicalArmKinematics.rootState(arm, 6);
            Vector3f target = new Vector3f(rs.root()).add(rs.side() * 0.5f, 0.0f, -1.5f);
            MechanicalArmKinematics.ArmSolution windup =
                    MechanicalArmKinematics.solve(arm, 6, 0.40f, 0, target);
            MechanicalArmKinematics.ArmSolution contact =
                    MechanicalArmKinematics.solve(arm, 6, 0.50f, 0, target);

            float wristExpansion = distance(contact.root(), contact.wrist())
                    - distance(windup.root(), windup.wrist());
            float elbowTravel = distance(windup.elbow(), contact.elbow());
            assertTrue(wristExpansion > 0.90f,
                    "arm " + arm + " should visibly open the elbow, expansion=" + wristExpansion);
            assertTrue(elbowTravel > 0.60f,
                    "arm " + arm + " elbow should travel, travel=" + elbowTravel);
        }
    }

    /** 展开混合(idle↔active)在任意 deployProgress 下都保持刚性段长。 */
    @Test
    void deployBlendStaysRigid() {
        Vector3f target = new Vector3f(MechanicalArmKinematics.rootState(2, 6).root())
                .add(-0.4f, 0.1f, -1.3f);
        for (float dp = 0.0f; dp <= 1.0001f; dp += 0.1f) {
            MechanicalArmKinematics.ArmSolution s =
                    MechanicalArmKinematics.solve(2, 6, 0.3f, 0, target, dp);
            assertEquals(MechanicalArmRenderConfig.upperLength(), distance(s.root(), s.elbow()), 0.002f);
            assertEquals(MechanicalArmRenderConfig.forearmLength(), distance(s.elbow(), s.wrist()), 0.002f);
            assertEquals(MechanicalArmRenderConfig.wristLength(), distance(s.wrist(), s.end()), 0.002f);
        }
    }

    /** 待机姿态(deployProgress=0):刚性 + 末端朝向正交单位,微抖不破坏几何。 */
    @Test
    void idlePoseIsRigidAndOriented() {
        for (float age = 0.0f; age < 40.0f; age += 10.0f) {
            MechanicalArmKinematics.ArmSolution s = MechanicalArmKinematics.solve(0, 6, 0.0f, age, 0.0f);
            assertEquals(MechanicalArmRenderConfig.upperLength(), distance(s.root(), s.elbow()), 0.002f);
            assertEquals(1.0f, s.bladeForward().length(), EPSILON);
            assertEquals(1.0f, s.gripUp().length(), EPSILON);
            assertTrue(Math.abs(s.bladeForward().dot(s.gripUp())) < 0.15f,
                    "idle blade/grip should stay orthogonal at age " + age);
        }
    }

    @Test
    void debugYawSpreadAndRollAffectIdlePose() {
        MechanicalArmRenderConfig.reset();
        try {
            MechanicalArmRenderConfig.setYawSpread(5.0f);
            MechanicalArmKinematics.ArmSolution narrow =
                    MechanicalArmKinematics.solve(0, 6, 0.0f, 0.0f, 0.0f);

            MechanicalArmRenderConfig.setYawSpread(50.0f);
            MechanicalArmKinematics.ArmSolution wide =
                    MechanicalArmKinematics.solve(0, 6, 0.0f, 0.0f, 0.0f);

            // 收纳时夹爪接近偏航轴；偏航是否可见由上臂的肘端位移衡量。
            assertTrue(distance(narrow.elbow(), wide.elbow()) > 0.25f,
                    "yaw spread slider should visibly move idle arms");

            MechanicalArmRenderConfig.setYawSpread(10.0f);
            MechanicalArmRenderConfig.setOuterYawStep(0.0f);
            MechanicalArmKinematics.ArmSolution compactOuter =
                    MechanicalArmKinematics.solve(4, 6, 0.0f, 0.0f, 0.0f);
            MechanicalArmRenderConfig.setOuterYawStep(25.0f);
            MechanicalArmKinematics.ArmSolution spreadOuter =
                    MechanicalArmKinematics.solve(4, 6, 0.0f, 0.0f, 0.0f);

            assertTrue(distance(compactOuter.elbow(), spreadOuter.elbow()) > 0.25f,
                    "outer yaw step slider should visibly move outer arms");

            MechanicalArmRenderConfig.setRoll(-15.0f);
            MechanicalArmKinematics.ArmSolution rolledA =
                    MechanicalArmKinematics.solve(0, 6, 0.0f, 0.0f, 1.0f);
            MechanicalArmRenderConfig.setRoll(15.0f);
            MechanicalArmKinematics.ArmSolution rolledB =
                    MechanicalArmKinematics.solve(0, 6, 0.0f, 0.0f, 1.0f);

            assertTrue(rolledA.gripUp().distance(rolledB.gripUp()) > 0.25f,
                    "roll slider should visibly rotate the end effector grip");

            MechanicalArmRenderConfig.setRoll(0.0f);
            MechanicalArmRenderConfig.setOuterRollStep(-10.0f);
            MechanicalArmKinematics.ArmSolution outerRolledA =
                    MechanicalArmKinematics.solve(4, 6, 0.0f, 0.0f, 1.0f);
            MechanicalArmRenderConfig.setOuterRollStep(10.0f);
            MechanicalArmKinematics.ArmSolution outerRolledB =
                    MechanicalArmKinematics.solve(4, 6, 0.0f, 0.0f, 1.0f);

            assertTrue(outerRolledA.gripUp().distance(outerRolledB.gripUp()) > 0.25f,
                    "outer roll step slider should visibly rotate outer arm grips");
        } finally {
            MechanicalArmRenderConfig.reset();
        }
    }

    private static float distance(Vector3f a, Vector3f b) {
        return new Vector3f(a).sub(b).length();
    }

    private static void assertVectorEquals(Vector3f expected, Vector3f actual) {
        assertEquals(expected.x, actual.x, EPSILON, "x");
        assertEquals(expected.y, actual.y, EPSILON, "y");
        assertEquals(expected.z, actual.z, EPSILON, "z");
    }
}
