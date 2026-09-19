package com.arsenalgraft.rule;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.body.BodyInertiaSignals;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalLifecycle;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalValue;
import com.arsenalgraft.body.PlayerBodySignalRuntime;
import com.arsenalgraft.body.event.BodyEvent;
import com.arsenalgraft.body.event.BodyEventFlag;
import com.arsenalgraft.combat.ArsenalDamageTypes;
import com.arsenalgraft.combat.CombatTuning;
import com.arsenalgraft.combat.RuleDamageDealer;
import com.google.gson.JsonObject;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 内置效果——规则里真正改变世界的那一半。
 *
 * <p>三组:事件强度({@code multiply_event}/{@code add_bonus}/{@code set_magnitude}/{@code cancel_event})、
 * 黑板信号({@code emit_signal}/{@code add_signal}/{@code consume_signal})、
 * 身体({@code attribute}/{@code heal})。</p>
 *
 * <p>每个数值位都收 {@link RuleValue} 而不是裸 double,所以"倍率从构筑算出来"在效果层是天然的:
 * {@code {"multiply_event": {"mul":[{"count":{"organs_wired":"stored_impact"}}, 0.25]}}}。</p>
 */
final class BuiltinEffects {

    /** 属性修饰符 id 的解析期序号,保证两条规则挂同一个属性时不会互相顶掉。 */
    private static final AtomicInteger MODIFIER_SEQUENCE = new AtomicInteger();

    private BuiltinEffects() {
    }

    static void register() {
        registerEventEffects();
        registerSignalEffects();
        registerBodyEffects();
        registerDamageEffects();
        registerCombatEffects();
        registerManaEffects();
    }

    // ==================== 战斗领域效果 ====================

