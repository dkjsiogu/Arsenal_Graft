package com.arsenalgraft.rule;

import com.arsenalgraft.body.BodyRoute;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.ModificationBodyProfile;
import com.arsenalgraft.body.BodyOrganRole;
import com.arsenalgraft.body.BodyPressure;
import com.arsenalgraft.body.BodyResource;
import com.arsenalgraft.body.BodyStage;
import com.arsenalgraft.body.event.BodyEvent;
import com.arsenalgraft.body.event.BodyEventDispatcher;
import com.arsenalgraft.body.event.BodyEventOrgans;
import com.arsenalgraft.body.event.BodyEventType;
import com.arsenalgraft.body.event.BodySourceArchetype;
import com.arsenalgraft.body.organ.BodyContext;
import com.arsenalgraft.support.SharedRuleTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 迁移必须保住的承重性质:**拿掉规则,行为就停**。
 *
 * <p>把一批器官从 Java 类搬进数据包之后,最容易悄悄失去的就是这条——如果规则没加载时行为
 * 依然发生,说明还有一条硬编码路径在偷偷兜底,那"数据驱动"就是假的。
 * 这组测试对同一具身体跑两遍:装了共享规则 → 有效果;清空共享规则 → 零效果。</p>
 */
class MigratedRulesLoadBearingTest {

    @BeforeEach
    void setUp() {
        BodyEventOrgans.bootstrap();
    }

    @AfterEach
    void restore() {
        SharedRuleTestSupport.loadShippedRules();
    }

    @Test
    void mechanicalAttackHeatStopsWithoutItsRule() {
        // 发热与 secondary_attack 现在由 mechanical_attack.json 负责,门控是"有器官输出 secondary_attack"。
        BodySignalNetwork withRules = dispatchAttack(true);
        assertTrue(withRules.has(BodySignal.HEAT), "装了规则时机械攻击应当发热");
        assertTrue(withRules.has(BodySignal.SECONDARY_ATTACK), "装了规则时应当写 secondary_attack");

        BodySignalNetwork withoutRules = dispatchAttack(false);
        assertFalse(withoutRules.has(BodySignal.HEAT),
                "拿掉 mechanical_attack.json 后不该还有别的路径在偷偷发热");
        assertFalse(withoutRules.has(BodySignal.SECONDARY_ATTACK),
                "拿掉规则后不该还有别的路径在写 secondary_attack");
    }

    @Test
    void heatStopsWhenTheContractIsMissingEvenWithRulesLoaded() {
        // 规则在,但身体里没有输出 secondary_attack 的器官 —— 契约门控仍然要拦住它。
        SharedRuleTestSupport.loadShippedRules();
        BodySignalNetwork network = new BodySignalNetwork();
        BodyContext context = BodyContext.detached(network,
                List.of(profile(List.of(BodySignal.HEAT), List.of())));

        BodyEventDispatcher.dispatch(context, attackEvent());

        assertFalse(network.has(BodySignal.SECONDARY_ATTACK),
                "没有输出 secondary_attack 的器官时,契约门控应当拦住这条规则");
    }

    private static BodySignalNetwork dispatchAttack(boolean withRules) {
        if (withRules) {
            SharedRuleTestSupport.loadShippedRules();
        } else {
            SharedRuleTestSupport.clearRules();
        }
        BodySignalNetwork network = new BodySignalNetwork();
        // 一个输出 secondary_attack 的执行器 —— 老 Java 器官的契约门控要的就是它。
        BodyContext context = BodyContext.detached(network,
                List.of(profile(List.of(BodySignal.ATTACK_REQUEST),
                        List.of(BodySignal.SECONDARY_ATTACK, BodySignal.HEAT))));
        BodyEventDispatcher.dispatch(context, attackEvent());
        return network;
    }

    private static BodyEvent attackEvent() {
        BodyEvent event = new BodyEvent(BodyEventType.ATTACK, BodySourceArchetype.LIMB,
                BodyRoute.MECHANICAL, 2.0, "entity:1");
        // ATTACK 总线的 SOURCE 由机械臂器官授权;这里直接标记,聚焦在被迁移的修饰/响应两段上。
        event.markSourced();
        return event;
    }

    private static ModificationBodyProfile profile(List<BodySignal> listens, List<BodySignal> outputs) {
        return new ModificationBodyProfile(BodyRoute.MECHANICAL, BodyStage.MID, BodyOrganRole.ACTUATOR,
                Map.<BodyResource, Integer>of(), Map.<BodyPressure, Integer>of(), listens, outputs);
    }
}
