package com.arsenalgraft.rule;

import com.google.gson.JsonElement;

import javax.annotation.Nonnull;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 规则语言的三张开放注册表:表达式 / 条件 / 效果。
 *
 * <p>"开放"是重点——加一种新的算法、新的判定、新的效果,是往这里注册一个解析器,
 * 而不是改解析器的 switch。数据包侧因此永远只写数据;附属 mod 或 KubeJS 桥接也能扩。</p>
 *
 * <p>JSON 形状统一是**单键对象**:键名即类型,值即参数。
 * {@code {"mul": [...]}}、{@code {"signal": "heat"}}、{@code {"multiply_event": <expr>}}。
 * 条件另有一条捷径:任意值表达式配一个比较符就是条件({@code {"signal":"heat", ">=":40}}),
 * 所以 signal/count/self/attribute 不必各自再写一遍条件类型。</p>
 */
public final class RuleRegistries {

    /** 解析一个表达式的参数体。实现里可回调 {@link RuleParser} 递归解析子表达式。 */
    @FunctionalInterface
    public interface ValueParser {
        @Nonnull
        RuleValue parse(@Nonnull JsonElement arg, @Nonnull RuleParseException.Frame frame);
    }

    /** 解析一个条件的参数体。 */
    @FunctionalInterface
    public interface ConditionParser {
        @Nonnull
        RuleCondition parse(@Nonnull JsonElement arg, @Nonnull RuleParseException.Frame frame);
    }

    /** 解析一个效果的参数体。 */
    @FunctionalInterface
    public interface EffectParser {
        @Nonnull
        RuleEffect parse(@Nonnull JsonElement arg, @Nonnull RuleParseException.Frame frame);
    }

    private static final Map<String, ValueParser> VALUES = new ConcurrentHashMap<>();
    private static final Map<String, ConditionParser> CONDITIONS = new ConcurrentHashMap<>();
    private static final Map<String, EffectParser> EFFECTS = new ConcurrentHashMap<>();

    private RuleRegistries() {
    }

    public static void registerValue(@Nonnull String key, @Nonnull ValueParser parser) {
        VALUES.put(normalize(key), parser);
    }

    public static void registerCondition(@Nonnull String key, @Nonnull ConditionParser parser) {
        CONDITIONS.put(normalize(key), parser);
    }

    public static void registerEffect(@Nonnull String key, @Nonnull EffectParser parser) {
        EFFECTS.put(normalize(key), parser);
    }

    public static ValueParser value(@Nonnull String key) {
        return VALUES.get(normalize(key));
    }

    public static ConditionParser condition(@Nonnull String key) {
        return CONDITIONS.get(normalize(key));
    }

    public static EffectParser effect(@Nonnull String key) {
        return EFFECTS.get(normalize(key));
    }

    /** 已注册的表达式键,排序后用于错误信息里的"可用值"提示。 */
    @Nonnull
    public static Set<String> valueKeys() {
        return sorted(VALUES);
    }

    @Nonnull
    public static Set<String> conditionKeys() {
        return sorted(CONDITIONS);
    }

    @Nonnull
    public static Set<String> effectKeys() {
        return sorted(EFFECTS);
    }

    private static Set<String> sorted(Map<String, ?> map) {
        return new java.util.TreeSet<>(map.keySet());
    }

    private static String normalize(String key) {
        return key.trim().toLowerCase(Locale.ROOT);
    }

    /** 仅供单测:重置注册表到内置集合。 */
    public static synchronized void resetToBuiltins() {
        VALUES.clear();
        CONDITIONS.clear();
        EFFECTS.clear();
        bootstrapped = false;
        bootstrap();
    }

    private static volatile boolean bootstrapped = false;

    /** 注册全部内置项。mod 构造期调用一次;重复调用无副作用。 */
    public static synchronized void bootstrap() {
        if (bootstrapped) {
            return;
        }
        bootstrapped = true;
        BuiltinValues.register();
        BuiltinConditions.register();
        BuiltinEffects.register();
    }

    /** 供错误信息用的稳定顺序快照。 */
    @Nonnull
    static Map<String, ValueParser> valuesView() {
        return new LinkedHashMap<>(VALUES);
    }
}