    /**
     * 这一组是本 mod 战斗领域的**复合原语**,不是"信号读写"能等价拆开的东西:它们各自带着
     * 调校常数({@link com.arsenalgraft.combat.CombatTuning})、内部契约检查和既有单测。
     * 把它们暴露成效果,而不是逼数据包在 JSON 里重新实现一遍——就像 {@code armor_pierce} 是
     * 一个效果而不是"算比例 + 改伤害 + 投递带类型伤害"三步。
     */
    private static void registerCombatEffects() {
        // 花掉储备的蓄能,加进本次事件的 bonus(机械臂连击的伤害来源)。
        RuleRegistries.registerEffect("consume_stored_impact", (arg, frame) -> context -> {
            BodyEvent event = context.rawEvent();
            if (event != null) {
                event.addBonus(PlayerBodySignalRuntime.consumeStoredImpact(context.network()));
            }
        });

        // 盾臂招架:按弹射物/近战分别算吸收预算,写进 DEFEND 事件的 bonus(= 从入站伤害里扣掉的量)。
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

        // 把招架吸收掉的冲击存进储库(DEFEND 的 bonus 是吸收量,不是输出加成)。
        RuleRegistries.registerEffect("store_absorbed_impact", (arg, frame) -> context -> {
            BodyEvent event = context.rawEvent();
            if (event != null) {
                PlayerBodySignalRuntime.storeAbsorbedImpact(context.network(),
                        context.body().profiles(), event.bonus(), event.subject());
            }
        });

        // 施法落地:写 spell_channel_ready / spell_signature / arcane_pressure。
        RuleRegistries.registerEffect("record_cast", (arg, frame) -> context -> {
            BodyEvent event = context.rawEvent();
            if (event != null) {
                PlayerBodySignalRuntime.recordVoidAspectCast(context.network(),
                        (int) Math.round(event.magnitude()), event.subject());
            }
        });

        // 惯性飞轮:把解析后的位移强度存成蓄能。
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

    // ==================== 法力效果 ====================

    /**
     * {@code consume_mana} —— 消耗当前法力,返回实际消耗量(不足额时按剩余量部分扣除)。
     * 用法: {@code {"consume_mana": <表达式>}}。
     * 法力不足时效果按比例缩水,不会全有或全无。
     * Iron's 缺失时静默跳过。
     */
    private static void registerManaEffects() {
        RuleRegistries.registerEffect("consume_mana", (arg, frame) -> {
            RuleValue amount = RuleParser.parseValue(arg, frame);
            return context -> {
                var entity = context.entity();
                if (entity == null) return;
                com.arsenalgraft.integration.spell.ManaAccess.consume(entity, (float) amount.eval(context));
            };
        });

        RuleRegistries.registerEffect("restore_mana", (arg, frame) -> {
            RuleValue amount = RuleParser.parseValue(arg, frame);
            return context -> {
                var entity = context.entity();
                if (entity == null) return;
                com.arsenalgraft.integration.spell.ManaAccess.restore(entity, (float) amount.eval(context));
            };
        });

        registerManaCompositeEffects();
    }

    /**
     * 法力复合原语——**原子的**"读法力 → 扣法力 → 按实扣量兑现"。
     *
     * <p>为什么不让数据包用 {@code consume_mana} + {@code scale_damage} 自己拼:这正是
     * {@code burst_signal} 当初存在的理由——读-花-兑现拆成三个效果后,兑现量读的是**扣款前**
     * 的法力,法力不足时就会出现"没扣够却按满额兑现"。原子原语让兑现量严格等于实际扣款量,
     * 求值顺序不再是数据包作者要操心的事。</p>
     */
    private static void registerManaCompositeEffects() {
        // 法力护盾:受击时烧蓝抵伤。比例上限决定强度天花板,法力池决定能撑多久——
        // 蓝空了就真的裸奔,这是它与"无条件减伤"的根本区别。
        RuleRegistries.registerEffect("mana_shield", (arg, frame) -> {
            JsonObject json = RuleParser.expectObject(arg, frame);
            String resource = json.has("resource") ? json.get("resource").getAsString() : "mana";
            if (!resource.equals("mana") && !resource.equals("arcane_energy")) throw frame.fail("未知护盾资源: " + resource);
            RuleValue absorbPerMana = RuleParser.requireValue(json, "absorb_per_mana", frame);
            RuleValue maxAbsorbRatio = RuleParser.requireValue(json, "max_absorb_ratio", frame);
            return context -> {
                RuleDamage damage = context.damage();
                LivingEntity entity = context.entity();
                if (damage == null || entity == null) {
                    return;
                }
                double incoming = damage.amount();
                double rate = absorbPerMana.eval(context);
                double ratio = Math.max(0.0D, Math.min(1.0D, maxAbsorbRatio.eval(context)));
                if (incoming <= 0.0D || rate <= 0.0D || ratio <= 0.0D) {
                    return;
                }
                // 想挡的量 → 换算成需要的法力 → 实际只能扣到多少 → 按实扣量折回吸收量。
                double wantedAbsorb = incoming * ratio;
                float neededMana = (float) (wantedAbsorb / rate);
                double spent = resource.equals("arcane_energy")
                        ? com.arsenalgraft.energy.ArcaneEnergy.consume(entity, neededMana)
                        : com.arsenalgraft.integration.spell.ManaAccess.consume(entity, neededMana);
                if (spent <= 0.0F) {
                    return;
                }
                double absorbed = Math.min(wantedAbsorb, spent * rate);
                damage.setAmount((float) Math.max(0.0D, incoming - absorbed));
                // 通知所有追踪者:护盾吸收事件 → 客户端渲染层闪烁 + 浮字 + 音效。
                // 广播给所有能看到这个实体的玩家,不只被打的那个。
                if (context.entity() instanceof net.minecraft.server.level.ServerPlayer sp) {
                    com.arsenalgraft.network.BodySignalEventPacket.broadcast(sp,
                            com.arsenalgraft.network.BodySignalEventPacket.EventKind.MANA_SHIELD_ABSORB,
                            (float) absorbed);
                }
            };
        });

        // 超载施法:把法力当这一发的赌注。烧掉池子的百分之多少,就给多少倍率
        // (payout 写成 {"self":"max_mana"} 时:满池梭哈 = ×2,自带尺度无关性)。
        RuleRegistries.registerEffect("overcast", (arg, frame) -> {
            JsonObject json = RuleParser.expectObject(arg, frame);
            RuleValue manaAmount = RuleParser.requireValue(json, "mana", frame);
            RuleValue payout = RuleParser.requireValue(json, "payout", frame);
            RuleValue reserveRatio = json.has("reserve")
                    ? RuleParser.requireValue(json, "reserve", frame)
                    : null;
            return context -> {
                BodyEvent event = context.rawEvent();
                LivingEntity entity = context.entity();
                if (event == null || entity == null) {
                    return;
                }
                double perUnit = payout.eval(context);
                if (perUnit <= 0.0D) {
                    return;
                }
                double wanted = spendableMana(context, entity, manaAmount, reserveRatio);
                if (wanted <= 0.0D) {
                    return;
                }
                float spent = com.arsenalgraft.integration.spell.ManaAccess.consume(entity, (float) wanted);
                if (spent <= 0.0F) {
                    return;
                }
                event.multiply(1.0D + spent / perUnit);
            };
        });

        // 法力灼烧:{@code overcast} 的伤害挂载点版本——近战/规则伤害侧的法力出口。
        // 与超载共用同一池法力,所以"烧在法术上还是烧在拳头上"成为实时取舍。
        RuleRegistries.registerEffect("mana_burn", (arg, frame) -> {
            JsonObject json = RuleParser.expectObject(arg, frame);
            RuleValue manaAmount = RuleParser.requireValue(json, "mana", frame);
            RuleValue payout = RuleParser.requireValue(json, "payout", frame);
            RuleValue reserveRatio = json.has("reserve")
                    ? RuleParser.requireValue(json, "reserve", frame)
                    : null;
            return context -> {
                RuleDamage damage = context.damage();
                LivingEntity entity = context.entity();
                if (damage == null || entity == null || damage.amount() <= 0.0F) {
                    return;
                }
                double perUnit = payout.eval(context);
                if (perUnit <= 0.0D) {
                    return;
                }
                double wanted = spendableMana(context, entity, manaAmount, reserveRatio);
                if (wanted <= 0.0D) {
                    return;
                }
                float spent = com.arsenalgraft.integration.spell.ManaAccess.consume(entity, (float) wanted);
                if (spent <= 0.0F) {
                    return;
                }
                damage.setAmount((float) (damage.amount() * (1.0D + spent / perUnit)));
            };
        });
    }

    /** 本次想烧多少法力:表达式给出的期望量,再被"留底比例"截断(留底防止超载把施法本身饿死)。 */
    private static double spendableMana(@Nonnull RuleContext context, @Nonnull LivingEntity entity,
                                        @Nonnull RuleValue manaAmount, @Nullable RuleValue reserveRatio) {
        double wanted = manaAmount.eval(context);
        if (reserveRatio == null) {
            return wanted;
        }
        double reserve = Math.max(0.0D, Math.min(1.0D, reserveRatio.eval(context)))
                * com.arsenalgraft.integration.spell.ManaAccess.max(entity);
        return Math.min(wanted, com.arsenalgraft.integration.spell.ManaAccess.current(entity) - reserve);
    }

    // ==================== 事件强度 ====================

    private static void registerEventEffects() {
        // 放大:这就是"放大器"的全部——不是一个 Java 品类,是一种效果。
        // 用具名 MultiplyEventEffect 而不是 lambda,好让模拟器/诊断入口能读出倍率而不执行它。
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

    // ==================== 黑板信号 ====================

    private static void registerSignalEffects() {
        // 覆盖写:把信号设成这个值。
        RuleRegistries.registerEffect("emit_signal", (arg, frame) -> {
            SignalWrite write = SignalWrite.parse(arg, frame);
            return context -> write.emit(context, false);
        });

        // 累加写:在现有值上加。储库类信号(stored_impact 等)用这个。
        RuleRegistries.registerEffect("add_signal", (arg, frame) -> {
            SignalWrite write = SignalWrite.parse(arg, frame);
            return context -> write.emit(context, true);
        });

        // 花掉:从信号里扣掉一部分,扣到 0 就清除。压力兑现、储备消耗走这条。
        RuleRegistries.registerEffect("consume_signal", (arg, frame) -> {
            JsonObject json = RuleParser.expectObject(arg, frame);
            BodySignal signal = BuiltinValues.parseSignal(
                    RuleParser.getString(json, "signal", frame), frame);
            RuleValue amount = RuleParser.requireValue(json, "amount", frame);
            return context -> consume(context.network(), signal, amount.eval(context));
        });
    }

    /** 从信号里扣掉 amount(不低于 0;扣光即清除,保留原 source/subject)。 */
    private static void consume(@Nonnull BodySignalNetwork network, @Nonnull BodySignal signal, double amount) {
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
            // 脉冲是一 tick 内的瞬时值,没有"扣掉一部分"的语义——清掉即可。
            case PULSE -> network.clear(signal);
        }
    }

    /** {@code emit_signal} / {@code add_signal} 的共享参数体。 */
    private record SignalWrite(BodySignal signal, RuleValue amount, String source, String subject) {

        static SignalWrite parse(@Nonnull com.google.gson.JsonElement arg,
                                 @Nonnull RuleParseException.Frame frame) {
            JsonObject json = RuleParser.expectObject(arg, frame);
            BodySignal signal = BuiltinValues.parseSignal(
                    RuleParser.getString(json, "signal", frame), frame);
            RuleValue amount = RuleParser.requireValue(json, "amount", frame);
            // source 是"这个值是谁写的",在黑板上用于溯源与治理器豁免(如压力熔炉跳过 body_load)。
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
                // 脉冲天然是"这 tick 又发生了一次",累加与覆盖在读取端(求和)是同一件事。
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

    // ==================== 身体 ====================

    private static void registerBodyEffects() {
        RuleRegistries.registerEffect("attribute", (arg, frame) -> {
            JsonObject json = RuleParser.expectObject(arg, frame);
            String rawId = RuleParser.getString(json, "id", frame);
            ResourceLocation attributeId = ResourceLocation.tryParse(rawId);
            if (attributeId == null) {
                throw frame.fail("属性 id 不合法: '" + rawId + "'");
            }
            // 与 AttributeComponent 同口径:数据包简写 minecraft:max_health 补全为注册表真实键。
            attributeId = com.arsenalgraft.component.impl.AttributeComponent.canonicalAttributeId(attributeId);
            RuleValue amount = RuleParser.requireValue(json, "amount", frame);
            AttributeModifier.Operation operation = parseOperation(json, frame);
            int durationTicks = json.has("durationTicks")
                    ? Math.max(0, json.get("durationTicks").getAsInt())
                    : 0;
            ResourceLocation modifierId = ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID,
                    "rule_" + attributeId.getPath() + "_" + MODIFIER_SEQUENCE.getAndIncrement());

            ResourceLocation finalAttributeId = attributeId;
            return context -> {
                LivingEntity entity = context.entity();
                if (entity == null) {
                    return;
                }
                boolean maxHealth = finalAttributeId.getPath().endsWith("max_health");
                float oldMax = maxHealth ? entity.getMaxHealth() : 0.0F;
                float oldHealth = maxHealth ? entity.getHealth() : 0.0F;
                RuleAttributeState.apply(entity, finalAttributeId, modifierId,
                        amount.eval(context), operation,
                        context.body().gameTime(), durationTicks);
                if (maxHealth) com.arsenalgraft.combat.CombatSurvivalScaling.preserveHealthRatio(entity, oldMax, oldHealth);
            };
        });

        RuleRegistries.registerEffect("heal", (arg, frame) -> {
            RuleValue amount = RuleParser.parseValue(arg, frame);
            boolean fixedAmount = arg.isJsonPrimitive() && arg.getAsJsonPrimitive().isNumber();
            return context -> {
                LivingEntity entity = context.entity();
                if (entity == null) {
                    return;
                }
                float healed = (float) amount.eval(context);
                if (fixedAmount) healed *= com.arsenalgraft.rift.conquest.WorldPartBenefits.fixedHealing(entity);
                if (healed > 0.0F && entity.getHealth() < entity.getMaxHealth()) {
                    entity.heal(healed);
                }
            };
        });
    }

    // ==================== 伤害 ====================

    /**
     * 伤害类挂载点({@code damage_taken} / {@code damage_dealt})专用的效果。
     * 没有在飞伤害时全部安静跳过。
     */
    private static void registerDamageEffects() {
        // 改写本次伤害量。scale 用于"对火焰伤害减免 30%"这类词条。
        RuleRegistries.registerEffect("scale_damage", (arg, frame) -> {
            RuleValue factor = RuleParser.parseValue(arg, frame);
            return context -> {
                RuleDamage damage = context.damage();
                if (damage != null) {
                    damage.setAmount((float) (damage.amount() * factor.eval(context)));
                }
            };
        });

        RuleRegistries.registerEffect("set_damage", (arg, frame) -> {
            RuleValue amount = RuleParser.parseValue(arg, frame);
            return context -> {
                RuleDamage damage = context.damage();
                if (damage != null) {
                    damage.setAmount((float) amount.eval(context));
                }
            };
        });

        // 追加一次独立的带类型伤害。target: victim(默认)/ attacker。
        RuleRegistries.registerEffect("damage", (arg, frame) -> {
            JsonObject json = RuleParser.expectObject(arg, frame);
            String rawType = RuleParser.getString(json, "type", frame);
            ResourceKey<DamageType> type = ArsenalDamageTypes.byId(rawType);
            if (type == null) {
                throw frame.fail("伤害类型 id 不合法: '" + rawType + "'");
            }
            RuleValue amount = RuleParser.requireValue(json, "amount", frame);
            DamageTarget target = DamageTarget.parse(json, frame);
            return context -> {
                RuleDamage damage = context.damage();
                if (damage == null) {
                    return;
                }
                LivingEntity victim = target.resolve(damage);
                if (victim != null) {
                    RuleDamageDealer.deal(context.entity(), victim, type,
                            (float) amount.eval(context), context.currentDamageRuleKey());
                }
            };
        });

        // 穿甲:把本次伤害的一部分改用绕甲类型重新投递(arsenalgraft:pierce 在 bypasses_armor 标签里)。
        // 不改护甲公式,所以不会和别的 mod 的减伤逻辑打架。
        RuleRegistries.registerEffect("armor_pierce", (arg, frame) -> {
            RuleValue fraction = RuleParser.parseValue(arg, frame);
            return context -> {
                RuleDamage damage = context.damage();
                if (damage == null) {
                    return;
                }
                double ratio = Math.max(0.0D, Math.min(1.0D, fraction.eval(context)));
                float pierced = (float) (damage.amount() * ratio);
                if (pierced <= 0.0F) {
                    return;
                }
                damage.setAmount(damage.amount() - pierced);
                RuleDamageDealer.deal(damage.attacker(), damage.victim(),
                        ArsenalDamageTypes.PIERCE, pierced, context.currentDamageRuleKey());
            };
        });

        // 命中挂药水效果:毒/减速/凋零这类"攻击特效词条"的通用原语。
        // 效果 id 在解析期只做 ResourceLocation 校验,注册表在施加时查——规则可以在数据加载期
        // 引用任何已安装 mod 的效果,且纯 JUnit 解析测试不依赖注册表。
        RuleRegistries.registerEffect("apply_effect", (arg, frame) -> {
            JsonObject json = RuleParser.expectObject(arg, frame);
            String rawEffect = RuleParser.getString(json, "effect", frame);
            ResourceLocation effectId = ResourceLocation.tryParse(rawEffect);
            if (effectId == null) {
                throw frame.fail("药水效果 id 不合法: '" + rawEffect + "'");
            }
            RuleValue duration = RuleParser.requireValue(json, "durationTicks", frame);
            RuleValue amplifier = RuleParser.requireValue(json, "amplifier", frame);
            DamageTarget target = DamageTarget.parse(json, frame);
            boolean ambient = json.has("ambient") && json.get("ambient").getAsBoolean();
            boolean visible = !json.has("visible") || json.get("visible").getAsBoolean();
            return context -> {
                RuleDamage damage = context.damage();
                if (damage == null) {
                    return;
                }
                LivingEntity victim = target.resolve(damage);
                if (victim == null) {
                    return;
                }
                int ticks = Math.max(1, (int) Math.round(duration.eval(context)));
                int level = Math.max(0, Math.min(255, (int) Math.round(amplifier.eval(context))));
                BuiltInRegistries.MOB_EFFECT.getOptional(effectId).ifPresent(effect -> {
                    Holder<MobEffect> holder = BuiltInRegistries.MOB_EFFECT.wrapAsHolder(effect);
                    victim.addEffect(new MobEffectInstance(holder, ticks, level, ambient, visible));
                });
            };
        });

        // 把整格信号库当成"弹药"一次性打出去:伤害 = 信号强度 × ratio,然后清空该信号。
        // 作为复合原语存在,是因为"先读信号再投伤害再清信号"拆成三个效果会踩规则引擎的
        // 求值顺序陷阱(清完再读就恒为 0),而且投伤害 + 清信号要原子地走同一条发射键。
        RuleRegistries.registerEffect("burst_signal", (arg, frame) -> {
            JsonObject json = RuleParser.expectObject(arg, frame);
            BodySignal signal = BuiltinValues.parseSignal(
                    RuleParser.getString(json, "signal", frame), frame);
            String rawType = RuleParser.getString(json, "type", frame);
            ResourceKey<DamageType> type = ArsenalDamageTypes.byId(rawType);
            if (type == null) {
                throw frame.fail("伤害类型 id 不合法: '" + rawType + "'");
            }
            RuleValue ratio = RuleParser.requireValue(json, "ratio", frame);
            DamageTarget target = DamageTarget.parse(json, frame);
            return context -> {
                RuleDamage damage = context.damage();
                if (damage == null) {
                    return;
                }
                double strength = context.signal(signal);
                if (!(strength > 0.0D)) {
                    return;
                }
                double factor = ratio.eval(context);
                if (!Double.isFinite(factor) || factor <= 0.0D) {
                    return;
                }
                LivingEntity victim = target.resolve(damage);
                if (victim == null) {
                    return;
                }
                RuleDamageDealer.deal(context.entity(), victim, type,
                        (float) (strength * factor), context.currentDamageRuleKey());
                consume(context.network(), signal, strength);
            };
        });

        // 范围爆发:以 victim/attacker 为中心,对附近存活实体投递带类型伤害。
        // 每个目标都是一次独立的规则伤害事件(计入链预算),所以 max_targets 同时是 AoE 的
        // 威力上限与预算闸门;规则所有者与中心实体本身不挨自己的爆发。
        RuleRegistries.registerEffect("damage_area", (arg, frame) -> {
            JsonObject json = RuleParser.expectObject(arg, frame);
            String rawType = RuleParser.getString(json, "type", frame);
            ResourceKey<DamageType> type = ArsenalDamageTypes.byId(rawType);
            if (type == null) {
                throw frame.fail("伤害类型 id 不合法: '" + rawType + "'");
            }
            RuleValue amount = RuleParser.requireValue(json, "amount", frame);
            RuleValue radius = RuleParser.requireValue(json, "radius", frame);
            AreaCenter center = AreaCenter.parse(json, frame);
            int maxTargets = json.has("max_targets")
                    ? Math.max(1, Math.min(32, json.get("max_targets").getAsInt()))
                    : 6;
            return context -> {
                RuleDamage damage = context.damage();
                if (damage == null) {
                    return;
                }
                LivingEntity centerEntity = center.resolve(damage);
                if (centerEntity == null) {
                    return;
                }
                double range = radius.eval(context);
                if (!Double.isFinite(range) || range <= 0.0D) {
                    return;
                }
                range = Math.min(16.0D, range);
                float dealt = (float) amount.eval(context);
                if (dealt <= 0.0F) {
                    return;
                }
                // 归属:规则所有者在场时记它(承伤侧爆发是"我的反击",击杀/仇恨归我);
                // 否则退回根伤害的攻击者。
                Entity attribution = context.entity();
                if (attribution == null) {
                    attribution = damage.attacker();
                }
                LivingEntity owner = context.entity();
                AABB box = centerEntity.getBoundingBox().inflate(range);
                List<LivingEntity> candidates = centerEntity.level().getEntitiesOfClass(
                        LivingEntity.class, box,
                        e -> e.isAlive() && e != centerEntity && e != owner);
                for (int i = 0; i < candidates.size() && i < maxTargets; i++) {
                    RuleDamageDealer.deal(attribution, candidates.get(i), type, dealt,
                            context.currentDamageRuleKey());
                }
            };
        });

        // 伤害类型转换:原伤害清零,全额以新类型重投。
        // 代价明确写在这里:重投是一次**新的**伤害,新类型的免疫/抗性/附魔按新类型判定,
        // 原类型上挂着的其它 mod 的后续处理不会再跑。
        RuleRegistries.registerEffect("convert_damage", (arg, frame) -> {
            String rawType = RuleParser.expectString(arg, frame);
            ResourceKey<DamageType> type = ArsenalDamageTypes.byId(rawType);
            if (type == null) {
                throw frame.fail("伤害类型 id 不合法: '" + rawType + "'");
            }
            return context -> {
                RuleDamage damage = context.damage();
                if (damage == null) {
                    return;
                }
                float converted = damage.amount();
                if (converted <= 0.0F) {
                    return;
                }
                damage.setAmount(0.0F);
                RuleDamageDealer.deal(damage.attacker(), damage.victim(), type, converted,
                        context.currentDamageRuleKey());
            };
        });
    }

    /** {@code damage} 效果的承伤方选择。 */
    private enum DamageTarget {
        VICTIM,
        ATTACKER;

        static DamageTarget parse(@Nonnull JsonObject json, @Nonnull RuleParseException.Frame frame) {
            if (!json.has("target")) {
                return VICTIM;
            }
            String raw = RuleParser.getString(json, "target", frame);
            return switch (raw.trim().toLowerCase(Locale.ROOT)) {
                case "victim" -> VICTIM;
                case "attacker" -> ATTACKER;
                default -> throw frame.fail("未知伤害目标 '" + raw + "',可用: victim / attacker");
            };
        }

        @Nullable
        LivingEntity resolve(@Nonnull RuleDamage damage) {
            if (this == VICTIM) {
                return damage.victim();
            }
            return damage.attacker() instanceof LivingEntity living ? living : null;
        }
    }

    /** {@code damage_area} 的爆发中心选择。 */
    private enum AreaCenter {
        VICTIM,
        ATTACKER;

        static AreaCenter parse(@Nonnull JsonObject json, @Nonnull RuleParseException.Frame frame) {
            if (!json.has("center")) {
                return VICTIM;
            }
            String raw = RuleParser.getString(json, "center", frame);
            return switch (raw.trim().toLowerCase(Locale.ROOT)) {
                case "victim" -> VICTIM;
                case "attacker" -> ATTACKER;
                default -> throw frame.fail("未知爆发中心 '" + raw + "',可用: victim / attacker");
            };
        }

        @Nullable
        LivingEntity resolve(@Nonnull RuleDamage damage) {
            return this == VICTIM ? damage.victim()
                    : damage.attacker() instanceof LivingEntity living ? living : null;
        }
    }

    private static AttributeModifier.Operation parseOperation(@Nonnull JsonObject json,
                                                              @Nonnull RuleParseException.Frame frame) {
        if (!json.has("operation")) {
            return AttributeModifier.Operation.ADD_VALUE;
        }
        String raw = RuleParser.getString(json, "operation", frame);
        return switch (raw.toUpperCase(Locale.ROOT)) {
            case "ADDITION", "ADD_VALUE" -> AttributeModifier.Operation.ADD_VALUE;
            case "MULTIPLY_BASE", "ADD_MULTIPLIED_BASE" -> AttributeModifier.Operation.ADD_MULTIPLIED_BASE;
            case "MULTIPLY_TOTAL", "ADD_MULTIPLIED_TOTAL" -> AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL;
            default -> throw frame.fail("未知属性操作 '" + raw
                    + "',可用: add_value / add_multiplied_base / add_multiplied_total");
        };
    }
}
