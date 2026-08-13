package com.arsenalgraft.rule;

import com.arsenalgraft.body.BodySignal;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import javax.annotation.Nonnull;
import java.util.ArrayList;
import java.util.List;

/**
 * 内置专用条件——**不能**表达成"值表达式 + 比较符"的那些(非数值判定)。
 *
 * <p>数值判定不在这里:{@code {"signal":"heat", ">=":40}}、
 * {@code {"count":{"organs_wired":"stored_impact"}, ">=":3}} 由 {@link RuleParser} 的
 * 比较符路径直接处理,所以每加一个新的值表达式,它自动也能当条件用,不必配套再写一个条件类型。</p>
 */
final class BuiltinConditions {

    private BuiltinConditions() {
    }

    static void register() {
        // 当前是否有在飞的身体事件。tick 规则想区分"战斗中/平时"时用。
        RuleRegistries.registerCondition("has_event", (arg, frame) ->
                expectBoolean(arg, frame) ? RuleContext::hasEvent : context -> !context.hasEvent());

        // 事件路线:mechanical / magic / flesh / ...
        RuleRegistries.registerCondition("event_route", (arg, frame) -> {
            String route = RuleParser.expectString(arg, frame).trim();
            return context -> context.eventRoute().equalsIgnoreCase(route);
        });

        // 事件旗标:projectile / consume_stored_impact
        RuleRegistries.registerCondition("event_flag", (arg, frame) -> {
            String flag = RuleParser.expectString(arg, frame).trim();
            return context -> context.eventFlag(flag);
        });

        // 伤害类型:id 或以 # 开头的伤害类型标签。
        // 例:{"damage_type": "#minecraft:is_fire"} / {"damage_type": "arsenalgraft:kinetic"}
        RuleRegistries.registerCondition("damage_type", (arg, frame) -> {
            String type = RuleParser.expectString(arg, frame).trim();
            if (type.isEmpty()) {
                throw frame.fail("伤害类型不能为空");
            }
            return context -> context.damageTypeMatches(type);
        });

        // 契约门控:存在**同一个**器官同时满足这组 listens/outputs。
        // 与 count 的区别是关键的:count 会把"A 监听、B 输出"误判成契约成立。
        // 例:{"organ_contract": {"listens": ["free_limb"], "outputs": ["stored_impact", "heat"]}}
        RuleRegistries.registerCondition("organ_contract", (arg, frame) -> {
            JsonObject json = RuleParser.expectObject(arg, frame);
            List<BodySignal> listens = signalList(json, "listens", frame);
            List<BodySignal> outputs = signalList(json, "outputs", frame);
            if (listens.isEmpty() && outputs.isEmpty()) {
                throw frame.fail("organ_contract 至少要给 listens 或 outputs 其中一项");
            }
            return context -> context.build().hasContract(listens, outputs);
        });
    }

    private static List<BodySignal> signalList(@Nonnull JsonObject json, @Nonnull String field,
                                               @Nonnull RuleParseException.Frame frame) {
        if (!json.has(field)) {
            return List.of();
        }
        frame.pushField(field);
        try {
            if (!json.get(field).isJsonArray()) {
                throw frame.fail("必须是数组");
            }
            List<BodySignal> signals = new ArrayList<>();
            JsonArray array = json.getAsJsonArray(field);
            for (int i = 0; i < array.size(); i++) {
                frame.pushIndex(i);
                signals.add(BuiltinValues.parseSignal(RuleParser.expectString(array.get(i), frame), frame));
                frame.pop();
            }
            return List.copyOf(signals);
        } finally {
            frame.pop();
        }
    }

    private static boolean expectBoolean(@Nonnull com.google.gson.JsonElement element,
                                         @Nonnull RuleParseException.Frame frame) {
        if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isBoolean()) {
            throw frame.fail("必须是 true 或 false");
        }
        return element.getAsBoolean();
    }
}
