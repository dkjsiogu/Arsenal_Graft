package com.arsenalgraft.rule;

import com.arsenalgraft.body.BodySignal;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import javax.annotation.Nonnull;
import java.util.ArrayList;
import java.util.List;

/**
 * 内置专用条件——**不能**表达成"值表达式 + 比较符"的那些(非数值判定)。
 */
final class BuiltinConditions {

    private BuiltinConditions() {
    }

    static void register() {
        RuleRegistries.registerCondition("has_event", (arg, frame) ->
                expectBoolean(arg, frame) ? RuleContext::hasEvent : context -> !context.hasEvent());

        RuleRegistries.registerCondition("event_route", (arg, frame) -> {
            String route = RuleParser.expectString(arg, frame).trim();
            return context -> context.eventRoute().equalsIgnoreCase(route);
        });

        RuleRegistries.registerCondition("event_flag", (arg, frame) -> {
            String flag = RuleParser.expectString(arg, frame).trim();
            return context -> context.eventFlag(flag);
        });

        RuleRegistries.registerCondition("damage_type", (arg, frame) -> {
            String type = RuleParser.expectString(arg, frame).trim();
            if (type.isEmpty()) {
                throw frame.fail("伤害类型不能为空");
            }
            return context -> context.damageTypeMatches(type);
        });

        RuleRegistries.registerCondition("damage_is_direct", (arg, frame) ->
                expectBoolean(arg, frame) ? RuleContext::damageIsDirect : context -> !context.damageIsDirect());

        RuleRegistries.registerCondition("every_ticks", (arg, frame) -> {
            if (!arg.isJsonPrimitive() || !arg.getAsJsonPrimitive().isNumber()) {
                throw frame.fail("every_ticks 必须是正整数 tick 周期");
            }
            long period = Math.max(1L, arg.getAsLong());
            return context -> (context.gameTime() % period) == 0L;
        });

        RuleRegistries.registerCondition("cooldown_gate", (arg, frame) -> {
            if (!arg.isJsonPrimitive() || !arg.getAsJsonPrimitive().isNumber()) {
                throw frame.fail("cooldown_gate 必须是正整数 tick 冷却");
            }
            int ticks = Math.max(1, arg.getAsInt());
            return context -> context.tryAcquireCooldown(ticks);
        });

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
