package com.arsenalgraft.body;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 信号网络生命周期合同:生命周期读写拒绝错误的信号种类、脉冲每 tick 清空、
 * 衰减态随时间衰减并归零移除。
 *
 * <p>此前的证明性器官(Validation* 三件套)已删除——信号链的"传感器→执行器→储库"
 * 语义现在由 {@link PlayerBodySignalRuntime} 的契约方法 + 事件器官承载,网络层只测
 * 它自己的生命周期语义。
 */
class BodySignalNetworkTest {

    @Test
    void statePulsesAndDecayLifecycleRespectSignalKinds() {
        BodySignalNetwork network = new BodySignalNetwork();

        // STATE:写入即覆盖
        network.setState(BodySignal.TARGET_LOCK, 0.9, "test", "entity:1");
        assertEquals(0.9, network.read(BodySignal.TARGET_LOCK).orElseThrow().strength());
        network.setState(BodySignal.TARGET_LOCK, 0.4, "test", "entity:1");
        assertEquals(0.4, network.read(BodySignal.TARGET_LOCK).orElseThrow().strength());

        // PULSE:追加,endTick 后清空
        network.pulse(BodySignal.ATTACK_REQUEST, 1.0, "test", "entity:1");
        assertEquals(1, network.pulses(BodySignal.ATTACK_REQUEST).size());
        network.endTick(2.0);
        assertFalse(network.has(BodySignal.ATTACK_REQUEST));

        // DECAYING_STATE:衰减并移除
        network.addDecayingState(BodySignal.STORED_IMPACT, 4.0, "test", null);
        assertTrue(network.has(BodySignal.STORED_IMPACT));
        network.endTick(1.0); // 4.0 → 3.0
        assertEquals(3.0, network.read(BodySignal.STORED_IMPACT).orElseThrow().strength(), 1e-6);
        network.endTick(20.0); // 归零 → 移除
        assertFalse(network.has(BodySignal.STORED_IMPACT));
    }

    @Test
    void lifecycleSpecificWritersRejectWrongSignalKinds() {
        BodySignalNetwork network = new BodySignalNetwork();

        assertThrows(IllegalArgumentException.class,
                () -> network.pulse(BodySignal.TARGET_LOCK, 1.0, "test", "target"));
        assertThrows(IllegalArgumentException.class,
                () -> network.setState(BodySignal.HEAT, 1.0, "test", null));
        assertThrows(IllegalArgumentException.class,
                () -> network.addDecayingState(BodySignal.CAST_REQUEST, 1.0, "test", null));
    }
}
