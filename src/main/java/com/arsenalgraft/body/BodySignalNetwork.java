package com.arsenalgraft.body;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Per-body blackboard used by organs to exchange protocol signals. */
public class BodySignalNetwork {

    private final Map<BodySignal, BodySignalValue> states = new EnumMap<>(BodySignal.class);
    private final Map<BodySignal, BodySignalValue> decayingStates = new EnumMap<>(BodySignal.class);
    private final Map<BodySignal, List<BodySignalValue>> pulses = new EnumMap<>(BodySignal.class);
    private double heatCapacity = 1;

    /** 热信号按容量归一：四倍容量同时使同量散热可吞吐四倍真实热量。 */
    public void setHeatCapacity(double capacity) {
        if (heatCapacity == capacity) return;
        decayingStates.computeIfPresent(BodySignal.HEAT,
                (signal, value) -> value.withStrength(value.strength() * heatCapacity / capacity));
        heatCapacity = capacity;
    }

    /**
     * 黑板的一份浅快照,用于失败回滚。
     *
     * <p>存在的理由:一条规则的效果是**一串**操作(常见形态是"先 consume 储备,再 emit 产出"),
     * 中途抛错会留下半状态——花了储备却没产出。规则求值器在施加效果前取一份快照,
     * 出错时整条规则回滚,避免坏数据把黑板搅成半截。</p>
     *
     * <p>只回滚黑板;已投递的伤害、已挂上的属性修饰符不在此列(它们不可撤销),
     * 所以效果列表里应把不可逆操作放在最后。</p>
     */
    public record Snapshot(Map<BodySignal, BodySignalValue> states,
                           Map<BodySignal, BodySignalValue> decayingStates,
                           Map<BodySignal, List<BodySignalValue>> pulses) {
    }

    /** 取一份可回滚的快照。 */
    @Nonnull
    public Snapshot snapshot() {
        Map<BodySignal, List<BodySignalValue>> pulseCopy = new EnumMap<>(BodySignal.class);
        for (Map.Entry<BodySignal, List<BodySignalValue>> entry : pulses.entrySet()) {
            pulseCopy.put(entry.getKey(), new ArrayList<>(entry.getValue()));
        }
        return new Snapshot(new EnumMap<>(states), new EnumMap<>(decayingStates), pulseCopy);
    }

    /** 恢复到某份快照。{@link BodySignalValue} 不可变,所以浅拷贝就够。 */
    public void restore(@Nonnull Snapshot snapshot) {
        states.clear();
        states.putAll(snapshot.states());
        decayingStates.clear();
        decayingStates.putAll(snapshot.decayingStates());
        pulses.clear();
        for (Map.Entry<BodySignal, List<BodySignalValue>> entry : snapshot.pulses().entrySet()) {
            pulses.put(entry.getKey(), new ArrayList<>(entry.getValue()));
        }
    }

    public void emit(@Nonnull BodySignalValue value) {
        if (value.signal() == BodySignal.HEAT) value = value.withStrength(value.strength() / heatCapacity);
        switch (value.signal().lifecycle()) {
            case PULSE -> pulses.computeIfAbsent(value.signal(), ignored -> new ArrayList<>()).add(value);
            case STATE -> states.put(value.signal(), value);
            case DECAYING_STATE -> {
                BodySignalValue current = decayingStates.get(value.signal());
                double strength = current != null ? current.strength() + value.strength() : value.strength();
                decayingStates.put(value.signal(),
                        BodySignalValue.of(value.signal(), strength, value.source(), value.subject()));
            }
        }
    }

    public void setState(@Nonnull BodySignal signal, double strength, @Nullable String source,
                         @Nullable String subject) {
        requireLifecycle(signal, BodySignalLifecycle.STATE);
        emit(BodySignalValue.of(signal, strength, source, subject));
    }

    public void pulse(@Nonnull BodySignal signal, double strength, @Nullable String source,
                      @Nullable String subject) {
        requireLifecycle(signal, BodySignalLifecycle.PULSE);
        emit(BodySignalValue.of(signal, strength, source, subject));
    }

    public void addDecayingState(@Nonnull BodySignal signal, double strength, @Nullable String source,
                                 @Nullable String subject) {
        requireLifecycle(signal, BodySignalLifecycle.DECAYING_STATE);
        emit(BodySignalValue.of(signal, strength, source, subject));
    }

    public void setDecayingState(@Nonnull BodySignal signal, double strength, @Nullable String source,
                                 @Nullable String subject) {
        requireLifecycle(signal, BodySignalLifecycle.DECAYING_STATE);
        decayingStates.put(signal, BodySignalValue.of(signal, strength, source, subject));
    }

    public Optional<BodySignalValue> read(@Nonnull BodySignal signal) {
        return switch (signal.lifecycle()) {
            case PULSE -> pulses(signal).stream().findFirst();
            case STATE -> Optional.ofNullable(states.get(signal));
            case DECAYING_STATE -> Optional.ofNullable(decayingStates.get(signal));
        };
    }

    public List<BodySignalValue> pulses(@Nonnull BodySignal signal) {
        requireLifecycle(signal, BodySignalLifecycle.PULSE);
        List<BodySignalValue> values = pulses.get(signal);
        if (values == null || values.isEmpty()) {
            return List.of();
        }
        return Collections.unmodifiableList(values);
    }

    public boolean has(@Nonnull BodySignal signal) {
        return read(signal).isPresent();
    }

    public void clear(@Nonnull BodySignal signal) {
        switch (signal.lifecycle()) {
            case PULSE -> pulses.remove(signal);
            case STATE -> states.remove(signal);
            case DECAYING_STATE -> decayingStates.remove(signal);
        }
    }

    public void endTick(double decayAmount) {
        pulses.clear();
        if (decayAmount <= 0.0) {
            return;
        }
        decayingStates.replaceAll((signal, value) -> value.withStrength(value.strength() - decayAmount));
        decayingStates.entrySet().removeIf(entry -> entry.getValue().strength() <= 0.0);
    }

    /** Same as {@link #endTick(double)} but each decaying signal decays at its own rate. */
    public void endTick(@Nonnull java.util.function.ToDoubleFunction<BodySignal> decayFor) {
        pulses.clear();
        decayingStates.replaceAll((signal, value) ->
                value.withStrength(value.strength() - Math.max(0.0, decayFor.applyAsDouble(signal))));
        decayingStates.entrySet().removeIf(entry -> entry.getValue().strength() <= 0.0);
    }

    private static void requireLifecycle(BodySignal signal, BodySignalLifecycle expected) {
        if (signal.lifecycle() != expected) {
            throw new IllegalArgumentException(signal.id() + " is " + signal.lifecycle() + ", not " + expected);
        }
    }
}
