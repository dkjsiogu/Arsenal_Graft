package com.arsenalgraft.rule;

import com.arsenalgraft.body.BodyInertiaSignals;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalLifecycle;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalValue;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.body.event.BodyEvent;
import com.arsenalgraft.body.event.BodyEventFlag;
import com.arsenalgraft.combat.CombatTuning;
import com.google.gson.JsonObject;

import javax.annotation.Nonnull;

/**
 * 事件改写、黑板信号读写与战斗机制桥接类内置效果。
 *
 * <p>{@link #consume} 扣减信号时只减强度、保留原有 source/subject 溯源，降至 0 及以下才清槽。</p>
 */
final class BuiltinSignalEffects {

    private BuiltinSignalEffects() {
    }

    static void registerEventEffects() {
        RuleRegistries.registerEffect("multiply_event", (arg, frame) ->
                new MultiplyEventEffect(RuleParser.parseValue(arg, frame)));

        RuleRegistries.registerEffect("add_bonus", (arg, frame) -> {
            RuleValue amount = RuleParser.parseValue(arg, frame);
            return context -> {
                BodyEvent event = context.rawEvent();
                if (event != null) {
                    event.addBonus(amount.eval(context));
                }
            };
        });

        RuleRegistries.registerEffect("set_magnitude", (arg, frame) -> {
            RuleValue amount = RuleParser.parseValue(arg, frame);
            return context -> {
                BodyEvent event = context.rawEvent();
                if (event != null) {
                    event.setMagnitude(amount.eval(context));
                }
            };
        });

        RuleRegistries.registerEffect("cancel_event", (arg, frame) -> context -> {
            BodyEvent event = context.rawEvent();
            if (event != null) {
                event.cancel();
            }
        });
    }

    static void registerSignalEffects() {
        RuleRegistries.registerEffect("emit_signal", (arg, frame) -> {
            SignalWrite write = SignalWrite.parse(arg, frame);
            return context -> write.emit(context, false);
        });

        RuleRegistries.registerEffect("add_signal", (arg, frame) -> {
            SignalWrite write = SignalWrite.parse(arg, frame);
            return context -> write.emit(context, true);
        });

        RuleRegistries.registerEffect("consume_signal", (arg, frame) -> {
            JsonObject json = RuleParser.expectObject(arg, frame);
            BodySignal signal = BuiltinValues.parseSignal(
                    RuleParser.getString(json, "signal", frame), frame);
            RuleValue amount = RuleParser.requireValue(json, "amount", frame);
            return context -> consume(context.network(), signal, amount.eval(context));
        });
    }

    static void registerCombatEffects() {
        RuleRegistries.registerEffect("consume_stored_impact", (arg, frame) -> context -> {
            BodyEvent event = context.rawEvent();
            if (event != null) {
                event.addBonus(PlayerBodySignalRuntime.consumeStoredImpact(context.network()));
            }
        });

        RuleRegistries.registerEffect("reactive_parry", (arg, frame) -> context -> {
            BodyEvent event = context.rawEvent();
            if (event == null) {
                return;
            }
            boolean projectile = event.hasFlag(BodyEventFlag.PROJECTILE);
            BodySignal incoming = projectile ? BodySignal.INCOMING_PROJECTILE : BodySignal.INCOMING_ATTACK;
            double budget = projectile
                    ? event.magnitude()
                    : Math.min(CombatTuning.maxMeleeParry(),
                    event.magnitude() * CombatTuning.meleeParryRatio());
            event.addBonus(PlayerBodySignalRuntime.recordReactiveParry(context.network(),
                    context.body().profiles(), incoming, budget, event.subject()));
        });

        RuleRegistries.registerEffect("store_absorbed_impact", (arg, frame) -> context -> {
            BodyEvent event = context.rawEvent();
            if (event != null) {
                PlayerBodySignalRuntime.storeAbsorbedImpact(context.network(),
                        context.body().profiles(), event.bonus(), event.subject());
            }
        });

        RuleRegistries.registerEffect("record_cast", (arg, frame) -> context -> {
            BodyEvent event = context.rawEvent();
            if (event != null) {
                PlayerBodySignalRuntime.recordVoidAspectCast(context.network(),
                        (int) Math.round(event.magnitude()), event.subject());
            }
        });

        RuleRegistries.registerEffect("store_impulse", (arg, frame) -> context -> {
            BodyEvent event = context.rawEvent();
            if (event == null) {
                return;
            }
            double stored = BodyInertiaSignals.recordResolvedImpulse(context.network(),
                    event.totalMagnitude(), event.subject());
            if (stored > 0.0D && context.player() != null) {
                PlayerBodySignalRuntime.logSnapshot(context.player(), "inertial_flywheel_move");
            }
        });
    }

    static void consume(@Nonnull BodySignalNetwork network, @Nonnull BodySignal signal, double amount) {
        if (amount <= 0.0D) {
            return;
        }
        BodySignalValue current = network.read(signal).orElse(null);
        if (current == null) {
            return;
        }
        double remaining = current.strength() - amount;
        if (remaining <= 0.0D) {
            network.clear(signal);
            return;
        }
        switch (signal.lifecycle()) {
            case STATE -> network.setState(signal, remaining, current.source(), current.subject());
            case DECAYING_STATE -> network.setDecayingState(signal, remaining, current.source(), current.subject());
            case PULSE -> network.clear(signal);
        }
    }

    private record SignalWrite(BodySignal signal, RuleValue amount, String source, String subject) {

        static SignalWrite parse(@Nonnull com.google.gson.JsonElement arg,
                                 @Nonnull RuleParseException.Frame frame) {
            JsonObject json = RuleParser.expectObject(arg, frame);
            BodySignal signal = BuiltinValues.parseSignal(
                    RuleParser.getString(json, "signal", frame), frame);
            RuleValue amount = RuleParser.requireValue(json, "amount", frame);
            String source = json.has("source") ? RuleParser.getString(json, "source", frame) : "rule";
            String subject = json.has("subject") ? RuleParser.getString(json, "subject", frame) : null;
            return new SignalWrite(signal, amount, source, subject);
        }

        void emit(@Nonnull BodyRuleContext context, boolean accumulate) {
            double value = amount.eval(context);
            if (!Double.isFinite(value) || value <= 0.0D) {
                return;
            }
            BodySignalNetwork network = context.network();
            if (signal.lifecycle() == BodySignalLifecycle.PULSE) {
                network.pulse(signal, value, source, subject);
                return;
            }
            if (signal.lifecycle() == BodySignalLifecycle.DECAYING_STATE) {
                if (accumulate) {
                    network.addDecayingState(signal, value, source, subject);
                } else {
                    network.setDecayingState(signal, value, source, subject);
                }
                return;
            }
            double current = accumulate
                    ? network.read(signal).map(BodySignalValue::strength).orElse(0.0D)
                    : 0.0D;
            network.setState(signal, current + value, source, subject);
        }
    }
}
