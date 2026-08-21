package com.arsenalgraft.rule;

import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.combat.CombatAmplifiers;
import com.arsenalgraft.combat.CombatTuning;
import com.arsenalgraft.integration.curios.CuriosCompat;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import javax.annotation.Nonnull;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 内置数值表达式。
 *
 * <p>分三类:</p>
 * <ul>
 *   <li><b>读身体</b>——{@code signal} / {@code signal_sources} / {@code self} / {@code attribute} / {@code event};</li>
 *   <li><b>读构筑</b>——{@code count},让"装了什么"本身成为数值来源(见 {@link BuildIndex});</li>
 *   <li><b>算术</b>——{@code add/sub/mul/div/min/max/pow/clamp/abs/floor/ceil}。</li>
 * </ul>
 */
final class BuiltinValues {

    private BuiltinValues() {
    }

    static void register() {
        registerBodyReads();
        registerEffectReads();
        registerVitality();
        registerCurios();
        registerCount();
        registerAmplifier();
        registerArithmetic();
    }

    // ==================== 读身体 ====================

    private static void registerBodyReads() {
        // {"signal": "heat"} 读全部;{"signal": {"id":"heat", "excludeSource":"body_load"}}
        // 只读"活体"部分。后者不是花活:压力熔炉这类器官必须把安装负荷的静态基线排除在外,
        // 否则玩家一装满改造就凭空满足开炉条件。
        RuleRegistries.registerValue("signal", (arg, frame) -> {
            if (arg.isJsonPrimitive()) {
                BodySignal signal = parseSignal(RuleParser.expectString(arg, frame), frame);
                return context -> context.signal(signal);
            }
            JsonObject json = RuleParser.expectObject(arg, frame);
            BodySignal signal = parseSignal(RuleParser.getString(json, "id", frame), frame);
            if (json.has("source") && json.has("excludeSource")) {
                throw frame.fail("source 与 excludeSource 互斥,不能同时指定");
            }
            if (json.has("source")) {
                String source = RuleParser.getString(json, "source", frame);
                return context -> context.signalFromSource(signal, source);
            }
            if (json.has("excludeSource")) {
                String excluded = RuleParser.getString(json, "excludeSource", frame);
                return context -> context.signalExcludingSource(signal, excluded);
            }
            return context -> context.signal(signal);
        });

        RuleRegistries.registerValue("signal_sources", (arg, frame) -> {
            BodySignal signal = parseSignal(RuleParser.expectString(arg, frame), frame);
            return context -> context.signalSources(signal);
        });

        RuleRegistries.registerValue("self", (arg, frame) -> {
            String id = RuleParser.expectString(arg, frame);
            SelfStat stat;
            try {
                stat = SelfStat.fromId(id);
            } catch (IllegalArgumentException e) {
                throw frame.fail("未知自身状态 '" + id + "',可用: " + selfStatIds());
            }
            return context -> context.self(stat);
        });

        RuleRegistries.registerValue("victim", (arg, frame) -> {
            String id = RuleParser.expectString(arg, frame);
            VictimStat stat;
            try {
                stat = VictimStat.fromId(id);
            } catch (IllegalArgumentException e) {
                throw frame.fail("未知承伤者状态 '" + id + "',可用: " + VictimStat.ids());
            }
            return context -> context.victim(stat);
        });

        RuleRegistries.registerValue("attribute", (arg, frame) -> {
            String id = RuleParser.expectString(arg, frame);
            return context -> context.attribute(id);
        });

        RuleRegistries.registerValue("event", (arg, frame) -> {
            String id = RuleParser.expectString(arg, frame);
            EventField field;
            try {
                field = EventField.fromId(id);
            } catch (IllegalArgumentException e) {
                throw frame.fail("未知事件字段 '" + id + "',可用: " + eventFieldIds());
            }
            return context -> context.event(field);
        });
    }

    // ==================== 读构筑 ====================

