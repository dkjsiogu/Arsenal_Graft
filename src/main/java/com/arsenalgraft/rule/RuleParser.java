package com.arsenalgraft.rule;

import com.arsenalgraft.body.event.BodyEventRole;
import com.arsenalgraft.body.event.BodyEventType;
import com.arsenalgraft.body.organ.BodyTickPhase;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nonnull;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 把改造模板里的 {@code rules} 数组解析成 {@link BodyRule}。
 *
 * <p>三种语法形状:</p>
 * <ul>
 *   <li><b>表达式</b>——裸数字是常量;否则是单键对象,键名即算子:
 *       {@code {"signal":"heat"}}、{@code {"mul":[a, b]}}、
 *       {@code {"count":{"organs_wired":"stored_impact"}}}。</li>
 *   <li><b>条件</b>——{@code all}/{@code any}/{@code not} 组合;或"值表达式 + 比较符"
 *       ({@code {"signal":"heat", ">=":40}},可多个比较符表示区间);或专用条件单键对象。</li>
 *   <li><b>效果</b>——单键对象,键名即效果,值即参数。</li>
 * </ul>
 *
 * <p>出错一律抛 {@link RuleParseException},带 {@code rules[2].then[0].mul[1]} 这样的路径,
 * 让数据包作者能直接定位。</p>
 */
public final class RuleParser {

    /** 比较符。多个同时出现即取交集(区间判定)。 */
    private static final Set<String> OPERATORS = Set.of(">", ">=", "<", "<=", "==", "!=");

    private static final String KEY_WHEN = "when";
    private static final String KEY_IF = "if";
    private static final String KEY_THEN = "then";
    private static final String KEY_PRIORITY = "priority";

    private RuleParser() {
    }

    // ==================== 规则数组 ====================

    /**
     * 解析模板顶层的 {@code rules} 数组。模板没有该字段时返回空列表(绝大多数现存模板)。
     *
     * @throws RuleParseException 任一规则不合法。调用方(数据加载器)按模板粒度捕获,
     *                            让一个坏模板不影响其它模板加载。
     */
    @Nonnull
    public static List<BodyRule> parseRules(@Nonnull ResourceLocation source, @Nonnull JsonObject templateJson) {
        if (!templateJson.has("rules")) {
            return List.of();
        }
        // 自保:内置算子/条件/效果必须先注册,否则解析会把所有效果判成"未知"。
        // 让解析入口自己保证,而不是要求每个调用方都记得——模组构造、数据包重载、
        // 战斗模拟器、单测是四条不同的进入路径,靠约定迟早漏一条(模拟器就漏过)。
        RuleRegistries.bootstrap();
        RuleParseException.Frame frame = new RuleParseException.Frame();
        frame.pushField("rules");
        JsonElement element = templateJson.get("rules");
        if (!element.isJsonArray()) {
            throw frame.fail("必须是数组");
        }
        JsonArray array = element.getAsJsonArray();
        List<BodyRule> rules = new ArrayList<>(array.size());
        for (int i = 0; i < array.size(); i++) {
            frame.pushIndex(i);
            rules.add(parseRule(source, i, array.get(i), frame));
            frame.pop();
        }
        frame.pop();
        // 出口即有序:调用方无需再关心顺序,也不会因为忘记排序而引入不确定性。
        return BodyRule.sorted(rules);
    }

