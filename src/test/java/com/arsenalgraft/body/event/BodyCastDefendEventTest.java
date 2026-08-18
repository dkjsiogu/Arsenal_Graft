package com.arsenalgraft.body.event;

import com.arsenalgraft.body.BodyOrganRole;
import com.arsenalgraft.body.BodyPressure;
import com.arsenalgraft.body.BodyResource;
import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodyStage;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.body.organ.BodyContext;
import com.arsenalgraft.combat.CombatTuning;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BodyCastDefendEventTest {

    private static ModificationBodyProfile profile(BodyRoute route, BodyOrganRole role,
                                                   List<BodySignal> listens, List<BodySignal> outputs) {
        return new ModificationBodyProfile(route, BodyStage.MID, role,
                Map.<BodyResource, Integer>of(), Map.<BodyPressure, Integer>of(), listens, outputs);
    }

    private static ModificationBodyProfile voidAspect() {
        return profile(BodyRoute.MAGIC, BodyOrganRole.ACTUATOR, List.of(),
                List.of(BodySignal.SPELL_SIGNATURE, BodySignal.ARCANE_PRESSURE));
    }

    @Test
    void castWithCasterContractEmitsRequestThenSignatureAndPressure() {
        BodyEventOrgans.bootstrap();
        com.arsenalgraft.support.SharedRuleTestSupport.loadShippedRules();
        BodySignalNetwork net = new BodySignalNetwork();
        BodyContext ctx = BodyContext.detached(net, List.of(voidAspect()));

        BodyEvent event = BodyCastEvents.begin(ctx, 2, "entity:5");
        assertEquals(1, net.pulses(BodySignal.CAST_REQUEST).size());
        assertEquals(2.0, net.read(BodySignal.SPELL_CHANNEL_READY).orElseThrow().strength());

        BodyCastEvents.resolve(ctx, event, 2);
        assertEquals(2.0, net.read(BodySignal.SPELL_SIGNATURE).orElseThrow().strength());
        assertEquals(2.0, net.read(BodySignal.ARCANE_PRESSURE).orElseThrow().strength());
    }

    @Test
    void castWithoutCasterContractIsLoadBearingNoOp() {
        BodyEventOrgans.bootstrap();
        com.arsenalgraft.support.SharedRuleTestSupport.loadShippedRules();
        BodySignalNetwork net = new BodySignalNetwork();
        BodyContext ctx = BodyContext.detached(net, List.of()); // no caster installed

        BodyEvent event = BodyCastEvents.begin(ctx, 2, null);
        assertFalse(event.isSourced());
        BodyCastEvents.resolve(ctx, event, 2);

        assertTrue(net.pulses(BodySignal.CAST_REQUEST).isEmpty());
        assertFalse(net.has(BodySignal.SPELL_SIGNATURE));
    }

    @Test
    void echoChamberEchoesSignatureOnResolve() {
        BodyEventOrgans.bootstrap();
        com.arsenalgraft.support.SharedRuleTestSupport.loadShippedRules();
        BodySignalNetwork net = new BodySignalNetwork();
        ModificationBodyProfile echo = profile(BodyRoute.MAGIC, BodyOrganRole.RESERVOIR,
                List.of(BodySignal.SPELL_SIGNATURE),
                List.of(BodySignal.SPELL_SIGNATURE, BodySignal.ARCANE_PRESSURE));
        BodyContext ctx = BodyContext.detached(net, List.of(voidAspect(), echo));

        BodyEvent event = BodyCastEvents.begin(ctx, 1, null);
        BodyCastEvents.resolve(ctx, event, 1);
        // base signature 1, echoed +1 -> 2
        assertEquals(2.0, net.read(BodySignal.SPELL_SIGNATURE).orElseThrow().strength());
    }

    @Test
    void defendWithShieldAbsorbsAndReservoirStores() {
        BodyEventOrgans.bootstrap();
        com.arsenalgraft.support.SharedRuleTestSupport.loadShippedRules();
        BodySignalNetwork net = new BodySignalNetwork();
        ModificationBodyProfile shield = profile(BodyRoute.MECHANICAL, BodyOrganRole.ACTUATOR,
                List.of(BodySignal.INCOMING_PROJECTILE),
                List.of(BodySignal.PARRY_REQUEST, BodySignal.IMPACT_ABSORBED));
        ModificationBodyProfile reservoir = profile(BodyRoute.MECHANICAL, BodyOrganRole.RESERVOIR,
                List.of(BodySignal.IMPACT_ABSORBED), List.of(BodySignal.STORED_IMPACT));
        BodyContext ctx = BodyContext.detached(net, List.of(shield, reservoir));

        BodyEvent defend = new BodyEvent(BodyEventType.DEFEND, BodySourceArchetype.BODY,
                BodyRoute.GENERAL, 10.0, "entity:7");
        defend.addFlag(BodyEventFlag.PROJECTILE);
        BodyEventDispatcher.dispatch(ctx, defend);

        assertTrue(defend.bonus() > 0.0, "shield should absorb");
        assertTrue(net.has(BodySignal.STORED_IMPACT), "reservoir should store the absorbed impact");
    }

    @Test
    void defendWithoutShieldDoesNotAbsorb() {
        BodyEventOrgans.bootstrap();
        com.arsenalgraft.support.SharedRuleTestSupport.loadShippedRules();
        BodySignalNetwork net = new BodySignalNetwork();
        BodyContext ctx = BodyContext.detached(net, List.of()); // no shield

        BodyEvent defend = new BodyEvent(BodyEventType.DEFEND, BodySourceArchetype.BODY,
                BodyRoute.GENERAL, 10.0, "entity:7");
        BodyEventDispatcher.dispatch(ctx, defend);

        assertEquals(0.0, defend.bonus());
        assertFalse(net.has(BodySignal.STORED_IMPACT));
        // incoming was still sensed
        assertEquals(1, net.pulses(BodySignal.INCOMING_ATTACK).size());
    }

    @Test
    void resolveWithZeroCastsDoesNotEchoStaleSignature() {
        BodyEventOrgans.bootstrap();
        com.arsenalgraft.support.SharedRuleTestSupport.loadShippedRules();
        BodySignalNetwork net = new BodySignalNetwork();
        ModificationBodyProfile echo = profile(BodyRoute.MAGIC, BodyOrganRole.RESERVOIR,
                List.of(BodySignal.SPELL_SIGNATURE),
                List.of(BodySignal.SPELL_SIGNATURE, BodySignal.ARCANE_PRESSURE));
        BodyContext ctx = BodyContext.detached(net, List.of(voidAspect(), echo));

        BodyEvent first = BodyCastEvents.begin(ctx, 1, null);
        BodyCastEvents.resolve(ctx, first, 1);
        double signatureAfterCast = net.read(BodySignal.SPELL_SIGNATURE).orElseThrow().strength();

        // 书全冷却时的空放:resolve(0) 不得在不衰减的旧 signature 上继续回声。
        BodyEvent failed = BodyCastEvents.begin(ctx, 1, null);
        BodyCastEvents.resolve(ctx, failed, 0);

        assertEquals(signatureAfterCast, net.read(BodySignal.SPELL_SIGNATURE).orElseThrow().strength(),
                "failed cast must not echo the stale signature");
    }

    @Test
    void sameTickSecondDefendDoesNotDoubleStoreFirstAbsorption() {
        BodyEventOrgans.bootstrap();
        com.arsenalgraft.support.SharedRuleTestSupport.loadShippedRules();
        BodySignalNetwork net = new BodySignalNetwork();
        ModificationBodyProfile shield = profile(BodyRoute.MECHANICAL, BodyOrganRole.ACTUATOR,
                List.of(BodySignal.INCOMING_PROJECTILE),
                List.of(BodySignal.PARRY_REQUEST, BodySignal.IMPACT_ABSORBED));
        ModificationBodyProfile reservoir = profile(BodyRoute.MECHANICAL, BodyOrganRole.RESERVOIR,
                List.of(BodySignal.IMPACT_ABSORBED), List.of(BodySignal.STORED_IMPACT));
        BodyContext ctx = BodyContext.detached(net, List.of(shield, reservoir));

        BodyEvent first = new BodyEvent(BodyEventType.DEFEND, BodySourceArchetype.BODY,
                BodyRoute.GENERAL, 10.0, "entity:7");
        first.addFlag(BodyEventFlag.PROJECTILE);
        BodyEventDispatcher.dispatch(ctx, first);

        // 同 tick 第二次受击(中间没有 endTick 清脉冲):入库必须等于两次 bonus 之和,
        // 不得把第一次的 impact_absorbed 脉冲再存一遍。
        BodyEvent second = new BodyEvent(BodyEventType.DEFEND, BodySourceArchetype.BODY,
                BodyRoute.GENERAL, 6.0, "entity:8");
        second.addFlag(BodyEventFlag.PROJECTILE);
        BodyEventDispatcher.dispatch(ctx, second);

        assertEquals(first.bonus() + second.bonus(),
                net.read(BodySignal.STORED_IMPACT).orElseThrow().strength());
    }

    @Test
    void meleeDefendBudgetFollowsCombatTuningCap() {
        BodyEventOrgans.bootstrap();
        com.arsenalgraft.support.SharedRuleTestSupport.loadShippedRules();
        BodySignalNetwork net = new BodySignalNetwork();
        ModificationBodyProfile shield = profile(BodyRoute.MECHANICAL, BodyOrganRole.ACTUATOR,
                List.of(BodySignal.INCOMING_ATTACK),
                List.of(BodySignal.PARRY_REQUEST, BodySignal.IMPACT_ABSORBED));
        BodyContext ctx = BodyContext.detached(net, List.of(shield));

        BodyEvent defend = new BodyEvent(BodyEventType.DEFEND, BodySourceArchetype.BODY,
                BodyRoute.GENERAL, 5.0, "entity:7"); // 近战:无 PROJECTILE flag
        BodyEventDispatcher.dispatch(ctx, defend);

        assertEquals(Math.min(CombatTuning.maxMeleeParry(), 5.0 * CombatTuning.meleeParryRatio()),
                defend.bonus(), "melee parry must keep the ratio + cap budget");
    }

    @Test
    void throwingOrganDoesNotAbortRemainingOrgans() {
        List<BodyEventOrgan> snapshot = BodyEventRegistry.snapshotForTest();
        try {
            BodyEventRegistry.clearForTest();
            AtomicInteger ran = new AtomicInteger();
            BodyEventRegistry.register(organ(BodyEventType.MOVE, BodyEventRole.SOURCE, 0,
                    (ctx, event) -> { throw new IllegalStateException("boom"); }));
            BodyEventRegistry.register(organ(BodyEventType.MOVE, BodyEventRole.SOURCE, 1,
                    (ctx, event) -> ran.incrementAndGet()));

            BodyEvent event = new BodyEvent(BodyEventType.MOVE, BodySourceArchetype.BODY,
                    BodyRoute.GENERAL, 1.0, null);
            BodyEventDispatcher.dispatch(
                    BodyContext.detached(new BodySignalNetwork(), List.of()), event);

            assertEquals(1, ran.get(), "the organ after the throwing one must still run");
            assertTrue(event.isSourced(), "the surviving source must still authorise the event");
        } finally {
            BodyEventRegistry.restoreForTest(snapshot);
        }
    }

    @Test
    void moveWithoutFlywheelSourcesButProducesNoStoredImpact() {
        BodyEventOrgans.bootstrap();
        com.arsenalgraft.support.SharedRuleTestSupport.loadShippedRules();
        BodySignalNetwork net = new BodySignalNetwork();

        BodyEvent event = BodyMoveEvents.dispatch(BodyContext.detached(net, List.of()), 0.535D, "motion");

        assertTrue(event.isSourced());
        assertFalse(net.has(BodySignal.STORED_IMPACT));
        assertFalse(net.has(BodySignal.HEAT));
    }

    @Test
    void moveWithFlywheelContractStoresImpactAndHeat() {
        BodyEventOrgans.bootstrap();
        com.arsenalgraft.support.SharedRuleTestSupport.loadShippedRules();
        BodySignalNetwork net = new BodySignalNetwork();
        ModificationBodyProfile flywheel = profile(BodyRoute.MECHANICAL, BodyOrganRole.RESERVOIR,
                List.of(BodySignal.ATTACK_REQUEST, BodySignal.PARRY_REQUEST, BodySignal.FREE_LIMB),
                List.of(BodySignal.STORED_IMPACT, BodySignal.HEAT));

        BodyEvent event = BodyMoveEvents.dispatch(
                BodyContext.detached(net, List.of(flywheel)), 0.535D, "motion");

        assertTrue(event.isSourced());
        assertEquals(0.535D, net.read(BodySignal.STORED_IMPACT).orElseThrow().strength(), 0.0001D);
        assertEquals("inertial_flywheel", net.read(BodySignal.STORED_IMPACT).orElseThrow().source());
        assertEquals(0.13375D, net.read(BodySignal.HEAT).orElseThrow().strength(), 0.0001D);
    }

    @Test
    void zeroMagnitudeMoveIsLoadBearingNoOp() {
        BodyEventOrgans.bootstrap();
        com.arsenalgraft.support.SharedRuleTestSupport.loadShippedRules();
        BodySignalNetwork net = new BodySignalNetwork();

        BodyEvent event = BodyMoveEvents.dispatch(BodyContext.detached(net, List.of()), 0.0D, "motion");

        assertFalse(event.isSourced());
        assertFalse(net.has(BodySignal.STORED_IMPACT));
    }

    /**
     * 法术伤害的放大路径:{@code SpellDamageAmplifier} 在 Iron's 的 SpellDamageEvent 上补发一个
     * CAST 事件收乘区。它必须跑 AMPLIFIER(否则规则写的施法放大器——超载施法、法力过载、
     * 反馈环——对法术真实伤害完全无效,这正是修复前的状态:那条路只读 body.amplifies 静态数据),
     * 但必须跳过 REACTOR(record_cast 的奥压已在真实施法时记过一次,每次伤害再记就把奥压
     * 刷成了"命中次数"的函数)。
     */
    @Test
    void amplifyOnlyRunsAmplifiersButSkipsReactors() {
        BodyEventOrgans.bootstrap();
        com.arsenalgraft.support.SharedRuleTestSupport.loadShippedRules();
        BodySignalNetwork net = new BodySignalNetwork();
        BodyContext ctx = BodyContext.detached(net, List.of(voidAspect()));

        AtomicInteger reactorRuns = new AtomicInteger();
        BodyEventRegistry.register(organ(BodyEventType.CAST, BodyEventRole.AMPLIFIER, 500,
                (c, e) -> e.multiply(3.0D)));
        BodyEventRegistry.register(organ(BodyEventType.CAST, BodyEventRole.REACTOR, 500,
                (c, e) -> reactorRuns.incrementAndGet()));

        BodyEvent event = new BodyEvent(BodyEventType.CAST, BodySourceArchetype.CONDUIT,
                BodyRoute.MAGIC, 1000.0D, null);
        event.markSourced();
        BodyEventDispatcher.amplifyOnly(ctx, event);

        assertEquals(3.0D, event.multiplier(), 0.0001D, "AMPLIFIER 必须跑到,否则法术乘区丢失");
        assertEquals(0, reactorRuns.get(), "REACTOR 必须跳过,否则奥压按命中次数重复记账");
    }

    @Test
    void amplifyOnlyStaysLoadBearingWhenUnsourced() {
        BodyEventOrgans.bootstrap();
        BodySignalNetwork net = new BodySignalNetwork();
        BodyContext ctx = BodyContext.detached(net, List.of());

        BodyEvent event = new BodyEvent(BodyEventType.CAST, BodySourceArchetype.CONDUIT,
                BodyRoute.MAGIC, 1000.0D, null);
        BodyEventDispatcher.amplifyOnly(ctx, event); // 没 markSourced

        assertEquals(1.0D, event.multiplier(), 0.0001D, "未授权的事件不该被放大");
    }

    private static BodyEventOrgan organ(BodyEventType type, BodyEventRole role, int priority,
                                        BiConsumer<BodyContext, BodyEvent> action) {
        return new BodyEventOrgan() {
            @Override public BodyEventType eventType() { return type; }
            @Override public BodyEventRole role() { return role; }
            @Override public int priority() { return priority; }
            @Override public boolean matches(BodyContext context, BodyEvent event) { return true; }
            @Override public void onEvent(BodyContext context, BodyEvent event) { action.accept(context, event); }
        };
    }
}