    /**
     * {@code amp_multiplier} —— 深度构筑的乘区,**放大器脱糖后的落点**。
     *
     * <p>它把 {@code body.amplifies} / {@code body.selfClass} 声明喂给
     * {@link AmplifierSolver},取出命中当前事件的类目乘区之积。于是"放大器"不再是一个
     * Java 器官品类,而是一条普通规则:
     * {@code {"when":{"bus":"attack","role":"amplifier"},"then":[{"multiply_event":{"amp_multiplier":{}}}]}}。</p>
     *
     * <p>类目命中规则(与脱糖前的 AmplifierPassOrgan 一致):内置总线类目按事件总线直接匹配;
     * 主题类目(kinetic/arcane/flesh…)查 {@code amplifier_classes.json},要求事件总线 ∈ buses
     * 且事件路线 ∈ routes。</p>
     *
     * <p>没有任何放大器契约时返回 1.0 —— 放大器单独站着是死的。</p>
     */
    private static void registerAmplifier() {
        RuleRegistries.registerValue("amp_multiplier", (arg, frame) -> context -> {
            if (context.build().amplifierEntries().isEmpty()) {
                return 1.0D;
            }
            // 与 SpellDamageAmplifier 共用 CombatAmplifiers:规则内与铁魔法事件吃同一个乘区。
            return CombatAmplifiers.multiplierFor(context.build(), context.eventBus(), context.eventRoute());
        });
    }

    // ==================== 药水效果读数(Iron's 增幅法术联动) ====================

    /**
     * {@code effect} —— 读身体上的药水效果等级(amplifier+1,即"效果 I"=1)。
     * <pre>
     * {"effect": "irons_spellbooks:hastened"}                     // 自身
     * {"effect": {"id": "irons_spellbooks:fortify", "target": "victim"}}
     * </pre>
     * Iron's 的增幅法术(HASTENED/FORTIFY/ECHOING_STRIKES/OAKSKIN…)落在这里,
     * 改造规则可以按"身上有没有增幅法术"开倍率/加属性,实现改造 × 铁魔法联动。
     */
    private static void registerEffectReads() {
        RuleRegistries.registerValue("effect", (arg, frame) -> {
            String id;
            boolean victim;
            if (arg.isJsonPrimitive()) {
                id = RuleParser.expectString(arg, frame);
                victim = false;
            } else {
                JsonObject json = RuleParser.expectObject(arg, frame);
                id = RuleParser.getString(json, "id", frame);
                String target = json.has("target") ? RuleParser.getString(json, "target", frame) : "self";
                victim = "victim".equalsIgnoreCase(target.trim());
            }
            return context -> victim ? context.victimEffect(id) : context.effect(id);
        });
    }

    // ==================== Curios 读数 ====================

    /**
     * {@code curios} —— 玩家装备的 Curios 首饰数量与属性。
     * <pre>
     * {"curios": "equipped_count"}                     // 已装备 Curios 数量
     * {"curios": {"attribute": "irons_spellbooks:spell_power"}}  // 所有 Curios 上某属性的总和
     * </pre>
     * Curios 未加载时均返回 0。
     */
    private static void registerCurios() {
        RuleRegistries.registerValue("curios", (arg, frame) -> {
            if (arg.isJsonPrimitive() && arg.getAsJsonPrimitive().isString()) {
                String id = arg.getAsString().trim().toLowerCase(Locale.ROOT);
                if (!"equipped_count".equals(id)) {
                    throw frame.fail("未知 curios 读数 '" + id
                            + "',可用: equipped_count; "
                            + "属性查询请写成 {\"attribute\": \"irons_spellbooks:spell_power\"}");
                }
                return context -> context.curiosEquippedCount();
            }
            JsonObject json = RuleParser.expectObject(arg, frame);
            if (!json.has("attribute")) {
                throw frame.fail("curios 对象必须有 attribute 字段");
            }
            String attributeId = RuleParser.getString(json, "attribute", frame);
            return context -> context.curiosAttribute(attributeId);
        });
    }

    // ==================== 生命力指数律 ====================