    @Nonnull
    private static BodyRule parseRule(@Nonnull ResourceLocation source, int index,
                                      @Nonnull JsonElement element,
                                      @Nonnull RuleParseException.Frame frame) {
        JsonObject json = expectObject(element, frame);
        if (!json.has(KEY_WHEN)) {
            throw frame.fail("缺少 when(挂载点)");
        }
        if (!json.has(KEY_THEN)) {
            throw frame.fail("缺少 then(效果列表)");
        }

        frame.pushField(KEY_WHEN);
        RuleTrigger trigger = parseTrigger(json.get(KEY_WHEN), frame);
        frame.pop();

        RuleCondition condition = RuleCondition.ALWAYS;
        if (json.has(KEY_IF)) {
            frame.pushField(KEY_IF);
            condition = parseCondition(json.get(KEY_IF), frame);
            frame.pop();
        }

        frame.pushField(KEY_THEN);
        List<RuleEffect> effects = parseEffects(json.get(KEY_THEN), frame);
        frame.pop();

        if (effects.isEmpty()) {
            throw frame.fail("then 不能为空——一条什么都不做的规则多半是写错了");
        }

        // priority 只在"同一挂载点上多条规则彼此有先后依赖"时才需要写;缺省 0。
        int priority = 0;
        if (json.has(KEY_PRIORITY)) {
            frame.pushField(KEY_PRIORITY);
            JsonElement value = json.get(KEY_PRIORITY);
            if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
                throw frame.fail("必须是整数");
            }
            double priorityValue = value.getAsDouble();
            if (priorityValue != Math.floor(priorityValue)) {
                throw frame.fail("必须是整数(收到 " + priorityValue + ",getAsInt 会静默截断)");
            }
            priority = (int) priorityValue;
            frame.pop();
        }
        return new BodyRule(source, index, priority, trigger, condition, effects);
    }

    // ==================== 挂载点 ====================

    /**
     * 解析 {@code when}。接受总线简写字符串({@code "attack"})或对象形式
     * ({@code {"bus":"attack","role":"amplifier"}} / {@code {"tick":"sense"}} /
     * {@code {"lifecycle":"install"}} / {@code {"damage":"taken"}})。
     */
    @Nonnull
    public static RuleTrigger parseTrigger(@Nonnull JsonElement element,
                                           @Nonnull RuleParseException.Frame frame) {
        if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) {
            BodyEventType bus = busByName(element.getAsString());
            if (bus == null) {
                throw frame.fail("未知总线 '" + element.getAsString() + "',可用: " + busNames()
                        + ";其它挂载点请用对象形式,如 {\"tick\":\"sense\"}");
            }
            return RuleTrigger.bus(bus, BodyEventRole.REACTOR);
        }
        JsonObject json = expectObject(element, frame);
        if (json.has("bus")) {
            BodyEventType bus = busByName(getString(json, "bus", frame));
            if (bus == null) {
                throw frame.fail("未知总线 '" + getString(json, "bus", frame) + "',可用: " + busNames());
            }
            // 角色即派发顺序;省略默认 REACTOR——"这件事发生之后,我做点什么"是最常见的意图。
            BodyEventRole role = BodyEventRole.REACTOR;
            if (json.has("role")) {
                role = roleByName(getString(json, "role", frame));
                if (role == null) {
                    throw frame.fail("未知角色 '" + getString(json, "role", frame)
                            + "',可用: source / amplifier / modifier / reactor");
                }
            }
            return RuleTrigger.bus(bus, role);
        }
        if (json.has("tick")) {
            BodyTickPhase phase = phaseByName(getString(json, "tick", frame));
            if (phase == null || phase == BodyTickPhase.DECAY) {
                throw frame.fail("未知 tick 相位 '" + getString(json, "tick", frame)
                        + "',可用: sense / hub / act / govern / consequence(decay 是流水线尾,不可挂载)");
            }
            return RuleTrigger.tick(phase);
        }
        if (json.has("lifecycle")) {
            RuleTrigger.Lifecycle lifecycle = RuleTrigger.Lifecycle.byId(getString(json, "lifecycle", frame));
            if (lifecycle == null) {
                throw frame.fail("未知生命周期挂载点,可用: install / uninstall");
            }
            return RuleTrigger.lifecycle(lifecycle);
        }
        if (json.has("damage")) {
            RuleTrigger.DamageDirection direction =
                    RuleTrigger.DamageDirection.byId(getString(json, "damage", frame));
            if (direction == null) {
                throw frame.fail("未知伤害方向,可用: dealt / taken");
            }
            return RuleTrigger.damage(direction);
        }
        throw frame.fail("无法识别的挂载点,需要 bus / tick / lifecycle / damage 之一");
    }

    // ==================== 条件 ====================

    /**
     * 解析条件。三条路径按顺序尝试:逻辑组合 → 值表达式+比较符 → 专用条件。
     */
    @Nonnull
    public static RuleCondition parseCondition(@Nonnull JsonElement element,
                                               @Nonnull RuleParseException.Frame frame) {
        JsonObject json = expectObject(element, frame);
        if (json.size() == 0) {
            throw frame.fail("空条件对象");
        }

        // 1) 逻辑组合
        if (json.has("all")) {
            return allOf(parseConditionList(json.get("all"), "all", frame));
        }
        if (json.has("any")) {
            return anyOf(parseConditionList(json.get("any"), "any", frame));
        }
        if (json.has("not")) {
            frame.pushField("not");
            RuleCondition inner = parseCondition(json.get("not"), frame);
            frame.pop();
            return context -> !inner.test(context);
        }

        // 2) 值表达式 + 比较符(可多个比较符 = 区间)
        List<String> operators = new ArrayList<>();
        List<String> subjects = new ArrayList<>();
        for (String key : json.keySet()) {
            if (OPERATORS.contains(key)) {
                operators.add(key);
            } else {
                subjects.add(key);
            }
        }
        if (!operators.isEmpty()) {
            if (subjects.size() != 1) {
                throw frame.fail("比较条件需要正好一个值表达式键,现在有 " + subjects.size()
                        + " 个: " + subjects);
            }
            String subjectKey = subjects.get(0);
            JsonObject subjectJson = new JsonObject();
            subjectJson.add(subjectKey, json.get(subjectKey));
            RuleValue left = parseValue(subjectJson, frame);
            List<RuleCondition> comparisons = new ArrayList<>(operators.size());
            for (String operator : operators) {
                frame.pushField(operator);
                RuleValue right = parseValue(json.get(operator), frame);
                frame.pop();
                comparisons.add(comparison(operator, left, right));
            }
            return allOf(comparisons);
        }

        // 3) 专用条件(单键)
        if (json.size() != 1) {
            throw frame.fail("条件对象需要正好一个键(或配比较符使用),现在有 "
                    + json.size() + " 个: " + json.keySet());
        }
        Map.Entry<String, JsonElement> entry = json.entrySet().iterator().next();
        String key = entry.getKey();
        RuleRegistries.ConditionParser parser = RuleRegistries.condition(key);
        if (parser == null) {
            // 值表达式忘了写比较符是最常见的错法,单独给一句更有用的提示。
            if (RuleRegistries.value(key) != null) {
                throw frame.fail("'" + key + "' 是值表达式,不是条件——需要配比较符,"
                        + "例如 {\"" + key + "\": ..., \">=\": 10}");
            }
            throw frame.fail("未知条件 '" + key + "',可用: " + RuleRegistries.conditionKeys());
        }
        frame.pushField(key);
        try {
            return parser.parse(entry.getValue(), frame);
        } finally {
            frame.pop();
        }
    }

    private static List<RuleCondition> parseConditionList(@Nonnull JsonElement element,
                                                          @Nonnull String field,
                                                          @Nonnull RuleParseException.Frame frame) {
        frame.pushField(field);
        if (!element.isJsonArray()) {
            throw frame.fail("必须是数组");
        }
        JsonArray array = element.getAsJsonArray();
        if (array.isEmpty()) {
            throw frame.fail("不能为空数组");
        }
        List<RuleCondition> conditions = new ArrayList<>(array.size());
        for (int i = 0; i < array.size(); i++) {
            frame.pushIndex(i);
            conditions.add(parseCondition(array.get(i), frame));
            frame.pop();
        }
        frame.pop();
        return conditions;
    }

    @Nonnull
    private static RuleCondition allOf(@Nonnull List<RuleCondition> conditions) {
        if (conditions.size() == 1) {
            return conditions.get(0);
        }
        List<RuleCondition> copy = List.copyOf(conditions);
        return context -> {
            for (RuleCondition condition : copy) {
                if (!condition.test(context)) {
                    return false;
                }
            }
            return true;
        };
    }

    @Nonnull
    private static RuleCondition anyOf(@Nonnull List<RuleCondition> conditions) {
        if (conditions.size() == 1) {
            return conditions.get(0);
        }
        List<RuleCondition> copy = List.copyOf(conditions);
        return context -> {
            for (RuleCondition condition : copy) {
                if (condition.test(context)) {
                    return true;
                }
            }
            return false;
        };
    }

    /**
     * 浮点比较。{@code ==} / {@code !=} 用相对误差容差,避免数据包作者被
     * {@code 0.1+0.2 != 0.3} 这种事咬到。
     */
    @Nonnull
    private static RuleCondition comparison(@Nonnull String operator,
                                            @Nonnull RuleValue left,
                                            @Nonnull RuleValue right) {
        return switch (operator) {
            case ">" -> context -> left.eval(context) > right.eval(context);
            case ">=" -> context -> left.eval(context) >= right.eval(context);
            case "<" -> context -> left.eval(context) < right.eval(context);
            case "<=" -> context -> left.eval(context) <= right.eval(context);
            case "==" -> context -> nearlyEqual(left.eval(context), right.eval(context));
            case "!=" -> context -> !nearlyEqual(left.eval(context), right.eval(context));
            default -> throw new IllegalStateException("Unhandled operator: " + operator);
        };
    }

    static boolean nearlyEqual(double a, double b) {
        if (a == b) {
            return true;
        }
        double scale = Math.max(1.0D, Math.max(Math.abs(a), Math.abs(b)));
        return Math.abs(a - b) <= 1.0e-9D * scale;
    }

    // ==================== 表达式 ====================

    /** 解析一个数值表达式:裸数字是常量,否则是单键对象。 */
    @Nonnull
    public static RuleValue parseValue(@Nonnull JsonElement element,
                                       @Nonnull RuleParseException.Frame frame) {
        if (element.isJsonPrimitive()) {
            JsonPrimitive primitive = element.getAsJsonPrimitive();
            if (primitive.isNumber()) {
                double value = primitive.getAsDouble();
                if (!Double.isFinite(value)) {
                    throw frame.fail("数值必须有限,不能是 NaN/Infinity");
                }
                return RuleValue.constant(value);
            }
            if (primitive.isBoolean()) {
                return RuleValue.constant(primitive.getAsBoolean() ? 1.0D : 0.0D);
            }
            throw frame.fail("字符串不能直接作为数值表达式;要读信号请写 {\"signal\": \""
                    + primitive.getAsString() + "\"}");
        }
        JsonObject json = expectObject(element, frame);
        if (json.size() != 1) {
            throw frame.fail("表达式对象需要正好一个键,现在有 " + json.size() + " 个: " + json.keySet());
        }
        Map.Entry<String, JsonElement> entry = json.entrySet().iterator().next();
        String key = entry.getKey();
        RuleRegistries.ValueParser parser = RuleRegistries.value(key);
        if (parser == null) {
            throw frame.fail("未知表达式 '" + key + "',可用: " + RuleRegistries.valueKeys());
        }
        frame.pushField(key);
        try {
            return parser.parse(entry.getValue(), frame);
        } finally {
            frame.pop();
        }
    }

    /** 解析一个表达式数组(算术算子的参数)。 */
    @Nonnull
    public static List<RuleValue> parseValueList(@Nonnull JsonElement element,
                                                 int minSize,
                                                 @Nonnull RuleParseException.Frame frame) {
        if (!element.isJsonArray()) {
            throw frame.fail("必须是数组");
        }
        JsonArray array = element.getAsJsonArray();
        if (array.size() < minSize) {
            throw frame.fail("至少需要 " + minSize + " 个参数,现在有 " + array.size() + " 个");
        }
        List<RuleValue> values = new ArrayList<>(array.size());
        for (int i = 0; i < array.size(); i++) {
            frame.pushIndex(i);
            values.add(parseValue(array.get(i), frame));
            frame.pop();
        }
        return values;
    }

    // ==================== 效果 ====================

    @Nonnull
    private static List<RuleEffect> parseEffects(@Nonnull JsonElement element,
                                                 @Nonnull RuleParseException.Frame frame) {
        if (!element.isJsonArray()) {
            throw frame.fail("必须是数组");
        }
        JsonArray array = element.getAsJsonArray();
        List<RuleEffect> effects = new ArrayList<>(array.size());
        for (int i = 0; i < array.size(); i++) {
            frame.pushIndex(i);
            effects.add(parseEffect(array.get(i), frame));
            frame.pop();
        }
        return effects;
    }

    /** 解析一个效果:单键对象,键名即效果。 */
    @Nonnull
    public static RuleEffect parseEffect(@Nonnull JsonElement element,
                                         @Nonnull RuleParseException.Frame frame) {
        JsonObject json = expectObject(element, frame);
        if (json.size() != 1) {
            throw frame.fail("效果对象需要正好一个键,现在有 " + json.size() + " 个: " + json.keySet());
        }
        Map.Entry<String, JsonElement> entry = json.entrySet().iterator().next();
        String key = entry.getKey();
        RuleRegistries.EffectParser parser = RuleRegistries.effect(key);
        if (parser == null) {
            throw frame.fail("未知效果 '" + key + "',可用: " + RuleRegistries.effectKeys());
        }
        frame.pushField(key);
        try {
            return parser.parse(entry.getValue(), frame);
        } finally {
            frame.pop();
        }
    }

    // ==================== 小工具 ====================

    @Nonnull
    public static JsonObject expectObject(@Nonnull JsonElement element,
                                          @Nonnull RuleParseException.Frame frame) {
        if (!element.isJsonObject()) {
            throw frame.fail("必须是对象");
        }
        return element.getAsJsonObject();
    }

    @Nonnull
    public static String expectString(@Nonnull JsonElement element,
                                      @Nonnull RuleParseException.Frame frame) {
        if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
            throw frame.fail("必须是字符串");
        }
        return element.getAsString();
    }

    @Nonnull
    public static String getString(@Nonnull JsonObject json, @Nonnull String field,
                                   @Nonnull RuleParseException.Frame frame) {
        if (!json.has(field)) {
            throw frame.fail("缺少字段 '" + field + "'");
        }
        frame.pushField(field);
        try {
            return expectString(json.get(field), frame);
        } finally {
            frame.pop();
        }
    }

    /**
     * 读一个数值字段;字段缺失时用默认值。数值位一律走表达式解析,
     * 所以效果参数天然支持"倍率从构筑算出来"。
     */
    @Nonnull
    public static RuleValue getValue(@Nonnull JsonObject json, @Nonnull String field,
                                     @Nonnull RuleValue fallback,
                                     @Nonnull RuleParseException.Frame frame) {
        if (!json.has(field)) {
            return fallback;
        }
        frame.pushField(field);
        try {
            return parseValue(json.get(field), frame);
        } finally {
            frame.pop();
        }
    }

    /** 读一个必填的数值字段。 */
    @Nonnull
    public static RuleValue requireValue(@Nonnull JsonObject json, @Nonnull String field,
                                         @Nonnull RuleParseException.Frame frame) {
        if (!json.has(field)) {
            throw frame.fail("缺少字段 '" + field + "'");
        }
        return getValue(json, field, RuleValue.constant(0.0D), frame);
    }

    private static BodyEventType busByName(String name) {
        String normalized = name.trim().toUpperCase(Locale.ROOT);
        for (BodyEventType type : BodyEventType.values()) {
            if (type.name().equals(normalized)) {
                return type;
            }
        }
        return null;
    }

    private static BodyEventRole roleByName(String name) {
        String normalized = name.trim().toUpperCase(Locale.ROOT);
        for (BodyEventRole role : BodyEventRole.values()) {
            if (role.name().equals(normalized)) {
                return role;
            }
        }
        return null;
    }

    private static BodyTickPhase phaseByName(String name) {
        String normalized = name.trim().toUpperCase(Locale.ROOT);
        for (BodyTickPhase phase : BodyTickPhase.values()) {
            if (phase.name().equals(normalized)) {
                return phase;
            }
        }
        return null;
    }

    private static Set<String> busNames() {
        Set<String> names = new LinkedHashSet<>();
        for (BodyEventType type : BodyEventType.values()) {
            names.add(type.name().toLowerCase(Locale.ROOT));
        }
        return names;
    }
}
