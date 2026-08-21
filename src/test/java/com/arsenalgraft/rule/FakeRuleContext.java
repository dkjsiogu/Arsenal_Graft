package com.arsenalgraft.rule;

import com.arsenalgraft.body.BodySignal;

import javax.annotation.Nonnull;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 单测用的 {@link RuleContext}:纯内存,无 Minecraft。
 *
 * <p>它的存在本身就是那条设计边界的证明——条件与表达式的求值不依赖 MC,
 * 所以战斗模拟器也能用同一份求值评估构筑。</p>
 */
final class FakeRuleContext implements RuleContext {

    private final Map<BodySignal, Double> signals = new EnumMap<>(BodySignal.class);
    private final Map<BodySignal, Integer> sources = new EnumMap<>(BodySignal.class);
    private final Map<SelfStat, Double> selfStats = new EnumMap<>(SelfStat.class);
    private final Map<String, Double> attributes = new HashMap<>();
    private final Map<EventField, Double> eventFields = new EnumMap<>(EventField.class);
    private final Map<String, Double> effects = new HashMap<>();
    private final Map<String, Double> victimEffects = new HashMap<>();

    private BuildIndex build = BuildIndex.EMPTY;
    private boolean hasEvent;
    private String eventRoute = "";
    private String eventFlag = "";
    private String damageType = "";

    FakeRuleContext signal(BodySignal signal, double strength) {
        signals.put(signal, strength);
        return this;
    }

    FakeRuleContext sources(BodySignal signal, int count) {
        sources.put(signal, count);
        return this;
    }

    FakeRuleContext self(SelfStat stat, double value) {
        selfStats.put(stat, value);
        return this;
    }

    FakeRuleContext attribute(String id, double value) {
        attributes.put(id, value);
        return this;
    }

    FakeRuleContext effect(String id, double level) {
        effects.put(id, level);
        return this;
    }

    FakeRuleContext victimEffect(String id, double level) {
        victimEffects.put(id, level);
        return this;
    }

    FakeRuleContext build(BuildIndex index) {
        this.build = index;
        return this;
    }

    FakeRuleContext event(EventField field, double value) {
        eventFields.put(field, value);
        this.hasEvent = true;
        return this;
    }

    FakeRuleContext eventRoute(String route) {
        this.eventRoute = route;
        this.hasEvent = true;
        return this;
    }

    FakeRuleContext withEventFlag(String flag) {
        this.eventFlag = flag;
        this.hasEvent = true;
        return this;
    }

    FakeRuleContext damageType(String type) {
        this.damageType = type;
        return this;
    }

    @Override
    public double signal(@Nonnull BodySignal signal) {
        return signals.getOrDefault(signal, 0.0D);
    }

    /** 假上下文用"信号 → 源"的简化模型:一条信号只有一个源,够覆盖排除/限定两种读法。 */
    private final Map<BodySignal, String> signalSourceNames = new EnumMap<>(BodySignal.class);

    FakeRuleContext signal(BodySignal signal, double strength, String source) {
        signals.put(signal, strength);
        signalSourceNames.put(signal, source);
        return this;
    }

    @Override
    public double signalFromSource(@Nonnull BodySignal signal, @Nonnull String source) {
        return source.equals(signalSourceNames.get(signal)) ? signal(signal) : 0.0D;
    }

    @Override
    public double signalExcludingSource(@Nonnull BodySignal signal, @Nonnull String excludedSource) {
        return excludedSource.equals(signalSourceNames.get(signal)) ? 0.0D : signal(signal);
    }

    @Override
    public int signalSources(@Nonnull BodySignal signal) {
        return sources.getOrDefault(signal, 0);
    }

    @Override
    public double self(@Nonnull SelfStat stat) {
        return selfStats.getOrDefault(stat, 0.0D);
    }

    @Override
    public double effect(@Nonnull String effectId) {
        return effects.getOrDefault(effectId, 0.0D);
    }

    @Override
    public double victimEffect(@Nonnull String effectId) {
        return victimEffects.getOrDefault(effectId, 0.0D);
    }

    @Override
    public double attribute(@Nonnull String attributeId) {
        return attributes.getOrDefault(attributeId, 0.0D);
    }

    @Nonnull
    @Override
    public BuildIndex build() {
        return build;
    }

    @Override
    public boolean hasEvent() {
        return hasEvent;
    }

    @Override
    public double event(@Nonnull EventField field) {
        return eventFields.getOrDefault(field, 0.0D);
    }

    @Nonnull
    @Override
    public String eventRoute() {
        return eventRoute;
    }

    @Nonnull
    @Override
    public String eventBus() {
        return eventBus;
    }

    private String eventBus = "";

    FakeRuleContext eventBus(String bus) {
        this.eventBus = bus;
        this.hasEvent = true;
        return this;
    }

    @Override
    public boolean eventFlag(@Nonnull String flag) {
        return !eventFlag.isEmpty() && eventFlag.equalsIgnoreCase(flag);
    }

    @Override
    public boolean damageTypeMatches(@Nonnull String typeOrTag) {
        return !damageType.isEmpty()
                && damageType.toLowerCase(Locale.ROOT).equals(typeOrTag.toLowerCase(Locale.ROOT));
    }
}