    /**
     * {@code vitality_multiplier} —— 每件带 vitality 标签的血装把生命乘区抬高一个底数:
     * <pre>
     *   vitality_multiplier = min(VITALITY_CAP, VITALITY_BASE ^ count(organs_with_tag "vitality"))
     * </pre>
     * 无血装 = 1.0。与 {@code amp_multiplier} 不同,它不依赖在飞事件/总线,
     * tick 规则与伤害规则都能读——所以它能在 SENSE 相位持续刷新最大生命。
     */
    private static void registerVitality() {
        RuleRegistries.registerValue("vitality_multiplier", (arg, frame) -> context -> {
            int vitalityPieces = context.build().organsWithTag("vitality");
            if (vitalityPieces <= 0) {
                return 1.0D;
            }
            return Math.min(CombatTuning.VITALITY_CAP,
                    Math.pow(CombatTuning.VITALITY_BASE, vitalityPieces));
        });
    }

    /**
     * {@code count} —— 构筑自身的计数。两种写法:
     * <pre>
     * {"count": "distinct_signals"}                       // 无参计数
     * {"count": {"organs_wired": "stored_impact"}}        // 带参计数
     * </pre>
     */
    private static void registerCount() {
        RuleRegistries.registerValue("count", (arg, frame) -> {
            if (arg.isJsonPrimitive() && arg.getAsJsonPrimitive().isString()) {
                String id = arg.getAsString().trim().toLowerCase(Locale.ROOT);
                return switch (id) {
                    case "distinct_signals" -> context -> context.build().distinctSignals();
                    case "organ_count" -> context -> context.build().organCount();
                    default -> throw frame.fail("未知无参计数 '" + id
                            + "',可用: distinct_signals / organ_count;"
                            + "带参计数请写成对象,如 {\"organs_wired\": \"stored_impact\"}");
                };
            }
            JsonObject json = RuleParser.expectObject(arg, frame);
            if (json.size() != 1) {
                throw frame.fail("计数对象需要正好一个键,现在有 " + json.size() + " 个: " + json.keySet());
            }
            Map.Entry<String, JsonElement> entry = json.entrySet().iterator().next();
            String key = entry.getKey().trim().toLowerCase(Locale.ROOT);
            frame.pushField(key);
            try {
                return switch (key) {
                    case "organs_listening" -> {
                        BodySignal signal = parseSignal(RuleParser.expectString(entry.getValue(), frame), frame);
                        yield context -> context.build().organsListening(signal);
                    }
                    case "organs_outputting" -> {
                        BodySignal signal = parseSignal(RuleParser.expectString(entry.getValue(), frame), frame);
                        yield context -> context.build().organsOutputting(signal);
                    }
                    case "organs_wired" -> {
                        BodySignal signal = parseSignal(RuleParser.expectString(entry.getValue(), frame), frame);
                        yield context -> context.build().organsWired(signal);
                    }
                    case "organs_with_tag" -> {
                        String tag = RuleParser.expectString(entry.getValue(), frame);
                        yield context -> context.build().organsWithTag(tag);
                    }
                    default -> throw frame.fail("未知计数 '" + key + "',可用: organs_listening / "
                            + "organs_outputting / organs_wired / organs_with_tag");
                };
            } finally {
                frame.pop();
            }
        });
    }

    // ==================== 算术 ====================

    private static void registerArithmetic() {
        RuleRegistries.registerValue("add", (arg, frame) -> {
            List<RuleValue> terms = RuleParser.parseValueList(arg, 1, frame);
            return context -> {
                double sum = 0.0D;
                for (RuleValue term : terms) {
                    sum += term.eval(context);
                }
                return sum;
            };
        });

        RuleRegistries.registerValue("sub", (arg, frame) -> {
            List<RuleValue> terms = RuleParser.parseValueList(arg, 2, frame);
            return context -> {
                double result = terms.get(0).eval(context);
                for (int i = 1; i < terms.size(); i++) {
                    result -= terms.get(i).eval(context);
                }
                return result;
            };
        });

        RuleRegistries.registerValue("mul", (arg, frame) -> {
            List<RuleValue> factors = RuleParser.parseValueList(arg, 1, frame);
            return context -> {
                double product = 1.0D;
                for (RuleValue factor : factors) {
                    product *= factor.eval(context);
                }
                return product;
            };
        });

        RuleRegistries.registerValue("div", (arg, frame) -> {
            List<RuleValue> terms = RuleParser.parseValueList(arg, 2, frame);
            return context -> {
                double denominator = terms.get(1).eval(context);
                // 除零读作 0 而不是 Infinity:鱼缸式 {"div":[12, count(distinct_signals)]} 在
                // 空构筑上应当是"没有加成",而不是把一个 Infinity 灌进后续的封顶逻辑。
                return denominator == 0.0D ? 0.0D : terms.get(0).eval(context) / denominator;
            };
        });

        RuleRegistries.registerValue("min", (arg, frame) -> {
            List<RuleValue> terms = RuleParser.parseValueList(arg, 1, frame);
            return context -> {
                double result = Double.POSITIVE_INFINITY;
                for (RuleValue term : terms) {
                    result = Math.min(result, term.eval(context));
                }
                return result;
            };
        });

        RuleRegistries.registerValue("max", (arg, frame) -> {
            List<RuleValue> terms = RuleParser.parseValueList(arg, 1, frame);
            return context -> {
                double result = Double.NEGATIVE_INFINITY;
                for (RuleValue term : terms) {
                    result = Math.max(result, term.eval(context));
                }
                return result;
            };
        });

        RuleRegistries.registerValue("pow", (arg, frame) -> {
            List<RuleValue> terms = RuleParser.parseValueList(arg, 2, frame);
            return context -> {
                double result = Math.pow(terms.get(0).eval(context), terms.get(1).eval(context));
                return Double.isFinite(result) ? result : 0.0D;
            };
        });

        RuleRegistries.registerValue("abs", (arg, frame) -> {
            RuleValue inner = RuleParser.parseValue(arg, frame);
            return context -> Math.abs(inner.eval(context));
        });

        RuleRegistries.registerValue("floor", (arg, frame) -> {
            RuleValue inner = RuleParser.parseValue(arg, frame);
            return context -> Math.floor(inner.eval(context));
        });

        RuleRegistries.registerValue("ceil", (arg, frame) -> {
            RuleValue inner = RuleParser.parseValue(arg, frame);
            return context -> Math.ceil(inner.eval(context));
        });

        // clamp 是"有顶的天"的主力:深度构筑允许叠乘,但每条链都该有个显式上界。
        RuleRegistries.registerValue("clamp", (arg, frame) -> {
            JsonObject json = RuleParser.expectObject(arg, frame);
            RuleValue value = RuleParser.requireValue(json, "value", frame);
            RuleValue min = RuleParser.getValue(json, "min",
                    RuleValue.constant(Double.NEGATIVE_INFINITY), frame);
            RuleValue max = RuleParser.getValue(json, "max",
                    RuleValue.constant(Double.POSITIVE_INFINITY), frame);
            return context -> {
                double low = min.eval(context);
                double high = max.eval(context);
                // 上下界写反时不静默产生诡异结果,取交集里更靠近 value 的那个。
                if (low > high) {
                    double swap = low;
                    low = high;
                    high = swap;
                }
                return Math.max(low, Math.min(high, value.eval(context)));
            };
        });
    }

    // ==================== 小工具 ====================

    @Nonnull
    static BodySignal parseSignal(@Nonnull String id, @Nonnull RuleParseException.Frame frame) {
        try {
            return BodySignal.fromId(id);
        } catch (IllegalArgumentException e) {
            throw frame.fail("未知信号 '" + id + "'");
        }
    }

    private static String selfStatIds() {
        StringBuilder builder = new StringBuilder();
        for (SelfStat stat : SelfStat.values()) {
            if (builder.length() > 0) {
                builder.append(" / ");
            }
            builder.append(stat.id());
        }
        return builder.toString();
    }

    private static String eventFieldIds() {
        StringBuilder builder = new StringBuilder();
        for (EventField field : EventField.values()) {
            if (builder.length() > 0) {
                builder.append(" / ");
            }
            builder.append(field.id());
        }
        return builder.toString();
    }
}
